package org.genesis.preview;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.webkit.CookieManager;
import android.webkit.GeolocationPermissions;
import android.webkit.PermissionRequest;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import java.io.ByteArrayInputStream;
import java.util.HashMap;
import java.util.List;
import java.util.function.BooleanSupplier;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Update 78: a sealed page without a window, in which she tries out her own programs while Gen is closed. It is sealed like
 * the pages of Sandbox: JavaScript only, no network, no files, no storage, no permissions, no way into Gen. One addition: the
 * web's direct phone-to-phone connections (WebRTC) pass neither the page's own rules nor the request filter, so they are taken
 * out before the first line of a program runs.
 *
 * Every call blocks the thread of her loop and ends soon after stop(). A program that hangs loses its page, not her run.
 */
final class QuietBox {
    /** In the background Android often gives only the small cores, so a page may take longer than in front of the owner. */
    private static final long LOAD_MS = 20_000L, CALL_MS = 8_000L, LOOK_MS = 1_200L;
    private static final int TEXT = 4000, FAULTS = 8, FAULT = 300;
    /** Stands before the first script of the page and adds no line, so that the line numbers in her error messages stay right. */
    static final String GUARD = "<script>['RTCPeerConnection','webkitRTCPeerConnection','WebTransport'].forEach(function(n){try{Object.defineProperty(window,n,{value:undefined})}catch(e){}})</script>";

    /** A page without a window gets no pictures to draw, so a game would stand still in the test and hide its faults. Its clock gives the beat instead. */
    private static final String STEADY = "<script>window.requestAnimationFrame=function(f){return setTimeout(function(){f(performance.now())},16)};window.cancelAnimationFrame=function(n){clearTimeout(n)}</script>";

    private final Context c;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Object bell = new Object();
    private boolean stopped;                    // guarded by bell

    QuietBox(Context context) { c = context.getApplicationContext(); }
    void ready() { synchronized (bell) { stopped = false; } }
    void stop() { synchronized (bell) { stopped = true; bell.notifyAll(); } }

    /** Sends every input once through the program: [[input, "ok" or "error", output], …], in the same order. */
    JSONArray run(String html, List<String> inputs) throws Hands.Failed {
        JSONArray out = new JSONArray(); int next = 0;
        while (next < inputs.size()) {                                                   // a new page only after an input on which the program hung
            Page page = new Page(html); boolean hung = false;
            try {
                if (!page.loaded()) { hung = true; put(out, inputs.get(next++), false, tooLong()); continue; }
                while (next < inputs.size() && !hung) {
                    String input = inputs.get(next++), value = page.value("window.__genesisRun ? window.__genesisRun(" + JSONObject.quote(input) + ") : null", CALL_MS);
                    if (value == null) { hung = true; put(out, input, false, tooLong()); continue; }
                    JSONObject r = object(value);
                    if (r == null) put(out, input, false, Lang.t("The tool did not load (syntax error).", "Das Werkzeug ließ sich nicht laden (Syntaxfehler)."));
                    else put(out, input, r.optBoolean("ok"), r.optString("out"));
                }
            } finally { page.close(hung); }
        }
        return out;
    }

    /** Opens an app once and returns the faults it showed; an empty list means that it ran. */
    JSONArray open(String html) throws Hands.Failed {
        JSONArray faults = new JSONArray(); Page page = new Page(html); boolean hung = false;
        try {
            String value = null;
            if (page.loaded()) { rest(LOOK_MS); value = page.value("JSON.stringify({e:window.__genesisErr||[],n:document.body?document.body.children.length:0,t:document.body?document.body.innerText.length:0})", CALL_MS); }
            if (value == null) { hung = true; return faults.put(Lang.t("The page did not finish loading. A script in it probably runs without end.", "Die Seite wurde nicht fertig geladen. Wahrscheinlich läuft ein Skript darin ohne Ende.")); }
            JSONObject r = object(value); if (r == null) return faults.put(Lang.t("The page could not be checked.", "Die Seite ließ sich nicht prüfen."));
            JSONArray e = r.optJSONArray("e");
            for (int i = 0; e != null && i < e.length() && i < FAULTS; i++) faults.put(cut(e.optString(i), FAULT));
            if (faults.length() == 0 && r.optInt("n") == 0 && r.optInt("t") == 0) faults.put(Lang.t("The page stays empty: nothing is shown.", "Die Seite bleibt leer: Es wird nichts angezeigt."));
            return faults;
        } finally { page.close(hung); }
    }

    private static String tooLong() { return Lang.t("The tool took too long and was stopped.", "Das Werkzeug brauchte zu lange und wurde gestoppt."); }
    private static void put(JSONArray out, String input, boolean ok, String text) { out.put(new JSONArray().put(input).put(ok ? "ok" : "error").put(cut(text, TEXT))); }
    private static String cut(String s, int max) { return s.length() > max ? s.substring(0, max) : s; }
    /** What a script gave back is JSON that holds a text, and that text is JSON again. Null when it is nothing of the kind. */
    private static JSONObject object(String value) {
        try { String raw = new JSONArray("[" + value + "]").optString(0, "null"); return "null".equals(raw) ? null : new JSONObject(raw); } catch (JSONException e) { return null; }
    }

    /** Waits until something is true. False when the time is over. */
    private boolean await(BooleanSupplier done, long ms) throws Hands.Failed {
        long end = SystemClock.elapsedRealtime() + ms;
        synchronized (bell) {
            while (true) {
                if (stopped) throw new Hands.Failed("stopped", "");
                if (done.getAsBoolean()) return true;
                long left = end - SystemClock.elapsedRealtime(); if (left <= 0) return false;
                try { bell.wait(left); } catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new Hands.Failed("stopped", ""); }
            }
        }
    }
    private void rest(long ms) throws Hands.Failed { await(() -> false, ms); }

    /** One sealed page. The page itself lives on the main thread, her loop waits on its own. */
    private final class Page {
        private WebView w;                                                              // main thread only
        private boolean loaded, gone, broken; private int asked, answered; private String answer;       // guarded by bell

        Page(String html) {
            main.post(() -> {
                try {
                    synchronized (bell) { if (stopped) return; }
                    w = sealed(c, this);
                    // A page without a window has no size. The one of the phone is what her programs are made for.
                    DisplayMetrics m = c.getResources().getDisplayMetrics(); w.layout(0, 0, Math.max(1, m.widthPixels), Math.max(1, m.heightPixels));
                    w.loadDataWithBaseURL(null, first(html, GUARD + STEADY), "text/html", "utf-8", null);
                } catch (RuntimeException | LinkageError e) { DiagLog.add("own", "no page engine: " + e.getClass().getSimpleName()); synchronized (bell) { broken = true; bell.notifyAll(); } }
            });
        }
        void finished() { synchronized (bell) { loaded = true; bell.notifyAll(); } }
        void gone() { synchronized (bell) { gone = true; bell.notifyAll(); } }

        boolean loaded() throws Hands.Failed { boolean in = await(() -> loaded || gone || broken, LOAD_MS); check(); return in; }
        private void check() throws Hands.Failed {
            synchronized (bell) {
                if (broken) throw new Hands.Failed("error", "the phone's page engine cannot be used");
                if (gone) throw new Hands.Failed("memory", "Android ended the page engine");
            }
        }
        /** Runs a line of script. Null when no answer came in time. */
        String value(String script, long ms) throws Hands.Failed {
            final int mine; synchronized (bell) { mine = ++asked; }
            main.post(() -> { if (w != null) w.evaluateJavascript(script, v -> { synchronized (bell) { if (mine == asked) { answered = mine; answer = v; bell.notifyAll(); } } }); });
            boolean in = await(() -> answered == mine || gone, ms); check();
            synchronized (bell) { return in ? String.valueOf(answer) : null; }
        }
        /** hung: the program runs without end. Then its engine is ended, because it may be the same one that shows other pages. */
        void close(boolean hung) {
            main.post(() -> {
                if (w == null) return;
                if (hung) endEngine(w);
                try { w.destroy(); } catch (RuntimeException ignored) {}
                w = null;
            });
        }
    }

    /** Ends the engine behind a page whose script runs without end. Closing the page alone does not stop such a script, and all pages of the app can share one engine. */
    static void endEngine(WebView w) { try { if (Build.VERSION.SDK_INT >= 29 && w.getWebViewRenderProcess() != null) w.getWebViewRenderProcess().terminate(); } catch (RuntimeException ignored) {} }

    /** Puts the guard before everything a page could run, without a new line. */
    static String guarded(String html) { return first(html, GUARD); }
    /**
     * Puts a script at the very beginning, where no page can hide it in a comment or a text. Only the type of the document stands
     * before it, because a page without one is laid out in the old way; a page with one keeps that too.
     */
    private static String first(String html, String script) {
        int at = 0; while (at < html.length() && (html.charAt(at) <= ' ' || html.charAt(at) == '\uFEFF')) at++;
        if (html.regionMatches(true, at, "<!doctype", 0, 9)) { int end = html.indexOf('>', at) + 1; return html.substring(0, end) + script + html.substring(end); }
        boolean later = html.regionMatches(true, at, "<!--", 0, 4) && html.toLowerCase(java.util.Locale.ROOT).contains("<!doctype");      // a remark before the type
        return (later ? "<!doctype html>" : "") + script + html;
    }

    @SuppressLint("SetJavaScriptEnabled")
    private static WebView sealed(Context c, Page page) {
        WebView w = new WebView(c);
        WebSettings s = w.getSettings();
        s.setJavaScriptEnabled(true);
        s.setAllowFileAccess(false); s.setAllowContentAccess(false);
        s.setDomStorageEnabled(false); s.setDatabaseEnabled(false); s.setGeolocationEnabled(false);
        s.setBlockNetworkLoads(true); s.setBlockNetworkImage(true);
        s.setJavaScriptCanOpenWindowsAutomatically(false); s.setSupportMultipleWindows(false);
        s.setMediaPlaybackRequiresUserGesture(true); s.setSaveFormData(false);
        s.setCacheMode(WebSettings.LOAD_NO_CACHE);
        if (Build.VERSION.SDK_INT >= 26) s.setSafeBrowsingEnabled(false);               // nothing leaves the phone, not even a check of an address
        CookieManager.getInstance().setAcceptThirdPartyCookies(w, false);
        w.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                return new WebResourceResponse("text/plain", "utf-8", 403, "Blocked", new HashMap<>(), new ByteArrayInputStream(new byte[0]));
            }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return true; }
            @Override public void onPageFinished(WebView v, String url) { page.finished(); }
            @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) { page.gone(); return true; }
        });
        w.setWebChromeClient(new WebChromeClient() {
            @Override public void onPermissionRequest(PermissionRequest r) { r.deny(); }
            @Override public void onGeolocationPermissionsShowPrompt(String o, GeolocationPermissions.Callback g) { g.invoke(o, false, false); }
            @Override public boolean onCreateWindow(WebView v, boolean d, boolean u, android.os.Message m) { return false; }
            @Override public boolean onShowFileChooser(WebView v, ValueCallback<android.net.Uri[]> f, FileChooserParams p) { return false; }
            // A message box would stand still forever without a window; it is answered at once.
            @Override public boolean onJsAlert(WebView v, String url, String text, android.webkit.JsResult r) { r.confirm(); return true; }
            @Override public boolean onJsConfirm(WebView v, String url, String text, android.webkit.JsResult r) { r.confirm(); return true; }
            @Override public boolean onJsPrompt(WebView v, String url, String text, String given, android.webkit.JsPromptResult r) { r.confirm(given); return true; }
            @Override public boolean onJsBeforeUnload(WebView v, String url, String text, android.webkit.JsResult r) { r.confirm(); return true; }
        });
        w.setBackgroundColor(Color.BLACK);
        return w;
    }
}
