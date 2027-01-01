package com.xemmy.mmbank.ui.screens.goals

import java.math.BigDecimal

/**
 * True when adding [added] to a goal at [current] takes it from below its
 * [target] to at or past it: the moment to celebrate. A goal that was already
 * reached, a non-positive amount or a goal with no target never celebrates, so
 * opening the screen on a finished goal stays quiet.
 */
fun reachesTarget(current: BigDecimal, added: BigDecimal, target: BigDecimal): Boolean =
    target.signum() > 0 && added.signum() > 0 && current < target && current + added >= target
