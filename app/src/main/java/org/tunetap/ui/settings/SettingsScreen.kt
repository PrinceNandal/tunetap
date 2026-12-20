package org.tunetap.ui.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.tunetap.integrations.linkedapps.OpenTarget
import org.tunetap.integrations.linkedapps.available
import org.tunetap.recognition.Provider
import org.tunetap.ui.result.AppIcon
import org.tunetap.ui.result.OpenViewModel
import org.tunetap.ui.result.howItOpens
import org.tunetap.ui.theme.TuneTap

@Composable
fun SettingsRoute(
    onBack: () -> Unit,
    open: OpenViewModel = hiltViewModel(),
    rec: RecognitionSettingsViewModel = hiltViewModel(),
) {
    val targets by open.targets.collectAsStateWithLifecycle()
    val default by open.defaultTarget.collectAsStateWithLifecycle()
    val autoOpen by open.autoOpen.collectAsStateWithLifecycle()
    val provider by rec.provider.collectAsStateWithLifecycle()
    val humEnabled by rec.humEnabled.collectAsStateWithLifecycle()
    // Pick up an app installed while we were away (e.g. BitChord from GitHub).
    LifecycleResumeEffect(Unit) {
        open.refresh()
        onPauseOrDispose { }
    }
    SettingsScreen(
        targets, default, autoOpen, onBack, open::setDefault, open::setAutoOpen,
        recognition = RecognitionSection(rec.options, provider, rec.canHum, humEnabled, rec::setProvider, rec::setHumEnabled),
    )
}

@Composable
fun SettingsScreen(
    targets: List<OpenTarget>,
    default: OpenTarget,
    autoOpen: Boolean,
    onBack: () -> Unit,
    onDefault: (OpenTarget) -> Unit,
    onAutoOpen: (Boolean) -> Unit,
    recognition: RecognitionSection,
) {
    val c = TuneTap.colors
    val t = TuneTap.type
    Column(
        Modifier
            .fillMaxSize()
            .background(c.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp),
    ) {
        Row(Modifier.height(56.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.padding(start = 0.dp)) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = c.text)
            }
        }
        Spacer(Modifier.height(24.dp))
        Text("Settings", style = t.headline, color = c.text)
        Spacer(Modifier.height(36.dp))

        Text("IDENTIFY WITH", style = t.eyebrow, color = c.textMuted)
        Spacer(Modifier.height(6.dp))
        Text(
            "Who matches the clip. If it's down or out of lookups, TuneTap tries the next one.",
            style = t.body, color = c.textMuted,
        )
        Spacer(Modifier.height(16.dp))
        Card(Modifier.selectableGroup()) {
            recognition.options.forEachIndexed { i, o ->
                if (i > 0) Divider(start = 18.dp)
                ChoiceRow(
                    title = o.provider.label,
                    note = o.note,
                    selected = o.provider == recognition.selected,
                    enabled = o.available,
                    onSelect = { recognition.onSelect(o.provider) },
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        ToggleRow(
            title = "Hum mode",
            note = if (recognition.canHum) "Shows the Hum tab. Humming always goes to ACRCloud, whichever provider is picked above."
            else "Needs ACRCloud keys: Shazam and AudD can't match humming.",
            checked = recognition.canHum && recognition.humEnabled,
            enabled = recognition.canHum,
            onChange = recognition.onHumEnabled,
        )

        Spacer(Modifier.height(40.dp))

        Text("OPEN RESULTS IN", style = t.eyebrow, color = c.textMuted)
        Spacer(Modifier.height(6.dp))
        Text(
            "Where a song goes when you tap Open, or the result notification.",
            style = t.body, color = c.textMuted,
        )
        Spacer(Modifier.height(16.dp))
        Column(
            Modifier
                .clip(RoundedCornerShape(22.dp))
                .background(c.surface)
                .selectableGroup(),
        ) {
            targets.forEachIndexed { i, target ->
                if (i > 0) Divider(start = 70.dp)
                TargetRow(target, selected = target.id == default.id, onSelect = { onDefault(target) })
            }
        }

        Spacer(Modifier.height(12.dp))
        ToggleRow(
            title = "Open automatically",
            note = "Opens ${default.label} the moment a song is found. From the tile, Android needs one tap: " +
                "the result notification then opens it directly.",
            checked = autoOpen,
            onChange = onAutoOpen,
        )
        Spacer(Modifier.height(32.dp))
    }
}

/** The provider part of Settings, bundled so the screen stays previewable. */
class RecognitionSection(
    val options: List<ProviderOption>,
    val selected: Provider,
    val canHum: Boolean,
    val humEnabled: Boolean,
    val onSelect: (Provider) -> Unit,
    val onHumEnabled: (Boolean) -> Unit,
)

@Composable
private fun Card(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(
        modifier
            .clip(RoundedCornerShape(22.dp))
            .background(TuneTap.colors.surface),
    ) { content() }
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
private fun ToggleRow(title: String, note: String, checked: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true) {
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

@Composable
private fun TargetRow(target: OpenTarget, selected: Boolean, onSelect: () -> Unit) {
    val c = TuneTap.colors
    val enabled = target.available
    Row(
        Modifier
            .fillMaxWidth()
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onSelect)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(36.dp)) { AppIcon(target, 36.dp) }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(target.label, style = TuneTap.type.bodyStrong, color = if (enabled) c.text else c.textMuted)
            Text(target.howItOpens(), style = TuneTap.type.small, color = c.textMuted)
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
