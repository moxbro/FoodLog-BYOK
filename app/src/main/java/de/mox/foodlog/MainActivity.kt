package de.mox.foodlog

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.mox.foodlog.data.settings.ThemeMode
import de.mox.foodlog.ui.FoodLogRoot
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import de.mox.foodlog.ui.theme.FoodLogTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    /** Counts "open the Add screen" requests coming from the result notification. */
    private val openAdd = androidx.compose.runtime.mutableIntStateOf(0)

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(AnalysisNotifications.EXTRA_OPEN_ADD, false)) openAdd.intValue++
    }

    override fun onStart() {
        super.onStart()
        val container = (application as FoodLogApp).container
        container.appVisible = true
        container.rollDayIfNeeded()
        // Screen on, clock or date changes: look at the calendar again (a timer alone does not tick while the phone sleeps).
        registerReceiver(clockReceiver, android.content.IntentFilter().apply {
            addAction(android.content.Intent.ACTION_SCREEN_ON)
            addAction(android.content.Intent.ACTION_DATE_CHANGED)
            addAction(android.content.Intent.ACTION_TIME_CHANGED)
            addAction(android.content.Intent.ACTION_TIMEZONE_CHANGED)
        })
        AnalysisNotifications.clearResult(applicationContext)
        container.promptPending.value = container.pending.pending.value != null
        lifecycleScope.launch {
            runCatching { container.foods.cleanUpFrequent() }
            runCatching {
                de.mox.foodlog.util.PhotoStore.deleteOlderThan(
                    applicationContext, days = 7,
                    keep = container.pending.pending.value?.photos.orEmpty().toSet(),
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        container().rollDayIfNeeded()
    }

    override fun onStop() {
        container().appVisible = false
        runCatching { unregisterReceiver(clockReceiver) }
        super.onStop()
    }

    private val clockReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context?, intent: android.content.Intent?) {
            container().rollDayIfNeeded()
        }
    }

    private fun container() = (application as FoodLogApp).container

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = (application as FoodLogApp).container
        // Health Connect opens the app to show why it needs access: land on the privacy page.
        val startRoute = when (intent?.action) {
            "androidx.health.ACTION_SHOW_PERMISSIONS_RATIONALE",
            "android.intent.action.VIEW_PERMISSION_USAGE",
            -> "privacy"
            else -> "today"
        }
        // After midnight the app jumps to the new day without being reopened.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    container.rollDayIfNeeded()
                    kotlinx.coroutines.delay(15_000)
                }
            }
        }
        if (intent?.getBooleanExtra(AnalysisNotifications.EXTRA_OPEN_ADD, false) == true) openAdd.intValue = 1
        setContent {
            val settings by container.settings.settings.collectAsStateWithLifecycle(initialValue = null)
            val systemDark = isSystemInDarkTheme()
            val dark = when (settings?.theme) {
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
                else -> systemDark
            }
            DisposableEffect(dark) {
                val style = if (dark) {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose { }
            }
            FoodLogTheme(darkTheme = dark, dynamicColor = settings?.dynamicColor ?: true, accentColor = settings?.accentColor) {
                androidx.compose.runtime.CompositionLocalProvider(
                    de.mox.foodlog.ui.LocalTrackedNutrients provides
                        de.mox.foodlog.data.settings.Nutrient.entries.toSet() - settings?.hiddenNutrients.orEmpty(),
                    de.mox.foodlog.ui.LocalAiEnabled provides (settings?.aiEnabled ?: true),
                ) {
                    FoodLogRoot(startRoute = startRoute, openAddSignal = openAdd.intValue)
                }
            }
        }
    }
}
