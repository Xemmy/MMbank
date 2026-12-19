package com.xemmy.mmbank.domain.categorize

import com.xemmy.mmbank.domain.model.AssignmentSource
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.domain.paylater.PayLaterProviders
import java.math.BigDecimal

/**
 * "How well is sorting working": which step put each payment in its category, and which shops
 * nobody recognised. Pure.
 *
 * It reads real (not Demo) spending: debits that are not transfers, card payments or balance
 * corrections. Rows are counted by who decided their category, not by what the category is.
 */
object CategoryCoverage {

    /** The step that decided a payment's category, in the order the app tries them. */
    enum class Step(val label: String) {
        /** The user's own choice, or a rule learned from earlier choices. */
        YOUR_RULES("Your choices and rules"),

        /** The bundled shop list. */
        SHOP_LIST("Shop list"),

        /** The older keyword guess. */
        KEYWORD("Keyword guess"),

        /** An AI suggestion the user accepted. */
        AI("AI"),

        /** Copied from the purchase of a Pay Later split. */
        PAY_LATER("Pay Later purchase"),

        /** No category yet, or nothing decided it. */
        UNSORTED("Not sorted"),
    }

    /** A shop nothing recognised, with what it cost. */
    class Unrecognised(
        val merchant: String,
        val count: Int,
        /** Total per currency, so two currencies are never added together. */
        val totals: Map<String, BigDecimal>,
    )

    class Report(
        val total: Int,
        val counts: Map<Step, Int>,
        /** Shops that are still unsorted and that the shop list does not know, biggest first. */
        val unrecognised: List<Unrecognised>,
    ) {
        fun count(step: Step): Int = counts[step] ?: 0

        /** Whole percent of all payments decided by [step]; 0 when there are no payments. */
        fun percent(step: Step): Int = if (total == 0) 0 else Math.round(count(step) * 100.0 / total).toInt()

        /** Payments that have a category, whoever chose it. */
        val sorted: Int get() = total - count(Step.UNSORTED)

        /** Payments the app placed by itself (shop list, keyword guess), without being asked. */
        val automatic: Int get() = count(Step.SHOP_LIST) + count(Step.KEYWORD)
    }

    const val DEFAULT_TOP = 15

    /** Rows this report looks at. */
    fun isSpending(tx: Transaction): Boolean =
        !tx.isDemo &&
            tx.direction == TransactionDirection.DEBIT &&
            tx.kind != TransactionKind.TRANSFER &&
            tx.kind != TransactionKind.CARD_PAYMENT &&
            tx.kind != TransactionKind.ADJUSTMENT

    fun stepOf(tx: Transaction): Step = when {
        tx.categoryId == null -> Step.UNSORTED
        else -> when (tx.categorySource) {
            AssignmentSource.USER, AssignmentSource.LEARNED -> Step.YOUR_RULES
            AssignmentSource.DIRECTORY -> Step.SHOP_LIST
            AssignmentSource.KEYWORD -> Step.KEYWORD
            AssignmentSource.AI -> Step.AI
            AssignmentSource.PLAN -> Step.PAY_LATER
            AssignmentSource.DEFAULT -> Step.UNSORTED
        }
    }

    fun report(transactions: List<Transaction>, top: Int = DEFAULT_TOP): Report {
        val counts = LinkedHashMap<Step, Int>()
        val shops = LinkedHashMap<String, Shop>()
        var total = 0
        for (tx in transactions) {
            if (!isSpending(tx)) continue
            total++
            val step = stepOf(tx)
            counts.merge(step, 1, Int::plus)
            if (step != Step.UNSORTED) continue
            val merchant = tx.merchant?.trim().orEmpty()
            if (merchant.isEmpty() || isKnown(merchant, tx)) continue
            val shop = shops.getOrPut(merchant.lowercase()) { Shop(merchant) }
            shop.count++
            shop.totals.merge(tx.currencyCode, tx.amount.abs(), { a, b -> a.add(b) })
        }
        val list = shops.values
            .map { Unrecognised(it.merchant, it.count, it.totals.toMap()) }
            .sortedWith(
                compareByDescending<Unrecognised> { it.count }
                    .thenByDescending { u -> u.totals.values.fold(BigDecimal.ZERO, { a, b -> a.add(b) }) }
                    .thenBy { it.merchant.lowercase() },
            )
            .take(top)
        return Report(total, counts, list)
    }

    /** True when the shop list would place the payment, or the name is a Pay Later collector. */
    private fun isKnown(merchant: String, tx: Transaction): Boolean {
        if (PayLaterProviders.providerOf(merchant, null, null) != null) return true
        val hit = MerchantDirectoryMatcher.match(merchant, tx.rawMessage) ?: return false
        return hit.confidence != DirectoryConfidence.LOW && hit.category != null
    }

    private class Shop(val merchant: String) {
        var count = 0
        val totals = LinkedHashMap<String, BigDecimal>()
    }

    /** "142 of 200 payments (71%) have a category." */
    fun summaryLine(report: Report): String = when {
        report.total == 0 -> "No spending to look at yet."
        else -> {
            val pct = Math.round(report.sorted * 100.0 / report.total).toInt()
            "${report.sorted} of ${report.total} payments ($pct%) have a category."
        }
    }

    /** "Shop list: 40 (20%)", one line per step. */
    fun stepLine(report: Report, step: Step): String =
        "${step.label}: ${report.count(step)} (${report.percent(step)}%)"

    /** "Carrefour Hypermarket ×4" or the bare name for one payment. */
    fun shopTitle(u: Unrecognised): String = if (u.count == 1) u.merchant else "${u.merchant} \u00D7${u.count}"
}
