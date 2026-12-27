package com.blaze.geminiftl;

import android.app.Application;
import android.content.Context;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Lightweight Application class that pre-warms local asset scripts and theme preferences
 * on a background thread before MainActivity inflates WebView.
 */
public class GeminiApp extends Application {
    private static final String TAG = "GeminiApp";
    private static final String[] PRELOAD_ASSETS = {
            "download_capture.js",
            "clean_promos.js",
            "code_blocks.js",
            "theme_sync.js",
            "notify_bridge.js",
            "antigravity_state.js"
    };
    private static final ConcurrentHashMap<String, String> ASSET_CACHE = new ConcurrentHashMap<>();

    @Override
    public void onCreate() {
        super.onCreate();
        final Context app = getApplicationContext();
        // Initialize app-default-route VPN monitor immediately before any Activity/WebView starts
        VpnGuard.init(app);
        new Thread(() -> {
            // Warm up theme SharedPreferences disk read off the UI thread
            app.getSharedPreferences("gemini_lite", MODE_PRIVATE).getInt("bar_light", 0xFFFAF9F9);
            // Preload local JS assets into memory so MainActivity.onCreate hits RAM directly
            for (String name : PRELOAD_ASSETS) {
                getAsset(app, name);
            }
        }, "glp-prewarm").start();
    }

    static String getAsset(Context context, String name) {
        String cached = ASSET_CACHE.get(name);
        if (cached != null) return cached;
        try (InputStream in = context.getAssets().open(name)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) > 0) out.write(buffer, 0, read);
            String content = out.toString("UTF-8");
            ASSET_CACHE.put(name, content);
            return content;
        } catch (IOException e) {
            Log.e(TAG, "[getAsset] " + name, e);
            return "";
        }
    }
}
