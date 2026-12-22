package org.tunetap.ui.settings

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.remember
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.tunetap.BuildConfig
import org.tunetap.integrations.linkedapps.OpenTarget
import org.tunetap.integrations.linkedapps.available
import org.tunetap.recognition.ListenMode
import org.tunetap.ui.home.label
import org.tunetap.ui.result.AppIcon
import org.tunetap.ui.result.OpenViewModel
import org.tunetap.ui.result.howItOpens
import org.tunetap.ui.theme.TuneTap
import org.tunetap.widget.TuneTapWidgetReceiver

private const val SOURCE_URL = "https://github.com/PrinceNandal/tunetap"

private fun canPinWidget(context: Context): Boolean =
    context.getSystemService(AppWidgetManager::class.java)?.isRequestPinAppWidgetSupported == true

private fun pinWidget(context: Context) {
    context.getSystemService(AppWidgetManager::class.java)
        ?.requestPinAppWidget(ComponentName(context, TuneTapWidgetReceiver::class.java), null, null)
}

@Composable
fun SettingsRoute(
    onBack: () -> Unit,
    onPhoneAudio: () -> Unit,
    open: OpenViewModel = hiltViewModel(),
    vm: SettingsViewModel = hiltViewModel(),
) {
    val targets by open.targets.collectAsStateWithLifecycle()
    val default by open.defaultTarget.collectAsStateWithLifecycle()
    val autoOpen by open.autoOpen.collectAsStateWithLifecycle()
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    val provider by vm.provider.collectAsStateWithLifecycle()
    val tileModes by vm.tileModes.collectAsStateWithLifecycle()
    val historyCount by vm.historyCount.collectAsStateWithLifecycle()
    val promptSkipped by vm.promptSkipped.collectAsStateWithLifecycle()
    var picking by rememberSaveable { mutableStateOf(false) }
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current

    // Pick up apps installed, and the prompt set up, while we were away.
    LifecycleResumeEffect(Unit) {
        open.refresh()
        vm.refresh()
        onPauseOrDispose { }
    }

    val summary = listOfNotNull(
        provider?.label,
        when {
            promptSkipped -> "No prompt"
            prefs.outputMix -> "No screen sharing"
            else -> null
        },
        "Opens in ${default.label}",
    ).joinToString("  ·  ")
    SettingsPage(onBack, subtitle = summary) {
        Section("IDENTIFY WITH", "If one is down or out of lookups, TuneTap tries the next.") {
            Card(Modifier.selectableGroup()) {
                vm.options.forEachIndexed { i, o ->
                    if (i > 0) Divider(start = 18.dp)
                    ChoiceRow(o.provider.label, o.note, selected = o.provider == provider, enabled = o.available) {
                        vm.setProvider(o.provider)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            ToggleRow(
                title = "Hum mode",
                note = if (vm.canHum) "Shows the Hum tab. Humming always goes to ACRCloud, whichever provider is picked above."
                else "Needs ACRCloud keys: Shazam and AudD can't match humming.",
                checked = vm.canHum && prefs.humEnabled,
                enabled = vm.canHum,
                onChange = vm::setHumEnabled,
            )
        }

        Section("PHONE AUDIO", "How TuneTap hears Reels, YouTube and anything else playing on this phone.") {
            LinkRow(
                title = when {
                    promptSkipped -> "Full quality, no prompt"
                    prefs.outputMix -> "No screen sharing"
                    else -> "Screen-share prompt each time"
                },
                note = when {
                    promptSkipped -> "Set up once, so Android doesn't ask. The sharing chip still shows while it listens."
                    prefs.outputMix -> "Hears the phone's sound directly. Nothing to allow, matches take a few seconds longer."
                    else -> "Android asks before every phone-audio listen. Tap to turn on listening without screen sharing."
                },
                accent = promptSkipped || prefs.outputMix,
                onClick = onPhoneAudio,
            )
        }

        Section("OPENING TUNETAP", null) {
            ToggleRow(
                title = "Listen when TuneTap opens",
                note = "Opening TuneTap from its icon starts listening straight away, so the song isn't over while you find the button.",
                checked = prefs.listenOnOpen,
                onChange = vm::setListenOnOpen,
            )
        }

        Section("QUICK SETTINGS TILE", "What one tap on the tile listens to.") {
            Pills(
                options = listOf<ListenMode?>(null) + tileModes,
                selected = prefs.tileMode?.takeIf { it in tileModes },
                label = { it?.label() ?: "Same as the app" },
                onSelect = vm::setTileMode,
            )
        }

        Section("OPEN RESULTS IN", "Where a song goes when you tap Open or the notification.") {
            Card(Modifier.selectableGroup()) {
                targets.forEachIndexed { i, target ->
                    if (i > 0) Divider(start = 70.dp)
                    TargetRow(
                        target,
                        selected = target.id == default.id,
                        onSelect = { open.setDefault(target) },
                        onRemove = (target as? OpenTarget.CustomApp)?.let { { open.unlink(it) } },
                    )
                }
                Divider(start = 70.dp)
                Row(
                    Modifier.fillMaxWidth().clickable { picking = true }.padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(36.dp).clip(RoundedCornerShape(9.dp)).border(1.5.dp, TuneTap.colors.line, RoundedCornerShape(9.dp)),
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Rounded.Add, contentDescription = null, tint = TuneTap.colors.text, modifier = Modifier.size(20.dp)) }
                    Spacer(Modifier.width(16.dp))
                    Column {
                        Text("Link another app", style = TuneTap.type.bodyStrong, color = TuneTap.colors.text)
                        Text("Any music app on this phone", style = TuneTap.type.small, color = TuneTap.colors.textMuted)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            ToggleRow(
                title = "Open automatically",
                note = "Opens ${default.label} the moment a song is found. From the tile, Android needs one tap: " +
                    "the result notification then opens it directly.",
                checked = autoOpen,
                onChange = { open.setAutoOpen(it) },
            )
        }

        if (canPinWidget(context)) {
            Section("WIDGET", "Your last song and a Listen button, on the home screen.") {
                LinkRow(
                    title = "Add to home screen",
                    note = "Android asks where to put it. You can resize it later.",
                    accent = false,
                    onClick = { pinWidget(context) },
                )
            }
        }

        Section("HISTORY", "Kept on this phone only: title, artist and cover, never the audio.") {
            ToggleRow(
                title = "Save matches",
                note = when (historyCount) {
                    0 -> "Nothing saved yet."
                    1 -> "1 song saved."
                    else -> "$historyCount songs saved."
                },
                checked = prefs.keepHistory,
                onChange = vm::setKeepHistory,
            )
            if (historyCount > 0) {
                Spacer(Modifier.height(12.dp))
                Text(
                    "Clear history",
                    style = TuneTap.type.bodyStrong, color = TuneTap.colors.alert,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { confirmClear = true }.padding(vertical = 8.dp, horizontal = 4.dp),
                )
            }
        }

        Section("ABOUT", null) {
            Card {
                InfoRow("Version", BuildConfig.VERSION_NAME)
                Divider(start = 18.dp)
                InfoRow("Source code", "github.com/PrinceNandal/tunetap") {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(SOURCE_URL)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                "TuneTap is free software under the GPL-3.0. Shazam fingerprinting is ported from SongRec (GPL-3.0); " +
                    "TuneTap isn't affiliated with Shazam, Apple, AudD or ACRCloud. Type is Bricolage Grotesque (SIL OFL).",
                style = TuneTap.type.small, color = TuneTap.colors.textMuted,
            )
        }
    }

    if (picking) {
        AppPickerSheet(
            load = open::installedApps,
            exclude = targets.mapNotNull { it.packageName }.toSet(),
            onPick = { open.link(it.packageName); picking = false },
            onDismiss = { picking = false },
        )
    }
    if (confirmClear) {
        val c = TuneTap.colors
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            containerColor = c.surface, titleContentColor = c.text, textContentColor = c.textMuted,
            title = { Text("Clear history?", style = TuneTap.type.bodyStrong) },
            text = { Text("All $historyCount songs will be removed from this phone.", style = TuneTap.type.body) },
            confirmButton = {
                TextButton(onClick = { vm.clearHistory(); confirmClear = false }) {
                    Text("Clear", style = TuneTap.type.bodyStrong, color = c.alert)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text("Keep", style = TuneTap.type.bodyStrong, color = c.text) }
            },
        )
    }
}

/** The page frame shared by Settings and its sub-pages: back arrow, big title, scrolling body. */
@Composable
fun SettingsPage(
    onBack: () -> Unit,
    title: String = "Settings",
    subtitle: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = TuneTap.colors
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    val collapsed by remember { derivedStateOf { scroll.value > with(density) { 72.dp.toPx() } } }
    Column(Modifier.fillMaxSize().background(c.background).windowInsetsPadding(WindowInsets.safeDrawing)) {
        PageTopBar(title, collapsed, onBack)
        Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 24.dp)) {
            Spacer(Modifier.height(12.dp))
            Text(title, style = TuneTap.type.headline, color = c.text)
            if (subtitle != null) {
                Spacer(Modifier.height(10.dp))
                Text(subtitle, style = TuneTap.type.small, color = c.textMuted)
            }
            Spacer(Modifier.height(36.dp))
            content()
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
fun Section(eyebrow: String, intro: String?, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.padding(bottom = 40.dp)) {
        Text(eyebrow, style = TuneTap.type.eyebrow, color = TuneTap.colors.textMuted)
        if (intro != null) {
            Spacer(Modifier.height(6.dp))
            Text(intro, style = TuneTap.type.body, color = TuneTap.colors.textMuted)
        }
        Spacer(Modifier.height(16.dp))
        content()
    }
}

@Composable
fun Card(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(TuneTap.colors.surface), content = content)
}

@Composable
private fun Divider(start: Dp) {
    Box(Modifier.fillMaxWidth().padding(start = start).height(1.dp).background(TuneTap.colors.line))
}

@Composable
private fun ChoiceRow(title: String, note: String, selected: Boolean, enabled: Boolean, onSelect: () -> Unit) {
    val c = TuneTap.colors
    Row(
        Modifier
            .fillMaxWidth()
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onSelect)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = TuneTap.type.bodyStrong, color = if (enabled) c.text else c.textMuted)
            Spacer(Modifier.height(2.dp))
            Text(note, style = TuneTap.type.small, color = c.textMuted)
        }
        Spacer(Modifier.width(16.dp))
        Radio(selected, enabled)
    }
}

@Composable
fun ToggleRow(title: String, note: String, checked: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true) {
    val c = TuneTap.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(c.surface)
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .padding(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = TuneTap.type.bodyStrong, color = if (enabled) c.text else c.textMuted)
            Spacer(Modifier.height(4.dp))
            Text(note, style = TuneTap.type.small, color = c.textMuted)
        }
        Spacer(Modifier.width(16.dp))
        Switch(
            checked = checked,
            onCheckedChange = null,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = c.onSignal,
                checkedTrackColor = c.signal,
                checkedBorderColor = c.signal,
                uncheckedThumbColor = c.textMuted,
                uncheckedTrackColor = c.surfaceRaised,
                uncheckedBorderColor = c.line,
                disabledUncheckedThumbColor = c.line,
                disabledUncheckedTrackColor = c.surface,
                disabledUncheckedBorderColor = c.line,
            ),
        )
    }
}

/** A row that leads somewhere; [accent] marks it done with the signal colour. */
@Composable
private fun LinkRow(title: String, note: String, accent: Boolean, onClick: () -> Unit) {
    val c = TuneTap.colors
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(c.surface).clickable(onClick = onClick).padding(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (accent) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(c.signalInk))
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = TuneTap.type.bodyStrong, color = c.text)
            Spacer(Modifier.height(4.dp))
            Text(note, style = TuneTap.type.small, color = c.textMuted)
        }
        Spacer(Modifier.width(12.dp))
        Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, tint = c.textMuted)
    }
}

@Composable
private fun InfoRow(title: String, value: String, onClick: (() -> Unit)? = null) {
    val c = TuneTap.colors
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = TuneTap.type.bodyStrong, color = c.text, modifier = Modifier.weight(1f))
        Text(value, style = TuneTap.type.small, color = if (onClick != null) c.signalInk else c.textMuted)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Pills(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    val c = TuneTap.colors
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { o ->
            val on = o == selected
            val bg by animateColorAsState(if (on) c.signal else c.surface, label = "pill")
            Text(
                label(o),
                style = TuneTap.type.bodyStrong,
                color = if (on) c.onSignal else c.text,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(bg)
                    .selectable(selected = on, role = Role.RadioButton) { onSelect(o) }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }
    }
}

@Composable
private fun TargetRow(target: OpenTarget, selected: Boolean, onSelect: () -> Unit, onRemove: (() -> Unit)?) {
    val c = TuneTap.colors
    val enabled = target.available
    Row(
        Modifier
            .fillMaxWidth()
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onSelect)
            .padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(36.dp)) { AppIcon(target, 36.dp) }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(target.label, style = TuneTap.type.bodyStrong, color = if (enabled) c.text else c.textMuted)
            Text(target.howItOpens(), style = TuneTap.type.small, color = c.textMuted)
        }
        if (onRemove != null) {
            IconButton(onClick = onRemove, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Rounded.Close, contentDescription = "Unlink ${target.label}", tint = c.textMuted, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(6.dp))
        }
        Radio(selected, enabled)
    }
}

/** A ring that fills with the signal colour; quieter than the stock radio. */
@Composable
private fun Radio(selected: Boolean, enabled: Boolean) {
    val c = TuneTap.colors
    val ring by animateColorAsState(if (selected) c.signalInk else c.line, label = "ring")
    val dot by animateDpAsState(if (selected) 10.dp else 0.dp, label = "dot")
    Box(
        Modifier.size(22.dp).border(2.dp, if (enabled) ring else c.line.copy(alpha = 0.4f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(dot).clip(CircleShape).background(c.signalInk))
    }
}
