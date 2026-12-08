package com.xemmy.mmbank.domain.advice

enum class Household { SOLO, DEPENDENTS }

enum class IncomeType { FIXED, VARIABLE }

/**
 * The few things bank messages cannot show, answered by the user (all optional, all on the
 * phone). Everything unknown falls back to a careful default, so skipping the questions
 * still gives sensible advice.
 */
data class AdviceProfile(
    val household: Household? = null,
    /** Whether the residence visa depends on the current job; null = not answered. */
    val visaTiedToJob: Boolean? = null,
    val incomeType: IncomeType? = null,
    /** The user's own emergency-fund target in months of needs; null = use [suggestedMonths]. */
    val emergencyMonthsTarget: Int? = null,
) {
    val isEmpty: Boolean get() = this == AdviceProfile()

    /**
     * Months of essential spending to hold: 3, +3 when the visa is tied to the job (or the answer
     * is unknown: a job loss would also cost the visa), +2 with dependents, +2 for variable income;
     * between 3 and 12. Nothing answered gives 6.
     */
    fun suggestedMonths(): Int {
        var months = 3
        if (visaTiedToJob != false) months += 3
        if (household == Household.DEPENDENTS) months += 2
        if (incomeType == IncomeType.VARIABLE) months += 2
        return months.coerceIn(MIN_MONTHS, MAX_MONTHS)
    }

    /** The target in force: the user's own, else the suggestion. */
    fun targetMonths(): Int = emergencyMonthsTarget ?: suggestedMonths()

    /** The target in money: [targetMonths] times a typical month of needs; null when there are no needs to size it from. */
    fun targetAmount(medianNeed: Double): Double? = if (medianNeed > 0.0) targetMonths() * medianNeed else null

    /** Compact storage form, e.g. `h=D;v=1;i=V;e=9`; unanswered fields are left out. */
    fun encode(): String = buildList {
        household?.let { add("h=${if (it == Household.DEPENDENTS) "D" else "S"}") }
        visaTiedToJob?.let { add("v=${if (it) "1" else "0"}") }
        incomeType?.let { add("i=${if (it == IncomeType.VARIABLE) "V" else "F"}") }
        emergencyMonthsTarget?.let { add("e=$it") }
    }.joinToString(";")

    companion object {
        const val MIN_MONTHS = 3
        const val MAX_MONTHS = 12

        /** Accepted range for a typed-in target. */
        val TARGET_RANGE = 1..24

        /** Never throws: anything unreadable is simply "not answered". */
        fun decode(raw: String?): AdviceProfile {
            if (raw.isNullOrBlank()) return AdviceProfile()
            val values = raw.split(';').mapNotNull { part ->
                val i = part.indexOf('=')
                if (i <= 0) null else part.substring(0, i).trim() to part.substring(i + 1).trim()
            }.toMap()
            return AdviceProfile(
                household = when (values["h"]) {
                    "D" -> Household.DEPENDENTS
                    "S" -> Household.SOLO
                    else -> null
                },
                visaTiedToJob = when (values["v"]) {
                    "1" -> true
                    "0" -> false
                    else -> null
                },
                incomeType = when (values["i"]) {
                    "V" -> IncomeType.VARIABLE
                    "F" -> IncomeType.FIXED
                    else -> null
                },
                emergencyMonthsTarget = values["e"]?.toIntOrNull()?.takeIf { it in TARGET_RANGE },
            )
        }
    }
}
