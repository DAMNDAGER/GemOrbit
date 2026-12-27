package com.blaze.geminiftl;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.util.Log;

import java.lang.ref.WeakReference;

/**
 * On-demand foreground service that keeps active WebView task listeners alive in background.
 * Strict guarantees:
 * 1. Declared android:stopWithTask="true" and returns START_NOT_STICKY.
 * 2. onTaskRemoved() immediately stops foreground and self-terminates.
 * 3. Local-only TRANSPORT_VPN gatekeeper (0ms, 0 traffic): stops service and pauses WebViews if VPN drops.
 * 4. Monotonic sessionEpoch prevents async startForegroundService() intents from resurrecting stale waiting bars.
 * 5. Zero boot receivers, WorkManager, JobScheduler, or AlarmManager.
 */
public class TaskMonitorService extends Service {
    private static final String TAG = "GemOrbitMonitor";
    private static final String EXTRA_EPOCH = "com.blaze.geminiftl.pro.EXTRA_EPOCH";

    interface Callback {
        void onMonitorStoppedByVpnOrTask(boolean taskRemoved);
    }

    private static final Object STATE_LOCK = new Object();
    private static volatile boolean running = false;
    private static volatile boolean desiredRunning = false;
    private static volatile boolean monitorVpnOnly = true;
    private static int sessionEpoch = 0;
    private static int pendingAlertId = 0;
    private static Notification pendingAlertNotif = null;
    private static int pendingOldAlertId = 0;
    private static WeakReference<Callback> callbackRef = new WeakReference<>(null);
    private static WeakReference<TaskMonitorService> instanceRef = new WeakReference<>(null);

    private static final long WAKE_LOCK_TIMEOUT_MS = 15L * 60L * 1000L;
    private static final long MAX_WAKE_LOCK_SESSION_MS = 60L * 60L * 1000L;
    private static final long VPN_LOST_DEBOUNCE_MS = 3_000L;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private ConnectivityManager connectivityManager;
    private ConnectivityManager.NetworkCallback vpnCallback;
    private PowerManager.WakeLock wakeLock;
    private long sessionStartMs = 0L;
    private int instanceEpoch = 0;
    private boolean foregroundAttached = false;
    private final Runnable vpnLostCheckRunnable = () -> {
        if (!running) return;
        boolean netOk = monitorVpnOnly
                ? hasActiveVpn(TaskMonitorService.this)
                : hasUsableNetwork(TaskMonitorService.this);
        if (!netOk) {
            Log.i(TAG, "[netCallback] Network/VPN still disconnected after 3s debounce; stopping monitor");
            stopCleanly(false);
        }
    };

    static void setCallback(Callback cb) {
        callbackRef = new WeakReference<>(cb);
    }

    static boolean isRunning() {
        return running;
    }

    /**
     * Pure local check for an active TRANSPORT_VPN interface (0ms latency, 0 bytes of traffic).
     * Never called during cold start — strictly used by background monitoring.
     */
    static boolean hasActiveVpn(Context context) {
        if (context == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true;
        try {
            ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return false;
            Network[] networks = cm.getAllNetworks();
            for (Network n : networks) {
                NetworkCapabilities caps = cm.getNetworkCapabilities(n);
                if (caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
                    return true;
                }
            }
            return false;
        } catch (Exception e) {
            Log.w(TAG, "[hasActiveVpn]", e);
            return false;
        }
    }

    /**
     * Pure local check for any active internet-capable network (0ms latency, 0 bytes of traffic).
     * Allows background monitoring on overseas direct connections and transparent/soft-router proxies.
     */
    static boolean hasUsableNetwork(Context context) {
        if (context == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true;
        try {
            ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return false;
            Network[] networks = cm.getAllNetworks();
            for (Network n : networks) {
                NetworkCapabilities caps = cm.getNetworkCapabilities(n);
                if (caps != null && (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
                        || caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET))) {
                    return true;
                }
            }
            return false;
        } catch (Exception e) {
            Log.w(TAG, "[hasUsableNetwork]", e);
            return false;
        }
    }

    /**
     * Starts the foreground service while app is still in foreground (onUserLeaveHint / onPause)
     * to remain 100% compliant with Android 14/15 ForegroundServiceStartNotAllowedException rules.
     */
    static boolean startIfAllowed(Context context) {
        if (context == null) return false;
        boolean vpnActive = hasActiveVpn(context);
        if (!vpnActive && !hasUsableNetwork(context)) return false;
        final int epoch;
        synchronized (STATE_LOCK) {
            epoch = ++sessionEpoch;
            desiredRunning = true;
            monitorVpnOnly = vpnActive;
            pendingAlertId = 0;
            pendingAlertNotif = null;
            pendingOldAlertId = 0;
        }
        try {
            Intent intent = new Intent(context, TaskMonitorService.class);
            intent.putExtra(EXTRA_EPOCH, epoch);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent);
            } else {
                context.startService(intent);
            }
            return true;
        } catch (Exception e) {
            synchronized (STATE_LOCK) {
                if (sessionEpoch == epoch) {
                    desiredRunning = false;
                }
            }
            Log.w(TAG, "[startIfAllowed] fallback to normal freeze", e);
            return false;
        }
    }

    /**
     * Seamlessly promotes the live FGS to a fresh high-priority alert notification ID FIRST,
     * or queues it for immediate foreground attachment if startForegroundService() is still in flight.
     * Guarantees strictly at most 1 notification in the shade and prevents async onStartCommand()
     * from overwriting a high-priority approval alert with the slim waiting bar.
     */
    static boolean promoteOrQueueAlertNotification(int newAlertId, Notification alertNotif, int oldAlertId) {
        final TaskMonitorService svc;
        final int expectedEpoch;
        synchronized (STATE_LOCK) {
            if (!desiredRunning || alertNotif == null) return false;
            svc = instanceRef.get();
            expectedEpoch = sessionEpoch;
            if (svc == null || !running) {
                // Service start is still in flight: hand off directly to onStartCommand()
                pendingAlertId = newAlertId;
                pendingAlertNotif = alertNotif;
                pendingOldAlertId = oldAlertId;
                return true;
            }
            pendingAlertId = 0;
            pendingAlertNotif = null;
            pendingOldAlertId = 0;
        }
        svc.mainHandler.post(() -> {
            synchronized (STATE_LOCK) {
                if (!running || !desiredRunning || sessionEpoch != expectedEpoch || instanceRef.get() != svc) {
                    return;
                }
            }
            try {
                svc.startForegroundCompat(newAlertId, alertNotif);
                NotificationManager nm = (NotificationManager) svc.getSystemService(Context.NOTIFICATION_SERVICE);
                if (nm != null) {
                    nm.cancel(NotificationHelper.MONITOR_NOTIFICATION_ID);
                    if (oldAlertId != newAlertId) nm.cancel(oldAlertId);
                }
            } catch (Exception e) {
                Log.w(TAG, "[promoteOrQueueAlertNotification]", e);
            }
        });
        return true;
    }

    /**
     * Seamlessly switches the live FGS back to the ultra-slim waiting notification and cancels alerts.
     */
    static void switchToSlimMonitor(Context context, String customTitle) {
        final TaskMonitorService svc;
        final int expectedEpoch;
        synchronized (STATE_LOCK) {
            pendingAlertId = 0;
            pendingAlertNotif = null;
            pendingOldAlertId = 0;
            svc = instanceRef.get();
            expectedEpoch = sessionEpoch;
            if (svc == null || !running || !desiredRunning) return;
        }
        svc.mainHandler.post(() -> {
            synchronized (STATE_LOCK) {
                if (!running || !desiredRunning || sessionEpoch != expectedEpoch || instanceRef.get() != svc) {
                    return;
                }
            }
            try {
                Notification slim = NotificationHelper.buildMonitorNotification(svc, customTitle);
                svc.startForegroundCompat(NotificationHelper.MONITOR_NOTIFICATION_ID, slim);
                NotificationHelper.cancelAllAlerts(svc);
            } catch (Exception e) {
                Log.w(TAG, "[switchToSlimMonitor]", e);
            }
        });
    }

    /**
     * Extends the bounded PARTIAL_WAKE_LOCK lease during genuine long-running background tasks
     * (capped at MAX_WAKE_LOCK_SESSION_MS total per background session).
     */
    static void renewWakeLockIfRunning() {
        final TaskMonitorService svc;
        synchronized (STATE_LOCK) { if (!running || !desiredRunning) return; svc = instanceRef.get(); }
        if (svc != null) {
            svc.mainHandler.post(svc::renewWakeLockInternal);
        }
    }

    /**
     * Synchronously invalidates the active sessionEpoch and detaches the foreground notification
     * before stopping the service, eliminating any async race with completion notifications.
     */
    static void stopImmediately(Context context) {
        final TaskMonitorService svc;
        synchronized (STATE_LOCK) {
            ++sessionEpoch;
            desiredRunning = false;
            running = false;
            pendingAlertId = 0;
            pendingAlertNotif = null;
            pendingOldAlertId = 0;
            svc = instanceRef.get();
            instanceRef.clear();
        }
        if (svc != null) {
            svc.mainHandler.removeCallbacks(svc.vpnLostCheckRunnable);
            svc.releaseWakeLock();
            svc.unregisterVpnMonitor();
            svc.detachForegroundIfAttached();
            try {
                svc.stopSelf();
            } catch (Exception ignored) {
            }
        }
        if (context != null) {
            try {
                context.stopService(new Intent(context, TaskMonitorService.class));
            } catch (Exception ignored) {
            }
        }
    }

    static void stop(Context context) {
        stopImmediately(context);
    }

    private void startForegroundCompat(int id, Notification notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(id, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(id, notification);
        }
        foregroundAttached = true;
    }

    private void detachForegroundIfAttached() {
        if (!foregroundAttached) return;
        foregroundAttached = false;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE);
            } else {
                //noinspection deprecation
                stopForeground(true);
            }
        } catch (Exception ignored) {
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        int intentEpoch = (intent != null) ? intent.getIntExtra(EXTRA_EPOCH, -1) : -1;
        boolean shouldRun;
        int queuedAlertId = 0;
        Notification queuedAlertNotif = null;
        int queuedOldAlertId = 0;
        synchronized (STATE_LOCK) {
            shouldRun = desiredRunning && (intentEpoch == -1 || intentEpoch == sessionEpoch);
            if (shouldRun && pendingAlertNotif != null) {
                queuedAlertId = pendingAlertId;
                queuedAlertNotif = pendingAlertNotif;
                queuedOldAlertId = pendingOldAlertId;
                pendingAlertId = 0;
                pendingAlertNotif = null;
                pendingOldAlertId = 0;
            }
        }

        // Android 14/15 requires startForeground() to be called promptly for every startForegroundService()
        // intent, even if we immediately self-stop because the request became stale.
        // If a high-priority alert was queued while startup was in flight, attach it directly so
        // strictly 1 notification exists and the slim waiting bar never overwrites the alert.
        try {
            if (queuedAlertNotif != null) {
                startForegroundCompat(queuedAlertId, queuedAlertNotif);
                NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
                if (nm != null) {
                    nm.cancel(NotificationHelper.MONITOR_NOTIFICATION_ID);
                    if (queuedOldAlertId != 0 && queuedOldAlertId != queuedAlertId) {
                        nm.cancel(queuedOldAlertId);
                    }
                }
            } else {
                startForegroundCompat(
                        NotificationHelper.MONITOR_NOTIFICATION_ID,
                        NotificationHelper.buildMonitorNotification(this, null)
                );
            }
        } catch (Exception e) {
            Log.w(TAG, "[onStartCommand] startForeground failed", e);
            synchronized (STATE_LOCK) {
                if (intentEpoch == -1 || intentEpoch == sessionEpoch) {
                    running = false;
                    desiredRunning = false;
                }
            }
            notifyStopped(false);
            stopSelf(startId);
            return START_NOT_STICKY;
        }

        boolean netOk = monitorVpnOnly ? hasActiveVpn(this) : hasUsableNetwork(this);
        if (!shouldRun || !netOk) {
            if (shouldRun && !netOk) {
                synchronized (STATE_LOCK) {
                    if (intentEpoch == -1 || intentEpoch == sessionEpoch) {
                        running = false;
                        desiredRunning = false;
                    }
                }
                notifyStopped(false);
            }
            detachForegroundIfAttached();
            stopSelf(startId);
            return START_NOT_STICKY;
        }

        synchronized (STATE_LOCK) {
            if (!desiredRunning || (intentEpoch != -1 && intentEpoch != sessionEpoch)) {
                detachForegroundIfAttached();
                stopSelf(startId);
                return START_NOT_STICKY;
            }
            instanceEpoch = sessionEpoch;
            instanceRef = new WeakReference<>(this);
            running = true;
        }
        sessionStartMs = android.os.SystemClock.elapsedRealtime();
        acquireWakeLock();
        registerVpnMonitor();
        return START_NOT_STICKY;
    }

    private void registerVpnMonitor() {
        unregisterVpnMonitor();
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return;
        try {
            connectivityManager = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            if (connectivityManager == null) return;
            NetworkRequest req = monitorVpnOnly
                    ? new NetworkRequest.Builder()
                            .addTransportType(NetworkCapabilities.TRANSPORT_VPN)
                            .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                            .build()
                    : new NetworkRequest.Builder()
                            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                            .build();
            vpnCallback = new ConnectivityManager.NetworkCallback() {
                @Override
                public void onAvailable(Network network) {
                    mainHandler.removeCallbacks(vpnLostCheckRunnable);
                }

                @Override
                public void onLost(Network network) {
                    // 3s debounce absorbs brief TUN reloads during proxy node switches without losing active tasks
                    mainHandler.removeCallbacks(vpnLostCheckRunnable);
                    mainHandler.postDelayed(vpnLostCheckRunnable, VPN_LOST_DEBOUNCE_MS);
                }
            };
            connectivityManager.registerNetworkCallback(req, vpnCallback);
        } catch (Exception e) {
            Log.w(TAG, "[registerVpnMonitor]", e);
        }
    }

    private void acquireWakeLock() {
        try {
            if (wakeLock == null) {
                PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
                if (pm != null) {
                    wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "GemOrbit:TaskMonitor");
                    wakeLock.setReferenceCounted(false);
                }
            }
            if (wakeLock != null) {
                wakeLock.acquire(WAKE_LOCK_TIMEOUT_MS);
            }
        } catch (Exception e) {
            Log.w(TAG, "[acquireWakeLock]", e);
        }
    }

    private void renewWakeLockInternal() {
        if (!running || !desiredRunning) return;
        long elapsed = android.os.SystemClock.elapsedRealtime() - sessionStartMs;
        if (elapsed >= MAX_WAKE_LOCK_SESSION_MS) return;
        long remaining = Math.min(WAKE_LOCK_TIMEOUT_MS, MAX_WAKE_LOCK_SESSION_MS - elapsed);
        if (remaining <= 0L) return;
        try {
            if (wakeLock != null) {
                wakeLock.acquire(remaining);
            }
        } catch (Exception e) {
            Log.w(TAG, "[renewWakeLock]", e);
        }
    }

    private void releaseWakeLock() {
        try {
            if (wakeLock != null && wakeLock.isHeld()) {
                wakeLock.release();
            }
        } catch (Exception ignored) {
        }
    }

    private void unregisterVpnMonitor() {
        mainHandler.removeCallbacks(vpnLostCheckRunnable);
        if (connectivityManager != null && vpnCallback != null) {
            try {
                connectivityManager.unregisterNetworkCallback(vpnCallback);
            } catch (Exception ignored) {
            }
        }
        vpnCallback = null;
    }

    private void notifyStopped(boolean taskRemoved) {
        Callback cb = callbackRef.get();
        if (cb != null) {
            mainHandler.post(() -> cb.onMonitorStoppedByVpnOrTask(taskRemoved));
        }
    }

    private void stopCleanly(boolean taskRemoved) {
        synchronized (STATE_LOCK) {
            if (instanceEpoch == sessionEpoch) {
                ++sessionEpoch;
                desiredRunning = false;
                running = false;
                pendingAlertId = 0;
                pendingAlertNotif = null;
                pendingOldAlertId = 0;
            }
            if (instanceRef.get() == this) {
                instanceRef.clear();
            }
        }
        releaseWakeLock();
        unregisterVpnMonitor();
        notifyStopped(taskRemoved);
        detachForegroundIfAttached();
        stopSelf();
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        Log.i(TAG, "[onTaskRemoved] task swiped away; terminating immediately");
        stopCleanly(true);
        super.onTaskRemoved(rootIntent);
    }

    @Override
    public void onDestroy() {
        synchronized (STATE_LOCK) {
            if (instanceRef.get() == this) {
                instanceRef.clear();
                if (instanceEpoch == sessionEpoch) {
                    running = false;
                }
            }
        }
        releaseWakeLock();
        unregisterVpnMonitor();
        detachForegroundIfAttached();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
