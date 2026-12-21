package com.xemmy.mmbank.domain.ai

import com.xemmy.mmbank.domain.model.CapturedMessage
import com.xemmy.mmbank.domain.model.ParsedTransaction
import com.xemmy.mmbank.domain.model.ParsingRule
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionSource
import com.xemmy.mmbank.domain.parser.RuleCompiler
import com.xemmy.mmbank.domain.parser.TransactionParser
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiSelfHealingRuleGeneratorTest {

    @Test
    fun `generates a disabled pending rule that reproduces the same fields`() {
        val rawMessage = "You paid 46.12 AED at CoffeeShop today"
        val result = AiParseResult(true, BigDecimal("46.12"), "AED", "CoffeeShop")

        val rule = AiSelfHealingRuleGenerator.generate(rawMessage, result)

        assertNotNull(rule)
        assertFalse(rule!!.enabled)
        assertEquals(TransactionDirection.DEBIT, rule.direction)
        assertEquals(rawMessage, rule.sampleText)

        val match = Regex(rule.pattern, RegexOption.IGNORE_CASE).find(rawMessage)
        assertNotNull(match)
        assertEquals("46.12", match!!.groups["amount"]?.value)
        assertEquals("AED", match.groups["currency"]?.value?.uppercase())
    }

    @Test
    fun `received-a-payment message stages a credit candidate`() {
        // "payment" must not read as a debit cue: the shared parser vocabulary
        // (GenericExtractors.detectDirectionOverride) is word-bounded and
        // "received" is the explicit incoming-money signal.
        val rawMessage = "You received a payment of 85.00 USDT from Alice"
        val result = AiParseResult(true, BigDecimal("85.00"), "USDT", "Alice")

        val rule = AiSelfHealingRuleGenerator.generate(rawMessage, result)

        assertNotNull(rule)
        assertEquals(TransactionDirection.CREDIT, rule!!.direction)
        assertFalse(rule.enabled)
    }

    @Test
    fun `earliest direction keyword wins when both vocabularies appear`() {
        val rawMessage = "You paid 20.00 AED and received a confirmation"
        val result = AiParseResult(true, BigDecimal("20.00"), "AED", null)

        val rule = AiSelfHealingRuleGenerator.generate(rawMessage, result)

        assertNotNull(rule)
        assertEquals(TransactionDirection.DEBIT, rule!!.direction)
    }

    @Test
    fun `works without a merchant field`() {
        val rawMessage = "You paid 10.00 USD for this purchase"
        val result = AiParseResult(true, BigDecimal("10.00"), "USD", null)

        val rule = AiSelfHealingRuleGenerator.generate(rawMessage, result)

        assertNotNull(rule)
        val match = Regex(rule!!.pattern, RegexOption.IGNORE_CASE).find(rawMessage)
        assertNotNull(match)
    }

    @Test
    fun `amount not literally present in the message yields no candidate`() {
        val result = AiParseResult(true, BigDecimal("999.99"), "AED", "Shop")
        assertNull(AiSelfHealingRuleGenerator.generate("You paid 46.12 AED at Shop", result))
    }

    @Test
    fun `ambiguous direction yields no candidate`() {
        val result = AiParseResult(true, BigDecimal("42"), "AED", null)
        assertNull(AiSelfHealingRuleGenerator.generate("Something with a number 42 but no known shape", result))
    }

    @Test
    fun `non-transaction intent yields no candidate`() {
        val result = AiParseResult(false, null, null, null)
        assertNull(AiSelfHealingRuleGenerator.generate("Your statement is ready", result))
    }

    @Test
    fun `thousands-separated amount in the message is matched`() {
        val rawMessage = "You paid 1,234.56 AED for rent"
        val result = AiParseResult(true, BigDecimal("1234.56"), "AED", null)

        val rule = AiSelfHealingRuleGenerator.generate(rawMessage, result)

        assertNotNull(rule)
        val match = Regex(rule!!.pattern, RegexOption.IGNORE_CASE).find(rawMessage)
        assertTrue(match != null)
    }

    // ---- 0.184.3: the rule is built on the parser's text and fits the next message of its kind

    /** What capture does with an approved rule: the real parser over the message's normalized text. */
    private fun parseWith(rule: ParsingRule, body: String): ParsedTransaction? {
        val compiled = RuleCompiler.compile(rule.copy(enabled = true))
        assertNotNull("generated pattern must compile: ${rule.pattern}", compiled)
        return TransactionParser(listOf(compiled!!), "AED").parse(
            CapturedMessage(source = TransactionSource.SMS, sender = null, title = null, body = body, timestampMillis = 0L),
        )
    }

    private fun assertAmount(expected: String, parsed: ParsedTransaction?) {
        assertNotNull(parsed)
        assertEquals(0, BigDecimal(expected).compareTo(parsed!!.amount))
    }

    private val carrefour =
        "AED 1,250.00 was spent on your card ending 1234\nat CARREFOUR, DUBAI\non 21-Dec-2026 10:15 AM.\n" +
            "Available balance: AED 5,000.00"
    private val noon =
        "AED 46.12 was spent on your card ending 1234\nat NOON.COM, DUBAI\non 05-Jan-2027 3:20 PM.\n" +
            "Available balance: AED 953.88"

    @Test
    fun `a multi-line message gives a rule that parses it`() {
        val rule = AiSelfHealingRuleGenerator.generate(carrefour, AiParseResult(true, BigDecimal("1250.00"), "AED", "CARREFOUR"))
        assertNotNull(rule)
        assertEquals(carrefour, rule!!.sampleText)

        val parsed = parseWith(rule, carrefour)
        assertAmount("1250", parsed)
        assertEquals("AED", parsed!!.currencyCode)
        assertEquals("CARREFOUR", parsed.merchant)
        assertEquals(TransactionDirection.DEBIT, parsed.direction)
    }

    @Test
    fun `the next message with a new amount shop date time and balance still matches`() {
        val rule = AiSelfHealingRuleGenerator.generate(carrefour, AiParseResult(true, BigDecimal("1250.00"), "AED", "CARREFOUR"))!!

        val next = parseWith(rule, noon)
        assertAmount("46.12", next)
        assertEquals("NOON.COM", next!!.merchant)

        val dollars = parseWith(
            rule,
            "USD 20.00 was spent on your card ending 1234\nat AMAZON, DUBAI\non 06-Feb-2027 11:00 PM.\n" +
                "Available balance: AED 880.40",
        )
        assertAmount("20.00", dollars)
        assertEquals("USD", dollars!!.currencyCode)
        assertEquals("AMAZON", dollars.merchant)
    }

    @Test
    fun `two messages of the same kind make the same pattern so they stage one suggestion`() {
        val first = AiSelfHealingRuleGenerator.generate(carrefour, AiParseResult(true, BigDecimal("1250.00"), "AED", "CARREFOUR"))
        val second = AiSelfHealingRuleGenerator.generate(noon, AiParseResult(true, BigDecimal("46.12"), "AED", "NOON.COM"))
        assertNotNull(first)
        assertNotNull(second)
        assertEquals(first!!.pattern, second!!.pattern)
    }

    @Test
    fun `odd spaces direction marks and Arabic digits are matched as the parser sees them`() {
        val raw = "You spent AED\u00a0\u0661\u0662\u0665\u066B\u0665\u0660 at CARREFOUR\u200f on 21/12/2026"
        val rule = AiSelfHealingRuleGenerator.generate(raw, AiParseResult(true, BigDecimal("125.50"), "AED", "CARREFOUR"))
        assertNotNull(rule)

        val parsed = parseWith(rule!!, raw)
        assertAmount("125.50", parsed)
        assertEquals("CARREFOUR", parsed!!.merchant)
        assertEquals("LULU", parseWith(rule, "You spent AED 9.75 at LULU on 02/01/2027")?.merchant)
    }

    @Test
    fun `a balance is never the amount`() {
        // The AI read the balance: a rule built on it would read the balance on every later message.
        assertNull(
            AiSelfHealingRuleGenerator.generate(
                "AED 46.12 spent at SHOP. Avl bal AED 953.88",
                AiParseResult(true, BigDecimal("953.88"), "AED", "SHOP"),
            ),
        )
        // The purchase equals the balance: the purchase's copy becomes the amount.
        val rule = AiSelfHealingRuleGenerator.generate(
            "AED 46.12 spent at SHOP. Avl bal AED 46.12",
            AiParseResult(true, BigDecimal("46.12"), "AED", "SHOP"),
        )
        assertNotNull(rule)
        val next = parseWith(rule!!, "AED 10.00 spent at OTHER. Avl bal AED 36.12")
        assertAmount("10.00", next)
        assertEquals("OTHER", next!!.merchant)
    }

    @Test
    fun `the amount is never read from a date or a card ending`() {
        val dated = AiSelfHealingRuleGenerator.generate(
            "On 05/12/2026 you spent AED 12 at SHOP",
            AiParseResult(true, BigDecimal("12"), "AED", "SHOP"),
        )
        assertNotNull(dated)
        val nextDated = parseWith(dated!!, "On 06/01/2027 you spent AED 30 at OTHER SHOP")
        assertAmount("30", nextDated)
        assertEquals("OTHER SHOP", nextDated!!.merchant)

        val ending = AiSelfHealingRuleGenerator.generate(
            "Card ending 1250 spent AED 1250 at SHOP",
            AiParseResult(true, BigDecimal("1250"), "AED", "SHOP"),
        )
        assertNotNull(ending)
        assertAmount("80", parseWith(ending!!, "Card ending 1250 spent AED 80 at SHOP"))
    }

    @Test
    fun `a shop name that ends the message is captured whole`() {
        val rule = AiSelfHealingRuleGenerator.generate(
            "You spent AED 46.12 at CoffeeShop",
            AiParseResult(true, BigDecimal("46.12"), "AED", "CoffeeShop"),
        )
        assertNotNull(rule)
        assertEquals("CoffeeShop", parseWith(rule!!, "You spent AED 46.12 at CoffeeShop")?.merchant)
        assertEquals("Blue Bottle", parseWith(rule, "You spent AED 9.00 at Blue Bottle")?.merchant)
    }

    @Test
    fun `references masked cards and a balance glued to its code may change`() {
        val rule = AiSelfHealingRuleGenerator.generate(
            "Your card x1234 was charged AED 75.00 at UBER TRIP on 21DEC26. Ref FT26355ABC12",
            AiParseResult(true, BigDecimal("75.00"), "AED", "UBER TRIP"),
        )
        assertNotNull(rule)
        val next = parseWith(rule!!, "Your card x5678 was charged AED 12.50 at CAREEM on 02JAN27. Ref FT27002XYZ09")
        assertAmount("12.50", next)
        assertEquals("CAREEM", next!!.merchant)

        val glued = AiSelfHealingRuleGenerator.generate(
            "AED50.00 was spent on card XXX1234 on 21/12/2026 at CARREFOUR,AE. Avl Cr.Limit is AED5,000.00.",
            AiParseResult(true, BigDecimal("50.00"), "AED", "CARREFOUR"),
        )
        assertNotNull(glued)
        val nextGlued = parseWith(
            glued!!,
            "AED4.75 was spent on card XXX1234 on 02/01/2027 at LULU,AE. Avl Cr.Limit is AED4,321.50.",
        )
        assertAmount("4.75", nextGlued)
        assertEquals("LULU", nextGlued!!.merchant)
    }

    @Test
    fun `a one-time code the AI took for a payment stages nothing`() {
        // With the numbers free, a rule built on a code message would capture every later code.
        assertNull(
            AiSelfHealingRuleGenerator.generate(
                "OTP 482913: AED 99.00 will be charged at NOON. Do not share.",
                AiParseResult(true, BigDecimal("99.00"), "AED", "NOON"),
            ),
        )
    }

    @Test
    fun `a notification title in front of the message still matches`() {
        val rule = AiSelfHealingRuleGenerator.generate(carrefour, AiParseResult(true, BigDecimal("1250.00"), "AED", "CARREFOUR"))!!
        val compiled = RuleCompiler.compile(rule.copy(enabled = true))!!
        val parsed = TransactionParser(listOf(compiled), "AED").parse(
            CapturedMessage(
                source = TransactionSource.PUSH_NOTIFICATION,
                sender = "com.bank.app",
                title = "Card alert",
                body = noon,
                timestampMillis = 0L,
            ),
        )
        assertAmount("46.12", parsed)
        assertEquals("NOON.COM", parsed!!.merchant)
    }
}
