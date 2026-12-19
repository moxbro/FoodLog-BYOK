package de.mox.foodlog.ui.models

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import de.mox.foodlog.R
import de.mox.foodlog.data.llm.CatalogState
import de.mox.foodlog.data.llm.DEFAULT_MODEL_ID
import de.mox.foodlog.data.llm.LlmModel
import de.mox.foodlog.ui.components.FoodTextField
import de.mox.foodlog.ui.message
import java.util.Locale

@Composable
fun ModelPickerScreen(
    forPhotos: Boolean,
    onBack: () -> Unit,
    viewModel: ModelPickerViewModel = viewModel(key = if (forPhotos) "photo" else "text", factory = ModelPickerViewModel.factory(forPhotos)),
) {
    val query by viewModel.query.collectAsStateWithLifecycle()
    val visionOnly by viewModel.visionOnly.collectAsStateWithLifecycle()
    val models by viewModel.models.collectAsStateWithLifecycle()
    val total by viewModel.totalModels.collectAsStateWithLifecycle()
    val selected by viewModel.selected.collectAsStateWithLifecycle()
    val catalog by viewModel.catalogState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    Column(
        Modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.add_back))
            }
            Text(
                stringResource(if (forPhotos) R.string.picker_title_photo else R.string.picker_title),
                fontSize = 26.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.weight(1f),
            )
            if (catalog is CatalogState.Loading) {
                CircularProgressIndicator(Modifier.size(24.dp).padding(end = 0.dp), strokeWidth = 3.dp)
                Box(Modifier.size(12.dp))
            } else {
                IconButton(onClick = viewModel::refresh) {
                    Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.picker_refresh))
                }
            }
        }

        FoodTextField(
            value = query,
            onValueChange = viewModel::setQuery,
            label = stringResource(R.string.picker_search),
            modifier = Modifier.fillMaxWidth(),
        )
        FilterChip(
            selected = visionOnly,
            onClick = { viewModel.setVisionOnly(!visionOnly) },
            label = { Text(stringResource(R.string.picker_vision_only)) },
            colors = FilterChipDefaults.filterChipColors(
                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
            ),
        )

        (catalog as? CatalogState.Failed)?.let {
            Text(
                it.error.message(context),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }

        val customId = query.trim()
        val showCustom = customId.contains('/') && models.none { it.id == customId }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (forPhotos) {
                item(key = "same-as-text") {
                    ModelRow(
                        title = stringResource(R.string.picker_same_as_text),
                        subtitle = null,
                        badges = emptyList(),
                        selected = selected.isBlank(),
                        onClick = { viewModel.choose("", onBack) },
                    )
                }
            }
            if (showCustom) {
                item(key = "custom") {
                    ModelRow(
                        title = customId,
                        subtitle = null,
                        badges = emptyList(),
                        selected = selected == customId,
                        onClick = { viewModel.choose(customId, onBack) },
                    )
                }
            }
            items(models, key = { it.id }) { model ->
                ModelRow(
                    title = model.name,
                    subtitle = model.id,
                    badges = buildList {
                        if (model.supportsImages) add(stringResource(R.string.picker_photo))
                        if (model.isFree) add(stringResource(R.string.picker_free))
                        if (model.id == DEFAULT_MODEL_ID) add(stringResource(R.string.picker_default))
                    },
                    price = priceLabel(model),
                    selected = model.id == selected,
                    onClick = { viewModel.choose(model.id, onBack) },
                )
            }
            if (models.isEmpty() && !showCustom && catalog !is CatalogState.Loading) {
                item {
                    Text(
                        stringResource(R.string.picker_empty),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun priceLabel(model: LlmModel): String? {
    val prompt = model.promptPerMillion ?: return null
    val completion = model.completionPerMillion ?: return null
    if (model.isFree) return null
    fun fmt(v: Double) = String.format(Locale.US, if (v < 10) "%.2f" else "%.0f", v)
    return stringResource(R.string.picker_price, fmt(prompt), fmt(completion))
}

@Composable
private fun ModelRow(
    title: String,
    subtitle: String?,
    badges: List<String>,
    selected: Boolean,
    onClick: () -> Unit,
    price: String? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceContainer,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            subtitle?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (badges.isNotEmpty() || price != null) {
                Text(
                    (badges + listOfNotNull(price)).joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        if (selected) Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
    }
}
