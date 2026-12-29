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

**GemOrbit** (renamed in-place from `Gemini-Lite-Pro`) is a lightweight, open-source, zero-third-party-SDK Android client uniting **Google Gemini** (`gemini.google.com`) and **Google Antigravity** (`antigravity.google.com`) under **GPL-3.0**.

### Key Highlights (v2.0.15)

- **Zero GMS, Isolated Sandbox Login & Zero-Leak VPN Kill-Switch:**
  - Works on any Android 5.0+ device, including domestic ROMs (HyperOS, ColorOS, OriginOS, etc.) and de-Googled devices (GrapheneOS, LineageOS without GApps).
  - Strictly preserves native WebView identity — zero UA/Client Hints spoofing, zero script injection on `accounts.google.com`, zero location permissions, and hard-blocked WebView geolocation prompts.
  - **Zero-Leak VPN Kill-Switch (`VpnGuard`):** Strictly binds to *this app's* active default route (`getActiveNetwork()` + `registerDefaultNetworkCallback` checking `TRANSPORT_VPN`, catching split-tunnel exclusions). Blocks cold-start and lazy-tab `loadUrl()` before VPN is active, triggers a **0ms kill-switch** (`stopLoading()` + `onPause()` + process-wide `pauseTimers()` + empty `403` interception across `WebViewClient` & `ServiceWorkerController`) on disconnect, and exits safely after a 12s zero-traffic background reconnect window.
- **Elastic Dual-WebView & 3-Way Running Modes:**
  - **Dual / Gemini-Only / AGY-Only Modes:** Switch freely in Quick Settings. Single-engine modes completely destroy the unused WebView to save memory, hide the floating switcher, and subtly integrate GemOrbit Quick Settings into the web app's Settings menu (plus a launcher shortcut).
  - **Focus-Morph Floating Switcher & Launch Animation:** Zero vertical screen cost, OLED light/dark adaptive, drag-to-dock with API 29+ `setSystemGestureExclusionRects()` so it never conflicts with edge-swipe back. Tap to switch in 0ms; long-press to open the native OLED-adaptive **Quick Settings** card.
  - **Direct `/remote` Jump & Smart Idle Reclamation:** Signed-in Antigravity sessions open `/remote` directly. Idle background Antigravity instances are automatically reclaimed after 15 minutes (or on real low-memory trims when idle) while never killing active tasks or live Remote Control sessions.
- **Low-Data Background Task Alerts (No FCM, Swipe-to-Kill):**
  - **Zero-Polling Dual Channel:** Strict origin-isolated `window.Notification` bridge (including verified `antigravity.static.usercontent.goog` subframes) + throttled DOM/WebRTC/Web Lock state tracking with 0ms send-intent capture. Tapping any alert opens the target tab directly.
  - **On-Demand Foreground Service (`specialUse`) & 0ms VPN Gatekeeper:** Only runs while backgrounded with active tasks under an active app-default VPN and stops immediately at 0ms on returning to foreground, on task removal (`stopWithTask="true"`, `START_NOT_STICKY`, `onTaskRemoved()`), or if `TRANSPORT_VPN` drops (0ms, 0 traffic). Zero boot receivers, WorkManager, JobScheduler, or AlarmManager.
- **Flexible Download Modes, Built-In Downloads Viewer & Smart Media/Links:**
  - **3 Download Modes (Configurable in Quick Settings):**
    - **In-app (Default):** Downloads HTTP(S) and `blob:`/`data:` files strictly inside GemOrbit's own process (never leaking Google cookies through system `DownloadManager` UID) into `Download/GemOrbit/` with live progress and clickable completion notifications.
    - **Save as:** Uses Android's native Storage Access Framework (`ACTION_CREATE_DOCUMENT`) to pick destination folder & filename while preserving session cookies and per-app proxy routing.
    - **Default Browser:** Opens `http(s)` downloads directly in your system default browser; automatically captures `blob:`/`data:` files and hands them off via `FileProvider`.
  - **Built-In "My Downloads" Viewer:** Accessible right from Quick Settings (`Downloads ›`), displaying `Download/GemOrbit/` path, live download progress & status, one-tap open/share, and direct jump to System Downloads.
  - **External Links & Long-Press Image Actions:** Third-party links (including `target="_blank"`) open directly in your system default browser without displacing active chats while keeping Google sign-in/OAuth flows safely in-app. Long-pressing images offers Save, Share, and Copy Link (with full `data:`/`blob:`/`http` support).
- **Clean Native-Like Reading Experience:**
  - Silent app-promo banner cleaner (`clean_promos.js`), native clipboard write fallback (fixes intermittent WebView copy failures), Material 3 sidebar pull-to-refresh, math-aware Quote Chip, localized dark/light 6-line collapsible code blocks with fullscreen view, and 120Hz-throttled status bar color sync.
- **Seamless In-Place Upgrade:**
  - Keeps `applicationId "com.blaze.geminiftl.pro"` and fixed CI release signing key so upgrading preserves all existing cookies and preferences.

### Minimal Permissions (9 Total)

- `INTERNET`: Load Gemini and Antigravity web apps
- `WRITE_EXTERNAL_STORAGE` (`maxSdkVersion="28"`): Save Blob files on Android 9 and below
- `RECORD_AUDIO` / `MODIFY_AUDIO_SETTINGS`: Web voice input
- `POST_NOTIFICATIONS`: Android 13+ task alert & download notifications (requested lazily on demand)
- `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_SPECIAL_USE`: On-demand background task monitoring (Android 14/15/16)
- `ACCESS_NETWORK_STATE`: Local-only app-default `TRANSPORT_VPN` Kill-Switch & disconnect listener (0ms, 0 traffic)
- `WAKE_LOCK`: Bounded partial wake lock strictly held while `TaskMonitorService` monitors an active background task

### Download & Usage

1. Download the latest `GemOrbit-v*.apk` from [Releases](https://github.com/DAMNDAGER/GemOrbit/releases) and install directly.
2. If you use per-app proxy routing (e.g., FlClash), select **`GemOrbit` (`com.blaze.geminiftl.pro`)**.
3. **Tap** the floating switcher to switch between `Gemini` and `Antigravity`; **drag** vertically to reposition; **long-press** to open **Quick Settings** (background alerts, battery policy, default launch tab, Dual/Gemini-only/AGY-only mode, download mode, **My Downloads**, and memory release). You can also long-press the launcher icon for direct **Antigravity**, **Settings**, or **Reload** shortcuts.

### Cloud Build & Signing (GitHub Actions)

Configure four repository secrets under **Settings → Secrets and variables → Actions**: `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`. Every push to `main` builds, verifies via `apksigner`, and publishes `GemOrbit-v*.apk`.

---

## License & Credits

Licensed under **GNU General Public License v3.0 (GPL-3.0)**. See [LICENSE](LICENSE).

- Based on [BlazeFTL/GeminiAssist-FTL](https://github.com/BlazeFTL/GeminiAssist-FTL) (GPL-3.0)
- Original upstream: [AcideFluorhydrique/geminiAssist](https://github.com/AcideFluorhydrique/geminiAssist) (GPL-3.0)
