package com.xemmy.mmbank.util

import com.xemmy.mmbank.ui.util.AMOUNT_MASK
import java.io.File
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AlertMoneyTest {

    @Test fun amountsAreMaskedWhileBalancesAreHidden() {
        assertEquals("1,234.50 AED", AlertMoney(hidden = false).of(1234.5, "AED"))
        assertEquals("1,234.50 AED", AlertMoney(hidden = false).of(BigDecimal("1234.5"), "AED"))
        assertEquals(AMOUNT_MASK, AlertMoney(hidden = true).of(1234.5, "AED"))
        assertEquals(AMOUNT_MASK, AlertMoney(hidden = true).of(BigDecimal("1234.5"), "AED"))
    }

    /** A new alert that formats a figure itself would show it with Hide balances on. */
    @Test fun noAlertFormatsAnAmountItself() {
        val root = listOf("src/main/java/com/xemmy/mmbank", "app/src/main/java/com/xemmy/mmbank")
            .map(::File).first { it.isDirectory }
        val alerts = File(root, "util").listFiles().orEmpty().filter { it.name.endsWith("NotificationHelper.kt") } +
            File(root, "domain/notify").listFiles().orEmpty().filter { it.extension == "kt" }
        assertTrue("no alert files found", alerts.size > 5)
        val own = Regex("\\basMoney(Whole)?\\b|\\bmoneyLabel\\b|\\bmoneyText")
        assertEquals(emptyList<String>(), alerts.filter { own.containsMatchIn(it.readText()) }.map { it.name })
    }
}
