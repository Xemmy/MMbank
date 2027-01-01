package com.xemmy.mmbank.ui.screens.subscriptions

import androidx.compose.runtime.saveable.SaverScope
import com.xemmy.mmbank.domain.intelligence.ChargeFilter
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class ChargeSearchSaverTest {
    private fun restored(search: ChargeSearch): ChargeSearch {
        val kept = with(ChargeSearch.Saver) { SaverScope { true }.save(search) }!!
        return ChargeSearch.Saver.restore(kept)!!
    }

    @Test fun aSearchComesBackAsItWasLeft() {
        val search = ChargeSearch().apply {
            query = "netflix 56"
            preset = ChargeFilter.Preset.THIS_YEAR
            custom = true
            from = LocalDate.of(2026, 1, 1)
            to = LocalDate.of(2026, 12, 23)
        }
        val back = restored(search)
        assertEquals("netflix 56", back.query)
        assertEquals(ChargeFilter.Preset.THIS_YEAR, back.preset)
        assertEquals(true, back.custom)
        assertEquals(LocalDate.of(2026, 1, 1), back.from)
        assertEquals(LocalDate.of(2026, 12, 23), back.to)
    }

    @Test fun anUntouchedSearchStaysEmpty() {
        val back = restored(ChargeSearch())
        assertEquals("", back.query)
        assertEquals(ChargeFilter.Preset.ALL, back.preset)
        assertEquals(null, back.from)
        assertEquals(null, back.to)
    }
}
