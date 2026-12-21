<div align="center">

# Gemini-Lite-Pro

**极简、秒开、零窥探的 Google Gemini 安卓轻量客户端**

[English (README.md)](README.md) · **简体中文**

[![Build APK](https://github.com/DAMNDAGER/Gemini-Lite-Pro/actions/workflows/BuildFork.yml/badge.svg)](https://github.com/DAMNDAGER/Gemini-Lite-Pro/actions/workflows/BuildFork.yml)
[![Release](https://img.shields.io/github/v/release/DAMNDAGER/Gemini-Lite-Pro?style=flat-square&label=release&color=9b72cb)](https://github.com/DAMNDAGER/Gemini-Lite-Pro/releases/latest)
![APK Size ~266 KB](https://img.shields.io/badge/APK-~266%20KB-1a73e8?style=flat-square)
![Android 5.0+](https://img.shields.io/badge/Android-5.0%2B-3DDC84?style=flat-square&logo=android&logoColor=white)
[![License: GPLv3](https://img.shields.io/badge/license-GPLv3-blue?style=flat-square)](LICENSE)

</div>

---

## 项目简介

**Gemini-Lite-Pro**（应用显示名：`Gemini-Lite Pro`）是一款基于 Android 系统原生 WebView 封装的 Google Gemini 轻量级客户端，修改自 [BlazeFTL/GeminiAssist-FTL](https://github.com/BlazeFTL/GeminiAssist-FTL)（上游：[AcideFluorhydrique/geminiAssist](https://github.com/AcideFluorhydrique/geminiAssist)），遵循 **GPL-3.0** 协议开源。

本项目专注于在**保证 Google 账号登录与 Agent 等全部网页功能 100% 稳定、绝不窥探手机隐私**的前提下，提供接近原生 App 的流畅开启体验。

---

## 核心功能与优化

### 1. 零悬浮纯净界面 + 自动去除下载推广
- 移除上游会破坏 Gemini Agent 侧边栏滚动的悬浮小盾牌与 500ms 轮询脚本，画面 0 悬浮遮挡。
- 内置静默脚本 `clean_promos.js`，自动隐藏「下载 Gemini 应用」按钮与启动偶发的**顶部蓝色下载推荐条**，仅做 CSS 隐藏，绝不破坏 Angular 节点或原有布局。

### 2. 长按引用「向 Gemini 提问」
- **应用内引用**：在 Gemini 回复中长按选中文字，浮动菜单最前方直接提供 **「向 Gemini 提问」**，点击自动以 `> 选中内容` 格式引用到输入框并聚焦键盘，不覆盖已有草稿。
- **跨应用划词/分享**：支持 Android 系统级 `ACTION_PROCESS_TEXT` 与文本分享，在微信、浏览器、阅读器里划词点 **「向 Gemini 提问」** 即可快速引用提问。

### 3. VPN 感知 + 后台冻结 + 热启动秒开（深度适配 FlClash / HyperOS）
- **后台零偷跑**：退到后台（`onStop`）立刻暂停 WebView 动画与所有 JS 定时器，不耗电、不偷跑流量。
- **按 VPN 状态智能处理返回键**：
  - VPN（如 FlClash）开启时，在首页按返回键温和退后台（配合 `RENDERER_PRIORITY_BOUND`），下次点开 **< 50ms 瞬时恢复**；
  - VPN 关闭时，按返回键直接彻底退出（`finish()`），绝不在无代理状态空挂后台。
- **未开 VPN 自动接续**：无 VPN 冷启动时立刻展示原生提示页（支持「仍然直接加载」），切去开启 FlClash 回来后自动感知 VPN 连通并立即开始加载；同时支持 `onRenderProcessGone()` 渲染进程回收自愈。

### 4. 冷启动提速 & 高刷 OLED 体验打磨
- **直连 `/app`**：已登录时自动跳过 `gemini.google.com/ → /app` 的 302 重定向，省去一次完整代理往返延迟。
- **早期预热 & 120Hz 防掉帧**：`GeminiApp` 后台线程预读注入脚本与主题配置；优化 `code_blocks.js` 首屏监听与状态栏 90ms 低频采样。
- **原生启动骨架与无悬浮配套**：深/浅色 OLED 无缝启动骨架屏、顶部 2dp 细进度条（遇登录页立刻撤离）、断网原生重试卡片、桌面长按图标 **「重新加载」** 快捷方式。

### 5. 保留的全部实用底层能力
- 分级返回手势（先关侧边栏/弹窗 → 再退历史 → 最后退后台/退出）
- 启动时去除 User-Agent 中的 `; wv` 与 `Version/x.x`，Google 登录与 Passkey/验证畅通无阻
- 状态栏与导航栏随页面深浅色动态同步（`theme_sync.js`）
- `blob:` / `data:` 附件与生成图片保存下载（`download_capture.js`）
- 多图/多文件上传、免 `CAMERA` 权限调用系统相机、系统默认数字助手（`ACTION_ASSIST`）入口
- `TrackerBlocker` 屏蔽 6 个纯广告统计域，不干扰 Google 核心服务与 WebView 原生缓存

### 6. 极简体积、独立包名与隐私承诺
- Release APK 仅约 **266 KB**，无任何第三方统计或闭源 SDK。
- 独立包名 `com.blaze.geminiftl.pro`，可与原版共存安装。
- 严格最小权限，禁止云端/换机备份（Cookie 不离开设备），关闭 WebView 遥测。

---

## 安装与使用建议

1. 在 [Releases](https://github.com/DAMNDAGER/Gemini-Lite-Pro/releases) 或 [Actions 最新成功构建的 Artifacts](https://github.com/DAMNDAGER/Gemini-Lite-Pro/actions) 下载 `Gemini-Lite-Pro-v*.apk` 安装。
2. 若在 FlClash 等代理工具中启用了分应用代理，请勾选 **`Gemini-Lite Pro`（`com.blaze.geminiftl.pro`）**。
3. 如需手动强制刷新页面，长按桌面应用图标点击 **「重新加载」** 即可。

---

## 云端编译与固定签名（GitHub Actions）

在仓库 **Settings → Secrets and variables → Actions** 中配置以下 4 个 Secrets 后，每次推送 `main` 分支都会自动产出同密钥签名的 Release APK（后续覆盖更新不掉登录）：

| Secret 名称 | 说明 |
| --- | --- |
| `KEYSTORE_BASE64` | 单行 Base64 编码的 PKCS12/JKS 密钥库 |
| `KEYSTORE_PASSWORD` | 密钥库密码 |
| `KEY_ALIAS` | 密钥别名（如 `gemini-lite-pro`） |
| `KEY_PASSWORD` | 密钥密码（PKCS12 格式下需与 `KEYSTORE_PASSWORD` 一致） |

---

## 开源协议与致谢

本项目采用 **GPL-3.0** 协议开源，详见 [LICENSE](LICENSE)。

- 基于 [BlazeFTL/GeminiAssist-FTL](https://github.com/BlazeFTL/GeminiAssist-FTL)（GPL-3.0）
- 原始上游项目：[AcideFluorhydrique/geminiAssist](https://github.com/AcideFluorhydrique/geminiAssist)（GPL-3.0）
- 参考与沿用组件：[gptAssist](https://github.com/woheller69/gptAssist)（GPL-3.0）、[GMaps WV](https://gitlab.com/divested-mobile/maps)（GPL-3.0）
