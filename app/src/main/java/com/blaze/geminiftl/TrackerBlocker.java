package com.blaze.geminiftl;

import android.content.Context;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.util.HashMap;

/**
 * Drops analytics and ad requests. Everything else is left to the WebView and its own HTTP cache.
 * Do not add a cache of our own here: one for gstatic.com used more data and loaded slower.
 */
final class TrackerBlocker {
    private static final String[] BLOCK_HOSTS = {
            "googletagmanager.com", "google-analytics.com", "analytics.google.com",
            "doubleclick.net", "googleadservices.com", "googlesyndication.com"};

    private TrackerBlocker() {}

    /** Returns an empty response for a tracker, or null to let the WebView load the request itself. */
    static WebResourceResponse intercept(WebResourceRequest request) {
        String host = request.getUrl().getHost();
        if (host != null && Diagnostics.blockEnabled && isTracker(host)) {
            Diagnostics.log(Diagnostics.BLOCK, request);
            return new WebResourceResponse("text/plain", "utf-8", 204, "No Content",
                    new HashMap<String, String>(), new ByteArrayInputStream(new byte[0]));
        }
        Diagnostics.log(Diagnostics.PASS, request);
        return null;
    }

    /** Deletes the file cache that versions up to 1.0.3 kept, up to 256 MB. */
    static void removeOldAssetCache(Context context) {
        final File dir = new File(context.getCacheDir(), "asset-cache");
        if (!dir.isDirectory()) return;
        new Thread(() -> {
            File[] files = dir.listFiles();
            if (files != null) {
                for (File f : files) {
                    //noinspection ResultOfMethodCallIgnored
                    f.delete();
                }
            }
            //noinspection ResultOfMethodCallIgnored
            dir.delete();
        }, "asset-cache-remove").start();
    }

    private static boolean isTracker(String host) {
        for (String domain : BLOCK_HOSTS) {
            if (host.equals(domain) || host.endsWith("." + domain)) return true;
        }
        return false;
    }
}
