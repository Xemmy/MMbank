package com.xemmy.mmbank.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A screen shows and changes the side it is on (0.202.0): what the user told the app about their own money and
 * people ([com.xemmy.mmbank.data.prefs.PersonalPreferences]) is read through `container.shownPreferences`, which is
 * Demo mode's own set while Demo mode is on. `container.preferences` there would show the user's people among the
 * sample data, or keep a person typed while trying the app out.
 */
class DemoSideTest {

    private val source = listOf("src/main/java/com/xemmy/mmbank", "app/src/main/java/com/xemmy/mmbank").map(::File).first { it.isDirectory }

    /** Everything a screen may ask [com.xemmy.mmbank.data.prefs.PersonalPreferences] for. */
    private val personal: List<String> = File(source, "data/prefs/PersonalPreferences.kt").readText()
        .substringBefore("private companion object")
        .let { Regex("""\n {4}(?:var|val|fun) (\w+)""").findAll(it).map { m -> m.groupValues[1] }.toList() }

    /** Uses of the user's own set, as "File:line name"; an alias (`val prefs = container.preferences`) counts too. */
    private fun offenders(file: String, text: String): List<String> {
        val aliases = Regex("""(\w+)\s*=\s*(?:\w+\.)*container\.preferences\b(?![.:])""").findAll(text).map { it.groupValues[1] }.toSet()
        val holder = (listOf("container\\.preferences") + aliases.map { "(?<![\\w.])$it" }).joinToString("|")
        val use = Regex("(?:$holder)(?:\\.|::)(${personal.joinToString("|")})\\b")
        return text.lines().flatMapIndexed { i, line -> use.findAll(line).map { "$file:${i + 1} ${it.groupValues[1]}" } }
    }

    @Test
    fun everyScreenReadsTheSideItIsOn() {
        assertTrue(personal.size > 20 && "persons" in personal && "addPerson" in personal && "monthlySpendBudget" in personal)
        val files = File(source, "ui").walkTopDown().filter { it.extension == "kt" }.toList()
        assertTrue(files.size > 100)
        assertEquals(emptyList<String>(), files.flatMap { offenders(it.nameWithoutExtension, it.readText()) })
    }

    @Test
    fun theCheckSeesEveryWayOfGettingItWrong() {
        assertEquals(listOf("A:1 persons"), offenders("A", "val people = container.preferences.persons"))
        assertEquals(listOf("A:1 addPerson"), offenders("A", "person?.let(container.preferences::addPerson)"))
        assertEquals(listOf("A:2 defaultPerson"), offenders("A", "val prefs = container.preferences\nprefs.defaultPerson = null"))
        assertEquals(emptyList<String>(), offenders("A", "val prefs = container.shownPreferences\nprefs.persons\ncontainer.preferences.demoModeEnabled"))
    }
}
