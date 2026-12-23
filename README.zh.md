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

> ### 无需接入系统级 Google 账号 / 零 Google Play (GMS) 依赖
>
> **无需在手机系统设置中绑定 Google 账号，也无需安装谷歌三件套，即可完整使用 Gemini 与 Antigravity。**
>
> 1. **国产系统与去谷歌设备开箱即用**：在独立 WebView 沙盒内直接网页登录即可使用，无需系统级 Google 账号绑定，无需谷歌框架（GSF/GMS）或 Google Play 商店。
> 2. **一次登录双端秒切，无 GMS 常驻与追踪**：`Gemini` 与 `Antigravity` 共享应用内登录态（原生 `CookieManager`），一次登录双端 0ms 秒切，无系统级 GMS 后台常驻与账号追踪。
> 3. **无 FCM 低流量后台提醒，划掉必死**：即使在没有 Firebase Cloud Messaging (FCM) 的环境下，也能通过按需监听实现低流量后台任务提醒；划掉后台彻底停止，绝不自启。

---

## 简体中文

**GemOrbit**（原 `Gemini-Lite-Pro` 在 GitHub 原地升级更名）是一款轻量、开源、零第三方 SDK 的 Android 客户端，将 **Google Gemini** 与 **Google Antigravity** 融合于同一套原生 WebView 登录态中，遵循 **GPL-3.0** 协议。

### 核心特性（v2.0.0）

- **🛡️ 零 GMS 依赖与独立沙盒登录**
  - 适配任意 Android 5.0+ 设备，对国产系统（澎湃 OS、ColorOS、OriginOS 等）与去谷歌（De-Googled）设备开箱即用。
  - 严禁伪造桌面 UA / 篡改 Client Hints，严禁向 `accounts.google.com` 注入任何脚本，零风控、零账号追踪。
- **⚡ 弹性双 WebView 架构（冷启动纯单核 + 0ms 秒切 + 智能内存回收）**
  - **冷启动零额外开销**：启动时仅加载 `Gemini`，不预热 `Antigravity`，冷启动速度与内存占用与单页客户端一致。
  - **右上边缘磁吸胶囊**：0dp 屏幕占用，自动半收折、深浅色 OLED 自适应、支持上下拖动与 Android 15 / 澎湃 OS 手势排除区（`setSystemGestureExclusionRects`），单击 0ms 秒切，长按管理后台提醒与一键释放内存；桌面图标支持长按直达 `Antigravity`。
  - **空闲自动降级回单核**：切回 `Gemini` 后，若 `Antigravity` 无活跃 Remote Control 与运行中/待确认任务，4 分钟空闲倒计时或触发系统 `onTrimMemory` 时自动 `destroy()` 释放约 100–150MB 内存，退回轻量单核。
- **🔔 无 FCM 低流量后台任务提醒（划掉必死 + 后台本地 VPN 守门）**
  - **零轮询双通道**：通过 Origin 严格隔离的 `window.Notification` 桥接 + 后台低频 DOM 跃迁兜底，及时推送 `Antigravity` 授权确认（`Needs you`）/ 任务完成与 `Gemini Agent` 提醒，点击通知直切对应页面。
  - **按需前台保活 & 划掉必死**：仅在开启提醒且存在活跃任务切后台时按需挂起低优先级静音通知，回前台即自动撤掉；Service 声明 `android:stopWithTask="true"` + `START_NOT_STICKY` + `onTaskRemoved()` 瞬间自停，**零开机自启、零 WorkManager / JobScheduler / AlarmManager**。
  - **后台本地 VPN 守门**：冷启动零 VPN 联网检测；仅在后台保活期间纯本地监听 `TRANSPORT_VPN`（0ms、0 流量），VPN 断开立即停止保活并冻结后台 WebView。
- **✨ 纯净阅读与类原生体验**
  - 静默清理推广横幅（`clean_promos.js`）、Material 3 侧边栏下拉刷新、数学公式感知 Quote Chip 引用、深浅色代码块行号与全屏阅读、120Hz 节流状态栏取色。
- **📦 无缝覆盖升级**
  - 严格保留包名 `com.blaze.geminiftl.pro` 与固定 Release 签名密钥，从旧版 `v1.0.10` 直接覆盖安装即可升级为 **GemOrbit**，完整保留登录 Cookie。

### 权限清单（最小必要 8 项）

- `INTERNET`：加载 Gemini 与 Antigravity 网页
- `WRITE_EXTERNAL_STORAGE`（`maxSdkVersion="28"`）：兼容 Android 9 及以下保存 Blob 文件
- `RECORD_AUDIO` / `MODIFY_AUDIO_SETTINGS`：网页语音输入
- `POST_NOTIFICATIONS`：Android 13+ 任务提醒通知（按需懒申请）
- `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_SPECIAL_USE`：Android 14/15/16 按需后台任务监听
- `ACCESS_NETWORK_STATE`：仅后台本地监听 `TRANSPORT_VPN` 断开状态

### 下载与使用

1. 前往 [Releases](https://github.com/DAMNDAGER/GemOrbit/releases) 下载 `GemOrbit-v2.0.0.apk` 并直接覆盖安装。
2. 如使用分应用代理（如 FlClash），勾选 **`GemOrbit`（`com.blaze.geminiftl.pro`）** 即可。
3. **单击**边缘磁吸胶囊秒切 `Gemini` / `Antigravity`；**上下拖动**可自定义停靠位置；**长按**胶囊可开启/关闭「按需后台任务提醒」、手动释放 `Antigravity` 内存或刷新当前页。

### 云端构建与签名（GitHub Actions）

在仓库 **Settings → Secrets and variables → Actions** 中配置四个密钥：`KEYSTORE_BASE64`、`KEYSTORE_PASSWORD`、`KEY_ALIAS`、`KEY_PASSWORD`。每次推送至 `main` 分支都会自动构建、通过 `apksigner` 验签并发布 `GemOrbit-v*.apk`。

---

## 开源协议与致谢

本项目遵循 **GNU General Public License v3.0 (GPL-3.0)** 开源协议，详见 [LICENSE](LICENSE)。

- 基于 [BlazeFTL/GeminiAssist-FTL](https://github.com/BlazeFTL/GeminiAssist-FTL) (GPL-3.0)
- 原始上游：[AcideFluorhydrique/geminiAssist](https://github.com/AcideFluorhydrique/geminiAssist) (GPL-3.0)
