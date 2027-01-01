package com.xemmy.mmbank.ui.screens.review

/**
 * True the moment a Review queue that had items during this visit
 * ([peakThisVisit] > 0) reaches zero, once per visit. Opening an already-empty
 * queue (peak 0) never celebrates.
 */
fun clearedNow(peakThisVisit: Int, current: Int, alreadyCelebrated: Boolean): Boolean =
    peakThisVisit > 0 && current == 0 && !alreadyCelebrated
