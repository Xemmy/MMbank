package com.xemmy.mmbank.ui.screens.paid

import com.xemmy.mmbank.di.AppContainer
import com.xemmy.mmbank.domain.intelligence.BillDetector
import com.xemmy.mmbank.domain.intelligence.BillEdit
import com.xemmy.mmbank.domain.intelligence.PaymentFinder
import com.xemmy.mmbank.domain.intelligence.UpcomingPayments
import com.xemmy.mmbank.domain.model.Account
import com.xemmy.mmbank.domain.model.Bill
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.paylater.PayLaterSummary
import com.xemmy.mmbank.domain.repository.PayLaterRepository.PayResult
import com.xemmy.mmbank.ui.util.UndoEvent
import com.xemmy.mmbank.ui.util.offMain
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.launch

/** What the "Paid" dialog is asking about: one bill, or one Pay Later payment. */
sealed interface PaidQuestion {
    val accounts: List<Account>

    /** Payments already in Activity that could be it, likeliest first ([PaymentFinder]). */
    val candidates: List<Transaction>

    data class ForBill(val bill: Bill, override val candidates: List<Transaction>, override val accounts: List<Account>) : PaidQuestion

    data class ForInstallment(
        val row: PayLaterSummary.Row,
        override val candidates: List<Transaction>,
        override val accounts: List<Account>,
    ) : PaidQuestion
}

/**
 * The one "Paid" action behind Bills, Pay Later and Upcoming payments. It asks which payment it was
 * (one already in Activity, a new one, or none), writes the answer and offers Undo. A view model owns
 * one and shows it with [PaidDialogHost].
 */
class PaidFlow(private val container: AppContainer, private val scope: CoroutineScope) {

    private val _question = MutableStateFlow<PaidQuestion?>(null)
    val question: StateFlow<PaidQuestion?> = _question

    private val _events = MutableSharedFlow<UndoEvent>(extraBufferCapacity = 4)

    /** "Rent is marked paid", with Undo. */
    val events: SharedFlow<UndoEvent> = _events

    /** The payment behind a row of the Upcoming list. */
    fun ask(item: UpcomingPayments.Item) {
        val installmentId = item.installmentId
        if (installmentId != null) askInstallment(installmentId) else if (item.kind == UpcomingPayments.Kind.BILL) askBill(item.sourceId)
    }

    fun askBill(billId: Long) = run("askBill") {
        val bills = container.billRepository.observeAll().first()
        val bill = bills.firstOrNull { it.id == billId } ?: return@run
        _question.value = PaidQuestion.ForBill(
            bill = bill,
            candidates = offMain { PaymentFinder.forBill(bill, bills, container.transactionRepository.getAllReal(), System.currentTimeMillis()) },
            accounts = accounts(),
        )
    }

    fun askInstallment(installmentId: Long) = run("askInstallment") {
        val plans = container.payLaterRepository.observePlans().first()
        val installments = container.payLaterRepository.observeInstallments().first()
        val row = PayLaterSummary.unpaid(plans, installments, LocalDate.now(), ZoneId.systemDefault())
            .firstOrNull { it.installment.id == installmentId } ?: return@run
        val ledger = if (row.plan.isDemo) {
            container.transactionRepository.observeTransactions().first()
        } else {
            container.transactionRepository.getAllReal()
        }
        _question.value = PaidQuestion.ForInstallment(
            row = row,
            candidates = offMain {
                PaymentFinder.forInstallment(row.plan, row.installment, plans, installments, ledger, System.currentTimeMillis())
            },
            accounts = accounts(),
        )
    }

    fun dismiss() {
        _question.value = null
    }

    /** It was [tx], which is already in Activity: nothing new is recorded. */
    fun choose(tx: Transaction) = answer("choose") { asked ->
        when (asked) {
            is PaidQuestion.ForBill -> payBill(asked.bill, tx.timestampMillis, tx)
            is PaidQuestion.ForInstallment -> {
                container.payLaterRepository.matchInstallment(asked.row.installment.id, tx.id, tx.timestampMillis)
                confirmInstallment(asked.row)
            }
        }
    }

    /** Paid, and nothing goes into Activity. */
    fun justMark() = answer("justMark") { asked ->
        val now = System.currentTimeMillis()
        when (asked) {
            is PaidQuestion.ForBill -> payBill(asked.bill, now, tx = null)
            is PaidQuestion.ForInstallment -> {
                container.payLaterRepository.markInstallmentPaid(asked.row.installment.id, now)
                confirmInstallment(asked.row)
            }
        }
    }

    /** Records a Pay Later payment from [accountId]. A bill's payment is written on the transaction page instead. */
    fun record(accountId: Long, paidAtMillis: Long) = answer("record") { asked ->
        val row = (asked as? PaidQuestion.ForInstallment)?.row ?: return@answer
        when (container.payLaterRepository.pay(row.installment.id, accountId, paidAtMillis)) {
            PayResult.PAID, PayResult.ALREADY_PAID -> confirmInstallment(row)
            PayResult.NO_ACCOUNT ->
                _events.tryEmit(UndoEvent(container.say("paid_no_account", "That account can't be used for this payment. Choose another one.")))
            PayResult.NOT_FOUND -> _events.tryEmit(UndoEvent(container.say("paid_not_found", "This payment no longer exists.")))
        }
    }

    private suspend fun payBill(asked: Bill, paidAtMillis: Long, tx: Transaction?) {
        val repo = container.billRepository
        // As it is now: its SMS may have paid it while the question was open, and paying again would skip a month.
        val before = repo.observeAll().first().firstOrNull { it.id == asked.id } ?: return
        val name = before.name
        if (before.nextDueDateMillis != asked.nextDueDateMillis) {
            _events.tryEmit(UndoEvent(container.say("bills_paid", "%1\$s is marked paid", name)))
            return
        }
        // A phone or power bill costs what was last paid; a bill the user priced keeps its price.
        val amount: BigDecimal? = tx?.takeIf { before.providerKey != null }?.amount?.setScale(2, RoundingMode.HALF_UP)
        val line = before.accountRef?.takeIf { tx != null && BillDetector.lineOf(tx) == null }
        if (tx != null && line != null) container.transactionRepository.setBillRef(tx.id, line)
        repo.markPaid(before.id, paidAtMillis, amount)
        val payee = BillEdit.payeeToLearn(before, tx)
        if (payee != null) {
            repo.observeAll().first().firstOrNull { it.id == before.id }?.let { repo.save(it.copy(payee = payee)) }
        }
        val message = when {
            before.recurrence == null -> container.say("bills_paid_removed", "%1\$s is paid and off your list", name)
            payee != null -> container.say(
                "bills_paid_learned", "%1\$s is marked paid. From now on a payment to %2\$s marks it paid by itself.", name, payee,
            )
            else -> container.say("bills_paid", "%1\$s is marked paid", name)
        }
        _events.tryEmit(
            UndoEvent(message) {
                run("undoBill") {
                    if (tx != null && line != null) container.transactionRepository.clearBillRef(tx.id, line)
                    val now = repo.observeAll().first().firstOrNull { it.id == before.id }
                    repo.save(BillEdit.undoPaid(before, now, amount))
                }
            },
        )
    }

    private fun confirmInstallment(row: PayLaterSummary.Row) {
        val message = container.say(
            "paid_installment", "%1\$s: payment %2\$s of %3\$s is marked paid",
            row.plan.merchant, row.installment.number.toString(), row.plan.installmentCount.toString(),
        )
        _events.tryEmit(UndoEvent(message) { run("undoInstallment") { container.payLaterRepository.undoPayment(row.installment.id) } })
    }

    private suspend fun accounts(): List<Account> = container.accountRepository.observeActive().first()

    /** Closes the question first, so a double tap finds nothing left to answer. */
    private fun answer(what: String, write: suspend (PaidQuestion) -> Unit) {
        val asked = _question.getAndUpdate { null } ?: return
        run(what) { write(asked) }
    }

    private fun run(what: String, block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                container.recordError("PaidFlow.$what", e)
                _events.tryEmit(UndoEvent(container.say("paid_failed", "That didn't work. Please try again.")))
            }
        }
    }
}
