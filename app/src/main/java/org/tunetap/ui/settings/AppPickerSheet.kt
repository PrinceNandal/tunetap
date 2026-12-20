package org.tunetap.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.tunetap.integrations.linkedapps.InstalledApp
import org.tunetap.ui.result.PackageIcon
import org.tunetap.ui.theme.TuneTap

/**
 * "Link another app": every app with a launcher icon, music apps first.
 * [exclude] is what's already in the list.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppPickerSheet(
    load: suspend () -> List<InstalledApp>,
    exclude: Set<String>,
    onPick: (InstalledApp) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = TuneTap.colors
    val t = TuneTap.type
    var apps by remember { mutableStateOf<List<InstalledApp>?>(null) }
    var query by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { apps = load().filter { it.packageName !in exclude } }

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
        Column(Modifier.fillMaxHeight(0.9f).imePadding()) {
            Column(Modifier.padding(horizontal = 24.dp)) {
                Text("LINK AN APP", style = t.eyebrow, color = c.textMuted)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Songs open in it the best way it allows: playing straight away, its own search, " +
                        "or opening it with the title copied.",
                    style = t.small, color = c.textMuted,
                )
                Spacer(Modifier.height(16.dp))
                Row(
                    Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(14.dp)).background(c.background)
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Search, contentDescription = null, tint = c.textMuted, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Box(Modifier.weight(1f)) {
                        if (query.isEmpty()) Text("Find an app", style = t.body, color = c.textMuted)
                        BasicTextField(
                            value = query, onValueChange = { query = it }, singleLine = true,
                            textStyle = t.body.copy(color = c.text), cursorBrush = SolidColor(c.signalInk),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))

            val list = apps
            if (list == null) {
                Text("Looking at your apps…", style = t.body, color = c.textMuted, modifier = Modifier.padding(24.dp))
            } else {
                val shown = list.filter { query.isBlank() || it.label.contains(query.trim(), true) }
                val (music, rest) = shown.partition { it.isMusic }
                LazyColumn(contentPadding = PaddingValues(bottom = 32.dp)) {
                    if (music.isNotEmpty()) {
                        item { Header("MUSIC APPS") }
                        items(music, key = { "m-" + it.packageName }) { AppRow(it, onPick) }
                    }
                    if (rest.isNotEmpty()) {
                        item { Header("OTHER APPS") }
                        items(rest, key = { "o-" + it.packageName }) { AppRow(it, onPick) }
                    }
                    if (shown.isEmpty()) {
                        item { Text("No app called “${query.trim()}”.", style = t.body, color = c.textMuted, modifier = Modifier.padding(24.dp)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Header(text: String) {
    Text(
        text, style = TuneTap.type.eyebrow, color = TuneTap.colors.textMuted,
        modifier = Modifier.padding(start = 24.dp, top = 20.dp, bottom = 6.dp),
    )
}

@Composable
private fun AppRow(app: InstalledApp, onPick: (InstalledApp) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onPick(app) }.padding(horizontal = 24.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PackageIcon(app.packageName, app.label, 36.dp)
        Spacer(Modifier.width(16.dp))
        Text(app.label, style = TuneTap.type.bodyStrong, color = TuneTap.colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
