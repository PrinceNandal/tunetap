# TuneTap

Find out what song is playing on your Android phone. TuneTap can listen in three ways:

- **Phone audio:** the sound playing on the phone itself, such as Instagram Reels or YouTube, even with earphones in.
- **Around me:** a song playing nearby, through the microphone.
- **Hum:** a melody you hum or sing (needs ACRCloud keys).

It starts from a Quick Settings tile and opens the result straight in your music app. [BitChord](https://github.com/kushagrasinghx/BitChord) is the default.

> **Status:** stages 1–4 of 7 are built: keyless recognition through Shazam (with AudD and ACRCloud as options), mic, humming and phone-audio listening, Auto fallback to the mic, the Quick Settings tile, and opening results in BitChord or another linked app. Progress is tracked in the [project board and issues](../../issues).

## Setup

1. Install Android Studio and the Android SDK 36.
2. Clone this repo and open it in Android Studio.
3. Optional: add recognition keys (see below) to `local.properties` in the project root. Android Studio creates this file and git ignores it. Copy the key names from [`local.properties.example`](local.properties.example). TuneTap works without any keys.

4. Run the `app` configuration on your phone, or from a terminal:

   ```sh
   ./gradlew :app:installDebug
   adb shell am start -n org.tunetap/.ui.MainActivity
   ```

The keys go into `BuildConfig` when you build. They are never written into the source code or committed.

## Recognition providers

Pick one under **Settings → Identify with**. If the chosen provider is down, rate-limited or rejects its key, TuneTap tries the next one.

| Provider | Key | Limit | Humming |
|---|---|---|---|
| **Shazam** (default) | none | none set, but Shazam may rate-limit | no |
| **AudD** | optional | 10 a day with the public test key, 300 with a free account | no |
| **ACRCloud** | required | 14-day free trial, then paid | yes |

### Shazam (unofficial)

TuneTap makes a Shazam fingerprint on the phone and sends it to the same endpoint Shazam's Android app uses. The fingerprint code is ported from [SongRec](https://github.com/marin-m/SongRec) (GPL-3.0). Only the fingerprint is sent, never the audio. This is not an official API: Shazam doesn't offer one for Android without a paid Apple Developer account, it may break without warning, and using it may go against Shazam's terms. SongRec's README also notes that software patents may apply in some countries.

### AudD

Works out of the box with AudD's public `test` key, which allows 10 lookups a day. For more, sign up at [dashboard.audd.io](https://dashboard.audd.io) and put your token in `AUDD_API_TOKEN`; the first 300 requests are free.

### ACRCloud (needed for Hum)

1. Sign up at [console.acrcloud.com](https://console.acrcloud.com). New accounts get a **14-day free trial**. After that it's a paid plan.
2. Go to **Audio & Video Recognition → Projects → Create project**.
3. Pick the audio source **Recorded audio** and attach the **ACRCloud Music** bucket. If the console offers a humming bucket or humming option, turn it on as well.
4. Open the project and copy its **Host**, **Access Key** and **Access Secret** into `ACR_HOST`, `ACR_ACCESS_KEY` and `ACR_ACCESS_SECRET`.

With ACRCloud keys set, the Hum tab appears. Hum always uses ACRCloud, whichever provider is picked, and can be hidden under **Settings → Hum mode**.

## Opening results in your music app

The result sheet has a big **Open in BitChord** button. Choose a different default under **Settings → Open results in**. The list includes any installed music app that supports Android's "play from search" request, plus YouTube Music, Spotify and YouTube links (these open in a browser if the app isn't installed).

- **BitChord:** if the recogniser returned a YouTube video ID, TuneTap opens that exact track (`music.youtube.com/watch?v=…`). Otherwise it sends BitChord a "play from search" request, and BitChord plays its top search result. If that fails, TuneTap shares a search link, which BitChord opens in its Search tab. As a last resort, it copies the title to the clipboard. All of these work with BitChord as it is; no changes to BitChord are needed.
- **Open automatically:** when TuneTap is on screen, the song opens the moment it's found. Android doesn't let an app open another app from the background, so after a listen from the tile it takes one tap: the result notification then opens the song directly.

## Quick Settings tile

Tap **+ Add tile** in the app (Android 13+), or edit Quick Settings and drag **TuneTap** in.

- One tap starts a listen in the mode you last picked in the app. Tap again to stop.
- While it listens, the tile shows a live countdown.
- When the match is ready, it arrives as a notification. Tap the notification to open the result sheet over whatever app you're in.
- Phone audio still needs one extra tap, on Android's screen-share prompt, every time. Android has no way to skip it.

## Phone audio

Phone audio uses Android's playback capture API. Every time, Android shows its "Start recording or casting?" prompt, because it treats capturing audio from other apps as screen sharing. Tap **Start**. TuneTap only takes the sound, for 10 seconds, and then stops the share.

- Playback capture records the sound before it's sent to an output, so it works with the speaker, wired earphones or Bluetooth.
- Apps can block capture. When they do, the recording comes back silent. **Auto** then switches to the mic and tells you it did. **Phone audio** on its own reports "Nothing came through" instead.

### Skipping the prompt on your own phone

If you'd rather not confirm the prompt every time, you can pre-approve TuneTap from a computer with adb:

```sh
adb shell appops set org.tunetap PROJECT_MEDIA allow
```

The listen then starts straight away. Tested on a Pixel with Android 17. The setting survives updates and reboots, and is cleared when you uninstall. To bring the prompt back:

```sh
adb shell appops reset org.tunetap
```

## Privacy

- Audio is recorded into memory and written to a temporary file only while it is being uploaded. The file is deleted as soon as the provider answers, or the next time you listen if the app crashed in between.
- With Shazam, only a fingerprint (a list of frequency peaks) leaves the phone, along with a fixed placeholder location rather than yours. With AudD or ACRCloud, the clip itself is sent. Cover art is looked up by song title and artist through the public iTunes Search API.
- Nothing is stored except the match itself. History arrives in a later stage.

Keys built into an APK can be pulled out of it. That's fine for a personal build. If you publish TuneTap, put a small proxy server in front of the provider instead.

## Code layout

```
app/src/main/java/org/tunetap/
  audio/         mic and playback capture, PCM → mono 16-bit WAV, silence detection
  service/       foreground service (mediaProjection | microphone), listening notification
  recognition/   SongRecognizer interface; Shazam, AudD and ACRCloud implementations
  session/       ListenSession: the single place a listen runs
  data/          settings (DataStore)
  ui/            Compose screens, theme
  di/            Hilt modules
```

Run the unit tests with `./gradlew :app:testDebugUnitTest`.

## License

GPL-3.0. See [LICENSE](LICENSE). This matches BitChord's license.

The Bricolage Grotesque font is under the SIL Open Font License. See [licenses/](licenses/).
