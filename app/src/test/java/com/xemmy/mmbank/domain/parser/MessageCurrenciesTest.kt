package com.xemmy.mmbank.domain.parser

import com.xemmy.mmbank.domain.ledger.StatementCsvParser
import com.xemmy.mmbank.domain.model.CapturedMessage
import com.xemmy.mmbank.domain.model.Currencies
import com.xemmy.mmbank.domain.model.ParsedTransaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** One list of currencies for everything that reads a message (0.201.2). */
class MessageCurrenciesTest {

    private val parser = TransactionParser(BuiltInRules.all, fallbackCurrency = "AED")

    private fun parse(body: String): ParsedTransaction? =
        parser.parse(CapturedMessage(TransactionSource.SMS, "BANK", null, body, 0L))

    private fun money(body: String): String? = parse(body)?.let { "${it.direction} ${it.amount.toPlainString()} ${it.currencyCode}" }

    @Test
    fun `a card payment abroad is read in the currency it was made in`() {
        val lari = parse("Purchase of GEL 45.00 with Debit Card ending 1234 at CARREFOUR TBILISI. Avl Balance is AED 925.00")!!
        assertEquals("GEL", lari.currencyCode)
        assertEquals("CARREFOUR TBILISI", lari.merchant)
        assertNull("a balance in dirhams says nothing about lari", lari.reportedBalance)
        assertEquals("DEBIT 1250.00 PHP", money("Purchase of PHP 1,250.00 at JOLLIBEE MANILA with card ending 1234"))
        assertEquals("DEBIT 30.50 AZN", money("You spent AZN 30.50 at BAKU SHOP"))
        assertEquals("DEBIT 1500.00 THB", money("You paid THB 1,500.00"))
        assertEquals("DEBIT 12000 HUF", money("Debited HUF 12000 from your account"))
    }

    @Test
    fun `every currency the app offers is read, except those that are words too`() {
        val words = setOf("ALL", "BAM", "BOB", "COP", "CUP", "MOP", "PEN", "SOS", "STN", "TOP", "WST")
        for (code in Currencies.MONEY - words) assertEquals("DEBIT 50.00 $code", money("Purchase of $code 50.00 at SHOP"))
        assertEquals("DEBIT 50 AED", money("Paid 50 at TOP 10 SHOP"))
        assertEquals("DEBIT 50.00 AED", money("Paid AED 50.00 at ADNOC STN 123"))
    }

    @Test
    fun `the less usual codes count in capitals only`() {
        assertEquals("AED", GenericExtractors.extractAmount("aed 50 for a mad 20 minutes")?.currencyCode)
        assertNull(GenericExtractors.extractAmount("a mad 20 minutes"))
        assertEquals("MAD", GenericExtractors.extractAmount("Taxi MAD 20")?.currencyCode)
    }

    @Test
    fun `three decimals belong to the currencies that have them`() {
        assertEquals("DEBIT 12.500 KWD", money("Purchase of KWD 12.500 with Credit Card ending 1234 at LULU KUWAIT. Avl Cr. Limit is AED 9,925.00"))
        assertEquals("12.500", GenericExtractors.extractAmount("KWD 12.500 with Binance Mastercard")?.amount?.toPlainString())
        assertNull("a rate, not an amount", GenericExtractors.extractAmount("Rate applied AED 46.123 per unit"))
        assertEquals(
            "812.375",
            parse("Trx. of BHD 3.500 on your card 1234 at LULU Approved. Avl Bal is BHD 812.375")?.reportedBalance?.toPlainString(),
        )
        assertNull(BalanceExtractor.extract("Avl Bal is AED 812.375", "AED"))
    }

    @Test
    fun `the dirham is read however it is written`() {
        assertEquals("DEBIT 50.00 AED", money("Dh 50.00 paid at LULU"))
        val dotted = parse("Dhs. 500 spent at LULU")!!
        assertEquals("AED", dotted.currencyCode)
        assertEquals("LULU", dotted.merchant)
        assertEquals("DEBIT 50 AED", money("Paid 50 Dhs. at LULU"))
        assertEquals("DEBIT 50 AED", money("تم خصم 50 درهم من حسابك"))
    }

    @Test
    fun `a dollar sign with a country is that country's dollar`() {
        assertEquals("DEBIT 50.00 SGD", money("paid S$ 50.00 at NTUC"))
        assertEquals("DEBIT 12.99 USD", money("Paid US$ 12.99 at APPLE"))
        assertEquals("DEBIT 27.71 USD", money("$27.71 spent at SHABIK"))
    }

    @Test
    fun `an Arabic name with its country is that country's money`() {
        assertEquals("DEBIT 50 USD", money("تم خصم 50 دولار من حسابك"))
        assertEquals("DEBIT 12.500 KWD", money("تم خصم 12.500 دينار كويتي من بطاقتك"))
        assertEquals("DEBIT 100 QAR", money("تم شراء 100 ريال قطري في لولو"))
        assertEquals("DEBIT 100 SAR", money("تم شراء 100 ريال في لولو"))
    }

    @Test
    fun `money somebody else received is not income`() {
        assertNull(money("Manielyn has received the amount of PHP 22,574.63 in their GCash account."))
        assertNull(money("Great news! Your transfer of PHP 22,574.63 was received by Manielyn"))
        assertNull(money("Your transfer of AED 500.00 from your account *617 has been credited to the beneficiary account"))
        assertNull(money("Ali has received your transfer of AED 20.00"))
    }

    @Test
    fun `money the user received still is`() {
        for (
        body in listOf(
            "You have received the amount of AED 500.00 in your account",
            "Your account *617 has received AED 500.00 from ALI",
            "Account has received AED 500.00 from ALI",
            "Mashreq Received AED 500.00 from ALI",
            "Ahmed, AED 500.00 has been received in your account",
            "AED 500.00 credited to A/C XXX1234. Beneficiary: AHMED",
        )
        ) {
            assertEquals(body, "CREDIT 500.00 AED", money(body))
        }
    }

    @Test
    fun `your account is not a shop`() {
        assertNull(parse("You have received the amount of AED 500.00 in your account")!!.merchant)
        assertEquals("IKEA", parse("Refund of AED 45.00 from IKEA has been credited to your card 1234")!!.merchant)
    }

    @Test
    fun `the import, the mask and a statement know the same currencies`() {
        assertTrue(CaptureLogFormatter.looksFinancial("Purchase of GEL 45.00 at CARREFOUR"))
        assertFalse(CaptureLogFormatter.looksFinancial("Try 2 hours later"))
        assertEquals("Spent GEL •••••• at SHOP", MessageAmountMask.mask("Spent GEL 45 at SHOP"))
        assertEquals("Spent TRY •••••• at SHOP", MessageAmountMask.mask("Spent TRY 45 at SHOP"))
        assertEquals("try 2 hours later", MessageAmountMask.mask("try 2 hours later"))
        assertEquals("1500.00", StatementCsvParser.parseAmount("THB 1,500.00")?.toPlainString())
        assertNull(StatementCsvParser.parseAmount("ATM 1234"))
    }

    @Test
    fun `a named currency is never its first letters`() {
        assertEquals("AED", BankDetailsParser.parse("Currency: UAE Dirham (AED)").currencyCode)
        assertEquals("GEL", BankDetailsParser.parse("Currency: gel").currencyCode)
        assertNull(BankDetailsParser.parse("Currency: US Dollar").currencyCode)
    }
}
