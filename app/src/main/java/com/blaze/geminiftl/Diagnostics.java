package com.blaze.geminiftl;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.net.TrafficStats;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Finds out where load time and data go. Every request the WebView makes passes through
 * TrackerBlocker.intercept(), which reports here whether it was blocked. The tune button next to the
 * element blocker button opens a report with data totals, page timings, a per host table and the log,
 * and a switch to turn the tracker blocking on or off for A/B tests. Nothing leaves the phone unless
 * the report is copied or shared.
 */
final class Diagnostics {
    /** Set by the workflow's Diagnostics box (-Pdiagnostics=true). Without it nothing here runs and no button shows. */
    static final boolean ENABLED = BuildConfig.DIAGNOSTICS;
    static final String JS_OBJECT = "ftlDiag";

    static final String BLOCK = "BLOCK";    //tracker host dropped
    static final String PASS = "PASS";      //WebView loads it itself

    private static final String TAG = "FtlDiag";
    private static final String PREFS = "ftl_diag";
    private static final String HISTORY_FILE = "ftl-diag-history.txt";
    private static final int MAX_EVENTS = 5000;
    private static final int LOG_LINES = 500;
    private static final int HISTORY_MAX = 30;
    private static final int[] SAMPLE_S = {5, 10, 20, 40, 60};
    private static final int HISTORY_SAMPLE = 3;  //the 40 s mark, the window the emulator test uses

    //Resource Timing keeps 250 entries by default, MainActivity raises that before the page starts
    private static final String PAGE_JS = "(function(){try{var o={};"
            + "var nav=performance.getEntriesByType('navigation')[0];"
            + "if(nav){o.ttfb=Math.round(nav.responseStart);o.dcl=Math.round(nav.domContentLoadedEventEnd);o.load=Math.round(nav.loadEventEnd);}"
            + "performance.getEntriesByType('paint').forEach(function(e){if(e.name==='first-contentful-paint')o.fcp=Math.round(e.startTime);});"
            + "var r=performance.getEntriesByType('resource');var h={};var big=[];"
            + "r.forEach(function(e){var u;try{u=new URL(e.name);}catch(x){return;}"
            + "var s=h[u.host]||(h[u.host]={n:0,k:0,u:0});s.n++;var sz=Math.max(e.transferSize||0,e.encodedBodySize||0);"
            + "if(sz>0){s.k+=sz;}else{s.u++;}"
            + "big.push([sz,u.host+u.pathname.slice(0,90),e.initiatorType,Math.round(e.duration),e.nextHopProtocol||'']);});"
            + "big.sort(function(a,b){return b[0]-a[0];});"
            + "o.count=r.length;o.hosts=h;o.big=big.slice(0,15);o.url=location.host+location.pathname.slice(0,40);"
            + "return JSON.stringify(o);}catch(x){return JSON.stringify({err:String(x)});}})()";

    static volatile boolean blockEnabled = true;

    private static final Object LOCK = new Object();
    private static final ArrayDeque<Event> events = new ArrayDeque<>();
    private static final TreeMap<String, HostStat> hosts = new TreeMap<>();
    private static final ArrayList<String> pages = new ArrayList<>();
    private static final long[] rxAt = new long[SAMPLE_S.length];
    private static final long[] txAt = new long[SAMPLE_S.length];

    private static boolean started;
    private static long launchElapsed;
    private static long resetElapsed;
    private static long rx0, tx0, rxReset, txReset;
    private static volatile long webCacheAtLaunch = -1;
    private static long firstFinishMs = -1;
    private static boolean blockAtLaunch;
    private static Dialog current;

    private static final class Event {
        long t;
        String kind, method, host, path, dest;
    }

    private static final class HostStat {
        int n, block;
    }

    private Diagnostics() {}

    static synchronized void init(final Context context) {
        if (!ENABLED || started) return;
        started = true;
        final Context app = context.getApplicationContext();
        SharedPreferences p = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        blockEnabled = p.getBoolean("block", true);
        blockAtLaunch = blockEnabled;
        launchElapsed = SystemClock.elapsedRealtime();
        resetElapsed = launchElapsed;
        int uid = Process.myUid();
        rx0 = rxReset = TrafficStats.getUidRxBytes(uid);
        tx0 = txReset = TrafficStats.getUidTxBytes(uid);
        Arrays.fill(rxAt, -2);
        Arrays.fill(txAt, -2);
        Handler h = new Handler(Looper.getMainLooper());
        for (int i = 0; i < SAMPLE_S.length; i++) {
            final int idx = i;
            h.postDelayed(new Runnable() {
                @Override
                public void run() {
                    sample(app, idx);
                }
            }, SAMPLE_S[i] * 1000L);
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                webCacheAtLaunch = dirSize(new File(app.getCacheDir(), "WebView"));
            }
        }, "diag-init").start();
    }

    // ---- switches

    private static void setBlock(Context c, boolean value) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("block", value).apply();
        blockEnabled = value;
    }

    // ---- recording

    static void log(String kind, WebResourceRequest r) {
        if (!started) return;
        Uri u = r.getUrl();
        Event e = new Event();
        e.t = SystemClock.elapsedRealtime() - launchElapsed;
        e.kind = kind;
        e.method = r.getMethod();
        e.host = u.getHost() == null ? "?" : u.getHost();
        e.path = shortPath(e.host, u);
        Map<String, String> headers = r.getRequestHeaders();
        if (headers != null) {
            for (Map.Entry<String, String> h : headers.entrySet()) {
                if ("sec-fetch-dest".equalsIgnoreCase(h.getKey())) {
                    e.dest = h.getValue();
                    break;
                }
            }
        }
        synchronized (LOCK) {
            events.addLast(e);
            while (events.size() > MAX_EVENTS) events.removeFirst();
            HostStat s = hosts.get(e.host);
            if (s == null) {
                s = new HostStat();
                hosts.put(e.host, s);
            }
            s.n++;
            if (BLOCK.equals(kind)) s.block++;
        }
    }

    static void pageStarted(String url) {
        addPage("started ", url);
    }

    static void pageFinished(String url) {
        addPage("finished", url);
        synchronized (LOCK) {
            if (firstFinishMs < 0 && started) firstFinishMs = SystemClock.elapsedRealtime() - launchElapsed;
        }
    }

    private static void addPage(String what, String url) {
        if (!started) return;
        String shown;
        try {
            Uri u = Uri.parse(url);
            String host = u.getHost() == null ? "" : u.getHost();
            shown = host + shortPath(host, u);
        } catch (Exception e) {
            shown = "?";
        }
        synchronized (LOCK) {
            if (pages.size() < 40) {
                pages.add(String.format(Locale.US, "+%d ms  %s  %s", SystemClock.elapsedRealtime() - launchElapsed, what, shown));
            }
        }
    }

    static void resetLog() {
        synchronized (LOCK) {
            events.clear();
            hosts.clear();
            pages.clear();
            resetElapsed = SystemClock.elapsedRealtime();
            int uid = Process.myUid();
            rxReset = TrafficStats.getUidRxBytes(uid);
            txReset = TrafficStats.getUidTxBytes(uid);
        }
    }

    private static void sample(final Context app, int idx) {
        int uid = Process.myUid();
        long rx = TrafficStats.getUidRxBytes(uid);
        long tx = TrafficStats.getUidTxBytes(uid);
        boolean ok = rx != TrafficStats.UNSUPPORTED && rx0 != TrafficStats.UNSUPPORTED;
        synchronized (LOCK) {
            rxAt[idx] = ok ? rx - rx0 : -1;
            txAt[idx] = ok ? tx - tx0 : -1;
        }
        if (idx == HISTORY_SAMPLE) {
            new Thread(new Runnable() {
                @Override
                public void run() {
                    writeHistory(app);
                }
            }, "diag-history").start();
        }
    }

    // ---- history: one line per process, written 40 s after it started

    private static void writeHistory(Context app) {
        try {
            String line = String.format(Locale.US,
                    "%s | v%s | block %s%s | at start: WebView cache %s | received 5 s %s, 10 s %s, 20 s %s, 40 s %s | page finished %s",
                    new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(new Date()),
                    BuildConfig.VERSION_NAME, blockAtLaunch ? "on" : "off",
                    blockEnabled != blockAtLaunch ? " (changed during the run)" : "",
                    mb(webCacheAtLaunch),
                    mb(rxAt[0]), mb(rxAt[1]), mb(rxAt[2]), mb(rxAt[3]),
                    firstFinishMs < 0 ? "n/a" : firstFinishMs + " ms");
            File f = new File(app.getFilesDir(), HISTORY_FILE);
            List<String> lines = readLines(f);
            lines.add(line);
            while (lines.size() > HISTORY_MAX) lines.remove(0);
            Writer w = new OutputStreamWriter(new FileOutputStream(f), "UTF-8");
            try {
                for (String l : lines) w.write(l + "\n");
            } finally {
                w.close();
            }
        } catch (Exception e) {
            Log.w(TAG, "[writeHistory]", e);
        }
    }

    private static List<String> readLines(File f) {
        List<String> out = new ArrayList<>();
        if (!f.isFile()) return out;
        try {
            BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"));
            try {
                String l;
                while ((l = r.readLine()) != null) if (!l.isEmpty()) out.add(l);
            } finally {
                r.close();
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    // ---- report

    private static String build(Context ctx, String pageText) {
        StringBuilder b = new StringBuilder(32768);
        long now = SystemClock.elapsedRealtime();
        int uid = Process.myUid();
        long rx = TrafficStats.getUidRxBytes(uid);
        long tx = TrafficStats.getUidTxBytes(uid);
        boolean traffic = rx != TrafficStats.UNSUPPORTED && rx0 != TrafficStats.UNSUPPORTED;

        b.append("Gemini-Lite diagnostics\n");
        b.append("Query strings are removed from all addresses. Long hex ids outside gstatic.com are masked.\n\n");
        b.append("version ").append(BuildConfig.VERSION_NAME).append(" (").append(BuildConfig.VERSION_CODE).append(")\n");
        b.append("Android ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT).append("), ")
                .append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('\n');
        b.append("WebView ").append(webViewVersion()).append('\n');
        b.append("time ").append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date()))
                .append(", process age ").append(secs(now - launchElapsed)).append('\n');
        b.append("switches: tracker blocking ").append(blockEnabled ? "ON" : "OFF").append("\n\n");

        //File work first, so the request threads never wait for it on the lock
        long webNow = dirSize(new File(ctx.getCacheDir(), "WebView"));
        File web = new File(ctx.getCacheDir(), "WebView/Default");
        if (!web.isDirectory()) web = new File(ctx.getCacheDir(), "WebView");
        StringBuilder webParts = new StringBuilder();
        File[] kids = web.listFiles();
        if (kids != null) {
            Arrays.sort(kids);
            for (File k : kids) {
                long sz = dirSize(k);
                if (sz > 0) webParts.append("  ").append(k.getName()).append(": ").append(mb(sz)).append('\n');
            }
        }

        synchronized (LOCK) {
            b.append("== Data ==\n");
            if (traffic) {
                b.append("this app, since launch: received ").append(mb(rx - rx0)).append(", sent ").append(mb(tx - tx0)).append('\n');
                b.append("received after: ");
                for (int i = 0; i < SAMPLE_S.length; i++) {
                    if (i > 0) b.append(" | ");
                    b.append(SAMPLE_S[i]).append(" s ").append(rxAt[i] == -2 ? "-" : mb(rxAt[i]));
                }
                b.append('\n');
                if (resetElapsed != launchElapsed) {
                    b.append("since log reset (").append(secs(now - resetElapsed)).append(" ago): received ")
                            .append(mb(rx - rxReset)).append(", sent ").append(mb(tx - txReset)).append('\n');
                }
            } else {
                b.append("traffic counters are not supported on this device\n");
            }
            b.append('\n');

            b.append("== Caches ==\n");
            b.append("WebView cache now: ").append(mb(webNow))
                    .append("  (at launch: ").append(mb(webCacheAtLaunch)).append(")\n");
            b.append(webParts);
            b.append('\n');

            b.append("== By host ==\n");
            b.append("host                              reqs  pass block\n");
            List<Map.Entry<String, HostStat>> rows = new ArrayList<>(hosts.entrySet());
            java.util.Collections.sort(rows, new java.util.Comparator<Map.Entry<String, HostStat>>() {
                @Override
                public int compare(Map.Entry<String, HostStat> a, Map.Entry<String, HostStat> c) {
                    return c.getValue().n - a.getValue().n;
                }
            });
            for (Map.Entry<String, HostStat> e : rows) {
                HostStat s = e.getValue();
                b.append(String.format(Locale.US, "%-32s %5d %5d %5d\n", cut(e.getKey(), 32), s.n, s.n - s.block, s.block));
            }
            b.append('\n');

            b.append("== Page loads ==\n");
            if (pages.isEmpty()) b.append("none recorded\n");
            for (String p : pages) b.append(p).append('\n');
            b.append('\n');
        }

        b.append(pageText).append('\n');

        b.append("== History: earlier processes, measured 40 s after start ==\n");
        List<String> hist = readLines(new File(ctx.getFilesDir(), HISTORY_FILE));
        if (hist.isEmpty()) b.append("none yet\n");
        for (String h : hist) b.append(h).append('\n');
        b.append('\n');

        synchronized (LOCK) {
            int total = events.size();
            int skip = Math.max(0, total - LOG_LINES);
            b.append("== Log, last ").append(total - skip).append(" of ").append(total).append(" kept requests ==\n");
            b.append("time        kind   method  address [type]\n");
            int i = 0;
            for (Event e : events) {
                if (i++ < skip) continue;
                b.append(line(e)).append('\n');
            }
        }
        return b.toString();
    }

    private static String line(Event e) {
        return String.format(Locale.US, "%+9.3fs  %-6s %-6s  %s%s%s",
                e.t / 1000.0, e.kind, e.method, e.host, e.path,
                e.dest == null || e.dest.isEmpty() ? "" : " [" + e.dest + "]");
    }

    private static String parsePage(String raw) {
        StringBuilder b = new StringBuilder("== Page, browser side ==\n");
        try {
            Object v = new JSONTokener(raw).nextValue();
            JSONObject o = new JSONObject(String.valueOf(v));
            if (o.has("err")) return b.append("script failed: ").append(o.getString("err")).append('\n').toString();
            b.append("page ").append(o.optString("url")).append('\n');
            b.append("first byte ").append(ms(o, "ttfb")).append(", first contentful paint ").append(ms(o, "fcp"))
                    .append(", DOM ready ").append(ms(o, "dcl")).append(", load ").append(ms(o, "load")).append('\n');
            b.append("resources seen: ").append(o.optInt("count")).append('\n');
            b.append("host                              reqs  known MB  size unknown\n");
            JSONObject h = o.optJSONObject("hosts");
            if (h != null) {
                List<String> names = new ArrayList<>();
                Iterator<String> keys = h.keys();
                while (keys.hasNext()) names.add(keys.next());
                final JSONObject hh = h;
                java.util.Collections.sort(names, new java.util.Comparator<String>() {
                    @Override
                    public int compare(String a, String c) {
                        return hh.optJSONObject(c).optInt("n") - hh.optJSONObject(a).optInt("n");
                    }
                });
                for (String k : names) {
                    JSONObject s = h.getJSONObject(k);
                    b.append(String.format(Locale.US, "%-32s %5d %9.2f %13d\n", cut(k, 32), s.optInt("n"),
                            s.optDouble("k") / 1048576.0, s.optInt("u")));
                }
            }
            b.append("sizes are 0 for other origins that send no Timing-Allow-Origin, so 'known' is a lower bound\n");
            JSONArray big = o.optJSONArray("big");
            if (big != null && big.length() > 0) {
                b.append("largest with a known size:\n");
                for (int i = 0; i < big.length(); i++) {
                    JSONArray r = big.getJSONArray(i);
                    if (r.optLong(0) <= 0) break;
                    b.append(String.format(Locale.US, "%8s  %s [%s] %d ms %s\n", mb(r.optLong(0)), r.optString(1),
                            r.optString(2), r.optLong(3), r.optString(4)));
                }
            }
        } catch (Exception e) {
            b.append("no data from the page (").append(e.getClass().getSimpleName()).append(")\n");
        }
        return b.toString();
    }

    private static String ms(JSONObject o, String k) {
        return o.has(k) ? o.optLong(k) + " ms" : "n/a";
    }

    // ---- dialog

    static void show(final Activity act, final WebView wv) {
        if (current != null) {
            try {
                current.dismiss();
            } catch (Exception ignored) {
            }
        }
        final Dialog d = new Dialog(act, android.R.style.Theme_DeviceDefault_Light_NoActionBar);
        current = d;
        d.setOnDismissListener(new android.content.DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(android.content.DialogInterface dialog) {
                if (current == d) current = null;
            }
        });

        final int p = dp(act, 12);
        LinearLayout root = new LinearLayout(act);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFFFFFFFF);
        root.setFitsSystemWindows(true);
        root.setPadding(p, p, p, p);

        LinearLayout head = new LinearLayout(act);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(act);
        title.setText("Diagnostics");
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        title.setTextColor(0xFF1A1A1C);
        title.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(title);
        head.addView(button(act, "Close", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                d.dismiss();
            }
        }, false));
        root.addView(head);

        final TextView tv = new TextView(act);
        final String[] last = {""};
        final Runnable[] refresh = new Runnable[1];

        Switch swBlock = new Switch(act);
        swBlock.setText("Block tracker hosts");
        swBlock.setChecked(blockEnabled);
        swBlock.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(android.widget.CompoundButton b, boolean on) {
                setBlock(act, on);
            }
        });
        swBlock.setPadding(0, p / 2, 0, p / 2);
        root.addView(swBlock);

        TextView hint = new TextView(act);
        hint.setText("The switch applies to new requests. For a clean test, tap Clear caches and close, "
                + "open the app again, wait 40 s and read the History section.");
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        hint.setTextColor(0xFF6B7280);
        root.addView(hint);

        LinearLayout row1 = new LinearLayout(act);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        row1.addView(button(act, "Refresh", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                refresh[0].run();
            }
        }, true));
        row1.addView(button(act, "Copy", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                ClipboardManager cm = (ClipboardManager) act.getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("Gemini-Lite diagnostics", last[0]));
                Toast.makeText(act, "Report copied", Toast.LENGTH_SHORT).show();
            }
        }, true));
        row1.addView(button(act, "Share", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                share(act, last[0]);
            }
        }, true));
        root.addView(row1);

        LinearLayout row2 = new LinearLayout(act);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.addView(button(act, "Reset log", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                resetLog();
                refresh[0].run();
            }
        }, true));
        row2.addView(button(act, "Clear caches and close", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                wv.clearCache(true);
                Toast.makeText(act, "Caches cleared, closing", Toast.LENGTH_SHORT).show();
                new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        act.finishAndRemoveTask();
                        Process.killProcess(Process.myPid());
                    }
                }, 1500);
            }
        }, true));
        root.addView(row2);

        tv.setTypeface(Typeface.MONOSPACE);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        tv.setTextColor(0xFF1A1A1C);
        tv.setTextIsSelectable(true);
        tv.setHorizontallyScrolling(false);
        ScrollView sv = new ScrollView(act);
        sv.addView(tv);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        lp.topMargin = p / 2;
        root.addView(sv, lp);

        refresh[0] = new Runnable() {
            @Override
            public void run() {
                tv.setText("Collecting...");
                wv.evaluateJavascript(PAGE_JS, new android.webkit.ValueCallback<String>() {
                    @Override
                    public void onReceiveValue(String raw) {
                        final String page = parsePage(raw == null ? "null" : raw);
                        new Thread(new Runnable() {
                            @Override
                            public void run() {
                                final String text = build(act, page);
                                act.runOnUiThread(new Runnable() {
                                    @Override
                                    public void run() {
                                        last[0] = text;
                                        tv.setText(text);
                                    }
                                });
                            }
                        }, "diag-report").start();
                    }
                });
            }
        };

        d.setContentView(root);
        Window w = d.getWindow();
        if (w != null) w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        d.show();
        refresh[0].run();
    }

    private static void share(Activity act, String text) {
        try {
            File dir = new File(act.getCacheDir(), "diag");
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
            File[] old = dir.listFiles();
            if (old != null) for (File f : old) //noinspection ResultOfMethodCallIgnored
                f.delete();
            File f = new File(dir, "gemini-lite-diagnostics-" + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date()) + ".txt");
            Writer w = new OutputStreamWriter(new FileOutputStream(f), "UTF-8");
            try {
                w.write(text);
            } finally {
                w.close();
            }
            Uri uri = FileProvider.getUriForFile(act, act.getPackageName() + ".fileprovider", f);
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType("text/plain");
            i.putExtra(Intent.EXTRA_STREAM, uri);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            act.startActivity(Intent.createChooser(i, "Share report"));
        } catch (Exception e) {
            Log.w(TAG, "[share]", e);
            Toast.makeText(act, "Could not share: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private static Button button(Context c, String text, View.OnClickListener l, boolean weight) {
        Button b = new Button(c);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        b.setOnClickListener(l);
        b.setLayoutParams(weight
                ? new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return b;
    }

    // ---- helpers

    private static String shortPath(String host, Uri u) {
        String p = u.getEncodedPath();
        if (p == null || p.isEmpty()) p = "/";
        if (!host.endsWith("gstatic.com")) p = p.replaceAll("[0-9a-fA-F]{12,}", "<id>");
        if (p.length() > 110) p = p.substring(0, 50) + "..." + p.substring(p.length() - 50);
        return p;
    }

    private static String webViewVersion() {
        if (Build.VERSION.SDK_INT >= 26) {
            try {
                android.content.pm.PackageInfo pi = WebView.getCurrentWebViewPackage();
                if (pi != null) return pi.packageName + " " + pi.versionName;
            } catch (Exception ignored) {
            }
        }
        return "unknown";
    }

    private static String mb(long bytes) {
        if (bytes < 0) return "n/a";
        return String.format(Locale.US, "%.2f MB", bytes / 1048576.0);
    }

    private static String secs(long ms) {
        return String.format(Locale.US, "%.1f s", ms / 1000.0);
    }

    private static String cut(String s, int n) {
        return s.length() <= n ? s : s.substring(0, n - 1) + "~";
    }

    private static int dp(Context c, int v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics()));
    }

    static long dirSize(File f) {
        if (f == null || !f.exists()) return -1;
        if (f.isFile()) return f.length();
        long total = 0;
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) {
            long s = dirSize(k);
            if (s > 0) total += s;
        }
        return total;
    }
}
