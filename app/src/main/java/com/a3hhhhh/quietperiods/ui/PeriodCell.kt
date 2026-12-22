package com.a3hhhhh.quietperiods.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.a3hhhhh.quietperiods.data.CollegePeriod
import com.a3hhhhh.quietperiods.data.TimetableGrid

private val PeriodRed = Color(0xFFD32F2F) // single accent: DND on only
private val PeriodFreeGray = Color(0xFFE0E0E0)
private val PeriodLockedGrey = Color(0xFF9E9E9E)

/**
 * One tappable class-period cell (50 minutes).
 * Red = DND on during this period, light gray = free/normal.
 * Always-free periods (P6/P8 daily, P5 Thu/Fri) render grey "FREE" and
 * tapping them does nothing — they can never become DND.
 */
@Composable
fun PeriodCell(
    modifier: Modifier = Modifier,
    day: Int,
    period: CollegePeriod,
    isRed: Boolean,
    onClick: () -> Unit
) {
    val locked = TimetableGrid.isPeriodAlwaysFree(day, period.number)
    Box(
        modifier
            .padding(horizontal = 2.dp)
            .height(38.dp)
            .background(
                when {
                    locked -> PeriodLockedGrey.copy(alpha = 0.18f)
                    isRed -> PeriodRed
                    else -> PeriodFreeGray
                }
            )
            .clickable(enabled = !locked) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        if (locked) {
            Text("FREE", style = MaterialTheme.typography.labelSmall, color = PeriodLockedGrey)
        }
    }
}
