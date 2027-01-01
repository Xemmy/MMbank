package com.xemmy.mmbank.ui.screens.review

import com.xemmy.mmbank.domain.categorize.BacklogSorter
import com.xemmy.mmbank.domain.categorize.CategoryCoverage
import com.xemmy.mmbank.domain.categorize.CategoryCoverage.Step
import com.xemmy.mmbank.domain.categorize.MerchantType
import com.xemmy.mmbank.ui.util.Say
import com.xemmy.mmbank.ui.util.join
import com.xemmy.mmbank.ui.util.payments
import com.xemmy.mmbank.ui.util.shops

/*
 * The words of "Sort with the shop list" and "How well is sorting working", in the app language.
 */

/** What the shop list can place, above its groups. */
internal fun summaryLine(plan: BacklogSorter.Plan, say: Say = Say.English): String = when {
    plan.groups.isEmpty() && plan.unplacedRows == 0 && plan.heldBackRows == 0 ->
        say("sort_nothing_waiting", "Nothing is waiting for a category.")
    plan.groups.isEmpty() -> say("sort_cannot_place", "The shop list can't place any of the waiting payments.")
    else -> say(
        "sort_can_place",
        "%1\$s from %2\$s can be sorted now. Accepting a shop also files its future payments the same way. You can change any category later.",
        say.payments(plan.placedRows), say.shops(plan.groups.size),
    )
}

/** What was left alone and why, or "" when nothing was. */
internal fun footerLine(plan: BacklogSorter.Plan, say: Say = Say.English): String = say.join(
    listOfNotNull(
        if (plan.unplacedRows > 0) {
            say("sort_not_recognised", "Not recognised, still in To review: %1\$s", plan.unplacedRows.toString())
        } else {
            null
        },
        if (plan.heldBackRows > 0) {
            say("sort_left_alone", "Left alone (Pay Later splits and closed months): %1\$s", plan.heldBackRows.toString())
        } else {
            null
        },
    ),
)

/** "142 of 200 payments (71%) have a category." */
internal fun coverageSummary(report: CategoryCoverage.Report, say: Say = Say.English): String =
    if (report.total == 0) {
        say("coverage_nothing", "No spending to look at yet.")
    } else {
        say(
            "coverage_summary", "%1\$s of %2\$s payments (%3\$s) have a category.",
            report.sorted.toString(), report.total.toString(), "${Math.round(report.sorted * 100.0 / report.total)}%",
        )
    }

/** "Shop list: 40 (20%)". */
internal fun coverageStep(report: CategoryCoverage.Report, step: Step, say: Say = Say.English): String =
    say("coverage_step", "%1\$s: %2\$s (%3\$s)", stepLabel(step, say), report.count(step).toString(), "${report.percent(step)}%")

internal fun stepLabel(step: Step, say: Say = Say.English): String = when (step) {
    Step.YOUR_RULES -> say("coverage_step_yours", "Your choices and rules")
    Step.SHOP_LIST -> say("coverage_step_shop_list", "Shop list")
    Step.KEYWORD -> say("coverage_step_keyword", "Keyword guess")
    Step.AI -> say("coverage_step_ai", "AI")
    Step.PAY_LATER -> say("coverage_step_pay_later", "Pay Later purchase")
    Step.UNSORTED -> say("coverage_step_unsorted", "Not sorted")
}

/** "You moved Cafe shops to Coffee 3 times. Always file them there?" */
internal fun typeRuleOffer(row: TypeRuleRow, say: Say = Say.English): String = say(
    "coverage_rule_offer", "You moved shops of the type “%1\$s” to %2\$s %3\$s times. Always file them there?",
    shopTypeLabel(row.type, say), row.categoryName, row.count.toString(),
)

/** "Cafe: filed under Coffee". */
internal fun typeRuleLine(row: TypeRuleRow, say: Say = Say.English): String =
    say("coverage_rule_line", "%1\$s: filed under %2\$s", shopTypeLabel(row.type, say), row.categoryName)

/** The kind of shop, e.g. "Fast food". */
internal fun shopTypeLabel(type: MerchantType, say: Say = Say.English): String = when (type) {
    MerchantType.SUPERMARKET -> say("shop_type_supermarket", "Supermarket")
    MerchantType.CONVENIENCE -> say("shop_type_convenience", "Convenience")
    MerchantType.BAKERY -> say("shop_type_bakery", "Bakery")
    MerchantType.RESTAURANT -> say("shop_type_restaurant", "Restaurant")
    MerchantType.CAFE -> say("shop_type_cafe", "Cafe")
    MerchantType.FAST_FOOD -> say("shop_type_fast_food", "Fast food")
    MerchantType.FOOD_DELIVERY -> say("shop_type_food_delivery", "Food delivery")
    MerchantType.FUEL_STATION -> say("shop_type_fuel_station", "Fuel station")
    MerchantType.CAR_SERVICE -> say("shop_type_car_service", "Car service")
    MerchantType.PARKING -> say("shop_type_parking", "Parking")
    MerchantType.TOLL -> say("shop_type_toll", "Toll")
    MerchantType.TAXI_RIDE -> say("shop_type_taxi_ride", "Taxi ride")
    MerchantType.PUBLIC_TRANSPORT -> say("shop_type_public_transport", "Public transport")
    MerchantType.PHARMACY -> say("shop_type_pharmacy", "Pharmacy")
    MerchantType.CLINIC -> say("shop_type_clinic", "Clinic")
    MerchantType.HOSPITAL -> say("shop_type_hospital", "Hospital")
    MerchantType.DENTIST -> say("shop_type_dentist", "Dentist")
    MerchantType.OPTICIAN -> say("shop_type_optician", "Optician")
    MerchantType.GYM -> say("shop_type_gym", "Gym")
    MerchantType.SALON -> say("shop_type_salon", "Salon")
    MerchantType.CLOTHING -> say("shop_type_clothing", "Clothing")
    MerchantType.ELECTRONICS -> say("shop_type_electronics", "Electronics")
    MerchantType.HOME_FURNITURE -> say("shop_type_home_furniture", "Home furniture")
    MerchantType.DEPARTMENT_STORE -> say("shop_type_department_store", "Department store")
    MerchantType.ONLINE_MARKETPLACE -> say("shop_type_online_marketplace", "Online marketplace")
    MerchantType.BOOKS_STATIONERY -> say("shop_type_books_stationery", "Books and stationery")
    MerchantType.TOYS -> say("shop_type_toys", "Toys")
    MerchantType.CINEMA -> say("shop_type_cinema", "Cinema")
    MerchantType.STREAMING -> say("shop_type_streaming", "Streaming")
    MerchantType.GAMING -> say("shop_type_gaming", "Gaming")
    MerchantType.APP_STORE -> say("shop_type_app_store", "App store")
    MerchantType.AIRLINE -> say("shop_type_airline", "Airline")
    MerchantType.HOTEL -> say("shop_type_hotel", "Hotel")
    MerchantType.TRAVEL_AGENCY -> say("shop_type_travel_agency", "Travel agency")
    MerchantType.TELECOM -> say("shop_type_telecom", "Telecom")
    MerchantType.UTILITY -> say("shop_type_utility", "Utility")
    MerchantType.GOVERNMENT -> say("shop_type_government", "Government")
    MerchantType.EDUCATION -> say("shop_type_education", "Education")
    MerchantType.INSURANCE -> say("shop_type_insurance", "Insurance")
    MerchantType.CHARITY -> say("shop_type_charity", "Charity")
    MerchantType.MONEY_TRANSFER -> say("shop_type_money_transfer", "Money transfer")
    MerchantType.ATM -> say("shop_type_atm", "ATM")
}
