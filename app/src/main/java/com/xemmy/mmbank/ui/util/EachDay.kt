package com.xemmy.mmbank.ui.util

import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/**
 * The latest value again whenever the day changes ([today] is `AppContainer.today`). A page that
 * works out "this month", "due tomorrow" or "days left" from the date reads its main stream through
 * this, or it keeps yesterday's answer while it stays open over midnight.
 */
fun <T> Flow<T>.eachDay(today: Flow<LocalDate>): Flow<T> = combine(today) { value, _ -> value }
