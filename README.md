# Tarmac

Tarmac is an **AirPlay screen mirroring receiver for Android TV**. Select it from Screen Mirroring on your Mac to mirror the desktop or use the TV as a separate display.

The receiver accepts H.264 and HEVC. Resolution, frame rate, HDR10 metadata and hardware tunneling depend on the sender and TV. Direct AirPlay Video playback is currently disabled. To show a video, mirror the screen.

[Download the latest signed APK](https://github.com/llmassisted/tarmac/releases/latest).

## Architecture

```
Android TV app (Kotlin + Leanback)
  └─ TarmacService (foreground)
       └─ JNI → native AirPlay server (UxPlay lib/)
            └─ MediaCodec (tunneled) + AudioTrack
```

The AirPlay protocol stack is [UxPlay](https://github.com/FDH2/UxPlay)'s `lib/` directory (RTSP + RAOP + FairPlay SAP + pair-setup), pulled in as a git subtree. UxPlay's GStreamer-based renderers are replaced with Android `MediaCodec` and `AudioTrack` to get hardware A/V sync, low latency, and HDR passthrough.

## Build

Requires Android Studio Hedgehog (2023.1.1) or newer, NDK 26.3.11579264, CMake 3.22. The native RAOP/RTSP protocol stack (UxPlay's `lib/`) and libplist are vendored under `native/`, and OpenSSL ships via a prefab AAR — no subtree pull is needed.

```sh
# Debug build (Android Studio debug keystore; fine for local install):
./gradlew :app:assembleDebug

# Install on a connected Android TV device:
./gradlew :app:installDebug
```

### Release build

A release build is signed with a keystore referenced from `~/.gradle/gradle.properties` (or `-P` flags). Missing properties cleanly degrade to an unsigned APK.

```properties
# ~/.gradle/gradle.properties
TARMAC_RELEASE_STORE_FILE=/absolute/path/to/tarmac-release.jks
TARMAC_RELEASE_STORE_PASSWORD=...
TARMAC_RELEASE_KEY_ALIAS=tarmac
TARMAC_RELEASE_KEY_PASSWORD=...
```

```sh
./gradlew :app:assembleRelease
# → app/build/outputs/apk/release/app-release.apk (signed, APK Signature Scheme v2)
```

## Install / sideload

Grab the signed APK from the [latest release](https://github.com/llmassisted/tarmac/releases/latest) and sideload it:

```sh
adb install -r path/to/downloaded.apk
```

Or, for a local debug build:

```sh
adb install app/build/outputs/apk/debug/app-debug.apk
```

Open Tarmac on the TV. It uses the TV’s device name for Bonjour discovery and falls back to `Tarmac`. You can change the name in Settings. On your Mac, open **Control Center → Screen Mirroring**, select that name, and enter the on-screen PIN.

For extended desktop, open the Screen Mirroring submenu again while mirroring and choose **Use As Separate Display**.

## Diagnostics

Starting in v1.0.27, press the center button on the TV remote while mirroring to toggle decoder statistics. The overlay starts hidden in release builds. The service report omits pairing PINs.

```sh
# Full diagnostics report (sessions, codec stats, wake-lock state, network callback):
adb shell dumpsys activity service com.tarmac/.service.TarmacService

# Debug builds only. The private broadcast may be rejected for the ADB shell.
adb shell am broadcast -p com.tarmac -a com.tarmac.action.DUMP_STATS
```

StrictMode thread + VM policies are installed on debuggable builds so disk/network on main, leaked closables, and activity leaks show up in logcat.

## Known issues

A user reported that picture and sound freeze together after 30–35 seconds in v1.0.25 through v1.0.27. Version 1.0.28 preserves compressed frames during queue overload. The overlay distinguishes skipped presentations (skip) from discarded input (drop). The [mirroring review](MIRRORING_REVIEW.md) covers reproduced connection handling errors, v1.0.27 changes and the on-TV test plan. The exact trigger on the affected TV remains unconfirmed.

### Remaining (deliberate deferrals)

- **MEDIUM (bounded)** — NTP/PTS timing uses `CLOCK_REALTIME`
  (`native/libairplay/lib/raop_ntp.c:504`); a system clock step causes a one-time
  judder burst, not a permanent freeze (the pacing anchor re-anchors). Wants a
  monotonic clock for the local pacing timeline — a wall-vs-monotonic split
  across the JNI boundary.

### By design (not bugs)

- `AudioPipeline` uses `WRITE_BLOCKING` deliberately (back-pressures decode rather
  than dropping PCM). Only revisit as part of a receive/playback decoupling refactor.

## License

**GPL-3.0-only.** UxPlay is GPL-3.0, so any build that includes the subtree must also be distributed under GPL-3.0. The UI/service layers (Kotlin code in `app/`) are GPL-3.0 for consistency.

See [LICENSE](LICENSE) for the full text.

## Status

- [x] Phase 1 — Android TV scaffolding + native build skeleton
- [x] Phase 2 — JNI bridge, MediaCodec video, AudioTrack audio, Bonjour
- [x] Phase 3 — Leanback UX (pairing PIN, status, settings)
- [ ] Phase 4 — Extended display is implemented. Direct AirPlay Video remains disabled.
- [x] Phase 5a — 4K HEVC + HDR10 static metadata + tunneled playback
- [x] Phase 5b — Endurance hardening (session-scoped wake-lock, Wi-Fi roam recovery, pipeline fault self-healing, JNI callback lifecycle safety, dumpsys + adb diagnostics)
