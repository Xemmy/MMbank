package com.xemmy.mmbank.domain.model

/**
 * How much the app animates (Settings → Appearance → Motion). FULL is the
 * playful default: amounts count up, charts sweep in, rows slide in, confetti
 * on milestones. SUBTLE keeps only short fades, chart reveals and progress
 * fills. OFF draws everything in its final state. The phone's "Remove
 * animations" setting always wins ([effective]).
 */
enum class MotionLevel(val displayName: String, val description: String) {
    FULL("Full", "Counting numbers, growing charts, confetti on milestones"),
    SUBTLE("Subtle", "Short fades and chart reveals only"),
    OFF("Off", "No animations"),
    ;

    companion object {
        /** Parses a stored pref value; anything missing or unknown falls back to [FULL]. */
        fun fromStored(value: String?): MotionLevel = entries.firstOrNull { it.name == value } ?: FULL

        /** The level actually used: [OFF] whenever the system's "Remove animations" is on. */
        fun effective(preference: MotionLevel, systemReduceMotion: Boolean): MotionLevel =
            if (systemReduceMotion) OFF else preference
    }
}
