package de.mox.foodlog.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val DarkColors = darkColorScheme(
    primary = Color(0xFF4ADE80),
    onPrimary = Color(0xFF04210F),
    primaryContainer = Color(0xFF13432A),
    onPrimaryContainer = Color(0xFFB8F7D0),
    secondary = Color(0xFFFFC857),
    onSecondary = Color(0xFF2B1D00),
    secondaryContainer = Color(0xFF3A2E10),
    onSecondaryContainer = Color(0xFFFFE3A3),
    tertiary = Color(0xFF6CC9FF),
    background = Color(0xFF0A110E),
    onBackground = Color(0xFFE4F0E9),
    surface = Color(0xFF0A110E),
    onSurface = Color(0xFFE4F0E9),
    surfaceVariant = Color(0xFF1B2922),
    onSurfaceVariant = Color(0xFF9CB3A6),
    surfaceContainerLowest = Color(0xFF070C0A),
    surfaceContainerLow = Color(0xFF101A15),
    surfaceContainer = Color(0xFF15211B),
    surfaceContainerHigh = Color(0xFF1C2B23),
    surfaceContainerHighest = Color(0xFF24352B),
    outline = Color(0xFF4A6155),
    outlineVariant = Color(0xFF2A3A32),
    error = Color(0xFFFF7A7A),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF15803D),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFCFF3DC),
    onPrimaryContainer = Color(0xFF062E17),
    secondary = Color(0xFFB77900),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFFEBC2),
    onSecondaryContainer = Color(0xFF3A2700),
    tertiary = Color(0xFF1E88E5),
    background = Color(0xFFF3F9F5),
    onBackground = Color(0xFF0F1A14),
    surface = Color(0xFFF3F9F5),
    onSurface = Color(0xFF0F1A14),
    surfaceVariant = Color(0xFFDDEAE2),
    onSurfaceVariant = Color(0xFF4A5E53),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFEEF6F1),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFE6F1EA),
    surfaceContainerHighest = Color(0xFFDDEAE2),
    outline = Color(0xFF7C9185),
    outlineVariant = Color(0xFFC9D8CF),
    error = Color(0xFFC62828),
)

@Immutable
data class NutrientColors(
    val kcal: Color,
    val kcalEnd: Color,
    val burn: Color,
    val carbs: Color,
    val protein: Color,
    val fat: Color,
    val fiber: Color,
    val track: Color,
)

private val DarkNutrients = NutrientColors(
    kcal = Color(0xFF4ADE80),
    kcalEnd = Color(0xFFC6F56A),
    burn = Color(0xFFFF9B6A),
    carbs = Color(0xFFFFC857),
    protein = Color(0xFFFF7A8C),
    fat = Color(0xFF6CC9FF),
    fiber = Color(0xFFB69CFF),
    track = Color(0xFF22332A),
)

private val LightNutrients = NutrientColors(
    kcal = Color(0xFF15803D),
    kcalEnd = Color(0xFF65A30D),
    burn = Color(0xFFE5732F),
    carbs = Color(0xFFD99100),
    protein = Color(0xFFE0405A),
    fat = Color(0xFF1E88E5),
    fiber = Color(0xFF7E57C2),
    track = Color(0xFFDDEAE2),
)

private val LocalNutrientColors = staticCompositionLocalOf { DarkNutrients }

val MaterialTheme.nutrients: NutrientColors
    @Composable
    @ReadOnlyComposable
    get() = LocalNutrientColors.current

/** Builds a full colour scheme around one user-picked accent colour. */
private fun seededScheme(seed: Int, dark: Boolean): ColorScheme {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(seed, hsv)
    val h = hsv[0]
    fun c(s: Float, v: Float, hue: Float = h) =
        Color(android.graphics.Color.HSVToColor(floatArrayOf((hue + 360f) % 360f, s, v)))
    return if (dark) {
        DarkColors.copy(
            primary = c(0.55f, 0.96f), onPrimary = c(0.9f, 0.16f),
            primaryContainer = c(0.7f, 0.32f), onPrimaryContainer = c(0.22f, 1f),
            tertiary = c(0.5f, 0.97f, h + 40f),
            background = c(0.45f, 0.07f), surface = c(0.45f, 0.07f),
            onBackground = c(0.06f, 0.94f), onSurface = c(0.06f, 0.94f),
            surfaceVariant = c(0.3f, 0.22f), onSurfaceVariant = c(0.14f, 0.74f),
            surfaceContainerLowest = c(0.5f, 0.05f), surfaceContainerLow = c(0.4f, 0.1f),
            surfaceContainer = c(0.38f, 0.13f), surfaceContainerHigh = c(0.35f, 0.17f),
            surfaceContainerHighest = c(0.33f, 0.21f),
            outline = c(0.2f, 0.5f), outlineVariant = c(0.3f, 0.27f),
        )
    } else {
        LightColors.copy(
            primary = c(0.9f, 0.58f), onPrimary = Color.White,
            primaryContainer = c(0.2f, 0.98f), onPrimaryContainer = c(0.9f, 0.27f),
            tertiary = c(0.8f, 0.7f, h + 40f),
            background = c(0.06f, 0.98f), surface = c(0.06f, 0.98f),
            onBackground = c(0.3f, 0.1f), onSurface = c(0.3f, 0.1f),
            surfaceVariant = c(0.12f, 0.91f), onSurfaceVariant = c(0.3f, 0.35f),
            surfaceContainerLowest = Color.White, surfaceContainerLow = c(0.05f, 0.96f),
            surfaceContainer = Color.White, surfaceContainerHigh = c(0.09f, 0.94f),
            surfaceContainerHighest = c(0.12f, 0.91f),
            outline = c(0.2f, 0.55f), outlineVariant = c(0.12f, 0.82f),
        )
    }
}

@Composable
fun FoodLogTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    accentColor: Int? = null,
    content: @Composable () -> Unit,
) {
    val useDynamic = dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val context = LocalContext.current
    val scheme = when {
        useDynamic && darkTheme -> dynamicDarkColorScheme(context)
        useDynamic -> dynamicLightColorScheme(context)
        accentColor != null -> seededScheme(accentColor, darkTheme)
        darkTheme -> DarkColors
        else -> LightColors
    }
    val nutrients = (if (darkTheme) DarkNutrients else LightNutrients).let {
        // The calorie ring follows the accent (system or custom); macro colours stay fixed so they remain distinguishable.
        if (useDynamic || accentColor != null) it.copy(kcal = scheme.primary, kcalEnd = scheme.tertiary, track = scheme.surfaceContainerHighest) else it
    }
    CompositionLocalProvider(LocalNutrientColors provides nutrients) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
