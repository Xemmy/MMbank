package com.xemmy.mmbank.util

import android.content.Context
import com.xemmy.mmbank.domain.advice.AdviceWording
import com.xemmy.mmbank.ui.util.Say
import java.util.Locale

/**
 * The Money coach's sentences in the app language: each `advice_<key>` string resource replaces the
 * English text kept in [AdviceWording] (which stays the tested reference).
 */
fun Context.adviceWording(money: (Double) -> String): AdviceWording {
    val res = resources
    val pkg = res.getResourcePackageName(com.xemmy.mmbank.R.string.app_name)
    return AdviceWording(
        locale = res.configuration.locales.get(0) ?: Locale.getDefault(),
        lookup = { key ->
            val id = res.getIdentifier("advice_$key", "string", pkg)
            if (id == 0) null else res.getString(id)
        },
        say = Say.of(this),
        money = money,
    )
}
