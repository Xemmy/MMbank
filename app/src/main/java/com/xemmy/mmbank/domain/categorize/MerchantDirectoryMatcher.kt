package com.xemmy.mmbank.domain.categorize

import com.xemmy.mmbank.domain.model.SpendingCategory

/** What the shop list says about a merchant. */
class DirectoryHit(
    val type: MerchantType,
    val brand: String,
    val confidence: DirectoryConfidence,
) {
    /** The category to guess, or null when the type has no category of its own yet. */
    val category: SpendingCategory? get() = type.guessedCategory

    /** One line for the editor: "From the shop list: Supermarket". */
    val explanation: String get() = "From the shop list: ${type.label}"
}

/** A short readable name for a type, for the editor's explanation line. */
val MerchantType.label: String
    get() = name.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }

/**
 * Looks a merchant up in [MerchantDirectory]. Pure.
 *
 * A brand's alias must appear as whole words, in order, inside the cleaned merchant name; the
 * longest alias wins, so "noon food" beats "noon" and "careem food" beats "careem". An alias
 * marked exact (`=du`) only counts when it is the whole name. Letters in a non-exact alias must
 * total at least [MIN_ALIAS_LETTERS], the same safety rule as `MerchantCategorizer.MIN_BRAND_LENGTH`.
 *
 * Only the merchant name is searched for brands, never the SMS text: the text also names the bank
 * and the card. The text is used only to tell apart what a multi-purpose brand sold.
 */
object MerchantDirectoryMatcher {

    const val MIN_ALIAS_LETTERS = 4

    private class Entry(val brand: DirectoryBrand, val tokens: List<String>, val exact: Boolean)

    private val entries: List<Entry> by lazy {
        val out = ArrayList<Entry>()
        for (brand in MerchantDirectory.brands) {
            // The display name counts as an alias only when it is long enough to stand alone.
            val nameAlias = brand.name.takeIf { MerchantCleaner.tokenize(it).sumOf { t -> t.length } >= MIN_ALIAS_LETTERS }
            for (alias in brand.aliases + listOfNotNull(nameAlias)) {
                val exact = alias.startsWith("=")
                val tokens = MerchantCleaner.tokenize(alias.removePrefix("="))
                if (tokens.isEmpty()) continue
                out += Entry(brand, tokens, exact)
            }
        }
        // Longest (most tokens, then most letters) first: the first hit is the best one.
        out.sortedWith(
            compareByDescending<Entry> { it.tokens.size }.thenByDescending { e -> e.tokens.sumOf { it.length } },
        )
    }

    /** Alias strings that break the rules, for the guard test. Empty when the list is clean. */
    internal fun shortAliases(): List<String> = entries
        .filter { !it.exact && it.tokens.sumOf { t -> t.length } < MIN_ALIAS_LETTERS }
        .map { it.tokens.joinToString(" ") }

    internal fun allAliasKeys(): List<Pair<String, DirectoryBrand>> =
        entries.map { (if (it.exact) "=" else "") + it.tokens.joinToString(" ") to it.brand }

    fun match(merchant: String?, rawText: String? = null): DirectoryHit? {
        val tokens = MerchantCleaner.clean(merchant).tokens
        if (tokens.isEmpty()) return null
        for (e in entries) {
            val letters = e.tokens.sumOf { it.length }
            if (e.exact) {
                if (tokens != e.tokens) continue
            } else {
                if (letters < MIN_ALIAS_LETTERS || !containsPhrase(tokens, e.tokens)) continue
            }
            return hitFor(e.brand, rawText)
        }
        return null
    }

    private fun hitFor(brand: DirectoryBrand, rawText: String?): DirectoryHit {
        val text = rawText?.let { MerchantCleaner.tokenize(it) }.orEmpty()
        val variant = brand.variants.firstOrNull { v -> v.words.any { w -> text.any { it.startsWith(w) } } }
        return if (variant != null) {
            DirectoryHit(variant.type, brand.name, DirectoryConfidence.HIGH)
        } else {
            DirectoryHit(brand.type, brand.name, brand.confidence)
        }
    }

    private fun containsPhrase(tokens: List<String>, phrase: List<String>): Boolean {
        if (phrase.size > tokens.size) return false
        for (i in 0..tokens.size - phrase.size) {
            if (phrase.indices.all { tokens[i + it] == phrase[it] }) return true
        }
        return false
    }
}
