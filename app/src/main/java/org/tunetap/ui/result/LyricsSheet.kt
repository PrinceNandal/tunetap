package org.tunetap.ui.result

import android.content.Intent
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

@HiltViewModel
class LyricsViewModel @Inject constructor(private val repo: LyricsRepository) : ViewModel() {
    private val _lyrics = MutableStateFlow<Lyrics?>(null)
    /** Null while loading. */
    val lyrics: StateFlow<Lyrics?> = _lyrics.asStateFlow()
    private var loaded: Song? = null

    fun load(song: Song, force: Boolean = false) {
        if (song == loaded && !force) return
        loaded = song
        _lyrics.value = null
        viewModelScope.launch { _lyrics.value = repo.find(song) }
    }
}

/**
 * Lyrics in the app, not a browser. When the song was just heard and the
 * provider said where, the lines follow it: the current one lit, the view
 * scrolling along.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LyricsSheet(song: Song, onDismiss: () -> Unit, vm: LyricsViewModel = hiltViewModel(key = "lyrics-${song.title}-${song.artist}")) {
    val c = TuneTap.colors
    LaunchedEffect(song) { vm.load(song) }
    val lyrics by vm.lyrics.collectAsStateWithLifecycle()
    val tint = rememberArtTint(song.artworkUrl)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.surface,
        contentColor = c.text,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = null,
    ) {
        Box(Modifier.fillMaxWidth().fillMaxHeight(0.92f)) {
        Backdrop(song.artworkUrl, tint)
        Column(Modifier.fillMaxSize().navigationBarsPadding()) {
            Box(
                Modifier.align(Alignment.CenterHorizontally).padding(top = 12.dp, bottom = 16.dp).size(36.dp, 4.dp)
                    .clip(RoundedCornerShape(2.dp)).background(c.text.copy(alpha = 0.18f)),
            )
            Header(song, live = (lyrics as? Lyrics.Found)?.synced != null && isLive(song))
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (val l = lyrics) {
                    null -> Note("Finding the words…", null)
                    is Lyrics.Found -> if (l.synced != null && isLive(song)) Synced(l.synced, song) else Plain(l.plain)
                    Lyrics.Instrumental -> Note("Instrumental", "No words to this one. Just listen.")
                    Lyrics.NotFound -> Note("No lyrics yet", "LRCLIB doesn't have this one.") { WebSearch(song) }
                    Lyrics.Offline -> Note("No internet", "Lyrics need a connection.") {
                        Action("Try again") { vm.load(song, force = true) }
                    }
                }
            }
            Text(
                "Lyrics from LRCLIB",
                style = TuneTap.type.small, color = c.textMuted.copy(alpha = 0.7f),
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(vertical = 12.dp),
            )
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
        AsyncImage(
            model = url,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = 1.4f; scaleY = 1.4f }.blur(90.dp),
        )
        Box(Modifier.fillMaxSize().background(c.surface.copy(alpha = if (c.isDark) 0.62f else 0.7f)))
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

/** The song was heard recently enough that it's plausibly still playing. */
private fun isLive(song: Song): Boolean {
    val pos = song.positionNow() ?: return false
    return pos in 0..(song.durationMs ?: 8 * 60_000L)
}

@Composable
private fun Header(song: Song, live: Boolean) {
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
        if (live) {
            Row(
                Modifier.clip(RoundedCornerShape(50)).background(c.signal).padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(c.onSignal))
                Spacer(Modifier.width(6.dp))
                Text("LIVE", style = TuneTap.type.eyebrow, color = c.onSignal)
            }
        }
    }
}

/** Display face, but a size down from headlines and with room between lines. */
private val lineStyle @Composable get() = TuneTap.type.title.copy(fontSize = 26.sp, lineHeight = 32.sp, letterSpacing = 0.sp)

/** Timed lines that follow the song. Lines already sung dim; the current one is lit. */
@Composable
private fun Synced(lines: List<LyricLine>, song: Song) {
    val c = TuneTap.colors
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(200)
            now = System.currentTimeMillis()
        }
    }
    val current = LyricsRepository.currentLine(lines, song.positionNow(now) ?: 0)
    val list = rememberLazyListState()
    LaunchedEffect(current) {
        // Keep the current line a little below the top, unless the reader is scrolling.
        if (current >= 0 && !list.isScrollInProgress) list.animateScrollToItem(maxOf(0, current - 1))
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
                modifier = Modifier.graphicsLayer {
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
private fun Plain(text: String) {
    val verses = remember(text) { text.trim().split(Regex("""\n\s*\n""")).map { it.trim() }.filter { it.isNotEmpty() } }
    LazyColumn(
        modifier = Modifier.fillMaxSize().fadeEdges(),
        contentPadding = PaddingValues(start = 24.dp, end = 32.dp, top = 24.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(30.dp),
    ) {
        itemsIndexed(verses) { _, verse ->
            Text(
                verse,
                style = lineStyle.copy(fontSize = 22.sp, lineHeight = 31.sp),
                color = TuneTap.colors.text.copy(alpha = 0.92f),
            )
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
