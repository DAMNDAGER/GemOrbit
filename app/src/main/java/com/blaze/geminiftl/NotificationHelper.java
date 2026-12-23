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
import java.util.Map;

/**
 * Manages GemOrbit notification channels, alert deduplication/cooldown, and tap-to-switch intents.
 */
final class NotificationHelper {
    static final String CHANNEL_ALERTS = "gemorbit_alerts";
    static final String CHANNEL_MONITOR = "gemorbit_monitor";
    static final int MONITOR_NOTIFICATION_ID = 20001;
    static final String EXTRA_TARGET_TAB = "com.blaze.geminiftl.pro.EXTRA_TARGET_TAB";
    static final String TAB_GEMINI = "gemini";
    static final String TAB_ANTIGRAVITY = "antigravity";

    private static final long DEDUP_WINDOW_MS = 30_000L;
    private static final long TAB_COOLDOWN_MS = 8_000L;

    private static final Map<String, Long> recentFingerprints = new HashMap<>();
    private static final Map<String, Long> lastTabAlertAt = new HashMap<>();
    private static int nextAlertId = 20100;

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

    static Notification buildMonitorNotification(Context context) {
        ensureChannels(context);
        Intent openIntent = new Intent(context, MainActivity.class);
        openIntent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags |= PendingIntent.FLAG_IMMUTABLE;
        PendingIntent pi = PendingIntent.getActivity(context, 1001, openIntent, flags);

        return new NotificationCompat.Builder(context, CHANNEL_MONITOR)
                .setSmallIcon(R.drawable.ic_launcher_monochrome)
                .setContentTitle(context.getString(R.string.notif_monitor_title))
                .setContentText(context.getString(R.string.notif_monitor_text))
                .setOngoing(true)
                .setSilent(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setContentIntent(pi)
                .build();
    }

    /**
     * Posts a user-facing alert with deduplication & cooldown so Channel A and Channel B never double-fire.
     */
    static synchronized void postTaskAlert(
            Context context,
            String tab,
            String kind,
            String title,
            String body,
            boolean highUrgency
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

        Intent tapIntent = new Intent(context, MainActivity.class);
        tapIntent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
        tapIntent.putExtra(EXTRA_TARGET_TAB, normTab);
        int reqCode = TAB_ANTIGRAVITY.equals(normTab) ? 2002 : 2001;
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags |= PendingIntent.FLAG_IMMUTABLE;
        PendingIntent pi = PendingIntent.getActivity(context, reqCode, tapIntent, flags);

        Notification notif = new NotificationCompat.Builder(context, CHANNEL_ALERTS)
                .setSmallIcon(R.drawable.ic_launcher_monochrome)
                .setContentTitle(displayTitle)
                .setContentText(displayBody)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(displayBody))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setDefaults(NotificationCompat.DEFAULT_ALL)
                .setAutoCancel(true)
                .setContentIntent(pi)
                .build();

        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) {
            int id = nextAlertId++;
            if (nextAlertId > 20900) nextAlertId = 20100;
            nm.notify(id, notif);
        }
    }
}
