package com.xemmy.mmbank.domain.advice

import com.xemmy.mmbank.domain.advice.DataConfidence.Inputs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DataConfidenceTest {

    private fun inputs(
        months: Int = 6,
        income: Boolean = true,
        uncategorised: Double = 0.0,
        unclassified: Double = 0.0,
        noAccount: Int = 0,
        capture: Boolean = true,
        unconverted: Int = 0,
        backupDays: Long? = 3,
    ) = Inputs(months, income, uncategorised, unclassified, noAccount, capture, unconverted, backupDays)

    private fun kinds(i: Inputs) = DataConfidence.evaluate(i).fixes.map { it.kind }

    @Test
    fun `clean data is high confidence with nothing to fix`() {
        val r = DataConfidence.evaluate(inputs())
        assertEquals(Confidence.HIGH, r.level)
        assertTrue(r.fixes.isEmpty())
    }

    @Test
    fun `too little history or no income is low`() {
        assertEquals(Confidence.LOW, DataConfidence.evaluate(inputs(months = 1)).level)
        assertEquals(Confidence.LOW, DataConfidence.evaluate(inputs(months = 0)).level)
        assertEquals(Confidence.LOW, DataConfidence.evaluate(inputs(income = false)).level)
        assertEquals(Confidence.MEDIUM, DataConfidence.evaluate(inputs(months = 2)).level)
        assertEquals(Confidence.HIGH, DataConfidence.evaluate(inputs(months = 3)).level)
    }

    @Test
    fun `uncategorised spending is judged at 10 and 25 percent, exclusive`() {
        assertEquals(Confidence.HIGH, DataConfidence.evaluate(inputs(uncategorised = 0.10)).level)
        assertEquals(Confidence.MEDIUM, DataConfidence.evaluate(inputs(uncategorised = 0.11)).level)
        assertEquals(Confidence.MEDIUM, DataConfidence.evaluate(inputs(uncategorised = 0.25)).level)
        assertEquals(Confidence.LOW, DataConfidence.evaluate(inputs(uncategorised = 0.26)).level)
        val fix = DataConfidence.evaluate(inputs(uncategorised = 0.26)).fixes.single()
        assertEquals(FixKind.UNCATEGORISED, fix.kind)
        assertEquals(26, fix.count)
        assertEquals(AdviceAction.REVIEW_TRANSACTIONS, fix.action)
    }

    @Test
    fun `needs and wants left unmarked are medium above 20 percent`() {
        assertEquals(Confidence.HIGH, DataConfidence.evaluate(inputs(unclassified = 0.20)).level)
        val r = DataConfidence.evaluate(inputs(unclassified = 0.21))
        assertEquals(Confidence.MEDIUM, r.level)
        assertEquals(AdviceAction.CATEGORIES, r.fixes.single().action)
    }

    @Test
    fun `rows in no account, stopped capture and unconverted rows are medium`() {
        assertEquals(Confidence.MEDIUM, DataConfidence.evaluate(inputs(noAccount = 2)).level)
        assertEquals(Confidence.MEDIUM, DataConfidence.evaluate(inputs(capture = false)).level)
        assertEquals(Confidence.MEDIUM, DataConfidence.evaluate(inputs(unconverted = 3)).level)
        assertEquals(2, DataConfidence.evaluate(inputs(noAccount = 2)).fixes.single().count)
    }

    @Test
    fun `a stale or missing backup is advice but never lowers the level`() {
        assertEquals(Confidence.HIGH, DataConfidence.evaluate(inputs(backupDays = 31)).level)
        assertEquals(listOf(FixKind.BACKUP), kinds(inputs(backupDays = 31)))
        assertEquals(31, DataConfidence.evaluate(inputs(backupDays = 31)).fixes.single().count)
        assertTrue(kinds(inputs(backupDays = 30)).isEmpty())
        assertEquals(-1, DataConfidence.evaluate(inputs(backupDays = null)).fixes.single().count)
    }

    @Test
    fun `fixes come in a fixed order, most important first`() {
        val all = kinds(
            inputs(months = 1, income = false, uncategorised = 0.3, unclassified = 0.5, noAccount = 4, capture = false, unconverted = 1, backupDays = null),
        )
        assertEquals(
            listOf(
                FixKind.HISTORY, FixKind.NO_INCOME, FixKind.UNCATEGORISED, FixKind.NO_ACCOUNT,
                FixKind.CAPTURE, FixKind.UNCLASSIFIED_KIND, FixKind.UNCONVERTED, FixKind.BACKUP,
            ),
            all,
        )
    }
}
