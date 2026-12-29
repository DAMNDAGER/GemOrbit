package com.blaze.geminiftl;

import android.app.Dialog;
import android.app.DownloadManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Lightweight native OLED-adaptive dialog showing GemOrbit's download history,
 * live DownloadManager status, and one-tap open/share/system-downloads actions.
 * Zero external UI dependencies and zero extra storage permissions.
 */
final class OrbitDownloadsDialog {

    private static final String PREFS = "gemini_lite";
    private static final String KEY_DOWNLOAD_HISTORY = "download_history_v1";
    private static final int MAX_RECORDS = 50;

    static final int STATUS_DONE = 0;
    static final int STATUS_RUNNING = 1;
    static final int STATUS_FAILED = 2;

    private static final ConcurrentHashMap<String, LiveInfo> IN_APP_LIVE = new ConcurrentHashMap<>();

    static final class DownloadRecord {
        final String id;
        final String name;
        final String mime;
        final String uri;
        final long dmId;
        final long sizeBytes;
        final long timestampMs;
        final String location;

        DownloadRecord(
                String id,
                String name,
                String mime,
                String uri,
                long dmId,
                long sizeBytes,
                long timestampMs,
                String location
        ) {
            this.id = id;
            this.name = name == null ? "" : name;
            this.mime = mime == null ? "" : mime;
            this.uri = uri == null ? "" : uri;
            this.dmId = dmId;
            this.sizeBytes = sizeBytes;
            this.timestampMs = timestampMs;
            this.location = location == null ? "" : location;
        }

        JSONObject toJson() {
            JSONObject obj = new JSONObject();
            try {
                obj.put("id", id);
                obj.put("name", name);
                obj.put("mime", mime);
                obj.put("uri", uri);
                obj.put("dmId", dmId);
                obj.put("sizeBytes", sizeBytes);
                obj.put("timestampMs", timestampMs);
                obj.put("location", location);
            } catch (Exception ignored) {
            }
            return obj;
        }

        static DownloadRecord fromJson(JSONObject obj) {
            if (obj == null) return null;
            String id = obj.optString("id", "");
            String name = obj.optString("name", "");
            if (id.isEmpty() || name.isEmpty()) return null;
            return new DownloadRecord(
                    id,
                    name,
                    obj.optString("mime", ""),
                    obj.optString("uri", ""),
                    obj.optLong("dmId", -1L),
                    obj.optLong("sizeBytes", -1L),
                    obj.optLong("timestampMs", 0L),
                    obj.optString("location", "Download/GemOrbit")
            );
        }
    }

    static final class LiveInfo {
        final int status;
        final Uri uri;
        final String mime;
        final long sizeBytes;
        final long downloadedBytes;

        LiveInfo(int status, Uri uri, String mime, long sizeBytes, long downloadedBytes) {
            this.status = status;
            this.uri = uri;
            this.mime = mime == null ? "" : mime;
            this.sizeBytes = sizeBytes;
            this.downloadedBytes = downloadedBytes;
        }
    }

    interface Callbacks {
        void onOpenRecord(DownloadRecord record, LiveInfo liveInfo);
        void onShareRecord(DownloadRecord record, LiveInfo liveInfo);
        void onOpenSystemDownloads();
    }

    private OrbitDownloadsDialog() {}

    static synchronized void record(Context context, DownloadRecord rec) {
        if (context == null || rec == null) return;
        List<DownloadRecord> list = loadHistory(context);
        list.add(0, rec);
        while (list.size() > MAX_RECORDS) {
            list.remove(list.size() - 1);
        }
        saveHistory(context, list);
    }

    static void updateInAppProgress(String id, int status, long downloadedBytes, long totalBytes, Uri uri, String mime) {
        if (id == null || id.isEmpty()) return;
        IN_APP_LIVE.put(id, new LiveInfo(status, uri, mime, totalBytes, downloadedBytes));
    }

    static void clearInAppProgress(String id) {
        if (id != null) IN_APP_LIVE.remove(id);
    }

    static synchronized void updateRecordCompletion(
            Context context,
            String id,
            String finalName,
            String mime,
            Uri uri,
            long sizeBytes,
            String location
    ) {
        if (context == null || id == null) return;
        IN_APP_LIVE.remove(id);
        List<DownloadRecord> list = loadHistory(context);
        boolean changed = false;
        for (int i = 0; i < list.size(); i++) {
            DownloadRecord old = list.get(i);
            if (id.equals(old.id)) {
                list.set(i, new DownloadRecord(
                        old.id,
                        (finalName != null && !finalName.isEmpty()) ? finalName : old.name,
                        (mime != null && !mime.isEmpty()) ? mime : old.mime,
                        uri != null ? uri.toString() : old.uri,
                        -1L,
                        sizeBytes >= 0 ? sizeBytes : old.sizeBytes,
                        old.timestampMs,
                        (location != null && !location.isEmpty()) ? location : old.location
                ));
                changed = true;
                break;
            }
        }
        if (changed) saveHistory(context, list);
    }

    static synchronized List<DownloadRecord> loadHistory(Context context) {
        List<DownloadRecord> out = new ArrayList<>();
        if (context == null) return out;
        try {
            SharedPreferences sp = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            String raw = sp.getString(KEY_DOWNLOAD_HISTORY, "[]");
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                DownloadRecord rec = DownloadRecord.fromJson(arr.optJSONObject(i));
                if (rec != null) out.add(rec);
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    static synchronized void remove(Context context, String id) {
        if (context == null || id == null) return;
        IN_APP_LIVE.remove(id);
        List<DownloadRecord> list = loadHistory(context);
        boolean changed = false;
        for (int i = list.size() - 1; i >= 0; i--) {
            if (id.equals(list.get(i).id)) {
                list.remove(i);
                changed = true;
            }
        }
        if (changed) saveHistory(context, list);
    }

    static synchronized void clear(Context context) {
        if (context == null) return;
        IN_APP_LIVE.clear();
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_DOWNLOAD_HISTORY)
                .apply();
    }

    private static void saveHistory(Context context, List<DownloadRecord> list) {
        JSONArray arr = new JSONArray();
        for (DownloadRecord rec : list) {
            arr.put(rec.toJson());
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_DOWNLOAD_HISTORY, arr.toString())
                .apply();
    }

    static LiveInfo resolveLiveInfo(Context context, DownloadRecord rec) {
        LiveInfo inAppLive = rec.id != null ? IN_APP_LIVE.get(rec.id) : null;
        if (inAppLive != null) {
            return inAppLive;
        }
        Uri fallbackUri = rec.uri.isEmpty() ? null : Uri.parse(rec.uri);
        if (rec.dmId <= 0 || context == null) {
            if (fallbackUri == null && rec.id != null && rec.id.startsWith("http_")) {
                return new LiveInfo(STATUS_FAILED, null, rec.mime, rec.sizeBytes, 0L);
            }
            return new LiveInfo(STATUS_DONE, fallbackUri, rec.mime, rec.sizeBytes, rec.sizeBytes);
        }
        DownloadManager dm = (DownloadManager) context.getSystemService(Context.DOWNLOAD_SERVICE);
        if (dm == null) {
            return new LiveInfo(STATUS_DONE, fallbackUri, rec.mime, rec.sizeBytes, rec.sizeBytes);
        }
        Cursor cursor = null;
        try {
            cursor = dm.query(new DownloadManager.Query().setFilterById(rec.dmId));
            if (cursor != null && cursor.moveToFirst()) {
                int statusIdx = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS);
                int totalIdx = cursor.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES);
                int soFarIdx = cursor.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR);
                int mimeIdx = cursor.getColumnIndex(DownloadManager.COLUMN_MEDIA_TYPE);

                int dmStatus = statusIdx >= 0 ? cursor.getInt(statusIdx) : DownloadManager.STATUS_SUCCESSFUL;
                long total = totalIdx >= 0 ? cursor.getLong(totalIdx) : -1L;
                long soFar = soFarIdx >= 0 ? cursor.getLong(soFarIdx) : -1L;
                String dmMime = mimeIdx >= 0 ? cursor.getString(mimeIdx) : null;
                String effectiveMime = (dmMime != null && !dmMime.trim().isEmpty()) ? dmMime.trim() : rec.mime;
                long size = total > 0 ? total : (soFar > 0 ? soFar : rec.sizeBytes);

                if (dmStatus == DownloadManager.STATUS_SUCCESSFUL) {
                    Uri dmUri = null;
                    try {
                        dmUri = dm.getUriForDownloadedFile(rec.dmId);
                    } catch (Exception ignored) {
                    }
                    return new LiveInfo(STATUS_DONE, dmUri != null ? dmUri : fallbackUri, effectiveMime, size, size);
                } else if (dmStatus == DownloadManager.STATUS_FAILED) {
                    return new LiveInfo(STATUS_FAILED, null, effectiveMime, size, soFar);
                } else {
                    return new LiveInfo(STATUS_RUNNING, null, effectiveMime, total, soFar);
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (cursor != null) {
                try {
                    cursor.close();
                } catch (Exception ignored) {
                }
            }
        }
        return new LiveInfo(STATUS_DONE, fallbackUri, rec.mime, rec.sizeBytes, rec.sizeBytes);
    }

    static Dialog show(Context context, int pageBgColor, Callbacks cb) {
        if (context == null || cb == null) return null;

        DisplayMetrics dm = context.getResources().getDisplayMetrics();
        float density = dm.density;
        boolean dark = isDark(pageBgColor);

        int cardBg = dark ? 0xFA1E2023 : 0xFAFFFFFF;
        int cardBorder = dark ? 0x33FFFFFF : 0x1F0F172A;
        int dividerColor = dark ? 0x1FFFFFFF : 0x140F172A;
        int primaryText = dark ? 0xFFF1F3F4 : 0xFF1A1C1E;
        int secondaryText = dark ? 0xFF9AA0A6 : 0xFF5F6368;
        int accentBlue = dark ? 0xFF8AB4F8 : 0xFF1A73E8;
        int accentBg = dark ? 0x248AB4F8 : 0x161A73E8;
        int chipBg = dark ? 0xFF2B2D31 : 0xFFF1F3F6;
        int failRed = dark ? 0xFFF28B82 : 0xFFD93025;

        Dialog dialog = new Dialog(context);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        int padH = dp(density, 16);
        int padV = dp(density, 14);
        card.setPadding(padH, padV, padH, padV);
        card.setBackground(roundedRect(cardBg, dp(density, 20), dp(density, 1), cardBorder));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            card.setElevation(dp(density, 14));
        }

        // Header row
        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(0, 0, 0, dp(density, 10));

        LinearLayout titleCol = new LinearLayout(context);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView title = new TextView(context);
        title.setText(R.string.downloads_title);
        title.setTextColor(primaryText);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
        title.setTypeface(Typeface.DEFAULT_BOLD);

        TextView subtitle = new TextView(context);
        subtitle.setText(R.string.downloads_path_hint);
        subtitle.setTextColor(secondaryText);
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        subtitle.setPadding(0, dp(density, 2), 0, 0);

        titleCol.addView(title);
        titleCol.addView(subtitle);

        TextView clearBtn = new TextView(context);
        clearBtn.setText(R.string.downloads_clear);
        clearBtn.setTextColor(accentBlue);
        clearBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        clearBtn.setPadding(dp(density, 8), dp(density, 4), dp(density, 2), dp(density, 4));

        header.addView(titleCol);
        header.addView(clearBtn);
        card.addView(header);
        card.addView(makeDivider(context, density, dividerColor));

        // Scrollable list container
        ScrollView scroll = new ScrollView(context);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout listContainer = new LinearLayout(context);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(listContainer, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        card.addView(scroll, scrollLp);

        final Handler refreshHandler = new Handler(Looper.getMainLooper());
        final Runnable[] rebuildHolder = new Runnable[1];
        final Runnable[] refreshTickHolder = new Runnable[1];
        refreshTickHolder[0] = () -> {
            if (!dialog.isShowing()) return;
            rebuildHolder[0].run();
        };

        rebuildHolder[0] = () -> {
            refreshHandler.removeCallbacks(refreshTickHolder[0]);
            listContainer.removeAllViews();
            List<DownloadRecord> records = loadHistory(context);
            clearBtn.setVisibility(records.isEmpty() ? View.GONE : View.VISIBLE);

            if (records.isEmpty()) {
                TextView empty = new TextView(context);
                empty.setText(R.string.downloads_empty);
                empty.setTextColor(secondaryText);
                empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
                empty.setGravity(Gravity.CENTER);
                empty.setPadding(dp(density, 8), dp(density, 28), dp(density, 8), dp(density, 28));
                listContainer.addView(empty);
                return;
            }

            boolean anyRunning = false;
            SimpleDateFormat fmt = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());
            for (int i = 0; i < records.size(); i++) {
                DownloadRecord rec = records.get(i);
                LiveInfo live = resolveLiveInfo(context, rec);
                if (live.status == STATUS_RUNNING) anyRunning = true;

                LinearLayout row = new LinearLayout(context);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(density, 2), dp(density, 10), dp(density, 2), dp(density, 10));

                LinearLayout infoCol = new LinearLayout(context);
                infoCol.setOrientation(LinearLayout.VERTICAL);
                infoCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                TextView nameTv = new TextView(context);
                nameTv.setText(rec.name);
                nameTv.setTextColor(primaryText);
                nameTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
                nameTv.setTypeface(Typeface.DEFAULT_BOLD);
                nameTv.setSingleLine(true);
                nameTv.setEllipsize(TextUtils.TruncateAt.MIDDLE);

                StringBuilder meta = new StringBuilder();
                int metaColor = secondaryText;
                if (live.status == STATUS_RUNNING) {
                    if (live.sizeBytes > 0 && live.downloadedBytes >= 0) {
                        int pct = (int) Math.min(100L, (live.downloadedBytes * 100L) / live.sizeBytes);
                        meta.append(context.getString(R.string.downloads_status_running_pct, pct));
                    } else if (live.downloadedBytes > 0) {
                        meta.append(context.getString(R.string.downloads_status_running))
                                .append(" ")
                                .append(formatSize(live.downloadedBytes));
                    } else {
                        meta.append(context.getString(R.string.downloads_status_running));
                    }
                    metaColor = accentBlue;
                } else if (live.status == STATUS_FAILED) {
                    meta.append(context.getString(R.string.downloads_status_failed));
                    metaColor = failRed;
                } else if (live.sizeBytes > 0) {
                    meta.append(formatSize(live.sizeBytes));
                }
                if (rec.timestampMs > 0) {
                    if (meta.length() > 0) meta.append(" · ");
                    meta.append(fmt.format(new Date(rec.timestampMs)));
                }
                if (!rec.location.isEmpty()) {
                    if (meta.length() > 0) meta.append(" · ");
                    meta.append(rec.location);
                }

                TextView metaTv = new TextView(context);
                metaTv.setText(meta.toString());
                metaTv.setTextColor(metaColor);
                metaTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
                metaTv.setSingleLine(true);
                metaTv.setEllipsize(TextUtils.TruncateAt.END);
                metaTv.setPadding(0, dp(density, 2), 0, 0);

                infoCol.addView(nameTv);
                infoCol.addView(metaTv);
                infoCol.setOnClickListener(v -> cb.onOpenRecord(rec, live));
                row.addView(infoCol);

                if (live.status == STATUS_DONE && live.uri != null) {
                    TextView shareBtn = new TextView(context);
                    shareBtn.setText(R.string.downloads_share);
                    shareBtn.setTextColor(accentBlue);
                    shareBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
                    shareBtn.setTypeface(Typeface.DEFAULT_BOLD);
                    shareBtn.setPadding(dp(density, 9), dp(density, 5), dp(density, 9), dp(density, 5));
                    shareBtn.setBackground(roundedRect(accentBg, dp(density, 8), 0, 0));
                    LinearLayout.LayoutParams shareLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    shareLp.setMarginStart(dp(density, 8));
                    shareBtn.setLayoutParams(shareLp);
                    shareBtn.setOnClickListener(v -> cb.onShareRecord(rec, live));
                    row.addView(shareBtn);
                }

                TextView removeBtn = new TextView(context);
                removeBtn.setText("×");
                removeBtn.setTextColor(secondaryText);
                removeBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
                removeBtn.setGravity(Gravity.CENTER);
                removeBtn.setPadding(dp(density, 8), dp(density, 2), dp(density, 4), dp(density, 2));
                removeBtn.setOnClickListener(v -> {
                    remove(context, rec.id);
                    rebuildHolder[0].run();
                });
                row.addView(removeBtn);

                listContainer.addView(row);
                if (i < records.size() - 1) {
                    listContainer.addView(makeDivider(context, density, dividerColor));
                }
            }
            if (anyRunning) {
                refreshHandler.postDelayed(refreshTickHolder[0], 1000L);
            }
        };

        card.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) {}

            @Override
            public void onViewDetachedFromWindow(View v) {
                refreshHandler.removeCallbacks(refreshTickHolder[0]);
            }
        });

        clearBtn.setOnClickListener(v -> {
            clear(context);
            rebuildHolder[0].run();
        });
        rebuildHolder[0].run();

        card.addView(makeDivider(context, density, dividerColor));

        // Footer buttons
        LinearLayout footer = new LinearLayout(context);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setPadding(0, dp(density, 10), 0, 0);

        TextView sysBtn = makeActionChip(context, density, context.getString(R.string.downloads_open_system), accentBg, accentBlue);
        sysBtn.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        sysBtn.setOnClickListener(v -> {
            dialog.dismiss();
            cb.onOpenSystemDownloads();
        });

        TextView closeBtn = makeActionChip(context, density, context.getString(R.string.downloads_close), chipBg, secondaryText);
        LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        closeLp.setMarginStart(dp(density, 8));
        closeBtn.setLayoutParams(closeLp);
        closeBtn.setOnClickListener(v -> dialog.dismiss());

        footer.addView(sysBtn);
        footer.addView(closeBtn);
        card.addView(footer);

        dialog.setContentView(card);
        Window win = dialog.getWindow();
        if (win != null) {
            win.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            int dialogW = Math.min(dm.widthPixels - dp(density, 32), dp(density, 360));
            int maxH = Math.round(dm.heightPixels * 0.72f);
            card.measure(
                    View.MeasureSpec.makeMeasureSpec(dialogW, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(maxH, View.MeasureSpec.AT_MOST)
            );
            int targetH = Math.min(card.getMeasuredHeight(), maxH);
            WindowManager.LayoutParams lp = win.getAttributes();
            lp.width = dialogW;
            lp.height = targetH > 0 ? ViewGroup.LayoutParams.WRAP_CONTENT : maxH;
            if (card.getMeasuredHeight() >= maxH) {
                lp.height = maxH;
            }
            win.setAttributes(lp);
        }
        dialog.setCanceledOnTouchOutside(true);
        dialog.show();
        return dialog;
    }

    private static String formatSize(long bytes) {
        if (bytes < 1024L) return bytes + " B";
        if (bytes < 1024L * 1024L) return String.format(Locale.US, "%.1f KB", bytes / 1024.0);
        return String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0));
    }

    private static View makeDivider(Context ctx, float d, int color) {
        View v = new View(ctx);
        v.setBackgroundColor(color);
        v.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Math.round(d * 0.7f))));
        return v;
    }

    private static TextView makeActionChip(Context ctx, float d, String text, int bg, int fg) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(fg);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(d, 10), dp(d, 8), dp(d, 10), dp(d, 8));
        tv.setBackground(roundedRect(bg, dp(d, 10), 0, 0));
        return tv;
    }

    private static GradientDrawable roundedRect(int fill, int radiusPx, int strokeWidthPx, int strokeColor) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(fill);
        gd.setCornerRadius(radiusPx);
        if (strokeWidthPx > 0) {
            gd.setStroke(strokeWidthPx, strokeColor);
        }
        return gd;
    }

    private static boolean isDark(int color) {
        int r = Color.red(color);
        int g = Color.green(color);
        int b = Color.blue(color);
        return (r * 299 + g * 587 + b * 114) / 1000 <= 140;
    }

    private static int dp(float density, int v) {
        return Math.round(v * density);
    }
}
