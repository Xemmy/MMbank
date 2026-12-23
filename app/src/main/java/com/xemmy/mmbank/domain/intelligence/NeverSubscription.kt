package com.xemmy.mmbank.domain.intelligence

import com.xemmy.mmbank.ui.util.Say

/**
 * Merchants that repeat constantly without being subscriptions: taxis, food
 * delivery, supermarkets, fuel. Matched on the lower-cased merchant text; the
 * radar skips them and the "Why isn't it detected?" list says why.
 * Real subscriptions from the same brands (Careem Plus, Uber One) are let through.
 */
object NeverSubscription {

    private data class Rule(val key: String, val label: String, val pattern: Regex)

    private fun rule(key: String, label: String, pattern: String) = Rule(key, label, Regex(pattern, RegexOption.IGNORE_CASE))

    // Order matters: "Careem Food" is food delivery, not a ride.
    private val RULES = listOf(
        rule("never_food_delivery", "Food delivery", "talabat|delivery hero|deliveroo|zomato|instashop|noon food|keeta|foodpanda|careem food"),
        rule("never_rides", "Ride-hailing", "careem(?!\\s*(plus|food))|\\buber(?!\\s*(one|eats))\\b|\\bbolt\\b|\\byango\\b|\\btaxi\\b"),
        rule("never_groceries", "Groceries", "carrefour|\\blulu\\b|spinneys|waitrose|union ?coop|choithrams|supermarket|hypermarket|grocer"),
        rule("never_fuel", "Fuel", "\\badnoc\\b|\\benoc\\b|\\beppco\\b|petrol|\\bfuel\\b"),
        rule(
            "never_outing", "Outing or entertainment venue",
            "theme ?park|ferrari world|warner bros|seaworld|amusement|playground|play ?area|boo ?boo|kidzania|\\bkids?\\b|" +
                "cinema|\\bvox\\b|reel cinemas|\\bnovo\\b",
        ),
        rule("never_restaurant", "Restaurant or cafe", "restaurant|resturant|\\bcafe\\b|café|coffee|\\bbeanz\\b|starbucks|bakery|pizza|burger|shawarma"),
        rule("never_beauty", "Beauty or retail", "sephora|beauty|salon|\\bspa\\b|pharmacy"),
        rule("never_healthcare", "Healthcare visit", "clinic|medical|hospital|dental|\\bdr\\.? "),
        rule("never_rides", "Ride-hailing", "\\bubr\\b"),
        // Monthly Tabby installments repeat to the day and amount, yet are a split purchase
        // (see Pay Later). Tabby+ / Tamara Smart, the paid memberships, are let through.
        rule("never_pay_later", "Pay Later installment", "\\btabby\\b(?!\\s*(?:\\+|plus\\b))|\\btamara\\b(?!\\s*(?:\\+|plus\\b|smart\\b))|\\bpostpay\\b|\\bspotii\\b"),
    )

    /** The string keys behind the reasons (checked in both languages). */
    internal val REASON_KEYS: Set<String> = RULES.mapTo(sortedSetOf()) { it.key }

    /** "Ride-hailing, not a subscription" style text, or null when the merchant may be a subscription. */
    fun reasonFor(merchant: String?, say: Say = Say.English): String? {
        val name = merchant?.trim().orEmpty()
        if (name.isEmpty()) return null
        if (BillDetector.isBiller(name)) return say("never_bill", "Utility or telecom bill, see Bills")
        return RULES.firstOrNull { it.pattern.containsMatchIn(name) }?.let { say(it.key, "${it.label}, not a subscription") }
    }
}
