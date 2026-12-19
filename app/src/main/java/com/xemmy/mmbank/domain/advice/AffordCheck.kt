package com.xemmy.mmbank.domain.advice

import com.xemmy.mmbank.domain.parser.AmountPatterns
import com.xemmy.mmbank.domain.parser.CurrencyNormalizer
import com.xemmy.mmbank.util.Digits

/**
 * "Can I afford 5,000?": a one-off purchase checked against the same numbers the Money coach
 * uses (cash you hold, what is due before payday, a typical month of needs). Pure and
 * JVM-testable; the Copilot asks, the app feeds it an [AdviceSnapshot].
 */
object AffordCheck {

    enum class Kind {
        /** Cash covers it, what is due before payday, and a month of needs on top. */
        COMFORTABLE,

        /** Covered, but it would eat into the month-of-needs cushion. */
        TIGHT,

        /** You hold the cash, but not enough would be left for what is due before payday. */
        SHORT_BEFORE_PAYDAY,

        /** You do not hold that much cash and savings. */
        NO_CASH,
    }

    data class Verdict(
        val kind: Kind,
        val amount: Double,
        val cash: Double,
        /** Due before payday; 0 when no payday is known. */
        val committed: Double,
        val paydayKnown: Boolean,
        /** Cash left after the purchase and what is due. Negative when short. */
        val spare: Double,
        /** Months of essential spending the cash after the purchase would cover; null without a typical need. */
        val monthsOfNeedsLeft: Double?,
    )

    private val ASK = Regex("""\bafford\b""")
    private val AMOUNT = Regex("(" + AmountPatterns.INTEGER + """)(\.\d{1,2})?(?:\s*(k)\b)?""")

    private const val MONEY_WORDS = "aed|dhs?|dirhams?|usd|dollars?|bucks|eur|euros?|gbp|pounds?|sar|riyals?|" +
        "qar|kwd|bhd|omr|egp|inr|rupees?|pkr|jpy|cny|chf|cad|aud"
    private const val MONEY_TOKEN = "(?:(?<!\\p{L})(?:$MONEY_WORDS)(?!\\p{L})|[€£₹₺¥\$])"
    private val CURRENCY_BEFORE = Regex("($MONEY_TOKEN)\\.?\\s*\$")
    private val CURRENCY_AFTER = Regex("^\\s*($MONEY_TOKEN)")

    /** What a "can I afford ..." question asks about; [currencyCode] is null when it names no currency. */
    data class Ask(val amount: Double, val currencyCode: String?)

    /**
     * The price in a "can I afford ..." question, or null when it is not that question or names none.
     * With several numbers ("an iPhone 16 for 5000") the ones next to a currency win, then the largest.
     */
    fun parse(question: String): Ask? {
        val text = Digits.fold(question).lowercase()
        val ask = ASK.find(text) ?: return null
        val after = text.substring(ask.range.last + 1)
        val asks = AMOUNT.findAll(after).mapNotNull { m ->
            val before = after.substring(0, m.range.first)
            val rest = after.substring(m.range.last + 1)
            val currency = (CURRENCY_BEFORE.find(before) ?: CURRENCY_AFTER.find(rest))?.groupValues?.get(1)
            // "ps5", "256gb": part of a product name, not a price.
            val glued = before.lastOrNull()?.isLetter() == true || rest.firstOrNull()?.isLetter() == true
            if (currency == null && glued) return@mapNotNull null
            val whole = m.groupValues[1].replace(",", "").toDoubleOrNull() ?: return@mapNotNull null
            val fraction = m.groupValues[2].takeIf { it.isNotEmpty() }?.toDoubleOrNull() ?: 0.0
            val value = (whole + fraction) * if (m.groupValues[3].isNotEmpty()) 1_000.0 else 1.0
            Ask(value, currency?.let(::currencyOf)).takeIf { value > 0.0 }
        }.toList()
        return asks.filter { it.currencyCode != null }.ifEmpty { asks }.maxByOrNull { it.amount }
    }

    /** Just the amount of [parse]. */
    fun parseAmount(question: String): Double? = parse(question)?.amount

    private fun currencyOf(token: String): String? = when {
        token.startsWith("dirham") -> "AED"
        token.startsWith("dollar") || token == "bucks" -> "USD"
        token.startsWith("euro") -> "EUR"
        token.startsWith("pound") -> "GBP"
        token.startsWith("riyal") -> "SAR"
        token.startsWith("rupee") -> "INR"
        else -> CurrencyNormalizer.normalize(token)
    }

    /** Reply when the price is in a currency with no exchange rate: never judged at face value. */
    fun noRateWording(currencyCode: String, baseCurrency: String): String =
        "I have no exchange rate for $currencyCode yet, so I can't compare that with your money. " +
            "Ask again with the price in ${baseCurrency.uppercase()}."

    fun evaluate(amount: Double, s: AdviceSnapshot): Verdict {
        val committed = s.dueBeforePayday ?: 0.0
        val cash = s.liquidBalance
        val spare = cash - committed - amount
        val need = s.baselines.medianNeed
        val kind = when {
            cash < amount -> Kind.NO_CASH
            spare < 0.0 -> Kind.SHORT_BEFORE_PAYDAY
            need > 0.0 && spare < need -> Kind.TIGHT
            else -> Kind.COMFORTABLE
        }
        return Verdict(
            kind = kind,
            amount = amount,
            cash = cash,
            committed = committed,
            paydayKnown = s.dueBeforePayday != null,
            spare = spare,
            monthsOfNeedsLeft = if (need > 0.0) Math.max(0.0, cash - amount) / need else null,
        )
    }

    /** One short paragraph, with the numbers used. [money] formats base-currency amounts. */
    fun wording(v: Verdict, money: (Double) -> String): String {
        val due = if (v.paydayKnown) {
            "${money(v.committed)} due before payday"
        } else {
            "no payday set, so nothing reserved for what is due"
        }
        val months = v.monthsOfNeedsLeft?.let { " That leaves about ${String.format(java.util.Locale.US, "%.1f", it)} months of essentials in cash." } ?: ""
        return when (v.kind) {
            Kind.COMFORTABLE ->
                "Yes, ${money(v.amount)} fits. You hold ${money(v.cash)} and $due; after both you would still have ${money(v.spare)}.$months"
            Kind.TIGHT ->
                "Possible, but tight. You hold ${money(v.cash)} and $due; after ${money(v.amount)} only ${money(v.spare)} would remain, less than a typical month of needs.$months"
            Kind.SHORT_BEFORE_PAYDAY ->
                "Not yet. You hold ${money(v.cash)}, but with $due, ${money(v.amount)} would leave you ${money(-v.spare)} short before payday."
            Kind.NO_CASH ->
                "Not from what you hold: ${money(v.amount)} is more than the ${money(v.cash)} in your cash and savings."
        }
    }
}
