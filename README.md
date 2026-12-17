# Beatbox

**A controller-first beat machine for Android handhelds.**

Beatbox is a native Android drum machine built for handheld gaming devices: six sound rows, a 16-step grid, per-hit velocity and pitch, swing, WAV kit import, project saving, and offline WAV export — all driven from the D-pad and face buttons. Touch is never required to make a beat.

[![Release](https://img.shields.io/badge/release-v1.0.0-f2a33a)](https://github.com/1738cordless/beatbox/releases/latest)
[![Android](https://img.shields.io/badge/Android-8.0%2B-3ddc84)](#installation)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.1-7f52ff)](https://kotlinlang.org)
[![C++ / Oboe](https://img.shields.io/badge/engine-C%2B%2B%20%2B%20Oboe-00599c)](https://github.com/google/oboe)
[![License](https://img.shields.io/badge/license-MIT-8c949d)](LICENSE)

![Beatbox beat screen](docs/screenshots/beat.png)

## What's in 1.0.0

**Beat screen**
- Six rows per kit: kick, snare, clap, closed hat, open hat, 808 — the kit sounds are original, synthesized CC0 one-shots.
- 16-step grid with a 96 PPQ tick clock, per-hit velocity (10–150%), pitch (±24 semitones) and swing (50–75%).
- Transport, tempo (40–240 BPM) and swing are reachable from the D-pad without leaving the grid.
- Undo/redo, pattern copy/paste and one-beat jumps on the L2 layer.
- Row menu for mute and clear.

**Sound**
- Real-time engine written in C++ on Oboe: low-latency output request (exclusive mode first, then shared, then shared without the low-latency hint), float32 mixing, 32 preallocated voices.
- Closed hat chokes open hat; 808 is monophonic with a click-free retrigger.
- Half-millisecond de-click ramps on voice starts, 4.5 ms choke fades, 8 ms transport-stop fades, and a 3 ms look-ahead limiter with a -1 dBFS ceiling.
- Events are scheduled with absolute tick-to-frame math, so timing does not drift or depend on the UI thread.
- Automatic stream recovery when the audio route disappears, with engine state and input-to-render timing shown under **Engine status**.

**Kit**
- Built-in core kit plus imported WAVs (8/16/24/32-bit PCM, 32/64-bit float, WAVE_FORMAT_EXTENSIBLE, up to 8 channels, up to 30 s). Imports are copied into app-managed storage; originals are never modified.
- Controller-driven browser with instant preview, assign-to-row, and system file picker for imports.

**Projects and export**
- Versioned JSON projects (format `beatbox.project`, version 1) with validated writes, a `.bak` last-good copy and automatic recovery.
- Autosave on backgrounding — the current beat comes back after the app is killed.
- Offline WAV export of four bars plus a tail, rendered by the same engine that plays live: 16-bit stereo at the device rate.
- Full in-app naming with an on-screen character grid, so saving never needs a keyboard.

**Storage and updates**
- Choose where Beatbox keeps projects, imported sounds and exports: private app storage, an app folder on a removable SD card, or any folder chosen with Android's system picker. Existing data is copied across when you switch.
- Built-in update check against GitHub Releases, at most once every 12 hours and on demand from the project menu. Downloads run only after you confirm, and the APK is checked for package name, newer version code and the same signing certificate before the Android installer is opened.

## Installation

1. Download `Beatbox-1.0.0.apk` from the [Releases page](https://github.com/1738cordless/beatbox/releases/latest).
2. Copy it to the handheld (or download it on the device).
3. Open the file. Android will ask to allow installs from the app you used to open it — allow it for that app, then tap **Install**.
4. Connect a controller (Bluetooth or USB). Beatbox reads standard HID gamepad buttons, D-pad hat axes and the L2/R2 analog triggers.

Requirements: Android 8.0 (API 26) or newer, 48 kHz-capable stereo output, a gamepad. The APK includes `arm64-v8a`, `armeabi-v7a` and `x86_64` builds of the engine.

No account, no analytics, no network access is needed to make beats. The only network use is the optional update check, and the only permissions requested are internet access and permission to hand an update APK to Android's installer.

## Controls

| Input | Action |
|---|---|
| D-pad | Move the cursor on the grid. Up from the top row selects **Tempo**, up again selects **Swing**. |
| A | Add or remove the hit under the cursor. Pressing A on an empty cell previews the sound immediately. |
| Hold A + ▲▼ | Raise/lower the selected hit's velocity. L2 for coarse steps. |
| Hold A + ◀▶ | Lower/raise the selected hit's pitch in semitones. L2 for octave steps. |
| Start | Play / stop the loop. |
| X | Open the kit browser on the cursor's row. |
| Y | Row menu: mute/unmute, clear row. |
| L1 / R1 | Switch between Beat and Kit screens. |
| Select | Project menu (save, save as, open, export WAV, storage location, updates, engine status, help). |
| B | Back / close. Cancels a held edit without toggling the cell. |
| L2 + B / L2 + A | Undo / redo. |
| L2 + X / L2 + Y | Copy / paste the pattern. |
| L2 + ◀▶ | Jump one beat. |
| L2 (on tempo/swing) | Adjust by 5 instead of 1. |

**Kit screen:** ▲▼ previews sounds, A assigns the selected sound to the row and returns to the beat, X opens the system file picker to import a WAV, B goes back.

**Name editor:** D-pad moves over the character grid, A types, X deletes, Y adds a space, Start saves, B cancels.

**Overlays:** ▲▼ moves, A confirms, B closes, X deletes a project in the project list; confirmation dialogs default to **Cancel**.

Controllers that report the D-pad as hat axes or L2/R2 as analog triggers are normalized into the same logical buttons, with hysteresis and de-duplication so a single press cannot fire twice. Repeated key events are ignored for everything except movement and held edits.

## Storage

Beatbox writes only to locations you choose:

- **App storage** (default) — the app's private internal files directory.
- **SD card (app folder)** — `Android/data/com.beatbox.app/files/Beatbox` on the removable card, when one is present.
- **Choose a folder…** — any folder picked through Android's Storage Access Framework, including SD cards and USB drives. The permission persists across reboots.

Switching copies existing projects, sounds and exports to the new location. With app storage selected, exported WAVs are also published to `Music/Beatbox` so they show up in file managers and music apps (on Android 8–9 they are written to the app's external Music folder instead).

## Updates

The app checks `https://api.github.com/repos/1738cordless/beatbox/releases/latest`.

- If the latest release is newer than the installed version, **Check for updates** shows the release notes and download size.
- After you confirm, the APK downloads into app-private storage and is verified: package name must be `com.beatbox.app`, the version code must be higher than the installed build, and the signing certificate must match the installed app.
- Android's own installer then asks for confirmation. If "Install unknown apps" is not yet allowed for Beatbox, the app opens that settings page for you.

To publish an update: bump `versionCode` / `versionName` in `app/build.gradle.kts`, build a signed release APK, and publish a GitHub Release whose tag is the version (for example `v1.1.0`) with the APK attached. The release body appears in the in-app update screen.

## Build from source

Prerequisites:

- JDK 17
- Android SDK with platform 35 and build-tools 35
- Android NDK `28.2.13676358`
- CMake `3.22.1` (installed through the SDK, or on `PATH`)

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

Without that file, `assembleRelease` falls back to the debug signing configuration so the release variant still builds locally. Do not ship builds signed with a throwaway key if you intend to distribute updates — Android only installs an update signed with the same certificate as the installed app.

**Tests**

```bash
# JVM + Robolectric UI tests (33 tests)
./gradlew :app:testDebugUnitTest

# Native engine tests on the host (scheduling accuracy, limiter, choke, click checks)
clang++ -O2 -std=c++17 -I app/src/main/cpp tools/engine_host_test.cpp app/src/main/cpp/core/engine_core.cpp -o build/host/engine_host_test
./build/host/engine_host_test
```

The host harness checks 384 rendered onsets against independent tick-to-frame math (worst deviation 0.48 frames offline, 0.46 frames across variable callback sizes), verifies the limiter ceiling under a six-row dense pattern, and asserts click-free retrigger, choke and stop fades.

## Project layout

```
app/src/main/cpp/          C++ audio engine
  core/engine_core.*       Mixer, sequencer, limiter (no Android dependencies)
  oboe_bridge.*            Oboe stream, device loss and reconnect handling
  jni_bridge.cpp           Narrow JNI surface
app/src/main/java/com/beatbox/app/
  audio/                   JNI wrapper, WAV codec, sound library
  input/                   Controller key/axis normalization
  model/                   Pattern/project model, JSON codec, project store
  storage/                 Pluggable data stores (filesystem + SAF)
  updater/                 GitHub release check, download, signature check
  ui/                      Compose screens, overlays, view model
app/src/main/assets/kit/   Built-in kick, snare, clap, hats, 808 (CC0)
app/src/test/              Unit and Robolectric UI tests
tools/                     Kit synthesis script and engine host tests
docs/screenshots/          Screenshots rendered by the Robolectric tests
```

## Sound provenance

All six built-in sounds are synthesized from scratch by `tools/make_kit.py` using sine/noise oscillators, envelopes and filters. No third-party samples are included. The sounds are released under CC0 1.0; see `app/src/main/assets/kit/PROVENANCE.txt`. Imported sounds remain yours — Beatbox stores a copy and never edits the original.

## Licence

MIT — see [LICENSE](LICENSE). Oboe is Apache 2.0; Jetpack Compose and Kotlin are under their respective Apache 2.0 licences.
