# Changelog

Every change to TuneTap, newest first. Each entry links the commit and the issue it belongs to. Open issues are listed under [Not done yet](#not-done-yet), and the [project board](https://github.com/users/PrinceNandal/projects/1) shows the status of every issue.

## 2026-12-23

Found in the release-build test pass (#30).

| Commit | Change | Issue |
|---|---|---|
| [`31b5d4e`](../../commit/31b5d4e) | Live lyrics light and scroll to the current line again (the follow scroll was cancelling itself every frame) | #36 (to verify) |
| [`becfcc9`](../../commit/becfcc9) | Early tries every 1 s instead of 2 s: Bluetooth phone-audio match 6.8 s → 5.1 s | #37 |
| | Upgrade from the previous build keeps History: database 1 → 2 checked on the phone, 29 songs kept | #33 |

## 2026-12-22

### Quick Settings tile
| Commit | Change | Issue |
|---|---|---|
| [`3b31c68`](../../commit/3b31c68) | Tile lights up as "Starting…" the moment it's tapped; listens from the lock screen without unlocking when nothing has to be asked first | #28 (to verify) |

### Listening
| Commit | Change | Issue |
|---|---|---|
| [`44a3482`](../../commit/44a3482) | Phone audio says "Playing on the speaker" when music is active but the no-screen-sharing route hears silence; Auto's fallback wording made accurate; README and setting mention the limit | #16 (to verify) |

### Lyrics
| Commit | Change | Issue |
|---|---|---|
| [`53647ed`](../../commit/53647ed) | Hold a line (or a verse) to share it with the song's name | #29 (to verify) |

### New features
| Commit | Change | Issue |
|---|---|---|
| [`925e3ea`](../../commit/925e3ea) | Launcher shortcuts: long-press the icon for Listen, Around me or History | #31 (to verify) |
| [`d34a9b0`](../../commit/d34a9b0) | Optional "Listen when TuneTap opens" setting | #32 (to verify) |
| [`579285d`](../../commit/579285d) | Listens with no internet keep their fingerprint and are identified once back online | #33 (to verify) |

### UI pass (checked on an emulator)
| Commit | Change | Issue |
|---|---|---|
| [`a1ab8aa`](../../commit/a1ab8aa) | Calmer Home top bar, covers without outlines, artist-only shelf cards, accurate Auto copy, readable plain lyrics | #34 |
| [`97939ae`](../../commit/97939ae) | Lyrics: no bright band under the sheet, readable in dark mode | #34 |

### Release
| Commit | Change | Issue |
|---|---|---|
| [`7c186b7`](../../commit/7c186b7) | Release build 1.0.0: own signing key (kept outside the repo), lint clean, Android 10 foreground-service fix | #35 (to verify) |

## 2026-12-21

### Lyrics
| Commit | Change | Issue |
|---|---|---|
| [`d0182c7`](../../commit/d0182c7) | Lyrics keep in time by themselves: pause and resume with the music, re-check after a resume, follow the next song, tap a line to jump, "Sync to what's playing" | #21 (to verify) |
| [`ab830ef`](../../commit/ab830ef) | Stronger spotlight on the current line | #20 |
| [`c463498`](../../commit/c463498) | Blurred-cover backdrop, verses, soft edges, livelier follow-along | #20 |
| [`f4a8f01`](../../commit/f4a8f01) | Lyrics open inside the app (LRCLIB) and follow the song live | #20 |

### Listening
| Commit | Change | Issue |
|---|---|---|
| [`d0182c7`](../../commit/d0182c7) | Phone audio heard at any volume (normalized scaling) | #15 (to verify) |
| [`d0182c7`](../../commit/d0182c7) | Attempt: hear music on the speaker by attaching to the playing app's audio session | #16 (to verify) |
| [`f4a8f01`](../../commit/f4a8f01), [`00b8a32`](../../commit/00b8a32) | Auto is one listen: one countdown, stays on Auto when it moves to the mic | #19 |
| [`24717e1`](../../commit/24717e1) | Listen without screen casting by default | #17 |
| [`d466c15`](../../commit/d466c15) | Early tries on a fixed beat (first at 3 s, then every 2 s) | #13 |
| [`e6ca4b2`](../../commit/e6ca4b2) | No-screen-sharing route: place audio blocks by arrival time | #17 |
| [`c95ed72`](../../commit/c95ed72) | Phone audio with no screen-share prompt (experimental) | #17 |
| [`a1efd60`](../../commit/a1efd60) | Cancel abandoned network calls instead of waiting them out | #13 |
| [`19e4abf`](../../commit/19e4abf) | Stop listening as soon as Shazam knows the song | #13 |
| [`64f2ec7`](../../commit/64f2ec7) | Keyless recognition: Shazam by default, AudD test key as fallback | #12 |

### Widget
| Commit | Change | Issue |
|---|---|---|
| [`00b8a32`](../../commit/00b8a32) | One Listen button that works out the source | #11, #19 |
| [`4f2cdf3`](../../commit/4f2cdf3) | Status line; redraw only when the phase changes (was ~200 redraws per listen) | #11, #22 |
| [`829e3ae`](../../commit/829e3ae) | Redesign: recent songs, "All ›" to History, Stop while listening | #11 |
| [`820ebc8`](../../commit/820ebc8) | Refined widget and result sheet | #11, #18 |
| [`c741ed3`](../../commit/c741ed3) | Home-screen widget | #11 |

### Screens
| Commit | Change | Issue |
|---|---|---|
| [`9ab54cc`](../../commit/9ab54cc) | History: stats header, sticky search, source filter, swipe-only delete layer. Settings: collapsing titles. Fix duplicate history entries | #9, #10, #23 |
| [`d466c15`](../../commit/d466c15) | Home: recently found shelf, cover-colour glow, breathing meter; richer result sheet | #18 |
| [`5b901f8`](../../commit/5b901f8) | App picker groups music apps by category (Play Books fix); add-widget row in Settings | #25, #10 |
| [`7d2ac9c`](../../commit/7d2ac9c) | Link any app; skip-the-prompt setup (Shizuku, adb); fuller Settings | #8, #10, #14 |
| [`27b4b4e`](../../commit/27b4b4e) | History: saved matches, search, swipe to delete with Undo | #9 |

### Docs
| Commit | Change |
|---|---|
| [`4a39cae`](../../commit/4a39cae) | README: history, linked apps, skipping the prompt, widget |

## 2026-12-20

| Commit | Change | Issue |
|---|---|---|
| [`baf97d7`](../../commit/baf97d7) | README: how to pre-approve phone audio on your own device | #14 |
| [`180a2e0`](../../commit/180a2e0) | Open results in BitChord and other linked apps | #7, #8 |
| [`bf5296a`](../../commit/bf5296a) | Fixes from on-device testing: split-coloured Stop label, shorter copy, loudness logging | #24 |
| [`467ce38`](../../commit/467ce38) | Quick Settings tile | #6 |
| [`8b22828`](../../commit/8b22828) | Phone audio capture with Auto falling back to the mic | #4, #5 |
| [`303b134`](../../commit/303b134) | Mic recording and song recognition (ACRCloud, AudD) | #1, #2 |

## Investigations (no code change)

| Question | Finding | Issue |
|---|---|---|
| Does TuneTap use too much battery? | 43 mAh (1.7%), mostly screen-on during testing; no background work. The one waste (widget redraws) is fixed | #26 |
| Why does the tile sometimes take ~5 s? | Measured ~5 s after a force-stop (Android's rebind delay), 0.15 s warm, 0.78 s cold. The user still sees the delay, so the work continues in #28 | #27 |
| Can the no-screen-sharing route hear more than ~53% of the audio? | Tried lowering the Visualizer's latency and filling gaps: neither helped, both removed | #17 |

## Not done yet

Everything below is checked in one sitting with the phone: #30.

| Issue | What's left |
|---|---|
| #3 Humming / singing | Blocked: needs ACRCloud keys |
| #4 Phone audio (screen casting) | Verify with wired and Bluetooth earphones |
| #7 Open in BitChord | Verify the YouTube-id path and the share fallback |
| #8 Linked apps and auto-open | Verify linking a custom app and auto-open |
| #9 History | Verify swipe to delete and search on device |
| #14 Skip the screen-share prompt | Verify the Shizuku route |
| #15 Quiet music mistaken for silence | Verify at low volume |
| #16 Speaker music not heard without screen sharing | Built (session attach + plain message); verify on the speaker |
| #21 Lyrics stay in time | Verify every criterion on device |
| #28 Quick Settings tap starts at once | Built; verify on the lock screen and with the app swiped away |
| #29 Share a line from the lyrics | Built; verify on device |
| #31 Launcher shortcuts | Built; verify on device |
| #32 Listen when TuneTap opens | Built; verify on device |
| #33 Offline listens | Built; verify with airplane mode |
| #35 Release build 1.0.0 | Built and smoke-tested on the emulator; run #30 on the release build |
