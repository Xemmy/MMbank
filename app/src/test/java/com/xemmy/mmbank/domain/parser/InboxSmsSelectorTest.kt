package com.xemmy.mmbank.domain.parser

import org.junit.Assert.assertEquals
import org.junit.Test

class InboxSmsSelectorTest {
    private val day = 24L * 60 * 60 * 1000
    private val now = 1000 * day
    private fun sms(body: String, ageDays: Long) = InboxSms("BANK", body, now - ageDays * day)

    @Test fun keepsOnlyFinancialMessagesInTheWindowOldestFirst() {
        val out = InboxSmsSelector.select(
            listOf(
                sms("Purchase of AED 25.00 at CAFE", 2),
                sms("Your code is 123456", 1),
                sms("Salary AED 9,000.00 credited", 10),
                sms("Purchase of AED 40.00 at SHOP", 200),
                sms("", 3),
            ),
            now,
        )
        assertEquals(listOf("Salary AED 9,000.00 credited", "Purchase of AED 25.00 at CAFE"), out.map { it.body })
    }

    @Test fun futureMessagesAreIgnored() {
        val future = InboxSms("BANK", "AED 10.00 spent", now + day)
        assertEquals(emptyList<InboxSms>(), InboxSmsSelector.select(listOf(future), now))
    }

    @Test fun capKeepsTheNewestAndStaysOrdered() {
        val list = (1L..5L).map { sms("Spent AED ${it}0.00", it) }
        val out = InboxSmsSelector.select(list, now, max = 2)
        assertEquals(listOf("Spent AED 20.00", "Spent AED 10.00"), out.map { it.body })
    }
}
