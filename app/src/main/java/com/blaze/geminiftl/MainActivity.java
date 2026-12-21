/*
Copyright (c) 2017-2019 Divested Computing Group
This program is free software: you can redistribute it and/or modify
it under the terms of the GNU General Public License as published by
the Free Software Foundation, either version 3 of the License, or
(at your option) any later version.
This program is distributed in the hope that it will be useful,
but WITHOUT ANY WARRANTY; without even the implied warranty of
MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
GNU General Public License for more details.
You should have received a copy of the GNU General Public License
along with this program.  If not, see <https://www.gnu.org/licenses/>.
*/
package com.blaze.geminiftl;

import static android.webkit.WebView.HitTestResult.IMAGE_TYPE;
import android.Manifest;
import android.annotation.SuppressLint;
import android.annotation.TargetApi;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.ClipData;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Rect;

import android.media.MediaScannerConnection;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Base64;
import android.util.Log;
import android.view.ContextMenu;
import android.view.KeyEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.webkit.ConsoleMessage;
import android.webkit.CookieManager;
import android.webkit.MimeTypeMap;
import android.webkit.URLUtil;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;
import android.webkit.ValueCallback;
import android.net.Uri;

import androidx.core.content.FileProvider;
import androidx.webkit.URLUtilCompat;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import org.json.JSONObject;


import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.Locale;

public class MainActivity extends Activity {

    private WebView chatWebView = null;
    private WebSettings chatWebSettings = null;
    private CookieManager chatCookieManager = null;
    private final Context context = this;
    private String TAG ="geminiAssist";
    private String urlToLoad = "https://gemini.google.com/";
    private static final String THEME_JS_OBJECT = "geminiLiteTheme";
    private boolean focusPromptPending = false;  //opened as the digital assistant, focus the prompt once the page is ready
    private final android.os.Handler barHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable barSampler = this::sampleBars;
    private android.graphics.Bitmap barPixel;
    private boolean barSampling = false;
    private int pageColor = 0xFFFAF9F9;
    private int lastStatusColor = 0;
    private int lastNavColor = 0;
    private int lastLight = -1;
    private int barTargetStatus = 0;
    private int barTargetNav = 0;
    private long barDeadline = 0;
    private boolean barLoop = false;

    private ValueCallback<Uri[]> mUploadMessage;
    private final static int FILE_CHOOSER_REQUEST_CODE = 1;
    private final static int CAPTURE_REQUEST_CODE = 2;
    private File captureFile;  //file the camera app writes to, for <input capture>
    private Uri captureUri;
    private final static int STORAGE_PERMISSION_REQUEST_CODE = 101;

    private static final String GEMINI_ORIGIN = "https://gemini.google.com";
    private static final String DOWNLOAD_JS_OBJECT = "geminiAssistDownload";
    //A generated file can be made by a frame on another origin. Any frame may load the script and post, but the
    //script only acts inside the Gemini page and onFrameMessage() checks the page again.
    private static final java.util.Set<String> FRAME_ORIGINS = Collections.singleton("*");
    private final java.util.Map<String, androidx.webkit.JavaScriptReplyProxy> frameProxies = new java.util.HashMap<>();  //frame origin -> frame

    private android.webkit.PermissionRequest pendingPermissionRequest;  //waits for the RECORD_AUDIO runtime permission
    private String[] pendingBlobDownload;  //url, filename, mimetype waiting for the storage permission

    @Override
    protected void onPause() {
        if (chatCookieManager!=null) chatCookieManager.flush();
        super.onPause();
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            setTheme(android.R.style.Theme_DeviceDefault_DayNight);
        }
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        //Create the WebView
        chatWebView = findViewById(R.id.chatWebView);
        Diagnostics.init(getApplicationContext());
        TrackerBlocker.removeOldAssetCache(getApplicationContext());
        pageColor = savedBarColor();
        chatWebView.setBackgroundColor(pageColor);
        applySystemBars(pageColor, navFor(pageColor));
        registerForContextMenu(chatWebView);

        //Set cookie options
        chatCookieManager = CookieManager.getInstance();
        chatCookieManager.setAcceptCookie(true);
        chatCookieManager.setAcceptThirdPartyCookies(chatWebView, false);

        registerForContextMenu(chatWebView);

        chatWebView.setWebChromeClient(new WebChromeClient(){
            @Override
            public boolean onConsoleMessage(ConsoleMessage consoleMessage) {
                if (consoleMessage.message().contains("NotAllowedError: Write permission denied.")) {  //this error occurs when user copies to clipboard
                    Toast.makeText(context, R.string.error_copy,Toast.LENGTH_LONG).show();
                    return true;
                }
                return false;
            }

            @Override
            public boolean onShowFileChooser(WebView webView, ValueCallback<Uri[]> filePathCallback, FileChooserParams fileChooserParams) {
                //ACTION_GET_CONTENT grants access to the picked file, no storage permission needed
                finishUpload(null);
                mUploadMessage = filePathCallback;
                Log.d(TAG, "[onShowFileChooser] mode=" + fileChooserParams.getMode() + " capture=" + fileChooserParams.isCaptureEnabled()
                        + " accept=" + java.util.Arrays.toString(fileChooserParams.getAcceptTypes()));

                //The page asked for the camera (<input capture>). createIntent() cannot do that and opens the file picker.
                if (fileChooserParams.isCaptureEnabled() && startCapture(fileChooserParams.getAcceptTypes())) return true;

                try {
                    startActivityForResult(pickerIntent(fileChooserParams), FILE_CHOOSER_REQUEST_CODE);
                } catch (android.content.ActivityNotFoundException e) {
                    finishUpload(null);
                }
                return true;
            }

            @Override
            public void onPermissionRequest(final android.webkit.PermissionRequest request) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    if (request.getResources().length > 0 && request.getResources()[0].equals(android.webkit.PermissionRequest.RESOURCE_AUDIO_CAPTURE)) {
                        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                            request.grant(request.getResources());
                        } else {
                            // Keep the request and answer it in onRequestPermissionsResult, otherwise the first recording never starts
                            if (pendingPermissionRequest != null) pendingPermissionRequest.deny();
                            pendingPermissionRequest = request;
                            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 123);
                        }
                    } else {
                        request.deny();
                    }
                } else {
                    request.grant(request.getResources()); // For older Android versions, permissions are granted at install time
                }
            }

        });  //needed to share link

        chatWebView.setWebViewClient(new WebViewClient() {
            //Analytics and ad requests are dropped, the rest is loaded and cached by the WebView
            @Override
            public android.webkit.WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                return TrackerBlocker.intercept(request);
            }

            @Override
            public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                super.onPageStarted(view, url, favicon);
                Diagnostics.pageStarted(url);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                Diagnostics.pageFinished(url);
                scheduleBarSample();
                if (focusPromptPending) {
                    focusPromptPending = false;
                    focusPrompt();
                }
            }

            //WebResourceError is API 23+, and the framework only calls this overload on API 23+
            @TargetApi(Build.VERSION_CODES.M)
            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (request != null && request.isForMainFrame()) {
                    Log.w(TAG, "[onReceivedError] " + error.getErrorCode() + ": " + error.getDescription() + " @ " + request.getUrl());
                }
            }
        });

        chatWebView.setDownloadListener((url, userAgent, contentDisposition, mimetype, contentLength) -> {
            if (url.startsWith("data:")) {  //DownloadManager only handles http(s)
                downloadDataUrl(url, URLUtilCompat.getFilenameFromContentDisposition(contentDisposition), mimetype);
                return;
            }
            if (url.startsWith("blob:")) {  //DownloadManager only handles http(s), e.g. generated images are blobs
                downloadBlob(url, URLUtilCompat.getFilenameFromContentDisposition(contentDisposition), mimetype);
                return;
            }
            Uri source = Uri.parse(url);
            Log.d(TAG,"DownloadManager: " + url);
            DownloadManager.Request request = new DownloadManager.Request(source);
            request.addRequestHeader("Cookie", CookieManager.getInstance().getCookie(url));
            request.addRequestHeader("Accept", "text/html, application/xhtml+xml, *" + "/" + "*");
            request.addRequestHeader("Accept-Language", "en-US,en;q=0.7,he;q=0.3");
            request.addRequestHeader("Referer", url);
            request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED); //Notify client once download is completed!
            String filename = URLUtilCompat.getFilenameFromContentDisposition(contentDisposition);
            if (filename == null) filename = URLUtilCompat.guessFileName(url, contentDisposition, mimetype);  // only if getFilenameFromContentDisposition does not work and returns null
            request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, filename);
            Toast.makeText(this, getString(R.string.download) + "\n" + filename, Toast.LENGTH_SHORT).show();
            DownloadManager dm = (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
            assert dm != null;
            dm.enqueue(request);
        });

        //Bridge used by downloadBlob(). Only the Gemini origin can post to it, even in unrestricted mode.
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            WebViewCompat.addWebMessageListener(chatWebView, DOWNLOAD_JS_OBJECT, FRAME_ORIGINS,
                    (view, message, sourceOrigin, isMainFrame, replyProxy) ->
                            onFrameMessage(view, message.getData(), sourceOrigin, replyProxy));
        }
        //Downloads started by the page (blob: or data: links) are read inside the frame that made them
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)
                && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(chatWebView, readAsset("download_capture.js"), FRAME_ORIGINS);
        }
        //Pages often revoke a blob URL right after starting the download, before downloadBlob() can read it
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(chatWebView,
                    "(function(){var revoke=URL.revokeObjectURL;" +
                    "URL.revokeObjectURL=function(u){setTimeout(function(){revoke.call(URL,u);},60000);};})();",
                    Collections.singleton(GEMINI_ORIGIN));
        }

        //Resource Timing keeps only 250 entries by default, the diagnostics report wants them all
        if (Diagnostics.ENABLED && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(chatWebView,
                    "try{performance.setResourceTimingBufferSize(5000);}catch(e){}",
                    Collections.singleton(GEMINI_ORIGIN));
        }

        //Diagnostics button next to the element blocker button opens the report
        if (Diagnostics.ENABLED && WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            WebViewCompat.addWebMessageListener(chatWebView, Diagnostics.JS_OBJECT, Collections.singleton(GEMINI_ORIGIN),
                    (view, message, sourceOrigin, isMainFrame, replyProxy) -> {
                        if (isMainFrame) runOnUiThread(() -> Diagnostics.show(this, chatWebView));
                    });
        }

        //Element blocker button next to the profile icon
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(chatWebView, readAsset("element_blocker.js"),
                    Collections.singleton(GEMINI_ORIGIN));
        }

        //Light code blocks with line numbers, collapsed preview and a fullscreen viewer
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(chatWebView, readAsset("code_blocks.js"),
                    Collections.singleton(GEMINI_ORIGIN));
        }

        //System bars follow the page colour, which Gemini switches between light and dark itself
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)
                && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addWebMessageListener(chatWebView, THEME_JS_OBJECT, Collections.singleton(GEMINI_ORIGIN),
                    (view, message, sourceOrigin, isMainFrame, replyProxy) -> onPageColor(message.getData()));
            WebViewCompat.addDocumentStartJavaScript(chatWebView, readAsset("theme_sync.js"),
                    Collections.singleton(GEMINI_ORIGIN));
        }

        //Set more options
        chatWebSettings = chatWebView.getSettings();
        //Enable some WebView features
        //Set once at startup and kept: switching it with the toggle changed Gemini's layout under the user (issue #5)
        chatWebSettings.setUserAgentString(modUserAgent());
        chatWebSettings.setJavaScriptEnabled(true);
        chatWebSettings.setCacheMode(WebSettings.LOAD_DEFAULT);
        chatWebSettings.setDomStorageEnabled(true);
        //Disable some WebView features
        chatWebSettings.setAllowContentAccess(false);
        chatWebSettings.setAllowFileAccess(false);
        chatWebSettings.setBuiltInZoomControls(false);
        chatWebSettings.setDatabaseEnabled(false);
        chatWebSettings.setDisplayZoomControls(false);
        chatWebSettings.setSaveFormData(false);
        chatWebSettings.setGeolocationEnabled(false);
        chatWebSettings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);

        //Load ChatGPT
        focusPromptPending = isAssistIntent(getIntent());
        chatWebView.loadUrl(urlToLoad);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (isAssistIntent(intent) && chatWebView != null) focusPrompt();
    }

    private static boolean isAssistIntent(Intent intent) {
        return intent != null && Intent.ACTION_ASSIST.equals(intent.getAction());
    }

    //Opened from the home long-press: put the cursor in the prompt box, the page may still be rendering
    private void focusPrompt() {
        chatWebView.evaluateJavascript("(function(){var n=0;(function t(){"
                + "var e=document.querySelector('rich-textarea .ql-editor,.ql-editor,textarea');"
                + "if(e){e.focus();return;}if(++n<60)setTimeout(t,250);})();})();", null);
    }

    private boolean isNight() {
        return (getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
    }

    //Last page colour per system theme, so the bars are right before the page has loaded
    private int savedBarColor() {
        boolean night = isNight();
        return getSharedPreferences("gemini_lite", MODE_PRIVATE)
                .getInt(night ? "bar_dark" : "bar_light", night ? 0xFF000000 : 0xFFFAF9F9);
    }

    private void onPageColor(String css) {
        int color = parseCssColor(css);
        if (color == 0) return;
        pageColor = color;
        if (chatWebView != null) chatWebView.setBackgroundColor(color);
        getSharedPreferences("gemini_lite", MODE_PRIVATE).edit()
                .putInt(isNight() ? "bar_dark" : "bar_light", color).apply();
        applySystemBars(color, navFor(color));
        scheduleBarSample();
    }

    private static int parseCssColor(String css) {
        if (css == null) return 0;
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("rgba?\\(\\s*(\\d+)[,\\s]+(\\d+)[,\\s]+(\\d+)(?:[,/\\s]+([\\d.]+))?\\s*\\)").matcher(css);
        if (!m.find()) return 0;
        try {
            if (m.group(4) != null && Float.parseFloat(m.group(4)) < 0.5f) return 0;  //transparent
            return 0xFF000000 | ((Integer.parseInt(m.group(1)) & 0xFF) << 16)
                    | ((Integer.parseInt(m.group(2)) & 0xFF) << 8) | (Integer.parseInt(m.group(3)) & 0xFF);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static boolean isLight(int color) {
        return (android.graphics.Color.red(color) * 299 + android.graphics.Color.green(color) * 587
                + android.graphics.Color.blue(color) * 114) / 1000 > 140;
    }

    private static int navFor(int page) {
        return isLight(page) ? 0xFFF0F4F9 : 0xFF1E1F20;
    }

    private static boolean differs(int a, int b) {
        return Math.abs(android.graphics.Color.red(a) - android.graphics.Color.red(b)) >= 4
                || Math.abs(android.graphics.Color.green(a) - android.graphics.Color.green(b)) >= 4
                || Math.abs(android.graphics.Color.blue(a) - android.graphics.Color.blue(b)) >= 4;
    }

    private void scheduleBarSample() {
        barDeadline = android.os.SystemClock.uptimeMillis() + 1000;
        if (barLoop) return;
        barLoop = true;
        barHandler.post(barSampler);
    }

    private static int lum(int c) {
        return android.graphics.Color.red(c) * 299 + android.graphics.Color.green(c) * 587 + android.graphics.Color.blue(c) * 114;
    }

    private static int approach(int cur, int target) {
        if (cur == 0 || cur == target) return target;
        int out = 0xFF000000;
        for (int shift = 16; shift >= 0; shift -= 8) {
            int c = (cur >> shift) & 0xFF;
            int t = (target >> shift) & 0xFF;
            int d = t - c;
            out |= (Math.abs(d) <= 2 ? t : c + d / 2) << shift;
        }
        return out;
    }

    private static int dimmed(int base, int top, int page) {
        int out = 0xFF000000;
        for (int shift = 16; shift >= 0; shift -= 8) {
            float f = Math.min(1f, ((top >> shift) & 0xFF) / (float) Math.max(1, (page >> shift) & 0xFF));
            out |= Math.round(((base >> shift) & 0xFF) * f) << shift;
        }
        return out;
    }

    private void barStep(int targetStatus, int targetNav) {
        long now = android.os.SystemClock.uptimeMillis();
        if (targetStatus != barTargetStatus || targetNav != barTargetNav) {
            barTargetStatus = targetStatus;
            barTargetNav = targetNav;
            barDeadline = Math.max(barDeadline, now + 400);
        }
        int status = approach(lastStatusColor, targetStatus);
        int nav = approach(lastNavColor, targetNav);
        applySystemBars(status, nav);
        barSampling = false;
        if (now < barDeadline || status != targetStatus || nav != targetNav) {
            barHandler.postDelayed(barSampler, 24);
        } else {
            barLoop = false;
        }
    }

    private interface PixelListener {
        void onPixel(int color);
    }

    private void samplePixel(int x, int y, PixelListener listener) {
        try {
            android.view.PixelCopy.request(getWindow(), new Rect(x, y, x + 1, y + 1), barPixel,
                    result -> listener.onPixel(result == android.view.PixelCopy.SUCCESS
                            ? (barPixel.getPixel(0, 0) | 0xFF000000) : 0),
                    barHandler);
        } catch (IllegalArgumentException e) {
            listener.onPixel(0);
        }
    }

    private void sampleBars() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || chatWebView == null
                || !chatWebView.isShown() || chatWebView.getWidth() < 16 || chatWebView.getHeight() < 16) {
            barLoop = false;
            return;
        }
        if (barSampling) {
            barHandler.postDelayed(barSampler, 24);
            return;
        }
        if (barPixel == null) barPixel = android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888);
        int[] loc = new int[2];
        chatWebView.getLocationInWindow(loc);
        final int x = loc[0] + 6;
        final int topY = loc[1] + 3;
        final int bottomY = loc[1] + chatWebView.getHeight() - 3;
        barSampling = true;
        samplePixel(x, topY, top -> {
            if (top == 0) {
                barSampling = false;
                barLoop = false;
                return;
            }
            if (!differs(top, pageColor)) {
                barStep(pageColor, navFor(pageColor));
                return;
            }
            samplePixel(x, bottomY, bottom -> {
                int estimate = dimmed(navFor(pageColor), top, pageColor);
                barStep(top, bottom != 0 && lum(bottom) > lum(estimate) ? bottom : estimate);
            });
        });
    }

    private static final class BarsBackground extends android.graphics.drawable.Drawable {
        private final View root;
        private final int top;
        private final int bottom;
        private final android.graphics.Paint paint = new android.graphics.Paint();

        BarsBackground(View root, int top, int bottom) {
            this.root = root;
            this.top = top;
            this.bottom = bottom;
        }

        @Override
        public void draw(android.graphics.Canvas canvas) {
            Rect b = getBounds();
            int inset = root == null ? 0 : root.getPaddingBottom();
            paint.setColor(top);
            canvas.drawRect(b.left, b.top, b.right, b.bottom - inset, paint);
            paint.setColor(bottom);
            canvas.drawRect(b.left, b.bottom - inset, b.right, b.bottom, paint);
        }

        @Override
        public void setAlpha(int alpha) {
        }

        @Override
        public void setColorFilter(android.graphics.ColorFilter colorFilter) {
        }

        @SuppressWarnings("deprecation")
        @Override
        public int getOpacity() {
            return android.graphics.PixelFormat.OPAQUE;
        }
    }

    @SuppressWarnings("deprecation")
    private void applySystemBars(int status, int nav) {
        if (status == lastStatusColor && nav == lastNavColor) return;
        lastStatusColor = status;
        lastNavColor = nav;
        int light = (isLight(status) ? 1 : 0) | (isLight(nav) ? 2 : 0);
        boolean appearanceChanged = light != lastLight;
        lastLight = light;
        Window window = getWindow();
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        window.setBackgroundDrawable(new BarsBackground(chatWebView == null ? null : (View) chatWebView.getParent(), status, nav));
        window.setStatusBarColor(status);
        window.setNavigationBarColor(nav);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) window.setNavigationBarContrastEnforced(false);

        if (!appearanceChanged) return;
        boolean lightStatus = isLight(status);
        boolean lightNav = isLight(nav);
        View decor = window.getDecorView();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            android.view.WindowInsetsController controller = window.getInsetsController();
            if (controller != null) {
                int s = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS;
                int n = android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                controller.setSystemBarsAppearance(lightStatus ? s : 0, s);
                controller.setSystemBarsAppearance(lightNav ? n : 0, n);
            }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            int flags = decor.getSystemUiVisibility();
            flags = lightStatus ? flags | View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR : flags & ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                flags = lightNav ? flags | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : flags & ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            }
            decor.setSystemUiVisibility(flags);
        }
    }

    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent ev) {
        int action = ev.getActionMasked();
        if (action == android.view.MotionEvent.ACTION_UP || action == android.view.MotionEvent.ACTION_CANCEL) scheduleBarSample();
        return super.dispatchTouchEvent(ev);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event.getAction() == KeyEvent.ACTION_UP) scheduleBarSample();
        return super.dispatchKeyEvent(event);
    }

    @Override
    protected void onResume() {
        super.onResume();
        scheduleBarSample();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
    }

    //Back closes the open sidebar, menu or dialog first. Otherwise it goes back in history, then leaves.
    private void handleBack() {
        chatWebView.evaluateJavascript("(function(){function v(e){var r=e.getBoundingClientRect(),c=getComputedStyle(e);return r.width>0&&r.height>0&&c.visibility!=='hidden'&&c.display!=='none';}var b=document.querySelectorAll('.mat-drawer-backdrop.mat-drawer-shown,.mat-sidenav-backdrop.mat-drawer-shown,.cdk-overlay-backdrop.cdk-overlay-backdrop-showing');for(var i=b.length-1;i>=0;i--){if(v(b[i])){b[i].click();return true;}}if(window.matchMedia('(max-width: 840px)').matches){var d=document.querySelector('.mat-drawer-opened');if(d&&v(d)){var x=d.querySelector('button[aria-label*=\"lose\" i],button[aria-label*=\"ollapse\" i]')||document.querySelector('[data-test-id=\"side-nav-menu-button\"],button[aria-label=\"Main menu\"]');if(x){x.click();return true;}}}return false;})()", value -> {
            if ("true".equals(value)) return;
            if (chatWebView.canGoBack() && !"about:blank".equals(chatWebView.getUrl())) {
                chatWebView.goBack();
            } else {
                finish();
            }
        });
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        //Credit (CC BY-SA 3.0): https://stackoverflow.com/a/6077173
        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            switch (keyCode) {
                case KeyEvent.KEYCODE_BACK:
                    handleBack();
                    return true;
            }
        }
        return super.onKeyDown(keyCode, event);
    }

    private String readAsset(String name) {
        try (java.io.InputStream in = getAssets().open(name)) {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) > 0) out.write(buffer, 0, read);
            return out.toString("UTF-8");
        } catch (IOException e) {
            Log.e(TAG, "[readAsset] " + name, e);
            return "";
        }
    }

    //A blob URL only exists inside the page that created it, so the page reads it and posts the bytes back
    private void downloadBlob(String url, String filename, String mimetype) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            Log.w(TAG, "[downloadBlob] WEB_MESSAGE_LISTENER not supported");
            downloadFailed(new IOException("WebView too old, update it"));
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && Build.VERSION.SDK_INT < Build.VERSION_CODES.Q
                && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            pendingBlobDownload = new String[]{url, filename, mimetype};
            requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, STORAGE_PERMISSION_REQUEST_CODE);
            return;
        }
        if (!url.startsWith("blob:" + GEMINI_ORIGIN + "/")) {  //made by another frame, only that frame can read it
            askFrame(url, filename, mimetype);
            return;
        }
        Log.d(TAG, "[downloadBlob] " + url);
        String js = "(function(){" +
                "var post=function(m){" + DOWNLOAD_JS_OBJECT + ".postMessage(JSON.stringify(m));};" +
                "fetch(" + JSONObject.quote(url) + ")" +
                ".then(function(r){return r.blob();})" +
                ".then(function(b){" +
                "var fr=new FileReader();" +
                "fr.onload=function(){post({name:" + JSONObject.quote(filename == null ? "" : filename) +
                ",type:b.type||" + JSONObject.quote(mimetype == null ? "" : mimetype) + ",data:fr.result});};" +
                "fr.onerror=function(){post({error:String(fr.error)});};" +
                "fr.readAsDataURL(b);})" +
                ".catch(function(e){post({error:String(e)});});" +
                "})();";
        chatWebView.evaluateJavascript(js, null);
    }

    //Every frame registers at load, so a blob made by a frame on another origin can be read by that frame
    private void onFrameMessage(WebView view, String data, Uri sourceOrigin, androidx.webkit.JavaScriptReplyProxy replyProxy) {
        if (data == null || view == null) return;
        String page = view.getUrl();
        if (page == null || !page.startsWith(GEMINI_ORIGIN + "/")) return;  //only frames inside the Gemini page may save files
        if (data.startsWith("{\"hello\"")) {
            frameProxies.put(originKey(String.valueOf(sourceOrigin)), replyProxy);
            return;
        }
        onBlobReceived(data);
    }

    private static String originKey(String origin) {
        return origin.endsWith("/") ? origin.substring(0, origin.length() - 1) : origin;
    }

    //"blob:https://host/uuid" -> "https://host", "blob:null/uuid" -> "null"
    private static String blobOrigin(String url) {
        String rest = url.substring(5);
        int scheme = rest.indexOf("//");
        int slash = rest.indexOf('/', scheme >= 0 ? scheme + 2 : 0);
        return originKey(slash < 0 ? rest : rest.substring(0, slash));
    }

    private void askFrame(String url, String filename, String mimetype) {
        String origin = blobOrigin(url);
        androidx.webkit.JavaScriptReplyProxy proxy = frameProxies.get(origin);
        if (proxy == null) {
            Log.w(TAG, "[askFrame] no frame for " + url);
            downloadFailed(new IOException("blob from " + origin + ", frame not reachable"));
            return;
        }
        Log.d(TAG, "[askFrame] " + url);
        try {
            proxy.postMessage("{\"get\":" + JSONObject.quote(url)
                    + ",\"name\":" + JSONObject.quote(filename == null ? "" : filename)
                    + ",\"type\":" + JSONObject.quote(mimetype == null ? "" : mimetype) + "}");
        } catch (RuntimeException e) {
            downloadFailed(e);
        }
    }

    private void onBlobReceived(String json) {
        new Thread(() -> {  //decoding and writing a large file would block the UI thread
            try {
                JSONObject blob = new JSONObject(json);
                if (blob.has("error")) throw new IOException(blob.getString("error"));
                String data = blob.getString("data");
                byte[] bytes = Base64.decode(data.substring(data.indexOf(',') + 1), Base64.DEFAULT);
                String type = blob.optString("type");
                if (type.isEmpty() && data.startsWith("data:")) type = data.substring(5, Math.max(5, data.indexOf(';')));
                saveDownload(bytes, blob.optString("name"), type);
            } catch (Exception e) {
                downloadFailed(e);
            }
        }).start();
    }

    //DownloadManager cannot fetch data: links, so decode them here
    private void downloadDataUrl(String url, String filename, String mimetype) {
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
                saveDownload(bytes, filename, type);
            } catch (Exception e) {
                downloadFailed(e);
            }
        }).start();
    }

    //"image/svg+xml;charset=utf-8" -> "image/svg+xml"
    private static String cleanMime(String mimetype) {
        if (mimetype == null) return "";
        int semi = mimetype.indexOf(';');
        return (semi >= 0 ? mimetype.substring(0, semi) : mimetype).trim().toLowerCase(Locale.US);
    }

    private void saveDownload(byte[] bytes, String name, String mimetype) throws IOException {
        String mime = cleanMime(mimetype);
        String filename = blobFilename(name == null ? "" : name, mime);
        String saved;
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
        final String shown = saved;
        runOnUiThread(() -> Toast.makeText(context, getString(R.string.download_saved) + "\n" + shown, Toast.LENGTH_SHORT).show());
    }

    private void downloadFailed(Throwable e) {
        Log.e(TAG, "[download] failed", e);
        String reason = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
        if (reason.length() > 90) reason = reason.substring(0, 90);
        final String text = getString(R.string.download_failed) + ": " + reason;
        runOnUiThread(() -> Toast.makeText(context, text, Toast.LENGTH_LONG).show());
    }

    private static String blobFilename(String name, String mimetype) {
        name = name.replaceAll("[/\\\\:]", "_");  //never let the page pick a directory
        if (name.isEmpty() || name.startsWith(".")) {
            name = "Gemini_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
        }
        String extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(mimetype);
        if (extension == null && "image/svg+xml".equals(mimetype)) extension = "svg";
        if (extension != null && !name.contains(".")) name += "." + extension;
        return name;
    }

    @TargetApi(Build.VERSION_CODES.Q)
    private String saveToMediaStore(byte[] bytes, String filename, String mimetype) throws IOException {
        ContentResolver resolver = getContentResolver();
        ContentValues values = new ContentValues();
        values.put(MediaStore.Downloads.DISPLAY_NAME, filename);
        if (!mimetype.isEmpty()) values.put(MediaStore.Downloads.MIME_TYPE, mimetype);  //empty: let MediaStore infer it from the name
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
        return filename;
    }

    private String saveToDownloadsDir(byte[] bytes, String filename, String mimetype) throws IOException {
        File dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Cannot create " + dir);
        int dot = filename.lastIndexOf('.');
        String base = dot > 0 ? filename.substring(0, dot) : filename;
        String extension = dot > 0 ? filename.substring(dot) : "";
        File file = new File(dir, filename);
        for (int i = 1; file.exists(); i++) file = new File(dir, base + " (" + i + ")" + extension);  //do not overwrite
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(bytes);
        }
        MediaScannerConnection.scanFile(context, new String[]{file.getAbsolutePath()},
                mimetype.isEmpty() ? null : new String[]{mimetype}, null);
        return file.getName();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent intent) {
        super.onActivityResult(requestCode, resultCode, intent);
        if (requestCode == FILE_CHOOSER_REQUEST_CODE) {
            finishUpload(pickedUris(resultCode, intent));
        } else if (requestCode == CAPTURE_REQUEST_CODE) {
            File file = captureFile;
            Uri uri = captureUri;
            captureFile = null;
            captureUri = null;
            Uri[] result = null;
            if (resultCode == RESULT_OK) {
                if (file != null && file.length() > 0) result = new Uri[]{uri};
                else if (file == null && intent != null && intent.getData() != null) result = new Uri[]{intent.getData()};  //sound recorder
            }
            if (result == null && file != null) file.delete();  //cancelled, drop the empty file
            finishUpload(result);
        }
    }

    //Answers the page's file chooser once. Null means nothing was chosen.
    private void finishUpload(Uri[] result) {
        ValueCallback<Uri[]> callback = mUploadMessage;
        mUploadMessage = null;
        if (callback != null) callback.onReceiveValue(result);
    }

    //parseResult() only reads getData(), so a multi selection (ClipData) came back empty and nothing was attached
    private static Uri[] pickedUris(int resultCode, Intent intent) {
        if (resultCode != RESULT_OK || intent == null) return null;
        ArrayList<Uri> uris = new ArrayList<>();
        ClipData clip = intent.getClipData();
        if (clip != null) {
            for (int i = 0; i < clip.getItemCount(); i++) {
                Uri uri = clip.getItemAt(i).getUri();
                if (uri != null && !uris.contains(uri)) uris.add(uri);
            }
        }
        Uri single = intent.getData();
        if (single != null && !uris.contains(single)) uris.add(single);
        return uris.isEmpty() ? null : uris.toArray(new Uri[0]);
    }

    //Picker for the accept types the page asked for (all of them, not only the first), with multi select when allowed
    private static Intent pickerIntent(WebChromeClient.FileChooserParams params) {
        java.util.LinkedHashSet<String> types = new java.util.LinkedHashSet<>();
        boolean any = false;
        String[] accept = params.getAcceptTypes();
        if (accept != null) {
            for (String raw : accept) {
                if (raw == null) continue;
                for (String part : raw.split(",")) {
                    String type = part.trim().toLowerCase(Locale.US);
                    if (type.isEmpty()) continue;
                    if (type.startsWith(".")) type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(type.substring(1));
                    if (type == null || type.indexOf('/') < 0) any = true;  //unknown extension, do not filter
                    else types.add(type);
                }
            }
        }
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        if (any || types.isEmpty()) {
            intent.setType("*/*");
        } else if (types.size() == 1) {
            intent.setType(types.iterator().next());
        } else {
            intent.setType("*/*");
            intent.putExtra(Intent.EXTRA_MIME_TYPES, types.toArray(new String[0]));
        }
        if (params.getMode() == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE) {
            intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        }
        return intent;
    }

    private static String captureKind(String[] accept) {
        boolean image = false, video = false, audio = false;
        if (accept != null) {
            for (String raw : accept) {
                String type = raw == null ? "" : raw.trim().toLowerCase(Locale.US);
                if (type.startsWith("image/")) image = true;
                else if (type.startsWith("video/")) video = true;
                else if (type.startsWith("audio/")) audio = true;
            }
        }
        if (video && !image) return "video";
        if (audio && !image && !video) return "audio";
        return "image";
    }

    //Opens the camera (or video / sound recorder). The camera app needs no permission from this app, so CAMERA must stay out of the manifest.
    //Returns false when it cannot start, so the caller falls back to the file picker.
    private boolean startCapture(String[] accept) {
        String kind = captureKind(accept);
        try {
            Intent intent;
            if ("audio".equals(kind)) {
                intent = new Intent(MediaStore.Audio.Media.RECORD_SOUND_ACTION);
            } else {
                boolean video = "video".equals(kind);
                File dir = new File(getCacheDir(), "captures");
                if (!dir.isDirectory() && !dir.mkdirs()) return false;
                File[] old = dir.listFiles();
                long limit = System.currentTimeMillis() - 24L * 60 * 60 * 1000;  //an earlier capture may still be waiting to be sent
                if (old != null) {
                    for (File f : old) {
                        if (f.lastModified() < limit) f.delete();
                    }
                }
                String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
                captureFile = new File(dir, (video ? "VID_" : "IMG_") + stamp + (video ? ".mp4" : ".jpg"));
                captureUri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", captureFile);
                intent = new Intent(video ? MediaStore.ACTION_VIDEO_CAPTURE : MediaStore.ACTION_IMAGE_CAPTURE);
                intent.putExtra(MediaStore.EXTRA_OUTPUT, captureUri);
                intent.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
                intent.setClipData(ClipData.newRawUri("", captureUri));
            }
            startActivityForResult(intent, CAPTURE_REQUEST_CODE);
            return true;
        } catch (RuntimeException e) {  //includes ActivityNotFoundException
            Log.w(TAG, "[startCapture] " + kind, e);
            captureFile = null;
            captureUri = null;
            return false;
        }
    }

    @Override
    public void onCreateContextMenu(ContextMenu menu, View v, ContextMenu.ContextMenuInfo menuInfo) {
        super.onCreateContextMenu(menu, v, menuInfo);
        WebView.HitTestResult result = chatWebView.getHitTestResult();
        String url = "";
        if (result.getExtra() != null) {
            if (result.getType() == IMAGE_TYPE) {
                url = result.getExtra();
                if (url.startsWith("blob:")) {
                    downloadBlob(url, null, null);
                    return;
                }
                Uri source = Uri.parse(url);
                DownloadManager.Request request = new DownloadManager.Request(source);
                request.addRequestHeader("Cookie", CookieManager.getInstance().getCookie(url));
                request.addRequestHeader("Accept", "text/html, application/xhtml+xml, *" + "/" + "*");
                request.addRequestHeader("Accept-Language", "en-US,en;q=0.7,he;q=0.3");
                request.addRequestHeader("Referer", url);
                request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED); //Notify client once download is completed!
                String filename = URLUtil.guessFileName(url, null, "image/jpeg");
                request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, filename);
                Toast.makeText(this, getString(R.string.download) + "\n" + filename, Toast.LENGTH_SHORT).show();
                DownloadManager dm = (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
                assert dm != null;
                dm.enqueue(request);
            }
        }
    }

    public String modUserAgent() {
        return WebSettings.getDefaultUserAgent(context)
                .replace("; wv", "")
                .replaceAll("Version/[\\d.]+\\s", "");
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        boolean granted = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
        if (requestCode == 123) {
            if (pendingPermissionRequest != null) {  //answer the WebView request that was waiting for this
                if (granted) pendingPermissionRequest.grant(pendingPermissionRequest.getResources());
                else pendingPermissionRequest.deny();
                pendingPermissionRequest = null;
            }
            if (!granted) {
                Toast.makeText(context, R.string.mic_permission_denied, Toast.LENGTH_SHORT).show();
            }
        }
        if (requestCode == STORAGE_PERMISSION_REQUEST_CODE) {
            String[] download = pendingBlobDownload;
            pendingBlobDownload = null;
            if (granted && download != null) downloadBlob(download[0], download[1], download[2]);
            else Toast.makeText(context, R.string.download_failed, Toast.LENGTH_SHORT).show();
        }
    }

}
