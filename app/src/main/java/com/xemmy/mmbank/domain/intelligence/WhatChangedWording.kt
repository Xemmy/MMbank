package com.xemmy.mmbank.domain.intelligence

import java.math.BigDecimal
import java.util.Locale

/**
 * Sentences for [WhatChangedDigest], shared by Home's weekly card and the
 * weekly notification. Money formatting is injected (base-currency doubles,
 * and amounts in their own currency), so the wording is tested here rather
 * than living in a composable -- the same split as
 * [com.xemmy.mmbank.domain.ledger.IntegrityWording].
 */
class WhatChangedWording(
    private val money: (Double) -> String,
    private val moneyIn: (BigDecimal, String) -> String,
    /** Turns a sentence and its values into text; the app passes its (localised) string resources. */
    private val text: (WhatChangedText, List<Any>) -> String = WhatChangedText::english,
) {
    private fun t(key: WhatChangedText, vararg args: Any): String = text(key, args.toList())


    fun headline(d: WhatChangedDigest.Digest): String = when {
        d.thisWeekSpend <= 0.0 && d.lastWeekSpend <= 0.0 -> t(WhatChangedText.NO_SPEND)
        d.percentChange == null -> t(WhatChangedText.SPENT, money(d.thisWeekSpend))
        kotlin.math.abs(d.percentChange) < 1.0 ->
            t(WhatChangedText.SPENT_SAME, money(d.thisWeekSpend))
        else -> {
            val key = if (d.percentChange > 0) WhatChangedText.SPENT_MORE else WhatChangedText.SPENT_LESS
            t(key, money(d.thisWeekSpend), pct(d.percentChange), money(d.lastWeekSpend))
        }
    }

    fun item(item: WhatChangedDigest.Item): String = when (item) {
        is WhatChangedDigest.CaptureQuiet ->
            t(WhatChangedText.CAPTURE_QUIET, item.days)
        is WhatChangedDigest.CategoryCap -> if (item.over) {
            t(WhatChangedText.CAP_OVER, item.category, moneyIn(item.spent, item.currencyCode), moneyIn(item.cap, item.currencyCode))
        } else {
            val share = item.spent.toDouble() / item.cap.toDouble() * 100
            t(WhatChangedText.CAP_AT, item.category, pct(share), moneyIn(item.cap, item.currencyCode))
        }
        is WhatChangedDigest.UnusualCharge ->
            t(
                WhatChangedText.UNUSUAL, moneyIn(item.amount, item.currencyCode), item.merchant,
                String.format(Locale.US, "%.1f×", item.ratio),
            )
        is WhatChangedDigest.PaymentDue -> {
            val key = if (item.isCard) WhatChangedText.DUE_CARD else WhatChangedText.DUE_OTHER
            t(key, item.name, moneyIn(item.amount, item.currencyCode), dueText(item.daysUntil))
        }
        is WhatChangedDigest.NewSubscription ->
            t(WhatChangedText.NEW_SUB, item.merchant, moneyIn(item.amount, item.currencyCode))
        is WhatChangedDigest.PriceChange -> {
            val key = if (item.to > item.from) WhatChangedText.PRICE_UP else WhatChangedText.PRICE_DOWN
            t(key, item.merchant, moneyIn(item.from, item.currencyCode), moneyIn(item.to, item.currencyCode))
        }
        is WhatChangedDigest.CategorySwing ->
            if (item.lastWeek > 0.0) {
                t(WhatChangedText.SWING_UP, item.category, money(item.thisWeek), money(item.lastWeek))
            } else {
                t(WhatChangedText.SWING_NEW, item.category, money(item.thisWeek))
            }
        is WhatChangedDigest.TopAdvice -> {
            val title = item.title.trim()
            t(WhatChangedText.COACH, title + if (title.lastOrNull() in SENTENCE_ENDS) "" else ".")
        }
    }

    private companion object {
        val SENTENCE_ENDS = setOf('.', '!', '?')
    }

    private fun dueText(days: Long): String = when {
        days < -1L -> t(WhatChangedText.DUE_AGO, -days)
        days == -1L -> t(WhatChangedText.DUE_YESTERDAY)
        days == 0L -> t(WhatChangedText.DUE_TODAY)
        days == 1L -> t(WhatChangedText.DUE_TOMORROW)
        else -> t(WhatChangedText.DUE_IN, days)
    }

    private fun pct(value: Double): String = "${kotlin.math.abs(value).let { Math.round(it) }}%"
}
