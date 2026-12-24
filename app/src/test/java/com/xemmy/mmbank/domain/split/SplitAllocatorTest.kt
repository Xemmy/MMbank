package com.xemmy.mmbank.domain.split

import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SplitAllocatorTest {

    // -- splitEqually ------------------------------------------------------

    @Test
    fun `an evenly divisible amount splits without any remainder`() {
        val result = SplitAllocator.splitEqually(BigDecimal("90.00"), listOf("a", "b", "c"))
        assertEquals(BigDecimal("30.00"), result.getValue("a"))
        assertEquals(BigDecimal("30.00"), result.getValue("b"))
        assertEquals(BigDecimal("30.00"), result.getValue("c"))
    }

    @Test
    fun `a remainder cent goes to the first participants in order, never dropped`() {
        val result = SplitAllocator.splitEqually(BigDecimal("10.00"), listOf("a", "b", "c"))
        // 10.00 / 3 = 3.33 with 0.01 left over.
        assertEquals(BigDecimal("3.34"), result.getValue("a"))
        assertEquals(BigDecimal("3.33"), result.getValue("b"))
        assertEquals(BigDecimal("3.33"), result.getValue("c"))
        val sum = result.values.fold(BigDecimal.ZERO) { acc, v -> acc + v }
        assertEquals(0, sum.compareTo(BigDecimal("10.00")))
    }

    @Test
    fun `a single participant gets the whole amount`() {
        val result = SplitAllocator.splitEqually(BigDecimal("42.50"), listOf("a"))
        assertEquals(BigDecimal("42.50"), result.getValue("a"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `splitEqually rejects an empty participant list`() {
        SplitAllocator.splitEqually(BigDecimal("10.00"), emptyList<String>())
    }

    // -- splitByExactAmounts -------------------------------------------------

    @Test
    fun `exact amounts that sum to the total are accepted unchanged`() {
        val amounts = mapOf("a" to BigDecimal("20.00"), "b" to BigDecimal("30.00"))
        assertEquals(amounts, SplitAllocator.splitByExactAmounts(BigDecimal("50.00"), amounts))
    }

    @Test
    fun `exact amounts that don't sum to the total are rejected`() {
        val amounts = mapOf("a" to BigDecimal("20.00"), "b" to BigDecimal("25.00"))
        assertNull(SplitAllocator.splitByExactAmounts(BigDecimal("50.00"), amounts))
    }

    @Test
    fun `empty exact amounts are rejected`() {
        assertNull(SplitAllocator.splitByExactAmounts(BigDecimal("50.00"), emptyMap<String, BigDecimal>()))
    }

    // -- splitByPercentages --------------------------------------------------

    @Test
    fun `percentages summing to 100 split proportionally`() {
        val result = SplitAllocator.splitByPercentages(
            BigDecimal("100.00"),
            mapOf("a" to 25.0, "b" to 75.0),
        )!!
        assertEquals(BigDecimal("25.00"), result.getValue("a"))
        assertEquals(BigDecimal("75.00"), result.getValue("b"))
    }

    @Test
    fun `the last share absorbs rounding so the total always matches exactly`() {
        val result = SplitAllocator.splitByPercentages(
            BigDecimal("10.00"),
            mapOf("a" to 33.33, "b" to 33.33, "c" to 33.34),
        )!!
        val sum = result.values.fold(BigDecimal.ZERO) { acc, v -> acc + v }
        assertEquals(0, sum.compareTo(BigDecimal("10.00")))
    }

    @Test
    fun `percentages that don't sum to 100 are rejected`() {
        assertNull(SplitAllocator.splitByPercentages(BigDecimal("100.00"), mapOf("a" to 40.0, "b" to 40.0)))
    }

    @Test
    fun `thirds and sevenths typed with a decimal or two are close enough to 100`() {
        assertTrue(SplitAllocator.splitByPercentages(BigDecimal("100.00"), mapOf("a" to 50.005, "b" to 49.995)) != null)
        fun each(percent: Double, people: Int) =
            SplitAllocator.splitByPercentages(BigDecimal("1000.00"), (1..people).associateWith { percent })
        // 99.99 was refused: the difference, worked out in binary, came to a hair over 0.01.
        listOf(each(33.33, 3), each(33.3, 3), each(16.67, 6), each(14.3, 7)).forEach { shares ->
            assertEquals(0, BigDecimal("1000.00").compareTo(shares!!.values.reduce { a, b -> a + b }))
        }
        assertNull("33 three times is 99", each(33.0, 3))
        assertNull("100.2", each(16.7, 6))
    }

    // -- splitByAdjustments ---------------------------------------------------

    @Test
    fun `adjustments that net to zero shift shares off the equal split`() {
        val result = SplitAllocator.splitByAdjustments(
            totalAmount = BigDecimal("30.00"),
            participantIds = listOf("a", "b"),
            adjustments = mapOf("a" to BigDecimal("5.00"), "b" to BigDecimal("-5.00")),
        )!!
        assertEquals(BigDecimal("20.00"), result.getValue("a"))
        assertEquals(BigDecimal("10.00"), result.getValue("b"))
    }

    @Test
    fun `a participant missing from adjustments gets no adjustment`() {
        val result = SplitAllocator.splitByAdjustments(
            totalAmount = BigDecimal("30.00"),
            participantIds = listOf("a", "b", "c"),
            adjustments = mapOf("a" to BigDecimal("6.00"), "b" to BigDecimal("-6.00")),
        )!!
        assertEquals(BigDecimal("10.00"), result.getValue("c"))
    }

    @Test
    fun `adjustments that don't net to zero are rejected`() {
        val result = SplitAllocator.splitByAdjustments(
            totalAmount = BigDecimal("30.00"),
            participantIds = listOf("a", "b"),
            adjustments = mapOf("a" to BigDecimal("5.00"), "b" to BigDecimal("-4.00")),
        )
        assertNull(result)
    }

    // -- derivePercentages ----------------------------------------------------

    @Test
    fun `derivePercentages recovers the percentage each amount represents`() {
        val result = SplitAllocator.derivePercentages(
            BigDecimal("100.00"),
            mapOf("a" to BigDecimal("25.00"), "b" to BigDecimal("75.00")),
        )
        assertEquals(25.0, result.getValue("a"), 0.001)
        assertEquals(75.0, result.getValue("b"), 0.001)
    }

    @Test
    fun `derivePercentages is the exact inverse of splitByPercentages`() {
        val original = mapOf("a" to 40.0, "b" to 60.0)
        val amounts = SplitAllocator.splitByPercentages(BigDecimal("250.00"), original)!!
        val recovered = SplitAllocator.derivePercentages(BigDecimal("250.00"), amounts)
        assertEquals(40.0, recovered.getValue("a"), 0.01)
        assertEquals(60.0, recovered.getValue("b"), 0.01)
    }

    @Test
    fun `derivePercentages returns zero for every participant rather than dividing by a non-positive total`() {
        val result = SplitAllocator.derivePercentages(BigDecimal.ZERO, mapOf("a" to BigDecimal("10.00")))
        assertEquals(0.0, result.getValue("a"), 0.001)
    }

    // -- deriveAdjustments ------------------------------------------------------

    @Test
    fun `deriveAdjustments is the exact inverse of splitByAdjustments`() {
        val participants = listOf("a", "b")
        val original = mapOf("a" to BigDecimal("5.00"), "b" to BigDecimal("-5.00"))
        val amounts = SplitAllocator.splitByAdjustments(BigDecimal("30.00"), participants, original)!!
        val recovered = SplitAllocator.deriveAdjustments(BigDecimal("30.00"), participants, amounts)
        assertEquals(0, recovered.getValue("a").compareTo(BigDecimal("5.00")))
        assertEquals(0, recovered.getValue("b").compareTo(BigDecimal("-5.00")))
    }

    @Test
    fun `deriveAdjustments reports zero for an equal share with no adjustment`() {
        val participants = listOf("a", "b", "c")
        val equalShares = SplitAllocator.splitEqually(BigDecimal("30.00"), participants)
        val result = SplitAllocator.deriveAdjustments(BigDecimal("30.00"), participants, equalShares)
        participants.forEach { assertEquals(0, result.getValue(it).compareTo(BigDecimal.ZERO)) }
    }

    // -- other currencies -------------------------------------------------------

    @Test
    fun `dinars are shared to the fils and yen in whole`() {
        val three = listOf("a", "b", "c")
        assertEquals(listOf("3.334", "3.333", "3.333"), SplitAllocator.splitEqually(BigDecimal("10"), three, 3).values.map { it.toPlainString() })
        assertEquals(listOf("334", "333", "333"), SplitAllocator.splitEqually(BigDecimal("1000"), three, 0).values.map { it.toPlainString() })
        val percent = SplitAllocator.splitByPercentages(BigDecimal("10"), mapOf("a" to 12.5, "b" to 87.5), 3)!!
        assertEquals(listOf("1.250", "8.750"), percent.values.map { it.setScale(3).toPlainString() })
    }

    @Test
    fun `a total with more decimals than its currency still adds up`() {
        val shares = SplitAllocator.splitEqually(BigDecimal("10.005"), listOf("a", "b", "c")).values
        assertEquals(0, BigDecimal("10.005").compareTo(shares.fold(BigDecimal.ZERO) { sum, share -> sum + share }))
    }
}
