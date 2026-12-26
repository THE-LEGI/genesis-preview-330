package org.genesis.preview;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.webkit.*;
import android.widget.FrameLayout;
import java.io.ByteArrayInputStream;

/**
 * Sealed web views for creations (Update 31). Games and own tools run with JavaScript only: no network (every
 * request is answered locally with nothing), no files, no content providers, no storage, no navigation, no
 * permissions and no bridge into GENESIS. Each page also carries a strict Content Security Policy.
 * Update 78: this one is for a page the owner looks at. What she tests by herself runs in {@link QuietBox}.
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
        w.loadDataWithBaseURL(null, QuietBox.guarded(html), "text/html", "utf-8", null);
        Origin.page(d); d.show(); Viewer.track(d, true);      // Update 78: known like every other window, so it closes when Gen locks
    }
}
