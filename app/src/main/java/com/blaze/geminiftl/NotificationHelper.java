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
import android.os.SystemClock;

import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Manages GemOrbit notification channels, strict single-notification replacement,
 * Android 15 / HyperOS heads-up delivery, and quick-action approval buttons.
 */
final class NotificationHelper {
    static final String CHANNEL_ALERTS = "gemorbit_alerts";
    static final String CHANNEL_MONITOR = "gemorbit_monitor";
    static final int MONITOR_NOTIFICATION_ID = 20001;
    static final int ALERT_NOTIFICATION_ID_A = 20002;
    static final int ALERT_NOTIFICATION_ID_B = 20003;
    static final String EXTRA_TARGET_TAB = "com.blaze.geminiftl.pro.EXTRA_TARGET_TAB";
    static final String TAB_GEMINI = "gemini";
    static final String TAB_ANTIGRAVITY = "antigravity";

    private static final long DEDUP_WINDOW_MS = 30_000L;
    private static final long TAB_COOLDOWN_MS = 8_000L;

    private static final Map<String, Long> recentFingerprints = new HashMap<>();
    private static final Map<String, Long> lastTabAlertAt = new HashMap<>();
    private static int activeAlertId = ALERT_NOTIFICATION_ID_A;

    static final class QuickAction {
        final String frame;
        final String cardId;
        final String actionId;
        final String label;

        QuickAction(String frame, String cardId, String actionId, String label) {
            this.frame = frame == null ? "top" : frame;
            this.cardId = cardId == null ? "" : cardId;
            this.actionId = actionId == null ? "" : actionId;
            this.label = label == null ? "" : label;
        }
    }

    private NotificationHelper() {}

    static void ensureChannels(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;

        NotificationChannel alerts = new NotificationChannel(
                CHANNEL_ALERTS,
                context.getString(R.string.notif_channel_alerts),
                NotificationManager.IMPORTANCE_HIGH
        );
        alerts.setDescription(context.getString(R.string.notif_channel_alerts_desc));
        alerts.enableVibration(true);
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

    static void cancelAllAlerts(Context context) {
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
            List<QuickAction> quickActions,
            boolean keepServiceAlive
    ) {
        if (!hasNotificationPermission(context)) return;
        ensureChannels(context);

        long now = SystemClock.elapsedRealtime();
        String normTab = TAB_ANTIGRAVITY.equals(tab) ? TAB_ANTIGRAVITY : TAB_GEMINI;
        String normKind = kind == null ? "generic" : kind;
        String normTitle = title == null ? "" : title.trim();
        String normBody = body == null ? "" : body.trim();

        String fp = normTab + "|" + normKind + "|" + (normTitle + "|" + normBody).hashCode();
        Long lastFp = recentFingerprints.get(fp);
        if (lastFp != null && (now - lastFp) < DEDUP_WINDOW_MS) {
            return;
        }
        Long lastTab = lastTabAlertAt.get(normTab);
        if (!highUrgency && lastTab != null && (now - lastTab) < TAB_COOLDOWN_MS) {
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

        boolean bindToFgs = keepServiceAlive && TaskMonitorService.isRunning();
        Notification notif = buildAlertNotification(
                context, normTab, displayTitle, displayBody, quickActions, newAlertId, bindToFgs);

        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (bindToFgs) {
            // Switch FGS to the new high-priority notification ID FIRST, then cancel old IDs
            boolean promoted = TaskMonitorService.promoteAlertNotification(newAlertId, notif, oldAlertId);
            if (!promoted && nm != null) {
                nm.cancel(MONITOR_NOTIFICATION_ID);
                nm.cancel(oldAlertId);
                nm.notify(newAlertId, notif);
            }
        } else {
            // No background task remains alive: stop FGS cleanly (removes MONITOR_NOTIFICATION_ID) then post alert
            if (TaskMonitorService.isRunning()) {
                TaskMonitorService.stop(context);
            }
            if (nm != null) {
                nm.cancel(MONITOR_NOTIFICATION_ID);
                nm.cancel(oldAlertId);
                nm.notify(newAlertId, notif);
            }
        }
    }

    private static Notification buildAlertNotification(
            Context context,
            String normTab,
            String displayTitle,
            String displayBody,
            List<QuickAction> quickActions,
            int alertId,
            boolean asForegroundService
    ) {
        Intent tapIntent = new Intent(context, MainActivity.class);
        tapIntent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
        tapIntent.putExtra(EXTRA_TARGET_TAB, normTab);
        int tapReqCode = TAB_ANTIGRAVITY.equals(normTab) ? 2002 : 2001;
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags |= PendingIntent.FLAG_IMMUTABLE;
        PendingIntent tapPi = PendingIntent.getActivity(context, tapReqCode, tapIntent, flags);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ALERTS)
                .setSmallIcon(R.drawable.ic_launcher_monochrome)
                .setContentTitle(displayTitle)
                .setContentText(displayBody)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(displayBody))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setDefaults(NotificationCompat.DEFAULT_ALL)
                .setOnlyAlertOnce(false)
                .setAutoCancel(!asForegroundService)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .setContentIntent(tapPi);

        if (quickActions != null && !quickActions.isEmpty()) {
            int slotOffset = (alertId == ALERT_NOTIFICATION_ID_A) ? 0 : 10;
            int count = Math.min(quickActions.size(), 3);
            for (int i = 0; i < count; i++) {
                QuickAction act = quickActions.get(i);
                if (act == null || act.label.isEmpty() || act.actionId.isEmpty()) continue;
                Intent actIntent = new Intent(context, TaskMonitorService.class);
                actIntent.setAction(TaskMonitorService.ACTION_APPROVAL_QUICK_CLICK);
                actIntent.putExtra(TaskMonitorService.EXTRA_FRAME, act.frame);
                actIntent.putExtra(TaskMonitorService.EXTRA_CARD_ID, act.cardId);
                actIntent.putExtra(TaskMonitorService.EXTRA_ACTION_ID, act.actionId);
                actIntent.putExtra(TaskMonitorService.EXTRA_ACTION_LABEL, act.label);
                int actReqCode = 22000 + slotOffset + i;
                PendingIntent actPi = PendingIntent.getService(context, actReqCode, actIntent, flags);
                builder.addAction(0, act.label, actPi);
            }
        }

        return builder.build();
    }
}
