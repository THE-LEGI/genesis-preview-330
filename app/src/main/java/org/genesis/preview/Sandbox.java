package org.genesis.preview;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.webkit.*;
import android.widget.FrameLayout;
import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Sealed web views for creations (Update 31). Games and own tools run with JavaScript only: no network (every
 * request is answered locally with nothing), no files, no content providers, no storage, no navigation, no
 * permissions and no bridge into GENESIS. Each page also carries a strict Content Security Policy.
 */
final class Sandbox {
    private Sandbox() {}

    @SuppressLint("SetJavaScriptEnabled")
    static WebView sealed(Activity a) {
        WebView w = new WebView(a);
        WebSettings s = w.getSettings();
        s.setJavaScriptEnabled(true);
        s.setAllowFileAccess(false); s.setAllowContentAccess(false);
        s.setDomStorageEnabled(false); s.setDatabaseEnabled(false); s.setGeolocationEnabled(false);
        s.setBlockNetworkLoads(true); s.setBlockNetworkImage(true);
        s.setJavaScriptCanOpenWindowsAutomatically(false); s.setSupportMultipleWindows(false);
        s.setMediaPlaybackRequiresUserGesture(true); s.setSaveFormData(false);
        s.setCacheMode(WebSettings.LOAD_NO_CACHE);
        if (android.os.Build.VERSION.SDK_INT >= 26) s.setSafeBrowsingEnabled(false); // nothing leaves the phone, not even a URL check
        CookieManager.getInstance().setAcceptThirdPartyCookies(w, false);
        w.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                return new WebResourceResponse("text/plain", "utf-8", 403, "Blocked", new java.util.HashMap<>(), new ByteArrayInputStream(new byte[0]));
            }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return true; }
            @Override public boolean onRenderProcessGone(WebView v, android.webkit.RenderProcessGoneDetail d) { DiagLog.add("browser", "Android ended the engine of a creation"); return true; }
        });
        w.setWebChromeClient(new WebChromeClient() {
            @Override public void onPermissionRequest(PermissionRequest r) { r.deny(); }
            @Override public void onGeolocationPermissionsShowPrompt(String o, GeolocationPermissions.Callback c) { c.invoke(o, false, false); }
            @Override public boolean onCreateWindow(WebView v, boolean d, boolean u, android.os.Message m) { return false; }
            @Override public boolean onShowFileChooser(WebView v, ValueCallback<android.net.Uri[]> f, FileChooserParams p) { return false; }
        });
        w.setBackgroundColor(Color.BLACK);
        return w;
    }

    /** Plays a game full screen. Back or ✕ closes it and destroys the page. */
    static void play(Activity a, String html, String title) {
        Dialog d = new Dialog(a, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        FrameLayout box = new FrameLayout(a);
        WebView w = sealed(a);
        box.addView(w, new FrameLayout.LayoutParams(-1, -1));
        android.widget.Button close = new android.widget.Button(a);
        close.setText(Icons.sign(a, R.drawable.ic_x, Icons.BIG)); close.setPadding(0, 0, 0, 0); close.setTextColor(Color.WHITE); close.setBackgroundColor(0x66000000);
        close.setContentDescription(Lang.t("Close game", "Spiel schließen"));
        int size = Math.round(48 * a.getResources().getDisplayMetrics().density);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(size, size, android.view.Gravity.BOTTOM | android.view.Gravity.END);
        lp.setMargins(0, 0, size / 4, size / 4);
        box.addView(close, lp);
        close.setOnClickListener(v -> d.dismiss());
        d.setContentView(box); Viewer.clear(box);      // Update 71: the close key stays clear of the phone's own bars
        d.setOnDismissListener(x -> { Viewer.track(d, false); w.loadUrl("about:blank"); w.destroy(); });
        d.setTitle(title);
        w.loadDataWithBaseURL(null, html, "text/html", "utf-8", null);
        Origin.page(d); d.show(); Viewer.track(d, true);      // Update 78: known like every other window, so it closes when Gen locks
    }

    interface ToolResult { void done(List<String[]> results, String problem); }

    /**
     * Runs a tool's run(input) for each input in a hidden sealed page. Each call gets 4 seconds; a tool that
     * hangs is stopped by destroying the page. results: {input, ok|error, output}.
     */
    static void runTool(Activity a, String html, List<String> inputs, ToolResult cb) {
        WebView w = sealed(a);
        Handler h = new Handler(Looper.getMainLooper());
        List<String[]> out = new ArrayList<>();
        boolean[] finished = {false};
        Runnable[] timeout = new Runnable[1];
        Runnable finish = () -> { if (finished[0]) return; finished[0] = true; h.removeCallbacks(timeout[0]); w.destroy(); cb.done(out, null); };
        timeout[0] = () -> {
            if (finished[0]) return; finished[0] = true; w.destroy();
            cb.done(out, Lang.t("The tool took too long and was stopped.", "Das Werkzeug brauchte zu lange und wurde gestoppt."));
        };
        int[] index = {0};
        Runnable[] next = new Runnable[1];
        next[0] = () -> {
            if (finished[0]) return;
            if (index[0] >= inputs.size()) { finish.run(); return; }
            String input = inputs.get(index[0]++);
            h.removeCallbacks(timeout[0]); h.postDelayed(timeout[0], 4000);
            w.evaluateJavascript("window.__genesisRun ? window.__genesisRun(" + JSONObject.quote(input) + ") : null", value -> {
                String text = null; boolean ok = false;
                try {
                    String raw = new JSONArray("[" + value + "]").optString(0, null);
                    if (raw != null && !"null".equals(raw)) { JSONObject r = new JSONObject(raw); ok = r.optBoolean("ok"); text = r.optString("out"); }
                } catch (org.json.JSONException ignored) {}
                if (text == null) { text = Lang.t("The tool did not load (syntax error).", "Das Werkzeug ließ sich nicht laden (Syntaxfehler)."); ok = false; }
                out.add(new String[] {input, ok ? "ok" : "error", text.length() > 4000 ? text.substring(0, 4000) : text});
                next[0].run();
            });
        };
        w.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                return new WebResourceResponse("text/plain", "utf-8", 403, "Blocked", new java.util.HashMap<>(), new ByteArrayInputStream(new byte[0]));
            }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return true; }
            @Override public boolean onRenderProcessGone(WebView v, android.webkit.RenderProcessGoneDetail d) { DiagLog.add("browser", "Android ended the engine of a creation"); return true; }
            @Override public void onPageFinished(WebView v, String url) { if (index[0] == 0 && !finished[0]) next[0].run(); }
        });
        h.postDelayed(timeout[0], 6000);
        w.loadDataWithBaseURL(null, html, "text/html", "utf-8", null);
    }

    interface AppResult { void done(List<String> errors, String problem); }

    /**
     * Update 77: opens an app of hers once in a hidden sealed page and reports its script errors, so she can fix them.
     * The page carries its own error catcher (window.__genesisErr). Nothing is shown and nothing leaves the phone.
     */
    static void checkApp(Activity a, String html, AppResult cb) {
        WebView w = sealed(a);
        Handler h = new Handler(Looper.getMainLooper());
        boolean[] finished = {false}, asked = {false};
        Runnable timeout = () -> { if (finished[0]) return; finished[0] = true; w.destroy(); cb.done(new ArrayList<>(), Lang.t("The page did not finish loading. A script in it probably runs without end.", "Die Seite wurde nicht fertig geladen. Wahrscheinlich läuft ein Skript darin ohne Ende.")); };
        w.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                return new WebResourceResponse("text/plain", "utf-8", 403, "Blocked", new java.util.HashMap<>(), new ByteArrayInputStream(new byte[0]));
            }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return true; }
            @Override public boolean onRenderProcessGone(WebView v, android.webkit.RenderProcessGoneDetail d) { DiagLog.add("browser", "Android ended the engine of a creation"); return true; }
            @Override public void onPageFinished(WebView v, String url) {
                if (asked[0] || finished[0]) return; asked[0] = true;
                // A moment for scripts that start after loading; then the collected errors are read.
                h.postDelayed(() -> { if (finished[0]) return;
                    w.evaluateJavascript("JSON.stringify({e:window.__genesisErr||[],n:document.body?document.body.children.length:0,t:document.body?document.body.innerText.length:0})", value -> {
                        if (finished[0]) return; finished[0] = true; h.removeCallbacks(timeout);
                        List<String> errors = new ArrayList<>(); String problem = null;
                        try {
                            JSONObject r = new JSONObject(new JSONArray("[" + value + "]").optString(0, "{}")); JSONArray e = r.optJSONArray("e");
                            for (int i = 0; e != null && i < e.length() && i < 8; i++) { String line = e.optString(i); errors.add(line.length() > 300 ? line.substring(0, 300) : line); }
                            if (errors.isEmpty() && r.optInt("n") == 0 && r.optInt("t") == 0) problem = Lang.t("The page stays empty: nothing is shown.", "Die Seite bleibt leer: Es wird nichts angezeigt.");
                        } catch (org.json.JSONException bad) { problem = Lang.t("The page could not be checked.", "Die Seite ließ sich nicht prüfen."); }
                        w.destroy(); cb.done(errors, problem);
                    });
                }, 1200);
            }
        });
        h.postDelayed(timeout, 8000);
        w.loadDataWithBaseURL(null, html, "text/html", "utf-8", null);
    }
}
