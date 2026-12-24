package com.xemmy.mmbank.domain.ledger

import com.xemmy.mmbank.domain.model.ReportedBalanceKind
import com.xemmy.mmbank.domain.parser.MessageDateExtractor
import java.math.BigDecimal
import java.time.ZoneOffset
import kotlin.math.abs

/**
 * What a bank message itself says about WHEN and AFTER WHAT a payment happened (0.144.0), so a
 * copy that arrived late through another app can still be matched to its payment.
 *
 * A notification is stamped with the moment it reached the phone. When one delivery path is
 * down -- mobile data off while roaming (the SMS arrives, the bank app's push waits for Wi-Fi),
 * or no signal on Wi-Fi (the push arrives, the SMS waits) -- the two copies of one payment can
 * land hours apart, so the arrival gap says nothing. Two facts printed in the text do:
 *  - the event time the bank printed ("Nov 29 2026 10:08PM"). Two printed times are only ever
 *    compared WITH EACH OTHER, never with the phone's clock: abroad the bank still prints UAE
 *    time while the phone runs on local time. Both are read in one fixed zone for that reason;
 *  - the balance the bank printed after the payment. Two payments of one amount from one
 *    account leave different balances.
 */
object CaptureAnchors {

    /** How far two printed times may differ and still be one event (bank SMS vs bank app clocks). */
    const val TIME_TOLERANCE_MILLIS: Long = 2 * 60 * 1000

    private const val DAY_MILLIS: Long = 24 * 60 * 60 * 1000

    data class Printed(val epochMillis: Long, val hasTimeOfDay: Boolean)

    /**
     * The event time printed in [text], read in UTC (only ever compared with another printed
     * time); null when it prints none. [capturedAt] only bounds what is plausible.
     */
    fun printedTime(text: String?, capturedAt: Long): Printed? {
        if (text.isNullOrBlank()) return null
        val found = MessageDateExtractor.extract(text, now = capturedAt, zone = ZoneOffset.UTC) ?: return null
        return Printed(found.epochMillis, found.hasTimeOfDay)
    }

    /** Both print a clock time and the two agree to within [TIME_TOLERANCE_MILLIS]. */
    fun timesAgree(a: Printed?, b: Printed?): Boolean =
        a != null && b != null && a.hasTimeOfDay && b.hasTimeOfDay &&
            abs(a.epochMillis - b.epochMillis) <= TIME_TOLERANCE_MILLIS

    /**
     * Both print a time and they name different events: two clock times more than
     * [tolerance] apart, or (when either prints only a date) different days.
     */
    fun timesConflict(a: Printed?, b: Printed?, tolerance: Long = TIME_TOLERANCE_MILLIS): Boolean {
        if (a == null || b == null) return false
        if (a.hasTimeOfDay && b.hasTimeOfDay) return abs(a.epochMillis - b.epochMillis) > tolerance
        return Math.floorDiv(a.epochMillis, DAY_MILLIS) != Math.floorDiv(b.epochMillis, DAY_MILLIS)
    }

    /** Both print a balance of the same kind and it is the same figure. */
    fun balancesAgree(a: BigDecimal?, aKind: ReportedBalanceKind?, b: BigDecimal?, bKind: ReportedBalanceKind?): Boolean =
        a != null && b != null && aKind == bKind && a.compareTo(b) == 0

    /** Both print a balance of the same kind and the figures differ: two payments. */
    fun balancesConflict(a: BigDecimal?, aKind: ReportedBalanceKind?, b: BigDecimal?, bKind: ReportedBalanceKind?): Boolean =
        a != null && b != null && aKind == bKind && a.compareTo(b) != 0
}
