# Bluey Companion (Android)

Native Android companion app for the Bluey host (`bluey-loq-host`): pairs with the desktop host via QR code, connects over WebSocket, and shows a live animated Bluey face + controls on your phone.

## âœ¨ Features

- QR pairing with the host (`PairingUrl.kt`, `QrScannerView.kt`)
- Persistent WebSocket client to the host (`HostWebSocketClient.kt` + `HostProtocol.kt`)
- Live companion screen with animated face canvas (`BlueyFaceCanvas.kt`)
- MVVM structure (ViewModel + Compose-style UI theme)

## ðŸ› ï¸ Tech Stack

- Kotlin + Jetpack (AndroidX)
- Gradle (Kotlin DSL, `build.gradle.kts`)
- WebSocket networking

## ðŸš€ Setup Guide

### Prerequisites

- Android Studio (latest) with JDK 17+
- An Android emulator or a physical phone with USB debugging
- The Bluey host app running on your PC (see [`bluey-loq-host`](https://github.com/bhnandan313-pixel/bluey-loq-host)) for pairing

### Run locally

**Option A â€” Android Studio:**

1. Clone the repo and open it in Android Studio:

   ```powershell
   git clone https://github.com/bhnandan313-pixel/bluey-moto-companion.git
   ```

2. Let Gradle sync finish, select an emulator/device, and press **Run**.

**Option B â€” Command line:**

```powershell
git clone https://github.com/bhnandan313-pixel/bluey-moto-companion.git
cd bluey-moto-companion
.\gradlew.bat assembleDebug
```

The debug APK is created at `app\build\outputs\apk\debug\app-debug.apk` â€” install it with `adb install` or Android Studio.

### Pair with the host

1. Start Bluey Host on your PC.
2. In the companion app, scan the host's pairing QR code.
3. The app connects over WebSocket and shows the live companion UI.

## ðŸ“ Project Structure

```
app/src/main/java/com/bluey/companion/
â”œâ”€â”€ MainActivity.kt            # Entry point
â”œâ”€â”€ network/
â”‚   â”œâ”€â”€ HostProtocol.kt        # Host messaging protocol
â”‚   â”œâ”€â”€ HostWebSocketClient.kt # WebSocket client
â”‚   â””â”€â”€ PairingUrl.kt          # Pairing QR parsing
â”œâ”€â”€ ui/
â”‚   â”œâ”€â”€ BlueyCompanionScreen.kt
â”‚   â”œâ”€â”€ BlueyFaceCanvas.kt     # Animated face
â”‚   â””â”€â”€ QrScannerView.kt       # QR pairing scanner
â””â”€â”€ viewmodel/CompanionViewModel.kt
```

---

*Made by [Nandan B H](https://github.com/bhnandan313-pixel)*
