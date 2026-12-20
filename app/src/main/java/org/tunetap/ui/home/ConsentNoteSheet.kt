package org.tunetap.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import org.tunetap.ui.theme.TuneTap

/**
 * Shown once, before Android's own prompt first appears, so "share your
 * screen" doesn't come as a surprise. Offers the one-time way to skip it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConsentNoteSheet(onContinue: () -> Unit, onSkipForGood: () -> Unit, onDismiss: () -> Unit) {
    val c = TuneTap.colors
    val t = TuneTap.type
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.surface,
        contentColor = c.text,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = {
            Box(Modifier.padding(top = 12.dp, bottom = 8.dp).size(36.dp, 4.dp).clip(RoundedCornerShape(2.dp)).background(c.line))
        },
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 20.dp).navigationBarsPadding()) {
            Text("BEFORE YOU LISTEN", style = t.eyebrow, color = c.signalInk)
            Spacer(Modifier.height(14.dp))
            Text("Android will say\n“share your screen”.", style = t.title, color = c.text)
            Spacer(Modifier.height(14.dp))
            Text(
                "It's the only way Android lets an app hear other apps, and its permission covers screen and sound " +
                    "together. TuneTap takes only the sound, for a few seconds, and keeps none of it.",
                style = t.body, color = c.textMuted,
            )
            Spacer(Modifier.height(10.dp))
            Text("If it asks what to share, pick the entire screen, then tap Start.", style = t.bodyStrong, color = c.text)
            Spacer(Modifier.height(28.dp))
            Box(
                Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(50)).background(c.signal).clickable(onClick = onContinue),
                contentAlignment = Alignment.Center,
            ) { Text("Continue", style = t.button, color = c.onSignal) }
            Spacer(Modifier.height(10.dp))
            Box(
                Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(50))
                    .border(1.5.dp, c.line, RoundedCornerShape(50)).clickable(onClick = onSkipForGood),
                contentAlignment = Alignment.Center,
            ) { Text("Skip this prompt for good", style = t.button, color = c.text) }
        }
    }
}
