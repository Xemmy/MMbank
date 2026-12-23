package com.xemmy.mmbank.domain.intelligence

import com.xemmy.mmbank.domain.model.Bill
import com.xemmy.mmbank.domain.model.BillRecurrence
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionSource
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BillEditTest {

    private val dubai = ZoneId.of("Asia/Dubai")

    private fun build(
        existing: Bill? = null,
        name: String = "Rent",
        amount: String = "5000",
        due: LocalDate = LocalDate.of(2026, 12, 31),
        recurrence: BillRecurrence? = BillRecurrence.MONTHLY,
        currency: String = "AED",
    ) = BillEdit.build(existing, name, BigDecimal(amount), due, recurrence, currency, nowMillis = 7L, zone = dubai)

    @Test
    fun `a new bill keeps the picked day and returns to it every month`() {
        val bill = build(name = "  Rent ")!!
        assertEquals("Rent", bill.name)
        assertEquals("AED", bill.currencyCode)
        assertEquals(31, bill.dueDayAnchor)
        assertEquals(7L, bill.createdAt)
        assertEquals(LocalDate.of(2026, 12, 31), BillEdit.dueDate(bill, dubai))
    }

    @Test
    fun `a bill needs a name and an amount`() {
        assertNull(build(name = "  "))
        assertNull(build(amount = "0"))
        assertNull(build(amount = "-5"))
    }

    @Test
    fun `renaming a month-end bill in a short month keeps its real due day`() {
        val february = build(due = LocalDate.of(2027, 2, 28))!!.copy(id = 4, dueDayAnchor = 31)
        val renamed = build(existing = february, name = "Flat rent", due = LocalDate.of(2027, 2, 28))!!
        assertEquals("Flat rent", renamed.name)
        assertEquals(31, renamed.dueDayAnchor)
        assertEquals(february.nextDueDateMillis, renamed.nextDueDateMillis)
    }

    @Test
    fun `an edit keeps what the form does not show`() {
        val linked = build()!!.copy(id = 9, providerKey = "du", accountRef = "1234", lastPaidMillis = 55L)
        val edited = build(existing = linked, amount = "210.5", due = LocalDate.of(2027, 1, 5), recurrence = null)!!
        assertEquals(
            linked.copy(
                amount = BigDecimal("210.5"),
                recurrence = null,
                nextDueDateMillis = edited.nextDueDateMillis,
                dueDayAnchor = 5,
            ),
            edited,
        )
        assertEquals(LocalDate.of(2027, 1, 5), BillEdit.dueDate(edited, dubai))
    }

    @Test
    fun `an edit can move a bill to another currency`() {
        val bill = build(currency = "USD")!!.copy(id = 9)
        assertEquals("AED", build(existing = bill, currency = "AED")!!.currencyCode)
    }

    @Test
    fun `undoing a payment gives a repeating bill its date back and keeps later edits`() {
        val before = build()!!.copy(id = 3, lastPaidMillis = 10L)
        val now = before.copy(name = "Renamed", nextDueDateMillis = before.nextDueDateMillis + 1_000, lastPaidMillis = 99L)
        assertEquals(before.copy(name = "Renamed"), BillEdit.undoPaid(before, now))
    }

    @Test
    fun `undoing a one-off brings it back as a new row`() {
        val before = build(recurrence = null)!!.copy(id = 3)
        assertEquals(before.copy(id = 0), BillEdit.undoPaid(before, null))
    }

    @Test
    fun `undoing a payment gives back the amount it replaced, unless it was edited since`() {
        val before = build(amount = "300")!!.copy(id = 3, providerKey = "du", lastPaidMillis = 10L)
        val paid = before.copy(amount = BigDecimal("312.40"), nextDueDateMillis = 1L, lastPaidMillis = 99L)
        assertEquals(before, BillEdit.undoPaid(before, paid, BigDecimal("312.4")))
        val edited = paid.copy(amount = BigDecimal("350"))
        assertEquals(BigDecimal("350"), BillEdit.undoPaid(before, edited, BigDecimal("312.4")).amount)
    }

    private fun payment(merchant: String?) = Transaction(
        id = 5, amount = BigDecimal("5000"), currencyCode = "AED", direction = TransactionDirection.DEBIT, merchant = merchant,
        source = TransactionSource.SMS, timestampMillis = 0,
    )

    @Test
    fun `the payment the user picks teaches a bill who it is paid to`() {
        val rent = build()!!
        assertEquals("Emaar Properties", BillEdit.payeeToLearn(rent, payment(" Emaar Properties ")))
        assertNull("it knows already", BillEdit.payeeToLearn(rent.copy(payee = "EMAAR PROPERTIES"), payment("Emaar Properties")))
        assertNull("no payment", BillEdit.payeeToLearn(rent, null))
        assertNull("no name", BillEdit.payeeToLearn(rent, payment(" ")))
        assertNull("a one-off", BillEdit.payeeToLearn(rent.copy(recurrence = null), payment("Emaar Properties")))
        assertNull("a phone bill", BillEdit.payeeToLearn(rent.copy(providerKey = "du"), payment("du Telecom")))
    }

    @Test
    fun `an edit keeps the payee unless the user turns it off, and undo takes back a learned one`() {
        val rent = build()!!.copy(id = 3, payee = "Emaar Properties")
        assertEquals("Emaar Properties", build(existing = rent, name = "Flat")!!.payee)
        val off = BillEdit.build(rent, "Rent", BigDecimal("5000"), LocalDate.of(2026, 12, 31), BillRecurrence.MONTHLY, "AED", 7L, dubai, keepPayee = false)
        assertNull(off!!.payee)
        val before = rent.copy(payee = null)
        assertNull(BillEdit.undoPaid(before, rent.copy(lastPaidMillis = 9L)).payee)
    }
}
