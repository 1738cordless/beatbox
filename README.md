# Beatbox

**A controller-first beat machine for Android handhelds.**

Beatbox is a native Android drum machine made for handheld gaming devices: eight sound tracks, 16-step patterns, eight pattern slots, a playlist arranger, performance pads, a per-track sound editor with presets, an 808 piano roll with slides, and an eight-channel mixer — all driven from the D-pad, left stick, face buttons and shoulders. Touch is never required to make a beat.

[![Release](https://img.shields.io/badge/release-v2.1.0-c8ced6)](https://github.com/1738cordless/beatbox/releases/latest)
[![Android](https://img.shields.io/badge/Android-8.0%2B-3ddc84)](#installation)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.1-7f52ff)](https://kotlinlang.org)
[![C++ / Oboe](https://img.shields.io/badge/engine-C%2B%2B%20%2B%20Oboe-00599c)](https://github.com/google/oboe)
[![License](https://img.shields.io/badge/license-MIT-8c949d)](LICENSE)

![Beatbox Beat screen — Black Chrome](docs/screenshots/beat.png)

## What's new in 2.1.0

- **New look: Black Chrome and White Chrome.** Monochrome chrome finishes with brushed-metal rails, keycaps and panel edges. Switch finish live from the tab drawer (X) or with the `Theme` row.
- **Tab drawer and left rail.** The left edge is now a permanent tab rail. `SELECT` (or tapping the rail) opens the two-column drawer with every screen plus New project, Open project, Import sounds, Project menu, Theme and Help.
- **Playlist that actually arranges a song.** The Playlist screen is a bar timeline with a pattern rack and usage counts. Place the active pattern with `A`, select a placed block to edit it, clear a bar with `X`, and `START` plays the arrangement from bar 1. Export renders the playlist once.
- **Kit & Sounds rework + multi-file import.** The kit screen now shows the eight tracks and their sounds next to a clearly split library (Built-in kit / Imported WAVs) with "on track" markers. `X` imports one or many WAV files at once. Imported sounds are stored once in the active storage and are available in every project.
- **Track clarity everywhere.** The Sound editor says which track it edits and that key/tone apply to that track only (pitch now shows note names, e.g. `+2 st D`). The 808 Roll header names its instrument and pattern (`808 ROLL · 808 · TYPE A · ROW 6`), and transposed hits on the Beat grid show their offset (`+2`).
- **Handheld Back button opens the project menu.** The dedicated Android Back key (and back gesture) opens the project menu — or closes what is open. `B` only goes back to Beat / cancels, and never opens a menu or closes the app.
- **Left stick support + steadier D-pad.** The left analog stick now navigates like the D-pad with its own repeat, and key / hat-axis / stick inputs are tracked per source so controllers that report the D-pad several ways no longer glitch or double-release. Movement on grids, the roll and the playlist no longer repeats while held; value controls still do.
- **BPM / Swing control redone.** Press `▲` from the top row to reach BPM: `▲▼` change the value (`L2` = ±5), `◀▶` move between the BPM and Swing fields, `B` returns to the grid.
- Presets folder is now included when moving your data to another storage location.

Everything from 2.0.0 is still here — see below.

## Screens

| | |
|:--:|:--:|
| ![Tab drawer](docs/screenshots/drawer.png) | ![Kit & Sounds](docs/screenshots/kit.png) |
| **Tab drawer** — SELECT opens it; every screen and project action in one place | **Kit & Sounds** — tracks on the left, shared library on the right, multi-WAV import |
| ![Playlist](docs/screenshots/song.png) | ![808 Roll](docs/screenshots/piano.png) |
| **Playlist** — bar timeline, pattern rack, playback from bar 1 | **808 Roll** — names its instrument; notes, length, velocity, slide |
| ![Pads](docs/screenshots/pads.png) | ![Sound editor](docs/screenshots/sound.png) |
| **Pads** (R2) — bank A plays the eight tracks, L2 for bank B | **Sound editor** — key & tone for the selected track only |

![Mixer](docs/screenshots/mixer.png)

### White Chrome

| | |
|:--:|:--:|
| ![Beat — White Chrome](docs/screenshots/beat-white.png) | ![Sound — White Chrome](docs/screenshots/sound-white.png) |
| **Beat** in White Chrome | **Sound editor** in White Chrome |

## Installation

1. Download `Beatbox-2.1.0.apk` from the [Releases page](https://github.com/1738cordless/beatbox/releases/latest).
2. Copy it to the handheld (or download it on the device).
3. Open the file. Android will ask to allow installs from the app you used to open it — allow it for that app, then tap **Install**.
4. Connect a controller (Bluetooth or USB). Beatbox reads standard HID gamepad buttons, D-pad hat axes, L2/R2 analog triggers and the left analog stick.

The APK is signed with the same release key as 1.0.0 / 2.0.0 (APK Signature Scheme v2/v3), so it installs over earlier versions and keeps saved projects. The SHA-256 is printed in the release notes and in `checksums.txt` on the release page.

Requirements: Android 8.0 (API 26) or newer, a gamepad, and an audio output. The APK includes `arm64-v8a`, `armeabi-v7a` and `x86_64` builds of the engine.

No account, no analytics, no network access is needed to make beats. The only network use is the optional update check; permissions are internet access and the ability to hand an update APK to Android's installer.

## Controls

### Global

| Input | Action |
|---|---|
| SELECT | Open / close the tab drawer (screens, new/open project, import sounds, project menu, theme, help) |
| Handheld Back button | Open the project menu, or close the current overlay / drawer |
| B | Back to Beat, cancel a held edit, close an overlay. Never opens a menu or exits the app |
| L1 / R1 | Previous / next screen: Beat → Sound → 808 Roll → Playlist → Mixer → Kit |
| R2 | Pad mode on / off (returns to the previous screen) |
| Start | Play / stop. On the Playlist screen: play the arrangement from bar 1 |
| L2 + Start | Switch playback between the pattern loop and the playlist |
| L2 + B / L2 + A | Undo / redo (40 steps) |
| L2 + X / L2 + Y | Copy / paste the whole pattern (L2 + Y on the Sound screen loads a preset) |
| L2 + ▲▼ | Switch pattern slot (A–H) — on Beat, 808 Roll, Mixer, Kit |
| L2 + ◀▶ | Coarse adjustment (tempo, swing, sound parameters, note edits); pan in the Mixer; jump 4 steps on Beat / 808 Roll |
| Left stick | Works everywhere the D-pad does, with its own auto-repeat |

### Beat

| Input | Action |
|---|---|
| D-pad | Move the cell cursor across the 8 tracks and 16 steps (one step per press) |
| A | Add / remove a hit. An empty cell previews the track's sound on press |
| Hold A + ▲▼ | Raise / lower the hit's velocity (10–150%); L2 for 20% steps |
| Hold A + ◀▶ | Transpose the hit (±24 semitones); L2 for octave steps. Transposed hits show their offset on the grid |
| X | Open Kit & Sounds for the cursor's track |
| Y | Track menu: sound editor, mute/unmute, clear all hits |
| ▲ from the top row | Focus BPM. In the top strip: `▲▼` change the focused value (`L2` = ±5), `◀▶` switch between BPM and Swing, `B` returns to the grid (40–240 BPM, 50–75% swing) |
| L2 + ◀▶ | Jump four steps |

### Pads (R2)

| Input | Action |
|---|---|
| D-pad, A, B, X, Y | Hit the eight pads on press |
| Hold L2 | Bank B: pads play the rest of the sound library (extra kit + imported WAVs) |
| L1 | Arm / disarm record: while playing, pad hits land on the current step of the active pattern |
| Hold R1 + pad | 16th-note repeat until the pad is released |
| R2 | Leave pad mode |

### Sound editor

| Input | Action |
|---|---|
| ◀▶ | Adjust the selected parameter; L2 for coarse steps |
| ▲▼ | Select parameter: Pitch / Key, Trim, Attack, Release, Cutoff, Drive, Reverse |
| A | Move to the next track |
| X | Preview the track with its current settings |
| Y | Save the track's settings as a preset (name with the character grid) |
| L2 + Y | Open the preset list; A applies, X deletes |

Key and tone settings belong to the selected track only — they follow that track in every pattern and are not shared with other tracks.

### 808 Roll (row 6)

| Input | Action |
|---|---|
| ◀▶ | Move by step (one step per press); ▲▼ changes key (±12 semitones, note name shown) |
| A | Add a note on the cursor's step, or remove the note there |
| Hold A + ◀▶ | Change note length (steps); L2 for four-step jumps |
| Hold A + ▲▼ | Change note velocity; L2 for 20% steps |
| X | Toggle slide on the note under the cursor |
| Y | Clear the roll |
| L2 + ◀▶ | Jump four steps |

The roll edits the instrument loaded on **row 6** (the 808 track by default) for the active pattern — the header names both, e.g. `808 ROLL · 808 · TYPE A · ROW 6`. To change which sound plays the roll, assign another sound to row 6 in Kit & Sounds.

### Playlist

| Input | Action |
|---|---|
| ◀▶ | Move through the bar slots |
| ▲▼ | Change the pattern placed on the selected bar (cycles empty, A–H) |
| A | Empty bar: place the active pattern. Filled bar: select that block's pattern for editing |
| X | Clear the selected bar |
| Y | Clear the whole playlist |
| Start | Play the playlist from bar 1 / stop |

`L2 + ▲▼` switches the active pattern on the other screens; use it on the Mixer or Beat before returning to the Playlist to choose what `A` places.

### Mixer

| Input | Action |
|---|---|
| ▲▼ | Select a track |
| ◀▶ | Level (0–1.5) |
| L2 + ◀▶ | Pan (L 100% – C – R 100%) |
| A | Mute / unmute |
| X | Solo / unsolo |
| Y | Reset the track's level, pan, mute and solo |

### Kit & Sounds

| Input | Action |
|---|---|
| ▲▼ | Move through the library; previews as you move |
| A | Assign the selected sound to the selected track and return to Beat |
| X | Import one or more WAV files at once through the system picker |

**Overlays:** ▲▼ moves, A confirms, B closes, and confirmation dialogs always open on **Cancel**. In the name editor the D-pad moves over the character grid, A types, X deletes, Y adds a space and Start saves. In the project list X deletes the selected project. The project menu (handheld Back button) holds Save, Save as…, Open project…, New project, Import sounds…, Export WAV, Storage location…, Check for updates, Engine status and Controls & help.

Controllers that report the D-pad as hat axes, L2/R2 as analog triggers, or the left stick as X/Y axes are normalized into the same logical buttons. Every source is tracked separately with hysteresis so a press cannot fire twice or release early. Held state is cleared on disconnect, background and focus loss.

## Audio engine

- **Scheduling.** 96 PPQ, 24 ticks per 16th, 384-tick bar loop. Events are placed with absolute tick-to-frame math on the negotiated sample rate, so variable callback sizes and tempo changes do not drift or slide against the UI.
- **Playback.** Oboe callback mode: exclusive + low-latency requested first, then shared + low-latency, then shared without the hint. 32 preallocated voices, 64 sound slots, a lock-free trigger queue, float32 mixing and a final look-ahead limiter with a −1 dBFS ceiling.
- **Voice handling.** Hits keep their transient: 0.5 ms start ramp, 4.5 ms choke fade for the closed/open hat group, 8 ms transport-stop fade, 2.7 ms end fade. Sound replacement, preset loads and resampling happen outside the audio callback.
- **808.** Gated, mono, loop-while-held notes on row 6 with note-off release; slide notes glide into the next note without retriggering.
- **Offline render.** Export reuses the same core with a 1.5 s tail, written as 16-bit stereo PCM at the device sample rate. When playlist playback is active the arrangement is rendered once; otherwise four bars of the active pattern.
- **Recovery.** Device loss or a route change rebuilds the stream and reapplies the row setup; a sample-rate change reloads the kit. **Engine status** (project menu) shows the granted rate, shared/exclusive mode, burst size, buffer length, xrun count and the measured input-to-render time for recent hits.

## Projects, storage and updates

- **Projects.** Versioned JSON (`beatbox.project`, version 2; 1.0.0 files open and are upgraded on load) with validated writes, a last-good `.bak` copy and autosave when the app is backgrounded.
- **Presets.** Small JSON files (`beatbox.preset`, version 1) stored beside your projects.
- **Storage.** Choose where Beatbox keeps projects, presets, imported sounds and exports: **App storage** (private internal), **SD card (app folder)** when a removable card is present, or **Choose a folder…** through Android's Storage Access Framework. Switching copies projects, presets, sounds and exports to the new location and rolls back if a write fails. With app storage selected, exported WAVs are also published to `Music/Beatbox` so they appear in file managers and music apps.
- **Kit library.** Built-in sounds ship in the APK; imported WAVs are stored once in the active storage and referenced by every project. Available to Bank B pads and any track assignment.
- **Updates.** Beatbox checks `https://api.github.com/repos/1738cordless/beatbox/releases/latest` at most once every 12 hours, and on demand from the project menu. After you confirm a download, the APK is checked for package name `com.beatbox.app`, a higher version code and the same signing certificate before Android's installer is opened.

To publish an update, bump `versionCode` / `versionName` in `app/build.gradle.kts`, build the signed release APK, and create a GitHub Release whose tag is the version (for example `v2.2.0`) with the APK attached. The release body is shown in the in-app update screen.

## Build from source

Prerequisites:

- JDK 17
- Android SDK with platform 35 and build-tools 35
- Android NDK `28.2.13676358`
- CMake `3.22.1`

The native build fetches [Oboe 1.9.3](https://github.com/google/oboe) with CMake `FetchContent`, so the first build needs network access.

```bash
# Debug build
./gradlew :app:assembleDebug

# Signed release build (see signing below)
./gradlew :app:assembleRelease
```

`local.properties` must point at your SDK (`sdk.dir=...`).

**Signing.** Release builds use `keystore.properties` in the repo root when present:

```properties
storeFile=.signing/beatbox-release.jks
storePassword=…
keyAlias=beatbox
keyPassword=…
```

Without that file, `assembleRelease` falls back to the debug signing configuration so the release variant still builds locally. Android only installs updates signed with the same certificate as the installed app.

**Tests**

```bash
# JVM unit tests + Robolectric UI tests (43 tests, controller-driven)
./gradlew :app:testDebugUnitTest

# Native engine tests on the host
clang++ -O2 -std=c++17 -I app/src/main/cpp tools/engine_host_test.cpp app/src/main/cpp/core/engine_core.cpp -o build/host/engine_host_test
./build/host/engine_host_test
```

The host harness covers tick-to-frame accuracy across variable callback sizes, the limiter ceiling on dense patterns, choke and stop fades, swing, row setup parameters, slide/808 sequencing, pattern/song mode and offline rendering. The Robolectric suite drives the real Activity with `dispatchKeyEvent` to build beats, tune BPM/swing, test the drawer and theme switch, record on pads, save and apply presets, edit the roll, arrange and play the playlist, mix, export, and verify that the handheld Back button opens the project menu while B does not.

## Project layout

```
app/src/main/cpp/          C++ audio engine
  core/engine_core.*       Mixer, sequencer, limiter (no Android dependencies)
  oboe_bridge.*            Oboe stream, device loss and reconnect handling
  jni_bridge.cpp           Narrow JNI surface
app/src/main/java/com/beatbox/app/
  audio/                   Engine interface + JNI wrapper, WAV codec, sound library
  input/                   Controller key/axis/stick normalization
  model/                   Project/pattern/preset model, JSON codecs, stores
  storage/                 Pluggable data stores (filesystem + SAF)
  updater/                 GitHub release check, download, signature check
  ui/                      Compose screens, tab rail/drawer, overlays, view model
app/src/main/assets/kit/   Ten built-in sounds (CC0) + kit.json
app/src/test/              Unit and Robolectric UI tests
tools/                     Kit synthesis script and engine host tests
docs/screenshots/          Screenshots rendered by the Robolectric tests
```

## Sound provenance

All ten built-in sounds are synthesized from scratch by `tools/make_kit.py` using sine/noise oscillators, envelopes and filters. No third-party samples are included. The kit is released under CC0 1.0; see `app/src/main/assets/kit/PROVENANCE.txt`. Imported sounds remain yours — Beatbox stores a copy and never edits the original.

## Licence

MIT — see [LICENSE](LICENSE). Oboe is Apache 2.0; Jetpack Compose and Kotlin are under their respective Apache 2.0 licences.
