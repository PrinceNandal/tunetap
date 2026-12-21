package org.tunetap.widget

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.ColorFilter
import androidx.glance.Image
import androidx.glance.layout.ContentScale
import org.tunetap.R
import androidx.compose.runtime.produceState
import androidx.compose.ui.unit.Dp
import androidx.glance.layout.RowScope
import org.tunetap.data.SettingsRepository
import org.tunetap.integrations.linkedapps.OpenSongActivity
import org.tunetap.recognition.ListenMode
import org.tunetap.ui.history.dayLabel
import org.tunetap.ui.history.timeLabel
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.action.actionStartService
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.first
import org.tunetap.data.history.HistoryEntry
import org.tunetap.data.history.HistoryRepository
import org.tunetap.service.ListenActivity
import org.tunetap.service.RecognitionService
import org.tunetap.session.ListenSession
import org.tunetap.session.ListenState
import org.tunetap.session.isBusy
import org.tunetap.ui.MainActivity
import org.tunetap.ui.home.label
import org.tunetap.ui.result.ResultActivity

/**
 * Home-screen widget, built for the two things you'd reach for it for:
 * starting a listen the way you want without opening the app, and getting
 * back to songs you found. Recent songs open straight in your music app.
 * Glance can't load the app's typeface, so it leans on colour and spacing.
 */
class TuneTapWidget : GlanceAppWidget() {

    override val sizeMode = SizeMode.Exact

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Deps {
        fun history(): HistoryRepository
        fun session(): ListenSession
        fun settings(): SettingsRepository
    }

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val deps = EntryPointAccessors.fromApplication(context, Deps::class.java)
        provideContent {
            val entries by deps.history().entries.collectAsState(emptyList())
            val state by deps.session().state.collectAsState()
            val settings by deps.settings().settings.collectAsState(null)
            val recent = entries.take(MAX_ROWS)
            // Covers load off the main thread and fill in when ready.
            val art by produceState(emptyMap<String, Bitmap>(), recent.mapNotNull { it.artworkUrl }) {
                value = recent.mapNotNull { e -> e.artworkUrl?.let { url -> loadArt(context, url)?.let { url to it } } }.toMap()
            }
            Content(recent, art, state, settings?.defaultTarget)
        }
    }

    @Composable
    private fun Content(recent: List<HistoryEntry>, art: Map<String, Bitmap>, state: ListenState, target: String?) {
        val size = LocalSize.current
        val context = androidx.glance.LocalContext.current
        if (size.height < 110.dp) {
            Row(
                GlanceModifier.fillMaxSize().cornerRadius(24.dp).background(INK).padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) { Buttons(state) }
            return
        }
        // Rows that fit between the header and the buttons.
        val rows = ((size.height.value - 28 - 30 - 56) / ROW_HEIGHT).toInt().coerceIn(0, MAX_ROWS)
        Column(
            GlanceModifier.fillMaxSize().cornerRadius(24.dp).background(INK).padding(14.dp),
        ) {
            Header(state, context)
            Spacer(GlanceModifier.height(8.dp))
            if (recent.isEmpty()) {
                Spacer(GlanceModifier.defaultWeight())
                Text(
                    "Hear something you like?\nTap a button below.",
                    style = TextStyle(color = ColorProvider(MUTED), fontSize = 14.sp),
                )
                Spacer(GlanceModifier.defaultWeight())
            } else {
                recent.take(maxOf(rows, 1)).forEach { e -> SongRow(e, e.artworkUrl?.let(art::get), target) }
                Spacer(GlanceModifier.defaultWeight())
            }
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Buttons(state) }
        }
    }

    @Composable
    private fun Header(state: ListenState, context: Context) {
        Row(
            GlanceModifier.fillMaxWidth().height(22.dp).clickable(
                actionStartActivity(MainActivity.open(context, MainActivity.ROUTE_HISTORY).setData(android.net.Uri.parse("tunetap://history"))),
            ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(GlanceModifier.size(8.dp).cornerRadius(2.dp).background(LIME)) {}
            Spacer(GlanceModifier.width(8.dp))
            Text(
                if (state.isBusy) statusOf(state) else "RECENTLY FOUND",
                style = TextStyle(
                    color = ColorProvider(if (state.isBusy) LIME else MUTED),
                    fontSize = 11.sp, fontWeight = FontWeight.Medium,
                ),
            )
            Spacer(GlanceModifier.defaultWeight())
            Text("All ›", style = TextStyle(color = ColorProvider(MUTED), fontSize = 12.sp))
        }
    }

    /** One found song; tapping it plays it in your chosen music app. */
    @Composable
    private fun SongRow(e: HistoryEntry, art: Bitmap?, target: String?) {
        val context = androidx.glance.LocalContext.current
        val open = OpenSongActivity.intent(context, e.toSong(), target ?: "")
            .setData(android.net.Uri.parse("tunetap://open/${e.id}"))
        Row(
            GlanceModifier.fillMaxWidth().height(ROW_HEIGHT.dp).clickable(actionStartActivity(open)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Cover(art, 40.dp)
            Spacer(GlanceModifier.width(12.dp))
            Column(GlanceModifier.defaultWeight()) {
                Text(e.title, maxLines = 1, style = TextStyle(color = ColorProvider(PAPER), fontSize = 14.sp, fontWeight = FontWeight.Bold))
                Text(
                    "${e.artist} · ${ago(e.matchedAt)}", maxLines = 1,
                    style = TextStyle(color = ColorProvider(MUTED), fontSize = 12.sp),
                )
            }
            Spacer(GlanceModifier.width(8.dp))
            Image(
                ImageProvider(R.drawable.ic_play), contentDescription = "Play",
                colorFilter = ColorFilter.tint(ColorProvider(MUTED)), modifier = GlanceModifier.size(20.dp),
            )
        }
    }

    /**
     * The two ways to listen, side by side: what's playing on this phone (the
     * lime one), and the room around you. While a listen runs: one Stop.
     */
    @Composable
    private fun RowScope.Buttons(state: ListenState) {
        val context = androidx.glance.LocalContext.current
        if (state.isBusy) {
            Pill(
                "Stop", null, SURFACE, PAPER,
                actionStartService(RecognitionService.stopIntent(context)), GlanceModifier.defaultWeight(),
            )
            return
        }
        Pill(
            "This phone", R.drawable.ic_phone_audio, LIME, INK,
            actionStartActivity(ListenActivity.intent(context, ListenMode.PHONE_AUDIO)), GlanceModifier.defaultWeight(),
        )
        Spacer(GlanceModifier.width(8.dp))
        Pill(
            "Around me", R.drawable.ic_mic, SURFACE, PAPER,
            actionStartActivity(ListenActivity.intent(context, ListenMode.AROUND_ME)), GlanceModifier.defaultWeight(),
        )
    }

    @Composable
    private fun Pill(label: String, icon: Int?, bg: Color, ink: Color, action: androidx.glance.action.Action, modifier: GlanceModifier) {
        Row(
            modifier.height(48.dp).cornerRadius(24.dp).background(bg).clickable(action),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Image(ImageProvider(icon), contentDescription = null, colorFilter = ColorFilter.tint(ColorProvider(ink)), modifier = GlanceModifier.size(18.dp))
                Spacer(GlanceModifier.width(6.dp))
            }
            Text(label, maxLines = 1, style = TextStyle(color = ColorProvider(ink), fontSize = 14.sp, fontWeight = FontWeight.Bold))
        }
    }

    @Composable
    private fun Cover(art: Bitmap?, size: Dp) {
        if (art != null) {
            Image(ImageProvider(art), contentDescription = null, contentScale = ContentScale.Crop, modifier = GlanceModifier.size(size).cornerRadius(10.dp))
        } else {
            Box(GlanceModifier.size(size).cornerRadius(10.dp).background(SURFACE)) {}
        }
    }

    private fun statusOf(state: ListenState): String = when (state) {
        is ListenState.Listening -> "LISTENING · ${state.source.label().uppercase()}"
        is ListenState.Identifying -> "MATCHING…"
        else -> ""
    }

    private fun ago(at: Long): String {
        val mins = (System.currentTimeMillis() - at) / 60_000
        return when {
            mins < 1 -> "just now"
            mins < 60 -> "${mins} min ago"
            mins < 24 * 60 -> timeLabel(at)
            else -> dayLabel(at, System.currentTimeMillis()).lowercase().replaceFirstChar(Char::uppercase)
        }
    }

    private suspend fun loadArt(context: Context, url: String): Bitmap? = runCatching {
        val request = ImageRequest.Builder(context).data(url).size(120).allowHardware(false).build()
        SingletonImageLoader.get(context).execute(request).image?.toBitmap()
    }.getOrNull()

    companion object {
        private const val MAX_ROWS = 4
        private const val ROW_HEIGHT = 52

        private val INK = Color(0xFF0F0F0D)
        private val SURFACE = Color(0xFF23231F)
        private val LIME = Color(0xFFDFFF4F)
        private val PAPER = Color(0xFFF1EEE4)
        private val MUTED = Color(0xFF8E8B80)

        /** Redraws every placed widget; cheap when there are none. */
        suspend fun refresh(context: Context) = runCatching { TuneTapWidget().updateAll(context) }
    }
}

class TuneTapWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TuneTapWidget()
}
