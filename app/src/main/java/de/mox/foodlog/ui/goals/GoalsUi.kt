package de.mox.foodlog.ui.goals

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DirectionsRun
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Terrain
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import de.mox.foodlog.R
import de.mox.foodlog.data.goals.GoalPlan
import de.mox.foodlog.data.goals.GoalProfile
import de.mox.foodlog.ui.components.FoodTextField
import de.mox.foodlog.ui.theme.nutrients
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/** The symbols a goal can have; the names are what the goal plan stores (same names in the web app). */
object GoalIcons {
    val all: LinkedHashMap<String, ImageVector> = linkedMapOf(
        "moon" to Icons.Default.Bedtime,
        "dumbbell" to Icons.Default.FitnessCenter,
        "run" to Icons.Default.DirectionsRun,
        "mountain" to Icons.Default.Terrain,
        "flame" to Icons.Default.LocalFireDepartment,
        "heart" to Icons.Default.Favorite,
        "sun" to Icons.Default.WbSunny,
        "bolt" to Icons.Default.Bolt,
    )

    fun of(name: String): ImageVector = all[name] ?: Icons.Default.LocalFireDepartment
}

val GoalColors = listOf("#6CC9FF", "#FF7A8C", "#FFC857", "#B69CFF", "#4ADE80", "#FF9D5C", "#5EEAD4", "#F472B6")

fun goalColor(hex: String): Color = runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(Color(0xFF4ADE80))

@Composable
private fun GoalBadge(profile: GoalProfile, size: Int = 44, iconSize: Int = 24) {
    Box(
        Modifier.size(size.dp).clip(CircleShape).background(goalColor(profile.color)),
        contentAlignment = Alignment.Center,
    ) { Icon(GoalIcons.of(profile.icon), contentDescription = null, tint = Color(0xFF0A110E), modifier = Modifier.size(iconSize.dp)) }
}

/** Small chip with the symbol and name of the goal that applies to the shown day; a tap opens the choice. */
@Composable
fun GoalChip(profile: GoalProfile?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    if (profile == null) return
    val color = goalColor(profile.color)
    Row(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(color.copy(alpha = 0.18f))
            .clickable(onClickLabel = stringResource(R.string.goal_today_title), role = Role.Button, onClick = onClick)
            .padding(start = 3.dp, end = 6.dp, top = 3.dp, bottom = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GoalBadge(profile, size = 24, iconSize = 15)
        Text(
            profile.name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 6.dp).widthIn(max = 96.dp),
        )
        Icon(Icons.Default.ArrowDropDown, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
    }
}

/** Four small bars for protein, carbs, fat and fibre, relative to the biggest value of all profiles. */
@Composable
private fun MacroBars(profile: GoalProfile, plan: GoalPlan) {
    val c = MaterialTheme.nutrients
    val tracked = de.mox.foodlog.ui.LocalTrackedNutrients.current
    Row(Modifier.height(40.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.Bottom) {
        listOfNotNull(
            Triple(profile.protein, plan.profiles.maxOf { it.protein }, c.protein).takeIf { de.mox.foodlog.data.settings.Nutrient.PROTEIN in tracked },
            Triple(profile.carbs, plan.profiles.maxOf { it.carbs }, c.carbs).takeIf { de.mox.foodlog.data.settings.Nutrient.CARBS in tracked },
            Triple(profile.fat, plan.profiles.maxOf { it.fat }, c.fat).takeIf { de.mox.foodlog.data.settings.Nutrient.FAT in tracked },
            Triple(profile.fiber, plan.profiles.maxOf { it.fiber }, c.fiber).takeIf { de.mox.foodlog.data.settings.Nutrient.FIBER in tracked },
        ).forEach { (v, max, color) ->
            val share = if (max > 0) v.toFloat() / max else 0f
            Box(Modifier.width(8.dp).height((6 + 34 * share).dp).clip(RoundedCornerShape(3.dp)).background(color))
        }
    }
}

/** The choice of the goals for one day: a card per profile with its values. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GoalPickerSheet(
    plan: GoalPlan,
    date: LocalDate,
    onPick: (String?) -> Unit,
    onNew: () -> Unit,
    onEdit: (GoalProfile) -> Unit,
    onManage: () -> Unit,
    onDismiss: () -> Unit,
) {
    val current = plan.profileFor(date)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.goal_today_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                Icon(Icons.Default.Star, contentDescription = null, tint = Color(0xFFFFC857), modifier = Modifier.size(14.dp))
                Text(" " + stringResource(R.string.goal_default), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            plan.profiles.forEach { p ->
                val selected = p.id == current?.id
                val color = goalColor(p.color)
                Surface(
                    onClick = { onPick(p.id); onDismiss() },
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = if (selected) BorderStroke(2.dp, color) else null,
                ) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        GoalBadge(p, size = 48, iconSize = 26)
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(p.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                                if (p.id == plan.defaultProfile()?.id) Text(" ★", color = Color(0xFFFFC857))
                            }
                            Row(verticalAlignment = Alignment.Bottom) {
                                Text(p.kcal.toString(), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = color)
                                Text(" " + stringResource(R.string.unit_kcal), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 2.dp))
                            }
                        }
                        MacroBars(p, plan)
                        if (selected) Icon(Icons.Default.Check, contentDescription = null, tint = color)
                        IconButton(onClick = { onEdit(p); onDismiss() }, modifier = Modifier.size(40.dp)) {
                            Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.goal_edit), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
            if (plan.days.containsKey(date.toString()) && plan.days[date.toString()]?.id != null) {
                TextButton(onClick = { onPick(null); onDismiss() }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.goal_back_to_plan)) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = { onNew(); onDismiss() }, modifier = Modifier.weight(1f).height(48.dp), shape = RoundedCornerShape(24.dp)) { Text(stringResource(R.string.goal_new)) }
                TextButton(onClick = { onManage(); onDismiss() }, modifier = Modifier.weight(1f).height(48.dp)) { Text(stringResource(R.string.goal_manage)) }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

/** All profiles with the star for the default, and the weekly plan: which profile applies on which weekday. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GoalsManageSheet(
    plan: GoalPlan,
    onSetDefault: (String) -> Unit,
    onEdit: (GoalProfile) -> Unit,
    onNew: () -> Unit,
    onWeekday: (LocalDate, String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val locale = Locale.getDefault()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.goal_manage), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(horizontal = 4.dp))
            Text(stringResource(R.string.goal_default_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp))
            val defaultId = plan.defaultProfile()?.id
            plan.profiles.forEach { p ->
                Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        GoalBadge(p, size = 44, iconSize = 24)
                        Column(Modifier.weight(1f)) {
                            Text(p.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${p.kcal} " + stringResource(R.string.unit_kcal), style = MaterialTheme.typography.bodyMedium, color = goalColor(p.color), fontWeight = FontWeight.SemiBold)
                        }
                        IconButton(onClick = { onSetDefault(p.id) }) {
                            Icon(
                                if (p.id == defaultId) Icons.Default.Star else Icons.Default.StarBorder,
                                contentDescription = stringResource(R.string.goal_default),
                                tint = if (p.id == defaultId) Color(0xFFFFC857) else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = { onEdit(p) }) { Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.goal_edit), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
            }
            OutlinedButton(onClick = onNew, modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(24.dp)) { Text(stringResource(R.string.goal_new)) }

            Row(Modifier.padding(horizontal = 4.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.CalendarMonth, contentDescription = null, modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(" " + stringResource(R.string.goal_plan_week), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            val monday = LocalDate.now().with(java.time.temporal.TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            (0L..6L).map { monday.plusDays(it) }.forEach { date ->
                val chosen = plan.days[date.toString()]?.id?.takeIf { plan.profile(it) != null }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(date.dayOfWeek.getDisplayName(TextStyle.SHORT, locale) + " " + date.dayOfMonth, modifier = Modifier.width(60.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        // "default" first: no plan for this weekday
                        Box(
                            Modifier.size(36.dp).clip(CircleShape)
                                .border(2.dp, if (chosen == null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, CircleShape)
                                .clickable(role = Role.RadioButton) { onWeekday(date, null) },
                            contentAlignment = Alignment.Center,
                        ) { Icon(Icons.Default.Star, contentDescription = stringResource(R.string.goal_default), tint = Color(0xFFFFC857), modifier = Modifier.size(16.dp)) }
                        plan.profiles.forEach { p ->
                            val on = p.id == chosen
                            Box(
                                Modifier.size(36.dp).clip(CircleShape)
                                    .background(if (on) goalColor(p.color) else Color.Transparent)
                                    .border(2.dp, goalColor(p.color), CircleShape)
                                    .clickable(role = Role.RadioButton) { onWeekday(date, p.id) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(GoalIcons.of(p.icon), contentDescription = p.name, tint = if (on) Color(0xFF0A110E) else goalColor(p.color), modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

/** Creates a goal ([initial] null) or edits one: name, symbol, colour, the five daily values, default, duplicate, delete. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GoalEditDialog(
    initial: GoalProfile?,
    base: GoalProfile?,
    isDefault: Boolean,
    canDelete: Boolean,
    onSave: (GoalProfile, Boolean) -> Unit,
    onDuplicate: (() -> Unit)?,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val start = initial ?: GoalProfile(
        id = GoalsViewModel.newId(), name = "", icon = "flame", color = GoalColors[4],
        kcal = base?.kcal ?: 2000, carbs = base?.carbs ?: 250, protein = base?.protein ?: 100, fat = base?.fat ?: 70, fiber = base?.fiber ?: 30,
    )
    var name by rememberSaveable(start.id) { mutableStateOf(start.name) }
    var icon by rememberSaveable(start.id) { mutableStateOf(start.icon) }
    var color by rememberSaveable(start.id) { mutableStateOf(start.color) }
    var kcal by rememberSaveable(start.id) { mutableStateOf(start.kcal.toString()) }
    var protein by rememberSaveable(start.id) { mutableStateOf(start.protein.toString()) }
    var carbs by rememberSaveable(start.id) { mutableStateOf(start.carbs.toString()) }
    var fat by rememberSaveable(start.id) { mutableStateOf(start.fat.toString()) }
    var fiber by rememberSaveable(start.id) { mutableStateOf(start.fiber.toString()) }
    var makeDefault by rememberSaveable(start.id) { mutableStateOf(isDefault) }
    val c = MaterialTheme.nutrients
    val valid = name.isNotBlank() && (kcal.toIntOrNull() ?: 0) > 0 && listOf(protein, carbs, fat, fiber).all { it.toIntOrNull() != null }
    fun profile() = start.copy(
        name = name.trim(), icon = icon, color = color,
        kcal = kcal.toIntOrNull() ?: start.kcal, protein = protein.toIntOrNull() ?: 0, carbs = carbs.toIntOrNull() ?: 0,
        fat = fat.toIntOrNull() ?: 0, fiber = fiber.toIntOrNull() ?: 0,
    )

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, contentDescription = stringResource(R.string.add_cancel)) }
                    Text(stringResource(if (initial == null) R.string.goal_new else R.string.goal_edit), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                    TextButton(enabled = valid, onClick = { onSave(profile(), makeDefault); onDismiss() }) { Text(stringResource(R.string.settings_save), fontWeight = FontWeight.Bold) }
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        GoalBadge(profile().copy(name = name), size = 64, iconSize = 34)
                        FoodTextField(value = name, onValueChange = { name = it }, label = stringResource(R.string.goal_name), modifier = Modifier.weight(1f))
                    }
                    Text(stringResource(R.string.goal_symbol), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        GoalIcons.all.forEach { (key, vec) ->
                            val on = key == icon
                            Box(
                                Modifier.size(44.dp).clip(CircleShape)
                                    .background(if (on) goalColor(color) else Color.Transparent)
                                    .border(2.dp, if (on) goalColor(color) else MaterialTheme.colorScheme.outlineVariant, CircleShape)
                                    .clickable(role = Role.RadioButton) { icon = key },
                                contentAlignment = Alignment.Center,
                            ) { Icon(vec, contentDescription = key, tint = if (on) Color(0xFF0A110E) else MaterialTheme.colorScheme.onSurface) }
                        }
                    }
                    Text(stringResource(R.string.goal_color), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        GoalColors.forEach { hex ->
                            Box(
                                Modifier.size(40.dp).clip(CircleShape).background(goalColor(hex))
                                    .border(3.dp, if (hex == color) MaterialTheme.colorScheme.onSurface else Color.Transparent, CircleShape)
                                    .clickable(role = Role.RadioButton) { color = hex },
                            )
                        }
                    }
                    Text(stringResource(R.string.goal_values), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    @Composable
                    fun numberField(label: Int, unit: Int, value: String, tint: Color, onChange: (String) -> Unit) {
                        FoodTextField(
                            value = value, onValueChange = { onChange(it.filter(Char::isDigit).take(5)) }, label = stringResource(label),
                            keyboardType = KeyboardType.Number, suffix = stringResource(unit), modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    numberField(R.string.nutrient_kcal, R.string.unit_kcal, kcal, c.kcal) { kcal = it }
                    val tracked = de.mox.foodlog.ui.LocalTrackedNutrients.current
                    de.mox.foodlog.data.settings.Nutrient.entries.filter { it in tracked }.chunked(2).forEach { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            pair.forEach { n ->
                                Column(Modifier.weight(1f)) {
                                    when (n) {
                                        de.mox.foodlog.data.settings.Nutrient.PROTEIN -> numberField(R.string.nutrient_protein, R.string.unit_g, protein, c.protein) { protein = it }
                                        de.mox.foodlog.data.settings.Nutrient.CARBS -> numberField(R.string.nutrient_carbs, R.string.unit_g, carbs, c.carbs) { carbs = it }
                                        de.mox.foodlog.data.settings.Nutrient.FAT -> numberField(R.string.nutrient_fat, R.string.unit_g, fat, c.fat) { fat = it }
                                        de.mox.foodlog.data.settings.Nutrient.FIBER -> numberField(R.string.nutrient_fiber, R.string.unit_g, fiber, c.fiber) { fiber = it }
                                    }
                                }
                            }
                            if (pair.size == 1) androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                        }
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Star, contentDescription = null, tint = Color(0xFFFFC857), modifier = Modifier.size(20.dp))
                        Text(" " + stringResource(R.string.goal_default), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        Switch(checked = makeDefault, onCheckedChange = { makeDefault = it }, enabled = !isDefault)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        if (onDuplicate != null) OutlinedButton(onClick = { onDuplicate(); onDismiss() }, modifier = Modifier.weight(1f).height(48.dp), shape = RoundedCornerShape(24.dp)) { Text(stringResource(R.string.goal_duplicate)) }
                        if (onDelete != null && canDelete) OutlinedButton(
                            onClick = { onDelete(); onDismiss() }, modifier = Modifier.weight(1f).height(48.dp), shape = RoundedCornerShape(24.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                        ) { Text(stringResource(R.string.add_delete), color = MaterialTheme.colorScheme.error) }
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }
}
