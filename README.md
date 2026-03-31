# LAN Communicator — Android App

Native Kotlin Android app that interoperates **fully** with the PC Python app on the same Wi-Fi network. All devices — phones and PCs — can join the same call together.

---

## Features

| Feature | PC App | Android App |
|---|---|---|
| Auto peer discovery (UDP beacons) | ✅ | ✅ |
| Call Mode (all LAN peers) | ✅ | ✅ |
| Room Mode (4-digit private room) | ✅ | ✅ |
| Live chat | ✅ | ✅ |
| Audio streaming (PCM 44100 Hz) | ✅ | ✅ |
| Video streaming (JPEG over UDP) | ✅ | ✅ |
| Un-mirrored local camera | ✅ | ✅ |
| Dynamic video tile grid | ✅ | ✅ |

---

## Protocol (must match on all devices)

| Channel | Port | Protocol | Format |
|---|---|---|---|
| Discovery | 55000 | UDP broadcast | `LAN_COMM\|<name>\|<ip>[\|<room_id>]` |
| Chat | 55001 | UDP unicast | `<sender>\|<text>` |
| Audio | 55002 | UDP unicast | Raw 16-bit PCM mono 44100 Hz, 20 ms chunks |
| Video | 55003 | UDP unicast | JPEG bytes (≤ 65 000 B per frame) |

---

## Quick Start

### Requirements
- Android Studio Hedgehog (2023.1.1) or newer
- Android SDK 34
- Physical Android device running Android 8.0+ (API 26+)
- Device on the **same Wi-Fi** as the PC

### Steps

1. **Open in Android Studio**
   ```
   File → Open → select the LANCommunicator/ folder
   ```

2. **Set your SDK path**
   ```
   cp local.properties.template local.properties
   # Edit local.properties and set sdk.dir to your Android SDK path
   # e.g.  sdk.dir=/Users/you/Library/Android/sdk
   ```

3. **Sync Gradle**
   Android Studio will prompt you — click "Sync Now".

4. **Run on device**
   - Enable Developer Options + USB Debugging on your phone
   - Plug in via USB
   - Click ▶ Run in Android Studio

5. **Start the PC app**
   ```bash
   python main.py
   ```

6. **Join the same call**
   - Both devices must be on the same Wi-Fi
   - Choose the same mode (Call or Room ID) on both
   - Peers appear automatically within ~2 seconds

---

## Project Structure

```
LANCommunicator/
├── app/src/main/
│   ├── AndroidManifest.xml
│   ├── java/com/lancommunicator/
│   │   ├── Constants.kt          # Shared ports & protocol constants
│   │   ├── Peer.kt               # Peer data class
│   │   ├── NetworkUtils.kt       # Local IP detection
│   │   ├── discovery/
│   │   │   └── Discovery.kt      # UDP beacon broadcast & receive
│   │   ├── chat/
│   │   │   └── Chat.kt           # UDP chat send & receive
│   │   ├── audio/
│   │   │   └── Audio.kt          # PCM capture, stream & playback
│   │   ├── video/
│   │   │   └── Video.kt          # CameraX capture, JPEG send & receive
│   │   └── ui/
│   │       ├── SetupActivity.kt  # Launch / mode selection screen
│   │       ├── CallActivity.kt   # Full call screen (video + chat + timer)
│   │       └── VideoGridManager.kt  # Dynamic 2-col video tile grid
│   └── res/
│       ├── layout/
│       │   ├── activity_setup.xml
│       │   └── activity_call.xml
│       └── values/
│           ├── themes.xml
│           └── strings.xml
```

---

## Camera Note

The local camera preview is **horizontally flipped** before display so you see yourself as others see you (not mirror-reversed). Frames sent to remote peers are **not** flipped — they receive the correct orientation directly from the sensor.

This mirrors the fix applied to the PC `main.py`:
```kotlin
// Video.kt — onCameraFrame()
val forDisplay = rotated.flipHorizontal()   // shown locally, NOT sent
onLocalBitmap(forDisplay)
sendToAllPeers(rotated.toJpegBytes(...))    // original orientation sent
```

---

## Permissions Required

- `CAMERA` — video capture
- `RECORD_AUDIO` — audio capture
- `INTERNET` + `ACCESS_WIFI_STATE` — LAN communication
- `CHANGE_WIFI_MULTICAST_STATE` — UDP broadcast discovery
- `WAKE_LOCK` — keep screen on during call

---

## Troubleshooting

**Peers not discovered**
- Ensure both devices are on the same Wi-Fi subnet
- Some routers block UDP broadcast — try a mobile hotspot
- Check firewall isn't blocking ports 55000–55003

**No audio**
- Grant microphone permission in Android Settings → Apps → LAN Communicator
- Audio uses `VOICE_COMMUNICATION` mode for echo cancellation

**No video**
- Grant camera permission
- The app uses the **front camera** by default (CameraSelector.DEFAULT_FRONT_CAMERA)
- To switch to rear camera, change to `CameraSelector.DEFAULT_BACK_CAMERA` in `CallActivity.kt`
