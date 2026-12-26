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
 * downloads only when the owner taps a download button (a download a page starts by itself is asked first), never fills in a sign-in or reads a password (the owner signs in by hand; the website's own sign-in cookie stays on this phone, like in any browser), and refuses to read a page that asks for a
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
        /** Update 75: her browser engine is about to start for research (a page could not be read as text only). The app frees the model's memory first. */
        default void heavy() {}
    }

    // Update 58: when the last full-screen window closes by itself, the menu it was opened from can come back.
    // The phone's back arrow on such a window leads home to the chat instead.
    private static Runnable whenEmpty, whenHome; private static boolean cancelled;
    private static final List<Dialog> OPEN = new ArrayList<Dialog>() {
        @Override public boolean add(Dialog d) { d.setOnCancelListener(x -> cancelled = true); return super.add(d); }
        @Override public boolean remove(Object o) {
            boolean gone = super.remove(o);
            if (gone && !isEmpty()) cancelled = false;      // back on an inner window only closes that window
            if (gone && isEmpty()) { boolean home = cancelled; cancelled = false; Runnable r = home ? whenHome : whenEmpty; whenEmpty = null; whenHome = null; if (!closing && r != null) r.run(); }
            return gone;
        }
    };
    static void whenClosed(Runnable back, Runnable home) { cancelled = false; whenEmpty = back; whenHome = home; }
    /** Closes the browser view and every player (leaving the app, locking). */
    private static boolean closing;
    static void closeAll() { whenEmpty = null; whenHome = null; closing = true; try { for (Dialog d : new ArrayList<>(OPEN)) try { d.dismiss(); } catch (RuntimeException ignored) {} OPEN.clear(); } finally { closing = false; } }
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
    /** Update 58: another full-screen window of hers (the chess board) counts as open too, so nothing starts on top of it. */
    static void track(Dialog d, boolean open) { if (open) OPEN.add(d); else OPEN.remove(d); }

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
        // Update 71: the keys show drawn signs instead of symbol characters and emoji; a key with a word stands on a soft rounded field.
        GenKey v = new GenKey(a); v.setText(text); v.setTextSize(15); v.setTextColor(color); v.setGravity(Gravity.CENTER);
        v.setMinWidth(h.dp(48)); v.setMinHeight(h.dp(48)); v.setPadding(h.dp(12), 0, h.dp(12), 0); v.setFocusable(true);
        if (v.getText().length() > 0) { v.setTypeface(android.graphics.Typeface.DEFAULT_BOLD); android.graphics.drawable.GradientDrawable field = new android.graphics.drawable.GradientDrawable(); field.setCornerRadius(h.dp(22)); field.setColor((color & 0x00FFFFFF) | 0x1F000000); field.setStroke(Math.max(1, h.dp(1)), (color & 0x00FFFFFF) | 0x33000000); v.setBackground(new android.graphics.drawable.InsetDrawable(field, h.dp(4), h.dp(7), h.dp(4), h.dp(7))); }
        return v;
    }

    /**
     * Update 71: keeps a full-screen page clear of the phone's own bars: the navigation keys at the bottom, the status bar when it shows,
     * the camera cut-out and the keyboard. Before this the lowest keys of the video player lay behind the navigation keys and could not be pressed.
     */
    static void clear(final View content) {
        final int l0 = content.getPaddingLeft(), t0 = content.getPaddingTop(), r0 = content.getPaddingRight(), b0 = content.getPaddingBottom();
        content.setOnApplyWindowInsetsListener((v, in) -> {
            int l, t, r, b;
            if (Build.VERSION.SDK_INT >= 30) { android.graphics.Insets bars = in.getInsets(android.view.WindowInsets.Type.systemBars() | android.view.WindowInsets.Type.displayCutout() | android.view.WindowInsets.Type.ime()); l = bars.left; t = bars.top; r = bars.right; b = bars.bottom; }
            else { l = in.getSystemWindowInsetLeft(); t = in.getSystemWindowInsetTop(); r = in.getSystemWindowInsetRight(); b = in.getSystemWindowInsetBottom(); }
            v.setPadding(l0 + l, t0 + t, r0 + r, b0 + b); return in;
        });
    }

    private static Dialog fullScreen(Activity a, View content, int background) {
        Dialog d = new Dialog(a, android.R.style.Theme_DeviceDefault_NoActionBar);
        d.setContentView(content);
        Window w = d.getWindow();
        if (w != null) { w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT); w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(background)); }
        immerse(w);
        clear(content);
        // The volume keys change the media volume here, not the ringtone.
        d.setVolumeControlStream(android.media.AudioManager.STREAM_MUSIC);
        OPEN.add(d); Origin.page(d);
        return d;
    }

    /** Update 51: the owner's switch "Full screen". On: the phone's top bar (clock, battery, signal) is hidden inside Gen; a swipe from the top shows it for a moment. */
    static volatile boolean fullScreenOn = true;
    @SuppressWarnings("deprecation")
    static void immerse(Window w) {
        if (w == null) return;
        try {
            if (Build.VERSION.SDK_INT >= 28) { WindowManager.LayoutParams lp = w.getAttributes(); lp.layoutInDisplayCutoutMode = fullScreenOn ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT; w.setAttributes(lp); }
            if (fullScreenOn) w.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN); else w.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            if (Build.VERSION.SDK_INT >= 30) {
                android.view.WindowInsetsController c = w.getInsetsController();
                if (c != null) { if (fullScreenOn) { c.hide(android.view.WindowInsets.Type.statusBars()); c.setSystemBarsBehavior(android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE); } else c.show(android.view.WindowInsets.Type.statusBars()); }
            }
        } catch (RuntimeException ignored) {}
    }

    /** Sound that cannot be heard is the most common "no sound": the phone's media volume is at zero. One tap raises it. */
    private static void volumeHint(final Activity a, Host h, ViewGroup into) {
        try {
            final android.media.AudioManager am = (android.media.AudioManager) a.getSystemService(android.content.Context.AUDIO_SERVICE);
            if (am == null || am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) > 0) return;
            final TextView hint = new TextView(a); hint.setText(Lang.t("🔇  The phone's media volume is at zero, so you hear nothing. Tap here to turn it up.", "🔇  Die Medienlautstärke des Handys steht auf null, deshalb hörst du nichts. Tippe hier, um sie hochzudrehen."));
            hint.setTextSize(14); hint.setTextColor(Color.BLACK); hint.setBackgroundColor(0xFFFFD166); hint.setPadding(h.dp(14), h.dp(10), h.dp(14), h.dp(10)); hint.setMinHeight(h.dp(48)); hint.setGravity(Gravity.CENTER_VERTICAL); hint.setFocusable(true);
            hint.setOnClickListener(v -> { try { am.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, Math.max(1, am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC) * 2 / 5), android.media.AudioManager.FLAG_SHOW_UI); } catch (RuntimeException ignored) {} hint.setVisibility(View.GONE); });
            into.addView(hint, 0, new LinearLayout.LayoutParams(-1, -2));
        } catch (RuntimeException ignored) {}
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
        final TextView files = chip(a, h, Lang.t("📁 Files", "📁 Dateien"), h.text());
        final TextView read = chip(a, h, Lang.t("📖 Read page", "📖 Seite lesen"), h.accent());
        files.setTextSize(16); read.setTextSize(16); files.setMinHeight(h.dp(56)); read.setMinHeight(h.dp(56)); close.setMinHeight(h.dp(56)); close.setMinWidth(h.dp(56)); close.setTextSize(18);
        bar.addView(close); bar.addView(where, new LinearLayout.LayoutParams(0, -2, 1f)); bar.addView(files); bar.addView(read);
        // Update 51: the phone's own top bar is hidden, so these buttons are the top of the screen and easy to reach.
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
        // Update 70: when the owner taps a website's own download button and the site hands out a video, sound or picture, it is saved at once.
        // The tap is the request, so there is no second question. Without a fresh tap (a page that starts a download by itself) Gen still asks first.
        final long[] touched = {0};
        web.setOnTouchListener((v, e) -> { if (e.getActionMasked() == android.view.MotionEvent.ACTION_UP) touched[0] = android.os.SystemClock.elapsedRealtime(); return false; });
        web.setDownloadListener((fileUrl, userAgent, disposition, mime, length) -> {
            if (!allowed(fileUrl)) return;
            String m = mime == null ? "" : mime.toLowerCase(java.util.Locale.ROOT);
            boolean media = m.startsWith("video/") || m.startsWith("audio/") || m.startsWith("image/") || !kind(fileUrl).isEmpty();
            // Update 71: the owner wants to look first. A tapped download of a video, sound or picture opens in the player or the picture view; its download key saves it.
            final String k = m.startsWith("video/") ? "video" : m.startsWith("audio/") ? "audio" : m.startsWith("image/") ? "image" : kind(fileUrl); final String page = web.getUrl();
            if (media && !k.isEmpty() && ViewerRules.fresh(touched[0], android.os.SystemClock.elapsedRealtime())) {
                String last = Uri.parse(fileUrl).getLastPathSegment(); final String shown = last == null || last.isEmpty() ? PictureSaver.site(fileUrl) : last; Runnable save = () -> download(a, h, fileUrl, agent, page);
                if ("image".equals(k)) picture(a, h, fileUrl, shown, save); else watch(a, h, fileUrl, k, shown, page, save);
            } else askSave(a, h, fileUrl, m, length, agent, page, media);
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
            try { CookieManager.getInstance().flush(); } catch (RuntimeException ignored) {}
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
        final Dialog dialog; WebView web; final FrameLayout holder; final Activity activity; final Host host; final String agent; final TextView steps, now; final android.widget.ScrollView stepScroll;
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
            activity = a; host = h; String ua = ""; try { ua = WebSettings.getDefaultUserAgent(a); } catch (RuntimeException ignored) {} agent = ua;
            holder = new FrameLayout(a); root.addView(holder, new LinearLayout.LayoutParams(-1, 0, 3f));
            dialog = fullScreen(a, root, h.background());
            if (dialog.getWindow() != null) dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            stop.setOnClickListener(v -> dialog.dismiss());
            dialog.setOnDismissListener(d -> {
                OPEN.remove(dialog); boolean stopped = !finished; closed = true; ui.removeCallbacksAndMessages(null);
                try { if (web != null) { web.stopLoading(); web.loadUrl("about:blank"); holder.removeAllViews(); web.destroy(); web = null; } } catch (RuntimeException ignored) {}
                if (stopped && onStopped != null) onStopped.run();
            });
            dialog.show();
        }
        /** Update 75: the browser engine is only started when a page really needs it; most pages are read as text only. */
        void ensureWeb() {
            if (web != null || closed) return; final Activity a = activity; host.heavy(); web = new WebView(a);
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
                holder.addView(web, new FrameLayout.LayoutParams(-1, -1));
        }
        /** Update 75: light reading. Fetches the page's HTML once, off the screen thread, and hands back {address, html} or null (no text page, an error, or a page that wants a real browser). */
        void light(final String url, final android.webkit.ValueCallback<String[]> then) {
            if (closed) return; final int mine = ++token; now.setText(url.replaceFirst("^https://", ""));
            new Thread(() -> { String[] got = null; try { got = lightFetch(url, agent); } catch (Exception | OutOfMemoryError ignored) {} final String[] page = got; ui.post(() -> { if (closed || mine != token) return; then.onReceiveValue(page); }); }, "genesis-light-read").start();
        }
        void line(String mark, String text) { list.append(mark).append("  ").append(text).append('\n'); steps.setText(list.toString().trim()); stepScroll.post(() -> stepScroll.fullScroll(View.FOCUS_DOWN)); }
        void finish() { finished = true; if (!closed) dialog.dismiss(); }
        /** Loads one page, lets it settle, runs the script; `then` gets the script's value, or null when the page did not load in time. */
        void visit(final String url, final String js, final int settle, final android.webkit.ValueCallback<String> then) {
            if (closed) return; ensureWeb(); if (web == null) { then.onReceiveValue(null); return; }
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
                    final Runnable share = () -> {
                            try { a.startActivity(android.content.Intent.createChooser(new android.content.Intent(android.content.Intent.ACTION_SEND).setType(mime).putExtra(android.content.Intent.EXTRA_STREAM, uri).addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION), Lang.t("Share file", "Datei teilen"))); }
                            catch (RuntimeException e) { say(a, Lang.t("No app can take this file.", "Keine App kann diese Datei annehmen.")); }
                    }, delete = () -> DialogStyle.builder(a).unsure().setTitle(Lang.t("Delete this file?", "Diese Datei löschen?")).setMessage(name + "\n\n" + Lang.t("It is removed from the phone. This cannot be undone.", "Sie wird vom Handy entfernt. Das lässt sich nicht rückgängig machen."))
                            .setNegativeButton(Lang.t("Cancel", "Abbrechen"), null).setPositiveButton(Lang.t("Delete", "Löschen"), (d, w) -> {
                                boolean gone = false; try { gone = a.getContentResolver().delete(uri, null, null) > 0; } catch (RuntimeException ignored) {}
                                if (gone) { items.remove(item); fill[0].run(); }
                                else say(a, Lang.t("Android did not let me delete this file. It was probably saved before the app was last installed. You can delete it in the phone's file app.", "Android hat mich diese Datei nicht löschen lassen. Sie wurde vermutlich vor der letzten Installation der App gespeichert. Du kannst sie in der Dateien-App des Handys löschen."));
                            }).show();
                    Origin.menu(a, v, new CharSequence[]{Lang.t("Open", "Öffnen"), Lang.t("Share", "Teilen"), Lang.t("Delete", "Löschen")}, new Runnable[]{open, share, delete});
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

    /** Update 75: one page as HTML text, without the browser engine: no pictures, styles, fonts, scripts or video are loaded. Public https only, also after each redirect; the site's own sign-in cookie travels along as in her browser. */
    static String[] lightFetch(String url, String agent) throws java.io.IOException {
        for (int hop = 0; hop < 5; hop++) {
            if (!allowed(url)) return null;
            javax.net.ssl.HttpsURLConnection c = (javax.net.ssl.HttpsURLConnection) new java.net.URL(url).openConnection();
            try {
                c.setInstanceFollowRedirects(false); c.setConnectTimeout(9000); c.setReadTimeout(12000); c.setRequestMethod("GET");
                if (agent != null && !agent.isEmpty()) c.setRequestProperty("User-Agent", agent);
                c.setRequestProperty("Accept", "text/html,application/xhtml+xml;q=0.9,text/plain;q=0.8"); c.setRequestProperty("Accept-Language", java.util.Locale.getDefault().toLanguageTag() + ",en;q=0.8");
                try { String cookies = CookieManager.getInstance().getCookie(url); if (cookies != null) c.setRequestProperty("Cookie", cookies); } catch (RuntimeException ignored) {}
                int code = c.getResponseCode();
                if (code >= 300 && code < 400) { String to = c.getHeaderField("Location"); if (to == null) return null; url = new java.net.URL(new java.net.URL(url), to).toString(); continue; }
                if (code != 200 || !LightRead.readable(c.getContentType())) return null;
                java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream(65536); byte[] buf = new byte[16384];
                try (java.io.InputStream in = c.getInputStream()) { int n; while (out.size() < LightRead.MAX_HTML && (n = in.read(buf)) > 0) out.write(buf, 0, Math.min(n, LightRead.MAX_HTML - out.size())); }
                byte[] raw = out.toByteArray(); String head = new String(raw, 0, Math.min(raw.length, 2048), java.nio.charset.StandardCharsets.ISO_8859_1);
                return new String[]{url, new String(raw, LightRead.charset(c.getContentType(), head))};
            } finally { c.disconnect(); }
        }
        return null;
    }

    /** What light reading got from one page, in the same form her browser script gives: title, text, sign-in mark. Null when the text is too short: then her browser opens the page. A sign-in page counts as read, so it is skipped and not opened again. */
    private static String lightPage(String[] got, int least) {
        if (got == null) return null;
        try {
            boolean signIn = LightRead.signIn(got[1]); String text = signIn ? "" : LightRead.text(got[1]);
            if (!signIn && text.length() < Math.max(least, 400)) return null;
            return new JSONObject().put("title", LightRead.title(got[1])).put("text", text).put("signIn", signIn).toString();
        } catch (Exception | OutOfMemoryError e) { return null; }
    }

    /** Update 76: research without a window, for her work while Gen is closed. The same rules as in her reading window (public https pages, sign-in pages skipped),
     *  but only light reading: a page that gives too little text without a real browser is left out. */
    static JSONArray lightResearch(android.content.Context c, List<String> queries, int perQuery, java.util.function.BooleanSupplier stop) {
        String agent = ""; try { agent = WebSettings.getDefaultUserAgent(c); } catch (RuntimeException ignored) {}
        JSONArray pages = new JSONArray(); java.util.Set<String> seen = new java.util.HashSet<>();
        for (String query : queries) {
            if (stop.getAsBoolean() || pages.length() >= MAX_PAGES) break;
            List<String[]> found = new ArrayList<>();
            if (query.startsWith("https://")) found.add(new String[]{query, ""});
            else {
                String words; try { words = java.net.URLEncoder.encode(query, "UTF-8"); } catch (java.io.UnsupportedEncodingException e) { continue; }
                for (String site : SEARCH_SITES) {
                    if (stop.getAsBoolean()) break;
                    try { String[] got = lightFetch(site + words, agent); if (got != null) found = LightRead.results(got[1], site + words); } catch (Exception | OutOfMemoryError ignored) {}
                    if (!found.isEmpty()) break;
                }
            }
            int taken = 0, tried = 0;
            for (String[] r : found) {
                if (stop.getAsBoolean() || taken >= perQuery || tried >= perQuery + 3 || pages.length() >= MAX_PAGES) break;
                if (!allowed(r[0]) || !seen.add(r[0].replaceAll("[?#].*$", ""))) continue;
                tried++;
                try {
                    String ready = lightPage(lightFetch(r[0], agent), 400); if (ready == null) continue;
                    JSONObject o = new JSONObject(ready); String text = o.optString("text").trim(); if (o.optBoolean("signIn") || text.length() < 400) continue;
                    String title = o.optString("title").trim(); if (title.isEmpty()) title = r[1].isEmpty() ? PictureSaver.site(r[0]) : r[1];
                    pages.put(new JSONObject().put("title", title).put("url", r[0]).put("text", text.length() > PAGE_TEXT ? text.substring(0, PAGE_TEXT) : text).put("query", query)); taken++;
                } catch (Exception | OutOfMemoryError ignored) {}
            }
        }
        return pages;
    }

    interface Collected { void done(JSONArray pages, boolean stopped); }
    static final String[] SEARCH_SITES = {"https://html.duckduckgo.com/html/?q=", "https://www.mojeek.com/search?q=", "https://www.bing.com/search?q="};
    /** Update 74: she reads up to 14 pages in one run (before: 6) and twice as much of each; the best six go into the answer. */
    static final int MAX_PAGES = 14, PAGE_TEXT = 12000;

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
            // Update 74: an entry that is a public https address is a page the owner named: she opens it directly, with the same rules as every page (sign-in pages are skipped).
            if (query.regionMatches(true, 0, "https://", 0, 8)) {
                final String site = PictureSaver.site(query);
                if (!allowed(query) || !seen.add(query.replaceAll("[?#].*$", ""))) { nextQuery[0].run(); return; }
                v.line("📄", Lang.t("Page you named: ", "Von dir genannte Seite: ") + site);
                final android.webkit.ValueCallback<String> namedRead = read -> {
                    try {
                        JSONObject o = read == null ? null : object(read); String text = o == null ? "" : o.optString("text").trim();
                        if (o == null) v.line("✗", site + Lang.t(" · did not load", " · hat nicht geladen"));
                        else if (o.optBoolean("signIn")) v.line("✗", site + Lang.t(" · sign-in page, skipped", " · Anmeldeseite, übersprungen"));
                        else if (text.length() < 200) v.line("✗", site + Lang.t(" · no readable text", " · kein lesbarer Text"));
                        else { String title = o.optString("title").trim(); if (title.isEmpty()) title = site; pages.put(new JSONObject().put("title", title).put("url", query).put("text", text.length() > PAGE_TEXT ? text.substring(0, PAGE_TEXT) : text).put("query", query)); v.line("✓", (title.length() > 60 ? title.substring(0, 60) + "…" : title) + " · " + site); }
                    } catch (Exception e) { v.line("✗", site + Lang.t(" · could not be read", " · ließ sich nicht lesen")); }
                    nextQuery[0].run();
                };
                v.light(query, got -> { String ready = lightPage(got, 200); if (ready != null) namedRead.onReceiveValue(ready); else v.visit(query, ARTICLE_JS, 1300, namedRead); });
                return;
            }
            v.line("🔎", Lang.t("Search: ", "Suche: ") + query);
            final String words; try { words = java.net.URLEncoder.encode(query, "UTF-8"); } catch (Exception e) { nextQuery[0].run(); return; }
            final int[] engine = {0}; final Runnable[] ask = new Runnable[1];
            final android.webkit.ValueCallback<String>[] results = new android.webkit.ValueCallback[1];
            ask[0] = () -> { final String search = SEARCH_SITES[engine[0]] + words; v.light(search, got -> {
                // Light reading first: the result links straight from the search page's HTML. Only when that finds nothing, the page is opened in her browser.
                String ready = null;
                try { if (got != null) { JSONArray list = new JSONArray(); for (String[] r : LightRead.results(got[1], search)) list.put(new JSONObject().put("u", r[0]).put("t", r[1])); if (list.length() > 0) ready = list.toString(); } } catch (Exception ignored) {}
                if (ready != null) results[0].onReceiveValue(ready); else v.visit(search, resultsJs, 900, results[0]);
            }); };
            results[0] = value -> {
                final List<JSONObject> found = new ArrayList<>();
                try { JSONArray list = array(value); for (int i = 0; i < list.length(); i++) { JSONObject o = list.optJSONObject(i); if (o != null && allowed(o.optString("u"))) found.add(o); } } catch (Exception ignored) {}
                if (found.isEmpty()) { v.line("✗", value == null ? Lang.t("The search page did not load.", "Die Suchseite hat nicht geladen.") : Lang.t("The search page showed no results.", "Die Suchseite zeigte keine Ergebnisse.")); if (engine[0] + 1 < SEARCH_SITES.length) { engine[0]++; v.line("🔎", Lang.t("Trying another search site", "Versuche eine andere Suchseite")); ask[0].run(); } else nextQuery[0].run(); return; }
                final int[] index = {-1}, taken = {0}; final Runnable[] nextPage = new Runnable[1];
                nextPage[0] = () -> {
                    index[0]++;
                    if (taken[0] >= perQuery || index[0] >= found.size() || index[0] >= perQuery + 3 || pages.length() >= MAX_PAGES) { nextQuery[0].run(); return; }
                    final JSONObject c = found.get(index[0]); final String u = c.optString("u"), site = PictureSaver.site(u);
                    if (!seen.add(u.replaceAll("[?#].*$", ""))) { nextPage[0].run(); return; }
                    final android.webkit.ValueCallback<String> pageRead = read -> {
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
                    };
                    v.light(u, got -> { String ready = lightPage(got, 400); if (ready != null) pageRead.onReceiveValue(ready); else v.visit(u, ARTICLE_JS, 1300, pageRead); });
                };
                nextPage[0].run();
            };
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

    /** A small square copy of a picture for the files list. Loaded a few at a time, scaled down, never saved; the same address rules as for every page. */
    private static void thumb(final Activity a, final android.widget.ImageView into, final String url, final String agent, final String page, java.util.concurrent.ExecutorService pool, final java.util.concurrent.atomic.AtomicBoolean closed, final Map<String, android.graphics.Bitmap> cache, final int px) {
        android.graphics.Bitmap have = cache.get(url); if (have != null) { into.setImageBitmap(have); return; }
        if (!allowed(url) || pool.isShutdown()) return;
        try { pool.execute(() -> {
            java.net.HttpURLConnection c = null;
            try {
                String at = url; int hops = 0;
                while (true) {
                    if (closed.get() || !allowed(at)) return;
                    c = (java.net.HttpURLConnection) new java.net.URL(at).openConnection(); c.setInstanceFollowRedirects(false); c.setConnectTimeout(8000); c.setReadTimeout(12000);
                    for (Map.Entry<String, String> e : headersFor(at, agent, page).entrySet()) c.setRequestProperty(e.getKey(), e.getValue());
                    int code = c.getResponseCode(); String location = c.getHeaderField("Location");
                    if (code >= 300 && code < 400 && location != null && hops++ < 4) { at = new java.net.URL(new java.net.URL(at), location).toString(); c.disconnect(); c = null; continue; }
                    if (code != 200) return;
                    break;
                }
                java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream(); byte[] buffer = new byte[16384]; int n;
                try (java.io.InputStream in = c.getInputStream()) { while ((n = in.read(buffer)) > 0) { if (closed.get() || out.size() + n > 6 * 1024 * 1024) return; out.write(buffer, 0, n); } }
                byte[] data = out.toByteArray();
                android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options(); o.inJustDecodeBounds = true; android.graphics.BitmapFactory.decodeByteArray(data, 0, data.length, o);
                int sample = 1; while (o.outWidth / (sample * 2) >= px && o.outHeight / (sample * 2) >= px) sample *= 2;
                o = new android.graphics.BitmapFactory.Options(); o.inSampleSize = sample; o.inPreferredConfig = android.graphics.Bitmap.Config.RGB_565;
                final android.graphics.Bitmap bitmap = android.graphics.BitmapFactory.decodeByteArray(data, 0, data.length, o);
                if (bitmap == null || closed.get()) return;
                cache.put(url, bitmap);
                new Handler(Looper.getMainLooper()).post(() -> { if (!closed.get() && !gone(a)) into.setImageBitmap(bitmap); });
            } catch (Exception | OutOfMemoryError ignored) {
            } finally { if (c != null) c.disconnect(); }
        }); } catch (RuntimeException ignored) {}
    }

    /** The full picture behind a preview: she opens the preview's own page once, takes its main picture, and remembers it for this list. Falls back to the preview. */
    private static void fullPicture(final Activity a, final Host h, final JSONObject item, final String target, final String preview, final android.webkit.ValueCallback<String> then) {
        String known = item.optString("f"); if (allowed(known)) { then.onReceiveValue(known); return; }
        final String js; try { js = script(a, "main", ""); } catch (Exception e) { then.onReceiveValue(preview); return; }
        final Visitor v = new Visitor(a, h, Lang.t("Getting the full picture", "Hole das volle Bild"));
        v.visit(target, js, 1100, value -> {
            String u = ""; try { if (value != null) u = object(value).optString("u"); } catch (Exception ignored) {}
            v.finish(); if (gone(a)) return;
            if (allowed(u)) { try { item.put("f", u); } catch (Exception ignored) {} then.onReceiveValue(u); }
            else { try { android.widget.Toast.makeText(a, Lang.t("I found no larger picture on its page. This is the preview.", "Auf seiner Seite habe ich kein größeres Bild gefunden. Das ist die Vorschau."), android.widget.Toast.LENGTH_LONG).show(); } catch (RuntimeException ignored) {} then.onReceiveValue(preview); }
        });
    }

    /** Length of a video as 1:05 or 1:02:03. */
    static String clock(long ms) { long t = Math.max(0, ms / 1000), hh = t / 3600, mm = (t % 3600) / 60, ss = t % 60; return hh > 0 ? hh + ":" + (mm < 10 ? "0" : "") + mm + ":" + (ss < 10 ? "0" : "") + ss : mm + ":" + (ss < 10 ? "0" : "") + ss; }

    /** For the files list: one frame of a video as its small picture (into may be null) and its length behind the row text. Read from the video itself, nothing is saved. */
    private static void videoInfo(final Activity a, final android.widget.ImageView into, final TextView sub, final String text, final String url, final String agent, final String page, java.util.concurrent.ExecutorService pool, final java.util.concurrent.atomic.AtomicBoolean closed, final Map<String, android.graphics.Bitmap> cache, final Map<String, String> lengths, final int px) {
        final String key = "video:" + url; android.graphics.Bitmap have = cache.get(key); String known = lengths.get(url);
        if (have != null && into != null) into.setImageBitmap(have);
        if (known != null) sub.setText(text + " · " + known);
        if ((have != null || into == null) && known != null) return;
        if (!allowed(url) || pool.isShutdown()) return;
        try { pool.execute(() -> {
            android.media.MediaMetadataRetriever r = null;
            try {
                if (closed.get()) return;
                String at = finalAddress(url, agent, page); if (at == null || closed.get()) return;
                r = new android.media.MediaMetadataRetriever(); r.setDataSource(at, headersFor(at, agent, page));
                String d = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION);
                long ms = 0; try { ms = Long.parseLong(d); } catch (RuntimeException ignored) {}
                final String length = ms > 0 ? clock(ms) : null; if (length != null) lengths.put(url, length);
                android.graphics.Bitmap bitmap = null;
                if (into != null && cache.get(key) == null && !closed.get()) {
                    long us = Math.min(Math.max(ms, 0) * 1000 / 4, 3000000L);
                    android.graphics.Bitmap full = Build.VERSION.SDK_INT >= 27 ? r.getScaledFrameAtTime(us, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC, px * 2, px * 2) : r.getFrameAtTime(us, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                    if (full != null && Build.VERSION.SDK_INT < 27) { float f = Math.min(1f, (px * 2f) / Math.max(1, Math.min(full.getWidth(), full.getHeight()))); bitmap = android.graphics.Bitmap.createScaledBitmap(full, Math.max(1, Math.round(full.getWidth() * f)), Math.max(1, Math.round(full.getHeight() * f)), true); }
                    else bitmap = full;
                    if (bitmap != null) cache.put(key, bitmap);
                }
                final android.graphics.Bitmap show = bitmap;
                new Handler(Looper.getMainLooper()).post(() -> { if (closed.get() || gone(a)) return; if (show != null && into != null) into.setImageBitmap(show); if (length != null) sub.setText(text + " · " + length); });
            } catch (Exception | OutOfMemoryError ignored) {
            } finally { if (r != null) try { r.release(); } catch (Exception ignored) {} }
        }); } catch (RuntimeException ignored) {}
    }

    /** The three-dot menu of a viewer screen. */
    private static TextView more(final Activity a, Host h, int color, final Runnable download) { return more(a, h, color, download, null, null); }
    /** The three-dot menu: download, and for a video also its sound alone (listen or save). */
    private static TextView more(final Activity a, Host h, int color, final Runnable download, final Runnable listen, final Runnable saveSound) { return more(a, h, color, download, listen, saveSound, null); }
    private static TextView more(final Activity a, Host h, int color, final Runnable download, final Runnable listen, final Runnable saveSound, final Runnable site) {
        TextView dots = chip(a, h, "⋮", color); dots.setTextSize(22); dots.setContentDescription(Lang.t("More", "Mehr"));
        dots.setOnClickListener(v -> {
            java.util.List<CharSequence> names = new java.util.ArrayList<>(); java.util.List<Runnable> acts = new java.util.ArrayList<>();
            names.add(Lang.t("Download", "Herunterladen")); acts.add(download);
            if (listen != null) { names.add(Lang.t("Listen to the sound only", "Nur den Ton anhören")); acts.add(listen); }
            if (saveSound != null) { names.add(Lang.t("Save the sound only", "Nur den Ton speichern")); acts.add(saveSound); }
            if (site != null) { names.add(Lang.t("Open website", "Website öffnen")); acts.add(site); }
            Origin.menu(a, v, names.toArray(new CharSequence[0]), acts.toArray(new Runnable[0]));
        });
        return dots;
    }

    /** A direct download button: one tap, no second question. */
    private static TextView arrow(Activity a, Host h, int color, final Runnable download) {
        TextView v = chip(a, h, "⬇", color); v.setTextSize(20); v.setContentDescription(Lang.t("Download", "Herunterladen"));
        v.setOnClickListener(x -> download.run());
        return v;
    }

    private static Map<String, String> headersFor(String url, String agent, String page) {
        Map<String, String> m = new HashMap<>();
        if (agent != null) m.put("User-Agent", agent);
        if (page != null) m.put("Referer", page);
        try { String c = CookieManager.getInstance().getCookie(url); if (c != null) m.put("Cookie", c); } catch (RuntimeException ignored) {}
        return m;
    }

    /** Follows redirects one by one, each checked like every address she opens (HTTPS only, no home-network addresses). Returns the last address, or null. */
    private static String finalAddress(String url, String agent, String page) {
        String at = url;
        for (int hop = 0; hop < 6; hop++) {
            if (!allowed(at)) return null;
            javax.net.ssl.HttpsURLConnection c = null;
            try {
                c = (javax.net.ssl.HttpsURLConnection) new java.net.URL(at).openConnection();
                c.setInstanceFollowRedirects(false); c.setConnectTimeout(15000); c.setReadTimeout(15000); c.setRequestProperty("Range", "bytes=0-0");
                for (Map.Entry<String, String> e : headersFor(at, agent, page).entrySet()) c.setRequestProperty(e.getKey(), e.getValue());
                int code = c.getResponseCode(); String location = c.getHeaderField("Location");
                if (code >= 300 && code < 400 && location != null) { at = new java.net.URL(new java.net.URL(at), location).toString(); continue; }
                return code == 200 || code == 206 ? at : null;
            } catch (java.io.IOException | RuntimeException e) { return null; }
            finally { if (c != null) c.disconnect(); }
        }
        return null;
    }

    /** Update 51: the sound of a web video without its picture. */
    static void listen(final Activity a, final Host h, final String url, final String title, final String agent, final String page) {
        if (!allowed(url) || gone(a)) return;
        say(a, Lang.t("Opening the sound…", "Öffne den Ton…"));
        new Thread(() -> {
            final String at = finalAddress(url, agent, page);
            new Handler(Looper.getMainLooper()).post(() -> {
                if (gone(a)) return;
                if (at == null) { say(a, Lang.t("The website does not give this file out, so I cannot play its sound.", "Die Website gibt diese Datei nicht heraus, deshalb kann ich ihren Ton nicht abspielen.")); return; }
                play(a, h, Uri.parse(at), "audio", title, headersFor(at, agent, page), null);
            });
        }, "genesis-listen").start();
    }

    /** Update 51: saves only the sound track of a web video as its own file (.m4a or .webm), unchanged in quality. */
    static void saveSound(final Activity a, final Host h, final String url, final String title, final String agent, final String page) {
        if (!allowed(url) || gone(a)) return;
        LinearLayout box = new LinearLayout(a); box.setOrientation(LinearLayout.VERTICAL); box.setPadding(h.dp(20), h.dp(12), h.dp(20), h.dp(4));
        final ProgressBar bar = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal); bar.setMax(1000); bar.setIndeterminate(true);
        final TextView line = new TextView(a); line.setTextSize(13); line.setTextColor(h.secondary()); line.setText(Lang.t("Reading the video…", "Lese das Video…")); line.setPadding(0, h.dp(6), 0, 0);
        box.addView(bar, new LinearLayout.LayoutParams(-1, -2)); box.addView(line);
        final java.util.concurrent.atomic.AtomicBoolean stop = new java.util.concurrent.atomic.AtomicBoolean(false), finished = new java.util.concurrent.atomic.AtomicBoolean(false);
        final AlertDialog dialog = DialogStyle.builder(a).setTitle(Lang.t("Saving the sound", "Speichere den Ton")).setView(box).setCancelable(false).setNegativeButton(Lang.t("Stop", "Stoppen"), null).create();
        OPEN.add(dialog);
        dialog.setOnDismissListener(d -> { OPEN.remove(dialog); stop.set(true); });
        dialog.show();
        final android.widget.Button stopButton = dialog.getButton(AlertDialog.BUTTON_NEGATIVE);
        stopButton.setOnClickListener(v -> { if (finished.get()) dialog.dismiss(); else { stop.set(true); line.setText(Lang.t("Stopping…", "Stoppe…")); } });
        final Handler ui = new Handler(Looper.getMainLooper());
        final android.content.Context app = a.getApplicationContext();
        new Thread(() -> {
            String problem = null, answer = null; Uri saved = null; String outMime = "audio/mp4";
            android.media.MediaExtractor ex = null; android.media.MediaMuxer mux = null; PictureSaver.Pending pending = null;
            java.io.File temp = new java.io.File(app.getCacheDir(), "sound-" + System.nanoTime() + ".tmp");
            try {
                String at = finalAddress(url, agent, page);
                if (at == null) problem = Lang.t("The website does not give this file out without a sign-in or payment, or it moved to an address I do not open.", "Die Website gibt diese Datei nicht ohne Anmeldung oder Bezahlung heraus, oder sie liegt an einer Adresse, die ich nicht öffne.");
                else {
                    ex = new android.media.MediaExtractor(); ex.setDataSource(at, headersFor(at, agent, page));
                    int track = -1; android.media.MediaFormat format = null;
                    for (int i = 0; i < ex.getTrackCount(); i++) { android.media.MediaFormat f = ex.getTrackFormat(i); String m = f.getString(android.media.MediaFormat.KEY_MIME); if (m != null && m.startsWith("audio/")) { track = i; format = f; break; } }
                    String codec = format == null ? "" : String.valueOf(format.getString(android.media.MediaFormat.KEY_MIME));
                    boolean webm = codec.equals("audio/opus") || codec.equals("audio/vorbis");
                    if (track < 0) problem = Lang.t("This video has no sound track.", "Dieses Video hat keine Tonspur.");
                    else if (!webm && !codec.equals("audio/mp4a-latm")) problem = Lang.t("The sound of this video is in a format I cannot save on its own (", "Der Ton dieses Videos hat ein Format, das ich nicht einzeln speichern kann (") + codec + Lang.t("). You can still listen to it.", "). Anhören kannst du ihn trotzdem.");
                    else {
                        outMime = webm ? "audio/webm" : "audio/mp4";
                        ex.selectTrack(track);
                        mux = new android.media.MediaMuxer(temp.getAbsolutePath(), webm ? android.media.MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM : android.media.MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
                        int out = mux.addTrack(format); mux.start();
                        final long total = format.containsKey(android.media.MediaFormat.KEY_DURATION) ? format.getLong(android.media.MediaFormat.KEY_DURATION) : -1;
                        java.nio.ByteBuffer buffer = java.nio.ByteBuffer.allocate(1 << 20); android.media.MediaCodec.BufferInfo info = new android.media.MediaCodec.BufferInfo(); long last = 0; int samples = 0;
                        while (true) {
                            if (stop.get()) { problem = Lang.t("Stopped. Nothing was saved.", "Gestoppt. Es wurde nichts gespeichert."); break; }
                            int n = ex.readSampleData(buffer, 0); if (n < 0) break;
                            info.offset = 0; info.size = n; info.presentationTimeUs = ex.getSampleTime(); info.flags = (ex.getSampleFlags() & android.media.MediaExtractor.SAMPLE_FLAG_SYNC) != 0 ? android.media.MediaCodec.BUFFER_FLAG_KEY_FRAME : 0;
                            mux.writeSampleData(out, buffer, info); samples++; ex.advance();
                            final long now = info.presentationTimeUs;
                            if (total > 0 && now - last > 2000000) { last = now; ui.post(() -> { bar.setIndeterminate(false); bar.setProgress((int) Math.min(1000, now * 1000 / total)); line.setText(clock((int) (now / 1000)) + " / " + clock((int) (total / 1000))); }); }
                        }
                        mux.stop(); mux.release(); mux = null;
                        if (problem == null && (samples == 0 || temp.length() == 0)) problem = Lang.t("The sound track was empty.", "Die Tonspur war leer.");
                        if (problem == null) {
                            String base = title == null || title.trim().isEmpty() ? "sound" : title.trim().replaceAll("\\.[A-Za-z0-9]{2,5}$", "").replaceAll("[^\\p{L}\\p{N} ._-]", "_");
                            if (base.length() > 60) base = base.substring(0, 60);
                            pending = PictureSaver.begin(app, base + (webm ? ".webm" : ".m4a"), outMime, page == null ? url : page, temp.length());
                            try (java.io.InputStream in = new java.io.FileInputStream(temp)) { byte[] buf = new byte[131072]; int n; while ((n = in.read(buf)) > 0) pending.out.write(buf, 0, n); }
                            pending.commit(); saved = pending.saved.uri;
                            answer = Lang.t("Sound of the video (", "Ton des Videos (") + PagePictures.size(temp.length()) + ") " + Lang.t("is saved as its own file in ", "ist als eigene Datei gespeichert in ") + pending.saved.where + (pending.saved.card ? Lang.t(" on your card", " auf deiner Karte") : "") + ".";
                            pending = null;
                        }
                    }
                }
            } catch (java.io.IOException | RuntimeException e) {
                problem = stop.get() ? Lang.t("Stopped. Nothing was saved.", "Gestoppt. Es wurde nichts gespeichert.") : Lang.t("I could not take the sound out of this video. It may be a stream or a format this phone cannot read. You can still listen to it.", "Ich konnte den Ton nicht aus diesem Video lösen. Vielleicht ist es ein Stream oder ein Format, das dieses Handy nicht lesen kann. Anhören kannst du ihn trotzdem.");
                DiagLog.add("download", "sound only failed: " + e.getClass().getSimpleName());
            } finally {
                try { if (mux != null) mux.release(); } catch (RuntimeException ignored) {}
                try { if (ex != null) ex.release(); } catch (RuntimeException ignored) {}
                if (pending != null) pending.abort();
                temp.delete();
            }
            final String said = problem, done = answer, type = outMime; final Uri uri = saved;
            ui.post(() -> {
                finished.set(true); bar.setIndeterminate(false);
                if (!dialog.isShowing()) { if (done != null) h.saved(done, uri, type, page == null ? url : page); return; }
                stopButton.setText(Lang.t("Close", "Schließen"));
                if (done == null) { bar.setProgress(0); dialog.setTitle(Lang.t("Not saved", "Nicht gespeichert")); line.setTextColor(Face.COLOR[Face.SAD]); line.setText(said); return; }
                bar.setProgress(1000); dialog.setTitle(Lang.t("Saved", "Gespeichert")); line.setTextColor(Face.COLOR[Face.HAPPY]); line.setText(done);
                h.saved(done, uri, type, page == null ? url : page);
            });
        }, "genesis-sound").start();
    }

    /** What the page holds, shown like a file app: Videos, Pictures and Audio as three buttons, each a list. */
    private static void showFiles(final Activity a, final Host h, JSONArray found, final String agent, final String page) {
        final java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(3);
        final java.util.concurrent.atomic.AtomicBoolean closed = new java.util.concurrent.atomic.AtomicBoolean(false);
        final Map<String, android.graphics.Bitmap> thumbs = new java.util.concurrent.ConcurrentHashMap<>();
        final java.util.concurrent.ExecutorService videoPool = java.util.concurrent.Executors.newFixedThreadPool(2);
        final Map<String, String> lengths = new java.util.concurrent.ConcurrentHashMap<>();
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
                if ("audio".equals(kind) && !lists.get(0).isEmpty()) none.setPadding(h.dp(8), h.dp(12), h.dp(8), 0);
                none.setText("video".equals(kind) ? Lang.t("This page offers no video as a file. A video that only plays inside the page can be watched in the browser view, but not saved.", "Diese Seite bietet kein Video als Datei an. Ein Video, das nur in der Seite läuft, kannst du in der Browseransicht ansehen, aber nicht speichern.")
                    : "audio".equals(kind) ? Lang.t("No sound files found on this page.", "Keine Tondateien auf dieser Seite gefunden.") : Lang.t("No pictures found on this page.", "Keine Bilder auf dieser Seite gefunden."));
                list.addView(none); if (!("audio".equals(kind) && !lists.get(0).isEmpty())) return;
            }
            for (int i = 0; i < items.size(); i++) {
                final JSONObject o = items.get(i); final String u = o.optString("u");
                String label = o.optString("l"); String file = Uri.parse(u).getLastPathSegment(); if (file == null || file.isEmpty()) file = PictureSaver.site(u);
                final String shown = label.isEmpty() ? file : label;
                LinearLayout row = new LinearLayout(a); row.setOrientation(LinearLayout.HORIZONTAL); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(h.dp(4), h.dp(8), h.dp(4), h.dp(8)); row.setMinimumHeight(h.dp(60)); row.setFocusable(true);
                // Update 51: a square in front of each row; for pictures it shows the picture itself, small.
                android.graphics.drawable.GradientDrawable square = new android.graphics.drawable.GradientDrawable(); square.setCornerRadius(h.dp(6)); square.setColor("image".equals(kind) ? 0xFF1C1C22 : h.accent());
                android.widget.ImageView frame = null;
                if ("image".equals(kind)) {
                    android.widget.ImageView small = new android.widget.ImageView(a); small.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP); small.setBackground(square); small.setClipToOutline(true);
                    row.addView(small, new LinearLayout.LayoutParams(h.dp(64), h.dp(64)));
                    thumb(a, small, u, agent, page, pool, closed, thumbs, h.dp(64));
                } else if ("video".equals(kind)) {
                    // A frame of the video itself, with a small play mark on it.
                    FrameLayout box = new FrameLayout(a); square.setColor(0xFF1C1C22);
                    frame = new android.widget.ImageView(a); frame.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP); frame.setBackground(square); frame.setClipToOutline(true);
                    TextView mark = new GenKey(a); mark.setText("▶"); mark.setTextSize(16); mark.setTextColor(Color.WHITE); mark.setShadowLayer(4f, 0f, 0f, Color.BLACK); mark.setGravity(Gravity.CENTER);
                    box.addView(frame, new FrameLayout.LayoutParams(-1, -1)); box.addView(mark, new FrameLayout.LayoutParams(-1, -1));
                    row.addView(box, new LinearLayout.LayoutParams(h.dp(64), h.dp(64)));
                } else {
                    TextView icon = new GenKey(a); icon.setText("♪"); icon.setTextSize(20); icon.setTextColor(h.background()); icon.setGravity(Gravity.CENTER); icon.setBackground(square);
                    row.addView(icon, new LinearLayout.LayoutParams(h.dp(64), h.dp(64)));
                }
                LinearLayout texts = new LinearLayout(a); texts.setOrientation(LinearLayout.VERTICAL); texts.setPadding(h.dp(14), 0, h.dp(6), 0);
                TextView name = new TextView(a); name.setText(shown); name.setTextSize(15); name.setTextColor(h.text()); name.setSingleLine(true); name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
                final String pageOfPicture = o.optString("p"); final boolean thumbnail = "image".equals(kind) && allowed(pageOfPicture);
                String size = o.optInt("w") > 0 ? o.optInt("w") + "×" + o.optInt("h") + " · " : "image".equals(kind) ? Lang.t("largest version · ", "größte Fassung · ") : "";
                TextView sub = new TextView(a); sub.setText((i + 1) + " · " + (thumbnail ? Lang.t("tap for the full picture", "tippen für das volle Bild") : size + (label.isEmpty() ? PictureSaver.site(u) : file))); sub.setTextSize(12); sub.setTextColor(h.secondary()); sub.setSingleLine(true); sub.setEllipsize(TextUtils.TruncateAt.MIDDLE);
                texts.addView(name); texts.addView(sub); row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));
                if ("video".equals(kind)) videoInfo(a, frame, sub, String.valueOf(sub.getText()), u, agent, page, videoPool, closed, thumbs, lengths, h.dp(64));
                // Update 51: tapping a download button is the request; there is no second question.
                final Runnable download = () -> download(a, h, u, agent, page);
                final Runnable listen = "video".equals(kind) ? () -> listen(a, h, u, shown, agent, page) : null, sound = "video".equals(kind) ? () -> saveSound(a, h, u, shown, agent, page) : null;
                if ("video".equals(kind)) row.addView(more(a, h, h.text(), download, listen, sound));
                // Update 51: a preview row fetches the full picture from its own page by itself; one tap shows it, the arrow saves it.
                if (thumbnail) row.addView(arrow(a, h, h.accent(), () -> fullPicture(a, h, o, pageOfPicture, u, best -> download(a, h, best, agent, best.equals(u) ? page : pageOfPicture))));
                else row.addView(arrow(a, h, h.accent(), download));
                row.setOnClickListener(v -> {
                    if (thumbnail) fullPicture(a, h, o, pageOfPicture, u, best -> picture(a, h, best, shown, () -> download(a, h, best, agent, best.equals(u) ? page : pageOfPicture), () -> browse(a, pageOfPicture, h)));
                    else if ("image".equals(kind)) picture(a, h, u, shown, download, allowed(page) ? () -> browse(a, page, h) : null);
                    else watch(a, h, u, kind, shown, page, download, listen, sound);
                });
                list.addView(row);
            }
            if ("audio".equals(kind) && !lists.get(0).isEmpty()) {
                // The sound of each video of the page, on its own: tap to listen, the arrow saves it as a sound file.
                TextView head = new TextView(a); head.setText(Lang.t("Sound of the videos on this page", "Ton der Videos dieser Seite")); head.setTextSize(13); head.setTextColor(h.secondary()); head.setPadding(h.dp(8), h.dp(16), h.dp(8), h.dp(4)); list.addView(head);
                for (final JSONObject o : lists.get(0)) {
                    final String u = o.optString("u"); String label = o.optString("l"); String file = Uri.parse(u).getLastPathSegment(); if (file == null || file.isEmpty()) file = PictureSaver.site(u);
                    final String shown = label.isEmpty() ? file : label;
                    LinearLayout row = new LinearLayout(a); row.setOrientation(LinearLayout.HORIZONTAL); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(h.dp(4), h.dp(8), h.dp(4), h.dp(8)); row.setMinimumHeight(h.dp(60)); row.setFocusable(true);
                    TextView icon = new GenKey(a); icon.setText("♪"); icon.setTextSize(20); icon.setTextColor(h.background()); icon.setGravity(Gravity.CENTER);
                    android.graphics.drawable.GradientDrawable round = new android.graphics.drawable.GradientDrawable(); round.setCornerRadius(h.dp(6)); round.setColor(h.accent()); icon.setBackground(round);
                    row.addView(icon, new LinearLayout.LayoutParams(h.dp(64), h.dp(64)));
                    LinearLayout texts = new LinearLayout(a); texts.setOrientation(LinearLayout.VERTICAL); texts.setPadding(h.dp(14), 0, h.dp(6), 0);
                    TextView name = new TextView(a); name.setText(shown); name.setTextSize(15); name.setTextColor(h.text()); name.setSingleLine(true); name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
                    TextView sub = new TextView(a); sub.setText(Lang.t("sound of the video · tap to listen", "Ton des Videos · zum Anhören tippen")); sub.setTextSize(12); sub.setTextColor(h.secondary()); sub.setSingleLine(true);
                    texts.addView(name); texts.addView(sub); row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));
                    // No picture for a sound, only the length of the video it comes from, to tell them apart.
                    videoInfo(a, null, sub, String.valueOf(sub.getText()), u, agent, page, videoPool, closed, thumbs, lengths, h.dp(64));
                    row.addView(arrow(a, h, h.accent(), () -> saveSound(a, h, u, shown, agent, page)));
                    row.setOnClickListener(v -> listen(a, h, u, shown, agent, page));
                    list.addView(row);
                }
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
        dialog.setOnDismissListener(d -> { OPEN.remove(dialog); closed.set(true); pool.shutdownNow(); videoPool.shutdownNow(); });
        fill[0].run(); dialog.show();
    }

    /**
     * Update 71: makes a picture of a website larger and sharper with the Real-ESRGAN module the Create studio already uses (2× or 4×, up to 4096 pixels a side).
     * The owner taps "4K"; the module is downloaded once after a question; the work runs as a visible studio job and the result is saved like any download (Pictures/GENESIS/Web).
     * It sharpens what is there and invents fine detail; it cannot bring back what the website never had.
     */
    static void sharpen(final Activity a, final String url, final String title, final String agent) {
        if (!allowed(url) || gone(a)) return;
        say(a, Lang.t("Fetching the picture…", "Hole das Bild…")); final Handler ui = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            final byte[] data = bytes(url, agent, null, 40L * 1024 * 1024); int w = 0, hgt = 0;
            if (data != null) { android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options(); o.inJustDecodeBounds = true; android.graphics.BitmapFactory.decodeByteArray(data, 0, data.length, o); w = o.outWidth; hgt = o.outHeight; }
            final int width = w, height = hgt, factor = ViewerRules.sharpenFactor(w, hgt);
            ui.post(() -> {
                if (gone(a)) return;
                if (data == null || width <= 0) { say(a, Lang.t("I could not fetch this picture.", "Ich konnte dieses Bild nicht holen.")); return; }
                if (factor == 0) { say(a, Lang.t("This picture is already " + width + "×" + height + ". It is too large to sharpen further.", "Dieses Bild hat schon " + width + "×" + height + ". Es ist zu groß, um es weiter zu schärfen.")); return; }
                final ImageCatalog.Pack pack = ImageCatalog.find(factor == 4 ? "upscaler-x4" : "upscaler-x2"); if (pack == null) return;
                final Runnable go = () -> {
                    StudioService.UpscaleTask t = new StudioService.UpscaleTask(); t.factor = factor; t.data = data; t.name = title == null || title.isEmpty() ? PictureSaver.site(url) : title; t.from = url;
                    say(a, StudioService.submit(a, StudioJobs.UPSCALE, t.name, t) == null ? Lang.t("Too many jobs are waiting. Let some finish first.", "Zu viele Aufträge warten. Lass erst einige fertig werden.")
                        : Lang.t("Sharpening " + width + "×" + height + " to " + width * factor + "×" + height * factor + ". This takes a few minutes. It is then saved with your other downloads (Pictures → GENESIS → Web). The notification shows the progress.", "Schärfe " + width + "×" + height + " auf " + width * factor + "×" + height * factor + ". Das dauert einige Minuten. Danach liegt es bei deinen anderen Downloads (Bilder → GENESIS → Web). Die Benachrichtigung zeigt den Fortschritt."));
                };
                ImageModels models = new ImageModels(StudioService.modelDir(a));
                if (models.installed(pack)) { go.run(); return; }
                DialogStyle.builder(a).setTitle(pack.label).setMessage(Lang.t("To sharpen pictures I need this module once (", "Zum Schärfen brauche ich einmal dieses Modul (") + ImageModels.gb(models.missingBytes(pack)) + Lang.t("). It is saved with the other picture models. Download it now and sharpen this picture afterwards?", "). Es wird bei den anderen Bildmodellen gespeichert. Jetzt laden und danach dieses Bild schärfen?"))
                    .setNegativeButton(Lang.t("Cancel", "Abbrechen"), null)
                    .setPositiveButton(Lang.t("Download", "Laden"), (d, x) -> { StudioService.DownloadTask dl = new StudioService.DownloadTask(); dl.packId = pack.id; StudioService.submit(a, StudioJobs.DOWNLOAD, pack.label, dl); go.run(); }).show();
            });
        }, "gen-sharpen").start();
    }
    /** The bytes of a public HTTPS file, with the same guards as every other fetch here; null when it is not there, too large or behind a wall. Worker thread. */
    private static byte[] bytes(String url, String agent, String page, long max) {
        java.net.HttpURLConnection c = null;
        try {
            String at = url; int hops = 0;
            while (true) {
                if (!allowed(at)) return null;
                c = (java.net.HttpURLConnection) new java.net.URL(at).openConnection(); c.setInstanceFollowRedirects(false); c.setConnectTimeout(8000); c.setReadTimeout(20000);
                for (Map.Entry<String, String> e : headersFor(at, agent, page).entrySet()) c.setRequestProperty(e.getKey(), e.getValue());
                int code = c.getResponseCode(); String location = c.getHeaderField("Location");
                if (code >= 300 && code < 400 && location != null && hops++ < 4) { at = new java.net.URL(new java.net.URL(at), location).toString(); c.disconnect(); c = null; continue; }
                if (code != 200) return null;
                break;
            }
            if (c.getContentLengthLong() > max) return null;
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream(); byte[] buffer = new byte[65536]; int n;
            try (java.io.InputStream in = c.getInputStream()) { while ((n = in.read(buffer)) > 0) { if (out.size() + n > max) return null; out.write(buffer, 0, n); } }
            return out.toByteArray();
        } catch (java.io.IOException | RuntimeException e) { return null; }
        finally { if (c != null) try { c.disconnect(); } catch (RuntimeException ignored) {} }
    }

    /** One picture, full screen, zoomable; the three-dot menu downloads it. */
    private static void picture(final Activity a, final Host h, final String url, String title, Runnable download) { picture(a, h, url, title, download, null); }
    private static void picture(final Activity a, final Host h, final String url, String title, Runnable download, Runnable site) {
        if (!allowed(url)) return;
        LinearLayout root = new LinearLayout(a); root.setOrientation(LinearLayout.VERTICAL); root.setBackgroundColor(Color.BLACK);
        LinearLayout top = new LinearLayout(a); top.setOrientation(LinearLayout.HORIZONTAL); top.setGravity(Gravity.CENTER_VERTICAL);
        TextView close = chip(a, h, "✕", Color.WHITE);
        TextView name = new TextView(a); name.setText(title == null ? "" : title); name.setTextSize(14); name.setTextColor(Color.WHITE); name.setSingleLine(true); name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        top.addView(close); top.addView(name, new LinearLayout.LayoutParams(0, -2, 1f)); final TextView sharp = chip(a, h, "4K", Color.WHITE); sharp.setContentDescription(Lang.t("Sharpen up to 4K", "Bis 4K schärfen")); top.addView(sharp);
        if (download != null) { top.addView(arrow(a, h, Color.WHITE, download)); top.addView(more(a, h, Color.WHITE, download, null, null, site)); } root.addView(top);
        final WebView web = new WebView(a); web.setBackgroundColor(Color.BLACK);
        WebSettings s = web.getSettings(); s.setJavaScriptEnabled(false); s.setAllowFileAccess(false); s.setAllowContentAccess(false); s.setBuiltInZoomControls(true); s.setDisplayZoomControls(false); s.setLoadWithOverviewMode(true); s.setUseWideViewPort(true);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        web.setWebViewClient(new Guard() { @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) { return true; } });
        final FrameLayout holder = new FrameLayout(a); holder.addView(web, new FrameLayout.LayoutParams(-1, -1)); root.addView(holder, new LinearLayout.LayoutParams(-1, 0, 1f));
        final Dialog d = fullScreen(a, root, Color.BLACK);
        close.setOnClickListener(v -> d.dismiss());
        final boolean[] shut = {false};
        d.setOnDismissListener(x -> { shut[0] = true; OPEN.remove(d); try { web.loadUrl("about:blank"); holder.removeAllViews(); web.destroy(); } catch (RuntimeException ignored) {} });
        d.show();
        // Update 71: the same picture is often kept in a larger size under a related address. That one is shown when the website really has it.
        final String agent = web.getSettings().getUserAgentString(); final Handler ui = new Handler(Looper.getMainLooper()); final String[] showing = {url};
        sharp.setOnClickListener(v -> sharpen(a, showing[0], title, agent));
        new Thread(() -> { final String big = largest(url, agent, null); ui.post(() -> { if (!shut[0]) try { showing[0] = big; web.loadUrl(big); } catch (RuntimeException ignored) {} }); }, "gen-picture-size").start();
    }

    private static void askSave(final Activity a, final Host h, final String fileUrl, final String mime, long length, final String agent, final String page) { askSave(a, h, fileUrl, mime, length, agent, page, false); }
    private static void askSave(final Activity a, final Host h, final String fileUrl, final String mime, long length, final String agent, final String page, boolean preview) {
        if (gone(a)) return;
        String name = Uri.parse(fileUrl).getLastPathSegment();
        final String k = mime.startsWith("video/") ? "video" : mime.startsWith("audio/") ? "audio" : mime.startsWith("image/") ? "image" : kind(fileUrl); final String shown = name == null ? PictureSaver.site(fileUrl) : name;
        AlertDialog.Builder ask = DialogStyle.builder(a);
        if (preview && !k.isEmpty()) ask.setNeutralButton(Lang.t("Open first", "Erst ansehen"), (d, w) -> { Runnable save = () -> download(a, h, fileUrl, agent, page); if ("image".equals(k)) picture(a, h, fileUrl, shown, save); else watch(a, h, fileUrl, k, shown, page, save); });
        ask.setTitle(Lang.t("Save this file?", "Diese Datei speichern?"))
            .setMessage((name == null ? fileUrl : name) + (length > 0 ? " · " + PagePictures.size(length) : "") + "\n\n" + Lang.t("It is saved unchanged, sorted by website, on your memory card when one is in the phone.", "Sie wird unverändert gespeichert, nach Website sortiert, auf deiner Speicherkarte, wenn eine im Handy steckt."))
            .setNegativeButton(Lang.t("Cancel", "Abbrechen"), null)
            .setPositiveButton(Lang.t("Save", "Speichern"), (d, w) -> download(a, h, fileUrl, agent, page)).show();
    }

    static final long MAX_DOWNLOAD = 4L * 1024 * 1024 * 1024;
    private static final Map<String, String> LARGEST = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * Update 71: the largest version of a picture. Many websites keep a small copy next to the original (…-300x200.jpg, ?w=640, /thumb/…).
     * The likely address of the original is tried; it is used only when the website answers with a picture that is not smaller. Otherwise the given address stays.
     * Worker thread. Nothing is saved here.
     */
    static String largest(String url, String agent, String page) {
        if (!"image".equals(kind(url)) && ViewerRules.bigger(url).isEmpty()) return url;
        String known = LARGEST.get(url); if (known != null) return known;
        long own = pictureSize(url, agent, page); String best = url;
        for (String guess : ViewerRules.bigger(url)) { if (!allowed(guess)) continue; long size = pictureSize(guess, agent, page); if (size > 0 && size >= own) { best = guess; break; } }
        if (LARGEST.size() > 400) LARGEST.clear(); LARGEST.put(url, best); return best;
    }
    /** The size in bytes when the address answers with a picture; 1 when it is a picture of unknown size; -1 otherwise. */
    private static long pictureSize(String url, String agent, String page) {
        javax.net.ssl.HttpsURLConnection c = null;
        try {
            c = (javax.net.ssl.HttpsURLConnection) new java.net.URL(url).openConnection(); c.setRequestMethod("HEAD"); c.setInstanceFollowRedirects(false); c.setConnectTimeout(6000); c.setReadTimeout(6000);
            if (agent != null) c.setRequestProperty("User-Agent", agent); if (page != null) c.setRequestProperty("Referer", page); c.setRequestProperty("Accept", "image/*");
            String cookies = null; try { cookies = CookieManager.getInstance().getCookie(url); } catch (RuntimeException ignored) {} if (cookies != null) c.setRequestProperty("Cookie", cookies);
            if (c.getResponseCode() != 200) return -1; String type = c.getContentType(); if (type == null || !type.toLowerCase(java.util.Locale.ROOT).startsWith("image/")) return -1;
            long n = c.getContentLengthLong(); return n > 0 ? n : 1;
        } catch (java.io.IOException | RuntimeException e) { return -1; }
        finally { if (c != null) try { c.disconnect(); } catch (RuntimeException ignored) {} }
    }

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
        final AlertDialog dialog = DialogStyle.builder(a).setTitle(Lang.t("Downloading", "Lade herunter")).setView(box).setCancelable(false)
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
                if (total > 0) { WorkService.progress(a.getApplicationContext(), Lang.t("Downloading a file", "Lade eine Datei"), (int) (got * 1000 / total)); bar.setIndeterminate(false); bar.setProgress((int) (got * 1000 / total)); line.setText((got * 100 / total) + " % · " + PagePictures.size(got) + Lang.t(" of ", " von ") + PagePictures.size(total) + " · " + speed); }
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
                String at = largest(fileUrl, agent, page); int hops = 0;      // Update 71: a picture is saved in the largest size the website has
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
                    if (code == 402) problem = Lang.t("The website wants payment for this file (HTTP 402). I do not download it.", "Die Website verlangt Geld für diese Datei (HTTP 402). Ich lade sie nicht.");
                    else if (code == 401 || code == 403) problem = Lang.t("The website wants a sign-in for this file (HTTP ", "Die Website verlangt für diese Datei eine Anmeldung (HTTP ") + code + Lang.t("). Sign in on the website yourself, here in my browser window. I keep your sign-in on this phone, and then the download works.", "). Melde dich auf der Website selbst an, hier in meinem Browserfenster. Ich behalte deine Anmeldung auf diesem Handy, dann klappt der Download.");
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
                finished.set(true); bar.setIndeterminate(false); WorkService.progress(a.getApplicationContext(), "", -1);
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
    static void watch(final Activity a, final Host h, final String url, String kind, String title, String page, Runnable download) { watch(a, h, url, kind, title, page, download, null, null); }
    static void watch(final Activity a, final Host h, final String url, String kind, String title, String page, Runnable download, Runnable listen, Runnable saveSound) {
        if (!allowed(url) || a.isFinishing()) return;
        LinearLayout root = new LinearLayout(a); root.setOrientation(LinearLayout.VERTICAL); root.setBackgroundColor(Color.BLACK);
        final LinearLayout top = new LinearLayout(a); top.setOrientation(LinearLayout.HORIZONTAL); top.setGravity(Gravity.CENTER_VERTICAL);
        TextView close = chip(a, h, "✕", Color.WHITE);
        TextView name = new TextView(a); name.setText(title == null ? "" : title); name.setTextSize(14); name.setTextColor(Color.WHITE); name.setSingleLine(true); name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        top.addView(close); top.addView(name, new LinearLayout.LayoutParams(0, -2, 1f)); if (download != null) { top.addView(arrow(a, h, Color.WHITE, download)); top.addView(more(a, h, Color.WHITE, download, listen, saveSound)); } root.addView(top);
        volumeHint(a, h, root);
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
    static void play(Activity a, Host h, Uri uri, String kindOrMime, String title, Map<String, String> headers, Runnable download) { play(a, h, uri, kindOrMime, title, headers, download, null); }

    /** @param closed Update 78: runs when the player is closed (her own videos are decrypted only for as long as they play). */
    static void play(final Activity a, final Host h, final Uri uri, String kindOrMime, String title, final Map<String, String> headers, final Runnable download, final Runnable closed) {
        if (uri == null || a.isFinishing()) { if (closed != null) closed.run(); return; }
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
            volumeHint(a, h, root);
            final Dialog d = fullScreen(a, root, Color.BLACK);
            if (d.getWindow() != null) d.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            close.setOnClickListener(v -> d.dismiss());
            // Update 78: Android takes the picture area away while Gen is in the background and gives a fresh one afterwards. The video then goes on where it was, and stays paused when it was paused.
            final int[] kept = {0}; final boolean[] plays = {true};
            view.getHolder().addCallback(new android.view.SurfaceHolder.Callback() {
                @Override public void surfaceCreated(android.view.SurfaceHolder s) {} @Override public void surfaceChanged(android.view.SurfaceHolder s, int f, int w, int t) {}
                @Override public void surfaceDestroyed(android.view.SurfaceHolder s) { ready[0] = false; }
            });
            final Runnable[] keep = new Runnable[1]; keep[0] = () -> { if (keep[0] == null) return; if (ready[0]) { kept[0] = Math.max(0, view.getCurrentPosition()); plays[0] = view.isPlaying(); } ticks.postDelayed(keep[0], 200); };
            view.setOnPreparedListener(mp -> {
                ready[0] = true; note.setVisibility(View.GONE);
                if (kept[0] > 0 && kept[0] < view.getDuration() - 500) view.seekTo(kept[0]);
                if (plays[0]) view.start();
            });
            view.setOnErrorListener((mp, what, extra) -> { note.setVisibility(View.VISIBLE); note.setTextColor(Face.COLOR[Face.SAD]); note.setText(Lang.t("This video cannot be played here.", "Dieses Video lässt sich hier nicht abspielen.")); return true; });
            d.setOnDismissListener(x -> { OPEN.remove(d); tick[0] = null; keep[0] = null; ticks.removeCallbacksAndMessages(null); try { view.stopPlayback(); } catch (RuntimeException ignored) {} if (closed != null) closed.run(); });
            d.show();
            if (headers != null) view.setVideoURI(uri, headers); else view.setVideoURI(uri);
            ticks.post(tick[0]); ticks.post(keep[0]);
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
        volumeHint(a, h, root);
        try { player.setAudioAttributes(new android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_MEDIA).setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC).build()); } catch (RuntimeException ignored) {}
        final Dialog d = new Dialog(a, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar);
        d.setVolumeControlStream(android.media.AudioManager.STREAM_MUSIC);
        d.setContentView(root);
        if (d.getWindow() != null) { d.getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT); d.getWindow().setGravity(Gravity.BOTTOM); d.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(h.surface())); }
        OPEN.add(d); Origin.page(d);
        close.setOnClickListener(v -> d.dismiss());
        player.setOnPreparedListener(mp -> { ready[0] = true; note.setVisibility(View.GONE); mp.start(); });
        player.setOnErrorListener((mp, what, extra) -> { ready[0] = false; note.setVisibility(View.VISIBLE); note.setTextColor(Face.COLOR[Face.SAD]); note.setText(Lang.t("This sound cannot be played here.", "Dieser Ton lässt sich hier nicht abspielen.")); return true; });
        d.setOnDismissListener(x -> { OPEN.remove(d); tick[0] = null; ready[0] = false; ticks.removeCallbacksAndMessages(null); try { player.release(); } catch (RuntimeException ignored) {} if (closed != null) closed.run(); });
        d.show();
        try { if (headers != null) player.setDataSource(a, uri, headers); else player.setDataSource(a, uri); player.prepareAsync(); }
        catch (Exception e) { note.setTextColor(Face.COLOR[Face.SAD]); note.setText(Lang.t("This sound cannot be played here.", "Dieser Ton lässt sich hier nicht abspielen.")); }
        ticks.post(tick[0]);
    }
}
