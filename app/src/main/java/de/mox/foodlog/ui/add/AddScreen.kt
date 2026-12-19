package de.mox.foodlog.ui.add

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import kotlin.math.roundToInt
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.runtime.remember
import androidx.compose.material.icons.filled.Code
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import java.time.LocalDate
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.QrCodeScanner
import de.mox.foodlog.data.repo.FrequentFood
import de.mox.foodlog.data.repo.listOrder
import de.mox.foodlog.data.repo.toDrafts
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import de.mox.foodlog.R
import de.mox.foodlog.data.llm.RetryReason
import de.mox.foodlog.data.llm.RunStep
import de.mox.foodlog.data.llm.RunnerState
import de.mox.foodlog.data.settings.Nutrient
import de.mox.foodlog.ui.color
import de.mox.foodlog.ui.hasAllMacros
import de.mox.foodlog.ui.labelRes
import de.mox.foodlog.data.db.Meal
import de.mox.foodlog.data.llm.LlmException
import de.mox.foodlog.ui.components.FoodCard
import de.mox.foodlog.ui.components.FoodTextField
import de.mox.foodlog.ui.components.SectionTitle
import de.mox.foodlog.ui.components.decimalInput
import de.mox.foodlog.ui.labelRes
import de.mox.foodlog.ui.message
import de.mox.foodlog.ui.theme.nutrients
import de.mox.foodlog.util.PhotoStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private data class FavoriteEdit(
    val name: String,
    val items: List<de.mox.foodlog.data.repo.DraftItem>,
    val oldKey: String?,
    val exists: Boolean,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddScreen(
    entryId: Long,
    autoCamera: Boolean,
    autoScan: Boolean,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onDuplicate: () -> Unit = {},
) {
    val vm: AddViewModel = viewModel(key = "add-$entryId", factory = AddViewModel.factory(entryId))
    val state by vm.state.collectAsStateWithLifecycle()
    val frequent by vm.frequent.collectAsStateWithLifecycle()
    val favorites by vm.favorites.collectAsStateWithLifecycle()
    val favoriteKeys by vm.favoriteKeys.collectAsStateWithLifecycle()
    val hasKey by vm.hasKey.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val editing = entryId != 0L

    var capturePath by rememberSaveable { mutableStateOf<String?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val path = capturePath
        capturePath = null
        if (path != null) {
            if (ok) vm.importPhoto(file = File(path)) else File(path).delete()
        }
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(AddViewModel.MAX_PHOTOS)) { uris ->
        if (uris.isNotEmpty()) vm.importPhotos(uris)
    }
    fun launchCamera() {
        val file = PhotoStore.newCaptureFile(context)
        capturePath = file.absolutePath
        camera.launch(PhotoStore.uriFor(context, file))
    }
    fun launchGallery() =
        gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))

    var cameraStarted by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (autoCamera && !editing && !cameraStarted) {
            cameraStarted = true
            launchCamera()
        }
    }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    fun askNotificationPermissionOnce() {
        if (android.os.Build.VERSION.SDK_INT < 33) return
        val prefs = context.getSharedPreferences("ui", android.content.Context.MODE_PRIVATE)
        if (prefs.getBoolean("notif_asked", false)) return
        prefs.edit().putBoolean("notif_asked", true).apply()
        if (androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS)
            != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) notifPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
    }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var copyDialog by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state.finished) { if (state.finished) onBack() }

    // Leaving a meal with unsaved changes asks first: save, discard or go back to the meal.
    var confirmLeave by rememberSaveable { mutableStateOf(false) }
    val unsaved = state.phase == Phase.REVIEW && state.dirty && !state.saving
    BackHandler(enabled = unsaved) { confirmLeave = true }
    fun requestBack() { if (unsaved) confirmLeave = true else onBack() }

    var quickFood by remember { mutableStateOf<FrequentFood?>(null) }
    // A pending removal from the frequent lists: the name shown in the question and what to do on confirm.
    var removeAsk by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    // The favorite being created or edited: its start values, and the old key when it already exists.
    var favoriteEdit by remember { mutableStateOf<FavoriteEdit?>(null) }
    fun starTapped(food: FrequentFood) {
        val key = favoriteKey(food.name)
        val saved = favorites.firstOrNull { it.favorite.nameKey == key }
        favoriteEdit = if (saved != null) FavoriteEdit(saved.name, saved.items, key, true)
        else FavoriteEdit(food.name, food.toDrafts(), null, false)
    }
    var showSearch by rememberSaveable { mutableStateOf(autoScan && !editing) }
    var scanOnOpen by rememberSaveable { mutableStateOf(autoScan && !editing) }
    val frequentQuery by vm.frequentQuery.collectAsStateWithLifecycle()
    var dishDialog by rememberSaveable { mutableStateOf(false) }
    var importDialog by rememberSaveable { mutableStateOf(false) }
    // The way of adding food: frequent first; the camera and scan shortcuts of the home screen start on their own tab.
    var tab by rememberSaveable { mutableStateOf(if (autoCamera && !editing) AddTab.AI else if (autoScan && !editing) AddTab.BARCODE else AddTab.FREQUENT) }
    fun selectTab(t: AddTab) {
        tab = t
        // Barcode goes straight to the scanner, search straight to the product search with all its databases.
        if (t == AddTab.BARCODE) { scanOnOpen = true; showSearch = true }
        if (t == AddTab.SEARCH) { scanOnOpen = false; showSearch = true }
    }

    val scrollState = rememberScrollState()
    var frequentTop by remember { mutableStateOf(0) }
    var frequentFocused by remember { mutableStateOf(false) }
    // While searching the frequent foods the field moves to the top so it and many suggestions stay visible above the keyboard.
    LaunchedEffect(frequentFocused) {
        if (frequentFocused) {
            kotlinx.coroutines.delay(350)
            scrollState.animateScrollTo(frequentTop)
        }
    }
    Column(Modifier.fillMaxSize().navigationBarsPadding().imePadding()) {
    Column(
        Modifier
            .weight(1f)
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = ::requestBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.add_back))
            }
            Text(
                stringResource(if (editing) R.string.add_title_edit else R.string.add_title),
                fontSize = 26.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.weight(1f),
            )
            if (editing) {
                IconButton(
                    onClick = { copyDialog = true },
                    enabled = state.items.any { it.toDraft() != null },
                ) {
                    Icon(Icons.Default.ContentCopy, contentDescription = stringResource(R.string.add_duplicate))
                }
                IconButton(onClick = { confirmDelete = true }) {
                    Icon(
                        Icons.Default.Delete,
                        contentDescription = stringResource(R.string.add_delete),
                        tint = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }

        MealChips(
            auto = state.mealAuto,
            autoMeal = state.autoMeal,
            selected = state.meal,
            onAuto = vm::setMealAuto,
            onSelect = vm::setMeal,
        )
        TimeButton(state.time, vm::setTime)

        if (state.phase != Phase.REVIEW) {
            AddTabs(if (state.phase == Phase.ANALYZING) AddTab.AI else tab, ::selectTab, enabled = state.phase != Phase.ANALYZING)
        }

        val photoPreviews: @Composable () -> Unit = {
            if (state.photos.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    state.photos.forEach { path ->
                        PhotoPreview(
                            path = path,
                            onRemove = { vm.removePhoto(path) },
                            removable = state.phase != Phase.ANALYZING,
                            modifier = Modifier.size(if (state.photos.size == 1) 180.dp else 120.dp),
                        )
                    }
                }
            }
        }
        if (state.phase == Phase.REVIEW) photoPreviews()

        state.error?.let { error ->
            ErrorCard(error, onOpenSettings = onOpenSettings)
        }

        when (state.phase) {
            Phase.INPUT, Phase.ANALYZING -> {
                val analyzing = state.phase == Phase.ANALYZING
                when (if (analyzing) AddTab.AI else tab) {
                    AddTab.FREQUENT -> {
                        FrequentSection(
                            vm, onTap = { quickFood = it }, onStar = ::starTapped,
                            onLongPress = { f -> removeAsk = f.name to { vm.removeFrequent(f) } },
                            modifier = Modifier.onGloballyPositioned { frequentTop = it.positionInParent().y.toInt() },
                            onFocusChanged = { frequentFocused = it },
                        )
                        // Room below the list so the section can scroll to the top even with the keyboard open.
                        if (frequentFocused) Spacer(Modifier.height(LocalConfiguration.current.screenHeightDp.dp))
                    }
                    AddTab.BARCODE -> OpenButton(Icons.Default.QrCodeScanner, R.string.db_scan_button) { scanOnOpen = true; showSearch = true }
                    AddTab.SEARCH -> OpenButton(Icons.Default.Search, R.string.db_search_button) { scanOnOpen = false; showSearch = true }
                    AddTab.AI -> {
                        FoodTextField(
                            value = state.text,
                            onValueChange = vm::setText,
                            label = stringResource(R.string.add_hint),
                            singleLine = false,
                            modifier = Modifier.fillMaxWidth().height(150.dp),
                        )
                        photoPreviews()
                        MediaButtons(enabled = !analyzing, canAddPhoto = state.canAddPhoto, onCamera = ::launchCamera, onGallery = ::launchGallery)
                        if (!hasKey && !analyzing && state.error == null) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    stringResource(R.string.err_no_key),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = onOpenSettings) { Text(stringResource(R.string.nav_settings)) }
                            }
                        }
                        if (analyzing) AnalysisProgressCard(state.running, onCancel = vm::cancelAnalysis)
                    }
                    AddTab.MANUAL -> ManualPanel(onAdd = vm::addEmptyItem, onImport = { importDialog = true }, onCopyJson = null)
                }
            }

            Phase.REVIEW -> ReviewSection(
                state, vm, hasKey, editing = editing, onSaveDish = { dishDialog = true },
                tab = tab, onTab = ::selectTab, onImport = { importDialog = true },
                onCopyJson = { vm.mealJson()?.let { MealClipboard.copy(context, it, R.string.meal_copied) } },
                onCamera = ::launchCamera, onGallery = ::launchGallery,
                onBarcode = { scanOnOpen = true; showSearch = true },
                onSearch = { scanOnOpen = false; showSearch = true },
                onPickFood = { quickFood = it }, onStar = ::starTapped,
                onLongPress = { f -> removeAsk = f.name to { vm.removeFrequent(f) } },
                onFrequentTop = { frequentTop = it }, frequentFocused = frequentFocused, onFrequentFocus = { frequentFocused = it },
            )
        }
    }

    // Pinned action bar: the main button stays reachable however long the content above gets.
    if (state.phase == Phase.REVIEW || (state.phase == Phase.INPUT && tab == AddTab.AI)) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            if (state.phase == Phase.INPUT) {
                Button(
                    onClick = { keyboard?.hide(); focusManager.clearFocus(); askNotificationPermissionOnce(); vm.analyze() },
                    enabled = state.canAnalyze,
                    modifier = Modifier.fillMaxWidth().height(60.dp),
                    shape = RoundedCornerShape(30.dp),
                    colors = ButtonDefaults.buttonColors(),
                ) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(22.dp))
                    Text(
                        stringResource(R.string.add_analyze),
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(start = 10.dp),
                    )
                }
            } else {
                Button(
                    onClick = { vm.save(onBack) },
                    enabled = state.items.isNotEmpty() && !state.saving,
                    modifier = Modifier.fillMaxWidth().height(60.dp),
                    shape = RoundedCornerShape(30.dp),
                ) {
                    Text(stringResource(R.string.add_save), fontSize = 17.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
    }

    quickFood?.let { food ->
        PortionSheet(
            title = food.name,
            drafts = remember(food) { food.toDrafts() },
            onDismiss = { quickFood = null },
            primaryLabel = stringResource(R.string.quick_save),
            onPrimary = { d -> quickFood = null; vm.quickSave(food, d, onBack) },
            secondaryLabel = stringResource(R.string.quick_to_meal),
            onSecondary = { d -> quickFood = null; vm.addFrequent(food, d) },
            onRemove = { quickFood = null; removeAsk = food.name to { vm.removeFrequent(food) } },
            removeLabel = if (food is FrequentFood.Favorite) R.string.favorite_remove else R.string.quick_remove,
            dropUnticked = true,
        )
    }
    removeAsk?.let { (name, doRemove) ->
        AlertDialog(
            onDismissRequest = { removeAsk = null },
            title = { Text(stringResource(R.string.remove_confirm_title)) },
            text = { Text(stringResource(R.string.remove_confirm_text, name)) },
            confirmButton = {
                TextButton(onClick = { removeAsk = null; doRemove() }) {
                    Text(stringResource(R.string.remove_confirm_yes), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { removeAsk = null }) { Text(stringResource(R.string.add_cancel)) } },
        )
    }
    favoriteEdit?.let { edit ->
        FavoriteEditDialog(
            initialName = edit.name,
            initialItems = edit.items,
            existing = edit.exists,
            onDismiss = { favoriteEdit = null },
            onSave = { name, items -> favoriteEdit = null; vm.saveFavorite(name, items, edit.oldKey) },
            onRemove = { favoriteEdit = null; edit.oldKey?.let { k -> removeAsk = edit.name to { vm.removeFavorite(k) } } },
        )
    }
    if (showSearch) {
        FoodSearchDialog(
            search = vm::searchProducts,
            lookup = vm::productByBarcode,
            onPick = vm::addProduct,
            onDismiss = { showSearch = false; scanOnOpen = false },
            scanOnOpen = scanOnOpen,
            onScanStarted = { scanOnOpen = false },
        )
    }
    if (importDialog) {
        ImportMealDialog(onDismiss = { importDialog = false }, onImport = vm::importMeal)
    }
    if (dishDialog) {
        DishNameDialog(initial = state.title, onDismiss = { dishDialog = false }, onSave = vm::saveDish)
    }

    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text(stringResource(R.string.leave_title)) },
            text = { Text(stringResource(R.string.leave_text)) },
            confirmButton = {
                TextButton(onClick = { confirmLeave = false; vm.save(onBack) }) { Text(stringResource(R.string.leave_save)) }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { confirmLeave = false; onBack() }) {
                        Text(stringResource(R.string.leave_discard), color = MaterialTheme.colorScheme.error)
                    }
                    TextButton(onClick = { confirmLeave = false }) { Text(stringResource(R.string.leave_continue)) }
                }
            },
        )
    }

    if (copyDialog) {
        CopyDialog(
            onDismiss = { copyDialog = false },
            onConfirm = { date, time -> copyDialog = false; vm.stageDuplicate(date, time); onDuplicate() },
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.add_delete_title)) },
            text = { Text(stringResource(R.string.add_delete_text)) },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; vm.delete(onBack) }) {
                    Text(stringResource(R.string.add_delete_yes), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.add_cancel)) }
            },
        )
    }
}

@Composable
private fun ReviewSection(
    state: AddUiState,
    vm: AddViewModel,
    hasKey: Boolean,
    editing: Boolean,
    onSaveDish: () -> Unit,
    tab: AddTab,
    onTab: (AddTab) -> Unit,
    onImport: () -> Unit,
    onCopyJson: () -> Unit,
    onCamera: () -> Unit,
    onGallery: () -> Unit,
    onBarcode: () -> Unit,
    onSearch: () -> Unit,
    onPickFood: (FrequentFood) -> Unit,
    onStar: (FrequentFood) -> Unit,
    onLongPress: (FrequentFood) -> Unit,
    onFrequentTop: (Int) -> Unit,
    frequentFocused: Boolean,
    onFrequentFocus: (Boolean) -> Unit,
) {
    val keyboardController = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val colors = MaterialTheme.nutrients
    val order by vm.nutrientOrder.collectAsStateWithLifecycle()

    var adjust by remember { mutableStateOf(false) }
    val adjustable = state.items.mapNotNull { f -> f.toDraft()?.takeIf { (it.grams ?: 0.0) > 0.0 }?.let { f.key to it } }

    FoodCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            FoodTextField(
                value = state.title,
                onValueChange = vm::setTitle,
                label = stringResource(R.string.meal_name),
                modifier = Modifier.fillMaxWidth(),
                trailing = { Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(18.dp)) },
            )
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "${state.totalKcal.toInt()}",
                    fontSize = 44.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = colors.kcal,
                )
                Text(
                    stringResource(R.string.unit_kcal),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }
            val totals = mapOf(
                Nutrient.PROTEIN to state.totalProtein, Nutrient.CARBS to state.totalCarbs,
                Nutrient.FAT to state.totalFat, Nutrient.FIBER to state.totalFiber,
            )
            val energy = totals.entries.sumOf { it.value * it.key.kcalPerGram() }
            if (energy > 0 && de.mox.foodlog.ui.LocalTrackedNutrients.current.hasAllMacros) {
                Row(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp))) {
                    order.filter { it.kcalPerGram() > 0 }.forEach { n ->
                        val w = (totals.getValue(n) * n.kcalPerGram() / energy).toFloat()
                        if (w > 0f) Box(Modifier.weight(w).fillMaxHeight().background(n.color(colors)))
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                order.forEach { n ->
                    val total = totals.getValue(n)
                    val percent = if (energy > 0 && n.kcalPerGram() > 0) (total * n.kcalPerGram() / energy * 100).roundToInt() else null
                    Macro(stringResource(n.labelRes), total, n.color(colors), percent)
                }
            }
            // Used often, so it sits at the top of the meal: full width, but slimmer and lighter than the save button.
            if (adjustable.isNotEmpty() && !state.saving) {
                FilledTonalButton(
                    onClick = { adjust = true },
                    modifier = Modifier.fillMaxWidth().height(44.dp), shape = RoundedCornerShape(22.dp), colors = mediaButtonColors(),
                ) { Text(stringResource(R.string.meal_adjust), style = MaterialTheme.typography.titleSmall, maxLines = 1) }
            }
        }
    }

    // C1: change the amounts of the whole meal in one go (weight per ingredient plus one extra amount).
    if (adjust && adjustable.isNotEmpty()) {
        val snapshot = remember { adjustable }
        PortionSheet(
            title = state.title.ifBlank { stringResource(R.string.meal_adjust) },
            drafts = snapshot.map { it.second },
            onDismiss = { adjust = false },
            primaryLabel = stringResource(R.string.portion_apply),
            onPrimary = { d -> adjust = false; vm.applyDrafts(snapshot.map { it.first }.zip(d).toMap()) },
        )
    }

    state.items.forEach { item ->
        ItemCard(
            item = item,
            order = order,
            onChange = { transform -> vm.updateItem(item.key, transform) },
            onRemove = { vm.removeItem(item.key) },
        )
    }

    // Remember the meal as a dish: below the ingredients and small.
    if (!state.saving && state.items.any { it.toDraft() != null }) {
        OutlinedButton(
            onClick = onSaveDish, enabled = !state.dishSaved,
            modifier = Modifier.fillMaxWidth().height(40.dp), shape = RoundedCornerShape(20.dp), contentPadding = PaddingValues(horizontal = 10.dp),
        ) {
            Icon(
                if (state.dishSaved) Icons.Default.Check else Icons.Default.StarBorder,
                contentDescription = null, modifier = Modifier.size(16.dp),
            )
            Text(
                stringResource(if (state.dishSaved) R.string.dish_saved else R.string.dish_save),
                style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 4.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }

    // Adding more: the same tab bar as on the input page, below the ingredients so nobody has to scroll up.
    AddTabs(tab, onTab)
    when (tab) {
        AddTab.FREQUENT -> {
            FrequentSection(
                vm, onTap = onPickFood, onStar = onStar, onLongPress = onLongPress,
                modifier = Modifier.onGloballyPositioned { onFrequentTop(it.positionInParent().y.toInt()) },
                onFocusChanged = onFrequentFocus,
            )
            // Room below the list so the search field can scroll to the top of the screen with the keyboard open.
            if (frequentFocused) Spacer(Modifier.height(LocalConfiguration.current.screenHeightDp.dp))
        }
        AddTab.BARCODE -> OpenButton(Icons.Default.QrCodeScanner, R.string.db_scan_button, onBarcode)
        AddTab.SEARCH -> OpenButton(Icons.Default.Search, R.string.db_search_button, onSearch)
        AddTab.AI -> {
            // Two sub-buttons: add something new (photo, gallery) or change the estimate with a short text.
            var change by rememberSaveable { mutableStateOf(false) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !change, onClick = { change = false }, label = { Text(stringResource(R.string.ai_add)) })
                if (hasKey) FilterChip(selected = change, onClick = { change = true }, label = { Text(stringResource(R.string.ai_change)) })
            }
            if (change && hasKey) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                    FoodTextField(
                        value = state.refine,
                        onValueChange = vm::setRefine,
                        label = stringResource(R.string.add_refine_hint),
                        singleLine = false, minLines = 1, maxLines = 8,
                        modifier = Modifier.weight(1f),
                    )
                    FilledTonalButton(
                        onClick = { keyboardController?.hide(); focusManager.clearFocus(); vm.refine() },
                        enabled = state.refine.isNotBlank(),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.height(56.dp),
                    ) { Icon(Icons.Default.AutoAwesome, contentDescription = stringResource(R.string.add_refine)) }
                }
            } else {
                MediaButtons(enabled = true, canAddPhoto = state.canAddPhoto, onCamera = onCamera, onGallery = onGallery)
            }
        }
        AddTab.MANUAL -> ManualPanel(
            onAdd = vm::addEmptyItem, onImport = onImport,
            onCopyJson = if (state.items.any { it.toDraft() != null } && !state.saving) onCopyJson else null,
        )
    }

    state.notes?.takeIf { it.isNotBlank() }?.let {
        Text(
            it,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }

    val showUsage by vm.showTokenUsage.collectAsStateWithLifecycle()
    if (showUsage && state.usage.isNotEmpty()) {
        state.usage.forEach { u ->
            Text(
                stringResource(R.string.usage_line, u.model, u.total, u.promptTokens, u.completionTokens),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }

    if (state.invalid) {
        Text(
            stringResource(R.string.add_invalid),
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodyMedium,
        )
    }

    if (!editing) {
        TextButton(onClick = vm::startOver, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.add_start_over))
        }
    }
}

/** The four ways to add food, as one bar: frequent and favorites, barcode, AI / photo, manual. */
enum class AddTab { FREQUENT, BARCODE, SEARCH, AI, MANUAL }

@Composable
private fun AddTabs(selected: AddTab, onSelect: (AddTab) -> Unit, enabled: Boolean = true) {
    @Composable
    fun RowScope.Tab(tab: AddTab, icon: androidx.compose.ui.graphics.vector.ImageVector, label: Int) {
        val on = tab == selected
        val container = if (on) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
        val content = if (on) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
        Column(
            Modifier
                .weight(1f)
                .height(56.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(container)
                .selectable(selected = on, enabled = enabled, role = Role.Tab, onClick = { onSelect(tab) }),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(22.dp))
            Text(stringResource(label), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium, color = content, maxLines = 1)
        }
    }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Tab(AddTab.FREQUENT, Icons.Default.StarBorder, R.string.tab_frequent)
        Tab(AddTab.BARCODE, Icons.Default.QrCodeScanner, R.string.tab_barcode)
        Tab(AddTab.SEARCH, Icons.Default.Search, R.string.tab_search)
        if (de.mox.foodlog.ui.LocalAiEnabled.current) Tab(AddTab.AI, Icons.Default.AutoAwesome, R.string.tab_ai)
        Tab(AddTab.MANUAL, Icons.Default.Edit, R.string.tab_manual)
    }
}

@Composable
private fun RowScope.SourceButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: Int, on: Boolean, onClick: () -> Unit) {
    FilledTonalButton(
        onClick = onClick, enabled = on,
        modifier = Modifier.weight(1f).height(56.dp), shape = RoundedCornerShape(20.dp), colors = mediaButtonColors(),
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
        Text(stringResource(label), modifier = Modifier.padding(start = 8.dp), maxLines = 1)
    }
}

/** Photo and gallery: the content of the AI / photo tab next to the description field. */
@Composable
private fun MediaButtons(enabled: Boolean, canAddPhoto: Boolean, onCamera: () -> Unit, onGallery: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        SourceButton(Icons.Default.CameraAlt, R.string.add_camera, enabled && canAddPhoto, onCamera)
        SourceButton(Icons.Default.PhotoLibrary, R.string.add_gallery, enabled && canAddPhoto, onGallery)
    }
}

/** One wide button that (re)opens the scanner or the product search; the tab itself already opens it once. */
@Composable
private fun OpenButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: Int, onClick: () -> Unit) {
    FilledTonalButton(
        onClick = onClick, modifier = Modifier.fillMaxWidth().height(56.dp), shape = RoundedCornerShape(20.dp), colors = mediaButtonColors(),
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
        Text(stringResource(label), modifier = Modifier.padding(start = 8.dp), maxLines = 1)
    }
}

/** Manual entry, importing a meal from text and copying it as JSON; the copy button only exists once the meal has items. */
@Composable
private fun ManualPanel(onAdd: () -> Unit, onImport: () -> Unit, onCopyJson: (() -> Unit)?) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FilledTonalButton(
            onClick = onAdd, modifier = Modifier.fillMaxWidth().height(56.dp), shape = RoundedCornerShape(20.dp), colors = mediaButtonColors(),
        ) {
            Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(stringResource(R.string.add_manual), modifier = Modifier.padding(start = 8.dp), maxLines = 1)
        }
        OutlinedButton(onClick = onImport, modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(24.dp)) {
            Icon(Icons.Default.Code, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(stringResource(R.string.import_open), modifier = Modifier.padding(start = 6.dp), maxLines = 1)
        }
        if (onCopyJson != null) {
            OutlinedButton(onClick = onCopyJson, modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(24.dp)) {
                Icon(Icons.Default.Code, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.meal_copy_json), modifier = Modifier.padding(start = 6.dp), maxLines = 1)
            }
        }
    }
}

/** Favorites first, then the frequently eaten foods, with one search field; used on the input page and in the meal review. */
@Composable
private fun FrequentSection(
    vm: AddViewModel,
    onTap: (FrequentFood) -> Unit,
    onStar: (FrequentFood) -> Unit,
    onLongPress: (FrequentFood) -> Unit,
    modifier: Modifier = Modifier,
    onFocusChanged: (Boolean) -> Unit = {},
) {
    val frequent by vm.frequent.collectAsStateWithLifecycle()
    val favorites by vm.favorites.collectAsStateWithLifecycle()
    val favoriteKeys by vm.favoriteKeys.collectAsStateWithLifecycle()
    val query by vm.frequentQuery.collectAsStateWithLifecycle()
    val foods: List<FrequentFood> = remember(favorites, frequent) { listOrder(favorites, frequent, ::favoriteKey) }
    if (foods.isNotEmpty() || query.isNotBlank()) {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionTitle(stringResource(R.string.frequent_and_favorites))
            FoodTextField(
                value = query,
                onValueChange = { vm.frequentQuery.value = it },
                label = stringResource(R.string.frequent_search),
                modifier = Modifier.fillMaxWidth().onFocusChanged { onFocusChanged(it.isFocused) },
            )
            if (foods.isEmpty()) {
                Text(
                    stringResource(R.string.frequent_none),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            } else {
                Text(
                    stringResource(R.string.frequent_hint),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
                FrequentChips(foods, onTap = onTap, favoriteKeys = favoriteKeys, onStar = onStar, onLongPress = onLongPress)
            }
        }
    }
}

@Composable
private fun Macro(label: String, value: Double, color: androidx.compose.ui.graphics.Color, percent: Int?) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text("${value.toInt()} ${stringResource(R.string.unit_g)}", fontWeight = FontWeight.Bold, color = color)
        Text(
            percent?.let { "$it %" } ?: "–",
            style = MaterialTheme.typography.labelSmall,
            color = color,
        )
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ItemCard(
    item: ItemForm,
    order: List<Nutrient>,
    onChange: ((ItemForm) -> ItemForm) -> Unit,
    onRemove: () -> Unit,
) {
    // Analysed items start collapsed; a freshly added empty one opens for typing.
    var expanded by rememberSaveable(item.key) { mutableStateOf(item.name.isBlank()) }
    val unit = stringResource(R.string.unit_g)
    val energy = remember(item.protein, item.carbs, item.fat) { macroEnergy(item) }

    FoodCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable { expanded = !expanded }.padding(vertical = 8.dp),
                ) {
                    Text(
                        item.name.ifBlank { stringResource(R.string.add_item_name) },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        listOfNotNull(
                            item.grams.takeIf { it.isNotBlank() }?.let { "$it $unit" },
                            "${item.kcal.ifBlank { "0" }} ${stringResource(R.string.unit_kcal)}",
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { expanded = !expanded }) {
                    Icon(
                        if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = stringResource(if (expanded) R.string.add_item_collapse else R.string.add_item_expand),
                    )
                }
                IconButton(onClick = onRemove) {
                    Icon(Icons.Default.Close, contentDescription = stringResource(R.string.add_item_remove))
                }
            }
            if ((item.grams.toDoubleOrNull() ?: 0.0) > 0.0) {
                AddGramsRow(item.key, item.name) { x -> onChange { it.withGrams(fmtAmount(((it.grams.toDoubleOrNull() ?: 0.0) + x).coerceAtLeast(1.0))) } }
            }
            ItemMacros(item, order, energy, Modifier.padding(end = 12.dp))
            if (expanded) {
                Column(Modifier.padding(end = 12.dp, top = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FoodTextField(
                        value = item.name,
                        onValueChange = { v -> onChange { it.copy(name = v) } },
                        label = stringResource(R.string.add_item_name),
                        isError = item.name.isBlank(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    NumberRow(
                        stringResource(R.string.add_item_grams), item.grams, { v -> onChange { it.withGrams(v) } },
                        stringResource(R.string.nutrient_kcal), item.kcal,
                        { v -> onChange { it.copy(kcal = v, ref = null) } },
                    )
                    order.chunked(2).forEach { pair ->
                        val second = pair.getOrNull(1)
                        NumberRow(
                            stringResource(pair[0].labelRes), item.value(pair[0]), { v -> onChange { it.withValue(pair[0], v) } },
                            second?.let { stringResource(it.labelRes) }, second?.let { item.value(it) }.orEmpty(),
                            { v -> second?.let { n -> onChange { it.withValue(n, v) } } },
                        )
                    }
                }
            }
        }
    }
}

/** One field for extra grams on an ingredient; its "+" can be tapped to become "−". Amount and nutrition change in proportion. */
@Composable
private fun AddGramsRow(key: Long, name: String, onAdd: (Double) -> Unit) {
    var text by rememberSaveable(key) { mutableStateOf("") }
    var minus by rememberSaveable(key) { mutableStateOf(false) }
    val value = text.toDoubleOrNull() ?: 0.0
    Row(Modifier.padding(end = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SignedGramsField(
            text = text, onText = { text = it }, minus = minus, onMinus = { minus = !minus },
            label = stringResource(R.string.item_extra_grams, name), modifier = Modifier.width(112.dp),
        )
        FilledTonalButton(
            onClick = { onAdd(if (minus) -value else value); text = "" }, enabled = value > 0.0,
            modifier = Modifier.size(40.dp), shape = RoundedCornerShape(12.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
        ) { Icon(Icons.Default.Check, contentDescription = stringResource(R.string.item_extra_grams, name)) }
    }
}

/** The item's nutrition in one small block: a stacked bar of the energy shares, then one row with grams and percent per nutrient. */
@Composable
private fun ItemMacros(item: ItemForm, order: List<Nutrient>, energy: Double, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.nutrients
    val unit = stringResource(R.string.unit_g)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (de.mox.foodlog.ui.LocalTrackedNutrients.current.hasAllMacros) Row(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
            if (energy > 0) {
                order.filter { it.kcalPerGram() > 0 }.forEach { n ->
                    val share = ((item.value(n).toDoubleOrNull() ?: 0.0) * n.kcalPerGram() / energy).toFloat()
                    if (share > 0f) Box(Modifier.weight(share).fillMaxHeight().background(n.color(colors)))
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            order.forEach { n ->
                val grams = item.value(n).toDoubleOrNull() ?: 0.0
                val percent = if (energy > 0 && n.kcalPerGram() > 0) (grams * n.kcalPerGram() / energy * 100).roundToInt() else null
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        buildAnnotatedString {
                            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append("${formatGrams(grams)} $unit") }
                            if (percent != null) append(" · $percent %")
                        },
                        style = MaterialTheme.typography.labelSmall, color = n.color(colors), maxLines = 1,
                    )
                    Text(
                        stringResource(n.labelRes), style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

private fun Nutrient.kcalPerGram(): Double = when (this) {
    Nutrient.PROTEIN, Nutrient.CARBS -> 4.0
    Nutrient.FAT -> 9.0
    Nutrient.FIBER -> 0.0 // fibre is already part of the carbohydrates
}

/** Energy implied by the macros; the shares are measured against this so they add up to 100 %. */
private fun macroEnergy(item: ItemForm): Double =
    Nutrient.entries.sumOf { (item.value(it).toDoubleOrNull() ?: 0.0) * it.kcalPerGram() }

private fun formatGrams(v: Double): String =
    if (v == v.roundToInt().toDouble()) v.roundToInt().toString() else String.format(java.util.Locale.US, "%.1f", v)

@Composable
private fun NumberRow(
    labelA: String, valueA: String, onA: (String) -> Unit,
    labelB: String?, valueB: String, onB: (String) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        FoodTextField(
            value = valueA, onValueChange = { onA(it.decimalInput()) }, label = labelA,
            keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f),
        )
        if (labelB == null) Spacer(Modifier.weight(1f)) else FoodTextField(
            value = valueB, onValueChange = { onB(it.decimalInput()) }, label = labelB,
            keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MealChips(auto: Boolean, autoMeal: Meal, selected: Meal, onAuto: () -> Unit, onSelect: (Meal) -> Unit) {
    val colors = FilterChipDefaults.filterChipColors(
        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
            selected = auto,
            onClick = onAuto,
            label = {
                Text(
                    if (auto) stringResource(R.string.meal_auto_value, stringResource(autoMeal.labelRes()))
                    else stringResource(R.string.meal_auto),
                )
            },
            colors = colors,
        )
        Meal.entries.forEach { meal ->
            FilterChip(
                selected = if (auto) meal == autoMeal else meal == selected,
                onClick = { onSelect(meal) },
                label = { Text(stringResource(meal.labelRes())) },
                colors = colors,
            )
        }
    }
}

/** Asks on which day and at what time a copied meal is logged; starts with today and the current time. */
@Composable
private fun CopyDialog(onDismiss: () -> Unit, onConfirm: (LocalDate, java.time.LocalTime) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var date by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    var minutes by rememberSaveable { mutableStateOf(java.time.LocalTime.now().let { it.hour * 60 + it.minute }) }
    val day = LocalDate.parse(date)
    val time = java.time.LocalTime.of(minutes / 60, minutes % 60)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.copy_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.copy_text))
                OutlinedButton(
                    onClick = {
                        android.app.DatePickerDialog(
                            context, { _, y, m, d -> date = LocalDate.of(y, m + 1, d).toString() },
                            day.year, day.monthValue - 1, day.dayOfMonth,
                        ).show()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(day.format(java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.FULL))) }
                OutlinedButton(
                    onClick = {
                        android.app.TimePickerDialog(
                            context, { _, h, m -> minutes = h * 60 + m }, time.hour, time.minute,
                            android.text.format.DateFormat.is24HourFormat(context),
                        ).show()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(time.format(java.time.format.DateTimeFormatter.ofLocalizedTime(java.time.format.FormatStyle.SHORT))) }
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(day, time) }) { Text(stringResource(R.string.copy_confirm)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.add_cancel)) } },
    )
}

@Composable
private fun TimeButton(time: java.time.LocalTime, onPick: (java.time.LocalTime) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val text = time.format(java.time.format.DateTimeFormatter.ofLocalizedTime(java.time.format.FormatStyle.SHORT))
    androidx.compose.material3.AssistChip(
        onClick = {
            android.app.TimePickerDialog(
                context,
                { _, hour, minute -> onPick(java.time.LocalTime.of(hour, minute)) },
                time.hour, time.minute,
                android.text.format.DateFormat.is24HourFormat(context),
            ).show()
        },
        label = { Text(stringResource(R.string.add_time, text)) },
        leadingIcon = { Icon(androidx.compose.material.icons.Icons.Default.Schedule, contentDescription = null) },
    )
}

@Composable
private fun PhotoPreview(path: String, onRemove: () -> Unit, removable: Boolean, modifier: Modifier = Modifier) {
    val bitmap by produceState<Bitmap?>(null, path) {
        value = withContext(Dispatchers.IO) { PhotoStore.thumbnail(path) }
    }
    Box(
        modifier
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        bitmap?.let {
            Image(
                bitmap = it.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (removable) {
            IconButton(
                onClick = onRemove,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .size(36.dp)
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.8f), CircleShape),
            ) {
                Icon(Icons.Default.Close, contentDescription = stringResource(R.string.add_photo_remove))
            }
        }
    }
}

@Composable
private fun ErrorCard(error: LlmException, onOpenSettings: () -> Unit) {
    val context = LocalContext.current
    FoodCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                error.message(context),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
            if (error is LlmException.MissingKey || error is LlmException.Unauthorized ||
                error is LlmException.NoVision || error is LlmException.NoCredits
            ) {
                TextButton(onClick = onOpenSettings) { Text(stringResource(R.string.nav_settings)) }
            }
        }
    }
}

@Composable
private fun mediaButtonColors() = ButtonDefaults.filledTonalButtonColors(
    containerColor = MaterialTheme.colorScheme.primaryContainer,
    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
)

private fun ItemForm.value(n: Nutrient): String = when (n) {
    Nutrient.PROTEIN -> protein
    Nutrient.CARBS -> carbs
    Nutrient.FAT -> fat
    Nutrient.FIBER -> fiber
}

private fun ItemForm.withValue(n: Nutrient, v: String): ItemForm = when (n) {
    Nutrient.PROTEIN -> copy(protein = v, ref = null)
    Nutrient.CARBS -> copy(carbs = v, ref = null)
    Nutrient.FAT -> copy(fat = v, ref = null)
    Nutrient.FIBER -> copy(fiber = v, ref = null)
}

@Composable
private fun AnalysisProgressCard(running: RunnerState.Running?, onCancel: () -> Unit) {
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        while (true) { kotlinx.coroutines.delay(250); now = System.currentTimeMillis() }
    }
    val r = running
    val secs = r?.let { ((now - it.stepSince) / 1000).toInt().coerceAtLeast(0) } ?: 0
    val total = r?.let { ((now - it.startedAt) / 1000).toInt().coerceAtLeast(0) } ?: 0
    val target = when (r?.step) {
        null, RunStep.PREPARING -> 0.03f
        RunStep.UPLOADING -> 0.05f + 0.25f * r.fraction
        RunStep.WAITING -> 0.30f + 0.55f * (1f - kotlin.math.exp(-(now - r.stepSince) / 30_000f))
        RunStep.RECEIVING -> 0.88f
        RunStep.PARSING -> 0.95f
        RunStep.RETRY_WAIT, RunStep.NO_NETWORK -> 0f
    }
    val progress by androidx.compose.animation.core.animateFloatAsState(target, label = "analysis")
    val indeterminate = r?.step == RunStep.RETRY_WAIT || r?.step == RunStep.NO_NETWORK
    val label = when (r?.step) {
        null, RunStep.PREPARING -> stringResource(R.string.step_preparing)
        RunStep.UPLOADING -> stringResource(if (r.hasPhotos) R.string.step_uploading_photo else R.string.step_uploading)
        RunStep.WAITING -> stringResource(R.string.step_waiting, secs)
        RunStep.RECEIVING -> stringResource(R.string.step_receiving)
        RunStep.PARSING -> stringResource(R.string.step_parsing)
        RunStep.RETRY_WAIT -> stringResource(R.string.step_retry_wait, r.waitSec)
        RunStep.NO_NETWORK -> stringResource(R.string.step_no_network)
    }
    val reason = when (r?.reason) {
        RetryReason.NETWORK -> R.string.retry_reason_network
        RetryReason.SERVER -> R.string.retry_reason_server
        RetryReason.RATE_LIMIT -> R.string.retry_reason_rate
        RetryReason.BAD_REPLY -> R.string.retry_reason_bad
        null -> null
    }
    FoodCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.add_analyzing), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            if (indeterminate) androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth())
            else androidx.compose.material3.LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            Text(label, style = MaterialTheme.typography.bodyMedium)
            val waiting = r?.step == RunStep.RETRY_WAIT || r?.step == RunStep.NO_NETWORK
            if (r != null && (r.attempt > 1 || waiting)) {
                Text(
                    stringResource(R.string.add_retrying, if (waiting) r.attempt + 1 else r.attempt, r.attempts) + (reason?.let { " · " + stringResource(it) } ?: ""),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                stringResource(R.string.analysis_background_hint) + if (total >= 10) " · ${total} s" else "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(onClick = onCancel) { Text(stringResource(R.string.analysis_cancel)) }
        }
    }
}
