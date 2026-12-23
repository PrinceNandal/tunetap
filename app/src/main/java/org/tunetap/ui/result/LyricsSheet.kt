package org.tunetap.ui.result

import android.content.Context
import android.content.Intent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Icon
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import org.tunetap.recognition.ListenMode
import android.os.Build
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import android.net.Uri
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.tunetap.lyrics.LyricLine
import org.tunetap.lyrics.Lyrics
import org.tunetap.lyrics.LyricsRepository
import org.tunetap.recognition.Song
import org.tunetap.ui.theme.TuneTap
import javax.inject.Inject

/**
 * Lyrics in the app, not a browser. When the song is playing now, the lines
 * follow it and stay in time by themselves (see [LyricsViewModel]); tapping
 * a line jumps there. Holding a line (or a verse) shares it with the song's name.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LyricsSheet(
    song: Song,
    heardVia: ListenMode,
    onDismiss: () -> Unit,
    vm: LyricsViewModel = hiltViewModel(key = "lyrics-${song.title}-${song.artist}-${song.offsetAt}"),
) {
    val c = TuneTap.colors
    LaunchedEffect(Unit) { vm.open(song, heardVia) }
    DisposableEffect(Unit) {
        vm.startWatching()
        onDispose { vm.stop() }
    }
    val shown by vm.song.collectAsStateWithLifecycle()
    val current = shown ?: song
    val lyrics by vm.lyrics.collectAsStateWithLifecycle()
    val clock by vm.clock.collectAsStateWithLifecycle()
    val status by vm.status.collectAsStateWithLifecycle()
    val synced = (lyrics as? Lyrics.Found)?.synced
    val tint = rememberArtTint(current.artworkUrl)
    val context = LocalContext.current
    val share: (String) -> Unit = { words -> shareWords(context, words, current) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.surface,
        contentColor = c.text,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = null,
    ) {
        Box(Modifier.fillMaxWidth().fillMaxHeight(0.92f)) {
            Crossfade(current.artworkUrl, animationSpec = tween(600), label = "backdrop") { url -> Backdrop(url, tint) }
            Column(Modifier.fillMaxSize().navigationBarsPadding()) {
                Box(
                    Modifier.align(Alignment.CenterHorizontally).padding(top = 12.dp, bottom = 16.dp).size(36.dp, 4.dp)
                        .clip(RoundedCornerShape(2.dp)).background(c.text.copy(alpha = 0.18f)),
                )
                Header(current, badge = if (synced == null) null else clock?.let { if (it.paused) Badge.PAUSED else Badge.LIVE })
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when (val l = lyrics) {
                        null -> Note("Finding the words…", null)
                        is Lyrics.Found -> {
                            val clk = clock
                            if (l.synced != null && clk != null) Synced(l.synced, clk, onTap = vm::jumpTo, onShare = share) else Plain(l.plain, onShare = share)
                        }
                        Lyrics.Instrumental -> Note("Instrumental", "No words to this one. Just listen.")
                        Lyrics.NotFound -> Note("No lyrics yet", "LRCLIB doesn't have this one.") { WebSearch(current) }
                        Lyrics.Offline -> Note("No internet", "Lyrics need a connection.") {
                            Action("Try again") { vm.load(force = true) }
                        }
                    }
                }
                Footer(
                    hasWords = lyrics is Lyrics.Found,
                    canSync = synced != null,
                    live = clock != null,
                    onPhone = vm.onPhone,
                    status = status,
                    onSync = vm::sync,
                )
            }
        }
    }
}

private enum class Badge { LIVE, PAUSED }

/** The words in quotes, then where they're from, through Android's share sheet. */
private fun shareWords(context: Context, words: String, song: Song) {
    val text = "“${words.trim()}”\n— ${song.title} · ${song.artist}"
    val send = Intent(Intent.ACTION_SEND).setType("text/plain")
        .putExtra(Intent.EXTRA_TEXT, text)
    context.startActivity(Intent.createChooser(send, null))
}

/**
 * Credit on the left; on the right, the sync control, saying what it does:
 * follow what's playing, re-check the timing, or that it's listening now.
 */
@Composable
private fun Footer(hasWords: Boolean, canSync: Boolean, live: Boolean, onPhone: Boolean, status: SyncStatus, onSync: () -> Unit) {
    val c = TuneTap.colors
    Row(
        Modifier.fillMaxWidth().padding(start = 24.dp, end = 16.dp, top = 8.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            when {
                live -> "Tap to jump · hold to share"
                hasWords -> "Hold to share · LRCLIB"
                else -> "Lyrics from LRCLIB"
            },
            style = TuneTap.type.small, color = c.textMuted.copy(alpha = 0.75f),
            modifier = Modifier.weight(1f),
        )
        if (!canSync) return@Row
        val label = when (status) {
            SyncStatus.Listening -> if (onPhone) "Syncing…" else "Listening…"
            SyncStatus.Failed -> "Couldn't hear it"
            SyncStatus.Idle -> if (live) "Re-sync" else "Sync to what's playing"
        }
        val busy = status == SyncStatus.Listening
        val pulse by rememberInfiniteTransition(label = "pulse").animateFloat(
            0.35f, 1f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "pulse",
        )
        Row(
            Modifier.clip(RoundedCornerShape(50))
                .background(if (status == SyncStatus.Failed) c.alert.copy(alpha = 0.18f) else c.text.copy(alpha = 0.1f))
                .clickable(enabled = !busy, onClick = onSync)
                .padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                if (onPhone) Icons.Rounded.Sync else Icons.Rounded.Mic,
                contentDescription = null,
                tint = if (busy) c.signalInk.copy(alpha = pulse) else c.text,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(8.dp))
            AnimatedContent(label, transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(150)) }, label = "sync") { text ->
                Text(text, style = TuneTap.type.small, color = if (status == SyncStatus.Failed) c.alert else c.text)
            }
        }
    }
}

/**
 * The cover, blurred far past recognition and dimmed, so the lyrics sit on
 * the song's own colours. Blur needs Android 12; before that, the glow.
 */
@Composable
private fun Backdrop(url: String?, tint: androidx.compose.ui.graphics.Color?) {
    val c = TuneTap.colors
    if (url != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        // clipToBounds: the 1.4× scale would otherwise spill past the sheet, unscrimmed,
        // as a bright band behind the navigation bar.
        Box(Modifier.fillMaxSize().clipToBounds()) {
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = 1.4f; scaleY = 1.4f }.blur(90.dp),
            )
            // Dark needs more: a white cover blurred under 62% left the text on mid-grey.
            Box(Modifier.fillMaxSize().background(c.surface.copy(alpha = if (c.isDark) 0.8f else 0.72f)))
        }
    } else {
        Box(Modifier.fillMaxSize().artGlow(tint))
    }
}

/** Lines fade out at the top and bottom edges instead of being cut off. */
private fun Modifier.fadeEdges(top: Float = 0.06f, bottom: Float = 0.16f) = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        drawRect(
            Brush.verticalGradient(
                0f to Color.Transparent, top to Color.Black,
                1f - bottom to Color.Black, 1f to Color.Transparent,
            ),
            blendMode = BlendMode.DstIn,
        )
    }

@Composable
private fun Header(song: Song, badge: Badge?) {
    val c = TuneTap.colors
    Row(Modifier.padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
        Artwork(song.artworkUrl, Modifier.size(56.dp).shadow(16.dp, RoundedCornerShape(16.dp)))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                song.title, style = TuneTap.type.title.copy(fontSize = 22.sp, lineHeight = 24.sp),
                color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(song.artist, style = TuneTap.type.small, color = c.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (badge != null) {
            val on = badge == Badge.LIVE
            val bg by animateColorAsState(if (on) c.signal else c.text.copy(alpha = 0.14f), label = "badge")
            Row(
                Modifier.clip(RoundedCornerShape(50)).background(bg).padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (on) {
                    Box(Modifier.size(6.dp).clip(CircleShape).background(c.onSignal))
                } else {
                    // Pause glyph: two short bars.
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        repeat(2) { Box(Modifier.size(2.dp, 7.dp).background(c.text)) }
                    }
                }
                Spacer(Modifier.width(6.dp))
                Text(badge.name, style = TuneTap.type.eyebrow, color = if (on) c.onSignal else c.text)
            }
        }
    }
}

/** Display face, but a size down from headlines and with room between lines. */
private val lineStyle @Composable get() = TuneTap.type.title.copy(fontSize = 26.sp, lineHeight = 32.sp, letterSpacing = 0.sp)

/** Timed lines that follow the song. Lines already sung dim; the current one is lit. */
@Composable
private fun Synced(lines: List<LyricLine>, clock: LyricsClock, onTap: (LyricLine) -> Unit, onShare: (String) -> Unit) {
    val c = TuneTap.colors
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(200)
            now = System.currentTimeMillis()
        }
    }
    val current = LyricsRepository.currentLine(lines, clock.position(now))
    val list = rememberLazyListState()
    val haptics = LocalHapticFeedback.current
    // Only the reader's drag pauses following: isScrollInProgress is also true during our own
    // animateScrollToItem, and keying on it cancelled every follow scroll as it began.
    val dragging by list.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(current, dragging) {
        // Keep the current line a little below the top; let the reader scroll
        // freely, and pick the song back up when they let go.
        if (current >= 0 && !dragging) list.animateScrollToItem(maxOf(0, current - 1))
    }
    LazyColumn(
        state = list,
        modifier = Modifier.fillMaxSize().fadeEdges(),
        contentPadding = PaddingValues(start = 24.dp, end = 32.dp, top = 24.dp, bottom = 320.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        itemsIndexed(lines) { i, line ->
            val target = when {
                i == current -> 1f
                i < current -> 0.2f
                i == current + 1 -> 0.42f
                else -> 0.3f
            }
            val alpha by animateFloatAsState(target, tween(350), label = "alpha")
            val scale by animateFloatAsState(
                if (i == current) 1f else 0.9f,
                spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessLow),
                label = "scale",
            )
            Text(
                line.text.ifBlank { "♪" },
                style = if (line.text.isBlank()) lineStyle.copy(fontSize = 20.sp) else lineStyle,
                color = c.text,
                modifier = Modifier
                    .combinedClickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onLongClickLabel = "Share this line",
                        onLongClick = if (line.text.isBlank()) null else {
                            {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                onShare(line.text)
                            }
                        },
                    ) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onTap(line)
                    }
                    .graphicsLayer {
                        this.alpha = alpha
                        scaleX = scale; scaleY = scale
                        transformOrigin = TransformOrigin(0f, 0.5f)
                    },
            )
        }
    }
}

/** Untimed lyrics, set as verses with air between them. */
@Composable
private fun Plain(text: String, onShare: (String) -> Unit) {
    val haptics = LocalHapticFeedback.current
    // LRCLIB marks instrumental gaps with "♪" lines and often has no blank lines at all;
    // both become verse breaks, so a song never reads as one endless block.
    val verses = remember(text) {
        text.lines().joinToString("\n") { if (it.trim().trim('♪').isBlank()) "" else it.trim() }
            .split(Regex("""\n\s*\n""")).map { it.trim() }.filter { it.isNotEmpty() }
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize().fadeEdges(),
        contentPadding = PaddingValues(start = 24.dp, end = 32.dp, top = 24.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(30.dp),
    ) {
        itemsIndexed(verses) { _, verse ->
            // One Text per lyric line: a wrapped line stays tight, while separate lines get
            // air between them, so the two never read alike.
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.combinedClickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onLongClickLabel = "Share this verse",
                    onLongClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onShare(verse)
                    },
                    onClick = {},
                ),
            ) {
                verse.lines().forEach { line ->
                    Text(
                        line,
                        // Read at rest, so the reading face: the condensed display face is for
                        // the one lit line when lyrics follow the song.
                        style = TuneTap.type.bodyStrong.copy(fontSize = 20.sp, lineHeight = 26.sp),
                        color = TuneTap.colors.text.copy(alpha = 0.9f),
                    )
                }
            }
        }
    }
}

@Composable
private fun Note(title: String, body: String?, action: (@Composable ColumnScope.() -> Unit)? = null) {
    Column(Modifier.padding(horizontal = 24.dp, vertical = 24.dp)) {
        Text(title, style = TuneTap.type.title, color = TuneTap.colors.text)
        if (body != null) {
            Spacer(Modifier.height(10.dp))
            Text(body, style = TuneTap.type.body, color = TuneTap.colors.textMuted)
        }
        if (action != null) {
            Spacer(Modifier.height(20.dp))
            action()
        }
    }
}

@Composable
private fun WebSearch(song: Song) {
    val context = LocalContext.current
    Action("Search the web") {
        val url = "https://www.google.com/search?q=" + Uri.encode("${song.title} ${song.artist} lyrics")
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}

@Composable
private fun Action(label: String, onClick: () -> Unit) {
    val c = TuneTap.colors
    Text(
        label,
        style = TuneTap.type.bodyStrong,
        color = c.text,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(c.surfaceRaised).clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 12.dp),
    )
}
