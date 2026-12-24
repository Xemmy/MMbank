package com.xemmy.mmbank.ui.components

import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CategoryEditorFormStateTest {

    @Test
    fun `blank name is invalid regardless of cap`() {
        assertFalse(CategoryEditorFormState(name = "").isValid())
        assertFalse(CategoryEditorFormState(name = "  ").isValid())
    }

    @Test
    fun `named category with blank cap is valid`() {
        assertTrue(CategoryEditorFormState(name = "Groceries", monthlyCapText = "").isValid())
    }

    @Test
    fun `named category with numeric cap is valid`() {
        assertTrue(CategoryEditorFormState(name = "Groceries", monthlyCapText = "250.50").isValid())
    }

    @Test
    fun `named category with unparseable cap is invalid`() {
        assertFalse(CategoryEditorFormState(name = "Groceries", monthlyCapText = "12.34.56").isValid())
    }

    /** The field says "Amount must be greater than 0", so Save has to agree. */
    @Test
    fun `a cap of nothing is a mistake, an empty one is no cap`() {
        assertFalse(CategoryEditorFormState(name = "Groceries", monthlyCapText = "0").isValid())
        assertTrue(CategoryEditorFormState(name = "Groceries", monthlyCapText = " ").isValid())
    }

    @Test
    fun `capValue parses a trimmed numeric string`() {
        assertEquals(BigDecimal("100"), CategoryEditorFormState(monthlyCapText = " 100 ").capValue())
    }

    @Test
    fun `capValue is null when blank`() {
        assertEquals(null, CategoryEditorFormState(monthlyCapText = "").capValue())
    }

    @Test
    fun `capValue is null when unparseable`() {
        assertEquals(null, CategoryEditorFormState(monthlyCapText = "abc").capValue())
    }

    @Test
    fun `cap reads grouped and Arabic amounts`() {
        assertEquals(BigDecimal("1500"), CategoryEditorFormState(monthlyCapText = "1,500").capValue())
        assertEquals(BigDecimal("1500"), CategoryEditorFormState(monthlyCapText = "١٥٠٠").capValue())
        assertTrue(CategoryEditorFormState(name = "Groceries", monthlyCapText = "١٬٥٠٠٫٥").isValid())
    }

    /** Android keeps a half-filled form as bytes while the app is closed in the background. */
    @Test
    fun `a half-filled form survives being stored`() {
        val typed = CategoryEditorFormState(name = "Pets", monthlyCapText = "1,500", parentId = 4L, spendKind = com.xemmy.mmbank.domain.advice.SpendKind.WANT)
        val bytes = java.io.ByteArrayOutputStream().also { java.io.ObjectOutputStream(it).writeObject(typed) }.toByteArray()
        assertEquals(typed, java.io.ObjectInputStream(bytes.inputStream()).readObject())
    }
}
