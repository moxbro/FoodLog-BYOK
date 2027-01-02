package de.mox.foodlog.ui.settings

import androidx.compose.material3.OutlinedButton
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Slider
import de.mox.foodlog.data.settings.Nutrient
import de.mox.foodlog.ui.color
import de.mox.foodlog.ui.labelRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import de.mox.foodlog.BuildConfig
import de.mox.foodlog.R
import de.mox.foodlog.data.health.HealthStatus
import de.mox.foodlog.data.settings.ThemeMode
import de.mox.foodlog.ui.components.FoodCard
import de.mox.foodlog.ui.components.FoodTextField
import de.mox.foodlog.ui.message
import de.mox.foodlog.ui.theme.nutrients
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenModels: () -> Unit,
    onOpenPhotoModels: () -> Unit,
    onOpenPrivacy: () -> Unit,
    viewModel: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory),
) {
    val form by viewModel.form.collectAsStateWithLifecycle()
    var showKey by rememberSaveable { mutableStateOf(false) }
    var pending by rememberSaveable { mutableStateOf<String?>(null) }
    val colors = MaterialTheme.nutrients
    val context = LocalContext.current

    val permissionLauncher = rememberLauncherForActivityResult(
        PermissionController.createRequestPermissionResultContract(),
    ) { granted ->
        viewModel.refreshHealth()
        when (pending) {
            "sync" -> if (granted.containsAll(viewModel.writePermissions)) viewModel.setSyncHealth(true)
            "burn" -> if (granted.containsAll(viewModel.burnPermissions)) viewModel.setIncludeBurn(true)
        }
        pending = null
    }

    LifecycleResumeEffect(Unit) {
        viewModel.refreshHealth()
        onPauseOrDispose { }
    }

    if (!form.loaded) return
    val healthReady = form.healthStatus == HealthStatus.AVAILABLE
    var confirmLeave by rememberSaveable { mutableStateOf(false) }
    val requestBack = { if (form.dirty) confirmLeave = true else onBack() }
    BackHandler(enabled = form.dirty) { confirmLeave = true }

    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text(stringResource(R.string.settings_unsaved_title)) },
            text = { Text(stringResource(R.string.settings_unsaved_text)) },
            confirmButton = {
                TextButton(
                    enabled = form.goalsValid,
                    onClick = { confirmLeave = false; viewModel.save(onDone = onBack) },
                ) { Text(stringResource(R.string.settings_save)) }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { confirmLeave = false }) { Text(stringResource(R.string.add_cancel)) }
                    TextButton(onClick = { confirmLeave = false; onBack() }) {
                        Text(stringResource(R.string.settings_discard))
                    }
                }
            },
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = requestBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.add_back))
            }
            Text(
                stringResource(R.string.settings_title),
                fontSize = 28.sp,
                fontWeight = FontWeight.ExtraBold,
            )
        }

        SettingsCard(Icons.Default.Key, R.string.settings_openrouter) {
            ToggleRow(
                title = stringResource(R.string.settings_ai),
                description = stringResource(R.string.settings_ai_desc),
                checked = form.aiEnabled,
                enabled = true,
                onChange = viewModel::setAiEnabled,
            )
            if (form.aiEnabled) {
            // The sign-in only makes sense for OpenRouter itself, not for another API address.
            if (form.baseUrl.isBlank()) {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    if (form.apiKey.isBlank()) {
                        Button(onClick = { viewModel.connectOpenRouter(context) }, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.connect_button))
                        }
                    } else {
                        OutlinedButton(onClick = { viewModel.connectOpenRouter(context) }, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.connect_again))
                        }
                    }
                    Text(
                        stringResource(R.string.connect_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                    TextButton(onClick = {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse("https://openrouter.ai/settings/credits"))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }) { Text(stringResource(R.string.connect_credits)) }
                    if (BuildConfig.FLAVOR == "store") {
                        var showInfo by rememberSaveable { mutableStateOf(false) }
                        TextButton(onClick = { showInfo = true }) { Text(stringResource(R.string.or_info_button)) }
                        if (showInfo) {
                            AlertDialog(
                                onDismissRequest = { showInfo = false },
                                title = { Text(stringResource(R.string.or_info_title)) },
                                text = { Text(stringResource(R.string.or_info_body), Modifier.verticalScroll(rememberScrollState())) },
                                confirmButton = { TextButton(onClick = { showInfo = false }) { Text(stringResource(android.R.string.ok)) } },
                            )
                        }
                    }
                }
            }
            Box(Modifier.padding(horizontal = 16.dp)) {
                // A saved key is never shown again (anyone holding the unlocked phone could copy it); it can only be replaced.
                val saved = form.apiKey.isNotBlank() && form.apiKey == form.baseline.apiKey
                FoodTextField(
                    value = if (saved) "\u2022".repeat(16) else form.apiKey,
                    onValueChange = { v -> if (!saved) viewModel.edit { copy(apiKey = v, keyCheck = KeyCheck.Idle) } },
                    readOnly = saved,
                    label = stringResource(R.string.settings_api_key),
                    supporting = stringResource(R.string.settings_api_key_hint),
                    visualTransformation = if (showKey || saved) VisualTransformation.None else PasswordVisualTransformation(),
                    // Not KeyboardType.Password: that makes password managers treat this screen as a login form.
                    keyboardType = KeyboardType.Ascii,
                    trailing = {
                        if (saved) {
                            TextButton(onClick = {
                                showKey = false
                                viewModel.edit { copy(apiKey = "", keyCheck = KeyCheck.Idle) }
                            }) { Text(stringResource(R.string.key_replace)) }
                        } else {
                            TextButton(onClick = { showKey = !showKey }) {
                                Text(stringResource(if (showKey) R.string.settings_hide else R.string.settings_show))
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse("https://openrouter.ai/keys"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }) { Text(stringResource(R.string.settings_get_key)) }
                TextButton(onClick = viewModel::checkKey, enabled = form.apiKey.isNotBlank()) {
                    Text(stringResource(R.string.settings_check_key))
                }
            }
            when (val check = form.keyCheck) {
                KeyCheck.Idle -> Unit
                KeyCheck.Checking -> StatusText(stringResource(R.string.key_checking), MaterialTheme.colorScheme.onSurfaceVariant)
                is KeyCheck.Valid -> StatusText(
                    stringResource(R.string.key_ok, String.format(Locale.US, "%.2f", check.usage ?: 0.0)),
                    MaterialTheme.colorScheme.primary,
                )
                is KeyCheck.Failed -> StatusText(check.error.message(context), MaterialTheme.colorScheme.error)
            }
            ModelRowButton(R.string.settings_model_text, form.modelId, onOpenModels)
            ModelRowButton(
                R.string.settings_model_photo,
                form.photoModelId.ifBlank { stringResource(R.string.picker_same_as_text) },
                onOpenPhotoModels,
            )
            ToggleRow(
                title = stringResource(R.string.settings_review),
                description = stringResource(R.string.settings_review_desc),
                checked = form.reviewBeforeSave,
                enabled = true,
                onChange = viewModel::setReviewBeforeSave,
            )
            ToggleRow(
                title = stringResource(R.string.settings_usage),
                description = stringResource(R.string.settings_usage_desc),
                checked = form.showTokenUsage,
                enabled = true,
                onChange = viewModel::setShowTokenUsage,
            )
            }
        }

        SettingsCard(Icons.Default.Flag, R.string.settings_goals) {
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val goalsVm: de.mox.foodlog.ui.goals.GoalsViewModel = viewModel(factory = de.mox.foodlog.ui.goals.GoalsViewModel.Factory)
                val goalPlan by goalsVm.plan.collectAsStateWithLifecycle()
                var manage by rememberSaveable { mutableStateOf(false) }
                var newGoal by rememberSaveable { mutableStateOf(false) }
                var editId by rememberSaveable { mutableStateOf<String?>(null) }
                androidx.compose.material3.FilledTonalButton(onClick = { manage = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.goal_manage) + " (" + goalPlan.profiles.size + ")")
                }
                if (manage) de.mox.foodlog.ui.goals.GoalsManageSheet(
                    plan = goalPlan, onSetDefault = goalsVm::setDefault, onEdit = { editId = it.id }, onNew = { newGoal = true },
                    onWeekday = goalsVm::setWeekDay, onDismiss = { manage = false },
                )
                if (newGoal || editId != null) {
                    val editing = editId?.let { goalPlan.profile(it) }
                    de.mox.foodlog.ui.goals.GoalEditDialog(
                        initial = editing, base = goalPlan.defaultProfile(), isDefault = editing != null && editing.id == goalPlan.defaultProfile()?.id,
                        canDelete = goalPlan.profiles.size > 1,
                        onSave = { p, makeDefault -> goalsVm.save(p); if (makeDefault) goalsVm.setDefault(p.id) },
                        onDuplicate = editing?.let { e -> { goalsVm.duplicate(e.id, e.name + " 2") } },
                        onDelete = editing?.let { e -> { goalsVm.delete(e.id) } },
                        onDismiss = { newGoal = false; editId = null },
                    )
                }
                form.nutrientOrder.forEachIndexed { index, n ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(
                            checked = n !in form.hiddenNutrients,
                            onCheckedChange = { viewModel.setNutrientShown(n, it) },
                            modifier = Modifier.padding(end = 12.dp),
                        )
                        Text(
                            stringResource(n.labelRes), color = n.color(colors), fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                            modifier = Modifier.weight(1f).padding(vertical = 8.dp),
                        )
                        Column {
                            IconButton(
                                onClick = { viewModel.moveNutrient(n, -1) },
                                enabled = index > 0,
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(Icons.Default.KeyboardArrowUp, contentDescription = stringResource(R.string.settings_move_up))
                            }
                            IconButton(
                                onClick = { viewModel.moveNutrient(n, 1) },
                                enabled = index < form.nutrientOrder.lastIndex,
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(Icons.Default.KeyboardArrowDown, contentDescription = stringResource(R.string.settings_move_down))
                            }
                        }
                    }
                }
            }
            Text(
                stringResource(R.string.settings_nutrients_hint) + " " + stringResource(R.string.settings_order_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
            ToggleRow(
                title = stringResource(R.string.settings_burn_target),
                description = stringResource(R.string.settings_burn_target_desc) +
                    if (form.includeBurn) "" else " " + stringResource(R.string.settings_burn_target_need),
                checked = form.burnTargetOn && form.includeBurn,
                enabled = form.includeBurn,
                onChange = viewModel::setBurnTargetOn,
            )
            if (form.burnTargetOn && form.includeBurn) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                    val value = form.burnTargetKcal
                    FilledTonalButton(onClick = { viewModel.stepBurnTarget(-50) }) { Text("\u2212") }
                    Text(
                        stringResource(R.string.settings_burn_target_value, (if (value > 0) "+" else if (value < 0) "\u2212" else "\u00b1") + kotlin.math.abs(value)),
                        style = MaterialTheme.typography.titleMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                    FilledTonalButton(onClick = { viewModel.stepBurnTarget(50) }) { Text("+") }
                }
            }
            if (!form.goalsValid) {
                StatusText(stringResource(R.string.settings_invalid), MaterialTheme.colorScheme.error)
            }
        }

        SettingsCard(Icons.Default.MonitorHeart, R.string.settings_health) {
            ToggleRow(
                title = stringResource(R.string.settings_health_use),
                description = stringResource(R.string.settings_health_use_desc),
                checked = form.healthEnabled,
                enabled = true,
                onChange = viewModel::setHealthEnabled,
            )
            if (form.healthEnabled) {
            when (form.healthStatus) {
                HealthStatus.UNAVAILABLE ->
                    StatusText(stringResource(R.string.health_unavailable), MaterialTheme.colorScheme.onSurfaceVariant)
                HealthStatus.NEEDS_UPDATE -> {
                    StatusText(stringResource(R.string.health_update), MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(
                        onClick = {
                            context.startActivity(
                                Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse("market://details?id=com.google.android.apps.healthdata"),
                                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        },
                        modifier = Modifier.padding(horizontal = 8.dp),
                    ) { Text(stringResource(R.string.health_open_store)) }
                }
                HealthStatus.AVAILABLE -> {
                    val all = form.writeGranted && form.burnGranted
                    StatusText(
                        stringResource(if (all) R.string.health_status_ok else R.string.health_status_missing),
                        if (all) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (!all) {
                        FilledTonalButton(
                            onClick = { pending = "grant"; permissionLauncher.launch(viewModel.allPermissions) },
                            modifier = Modifier.padding(horizontal = 16.dp),
                        ) { Text(stringResource(R.string.health_grant)) }
                    }
                }
            }

            ToggleRow(
                title = stringResource(R.string.settings_health_sync),
                description = stringResource(R.string.settings_health_sync_desc),
                checked = form.syncHealth,
                enabled = healthReady,
                onChange = { enabled ->
                    if (enabled && !form.writeGranted) {
                        pending = "sync"
                        permissionLauncher.launch(viewModel.allPermissions)
                    } else {
                        viewModel.setSyncHealth(enabled)
                    }
                },
            )
            ToggleRow(
                title = stringResource(R.string.settings_burn),
                description = stringResource(R.string.settings_burn_desc),
                checked = form.includeBurn,
                enabled = healthReady,
                onChange = { enabled ->
                    if (enabled && !form.burnGranted) {
                        pending = "burn"
                        permissionLauncher.launch(viewModel.allPermissions)
                    } else {
                        viewModel.setIncludeBurn(enabled)
                    }
                },
            )
            if (form.syncHealth && form.writeGranted) {
                Row(
                    Modifier.padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = viewModel::syncNow) { Text(stringResource(R.string.health_sync_now)) }
                    form.syncedCount?.let {
                        Text(
                            pluralStringResource(R.plurals.health_synced, it, it),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (BuildConfig.DEBUG && healthReady) {
                TextButton(onClick = viewModel::insertTestBurn, modifier = Modifier.padding(horizontal = 8.dp)) {
                    Text(stringResource(R.string.settings_debug_burn))
                }
            }
            }
        }

        CloudSyncCard(viewModel)

        SettingsCard(Icons.Default.Palette, R.string.settings_appearance) {
            ToggleRow(
                title = stringResource(R.string.settings_dynamic),
                description = stringResource(R.string.settings_dynamic_desc),
                checked = form.dynamicColor,
                enabled = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S,
                onChange = viewModel::setDynamicColor,
            )
            if (!form.dynamicColor || android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.S) {
                AccentPicker(form.accentColor, viewModel::setAccentColor)
            }
            FlowRow(
                Modifier.padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    ThemeMode.SYSTEM to R.string.theme_system,
                    ThemeMode.LIGHT to R.string.theme_light,
                    ThemeMode.DARK to R.string.theme_dark,
                ).forEach { (mode, label) ->
                    FilterChip(
                        selected = form.theme == mode,
                        onClick = { viewModel.setTheme(mode) },
                        label = { Text(stringResource(label)) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                    )
                }
            }
        }

        SettingsCard(Icons.Default.Tune, R.string.settings_advanced) {
            Box(Modifier.padding(horizontal = 16.dp)) {
                FoodTextField(
                    value = form.baseUrl,
                    onValueChange = { v -> viewModel.edit { copy(baseUrl = v) } },
                    label = stringResource(R.string.settings_base_url),
                    supporting = stringResource(R.string.settings_base_url_hint),
                    keyboardType = KeyboardType.Uri,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .clickable(onClick = onOpenPrivacy)
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(Icons.Default.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text(
                stringResource(R.string.settings_privacy),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
        }

        Button(
            onClick = { viewModel.save() },
            enabled = form.dirty && form.goalsValid,
            modifier = Modifier.fillMaxWidth().height(56.dp),
            shape = RoundedCornerShape(28.dp),
        ) {
            Text(
                stringResource(if (form.dirty) R.string.settings_save else R.string.settings_saved),
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
internal fun StatusText(text: String, color: Color) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = color,
        modifier = Modifier.padding(horizontal = 20.dp),
    )
}

@Composable
private fun ToggleRow(
    title: String,
    description: String,
    checked: Boolean,
    enabled: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(
                description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

@Composable
internal fun SettingsCard(icon: ImageVector, title: Int, content: @Composable ColumnScope.() -> Unit) {
    FoodCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(
                Modifier.padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    Modifier.size(36.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Text(
                    stringResource(title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            content()
        }
    }
}

@Composable
private fun GoalField(
    label: Int,
    unit: Int,
    value: String,
    dot: Color,
    modifier: Modifier,
    onChange: (String) -> Unit,
) {
    FoodTextField(
        value = value,
        onValueChange = { onChange(it.filter(Char::isDigit)) },
        label = stringResource(label),
        suffix = stringResource(unit),
        isError = (value.toIntOrNull() ?: -1) < 0,
        keyboardType = KeyboardType.Number,
        leading = { Box(Modifier.size(10.dp).background(dot, CircleShape)) },
        modifier = modifier,
    )
}

private fun SettingsForm.goalText(n: Nutrient): String = when (n) {
    Nutrient.PROTEIN -> protein
    Nutrient.CARBS -> carbs
    Nutrient.FAT -> fat
    Nutrient.FIBER -> fiber
}

private fun SettingsForm.withGoal(n: Nutrient, v: String): SettingsForm = when (n) {
    Nutrient.PROTEIN -> copy(protein = v)
    Nutrient.CARBS -> copy(carbs = v)
    Nutrient.FAT -> copy(fat = v)
    Nutrient.FIBER -> copy(fiber = v)
}

private fun accentOf(hue: Float): Int = android.graphics.Color.HSVToColor(floatArrayOf(hue, 0.65f, 0.9f))

private val AccentPresets = listOf(210f, 265f, 320f, 0f, 25f, 45f, 170f)

@Composable
private fun AccentPicker(accent: Int?, onPick: (Int?) -> Unit) {
    val hue = accent?.let { c -> FloatArray(3).also { android.graphics.Color.colorToHSV(c, it) }[0] } ?: 140f
    Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.settings_accent), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
        Text(
            stringResource(R.string.settings_accent_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Swatch(Color(0xFF4ADE80), selected = accent == null, label = stringResource(R.string.settings_accent_default)) { onPick(null) }
            AccentPresets.forEach { h ->
                val color = accentOf(h)
                Swatch(Color(color), selected = accent == color, label = null) { onPick(color) }
            }
        }
        Slider(
            value = hue,
            onValueChange = { onPick(accentOf(it)) },
            valueRange = 0f..359f,
        )
    }
}

@Composable
private fun Swatch(color: Color, selected: Boolean, label: String?, onClick: () -> Unit) {
    Box(
        Modifier
            .size(40.dp)
            .background(color, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Icon(Icons.Default.Check, contentDescription = label, tint = Color.Black.copy(alpha = 0.75f))
        }
    }
}


@Composable
private fun ModelRowButton(label: Int, value: String, onClick: () -> Unit) {
    Row(
        Modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(label),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(value, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = stringResource(R.string.settings_model_choose))
    }
}
