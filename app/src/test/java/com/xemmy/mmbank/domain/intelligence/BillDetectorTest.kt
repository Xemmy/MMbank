package com.xemmy.mmbank.domain.intelligence

import com.xemmy.mmbank.domain.model.Bill
import com.xemmy.mmbank.domain.model.BillRecurrence
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionSource
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BillDetectorTest {
    private val utc = ZoneOffset.UTC
    private fun millis(d: LocalDate) = d.atTime(12, 0).atZone(utc).toInstant().toEpochMilli()

    private fun tx(id: Long, merchant: String, date: LocalDate, amount: String, raw: String? = null) = Transaction(
        id = id, amount = BigDecimal(amount), currencyCode = "AED", direction = TransactionDirection.DEBIT,
        merchant = merchant, source = TransactionSource.SMS, rawMessage = raw, timestampMillis = millis(date),
    )

    private val today = LocalDate.of(2026, 11, 21)

    @Test fun `providers are recognised and unified, carrier billing is not a bill`() {
        assertEquals("etisalat", BillDetector.providerKey("E& TELECOM CORP"))
        assertEquals("etisalat", BillDetector.providerKey("ETISALAT"))
        assertEquals("du", BillDetector.providerKey("DU"))
        assertEquals("du", BillDetector.providerKey("du Telecom"))
        assertEquals("dewa", BillDetector.providerKey("DEWA DUBAI"))
        assertEquals("addc", BillDetector.providerKey("TAQA ADDC"))
        assertNull(BillDetector.providerKey("DU Google Payment"))
        assertNull(BillDetector.providerKey("DUBAI MALL"))
        assertNull(BillDetector.providerKey("Netflix"))
        assertNull(BillDetector.providerKey(null))
    }

    @Test fun `the line number comes from a mobile or service number, never a card mask`() {
        assertEquals("4567", BillDetector.accountRef("Payment of AED 168.41 for du number 0551234567 received"))
        assertEquals("4567", BillDetector.accountRef("Bill paid for +971 55 123 4567"))
        assertEquals("8899", BillDetector.accountRef("Thank you. Contract no: 1234568899 paid"))
        assertNull(BillDetector.accountRef("Your card XXXX1234 was used for AED 168.41 at E& TELECOM CORP"))
        assertNull(BillDetector.accountRef(null))
    }

    @Test fun `every way of writing one line gives the same last four digits`() {
        listOf(
            "Paid for 0551234567",
            "Paid for 055 123 4567",
            "Paid for 055-123-4567",
            "Paid for +971551234567",
            "Paid for 00971 55 1234567",
            "Payment for mobile 551234567 received",
            "تم دفع فاتورة الرقم ٠٥٥١٢٣٤٥٦٧",
            "Payment for msisdn: 971551234567",
        ).forEach { assertEquals(it, "4567", BillDetector.accountRef(it)) }
    }

    @Test fun `contract and account numbers of 6 or more digits, with dots or dashes`() {
        assertEquals("4567", BillDetector.accountRef("DEWA: Payment received for Contract Account 2001234567. Thank you"))
        assertEquals("6789", BillDetector.accountRef("Thank you for your payment of AED 150.00 for account 1.23456789"))
        assertEquals("6789", BillDetector.accountRef("du account 1-2345-6789 has been paid"))
        assertEquals("3456", BillDetector.accountRef("Customer ID: 123456 bill paid"))
        assertEquals("9012", BillDetector.accountRef("تم استلام دفعة رقم العقد: 2000789012 شكرا"))
        assertEquals("4567", BillDetector.accountRef("Landline 04 123 4567 bill paid"))
        assertEquals("4567", BillDetector.accountRef("Paid for 041234567"))
    }

    @Test fun `the bank's own account, masks, amounts and hotlines are never a line`() {
        assertNull(BillDetector.accountRef("AED 300.00 debited from your account 1234567890 for DU"))
        assertNull(BillDetector.accountRef("Your Account No. 012345678901 was debited AED 300 for ETISALAT"))
        assertNull(BillDetector.accountRef("Paid from a/c XXXXXX4567 to DEWA"))
        assertNull(BillDetector.accountRef("Paid for account XXXX12345"))
        assertNull(BillDetector.accountRef("Mobile recharge of AED 150.00 done"))
        assertNull(BillDetector.accountRef("Paid AED 300 to DU. Customer service 600540000"))
        assertNull(BillDetector.accountRef("Ref 0412345678 AED 300 to DU"))
    }

    @Test fun `varying amounts on varying days are one monthly bill`() {
        val ledger = listOf(
            tx(1, "E& TELECOM CORP", LocalDate.of(2026, 8, 3), "168.41"),
            tx(2, "E& TELECOM CORP", LocalDate.of(2026, 9, 17), "442.58"),
            tx(3, "E& TELECOM CORP", LocalDate.of(2026, 10, 9), "599.73"),
            tx(4, "E& TELECOM CORP", LocalDate.of(2026, 11, 12), "210.00"),
        )
        val bill = BillDetector.detect(ledger, today, utc).single()
        assertEquals("etisalat", bill.providerKey)
        assertEquals(BigDecimal("168.41"), bill.minAmount)
        assertEquals(BigDecimal("599.73"), bill.maxAmount)
        assertEquals(BigDecimal("326.29"), bill.typicalAmount)
        assertEquals(9, bill.typicalDay)
        assertEquals(1, bill.paymentsPerMonth)
        assertNull(bill.accountRef)
    }

    @Test fun `two lines with numbers in the SMS are two bills, without numbers one bill with two payments`() {
        val months = listOf(9, 10, 11)
        val withRefs = months.flatMap { m ->
            listOf(
                tx(m * 10L, "DU", LocalDate.of(2026, m, 5), "150.00", "Payment received for 0551234567"),
                tx(m * 10L + 1, "DU", LocalDate.of(2026, m, 8), "320.00", "Payment received for 0509998910"),
            )
        }
        val two = BillDetector.detect(withRefs, today, utc)
        assertEquals(listOf("4567", "8910"), two.map { it.accountRef })

        val noRefs = withRefs.map { it.copy(rawMessage = null) }
        val one = BillDetector.detect(noRefs, today, utc).single()
        assertEquals(2, one.paymentsPerMonth)
        assertEquals(BigDecimal("470.00"), one.typicalAmount)
    }

    @Test fun `two of the last four months is not enough unless the SMS says bill`() {
        val sparse = listOf(
            tx(1, "DEWA", LocalDate.of(2026, 10, 3), "300.00"),
            tx(2, "DEWA", LocalDate.of(2026, 11, 3), "320.00"),
        )
        assertTrue(BillDetector.detect(sparse, today, utc).isEmpty())
        val hinted = sparse.map { it.copy(rawMessage = "Your DEWA bill has been paid") }
        assertEquals(1, BillDetector.detect(hinted, today, utc).size)
    }

    @Test fun `toBill is monthly on the usual day and not in the past`() {
        val detected = BillDetector.DetectedBill(
            providerKey = "etisalat", displayName = "E& TELECOM CORP", accountRef = "4567", currencyCode = "AED",
            typicalAmount = BigDecimal("300.00"), minAmount = BigDecimal("168.41"), maxAmount = BigDecimal("599.73"),
            paymentsPerMonth = 1, typicalDay = 9, lastPaidMillis = millis(LocalDate.of(2026, 11, 12)),
        )
        val bill = BillDetector.toBill(detected, millis(today), utc)
        assertEquals(BillRecurrence.MONTHLY, bill.recurrence)
        assertEquals(LocalDate.of(2026, 12, 9).atStartOfDay(utc).toInstant().toEpochMilli(), bill.nextDueDateMillis)
        assertEquals("etisalat", bill.providerKey)
        assertEquals("4567", bill.accountRef)
        assertEquals(9, bill.dueDayAnchor)
        assertTrue(BillDetector.tracks(bill, detected))
        assertFalse(BillDetector.tracks(bill.copy(accountRef = "8910"), detected))
    }

    private fun bill(due: LocalDate, ref: String? = null, lastPaid: LocalDate? = null, id: Long = 1) = Bill(
        id = id, name = "e&", amount = BigDecimal("300.00"), currencyCode = "AED", recurrence = BillRecurrence.MONTHLY,
        nextDueDateMillis = due.atStartOfDay(utc).toInstant().toEpochMilli(), createdAt = 0, dueDayAnchor = due.dayOfMonth,
        providerKey = "etisalat", accountRef = ref, lastPaidMillis = lastPaid?.let(::millis),
    )

    @Test fun `history lists a bills own line newest first, candidates are number-less payments`() {
        val numbered = tx(1, "E& TELECOM CORP", LocalDate.of(2026, 10, 20), "300", "paid for 0501234567")
        val plainRecent = tx(2, "E& TELECOM CORP", LocalDate.of(2026, 9, 20), "310")
        val plainOld = tx(3, "E& TELECOM CORP", LocalDate.of(2024, 1, 20), "310")
        val otherLine = tx(4, "E& TELECOM CORP", LocalDate.of(2026, 8, 20), "300", "paid for 0509999999")
        val otherProvider = tx(5, "DEWA", LocalDate.of(2026, 9, 21), "310")
        val all = listOf(plainRecent, numbered, plainOld, otherLine, otherProvider)
        val line = bill(LocalDate.of(2026, 12, 9), ref = "4567")
        assertEquals(listOf(1L), BillHistory.paymentsFor(line, all).map { it.id })
        assertEquals(listOf(2L), BillHistory.candidates(line, all, millis(today)).map { it.id })
        val noLine = bill(LocalDate.of(2026, 12, 9))
        assertEquals(listOf(2L, 3L), BillHistory.paymentsFor(noLine, all).map { it.id })
        assertTrue(BillHistory.candidates(noLine, all, millis(today)).isEmpty())
    }

    @Test fun `a late payment of any amount pays the cycle and advances the bill`() {
        val paid = tx(9, "E& TELECOM CORP", LocalDate.of(2026, 11, 19), "442.58")
        val result = BillAutoMatch.match(listOf(bill(LocalDate.of(2026, 11, 9))), paid, utc)!!
        assertEquals(LocalDate.of(2026, 12, 9).atStartOfDay(utc).toInstant().toEpochMilli(), result.nextDueDateMillis)
        assertEquals(BigDecimal("442.58"), result.amount)
        assertEquals(paid.timestampMillis, result.lastPaidMillis)
    }

    @Test fun `a second payment in the same cycle is ignored`() {
        val after = bill(LocalDate.of(2026, 12, 9), lastPaid = LocalDate.of(2026, 11, 12))
        val second = tx(10, "E& TELECOM CORP", LocalDate.of(2026, 11, 20), "100.00")
        assertNull(BillAutoMatch.match(listOf(after), second, utc))
    }

    @Test fun `a payment for another line or another provider pays nothing`() {
        val line = bill(LocalDate.of(2026, 11, 9), ref = "4567")
        val other = tx(11, "E& TELECOM CORP", LocalDate.of(2026, 11, 10), "100.00", "paid for 0509998910")
        assertNull(BillAutoMatch.match(listOf(line), other, utc))
        assertNull(BillAutoMatch.match(listOf(line), tx(12, "DEWA", LocalDate.of(2026, 11, 10), "100.00"), utc))
        val same = tx(13, "E& TELECOM CORP", LocalDate.of(2026, 11, 10), "100.00", "paid for 0551234567")
        assertEquals(1L, BillAutoMatch.match(listOf(line, bill(LocalDate.of(2026, 11, 9), ref = "8910", id = 2)), same, utc)!!.id)
    }

    @Test fun `a payment months after a forgotten due date pays the current cycle`() {
        val stale = bill(LocalDate.of(2026, 6, 9))
        val paid = tx(14, "E& TELECOM CORP", LocalDate.of(2026, 11, 10), "200.00")
        val result = BillAutoMatch.match(listOf(stale), paid, utc)!!
        assertEquals(LocalDate.of(2026, 12, 9).atStartOfDay(utc).toInstant().toEpochMilli(), result.nextDueDateMillis)
    }

    @Test fun `a payment far before the due date pays nothing`() {
        val early = tx(15, "E& TELECOM CORP", LocalDate.of(2026, 10, 1), "200.00")
        assertNull(BillAutoMatch.match(listOf(bill(LocalDate.of(2026, 11, 9))), early, utc))
    }

    @Test fun `a payment recorded twice counts once under the receipt's line, the other line stays separate`() {
        val ledger = listOf(9, 10, 11).flatMap { m ->
            listOf(
                // Line A: bank SMS + du receipt for the same payment.
                tx(m * 10L, "DU", LocalDate.of(2026, m, 5), "150.00").copy(accountId = 3),
                tx(m * 10L + 1, "du", LocalDate.of(2026, m, 5), "150.00", "Payment received for 0551234567"),
                // Line B: bank SMS only.
                tx(m * 10L + 2, "DU", LocalDate.of(2026, m, 20), "320.00").copy(accountId = 3),
            )
        }
        val pairs = BillDuplicateFinder.pairs(ledger)
        assertEquals(3, pairs.size)
        assertTrue(pairs.all { it.ref == "4567" && it.keep.accountId == 3L })

        val bills = BillDetector.detect(ledger, today, utc)
        assertEquals(2, bills.size)
        val lineA = bills.single { it.accountRef == "4567" }
        assertEquals(BigDecimal("150.00"), lineA.typicalAmount)
        assertEquals(1, lineA.paymentsPerMonth)
        val lineB = bills.single { it.accountRef == null }
        assertEquals(BigDecimal("320.00"), lineB.typicalAmount)
        assertEquals(1, lineB.paymentsPerMonth)
    }

    @Test fun `duplicates need the same provider, amount and day`() {
        val receipt = tx(1, "du", LocalDate.of(2026, 11, 5), "150.00", "Payment received for 0551234567")
        assertTrue(BillDuplicateFinder.pairs(listOf(receipt, tx(2, "DU", LocalDate.of(2026, 11, 5), "151.00"))).isEmpty())
        assertTrue(BillDuplicateFinder.pairs(listOf(receipt, tx(3, "DU", LocalDate.of(2026, 11, 7), "150.00"))).isEmpty())
        assertTrue(BillDuplicateFinder.pairs(listOf(receipt, tx(4, "DEWA", LocalDate.of(2026, 11, 5), "150.00"))).isEmpty())
    }

    @Test fun `a stored bill line wins over the SMS text`() {
        val merged = tx(1, "DU", LocalDate.of(2026, 11, 5), "150.00").copy(billRef = "4567")
        assertEquals("4567", BillDetector.lineOf(merged))
    }

    @Test fun `a number-less payment pays the number-less bill, not the numbered line`() {
        val lineA = bill(LocalDate.of(2026, 11, 9), ref = "4567", id = 1).copy(providerKey = "du")
        val lineB = bill(LocalDate.of(2026, 11, 20), id = 2).copy(providerKey = "du")
        val bankOnly = tx(20, "DU", LocalDate.of(2026, 11, 18), "320.00")
        assertEquals(2L, BillAutoMatch.match(listOf(lineA, lineB), bankOnly, utc)!!.id)
    }

    @Test fun `the bank copy of a numbered payment is ignored`() {
        val paidA = bill(LocalDate.of(2026, 12, 9), ref = "4567", lastPaid = LocalDate.of(2026, 11, 9), id = 1)
            .copy(amount = BigDecimal("150.00"), providerKey = "du")
        val lineB = bill(LocalDate.of(2026, 11, 20), id = 2).copy(providerKey = "du")
        val bankCopy = tx(21, "DU", LocalDate.of(2026, 11, 9), "150.00")
        assertNull(BillAutoMatch.match(listOf(paidA, lineB), bankCopy, utc))
    }

    @Test fun `a line learned after matching moves the payment to the numbered bill`() {
        val lineA = bill(LocalDate.of(2026, 11, 9), ref = "4567", id = 1).copy(providerKey = "du")
        // The bank SMS came first and paid line B by mistake.
        val paidAt = LocalDate.of(2026, 11, 10)
        val wronglyPaidB = bill(LocalDate.of(2026, 12, 20), lastPaid = paidAt, id = 2).copy(providerKey = "du")
        val tx = tx(22, "DU", paidAt, "150.00").copy(billRef = "4567")
        val changed = BillAutoMatch.reassign(listOf(lineA, wronglyPaidB), tx, utc).associateBy { it.id }
        assertEquals(LocalDate.of(2026, 11, 20).atStartOfDay(utc).toInstant().toEpochMilli(), changed.getValue(2).nextDueDateMillis)
        assertNull(changed.getValue(2).lastPaidMillis)
        assertEquals(LocalDate.of(2026, 12, 9).atStartOfDay(utc).toInstant().toEpochMilli(), changed.getValue(1).nextDueDateMillis)
    }

    // 0.189.0: a bill the user wrote, and the payee it learned.

    private fun rent(due: LocalDate, every: BillRecurrence? = BillRecurrence.MONTHLY, lastPaid: LocalDate? = null, amount: String = "5000", id: Long = 1) =
        bill(due, lastPaid = lastPaid, id = id).copy(name = "Rent", amount = BigDecimal(amount), recurrence = every, providerKey = null, payee = "Emaar Properties")

    private fun dueOf(bill: Bill?) = bill?.let { java.time.Instant.ofEpochMilli(it.nextDueDateMillis).atZone(utc).toLocalDate() }

    @Test fun `a payment to the learned payee marks the bill paid and keeps its amount`() {
        val due = LocalDate.of(2026, 11, 20)
        val paid = BillAutoMatch.match(listOf(rent(due)), tx(1, "EMAAR PROPERTIES", LocalDate.of(2026, 11, 18), "5150"), utc)
        assertEquals(LocalDate.of(2026, 12, 20), dueOf(paid))
        assertEquals(BigDecimal("5000"), paid!!.amount)
        assertEquals(millis(LocalDate.of(2026, 11, 18)), paid.lastPaidMillis)
    }

    @Test fun `a small purchase, another payee, a refund or a hidden row is not the bill`() {
        val bills = listOf(rent(LocalDate.of(2026, 11, 20)))
        val day = LocalDate.of(2026, 11, 20)
        assertNull(BillAutoMatch.match(bills, tx(1, "Emaar Properties", day, "120"), utc))
        assertNull(BillAutoMatch.match(bills, tx(1, "Nakheel", day, "5000"), utc))
        assertNull(BillAutoMatch.match(bills, tx(1, "Emaar Properties", day, "5000").copy(direction = TransactionDirection.CREDIT), utc))
        assertNull(BillAutoMatch.match(bills, tx(1, "Emaar Properties", day, "5000").copy(historyOnly = true), utc))
        assertNull(BillAutoMatch.match(bills, tx(1, "Emaar Properties", day, "5000").copy(currencyCode = "USD"), utc))
        assertNull("a one-off is the user's to close", BillAutoMatch.match(listOf(rent(day, every = null)), tx(1, "Emaar Properties", day, "5000"), utc))
    }

    @Test fun `a second payment in the same month does not pay the next one`() {
        val bills = listOf(rent(LocalDate.of(2026, 12, 20), lastPaid = LocalDate.of(2026, 11, 19)))
        assertNull(BillAutoMatch.match(bills, tx(2, "Emaar Properties", LocalDate.of(2026, 11, 25), "5000"), utc))
    }

    @Test fun `a weekly bill is paid every week`() {
        val bills = listOf(rent(LocalDate.of(2026, 11, 20), every = BillRecurrence.WEEKLY, lastPaid = LocalDate.of(2026, 11, 13), amount = "200"))
        assertEquals(LocalDate.of(2026, 11, 27), dueOf(BillAutoMatch.match(bills, tx(2, "Emaar Properties", LocalDate.of(2026, 11, 20), "200"), utc)))
    }

    @Test fun `two bills to one payee, the closer amount is paid`() {
        val due = LocalDate.of(2026, 11, 20)
        val bills = listOf(rent(due, id = 1), rent(due, amount = "3000", id = 2))
        assertEquals(2L, BillAutoMatch.match(bills, tx(1, "Emaar Properties", due, "3100"), utc)!!.id)
    }

    @Test fun `the history of a learned payee lists its payments`() {
        val rows = listOf(
            tx(1, "Emaar Properties", LocalDate.of(2026, 9, 20), "5000"), tx(2, "EMAAR PROPERTIES", LocalDate.of(2026, 10, 20), "5000"),
            tx(3, "Emaar Properties", LocalDate.of(2026, 10, 25), "60"), tx(4, "Carrefour", LocalDate.of(2026, 10, 26), "5000"),
        )
        assertEquals(listOf(2L, 1L), BillHistory.paymentsFor(rent(LocalDate.of(2026, 11, 20)), rows).map { it.id })
        assertTrue(BillHistory.paymentsFor(rent(LocalDate.of(2026, 11, 20)).copy(payee = null), rows).isEmpty())
    }

    @Test
    fun `a provider is recognised the same way however often it is asked`() {
        repeat(3) {
            assertEquals("du", BillDetector.providerKey("DU TELECOM"))
            assertEquals("du", BillDetector.providerKey("  du telecom "))
            assertEquals("etisalat", BillDetector.providerKey("E& UAE"))
            assertNull(BillDetector.providerKey("DU Google Payment"))
            assertNull(BillDetector.providerKey("Dubai Duty Free"))
            assertNull(BillDetector.providerKey("   "))
            assertNull(BillDetector.providerKey(null))
        }
    }
}
