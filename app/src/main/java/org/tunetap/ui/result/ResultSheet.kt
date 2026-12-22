package org.tunetap.ui.result

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.tunetap.integrations.linkedapps.OpenResult
import org.tunetap.integrations.linkedapps.message
import org.tunetap.integrations.linkedapps.OpenTarget
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.SubcomposeAsyncImage
import kotlinx.coroutines.delay
import org.tunetap.recognition.ListenMode
import org.tunetap.recognition.Song
import org.tunetap.ui.home.label
import org.tunetap.ui.history.dayLabel
import org.tunetap.ui.history.timeLabel
import org.tunetap.ui.theme.TuneTap

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResultSheet(
    song: Song,
    heardVia: ListenMode,
    fellBack: Boolean,
    onDismiss: () -> Unit,
    /** When the song was heard, for entries reopened from History. */
    heardAt: Long? = null,
    open: OpenViewModel = hiltViewModel(),
) {
    val c = TuneTap.colors
    var showLyrics by remember { mutableStateOf(false) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.surface,
        contentColor = c.text,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        // Drawn inside the content instead, so the art's glow reaches the top edge.
        dragHandle = null,
    ) {
        val targets by open.targets.collectAsStateWithLifecycle()
        val default by open.defaultTarget.collectAsStateWithLifecycle()
        val context = LocalContext.current
        val launch: (OpenTarget) -> Unit = { target ->
            val result = open.open(context, target, song)
            if (result == OpenResult.Opened || result == OpenResult.OpenedWithCopy) onDismiss()
            result.message(target)?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
        }
        ResultContent(song, heardVia, fellBack, heardAt, default, targets.others(default), launch, onLyrics = { showLyrics = true })
    }
    if (showLyrics) {
        LyricsSheet(song, heardVia = if (fellBack) ListenMode.AROUND_ME else heardVia, onDismiss = { showLyrics = false })
    }
}

@Composable
private fun ResultContent(
    song: Song,
    heardVia: ListenMode,
    fellBack: Boolean,
    heardAt: Long?,
    default: OpenTarget,
    others: List<OpenTarget>,
    onOpen: (OpenTarget) -> Unit,
    onLyrics: () -> Unit,
) {
    val c = TuneTap.colors
    val t = TuneTap.type
    val context = LocalContext.current
    val tint = rememberArtTint(song.artworkUrl)
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    Column(
        Modifier.fillMaxWidth().artGlow(tint).padding(horizontal = 24.dp).padding(bottom = 20.dp).navigationBarsPadding(),
    ) {
        Box(
            Modifier.align(Alignment.CenterHorizontally).padding(top = 12.dp, bottom = 20.dp).size(36.dp, 4.dp)
                .clip(RoundedCornerShape(2.dp)).background(c.text.copy(alpha = 0.18f)),
        )
        Text(
            buildString {
                append("MATCHED · ${song.provider.label.uppercase()}")
                song.score?.let { append(" · $it%") }
            },
            style = t.eyebrow, color = c.signalInk,
        )
        Spacer(Modifier.height(18.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Artwork(
                song.artworkUrl,
                Modifier.size(148.dp).enter(shown, 0, fromScale = 0.9f).shadow(24.dp, RoundedCornerShape(16.dp), ambientColor = tint ?: Color.Black, spotColor = tint ?: Color.Black),
            )
            Spacer(Modifier.width(18.dp))
            Column(Modifier.weight(1f).padding(bottom = 2.dp).enter(shown, 90)) {
                Text(song.title, style = t.title, color = c.text, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(8.dp))
                Text(song.artist, style = t.bodyStrong, color = c.text.copy(alpha = 0.82f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                val meta = listOfNotNull(song.album, song.releaseYear).joinToString(" · ")
                if (meta.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Text(meta, style = t.small, color = c.textMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Spacer(Modifier.height(28.dp))
        Box(Modifier.enter(shown, 160)) { PrimaryOpenButton(default, onOpen = { onOpen(default) }) }
        Spacer(Modifier.height(20.dp))
        Box(Modifier.enter(shown, 220)) { AlsoOpenIn(others, onOpen) }
        Spacer(Modifier.height(20.dp))
        Row(Modifier.enter(shown, 270), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            var copied by remember { mutableStateOf(false) }
            LaunchedEffect(copied) { if (copied) { delay(1600); copied = false } }
            SheetAction(
                label = if (copied) "Copied" else "Copy",
                icon = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                modifier = Modifier.weight(1f),
            ) {
                copy(context, song.displayLine)
                copied = true
            }
            SheetAction("Share", Icons.Rounded.IosShare, Modifier.weight(1f)) { share(context, song) }
            SheetAction("Lyrics", Icons.Rounded.Lyrics, Modifier.weight(1f)) { onLyrics() }
        }
        Spacer(Modifier.height(16.dp))
        Text(
            buildString {
                append(if (fellBack) "Heard with the mic · phone audio was silent" else "Heard with ${heardVia.label()}")
                heardAt?.let {
                    val now = System.currentTimeMillis()
                    append(" · ${dayLabel(it, now).lowercase().replaceFirstChar(Char::uppercase)}, ${timeLabel(it)}")
                }
            },
            style = t.small, color = c.textMuted,
        )
    }
}

@Composable
private fun SheetAction(label: String, icon: ImageVector, modifier: Modifier, onClick: () -> Unit) {
    val c = TuneTap.colors
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.height(56.dp),
        contentPadding = PaddingValues(horizontal = 8.dp),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, c.line),
    ) {
        Icon(icon, contentDescription = null, tint = c.text, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, style = TuneTap.type.bodyStrong, color = c.text)
    }
}

/** Cover art, or a quiet placeholder drawn from the app's meter glyph. */
@Composable
fun Artwork(url: String?, modifier: Modifier = Modifier) {
    val c = TuneTap.colors
    val shape = RoundedCornerShape(16.dp)
    val frame = modifier.clip(shape).background(c.surfaceRaised)
    if (url == null) {
        Placeholder(frame.border(1.dp, c.line, shape))
    } else {
        // A faint inner edge, so a white cover doesn't melt into a light background.
        SubcomposeAsyncImage(
            model = url,
            contentDescription = "Album art",
            contentScale = ContentScale.Crop,
            modifier = frame.border(1.dp, c.text.copy(alpha = 0.06f), shape),
            loading = { Placeholder(Modifier) },
            error = { Placeholder(Modifier) },
        )
    }
}

@Composable
private fun Placeholder(modifier: Modifier) {
    val c = TuneTap.colors
    Box(modifier, contentAlignment = Alignment.Center) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.Bottom) {
            listOf(14, 22, 18, 30).forEach { h ->
                Box(Modifier.size(6.dp, h.dp).clip(RoundedCornerShape(3.dp)).background(c.line))
            }
        }
    }
}

private fun copy(context: Context, text: String) {
    context.getSystemService(ClipboardManager::class.java)
        ?.setPrimaryClip(ClipData.newPlainText("Song", text))
}

/**
 * Fades and lifts an element in [delayMs] after the sheet opens, so the art
 * lands first and the rest follows, instead of everything popping at once.
 */
@Composable
private fun Modifier.enter(shown: Boolean, delayMs: Int, fromScale: Float = 1f): Modifier {
    val p by animateFloatAsState(
        if (shown) 1f else 0f,
        tween(420, delayMillis = delayMs, easing = FastOutSlowInEasing),
        label = "enter",
    )
    return graphicsLayer {
        alpha = p
        translationY = (1f - p) * 14.dp.toPx()
        val sc = fromScale + (1f - fromScale) * p
        scaleX = sc; scaleY = sc
    }
}

private fun share(context: Context, song: Song) {
    val link = "https://music.youtube.com/search?q=" + android.net.Uri.encode(song.searchQuery)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, "${song.displayLine}\n$link")
    }
    context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
