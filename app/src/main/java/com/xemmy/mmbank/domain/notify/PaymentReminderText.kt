package com.xemmy.mmbank.domain.notify

import com.xemmy.mmbank.domain.account.CardPaymentReminders
import com.xemmy.mmbank.domain.intelligence.UpcomingPayments
import com.xemmy.mmbank.domain.intelligence.UpcomingPayments.Kind
import com.xemmy.mmbank.ui.util.Say
import com.xemmy.mmbank.ui.util.dates
import com.xemmy.mmbank.ui.util.days
import com.xemmy.mmbank.ui.util.join
import com.xemmy.mmbank.util.AlertMoney
import java.time.LocalDate

/**
 * The words of a payment reminder. The title says what and when ("Rent due tomorrow"); the line
 * under it says the date and the amount ("25 Dec · 4,000.00 AED"), and the date stays right when
 * the alert is read a day later.
 */
object PaymentReminderText {

    fun title(item: UpcomingPayments.Item, say: Say = Say.English): String {
        val whenDue = CardPaymentReminders.whenText(item.daysUntil, say)
        return when (item.kind) {
            Kind.BILL -> bill(item, say)
            Kind.SUBSCRIPTION -> subscription(item, say)
            Kind.CARD, Kind.LOAN -> say("alert_card_title", "%1\$s payment %2\$s", item.name, whenDue)
            Kind.PAY_LATER -> {
                val number = item.installment
                val count = item.installmentCount
                if (number == null || count == null) {
                    say("alert_card_title", "%1\$s payment %2\$s", item.name, whenDue)
                } else {
                    say("alert_pay_later_title", "%1\$s payment %2\$s of %3\$s %4\$s", item.name, number, count, whenDue)
                }
            }
        }
    }

    fun text(item: UpcomingPayments.Item, today: LocalDate, money: AlertMoney, say: Say = Say.English): String = say.join(
        listOfNotNull(
            say.dates().short(item.dueDate, today),
            item.amount?.let { money.of(it, item.currencyCode) },
            item.previousAmount?.let { say("subscriptions_was", "was %1\$s", money.of(it, item.currencyCode)) },
        ),
    )

    private fun bill(item: UpcomingPayments.Item, say: Say): String = when {
        item.daysUntil < 0L -> say("alert_bill_overdue", "%1\$s was due %2\$s ago", item.name, say.days(-item.daysUntil))
        item.daysUntil == 0L -> say("alert_bill_today", "%1\$s due today", item.name)
        item.daysUntil == 1L -> say("alert_bill_tomorrow", "%1\$s due tomorrow", item.name)
        else -> say("alert_bill_in_days", "%1\$s due in %2\$s", item.name, say.days(item.daysUntil))
    }

    private fun subscription(item: UpcomingPayments.Item, say: Say): String = when {
        item.daysUntil <= 0L -> say("alert_sub_today", "%1\$s renews today", item.name)
        item.daysUntil == 1L -> say("alert_sub_tomorrow", "%1\$s renews tomorrow", item.name)
        else -> say("alert_sub_in_days", "%1\$s renews in %2\$s", item.name, say.days(item.daysUntil))
    }
}
