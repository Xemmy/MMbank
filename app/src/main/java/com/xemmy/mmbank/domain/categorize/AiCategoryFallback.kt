package com.xemmy.mmbank.domain.categorize

import com.xemmy.mmbank.domain.advice.MonthlyClose
import com.xemmy.mmbank.domain.model.Category
import com.xemmy.mmbank.domain.model.CategoryMigrationMapping
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.paylater.PayLaterProviders
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

/**
 * The AI step for categories, used only when the offline shop list could not place a payment.
 * Pure: choosing who to ask about, the prompt, reading the answer and the "already asked" memory.
 *
 * The AI sees only the cleaned shop name (letters, no digits, no amounts, no SMS text, no card
 * digits) and picks one [MerchantType] from the fixed list or says it does not know. Its answer
 * is a suggestion the user accepts in Review; it never fills a row by itself.
 */
object AiCategoryFallback {

    /** One call covers up to this many shops, so a bulk import cannot burn the daily budget. */
    const val BATCH_SIZE = 20

    /** A shop the AI was asked about (answered or "unknown") is not asked again for this long. */
    const val ASK_AGAIN_AFTER_MILLIS = 30L * 24 * 60 * 60 * 1000

    /** The asked-list never grows past this many shops (oldest dropped first). */
    const val MAX_REMEMBERED = 400

    /** Types that are not a purchase, so the AI is never allowed to file a shop under them. */
    private val NOT_FOR_AI = setOf(MerchantType.ATM, MerchantType.MONEY_TRANSFER)

    /** The types the AI may choose from, in prompt order. */
    val allowedTypes: List<MerchantType> =
        MerchantType.values().filter { it.guessedCategory != null && it !in NOT_FOR_AI }

    class Ask(
        /** Cleaned name: the text sent to the AI and the key the answer is remembered by. */
        val key: String,
        val merchants: List<String>,
        val rows: Int,
    )

    /** What the AI said about one shop, ready to be shown as a suggestion. */
    class Suggestion(
        val key: String,
        val merchants: List<String>,
        val type: MerchantType,
        val category: Category,
    )

    /**
     * The shops to ask about, most payments first, at most [limit]. A shop is asked about only
     * when the offline step failed for it (no hit, a weak hit, no matching category), it is a
     * plain waiting row (see [BacklogSorter.isWaiting]: so no rule, no suggestion waiting, no
     * transfer, not Demo), not part of a Pay Later split or a closed month, not a Pay Later
     * provider's own name, and not asked about in the last 30 days.
     */
    fun pickAsks(
        transactions: List<Transaction>,
        categories: List<Category>,
        splitIds: Set<Long>,
        closedMonths: Set<String>,
        zone: ZoneId,
        asked: Map<String, Long>,
        now: Long,
        limit: Int = BATCH_SIZE,
    ): List<Ask> {
        val byName = categories.associateBy { it.name.trim().lowercase() }
        val order = LinkedHashMap<String, Pair<MutableSet<String>, IntArray>>()
        for (tx in transactions) {
            if (tx.isDemo || !BacklogSorter.isWaiting(tx)) continue
            val month = YearMonth.from(Instant.ofEpochMilli(tx.timestampMillis).atZone(zone))
            if (tx.id in splitIds || MonthlyClose.key(month) in closedMonths) continue
            val merchant = tx.merchant!!.trim()
            if (PayLaterProviders.providerOf(merchant, null, null) != null) continue
            if (BacklogSorter.placement(merchant, tx.rawMessage, byName) != null) continue
            val key = askKey(merchant) ?: continue
            if (recentlyAsked(asked, key, now)) continue
            val entry = order.getOrPut(key) { LinkedHashSet<String>() to IntArray(1) }
            entry.first += merchant
            entry.second[0]++
        }
        return order.entries
            .map { (key, v) -> Ask(key, v.first.toList(), v.second[0]) }
            .sortedWith(compareByDescending<Ask> { it.rows }.thenBy { it.key })
            .take(limit)
    }

    /** The cleaned name; null when nothing readable is left (a name of digits only, say). */
    fun askKey(merchant: String): String? =
        MerchantCleaner.clean(merchant).text.takeIf { it.length >= 2 }

    /** The prompt: one numbered cleaned name per line, the fixed type list, nothing else. */
    fun buildPrompt(asks: List<Ask>): String = buildString {
        appendLine("You classify shop names from a bank statement by the kind of place they are.")
        appendLine("Allowed types: ${allowedTypes.joinToString(", ") { it.name }}")
        appendLine(
            "For each numbered shop pick exactly one allowed type, or \"unknown\" if you are not sure. " +
                "Never guess from a generic word alone.",
        )
        appendLine(
            "Respond with ONLY a single JSON object mapping the number to the type, " +
                "for example {\"1\": \"CAFE\", \"2\": \"unknown\"}.",
        )
        appendLine()
        appendLine("Shops:")
        asks.forEachIndexed { i, ask -> appendLine("${i + 1}. ${ask.key}") }
    }.trimEnd()

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val bareJsonObject = Regex("\\{[\\s\\S]*\\}")

    /**
     * Index (0-based, into the asked list) -> type, only for answers that name an allowed type.
     * Anything else ("unknown", an invented type, a bad number, broken JSON) is simply missing.
     */
    fun parseAnswer(raw: String, asked: Int): Map<Int, MerchantType> {
        val candidate = bareJsonObject.find(raw)?.value ?: return emptyMap()
        val obj: JsonObject = runCatching { json.parseToJsonElement(candidate).jsonObject }.getOrNull()
            ?: return emptyMap()
        val out = LinkedHashMap<Int, MerchantType>()
        for ((k, v) in obj) {
            val n = k.trim().trimEnd('.').toIntOrNull() ?: continue
            if (n !in 1..asked || v is JsonNull || v !is JsonPrimitive) continue
            val type = typeNamed(v.content) ?: continue
            out[n - 1] = type
        }
        return out
    }

    private fun typeNamed(text: String): MerchantType? {
        val norm = text.trim().uppercase().replace(' ', '_').replace('-', '_')
        return allowedTypes.firstOrNull { it.name == norm }
    }

    /**
     * Turns the answers into suggestions on the user's own categories. An answer whose category
     * the user does not have is dropped (the AI never creates categories here).
     */
    fun suggestions(asks: List<Ask>, answer: Map<Int, MerchantType>, categories: List<Category>): List<Suggestion> {
        val byName = categories.associateBy { it.name.trim().lowercase() }
        return answer.mapNotNull { (index, type) ->
            val ask = asks.getOrNull(index) ?: return@mapNotNull null
            val name = type.guessedCategory?.let { CategoryMigrationMapping.ENUM_TO_CATEGORY_NAME[it] } ?: return@mapNotNull null
            val category = byName[name.trim().lowercase()] ?: return@mapNotNull null
            Suggestion(ask.key, ask.merchants, type, category)
        }
    }

    // ---- the "already asked" memory: key -> millis, stored as text ("key<TAB>millis" lines) ----

    fun recentlyAsked(asked: Map<String, Long>, key: String, now: Long): Boolean {
        val at = asked[key] ?: return false
        return now - at < ASK_AGAIN_AFTER_MILLIS
    }

    /** Adds [keys] as asked at [now], drops expired entries, keeps the newest [MAX_REMEMBERED]. */
    fun remember(asked: Map<String, Long>, keys: Collection<String>, now: Long): Map<String, Long> {
        val merged = LinkedHashMap<String, Long>()
        for ((k, at) in asked) if (now - at < ASK_AGAIN_AFTER_MILLIS) merged[k] = at
        for (k in keys) merged[k] = now
        return merged.entries.sortedByDescending { it.value }.take(MAX_REMEMBERED).associate { it.key to it.value }
    }

    fun encode(asked: Map<String, Long>): String =
        asked.entries.joinToString("\n") { (k, at) -> "${k.replace('\t', ' ').replace('\n', ' ')}\t$at" }

    fun decode(stored: String): Map<String, Long> {
        val out = LinkedHashMap<String, Long>()
        for (line in stored.lineSequence()) {
            val i = line.lastIndexOf('\t')
            if (i <= 0) continue
            val at = line.substring(i + 1).trim().toLongOrNull() ?: continue
            out[line.substring(0, i)] = at
        }
        return out
    }
}
