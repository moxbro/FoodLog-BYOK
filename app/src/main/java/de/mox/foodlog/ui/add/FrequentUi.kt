package de.mox.foodlog.ui.add

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.material3.Surface
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.ui.text.style.TextOverflow
import de.mox.foodlog.data.settings.Nutrient
import de.mox.foodlog.ui.labelRes
import de.mox.foodlog.ui.components.FoodCard
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.mox.foodlog.R
import de.mox.foodlog.data.repo.FrequentFood
import de.mox.foodlog.ui.components.FoodTextField
import de.mox.foodlog.ui.components.decimalInput
import kotlin.math.roundToInt

/** The key under which a food is starred; equal to its frequent-list key. */
fun favoriteKey(name: String): String = de.mox.foodlog.data.repo.FoodRepository.templateKey(name)

/**
 * Chips for frequent foods. With [onStar] each chip gets a small star next to the name:
 * filled when the food is in [favoriteKeys], and tapping it opens the favorite editor.
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun FrequentChips(
    foods: List<FrequentFood>,
    onTap: (FrequentFood) -> Unit,
    favoriteKeys: Set<String> = emptySet(),
    onStar: ((FrequentFood) -> Unit)? = null,
    onLongPress: ((FrequentFood) -> Unit)? = null,
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        foods.forEach { food ->
            val starred = food is FrequentFood.Favorite || favoriteKey(food.name) in favoriteKeys
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${if (food is FrequentFood.Dish || (food is FrequentFood.Favorite && food.items.size > 1)) "🍽 " else ""}${food.name} · ${food.kcal.roundToInt()} ${stringResource(R.string.unit_kcal)}",
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier
                            .combinedClickable(onClick = { onTap(food) }, onLongClick = onLongPress?.let { f -> { f(food) } })
                            .padding(start = 12.dp, end = if (onStar != null) 4.dp else 12.dp, top = 8.dp, bottom = 8.dp),
                    )
                    if (onStar != null) {
                        Icon(
                            if (starred) Icons.Default.Star else Icons.Default.StarBorder,
                            contentDescription = stringResource(if (starred) R.string.favorite_edit else R.string.favorite_add),
                            tint = if (starred) Color(0xFFF5B301) else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .clickable { onStar(food) }
                                .padding(start = 4.dp, end = 10.dp, top = 8.dp, bottom = 8.dp)
                                .size(20.dp),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Edits a favorite before it is saved: the name and, for every item, the standard weight and all nutrition values.
 * [oldKey] is set when an existing favorite is edited; it also enables the remove button.
 */
@Composable
fun FavoriteEditDialog(
    initialName: String,
    initialItems: List<de.mox.foodlog.data.repo.DraftItem>,
    existing: Boolean,
    onDismiss: () -> Unit,
    onSave: (name: String, items: List<de.mox.foodlog.data.repo.DraftItem>) -> Unit,
    onRemove: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(initialName) }
    val forms = remember {
        mutableStateListOf<ItemForm>().apply {
            initialItems.forEachIndexed { i, it ->
                add(
                    ItemForm(
                        key = i.toLong(), name = it.name, grams = it.grams?.let(::fmtNumber).orEmpty(),
                        kcal = fmtNumber(it.kcal), carbs = fmtNumber(it.carbs), protein = fmtNumber(it.protein),
                        fat = fmtNumber(it.fat), fiber = fmtNumber(it.fiber),
                    ),
                )
            }
        }
    }
    val drafts = forms.map { it.toDraft() }
    val valid = name.isNotBlank() && drafts.isNotEmpty() && drafts.all { it != null }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (existing) R.string.favorite_edit else R.string.favorite_add), maxLines = 1) },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FoodTextField(value = name, onValueChange = { name = it }, label = stringResource(R.string.add_item_name), modifier = Modifier.fillMaxWidth())
                forms.forEachIndexed { index, item ->
                    if (forms.size > 1) {
                        FoodTextField(
                            value = item.name, onValueChange = { v -> forms[index] = item.copy(name = v) },
                            label = stringResource(R.string.add_item_name), modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    NumberPair(
                        stringResource(R.string.add_item_grams), item.grams, { v -> forms[index] = item.withGrams(v.decimalInput()) },
                        stringResource(R.string.nutrient_kcal), item.kcal, { v -> forms[index] = item.copy(kcal = v.decimalInput(), ref = null) },
                    )
                    val tracked = de.mox.foodlog.ui.LocalTrackedNutrients.current
                    listOf(
                        Triple(Nutrient.PROTEIN, item.protein) { v: String -> forms[index] = item.copy(protein = v.decimalInput(), ref = null) },
                        Triple(Nutrient.CARBS, item.carbs) { v: String -> forms[index] = item.copy(carbs = v.decimalInput(), ref = null) },
                        Triple(Nutrient.FAT, item.fat) { v: String -> forms[index] = item.copy(fat = v.decimalInput(), ref = null) },
                        Triple(Nutrient.FIBER, item.fiber) { v: String -> forms[index] = item.copy(fiber = v.decimalInput(), ref = null) },
                    ).filter { it.first in tracked }.chunked(2).forEach { pair ->
                        val second = pair.getOrNull(1)
                        NumberPair(
                            stringResource(pair[0].first.labelRes), pair[0].second, pair[0].third,
                            second?.let { stringResource(it.first.labelRes) }, second?.second.orEmpty(), second?.third ?: {},
                        )
                    }
                }
                if (existing) {
                    TextButton(onClick = onRemove, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.favorite_remove), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = { onSave(name.trim(), drafts.filterNotNull()) }) {
                Text(stringResource(R.string.settings_save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.add_cancel)) } },
    )
}

@Composable
private fun NumberPair(labelA: String, a: String, onA: (String) -> Unit, labelB: String?, b: String, onB: (String) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FoodTextField(a, onA, labelA, Modifier.weight(1f), keyboardType = KeyboardType.Decimal)
        if (labelB == null) androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
        else FoodTextField(b, onB, labelB, Modifier.weight(1f), keyboardType = KeyboardType.Decimal)
    }
}

@Composable
fun DishNameDialog(initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dish_save)) },
        text = {
            FoodTextField(
                value = name, onValueChange = { name = it },
                label = stringResource(R.string.dish_name), modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = { onSave(name.trim()); onDismiss() }) {
                Text(stringResource(R.string.settings_save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.add_cancel)) } },
    )
}

private fun fmtNumber(v: Double): String {
    val r = Math.round(v * 10) / 10.0
    return if (r == r.toLong().toDouble()) r.toLong().toString() else r.toString()
}
