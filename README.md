<div align="center">

# GemOrbit

**免接入系统 Google 账号 · 零 GMS 依赖的 Gemini + Antigravity 轻量安卓客户端**  
*A lightweight, zero-GMS Android dual-WebView client for [Google Gemini](https://gemini.google.com) & [Google Antigravity](https://antigravity.google.com) — no system Google account required.*

**[English](README.md) | [简体中文](README.zh.md)**

[![Build APK](https://github.com/DAMNDAGER/GemOrbit/actions/workflows/BuildFork.yml/badge.svg)](https://github.com/DAMNDAGER/GemOrbit/actions/workflows/BuildFork.yml)
[![Release](https://img.shields.io/github/v/release/DAMNDAGER/GemOrbit?style=flat-square&label=release&color=9b72cb)](https://github.com/DAMNDAGER/GemOrbit/releases/latest)
![Android 5.0+](https://img.shields.io/badge/Android-5.0%2B-3DDC84?style=flat-square&logo=android&logoColor=white)
![Zero GMS](https://img.shields.io/badge/GMS-Zero%20Required-4285F4?style=flat-square)
[![License: GPLv3](https://img.shields.io/badge/license-GPLv3-blue?style=flat-square)](LICENSE)

</div>

---

> ### No System Google Account / Zero GMS Required
>
> **Use Google Gemini & Antigravity without binding a Google account to your phone or installing Google Play Services.**
>
> 1. **Out-of-the-Box on De-Googled & Domestic ROMs:** Log in directly via web inside an isolated WebView sandbox — no system-level Google account binding, no Google Play Framework (GSF/GMS), and no Play Store required.
> 2. **Single Login, Dual-App Switch, Zero GMS Tracking:** `Gemini` and `Antigravity` share the same in-app `CookieManager` session. Log in once and switch in 0ms, with zero system-level GMS background residency or cross-app account tracking.
> 3. **Low-Data Background Alerts Without FCM:** On-demand monitoring delivers task notifications even in environments without Firebase Cloud Messaging (FCM). Swipe the app away from recents to kill it completely — never auto-starts.

---

## English

**GemOrbit** (renamed in-place from `Gemini-Lite-Pro`) is a lightweight, open-source, privacy-first Android client uniting **Google Gemini** (`gemini.google.com`) and **Google Antigravity** (`antigravity.google.com`) under **GPL-3.0**.

### Key Highlights (v2.0.0)

- **Zero GMS & Isolated Sandbox Login:**
  - Works on any Android 5.0+ device, including domestic ROMs (HyperOS, ColorOS, OriginOS, etc.) and de-Googled devices (GrapheneOS, LineageOS without GApps).
  - Strictly preserves native WebView identity — zero UA/Client Hints spoofing and zero script injection on `accounts.google.com`.
- **Elastic Dual-WebView Architecture:**
  - **Single-Core Cold Start:** Only initializes `Gemini` at launch; `Antigravity` is lazily instantiated on first switch with shared native `CookieManager` sessions.
  - **Magnetic Edge Switcher Pill:** Zero vertical screen cost, auto-tucks and adapts to OLED light/dark surfaces, supports drag-to-dock with API 29+ `setSystemGestureExclusionRects()` so it never conflicts with edge-swipe back, and exposes a long-press menu + launcher shortcut.
  - **Smart Idle Reclamation:** Automatically lowers background renderer priority and destroys idle `Antigravity` instances after 4 minutes (or `onTrimMemory` when `BACKGROUND_IDLE`), reclaiming ~100–150MB while never killing active tasks.
- **Low-Data Background Task Alerts (No FCM, Swipe-to-Kill):**
  - **Zero-Polling Dual Channel:** Origin-restricted `window.Notification` bridge + throttled background DOM transition fallback with deduplication & cooldown; tapping any alert switches directly to the target tab.
  - **On-Demand Foreground Service (`specialUse`):** Only runs while backgrounded with active tasks and stops immediately on returning to foreground, on task removal (`stopWithTask="true"`, `START_NOT_STICKY`, `onTaskRemoved()`), or when local `TRANSPORT_VPN` disconnects (0ms, 0 traffic). Zero boot receivers or background schedulers.
- **Seamless In-Place Upgrade:**
  - Keeps `applicationId "com.blaze.geminiftl.pro"` and fixed CI release signing key so upgrading from `v1.0.10` preserves all cookies.

### Minimal Permissions (8 Total)

- `INTERNET`: Load Gemini and Antigravity web apps
- `WRITE_EXTERNAL_STORAGE` (`maxSdkVersion="28"`): Save Blob files on Android 9 and below
- `RECORD_AUDIO` / `MODIFY_AUDIO_SETTINGS`: Web voice input
- `POST_NOTIFICATIONS`: Android 13+ task alert notifications (requested lazily on demand)
- `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_SPECIAL_USE`: On-demand background task monitoring (Android 14/15/16)
- `ACCESS_NETWORK_STATE`: Local-only `TRANSPORT_VPN` disconnect listener while backgrounded

### Download & Usage

1. Download the latest `GemOrbit-v2.0.0.apk` from [Releases](https://github.com/DAMNDAGER/GemOrbit/releases) and install directly.
2. If you use per-app proxy routing (e.g., FlClash), select **`GemOrbit` (`com.blaze.geminiftl.pro`)**.
3. **Tap** the magnetic edge pill to switch between `Gemini` and `Antigravity`; **drag** vertically to reposition; **long-press** to toggle background task alerts, release `Antigravity` memory, or refresh the current page.

### Cloud Build & Signing (GitHub Actions)

Configure four repository secrets under **Settings → Secrets and variables → Actions**: `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`. Every push to `main` builds, verifies via `apksigner`, and publishes `GemOrbit-v*.apk`.

---

## License & Credits

Licensed under **GNU General Public License v3.0 (GPL-3.0)**. See [LICENSE](LICENSE).

- Based on [BlazeFTL/GeminiAssist-FTL](https://github.com/BlazeFTL/GeminiAssist-FTL) (GPL-3.0)
- Original upstream: [AcideFluorhydrique/geminiAssist](https://github.com/AcideFluorhydrique/geminiAssist) (GPL-3.0)
