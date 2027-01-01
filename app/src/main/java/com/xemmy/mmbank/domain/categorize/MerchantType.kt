package com.xemmy.mmbank.domain.categorize

import com.xemmy.mmbank.domain.advice.SpendKind
import com.xemmy.mmbank.domain.model.SpendingCategory

/**
 * What kind of place a merchant is. Finer than [SpendingCategory]: a café and a restaurant are
 * both dining today, but a user may one day file them apart, so the shop list stores the type and
 * this table turns it into the broad category the app already has.
 *
 * Every type maps onto an existing category, so no new category has to exist for a guess to land.
 */
enum class MerchantType(val category: SpendingCategory, val kind: SpendKind) {
    SUPERMARKET(SpendingCategory.GROCERIES, SpendKind.NEED),
    CONVENIENCE(SpendingCategory.GROCERIES, SpendKind.NEED),
    BAKERY(SpendingCategory.GROCERIES, SpendKind.NEED),
    RESTAURANT(SpendingCategory.DINING, SpendKind.WANT),
    CAFE(SpendingCategory.DINING, SpendKind.WANT),
    FAST_FOOD(SpendingCategory.DINING, SpendKind.WANT),
    FOOD_DELIVERY(SpendingCategory.DINING, SpendKind.WANT),
    FUEL_STATION(SpendingCategory.FUEL, SpendKind.NEED),
    CAR_SERVICE(SpendingCategory.TRANSPORT, SpendKind.NEED),
    PARKING(SpendingCategory.TRANSPORT, SpendKind.NEED),
    TOLL(SpendingCategory.TRANSPORT, SpendKind.NEED),
    TAXI_RIDE(SpendingCategory.TRANSPORT, SpendKind.NEED),
    PUBLIC_TRANSPORT(SpendingCategory.TRANSPORT, SpendKind.NEED),
    PHARMACY(SpendingCategory.HEALTH, SpendKind.NEED),
    CLINIC(SpendingCategory.HEALTH, SpendKind.NEED),
    HOSPITAL(SpendingCategory.HEALTH, SpendKind.NEED),
    DENTIST(SpendingCategory.HEALTH, SpendKind.NEED),
    OPTICIAN(SpendingCategory.HEALTH, SpendKind.NEED),
    GYM(SpendingCategory.HEALTH, SpendKind.WANT),
    SALON(SpendingCategory.SHOPPING, SpendKind.WANT),
    CLOTHING(SpendingCategory.SHOPPING, SpendKind.WANT),
    ELECTRONICS(SpendingCategory.SHOPPING, SpendKind.WANT),
    HOME_FURNITURE(SpendingCategory.SHOPPING, SpendKind.WANT),
    DEPARTMENT_STORE(SpendingCategory.SHOPPING, SpendKind.WANT),
    ONLINE_MARKETPLACE(SpendingCategory.SHOPPING, SpendKind.WANT),
    BOOKS_STATIONERY(SpendingCategory.SHOPPING, SpendKind.WANT),
    TOYS(SpendingCategory.SHOPPING, SpendKind.WANT),
    CINEMA(SpendingCategory.ENTERTAINMENT, SpendKind.WANT),
    STREAMING(SpendingCategory.ENTERTAINMENT, SpendKind.WANT),
    GAMING(SpendingCategory.ENTERTAINMENT, SpendKind.WANT),
    APP_STORE(SpendingCategory.ENTERTAINMENT, SpendKind.WANT),
    AIRLINE(SpendingCategory.TRAVEL, SpendKind.WANT),
    HOTEL(SpendingCategory.TRAVEL, SpendKind.WANT),
    TRAVEL_AGENCY(SpendingCategory.TRAVEL, SpendKind.WANT),
    TELECOM(SpendingCategory.UTILITIES, SpendKind.NEED),
    UTILITY(SpendingCategory.UTILITIES, SpendKind.NEED),
    GOVERNMENT(SpendingCategory.FEES, SpendKind.NEED),
    EDUCATION(SpendingCategory.OTHER, SpendKind.NEED),
    INSURANCE(SpendingCategory.OTHER, SpendKind.NEED),
    CHARITY(SpendingCategory.OTHER, SpendKind.WANT),
    MONEY_TRANSFER(SpendingCategory.TRANSFERS, SpendKind.NEED),
    ATM(SpendingCategory.TRANSFERS, SpendKind.NEED),
    ;

    /**
     * The category to guess. [SpendingCategory.OTHER] (education, insurance, charity) has no
     * place of its own yet, so it is not a guess at all and the row stays for the user.
     */
    val guessedCategory: SpendingCategory?
        get() = category.takeUnless { it == SpendingCategory.OTHER }
}
