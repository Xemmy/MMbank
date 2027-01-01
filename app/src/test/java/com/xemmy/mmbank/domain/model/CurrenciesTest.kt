package com.xemmy.mmbank.domain.model

import java.math.BigDecimal
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CurrenciesTest {

    private val arabic = Locale.forLanguageTag("ar")
    private val english = Currencies.catalogue(Locale.US)

    private fun find(query: String, mine: List<String> = emptyList(), catalogue: List<Currencies.Entry> = english) =
        Currencies.search(catalogue, mine, query).map { it.code }

    @Test
    fun `a code is three to five capital letters`() {
        listOf("AED", "USDT", "MATIC").forEach { assertTrue(it, Currencies.isCode(it)) }
        listOf("", "AE", "aed", "A3D", "AED ", "ABCDEF", "دره").forEach { assertFalse(it, Currencies.isCode(it)) }
    }

    @Test
    fun `a typed code is tidied, anything else is refused`() {
        assertEquals("USDT", Currencies.codeIn("  usdt "))
        assertNull(Currencies.codeIn("AE"))
        assertNull(Currencies.codeIn("12"))
        assertNull(Currencies.codeIn(""))
    }

    @Test
    fun `every currency offered has a name in both languages and is there once`() {
        listOf(Locale.US, arabic).forEach { locale ->
            val catalogue = Currencies.catalogue(locale)
            assertEquals(catalogue.size, catalogue.map { it.code }.distinct().size)
            catalogue.forEach { assertNotNull("${it.code} in $locale", it.name) }
        }
        (Currencies.MONEY + Currencies.CRYPTO).forEach { assertTrue(it, Currencies.isCode(it)) }
    }

    @Test
    fun `a code nobody knows has no name`() {
        assertNull(Currencies.name("ADE", Locale.US))
        assertNull(Currencies.name("", Locale.US))
    }

    @Test
    fun `the user's own currencies come first, then the usual ones, then the rest`() {
        val groups = Currencies.groups(Currencies.catalogue(Locale.US, also = listOf("BGN")), mine = listOf("EUR", "BGN", "EUR"))
        assertEquals(listOf(Currencies.Group.YOURS, Currencies.Group.COMMON, Currencies.Group.ALL), groups.map { it.first })
        assertEquals(listOf("EUR", "BGN"), groups[0].second.map { it.code })
        assertEquals(listOf("AED", "USD", "GBP", "SAR", "INR", "EGP", "TRY"), groups[1].second.map { it.code })
        val all = groups.flatMap { it.second }.map { it.code }
        assertEquals("nothing twice", all.distinct(), all)
    }

    @Test
    fun `no heading of the list shares its key with a currency, although ALL is one`() {
        val groups = Currencies.groups(english, mine = listOf("EUR"))
        val keys = groups.flatMap { (group, entries) -> listOf(group.listKey) + entries.map { it.code } }
        assertTrue("ALL" in keys)
        assertEquals("a list that has one key twice closes the app", keys.distinct(), keys)
    }

    @Test
    fun `with nothing in use there is no group of the user's own`() {
        assertEquals(listOf(Currencies.Group.COMMON, Currencies.Group.ALL), Currencies.groups(english, emptyList()).map { it.first })
    }

    @Test
    fun `a currency is found by code, name, country or sign`() {
        assertEquals("THB", find("thb").first())
        assertEquals("THB", find("thailand").first())
        assertEquals("AED", find("dirham").first())
        assertEquals("AED", find("dhs").single())
        assertEquals("EUR", find("€").single())
        assertEquals("USDT", find("tether").single())
        assertTrue("PHP" in find("peso"))
        assertEquals("the exact code before names that only start like it", "INR", find("INR").first())
    }

    @Test
    fun `every word has to match, and accents don't matter`() {
        assertEquals(listOf("SAR"), find("saudi riyal"))
        assertTrue("CRC" in find("colon"))
        assertTrue(find("saudi peso").isEmpty())
        assertTrue(find("   ").isEmpty())
    }

    @Test
    fun `it is found in Arabic too, whatever the app's language`() {
        listOf(english, Currencies.catalogue(arabic)).forEach { catalogue ->
            assertEquals("SAR", find("السعودية", catalogue = catalogue).first())
            assertEquals("AED", find("الإمارات", catalogue = catalogue).first())
            assertEquals("AED", find("امارات", catalogue = catalogue).first())
        }
    }

    @Test
    fun `the user's own currency wins between equal matches`() {
        assertTrue(find("dollar").indexOf("AUD") < find("dollar").indexOf("USD"))
        assertEquals("USD", find("dollar", mine = listOf("USD")).first())
    }

    @Test
    fun `a code the list doesn't have can be used as it is`() {
        fun offered(query: String) = Currencies.unlisted(english, Currencies.search(english, emptyList(), query), query)
        assertEquals("an old currency", "BGN", offered("bgn"))
        assertEquals("a coin of the user's", "SHIB", offered("shib"))
        assertNull("already in the list", offered("AED"))
        assertNull("a word that finds something", offered("euro"))
        assertNull("not a code", offered("zz"))
    }

    @Test
    fun `an amount keeps the decimals its currency has`() {
        fun kept(amount: String, code: String) = Currencies.rounded(BigDecimal(amount), code).toPlainString()
        assertEquals("10.26", kept("10.255", "AED"))
        assertEquals("10.255", kept("10.255", "KWD"))
        assertEquals("0.005", kept("0.005", "OMR"))
        assertEquals("0.00012345", kept("0.00012345", "BTC"))
        // Yen have no cents, but a message that prints them isn't cut short either.
        assertEquals("1500.50", kept("1500.5", "JPY"))
        assertEquals("a code nobody knows", "3.13", kept("3.125", "ZZZZ"))
    }
}
