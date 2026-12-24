package com.xemmy.mmbank.domain.cashback

import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CashbackSpendCodecTest {

    @Test
    fun `amounts survive the round trip`() {
        val spend = mapOf("fuel_salik" to BigDecimal("350.50"), "amazon_noon" to BigDecimal("1200"))
        assertEquals(spend, CashbackSpendCodec.decode(CashbackSpendCodec.encode(spend)))
    }

    @Test
    fun `a typed zero is kept, so it is not replaced by the estimate`() {
        val spend = mapOf("fuel_salik" to BigDecimal.ZERO)
        assertEquals(spend, CashbackSpendCodec.decode(CashbackSpendCodec.encode(spend)))
    }

    @Test
    fun `nothing and nonsense decode to nothing`() {
        assertTrue(CashbackSpendCodec.decode("").isEmpty())
        assertTrue(CashbackSpendCodec.decode("x;=5;fuel=abc").isEmpty())
    }
}
