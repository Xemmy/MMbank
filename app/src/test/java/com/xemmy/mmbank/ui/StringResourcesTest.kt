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

    /** Every plural by its name, each with its forms ("one", "few" …). */
    private fun plurals(dir: String): Map<String, Map<String, String>> {
        val file = listOf("src/main/res/$dir/strings.xml", "app/src/main/res/$dir/strings.xml")
            .map(::File).first { it.exists() }
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val nodes = doc.getElementsByTagName("plurals")
        return (0 until nodes.length).associate { i ->
            val items = (nodes.item(i) as org.w3c.dom.Element).getElementsByTagName("item")
            nodes.item(i).attributes.getNamedItem("name").nodeValue to
                (0 until items.length).associate { items.item(it).attributes.getNamedItem("quantity").nodeValue to items.item(it).textContent }
        }
    }

    private fun pluralNames(dir: String): Set<String> = plurals(dir).keys

    @Test fun pluralsExistInBothLanguages() {
        val en = pluralNames("values")
        assertTrue("No plurals found", en.isNotEmpty())
        assertEquals(en, pluralNames("values-ar"))
    }

    /** Arabic words 1, 2, 3 to 10, 11 to 99 and 100 differently: a form left out shows the wrong one. */
    @Test fun everyArabicPluralHasItsSixForms() {
        val six = setOf("zero", "one", "two", "few", "many", "other")
        val short = plurals("values-ar").filterValues { it.keys != six }.keys
        assertTrue("Arabic plurals without all six forms: $short", short.isEmpty())
    }

    /** A form may leave the number out ("يوم واحد"), but never ask for a value the English one doesn't get. */
    @Test fun arabicPluralsUseOnlyTheValuesTheyGet() {
        val en = plurals("values").mapValues { (_, forms) -> forms.values.flatMap(::placeholders).toSet() }
        for ((key, forms) in plurals("values-ar")) for ((form, text) in forms) {
            val extra = placeholders(text).toSet() - en.getValue(key)
            assertTrue("$key/$form asks for value $extra", extra.isEmpty())
        }
    }

    /** `say.counted("key", …)` words a sentence with a plural, which must exist in both languages. */
    @Test fun everyCountedSentenceHasItsPlural() {
        val calls = Regex("""(?<![\w])(container\.)?((?:\w+\.)?)counted\(\s*"([a-z0-9_]+)",""")
        val keys = mainSources().filterNot { it.name == "Say.kt" }.flatMap { f ->
            calls.findAll(f.readText()).map { m ->
                // AppContainer.counted puts "counted_" before its keys; Say.counted takes them as they are.
                val ownPrefix = m.groupValues[2].isEmpty() && (m.groupValues[1].isNotEmpty() || f.name == "AppContainer.kt")
                (if (ownPrefix) "counted_" else "") + m.groupValues[3]
            }.toList()
        }.toSet()
        assertTrue("counted() keys not found in the source", keys.size >= 10)
        assertEquals("Missing plurals", emptySet<String>(), keys - pluralNames("values"))
        assertEquals("Missing Arabic plurals", emptySet<String>(), keys - pluralNames("values-ar"))
    }

    /**
     * "خلال %1$s يوم" is right for 100 days only (7 أيام, 12 يومًا): a sentence takes the number and
     * its noun together (`say.days(n)`) or is a plural itself.
     */
    @Test fun noArabicSentenceFixesTheNounAfterItsNumber() {
        val fixed = load("values-ar").filter { (key, text) -> key !in FIXED_COUNTS && NUMBER_THEN_NOUN.containsMatchIn(text) }.keys
        assertTrue("Word the number and its noun together (say.days, a plural): $fixed", fixed.isEmpty())
    }

    @Test fun aFixedNounAfterANumberIsSeen() {
        listOf("خلال %1\$s يوم", "%1\$s أيام", "آخر %s أسابيع", "%1\$d يومًا متبقيًا", "قبول (%1\$s دفعات)").forEach { assertTrue(it, NUMBER_THEN_NOUN.containsMatchIn(it)) }
        listOf("خلال %1\$s", "يوم %1\$s المعتاد", "%1\$s، بعد %2\$s", "%1\$s/يوم").forEach { assertTrue(it, !NUMBER_THEN_NOUN.containsMatchIn(it)) }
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
        val keys = Regex("""say\(\s*"([a-z0-9_]+)",""").findAll(src).map { it.groupValues[1] }.toSet()
        assertTrue("Plan status keys start with plan_status_", keys.all { it.startsWith("plan_status_") })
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

        /** The count here is always one the noun is right for (or the value is a name, not a count). */
        private val FIXED_COUNTS = setOf(
            "settings_keep_years", // 3
            "settings_keep_months", // 6
            "tabby_split_payments_found", // of 4
            "verdict_needed", // of 3 or 4
            "data_health_need_a_look", // of 7
            "subscriptions_not_body", // a shop's name, then "again"
        )

        private val NUMBER_THEN_NOUN = Regex(
            "%(?:\\d\\$)?[sd]\\s+(?:يوم|أيام|أسبوع|أسابيع|شهر|أشهر|سنة|سنوات|ساعة|ساعات|دقيقة|دقائق|مرة|مرات|معاملة|معاملات|عملية|عمليات|" +
                "دفعة|دفعات|قسط|أقساط|حساب|حسابات|رسالة|رسائل|سطر|أسطر|اشتراك|اشتراكات|فاتورة|فواتير|فئة|فئات|قاعدة|قواعد|متجر|متاجر|" +
                "دين|ديون|هدف|أهداف|محفظة|محافظ|أصل|أصول|خصم|خصومات|نقطة|نقاط|شخص|أشخاص|أمر|أمور|فحص|فحوصات)[\u064B-\u0652ا]*(?![\\p{L}\\p{M}])",
        )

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
