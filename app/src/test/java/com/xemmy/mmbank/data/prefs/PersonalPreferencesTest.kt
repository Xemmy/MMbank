package com.xemmy.mmbank.data.prefs

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The user's own people, budget and choices, and the second set Demo mode has of them (0.202.0). */
class PersonalPreferencesTest {

    /** A preferences file that lives in memory. */
    private class MemoryPreferences : SharedPreferences {
        val values = mutableMapOf<String, Any?>()

        override fun getAll(): MutableMap<String, *> = values
        override fun getString(key: String, defValue: String?): String? = values[key] as String? ?: defValue
        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String, defValues: MutableSet<String>?): MutableSet<String>? =
            (values[key] as Set<String>?)?.toMutableSet() ?: defValues
        override fun getInt(key: String, defValue: Int): Int = values[key] as Int? ?: defValue
        override fun getLong(key: String, defValue: Long): Long = values[key] as Long? ?: defValue
        override fun getFloat(key: String, defValue: Float): Float = values[key] as Float? ?: defValue
        override fun getBoolean(key: String, defValue: Boolean): Boolean = values[key] as Boolean? ?: defValue
        override fun contains(key: String): Boolean = key in values
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

        override fun edit() = object : SharedPreferences.Editor {
            private var clearFirst = false
            private val changes = mutableMapOf<String, Any?>()
            private fun put(key: String, value: Any?) = apply { changes[key] = value }
            override fun putString(key: String, value: String?) = put(key, value)
            override fun putStringSet(key: String, values: MutableSet<String>?) = put(key, values?.toSet())
            override fun putInt(key: String, value: Int) = put(key, value)
            override fun putLong(key: String, value: Long) = put(key, value)
            override fun putFloat(key: String, value: Float) = put(key, value)
            override fun putBoolean(key: String, value: Boolean) = put(key, value)
            override fun remove(key: String) = put(key, null)
            override fun clear() = apply { clearFirst = true }
            override fun commit(): Boolean {
                if (clearFirst) values.clear()
                changes.forEach { (key, value) -> if (value == null) values.remove(key) else values[key] = value }
                return true
            }
            override fun apply() {
                commit()
            }
        }
    }

    private val sample = listOf("Alex Rivera", "Sam Carter")

    /** Someone's own choices, one of each shape the file holds. */
    private fun fill(prefs: PersonalPreferences) = with(prefs) {
        persons = listOf("Mum", "Omar")
        defaultPerson = "Mum"
        monthlySpendBudget = 6000.0
        paycheckDayOfMonth = 25
        lastManualAccountId = 7
        neverSubscriptionKeys = setOf("careem")
        closedMonths = setOf("2026-11")
        dismissedPayLaterSplitIds = setOf(12L)
        merchantTypeRules = "CAFE=12"
    }

    private fun assertFilled(prefs: PersonalPreferences) = with(prefs) {
        assertEquals(listOf("Mum", "Omar"), persons)
        assertEquals("Mum", defaultPerson)
        assertEquals(6000.0, monthlySpendBudget, 0.0)
        assertEquals(25, paycheckDayOfMonth)
        assertEquals(7L, lastManualAccountId)
        assertEquals(setOf("careem"), neverSubscriptionKeys)
        assertEquals(setOf("2026-11"), closedMonths)
        assertEquals(setOf(12L), dismissedPayLaterSplitIds)
        assertEquals("CAFE=12", merchantTypeRules)
    }

    @Test
    fun `Demo mode starts with the sample people and nothing of the user's`() {
        val demo = DemoPreferences(MemoryPreferences())
        fill(demo)
        demo.reset(sample)
        assertEquals(sample, demo.persons)
        assertNull(demo.defaultPerson)
        assertEquals(0.0, demo.monthlySpendBudget, 0.0)
        assertEquals(0, demo.paycheckDayOfMonth)
        assertNull(demo.lastManualAccountId)
        assertEquals(emptySet<String>(), demo.neverSubscriptionKeys)
        assertEquals("", demo.merchantTypeRules)
    }

    @Test
    fun `what is tried in Demo mode never reaches the user's own`() {
        val own = PersonalPreferences(MemoryPreferences()).also(::fill)
        val demo = DemoPreferences(MemoryPreferences())
        demo.reset(sample)
        demo.addPerson("Someone new")
        demo.setPersonActive("Sam Carter", false)
        demo.monthlySpendBudget = 1500.0
        demo.clear()
        assertFilled(own)
        assertEquals(emptyList<String>(), demo.persons)
    }

    @Test
    fun `updating while Demo mode is on gives the user their people back, once`() {
        // Before 0.202.0 the sample people were written over the user's, who were kept aside.
        val own = PersonalPreferences(MemoryPreferences()).apply { persons = sample }
        val demo = DemoPreferences(MemoryPreferences())
        assertTrue(demo.takeOver(own, aside = "Mum\nOmar", people = sample))
        assertEquals(listOf("Mum", "Omar"), own.persons)
        assertEquals(sample, demo.persons)

        own.addPerson("Lina")
        demo.addPerson("Someone new")
        assertFalse(demo.takeOver(own, aside = "Mum\nOmar", people = sample))
        assertEquals(listOf("Mum", "Omar", "Lina"), own.persons)
        assertEquals(sample + "Someone new", demo.persons)
    }

    @Test
    fun `Demo mode switched on in this version has nothing to put back`() {
        val own = PersonalPreferences(MemoryPreferences()).also(::fill)
        val demo = DemoPreferences(MemoryPreferences())
        demo.reset(sample)
        assertFalse(demo.takeOver(own, aside = "", people = sample))
        assertFilled(own)
    }

    @Test
    fun `the user's people are never emptied because the demo file was lost`() {
        val own = PersonalPreferences(MemoryPreferences()).also(::fill)
        val demo = DemoPreferences(MemoryPreferences())
        assertTrue(demo.takeOver(own, aside = "", people = sample))
        assertFilled(own)
        assertEquals(sample, demo.persons)
        // Someone who had no people of their own before the update ends up with none again.
        val nobody = PersonalPreferences(MemoryPreferences()).apply { persons = sample }
        DemoPreferences(MemoryPreferences()).takeOver(nobody, aside = "", people = sample)
        assertEquals(emptyList<String>(), nobody.persons)
    }
}
