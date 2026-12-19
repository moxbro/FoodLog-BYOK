package de.mox.foodlog.ui.today

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.mox.foodlog.R
import de.mox.foodlog.ui.components.BurnLine
import de.mox.foodlog.util.BurnDay
import de.mox.foodlog.util.BurnWeek
import de.mox.foodlog.util.burnTarget
import java.time.LocalDate
import java.util.Date
import kotlin.math.abs
import kotlin.math.roundToInt

data class BurnInfo(
    val day: LocalDate,
    val burned: Int,
    val active: Int?,
    /** Expected total at midnight and resting energy per day; only for today, once the basal rate is known. */
    val forecast: Int?,
    val basalPerDay: Int?,
    val at: Long,
    /** App name to its kcal. */
    val sources: List<Pair<String, Int>>,
    val before: Map<LocalDate, BurnDay>,
)

private fun signed(v: Int) = (if (v > 0) "+" else if (v < 0) "\u2212" else "") + abs(v)

/** Card behind the burn bar; the web app's burnCardView() shows the same rows. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BurnCardDialog(info: BurnInfo, eaten: Int, goal: Int, week: BurnWeek, offset: Int?, onDismiss: () -> Unit) {
    val isToday = info.day == LocalDate.now()
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    // Slides up from the bottom; swiping down closes it.
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.burn_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (isToday) {
                    val time = DateFormat.getTimeFormat(LocalContext.current).format(Date(info.at))
                    Text(stringResource(R.string.burn_at, time), style = MaterialTheme.typography.labelMedium, color = muted)
                }
                IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, contentDescription = stringResource(R.string.burn_close)) }
            }
            val target = burnTarget(info.burned, info.forecast, isToday, offset)
            BurnLine(eaten, info.burned, info.forecast, target = target)
            Text(
                listOfNotNull(
                    "${stringResource(R.string.stat_eaten)} $eaten",
                    "${stringResource(R.string.stat_burned)} ${info.burned}",
                    info.forecast?.let { stringResource(R.string.burn_forecast, it) },
                ).joinToString("  \u00b7  "),
                style = MaterialTheme.typography.labelMedium, color = muted,
            )
            BurnRow("\u2696\ufe0f", stringResource(R.string.burn_row_balance), signed(eaten - info.burned), stringResource(R.string.burn_row_balance_sub))
            if (target != null && offset != null) {
                val room = target - eaten
                BurnRow(
                    "\ud83d\udfe2", stringResource(if (room >= 0) R.string.burn_row_target else R.string.burn_row_target_over), "${abs(room)}",
                    stringResource(R.string.burn_row_target_sub, target, signed(offset)),
                )
            }
            val left = goal - eaten
            if (goal > 0) {
                BurnRow(
                    "\ud83c\udfaf", stringResource(if (left >= 0) R.string.burn_row_goal else R.string.burn_row_goal_over), "${abs(left)}",
                    info.forecast?.let { stringResource(R.string.burn_row_goal_then, signed(goal - it)) } ?: stringResource(R.string.burn_row_goal_value, goal),
                )
            }
            info.forecast?.let { forecast ->
                val room = forecast - eaten
                BurnRow(
                    "\ud83c\udfc1", stringResource(if (room >= 0) R.string.burn_row_forecast else R.string.burn_row_forecast_over), "${abs(room)}",
                    stringResource(R.string.burn_row_forecast_sub, forecast),
                )
            }
            info.active?.let { active ->
                BurnRow(
                    "\ud83d\udd25", stringResource(R.string.burn_row_basal), "${(info.burned - active).coerceAtLeast(0)}",
                    info.basalPerDay?.let { stringResource(R.string.burn_row_basal_sub, it) },
                )
                BurnRow(
                    "\ud83c\udfc3", stringResource(R.string.burn_row_active), "$active",
                    week.activeAverage?.let { stringResource(R.string.burn_row_active_sub, it) },
                )
            }
            if (week.days > 0) {
                BurnRow(
                    "\ud83d\udcc5", stringResource(R.string.burn_row_week), signed(week.balance),
                    stringResource(
                        R.string.burn_row_week_sub, week.days, signed((week.balance / week.days.toFloat()).roundToInt()),
                        String.format(java.util.Locale.getDefault(), "%.1f", abs(week.balance) / 7700.0),
                    ),
                )
            }
            if (info.sources.isNotEmpty()) {
                val sources = info.sources.joinToString { "${it.first} ${it.second} kcal" }
                Text(
                    stringResource(R.string.burn_source, sources) + if (info.forecast != null) " " + stringResource(R.string.burn_how) else "",
                    style = MaterialTheme.typography.bodySmall, color = muted,
                )
            }
        }
    }
}

@Composable
private fun BurnRow(icon: String, label: String, value: String, sub: String?) {
    Row {
        Text(icon, modifier = Modifier.width(30.dp))
        Column(Modifier.weight(1f)) {
            Row(Modifier.fillMaxWidth()) {
                Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Text(value, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
            }
            sub?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}
