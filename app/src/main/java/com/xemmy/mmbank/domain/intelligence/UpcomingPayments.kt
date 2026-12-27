package com.xemmy.mmbank.domain.intelligence

import com.xemmy.mmbank.domain.account.CardPaymentReminders
import com.xemmy.mmbank.domain.model.Bill
import com.xemmy.mmbank.domain.model.Subscription
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.abs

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

    enum class Kind { BILL, SUBSCRIPTION, CARD, PAY_LATER, LOAN }

    /** A loan's next instalment (see [com.xemmy.mmbank.domain.advice.LoanSchedule]). */
    data class LoanDue(
        val name: String,
        val amount: BigDecimal,
        val currencyCode: String,
        val dueDate: LocalDate,
        val accountId: Long = 0,
    )

    data class Item(
        val kind: Kind,
        val name: String,
        /** What is expected to be paid; null when unknown. */
        val amount: BigDecimal?,
        val currencyCode: String,
        val dueDate: LocalDate,
        /** Whole days from today; negative once overdue. */
        val daysUntil: Long,
        /** Which Pay Later payment this is, and out of how many; null for everything else. */
        val installment: Int? = null,
        val installmentCount: Int? = null,
        /** The row this came from: the bill, subscription, card or loan account, or Pay Later plan. */
        val sourceId: Long = 0,
        /** The Pay Later payment's own row. */
        val installmentId: Long? = null,
        /** What a subscription took before its price changed; null when it didn't. */
        val previousAmount: BigDecimal? = null,
    ) {
        /** The same payment keeps the same key while the list changes around it. */
        val key: String get() = "$kind-$sourceId-${installmentId ?: 0}-$dueDate"

        /** The user keeps these up to date; the others follow the bank's messages. */
        val canMarkPaid: Boolean get() = kind == Kind.BILL || (kind == Kind.PAY_LATER && installmentId != null)
    }

    enum class Section { OVERDUE, THIS_WEEK, LATER }

    const val DEFAULT_HORIZON_DAYS = 60L

    /** A detected subscription more than this many days past its projected date has probably stopped; it is left out. */
    const val STALE_SUBSCRIPTION_DAYS = 3L

    /** Due within this many days counts as "this week"; the summary's first total uses the same window. */
    const val WEEK_DAYS = 7L

    /** The summary's second total. */
    const val MONTH_DAYS = 30L

    private val LOAN_AMOUNT_TOLERANCE = BigDecimal("0.01")

    /** A bill's amount is often typed rounded, so it may differ a little from what the bank takes. */
    private val BILL_AMOUNT_TOLERANCE = BigDecimal("0.05")
    private const val BILL_DATE_SLACK_DAYS = 3L
    private const val DAY_MILLIS = 24L * 60 * 60 * 1000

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
            Item(Kind.BILL, b.name, b.amount, b.currencyCode.uppercase(), due, days(due), sourceId = b.id)
        }
        val listed = withoutBilled(withoutLoanInstalments(subscriptions.filter { !it.dismissed && it.endedAtMillis == null }, loans), bills)
        val subscriptionItems = listed.mapNotNull { s ->
            val due = dateOf(s.nextDueDateMillis)
            val d = days(due)
            if (d < -STALE_SUBSCRIPTION_DAYS) null
            // perCharge: a row with two parallel lines takes twice its price at each renewal.
            else {
                Item(
                    Kind.SUBSCRIPTION, s.merchant, SubscriptionTotals.perCharge(s), s.currencyCode.uppercase(), due, d, sourceId = s.id,
                    // One line's old price says nothing about what two lines took together.
                    previousAmount = s.previousAmount?.takeIf { s.lines <= 1 && it.compareTo(s.averageAmount) != 0 },
                )
            }
        }
        val cardItems = cards.mapNotNull { c ->
            val due = c.status.dueDate ?: return@mapNotNull null
            if (c.status.amountDue.signum() <= 0) return@mapNotNull null
            Item(Kind.CARD, c.accountName, c.status.amountDue, c.currencyCode.uppercase(), due, days(due), sourceId = c.accountId)
        }
        val payLaterItems = payLater.filter { !it.installment.isPaid }.map { r ->
            Item(
                Kind.PAY_LATER, r.plan.merchant, r.installment.amount, r.plan.currencyCode.uppercase(), r.dueDate, days(r.dueDate),
                installment = r.installment.number, installmentCount = r.plan.installmentCount,
                sourceId = r.plan.id, installmentId = r.installment.id,
            )
        }
        val loanItems = loans.map { l ->
            Item(Kind.LOAN, l.name, l.amount, l.currencyCode.uppercase(), l.dueDate, days(l.dueDate), sourceId = l.accountId)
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

    /**
     * The same payment can be both a bill the user added and a subscription found in the messages
     * (Netflix in both lists). It leaves the account once, so the bill the user wrote speaks for it:
     * one subscription per bill, same payee, currency and rhythm, amount within 5% and due dates no
     * more than one cycle apart (one of the two may already have moved on to its next date).
     */
    private fun withoutBilled(subscriptions: List<Subscription>, bills: List<Bill>): List<Subscription> {
        val unclaimed = bills.toMutableList()
        return subscriptions.filterNot { s ->
            unclaimed.filter { sameCharge(it, s) }
                .minByOrNull { abs(it.nextDueDateMillis - s.nextDueDateMillis) }
                ?.let(unclaimed::remove) == true
        }
    }

    private fun sameCharge(bill: Bill, s: Subscription): Boolean {
        val biller = BillDetector.providerKey(bill.name)
        val key = SubscriptionRescan.keyOf(s.merchant)
        val samePayee = SubscriptionRescan.keyOf(bill.name) == key || SubscriptionRescan.keyOf(bill.payee) == key ||
            (biller != null && biller == BillDetector.providerKey(s.merchant))
        // A one-off bill has no rhythm to compare; its amount and date still have to fit.
        val sameRhythm = bill.recurrence == null || bill.recurrence.name == s.cadence.name
        val charge = SubscriptionTotals.perCharge(s)
        return samePayee && sameRhythm &&
            bill.currencyCode.equals(s.currencyCode, ignoreCase = true) &&
            (charge - bill.amount).abs() <= bill.amount * BILL_AMOUNT_TOLERANCE &&
            abs(bill.nextDueDateMillis - s.nextDueDateMillis) <= (s.cadence.nominalDays + BILL_DATE_SLACK_DAYS) * DAY_MILLIS
    }

    /**
     * What has to be paid within a week or is already late, for Home's "Due soon" card and the
     * weekly digest. Subscriptions charge themselves, so they are left to the Upcoming page.
     */
    fun dueSoon(items: List<Item>): List<Item> = items.filter { it.kind != Kind.SUBSCRIPTION && it.daysUntil <= WEEK_DAYS }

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
