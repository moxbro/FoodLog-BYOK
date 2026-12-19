package de.mox.foodlog.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import de.mox.foodlog.R
import de.mox.foodlog.ui.theme.nutrients
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
fun FoodCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(content = content)
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        modifier = modifier.padding(horizontal = 4.dp),
    )
}

@Composable
fun NutrientDot(color: Color, size: Dp = 10.dp) {
    Box(Modifier.size(size).background(color, CircleShape))
}

/** Calorie ring: eaten vs. goal; the optional thin inner ring shows eaten vs. [innerGoal] (energy burned so far). */
@Composable
fun CalorieRing(
    eaten: Int,
    goal: Int,
    centerValue: String,
    centerLabel: String,
    modifier: Modifier = Modifier,
    ringSize: Dp = 224.dp,
    innerGoal: Int? = null,
    centerExtra: String? = null,
    centerExtraColor: Color = Color.Unspecified,
) {
    val colors = MaterialTheme.nutrients
    // Two harmonious gradients from the accent colour: a muted tone at the start that turns vivid towards the end.
    // The inner ring sits a little further round the colour wheel so both rings stay apart.
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val accent = colors.kcal
    val outerStart = tone(accent, hueShift = -10f, s = if (dark) 0.30f else 0.30f, v = if (dark) 0.60f else 0.92f)
    val outerEnd = tone(accent, hueShift = 4f, s = if (dark) 0.62f else 0.80f, v = if (dark) 1.00f else 0.62f)
    val innerStart = tone(accent, hueShift = 10f, s = if (dark) 0.24f else 0.25f, v = if (dark) 0.50f else 0.92f)
    val innerEnd = tone(accent, hueShift = 16f, s = if (dark) 0.48f else 0.58f, v = if (dark) 0.86f else 0.74f)
    val innerProgress by animateFloatAsState(
        targetValue = if (innerGoal != null && innerGoal > 0) min(eaten / innerGoal.toFloat(), 1f) else 0f,
        animationSpec = tween(900),
        label = "innerRing",
    )
    val progress by animateFloatAsState(
        targetValue = if (goal > 0) min(eaten / goal.toFloat(), 1f) else 0f,
        animationSpec = tween(900),
        label = "ring",
    )

    Box(modifier.size(ringSize), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(ringSize)) {
            val stroke = 24.dp.toPx()
            val arc = Size(size.width - stroke, size.height - stroke)
            val topLeft = Offset(stroke / 2, stroke / 2)
            drawArc(colors.track, 0f, 360f, false, topLeft, arc, style = Stroke(stroke))
            if (progress > 0f) drawGradientArc(topLeft, arc, stroke, progress, outerStart, outerEnd)
            if (innerGoal != null && innerGoal > 0) {
                val thin = 12.dp.toPx()
                val gap = stroke / 2 + 10.dp.toPx() + thin / 2
                val innerArc = Size(size.width - 2 * gap, size.height - 2 * gap)
                val innerTopLeft = Offset(gap, gap)
                drawArc(colors.track, 0f, 360f, false, innerTopLeft, innerArc, style = Stroke(thin))
                if (innerProgress > 0f) drawGradientArc(innerTopLeft, innerArc, thin, innerProgress, innerStart, innerEnd)
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                centerValue,
                fontSize = 46.sp,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                centerLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (centerExtra != null) {
                Text(
                    centerExtra,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (centerExtraColor == Color.Unspecified) colors.kcal else centerExtraColor,
                )
            }
        }
    }
}

data class NutrientLine(
    val label: String,
    val value: Int,
    val goal: Int,
    val color: Color,
    /** Overrides the card-wide unit for this line (e.g. kcal for burned energy). */
    val unit: String? = null,
    /** Adds the percentage of the goal behind the value. */
    val showPercent: Boolean = false,
    val onClick: (() -> Unit)? = null,
)

@Composable
fun NutrientsCard(
    lines: List<NutrientLine>,
    unit: String,
    modifier: Modifier = Modifier,
    footer: (@Composable () -> Unit)? = null,
) {
    FoodCard(modifier) {
        Column(
            Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            lines.forEach { line ->
                val percent = if (line.goal > 0) (line.value * 100f / line.goal).roundToInt() else 0
                val progress = if (line.goal > 0) min(line.value / line.goal.toFloat(), 1f) else 0f
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = if (line.onClick != null) Modifier.clickable(onClick = line.onClick) else Modifier,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        NutrientDot(line.color, 8.dp)
                        Text(
                            line.label,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f).padding(start = 8.dp),
                        )
                        Text(
                            "${line.value}",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            " / ${line.goal} ${line.unit ?: unit}" + if (line.showPercent) " · " else "",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (line.showPercent) {
                            Text(
                                "$percent %",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth().height(6.dp),
                        color = line.color,
                        trackColor = MaterialTheme.nutrients.track,
                        strokeCap = StrokeCap.Round,
                        gapSize = 0.dp,
                        drawStopIndicator = {},
                    )
                }
            }
            footer?.invoke()
        }
    }
}

/** The thin burn bar: filled with what was eaten, the white mark is what has been burned. Scale is the forecast, else the day total. */
@Composable
fun BurnTrack(eaten: Int, burned: Int, forecast: Int?, modifier: Modifier = Modifier, target: Int? = null) {
    val scale = maxOf(forecast ?: burned, target ?: 0, 1)
    // Fixed green: the nutrient colours follow the accent, and the target has to stand apart from the burned mark.
    val targetMark = Color(0xFF34C77B)
    val fill = MaterialTheme.nutrients.burn
    val track = MaterialTheme.nutrients.track
    val mark = MaterialTheme.colorScheme.onSurface
    Canvas(modifier.fillMaxWidth().height(10.dp)) {
        val bar = 6.dp.toPx()
        val top = (size.height - bar) / 2
        val round = androidx.compose.ui.geometry.CornerRadius(bar / 2)
        drawRoundRect(track, Offset(0f, top), Size(size.width, bar), round)
        val width = size.width * (eaten / scale.toFloat()).coerceAtMost(1f)
        if (width > 0f) drawRoundRect(fill, Offset(0f, top), Size(width.coerceAtLeast(bar), bar), round)
        if (target != null) {
            val w = 3.dp.toPx()
            val x = (size.width * (target / scale.toFloat()) - w / 2).coerceIn(0f, size.width - w)
            drawRoundRect(targetMark, Offset(x, 0f), Size(w, size.height), androidx.compose.ui.geometry.CornerRadius(w / 2))
        }
        if (forecast != null || target != null) {
            val w = 2.dp.toPx()
            val x = (size.width * (burned / scale.toFloat()) - w / 2).coerceIn(0f, size.width - w)
            drawRoundRect(mark, Offset(x, 0f), Size(w, size.height), androidx.compose.ui.geometry.CornerRadius(w / 2))
        }
    }
}

/**
 * The burn line in the nutrient card: looks like the other lines. How much of the burned energy was eaten and the day's
 * forecast (the day total for past days) stand above the mark, without running into the label or off the card.
 */
@Composable
fun BurnLine(eaten: Int, burned: Int, forecast: Int?, onClick: (() -> Unit)? = null, target: Int? = null) {
    val total = (forecast ?: burned).coerceAtLeast(1)
    val scale = maxOf(total, target ?: 0)
    val mark = if (forecast != null || target != null) (burned / scale.toFloat()).coerceAtMost(1f) else 1f
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier,
    ) {
        androidx.compose.ui.layout.Layout(
            modifier = Modifier.fillMaxWidth(),
            content = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    NutrientDot(MaterialTheme.nutrients.burn, 8.dp)
                    Text(stringResource(R.string.stat_burned), style = MaterialTheme.typography.labelLarge, color = muted, modifier = Modifier.padding(start = 8.dp))
                }
                Row {
                    Text(
                        "${(eaten * 100f / burned.coerceAtLeast(1)).roundToInt()} %", style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Bold, modifier = Modifier.alignByBaseline(),
                    )
                    Text(" \u00b7 $total", style = MaterialTheme.typography.labelMedium, color = muted, modifier = Modifier.alignByBaseline())
                }
            },
        ) { measurables, constraints ->
            val loose = constraints.copy(minWidth = 0, minHeight = 0)
            val name = measurables[0].measure(loose)
            val value = measurables[1].measure(loose)
            val height = maxOf(name.height, value.height)
            val min = name.width + 8.dp.roundToPx()
            val max = (constraints.maxWidth - value.width).coerceAtLeast(min)
            val x = (constraints.maxWidth * mark - value.width / 2f).roundToInt().coerceIn(min, max)
            layout(constraints.maxWidth, height) {
                name.placeRelative(0, (height - name.height) / 2)
                value.placeRelative(x, (height - value.height) / 2)
            }
        }
        BurnTrack(eaten, burned, forecast, target = target)
    }
}

/** The accent's hue (shifted by [hueShift] degrees) with a fixed saturation and brightness, so every accent gets a well-balanced tone. */
private fun tone(accent: Color, hueShift: Float, s: Float, v: Float): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(accent.toArgb(), hsv)
    // Near-grey accents keep their low saturation instead of being forced to colour.
    val sat = if (hsv[1] < 0.08f) hsv[1] else s
    return Color(android.graphics.Color.HSVToColor(floatArrayOf((hsv[0] + hueShift + 360f) % 360f, sat, v)))
}

/**
 * Draws a progress arc from 12 o'clock whose colour runs from [neutral] (muted) at its start to [strong] (vivid) at its end.
 * The gradient starts a little before the arc so the rounded start cap keeps the neutral colour.
 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawGradientArc(
    topLeft: Offset,
    arc: Size,
    strokeWidth: Float,
    progress: Float,
    neutral: Color,
    strong: Color,
) {
    if (progress >= 0.995f) {
        // A closed ring would show a seam where the end meets the start, so it is drawn in the end colour.
        drawArc(strong, 0f, 360f, false, topLeft, arc, style = Stroke(strokeWidth))
        return
    }
    val radius = arc.width / 2f
    val capFrac = (strokeWidth / 2f / radius) / (2f * Math.PI.toFloat())
    val capDeg = capFrac * 360f
    val end = (capFrac + progress).coerceIn(capFrac + 0.01f, 0.999f)
    rotate(-90f - capDeg) {
        drawArc(
            brush = Brush.sweepGradient(colorStops = arrayOf(0f to neutral, capFrac to neutral, end to strong, 1f to strong)),
            startAngle = capDeg,
            sweepAngle = 360f * progress,
            useCenter = false,
            topLeft = topLeft,
            size = arc,
            style = Stroke(strokeWidth, cap = StrokeCap.Round),
        )
    }
}
