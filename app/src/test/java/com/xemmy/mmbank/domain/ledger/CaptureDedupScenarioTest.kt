package com.xemmy.mmbank.domain.ledger

import com.xemmy.mmbank.domain.model.CapturedMessage
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionSource
import com.xemmy.mmbank.domain.parser.BuiltInRules
import com.xemmy.mmbank.domain.parser.TransactionParser
import java.math.BigDecimal
import java.time.LocalDateTime
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The reported case end to end, the way TransactionRepositoryImpl.recordParsed builds it: both
 * notification texts go through the real parser, then their dedup sides through the policy.
 */
class CaptureDedupScenarioTest {

    private val parser = TransactionParser(BuiltInRules.all, fallbackCurrency = "AED")
    private val t0 = LocalDateTime.of(2026, 11, 17, 17, 14).toInstant(ZoneOffset.UTC).toEpochMilli()

    private val appText =
        "تم بنجاح تسجيل طلبك للتحويل النقدي عن طريق خدمة الإنترنت المصرفية الشخصية ل AED1745.00 " +
            "من حسابك رقم XXX520001 بتاريخ. Nov 17 2026 09:14PM"
    private val messagesText = appText.replace("الشخصية ", "الشخصية\n").replace("رقم ", "رقم\n")

    private fun side(sender: String, body: String): Pair<CapturedMessage, CaptureDedupPolicy.Side> {
        val message = CapturedMessage(TransactionSource.PUSH_NOTIFICATION, sender, null, body, t0)
        val parsed = parser.parse(message)
        assertNotNull("the notification must parse", parsed)
        assertEquals("builtin.ar.transfer.out", parsed!!.matchedRuleName)
        assertEquals(0, BigDecimal("1745.00").compareTo(parsed.amount))
        assertEquals("AED", parsed.currencyCode)
        assertEquals(TransactionDirection.DEBIT, parsed.direction)
        assertEquals("XXX520001", parsed.accountNumberSuffix)
        return message to CaptureDedupPolicy.Side(
            message.source, message.body, parsed.accountNumberSuffix, parsed.merchant, sender = message.sender,
            reportedBalance = parsed.reportedBalance, reportedBalanceKind = parsed.reportedBalanceKind,
        )
    }

    @Test fun theReportedGoogleMessagesAndAdcbAppPairIsOnePayment() {
        val (_, google) = side("com.google.android.apps.messaging", messagesText)
        val (_, adcb) = side("com.adcb.nextgen", appText)
        assertTrue(CaptureDedupPolicy.isDuplicate(google, t0, adcb, t0))
        assertTrue(CaptureDedupPolicy.isDuplicate(adcb, t0, google, t0 + 1_000))
    }

    @Test fun theSameHoldsWhenTheAppPushArrivesHoursLate() {
        val (_, google) = side("com.google.android.apps.messaging", messagesText)
        val (_, adcb) = side("com.adcb.nextgen", appText)
        assertTrue(CaptureDedupPolicy.isDuplicate(google, t0, adcb, t0 + 6 * 60 * 60 * 1000L))
    }

    @Test fun aSecondTransferTenMinutesLaterIsAnotherPayment() {
        val (_, google) = side("com.google.android.apps.messaging", messagesText)
        val (_, second) = side("com.adcb.nextgen", appText.replace("09:14PM", "10:18PM"))
        assertFalse(CaptureDedupPolicy.isDuplicate(google, t0, second, t0 + 10 * 60_000L))
        assertFalse(CaptureDedupPolicy.isDuplicate(google, t0, second, t0 + 6 * 60 * 60 * 1000L))
    }
}
