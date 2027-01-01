package com.xemmy.mmbank.domain.paylater

import com.xemmy.mmbank.domain.model.PayLaterInstallment
import com.xemmy.mmbank.domain.model.PayLaterPlan
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PayLaterMatchLineTest {

    private val plan = PayLaterPlan(
        id = 5, merchant = "Noon", provider = "Tabby", totalAmount = BigDecimal("400"),
        currencyCode = "AED", installmentCount = 4, sourceTransactionId = 90, createdAt = 0L,
    )
    private val installments = listOf(
        PayLaterInstallment(id = 1, planId = 5, number = 1, amount = BigDecimal("100"), dueDateMillis = 0L, paidAtMillis = 1L, paymentTransactionId = 11),
        PayLaterInstallment(id = 2, planId = 5, number = 2, amount = BigDecimal("100"), dueDateMillis = 0L),
    )

    @Test fun `a payment names its installment`() {
        assertEquals(
            "Matched to Tabby payment 1 of 4 for Noon",
            PayLaterMatchLine.forTransaction(11, listOf(plan), installments),
        )
    }

    @Test fun `the split purchase says it was split`() {
        assertEquals(
            "Split into 4 payments with Tabby",
            PayLaterMatchLine.forTransaction(90, listOf(plan), installments),
        )
    }

    @Test fun `an unrelated or unsaved transaction has no line`() {
        assertNull(PayLaterMatchLine.forTransaction(12, listOf(plan), installments))
        assertNull(PayLaterMatchLine.forTransaction(0, listOf(plan), installments))
        // An installment whose plan is gone says nothing rather than guessing.
        assertNull(PayLaterMatchLine.forTransaction(11, emptyList(), installments))
    }
}
