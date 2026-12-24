package com.xemmy.mmbank.domain.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class MessageAmountMaskTest {

    private val m = MessageAmountMask.DEFAULT_MASK

    private fun masked(message: String) = MessageAmountMask.mask(message)

    @Test
    fun `amounts and balances in a uae card sms are hidden, the card and date stay`() {
        assertEquals(
            "Your Cr Card XXX1234 was used for AED $m at CARREFOUR on 12/12/2026 10:30. Avl Cr. limit is AED $m",
            masked("Your Cr Card XXX1234 was used for AED 125.50 at CARREFOUR on 12/12/2026 10:30. Avl Cr. limit is AED 12,345.67"),
        )
        assertEquals(
            "Purchase of AED $m with Debit Card ending 1234 at NETFLIX.COM. Avl Balance: AED $m",
            masked("Purchase of AED 39.99 with Debit Card ending 1234 at NETFLIX.COM. Avl Balance: AED 5,000.00"),
        )
        assertEquals(
            "AED $m has been debited from your account XXXX1234 on 12-DEC-2026. Available balance is AED $m",
            masked("AED 1,250.00 has been debited from your account XXXX1234 on 12-DEC-2026. Available balance is AED 10,000.00"),
        )
    }

    @Test
    fun `arabic messages and arabic digits are hidden, the card ending stays`() {
        assertEquals(
            "تم خصم د.إ $m من بطاقتك المنتهية ١٢٣٤ الرصيد المتوفر $m",
            masked("تم خصم د.إ ١٢٥٫٥٠ من بطاقتك المنتهية ١٢٣٤ الرصيد المتوفر 106494.95"),
        )
        assertEquals(
            "تم خصم مبلغ $m درهم من حسابك رقم XXX1234. الرصيد المتوفر $m درهم",
            masked("تم خصم مبلغ 125.50 درهم من حسابك رقم XXX1234. الرصيد المتوفر 10,000.00 درهم"),
        )
        assertEquals("تم الإيداع $m درهم", masked("تم الإيداع ١٬٢٥٠٫٥٠ درهم"))
        assertEquals("رصيدك $m", masked("رصيدك 5000"))
    }

    @Test
    fun `the currency can sit before or after the figure, with or without a space`() {
        assertEquals("Purchase of $m AED at ENOC. Available limit is $m AED", masked("Purchase of 125.50 AED at ENOC. Available limit is 12345.67 AED"))
        assertEquals("Dhs.$m spent at Talabat. Avl bal Dhs $m", masked("Dhs.40 spent at Talabat. Avl bal Dhs 1,234"))
        assertEquals("AED$m at X and ${m}AED at Y", masked("AED125.50 at X and 125.50AED at Y"))
        assertEquals("Your card 4321 was charged \$$m", masked("Your card 4321 was charged \$9.99"))
        assertEquals("USDT $m received", masked("USDT 12.345678 received"))
        assertEquals("INR $m debited from a/c 1234", masked("INR 1,00,000.00 debited from a/c 1234"))
        assertEquals("EUR $m at Cafe; €$m hotel", masked("EUR 12,50 at Cafe; €1.234,56 hotel"))
        assertEquals("AED -$m refund", masked("AED -125.50 refund"))
    }

    @Test
    fun `balance, limit and amount words hide the figure after them`() {
        assertEquals("Available limit: $m", masked("Available limit: 5,000"))
        assertEquals("Dear Customer, your salary of AED $m has been credited. Bal: $m", masked("Dear Customer, your salary of AED 15000 has been credited. Bal: 25000"))
        assertEquals("Amt $m at shop", masked("Amt 125 at shop"))
        assertEquals("Avl bal for a/c 1234: AED $m", masked("Avl bal for a/c 1234: AED 100.00"))
    }

    @Test
    fun `two decimals or thousands groups are a figure even with no currency`() {
        assertEquals("casino $m", masked("casino 125.50"))
        assertEquals("Amount: $m", masked("Amount: 1,234.56"))
        assertEquals("Your card limit has been increased to $m", masked("Your card limit has been increased to 20,000"))
        assertEquals("Spent AED $m. Balance AED $m.", masked("Spent AED 1,234.50. Balance AED 9,876.00."))
    }

    @Test
    fun `card endings, references, codes, dates and times stay readable`() {
        assertEquals("Ref 123456789 at 10:30 on 2026-12-12", masked("Ref 123456789 at 10:30 on 2026-12-12"))
        assertEquals("Your OTP is 123456", masked("Your OTP is 123456"))
        assertEquals("Your OTP for AED $m txn is 482913", masked("Your OTP for AED 125.00 txn is 482913"))
        assertEquals("Available limit on card ending 1234 is AED $m", masked("Available limit on card ending 1234 is AED 5,000"))
        assertEquals("Card no. 1234 AED $m spent", masked("Card no. 1234 AED 50 spent"))
        assertEquals("Txn of SAR $m on Card **1234 on 12.12.2026", masked("Txn of SAR 250.00 on Card **1234 on 12.12.2026"))
        assertEquals(
            "Your a/c no. XXXXXXXX1234 has been debited with INR $m on 12-Dec-26",
            masked("Your a/c no. XXXXXXXX1234 has been debited with INR 500.00 on 12-Dec-26"),
        )
        assertEquals("Reward points: $m. Ref: 12,345", masked("Reward points: 1,250. Ref: 12,345"))
        assertEquals("1.5% cashback on 12.12.26 at 10:30:45", masked("1.5% cashback on 12.12.26 at 10:30:45"))
        assertEquals("Balance enquiry: call 800 123 4567", masked("Balance enquiry: call 800 123 4567"))
        assertEquals("IBAN AE070331234567890123456 AED", masked("IBAN AE070331234567890123456 AED"))
    }

    @Test
    fun `a word that only contains a currency code is not a currency`() {
        assertEquals("Rs.$m debited; Mrs 500 smith", masked("Rs.500 debited; Mrs 500 smith"))
        assertEquals("Please try 2 hours later", masked("Please try 2 hours later"))
    }

    @Test
    fun `a character nobody sees between the currency and the figure does not show it`() {
        assertEquals("AED\u200b$m debited", masked("AED\u200b50 debited"))
        assertEquals("$m\u2060AED debited", masked("50\u2060AED debited"))
    }

    @Test
    fun `text with no figure comes back as it is`() {
        val plain = "No figures here at all"
        assertSame(plain, masked(plain))
        assertEquals("", masked(""))
    }

    @Test
    fun `the mask can be chosen`() {
        assertEquals("AED ** at X", MessageAmountMask.mask("AED 125.50 at X", mask = "**"))
    }
}
