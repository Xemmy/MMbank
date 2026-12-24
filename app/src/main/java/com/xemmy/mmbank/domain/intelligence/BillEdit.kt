package com.xemmy.mmbank.domain.intelligence

import com.xemmy.mmbank.domain.model.Bill
import com.xemmy.mmbank.domain.model.BillRecurrence
import com.xemmy.mmbank.domain.model.Transaction
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Turns what was typed in the bill form into the [Bill] to save, and takes back a "Mark paid". Pure. */
object BillEdit {

    /** Midday, so the due date stays the picked day whatever the clock does (summer time, a short trip). */
    private const val DUE_HOUR = 12

    /**
     * A new bill, or [existing] with the form's values. An edit keeps everything the form doesn't show: the
     * currency, the provider and line whose payments mark it paid, and when it was last paid. The due day the
     * bill returns to every month ([Bill.dueDayAnchor]) moves only when the date does, so renaming a bill due
     * on the 31st in February doesn't turn it into a bill due on the 28th. [keepPayee] false stops the bill
     * marking itself paid when its payee charges.
     */
    fun build(
        existing: Bill?,
        name: String,
        amount: BigDecimal,
        due: LocalDate,
        recurrence: BillRecurrence?,
        currency: String,
        nowMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
        keepPayee: Boolean = true,
    ): Bill? {
        val clean = name.trim()
        if (clean.isEmpty() || amount.signum() <= 0) return null
        val dueMillis = due.atTime(DUE_HOUR, 0).atZone(zone).toInstant().toEpochMilli()
        if (existing == null) {
            return Bill(
                name = clean, amount = amount, currencyCode = currency, recurrence = recurrence,
                nextDueDateMillis = dueMillis, createdAt = nowMillis, dueDayAnchor = due.dayOfMonth,
            )
        }
        val sameDay = dueDate(existing, zone) == due
        return existing.copy(
            name = clean,
            amount = amount,
            currencyCode = currency,
            recurrence = recurrence,
            nextDueDateMillis = if (sameDay) existing.nextDueDateMillis else dueMillis,
            dueDayAnchor = if (sameDay) existing.dueDayAnchor else due.dayOfMonth,
            payee = existing.payee.takeIf { keepPayee },
        )
    }

    /**
     * Who [bill] turns out to be paid to, now that the user said [tx] was its payment: its name in
     * Activity, so the next one marks the bill paid by itself. Null when there is nothing to learn: a
     * one-off, a phone or utility bill (known by its company), a payment with no name, or a payee it has.
     */
    fun payeeToLearn(bill: Bill, tx: Transaction?): String? {
        if (tx == null || bill.recurrence == null || bill.providerKey != null) return null
        val name = tx.merchant?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return name.takeUnless { BillPayee.isPaidTo(bill, it) }
    }

    fun dueDate(bill: Bill, zone: ZoneId = ZoneId.systemDefault()): LocalDate =
        Instant.ofEpochMilli(bill.nextDueDateMillis).atZone(zone).toLocalDate()

    /**
     * What to save to take back a "Mark paid" of [before]. A one-off was removed from the list, so it comes
     * back as a new row; a repeating bill gets its due date and last payment back and keeps any other
     * change made to it since ([now] is the row as it stands). [paidAmount] is the amount paying it wrote on
     * the bill, taken back too unless it was edited afterwards; so is the payee it learned.
     */
    fun undoPaid(before: Bill, now: Bill?, paidAmount: BigDecimal? = null): Bill {
        if (now == null) return before.copy(id = 0)
        val amount = if (paidAmount != null && now.amount.compareTo(paidAmount) == 0) before.amount else now.amount
        return now.copy(
            nextDueDateMillis = before.nextDueDateMillis, lastPaidMillis = before.lastPaidMillis,
            amount = amount, payee = before.payee,
        )
    }
}
