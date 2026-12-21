package org.tunetap.ui.home

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin

enum class MeterPhase { Idle, Live, Working }

/**
 * The mic level over the last two seconds, newest on the right, mirrored
 * around the centre line. When the clip is being matched the bars freeze and
 * a highlight runs across them: the audio that was heard is what's being sent.
 */
@Composable
fun LevelMeter(
    levels: List<Float>,
    phase: MeterPhase,
    active: Color,
    rest: Color,
    modifier: Modifier = Modifier,
) {
    val sweep by rememberInfiniteTransition(label = "sweep").animateFloat(
        initialValue = -0.2f,
        targetValue = 1.2f,
        animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart),
        label = "sweep",
    )
    // At rest the bars breathe: a slow, low wave rolling right, so the screen
    // looks ready rather than switched off.
    val breath by rememberInfiniteTransition(label = "breath").animateFloat(
        initialValue = 0f,
        targetValue = (2 * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(4200, easing = LinearEasing), RepeatMode.Restart),
        label = "breath",
    )
    Canvas(modifier) {
        val n = levels.size
        if (n == 0) return@Canvas
        val gap = 4.dp.toPx()
        val barW = (size.width - gap * (n - 1)) / n
        val minH = 3.dp.toPx()
        val mid = size.height / 2
        levels.forEachIndexed { i, raw ->
            val x = i * (barW + gap)
            val level = if (phase == MeterPhase.Idle) {
                val wave = sin(i.toFloat() / n * 2.4f * Math.PI.toFloat() - breath)
                0.05f + 0.07f * (0.5f + 0.5f * wave)
            } else raw
            val h = max(minH, level * size.height)
            val color = when (phase) {
                MeterPhase.Idle -> rest
                MeterPhase.Live -> lerp(rest, active, 0.35f + 0.65f * (i + 1f) / n)
                MeterPhase.Working -> {
                    val d = abs(i.toFloat() / n - sweep)
                    lerp(rest, active, (1f - d * 5f).coerceIn(0.15f, 1f))
                }
            }
            drawRoundRect(
                color = color,
                topLeft = Offset(x, mid - h / 2),
                size = Size(barW, h),
                cornerRadius = CornerRadius(barW / 2),
            )
        }
    }
}
