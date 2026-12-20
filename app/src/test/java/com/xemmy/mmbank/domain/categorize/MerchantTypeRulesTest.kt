package com.xemmy.mmbank.domain.categorize

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MerchantTypeRulesTest {

    @Test fun `rules round trip and ignore junk`() {
        val stored = MerchantTypeRules.serializeRules(mapOf(MerchantType.CAFE to 12L, MerchantType.GYM to 7L))
        assertEquals("CAFE=12;GYM=7", stored)
        assertEquals(mapOf(MerchantType.CAFE to 12L, MerchantType.GYM to 7L), MerchantTypeRules.parseRules(stored))
        assertEquals(
            mapOf(MerchantType.CAFE to 3L),
            MerchantTypeRules.parseRules("NOPE=1;CAFE=3;GYM=x;;broken"),
        )
        assertTrue(MerchantTypeRules.parseRules("").isEmpty())
    }

    @Test fun `adding a rule replaces the old one for that type and removing works`() {
        var s = MerchantTypeRules.withRule("", MerchantType.CAFE, 1)
        s = MerchantTypeRules.withRule(s, MerchantType.CAFE, 2)
        s = MerchantTypeRules.withRule(s, MerchantType.GYM, 5)
        assertEquals(mapOf(MerchantType.CAFE to 2L, MerchantType.GYM to 5L), MerchantTypeRules.parseRules(s))
        assertEquals(mapOf(MerchantType.GYM to 5L), MerchantTypeRules.parseRules(MerchantTypeRules.withoutRule(s, MerchantType.CAFE)))
    }

    @Test fun `a rule is offered only after three corrections to the same category`() {
        var c = ""
        repeat(2) { c = MerchantTypeRules.recordCorrection(c, MerchantType.CAFE, 9) }
        assertTrue(MerchantTypeRules.suggestions(c, "", { true }).isEmpty())
        c = MerchantTypeRules.recordCorrection(c, MerchantType.CAFE, 9)
        val s = MerchantTypeRules.suggestions(c, "", { true }).single()
        assertEquals(MerchantType.CAFE, s.type)
        assertEquals(9L, s.categoryId)
        assertEquals(3, s.count)
    }

    @Test fun `corrections to different categories do not add up`() {
        var c = ""
        c = MerchantTypeRules.recordCorrection(c, MerchantType.CAFE, 1)
        c = MerchantTypeRules.recordCorrection(c, MerchantType.CAFE, 2)
        c = MerchantTypeRules.recordCorrection(c, MerchantType.CAFE, 3)
        assertTrue(MerchantTypeRules.suggestions(c, "", { true }).isEmpty())
    }

    @Test fun `no offer when a rule exists or the category is gone`() {
        var c = ""
        repeat(3) { c = MerchantTypeRules.recordCorrection(c, MerchantType.CAFE, 9) }
        assertTrue(MerchantTypeRules.suggestions(c, "CAFE=9", { true }).isEmpty())
        assertTrue(MerchantTypeRules.suggestions(c, "", { false }).isEmpty())
    }

    @Test fun `the most corrected category wins and offers are ordered by count`() {
        var c = ""
        repeat(3) { c = MerchantTypeRules.recordCorrection(c, MerchantType.CAFE, 1) }
        repeat(5) { c = MerchantTypeRules.recordCorrection(c, MerchantType.CAFE, 2) }
        repeat(4) { c = MerchantTypeRules.recordCorrection(c, MerchantType.GYM, 7) }
        val s = MerchantTypeRules.suggestions(c, "", { true })
        assertEquals(listOf(MerchantType.CAFE, MerchantType.GYM), s.map { it.type })
        assertEquals(2L, s[0].categoryId)
    }

    @Test fun `clearing forgets only that type`() {
        var c = ""
        repeat(3) { c = MerchantTypeRules.recordCorrection(c, MerchantType.CAFE, 1) }
        repeat(3) { c = MerchantTypeRules.recordCorrection(c, MerchantType.GYM, 7) }
        c = MerchantTypeRules.clearCorrections(c, MerchantType.CAFE)
        assertEquals(listOf(MerchantType.GYM), MerchantTypeRules.suggestions(c, "", { true }).map { it.type })
    }

    @Test fun `the correction memory stays small`() {
        var c = ""
        MerchantType.values().forEach { t -> (1L..3L).forEach { id -> c = MerchantTypeRules.recordCorrection(c, t, id) } }
        assertTrue(c.split(';').size <= 60)
    }

    @Test fun `labels read as a phrase`() {
        assertEquals("Cafe", MerchantTypeRules.typeLabel(MerchantType.CAFE))
        assertEquals("Fast food", MerchantTypeRules.typeLabel(MerchantType.FAST_FOOD))
    }

    @Test fun `offer and rule wording`() {
        assertEquals(
            "You moved fast food shops to Coffee 3 times. Always file them there?",
            MerchantTypeRules.offerLine(MerchantType.FAST_FOOD, "Coffee", 3),
        )
        assertEquals("Cafe shops → Coffee", MerchantTypeRules.ruleLine(MerchantType.CAFE, "Coffee"))
    }

    @Test fun `detail button is offered for a known shop type in a real category`() {
        val offer = MerchantTypeRules.detailOffer(MerchantType.CAFE, 12L, "Coffee", "")!!
        assertEquals(MerchantType.CAFE, offer.type)
        assertEquals(12L, offer.categoryId)
        assertEquals("Always file cafe shops under Coffee", offer.label)
        assertEquals(
            "Always file fast food shops under Dining",
            MerchantTypeRules.detailOffer(MerchantType.FAST_FOOD, 3L, "Dining", "GYM=7")!!.label,
        )
    }

    @Test fun `detail button is hidden with no type, no category or the same rule already`() {
        assertEquals(null, MerchantTypeRules.detailOffer(null, 12L, "Coffee", ""))
        assertEquals(null, MerchantTypeRules.detailOffer(MerchantType.CAFE, null, "Coffee", ""))
        assertEquals(null, MerchantTypeRules.detailOffer(MerchantType.CAFE, 12L, null, ""))
        assertEquals(null, MerchantTypeRules.detailOffer(MerchantType.CAFE, 12L, "  ", ""))
        assertEquals(null, MerchantTypeRules.detailOffer(MerchantType.CAFE, 12L, "Coffee", "CAFE=12;GYM=7"))
    }

    @Test fun `detail button replaces a rule that points elsewhere`() {
        val offer = MerchantTypeRules.detailOffer(MerchantType.CAFE, 12L, "Coffee", "CAFE=5")!!
        assertEquals("CAFE=12", MerchantTypeRules.withRule("CAFE=5", offer.type, offer.categoryId))
    }
}
