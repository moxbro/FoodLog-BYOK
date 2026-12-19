package de.mox.foodlog.ui.add

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import de.mox.foodlog.R
import de.mox.foodlog.data.food.FoodProduct
import de.mox.foodlog.data.llm.LlmException
import de.mox.foodlog.ui.components.FoodTextField
import de.mox.foodlog.ui.components.decimalInput
import de.mox.foodlog.ui.message
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private sealed interface SearchState {
    data object Idle : SearchState
    data object Loading : SearchState
    data class Found(val products: List<FoodProduct>) : SearchState
    data class Failed(val text: String) : SearchState
}

/** Full-screen product search (Open Food Facts) with barcode scanning; [onPick] gets the product and the amount in grams. */
@Composable
fun FoodSearchDialog(
    search: suspend (String) -> List<FoodProduct>,
    lookup: suspend (String) -> FoodProduct?,
    onPick: (FoodProduct, Double) -> Unit,
    onDismiss: () -> Unit,
    scanOnOpen: Boolean = false,
    onScanStarted: () -> Unit = {},
) {
    val context = LocalContext.current
    val startedWithScan = remember { scanOnOpen }
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    var state by remember { mutableStateOf<SearchState>(SearchState.Idle) }
    var selected by remember { mutableStateOf<FoodProduct?>(null) }
    val notFound = stringResource(R.string.db_not_found)
    val scanFailed = stringResource(R.string.db_scan_fail)
    val noNutrients = stringResource(R.string.db_no_nutrients)

    fun guarded(block: suspend () -> SearchState) {
        state = SearchState.Loading
        scope.launch {
            state = try {
                block()
            } catch (e: LlmException) {
                SearchState.Failed(e.message(context))
            }
        }
    }

    /** Search hits without nutrients (Open Food Facts) are completed by a lookup before the amount dialog opens. */
    fun open(product: FoodProduct) {
        if (product.detailed) { selected = product; return }
        state = SearchState.Loading
        scope.launch {
            try {
                val full = lookup(product.barcode)
                if (full == null) state = SearchState.Failed(noNutrients) else { selected = full; state = SearchState.Idle }
            } catch (e: LlmException) {
                state = SearchState.Failed(e.message(context))
            }
        }
    }

    /** Fills in the nutrients of the first Open Food Facts hits (the search only returns names) and drops products without any. */
    suspend fun enrich(found: SearchState.Found) {
        val pending = found.products.filter { !it.detailed }.take(6)
        if (pending.isEmpty()) return
        var products = found.products
        coroutineScope {
            pending.map { p ->
                async {
                    val full = try { lookup(p.barcode) } catch (e: LlmException) { return@async }
                    products = products.mapNotNull { if (it === p) full else it }
                    state = SearchState.Found(products)
                }
            }.awaitAll()
        }
    }

    fun runSearch() {
        if (query.isBlank()) return
        state = SearchState.Loading
        scope.launch {
            val found = try {
                SearchState.Found(search(query))
            } catch (e: LlmException) {
                state = SearchState.Failed(e.message(context)); return@launch
            }
            state = found
            enrich(found)
        }
    }

    // Live preview: search shortly after typing stops; a new keystroke cancels the pending/running search.
    LaunchedEffect(query) {
        val q = query.trim()
        if (q.length < 2) { state = SearchState.Idle; return@LaunchedEffect }
        delay(450)
        state = SearchState.Loading
        val found = try {
            SearchState.Found(search(q))
        } catch (e: LlmException) {
            state = SearchState.Failed(e.message(context)); return@LaunchedEffect
        }
        state = found
        enrich(found)
    }


    fun scan() {
        val options = GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8, Barcode.FORMAT_UPC_A, Barcode.FORMAT_UPC_E)
            .build()
        GmsBarcodeScanning.getClient(context, options).startScan()
            .addOnSuccessListener { barcode ->
                val code = barcode.rawValue
                if (code.isNullOrBlank()) return@addOnSuccessListener
                guarded {
                    val product = lookup(code)
                    if (product == null) SearchState.Failed(notFound) else { selected = product; SearchState.Idle }
                }
            }
            .addOnCanceledListener { if (startedWithScan) onDismiss() }
            .addOnFailureListener { e ->
                // Going back from the scanner is not an error; only real failures are shown.
                val cancelled = (e as? com.google.mlkit.common.MlKitException)?.errorCode == com.google.mlkit.common.MlKitException.CODE_SCANNER_CANCELLED
                if (cancelled) { if (startedWithScan) onDismiss() } else state = SearchState.Failed(scanFailed)
            }
    }

    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        if (scanOnOpen) { onScanStarted(); scan() }
        else { focus.requestFocus(); keyboard?.show() }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(
                Modifier.statusBarsPadding().navigationBarsPadding().imePadding().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.add_back))
                    }
                    Text(stringResource(R.string.db_title), fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                }
                androidx.compose.material3.TextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text(stringResource(R.string.db_search_hint)) },
                    singleLine = true,
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
                    colors = de.mox.foodlog.ui.components.fieldColors(),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { runSearch() }),
                    trailingIcon = {
                        if (query.isNotEmpty()) IconButton(onClick = { query = "" }) {
                            Icon(Icons.Default.Close, contentDescription = stringResource(R.string.add_item_remove))
                        } else Icon(Icons.Default.Search, contentDescription = null)
                    },
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
                Column(Modifier.weight(1f)) {
                    when (val s = state) {
                        SearchState.Idle -> {}
                        SearchState.Loading -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally).padding(24.dp))
                        is SearchState.Failed -> Text(s.text, color = MaterialTheme.colorScheme.error)
                        is SearchState.Found -> if (s.products.isEmpty()) {
                            Text(stringResource(R.string.db_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            items(s.products, key = { it.source + it.barcode.ifEmpty { it.name } + it.kcal }) { product ->
                                Column(
                                    Modifier.fillMaxWidth().clickable { open(product) }.padding(vertical = 10.dp, horizontal = 4.dp),
                                ) {
                                    Text(product.name, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        listOfNotNull(product.brand, if (product.detailed) stringResource(R.string.db_per100, "${product.kcal.roundToInt()}") else null, product.source.takeIf { it != "OFF" })
                                            .joinToString(" · "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
                androidx.compose.material3.FilledTonalButton(
                    onClick = ::scan,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
                ) {
                    Icon(Icons.Default.QrCodeScanner, contentDescription = null, modifier = Modifier.size(20.dp))
                    Text(stringResource(R.string.db_scan), modifier = Modifier.padding(start = 8.dp))
                }
                Text(
                    stringResource(R.string.db_source),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }
        }
    }

    selected?.let { product ->
        var grams by rememberSaveable(product.barcode, product.name) {
            mutableStateOf((product.servingGrams ?: 100.0).let { if (it == it.roundToInt().toDouble()) it.roundToInt().toString() else it.toString() })
        }
        val g = grams.toDoubleOrNull() ?: 0.0
        AlertDialog(
            onDismissRequest = { selected = null },
            title = { Text(product.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        stringResource(R.string.db_per100, "${product.kcal.roundToInt()}"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FoodTextField(
                        value = grams,
                        onValueChange = { grams = it.decimalInput() },
                        label = stringResource(R.string.add_item_grams),
                        keyboardType = KeyboardType.Decimal,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        "${(product.kcal * g / 100).roundToInt()} ${stringResource(R.string.unit_kcal)}",
                        fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary,
                    )
                }
            },
            confirmButton = {
                TextButton(enabled = g > 0, onClick = { selected = null; onPick(product, g); onDismiss() }) {
                    Text(stringResource(R.string.db_add))
                }
            },
            dismissButton = { TextButton(onClick = { selected = null }) { Text(stringResource(R.string.add_cancel)) } },
        )
    }
}
