package de.mox.foodlog.ui.components

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.mox.foodlog.FoodLogApp
import de.mox.foodlog.R
import de.mox.foodlog.data.health.HealthStatus
import kotlinx.coroutines.launch

/** Offered once: connect Health Connect. Only when it is there, switched on in the app and not yet connected. */
@Composable
fun HealthSetupDialog() {
    val context = LocalContext.current
    val container = remember { (context.applicationContext as FoodLogApp).container }
    val prefs = remember { context.getSharedPreferences("ui", Context.MODE_PRIVATE) }
    var seen by remember { mutableStateOf(prefs.getBoolean(SEEN, false)) }
    var offer by remember { mutableStateOf(false) }
    val settings by container.settings.settings.collectAsStateWithLifecycle(initialValue = null)
    // Registered before any early return, so the answer still arrives after the dialog is gone.
    val launcher = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { granted ->
        val write = granted.containsAll(container.health.writePermissions)
        val burn = granted.containsAll(container.health.burnPermissions)
        container.appScope.launch {
            container.settings.update { it.copy(syncHealth = it.syncHealth || write, includeBurn = it.includeBurn || burn) }
            if (write) container.healthSync.pushPending()
        }
    }
    LaunchedEffect(Unit) {
        if (!seen) {
            offer = runCatching {
                container.health.status() == HealthStatus.AVAILABLE && container.health.grantedPermissions().isEmpty()
            }.getOrDefault(false)
        }
    }
    if (seen || !offer || settings?.healthEnabled != true) return
    fun done() {
        prefs.edit().putBoolean(SEEN, true).apply()
        seen = true
    }
    AlertDialog(
        onDismissRequest = ::done,
        title = { Text(stringResource(R.string.setup_health_title)) },
        text = { Text(stringResource(R.string.setup_health_text)) },
        confirmButton = {
            TextButton(onClick = { done(); launcher.launch(container.health.allPermissions) }) {
                Text(stringResource(R.string.setup_health_connect))
            }
        },
        dismissButton = { TextButton(onClick = ::done) { Text(stringResource(R.string.setup_later)) } },
    )
}

private const val SEEN = "health_setup_seen"
