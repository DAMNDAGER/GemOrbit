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
import android.util.Log;

import java.lang.ref.WeakReference;

/**
 * On-demand foreground service that keeps active WebView task listeners alive in background
 * and executes notification quick-action clicks without launching the Activity.
 * Strict guarantees:
 * 1. Declared android:stopWithTask="true" and returns START_NOT_STICKY.
 * 2. onTaskRemoved() immediately stops foreground and self-terminates.
 * 3. Local-only TRANSPORT_VPN gatekeeper (0ms, 0 traffic): stops service and pauses WebViews if VPN drops.
 * 4. Zero boot receivers, WorkManager, JobScheduler, or AlarmManager.
 */
public class TaskMonitorService extends Service {
    private static final String TAG = "GemOrbitMonitor";

    static final String ACTION_APPROVAL_QUICK_CLICK = "com.blaze.geminiftl.pro.ACTION_APPROVAL_QUICK_CLICK";
    static final String EXTRA_FRAME = "extra_frame";
    static final String EXTRA_CARD_ID = "extra_card_id";
    static final String EXTRA_ACTION_ID = "extra_action_id";
    static final String EXTRA_ACTION_LABEL = "extra_action_label";

    interface Callback {
        void onMonitorStoppedByVpnOrTask(boolean taskRemoved);
        void onNotificationQuickAction(String frame, String cardId, String actionId, String label);
    }

    private static volatile boolean running = false;
    private static WeakReference<Callback> callbackRef = new WeakReference<>(null);
    private static WeakReference<TaskMonitorService> instanceRef = new WeakReference<>(null);

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private ConnectivityManager connectivityManager;
    private ConnectivityManager.NetworkCallback vpnCallback;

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
     * Starts the foreground service while app is still in foreground (onUserLeaveHint / onPause)
     * to remain 100% compliant with Android 14/15 ForegroundServiceStartNotAllowedException rules.
     */
    static boolean startIfAllowed(Context context) {
        if (context == null || !hasActiveVpn(context)) return false;
        try {
            Intent intent = new Intent(context, TaskMonitorService.class);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent);
            } else {
                context.startService(intent);
            }
            return true;
        } catch (Exception e) {
            Log.w(TAG, "[startIfAllowed] fallback to normal freeze", e);
            return false;
        }
    }

    /**
     * Seamlessly promotes the live FGS to a fresh high-priority alert notification ID FIRST,
     * then cancels the old waiting/alert IDs so strictly at most 1 notification exists.
     */
    static boolean promoteAlertNotification(int newAlertId, Notification alertNotif, int oldAlertId) {
        TaskMonitorService svc = instanceRef.get();
        if (svc == null || !running || alertNotif == null) return false;
        svc.mainHandler.post(() -> {
            if (!running) return;
            try {
                svc.startForegroundCompat(newAlertId, alertNotif);
                NotificationManager nm = (NotificationManager) svc.getSystemService(Context.NOTIFICATION_SERVICE);
                if (nm != null) {
                    nm.cancel(NotificationHelper.MONITOR_NOTIFICATION_ID);
                    if (oldAlertId != newAlertId) nm.cancel(oldAlertId);
                }
            } catch (Exception e) {
                Log.w(TAG, "[promoteAlertNotification]", e);
            }
        });
        return true;
    }

    /**
     * Seamlessly switches the live FGS back to the ultra-slim waiting notification and cancels alerts.
     */
    static void switchToSlimMonitor(Context context, String customTitle) {
        TaskMonitorService svc = instanceRef.get();
        if (svc == null || !running) return;
        svc.mainHandler.post(() -> {
            if (!running) return;
            try {
                Notification slim = NotificationHelper.buildMonitorNotification(svc, customTitle);
                svc.startForegroundCompat(NotificationHelper.MONITOR_NOTIFICATION_ID, slim);
                NotificationHelper.cancelAllAlerts(svc);
            } catch (Exception e) {
                Log.w(TAG, "[switchToSlimMonitor]", e);
            }
        });
    }

    static void stop(Context context) {
        if (context == null) return;
        running = false;
        try {
            context.stopService(new Intent(context, TaskMonitorService.class));
        } catch (Exception ignored) {
        }
    }

    private void startForegroundCompat(int id, Notification notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(id, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(id, notification);
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        instanceRef = new WeakReference<>(this);

        if (intent != null && ACTION_APPROVAL_QUICK_CLICK.equals(intent.getAction())) {
            String frame = intent.getStringExtra(EXTRA_FRAME);
            String cardId = intent.getStringExtra(EXTRA_CARD_ID);
            String actionId = intent.getStringExtra(EXTRA_ACTION_ID);
            String label = intent.getStringExtra(EXTRA_ACTION_LABEL);
            if (!running) {
                try {
                    startForegroundCompat(
                            NotificationHelper.MONITOR_NOTIFICATION_ID,
                            NotificationHelper.buildMonitorNotification(this, getString(R.string.notif_monitor_confirming))
                    );
                    running = true;
                    registerVpnMonitor();
                } catch (Exception e) {
                    Log.w(TAG, "[quickClick] startForeground failed", e);
                }
            }
            Callback cb = callbackRef.get();
            if (cb != null) {
                mainHandler.post(() -> cb.onNotificationQuickAction(frame, cardId, actionId, label));
            }
            return START_NOT_STICKY;
        }

        if (!hasActiveVpn(this)) {
            notifyStopped(false);
            stopSelf();
            return START_NOT_STICKY;
        }

        try {
            startForegroundCompat(
                    NotificationHelper.MONITOR_NOTIFICATION_ID,
                    NotificationHelper.buildMonitorNotification(this, null)
            );
            NotificationHelper.cancelAllAlerts(this);
            running = true;
            registerVpnMonitor();
        } catch (Exception e) {
            Log.w(TAG, "[onStartCommand] startForeground failed", e);
            running = false;
            notifyStopped(false);
            stopSelf();
        }
        return START_NOT_STICKY;
    }

    private void registerVpnMonitor() {
        unregisterVpnMonitor();
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return;
        try {
            connectivityManager = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            if (connectivityManager == null) return;
            NetworkRequest req = new NetworkRequest.Builder()
                    .addTransportType(NetworkCapabilities.TRANSPORT_VPN)
                    .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                    .build();
            vpnCallback = new ConnectivityManager.NetworkCallback() {
                @Override
                public void onLost(Network network) {
                    mainHandler.post(() -> {
                        if (!hasActiveVpn(TaskMonitorService.this)) {
                            Log.i(TAG, "[vpnCallback] VPN disconnected in background; stopping monitor");
                            stopCleanly(false);
                        }
                    });
                }
            };
            connectivityManager.registerNetworkCallback(req, vpnCallback);
        } catch (Exception e) {
            Log.w(TAG, "[registerVpnMonitor]", e);
        }
    }

    private void unregisterVpnMonitor() {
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
        running = false;
        unregisterVpnMonitor();
        notifyStopped(taskRemoved);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE);
            } else {
                //noinspection deprecation
                stopForeground(true);
            }
        } catch (Exception ignored) {
        }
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
        running = false;
        instanceRef.clear();
        unregisterVpnMonitor();
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE);
            } else {
                //noinspection deprecation
                stopForeground(true);
            }
        } catch (Exception ignored) {
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
