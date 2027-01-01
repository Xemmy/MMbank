package com.xemmy.mmbank.domain.paylater

import java.math.BigDecimal
import kotlin.math.abs

/**
 * Whether an amount paid is a payment of a split's share (0.203.7). A provider's own message, or a
 * charge that names it, may carry its fee on top ("AED 30.60" for a third of 90.00); any other row has
 * to be the share itself.
 */
object PayLaterAmounts {

    /** What two amounts may differ by and still be the same one. */
    const val SAME = 0.01

    /** The most a provider adds to a payment as its fee. */
    const val FEE = 0.05

    fun fits(paid: BigDecimal, share: BigDecimal, fromProvider: Boolean): Boolean {
        val off = off(paid, share)
        return off >= -SAME && off <= if (fromProvider) FEE else SAME
    }

    /** For choosing between amounts that fit: the share itself first, then the smallest fee. */
    fun rank(paid: BigDecimal, share: BigDecimal): Double = abs(off(paid, share)).let { if (it <= SAME) 0.0 else it }

    /** How far [paid] is from [share], as a part of the share. */
    private fun off(paid: BigDecimal, share: BigDecimal): Double {
        val expected = share.toDouble()
        return if (expected > 0.0) (paid.toDouble() - expected) / expected else Double.MAX_VALUE
    }
}
