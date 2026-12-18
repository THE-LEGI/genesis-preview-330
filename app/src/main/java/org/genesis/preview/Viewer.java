package org.genesis.preview;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.graphics.Color;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.VideoView;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;

/**
 * Update 39: GENESIS's own browser view and her players for sound and video.
 *
 * The browser view is the phone's real browser engine with the owner in front of it. It opens HTTPS pages only,
 * asks before every download, never fills in or stores sign-in data, and refuses to read a page that asks for a
 * password. Everything stops when the view is closed; nothing keeps playing or loading in the background.
 */
final class Viewer {
    private Viewer() {}

    interface Host {
        /** The owner tapped "Read page". */
        void read(String title, String url, String text, boolean signIn);
        /** A file the owner chose was saved; the app notes it in the chat. */
        void saved(String answer, Uri uri, String mime, String pageUrl);
        int background(); int surface(); int text(); int secondary(); int accent();
        int dp(int n);
    }

    private static final List<Dialog> OPEN = new ArrayList<>();
    /** Closes the browser view and every player (leaving the app, locking). */
    private static boolean closing;
    static void closeAll() { closing = true; try { for (Dialog d : new ArrayList<>(OPEN)) try { d.dismiss(); } catch (RuntimeException ignored) {} OPEN.clear(); } finally { closing = false; } }
    private static boolean gone(Activity a) { return closing || a == null || a.isFinishing() || a.isDestroyed(); }
    /** Update 42: when Android takes the browser engine's process (usually for memory), only the browser windows close. Without this the whole app would be closed. */
    private static class Guard extends WebViewClient {
        @Override public boolean onRenderProcessGone(WebView view, android.webkit.RenderProcessGoneDetail detail) {
            DiagLog.add("browser", "Android ended the browser engine" + (Build.VERSION.SDK_INT >= 26 && detail != null && detail.didCrash() ? " (it crashed)" : " (most likely to free memory)") + "; the browser windows were closed");
            new Handler(Looper.getMainLooper()).post(Viewer::closeAll);
            return true;
        }
    }
    static boolean showing() { return !OPEN.isEmpty(); }

    static boolean allowed(String url) { return ViewerRules.allowed(url); }
    static String kind(String url) { return ViewerRules.kind(url); }
    static String clock(int millis) { return ViewerRules.clock(millis); }

    private static final String READ_JS = "(function(){var b=document.body;return JSON.stringify({title:document.title||'',text:(b?b.innerText:'').slice(0,60000),signIn:!!document.querySelector('input[type=password]')});})()";
    private static String filesScript;
    /** The page-file finder (assets/viewer_files.js), called as a function with a mode and an argument. */
    /** For her own web search: the article part of a page when it has one, so menus and footers stay out. */
    private static final String ARTICLE_JS = "(function(){var b=document.body,best=null,n=0;var c=document.querySelectorAll('article,main,[role=main],#content,.content,#main');for(var i=0;i<c.length;i++){var t=(c[i].innerText||'').length;if(t>n){n=t;best=c[i];}}var all=b?(b.innerText||''):'';var text=(best&&n>=600&&n>=all.length*0.25)?best.innerText:all;return JSON.stringify({title:document.title||'',text:text.slice(0,20000),signIn:!!document.querySelector('input[type=password]')&&all.length<2500});})()";

    private static String script(Activity a, String mode, String arg) throws Exception {
        if (filesScript == null) {
            try (java.io.InputStream in = a.getAssets().open("viewer_files.js"); java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream()) {
                byte[] b = new byte[8192]; int n; while ((n = in.read(b)) > 0) out.write(b, 0, n);
                filesScript = out.toString("UTF-8").trim();
            }
        }
        return filesScript + "(" + JSONObject.quote(mode) + "," + JSONObject.quote(arg == null ? "" : arg) + ")";
    }

    private static JSONObject object(String evaluated) throws Exception { Object v = new JSONTokener(evaluated).nextValue(); return new JSONObject(String.valueOf(v)); }
    private static JSONArray array(String evaluated) throws Exception { Object v = new JSONTokener(evaluated).nextValue(); return new JSONArray(String.valueOf(v)); }

    private static TextView chip(Activity a, Host h, String text, int color) {
        TextView v = new TextView(a); v.setText(text); v.setTextSize(15); v.setTextColor(color); v.setGravity(Gravity.CENTER);
        v.setMinWidth(h.dp(48)); v.setMinHeight(h.dp(48)); v.setPadding(h.dp(10), 0, h.dp(10), 0); v.setFocusable(true);
        return v;
    }

    private static Dialog fullScreen(Activity a, View content, int background) {
        Dialog d = new Dialog(a, android.R.style.Theme_DeviceDefault_NoActionBar);
        d.setContentView(content);
        Window w = d.getWindow();
        if (w != null) { w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT); w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(background)); }
        OPEN.add(d);
        return d;
    }

    /** Opens one HTTPS page in GENESIS's browser view. */
    static void browse(final Activity a, final String url, final Host h) { browse(a, url, h, false); }
    /** openFiles: the list of videos, pictures and sounds opens by itself once the page has loaded. */
    static void browse(final Activity a, final String url, final Host h, final boolean openFiles) {
        if (!allowed(url) || a.isFinishing()) return;
        LinearLayout root = new LinearLayout(a); root.setOrientation(LinearLayout.VERTICAL); root.setBackgroundColor(h.background());
        LinearLayout bar = new LinearLayout(a); bar.setOrientation(LinearLayout.HORIZONTAL); bar.setGravity(Gravity.CENTER_VERTICAL); bar.setBackgroundColor(h.surface());
        final TextView close = chip(a, h, "✕", h.text()); close.setContentDescription(Lang.t("Close the browser view", "Browseransicht schließen"));
        final TextView where = new TextView(a); where.setTextSize(13); where.setTextColor(h.secondary()); where.setSingleLine(true); where.setEllipsize(TextUtils.TruncateAt.END); where.setPadding(h.dp(4), 0, h.dp(4), 0);
        final TextView files = chip(a, h, Lang.t("Files", "Dateien"), h.text());
        final TextView read = chip(a, h, Lang.t("Read page", "Seite lesen"), h.accent());
        bar.addView(close); bar.addView(where, new LinearLayout.LayoutParams(0, -2, 1f)); bar.addView(files); bar.addView(read);
        root.addView(bar, new LinearLayout.LayoutParams(-1, -2));
        final ProgressBar progress = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal); progress.setMax(100);
        root.addView(progress, new LinearLayout.LayoutParams(-1, h.dp(3)));
        final FrameLayout holder = new FrameLayout(a);
        root.addView(holder, new LinearLayout.LayoutParams(-1, 0, 1f));
        final WebView web = new WebView(a);
        holder.addView(web, new FrameLayout.LayoutParams(-1, -1));
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true); s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false); s.setAllowContentAccess(false); s.setGeolocationEnabled(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setSupportMultipleWindows(false); s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setMediaPlaybackRequiresUserGesture(true); s.setSaveFormData(false);
        s.setBuiltInZoomControls(true); s.setDisplayZoomControls(false); s.setLoadWithOverviewMode(true); s.setUseWideViewPort(true);
        if (Build.VERSION.SDK_INT >= 26) { s.setSafeBrowsingEnabled(true); web.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS); }
        try { CookieManager.getInstance().setAcceptThirdPartyCookies(web, false); } catch (RuntimeException ignored) {}
        final Dialog dialog = fullScreen(a, root, h.background());
        final View[] custom = new View[1]; final WebChromeClient.CustomViewCallback[] customBack = new WebChromeClient.CustomViewCallback[1];
        final boolean[] loaded = {false}, listed = {!openFiles};
        web.setWebViewClient(new Guard() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                // Only HTTPS pages; links into other apps, files or plain http are not followed.
                return !allowed(String.valueOf(request.getUrl()));
            }
            @Override public void onPageStarted(WebView view, String target, android.graphics.Bitmap icon) { loaded[0] = false; read.setAlpha(0.4f); files.setAlpha(0.4f); where.setText(target == null ? "" : target.replaceFirst("^https://", "")); }
            @Override public void onPageFinished(WebView view, String target) { loaded[0] = true; read.setAlpha(1f); files.setAlpha(1f); where.setText(target == null ? "" : target.replaceFirst("^https://", ""));
                if (!listed[0]) { listed[0] = true; view.postDelayed(() -> { if (!gone(a) && loaded[0] && view.isAttachedToWindow()) files.performClick(); }, 2500); } }
        });
        final WebChromeClient chrome = new WebChromeClient() {
            @Override public void onProgressChanged(WebView view, int value) { progress.setProgress(value); progress.setVisibility(value >= 100 ? View.INVISIBLE : View.VISIBLE); }
            @Override public void onShowCustomView(View view, CustomViewCallback callback) {
                // Full-screen video of the page.
                if (custom[0] != null) { callback.onCustomViewHidden(); return; }
                custom[0] = view; customBack[0] = callback; holder.addView(view, new FrameLayout.LayoutParams(-1, -1)); web.setVisibility(View.GONE); bar.setVisibility(View.GONE);
            }
            @Override public void onHideCustomView() {
                if (custom[0] == null) return;
                holder.removeView(custom[0]); custom[0] = null; web.setVisibility(View.VISIBLE); bar.setVisibility(View.VISIBLE);
                if (customBack[0] != null) customBack[0].onCustomViewHidden(); customBack[0] = null;
            }
        };
        web.setWebChromeClient(chrome);
        final String agent = s.getUserAgentString();
        web.setDownloadListener((fileUrl, userAgent, disposition, mime, length) -> {
            if (!allowed(fileUrl)) return;
            askSave(a, h, fileUrl, mime == null ? "" : mime, length, agent, web.getUrl());
        });
        web.setOnLongClickListener(v -> {
            WebView.HitTestResult hit = web.getHitTestResult();
            if (hit == null || hit.getExtra() == null) return false;
            int type = hit.getType();
            if ((type == WebView.HitTestResult.IMAGE_TYPE || type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE) && allowed(hit.getExtra())) {
                // Not the small picture that is shown, but the largest one the page offers for it.
                final String shown = hit.getExtra(), page = web.getUrl();
                try { web.evaluateJavascript(script(a, "best", shown), value -> { String best = shown; try { best = object(value).optString("u", shown); } catch (Exception ignored) {} askSave(a, h, allowed(best) ? best : shown, "image/*", -1, agent, page); }); }
                catch (Exception e) { askSave(a, h, shown, "image/*", -1, agent, page); }
                return true;
            }
            return false;
        });
        close.setOnClickListener(v -> dialog.dismiss());
        read.setOnClickListener(v -> {
            if (!loaded[0]) return;
            final String page = web.getUrl();
            web.evaluateJavascript(READ_JS, value -> {
                try { JSONObject o = object(value); dialog.dismiss(); h.read(o.optString("title"), page, o.optString("text"), o.optBoolean("signIn")); }
                catch (Exception e) { where.setText(Lang.t("This page could not be read.", "Diese Seite ließ sich nicht lesen.")); }
            });
        });
        files.setOnClickListener(v -> {
            if (!loaded[0]) return;
            final String page = web.getUrl();
            try { web.evaluateJavascript(script(a, "files", ""), value -> {
                try { showFiles(a, h, array(value), agent, page); }
                catch (Exception e) { where.setText(Lang.t("No files found on this page.", "Keine Dateien auf dieser Seite gefunden.")); }
            }); } catch (Exception e) { where.setText(Lang.t("No files found on this page.", "Keine Dateien auf dieser Seite gefunden.")); }
        });
        dialog.setOnKeyListener((d, code, event) -> {
            if (code != KeyEvent.KEYCODE_BACK || event.getAction() != KeyEvent.ACTION_UP) return false;
            if (custom[0] != null) { chrome.onHideCustomView(); return true; }
            if (web.canGoBack()) { web.goBack(); return true; }
            return false;
        });
        dialog.setOnDismissListener(d -> {
            OPEN.remove(dialog);
            try { web.stopLoading(); web.loadUrl("about:blank"); holder.removeAllViews(); web.destroy(); } catch (RuntimeException ignored) {}
        });
        dialog.show();
        web.loadUrl(url);
    }

    static final int PER_KIND = 100;

    // ---- Update 41: she visits pages herself, one after another, in a window the owner can watch and stop ----

    private static String asset(Activity a, String name) throws Exception {
        try (java.io.InputStream in = a.getAssets().open(name); java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream()) {
            byte[] b = new byte[8192]; int n; while ((n = in.read(b)) > 0) out.write(b, 0, n);
            return out.toString("UTF-8").trim();
        }
    }

    /** A window with a checklist and a small browser view that loads one page at a time and runs one reading script on it. */
    private static final class Visitor {
        final Dialog dialog; final WebView web; final TextView steps, now; final android.widget.ScrollView stepScroll;
        final Handler ui = new Handler(Looper.getMainLooper()); final StringBuilder list = new StringBuilder();
        boolean closed, finished; int token; Runnable pageFinished, pageFailed; Runnable onStopped; String lastHref = "", currentUrl = "", prevUrl = "";

        Visitor(Activity a, Host h, String heading) {
            LinearLayout root = new LinearLayout(a); root.setOrientation(LinearLayout.VERTICAL); root.setBackgroundColor(h.background());
            LinearLayout bar = new LinearLayout(a); bar.setOrientation(LinearLayout.HORIZONTAL); bar.setGravity(Gravity.CENTER_VERTICAL); bar.setBackgroundColor(h.surface());
            TextView title = new TextView(a); title.setText(heading); title.setTextSize(16); title.setTextColor(h.text()); title.setSingleLine(true); title.setEllipsize(TextUtils.TruncateAt.END); title.setPadding(h.dp(16), 0, h.dp(8), 0);
            TextView stop = chip(a, h, Lang.t("Stop", "Stoppen"), Face.COLOR[Face.SAD]);
            bar.addView(title, new LinearLayout.LayoutParams(0, -2, 1f)); bar.addView(stop); root.addView(bar);
            steps = new TextView(a); steps.setTextSize(14); steps.setTextColor(h.text()); steps.setLineSpacing(h.dp(3), 1f); steps.setPadding(h.dp(16), h.dp(10), h.dp(16), h.dp(6));
            stepScroll = new android.widget.ScrollView(a); stepScroll.addView(steps); root.addView(stepScroll, new LinearLayout.LayoutParams(-1, 0, 2f));
            now = new TextView(a); now.setTextSize(12); now.setTextColor(Face.COLOR[Face.SMILE]); now.setSingleLine(true); now.setEllipsize(TextUtils.TruncateAt.MIDDLE); now.setPadding(h.dp(16), h.dp(4), h.dp(16), h.dp(6)); root.addView(now);
            web = new WebView(a);
            WebSettings s = web.getSettings(); s.setJavaScriptEnabled(true); s.setDomStorageEnabled(true); s.setAllowFileAccess(false); s.setAllowContentAccess(false); s.setGeolocationEnabled(false);
            s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW); s.setSupportMultipleWindows(false); s.setJavaScriptCanOpenWindowsAutomatically(false); s.setMediaPlaybackRequiresUserGesture(true); s.setSaveFormData(false);
            s.setBlockNetworkImage(true); s.setLoadWithOverviewMode(true); s.setUseWideViewPort(true);
            if (Build.VERSION.SDK_INT >= 26) { s.setSafeBrowsingEnabled(true); web.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS); }
            try { CookieManager.getInstance().setAcceptThirdPartyCookies(web, false); } catch (RuntimeException ignored) {}
            web.setWebViewClient(new Guard() {
                @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) { return !allowed(String.valueOf(request.getUrl())); }
                @Override public void onPageFinished(WebView view, String target) { if (target != null && !target.equals(currentUrl) && (target.equals(lastHref) || target.equals(prevUrl))) return; /* a late signal of the page before */ if (pageFinished != null) pageFinished.run(); }
                @Override public void onReceivedError(WebView view, WebResourceRequest request, android.webkit.WebResourceError error) { if (request.isForMainFrame() && pageFailed != null) pageFailed.run(); }
            });
            web.setWebChromeClient(new WebChromeClient() {
                // A page's own pop-up questions would hold up her reading; they are dismissed.
                @Override public boolean onJsAlert(WebView view, String u, String m, android.webkit.JsResult r) { r.cancel(); return true; }
                @Override public boolean onJsConfirm(WebView view, String u, String m, android.webkit.JsResult r) { r.cancel(); return true; }
                @Override public boolean onJsPrompt(WebView view, String u, String m, String d, android.webkit.JsPromptResult r) { r.cancel(); return true; }
                @Override public boolean onJsBeforeUnload(WebView view, String u, String m, android.webkit.JsResult r) { r.confirm(); return true; }
            });
            final FrameLayout holder = new FrameLayout(a); holder.addView(web, new FrameLayout.LayoutParams(-1, -1)); root.addView(holder, new LinearLayout.LayoutParams(-1, 0, 3f));
            dialog = fullScreen(a, root, h.background());
            if (dialog.getWindow() != null) dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            stop.setOnClickListener(v -> dialog.dismiss());
            dialog.setOnDismissListener(d -> {
                OPEN.remove(dialog); boolean stopped = !finished; closed = true; ui.removeCallbacksAndMessages(null);
                try { web.stopLoading(); web.loadUrl("about:blank"); holder.removeAllViews(); web.destroy(); } catch (RuntimeException ignored) {}
                if (stopped && onStopped != null) onStopped.run();
            });
            dialog.show();
        }
        void line(String mark, String text) { list.append(mark).append("  ").append(text).append('\n'); steps.setText(list.toString().trim()); stepScroll.post(() -> stepScroll.fullScroll(View.FOCUS_DOWN)); }
        void finish() { finished = true; if (!closed) dialog.dismiss(); }
        /** Loads one page, lets it settle, runs the script; `then` gets the script's value, or null when the page did not load in time. */
        void visit(final String url, final String js, final int settle, final android.webkit.ValueCallback<String> then) {
            if (closed) return;
            final int mine = ++token; final boolean[] done = {false}; final Runnable[] eval = new Runnable[1];
            now.setText(url.replaceFirst("^https://", ""));
            final Runnable fail = () -> { if (closed || mine != token || done[0]) return; done[0] = true; pageFinished = null; pageFailed = null; try { web.stopLoading(); } catch (RuntimeException ignored) {} then.onReceiveValue(null); };
            eval[0] = () -> {
                if (closed || mine != token || done[0]) return; done[0] = true; ui.removeCallbacks(eval[0]); pageFinished = null; pageFailed = null; try { web.stopLoading(); } catch (RuntimeException ignored) {}
                // The page reports its own address too: a visit that never left the previous page (a blocked or failed load) is not read as the new one.
                String body = js.trim(); while (body.endsWith(";")) body = body.substring(0, body.length() - 1).trim();
                final boolean[] answered = {false};
                // A page that hangs in its own script never answers; after six seconds the visit counts as not read.
                ui.postDelayed(() -> { if (closed || mine != token || answered[0]) return; answered[0] = true; then.onReceiveValue(null); }, 6000);
                web.evaluateJavascript("(function(){var v=null;try{v=" + body + ";}catch(e){}return JSON.stringify({h:location.href,v:v});})()", value -> {
                    if (closed || mine != token || answered[0]) return; answered[0] = true;
                    String result = null;
                    try { JSONObject o = object(value); String here = o.optString("h"); if (allowed(here)) { boolean fresh = !here.equals(lastHref); lastHref = here; if (fresh && !o.isNull("v")) result = o.getString("v"); } } catch (Exception ignored) {}
                    then.onReceiveValue(result);
                });
            };
            pageFinished = () -> { if (closed || mine != token || done[0]) return; ui.removeCallbacks(eval[0]); ui.postDelayed(eval[0], settle); };
            pageFailed = () -> { ui.removeCallbacks(eval[0]); ui.post(fail); };
            if (!allowed(url) || url.equals(lastHref)) { ui.post(fail); return; }
            prevUrl = currentUrl; currentUrl = url;
            ui.postDelayed(eval[0], 15000);
            web.loadUrl(url);
        }
    }

    // ---- Update 41: "My files" — what she saved on this phone, to open, share or delete ----

    private static void say(Activity a, String message) { DiagLog.add("files", message); try { android.widget.Toast.makeText(a, message, android.widget.Toast.LENGTH_LONG).show(); } catch (RuntimeException ignored) {} }
    private static String size(long bytes) { return bytes >= 1048576 ? String.format(java.util.Locale.US, "%.1f MB", bytes / 1048576.0) : Math.max(1, bytes / 1024) + " KB"; }

    private static List<Object[]> saved(Activity a, int kind) {
        List<Object[]> out = new ArrayList<>();
        java.util.Collection<String> volumes = Build.VERSION.SDK_INT >= 29 ? android.provider.MediaStore.getExternalVolumeNames(a) : java.util.Collections.singletonList("external");
        for (String volume : volumes) {
            Uri base = kind == 0 ? android.provider.MediaStore.Video.Media.getContentUri(volume) : kind == 1 ? android.provider.MediaStore.Images.Media.getContentUri(volume) : android.provider.MediaStore.Audio.Media.getContentUri(volume);
            String where = Build.VERSION.SDK_INT >= 29 ? "relative_path" : "_data";
            try (android.database.Cursor c = a.getContentResolver().query(base, new String[]{"_id", "_display_name", "_size", "mime_type", where}, where + " LIKE ?", new String[]{"%GENESIS/%"}, "date_added DESC")) {
                while (c != null && c.moveToNext() && out.size() < 300) {
                    String place = String.valueOf(c.getString(4)); if (Build.VERSION.SDK_INT < 29) { int i = place.indexOf("GENESIS/"), e = place.lastIndexOf('/'); place = i >= 0 && e > i ? place.substring(i, e) : "GENESIS"; }
                    out.add(new Object[]{android.content.ContentUris.withAppendedId(base, c.getLong(0)), String.valueOf(c.getString(1)), c.getLong(2), String.valueOf(c.getString(3)), place.replaceAll("/$", "")});
                }
            } catch (RuntimeException ignored) {}
        }
        return out;
    }

    static void myFiles(final Activity a, final Host h) {
        if (a.isFinishing()) return;
        LinearLayout root = new LinearLayout(a); root.setOrientation(LinearLayout.VERTICAL); root.setBackgroundColor(h.background());
        LinearLayout bar = new LinearLayout(a); bar.setOrientation(LinearLayout.HORIZONTAL); bar.setGravity(Gravity.CENTER_VERTICAL); bar.setBackgroundColor(h.surface());
        TextView close = chip(a, h, "✕", h.text());
        TextView title = new TextView(a); title.setTextSize(16); title.setTextColor(h.text()); title.setText(Lang.t("My files", "Meine Dateien"));
        bar.addView(close); bar.addView(title, new LinearLayout.LayoutParams(0, -2, 1f)); root.addView(bar);
        LinearLayout tabs = new LinearLayout(a); tabs.setOrientation(LinearLayout.HORIZONTAL); tabs.setPadding(h.dp(8), h.dp(8), h.dp(8), h.dp(4));
        final String[] names = {Lang.t("Videos", "Videos"), Lang.t("Pictures", "Bilder"), Lang.t("Audio", "Audio")};
        final TextView[] tab = new TextView[3]; final int[] current = {0};
        final LinearLayout list = new LinearLayout(a); list.setOrientation(LinearLayout.VERTICAL); list.setPadding(h.dp(8), 0, h.dp(8), h.dp(16));
        final Dialog dialog = fullScreen(a, root, h.background()); final Handler ui = new Handler(Looper.getMainLooper());
        final List<List<Object[]>> lists = new ArrayList<>(); for (int k = 0; k < 3; k++) lists.add(new ArrayList<Object[]>());
        final Runnable[] fill = new Runnable[1], load = new Runnable[1];
        fill[0] = () -> {
            for (int k = 0; k < 3; k++) {
                android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(); g.setCornerRadius(h.dp(14)); g.setColor(k == current[0] ? h.accent() : h.surface());
                tab[k].setBackground(g); tab[k].setTextColor(k == current[0] ? h.background() : h.text()); tab[k].setText(names[k] + " " + lists.get(k).size());
            }
            list.removeAllViews();
            final List<Object[]> items = lists.get(current[0]);
            if (items.isEmpty()) {
                TextView none = new TextView(a); none.setTextColor(h.secondary()); none.setTextSize(14); none.setPadding(h.dp(8), h.dp(24), h.dp(8), 0);
                none.setText(Lang.t("Nothing saved here yet. Files you download in my browser view appear here.", "Hier ist noch nichts gespeichert. Dateien, die du in meiner Browseransicht herunterlädst, erscheinen hier.")); list.addView(none); return;
            }
            for (final Object[] item : items) {
                final Uri uri = (Uri) item[0]; final String name = (String) item[1], mime = (String) item[3];
                LinearLayout row = new LinearLayout(a); row.setOrientation(LinearLayout.HORIZONTAL); row.setGravity(Gravity.CENTER_VERTICAL); row.setMinimumHeight(h.dp(56)); row.setFocusable(true);
                LinearLayout words = new LinearLayout(a); words.setOrientation(LinearLayout.VERTICAL); words.setPadding(h.dp(8), h.dp(6), 0, h.dp(6));
                TextView top = new TextView(a); top.setText(name); top.setTextColor(h.text()); top.setTextSize(15); top.setSingleLine(true); top.setEllipsize(TextUtils.TruncateAt.MIDDLE);
                TextView under = new TextView(a); under.setText(size((Long) item[2]) + " · " + item[4]); under.setTextColor(h.secondary()); under.setTextSize(12); under.setSingleLine(true); under.setEllipsize(TextUtils.TruncateAt.START);
                words.addView(top); words.addView(under); row.addView(words, new LinearLayout.LayoutParams(0, -2, 1f));
                final Runnable open = () -> { if (current[0] == 1) savedPicture(a, h, uri, name); else play(a, h, uri, mime, name, null); };
                TextView dots = chip(a, h, "⋮", h.text()); dots.setTextSize(20); dots.setContentDescription(Lang.t("More for ", "Mehr zu ") + name);
                dots.setOnClickListener(v -> {
                    android.widget.PopupMenu menu = new android.widget.PopupMenu(a, v);
                    menu.getMenu().add(0, 1, 0, Lang.t("Open", "Öffnen")); menu.getMenu().add(0, 2, 1, Lang.t("Share", "Teilen")); menu.getMenu().add(0, 3, 2, Lang.t("Delete", "Löschen"));
                    menu.setOnMenuItemClickListener(m -> {
                        if (m.getItemId() == 1) open.run();
                        else if (m.getItemId() == 2) {
                            try { a.startActivity(android.content.Intent.createChooser(new android.content.Intent(android.content.Intent.ACTION_SEND).setType(mime).putExtra(android.content.Intent.EXTRA_STREAM, uri).addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION), Lang.t("Share file", "Datei teilen"))); }
                            catch (RuntimeException e) { say(a, Lang.t("No app can take this file.", "Keine App kann diese Datei annehmen.")); }
                        } else new android.app.AlertDialog.Builder(a).setTitle(Lang.t("Delete this file?", "Diese Datei löschen?")).setMessage(name + "\n\n" + Lang.t("It is removed from the phone. This cannot be undone.", "Sie wird vom Handy entfernt. Das lässt sich nicht rückgängig machen."))
                            .setNegativeButton(Lang.t("Cancel", "Abbrechen"), null).setPositiveButton(Lang.t("Delete", "Löschen"), (d, w) -> {
                                boolean gone = false; try { gone = a.getContentResolver().delete(uri, null, null) > 0; } catch (RuntimeException ignored) {}
                                if (gone) { items.remove(item); fill[0].run(); }
                                else say(a, Lang.t("Android did not let me delete this file. It was probably saved before the app was last installed. You can delete it in the phone's file app.", "Android hat mich diese Datei nicht löschen lassen. Sie wurde vermutlich vor der letzten Installation der App gespeichert. Du kannst sie in der Dateien-App des Handys löschen."));
                            }).show();
                        return true;
                    });
                    menu.show();
                });
                row.addView(dots); row.setOnClickListener(v -> open.run()); list.addView(row);
            }
        };
        for (int k = 0; k < 3; k++) {
            final int index = k; tab[k] = new TextView(a); tab[k].setText(names[k]); tab[k].setTextSize(14); tab[k].setGravity(Gravity.CENTER); tab[k].setMinHeight(h.dp(44)); tab[k].setFocusable(true);
            tab[k].setOnClickListener(v -> { current[0] = index; fill[0].run(); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f); lp.setMargins(h.dp(4), 0, h.dp(4), 0); tabs.addView(tab[k], lp);
        }
        root.addView(tabs);
        android.widget.ScrollView scroll = new android.widget.ScrollView(a); scroll.addView(list); root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        close.setOnClickListener(v -> dialog.dismiss());
        dialog.setOnDismissListener(d -> OPEN.remove(dialog));
        load[0] = () -> new Thread(() -> {
            final List<List<Object[]>> fresh = new ArrayList<>(); for (int k = 0; k < 3; k++) fresh.add(saved(a, k));
            ui.post(() -> { if (!dialog.isShowing()) return; for (int k = 0; k < 3; k++) { lists.get(k).clear(); lists.get(k).addAll(fresh.get(k)); } if (lists.get(current[0]).isEmpty()) for (int k = 0; k < 3; k++) if (!lists.get(k).isEmpty()) { current[0] = k; break; } fill[0].run(); });
        }, "genesis-my-files").start();
        dialog.show(); fill[0].run(); load[0].run();
    }

    /** A saved picture, fitted to the screen. */
    private static void savedPicture(final Activity a, final Host h, final Uri uri, String name) {
        FrameLayout root = new FrameLayout(a); root.setBackgroundColor(0xFF000000);
        final android.widget.ImageView view = new android.widget.ImageView(a); view.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER); view.setContentDescription(name);
        root.addView(view, new FrameLayout.LayoutParams(-1, -1));
        TextView close = chip(a, h, "✕", 0xFFFFFFFF); root.addView(close, new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START));
        final Dialog dialog = fullScreen(a, root, 0xFF000000); close.setOnClickListener(v -> dialog.dismiss()); dialog.setOnDismissListener(d -> OPEN.remove(dialog)); dialog.show();
        final android.util.DisplayMetrics m = a.getResources().getDisplayMetrics(); final Handler ui = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            android.graphics.Bitmap bitmap = null;
            try {
                android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options(); o.inJustDecodeBounds = true;
                try (java.io.InputStream in = a.getContentResolver().openInputStream(uri)) { android.graphics.BitmapFactory.decodeStream(in, null, o); }
                int sample = 1; while (o.outWidth / (sample * 2) >= m.widthPixels || o.outHeight / (sample * 2) >= m.heightPixels) sample *= 2;
                o = new android.graphics.BitmapFactory.Options(); o.inSampleSize = sample;
                try (java.io.InputStream in = a.getContentResolver().openInputStream(uri)) { bitmap = android.graphics.BitmapFactory.decodeStream(in, null, o); }
                int turn = 0; try (java.io.InputStream in = a.getContentResolver().openInputStream(uri)) { int r = new android.media.ExifInterface(in).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1); turn = r == 6 ? 90 : r == 3 ? 180 : r == 8 ? 270 : 0; } catch (Exception ignored) {}
                if (bitmap != null && turn != 0) { android.graphics.Matrix mx = new android.graphics.Matrix(); mx.postRotate(turn); bitmap = android.graphics.Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), mx, true); }
            } catch (Exception | OutOfMemoryError ignored) {}
            final android.graphics.Bitmap shown = bitmap;
            ui.post(() -> { if (!dialog.isShowing()) return; if (shown != null) view.setImageBitmap(shown); else { dialog.dismiss(); say(a, Lang.t("I could not open this picture.", "Ich konnte dieses Bild nicht öffnen.")); } });
        }, "genesis-saved-picture").start();
    }

    interface Collected { void done(JSONArray pages, boolean stopped); }
    static final String[] SEARCH_SITES = {"https://html.duckduckgo.com/html/?q=", "https://www.mojeek.com/search?q="};
    static final int MAX_PAGES = 6, PAGE_TEXT = 6000;

    /** Web search: for each query the result page, then the top results one after another. Sign-in pages and empty pages are skipped. */
    static void research(final Activity a, final Host h, String heading, final List<String> queries, final int perQuery, final Collected done) {
        if (a.isFinishing() || queries == null || queries.isEmpty()) { done.done(new JSONArray(), false); return; }
        final String resultsJs; try { resultsJs = asset(a, "viewer_results.js"); } catch (Exception e) { done.done(new JSONArray(), false); return; }
        final Visitor v = new Visitor(a, h, heading);
        final JSONArray pages = new JSONArray(); final java.util.Set<String> seen = new java.util.HashSet<>();
        v.onStopped = () -> done.done(pages, true);
        final Runnable[] nextQuery = new Runnable[1]; final int[] qi = {-1};
        nextQuery[0] = () -> {
            qi[0]++;
            if (qi[0] >= queries.size() || pages.length() >= MAX_PAGES) { v.finish(); done.done(pages, false); return; }
            final String query = queries.get(qi[0]);
            v.line("🔎", Lang.t("Search: ", "Suche: ") + query);
            final String words; try { words = java.net.URLEncoder.encode(query, "UTF-8"); } catch (Exception e) { nextQuery[0].run(); return; }
            final int[] engine = {0}; final Runnable[] ask = new Runnable[1];
            ask[0] = () -> v.visit(SEARCH_SITES[engine[0]] + words, resultsJs, 900, value -> {
                final List<JSONObject> found = new ArrayList<>();
                try { JSONArray list = array(value); for (int i = 0; i < list.length(); i++) { JSONObject o = list.optJSONObject(i); if (o != null && allowed(o.optString("u"))) found.add(o); } } catch (Exception ignored) {}
                if (found.isEmpty()) { v.line("✗", value == null ? Lang.t("The search page did not load.", "Die Suchseite hat nicht geladen.") : Lang.t("The search page showed no results.", "Die Suchseite zeigte keine Ergebnisse.")); if (engine[0] + 1 < SEARCH_SITES.length) { engine[0]++; v.line("🔎", Lang.t("Trying the second search site", "Versuche die zweite Suchseite")); ask[0].run(); } else nextQuery[0].run(); return; }
                final int[] index = {-1}, taken = {0}; final Runnable[] nextPage = new Runnable[1];
                nextPage[0] = () -> {
                    index[0]++;
                    if (taken[0] >= perQuery || index[0] >= found.size() || index[0] >= perQuery + 3 || pages.length() >= MAX_PAGES) { nextQuery[0].run(); return; }
                    final JSONObject c = found.get(index[0]); final String u = c.optString("u"), site = PictureSaver.site(u);
                    if (!seen.add(u.replaceAll("[?#].*$", ""))) { nextPage[0].run(); return; }
                    v.visit(u, ARTICLE_JS, 1300, read -> {
                        try {
                            if (read == null) v.line("✗", site + Lang.t(" · did not load", " · hat nicht geladen"));
                            else {
                                JSONObject o = object(read); String text = o.optString("text").trim();
                                if (o.optBoolean("signIn")) v.line("✗", site + Lang.t(" · sign-in page, skipped", " · Anmeldeseite, übersprungen"));
                                else if (text.length() < 400) v.line("✗", site + Lang.t(" · no readable text", " · kein lesbarer Text"));
                                else {
                                    String title = o.optString("title").trim(); if (title.isEmpty()) title = c.optString("t");
                                    pages.put(new JSONObject().put("title", title).put("url", u).put("text", text.length() > PAGE_TEXT ? text.substring(0, PAGE_TEXT) : text).put("query", query));
                                    taken[0]++; v.line("✓", (title.length() > 60 ? title.substring(0, 60) + "…" : title) + " · " + site);
                                }
                            }
                        } catch (Exception e) { v.line("✗", site + Lang.t(" · could not be read", " · ließ sich nicht lesen")); }
                        nextPage[0].run();
                    });
                };
                nextPage[0].run();
            });
            ask[0].run();
        };
        nextQuery[0].run();
    }

    /** Collects the full picture behind each preview: opens every picture page once and takes its main picture. */
    private static void collectFull(final Activity a, final Host h, final List<JSONObject> previews, final List<JSONObject> others, final String agent, final String page) {
        final String js; try { js = script(a, "main", ""); } catch (Exception e) { return; }
        final Visitor v = new Visitor(a, h, Lang.t("Collecting full pictures", "Sammle volle Bilder"));
        final JSONArray result = new JSONArray(); for (JSONObject o : others) result.put(o);
        final java.util.Set<String> seen = new java.util.HashSet<>();
        final int total = Math.min(previews.size(), 40); final int[] index = {-1}, got = {0}, done = {0}; final Runnable[] next = new Runnable[1];
        final boolean[] shown = {false}; final java.util.Set<String> visited = new java.util.HashSet<>();
        // Previews she did not get to (stopped early, or more than 40) stay in the list as previews.
        final Runnable show = () -> { if (shown[0]) return; shown[0] = true; for (int i = Math.max(0, index[0]); i < previews.size(); i++) if (i >= done[0]) result.put(previews.get(i)); if (gone(a)) return; try { showFiles(a, h, result, agent, page); } catch (RuntimeException ignored) {} };
        v.onStopped = show;
        next[0] = () -> {
            index[0]++;
            if (index[0] >= total) { v.line(got[0] > 0 ? "✓" : "✗", got[0] + Lang.t(" full pictures found", " volle Bilder gefunden")); v.finish(); show.run(); return; }
            final JSONObject p = previews.get(index[0]); final String target = p.optString("p");
            if (!visited.add(target)) { done[0] = index[0] + 1; next[0].run(); return; }
            v.visit(target, js, 1100, value -> {
                String u = ""; try { if (value != null) u = object(value).optString("u"); } catch (Exception ignored) {}
                try {
                    if (allowed(u) && seen.add(u)) { result.put(new JSONObject().put("u", u).put("k", "image").put("l", p.optString("l")).put("w", 0).put("h", 0).put("p", "")); got[0]++; v.line("✓", (index[0] + 1) + "/" + total + " · " + Uri.parse(u).getLastPathSegment()); }
                    else { result.put(p); v.line("✗", (index[0] + 1) + "/" + total + Lang.t(" · no larger picture found", " · kein größeres Bild gefunden")); }
                } catch (Exception ignored) {}
                done[0] = index[0] + 1; next[0].run();
            });
        };
        next[0].run();
    }

    /** The three-dot menu of a viewer screen. */
    private static TextView more(final Activity a, Host h, int color, final Runnable download) {
        TextView dots = chip(a, h, "⋮", color); dots.setTextSize(22); dots.setContentDescription(Lang.t("More", "Mehr"));
        dots.setOnClickListener(v -> {
            android.widget.PopupMenu menu = new android.widget.PopupMenu(a, v);
            menu.getMenu().add(Lang.t("Download", "Herunterladen"));
            menu.setOnMenuItemClickListener(item -> { download.run(); return true; });
            menu.show();
        });
        return dots;
    }

    /** What the page holds, shown like a file app: Videos, Pictures and Audio as three buttons, each a list. */
    private static void showFiles(final Activity a, final Host h, JSONArray found, final String agent, final String page) {
        if (gone(a)) return;
        final String[] kinds = {"video", "image", "audio"};
        final List<List<JSONObject>> lists = new ArrayList<>();
        for (int k = 0; k < 3; k++) lists.add(new ArrayList<JSONObject>());
        for (int i = 0; i < found.length(); i++) {
            JSONObject o = found.optJSONObject(i); if (o == null || !allowed(o.optString("u"))) continue;
            for (int k = 0; k < 3; k++) if (kinds[k].equals(o.optString("k")) && lists.get(k).size() < PER_KIND) lists.get(k).add(o);
        }
        LinearLayout root = new LinearLayout(a); root.setOrientation(LinearLayout.VERTICAL); root.setBackgroundColor(h.background());
        LinearLayout bar = new LinearLayout(a); bar.setOrientation(LinearLayout.HORIZONTAL); bar.setGravity(Gravity.CENTER_VERTICAL); bar.setBackgroundColor(h.surface());
        TextView close = chip(a, h, "✕", h.text());
        TextView title = new TextView(a); title.setTextSize(16); title.setTextColor(h.text()); title.setSingleLine(true); title.setEllipsize(TextUtils.TruncateAt.END);
        title.setText(Lang.t("Files · ", "Dateien · ") + PictureSaver.site(page));
        bar.addView(close); bar.addView(title, new LinearLayout.LayoutParams(0, -2, 1f)); root.addView(bar);
        LinearLayout tabs = new LinearLayout(a); tabs.setOrientation(LinearLayout.HORIZONTAL); tabs.setPadding(h.dp(8), h.dp(8), h.dp(8), h.dp(4));
        final String[] names = {Lang.t("Videos", "Videos"), Lang.t("Pictures", "Bilder"), Lang.t("Audio", "Audio")};
        final TextView[] tab = new TextView[3];
        final LinearLayout list = new LinearLayout(a); list.setOrientation(LinearLayout.VERTICAL); list.setPadding(h.dp(8), 0, h.dp(8), h.dp(16));
        final Dialog dialog = fullScreen(a, root, h.background());
        final Runnable[] fill = new Runnable[1]; final int[] current = {lists.get(0).isEmpty() ? (lists.get(1).isEmpty() ? (lists.get(2).isEmpty() ? 0 : 2) : 1) : 0};
        fill[0] = () -> {
            for (int k = 0; k < 3; k++) {
                android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(); g.setCornerRadius(h.dp(14)); g.setColor(k == current[0] ? h.accent() : h.surface());
                tab[k].setBackground(g); tab[k].setTextColor(k == current[0] ? h.background() : h.text());
            }
            list.removeAllViews();
            final List<JSONObject> items = lists.get(current[0]); final String kind = kinds[current[0]];
            if ("image".equals(kind)) {
                final List<JSONObject> previews = new ArrayList<>(), rest = new ArrayList<>();
                for (int k = 0; k < 3; k++) for (JSONObject o : lists.get(k)) { if (k == 1 && allowed(o.optString("p"))) previews.add(o); else rest.add(o); }
                if (!previews.isEmpty()) {
                    TextView collect = new TextView(a); collect.setText(Lang.t("⤓  Collect the full pictures of ", "⤓  Volle Bilder sammeln für ") + Math.min(previews.size(), 40) + Lang.t(" previews", " Vorschauen"));
                    collect.setTextSize(14); collect.setTextColor(h.accent()); collect.setMinHeight(h.dp(48)); collect.setGravity(Gravity.CENTER_VERTICAL); collect.setPadding(h.dp(8), 0, h.dp(8), 0); collect.setFocusable(true);
                    collect.setOnClickListener(v -> { dialog.dismiss(); collectFull(a, h, previews, rest, agent, page); });
                    list.addView(collect);
                }
            }
            if (items.isEmpty()) {
                TextView none = new TextView(a); none.setTextColor(h.secondary()); none.setTextSize(14); none.setPadding(h.dp(8), h.dp(24), h.dp(8), 0);
                none.setText("video".equals(kind) ? Lang.t("This page offers no video as a file. A video that only plays inside the page can be watched in the browser view, but not saved.", "Diese Seite bietet kein Video als Datei an. Ein Video, das nur in der Seite läuft, kannst du in der Browseransicht ansehen, aber nicht speichern.")
                    : "audio".equals(kind) ? Lang.t("No sound files found on this page.", "Keine Tondateien auf dieser Seite gefunden.") : Lang.t("No pictures found on this page.", "Keine Bilder auf dieser Seite gefunden."));
                list.addView(none); return;
            }
            for (int i = 0; i < items.size(); i++) {
                final JSONObject o = items.get(i); final String u = o.optString("u");
                String label = o.optString("l"); String file = Uri.parse(u).getLastPathSegment(); if (file == null || file.isEmpty()) file = PictureSaver.site(u);
                final String shown = label.isEmpty() ? file : label;
                LinearLayout row = new LinearLayout(a); row.setOrientation(LinearLayout.HORIZONTAL); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(h.dp(4), h.dp(8), h.dp(4), h.dp(8)); row.setMinimumHeight(h.dp(60)); row.setFocusable(true);
                TextView icon = new TextView(a); icon.setText("video".equals(kind) ? "▶" : "audio".equals(kind) ? "♪" : "▣"); icon.setTextSize(18); icon.setTextColor(h.background()); icon.setGravity(Gravity.CENTER);
                android.graphics.drawable.GradientDrawable round = new android.graphics.drawable.GradientDrawable(); round.setShape(android.graphics.drawable.GradientDrawable.OVAL); round.setColor(h.accent()); icon.setBackground(round);
                row.addView(icon, new LinearLayout.LayoutParams(h.dp(40), h.dp(40)));
                LinearLayout texts = new LinearLayout(a); texts.setOrientation(LinearLayout.VERTICAL); texts.setPadding(h.dp(14), 0, h.dp(6), 0);
                TextView name = new TextView(a); name.setText(shown); name.setTextSize(15); name.setTextColor(h.text()); name.setSingleLine(true); name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
                final String pageOfPicture = o.optString("p"); final boolean thumbnail = "image".equals(kind) && allowed(pageOfPicture);
                String size = o.optInt("w") > 0 ? o.optInt("w") + "×" + o.optInt("h") + " · " : "image".equals(kind) ? Lang.t("largest version · ", "größte Fassung · ") : "";
                TextView sub = new TextView(a); sub.setText((i + 1) + " · " + (thumbnail ? Lang.t("preview · the full picture is on its own page", "Vorschau · das volle Bild liegt auf seiner eigenen Seite") : size + (label.isEmpty() ? PictureSaver.site(u) : file))); sub.setTextSize(12); sub.setTextColor(h.secondary()); sub.setSingleLine(true); sub.setEllipsize(TextUtils.TruncateAt.MIDDLE);
                texts.addView(name); texts.addView(sub); row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));
                final Runnable download = () -> askSave(a, h, u, kind + "/*", -1, agent, page);
                row.setOnClickListener(v -> {
                    if (thumbnail) {
                        // The page only shows a small preview here; the full picture is one page further.
                        new AlertDialog.Builder(a).setTitle(shown).setItems(new String[]{Lang.t("Open its page for the full picture", "Seine Seite für das volle Bild öffnen"), Lang.t("Show this preview", "Diese Vorschau zeigen")}, (dd, which) -> {
                            if (which == 0) { dialog.dismiss(); browse(a, pageOfPicture, h); } else picture(a, h, u, shown, download);
                        }).show();
                    } else if ("image".equals(kind)) picture(a, h, u, shown, download);
                    else watch(a, h, u, kind, shown, page, download);
                });
                list.addView(row);
            }
        };
        for (int k = 0; k < 3; k++) {
            final int index = k;
            tab[k] = new TextView(a); tab[k].setText(names[k] + " " + lists.get(k).size()); tab[k].setTextSize(14); tab[k].setGravity(Gravity.CENTER); tab[k].setMinHeight(h.dp(44)); tab[k].setFocusable(true);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f); lp.setMargins(h.dp(3), 0, h.dp(3), 0); tabs.addView(tab[k], lp);
            tab[k].setOnClickListener(v -> { current[0] = index; fill[0].run(); });
        }
        root.addView(tabs);
        android.widget.ScrollView scroll = new android.widget.ScrollView(a); scroll.addView(list); root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        close.setOnClickListener(v -> dialog.dismiss());
        dialog.setOnDismissListener(d -> OPEN.remove(dialog));
        fill[0].run(); dialog.show();
    }

    /** One picture, full screen, zoomable; the three-dot menu downloads it. */
    private static void picture(final Activity a, final Host h, final String url, String title, Runnable download) {
        if (!allowed(url)) return;
        LinearLayout root = new LinearLayout(a); root.setOrientation(LinearLayout.VERTICAL); root.setBackgroundColor(Color.BLACK);
        LinearLayout top = new LinearLayout(a); top.setOrientation(LinearLayout.HORIZONTAL); top.setGravity(Gravity.CENTER_VERTICAL);
        TextView close = chip(a, h, "✕", Color.WHITE);
        TextView name = new TextView(a); name.setText(title == null ? "" : title); name.setTextSize(14); name.setTextColor(Color.WHITE); name.setSingleLine(true); name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        top.addView(close); top.addView(name, new LinearLayout.LayoutParams(0, -2, 1f)); if (download != null) top.addView(more(a, h, Color.WHITE, download)); root.addView(top);
        final WebView web = new WebView(a); web.setBackgroundColor(Color.BLACK);
        WebSettings s = web.getSettings(); s.setJavaScriptEnabled(false); s.setAllowFileAccess(false); s.setAllowContentAccess(false); s.setBuiltInZoomControls(true); s.setDisplayZoomControls(false); s.setLoadWithOverviewMode(true); s.setUseWideViewPort(true);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        web.setWebViewClient(new Guard() { @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) { return true; } });
        final FrameLayout holder = new FrameLayout(a); holder.addView(web, new FrameLayout.LayoutParams(-1, -1)); root.addView(holder, new LinearLayout.LayoutParams(-1, 0, 1f));
        final Dialog d = fullScreen(a, root, Color.BLACK);
        close.setOnClickListener(v -> d.dismiss());
        d.setOnDismissListener(x -> { OPEN.remove(d); try { web.loadUrl("about:blank"); holder.removeAllViews(); web.destroy(); } catch (RuntimeException ignored) {} });
        d.show(); web.loadUrl(url);
    }

    private static void askSave(final Activity a, final Host h, final String fileUrl, final String mime, long length, final String agent, final String page) {
        if (gone(a)) return;
        String name = Uri.parse(fileUrl).getLastPathSegment();
        new AlertDialog.Builder(a).setTitle(Lang.t("Save this file?", "Diese Datei speichern?"))
            .setMessage((name == null ? fileUrl : name) + (length > 0 ? " · " + PagePictures.size(length) : "") + "\n\n" + Lang.t("It is saved unchanged, sorted by website, on your memory card when one is in the phone.", "Sie wird unverändert gespeichert, nach Website sortiert, auf deiner Speicherkarte, wenn eine im Handy steckt."))
            .setNegativeButton(Lang.t("Cancel", "Abbrechen"), null)
            .setPositiveButton(Lang.t("Save", "Speichern"), (d, w) -> download(a, h, fileUrl, agent, page)).show();
    }

    static final long MAX_DOWNLOAD = 4L * 1024 * 1024 * 1024;

    /** Update 40: one download with a window that shows how far it is, lets the owner stop it, and says plainly why it failed. */
    static void download(final Activity a, final Host h, final String fileUrl, final String agent, final String page) {
        if (!allowed(fileUrl) || a.isFinishing()) return;
        LinearLayout box = new LinearLayout(a); box.setOrientation(LinearLayout.VERTICAL); box.setPadding(h.dp(20), h.dp(12), h.dp(20), h.dp(4));
        final TextView name = new TextView(a); name.setTextSize(14); name.setTextColor(h.text()); name.setSingleLine(true); name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        String first = Uri.parse(fileUrl).getLastPathSegment(); name.setText(first == null || first.isEmpty() ? PictureSaver.site(fileUrl) : first);
        final ProgressBar bar = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal); bar.setMax(1000); bar.setIndeterminate(true);
        final TextView line = new TextView(a); line.setTextSize(13); line.setTextColor(h.secondary()); line.setText(Lang.t("Connecting…", "Verbinde…")); line.setPadding(0, h.dp(6), 0, 0);
        box.addView(name); box.addView(bar, new LinearLayout.LayoutParams(-1, -2)); box.addView(line);
        final java.util.concurrent.atomic.AtomicBoolean stop = new java.util.concurrent.atomic.AtomicBoolean(false), finished = new java.util.concurrent.atomic.AtomicBoolean(false);
        final AlertDialog dialog = new AlertDialog.Builder(a).setTitle(Lang.t("Downloading", "Lade herunter")).setView(box).setCancelable(false)
            .setNegativeButton(Lang.t("Stop", "Stoppen"), null).setPositiveButton(Lang.t("Play", "Abspielen"), null).create();
        OPEN.add(dialog);
        final java.util.concurrent.atomic.AtomicReference<java.net.HttpURLConnection> live = new java.util.concurrent.atomic.AtomicReference<>();
        final Runnable cut = () -> { final java.net.HttpURLConnection c0 = live.get(); if (c0 != null) new Thread(() -> { try { c0.disconnect(); } catch (RuntimeException ignored) {} }).start(); };
        dialog.setOnDismissListener(d -> { OPEN.remove(dialog); stop.set(true); cut.run(); });
        dialog.show();
        if (dialog.getWindow() != null) dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        final android.widget.Button stopButton = dialog.getButton(AlertDialog.BUTTON_NEGATIVE), playButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        playButton.setVisibility(View.GONE);
        stopButton.setOnClickListener(v -> { if (finished.get()) dialog.dismiss(); else { stop.set(true); cut.run(); line.setText(Lang.t("Stopping…", "Stoppe…")); } });
        final Handler ui = new Handler(Looper.getMainLooper());
        final long[] state = {0, -1};// bytes so far, total
        final long started = android.os.SystemClock.elapsedRealtime();
        final Runnable[] tick = new Runnable[1];
        tick[0] = () -> {
            if (finished.get() || stop.get()) return;
            long got = state[0], total = state[1];
            if (got > 0) {
                long seconds = Math.max(1, (android.os.SystemClock.elapsedRealtime() - started) / 1000);
                String speed = PagePictures.size(got / seconds) + "/s";
                if (total > 0) { bar.setIndeterminate(false); bar.setProgress((int) (got * 1000 / total)); line.setText((got * 100 / total) + " % · " + PagePictures.size(got) + Lang.t(" of ", " von ") + PagePictures.size(total) + " · " + speed); }
                else line.setText(PagePictures.size(got) + " · " + speed);
            }
            ui.postDelayed(tick[0], 400);
        };
        ui.postDelayed(tick[0], 400);
        final String cookieStart; String c0 = null; try { c0 = CookieManager.getInstance().getCookie(fileUrl); } catch (RuntimeException ignored) {} cookieStart = c0;
        final android.content.Context app = a.getApplicationContext();
        new Thread(() -> {
            String problem = null, answer = null; PictureSaver.Pending pending = null; String mime = ""; Uri saved = null;
            javax.net.ssl.HttpsURLConnection c = null;
            try {
                String at = fileUrl; int hops = 0;
                while (true) {
                    if (!allowed(at)) { problem = Lang.t("The file moved to an address I do not open.", "Die Datei liegt an einer Adresse, die ich nicht öffne."); break; }
                    c = (javax.net.ssl.HttpsURLConnection) new java.net.URL(at).openConnection(); live.set(c);
                    c.setInstanceFollowRedirects(false); c.setConnectTimeout(20000); c.setReadTimeout(45000);
                    if (agent != null) c.setRequestProperty("User-Agent", agent);
                    c.setRequestProperty("Accept", "*/*"); c.setRequestProperty("Accept-Encoding", "identity");
                    if (page != null) c.setRequestProperty("Referer", page);
                    String cookies = at.equals(fileUrl) ? cookieStart : null;
                    if (cookies == null) try { cookies = CookieManager.getInstance().getCookie(at); } catch (RuntimeException ignored) {}
                    if (cookies != null) c.setRequestProperty("Cookie", cookies);
                    int code = c.getResponseCode();
                    String location = c.getHeaderField("Location");
                    if (code >= 300 && code < 400 && location != null && hops++ < 6) { at = new java.net.URL(new java.net.URL(at), location).toString(); c.disconnect(); c = null; continue; }
                    if (code == 401 || code == 402 || code == 403) problem = Lang.t("The website does not give this file out without a sign-in or payment (HTTP ", "Die Website gibt diese Datei nicht ohne Anmeldung oder Bezahlung heraus (HTTP ") + code + ").";
                    else if (code != 200) problem = Lang.t("The website did not deliver the file (HTTP ", "Die Website hat die Datei nicht geliefert (HTTP ") + code + ").";
                    break;
                }
                if (problem == null) {
                    mime = c.getContentType(); mime = mime == null ? "" : mime.split(";")[0].trim().toLowerCase(java.util.Locale.ROOT);
                    String byName = kind(at); if (byName.isEmpty()) byName = kind(fileUrl);
                    String fileName = ViewerRules.fileName(c.getHeaderField("Content-Disposition"), at);
                    if (byName.isEmpty()) byName = kind("https://x.example/" + fileName);
                    if (!(mime.startsWith("image/") || mime.startsWith("video/") || mime.startsWith("audio/"))) {
                        if (mime.startsWith("text/") || byName.isEmpty()) problem = Lang.t("That address is a page, not a picture, video or sound file, so there is nothing to save. You can watch it in the browser view.", "Diese Adresse ist eine Seite, keine Bild-, Video- oder Tondatei. Es gibt also nichts zu speichern. Ansehen kannst du sie in der Browseransicht.");
                        else mime = ViewerRules.mime(byName, fileName);
                    }
                    if (problem == null) {
                        if (!fileName.contains(".")) fileName = fileName + "." + ViewerRules.extension(mime);
                        long total = -1; try { total = Long.parseLong(c.getHeaderField("Content-Length")); } catch (RuntimeException ignored) {}
                        if (total > MAX_DOWNLOAD) problem = Lang.t("This file is larger than 4 GB. I do not download files that large.", "Diese Datei ist größer als 4 GB. So große Dateien lade ich nicht.");
                        else {
                            state[1] = total;
                            pending = PictureSaver.begin(app, fileName, mime, page == null ? fileUrl : page, total);
                            byte[] buf = new byte[131072]; int n; long got = 0;
                            try (java.io.InputStream in = c.getInputStream()) {
                                while ((n = in.read(buf)) > 0) {
                                    if (stop.get()) { problem = Lang.t("Stopped. Nothing was saved.", "Gestoppt. Es wurde nichts gespeichert."); break; }
                                    got += n; if (got > MAX_DOWNLOAD) { problem = Lang.t("This file is larger than 4 GB. I do not download files that large.", "Diese Datei ist größer als 4 GB. So große Dateien lade ich nicht."); break; }
                                    pending.out.write(buf, 0, n); state[0] = got;
                                }
                            }
                            if (problem == null && got == 0) problem = Lang.t("The file was empty.", "Die Datei war leer.");
                            if (problem == null && total > 0 && got < total) problem = Lang.t("The connection ended before the file was complete. Nothing was saved.", "Die Verbindung endete, bevor die Datei vollständig war. Es wurde nichts gespeichert.");
                            if (problem == null) {
                                pending.commit(); saved = pending.saved.uri;
                                answer = (mime.startsWith("video/") ? "Video" : mime.startsWith("audio/") ? Lang.t("Sound", "Ton") : Lang.t("Picture", "Bild")) + " (" + PagePictures.size(got) + ") " + Lang.t("is saved unchanged in ", "ist unverändert gespeichert in ") + pending.saved.where + (pending.saved.card ? Lang.t(" on your card", " auf deiner Karte") : "") + ".";
                                pending = null;
                            }
                        }
                    }
                }
            } catch (java.io.IOException | RuntimeException e) {
                problem = stop.get() ? Lang.t("Stopped. Nothing was saved.", "Gestoppt. Es wurde nichts gespeichert.") : Lang.t("The download failed: ", "Der Download ist fehlgeschlagen: ") + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
            } finally {
                if (pending != null) pending.abort();
                if (c != null) c.disconnect();
            }
            final String said = problem, done = answer, type = mime; final Uri uri = saved;
            ui.post(() -> {
                finished.set(true); bar.setIndeterminate(false);
                if (!dialog.isShowing()) { if (done != null) h.saved(done, uri, type, page == null ? fileUrl : page); return; }
                stopButton.setText(Lang.t("Close", "Schließen"));
                if (done == null) { DiagLog.add("download", said + " · " + fileUrl); bar.setProgress(0); dialog.setTitle(Lang.t("Not saved", "Nicht gespeichert")); line.setTextColor(Face.COLOR[Face.SAD]); line.setText(said); return; }
                bar.setProgress(1000); dialog.setTitle(Lang.t("Saved", "Gespeichert")); line.setTextColor(Face.COLOR[Face.HAPPY]); line.setText(done);
                h.saved(done, uri, type, page == null ? fileUrl : page);
                if (uri != null && (type.startsWith("video/") || type.startsWith("audio/"))) { playButton.setVisibility(View.VISIBLE); playButton.setOnClickListener(v -> { dialog.dismiss(); play(a, h, uri, type, name.getText().toString(), null); }); }
            });
        }, "genesis-download").start();
    }

    /** Plays a video or sound of a website in the browser engine itself, so it plays exactly as it would in a browser. */
    static void watch(final Activity a, final Host h, final String url, String kind, String title, String page, Runnable download) {
        if (!allowed(url) || a.isFinishing()) return;
        LinearLayout root = new LinearLayout(a); root.setOrientation(LinearLayout.VERTICAL); root.setBackgroundColor(Color.BLACK);
        final LinearLayout top = new LinearLayout(a); top.setOrientation(LinearLayout.HORIZONTAL); top.setGravity(Gravity.CENTER_VERTICAL);
        TextView close = chip(a, h, "✕", Color.WHITE);
        TextView name = new TextView(a); name.setText(title == null ? "" : title); name.setTextSize(14); name.setTextColor(Color.WHITE); name.setSingleLine(true); name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        top.addView(close); top.addView(name, new LinearLayout.LayoutParams(0, -2, 1f)); if (download != null) top.addView(more(a, h, Color.WHITE, download)); root.addView(top);
        final WebView web = new WebView(a); web.setBackgroundColor(Color.BLACK);
        WebSettings s = web.getSettings(); s.setJavaScriptEnabled(false); s.setAllowFileAccess(false); s.setAllowContentAccess(false);
        s.setMediaPlaybackRequiresUserGesture(false); s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW); s.setSupportMultipleWindows(false);
        final FrameLayout holder = new FrameLayout(a); holder.addView(web, new FrameLayout.LayoutParams(-1, -1)); root.addView(holder, new LinearLayout.LayoutParams(-1, 0, 1f));
        final View[] custom = new View[1]; final WebChromeClient.CustomViewCallback[] back = new WebChromeClient.CustomViewCallback[1];
        final WebChromeClient chrome = new WebChromeClient() {
            @Override public void onShowCustomView(View view, CustomViewCallback callback) { if (custom[0] != null) { callback.onCustomViewHidden(); return; } custom[0] = view; back[0] = callback; holder.addView(view, new FrameLayout.LayoutParams(-1, -1)); web.setVisibility(View.GONE); top.setVisibility(View.GONE); }
            @Override public void onHideCustomView() { if (custom[0] == null) return; holder.removeView(custom[0]); custom[0] = null; web.setVisibility(View.VISIBLE); top.setVisibility(View.VISIBLE); if (back[0] != null) back[0].onCustomViewHidden(); back[0] = null; }
        };
        web.setWebChromeClient(chrome);
        web.setWebViewClient(new Guard() { @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) { return !request.isRedirect() || !allowed(String.valueOf(request.getUrl())); } });
        final Dialog d = fullScreen(a, root, Color.BLACK);
        if (d.getWindow() != null) d.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        // A file the site only hands out as a download cannot play here; it goes to the download window instead.
        if (download != null) web.setDownloadListener((u, ua, cd, m, len) -> { d.dismiss(); download.run(); });
        close.setOnClickListener(v -> d.dismiss());
        d.setOnKeyListener((x, code, event) -> { if (code == KeyEvent.KEYCODE_BACK && event.getAction() == KeyEvent.ACTION_UP && custom[0] != null) { chrome.onHideCustomView(); return true; } return false; });
        d.setOnDismissListener(x -> { OPEN.remove(d); try { web.loadUrl("about:blank"); holder.removeAllViews(); web.destroy(); } catch (RuntimeException ignored) {} });
        d.show();
        Map<String, String> headers = new HashMap<>(); if (page != null) headers.put("Referer", page);
        web.loadUrl(url, headers);
    }

    /** What both players need from the thing that plays. */
    private interface Control { void start(); void pause(); boolean playing(); int duration(); int position(); void seek(int millis); }

    /** Play, pause, seek bar and times: the same bar for sound and video. */
    private static LinearLayout controls(Activity a, Host h, final Control c, final Handler ticks, final Runnable[] tick, final boolean[] ready) {
        LinearLayout box = new LinearLayout(a); box.setOrientation(LinearLayout.VERTICAL); box.setPadding(h.dp(12), h.dp(6), h.dp(12), h.dp(10));
        LinearLayout row = new LinearLayout(a); row.setOrientation(LinearLayout.HORIZONTAL); row.setGravity(Gravity.CENTER_VERTICAL);
        final TextView toggle = chip(a, h, "⏸", h.text()); toggle.setTextSize(22); toggle.setContentDescription(Lang.t("Play or pause", "Abspielen oder anhalten"));
        final SeekBar seek = new SeekBar(a); seek.setMax(1000);
        final TextView time = new TextView(a); time.setTextSize(12); time.setTextColor(h.secondary()); time.setText("0:00 / 0:00"); time.setPadding(h.dp(6), 0, 0, 0);
        row.addView(toggle); row.addView(seek, new LinearLayout.LayoutParams(0, -2, 1f)); row.addView(time);
        box.addView(row);
        final boolean[] dragging = {false};
        toggle.setOnClickListener(v -> { if (!ready[0]) return; if (c.playing()) { c.pause(); toggle.setText("▶"); } else { c.start(); toggle.setText("⏸"); } });
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int value, boolean fromUser) { if (fromUser && ready[0]) time.setText(clock((int) ((long) c.duration() * value / 1000)) + " / " + clock(c.duration())); }
            @Override public void onStartTrackingTouch(SeekBar bar) { dragging[0] = true; }
            @Override public void onStopTrackingTouch(SeekBar bar) { dragging[0] = false; if (ready[0]) c.seek((int) ((long) c.duration() * bar.getProgress() / 1000)); }
        });
        tick[0] = () -> {
            if (tick[0] == null) return;
            try {
                if (ready[0]) {
                    int total = c.duration(), now = c.position();
                    if (!dragging[0] && total > 0) { seek.setProgress((int) ((long) now * 1000 / total)); time.setText(clock(now) + " / " + clock(total)); }
                    toggle.setText(c.playing() ? "⏸" : "▶");
                }
            } catch (RuntimeException ignored) {}
            ticks.postDelayed(tick[0], 400);
        };
        return box;
    }

    /** Plays a saved file or a file address: a small player for sound, a full-screen one for video. */
    static void play(Activity a, Host h, Uri uri, String kindOrMime, String title, Map<String, String> headers) { play(a, h, uri, kindOrMime, title, headers, null); }

    /** The same with a three-dot menu that downloads what is playing. */
    static void play(final Activity a, final Host h, final Uri uri, String kindOrMime, String title, final Map<String, String> headers, final Runnable download) {
        if (uri == null || a.isFinishing()) return;
        final boolean video = kindOrMime != null && kindOrMime.startsWith("video");
        final Handler ticks = new Handler(Looper.getMainLooper()); final Runnable[] tick = new Runnable[1]; final boolean[] ready = {false};
        final TextView name = new TextView(a); name.setText(title == null ? "" : title); name.setTextSize(14); name.setSingleLine(true); name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        final TextView note = new TextView(a); note.setTextSize(12); note.setText(Lang.t("Loading…", "Lädt…"));
        if (video) {
            LinearLayout root = new LinearLayout(a); root.setOrientation(LinearLayout.VERTICAL); root.setBackgroundColor(Color.BLACK);
            LinearLayout top = new LinearLayout(a); top.setOrientation(LinearLayout.HORIZONTAL); top.setGravity(Gravity.CENTER_VERTICAL);
            TextView close = chip(a, h, "✕", Color.WHITE); name.setTextColor(Color.WHITE); note.setTextColor(0xFFB5B4C4); note.setPadding(h.dp(12), 0, h.dp(12), 0);
            top.addView(close); top.addView(name, new LinearLayout.LayoutParams(0, -2, 1f)); if (download != null) top.addView(more(a, h, Color.WHITE, download)); root.addView(top);
            FrameLayout stage = new FrameLayout(a); final VideoView view = new VideoView(a);
            stage.addView(view, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER)); root.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1f));
            root.addView(note);
            Control c = new Control() {
                public void start() { view.start(); } public void pause() { view.pause(); } public boolean playing() { return view.isPlaying(); }
                public int duration() { return Math.max(0, view.getDuration()); } public int position() { return Math.max(0, view.getCurrentPosition()); } public void seek(int ms) { view.seekTo(ms); }
            };
            Host dark = new Host() {
                public void read(String t, String u, String x, boolean s) {} public void saved(String t, Uri u, String m, String p) {}
                public int background() { return Color.BLACK; } public int surface() { return Color.BLACK; } public int text() { return Color.WHITE; } public int secondary() { return 0xFFB5B4C4; } public int accent() { return h.accent(); } public int dp(int n) { return h.dp(n); }
            };
            root.addView(controls(a, dark, c, ticks, tick, ready));
            final Dialog d = fullScreen(a, root, Color.BLACK);
            if (d.getWindow() != null) d.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            close.setOnClickListener(v -> d.dismiss());
            view.setOnPreparedListener(mp -> { ready[0] = true; note.setVisibility(View.GONE); view.start(); });
            view.setOnErrorListener((mp, what, extra) -> { note.setVisibility(View.VISIBLE); note.setTextColor(Face.COLOR[Face.SAD]); note.setText(Lang.t("This video cannot be played here.", "Dieses Video lässt sich hier nicht abspielen.")); return true; });
            d.setOnDismissListener(x -> { OPEN.remove(d); tick[0] = null; ticks.removeCallbacksAndMessages(null); try { view.stopPlayback(); } catch (RuntimeException ignored) {} });
            d.show();
            if (headers != null) view.setVideoURI(uri, headers); else view.setVideoURI(uri);
            ticks.post(tick[0]);
            return;
        }
        final MediaPlayer player = new MediaPlayer();
        LinearLayout root = new LinearLayout(a); root.setOrientation(LinearLayout.VERTICAL); root.setBackgroundColor(h.surface()); root.setPadding(h.dp(8), h.dp(8), h.dp(8), h.dp(4));
        LinearLayout top = new LinearLayout(a); top.setOrientation(LinearLayout.HORIZONTAL); top.setGravity(Gravity.CENTER_VERTICAL);
        name.setTextColor(h.text()); name.setPadding(h.dp(12), 0, 0, 0); note.setTextColor(h.secondary()); note.setPadding(h.dp(12), 0, h.dp(12), 0);
        TextView close = chip(a, h, "✕", h.text());
        top.addView(name, new LinearLayout.LayoutParams(0, -2, 1f)); if (download != null) top.addView(more(a, h, h.text(), download)); top.addView(close); root.addView(top); root.addView(note);
        Control c = new Control() {
            public void start() { player.start(); } public void pause() { player.pause(); } public boolean playing() { return player.isPlaying(); }
            public int duration() { return Math.max(0, player.getDuration()); } public int position() { return Math.max(0, player.getCurrentPosition()); } public void seek(int ms) { player.seekTo(ms); }
        };
        root.addView(controls(a, h, c, ticks, tick, ready));
        final Dialog d = new Dialog(a, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar);
        d.setContentView(root);
        if (d.getWindow() != null) { d.getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT); d.getWindow().setGravity(Gravity.BOTTOM); d.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(h.surface())); }
        OPEN.add(d);
        close.setOnClickListener(v -> d.dismiss());
        player.setOnPreparedListener(mp -> { ready[0] = true; note.setVisibility(View.GONE); mp.start(); });
        player.setOnErrorListener((mp, what, extra) -> { ready[0] = false; note.setVisibility(View.VISIBLE); note.setTextColor(Face.COLOR[Face.SAD]); note.setText(Lang.t("This sound cannot be played here.", "Dieser Ton lässt sich hier nicht abspielen.")); return true; });
        d.setOnDismissListener(x -> { OPEN.remove(d); tick[0] = null; ready[0] = false; ticks.removeCallbacksAndMessages(null); try { player.release(); } catch (RuntimeException ignored) {} });
        d.show();
        try { if (headers != null) player.setDataSource(a, uri, headers); else player.setDataSource(a, uri); player.prepareAsync(); }
        catch (Exception e) { note.setTextColor(Face.COLOR[Face.SAD]); note.setText(Lang.t("This sound cannot be played here.", "Dieser Ton lässt sich hier nicht abspielen.")); }
        ticks.post(tick[0]);
    }
}
