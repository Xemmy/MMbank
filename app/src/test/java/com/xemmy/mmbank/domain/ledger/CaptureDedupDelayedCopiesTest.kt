package com.xemmy.mmbank.domain.ledger

import com.xemmy.mmbank.domain.ledger.CaptureDedupPolicy.Side
import com.xemmy.mmbank.domain.model.ReportedBalanceKind.ACCOUNT_BALANCE
import com.xemmy.mmbank.domain.model.TransactionSource
import com.xemmy.mmbank.domain.model.TransactionSource.PUSH_NOTIFICATION
import com.xemmy.mmbank.domain.model.TransactionSource.SMS
import java.math.BigDecimal
import java.time.LocalDateTime
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * One payment, several delivery channels (0.144.0): Google Messages' copy of the SMS and the
 * bank app's push, at once or hours apart when a path was down; and the guards that keep two
 * real back-to-back payments apart.
 */
class CaptureDedupDelayedCopiesTest {

    private val messages = "com.google.android.apps.messaging"
    private val bankApp = "com.adcb.nextgen"
    private val min = 60_000L
    private val hour = 60 * min

    /** 21:14 on the bank's clock, read as UTC (printed times are only ever compared with each other). */
    private val t0 = LocalDateTime.of(2026, 11, 17, 17, 14).toInstant(ZoneOffset.UTC).toEpochMilli()

    private fun adcb(clock: String) =
        "تم بنجاح تسجيل طلبك للتحويل النقدي عن طريق خدمة الإنترنت المصرفية الشخصية ل AED1745.00 " +
            "من حسابك رقم XXX520001 بتاريخ. Nov 17 2026 $clock"

    /** The Messages app keeps the SMS's line breaks. */
    private fun adcbMessages(clock: String) = adcb(clock).replace("الشخصية ", "الشخصية\n").replace("رقم ", "رقم\n")

    private fun push(app: String, text: String, copies: List<CaptureCopies.Copy> = emptyList()) =
        Side(PUSH_NOTIFICATION, text, null, sender = app, copies = copies)

    private fun dup(existing: Side, at: Long, incoming: Side, incomingAt: Long) =
        CaptureDedupPolicy.isDuplicate(existing, at, incoming, incomingAt)

    // --- the reported pair ---

    @Test fun messagesCopyAndBankAppPushForOneTransferAreOne() {
        val a = push(messages, adcbMessages("09:14PM"))
        val b = push(bankApp, adcb("09:14PM"))
        assertTrue(dup(a, t0, b, t0))
        assertTrue(dup(b, t0, a, t0))
    }

    @Test fun twoAppsWithDifferentTextWithinTwoMinutesAreOne() {
        assertTrue(dup(push(messages, "AED 1745.00 sent"), t0, push(bankApp, "Transfer of 1,745 done"), t0 + min))
    }

    @Test fun oneAppSendingDifferentTextIsTwoPayments() {
        assertFalse(dup(push(bankApp, "AED 1745.00 sent ref 1"), t0, push(bankApp, "AED 1745.00 sent ref 2"), t0 + min))
    }

    // --- layout never makes a redelivery look new ---

    @Test fun spacingBidiMarksAndArabicDigitsAreOneRedelivery() {
        val a = push(bankApp, "AED 4 at Salik")
        val b = push(bankApp, "AED ٤ at‏  Salik\n")
        assertTrue(dup(a, t0, b, t0 + 30_000))
    }

    // --- an outage on one path: the copy arrives hours late ---

    @Test fun dataOffTheSmsComesOnTimeAndTheAppPushHoursLater() {
        val sms = Side(SMS, adcb("09:14PM"), null, sender = "ADCB")
        val late = push(bankApp, adcb("09:14PM"))
        assertTrue(dup(sms, t0, late, t0 + 5 * hour))
    }

    @Test fun noSignalTheAppPushComesFirstAndTheMessagesCopyLater() {
        val first = push(bankApp, adcb("09:14PM"))
        val late = push(messages, adcbMessages("09:14PM"))
        assertTrue(dup(first, t0, late, t0 + 3 * hour))
    }

    @Test fun aCopyAnotherDayLaterIsStillTiedByWhatTheBankPrinted() {
        val first = push(messages, adcbMessages("09:14PM"))
        assertTrue(dup(first, t0, push(bankApp, "تم تسجيل الطلب AED1745.00 Nov 17 2026 09:14PM"), t0 + 40 * hour))
        assertFalse(dup(first, t0, push(bankApp, adcb("09:14PM")), t0 + 80 * hour))
    }

    @Test fun twoTransfersDuringAnOutageEachTakeTheirOwnLatePush() {
        val rowA = push(messages, adcbMessages("09:14PM"))
        val rowB = push(messages, adcbMessages("10:15PM"))
        // The two Messages copies are two payments (one copy per channel).
        assertFalse(dup(rowA, t0, rowB, t0 + 7 * min))
        val pushA = push(bankApp, adcb("09:14PM"))
        val pushB = push(bankApp, adcb("10:15PM"))
        val later = t0 + 5 * hour
        assertTrue(dup(rowA, t0, pushA, later))
        assertFalse(dup(rowB, t0 + 7 * min, pushA, later))
        assertTrue(dup(rowB, t0 + 7 * min, pushB, later))
        assertFalse(dup(rowA, t0, pushB, later))
    }

    @Test fun sameWordsButADifferentBalanceAreTwoPayments() {
        val a = Side(PUSH_NOTIFICATION, "Debit AED 50 ref", null, sender = messages, reportedBalance = BigDecimal("1000.00"), reportedBalanceKind = ACCOUNT_BALANCE)
        val b = Side(PUSH_NOTIFICATION, "Debit AED 50 ref", null, sender = bankApp, reportedBalance = BigDecimal("950.00"), reportedBalanceKind = ACCOUNT_BALANCE)
        assertFalse(dup(a, t0, b, t0 + 30_000))
        assertFalse(dup(a, t0, b, t0 + 5 * hour))
    }

    @Test fun theSamePrintedBalanceTiesALateCopyWithNoPrintedTime() {
        val bal = BigDecimal("1300.96")
        val sms = Side(SMS, "Debit AED 50 at X. Bal 1300.96", null, sender = "ADCB", reportedBalance = bal, reportedBalanceKind = ACCOUNT_BALANCE)
        val late = Side(PUSH_NOTIFICATION, "AED 50 spent. Balance 1,300.96", null, sender = bankApp, reportedBalance = BigDecimal("1300.960"), reportedBalanceKind = ACCOUNT_BALANCE)
        assertTrue(dup(sms, t0, late, t0 + 3 * hour))
    }

    @Test fun differentPrintedTimesAreTwoPaymentsEvenWithIdenticalOtherText() {
        assertFalse(dup(push(messages, adcb("09:14PM")), t0, push(bankApp, adcb("10:15PM")), t0 + 30_000))
    }

    @Test fun aLateCopyWithNothingToMatchOnIsNotMergedAtCapture() {
        val a = push(messages, "AED 52.00 spent at CARREFOUR")
        val b = push(bankApp, "Purchase approved: 52 AED Carrefour")
        assertFalse(dup(a, t0, b, t0 + 3 * hour))
        // ... but the Activity review offers it for one-tap confirmation.
        assertTrue(CaptureDedupPolicy.isPossibleDuplicate(a, t0, b, t0 + 3 * hour))
    }

    @Test fun possibleNeedsAnotherChannelAndNoConflict() {
        val a = push(messages, "AED 52.00 spent at CARREFOUR")
        assertFalse(CaptureDedupPolicy.isPossibleDuplicate(a, t0, push(messages, "other"), t0 + 3 * hour))
        assertFalse(CaptureDedupPolicy.isPossibleDuplicate(a, t0, push(bankApp, "x"), t0 + 30 * hour))
        assertFalse(
            CaptureDedupPolicy.isPossibleDuplicate(
                a.copy(cardEnding = "1111"), t0, push(bankApp, "x").copy(cardEnding = "2222"), t0 + hour,
            ),
        )
    }

    // --- sameness of channel ---

    @Test fun aRowThatAlreadyTookTheMessagesCopyRejectsAnotherMessagesSms() {
        val row = push(bankApp, adcb("09:14PM"), copies = listOf(CaptureCopies.Copy("push:$messages", CaptureText.hash(adcbMessages("09:14PM")))))
        // A different message from the Messages channel a minute later is a second payment.
        assertFalse(dup(row, t0, push(messages, adcbMessages("09:15PM")), t0 + min))
        // A redelivery of the very copy it holds merges.
        assertTrue(dup(row, t0, push(messages, adcbMessages("09:14PM")), t0 + min))
    }

    @Test fun twoSmsFromTwoBanksWithDifferentTextAreTwoPayments() {
        val a = Side(SMS, "ADCB: AED 1745.00 debited", null, sender = "ADCB")
        val b = Side(SMS, "FAB: AED 1745.00 debited", null, sender = "FAB")
        assertFalse(dup(a, t0, b, t0 + min))
    }

    @Test fun twoAppsWithTheSameTextTenMinutesApartAreOneButThirteenHoursApartAreTwo() {
        val a = push(messages, "AED 52.00 spent at CARREFOUR")
        val b = push(bankApp, "AED 52.00 spent at CARREFOUR")
        assertTrue(dup(a, t0, b, t0 + 10 * min))
        assertFalse(dup(a, t0, b, t0 + 13 * hour))
    }

    @Test fun aPushWithNoRecordedPackageActsAsAnyPush() {
        val legacy = Side(PUSH_NOTIFICATION, "AED 52.00 spent", null, sender = null)
        // The SMS keeps the carrier time; the legacy push copy of it trails by hours.
        assertTrue(dup(legacy, t0 + 3 * hour, Side(SMS, "AED 52.00 spent", null, sender = "ADCB"), t0))
        assertTrue(dup(legacy, t0, push(bankApp, "AED 52.00 spent"), t0 + 30_000))
        assertFalse(dup(legacy, t0, push(bankApp, "different"), t0 + 30_000))
    }

    @Test fun channelKeys() {
        assertEquals("push:com.adcb.nextgen", CaptureDedupPolicy.channelKey(PUSH_NOTIFICATION, " Com.Adcb.NextGen "))
        assertEquals("push", CaptureDedupPolicy.channelKey(PUSH_NOTIFICATION, null))
        assertEquals("sms", CaptureDedupPolicy.channelKey(SMS, "ADCB"))
        assertEquals("sms", CaptureDedupPolicy.channelKey(SMS, "FAB"))
        assertEquals("manual", CaptureDedupPolicy.channelKey(TransactionSource.MANUAL, null))
    }
}
