package com.xemmy.mmbank.domain.advice

import com.xemmy.mmbank.domain.model.TransactionKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DataHealthTest {

    private fun clean(
        captureHealthy: Boolean = true,
        rowsNeedingAccount: Int = 0,
        toReview: Int = 0,
        captureDuplicates: Int = 0,
        billDuplicates: Int = 0,
        integrityIssues: Int = 0,
        unconvertedRows: Int = 0,
        daysSinceBackup: Long? = 3,
    ) = DataHealth.Inputs(
        captureHealthy, rowsNeedingAccount, toReview, captureDuplicates, billDuplicates,
        integrityIssues, unconvertedRows, daysSinceBackup,
    )

    @Test
    fun `items come capture first, then corrections, then the backup`() {
        assertEquals(
            listOf(
                HealthKind.CAPTURE, HealthKind.NO_ACCOUNT, HealthKind.TO_REVIEW, HealthKind.CAPTURE_DUPLICATES,
                HealthKind.BILL_DUPLICATES, HealthKind.INTEGRITY, HealthKind.UNCONVERTED, HealthKind.BACKUP,
            ),
            DataHealth.items(clean()).map { it.kind },
        )
    }

    @Test
    fun `clean data passes every check and keeps a high level`() {
        val report = DataHealth.build(clean(), Confidence.HIGH, null)
        assertTrue(report.items.all { it.ok })
        assertEquals(0, report.problems)
        assertEquals(Confidence.HIGH, report.level)
    }

    @Test
    fun `each count above zero fails its own check with its own fix`() {
        val items = DataHealth.items(
            clean(
                captureHealthy = false, rowsNeedingAccount = 2, toReview = 5, captureDuplicates = 1,
                billDuplicates = 1, integrityIssues = 3, unconvertedRows = 4,
            ),
        ).associateBy { it.kind }
        assertFalse(items.getValue(HealthKind.CAPTURE).ok)
        assertEquals(2, items.getValue(HealthKind.NO_ACCOUNT).count)
        assertEquals(AdviceAction.UNASSIGNED_ACTIVITY, items.getValue(HealthKind.NO_ACCOUNT).action)
        assertEquals(AdviceAction.REVIEW_TRANSACTIONS, items.getValue(HealthKind.TO_REVIEW).action)
        assertEquals(AdviceAction.DUPLICATES, items.getValue(HealthKind.CAPTURE_DUPLICATES).action)
        assertEquals(AdviceAction.BILLS, items.getValue(HealthKind.BILL_DUPLICATES).action)
        assertEquals(AdviceAction.INTEGRITY, items.getValue(HealthKind.INTEGRITY).action)
        assertEquals(3, items.getValue(HealthKind.INTEGRITY).count)
        assertTrue(items.values.filter { it.kind != HealthKind.BACKUP }.none { it.ok })
        assertTrue(items.getValue(HealthKind.BACKUP).ok)
    }

    @Test
    fun `a backup is fresh up to thirty days, and never backed up fails`() {
        fun backup(days: Long?) = DataHealth.items(clean(daysSinceBackup = days)).last()
        assertTrue(backup(30).ok)
        assertFalse(backup(31).ok)
        assertFalse(backup(null).ok)
        assertEquals(-1, backup(null).count)
        assertEquals(31, backup(31).count)
    }

    @Test
    fun `a failing check lowers high to medium, but a stale backup alone does not`() {
        assertEquals(Confidence.MEDIUM, DataHealth.build(clean(toReview = 1), Confidence.HIGH, null).level)
        assertEquals(Confidence.HIGH, DataHealth.build(clean(daysSinceBackup = null), Confidence.HIGH, null).level)
        assertEquals(Confidence.LOW, DataHealth.build(clean(toReview = 1), Confidence.LOW, null).level)
        assertEquals(1, DataHealth.build(clean(daysSinceBackup = null), Confidence.HIGH, null).problems)
    }

    @Test
    fun `to review counts uncategorised and unapproved rows, never moves, adjustments or demo rows`() {
        val rows = listOf(
            debit("10", 2026, 11),
            debit("10", 2026, 11, categoryId = 1).copy(needsCategoryApproval = true),
            debit("10", 2026, 11, categoryId = 1),
            debit("10", 2026, 11, kind = TransactionKind.TRANSFER),
            debit("10", 2026, 11, kind = TransactionKind.CARD_PAYMENT),
            debit("10", 2026, 11, kind = TransactionKind.ADJUSTMENT),
            debit("10", 2026, 11).copy(isDemo = true),
            credit("10", 2026, 11),
        )
        // The uncategorised spend, the unapproved one and the uncategorised income.
        assertEquals(3, DataHealth.toReviewCount(rows))
    }

    @Test
    fun `the words count singular and plural`() {
        fun title(kind: HealthKind, count: Int) = DataHealthText.item(HealthItem(kind, count, false, AdviceAction.NONE)).title
        assertEquals("1 transaction in no account", title(HealthKind.NO_ACCOUNT, 1))
        assertEquals("4 transactions in no account", title(HealthKind.NO_ACCOUNT, 4))
        assertEquals("1 payment may be recorded twice", title(HealthKind.CAPTURE_DUPLICATES, 1))
        assertEquals("2 payments to bills recorded twice", title(HealthKind.BILL_DUPLICATES, 2))
        assertEquals("1 balance issue", title(HealthKind.INTEGRITY, 1))
        assertEquals("3 balance issues", title(HealthKind.INTEGRITY, 3))
        assertEquals("Never backed up", title(HealthKind.BACKUP, -1))
        assertEquals("Last backup 45 days ago", title(HealthKind.BACKUP, 45))
        assertEquals("Backed up today", DataHealthText.item(HealthItem(HealthKind.BACKUP, 0, true, AdviceAction.BACKUP)).title)
        assertEquals("Backed up yesterday", DataHealthText.item(HealthItem(HealthKind.BACKUP, 1, true, AdviceAction.BACKUP)).title)
    }

    @Test
    fun `every item and level has words`() {
        DataHealth.items(clean()).forEach { assertTrue(DataHealthText.item(it).title.isNotBlank()) }
        DataHealth.items(clean(captureHealthy = false, toReview = 1, daysSinceBackup = null)).forEach {
            assertTrue(DataHealthText.item(it).body.isNotBlank())
        }
        Confidence.entries.forEach { assertTrue(DataHealthText.level(it).isNotBlank()) }
    }
}
