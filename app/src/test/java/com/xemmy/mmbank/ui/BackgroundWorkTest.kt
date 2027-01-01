package com.xemmy.mmbank.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Nothing goes over the whole ledger on the thread that draws (0.194.0). A view model's scope runs on that
 * thread, so a state built from every payment needs `.flowOn(Dispatchers.Default)` before its `stateIn`:
 * with 6,000 payments one pass is long enough to make scrolling and typing stutter. One-off work uses `offMain`.
 */
class BackgroundWorkTest {

    /** Calls that hand over every payment. */
    private val wholeLedger = listOf("observeTransactions()", "observeLedgerEntries()", "observeUncategorized()", "getAllReal()")

    private fun sources(): List<File> {
        val root = listOf("src/main/java/com/xemmy/mmbank/ui", "app/src/main/java/com/xemmy/mmbank/ui").map(::File).first { it.isDirectory }
        return root.walkTopDown().filter { it.extension == "kt" }.toList()
    }

    /** Each property of a class with its text: from its `val` to the next member. */
    private fun properties(source: String): List<Pair<String, String>> {
        val starts = Regex("""\n {4}(?:@\S+ )?(?:private |internal |override )*(val|var|fun|suspend fun|init|class|data class|companion object)\b""").findAll(source).toList()
        return starts.mapIndexedNotNull { i, m ->
            if (m.groupValues[1] != "val") return@mapIndexedNotNull null
            val text = source.substring(m.range.first, starts.getOrNull(i + 1)?.range?.first ?: source.length)
            val name = Regex("""val (\w+)""").find(text)?.groupValues?.get(1) ?: return@mapIndexedNotNull null
            name to text
        }
    }

    /** States built from the whole ledger on the drawing thread, as "File.property". */
    private fun offenders(file: String, source: String): List<String> {
        val members = properties(source)
        // A flow kept in its own property ("private val inputs = combine(...)") passes the ledger on.
        val carriers = members
            .filter { (_, text) -> wholeLedger.any { it in text } && ".stateIn(" !in text && ".flowOn(Dispatchers.Default)" !in text }
            .map { (name, _) -> name }
        return members
            .filter { (_, text) -> ".stateIn(" in text && ".flowOn(Dispatchers.Default)" !in text }
            .filter { (_, text) -> wholeLedger.any { it in text } || carriers.any { Regex("""[(\s]$it[,.)\s]""").containsMatchIn(text) } }
            .map { (name, _) -> "$file.$name" }
    }

    @Test
    fun everyStateBuiltFromTheWholeLedgerIsBuiltInTheBackground() {
        val files = sources()
        assertTrue(files.size > 100)
        assertEquals(emptyList<String>(), files.flatMap { offenders(it.nameWithoutExtension, it.readText()) })
    }

    @Test
    fun theCheckSeesBothWaysOfGettingItWrong() {
        val direct = """
class A {
    val uiState = combine(repo.observeTransactions(), other) { rows, _ -> rows.size }
        .stateIn(viewModelScope, started, 0)
    val fine = repo.observeTransactions().map { it.size }.flowOn(Dispatchers.Default).stateIn(viewModelScope, started, 0)
}"""
        assertEquals(listOf("A.uiState"), offenders("A", direct))
        val passedOn = """
class B {
    private val inputs = combine(repo.observeTransactions(), other) { rows, _ -> rows }
    val uiState = combine(inputs, month) { rows, _ -> rows.size }
        .stateIn(viewModelScope, started, 0)
}"""
        assertEquals(listOf("B.uiState"), offenders("B", passedOn))
    }
}
