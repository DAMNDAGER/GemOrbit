package com.blaze.geminiftl;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

import java.util.HashMap;
import java.util.Map;

/**
 * Manages GemOrbit notification channels, strict single-notification replacement,
 * and Android 15 / HyperOS heads-up delivery.
 */
final class NotificationHelper {
    // Bumped to v2 to reset any stale/muted HyperOS channel cache from earlier installs
    static final String CHANNEL_ALERTS = "gemorbit_alerts_v2";
    private static final String LEGACY_CHANNEL_ALERTS = "gemorbit_alerts";
    static final String CHANNEL_MONITOR = "gemorbit_monitor";
    static final int MONITOR_NOTIFICATION_ID = 20001;
    static final int ALERT_NOTIFICATION_ID_A = 20002;
    static final int ALERT_NOTIFICATION_ID_B = 20003;
    static final String EXTRA_TARGET_TAB = "com.blaze.geminiftl.pro.EXTRA_TARGET_TAB";
    static final String TAB_GEMINI = "gemini";
    static final String TAB_ANTIGRAVITY = "antigravity";

    private static final long DEDUP_WINDOW_MS = 30_000L;
    private static final long TAB_COOLDOWN_MS = 8_000L;
    // Brief settle delay after stopForeground(REMOVE) so Android 15 / HyperOS NMS never coalesces
    // or suppresses the replacement high-priority alert notification.
    private static final long POST_DETACH_DELAY_MS = 120L;

    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());
    private static final Map<String, Long> recentFingerprints = new HashMap<>();
    private static final Map<String, Long> lastTabAlertAt = new HashMap<>();
    private static int activeAlertId = ALERT_NOTIFICATION_ID_A;
    private static Runnable pendingAlertPostRunnable = null;

    private NotificationHelper() {}

    static synchronized void resetAllAlerts() {
        recentFingerprints.clear();
        lastTabAlertAt.clear();
    }

    static synchronized void resetTabAlerts(String tab) {
        String normTab = TAB_ANTIGRAVITY.equals(tab) ? TAB_ANTIGRAVITY : TAB_GEMINI;
        String prefix = normTab + "|";
        recentFingerprints.entrySet().removeIf(e -> e.getKey().startsWith(prefix));
        lastTabAlertAt.remove(normTab);
    }

    static void ensureChannels(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;

        try {
            if (nm.getNotificationChannel(LEGACY_CHANNEL_ALERTS) != null) {
                nm.deleteNotificationChannel(LEGACY_CHANNEL_ALERTS);
            }
        } catch (Exception ignored) {
        }

        NotificationChannel alerts = new NotificationChannel(
                CHANNEL_ALERTS,
                context.getString(R.string.notif_channel_alerts),
                NotificationManager.IMPORTANCE_HIGH
        );
        alerts.setDescription(context.getString(R.string.notif_channel_alerts_desc));
        alerts.enableVibration(true);
        alerts.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        nm.createNotificationChannel(alerts);

        NotificationChannel monitor = new NotificationChannel(
                CHANNEL_MONITOR,
                context.getString(R.string.notif_channel_monitor),
                NotificationManager.IMPORTANCE_LOW
        );
        monitor.setDescription(context.getString(R.string.notif_channel_monitor_desc));
        monitor.setSound(null, null);
        monitor.enableVibration(false);
        monitor.setShowBadge(false);
        nm.createNotificationChannel(monitor);
    }

    static boolean hasNotificationPermission(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true;
        return ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED;
    }

    /**
     * Ultra-slim single-line silent waiting notification (no contentText, no timestamp).
     */
    static Notification buildMonitorNotification(Context context, String customTitle) {
        ensureChannels(context);
        Intent openIntent = new Intent(context, MainActivity.class);
        openIntent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags |= PendingIntent.FLAG_IMMUTABLE;
        PendingIntent pi = PendingIntent.getActivity(context, 1001, openIntent, flags);

        String title = (customTitle != null && !customTitle.trim().isEmpty())
                ? customTitle.trim()
                : context.getString(R.string.notif_monitor_title);

        return new NotificationCompat.Builder(context, CHANNEL_MONITOR)
                .setSmallIcon(R.drawable.ic_launcher_monochrome)
                .setContentTitle(title)
                .setShowWhen(false)
                .setOngoing(true)
                .setSilent(true)
                .setOnlyAlertOnce(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .setContentIntent(pi)
                .build();
    }

    static synchronized void cancelAllAlerts(Context context) {
        if (pendingAlertPostRunnable != null) {
            MAIN_HANDLER.removeCallbacks(pendingAlertPostRunnable);
            pendingAlertPostRunnable = null;
        }
        if (context == null) return;
        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) {
            nm.cancel(ALERT_NOTIFICATION_ID_A);
            nm.cancel(ALERT_NOTIFICATION_ID_B);
        }
    }

    /**
     * Posts a user-facing alert with strict single-notification replacement so at most 1 GemOrbit
     * notification exists in the shade at any time, while guaranteeing heads-up + sound + vibration
     * on Android 15 / HyperOS.
     */
    static synchronized void postTaskAlert(
            Context context,
            String tab,
            String kind,
            String title,
            String body,
            boolean highUrgency,
            boolean keepServiceAlive
    ) {
        if (!hasNotificationPermission(context)) {
            if (!keepServiceAlive && TaskMonitorService.isRunning()) {
                TaskMonitorService.stopImmediately(context);
            }
            return;
        }
        ensureChannels(context);

        long now = SystemClock.elapsedRealtime();
        String normTab = TAB_ANTIGRAVITY.equals(tab) ? TAB_ANTIGRAVITY : TAB_GEMINI;
        String normKind = kind == null ? "generic" : kind;
        String normTitle = title == null ? "" : title.trim();
        String normBody = body == null ? "" : body.trim();

        String fp = normTab + "|" + normKind + "|" + (normTitle + "|" + normBody).hashCode();
        Long lastFp = recentFingerprints.get(fp);
        Long lastTab = lastTabAlertAt.get(normTab);
        boolean dedupBlocked = (lastFp != null && (now - lastFp) < DEDUP_WINDOW_MS)
                || (!highUrgency && lastTab != null && (now - lastTab) < TAB_COOLDOWN_MS);
        if (dedupBlocked) {
            // Never leave the waiting bar stuck if a completion alert is deduplicated
            if (!keepServiceAlive && TaskMonitorService.isRunning()) {
                TaskMonitorService.stopImmediately(context);
            }
            return;
        }

        recentFingerprints.put(fp, now);
        lastTabAlertAt.put(normTab, now);
        if (recentFingerprints.size() > 32) {
            recentFingerprints.entrySet().removeIf(e -> (now - e.getValue()) > DEDUP_WINDOW_MS);
        }

        String displayTitle = normTitle.isEmpty()
                ? (TAB_ANTIGRAVITY.equals(normTab)
                        ? context.getString(highUrgency ? R.string.alert_ag_needs_you_title : R.string.alert_ag_done_title)
                        : context.getString(highUrgency ? R.string.alert_gemini_needs_you_title : R.string.alert_gemini_done_title))
                : normTitle;
        String displayBody = normBody.isEmpty() ? context.getString(R.string.alert_tap_to_open) : normBody;

        // Alternate between two alert IDs so Android 15 / HyperOS always treats this as a fresh high-priority post
        int oldAlertId = activeAlertId;
        int newAlertId = (activeAlertId == ALERT_NOTIFICATION_ID_A) ? ALERT_NOTIFICATION_ID_B : ALERT_NOTIFICATION_ID_A;
        activeAlertId = newAlertId;

        if (pendingAlertPostRunnable != null) {
            MAIN_HANDLER.removeCallbacks(pendingAlertPostRunnable);
            pendingAlertPostRunnable = null;
        }

        Notification notif = buildAlertNotification(
                context, normTab, displayTitle, displayBody, keepServiceAlive);

        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (keepServiceAlive) {
            // Another tab is still running: promote live FGS OR queue for in-flight onStartCommand()
            // so the slim waiting bar can never overwrite this alert or create a second notification.
            boolean handledByFgs = TaskMonitorService.promoteOrQueueAlertNotification(newAlertId, notif, oldAlertId);
            if (!handledByFgs && nm != null) {
                nm.cancel(MONITOR_NOTIFICATION_ID);
                nm.cancel(oldAlertId);
                nm.notify(newAlertId, notif);
            }
        } else {
            // No other background task needs FGS: detach FGS first, then post a pure high-priority alert
            boolean wasFgsRunning = TaskMonitorService.isRunning();
            TaskMonitorService.stopImmediately(context);
            if (nm != null) {
                nm.cancel(MONITOR_NOTIFICATION_ID);
                nm.cancel(oldAlertId);
                if (wasFgsRunning) {
                    final Context appCtx = context.getApplicationContext();
                    final Runnable postTask = () -> {
                        synchronized (NotificationHelper.class) {
                            pendingAlertPostRunnable = null;
                        }
                        if (!hasNotificationPermission(appCtx)) return;
                        NotificationManager delayedNm = (NotificationManager) appCtx.getSystemService(Context.NOTIFICATION_SERVICE);
                        if (delayedNm != null) {
                            delayedNm.cancel(MONITOR_NOTIFICATION_ID);
                            delayedNm.notify(newAlertId, notif);
                        }
                    };
                    pendingAlertPostRunnable = postTask;
                    MAIN_HANDLER.postDelayed(postTask, POST_DETACH_DELAY_MS);
                } else {
                    nm.notify(newAlertId, notif);
                }
            }
        }
    }

    private static Notification buildAlertNotification(
            Context context,
            String normTab,
            String displayTitle,
            String displayBody,
            boolean asForegroundService
    ) {
        Intent tapIntent = new Intent(context, MainActivity.class);
        tapIntent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
        tapIntent.putExtra(EXTRA_TARGET_TAB, normTab);
        int tapReqCode = TAB_ANTIGRAVITY.equals(normTab) ? 2002 : 2001;
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags |= PendingIntent.FLAG_IMMUTABLE;
        PendingIntent tapPi = PendingIntent.getActivity(context, tapReqCode, tapIntent, flags);

        return new NotificationCompat.Builder(context, CHANNEL_ALERTS)
                .setSmallIcon(R.drawable.ic_launcher_monochrome)
                .setContentTitle(displayTitle)
                .setContentText(displayBody)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(displayBody))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setDefaults(NotificationCompat.DEFAULT_ALL)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOnlyAlertOnce(false)
                .setAutoCancel(!asForegroundService)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .setContentIntent(tapPi)
                .build();
    }
}
