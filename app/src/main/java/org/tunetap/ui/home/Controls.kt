package org.tunetap.ui.home

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.tunetap.recognition.ListenMode
import org.tunetap.session.ListenState
import org.tunetap.ui.theme.TuneTap

/**
 * The one button. It is also the progress bar: while recording, the signal
 * colour fills it from the left, and the time left sits at the right edge.
 */
@Composable
fun ListenButton(state: ListenState, onListen: () -> Unit, onStop: () -> Unit, modifier: Modifier = Modifier) {
    val c = TuneTap.colors
    val busy = state is ListenState.Listening || state is ListenState.Identifying
    val progress = when (state) {
        is ListenState.Listening -> state.elapsedMs.toFloat() / state.totalMs
        is ListenState.Identifying -> 1f
        else -> 1f
    }
    val fill by animateFloatAsState(progress, tween(if (busy) 120 else 300), label = "fill")
    val track by animateColorAsState(if (busy) c.surfaceRaised else c.signal, label = "track")
    val label = when (state) {
        is ListenState.Listening -> "Stop"
        is ListenState.Identifying -> "Matching"
        ListenState.Idle -> "Listen"
        else -> "Listen again"
    }
    val trailing = when (state) {
        is ListenState.Listening -> "${((state.totalMs - state.elapsedMs + 999) / 1000)}s"
        is ListenState.Identifying -> "Cancel"
        else -> null
    }
    val shape = RoundedCornerShape(24.dp)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed) 0.97f else 1f,
        spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "press",
    )
    Box(
        modifier
            .fillMaxWidth()
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .height(80.dp)
            .clip(shape)
            .background(track)
            .clickable(
                interactionSource = interaction,
                indication = ripple(color = c.onSignal),
                role = Role.Button,
                onClick = if (busy) onStop else onListen,
            )
            .semantics { contentDescription = if (busy) "Stop listening" else "Start listening" },
    ) {
        if (busy) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(fill).background(c.signal))
            // Two copies of the label: light over the track, dark over the fill,
            // each clipped to its side, so the text flips colour exactly at the edge.
            ButtonLabel(label, trailing, c.text, c.textMuted, Modifier.drawWithContent {
                clipRect(left = size.width * fill) { this@drawWithContent.drawContent() }
            })
            ButtonLabel(label, trailing, c.onSignal, c.onSignal, Modifier.drawWithContent {
                clipRect(right = size.width * fill) { this@drawWithContent.drawContent() }
            })
        } else {
            ButtonLabel(label, trailing, c.onSignal, c.onSignal, Modifier)
        }
    }
}

@Composable
private fun ButtonLabel(label: String, trailing: String?, ink: Color, trailingInk: Color, modifier: Modifier) {
    Row(
        modifier.fillMaxWidth().fillMaxHeight().padding(horizontal = 28.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = TuneTap.type.button, color = ink)
        Spacer(Modifier.weight(1f))
        if (trailing != null) Text(trailing, style = TuneTap.type.bodyStrong, color = trailingInk)
    }
}

/** Text tabs with a signal underline, not chips. Locked while a listen runs. */
@Composable
fun ModeSwitch(
    modes: List<ListenMode>,
    selected: ListenMode,
    enabled: Boolean,
    onSelect: (ListenMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = TuneTap.colors
    Row(
        modifier.horizontalScroll(rememberScrollState()).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        modes.forEach { mode ->
            val isSel = mode == selected
            val textColor by animateColorAsState(
                when {
                    isSel -> c.text
                    enabled -> c.textMuted
                    else -> c.textMuted.copy(alpha = 0.4f)
                },
                label = "mode",
            )
            val bar by animateFloatAsState(if (isSel) 1f else 0f, label = "bar")
            Column(
                Modifier
                    .selectable(selected = isSel, enabled = enabled, role = Role.Tab) { onSelect(mode) }
                    .padding(vertical = 10.dp),
            ) {
                Text(mode.label(), style = TuneTap.type.bodyStrong, color = textColor)
                Spacer(Modifier.height(6.dp))
                Box(
                    Modifier
                        .height(3.dp)
                        .width(28.dp * bar)
                        .clip(RoundedCornerShape(2.dp))
                        .background(c.signalInk),
                )
            }
        }
    }
}
