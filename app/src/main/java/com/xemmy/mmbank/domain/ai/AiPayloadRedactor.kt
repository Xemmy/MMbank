package com.xemmy.mmbank.domain.ai

import com.xemmy.mmbank.util.LogRedactor

/**
 * Masks what a bank message carries that no transaction parser needs, before
 * the text is POSTed to an online AI provider (backlog B.6 / #33).
 *
 * Masked: card, account and IBAN numbers (last 4 digits kept, as the parser
 * only ever uses the ending -- see [LogRedactor]), one-time passwords and
 * other security codes, e-mail addresses, international phone numbers and
 * local UAE phone numbers ("050 123 4567"; unspaced ones are masked by [LogRedactor]).
 *
 * Deliberately left alone: amounts, currencies, merchants, dates and
 * balances. The model needs those to answer, and a redactor that damaged
 * them would turn into silent mis-parses. Idempotent, and a message with
 * nothing sensitive in it comes back unchanged.
 *
 * Applies to online providers (the on-device engine's text never leaves the
 * phone, see [com.xemmy.mmbank.data.ai.OpenAiCompatibleEngine]) and to the
 * on-device AI call log.
 */
object AiPayloadRedactor {

    const val CODE_MASK = "••••"

    private const val CODE_WORDS =
        """otp|one[- ]?time[- ](?:password|passcode|code|pin)|verification code|security code|passcode|password|cvv2?|cvc|pin"""

    // Edges are written out for Latin letters and digits: `\b` counts Arabic letters on the
    // phone, so "OTP" with an Arabic word written right against it would not be found there.
    private const val WORD = """(?<![A-Za-z])(?:$CODE_WORDS)(?![A-Za-z])"""

    /**
     * "OTP is 482913", "verification code: 1234", "PIN 4321" -- the keyword stays, the digits go.
     * Only separators may sit between keyword and code, so an amount further along the
     * sentence ("verification code for AED 250") is never mistaken for it.
     */
    private val codeAfterKeyword = Regex(
        """($WORD[ :=\-]*(?:(?:is|was)\s+)?)\d{3,8}(?![\dA-Za-z])""",
        RegexOption.IGNORE_CASE,
    )

    /**
     * "OTP for transaction of AED 250.00 at NOON.COM is 123456" -- the code is whatever follows the
     * first "is". A dot inside a number or name is crossed, the end of the sentence is not.
     */
    private val codeAfterIs = Regex(
        """($WORD(?:[^.\n]|\.(?=\w)){0,80}?(?<![A-Za-z])is\s+)\d{4,8}(?![\dA-Za-z]|[.,]\d)""",
        RegexOption.IGNORE_CASE,
    )

    /** "482913 is your OTP" -- the digits come first. */
    private val codeBeforeKeyword = Regex(
        """(?<![\dA-Za-z])\d{4,8}(?=\s+(?:is|as)\s+(?:your|the)\s+(?:otp|one[- ]?time|verification|security|login|passcode))""",
        RegexOption.IGNORE_CASE,
    )

    private const val ARABIC_CODE_WORDS =
        """رمز\s+(?:التحقق|الأمان|التأكيد|الدخول)|الرمز\s+السري|كلمة\s+(?:المرور|السر)"""

    /** "رمز التحقق: 482913", "رمز التحقق لعملية بقيمة 250 درهم هو 482913" -- never a number with a currency. */
    private val arabicCodeAfter = Regex(
        """((?:$ARABIC_CODE_WORDS)(?:(?:\s+(?:الخاصة?\s+بك|لمرة\s+واحدة))*[ :\-]*|(?:[^.\n]|\.(?=\w)){0,80}?(?:هو|هي|:)\s*))""" +
            """\d{4,8}(?!\d|[.,]\d|\s?(?:AED|SAR|USD|EGP|درهم|ريال|جنيه|د\.إ))""",
    )

    /** "482913 هو رمز التحقق" */
    private val arabicCodeBefore = Regex("""(?<![\d.,])\d{4,8}(?=\s+(?:هو|هي)\s+(?:$ARABIC_CODE_WORDS))""")

    private val email = Regex("""[A-Za-z0-9_.+-]+@[A-Za-z0-9_-]+(?:\.[A-Za-z0-9_-]+)+""")

    /** Only explicit international numbers; a bare digit run could just as well be an amount. */
    private val phone = Regex("""\+\d{1,3}[ -]?\d[\d -]{6,12}\d""")

    /** A spaced or dashed local mobile/landline: "050 123 4567", "04-123-4567". */
    private val localPhone = Regex("""(?<![\d.,])0(?:5\d|[234679])[ -]\d{3}[ -]?\d{4}(?![\d]|[.,]\d)""")

    fun redact(text: String): String {
        var out = LogRedactor.redactSensitiveData(text)
        out = codeAfterKeyword.replace(out) { it.groupValues[1] + CODE_MASK }
        out = codeAfterIs.replace(out) { it.groupValues[1] + CODE_MASK }
        out = codeBeforeKeyword.replace(out, CODE_MASK)
        out = arabicCodeAfter.replace(out) { it.groupValues[1] + CODE_MASK }
        out = arabicCodeBefore.replace(out, CODE_MASK)
        out = email.replace(out, "[email]")
        out = phone.replace(out, "[phone]")
        out = localPhone.replace(out, "[phone]")
        return out
    }
}
