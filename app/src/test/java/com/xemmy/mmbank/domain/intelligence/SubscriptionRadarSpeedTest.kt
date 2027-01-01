package com.xemmy.mmbank.domain.intelligence

import com.xemmy.mmbank.domain.model.SubscriptionCadence
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionSource
import java.math.BigDecimal
import java.time.ZoneOffset
import java.util.Random
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The radar turns down hopeless starts before walking the charges (0.194.0): at a shop with hundreds of
 * payments the full walk froze the Subscriptions page for seconds. It must still find exactly the same chains.
 */
class SubscriptionRadarSpeedTest {

    private val day = 24L * 60 * 60 * 1000
    private val start = 1_700_000_000_000L

    private fun tx(atMillis: Long, amount: String = "50.00", message: String? = null) = Transaction(
        amount = BigDecimal(amount), currencyCode = "AED", direction = TransactionDirection.DEBIT,
        merchant = "Corner Gym", source = TransactionSource.SMS, timestampMillis = atMillis, rawMessage = message,
    )

    /** The rules as they were written first, one after the other, without any shortcut. */
    private fun plainChain(sorted: List<Transaction>, first: Int, cadence: SubscriptionCadence): Pair<List<Transaction>, Int>? {
        val nominal = cadence.nominalDays
        val tolerance = SubscriptionRadarEngine.toleranceDays(cadence)
        val chain = mutableListOf(sorted[first])
        var misses = 0
        for (i in first + 1 until sorted.size) {
            val gap = (sorted[i].timestampMillis - chain.last().timestampMillis) / day
            when {
                abs(gap - nominal) <= tolerance -> chain += sorted[i]
                abs(gap - 2 * nominal) <= tolerance -> { chain += sorted[i]; misses++ }
                gap < nominal - tolerance -> Unit
                else -> break
            }
        }
        val hinted = chain.any { it.rawMessage?.contains("subscription", ignoreCase = true) == true }
        if (chain.size < (if (hinted) 2 else 3)) return null
        if (misses * 3 > chain.size - 1) return null
        if (chain.size.toDouble() / (sorted.size - first) < 0.6) return null
        if (cadence == SubscriptionCadence.WEEKLY || cadence == SubscriptionCadence.BIWEEKLY) {
            if (chain.size < 4) return null
            val exact = chain.zipWithNext { a, b ->
                val g = (b.timestampMillis - a.timestampMillis) / day
                minOf(abs(g - nominal), abs(g - 2 * nominal))
            }.all { it <= 1 }
            if (!exact) return null
        }
        return chain to misses
    }

    /** Ledgers with a rhythm, a rhythm among other purchases, and none at all. */
    private fun ledgers(random: Random): Sequence<List<Transaction>> = sequence {
        val gaps = listOf(7, 14, 30, 91, 182, 365)
        repeat(400) {
            val size = 2 + random.nextInt(24)
            val gap = gaps[random.nextInt(gaps.size)]
            val wobble = random.nextInt(4)
            var at = start
            val rows = mutableListOf<Transaction>()
            repeat(size) {
                val hint = if (random.nextInt(6) == 0) "Your subscription was renewed" else "Purchase at Corner Gym"
                rows += tx(at, message = hint)
                if (random.nextInt(5) == 0) rows += tx(at + random.nextInt(gap).toLong() * day, amount = "12.00", message = "Purchase")
                val skipped = if (random.nextInt(8) == 0) 2 else 1
                // Whole days and a few hours, so gaps fall on both sides of a full day.
                at += (gap * skipped + random.nextInt(2 * wobble + 1) - wobble) * day + random.nextInt(20) * 3_600_000L - 10 * 3_600_000L
            }
            yield(rows.sortedBy { it.timestampMillis })
        }
        repeat(100) {
            yield(List(2 + random.nextInt(60)) { tx(start + (random.nextDouble() * 400 * day).toLong(), message = "Purchase") }.sortedBy { it.timestampMillis })
        }
    }

    @Test
    fun `every start and cadence gives the chain the full walk gives`() {
        var found = 0
        for (rows in ledgers(Random(11))) {
            for (cadence in SubscriptionCadence.entries) {
                for (first in rows.indices) {
                    val expected = plainChain(rows, first, cadence)
                    val actual = SubscriptionRadarEngine.chainFrom(rows, first, cadence)
                    assertEquals("$cadence from $first of ${rows.size}", expected?.first, actual?.charges)
                    assertEquals(expected?.second, actual?.misses)
                    if (expected != null) found++
                }
            }
        }
        assertTrue("only $found chains: the ledgers are too random to prove anything", found > 1_000)
    }

    /** Far under a second now. The limit is wide, so only the return of the full walk can break it. */
    @Test(timeout = 10_000)
    fun `a shop with thousands of payments is answered quickly`() {
        val message = "Dear customer, your card ending 4821 was used for AED 50.00 at CORNER GYM DUBAI on 23/12/2026. ".repeat(4)
        val random = Random(3)
        val rows = List(4_000) { tx(start + it * day / 3 + random.nextInt(3_600_000), message = message) }
        assertTrue(SubscriptionRadarEngine.detect(rows, ZoneOffset.UTC).isEmpty())
    }
}
