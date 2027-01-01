package com.xemmy.mmbank.domain.parser

import com.xemmy.mmbank.domain.ai.AiPayloadRedactor
import com.xemmy.mmbank.domain.intelligence.BillDetector
import com.xemmy.mmbank.domain.intelligence.LoanPayment
import com.xemmy.mmbank.domain.intelligence.NeverSubscription
import com.xemmy.mmbank.domain.ledger.TransactionKindDetector
import com.xemmy.mmbank.domain.ledger.TransferHalf
import com.xemmy.mmbank.domain.model.CapturedMessage
import com.xemmy.mmbank.domain.model.TransactionSource
import com.xemmy.mmbank.domain.paylater.PayLaterProviders
import com.xemmy.mmbank.util.LogRedactor
import java.lang.reflect.Modifier
import java.util.regex.Pattern
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The phone reads patterns with another engine than these tests: there `\d`, `\w` and `\b` count
 * the letters and digits of every script, here only Latin ones. "AED 1,000.50من" is the case that
 * bites: an Arabic word written right against the amount leaves no `\b` after it, and the pattern
 * quietly settles for "AED 1,000". [Pattern.UNICODE_CHARACTER_CLASS] makes this engine count like
 * the phone's, so every pattern that reads a message has to give the same answer both ways.
 *
 * When this fails, write the edge out: [AmountPatterns.WHOLE] after an amount, `(?!\d)` or
 * `(?![A-Za-z])` elsewhere, never `\b`.
 */
class PhoneRegexTest {

    private val readers: List<Any> = listOf(
        BuiltInRules, ParseGuards, OfferGuard, GenericExtractors, BuiltInFill, BalanceExtractor, MerchantTail,
        CardEndingExtractor, MessageDateExtractor, MessageAmountMask, BankDetailsParser, CaptureLogFormatter,
        TextNormalizer, TransactionParser.Companion, TransactionKindDetector, BillDetector, LoanPayment, NeverSubscription,
        PayLaterProviders, AiPayloadRedactor, LogRedactor, TransferHalf, com.xemmy.mmbank.domain.ledger.OwnMove,
        com.xemmy.mmbank.domain.paylater.TabbyMoney,
    )

    /** Every pattern [reader] holds: on its own, in a list, or inside a rule of a list. */
    private fun patternsOf(reader: Any): List<Regex> =
        reader.javaClass.let { if (it.simpleName == "Companion") it.enclosingClass!! else it }.declaredFields.filter { Modifier.isStatic(it.modifiers) }.flatMap { field ->
            field.isAccessible = true
            patternsIn(field.get(null))
        }

    private fun patternsIn(value: Any?): List<Regex> = when (value) {
        is Regex -> listOf(value)
        is Iterable<*> -> value.flatMap { item ->
            if (item is Regex || item == null || !item.javaClass.name.startsWith("com.xemmy")) {
                patternsIn(item)
            } else {
                item.javaClass.declaredFields.filter { it.type == Regex::class.java }.mapNotNull { it.isAccessible = true; it.get(item) as Regex? }
            }
        }
        else -> emptyList()
    }

    private fun Regex.asOnThePhone(): Regex =
        Pattern.compile(pattern, toPattern().flags() or Pattern.UNICODE_CHARACTER_CLASS).toRegex()

    private fun found(regex: Regex, text: String): List<String> =
        regex.findAll(text).map { m -> "${m.range}${m.groupValues}" }.toList()

    private val texts = listOf(
        // The usual ones.
        "Your card ending 1234 was used for AED 75.50 at CARREFOUR MOE on 24/12/2026. Available limit AED 9,200.00",
        "AED 1,234.50 has been debited from your account XXX0001 on 24-DEC-2026 10:15. Avl Bal: AED 9,000.00",
        "تم خصم 1,000.50 درهم من بطاقتك 1234 لدى كارفور بتاريخ 24/12/2026. الرصيد المتوفر 9,000.00 درهم",
        "تم إيداع راتبك بمبلغ AED 12,000.00 في حسابك XXX0001",
        "482913 is your OTP for AED 250.00 at NOON.COM. Never share it",
        // An Arabic word written right against the number, the currency or the card.
        "AED 1,000.50من حسابك XXX0001 تم خصم",
        "تم خصم AED1,000.50من بطاقتك 1234 لدى كارفور",
        "تم خصم مبلغ1,000.50درهم من بطاقتك المنتهية بـ1234لدى كارفور",
        "خصمAED 75.50من البطاقة ••7316في NOON",
        "شراء بقيمة AED 75.50في CARREFOUR",
        "رصيدكAED 9,000.00والحدAED 20,000.00متاح",
        "بتاريخ24/12/2026الساعة10:15تم خصم 50.00درهم",
        "رمز التحقق482913لعملية بقيمة AED 250.00لدى NOON",
        "حولت AED 500.00إلى AE070331234567890123456من حسابك",
        "بطاقة 4111 1111 1111 1234من بنك، حساب 1234567890123456في دبي، هاتف 0551234567من فضلك",
        "الآيبانAE070331234567890123456والسويفتEBILAEADوالعملةAED",
        "فاتورة du رقم العقد 2001234567بمبلغ AED 150.00شكرا",
        // Accents and other alphabets.
        "You spent AED 45.00 at CAFÉ RÉNÉ on 24 Dec 2026",
        "AED 45.00à CAFÉ was debited from your card 1234é",
        "You paid USD 9.99в APPLE.COM/BILL",
    )

    @Test
    fun `every pattern reads a message the way the phone does`() {
        val differ = mutableListOf<String>()
        for (reader in readers) {
            val patterns = patternsOf(reader)
            assertTrue("no patterns found in ${reader.javaClass.simpleName}", patterns.isNotEmpty())
            for (regex in patterns) {
                val phone = regex.asOnThePhone()
                for (text in texts) {
                    val here = found(regex, text)
                    val there = found(phone, text)
                    if (here != there) differ += "${reader.javaClass.simpleName} /${regex.pattern.take(90)}/ on \"$text\": here $here, phone $there"
                }
            }
        }
        assertTrue("${differ.size} differ:\n" + differ.joinToString("\n"), differ.isEmpty())
    }

    @Test
    fun `an amount keeps its fils with an Arabic word right after it`() {
        val parser = TransactionParser(BuiltInRules.all.map { it.copy(pattern = it.pattern?.asOnThePhone()) }, "AED")
        fun amount(text: String) =
            parser.parse(CapturedMessage(TransactionSource.SMS, "MYBANK", null, text, 0L))?.amount?.toPlainString()
        assertEquals("1000.50", amount("AED 1,000.50من حسابك XXX0001 تم خصم"))
        assertEquals("1000.50", amount("تم خصم AED1,000.50من بطاقتك 1234 لدى كارفور"))
        assertEquals("100.50", amount("AED 100.50has been debited from your account XXX0001"))
    }
}
