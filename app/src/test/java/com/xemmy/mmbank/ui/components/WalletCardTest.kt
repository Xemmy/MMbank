package com.xemmy.mmbank.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import com.xemmy.mmbank.domain.model.AccountType
import com.xemmy.mmbank.ui.theme.colorFromHexOrNull
import com.xemmy.mmbank.ui.theme.contrastRatio
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WalletCardTest {

    @Test
    fun `masks a long account number to its last 4 digits`() {
        assertEquals("•••• 1234", maskedAccountNumber("00981234"))
    }

    @Test
    fun `shorter than 4 digits is shown in full`() {
        assertEquals("•••• 617", maskedAccountNumber("617"))
    }

    @Test
    fun `null account number falls back to a placeholder mask`() {
        assertEquals("•••• ····", maskedAccountNumber(null))
    }

    @Test
    fun `blank account number falls back to a placeholder mask`() {
        assertEquals("•••• ····", maskedAccountNumber("   "))
    }

    @Test
    fun `whitespace around the number is trimmed before masking`() {
        assertEquals("•••• 9012", maskedAccountNumber("  345689012  "))
    }

    @Test
    fun `white text clears AA on every wallet gradient stop`() {
        for (type in AccountType.values()) {
            for (stop in walletGradient(type)) {
                val l = stop.luminance()
                val ratio = 1.05f / (l + 0.05f)
                assertTrue("$type $stop contrast $ratio", ratio >= 4.5f)
            }
        }
    }

    private fun whiteContrast(stop: Color): Float = contrastRatio(Color.White, stop)

    /** CategoryPresets.PRESET_COLORS, the swatches the account form offers. */
    private val swatches = PRESET_COLORS.map { requireNotNull(colorFromHexOrNull(it)).toArgb() }

    @Test
    fun `no accent keeps the account type gradient`() {
        for (type in AccountType.values()) {
            assertEquals(type.name, walletGradient(type), walletGradient(type, null))
        }
    }

    @Test
    fun `white text clears AA on both stops of every swatch accent`() {
        for (argb in swatches) {
            val stops = walletGradient(AccountType.CHECKING, argb)
            assertEquals(2, stops.size)
            stops.forEach { assertTrue("${Integer.toHexString(argb)} $it ${whiteContrast(it)}", whiteContrast(it) >= 4.5f) }
        }
    }

    @Test
    fun `white text clears AA for any accent at all`() {
        val random = Random(42)
        val accents = List(200) { random.nextInt() or 0xFF000000.toInt() } +
            listOf(Color.White.toArgb(), Color(0xFFFFFF00).toArgb(), Color.Black.toArgb())
        for (argb in accents) {
            walletGradient(AccountType.SAVINGS, argb).forEach {
                assertTrue("${Integer.toHexString(argb)} $it", whiteContrast(it) >= 4.5f)
            }
        }
    }

    @Test
    fun `an accent card differs from the type card and runs from light to deep`() {
        for (argb in swatches) {
            val stops = walletGradient(AccountType.CHECKING, argb)
            assertNotEquals(walletGradient(AccountType.CHECKING), stops)
            assertNotEquals(Integer.toHexString(argb), stops[0], stops[1])
            assertTrue(Integer.toHexString(argb), stops[0].luminance() >= stops[1].luminance())
        }
    }

    @Test
    fun `the accent card is the same whatever the account type`() {
        val argb = swatches.first()
        assertEquals(walletGradient(AccountType.CASH, argb), walletGradient(AccountType.LOAN, argb))
    }
}
