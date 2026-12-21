package org.tunetap.integrations.linkedapps

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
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

    /** An app the user linked themselves, opened the best way it supports. */
    data class CustomApp(
        override val packageName: String,
        override val label: String,
        val style: OpenStyle,
    ) : OpenTarget {
        override val id = "$CUSTOM_PREFIX$packageName"
    }

    companion object {
        const val ID_BITCHORD = "bitchord"
        const val CUSTOM_PREFIX = "custom:"
    }
}

/** How a linked app can take a song, best first. */
enum class OpenStyle {
    /** Plays the best match straight away (play-from-search). */
    PLAY,
    /** Opens the app's own search with the song filled in. */
    SEARCH,
    /** Just opens the app; the title goes on the clipboard to paste. */
    LAUNCH,
}

/** An installed app the user can link, for the picker. */
data class InstalledApp(val packageName: String, val label: String, val isMusic: Boolean)

enum class LinkKind(val label: String, val packageName: String) {
    YOUTUBE_MUSIC("YouTube Music", "com.google.android.apps.youtube.music"),
    SPOTIFY("Spotify", "com.spotify.music"),
    YOUTUBE("YouTube", "com.google.android.youtube"),
}

/** Finds what's installed, once per call; cheap enough to run when a screen opens. */
@Singleton
class LinkedApps @Inject constructor(@ApplicationContext private val context: Context) {
    private val pm: PackageManager = context.packageManager

    /** Built-in targets, other music apps, then the apps the user linked ([linked] package names). */
    fun targets(linked: Set<String> = emptySet()): List<OpenTarget> {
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
        val shown = known + others.map { it.packageName }
        val custom = linked.filter { it !in shown }.mapNotNull(::custom).sortedBy { it.label.lowercase() }
        return listOf(OpenTarget.BitChordApp(bitchord)) + links + others + custom
    }

    /** A linked app as a target, or null if it was uninstalled. */
    fun custom(pkg: String): OpenTarget.CustomApp? =
        if (isInstalled(pkg)) OpenTarget.CustomApp(pkg, appLabel(pkg), styleOf(pkg)) else null

    fun styleOf(pkg: String): OpenStyle = when {
        resolves(Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).setPackage(pkg)) -> OpenStyle.PLAY
        resolves(Intent(Intent.ACTION_SEARCH).setPackage(pkg)) -> OpenStyle.SEARCH
        else -> OpenStyle.LAUNCH
    }

    /** Every app with a launcher icon, music apps first, for "Link another app". */
    fun installedApps(): List<InstalledApp> {
        // Not "answers play-from-search": audiobook apps like Play Books do that too.
        val musicCategory = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MUSIC), 0)
            .map { it.activityInfo.packageName }.toSet()
        return pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .map { it.activityInfo }
            .distinctBy { it.packageName }
            .filter { it.packageName != context.packageName }
            .map { info ->
                val isMusic = info.packageName in musicCategory ||
                    info.applicationInfo.category == ApplicationInfo.CATEGORY_AUDIO
                InstalledApp(info.packageName, appLabel(info.packageName), isMusic)
            }
            .sortedWith(compareBy<InstalledApp> { !it.isMusic }.thenBy { it.label.lowercase() })
    }

    private fun resolves(intent: Intent): Boolean = pm.queryIntentActivities(intent, 0).isNotEmpty()

    /** The saved default if it still exists, else BitChord, else YouTube Music. */
    fun resolveDefault(savedId: String?, targets: List<OpenTarget> = targets()): OpenTarget =
        targets.firstOrNull { it.id == savedId && it.available }
            ?: savedId?.takeIf { it.startsWith(OpenTarget.CUSTOM_PREFIX) }
                ?.let { custom(it.removePrefix(OpenTarget.CUSTOM_PREFIX)) }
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
