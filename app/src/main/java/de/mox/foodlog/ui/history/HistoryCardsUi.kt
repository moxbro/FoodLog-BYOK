package de.mox.foodlog.ui.history

import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.mox.foodlog.ui.hasAllMacros
import de.mox.foodlog.R
import de.mox.foodlog.data.db.Meal
import de.mox.foodlog.ui.components.FoodCard
import de.mox.foodlog.ui.emoji
import de.mox.foodlog.ui.labelRes
import de.mox.foodlog.ui.theme.nutrients
import de.mox.foodlog.util.DayAgg
import de.mox.foodlog.util.DayStatus
import de.mox.foodlog.util.HistoryCards
import de.mox.foodlog.util.HistoryStats
import de.mox.foodlog.util.LoggedMealStat
import de.mox.foodlog.util.MacroMix
import de.mox.foodlog.util.MealTypeStat
import de.mox.foodlog.util.StatsRange
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as DateTextStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/** The range chosen in any card; it applies to every card that has the switch. */
val LocalStatsRange = androidx.compose.runtime.compositionLocalOf<androidx.compose.runtime.MutableState<StatsRange>> { error("no stats range") }

/** Title row of a card with the switch between the last 7 days, 30 days and all time. */
@Composable
private fun RangeCard(title: String, content: @Composable (StatsRange) -> Unit) {
    var range by LocalStatsRange.current
    FoodCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            // Title on its own line: three choices next to it would squeeze it on a narrow screen.
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            RangeToggle(range) { range = it }
            content(range)
        }
    }
}

@Composable
private fun RangeToggle(range: StatsRange, onChange: (StatsRange) -> Unit) {
    Row(Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(3.dp)) {
        StatsRange.entries.forEach { r ->
            val on = r == range
            Text(
                stringResource(when (r) { StatsRange.WEEK -> R.string.range_week; StatsRange.MONTH -> R.string.range_month; StatsRange.ALL -> R.string.range_all }),
                Modifier.clip(CircleShape).background(if (on) MaterialTheme.colorScheme.primary else Color.Transparent)
                    .clickable { onChange(r) }.padding(horizontal = 8.dp, vertical = 6.dp),
                fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** The three nutrient colours as a bar. [fraction] shortens the bar for smaller amounts. */
@Composable
private fun MacroBar(mix: MacroMix, fraction: Float = 1f, height: Int = 10) {
    val c = MaterialTheme.nutrients
    val stacked = de.mox.foodlog.ui.LocalTrackedNutrients.current.hasAllMacros
    Row(Modifier.fillMaxWidth(fraction.coerceIn(0.04f, 1f)).height(height.dp).clip(RoundedCornerShape(height.dp))) {
        if (mix.isEmpty) Box(Modifier.weight(1f).fillMaxHeight().background(c.track))
        else if (!stacked) Box(Modifier.weight(1f).fillMaxHeight().background(c.kcal))
        else listOf(mix.carbs to c.carbs, mix.protein to c.protein, mix.fat to c.fat).forEach { (share, color) ->
            if (share > 0f) Box(Modifier.weight(share).fillMaxHeight().background(color))
        }
    }
}

@Composable
private fun MacroKey() {
    if (!de.mox.foodlog.ui.LocalTrackedNutrients.current.hasAllMacros) return
    val c = MaterialTheme.nutrients
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        listOf(R.string.nutrient_carbs to c.carbs, R.string.nutrient_protein to c.protein, R.string.nutrient_fat to c.fat).forEach { (label, color) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Box(Modifier.size(9.dp).background(color, CircleShape))
                Text(stringResource(label), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun mealColor(meal: Meal): Color {
    val c = MaterialTheme.nutrients
    return when (meal) { Meal.BREAKFAST -> c.carbs; Meal.LUNCH -> c.kcal; Meal.DINNER -> c.fat; Meal.SNACK -> c.fiber }
}

private fun kcalText(v: Number) = String.format(Locale.getDefault(), "%,d", v.toInt())

/** The three biggest single meals; the coloured bars are as long as the meal is big compared to the biggest. */
@Composable
fun TopMealsCard(meals: List<LoggedMealStat>, today: LocalDate, locale: Locale) {
    RangeCard(stringResource(R.string.stats_top_meals)) { range ->
        val top = remember(meals, today, range) { HistoryCards.topMeals(meals, today, range.days) }
        val f = remember(locale) { DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "dMMM"), locale) }
        val medals = listOf("🥇", "🥈", "🥉")
        top.forEachIndexed { i, m ->
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(medals[i], fontSize = 22.sp)
                    Column(Modifier.weight(1f)) {
                        Text(m.title.take(80), fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text("${m.date.format(f)} · ${stringResource(m.meal.labelRes())}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text("${m.kcal.roundToInt()} ${stringResource(R.string.unit_kcal)}", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                }
                MacroBar(m.mix, (m.kcal / top.first().kcal).toFloat())
            }
        }
        if (top.isEmpty()) Text("–", color = MaterialTheme.colorScheme.onSurfaceVariant)
        MacroKey()
    }
}

/** Average energy per kind of meal with a nutrient bar, plus a strip plot that shows every day as a dot. */
@Composable
fun MealKcalCard(meals: List<LoggedMealStat>, today: LocalDate) {
    RangeCard(stringResource(R.string.history_meal_kcal)) { range ->
        val stats = remember(meals, today, range) { HistoryCards.mealTypeStats(meals, today, range.days) }
        if (stats.isEmpty()) { Text("–", color = MaterialTheme.colorScheme.onSurfaceVariant); return@RangeCard }
        val maxAvg = stats.maxOf { it.average }.coerceAtLeast(1)
        stats.forEach { s ->
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(9.dp).background(mealColor(s.meal), CircleShape))
                    Text("${s.meal.emoji()} ${stringResource(s.meal.labelRes())}", Modifier.weight(1f).padding(start = 6.dp))
                    Text("${s.average} ${stringResource(R.string.unit_kcal)}", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                }
                MacroBar(s.mix, s.average.toFloat() / maxAvg)
            }
        }
        MacroKey()
        Text(stringResource(R.string.stats_spread_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        StripPlot(stats)
    }
}

@Composable
private fun StripPlot(stats: List<MealTypeStat>) {
    val measurer = rememberTextMeasurer()
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val text = MaterialTheme.colorScheme.onSurface
    val grid = MaterialTheme.colorScheme.outlineVariant
    val colors = stats.map { mealColor(it.meal) }
    val labels = stats.map { "${it.meal.emoji()} ${stringResource(it.meal.labelRes())}" }
    val axisMax = max(1000, (ceil((stats.maxOf { it.perDay.last() }) / 500.0) * 500).toInt())
    val style = TextStyle(fontSize = 11.sp, color = muted)
    val labelStyle = TextStyle(fontSize = 12.sp, color = muted)
    Canvas(Modifier.fillMaxWidth().height((stats.size * 40 + 20).dp)) {
        val rowH = 40.dp.toPx()
        val left = 96.dp.toPx()
        val pw = size.width - left - 8.dp.toPx()
        fun x(v: Float) = left + v / axisMax * pw
        for (t in 0..axisMax step 500) {
            drawLine(grid, Offset(x(t.toFloat()), 0f), Offset(x(t.toFloat()), rowH * stats.size), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 8f)))
            val r = measurer.measure("$t", style)
            drawText(r, topLeft = Offset(x(t.toFloat()) - r.size.width / 2f, rowH * stats.size + 3.dp.toPx()))
        }
        val dotAlpha = if (stats.any { it.perDay.size > 60 }) 0.35f else 0.6f
        stats.forEachIndexed { i, s ->
            val cy = rowH * i + rowH / 2
            val l = measurer.measure(labels[i], labelStyle, maxLines = 1, overflow = TextOverflow.Ellipsis, constraints = Constraints(maxWidth = (left - 6.dp.toPx()).toInt()))
            drawText(l, topLeft = Offset(0f, cy - l.size.height / 2f))
            val q1 = x(s.q1.toFloat()); val q3 = x(s.q3.toFloat())
            drawRoundRect(colors[i].copy(alpha = 0.14f), Offset(q1, cy - 14.dp.toPx()), Size(max(q3 - q1, 3.dp.toPx()), 28.dp.toPx()), CornerRadius(6.dp.toPx()))
            s.perDay.forEachIndexed { j, v -> drawCircle(colors[i].copy(alpha = dotAlpha), 3.dp.toPx(), Offset(x(v.toFloat()), cy + ((j * 37 % 17) - 8).dp.toPx())) }
            val m = x(s.median.toFloat())
            drawLine(text, Offset(m, cy - 16.dp.toPx()), Offset(m, cy + 16.dp.toPx()), 2.5.dp.toPx(), StrokeCap.Round)
        }
    }
}

/** Average by weekday: bars in nutrient colours, the kcal on top and the distance to the goal underneath. */
@Composable
fun WeekdayCard(byDay: Map<LocalDate, DayAgg>, today: LocalDate, goal: Int, order: List<DayOfWeek>, locale: Locale) {
    val stacked = de.mox.foodlog.ui.LocalTrackedNutrients.current.hasAllMacros
    RangeCard(stringResource(R.string.history_weekdays)) { range ->
        val stats = remember(byDay, today, range) { HistoryCards.weekdayStats(byDay, today, range.days) }
        if (stats.isEmpty()) { Text("–", color = MaterialTheme.colorScheme.onSurfaceVariant); return@RangeCard }
        val c = MaterialTheme.nutrients
        val maxValue = max(stats.values.maxOf { it.kcal }, goal).toFloat() * 1.08f
        val areaH = 150.dp
        val lineColor = MaterialTheme.colorScheme.onSurfaceVariant
        Box(Modifier.fillMaxWidth().height(areaH + 22.dp)) {
            Canvas(Modifier.fillMaxWidth().fillMaxHeight()) {
                val y = size.height - areaH.toPx() * goal / maxValue
                drawLine(lineColor.copy(alpha = 0.6f), Offset(0f, y), Offset(size.width, y), 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 12f)))
            }
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                order.forEach { d ->
                    val s = stats[d]
                    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Bottom, horizontalAlignment = Alignment.CenterHorizontally) {
                        if (s != null) {
                            Text("${s.kcal}", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            Spacer(Modifier.height(2.dp))
                            Column(Modifier.fillMaxWidth().height(areaH * (s.kcal / maxValue)).clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp, bottomStart = 3.dp, bottomEnd = 3.dp))) {
                                (if (stacked) listOf(s.mix.fat to c.fat, s.mix.protein to c.protein, s.mix.carbs to c.carbs) else listOf(1f to c.kcal)).forEach { (share, color) ->
                                    if (share > 0f) Box(Modifier.weight(share).fillMaxWidth().background(color))
                                }
                            }
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            order.forEach { d ->
                val s = stats[d]
                val delta = s?.let { it.kcal - goal }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(d.getDisplayName(DateTextStyle.SHORT, locale), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                    Text(
                        delta?.let { (if (it > 0) "+" else "−") + abs(it) } ?: "",
                        fontSize = 10.5.sp, maxLines = 1,
                        color = if (delta != null && delta > goal * 0.05) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        MacroKey()
    }
}

/** The last five weeks as a calendar: green on target, red over, amber under the goal. */
@Composable
fun HeatmapCard(byDay: Map<LocalDate, DayAgg>, today: LocalDate, goalFor: (LocalDate) -> Int, firstDay: DayOfWeek, locale: Locale) {
    val c = MaterialTheme.nutrients
    FoodCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.stats_heatmap), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            val start = HistoryStats.weekStart(today, firstDay).minusWeeks(4)
            val under = c.carbs.copy(alpha = 0.55f)
            val over = MaterialTheme.colorScheme.error
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                (0..6).forEach { i ->
                    Text(start.plusDays(i.toLong()).dayOfWeek.getDisplayName(DateTextStyle.NARROW, locale), Modifier.weight(1f), textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            (0..4).forEach { w ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    (0..6).forEach { i ->
                        val d = start.plusDays((w * 7 + i).toLong())
                        val status = if (d > today) null else HistoryCards.dayStatus(byDay[d]?.kcal, goalFor(d))
                        val color = when (status) {
                            null -> Color.Transparent
                            DayStatus.NONE -> c.track
                            DayStatus.UNDER -> under
                            DayStatus.ON -> c.kcal
                            DayStatus.OVER -> over
                        }
                        Box(
                            Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(5.dp)).background(color)
                                .then(if (d == today) Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, RoundedCornerShape(5.dp)) else Modifier),
                        )
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                listOf(R.string.stats_on_target to c.kcal, R.string.stats_over to over, R.string.stats_under to under).forEach { (label, color) ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Box(Modifier.size(9.dp).background(color, CircleShape))
                        Text(stringResource(label), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

/** Running totals over the chosen range in one chart: eaten minus goal, and eaten minus actually burned (if known). */
@Composable
fun BalanceCard(byDay: Map<LocalDate, DayAgg>, today: LocalDate, goalFor: (LocalDate) -> Int, burned: Map<LocalDate, Double>, onNeedBurned: (List<LocalDate>) -> Unit) {
    RangeCard(stringResource(R.string.stats_balance)) { range ->
    val line = remember(byDay, today, goalFor, range) { HistoryCards.balance(byDay, today, goalFor, range.days) }
    val burnLine = remember(byDay, today, goalFor, burned, range) { HistoryCards.burnBalance(byDay, today, goalFor, burned, range.days) }
    // Burned energy is loaded on demand: a longer range needs older days.
    androidx.compose.runtime.LaunchedEffect(byDay, today, range) {
        onNeedBurned(byDay.keys.filter { HistoryCards.inRange(it, today, range.days) })
    }
    if (line.isEmpty()) { Text("–", color = MaterialTheme.colorScheme.onSurfaceVariant); return@RangeCard }
    val c = MaterialTheme.nutrients
    val burnColor = c.fat
    val zeroColor = MaterialTheme.colorScheme.outline
    val burnTotal = burnLine.lastOrNull()
            Canvas(Modifier.fillMaxWidth().height(110.dp)) {
                val all = line + burnLine.filterNotNull()
                val lo = minOf(0, all.min()).toFloat(); val hi = maxOf(0, all.max()).toFloat()
                val pad = 8.dp.toPx()
                fun y(v: Int) = pad + (hi - v) / (hi - lo).coerceAtLeast(1f) * (size.height - 2 * pad)
                drawLine(zeroColor, Offset(0f, y(0)), Offset(size.width, y(0)), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f)))
                fun series(values: List<Int?>, color: Color) {
                    val path = Path()
                    var started = false
                    values.forEachIndexed { i, v ->
                        if (v == null) return@forEachIndexed
                        val px = if (values.size < 2) size.width / 2 else i / (values.size - 1f) * size.width
                        if (started) path.lineTo(px, y(v)) else path.moveTo(px, y(v))
                        started = true
                    }
                    drawPath(path, color, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
                    // A single value would be an empty path.
                    if (values.count { it != null } == 1) values.indexOfFirst { it != null }.let { i -> drawCircle(color, 4.dp.toPx(), Offset(if (values.size < 2) size.width / 2 else i / (values.size - 1f) * size.width, y(values[i]!!))) }
                }
                series(line, c.kcal)
                series(burnLine, burnColor)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BalanceValue(line.last(), stringResource(R.string.stats_balance_goal), c.kcal, Modifier.weight(1f))
                val burnDays = remember(byDay, today, goalFor, burned, range) { HistoryCards.burnDays(byDay, today, goalFor, burned, range.days) }
                BalanceValue(burnTotal, stringResource(R.string.stats_balance_burn) + if (burnDays in 1 until line.size) " ($burnDays/${line.size})" else "", burnColor, Modifier.weight(1f))
            }
            Text(stringResource(R.string.stats_balance_sub), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun BalanceValue(total: Int?, label: String, color: Color, modifier: Modifier) {
    Column(modifier) {
        val text = total?.let { (if (it > 0) "+" else if (it < 0) "−" else "±") + kcalText(abs(it)) + " " + stringResource(R.string.unit_kcal) } ?: "–"
        Text(text, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Box(Modifier.size(9.dp).background(color, CircleShape))
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun WorkdayWeekendCard(byDay: Map<LocalDate, DayAgg>, today: LocalDate, goal: Int) {
    RangeCard(stringResource(R.string.stats_wd_we)) { range ->
        val (work, weekend) = remember(byDay, today, range) { HistoryCards.workdayWeekend(byDay, today, range.days) }
        val mx = max(max(work ?: 0, weekend ?: 0), goal).toFloat() * 1.1f
        val c = MaterialTheme.nutrients
        listOf(Triple(R.string.history_workdays, work, c.kcal), Triple(R.string.history_weekend, weekend, c.carbs)).forEach { (label, v, color) ->
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(Modifier.fillMaxWidth()) {
                    Text(stringResource(label), Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(if (v == null) "–" else "$v ${stringResource(R.string.unit_kcal)}", fontWeight = FontWeight.Bold)
                }
                Box(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).background(c.track)) {
                    if (v != null) Box(Modifier.fillMaxWidth(v / mx).fillMaxHeight().background(color, RoundedCornerShape(5.dp)))
                }
            }
        }
    }
}

@Composable
fun EatingWindowCard(meals: List<LoggedMealStat>, today: LocalDate) {
    RangeCard(stringResource(R.string.stats_eating_window)) { range ->
        val w = remember(meals, today, range) { HistoryCards.eatingWindow(meals, today, range.days) }
        if (w == null) { Text("–", color = MaterialTheme.colorScheme.onSurfaceVariant); return@RangeCard }
        val c = MaterialTheme.nutrients
        val measurer = rememberTextMeasurer()
        val style = TextStyle(fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val bold = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
        fun clock(m: Int) = String.format(Locale.ROOT, "%02d:%02d", m / 60, m % 60)
        val from = 5 * 60; val to = 24 * 60
        Canvas(Modifier.fillMaxWidth().height(58.dp)) {
            fun x(m: Int) = (m - from).coerceIn(0, to - from).toFloat() / (to - from) * size.width
            val top = 20.dp.toPx(); val h = 14.dp.toPx()
            drawRoundRect(c.track, Offset(0f, top), Size(size.width, h), CornerRadius(h / 2))
            drawRoundRect(c.kcal, Offset(x(w.firstMinute), top), Size(x(w.lastMinute) - x(w.firstMinute), h), CornerRadius(h / 2))
            listOf(w.firstMinute, w.lastMinute).forEach { m ->
                val r = measurer.measure(clock(m), bold)
                drawText(r, topLeft = Offset((x(m) - r.size.width / 2f).coerceIn(0f, size.width - r.size.width), 0f))
            }
            val a = measurer.measure("5:00", style); val b = measurer.measure("24:00", style)
            drawText(a, topLeft = Offset(0f, top + h + 4.dp.toPx())); drawText(b, topLeft = Offset(size.width - b.size.width, top + h + 4.dp.toPx()))
        }
        val span = w.lastMinute - w.firstMinute
        Text("${span / 60} h ${span % 60} min", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
        Text(stringResource(R.string.stats_eating_window_sub), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun ConsistencyCard(byDay: Map<LocalDate, DayAgg>, today: LocalDate, goal: Int) {
    RangeCard(stringResource(R.string.stats_consistency)) { range ->
        val cons = remember(byDay, today, range) { HistoryCards.consistency(byDay, today, range.days) }
        if (cons == null) { Text("–", color = MaterialTheme.colorScheme.onSurfaceVariant); return@RangeCard }
        val c = MaterialTheme.nutrients
        val mid = MaterialTheme.colorScheme.onSurfaceVariant
        Text("±${kcalText(cons.deviation)} ${stringResource(R.string.unit_kcal)}", fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
        val shown = cons.days.takeLast(60)
        Canvas(Modifier.fillMaxWidth().height(56.dp)) {
            val half = size.height / 2f
            val span = (goal * 0.6f).coerceAtLeast(1f)
            drawLine(mid, Offset(0f, half), Offset(size.width, half), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f)))
            shown.forEachIndexed { i, v ->
                val px = 6.dp.toPx() + i / (shown.size - 1f).coerceAtLeast(1f) * (size.width - 12.dp.toPx())
                val py = (half - ((v.toFloat() - goal) / span).coerceIn(-1f, 1f) * (half - 4.dp.toPx()))
                drawCircle(c.kcal.copy(alpha = 0.75f), 3.dp.toPx(), Offset(px, py))
            }
        }
        Text(stringResource(R.string.stats_consistency_sub), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
