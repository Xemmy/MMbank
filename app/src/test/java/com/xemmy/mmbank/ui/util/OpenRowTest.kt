package com.xemmy.mmbank.ui.util

import androidx.compose.runtime.mutableStateOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class OpenRowTest {
    private data class Row(val id: Long, val name: String)

    private val rent = Row(1, "Rent")
    private val water = Row(2, "Water")

    @Test fun nothingIsOpenUntilARowIsTapped() {
        val open = OpenRow(mutableStateOf(null), mutableStateOf(listOf(rent, water)), Row::id)
        assertNull(open.value)
        open.value = water
        assertSame(water, open.value)
        open.value = null
        assertNull(open.value)
    }

    /** Someone is typing in it: a change that arrives meanwhile must not swap the row under their hands. */
    @Test fun theOpenRowStaysAsItWasTapped() {
        val rows = mutableStateOf(listOf(rent, water))
        val open = OpenRow(mutableStateOf(null), rows, Row::id)
        open.value = rent
        rows.value = listOf(rent.copy(name = "New rent"), water)
        assertEquals("Rent", open.value?.name)
        rows.value = emptyList()
        assertEquals("Rent", open.value?.name)
    }

    /** After Android closed the app only the id is left, and the list is read a moment later. */
    @Test fun aRestoredIdFindsItsRowOnceTheListIsRead() {
        val rows = mutableStateOf(emptyList<Row>())
        val open = OpenRow(mutableStateOf<Any?>(2L), rows, Row::id)
        assertNull(open.value)
        rows.value = listOf(rent, water)
        assertEquals(water, open.value)
    }

    @Test fun aRowThatIsGoneOpensNothing() {
        val open = OpenRow(mutableStateOf<Any?>(9L), mutableStateOf(listOf(rent, water)), Row::id)
        assertNull(open.value)
    }

    @Test fun tappingAnotherRowOpensThatOne() {
        val open = OpenRow(mutableStateOf<Any?>(1L), mutableStateOf(listOf(rent, water)), Row::id)
        open.value = water
        assertSame(water, open.value)
    }
}
