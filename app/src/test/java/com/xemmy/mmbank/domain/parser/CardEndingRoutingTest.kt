package com.xemmy.mmbank.domain.parser

import com.xemmy.mmbank.domain.model.CapturedMessage
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionSource
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Card-ending routing tier (Signature → Keyword/Regex → **Card Ending** →
 * unparsed). Covers the confirmed real-world miss: a merchant-side spend
 * notification "AED27.60 with Tabby Cash Card ••4543" that carries no verb
 * keyword and no signature, so it matched nothing and was silently dropped
 * while the paired issuer "You've earned AED 0.83 cashback" was captured.
 */
class CardEndingRoutingTest {

    private val parser = TransactionParser(BuiltInRules.all)

    private fun msg(body: String) = CapturedMessage(
        source = TransactionSource.PUSH_NOTIFICATION,
        sender = "com.tabby.app",
        title = null,
        body = body,
        timestampMillis = 1_700_000_000_000,
    )

    /** 1. The failing message now routes via its card ending. */
    @Test
    fun tabbyCashCardSpend_routesByCardEnding() {
        val parsed = parser.parse(msg("AED27.60 with Tabby Cash Card ••4543"))

        assertNotNull("keyword-less card-ending message must be captured", parsed)
        parsed!!
        assertEquals(TransactionDirection.DEBIT, parsed.direction)
        assertEquals(0, BigDecimal("27.60").compareTo(parsed.amount))
        assertEquals("AED", parsed.currencyCode)
        assertEquals("4543", parsed.accountNumberSuffix)
        assertEquals("cardending.marker", parsed.matchedRuleName)
    }

    /** 2. The extractor recognizes every card-marker form and nothing else. */
    @Test
    fun cardEndingExtractor_marks() {
        assertEquals("4543", CardEndingExtractor.extract("Tabby Cash Card ••4543"))
        assertEquals("4543", CardEndingExtractor.extract("card •4543"))
        assertEquals("4543", CardEndingExtractor.extract("card *4543"))
        assertEquals("4543", CardEndingExtractor.extract("ending 4543"))
        assertEquals("4543", CardEndingExtractor.extract("ending in 4543"))
        assertNull(CardEndingExtractor.extract("invoice 2024 total AED27.60"))
    }

    /** 3. An untrusted ending is never consumed — no fabricated transaction. */
    @Test
    fun unknownCardEnding_fallsThrough() {
        assertNull(parser.parse(msg("AED27.60 with card ••9999")))
    }

    /** 3b. An ending the user owns routes without any card wording. */
    @Test
    fun ownCardEnding_routesWithoutMarker() {
        val own = TransactionParser(BuiltInRules.all, trustedCardEndings = setOf("7788"))
        val parsed = own.parse(msg("AED 12.50 with card ••7788"))
        assertNotNull(parsed)
        assertEquals("cardending.account", parsed!!.matchedRuleName)
        assertEquals("7788", parsed.accountNumberSuffix)
        assertEquals(TransactionDirection.DEBIT, parsed.direction)
        assertNull("another card still falls through", own.parse(msg("AED 12.50 with card ••9999")))
    }

    /** 3c. Endings compare by suffix, so a longer stored number still matches the printed last digits. */
    @Test
    fun registry_matchesBySuffix() {
        val trusted = setOf("004543")
        assertNotNull(CardEndingRegistry.lookup("4543", "x", trusted))
        assertNull(CardEndingRegistry.lookup("4544", "x", trusted))
        assertNull(CardEndingRegistry.lookup(null, "Tabby Cash Card", trusted))
        assertNotNull(CardEndingRegistry.lookup("1111", "Spotii card ••1111", emptySet()))
    }

    /** 4. Regression: the non-spaced, no-thousands amount parses reliably. */
    @Test
    fun genericAmount_parsesNonSpacedAmount() {
        val extracted = GenericExtractors.extractAmount("AED27.60")
        assertNotNull(extracted)
        assertEquals(0, BigDecimal("27.60").compareTo(extracted!!.amount))
        assertEquals("AED", extracted.currencyCode)
    }

    /** 5. Messages that name the user's own card but moved no money are never routed by its ending. */
    @Test
    fun ownCardEnding_ignoresOtpDeclinedAndStatement() {
        val own = TransactionParser(BuiltInRules.all, trustedCardEndings = setOf("4543"))
        listOf(
            "123456 is your OTP for AED 350.00 at NOON on card ending 4543. Do not share it.",
            "Your purchase of AED 350.00 at NOON using card ending 4543 was declined",
            "Your Credit Card ending 4543 statement: total due AED 3,600.00",
            "AED 3,600.00 is due on 10 Dec for card ending 4543",
            // A safety footer does not turn a code into a spend.
            "482913 for AED 350.00 at NOON on card ending 4543. Never share your OTP with anyone.",
            "Use 482913 to approve AED 350.00 at NOON on card ending 4543. Never share your OTP with anyone.",
        ).forEach { assertNull(it, own.parse(msg(it))) }
    }

    /** 5b. The genuine keyword-less spend on that card still parses, even with a next-due footer. */
    @Test
    fun ownCardEnding_realSpendStillRoutes() {
        val own = TransactionParser(BuiltInRules.all, trustedCardEndings = setOf("4543"))
        listOf(
            "AED 27.60 with Card ••4543",
            "AED 27.60 with Card ••4543. Your next payment is due on 10 Dec",
            "AED 27.60 with Card ••4543. Avl limit AED 972.40. Never share your OTP with anyone.",
        ).forEach {
            val parsed = own.parse(msg(it))
            assertNotNull(it, parsed)
            assertEquals(0, BigDecimal("27.60").compareTo(parsed!!.amount))
            assertEquals("cardending.account", parsed.matchedRuleName)
        }
    }

    /** 5c. A statement on an unnumbered credit card is not income. */
    @Test
    fun creditCardStatement_isNotACredit() {
        assertNull(parser.parse(msg("Your Credit Card statement: total due AED 3,600.00")))
    }

    /** 5d. A debit-card spend that only mentions the statement is still a spend. */
    @Test
    fun debitCardSpend_withStatementFooterStillParses() {
        val parsed = parser.parse(
            msg("Debit Card ending 1234 used for AED 50.00 at SHOP. It will show in your statement"),
        )
        assertNotNull(parsed)
        assertEquals(0, BigDecimal("50.00").compareTo(parsed!!.amount))
        assertEquals(TransactionDirection.DEBIT, parsed.direction)
    }
}
