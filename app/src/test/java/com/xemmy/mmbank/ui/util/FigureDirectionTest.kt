package com.xemmy.mmbank.ui.util

import androidx.compose.ui.text.style.TextDirection
import org.junit.Assert.assertEquals
import org.junit.Test

class FigureDirectionTest {
    @Test
    fun `an amount is read left to right in every language`() {
        listOf("-AED 1,250.00", "+8,900 USD", "41%", "—", "••••", "26 mo").forEach {
            assertEquals(it, TextDirection.Ltr, figureDirection(it))
        }
    }

    @Test
    fun `a figure with an Arabic word is read from the right, like the word`() {
        listOf("26 شهرًا", "3 أشهر", "شهران").forEach {
            assertEquals(it, TextDirection.Rtl, figureDirection(it))
        }
    }
}
