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

### 核心特性（v2.0.15）

- **🛡️ 零 GMS 依赖、独立沙盒登录与零直连漏包（VPN Kill-Switch）**
  - 适配任意 Android 5.0+ 设备，对国产系统（澎湃 OS、ColorOS、OriginOS 等）与去谷歌（De-Googled）设备开箱即用。
  - 严禁伪造桌面 UA / 篡改 Client Hints，严禁向 `accounts.google.com` 注入任何脚本，零定位权限并无条件拒绝浏览器地理定位请求。
  - **零直连漏包（`VpnGuard`）**：严格绑定**本应用默认路由**（`getActiveNetwork()` + `registerDefaultNetworkCallback` 校验 `TRANSPORT_VPN`，分应用代理漏勾本 App 也能精准拦截）；无 VPN 严禁冷启动/懒加载 `loadUrl()`，断连 **0ms 急刹**（`stopLoading` + `onPause` + 进程级 `pauseTimers` + `WebViewClient` & `ServiceWorkerController` 底层 403 硬拦截），后台断连 12 秒零流量观察窗未恢复自动安全退出进程。
- **⚡ 弹性双 WebView 与三档运行模式**
  - **双端 / 仅 Gemini / 仅 AGY 三档运行模式**：可在快捷设置中随时切换。单端模式会彻底释放另一端 WebView 内存并隐藏悬浮球，同时把 GemOrbit 快捷设置淡蓝色融入对应网页的「设置」菜单中，亦可通过长按桌面图标直达。
  - **聚焦形变悬浮切换器 & 原生快捷设置**：0dp 垂直占用、自动半收折、深浅色 OLED 自适应、支持上下拖动与 Android 15 / 澎湃 OS 侧滑手势排除区（`setSystemGestureExclusionRects`）；单击 0ms 秒切，长按弹出原生快捷设置卡片（可配置后台提醒、省电策略、默认启动页、运行模式、下载方式与手动释放内存）。
  - **直达 `/remote` 与空闲智能内存回收**：已登录态下直达 Antigravity `/remote`；切回 Gemini 后，若 Antigravity 无活跃 Remote Control 与运行中/待确认任务，15 分钟空闲倒计时或系统内存紧张时自动 `destroy()` 释放约 100–150MB 内存。
- **🔔 无 FCM 低流量后台任务提醒（划掉必死 + 后台本地 VPN 守门）**
  - **零轮询双通道**：通过严格 Origin 隔离的 `window.Notification` 桥接（含已校验的 `antigravity.static.usercontent.goog` 子框架）+ WebRTC / Web Lock / DOM 状态机与 0ms 发送意图捕获，及时推送 Antigravity 授权确认（`Needs you`）/ 任务完成与 Gemini Agent 提醒，点击通知直切对应页面。
  - **按需前台保活 & 划掉必死**：仅在开启提醒且存在活跃任务切后台时按需挂起低优先级静音通知与有界 `WAKE_LOCK`，回前台即自动撤掉；Service 声明 `android:stopWithTask="true"` + `START_NOT_STICKY` + `onTaskRemoved()` 瞬间自停，**零开机自启、零 WorkManager / JobScheduler / AlarmManager**。
  - **0ms 本地 VPN 守门**：通过 `VpnGuard` 纯本地监听本应用默认路由 `TRANSPORT_VPN`（0ms、0 流量），VPN 断开瞬间立即停止保活并冻结全部 WebView，杜绝任何直连漏包。
- **📥 三档下载方式、内置「我的下载」与外链/图片增强**
  - **快捷设置内独立配置下载方式**（设好即生效，无需每次确认）：
    - **应用内（默认）**：HTTP(S) 与 `blob:`/`data:` 全部在 GemOrbit 本进程内流式下载（绝不把 Google Cookie 交给系统 `DownloadManager` 进程绕过分应用代理），统一归档至 **`Download/GemOrbit/`**，支持实时进度与可点击直接打开的通知。
    - **另存为**：通过系统原生文件选择器（SAF `ACTION_CREATE_DOCUMENT`）自选保存位置，全程保留应用内登录 Cookie 与分应用代理。
    - **默认浏览器**：`http(s)` 链接直接交由系统默认浏览器打开下载；`blob:`/`data:` 自动在应用内抓取缓存并通过 `FileProvider` 转交外部应用打开。
  - **内置「我的下载」面板**：点击快捷设置中的 **`查看下载 ›`** 即可查看应用内下载记录、明确看到 `Download/GemOrbit/` 保存目录、实时刷新下载进度与状态，支持单击打开、快捷分享以及一键跳转系统下载管理。
  - **外链不顶掉对话 & 长按图片菜单**：点击第三方外部链接（含 `target="_blank"`）自动由系统默认浏览器打开，同时确保 Google 登录/OAuth 跳转链安全留在应用内；长按图片弹出「保存图片 / 分享图片 / 复制链接」轻菜单，完整支持 `data:`、`blob:` 与 `http(s)`。
- **✨ 纯净阅读与类原生体验**
  - 静默清理推广横幅（`clean_promos.js`）、原生剪贴板写入兜底（彻底修复网页一键复制偶发失败）、Material 3 侧边栏下拉刷新、数学公式感知 Quote Chip 引用、中英本地化深浅色 6 行可折叠代码块与全屏阅读、120Hz 节流状态栏取色。
- **📦 无缝覆盖升级**
  - 严格保留包名 `com.blaze.geminiftl.pro` 与固定 Release 签名密钥，从旧版直接覆盖安装即可升级，完整保留登录 Cookie 与偏好设置。

### 权限清单（最小必要 9 项）

- `INTERNET`：加载 Gemini 与 Antigravity 网页
- `WRITE_EXTERNAL_STORAGE`（`maxSdkVersion="28"`）：兼容 Android 9 及以下保存 Blob 文件
- `RECORD_AUDIO` / `MODIFY_AUDIO_SETTINGS`：网页语音输入
- `POST_NOTIFICATIONS`：Android 13+ 任务提醒与文件下载完成通知（按需懒申请）
- `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_SPECIAL_USE`：Android 14/15/16 按需后台任务监听
- `ACCESS_NETWORK_STATE`：纯本地监听本应用默认路由 `TRANSPORT_VPN` 状态（0ms、0 流量）
- `WAKE_LOCK`：仅在 `TaskMonitorService` 监听活跃后台任务期间持有的有界局部唤醒锁

### 下载与使用

1. 前往 [Releases](https://github.com/DAMNDAGER/GemOrbit/releases) 下载最新 `GemOrbit-v*.apk` 并直接覆盖安装。
2. 如使用分应用代理（如 FlClash），勾选 **`GemOrbit`（`com.blaze.geminiftl.pro`）** 即可。
3. **单击**边缘悬浮球秒切 `Gemini` / `Antigravity`；**上下拖动**自定义停靠位置；**长按**悬浮球打开**快捷设置**（管理后台提醒、省电策略、默认启动页、双端/单端模式、下载方式、查看「我的下载」、释放内存或刷新页面）；**长按桌面图标**可直达 `Antigravity`、`快捷设置` 或 `重新加载`。

### 云端构建与签名（GitHub Actions）

在仓库 **Settings → Secrets and variables → Actions** 中配置四个密钥：`KEYSTORE_BASE64`、`KEYSTORE_PASSWORD`、`KEY_ALIAS`、`KEY_PASSWORD`。每次推送至 `main` 分支都会自动构建、通过 `apksigner` 验签并发布 `GemOrbit-v*.apk`。

---

## 开源协议与致谢

本项目遵循 **GNU General Public License v3.0 (GPL-3.0)** 开源协议，详见 [LICENSE](LICENSE)。

- 基于 [BlazeFTL/GeminiAssist-FTL](https://github.com/BlazeFTL/GeminiAssist-FTL) (GPL-3.0)
- 原始上游：[AcideFluorhydrique/geminiAssist](https://github.com/AcideFluorhydrique/geminiAssist) (GPL-3.0)
