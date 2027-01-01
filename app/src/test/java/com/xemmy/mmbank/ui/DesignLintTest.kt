package com.xemmy.mmbank.ui

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Design-drift ratchet (Improvement Plan §8.2). Counts raw regex hits per
 * file under `ui/` and compares them with the baselines below. A count that
 * goes UP (or a new file that starts violating) fails, so drift can't grow;
 * a count that goes DOWN also fails until the baseline is lowered, so the
 * baselines only ever tighten as screens migrate to the design system.
 * "No TextStyle under 11sp" is pinned separately in TypographyTest.
 */
class DesignLintTest {

    private data class Rule(
        val name: String,
        val regex: Regex,
        val inScope: (String) -> Boolean,
        val baseline: Map<String, Int>,
    )

    private val rules = listOf(
        Rule(
            "COLOR_LITERAL",
            Regex("Color\\(0x"),
            { !it.startsWith("ui/theme/") && !it.startsWith("ui/designsystem/") },
            mapOf(
                "ui/components/AccountCarousel.kt" to 3,
                "ui/components/CategoryPresets.kt" to 1,
                "ui/components/GlassWalletCard.kt" to 16,
            ),
        ),
        Rule(
            "FONT_SIZE",
            Regex("fontSize\\s*="),
            { !it.startsWith("ui/theme/") },
            mapOf(
                "ui/util/AmountText.kt" to 1,
                "ui/widgets/WidgetParts.kt" to 1,
            ),
        ),
        Rule(
            "OBSIDIAN_TOKENS",
            Regex("ObsidianTokens\\."),
            { true },
            mapOf(
                "ui/components/CanvasCharts.kt" to 5,
                "ui/components/DonutChart.kt" to 2,
                "ui/theme/Glow.kt" to 3,
                "ui/theme/ObsidianTokens.kt" to 3,
                "ui/theme/RowComponents.kt" to 2,
                "ui/theme/Theme.kt" to 5,
                "ui/theme/Typography.kt" to 7,
                "ui/util/AmountText.kt" to 2,
            ),
        ),
        Rule(
            "AS_MONEY_IN_SCREENS",
            Regex("asMoney\\w*\\("),
            { it.startsWith("ui/screens/") },
            mapOf(
            ),
        ),
        Rule(
            "ROUNDED_LITERAL",
            Regex("RoundedCornerShape\\(\\s*\\d+(\\.\\d+)?\\.dp\\s*\\)"),
            { true },
            mapOf(
                "ui/components/AccountCarousel.kt" to 1,
                "ui/components/GlassWalletCard.kt" to 1,
            ),
        ),
        // Material's own card is slate-grey in Light, next to the app's white MMCard. The
        // ones left are coloured on purpose (banners, a chat bubble, a selected option).
        Rule(
            "RAW_CARD",
            Regex("(?<![A-Za-z])Card\\("),
            { !it.startsWith("ui/designsystem/") },
            mapOf(
                "ui/MainActivity.kt" to 1,
                "ui/screens/copilot/CopilotChatScreen.kt" to 1,
                "ui/screens/paylater/TabbySplitReview.kt" to 1,
                "ui/screens/review/ReviewTransactionsScreen.kt" to 1,
                "ui/screens/review/components/BatchApprovalBanner.kt" to 1,
                "ui/screens/settings/AppearanceSettingsScreen.kt" to 1,
                "ui/screens/transactions/CaptureDuplicatesReview.kt" to 1,
                "ui/screens/transactions/TransactionsScreen.kt" to 1,
            ),
        ),
        // The title bar is see-through: content padded inside the scroll (contentPadding, or
        // padding after verticalScroll) slides behind the title and the two overlap. Put the
        // scaffold's whole padding on the scrolling area instead: Modifier.padding(padding).
        Rule(
            "SCROLLS_BEHIND_TITLE",
            Regex(
                "calculateTopPadding\\(" +
                    "|contentPadding\\s*=\\s*(padding|innerPadding|inner)\\b" +
                    "|verticalScroll\\([^\\n]*\\)(\\s*\\.\\w+\\([^\\n]*\\))*?\\s*\\.padding\\((padding|innerPadding|inner)\\)",
            ),
            { it.startsWith("ui/screens/") },
            emptyMap(),
        ),
        // Material outlines a chip in the divider colour too, and writes its label smaller; use
        // MMFilterChip / MMAssistChip.
        Rule(
            "RAW_CHIP",
            Regex("(?<![A-Za-z])(FilterChip|AssistChip|SuggestionChip|InputChip)\\("),
            { !it.startsWith("ui/designsystem/") },
            emptyMap(),
        ),
        // Material's bar ends in a stray dot and its tabs are all in the accent; use
        // MMProgressBar / MMTabs. (Glance widgets have their own bar of the same name.)
        Rule(
            "RAW_PROGRESS_OR_TABS",
            Regex("(?<![A-Za-z])(LinearProgressIndicator|TabRow)\\("),
            { !it.startsWith("ui/designsystem/") && !it.startsWith("ui/widgets/") },
            emptyMap(),
        ),
        // Material's own outlined button is drawn in the divider colour; use MMOutlinedButton.
        Rule(
            "RAW_OUTLINED_BUTTON",
            Regex("(?<![A-Za-z])OutlinedButton\\("),
            { !it.startsWith("ui/designsystem/") },
            emptyMap(),
        ),
        // Android lays a dialog out twice, at two widths, and a form whose labels wrap at one of them
        // never settled; its last fields also had no height on a small phone. MMAlertDialog has one
        // width and scrolls; MMDialog confirms, MMTextDialog asks for a name.
        Rule(
            "RAW_DIALOG",
            Regex("(?<![A-Za-z])(AlertDialog|BasicAlertDialog|Dialog)\\("),
            { !it.startsWith("ui/designsystem/") },
            mapOf(
                "ui/auth/LockScreen.kt" to 1,
            ),
        ),
        Rule(
            "RAW_DATE_PICKER",
            Regex("(?<![A-Za-z])(DatePickerDialog|DatePicker|DateRangePicker)\\("),
            { it != "ui/components/DateDialogs.kt" },
            emptyMap(),
        ),
        // A bare control beside a Text is a small target that TalkBack can't name: MMRadioRow,
        // MMCheckRow and MMSwitchRow make the whole line the control. The ones left are one part of
        // a row that is itself the control, or carry their own name.
        Rule(
            "RAW_CHOICE_CONTROL",
            Regex("(?<![A-Za-z])(RadioButton|Checkbox|Switch)\\("),
            { !it.startsWith("ui/designsystem/") },
            mapOf(
                "ui/screens/rules/RulesScreen.kt" to 1,
                "ui/screens/settings/CategoriesAndPeopleScreen.kt" to 1,
            ),
        ),
        // Dates are written one way, in the app's language: rememberDateText() / say.dates().
        // The ones left write file names and the exported HTML report, which stay English.
        Rule(
            "OWN_DATE_FORMAT",
            Regex("ofPattern\\(|ofLocalizedDate\\(|ofLocalizedDateTime\\(|SimpleDateFormat\\("),
            { it != "ui/util/DateText.kt" },
            mapOf(
                "ui/screens/report/MonthlyReportScreen.kt" to 1,
                "ui/screens/settings/BackupDiagnosticsSettings.kt" to 2,
                "ui/screens/transactions/TransactionsViewModel.kt" to 1,
            ),
        ),
        // A typed currency code is saved with its slips and then never converted: CurrencyField picks one.
        Rule(
            "TYPED_CURRENCY",
            Regex("uppercase\\(\\)\\.take\\([35]\\)|take\\([35]\\)\\.uppercase\\(\\)|value = \\w*\\.?(currency|currencyCode|defaultCurrency)\\b"),
            { it != "ui/components/CurrencyPicker.kt" },
            emptyMap(),
        ),
        // An error that is only logged is for reading in the background. What the user asked for goes
        // through container.userAction or container.pageWork, which also say that it failed.
        Rule(
            "ONLY_LOGGED",
            Regex("recordError\\("),
            { it.startsWith("ui/screens/") },
            mapOf(
                "ui/screens/bills/BillsScreen.kt" to 2,
                "ui/screens/cashback/CashbackScreen.kt" to 2,
                "ui/screens/paylater/QuickSplitDialog.kt" to 1,
                "ui/screens/review/CoverageViewModel.kt" to 1,
                "ui/screens/review/ReviewViewModel.kt" to 2,
                "ui/screens/review/SortBacklogViewModel.kt" to 1,
                "ui/screens/rules/RuleEditorScreen.kt" to 1,
                "ui/screens/rules/RulesScreen.kt" to 2,
                "ui/screens/statement/StatementReconcileScreen.kt" to 1,
                "ui/screens/subscriptions/SubscriptionsScreen.kt" to 1,
            ),
        ),
        // The + is MMScaffold(onAdd =) or MMAddButton, which step aside while the page is scrolled down.
        Rule("OWN_ADD_BUTTON", Regex("\\bFloatingActionButton\\("), { it != "ui/designsystem/MMAddButton.kt" }, emptyMap()),
    )

    private fun uiRoot(): File =
        listOf("src/main/java/com/xemmy/mmbank", "app/src/main/java/com/xemmy/mmbank")
            .map(::File).first { it.isDirectory }

    private fun actual(rule: Rule, root: File): Map<String, Int> =
        File(root, "ui").walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .map { it.relativeTo(root).invariantSeparatorsPath to it }
            .filter { (rel, _) -> rule.inScope(rel) }
            .map { (rel, f) -> rel to rule.regex.findAll(f.readText()).count() }
            .filter { it.second > 0 }
            .toMap()

    /** A list that ends at the usual 16dp leaves its last row under the plus button for good. */
    @Test
    fun `a screen with a plus button leaves room for it at the end of its list`() {
        val root = uiRoot()
        // The categories list is its own composable, shown under the Categories & People plus button.
        val listOf = mapOf("CategoriesAndPeopleScreen.kt" to "CategoriesScreen.kt")
        val byName = File(root, "ui/screens").walkTopDown().filter { it.extension == "kt" }.associateBy { it.name }
        val covered = byName.values
            .filter { Regex("(?<![A-Za-z.])FloatingActionButton\\(").containsMatchIn(it.readText()) }
            .map { byName.getValue(listOf[it.name] ?: it.name) }
            .filterNot { "MMSpacing.fabClearance" in it.readText() }
            .map { it.name }
        assertTrue("The plus button covers the last row of: $covered", covered.isEmpty())
    }

    /**
     * Left to itself, a one-line field opens the letters for a number, and the key at the bottom right
     * of the keyboard does nothing. MMKeyboard has one for each kind of text; money is MoneyField.
     */
    @Test
    fun `a one-line field says which keyboard it opens and what its key does`() {
        val root = uiRoot()
        val bare = File(root, "ui").walkTopDown().filter { it.extension == "kt" }.flatMap { file ->
            val code = file.readText()
            Regex("(?<![A-Za-z])(OutlinedTextField|BasicTextField|TextField)\\(").findAll(code).mapNotNull { m ->
                val call = callAt(code, m.range.last)
                val oneLine = "singleLine = true" in call && "readOnly = true" !in call
                // `keyboardOptions = keyboard`: the caller chose it, and is checked where it does.
                val says = "MMKeyboard." in call || "imeAction" in call || Regex("keyboardOptions = [a-z]") in call
                "${file.name}:${code.substring(0, m.range.first).count { it == '\n' } + 1}".takeIf { oneLine && !says }
            }
        }.toList()
        assertTrue("No keyboardOptions with MMKeyboard or an imeAction: $bare", bare.isEmpty())
    }

    /** A plain lazy list in a pop-up has no line at its cut edge: a heading there looked like an empty section. */
    @Test
    fun `a pop-up that leaves the scrolling to its list uses DialogList`() {
        val silent = File(uiRoot(), "ui").walkTopDown().filter { it.extension == "kt" }.flatMap { file ->
            val code = file.readText()
            Regex("(?<![A-Za-z])MMAlertDialog\\(").findAll(code).mapNotNull { m ->
                val call = callAt(code, m.range.last)
                val plain = Regex("(?<![A-Za-z])LazyColumn(\\(|\\s*\\{)") in call
                "${file.name}:${code.substring(0, m.range.first).count { it == '\n' } + 1}".takeIf { plain }
            }
        }.toList()
        assertTrue("Use DialogList: $silent", silent.isEmpty())
    }

    /** The last of two buttons in a Row gets what is left over: on a small phone, a strip one letter wide. */
    @Test
    fun `buttons next to each other are an MMButtonRow, or share the width`() {
        val button = Regex("(?<![A-Za-z])(TextButton|Button|FilledTonalButton|MMOutlinedButton|MMFilterChip|MMAssistChip|MMTextAction)\\(")
        val squeezed = File(uiRoot(), "ui").walkTopDown().filter { it.extension == "kt" }.flatMap { file ->
            val code = file.readText()
            Regex("(?<![A-Za-z])Row(\\(|\\s*\\{)").findAll(code).mapNotNull { m ->
                val args = if (code[m.range.last] == '(') callAt(code, m.range.last) else ""
                val open = code.indexOfFirst(m.range.first + 3 + args.length) { it == '{' } ?: return@mapNotNull null
                if (code.substring(m.range.first + 3 + args.length, open).isNotBlank()) return@mapNotNull null
                val body = callAt(code, open)
                val loose = button.findAll(body).count { "weight(" !in callAt(body, it.range.last) }
                "${file.name}:${code.substring(0, m.range.first).count { it == '\n' } + 1}".takeIf { loose >= 2 && "horizontalScroll" !in args }
            }
        }.toList()
        assertTrue("Use MMButtonRow: $squeezed", squeezed.isEmpty())
    }

    private inline fun String.indexOfFirst(from: Int, predicate: (Char) -> Boolean): Int? =
        (from until length).firstOrNull { predicate(this[it]) }

    /** Touching beside a pop-up, to put the keyboard away, closed it and lost what was typed. */
    @Test
    fun `a pop-up people type in is a form and stays open`() {
        val field = Regex("(?<![A-Za-z])(OutlinedTextField|MoneyField|SignedMoneyField|CompactField|CategoryEditorFields|LabelPicker|DatePickField)\\(")
        val loses = File(uiRoot(), "ui").walkTopDown().filter { it.extension == "kt" }.flatMap { file ->
            val code = file.readText()
            Regex("(?<![A-Za-z])MMAlertDialog\\(").findAll(code).mapNotNull { m ->
                val call = callAt(code, m.range.last)
                "${file.name}:${code.substring(0, m.range.first).count { it == '\n' } + 1}".takeIf { field.containsMatchIn(call) && "form = " !in call }
            }
        }.toList()
        assertTrue("Pass form = true: $loses", loses.isEmpty())
    }

    /** An answer written into the page can be past the end of a small phone's screen, and stays there for good. */
    @Test
    fun `the answer to a tap is a short message over the page`() {
        val says = Regex("viewModel(\\.|::)(statusMessage|message)\\b")
        val written = File(uiRoot(), "ui/screens").walkTopDown().filter { it.extension == "kt" }
            .filter { file -> file.readText().let { says.containsMatchIn(it) && "rememberMessageSnackbar(" !in it && "onMessageShown" !in it } }
            .map { it.name }.toList()
        assertTrue("Show the message with rememberMessageSnackbar: $written", written.isEmpty())
    }

    /** The argument list that opens at [open], up to its closing bracket. */
    private fun callAt(code: String, open: Int): String {
        var depth = 0
        for (i in open until code.length) {
            when (code[i]) {
                '(', '{', '[' -> depth++
                ')', '}', ']' -> if (--depth == 0) return code.substring(open, i + 1)
            }
        }
        return code.substring(open)
    }

    /**
     * In a page's own scope a change stops halfway when the page is left, and one that fails is only logged:
     * the user taps Save, nothing happens and nothing says why.
     */
    @Test
    fun `a change the user asks for goes through userAction`() {
        val launch = Regex("\\w*[sS]cope\\.launch\\s*(\\{)")
        val write = Regex(
            "(Repository|(?<![A-Za-z])repo(sitory)?)\\.(save|delete|update|set|add|create|record|mark|assign|bulk|merge|rename|" +
                "archive|unarchive|replace|link|unlink|insert|approve|reject|upsert|apply|clear|reschedule|swap)\\w*\\(",
        )
        val loose = File(uiRoot(), "ui/screens").walkTopDown().filter { it.extension == "kt" }.flatMap { file ->
            val code = file.readText()
            launch.findAll(code).mapNotNull { m ->
                val body = callAt(code, m.groups[1]!!.range.first)
                "${file.name}:${code.substring(0, m.range.first).count { it == '\n' } + 1}"
                    .takeIf { write.containsMatchIn(body) && "userAction(" !in body }
            }
        }.toList()
        assertTrue("Use container.userAction (or pageWork): $loose", loose.isEmpty())
    }

    @Test
    fun `design drift never grows and baselines stay tight`() {
        val root = uiRoot()
        val problems = mutableListOf<String>()
        for (rule in rules) {
            val now = actual(rule, root)
            for (file in (now.keys + rule.baseline.keys).toSortedSet()) {
                val have = now[file] ?: 0
                val allowed = rule.baseline[file] ?: 0
                when {
                    have > allowed -> problems += "${rule.name}: $file has $have (allowed $allowed) - use design tokens/components"
                    have < allowed -> problems += "${rule.name}: $file is down to $have - lower its baseline from $allowed"
                }
            }
        }
        assertTrue("Design lint:\n" + problems.joinToString("\n"), problems.isEmpty())
    }
}
