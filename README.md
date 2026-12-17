# Beatbox

**A controller-first beat machine for Android handhelds.**

Beatbox is a native Android drum machine made for handheld gaming devices: eight sound tracks, 16-step patterns, eight pattern slots, a playlist arranger, performance pads, a per-track sound editor with presets, a piano roll on **every** track, an eight-channel mixer, drum-kit ZIP libraries and an accent colour you choose in Settings — all driven from the D-pad, left stick, face buttons and shoulders. Touch is never required to make a beat.

[![Release](https://img.shields.io/badge/release-v2.3.0-c8ced6)](https://github.com/1738cordless/beatbox/releases/latest)
[![Android](https://img.shields.io/badge/Android-8.0%2B-3ddc84)](#installation)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.1-7f52ff)](https://kotlinlang.org)
[![C++ / Oboe](https://img.shields.io/badge/engine-C%2B%2B%20%2B%20Oboe-00599c)](https://github.com/google/oboe)
[![License](https://img.shields.io/badge/license-MIT-8c949d)](LICENSE)

![Beatbox Beat screen](docs/screenshots/beat.png)

## What's new in 2.3.0

**Black and white, clean and calm — plus your kits and your accent colour.**

- **One look: black & white.** The chrome finish is gone. Near-black surfaces, flat panels, crisp white type and thin neutral borders; colour is used only for the accent. Screen headings are solid ink, controls are flat, and selected / focused / playing states are carried by the accent fill and brightness so they read in grayscale too.
- **Settings page with accent colour.** A new **SETTINGS** tab (in the tab rail and the tab drawer). `◀ ▶` cycles the accent through White (default), Silver, Amber, Orange, Red, Pink, Violet, Blue, Cyan, Green and Lime; the whole interface updates live and the choice is saved. Everything that isn't the accent stays black and white. Settings also holds the kits folder, rescan, kit import, storage location, update check, Quick start and help.
- **Drum-kit ZIPs are first-class kits.** Import a `.zip` drum kit (`X` on Kits or Settings ▸ Import kit) — every WAV inside it, including in subfolders, becomes a sound in a new named kit. The archive is validated first: WAVs must decode, path-traversal entries are rejected, and limits apply (64 sounds, 12 MB per WAV, 80 MB per kit). Re-importing a ZIP with the same file name updates that kit in place and keeps project assignments. Folders in the ZIP become part of the sound's name only through the file name, e.g. `Drums/Kick_Deep.wav` → **Kick Deep**.
- **A kits folder Beatbox loads from.** Beatbox owns a drop folder, `Kit Zips` (inside the app's external files folder), and you can also pick **any** folder with the system folder picker (Settings ▸ Kits folder… or Kits ▸ Y ▸ Kits folder…). Every `.zip` in that folder is loaded automatically on start-up and when you press **Rescan kits folder**. Drop a new ZIP in, rescan, and it appears on the Kits screen. Unchanged folders are skipped, so later launches are instant.
- **New Kits screen.** Three columns: the eight **tracks** with their assigned sounds, the **kits** (Beatbox, Imported WAVs, plus each installed ZIP kit with its sound count), and the **sound library** for the selected kit. `◀ ▶` switches kit, `▲ ▼` moves through the kit's sounds with preview on the move, `A` assigns the sound to the selected track and returns to Beat, `X` imports a kit ZIP, `Y` opens the kit menu (import ZIP, import WAVs, kits folder, rescan, delete kit).
- **Kit menu and deletion.** Installed kits can be deleted from the kit menu; tracks that were using a deleted sound fall back to the kit defaults with a clear message. The built-in Beatbox kit and loose imported WAVs stay protected.
- **Sound editor, Roll, Playlist, Mixer, Pads, Beat** all keep their full functionality in the new flat style; every control binding is unchanged.
- **Update card on launch** (from 2.2.x) stays: when a newer GitHub release exists, a clean card opens on start-up with the version, notes and `A` Update now / `B` Not now.

Everything from 2.1.0 and 2.0.0 is still here: tab drawer, multi-WAV import, shared library, presets, storage locations, playlist playback/export, per-track piano-roll notes, left-stick support, Back-button menu, and the Oboe audio engine.

## Screens

| | |
|:--:|:--:|
| ![Settings](docs/screenshots/settings.png) | ![Settings — Blue accent](docs/screenshots/settings-blue.png) |
| **Settings** — accent colour swatches and general actions | **Blue accent** — the only colour in the app changes live |
| ![Kits](docs/screenshots/kit.png) | ![Tab drawer](docs/screenshots/drawer.png) |
| **Kits** — tracks, kits and the selected kit's sounds | **Tab drawer** — `SELECT`; every screen and project action in one place |
| ![Piano roll](docs/screenshots/roll-track.png) | ![Quick start](docs/screenshots/quickstart.png) |
| **Piano roll** — per-track notes; `L2 + ▲▼` switches track | **Quick start** — shown once on first launch, reopenable from the drawer |
| ![Playlist](docs/screenshots/song.png) | ![Mixer](docs/screenshots/mixer.png) |
| **Playlist** — two-row bar timeline, pattern rack, guide line | **Mixer** — level, pan, mute/solo and live meters per track |
| ![Pads](docs/screenshots/pads.png) | ![Sound editor](docs/screenshots/sound.png) |
| **Pads** (`R2`) — bank A plays the eight tracks, `L2` for bank B | **Sound editor** — key & tone for the selected track only |
| ![Update card](docs/screenshots/update.png) | ![Storage location](docs/screenshots/storage.png) |
| **Update card** — opens on launch when a newer release exists | **Storage location** — internal, SD card app folder, or a SAF folder |

## Installation

1. Download `Beatbox-2.3.0.apk` from the [Releases page](https://github.com/1738cordless/beatbox/releases/latest).
2. Copy it to the handheld (or download it on the device).
3. Open the file. Android will ask to allow installs from the app you used to open it — allow it for that app, then tap **Install**.
4. Connect a controller (Bluetooth or USB). Beatbox reads standard HID gamepad buttons, D-pad hat axes, L2/R2 analog triggers and the left analog stick.

The APK is signed with the same release key as 1.0.0 through 2.2.0 (APK Signature Scheme v2/v3), so it installs over earlier versions and keeps saved projects and kits. The SHA-256 is printed in the release notes and in `checksums.txt` on the release page. The installed version is shown next to the BEATBOX wordmark in the top bar.

Requirements: Android 8.0 (API 26) or newer, a gamepad, and an audio output. The APK includes `arm64-v8a`, `armeabi-v7a` and `x86_64` builds of the engine.

No account, no analytics, no network access is needed to make beats. The only network use is the optional update check; permissions are internet access and the ability to hand an update APK to Android's installer.

## Drum kits and the kits folder

**What a kit ZIP looks like.** Any `.zip` with WAV files inside — folders are fine:

```
My Kit/
  Kick_Deep.wav
  Snare/Clap_Tight.wav
  readme.txt        (ignored)
```

Installing it creates a kit named after the ZIP file (`My Kit`) with sounds **Kick Deep** and **Clap Tight**. Up to 64 valid WAVs per kit; WAVs must be uncompressed PCM / float up to 30 seconds; invalid files are skipped and reported. Non-audio files, hidden files and `__MACOSX` entries are ignored.

**Ways to add kits**

| Where | What it does |
|---|---|
| Kits screen ▸ `X` | Opens the file picker; pick one or more `.zip` kits. Each is installed as its own kit and selected. |
| Kits screen ▸ `Y` ▸ Import kit (.zip)… | Same importer from the kit menu. |
| Settings ▸ Import kit (.zip)… or drawer ▸ Import kit (.zip)… | Same importer from anywhere. |
| Kits folder | Drop `.zip` files into the kits folder; Beatbox loads every ZIP it finds on start-up and on **Rescan kits folder**. |

**The kits folder.** By default Beatbox uses its own `Kit Zips` folder inside the app's external files directory (`Android/data/com.beatbox.app/files/Kit Zips`). To use any folder you like — for example `Download/Beatbox Kits` or a folder on the SD card — choose **Settings ▸ Kits folder…** (or Kits ▸ `Y` ▸ Kits folder…) and pick it with the system folder picker; Beatbox remembers the grant and scans that folder instead. The currently active folder is shown next to **Kits folder…** in Settings and in the kit menu. **Rescan kits folder** re-reads it immediately; unchanged folders are skipped.

**Managing kits on the Kits screen**

| Input | Action |
|---|---|
| ◀ ▶ | Switch kit (Beatbox, Imported WAVs, and every installed ZIP kit) — previews the new kit's first sound |
| ▲ ▼ | Move through the selected kit's sounds; previews as you move |
| A | Assign the selected sound to the selected track and return to Beat |
| X | Import kit (.zip)… through the system file picker |
| Y | Kit menu: Import kit (.zip)…, Import WAV files…, Kits folder…, Rescan kits folder, Delete this kit, Close |
| B | Back to Beat |

Re-importing a ZIP with the same file name replaces that kit in place (sound ids are stable, so tracks already using its sounds keep them). If you overwrite a ZIP in the kits folder with an updated copy, the next rescan updates the kit the same way. Deleting a kit removes its sounds from the library; any track that used one of them falls back to the kit default and says so.

## Controls

### Global

| Input | Action |
|---|---|
| SELECT | Open / close the tab drawer (screens, new/open project, import WAVs / kit ZIP, project menu, quick start, help) |
| Handheld Back button | Open the project menu, or close the current overlay / drawer |
| B | Back to Beat, cancel a held edit, close an overlay. Never opens a menu or exits the app |
| L1 / R1 | Previous / next screen: Beat → Sound → Piano Roll → Playlist → Mixer → Kits → Settings |
| R2 | Pad mode on / off (returns to the previous screen) |
| Start | Play / stop. On the Playlist screen: play the arrangement from bar 1 |
| L2 + Start | Switch playback between the pattern loop and the playlist |
| L2 + B / L2 + A | Undo / redo (40 steps) |
| L2 + X / L2 + Y | Copy / paste the whole pattern (L2 + Y on the Sound screen loads a preset) |
| L2 + ▲▼ | Switch pattern slot (A–H); on the **Piano Roll** screen it switches the roll's track instead |
| L2 + ◀▶ | Coarse adjustment (tempo, swing, sound parameters, note edits); pan in the Mixer; jump 4 steps on Beat / Piano Roll |
| Left stick | Works everywhere the D-pad does, with its own auto-repeat |

### Beat

| Input | Action |
|---|---|
| D-pad | Move the cell cursor across the 8 tracks and 16 steps (one step per press) |
| A | Add / remove a hit. An empty cell previews the track's sound on press |
| Hold A + ▲▼ | Raise / lower the hit's velocity (10–150%); L2 for 20% steps |
| Hold A + ◀▶ | Transpose the hit (±24 semitones); L2 for octave steps. Transposed hits show their offset on the grid |
| X | Open Kits for the cursor's track |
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

### Piano Roll (every track)

| Input | Action |
|---|---|
| ◀▶ | Move by step (one step per press); ▲▼ changes key (±12 semitones, note name shown) |
| A | Add a note on the cursor's step, or remove the note there (for the selected track) |
| Hold A + ◀▶ | Change note length (steps); L2 for four-step jumps |
| Hold A + ▲▼ | Change note velocity; L2 for 20% steps |
| X | Toggle slide on the note under the cursor (808 track only) |
| Y | Clear this track's roll (other tracks keep their notes) |
| L2 + ▲▼ | Switch the roll to the previous / next track — the header names it, e.g. `PIANO ROLL · 808 ROLL · SNARE · TRACK 2 OF 8` |
| L2 + ◀▶ | Jump four steps |

Each of the 8 tracks has its own independent notes per pattern. On the **808 track** (row 6 by default) notes are gated and loop while held; slide notes glide into the next note without retriggering. On the other tracks a note fires a one-shot hit at its step with the track's sound, its key/param pitch plus the note's semitone offset (so you can pitch a snare, clap or hat over the bar); length and slide do not apply there.

### Playlist

| Input | Action |
|---|---|
| ◀▶ | Move through the bar slots |
| ▲▼ | Change the pattern placed on the selected bar (cycles empty, A–H) |
| A | Empty bar: place the active pattern. Filled bar: select that block's pattern for editing |
| X | Clear the selected bar |
| Y | Clear the whole playlist |
| Start | Play the playlist from bar 1 / stop |

`L2 + ▲▼` switches the active pattern on the other screens; use it on the Mixer or Beat before returning to the Playlist to choose what `A` places. The guide line under the timeline always states what `A` will do on the selected bar.

### Mixer

| Input | Action |
|---|---|
| ▲▼ | Select a track |
| ◀▶ | Level (0–1.5) |
| L2 + ◀▶ | Pan (L 100% – C – R 100%) |
| A | Mute / unmute |
| X | Solo / unsolo |
| Y | Reset the track's level, pan, mute and solo |

### Settings

| Input | Action |
|---|---|
| ▲▼ | Move between the accent colour row and the general actions |
| ◀▶ | On the accent row: change the accent colour live (White, Silver, Amber, Orange, Red, Pink, Violet, Blue, Cyan, Green, Lime) |
| A | On the accent row: next colour. On an action: open it (Kits folder…, Rescan kits folder, Import kit (.zip)…, Storage location…, Check for updates…, Quick start, Controls & help) |
| B | Back to Beat |

### Overlays

▲▼ moves, A confirms, B closes, and confirmation dialogs always open on **Cancel**. In the name editor the D-pad moves over the character grid, A types, X deletes, Y adds a space and Start saves. In the project list X deletes the selected project. The project menu (handheld Back button) holds Save, Save as…, Open project…, New project, Import sounds…, Export WAV, Storage location…, Check for updates, Engine status and Controls & help. The Quick start card is readable and dismissible with `A` even while audio is starting or in error.

Controllers that report the D-pad as hat axes, L2/R2 as analog triggers, or the left stick as X/Y axes are normalized into the same logical buttons. Every source is tracked separately with hysteresis so a press cannot fire twice or release early. Held state is cleared on disconnect, background and focus loss.

## Audio engine

- **Scheduling.** 96 PPQ, 24 ticks per 16th, 384-tick bar loop. Events are placed with absolute tick-to-frame math on the negotiated sample rate, so variable callback sizes and tempo changes do not drift or slide against the UI.
- **Playback.** Oboe callback mode: exclusive + low-latency requested first, then shared + low-latency, then shared without the hint. 32 preallocated voices, 64 sound slots, a lock-free trigger queue, float32 mixing and a final look-ahead limiter with a −1 dBFS ceiling.
- **Voice handling.** Hits keep their transient: 0.5 ms start ramp, 4.5 ms choke fade for the closed/open hat group, 8 ms transport-stop fade, 2.7 ms end fade. Sound replacement, preset loads and resampling happen outside the audio callback.
- **Per-track notes.** Every note carries a track index. Gated notes (808 track) hold and release with loop-while-held; notes on other tracks schedule one-shot hits at the note-on frame with the track's gain, pan, mute and pitch parameters plus the note's own semitone and velocity. Both the real-time and offline paths share the same scheduling code.
- **Offline render.** Export reuses the same core with a 1.5 s tail, written as 16-bit stereo PCM at the device sample rate. When playlist playback is active the arrangement is rendered once; otherwise four bars of the active pattern.
- **Recovery.** Device loss or a route change rebuilds the stream and reapplies the row setup; a sample-rate change reloads the kit. **Engine status** (project menu) shows the granted rate, shared/exclusive mode, burst size, buffer length, xrun count and the measured input-to-render time for recent hits.

## Projects, storage and updates

- **Projects.** Versioned JSON (`beatbox.project`, version 3; 1.0.0 and 2.x files open and are upgraded on load — notes from older projects default to the 808 track) with validated writes, a last-good `.bak` copy and autosave when the app is backgrounded.
- **Presets.** Small JSON files (`beatbox.preset`, version 1) stored beside your projects.
- **Storage.** Choose where Beatbox keeps projects, presets, imported sounds, kits and exports: **App storage** (private internal), **SD card (app folder)** when a removable card is present, or **Choose a folder…** through Android's Storage Access Framework. Switching copies projects, presets, sounds, kits and exports to the new location and rolls back if a write fails. With app storage selected, exported WAVs are also published to `Music/Beatbox` so they appear in file managers and music apps.
- **Kit library.** The Beatbox kit ships in the APK; imported WAVs and installed ZIP kits are stored once in the active storage and referenced by every project. Every sound is available to Bank B pads and any track assignment.
- **Updates.** Beatbox checks `https://api.github.com/repos/1738cordless/beatbox/releases/latest` at launch (at most once every 12 hours) and on demand from Settings or the project menu. When a newer release exists, an update card opens on launch with the version, size and release notes: `A` downloads it, `B` dismisses it (it stays available in Settings / Project menu ▸ Check for updates), and after the download the APK is checked for package name `com.beatbox.app`, a higher version code and the same signing certificate before Android's installer is opened.

To publish an update, bump `versionCode` / `versionName` in `app/build.gradle.kts`, build the signed release APK, and create a GitHub Release whose tag is the version (for example `v2.3.0`) with the APK attached. The release body is shown in the in-app update screen.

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
# JVM unit tests + Robolectric UI tests (51 tests, controller-driven)
./gradlew :app:testDebugUnitTest

# Native engine tests on the host
clang++ -O2 -std=c++17 -I app/src/main/cpp tools/engine_host_test.cpp app/src/main/cpp/core/engine_core.cpp -o build/host/engine_host_test
./build/host/engine_host_test
```

The host harness covers tick-to-frame accuracy across variable callback sizes, the limiter ceiling on dense patterns, choke and stop fades, swing, row setup parameters, slide/808 sequencing, per-track piano-roll notes (one-shot notes on drum rows, mixed-track bars, malformed input), pattern/song mode and offline rendering. The Robolectric suite drives the real Activity with `dispatchKeyEvent` to dismiss Quick start, build beats, tune BPM/swing, test the drawer, change the accent in Settings, import a kit ZIP, scan the kits folder, delete an installed kit, record on pads, save and apply presets, edit per-track rolls, arrange and play the playlist, mix, export, exercise the launch update card with a fake updater, and verify that the handheld Back button opens the project menu while B does not. It also renders the screenshots in `docs/screenshots/`. The pure-JVM `KitZipTest` covers ZIP parsing, traversal rejection, name cleaning and error reporting.

## Project layout

```
app/src/main/cpp/          C++ audio engine
  core/engine_core.*       Mixer, sequencer, limiter (no Android dependencies)
  oboe_bridge.*            Oboe stream, device loss and reconnect handling
  jni_bridge.cpp           Narrow JNI surface
app/src/main/java/com/beatbox/app/
  audio/                   Engine interface + JNI wrapper, WAV codec, sound library (kits), ZIP kit parser, kits folder
  input/                   Controller key/axis/stick normalization
  model/                   Project/pattern/preset model, JSON codecs, stores
  storage/                 Pluggable data stores (filesystem + SAF), accent and kits-folder prefs
  updater/                 GitHub release check, download, signature check
  ui/                      Compose screens (Beat, Pads, Sound, Roll, Playlist, Mixer, Kits, Settings), flat theme, overlays, view model
app/src/main/assets/kit/   Ten built-in sounds (CC0) + kit.json
app/src/test/              Unit and Robolectric UI tests
tools/                     Kit synthesis script and engine host tests
docs/screenshots/          Screenshots rendered by the Robolectric tests
```

## Sound provenance

All ten built-in sounds are synthesized from scratch by `tools/make_kit.py` using sine/noise oscillators, envelopes and filters. No third-party samples are included. The kit is released under CC0 1.0; see `app/src/main/assets/kit/PROVENANCE.txt`. Imported sounds and kits remain yours — Beatbox stores a copy and never edits your original files.

## Licence

MIT — see [LICENSE](LICENSE). Oboe is Apache 2.0; Jetpack Compose and Kotlin are under their respective Apache 2.0 licences.
