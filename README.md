# TuneTap

Find out what song is playing on your Android phone. TuneTap can listen in three ways:

- **Phone audio:** the sound playing on the phone itself, such as Instagram Reels or YouTube, even with earphones in.
- **Around me:** a song playing nearby, through the microphone.
- **Hum:** a melody you hum or sing (needs ACRCloud keys).

It starts from a Quick Settings tile or a home-screen widget, stops as soon as the song is known (often in 3–4 seconds), and opens the result straight in your music app. [BitChord](https://github.com/kushagrasinghx/BitChord) is the default; you can link any other app.

> **Status:** all 7 stages are built: keyless recognition (Shazam, with AudD and ACRCloud as options), phone-audio, mic and hum listening, the Quick Settings tile, opening results in BitChord or any linked app, history, settings and a widget. Every change is listed in the [changelog](CHANGELOG.md), and each feature and bug has an [issue](../../issues) saying what was built, what was verified on a device and what's still to check. The [project board](https://github.com/users/PrinceNandal/projects/1) shows where each one stands: Todo, In progress, To verify or Done.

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

## Release build

```sh
./gradlew :app:assembleRelease
# → app/build/outputs/apk/release/tunetap-1.0.0-release.apk
```

The release build is shrunk with R8 (about 5 MB). To sign it with your own key, create a keystore once, **outside the repo**, and point `local.properties` at it:

```sh
keytool -genkeypair -keystore ~/.tunetap/tunetap-release.jks -storetype PKCS12 \
  -alias tunetap -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=TuneTap"
```

```properties
RELEASE_STORE_FILE=/Users/you/.tunetap/tunetap-release.jks
RELEASE_STORE_PASSWORD=…
RELEASE_KEY_ALIAS=tunetap
RELEASE_KEY_PASSWORD=…
```

Without these lines the release is signed with your debug key, which is fine for your own phone.

**Back up the keystore and its password.** Android only installs an update signed with the same key, so losing it means everyone has to uninstall TuneTap (and lose their history) to get the next version.

Install it with `adb install tunetap-1.0.0-release.apk`, or copy the file to the phone and open it (Android asks to allow installs from that app once). A phone that has a debug build installed has to uninstall it first, because the keys differ.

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

**Link another app** adds any app on the phone. TuneTap opens songs in it the best way the app allows: it plays the song straight away if the app takes Android's "play from search" request, opens the app's own search if it has one, and otherwise opens the app with the title copied so you can paste it into its search.

- **BitChord:** if the recogniser returned a YouTube video ID, TuneTap opens that exact track (`music.youtube.com/watch?v=…`). Otherwise it sends BitChord a "play from search" request, and BitChord plays its top search result. If that fails, TuneTap shares a search link, which BitChord opens in its Search tab. As a last resort, it copies the title to the clipboard. All of these work with BitChord as it is; no changes to BitChord are needed.
- **Open automatically:** when TuneTap is on screen, the song opens the moment it's found. Android doesn't let an app open another app from the background, so after a listen from the tile it takes one tap: the result notification then opens the song directly.

## Quick Settings tile

Tap **+ Add tile** in the app (Android 13+), or edit Quick Settings and drag **TuneTap** in.

- One tap starts a listen in the mode you last picked in the app, or the one pinned under **Settings → Quick Settings tile**. Tap again to stop.
- While it listens, the tile shows a live countdown.
- When the match is ready, it arrives as a notification. Tap the notification to open the result sheet over whatever app you're in.
- Phone audio needs one extra tap on Android's screen-share prompt, unless you've set it up to skip (see below).

## Widget

Long-press the home screen → Widgets → TuneTap. It shows the last song found (tap to reopen it) and a **Listen** button that works like the tile. Small sizes show just the button.

## Phone audio

Phone audio uses Android's playback capture API, the only official way for an app to hear other apps. Android ties it to screen casting, so by default it shows its "Start recording or casting?" prompt every time. TuneTap only takes the sound, for up to 10 seconds, and then stops the share. The first time, TuneTap explains this before Android's prompt appears.

- Playback capture records the sound before it's sent to an output, so it works with the speaker, wired earphones or Bluetooth.
- Apps can block capture. When they do, the recording comes back silent. **Auto** then switches to the mic and tells you it did. **Phone audio** on its own reports "Nothing came through" instead.

### Skipping the prompt

**Settings → Phone audio** walks through it. Android skips the prompt for an app whose "Project media" permission is set to allow, and only the shell (adb) or root can set it. There are two ways:

- **Shizuku, no computer:** install [Shizuku](https://shizuku.rikka.app/download/), start it with Wireless debugging, allow TuneTap in it, then tap **Skip the prompt** in TuneTap. TuneTap runs the one command through Shizuku. You can stop or remove Shizuku afterwards.
- **A computer:** `adb shell appops set org.tunetap PROJECT_MEDIA allow`. To undo: `adb shell appops reset org.tunetap`.

The setting survives updates and reboots, and is cleared when you uninstall. The casting chip still shows in the status bar while TuneTap listens. Tested with adb on a Pixel running Android 17. Other open-source recognisers such as [Audile](https://github.com/aleksey-saenko/MusicRecognizer/blob/main/docs/bypass-internal-audio-permission.md) document the same approach.

### No prompt and no setup (experimental)

**Settings → Phone audio → Listen without screen casting** skips screen casting entirely. It is on by default. TuneTap reads what the phone is playing through Android's audio visualizer (`Visualizer` on session 0), which needs only the microphone permission. The visualizer hands out short 8-bit snapshots rather than a continuous stream, so TuneTap places each one at the moment it arrived and leaves gaps where it heard nothing. On a Pixel 11 Pro (Android 17) that covers about half the sound. Shazam still matches, but a few seconds later than with full quality. In testing over Bluetooth earphones it matched 3 out of 3 and then 8 out of 8 listens, in about 7.4 seconds each, before early tries moved to a fixed 2-second beat. If it hears nothing, Auto falls back to the mic.

**Known limit: music on the speaker.** On a Pixel, music played on the phone's speaker goes through Android's spatial-audio path, which the visualizer on the output mix doesn't see, so this route hears silence. TuneTap tries to attach to the playing app's own audio session instead (not yet verified, [#16](../../issues/16)). If it still hears nothing while music is playing, Phone audio says so, and Auto listens through the mic, which hears the speaker. Other phones may limit the visualizer differently.

## Privacy

- Audio is recorded into memory and written to a temporary file only while it is being uploaded. The file is deleted as soon as the provider answers, or the next time you listen if the app crashed in between.
- With Shazam, only a fingerprint (a list of frequency peaks) leaves the phone, along with a fixed placeholder location rather than yours. With AudD or ACRCloud, the clip itself is sent. Cover art is looked up by song title and artist through the public iTunes Search API.
- History keeps title, artist, album and cover link on the phone (Room database); no audio and no fingerprint. Turn it off or clear it in Settings.
- **Offline listens:** with no internet, TuneTap keeps only the Shazam fingerprint of the listen (never the audio) in its own database, and sends it once you're back online, while TuneTap is running. Each one is deleted as soon as it's been tried; at most 20 are kept, for up to 7 days.

Keys built into an APK can be pulled out of it. That's fine for a personal build. If you publish TuneTap, put a small proxy server in front of the provider instead.

## Code layout

```
app/src/main/java/org/tunetap/
  access/        the screen-share prompt: checking it, skipping it via Shizuku
  audio/         mic and playback capture, PCM → mono 16-bit WAV, silence detection
  service/       foreground service, tile, notifications, the invisible hand-off activity
  recognition/   SongRecognizer interface; Shazam (fingerprint port), AudD and ACRCloud
  session/       ListenSession: the single place a listen runs, with early Shazam tries
  integrations/  BitChord, linked apps, song links
  data/          settings (DataStore), history (Room)
  ui/            Compose screens: home, result sheet, history, settings, phone-audio setup
  widget/        Glance home-screen widget
  di/            Hilt modules
```

Run the unit tests with `./gradlew :app:testDebugUnitTest`.

## License

GPL-3.0. See [LICENSE](LICENSE). This matches BitChord's license.

The Bricolage Grotesque font is under the SIL Open Font License. See [licenses/](licenses/).
