package com.xemmy.mmbank.domain.parser

import com.xemmy.mmbank.domain.model.CapturedMessage
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionSource
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TransferInitiatedRuleTest {
    private val parser = TransactionParser(BuiltInRules.all, fallbackCurrency = "AED")

    private fun parse(body: String) =
        parser.parse(CapturedMessage(TransactionSource.SMS, "eandmoney", null, body, 0L))

    @Test fun eAndMoneyRemittanceInitiatedIsADebit() {
        val parsed = parse(
            "Hey Sam!\nYour transfer of AED 1,640.00 is initiated.\n" +
                "You'll get an alert when Marisol receives the amount of PHP 14,820.50 in their GCash account.\n" +
                "Your Transfast reference number: 33TF226275832",
        )
        assertEquals(0, BigDecimal("1640.00").compareTo(parsed?.amount))
        assertEquals("AED", parsed?.currencyCode)
        assertEquals(TransactionDirection.DEBIT, parsed?.direction)
        assertEquals("builtin.en.debit.transfer-initiated", parsed?.matchedRuleName)
    }

    @Test fun theOnItsWayFollowUpHasNoAmountAndIsNotCaptured() {
        assertNull(parse("Woohoo, Sam your transfer is on its way! Your money has successfully reached Philippines"))
    }
}
