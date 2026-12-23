# GemOrbit

**极简、秒切、极致省内存的 Google Gemini + Google Antigravity 安卓轻量二合一客户端。**

> 原 `Gemini-Lite-Pro` 已在 GitHub 原地更名为 **GemOrbit**（`https://github.com/DAMNDAGER/GemOrbit`）。包名 `com.blaze.geminiftl.pro` 与固定 Release 签名保持不变，从 `v1.0.10` 直接覆盖安装即可无缝升级，不掉登录。

## 为什么做 GemOrbit v2.0.0？

1. **冷启动纯单核，双核 0ms 秒切**：启动时仅加载 `Gemini`，不占用额外内存；点击屏幕边缘磁吸胶囊按需懒加载 `Antigravity`，两者共享原生 `CookieManager` 登录态。
2. **智能内存回收**：切回 `Gemini` 且 `Antigravity` 无活跃 Remote Control / 运行中 / 待确认任务时，空闲 4 分钟或触发 `onTrimMemory` 自动 `destroy()` 释放约 100–150MB 内存，退回单核。
3. **无 FCM 也能收到任务提醒**：通过严格限制 Origin 的 `window.Notification` 桥接 + 后台低频 DOM 状态跃迁兜底，及时推送 `Antigravity` 授权确认 / 任务完成与 `Gemini Agent` 提醒，点击通知直达对应页面。
4. **划掉必死 + 后台本地 VPN 守门**：
   - 按需前台保活 Service 仅在切后台且存在活跃任务时短暂拉起，回前台即刻关闭；
   - 强制 `stopWithTask="true"` + `START_NOT_STICKY` + `onTaskRemoved()` 瞬间清理，绝无后台残存与开机自启；
   - 仅在后台保活期间纯本地监听 `TRANSPORT_VPN`（0ms、0 流量），VPN 断开立刻停止保活并暂停 WebView。

## 权限清单（最小必要 8 项）

- `INTERNET`：加载 Gemini 与 Antigravity 网页
- `WRITE_EXTERNAL_STORAGE`（`maxSdkVersion="28"`）：兼容 Android 9 及以下保存 Blob 文件
- `RECORD_AUDIO` / `MODIFY_AUDIO_SETTINGS`：网页语音输入
- `POST_NOTIFICATIONS`：Android 13+ 任务提醒通知（按需懒申请）
- `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_SPECIAL_USE`：Android 14/15/16 按需后台任务监听
- `ACCESS_NETWORK_STATE`：仅后台本地监听 `TRANSPORT_VPN` 断开状态

## 安装与使用

1. 前往 [Releases](https://github.com/DAMNDAGER/GemOrbit/releases) 下载最新 `GemOrbit-v*.apk` 直接安装。
2. 在代理工具分应用列表中勾选 **`GemOrbit`（`com.blaze.geminiftl.pro`）**。
3. **单击**边缘磁吸胶囊秒切 `Gemini` / `Antigravity`；**上下拖动**可自定义停靠位置；**长按**胶囊可开启/关闭「按需后台任务提醒」、手动释放 `Antigravity` 内存或刷新当前页。

## 开源协议

本项目遵循 **GNU General Public License v3.0 (GPL-3.0)** 开源协议，详见 [LICENSE](LICENSE)。
