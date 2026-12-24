package com.xemmy.mmbank.domain.intelligence

import com.xemmy.mmbank.ui.util.Say
import com.xemmy.mmbank.ui.util.days

/** The sentences of [WhatChangedWording]; `%n$s` marks where a value goes. English is the reference and the test default. */
enum class WhatChangedText(
    val english: String,
    /** Its value is a number of days, worded as "5 days" (see [worded]). */
    private val countsDays: Boolean = false,
) {
    NO_SPEND("No spending this week."),
    SPENT("Spent %1\$s this week."),
    SPENT_SAME("Spent %1\$s this week, about the same as last week."),
    SPENT_MORE("Spent %1\$s this week, %2\$s more than last week (%3\$s)."),
    SPENT_LESS("Spent %1\$s this week, %2\$s less than last week (%3\$s)."),
    CAPTURE_QUIET("No bank messages captured for %1\$s. Capture may have stopped.", countsDays = true),
    CAP_OVER("%1\$s is over its cap: %2\$s of %3\$s."),
    CAP_AT("%1\$s is at %2\$s of its %3\$s cap."),
    UNUSUAL("Unusual: %1\$s at %2\$s, %3\$s your usual."),
    DUE_CARD("%1\$s payment of %2\$s %3\$s."),
    DUE_OTHER("%1\$s (%2\$s) %3\$s."),
    NEW_SUB("New subscription: %1\$s, %2\$s."),
    PRICE_UP("%1\$s went up from %2\$s to %3\$s."),
    PRICE_DOWN("%1\$s went down from %2\$s to %3\$s."),
    SWING_UP("%1\$s: %2\$s this week, up from %3\$s."),
    SWING_NEW("%1\$s: %2\$s this week, nothing last week."),
    COACH("Money coach: %1\$s"),
    DUE_AGO("was due %1\$s ago", countsDays = true),
    DUE_YESTERDAY("was due yesterday"),
    DUE_TODAY("is due today"),
    DUE_TOMORROW("is due tomorrow"),
    DUE_IN("is due in %1\$s", countsDays = true),
    TITLE("Your week in money");

    /** The values as they go into the sentence. */
    fun worded(args: List<Any>, say: Say = Say.English): List<Any> =
        if (countsDays) args.map { if (it is Number) say.days(it) else it } else args

    companion object {
        fun english(key: WhatChangedText, args: List<Any>): String = String.format(key.english, *key.worded(args).toTypedArray())
    }
}
