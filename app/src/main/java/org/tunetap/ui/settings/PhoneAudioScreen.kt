package org.tunetap.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.tunetap.access.PhoneAudioAccess
import org.tunetap.access.PhoneAudioAccess.ShizukuState
import org.tunetap.ui.theme.TuneTap

/** Explains the screen-share prompt and walks through skipping it for good. */
@Composable
fun PhoneAudioRoute(onBack: () -> Unit, vm: PhoneAudioViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val shizuku by vm.shizuku.collectAsStateWithLifecycle()
    val skipped by vm.skipped.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val note by vm.note.collectAsStateWithLifecycle()
    val outputMix by vm.outputMix.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) {
        vm.refresh()
        onPauseOrDispose { }
    }
    val c = TuneTap.colors
    val t = TuneTap.type

    SettingsPage(onBack, title = "Phone audio") {
        Status(skipped, outputMix)
        Spacer(Modifier.height(40.dp))

        Section("NO PROMPT, NO SETUP · EXPERIMENTAL", null) {
            ToggleRow(
                title = "Listen without screen casting",
                note = if (skipped) "Not needed: the prompt is already skipped, so TuneTap uses the full-quality route."
                else "Reads what the phone plays through Android's audio visualizer instead. Nothing to set up and " +
                    "no prompt, but it only catches about half the sound, so a match takes a few seconds longer. " +
                    "Auto falls back to the mic if it hears nothing.",
                checked = outputMix,
                enabled = !skipped,
                onChange = vm::setOutputMix,
            )
        }

        Section("WHY IT ASKS", null) {
            Text(
                "Android has one way for an app to hear what other apps play: screen casting. Its permission covers " +
                    "the screen and the sound together, so the prompt says \"share your screen\" even though TuneTap only " +
                    "takes the sound, for a few seconds, and keeps none of it.",
                style = t.body, color = c.textMuted,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                "You can allow it once and for all. Android then skips the prompt; the casting chip in the status bar " +
                    "still shows while TuneTap listens, so you always know.",
                style = t.body, color = c.textMuted,
            )
        }

        Section("WITH SHIZUKU · NO COMPUTER", "Shizuku is a free app that lets other apps run one system command. You can stop or remove it afterwards.") {
            Card {
                Step(1, "Install Shizuku", done = shizuku != ShizukuState.NOT_INSTALLED)
                Step(2, "Start it with Wireless debugging (its home screen shows how)", done = shizuku == ShizukuState.NEEDS_PERMISSION || shizuku == ShizukuState.READY)
                Step(3, "Allow TuneTap in Shizuku", done = shizuku == ShizukuState.READY)
                Step(4, "Skip the prompt", done = skipped)
            }
            Spacer(Modifier.height(16.dp))
            val (label, action) = when {
                skipped && shizuku == ShizukuState.READY -> "Bring the prompt back" to { vm.setSkipped(false) }
                skipped -> null to {}
                shizuku == ShizukuState.NOT_INSTALLED -> "Get Shizuku" to {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(PhoneAudioAccess.SHIZUKU_URL)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                shizuku == ShizukuState.NOT_RUNNING -> "Open Shizuku" to {
                    context.packageManager.getLaunchIntentForPackage(PhoneAudioAccess.SHIZUKU_PACKAGE)
                        ?.let { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    Unit
                }
                shizuku == ShizukuState.NEEDS_PERMISSION -> "Allow TuneTap" to { vm.allowInShizuku() }
                else -> "Skip the prompt" to { vm.setSkipped(true) }
            }
            if (label != null) {
                Button(if (busy) "Working…" else label, primary = !skipped, enabled = !busy, onClick = action)
            }
            note?.let {
                Spacer(Modifier.height(12.dp))
                Text(it, style = t.small, color = c.textMuted)
            }
        }

        Section("WITH A COMPUTER", "Turn on USB debugging in Developer options, connect the phone and run:") {
            Command(PhoneAudioAccess.adbCommand(context.packageName))
            Spacer(Modifier.height(10.dp))
            Text("To bring the prompt back: adb shell appops reset ${context.packageName}", style = t.small, color = c.textMuted)
        }

        Section("OR LEAVE IT", null) {
            Text(
                "The prompt only appears for Auto and Phone audio. Around me listens through the mic and never asks, " +
                    "but it can't hear what's playing in your earphones.",
                style = t.body, color = c.textMuted,
            )
        }
    }
}

@Composable
private fun Status(skipped: Boolean, outputMix: Boolean) {
    val c = TuneTap.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(12.dp).clip(CircleShape).background(if (skipped || outputMix) c.signalInk else c.line))
        Spacer(Modifier.width(12.dp))
        Text(
            when {
                skipped -> "No prompt. Phone audio starts straight away."
                outputMix -> "No prompt, using the experimental route."
                else -> "Asks every time you listen to phone audio."
            },
            style = TuneTap.type.bodyStrong, color = c.text,
        )
    }
}

@Composable
private fun Step(n: Int, text: String, done: Boolean) {
    val c = TuneTap.colors
    Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(28.dp).clip(CircleShape)
                .then(if (done) Modifier.background(c.signal) else Modifier.border(1.5.dp, c.line, CircleShape)),
            contentAlignment = Alignment.Center,
        ) {
            if (done) Icon(Icons.Rounded.Check, contentDescription = "Done", tint = c.onSignal, modifier = Modifier.size(16.dp))
            else Text("$n", style = TuneTap.type.small, color = c.textMuted)
        }
        Spacer(Modifier.width(14.dp))
        Text(text, style = TuneTap.type.body, color = if (done) c.textMuted else c.text)
    }
}

@Composable
private fun Button(text: String, primary: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val c = TuneTap.colors
    Box(
        Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(RoundedCornerShape(50))
            .then(if (primary) Modifier.background(c.signal) else Modifier.border(1.5.dp, c.line, RoundedCornerShape(50)))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = TuneTap.type.button, color = if (primary) c.onSignal else c.text)
    }
}

@Composable
private fun Command(command: String) {
    val c = TuneTap.colors
    val context = LocalContext.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.surface)
            .clickable {
                context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("adb", command))
                Toast.makeText(context, "Command copied", Toast.LENGTH_SHORT).show()
            }
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(command, style = TuneTap.type.small.copy(fontFamily = FontFamily.Monospace), color = c.text, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(12.dp))
        Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy command", tint = c.textMuted, modifier = Modifier.size(18.dp))
    }
}
