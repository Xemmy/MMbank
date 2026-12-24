package com.xemmy.mmbank.ui.util

/*
 * A number with its noun: "1 day", "5 days". Arabic changes the noun with the number (يومين,
 * 5 أيام, 12 يومًا, 100 يوم), so a sentence takes the two together as one value ("in %1$s") and never
 * writes the noun itself ("in %1$s days"). The Arabic forms are the ones that follow a preposition:
 * word the sentence around them with خلال / قبل / بعد / منذ / نحو.
 */

/** "1 day", "5 days". */
fun Say.days(count: Number): String = counted("count_days", count.toInt(), "%1\$s day", "%1\$s days")

/** "1 payment", "14 payments". */
fun Say.payments(count: Number): String = counted("count_payments", count.toInt(), "%1\$s payment", "%1\$s payments")

/** "1 shop", "3 shops". */
fun Say.shops(count: Number): String = counted("count_shops", count.toInt(), "%1\$s shop", "%1\$s shops")

/** "1 week", "13 weeks". */
fun Say.weeks(count: Number): String = counted("count_weeks", count.toInt(), "%1\$s week", "%1\$s weeks")

/** "1 month", "6 months". */
fun Say.months(count: Number): String = counted("count_months", count.toInt(), "%1\$s month", "%1\$s months")

/** "1 year", "3 years". */
fun Say.years(count: Number): String = counted("count_years", count.toInt(), "%1\$s year", "%1\$s years")
