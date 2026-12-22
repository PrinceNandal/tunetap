package org.tunetap.ui.history

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.graphics.Color
import org.tunetap.recognition.ListenMode
import org.tunetap.ui.result.artGlow
import org.tunetap.ui.result.rememberArtTint
import org.tunetap.ui.settings.PageTopBar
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
        onSource = vm::setSource,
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
    onSource: (ListenMode?) -> Unit,
    onOpen: (HistoryEntry) -> Unit,
    onDelete: (HistoryEntry) -> Unit,
    onUndo: () -> Unit,
    onClear: () -> Unit,
    onTurnOn: () -> Unit,
) {
    val c = TuneTap.colors
    val list = rememberLazyListState()
    val collapsed by remember { derivedStateOf { list.firstVisibleItemIndex > 0 } }
    val tint = rememberArtTint(ui.latestArt)
    Box(Modifier.fillMaxSize().background(c.background).artGlow(tint, strength = 0.55f).windowInsetsPadding(WindowInsets.safeDrawing)) {
        Column(Modifier.fillMaxSize()) {
            PageTopBar("History", collapsed, onBack) {
                if (ui.total > 0) {
                    TextButton(onClick = onClear) { Text("Clear all", style = TuneTap.type.small, color = c.textMuted) }
                }
            }
            HistoryList(ui, list, collapsed, keepHistory, onQuery, onSource, onOpen, onDelete, onTurnOn)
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HistoryList(
    ui: HistoryUi,
    list: LazyListState,
    stuck: Boolean,
    keepHistory: Boolean,
    onQuery: (String) -> Unit,
    onSource: (ListenMode?) -> Unit,
    onOpen: (HistoryEntry) -> Unit,
    onDelete: (HistoryEntry) -> Unit,
    onTurnOn: () -> Unit,
) {
    val c = TuneTap.colors
    val t = TuneTap.type
    val now = remember { System.currentTimeMillis() }
    val groups = remember(ui.entries) { ui.entries.groupBy { dayLabel(it.matchedAt, now) } }
    LazyColumn(
        Modifier.fillMaxSize().imePadding(),
        state = list,
        contentPadding = PaddingValues(bottom = 96.dp),
    ) {
        item(key = "header") {
            Column(Modifier.padding(horizontal = 24.dp).padding(top = 12.dp, bottom = 20.dp)) {
                Text("History", style = t.headline, color = c.text)
                Spacer(Modifier.height(10.dp))
                Text(stats(ui), style = t.small, color = c.textMuted)
                if (!keepHistory) {
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Saving is off. ", style = t.small, color = c.textMuted)
                        Text(
                            "Turn on",
                            style = t.small, color = c.signalInk,
                            modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable(onClick = onTurnOn).padding(4.dp),
                        )
                    }
                }
            }
        }
        if (ui.total > 0) {
            stickyHeader(key = "search") {
                Column(Modifier.fillMaxWidth().background(if (stuck) c.background else Color.Transparent).padding(horizontal = 24.dp).padding(top = 4.dp, bottom = 8.dp)) {
                    SearchField(ui.query, onQuery)
                    if (ui.sources.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        SourceFilter(ui.sources, ui.source, onSource)
                    }
                }
            }
        }
        when {
            !ui.loaded -> Unit
            ui.total == 0 -> item(key = "empty") {
                Empty("Songs you find\nshow up here.", "They're kept on this phone only: title, artist and cover, never the audio.")
            }
            ui.entries.isEmpty() -> item(key = "none") {
                Empty(
                    if (ui.query.isBlank()) "Nothing heard\nthat way yet." else "No match for\n“${ui.query.trim()}”.",
                    "Search looks at titles, artists and albums.",
                )
            }
            else -> groups.forEach { (day, entries) ->
                item(key = "day-$day") {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(day, style = t.eyebrow, color = c.textMuted)
                        Spacer(Modifier.width(10.dp))
                        Text("${entries.size}", style = t.eyebrow, color = c.textMuted.copy(alpha = 0.5f))
                    }
                }
                items(entries, key = { it.id }) { e ->
                    SwipeToDelete(onDelete = { onDelete(e) }, modifier = Modifier.animateItem()) {
                        EntryRow(e, onClick = { onOpen(e) })
                    }
                }
            }
        }
    }
}

private fun stats(ui: HistoryUi): String {
    val songs = when (ui.total) {
        0 -> listOf("Nothing saved yet")
        else -> listOfNotNull(
            if (ui.total == 1) "1 song" else "${ui.total} songs",
            if (ui.artists == 1) "1 artist" else "${ui.artists} artists",
            ui.thisWeek.takeIf { it in 1 until ui.total }?.let { "$it this week" },
        )
    }
    val waiting = ui.waiting.takeIf { it > 0 }?.let { "$it waiting for internet" }
    return (songs + listOfNotNull(waiting)).joinToString("  ·  ")
}

@Composable
private fun SourceFilter(sources: List<ListenMode>, selected: ListenMode?, onSelect: (ListenMode?) -> Unit) {
    val c = TuneTap.colors
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        (listOf<ListenMode?>(null) + sources).forEach { mode ->
            val on = mode == selected
            Text(
                mode?.label() ?: "All",
                style = TuneTap.type.small,
                color = if (on) c.onSignal else c.text,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .then(if (on) Modifier.background(c.signal) else Modifier.border(1.dp, c.line, RoundedCornerShape(50)))
                    .clickable { onSelect(mode) }
                    .padding(horizontal = 14.dp, vertical = 7.dp),
            )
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
            // Only while swiping: the rows are see-through so the page's glow shows.
            if (state.dismissDirection == SwipeToDismissBoxValue.EndToStart) Row(
                Modifier.fillMaxSize().background(c.alert).padding(end = 24.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = c.background, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("Delete", style = TuneTap.type.bodyStrong, color = c.background)
            }
        },
    ) {
        val swiping = state.dismissDirection == SwipeToDismissBoxValue.EndToStart
        Box(Modifier.background(if (swiping) c.background else Color.Transparent)) { content() }
    }
}

@Composable
private fun EntryRow(e: HistoryEntry, onClick: () -> Unit) {
    val c = TuneTap.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Artwork(e.artworkUrl, Modifier.size(56.dp))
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
