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
                "ui/screens/cashback/CashbackScreen.kt" to 1,
                "ui/screens/copilot/CopilotChatScreen.kt" to 1,
                "ui/screens/paylater/TabbySplitReview.kt" to 1,
                "ui/screens/review/ReviewTransactionsScreen.kt" to 1,
                "ui/screens/review/components/BatchApprovalBanner.kt" to 1,
                "ui/screens/settings/AiSettingsScreen.kt" to 1,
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
