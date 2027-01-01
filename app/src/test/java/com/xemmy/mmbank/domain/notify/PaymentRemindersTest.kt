package com.xemmy.mmbank.domain.notify

import com.xemmy.mmbank.domain.intelligence.UpcomingPayments
import com.xemmy.mmbank.domain.intelligence.UpcomingPayments.Kind
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.domain.model.TransactionSource
import com.xemmy.mmbank.domain.notify.PaymentReminders.Stage
import com.xemmy.mmbank.domain.notify.PaymentReminders.Stream
import java.math.BigDecimal
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PaymentRemindersTest {

    private val today = LocalDate.of(2026, 12, 24)

    private fun item(
        kind: Kind,
        inDays: Long,
        id: Long = 1,
        name: String = "Rent",
        amount: String? = "4000",
        due: LocalDate = today.plusDays(inDays),
        payment: Long? = null,
    ) = UpcomingPayments.Item(kind, name, amount?.let(::BigDecimal), "AED", due, inDays, sourceId = id, installmentId = payment)

    /** The same payment, looked at [days] later. */
    private fun UpcomingPayments.Item.after(days: Long) = copy(daysUntil = daysUntil - days)

    @Test
    fun `a payment is mentioned three days before, not earlier`() {
        assertNull(PaymentReminders.stageOf(item(Kind.BILL, 4)))
        assertEquals(Stage.AHEAD, PaymentReminders.stageOf(item(Kind.BILL, 3)))
        assertEquals(Stage.AHEAD, PaymentReminders.stageOf(item(Kind.CARD, 1)))
    }

    @Test
    fun `it is mentioned again on its day, and still counts while it is late`() {
        for (kind in listOf(Kind.BILL, Kind.CARD, Kind.PAY_LATER)) {
            assertEquals(Stage.DUE, PaymentReminders.stageOf(item(kind, 0)))
            assertEquals(Stage.DUE, PaymentReminders.stageOf(item(kind, -5)))
        }
    }

    @Test
    fun `what charges itself is never called late`() {
        assertEquals(Stage.AHEAD, PaymentReminders.stageOf(item(Kind.SUBSCRIPTION, 0)))
        assertNull(PaymentReminders.stageOf(item(Kind.SUBSCRIPTION, -1)))
        assertEquals(Stage.DUE, PaymentReminders.stageOf(item(Kind.LOAN, 0)))
        assertNull(PaymentReminders.stageOf(item(Kind.LOAN, -1)))
    }

    @Test
    fun `an unpaid bill reminds twice and no more`() {
        val rent = item(Kind.BILL, 3)
        var sent = emptySet<String>()
        val said = (0L..6L).map { day ->
            val new = PaymentReminders.pending(listOf(rent.after(day)), Stream.PAYMENTS, sent)
            sent = PaymentReminders.prune(sent + new.map { it.key }, listOf(rent.after(day)))
            new.map { it.stage }
        }
        assertEquals(
            listOf(listOf(Stage.AHEAD), emptyList(), emptyList(), listOf(Stage.DUE), emptyList(), emptyList(), emptyList()),
            said,
        )
    }

    @Test
    fun `a phone that was off on the day reminds on the next morning`() {
        val rent = item(Kind.BILL, -1)
        val sent = setOf(PaymentReminders.Reminder(rent, Stage.AHEAD).key)
        assertEquals(listOf(Stage.DUE), PaymentReminders.pending(listOf(rent), Stream.PAYMENTS, sent).map { it.stage })
    }

    @Test
    fun `a subscription reminds once before it renews`() {
        val netflix = item(Kind.SUBSCRIPTION, 2)
        val first = PaymentReminders.pending(listOf(netflix), Stream.SUBSCRIPTIONS, emptySet())
        assertEquals(1, first.size)
        val sent = first.mapTo(mutableSetOf()) { it.key }
        assertTrue(PaymentReminders.pending(listOf(netflix.after(1)), Stream.SUBSCRIPTIONS, sent).isEmpty())
        assertTrue(PaymentReminders.pending(listOf(netflix.after(2)), Stream.SUBSCRIPTIONS, sent).isEmpty())
    }

    @Test
    fun `each switch speaks for its own payments, soonest first`() {
        val items = listOf(
            item(Kind.LOAN, 3, id = 4), item(Kind.SUBSCRIPTION, 1, id = 2), item(Kind.CARD, 2, id = 3),
            item(Kind.PAY_LATER, 0, id = 5, payment = 51), item(Kind.BILL, -1, id = 1), item(Kind.BILL, 9, id = 6),
        )
        assertEquals(
            listOf(Kind.BILL, Kind.PAY_LATER, Kind.CARD, Kind.LOAN),
            PaymentReminders.pending(items, Stream.PAYMENTS, emptySet()).map { it.item.kind },
        )
        assertEquals(
            listOf(Kind.SUBSCRIPTION),
            PaymentReminders.pending(items, Stream.SUBSCRIPTIONS, emptySet()).map { it.item.kind },
        )
        assertEquals("every kind has a switch", Kind.entries.toSet(), Stream.entries.flatMapTo(mutableSetOf()) { it.kinds })
    }

    @Test
    fun `next month's payment starts afresh, and what was paid is forgotten`() {
        val rent = item(Kind.BILL, 1)
        val sent = setOf(PaymentReminders.Reminder(rent, Stage.AHEAD).key)
        val nextMonth = item(Kind.BILL, 3, due = today.plusMonths(1))
        assertEquals(1, PaymentReminders.pending(listOf(nextMonth), Stream.PAYMENTS, sent).size)
        assertEquals(emptySet<String>(), PaymentReminders.prune(sent, listOf(nextMonth)))
        assertEquals(sent, PaymentReminders.prune(sent, listOf(rent)))
    }

    @Test
    fun `one alert per payment, the same one from the first mention to the last`() {
        val rent = item(Kind.BILL, 3)
        assertEquals(PaymentReminders.tagOf(rent), PaymentReminders.tagOf(rent.after(3)))
        // Bill 1 and card 1, and two payments of one purchase, stay apart.
        assertNotEquals(PaymentReminders.tagOf(rent), PaymentReminders.tagOf(item(Kind.CARD, 3)))
        assertNotEquals(
            PaymentReminders.tagOf(item(Kind.PAY_LATER, 0, payment = 1)),
            PaymentReminders.tagOf(item(Kind.PAY_LATER, 0, payment = 2)),
        )
    }

    @Test
    fun `an alert's tag reads back, and another app's or an old one doesn't`() {
        val tag = PaymentReminders.tagOf(item(Kind.PAY_LATER, 0, payment = 7))
        assertEquals(tag, AlertTag.parse(tag.text))
        assertEquals(AlertTag(AlertKind.PAYDAY), AlertTag.parse(AlertTag(AlertKind.PAYDAY).text))
        assertNull(AlertTag.parse(null))
        assertNull(AlertTag.parse("9700"))
        assertNull(AlertTag.parse("SOMETHING/1"))
    }

    // --- what has nothing left to say

    private fun row(id: Long, category: Long? = null) = Transaction(
        id = id, amount = BigDecimal("50"), currencyCode = "AED", direction = TransactionDirection.DEBIT,
        source = TransactionSource.SMS, timestampMillis = 1_800_000_000_000L, categoryId = category,
    )

    @Test
    fun `a paid payment's reminder goes, one still due stays`() {
        val rent = item(Kind.BILL, 0, id = 1)
        val visa = item(Kind.CARD, 2, id = 2)
        val showing = setOf(PaymentReminders.tagOf(rent), PaymentReminders.tagOf(visa))
        assertEquals(emptyList<AlertTag>(), SettledAlerts.find(showing, listOf(rent, visa), emptyList()))
        // Paid: the bill moved on to next month, the card owes nothing.
        val nextRent = item(Kind.BILL, 31, id = 1)
        assertEquals(showing.toList(), SettledAlerts.find(showing, listOf(nextRent), emptyList()))
    }

    @Test
    fun `a renewal that passed takes its reminder with it`() {
        val netflix = item(Kind.SUBSCRIPTION, 1)
        val tag = PaymentReminders.tagOf(netflix)
        assertEquals(listOf(tag), SettledAlerts.find(setOf(tag), listOf(netflix.after(2)), emptyList()))
    }

    @Test
    fun `a filed or deleted payment's alert goes`() {
        val alerts = (1L..4L).map { AlertTag(AlertKind.NEW_PAYMENT, "$it") }
        // Still to file, filed, deleted, and one that turned out to be a transfer.
        val rows = listOf(row(1), row(2, category = 9), row(4).copy(kind = TransactionKind.TRANSFER))
        assertEquals(alerts.drop(1), SettledAlerts.find(alerts.toSet(), emptyList(), rows))
        val unusual = listOf(AlertTag(AlertKind.UNUSUAL_CHARGE, "2"), AlertTag(AlertKind.UNUSUAL_CHARGE, "3"))
        assertEquals(unusual.drop(1), SettledAlerts.find(unusual.toSet(), emptyList(), rows))
    }

    @Test
    fun `what already happened stays`() {
        val showing = AlertKind.entries.filter { it !in SettledAlerts.JUDGED }.mapTo(mutableSetOf()) { AlertTag(it) }
        assertTrue(showing.any { it.kind == AlertKind.WEEKLY_DIGEST })
        assertEquals(emptyList<AlertTag>(), SettledAlerts.find(showing, emptyList(), emptyList()))
    }
}
