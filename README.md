# Beatbox

**A controller-first beat machine for Android handhelds.**

Beatbox is a native Android drum machine made for handheld gaming devices: eight sound rows, 16-step patterns, eight pattern slots, a song arranger, performance pads, a sound editor with presets, an 808 piano roll with slides, and an eight-channel mixer — all driven from the D-pad, face buttons and shoulders. Touch is never required to make a beat.

[![Release](https://img.shields.io/badge/release-v2.0.0-f2a33a)](https://github.com/1738cordless/beatbox/releases/latest)
[![Android](https://img.shields.io/badge/Android-8.0%2B-3ddc84)](#installation)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.1-7f52ff)](https://kotlinlang.org)
[![C++ / Oboe](https://img.shields.io/badge/engine-C%2B%2B%20%2B%20Oboe-00599c)](https://github.com/google/oboe)
[![License](https://img.shields.io/badge/license-MIT-8c949d)](LICENSE)

![Beatbox Beat screen](docs/screenshots/beat.png)

## What's in 2.0.0

- **Seven screens**: Beat, Pads, Sound, 808 Roll, Song, Mixer and Kit, stepped through with L1 / R1 from the controller.
- **Patterns A–H.** Eight pattern slots per project, each holding its own 16-step grid and 808 notes. Copy and paste patterns on the L2 layer.
- **Pad mode on R2.** The D-pad and A/B/X/Y become an 8-pad performance surface. Hold L2 for a second bank of library sounds, arm record with L1 to write hits onto the grid while the transport runs, and hold R1 for a 16th-note repeat.
- **Sound editor and presets.** Seven parameters per row — pitch, trim, attack, release, cutoff, drive and reverse — applied by the engine at voice start. Save the current row as a preset and load it back from a controller-driven list.
- **808 piano roll.** 16-step roll in 25 pitches with per-note length, velocity and slide. A slide note glides the 808 into the next note.
- **Song arranger.** Chain pattern blocks into up to 64 bars, play the arrangement, and export it as one WAV.
- **Mixer.** Per-row gain, pan, mute, solo and live level meters, all mixed in float32.
- **Wider kit.** Ten built-in sounds: kick, snare, clap, closed hat, open hat, 808, rim, perc, tom and ride. Up to 64 sounds can be loaded, including imported WAVs.
- **Same engine discipline**: C++ core on Oboe, 96 PPQ tick clock, absolute tick-to-frame scheduling, preallocated voices, look-ahead limiter, click-free fades and stream recovery.

## Screens

| | |
|:--:|:--:|
| ![Pads](docs/screenshots/pads.png) | ![Sound editor](docs/screenshots/sound.png) |
| **Pads** — bank A plays the eight rows, bank B reaches the rest of the library | **Sound** — pitch, trim, attack, release, cutoff, drive, reverse |
| ![808 Roll](docs/screenshots/piano.png) | ![Song](docs/screenshots/song.png) |
| **808 Roll** — notes, length, velocity and slide | **Song** — pattern blocks arranged into bars |

![Mixer](docs/screenshots/mixer.png)

## Installation

1. Download `Beatbox-2.0.0.apk` from the [Releases page](https://github.com/1738cordless/beatbox/releases/latest).
2. Copy it to the handheld (or download it on the device).
3. Open the file. Android will ask to allow installs from the app you used to open it — allow it for that app, then tap **Install**.
4. Connect a controller (Bluetooth or USB). Beatbox reads standard HID gamepad buttons, D-pad hat axes and the L2/R2 analog triggers.

The APK is signed and verifies with APK Signature Scheme v2/v3. SHA-256: `319337e02448701d20bfa611956c9397082d8d190dd3a8497e5174847048cc71` (also in `checksums.txt` on the release page).

Requirements: Android 8.0 (API 26) or newer, a gamepad, and an audio output. The APK includes `arm64-v8a`, `armeabi-v7a` and `x86_64` builds of the engine.

No account, no analytics, no network access is needed to make beats. The only network use is the optional update check; permissions are internet access and the ability to hand an update APK to Android's installer.

## Controls

### Global

| Input | Action |
|---|---|
| L1 / R1 | Previous / next screen: Beat → Sound → 808 Roll → Song → Mixer → Kit |
| R2 | Pad mode on / off |
| Start | Play / stop |
| Select | Project menu |
| B | Back to Beat; cancels a held A edit and restores the note or hit |
| L2 + Start | Switch playback between the pattern loop and the song arrangement |
| L2 + B / L2 + A | Undo / redo (40 steps) |
| L2 + X / L2 + Y | Copy / paste the whole pattern |
| L2 + ▲▼ | Switch pattern slot (A–H) |
| L2 + ◀▶ | Coarse adjustment on tempo, swing, sound parameters and note edits; pan in the Mixer |

### Beat

| Input | Action |
|---|---|
| D-pad | Move the cell cursor across the 8 rows and 16 steps |
| A | Add / remove a hit. An empty cell previews the row's sound on press |
| Hold A + ▲▼ | Raise / lower the hit's velocity (10–150%); L2 for 20% steps |
| Hold A + ◀▶ | Change the hit's pitch (±24 semitones); L2 for octave steps |
| X | Open the kit browser for the cursor's row |
| Y | Row menu: sound editor, mute/unmute, clear all hits |
| ▲ from the top row | Move to Tempo, then to Swing; ◀▶ adjusts (40–240 BPM, 50–75% swing) |
| L2 + ◀▶ | Jump four steps |

### Pads (R2)

| Input | Action |
|---|---|
| D-pad, A, B, X, Y | Hit the eight pads on press |
| Hold L2 | Bank B: pads play the rest of the sound library |
| L1 | Arm / disarm record: while playing, pad hits land on the current step of the active pattern |
| Hold R1 + pad | 16th-note repeat until the pad is released |
| R2 | Leave pad mode |

### Sound

| Input | Action |
|---|---|
| ◀▶ | Adjust the selected parameter; L2 for coarse steps |
| ▲▼ | Select parameter: Pitch, Trim, Attack, Release, Cutoff, Drive, Reverse |
| A | Move to the next row |
| X | Preview the row with its current settings |
| Y | Save the row's settings as a preset (name with the character grid) |
| L2 + Y | Open the preset list; A applies, X deletes |

### 808 Roll

| Input | Action |
|---|---|
| ◀▶ | Move by step; ▲▼ changes pitch (±12 semitones) |
| A | Add a note on the cursor's step, or remove the note there |
| Hold A + ◀▶ | Change note length (steps); L2 for four-step jumps |
| Hold A + ▲▼ | Change note velocity; L2 for 20% steps |
| X | Toggle slide on the note under the cursor |
| Y | Clear the roll |
| L2 + ◀▶ | Jump four steps |

### Song

| Input | Action |
|---|---|
| ◀▶ | Move through the bar slots |
| ▲▼ | Change the slot: empty, or patterns A–H |
| A | Drop the active pattern into an empty slot, or clear a filled slot |
| Y | Clear the song |

### Mixer

| Input | Action |
|---|---|
| ▲▼ | Select a row |
| ◀▶ | Gain (0–1.5) |
| L2 + ◀▶ | Pan (L 100% – C – R 100%) |
| A | Mute / unmute |
| X | Solo / unsolo |
| Y | Reset the row's gain, pan, mute and solo |

### Kit

| Input | Action |
|---|---|
| ▲▼ | Move through the library; previews as you move |
| A | Assign the selected sound to the cursor's row and return to Beat |
| X | Import a WAV through the system file picker |

**Overlays:** ▲▼ moves, A confirms, B closes, and confirmation dialogs always open on **Cancel**. In the name editor the D-pad moves over the character grid, A types, X deletes, Y adds a space and Start saves. In the project list X deletes the selected project. The project menu holds Save, Save as…, Open project…, Export WAV, Storage location…, Check for updates, New beat, Engine status and Controls & help.

Controllers that report the D-pad as hat axes or L2/R2 as analog triggers are normalized into the same logical buttons, with hysteresis and de-duplication so one press cannot fire twice. Held state is cleared on disconnect, background and focus loss.

## Audio engine

- **Scheduling.** 96 PPQ, 24 ticks per 16th, 384-tick bar loop. Events are placed with absolute tick-to-frame math on the negotiated sample rate, so variable callback sizes and tempo changes do not drift or slide against the UI.
- **Playback.** Oboe callback mode: exclusive + low-latency requested first, then shared + low-latency, then shared without the hint. 32 preallocated voices, 64 sound slots, a lock-free trigger queue, float32 mixing and a final look-ahead limiter with a −1 dBFS ceiling.
- **Voice handling.** Hits keep their transient: 0.5 ms start ramp, 4.5 ms choke fade for the closed/open hat group, 8 ms transport-stop fade, 2.7 ms end fade. Replacing a row's sound, loading new presets or resampling happens outside the audio callback.
- **808.** Plays from the mono bass row; slide notes glide into the following note on the same pitch voice.
- **Offline render.** Export reuses the same core with a 1.5 s tail, written as 16-bit stereo PCM at the device sample rate.
- **Recovery.** Device loss or a route change rebuilds the stream and reapplies the row setup; a sample-rate change reloads the kit. **Engine status** (in the project menu) shows the granted rate, shared/exclusive mode, burst size, buffer length, xrun count and the measured input-to-render time for recent hits.

## Projects, storage and updates

- **Projects.** Versioned JSON (`beatbox.project`, version 2; version 1 files open and are upgraded on load) with validated writes, a last-good `.bak` copy and autosave when the app is backgrounded.
- **Presets.** Small JSON files (`beatbox.preset`, version 1) stored beside your projects.
- **Storage.** Choose where Beatbox keeps projects, presets, imported sounds and exports: **App storage** (private internal), **SD card (app folder)** when a removable card is present, or **Choose a folder…** through Android's Storage Access Framework. Switching copies existing data to the new location and rolls back if a write fails. With app storage selected, exported WAVs are also published to `Music/Beatbox` so they appear in file managers and music apps.
- **Updates.** Beatbox checks `https://api.github.com/repos/1738cordless/beatbox/releases/latest` at most once every 12 hours, and on demand from the project menu. After you confirm a download, the APK is checked for package name `com.beatbox.app`, a higher version code and the same signing certificate before Android's installer is opened.

To publish an update, bump `versionCode` / `versionName` in `app/build.gradle.kts`, build the signed release APK, and create a GitHub Release whose tag is the version (for example `v2.1.0`) with the APK attached. The release body is shown in the in-app update screen.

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
# JVM unit tests + Robolectric UI tests (38 tests, controller-driven)
./gradlew :app:testDebugUnitTest

# Native engine tests on the host
clang++ -O2 -std=c++17 -I app/src/main/cpp tools/engine_host_test.cpp app/src/main/cpp/core/engine_core.cpp -o build/host/engine_host_test
./build/host/engine_host_test
```

The host harness covers tick-to-frame accuracy across variable callback sizes, the limiter ceiling on dense patterns, choke and stop fades, swing, row setup parameters, slide/808 sequencing, pattern/song mode and offline rendering. The Robolectric suite drives the real Activity with `dispatchKeyEvent` to build beats, record on pads, save and apply presets, edit the 808 roll and arrangement, mix and export.

## Project layout

```
app/src/main/cpp/          C++ audio engine
  core/engine_core.*       Mixer, sequencer, limiter (no Android dependencies)
  oboe_bridge.*            Oboe stream, device loss and reconnect handling
  jni_bridge.cpp           Narrow JNI surface
app/src/main/java/com/beatbox/app/
  audio/                   Engine interface + JNI wrapper, WAV codec, sound library
  input/                   Controller key/axis normalization
  model/                   Project/pattern/preset model, JSON codecs, stores
  storage/                 Pluggable data stores (filesystem + SAF)
  updater/                 GitHub release check, download, signature check
  ui/                      Compose screens, overlays, view model
app/src/main/assets/kit/   Ten built-in sounds (CC0) + kit.json
app/src/test/              Unit and Robolectric UI tests
tools/                     Kit synthesis script and engine host tests
docs/screenshots/          Screenshots rendered by the Robolectric tests
```

## Sound provenance

All ten built-in sounds are synthesized from scratch by `tools/make_kit.py` using sine/noise oscillators, envelopes and filters. No third-party samples are included. The kit is released under CC0 1.0; see `app/src/main/assets/kit/PROVENANCE.txt`. Imported sounds remain yours — Beatbox stores a copy and never edits the original.

## Licence

MIT — see [LICENSE](LICENSE). Oboe is Apache 2.0; Jetpack Compose and Kotlin are under their respective Apache 2.0 licences.
