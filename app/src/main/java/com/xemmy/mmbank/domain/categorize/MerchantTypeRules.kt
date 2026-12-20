package com.xemmy.mmbank.domain.categorize

/**
 * "Always file this kind of shop under this category", plus the counting that offers one.
 *
 * Two small strings live in preferences (not in backups, like the other local-only learning):
 *  - rules: `CAFE=12;GYM=7` (shop type -> the user's category id);
 *  - corrections: `CAFE:12=2;CAFE:15=1` (how often the user moved a guessed shop of that type to
 *    that category).
 *
 * A rule is offered after [SUGGEST_AFTER] corrections of one type to the same category. It is
 * only ever added by the user's tap; nothing here files a payment. Pure.
 */
object MerchantTypeRules {

    const val SUGGEST_AFTER = 3
    private const val MAX_CORRECTION_ENTRIES = 60

    class Suggestion(val type: MerchantType, val categoryId: Long, val count: Int)

    /** The button on a payment's detail sheet: [label] on a shop of [type] filed under [categoryId]. */
    class DetailOffer(val type: MerchantType, val categoryId: Long, val label: String)

    /**
     * "Always file cafe shops under Coffee", offered on a payment whose shop the shop list knows
     * ([type]) and that sits in a real category. Null when the shop's type is unknown, the row has
     * no usable category, or [rulesStored] already files that type there.
     */
    fun detailOffer(type: MerchantType?, categoryId: Long?, categoryName: String?, rulesStored: String): DetailOffer? {
        if (type == null || categoryId == null || categoryName.isNullOrBlank()) return null
        if (parseRules(rulesStored)[type] == categoryId) return null
        return DetailOffer(type, categoryId, "Always file ${typeLabel(type).lowercase()} shops under $categoryName")
    }

    /** "Fast food", "Taxi ride": the type's name as a phrase. */
    fun typeLabel(type: MerchantType): String =
        type.name.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }

    fun offerLine(type: MerchantType, categoryName: String, count: Int): String =
        "You moved ${typeLabel(type).lowercase()} shops to $categoryName $count times. Always file them there?"

    fun ruleLine(type: MerchantType, categoryName: String): String = "${typeLabel(type)} shops → $categoryName"

    fun parseRules(stored: String): Map<MerchantType, Long> {
        val out = LinkedHashMap<MerchantType, Long>()
        stored.split(';').forEach { part ->
            val (name, id) = part.split('=', limit = 2).takeIf { it.size == 2 } ?: return@forEach
            val type = typeOrNull(name) ?: return@forEach
            val categoryId = id.trim().toLongOrNull() ?: return@forEach
            out[type] = categoryId
        }
        return out
    }

    fun serializeRules(rules: Map<MerchantType, Long>): String =
        rules.entries.joinToString(";") { "${it.key.name}=${it.value}" }

    fun withRule(stored: String, type: MerchantType, categoryId: Long): String =
        serializeRules(parseRules(stored) + (type to categoryId))

    fun withoutRule(stored: String, type: MerchantType): String =
        serializeRules(parseRules(stored) - type)

    private fun parseCorrections(stored: String): Map<Pair<MerchantType, Long>, Int> {
        val out = LinkedHashMap<Pair<MerchantType, Long>, Int>()
        stored.split(';').forEach { part ->
            val (key, n) = part.split('=', limit = 2).takeIf { it.size == 2 } ?: return@forEach
            val (name, id) = key.split(':', limit = 2).takeIf { it.size == 2 } ?: return@forEach
            val type = typeOrNull(name) ?: return@forEach
            val categoryId = id.trim().toLongOrNull() ?: return@forEach
            val count = n.trim().toIntOrNull()?.takeIf { it > 0 } ?: return@forEach
            out[type to categoryId] = count
        }
        return out
    }

    private fun serializeCorrections(map: Map<Pair<MerchantType, Long>, Int>): String =
        map.entries.joinToString(";") { "${it.key.first.name}:${it.key.second}=${it.value}" }

    /** The user moved a guessed shop of [type] to [categoryId]. Keeps the biggest counts if it grows. */
    fun recordCorrection(stored: String, type: MerchantType, categoryId: Long): String {
        val map = LinkedHashMap(parseCorrections(stored))
        val key = type to categoryId
        map[key] = (map[key] ?: 0) + 1
        val kept = if (map.size > MAX_CORRECTION_ENTRIES) {
            map.entries.sortedByDescending { it.value }.take(MAX_CORRECTION_ENTRIES).associate { it.key to it.value }
        } else map
        return serializeCorrections(kept)
    }

    /** Forget the counts for [type], after the user took or declined the offer. */
    fun clearCorrections(stored: String, type: MerchantType): String =
        serializeCorrections(parseCorrections(stored).filterKeys { it.first != type })

    /**
     * Rules worth offering: a type moved to one category [SUGGEST_AFTER] times or more, with no
     * rule yet, into a category that still exists. Most-corrected first.
     */
    fun suggestions(
        correctionsStored: String,
        rulesStored: String,
        categoryExists: (Long) -> Boolean,
    ): List<Suggestion> {
        val rules = parseRules(rulesStored)
        return parseCorrections(correctionsStored).entries
            .filter { (key, count) -> count >= SUGGEST_AFTER && key.first !in rules && categoryExists(key.second) }
            .groupBy { it.key.first }
            .mapNotNull { (type, entries) ->
                val best = entries.maxByOrNull { it.value } ?: return@mapNotNull null
                Suggestion(type, best.key.second, best.value)
            }
            .sortedWith(compareByDescending<Suggestion> { it.count }.thenBy { it.type.name })
    }

    private fun typeOrNull(name: String): MerchantType? =
        runCatching { MerchantType.valueOf(name.trim()) }.getOrNull()
}
