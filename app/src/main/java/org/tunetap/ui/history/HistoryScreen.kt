package org.tunetap.ui.history

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.tunetap.data.history.HistoryEntry
import org.tunetap.ui.home.label
import org.tunetap.ui.result.Artwork
import org.tunetap.ui.result.ResultSheet
import org.tunetap.ui.theme.TuneTap

@Composable
fun HistoryRoute(onBack: () -> Unit, vm: HistoryViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val removed by vm.removed.collectAsStateWithLifecycle()
    val keep by vm.keepHistory.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf<HistoryEntry?>(null) }
    var confirmClear by rememberSaveable { mutableStateOf(false) }

    HistoryScreen(
        ui = ui,
        keepHistory = keep,
        removed = removed,
        onBack = onBack,
        onQuery = vm::setQuery,
        onOpen = { open = it },
        onDelete = vm::delete,
        onUndo = vm::undo,
        onClear = { confirmClear = true },
        onTurnOn = vm::turnOn,
    )

    open?.let { e ->
        ResultSheet(e.toSong(), e.heardMode, fellBack = false, heardAt = e.matchedAt, onDismiss = { open = null })
    }
    if (confirmClear) {
        val c = TuneTap.colors
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            containerColor = c.surface,
            titleContentColor = c.text,
            textContentColor = c.textMuted,
            title = { Text("Clear history?", style = TuneTap.type.bodyStrong) },
            text = { Text("All ${ui.total} songs will be removed from this phone.", style = TuneTap.type.body) },
            confirmButton = {
                TextButton(onClick = { vm.clear(); confirmClear = false }) {
                    Text("Clear", style = TuneTap.type.bodyStrong, color = c.alert)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) {
                    Text("Keep", style = TuneTap.type.bodyStrong, color = c.text)
                }
            },
        )
    }
}

@Composable
fun HistoryScreen(
    ui: HistoryUi,
    keepHistory: Boolean,
    removed: HistoryEntry?,
    onBack: () -> Unit,
    onQuery: (String) -> Unit,
    onOpen: (HistoryEntry) -> Unit,
    onDelete: (HistoryEntry) -> Unit,
    onUndo: () -> Unit,
    onClear: () -> Unit,
    onTurnOn: () -> Unit,
) {
    val c = TuneTap.colors
    val t = TuneTap.type
    Box(Modifier.fillMaxSize().background(c.background).windowInsetsPadding(WindowInsets.safeDrawing)) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = c.text)
                }
                Spacer(Modifier.weight(1f))
                if (ui.total > 0) {
                    TextButton(onClick = onClear) { Text("Clear all", style = t.small, color = c.textMuted) }
                }
            }
            Column(Modifier.padding(horizontal = 24.dp)) {
                Spacer(Modifier.height(16.dp))
                Text(
                    when (ui.total) { 0 -> "NOTHING SAVED"; 1 -> "1 SONG"; else -> "${ui.total} SONGS" },
                    style = t.eyebrow, color = c.textMuted,
                )
                Spacer(Modifier.height(4.dp))
                Text("History", style = t.headline, color = c.text)
                if (!keepHistory) {
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Saving is off. ", style = t.small, color = c.textMuted)
                        Text(
                            "Turn on",
                            style = t.small, color = c.signalInk,
                            modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable(onClick = onTurnOn).padding(4.dp),
                        )
                    }
                }
                if (ui.total > 0) {
                    Spacer(Modifier.height(24.dp))
                    SearchField(ui.query, onQuery)
                }
            }
            Spacer(Modifier.height(8.dp))

            when {
                !ui.loaded -> Unit
                ui.total == 0 -> Empty(
                    "Songs you find\nshow up here.",
                    "They're kept on this phone only: title, artist and cover, never the audio.",
                )
                ui.entries.isEmpty() -> Empty("No match for\n“${ui.query.trim()}”.", "Search looks at titles, artists and albums.")
                else -> EntryList(ui.entries, onOpen, onDelete)
            }
        }

        AnimatedVisibility(
            visible = removed != null,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp),
        ) {
            UndoBar(removed?.title.orEmpty(), onUndo)
        }
    }
}

@Composable
private fun SearchField(query: String, onQuery: (String) -> Unit) {
    val c = TuneTap.colors
    Row(
        Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(16.dp)).background(c.surface).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Search, contentDescription = null, tint = c.textMuted, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) Text("Song, artist or album", style = TuneTap.type.body, color = c.textMuted)
            BasicTextField(
                value = query,
                onValueChange = onQuery,
                singleLine = true,
                textStyle = TuneTap.type.body.copy(color = c.text),
                cursorBrush = SolidColor(c.signalInk),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (query.isNotEmpty()) {
            IconButton(onClick = { onQuery("") }, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Rounded.Close, contentDescription = "Clear search", tint = c.textMuted, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun EntryList(entries: List<HistoryEntry>, onOpen: (HistoryEntry) -> Unit, onDelete: (HistoryEntry) -> Unit) {
    val now = remember { System.currentTimeMillis() }
    val groups = remember(entries) { entries.groupBy { dayLabel(it.matchedAt, now) } }
    LazyColumn(
        Modifier.fillMaxSize().imePadding(),
        contentPadding = PaddingValues(bottom = 96.dp),
    ) {
        groups.forEach { (day, list) ->
            item(key = "day-$day") {
                Text(
                    day, style = TuneTap.type.eyebrow, color = TuneTap.colors.textMuted,
                    modifier = Modifier.padding(start = 24.dp, top = 24.dp, bottom = 8.dp),
                )
            }
            items(list, key = { it.id }) { e ->
                SwipeToDelete(onDelete = { onDelete(e) }, modifier = Modifier.animateItem()) {
                    EntryRow(e, onClick = { onOpen(e) })
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeToDelete(onDelete: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val c = TuneTap.colors
    val state = rememberSwipeToDismissBoxState()
    SwipeToDismissBox(
        state = state,
        modifier = modifier,
        enableDismissFromStartToEnd = false,
        onDismiss = { if (it == SwipeToDismissBoxValue.EndToStart) onDelete() },
        backgroundContent = {
            Box(
                Modifier.fillMaxSize().background(c.alert).padding(end = 28.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Text("Delete", style = TuneTap.type.bodyStrong, color = c.background)
            }
        },
    ) { content() }
}

@Composable
private fun EntryRow(e: HistoryEntry, onClick: () -> Unit) {
    val c = TuneTap.colors
    Row(
        Modifier
            .fillMaxWidth()
            .background(c.background)
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Artwork(e.artworkUrl, Modifier.size(52.dp))
        Column(Modifier.weight(1f)) {
            Text(e.title, style = TuneTap.type.bodyStrong, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${e.artist} · ${e.heardMode.label()}",
                style = TuneTap.type.small, color = c.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Text(timeLabel(e.matchedAt), style = TuneTap.type.small, color = c.textMuted)
    }
}

@Composable
private fun Empty(headline: String, body: String) {
    Column(Modifier.padding(horizontal = 24.dp, vertical = 40.dp)) {
        Text(headline, style = TuneTap.type.title, color = TuneTap.colors.text)
        Spacer(Modifier.height(12.dp))
        Text(body, style = TuneTap.type.body, color = TuneTap.colors.textMuted)
    }
}

@Composable
private fun UndoBar(title: String, onUndo: () -> Unit) {
    val c = TuneTap.colors
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(c.text).padding(start = 20.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "Removed “$title”", style = TuneTap.type.body, color = c.background,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(vertical = 16.dp),
        )
        TextButton(onClick = onUndo) { Text("Undo", style = TuneTap.type.bodyStrong, color = c.background) }
    }
}
