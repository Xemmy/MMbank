package com.xemmy.mmbank.util

import android.content.Context
import android.content.res.Resources
import com.xemmy.mmbank.domain.advice.AdviceWording
import java.util.Locale

/**
 * The Money coach's sentences in the app language: each `advice_<key>` string resource replaces the
 * English text kept in [AdviceWording] (which stays the tested reference).
 */
fun Resources.adviceWording(money: (Double) -> String): AdviceWording {
    val res = this
    val pkg = res.getResourcePackageName(com.xemmy.mmbank.R.string.app_name)
    return AdviceWording(
        locale = res.configuration.locales.get(0) ?: Locale.getDefault(),
        lookup = { key ->
            val id = res.getIdentifier("advice_$key", "string", pkg)
            if (id == 0) null else res.getString(id)
        },
        money = money,
    )
}

fun Context.adviceWording(money: (Double) -> String): AdviceWording = resources.adviceWording(money)
