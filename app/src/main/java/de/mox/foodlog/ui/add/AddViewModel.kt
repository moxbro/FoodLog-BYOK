package de.mox.foodlog.ui.add

import de.mox.foodlog.util.MealJson
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import de.mox.foodlog.AppContainer
import de.mox.foodlog.data.settings.Nutrient
import de.mox.foodlog.data.repo.FrequentFood
import de.mox.foodlog.data.pending.PendingAnalysis
import de.mox.foodlog.data.food.FoodProduct
import de.mox.foodlog.data.llm.isTransient
import de.mox.foodlog.data.db.Meal
import de.mox.foodlog.data.llm.AnalysisRequest
import de.mox.foodlog.data.llm.AnalyzedItem
import de.mox.foodlog.data.llm.LlmException
import de.mox.foodlog.data.llm.MealAnalysis
import de.mox.foodlog.data.llm.RunnerState
import de.mox.foodlog.data.llm.TokenUsage
import de.mox.foodlog.data.llm.plusUsage
import de.mox.foodlog.data.repo.DraftItem
import de.mox.foodlog.data.repo.EntryDraft
import de.mox.foodlog.data.repo.LoggedMeal
import de.mox.foodlog.data.repo.MealClassifier
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import de.mox.foodlog.ui.container
import de.mox.foodlog.util.PhotoStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale

enum class Phase { INPUT, ANALYZING, REVIEW }

internal fun fmtAmount(value: Double): String {
    val rounded = Math.round(value * 10) / 10.0
    return if (rounded == rounded.toLong().toDouble()) rounded.toLong().toString() else rounded.toString()
}

/** One editable row; numbers are kept as text so half-typed input is not mangled. */
data class ItemForm(
    val key: Long,
    val name: String = "",
    val grams: String = "",
    val kcal: String = "",
    val carbs: String = "",
    val protein: String = "",
    val fat: String = "",
    val fiber: String = "",
    /** Amount and nutrition before the first amount edit; changing the amount scales from here. Reset on any manual nutrition edit.
     *  An empty list means the amount was typed into an item that had none: nutrition stays untouched. */
    val ref: List<Double>? = null,
) {
    /** Sets the amount and scales all nutrition values proportionally. */
    fun withGrams(value: String): ItemForm {
        // No amount before: typing one (digit by digit) must not rescale values the user entered.
        if (ref?.isEmpty() == true || (ref == null && grams.toDoubleOrNull()?.takeIf { it > 0 } == null)) {
            return copy(grams = value, ref = emptyList())
        }
        val base = ref ?: grams.toDoubleOrNull()?.takeIf { it > 0 }?.let { g ->
            listOf(g) + listOf(kcal, carbs, protein, fat, fiber).map { it.toDoubleOrNull() ?: 0.0 }
        }
        val newGrams = value.toDoubleOrNull()
        if (base == null || newGrams == null || newGrams <= 0) return copy(grams = value, ref = base)
        val k = newGrams / base[0]
        fun scaled(i: Int) = fmtAmount(base[i] * k)
        return copy(
            grams = value, ref = base,
            kcal = scaled(1), carbs = scaled(2), protein = scaled(3), fat = scaled(4), fiber = scaled(5),
        )
    }

    fun toDraft(): DraftItem? {
        if (name.isBlank()) return null
        fun num(s: String): Double? = if (s.isBlank()) 0.0 else s.toDoubleOrNull()
        return DraftItem(
            name = name.trim(),
            grams = grams.toDoubleOrNull(),
            kcal = num(kcal) ?: return null,
            carbs = num(carbs) ?: return null,
            protein = num(protein) ?: return null,
            fat = num(fat) ?: return null,
            fiber = num(fiber) ?: return null,
        )
    }
}

data class AddUiState(
    val editingId: Long = 0,
    val date: LocalDate = LocalDate.now(),
    val timestamp: Long? = null,
    val meal: Meal = Meal.LUNCH,
    /** New meals pick their slot automatically (small meal near a main meal joins it, else snack). */
    val mealAuto: Boolean = true,
    val autoMeal: Meal = Meal.SNACK,
    val time: LocalTime = LocalTime.now().withSecond(0).withNano(0),
    val timeEdited: Boolean = false,
    val text: String = "",
    val photos: List<String> = emptyList(),
    val title: String = "",
    val items: List<ItemForm> = emptyList(),
    val notes: String? = null,
    val refine: String = "",
    val phase: Phase = Phase.INPUT,
    val error: LlmException? = null,
    val invalid: Boolean = false,
    val saving: Boolean = false,
    val loading: Boolean = false,
    val finished: Boolean = false,
    /** Live status of the running analysis (step, progress, retry countdown); null when nothing runs. */
    val running: RunnerState.Running? = null,
    val dishSaved: Boolean = false,
    /** Tokens used for this meal so far; only filled while the usage option is on. */
    val usage: List<TokenUsage> = emptyList(),
    /** [signature] of the meal as it was opened or last saved; unsaved changes are detected against it. */
    val baseline: String = "",
) {
    /** Items, title, slot and time in one string; empty while no item is entered. */
    fun signature(): String =
        if (items.isEmpty()) "" else listOf(title, if (mealAuto) "auto" else meal.name, time.toString()).plus(
            items.map { listOf(it.name, it.grams, it.kcal, it.carbs, it.protein, it.fat, it.fiber).joinToString("|") },
        ).joinToString("\n")
    val dirty: Boolean get() = signature() != baseline
    val totalKcal: Double get() = items.sumOf { it.kcal.toDoubleOrNull() ?: 0.0 }
    val totalCarbs: Double get() = items.sumOf { it.carbs.toDoubleOrNull() ?: 0.0 }
    val totalProtein: Double get() = items.sumOf { it.protein.toDoubleOrNull() ?: 0.0 }
    val totalFat: Double get() = items.sumOf { it.fat.toDoubleOrNull() ?: 0.0 }
    val totalFiber: Double get() = items.sumOf { it.fiber.toDoubleOrNull() ?: 0.0 }
    val canAnalyze: Boolean get() = text.isNotBlank() || photos.isNotEmpty()
    val canAddPhoto: Boolean get() = photos.size < AddViewModel.MAX_PHOTOS
    val effectiveMeal: Meal get() = if (mealAuto) autoMeal else meal
}

class AddViewModel(
    private val container: AppContainer,
    private val entryId: Long,
) : ViewModel() {
    private var nextKey = 1L
    private val _state = MutableStateFlow(
        container.selectedDate.value.let { day ->
            val time = if (day == LocalDate.now()) LocalTime.now().withSecond(0).withNano(0) else LocalTime.NOON
            AddUiState(date = day, meal = mealForNow(), autoMeal = MealClassifier.byClock(time), time = time)
        },
    )
    val state: StateFlow<AddUiState> = _state.asStateFlow()

    val frequentQuery = MutableStateFlow("")

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val frequent: StateFlow<List<FrequentFood>> = frequentQuery
        .flatMapLatest { q -> container.foods.frequent(if (q.isBlank()) 12 else 40, q) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val favorites: StateFlow<List<FrequentFood.Favorite>> = frequentQuery
        .flatMapLatest { q -> container.foods.favorites(q) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val favoriteKeys: StateFlow<Set<String>> = container.foods.favoriteKeys()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    val showTokenUsage: StateFlow<Boolean> = container.settings.settings
        .map { it.showTokenUsage }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val hasKey: StateFlow<Boolean> = combine(container.settings.hasApiKey, container.settings.settings) { key, s -> key && s.aiEnabled }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), container.settings.hasApiKey.value)

    val nutrientOrder: StateFlow<List<Nutrient>> = container.settings.settings
        .map { it.shownNutrients }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Nutrient.DEFAULT_ORDER)

    init {
        // Keep the automatic meal slot in step with the amount, time and day being logged.
        viewModelScope.launch {
            _state.map { listOf(it.totalKcal, it.time, it.date, it.mealAuto, it.editingId) }
                .distinctUntilChanged()
                .collect { refreshAutoMeal() }
        }
        viewModelScope.launch { container.analysis.state.collect { handleRunner(it) } }
        if (entryId == 0L && container.resumePending) {
            container.resumePending = false
            container.pending.pending.value?.let { resume(it) }
        }
        if (entryId == 0L) {
            container.duplicateDraft?.let { draft ->
                container.duplicateDraft = null
                _state.update {
                    it.copy(
                        items = draft.items.map { d -> d.toForm() }, title = draft.title, phase = Phase.REVIEW,
                        date = draft.date ?: it.date, time = draft.time ?: it.time, timeEdited = draft.time != null || it.timeEdited,
                    )
                }
            }
        }
        if (entryId != 0L) {
            _state.update { it.copy(loading = true) }
            viewModelScope.launch {
                val loaded = container.foods.get(entryId)
                if (loaded == null) {
                    _state.update { it.copy(loading = false) }
                    return@launch
                }
                val zone = ZoneId.systemDefault()
                _state.update {
                    it.copy(
                        editingId = entryId,
                        date = java.time.Instant.ofEpochMilli(loaded.entry.timestamp).atZone(zone).toLocalDate(),
                        timestamp = loaded.entry.timestamp,
                        meal = loaded.entry.meal,
                        mealAuto = false,
                        time = java.time.Instant.ofEpochMilli(loaded.entry.timestamp).atZone(zone).toLocalTime()
                            .withSecond(0).withNano(0),
                        text = "",
                        title = loaded.entry.description,
                        photos = listOfNotNull(loaded.entry.photoPath?.takeIf { File(it).exists() }),
                        items = loaded.items.map { item ->
                            ItemForm(
                                key = nextKey++, name = item.name,
                                grams = item.grams?.let(::fmt).orEmpty(),
                                kcal = fmt(item.kcal), carbs = fmt(item.carbs), protein = fmt(item.protein),
                                fat = fmt(item.fat), fiber = fmt(item.fiber),
                            )
                        },
                        phase = Phase.REVIEW,
                        loading = false,
                        usage = if (container.settings.current().showTokenUsage) container.usage.get(loaded.entry.uuid) else emptyList(),
                    )
                }
                _state.update { it.copy(baseline = it.signature()) }
            }
        }
    }

    /** Hands the meal being edited to the next new meal ("log again"); photos are not copied. */
    fun stageDuplicate(date: LocalDate, time: LocalTime) {
        val s = _state.value
        val drafts = s.items.mapNotNull { it.toDraft() }
        if (drafts.isNotEmpty()) container.duplicateDraft = de.mox.foodlog.data.repo.DuplicateDraft(s.title, drafts, date, time)
    }

    fun setMeal(meal: Meal) = _state.update {
        val adjustTime = !it.timeEdited && it.editingId == 0L && it.date != LocalDate.now()
        it.copy(meal = meal, mealAuto = false, time = if (adjustTime) MealClassifier.typicalTime(meal) else it.time)
    }

    fun setMealAuto() = _state.update { it.copy(mealAuto = true) }

    fun setTime(time: LocalTime) = _state.update { it.copy(time = time, timeEdited = true) }

    private fun timestampOf(state: AddUiState): Long =
        if (state.editingId != 0L && !state.timeEdited && state.timestamp != null) state.timestamp
        else state.date.atTime(state.time).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private suspend fun classify(state: AddUiState): Meal {
        val logged = container.foods.observeDay(state.date).first()
            .filter { it.entry.id != state.editingId }
            .map { LoggedMeal(it.entry.timestamp, it.entry.meal) }
        return MealClassifier.classify(timestampOf(state), state.totalKcal, state.time, logged)
    }

    private suspend fun refreshAutoMeal() {
        val current = _state.value
        if (!current.mealAuto) return
        val meal = classify(current)
        _state.update { if (it.mealAuto) it.copy(autoMeal = meal) else it }
    }
    fun setText(text: String) = _state.update { it.copy(text = text) }
    fun setRefine(text: String) = _state.update { it.copy(refine = text) }
    fun setTitle(text: String) = _state.update { it.copy(title = text) }
    fun dismissError() = _state.update { it.copy(error = null, invalid = false) }

    fun removePhoto(path: String) = _state.update { it.copy(photos = it.photos - path) }

    /** Called with a camera capture file or a gallery uri; the image is downscaled before use. */
    fun importPhoto(file: File? = null, uri: Uri? = null) = importSources(listOfNotNull(file?.let { PhotoSource.Capture(it) }, uri?.let { PhotoSource.Picked(it) }))

    /** Several images at once (gallery multi-select); anything beyond [MAX_PHOTOS] is ignored. */
    fun importPhotos(uris: List<Uri>) = importSources(uris.map { PhotoSource.Picked(it) })

    private sealed interface PhotoSource {
        class Capture(val file: File) : PhotoSource
        class Picked(val uri: Uri) : PhotoSource
    }

    private fun importSources(sources: List<PhotoSource>) {
        // Photos added while a meal is already being edited are analysed on their own and their items appended.
        val appendMode = _state.value.phase == Phase.REVIEW && _state.value.items.isNotEmpty()
        viewModelScope.launch {
            val added = mutableListOf<String>()
            for (source in sources) {
                if (!_state.value.canAddPhoto) {
                    (source as? PhotoSource.Capture)?.file?.delete()
                    continue
                }
                val stored = withContext(Dispatchers.IO) {
                    runCatching {
                        when (source) {
                            is PhotoSource.Capture -> PhotoStore.rescaleFile(container.app, source.file).also { source.file.delete() }
                            is PhotoSource.Picked -> PhotoStore.importScaled(container.app, source.uri)
                        }
                    }.getOrNull()
                }
                if (stored != null) {
                    added += stored.absolutePath
                    _state.update { it.copy(photos = (it.photos + stored.absolutePath).take(MAX_PHOTOS)) }
                }
            }
            if (appendMode && added.isNotEmpty()) analyzeAdditional(added)
        }
    }

    private fun DraftItem.toForm(factor: Double = 1.0) = ItemForm(
        key = nextKey++, name = name,
        grams = grams?.let { fmt(it * factor) }.orEmpty(),
        kcal = fmt(kcal * factor), carbs = fmt(carbs * factor), protein = fmt(protein * factor),
        fat = fmt(fat * factor), fiber = fmt(fiber * factor),
    )

    /** The meal on screen as text to copy (see [MealJson]); null while it has no valid ingredient. */
    fun mealJson(): String? {
        val s = _state.value
        val drafts = s.items.mapNotNull { it.toDraft() }
        return if (drafts.isEmpty()) null else MealJson.encode(s.title, s.effectiveMeal, drafts)
    }

    /** Fills the page with an imported meal and opens it for review; nothing is saved until the user saves. */
    fun importMeal(m: MealJson.Imported) {
        val forms = m.items.map { it.toForm() }
        _state.update { it.copy(items = forms, title = m.title, phase = Phase.REVIEW, error = null, dishSaved = false) }
        m.meal?.let(::setMeal)
    }

    /** Adds a frequent food (or all items of a dish) to the meal being built, with the weights [drafts] chosen on the portion page. */
    fun addFrequent(food: FrequentFood, drafts: List<DraftItem>) {
        val forms = drafts.map { it.toForm() }
        _state.update {
            it.copy(
                items = it.items + forms, phase = Phase.REVIEW, error = null,
                title = if ((food is FrequentFood.Dish || (food is FrequentFood.Favorite && food.items.size > 1)) && it.title.isBlank()) food.name else it.title,
            )
        }
    }

    /**
     * Logs a frequent food or dish right away with the meal slot and time chosen on this screen. When the meal on screen already has
     * items, the food is added to them (nothing is removed) and the whole meal is saved.
     */
    fun quickSave(food: FrequentFood, drafts: List<DraftItem>, onDone: () -> Unit) {
        val forms = drafts.map { it.toForm() }
        val minute = _state.value.time.let { it.hour * 60 + it.minute }
        val named = food is FrequentFood.Dish || (food is FrequentFood.Favorite && food.items.size > 1)
        _state.update {
            if (it.items.isNotEmpty()) it.copy(items = it.items + forms)
            else it.copy(items = forms, title = if (named) food.name else "")
        }
        save {
            if (food is FrequentFood.Dish) viewModelScope.launch { container.foods.useDish(food.dish.id, minute) }
            onDone()
        }
    }

    fun removeFrequent(food: FrequentFood) {
        viewModelScope.launch {
            when (food) {
                is FrequentFood.Single -> container.foods.removeTemplate(food.template.id)
                is FrequentFood.Dish -> container.foods.removeDish(food.dish.id)
                is FrequentFood.Favorite -> container.foods.removeFavorite(food.favorite.nameKey)
            }
        }
    }

    /** Stars a food with the (edited) standard portion; [oldKey] is its previous key when renamed. */
    fun saveFavorite(name: String, items: List<DraftItem>, oldKey: String?) {
        viewModelScope.launch { container.foods.saveFavorite(name, items, oldKey) }
    }

    fun removeFavorite(key: String) {
        viewModelScope.launch { container.foods.removeFavorite(key) }
    }

    /** Remembers the items of the current meal as one dish that can be logged with one tap later. */
    fun saveDish(name: String) {
        val drafts = _state.value.items.mapNotNull { it.toDraft() }
        if (drafts.isEmpty() || name.isBlank()) return
        val minute = _state.value.time.let { it.hour * 60 + it.minute }
        viewModelScope.launch {
            // Several components become a dish; a single food is only remembered as a named favorite.
            if (drafts.size >= 2) container.foods.saveDish(name, drafts, minute)
            // Also starred, so it is not dropped by the clean-up of rarely used frequent foods.
            container.foods.saveFavorite(name, drafts)
            _state.update { it.copy(dishSaved = true) }
        }
    }

    /** BLS and the Swiss database (offline, instant) and Open Food Facts, sorted together by how well the name matches. */
    suspend fun searchProducts(query: String): List<FoodProduct> {
        val local = container.localFoods.flatMap { it.search(query) }
        val words = de.mox.foodlog.data.food.Relevance.words(query)
        val online = try {
            container.openFoodFacts.search(query).map { p ->
                val tokens = de.mox.foodlog.data.food.Relevance.tokens(listOfNotNull(p.name, p.brand).joinToString(" "))
                de.mox.foodlog.data.food.Scored(p, de.mox.foodlog.data.food.Relevance.score(words, tokens, p.name.length, needAll = false), 2)
            }
        } catch (e: LlmException) {
            if (local.isEmpty()) throw e else emptyList()
        }
        return de.mox.foodlog.data.food.Relevance.merge(local + online).map { it.product }
    }

    suspend fun productByBarcode(code: String): FoodProduct? = container.openFoodFacts.byBarcode(code)

    /** Adds a food-database product for [grams]; its values are per 100 g. */
    fun addProduct(product: FoodProduct, grams: Double) {
        val k = grams / 100.0
        val label = listOfNotNull(product.name, product.brand?.takeIf { !product.name.contains(it, ignoreCase = true) }).joinToString(" · ")
        val form = ItemForm(
            key = nextKey++, name = label, grams = fmt(grams), kcal = fmt(product.kcal * k),
            carbs = fmt(product.carbs * k), protein = fmt(product.protein * k),
            fat = fmt(product.fat * k), fiber = fmt(product.fiber * k),
        )
        _state.update { it.copy(items = it.items + form, phase = Phase.REVIEW, error = null) }
    }

    fun addEmptyItem() = _state.update {
        it.copy(items = it.items + ItemForm(key = nextKey++), phase = Phase.REVIEW, error = null)
    }

    fun updateItem(key: Long, transform: (ItemForm) -> ItemForm) = _state.update { s ->
        s.copy(items = s.items.map { if (it.key == key) transform(it) else it }, invalid = false)
    }

    /** Replaces weight and nutrition of the items with the given keys, e.g. after the amounts were adjusted for the whole meal. */
    fun applyDrafts(updates: Map<Long, DraftItem>) = _state.update { s ->
        s.copy(
            items = s.items.map { f ->
                val d = updates[f.key] ?: return@map f
                f.copy(
                    grams = fmtAmount(d.grams ?: 0.0), kcal = fmtAmount(d.kcal), carbs = fmtAmount(d.carbs),
                    protein = fmtAmount(d.protein), fat = fmtAmount(d.fat), fiber = fmtAmount(d.fiber), ref = null,
                )
            },
            invalid = false,
        )
    }

    fun removeItem(key: Long) = _state.update { s ->
        val remaining = s.items.filterNot { it.key == key }
        s.copy(items = remaining, phase = if (remaining.isEmpty() && s.editingId == 0L) Phase.INPUT else s.phase)
    }

    fun startOver() = _state.update { it.copy(phase = Phase.INPUT, items = emptyList(), notes = null, error = null) }

    fun analyze() = runAnalysis(correction = null)

    /** Items to keep when the running analysis adds to the meal instead of replacing it. */
    private var appendBase: AddUiState? = null

    /** Analyses only [photos] and adds the recognised items to the meal being edited. */
    private fun analyzeAdditional(photos: List<String>) {
        val current = _state.value
        if (current.phase == Phase.ANALYZING || container.analysis.isRunning) return
        appendBase = current
        runAnalysis(correction = null, onlyPhotos = photos)
    }

    fun refine() {
        val correction = _state.value.refine.trim()
        if (correction.isNotEmpty()) runAnalysis(correction)
    }

    private fun runAnalysis(correction: String?, onlyPhotos: List<String>? = null) {
        val current = _state.value
        if (current.phase == Phase.ANALYZING || container.analysis.isRunning) return
        _state.update { it.copy(phase = Phase.ANALYZING, error = null, running = null) }
        if (correction == null && onlyPhotos == null) rememberPending(current)
        val previous = if (correction != null) current.toAnalysis() else null
        // A correction is plain text work on the previous answer: the text model is asked and the photo is not sent again.
        val isCorrection = correction != null
        val photosToSend = onlyPhotos ?: current.photos
        val sendPhotos = !isCorrection && photosToSend.isNotEmpty()
        container.analysis.start(entryId, isCorrection || onlyPhotos != null, sendPhotos) { hooks ->
            val settings = container.settings.current()
            val apiKey = container.settings.apiKey()
            if (apiKey.isBlank()) throw LlmException.MissingKey()
            val modelId = if (sendPhotos) settings.effectivePhotoModel else settings.effectiveModel
            val model = container.models.find(modelId)
            if (sendPhotos && model != null && !model.supportsImages) throw LlmException.NoVision()
            val images = if (!sendPhotos) emptyList() else withContext(Dispatchers.IO) {
                photosToSend.mapNotNull { path -> runCatching { File(path).readBytes() }.getOrNull() }
            }
            container.llm.analyze(
                baseUrl = settings.effectiveBaseUrl,
                apiKey = apiKey,
                modelId = modelId,
                structuredOutput = model?.supportsStructuredOutput == true,
                captureUsage = settings.showTokenUsage,
                analysis = AnalysisRequest(
                    text = if (onlyPhotos != null) "" else current.text,
                    images = images,
                    language = Locale.getDefault().getDisplayLanguage(Locale.ENGLISH),
                    mealLabel = current.effectiveMeal.name.lowercase(),
                    previous = previous,
                    correction = correction,
                    photoOmitted = isCorrection && current.photos.isNotEmpty() && current.text.isBlank(),
                ),
                onAttempt = hooks.onAttempt,
                onProgress = hooks.onProgress,
                beforeRetry = hooks.beforeRetry,
            )
        }
    }

    fun cancelAnalysis() {
        appendBase = null
        container.analysis.cancel()
        _state.update { it.copy(phase = if (it.items.isEmpty()) Phase.INPUT else Phase.REVIEW, running = null) }
    }

    /** Mirrors the background runner into this screen's state; also picks up a result that arrived while the screen was gone. */
    private fun handleRunner(s: RunnerState) {
        when (s) {
            RunnerState.Idle -> Unit
            is RunnerState.Running -> {
                if (s.owner != entryId) return
                _state.update { it.copy(phase = Phase.ANALYZING, running = s, error = null) }
            }
            is RunnerState.Done -> {
                if (s.owner != entryId) return
                restoreInputIfEmpty()
                if (!s.correction) container.pending.clear()
                val result = s.result
                val settings = container.settings
                val base = appendBase
                appendBase = null
                _state.update {
                    if (base != null) it.copy(
                        running = null,
                        phase = Phase.REVIEW,
                        title = it.title.ifBlank { result.title },
                        items = base.items + result.items.map { item -> item.toForm() },
                        error = null,
                        usage = if (result.usage == null) it.usage else it.usage.plusUsage(result.usage),
                    ) else it.copy(
                        running = null,
                        phase = Phase.REVIEW,
                        title = result.title,
                        items = result.items.map { item -> item.toForm() },
                        notes = result.notes,
                        refine = "",
                        error = null,
                        usage = when {
                            result.usage == null -> if (s.correction) it.usage else emptyList()
                            s.correction -> it.usage.plusUsage(result.usage)
                            else -> listOf(result.usage)
                        },
                    )
                }
                container.analysis.consume()
                viewModelScope.launch {
                    if (!settings.current().reviewBeforeSave && !s.correction) save { _state.update { it.copy(finished = true) } }
                }
            }
            is RunnerState.Failed -> {
                if (s.owner != entryId) return
                restoreInputIfEmpty()
                val e = s.error
                appendBase = null
                // A connection problem keeps the request so it can be sent again later; other errors need a change from the user.
                if (!(e.isTransient() && e !is LlmException.BadResponse) || e is LlmException.MissingKey) container.pending.clear()
                _state.update { it.copy(running = null, phase = if (it.items.isEmpty()) Phase.INPUT else Phase.REVIEW, error = e) }
                container.analysis.consume()
            }
        }
    }

    /** A fresh screen (the old one was closed during the analysis) gets its input back from the saved request. */
    private fun restoreInputIfEmpty() {
        val p = container.pending.pending.value ?: return
        if (_state.value.text.isNotBlank() || _state.value.photos.isNotEmpty()) return
        _state.update {
            it.copy(
                text = p.text, photos = p.photos, date = LocalDate.ofEpochDay(p.epochDay),
                time = LocalTime.of(p.minuteOfDay / 60, p.minuteOfDay % 60), timeEdited = true,
                mealAuto = p.mealAuto, meal = runCatching { Meal.valueOf(p.meal) }.getOrDefault(it.meal),
            )
        }
    }

    private fun rememberPending(s: AddUiState) {
        container.pending.put(
            PendingAnalysis(
                text = s.text, photos = s.photos, epochDay = s.date.toEpochDay(),
                minuteOfDay = s.time.hour * 60 + s.time.minute, mealAuto = s.mealAuto, meal = s.meal.name,
                createdAt = System.currentTimeMillis(),
            ),
        )
    }

    private fun resume(p: PendingAnalysis) {
        _state.update {
            it.copy(
                text = p.text, photos = p.photos, date = LocalDate.ofEpochDay(p.epochDay),
                time = LocalTime.of(p.minuteOfDay / 60, p.minuteOfDay % 60), timeEdited = true,
                mealAuto = p.mealAuto, meal = runCatching { Meal.valueOf(p.meal) }.getOrDefault(it.meal),
            )
        }
        analyze()
    }

    /** Persists the meal; [onDone] runs once the database write finished. */
    fun save(onDone: () -> Unit) {
        val current = _state.value
        val drafts = current.items.map { it.toDraft() }
        if (drafts.isEmpty() || drafts.any { it == null }) {
            _state.update { it.copy(invalid = true) }
            return
        }
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            val timestamp = timestampOf(current)
            val meal = if (current.mealAuto) classify(current) else current.meal
            val before = if (current.editingId != 0L) container.foods.get(current.editingId) else null
            val id = container.foods.save(
                EntryDraft(
                    id = current.editingId,
                    timestamp = timestamp,
                    meal = meal,
                    title = current.title,
                    photoPath = current.photos.firstOrNull(),
                    items = drafts.filterNotNull(),
                ),
            )
            if (container.settings.current().showTokenUsage && current.usage.isNotEmpty()) {
                container.foods.get(id)?.entry?.uuid?.let { container.usage.put(it, current.usage) }
            }
            // Only the first photo is kept as the meal's picture; the others were just analysis input.
            withContext(Dispatchers.IO) { current.photos.drop(1).forEach { runCatching { File(it).delete() } } }
            container.actions.recordSave(before, container.foods.get(id))
            container.appScope.launch { container.healthSync.push(id) }
            onDone()
        }
    }

    fun delete(onDone: () -> Unit) {
        val id = _state.value.editingId
        if (id == 0L) return
        viewModelScope.launch {
            val before = container.foods.get(id)
            before?.entry?.uuid?.let { container.usage.remove(it) }
            container.foods.delete(id)
            container.actions.recordDelete(before)
            container.appScope.launch { container.healthSync.remove(id) }
            onDone()
        }
    }

    private fun AddUiState.toAnalysis() = MealAnalysis(
        title = title,
        items = items.mapNotNull { form ->
            form.toDraft()?.let {
                AnalyzedItem(it.name, it.grams, it.kcal, it.carbs, it.protein, it.fat, it.fiber)
            }
        },
        notes = notes,
    )

    private fun AnalyzedItem.toForm() = ItemForm(
        key = nextKey++, name = name, grams = grams?.let(::fmt).orEmpty(),
        kcal = fmt(kcal), carbs = fmt(carbs), protein = fmt(protein), fat = fmt(fat), fiber = fmt(fiber),
    )

    companion object {
        const val MAX_PHOTOS = 5

        private fun fmt(value: Double): String = fmtAmount(value)

        /** Default meal by time of day. */
        fun mealForNow(now: LocalTime = LocalTime.now()): Meal = when (now.hour) {
            in 4..10 -> Meal.BREAKFAST
            in 11..14 -> Meal.LUNCH
            in 15..16 -> Meal.SNACK
            in 17..21 -> Meal.DINNER
            else -> Meal.SNACK
        }

        /** Today: the current time; other days: a typical time for the meal. */
        fun timestampFor(date: LocalDate, meal: Meal, now: java.time.LocalDateTime = java.time.LocalDateTime.now()): Long {
            val zone = ZoneId.systemDefault()
            val dateTime = if (date == now.toLocalDate()) now else date.atTime(
                when (meal) {
                    Meal.BREAKFAST -> LocalTime.of(8, 0)
                    Meal.LUNCH -> LocalTime.of(12, 30)
                    Meal.DINNER -> LocalTime.of(19, 0)
                    Meal.SNACK -> LocalTime.of(15, 30)
                },
            )
            return dateTime.atZone(zone).toInstant().toEpochMilli()
        }

        fun factory(entryId: Long) = viewModelFactory {
            initializer { AddViewModel(container(), entryId) }
        }
    }
}
