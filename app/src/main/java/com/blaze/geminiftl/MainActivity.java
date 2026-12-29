/*
Copyright (c) 2017-2019 Divested Computing Group
This program is free software: you can redistribute it and/or modify
it under the terms of the GNU General Public License as published by
the Free Software Foundation, either version 3 of the License, or
(at your option) any later version.
This program is distributed in the hope that it will be useful,
but WITHOUT ANY WARRANTY; without even the implied warranty of
MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
GNU General Public License for more details.
You should have received a copy of the GNU General Public License
along with this program.  If not, see <https://www.gnu.org/licenses/>.
*/
package com.blaze.geminiftl;

import static android.webkit.WebView.HitTestResult.IMAGE_TYPE;
import static android.webkit.WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE;

import android.Manifest;
import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.annotation.TargetApi;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentCallbacks2;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Message;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.util.Base64;
import android.util.Log;
import android.util.TypedValue;
import android.view.ContextMenu;
import android.view.KeyEvent;
import android.view.Menu;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.PathInterpolator;
import android.webkit.ConsoleMessage;
import android.webkit.CookieManager;
import android.webkit.MimeTypeMap;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.URLUtil;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.FileProvider;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.webkit.URLUtilCompat;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.Locale;
import java.util.Set;

public class MainActivity extends Activity implements TaskMonitorService.Callback {

    private static final String TAG = "GemOrbit";
    private static final String GEMINI_ORIGIN = "https://gemini.google.com";
    private static final String GEMINI_ROOT_URL = "https://gemini.google.com/";
    private static final String GEMINI_APP_URL = "https://gemini.google.com/app";
    private static final String ANTIGRAVITY_ORIGIN = "https://antigravity.google.com";
    private static final String ANTIGRAVITY_SUBFRAME_ORIGIN = "https://antigravity.static.usercontent.goog";
    private static final String ANTIGRAVITY_URL = "https://antigravity.google.com/";
    private static final String ANTIGRAVITY_REMOTE_URL = "https://antigravity.google.com/remote";

    private static final String ACTION_RELOAD = "com.blaze.geminiftl.pro.ACTION_RELOAD";
    private static final String ACTION_OPEN_ANTIGRAVITY = "com.blaze.geminiftl.pro.ACTION_OPEN_ANTIGRAVITY";
    private static final String ACTION_OPEN_SETTINGS = "com.blaze.geminiftl.pro.ACTION_OPEN_SETTINGS";
    private static final String THEME_JS_OBJECT = "geminiLiteTheme";
    private static final String DOWNLOAD_JS_OBJECT = "geminiAssistDownload";
    private static final String BRIDGE_JS_OBJECT = "gemOrbitBridge";

    private static final String PREFS = "gemini_lite";
    private static final String KEY_BG_ALERTS = "bg_alerts_enabled";
    private static final String KEY_DEFAULT_START_TAB = "default_start_tab";
    private static final String KEY_SWITCHER_ENABLED = "switcher_enabled";
    private static final String KEY_APP_MODE = "app_mode";
    static final int MODE_DUAL = 0;
    static final int MODE_GEMINI_ONLY = 1;
    static final int MODE_AGY_ONLY = 2;

    static final int DOWNLOAD_MODE_IN_APP = OrbitDownloadHelper.MODE_IN_APP;
    static final int DOWNLOAD_MODE_SAVE_AS = OrbitDownloadHelper.MODE_SAVE_AS;
    static final int DOWNLOAD_MODE_EXTERNAL = OrbitDownloadHelper.MODE_EXTERNAL;

    private static final int TAB_GEMINI = 0;
    private static final int TAB_ANTIGRAVITY = 1;
    private static final long AG_IDLE_RECLAIM_MS = 15 * 60 * 1000L; // 15 minutes idle auto-reclaim
    private static final long AG_LOW_MEM_MIN_IDLE_MS = 3 * 60 * 1000L; // Avoid reclaiming on transient low-mem trims
    private static final long SEND_PENDING_GRACE_MS = 12_000L; // Short grace window for instant swipe-home after Send
    private static final long VPN_BG_EXIT_MS = 12_000L; // 12s zero-traffic background reconnect window before safe exit
    private static final long SPLASH_FALLBACK_TIMEOUT_MS = 10_000L; // Safety cap while waiting for Gemini DOM readiness
    private static final long SPLASH_READY_POLL_MS = 180L;

    private enum AntigravityState {
        DESTROYED,
        FOREGROUND,
        BACKGROUND_ACTIVE,
        BACKGROUND_IDLE
    }

    // Minimal floating entry only injected in optional -Pdiagnostics=true builds
    private static final String DIAG_BTN_JS = "(function(){if(window.top!==window||window.__glpDiagBtn||!window.ftlDiag)return;window.__glpDiagBtn=true;"
            + "function add(){if(!document.body)return;var b=document.createElement('button');b.type='button';b.textContent='Diag';"
            + "b.style.cssText='position:fixed;right:10px;top:72px;z-index:2147483647;padding:6px 10px;border-radius:16px;border:1px solid rgba(128,128,128,.35);background:rgba(32,33,36,.82);color:#fff;font:12px system-ui,sans-serif;opacity:.65';"
            + "b.onclick=function(){try{window.ftlDiag.postMessage('open');}catch(e){}};document.body.appendChild(b);}"
            + "if(document.readyState==='loading')document.addEventListener('DOMContentLoaded',add);else add();})();";

    // A generated file can be made by a frame on another origin. Any frame may load the script and post, but the
    // script only acts inside Gemini/Antigravity pages and onFrameMessage() checks the page again.
    private static final Set<String> FRAME_ORIGINS = Collections.singleton("*");
    private final java.util.Map<String, androidx.webkit.JavaScriptReplyProxy> frameProxies = new java.util.HashMap<>();
    private androidx.webkit.JavaScriptReplyProxy gemBridgeProxy = null;
    private androidx.webkit.JavaScriptReplyProxy agTopBridgeProxy = null;
    private androidx.webkit.JavaScriptReplyProxy agSubBridgeProxy = null;

    private final Context context = this;
    private FrameLayout rootContainer;
    private FrameLayout webViewHost;
    private WebView chatWebView = null;
    private WebView antigravityWebView = null;
    private CookieManager chatCookieManager = null;
    private OrbitSwitcherView orbitSwitcher;

    private int activeTab = TAB_GEMINI;
    private AntigravityState agState = AntigravityState.DESTROYED;
    private String lastAntigravityUrl = null;

    // Live task state reported by notify_bridge.js & antigravity_state.js
    private boolean geminiRunning = false;
    private boolean geminiNeedsYou = false;
    private boolean agTopRemoteControl = false;
    private boolean agTopRunning = false;
    private boolean agTopWaiting = false;
    private boolean agTopNeedsYou = false;
    private boolean agTopTransportActive = false;
    private boolean agSubRemoteControl = false;
    private boolean agSubRunning = false;
    private boolean agSubWaiting = false;
    private boolean agSubNeedsYou = false;
    private boolean agSubTransportActive = false;
    private boolean agRemoteControl = false;
    private boolean agRunning = false;
    private boolean agWaiting = false;
    private boolean agNeedsYou = false;
    private boolean agTransportActive = false;
    private long agIdleSinceMs = 0L;

    private AgApprovalInfo agTopApproval = null;
    private AgApprovalInfo agSubApproval = null;
    private AgApprovalInfo agApproval = null;
    private String lastNotifiedApprovalKey = "";

    private static final class AgApprovalInfo {
        final String cardId;
        final String frame;
        final String prompt;

        AgApprovalInfo(String cardId, String frame, String prompt) {
            this.cardId = cardId;
            this.frame = frame;
            this.prompt = prompt;
        }

        String key() {
            return frame + "|" + cardId + "|" + prompt;
        }
    }

    private static final long BG_PROBE_INTERVAL_MS = 10_000L;
    private static final long AG_BG_GRACE_MS = 90_000L;
    private boolean bgAlertsEnabled = false;
    private boolean defaultStartAntigravity = false;
    private int appMode = MODE_DUAL;
    private boolean switcherEnabled = true;
    private OrbitDownloadHelper downloadHelper;
    private android.widget.PopupWindow activeMiniMenu = null;
    private AlertDialog activeDialog = null;
    private android.app.Dialog activeDownloadsDialog = null;
    private static final long TOUCH_BAR_SAMPLE_COOLDOWN_MS = 1200L;
    private long lastTouchBarSampleMs = 0L;
    private boolean backgroundMonitorArmed = false;
    private boolean agBgGraceActive = false;
    private boolean vpnBlocked = false;
    private boolean initialLoadDeferred = false;
    private boolean initialStartAg = false;
    private boolean geminiInterruptedBeforeLoad = false;
    private boolean agInterruptedBeforeLoad = false;
    private long geminiSendPendingUntilMs = 0L;
    private long agSendPendingUntilMs = 0L;

    // Native cold-start splash, thin progress bar, and error overlays
    private ProgressBar loadingProgress;
    private View splashOverlay;
    private View splashBackdrop;
    private OrbitSplashIconView splashHeroIcon;
    private View splashTextGroup;
    private TextView splashTitle;
    private TextView splashSubtitle;
    private TextView splashHint;
    private View splashPromptBar;
    private View statusOverlay;
    private TextView statusTitle;
    private TextView statusMessage;
    private Button statusPrimaryBtn;
    private Button statusSecondaryBtn;

    private boolean focusPromptPending = false;
    private boolean isForeground = false;
    private boolean leavingToBackground = false;
    private boolean hasLoadedOnce = false;
    private boolean mainFrameError = false;
    private boolean splashVisible = false;
    private boolean splashDismissing = false;
    private boolean splashReadyProbeActive = false;
    private ValueAnimator splashMorphAnimator = null;
    private int tabTransitionEpoch = 0;
    private boolean imeVisible = false;
    private int systemBarBottomInset = 0;
    private String lastGeminiUrl = null;
    private String failedUrl = null;
    private String pendingRecoveryUrl = null;

    private Object backInvokedCallback;

    // System bar color sync (throttled for 120Hz displays to avoid GPU readback jank)
    private final android.os.Handler barHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable barSampler = this::sampleBars;
    private final Runnable barStartDebounce = this::scheduleBarSample;
    private final Runnable splashTimeout = () -> dismissSplash(true);
    private final Runnable splashReadyProbeRunnable = this::pollSplashPageReady;
    private final Runnable progressTimeout = () -> {
        if (loadingProgress != null) loadingProgress.setVisibility(View.GONE);
    };
    private final Runnable agIdleReclaimRunnable = () -> {
        if (agState == AntigravityState.BACKGROUND_IDLE && !isAntigravitySessionLive()) {
            Log.i(TAG, "[idleReclaim] Antigravity idle timeout reached; reclaiming memory");
            reclaimAntigravityWebView(false);
        }
    };
    private final Runnable geminiDoneDebounceRunnable = () -> {
        if (!bgAlertsEnabled || !isEffectivelyBackgrounded()) return;
        if (geminiRunning || geminiNeedsYou) return;
        geminiSendPendingUntilMs = 0L;
        boolean otherTabBusy = antigravityWebView != null && isAntigravityWorkActive();
        NotificationHelper.postTaskAlert(
                this,
                NotificationHelper.TAB_GEMINI,
                "dom:done",
                "",
                "",
                false,
                otherTabBusy
        );
        if (!otherTabBusy) {
            finalizeBackgroundMonitorIfIdle();
        }
    };
    private final Runnable agDoneDebounceRunnable = () -> {
        if (!bgAlertsEnabled || !isEffectivelyBackgrounded()) return;
        if (agRunning || agWaiting || agNeedsYou) return;
        agSendPendingUntilMs = 0L;
        boolean otherTabBusy = geminiRunning || geminiNeedsYou || isGeminiSendPending();
        NotificationHelper.postTaskAlert(
                this,
                NotificationHelper.TAB_ANTIGRAVITY,
                "dom:done",
                "",
                "",
                false,
                otherTabBusy
        );
        if (!otherTabBusy) {
            finalizeBackgroundMonitorIfIdle();
        }
    };
    private final Runnable sendPendingTimeoutRunnable = () -> {
        long now = android.os.SystemClock.elapsedRealtime();
        if (geminiSendPendingUntilMs > 0L && now >= geminiSendPendingUntilMs) {
            geminiSendPendingUntilMs = 0L;
        }
        if (agSendPendingUntilMs > 0L && now >= agSendPendingUntilMs) {
            agSendPendingUntilMs = 0L;
        }
        if (isForeground) return;
        if (!hasAnyActiveBackgroundTask()) {
            Log.i(TAG, "[sendPendingTimeout] No active task observed after send grace; stopping monitor");
            finalizeBackgroundMonitorIfIdle();
        } else {
            if (chatWebView != null && !(geminiRunning || geminiNeedsYou || isGeminiSendPending())) {
                chatWebView.onPause();
            }
            if (antigravityWebView != null && !isAntigravityWorkActive() && !agBgGraceActive) {
                antigravityWebView.onPause();
            }
        }
    };
    private final Runnable agBgGraceRunnable = () -> {
        agBgGraceActive = false;
        if (isForeground) return;
        if (!hasAnyActiveBackgroundTask()) {
            Log.i(TAG, "[agBgGrace] 90s idle grace expired; stopping monitor and pausing WebView");
            finalizeBackgroundMonitorIfIdle();
        } else if (antigravityWebView != null && !isAntigravityWorkActive()) {
            antigravityWebView.onPause();
        }
    };
    private final Runnable bgProbeRunnable = new Runnable() {
        @Override
        public void run() {
            if (isForeground || !backgroundMonitorArmed || !TaskMonitorService.isRunning()) return;
            boolean anyGenuineWork = hasAnyActiveBackgroundTask();
            if (!anyGenuineWork && !agBgGraceActive) {
                finalizeBackgroundMonitorIfIdle();
                return;
            }
            if (anyGenuineWork) {
                TaskMonitorService.renewWakeLockIfRunning();
            }
            if (chatWebView != null && (geminiRunning || geminiNeedsYou || isGeminiSendPending())) {
                try {
                    chatWebView.evaluateJavascript("if(window.__gemOrbitInspect)window.__gemOrbitInspect();", null);
                } catch (Exception ignored) {
                }
            }
            if (antigravityWebView != null && (isAntigravityWorkActive() || agBgGraceActive)) {
                try {
                    antigravityWebView.evaluateJavascript("if(window.__gemOrbitInspect)window.__gemOrbitInspect();", null);
                } catch (Exception ignored) {
                }
            }
            barHandler.postDelayed(this, BG_PROBE_INTERVAL_MS);
        }
    };
    private final Runnable vpnBgExitRunnable = () -> {
        if (isForeground) return;
        if (VpnGuard.refreshSync(this)) {
            onVpnRestored();
            return;
        }
        Log.i(TAG, "[vpnBgExit] VPN did not recover within 5s in background; exiting process safely");
        exitAppSafely();
    };
    private final VpnGuard.Listener vpnGuardListener = active -> runOnUiThread(() -> {
        if (isFinishing() || isDestroyed()) return;
        if (!active) {
            triggerZeroMsVpnKillSwitch();
        } else {
            onVpnRestored();
        }
    });

    private android.graphics.Bitmap barPixel;
    private boolean barSampling = false;
    private int pageColor = 0xFFFAF9F9;
    private int geminiPageColor = 0xFFFAF9F9;
    private int agPageColor = 0xFF131314;
    private int lastStatusColor = 0;
    private int lastNavColor = 0;
    private int lastLight = -1;
    private int barTargetStatus = 0;
    private int barTargetNav = 0;
    private long barDeadline = 0;
    private int barStableTicks = 0;
    private boolean barLoop = false;

    private ValueCallback<Uri[]> mUploadMessage;
    private static final int FILE_CHOOSER_REQUEST_CODE = 1;
    private static final int CAPTURE_REQUEST_CODE = 2;
    private static final int SAVE_AS_REQUEST_CODE = 3;
    private File captureFile;
    private Uri captureUri;
    private static final int STORAGE_PERMISSION_REQUEST_CODE = 101;
    private static final int NOTIF_PERMISSION_REQUEST_CODE = 102;

    private android.webkit.PermissionRequest pendingPermissionRequest;
    private Runnable pendingStorageAction;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            setTheme(android.R.style.Theme_DeviceDefault_DayNight);
        }
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        rootContainer = findViewById(R.id.rootContainer);
        webViewHost = findViewById(R.id.webViewHost);
        chatWebView = findViewById(R.id.chatWebView);
        orbitSwitcher = findViewById(R.id.orbitSwitcher);
        loadingProgress = findViewById(R.id.loadingProgress);
        splashOverlay = findViewById(R.id.splashOverlay);
        splashBackdrop = findViewById(R.id.splashBackdrop);
        splashHeroIcon = findViewById(R.id.splashHeroIcon);
        splashTextGroup = findViewById(R.id.splashTextGroup);
        splashTitle = findViewById(R.id.splashTitle);
        splashSubtitle = findViewById(R.id.splashSubtitle);
        splashHint = findViewById(R.id.splashHint);
        splashPromptBar = findViewById(R.id.splashPromptBar);
        statusOverlay = findViewById(R.id.statusOverlay);
        statusTitle = findViewById(R.id.statusTitle);
        statusMessage = findViewById(R.id.statusMessage);
        statusPrimaryBtn = findViewById(R.id.statusPrimaryBtn);
        statusSecondaryBtn = findViewById(R.id.statusSecondaryBtn);

        Diagnostics.init(getApplicationContext());
        TrackerBlocker.removeOldAssetCache(getApplicationContext());
        TaskMonitorService.setCallback(this);
        boolean initialVpnOk = VpnGuard.init(getApplicationContext());
        VpnGuard.installServiceWorkerGuard();
        VpnGuard.addListener(vpnGuardListener);

        SharedPreferences sp = getSharedPreferences(PREFS, MODE_PRIVATE);
        bgAlertsEnabled = sp.getBoolean(KEY_BG_ALERTS, false);
        defaultStartAntigravity = sp.getInt(KEY_DEFAULT_START_TAB, TAB_GEMINI) == TAB_ANTIGRAVITY;
        int savedMode = sp.getInt(KEY_APP_MODE, -1);
        if (savedMode == MODE_DUAL || savedMode == MODE_GEMINI_ONLY || savedMode == MODE_AGY_ONLY) {
            appMode = savedMode;
        } else {
            boolean legacySwitcher = sp.getBoolean(KEY_SWITCHER_ENABLED, true);
            appMode = legacySwitcher ? MODE_DUAL : (defaultStartAntigravity ? MODE_AGY_ONLY : MODE_GEMINI_ONLY);
        }
        switcherEnabled = (appMode == MODE_DUAL);
        downloadHelper = new OrbitDownloadHelper(this, SAVE_AS_REQUEST_CODE);
        downloadHelper.cleanupOldDownloadCache();

        pageColor = savedBarColor();
        geminiPageColor = pageColor;
        agPageColor = isNight() ? 0xFF131314 : 0xFFFAF9F9;
        applySystemBars(pageColor, navFor(pageColor));
        applyOverlayTheme(pageColor);

        chatCookieManager = CookieManager.getInstance();
        chatCookieManager.setAcceptCookie(true);

        // Cold start: initialize only the enabled engine (zero idle WebView overhead)
        if (appMode == MODE_AGY_ONLY) {
            reclaimGeminiWebView();
        } else {
            configureWebView(chatWebView, TAB_GEMINI);
        }

        if (orbitSwitcher != null) {
            orbitSwitcher.setSwitcherEnabled(switcherEnabled);
            orbitSwitcher.applyTheme(pageColor);
            orbitSwitcher.setListener(new OrbitSwitcherView.Listener() {
                @Override
                public void onSwitchTab() {
                    switchToTab(activeTab == TAB_GEMINI ? TAB_ANTIGRAVITY : TAB_GEMINI, true);
                }

                @Override
                public void onLongPressSwitcher(View anchor) {
                    showSwitcherMenu(anchor);
                }
            });
        }

        // Explicit Android 15 edge-to-edge systemBars + IME inset handling (zero fitsSystemWindows lag)
        ViewCompat.setOnApplyWindowInsetsListener(rootContainer, (v, insets) -> {
            androidx.core.graphics.Insets sys = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            androidx.core.graphics.Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            systemBarBottomInset = sys.bottom;
            boolean nowImeVisible = insets.isVisible(WindowInsetsCompat.Type.ime()) || ime.bottom > 0;
            if (imeVisible != nowImeVisible) {
                imeVisible = nowImeVisible;
                if (imeVisible) {
                    // Immediately pause GPU PixelCopy sampling while IME is animating or visible
                    barHandler.removeCallbacks(barStartDebounce);
                    barHandler.removeCallbacks(barSampler);
                    barLoop = false;
                    barSampling = false;
                }
                if (orbitSwitcher != null) {
                    orbitSwitcher.setTemporarilyHidden(imeVisible || vpnBlocked);
                }
            }
            int bottomInset = Math.max(sys.bottom, ime.bottom);
            if (v.getPaddingLeft() != sys.left || v.getPaddingTop() != sys.top
                    || v.getPaddingRight() != sys.right || v.getPaddingBottom() != bottomInset) {
                v.setPadding(sys.left, sys.top, sys.right, bottomInset);
            }
            return WindowInsetsCompat.CONSUMED;
        });

        // Android 13+ / 15 predictive back gesture support (HyperOS 2 edge-swipe back)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            android.window.OnBackInvokedCallback cb = this::handleBack;
            backInvokedCallback = cb;
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, cb);
        }

        focusPromptPending = (appMode != MODE_AGY_ONLY) && isAssistIntent(getIntent());
        boolean explicitGemini = isGeminiRouteIntent(getIntent()) || focusPromptPending;
        boolean startAg;
        if (appMode == MODE_AGY_ONLY) {
            startAg = true;
        } else if (appMode == MODE_GEMINI_ONLY) {
            startAg = false;
        } else {
            startAg = isAntigravityRouteIntent(getIntent()) || (!explicitGemini && defaultStartAntigravity);
        }
        if (!initialVpnOk) {
            // Hard Zero Pre-load gate: never call loadUrl() or start splash/network probes without VPN
            initialLoadDeferred = true;
            initialStartAg = startAg;
            if (startAg && appMode == MODE_AGY_ONLY) {
                reclaimGeminiWebView();
            }
            triggerZeroMsVpnKillSwitch();
            barHandler.removeCallbacks(vpnBgExitRunnable);
            showVpnBlockedOverlay();
            return;
        }
        VpnGuard.resumeWebViewTimersIfPaused(chatWebView != null ? chatWebView : antigravityWebView);
        launchInitialTab(startAg);
        if (getIntent() != null && ACTION_OPEN_SETTINGS.equals(getIntent().getAction())) {
            barHandler.postDelayed(() -> showSwitcherMenu(null), 350L);
        }
    }

    private void launchInitialTab(boolean startAg) {
        if (startAg) {
            mainFrameError = false;
            hideStatusOverlay();
            showSplash();
            switchToTab(TAB_ANTIGRAVITY, false);
            if (appMode == MODE_AGY_ONLY) {
                reclaimGeminiWebView();
            }
        } else {
            startInitialLoad();
            handleRouteIntent(getIntent(), false);
        }
    }

    private WebView activeWebView() {
        if (activeTab == TAB_ANTIGRAVITY && antigravityWebView != null) {
            return antigravityWebView;
        }
        return chatWebView;
    }

    private boolean isGeminiSendPending() {
        return geminiSendPendingUntilMs > 0L
                && android.os.SystemClock.elapsedRealtime() < geminiSendPendingUntilMs;
    }

    private boolean isAgSendPending() {
        return agSendPendingUntilMs > 0L
                && android.os.SystemClock.elapsedRealtime() < agSendPendingUntilMs;
    }

    /**
     * Live session check (includes idle /remote WebRTC transport) used ONLY for in-app tab switching
     * and memory reclamation so switching to Gemini does not disconnect an open Remote Control session.
     */
    private boolean isAntigravitySessionLive() {
        return agRemoteControl || agRunning || agWaiting || agNeedsYou || agTransportActive || isAgSendPending();
    }

    /**
     * Genuine active task check (excludes idle /remote WebRTC transport) used for background FGS monitoring.
     */
    private boolean isAntigravityWorkActive() {
        return agRunning || agWaiting || agNeedsYou || isAgSendPending();
    }

    private boolean isEffectivelyBackgrounded() {
        return !isForeground || leavingToBackground;
    }

    private boolean hasAnyActiveBackgroundTask() {
        return geminiRunning || geminiNeedsYou || isGeminiSendPending()
                || (antigravityWebView != null && isAntigravityWorkActive());
    }

    private boolean hasAntigravitySessionForGrace() {
        return antigravityWebView != null && (agRemoteControl || agTransportActive);
    }

    private void finalizeBackgroundMonitorIfIdle() {
        if (!isEffectivelyBackgrounded() || hasAnyActiveBackgroundTask() || agBgGraceActive) return;
        backgroundMonitorArmed = false;
        barHandler.removeCallbacks(sendPendingTimeoutRunnable);
        barHandler.removeCallbacks(bgProbeRunnable);
        barHandler.removeCallbacks(agBgGraceRunnable);
        TaskMonitorService.stopImmediately(this);
        if (!VpnGuard.isVpnActive()) {
            triggerZeroMsVpnKillSwitch();
            return;
        }
        if (!isForeground) {
            if (chatWebView != null) chatWebView.onPause();
            if (antigravityWebView != null) antigravityWebView.onPause();
        }
    }

    private void configureWebView(WebView wv, final int tab) {
        final String tabOrigin = (tab == TAB_ANTIGRAVITY) ? ANTIGRAVITY_ORIGIN : GEMINI_ORIGIN;
        final Set<String> strictOrigin = Collections.singleton(tabOrigin);

        wv.setBackgroundColor(tab == TAB_ANTIGRAVITY ? agPageColor : geminiPageColor);
        registerForContextMenu(wv);
        chatCookieManager.setAcceptThirdPartyCookies(wv, false);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            wv.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false);
        }

        wv.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                if (view != activeWebView()) return;
                if (loadingProgress != null) {
                    if (newProgress >= 96) {
                        barHandler.removeCallbacks(progressTimeout);
                        loadingProgress.setVisibility(View.GONE);
                    } else {
                        if (loadingProgress.getVisibility() != View.VISIBLE) {
                            loadingProgress.setVisibility(View.VISIBLE);
                        }
                        loadingProgress.setProgress(Math.max(8, newProgress));
                    }
                }
                if (splashVisible && !splashDismissing) {
                    String currentUrl = view != null ? view.getUrl() : null;
                    // Never cover Google sign-in / OAuth / 2FA pages
                    if (currentUrl != null && !isAppOriginUrl(currentUrl)) {
                        dismissSplash(false);
                    } else if (newProgress >= 90) {
                        startSplashReadyProbe();
                    }
                }
            }

            @Override
            public boolean onConsoleMessage(ConsoleMessage consoleMessage) {
                if (consoleMessage.message().contains("NotAllowedError: Write permission denied.")) {
                    Toast.makeText(context, R.string.error_copy, Toast.LENGTH_LONG).show();
                    return true;
                }
                return false;
            }

            @Override
            public boolean onShowFileChooser(WebView webView, ValueCallback<Uri[]> filePathCallback, FileChooserParams fileChooserParams) {
                finishUpload(null);
                mUploadMessage = filePathCallback;
                Log.d(TAG, "[onShowFileChooser] tab=" + tab + " mode=" + fileChooserParams.getMode()
                        + " capture=" + fileChooserParams.isCaptureEnabled());

                if (fileChooserParams.isCaptureEnabled() && startCapture(fileChooserParams.getAcceptTypes())) return true;

                try {
                    startActivityForResult(pickerIntent(fileChooserParams), FILE_CHOOSER_REQUEST_CODE);
                } catch (android.content.ActivityNotFoundException e) {
                    finishUpload(null);
                }
                return true;
            }

            @Override
            public void onPermissionRequest(final android.webkit.PermissionRequest request) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    if (request.getResources().length > 0
                            && request.getResources()[0].equals(android.webkit.PermissionRequest.RESOURCE_AUDIO_CAPTURE)) {
                        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                            request.grant(request.getResources());
                        } else {
                            if (pendingPermissionRequest != null) pendingPermissionRequest.deny();
                            pendingPermissionRequest = request;
                            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 123);
                        }
                    } else {
                        request.deny();
                    }
                } else {
                    request.grant(request.getResources());
                }
            }

            @Override
            public void onGeolocationPermissionsShowPrompt(String origin, android.webkit.GeolocationPermissions.Callback callback) {
                if (callback != null) {
                    callback.invoke(origin, false, false);
                }
            }

            @Override
            public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture, Message resultMsg) {
                if (!VpnGuard.isVpnActive()) {
                    triggerZeroMsVpnKillSwitch();
                    return false;
                }
                if (!isUserGesture || resultMsg == null || !(resultMsg.obj instanceof WebView.WebViewTransport)) {
                    return false;
                }
                final String openerUrl = view != null ? view.getUrl() : null;
                final WebView transport = new WebView(context);
                transport.getSettings().setGeolocationEnabled(false);
                transport.setWebChromeClient(new WebChromeClient() {
                    @Override
                    public void onGeolocationPermissionsShowPrompt(String origin, android.webkit.GeolocationPermissions.Callback callback) {
                        if (callback != null) callback.invoke(origin, false, false);
                    }
                });
                final boolean[] handled = new boolean[]{false};
                final Runnable cleanup = () -> {
                    if (!handled[0]) {
                        handled[0] = true;
                        try {
                            transport.stopLoading();
                            transport.destroy();
                        } catch (Exception ignored) {
                        }
                    }
                };
                barHandler.postDelayed(cleanup, 4000L);
                transport.setWebViewClient(new WebViewClient() {
                    private boolean routeUrl(String url) {
                        if (handled[0]) return true;
                        handled[0] = true;
                        barHandler.removeCallbacks(cleanup);
                        barHandler.post(() -> {
                            try {
                                transport.stopLoading();
                                transport.destroy();
                            } catch (Exception ignored) {
                            }
                        });
                        if (url == null || url.isEmpty()) return true;
                        if (!OrbitLinkPolicy.isHttpOrHttps(url)) {
                            handleExternalScheme(url);
                            return true;
                        }
                        if (!isAppOriginUrl(openerUrl) || OrbitLinkPolicy.isInAppUrl(url)) {
                            if (view != null) loadUrlGuarded(view, url);
                            return true;
                        }
                        if (downloadHelper != null) {
                            downloadHelper.openUrlInDefaultBrowser(url);
                        }
                        return true;
                    }

                    @Override
                    public android.webkit.WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest req) {
                        android.webkit.WebResourceResponse vpnBlockedResp = VpnGuard.blockIfNoVpn(req);
                        if (vpnBlockedResp != null) return vpnBlockedResp;
                        return TrackerBlocker.intercept(req);
                    }

                    @TargetApi(Build.VERSION_CODES.N)
                    @Override
                    public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest req) {
                        return routeUrl(req != null && req.getUrl() != null ? req.getUrl().toString() : null);
                    }

                    @SuppressWarnings("deprecation")
                    @Override
                    public boolean shouldOverrideUrlLoading(WebView v, String url) {
                        return routeUrl(url);
                    }
                });
                ((WebView.WebViewTransport) resultMsg.obj).setWebView(transport);
                resultMsg.sendToTarget();
                return true;
            }
        });

        wv.setWebViewClient(new WebViewClient() {
            @TargetApi(Build.VERSION_CODES.N)
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                if (request == null || request.getUrl() == null) return false;
                String targetUrl = request.getUrl().toString();
                if (handleExternalScheme(targetUrl)) return true;
                if (!VpnGuard.isVpnActive() && OrbitLinkPolicy.isHttpOrHttps(targetUrl)) {
                    triggerZeroMsVpnKillSwitch();
                    return true;
                }
                if (request.isForMainFrame()
                        && OrbitLinkPolicy.shouldOpenExternally(view != null ? view.getUrl() : null, targetUrl, request.hasGesture())) {
                    if (downloadHelper != null) downloadHelper.openUrlInDefaultBrowser(targetUrl);
                    return true;
                }
                return false;
            }

            @SuppressWarnings("deprecation")
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                if (handleExternalScheme(url)) return true;
                if (!VpnGuard.isVpnActive() && OrbitLinkPolicy.isHttpOrHttps(url)) {
                    triggerZeroMsVpnKillSwitch();
                    return true;
                }
                return false;
            }

            @Override
            public android.webkit.WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                android.webkit.WebResourceResponse vpnBlockedResp = VpnGuard.blockIfNoVpn(request);
                if (vpnBlockedResp != null) return vpnBlockedResp;
                return TrackerBlocker.intercept(request);
            }

            @Override
            public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                super.onPageStarted(view, url, favicon);
                if (url != null && (url.startsWith("https://") || url.startsWith("http://"))) {
                    // Silent reset on real HTTP(S) main-frame navigation/reload: cancel pending done timers
                    // and clear stale states without emitting false completion alerts.
                    if (tab == TAB_GEMINI) {
                        lastGeminiUrl = url;
                        geminiRunning = false;
                        geminiNeedsYou = false;
                        geminiSendPendingUntilMs = 0L;
                        barHandler.removeCallbacks(geminiDoneDebounceRunnable);
                    } else if (tab == TAB_ANTIGRAVITY) {
                        agTopRemoteControl = false;
                        agTopRunning = false;
                        agTopWaiting = false;
                        agTopNeedsYou = false;
                        agTopTransportActive = false;
                        agTopApproval = null;
                        agSubRemoteControl = false;
                        agSubRunning = false;
                        agSubWaiting = false;
                        agSubNeedsYou = false;
                        agSubTransportActive = false;
                        agSubApproval = null;
                        agSendPendingUntilMs = 0L;
                        lastNotifiedApprovalKey = "";
                        barHandler.removeCallbacks(agDoneDebounceRunnable);
                        mergeAntigravityState();
                        if (isResumableAntigravityUrl(url)) {
                            lastAntigravityUrl = url;
                        }
                    }
                    if (geminiSendPendingUntilMs == 0L && agSendPendingUntilMs == 0L) {
                        barHandler.removeCallbacks(sendPendingTimeoutRunnable);
                    }
                    updateSwitcherBadge();
                }
                Diagnostics.pageStarted(url);
                if (view != activeWebView()) return;

                mainFrameError = false;
                if (url != null && !isAppOriginUrl(url)) {
                    dismissSplash(false);
                }
                if (loadingProgress != null) {
                    loadingProgress.setVisibility(View.VISIBLE);
                    loadingProgress.setProgress(12);
                    barHandler.removeCallbacks(progressTimeout);
                    barHandler.postDelayed(progressTimeout, 15000);
                }
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                Diagnostics.pageFinished(url);
                syncWebViewBgFlag(view, view != activeWebView());
                syncWebViewSwitcherFlag(view);
                if (view != activeWebView()) return;

                barHandler.removeCallbacks(progressTimeout);
                if (loadingProgress != null) loadingProgress.setVisibility(View.GONE);
                if (splashVisible && !splashDismissing) {
                    if (mainFrameError || (url != null && !isAppOriginUrl(url))) {
                        dismissSplash(false);
                    } else {
                        startSplashReadyProbe();
                    }
                }
                if (!mainFrameError && !vpnBlocked) {
                    hasLoadedOnce = true;
                    failedUrl = null;
                    if (tab == TAB_GEMINI) geminiInterruptedBeforeLoad = false;
                    else if (tab == TAB_ANTIGRAVITY) agInterruptedBeforeLoad = false;
                    hideStatusOverlay();
                }
                scheduleBarSample();
                if (tab == TAB_GEMINI && focusPromptPending && !mainFrameError) {
                    focusPromptPending = false;
                    focusPrompt();
                }
            }

            @TargetApi(Build.VERSION_CODES.M)
            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (request == null || !request.isForMainFrame()) return;
                String desc = error != null && error.getDescription() != null ? error.getDescription().toString() : "";
                Log.w(TAG, "[onReceivedError] tab=" + tab + " " + (error != null ? error.getErrorCode() : -1) + ": " + desc + " @ " + request.getUrl());
                if (desc.contains("ERR_ABORTED")) return;
                if (vpnBlocked || !VpnGuard.isVpnActive()) return;
                if (view != activeWebView()) return;

                mainFrameError = true;
                failedUrl = request.getUrl() != null ? request.getUrl().toString()
                        : (tab == TAB_ANTIGRAVITY ? ANTIGRAVITY_URL : initialGeminiUrl());
                dismissSplash(false);
                barHandler.removeCallbacks(progressTimeout);
                if (loadingProgress != null) loadingProgress.setVisibility(View.GONE);
                showErrorOverlay(desc);
            }

            @TargetApi(Build.VERSION_CODES.O)
            @Override
            public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                Log.w(TAG, "[onRenderProcessGone] tab=" + tab + " didCrash=" + (detail != null && detail.didCrash()));
                if (view == antigravityWebView) {
                    boolean wasActiveAg = (activeTab == TAB_ANTIGRAVITY);
                    reclaimAntigravityWebView(false);
                    if (appMode != MODE_GEMINI_ONLY && wasActiveAg && isForeground) {
                        switchToTab(TAB_ANTIGRAVITY, false);
                    }
                    return true;
                }
                if (view == chatWebView) {
                    if (appMode == MODE_AGY_ONLY) {
                        reclaimGeminiWebView();
                    } else {
                        recoverGeminiWebView();
                    }
                    return true;
                }
                return false;
            }
        });

        wv.setDownloadListener((url, userAgent, contentDisposition, mimetype, contentLength) -> {
            if (url.startsWith("data:")) {
                String fn = URLUtilCompat.getFilenameFromContentDisposition(contentDisposition);
                if (!ensureLegacyStoragePermission(() -> {
                    if (downloadHelper != null) downloadHelper.downloadDataUrl(url, fn, mimetype, false);
                })) return;
                if (downloadHelper != null) {
                    downloadHelper.downloadDataUrl(url, fn, mimetype, false);
                }
                return;
            }
            if (url.startsWith("blob:")) {
                downloadBlob(wv, url, URLUtilCompat.getFilenameFromContentDisposition(contentDisposition), mimetype);
                return;
            }
            String filename = URLUtilCompat.getFilenameFromContentDisposition(contentDisposition);
            if (filename == null) filename = URLUtilCompat.guessFileName(url, contentDisposition, mimetype);
            final String finalFilename = filename;
            final String referer = wv.getUrl();
            if (!ensureLegacyStoragePermission(() -> {
                if (downloadHelper != null) downloadHelper.handleHttpDownload(url, userAgent, finalFilename, mimetype, referer);
            })) return;
            if (downloadHelper != null) {
                downloadHelper.handleHttpDownload(url, userAgent, finalFilename, mimetype, referer);
            }
        });

        // Blob download capture bridge
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            WebViewCompat.addWebMessageListener(wv, DOWNLOAD_JS_OBJECT, FRAME_ORIGINS,
                    (view, message, sourceOrigin, isMainFrame, replyProxy) ->
                            onFrameMessage(view, message.getData(), sourceOrigin, replyProxy));
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)
                && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(wv, readAsset("download_capture.js"), FRAME_ORIGINS);
        }

        // Strict origin-isolated GemOrbit bridge: window.Notification + DOM/WebRTC task state
        // (NEVER uses wildcard "*" and NEVER injected into accounts.google.com)
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)
                && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            final Set<String> bridgeOrigins;
            if (tab == TAB_ANTIGRAVITY) {
                Set<String> agOrigins = new java.util.HashSet<>();
                agOrigins.add(ANTIGRAVITY_ORIGIN);
                agOrigins.add(ANTIGRAVITY_SUBFRAME_ORIGIN);
                bridgeOrigins = Collections.unmodifiableSet(agOrigins);
            } else {
                bridgeOrigins = strictOrigin;
            }
            WebViewCompat.addWebMessageListener(wv, BRIDGE_JS_OBJECT, bridgeOrigins,
                    (view, message, sourceOrigin, isMainFrame, replyProxy) -> {
                        if (isMainFrame) {
                            if (tab == TAB_GEMINI) gemBridgeProxy = replyProxy;
                            else if (tab == TAB_ANTIGRAVITY) agTopBridgeProxy = replyProxy;
                            onBridgeMessage(message.getData(), true, replyProxy);
                        } else if (tab == TAB_ANTIGRAVITY
                                && ANTIGRAVITY_SUBFRAME_ORIGIN.equals(originKey(String.valueOf(sourceOrigin)))) {
                            agSubBridgeProxy = replyProxy;
                            onBridgeMessage(message.getData(), false, replyProxy);
                        }
                    });
            WebViewCompat.addDocumentStartJavaScript(wv, readAsset("notify_bridge.js"), bridgeOrigins);
            if (tab == TAB_ANTIGRAVITY) {
                WebViewCompat.addDocumentStartJavaScript(wv, readAsset("antigravity_state.js"), bridgeOrigins);
            }
        }

        // Theme color sync (strictly per-origin)
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)
                && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addWebMessageListener(wv, THEME_JS_OBJECT, strictOrigin,
                    (view, message, sourceOrigin, isMainFrame, replyProxy) -> onPageColor(view, message.getData()));
            WebViewCompat.addDocumentStartJavaScript(wv, readAsset("theme_sync.js"), strictOrigin);
        }

        // Gemini-only enhancements (never injected into Antigravity or accounts.google.com)
        if (tab == TAB_GEMINI) {
            if (Diagnostics.ENABLED && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                WebViewCompat.addDocumentStartJavaScript(wv,
                        "try{performance.setResourceTimingBufferSize(5000);}catch(e){}",
                        strictOrigin);
            }
            if (Diagnostics.ENABLED && WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
                WebViewCompat.addWebMessageListener(wv, Diagnostics.JS_OBJECT, strictOrigin,
                        (view, message, sourceOrigin, isMainFrame, replyProxy) -> {
                            if (isMainFrame) runOnUiThread(() -> Diagnostics.show(this, chatWebView));
                        });
                if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                    WebViewCompat.addDocumentStartJavaScript(wv, DIAG_BTN_JS, strictOrigin);
                }
            }
            if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                WebViewCompat.addDocumentStartJavaScript(wv, readAsset("clean_promos.js"), strictOrigin);
                WebViewCompat.addDocumentStartJavaScript(wv, readAsset("code_blocks.js"), strictOrigin);
            }
        }

        WebSettings settings = wv.getSettings();
        settings.setUserAgentString(modUserAgent(settings));
        settings.setJavaScriptEnabled(true);
        settings.setJavaScriptCanOpenWindowsAutomatically(true);
        settings.setSupportMultipleWindows(true);
        settings.setCacheMode(WebSettings.LOAD_DEFAULT);
        settings.setDomStorageEnabled(true);
        settings.setAllowContentAccess(false);
        settings.setAllowFileAccess(false);
        settings.setBuiltInZoomControls(false);
        settings.setDatabaseEnabled(false);
        settings.setDisplayZoomControls(false);
        settings.setSaveFormData(false);
        settings.setGeolocationEnabled(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
    }

    // ---- Dual WebView switching & smart memory reclamation

    private void switchToTab(int targetTab) {
        switchToTab(targetTab, !splashVisible && isForeground);
    }

    private void switchToTab(int targetTab, boolean animate) {
        if (!VpnGuard.refreshSync(this)) {
            triggerZeroMsVpnKillSwitch();
            return;
        }
        if (appMode == MODE_GEMINI_ONLY && targetTab == TAB_ANTIGRAVITY) {
            targetTab = TAB_GEMINI;
        } else if (appMode == MODE_AGY_ONLY && targetTab == TAB_GEMINI) {
            targetTab = TAB_ANTIGRAVITY;
        }
        int prevTab = activeTab;
        boolean newlyCreated = false;
        if (targetTab == TAB_ANTIGRAVITY) {
            barHandler.removeCallbacks(agIdleReclaimRunnable);
            if (antigravityWebView == null) {
                antigravityWebView = new WebView(this);
                antigravityWebView.setLayoutParams(new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                webViewHost.addView(antigravityWebView);
                configureWebView(antigravityWebView, TAB_ANTIGRAVITY);
                newlyCreated = true;
            }
            activeTab = TAB_ANTIGRAVITY;
            agState = AntigravityState.FOREGROUND;
            agIdleSinceMs = 0L;
            hideStatusOverlay();

            if (chatWebView != null) {
                syncWebViewBgFlag(chatWebView, true);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    boolean gemActive = geminiRunning || geminiNeedsYou || isGeminiSendPending();
                    chatWebView.setRendererPriorityPolicy(
                            gemActive ? WebView.RENDERER_PRIORITY_IMPORTANT : WebView.RENDERER_PRIORITY_BOUND,
                            false);
                }
            }
            antigravityWebView.onResume();
            syncWebViewBgFlag(antigravityWebView, false);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                antigravityWebView.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false);
            }

            if (newlyCreated) {
                String url = isResumableAntigravityUrl(lastAntigravityUrl)
                        ? lastAntigravityUrl
                        : initialAntigravityUrl();
                loadUrlGuarded(antigravityWebView, url);
            }

            applyTabVisibilityTransition(antigravityWebView, chatWebView, animate && prevTab != targetTab, true);
            pageColor = agPageColor;
        } else {
            boolean gemCreated = ensureGeminiWebView();
            activeTab = TAB_GEMINI;
            hideStatusOverlay();
            if (chatWebView != null) {
                chatWebView.onResume();
                syncWebViewBgFlag(chatWebView, false);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    chatWebView.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false);
                }
                if (gemCreated || lastGeminiUrl == null) {
                    String url = (lastGeminiUrl != null && lastGeminiUrl.startsWith(GEMINI_ORIGIN))
                            ? lastGeminiUrl : initialGeminiUrl();
                    lastGeminiUrl = url;
                    loadUrlGuarded(chatWebView, url);
                }
            }
            if (antigravityWebView != null) {
                syncWebViewBgFlag(antigravityWebView, true);
                updateAntigravityBackgroundState();
            }
            applyTabVisibilityTransition(chatWebView, antigravityWebView, animate && prevTab != targetTab, false);
            pageColor = geminiPageColor;
        }

        applySystemBars(pageColor, navFor(pageColor));
        applyOverlayTheme(pageColor);
        if (orbitSwitcher != null) {
            orbitSwitcher.setActiveTab(activeTab == TAB_ANTIGRAVITY);
            orbitSwitcher.applyTheme(pageColor);
        }
        updateSwitcherBadge();
        scheduleBarSample();
    }

    private void applyTabVisibilityTransition(WebView entering, WebView leaving, boolean animate, boolean toRight) {
        final int transitionEpoch = ++tabTransitionEpoch;
        if (entering != null) entering.animate().cancel();
        if (leaving != null) leaving.animate().cancel();

        if (!animate || entering == null || leaving == null || entering == leaving) {
            if (leaving != null && leaving != entering) {
                // Keep INVISIBLE instead of GONE so background WebView retains valid viewport geometry for DOM observers
                leaving.setVisibility(View.INVISIBLE);
                leaving.setTranslationX(0f);
                leaving.setAlpha(1f);
            }
            if (entering != null) {
                entering.setVisibility(View.VISIBLE);
                entering.setTranslationX(0f);
                entering.setAlpha(1f);
                entering.bringToFront();
            }
            return;
        }

        float enterStart = dp(toRight ? 28 : -28);
        float leaveEnd = dp(toRight ? -16 : 16);
        PathInterpolator interp = new PathInterpolator(0.22f, 1f, 0.36f, 1f);

        leaving.setVisibility(View.VISIBLE);
        leaving.setTranslationX(0f);
        leaving.setAlpha(1f);

        entering.setVisibility(View.VISIBLE);
        entering.bringToFront();
        entering.setTranslationX(enterStart);
        entering.setAlpha(0f);

        entering.animate()
                .translationX(0f)
                .alpha(1f)
                .setDuration(360L)
                .setInterpolator(interp)
                .start();

        leaving.animate()
                .translationX(leaveEnd)
                .alpha(0f)
                .setDuration(320L)
                .setInterpolator(interp)
                .withEndAction(() -> {
                    if (transitionEpoch != tabTransitionEpoch) return;
                    if (leaving != activeWebView()) {
                        leaving.setVisibility(View.INVISIBLE);
                    }
                    leaving.setTranslationX(0f);
                    leaving.setAlpha(1f);
                })
                .start();
    }

    private void updateAntigravityBackgroundState() {
        if (antigravityWebView == null || activeTab == TAB_ANTIGRAVITY) return;
        if (isAntigravitySessionLive()) {
            barHandler.removeCallbacks(agIdleReclaimRunnable);
            agState = AntigravityState.BACKGROUND_ACTIVE;
            agIdleSinceMs = 0L;
            antigravityWebView.onResume();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                int prio = isAntigravityWorkActive()
                        ? WebView.RENDERER_PRIORITY_IMPORTANT
                        : WebView.RENDERER_PRIORITY_BOUND;
                antigravityWebView.setRendererPriorityPolicy(prio, false);
            }
        } else {
            boolean wasIdle = (agState == AntigravityState.BACKGROUND_IDLE);
            agState = AntigravityState.BACKGROUND_IDLE;
            if (!wasIdle || agIdleSinceMs == 0L) {
                agIdleSinceMs = android.os.SystemClock.elapsedRealtime();
            }
            antigravityWebView.onPause();
            // Keep renderer BOUND (not WAIVED) so Android/HyperOS doesn't kill the ~18MB workbench on brief tab switches
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                antigravityWebView.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_BOUND, false);
            }
            if (!wasIdle) {
                barHandler.removeCallbacks(agIdleReclaimRunnable);
                barHandler.postDelayed(agIdleReclaimRunnable, AG_IDLE_RECLAIM_MS);
            }
        }
    }

    private void mergeAntigravityState() {
        agRemoteControl = agTopRemoteControl || agSubRemoteControl;
        agRunning = agTopRunning || agSubRunning;
        agWaiting = agTopWaiting || agSubWaiting;
        agNeedsYou = agTopNeedsYou || agSubNeedsYou;
        agTransportActive = agTopTransportActive || agSubTransportActive;
        agApproval = (agSubApproval != null) ? agSubApproval : agTopApproval;
    }

    private void reclaimAntigravityWebView(boolean showToast) {
        barHandler.removeCallbacks(agIdleReclaimRunnable);
        if (antigravityWebView == null) return;
        try {
            String url = antigravityWebView.getUrl();
            if (isResumableAntigravityUrl(url)) {
                lastAntigravityUrl = url;
            }
        } catch (Exception ignored) {
        }
        if (activeTab == TAB_ANTIGRAVITY && appMode != MODE_AGY_ONLY) {
            activeTab = TAB_GEMINI;
            if (chatWebView != null) {
                chatWebView.animate().cancel();
                chatWebView.setTranslationX(0f);
                chatWebView.setAlpha(1f);
                chatWebView.setVisibility(View.VISIBLE);
                chatWebView.onResume();
                syncWebViewBgFlag(chatWebView, false);
            }
            pageColor = geminiPageColor;
            applySystemBars(pageColor, navFor(pageColor));
            applyOverlayTheme(pageColor);
            if (orbitSwitcher != null) {
                orbitSwitcher.setActiveTab(false);
                orbitSwitcher.applyTheme(pageColor);
            }
        }
        if (webViewHost != null) webViewHost.removeView(antigravityWebView);
        try {
            antigravityWebView.animate().cancel();
            antigravityWebView.stopLoading();
            antigravityWebView.loadUrl("about:blank");
            antigravityWebView.removeAllViews();
            antigravityWebView.destroy();
        } catch (Exception ignored) {
        }
        antigravityWebView = null;
        agTopBridgeProxy = null;
        agSubBridgeProxy = null;
        frameProxies.remove(ANTIGRAVITY_ORIGIN);
        frameProxies.remove(ANTIGRAVITY_SUBFRAME_ORIGIN);
        agState = AntigravityState.DESTROYED;
        agIdleSinceMs = 0L;
        agTopRemoteControl = false;
        agTopRunning = false;
        agTopWaiting = false;
        agTopNeedsYou = false;
        agTopTransportActive = false;
        agSubRemoteControl = false;
        agSubRunning = false;
        agSubWaiting = false;
        agSubNeedsYou = false;
        agSubTransportActive = false;
        agTopApproval = null;
        agSubApproval = null;
        agApproval = null;
        agSendPendingUntilMs = 0L;
        lastNotifiedApprovalKey = "";
        barHandler.removeCallbacks(agDoneDebounceRunnable);
        mergeAntigravityState();
        updateSwitcherBadge();
        if (showToast) {
            Toast.makeText(context, R.string.toast_ag_reclaimed, Toast.LENGTH_SHORT).show();
        }
    }

    private boolean ensureGeminiWebView() {
        if (chatWebView != null) return false;
        if (webViewHost == null || isFinishing()) return false;
        WebView fresh = new WebView(this);
        fresh.setId(R.id.chatWebView);
        fresh.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        webViewHost.addView(fresh, 0);
        chatWebView = fresh;
        configureWebView(chatWebView, TAB_GEMINI);
        return true;
    }

    private void reclaimGeminiWebView() {
        barHandler.removeCallbacks(geminiDoneDebounceRunnable);
        if (chatWebView == null) return;
        try {
            String url = chatWebView.getUrl();
            if (url != null && url.startsWith(GEMINI_ORIGIN)) {
                lastGeminiUrl = url;
            }
        } catch (Exception ignored) {
        }
        if (webViewHost != null) webViewHost.removeView(chatWebView);
        try {
            chatWebView.animate().cancel();
            chatWebView.stopLoading();
            chatWebView.loadUrl("about:blank");
            chatWebView.removeAllViews();
            chatWebView.destroy();
        } catch (Exception ignored) {
        }
        chatWebView = null;
        gemBridgeProxy = null;
        frameProxies.remove(GEMINI_ORIGIN);
        geminiRunning = false;
        geminiNeedsYou = false;
        geminiSendPendingUntilMs = 0L;
        pendingRecoveryUrl = null;
        updateSwitcherBadge();
    }

    private void syncWebViewBgFlag(WebView wv, boolean bg) {
        if (wv == null) return;
        try {
            wv.evaluateJavascript("window.__gemOrbitBg=" + bg + ";", null);
        } catch (Exception ignored) {
        }
    }

    private void updateSwitcherBadge() {
        if (orbitSwitcher == null) return;
        int badge = OrbitSwitcherView.BADGE_NONE;
        if (activeTab == TAB_GEMINI) {
            if (agNeedsYou) badge = OrbitSwitcherView.BADGE_NEEDS_YOU;
            else if (agRunning || agWaiting || agRemoteControl) badge = OrbitSwitcherView.BADGE_ACTIVE;
        } else {
            if (geminiNeedsYou) badge = OrbitSwitcherView.BADGE_NEEDS_YOU;
            else if (geminiRunning) badge = OrbitSwitcherView.BADGE_ACTIVE;
        }
        orbitSwitcher.setInactiveBadge(badge);
    }

    private boolean isIgnoringBatteryOptimizations() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true;
        try {
            android.os.PowerManager pm = (android.os.PowerManager) getSystemService(Context.POWER_SERVICE);
            return pm == null || pm.isIgnoringBatteryOptimizations(getPackageName());
        } catch (Exception e) {
            return true;
        }
    }

    private void openBatteryOptimizationSettings() {
        // 1. Prefer Xiaomi/HyperOS direct per-app battery strategy page (no dangerous permission needed)
        try {
            Intent miui = new Intent();
            miui.setComponent(new android.content.ComponentName(
                    "com.miui.powerkeeper",
                    "com.miui.powerkeeper.ui.HiddenAppsConfigActivity"));
            miui.putExtra("package_name", getPackageName());
            miui.putExtra("package_label", getString(R.string.app_name));
            startActivity(miui);
            return;
        } catch (Exception ignored) {
        }
        // 2. Fallback to standard Android battery optimization settings
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                startActivity(new Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
                return;
            } catch (Exception ignored) {
            }
        }
        // 3. Final fallback to App Details settings
        try {
            Intent details = new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
            details.setData(Uri.fromParts("package", getPackageName(), null));
            startActivity(details);
        } catch (Exception ignored) {
        }
    }

    private void pushSwitcherState(androidx.webkit.JavaScriptReplyProxy proxy) {
        if (proxy == null) return;
        try {
            boolean off = !switcherEnabled;
            proxy.postMessage("{\"type\":\"switcher_state\",\"off\":" + off + "}");
        } catch (Exception ignored) {
        }
    }

    private void syncWebViewSwitcherFlag(WebView wv) {
        if (wv == null) return;
        try {
            boolean off = !switcherEnabled;
            wv.evaluateJavascript(
                    "window.__gemOrbitSwitcherOff=" + off
                            + ";if(window.__gemOrbitSyncSettingsEntry)window.__gemOrbitSyncSettingsEntry();",
                    null);
        } catch (Exception ignored) {
        }
    }

    private void syncAllSwitcherFlags() {
        pushSwitcherState(gemBridgeProxy);
        pushSwitcherState(agTopBridgeProxy);
        pushSwitcherState(agSubBridgeProxy);
        syncWebViewSwitcherFlag(chatWebView);
        syncWebViewSwitcherFlag(antigravityWebView);
    }

    private void openSystemNotificationSettings() {
        try {
            Intent intent = new Intent();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                intent.setAction(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS);
                intent.putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, getPackageName());
            } else {
                intent.setAction(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                intent.setData(Uri.fromParts("package", getPackageName(), null));
            }
            startActivity(intent);
        } catch (Exception ignored) {
        }
    }

    private void showSwitcherMenu(View anchor) {
        if (activeMiniMenu != null && activeMiniMenu.isShowing()) {
            activeMiniMenu.dismiss();
        }
        activeMiniMenu = OrbitMiniMenu.show(
                this,
                rootContainer,
                anchor,
                pageColor,
                bgAlertsEnabled,
                isIgnoringBatteryOptimizations(),
                defaultStartAntigravity,
                appMode,
                downloadHelper != null ? downloadHelper.getDownloadMode() : DOWNLOAD_MODE_IN_APP,
                antigravityWebView != null,
                new OrbitMiniMenu.Callbacks() {
                    @Override
                    public void onToggleBgAlerts(boolean enabled) {
                        setBgAlertsEnabled(enabled);
                    }

                    @Override
                    public void onOpenSystemNotificationSettings() {
                        openSystemNotificationSettings();
                    }

                    @Override
                    public void onOpenBatterySettings() {
                        openBatteryOptimizationSettings();
                    }

                    @Override
                    public void onSetDefaultStartTab(boolean startAntigravity) {
                        defaultStartAntigravity = startAntigravity;
                        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                                .putInt(KEY_DEFAULT_START_TAB, startAntigravity ? TAB_ANTIGRAVITY : TAB_GEMINI)
                                .apply();
                    }

                    @Override
                    public void onSelectAppMode(int mode) {
                        setAppMode(mode);
                    }

                    @Override
                    public void onSelectDownloadMode(int mode) {
                        setDownloadMode(mode);
                    }

                    @Override
                    public void onOpenDownloads() {
                        showDownloadsDialog();
                    }

                    @Override
                    public void onReloadCurrent() {
                        reloadActiveWebView();
                    }

                    @Override
                    public void onReclaimAntigravity() {
                        reclaimAntigravityWebView(true);
                    }
                }
        );
    }

    private void setAppMode(int mode) {
        if (mode != MODE_DUAL && mode != MODE_GEMINI_ONLY && mode != MODE_AGY_ONLY) return;
        if (this.appMode == mode) return;
        this.appMode = mode;
        this.switcherEnabled = (mode == MODE_DUAL);
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putInt(KEY_APP_MODE, mode)
                .putBoolean(KEY_SWITCHER_ENABLED, switcherEnabled)
                .apply();
        if (orbitSwitcher != null) {
            orbitSwitcher.setSwitcherEnabled(switcherEnabled);
        }
        if (!VpnGuard.refreshSync(this)) {
            if (mode == MODE_GEMINI_ONLY) {
                reclaimAntigravityWebView(false);
            } else if (mode == MODE_AGY_ONLY) {
                reclaimGeminiWebView();
            }
            initialLoadDeferred = true;
            initialStartAg = (mode == MODE_AGY_ONLY);
            triggerZeroMsVpnKillSwitch();
            return;
        }
        if (mode == MODE_GEMINI_ONLY) {
            switchToTab(TAB_GEMINI, false);
            reclaimAntigravityWebView(false);
            syncAllSwitcherFlags();
            showModeInfoDialog(R.string.mode_gemini_only_dialog_title, R.string.mode_gemini_only_dialog_message);
        } else if (mode == MODE_AGY_ONLY) {
            switchToTab(TAB_ANTIGRAVITY, false);
            reclaimGeminiWebView();
            syncAllSwitcherFlags();
            showModeInfoDialog(R.string.mode_agy_only_dialog_title, R.string.mode_agy_only_dialog_message);
        } else {
            syncAllSwitcherFlags();
        }
    }

    private void showModeInfoDialog(int titleRes, int messageRes) {
        dismissActiveDialog();
        if (isFinishing() || isDestroyed()) return;
        AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle(titleRes)
                .setMessage(messageRes)
                .setPositiveButton(R.string.switcher_off_dialog_ok, null)
                .create();
        dlg.setOnDismissListener(d -> {
            if (activeDialog == d) activeDialog = null;
        });
        activeDialog = dlg;
        dlg.show();
    }

    private void setDownloadMode(int mode) {
        if (downloadHelper != null) downloadHelper.setDownloadMode(mode);
    }

    private void showDownloadsDialog() {
        dismissActiveDownloadsDialog();
        if (isFinishing() || isDestroyed()) return;
        android.app.Dialog dlg = OrbitDownloadsDialog.show(this, pageColor, new OrbitDownloadsDialog.Callbacks() {
            @Override
            public void onOpenRecord(OrbitDownloadsDialog.DownloadRecord record, OrbitDownloadsDialog.LiveInfo liveInfo) {
                if (liveInfo.status == OrbitDownloadsDialog.STATUS_RUNNING) {
                    Toast.makeText(context, R.string.downloads_still_running, Toast.LENGTH_SHORT).show();
                    return;
                }
                if (liveInfo.status == OrbitDownloadsDialog.STATUS_FAILED) {
                    Toast.makeText(context, R.string.download_failed, Toast.LENGTH_SHORT).show();
                    return;
                }
                if (liveInfo.uri == null) {
                    Toast.makeText(context, R.string.downloads_file_missing, Toast.LENGTH_SHORT).show();
                    return;
                }
                if (downloadHelper != null) downloadHelper.openDownloadedFile(liveInfo.uri, liveInfo.mime, record.name);
            }

            @Override
            public void onShareRecord(OrbitDownloadsDialog.DownloadRecord record, OrbitDownloadsDialog.LiveInfo liveInfo) {
                if (liveInfo.uri == null) {
                    Toast.makeText(context, R.string.downloads_file_missing, Toast.LENGTH_SHORT).show();
                    return;
                }
                if (downloadHelper != null) downloadHelper.shareDownloadedFile(liveInfo.uri, liveInfo.mime, record.name);
            }

            @Override
            public void onOpenSystemDownloads() {
                if (downloadHelper != null) downloadHelper.openSystemDownloads();
            }
        });
        if (dlg != null) {
            dlg.setOnDismissListener(d -> {
                if (activeDownloadsDialog == d) activeDownloadsDialog = null;
            });
            activeDownloadsDialog = dlg;
        }
    }

    private void dismissActiveDownloadsDialog() {
        if (activeDownloadsDialog != null) {
            try {
                if (activeDownloadsDialog.isShowing()) activeDownloadsDialog.dismiss();
            } catch (Exception ignored) {
            }
            activeDownloadsDialog = null;
        }
    }

    private void dismissActiveDialog() {
        if (activeDialog != null) {
            try {
                if (activeDialog.isShowing()) activeDialog.dismiss();
            } catch (Exception ignored) {
            }
            activeDialog = null;
        }
    }

    private void setBgAlertsEnabled(boolean targetEnabled) {
        if (targetEnabled) {
            if (!NotificationHelper.hasNotificationPermission(this)) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, NOTIF_PERMISSION_REQUEST_CODE);
                    return;
                }
            }
            bgAlertsEnabled = true;
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(KEY_BG_ALERTS, true).apply();
            NotificationHelper.ensureChannels(this);
            Toast.makeText(context, R.string.toast_bg_alerts_enabled, Toast.LENGTH_LONG).show();
        } else {
            bgAlertsEnabled = false;
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(KEY_BG_ALERTS, false).apply();
            TaskMonitorService.stop(this);
            Toast.makeText(context, R.string.toast_bg_alerts_disabled, Toast.LENGTH_SHORT).show();
        }
    }

    private AgApprovalInfo parseApprovalInfo(JSONObject obj, boolean isMainFrame) {
        if (obj == null) return null;
        String cardId = obj.optString("cardId", "");
        String frame = obj.optString("frame", isMainFrame ? "top" : "sub");
        String prompt = obj.optString("prompt", "");
        return new AgApprovalInfo(cardId, frame, prompt);
    }

    private void onBridgeMessage(String raw, boolean isMainFrame, androidx.webkit.JavaScriptReplyProxy replyProxy) {
        if (raw == null || raw.isEmpty()) return;
        try {
            JSONObject obj = new JSONObject(raw);
            String type = obj.optString("type");
            String tab = obj.optString("tab");

            if ("bridge_ready".equals(type)) {
                runOnUiThread(() -> pushSwitcherState(replyProxy));
                return;
            }

            if ("open_mini_menu".equals(type)) {
                runOnUiThread(() -> showSwitcherMenu(null));
                return;
            }

            if ("send_intent".equals(type)) {
                long until = android.os.SystemClock.elapsedRealtime() + SEND_PENDING_GRACE_MS;
                runOnUiThread(() -> {
                    NotificationHelper.resetTabAlerts(tab);
                    if (NotificationHelper.TAB_ANTIGRAVITY.equals(tab)) {
                        agSendPendingUntilMs = until;
                        barHandler.removeCallbacks(agDoneDebounceRunnable);
                    } else if (NotificationHelper.TAB_GEMINI.equals(tab)) {
                        geminiSendPendingUntilMs = until;
                        barHandler.removeCallbacks(geminiDoneDebounceRunnable);
                    }
                });
                return;
            }

            if ("response_settled".equals(type)) {
                runOnUiThread(() -> {
                    if (!bgAlertsEnabled || !isEffectivelyBackgrounded()) return;
                    if (NotificationHelper.TAB_ANTIGRAVITY.equals(tab)) {
                        if (isAgSendPending() && !agRunning && !agWaiting && !agNeedsYou) {
                            agSendPendingUntilMs = 0L;
                            barHandler.removeCallbacks(agDoneDebounceRunnable);
                            barHandler.postDelayed(agDoneDebounceRunnable, 1500L);
                        }
                    } else if (NotificationHelper.TAB_GEMINI.equals(tab)) {
                        if (isGeminiSendPending() && !geminiRunning && !geminiNeedsYou) {
                            geminiSendPendingUntilMs = 0L;
                            barHandler.removeCallbacks(geminiDoneDebounceRunnable);
                            barHandler.postDelayed(geminiDoneDebounceRunnable, 1500L);
                        }
                    }
                });
                return;
            }

            if ("ag_url".equals(type) && isMainFrame && NotificationHelper.TAB_ANTIGRAVITY.equals(tab)) {
                String url = obj.optString("url", "");
                if (isResumableAntigravityUrl(url)) {
                    runOnUiThread(() -> lastAntigravityUrl = url);
                }
                return;
            }

            if ("notif_permission_requested".equals(type)) {
                if (bgAlertsEnabled && !NotificationHelper.hasNotificationPermission(this)
                        && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    runOnUiThread(() -> requestPermissions(
                            new String[]{Manifest.permission.POST_NOTIFICATIONS},
                            NOTIF_PERMISSION_REQUEST_CODE));
                }
                return;
            }

            if ("copy_text".equals(type)) {
                String text = obj.optString("text", "");
                if (text.length() <= 2 * 1024 * 1024) {
                    runOnUiThread(() -> copyTextToClipboard(text, false));
                }
                return;
            }

            if ("tab_state".equals(type)) {
                runOnUiThread(() -> {
                    if (NotificationHelper.TAB_ANTIGRAVITY.equals(tab)) {
                        boolean prevRunning = agRunning;
                        boolean prevWaiting = agWaiting;
                        boolean prevNeedsYou = agNeedsYou;

                        boolean rc = obj.optBoolean("remoteControl", false);
                        boolean run = obj.optBoolean("running", false);
                        boolean wait = obj.optBoolean("waiting", false);
                        boolean ny = obj.optBoolean("needsYou", false);
                        boolean tr = obj.optBoolean("transportActive", false);
                        AgApprovalInfo ap = ny ? parseApprovalInfo(obj.optJSONObject("approval"), isMainFrame) : null;

                        if (isMainFrame) {
                            agTopRemoteControl = rc;
                            agTopRunning = run;
                            agTopWaiting = wait;
                            agTopNeedsYou = ny;
                            agTopTransportActive = tr;
                            agTopApproval = ap;
                        } else {
                            agSubRemoteControl = rc;
                            agSubRunning = run;
                            agSubWaiting = wait;
                            agSubNeedsYou = ny;
                            agSubTransportActive = tr;
                            agSubApproval = ap;
                        }
                        mergeAntigravityState();
                        if (agRunning || agWaiting || agNeedsYou) {
                            agSendPendingUntilMs = 0L;
                            if (agBgGraceActive) {
                                agBgGraceActive = false;
                                barHandler.removeCallbacks(agBgGraceRunnable);
                            }
                            if (isEffectivelyBackgrounded()) {
                                TaskMonitorService.renewWakeLockIfRunning();
                            }
                        }
                        if (activeTab == TAB_GEMINI && antigravityWebView != null) {
                            updateAntigravityBackgroundState();
                        }
                        handleAntigravityStateTransitions(prevRunning, prevWaiting, prevNeedsYou);
                    } else if (NotificationHelper.TAB_GEMINI.equals(tab)) {
                        boolean prevRunning = geminiRunning;
                        boolean prevNeedsYou = geminiNeedsYou;
                        geminiRunning = obj.optBoolean("running", false);
                        geminiNeedsYou = obj.optBoolean("needsYou", false);
                        String snippet = obj.optString("snippet", "");
                        if (geminiRunning || geminiNeedsYou) {
                            geminiSendPendingUntilMs = 0L;
                            if (isEffectivelyBackgrounded()) {
                                TaskMonitorService.renewWakeLockIfRunning();
                            }
                        }
                        handleGeminiStateTransitions(prevRunning, prevNeedsYou, snippet);
                    }
                    updateSwitcherBadge();
                });
                return;
            }

            if ("web_notification".equals(type)) {
                if (!bgAlertsEnabled) return;
                boolean tabVisibleInFg = !isEffectivelyBackgrounded() && (
                        (NotificationHelper.TAB_ANTIGRAVITY.equals(tab) && activeTab == TAB_ANTIGRAVITY)
                                || (NotificationHelper.TAB_GEMINI.equals(tab) && activeTab == TAB_GEMINI));
                if (tabVisibleInFg) return;
                String title = obj.optString("title", "");
                String body = obj.optString("body", "");
                String tag = obj.optString("tag", "web");
                runOnUiThread(() -> {
                    boolean isAg = NotificationHelper.TAB_ANTIGRAVITY.equals(tab);
                    if (isAg) {
                        barHandler.removeCallbacks(agDoneDebounceRunnable);
                    } else {
                        barHandler.removeCallbacks(geminiDoneDebounceRunnable);
                    }
                    // Only keep FGS alive if the OTHER tab is actively running; never bind a tab's own
                    // completion web_notification to FGS where later cooldown cleanup could remove it.
                    boolean otherTabBusy = isEffectivelyBackgrounded() && (isAg
                            ? (geminiRunning || geminiNeedsYou || isGeminiSendPending())
                            : (antigravityWebView != null && isAntigravityWorkActive()));
                    NotificationHelper.postTaskAlert(this, tab, "web:" + tag, title, body, true, otherTabBusy);
                });
                return;
            }

            if ("dom_alert".equals(type)) {
                if (!bgAlertsEnabled) return;
                String kind = obj.optString("kind", "done");
                String body = obj.optString("body", "");
                boolean highUrgency = "needs_you".equals(kind);
                runOnUiThread(() -> {
                    boolean isAg = NotificationHelper.TAB_ANTIGRAVITY.equals(tab);
                    boolean otherTabBusy = isEffectivelyBackgrounded() && (isAg
                            ? (geminiRunning || geminiNeedsYou || isGeminiSendPending())
                            : (antigravityWebView != null && isAntigravityWorkActive()));
                    NotificationHelper.postTaskAlert(this, tab, "dom:" + kind, "", body, highUrgency, otherTabBusy);
                });
            }
        } catch (Exception e) {
            Log.w(TAG, "[onBridgeMessage]", e);
        }
    }

    private void handleGeminiStateTransitions(boolean prevRunning, boolean prevNeedsYou, String snippet) {
        if (geminiRunning || geminiNeedsYou) {
            barHandler.removeCallbacks(geminiDoneDebounceRunnable);
        }

        boolean effectivelyBg = isEffectivelyBackgrounded();
        boolean geminiBackgrounded = effectivelyBg || activeTab != TAB_GEMINI;
        if (!bgAlertsEnabled || !geminiBackgrounded) return;

        if (geminiNeedsYou && !prevNeedsYou) {
            boolean otherTabBusy = effectivelyBg && antigravityWebView != null && isAntigravityWorkActive();
            NotificationHelper.postTaskAlert(
                    this,
                    NotificationHelper.TAB_GEMINI,
                    "dom:needs_you",
                    "",
                    snippet,
                    true,
                    otherTabBusy
            );
        } else if (prevNeedsYou && geminiRunning) {
            if (effectivelyBg && TaskMonitorService.isRunning()) {
                TaskMonitorService.switchToSlimMonitor(this, null);
            }
        } else if ((prevRunning || prevNeedsYou) && !geminiRunning && !geminiNeedsYou && effectivelyBg) {
            barHandler.removeCallbacks(geminiDoneDebounceRunnable);
            barHandler.postDelayed(geminiDoneDebounceRunnable, 1200L);
        }
    }

    private void handleAntigravityStateTransitions(boolean prevRunning, boolean prevWaiting, boolean prevNeedsYou) {
        if (agRunning || agWaiting || agNeedsYou) {
            barHandler.removeCallbacks(agDoneDebounceRunnable);
        }
        if (!agNeedsYou) {
            lastNotifiedApprovalKey = "";
        }

        boolean effectivelyBg = isEffectivelyBackgrounded();
        boolean agBackgrounded = effectivelyBg || activeTab != TAB_ANTIGRAVITY;
        if (!bgAlertsEnabled || !agBackgrounded) return;

        if (agNeedsYou) {
            String key = (agApproval != null) ? agApproval.key() : "semantic";
            if (!prevNeedsYou || !key.equals(lastNotifiedApprovalKey)) {
                lastNotifiedApprovalKey = key;
                String body = (agApproval != null && !agApproval.prompt.isEmpty())
                        ? agApproval.prompt
                        : getString(R.string.alert_tap_to_open);
                // While waiting for human approval, the agent is paused; only keep FGS alive if Gemini is busy
                boolean otherTabBusy = effectivelyBg && (geminiRunning || geminiNeedsYou || isGeminiSendPending());
                NotificationHelper.postTaskAlert(
                        this,
                        NotificationHelper.TAB_ANTIGRAVITY,
                        "dom:needs_you:" + key,
                        getString(R.string.alert_ag_needs_you_title),
                        body,
                        true,
                        otherTabBusy
                );
            }
        } else if (prevNeedsYou && (agRunning || agWaiting)) {
            // Approval resolved in background and task resumed -> switch seamlessly back to slim waiting bar
            if (effectivelyBg && TaskMonitorService.isRunning()) {
                TaskMonitorService.switchToSlimMonitor(this, null);
            }
        } else if ((prevRunning || prevWaiting || prevNeedsYou) && !agRunning && !agWaiting && !agNeedsYou && effectivelyBg) {
            barHandler.removeCallbacks(agDoneDebounceRunnable);
            barHandler.postDelayed(agDoneDebounceRunnable, 2000L);
        }
    }

    private void recoverGeminiWebView() {
        if (appMode == MODE_AGY_ONLY) {
            reclaimGeminiWebView();
            return;
        }
        String resumeUrl = lastGeminiUrl != null ? lastGeminiUrl : initialGeminiUrl();
        gemBridgeProxy = null;
        frameProxies.remove(GEMINI_ORIGIN);
        if (chatWebView != null) {
            if (webViewHost != null) webViewHost.removeView(chatWebView);
            try {
                chatWebView.destroy();
            } catch (Exception ignored) {
            }
            chatWebView = null;
        }
        if (webViewHost == null || isFinishing()) return;
        WebView fresh = new WebView(this);
        fresh.setId(R.id.chatWebView);
        fresh.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        webViewHost.addView(fresh, 0);
        chatWebView = fresh;
        configureWebView(chatWebView, TAB_GEMINI);
        if (activeTab != TAB_GEMINI) {
            chatWebView.setVisibility(View.INVISIBLE);
        }
        if (!isForeground) {
            pendingRecoveryUrl = resumeUrl;
            chatWebView.onPause();
            return;
        }
        if (activeTab == TAB_GEMINI) {
            hideStatusOverlay();
            showSplash();
        }
        if (!loadUrlGuarded(chatWebView, resumeUrl)) {
            pendingRecoveryUrl = resumeUrl;
        }
    }

    private boolean hasGoogleAuthCookie() {
        try {
            if (chatCookieManager == null) return false;
            String agCookies = chatCookieManager.getCookie(ANTIGRAVITY_ORIGIN);
            if (agCookies != null && (agCookies.contains("SID=") || agCookies.contains("__Secure-1PSID="))) {
                return true;
            }
            String gemCookies = chatCookieManager.getCookie(GEMINI_ORIGIN);
            return gemCookies != null && (gemCookies.contains("SID=") || gemCookies.contains("__Secure-1PSID="));
        } catch (Exception ignored) {
            return false;
        }
    }

    private String initialGeminiUrl() {
        if (hasGoogleAuthCookie()) {
            // Already signed in: jump straight to /app (HTTP 200 direct, clean new chat)
            return GEMINI_APP_URL;
        }
        return GEMINI_ROOT_URL;
    }

    private String initialAntigravityUrl() {
        if (hasGoogleAuthCookie()) {
            // Already signed in: jump straight to /remote so server preloads Mc2QKe in parallel and skips SIH86 redirect.
            // Never cold-start directly into an ephemeral /r/<uuid> that might be offline.
            return ANTIGRAVITY_REMOTE_URL;
        }
        return ANTIGRAVITY_URL;
    }

    private static boolean isResumableAntigravityUrl(String url) {
        if (url == null || !url.startsWith(ANTIGRAVITY_ORIGIN)) return false;
        String path = Uri.parse(url).getPath();
        if (path == null) return false;
        if (path.startsWith("/oauth") || path.startsWith("/continue")
                || path.startsWith("/verification-continue")
                || path.startsWith("/appeal")
                || path.startsWith("/plugin-connect-unavailable")
                || path.startsWith("/r/")) {
            return false;
        }
        return path.equals("/remote") || path.startsWith("/remote/")
                || path.equals("/environments");
    }

    private static boolean isAppOriginUrl(String url) {
        return url != null && (url.startsWith(GEMINI_ORIGIN) || url.startsWith(ANTIGRAVITY_ORIGIN));
    }

    private boolean loadUrlGuarded(WebView wv, String url) {
        if (wv == null || url == null) return false;
        if ("about:blank".equals(url)) {
            wv.loadUrl(url);
            return true;
        }
        if (!VpnGuard.refreshSync(this)) {
            triggerZeroMsVpnKillSwitch();
            return false;
        }
        wv.loadUrl(url);
        return true;
    }

    private void startInitialLoad() {
        if (!VpnGuard.refreshSync(this)) {
            initialLoadDeferred = true;
            initialStartAg = (appMode == MODE_AGY_ONLY);
            triggerZeroMsVpnKillSwitch();
            return;
        }
        if (appMode == MODE_AGY_ONLY) {
            switchToTab(TAB_ANTIGRAVITY, false);
            return;
        }
        mainFrameError = false;
        hideStatusOverlay();
        showSplash();
        ensureGeminiWebView();
        String target = failedUrl != null ? failedUrl : initialGeminiUrl();
        failedUrl = null;
        lastGeminiUrl = target;
        if (chatWebView != null) loadUrlGuarded(chatWebView, target);
    }

    private void reloadActiveWebView() {
        if (!VpnGuard.refreshSync(this)) {
            triggerZeroMsVpnKillSwitch();
            return;
        }
        hideStatusOverlay();
        WebView wv = activeWebView();
        String cur = wv != null ? wv.getUrl() : null;
        if (wv != null && cur != null && cur.startsWith("http")) {
            wv.stopLoading();
            loadUrlGuarded(wv, cur);
        } else if (appMode == MODE_AGY_ONLY || (activeTab == TAB_ANTIGRAVITY && antigravityWebView != null)) {
            if (antigravityWebView != null) {
                loadUrlGuarded(antigravityWebView, isResumableAntigravityUrl(lastAntigravityUrl)
                        ? lastAntigravityUrl : initialAntigravityUrl());
            } else {
                switchToTab(TAB_ANTIGRAVITY, false);
            }
        } else {
            startInitialLoad();
        }
    }

    private boolean handleExternalScheme(String url) {
        if (url == null || url.isEmpty()) return false;
        String lower = url.toLowerCase(Locale.US);
        if (lower.startsWith("http://") || lower.startsWith("https://")
                || lower.startsWith("about:") || lower.startsWith("blob:")
                || lower.startsWith("data:") || lower.startsWith("javascript:")) {
            return false;
        }
        try {
            Intent intent = lower.startsWith("intent:")
                    ? Intent.parseUri(url, Intent.URI_INTENT_SCHEME)
                    : new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            intent.addCategory(Intent.CATEGORY_BROWSABLE);
            intent.setComponent(null);
            intent.setSelector(null);
            startActivity(intent);
        } catch (Exception e) {
            Log.w(TAG, "[handleExternalScheme] " + url, e);
            Toast.makeText(context, R.string.no_app_for_link, Toast.LENGTH_SHORT).show();
        }
        return true;
    }

    private void copyTextToClipboard(String text, boolean showToast) {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("GemOrbit", text));
                if (showToast) {
                    Toast.makeText(context, R.string.toast_link_copied, Toast.LENGTH_SHORT).show();
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "[copyTextToClipboard]", e);
        }
    }

    // ---- Native splash overlay, DOM readiness probe, and hero-icon shrink-and-dock morph animation

    private void showSplash() {
        if (splashOverlay == null) return;
        cancelSplashAnimations();
        splashVisible = true;
        splashDismissing = false;
        splashReadyProbeActive = false;

        if (orbitSwitcher != null) {
            orbitSwitcher.setSplashControlled(true);
        }

        splashOverlay.setAlpha(1f);
        splashOverlay.setVisibility(View.VISIBLE);
        if (splashBackdrop != null) splashBackdrop.setAlpha(1f);
        if (splashTextGroup != null) {
            splashTextGroup.setAlpha(1f);
            splashTextGroup.setTranslationY(0f);
        }
        if (splashHint != null) {
            splashHint.setVisibility(switcherEnabled ? View.VISIBLE : View.GONE);
        }
        if (splashPromptBar != null) splashPromptBar.setAlpha(1f);
        if (splashHeroIcon != null) {
            splashHeroIcon.resetForSplash();
            splashHeroIcon.setScaleX(0.90f);
            splashHeroIcon.setScaleY(0.90f);
            splashHeroIcon.setAlpha(0f);
            splashHeroIcon.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .alpha(1f)
                    .setDuration(260L)
                    .setInterpolator(new DecelerateInterpolator())
                    .start();
        }
        barHandler.removeCallbacks(splashTimeout);
        barHandler.postDelayed(splashTimeout, SPLASH_FALLBACK_TIMEOUT_MS);
    }

    private void cancelSplashAnimations() {
        barHandler.removeCallbacks(splashReadyProbeRunnable);
        if (splashMorphAnimator != null) {
            splashMorphAnimator.cancel();
            splashMorphAnimator = null;
        }
        if (splashOverlay != null) splashOverlay.animate().cancel();
        if (splashBackdrop != null) splashBackdrop.animate().cancel();
        if (splashTextGroup != null) splashTextGroup.animate().cancel();
        if (splashPromptBar != null) splashPromptBar.animate().cancel();
        if (splashHeroIcon != null) splashHeroIcon.animate().cancel();
    }

    private void startSplashReadyProbe() {
        if (!splashVisible || splashDismissing || splashReadyProbeActive) return;
        splashReadyProbeActive = true;
        barHandler.removeCallbacks(splashReadyProbeRunnable);
        barHandler.post(splashReadyProbeRunnable);
    }

    private void pollSplashPageReady() {
        if (!splashVisible || splashDismissing) {
            splashReadyProbeActive = false;
            return;
        }
        WebView active = activeWebView();
        if (active == null) {
            dismissSplash(true);
            return;
        }
        String url = active.getUrl();
        if (url != null && !isAppOriginUrl(url)) {
            dismissSplash(false);
            return;
        }
        String probeJs = (activeTab == TAB_ANTIGRAVITY)
                ? "(function(){try{if(document.readyState!=='complete')return false;"
                + "if(document.querySelector('iframe,textarea,[contenteditable=\"true\"],button'))return true;"
                + "return !!(document.body&&document.body.innerText&&document.body.innerText.trim().length>12);"
                + "}catch(e){return false;}})()"
                : "(function(){try{if(document.readyState!=='complete')return false;"
                + "var el=document.querySelector('rich-textarea,.ql-editor,[contenteditable=\"true\"],input-area-v2,chat-window');"
                + "if(!el)return false;var r=el.getBoundingClientRect();"
                + "return r.width>40&&r.height>20;}catch(e){return false;}})()";

        try {
            active.evaluateJavascript(probeJs, value -> {
                if (!splashVisible || splashDismissing) return;
                if ("true".equals(value)) {
                    splashReadyProbeActive = false;
                    // Brief 90ms beat so Chromium finishes compositing the interactive page before morphing
                    barHandler.postDelayed(() -> dismissSplash(true), 90L);
                } else {
                    barHandler.postDelayed(splashReadyProbeRunnable, SPLASH_READY_POLL_MS);
                }
            });
        } catch (Exception e) {
            barHandler.postDelayed(splashReadyProbeRunnable, SPLASH_READY_POLL_MS);
        }
    }

    private void dismissSplash(boolean animateToSwitcher) {
        barHandler.removeCallbacks(splashTimeout);
        barHandler.removeCallbacks(splashReadyProbeRunnable);
        splashReadyProbeActive = false;
        if (!splashVisible || splashDismissing || splashOverlay == null) return;
        splashDismissing = true;
        splashVisible = false;

        if (splashOverlay.getVisibility() != View.VISIBLE) {
            splashDismissing = false;
            if (orbitSwitcher != null) orbitSwitcher.revealFromSplash();
            return;
        }

        float[] targetWindowCenter = new float[2];
        boolean canMorph = animateToSwitcher
                && splashHeroIcon != null
                && orbitSwitcher != null
                && splashHeroIcon.getWidth() > 0
                && splashHeroIcon.getHeight() > 0
                && orbitSwitcher.getDockedCenterInWindow(targetWindowCenter);

        if (!canMorph) {
            splashOverlay.animate().cancel();
            splashOverlay.animate()
                    .alpha(0f)
                    .setDuration(150L)
                    .withEndAction(() -> {
                        splashDismissing = false;
                        if (!splashVisible && splashOverlay != null) {
                            splashOverlay.setVisibility(View.GONE);
                            splashOverlay.setAlpha(1f);
                        }
                        if (orbitSwitcher != null) {
                            orbitSwitcher.setActiveTab(activeTab == TAB_ANTIGRAVITY);
                            orbitSwitcher.revealFromSplash();
                        }
                        scheduleBarSample();
                    })
                    .start();
            return;
        }

        // Compute both start and target centers in window coordinates for pixel-accurate docking
        int[] heroLoc = new int[2];
        splashHeroIcon.getLocationInWindow(heroLoc);
        float startCenterX = heroLoc[0] + splashHeroIcon.getWidth() * 0.5f;
        float startCenterY = heroLoc[1] + splashHeroIcon.getHeight() * 0.5f;

        final float dx = targetWindowCenter[0] - startCenterX;
        final float dy = targetWindowCenter[1] - startCenterY;
        final float targetScale = orbitSwitcher.getPillSizePx() / (float) Math.max(1, splashHeroIcon.getWidth());
        final float targetFocus = (activeTab == TAB_ANTIGRAVITY) ? 1f : 0f;

        splashHeroIcon.animate().cancel();
        splashHeroIcon.setAlpha(1f);
        splashHeroIcon.setScaleX(1f);
        splashHeroIcon.setScaleY(1f);

        // Softly fade backdrop, text, hint, and bottom prompt skeleton while the hero icon glides to the edge
        if (splashBackdrop != null) {
            splashBackdrop.animate().alpha(0f).setDuration(260L).start();
        }
        if (splashTextGroup != null) {
            splashTextGroup.animate().alpha(0f).translationY(dp(10)).setDuration(220L).start();
        }
        if (splashPromptBar != null) {
            splashPromptBar.animate().alpha(0f).setDuration(200L).start();
        }

        ValueAnimator morph = ValueAnimator.ofFloat(0f, 1f);
        morph.setDuration(460L);
        morph.setInterpolator(new PathInterpolator(0.22f, 1f, 0.36f, 1f));
        morph.addUpdateListener(anim -> {
            if (splashHeroIcon == null) return;
            float p = (float) anim.getAnimatedValue();
            float scale = 1f + (targetScale - 1f) * p;
            splashHeroIcon.setTranslationX(dx * p);
            splashHeroIcon.setTranslationY(dy * p);
            splashHeroIcon.setScaleX(scale);
            splashHeroIcon.setScaleY(scale);
            float pillP = Math.max(0f, Math.min(1f, (p - 0.20f) / 0.70f));
            float emphasisP = Math.max(0f, Math.min(1f, (p - 0.16f) / 0.74f));
            splashHeroIcon.setMorphState(pillP, targetFocus, emphasisP);
        });
        morph.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                splashMorphAnimator = null;
                splashDismissing = false;
                // Hand off to the real OrbitSwitcherView BEFORE hiding splashOverlay for zero flicker
                if (orbitSwitcher != null) {
                    orbitSwitcher.setActiveTab(activeTab == TAB_ANTIGRAVITY);
                    orbitSwitcher.revealFromSplash();
                }
                if (!splashVisible && splashOverlay != null) {
                    splashOverlay.setVisibility(View.GONE);
                    splashOverlay.setAlpha(1f);
                    if (splashBackdrop != null) splashBackdrop.setAlpha(1f);
                    if (splashTextGroup != null) {
                        splashTextGroup.setAlpha(1f);
                        splashTextGroup.setTranslationY(0f);
                    }
                    if (splashPromptBar != null) splashPromptBar.setAlpha(1f);
                    if (splashHeroIcon != null) splashHeroIcon.resetForSplash();
                }
                scheduleBarSample();
            }
        });
        splashMorphAnimator = morph;
        morph.start();
    }

    private void showErrorOverlay(String detail) {
        if (statusOverlay == null || vpnBlocked) return;
        statusTitle.setText(R.string.net_error_title);
        String base = getString(R.string.net_error_message);
        statusMessage.setText(detail != null && !detail.isEmpty() ? base + "\n(" + detail + ")" : base);
        statusPrimaryBtn.setText(R.string.net_error_retry);
        statusPrimaryBtn.setOnClickListener(v -> reloadActiveWebView());
        statusSecondaryBtn.setVisibility(View.GONE);
        statusOverlay.setVisibility(View.VISIBLE);
    }

    private void showVpnBlockedOverlay() {
        if (statusOverlay == null) return;
        applyOverlayTheme(pageColor != 0 ? pageColor : savedBarColor());
        statusTitle.setText(R.string.vpn_blocked_title);
        statusMessage.setText(R.string.vpn_blocked_message);
        statusPrimaryBtn.setText(R.string.vpn_blocked_recheck);
        statusPrimaryBtn.setOnClickListener(v -> {
            if (VpnGuard.refreshSync(this)) {
                onVpnRestored();
            } else {
                Toast.makeText(context, R.string.vpn_not_detected_toast, Toast.LENGTH_SHORT).show();
            }
        });
        statusSecondaryBtn.setText(R.string.vpn_blocked_exit);
        statusSecondaryBtn.setVisibility(View.VISIBLE);
        statusSecondaryBtn.setOnClickListener(v -> exitAppSafely());
        statusOverlay.setVisibility(View.VISIBLE);
        statusOverlay.bringToFront();
    }

    private void hideStatusOverlay() {
        if (vpnBlocked) return;
        if (statusOverlay != null) statusOverlay.setVisibility(View.GONE);
    }

    /**
     * 0ms Zero-Leak Kill-Switch: immediately cuts all network activity, freezes all WebViews
     * (stopLoading + onPause + pauseTimers), stops FGS/probes, and displays the blocking overlay
     * in foreground or starts a 5s zero-traffic reconnect observation window in background.
     */
    private void triggerZeroMsVpnKillSwitch() {
        boolean alreadyBlockedInFg = vpnBlocked && isForeground
                && statusOverlay != null && statusOverlay.getVisibility() == View.VISIBLE;
        vpnBlocked = true;
        backgroundMonitorArmed = false;
        agBgGraceActive = false;
        barHandler.removeCallbacks(geminiDoneDebounceRunnable);
        barHandler.removeCallbacks(agDoneDebounceRunnable);
        barHandler.removeCallbacks(sendPendingTimeoutRunnable);
        barHandler.removeCallbacks(bgProbeRunnable);
        barHandler.removeCallbacks(agBgGraceRunnable);
        barHandler.removeCallbacks(agIdleReclaimRunnable);
        barHandler.removeCallbacks(progressTimeout);
        barHandler.removeCallbacks(splashTimeout);
        barHandler.removeCallbacks(splashReadyProbeRunnable);
        splashReadyProbeActive = false;
        TaskMonitorService.stopImmediately(this);

        if (loadingProgress != null) loadingProgress.setVisibility(View.GONE);
        if (orbitSwitcher != null) orbitSwitcher.setTemporarilyHidden(true);
        if (!alreadyBlockedInFg) {
            dismissSplash(false);
            dismissActiveDialog();
            dismissActiveDownloadsDialog();
            if (activeMiniMenu != null) {
                try {
                    if (activeMiniMenu.isShowing()) activeMiniMenu.dismiss();
                } catch (Exception ignored) {
                }
                activeMiniMenu = null;
            }
        }

        if (chatWebView != null) {
            String cu = chatWebView.getUrl();
            if (cu == null || cu.isEmpty() || "about:blank".equals(cu) || chatWebView.getProgress() < 95 || !hasLoadedOnce) {
                geminiInterruptedBeforeLoad = true;
            }
            chatWebView.stopLoading();
            chatWebView.onPause();
        }
        if (antigravityWebView != null) {
            String au = antigravityWebView.getUrl();
            if (au == null || au.isEmpty() || "about:blank".equals(au) || antigravityWebView.getProgress() < 95) {
                agInterruptedBeforeLoad = true;
            }
            antigravityWebView.stopLoading();
            antigravityWebView.onPause();
        }
        WebView timerHost = chatWebView != null ? chatWebView : antigravityWebView;
        VpnGuard.pauseWebViewTimers(timerHost);

        if (isForeground) {
            barHandler.removeCallbacks(vpnBgExitRunnable);
            if (!alreadyBlockedInFg) {
                showVpnBlockedOverlay();
            }
        } else {
            barHandler.removeCallbacks(vpnBgExitRunnable);
            barHandler.postDelayed(vpnBgExitRunnable, VPN_BG_EXIT_MS);
        }
    }

    private void onVpnRestored() {
        barHandler.removeCallbacks(vpnBgExitRunnable);
        if (!vpnBlocked && !VpnGuard.areWebViewTimersPaused()) return;
        vpnBlocked = false;
        if (statusOverlay != null) statusOverlay.setVisibility(View.GONE);
        if (orbitSwitcher != null) orbitSwitcher.setTemporarilyHidden(imeVisible);

        WebView timerHost = chatWebView != null ? chatWebView : antigravityWebView;
        VpnGuard.resumeWebViewTimersIfPaused(timerHost);

        if (!isForeground) {
            return;
        }

        if (initialLoadDeferred) {
            initialLoadDeferred = false;
            launchInitialTab(initialStartAg);
            return;
        }

        if (activeWebView() == null
                || (appMode == MODE_AGY_ONLY && activeTab != TAB_ANTIGRAVITY)
                || (appMode == MODE_GEMINI_ONLY && activeTab != TAB_GEMINI)) {
            switchToTab(appMode == MODE_AGY_ONLY ? TAB_ANTIGRAVITY : TAB_GEMINI, false);
            return;
        }

        WebView active = activeWebView();
        if (active != null) {
            active.onResume();
            syncWebViewBgFlag(active, false);
        }
        if (activeTab == TAB_GEMINI && antigravityWebView != null) {
            updateAntigravityBackgroundState();
        }

        if (pendingRecoveryUrl != null) {
            String url = pendingRecoveryUrl;
            pendingRecoveryUrl = null;
            if (activeTab == TAB_GEMINI) {
                showSplash();
            }
            loadUrlGuarded(chatWebView, url);
            return;
        }

        boolean needsReload = (activeTab == TAB_ANTIGRAVITY)
                ? (agInterruptedBeforeLoad || mainFrameError)
                : (geminiInterruptedBeforeLoad || !hasLoadedOnce || mainFrameError);
        if (needsReload) {
            if (activeTab == TAB_ANTIGRAVITY) agInterruptedBeforeLoad = false;
            else geminiInterruptedBeforeLoad = false;
            reloadActiveWebView();
        } else {
            scheduleBarSample();
        }
    }

    private void exitAppSafely() {
        barHandler.removeCallbacks(vpnBgExitRunnable);
        TaskMonitorService.stopImmediately(this);
        reclaimAntigravityWebView(false);
        if (chatWebView != null) {
            try {
                chatWebView.stopLoading();
                chatWebView.onPause();
                chatWebView.destroy();
            } catch (Exception ignored) {
            }
            chatWebView = null;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            finishAndRemoveTask();
        } else {
            finish();
        }
        android.os.Process.killProcess(android.os.Process.myPid());
    }

    private void applyOverlayTheme(int bg) {
        boolean light = isLight(bg);
        int fg = light ? 0xFF1A1C1E : 0xFFE8EAED;
        int muted = light ? 0xFF5F6368 : 0xFF9AA0A6;
        int hintColor = light ? 0xFF70757A : 0xFF8A9096;
        int pillBg = light ? 0xFFE9EEF6 : 0xFF1E1F20;
        int primaryBg = light ? 0xFF1A73E8 : 0xFF8AB4F8;
        int primaryFg = light ? 0xFFFFFFFF : 0xFF0B192C;
        int secondaryBg = light ? 0xFFE8EAED : 0xFF2D2E30;

        if (splashBackdrop != null) splashBackdrop.setBackgroundColor(bg);
        if (splashHeroIcon != null) splashHeroIcon.applyTheme(bg);
        if (statusOverlay != null) statusOverlay.setBackgroundColor(bg);
        if (splashTitle != null) splashTitle.setTextColor(fg);
        if (splashSubtitle != null) splashSubtitle.setTextColor(muted);
        if (splashHint != null) splashHint.setTextColor(hintColor);
        if (statusTitle != null) statusTitle.setTextColor(fg);
        if (statusMessage != null) statusMessage.setTextColor(muted);

        if (splashPromptBar != null) {
            splashPromptBar.setBackground(roundedRect(pillBg, dp(26)));
        }
        if (statusPrimaryBtn != null) {
            statusPrimaryBtn.setBackground(roundedRect(primaryBg, dp(22)));
            statusPrimaryBtn.setTextColor(primaryFg);
        }
        if (statusSecondaryBtn != null) {
            statusSecondaryBtn.setBackground(roundedRect(secondaryBg, dp(22)));
            statusSecondaryBtn.setTextColor(fg);
        }
        if (loadingProgress != null) {
            loadingProgress.setProgressTintList(ColorStateList.valueOf(primaryBg));
            loadingProgress.setProgressBackgroundTintList(ColorStateList.valueOf(0x00000000));
        }
    }

    private GradientDrawable roundedRect(int color, float radiusPx) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radiusPx);
        return d;
    }

    private float dp(int v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    // ---- Activity lifecycle & on-demand Android 14/15 compliant background monitoring

    private void armBackgroundMonitorIfNeeded() {
        if (backgroundMonitorArmed || isFinishing() || vpnBlocked || !VpnGuard.isVpnActive()) return;
        if (!bgAlertsEnabled || !NotificationHelper.hasNotificationPermission(this)) return;
        boolean genuineTask = hasAnyActiveBackgroundTask();
        boolean agGrace = !genuineTask && hasAntigravitySessionForGrace();
        if (!genuineTask && !agGrace) return;
        // Started while Activity is still in foreground (onUserLeaveHint / onPause) to avoid Android 14/15 FGS exception
        backgroundMonitorArmed = TaskMonitorService.startIfAllowed(this);
        if (backgroundMonitorArmed && agGrace) {
            agBgGraceActive = true;
            barHandler.removeCallbacks(agBgGraceRunnable);
            barHandler.postDelayed(agBgGraceRunnable, AG_BG_GRACE_MS);
        }
    }

    @Override
    protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        leavingToBackground = true;
        armBackgroundMonitorIfNeeded();
    }

    @Override
    protected void onStart() {
        super.onStart();
        isForeground = true;
        leavingToBackground = false;
        backgroundMonitorArmed = false;
        agBgGraceActive = false;
        barHandler.removeCallbacks(vpnBgExitRunnable);
        barHandler.removeCallbacks(geminiDoneDebounceRunnable);
        barHandler.removeCallbacks(agDoneDebounceRunnable);
        barHandler.removeCallbacks(sendPendingTimeoutRunnable);
        barHandler.removeCallbacks(bgProbeRunnable);
        barHandler.removeCallbacks(agBgGraceRunnable);
        TaskMonitorService.stopImmediately(this);
        NotificationHelper.cancelAllAlerts(this);
        NotificationHelper.resetAllAlerts();

        // Force synchronous VPN check on every foreground return (prevents post-sleep callback lag)
        if (!VpnGuard.refreshSync(this)) {
            triggerZeroMsVpnKillSwitch();
            return;
        }
        if (vpnBlocked || VpnGuard.areWebViewTimersPaused()) {
            onVpnRestored();
            return;
        }

        WebView active = activeWebView();
        if (active != null) {
            active.onResume();
            syncWebViewBgFlag(active, false);
            if (loadingProgress != null && loadingProgress.getVisibility() == View.VISIBLE
                    && (active.getProgress() >= 96 || mainFrameError)) {
                barHandler.removeCallbacks(progressTimeout);
                loadingProgress.setVisibility(View.GONE);
            }
        }
        if (activeTab == TAB_GEMINI && antigravityWebView != null) {
            updateAntigravityBackgroundState();
        }
        if (pendingRecoveryUrl != null) {
            String url = pendingRecoveryUrl;
            pendingRecoveryUrl = null;
            if (activeTab == TAB_GEMINI) {
                hideStatusOverlay();
                showSplash();
            }
            if (chatWebView != null) loadUrlGuarded(chatWebView, url);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        isForeground = true;
        leavingToBackground = false;
        barHandler.removeCallbacks(vpnBgExitRunnable);
        // Also stop FGS here in case a translucent system dialog triggered onPause() -> onResume() without onStart()
        if (TaskMonitorService.isRunning() || backgroundMonitorArmed) {
            TaskMonitorService.stopImmediately(this);
        }
        NotificationHelper.cancelAllAlerts(this);
        backgroundMonitorArmed = false;
        agBgGraceActive = false;
        barHandler.removeCallbacks(geminiDoneDebounceRunnable);
        barHandler.removeCallbacks(agDoneDebounceRunnable);
        barHandler.removeCallbacks(bgProbeRunnable);
        barHandler.removeCallbacks(agBgGraceRunnable);

        if (!VpnGuard.refreshSync(this)) {
            triggerZeroMsVpnKillSwitch();
            return;
        }
        if (vpnBlocked || VpnGuard.areWebViewTimersPaused()) {
            onVpnRestored();
            return;
        }

        // Re-sync live DOM task state immediately on return so re-leaving during a running task always re-arms FGS
        WebView active = activeWebView();
        if (active != null) {
            try {
                active.evaluateJavascript("if(window.__gemOrbitInspect)window.__gemOrbitInspect();", null);
            } catch (Exception ignored) {
            }
        }
        scheduleBarSample();
    }

    @Override
    protected void onPause() {
        if (chatCookieManager != null) chatCookieManager.flush();
        leavingToBackground = true;
        armBackgroundMonitorIfNeeded();
        super.onPause();
    }

    @Override
    protected void onStop() {
        isForeground = false;
        leavingToBackground = false;
        barHandler.removeCallbacks(barStartDebounce);
        barHandler.removeCallbacks(barSampler);
        barLoop = false;
        barSampling = false;
        if (chatCookieManager != null) chatCookieManager.flush();

        syncWebViewBgFlag(chatWebView, true);
        syncWebViewBgFlag(antigravityWebView, true);

        boolean hasActiveTask = hasAnyActiveBackgroundTask();
        boolean vpnOk = VpnGuard.refreshSync(this);
        if (!vpnOk) {
            triggerZeroMsVpnKillSwitch();
            super.onStop();
            return;
        }
        boolean keepMonitoring = backgroundMonitorArmed && (hasActiveTask || agBgGraceActive)
                && (TaskMonitorService.isRunning() || vpnOk);
        if (keepMonitoring) {
            // Keep active WebView(s) alive at IMPORTANT priority for passive WebSocket/SSE & DOM notifications
            boolean gemActive = geminiRunning || geminiNeedsYou || isGeminiSendPending();
            if (chatWebView != null) {
                if (gemActive) {
                    chatWebView.onResume();
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        chatWebView.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false);
                    }
                } else {
                    chatWebView.onPause();
                }
            }
            if (antigravityWebView != null) {
                if (isAntigravityWorkActive() || agBgGraceActive) {
                    antigravityWebView.onResume();
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        antigravityWebView.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false);
                    }
                } else {
                    antigravityWebView.onPause();
                }
            }
            if (isGeminiSendPending() || isAgSendPending()) {
                barHandler.removeCallbacks(sendPendingTimeoutRunnable);
                barHandler.postDelayed(sendPendingTimeoutRunnable, SEND_PENDING_GRACE_MS + 500L);
            }
            barHandler.removeCallbacks(bgProbeRunnable);
            barHandler.postDelayed(bgProbeRunnable, BG_PROBE_INTERVAL_MS);
        } else {
            barHandler.removeCallbacks(sendPendingTimeoutRunnable);
            barHandler.removeCallbacks(bgProbeRunnable);
            barHandler.removeCallbacks(agBgGraceRunnable);
            backgroundMonitorArmed = false;
            agBgGraceActive = false;
            TaskMonitorService.stopImmediately(this);
            if (chatWebView != null) chatWebView.onPause();
            if (antigravityWebView != null) antigravityWebView.onPause();
        }
        super.onStop();
    }

    @Override
    public void onMonitorStoppedByVpnOrTask(boolean taskRemoved) {
        backgroundMonitorArmed = false;
        agBgGraceActive = false;
        barHandler.removeCallbacks(bgProbeRunnable);
        barHandler.removeCallbacks(agBgGraceRunnable);
        if (taskRemoved) {
            reclaimAntigravityWebView(false);
            if (chatWebView != null) chatWebView.onPause();
            finish();
            return;
        }
        if (!VpnGuard.isVpnActive()) {
            triggerZeroMsVpnKillSwitch();
            return;
        }
        if (!isForeground) {
            if (chatWebView != null) chatWebView.onPause();
            if (antigravityWebView != null) antigravityWebView.onPause();
        }
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        // Strictly reclaim ONLY BACKGROUND_IDLE Antigravity instances under genuine memory pressure.
        // Never reclaim on TRIM_MEMORY_UI_HIDDEN (20) so brief app switches do not force cold-reloading ~18MB JS.
        // Note: TRIM_MEMORY_RUNNING_CRITICAL=15 < TRIM_MEMORY_UI_HIDDEN=20 < TRIM_MEMORY_COMPLETE=80.
        if (agState == AntigravityState.BACKGROUND_IDLE && !isAntigravitySessionLive()) {
            long idleElapsed = agIdleSinceMs > 0L
                    ? (android.os.SystemClock.elapsedRealtime() - agIdleSinceMs) : 0L;
            boolean critical = (level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL)
                    || (level >= ComponentCallbacks2.TRIM_MEMORY_COMPLETE);
            boolean sustainedLow = (level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW)
                    && idleElapsed >= AG_LOW_MEM_MIN_IDLE_MS;
            if (critical || sustainedLow) {
                Log.i(TAG, "[onTrimMemory] level=" + level + " idleMs=" + idleElapsed + "; reclaiming idle Antigravity WebView");
                reclaimAntigravityWebView(false);
            }
        }
    }

    @Override
    public void onConfigurationChanged(android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        dismissActiveDownloadsDialog();
        if (activeMiniMenu != null) {
            try {
                if (activeMiniMenu.isShowing()) activeMiniMenu.dismiss();
            } catch (Exception ignored) {
            }
            activeMiniMenu = null;
        }
        if (orbitSwitcher != null) {
            orbitSwitcher.reclampToBounds();
        }
        lastStatusColor = 0;
        lastNavColor = 0;
        lastLight = -1;
        int targetColor = pageColor != 0 ? pageColor : savedBarColor();
        applySystemBars(targetColor, navFor(targetColor));
        applyOverlayTheme(targetColor);
        if (orbitSwitcher != null) orbitSwitcher.applyTheme(targetColor);
        scheduleBarSample();
    }

    @Override
    protected void onDestroy() {
        dismissActiveDialog();
        dismissActiveDownloadsDialog();
        pendingStorageAction = null;
        if (downloadHelper != null) downloadHelper.release();
        if (activeMiniMenu != null) {
            try {
                if (activeMiniMenu.isShowing()) activeMiniMenu.dismiss();
            } catch (Exception ignored) {
            }
            activeMiniMenu = null;
        }
        cancelSplashAnimations();
        barHandler.removeCallbacks(barStartDebounce);
        barHandler.removeCallbacks(barSampler);
        barHandler.removeCallbacks(splashTimeout);
        barHandler.removeCallbacks(progressTimeout);
        barHandler.removeCallbacks(agIdleReclaimRunnable);
        barHandler.removeCallbacks(geminiDoneDebounceRunnable);
        barHandler.removeCallbacks(agDoneDebounceRunnable);
        barHandler.removeCallbacks(sendPendingTimeoutRunnable);
        barHandler.removeCallbacks(bgProbeRunnable);
        barHandler.removeCallbacks(agBgGraceRunnable);
        barHandler.removeCallbacks(vpnBgExitRunnable);
        VpnGuard.removeListener(vpnGuardListener);
        agBgGraceActive = false;
        geminiSendPendingUntilMs = 0L;
        agSendPendingUntilMs = 0L;
        TaskMonitorService.setCallback(null);
        TaskMonitorService.stop(this);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && backInvokedCallback != null) {
            try {
                getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(
                        (android.window.OnBackInvokedCallback) backInvokedCallback);
            } catch (Exception ignored) {
            }
            backInvokedCallback = null;
        }
        if (VpnGuard.isVpnActive()) {
            VpnGuard.resumeWebViewTimersIfPaused(chatWebView != null ? chatWebView : antigravityWebView);
        }
        reclaimAntigravityWebView(false);
        if (chatWebView != null) {
            if (webViewHost != null) webViewHost.removeView(chatWebView);
            try {
                chatWebView.destroy();
            } catch (Exception ignored) {
            }
            chatWebView = null;
        }
        super.onDestroy();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent == null) return;
        if (!VpnGuard.refreshSync(this)) {
            triggerZeroMsVpnKillSwitch();
            return;
        }
        if (vpnBlocked || VpnGuard.areWebViewTimersPaused()) {
            onVpnRestored();
        }
        if (ACTION_RELOAD.equals(intent.getAction())) {
            reloadActiveWebView();
            return;
        }
        if (ACTION_OPEN_SETTINGS.equals(intent.getAction())) {
            showSwitcherMenu(null);
            return;
        }
        if (handleRouteIntent(intent, true)) return;
        if (isAssistIntent(intent) && appMode != MODE_AGY_ONLY) {
            if (activeTab != TAB_GEMINI) switchToTab(TAB_GEMINI);
            if (chatWebView != null) {
                if (hasLoadedOnce) focusPrompt();
                else focusPromptPending = true;
            }
        }
    }

    private boolean handleRouteIntent(Intent intent, boolean animate) {
        if (intent == null) return false;
        if (ACTION_OPEN_ANTIGRAVITY.equals(intent.getAction())) {
            if (appMode != MODE_GEMINI_ONLY) switchToTab(TAB_ANTIGRAVITY, animate);
            return true;
        }
        String targetTab = intent.getStringExtra(NotificationHelper.EXTRA_TARGET_TAB);
        if (NotificationHelper.TAB_ANTIGRAVITY.equals(targetTab)) {
            if (appMode != MODE_GEMINI_ONLY) switchToTab(TAB_ANTIGRAVITY, animate);
            return true;
        }
        if (NotificationHelper.TAB_GEMINI.equals(targetTab)) {
            if (appMode != MODE_AGY_ONLY) switchToTab(TAB_GEMINI, animate);
            return true;
        }
        return false;
    }

    private static boolean isAntigravityRouteIntent(Intent intent) {
        if (intent == null) return false;
        if (ACTION_OPEN_ANTIGRAVITY.equals(intent.getAction())) return true;
        return NotificationHelper.TAB_ANTIGRAVITY.equals(
                intent.getStringExtra(NotificationHelper.EXTRA_TARGET_TAB));
    }

    private static boolean isGeminiRouteIntent(Intent intent) {
        if (intent == null) return false;
        return NotificationHelper.TAB_GEMINI.equals(
                intent.getStringExtra(NotificationHelper.EXTRA_TARGET_TAB));
    }

    private static boolean isAssistIntent(Intent intent) {
        return intent != null && Intent.ACTION_ASSIST.equals(intent.getAction());
    }

    private void focusPrompt() {
        if (chatWebView == null) return;
        chatWebView.evaluateJavascript("(function(){var n=0;(function t(){"
                + "var e=document.querySelector('rich-textarea .ql-editor,.ql-editor,textarea');"
                + "if(e){e.focus();return;}if(++n<60)setTimeout(t,250);})();})();", null);
    }

    private boolean isNight() {
        return (getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
    }

    private int savedBarColor() {
        boolean night = isNight();
        return getSharedPreferences(PREFS, MODE_PRIVATE)
                .getInt(night ? "bar_dark" : "bar_light", night ? 0xFF000000 : 0xFFFAF9F9);
    }

    private void onPageColor(WebView sourceView, String css) {
        int color = parseCssColor(css);
        if (color == 0) return;
        if (sourceView != null) sourceView.setBackgroundColor(color);
        if (sourceView == antigravityWebView) {
            agPageColor = color;
        } else {
            geminiPageColor = color;
            getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                    .putInt(isNight() ? "bar_dark" : "bar_light", color).apply();
        }
        if (sourceView != activeWebView()) return;
        pageColor = color;
        applySystemBars(color, navFor(color));
        applyOverlayTheme(color);
        if (orbitSwitcher != null) orbitSwitcher.applyTheme(color);
        scheduleBarSample();
    }

    private static final java.util.regex.Pattern CSS_RGB_PATTERN = java.util.regex.Pattern
            .compile("rgba?\\(\\s*(\\d+)[,\\s]+(\\d+)[,\\s]+(\\d+)(?:[,/\\s]+([\\d.]+))?\\s*\\)");

    private static int parseCssColor(String css) {
        if (css == null) return 0;
        java.util.regex.Matcher m = CSS_RGB_PATTERN.matcher(css);
        if (!m.find()) return 0;
        try {
            if (m.group(4) != null && Float.parseFloat(m.group(4)) < 0.5f) return 0;
            return 0xFF000000 | ((Integer.parseInt(m.group(1)) & 0xFF) << 16)
                    | ((Integer.parseInt(m.group(2)) & 0xFF) << 8) | (Integer.parseInt(m.group(3)) & 0xFF);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static boolean isLight(int color) {
        return (android.graphics.Color.red(color) * 299 + android.graphics.Color.green(color) * 587
                + android.graphics.Color.blue(color) * 114) / 1000 > 140;
    }

    private static int navFor(int page) {
        return isLight(page) ? 0xFFF0F4F9 : 0xFF1E1F20;
    }

    private static boolean differs(int a, int b) {
        return Math.abs(android.graphics.Color.red(a) - android.graphics.Color.red(b)) >= 4
                || Math.abs(android.graphics.Color.green(a) - android.graphics.Color.green(b)) >= 4
                || Math.abs(android.graphics.Color.blue(a) - android.graphics.Color.blue(b)) >= 4;
    }

    private void scheduleBarSample() {
        if (!isForeground || imeVisible) return;
        barDeadline = android.os.SystemClock.uptimeMillis() + 900;
        barStableTicks = 0;
        if (barLoop) return;
        barLoop = true;
        barHandler.post(barSampler);
    }

    private static int lum(int c) {
        return android.graphics.Color.red(c) * 299 + android.graphics.Color.green(c) * 587 + android.graphics.Color.blue(c) * 114;
    }

    private static int approach(int cur, int target) {
        if (cur == 0 || cur == target) return target;
        int out = 0xFF000000;
        for (int shift = 16; shift >= 0; shift -= 8) {
            int c = (cur >> shift) & 0xFF;
            int t = (target >> shift) & 0xFF;
            int d = t - c;
            out |= (Math.abs(d) <= 2 ? t : c + d / 2) << shift;
        }
        return out;
    }

    private static int dimmed(int base, int top, int page) {
        int out = 0xFF000000;
        for (int shift = 16; shift >= 0; shift -= 8) {
            float f = Math.min(1f, ((top >> shift) & 0xFF) / (float) Math.max(1, (page >> shift) & 0xFF));
            out |= Math.round(((base >> shift) & 0xFF) * f) << shift;
        }
        return out;
    }

    private void barStep(int targetStatus, int targetNav) {
        long now = android.os.SystemClock.uptimeMillis();
        if (targetStatus != barTargetStatus || targetNav != barTargetNav) {
            barTargetStatus = targetStatus;
            barTargetNav = targetNav;
            barStableTicks = 0;
            barDeadline = Math.max(barDeadline, now + 360);
        }
        int status = approach(lastStatusColor, targetStatus);
        int nav = approach(lastNavColor, targetNav);
        boolean settled = (status == targetStatus && nav == targetNav && status == lastStatusColor && nav == lastNavColor);
        applySystemBars(status, nav);
        barSampling = false;
        if (settled) barStableTicks++;
        else barStableTicks = 0;

        if (isForeground && barStableTicks < 2 && (now < barDeadline || status != targetStatus || nav != targetNav)) {
            barHandler.postDelayed(barSampler, 90);
        } else {
            barLoop = false;
        }
    }

    private interface PixelListener {
        void onPixel(int color);
    }

    private void samplePixel(int x, int y, PixelListener listener) {
        try {
            android.view.PixelCopy.request(getWindow(), new Rect(x, y, x + 1, y + 1), barPixel,
                    result -> listener.onPixel(result == android.view.PixelCopy.SUCCESS
                            ? (barPixel.getPixel(0, 0) | 0xFF000000) : 0),
                    barHandler);
        } catch (IllegalArgumentException e) {
            listener.onPixel(0);
        }
    }

    private void sampleBars() {
        WebView active = activeWebView();
        if (!isForeground || imeVisible || Build.VERSION.SDK_INT < Build.VERSION_CODES.O || active == null
                || !active.isShown() || active.getWidth() < 16 || active.getHeight() < 16
                || splashVisible || splashDismissing
                || (statusOverlay != null && statusOverlay.getVisibility() == View.VISIBLE)) {
            barLoop = false;
            return;
        }
        if (barSampling) {
            barHandler.postDelayed(barSampler, 90);
            return;
        }
        if (barPixel == null) barPixel = android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888);
        int[] loc = new int[2];
        active.getLocationInWindow(loc);
        final int x = loc[0] + 6;
        final int topY = loc[1] + 3;
        final int bottomY = loc[1] + active.getHeight() - 3;
        barSampling = true;
        samplePixel(x, topY, top -> {
            if (top == 0) {
                barSampling = false;
                barLoop = false;
                return;
            }
            if (!differs(top, pageColor)) {
                barStep(pageColor, navFor(pageColor));
                return;
            }
            samplePixel(x, bottomY, bottom -> {
                int estimate = dimmed(navFor(pageColor), top, pageColor);
                barStep(top, bottom != 0 && lum(bottom) > lum(estimate) ? bottom : estimate);
            });
        });
    }

    private BarsBackground barsBackground = null;

    private final class BarsBackground extends android.graphics.drawable.Drawable {
        private int top;
        private int bottom;
        private final android.graphics.Paint paint = new android.graphics.Paint();

        BarsBackground(int top, int bottom) {
            this.top = top;
            this.bottom = bottom;
        }

        void setColors(int top, int bottom) {
            this.top = top;
            this.bottom = bottom;
            invalidateSelf();
        }

        @Override
        public void draw(android.graphics.Canvas canvas) {
            Rect b = getBounds();
            int inset = Math.max(0, systemBarBottomInset);
            paint.setColor(top);
            canvas.drawRect(b.left, b.top, b.right, b.bottom - inset, paint);
            paint.setColor(bottom);
            canvas.drawRect(b.left, b.bottom - inset, b.right, b.bottom, paint);
        }

        @Override
        public void setAlpha(int alpha) {
        }

        @Override
        public void setColorFilter(android.graphics.ColorFilter colorFilter) {
        }

        @SuppressWarnings("deprecation")
        @Override
        public int getOpacity() {
            return android.graphics.PixelFormat.OPAQUE;
        }
    }

    @SuppressWarnings("deprecation")
    private void applySystemBars(int status, int nav) {
        if (status == lastStatusColor && nav == lastNavColor) return;
        lastStatusColor = status;
        lastNavColor = nav;
        int light = (isLight(status) ? 1 : 0) | (isLight(nav) ? 2 : 0);
        boolean appearanceChanged = light != lastLight;
        lastLight = light;
        Window window = getWindow();
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        if (barsBackground == null) {
            barsBackground = new BarsBackground(status, nav);
            window.setBackgroundDrawable(barsBackground);
        } else {
            barsBackground.setColors(status, nav);
        }
        window.setStatusBarColor(status);
        window.setNavigationBarColor(nav);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) window.setNavigationBarContrastEnforced(false);

        if (!appearanceChanged) return;
        boolean lightStatus = isLight(status);
        boolean lightNav = isLight(nav);
        View decor = window.getDecorView();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            android.view.WindowInsetsController controller = window.getInsetsController();
            if (controller != null) {
                int s = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS;
                int n = android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                controller.setSystemBarsAppearance(lightStatus ? s : 0, s);
                controller.setSystemBarsAppearance(lightNav ? n : 0, n);
            }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            int flags = decor.getSystemUiVisibility();
            flags = lightStatus ? flags | View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR : flags & ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                flags = lightNav ? flags | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : flags & ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            }
            decor.setSystemUiVisibility(flags);
        }
    }

    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent ev) {
        int action = ev.getActionMasked();
        if (!imeVisible && (action == android.view.MotionEvent.ACTION_UP || action == android.view.MotionEvent.ACTION_CANCEL)) {
            long now = android.os.SystemClock.elapsedRealtime();
            if (now - lastTouchBarSampleMs >= TOUCH_BAR_SAMPLE_COOLDOWN_MS) {
                lastTouchBarSampleMs = now;
                barHandler.removeCallbacks(barStartDebounce);
                barHandler.postDelayed(barStartDebounce, 320);
            }
        }
        return super.dispatchTouchEvent(ev);
    }


    // Back routes strictly to active WebView; on Antigravity root, returns to Gemini instead of exiting.
    private void handleBack() {
        if (vpnBlocked) {
            exitAppSafely();
            return;
        }
        if (statusOverlay != null && statusOverlay.getVisibility() == View.VISIBLE) {
            if (hasLoadedOnce && !mainFrameError) {
                hideStatusOverlay();
            } else if (activeTab == TAB_ANTIGRAVITY && appMode != MODE_AGY_ONLY) {
                hideStatusOverlay();
                switchToTab(TAB_GEMINI);
            } else {
                finish();
            }
            return;
        }
        if (activeTab == TAB_ANTIGRAVITY) {
            if (antigravityWebView != null && antigravityWebView.canGoBack()
                    && !"about:blank".equals(antigravityWebView.getUrl())) {
                antigravityWebView.goBack();
            } else if (appMode == MODE_AGY_ONLY) {
                if (hasLoadedOnce) {
                    leavingToBackground = true;
                    armBackgroundMonitorIfNeeded();
                    moveTaskToBack(true);
                } else {
                    finish();
                }
            } else {
                switchToTab(TAB_GEMINI);
            }
            return;
        }
        if (chatWebView == null) {
            finish();
            return;
        }
        chatWebView.evaluateJavascript("(function(){if(window.__glpCloseTopLayer&&window.__glpCloseTopLayer())return true;function v(e){var r=e.getBoundingClientRect(),c=getComputedStyle(e);return r.width>0&&r.height>0&&c.visibility!=='hidden'&&c.display!=='none';}var b=document.querySelectorAll('.mat-drawer-backdrop.mat-drawer-shown,.mat-sidenav-backdrop.mat-drawer-shown,.cdk-overlay-backdrop.cdk-overlay-backdrop-showing');for(var i=b.length-1;i>=0;i--){if(v(b[i])){b[i].click();return true;}}if(window.matchMedia('(max-width: 840px)').matches){var d=document.querySelector('.mat-drawer-opened');if(d&&v(d)){var x=d.querySelector('button[aria-label*=\"lose\" i],button[aria-label*=\"ollapse\" i],button[aria-label*=\"关闭\"],button[aria-label*=\"收起\"],button[aria-label*=\"關閉\"],button[aria-label*=\"收合\"]')||document.querySelector('[data-test-id=\"side-nav-menu-button\"],button[aria-label=\"Main menu\"],button[aria-label*=\"主菜单\"],button[aria-label*=\"主選單\"]');if(x){x.click();return true;}}}return false;})()", value -> {
            if ("true".equals(value)) return;
            if (chatWebView != null && chatWebView.canGoBack() && !"about:blank".equals(chatWebView.getUrl())) {
                chatWebView.goBack();
            } else if (hasLoadedOnce) {
                leavingToBackground = true;
                armBackgroundMonitorIfNeeded();
                moveTaskToBack(true);
            } else {
                finish();
            }
        });
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            switch (keyCode) {
                case KeyEvent.KEYCODE_BACK:
                    handleBack();
                    return true;
            }
        }
        return super.onKeyDown(keyCode, event);
    }

    private String readAsset(String name) {
        return GeminiApp.getAsset(this, name);
    }

    private boolean ensureLegacyStoragePermission(Runnable retryAction) {
        if (downloadHelper != null && downloadHelper.getDownloadMode() != DOWNLOAD_MODE_IN_APP) {
            return true;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && Build.VERSION.SDK_INT < Build.VERSION_CODES.Q
                && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            pendingStorageAction = retryAction;
            requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, STORAGE_PERMISSION_REQUEST_CODE);
            return false;
        }
        return true;
    }

    private void downloadBlob(WebView sourceView, String url, String filename, String mimetype) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            Log.w(TAG, "[downloadBlob] WEB_MESSAGE_LISTENER not supported");
            if (downloadHelper != null) downloadHelper.downloadFailed(new IOException("WebView too old, update it"));
            return;
        }
        if (!ensureLegacyStoragePermission(() -> downloadBlob(activeWebView(), url, filename, mimetype))) {
            return;
        }
        boolean isPrimaryOriginBlob = url.startsWith("blob:" + GEMINI_ORIGIN + "/")
                || url.startsWith("blob:" + ANTIGRAVITY_ORIGIN + "/");
        if (!isPrimaryOriginBlob) {
            askFrame(url, filename, mimetype);
            return;
        }
        Log.d(TAG, "[downloadBlob] " + url);
        String js = "(function(){" +
                "var post=function(m){" + DOWNLOAD_JS_OBJECT + ".postMessage(JSON.stringify(m));};" +
                "fetch(" + JSONObject.quote(url) + ")" +
                ".then(function(r){return r.blob();})" +
                ".then(function(b){" +
                "var fr=new FileReader();" +
                "fr.onload=function(){post({name:" + JSONObject.quote(filename == null ? "" : filename) +
                ",type:b.type||" + JSONObject.quote(mimetype == null ? "" : mimetype) + ",data:fr.result});};" +
                "fr.onerror=function(){post({error:String(fr.error)});};" +
                "fr.readAsDataURL(b);})" +
                ".catch(function(e){post({error:String(e)});});" +
                "})();";
        WebView target = sourceView != null ? sourceView : activeWebView();
        if (target != null) target.evaluateJavascript(js, null);
    }

    private void onFrameMessage(WebView view, String data, Uri sourceOrigin, androidx.webkit.JavaScriptReplyProxy replyProxy) {
        if (data == null || view == null) return;
        String page = view.getUrl();
        if (page == null || (!page.equals(GEMINI_ORIGIN) && !page.startsWith(GEMINI_ORIGIN + "/")
                && !page.equals(ANTIGRAVITY_ORIGIN) && !page.startsWith(ANTIGRAVITY_ORIGIN + "/"))) return;
        if (data.startsWith("{\"hello\"")) {
            frameProxies.put(originKey(String.valueOf(sourceOrigin)), replyProxy);
            return;
        }
        if (downloadHelper != null) downloadHelper.onBlobReceived(data);
    }

    private static String originKey(String origin) {
        return origin.endsWith("/") ? origin.substring(0, origin.length() - 1) : origin;
    }

    private static String blobOrigin(String url) {
        String rest = url.substring(5);
        int scheme = rest.indexOf("//");
        int slash = rest.indexOf('/', scheme >= 0 ? scheme + 2 : 0);
        return originKey(slash < 0 ? rest : rest.substring(0, slash));
    }

    private void askFrame(String url, String filename, String mimetype) {
        String origin = blobOrigin(url);
        androidx.webkit.JavaScriptReplyProxy proxy = frameProxies.get(origin);
        if (proxy == null) {
            Log.w(TAG, "[askFrame] no frame for " + url);
            if (downloadHelper != null) {
                downloadHelper.downloadFailed(new IOException("blob from " + origin + ", frame not reachable"));
            }
            return;
        }
        Log.d(TAG, "[askFrame] " + url);
        try {
            proxy.postMessage("{\"get\":" + JSONObject.quote(url)
                    + ",\"name\":" + JSONObject.quote(filename == null ? "" : filename)
                    + ",\"type\":" + JSONObject.quote(mimetype == null ? "" : mimetype) + "}");
        } catch (RuntimeException e) {
            if (downloadHelper != null) downloadHelper.downloadFailed(e);
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent intent) {
        super.onActivityResult(requestCode, resultCode, intent);
        if (requestCode == FILE_CHOOSER_REQUEST_CODE) {
            finishUpload(pickedUris(resultCode, intent));
        } else if (requestCode == CAPTURE_REQUEST_CODE) {
            File file = captureFile;
            Uri uri = captureUri;
            captureFile = null;
            captureUri = null;
            Uri[] result = null;
            if (resultCode == RESULT_OK) {
                if (file != null && file.length() > 0) result = new Uri[]{uri};
                else if (file == null && intent != null && intent.getData() != null) result = new Uri[]{intent.getData()};
            }
            if (result == null && file != null) file.delete();
            finishUpload(result);
        } else if (requestCode == SAVE_AS_REQUEST_CODE) {
            if (downloadHelper != null) downloadHelper.handleSaveAsResult(resultCode, intent);
        }
    }

    private void finishUpload(Uri[] result) {
        ValueCallback<Uri[]> callback = mUploadMessage;
        mUploadMessage = null;
        if (callback != null) callback.onReceiveValue(result);
    }

    private static Uri[] pickedUris(int resultCode, Intent intent) {
        if (resultCode != RESULT_OK || intent == null) return null;
        ArrayList<Uri> uris = new ArrayList<>();
        ClipData clip = intent.getClipData();
        if (clip != null) {
            for (int i = 0; i < clip.getItemCount(); i++) {
                Uri uri = clip.getItemAt(i).getUri();
                if (uri != null && !uris.contains(uri)) uris.add(uri);
            }
        }
        Uri single = intent.getData();
        if (single != null && !uris.contains(single)) uris.add(single);
        return uris.isEmpty() ? null : uris.toArray(new Uri[0]);
    }

    private static Intent pickerIntent(WebChromeClient.FileChooserParams params) {
        java.util.LinkedHashSet<String> types = new java.util.LinkedHashSet<>();
        boolean any = false;
        String[] accept = params.getAcceptTypes();
        if (accept != null) {
            for (String raw : accept) {
                if (raw == null) continue;
                for (String part : raw.split(",")) {
                    String type = part.trim().toLowerCase(Locale.US);
                    if (type.isEmpty()) continue;
                    if (type.startsWith(".")) type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(type.substring(1));
                    if (type == null || type.indexOf('/') < 0) any = true;
                    else types.add(type);
                }
            }
        }
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        if (any || types.isEmpty()) {
            intent.setType("*/*");
        } else if (types.size() == 1) {
            intent.setType(types.iterator().next());
        } else {
            intent.setType("*/*");
            intent.putExtra(Intent.EXTRA_MIME_TYPES, types.toArray(new String[0]));
        }
        if (params.getMode() == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE) {
            intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        }
        return intent;
    }

    private static String captureKind(String[] accept) {
        boolean image = false, video = false, audio = false;
        if (accept != null) {
            for (String raw : accept) {
                String type = raw == null ? "" : raw.trim().toLowerCase(Locale.US);
                if (type.startsWith("image/")) image = true;
                else if (type.startsWith("video/")) video = true;
                else if (type.startsWith("audio/")) audio = true;
            }
        }
        if (video && !image) return "video";
        if (audio && !image && !video) return "audio";
        return "image";
    }

    private boolean startCapture(String[] accept) {
        String kind = captureKind(accept);
        try {
            Intent intent;
            if ("audio".equals(kind)) {
                intent = new Intent(MediaStore.Audio.Media.RECORD_SOUND_ACTION);
            } else {
                boolean video = "video".equals(kind);
                File dir = new File(getCacheDir(), "captures");
                if (!dir.isDirectory() && !dir.mkdirs()) return false;
                File[] old = dir.listFiles();
                long limit = System.currentTimeMillis() - 24L * 60 * 60 * 1000;
                if (old != null) {
                    for (File f : old) {
                        if (f.lastModified() < limit) f.delete();
                    }
                }
                String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
                captureFile = new File(dir, (video ? "VID_" : "IMG_") + stamp + (video ? ".mp4" : ".jpg"));
                captureUri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", captureFile);
                intent = new Intent(video ? MediaStore.ACTION_VIDEO_CAPTURE : MediaStore.ACTION_IMAGE_CAPTURE);
                intent.putExtra(MediaStore.EXTRA_OUTPUT, captureUri);
                intent.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
                intent.setClipData(ClipData.newRawUri("", captureUri));
            }
            startActivityForResult(intent, CAPTURE_REQUEST_CODE);
            return true;
        } catch (RuntimeException e) {
            Log.w(TAG, "[startCapture] " + kind, e);
            captureFile = null;
            captureUri = null;
            return false;
        }
    }

    @Override
    public void onCreateContextMenu(ContextMenu menu, View v, ContextMenu.ContextMenuInfo menuInfo) {
        super.onCreateContextMenu(menu, v, menuInfo);
        WebView target = (v instanceof WebView) ? (WebView) v : activeWebView();
        if (target == null) return;
        WebView.HitTestResult result = target.getHitTestResult();
        int type = result.getType();
        if (result.getExtra() != null && (type == IMAGE_TYPE || type == SRC_IMAGE_ANCHOR_TYPE)) {
            showImageActionDialog(target, result.getExtra());
        }
    }

    private void showImageActionDialog(WebView target, String url) {
        if (url == null || url.isEmpty() || isFinishing() || isDestroyed()) return;
        dismissActiveDialog();
        boolean isHttp = OrbitLinkPolicy.isHttpOrHttps(url);
        CharSequence[] items = isHttp
                ? new CharSequence[]{
                        getString(R.string.img_menu_save),
                        getString(R.string.img_menu_share),
                        getString(R.string.img_menu_copy_url)
                }
                : new CharSequence[]{
                        getString(R.string.img_menu_save),
                        getString(R.string.img_menu_share)
                };
        AlertDialog dlg = new AlertDialog.Builder(this)
                .setItems(items, (dialog, which) -> {
                    if (which == 0) {
                        saveImageFromUrl(target, url);
                    } else if (which == 1) {
                        shareImageFromUrl(target, url);
                    } else if (which == 2 && isHttp) {
                        copyTextToClipboard(url, true);
                    }
                })
                .create();
        dlg.setOnDismissListener(d -> {
            if (activeDialog == d) activeDialog = null;
        });
        activeDialog = dlg;
        dlg.show();
    }

    private void saveImageFromUrl(WebView target, String url) {
        if (url.startsWith("data:")) {
            if (!ensureLegacyStoragePermission(() -> {
                if (downloadHelper != null) downloadHelper.downloadDataUrl(url, null, null, false);
            })) return;
            if (downloadHelper != null) downloadHelper.downloadDataUrl(url, null, null, false);
            return;
        }
        if (url.startsWith("blob:")) {
            downloadBlob(target, url, null, null);
            return;
        }
        final String filename = URLUtil.guessFileName(url, null, "image/jpeg");
        final String ua = target.getSettings().getUserAgentString();
        final String referer = target.getUrl();
        if (!ensureLegacyStoragePermission(() -> {
            if (downloadHelper != null) downloadHelper.handleHttpDownload(url, ua, filename, "image/jpeg", referer);
        })) return;
        if (downloadHelper != null) {
            downloadHelper.handleHttpDownload(url, ua, filename, "image/jpeg", referer);
        }
    }

    private void shareImageFromUrl(WebView target, String url) {
        if (url.startsWith("data:")) {
            if (downloadHelper != null) downloadHelper.downloadDataUrl(url, null, null, true);
            return;
        }
        if (url.startsWith("blob:")) {
            if (downloadHelper != null) downloadHelper.armNextBlobShare();
            downloadBlob(target, url, null, null);
            return;
        }
        String filename = URLUtil.guessFileName(url, null, "image/jpeg");
        String ua = target.getSettings().getUserAgentString();
        if (downloadHelper != null) {
            downloadHelper.shareHttpImage(url, ua, filename, "image/jpeg", target.getUrl());
        }
    }

    private String modUserAgent(WebSettings settings) {
        String ua = settings != null ? settings.getUserAgentString() : null;
        if (ua == null || ua.isEmpty()) ua = WebSettings.getDefaultUserAgent(context);
        return ua.replace("; wv", "").replaceAll("Version/[\\d.]+\\s", "");
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        boolean granted = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
        if (requestCode == 123) {
            if (pendingPermissionRequest != null) {
                if (granted) pendingPermissionRequest.grant(pendingPermissionRequest.getResources());
                else pendingPermissionRequest.deny();
                pendingPermissionRequest = null;
            }
            if (!granted) {
                Toast.makeText(context, R.string.mic_permission_denied, Toast.LENGTH_SHORT).show();
            }
        }
        if (requestCode == STORAGE_PERMISSION_REQUEST_CODE) {
            Runnable action = pendingStorageAction;
            pendingStorageAction = null;
            if (granted && action != null) action.run();
            else Toast.makeText(context, R.string.download_failed, Toast.LENGTH_SHORT).show();
        }
        if (requestCode == NOTIF_PERMISSION_REQUEST_CODE) {
            if (granted) {
                bgAlertsEnabled = true;
                getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(KEY_BG_ALERTS, true).apply();
                NotificationHelper.ensureChannels(this);
                Toast.makeText(context, R.string.toast_bg_alerts_enabled, Toast.LENGTH_LONG).show();
            } else {
                bgAlertsEnabled = false;
                getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(KEY_BG_ALERTS, false).apply();
                Toast.makeText(context, R.string.notif_permission_denied, Toast.LENGTH_SHORT).show();
            }
        }
    }
}
