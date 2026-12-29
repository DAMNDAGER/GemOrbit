package com.blaze.geminiftl;

import android.annotation.TargetApi;
import android.app.Activity;
import android.app.DownloadManager;
import android.content.ClipData;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.util.Base64;
import android.util.Log;
import android.webkit.CookieManager;
import android.webkit.MimeTypeMap;
import android.widget.Toast;

import androidx.core.content.FileProvider;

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
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArraySet;

/**
 * Unified download & media handoff engine for GemOrbit:
 * - 3 configurable download modes (In-app Download/GemOrbit/, SAF Save As, System Default Browser)
 * - 100% in-process VPN-routed HTTP streaming (never hands Google cookies to system DownloadManager)
 * - Private cache handoff via FileProvider with automatic 24h cache cleanup
 */
final class OrbitDownloadHelper {

    private interface StreamProgressListener {
        void onProgress(long downloadedBytes, long totalBytes, String mime);
    }

    private static final String TAG = "GemOrbitDownload";
    private static final String PREFS = "gemini_lite";
    private static final String KEY_DOWNLOAD_MODE = "download_mode";
    private static final String DOWNLOAD_SUBDIR = "GemOrbit";
    private static final long BLOB_SHARE_WINDOW_MS = 15_000L;

    static final int MODE_IN_APP = 0;
    static final int MODE_SAVE_AS = 1;
    static final int MODE_EXTERNAL = 2;

    private static final class PendingSaveAs {
        final File stagedFile;
        final String httpUrl;
        final String userAgent;
        final String referer;
        final String filename;
        final String mime;

        private PendingSaveAs(File stagedFile, String httpUrl, String userAgent, String referer, String filename, String mime) {
            this.stagedFile = stagedFile;
            this.httpUrl = httpUrl;
            this.userAgent = userAgent;
            this.referer = referer;
            this.filename = filename;
            this.mime = mime == null ? "" : mime;
        }

        static PendingSaveAs forStagedFile(File stagedFile, String filename, String mime) {
            return new PendingSaveAs(stagedFile, null, null, null, filename, mime);
        }

        static PendingSaveAs forHttp(String url, String ua, String referer, String filename, String mime) {
            return new PendingSaveAs(null, url, ua, referer, filename, mime);
        }
    }

    private static final class SavedDownloadResult {
        final String filename;
        final Uri uri;
        final String location;

        SavedDownloadResult(String filename, Uri uri, String location) {
            this.filename = filename;
            this.uri = uri;
            this.location = location;
        }
    }

    private final Activity activity;
    private final int saveAsRequestCode;
    private int downloadMode = MODE_IN_APP;
    private PendingSaveAs pendingSaveAs;
    private volatile long pendingBlobShareUntilMs = 0L;
    private final CopyOnWriteArraySet<HttpURLConnection> activeConnections = new CopyOnWriteArraySet<>();
    private final VpnGuard.Listener vpnAbortListener = active -> {
        if (!active && !activeConnections.isEmpty()) {
            abortActiveHttpTransfers();
        }
    };

    OrbitDownloadHelper(Activity activity, int saveAsRequestCode) {
        this.activity = activity;
        this.saveAsRequestCode = saveAsRequestCode;
        SharedPreferences sp = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        int savedMode = sp.getInt(KEY_DOWNLOAD_MODE, MODE_IN_APP);
        this.downloadMode = (savedMode == MODE_SAVE_AS || savedMode == MODE_EXTERNAL)
                ? savedMode
                : MODE_IN_APP;
        VpnGuard.addListener(vpnAbortListener);
    }

    void release() {
        VpnGuard.removeListener(vpnAbortListener);
        clearPendingSaveAs();
        abortActiveHttpTransfers();
    }

    private void abortActiveHttpTransfers() {
        if (activeConnections.isEmpty()) return;
        final HttpURLConnection[] snapshot = activeConnections.toArray(new HttpURLConnection[0]);
        activeConnections.clear();
        new Thread(() -> {
            for (HttpURLConnection conn : snapshot) {
                try {
                    if (conn != null) conn.disconnect();
                } catch (Exception ignored) {
                }
            }
        }, "gemorbit-dl-abort").start();
    }

    int getDownloadMode() {
        return downloadMode;
    }

    void setDownloadMode(int mode) {
        if (mode != MODE_IN_APP && mode != MODE_SAVE_AS && mode != MODE_EXTERNAL) return;
        this.downloadMode = mode;
        activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putInt(KEY_DOWNLOAD_MODE, mode)
                .apply();
    }

    void armNextBlobShare() {
        pendingBlobShareUntilMs = System.currentTimeMillis() + BLOB_SHARE_WINDOW_MS;
    }

    private boolean consumePendingBlobShare() {
        long until = pendingBlobShareUntilMs;
        if (until > 0L && System.currentTimeMillis() <= until) {
            pendingBlobShareUntilMs = 0L;
            return true;
        }
        pendingBlobShareUntilMs = 0L;
        return false;
    }

    void handleHttpDownload(String url, String userAgent, String filename, String mimetype, String referer) {
        if (!VpnGuard.refreshSync(activity)) {
            Toast.makeText(activity, R.string.vpn_not_detected_toast, Toast.LENGTH_SHORT).show();
            return;
        }
        String mime = cleanMime(mimetype);
        String safeName = sanitizeDownloadName(filename, mime);
        if (downloadMode == MODE_EXTERNAL) {
            openUrlInDefaultBrowser(url);
            return;
        }
        if (downloadMode == MODE_SAVE_AS) {
            startSaveAsPicker(PendingSaveAs.forHttp(url, userAgent, referer, safeName, mime));
            return;
        }
        downloadHttpInApp(url, userAgent, safeName, mime, referer);
    }

    void openUrlInDefaultBrowser(String url) {
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            intent.addCategory(Intent.CATEGORY_BROWSABLE);
            intent.setComponent(null);
            intent.setSelector(null);
            activity.startActivity(intent);
        } catch (Exception e) {
            Log.w(TAG, "[openUrlInDefaultBrowser] " + url, e);
            Toast.makeText(activity, R.string.no_app_for_link, Toast.LENGTH_SHORT).show();
        }
    }

    /**
     * Downloads HTTP(S) files strictly inside GemOrbit's own process so traffic always follows
     * THIS app's per-app VPN route (never leaking cookies through system DownloadManager UID)
     * and aborts immediately if VPN drops mid-transfer.
     */
    private void downloadHttpInApp(String url, String userAgent, String filename, String mime, String referer) {
        final long now = System.currentTimeMillis();
        final String recordId = "http_" + now + "_" + filename.hashCode();
        final String initialLocation = "Download/" + DOWNLOAD_SUBDIR;
        OrbitDownloadsDialog.updateInAppProgress(recordId, OrbitDownloadsDialog.STATUS_RUNNING, 0L, -1L, null, mime);
        OrbitDownloadsDialog.record(activity, new OrbitDownloadsDialog.DownloadRecord(
                recordId,
                filename,
                mime,
                "",
                -1L,
                -1L,
                now,
                initialLocation
        ));
        Toast.makeText(activity, activity.getString(R.string.download_started_in_dir, initialLocation) + "\n" + filename, Toast.LENGTH_SHORT).show();

        new Thread(() -> {
            Uri pendingMediaUri = null;
            File legacyFile = null;
            long[] writtenHolder = new long[1];
            final long[] lastProgressAt = new long[]{0L};
            final long[] lastTotalHolder = new long[]{-1L};
            String effectiveMime = mime;
            try {
                if (!VpnGuard.isVpnActive()) throw new IOException("VPN Required");
                StreamProgressListener progressCb = (dl, total, detectedMime) -> {
                    lastTotalHolder[0] = total;
                    long t = System.currentTimeMillis();
                    if (t - lastProgressAt[0] >= 350L) {
                        lastProgressAt[0] = t;
                        String m = !cleanMime(detectedMime).isEmpty() ? cleanMime(detectedMime) : mime;
                        OrbitDownloadsDialog.updateInAppProgress(recordId, OrbitDownloadsDialog.STATUS_RUNNING, dl, total, null, m);
                    }
                };

                SavedDownloadResult saved;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    Uri item = insertPendingMediaStoreDownload(filename, mime);
                    pendingMediaUri = item;
                    String detected;
                    try (OutputStream out = activity.getContentResolver().openOutputStream(item)) {
                        if (out == null) throw new IOException("Cannot open " + item);
                        detected = streamHttpToOutputStream(url, userAgent, referer, out, writtenHolder, progressCb);
                    }
                    String cleanedDetected = cleanMime(detected);
                    if (!cleanedDetected.isEmpty()) effectiveMime = cleanedDetected;
                    finalizeMediaStoreDownload(item, mime, cleanedDetected);
                    pendingMediaUri = null;
                    saved = new SavedDownloadResult(queryDisplayName(item, filename), item, "Download/" + DOWNLOAD_SUBDIR);
                } else {
                    File root = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
                    File dir = new File(root, DOWNLOAD_SUBDIR);
                    String location = "Download/" + DOWNLOAD_SUBDIR;
                    if (!dir.isDirectory() && !dir.mkdirs()) {
                        dir = root;
                        location = "Download";
                        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Cannot create " + dir);
                    }
                    int dot = filename.lastIndexOf('.');
                    String base = dot > 0 ? filename.substring(0, dot) : filename;
                    String extension = dot > 0 ? filename.substring(dot) : "";
                    File file = new File(dir, filename);
                    for (int i = 1; file.exists(); i++) file = new File(dir, base + " (" + i + ")" + extension);
                    legacyFile = file;
                    String detected;
                    try (FileOutputStream out = new FileOutputStream(file)) {
                        detected = streamHttpToOutputStream(url, userAgent, referer, out, writtenHolder, progressCb);
                    }
                    legacyFile = null;
                    String cleanedDetected = cleanMime(detected);
                    if (!cleanedDetected.isEmpty()) effectiveMime = cleanedDetected;
                    MediaScannerConnection.scanFile(activity, new String[]{file.getAbsolutePath()},
                            effectiveMime.isEmpty() ? null : new String[]{effectiveMime}, null);
                    Uri contentUri = null;
                    try {
                        contentUri = FileProvider.getUriForFile(activity, activity.getPackageName() + ".fileprovider", file);
                    } catch (Exception ignored) {
                    }
                    saved = new SavedDownloadResult(file.getName(), contentUri, location);
                }

                OrbitDownloadsDialog.updateRecordCompletion(
                        activity, recordId, saved.filename, effectiveMime, saved.uri, writtenHolder[0], saved.location);
                NotificationHelper.postDownloadCompleteNotification(activity, saved.filename, saved.uri, effectiveMime, saved.location);
                final String msg = activity.getString(R.string.download_saved_in_dir, saved.location) + "\n" + saved.filename;
                activity.runOnUiThread(() -> Toast.makeText(activity, msg, Toast.LENGTH_SHORT).show());
            } catch (Exception e) {
                if (pendingMediaUri != null) {
                    try {
                        activity.getContentResolver().delete(pendingMediaUri, null, null);
                    } catch (Exception ignored) {
                    }
                }
                if (legacyFile != null && legacyFile.exists()) {
                    //noinspection ResultOfMethodCallIgnored
                    legacyFile.delete();
                }
                OrbitDownloadsDialog.updateInAppProgress(
                        recordId, OrbitDownloadsDialog.STATUS_FAILED, writtenHolder[0], lastTotalHolder[0], null, effectiveMime);
                downloadFailed(e);
            }
        }).start();
    }

    void onBlobReceived(String json) {
        new Thread(() -> {
            try {
                JSONObject blob = new JSONObject(json);
                if (blob.has("error")) throw new IOException(blob.getString("error"));
                String data = blob.getString("data");
                byte[] bytes = Base64.decode(data.substring(data.indexOf(',') + 1), Base64.DEFAULT);
                String type = blob.optString("type");
                if (type.isEmpty() && data.startsWith("data:")) {
                    int comma = data.indexOf(',');
                    int semi = data.indexOf(';');
                    int end = (semi >= 5 && (comma < 0 || semi < comma)) ? semi : comma;
                    if (end > 5) type = data.substring(5, end);
                }
                if (consumePendingBlobShare()) {
                    shareBytesDirectly(bytes, blob.optString("name"), type);
                } else {
                    saveDownload(bytes, blob.optString("name"), type);
                }
            } catch (Exception e) {
                downloadFailed(e);
            }
        }).start();
    }

    void downloadDataUrl(String url, String filename, String mimetype, boolean shareOnly) {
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
                if (shareOnly) {
                    shareBytesDirectly(bytes, filename, type);
                } else {
                    saveDownload(bytes, filename, type);
                }
            } catch (Exception e) {
                downloadFailed(e);
            }
        }).start();
    }

    void shareHttpImage(String url, String userAgent, String filename, String mimetype, String referer) {
        if (!VpnGuard.refreshSync(activity)) {
            Toast.makeText(activity, R.string.vpn_not_detected_toast, Toast.LENGTH_SHORT).show();
            return;
        }
        String mime = cleanMime(mimetype);
        String safeName = sanitizeDownloadName(filename, mime.isEmpty() ? "image/jpeg" : mime);
        new Thread(() -> {
            File outFile = null;
            try {
                File dir = new File(activity.getCacheDir(), "downloads");
                if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Cannot create cache dir");
                String safe = ("share_" + System.currentTimeMillis() + "_" + safeName)
                        .replaceAll("[/\\\\:\\p{Cntrl}]", "_")
                        .replace("..", "_");
                outFile = new File(dir, safe);
                String detectedMime;
                try (FileOutputStream fos = new FileOutputStream(outFile)) {
                    detectedMime = streamHttpToOutputStream(url, userAgent, referer, fos, null, null);
                }
                String effectiveMime = !cleanMime(detectedMime).isEmpty()
                        ? cleanMime(detectedMime)
                        : (mime.isEmpty() ? "image/*" : mime);
                Uri uri = FileProvider.getUriForFile(activity, activity.getPackageName() + ".fileprovider", outFile);
                activity.runOnUiThread(() -> shareDownloadedFile(uri, effectiveMime, safeName));
            } catch (Exception e) {
                if (outFile != null && outFile.exists()) {
                    //noinspection ResultOfMethodCallIgnored
                    outFile.delete();
                }
                downloadFailed(e);
            }
        }).start();
    }

    private void shareBytesDirectly(byte[] bytes, String name, String mimetype) throws IOException {
        String mime = cleanMime(mimetype);
        String filename = blobFilename(name == null ? "" : name, mime);
        File cached = writeDownloadCacheFile("share_" + System.currentTimeMillis() + "_" + filename, bytes);
        Uri uri = FileProvider.getUriForFile(activity, activity.getPackageName() + ".fileprovider", cached);
        activity.runOnUiThread(() -> shareDownloadedFile(uri, mime.isEmpty() ? "*/*" : mime, filename));
    }

    void saveDownload(byte[] bytes, String name, String mimetype) throws IOException {
        String mime = cleanMime(mimetype);
        String filename = blobFilename(name == null ? "" : name, mime);
        if (downloadMode == MODE_SAVE_AS) {
            File staged = writeDownloadCacheFile("stage_" + System.currentTimeMillis() + "_" + filename, bytes);
            activity.runOnUiThread(() -> startSaveAsPicker(PendingSaveAs.forStagedFile(staged, filename, mime)));
            return;
        }
        if (downloadMode == MODE_EXTERNAL) {
            File cached = writeDownloadCacheFile(System.currentTimeMillis() + "_" + filename, bytes);
            Uri uri = FileProvider.getUriForFile(activity, activity.getPackageName() + ".fileprovider", cached);
            activity.runOnUiThread(() -> handoffBlobToExternalApp(uri, filename, mime, bytes));
            return;
        }
        saveBytesInApp(bytes, filename, mime);
    }

    private void saveBytesInApp(byte[] bytes, String filename, String mime) throws IOException {
        SavedDownloadResult saved;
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
        long now = System.currentTimeMillis();
        OrbitDownloadsDialog.record(activity, new OrbitDownloadsDialog.DownloadRecord(
                "blob_" + now + "_" + saved.filename.hashCode(),
                saved.filename,
                mime,
                saved.uri != null ? saved.uri.toString() : "",
                -1L,
                bytes.length,
                now,
                saved.location
        ));
        NotificationHelper.postDownloadCompleteNotification(activity, saved.filename, saved.uri, mime, saved.location);
        final String msg = activity.getString(R.string.download_saved_in_dir, saved.location) + "\n" + saved.filename;
        activity.runOnUiThread(() -> Toast.makeText(activity, msg, Toast.LENGTH_SHORT).show());
    }

    private void handoffBlobToExternalApp(Uri fileUri, String filename, String mime, byte[] fallbackBytes) {
        String effectiveMime = mime.isEmpty() ? "*/*" : mime;
        try {
            Intent viewIntent = new Intent(Intent.ACTION_VIEW);
            viewIntent.setDataAndType(fileUri, effectiveMime);
            viewIntent.setClipData(ClipData.newRawUri(filename, fileUri));
            viewIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            activity.startActivity(viewIntent);
            return;
        } catch (Exception ignored) {
        }
        try {
            Intent share = new Intent(Intent.ACTION_SEND);
            share.setType(effectiveMime);
            share.putExtra(Intent.EXTRA_STREAM, fileUri);
            share.setClipData(ClipData.newRawUri(filename, fileUri));
            share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            activity.startActivity(Intent.createChooser(share, filename));
            return;
        } catch (Exception ignored) {
        }
        new Thread(() -> {
            try {
                saveBytesInApp(fallbackBytes, filename, mime);
            } catch (Exception e) {
                downloadFailed(e);
            }
        }).start();
    }

    private void startSaveAsPicker(PendingSaveAs task) {
        clearPendingSaveAs();
        pendingSaveAs = task;
        try {
            Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType(task.mime.isEmpty() ? "*/*" : task.mime);
            intent.putExtra(Intent.EXTRA_TITLE, task.filename);
            activity.startActivityForResult(intent, saveAsRequestCode);
        } catch (Exception e) {
            Log.w(TAG, "[startSaveAsPicker] failed", e);
            clearPendingSaveAs();
            downloadFailed(e);
        }
    }

    void clearPendingSaveAs() {
        PendingSaveAs prev = pendingSaveAs;
        pendingSaveAs = null;
        if (prev != null && prev.stagedFile != null && prev.stagedFile.exists()) {
            //noinspection ResultOfMethodCallIgnored
            prev.stagedFile.delete();
        }
    }

    void handleSaveAsResult(int resultCode, Intent intent) {
        PendingSaveAs task = pendingSaveAs;
        pendingSaveAs = null;
        if (task == null) return;
        if (resultCode == Activity.RESULT_OK && intent != null && intent.getData() != null) {
            completeSaveAs(task, intent.getData());
        } else if (task.stagedFile != null && task.stagedFile.exists()) {
            //noinspection ResultOfMethodCallIgnored
            task.stagedFile.delete();
        }
    }

    private void completeSaveAs(PendingSaveAs task, Uri destUri) {
        try {
            activity.getContentResolver().takePersistableUriPermission(destUri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (Exception ignored) {
        }
        new Thread(() -> {
            long writtenBytes = -1L;
            try {
                if (task.stagedFile != null) {
                    writtenBytes = copyFileToUri(task.stagedFile, destUri);
                } else if (task.httpUrl != null) {
                    long[] countHolder = new long[1];
                    try (OutputStream out = activity.getContentResolver().openOutputStream(destUri)) {
                        if (out == null) throw new IOException("Cannot open destination URI");
                        streamHttpToOutputStream(task.httpUrl, task.userAgent, task.referer, out, countHolder, null);
                    }
                    writtenBytes = countHolder[0];
                }
                String displayName = queryDisplayName(destUri, task.filename);
                long now = System.currentTimeMillis();
                OrbitDownloadsDialog.record(activity, new OrbitDownloadsDialog.DownloadRecord(
                        "saf_" + now + "_" + displayName.hashCode(),
                        displayName,
                        task.mime,
                        destUri.toString(),
                        -1L,
                        writtenBytes,
                        now,
                        activity.getString(R.string.downloads_loc_save_as)
                ));
                activity.runOnUiThread(() -> Toast.makeText(
                        activity,
                        activity.getString(R.string.download_saved_custom) + "\n" + displayName,
                        Toast.LENGTH_SHORT
                ).show());
            } catch (Exception e) {
                try {
                    DocumentsContract.deleteDocument(activity.getContentResolver(), destUri);
                } catch (Exception ignored) {
                }
                downloadFailed(e);
            } finally {
                if (task.stagedFile != null && task.stagedFile.exists()) {
                    //noinspection ResultOfMethodCallIgnored
                    task.stagedFile.delete();
                }
            }
        }).start();
    }

    private long copyFileToUri(File src, Uri destUri) throws IOException {
        long total = 0L;
        try (InputStream in = new FileInputStream(src);
             OutputStream out = activity.getContentResolver().openOutputStream(destUri)) {
            if (out == null) throw new IOException("Cannot open destination URI");
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) >= 0) {
                out.write(buf, 0, n);
                total += n;
            }
        }
        return total;
    }

    private String streamHttpToOutputStream(
            String startUrl,
            String userAgent,
            String referer,
            OutputStream out,
            long[] bytesWrittenOut,
            StreamProgressListener progressListener
    ) throws IOException {
        String currentUrl = startUrl;
        HttpURLConnection conn = null;
        try {
            for (int hop = 0; hop < 6; hop++) {
                if (!VpnGuard.isVpnActive()) throw new IOException("VPN Required");
                URL u = new URL(currentUrl);
                conn = (HttpURLConnection) u.openConnection();
                activeConnections.add(conn);
                if (!VpnGuard.isVpnActive()) throw new IOException("VPN Required");
                conn.setInstanceFollowRedirects(false);
                conn.setConnectTimeout(20_000);
                conn.setReadTimeout(60_000);
                String cookie = CookieManager.getInstance().getCookie(currentUrl);
                if (cookie != null) conn.setRequestProperty("Cookie", cookie);
                if (userAgent != null && !userAgent.isEmpty()) conn.setRequestProperty("User-Agent", userAgent);
                conn.setRequestProperty("Referer", (referer != null && !referer.isEmpty()) ? referer : currentUrl);
                int code = conn.getResponseCode();
                if (code == HttpURLConnection.HTTP_MOVED_PERM || code == HttpURLConnection.HTTP_MOVED_TEMP
                        || code == HttpURLConnection.HTTP_SEE_OTHER || code == 307 || code == 308) {
                    String loc = conn.getHeaderField("Location");
                    activeConnections.remove(conn);
                    conn.disconnect();
                    conn = null;
                    if (loc == null || loc.isEmpty()) throw new IOException("Empty redirect location");
                    currentUrl = new URL(u, loc).toString();
                    continue;
                }
                if (code < 200 || code >= 300) {
                    throw new IOException("HTTP " + code);
                }
                String contentType = conn.getContentType();
                long totalLen = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N
                        ? getContentLengthLongApi24(conn)
                        : conn.getContentLength();
                long total = 0L;
                try (InputStream in = conn.getInputStream()) {
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = in.read(buf)) >= 0) {
                        if (!VpnGuard.isVpnActive()) throw new IOException("VPN Required");
                        out.write(buf, 0, n);
                        total += n;
                        if (progressListener != null) {
                            progressListener.onProgress(total, totalLen, contentType);
                        }
                    }
                }
                if (bytesWrittenOut != null && bytesWrittenOut.length > 0) {
                    bytesWrittenOut[0] = total;
                }
                return contentType;
            }
            throw new IOException("Too many redirects");
        } finally {
            if (conn != null) {
                activeConnections.remove(conn);
                conn.disconnect();
            }
        }
    }

    private String queryDisplayName(Uri uri, String fallback) {
        Cursor cursor = null;
        try {
            cursor = activity.getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null);
            if (cursor != null && cursor.moveToFirst()) {
                int idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) {
                    String name = cursor.getString(idx);
                    if (name != null && !name.trim().isEmpty()) return name.trim();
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
        return fallback;
    }

    private File writeDownloadCacheFile(String filename, byte[] bytes) throws IOException {
        File dir = new File(activity.getCacheDir(), "downloads");
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Cannot create download cache dir");
        String safe = filename.replaceAll("[/\\\\:\\p{Cntrl}]", "_").replace("..", "_");
        File outFile = new File(dir, safe);
        try (FileOutputStream out = new FileOutputStream(outFile)) {
            out.write(bytes);
        }
        return outFile;
    }

    void cleanupOldDownloadCache() {
        new Thread(() -> {
            try {
                File dir = new File(activity.getCacheDir(), "downloads");
                File[] files = dir.listFiles();
                if (files == null) return;
                long cutoff = System.currentTimeMillis() - 24L * 60L * 60L * 1000L;
                for (File f : files) {
                    if (f.isFile() && f.lastModified() < cutoff) {
                        //noinspection ResultOfMethodCallIgnored
                        f.delete();
                    }
                }
            } catch (Exception ignored) {
            }
        }).start();
    }

    void openDownloadedFile(Uri uri, String mime, String filename) {
        String effectiveMime = (mime == null || mime.trim().isEmpty()) ? "*/*" : mime.trim();
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(uri, effectiveMime);
            intent.setClipData(ClipData.newRawUri(filename, uri));
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            activity.startActivity(intent);
            return;
        } catch (Exception ignored) {
        }
        if (!"*/*".equals(effectiveMime)) {
            try {
                Intent fallback = new Intent(Intent.ACTION_VIEW);
                fallback.setDataAndType(uri, "*/*");
                fallback.setClipData(ClipData.newRawUri(filename, uri));
                fallback.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
                activity.startActivity(Intent.createChooser(fallback, filename));
                return;
            } catch (Exception ignored) {
            }
        }
        shareDownloadedFile(uri, effectiveMime, filename);
    }

    void shareDownloadedFile(Uri uri, String mime, String filename) {
        String effectiveMime = (mime == null || mime.trim().isEmpty()) ? "*/*" : mime.trim();
        try {
            Intent share = new Intent(Intent.ACTION_SEND);
            share.setType(effectiveMime);
            share.putExtra(Intent.EXTRA_STREAM, uri);
            share.setClipData(ClipData.newRawUri(filename, uri));
            share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            activity.startActivity(Intent.createChooser(share, filename));
        } catch (Exception e) {
            Log.w(TAG, "[shareDownloadedFile] failed", e);
            Toast.makeText(activity, R.string.no_app_for_link, Toast.LENGTH_SHORT).show();
        }
    }

    void openSystemDownloads() {
        try {
            Intent intent = new Intent(DownloadManager.ACTION_VIEW_DOWNLOADS);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            activity.startActivity(intent);
        } catch (Exception e) {
            Log.w(TAG, "[openSystemDownloads] failed", e);
            Toast.makeText(activity, R.string.no_app_for_link, Toast.LENGTH_SHORT).show();
        }
    }

    void downloadFailed(Throwable e) {
        Log.e(TAG, "[download] failed", e);
        String reason = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
        if (reason.length() > 90) reason = reason.substring(0, 90);
        final String text = activity.getString(R.string.download_failed) + ": " + reason;
        activity.runOnUiThread(() -> Toast.makeText(activity, text, Toast.LENGTH_LONG).show());
    }

    @TargetApi(Build.VERSION_CODES.N)
    private static long getContentLengthLongApi24(HttpURLConnection conn) {
        return conn.getContentLengthLong();
    }

    @TargetApi(Build.VERSION_CODES.Q)
    private Uri insertPendingMediaStoreDownload(String filename, String mime) throws IOException {
        ContentResolver resolver = activity.getContentResolver();
        ContentValues values = new ContentValues();
        values.put(MediaStore.Downloads.DISPLAY_NAME, filename);
        if (mime != null && !mime.isEmpty()) values.put(MediaStore.Downloads.MIME_TYPE, mime);
        values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + DOWNLOAD_SUBDIR);
        values.put(MediaStore.Downloads.IS_PENDING, 1);
        Uri item = resolver.insert(MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values);
        if (item == null && mime != null && !mime.isEmpty()) {
            values.remove(MediaStore.Downloads.MIME_TYPE);
            item = resolver.insert(MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values);
        }
        if (item == null) throw new IOException("MediaStore insert failed for " + filename);
        return item;
    }

    @TargetApi(Build.VERSION_CODES.Q)
    private void finalizeMediaStoreDownload(Uri item, String initialMime, String detectedMime) {
        ContentValues values = new ContentValues();
        values.put(MediaStore.Downloads.IS_PENDING, 0);
        if (detectedMime != null && !detectedMime.isEmpty()
                && !"application/octet-stream".equals(detectedMime)
                && !detectedMime.equals(initialMime)) {
            values.put(MediaStore.Downloads.MIME_TYPE, detectedMime);
        }
        try {
            activity.getContentResolver().update(item, values, null, null);
        } catch (Exception e) {
            values.remove(MediaStore.Downloads.MIME_TYPE);
            activity.getContentResolver().update(item, values, null, null);
        }
    }

    @TargetApi(Build.VERSION_CODES.Q)
    private SavedDownloadResult saveToMediaStore(byte[] bytes, String filename, String mimetype) throws IOException {
        ContentResolver resolver = activity.getContentResolver();
        ContentValues values = new ContentValues();
        values.put(MediaStore.Downloads.DISPLAY_NAME, filename);
        if (!mimetype.isEmpty()) values.put(MediaStore.Downloads.MIME_TYPE, mimetype);
        values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + DOWNLOAD_SUBDIR);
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
        return new SavedDownloadResult(queryDisplayName(item, filename), item, "Download/" + DOWNLOAD_SUBDIR);
    }

    private SavedDownloadResult saveToDownloadsDir(byte[] bytes, String filename, String mimetype) throws IOException {
        File root = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
        File dir = new File(root, DOWNLOAD_SUBDIR);
        String location = "Download/" + DOWNLOAD_SUBDIR;
        if (!dir.isDirectory() && !dir.mkdirs()) {
            dir = root;
            location = "Download";
            if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Cannot create " + dir);
        }
        int dot = filename.lastIndexOf('.');
        String base = dot > 0 ? filename.substring(0, dot) : filename;
        String extension = dot > 0 ? filename.substring(dot) : "";
        File file = new File(dir, filename);
        for (int i = 1; file.exists(); i++) file = new File(dir, base + " (" + i + ")" + extension);
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(bytes);
        }
        MediaScannerConnection.scanFile(activity, new String[]{file.getAbsolutePath()},
                mimetype.isEmpty() ? null : new String[]{mimetype}, null);
        Uri contentUri = null;
        try {
            contentUri = FileProvider.getUriForFile(activity, activity.getPackageName() + ".fileprovider", file);
        } catch (Exception ignored) {
        }
        return new SavedDownloadResult(file.getName(), contentUri, location);
    }

    static String cleanMime(String mimetype) {
        if (mimetype == null) return "";
        int semi = mimetype.indexOf(';');
        return (semi >= 0 ? mimetype.substring(0, semi) : mimetype).trim().toLowerCase(Locale.US);
    }

    static String sanitizeDownloadName(String name, String mimetype) {
        if (name == null) name = "";
        name = name.replaceAll("[/\\\\:\\p{Cntrl}]", "_").replace("..", "_").trim();
        return blobFilename(name, mimetype);
    }

    static String blobFilename(String name, String mimetype) {
        name = name.replaceAll("[/\\\\:]", "_");
        if (name.isEmpty() || name.startsWith(".")) {
            name = "GemOrbit_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
        }
        String extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(mimetype);
        if (extension == null && "image/svg+xml".equals(mimetype)) extension = "svg";
        if (extension != null && !name.contains(".")) name += "." + extension;
        return name;
    }
}
