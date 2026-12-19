package de.mox.foodlog.ui.history

import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import de.mox.foodlog.ui.hasAllMacros
import de.mox.foodlog.R
import de.mox.foodlog.data.db.Meal
import de.mox.foodlog.ui.components.FoodCard
import de.mox.foodlog.ui.components.SectionTitle
import de.mox.foodlog.ui.labelRes
import de.mox.foodlog.ui.theme.nutrients
import de.mox.foodlog.util.DayAgg
import de.mox.foodlog.util.HistoryStats
import de.mox.foodlog.util.Stats
import de.mox.foodlog.util.HistoryStatsResult
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

private const val WEEKS = 520

@Composable
fun HistoryScreen(
    onOpenSettings: () -> Unit,
    onOpenDay: (LocalDate) -> Unit,
    viewModel: HistoryViewModel = viewModel(factory = HistoryViewModel.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val locale = LocalLocale.current.platformLocale
    val firstDay = remember(locale) { WeekFields.of(locale).firstDayOfWeek }
    val currentStart = remember(state.today, firstDay) { HistoryStats.weekStart(state.today, firstDay) }
    val pager = rememberPagerState(initialPage = WEEKS - 1) { WEEKS }
    val scope = rememberCoroutineScope()
    val stats = state.stats
    val shownStart = currentStart.minusWeeks((WEEKS - 1 - pager.currentPage).toLong())
    LaunchedEffect(shownStart) { viewModel.ensureBurned((0..6).map { shownStart.plusDays(it.toLong()) }) }

    Column(
        Modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.history_title),
                fontSize = 32.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
            )
            IconButton(onClick = onOpenSettings) {
                Icon(
                    Icons.Default.Settings,
                    contentDescription = stringResource(R.string.nav_settings),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        FoodCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage - 1) } },
                        enabled = pager.currentPage > 0,
                    ) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = stringResource(R.string.history_prev)) }
                    Text(
                        weekLabel(shownStart, shownStart == currentStart, locale),
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    IconButton(
                        onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } },
                        enabled = pager.currentPage < WEEKS - 1,
                    ) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = stringResource(R.string.history_next)) }
                }
                HorizontalPager(pager, Modifier.fillMaxWidth(), pageSpacing = 8.dp) { page ->
                    val start = currentStart.minusWeeks((WEEKS - 1 - page).toLong())
                    WeekPage(
                        start = start, byDay = stats?.byDay.orEmpty(), burned = state.burned, today = state.today, goalFor = state::kcalGoalFor, locale = locale,
                        onTap = { date -> viewModel.select(date); onOpenDay(date) },
                    )
                }
                val byDay = stats?.byDay.orEmpty()
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    SmallValue(HistoryStats.weekAverage(byDay, shownStart, state.today, state::kcalGoalFor).toString(), stringResource(R.string.history_week_avg), Modifier.weight(1f))
                    SmallValue(HistoryStats.weekTotal(byDay, shownStart).toString(), stringResource(R.string.history_week_total), Modifier.weight(1f))
                }
                if (!state.hasData) {
                    Text(
                        stringResource(R.string.history_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                }
            }
        }

        if (stats != null && state.hasData) StatsSection(stats, state.goal, state::kcalGoalFor, state.today, locale, state.burnDeviation, state.burnDeviationAbs, state.burned, viewModel::ensureBurned)
    }
}

@Composable
private fun SmallValue(value: String, label: String, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

@Composable
private fun weekLabel(start: LocalDate, current: Boolean, locale: Locale): String {
    if (current) return stringResource(R.string.history_week)
    val pattern = remember(locale) { DateFormat.getBestDateTimePattern(locale, "dMMM") }
    val f = DateTimeFormatter.ofPattern(pattern, locale)
    return "${start.format(f)} – ${start.plusDays(6).format(f)}"
}

@Composable
private fun WeekPage(
    start: LocalDate,
    byDay: Map<LocalDate, DayAgg>,
    burned: Map<LocalDate, Double>,
    today: LocalDate,
    goalFor: (LocalDate) -> Int,
    locale: Locale,
    onTap: (LocalDate) -> Unit,
) {
    val days = (0..6).map { start.plusDays(it.toLong()) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        WeekChart(
            values = days.map { if (it > today) 0.0 else byDay[it]?.kcal ?: 0.0 },
            goals = days.map(goalFor),
            partial = days.map { d -> d < today && (byDay[d]?.kcal ?: 0.0).let { it > 0 && !Stats.counts(it, goalFor(d)) } },
            balance = days.map { d -> burned[d]?.takeIf { it > 0 && d < today && (byDay[d]?.kcal ?: 0.0) > 0 }?.let { (byDay[d]?.kcal ?: 0.0) - it } },
            onTap = { i -> days.getOrNull(i)?.takeIf { it <= today }?.let(onTap) },
        )
        if (days.any { d -> d < today && (byDay[d]?.kcal ?: 0.0).let { it > 0 && !Stats.counts(it, goalFor(d)) } }) {
            Text(
                stringResource(R.string.history_partial_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
        }
        Row(Modifier.fillMaxWidth()) {
            days.forEach { day ->
                val isToday = day == today
                Text(
                    day.dayOfWeek.getDisplayName(TextStyle.SHORT, locale),
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                    color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun StatsSection(stats: HistoryStatsResult, goal: Int, goalFor: (LocalDate) -> Int, today: LocalDate, locale: Locale, burnDeviation: Int?, burnDeviationAbs: Int?, burned: Map<LocalDate, Double>, onNeedBurned: (List<LocalDate>) -> Unit) {
    SectionTitle(stringResource(R.string.history_last28))
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        StatCard("🔥 ${stats.streak}", pluralStringResource(R.plurals.history_streak, stats.streak, stats.streak), Modifier.weight(1f))
        StatCard("${stats.average}", stringResource(R.string.history_avg), Modifier.weight(1f))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        StatCard("${stats.loggedDays}/${HistoryStats.WINDOW_DAYS}", stringResource(R.string.history_on_target), Modifier.weight(1f))
        if (de.mox.foodlog.data.settings.Nutrient.PROTEIN in de.mox.foodlog.ui.LocalTrackedNutrients.current) {
            StatCard("${stats.proteinDays}/${stats.loggedDays}", stringResource(R.string.history_protein_days), Modifier.weight(1f))
        }
    }
    if (burnDeviation != null && burnDeviationAbs != null) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val sign = if (burnDeviation > 0) "+" else if (burnDeviation < 0) "−" else "±"
            StatCard("$sign${Math.abs(burnDeviation)} %", stringResource(R.string.history_burn_dev), Modifier.weight(1f))
            StatCard("±$burnDeviationAbs %", stringResource(R.string.history_burn_dev_abs), Modifier.weight(1f))
        }
    }

    stats.macroShare?.takeIf { de.mox.foodlog.ui.LocalTrackedNutrients.current.hasAllMacros }?.let { (carbs, protein, fat) ->
        val c = MaterialTheme.nutrients
        FoodCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.history_macros), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Row(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(7.dp))) {
                    listOf(carbs to c.carbs, protein to c.protein, fat to c.fat).forEach { (share, color) ->
                        if (share > 0f) Box(Modifier.weight(share).height(14.dp).background(color))
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    MacroLegend(stringResource(R.string.nutrient_carbs), carbs, c.carbs)
                    MacroLegend(stringResource(R.string.nutrient_protein), protein, c.protein)
                    MacroLegend(stringResource(R.string.nutrient_fat), fat, c.fat)
                }
            }
        }
    }

    val order = remember(locale) {
        val first = WeekFields.of(locale).firstDayOfWeek
        (0..6).map { first.plus(it.toLong()) }
    }
    // Goal and trend first, then the rhythm of the week and the day, then the meals themselves.
    val range = androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(de.mox.foodlog.util.StatsRange.MONTH) }
    androidx.compose.runtime.CompositionLocalProvider(LocalStatsRange provides range) {
    BalanceCard(stats.byDay, today, goalFor, burned, onNeedBurned)
    ConsistencyCard(stats.byDay, today, goal)
    WeekdayCard(stats.byDay, today, goal, order, locale)
    WorkdayWeekendCard(stats.byDay, today, goal)
    EatingWindowCard(stats.meals, today)
    if (stats.avgMinuteWorkdays.isNotEmpty() || stats.avgMinuteWeekend.isNotEmpty()) {
        FoodCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.history_times), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Row(Modifier.fillMaxWidth()) {
                    Spacer(Modifier.weight(1.2f))
                    Text(stringResource(R.string.history_workdays), Modifier.weight(1f), textAlign = TextAlign.End, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(stringResource(R.string.history_weekend), Modifier.weight(1f), textAlign = TextAlign.End, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                listOf(Meal.BREAKFAST, Meal.LUNCH, Meal.DINNER).forEach { meal ->
                    TimeRow(stringResource(meal.labelRes()), stats.avgMinuteWorkdays[meal], stats.avgMinuteWeekend[meal])
                }
            }
        }
    }

    MealKcalCard(stats.meals, today)
    TopMealsCard(stats.meals, today, locale)
    if (stats.topFoods.isNotEmpty()) {
        FoodCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.history_favourites), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                stats.topFoods.forEachIndexed { i, food ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(listOf("🥇", "🥈", "🥉").getOrElse(i) { "${i + 1}." }, Modifier.padding(end = 10.dp))
                        Text(food.name, Modifier.weight(1f), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        Text("${food.count}×", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }

    if (stats.pizzaKcal > 0) {
        val pizzas = String.format(locale, "%.1f", stats.pizzaKcal.toDouble() / HistoryStats.PIZZA_KCAL)
        StatCard("🍕 $pizzas", stringResource(R.string.history_pizza, stats.pizzaKcal, HistoryStats.PIZZA_KCAL), Modifier.fillMaxWidth())
    }
    }
    HeatmapCard(stats.byDay, today, goalFor, order.first(), locale)
}

@Composable
private fun MacroLegend(label: String, share: Float, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.height(10.dp).padding(0.dp).background(color, RoundedCornerShape(5.dp)).padding(horizontal = 5.dp))
        Text("$label ${(share * 100).roundToInt()} %", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun TimeRow(label: String, workdays: Int?, weekend: Int?) {
    fun fmt(m: Int?) = m?.let { String.format(Locale.ROOT, "%02d:%02d", it / 60, it % 60) } ?: "–"
    Row(Modifier.fillMaxWidth()) {
        Text(label, Modifier.weight(1.2f), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(fmt(workdays), Modifier.weight(1f), textAlign = TextAlign.End, fontWeight = FontWeight.Bold)
        Text(fmt(weekend), Modifier.weight(1f), textAlign = TextAlign.End, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun StatCard(value: String, label: String, modifier: Modifier) {
    FoodCard(modifier) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(value, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
            Text(
                label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun WeekChart(values: List<Double>, goals: List<Int>, partial: List<Boolean>, balance: List<Double?>, onTap: (Int) -> Unit) {
    val primary = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.surfaceContainerHigh
    val over = MaterialTheme.colorScheme.secondary
    val line = MaterialTheme.colorScheme.onSurfaceVariant
    if (values.isEmpty()) return
    val maxValue = max(values.max().toFloat(), goals.max().toFloat()) * 1.1f

    Canvas(
        Modifier
            .fillMaxWidth()
            .height(180.dp)
            .pointerInput(values.size) {
                detectTapGestures { offset ->
                    onTap((offset.x / (size.width / values.size)).toInt().coerceIn(0, values.lastIndex))
                }
            },
    ) {
        val slot = size.width / values.size
        val barWidth = slot * 0.5f
        values.forEachIndexed { i, v ->
            val x = slot * i + (slot - barWidth) / 2
            drawRoundRect(track, Offset(x, 0f), Size(barWidth, size.height), CornerRadius(barWidth / 2))
            if (v > 0) {
                val h = (size.height * (v.toFloat() / maxValue)).coerceAtLeast(barWidth)
                val isPartial = partial.getOrNull(i) == true
                val barColor = if (v > goals[i] * 1.1) over else primary
                if (isPartial) {
                    // Under 60 % of the goal: probably not fully logged, so faded with a dashed outline; it does not count in the statistics.
                    drawRoundRect(
                        color = barColor.copy(alpha = 0.3f),
                        topLeft = Offset(x, size.height - h),
                        size = Size(barWidth, h),
                        cornerRadius = CornerRadius(barWidth / 2),
                    )
                    drawRoundRect(
                        color = barColor,
                        topLeft = Offset(x, size.height - h),
                        size = Size(barWidth, h),
                        cornerRadius = CornerRadius(barWidth / 2),
                        style = Stroke(width = 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))),
                    )
                } else {
                    drawRoundRect(
                        color = barColor,
                        topLeft = Offset(x, size.height - h),
                        size = Size(barWidth, h),
                        cornerRadius = CornerRadius(barWidth / 2),
                    )
                }
                // Inner bar: how far the day was from the burned energy (green = ate less, red = ate more).
                balance.getOrNull(i)?.let { diff ->
                    val innerW = barWidth * 0.42f
                    val ih = (size.height * (Math.abs(diff).toFloat() / maxValue)).coerceIn(innerW, (h - 4.dp.toPx()).coerceAtLeast(innerW))
                    drawRoundRect(
                        color = if (diff > 0) Color(0xFFE5484D) else Color(0xFF30A46C),
                        topLeft = Offset(x + (barWidth - innerW) / 2, size.height - ih - 2.dp.toPx()),
                        size = Size(innerW, ih),
                        cornerRadius = CornerRadius(innerW / 2),
                    )
                }
            }
        }
        // One goal line when every day has the same goal; otherwise a short dash at each day's own goal.
        val dash = PathEffect.dashPathEffect(floatArrayOf(14f, 12f))
        if (goals.distinct().size <= 1) {
            val y = size.height * (1 - goals.first() / maxValue)
            drawLine(line, Offset(0f, y), Offset(size.width, y), strokeWidth = 2.dp.toPx(), pathEffect = dash)
        } else {
            goals.forEachIndexed { i, g ->
                val y = size.height * (1 - g / maxValue)
                drawLine(line, Offset(slot * i + slot * 0.1f, y), Offset(slot * (i + 1) - slot * 0.1f, y), strokeWidth = 2.dp.toPx(), pathEffect = dash)
            }
        }
    }
}
