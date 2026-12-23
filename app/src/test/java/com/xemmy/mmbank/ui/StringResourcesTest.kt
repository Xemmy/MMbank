package com.xemmy.mmbank.ui

import com.xemmy.mmbank.util.BidiText
import com.xemmy.mmbank.util.drawnOrder
import com.xemmy.mmbank.util.highestLevel
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Keeps the Arabic strings in step with the English ones: every key exists in both, with the same
 * format placeholders, so a missing or mangled translation fails CI instead of a screen.
 */
class StringResourcesTest {
    private fun load(dir: String): Map<String, String> {
        val file = listOf("src/main/res/$dir/strings.xml", "app/src/main/res/$dir/strings.xml")
            .map(::File).first { it.exists() }
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val nodes = doc.getElementsByTagName("string")
        return (0 until nodes.length).associate {
            val n = nodes.item(it)
            n.attributes.getNamedItem("name").nodeValue to n.textContent
        }
    }

    /** Which arguments a text prints; `%d` and `%s` count as the same. */
    private fun placeholders(text: String): List<Int> =
        PLACEHOLDER.findAll(text).mapIndexed { i, m -> m.groupValues[1].toIntOrNull() ?: (i + 1) }.sorted().toList()

    /** Every text of `values-ar`, plural forms included, as it is written in the file. */
    private fun arabicTexts(): List<Pair<String, String>> {
        val file = listOf("src/main/res/values-ar/strings.xml", "app/src/main/res/values-ar/strings.xml")
            .map(::File).first { it.exists() }
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val items = doc.getElementsByTagName("item")
        return load("values-ar").toList() + (0 until items.length).map {
            val n = items.item(it)
            val name = n.parentNode.attributes.getNamedItem("name").nodeValue
            "$name/${n.attributes.getNamedItem("quantity").nodeValue}" to n.textContent
        }
    }

    @Test fun everyEnglishStringHasAnArabicOne() {
        val missing = load("values").keys - load("values-ar").keys
        assertTrue("Missing Arabic strings: $missing", missing.isEmpty())
    }

    @Test fun noArabicStringIsOrphaned() {
        val extra = load("values-ar").keys - load("values").keys
        assertTrue("Arabic strings without an English original: $extra", extra.isEmpty())
    }

    @Test fun placeholdersMatch() {
        val en = load("values")
        val ar = load("values-ar")
        for ((key, text) in en) {
            assertEquals("Placeholders differ for $key", placeholders(text), placeholders(ar.getValue(key)))
        }
    }

    /** Amounts and shop names keep their own order in every Arabic sentence, however it is worded. */
    @Test fun everyArabicSentenceKeepsItsValuesInOrder() {
        val worded = arabicTexts().map { (key, text) -> key to text.replace("\\'", "'").replace("\\\"", "\"").replace("\\n", " ") }
            .filter { (_, text) -> PLACEHOLDER.containsMatchIn(text) }
        assertTrue("Arabic sentences with values not found", worded.size > 300)
        val amount = "−340.00 AED"
        val broken = worded.filter { (_, text) ->
            val percents = Regex("""%(\d+)\$[ds]%%""").findAll(text).map { it.groupValues[1].toInt() }.toList()
            val line = BidiText.sentence(text, Array(9) { if (it + 1 in percents) "12" else amount }, screenRightToLeft = true)
            val rightToLeft = BidiText.readsRightToLeft(text) ?: true
            val drawn = drawnOrder(line, rightToLeft)
            drawn.split("12%").size - 1 != percents.size ||
                drawn.split(amount).size - 1 != placeholders(text).size - percents.size ||
                highestLevel(line, rightToLeft) > 2
        }
        assertTrue("Values change order in: ${broken.map { it.first }}", broken.isEmpty())
    }

    /** The marks that keep a value in order are added by BidiText, once the value is known. */
    @Test fun noStringCarriesInvisibleMarks() {
        val marked = (load("values").toList() + arabicTexts()).filter { (_, text) ->
            Regex("""[\u200E\u200F\u2066-\u2069]|\\u(?:200[EeFf]|206[6-9])""").containsMatchIn(text)
        }
        assertTrue("Take the invisible marks out of: ${marked.map { it.first }}", marked.isEmpty())
    }

    /**
     * Values go into a sentence through the app's own `stringResource`, `Context.sentence` or `say`,
     * never Android's or Compose's: those scramble an English shop or an amount in an Arabic sentence.
     */
    @Test fun everyScreenPutsValuesIntoSentencesSafely() {
        val root = listOf("src/main/java/com/xemmy/mmbank", "app/src/main/java/com/xemmy/mmbank").map(::File).first { it.isDirectory }
        val unsafe = root.walkTopDown().filter { it.extension == "kt" && it.name !in setOf("StringResources.kt", "Sentences.kt") }.filter { f ->
            val src = f.readText()
            Regex("""androidx\.compose\.ui\.res\.(?:stringResource|pluralStringResource)""").containsMatchIn(src) ||
                "getQuantityString(" in src || formatsWithGetString(src)
        }.map { it.name }.toList()
        assertTrue("Use the app's stringResource / sentence in: $unsafe", unsafe.isEmpty())
    }

    /** Whether some `getString(R.string.…, value)` puts a value into a string resource. */
    private fun formatsWithGetString(src: String): Boolean = Regex("""getString\((?=\s*(?:id\b|R\.string|if))""").findAll(src).any { call ->
        var depth = 1
        var i = call.range.last + 1
        while (i < src.length && depth > 0) {
            when (src[i]) {
                '(' -> depth++
                ')' -> depth--
                ',' -> if (depth == 1 && src.substring(i + 1).trimStart().firstOrNull() != ')') return@any true
            }
            i++
        }
        false
    }

    @Test fun aValueInGetStringIsSeen() {
        assertTrue(formatsWithGetString("context.getString(R.string.x, name)"))
        assertTrue(formatsWithGetString("res.getString(if (a(b, c)) R.string.x else R.string.y, name)"))
        assertTrue(!formatsWithGetString("getString(R.string.x)"))
        assertTrue(!formatsWithGetString("getString(\n if (a(b, c)) R.string.x else R.string.y,\n)"))
        assertTrue(!formatsWithGetString("prefs.getString(KEY_NAME, null)"))
    }

    @Test fun noStringIsBlank() {
        (load("values") + load("values-ar")).forEach { (k, v) -> assertTrue("$k is blank", v.isNotBlank()) }
    }

    private fun pluralNames(dir: String): Set<String> {
        val file = listOf("src/main/res/$dir/strings.xml", "app/src/main/res/$dir/strings.xml")
            .map(::File).first { it.exists() }
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val nodes = doc.getElementsByTagName("plurals")
        return (0 until nodes.length).map { nodes.item(it).attributes.getNamedItem("name").nodeValue }.toSet()
    }

    @Test fun pluralsExistInBothLanguages() {
        val en = pluralNames("values")
        assertTrue("No plurals found", en.isNotEmpty())
        assertEquals(en, pluralNames("values-ar"))
    }

    @Test fun everyTabHasATranslatedName() {
        val activity = listOf(
            "src/main/java/com/xemmy/mmbank/ui/MainActivity.kt",
            "app/src/main/java/com/xemmy/mmbank/ui/MainActivity.kt",
        ).map(::File).first { it.exists() }.readText()
        val en = load("values")
        val ar = load("values-ar")
        com.xemmy.mmbank.ui.navigation.AppTab.values().forEach { tab ->
            val key = "tab_" + tab.name.lowercase()
            assertTrue("$key missing in English", key in en)
            assertTrue("$key missing in Arabic", key in ar)
            assertEquals("English $key drifted from AppTab.label", tab.label, en[key])
            assertTrue("MainActivity doesn't map ${tab.name} to $key", "AppTab.${tab.name} -> R.string.$key" in activity)
        }
    }

    @Test fun everyKindAndSourceHasATranslatedName() {
        val mapping = listOf(
            "src/main/java/com/xemmy/mmbank/ui/util/EnumText.kt",
            "app/src/main/java/com/xemmy/mmbank/ui/util/EnumText.kt",
        ).map(::File).first { it.exists() }.readText()
        val en = load("values")
        val ar = load("values-ar")
        com.xemmy.mmbank.domain.model.TransactionKind.values().forEach { kind ->
            val key = "kind_" + kind.name.lowercase()
            assertTrue("$key missing in English", key in en)
            assertTrue("$key missing in Arabic", key in ar)
            assertEquals("English $key drifted from TransactionKind.label", kind.label, en[key])
            assertTrue("EnumText doesn't map ${kind.name} to $key", "TransactionKind.${kind.name} -> R.string.$key" in mapping)
        }
        com.xemmy.mmbank.domain.model.TransactionSource.values().forEach { source ->
            val key = "source_" + source.name.lowercase()
            assertTrue("$key missing in English", key in en)
            assertTrue("$key missing in Arabic", key in ar)
            assertTrue("EnumText doesn't map ${source.name} to $key", "TransactionSource.${source.name} -> R.string.$key" in mapping)
        }
    }

    @Test fun everyAdviceSentenceHasAStringResource() {
        val src = listOf(
            "src/main/java/com/xemmy/mmbank/domain/advice/AdviceWording.kt",
            "app/src/main/java/com/xemmy/mmbank/domain/advice/AdviceWording.kt",
        ).map(::File).first { it.exists() }.readText()
        val keys = Regex("""\bt\("([a-z0-9_]+)",""").findAll(src).map { "advice_" + it.groupValues[1] }.toSet()
        assertTrue("Advice wording keys not found in the source", keys.size > 50)
        val en = load("values").keys
        val ar = load("values-ar").keys
        assertTrue("Missing English advice strings: ${keys - en}", en.containsAll(keys))
        assertTrue("Missing Arabic advice strings: ${keys - ar}", ar.containsAll(keys))
    }

    @Test fun everyPlanStatusSentenceHasAStringResource() {
        val src = listOf(
            "src/main/java/com/xemmy/mmbank/ui/screens/plan/PlanStatus.kt",
            "app/src/main/java/com/xemmy/mmbank/ui/screens/plan/PlanStatus.kt",
        ).map(::File).first { it.exists() }.readText()
        val keys = Regex("""say\(\s*"([a-z0-9_]+)",""").findAll(src).map { "plan_status_" + it.groupValues[1] }.toSet()
        assertTrue("Plan status keys not found in the source", keys.size >= 15)
        assertTrue("Missing English plan status strings: ${keys - load("values").keys}", load("values").keys.containsAll(keys))
        assertTrue("Missing Arabic plan status strings: ${keys - load("values-ar").keys}", load("values-ar").keys.containsAll(keys))
    }

    @Test fun everyViewModelStatusSentenceHasAStringResource() {
        val files = listOf(
            "ui/screens/settings/SettingsViewModel.kt",
            "ui/screens/settings/ImportMessagesViewModel.kt",
            "ui/screens/transactions/TransactionsViewModel.kt",
            "ui/screens/labels/LabelsViewModel.kt",
            "ui/screens/accounts/AccountsViewModel.kt",
            "ui/screens/dashboard/DashboardViewModel.kt",
            "ui/screens/bills/BillsScreen.kt",
            "ui/screens/goals/GoalsScreen.kt",
            "ui/screens/subscriptions/SubscriptionActions.kt",
        )
        val keys = files.flatMap { f ->
            val src = listOf(
                "src/main/java/com/xemmy/mmbank/$f",
                "app/src/main/java/com/xemmy/mmbank/$f",
            ).map(::File).first { it.exists() }.readText()
            Regex("""container\.say\(\s*"([a-z0-9_]+)",""").findAll(src).map { it.groupValues[1] }.toList()
        }.toSet()
        assertTrue("Status keys not found in the source", keys.size > 50)
        assertTrue("Missing English status strings: ${keys - load("values").keys}", load("values").keys.containsAll(keys))
        assertTrue("Missing Arabic status strings: ${keys - load("values-ar").keys}", load("values-ar").keys.containsAll(keys))
    }

    private fun screenSources(): List<File> {
        val root = listOf("src/main/java/com/xemmy/mmbank/ui/screens", "app/src/main/java/com/xemmy/mmbank/ui/screens")
            .map(::File).first { it.isDirectory }
        return root.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
    }

    /** The whole app: text is also worded in `domain/` (advice, account history, Copilot) and `di/`. */
    private fun mainSources(): List<File> = listOf("src/main/java/com/xemmy/mmbank", "app/src/main/java/com/xemmy/mmbank")
        .map(::File).first { it.isDirectory }.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()

    /** `say("key", "English", …)` from ui/util/Say.kt: the key must exist in both languages. */
    @Test fun everyScreenSaySentenceHasAStringResource() {
        val keys = mainSources()
            .filterNot { it.path.replace('\\', '/').endsWith("plan/PlanStatus.kt") } // its keys carry a plan_status_ prefix, checked above
            .filterNot { it.name == "Say.kt" } // its own documentation
            .flatMap { f -> Regex("""(?<![.\w])say\(\s*"([a-z0-9_]+)",""").findAll(f.readText()).map { it.groupValues[1] }.toList() }
            .toSet()
        assertTrue("Screen say() keys not found in the source", keys.size >= 20)
        assertTrue("Missing English say strings: ${keys - load("values").keys}", load("values").keys.containsAll(keys))
        assertTrue("Missing Arabic say strings: ${keys - load("values-ar").keys}", load("values-ar").keys.containsAll(keys))
    }

    /** The search builds these keys from the entry's name, so no literal in the source mentions them. */
    @Test fun everyPlanToolHasItsNameAndLineInBothLanguages() {
        val keys = com.xemmy.mmbank.ui.screens.plan.PlanEntry.entries.map { "plan_entry_${it.name.lowercase()}" }
        val needed = (keys + keys.map { "${it}_about" }).toSet()
        val en = load("values")
        assertTrue("Missing: ${needed - en.keys}", en.keys.containsAll(needed))
        assertTrue("Missing in Arabic: ${needed - load("values-ar").keys}", load("values-ar").keys.containsAll(needed))
        for (e in com.xemmy.mmbank.ui.screens.plan.PlanEntry.entries) assertEquals(e.title, en["plan_entry_${e.name.lowercase()}"])
    }

    /** Names of choices whose keys are built from the enum's own name, so no literal in the source mentions them. */
    @Test fun everyNamedChoiceHasItsTextInBothLanguages() {
        val needed = listOf(
            com.xemmy.mmbank.domain.model.ColorPalette.entries.map { "palette_${it.name.lowercase()}" },
            com.xemmy.mmbank.domain.model.MotionLevel.entries.map { "motion_${it.name.lowercase()}" },
            com.xemmy.mmbank.domain.model.BackgroundStyle.entries.map { "background_${it.name.lowercase()}" },
        ).flatten().flatMap { listOf(it, "${it}_about") } +
            com.xemmy.mmbank.domain.advice.Pillar.entries.map { "health_pillar_${it.name.lowercase()}" } +
            com.xemmy.mmbank.domain.advice.IndicatorId.entries.map { "health_${it.name.lowercase()}" } +
            com.xemmy.mmbank.domain.account.BalanceChangeReason.entries.map { "balance_reason_${it.name.lowercase()}" } +
            com.xemmy.mmbank.domain.model.TransactionKind.entries.map { "kind_${it.name.lowercase()}" } +
            (com.xemmy.mmbank.domain.layout.HomeSections.specs + com.xemmy.mmbank.domain.layout.InsightsSections.specs).map { it.textKey } +
            com.xemmy.mmbank.domain.cashback.CashbackCatalog.categories.flatMap { listOf("cashback_cat_${it.key}", "cashback_cat_${it.key}_about") } +
            com.xemmy.mmbank.domain.intelligence.NeverSubscription.REASON_KEYS
        val en = load("values")
        val ar = load("values-ar")
        assertEquals("Missing", emptyList<String>(), needed.filter { en[it].isNullOrBlank() })
        assertEquals("Missing in Arabic", emptyList<String>(), needed.filter { ar[it].isNullOrBlank() || ar[it] == en[it] })
    }

    /**
     * Ratchet on English text written straight into screens (`Text("…")`, `title = "…"`, `DetailRow("…"` …)
     * instead of a string resource. Lower [MAX_SCREEN_LITERALS] as screens move to strings.xml; never raise it.
     */
    @Test fun englishLiteralsInScreensOnlyGoDown() {
        val count = screenSources().sumOf { englishUiLiterals(it.readText()).size }
        assertTrue("English UI literals in screens rose to $count (cap $MAX_SCREEN_LITERALS): use stringResource/say", count <= MAX_SCREEN_LITERALS)
    }

    @Test fun literalCounterSeesOnlyEnglishText() {
        val src = """
            Text("Recent activity")
            Text(
                "Plan paying off ${'$'}{n} debts",
            )
            title = "Edit"
            Text(stringResource(R.string.x))
            Text("${'$'}name · ${'$'}{amount}")
            label = "12"
        """
        assertEquals(listOf("Recent activity", "Plan paying off ${'$'}{n} debts", "Edit"), englishUiLiterals(src))
    }

    companion object {
        const val MAX_SCREEN_LITERALS = 4

        private val PLACEHOLDER = Regex("""%(?:(\d+)\$)?[sd]""")

        private val UI_LITERAL = Regex(
            """(?:\bText\(\s*|\b(?:title|label|subtitle|text|placeholder|message|supportingText|actionLabel|confirmLabel|description)\s*=\s*|\bDetailRow\(\s*)"((?:[^"\\\n]|\\.)*)""""
        )

        fun englishUiLiterals(src: String): List<String> = UI_LITERAL.findAll(src).map { it.groupValues[1] }.filter { literal ->
            val text = literal.replace(Regex("""\$\{[^}]*\}"""), "").replace(Regex("""\$[A-Za-z_]\w*"""), "")
            Regex("[A-Za-z]{2,}").containsMatchIn(text)
        }.toList()
    }
}
