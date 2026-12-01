# Session Deck

Lightweight Android utility for keeping up to 6 isolated Chromium browser game sessions (such as Flyff Universe) online with independent cookie profiles and aggressive battery/thermal throttling.

## Key Features

- **6 Isolated Cookie Profiles (`slot_1` – `slot_6`)**: Uses AndroidX WebKit `Multi-Profile` (`WebViewCompat.setProfile`) so each slot maintains its own separate cookies, localStorage, and auto-login session.
- **Persistent Background Keep-Alive**: Keeps all 6 active WebViews attached with Page Visibility/Focus spoofing, a `dataSync` Foreground Service with partial CPU WakeLock, and a pure-black OLED Saver overlay.
- **Thermal & Power Governor**: Caps background FPS down to 1–2 FPS, downscales WebGL resolution (`devicePixelRatio`), skips background WebGL draw calls while keeping JS ticks/WebSockets alive, mutes game audio, and automatically engages Ultra Eco cooldown at 42°C.

## Building the Debug APK with GitHub Actions

1. Push this repository to GitHub (on `main` or `master`), or open the **Actions** tab and run **Build Debug APK** manually via **Run workflow**.
2. Once the workflow finishes, open the completed run and download **`session-deck-debug-apk`** from the **Artifacts** section.
3. Unzip the artifact and install `app-debug.apk` on your Android device.
