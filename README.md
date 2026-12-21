<div align="center">

# Gemini-Lite-Pro

**A clean, lightweight Android WebView wrapper for [Google Gemini](https://gemini.google.com) — with a decoupled floating Element Blocker and independent package ID.**

[![Release](https://img.shields.io/github/v/release/DAMNDAGER/Gemini-Lite-Pro?style=flat-square&label=release&color=9b72cb)](https://github.com/DAMNDAGER/Gemini-Lite-Pro/releases/latest)
[![Android 5.0+](https://img.shields.io/badge/Android-5.0%2B-3DDC84?style=flat-square&logo=android&logoColor=white)](https://github.com/DAMNDAGER/Gemini-Lite-Pro/actions)
[![License: GPLv3](https://img.shields.io/badge/license-GPLv3-blue?style=flat-square)](LICENSE)

</div>

---

## About

**Gemini-Lite-Pro** (`Gemini-Lite Pro`) is modified from [BlazeFTL/GeminiAssist-FTL](https://github.com/BlazeFTL/GeminiAssist-FTL) (which itself builds on [AcideFluorhydrique/geminiAssist](https://github.com/AcideFluorhydrique/geminiAssist)) and is distributed under the **GNU General Public License v3.0 (GPL-3.0)**.

### Key Improvements in Gemini-Lite-Pro

1. **Decoupled Floating Element Blocker (Fixes Gemini Agent Page UI & Sidebar Scroll Bug)**
   - Upstream `element_blocker.js` searched for Gemini's header/avatar DOM nodes (`a[href*="/SignOutOptions"]`, etc.) and mutated host container styles (`translate` and `overflow: visible`) to shift buttons left. On the newer Gemini Agent layout, this caused the shield button to jump to the bottom-left, broke sidebar chat list scrolling, and pushed the bottom-left avatar and settings off-screen.
   - **Gemini-Lite-Pro** completely decouples the Element Blocker from Gemini's internal DOM:
     - Mounts the shield button (and optional Diagnostics tune button) in an isolated closed **Shadow DOM** floating dock on `document.documentElement` using `position: fixed`, without ever modifying Gemini's DOM layout or container styles.
     - Defaults to the upper-middle right safe area, avoiding the top bar, bottom prompt input, and system edge-back gesture zone.
     - Supports **free touch dragging** with automatic **left/right edge snapping** and position persistence via `localStorage`.
     - Clearly distinguishes drag vs. tap, stays subtle at low opacity while reading, wakes to full clarity on interaction, hides automatically during element-selection mode, and ignores itself so it cannot be accidentally blocked.
     - Preserves all Element Blocker capabilities: interactive selector picker, DOM tree navigator, ancestor depth control, live preview/restore, per-rule restore/copy, two-tap "Clear all blocks", and Diagnostics bridge compatibility.
2. **Independent Package ID (`com.blaze.geminiftl.pro`)**
   - Uses `applicationId "com.blaze.geminiftl.pro"` and app name **Gemini-Lite Pro**, allowing side-by-side installation with the original app while keeping `FileProvider` camera capture and file sharing intact via `${applicationId}.fileprovider`.
3. **Fixed-Key Release APK CI Workflow**
   - GitHub Actions builds a consistently signed **Release APK** (`assembleRelease`) on every push to `main` and uploads it as a workflow artifact, with manual `workflow_dispatch` support for version bumps, Diagnostics builds, and GitHub Releases.

### Inherited Core Features

- **Tiered Back Gesture:** Closes open sidebars, menus, or dialogs first, then navigates WebView history, and finally exits the app.
- **Clean Mobile User-Agent:** Strips `; wv` and `Version/x.x` markers at startup for seamless Google sign-in.
- **Dynamic System Bars:** `theme_sync.js` + live sampling keep status and navigation bars matched to Gemini's light/dark theme.
- **Full Attachment & Media Support:** `download_capture.js` for `blob:`/`data:` downloads, multi-photo/multi-file selection, camera capture without requiring `CAMERA` permission, and Android Digital Assistant (`ACTION_ASSIST`) entry.
- **Tracker Blocking:** `TrackerBlocker.java` drops analytics and ad domains while preserving WebView caching.

---

## Cloud Build & Signing (GitHub Actions)

Configure the following four repository secrets under **Settings → Secrets and variables → Actions**:

| Secret | Description |
| --- | --- |
| `KEYSTORE_BASE64` | Single-line Base64-encoded PKCS12/JKS keystore file |
| `KEYSTORE_PASSWORD` | Keystore password |
| `KEY_ALIAS` | Key alias (e.g. `gemini-lite-pro`) |
| `KEY_PASSWORD` | Key password (must match `KEYSTORE_PASSWORD` for PKCS12) |

Every push to `main` triggers `.github/workflows/BuildFork.yml` to build, verify the signature via `apksigner`, and upload `Gemini-Lite-Pro-v<version>.apk` as an artifact.

---

## License & Credits

Licensed under **GPL-3.0**. See [LICENSE](LICENSE) for full terms.

- Based on [BlazeFTL/GeminiAssist-FTL](https://github.com/BlazeFTL/GeminiAssist-FTL) (GPL-3.0)
- Original upstream: [AcideFluorhydrique/geminiAssist](https://github.com/AcideFluorhydrique/geminiAssist) (GPL-3.0)
- Includes components from [gptAssist](https://github.com/woheller69/gptAssist) (GPL-3.0) and [GMaps WV](https://gitlab.com/divested-mobile/maps) (GPL-3.0)
