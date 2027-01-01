package com.xemmy.mmbank.domain.notify

/**
 * What tells one alert in the phone's list from another (0.201.0): its kind and what it is about
 * (a payment's key, a row's id, or nothing when only one of its kind shows at a time). The same
 * tag replaces the earlier alert. It took numbers before, one hundred per kind, so the reminder of
 * bill 101 replaced the one of card 1.
 */
data class AlertTag(val kind: AlertKind, val about: String = "") {

    /** As Android keeps it. */
    val text: String get() = "${kind.name}$SEPARATOR$about"

    companion object {
        private const val SEPARATOR = "/"

        /** The tag written as [text], or null for one MMbank no longer writes. */
        fun parse(text: String?): AlertTag? {
            if (text == null || SEPARATOR !in text) return null
            val kind = AlertKind.fromName(text.substringBefore(SEPARATOR)) ?: return null
            return AlertTag(kind, text.substringAfter(SEPARATOR))
        }
    }
}
