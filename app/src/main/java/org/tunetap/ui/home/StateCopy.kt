package org.tunetap.ui.home

import org.tunetap.recognition.ListenMode
import org.tunetap.recognition.Provider
import org.tunetap.recognition.RecognitionError
import org.tunetap.session.ListenState

enum class StateAction { TRY_AGAIN, ALLOW_MIC, OPEN_APP_SETTINGS, USE_AUTO }

/** What the headline area says for a given state. Words are UI too. */
data class StateCopy(
    val eyebrow: String,
    val headline: String,
    val body: String?,
    val action: StateAction? = null,
    val actionLabel: String? = null,
)

fun ListenMode.label(): String = when (this) {
    ListenMode.AUTO -> "Auto"
    ListenMode.PHONE_AUDIO -> "Phone audio"
    ListenMode.AROUND_ME -> "Around me"
    ListenMode.HUM -> "Hum"
}

fun copyFor(
    state: ListenState,
    mode: ListenMode,
    provider: Provider?,
    micPermanentlyDenied: Boolean,
    promptSkipped: Boolean = false,
): StateCopy {
    val via = provider?.label ?: "the recogniser"
    return when (state) {
        ListenState.Idle -> idleCopy(mode, promptSkipped)
        is ListenState.Listening -> StateCopy(
            eyebrow = when {
                state.mode == ListenMode.AUTO && state.source == ListenMode.AROUND_ME -> "AUTO · AROUND YOU"
                state.mode == ListenMode.AUTO -> "AUTO · THIS PHONE"
                else -> "LISTENING · ${state.source.label().uppercase()}"
            },
            headline = "",
            body = when {
                state.fellBack -> "TuneTap couldn't hear this phone directly, so it's listening around you."
                state.mode == ListenMode.AUTO -> "Checking this phone first. If it's quiet, TuneTap listens around you instead."
                state.source == ListenMode.PHONE_AUDIO -> "Hearing this phone's sound directly. Keep it playing; volume and earphones don't matter."
                state.source == ListenMode.HUM -> "Keep going. The chorus usually works best."
                else -> "Keep the phone close to the sound."
            },
        )
        is ListenState.Identifying -> StateCopy(
            eyebrow = "MATCHING",
            headline = "One\nsec…",
            body = "Sending the clip to $via. It's deleted straight after.",
        )
        is ListenState.Found -> StateCopy(
            eyebrow = "LAST MATCH",
            headline = "Got\nit.",
            body = if (state.fellBack) "This one came through the mic." else null,
        )
        is ListenState.Failed -> errorCopy(state.error, micPermanentlyDenied)
    }
}

private const val CONSENT_NOTE = "Android asks to share your screen; only the sound is used."

private fun idleCopy(mode: ListenMode, promptSkipped: Boolean): StateCopy {
    val consent = if (promptSkipped) "" else " $CONSENT_NOTE"
    return idleCopyFor(mode, consent)
}

private fun idleCopyFor(mode: ListenMode, consent: String) = when (mode) {
    ListenMode.AUTO -> StateCopy(
        eyebrow = "AUTO · UP TO 10 S",
        headline = "What's\nplaying?",
        body = "Hears this phone first, earphones in or not, and switches to the mic when there's nothing to hear.$consent",
    )
    ListenMode.HUM -> StateCopy(
        eyebrow = "HUM OR SING · UP TO 12 S",
        headline = "Hum\nit.",
        body = "Hum, sing or whistle the melody. Humming matches are rougher than recordings, so give it a full line.",
    )
    ListenMode.PHONE_AUDIO -> StateCopy(
        eyebrow = "PHONE AUDIO · UP TO 10 S",
        headline = "What's\nplaying?",
        body = "Hears what's playing on this phone, earphones in or not.$consent",
    )
    ListenMode.AROUND_ME -> StateCopy(
        eyebrow = "AROUND ME · UP TO 10 S",
        headline = "What's\nplaying?",
        body = "Hold the phone near the speaker. Ten seconds is usually plenty.",
    )
}

private fun errorCopy(e: RecognitionError, micPermanentlyDenied: Boolean): StateCopy = when (e) {
    RecognitionError.NothingFound -> StateCopy(
        "NO MATCH", "Not this\ntime.",
        "Couldn't place it. Try a louder part, like the chorus, or move closer to the speaker.",
        StateAction.TRY_AGAIN, "Try again",
    )
    RecognitionError.TooQuiet -> StateCopy(
        "TOO QUIET", "Didn't hear\nmuch.",
        "The clip was nearly silent. Check the mic isn't covered or being used by another app.",
        StateAction.TRY_AGAIN, "Try again",
    )
    RecognitionError.SavedOffline -> StateCopy(
        "OFFLINE", "Saved for\nlater.",
        "No connection right now. TuneTap kept the song's fingerprint, not the audio, and will identify it when you're back online.",
    )
    RecognitionError.NoInternet -> StateCopy(
        "OFFLINE", "No\nconnection.",
        "Matching needs the internet. Nothing was sent.",
        StateAction.TRY_AGAIN, "Try again",
    )
    RecognitionError.MicPermissionDenied -> StateCopy(
        "MICROPHONE", "Mic is\noff.",
        "TuneTap needs the microphone to hear the song. Audio is only held until it's matched, then deleted.",
        if (micPermanentlyDenied) StateAction.OPEN_APP_SETTINGS else StateAction.ALLOW_MIC,
        if (micPermanentlyDenied) "Open settings" else "Allow microphone",
    )
    RecognitionError.MicUnavailable -> StateCopy(
        "MICROPHONE", "Mic is\nbusy.",
        "Another app is holding the microphone. Close it and try again.",
        StateAction.TRY_AGAIN, "Try again",
    )
    RecognitionError.CaptureBlocked -> StateCopy(
        "PHONE AUDIO", "Nothing came\nthrough.",
        "Either nothing was playing, or that app doesn't let others capture its sound. Auto switches to the mic when this happens.",
        StateAction.USE_AUTO, "Use Auto",
    )
    RecognitionError.SpeakerUnheard -> StateCopy(
        "PHONE AUDIO", "Playing on\nthe speaker.",
        "Music on this phone's speaker can't be heard without screen sharing. Auto listens through the mic instead, which hears the speaker fine.",
        StateAction.USE_AUTO, "Use Auto",
    )
    RecognitionError.ProjectionDenied -> StateCopy(
        "PHONE AUDIO", "Sharing was\ncancelled.",
        "Android needs you to tap Start on its screen-share prompt for TuneTap to hear this phone. Only the sound is used.",
        StateAction.TRY_AGAIN, "Try again",
    )
    is RecognitionError.NotConfigured -> StateCopy(
        "SETUP", "No key\nyet.",
        "${e.provider.label} needs a key. Add it to local.properties and rebuild, or pick another provider in Settings.",
    )
    is RecognitionError.InvalidKeys -> StateCopy(
        "SETUP", "Key\nrejected.",
        when (e.provider) {
            Provider.ACRCLOUD -> "ACRCloud didn't accept the key. Check ACR_HOST, the access key and the secret in local.properties."
            Provider.AUDD -> "AudD didn't accept the API token in local.properties."
            Provider.SHAZAM -> "Shazam turned the request down. Pick another provider in Settings."
        },
    )
    is RecognitionError.QuotaExceeded -> StateCopy(
        "LIMIT REACHED", "Out of\nlookups.",
        when (e.provider) {
            Provider.SHAZAM -> "Shazam is limiting requests from this network for now. Try again in a while, or pick another provider in Settings."
            Provider.AUDD -> "AudD's lookups are used up. The free test key allows 10 a day; add your own token for more."
            Provider.ACRCLOUD -> "ACRCloud says this key has used up its requests. Check your plan, or pick another provider in Settings."
        },
    )
    is RecognitionError.Server -> StateCopy(
        "ERROR", "Something\nbroke.",
        "${e.provider.label}: ${e.detail}",
        StateAction.TRY_AGAIN, "Try again",
    )
}
