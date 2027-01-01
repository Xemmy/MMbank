package com.xemmy.mmbank.ui.designsystem

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import com.xemmy.mmbank.R
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.xemmy.mmbank.domain.filter.PeriodUnit
import com.xemmy.mmbank.domain.filter.PeriodWindow
import com.xemmy.mmbank.ui.theme.MMTheme
import com.xemmy.mmbank.ui.util.periodLabel
import com.xemmy.mmbank.ui.util.rememberSay
import com.xemmy.mmbank.ui.util.stringResource
import java.time.LocalDate

/**
 * The one period control: Week · Month · Year · All time, a ‹ label › stepper and "…" for Last
 * 3/6/12 months and a custom range. Stateless: the caller owns the [PeriodWindow].
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PeriodBar(
    window: PeriodWindow,
    today: LocalDate,
    onUnit: (PeriodUnit) -> Unit,
    onWindow: (PeriodWindow) -> Unit,
    onPickCustom: () -> Unit,
    modifier: Modifier = Modifier,
    /** Extra rows for the ⋯ sheet (e.g. a screen-specific switch), after an "Options" label. */
    sheetOptions: (@Composable ColumnScope.(close: () -> Unit) -> Unit)? = null,
) {
    var moreOpen by remember { mutableStateOf(false) }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        // Wraps instead of running off a narrow phone or with large text.
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            listOf(
                R.string.quick_split_dialog_week to PeriodUnit.WEEK,
                R.string.quick_split_dialog_month to PeriodUnit.MONTH,
                R.string.period_year to PeriodUnit.YEAR,
                R.string.period_all to PeriodUnit.ALL,
            ).forEach { (label, unit) ->
                MMFilterChip(label = stringResource(label), selected = window.unit == unit, onClick = { onUnit(unit) })
            }
            MMIconFilterChip(
                icon = Icons.Filled.MoreHoriz,
                contentDescription = stringResource(R.string.cd_more_periods_and_options),
                selected = window.unit == PeriodUnit.CUSTOM,
                onClick = { moreOpen = true },
            )
        }
        if (window.unit != PeriodUnit.ALL) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { onWindow(window.previous()) }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = stringResource(R.string.cd_previous_period))
                }
                val periodText = periodLabel(window, today, rememberSay())
                val periodDesc = stringResource(R.string.cd_period_label, periodText)
                Text(
                    periodText,
                    style = MaterialTheme.typography.titleSmall,
                    color = MMTheme.colors.textPrimary,
                    modifier = Modifier
                        .weight(1f)
                        .semantics { contentDescription = periodDesc },
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                IconButton(onClick = { onWindow(window.next()) }, enabled = window.canGoNext(today)) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = stringResource(R.string.cd_next_period))
                }
            }
        }
    }
    if (moreOpen) {
        MMBottomSheet(onDismiss = { moreOpen = false }) {
            val weekStart = window.weekStart
            listOf(
                3 to R.string.period_last_3_months,
                6 to R.string.period_last_6_months,
                12 to R.string.period_last_12_months,
            ).forEach { (n, title) ->
                ListRow(
                    title = stringResource(title),
                    onClick = {
                        onWindow(PeriodWindow.lastMonths(n, today, weekStart))
                        moreOpen = false
                    },
                )
            }
            ListRow(
                title = stringResource(R.string.period_custom_range),
                onClick = {
                    moreOpen = false
                    onPickCustom()
                },
            )
            if (sheetOptions != null) {
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                Text(
                    stringResource(R.string.period_options),
                    style = MaterialTheme.typography.labelLarge,
                    color = MMTheme.colors.textSecondary,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                sheetOptions { moreOpen = false }
            }
        }
    }
}
