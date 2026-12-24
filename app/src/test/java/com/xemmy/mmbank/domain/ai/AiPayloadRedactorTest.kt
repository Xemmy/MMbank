package com.xemmy.mmbank.domain.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiPayloadRedactorTest {

    @Test
    fun `card numbers keep only their last four digits`() {
        val out = AiPayloadRedactor.redact("Spent AED 50 on card 4111 1111 1111 1234 at NOON")
        assertTrue(out, out.contains("**** **** **** 1234"))
        assertFalse(out, out.contains("4111"))
        assertTrue(out, out.contains("AED 50"))
    }

    @Test
    fun `long account numbers and IBANs are masked but keep the ending`() {
        val out = AiPayloadRedactor.redact("Credited to AE070331234567890123456 and a/c 123456789012345")
        assertFalse(out, out.contains("0331234567"))
        assertFalse(out, out.contains("12345678901"))
        assertTrue(out, out.contains("3456"))
    }

    @Test
    fun `a one-time code after its keyword is masked and the amount survives`() {
        val out = AiPayloadRedactor.redact("Your OTP is 482913 for AED 250.00 purchase at NOON")
        assertFalse(out, out.contains("482913"))
        assertTrue(out, out.contains("OTP is ${AiPayloadRedactor.CODE_MASK}"))
        assertTrue(out, out.contains("AED 250.00"))
    }

    @Test
    fun `a one-time code before its keyword is masked`() {
        val out = AiPayloadRedactor.redact("482913 is your verification code for AED 99")
        assertFalse(out, out.contains("482913"))
        assertTrue(out, out.contains("AED 99"))
    }

    @Test
    fun `other security codes are masked`() {
        assertFalse(AiPayloadRedactor.redact("Your PIN 4321 was changed").contains("4321"))
        assertFalse(AiPayloadRedactor.redact("CVV: 987 used").contains("987"))
        assertFalse(AiPayloadRedactor.redact("Verification code: 1234").contains("1234"))
    }

    @Test
    fun `emails and international phone numbers are masked`() {
        val out = AiPayloadRedactor.redact("Receipt sent to ahmed.k@example.com, call +971 50 123 4567 for help")
        assertFalse(out, out.contains("example.com"))
        assertFalse(out, out.contains("123 4567"))
        assertTrue(out, out.contains("[email]") && out.contains("[phone]"))
    }

    @Test
    fun `a message with nothing sensitive is returned unchanged`() {
        val message = "Spent AED 1,250.50 at CARREFOUR on 12/11/2026 with card ending 1234. Avail bal AED 3,400.00"
        assertEquals(message, AiPayloadRedactor.redact(message))
    }

    @Test
    fun `amounts that look like digit runs are not mistaken for phone numbers or codes`() {
        val message = "Debited USD 1234567.89 for order 2026 at AMAZON"
        assertEquals(message, AiPayloadRedactor.redact(message))
    }

    @Test
    fun `redaction is idempotent`() {
        val once = AiPayloadRedactor.redact("OTP 123456 card 4111111111111111 mail a@b.co +971501234567")
        assertEquals(once, AiPayloadRedactor.redact(once))
    }

    @Test
    fun `the prompt's own instructions pass through untouched`() {
        val prompt = AiTransactionPrompt.build("", listOf("Food", "Groceries"))
        assertEquals(prompt, AiPayloadRedactor.redact(prompt))
    }

    @Test
    fun `an amount after a code keyword is never mistaken for the code`() {
        val message = "482913 is your verification code for AED 250 at NOON"
        val out = AiPayloadRedactor.redact(message)
        assertFalse(out, out.contains("482913"))
        assertTrue(out, out.contains("AED 250"))
    }

    @Test
    fun `a code that follows the transaction details is masked and the amount kept`() {
        val out = AiPayloadRedactor.redact("OTP for transaction of AED 250 at NOON is 123456. Do not share.")
        assertFalse(out, out.contains("123456"))
        assertTrue(out, out.contains("AED 250"))
    }

    @Test
    fun `local phone numbers are masked in every spelling`() {
        listOf("call 050 123 4567 now", "call 04-123-4567 now", "call 0501234567 now").forEach {
            val out = AiPayloadRedactor.redact(it)
            assertFalse(out, out.contains("123"))
            assertTrue(out, out.startsWith("call ") && out.endsWith(" now"))
        }
    }

    @Test
    fun `a code after a decimal amount and a dotted shop name is masked`() {
        assertEquals(
            "Your OTP for purchase of AED 250.00 at NOON.COM is ${AiPayloadRedactor.CODE_MASK}. Do not share.",
            AiPayloadRedactor.redact("Your OTP for purchase of AED 250.00 at NOON.COM is 482913. Do not share."),
        )
    }

    @Test
    fun `arabic one-time codes are masked and the amount kept`() {
        val mask = AiPayloadRedactor.CODE_MASK
        mapOf(
            "رمز التحقق لعملية شراء بقيمة 250 درهم هو 482913" to "رمز التحقق لعملية شراء بقيمة 250 درهم هو $mask",
            "رمز التحقق: 482913 لعملية بقيمة 250.00 درهم" to "رمز التحقق: $mask لعملية بقيمة 250.00 درهم",
            "رمز التحقق الخاص بك 482913" to "رمز التحقق الخاص بك $mask",
            "كلمة المرور لمرة واحدة هي 482913" to "كلمة المرور لمرة واحدة هي $mask",
            "كلمة المرور لمرة واحدة 482913" to "كلمة المرور لمرة واحدة $mask",
            "482913 هو رمز التحقق لعملية بقيمة 250 درهم" to "$mask هو رمز التحقق لعملية بقيمة 250 درهم",
        ).forEach { (message, expected) ->
            val once = AiPayloadRedactor.redact(message)
            assertEquals(expected, once)
            assertEquals(expected, AiPayloadRedactor.redact(once))
        }
    }

    @Test
    fun `an arabic amount after a code word is not mistaken for the code`() {
        assertEquals(
            "رمز التحقق لعملية المبلغ: 1500 درهم هو ${AiPayloadRedactor.CODE_MASK}",
            AiPayloadRedactor.redact("رمز التحقق لعملية المبلغ: 1500 درهم هو 482913"),
        )
    }

    @Test
    fun `a code written right against its word or an Arabic one is masked`() {
        assertEquals("OTP${AiPayloadRedactor.CODE_MASK} for you", AiPayloadRedactor.redact("OTP482913 for you"))
        assertEquals("OTP: ${AiPayloadRedactor.CODE_MASK}لعملية", AiPayloadRedactor.redact("OTP: 482913لعملية"))
        assertEquals("OTP: ${AiPayloadRedactor.CODE_MASK}", AiPayloadRedactor.redact("OTP\u200f: 482913"))
    }
}
