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

import android.Manifest;
import android.annotation.TargetApi;
import android.app.Activity;
import android.app.DownloadManager;
import android.content.ClipData;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaScannerConnection;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Base64;
import android.util.Log;
import android.util.TypedValue;
import android.view.ActionMode;
import android.view.ContextMenu;
import android.view.KeyEvent;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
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
import androidx.webkit.URLUtilCompat;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.Locale;

public class MainActivity extends Activity {

    private static final String TAG = "geminiAssist";
    private static final String GEMINI_ORIGIN = "https://gemini.google.com";
    private static final String GEMINI_ROOT_URL = "https://gemini.google.com/";
    private static final String GEMINI_APP_URL = "https://gemini.google.com/app";
    private static final String ACTION_RELOAD = "com.blaze.geminiftl.pro.ACTION_RELOAD";
    private static final int MENU_ID_ASK_GEMINI = 0x474C5001;
    private static final String THEME_JS_OBJECT = "geminiLiteTheme";
    private static final String DOWNLOAD_JS_OBJECT = "geminiAssistDownload";
    // Minimal floating entry only injected in optional -Pdiagnostics=true builds
    private static final String DIAG_BTN_JS = "(function(){if(window.top!==window||window.__glpDiagBtn||!window.ftlDiag)return;window.__glpDiagBtn=true;"
            + "function add(){if(!document.body)return;var b=document.createElement('button');b.type='button';b.textContent='Diag';"
            + "b.style.cssText='position:fixed;right:10px;top:72px;z-index:2147483647;padding:6px 10px;border-radius:16px;border:1px solid rgba(128,128,128,.35);background:rgba(32,33,36,.82);color:#fff;font:12px system-ui,sans-serif;opacity:.65';"
            + "b.onclick=function(){try{window.ftlDiag.postMessage('open');}catch(e){}};document.body.appendChild(b);}"
            + "if(document.readyState==='loading')document.addEventListener('DOMContentLoaded',add);else add();})();";

    // A generated file can be made by a frame on another origin. Any frame may load the script and post, but the
    // script only acts inside the Gemini page and onFrameMessage() checks the page again.
    private static final java.util.Set<String> FRAME_ORIGINS = Collections.singleton("*");
    private final java.util.Map<String, androidx.webkit.JavaScriptReplyProxy> frameProxies = new java.util.HashMap<>();

    private final Context context = this;
    private FrameLayout rootContainer;
    private WebView chatWebView = null;
    private WebSettings chatWebSettings = null;
    private CookieManager chatCookieManager = null;

    // Native cold-start skeleton, thin progress bar, and VPN/error overlays
    private ProgressBar loadingProgress;
    private View splashOverlay;
    private TextView splashTitle;
    private TextView splashSubtitle;
    private View splashPromptBar;
    private View statusOverlay;
    private TextView statusTitle;
    private TextView statusMessage;
    private Button statusPrimaryBtn;
    private Button statusSecondaryBtn;

    private boolean focusPromptPending = false;
    private boolean isForeground = false;
    private boolean hasLoadedOnce = false;
    private boolean waitingForVpn = false;
    private boolean bypassVpnCheck = false;
    private boolean mainFrameError = false;
    private boolean splashVisible = false;
    private String lastRequestedUrl = null;
    private String failedUrl = null;
    private String pendingRecoveryUrl = null;
    private String pendingQuoteText = null;

    // VPN transport monitoring (zero privacy data; checks only Android standard TRANSPORT_VPN)
    private volatile boolean vpnConnected = false;
    private ConnectivityManager.NetworkCallback vpnCallback;
    private boolean vpnCallbackRegistered = false;
    private Object backInvokedCallback;

    // System bar color sync (throttled for 120Hz displays to avoid GPU readback jank)
    private final android.os.Handler barHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable barSampler = this::sampleBars;
    private final Runnable barStartDebounce = this::scheduleBarSample;
    private final Runnable splashTimeout = this::dismissSplash;
    private final Runnable progressTimeout = () -> {
        if (loadingProgress != null) loadingProgress.setVisibility(View.GONE);
    };
    private final Runnable vpnLostBgExit = () -> {
        if (!isForeground && !isVpnNow() && !bypassVpnCheck) {
            finish();
        }
    };
    private android.graphics.Bitmap barPixel;
    private boolean barSampling = false;
    private int pageColor = 0xFFFAF9F9;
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
    private File captureFile;
    private Uri captureUri;
    private static final int STORAGE_PERMISSION_REQUEST_CODE = 101;

    private android.webkit.PermissionRequest pendingPermissionRequest;
    private String[] pendingBlobDownload;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            setTheme(android.R.style.Theme_DeviceDefault_DayNight);
        }
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        rootContainer = findViewById(R.id.rootContainer);
        chatWebView = findViewById(R.id.chatWebView);
        loadingProgress = findViewById(R.id.loadingProgress);
        splashOverlay = findViewById(R.id.splashOverlay);
        splashTitle = findViewById(R.id.splashTitle);
        splashSubtitle = findViewById(R.id.splashSubtitle);
        splashPromptBar = findViewById(R.id.splashPromptBar);
        statusOverlay = findViewById(R.id.statusOverlay);
        statusTitle = findViewById(R.id.statusTitle);
        statusMessage = findViewById(R.id.statusMessage);
        statusPrimaryBtn = findViewById(R.id.statusPrimaryBtn);
        statusSecondaryBtn = findViewById(R.id.statusSecondaryBtn);

        Diagnostics.init(getApplicationContext());
        TrackerBlocker.removeOldAssetCache(getApplicationContext());
        pageColor = savedBarColor();
        applySystemBars(pageColor, navFor(pageColor));
        applyOverlayTheme(pageColor);

        chatCookieManager = CookieManager.getInstance();
        chatCookieManager.setAcceptCookie(true);

        configureWebView(chatWebView);
        registerVpnMonitor();

        // Android 13+ / 15 predictive back gesture support (HyperOS 2 edge-swipe back)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            android.window.OnBackInvokedCallback cb = this::handleBack;
            backInvokedCallback = cb;
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, cb);
        }

        focusPromptPending = isAssistIntent(getIntent());
        String incomingQuote = extractIncomingText(getIntent());
        if (incomingQuote != null) pendingQuoteText = incomingQuote;
        if (isVpnNow()) {
            startInitialLoad();
        } else {
            waitingForVpn = true;
            showVpnOverlay();
        }
    }

    private void configureWebView(WebView wv) {
        wv.setBackgroundColor(pageColor);
        registerForContextMenu(wv);
        chatCookieManager.setAcceptThirdPartyCookies(wv, false);

        // Keep WebView renderer bound to process lifecycle on Android 8+ (faster warm resume on 12-16GB devices)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            wv.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_BOUND, false);
        }

        wv.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                if (loadingProgress != null && !waitingForVpn) {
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
                if (splashVisible) {
                    String currentUrl = view != null ? view.getUrl() : null;
                    // Never cover Google sign-in / OAuth / 2FA pages
                    if (currentUrl != null && !isGeminiUrl(currentUrl)) {
                        dismissSplash();
                    } else if (newProgress >= 85) {
                        dismissSplash();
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
                Log.d(TAG, "[onShowFileChooser] mode=" + fileChooserParams.getMode() + " capture=" + fileChooserParams.isCaptureEnabled()
                        + " accept=" + java.util.Arrays.toString(fileChooserParams.getAcceptTypes()));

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
                    if (request.getResources().length > 0 && request.getResources()[0].equals(android.webkit.PermissionRequest.RESOURCE_AUDIO_CAPTURE)) {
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
        });

        wv.setWebViewClient(new WebViewClient() {
            @TargetApi(Build.VERSION_CODES.N)
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return request != null && request.getUrl() != null && handleExternalScheme(request.getUrl().toString());
            }

            @SuppressWarnings("deprecation")
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return handleExternalScheme(url);
            }

            @Override
            public android.webkit.WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                return TrackerBlocker.intercept(request);
            }

            @Override
            public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                super.onPageStarted(view, url, favicon);
                mainFrameError = false;
                if (url != null && !url.equals("about:blank")) lastRequestedUrl = url;
                Diagnostics.pageStarted(url);
                if (url != null && !isGeminiUrl(url)) {
                    dismissSplash();
                }
                if (loadingProgress != null && !waitingForVpn) {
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
                barHandler.removeCallbacks(progressTimeout);
                if (loadingProgress != null) loadingProgress.setVisibility(View.GONE);
                dismissSplash();
                if (!mainFrameError) {
                    hasLoadedOnce = true;
                    failedUrl = null;
                    hideStatusOverlay();
                }
                scheduleBarSample();
                if (pendingQuoteText != null && !mainFrameError && isGeminiUrl(url)) {
                    String quote = pendingQuoteText;
                    pendingQuoteText = null;
                    focusPromptPending = false;
                    showQuoteCardOrFallback(quote);
                } else if (focusPromptPending && !mainFrameError) {
                    focusPromptPending = false;
                    focusPrompt();
                }
            }

            @TargetApi(Build.VERSION_CODES.M)
            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (request == null || !request.isForMainFrame()) return;
                String desc = error != null && error.getDescription() != null ? error.getDescription().toString() : "";
                Log.w(TAG, "[onReceivedError] " + (error != null ? error.getErrorCode() : -1) + ": " + desc + " @ " + request.getUrl());
                if (desc.contains("ERR_ABORTED")) return;
                mainFrameError = true;
                failedUrl = request.getUrl() != null ? request.getUrl().toString() : initialUrl();
                dismissSplash();
                barHandler.removeCallbacks(progressTimeout);
                if (loadingProgress != null) loadingProgress.setVisibility(View.GONE);
                if (!isVpnNow() && !bypassVpnCheck) {
                    waitingForVpn = true;
                    showVpnOverlay();
                } else {
                    showErrorOverlay(desc);
                }
            }

            @TargetApi(Build.VERSION_CODES.O)
            @Override
            public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                if (view != chatWebView) return false;
                Log.w(TAG, "[onRenderProcessGone] didCrash=" + (detail != null && detail.didCrash()));
                recoverWebView();
                return true;
            }
        });

        wv.setDownloadListener((url, userAgent, contentDisposition, mimetype, contentLength) -> {
            if (url.startsWith("data:")) {
                downloadDataUrl(url, URLUtilCompat.getFilenameFromContentDisposition(contentDisposition), mimetype);
                return;
            }
            if (url.startsWith("blob:")) {
                downloadBlob(url, URLUtilCompat.getFilenameFromContentDisposition(contentDisposition), mimetype);
                return;
            }
            String filename = URLUtilCompat.getFilenameFromContentDisposition(contentDisposition);
            if (filename == null) filename = URLUtilCompat.guessFileName(url, contentDisposition, mimetype);
            enqueueHttpDownload(url, userAgent, filename);
        });

        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            WebViewCompat.addWebMessageListener(wv, DOWNLOAD_JS_OBJECT, FRAME_ORIGINS,
                    (view, message, sourceOrigin, isMainFrame, replyProxy) ->
                            onFrameMessage(view, message.getData(), sourceOrigin, replyProxy));
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)
                && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(wv, readAsset("download_capture.js"), FRAME_ORIGINS);
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(wv,
                    "(function(){var revoke=URL.revokeObjectURL;" +
                    "URL.revokeObjectURL=function(u){setTimeout(function(){revoke.call(URL,u);},60000);};})();",
                    Collections.singleton(GEMINI_ORIGIN));
        }

        if (Diagnostics.ENABLED && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(wv,
                    "try{performance.setResourceTimingBufferSize(5000);}catch(e){}",
                    Collections.singleton(GEMINI_ORIGIN));
        }
        if (Diagnostics.ENABLED && WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            WebViewCompat.addWebMessageListener(wv, Diagnostics.JS_OBJECT, Collections.singleton(GEMINI_ORIGIN),
                    (view, message, sourceOrigin, isMainFrame, replyProxy) -> {
                        if (isMainFrame) runOnUiThread(() -> Diagnostics.show(this, chatWebView));
                    });
            if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                WebViewCompat.addDocumentStartJavaScript(wv, DIAG_BTN_JS, Collections.singleton(GEMINI_ORIGIN));
            }
        }

        // Silent promo cleaner: hides "Download Gemini app" buttons and top blue promo banner without any floating UI
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(wv, readAsset("clean_promos.js"),
                    Collections.singleton(GEMINI_ORIGIN));
        }

        // Light code blocks with line numbers, collapsed preview and a fullscreen viewer
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(wv, readAsset("code_blocks.js"),
                    Collections.singleton(GEMINI_ORIGIN));
        }

        // System bars follow the page colour, which Gemini switches between light and dark itself
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)
                && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addWebMessageListener(wv, THEME_JS_OBJECT, Collections.singleton(GEMINI_ORIGIN),
                    (view, message, sourceOrigin, isMainFrame, replyProxy) -> onPageColor(message.getData()));
            WebViewCompat.addDocumentStartJavaScript(wv, readAsset("theme_sync.js"),
                    Collections.singleton(GEMINI_ORIGIN));
        }

        chatWebSettings = wv.getSettings();
        chatWebSettings.setUserAgentString(modUserAgent(chatWebSettings));
        chatWebSettings.setJavaScriptEnabled(true);
        chatWebSettings.setJavaScriptCanOpenWindowsAutomatically(true);
        chatWebSettings.setCacheMode(WebSettings.LOAD_DEFAULT);
        chatWebSettings.setDomStorageEnabled(true);
        chatWebSettings.setAllowContentAccess(false);
        chatWebSettings.setAllowFileAccess(false);
        chatWebSettings.setBuiltInZoomControls(false);
        chatWebSettings.setDatabaseEnabled(false);
        chatWebSettings.setDisplayZoomControls(false);
        chatWebSettings.setSaveFormData(false);
        chatWebSettings.setGeolocationEnabled(false);
        chatWebSettings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
    }

    private void recoverWebView() {
        String resumeUrl = lastRequestedUrl != null ? lastRequestedUrl : initialUrl();
        frameProxies.clear();
        if (chatWebView != null) {
            if (rootContainer != null) rootContainer.removeView(chatWebView);
            try {
                chatWebView.destroy();
            } catch (Exception ignored) {
            }
            chatWebView = null;
        }
        if (rootContainer == null || isFinishing()) return;
        WebView fresh = new WebView(this);
        fresh.setId(R.id.chatWebView);
        fresh.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        rootContainer.addView(fresh, 0);
        chatWebView = fresh;
        configureWebView(chatWebView);
        if (!isForeground) {
            pendingRecoveryUrl = resumeUrl;
            chatWebView.onPause();
            return;
        }
        if (isVpnNow() || bypassVpnCheck) {
            hideStatusOverlay();
            showSplash();
            chatWebView.loadUrl(resumeUrl);
        } else {
            waitingForVpn = true;
            showVpnOverlay();
        }
    }

    private String initialUrl() {
        try {
            String cookies = chatCookieManager != null ? chatCookieManager.getCookie(GEMINI_ORIGIN) : null;
            if (cookies != null && (cookies.contains("SID=") || cookies.contains("__Secure-1PSID="))) {
                // Already signed in: jump straight to /app to skip the 302 redirect RTT
                return GEMINI_APP_URL;
            }
        } catch (Exception ignored) {
        }
        return GEMINI_ROOT_URL;
    }

    private static boolean isGeminiUrl(String url) {
        return url != null && url.startsWith(GEMINI_ORIGIN);
    }

    private void startInitialLoad() {
        waitingForVpn = false;
        mainFrameError = false;
        hideStatusOverlay();
        showSplash();
        String target = failedUrl != null ? failedUrl : initialUrl();
        failedUrl = null;
        lastRequestedUrl = target;
        if (chatWebView != null) chatWebView.loadUrl(target);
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

    private void enqueueHttpDownload(String url, String userAgent, String filename) {
        try {
            Uri source = Uri.parse(url);
            Log.d(TAG, "DownloadManager: " + url);
            DownloadManager.Request request = new DownloadManager.Request(source);
            String cookie = CookieManager.getInstance().getCookie(url);
            if (cookie != null) request.addRequestHeader("Cookie", cookie);
            if (userAgent != null && !userAgent.isEmpty()) request.addRequestHeader("User-Agent", userAgent);
            request.addRequestHeader("Accept", "text/html, application/xhtml+xml, *" + "/" + "*");
            request.addRequestHeader("Accept-Language", "en-US,en;q=0.7,he;q=0.3");
            request.addRequestHeader("Referer", url);
            request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, filename);
            DownloadManager dm = (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
            if (dm == null) throw new IOException("DownloadManager unavailable");
            dm.enqueue(request);
            Toast.makeText(this, getString(R.string.download) + "\n" + filename, Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            downloadFailed(e);
        }
    }

    // ---- VPN transport awareness (standard Android ConnectivityManager, zero personal/device info)

    private void registerVpnMonitor() {
        vpnConnected = isVpnActive(null);
        ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
        if (cm == null) return;
        try {
            NetworkRequest req = new NetworkRequest.Builder()
                    .addTransportType(NetworkCapabilities.TRANSPORT_VPN)
                    .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                    .build();
            vpnCallback = new ConnectivityManager.NetworkCallback() {
                @Override
                public void onAvailable(Network network) {
                    vpnConnected = true;
                    bypassVpnCheck = false;
                    barHandler.removeCallbacks(vpnLostBgExit);
                    runOnUiThread(() -> {
                        if (isForeground && waitingForVpn) {
                            startInitialLoad();
                        }
                    });
                }

                @Override
                public void onLost(Network network) {
                    vpnConnected = isVpnActive(network);
                    if (!vpnConnected && !isForeground && !bypassVpnCheck) {
                        barHandler.removeCallbacks(vpnLostBgExit);
                        barHandler.postDelayed(vpnLostBgExit, 15000);
                    }
                }
            };
            cm.registerNetworkCallback(req, vpnCallback);
            vpnCallbackRegistered = true;
        } catch (Exception e) {
            Log.w(TAG, "[registerVpnMonitor]", e);
        }
    }

    private void unregisterVpnMonitor() {
        if (!vpnCallbackRegistered || vpnCallback == null) return;
        vpnCallbackRegistered = false;
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            if (cm != null) cm.unregisterNetworkCallback(vpnCallback);
        } catch (Exception ignored) {
        }
        vpnCallback = null;
    }

    private boolean isVpnActive(Network excluded) {
        ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
        if (cm == null) return false;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                Network active = cm.getActiveNetwork();
                if (active != null && !active.equals(excluded)) {
                    NetworkCapabilities caps = cm.getNetworkCapabilities(active);
                    if (caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return true;
                }
            }
            @SuppressWarnings("deprecation")
            Network[] all = cm.getAllNetworks();
            if (all != null) {
                for (Network net : all) {
                    if (net == null || net.equals(excluded)) continue;
                    NetworkCapabilities caps = cm.getNetworkCapabilities(net);
                    if (caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return true;
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "[isVpnActive]", e);
        }
        return false;
    }

    private boolean isVpnNow() {
        return vpnConnected || isVpnActive(null);
    }

    // ---- Native splash skeleton & status overlays

    private void showSplash() {
        if (splashOverlay == null) return;
        splashVisible = true;
        splashOverlay.animate().cancel();
        splashOverlay.setAlpha(1f);
        splashOverlay.setVisibility(View.VISIBLE);
        barHandler.removeCallbacks(splashTimeout);
        barHandler.postDelayed(splashTimeout, 4500);
    }

    private void dismissSplash() {
        barHandler.removeCallbacks(splashTimeout);
        if (!splashVisible || splashOverlay == null) return;
        splashVisible = false;
        if (splashOverlay.getVisibility() != View.VISIBLE) return;
        splashOverlay.animate()
                .alpha(0f)
                .setDuration(150)
                .withEndAction(() -> {
                    if (!splashVisible && splashOverlay != null) {
                        splashOverlay.setVisibility(View.GONE);
                        splashOverlay.setAlpha(1f);
                    }
                })
                .start();
    }

    private void showVpnOverlay() {
        dismissSplash();
        if (loadingProgress != null) loadingProgress.setVisibility(View.GONE);
        if (statusOverlay == null) return;
        statusTitle.setText(R.string.vpn_title);
        statusMessage.setText(R.string.vpn_message);
        statusPrimaryBtn.setText(R.string.vpn_retry);
        statusPrimaryBtn.setOnClickListener(v -> {
            if (isVpnNow()) {
                startInitialLoad();
            } else {
                Toast.makeText(context, R.string.vpn_still_off, Toast.LENGTH_SHORT).show();
            }
        });
        statusSecondaryBtn.setText(R.string.vpn_continue_anyway);
        statusSecondaryBtn.setVisibility(View.VISIBLE);
        statusSecondaryBtn.setOnClickListener(v -> {
            bypassVpnCheck = true;
            startInitialLoad();
        });
        statusOverlay.setVisibility(View.VISIBLE);
    }

    private void showErrorOverlay(String detail) {
        if (statusOverlay == null) return;
        statusTitle.setText(R.string.net_error_title);
        String base = getString(R.string.net_error_message);
        statusMessage.setText(detail != null && !detail.isEmpty() ? base + "\n(" + detail + ")" : base);
        statusPrimaryBtn.setText(R.string.net_error_retry);
        statusPrimaryBtn.setOnClickListener(v -> {
            if (!isVpnNow() && !bypassVpnCheck) {
                waitingForVpn = true;
                showVpnOverlay();
            } else {
                startInitialLoad();
            }
        });
        statusSecondaryBtn.setVisibility(View.GONE);
        statusOverlay.setVisibility(View.VISIBLE);
    }

    private void hideStatusOverlay() {
        if (statusOverlay != null) statusOverlay.setVisibility(View.GONE);
    }

    private void applyOverlayTheme(int bg) {
        boolean light = isLight(bg);
        int fg = light ? 0xFF1A1C1E : 0xFFE8EAED;
        int muted = light ? 0xFF5F6368 : 0xFF9AA0A6;
        int pillBg = light ? 0xFFE9EEF6 : 0xFF1E1F20;
        int primaryBg = light ? 0xFF1A73E8 : 0xFF8AB4F8;
        int primaryFg = light ? 0xFFFFFFFF : 0xFF0B192C;
        int secondaryBg = light ? 0xFFE8EAED : 0xFF2D2E30;

        if (splashOverlay != null) splashOverlay.setBackgroundColor(bg);
        if (statusOverlay != null) statusOverlay.setBackgroundColor(bg);
        if (splashTitle != null) splashTitle.setTextColor(fg);
        if (splashSubtitle != null) splashSubtitle.setTextColor(muted);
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

    // ---- Activity lifecycle: freeze WebView JS timers in background; resume instantly when returning

    @Override
    protected void onStart() {
        super.onStart();
        isForeground = true;
        barHandler.removeCallbacks(vpnLostBgExit);
        if (chatWebView != null) {
            chatWebView.onResume();
            if (loadingProgress != null && loadingProgress.getVisibility() == View.VISIBLE
                    && (chatWebView.getProgress() >= 96 || mainFrameError)) {
                barHandler.removeCallbacks(progressTimeout);
                loadingProgress.setVisibility(View.GONE);
            }
        }
        if (pendingRecoveryUrl != null) {
            String url = pendingRecoveryUrl;
            pendingRecoveryUrl = null;
            if (isVpnNow() || bypassVpnCheck) {
                hideStatusOverlay();
                showSplash();
                if (chatWebView != null) chatWebView.loadUrl(url);
            } else {
                failedUrl = url;
                waitingForVpn = true;
                showVpnOverlay();
            }
            return;
        }
        if (waitingForVpn && isVpnNow()) {
            startInitialLoad();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        scheduleBarSample();
    }

    @Override
    protected void onPause() {
        if (chatCookieManager != null) chatCookieManager.flush();
        super.onPause();
    }

    @Override
    protected void onStop() {
        isForeground = false;
        barHandler.removeCallbacks(barStartDebounce);
        barHandler.removeCallbacks(barSampler);
        barLoop = false;
        barSampling = false;
        if (chatCookieManager != null) chatCookieManager.flush();
        if (chatWebView != null) {
            // Pause rendering/animations safely in background without calling process-global pauseTimers()
            // (pauseTimers() can stall Angular Zone.js and streaming requests when returning from pickers or app switches)
            chatWebView.onPause();
        }
        if (!isVpnNow() && !bypassVpnCheck) {
            barHandler.removeCallbacks(vpnLostBgExit);
            barHandler.postDelayed(vpnLostBgExit, 15000);
        }
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        barHandler.removeCallbacks(barStartDebounce);
        barHandler.removeCallbacks(barSampler);
        barHandler.removeCallbacks(splashTimeout);
        barHandler.removeCallbacks(progressTimeout);
        barHandler.removeCallbacks(vpnLostBgExit);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && backInvokedCallback != null) {
            try {
                getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(
                        (android.window.OnBackInvokedCallback) backInvokedCallback);
            } catch (Exception ignored) {
            }
            backInvokedCallback = null;
        }
        unregisterVpnMonitor();
        if (chatWebView != null) {
            if (rootContainer != null) rootContainer.removeView(chatWebView);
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
        if (intent != null && ACTION_RELOAD.equals(intent.getAction())) {
            if (!isVpnNow() && !bypassVpnCheck) {
                waitingForVpn = true;
                showVpnOverlay();
            } else {
                hideStatusOverlay();
                String cur = chatWebView != null ? chatWebView.getUrl() : null;
                if (cur != null && cur.startsWith("http")) {
                    chatWebView.stopLoading();
                    chatWebView.loadUrl(cur);
                } else {
                    startInitialLoad();
                }
            }
            return;
        }
        String incomingQuote = extractIncomingText(intent);
        if (incomingQuote != null) {
            if (hasLoadedOnce && !waitingForVpn && chatWebView != null && isGeminiUrl(chatWebView.getUrl())) {
                showQuoteCardOrFallback(incomingQuote);
            } else {
                pendingQuoteText = incomingQuote;
            }
            return;
        }
        if (isAssistIntent(intent) && chatWebView != null) {
            if (hasLoadedOnce && !waitingForVpn) focusPrompt();
            else focusPromptPending = true;
        }
    }

    private static String extractIncomingText(Intent intent) {
        if (intent == null) return null;
        String action = intent.getAction();
        CharSequence raw = null;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && Intent.ACTION_PROCESS_TEXT.equals(action)) {
            raw = intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT);
        } else if (Intent.ACTION_SEND.equals(action) && "text/plain".equals(intent.getType())) {
            raw = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
        }
        if (raw == null) return null;
        String text = raw.toString().trim();
        return text.isEmpty() ? null : text;
    }

    @Override
    public void onActionModeStarted(ActionMode mode) {
        super.onActionModeStarted(mode);
        if (mode == null || mode.getMenu() == null || chatWebView == null) return;
        String currentUrl = chatWebView.getUrl();
        if (!isGeminiUrl(currentUrl)) return;
        Menu menu = mode.getMenu();
        String askLabel = getString(R.string.ask_gemini);
        // Remove duplicate auto-added ACTION_PROCESS_TEXT entry for our own app so it appears once at the front
        for (int i = menu.size() - 1; i >= 0; i--) {
            MenuItem existing = menu.getItem(i);
            if (existing != null && existing.getTitle() != null && askLabel.contentEquals(existing.getTitle())) {
                menu.removeItem(existing.getItemId());
            }
        }
        MenuItem item = menu.add(Menu.NONE, MENU_ID_ASK_GEMINI, Menu.FIRST, askLabel);
        item.setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
        item.setOnMenuItemClickListener(clicked -> {
            quoteCurrentWebSelection(mode);
            return true;
        });
    }

    private void quoteCurrentWebSelection(final ActionMode mode) {
        if (chatWebView == null) {
            mode.finish();
            return;
        }
        // First try to trigger Gemini's OWN native grey quote card while selection is still active
        String js = "(function(){if(window.__glpTryNativeQuote)return JSON.stringify(window.__glpTryNativeQuote());"
                + "var s=window.getSelection();var t=s?s.toString().trim():'';return JSON.stringify({text:t,inEd:false,clickedNative:false,waitForNative:false});})()";
        chatWebView.evaluateJavascript(js, raw -> {
            if (raw == null || "null".equals(raw)) {
                mode.finish();
                return;
            }
            try {
                Object parsed = new org.json.JSONTokener(raw).nextValue();
                JSONObject o = new JSONObject(String.valueOf(parsed));
                String text = o.optString("text", "").trim();
                boolean inEditor = o.optBoolean("inEd", false);
                boolean clickedNative = o.optBoolean("clickedNative", false);
                boolean waitForNative = o.optBoolean("waitForNative", false);

                if (inEditor || text.isEmpty()) {
                    mode.finish();
                    return;
                }
                if (clickedNative) {
                    mode.finish();
                    barHandler.postDelayed(this::focusPrompt, 80);
                    return;
                }
                if (waitForNative && chatWebView != null) {
                    pollNativeQuote(mode, text, 0);
                    return;
                }
                mode.finish();
                barHandler.postDelayed(() -> showQuoteCardOrFallback(text), 60);
            } catch (Exception e) {
                mode.finish();
                Log.w(TAG, "[quoteCurrentWebSelection]", e);
            }
        });
    }

    private void pollNativeQuote(final ActionMode mode, final String text, final int attempt) {
        final int[] delays = {110, 130, 150};
        barHandler.postDelayed(() -> {
            if (chatWebView == null) {
                mode.finish();
                return;
            }
            chatWebView.evaluateJavascript("(function(){return !!(window.__glpClickNativeAskIfPresent&&window.__glpClickNativeAskIfPresent());})()", ok -> {
                if ("true".equals(ok)) {
                    mode.finish();
                    barHandler.postDelayed(this::focusPrompt, 80);
                } else if (attempt + 1 < delays.length) {
                    pollNativeQuote(mode, text, attempt + 1);
                } else {
                    mode.finish();
                    barHandler.postDelayed(() -> showQuoteCardOrFallback(text), 60);
                }
            });
        }, delays[attempt]);
    }

    private void showQuoteCardOrFallback(final String rawText) {
        if (chatWebView == null || rawText == null || rawText.trim().isEmpty()) return;
        chatWebView.requestFocus();
        String js = "(function(t){return !!(window.__glpSetQuoteCard&&window.__glpSetQuoteCard(t));})("
                + JSONObject.quote(rawText.trim()) + ");";
        chatWebView.evaluateJavascript(js, ok -> {
            if (!"true".equals(ok)) {
                injectQuotedText(rawText);
            }
        });
    }

    private static String formatAsQuote(String raw) {
        if (raw == null) return "";
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) return "";
        String[] lines = trimmed.split("\\r?\\n");
        StringBuilder sb = new StringBuilder();
        for (String line : lines) {
            sb.append("> ").append(line).append('\n');
        }
        sb.append('\n');
        return sb.toString();
    }

    private void injectQuotedText(String rawText) {
        if (chatWebView == null) return;
        String quoted = formatAsQuote(rawText);
        if (quoted.isEmpty()) return;
        chatWebView.requestFocus();
        String js = "(function(q){var n=0;function run(){"
                + "if(window.matchMedia('(max-width: 840px)').matches){var bd=document.querySelector('.mat-drawer-backdrop.mat-drawer-shown,.mat-sidenav-backdrop.mat-drawer-shown');if(bd)bd.click();}"
                + "var ed=document.querySelector('rich-textarea .ql-editor,.ql-editor[contenteditable=\"true\"],textarea');"
                + "if(!ed){if(++n<60)setTimeout(run,250);return;}"
                + "try{var s=window.getSelection();if(s&&s.rangeCount)s.removeAllRanges();}catch(e){}"
                + "try{ed.scrollIntoView({block:'nearest'});}catch(e){}"
                + "ed.click();ed.focus();"
                + "if(ed.tagName==='TEXTAREA'){"
                + "var cur=ed.value||'';var pre=cur&&!/\\n$/.test(cur)?'\\n':'';"
                + "ed.value=cur+pre+q;ed.selectionStart=ed.selectionEnd=ed.value.length;"
                + "ed.dispatchEvent(new Event('input',{bubbles:true}));return;}"
                + "try{var r=document.createRange();r.selectNodeContents(ed);r.collapse(false);"
                + "var sel=window.getSelection();sel.removeAllRanges();sel.addRange(r);}catch(e){}"
                + "var cur=(ed.textContent||'').trim();var text=(cur?'\\n':'')+q;var ok=false;"
                + "try{ok=document.execCommand('insertText',false,text);}catch(e){}"
                + "if(!ok){text.split('\\n').forEach(function(l){var p=document.createElement('p');"
                + "if(l)p.textContent=l;else p.appendChild(document.createElement('br'));ed.appendChild(p);});"
                + "ed.dispatchEvent(new InputEvent('input',{bubbles:true,inputType:'insertText',data:text}));}"
                + "try{ed.scrollTop=ed.scrollHeight;}catch(e){}"
                + "}run();})(" + JSONObject.quote(quoted) + ");";
        chatWebView.evaluateJavascript(js, null);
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
        return getSharedPreferences("gemini_lite", MODE_PRIVATE)
                .getInt(night ? "bar_dark" : "bar_light", night ? 0xFF000000 : 0xFFFAF9F9);
    }

    private void onPageColor(String css) {
        int color = parseCssColor(css);
        if (color == 0) return;
        pageColor = color;
        if (chatWebView != null) chatWebView.setBackgroundColor(color);
        getSharedPreferences("gemini_lite", MODE_PRIVATE).edit()
                .putInt(isNight() ? "bar_dark" : "bar_light", color).apply();
        applySystemBars(color, navFor(color));
        applyOverlayTheme(color);
        scheduleBarSample();
    }

    private static int parseCssColor(String css) {
        if (css == null) return 0;
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("rgba?\\(\\s*(\\d+)[,\\s]+(\\d+)[,\\s]+(\\d+)(?:[,/\\s]+([\\d.]+))?\\s*\\)").matcher(css);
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
        if (!isForeground) return;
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
        if (!isForeground || Build.VERSION.SDK_INT < Build.VERSION_CODES.O || chatWebView == null
                || !chatWebView.isShown() || chatWebView.getWidth() < 16 || chatWebView.getHeight() < 16
                || splashVisible || (statusOverlay != null && statusOverlay.getVisibility() == View.VISIBLE)) {
            barLoop = false;
            return;
        }
        if (barSampling) {
            barHandler.postDelayed(barSampler, 90);
            return;
        }
        if (barPixel == null) barPixel = android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888);
        int[] loc = new int[2];
        chatWebView.getLocationInWindow(loc);
        final int x = loc[0] + 6;
        final int topY = loc[1] + 3;
        final int bottomY = loc[1] + chatWebView.getHeight() - 3;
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

    private static final class BarsBackground extends android.graphics.drawable.Drawable {
        private final View root;
        private final int top;
        private final int bottom;
        private final android.graphics.Paint paint = new android.graphics.Paint();

        BarsBackground(View root, int top, int bottom) {
            this.root = root;
            this.top = top;
            this.bottom = bottom;
        }

        @Override
        public void draw(android.graphics.Canvas canvas) {
            Rect b = getBounds();
            int inset = root == null ? 0 : root.getPaddingBottom();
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
        window.setBackgroundDrawable(new BarsBackground(rootContainer, status, nav));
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
        if (action == android.view.MotionEvent.ACTION_UP || action == android.view.MotionEvent.ACTION_CANCEL) {
            barHandler.removeCallbacks(barStartDebounce);
            barHandler.postDelayed(barStartDebounce, 280);
        }
        return super.dispatchTouchEvent(ev);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event.getAction() == KeyEvent.ACTION_UP) scheduleBarSample();
        return super.dispatchKeyEvent(event);
    }

    // Back closes open sidebar/menu/dialog first, then navigates history.
    // On root page: if VPN is active and page is loaded, freeze in background (instant next open);
    // if VPN is off, finish completely so the app never lingers in background without VPN.
    private void handleBack() {
        if (statusOverlay != null && statusOverlay.getVisibility() == View.VISIBLE) {
            if (hasLoadedOnce && isVpnNow() && !mainFrameError) {
                hideStatusOverlay();
            } else {
                finish();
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
            } else if (hasLoadedOnce && isVpnNow()) {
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

    private void downloadBlob(String url, String filename, String mimetype) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            Log.w(TAG, "[downloadBlob] WEB_MESSAGE_LISTENER not supported");
            downloadFailed(new IOException("WebView too old, update it"));
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && Build.VERSION.SDK_INT < Build.VERSION_CODES.Q
                && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            pendingBlobDownload = new String[]{url, filename, mimetype};
            requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, STORAGE_PERMISSION_REQUEST_CODE);
            return;
        }
        if (!url.startsWith("blob:" + GEMINI_ORIGIN + "/")) {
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
        if (chatWebView != null) chatWebView.evaluateJavascript(js, null);
    }

    private void onFrameMessage(WebView view, String data, Uri sourceOrigin, androidx.webkit.JavaScriptReplyProxy replyProxy) {
        if (data == null || view == null) return;
        String page = view.getUrl();
        if (page == null || !page.startsWith(GEMINI_ORIGIN + "/")) return;
        if (data.startsWith("{\"hello\"")) {
            frameProxies.put(originKey(String.valueOf(sourceOrigin)), replyProxy);
            return;
        }
        onBlobReceived(data);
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
            downloadFailed(new IOException("blob from " + origin + ", frame not reachable"));
            return;
        }
        Log.d(TAG, "[askFrame] " + url);
        try {
            proxy.postMessage("{\"get\":" + JSONObject.quote(url)
                    + ",\"name\":" + JSONObject.quote(filename == null ? "" : filename)
                    + ",\"type\":" + JSONObject.quote(mimetype == null ? "" : mimetype) + "}");
        } catch (RuntimeException e) {
            downloadFailed(e);
        }
    }

    private void onBlobReceived(String json) {
        new Thread(() -> {
            try {
                JSONObject blob = new JSONObject(json);
                if (blob.has("error")) throw new IOException(blob.getString("error"));
                String data = blob.getString("data");
                byte[] bytes = Base64.decode(data.substring(data.indexOf(',') + 1), Base64.DEFAULT);
                String type = blob.optString("type");
                if (type.isEmpty() && data.startsWith("data:")) type = data.substring(5, Math.max(5, data.indexOf(';')));
                saveDownload(bytes, blob.optString("name"), type);
            } catch (Exception e) {
                downloadFailed(e);
            }
        }).start();
    }

    private void downloadDataUrl(String url, String filename, String mimetype) {
        new Thread(() -> {
            try {
                int comma = url.indexOf(',');
                if (comma < 0) throw new IOException("bad data link");
                String head = url.substring(5, comma);
                String body = Uri.decode(url.substring(comma + 1));
                byte[] bytes = head.toLowerCase(Locale.US).contains(";base64")
                        ? Base64.decode(body, Base64.DEFAULT)
                        : body.getBytes("UTF-8");
                String type = mimetype == null || mimetype.isEmpty() ? head.split(";")[0] : mimetype;
                saveDownload(bytes, filename, type);
            } catch (Exception e) {
                downloadFailed(e);
            }
        }).start();
    }

    private static String cleanMime(String mimetype) {
        if (mimetype == null) return "";
        int semi = mimetype.indexOf(';');
        return (semi >= 0 ? mimetype.substring(0, semi) : mimetype).trim().toLowerCase(Locale.US);
    }

    private void saveDownload(byte[] bytes, String name, String mimetype) throws IOException {
        String mime = cleanMime(mimetype);
        String filename = blobFilename(name == null ? "" : name, mime);
        String saved;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                saved = saveToMediaStore(bytes, filename, mime);
            } catch (IOException | RuntimeException e) {
                Log.w(TAG, "[saveDownload] retrying without MIME type", e);
                saved = saveToMediaStore(bytes, filename, "");
            }
        } else {
            saved = saveToDownloadsDir(bytes, filename, mime);
        }
        final String shown = saved;
        runOnUiThread(() -> Toast.makeText(context, getString(R.string.download_saved) + "\n" + shown, Toast.LENGTH_SHORT).show());
    }

    private void downloadFailed(Throwable e) {
        Log.e(TAG, "[download] failed", e);
        String reason = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
        if (reason.length() > 90) reason = reason.substring(0, 90);
        final String text = getString(R.string.download_failed) + ": " + reason;
        runOnUiThread(() -> Toast.makeText(context, text, Toast.LENGTH_LONG).show());
    }

    private static String blobFilename(String name, String mimetype) {
        name = name.replaceAll("[/\\\\:]", "_");
        if (name.isEmpty() || name.startsWith(".")) {
            name = "Gemini_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
        }
        String extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(mimetype);
        if (extension == null && "image/svg+xml".equals(mimetype)) extension = "svg";
        if (extension != null && !name.contains(".")) name += "." + extension;
        return name;
    }

    @TargetApi(Build.VERSION_CODES.Q)
    private String saveToMediaStore(byte[] bytes, String filename, String mimetype) throws IOException {
        ContentResolver resolver = getContentResolver();
        ContentValues values = new ContentValues();
        values.put(MediaStore.Downloads.DISPLAY_NAME, filename);
        if (!mimetype.isEmpty()) values.put(MediaStore.Downloads.MIME_TYPE, mimetype);
        values.put(MediaStore.Downloads.IS_PENDING, 1);
        Uri item = resolver.insert(MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values);
        if (item == null) throw new IOException("MediaStore insert failed for " + filename);
        try (OutputStream out = resolver.openOutputStream(item)) {
            if (out == null) throw new IOException("Cannot open " + item);
            out.write(bytes);
        } catch (IOException e) {
            resolver.delete(item, null, null);
            throw e;
        }
        values.clear();
        values.put(MediaStore.Downloads.IS_PENDING, 0);
        resolver.update(item, values, null, null);
        return filename;
    }

    private String saveToDownloadsDir(byte[] bytes, String filename, String mimetype) throws IOException {
        File dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Cannot create " + dir);
        int dot = filename.lastIndexOf('.');
        String base = dot > 0 ? filename.substring(0, dot) : filename;
        String extension = dot > 0 ? filename.substring(dot) : "";
        File file = new File(dir, filename);
        for (int i = 1; file.exists(); i++) file = new File(dir, base + " (" + i + ")" + extension);
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(bytes);
        }
        MediaScannerConnection.scanFile(context, new String[]{file.getAbsolutePath()},
                mimetype.isEmpty() ? null : new String[]{mimetype}, null);
        return file.getName();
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
        if (chatWebView == null) return;
        WebView.HitTestResult result = chatWebView.getHitTestResult();
        if (result.getExtra() != null && result.getType() == IMAGE_TYPE) {
            String url = result.getExtra();
            if (url.startsWith("blob:")) {
                downloadBlob(url, null, null);
                return;
            }
            String filename = URLUtil.guessFileName(url, null, "image/jpeg");
            String ua = chatWebSettings != null ? chatWebSettings.getUserAgentString() : null;
            enqueueHttpDownload(url, ua, filename);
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
            String[] download = pendingBlobDownload;
            pendingBlobDownload = null;
            if (granted && download != null) downloadBlob(download[0], download[1], download[2]);
            else Toast.makeText(context, R.string.download_failed, Toast.LENGTH_SHORT).show();
        }
    }
}
