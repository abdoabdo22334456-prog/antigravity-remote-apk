# Antigravity Remote (Android APK)

Dedicated Android client for **Google Antigravity Remote Control** (`antigravity.google.com`) with built-in QR pairing, zero browser chrome, native Android notifications, and an optional Keep-Alive foreground service.

## Download
Download the latest APK from [Releases (`v1.0.0`)](https://github.com/abdoabdo22334456-prog/antigravity-remote-apk/releases/latest/download/AntigravityRemote.apk).

## Features
- **Built-in QR Code Scanner (CameraX + ML Kit):** Opens automatically on first launch, validates the QR URL, and persists it so every subsequent launch opens straight into your session.
- **Zero Browser Chrome:** Full-screen dark OLED (`#0B0E14`) WebView with persistent Google login cookies (`CookieManager`) and OAuth popup handling.
- **Native Android Notifications + Keep-Alive:** Bridges web notifications and title alerts to high-priority Android notifications, with a toggleable foreground Keep-Alive service (`FOREGROUND_SERVICE_DATA_SYNC`).
- **Floating Quick-Dock:** Draggable, auto-dimming edge pill with 3 quick actions: **Scan QR**, **Reload**, and **Keep-Alive ON/OFF**.

## Build From Source
```powershell
./gradlew testDebugUnitTest assembleDebug
```
Requires JDK 17 and Android SDK 34.
