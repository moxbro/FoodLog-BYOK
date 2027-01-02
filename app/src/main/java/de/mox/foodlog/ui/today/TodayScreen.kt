package de.mox.foodlog.ui.today

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import android.graphics.Bitmap
import android.text.format.DateFormat
import androidx.compose.material.icons.filled.Code
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import de.mox.foodlog.R
import de.mox.foodlog.data.settings.Nutrient
import de.mox.foodlog.ui.color
import de.mox.foodlog.ui.labelRes
import de.mox.foodlog.ui.message
import de.mox.foodlog.data.db.EntryWithItems
import de.mox.foodlog.data.db.Meal
import de.mox.foodlog.ui.components.BurnLine
import de.mox.foodlog.ui.components.CalorieRing
import de.mox.foodlog.ui.components.FoodCard
import de.mox.foodlog.ui.components.NutrientLine
import de.mox.foodlog.ui.components.NutrientsCard
import de.mox.foodlog.ui.components.SectionTitle
import de.mox.foodlog.ui.emoji
import de.mox.foodlog.ui.labelRes
import de.mox.foodlog.ui.theme.nutrients
import de.mox.foodlog.util.PhotoStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun TodayScreen(
    onOpenSettings: () -> Unit,
    onEditEntry: (Long) -> Unit,
    onResumePending: () -> Unit,
    onOpenActions: () -> Unit,
    viewModel: TodayViewModel = viewModel(factory = TodayViewModel.Factory),
) {
    // One question at a time on the first start.
    if (!de.mox.foodlog.ui.components.AiSetupDialog(onEnterKey = onOpenSettings)) {
        de.mox.foodlog.ui.components.HealthSetupDialog()
    }
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val hasApiKey by viewModel.hasApiKey.collectAsStateWithLifecycle()
    val aiEnabled = de.mox.foodlog.ui.LocalAiEnabled.current
    val entries by viewModel.entries.collectAsStateWithLifecycle()
    val burned by viewModel.burned.collectAsStateWithLifecycle()
    val date by viewModel.date.collectAsStateWithLifecycle()
    val pendingPrompt by viewModel.pendingPrompt.collectAsStateWithLifecycle()
    val current = settings ?: return
    val goalPlan by viewModel.goalPlan.collectAsStateWithLifecycle()
    // The goals of the shown day: its own choice, else the weekday plan, else the default profile.
    val goals = goalPlan.goalsFor(date, current.goals)
    val goalsVm: de.mox.foodlog.ui.goals.GoalsViewModel = androidx.lifecycle.viewmodel.compose.viewModel(factory = de.mox.foodlog.ui.goals.GoalsViewModel.Factory)
    var goalPicker by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    var goalManage by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    var goalNew by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    var goalEditId by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf<String?>(null) }

    if (goalPicker) de.mox.foodlog.ui.goals.GoalPickerSheet(
        plan = goalPlan, date = date,
        onPick = { goalsVm.pickDay(date, it) },
        onNew = { goalNew = true },
        onEdit = { goalEditId = it.id },
        onManage = { goalManage = true },
        onDismiss = { goalPicker = false },
    )
    if (goalManage) de.mox.foodlog.ui.goals.GoalsManageSheet(
        plan = goalPlan, onSetDefault = goalsVm::setDefault, onEdit = { goalEditId = it.id }, onNew = { goalNew = true },
        onWeekday = goalsVm::setWeekDay, onDismiss = { goalManage = false },
    )
    if (goalNew || goalEditId != null) {
        val editing = goalEditId?.let { goalPlan.profile(it) }
        de.mox.foodlog.ui.goals.GoalEditDialog(
            initial = editing, base = goalPlan.profileFor(date), isDefault = editing != null && editing.id == goalPlan.defaultProfile()?.id,
            canDelete = goalPlan.profiles.size > 1,
            onSave = { p, makeDefault ->
                goalsVm.save(p)
                if (makeDefault) goalsVm.setDefault(p.id)
                if (editing == null) goalsVm.pickDay(date, p.id)
            },
            onDuplicate = editing?.let { e -> { goalsVm.duplicate(e.id, e.name + " 2") } },
            onDelete = editing?.let { e -> { goalsVm.delete(e.id) } },
            onDismiss = { goalNew = false; goalEditId = null },
        )
    }
    val colors = MaterialTheme.nutrients

    LifecycleResumeEffect(Unit) {
        viewModel.refreshBurn()
        onPauseOrDispose { }
    }

    pendingPrompt?.let { pending ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = viewModel::dismissPending,
            title = { Text(stringResource(R.string.pending_title)) },
            text = {
                val what = pending.text.trim().take(120).ifEmpty { null }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.pending_text))
                    what?.let { Text("„$it“", fontWeight = FontWeight.SemiBold) }
                    if (pending.photos.isNotEmpty()) Text(stringResource(R.string.pending_photos, pending.photos.size))
                }
            },
            confirmButton = {
                TextButton(onClick = { viewModel.resumePending(); onResumePending() }) { Text(stringResource(R.string.pending_send)) }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = viewModel::discardPending) {
                        Text(stringResource(R.string.pending_discard), color = MaterialTheme.colorScheme.error)
                    }
                    TextButton(onClick = viewModel::dismissPending) { Text(stringResource(R.string.pending_later)) }
                }
            },
        )
    }

    val eaten = entries.sumOf { it.entry.kcal }.roundToInt()
    val remaining = goals.kcal - eaten
    var burnOpen by rememberSaveable(date) { mutableStateOf(false) }
    val burnInfo by viewModel.burnInfo.collectAsStateWithLifecycle()
    val eatenBefore by viewModel.eatenBefore.collectAsStateWithLifecycle()
    burnInfo?.takeIf { burnOpen && it.day == date }?.let { info ->
        BurnCardDialog(
            info = info, eaten = eaten, goal = goals.kcal, offset = current.burnOffset,
            week = de.mox.foodlog.util.burnWeek(date, eatenBefore, info.before) { goalPlan.goalsFor(it, current.goals).kcal },
            onDismiss = { burnOpen = false },
        )
    }
    val isToday = date == LocalDate.now()
    val loggedMeals = Meal.entries.filter { meal -> entries.any { it.entry.meal == meal } }

    LazyColumn(
        modifier = Modifier.imePadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Header(
                date = date,
                isToday = isToday,
                onPrevious = viewModel::previousDay,
                onNext = viewModel::nextDay,
                onOpenSettings = onOpenSettings,
                onOpenActions = onOpenActions,
            )
        }

        if (!hasApiKey && aiEnabled) {
            item {
                FoodCard(Modifier.fillMaxWidth()) {
                    Row(
                        Modifier.padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            stringResource(R.string.today_no_key),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = onOpenSettings) {
                            Text(stringResource(R.string.today_open_settings))
                        }
                    }
                }
            }
        }

        item {
            FoodCard(Modifier.fillMaxWidth()) {
              Box {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 24.dp, horizontal = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(24.dp),
                ) {
                    CalorieRing(
                        eaten = eaten,
                        goal = goals.kcal,
                        centerValue = abs(remaining).toString(),
                        centerLabel = stringResource(if (remaining >= 0) R.string.ring_left else R.string.ring_over),
                        centerExtra = if (goals.kcal > 0) "${(eaten * 100f / goals.kcal).roundToInt()} %" else null,
                        centerExtraColor = if (remaining < 0) MaterialTheme.colorScheme.error else Color.Unspecified,
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        Stat(stringResource(R.string.stat_eaten), eaten, colors.kcal)
                        Stat(stringResource(R.string.stat_goal), goals.kcal, MaterialTheme.colorScheme.onSurface)
                    }
                }
                de.mox.foodlog.ui.goals.GoalChip(
                    goalPlan.profileFor(date), onClick = { goalPicker = true },
                    modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
                )
              }
            }
        }

        item {
            NutrientsCard(
                lines = current.shownNutrients.map { n ->
                    NutrientLine(
                        stringResource(n.labelRes),
                        entries.sumOf {
                            when (n) {
                                Nutrient.PROTEIN -> it.entry.protein
                                Nutrient.CARBS -> it.entry.carbs
                                Nutrient.FAT -> it.entry.fat
                                Nutrient.FIBER -> it.entry.fiber
                            }
                        }.roundToInt(),
                        n.goal(goals), n.color(colors),
                    )
                },
                unit = stringResource(R.string.unit_g),
                modifier = Modifier.fillMaxWidth(),
                footer = burned?.takeIf { it > 0 }?.let { burnedKcal ->
                    {
                        val target = de.mox.foodlog.util.burnTarget(burnedKcal, burnInfo?.forecast, date == java.time.LocalDate.now(), current.burnOffset)
                        BurnLine(eaten, burnedKcal, burnInfo?.forecast, onClick = { burnOpen = true }, target = target)
                    }
                },
            )
        }

        item {
            SectionTitle(
                stringResource(if (isToday) R.string.eaten_today_title else R.string.eaten_day_title),
            )
        }

        if (loggedMeals.isEmpty()) {
            item {
                Text(
                    stringResource(R.string.today_nothing),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
        items(loggedMeals, key = { it.name }) { meal ->
            MealGroup(meal, entries.filter { it.entry.meal == meal }, onEditEntry)
        }
        if (aiEnabled) item(key = "ask") {
            val askState by viewModel.askState.collectAsStateWithLifecycle()
            val askHistory by viewModel.askHistory.collectAsStateWithLifecycle()
            AskCard(
                askState, askHistory, onAsk = viewModel::ask, onClose = viewModel::closeAsk,
                onOpen = viewModel::openConversation, onClearHistory = viewModel::clearAskHistory,
            )
        }
        item(key = "copyday") {
            val context = androidx.compose.ui.platform.LocalContext.current
            androidx.compose.material3.OutlinedButton(
                onClick = {
                    val zone = java.time.ZoneId.systemDefault()
                    val meals = entries.sortedBy { it.entry.timestamp }.map { e ->
                        val t = java.time.Instant.ofEpochMilli(e.entry.timestamp).atZone(zone).toLocalTime()
                        de.mox.foodlog.util.MealJson.DayMeal(
                            e.entry.description, e.entry.meal, t.hour * 60 + t.minute,
                            e.items.map { i -> de.mox.foodlog.data.repo.DraftItem(i.name, i.grams, i.kcal, i.carbs, i.protein, i.fat, i.fiber) },
                        )
                    }
                    de.mox.foodlog.ui.add.MealClipboard.copy(
                        context, de.mox.foodlog.util.MealJson.encodeDay(date, meals), R.string.day_copied,
                    )
                },
                enabled = entries.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(24.dp),
            ) {
                Icon(Icons.Default.Code, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.day_copy), modifier = Modifier.padding(start = 6.dp), maxLines = 1)
            }
        }
    }
}

/** Conversation with the AI that knows today's goals, nutrition and meals; follow-ups continue the same conversation. */
@Composable
private fun AskCard(
    state: TodayViewModel.AskUi,
    history: List<AskConversation>,
    onAsk: (String) -> Unit,
    onClose: () -> Unit,
    onOpen: (AskConversation) -> Unit,
    onClearHistory: () -> Unit,
) {
    var showHistory by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    var text by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf("") }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val conversation = state.conversation
    val busy = state.loading
    val requester = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    // The field is emptied once an answer has arrived (or another conversation was opened), but kept when sending failed.
    val answers = conversation?.messages?.count { !it.fromUser } ?: 0
    androidx.compose.runtime.LaunchedEffect(conversation?.id, answers) { text = "" }
    fun send() {
        if (text.isBlank() || busy) return
        keyboard?.hide(); focus.clearFocus()
        onAsk(text)
    }
    FoodCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.ask_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            conversation?.messages?.forEach { m ->
                if (m.fromUser) {
                    Text(m.text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    androidx.compose.foundation.text.selection.SelectionContainer { Text(m.text, style = MaterialTheme.typography.bodyLarge) }
                    AiReportButton(m.text)
                }
            }
            if (busy) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    androidx.compose.material3.CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    Text(stringResource(R.string.ask_thinking), style = MaterialTheme.typography.bodyMedium)
                }
            }
            state.error?.let { Text(it.message(context), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
            androidx.compose.material3.TextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text(stringResource(if (conversation == null) R.string.ask_hint else R.string.ask_followup_hint)) },
                shape = RoundedCornerShape(16.dp),
                colors = de.mox.foodlog.ui.components.fieldColors(),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Send),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSend = { send() }),
                maxLines = 4,
                trailingIcon = {
                    androidx.compose.material3.IconButton(onClick = ::send, enabled = text.isNotBlank() && !busy) {
                        androidx.compose.material3.Icon(
                            androidx.compose.material.icons.Icons.AutoMirrored.Filled.Send,
                            contentDescription = stringResource(R.string.ask_send),
                        )
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .bringIntoViewRequester(requester)
                    .onFocusChanged { if (it.isFocused) scope.launch { kotlinx.coroutines.delay(350); requester.bringIntoView() } },
            )
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (conversation != null) TextButton(onClick = onClose) { Text(stringResource(R.string.ask_dismiss)) }
                androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                TextButton(onClick = { showHistory = true }, enabled = history.isNotEmpty()) {
                    Text(stringResource(R.string.ask_history))
                }
            }
        }
    }
    if (showHistory) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showHistory = false },
            title = { Text(stringResource(R.string.ask_history)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    val locale = LocalLocale.current.platformLocale
                    val fmt = remember(locale) { java.text.SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, "dMMM"), locale) }
                    history.forEach { h ->
                        Row(
                            Modifier.fillMaxWidth()
                                .clickable { showHistory = false; onOpen(h) }
                                .padding(vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(fmt.format(java.util.Date(h.at)), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(h.title, Modifier.weight(1f), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showHistory = false }) { Text(stringResource(R.string.ask_dismiss)) } },
            dismissButton = {
                TextButton(onClick = { onClearHistory(); showHistory = false }) {
                    Text(stringResource(R.string.ask_history_clear), color = MaterialTheme.colorScheme.error)
                }
            },
        )
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun Header(
    date: LocalDate,
    isToday: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenActions: () -> Unit,
) {
    val locale = LocalLocale.current.platformLocale
    val dateText = remember(date, locale) {
        val pattern = DateFormat.getBestDateTimePattern(locale, "EEEEdMMMM")
        date.format(DateTimeFormatter.ofPattern(pattern, locale))
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onPrevious) {
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = stringResource(R.string.day_prev),
                )
            }
            Text(
                dateText,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                // Hidden: a long press on the date opens the list of the last five actions with undo.
                modifier = Modifier.combinedClickable(
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                    indication = null, onClick = {}, onLongClick = onOpenActions,
                ),
            )
            IconButton(onClick = onNext, enabled = !isToday) {
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = stringResource(R.string.day_next),
                )
            }
            Box(Modifier.weight(1f))
            IconButton(onClick = onOpenSettings) {
                Icon(
                    Icons.Default.Settings,
                    contentDescription = stringResource(R.string.nav_settings),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: Int, valueColor: Color, onClick: (() -> Unit)? = null) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = if (onClick != null) Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 2.dp) else Modifier,
    ) {
        Text(value.toString(), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = valueColor)
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun MealGroup(meal: Meal, entries: List<EntryWithItems>, onEdit: (Long) -> Unit) {
    val total = entries.sumOf { it.entry.kcal }.roundToInt()

    FoodCard(Modifier.fillMaxWidth()) {
        Column(
            Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(meal.emoji(), fontSize = 20.sp)
                Text(
                    stringResource(meal.labelRes()),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "$total ${stringResource(R.string.unit_kcal)}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            entries.forEach { item ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onEdit(item.entry.id) },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item.entry.photoPath?.let { Thumb(it) }
                    Text(
                        java.time.Instant.ofEpochMilli(item.entry.timestamp).atZone(java.time.ZoneId.systemDefault()).toLocalTime()
                            .format(java.time.format.DateTimeFormatter.ofLocalizedTime(java.time.format.FormatStyle.SHORT)),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        item.entry.description,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(vertical = 4.dp),
                    )
                    Text(
                        "${item.entry.kcal.roundToInt()} ${stringResource(R.string.unit_kcal)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun Thumb(path: String) {
    val bitmap by produceState<Bitmap?>(null, path) {
        value = withContext(Dispatchers.IO) { PhotoStore.thumbnail(path, 160) }
    }
    Box(
        Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        bitmap?.let {
            Image(
                bitmap = it.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(44.dp),
            )
        }
    }
}
