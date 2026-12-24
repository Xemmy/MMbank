package com.xemmy.mmbank.domain.parser

/**
 * The integer part of a money amount, shared by every amount regex so they
 * all read the same numbers the same way:
 *  - Indian grouping "1,00,000" / "12,34,567" (lakh/crore, common in INR
 *    messages); before this, "INR 1,00,000.00" was read as 1;
 *  - Western grouping "1,234,567";
 *  - up to 9 plain digits. A 10+ digit run without separators is an order,
 *    card or account number, never a personal-finance amount.
 * Never starts in the middle of a longer digit run.
 */
object AmountPatterns {
    const val INTEGER = "(?<!\\d)(?:\\d{1,2}(?:,\\d{2})+,\\d{3}|\\d{1,3}(?:,\\d{3})+|\\d{1,9})"

    /**
     * Right after a number: it was read to its end, and it is not "5M" or "2 million" of an advert.
     * Without this, a pattern that finds something it can't use behind the amount settles for less of
     * it: "AED 1,000.50من" was read as 1,000 on the phone, whose regular expressions count Arabic
     * letters as letters (`\b`), and "AED 1,234.5678" as 1.
     */
    const val WHOLE = "(?!\\d|\\.\\d|,\\d{3}(?!\\d)|(?:k|mn?|bn)(?![A-Za-z])|\\s?(?:million|billion)(?![A-Za-z]))"
}
