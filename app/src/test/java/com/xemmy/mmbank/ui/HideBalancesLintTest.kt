package com.xemmy.mmbank.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Hide balances must reach every amount a screen prints. `moneyLabel(amount, currency)` defaults
 * to showing the figure, so under `ui/screens/` every call passes the flag as its third argument
 * (usually `LocalHideBalances.current`, which MainActivity provides at the app root).
 *
 * The allowed files show figures the user explicitly asked for, on purpose:
 * - the Copilot's answer to a typed question (an answer of dots would be useless);
 * - the "saved" message echoing the budget the user just typed in Settings.
 *
 * The bank's own message text carries amounts and balances too, so a screen that shows it
 * (`rawMessage?.let`, an AI rule's `sampleText?.let`, `ChargeFilter.snippet`) masks it with
 * `messageText(text, hidden)` or `figureMask =`, one per message shown.
 */
class HideBalancesLintTest {

    private val allowed = mapOf(
        "ui/screens/copilot/CopilotChatScreen.kt" to 4,
        "ui/screens/settings/SettingsViewModel.kt" to 1,
    )

    private fun root(): File =
        listOf("src/main/java/com/xemmy/mmbank", "app/src/main/java/com/xemmy/mmbank")
            .map(::File).first { it.isDirectory }

    /** Top-level argument count of the call whose '(' is at [open]. */
    internal fun argCount(src: String, open: Int): Int {
        var depth = 0
        var inString = false
        var args = 0
        var sawToken = false
        var i = open
        while (i < src.length) {
            val c = src[i]
            if (inString) {
                if (c == '\\') { i += 2; continue }
                if (c == '"') inString = false
            } else {
                when (c) {
                    '"' -> { inString = true; if (depth == 1) sawToken = true }
                    '(', '[', '{' -> { depth++; if (depth > 1) sawToken = true }
                    ')', ']', '}' -> { depth--; if (depth == 0) return if (sawToken) args + 1 else 0 }
                    ',' -> if (depth == 1) args++
                    else -> if (depth == 1 && !c.isWhitespace()) sawToken = true
                }
            }
            i++
        }
        return -1
    }

    private val call = Regex("""(?<![A-Za-z0-9_])moneyLabel(Whole)?\(""")

    internal fun unmaskedCalls(src: String): Int =
        call.findAll(src)
            .filterNot { src.substring(maxOf(0, it.range.first - 4), it.range.first) == "fun " }
            .count { argCount(src, it.range.last) == 2 }

    @Test fun `the argument counter reads nested calls and strings`() {
        assertEquals(1, unmaskedCalls("""Text("A ${'$'}{moneyLabel(a, "AED")} b")"""))
        assertEquals(0, unmaskedCalls("""Text(moneyLabel(f(a, b), code, hidden))"""))
        assertEquals(1, unmaskedCalls("""x = designsystem.moneyLabel(listOf(1, 2).sum(), "a,b")"""))
        assertEquals(0, unmaskedCalls("""fun moneyLabel(amount: Double, code: String)"""))
        assertEquals(1, unmaskedCalls("""moneyLabelWhole(total, cur)"""))
    }

    private val messageShown = Regex("""(?:rawMessage|sampleText)\?\.(?:let|takeIf)\b|ChargeFilter\.snippet\(""")
    private val messageMasked = Regex("""(?<![A-Za-z0-9_])messageText\(|figureMask\s*=""")

    internal fun maskedMessages(src: String): Int = messageMasked.findAll(src).count()

    internal fun unmaskedMessages(src: String): Int =
        maxOf(0, messageShown.findAll(src).count() - maskedMessages(src))

    @Test fun `the message counter pairs each shown message with a mask`() {
        assertEquals(1, unmaskedMessages("""tx.rawMessage?.let { Text(it) }"""))
        assertEquals(1, unmaskedMessages("""tx.rawMessage?.takeIf { it.isNotBlank() }?.let { Text(it) }"""))
        assertEquals(0, unmaskedMessages("""tx.rawMessage?.let { Text(messageText(it, hidden)) }"""))
        assertEquals(1, unmaskedMessages("""rule.sampleText?.let { Text(it) }"""))
        assertEquals(1, unmaskedMessages("""ChargeFilter.snippet(tx)?.let { Text(it) }"""))
        assertEquals(0, unmaskedMessages("""ChargeFilter.snippet(tx, figureMask = mask)?.let { Text(it) }"""))
        assertEquals(1, unmaskedMessages("""a.rawMessage?.let { Text(messageText(it, h)) }; b.rawMessage?.let { Text(it) }"""))
    }

    @Test fun `every message text on a screen honours Hide balances`() {
        val root = root()
        val files = File(root, "ui/screens").walkTopDown()
            .filter { it.isFile && it.extension == "kt" && !it.name.endsWith("ViewModel.kt") }
            .map { it.relativeTo(root).invariantSeparatorsPath to it.readText() }
            .toList()
        val problems = files.mapNotNull { (file, src) ->
            unmaskedMessages(src).takeIf { it > 0 }
                ?.let { "$file shows $it message text(s) without messageText(…, hidden) or figureMask" }
        }
        assertTrue("Hide balances (message text):\n" + problems.joinToString("\n"), problems.isEmpty())
        // The scan must see the screens that do show message text, or it proves nothing.
        val masked = files.sumOf { maskedMessages(it.second) }
        assertTrue("only $masked masked message sites found; lower this floor if a screen was removed", masked >= 9)
    }

    @Test fun `every amount on a screen honours Hide balances`() {
        val root = root()
        val now = File(root, "ui/screens").walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .map { it.relativeTo(root).invariantSeparatorsPath to unmaskedCalls(it.readText()) }
            .filter { it.second > 0 }
            .toMap()
        val problems = (now.keys + allowed.keys).toSortedSet().mapNotNull { file ->
            val have = now[file] ?: 0
            val limit = allowed[file] ?: 0
            when {
                have > limit -> "$file has $have moneyLabel call(s) without the hidden flag (allowed $limit)"
                have < limit -> "$file is down to $have - lower its allowance from $limit"
                else -> null
            }
        }
        assertTrue("Hide balances:\n" + problems.joinToString("\n"), problems.isEmpty())
    }
}
