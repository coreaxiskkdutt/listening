# Listening — Ultimate Demonstration

> **One app. Every call. Recorded automatically.**
>
> A local-only Android call recorder that captures both sides of every incoming and
> outgoing call, stores them as standard WAV files, and lets you play, share and
> delete them — with no cloud service, account, or subscription.

| Item | Value |
|---|---|
| App name | **Listening** |
| Package | `com.kitsumed.shizucallrecorder` (kept stable so upgrades don't duplicate the app) |
| Version | 1.0 (versionCode 1) |
| Android | minSdk 30 (Android 11), targetSdk 34, tested on **Android 15 / SDK 35** |
| Test device | Xiaomi device running Android 15 / HyperOS |
| Status | **Working end-to-end** — verified with live calls on physical hardware |
| APK | `Listening.apk` (also `app/build/outputs/apk/debug/app-debug.apk`) |

---

## TL;DR

- Turn on **Auto-record** once. Every call is recorded from the moment it connects
  until it ends — incoming and outgoing, with the caller name/number when available.
- **Two automatically selected modes:**
  - **High quality** — real two-way call audio via the ADB shell identity (uid 2000),
    48 kHz stereo WAV. No Shizuku needed.
  - **Speaker mode** — zero setup, no Developer options: microphone capture with
    speakerphone enabled automatically, 48 kHz mono WAV, lower quality.
- Recordings land in `Music/CallRecordings` as WAV files, playable/shareable/deletable
  in the app.
- High quality mode needs `start_adb_recorder.bat` once after each reboot;
  Speaker mode works continuously without any PC.
- Shizuku remains supported as a fallback if it happens to be installed.

---

# PART A — For Customers / End Users

## 1. What Listening does for you

| Capability | Description |
|---|---|
| Automatic recording | No per-call prompt. With Auto-record on, each call starts recording by itself. |
| Both directions | In High quality mode the platform `VOICE_CALL` source captures your voice **and** the other party. In Speaker mode the microphone captures the call audio through the speakerphone. |
| Incoming + outgoing | Works whether you answer or place the call. |
| Caller identity | Uses your contacts to label files with a name; falls back to the number, then "Unknown". |
| Simple library | Recordings appear in a list with date, time and duration. |
| Built-in playback | Tap play, scrub with the seek bar, share the WAV, or delete it. |
| Local and private | Files stay on your phone. No upload, no analytics, no account. |
| Battery friendly | A low-priority foreground notification and a wake lock only while recording. |

## 2. What you need

**Speaker mode (works on any device):**
1. An Android phone (Android 11 or newer).
2. The APK. Grant the normal runtime permissions when asked (microphone, phone,
   contacts, notifications). **No PC, no cable, no Developer options.**

**High quality mode (optional):**
1. Everything above, plus a USB cable and a PC with ADB installed.
2. **USB debugging enabled** and authorized (tap *Allow* on the RSA prompt), so
   `adb devices` shows your device as `device`.

> Why two modes? Android only gives true call-audio access to privileged system
> identities. A plain APK cannot obtain it. The optional ADB step borrows the
> shell identity for clean, full-duplex audio; without it, Listening still records
> every call through the microphone with speakerphone enabled — honestly labelled
> as Speaker mode.

## 3. Installation

```bat
:: Build the APK
gradlew assembleDebug

:: Install with normal runtime permissions granted, whitelist battery, open the app
install_zero_popup.bat
```

That is enough — the card turns green with the hint *"Speaker mode — speakerphone
is enabled during calls. No Developer options needed."* Calls now auto-record.

**Optional, for High quality mode:**

```bat
start_adb_recorder.bat
```

Success looks like:

```
Starting privileged ADB recorder (uid 2000) on port 27641 ...
Verifying...
```

The card then shows *"Every incoming and outgoing call is recorded automatically."*
Run this again after each reboot.

## 4. Daily use

1. Keep **Auto-record** switched on (it is on by default).
2. Make or receive a call as usual. A notification shows *"Recording <name>"*
   while the call is active.
3. When the call ends, the file is finalized and appears in the list, e.g.:

   ```
   Unknown             07 Dec 2026 • 18:00 • 00:20
   +1XXXXXXXXXX        07 Dec 2026 • 18:02 • 00:13
   ```

4. From a list item you can:
   - **Play / pause** and drag the seek bar.
   - **Share** the WAV through any app.
   - **Delete** it (confirmation dialog; removed from MediaStore and disk).

### Where files live

```
/storage/emulated/0/Music/CallRecordings/<label>_YYYY-MM-DD_HH-MM-SS.wav
```

They are also visible in any file manager or music app that scans `Music/`.

## 5. Understanding the status card

| Status | Colour | Meaning | What to do |
|---|---|---|---|
| **Recording Active** + *"Every incoming…"* | Green | High quality: ADB shell bridge connected | Nothing — auto-record is armed |
| **Recording Active** + *"Speaker mode…"* | Green | Zero-setup microphone mode active | Nothing — speakerphone is enabled during calls |
| **Recording Call** / **Recording Call (speaker mode)** | Green | A call is being captured right now | Let the call finish; file appears after |
| **Connecting to recorder** | Amber | Permission/connection in progress | Wait a moment |
| **Recorder Disconnected — Tap to Retry** | Red | Rare: monitor could not start | Reopen the app; tap the card |

## 6. Troubleshooting

| Symptom | Likely cause | Fix |
|---|---|---|
| Status says Speaker mode, no PC connected | Expected — High quality bridge absent | Nothing; calls still record via microphone |
| Want High quality after reboot | Shell service does not survive reboot | Run `start_adb_recorder.bat` |
| `adb devices` is empty | USB debugging off / RSA prompt not accepted | Enable debugging, accept prompt, re-plug |
| Status green but no file | Monitor service was killed | Force-stop and reopen Listening; it re-arms |
| Notification says *"Capture unavailable"* | Microphone permission denied, or ROM blocks capture | Open the app and grant permissions; in High quality try Speaker mode |
| High-quality recording exists but is silent | Call ended before capture began, or ROM blocks `VOICE_CALL` | Make a longer call, or use Speaker mode |
| Speaker-mode recording is quiet | Microphone/speakerphone behaviour of the device | Hold the phone normally; ensure media volume is audible |
| Cannot find file in app but file manager sees it | MediaStore scan delay | Reopen Listening; it rescans on resume |
| Do I need **Developer options** on all the time? | Not for Speaker mode. Only for launching High quality mode (once per reboot). Once launched, the detached recorder survives ADB restarts and the app uses `127.0.0.1`. | Leave it off if you only need Speaker mode |

## 7. Privacy, safety and legality

- All audio is stored **locally**; the app has no backend and does not upload anything.
- The `INTERNET` permission is used **only** for `127.0.0.1` (the local shell bridge).
- Recordings are unencrypted; anyone with physical access to the phone can play them.
- Call-recording laws differ by country/state and often require consent. **Inform
  the other party or comply with local law before recording real calls.**
- Use for legitimate personal/business purposes only.

## 8. Customer demo script (5 minutes)

1. **Zero-setup wow:** open the freshly installed app with no cable attached —
   status is green and says *Speaker mode*. "No Developer options, no PC needed."
2. **Place a call:** Listening enables speakerphone automatically; point at the
   *"Recording … (speaker mode)"* notification.
3. **End the call:** a new list item appears with date/time/duration; tap play.
4. **Add High quality:** connect USB, run `start_adb_recorder.bat`; card switches
   to the high-quality hint without reinstalling.
5. **Second call:** same experience, but now the notification says *"Recording
   <name>"* and audio is the clean two-way telephony stream.
6. **Share and delete:** demonstrate both buttons.
7. **Close with privacy line:** "local only, no cloud, keep it lawful."

---

# PART B — For Developers / Technical Audience

## 9. Architecture at a glance

```mermaid
flowchart TD
    subgraph Phone
        A[CallMonitorService<br/>foreground service] -->|phone state| B[TelephonyManager / PhoneStateListener]
        A -->|MediaStore insert<br/>IS_PENDING=1| C[(Audio entry<br/>Music/CallRecordings)]
        A -->|bridge available| D[ShellBridge<br/>background executor]
        D --> E[ShellRecorder<br/>app_process, uid 2000]
        E -->|AudioRecord VOICE_CALL<br/>48 kHz stereo PCM16| F[WAV file on shared storage]
        A -->|no bridge and no Shizuku| L[MicRecorder<br/>app process]
        L -->|AudioRecord MIC<br/>48 kHz mono, speakerphone on| M[(PCM cache)]
        M -->|finalize via MediaStore| F
        A -->|IS_PENDING=0| C
        G[MainActivity] --> A
        G --> H[RecordingsRepository]
        H --> C
        I[BootReceiver] --> A
        A -.->|optional fallback| J[Shizuku UserService<br/>uid 2000 / 0]
    end
    K[PC / ADB] -->|app_process serve| E
```

### Why the ADB shell?

`AudioSource.VOICE_CALL` requires `CAPTURE_AUDIO_OUTPUT`, a signature/privileged
permission. A normal app UID can never hold it. On this device the shell identity does:

```
uid=2000(shell) ... groups=...1015(sdcard_rw)...
android.permission.CAPTURE_AUDIO_OUTPUT: granted=true
android.permission.RECORD_AUDIO: granted=true
```

`app_process` lets us execute our own Java/Kotlin `main()` inside that shell
process — the same trick Shizuku uses — without installing Shizuku.

This route is **optional**. When it is not running (no ADB since reboot, or the
user never enabled Developer options), `CallMonitorService` automatically uses
`MicRecorder`: ordinary `RECORD_AUDIO`, `AudioSource.MIC`, speakerphone enabled
for the duration of the call, PCM buffered in `cacheDir`, then a complete WAV
written through MediaStore. That path works on any Android 11+ device with no
Developer options at all.

## 10. Component map

| File | Responsibility |
|---|---|
| `app/src/main/java/.../shell/ShellRecorder.kt` | Runs as uid 2000. TCP command server (`PING`, `START`, `STOP`, `EXIT`), `AudioRecord` capture, WAV header writing. Also has `test` and `ping` CLI modes. |
| `app/src/main/java/.../core/ShellBridge.kt` | App-side client. All socket I/O on a single daemon executor; single-attempt watcher ping, 3-attempt call ping; converts paths to `START` commands. |
| `app/src/main/java/.../core/MicRecorder.kt` | Zero-setup fallback: `AudioRecord(MIC)`, PCM buffered in `cacheDir`, complete WAV written through MediaStore on stop. |
| `app/src/main/java/.../core/WavWriter.kt` | Shared RIFF/WAVE header builder used by both recorders. |
| `app/src/main/java/.../core/ShizukuController.kt` | Status flows, bridge watcher thread (2 s), monitor lifecycle, master toggle, Shizuku bind fallback. |
| `app/src/main/java/.../service/CallMonitorService.kt` | Foreground service, call-state listener, MediaStore file creation, retry-on-failure, wake lock, notifications. |
| `app/src/main/java/.../service/UserService.kt` | Original Shizuku `IRecorderService` implementation (AIDL), used only if Shizuku exists. |
| `app/src/main/java/.../core/RecordingsRepository.kt` | Lists/decodes/deletes recordings via public `Music/CallRecordings` + MediaStore. |
| `app/src/main/java/.../MainActivity.kt` | Status UI, Auto-record switch, playback/share/delete UI, runtime permission fallback. |
| `app/src/main/java/.../receiver/BootReceiver.kt` | Re-arms `CallMonitorService` on `BOOT_COMPLETED`. |
| `app/src/main/AndroidManifest.xml` | Permissions, FileProvider, Shizuku provider, foreground service declaration. |
| `start_adb_recorder.bat` / `.sh` | Launches the uid-2000 recorder and pings it. |
| `install_zero_popup.bat` / `.sh` | `install -r -g`, battery whitelist, launch. |

## 11. Call flow (sequence)

```mermaid
sequenceDiagram
    participant T as TelephonyManager
    participant M as CallMonitorService
    participant B as ShellBridge (thread)
    participant S as ShellRecorder (uid 2000)
    participant C as MicRecorder (app)
    participant MS as MediaStore

    T->>M: CALL_STATE_RINGING (number)
    T->>M: CALL_STATE_OFFHOOK
    M->>MS: insert(IS_PENDING=1, Music/CallRecordings, audio/wav)
    MS-->>M: Uri
    alt High quality: bridge responds
        M->>B: ping() [3 retries]
        B->>S: PING (127.0.0.1:27641)
        S-->>B: OK
        M->>B: START <DATA path>
        B->>S: START <DATA path>
        S->>S: AudioRecord(VOICE_CALL), write WAV header
        S-->>B: OK
    else No privileged service: Speaker mode
        M->>C: start(context, uri)
        M->>M: enable speakerphone (restore on stop)
        C->>C: AudioRecord(MIC) to cache PCM
        C-->>M: OK
    end
    M->>M: recording=true, wake lock, notification
    T->>M: CALL_STATE_IDLE
    alt High quality
        M->>B: STOP
        B->>S: STOP
        S->>S: stop, rewrite WAV header
    else Speaker mode
        M->>C: stop()
        C->>MS: write complete WAV via output stream
        C->>C: delete PCM cache
        M->>M: restore previous speakerphone state
    end
    M->>MS: IS_PENDING=0 (publish final name)
    M->>M: recording=false, release wake lock, notify UI
```

## 12. Implementation highlights

### 12.1 Privileged capture (shell side)

```kotlin
val r = AudioRecord(
    MediaRecorder.AudioSource.VOICE_CALL,  // uplink + downlink
    48_000,
    AudioFormat.CHANNEL_IN_STEREO,
    AudioFormat.ENCODING_PCM_16BIT,
    maxOf(AudioRecord.getMinBufferSize(...), 64 * 1024)
)
r.startRecording()
// read loop appends PCM bytes to the WAV file
```

A 44-byte RIFF/WAVE header is written on start and **rewritten with the real data
length on stop**, so the file is playable even though its final size is unknown
when capture begins.

### 12.2 Why `AudioRecord`, not `MediaRecorder`?

On this HyperOS/Android 15 build, `MediaRecorder(Context)` aborts natively:

```
Abort message: 'JNI DETECTED ERROR IN APPLICATION: java_string == null
in call to GetStringChars from MediaRecorder.native_setup'
```

The framework passes a null attribution string from the synthetic system Context.
`AudioRecord` needs no Context and works reliably as shell, so the capture path was
switched to PCM→WAV. WAV also removes codec/container dependencies.

### 12.3 The main-thread trap

The first implementation called `ShellBridge.ping()` from the service's main
thread. Android threw `NetworkOnMainThreadException` (message `null`), so every
OFFHOOK attempt failed even though the background watcher's pings succeeded.
**All bridge I/O now runs on a dedicated daemon executor**; callers block on
`Future.get()` for at most 8 seconds.

### 12.4 Race hardening

- Bridge `ping()` retries 3 times.
- On failure while a call is active, `CallMonitorService` reposts a retry every
  500 ms (`retryRunnable`) until capture starts or the call goes IDLE.
- `CALL_STATE_IDLE` cancels pending retries and stops capture.
- `ShizukuController` polls the bridge every 2 s and updates status/monitor state.

### 12.5 File ownership and MediaStore

MediaStore creates a hidden pending file (`.pending-...wav`) owned by the app. The
shell process can write it because it is in group `sdcard_rw`. After `STOP`, the
app sets `IS_PENDING=0`, which publishes the final display name. The repository
accepts both `.wav` and legacy `.ogg` files.

### 12.6 Speaker mode (zero setup)

When neither the shell bridge nor Shizuku is reachable, `MicRecorder` runs in the
app process:

```kotlin
AudioRecord(MediaRecorder.AudioSource.MIC, 48_000,
    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, buffer)
```

- Raw PCM is buffered in `context.cacheDir/mic_capture.pcm`.
- `CallMonitorService` sets `AudioManager.isSpeakerphoneOn = true` at start and
  restores the previous value at stop, so both sides of the conversation reach
  the microphone. `MODIFY_AUDIO_SETTINGS` is a normal permission.
- On stop a **complete** WAV (correct 44-byte header with the final data length)
  is written through `contentResolver.openOutputStream(uri, "w")`. Rewriting the
  header in place via `lseek` failed on this device's MediaStore FD, hence the
  buffered approach.
- Result: 48 kHz / mono / 16-bit WAV. Lower quality than `VOICE_CALL` but works
  with no ADB, root or Developer options.

### 12.7 Permissions used

| Permission | Why |
|---|---|
| `RECORD_AUDIO` | Runtime permission for microphone FGS type and Speaker mode capture |
| `CAPTURE_AUDIO_OUTPUT` | Declared for the privileged VOICE_CALL path |
| `READ_PHONE_STATE`, `READ_CALL_LOG` | Call state and number |
| `READ_CONTACTS` | Friendly file labels |
| `POST_NOTIFICATIONS` | Foreground service notification (Android 13+) |
| `FOREGROUND_SERVICE_MICROPHONE` | FGS type used on Android 14+ |
| `FOREGROUND_SERVICE_PHONE_CALL` | Requested; Android 14+ grants only to default dialer, so the app falls back to microphone type |
| `MODIFY_AUDIO_SETTINGS` | Normal permission; enables speakerphone in Speaker mode and restores it afterwards |
| `INTERNET` | Localhost socket to the shell process — no external network |
| `RECEIVE_BOOT_COMPLETED`, `WAKE_LOCK` | Re-arm after boot; keep CPU awake while recording |
| Shizuku `API_V23` | Optional fallback |

## 13. Build, install and operate

```bat
:: Build (Gradle only; no emulator, no GUI launcher)
.\gradlew.bat assembleDebug

:: Ship a customer-facing APK name
Copy-Item .\app\build\outputs\apk\debug\app-debug.apk .\Listening.apk -Force

:: Install with permissions pre-granted - Speaker mode works immediately
install_zero_popup.bat

:: OPTIONAL: High quality mode (after every reboot, needs USB debugging)
start_adb_recorder.bat
```

Developer commands:

```bat
adb devices
adb shell pm path com.kitsumed.shizucallrecorder
adb shell "CLASSPATH=<apk> /system/bin/app_process /system/bin com.kitsumed.shizucallrecorder.shell.ShellRecorder serve 27641 >/dev/null 2>&1 &"
adb shell "CLASSPATH=<apk> /system/bin/app_process /system/bin com.kitsumed.shizucallrecorder.shell.ShellRecorder ping 27641"

:: Live logs
adb logcat -s ShizuRecorder.Shell:V ShizuRecorder.Bridge:V ShizuRecorder.Monitor:V ShizuRecorder.Controller:V ShizuRecorder.Mic:V

:: Inspect output
adb shell ls -la /sdcard/Music/CallRecordings
adb pull /sdcard/Music/CallRecordings/<file.wav> .
```

## 14. Verification evidence (real device)

| Check | Observed result |
|---|---|
| Shell identity | `uid=2000(shell)`, `CAPTURE_AUDIO_OUTPUT: granted=true` |
| Bridge | `serving on 127.0.0.1:27641 uid=2000`; `ping=true` |
| App state | `ADB shell bridge connected=true`; `call state=0` at startup |
| Call detected | `12-07 17:57:47.995 ... call state=2 number=<number>` |
| Race failure (before fix) | `bridge command 'PING' failed: null` at OFFHOOK → no file |
| Successful call | `18:00:04.747 call state=2` → `18:00:25.059 call state=0` |
| Capture result | `recording stopped: 3840000 bytes` |
| Final file | `Unknown_2026-12-07_18-00-04.wav`, 3,840,044 bytes |
| WAV header | `RIFF` / `WAVE` / `data`, 48,000 Hz, 2 channels, 16 bits, **20 s** |
| Audio content | Non-silent: average sample magnitude **1668.5** |
| App UI | `Recording Active`, Auto-record `checked=true` |
| List entry | `Unknown • 07 Dec 2026 • 18:00 • 00:20` with play/share/delete buttons |
| Second call | `<number>_2026-12-07_18-02-53.wav`, 2,615,084 bytes (number label resolved) |
| Shell service detached | PID reparented to `init` (PPID 1); survived `adb kill-server` / `start-server` with `ping=true` |
| Speaker mode selected | Shell service killed → no `ping` → `call state=0` and app stays green with *Speaker mode* hint |
| Speaker-mode capture | `18:21:47.295 ... microphone recording stopped: 1806720 bytes` |
| Speaker-mode WAV (first run) | Header rewrite via `lseek` failed → fixed by buffering PCM and writing complete WAV via MediaStore |
| Speaker-mode WAV (final) | `<number>_2026-12-07_18-23-31.wav`, 1,822,124 bytes, 48 kHz **mono** 16-bit, **18.98 s** |
| APK metadata | `application-label:'Listening'`, `versionName='1.0'`, 13,424,533 bytes |

## 15. Known limitations and trade-offs

- **High quality mode needs one ADB command after reboot.** Shell processes do
  not persist across reboots; Speaker mode does and needs no setup at all.
- **True call audio is permission-gated.** On stock Android no normal APK can
  hold `CAPTURE_AUDIO_OUTPUT`; this is why the zero-setup mode is microphone-based.
- **Speaker mode quality is lower.** It captures what the speakerphone plays, not
  the telephony stream; result depends on device mic/speaker behaviour.
- **ROM dependent.** Some vendors block `VOICE_CALL` even for shell; those devices
  automatically fall back to Speaker mode.
- **No encryption.** WAV files are plaintext on shared storage.
- **Deprecated `PhoneStateListener`** is used deliberately for broad compatibility;
  a `TelephonyCallback` (API 31+) migration is a future improvement.
- **Foreground service type:** `phoneCall` is unavailable to non-dialer apps on
  Android 14+, so the service falls back to `microphone` type.
- **Fixed capture formats:** High quality = 48 kHz stereo PCM16, Speaker mode =
  48 kHz mono PCM16. AIDL `bitRate`/`sampleRate` are retained for the Shizuku path only.

## 16. Extension ideas

1. Persist the shell service across reboots via a rooted/Magisk init hook (optional).
2. Add per-call enable/disable rules and contact allow/deny lists.
3. Encrypt recordings at rest with a user-held key.
4. Migrate to `TelephonyCallback` on API 31+, with `PhoneStateListener` fallback.
5. Replace the localhost socket with a Binder service for stronger isolation.
6. Add OPUS/OGG compression in the shell process to reduce file size ~10×.
7. Add instrumentation tests that inject fake call-state transitions.

## 17. Debug cookbook

| Tag | Source | Look for |
|---|---|---|
| `ShizuRecorder.Shell` | `ShellRecorder.kt` | `serving`, `ping=`, `recording started`, `recording stopped: N bytes` |
| `ShizuRecorder.Bridge` | `ShellBridge.kt` | `bridge command ... failed: <exception>` |
| `ShizuRecorder.Monitor` | `CallMonitorService.kt` | `call state=`, `capture refused to start` |
| `ShizuRecorder.Controller` | `ShizukuController.kt` | `ADB shell bridge connected=true/false` |
| `ShizuRecorder.Mic` | `MicRecorder.kt` | `microphone recording started/stopped: N bytes` |

Common failure signatures:

- `NetworkOnMainThreadException` → socket called on main thread; use the executor.
- `java_string == null` in `MediaRecorder.native_setup` → use `AudioRecord`.
- `call state=2` with no `recording started` → bridge ping failed; check retries.
- `.pending-...` file remains → app was killed before `IS_PENDING=0`; MediaStore cleans up.
- `EEXIST` opening a shared-storage path → scoped storage; use MediaStore stream (Speaker mode).
- Header shows `0 s` → `lseek` on MediaStore FD failed; buffer PCM and write a complete WAV.
- Speaker-mode file is silent → speakerphone could not be enabled on that ROM; quality caveat.

---

# Appendix — Quick reference

### File tree (source only)

```
app/src/main/
├── AndroidManifest.xml
├── aidl/com/kitsumed/shizucallrecorder/aidl/IRecorderService.aidl
├── java/com/kitsumed/shizucallrecorder/
│   ├── App.kt
│   ├── MainActivity.kt
│   ├── core/
│   │   ├── Constants.kt
│   │   ├── ContactResolver.kt
│   │   ├── MicRecorder.kt
│   │   ├── RecordingsRepository.kt
│   │   ├── ShellBridge.kt
│   │   ├── ShizukuController.kt
│   │   └── WavWriter.kt
│   ├── receiver/BootReceiver.kt
│   ├── service/
│   │   ├── CallMonitorService.kt
│   │   └── UserService.kt
│   └── shell/ShellRecorder.kt
└── res/values/strings.xml
```

### Glossary

| Term | Meaning |
|---|---|
| Uplink / downlink | Your voice / the other party's voice |
| `VOICE_CALL` | Android audio source that exposes both directions |
| `CAPTURE_AUDIO_OUTPUT` | Signature permission required to use `VOICE_CALL` |
| `app_process` | Android runtime launcher for a plain `main()` as an arbitrary UID |
| uid 2000 | The ADB shell user |
| MediaStore `IS_PENDING` | Keeps a file hidden until it is fully written |
| FGS | Foreground service — required for long-running audio capture |

### One-line value proposition

> **Listening gives you a dependable, local, automatic call recorder by running
> the capture in the ADB shell identity — no Shizuku, no root, no cloud — with a
> one-tap Auto-record switch and a clean WAV library.**
