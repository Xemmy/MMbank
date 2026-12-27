package com.xemmy.mmbank.domain.ai

import org.junit.Assert.assertTrue
import org.junit.Test

class AiTransactionPromptTest {

    @Test
    fun `prompt embeds the exact required keyset and the raw message`() {
        val prompt = AiTransactionPrompt.build("AED187.64 with Binance Mastercard **8642")

        assertTrue(prompt.contains("\"transaction_intent\""))
        assertTrue(prompt.contains("\"amount\""))
        assertTrue(prompt.contains("\"currency\""))
        assertTrue(prompt.contains("\"merchant\""))
        assertTrue(prompt.contains("AED187.64 with Binance Mastercard **8642"))
    }
}
