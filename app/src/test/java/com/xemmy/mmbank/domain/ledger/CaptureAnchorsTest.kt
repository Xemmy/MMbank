package com.xemmy.mmbank.domain.ledger

import com.xemmy.mmbank.domain.model.ReportedBalanceKind.ACCOUNT_BALANCE
import com.xemmy.mmbank.domain.model.ReportedBalanceKind.AVAILABLE_CREDIT
import java.math.BigDecimal
import java.time.LocalDateTime
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptureAnchorsTest {
    private val now = LocalDateTime.of(2026, 11, 17, 19, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
    private fun at(h: Int, m: Int) = LocalDateTime.of(2026, 11, 17, h, m).toInstant(ZoneOffset.UTC).toEpochMilli()

    @Test fun adcbMonthFirstTimeIsRead() {
        val p = CaptureAnchors.printedTime("... AED1745.00 من حسابك رقم XXX520001 بتاريخ. Nov 17 2026 09:14PM", now)
        assertEquals(at(21, 14), p?.epochMillis)
        assertTrue(p!!.hasTimeOfDay)
    }

    @Test fun noPrintedTimeIsNull() {
        assertNull(CaptureAnchors.printedTime("AED 52.00 spent at CARREFOUR", now))
        assertNull(CaptureAnchors.printedTime(null, now))
    }

    @Test fun timesAgreeWithinTwoMinutesOnly() {
        val a = CaptureAnchors.Printed(at(21, 14), true)
        assertTrue(CaptureAnchors.timesAgree(a, CaptureAnchors.Printed(at(21, 15), true)))
        assertFalse(CaptureAnchors.timesAgree(a, CaptureAnchors.Printed(at(21, 21), true)))
        assertTrue(CaptureAnchors.timesConflict(a, CaptureAnchors.Printed(at(21, 21), true)))
        assertFalse(CaptureAnchors.timesConflict(a, null))
        assertFalse(CaptureAnchors.timesAgree(a, null))
    }

    @Test fun aDateOnlyConflictsOnlyAcrossDays() {
        val dateOnly = CaptureAnchors.Printed(at(0, 0), false)
        assertFalse(CaptureAnchors.timesConflict(dateOnly, CaptureAnchors.Printed(at(21, 14), true)))
        assertTrue(CaptureAnchors.timesConflict(dateOnly, CaptureAnchors.Printed(at(21, 14) + 24 * 3_600_000L, true)))
        assertFalse(CaptureAnchors.timesAgree(dateOnly, CaptureAnchors.Printed(at(0, 0), false)))
    }

    @Test fun balancesAgreeAndConflictOnlyForTheSameKind() {
        val a = BigDecimal("1300.96")
        assertTrue(CaptureAnchors.balancesAgree(a, ACCOUNT_BALANCE, BigDecimal("1300.960"), ACCOUNT_BALANCE))
        assertFalse(CaptureAnchors.balancesAgree(a, ACCOUNT_BALANCE, BigDecimal("12.00"), ACCOUNT_BALANCE))
        assertTrue(CaptureAnchors.balancesConflict(a, ACCOUNT_BALANCE, BigDecimal("12.00"), ACCOUNT_BALANCE))
        assertFalse(CaptureAnchors.balancesConflict(a, ACCOUNT_BALANCE, BigDecimal("12.00"), AVAILABLE_CREDIT))
        assertFalse(CaptureAnchors.balancesConflict(a, ACCOUNT_BALANCE, null, null))
        assertNotNull(CaptureAnchors.TIME_TOLERANCE_MILLIS)
    }
}
