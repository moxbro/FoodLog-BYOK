package de.mox.foodlog.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import de.mox.foodlog.R
import de.mox.foodlog.ui.add.AddScreen
import de.mox.foodlog.ui.history.HistoryScreen
import de.mox.foodlog.ui.models.ModelPickerScreen
import de.mox.foodlog.ui.privacy.PrivacyScreen
import de.mox.foodlog.ui.settings.SettingsScreen
import de.mox.foodlog.ui.today.TodayScreen

private const val ROUTE_TODAY = "today"
private const val ROUTE_HISTORY = "history"
private const val ROUTE_SETTINGS = "settings"
private const val ROUTE_ADD = "add"
private const val ROUTE_MODELS = "models"
private const val ROUTE_MODELS_PHOTO = "models-photo"
private const val ROUTE_PRIVACY = "privacy"
private const val ROUTE_ACTIONS = "actions"
private const val ROUTE_ADD_PATTERN = "add?entryId={entryId}&photo={photo}&scan={scan}"

@Composable
fun FoodLogRoot(startRoute: String = ROUTE_TODAY, openAddSignal: Int = 0) {
    val nav = rememberNavController()
    androidx.compose.runtime.LaunchedEffect(openAddSignal) {
        if (openAddSignal > 0 && nav.currentDestination?.route?.startsWith(ROUTE_ADD) != true) nav.navigate(ROUTE_ADD)
    }
    val backStack by nav.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route
    val showBar = currentRoute == ROUTE_TODAY || currentRoute == ROUTE_HISTORY

    fun switchTab(route: String) {
        nav.navigate(route) {
            popUpTo(nav.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (showBar) {
                FoodLogBottomBar(
                    currentRoute = currentRoute,
                    onToday = { switchTab(ROUTE_TODAY) },
                    onHistory = { switchTab(ROUTE_HISTORY) },
                    onLogMeal = { nav.navigate(ROUTE_ADD) },
                    onLogPhoto = { nav.navigate("$ROUTE_ADD?photo=true") },
                    onLogBarcode = { nav.navigate("$ROUTE_ADD?scan=true") },
                )
            }
        },
    ) { padding ->
        // Predictive back as in Google's Compose example: the leaving screen shrinks to 90 % and fades out in the second half,
        // while the screen below is already fully there, so no empty background shows. Forward is a fade-through.
        val easing = androidx.compose.animation.core.CubicBezierEasing(0.1f, 0.1f, 0f, 1f)
        NavHost(
            navController = nav,
            startDestination = startRoute,
            modifier = Modifier.padding(padding),
            enterTransition = {
                androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(210, delayMillis = 90, easing = easing)) +
                    androidx.compose.animation.scaleIn(initialScale = 0.94f, animationSpec = androidx.compose.animation.core.tween(300, easing = easing))
            },
            exitTransition = { androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(90, easing = androidx.compose.animation.core.LinearEasing)) },
            popEnterTransition = { androidx.compose.animation.EnterTransition.None },
            popExitTransition = {
                androidx.compose.animation.scaleOut(targetScale = 0.9f, animationSpec = androidx.compose.animation.core.tween(300, easing = easing)) +
                    androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(150, delayMillis = 150, easing = androidx.compose.animation.core.LinearEasing))
            },
        ) {
            composable(ROUTE_TODAY) {
                TodayScreen(
                    onOpenSettings = { nav.navigate(ROUTE_SETTINGS) },
                    onEditEntry = { id -> nav.navigate("$ROUTE_ADD?entryId=$id") },
                    onResumePending = { nav.navigate(ROUTE_ADD) },
                    onOpenActions = { nav.navigate(ROUTE_ACTIONS) },
                )
            }
            composable(ROUTE_HISTORY) {
                HistoryScreen(
                    onOpenSettings = { nav.navigate(ROUTE_SETTINGS) },
                    onOpenDay = { switchTab(ROUTE_TODAY) },
                )
            }
            composable(ROUTE_SETTINGS) {
                SettingsScreen(
                    onBack = { nav.popBackStack() },
                    onOpenModels = { nav.navigate(ROUTE_MODELS) },
                    onOpenPhotoModels = { nav.navigate(ROUTE_MODELS_PHOTO) },
                    onOpenPrivacy = { nav.navigate(ROUTE_PRIVACY) },
                )
            }
            composable(ROUTE_MODELS) { ModelPickerScreen(forPhotos = false, onBack = { nav.popBackStack() }) }
            composable(ROUTE_MODELS_PHOTO) { ModelPickerScreen(forPhotos = true, onBack = { nav.popBackStack() }) }
            composable(ROUTE_ACTIONS) { de.mox.foodlog.ui.actions.ActionLogScreen(onBack = { nav.popBackStack() }) }
            composable(ROUTE_PRIVACY) {
                PrivacyScreen(
                    onBack = {
                        if (!nav.popBackStack()) switchTab(ROUTE_TODAY)
                    },
                )
            }
            composable(
                ROUTE_ADD_PATTERN,
                arguments = listOf(
                    navArgument("entryId") { type = NavType.LongType; defaultValue = 0L },
                    navArgument("photo") { type = NavType.BoolType; defaultValue = false },
                    navArgument("scan") { type = NavType.BoolType; defaultValue = false },
                ),
            ) { entry ->
                AddScreen(
                    entryId = entry.arguments?.getLong("entryId") ?: 0L,
                    autoCamera = entry.arguments?.getBoolean("photo") ?: false,
                    autoScan = entry.arguments?.getBoolean("scan") ?: false,
                    onBack = { nav.popBackStack() },
                    onOpenSettings = { nav.navigate(ROUTE_SETTINGS) },
                    onDuplicate = { nav.popBackStack(); nav.navigate(ROUTE_ADD) },
                )
            }
        }
    }
}

@Composable
private fun FoodLogBottomBar(
    currentRoute: String?,
    onToday: () -> Unit,
    onHistory: () -> Unit,
    onLogMeal: () -> Unit,
    onLogPhoto: () -> Unit,
    onLogBarcode: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .height(76.dp)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            BarTab(Icons.Default.Home, R.string.nav_today, currentRoute == ROUTE_TODAY, onToday)
            LogPill(onLogMeal, onLogPhoto, onLogBarcode)
            BarTab(Icons.Default.BarChart, R.string.nav_history, currentRoute == ROUTE_HISTORY, onHistory)
        }
    }
}

@Composable
private fun BarTab(icon: ImageVector, label: Int, selected: Boolean, onClick: () -> Unit) {
    // Contrast pairs of the colour scheme, so it stays readable with any system or custom accent colour.
    val iconTint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
    val tint = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        Modifier
            .width(76.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            Modifier
                .size(width = 56.dp, height = 30.dp)
                .background(
                    if (selected) MaterialTheme.colorScheme.primaryContainer else androidx.compose.ui.graphics.Color.Transparent,
                    RoundedCornerShape(15.dp),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(24.dp))
        }
        Text(
            stringResource(label),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = tint,
        )
    }
}

/** Centre action: "Log meal" (text input) and, as a second segment, the photo shortcut. */
@Composable
private fun LogPill(onLogMeal: () -> Unit, onLogPhoto: () -> Unit, onLogBarcode: () -> Unit) {
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.primary,
        shadowElevation = 4.dp,
    ) {
        Row(Modifier.height(54.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier
                    .fillMaxHeight()
                    .clickable(onClick = onLogMeal)
                    .padding(start = 18.dp, end = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(Icons.Default.Add, contentDescription = null, tint = onPrimary)
                Text(
                    stringResource(R.string.add_pill),
                    color = onPrimary,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleSmall,
                )
            }
            if (LocalAiEnabled.current) {
                Box(
                    Modifier
                        .width(1.dp)
                        .height(26.dp)
                        .background(onPrimary.copy(alpha = 0.35f)),
                )
                Box(
                    Modifier
                        .fillMaxHeight()
                        .clickable(onClick = onLogPhoto)
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Default.CameraAlt,
                        contentDescription = stringResource(R.string.add_camera),
                        tint = onPrimary,
                    )
                }
            }
            Box(
                Modifier
                    .width(1.dp)
                    .height(26.dp)
                    .background(onPrimary.copy(alpha = 0.35f)),
            )
            Box(
                Modifier
                    .fillMaxHeight()
                    .clickable(onClick = onLogBarcode)
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Default.QrCodeScanner,
                    contentDescription = stringResource(R.string.db_scan),
                    tint = onPrimary,
                )
            }
        }
    }
}
