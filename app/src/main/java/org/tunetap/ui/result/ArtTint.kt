package org.tunetap.ui.result

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.tunetap.ui.theme.TuneTap

/**
 * The cover's most vivid colour, or null while it loads or when there's no art.
 * Coil's cache means the sheet and the home card share one download.
 */
@Composable
fun rememberArtTint(url: String?): Color? {
    val context = LocalContext.current
    val tint by produceState<Color?>(null, url) {
        value = url?.let { vividColor(context, it) }
    }
    return tint
}

/** A soft glow of [tint] falling from the top edge; fades in when the art arrives. */
@Composable
fun Modifier.artGlow(tint: Color?, strength: Float = 1f): Modifier {
    val c = TuneTap.colors
    val alpha = (if (c.isDark) 0.34f else 0.26f) * strength
    val glow by animateColorAsState(tint?.copy(alpha = alpha) ?: Color.Transparent, tween(700), label = "glow")
    return background(Brush.verticalGradient(0f to glow, 0.75f to glow.copy(alpha = 0f)))
}

private suspend fun vividColor(context: Context, url: String): Color? = withContext(Dispatchers.Default) {
    runCatching {
        val request = ImageRequest.Builder(context).data(url).size(48).allowHardware(false).build()
        val bitmap = SingletonImageLoader.get(context).execute(request).image?.toBitmap() ?: return@runCatching null
        pickVivid(Bitmap.createScaledBitmap(bitmap, 16, 16, true))
    }.getOrNull()
}

/**
 * Scores each pixel by saturation and brightness, skipping near-greys and
 * near-blacks, and returns the best one, lifted a little so it can glow.
 * Greyscale covers return a warm neutral instead of nothing.
 */
internal fun pickVivid(b: Bitmap): Color {
    val hsv = FloatArray(3)
    var best = -1f
    var bestHsv: FloatArray? = null
    for (y in 0 until b.height) for (x in 0 until b.width) {
        android.graphics.Color.colorToHSV(b.getPixel(x, y), hsv)
        val (_, s, v) = hsv
        if (v < 0.18f || s < 0.22f) continue
        val score = s * 0.65f + v * 0.35f
        if (score > best) { best = score; bestHsv = hsv.copyOf() }
    }
    val pick = bestHsv ?: return Color(0xFFB8B2A1)
    pick[1] = pick[1].coerceIn(0.35f, 0.85f)
    pick[2] = pick[2].coerceAtLeast(0.75f)
    return Color(android.graphics.Color.HSVToColor(pick))
}
