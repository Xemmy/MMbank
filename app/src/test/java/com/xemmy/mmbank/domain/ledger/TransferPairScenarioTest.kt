package com.xemmy.mmbank.domain.ledger

import com.xemmy.mmbank.domain.ledger.CaptureDedupPolicy.Side
import com.xemmy.mmbank.domain.model.Account
import com.xemmy.mmbank.domain.model.AccountType
import com.xemmy.mmbank.domain.model.CapturedMessage
import com.xemmy.mmbank.domain.model.ReportedBalanceKind
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionSource
import com.xemmy.mmbank.domain.model.TransactionSource.PUSH_NOTIFICATION
import com.xemmy.mmbank.domain.model.TransactionSource.SMS
import com.xemmy.mmbank.domain.parser.BuiltInRules
import com.xemmy.mmbank.domain.parser.TransactionParser
import java.math.BigDecimal
import java.time.LocalDateTime
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * One transfer, two messages (the order and the deduction), each possibly through the SMS inbox,
 * the SMS app's notification and the bank's own app: always one payment. Captures are replayed the
 * way TransactionRepositoryImpl.recordParsed does it: the first row the policy calls a duplicate
 * takes the copy (and what the other half of the transfer knows), otherwise a row is added.
 */
class TransferPairScenarioTest {

    private val parser = TransactionParser(BuiltInRules.all, fallbackCurrency = "AED")
    private val t0 = LocalDateTime.of(2026, 11, 17, 17, 14).toInstant(ZoneOffset.UTC).toEpochMilli()
    private val sec = 1_000L
    private val min = 60 * sec

    private class Channel(val source: TransactionSource, val sender: String)

    private val sms = Channel(SMS, "ADCB")
    private val messagesApp = Channel(PUSH_NOTIFICATION, "com.google.android.apps.messaging")
    private val bankApp = Channel(PUSH_NOTIFICATION, "com.adcb.nextgen")
    private val channels = listOf(sms, messagesApp, bankApp)

    private fun order(clock: String = "09:14PM") =
        "تم بنجاح تسجيل طلبك للتحويل النقدي عن طريق خدمة الإنترنت المصرفية الشخصية ل AED1745.00 " +
            "من حسابك رقم XXX300300 بتاريخ. Nov 17 2026 $clock"

    private fun deduction(balance: String = "20000.00") =
        "تم بنجاح إنجاز المعاملة رقم: Dr. مبلغ: AED 1745.00 على حسابك رقم. XXX300300 والرصيد المتاح هو AED $balance."

    private val englishOrder = "You have sent AED 500.00 to Sara Ali."
    private val englishDeduction =
        "AED 500.00 has been debited from your account XXX300300. Available balance is AED 9,000.00"

    private class Row(var side: Side, var at: Long, var copies: String? = null) {
        fun current() = side.copy(copies = CaptureCopies.parse(copies))
    }

    private inner class Phone {
        val rows = mutableListOf<Row>()

        fun capture(channel: Channel, body: String, at: Long) {
            val message = CapturedMessage(channel.source, channel.sender, null, body, at)
            val parsed = parser.parse(message)
            assertNotNull("must parse: $body", parsed)
            assertEquals(body, TransactionDirection.DEBIT, parsed!!.direction)
            val incoming = Side(
                channel.source, body, parsed.accountNumberSuffix, parsed.merchant, sender = channel.sender,
                reportedBalance = parsed.reportedBalance, reportedBalanceKind = parsed.reportedBalanceKind,
                direction = parsed.direction,
            )
            val row = rows.firstOrNull { CaptureDedupPolicy.isDuplicate(it.current(), it.at, incoming, at) }
            if (row == null) {
                rows += Row(incoming, at)
                return
            }
            CaptureDedupPolicy.fromOtherHalf(row.current(), row.at, incoming, at)?.let { taken ->
                row.side = row.side.copy(
                    merchant = taken.merchant ?: row.side.merchant,
                    reportedBalance = taken.balance ?: row.side.reportedBalance,
                    reportedBalanceKind = if (taken.balance != null) taken.balanceKind else row.side.reportedBalanceKind,
                )
                row.at = taken.at ?: row.at
            }
            row.copies = CaptureCopies.append(row.copies, incoming.ownCopy())
        }
    }

    private fun <T> permutations(items: List<T>): List<List<T>> =
        if (items.size <= 1) listOf(items)
        else items.indices.flatMap { i -> permutations(items.filterIndexed { j, _ -> j != i }).map { listOf(items[i]) + it } }

    @Test fun theOrderAndTheDeductionAreOnePaymentInEitherOrder() {
        for ((first, second) in listOf(order() to deduction(), englishOrder to englishDeduction)) {
            for (pair in listOf(first to second, second to first)) {
                val phone = Phone()
                phone.capture(sms, pair.first, t0)
                phone.capture(sms, pair.second, t0 + 40 * sec)
                assertEquals(pair.toString(), 1, phone.rows.size)
            }
        }
    }

    @Test fun everyMessageThroughEveryChannelInAnyOrderIsOnePayment() {
        for ((first, second) in listOf(order() to deduction(), englishOrder to englishDeduction)) {
            val captures = channels.flatMap { listOf(it to first, it to second) }
            for (arrival in permutations(captures)) {
                val phone = Phone()
                arrival.forEachIndexed { i, (channel, body) -> phone.capture(channel, body, t0 + i * 20 * sec) }
                assertEquals(arrival.joinToString { "${it.first.sender}:${it.second.take(20)}" }, 1, phone.rows.size)
            }
        }
    }

    @Test fun theSecondMessageMayBeSomeMinutesBehind() {
        for ((first, second) in listOf(order() to deduction(), englishOrder to englishDeduction)) {
            val phone = Phone()
            phone.capture(sms, first, t0)
            phone.capture(sms, second, t0 + 4 * min)
            phone.capture(messagesApp, second, t0 + 7 * min)
            phone.capture(bankApp, second, t0 + 7 * min + 5 * sec)
            phone.capture(bankApp, first, t0 + 7 * min + 9 * sec)
            phone.capture(sms, second, t0 + 7 * min + 20 * sec)
            assertEquals(first, 1, phone.rows.size)
        }
    }

    @Test fun aLateCopyFindsThePaymentThatTookItsNameFromTheOtherHalf() {
        val phone = Phone()
        phone.capture(sms, englishDeduction, t0)
        phone.capture(sms, englishOrder, t0 + 30 * sec)
        assertEquals("Sara Ali", phone.rows.single().side.merchant)
        phone.capture(bankApp, englishDeduction, t0 + 3 * 60 * min)
        phone.capture(messagesApp, englishOrder, t0 + 3 * 60 * min + sec)
        assertEquals(1, phone.rows.size)
    }

    @Test fun aPairStoredBeforeThisReleaseStillTakesTheOtherHalf() {
        val phone = Phone()
        // Copies written by an older version say nothing about their half.
        val stored = "push:com.adcb.nextgen|${CaptureText.hash(order())}"
        phone.rows += Row(
            Side(SMS, order(), "XXX300300", sender = "ADCB", direction = TransactionDirection.DEBIT), t0, stored,
        )
        phone.capture(bankApp, deduction(), t0 + 20 * sec)
        assertEquals(1, phone.rows.size)
    }

    @Test fun twoEqualTransfersStayTwo() {
        val a = order("09:14PM") to deduction("20000.00")
        val b = order("09:15PM") to deduction("18255.00")
        for (arrival in listOf(listOf(a.first, a.second, b.first, b.second), listOf(a.first, b.first, a.second, b.second))) {
            val phone = Phone()
            arrival.forEachIndexed { i, body -> phone.capture(sms, body, t0 + i * 20 * sec) }
            assertEquals(arrival.toString(), 2, phone.rows.size)
        }
    }

    @Test fun twoEqualEnglishTransfersStayTwo() {
        val second = "AED 500.00 has been debited from your account XXX300300. Available balance is AED 8,500.00"
        val phone = Phone()
        phone.capture(sms, englishOrder, t0)
        phone.capture(sms, englishDeduction, t0 + 20 * sec)
        phone.capture(sms, "You have sent AED 500.00 to Omar Haddad.", t0 + 40 * sec)
        phone.capture(sms, second, t0 + 60 * sec)
        assertEquals(2, phone.rows.size)
    }

    @Test fun transfersToTwoPeopleStayTwo() {
        val phone = Phone()
        phone.capture(sms, "AED 500.00 debited from your account for transfer to Omar Haddad", t0)
        phone.capture(sms, englishOrder, t0 + 20 * sec)
        assertEquals(2, phone.rows.size)
    }

    @Test fun messagesFromTwoBanksStayTwo() {
        val phone = Phone()
        phone.capture(sms, englishOrder, t0)
        phone.capture(Channel(SMS, "ENBD"), englishDeduction, t0 + 20 * sec)
        assertEquals(2, phone.rows.size)
    }

    @Test fun differentAccountEndingsStayTwo() {
        val phone = Phone()
        phone.capture(sms, order(), t0)
        phone.capture(sms, deduction().replace("XXX300300", "XXX999002"), t0 + 20 * sec)
        assertEquals(2, phone.rows.size)
    }

    @Test fun aCashWithdrawalAfterATransferIsItsOwnPayment() {
        val phone = Phone()
        phone.capture(sms, englishOrder, t0)
        phone.capture(sms, "ATM cash withdrawal: AED 500.00 debited from your account XXX300300", t0 + 20 * sec)
        assertEquals(2, phone.rows.size)
    }

    @Test fun thePaymentTakesThePrintedBalanceWithItsTime() {
        val phone = Phone()
        phone.capture(sms, order(), t0)
        phone.capture(sms, deduction(), t0 + 6 * min)
        val row = phone.rows.single()
        assertEquals(0, BigDecimal("20000.00").compareTo(row.side.reportedBalance))
        assertEquals(t0 + 6 * min, row.at)

        // A purchase between the two messages is already inside the printed balance: the balance
        // check must compare it at the deduction's time, not the order's.
        val account = Account(
            id = 1, name = "Current", type = AccountType.CHECKING, currencyCode = "AED",
            openingBalance = BigDecimal("21845.00"),
        )
        fun tx(id: Long, amount: String, at: Long, reported: String? = null) = Transaction(
            id = id, accountId = 1, amount = BigDecimal(amount), currencyCode = "AED",
            direction = TransactionDirection.DEBIT, source = SMS, timestampMillis = at,
            reportedBalance = reported?.let(::BigDecimal),
            reportedBalanceKind = reported?.let { ReportedBalanceKind.ACCOUNT_BALANCE },
        )
        val report = IntegrityChecker.check(
            listOf(account),
            listOf(tx(1, "1745.00", row.at, "20000.00"), tx(2, "100.00", t0 + 3 * min)),
            t0 + 10 * min,
            null,
        )
        assertTrue(report.toString(), report.issues.none { it.type == IntegrityChecker.Type.BALANCE_DRIFT })
    }

    @Test fun aDeductionThatArrivedFirstKeepsItsOwnTime() {
        val phone = Phone()
        phone.capture(sms, deduction(), t0)
        phone.capture(sms, order(), t0 + 6 * min)
        assertEquals(t0, phone.rows.single().at)
    }

    @Test fun nothingIsTakenFromAnOrdinaryCopy() {
        val kept = Side(SMS, deduction(), "XXX300300", direction = TransactionDirection.DEBIT)
        val copy = Side(PUSH_NOTIFICATION, deduction(), "XXX300300", "Someone", direction = TransactionDirection.DEBIT)
        assertNull(CaptureDedupPolicy.fromOtherHalf(kept, t0, copy, t0 + sec))
    }
}
