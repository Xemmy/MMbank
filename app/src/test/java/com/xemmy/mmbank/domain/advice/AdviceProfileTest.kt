package com.xemmy.mmbank.domain.advice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdviceProfileTest {

    @Test
    fun `nothing answered suggests six months`() {
        assertEquals(6, AdviceProfile().suggestedMonths())
        assertEquals(6, AdviceProfile().targetMonths())
        assertTrue(AdviceProfile().isEmpty)
    }

    @Test
    fun `a visa that does not depend on the job lowers the suggestion to three`() {
        assertEquals(3, AdviceProfile(visaTiedToJob = false).suggestedMonths())
    }

    @Test
    fun `risk factors add months`() {
        assertEquals(8, AdviceProfile(household = Household.DEPENDENTS).suggestedMonths())
        assertEquals(8, AdviceProfile(incomeType = IncomeType.VARIABLE).suggestedMonths())
        assertEquals(
            10,
            AdviceProfile(Household.DEPENDENTS, visaTiedToJob = true, incomeType = IncomeType.VARIABLE).suggestedMonths(),
        )
        assertEquals(5, AdviceProfile(visaTiedToJob = false, household = Household.DEPENDENTS).suggestedMonths())
        assertEquals(3, AdviceProfile(Household.SOLO, false, IncomeType.FIXED).suggestedMonths())
    }

    @Test
    fun `the user's own target wins`() {
        val p = AdviceProfile(emergencyMonthsTarget = 9)
        assertEquals(9, p.targetMonths())
        assertEquals(6, p.suggestedMonths())
        assertFalse(p.isEmpty)
    }

    @Test
    fun `a profile survives encode and decode`() {
        val p = AdviceProfile(Household.DEPENDENTS, visaTiedToJob = true, incomeType = IncomeType.VARIABLE, emergencyMonthsTarget = 9)
        assertEquals("h=D;v=1;i=V;e=9", p.encode())
        assertEquals(p, AdviceProfile.decode(p.encode()))
        val partial = AdviceProfile(visaTiedToJob = false)
        assertEquals("v=0", partial.encode())
        assertEquals(partial, AdviceProfile.decode("v=0"))
        assertEquals("", AdviceProfile().encode())
    }

    @Test
    fun `decoding never throws and ignores what it cannot read`() {
        assertEquals(AdviceProfile(), AdviceProfile.decode(null))
        assertEquals(AdviceProfile(), AdviceProfile.decode(""))
        assertEquals(AdviceProfile(), AdviceProfile.decode("garbage;=;;h=Q;v=maybe;e=99;e"))
        assertNull(AdviceProfile.decode("e=0").emergencyMonthsTarget)
        assertEquals(24, AdviceProfile.decode("e=24").emergencyMonthsTarget)
        assertEquals(Household.SOLO, AdviceProfile.decode(" h = S ").household)
    }
}
