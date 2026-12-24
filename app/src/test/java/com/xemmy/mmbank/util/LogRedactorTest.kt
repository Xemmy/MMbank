package com.xemmy.mmbank.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LogRedactorTest {

    @Test
    fun `spaced card number is masked to last 4 digits`() {
        val result = LogRedactor.redactSensitiveData("Card 4111 2222 3333 4444 charged AED 50")
        assertEquals("Card **** **** **** 4444 charged AED 50", result)
    }

    @Test
    fun `dashed card number is masked to last 4 digits`() {
        val result = LogRedactor.redactSensitiveData("Card 4111-2222-3333-4444 charged AED 50")
        assertEquals("Card **** **** **** 4444 charged AED 50", result)
    }

    @Test
    fun `non-spaced 16-digit card number is masked`() {
        val result = LogRedactor.redactSensitiveData("PAN 4111222233334444 approved")
        assertEquals("PAN **** **** **** 4444 approved", result)
    }

    @Test
    fun `long bank account number is masked preserving last 4 digits`() {
        val result = LogRedactor.redactSensitiveData("Account 1234567890123 credited")
        assertEquals("Account *********0123 credited", result)
    }

    @Test
    fun `control string with no sensitive data passes through unchanged`() {
        val message = "Payment of AED 250.00 at CARREFOUR was made from your account *617"
        assertEquals(message, LogRedactor.redactSensitiveData(message))
    }

    // Diagnostics passes whole stack-trace entries through the redactor, so a
    // card number quoted inside an exception message must be masked even when
    // it sits mid-way through a multiline blob.
    @Test
    fun `card number embedded in a multiline stack trace is masked`() {
        val entry = """
            [2026-07-14 10:00:00] TransactionsViewModel.update
            java.lang.NumberFormatException: For input string: "4111222233334444"
                at java.lang.Integer.parseInt(Integer.java:652)
        """.trimIndent()
        val redacted = LogRedactor.redactSensitiveData(entry)
        assertEquals(
            """
            [2026-07-14 10:00:00] TransactionsViewModel.update
            java.lang.NumberFormatException: For input string: "**** **** **** 4444"
                at java.lang.Integer.parseInt(Integer.java:652)
            """.trimIndent(),
            redacted,
        )
    }

    @Test
    fun `arabic-indic card number is masked`() {
        val out = LogRedactor.redactSensitiveData("البطاقة ١٢٣٤ ٥٦٧٨ ٩٠١٢ ٣٤٥٦ تم")
        assertTrue(out.contains("**** **** **** 3456"))
        assertFalse(out.contains("١٢٣٤"))
    }

    @Test
    fun `unspaced iban is masked keeping the last four`() {
        val out = LogRedactor.redactSensitiveData("to AE070331234567890123456 today")
        assertFalse(out.contains("AE0703312"))
        assertTrue(out.endsWith("3456 today"))
    }

    @Test
    fun `phone, account and contract numbers of 9 to 12 digits are masked keeping the last four`() {
        assertEquals("Paid for ******4567 today", LogRedactor.redactSensitiveData("Paid for 0551234567 today"))
        assertEquals("+********4567", LogRedactor.redactSensitiveData("+971551234567"))
        assertEquals("a/c ********9012", LogRedactor.redactSensitiveData("a/c 123456789012"))
        assertEquals("a/c ******4567", LogRedactor.redactSensitiveData("a/c ٠٥٥١٢٣٤٥٦٧"))
    }

    @Test
    fun `amounts are never masked as numbers`() {
        listOf(
            "Spent AED 123456789 at SHOP",
            "Spent 123456789 AED at SHOP",
            "Debited 1234567890.50 today",
            "Balance 1,234,567,890",
            "Order 12345678 shipped",
        ).forEach { assertEquals(it, LogRedactor.redactSensitiveData(it)) }
    }

    @Test
    fun `a number with an Arabic word right against it is masked too`() {
        assertEquals("بطاقة **** **** **** 1234من بنك", LogRedactor.redactSensitiveData("بطاقة 4111 1111 1111 1234من بنك"))
        assertEquals("حساب ***********1234في دبي", LogRedactor.redactSensitiveData("حساب 123456789011234في دبي"))
        assertFalse(LogRedactor.redactSensitiveData("إلىAE070331234567890123456من").contains("0331"))
    }

    @Test
    fun `a character nobody sees inside a number does not let it through`() {
        assertEquals("card **** **** **** 1234", LogRedactor.redactSensitiveData("card 4111\u200b1111\u200b1111\u200b1234"))
    }
}
