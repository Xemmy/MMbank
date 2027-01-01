package com.xemmy.mmbank.domain.notify

/**
 * Every kind of alert MMbank posts (J1, 0.158.0). A tap on an alert opens the screen its
 * kind maps to in [com.xemmy.mmbank.ui.navigation.AlertRoutes]; the kind travels in the
 * tap's intent by [name], so renaming an entry only breaks taps on alerts already showing.
 */
enum class AlertKind {
    BILL,
    CARD_DUE,
    DAILY_BUDGET,
    CATEGORY_CAP,
    SUBSCRIPTION,
    UNUSUAL_CHARGE,
    WEEKLY_DIGEST,
    SPEND_DAY,
    PAYDAY,
    NEW_PAYMENT,
    PAY_LATER_DUE,
    LOAN_DUE,
    ;

    companion object {
        /** The kind written as [name], or null for anything else (a missing or forged extra). */
        fun fromName(name: String?): AlertKind? = entries.firstOrNull { it.name == name }
    }
}
