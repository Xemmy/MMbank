package com.xemmy.mmbank.domain.intelligence

import com.xemmy.mmbank.domain.account.CardPaymentReminders
import com.xemmy.mmbank.domain.model.Bill
import com.xemmy.mmbank.domain.model.Subscription
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * One list of money about to leave, from the three places it is tracked today
 * -- manually entered bills, detected subscriptions, and credit-card dues
 * (Phase 3 / B.4 "Recurring"). A read-only view over the existing models: no
 * data moves, so nothing can be lost; it simply answers "what's coming up?"
 * without opening three screens.
 *
 * Pure and JVM-testable.
 */
object UpcomingPayments {

    enum class Kind(val label: String) {
        BILL("Bill"), SUBSCRIPTION("Subscription"), CARD("Card payment"), PAY_LATER("Pay Later"), LOAN("Loan instalment"),
    }

    /** A loan's next instalment (see [com.xemmy.mmbank.domain.advice.LoanSchedule]). */
    data class LoanDue(val name: String, val amount: BigDecimal, val currencyCode: String, val dueDate: LocalDate)

    data class Item(
        val kind: Kind,
        val name: String,
        /** What is expected to be paid; null when unknown. */
        val amount: BigDecimal?,
        val currencyCode: String,
        val dueDate: LocalDate,
        /** Whole days from today; negative once overdue. */
        val daysUntil: Long,
    )

    enum class Section(val title: String) { OVERDUE("Overdue"), THIS_WEEK("Due this week"), LATER("Later") }

    const val DEFAULT_HORIZON_DAYS = 60L

    /** A detected subscription more than this many days past its projected date has probably stopped; it is left out. */
    const val STALE_SUBSCRIPTION_DAYS = 3L

    private const val WEEK_DAYS = 7L

    private val LOAN_AMOUNT_TOLERANCE = BigDecimal("0.01")

    fun build(
        bills: List<Bill>,
        subscriptions: List<Subscription>,
        cards: List<CardPaymentReminders.CardReminder>,
        today: LocalDate,
        zone: ZoneId = ZoneId.systemDefault(),
        horizonDays: Long = DEFAULT_HORIZON_DAYS,
        /** Unpaid Pay Later installments (see [com.xemmy.mmbank.domain.paylater.PayLaterSummary.unpaid]). */
        payLater: List<com.xemmy.mmbank.domain.paylater.PayLaterSummary.Row> = emptyList(),
        /** Next instalment of each loan that still owes money. */
        loans: List<LoanDue> = emptyList(),
    ): List<Item> {
        fun dateOf(millis: Long): LocalDate = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()
        fun days(date: LocalDate): Long = ChronoUnit.DAYS.between(today, date)

        val billItems = bills.map { b ->
            val due = dateOf(b.nextDueDateMillis)
            Item(Kind.BILL, b.name, b.amount, b.currencyCode.uppercase(), due, days(due))
        }
        val subscriptionItems = withoutLoanInstalments(subscriptions.filter { !it.dismissed }, loans).mapNotNull { s ->
            val due = dateOf(s.nextDueDateMillis)
            val d = days(due)
            if (d < -STALE_SUBSCRIPTION_DAYS) null
            // perCharge: a row with two parallel lines takes twice its price at each renewal.
            else Item(Kind.SUBSCRIPTION, s.merchant, SubscriptionTotals.perCharge(s), s.currencyCode.uppercase(), due, d)
        }
        val cardItems = cards.mapNotNull { c ->
            val due = c.status.dueDate ?: return@mapNotNull null
            if (c.status.amountDue.signum() <= 0) return@mapNotNull null
            Item(Kind.CARD, c.accountName, c.status.amountDue, c.currencyCode.uppercase(), due, days(due))
        }
        val payLaterItems = payLater.filter { !it.installment.isPaid }.map { r ->
            Item(
                Kind.PAY_LATER, "${r.plan.merchant} · ${r.installment.number} of ${r.plan.installmentCount}",
                r.installment.amount, r.plan.currencyCode.uppercase(), r.dueDate, days(r.dueDate),
            )
        }
        val loanItems = loans.map { l ->
            Item(Kind.LOAN, l.name, l.amount, l.currencyCode.uppercase(), l.dueDate, days(l.dueDate))
        }
        return (billItems + subscriptionItems + cardItems + payLaterItems + loanItems)
            .filter { it.daysUntil <= horizonDays }
            .sortedWith(compareBy<Item> { it.dueDate }.thenBy { it.kind.ordinal }.thenBy { it.name.lowercase() })
    }

    /**
     * A loan's monthly payment can also have been found as a "subscription". When the loan itself is
     * listed that is the same money, so the subscription is left out (one per loan, same currency,
     * amount within 1%). A loan payment no listed loan explains stays: it still has to be paid.
     */
    private fun withoutLoanInstalments(subscriptions: List<Subscription>, loans: List<LoanDue>): List<Subscription> {
        val unclaimed = loans.toMutableList()
        return subscriptions.filterNot { s ->
            LoanPayment.namesALoan(s.merchant) &&
                unclaimed.firstOrNull { loan ->
                    loan.currencyCode.equals(s.currencyCode, ignoreCase = true) &&
                        (SubscriptionTotals.perCharge(s) - loan.amount).abs() <= loan.amount * LOAN_AMOUNT_TOLERANCE
                }?.let(unclaimed::remove) == true
        }
    }

    fun sectionOf(item: Item): Section = when {
        item.daysUntil < 0 -> Section.OVERDUE
        item.daysUntil <= WEEK_DAYS -> Section.THIS_WEEK
        else -> Section.LATER
    }

    /** The items split into the sections the screen shows, in order, skipping empty ones. */
    fun grouped(items: List<Item>): List<Pair<Section, List<Item>>> =
        Section.entries.mapNotNull { section ->
            items.filter { sectionOf(it) == section }.takeIf { it.isNotEmpty() }?.let { section to it }
        }

    /** Money due in the next [days] days (overdue included), per currency -- never summed across currencies. */
    fun dueWithin(items: List<Item>, days: Long): Map<String, BigDecimal> =
        items.filter { it.daysUntil <= days && it.amount != null }
            .groupBy { it.currencyCode }
            .mapValues { (_, rows) -> rows.fold(BigDecimal.ZERO) { acc, i -> acc + i.amount!! } }
}
