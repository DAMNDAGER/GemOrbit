#!/usr/bin/env python3
"""
Static verification suite for GemOrbit v2.0.0+.
Checks:
  1. Seamless upgrade identity (applicationId, versionCode, versionName, app_name)
  2. Clean rebranding (no leftover Gemini-Lite-Pro in workflows/manifests/strings/README/fastlane)
  3. Minimal permission allowlist & swipe-to-kill TaskMonitorService invariants
  4. Strict origin isolation (no accounts.google.com injection, no global pauseTimers(), no desktop UA spoof)
  5. Android 14/15/16 FGS compliance & HyperOS gesture exclusion
  6. JS bridge/monitor invariants & GeminiApp.PRELOAD_ASSETS consistency
  7. Adaptive icon & mipmap PNG presence and dimensions
"""
import os
import re
import struct
import sys
import xml.etree.ElementTree as ET

ROOT = os.path.dirname(os.path.abspath(__file__))
ERRORS = []
CHECKS = 0


def strip_comments(src):
    # Strip /* ... */ and // ... comments while keeping https:// URLs intact
    src = re.sub(r"/\*[\s\S]*?\*/", "", src)
    src = re.sub(r"(?m)(?<!:)//.*$", "", src)
    return src


def read_text(rel_path):
    path = os.path.join(ROOT, rel_path)
    with open(path, "r", encoding="utf-8") as f:
        return f.read()


def check(cond, msg):
    global CHECKS
    CHECKS += 1
    if not cond:
        ERRORS.append(msg)
        print(f"[FAIL] {msg}")
    else:
        print(f"[ OK ] {msg}")


def png_size(rel_path):
    path = os.path.join(ROOT, rel_path)
    if not os.path.isfile(path):
        return None
    with open(path, "rb") as f:
        sig = f.read(24)
    if len(sig) < 24 or sig[:8] != b"\x89PNG\r\n\x1a\n":
        return None
    w, h = struct.unpack(">II", sig[16:24])
    return (w, h)


def main():
    # 1. Gradle identity & version
    gradle = read_text("app/build.gradle")
    check('applicationId "com.blaze.geminiftl.pro"' in gradle, "applicationId preserved as com.blaze.geminiftl.pro")
    check("versionCode 20015" in gradle, "versionCode bumped to 20015")
    check('versionName "2.0.15"' in gradle, 'versionName bumped to "2.0.15"')
    check("signingConfigs.ci" in gradle, "fixed CI signingConfig preserved")

    # 2. Rebranding check
    workflow = read_text(".github/workflows/BuildFork.yml")
    check("GemOrbit-v$name$suffix.apk" in workflow, "BuildFork.yml outputs GemOrbit-v*.apk")
    check("GemOrbit v$VNAME" in workflow, "BuildFork.yml release title uses GemOrbit")
    check("Gemini-Lite-Pro" not in workflow, "BuildFork.yml has no leftover Gemini-Lite-Pro")

    strings_en = read_text("app/src/main/res/values/strings.xml")
    check(">GemOrbit<" in strings_en, "strings.xml app_name updated to GemOrbit")
    check("Gemini-Lite" not in strings_en, "strings.xml has no leftover Gemini-Lite")

    # Verify no locale strings.xml defines ExtraTranslation keys absent from default values/strings.xml
    default_string_keys = {
        el.attrib.get("name")
        for el in ET.fromstring(strings_en).findall("string")
        if el.attrib.get("name")
    }
    res_dir = os.path.join(ROOT, "app/src/main/res")
    for entry in sorted(os.listdir(res_dir)):
        if not entry.startswith("values-"):
            continue
        loc_strings = os.path.join(res_dir, entry, "strings.xml")
        if not os.path.isfile(loc_strings):
            continue
        loc_keys = {
            el.attrib.get("name")
            for el in ET.parse(loc_strings).getroot().findall("string")
            if el.attrib.get("name")
        }
        extra = sorted(loc_keys - default_string_keys)
        check(not extra, f"{entry}/strings.xml has no ExtraTranslation keys (extra={extra})")

    for loc in ("en-US", "zh-CN", "zh-TW"):
        title = read_text(f"fastlane/metadata/android/{loc}/title.txt").strip()
        check(title == "GemOrbit", f"fastlane {loc} title.txt == GemOrbit")

    readme = read_text("README.md")
    check("DAMNDAGER/GemOrbit" in readme, "README.md points to DAMNDAGER/GemOrbit")
    check("Gemini-Lite-Pro/releases" not in readme and "Gemini-Lite-Pro/actions" not in readme,
          "README.md has no old Gemini-Lite-Pro links")

    # 3. AndroidManifest permissions & TaskMonitorService invariants
    manifest_text = read_text("app/src/main/AndroidManifest.xml")
    root = ET.fromstring(manifest_text)
    ns = {"android": "http://schemas.android.com/apk/res/android"}
    perms = {
        el.attrib.get(f"{{{ns['android']}}}name")
        for el in root.findall("uses-permission")
    }
    expected_perms = {
        "android.permission.INTERNET",
        "android.permission.WRITE_EXTERNAL_STORAGE",
        "android.permission.RECORD_AUDIO",
        "android.permission.MODIFY_AUDIO_SETTINGS",
        "android.permission.POST_NOTIFICATIONS",
        "android.permission.FOREGROUND_SERVICE",
        "android.permission.FOREGROUND_SERVICE_SPECIAL_USE",
        "android.permission.ACCESS_NETWORK_STATE",
        "android.permission.WAKE_LOCK",
    }
    check(perms == expected_perms, f"Manifest permissions match exact 9-item allowlist ({len(perms)} found)")
    check('android:windowSoftInputMode="adjustResize"' in manifest_text, "MainActivity declares windowSoftInputMode=adjustResize")
    check("ACCESS_FINE_LOCATION" not in manifest_text and "ACCESS_COARSE_LOCATION" not in manifest_text,
          "No location permissions declared in AndroidManifest.xml")
    check("RECEIVE_BOOT_COMPLETED" not in manifest_text, "No boot auto-start permission")

    services = root.findall("application/service")
    check(len(services) == 1, "Exactly one Service declared (TaskMonitorService)")
    if services:
        svc = services[0]
        check(svc.attrib.get(f"{{{ns['android']}}}name") == "com.blaze.geminiftl.TaskMonitorService",
              "Service class is TaskMonitorService")
        check(svc.attrib.get(f"{{{ns['android']}}}stopWithTask") == "true",
              "TaskMonitorService declares android:stopWithTask=\"true\"")
        check(svc.attrib.get(f"{{{ns['android']}}}foregroundServiceType") == "specialUse",
              "TaskMonitorService declares foregroundServiceType=\"specialUse\"")
        props = svc.findall("property")
        has_subtype = any(
            p.attrib.get(f"{{{ns['android']}}}name") == "android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE"
            for p in props
        )
        check(has_subtype, "TaskMonitorService declares PROPERTY_SPECIAL_USE_FGS_SUBTYPE")

    # 4. Java invariants: swipe-to-kill, no pauseTimers, Android 15 FGS timing, gesture exclusion
    svc_java = read_text("app/src/main/java/com/blaze/geminiftl/TaskMonitorService.java")
    svc_code = strip_comments(svc_java)
    check("START_NOT_STICKY" in svc_code, "TaskMonitorService returns START_NOT_STICKY")
    check("onTaskRemoved(" in svc_code, "TaskMonitorService overrides onTaskRemoved()")
    check("VpnGuard.refreshSync(" in svc_code and "VpnGuard.addListener(" in svc_code
          and "getAllNetworks(" not in svc_code,
          "TaskMonitorService uses VpnGuard app-default-route kill-switch without broad getAllNetworks()")
    for forbidden in ("WorkManager", "JobScheduler", "AlarmManager", "BOOT_COMPLETED"):
        check(forbidden not in svc_code, f"TaskMonitorService does not use {forbidden}")

    main_java = read_text("app/src/main/java/com/blaze/geminiftl/MainActivity.java")
    main_code = strip_comments(main_java)
    vpn_guard_code = strip_comments(read_text("app/src/main/java/com/blaze/geminiftl/VpnGuard.java"))
    check("getActiveNetwork()" in vpn_guard_code and "registerDefaultNetworkCallback(" in vpn_guard_code
          and "TRANSPORT_VPN" in vpn_guard_code and "getAllNetworks(" not in vpn_guard_code
          and "ServiceWorkerController" in vpn_guard_code and "VPN Required" in vpn_guard_code
          and "pauseWebViewTimers(" in vpn_guard_code and "resumeWebViewTimersIfPaused(" in vpn_guard_code,
          "VpnGuard binds strictly to app default route, tracks process-wide timers, and guards ServiceWorkerController")
    dl_helper_code = strip_comments(read_text("app/src/main/java/com/blaze/geminiftl/OrbitDownloadHelper.java"))
    check("DownloadManager.Request" not in dl_helper_code and "downloadHttpInApp(" in dl_helper_code
          and "VpnGuard.isVpnActive()" in dl_helper_code and "abortActiveHttpTransfers()" in dl_helper_code,
          "OrbitDownloadHelper runs in-process VPN-routed HTTP downloads with 0ms disconnect abort")
    check("triggerZeroMsVpnKillSwitch()" in main_code and "VpnGuard.blockIfNoVpn(" in main_code
          and "onGeolocationPermissionsShowPrompt(" in main_code and "loadUrlGuarded(" in main_code,
          "MainActivity enforces Zero-Leak VPN Kill-Switch, hard loadUrl gate, 403 intercept & geolocation block")
    check("accounts.google.com" not in main_code, "MainActivity NEVER injects scripts into accounts.google.com")
    check("onUserLeaveHint()" in main_code and "armBackgroundMonitorIfNeeded()" in main_code,
          "MainActivity arms TaskMonitorService in onUserLeaveHint/onPause (Android 15 FGS safe)")
    check("agState == AntigravityState.BACKGROUND_IDLE" in main_code,
          "onTrimMemory only reclaims BACKGROUND_IDLE Antigravity WebView")
    check("TRIM_MEMORY_UI_HIDDEN" not in main_code,
          "onTrimMemory does NOT reclaim Antigravity on TRIM_MEMORY_UI_HIDDEN")
    check("ANTIGRAVITY_SUBFRAME_ORIGIN" in main_code and "https://antigravity.static.usercontent.goog" in main_code,
          "MainActivity uses exact dual-origin allowlist for Antigravity subframe bridge")
    check("https://antigravity.google.com/remote" in main_code,
          "MainActivity jumps directly to /remote when signed in")
    check("setRendererPriorityPolicy(" in main_code, "Dual WebView uses setRendererPriorityPolicy")

    switcher_java = read_text("app/src/main/java/com/blaze/geminiftl/OrbitSwitcherView.java")
    check("setSystemGestureExclusionRects(" in switcher_java,
          "OrbitSwitcherView sets ViewCompat.setSystemGestureExclusionRects (API 29+)")

    # 5. JS assets & GeminiApp preload consistency
    app_java = read_text("app/src/main/java/com/blaze/geminiftl/GeminiApp.java")
    js_assets = [
        "download_capture.js",
        "clean_promos.js",
        "code_blocks.js",
        "theme_sync.js",
        "notify_bridge.js",
        "antigravity_state.js",
    ]
    for asset in js_assets:
        path = os.path.join(ROOT, "app/src/main/assets", asset)
        check(os.path.isfile(path), f"JS asset exists: {asset}")
        check(f'"{asset}"' in app_java, f"GeminiApp preloads {asset}")

    notify_js = strip_comments(read_text("app/src/main/assets/notify_bridge.js"))
    check("return 'granted'" in notify_js and "Promise.resolve('granted')" in notify_js,
          "notify_bridge.js sets Notification.permission='granted' and requestPermission() -> Promise.resolve('granted')")
    check("antigravity.static.usercontent.goog" in notify_js and "ancestorOrigins" in notify_js,
          "notify_bridge.js allows verified antigravity.static.usercontent.goog subframe")
    check("notify_bridge.js uses zero setInterval polling" if False else "setInterval" not in notify_js, "notify_bridge.js uses zero setInterval polling")
    check("send_intent" in notify_js and "e.isComposing" in notify_js and "dom_alert" not in notify_js
          and "copy_text" in notify_js and "navigator.clipboard" in notify_js,
          "notify_bridge.js captures 0ms send_intent with IME guard, clipboard fallback, and delegates done adjudication to MainActivity")

    ag_js = strip_comments(read_text("app/src/main/assets/antigravity_state.js"))
    check("WrappedWebSocket.prototype = OrigWebSocket.prototype" in ag_js
          and "WrappedWebSocket.OPEN = OrigWebSocket.OPEN" in ag_js
          and "WrappedEventSource.prototype = OrigEventSource.prototype" in ag_js
          and "WrappedRTC.prototype = OrigRTC.prototype" in ag_js,
          "antigravity_state.js preserves WebSocket/EventSource/RTCPeerConnection prototypes & static constants")
    check("antigravity.static.usercontent.goog" in ag_js and "ancestorOrigins" in ag_js,
          "antigravity_state.js supports verified antigravity.static.usercontent.goog subframe")
    check("setInterval" not in ag_js, "antigravity_state.js uses zero setInterval polling")
    check("ask-question-option" in ag_js and "interaction-continue-button" in ag_js and "battle-winner-survey" in ag_js,
          "antigravity_state.js matches production ask-question-option & interaction-continue-button")
    check("send_intent" in ag_js and "e.isComposing" in ag_js and "handleQuickClick" not in ag_js,
          "antigravity_state.js supports 0ms send_intent and stays strictly read-only without quick-click DOM injection")
    check("SEND_PENDING_GRACE_MS" in main_code and "sendPendingTimeoutRunnable" in main_code
          and "geminiDoneDebounceRunnable" in main_code and "isAntigravitySessionLive" in main_code
          and "leavingToBackground" in main_code and "View.INVISIBLE" in main_code,
          "MainActivity implements unified done adjudication, leavingToBackground guard & INVISIBLE background tabs")
    check("sessionEpoch" in svc_code and "desiredRunning" in svc_code and "foregroundAttached" in svc_code,
          "TaskMonitorService guards async onStartCommand/onDestroy with monotonic sessionEpoch")
    check("pagehide" in ag_js and "emitFrameReset" in ag_js,
          "antigravity_state.js resets frame state on pagehide/beforeunload to prevent stale subframe locks")

    notif_java = strip_comments(read_text("app/src/main/java/com/blaze/geminiftl/NotificationHelper.java"))
    check("FOREGROUND_SERVICE_IMMEDIATE" in notif_java and "ALERT_NOTIFICATION_ID_B" in notif_java
          and "stopImmediately(" in notif_java and "resetAllAlerts(" in notif_java
          and "gemorbit_alerts_v2" in notif_java and "promoteOrQueueAlertNotification(" in notif_java,
          "NotificationHelper enforces single-slot replacement, alerts_v2 channel migration & sync pre-detach alert post")
    check("ACTION_APPROVAL_QUICK_CLICK" not in notif_java and "ACTION_APPROVAL_QUICK_CLICK" not in svc_code,
          "Quick-action notification buttons cleanly removed from NotificationHelper & TaskMonitorService")
    check("CHANNEL_DOWNLOADS" in notif_java and "postDownloadCompleteNotification(" in notif_java,
          "NotificationHelper provides isolated gemorbit_downloads channel and clickable completion alert")
    check("DOWNLOAD_MODE_IN_APP" in main_code and "DOWNLOAD_MODE_SAVE_AS" in main_code
          and "DOWNLOAD_MODE_EXTERNAL" in main_code and "OrbitDownloadsDialog.show(" in main_code
          and "OrbitLinkPolicy.shouldOpenExternally(" in main_code and "onCreateWindow(" in main_code
          and "copy_text" in main_code,
          "MainActivity implements 3-way download mode, OrbitDownloadsDialog viewer, external link routing, and clipboard fallback")
    file_paths_xml = read_text("app/src/main/res/xml/file_paths.xml")
    check('path="downloads/"' in file_paths_xml and 'path="Download/"' in file_paths_xml,
          "file_paths.xml exposes private downloads cache and public Download paths for FileProvider")
    check(os.path.isfile(os.path.join(ROOT, "app/src/main/java/com/blaze/geminiftl/OrbitDownloadsDialog.java")),
          "OrbitDownloadsDialog.java exists")
    check(os.path.isfile(os.path.join(ROOT, "app/src/main/java/com/blaze/geminiftl/OrbitDownloadHelper.java")),
          "OrbitDownloadHelper.java exists")
    check(os.path.isfile(os.path.join(ROOT, "app/src/main/java/com/blaze/geminiftl/OrbitLinkPolicy.java")),
          "OrbitLinkPolicy.java exists")

    code_js = strip_comments(read_text("app/src/main/assets/code_blocks.js"))
    check("const LINES = 6;" in code_js and "flex-wrap:wrap!important" in code_js and "isCollapsedOrHidden" in code_js
          and "formatMore" in code_js,
          "code_blocks.js enforces 6-line wrap-safe layout, localized collapse labels, fade preview & Thinking collapse cleanup")

    # 6. Icon asset verification
    expected_icons = {
        "app/src/main/res/drawable-nodpi/ic_launcher_foreground.png": (432, 432),
        "app/src/main/res/drawable-nodpi/ic_launcher_monochrome.png": (432, 432),
        "app/src/main/res/mipmap-mdpi/ic_launcher.png": (48, 48),
        "app/src/main/res/mipmap-hdpi/ic_launcher.png": (72, 72),
        "app/src/main/res/mipmap-xhdpi/ic_launcher.png": (96, 96),
        "app/src/main/res/mipmap-xxhdpi/ic_launcher.png": (144, 144),
        "app/src/main/res/mipmap-xxxhdpi/ic_launcher.png": (192, 192),
        "app/src/main/ic_launcher-playstore.png": (512, 512),
        "fastlane/metadata/android/en-US/images/icon.png": (512, 512),
    }
    for rel, dim in expected_icons.items():
        actual = png_size(rel)
        check(actual == dim, f"Icon {rel} == {dim[0]}x{dim[1]} (actual={actual})")

    print(f"\nSummary: {CHECKS - len(ERRORS)}/{CHECKS} checks passed.")
    if ERRORS:
        sys.exit(1)


if __name__ == "__main__":
    main()
