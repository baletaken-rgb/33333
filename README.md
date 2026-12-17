# CallVault: no-root call recorder for Pixel 10 Pro / Android 17

Kotlin, Jetpack Compose, Material 3, Clean Architecture + MVVM, StateFlow/Coroutines, Room, DataStore.
`compileSdk = 37`, `targetSdk = 37`, `minSdk = 33`.

> Status: written without access to an Android SDK, so it has **not been compiled or run**.
> Open it in Android Studio, let it sync, and expect to fix a few version or import nits (see "First build").

## How it handles the no-root / Android 17 / regional constraints

| Constraint | What the app does |
|---|---|
| Call stream (`VOICE_CALL`, `VOICE_UPLINK`, `VOICE_DOWNLINK`) needs `CAPTURE_AUDIO_OUTPUT`, which only system apps get | Never requested. The **Capability Probe** tries to open each source with `AudioRecord` (it never records) and reports `Works / Needs permission / Blocked by Android / Not supported`. If a device ever allows a call source, it is used. |
| Third-party apps are often fed silence from the mic during a call | The service watches mic amplitude. About 8 s of digital silence while a call is active raises a "Android may be muting the mic" banner with speakerphone guidance. |
| Starting a microphone foreground service from the background is blocked | Recording is always started from the visible UI; the service promotes itself to foreground immediately with type `microphone`. |
| Fallback modes | Preferred source, then `MIC → VOICE_RECOGNITION → VOICE_COMMUNICATION → UNPROCESSED`. Fallback can be turned off, in which case the Live screen explains why recording is blocked. |
| Call tracking without privileged APIs | `TelephonyCallback` (READ_PHONE_STATE) infers incoming/outgoing; READ_CALL_LOG adds number + cached name after the call. Both are optional. |
| Regional rules | `RegionPolicies` (domain layer) maps the network/SIM/locale country to a notice tier. First recording requires a consent acknowledgement; stricter regions get an extra banner. **The country table is a placeholder: have counsel review it.** |

No root, no ADB/Shizuku, no accessibility-service tricks, no system signature. Pixel's own Phone app has built-in call recording in some regions; CallVault does not try to replace or bypass it.

## Architecture

```
domain/   pure Kotlin (unit-tested): models, repository interfaces, use cases
          CapabilityEvaluator, ResolveCaptureSourceUseCase, LiveBannerResolver,
          FilterRecordingsUseCase, CleanupOldRecordingsUseCase, CallPhaseReducer, SilenceDetector
data/     Room (RecordingEntity/Dao/AppDatabase), DataStore settings, repository impls
platform/ Android glue: CapabilityProbe, RecorderEngines (MediaRecorder AAC, AudioRecord WAV),
          RecordingService (foreground), CallStateTracker, CallLogLookup, PlayerController
ui/       theme (Color/Typography/Shapes), components, 3 screens, ViewModels, AppNav
di/       AppContainer (manual DI)
```

Data flow: UI → ViewModel (StateFlow) → use case/repository → Room/DataStore. The service writes live state into
`AppContainer.sessionHolder`, which `LiveViewModel` combines with call state, probe report and settings.

## Design system

Dark default (`#0B0E14 / #131822 / #1B2230`, cyan primary, indigo secondary, `#243044` borders), light counterpart,
optional Material You toggle. Semantic colours (recording red, ready green, warning amber) stay fixed under dynamic color.
Numbers use `fontFeatureSettings = "tnum"`. Cards 20 dp, pills for chips/buttons. Layout uses start/end, `AutoMirrored`
icons, and `supportsRtl`; audio timelines/controls are forced LTR on purpose. Hebrew strings are in `values-iw/`.

## First build

1. Bump AGP to the version Android Studio recommends for API 37, and set `ksp` to the build matching your Kotlin version (`gradle/libs.versions.toml`).
2. The Gradle wrapper (Gradle 8.14.3) is included; use `./gradlew`.
3. Run unit tests: `./gradlew :app:testDebugUnitTest`.

## Manual verification on a Pixel 10 Pro (Android 17)

- [ ] Fresh install: first Start shows the consent dialog, then mic + notification permission prompts.
- [ ] Settings → capability card: `VOICE_CALL/UPLINK/DOWNLINK` show "Blocked by Android"; mic sources show "Works". Re-run probe updates after granting/revoking mic.
- [ ] Revoke mic in system settings → Live banner switches to "Microphone permission needed".
- [ ] Manual recording, 2+ minutes, screen off: notification shows live chronometer; Pause/Resume/Stop work from the notification; file plays back.
- [ ] Waveform, timer (no jitter), pulse animation; Pause freezes the timer and the notification chronometer.
- [ ] Incoming call: tracker chip shows "incoming"; start recording during the call on speakerphone and on earpiece. Record what is actually audible in each case and whether the silence banner appears on earpiece.
- [ ] Outgoing call: same checks; confirm direction label, then number/name attached after the call (needs READ_CALL_LOG).
- [ ] Recording survives switching apps and the lock screen; check behaviour if the call app takes audio focus (the recorder may stop or go silent).
- [ ] Bluetooth headset and wired headset: which mic is used?
- [ ] Preferred source = Call stream with fallback off → blocked banner; with fallback on → "recording via fallback".
- [ ] M4A and WAV at 16/44.1/48 kHz: play back, share via chooser, and open the shared file elsewhere.
- [ ] Player: skip ±10 s, speeds 0.75–2×, scrubbing, mini-player when the sheet is dismissed, rename, star, delete (file removed from disk).
- [ ] Search + each filter chip; empty states (no data vs. no match).
- [ ] Auto-cleanup (set 30 days, backdate a row): starred kept, old removed.
- [ ] Theme: Tech dark / Light / System, Dynamic color on/off; contrast of chips and banners in both.
- [ ] Hebrew locale + RTL: lists and settings mirror; icons point the right way; timeline stays LTR; numbers don't jitter.
- [ ] Kill the app from recents mid-recording: recording stops cleanly; check the orphan file.
- [ ] Android 17 specifics: target-37 behaviour changes (e.g. foreground service rules) don't crash startup; check logcat for warnings.

## Getting an APK without Android Studio

Push this folder to a private GitHub repo, open Actions → "Build debug APK" → Run workflow
(`.github/workflows/build-apk.yml`). Download `CallVault-debug-apk` from the run's artifacts and
install it on the phone (allow "install unknown apps" for your browser/file manager).
The workflow also runs the unit tests first; paste any failure log back if it breaks.
