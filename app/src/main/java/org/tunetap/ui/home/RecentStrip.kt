package org.tunetap.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.tunetap.data.history.HistoryEntry
import org.tunetap.ui.history.dayLabel
import org.tunetap.ui.result.Artwork
import org.tunetap.ui.theme.TuneTap

/**
 * The idle screen's top: the last few songs as a row of covers, like a shelf.
 * Runs to the screen edge so it reads as scrollable.
 */
@Composable
fun RecentStrip(
    entries: List<HistoryEntry>,
    onOpen: (HistoryEntry) -> Unit,
    onSeeAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = TuneTap.colors
    val t = TuneTap.type
    val now = System.currentTimeMillis()
    Column(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("RECENTLY FOUND", style = t.eyebrow, color = c.textMuted)
            Spacer(Modifier.weight(1f))
            Text(
                "See all",
                style = t.small,
                color = c.text,
                modifier = Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onSeeAll)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
        Spacer(Modifier.height(12.dp))
        LazyRow(
            // Bleed past the screen's side padding.
            modifier = Modifier.fillMaxWidth().layoutBleed(24.dp),
            contentPadding = PaddingValues(horizontal = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            items(entries, key = { it.id }) { e ->
                Column(
                    Modifier
                        .width(112.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onOpen(e) }
                        .padding(bottom = 6.dp)
                        .semantics { contentDescription = "${e.title} by ${e.artist}" },
                ) {
                    Artwork(e.artworkUrl, Modifier.size(112.dp))
                    Spacer(Modifier.height(10.dp))
                    Text(e.title, style = t.small, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 2.dp))
                    Text(modifier = Modifier.padding(horizontal = 2.dp), text =
                        "${e.artist} · ${dayLabel(e.matchedAt, now).lowercase()}",
                        style = t.small, color = c.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** Widens the layout by [bleed] on both sides, cancelling the parent's padding. */
private fun Modifier.layoutBleed(bleed: androidx.compose.ui.unit.Dp) = this.then(
    Modifier.layout { measurable, constraints ->
        val extra = bleed.roundToPx() * 2
        val placeable = measurable.measure(constraints.copy(maxWidth = constraints.maxWidth + extra, minWidth = constraints.minWidth + extra))
        layout(constraints.maxWidth, placeable.height) { placeable.place(-extra / 2, 0) }
    },
)
