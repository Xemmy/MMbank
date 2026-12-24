package com.xemmy.mmbank.ui.util

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TopPinnedListTest {

    private val loading = listOf<Any?>(false, false, false)
    private val setupArrived = listOf<Any?>(true, true, false)

    @Test fun `a card arriving above the first one keeps the list at the top`() {
        assertTrue(keepAtTop(loading, setupArrived, firstIndex = 0, firstOffset = 0))
    }

    @Test fun `a card leaving keeps the list at the top too`() {
        assertTrue(keepAtTop(setupArrived, loading, firstIndex = 0, firstOffset = 0))
    }

    @Test fun `nothing moves once the user has scrolled`() {
        assertFalse(keepAtTop(loading, setupArrived, firstIndex = 0, firstOffset = 1))
        assertFalse(keepAtTop(loading, setupArrived, firstIndex = 3, firstOffset = 0))
    }

    @Test fun `the first show and an unchanged set do nothing`() {
        assertFalse(keepAtTop(null, loading, firstIndex = 0, firstOffset = 0))
        assertFalse(keepAtTop(loading, loading.toList(), firstIndex = 0, firstOffset = 0))
    }

    /** A state read through `by` reaches the list a moment before the pin, which then finds it scrolled. */
    private fun readThroughADelegate(source: String): List<String> =
        Regex("""\n {4}val (\w+) by \w+\.\w+\.collectAsState\w*\(""").findAll(source).map { it.groupValues[1] }.toList()

    @Test fun `a screen that keeps its list at the top gives it plain values`() {
        val root = listOf("src/main/java/com/xemmy/mmbank/ui", "app/src/main/java/com/xemmy/mmbank/ui").map(::File).first { it.isDirectory }
        val pinned = root.walkTopDown()
            .filter { it.extension == "kt" && it.name != "TopPinnedList.kt" && "rememberTopPinnedListState(" in it.readText() }
            .toList()
        assertTrue(pinned.size >= 8)
        val wrong = pinned.flatMap { file -> readThroughADelegate(file.readText()).map { "${file.nameWithoutExtension}.$it" } }
        assertEquals(emptyList<String>(), wrong)
    }

    @Test fun `the check sees a delegate`() {
        val screen = "\n    val state by viewModel.uiState.collectAsStateWithLifecycle()\n    val hidden = viewModel.hidden.collectAsStateWithLifecycle().value\n"
        assertEquals(listOf("state"), readThroughADelegate(screen))
    }
}
