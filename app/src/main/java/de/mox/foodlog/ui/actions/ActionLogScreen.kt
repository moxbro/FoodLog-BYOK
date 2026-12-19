package de.mox.foodlog.ui.actions

import android.text.format.DateUtils
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import de.mox.foodlog.R
import de.mox.foodlog.data.repo.ActionType
import de.mox.foodlog.ui.components.FoodCard
import kotlin.math.roundToInt

/** The last five actions on meals with a button to undo each. Reached by a long press on the date on the Today page. */
@Composable
fun ActionLogScreen(onBack: () -> Unit, viewModel: ActionLogViewModel = viewModel(factory = ActionLogViewModel.Factory)) {
    val actions by viewModel.actions.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val failed = stringResource(R.string.action_undo_failed)
    Column(
        Modifier.fillMaxSize().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.add_back))
            }
            Text(stringResource(R.string.action_log_title), fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
        }
        Text(stringResource(R.string.action_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp))
        if (actions.isEmpty()) {
            Text(stringResource(R.string.action_empty), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp))
        }
        actions.forEach { a ->
            FoodCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(start = 20.dp, end = 8.dp, top = 14.dp, bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        stringResource(
                            when (a.type) {
                                ActionType.CREATED -> R.string.action_created
                                ActionType.UPDATED -> R.string.action_updated
                                ActionType.DELETED -> R.string.action_deleted
                            },
                        ),
                        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
                    )
                    Text(a.description, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${a.kcal.roundToInt()} ${stringResource(R.string.unit_kcal)} · " +
                            DateUtils.getRelativeTimeSpanString(a.at, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(onClick = { viewModel.undo(a) { ok -> if (!ok) Toast.makeText(context, failed, Toast.LENGTH_SHORT).show() } }) {
                        Text(stringResource(R.string.action_undo))
                    }
                }
            }
        }
    }
}
