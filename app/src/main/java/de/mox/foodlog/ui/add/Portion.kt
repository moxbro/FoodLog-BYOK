package de.mox.foodlog.ui.add

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.mox.foodlog.R
import de.mox.foodlog.data.repo.DraftItem
import de.mox.foodlog.data.repo.FrequentFood
import de.mox.foodlog.data.repo.toDrafts
import de.mox.foodlog.ui.components.CompactGramField
import de.mox.foodlog.ui.components.FoodCard
import de.mox.foodlog.ui.components.FoodTextField
import de.mox.foodlog.ui.components.decimalInput
import kotlin.math.roundToInt

/**
 * How many extra grams each item gets when [extra] grams are added to a meal (negative: taken away): split in proportion to
 * the weights of the ticked items. Items without a weight, and items that are not ticked, are left alone. Taking away more
 * than the ticked items weigh together empties them but never goes below zero.
 */
fun distributeExtra(grams: List<Double?>, ticked: Set<Int>, extra: Double): List<Double> {
    val eligible = grams.indices.filter { it in ticked && (grams[it] ?: 0.0) > 0.0 }
    val total = eligible.sumOf { grams[it] ?: 0.0 }
    val applied = if (extra < 0.0) maxOf(extra, -total) else extra
    return grams.indices.map { i ->
        if (applied != 0.0 && total > 0.0 && i in eligible) applied * (grams[i] ?: 0.0) / total else 0.0
    }
}

/** Total weight of the ticked items (those with a weight) once [extra] grams are added or, negative, taken away. */
fun totalWithExtra(grams: List<Double?>, ticked: Set<Int>, extra: Double): Double {
    val own = grams.indices.filter { it in ticked && (grams[it] ?: 0.0) > 0.0 }.sumOf { grams[it] ?: 0.0 }
    return own + distributeExtra(grams, ticked, extra).sum()
}

/** The extra grams (negative: taken away) that bring the ticked items to a total weight of [target]. */
fun extraForTotal(grams: List<Double?>, ticked: Set<Int>, target: Double): Double {
    val own = grams.indices.filter { it in ticked && (grams[it] ?: 0.0) > 0.0 }.sumOf { grams[it] ?: 0.0 }
    return Math.round((target - own) * 10) / 10.0
}

/** The item with [addGrams] more (or, negative, less) of it; all nutrition values change in the same proportion. */
fun DraftItem.plusGrams(addGrams: Double): DraftItem {
    val g = grams ?: return this
    if (addGrams == 0.0 || g <= 0.0) return this
    val k = ((g + addGrams) / g).coerceAtLeast(0.0)
    return copy(grams = g * k, kcal = kcal * k, carbs = carbs * k, protein = protein * k, fat = fat * k, fiber = fiber * k)
}

/** The item at exactly [newGrams] (all nutrition in proportion); unchanged without a weight or for a weight that is not positive. */
fun DraftItem.atGrams(newGrams: Double?): DraftItem {
    val g = grams ?: return this
    if (newGrams == null || newGrams <= 0.0 || g <= 0.0) return this
    return plusGrams(newGrams - g)
}

private fun fmtG(v: Double): String {
    val r = Math.round(v * 10) / 10.0
    return if (r == r.toLong().toDouble()) r.toLong().toString() else r.toString()
}

/**
 * Bottom sheet that lays itself over the page and can be dragged larger. Every ingredient has its own weight field; one
 * "± x g" extra amount is split in proportion over the ticked ingredients on top of that. [onPrimary] and [onSecondary]
 * get the resulting items. With [dropUnticked] an unticked ingredient is left out of them (a food picked from the lists);
 * otherwise it is only kept without extra (adjusting a meal that is already being edited).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PortionSheet(
    title: String,
    drafts: List<DraftItem>,
    onDismiss: () -> Unit,
    primaryLabel: String,
    onPrimary: (List<DraftItem>) -> Unit,
    secondaryLabel: String? = null,
    onSecondary: ((List<DraftItem>) -> Unit)? = null,
    onRemove: (() -> Unit)? = null,
    removeLabel: Int = R.string.quick_remove,
    dropUnticked: Boolean = false,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
    // Many ingredients do not fit into the first, lower position: open it large right away.
    LaunchedEffect(drafts.size) { if (drafts.size > 3) sheetState.expand() }
    val weighable = drafts.indices.filter { (drafts[it].grams ?: 0.0) > 0.0 }
    var extraText by remember(drafts) { mutableStateOf("") }
    var minus by remember(drafts) { mutableStateOf(false) }
    val ticked = remember(drafts) { drafts.indices.toList().toMutableStateList() }
    val baseTexts = remember(drafts) { drafts.map { it.grams?.let(::fmtG).orEmpty() }.toMutableStateList() }
    val extra = (extraText.toDoubleOrNull() ?: 0.0) * if (minus) -1 else 1
    val tickedSet = ticked.toSet()
    // The weight typed per ingredient; an empty or zero field falls back to the saved weight.
    val bases = drafts.mapIndexed { i, d -> baseTexts[i].toDoubleOrNull()?.takeIf { it > 0.0 } ?: d.grams }
    val atBase = drafts.mapIndexed { i, d -> d.atGrams(bases[i]) }
    val adds = distributeExtra(bases, tickedSet, extra)
    val after = atBase.mapIndexed { i, d -> d.plusGrams(adds[i]) }
    // Ingredients without a weight cannot be unticked and always stay.
    val keptIdx = drafts.indices.filter { !dropUnticked || it !in weighable || it in tickedSet }
    val result = keptIdx.map { after[it] }
    val kcalAfter = result.sumOf { it.kcal }
    val delta = (kcalAfter - drafts.sumOf { it.kcal }).roundToInt()
    val nothingTicked = extra != 0.0 && weighable.none { it in tickedSet }
    val totalTicked = weighable.filter { it in tickedSet }.sumOf { bases[it] ?: 0.0 }
    // The total weight field shows the weight after the extra; while it is being typed into, the typed text stays as it is.
    var totalText by remember(drafts) { mutableStateOf<String?>(null) }
    val totalShown = totalText ?: fmtG(totalWithExtra(bases, tickedSet, extra))

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Column(horizontalAlignment = Alignment.End) {
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("${kcalAfter.roundToInt()}", fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary)
                        Text(stringResource(R.string.unit_kcal), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(bottom = 5.dp))
                    }
                    if (delta != 0) {
                        Text(
                            "${if (delta > 0) "+" else "−"}${kotlin.math.abs(delta)} ${stringResource(R.string.unit_kcal)}",
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (weighable.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CompactGramField(
                        value = totalShown,
                        onValueChange = { v ->
                            val typed = v.decimalInput()
                            totalText = typed
                            typed.toDoubleOrNull()?.takeIf { it > 0.0 }?.let { target ->
                                val diff = extraForTotal(bases, tickedSet, target)
                                minus = diff < 0.0
                                extraText = if (diff == 0.0) "" else fmtG(kotlin.math.abs(diff))
                            }
                        },
                        description = stringResource(R.string.portion_total),
                        modifier = Modifier.width(120.dp).onFocusChanged { if (!it.isFocused) totalText = null },
                    )
                    Text(stringResource(R.string.portion_total), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SignedGramsField(
                    text = extraText, onText = { extraText = it; totalText = null }, minus = minus, onMinus = { minus = !minus; totalText = null },
                    label = stringResource(R.string.portion_extra), modifier = Modifier.width(120.dp),
                )
                Text(stringResource(R.string.portion_extra_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            }
            if (nothingTicked) {
                Text(stringResource(R.string.portion_none_selected), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }

            Column {
                drafts.forEachIndexed { i, d ->
                    val on = i in tickedSet
                    val hasWeight = (d.grams ?: 0.0) > 0.0
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = on && hasWeight, onCheckedChange = { if (it) ticked.add(i) else ticked.remove(i); totalText = null }, enabled = hasWeight)
                        Column(Modifier.weight(1f)) {
                            Text(
                                d.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                color = if (on && hasWeight) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            val line = when {
                                !hasWeight -> stringResource(R.string.portion_no_grams)
                                !on -> stringResource(if (dropUnticked) R.string.portion_excluded else R.string.portion_no_extra)
                                adds[i] != 0.0 -> "→ ${fmtG(after[i].grams ?: 0.0)} ${stringResource(R.string.unit_g)} · ${if (adds[i] > 0) "+" else "−"}${fmtG(kotlin.math.abs(adds[i]))}" +
                                    if (totalTicked > 0) " · ${((bases[i] ?: 0.0) / totalTicked * 100).roundToInt()} %" else ""
                                else -> if (totalTicked > 0) "${((bases[i] ?: 0.0) / totalTicked * 100).roundToInt()} %" else ""
                            }
                            if (line.isNotEmpty()) Text(line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (hasWeight) {
                            CompactGramField(
                                value = baseTexts[i], onValueChange = { baseTexts[i] = it.decimalInput(); totalText = null },
                                description = "${d.name} ${stringResource(R.string.add_item_grams)}",
                                modifier = Modifier.width(96.dp).padding(start = 8.dp),
                            )
                        }
                    }
                }
            }

            val ok = !nothingTicked && result.isNotEmpty()
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (secondaryLabel != null && onSecondary != null) {
                    FilledTonalButton(
                        enabled = ok, onClick = { onSecondary(result) },
                        modifier = Modifier.weight(1f).height(48.dp), shape = RoundedCornerShape(24.dp),
                    ) { Text(secondaryLabel, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
                Button(
                    enabled = ok, onClick = { onPrimary(result) },
                    modifier = Modifier.weight(1f).height(48.dp), shape = RoundedCornerShape(24.dp),
                ) { Text(primaryLabel, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
            if (onRemove != null) {
                TextButton(onClick = onRemove, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(removeLabel), color = MaterialTheme.colorScheme.error)
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

/** A slim gram field whose "+" can be tapped to become "−": the amount then is taken away instead of added. */
@Composable
fun SignedGramsField(
    text: String, onText: (String) -> Unit, minus: Boolean, onMinus: () -> Unit, modifier: Modifier = Modifier,
    label: String = stringResource(R.string.add_item_grams),
) {
    CompactGramField(
        value = text, onValueChange = { onText(it.decimalInput()) }, description = label, modifier = modifier,
        leading = {
            Text(
                if (minus) "−" else "+", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clickable(onClickLabel = stringResource(R.string.portion_sign_toggle), onClick = onMinus).padding(horizontal = 12.dp, vertical = 6.dp),
            )
        },
    )
}
