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
