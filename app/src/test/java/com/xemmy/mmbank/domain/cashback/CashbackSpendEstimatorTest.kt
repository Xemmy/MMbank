package com.xemmy.mmbank.domain.cashback

import com.xemmy.mmbank.domain.model.Category
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.domain.model.TransactionSource
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CashbackSpendEstimatorTest {

    private val utc = ZoneOffset.UTC
    private val today = LocalDate.of(2026, 12, 10)
    private val categories = listOf("Groceries", "Dining", "Rent", "Subscriptions", "Travel", "Shopping", "Loan payments")
        .mapIndexed { i, name -> Category(id = i + 1L, name = name, icon = "x", colorHex = "#000000") }

    private fun id(name: String) = categories.first { it.name == name }.id

    private fun tx(
        date: String, amount: String, merchant: String, category: String? = null, currency: String = "AED",
        kind: TransactionKind = TransactionKind.SPEND,
    ) = Transaction(
        amount = BigDecimal(amount), currencyCode = currency,
        direction = if (kind == TransactionKind.REFUND) TransactionDirection.CREDIT else TransactionDirection.DEBIT,
        merchant = merchant, source = TransactionSource.SMS, kind = kind,
        timestampMillis = LocalDate.parse(date).atTime(12, 0).toInstant(utc).toEpochMilli(),
        categoryId = category?.let(::id),
    )

    private fun estimate(vararg txs: Transaction) = CashbackSpendEstimator.estimate(
        txs.toList(), categories, { if (it.currencyCode == "AED") it.amount.toDouble() else it.amount.toDouble() * 3.67 }, today, utc,
    )

    private fun bucket(merchant: String, category: String? = null, currency: String = "AED") =
        CashbackSpendEstimator.bucketFor(tx("2026-11-01", "1", merchant, category, currency), categories.firstOrNull { it.name == category })

    @Test
    fun `averages the last three complete months`() {
        val e = estimate(
            tx("2026-08-05", "900", "Carrefour"), // outside the window
            tx("2026-09-05", "300", "Carrefour"),
            tx("2026-11-05", "600", "Carrefour City"),
            tx("2026-12-05", "5000", "Carrefour"), // this month is still running
        )
        assertEquals(3, e.months)
        assertEquals(mapOf(CashbackCatalog.GROCERIES_CARREFOUR to BigDecimal("300")), e.byKey)
    }

    @Test
    fun `a new ledger is averaged over the months it has`() {
        val e = estimate(tx("2026-11-05", "600", "VOX Cinemas"))
        assertEquals(1, e.months)
        assertEquals(BigDecimal("600"), e.byKey[CashbackCatalog.CINEMA_ENTERTAINMENT])
    }

    @Test
    fun `nothing to estimate from before the first month is over`() {
        assertEquals(CashbackSpendEstimator.Estimate.NONE, estimate(tx("2026-12-05", "600", "Lulu")))
        assertEquals(CashbackSpendEstimator.Estimate.NONE, estimate())
    }

    @Test
    fun `refunds lower a bucket and an emptied one is left out`() {
        val e = estimate(
            tx("2026-11-05", "600", "Shein"), tx("2026-11-09", "200", "Shein", kind = TransactionKind.REFUND),
            tx("2026-11-05", "50", "Temu"), tx("2026-11-09", "50", "Temu", kind = TransactionKind.REFUND),
        )
        assertEquals(mapOf(CashbackCatalog.ONLINE_FASHION to BigDecimal("400")), e.byKey)
    }

    @Test
    fun `the shop decides before the category`() {
        assertEquals(CashbackCatalog.GROCERIES_LULU, bucket("LULU HYPERMARKET", "Groceries"))
        assertEquals(CashbackCatalog.DINING_DELIVERY, bucket("Noon Food", "Shopping"))
        assertEquals(CashbackCatalog.AMAZON_NOON, bucket("AMAZON.AE", "Shopping"))
        assertEquals(CashbackCatalog.GROCERIES_CARREFOUR, bucket("Corner shop", "Groceries"))
        assertEquals(CashbackCatalog.GENERAL_RETAIL, bucket("Corner shop"))
    }

    @Test
    fun `another currency goes to the foreign buckets`() {
        assertEquals(CashbackCatalog.USD_SUBSCRIPTIONS, bucket("Netflix", "Subscriptions", "USD"))
        assertEquals(CashbackCatalog.GENERAL_RETAIL, bucket("Netflix", "Subscriptions", "AED"))
        assertEquals(CashbackCatalog.TRAVEL_FX, bucket("Hotel Roma", currency = "EUR"))
        assertEquals(CashbackCatalog.GENERAL_RETAIL, bucket("Etihad", "Travel"))
    }

    @Test
    fun `rent, loans, fees and cash earn nothing`() {
        assertNull(bucket("Landlord", "Rent"))
        assertNull(bucket("Bank", "Loan payments"))
        assertNull(bucket("Late payment fee"))
        val e = estimate(tx("2026-11-05", "600", "ADCB ATM", kind = TransactionKind.ATM), tx("2026-11-05", "4000", "Landlord", "Rent"))
        assertTrue(e.byKey.isEmpty())
    }

    @Test
    fun `every bucket it can return exists`() {
        val known = CashbackCatalog.categories.map { it.key }.toSet()
        listOf("Talabat", "Lulu", "Spinneys", "ENOC", "du", "VOX", "Namshi", "AliExpress", "Noon", "Anything")
            .forEach { assertTrue(it, bucket(it) in known) }
    }
}
