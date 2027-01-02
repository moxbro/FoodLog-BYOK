package de.mox.foodlog.ui.components

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.mox.foodlog.FoodLogApp
import de.mox.foodlog.R
import de.mox.foodlog.ui.LocalAiEnabled

/** Shown once, on the first start without a key: the AI features need a sign-in (or a key) first. */
@Composable
fun AiSetupDialog(onEnterKey: () -> Unit): Boolean {
    val context = LocalContext.current
    val container = remember { (context.applicationContext as FoodLogApp).container }
    val prefs = remember { context.getSharedPreferences("ui", Context.MODE_PRIVATE) }
    var seen by remember { mutableStateOf(prefs.getBoolean(SEEN, false)) }
    val hasKey by container.settings.hasApiKey.collectAsStateWithLifecycle()
    if (seen || hasKey || !LocalAiEnabled.current) return false
    fun done() {
        prefs.edit().putBoolean(SEEN, true).apply()
        seen = true
    }
    AlertDialog(
        onDismissRequest = ::done,
        title = { Text(stringResource(R.string.setup_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.setup_text))
                Button(onClick = { done(); container.connect.start(context) }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.connect_button))
                }
                OutlinedButton(onClick = { done(); onEnterKey() }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.setup_key))
                }
            }
        },
        confirmButton = { TextButton(onClick = ::done) { Text(stringResource(R.string.setup_later)) } },
    )
    return true
}

private const val SEEN = "ai_setup_seen"
