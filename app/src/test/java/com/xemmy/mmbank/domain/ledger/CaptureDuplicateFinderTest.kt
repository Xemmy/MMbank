package com.xemmy.mmbank.domain.ledger

import com.xemmy.mmbank.domain.ledger.CaptureDuplicateFinder.Tier
import com.xemmy.mmbank.domain.model.AssignmentSource
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionSource
import java.math.BigDecimal
import java.time.LocalDateTime
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptureDuplicateFinderTest {

    private val messages = "com.google.android.apps.messaging"
    private val bankApp = "com.adcb.nextgen"
    private val min = 60_000L
    private val hour = 60 * min
    private val t0 = LocalDateTime.of(2026, 11, 17, 17, 14).toInstant(ZoneOffset.UTC).toEpochMilli()

    private fun text(clock: String) =
        "تم بنجاح تسجيل طلبك للتحويل النقدي ل AED1745.00 من حسابك رقم XXX520001 بتاريخ. Nov 17 2026 $clock"

    private fun tx(
        id: Long,
        sender: String,
        at: Long,
        body: String,
        source: TransactionSource = TransactionSource.PUSH_NOTIFICATION,
        amount: String = "1745.00",
        direction: TransactionDirection = TransactionDirection.DEBIT,
        accountId: Long? = null,
        linked: Long? = null,
        demo: Boolean = false,
    ) = Transaction(
        id = id, amount = BigDecimal(amount), currencyCode = "AED", direction = direction, source = source,
        sender = sender, rawMessage = body, timestampMillis = at, createdAt = at, accountNumberSuffix = "XXX520001",
        accountId = accountId, linkedTransactionId = linked, isDemo = demo,
    )

    @Test fun findsTheReportedPair() {
        val found = CaptureDuplicateFinder.find(
            listOf(tx(1, "GOOGLE-ish", t0, text("09:14PM")).copy(sender = messages), tx(2, bankApp, t0, text("09:14PM"))),
        )
        assertEquals(1, found.size)
        assertEquals(Tier.DUPLICATE, found[0].tier)
        assertEquals(1L, found[0].keep.id)
        assertEquals(2L, found[0].remove.id)
        assertEquals("1-2", found[0].key)
    }

    @Test fun anSmsAndBothAppsCollapseToOneKeptRow() {
        val found = CaptureDuplicateFinder.find(
            listOf(
                tx(1, "ADCB", t0, text("09:14PM"), source = TransactionSource.SMS),
                tx(2, messages, t0 + 10_000, text("09:14PM")),
                tx(3, bankApp, t0 + 5 * hour, text("09:14PM")),
            ),
        )
        assertEquals(2, found.size)
        assertEquals(setOf(1L), found.map { it.keep.id }.toSet())
        assertEquals(setOf(2L, 3L), found.map { it.remove.id }.toSet())
    }

    @Test fun backToBackPaymentsFromOneAppStayApart() {
        val found = CaptureDuplicateFinder.find(
            listOf(tx(1, bankApp, t0, text("09:14PM")), tx(2, bankApp, t0 + 7 * min, text("10:15PM"))),
        )
        assertTrue(found.isEmpty())
    }

    @Test fun twoTransfersWithTheirMessagesCopiesAndLatePushesPairUpByPrintedTime() {
        val found = CaptureDuplicateFinder.find(
            listOf(
                tx(1, messages, t0, text("09:14PM")),
                tx(2, messages, t0 + 7 * min, text("10:15PM")),
                tx(3, bankApp, t0 + 5 * hour, text("09:14PM")),
                tx(4, bankApp, t0 + 5 * hour + 1000, text("10:15PM")),
            ),
        )
        assertEquals(setOf("1-3", "2-4"), found.map { it.key }.toSet())
    }

    @Test fun keepsTheRowFiledInAnAccountThenTheMoreEditedOne() {
        val filed = CaptureDuplicateFinder.find(
            listOf(tx(1, messages, t0, text("09:14PM")), tx(2, bankApp, t0, text("09:14PM"), accountId = 9)),
        )
        assertEquals(2L, filed.single().keep.id)
        val edited = CaptureDuplicateFinder.find(
            listOf(
                tx(1, messages, t0, text("09:14PM")),
                tx(2, bankApp, t0, text("09:14PM")).copy(categorySource = AssignmentSource.USER),
            ),
        )
        assertEquals(2L, edited.single().keep.id)
        val tie = CaptureDuplicateFinder.find(listOf(tx(5, messages, t0, text("09:14PM")), tx(3, bankApp, t0, text("09:14PM"))))
        assertEquals(3L, tie.single().keep.id)
    }

    @Test fun aLateCopyThatPrintedNothingIsOnlyPossible() {
        val found = CaptureDuplicateFinder.find(
            listOf(
                tx(1, messages, t0, "AED 52.00 spent at CARREFOUR", amount = "52.00"),
                tx(2, bankApp, t0 + 3 * hour, "Purchase approved CARREFOUR", amount = "52.00"),
            ),
        )
        assertEquals(Tier.POSSIBLE, found.single().tier)
    }

    @Test fun aPossibleCopyOnTheSameChannelOrDaysLaterIsNotListed() {
        assertTrue(
            CaptureDuplicateFinder.find(
                listOf(tx(1, messages, t0, "a", amount = "52.00"), tx(2, messages, t0 + 3 * hour, "b", amount = "52.00")),
            ).isEmpty(),
        )
        assertTrue(
            CaptureDuplicateFinder.find(
                listOf(tx(1, messages, t0, "a", amount = "52.00"), tx(2, bankApp, t0 + 30 * hour, "b", amount = "52.00")),
            ).isEmpty(),
        )
    }

    @Test fun dismissedPairsAreNotOfferedAgain() {
        val rows = listOf(tx(1, messages, t0, text("09:14PM")), tx(2, bankApp, t0, text("09:14PM")))
        assertTrue(CaptureDuplicateFinder.find(rows, dismissedKeys = setOf("1-2")).isEmpty())
        assertEquals("1-2", CaptureDuplicateFinder.keyOf(2, 1))
    }

    @Test fun recordedDemoAndDifferentAmountRowsAreIgnored() {
        val rows = listOf(
            tx(1, messages, t0, text("09:14PM")),
            tx(2, "manual", t0, text("09:14PM"), source = TransactionSource.MANUAL).copy(matchedRuleName = "paylater.payment"),
            tx(3, bankApp, t0, text("09:14PM"), demo = true),
            tx(4, bankApp, t0, text("09:14PM"), amount = "1299.00"),
            tx(5, bankApp, t0, text("09:14PM"), direction = TransactionDirection.CREDIT),
        )
        assertTrue(CaptureDuplicateFinder.find(rows).isEmpty())
    }

    @Test fun twoRowsAlreadyLinkedToTransferPartnersAreLeftAlone() {
        val rows = listOf(
            tx(1, messages, t0, text("09:14PM"), linked = 7),
            tx(2, bankApp, t0, text("09:14PM"), linked = 8),
        )
        assertTrue(CaptureDuplicateFinder.find(rows).isEmpty())
    }

    @Test fun aLinkedRowIsKeptOverAnUnlinkedCopy() {
        val found = CaptureDuplicateFinder.find(
            listOf(tx(1, messages, t0, text("09:14PM")), tx(2, bankApp, t0, text("09:14PM"), linked = 8)),
        )
        assertEquals(2L, found.single().keep.id)
    }

    private fun typed(id: Long, at: Long, merchant: String?, accountId: Long? = 9, amount: String = "410.50") = Transaction(
        id = id, amount = BigDecimal(amount), currencyCode = "AED", direction = TransactionDirection.DEBIT,
        source = TransactionSource.MANUAL, merchant = merchant, timestampMillis = at, createdAt = at, accountId = accountId,
    )

    private fun bank(id: Long, at: Long, merchant: String?, accountId: Long? = 9, amount: String = "410.50") =
        tx(id, "ADCB", at, "AED $amount paid to $merchant", source = TransactionSource.SMS, amount = amount, accountId = accountId)
            .copy(merchant = merchant, accountNumberSuffix = null)

    @Test fun aPaymentTypedInAndThenReportedByTheBankIsOfferedAndKeepsTheBanksRow() {
        val found = CaptureDuplicateFinder.find(listOf(typed(1, t0, "DEWA"), bank(2, t0 + 3 * hour, "Dubai Electricity")))
        val match = found.single()
        assertEquals(Tier.POSSIBLE, match.tier)
        assertEquals(2L, match.keep.id)
        assertEquals(1L, match.remove.id)
        // Typed after the message is the same mistake the other way round.
        assertEquals(2L, CaptureDuplicateFinder.find(listOf(typed(3, t0 + hour, "Lunch"), bank(2, t0, "ZAATAR"))).single().keep.id)
    }

    @Test fun aTypedPaymentOnAnotherAccountOrDaysApartIsAnotherPayment() {
        assertTrue(CaptureDuplicateFinder.find(listOf(typed(1, t0, "Gym", accountId = 4), bank(2, t0 + hour, "Gym"))).isEmpty())
        assertTrue(CaptureDuplicateFinder.find(listOf(typed(1, t0, "Gym"), bank(2, t0 + 30 * hour, "Gym"))).isEmpty())
        assertTrue(CaptureDuplicateFinder.find(listOf(typed(1, t0, "Gym", amount = "400"), bank(2, t0 + hour, "Gym"))).isEmpty())
    }

    @Test fun withoutAnAccountTheShopHasToAgree() {
        assertEquals(1, CaptureDuplicateFinder.find(listOf(typed(1, t0, "Gym", accountId = null), bank(2, t0 + hour, "GYM"))).size)
        assertEquals(1, CaptureDuplicateFinder.find(listOf(typed(1, t0, "DEWA"), bank(2, t0 + hour, "Dewa bill", accountId = null))).size)
        assertTrue(CaptureDuplicateFinder.find(listOf(typed(1, t0, "Gym", accountId = null), bank(2, t0 + hour, "Carrefour"))).isEmpty())
        assertTrue(CaptureDuplicateFinder.find(listOf(typed(1, t0, null, accountId = null), bank(2, t0 + hour, null))).isEmpty())
    }

    @Test fun eachBankRowAnswersForOneTypedRowAndTwoTypedRowsNeverPair() {
        assertTrue(CaptureDuplicateFinder.find(listOf(typed(1, t0, "Gym"), typed(2, t0, "Gym"))).isEmpty())
        val found = CaptureDuplicateFinder.find(listOf(typed(1, t0, "Gym"), typed(2, t0 + min, "Gym"), bank(3, t0 + hour, "Gym")))
        assertEquals(1, found.size)
    }

    @Test fun aTypedPairTheUserDismissedOrATransferLegIsNotOffered() {
        val rows = listOf(typed(1, t0, "Gym"), bank(2, t0 + hour, "Gym"))
        assertTrue(CaptureDuplicateFinder.find(rows, dismissedKeys = setOf("1-2")).isEmpty())
        assertTrue(CaptureDuplicateFinder.find(listOf(rows[0].copy(linkedTransactionId = 8), rows[1])).isEmpty())
        assertTrue(CaptureDuplicateFinder.find(listOf(rows[0], rows[1].copy(linkedTransactionId = 8))).isEmpty())
    }

    private val order = "You have sent AED 500.00 to Sara Ali."
    private val deduction = "AED 500.00 has been debited from your account."

    private fun half(id: Long, at: Long, body: String, merchant: String? = null) =
        tx(id, "ADCB", at, body, source = TransactionSource.SMS, amount = "500.00").copy(merchant = merchant)

    @Test fun anOldDoubledTransferIsFound() {
        val found = CaptureDuplicateFinder.find(listOf(half(1, t0, order, "Sara Ali"), half(2, t0 + min, deduction)))
        assertEquals(1, found.size)
        assertEquals(Tier.DUPLICATE, found[0].tier)
        assertEquals(1L, found[0].keep.id)
    }

    @Test fun anOldDoubleHoursApartIsOnlyOffered() {
        val found = CaptureDuplicateFinder.find(listOf(half(1, t0, order), half(2, t0 + 3 * hour, deduction)))
        assertEquals(1, found.size)
        assertEquals(Tier.POSSIBLE, found[0].tier)
    }

    @Test fun twoOrdersAreNotADoubledTransfer() {
        assertTrue(
            CaptureDuplicateFinder.find(
                listOf(half(1, t0, order, "Sara Ali"), half(2, t0 + 10 * min, "You have sent AED 500.00 to Omar Haddad.", "Omar Haddad")),
            ).isEmpty(),
        )
    }

    @Test fun theKeptRowStillKnowsEveryCopyOfTheRowItAbsorbed() {
        // Each transfer half was doubled by the bank's app as well: four rows, one payment.
        val rows = listOf(
            half(1, t0, order),
            tx(2, bankApp, t0 + 5_000, order, amount = "500.00"),
            half(3, t0 + 30_000, deduction),
            tx(4, bankApp, t0 + 35_000, deduction, amount = "500.00"),
        )
        val found = CaptureDuplicateFinder.find(rows)
        assertEquals(3, found.size)
        assertEquals(listOf(1L, 1L, 1L), found.map { it.keep.id })
    }
}
