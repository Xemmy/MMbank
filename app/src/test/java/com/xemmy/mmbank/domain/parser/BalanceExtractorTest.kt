package com.xemmy.mmbank.domain.parser

import com.xemmy.mmbank.domain.model.CapturedMessage
import com.xemmy.mmbank.domain.model.ReportedBalanceKind
import com.xemmy.mmbank.domain.model.TransactionSource
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class BalanceExtractorTest {

    private fun extract(body: String, currency: String = "AED") =
        BalanceExtractor.extract(TextNormalizer.normalize(body), currency)

    private fun assertBalance(expected: String, kind: ReportedBalanceKind, actual: BalanceExtractor.ReportedBalance?) {
        assertNotNull(actual)
        assertEquals(0, BigDecimal(expected).compareTo(actual!!.value))
        assertEquals(kind, actual.kind)
    }

    @Test
    fun `available account balance`() {
        assertBalance(
            "73508.40", ReportedBalanceKind.ACCOUNT_BALANCE,
            extract("Dear Customer, AED 2140.00 was debited from your account *208. Your available account balance is AED 73508.40"),
        )
    }

    @Test
    fun `available card balance is credit still available`() {
        assertBalance(
            "21450.30", ReportedBalanceKind.AVAILABLE_CREDIT,
            extract("Trx. of AED68.00 on your card ending *392 at MCDONALDS-10010, UAE is Approved. Avl. card bal is 21450.30. Trx Date: 17/07/26 13:35"),
        )
    }

    @Test
    fun `tabby card limit is available credit and tabby cash balance is a balance`() {
        assertBalance(
            "7342.50", ReportedBalanceKind.AVAILABLE_CREDIT,
            extract("Transaction of AED 20.00 At Tips and Toes was successful. Your available Tabby Card limit is AED 7342.50."),
        )
        assertBalance(
            "5238.16", ReportedBalanceKind.AVAILABLE_CREDIT,
            extract("You spent AED 94.60 at CAREEM RIDE. Your available Tabby Card limit is now AED 5238.16."),
        )
        assertBalance(
            "2481.35", ReportedBalanceKind.ACCOUNT_BALANCE,
            extract("You spent AED 41.75 at CARREFOUR-MAF MKT MALL. Your available Tabby Cash balance is now AED 2481.35."),
        )
    }

    @Test
    fun `arabic balance phrasings, with and without a currency`() {
        assertBalance(
            "81236.40", ReportedBalanceKind.ACCOUNT_BALANCE,
            extract("لقد تمّ تحويل راتبك AED48720.00 إلى حسابك رقم XXX520001 بتاريخ Jun 18 2026 7:41AM. الرصيد المتوفر 81236.40."),
        )
        assertBalance(
            "52714.60", ReportedBalanceKind.ACCOUNT_BALANCE,
            extract("تمت عملية Cr بمبلغ AED1430.62 على حسابك رقم XXX520001 بنجاح. رصيد حسابك الحالي AED52714.60"),
        )
        assertBalance(
            "47214.60", ReportedBalanceKind.ACCOUNT_BALANCE,
            extract("تم بنجاح إنجاز المعاملة رقم: Dr. مبلغ: AED 4300.00 على حسابك رقم. XXX520001 والرصيد المتاح هو AED 47214.60."),
        )
    }

    @Test
    fun `arabic-indic digits are read after normalization`() {
        assertBalance("1234.50", ReportedBalanceKind.ACCOUNT_BALANCE, extract("الرصيد المتوفر ١٢٣٤٫٥٠"))
    }

    @Test
    fun `thousands separators and a negative balance`() {
        assertBalance("12345.60", ReportedBalanceKind.ACCOUNT_BALANCE, extract("Your available balance is AED 12,345.60"))
        assertBalance("-250.00", ReportedBalanceKind.ACCOUNT_BALANCE, extract("Your available balance is AED -250.00"))
    }

    @Test
    fun `plain balance needs a currency, so prose is never taken`() {
        assertBalance("100", ReportedBalanceKind.ACCOUNT_BALANCE, extract("Balance: AED 100"))
        assertNull(extract("Please check your balance 3 times a day"))
    }

    @Test
    fun `no balance in the message`() {
        assertNull(extract("You spent AED 250.75 at CARREFOUR DUBAI."))
        assertNull(extract("Payment of AED 250.00 at CARREFOUR was made from your account *208"))
    }

    @Test
    fun `a balance in another currency than the transaction is dropped`() {
        assertNull(extract("You spent USD 10 at Amazon. Your available balance is AED 5,000.00", currency = "USD"))
    }

    @Test
    fun `the first balance statement wins`() {
        assertBalance(
            "100.00", ReportedBalanceKind.ACCOUNT_BALANCE,
            extract("Your available balance is AED 100.00. Current balance AED 999.00"),
        )
    }

    @Test
    fun `the parser keeps the amount and adds the balance`() {
        val parser = TransactionParser(BuiltInRules.all, fallbackCurrency = "USD")
        val r = parser.parse(
            CapturedMessage(
                source = TransactionSource.SMS,
                sender = "BANK",
                title = null,
                body = "Dear Customer, AED 2140.00 was debited from your account *208. Your available account balance is AED 73508.40",
                timestampMillis = 1,
            )
        )
        assertNotNull(r)
        // The amount is still the transaction's, never the trailing balance.
        assertEquals(0, BigDecimal("2140.00").compareTo(r!!.amount))
        assertEquals(0, BigDecimal("73508.40").compareTo(r.reportedBalance))
        assertEquals(ReportedBalanceKind.ACCOUNT_BALANCE, r.reportedBalanceKind)
    }

    @Test
    fun `the parser leaves the balance empty when the message carries none`() {
        val parser = TransactionParser(BuiltInRules.all, fallbackCurrency = "USD")
        val r = parser.parse(
            CapturedMessage(TransactionSource.SMS, "BANK", null, "You spent AED 250.75 at CARREFOUR DUBAI.", 1)
        )
        assertNotNull(r)
        assertNull(r!!.reportedBalance)
        assertNull(r.reportedBalanceKind)
    }

    @Test
    fun `short balance wordings are read`() {
        val account = ReportedBalanceKind.ACCOUNT_BALANCE
        assertBalance("450", account, extract("AED 50.00 spent at ZARA. Bal AED 450.00"))
        assertBalance("450", account, extract("AED 50.00 spent at ZARA. Balance: 450.00 AED"))
        assertBalance("450", account, extract("AED 50.00 spent at ZARA. Avl.Bal.AED 450.00"))
        assertBalance("450", account, extract("AED 50.00 spent at ZARA. Avbl Bal AED 450.00"))
        val credit = ReportedBalanceKind.AVAILABLE_CREDIT
        assertBalance("450", credit, extract("AED 50.00 spent at ZARA. Remaining limit is AED 450.00"))
        assertBalance("450", credit, extract("AED 50.00 spent at ZARA. Available credit is AED 450.00"))
    }

    @Test
    fun `an earlier or an owed balance is not what is there`() {
        assertBalance("450", ReportedBalanceKind.ACCOUNT_BALANCE, extract("Previous balance AED 500.00. New balance AED 450.00"))
        assertNull(extract("AED 50.00 spent at ZARA. Outstanding balance is AED 4,000.00"))
        assertNull(extract("AED 50.00 spent at ZARA. Your balance is 450 points"))
        // A balance in another currency than the payment's is left alone.
        assertNull(extract("USD 20.00 spent at OPENAI. Balance: 450.00 AED", currency = "USD"))
    }
}
