package com.xemmy.mmbank.domain.parser

/**
 * Tells an advert's figure from a payment: "5% back on every AED 100 spent", "minimum purchase of
 * AED 100", "Win AED 100,000", "Deposit AED 10,000 and win a car", "خصم 50 درهم على طلبك". Banks
 * send these from the same sender as real payments, in the same words, so only the words right
 * around the figure give them away; a real payment in the same message is still read. Applied to
 * built-in rules only, like [ParseGuards].
 */
object OfferGuard {

    /** What an advert waits for the reader to do: "when you spend", "once you've paid". */
    private const val YOU_DO =
        "\\b(?:when|if|once|after|whenever)\\s+(?:you|u)(?:['’]ve|\\s+have)?\\s+(?:spend|spent|refer|pay|paid|use|shop|open|transfer|" +
            "deposit|sign|register|download|invite|order|buy|activate|apply|top|book|switch|join|make|set|add|link|load)\\b"

    /** Right before the figure. */
    private val BEFORE = Regex(
        // "every AED 100", "up to AED 500", "orders over AED 50"
        "(?:\\b(?:every|each|per|up\\s?to|as\\s+(?:low|little|much)\\s+as|starting\\s+(?:from|at)|over|above|more\\s+than|" +
            "at\\s+least|less\\s+than|below|under)|" +
            // "minimum purchase of", "min. spend"; not "30 min" of parking
            "(?<!\\d)(?<!\\d\\s)\\b(?:minimum|min\\.?(?=\\s+(?:purchase|spend|order|transaction|of\\b)))" +
            "(?:\\s+(?:purchase|spend(?:ing)?|order|transaction|basket|deposit|balance|salary))?(?:\\s+(?:value|amount))?(?:\\s+(?:of|is))?|" +
            // "Get AED 200", "Win up to", "get a refund of"
            "(?<!you\\s)\\b(?:get|win|earn|enjoy|save|unlock|redeem|(?:and|to|will|can)\\s+receive)" +
            "(?:\\s+(?:an?|flat|extra|free|instant|additional|the|of|refund|credit|cash|cashback|bonus|welcome|reward|gift|voucher)){0,4}|" +
            // "when you spent AED 2,000"
            "$YOU_DO(?:\\s+(?:a|of|your|first|purchase|minimum)){0,3}|" +
            // "Convert your purchase of AED 1,200.00 into easy instalments"
            "\\bconvert\\s+(?:your|this|the|an?|any)\\s[^.!?]{0,40}|" +
            "(?<![\\u0621-\\u064A])(?:حتى|يصل|يصل\\s+إلى|لغاية|كل|بحد\\s+أدنى|(?:أكثر|أقل)\\s+من|(?:تزيد|يزيد)\\s+(?:عن|على)|لا\\s+(?:تقل|يقل)\\s+عن)" +
            "(?:\\s+(?:مبلغ|قيمة|بقيمة|شراء|عملية))*|" +
            "(?<![\\u0621-\\u064A])و?(?:احصل|أحصل|اربح|اكسب|وفر|استمتع|تمتع)(?:وا|ي)?(?:\\s+[\\u0621-\\u064A]+){0,3})\\s*$",
        RegexOption.IGNORE_CASE,
    )

    /** Right after the figure: "and above", "or more". */
    private val AFTER = Regex(
        "^\\s*(?:(?:and|or|&)\\s+(?:above|more|over|higher)\\b|(?:أو|او|و)\\s*(?:أكثر|اكثر|ما\\s+فوق|فأكثر)|فأكثر|فما\\s+فوق)",
        RegexOption.IGNORE_CASE,
    )

    /** After the figure, unless the words before it say the money already moved. */
    private val AFTER_UNLESS_DONE = Regex(
        "^(?:\\s*off\\b|\\s*discount\\b|(?:[^.!?;]|\\.(?=\\S)){0,60}?$YOU_DO|" +
            "\\s*(?:على|عند)\\s+(?:طلب|مشتريات|الشراء|شراء|أول|كل))",
        RegexOption.IGNORE_CASE,
    )

    /** "Deposit AED 10,000 to your account and win a car": the money is still to be spent. */
    private val AND_WIN = Regex(
        "^(?:[^.!?;]|\\.(?=\\S)){0,70}?\\b(?:and|to|&)\\s+(?:win|get|earn|enjoy|save|receive|unlock|claim|stand|be\\s+entered)\\b",
        RegexOption.IGNORE_CASE,
    )

    private val DONE_BEFORE = Regex(
        "\\b(?:paid|spent|debited|deducted|charged|withdrawn|transferred|sent|received|credited|used|" +
            "(?<!make\\sa\\s)(?<!any\\s)(?<!single\\s)(?<!next\\s)(?:purchase|payment|transaction|trx\\.?)\\s+of)\\b[^.!?;]{0,40}$|" +
            "(?<![\\u0621-\\u064A])تمت?\\s[^.!?؟]{0,40}$",
        RegexOption.IGNORE_CASE,
    )
    private val DONE_AFTER = Regex(
        "^\\s*(?:has\\s+been\\s+|was\\s+|were\\s+)?(?:successfully\\s+)?" +
            "(?:paid|spent|debited|deducted|charged|withdrawn|transferred|sent|received|credited|purchase|payment)\\b",
        RegexOption.IGNORE_CASE,
    )

    private val MOVED_AFTER = Regex(
        "^\\s*(?:has\\s+been|have\\s+been|was|were)\\s+(?:\\w+ly\\s+)?(?:paid|debited|deducted|charged|withdrawn|transferred|sent|received|credited|refunded)\\b",
        RegexOption.IGNORE_CASE,
    )

    /** True when the figure (with its currency) at [start]..[end] is what an advert promises or asks for. */
    fun isOffer(text: String, start: Int, end: Int): Boolean {
        val before = text.substring(0, start).takeLast(80)
        val after = text.substring(end + 1).take(100)
        // "The minimum amount of AED 100.00 was debited from your account" is a payment all the same.
        if (MOVED_AFTER.containsMatchIn(after)) return false
        if (BEFORE.containsMatchIn(before) || AFTER.containsMatchIn(after)) return true
        if (DONE_BEFORE.containsMatchIn(before)) return false
        return AFTER_UNLESS_DONE.containsMatchIn(after) ||
            (AND_WIN.containsMatchIn(after) && !DONE_AFTER.containsMatchIn(after))
    }

    /** True when the text has money in it, and every figure is an advert's. */
    fun isOnlyOffers(text: String): Boolean {
        val found = GenericExtractors.amounts(text).take(MAX_FIGURES).toList()
        return found.isNotEmpty() && found.all { isOffer(text, it.start, it.end) }
    }

    private const val MAX_FIGURES = 12
}
