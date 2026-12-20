package org.tunetap.ui.result

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import org.tunetap.integrations.bitchord.BitChord
import org.tunetap.integrations.linkedapps.LinkKind
import org.tunetap.integrations.linkedapps.OpenStyle
import org.tunetap.integrations.linkedapps.OpenTarget
import org.tunetap.integrations.linkedapps.available
import org.tunetap.ui.theme.TuneTap

/**
 * The big lime button: open in the default app. If the default is BitChord
 * and it isn't installed, it becomes "Get BitChord" instead of failing.
 */
@Composable
fun PrimaryOpenButton(target: OpenTarget, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val c = TuneTap.colors
    val context = LocalContext.current
    val missingBitChord = target is OpenTarget.BitChordApp && !target.installed
    Column(modifier) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(68.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(c.signal)
                .clickable(role = Role.Button) {
                    if (missingBitChord) {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse(BitChord.RELEASES_URL)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    } else {
                        onOpen()
                    }
                }
                .padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppIcon(target, 34.dp)
            Spacer(Modifier.width(14.dp))
            Text(
                if (missingBitChord) "Get BitChord" else "Open in ${target.label}",
                style = TuneTap.type.button.copy(fontSize = TuneTap.type.button.fontSize * 0.85f),
                color = c.onSignal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Icon(
                if (missingBitChord) Icons.Rounded.Download else Icons.AutoMirrored.Rounded.OpenInNew,
                contentDescription = null,
                tint = c.onSignal,
            )
        }
        if (missingBitChord) {
            Spacer(Modifier.height(8.dp))
            Text("BitChord isn't installed on this phone. Pick another app in Settings.", style = TuneTap.type.small, color = c.textMuted)
        }
    }
}

/** The other linked apps, as icon chips. */
@Composable
fun AlsoOpenIn(targets: List<OpenTarget>, onOpen: (OpenTarget) -> Unit, modifier: Modifier = Modifier) {
    if (targets.isEmpty()) return
    val c = TuneTap.colors
    Column(modifier) {
        Text("ALSO OPEN IN", style = TuneTap.type.eyebrow, color = c.textMuted)
        Spacer(Modifier.height(10.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            targets.forEach { t ->
                Row(
                    Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .border(1.dp, c.line, RoundedCornerShape(16.dp))
                        .clickable(role = Role.Button) { onOpen(t) }
                        .padding(start = 10.dp, end = 14.dp, top = 10.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AppIcon(t, 24.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(t.label, style = TuneTap.type.bodyStrong, color = c.text)
                }
            }
        }
    }
}

/** The app's real launcher icon when installed; otherwise a lettered tile. */
@Composable
fun AppIcon(target: OpenTarget, size: Dp) = PackageIcon(target.packageName, target.label, size)

/** An installed app's launcher icon, or a lettered tile when there isn't one. */
@Composable
fun PackageIcon(packageName: String?, label: String, size: Dp) {
    val context = LocalContext.current
    val bitmap = remember(packageName) {
        packageName?.let { pkg ->
            runCatching { context.packageManager.getApplicationIcon(pkg).toBitmap(128, 128).asImageBitmap() }.getOrNull()
        }
    }
    if (bitmap != null) {
        Image(bitmap, contentDescription = null, modifier = Modifier.size(size).clip(RoundedCornerShape(size / 4)))
    } else {
        val c = TuneTap.colors
        Box(
            Modifier.size(size).clip(RoundedCornerShape(size / 4)).background(c.surfaceRaised),
            contentAlignment = Alignment.Center,
        ) {
            Text(label.take(1), style = TuneTap.type.bodyStrong, color = c.text)
        }
    }
}

/** Short explanation of what tapping a target does, for settings. */
fun OpenTarget.howItOpens(): String = when (this) {
    is OpenTarget.BitChordApp -> if (installed) "Plays the exact track, or the best match" else "Not installed"
    is OpenTarget.SearchApp -> "Plays the best match"
    is OpenTarget.CustomApp -> when (style) {
        OpenStyle.PLAY -> "Plays the best match"
        OpenStyle.SEARCH -> "Searches for the song"
        OpenStyle.LAUNCH -> "Opens the app, with the title copied"
    }
    is OpenTarget.Link -> when {
        packageName != null -> "Opens the song in the app"
        kind == LinkKind.SPOTIFY -> "Not installed, opens in the browser"
        else -> "Opens in the browser"
    }
}

/** Targets worth listing next to the default. */
fun List<OpenTarget>.others(default: OpenTarget) = filter { it.id != default.id && it.available }
