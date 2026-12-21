<div align="center">

# Gemini-Lite-Pro

**A clean, fast, privacy-first Android WebView wrapper for [Google Gemini](https://gemini.google.com) — zero floating clutter, instant warm resume, VPN-aware background freeze, and independent package ID.**

[![Release](https://img.shields.io/github/v/release/DAMNDAGER/Gemini-Lite-Pro?style=flat-square&label=release&color=9b72cb)](https://github.com/DAMNDAGER/Gemini-Lite-Pro/releases/latest)
[![Android 5.0+](https://img.shields.io/badge/Android-5.0%2B-3DDC84?style=flat-square&logo=android&logoColor=white)](https://github.com/DAMNDAGER/Gemini-Lite-Pro/actions)
[![License: GPLv3](https://img.shields.io/badge/license-GPLv3-blue?style=flat-square)](LICENSE)

</div>

---

## About

**Gemini-Lite-Pro** (`Gemini-Lite Pro`) is modified from [BlazeFTL/GeminiAssist-FTL](https://github.com/BlazeFTL/GeminiAssist-FTL) (which itself builds on [AcideFluorhydrique/geminiAssist](https://github.com/AcideFluorhydrique/geminiAssist)) and is distributed under the **GNU General Public License v3.0 (GPL-3.0)**.

### Key Improvements in Gemini-Lite-Pro

1. **Zero Floating UI + Silent App-Promo Removal (`clean_promos.js`)**
   - Removes the legacy floating Element Blocker shield (which caused Gemini Agent page UI glitches and sidebar scrolling failures, and ran a 500ms polling loop).
   - Injects a lightweight, zero-UI promo cleaner on `gemini.google.com` that silently hides "Download Gemini app" buttons and the occasional top blue app-recommendation banner using CSS + guarded DOM rules — never removing Angular nodes and never modifying ancestor `overflow`/`translate` styles.
2. **Instant Warm Resume + VPN-Aware Background Freeze**
   - Uses only Android's standard `ACCESS_NETWORK_STATE` permission to check `NetworkCapabilities.TRANSPORT_VPN` (zero device identifiers, zero app-list scanning, zero analytics).
   - **Instant Background Freeze:** `onStop()` immediately pauses WebView animations and JS timers (`onPause()` + `pauseTimers()`), eliminating background polling and battery drain.
   - **Smart Back Behavior:** When VPN (e.g. FlClash) is active, pressing Back on the home page moves the frozen task to background (`moveTaskToBack(true)`) with `RENDERER_PRIORITY_BOUND`, delivering **< 50ms instant warm resume**; when VPN is off, pressing Back exits completely (`finish()`) so the app never lingers without VPN.
   - **No-VPN Launch Guard & Auto-Resume:** Cold-starting without VPN immediately displays a clean native prompt (with a "Load anyway" option) instead of hanging on a timeout, and automatically loads as soon as you switch back after enabling VPN.
   - **Self-Healing Renderer:** Handles `onRenderProcessGone()` gracefully if Android ever reclaims the background renderer.
3. **Faster Cold Start & High-Refresh OLED Polish**
   - **Direct `/app` Entry:** Skips the `gemini.google.com/ -> /app` 302 redirect RTT when already signed in, while keeping the official sign-in flow untouched when signed out.
   - **Early Pre-Warm (`GeminiApp`):** Preloads local JS assets and theme preferences off the UI thread before `MainActivity` inflates `WebView`; removes blocking `WebSettings.getDefaultUserAgent()` calls and unused third-party `FreeDroidWarn` dependency.
   - **120Hz & OLED Smoothness:** Throttles `PixelCopy` status-bar sampling (90ms with early settle) and `code_blocks.js` startup `MutationObserver`; adds a seamless light/dark native startup skeleton + 2dp progress bar (auto-dismissed immediately on Google sign-in pages) and a native network-error retry screen.
   - **Launcher Long-Press Shortcut:** Provides a native **Reload** shortcut on the launcher icon without adding any on-screen buttons.
4. **Independent Package ID (`com.blaze.geminiftl.pro`) & Fixed-Key Release CI**
   - Installs side-by-side with the original app while keeping `FileProvider` camera capture and file sharing intact via `${applicationId}.fileprovider`.
   - GitHub Actions builds a consistently signed R8-minified **Release APK** (`assembleRelease`) on every push to `main`.

---

## License & Credits

Licensed under **GPL-3.0**. See [LICENSE](LICENSE) for full terms.

- Based on [BlazeFTL/GeminiAssist-FTL](https://github.com/BlazeFTL/GeminiAssist-FTL) (GPL-3.0)
- Original upstream: [AcideFluorhydrique/geminiAssist](https://github.com/AcideFluorhydrique/geminiAssist) (GPL-3.0)
- Includes components from [gptAssist](https://github.com/woheller69/gptAssist) (GPL-3.0) and [GMaps WV](https://gitlab.com/divested-mobile/maps) (GPL-3.0)
