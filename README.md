<div align="center">

# GemOrbit

**极简、秒切、极致省内存的 Google Gemini + Antigravity 安卓轻量二合一客户端**  
*A lightweight, privacy-first Android dual-WebView client for [Google Gemini](https://gemini.google.com) & [Google Antigravity](https://antigravity.google.com).*

[简体中文](#简体中文) · [English](#english) · [完整中文文档 (README.zh.md)](README.zh.md)

[![Build APK](https://github.com/DAMNDAGER/GemOrbit/actions/workflows/BuildFork.yml/badge.svg)](https://github.com/DAMNDAGER/GemOrbit/actions/workflows/BuildFork.yml)
[![Release](https://img.shields.io/github/v/release/DAMNDAGER/GemOrbit?style=flat-square&label=release&color=9b72cb)](https://github.com/DAMNDAGER/GemOrbit/releases/latest)
![Android 5.0+](https://img.shields.io/badge/Android-5.0%2B-3DDC84?style=flat-square&logo=android&logoColor=white)
[![License: GPLv3](https://img.shields.io/badge/license-GPLv3-blue?style=flat-square)](LICENSE)

</div>

---

## 简体中文

**GemOrbit**（原 `Gemini-Lite-Pro` 原地升级更名）是一款轻量、开源、零第三方 SDK 的 Android 客户端，将 **Google Gemini** 与 **Google Antigravity** 融合于同一套原生 WebView 登录态中，遵循 **GPL-3.0** 协议。

### 核心特性（v2.0.0）

- **⚡ 弹性双 WebView 架构（冷启动纯单核 + 0ms 秒切 + 智能内存回收）**
  - **冷启动零额外开销**：启动时仅加载 `Gemini`，不预热 `Antigravity`，冷启动速度与内存占用与单页客户端一致。
  - **共享原生登录态、零风控**：原生共享 `CookieManager`，免二次登录；严禁伪造桌面 UA / 篡改 Client Hints，严禁向 `accounts.google.com` 注入任何脚本。
  - **右上边缘磁吸胶囊**：0dp 屏幕占用，自动半收折、深浅色 OLED 自适应、支持上下拖动与 Android 15 / 澎湃 OS 手势排除区（`setSystemGestureExclusionRects`），单击 0ms 秒切，长按管理后台提醒与一键释放内存；桌面图标支持长按直达 `Antigravity`。
  - **空闲自动降级回单核**：切回 `Gemini` 后，若 `Antigravity` 无活跃 Remote Control 与运行中/待确认任务，4 分钟空闲倒计时或触发系统 `onTrimMemory` 时自动 `destroy()` 释放约 100–150MB 内存，退回轻量单核。
- **🔔 低流量后台任务提醒（划掉必死 + 后台本地 VPN 守门）**
  - **零轮询双通道**：通过 Origin 严格隔离的 `window.Notification` 桥接 + 后台低频 DOM 跃迁兜底，及时推送 `Antigravity` 授权确认（`Needs you`）/ 任务完成与 `Gemini Agent` 提醒，点击通知直切对应页面。
  - **按需前台保活 & 划掉必死**：仅在开启提醒且存在活跃任务切后台时按需挂起低优先级静音通知，回前台即自动撤掉；Service 声明 `android:stopWithTask="true"` + `START_NOT_STICKY` + `onTaskRemoved()` 瞬间自停，**零开机自启、零 WorkManager / JobScheduler / AlarmManager**。
  - **后台本地 VPN 守门**：冷启动零 VPN 联网检测；仅在后台保活期间纯本地监听 `TRANSPORT_VPN`（0ms、0 流量），VPN 断开立即停止保活并冻结后台 WebView。
- **✨ 纯净阅读与类原生体验**
  - 静默清理推广横幅（`clean_promos.js`）、Material 3 侧边栏下拉刷新、数学公式感知 Quote Chip 引用、深浅色代码块行号与全屏阅读、120Hz 节流状态栏取色。
- **📦 无缝覆盖升级**
  - 严格保留包名 `com.blaze.geminiftl.pro` 与固定 Release 签名密钥，从旧版 `v1.0.10` 直接覆盖安装即可升级为 **GemOrbit**，完整保留登录 Cookie。

### 下载与安装

1. 前往 [Releases](https://github.com/DAMNDAGER/GemOrbit/releases) 下载 `GemOrbit-v2.0.0.apk` 并直接覆盖安装。
2. 如使用分应用代理（如 FlClash），勾选 **`GemOrbit`（`com.blaze.geminiftl.pro`）** 即可。
3. 长按屏幕边缘的**磁吸切换胶囊**可一键开启「按需后台任务提醒」或随时释放 `Antigravity` 内存。

---

## English

**GemOrbit** (renamed in-place from `Gemini-Lite-Pro`) is a lightweight, open-source, privacy-first Android client uniting **Google Gemini** (`gemini.google.com`) and **Google Antigravity** (`antigravity.google.com`) under **GPL-3.0**.

### Key Highlights (v2.0.0)

- **Elastic Dual-WebView Architecture:**
  - **Single-Core Cold Start:** Only initializes `Gemini` at launch; `Antigravity` is lazily instantiated on first switch with shared native `CookieManager` sessions and strict origin isolation (zero scripts on `accounts.google.com`, zero UA/Client Hints spoofing).
  - **Magnetic Edge Switcher Pill:** Zero vertical screen cost, auto-tucks and adapts to OLED light/dark surfaces, supports drag-to-dock with API 29+ `setSystemGestureExclusionRects()` so it never conflicts with edge-swipe back, and exposes a long-press menu + launcher shortcut.
  - **Smart Idle Reclamation:** Automatically lowers background renderer priority and destroys idle `Antigravity` instances after 4 minutes (or `onTrimMemory` when `BACKGROUND_IDLE`), reclaiming ~100–150MB while never killing active tasks.
- **Low-Data Background Task Alerts (Swipe-to-Kill Guaranteed):**
  - **Zero-Polling Dual Channel:** Origin-restricted `window.Notification` bridge + throttled background DOM transition fallback with deduplication & cooldown; tapping any alert switches directly to the target tab.
  - **On-Demand Foreground Service (`specialUse`):** Only runs while backgrounded with active tasks and stops immediately on returning to foreground, on task removal (`stopWithTask="true"`, `START_NOT_STICKY`, `onTaskRemoved()`), or when local `TRANSPORT_VPN` disconnects (0ms, 0 traffic). Zero boot receivers or background schedulers.
- **Seamless In-Place Upgrade:** Keeps `applicationId "com.blaze.geminiftl.pro"` and fixed CI release signing key so upgrading from `v1.0.10` preserves all cookies.

### Cloud Build & Signing (GitHub Actions)

Configure four repository secrets under **Settings → Secrets and variables → Actions**: `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`. Every push to `main` builds, verifies via `apksigner`, and publishes `GemOrbit-v*.apk`.

---

## License & Credits

Licensed under **GNU General Public License v3.0 (GPL-3.0)**. See [LICENSE](LICENSE).

- Based on [BlazeFTL/GeminiAssist-FTL](https://github.com/BlazeFTL/GeminiAssist-FTL) (GPL-3.0)
- Original upstream: [AcideFluorhydrique/geminiAssist](https://github.com/AcideFluorhydrique/geminiAssist) (GPL-3.0)
