package com.xemmy.mmbank.domain.advice

import com.xemmy.mmbank.domain.model.TransactionKind
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MoneyBaselinesTest {

    private val today = LocalDate.of(2026, 12, 8)
    private val categories = listOf(cat(1, "Groceries"), cat(2, "Dining"), cat(3, "Uncategorized"))

    private fun compute(
        txs: List<com.xemmy.mmbank.domain.model.Transaction>,
        window: Int = 6,
        toBase: (com.xemmy.mmbank.domain.model.Transaction) -> Double? = { it.amount.toDouble() },
    ) = MoneyBaselines.compute(txs, categories, toBase, today, UTC, window)

    /** Six complete months, Jun-Nov: income 10,000; need 3000,3000,3000,4000,4000,4000; want 2000,3000,4000,4000,5000,6000. */
    private fun sixMonths(): List<com.xemmy.mmbank.domain.model.Transaction> {
        val need = listOf(3000, 3000, 3000, 4000, 4000, 4000)
        val want = listOf(2000, 3000, 4000, 4000, 5000, 6000)
        return (0 until 6).flatMap { i ->
            val m = 6 + i
            listOf(credit("10000", 2026, m), debit(need[i].toString(), 2026, m, 1), debit(want[i].toString(), 2026, m, 2))
        }
    }

    @Test
    fun `medians of six complete months, the month in progress left out`() {
        // A huge December row must not count: the month is not over.
        val b = compute(sixMonths() + debit("99999", 2026, 12, 2))
        assertEquals(6, b.monthsOfHistory)
        assertEquals(6, b.months.size)
        assertEquals(10_000.0, b.medianIncome, 0.001)
        // Spend per month: 5000, 6000, 7000, 8000, 9000, 10000 -> median (7000 + 8000) / 2.
        assertEquals(7_500.0, b.medianSpend, 0.001)
        // Need: sorted 3000,3000,3000,4000,4000,4000 -> 3500. Want: 2000,3000,4000,4000,5000,6000 -> 4000.
        assertEquals(3_500.0, b.medianNeed, 0.001)
        assertEquals(4_000.0, b.medianWant, 0.001)
        assertEquals(0.0, b.medianUnclassified, 0.001)
        assertEquals(2_500.0, b.medianSurplus, 0.001)
        assertEquals(0.25, b.savingsRate!!, 0.0001)
    }

    @Test
    fun `history shorter than the window counts from the first month with a row`() {
        val b = compute(
            listOf(
                credit("6000", 2026, 10), debit("3000", 2026, 10, 1),
                credit("8000", 2026, 11), debit("5000", 2026, 11),
            ),
        )
        assertEquals(2, b.monthsOfHistory)
        assertEquals(7_000.0, b.medianIncome, 0.001)
        assertEquals(4_000.0, b.medianSpend, 0.001)
        // The November purchase has no category, so it is unclassified, not a need or want.
        assertEquals(2_500.0, b.medianUnclassified, 0.001)
    }

    @Test
    fun `a smaller window keeps only the latest months`() {
        val b = compute(sixMonths(), window = 3)
        assertEquals(3, b.monthsOfHistory)
        // Sep, Oct, Nov spend: 8000, 9000, 10000.
        assertEquals(9_000.0, b.medianSpend, 0.001)
    }

    @Test
    fun `nothing before the current month means no baseline`() {
        val b = compute(listOf(debit("500", 2026, 12), credit("9000", 2026, 12)))
        assertEquals(0, b.monthsOfHistory)
        assertTrue(b.months.isEmpty())
        assertEquals(null, b.savingsRate)
        assertEquals(MoneyBaselines.EMPTY, compute(emptyList()))
    }

    @Test
    fun `refunds net off spending, and transfers and hidden rows are ignored`() {
        val b = compute(
            listOf(
                credit("5000", 2026, 11),
                debit("1000", 2026, 11, 1),
                credit("300", 2026, 11, kind = TransactionKind.REFUND),
                debit("2000", 2026, 11, 2, kind = TransactionKind.TRANSFER),
                debit("777", 2026, 11, 2, excluded = true),
            ),
        )
        assertEquals(1, b.monthsOfHistory)
        assertEquals(700.0, b.medianSpend, 0.001)
        assertEquals(5_000.0, b.medianIncome, 0.001)
    }

    @Test
    fun `the uncategorized bucket and a missing category are both unclassified`() {
        val b = compute(
            listOf(
                credit("5000", 2026, 11),
                debit("100", 2026, 11, 3), // the seeded "Uncategorized" row
                debit("200", 2026, 11, null),
                debit("300", 2026, 11, 1),
            ),
        )
        assertEquals(600.0, b.medianSpend, 0.001)
        assertEquals(300.0, b.medianUnclassified, 0.001)
        assertEquals(300.0, b.medianNeed, 0.001)
    }

    @Test
    fun `rows that cannot be converted are left out and counted`() {
        val b = compute(
            listOf(credit("5000", 2026, 11), debit("100", 2026, 11, 1), debit("999", 2026, 11, 1, currency = "XYZ")),
            toBase = { if (it.currencyCode == "XYZ") null else it.amount.toDouble() },
        )
        assertEquals(1, b.unconvertedRows)
        assertEquals(100.0, b.medianSpend, 0.001)
    }

    @Test
    fun `an explicit kind overrides the name default`() {
        val b = compute(
            listOf(credit("5000", 2026, 11), debit("400", 2026, 11, 2)),
            window = 6,
        )
        assertEquals(400.0, b.medianWant, 0.001)
        val overridden = MoneyBaselines.compute(
            listOf(credit("5000", 2026, 11), debit("400", 2026, 11, 2)),
            categories, { it.amount.toDouble() }, today, UTC, 6, mapOf(2L to SpendKind.NEED),
        )
        assertEquals(400.0, overridden.medianNeed, 0.001)
        assertEquals(0.0, overridden.medianWant, 0.001)
    }

    @Test
    fun `median handles odd, even and empty lists`() {
        assertEquals(3.0, MoneyBaselines.median(listOf(5.0, 1.0, 3.0)), 0.0)
        assertEquals(2.5, MoneyBaselines.median(listOf(4.0, 1.0, 2.0, 3.0)), 0.0)
        assertEquals(0.0, MoneyBaselines.median(emptyList()), 0.0)
    }
}
