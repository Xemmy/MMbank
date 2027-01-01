package com.xemmy.mmbank.domain.parser

import com.xemmy.mmbank.domain.model.TransactionDirection
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class GenericExtractorsTest {

    // --- Direction keyword override ---

    @Test
    fun `received implies credit`() {
        assertEquals(
            TransactionDirection.CREDIT,
            GenericExtractors.detectDirectionOverride("You have received a payment 710 USDT from someone"),
        )
    }

    @Test
    fun `incoming and deposited also imply credit`() {
        assertEquals(TransactionDirection.CREDIT, GenericExtractors.detectDirectionOverride("Incoming transfer of 50 USD"))
        assertEquals(TransactionDirection.CREDIT, GenericExtractors.detectDirectionOverride("100 USD deposited to your wallet"))
    }

    @Test
    fun `paid purchased sent and spent imply debit`() {
        assertEquals(TransactionDirection.DEBIT, GenericExtractors.detectDirectionOverride("You paid 10 USD"))
        assertEquals(TransactionDirection.DEBIT, GenericExtractors.detectDirectionOverride("You purchased something for 10 USD"))
        assertEquals(TransactionDirection.DEBIT, GenericExtractors.detectDirectionOverride("You sent 10 USD"))
        assertEquals(TransactionDirection.DEBIT, GenericExtractors.detectDirectionOverride("You spent 10 USD"))
    }

    @Test
    fun `no directional keyword yields no override`() {
        assertNull(GenericExtractors.detectDirectionOverride("Binance Mastercard ••8642"))
    }

    @Test
    fun `earlier keyword wins when both directions appear`() {
        assertEquals(
            TransactionDirection.CREDIT,
            GenericExtractors.detectDirectionOverride("You received 10 USD after having paid a fee"),
        )
        assertEquals(
            TransactionDirection.DEBIT,
            GenericExtractors.detectDirectionOverride("You paid 10 USD before you received a refund"),
        )
    }

    // --- Amount & currency ---

    @Test
    fun `spaced currency-first form`() {
        val r = GenericExtractors.extractAmount("Your transaction of AED 38.47 was approved")
        assertNotNull(r)
        assertEquals(BigDecimal("38.47"), r!!.amount)
        assertEquals("AED", r.currencyCode)
    }

    @Test
    fun `non-spaced currency-first form`() {
        val r = GenericExtractors.extractAmount("Transaction of AED187.64 At Sun & Sand Sports")
        assertNotNull(r)
        assertEquals(BigDecimal("187.64"), r!!.amount)
        assertEquals("AED", r.currencyCode)
    }

    @Test
    fun `trailing currency form`() {
        val r = GenericExtractors.extractAmount("Salary of 12,500.00 SAR received")
        assertNotNull(r)
        assertEquals(BigDecimal("12500.00"), r!!.amount)
        assertEquals("SAR", r.currencyCode)
    }

    @Test
    fun `thousands separators`() {
        val r = GenericExtractors.extractAmount("Charged AED 1,234.56 today")
        assertNotNull(r)
        assertEquals(BigDecimal("1234.56"), r!!.amount)
    }

    @Test
    fun `currency symbol maps to iso code`() {
        val r = GenericExtractors.extractAmount("Payment of $25.00 processed")
        assertNotNull(r)
        assertEquals(BigDecimal("25.00"), r!!.amount)
        assertEquals("USD", r.currencyCode)
    }

    @Test
    fun `first plausible match wins over later amounts`() {
        val r = GenericExtractors.extractAmount(
            "Transaction of AED187.64 At X was successful. Your available Tabby Card limit is AED 6446.53."
        )
        assertNotNull(r)
        assertEquals(BigDecimal("187.64"), r!!.amount)
    }

    @Test
    fun `more than two decimals is not plausible`() {
        assertNull(GenericExtractors.extractAmount("Rate applied AED 46.123 per unit"))
    }

    @Test
    fun `bare number without adjacent currency is not plausible`() {
        assertNull(GenericExtractors.extractAmount("you were debited 99.90 for subscription renewal"))
    }

    @Test
    fun `zero amount is skipped in favor of a later positive one`() {
        val r = GenericExtractors.extractAmount("Fee AED 0.00 waived, total charged AED 12.50")
        assertNotNull(r)
        assertEquals(BigDecimal("12.50"), r!!.amount)
    }

    @Test
    fun `zero amount alone yields nothing`() {
        assertNull(GenericExtractors.extractAmount("Fee AED 0.00 waived"))
    }

    @Test
    fun `arabic currency abbreviation normalizes`() {
        val r = GenericExtractors.extractAmount("تم خصم 250.75 ر.س من بطاقتك")
        assertNotNull(r)
        assertEquals(BigDecimal("250.75"), r!!.amount)
        assertEquals("SAR", r.currencyCode)
    }

    @Test
    fun `random words are never a currency`() {
        assertNull(GenericExtractors.extractAmount("Meeting room 38.47 booked for you"))
    }

    // --- Merchant ---

    @Test
    fun `at clause stops before status verb`() {
        assertEquals(
            "Tips and Toes",
            GenericExtractors.extractMerchant("Transaction of AED 20.00 At Tips and Toes was successful.")
        )
    }

    @Test
    fun `at clause stops at comma`() {
        assertEquals(
            "NOON MINUTES",
            GenericExtractors.extractMerchant("You spent AED 12.00 at NOON MINUTES, Dubai")
        )
    }

    @Test
    fun `to clause stops before trailing date`() {
        assertEquals(
            "JOHN DOE",
            GenericExtractors.extractMerchant("Transfer of AED 500.00 to JOHN DOE on 12/06/2026")
        )
    }

    @Test
    fun `at clause stops before reference code`() {
        assertEquals(
            "CITY STORE",
            GenericExtractors.extractMerchant("Paid AED 30.00 at CITY STORE ref 88213")
        )
    }

    @Test
    fun `falls back to vendor header label`() {
        assertEquals(
            "Binance Mastercard",
            GenericExtractors.extractMerchant("Binance Mastercard: service notice")
        )
    }

    @Test
    fun `header with digits is not a vendor label`() {
        assertNull(GenericExtractors.extractMerchant("Ref 12345: payment received"))
    }

    @Test
    fun `no clause and no header yields null`() {
        assertNull(GenericExtractors.extractMerchant("Statement ready for download"))
    }

    @Test
    fun `notification title is the merchant when no clause exists`() {
        assertEquals(
            "CARREFOUR-MAF MKT MALL",
            GenericExtractors.extractMerchant(
                "CARREFOUR-MAF MKT MALL AED187.64 with Binance Mastercard ••8642",
                title = "CARREFOUR-MAF MKT MALL",
            )
        )
    }

    @Test
    fun `title with digits is not a vendor label`() {
        assertNull(
            GenericExtractors.extractMerchant(
                "AED 75.50 charged with your card",
                title = "Transaction of AED 75.50",
            )
        )
    }

    @Test
    fun `at clause wins over the title`() {
        assertEquals(
            "Apex Motors Netherlan",
            GenericExtractors.extractMerchant(
                "Transaction of AED 38.47 At Apex Motors Netherlan was successful. " +
                    "Your available Tabby Card limit is AED 4630.90.",
                title = "Tabby",
            )
        )
    }

    // --- Account/card suffix ---

    @Test
    fun `bullet card suffix is extracted`() {
        assertEquals(
            "8642",
            GenericExtractors.extractAccountSuffix("AED187.64 with Binance Mastercard ••8642")
        )
    }

    @Test
    fun `star account suffix is extracted`() {
        assertEquals("208", GenericExtractors.extractAccountSuffix("debited from your account *208."))
    }

    @Test
    fun `no marker means no suffix`() {
        assertNull(GenericExtractors.extractAccountSuffix("Card limit is AED 4630.90."))
    }

    // --- Every amount, each with its own currency ---

    @Test
    fun `a card ending or a date before the currency is not the amount`() {
        fun all(text: String) = GenericExtractors.amounts(text).map { "${it.amount} ${it.currencyCode}" }.toList()
        assertEquals(listOf("88.00 AED"), all("Card No 4321XXXX1234 AED 88.00"))
        assertEquals(listOf("88.00 AED"), all("24/12/2026 AED 88.00"))
        assertEquals(listOf("50 USD", "183.65 AED"), all("You spent 50 USD 183.65 AED"))
        assertEquals(listOf("45.00 AED", "900.00 AED"), all("AED 45.00 spent. Balance AED 900.00"))
    }

    @Test
    fun `an amount is read whole or not at all`() {
        fun all(text: String) = GenericExtractors.amounts(text).map { "${it.amount} ${it.currencyCode}" }.toList()
        assertEquals(emptyList<String>(), all("Rate USD 1,234.5678"))
        assertEquals(listOf("100.50 AED"), all("AED 100.50has been debited"))
        assertEquals(listOf("1000.50 AED"), all("AED 1,000.50من حسابك"))
        assertEquals(emptyList<String>(), all("a loan of AED 5M"))
        assertEquals(emptyList<String>(), all("AED 2 million in prizes"))
    }
}
