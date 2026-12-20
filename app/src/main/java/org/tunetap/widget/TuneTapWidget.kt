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
import androidx.glance.Image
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

    override val sizeMode = SizeMode.Responsive(setOf(COMPACT, WIDE))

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
        provideContent {
            val latest by deps.history().latest.collectAsState(first)
            val state by deps.session().state.collectAsState()
            Content(latest, if (latest?.artworkUrl == first?.artworkUrl) art else null, state)
        }
    }

    @Composable
    private fun Content(latest: HistoryEntry?, art: Bitmap?, state: ListenState) {
        val context = androidx.glance.LocalContext.current
        val wide = LocalSize.current.height >= WIDE.height
        val busy = state.isBusy
        Column(
            GlanceModifier.fillMaxSize().cornerRadius(24.dp).background(INK).padding(14.dp)
                .clickable(actionStartActivity(MainActivity.open(context))),
        ) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(GlanceModifier.size(8.dp).cornerRadius(2.dp).background(LIME)) {}
                Spacer(GlanceModifier.width(8.dp))
                Text("TuneTap", style = TextStyle(color = ColorProvider(PAPER), fontSize = 13.sp, fontWeight = FontWeight.Medium))
                Spacer(GlanceModifier.defaultWeight())
                if (busy) {
                    Text(statusOf(state), style = TextStyle(color = ColorProvider(LIME), fontSize = 12.sp, fontWeight = FontWeight.Medium))
                }
            }
            if (wide) {
                Spacer(GlanceModifier.height(10.dp))
                LastSong(latest, art)
            }
            Spacer(GlanceModifier.defaultWeight())
            ListenButton(busy)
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
            if (art != null) {
                Image(ImageProvider(art), contentDescription = null, modifier = GlanceModifier.size(48.dp).cornerRadius(10.dp))
            } else {
                Box(GlanceModifier.size(48.dp).cornerRadius(10.dp).background(SURFACE)) {}
            }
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
        val action = if (busy) actionStartService(RecognitionService.stopIntent(context))
        else actionStartActivity(ListenActivity.intent(context))
        Box(
            GlanceModifier.fillMaxWidth().height(44.dp).cornerRadius(22.dp)
                .background(if (busy) SURFACE else LIME).clickable(action),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                if (busy) "Stop" else "Listen",
                style = TextStyle(color = ColorProvider(if (busy) PAPER else INK), fontSize = 15.sp, fontWeight = FontWeight.Bold),
            )
        }
    }

    private fun statusOf(state: ListenState): String = when (state) {
        is ListenState.Listening -> "Listening · ${state.source.label()}"
        is ListenState.Identifying -> "Matching…"
        else -> ""
    }

    private suspend fun loadArt(context: Context, url: String): Bitmap? = runCatching {
        val request = ImageRequest.Builder(context).data(url).size(144).allowHardware(false).build()
        SingletonImageLoader.get(context).execute(request).image?.toBitmap()
    }.getOrNull()

    companion object {
        private val COMPACT = DpSize(180.dp, 72.dp)
        private val WIDE = DpSize(250.dp, 140.dp)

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
