package com.xemmy.mmbank.domain.categorize

import com.xemmy.mmbank.domain.model.Category
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.domain.model.TransactionSource
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiCategoryFallbackTest {

    private val zone = ZoneOffset.UTC
    private val now = 1_800_000_000_000L
    private val day = 24L * 60 * 60 * 1000
    private val categories = listOf(
        Category(id = 1, name = "Groceries", icon = "g", colorHex = "#111111"),
        Category(id = 3, name = "Dining", icon = "d", colorHex = "#333333"),
    )

    private fun millis(y: Int, m: Int, d: Int) = LocalDate.of(y, m, d).atStartOfDay(zone).toInstant().toEpochMilli()

    private fun tx(
        id: Long,
        merchant: String?,
        date: Long = millis(2026, 12, 5),
        categoryId: Long? = null,
        demo: Boolean = false,
        pending: Boolean = false,
        raw: String? = null,
    ) = Transaction(
        id = id,
        amount = BigDecimal("250.00"),
        currencyCode = "AED",
        direction = TransactionDirection.DEBIT,
        merchant = merchant,
        source = TransactionSource.SMS,
        rawMessage = raw,
        timestampMillis = date,
        kind = TransactionKind.SPEND,
        isDemo = demo,
        categoryId = categoryId,
        needsCategoryApproval = pending,
    )

    private fun asks(
        rows: List<Transaction>,
        splitIds: Set<Long> = emptySet(),
        closed: Set<String> = emptySet(),
        asked: Map<String, Long> = emptyMap(),
        limit: Int = AiCategoryFallback.BATCH_SIZE,
        cats: List<Category> = categories,
    ) = AiCategoryFallback.pickAsks(rows, cats, splitIds, closed, zone, asked, now, limit)

    // ---- who is asked ----

    @Test fun unknownShopIsAskedAndOneTheShopListKnowsIsNot() {
        val result = asks(listOf(tx(1, "ZORBAXO"), tx(2, "CARREFOUR")))
        assertEquals(listOf("zorbaxo"), result.map { it.key })
    }

    @Test fun sameShopSpelledDifferentlyIsOneAskWithItsRowCount() {
        val result = asks(listOf(tx(1, "ZORBAXO 4455"), tx(2, "Zorbaxo LLC"), tx(3, "ZORBAXO 4455")))
        assertEquals(1, result.size)
        assertEquals(3, result[0].rows)
        assertEquals(setOf("ZORBAXO 4455", "Zorbaxo LLC"), result[0].merchants.toSet())
    }

    @Test fun shopWhoseCategoryTheUserDoesNotHaveCountsAsOfflineFailure() {
        val result = asks(listOf(tx(1, "CARREFOUR")), cats = listOf(categories[1]))
        assertEquals(listOf("carrefour"), result.map { it.key })
    }

    @Test fun rowsWithARuleOrWaitingSuggestionOrDemoAreNeverAsked() {
        val result = asks(
            listOf(
                tx(1, "ZORBAXO", categoryId = 3),
                tx(2, "QUIMBLE", pending = true),
                tx(3, "FLORPIX", demo = true),
                tx(4, null),
            ),
        )
        assertTrue(result.isEmpty())
    }

    @Test fun splitsClosedMonthsAndPayLaterProvidersAreSkipped() {
        val result = asks(
            listOf(
                tx(1, "ZORBAXO"),
                tx(2, "QUIMBLE", date = millis(2026, 10, 3)),
                tx(3, "TABBY"),
                tx(4, "FLORPIX"),
            ),
            splitIds = setOf(1L),
            closed = setOf("2026-10"),
        )
        assertEquals(listOf("florpix"), result.map { it.key })
    }

    @Test fun shopAskedWithinThirtyDaysIsSkippedAndAnOlderAskIsNot() {
        val rows = listOf(tx(1, "ZORBAXO"), tx(2, "QUIMBLE"))
        val asked = mapOf("zorbaxo" to now - 29 * day, "quimble" to now - 31 * day)
        assertEquals(listOf("quimble"), asks(rows, asked = asked).map { it.key })
    }

    @Test fun biggestShopsFirstAndCappedAtTheBatchSize() {
        val rows = listOf(tx(1, "AAAAAA"), tx(2, "BBBBBB"), tx(3, "BBBBBB"), tx(4, "CCCCCC"))
        assertEquals(listOf("bbbbbb", "aaaaaa"), asks(rows, limit = 2).map { it.key })
        val many = (1L..30L).map { tx(it, "SHOPX" + ('a' + (it % 26).toInt()) + ('a' + (it / 26).toInt()) + "QQ") }
        assertEquals(20, asks(many).size)
    }

    @Test fun digitOnlyNameHasNoKey() {
        assertEquals(null, AiCategoryFallback.askKey("4455 1234"))
        assertTrue(asks(listOf(tx(1, "4455 1234"))).isEmpty())
    }

    // ---- what is sent ----

    @Test fun promptHasOnlyCleanedNamesAndTheTypeListNeverTheMessage() {
        val rows = listOf(tx(1, "ZORBAXO 4455 DUBAI AE", raw = "Purchase of AED 250.00 at ZORBAXO 4455 card ending 1234"))
        val prompt = AiCategoryFallback.buildPrompt(asks(rows))
        assertTrue(prompt.contains("1. zorbaxo"))
        assertFalse(prompt.contains("250"))
        assertFalse(prompt.contains("4455"))
        assertFalse(prompt.contains("1234"))
        assertFalse(prompt.contains("Purchase"))
        assertTrue(prompt.contains("CAFE"))
        assertTrue(prompt.contains("unknown"))
    }

    @Test fun aiIsNeverOfferedTransferOrAtmTypes() {
        val prompt = AiCategoryFallback.buildPrompt(asks(listOf(tx(1, "ZORBAXO"))))
        assertFalse(prompt.contains("ATM"))
        assertFalse(prompt.contains("MONEY_TRANSFER"))
        assertFalse(prompt.contains("EDUCATION")) // maps to Other: no category of its own yet
    }

    // ---- what comes back ----

    @Test fun answerIsReadByNumber() {
        val parsed = AiCategoryFallback.parseAnswer("""{"1": "CAFE", "2": "unknown", "3": "supermarket"}""", 3)
        assertEquals(mapOf(0 to MerchantType.CAFE, 2 to MerchantType.SUPERMARKET), parsed)
    }

    @Test fun answerSurvivesFencesChatterAndLooseSpelling() {
        val raw = "Sure!\n```json\n{\"1.\": \"fast food\", \"2\": \"Fuel-Station\"}\n```\nDone."
        val parsed = AiCategoryFallback.parseAnswer(raw, 2)
        assertEquals(mapOf(0 to MerchantType.FAST_FOOD, 1 to MerchantType.FUEL_STATION), parsed)
    }

    @Test fun inventedTypesBadNumbersAndNonTypesCountAsUnknown() {
        val raw = """{"1": "BOUTIQUE_HOTEL_SPA", "2": "ATM", "3": "CAFE", "0": "CAFE", "4": "CAFE", "x": "CAFE", "5": null}"""
        assertEquals(mapOf(2 to MerchantType.CAFE), AiCategoryFallback.parseAnswer(raw, 3))
    }

    @Test fun brokenOrEmptyAnswerGivesNothing() {
        assertTrue(AiCategoryFallback.parseAnswer("", 2).isEmpty())
        assertTrue(AiCategoryFallback.parseAnswer("no idea", 2).isEmpty())
        assertTrue(AiCategoryFallback.parseAnswer("{\"1\": ", 2).isEmpty())
        assertTrue(AiCategoryFallback.parseAnswer("[1,2]", 2).isEmpty())
    }

    @Test fun suggestionsLandOnTheUsersOwnCategoriesAndDropMissingOnes() {
        val ask = asks(listOf(tx(1, "AZORBAXO"), tx(2, "QUIMBLE")))
        val answer = mapOf(0 to MerchantType.SUPERMARKET, 1 to MerchantType.CAR_SERVICE)
        val out = AiCategoryFallback.suggestions(ask, answer, categories)
        // Transport is not among the user's categories here: that answer is dropped.
        assertEquals(1, out.size)
        assertEquals("Groceries", out[0].category.name)
        assertEquals(MerchantType.SUPERMARKET, out[0].type)
        assertEquals(listOf("AZORBAXO"), out[0].merchants)
    }

    @Test fun answerForAnIndexThatWasNotAskedIsIgnored() {
        val ask = asks(listOf(tx(1, "ZORBAXO")))
        assertTrue(AiCategoryFallback.suggestions(ask, mapOf(5 to MerchantType.CAFE), categories).isEmpty())
    }

    // ---- the asked memory ----

    @Test fun askedMemoryRoundTripsAsText() {
        val m = mapOf("zorbaxo" to 5L, "the shop" to 9L)
        assertEquals(m, AiCategoryFallback.decode(AiCategoryFallback.encode(m)))
        assertTrue(AiCategoryFallback.decode("").isEmpty())
        assertEquals(mapOf("ok" to 3L), AiCategoryFallback.decode("garbage\nok\t3\nbad\tx"))
    }

    @Test fun rememberDropsExpiredKeepsFreshAndCapsTheSize() {
        val old = mapOf("stale" to now - 40 * day, "fresh" to now - 2 * day)
        val next = AiCategoryFallback.remember(old, listOf("new"), now)
        assertEquals(setOf("fresh", "new"), next.keys)
        val big = (1..AiCategoryFallback.MAX_REMEMBERED + 50).associate { "k$it" to now - it.toLong() }
        assertEquals(AiCategoryFallback.MAX_REMEMBERED, AiCategoryFallback.remember(big, emptyList(), now).size)
    }

    @Test fun recentlyAskedHonoursThirtyDays() {
        assertTrue(AiCategoryFallback.recentlyAsked(mapOf("a" to now - 29 * day), "a", now))
        assertFalse(AiCategoryFallback.recentlyAsked(mapOf("a" to now - 30 * day), "a", now))
        assertFalse(AiCategoryFallback.recentlyAsked(emptyMap(), "a", now))
    }
}
