package com.xemmy.mmbank.domain.categorize

import com.xemmy.mmbank.domain.model.SpendingCategory
import com.xemmy.mmbank.domain.parser.MerchantCategorizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MerchantDirectoryTest {

    private fun type(merchant: String?, text: String? = null) = MerchantDirectoryMatcher.match(merchant, text)?.type

    @Test fun `no alias is shorter than four letters unless it is exact`() {
        assertEquals(emptyList<String>(), MerchantDirectoryMatcher.shortAliases())
    }

    @Test fun `no alias belongs to two different brands`() {
        val clash = MerchantDirectoryMatcher.allAliasKeys()
            .groupBy({ it.first }, { it.second.name })
            .mapValues { it.value.distinct() }
            .filterValues { it.size > 1 }
        assertEquals(emptyMap<String, List<String>>(), clash)
    }

    @Test fun `the list is big enough to be worth having`() {
        assertTrue("brands: ${MerchantDirectory.brands.size}", MerchantDirectory.brands.size >= 300)
    }

    @Test fun `every brand of the old keyword list is known to the shop list with the same category`() {
        val missing = MerchantCategorizer.curatedBrandTokens
            .filter { it.length >= MerchantCategorizer.MIN_BRAND_LENGTH }
            .mapNotNull { brand ->
                val hit = MerchantDirectoryMatcher.match(brand)
                val keyword = MerchantCategorizer.categorize(brand)
                if (hit == null || hit.category != keyword) "$brand -> ${hit?.type} vs $keyword" else null
            }
        assertEquals(emptyList<String>(), missing)
    }

    @Test fun `bank spellings of a shop still find it`() {
        assertEquals(MerchantType.SUPERMARKET, type("CARREFOUR MOE 1234 DUBAI AE"))
        assertEquals(MerchantType.SUPERMARKET, type("POS PURCHASE CARREFOUR HYPERMARKET DXB"))
        assertEquals(MerchantType.CAFE, type("STARBUCKS 12345 DUBAI MALL"))
        assertEquals(MerchantType.FAST_FOOD, type("MCDONALD'S"))
        assertEquals(MerchantType.FAST_FOOD, type("MC DONALDS - MIRDIF"))
        assertEquals(MerchantType.FAST_FOOD, type("MCDONALDS"))
        assertEquals(MerchantType.FUEL_STATION, type("ADNOC DISTRIBUTION 8821 ABU DHABI"))
        assertEquals(MerchantType.STREAMING, type("NETFLIX.COM"))
        assertEquals(MerchantType.HOME_FURNITURE, type("IKEA AL BARSHA LLC"))
        assertEquals(MerchantType.CAFE, type("%ARABICA"))
        assertEquals(MerchantType.CONVENIENCE, type("7-ELEVEN"))
    }

    @Test fun `a processor prefix is dropped and the seller found`() {
        assertEquals(MerchantType.STREAMING, type("PAYPAL *NETFLIX"))
        assertEquals(MerchantType.APP_STORE, type("GOOGLE *GOOGLE PLAY"))
        assertEquals("paypal", MerchantCleaner.clean("PAYPAL *NETFLIX").paidVia)
        assertNull(MerchantCleaner.clean("GOOGLE PLAY").paidVia)
    }

    @Test fun `Arabic names and letter variants match`() {
        assertEquals(MerchantType.SUPERMARKET, type("كارفور"))
        assertEquals(MerchantType.PHARMACY, type("صيدلية النور"))
        assertEquals(MerchantType.RESTAURANT, type("مطعم الشام"))
        assertEquals(MerchantType.FUEL_STATION, type("أدنوك"))
        assertEquals(MerchantType.HOSPITAL, type("مستشفى دبي"))
    }

    @Test fun `the longest alias wins`() {
        assertEquals(MerchantType.FOOD_DELIVERY, type("NOON FOOD"))
        assertEquals(MerchantType.ONLINE_MARKETPLACE, type("NOON.COM"))
        assertEquals(MerchantType.FOOD_DELIVERY, type("CAREEM FOOD"))
        assertEquals(MerchantType.CONVENIENCE, type("CAREEM QUIK"))
    }

    @Test fun `short brands match only as the whole name`() {
        assertEquals(MerchantType.TELECOM, type("DU"))
        assertEquals(MerchantType.FAST_FOOD, type("KFC"))
        assertEquals(MerchantType.FAST_FOOD, type("KFC UAE"))
        assertNull(type("DU ARENA"))
        assertNull(type("PALACE"))
        assertNull(type("SMART DUBAI"))
        assertNull(type("HALAL BUTCHER"))
        assertNull(type("PRIVATE LIMITED"))
        assertNull(type("EMIRATES"))
        assertNull(type("ACE CONTRACTING"))
    }

    @Test fun `a multi-purpose brand is told apart by the message text`() {
        val ride = MerchantDirectoryMatcher.match("CAREEM", "Purchase of AED 20 at CAREEM")!!
        assertEquals(MerchantType.TAXI_RIDE, ride.type)
        assertEquals(DirectoryConfidence.MEDIUM, ride.confidence)
        val food = MerchantDirectoryMatcher.match("CAREEM", "AED 60 at CAREEM Food order")!!
        assertEquals(MerchantType.FOOD_DELIVERY, food.type)
        assertEquals(DirectoryConfidence.HIGH, food.confidence)
    }

    @Test fun `a known brand is high confidence, a generic word is medium`() {
        assertEquals(DirectoryConfidence.HIGH, MerchantDirectoryMatcher.match("STARBUCKS")!!.confidence)
        val generic = MerchantDirectoryMatcher.match("AL NOOR PHARMACY")!!
        assertEquals(MerchantType.PHARMACY, generic.type)
        assertEquals(DirectoryConfidence.MEDIUM, generic.confidence)
    }

    @Test fun `the brand is read from the merchant, never from the message text`() {
        assertNull(MerchantDirectoryMatcher.match("UNKNOWN TRADING", "Card used at UNKNOWN TRADING, Carrefour points earned"))
    }

    @Test fun `empty and blank merchants do not match`() {
        assertNull(MerchantDirectoryMatcher.match(null))
        assertNull(MerchantDirectoryMatcher.match("   "))
        assertNull(MerchantDirectoryMatcher.match("1234"))
    }

    @Test fun `types without a category of their own are not guessed`() {
        val hit = MerchantDirectoryMatcher.match("GEMS EDUCATION")!!
        assertEquals(MerchantType.EDUCATION, hit.type)
        assertNull(hit.category)
        assertEquals(SpendingCategory.HEALTH, MerchantDirectoryMatcher.match("LIFE PHARMACY")!!.category)
    }

    @Test fun `every type maps to a category and a spend kind`() {
        MerchantType.values().forEach { assertNotNull(it.name, it.category); assertNotNull(it.name, it.kind) }
        assertEquals("Fuel station", MerchantType.FUEL_STATION.label)
        assertEquals("From the shop list: Cafe", MerchantDirectoryMatcher.match("STARBUCKS")!!.explanation)
    }

    @Test fun `the cleaner strips noise from both ends`() {
        assertEquals("carrefour", MerchantCleaner.clean("CARREFOUR MOE 1234 DUBAI AE").tokens.take(1).joinToString(" "))
        assertEquals("starbucks", MerchantCleaner.clean("Starbucks L.L.C").text)
        assertEquals("netflix", MerchantCleaner.clean("PAYPAL *NETFLIX").text)
        assertEquals("kfc", MerchantCleaner.clean("POS KFC DXB").text)
        assertEquals("", MerchantCleaner.clean(null).text)
        assertEquals("dubai", MerchantCleaner.clean("DUBAI").text) // never stripped to nothing
    }

    @Test fun `the cleaner folds Arabic letters and digits`() {
        assertEquals(MerchantCleaner.tokenize("أدنوك"), MerchantCleaner.tokenize("ادنوك"))
        assertEquals(MerchantCleaner.tokenize("صيدلية"), MerchantCleaner.tokenize("صيدليه"))
        assertEquals(listOf("shop"), MerchantCleaner.tokenize("SHOP ١٢٣"))
    }
}
