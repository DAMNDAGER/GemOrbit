package com.blaze.geminiftl;

import android.annotation.TargetApi;
import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkInfo;
import android.net.NetworkRequest;
import android.net.Uri;
import android.os.Build;
import android.util.Log;
import android.webkit.ServiceWorkerClient;
import android.webkit.ServiceWorkerController;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;

import java.io.ByteArrayInputStream;
import java.util.Collections;
import java.util.concurrent.CopyOnWriteArraySet;

/**
 * Thread-safe, process-wide Zero-Leak VPN Kill-Switch guard bound strictly to THIS app's
 * active default route (ConnectivityManager.getActiveNetwork() + registerDefaultNetworkCallback).
 *
 * Unlike getAllNetworks(), this accurately detects split-tunnel / per-app proxy exclusions where
 * a system VPN exists on the device but GemOrbit's own UID traffic is routed directly.
 */
final class VpnGuard {

    private static final String TAG = "GemOrbitVpnGuard";

    interface Listener {
        void onVpnStateChanged(boolean active);
    }

    private static final Object INIT_LOCK = new Object();
    private static final CopyOnWriteArraySet<Listener> LISTENERS = new CopyOnWriteArraySet<>();

    private static volatile boolean isVpnActive = false;
    private static volatile boolean initialized = false;
    private static volatile boolean swGuardInstalled = false;
    private static volatile boolean webViewTimersPaused = false;
    private static Context appContext;
    private static ConnectivityManager.NetworkCallback defaultCallback;

    private VpnGuard() {}

    static boolean isVpnActive() {
        return isVpnActive;
    }

    static boolean areWebViewTimersPaused() {
        return webViewTimersPaused;
    }

    static synchronized void pauseWebViewTimers(WebView host) {
        if (host != null && !webViewTimersPaused) {
            try {
                host.pauseTimers();
                webViewTimersPaused = true;
            } catch (Exception e) {
                Log.w(TAG, "[pauseWebViewTimers]", e);
            }
        }
    }

    static synchronized void resumeWebViewTimersIfPaused(WebView host) {
        if (host != null && webViewTimersPaused) {
            try {
                host.resumeTimers();
                webViewTimersPaused = false;
            } catch (Exception e) {
                Log.w(TAG, "[resumeWebViewTimersIfPaused]", e);
            }
        }
    }

    static void addListener(Listener listener) {
        if (listener != null) LISTENERS.add(listener);
    }

    static void removeListener(Listener listener) {
        if (listener != null) LISTENERS.remove(listener);
    }

    /**
     * Initializes the app-default-route VPN monitor once per process and performs an immediate
     * synchronous state check before any WebView or network call runs.
     */
    static boolean init(Context context) {
        if (context == null) return false;
        Context ctx = context.getApplicationContext();
        if (ctx == null) ctx = context;
        synchronized (INIT_LOCK) {
            appContext = ctx;
            if (!initialized) {
                initialized = true;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    registerCallbackApi23(ctx);
                }
            }
        }
        return refreshSync(ctx);
    }

    /**
     * Synchronously inspects THIS app's active default network and updates isVpnActive.
     * Call on cold start, onStart(), onResume(), and before any lazy WebView loadUrl().
     */
    static boolean refreshSync(Context context) {
        Context ctx = context != null
                ? (context.getApplicationContext() != null ? context.getApplicationContext() : context)
                : appContext;
        boolean active = queryAppDefaultVpn(ctx);
        updateState(active);
        return active;
    }

    /**
     * Mounts the process-wide ServiceWorkerController interceptor (API 24+) so background
     * Service Workers can never bypass WebViewClient and leak direct HTTP/HTTPS packets.
     */
    static void installServiceWorkerGuard() {
        if (swGuardInstalled || Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return;
        synchronized (INIT_LOCK) {
            if (swGuardInstalled) return;
            installServiceWorkerGuardApi24();
        }
    }

    @TargetApi(Build.VERSION_CODES.N)
    private static void installServiceWorkerGuardApi24() {
        try {
            ServiceWorkerController controller = ServiceWorkerController.getInstance();
            controller.setServiceWorkerClient(new VpnServiceWorkerClient());
            swGuardInstalled = true;
        } catch (Throwable t) {
            Log.w(TAG, "[installServiceWorkerGuard] unavailable", t);
        }
    }

    @TargetApi(Build.VERSION_CODES.N)
    private static final class VpnServiceWorkerClient extends ServiceWorkerClient {
        @Override
        public WebResourceResponse shouldInterceptRequest(WebResourceRequest request) {
            WebResourceResponse blocked = blockIfNoVpn(request);
            if (blocked != null) return blocked;
            return TrackerBlocker.intercept(request);
        }
    }

    /**
     * First-line hard network guard for all WebViewClient & ServiceWorkerClient interceptors.
     * Blocks all http/https requests with empty 403 while !isVpnActive; allows local schemes
     * (about:, data:, blob:, file:) so UI teardown and local scripts never break.
     */
    static WebResourceResponse blockIfNoVpn(WebResourceRequest request) {
        if (isVpnActive || request == null) return null;
        Uri uri = request.getUrl();
        if (uri == null) return null;
        String scheme = uri.getScheme();
        if ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme)) {
            return new WebResourceResponse(
                    "text/plain",
                    "utf-8",
                    403,
                    "VPN Required",
                    Collections.emptyMap(),
                    new ByteArrayInputStream(new byte[0])
            );
        }
        return null;
    }

    private static boolean queryAppDefaultVpn(Context context) {
        if (context == null) return false;
        try {
            ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return false;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                return queryAppDefaultVpnApi23(cm);
            } else {
                @SuppressWarnings("deprecation")
                NetworkInfo info = cm.getActiveNetworkInfo();
                @SuppressWarnings("deprecation")
                boolean vpn = info != null && info.isConnected() && info.getType() == ConnectivityManager.TYPE_VPN;
                return vpn;
            }
        } catch (Exception e) {
            Log.w(TAG, "[queryAppDefaultVpn]", e);
            return false;
        }
    }

    @TargetApi(Build.VERSION_CODES.M)
    private static boolean queryAppDefaultVpnApi23(ConnectivityManager cm) {
        Network activeNet = cm.getActiveNetwork();
        if (activeNet == null) return false;
        NetworkCapabilities caps = cm.getNetworkCapabilities(activeNet);
        return caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN);
    }

    @TargetApi(Build.VERSION_CODES.M)
    private static void registerCallbackApi23(Context ctx) {
        try {
            final ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return;
            defaultCallback = new ConnectivityManager.NetworkCallback() {
                @Override
                public void onAvailable(Network network) {
                    boolean active = false;
                    try {
                        NetworkCapabilities caps = cm.getNetworkCapabilities(network);
                        active = caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN);
                    } catch (Exception ignored) {
                    }
                    if (!active) {
                        active = queryAppDefaultVpn(ctx);
                    }
                    updateState(active);
                }

                @Override
                public void onCapabilitiesChanged(Network network, NetworkCapabilities caps) {
                    boolean active = caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN);
                    updateState(active);
                }

                @Override
                public void onLost(Network network) {
                    // Fail-closed immediately at 0ms. Only re-enable if getActiveNetwork() already points
                    // to a DIFFERENT live VPN handle (never re-trust the lost network handle itself).
                    updateState(false);
                    try {
                        Network active = cm.getActiveNetwork();
                        if (active != null && !active.equals(network)) {
                            NetworkCapabilities caps = cm.getNetworkCapabilities(active);
                            if (caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
                                updateState(true);
                            }
                        }
                    } catch (Exception ignored) {
                    }
                }
            };

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                registerDefaultCallbackApi24(cm, defaultCallback);
            } else {
                NetworkRequest req = new NetworkRequest.Builder()
                        .addTransportType(NetworkCapabilities.TRANSPORT_VPN)
                        .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                        .build();
                cm.registerNetworkCallback(req, defaultCallback);
            }
        } catch (Exception e) {
            Log.w(TAG, "[registerCallbackApi23]", e);
        }
    }

    @TargetApi(Build.VERSION_CODES.N)
    private static void registerDefaultCallbackApi24(ConnectivityManager cm, ConnectivityManager.NetworkCallback cb) {
        cm.registerDefaultNetworkCallback(cb);
    }

    private static void updateState(boolean active) {
        boolean prev = isVpnActive;
        isVpnActive = active;
        if (prev != active) {
            Log.i(TAG, "[updateState] isVpnActive=" + active);
            for (Listener l : LISTENERS) {
                try {
                    l.onVpnStateChanged(active);
                } catch (Exception e) {
                    Log.w(TAG, "[notifyListener]", e);
                }
            }
        }
    }
}
