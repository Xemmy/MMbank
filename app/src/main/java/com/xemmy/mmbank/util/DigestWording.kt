package com.xemmy.mmbank.util

import android.content.Context
import com.xemmy.mmbank.R
import com.xemmy.mmbank.domain.intelligence.WhatChangedText
import com.xemmy.mmbank.ui.util.Say

/** Localised sentences for the weekly digest (see [WhatChangedText]). */
fun Context.digestText(key: WhatChangedText, args: List<Any>): String =
    sentence(
        when (key) {
            WhatChangedText.NO_SPEND -> R.string.digest_no_spend
            WhatChangedText.SPENT -> R.string.digest_spent
            WhatChangedText.SPENT_SAME -> R.string.digest_spent_same
            WhatChangedText.SPENT_MORE -> R.string.digest_spent_more
            WhatChangedText.SPENT_LESS -> R.string.digest_spent_less
            WhatChangedText.CAPTURE_QUIET -> R.string.digest_capture_quiet
            WhatChangedText.CAP_OVER -> R.string.digest_cap_over
            WhatChangedText.CAP_AT -> R.string.digest_cap_at
            WhatChangedText.UNUSUAL -> R.string.digest_unusual
            WhatChangedText.DUE_CARD -> R.string.digest_due_card
            WhatChangedText.DUE_OTHER -> R.string.digest_due_other
            WhatChangedText.NEW_SUB -> R.string.digest_new_sub
            WhatChangedText.PRICE_UP -> R.string.digest_price_up
            WhatChangedText.PRICE_DOWN -> R.string.digest_price_down
            WhatChangedText.SWING_UP -> R.string.digest_swing_up
            WhatChangedText.SWING_NEW -> R.string.digest_swing_new
            WhatChangedText.COACH -> R.string.digest_coach
            WhatChangedText.DUE_AGO -> R.string.digest_due_ago
            WhatChangedText.DUE_YESTERDAY -> R.string.digest_due_yesterday
            WhatChangedText.DUE_TODAY -> R.string.digest_due_today
            WhatChangedText.DUE_TOMORROW -> R.string.digest_due_tomorrow
            WhatChangedText.DUE_IN -> R.string.digest_due_in
            WhatChangedText.TITLE -> R.string.digest_title
        },
        *key.worded(args, Say.of(this)).toTypedArray(),
    )
