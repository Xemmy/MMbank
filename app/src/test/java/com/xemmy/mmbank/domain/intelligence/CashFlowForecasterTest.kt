package com.xemmy.mmbank.domain.intelligence

import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionSource
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CashFlowForecasterTest {

    private val zone = ZoneId.of("UTC")
    private val dayMillis = TimeUnit.DAYS.toMillis(1)
    private val baseTime = 1_700_000_000_000L // 2023-11-14T22:13:20Z

    private fun tx(
        amount: String,
        daysAgo: Long,
        direction: TransactionDirection = TransactionDirection.CREDIT,
        currencyCode: String = "AED",
        excludeFromStats: Boolean = false,
    ) = Transaction(
        amount = BigDecimal(amount),
        currencyCode = currencyCode,
        direction = direction,
        source = TransactionSource.SMS,
        timestampMillis = baseTime - daysAgo * dayMillis,
        excludeFromStats = excludeFromStats,
    )

    @Test
    fun `detects a monthly salary pattern from large recurring credits`() {
        val transactions = listOf(
            tx("5000.00", daysAgo = 60),
            tx("5000.00", daysAgo = 30),
            tx("5000.00", daysAgo = 0),
        )
        val pattern = CashFlowForecaster.detectIncomePattern(transactions, "AED")

        requireNotNull(pattern)
        assertEquals(0, pattern.averageAmount.compareTo(BigDecimal("5000.00")))
        assertEquals(30L, pattern.averageIntervalDays)
        assertEquals(3, pattern.occurrenceCount)
        assertEquals(baseTime, pattern.lastOccurrenceMillis)
    }

    @Test
    fun `credits below the minimum income amount are ignored`() {
        val transactions = listOf(
            tx("100.00", daysAgo = 30),
            tx("100.00", daysAgo = 0),
        )
        assertNull(CashFlowForecaster.detectIncomePattern(transactions, "AED"))
    }

    @Test
    fun `debits never count toward the income pattern`() {
        val transactions = listOf(
            tx("5000.00", daysAgo = 30, direction = TransactionDirection.DEBIT),
            tx("5000.00", daysAgo = 0, direction = TransactionDirection.DEBIT),
        )
        assertNull(CashFlowForecaster.detectIncomePattern(transactions, "AED"))
    }

    @Test
    fun `excluded transactions never count toward the income pattern`() {
        val transactions = listOf(
            tx("5000.00", daysAgo = 30, excludeFromStats = true),
            tx("5000.00", daysAgo = 0, excludeFromStats = true),
        )
        assertNull(CashFlowForecaster.detectIncomePattern(transactions, "AED"))
    }

    @Test
    fun `a single qualifying credit is not enough to detect a pattern`() {
        val transactions = listOf(tx("5000.00", daysAgo = 0))
        assertNull(CashFlowForecaster.detectIncomePattern(transactions, "AED"))
    }

    @Test
    fun `manual payday override wins over the detected pattern`() {
        val pattern = CashFlowForecaster.IncomePattern(
            averageAmount = BigDecimal("5000.00"),
            currencyCode = "AED",
            averageIntervalDays = 30,
            lastOccurrenceMillis = baseTime,
            occurrenceCount = 3,
        )
        val today = LocalDate.of(2026, 7, 10)
        val next = CashFlowForecaster.projectNextPayday(pattern, manualPaydayOfMonth = 25, today, zone)
        assertEquals(LocalDate.of(2026, 7, 25), next)
    }

    @Test
    fun `manual payday rolls to next month once this month's day has passed`() {
        val today = LocalDate.of(2026, 7, 28)
        val next = CashFlowForecaster.projectNextPayday(null, manualPaydayOfMonth = 1, today, zone)
        assertEquals(LocalDate.of(2026, 8, 1), next)
    }

    @Test
    fun `next payday projects forward from the detected pattern when no override is set`() {
        val today = LocalDate.of(2023, 11, 20)
        val pattern = CashFlowForecaster.IncomePattern(
            averageAmount = BigDecimal("5000.00"),
            currencyCode = "AED",
            averageIntervalDays = 30,
            lastOccurrenceMillis = baseTime, // 2023-11-14
            occurrenceCount = 3,
        )
        val next = CashFlowForecaster.projectNextPayday(pattern, manualPaydayOfMonth = null, today, zone)
        assertEquals(LocalDate.of(2023, 12, 14), next)
    }

    @Test
    fun `no pattern and no override yields no payday`() {
        assertNull(CashFlowForecaster.projectNextPayday(null, null, LocalDate.of(2026, 1, 1), zone))
    }

    @Test
    fun `safe to spend subtracts mandatory bills from liquid balance`() {
        val result = CashFlowForecaster.computeSafeToSpend(
            currentLiquidBalance = BigDecimal("3000.00"),
            mandatoryBillsDueBeforePayday = BigDecimal("1000.00"),
            nextPayday = LocalDate.of(2026, 7, 30),
            today = LocalDate.of(2026, 7, 20),
            zone = zone,
        )
        assertEquals(0, result.safeToSpend.compareTo(BigDecimal("2000.00")))
        assertEquals(10, result.daysUntilPayday)
        assertEquals(0, result.dailyAllowance.compareTo(BigDecimal("200.00")))
    }

    @Test
    fun `safe to spend floors at zero when bills exceed the liquid balance`() {
        val result = CashFlowForecaster.computeSafeToSpend(
            currentLiquidBalance = BigDecimal("500.00"),
            mandatoryBillsDueBeforePayday = BigDecimal("900.00"),
            nextPayday = LocalDate.of(2026, 7, 25),
            today = LocalDate.of(2026, 7, 20),
            zone = zone,
        )
        assertEquals(0, result.safeToSpend.compareTo(BigDecimal.ZERO))
        assertEquals(0, result.dailyAllowance.compareTo(BigDecimal.ZERO))
    }

    @Test
    fun `days until payday is never less than one even when payday is today`() {
        val result = CashFlowForecaster.computeSafeToSpend(
            currentLiquidBalance = BigDecimal("1000.00"),
            mandatoryBillsDueBeforePayday = BigDecimal.ZERO,
            nextPayday = LocalDate.of(2026, 7, 20),
            today = LocalDate.of(2026, 7, 20),
            zone = zone,
        )
        assertEquals(1, result.daysUntilPayday)
        assertTrue(result.dailyAllowance.compareTo(BigDecimal.ZERO) > 0)
    }

    // -- manual payday whose salary has already arrived ------------------------

    private fun manualPayday(day: Int, lastPaid: LocalDate, today: LocalDate): LocalDate? {
        val pattern = CashFlowForecaster.IncomePattern(
            averageAmount = BigDecimal("20000.00"),
            currencyCode = "AED",
            averageIntervalDays = 30,
            lastOccurrenceMillis = lastPaid.atTime(9, 0).atZone(zone).toInstant().toEpochMilli(),
            occurrenceCount = 3,
        )
        return CashFlowForecaster.projectNextPayday(pattern, manualPaydayOfMonth = day, today, zone)
    }

    @Test
    fun `on payday, the next payday is today until the salary arrives`() {
        val payday = LocalDate.of(2026, 12, 25)
        assertEquals(payday, manualPayday(25, lastPaid = LocalDate.of(2026, 11, 25), today = payday))
        assertEquals(LocalDate.of(2027, 1, 25), manualPayday(25, lastPaid = payday, today = payday))
    }

    @Test
    fun `a salary up to three days early already counts as this payday's`() {
        val early = LocalDate.of(2026, 12, 23)
        assertEquals(LocalDate.of(2027, 1, 25), manualPayday(25, lastPaid = early, today = early))
        assertEquals(LocalDate.of(2027, 1, 25), manualPayday(25, lastPaid = early, today = LocalDate.of(2026, 12, 24)))
        // Four days early is some other money: the 25th is still to come.
        assertEquals(
            LocalDate.of(2026, 12, 25),
            manualPayday(25, lastPaid = LocalDate.of(2026, 12, 21), today = LocalDate.of(2026, 12, 22)),
        )
    }

    @Test
    fun `an early salary across a month end rolls past the coming payday`() {
        val early = LocalDate.of(2026, 12, 30)
        assertEquals(LocalDate.of(2027, 2, 1), manualPayday(1, lastPaid = early, today = early))
    }

    @Test
    fun `a payday on the 31st clamps in a short month and after rolling`() {
        val feb28 = LocalDate.of(2026, 2, 28)
        assertEquals(feb28, manualPayday(31, lastPaid = LocalDate.of(2026, 1, 31), today = feb28))
        assertEquals(LocalDate.of(2026, 3, 31), manualPayday(31, lastPaid = LocalDate.of(2026, 2, 27), today = feb28))
    }

    @Test
    fun `a salary dated in the future has not arrived yet`() {
        assertEquals(
            LocalDate.of(2026, 12, 25),
            manualPayday(25, lastPaid = LocalDate.of(2026, 12, 25), today = LocalDate.of(2026, 12, 10)),
        )
    }

    @Test
    fun `a small credit near payday is not the salary, and one after it does not hide it`() {
        val today = LocalDate.of(2023, 11, 14) // baseTime's date
        // Salaries 61 and 31 days ago, then 600 today: average 13,533, so 600 is no salary.
        val waiting = CashFlowForecaster.detectIncomePattern(
            listOf(tx("20000.00", daysAgo = 61), tx("20000.00", daysAgo = 31), tx("600.00", daysAgo = 0)), "AED",
        )
        assertEquals(today, CashFlowForecaster.projectNextPayday(waiting, manualPaydayOfMonth = 14, today, zone))
        // The salary came yesterday and the 600 today.
        val paid = CashFlowForecaster.detectIncomePattern(
            listOf(tx("20000.00", daysAgo = 31), tx("20000.00", daysAgo = 1), tx("600.00", daysAgo = 0)), "AED",
        )!!
        assertEquals(baseTime, paid.lastOccurrenceMillis)
        assertEquals(baseTime - dayMillis, paid.lastFullPayMillis)
        assertEquals(LocalDate.of(2023, 12, 14), CashFlowForecaster.projectNextPayday(paid, manualPaydayOfMonth = 14, today, zone))
    }
}
