<div align="center">

# Gemini-Lite-Pro

**极简、秒开、零窥探的 Google Gemini 安卓轻量客户端**  
*A clean, fast, privacy-first Android WebView client for [Google Gemini](https://gemini.google.com).*

[简体中文](#简体中文) · [English](#english) · [完整中文文档 (README.zh.md)](README.zh.md)

[![Build APK](https://github.com/DAMNDAGER/Gemini-Lite-Pro/actions/workflows/BuildFork.yml/badge.svg)](https://github.com/DAMNDAGER/Gemini-Lite-Pro/actions/workflows/BuildFork.yml)
[![Release](https://img.shields.io/github/v/release/DAMNDAGER/Gemini-Lite-Pro?style=flat-square&label=release&color=9b72cb)](https://github.com/DAMNDAGER/Gemini-Lite-Pro/releases/latest)
![APK Size ~266 KB](https://img.shields.io/badge/APK-~266%20KB-1a73e8?style=flat-square)
![Android 5.0+](https://img.shields.io/badge/Android-5.0%2B-3DDC84?style=flat-square&logo=android&logoColor=white)
[![License: GPLv3](https://img.shields.io/badge/license-GPLv3-blue?style=flat-square)](LICENSE)

</div>

---

## 简体中文

**Gemini-Lite-Pro**（应用显示名：`Gemini-Lite Pro`）基于 [BlazeFTL/GeminiAssist-FTL](https://github.com/BlazeFTL/GeminiAssist-FTL) 与上游 [AcideFluorhydrique/geminiAssist](https://github.com/AcideFluorhydrique/geminiAssist) 深度重构优化，遵循 **GPL-3.0** 开源协议。

相比原版，它在保证 **Google 账号登录与运行 100% 稳定**、**零第三方 SDK / 零隐私窥探** 的前提下，聚焦于 **纯净界面、秒开速度、代理友好（如 FlClash）与高刷 OLED 体验**。

### 核心特性与优化

- **🧹 零悬浮净化界面（彻底修复 Gemini Agent 页面错位）**
  - 移除原版会导致 Gemini Agent 页面错位和侧边栏无法滑动的悬浮盾牌脚本，页面零遮挡。
  - 内置轻量静默规则 `clean_promos.js`，自动隐藏网页中的「下载 Gemini 应用」按钮与启动偶发的**顶部蓝色推荐条**，不删除 Angular 节点、不修改布局样式。
- **💬 长按引用「向 Gemini 提问」（应用内 + 跨应用）**
  - **应用内**：在对话中长按选中任意文本，浮动菜单置顶显示 **「向 Gemini 提问」**，一键以 Markdown 引用格式（`> 选中内容`）填入底部输入框并聚焦键盘。
  - **跨应用**：注册系统级 `ACTION_PROCESS_TEXT` 与文本分享，在微信、浏览器、笔记中划词点击 **「向 Gemini 提问」** 即可直接唤起并自动引用提问。
- **⚡ 类原生秒开 + VPN 感知后台冻结（深度契合 FlClash / HyperOS）**
  - **退后台即冻结**：切后台立即暂停 WebView JS 定时器与动画，后台零偷跑流量、不耗电。
  - **智能返回键**：开启 VPN（如 FlClash）时按返回键温和退后台，配合渲染进程保护实现 **< 50ms 再次点开秒恢复**；未开 VPN 时按返回键直接彻底退出，绝不空挂后台。
  - **未开 VPN 友好接续**：无 VPN 冷启动时秒出原生提示（也可选择「仍然直接加载」），切去开启 VPN 返回后自动开始加载；支持 `onRenderProcessGone()` 渲染进程回收自愈。
- **🚀 冷启动提速 & 120Hz OLED 屏幕打磨**
  - 已登录用户直连 `/app` 省去一次代理 302 重定向往返；`GeminiApp` 后台线程预热本地脚本与主题配置。
  - 节流代码块全局监听与 90ms 低频状态栏采样，高刷屏滑动更顺滑；配备深/浅色 OLED 无缝启动骨架屏、顶部 2dp 进度条（登录页自动撤离绝不遮挡）、断网重试页及桌面长按图标 **「重新加载」** 快捷方式。
- **🔒 极简体积与严格隐私底线**
  - R8 混淆 Release APK 仅 **~266 KB**，零第三方统计/闭源库，禁止云端与换机备份 Cookie，关闭 WebView 遥测。
  - 仅使用系统原生 WebView 与最小必要权限（新增的 `ACCESS_NETWORK_STATE` 仅检测标准 `TRANSPORT_VPN` 通道状态，不读取任何设备或应用信息）。
- **📦 独立包名 & 固定密钥云端编译**
  - 使用独立包名 `com.blaze.geminiftl.pro`，可与原版共存安装；GitHub Actions 每次推送自动编译固定签名 Release APK，后续直接覆盖更新不掉登录。

### 下载与安装

1. 前往 [Releases](https://github.com/DAMNDAGER/Gemini-Lite-Pro/releases) 或 [Actions 最新成功构建的 Artifacts](https://github.com/DAMNDAGER/Gemini-Lite-Pro/actions) 下载 `Gemini-Lite-Pro-v*.apk`。
2. 在手机上安装并打开 **Gemini-Lite Pro**，登录你的 Google 账号即可使用。
3. 如使用 FlClash 分应用代理，请在代理列表中勾选 **`Gemini-Lite Pro`（`com.blaze.geminiftl.pro`）**。

---

## English

**Gemini-Lite-Pro** (`Gemini-Lite Pro`) is a clean, lightweight Android WebView wrapper for [Google Gemini](https://gemini.google.com), modified from [BlazeFTL/GeminiAssist-FTL](https://github.com/BlazeFTL/GeminiAssist-FTL) (upstream: [AcideFluorhydrique/geminiAssist](https://github.com/AcideFluorhydrique/geminiAssist)) under **GPL-3.0**.

### Key Highlights

- **Zero Floating UI & Silent Promo Removal (`clean_promos.js`):** Removes the legacy floating Element Blocker shield (fixing Gemini Agent layout glitches and sidebar scroll lock) and silently hides "Download Gemini app" buttons and the top blue app-promo banner without mutating Angular layout containers.
- **Ask Gemini Quote (In-App & System-Wide):**
  - Long-press text inside any Gemini reply and tap **Ask Gemini** at the front of the selection toolbar to quote (`> ...`) directly into the prompt box.
  - Supports Android `ACTION_PROCESS_TEXT` and `ACTION_SEND` (`text/plain`) so selecting text in any app can quote straight into Gemini-Lite Pro.
- **Instant Warm Resume & VPN-Aware Background Freeze:**
  - Freezes WebView JS timers immediately in `onStop()` (zero background polling).
  - Pressing Back on the home page moves the frozen task to background (`moveTaskToBack(true)`) for **< 50ms warm resume** when VPN is active, or exits completely (`finish()`) when VPN is off.
  - Cold-starting without VPN shows a clean native prompt and automatically starts loading upon returning with VPN enabled; handles `onRenderProcessGone()` cleanly.
- **Faster Cold Start & High-Refresh OLED Polish:**
  - Skips the `/` → `/app` 302 redirect RTT when already signed in; preloads local assets off the UI thread (`GeminiApp`); throttles `code_blocks.js` and `PixelCopy` sampling for 120Hz fluidity; adds light/dark OLED startup skeleton, 2dp progress bar, network retry overlay, and a launcher long-press **Reload** shortcut.
- **Tiny & Privacy-First (~266 KB):** No third-party analytics/SDKs, `allowBackup="false"`, `MetricsOptOut="true"`, minimal permissions (`ACCESS_NETWORK_STATE` checks only standard `TRANSPORT_VPN`), and independent package ID `com.blaze.geminiftl.pro` for side-by-side installation.

### Cloud Build & Signing (GitHub Actions)

Configure four repository secrets under **Settings → Secrets and variables → Actions**:

| Secret | Description |
| --- | --- |
| `KEYSTORE_BASE64` | Single-line Base64-encoded PKCS12/JKS keystore file |
| `KEYSTORE_PASSWORD` | Keystore password |
| `KEY_ALIAS` | Key alias (e.g. `gemini-lite-pro`) |
| `KEY_PASSWORD` | Key password (must match `KEYSTORE_PASSWORD` for PKCS12) |

Every push to `main` builds and signs a Release APK verified with `apksigner`. Use **Actions → Build APK → Run workflow** to bump versions or publish a GitHub Release.

---

## License & Credits

Licensed under **GNU General Public License v3.0 (GPL-3.0)**. See [LICENSE](LICENSE).

- Based on [BlazeFTL/GeminiAssist-FTL](https://github.com/BlazeFTL/GeminiAssist-FTL) (GPL-3.0)
- Original upstream: [AcideFluorhydrique/geminiAssist](https://github.com/AcideFluorhydrique/geminiAssist) (GPL-3.0)
- Includes components from [gptAssist](https://github.com/woheller69/gptAssist) (GPL-3.0) and [GMaps WV](https://gitlab.com/divested-mobile/maps) (GPL-3.0)
