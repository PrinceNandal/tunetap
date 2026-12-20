package org.tunetap.integrations.linkedapps

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.provider.MediaStore
import dagger.hilt.android.qualifiers.ApplicationContext
import org.tunetap.integrations.bitchord.BitChord
import javax.inject.Inject
import javax.inject.Singleton

/** Where a result can be opened. [id] is what the "default app" setting stores. */
sealed interface OpenTarget {
    val id: String
    val label: String
    /** Installed package backing this target, if any (for its icon and for setPackage). */
    val packageName: String?

    data class BitChordApp(override val packageName: String?) : OpenTarget {
        override val id = ID_BITCHORD
        override val label = "BitChord"
        val installed get() = packageName != null
    }

    /** Opened with a link; the app handles it if installed, the browser otherwise. */
    data class Link(val kind: LinkKind, override val packageName: String?) : OpenTarget {
        override val id = "link:${kind.name}"
        override val label = kind.label
    }

    /** Any other music app that takes a play-from-search request. */
    data class SearchApp(override val packageName: String, override val label: String) : OpenTarget {
        override val id = "app:$packageName"
    }

    companion object {
        const val ID_BITCHORD = "bitchord"
    }
}

enum class LinkKind(val label: String, val packageName: String) {
    YOUTUBE_MUSIC("YouTube Music", "com.google.android.apps.youtube.music"),
    SPOTIFY("Spotify", "com.spotify.music"),
    YOUTUBE("YouTube", "com.google.android.youtube"),
}

/** Finds what's installed, once per call; cheap enough to run when a screen opens. */
@Singleton
class LinkedApps @Inject constructor(@ApplicationContext private val context: Context) {
    private val pm: PackageManager = context.packageManager

    fun targets(): List<OpenTarget> {
        val bitchord = BitChord.PACKAGES.firstOrNull(::isInstalled)
        val links = LinkKind.entries.map { OpenTarget.Link(it, it.packageName.takeIf(::isInstalled)) }
        val known = BitChord.PACKAGES + LinkKind.entries.map { it.packageName } + context.packageName
        // Play-from-search handlers that also call themselves music apps (filters out
        // audiobook and video apps that answer the same intent).
        val music = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MUSIC), 0)
            .map { it.activityInfo.packageName }.toSet()
        val others = pm.queryIntentActivities(Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH), 0)
            .map { it.activityInfo.packageName }
            .filter { it in music && it !in known }
            .distinct()
            .map { OpenTarget.SearchApp(it, appLabel(it)) }
        return listOf(OpenTarget.BitChordApp(bitchord)) + links + others
    }

    /** The saved default if it still exists, else BitChord, else YouTube Music. */
    fun resolveDefault(savedId: String?, targets: List<OpenTarget> = targets()): OpenTarget =
        targets.firstOrNull { it.id == savedId && it.available }
            ?: targets.firstOrNull { it is OpenTarget.BitChordApp && it.installed }
            ?: targets.first { it is OpenTarget.Link && it.kind == LinkKind.YOUTUBE_MUSIC }

    fun icon(target: OpenTarget): Drawable? =
        target.packageName?.let { runCatching { pm.getApplicationIcon(it) }.getOrNull() }

    private fun appLabel(pkg: String): String =
        runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)

    private fun isInstalled(pkg: String): Boolean =
        runCatching { pm.getPackageInfo(pkg, 0) }.isSuccess
}

/** A target that can open something right now (links always can, via the browser). */
val OpenTarget.available: Boolean
    get() = this !is OpenTarget.BitChordApp || installed
