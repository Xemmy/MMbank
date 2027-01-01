package com.xemmy.mmbank.util

import java.util.concurrent.ConcurrentHashMap

/**
 * Remembers what [compute] answered for each text, up to [limit] of them. For pure questions about a
 * shop's name ("which brand is this?"): the same few hundred names come back thousands of times in one
 * history, and working the answer out means normalizing the text or trying a list of patterns.
 *
 * Any thread may ask. When it is full it starts again rather than tracking what is oldest.
 */
class Remembered<T : Any>(private val limit: Int = 2_000, private val compute: (String) -> T) {

    private val answers = ConcurrentHashMap<String, T>()

    fun of(text: String): T {
        answers[text]?.let { return it }
        val answer = compute(text)
        if (answers.size >= limit) answers.clear()
        answers[text] = answer
        return answer
    }
}
