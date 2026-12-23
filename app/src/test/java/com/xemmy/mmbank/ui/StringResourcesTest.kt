package com.xemmy.mmbank.ui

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

    private fun placeholders(text: String): List<String> =
        Regex("""%(\d+\$)?[sd]""").findAll(text).map { it.value.replace(Regex("""^%\d+\$"""), "%") }.sorted().toList()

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
        val keys = Regex("""say\("([a-z0-9_]+)",""").findAll(src).map { "plan_status_" + it.groupValues[1] }.toSet()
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
        )
        val keys = files.flatMap { f ->
            val src = listOf(
                "src/main/java/com/xemmy/mmbank/$f",
                "app/src/main/java/com/xemmy/mmbank/$f",
            ).map(::File).first { it.exists() }.readText()
            Regex("""container\.say\("([a-z0-9_]+)",""").findAll(src).map { it.groupValues[1] }.toList()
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

    /** `say("key", "English", …)` from ui/util/Say.kt: the key must exist in both languages. */
    @Test fun everyScreenSaySentenceHasAStringResource() {
        val keys = screenSources()
            .filterNot { it.path.replace('\\', '/').endsWith("plan/PlanStatus.kt") } // its keys carry a plan_status_ prefix, checked above
            .flatMap { f -> Regex("""(?<![.\w])say\("([a-z0-9_]+)",""").findAll(f.readText()).map { it.groupValues[1] }.toList() }
            .toSet()
        assertTrue("Screen say() keys not found in the source", keys.size >= 20)
        assertTrue("Missing English say strings: ${keys - load("values").keys}", load("values").keys.containsAll(keys))
        assertTrue("Missing Arabic say strings: ${keys - load("values-ar").keys}", load("values-ar").keys.containsAll(keys))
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
        const val MAX_SCREEN_LITERALS = 224

        private val UI_LITERAL = Regex(
            """(?:\bText\(\s*|\b(?:title|label|subtitle|text|placeholder|message|supportingText|actionLabel|confirmLabel|description)\s*=\s*|\bDetailRow\(\s*)"((?:[^"\\\n]|\\.)*)""""
        )

        fun englishUiLiterals(src: String): List<String> = UI_LITERAL.findAll(src).map { it.groupValues[1] }.filter { literal ->
            val text = literal.replace(Regex("""\$\{[^}]*\}"""), "").replace(Regex("""\$[A-Za-z_]\w*"""), "")
            Regex("[A-Za-z]{2,}").containsMatchIn(text)
        }.toList()
    }
}
