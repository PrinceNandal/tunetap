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
import androidx.compose.ui.graphics.lerp
import org.tunetap.R
import org.tunetap.ui.result.pickVivid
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
 * Home-screen widget: the last song found and a Listen button. Glance can't
 * load the app's typeface, so it leans on the colours and spacing instead.
 */
class TuneTapWidget : GlanceAppWidget() {

    override val sizeMode = SizeMode.Responsive(setOf(COMPACT, WIDE, LARGE))

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Deps {
        fun history(): HistoryRepository
        fun session(): ListenSession
    }

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val deps = EntryPointAccessors.fromApplication(context, Deps::class.java)
        val first = deps.history().latest.first()
        val art = first?.artworkUrl?.let { loadArt(context, it) }
        // The card takes a dark shade of the cover's colour, so each song feels different.
        val tint = art?.let { lerp(INK, pickVivid(Bitmap.createScaledBitmap(it, 16, 16, true)), 0.22f) } ?: INK
        provideContent {
            val latest by deps.history().latest.collectAsState(first)
            val state by deps.session().state.collectAsState()
            val fresh = latest?.artworkUrl == first?.artworkUrl
            Content(latest, if (fresh) art else null, if (fresh) tint else INK, state)
        }
    }

    @Composable
    private fun Content(latest: HistoryEntry?, art: Bitmap?, tint: Color, state: ListenState) {
        val size = LocalSize.current
        when {
            size.height < WIDE.height -> Compact(latest, art, tint, state)
            size.height >= LARGE.height && latest != null && art != null -> Large(latest, art, state)
            else -> Medium(latest, art, tint, state)
        }
    }

    /** One row: cover, song, round Listen button. */
    @Composable
    private fun Compact(latest: HistoryEntry?, art: Bitmap?, tint: Color, state: ListenState) {
        val context = androidx.glance.LocalContext.current
        Row(
            GlanceModifier.fillMaxSize().cornerRadius(24.dp).background(tint).padding(horizontal = 12.dp)
                .clickable(actionStartActivity(MainActivity.open(context))),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Cover(art, 44.dp)
            Spacer(GlanceModifier.width(12.dp))
            Column(GlanceModifier.defaultWeight()) {
                Text(
                    if (state.isBusy) statusOf(state) else latest?.title ?: "What's playing?",
                    maxLines = 1,
                    style = TextStyle(color = ColorProvider(if (state.isBusy) LIME else PAPER), fontSize = 15.sp, fontWeight = FontWeight.Bold),
                )
                Text(
                    if (state.isBusy) "Tap to stop" else latest?.artist ?: "Tap to listen",
                    maxLines = 1,
                    style = TextStyle(color = ColorProvider(MUTED), fontSize = 12.sp),
                )
            }
            Spacer(GlanceModifier.width(10.dp))
            RoundButton(state.isBusy)
        }
    }

    /** Header, the last song with its cover, and a full-width button. */
    @Composable
    private fun Medium(latest: HistoryEntry?, art: Bitmap?, tint: Color, state: ListenState) {
        val context = androidx.glance.LocalContext.current
        Column(
            GlanceModifier.fillMaxSize().cornerRadius(24.dp).background(tint).padding(14.dp)
                .clickable(actionStartActivity(MainActivity.open(context))),
        ) {
            Header(state)
            Spacer(GlanceModifier.height(12.dp))
            LastSong(latest, art)
            Spacer(GlanceModifier.defaultWeight())
            ListenButton(state.isBusy)
        }
    }

    /** The cover fills the card, like a now-playing screen. */
    @Composable
    private fun Large(latest: HistoryEntry, art: Bitmap, state: ListenState) {
        val context = androidx.glance.LocalContext.current
        Box(
            GlanceModifier.fillMaxSize().cornerRadius(24.dp).background(INK)
                .clickable(actionStartActivity(ResultActivity.intent(context, latest.toSong(), latest.heardMode, fellBack = false))),
        ) {
            Image(ImageProvider(art), contentDescription = null, contentScale = ContentScale.Crop, modifier = GlanceModifier.fillMaxSize())
            Image(ImageProvider(R.drawable.widget_scrim), contentDescription = null, contentScale = ContentScale.FillBounds, modifier = GlanceModifier.fillMaxSize())
            Column(GlanceModifier.fillMaxSize().padding(14.dp)) {
                Header(state)
                Spacer(GlanceModifier.defaultWeight())
                Text(
                    "LAST FOUND",
                    style = TextStyle(color = ColorProvider(PAPER.copy(alpha = 0.7f)), fontSize = 10.sp, fontWeight = FontWeight.Medium),
                )
                Spacer(GlanceModifier.height(2.dp))
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                    Column(GlanceModifier.defaultWeight()) {
                        Text(
                            latest.title, maxLines = 2,
                            style = TextStyle(color = ColorProvider(PAPER), fontSize = 20.sp, fontWeight = FontWeight.Bold),
                        )
                        Text(latest.artist, maxLines = 1, style = TextStyle(color = ColorProvider(PAPER.copy(alpha = 0.75f)), fontSize = 13.sp))
                    }
                    Spacer(GlanceModifier.width(10.dp))
                    RoundButton(state.isBusy)
                }
            }
        }
    }

    @Composable
    private fun Header(state: ListenState) {
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(GlanceModifier.size(8.dp).cornerRadius(2.dp).background(LIME)) {}
            Spacer(GlanceModifier.width(8.dp))
            Text("TuneTap", style = TextStyle(color = ColorProvider(PAPER), fontSize = 13.sp, fontWeight = FontWeight.Medium))
            Spacer(GlanceModifier.defaultWeight())
            if (state.isBusy) {
                Text(statusOf(state), style = TextStyle(color = ColorProvider(LIME), fontSize = 12.sp, fontWeight = FontWeight.Medium))
            }
        }
    }

    @Composable
    private fun Cover(art: Bitmap?, size: androidx.compose.ui.unit.Dp) {
        if (art != null) {
            Image(ImageProvider(art), contentDescription = null, contentScale = ContentScale.Crop, modifier = GlanceModifier.size(size).cornerRadius(12.dp))
        } else {
            Box(GlanceModifier.size(size).cornerRadius(12.dp).background(SURFACE), contentAlignment = Alignment.Center) {
                Image(
                    ImageProvider(R.drawable.ic_stat_listen), contentDescription = null,
                    colorFilter = ColorFilter.tint(ColorProvider(MUTED)), modifier = GlanceModifier.size(size / 2),
                )
            }
        }
    }

    @Composable
    private fun LastSong(latest: HistoryEntry?, art: Bitmap?) {
        val context = androidx.glance.LocalContext.current
        if (latest == null) {
            Text(
                "Tap Listen to find\nwhat's playing.",
                style = TextStyle(color = ColorProvider(MUTED), fontSize = 14.sp),
            )
            return
        }
        Row(
            GlanceModifier.fillMaxWidth().clickable(
                actionStartActivity(ResultActivity.intent(context, latest.toSong(), latest.heardMode, fellBack = false)),
            ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Cover(art, 52.dp)
            Spacer(GlanceModifier.width(12.dp))
            Column(GlanceModifier.defaultWeight()) {
                Text(
                    latest.title, maxLines = 1,
                    style = TextStyle(color = ColorProvider(PAPER), fontSize = 16.sp, fontWeight = FontWeight.Bold),
                )
                Text(latest.artist, maxLines = 1, style = TextStyle(color = ColorProvider(MUTED), fontSize = 13.sp))
            }
        }
    }

    @Composable
    private fun ListenButton(busy: Boolean) {
        val context = androidx.glance.LocalContext.current
        Box(
            GlanceModifier.fillMaxWidth().height(44.dp).cornerRadius(22.dp)
                .background(if (busy) SURFACE else LIME).clickable(listenAction(context, busy)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                if (busy) "Stop" else "Listen",
                style = TextStyle(color = ColorProvider(if (busy) PAPER else INK), fontSize = 15.sp, fontWeight = FontWeight.Bold),
            )
        }
    }

    /** Lime circle with the listen glyph; a dark one with a stop square while busy. */
    @Composable
    private fun RoundButton(busy: Boolean) {
        val context = androidx.glance.LocalContext.current
        Box(
            GlanceModifier.size(44.dp).cornerRadius(22.dp).background(if (busy) SURFACE else LIME)
                .clickable(listenAction(context, busy)),
            contentAlignment = Alignment.Center,
        ) {
            if (busy) {
                Box(GlanceModifier.size(12.dp).cornerRadius(3.dp).background(PAPER)) {}
            } else {
                Image(
                    ImageProvider(R.drawable.ic_stat_listen), contentDescription = "Listen",
                    colorFilter = ColorFilter.tint(ColorProvider(INK)), modifier = GlanceModifier.size(22.dp),
                )
            }
        }
    }

    private fun listenAction(context: Context, busy: Boolean) =
        if (busy) actionStartService(RecognitionService.stopIntent(context))
        else actionStartActivity(ListenActivity.intent(context))

    private fun statusOf(state: ListenState): String = when (state) {
        is ListenState.Listening -> "Listening · ${state.source.label()}"
        is ListenState.Identifying -> "Matching…"
        else -> ""
    }

    private suspend fun loadArt(context: Context, url: String): Bitmap? = runCatching {
        // Big enough to fill the large layout without looking soft.
        val request = ImageRequest.Builder(context).data(url).size(480).allowHardware(false).build()
        SingletonImageLoader.get(context).execute(request).image?.toBitmap()
    }.getOrNull()

    companion object {
        private val COMPACT = DpSize(180.dp, 72.dp)
        private val WIDE = DpSize(250.dp, 140.dp)
        private val LARGE = DpSize(250.dp, 220.dp)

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
