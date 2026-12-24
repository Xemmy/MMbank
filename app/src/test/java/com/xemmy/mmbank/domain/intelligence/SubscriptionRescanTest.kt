package com.xemmy.mmbank.domain.intelligence

import com.xemmy.mmbank.domain.model.Subscription
import com.xemmy.mmbank.domain.model.SubscriptionCadence
import com.xemmy.mmbank.domain.model.SubscriptionLink
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionSource
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SubscriptionRescanTest {
    private val utc = ZoneOffset.UTC

    private fun millis(date: LocalDate) = date.atTime(12, 0).atZone(utc).toInstant().toEpochMilli()

    private fun tx(id: Long, merchant: String, date: LocalDate, amount: String = "50.00") = Transaction(
        id = id, amount = BigDecimal(amount), currencyCode = "AED", direction = TransactionDirection.DEBIT,
        merchant = merchant, source = TransactionSource.SMS, timestampMillis = millis(date),
    )

    private fun row(
        id: Long,
        merchant: String,
        amount: String = "50.00",
        manual: Boolean = true,
        dismissed: Boolean = false,
        lastSeen: Long = 0,
        nextDue: Long = millis(LocalDate.of(2026, 12, 1)),
    ) = Subscription(
        id = id, merchant = merchant, averageAmount = BigDecimal(amount), currencyCode = "AED",
        cadence = SubscriptionCadence.MONTHLY, nextDueDateMillis = nextDue, lastSeenMillis = lastSeen,
        occurrenceCount = 0, dismissed = dismissed, isManual = manual,
        merchantKey = SubscriptionRescan.keyOf(merchant),
    )

    private val now = millis(LocalDate.of(2026, 4, 15))

    private fun plan(stored: List<Subscription>, links: List<SubscriptionLink>, ledger: List<Transaction>) =
        SubscriptionRescan.plan(stored, links, ledger, now, utc)

    @Test fun `identical twins at one merchant each keep their own charges and both survive`() {
        val gym1 = row(1, "Gym")
        val gym2 = row(2, "Gym")
        val months = listOf(1, 2, 3)
        val first = months.map { tx(it.toLong(), "Gym", LocalDate.of(2026, it, 1)) }
        val second = months.map { tx(10L + it, "Gym", LocalDate.of(2026, it, 2)) }
        val links = first.map { SubscriptionLink(it.id, 1) } + second.map { SubscriptionLink(it.id, 2) }

        val result = plan(listOf(gym1, gym2), links, first + second)

        assertTrue("neither twin is deleted", result.deleteIds.isEmpty())
        assertEquals("nothing new is detected from charges both rows already own", 0, result.created)
        val byId = result.upserts.associateBy { it.id }
        assertEquals(3, byId.getValue(1).occurrenceCount)
        assertEquals(3, byId.getValue(2).occurrenceCount)
        assertEquals(millis(LocalDate.of(2026, 3, 1)), byId.getValue(1).lastSeenMillis)
        assertEquals(millis(LocalDate.of(2026, 3, 2)), byId.getValue(2).lastSeenMillis)
        assertEquals(LocalDate.of(2026, 4, 1).atTime(12, 0).atZone(utc).toInstant().toEpochMilli(), byId.getValue(1).nextDueDateMillis)
    }

    @Test fun `a new charge is not guessed onto either of two identical twins`() {
        val links = listOf(SubscriptionLink(1, 1), SubscriptionLink(2, 2))
        val ledger = listOf(
            tx(1, "Gym", LocalDate.of(2026, 1, 1)),
            tx(2, "Gym", LocalDate.of(2026, 1, 2)),
            tx(3, "Gym", LocalDate.of(2026, 2, 1)),
        )
        val result = plan(listOf(row(1, "Gym"), row(2, "Gym")), links, ledger)
        assertTrue(result.newLinks.isEmpty())
    }

    @Test fun `a newer charge joins the only user-owned row it fits`() {
        val ledger = listOf(
            tx(1, "Gym", LocalDate.of(2026, 1, 1)),
            tx(2, "Gym", LocalDate.of(2026, 2, 1), amount = "51.00"),
        )
        val result = plan(listOf(row(1, "Gym")), listOf(SubscriptionLink(1, 1)), ledger)
        assertEquals(listOf(SubscriptionLink(2, 1)), result.newLinks)
        assertEquals(2, result.upserts.single { it.id == 1L }.occurrenceCount)
    }

    @Test fun `a charge older than the row's latest is not re-attached after an unlink`() {
        val ledger = listOf(
            tx(1, "Gym", LocalDate.of(2026, 1, 1)),
            tx(2, "Gym", LocalDate.of(2026, 3, 1)),
        )
        // Charge 1 was unlinked by hand; the row still owns the newer charge 2.
        val result = plan(listOf(row(1, "Gym")), listOf(SubscriptionLink(2, 1)), ledger)
        assertTrue(result.newLinks.isEmpty())
    }

    @Test fun `older unlinked charges of a tracked row do not spawn a duplicate detected row`() {
        val ledger = listOf(
            tx(1, "Netflix", LocalDate.of(2026, 1, 1), amount = "39.99"),
            tx(2, "Netflix", LocalDate.of(2026, 2, 1), amount = "39.99"),
            tx(3, "Netflix", LocalDate.of(2026, 3, 1), amount = "39.99"),
            tx(4, "Netflix", LocalDate.of(2026, 4, 1), amount = "39.99"),
        )
        val tracked = row(1, "Netflix", amount = "39.99")
        val result = plan(listOf(tracked), listOf(SubscriptionLink(4, 1)), ledger)
        assertEquals(0, result.created)
        assertTrue(result.upserts.none { it.id == 0L })
    }

    @Test fun `a stale detected row is removed but a dismissed one is kept`() {
        val stale = row(1, "Old Gym", manual = false)
        val dismissed = row(2, "Old Spotify", manual = false, dismissed = true)
        val result = plan(listOf(stale, dismissed), emptyList(), emptyList())
        assertEquals(listOf(1L), result.deleteIds)
        assertEquals(1, result.removed)
    }

    @Test fun `a hand-added row is never removed even with no charges`() {
        val result = plan(listOf(row(1, "Gym")), emptyList(), emptyList())
        assertTrue(result.deleteIds.isEmpty())
    }

    @Test fun `a re-detected row keeps its id and dismissed flag when the bank changes the spelling`() {
        val stored = row(5, "Netflix", amount = "39.99", manual = false, dismissed = true)
        val ledger = listOf(
            tx(1, "NETFLIX", LocalDate.of(2026, 2, 1), amount = "39.99"),
            tx(2, "NETFLIX", LocalDate.of(2026, 3, 1), amount = "39.99"),
            tx(3, "NETFLIX", LocalDate.of(2026, 4, 1), amount = "39.99"),
        )
        val result = plan(listOf(stored), emptyList(), ledger)
        val kept = result.upserts.single()
        assertEquals(5L, kept.id)
        assertTrue(kept.dismissed)
        assertEquals("NETFLIX", kept.merchant)
        assertEquals(0, result.created)
        assertTrue(result.deleteIds.isEmpty())
    }

    @Test fun `a brand new series is created with a brand key`() {
        val ledger = listOf(
            tx(1, "Spotify", LocalDate.of(2026, 2, 1), amount = "19.99"),
            tx(2, "Spotify", LocalDate.of(2026, 3, 1), amount = "19.99"),
            tx(3, "Spotify", LocalDate.of(2026, 4, 1), amount = "19.99"),
        )
        val result = plan(emptyList(), emptyList(), ledger)
        assertEquals(1, result.created)
        val made = result.upserts.single()
        assertEquals(0L, made.id)
        assertEquals(SubscriptionRescan.keyOf("Spotify"), made.merchantKey)
        assertFalse(made.isManual)
    }

    @Test fun `linking a charge to a detected row makes it user-owned so it survives`() {
        val detected = row(1, "Apple", manual = false)
        val result = plan(listOf(detected), listOf(SubscriptionLink(1, 1)), listOf(tx(1, "Apple", LocalDate.of(2026, 3, 1))))
        assertTrue(result.deleteIds.isEmpty())
        assertTrue(result.upserts.single { it.id == 1L }.isManual)
    }

    @Test fun `a linked charge counts only for its own row, whatever merchant text it has`() {
        val result = plan(
            listOf(row(1, "Apple")),
            listOf(SubscriptionLink(1, 1)),
            listOf(tx(1, "APPLE.COM/BILL", LocalDate.of(2026, 3, 5))),
        )
        val updated = result.upserts.single { it.id == 1L }
        assertEquals(1, updated.occurrenceCount)
        assertEquals(millis(LocalDate.of(2026, 3, 5)), updated.lastSeenMillis)
    }

    @Test fun `a link to a row that no longer exists is ignored`() {
        val result = plan(listOf(row(1, "Gym")), listOf(SubscriptionLink(9, 999)), listOf(tx(9, "Gym", LocalDate.of(2026, 3, 1))))
        assertTrue(result.deleteIds.isEmpty())
    }

    @Test fun `a typed date with no charges rolls forward once it has passed`() {
        val past = row(1, "Gym", nextDue = millis(LocalDate.of(2026, 1, 10)))
        val result = plan(listOf(past), emptyList(), emptyList())
        assertEquals(millis(LocalDate.of(2026, 5, 10)), result.upserts.single().nextDueDateMillis)
    }

    @Test fun `a typed future date is left alone`() {
        val future = row(1, "Gym", nextDue = millis(LocalDate.of(2026, 6, 1)))
        val result = plan(listOf(future), emptyList(), emptyList())
        assertTrue("an unchanged row is not rewritten", result.upserts.isEmpty())
        assertEquals(0, result.updated)
    }

    @Test fun `rollForward steps by the cadence`() {
        val weekly = SubscriptionRescan.rollForward(millis(LocalDate.of(2026, 4, 1)), SubscriptionCadence.WEEKLY, now, utc)
        assertEquals(millis(LocalDate.of(2026, 4, 15)), weekly)
        assertEquals(0L, SubscriptionRescan.rollForward(0L, SubscriptionCadence.MONTHLY, now, utc))
    }

    @Test fun `an anchored month-end day survives short months`() {
        fun roll(due: LocalDate, at: LocalDate, anchor: Int) =
            SubscriptionRescan.rollForward(millis(due), SubscriptionCadence.MONTHLY, millis(at), utc, anchor)
        // Jan 31 -> Feb 28 (persisted) -> Mar 31, not Mar 28.
        assertEquals(millis(LocalDate.of(2026, 2, 28)), roll(LocalDate.of(2026, 1, 31), LocalDate.of(2026, 2, 1), 31))
        assertEquals(millis(LocalDate.of(2026, 3, 31)), roll(LocalDate.of(2026, 2, 28), LocalDate.of(2026, 3, 1), 31))
        assertEquals(millis(LocalDate.of(2026, 4, 30)), roll(LocalDate.of(2026, 3, 31), LocalDate.of(2026, 4, 1), 31))
        // Without an anchor the old behaviour (drift) is unchanged.
        assertEquals(millis(LocalDate.of(2026, 3, 28)), roll(LocalDate.of(2026, 2, 28), LocalDate.of(2026, 3, 1), 0))
    }

    @Test fun `a cancelled series still in the ledger is removed, a dismissed one is kept`() {
        // Last charge 1 Oct 2025: due 1 Nov, one more cycle 1 Dec, long past on 15 Apr 2026.
        val ledger = listOf(
            tx(1, "Spotify", LocalDate.of(2025, 8, 1), amount = "19.99"),
            tx(2, "Spotify", LocalDate.of(2025, 9, 1), amount = "19.99"),
            tx(3, "Spotify", LocalDate.of(2025, 10, 1), amount = "19.99"),
        )
        val stored = row(5, "Spotify", amount = "19.99", manual = false)
        val result = plan(listOf(stored), emptyList(), ledger)
        assertEquals(listOf(5L), result.deleteIds)
        assertTrue(result.upserts.isEmpty())
        assertEquals(0, result.created)

        val dismissed = plan(listOf(stored.copy(dismissed = true)), emptyList(), ledger)
        assertTrue(dismissed.deleteIds.isEmpty())
        assertTrue(dismissed.upserts.isEmpty())
    }

    @Test fun `a series that missed one recent cycle survives`() {
        // Due 20 Mar, not charged; one more cycle is 20 Apr, still ahead of 15 Apr.
        val ledger = listOf(
            tx(1, "Spotify", LocalDate.of(2025, 12, 20), amount = "19.99"),
            tx(2, "Spotify", LocalDate.of(2026, 1, 20), amount = "19.99"),
            tx(3, "Spotify", LocalDate.of(2026, 2, 20), amount = "19.99"),
        )
        val result = plan(listOf(row(5, "Spotify", amount = "19.99", manual = false)), emptyList(), ledger)
        assertTrue(result.deleteIds.isEmpty())
        val kept = result.upserts.single()
        assertEquals(5L, kept.id)
        assertEquals(millis(LocalDate.of(2026, 3, 20)), kept.nextDueDateMillis)
    }

    @Test fun `two price changes leave one row at today's price`() {
        // 1 Apr 2025 .. 1 Apr 2026: 5 x 39.99, 5 x 45.00, 3 x 56.00.
        val amounts = List(5) { "39.99" } + List(5) { "45.00" } + List(3) { "56.00" }
        val ledger = amounts.mapIndexed { i, amount ->
            tx(i + 1L, "Netflix", LocalDate.of(2025, 4, 1).plusMonths(i.toLong()), amount)
        }
        val made = plan(emptyList(), emptyList(), ledger).upserts.single()
        assertEquals(BigDecimal("56.00"), made.averageAmount)
        assertEquals(BigDecimal("45.00"), made.previousAmount)
        assertEquals(13, made.occurrenceCount)
    }

    private val risenNetflix = listOf(
        tx(1, "Netflix", LocalDate.of(2025, 12, 1), amount = "39.99"),
        tx(2, "Netflix", LocalDate.of(2026, 1, 1), amount = "39.99"),
        tx(3, "Netflix", LocalDate.of(2026, 2, 1), amount = "45.99"),
        tx(4, "Netflix", LocalDate.of(2026, 3, 1), amount = "45.99"),
        tx(5, "Netflix", LocalDate.of(2026, 4, 1), amount = "45.99"),
    )

    @Test fun `a price rise on an owned row updates it and clears the duplicate`() {
        val owned = row(1, "Netflix", amount = "39.99")
        val duplicate = row(9, "Netflix", amount = "45.99", manual = false)
        val links = listOf(SubscriptionLink(1, 1), SubscriptionLink(2, 1))

        val result = plan(listOf(owned, duplicate), links, risenNetflix)

        assertEquals(listOf(3L, 4L, 5L).map { SubscriptionLink(it, 1) }, result.newLinks)
        assertEquals(0, result.created)
        assertEquals(listOf(9L), result.deleteIds)
        val next = result.upserts.single()
        assertEquals(1L, next.id)
        assertEquals(BigDecimal("45.99"), next.averageAmount)
        assertEquals(BigDecimal("39.99"), next.previousAmount)
        assertEquals(5, next.occurrenceCount)
        assertEquals(millis(LocalDate.of(2026, 5, 1)), next.nextDueDateMillis)

        // The next rescan has nothing left to change.
        val again = plan(listOf(next), links + result.newLinks, risenNetflix)
        assertTrue(again.upserts.isEmpty())
        assertTrue(again.newLinks.isEmpty())
    }

    @Test fun `an edited row with no links follows the first charge at a new price`() {
        val ledger = listOf(
            tx(1, "Netflix", LocalDate.of(2026, 1, 1), amount = "39.99"),
            tx(2, "Netflix", LocalDate.of(2026, 2, 1), amount = "39.99"),
            tx(3, "Netflix", LocalDate.of(2026, 3, 1), amount = "39.99"),
            tx(4, "Netflix", LocalDate.of(2026, 4, 1), amount = "45.99"),
        )
        val owned = row(1, "Netflix", amount = "39.99", lastSeen = millis(LocalDate.of(2026, 3, 1)))
        val result = plan(listOf(owned), emptyList(), ledger)
        assertEquals(0, result.created)
        // Only the newer charge joins: an older one may have been detached by hand.
        assertEquals(listOf(SubscriptionLink(4, 1)), result.newLinks)
        val next = result.upserts.single()
        assertEquals(BigDecimal("45.99"), next.averageAmount)
        assertEquals(BigDecimal("39.99"), next.previousAmount)
        assertEquals(millis(LocalDate.of(2026, 5, 1)), next.nextDueDateMillis)

        // The unlinked charges at the old price do not come back as a second row.
        val again = plan(listOf(next), result.newLinks, ledger)
        assertEquals(0, again.created)
        assertTrue(again.upserts.isEmpty())
        assertTrue(again.newLinks.isEmpty())
    }

    @Test fun `a second plan running in parallel still gets its own row`() {
        val mine = (1..4).map { tx(it.toLong(), "Netflix", LocalDate.of(2026, it, 1), amount = "39.99") }
        val other = (1..3).map { tx(10L + it, "Netflix", LocalDate.of(2026, it, 15), amount = "45.99") }
        val result = plan(listOf(row(1, "Netflix", amount = "39.99")), mine.map { SubscriptionLink(it.id, 1) }, mine + other)
        assertEquals(1, result.created)
        assertTrue(result.newLinks.isEmpty())
        assertEquals(BigDecimal("39.99"), result.upserts.single { it.id == 1L }.averageAmount)
    }

    @Test fun `a new price is not guessed onto twins`() {
        val ledger = listOf(
            tx(1, "Gym", LocalDate.of(2026, 1, 1)),
            tx(2, "Gym", LocalDate.of(2026, 1, 2)),
            tx(3, "Gym", LocalDate.of(2026, 2, 1), amount = "60.00"),
            tx(4, "Gym", LocalDate.of(2026, 3, 1), amount = "60.00"),
            tx(5, "Gym", LocalDate.of(2026, 4, 1), amount = "60.00"),
        )
        val result = plan(
            listOf(row(1, "Gym"), row(2, "Gym")),
            listOf(SubscriptionLink(1, 1), SubscriptionLink(2, 2)),
            ledger,
        )
        assertTrue(result.newLinks.isEmpty())
        assertEquals(1, result.created)
    }

    @Test fun `a typed amount that is not the bank's price is never overwritten`() {
        // The user tracks their half (20.00) of a 39.99 plan.
        val links = listOf(SubscriptionLink(1, 1), SubscriptionLink(2, 1))
        val result = plan(listOf(row(1, "Netflix", amount = "20.00")), links, risenNetflix)
        assertTrue(result.newLinks.isEmpty())
        assertEquals(BigDecimal("20.00"), result.upserts.single { it.id == 1L }.averageAmount)
        assertEquals(1, result.created)
    }

    private val netflixMonths = (1..4).map { tx(it.toLong(), "Netflix", LocalDate.of(2026, it, 1), amount = "39.99") }

    @Test fun `a removed row with charges stays away, whether they were linked or not`() {
        val own = row(1, "Netflix", amount = "39.99")
        val links = netflixMonths.map { SubscriptionLink(it.id, 1) }
        assertTrue(SubscriptionRescan.wouldComeBack(own, links, netflixMonths))
        assertTrue(SubscriptionRescan.wouldComeBack(own, emptyList(), netflixMonths))
        // Kept as dismissed, neither its old charges nor next month's start a new row.
        val next = tx(5, "Netflix", LocalDate.of(2026, 5, 1), amount = "39.99")
        listOf(links, emptyList()).forEach { kept ->
            val result = plan(listOf(own.copy(dismissed = true)), kept, netflixMonths + next)
            assertEquals(0, result.created)
            assertTrue(result.upserts.all { it.id == 1L && it.dismissed })
            assertTrue(result.deleteIds.isEmpty())
        }
    }

    @Test fun `a removed row with nothing behind it can be deleted`() {
        val own = row(1, "Magazine", amount = "20.00")
        assertFalse(SubscriptionRescan.wouldComeBack(own, emptyList(), netflixMonths))
        assertFalse("another price", SubscriptionRescan.wouldComeBack(row(2, "Netflix", amount = "80.00"), emptyList(), netflixMonths))
        assertFalse("a link to a vanished charge", SubscriptionRescan.wouldComeBack(own, listOf(SubscriptionLink(99, 1)), netflixMonths))
    }

    // 0.189.0: a row the user said ended.

    @Test fun `an ended row keeps its charges, its dates and its place`() {
        val ended = millis(LocalDate.of(2026, 4, 10))
        val own = row(1, "Netflix", amount = "39.99").copy(endedAtMillis = ended)
        val result = plan(listOf(own), netflixMonths.map { SubscriptionLink(it.id, 1) }, netflixMonths)
        assertEquals(0, result.created)
        assertTrue(result.deleteIds.isEmpty())
        assertEquals(ended, result.upserts.single().endedAtMillis)

        val detected = row(2, "Netflix", amount = "39.99", manual = false).copy(endedAtMillis = ended)
        val again = plan(listOf(detected), emptyList(), netflixMonths)
        assertEquals("its old charges don't make a second row", 0, again.created)
        assertTrue(again.deleteIds.isEmpty())
        assertTrue(again.upserts.all { it.id == 2L && it.endedAtMillis == ended })
    }

    @Test fun `an ended row with no charges is not rolled to a next renewal`() {
        val own = row(1, "Magazine", nextDue = millis(LocalDate.of(2026, 1, 1))).copy(endedAtMillis = millis(LocalDate.of(2026, 1, 5)))
        assertTrue(plan(listOf(own), emptyList(), emptyList()).upserts.isEmpty())
    }

    @Test fun `a charge after it ended means it is running again`() {
        val own = row(1, "Netflix", amount = "39.99").copy(endedAtMillis = millis(LocalDate.of(2026, 3, 10)))
        val links = netflixMonths.take(3).map { SubscriptionLink(it.id, 1) }
        val result = plan(listOf(own), links, netflixMonths)
        assertEquals(listOf(SubscriptionLink(4, 1)), result.newLinks)
        assertEquals(null, result.upserts.single().endedAtMillis)
        assertEquals(0, result.created)
    }

    @Test fun `a new charge joins the running row, not its ended twin`() {
        val rows = listOf(row(1, "Gym").copy(endedAtMillis = millis(LocalDate.of(2026, 1, 20))), row(2, "Gym"))
        val ledger = listOf(
            tx(1, "Gym", LocalDate.of(2026, 1, 1)), tx(2, "Gym", LocalDate.of(2026, 1, 2)), tx(3, "Gym", LocalDate.of(2026, 2, 2)),
        )
        val result = plan(rows, listOf(SubscriptionLink(1, 1), SubscriptionLink(2, 2)), ledger)
        assertEquals(listOf(SubscriptionLink(3, 2)), result.newLinks)
    }

    @Test fun `a renamed row goes on collecting the name its charges carry`() {
        val own = row(1, "My films", amount = "39.99")
        val links = netflixMonths.take(3).map { SubscriptionLink(it.id, 1) }
        val result = plan(listOf(own), links, netflixMonths)
        assertEquals(listOf(SubscriptionLink(4, 1)), result.newLinks)
        assertEquals("no second row under the bank's name", 0, result.created)
    }

    @Test fun `the newest charge taken off a row stays off`() {
        val own = row(1, "Netflix", amount = "39.99", lastSeen = netflixMonths.last().timestampMillis)
        val links = netflixMonths.take(3).map { SubscriptionLink(it.id, 1) }
        assertTrue(plan(listOf(own), links, netflixMonths).newLinks.isEmpty())
    }

    @Test fun `the charges behind a row are its links, else the series it was found from`() {
        fun behind(row: Subscription, links: List<SubscriptionLink> = emptyList()) =
            SubscriptionRescan.chargesBehind(row, links, netflixMonths + tx(9, "Netflix", LocalDate.of(2026, 2, 14), "250.00"), utc).map { it.id }
        assertEquals(listOf(1L, 3L), behind(row(1, "Films"), listOf(SubscriptionLink(3, 1), SubscriptionLink(1, 1), SubscriptionLink(2, 7))))
        assertEquals(listOf(1L, 2L, 3L, 4L), behind(row(1, "Netflix", amount = "39.99", manual = false)))
        assertEquals("a hand-added name proves nothing", emptyList<Long>(), behind(row(1, "Netflix", amount = "39.99")))
    }
}
