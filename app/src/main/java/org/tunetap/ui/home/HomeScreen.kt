package org.tunetap.ui.home

import android.Manifest
import android.app.Activity
import android.app.StatusBarManager
import android.content.ComponentName
import android.graphics.drawable.Icon
import org.tunetap.R
import org.tunetap.access.PhoneAudioAccess
import org.tunetap.service.RecognitionTileService
import android.content.Context
import android.content.Intent
import android.os.Build
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.IconButton
import org.tunetap.integrations.linkedapps.OpenResult
import org.tunetap.ui.result.OpenViewModel
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import org.tunetap.data.history.HistoryEntry
import org.tunetap.ui.result.artGlow
import org.tunetap.ui.result.rememberArtTint
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.tunetap.recognition.ListenMode
import org.tunetap.recognition.Provider
import org.tunetap.recognition.RecognitionError
import org.tunetap.recognition.Song
import org.tunetap.service.RecognitionService
import org.tunetap.session.ListenState
import org.tunetap.ui.result.Artwork
import org.tunetap.ui.result.ResultSheet
import org.tunetap.ui.theme.TuneTap


@Composable
fun HomeRoute(
    onOpenSettings: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenPhoneAudio: () -> Unit,
    vm: HomeViewModel = hiltViewModel(),
    open: OpenViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val state by vm.state.collectAsStateWithLifecycle()
    val levels by vm.levels.collectAsStateWithLifecycle()
    val mode by vm.mode.collectAsStateWithLifecycle()
    val provider by vm.provider.collectAsStateWithLifecycle()
    val modes by vm.modes.collectAsStateWithLifecycle()
    val promptSkipped by vm.promptSkipped.collectAsStateWithLifecycle()
    val consentExplained by vm.consentExplained.collectAsStateWithLifecycle()
    val outputMix by vm.outputMix.collectAsStateWithLifecycle()
    var showConsentNote by rememberSaveable { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        vm.refreshAccess()
        onPauseOrDispose { }
    }
    val sheetOpen by vm.sheetOpen.collectAsStateWithLifecycle()
    val recent by vm.recent.collectAsStateWithLifecycle()
    var openEntry by remember { mutableStateOf<HistoryEntry?>(null) }
    val tileAdded by vm.tileAdded.collectAsStateWithLifecycle()

    // A new match: open the default app straight away if asked to, else show the sheet.
    LaunchedEffect(vm) {
        vm.newMatches.collect { found ->
            val opened = open.autoOpen.value &&
                open.openDefault(context, found.song).let { it == OpenResult.Opened || it == OpenResult.OpenedWithCopy }
            if (!opened) vm.openSheet()
        }
    }

    var askedForMic by rememberSaveable { mutableStateOf(false) }
    val activity = context as? Activity
    val micPermanentlyDenied = askedForMic &&
        activity?.shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO) == false

    // Step 3: Android's screen-share consent, needed fresh for every phone-audio listen.
    val consentLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            RecognitionService.start(context, mode, result.resultCode, result.data)
        } else {
            vm.report(RecognitionError.ProjectionDenied)
        }
    }
    // Step 2: start the service directly, or via consent for phone audio.
    fun begin() {
        if (vm.isBusy) return
        when {
            !mode.needsProjection -> RecognitionService.start(context, mode)
            // Experimental output mix: no consent token needed at all.
            vm.phoneRoute() == PhoneAudioAccess.Route.OUTPUT_MIX -> RecognitionService.start(context, mode)
            // First time: say why Android is about to talk about the screen.
            !promptSkipped && !consentExplained -> showConsentNote = true
            else -> consentLauncher.launch(RecognitionService.consentIntent(context))
        }
    }
    // Step 1: the mic (playback capture needs it too) and, once, notifications.
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        askedForMic = true
        if (grants[Manifest.permission.RECORD_AUDIO] == true) begin()
        else vm.report(RecognitionError.MicPermissionDenied)
    }
    fun listen() {
        val needed = buildList {
            if (!context.has(Manifest.permission.RECORD_AUDIO)) add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !context.has(Manifest.permission.POST_NOTIFICATIONS)) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (!context.has(Manifest.permission.RECORD_AUDIO)) permissionLauncher.launch(needed.toTypedArray())
        else begin()
    }

    HomeScreen(
        state = state,
        levels = levels,
        mode = mode,
        modes = modes,
        promptSkipped = promptSkipped || outputMix,
        provider = provider,
        showAddTile = !tileAdded && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
        onAddTile = { requestAddTile(context, vm::markTileAdded) },
        onOpenSettings = onOpenSettings,
        onOpenHistory = onOpenHistory,
        micPermanentlyDenied = micPermanentlyDenied,
        onMode = vm::setMode,
        onListen = ::listen,
        onStop = vm::cancel,
        onAction = { action ->
            when (action) {
                StateAction.TRY_AGAIN, StateAction.ALLOW_MIC -> listen()
                StateAction.USE_AUTO -> vm.setMode(ListenMode.AUTO)
                StateAction.OPEN_APP_SETTINGS -> context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                )
            }
        },
        onOpenResult = vm::openSheet,
        recent = recent,
        onOpenRecent = { openEntry = it },
    )

    openEntry?.let { e ->
        ResultSheet(e.toSong(), e.heardMode, fellBack = false, heardAt = e.matchedAt, onDismiss = { openEntry = null })
    }

    if (showConsentNote) {
        ConsentNoteSheet(
            onContinue = {
                showConsentNote = false
                vm.markConsentExplained()
                consentLauncher.launch(RecognitionService.consentIntent(context))
            },
            onSkipForGood = {
                showConsentNote = false
                vm.markConsentExplained()
                onOpenPhoneAudio()
            },
            onDismiss = { showConsentNote = false },
        )
    }

    val found = state as? ListenState.Found
    if (found != null && sheetOpen) {
        ResultSheet(found.song, found.heardVia, found.fellBack, onDismiss = vm::closeSheet)
    }
}

/** Android 13+: the system's own "Add tile to Quick Settings?" prompt. */
private fun requestAddTile(context: Context, onAdded: () -> Unit) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    context.getSystemService(StatusBarManager::class.java).requestAddTileService(
        ComponentName(context, RecognitionTileService::class.java),
        context.getString(R.string.tile_label),
        Icon.createWithResource(context, R.drawable.ic_stat_listen),
        context.mainExecutor,
    ) { result ->
        if (result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ||
            result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED
        ) onAdded()
    }
}

private fun Context.has(permission: String) =
    ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

@Composable
fun HomeScreen(
    state: ListenState,
    levels: List<Float>,
    mode: ListenMode,
    modes: List<ListenMode>,
    promptSkipped: Boolean,
    provider: Provider?,
    showAddTile: Boolean,
    onAddTile: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenHistory: () -> Unit,
    micPermanentlyDenied: Boolean,
    onMode: (ListenMode) -> Unit,
    onListen: () -> Unit,
    onStop: () -> Unit,
    onAction: (StateAction) -> Unit,
    onOpenResult: () -> Unit,
    recent: List<HistoryEntry> = emptyList(),
    onOpenRecent: (HistoryEntry) -> Unit = {},
) {
    val c = TuneTap.colors
    val haptics = LocalHapticFeedback.current
    val found = state as? ListenState.Found
    val tint = rememberArtTint(found?.song?.artworkUrl)
    val showRecent = recent.isNotEmpty() && (state is ListenState.Idle || state is ListenState.Failed)
    val busy = state is ListenState.Listening || state is ListenState.Identifying

    LaunchedEffect(state::class) {
        when (state) {
            is ListenState.Found -> haptics.performHapticFeedback(HapticFeedbackType.Confirm)
            is ListenState.Failed -> haptics.performHapticFeedback(HapticFeedbackType.Reject)
            else -> Unit
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(c.background)
            .artGlow(tint, strength = 0.8f)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 24.dp),
    ) {
        TopBar(provider, showAddTile, onAddTile, onOpenSettings, onOpenHistory)
        AnimatedVisibility(showRecent, enter = fadeIn(tween(300)), exit = fadeOut(tween(150))) {
            RecentStrip(recent, onOpen = onOpenRecent, onSeeAll = onOpenHistory, modifier = Modifier.padding(top = 20.dp))
        }
        Spacer(Modifier.weight(1f))

        Headline(state, mode, provider, micPermanentlyDenied, promptSkipped, onAction, onOpenResult)

        Spacer(Modifier.height(32.dp))
        LevelMeter(
            levels = levels,
            phase = when (state) {
                is ListenState.Listening -> MeterPhase.Live
                is ListenState.Identifying -> MeterPhase.Working
                else -> MeterPhase.Idle
            },
            active = c.signalInk,
            rest = c.line,
            modifier = Modifier.fillMaxWidth().height(84.dp),
        )
        Spacer(Modifier.height(20.dp))
        ModeSwitch(modes, mode, enabled = !busy, onSelect = onMode)
        Spacer(Modifier.height(14.dp))
        ListenButton(
            state = state,
            onListen = {
                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                onListen()
            },
            onStop = onStop,
        )
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun TopBar(
    provider: Provider?,
    showAddTile: Boolean,
    onAddTile: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenHistory: () -> Unit,
) {
    val c = TuneTap.colors
    Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(c.signalInk))
        Spacer(Modifier.width(10.dp))
        Text("TuneTap", style = TuneTap.type.bodyStrong, color = c.text)
        Spacer(Modifier.weight(1f))
        if (showAddTile) {
            // Quiet on purpose: Listen is the only lime thing on this screen.
            Text(
                "+ Add tile",
                style = TuneTap.type.small,
                color = c.text,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(c.surfaceRaised)
                    .clickable(onClick = onAddTile)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
        // The provider lives in Settings; it only earns a spot here when none works.
        if (provider == null) {
            Spacer(Modifier.width(12.dp))
            Text("NO KEY", style = TuneTap.type.eyebrow, color = c.alert)
        }
        IconButton(onClick = onOpenHistory, modifier = Modifier.padding(start = 4.dp)) {
            Icon(Icons.Rounded.History, contentDescription = "History", tint = c.text)
        }
        IconButton(onClick = onOpenSettings) {
            Icon(Icons.Rounded.Tune, contentDescription = "Settings", tint = c.text)
        }
    }
}

/** Stable key per screen state, so the headline animates on meaning, not on every tick. */
private fun ListenState.key(mode: ListenMode): String = when (this) {
    ListenState.Idle -> "idle-$mode"
    // Auto is one listen even when it switches source, so it keeps one key.
    is ListenState.Listening -> if (this.mode == ListenMode.AUTO) "listening-auto" else "listening-$source"
    is ListenState.Identifying -> "identifying"
    is ListenState.Found -> "found"
    is ListenState.Failed -> "failed-${error::class.simpleName}"
}

@Composable
private fun Headline(
    state: ListenState,
    mode: ListenMode,
    provider: Provider?,
    micPermanentlyDenied: Boolean,
    promptSkipped: Boolean,
    onAction: (StateAction) -> Unit,
    onOpenResult: () -> Unit,
) {
    val c = TuneTap.colors
    val t = TuneTap.type
    AnimatedContent(
        targetState = state,
        contentKey = { it.key(mode) },
        transitionSpec = {
            (fadeIn(tween(220, delayMillis = 60)) + slideInVertically(tween(320)) { it / 6 }) togetherWith
                fadeOut(tween(120))
        },
        label = "headline",
    ) { s ->
        val copy = copyFor(s, mode, provider, micPermanentlyDenied, promptSkipped)
        Column(Modifier.fillMaxWidth()) {
            val isError = s is ListenState.Failed && s.error !is RecognitionError.NothingFound
            Text(copy.eyebrow, style = t.eyebrow, color = if (isError) c.alert else c.textMuted)
            Spacer(Modifier.height(14.dp))
            if (s is ListenState.Listening) {
                Countdown(s)
            } else {
                Text(copy.headline, style = t.headline, color = c.text)
            }
            if (s is ListenState.Found) {
                Spacer(Modifier.height(20.dp))
                LastMatch(s.song, onOpenResult)
            }
            copy.body?.let {
                Spacer(Modifier.height(14.dp))
                Text(it, style = t.body, color = c.textMuted)
            }
            if (copy.action != null && copy.actionLabel != null) {
                Spacer(Modifier.height(16.dp))
                Text(
                    copy.actionLabel,
                    style = t.bodyStrong.copy(textDecoration = TextDecoration.Underline),
                    color = c.text,
                    modifier = Modifier.clip(RoundedCornerShape(6.dp))
                        .clickable { onAction(copy.action) }
                        .padding(vertical = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun Countdown(s: ListenState.Listening) {
    val left = ((s.totalMs - s.elapsedMs + 999) / 1000).toInt()
    Row(verticalAlignment = Alignment.Bottom) {
        AnimatedContent(
            targetState = left,
            transitionSpec = {
                (slideInVertically(tween(220)) { it / 3 } + fadeIn(tween(160))) togetherWith
                    (slideOutVertically(tween(220)) { -it / 3 } + fadeOut(tween(120)))
            },
            label = "count",
        ) { n ->
            Text(n.toString().padStart(2, '0'), style = TuneTap.type.numeral, color = TuneTap.colors.text)
        }
        Text(
            "sec",
            style = TuneTap.type.bodyStrong,
            color = TuneTap.colors.textMuted,
            modifier = Modifier.padding(start = 8.dp, bottom = 22.dp),
        )
    }
}

@Composable
private fun LastMatch(song: Song, onOpen: () -> Unit) {
    val c = TuneTap.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(c.surface)
            .clickable(onClick = onOpen)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Artwork(song.artworkUrl, Modifier.size(56.dp))
        Column(Modifier.weight(1f)) {
            Text(song.title, style = TuneTap.type.bodyStrong, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(song.artist, style = TuneTap.type.small, color = c.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = "Open result", tint = c.textMuted)
    }
}
