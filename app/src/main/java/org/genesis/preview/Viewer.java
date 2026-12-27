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
        /**
         * Update 78: something she did in a web window has ended and nothing else reports it: a download or a sound without a file, a visit that only looked for a picture.
         * {@link Viewer#working()} is already up to date then. User-interface thread.
         */
        default void idle() {}
    }
    /** Small pictures of the files that are listed at the moment, by address; they also fill the time until the large ones are there. */
    private static final Map<String, android.graphics.Bitmap> SMALL = recent(90);
    /** Keeps what was used last and forgets the rest. */
    private static <T> Map<String, T> recent(final int most) { return java.util.Collections.synchronizedMap(new java.util.LinkedHashMap<String, T>(32, 0.75f, true) { @Override protected boolean removeEldestEntry(Map.Entry<String, T> e) { return size() > most; } }); }
    private static Motion.Look look(Host h) { return Motion.Look.of(Color.luminance(h.background()) > 0.5f); }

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
    /** Update 78: goes up when everything is closed at once. Android tells a window later that it was closed; what it then wanted to open must not come up over the lock. */
    private static int era;
    static void closeAll() { era++; whenEmpty = null; whenHome = null; closing = true; try { for (Dialog d : new ArrayList<>(OPEN)) try { d.dismiss(); } catch (RuntimeException ignored) {} OPEN.clear(); WORK.clear(); } finally { closing = false; } }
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
    /** Update 78: she is really working in one of her windows: visiting pages (research, collecting pictures), a download, a sound being saved. A page, a list, a picture or a player that is only open does not count. User-interface thread. */
    static boolean working() { return !WORK.isEmpty(); }
    private static final java.util.Set<Object> WORK = new java.util.HashSet<>();
    /** Update 78: the phone's file picker is open for a website that asked for a file (for five minutes at most). */
    static boolean picking() { return WebUpload.picking(); }
    /** Update 58: another full-screen window of hers (the chess board) counts as open too, so nothing starts on top of it. */
    static void track(Dialog d, boolean open) { if (open) OPEN.add(d); else OPEN.remove(d); }

    /** Update 78: a small window over one of hers. It counts as one of them, so locking the app closes it, too, and nothing stays above the lock. */
    private static AlertDialog above(final AlertDialog d) { track(d, true); d.setOnDismissListener(x -> track(d, false)); return d; }
    /** A small menu that grows out of a key. */
    private static void menu(Activity a, View beside, CharSequence[] names, final Runnable[] acts) {
        if (gone(a)) return; Origin.from(beside);
        AlertDialog m = DialogStyle.builder(a).setItems(names, (d, i) -> { if (i >= 0 && i < acts.length && acts[i] != null) acts[i].run(); }).create(); m.setCanceledOnTouchOutside(true); above(m).show();
    }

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
        if (v.getText().length() > 0) { v.setTypeface(android.graphics.Typeface.DEFAULT_BOLD); android.graphics.drawable.GradientDrawable field = new android.graphics.drawable.GradientDrawable(); field.setCornerRadius(h.dp(22)); field.setColor((color & 0x00FFFFFF) | 0x1F000000); field.setStroke(Math.max(1, h.dp(1)), (color & 0x00FFFFFF) | 0x33000000); v.setBackground(new android.graphics.drawable.InsetDrawable(field, h.dp(4), h.dp(7), h.dp(4), h.dp(7))); v.setPadding(h.dp(15), 0, h.dp(15), 0); }      // after the field, because the field brings its own edge and takes the place of what was set before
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
            final TextView hint = new Icons.Label(a); hint.setText(Lang.t("🔇  The phone's media volume is at zero, so you hear nothing. Tap here to turn it up.", "🔇  Die Medienlautstärke des Handys steht auf null, deshalb hörst du nichts. Tippe hier, um sie hochzudrehen."));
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
        // Update 78: like in a browser: the address with a field for a new one or for words to search, and "Reload" (which is "Stop" while a page loads).
        final Motion.Look look = look(h); final TextView where = new TextView(a); where.setTextSize(13); where.setTextColor(h.secondary()); where.setSingleLine(true); where.setEllipsize(TextUtils.TruncateAt.END); where.setPadding(h.dp(4), 0, h.dp(4), 0);
        final TextView files = chip(a, h, Lang.t("📁 Files", "📁 Dateien"), h.text());
        final TextView read = chip(a, h, Lang.t("📖 Read page", "📖 Seite lesen"), h.accent());
        files.setTextSize(16); read.setTextSize(16); files.setMinHeight(h.dp(56)); read.setMinHeight(h.dp(56)); close.setMinHeight(h.dp(56)); close.setMinWidth(h.dp(56)); close.setTextSize(18);
        bar.addView(close); bar.addView(new View(a), new LinearLayout.LayoutParams(0, 1, 1f)); bar.addView(files); bar.addView(read);
        // Update 51: the phone's own top bar is hidden, so these buttons are the top of the screen and easy to reach.
        root.addView(bar, new LinearLayout.LayoutParams(-1, -2));
        final FrameLayout address = new FrameLayout(a); address.setBackgroundColor(h.surface()); address.setPadding(h.dp(8), 0, h.dp(4), h.dp(4)); final LinearLayout line = new LinearLayout(a); line.setGravity(Gravity.CENTER_VERTICAL);
        final TextView reload = chip(a, h, Lang.t("Reload", "Neu laden"), h.accent()); reload.setTextSize(14); int wide = 0; for (String t : new String[]{Lang.t("Reload", "Neu laden"), Lang.t("Stop", "Stopp")}) wide = Math.max(wide, (int) Math.ceil(reload.getPaint().measureText(t))); reload.setMinWidth(wide + h.dp(36));
        where.setMinHeight(h.dp(46)); where.setGravity(Gravity.CENTER_VERTICAL); where.setContentDescription(Lang.t("Address", "Adresse")); LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(0, -2, 1f); wp.leftMargin = h.dp(50); line.addView(where, wp); line.addView(reload); address.addView(line, new FrameLayout.LayoutParams(-1, -2));
        final SearchExpand field = new SearchExpand(a, look, Lang.t("Address or words to search", "Adresse oder Suchwörter"), Gravity.START, q -> {}).over(line); address.addView(field, new FrameLayout.LayoutParams(-1, h.dp(46), Gravity.TOP));
        field.field.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI); field.field.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_GO | android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        root.addView(address, new LinearLayout.LayoutParams(-1, -2));
        final LoadLine progress = new LoadLine(a, h.accent(), 0);
        root.addView(progress, new LinearLayout.LayoutParams(-1, h.dp(3)));
        final FrameLayout holder = new FrameLayout(a);
        root.addView(holder, new LinearLayout.LayoutParams(-1, 0, 1f));
        final WebView web = new WebView(a);
        holder.addView(web, new FrameLayout.LayoutParams(-1, -1));
        // Until the first page shows something, its place shows the shape of a page instead of an empty area.
        final LoadCover cover = new LoadCover(a, look, h.background(), LoadCover.PAGE, null); holder.addView(cover, new FrameLayout.LayoutParams(-1, -1));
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
                // Only HTTPS pages. Update 78: a plain http link is opened as https; for a link into another app she says why nothing happens.
                String link = String.valueOf(request.getUrl()); if (allowed(link)) return false; if (!request.isForMainFrame()) return true;
                String safe = ViewerRules.secure(link); if (safe != null) view.loadUrl(safe); else refuse(a, link); return true;
            }
            @Override public void onPageStarted(WebView view, String target, android.graphics.Bitmap icon) { loaded[0] = false; read.setAlpha(0.4f); files.setAlpha(0.4f); where.setText(address(target, h)); reload.setText(Lang.t("Stop", "Stopp")); progress.begin(); cover.leave(); }
            @Override public void onPageCommitVisible(WebView view, String target) { cover.ready(); }
            @Override public void onPageFinished(WebView view, String target) { loaded[0] = true; read.setAlpha(1f); files.setAlpha(1f); where.setText(address(target, h)); reload.setText(Lang.t("Reload", "Neu laden")); progress.to(1f); cover.ready();
                if (!listed[0]) { listed[0] = true; view.postDelayed(() -> { if (!gone(a) && loaded[0] && view.isAttachedToWindow()) files.performClick(); }, 2500); } }
            @Override public void onReceivedError(WebView view, WebResourceRequest request, android.webkit.WebResourceError error) { if (request.isForMainFrame()) cover.failed(trouble(error.getErrorCode()), () -> { String u = view.getUrl(); if (u != null && allowed(u)) view.reload(); else view.loadUrl(String.valueOf(request.getUrl())); }); }
        });
        final WebChromeClient chrome = new WebChromeClient() {
            @Override public void onProgressChanged(WebView view, int value) { progress.to(value / 100f); }
            @Override public boolean onShowFileChooser(WebView view, android.webkit.ValueCallback<Uri[]> then, FileChooserParams wants) {
                // Update 78: a page's "Choose file". The phone's picker opens; only what the owner picks there goes to the page.
                if (!WebUpload.ask(a, then, wants.getAcceptTypes(), wants.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE)) say(a, Lang.t("The phone's file picker did not open.", "Die Dateiauswahl des Handys ließ sich nicht öffnen.")); return true;
            }
            @Override public void onShowCustomView(View view, CustomViewCallback callback) {
                // Full-screen video of the page.
                if (custom[0] != null) { callback.onCustomViewHidden(); return; }
                custom[0] = view; customBack[0] = callback; holder.addView(view, new FrameLayout.LayoutParams(-1, -1)); web.setVisibility(View.GONE); bar.setVisibility(View.GONE); address.setVisibility(View.GONE);
            }
            @Override public void onHideCustomView() {
                if (custom[0] == null) return;
                holder.removeView(custom[0]); custom[0] = null; web.setVisibility(View.VISIBLE); bar.setVisibility(View.VISIBLE); address.setVisibility(View.VISIBLE);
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
            if (!dialog.isShowing() || !allowed(fileUrl)) return;      // Update 78: what a page still says after its window was closed counts no more (also below)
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
                try { web.evaluateJavascript(script(a, "best", shown), value -> { if (!dialog.isShowing()) return; String best = shown; try { best = object(value).optString("u", shown); } catch (Exception ignored) {} askSave(a, h, allowed(best) ? best : shown, "image/*", -1, agent, page); }); }
                catch (Exception e) { askSave(a, h, shown, "image/*", -1, agent, page); }
                return true;
            }
            return false;
        });
        close.setOnClickListener(v -> dialog.dismiss());
        reload.setOnClickListener(v -> { if (loaded[0]) web.reload(); else { web.stopLoading(); progress.to(1f); loaded[0] = true; read.setAlpha(1f); files.setAlpha(1f); reload.setText(Lang.t("Reload", "Neu laden")); cover.ready(); } });
        where.setOnClickListener(v -> { field.open(true); field.field.setText(web.getUrl() == null ? "" : web.getUrl()); field.field.selectAll(); });
        field.field.setOnEditorActionListener((v, act, e) -> {
            if (e != null && e.getAction() != KeyEvent.ACTION_DOWN) return true;
            String to = ViewerRules.typed(field.query()); if (!to.isEmpty() && !allowed(to)) { refuse(a, to); return true; }
            field.open(false); if (!to.isEmpty()) web.loadUrl(to); return true;
        });
        read.setOnClickListener(v -> {
            if (!loaded[0]) return;
            final String page = web.getUrl();
            web.evaluateJavascript(READ_JS, value -> {
                if (!dialog.isShowing()) return;
                try { JSONObject o = object(value); dialog.dismiss(); h.read(o.optString("title"), page, o.optString("text"), o.optBoolean("signIn")); }
                catch (Exception e) { say(a, Lang.t("This page could not be read.", "Diese Seite ließ sich nicht lesen.")); }
            });
        });
        files.setOnClickListener(v -> {
            if (!loaded[0]) return;
            final String page = web.getUrl();
            try { web.evaluateJavascript(script(a, "files", ""), value -> {
                if (!dialog.isShowing()) return;
                try { showFiles(a, h, array(value), agent, page); }
                catch (Exception e) { say(a, Lang.t("No files found on this page.", "Keine Dateien auf dieser Seite gefunden.")); }
            }); } catch (Exception e) { say(a, Lang.t("No files found on this page.", "Keine Dateien auf dieser Seite gefunden.")); }
        });
        dialog.setOnKeyListener((d, code, event) -> {
            if (code != KeyEvent.KEYCODE_BACK || event.getAction() != KeyEvent.ACTION_UP) return false;
            if (custom[0] != null) { chrome.onHideCustomView(); return true; }
            if (field.isOpen()) { field.open(false); return true; }
            if (web.canGoBack()) { web.goBack(); return true; }
            return false;
        });
        dialog.setOnDismissListener(d -> {
            try { CookieManager.getInstance().flush(); } catch (RuntimeException ignored) {}
            WebUpload.answer(null); OPEN.remove(dialog);
            try { web.stopLoading(); web.loadUrl("about:blank"); holder.removeAllViews(); web.destroy(); } catch (RuntimeException ignored) {}
        });
        dialog.show();
        web.loadUrl(url);
    }

    /** The address of a page: the website itself in clear letters, the rest behind it softer. */
    private static CharSequence address(String url, Host h) {
        String t = url == null || url.startsWith("about:") ? "" : url.replaceFirst("^https://", ""); int cut = t.indexOf('/'); android.text.SpannableString s = new android.text.SpannableString(t);
        s.setSpan(new android.text.style.ForegroundColorSpan(h.text()), 0, cut < 0 ? t.length() : cut, 0); return s;
    }
    /** Why a link was not opened, in plain words. */
    private static void refuse(Activity a, String link) {
        char why = ViewerRules.refused(link);
        if (why == 'a') say(a, Lang.t("This link leads into another app. I stay here in the browser view.", "Dieser Link führt in eine andere App. Ich bleibe hier in der Browseransicht."));
        else if (why == 'n') say(a, Lang.t("This address lies in your home network. I do not open such addresses.", "Diese Adresse liegt in deinem Heimnetz. Solche Adressen öffne ich nicht."));
    }
    /** What went wrong with a page, in plain words. */
    private static String trouble(int code) {
        if (code == WebViewClient.ERROR_HOST_LOOKUP || code == WebViewClient.ERROR_CONNECT) return Lang.t("I cannot reach the website. Is the phone online, and is the address right?", "Ich erreiche die Website nicht. Ist das Handy online und die Adresse richtig?");
        if (code == WebViewClient.ERROR_TIMEOUT) return Lang.t("The website did not answer in time.", "Die Website hat nicht rechtzeitig geantwortet.");
        if (code == WebViewClient.ERROR_FAILED_SSL_HANDSHAKE) return Lang.t("The secure connection to the website failed.", "Die sichere Verbindung zur Website ist gescheitert.");
        return Lang.t("This page did not load.", "Diese Seite hat nicht geladen.");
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
        final Dialog dialog; WebView web; final FrameLayout holder; final Activity activity; final Host host; final String agent; final LinearLayout steps; final TextView now; final android.widget.ScrollView stepScroll; final LoadLine far; private final Motion.Look look; private SkeletonFrame wait;
        final Handler ui = new Handler(Looper.getMainLooper());
        boolean closed, finished; int token; Runnable pageFinished, pageFailed; Runnable onStopped; String lastHref = "", currentUrl = "", prevUrl = "";

        Visitor(Activity a, Host h, String heading) {
            LinearLayout root = new LinearLayout(a); root.setOrientation(LinearLayout.VERTICAL); root.setBackgroundColor(h.background());
            LinearLayout bar = new LinearLayout(a); bar.setOrientation(LinearLayout.HORIZONTAL); bar.setGravity(Gravity.CENTER_VERTICAL); bar.setBackgroundColor(h.surface());
            look = look(h); LinearLayout head = new LinearLayout(a); head.setOrientation(LinearLayout.VERTICAL); head.setPadding(h.dp(16), h.dp(8), h.dp(8), h.dp(8));
            TextView title = new TextView(a); title.setText(heading); title.setTextSize(16); title.setTextColor(h.text()); title.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)); title.setSingleLine(true); title.setEllipsize(TextUtils.TruncateAt.END); head.addView(title);
            now = new TextView(a); now.setTextSize(12); now.setTextColor(h.secondary()); now.setSingleLine(true); now.setEllipsize(TextUtils.TruncateAt.MIDDLE); now.setPadding(0, h.dp(2), 0, 0); head.addView(now);
            TextView stop = chip(a, h, Lang.t("Stop", "Stoppen"), look.light ? 0xFF9A4B00 : Face.COLOR[Face.SAD]);
            bar.addView(head, new LinearLayout.LayoutParams(0, -2, 1f)); bar.addView(stop); root.addView(bar);
            far = new LoadLine(a, h.accent(), look.raised); far.setVisibility(View.GONE); root.addView(far, new LinearLayout.LayoutParams(-1, h.dp(3)));
            // Update 78: what she has read stands there as cards; the page she is reading shows its shape until its card uncovers.
            steps = new LinearLayout(a); steps.setOrientation(LinearLayout.VERTICAL); steps.setPadding(h.dp(12), h.dp(8), h.dp(12), h.dp(8));
            stepScroll = new android.widget.ScrollView(a); stepScroll.addView(steps); root.addView(stepScroll, new LinearLayout.LayoutParams(-1, 0, 2f));
            activity = a; host = h; String ua = ""; try { ua = WebSettings.getDefaultUserAgent(a); } catch (RuntimeException ignored) {} agent = ua;
            holder = new FrameLayout(a); holder.setVisibility(View.GONE); root.addView(holder, new LinearLayout.LayoutParams(-1, 0, 3f)); WORK.add(this);
            dialog = fullScreen(a, root, h.background());
            if (dialog.getWindow() != null) dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            stop.setOnClickListener(v -> dialog.dismiss());
            dialog.setOnDismissListener(d -> {
                OPEN.remove(dialog); WORK.remove(this); boolean stopped = !finished; closed = true; ui.removeCallbacksAndMessages(null);
                try { if (web != null) { web.stopLoading(); web.loadUrl("about:blank"); holder.removeAllViews(); web.destroy(); web = null; } } catch (RuntimeException ignored) {}
                if (stopped && onStopped != null) onStopped.run();
            });
            dialog.show();
        }
        /** Android reports a closed window a moment later. An answer that comes in between must not open anything: the app may be locked already. */
        private boolean over() { return closed || !dialog.isShowing(); }
        /** Update 75: the browser engine is only started when a page really needs it; most pages are read as text only. */
        void ensureWeb() {
            if (web != null || over()) return; final Activity a = activity; host.heavy(); web = new WebView(a);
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
                holder.addView(web, new FrameLayout.LayoutParams(-1, -1)); if (!Motion.off(a) && holder.getParent() instanceof ViewGroup) try { android.transition.TransitionManager.beginDelayedTransition((ViewGroup) holder.getParent(), new android.transition.AutoTransition().setDuration(220).setOrdering(android.transition.TransitionSet.ORDERING_TOGETHER)); } catch (RuntimeException ignored) {}
                holder.setVisibility(View.VISIBLE);
        }
        /** Update 75: light reading. Fetches the page's HTML once, off the screen thread, lets "take" get out of {address, html} what is needed there too, and hands that back; null: no text page, an error, or a page that wants a real browser. */
        void light(final String url, final Take take, final android.webkit.ValueCallback<String> then) {
            if (over()) return; final int mine = ++token; now.setText(url.replaceFirst("^https://", ""));
            new Thread(() -> { String got = null; try { got = take.of(lightFetch(url, agent)); } catch (Exception | OutOfMemoryError ignored) {} final String page = got; ui.post(() -> { if (over() || mine != token) return; then.onReceiveValue(page); }); }, "genesis-light-read").start();
        }
        /** A line of its own: what she looks for now, or a page that gave nothing. */
        void line(String mark, String text) {
            boolean nothing = "✗".equals(mark); TextView t = new Icons.Label(activity); t.setText(mark + "  " + text); t.setTextSize(nothing ? 12.5f : 14); t.setTextColor(nothing ? host.secondary() : host.text()); t.setLineSpacing(host.dp(2), 1f); t.setPadding(host.dp(6), host.dp(nothing ? 2 : 10), host.dp(6), host.dp(nothing ? 8 : 8));
            steps.addView(t, wait == null ? steps.getChildCount() : steps.indexOfChild(wait)); waits();
        }
        /** A page she has read: the shape at the end of the list becomes its card. */
        void card(String title, String under) {
            LinearLayout place = new LinearLayout(activity); place.setPadding(0, 0, 0, host.dp(8)); LinearLayout row = new LinearLayout(activity); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(host.dp(14), 0, host.dp(14), 0);
            android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(); g.setColor(look.surface); g.setCornerRadius(host.dp(16)); row.setBackground(g);
            TextView sign = new TextView(activity); String from = under.replaceFirst("^www\\.", ""); sign.setText(from.isEmpty() ? "·" : from.substring(0, from.offsetByCodePoints(0, 1)).toUpperCase(java.util.Locale.ROOT)); sign.setTextSize(17); sign.setTypeface(android.graphics.Typeface.DEFAULT_BOLD); sign.setTextColor(look.accent); sign.setGravity(Gravity.CENTER);
            g = new android.graphics.drawable.GradientDrawable(); g.setColor(look.raised); g.setCornerRadius(host.dp(10)); sign.setBackground(g); row.addView(sign, new LinearLayout.LayoutParams(host.dp(40), host.dp(40)));
            LinearLayout words = new LinearLayout(activity); words.setOrientation(LinearLayout.VERTICAL); words.setPadding(host.dp(12), 0, 0, 0); row.addView(words, new LinearLayout.LayoutParams(0, -2, 1f));
            for (int i = 0; i < 2; i++) { TextView t = new TextView(activity); t.setText(i == 0 ? title : under); t.setTextSize(i == 0 ? 15 : 12.5f); t.setTextColor(i == 0 ? host.text() : host.secondary()); t.setSingleLine(true); t.setEllipsize(TextUtils.TruncateAt.END); if (i == 0) t.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)); words.addView(t); }
            place.addView(row, new LinearLayout.LayoutParams(-1, host.dp(68))); SkeletonFrame into = wait; wait = null; if (into != null) into.show(place); else steps.addView(place, new LinearLayout.LayoutParams(-1, -2)); waits();
        }
        /** Something is always being read until the window closes. */
        private void waits() {
            if (wait == null && !closed && !finished) { wait = new SkeletonFrame(activity, look, SkeletonFrame.LIST, 1); steps.addView(wait, new LinearLayout.LayoutParams(-1, -2)); }
            stepScroll.post(() -> stepScroll.fullScroll(View.FOCUS_DOWN));
        }
        /** How many of a known number are done. */
        void part(int done, int total) { far.setVisibility(View.VISIBLE); if (far.shown() == 0f && done == 0) far.begin(); else far.to(done / (float) Math.max(1, total)); }
        /** Android reports a closed window a moment later; what comes next must already see that she is not working any more. */
        void finish() { finished = true; WORK.remove(this); if (!closed) dialog.dismiss(); }
        /** Loads one page, lets it settle, runs the script; `then` gets the script's value, or null when the page did not load in time. */
        void visit(final String url, final String js, final int settle, final android.webkit.ValueCallback<String> then) {
            if (over()) return; ensureWeb(); if (web == null) { then.onReceiveValue(null); return; }
            waits();
            final int mine = ++token; final boolean[] done = {false}; final Runnable[] eval = new Runnable[1];
            now.setText(url.replaceFirst("^https://", ""));
            final Runnable fail = () -> { if (over() || mine != token || done[0]) return; done[0] = true; pageFinished = null; pageFailed = null; try { web.stopLoading(); } catch (RuntimeException ignored) {} then.onReceiveValue(null); };
            eval[0] = () -> {
                if (over() || mine != token || done[0]) return; done[0] = true; ui.removeCallbacks(eval[0]); pageFinished = null; pageFailed = null; try { web.stopLoading(); } catch (RuntimeException ignored) {}
                // The page reports its own address too: a visit that never left the previous page (a blocked or failed load) is not read as the new one.
                String body = js.trim(); while (body.endsWith(";")) body = body.substring(0, body.length() - 1).trim();
                final boolean[] answered = {false};
                // A page that hangs in its own script never answers; after six seconds the visit counts as not read.
                ui.postDelayed(() -> { if (over() || mine != token || answered[0]) return; answered[0] = true; then.onReceiveValue(null); }, 6000);
                web.evaluateJavascript("(function(){var v=null;try{v=" + body + ";}catch(e){}return JSON.stringify({h:location.href,v:v});})()", value -> {
                    if (over() || mine != token || answered[0]) return; answered[0] = true;
                    String result = null;
                    try { JSONObject o = object(value); String here = o.optString("h"); if (allowed(here)) { boolean fresh = !here.equals(lastHref); lastHref = here; if (fresh && !o.isNull("v")) result = o.getString("v"); } } catch (Exception ignored) {}
                    then.onReceiveValue(result);
                });
            };
            pageFinished = () -> { if (over() || mine != token || done[0]) return; ui.removeCallbacks(eval[0]); ui.postDelayed(eval[0], settle); };
            pageFailed = () -> { ui.removeCallbacks(eval[0]); ui.post(fail); };
            if (!allowed(url) || url.equals(lastHref)) { ui.post(fail); return; }
            prevUrl = currentUrl; currentUrl = url;
            ui.postDelayed(eval[0], 15000);
            web.loadUrl(url);
        }
    }

    /** What is taken out of a page's HTML beside the screen thread. */
    private interface Take { String of(String[] page) throws Exception; }
    /** The result links of a search page as the reading script would name them, or null when there are none. */
    private static String links(String[] got, String search) throws Exception {
        if (got == null) return null; JSONArray list = new JSONArray(); for (String[] r : LightRead.results(got[1], search)) list.put(new JSONObject().put("u", r[0]).put("t", r[1])); return list.length() > 0 ? list.toString() : null;
    }

    // ---- Update 41: "My files" — what she saved on this phone, to open, share or delete ----

    /** A message to the owner: inside the window he is looking at, where it can be read to its end; without one as a toast. */
    private static void say(Activity a, String message) {
        DiagLog.add("files", message); Dialog on = null; for (Dialog d : OPEN) if (d.isShowing()) on = d;
        try { if (on == null || on instanceof AlertDialog || !WebNote.show(on, message)) android.widget.Toast.makeText(a, message, android.widget.Toast.LENGTH_LONG).show(); } catch (RuntimeException ignored) {}
    }
    private static String size(long bytes) { return bytes >= 1048576 ? String.format(java.util.Locale.US, "%.1f MB", bytes / 1048576.0) : Math.max(1, bytes / 1024) + " KB"; }

    /** A file on the phone. */
    private static final class Kept { Uri uri; String name, mime, place; long size, added, ms; }
    /** The files of one kind she has saved, newest first, over all storage places. Worker thread. kind 3: documents (Android 10 and newer). */
    private static List<Object> saved(Activity a, int kind) {
        List<Kept> out = new ArrayList<>(); if (kind == 3 && Build.VERSION.SDK_INT < 29) return new ArrayList<>();
        java.util.Collection<String> volumes = Build.VERSION.SDK_INT >= 29 ? android.provider.MediaStore.getExternalVolumeNames(a) : java.util.Collections.singletonList("external");
        for (String volume : volumes) {
            Uri base = kind == 0 ? android.provider.MediaStore.Video.Media.getContentUri(volume) : kind == 1 ? android.provider.MediaStore.Images.Media.getContentUri(volume) : kind == 2 ? android.provider.MediaStore.Audio.Media.getContentUri(volume) : android.provider.MediaStore.Downloads.getContentUri(volume);
            String where = Build.VERSION.SDK_INT >= 29 ? "relative_path" : "_data"; boolean timed = kind == 0 || kind == 2;
            try (android.database.Cursor c = a.getContentResolver().query(base, timed ? new String[]{"_id", "_display_name", "_size", "mime_type", where, "date_added", "duration"} : new String[]{"_id", "_display_name", "_size", "mime_type", where, "date_added"}, where + " LIKE ?", new String[]{"%GENESIS/%"}, "date_added DESC")) {
                while (c != null && c.moveToNext() && out.size() < 10000) {
                    String place = String.valueOf(c.getString(4)); if (Build.VERSION.SDK_INT < 29) { int i = place.indexOf("GENESIS/"), e = place.lastIndexOf('/'); place = i >= 0 && e > i ? place.substring(i, e) : "GENESIS"; }
                    Kept k = new Kept(); k.uri = android.content.ContentUris.withAppendedId(base, c.getLong(0)); k.name = String.valueOf(c.getString(1)); k.size = c.getLong(2); k.mime = String.valueOf(c.getString(3)); k.place = place.replaceAll("/$", ""); k.added = c.getLong(5); k.ms = timed ? c.getLong(6) : 0; out.add(k);
                }
            } catch (RuntimeException ignored) {}
        }
        if (volumes.size() > 1) java.util.Collections.sort(out, (l, r) -> Long.compare(r.added, l.added)); return new ArrayList<Object>(out);
    }
    /** The small picture of a saved picture or video, made by Android. Worker thread. */
    @SuppressWarnings("deprecation")
    private static android.graphics.Bitmap small(Activity a, Kept k, int px) throws Exception {
        android.content.ContentResolver r = a.getContentResolver(); if (Build.VERSION.SDK_INT >= 29) return r.loadThumbnail(k.uri, new android.util.Size(px, px), null);
        long id = android.content.ContentUris.parseId(k.uri); return k.mime.startsWith("video/") ? android.provider.MediaStore.Video.Thumbnails.getThumbnail(r, id, android.provider.MediaStore.Video.Thumbnails.MINI_KIND, null) : android.provider.MediaStore.Images.Thumbnails.getThumbnail(r, id, android.provider.MediaStore.Images.Thumbnails.MINI_KIND, null);
    }

    static void myFiles(final Activity a, final Host h) {
        if (a.isFinishing()) return;
        final Handler ui = new Handler(Looper.getMainLooper()); final java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(2); final Map<String, android.graphics.Bitmap> thumbs = recent(150);
        final List<List<Object>> lists = new ArrayList<>(); final FileList[] files = new FileList[1]; final TextView close = chip(a, h, "✕", h.text());
        final String nothing = Lang.t("Nothing saved here yet. Files you download in my browser view appear here.", "Hier ist noch nichts gespeichert. Dateien, die du in meiner Browseransicht herunterlädst, erscheinen hier.");
        final FileList.Rows rows = (kind, item, place, away) -> {
            final Kept f = (Kept) item; FileList.Line row = new FileList.Line(a, h, f.name, size(f.size) + (f.ms > 0 ? " · " + clock((int) f.ms) : "") + " · " + f.place);
            if (kind <= 1) {
                final String key = String.valueOf(f.uri); android.graphics.Bitmap have = thumbs.get(key); final android.widget.ImageView small = row.picture(have == null, kind == 0); if (kind == 0) row.sign("▶", 16, Color.WHITE, 0);
                if (have != null) small.setImageBitmap(have);
                else try { pool.execute(() -> {
                    if (away.get()) return; android.graphics.Bitmap b = null; try { b = small(a, f, h.dp(FileList.SIZE)); } catch (Exception | OutOfMemoryError ignored) {}
                    if (b != null) thumbs.put(key, b); final android.graphics.Bitmap got = b; ui.post(() -> { if (away.get()) return; if (got != null) Shimmer.show(small, got); else small.setImageDrawable(null); });
                }); } catch (RuntimeException ignored) {}
            } else if (kind == 2) row.sign("♪", 20, h.background(), h.accent());
            else { int dot = f.name.lastIndexOf('.'); String end = dot < 0 ? "" : f.name.substring(dot + 1).toUpperCase(java.util.Locale.ROOT); row.sign(end.isEmpty() || end.length() > 5 ? "…" : end, end.length() > 3 ? 12 : 14, h.text(), look(h).raised).setTypeface(android.graphics.Typeface.DEFAULT_BOLD); }
            final Runnable open = () -> { android.graphics.Bitmap b = thumbs.get(String.valueOf(f.uri)); if (b != null) SMALL.put(String.valueOf(f.uri), b); openSaved(a, h, f.uri, kind == 1 ? "image/*" : f.mime, f.name); };
            TextView dots = chip(a, h, "⋮", h.text()); dots.setTextSize(20); dots.setContentDescription(Lang.t("More for ", "Mehr zu ") + f.name);
            dots.setOnClickListener(v -> {
                final Runnable share = () -> {
                        try { a.startActivity(android.content.Intent.createChooser(new android.content.Intent(android.content.Intent.ACTION_SEND).setType(f.mime).putExtra(android.content.Intent.EXTRA_STREAM, f.uri).addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION), Lang.t("Share file", "Datei teilen"))); }
                        catch (RuntimeException e) { say(a, Lang.t("No app can take this file.", "Keine App kann diese Datei annehmen.")); }
                }, delete = () -> above(DialogStyle.builder(a).unsure().setTitle(Lang.t("Delete this file?", "Diese Datei löschen?")).setMessage(f.name + "\n\n" + Lang.t("It is removed from the phone. This cannot be undone.", "Sie wird vom Handy entfernt. Das lässt sich nicht rückgängig machen."))
                        .setNegativeButton(Lang.t("Cancel", "Abbrechen"), null).setPositiveButton(Lang.t("Delete", "Löschen"), (d, w) -> {
                            boolean gone = false; try { gone = a.getContentResolver().delete(f.uri, null, null) > 0; } catch (RuntimeException ignored) {}
                            if (gone) { lists.get(kind).remove(f); files[0].show(lists); }
                            else say(a, Lang.t("Android did not let me delete this file. It was probably saved before the app was last installed. You can delete it in the phone's file app.", "Android hat mich diese Datei nicht löschen lassen. Sie wurde vermutlich vor der letzten Installation der App gespeichert. Du kannst sie in der Dateien-App des Handys löschen."));
                        }).show());
                menu(a, v, new CharSequence[]{Lang.t("Open", "Öffnen"), Lang.t("Share", "Teilen"), Lang.t("Delete", "Löschen")}, new Runnable[]{open, share, delete});
            });
            row.addView(dots); row.setOnClickListener(v -> open.run()); return row;
        };
        final FileList.Words words = item -> ((Kept) item).name + " " + ((Kept) item).place;
        final LinearLayout root = new LinearLayout(a); root.setOrientation(LinearLayout.VERTICAL); root.setBackgroundColor(h.background());
        files[0] = new FileList(a, h, Lang.t("My files", "Meine Dateien"), close, new String[]{Lang.t("Videos", "Videos"), Lang.t("Pictures", "Bilder"), Lang.t("Audio", "Audio")}, new String[]{nothing, nothing, nothing}, rows, words); root.addView(files[0], new LinearLayout.LayoutParams(-1, 0, 1f));
        final Dialog dialog = fullScreen(a, root, h.background()); close.setOnClickListener(v -> dialog.dismiss());
        dialog.setOnDismissListener(d -> { OPEN.remove(dialog); files[0].close(); pool.shutdownNow(); });
        dialog.show();
        new Thread(() -> {
            final List<List<Object>> fresh = new ArrayList<>(); for (int k = 0; k < 4; k++) fresh.add(saved(a, k));
            ui.post(() -> { if (!dialog.isShowing()) return; if (fresh.get(3).isEmpty()) fresh.remove(3); else files[0].more(Lang.t("Documents", "Dokumente"), nothing);      // Update 78: documents only get their own place when there are some
                lists.addAll(fresh); files[0].show(lists); });
        }, "genesis-my-files").start();
    }

    /** A saved picture, fitted to the screen. */
    static void savedPicture(final Activity a, final Host h, final Uri uri, String name) {
        FrameLayout root = new FrameLayout(a); root.setBackgroundColor(0xFF000000);
        final android.widget.ImageView view = new android.widget.ImageView(a); view.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER); view.setContentDescription(name);
        root.addView(view, new FrameLayout.LayoutParams(-1, -1)); final LoadCover cover = new LoadCover(a, Motion.Look.DARK, 0xFF000000, LoadCover.PICTURE, SMALL.get(String.valueOf(uri))); root.addView(cover, new FrameLayout.LayoutParams(-1, -1));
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
                bitmap = Upright.turn(bitmap, Upright.way(() -> a.getContentResolver().openInputStream(uri)));
            } catch (Exception | OutOfMemoryError ignored) {}
            final android.graphics.Bitmap shown = bitmap;
            ui.post(() -> { if (!dialog.isShowing()) return; if (shown != null) { view.setImageBitmap(shown); cover.ready(); } else cover.failed(Lang.t("I could not open this picture.", "Ich konnte dieses Bild nicht öffnen."), null); });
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
                c.setRequestProperty("Accept", "text/html,application/xhtml+xml;q=0.9,text/plain;q=0.8,application/pdf;q=0.7"); c.setRequestProperty("Accept-Language", java.util.Locale.getDefault().toLanguageTag() + ",en;q=0.8");
                try { String cookies = CookieManager.getInstance().getCookie(url); if (cookies != null) c.setRequestProperty("Cookie", cookies); } catch (RuntimeException ignored) {}
                int code = c.getResponseCode();
                if (code >= 300 && code < 400) { String to = c.getHeaderField("Location"); if (to == null) return null; url = new java.net.URL(new java.net.URL(url), to).toString(); continue; }
                if (code == 200 && PaperFile.sent(c.getContentType(), url)) return PaperWeb.page(url, c.getContentType(), c.getInputStream(), c.getContentLengthLong());      // Update 78: a PDF is read like a page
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
                        else { String title = o.optString("title").trim(); if (title.isEmpty()) title = site; pages.put(new JSONObject().put("title", title).put("url", query).put("text", text.length() > PAGE_TEXT ? text.substring(0, PAGE_TEXT) : text).put("query", query)); v.card(title, site); }
                    } catch (Exception e) { v.line("✗", site + Lang.t(" · could not be read", " · ließ sich nicht lesen")); }
                    nextQuery[0].run();
                };
                v.light(query, got -> lightPage(got, 200), ready -> { if (ready != null) namedRead.onReceiveValue(ready); else v.visit(query, ARTICLE_JS, 1300, namedRead); });
                return;
            }
            v.line("🔎", Lang.t("Search: ", "Suche: ") + query);
            final String words; try { words = java.net.URLEncoder.encode(query, "UTF-8"); } catch (Exception e) { nextQuery[0].run(); return; }
            final int[] engine = {0}; final Runnable[] ask = new Runnable[1];
            final android.webkit.ValueCallback<String>[] results = new android.webkit.ValueCallback[1];
            ask[0] = () -> { final String search = SEARCH_SITES[engine[0]] + words; v.light(search, got -> links(got, search), ready -> {
                // Light reading first: the result links straight from the search page's HTML. Only when that finds nothing, the page is opened in her browser.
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
                                    taken[0]++; v.card(title, site);
                                }
                            }
                        } catch (Exception e) { v.line("✗", site + Lang.t(" · could not be read", " · ließ sich nicht lesen")); }
                        nextPage[0].run();
                    };
                    v.light(u, got -> lightPage(got, 400), ready -> { if (ready != null) pageRead.onReceiveValue(ready); else v.visit(u, ARTICLE_JS, 1300, pageRead); });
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
        final int mine = era;
        final Runnable show = () -> { if (shown[0]) return; shown[0] = true; h.idle(); if (mine != era) return;      // everything was closed (the app was locked): no list may come up now
             for (int i = Math.max(0, index[0]); i < previews.size(); i++) if (i >= done[0]) result.put(previews.get(i)); if (gone(a)) return; try { showFiles(a, h, result, agent, page); } catch (RuntimeException ignored) {} };
        v.onStopped = show;
        next[0] = () -> {
            index[0]++; v.part(Math.min(index[0], total), total);
            if (index[0] >= total) { v.finish(); show.run(); if (got[0] > 0) say(a, got[0] == 1 ? Lang.t("1 full picture found", "1 volles Bild gefunden") : got[0] + Lang.t(" full pictures found", " volle Bilder gefunden")); return; }
            final JSONObject p = previews.get(index[0]); final String target = p.optString("p");
            if (!visited.add(target)) { done[0] = index[0] + 1; next[0].run(); return; }
            v.visit(target, js, 1100, value -> {
                String u = ""; try { if (value != null) u = object(value).optString("u"); } catch (Exception ignored) {}
                try {
                    if (allowed(u) && seen.add(u)) { result.put(new JSONObject().put("u", u).put("k", "image").put("l", p.optString("l")).put("w", 0).put("h", 0).put("p", "")); got[0]++; String file = Uri.parse(u).getLastPathSegment(); v.card(file == null || file.isEmpty() ? PictureSaver.site(u) : file, PictureSaver.site(u) + " · " + (index[0] + 1) + Lang.t(" of ", " von ") + total); }
                    else { result.put(p); v.line("✗", (index[0] + 1) + Lang.t(" of ", " von ") + total + Lang.t(" · no larger picture found", " · kein größeres Bild gefunden")); }
                } catch (Exception ignored) {}
                done[0] = index[0] + 1; next[0].run();
            });
        };
        next[0].run();
    }

    /** A small square copy of a picture for the files list. Loaded a few at a time, scaled down, never saved; the same address rules as for every page. */
    private static void thumb(final Activity a, final android.widget.ImageView into, final String url, final String agent, final String page, java.util.concurrent.ExecutorService pool, final java.util.concurrent.atomic.AtomicBoolean closed, final Map<String, android.graphics.Bitmap> cache, final int px) {
        android.graphics.Bitmap have = cache.get(url); if (have != null) { into.setImageBitmap(have); return; }
        if (!allowed(url) || pool.isShutdown()) { into.setImageDrawable(null); return; }
        try { pool.execute(() -> {
            java.net.HttpURLConnection c = null; boolean there = false;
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
                final android.graphics.Bitmap bitmap = Upright.turn(android.graphics.BitmapFactory.decodeByteArray(data, 0, data.length, o), Upright.way(data));
                if (bitmap == null || closed.get()) return;
                cache.put(url, bitmap); there = true;
                new Handler(Looper.getMainLooper()).post(() -> { if (!closed.get() && !gone(a)) Shimmer.show(into, bitmap); });
            } catch (Exception | OutOfMemoryError ignored) {
            } finally { if (c != null) c.disconnect(); if (!there) new Handler(Looper.getMainLooper()).post(() -> { if (!closed.get()) into.setImageDrawable(null); }); }
        }); } catch (RuntimeException ignored) {}
    }

    /** The full picture behind a preview: she opens the preview's own page once, takes its main picture, and remembers it for this list. Falls back to the preview. */
    private static void fullPicture(final Activity a, final Host h, final JSONObject item, final String target, final String preview, final android.webkit.ValueCallback<String> then) {
        String known = item.optString("f"); if (allowed(known)) { then.onReceiveValue(known); return; }
        final String js; try { js = script(a, "main", ""); } catch (Exception e) { then.onReceiveValue(preview); return; }
        final Visitor v = new Visitor(a, h, Lang.t("Getting the full picture", "Hole das volle Bild")); v.onStopped = h::idle;
        v.visit(target, js, 1100, value -> {
            String u = ""; try { if (value != null) u = object(value).optString("u"); } catch (Exception ignored) {}
            v.finish(); h.idle(); if (gone(a)) return; android.graphics.Bitmap small = SMALL.get(preview); if (small != null && !u.isEmpty()) SMALL.put(u, small);
            if (allowed(u)) { try { item.put("f", u); } catch (Exception ignored) {} then.onReceiveValue(u); }
            else { then.onReceiveValue(preview); say(a, Lang.t("I found no larger picture on its page. This is the preview.", "Auf seiner Seite habe ich kein größeres Bild gefunden. Das ist die Vorschau.")); }
        });
    }

    /** Length of a video as 1:05 or 1:02:03. */
    static String clock(long ms) { long t = Math.max(0, ms / 1000), hh = t / 3600, mm = (t % 3600) / 60, ss = t % 60; return hh > 0 ? hh + ":" + (mm < 10 ? "0" : "") + mm + ":" + (ss < 10 ? "0" : "") + ss : mm + ":" + (ss < 10 ? "0" : "") + ss; }

    /** For the files list: one frame of a video as its small picture (into may be null) and its length behind the row text. Read from the video itself, nothing is saved. */
    private static void videoInfo(final Activity a, final android.widget.ImageView into, final TextView sub, final String text, final String url, final String agent, final String page, java.util.concurrent.ExecutorService pool, final java.util.concurrent.atomic.AtomicBoolean closed, final Map<String, android.graphics.Bitmap> cache, final Map<String, String> lengths, final int px) {
        final String key = "video:" + url; final android.graphics.Bitmap have = cache.get(key); String known = lengths.get(url);
        if (have != null && into != null) into.setImageBitmap(have);
        if (known != null) sub.setText(text + " · " + known);
        if ((have != null || into == null) && known != null) return;
        if (!allowed(url) || pool.isShutdown()) { if (into != null && have == null) into.setImageDrawable(null); return; }
        try { pool.execute(() -> {
            android.media.MediaMetadataRetriever r = null; boolean there = have != null;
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
                final android.graphics.Bitmap show = bitmap; if (show != null) there = true;
                new Handler(Looper.getMainLooper()).post(() -> { if (closed.get() || gone(a)) return; if (show != null && into != null) Shimmer.show(into, show); if (length != null) sub.setText(text + " · " + length); });
            } catch (Exception | OutOfMemoryError ignored) {
            } finally { if (r != null) try { r.release(); } catch (Exception ignored) {} if (!there && into != null) new Handler(Looper.getMainLooper()).post(() -> { if (!closed.get()) into.setImageDrawable(null); }); }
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
            menu(a, v, names.toArray(new CharSequence[0]), acts.toArray(new Runnable[0]));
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

    /** Update 51: the sound of a web video without its picture. Update 78: the player stands at once and loads; the address is looked up behind it. */
    static void listen(final Activity a, final Host h, final String url, final String title, final String agent, final String page) {
        if (!allowed(url) || gone(a)) return;
        sound(a, h, title, null, null, () -> { String at = finalAddress(url, agent, page); return at == null ? null : new Object[]{Uri.parse(at), headersFor(at, agent, page)}; });
    }

    /** Update 51: saves only the sound track of a web video as its own file (.m4a or .webm), unchanged in quality. */
    static void saveSound(final Activity a, final Host h, final String url, final String title, final String agent, final String page) {
        if (!allowed(url) || gone(a)) return;
        FetchWindow w = new FetchWindow(a, Lang.t("Saving the sound", "Speichere den Ton"), title == null || title.isEmpty() ? PictureSaver.site(url) : title, PictureSaver.site(url), SMALL.get(url), null, null);
        w.show(); new Sound(a, h, w, url, title, agent, page).go();
    }

    /** Update 78: takes the sound out of a video. "Stop" acts at once; a new try starts from the beginning. */
    private static final class Sound {
        private final Activity a; private final Host h; private final FetchWindow w; private final String url, title, agent, page; private final android.content.Context app; private final Handler ui = new Handler(Looper.getMainLooper());
        /** The attempt that counts: open until it is stopped or its file is being put into the phone's storage, whichever comes first. */
        private java.util.concurrent.atomic.AtomicInteger now;
        private static final int OPEN_YET = 0, SAVING = 1, STOPPED = 2;

        Sound(Activity a, Host h, FetchWindow w, String url, String title, String agent, String page) { this.a = a; this.h = h; this.w = w; this.url = url; this.title = title; this.agent = agent; this.page = page; app = a.getApplicationContext(); w.gone(this::stop); }

        private void stop() {
            if (now == null || !now.compareAndSet(OPEN_YET, STOPPED)) return; now = null; WORK.remove(this); h.idle();
            w.stopped(Lang.t("Stopped", "Gestoppt"), PictureSaver.site(url), Lang.t("Nothing was saved.", "Es wurde nichts gespeichert."), Lang.t("Start again", "Nochmal starten"), this::go);
        }
        void go() {
            if (now != null) return; final java.util.concurrent.atomic.AtomicInteger mark = now = new java.util.concurrent.atomic.AtomicInteger(OPEN_YET); WORK.add(this);
            w.run(Lang.t("Saving the sound", "Speichere den Ton"), Lang.t("Reading the video…", "Lese das Video…"), this::stop, null);
            new Thread(() -> take(mark), "genesis-sound").start();
        }
        private void over(java.util.concurrent.atomic.AtomicInteger mark, String done, String problem, boolean again, PictureSaver.Saved saved, final String mime, final String name) {
            if (mark != now) return; now = null; WORK.remove(this);
            if (done == null) { h.idle(); w.failed(Lang.t("Not saved", "Nicht gespeichert"), PictureSaver.site(url), problem, again ? Lang.t("Try again", "Nochmal versuchen") : null, this::go); return; }
            final Uri uri = saved.uri != null ? saved.uri : Uri.fromFile(new java.io.File(saved.where)); int cut = saved.where.lastIndexOf('/');
            w.done(Lang.t("Saved", "Gespeichert"), (cut > 0 ? saved.where.substring(0, cut) : saved.where) + (saved.card ? Lang.t(" · memory card", " · Speicherkarte") : ""), Lang.t("Play", "Abspielen"), () -> { w.close(); play(a, h, uri, mime, name, null); });
            h.saved(done, saved.uri, mime, page == null ? url : page);
        }

        /** Worker thread. */
        private void take(final java.util.concurrent.atomic.AtomicInteger mark) {
            String problem = null, answer = null, outMime = "audio/mp4", name = title; boolean again = false; PictureSaver.Saved saved = null;
            android.media.MediaExtractor ex = null; android.media.MediaMuxer mux = null; PictureSaver.Pending pending = null;
            java.io.File temp = new java.io.File(app.getCacheDir(), "sound-" + System.nanoTime() + ".tmp");
            try {
                String at = finalAddress(url, agent, page);
                if (at == null) { again = true; problem = Lang.t("The website does not give this file out without a sign-in or payment, or it moved to an address I do not open.", "Die Website gibt diese Datei nicht ohne Anmeldung oder Bezahlung heraus, oder sie liegt an einer Adresse, die ich nicht öffne."); }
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
                        java.nio.ByteBuffer buffer = java.nio.ByteBuffer.allocate(1 << 20); android.media.MediaCodec.BufferInfo info = new android.media.MediaCodec.BufferInfo(); long told = 0; int samples = 0;
                        while (mark.get() == OPEN_YET) {
                            int n = ex.readSampleData(buffer, 0); if (n < 0) break;
                            info.offset = 0; info.size = n; info.presentationTimeUs = ex.getSampleTime(); info.flags = (ex.getSampleFlags() & android.media.MediaExtractor.SAMPLE_FLAG_SYNC) != 0 ? android.media.MediaCodec.BUFFER_FLAG_KEY_FRAME : 0;
                            mux.writeSampleData(out, buffer, info); samples++; ex.advance();
                            final long at0 = info.presentationTimeUs, time = android.os.SystemClock.elapsedRealtime();
                            if (total > 0 && time - told > 400) { told = time; final float part = Math.min(1f, at0 / (float) total); ui.post(() -> { if (mark == now) w.progress(part, Math.round(part * 100) + " % · " + clock((int) (at0 / 1000)) + Lang.t(" of ", " von ") + clock((int) (total / 1000)), PictureSaver.site(url)); }); }
                        }
                        if (mark.get() == OPEN_YET) {
                            mux.stop(); mux.release(); mux = null;
                            if (samples == 0 || temp.length() == 0) problem = Lang.t("The sound track was empty.", "Die Tonspur war leer.");
                            else {
                                String base = title == null || title.trim().isEmpty() ? "sound" : title.trim().replaceAll("\\.[A-Za-z0-9]{2,5}$", "").replaceAll("[^\\p{L}\\p{N} ._-]", "_");
                                if (base.length() > 60) base = base.substring(0, 60);
                                name = base + (webm ? ".webm" : ".m4a"); pending = PictureSaver.begin(app, name, outMime, page == null ? url : page, temp.length());
                                try (java.io.InputStream in = new java.io.FileInputStream(temp)) { byte[] buf = new byte[131072]; int n; while ((n = in.read(buf)) > 0) pending.out.write(buf, 0, n); }
                                if (mark.compareAndSet(OPEN_YET, SAVING)) {
                                    pending.commit(); saved = pending.saved;
                                    answer = Lang.t("Sound of the video (", "Ton des Videos (") + PagePictures.size(temp.length()) + ") " + Lang.t("is saved as its own file in ", "ist als eigene Datei gespeichert in ") + pending.saved.where + (pending.saved.card ? Lang.t(" on your card", " auf deiner Karte") : "") + ".";
                                    pending = null;
                                }
                            }
                        }
                    }
                }
            } catch (java.io.IOException | RuntimeException | OutOfMemoryError e) {
                problem = Lang.t("I could not take the sound out of this video. It may be a stream or a format this phone cannot read. You can still listen to it.", "Ich konnte den Ton nicht aus diesem Video lösen. Vielleicht ist es ein Stream oder ein Format, das dieses Handy nicht lesen kann. Anhören kannst du ihn trotzdem."); again = true;
                if (mark.get() != STOPPED) DiagLog.add("download", "sound only failed: " + e.getClass().getSimpleName());
            } finally {
                try { if (mux != null) mux.release(); } catch (RuntimeException ignored) {}
                try { if (ex != null) ex.release(); } catch (RuntimeException ignored) {}
                if (pending != null) pending.abort();
                temp.delete();
            }
            final String said = problem, done = answer, type = outMime, called = name; final boolean retry = again; final PictureSaver.Saved kept = saved;
            ui.post(() -> over(mark, done, said, retry, kept, type, called));
        }
    }

    /** What the page holds, shown like a file app: Videos, Pictures and Audio side by side, each a list. */
    private static void showFiles(final Activity a, final Host h, JSONArray found, final String agent, final String page) {
        if (gone(a)) return;
        final java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(3), videoPool = java.util.concurrent.Executors.newFixedThreadPool(2);
        final Map<String, android.graphics.Bitmap> thumbs = SMALL; final Map<String, String> lengths = new java.util.concurrent.ConcurrentHashMap<>();
        final String[] kinds = {"video", "image", "audio"}; final List<List<JSONObject>> lists = new ArrayList<>();
        for (int k = 0; k < 3; k++) lists.add(new ArrayList<JSONObject>());
        for (int i = 0; i < found.length(); i++) {
            JSONObject o = found.optJSONObject(i); if (o == null || !allowed(o.optString("u"))) continue;
            for (int k = 0; k < 3; k++) if (kinds[k].equals(o.optString("k")) && lists.get(k).size() < PER_KIND) lists.get(k).add(o);
        }
        final Dialog[] dialog = new Dialog[1]; final List<List<Object>> shownIn = new ArrayList<>(); for (List<JSONObject> l : lists) shownIn.add(new ArrayList<Object>(l));
        final List<JSONObject> previews = new ArrayList<>(), rest = new ArrayList<>();
        for (int k = 0; k < 3; k++) for (JSONObject o : lists.get(k)) { if (k == 1 && allowed(o.optString("p"))) previews.add(o); else rest.add(o); }
        if (!previews.isEmpty()) shownIn.get(1).add(0, new FileList.Extra(previews.size() == 1 ? Lang.t("⤓  Get the full picture of 1 preview", "⤓  Volles Bild für 1 Vorschau holen") : Lang.t("⤓  Collect the full pictures of ", "⤓  Volle Bilder sammeln für ") + Math.min(previews.size(), 40) + Lang.t(" previews", " Vorschauen"), false, () -> { dialog[0].dismiss(); collectFull(a, h, previews, rest, agent, page); }));
        final String[] none = {Lang.t("This page offers no video as a file. A video that only plays inside the page can be watched in the browser view, but not saved.", "Diese Seite bietet kein Video als Datei an. Ein Video, das nur in der Seite läuft, kannst du in der Browseransicht ansehen, aber nicht speichern."),
            Lang.t("No pictures found on this page.", "Keine Bilder auf dieser Seite gefunden."), Lang.t("No sound files found on this page.", "Keine Tondateien auf dieser Seite gefunden.")};
        if (!lists.get(0).isEmpty()) {
            // The sound of each video of the page, on its own: tap to listen, the arrow saves it as a sound file.
            if (lists.get(2).isEmpty()) shownIn.get(2).add(new FileList.Extra(none[2], false, null));
            shownIn.get(2).add(new FileList.Extra(Lang.t("Sound of the videos on this page", "Ton der Videos dieser Seite"), true, null)); for (JSONObject o : lists.get(0)) shownIn.get(2).add(new JSONObject[]{o});
        }
        final TextView close = chip(a, h, "✕", h.text());
        final FileList files = new FileList(a, h, Lang.t("Files · ", "Dateien · ") + PictureSaver.site(page), close, new String[]{Lang.t("Videos", "Videos"), Lang.t("Pictures", "Bilder"), Lang.t("Audio", "Audio")}, none, (index, item, i, closed) -> {
            final boolean soundOf = item instanceof JSONObject[]; final JSONObject o = soundOf ? ((JSONObject[]) item)[0] : (JSONObject) item; final String u = o.optString("u"), kind = kinds[index];
            String label = o.optString("l"); String file = Uri.parse(u).getLastPathSegment(); if (file == null || file.isEmpty()) file = PictureSaver.site(u);
            final String shown = label.isEmpty() ? file : label;
            if (soundOf) {
                final FileList.Line row = new FileList.Line(a, h, shown, Lang.t("sound of the video · tap to listen", "Ton des Videos · zum Anhören tippen")); final TextView sub = row.under; row.sign("♪", 20, h.background(), h.accent());
                // No picture for a sound, only the length of the video it comes from, to tell them apart.
                videoInfo(a, null, sub, String.valueOf(sub.getText()), u, agent, page, videoPool, closed, thumbs, lengths, h.dp(FileList.SIZE));
                row.addView(arrow(a, h, h.accent(), () -> saveSound(a, h, u, shown, agent, page)));
                row.setOnClickListener(v -> listen(a, h, u, shown, agent, page)); return row;
            }
            final String pageOfPicture = o.optString("p"); final boolean thumbnail = "image".equals(kind) && allowed(pageOfPicture);
            String size = o.optInt("w") > 0 ? o.optInt("w") + "×" + o.optInt("h") + " · " : "image".equals(kind) ? Lang.t("largest version · ", "größte Fassung · ") : "";
            final FileList.Line row = new FileList.Line(a, h, shown, (i + 1) + " · " + (thumbnail ? Lang.t("tap for the full picture", "tippen für das volle Bild") : size + (label.isEmpty() ? PictureSaver.site(u) : file))); final TextView sub = row.under;
            // Update 51: a square in front of each row; for a picture it shows the picture itself, small, for a video one of its frames with a small play mark on it.
            if ("image".equals(kind)) {
                final android.widget.ImageView small = row.picture(thumbs.get(u) == null, false);
                thumb(a, small, u, agent, page, pool, closed, thumbs, h.dp(FileList.SIZE));
            } else if ("video".equals(kind)) {
                final android.widget.ImageView frame = row.picture(thumbs.get("video:" + u) == null, true); row.sign("▶", 16, Color.WHITE, 0);
                videoInfo(a, frame, sub, String.valueOf(sub.getText()), u, agent, page, videoPool, closed, thumbs, lengths, h.dp(FileList.SIZE));
            } else row.sign("♪", 20, h.background(), h.accent());
            // Update 51: tapping a download button is the request; there is no second question.
            final Runnable download = () -> { note(u); download(a, h, u, agent, page); };
            final Runnable listen = "video".equals(kind) ? () -> listen(a, h, u, shown, agent, page) : null, sound = "video".equals(kind) ? () -> { note(u); saveSound(a, h, u, shown, agent, page); } : null;
            if ("video".equals(kind)) row.addView(more(a, h, h.text(), download, listen, sound));
            // Update 51: a preview row fetches the full picture from its own page by itself; one tap shows it, the arrow saves it.
            if (thumbnail) row.addView(arrow(a, h, h.accent(), () -> fullPicture(a, h, o, pageOfPicture, u, best -> download(a, h, best, agent, best.equals(u) ? page : pageOfPicture))));
            else row.addView(arrow(a, h, h.accent(), download));
            row.setOnClickListener(v -> {
                note(u);
                if (thumbnail) fullPicture(a, h, o, pageOfPicture, u, best -> picture(a, h, best, shown, () -> download(a, h, best, agent, best.equals(u) ? page : pageOfPicture), () -> browse(a, pageOfPicture, h)));
                else if ("image".equals(kind)) picture(a, h, u, shown, download, allowed(page) ? () -> browse(a, page, h) : null);
                else watch(a, h, u, kind, shown, page, download, listen, sound);
            });
            return row;
        }, item -> { JSONObject o = item instanceof JSONObject[] ? ((JSONObject[]) item)[0] : (JSONObject) item; return o.optString("l") + " " + o.optString("u"); });
        LinearLayout root = new LinearLayout(a); root.setOrientation(LinearLayout.VERTICAL); root.addView(files, new LinearLayout.LayoutParams(-1, 0, 1f));
        dialog[0] = fullScreen(a, root, h.background());
        close.setOnClickListener(v -> dialog[0].dismiss());
        dialog[0].setOnDismissListener(d -> { OPEN.remove(dialog[0]); files.close(); pool.shutdownNow(); videoPool.shutdownNow(); });
        files.show(shownIn); dialog[0].show();
    }
    /** The frame of a video also stands for the video itself while it loads. */
    private static void note(String url) { android.graphics.Bitmap b = SMALL.get("video:" + url); if (b != null) SMALL.put(url, b); }

    /**
     * Update 71: makes a picture of a website larger and sharper with the Real-ESRGAN module the Create studio already uses (2× or 4×, up to 4096 pixels a side).
     * The owner taps "4K"; the module is downloaded once after a question; the work runs as a visible studio job and the result is saved like any download (Pictures/GENESIS/Web).
     * It sharpens what is there and invents fine detail; it cannot bring back what the website never had.
     */
    static void sharpen(final Activity a, final Host h, final String url, final String title, final String agent) {
        if (!allowed(url) || gone(a)) return;
        String name = title == null || title.isEmpty() ? PictureSaver.site(url) : title;
        FetchWindow w = new FetchWindow(a, Sharpen.head(), name, PictureSaver.site(url), SMALL.get(url), null, null);
        w.show(); new Sharpen(a, h, w, url, name, agent).look();
    }

    /** Update 78: the whole way in one window: fetch the picture, load the module once, sharpen, open. The work itself is a studio job and goes on when the window is closed. */
    private static final class Sharpen {
        private final Activity a; private final Host h; private final FetchWindow w; private final String url, name, site; private final String agent; private final Handler ui = new Handler(Looper.getMainLooper());
        private byte[] data; private int factor; private String size = ""; private ImageCatalog.Pack pack; private StudioJobs.Job load, job; private boolean open = true;
        private final StudioJobs.Listener watch = j -> { if (j == load || j == job) ui.post(this::update); };

        Sharpen(Activity a, Host h, FetchWindow w, String url, String name, String agent) { this.a = a; this.h = h; this.w = w; this.url = url; this.name = name; this.agent = agent; site = PictureSaver.site(url); w.gone(() -> { open = false; StudioService.JOBS.unlisten(watch); }); }
        static String head() { return Lang.t("Sharpen the picture", "Bild schärfen"); }

        void look() {
            for (StudioJobs.Job j : StudioService.JOBS.snapshot()) if (!j.finished() && j.payload instanceof StudioService.UpscaleTask && url.equals(((StudioService.UpscaleTask) j.payload).from)) { factor = ((StudioService.UpscaleTask) j.payload).factor; pack = module(); job = j; follow(); return; }     // it is already being sharpened
            w.run(head(), Lang.t("Fetching the picture…", "Hole das Bild…"), w::close, null);
            new Thread(() -> {
                final byte[] got = bytes(url, agent, null, 40L * 1024 * 1024); final android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options(); o.inJustDecodeBounds = true;
                if (got != null) android.graphics.BitmapFactory.decodeByteArray(got, 0, got.length, o); final boolean lies = got != null && Upright.lies(Upright.way(got));
                ui.post(() -> { if (open) fetched(got, lies ? o.outHeight : o.outWidth, lies ? o.outWidth : o.outHeight); });
            }, "gen-sharpen").start();
        }
        private void fetched(byte[] got, int width, int height) {
            if (got == null || width <= 0) { w.failed(head(), site, Lang.t("I could not fetch this picture.", "Ich konnte dieses Bild nicht holen."), Lang.t("Try again", "Nochmal versuchen"), this::look); return; }
            factor = ViewerRules.sharpenFactor(width, height);
            if (factor == 0) { w.failed(head(), width + "×" + height, Lang.t("This picture is already " + width + "×" + height + ". It is too large to sharpen further.", "Dieses Bild hat schon " + width + "×" + height + ". Es ist zu groß, um es weiter zu schärfen."), null, null); return; }
            pack = module(); if (pack == null) { w.close(); return; }
            data = got; size = width + "×" + height + " → " + width * factor + "×" + height * factor; ImageModels models = new ImageModels(StudioService.modelDir(a));
            if (models.installed(pack)) { start(false); return; }
            w.state(size); w.ask(pack.label, Lang.t("To sharpen pictures I need this module once (", "Zum Schärfen brauche ich einmal dieses Modul (") + Lang.size(models.missingBytes(pack)) + Lang.t("). It is saved with the other picture models. Download it now and sharpen this picture afterwards?", "). Es wird bei den anderen Bildmodellen gespeichert. Jetzt laden und danach dieses Bild schärfen?"),
                Lang.t("Download", "Laden"), () -> start(true));
        }
        private ImageCatalog.Pack module() { return ImageCatalog.find(factor == 4 ? "upscaler-x4" : "upscaler-x2"); }

        /** Hands the work to the studio: first the module when it is missing, then the picture. */
        private void start(boolean module) {
            load = null;
            if (module) {
                load = Loads.begin(a, pack.id, true);                            // small, and the picture waits for it
            }
            StudioService.UpscaleTask t = new StudioService.UpscaleTask(); t.factor = factor; t.data = data; t.name = name; t.from = url;
            job = module && load == null ? null : StudioService.submit(a, StudioJobs.UPSCALE, t.name, t);
            if (job == null) { w.failed(head(), size, Lang.t("Too many jobs are waiting. Let some finish first.", "Zu viele Aufträge warten. Lass erst einige fertig werden."), Lang.t("Try again", "Nochmal versuchen"), () -> start(module)); return; }
            follow();
        }
        private int stage;                                  // 0 nothing shown yet, 1 the module, 2 the picture
        private void follow() { stage = 0; StudioService.JOBS.listen(watch); update(); }

        /** Shows how far the work is; called for every change of one of the two jobs. */
        private void update() {
            if (!open || job == null) return; boolean first = load != null && load.state != StudioJobs.State.DONE; StudioJobs.Job j = first ? load : job;
            if (j.finished()) { ended(j, first); return; }
            if (stage != (first ? 1 : 2)) {
                stage = first ? 1 : 2; w.run(first ? pack.label : Lang.t("Sharpening", "Schärfe"), "", null, Lang.t("Close", "Schließen"));
                w.words(first ? Lang.t("After that the picture is sharpened by itself. You can close this window; both go on.", "Danach wird das Bild von selbst geschärft. Du kannst das Fenster schließen, beides läuft weiter.")
                    : Lang.t("This takes a few minutes. You can close this window; it goes on. The picture is then saved with your other downloads (Pictures → GENESIS → Web).", "Das dauert einige Minuten. Du kannst das Fenster schließen, es läuft weiter. Danach liegt das Bild bei deinen anderen Downloads (Bilder → GENESIS → Web)."));
                if (first) w.second(Lang.t("Stop", "Stoppen"), null, this::stop); else w.second(Lang.t("Hold to cancel", "Zum Abbrechen halten"), Lang.t("Stopping…", "Stoppe…"), this::stop);
            }
            boolean ends = j.cancel.get(), waits = j.state == StudioJobs.State.QUEUED; float part = waits || ends || !first && j.progress <= 0f ? -1f : j.progress;       // the sharpener can say how far it is once its first square is done
            w.progress(part, part >= 0 ? Math.round(part * 100) + " %" : "", ends ? Lang.t("Stopping…", "Stoppe…") : waits ? (StudioService.JOBS.held(j) ? Lang.t("Waiting for the job before it…", "Wartet auf den Auftrag davor…") : Lang.t("Starting…", "Startet…")) : first ? j.stage : !size.isEmpty() ? size : j.stage.isEmpty() ? site : j.stage);
        }
        private void stop() { if (load != null) StudioService.cancel(load.id); if (job != null) StudioService.cancel(job.id); }
        private void ended(StudioJobs.Job j, boolean module) {
            StudioService.JOBS.unlisten(watch); final StudioService.UpscaleTask t = (StudioService.UpscaleTask) job.payload;
            if (j.state == StudioJobs.State.DONE) {
                final PictureSaver.Saved kept = t.kept; String where = kept == null ? size : kept.where; int cut = where.lastIndexOf('/'); if (kept != null && cut > 0) where = where.substring(0, cut) + (kept.card ? Lang.t(" · memory card", " · Speicherkarte") : "");
                w.words(null); w.done(Lang.t("Sharpened and saved", "Geschärft und gespeichert"), where, kept == null ? null : Lang.t("Open", "Öffnen"), () -> { w.close(); savedPicture(a, h, kept.uri != null ? kept.uri : Uri.fromFile(new java.io.File(kept.where)), name); }); return;
            }
            if (module && job != null) StudioService.cancel(job.id);           // without the module the picture cannot be sharpened
            boolean stopped = j.state == StudioJobs.State.CANCELLED; Runnable again = data == null ? this::look : () -> start(module);
            if (stopped) w.stopped(Lang.t("Stopped", "Gestoppt"), module ? pack.label : size, module ? Lang.t("What has arrived stays. It goes on where it stopped.", "Was da ist, bleibt. Es geht dort weiter, wo es aufgehört hat.") : Lang.t("Nothing was saved.", "Es wurde nichts gespeichert."), module ? Lang.t("Continue", "Weiterladen") : Lang.t("Start again", "Nochmal starten"), again);
            else w.failed(Lang.t("That did not work", "Das hat nicht geklappt"), module ? pack.label : size, j.error.isEmpty() ? Lang.t("The job failed.", "Der Auftrag ist fehlgeschlagen.") : j.error, Lang.t("Try again", "Nochmal versuchen"), again);
        }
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

    /** Update 78: ends the cover over a file that the browser engine loads, or says why it did not come. */
    private static class Loading extends Guard {
        private final LoadCover cover; private final Runnable again; private final String refused;
        Loading(LoadCover cover, Runnable again, String refused) { this.cover = cover; this.again = again; this.refused = refused; }
        @Override public void onPageFinished(WebView view, String target) { if (target != null && !target.startsWith("about:")) cover.ready(); }
        @Override public void onReceivedError(WebView view, WebResourceRequest request, android.webkit.WebResourceError error) { if (request.isForMainFrame()) cover.failed(trouble(error.getErrorCode()), again); }
        @Override public void onReceivedHttpError(WebView view, WebResourceRequest request, android.webkit.WebResourceResponse answer) { if (request.isForMainFrame()) cover.failed(refused + " (HTTP\u00a0" + answer.getStatusCode() + ")", again); }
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
        final FrameLayout holder = new FrameLayout(a); holder.addView(web, new FrameLayout.LayoutParams(-1, -1)); root.addView(holder, new LinearLayout.LayoutParams(-1, 0, 1f));
        // Update 78: until the large picture is there, its small one stands in its place.
        final LoadCover cover = new LoadCover(a, Motion.Look.DARK, Color.BLACK, LoadCover.PICTURE, SMALL.get(url)); holder.addView(cover, new FrameLayout.LayoutParams(-1, -1)); final String[] showing = {url};
        web.setWebViewClient(new Loading(cover, () -> web.loadUrl(showing[0]), Lang.t("The website does not give this picture out.", "Die Website gibt dieses Bild nicht heraus.")) { @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) { return true; } });
        final Dialog d = fullScreen(a, root, Color.BLACK);
        close.setOnClickListener(v -> d.dismiss());
        final boolean[] shut = {false};
        d.setOnDismissListener(x -> { shut[0] = true; OPEN.remove(d); try { web.loadUrl("about:blank"); holder.removeAllViews(); web.destroy(); } catch (RuntimeException ignored) {} });
        d.show();
        // Update 71: the same picture is often kept in a larger size under a related address. That one is shown when the website really has it.
        final String agent = web.getSettings().getUserAgentString(); final Handler ui = new Handler(Looper.getMainLooper());
        sharp.setOnClickListener(v -> sharpen(a, h, showing[0], title, agent));
        new Thread(() -> { final String big = largest(url, agent, null); ui.post(() -> { if (!shut[0]) try { showing[0] = big; web.loadUrl(big); } catch (RuntimeException ignored) {} }); }, "gen-picture-size").start();
    }

    private static void askSave(final Activity a, final Host h, final String fileUrl, final String mime, long length, final String agent, final String page) { askSave(a, h, fileUrl, mime, length, agent, page, false); }
    private static void askSave(final Activity a, final Host h, final String fileUrl, final String mime, long length, final String agent, final String page, boolean preview) {
        if (gone(a)) return;
        String name = Uri.parse(fileUrl).getLastPathSegment();
        final String k = mime.startsWith("video/") ? "video" : mime.startsWith("audio/") ? "audio" : mime.startsWith("image/") ? "image" : kind(fileUrl); final String shown = name == null || name.isEmpty() ? PictureSaver.site(fileUrl) : name;
        final Runnable look = () -> { Runnable save = () -> download(a, h, fileUrl, agent, page); if ("image".equals(k)) picture(a, h, fileUrl, shown, save); else watch(a, h, fileUrl, k, shown, page, save); };
        final String title = Lang.t("Save this file?", "Diese Datei speichern?");
        final FetchWindow ask = new FetchWindow(a, title, shown, PictureSaver.site(fileUrl) + (length > 0 ? " · " + PagePictures.size(length) : ""), SMALL.get(fileUrl), preview && !k.isEmpty() ? Lang.t("Open first", "Erst ansehen") : null, look);
        ask.show();
        // Update 78: "Save" becomes the progress of the download, in the same window.
        ask.ask(title, k.isEmpty() ? Lang.t("It is saved unchanged in the Download folder, sorted by website, on your memory card when one is in the phone.", "Sie wird unverändert im Ordner Download gespeichert, nach Website sortiert, auf deiner Speicherkarte, wenn eine im Handy steckt.")
            : Lang.t("It is saved unchanged, sorted by website, on your memory card when one is in the phone.", "Sie wird unverändert gespeichert, nach Website sortiert, auf deiner Speicherkarte, wenn eine im Handy steckt."),
            Lang.t("Save", "Speichern"), () -> new Load(a, h, ask, fileUrl, agent, page).go());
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
        if (!allowed(fileUrl) || gone(a)) return;
        String first = Uri.parse(fileUrl).getLastPathSegment();
        FetchWindow w = new FetchWindow(a, Lang.t("Downloading", "Lade herunter"), first == null || first.isEmpty() ? PictureSaver.site(fileUrl) : first, PictureSaver.site(fileUrl), SMALL.get(fileUrl), null, null);
        w.show(); new Load(a, h, w, fileUrl, agent, page).go();
    }

    /**
     * Update 78: one download. What has arrived stays until its window is closed, so it can go on after "Stop" or a lost connection when the website allows that.
     * Every attempt has its own thread and its own stop mark. While it still waits for the website it can be given up at once: it then touches nothing any more.
     */
    private static final class Load {
        private final Activity a; private final Host h; private final FetchWindow w; private final String fileUrl, agent, page, site; private final android.content.Context app; private final Handler ui = new Handler(Looper.getMainLooper());
        private Runnable tick; private Attempt now;
        // What a stopped attempt left behind (user-interface thread).
        private PictureSaver.Pending part; private long there, whole = -1; private String mark, type, called;

        Load(Activity a, Host h, FetchWindow w, String fileUrl, String agent, String page) {
            this.a = a; this.h = h; this.w = w; this.fileUrl = fileUrl; this.agent = agent; this.page = page; site = PictureSaver.site(fileUrl); app = a.getApplicationContext();
            w.gone(() -> { if (now != null) stop(now); drop(part); part = null; });
        }
        private void stop(Attempt t) { t.end(); if (!t.busy) over(t, null, null, false, null); }

        void go() {
            if (now != null) return; final Attempt t = now = new Attempt(part, there, whole, mark, type, called); part = null; WORK.add(this);
            w.run(Lang.t("Downloading", "Lade herunter"), Lang.t("Connecting…", "Verbinde…"), () -> stop(t), null);
            tick = new Runnable() {
                private long last = t.got, at = android.os.SystemClock.elapsedRealtime(); private double rate;
                @Override public void run() {
                    if (now != t || t.stop.get()) return; long got = t.got, total = t.total, time = android.os.SystemClock.elapsedRealtime();
                    if (got != last) {      // less than before: the website could only start again
                        double r = Math.max(0, got - last) * 1000.0 / Math.max(1, time - at); rate = rate == 0 ? r : rate * 0.75 + r * 0.25; last = got; at = time; String speed = PagePictures.size((long) rate) + "/s";
                        if (total > 0) {
                            WorkService.progress(a.getApplicationContext(), Lang.t("Downloading a file", "Lade eine Datei"), (int) (got * 1000 / total));
                            w.progress(got / (float) total, (got * 100 / total) + " % · " + PagePictures.size(got) + Lang.t(" of ", " von ") + PagePictures.size(total) + " · " + speed, site + " · " + ViewerRules.left((long) ((total - got) / Math.max(1, rate))));
                        } else w.progress(-1f, PagePictures.size(got) + " · " + speed, site);
                    }
                    ui.postDelayed(this, 400);
                }
            };
            ui.postDelayed(tick, 400); new Thread(t, "genesis-download").start();
        }

        /** The attempt has ended (user-interface thread). {@code answer} is only there when the file is complete and saved. */
        private void over(Attempt t, String answer, String problem, boolean again, Uri uri) {
            if (t != now) return;      // it was given up before
            now = null; ui.removeCallbacks(tick); WORK.remove(this); WorkService.progress(a.getApplicationContext(), "", -1);
            if (answer != null) {
                String where = t.saved.where; int cut = where.lastIndexOf('/'); if (cut > 0) where = where.substring(0, cut); final String mime = t.mime; final Uri file = uri != null ? uri : Uri.fromFile(new java.io.File(t.saved.where));
                String next = mime.startsWith("video/") || mime.startsWith("audio/") ? Lang.t("Play", "Abspielen") : mime.startsWith("image/") || uri != null ? Lang.t("Open", "Öffnen") : null;
                w.done(Lang.t("Saved", "Gespeichert"), where + (t.saved.card ? Lang.t(" · memory card", " · Speicherkarte") : ""), next, () -> { w.close(); openSaved(a, h, file, mime, t.name); });
                h.saved(answer, uri, mime, page == null ? fileUrl : page); return;
            }
            h.idle(); boolean stopped = t.stop.get();
            if (!w.open()) { drop(t.pending); return; }
            boolean more = t.pending != null && (stopped || again) && t.got > 0;
            if (more) { part = t.pending; there = t.got; whole = t.total; mark = t.mark; type = t.mime; called = t.name; } else drop(t.pending);
            if (problem != null) DiagLog.add("download", problem + " · " + fileUrl);
            String has = !more ? site : whole > 0 ? PagePictures.size(there) + Lang.t(" of ", " von ") + PagePictures.size(whole) + Lang.t(" are here", " sind da") : PagePictures.size(there) + Lang.t(" are here", " sind da");
            if (stopped) w.stopped(Lang.t("Stopped", "Gestoppt"), has, more ? Lang.t("Nothing is saved yet. Go on, or close this window to drop it.", "Es ist noch nichts gespeichert. Mach weiter, oder schließ das Fenster, um es zu verwerfen.") : Lang.t("Nothing was saved.", "Es wurde nichts gespeichert."), more ? Lang.t("Go on", "Weiter laden") : Lang.t("Download again", "Nochmal laden"), this::go);
            else w.failed(Lang.t("Not saved", "Nicht gespeichert"), has, problem, more ? Lang.t("Go on", "Weiter laden") : again ? Lang.t("Try again", "Nochmal versuchen") : null, this::go);
        }
        private static void drop(final PictureSaver.Pending p) { if (p != null) new Thread(p::abort, "genesis-download-drop").start(); }

        private final class Attempt implements Runnable {
            final java.util.concurrent.atomic.AtomicBoolean stop = new java.util.concurrent.atomic.AtomicBoolean(false); final java.util.concurrent.atomic.AtomicReference<java.net.HttpURLConnection> live = new java.util.concurrent.atomic.AtomicReference<>();
            /** True as soon as the website has answered: from then on "Stop" ends it within a moment, and what has arrived is handed over properly. */
            volatile boolean busy;
            volatile PictureSaver.Pending pending; volatile long got, total; String mark, mime, name; PictureSaver.Saved saved;
            Attempt(PictureSaver.Pending part, long got, long total, String mark, String mime, String name) { pending = part; this.got = part == null ? 0 : got; this.total = part == null ? -1 : total; this.mark = part == null ? null : mark; this.mime = mime == null ? "" : mime; this.name = name == null ? "" : name; }

            /** Ends the connection at once, also while nothing arrives. */
            void end() { stop.set(true); final java.net.HttpURLConnection c0 = live.get(); if (c0 != null) new Thread(() -> { try { c0.disconnect(); } catch (RuntimeException ignored) {} }).start(); }

            @Override public void run() {
                String problem = null, answer = null; boolean again = false; Uri uri = null; javax.net.ssl.HttpsURLConnection c = null;
                try {
                    String at = largest(fileUrl, agent, page); int hops = 0;      // Update 71: a picture is saved in the largest size the website has
                    while (true) {
                        if (!allowed(at)) { problem = Lang.t("The file moved to an address I do not open.", "Die Datei liegt an einer Adresse, die ich nicht öffne."); break; }
                        c = (javax.net.ssl.HttpsURLConnection) new java.net.URL(at).openConnection(); live.set(c); if (stop.get()) break;
                        c.setInstanceFollowRedirects(false); c.setConnectTimeout(20000); c.setReadTimeout(45000);
                        if (agent != null) c.setRequestProperty("User-Agent", agent);
                        c.setRequestProperty("Accept", "*/*"); c.setRequestProperty("Accept-Encoding", "identity");
                        if (page != null) c.setRequestProperty("Referer", page);
                        String cookies = null; try { cookies = CookieManager.getInstance().getCookie(at); } catch (RuntimeException ignored) {}
                        if (cookies != null) c.setRequestProperty("Cookie", cookies);
                        if (pending != null) { c.setRequestProperty("Range", "bytes=" + got + "-"); if (mark != null) c.setRequestProperty("If-Range", mark); }
                        int code = c.getResponseCode(); busy = true; if (stop.get()) break;
                        String location = c.getHeaderField("Location");
                        if (code >= 300 && code < 400 && location != null && hops++ < 6) { at = new java.net.URL(new java.net.URL(at), location).toString(); c.disconnect(); c = null; busy = false; continue; }
                        if (code == 402) problem = Lang.t("The website wants payment for this file (HTTP 402). I do not download it.", "Die Website verlangt Geld für diese Datei (HTTP 402). Ich lade sie nicht.");
                        else if (code == 401 || code == 403) problem = Lang.t("The website wants a sign-in for this file (HTTP ", "Die Website verlangt für diese Datei eine Anmeldung (HTTP ") + code + Lang.t("). Sign in on the website yourself, here in my browser window. I keep your sign-in on this phone, and then the download works.", "). Melde dich auf der Website selbst an, hier in meinem Browserfenster. Ich behalte deine Anmeldung auf diesem Handy, dann klappt der Download.");
                        else if (pending != null && !ViewerRules.goesOn(code, c.getHeaderField("Content-Range"), got, total) && (code == 200 || code == 206 || code == 416)) {
                            // The website cannot send only the rest, or the file has changed: from the beginning.
                            pending.abort(); pending = null; got = 0; total = -1; if (code != 200) { c.disconnect(); c = null; busy = false; continue; }
                        } else if (code != (pending == null ? 200 : 206)) { problem = Lang.t("The website did not deliver the file (HTTP ", "Die Website hat die Datei nicht geliefert (HTTP ") + code + ")."; again = code == 408 || code == 429 || code >= 500; }
                        break;
                    }
                    if (problem == null && !stop.get()) {
                        if (pending == null) problem = open(c, at);
                        if (problem == null) problem = read(c);
                        if (problem == null && !stop.get()) {
                            if (got == 0) { problem = Lang.t("The file was empty.", "Die Datei war leer."); again = true; }
                            else if (total > 0 && got < total) { problem = Lang.t("The connection ended before the file was complete.", "Die Verbindung endete, bevor die Datei vollständig war."); again = true; }
                            else {
                                PictureSaver.Pending whole = pending; pending = null;
                                try { whole.commit(); } catch (java.io.IOException | RuntimeException e) { whole.abort(); throw new Full(e); }
                                saved = whole.saved; uri = saved.uri;
                                answer = (mime.startsWith("video/") ? "Video" : mime.startsWith("audio/") ? Lang.t("Sound", "Ton") : mime.startsWith("image/") ? Lang.t("Picture", "Bild") : Lang.t("Document", "Dokument")) + " (" + PagePictures.size(got) + ") " + Lang.t("is saved unchanged in ", "ist unverändert gespeichert in ") + saved.where + (saved.card ? Lang.t(" on your card", " auf deiner Karte") : "") + ".";
                            }
                        }
                    }
                } catch (Full e) {
                    problem = Lang.t("There is not enough room for this file on the phone.", "Für diese Datei ist auf dem Handy nicht genug Platz."); if (pending != null) { pending.abort(); pending = null; }
                } catch (java.io.IOException | RuntimeException | OutOfMemoryError e) {
                    if (!stop.get()) { problem = trouble(e); again = true; DiagLog.add("download", e.getClass().getSimpleName() + ": " + e.getMessage()); }
                } finally { if (c != null) c.disconnect(); }
                final String said = problem, done = answer; final boolean retry = again; final Uri at = uri;
                ui.post(() -> over(this, done, said, retry, at));
            }

            /** What kind of file it is and where it goes; the problem, or null when its place is open. */
            private String open(java.net.HttpURLConnection c, String at) throws java.io.IOException {
                mime = c.getContentType(); mime = mime == null ? "" : mime.split(";")[0].trim().toLowerCase(java.util.Locale.ROOT);
                String byName = kind(at); if (byName.isEmpty()) byName = kind(fileUrl);
                String fileName = ViewerRules.fileName(c.getHeaderField("Content-Disposition"), at);
                if (byName.isEmpty()) byName = kind("https://x.example/" + fileName);
                if (!(mime.startsWith("image/") || mime.startsWith("video/") || mime.startsWith("audio/"))) {
                    // Update 78: documents (PDF, Office, text, archives) can be saved too.
                    String document = ViewerRules.document(mime, fileName);
                    if (!document.isEmpty()) mime = document;
                    else if (mime.startsWith("text/") || mime.contains("html")) return Lang.t("That address is a page, not a file, so there is nothing to save. You can look at it in the browser view.", "Diese Adresse ist eine Seite, keine Datei. Es gibt also nichts zu speichern. Ansehen kannst du sie in der Browseransicht.");
                    else if (byName.isEmpty()) return other(fileName);
                    else mime = ViewerRules.mime(byName, fileName);
                }
                if (!fileName.contains(".")) { String ending = ViewerRules.documentEnding(mime); fileName = fileName + "." + (ending.isEmpty() ? ViewerRules.extension(mime) : ending); }
                name = fileName; total = -1; try { total = Long.parseLong(c.getHeaderField("Content-Length")); } catch (RuntimeException ignored) {}
                if (total > MAX_DOWNLOAD) return tooLarge();
                mark = c.getHeaderField("ETag"); if (mark == null || mark.startsWith("W/")) mark = c.getHeaderField("Last-Modified");
                try { pending = PictureSaver.begin(app, fileName, mime, page == null ? fileUrl : page, total); } catch (java.io.IOException e) { DiagLog.add("download", "place: " + e.getMessage()); return Lang.t("I could not put the file into the phone's storage. Is there enough room?", "Ich konnte die Datei nicht im Speicher des Handys ablegen. Ist genug Platz da?"); }
                return null;
            }
            /** Reads what comes until the end, or until "Stop". */
            private String read(java.net.HttpURLConnection c) throws java.io.IOException {
                byte[] buf = new byte[131072]; int n;
                try (java.io.InputStream in = c.getInputStream()) {
                    while (!stop.get() && (n = in.read(buf)) > 0) {
                        if (got + n > MAX_DOWNLOAD) { pending.abort(); pending = null; return tooLarge(); }
                        try { pending.out.write(buf, 0, n); } catch (java.io.IOException e) { throw new Full(e); }
                        got += n;
                    }
                }
                return null;
            }
        }
        private static String tooLarge() { return Lang.t("This file is larger than 4 GB. I do not download files that large.", "Diese Datei ist größer als 4 GB. So große Dateien lade ich nicht."); }
    }
    /** The storage took no more. */
    private static final class Full extends java.io.IOException { Full(Throwable cause) { super(cause); } }
    /** A kind of file she leaves alone, for example a program to install. */
    private static String other(String fileName) { return Lang.t("I save pictures, videos, sounds and documents (PDF, Office, text, archives). This is another kind of file, so I leave it: ", "Ich speichere Bilder, Videos, Töne und Dokumente (PDF, Office, Text, Archive). Das ist eine andere Art Datei, deshalb lasse ich sie: ") + fileName; }
    /** What went wrong with a connection, in plain words. */
    private static String trouble(Throwable e) {
        if (e instanceof java.net.UnknownHostException || e instanceof java.net.ConnectException || e instanceof java.net.NoRouteToHostException) return Lang.t("I cannot reach the website. Is the phone online?", "Ich erreiche die Website nicht. Ist das Handy online?");
        if (e instanceof java.net.SocketTimeoutException) return Lang.t("The website did not answer in time.", "Die Website hat nicht rechtzeitig geantwortet.");
        if (e instanceof javax.net.ssl.SSLException) return Lang.t("The secure connection to the website failed.", "Die sichere Verbindung zur Website ist gescheitert.");
        return Lang.t("The connection was lost.", "Die Verbindung ist abgerissen.");
    }
    /** Shows a file that was just saved: inside Gen, or for a document in the app the phone has for it. */
    private static void openSaved(Activity a, Host h, Uri uri, String mime, String name) {
        if (mime.startsWith("video/") || mime.startsWith("audio/")) { play(a, h, uri, mime, name, null); return; }
        if (mime.startsWith("image/")) { savedPicture(a, h, uri, name); return; }
        if (PaperFile.readable(mime, name)) { PaperScreen.open(a, uri, name); return; }      // Update 78: Gen reads documents herself
        try { a.startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW).setDataAndType(uri, mime).addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)); }
        catch (RuntimeException e) { say(a, Lang.t("No app on this phone can open this file. It lies in the Download folder.", "Keine App auf diesem Handy kann diese Datei öffnen. Sie liegt im Ordner Download.")); }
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
        final Map<String, String> headers = new HashMap<>(); if (page != null) headers.put("Referer", page);
        final LoadCover cover = new LoadCover(a, Motion.Look.DARK, Color.BLACK, LoadCover.VIDEO, SMALL.get(url)); holder.addView(cover, new FrameLayout.LayoutParams(-1, -1));
        web.setWebViewClient(new Loading(cover, () -> web.loadUrl(url, headers), Lang.t("The website does not give this file out.", "Die Website gibt diese Datei nicht heraus.")) { @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) { return !request.isRedirect() || !allowed(String.valueOf(request.getUrl())); } });
        final Dialog d = fullScreen(a, root, Color.BLACK);
        if (d.getWindow() != null) d.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        // A file the site only hands out as a download cannot play here; it goes to the download window instead.
        if (download != null) web.setDownloadListener((u, ua, cd, m, len) -> { d.dismiss(); download.run(); });
        close.setOnClickListener(v -> d.dismiss());
        d.setOnKeyListener((x, code, event) -> { if (code == KeyEvent.KEYCODE_BACK && event.getAction() == KeyEvent.ACTION_UP && custom[0] != null) { chrome.onHideCustomView(); return true; } return false; });
        d.setOnDismissListener(x -> { OPEN.remove(d); try { web.loadUrl("about:blank"); holder.removeAllViews(); web.destroy(); } catch (RuntimeException ignored) {} });
        d.show();
        web.loadUrl(url, headers);
    }

    /** What both players need from the thing that plays. */
    private interface Control { void start(); void pause(); boolean playing(); int duration(); int position(); void seek(int millis); }

    /** Play, pause, seek bar and times: the same bar for sound and video. */
    private static LinearLayout controls(Activity a, Host h, final Control c, final Handler ticks, final Runnable[] tick, final boolean[] ready) {
        LinearLayout box = new LinearLayout(a); box.setOrientation(LinearLayout.VERTICAL); box.setPadding(h.dp(12), h.dp(6), h.dp(12), h.dp(10));
        LinearLayout row = new LinearLayout(a); row.setOrientation(LinearLayout.HORIZONTAL); row.setGravity(Gravity.CENTER_VERTICAL);
        final TextView toggle = chip(a, h, "⏸", h.text()); toggle.setTextSize(22); toggle.setContentDescription(Lang.t("Play or pause", "Abspielen oder anhalten"));
        final SeekBar seek = new SeekBar(a); seek.setMax(1000); seek.setProgressTintList(android.content.res.ColorStateList.valueOf(h.accent())); seek.setThumbTintList(android.content.res.ColorStateList.valueOf(h.accent())); seek.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(h.secondary()));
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
        if (!video) { sound(a, h, title, download, closed, () -> new Object[]{uri, headers}, closed == null && EarsScreen.can(uri) ? uri : null); return; }
        {
            LinearLayout root = new LinearLayout(a); root.setOrientation(LinearLayout.VERTICAL); root.setBackgroundColor(Color.BLACK);
            LinearLayout top = new LinearLayout(a); top.setOrientation(LinearLayout.HORIZONTAL); top.setGravity(Gravity.CENTER_VERTICAL);
            TextView close = chip(a, h, "✕", Color.WHITE); name.setTextColor(Color.WHITE);
            FrameLayout stage = new FrameLayout(a); final VideoView view = new VideoView(a);
            top.addView(close); top.addView(name, new LinearLayout.LayoutParams(0, -2, 1f)); if (closed == null && EarsScreen.can(uri)) top.addView(ears(a, h, Color.WHITE, uri, title, view::pause)); if (download != null) top.addView(more(a, h, Color.WHITE, download)); root.addView(top);
            stage.addView(view, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER)); root.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1f));
            final LoadCover cover = new LoadCover(a, Motion.Look.DARK, Color.BLACK, LoadCover.VIDEO, SMALL.get(String.valueOf(uri))); stage.addView(cover, new FrameLayout.LayoutParams(-1, -1));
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
                ready[0] = true; ticks.postDelayed(cover::ready, 900);      // in case the phone does not report the first picture
                if (kept[0] > 0 && kept[0] < view.getDuration() - 500) view.seekTo(kept[0]);
                if (plays[0]) view.start();
            });
            view.setOnInfoListener((mp, what, extra) -> { if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) cover.ready(); return false; });
            view.setOnErrorListener((mp, what, extra) -> { ready[0] = false; cover.failed(Lang.t("This video cannot be played here.", "Dieses Video lässt sich hier nicht abspielen."), null); return true; });
            d.setOnDismissListener(x -> { OPEN.remove(d); tick[0] = null; keep[0] = null; ticks.removeCallbacksAndMessages(null); try { view.stopPlayback(); } catch (RuntimeException ignored) {} if (closed != null) closed.run(); });
            d.show();
            if (headers != null) view.setVideoURI(uri, headers); else view.setVideoURI(uri);
            ticks.post(tick[0]); ticks.post(keep[0]);
        }
    }

    /** Where a sound lies: {address, headers} or null. Worker thread. */
    private interface Find { Object[] find(); }
    /** The small player for a sound. Its keys come as soon as it can play; until then their place shows the light. */
    private static void sound(final Activity a, final Host h, String title, final Runnable download, final Runnable closed, final Find where) { sound(a, h, title, download, closed, where, null); }
    /** Update 78: Gen listens to it and writes down what is said. The player pauses, so nobody hears it twice. */
    private static TextView ears(final Activity a, Host h, int color, final Uri uri, final String title, final Runnable pause) {
        TextView key = chip(a, h, "", color); key.setText(Icons.sign(a, R.drawable.ic_ear, Icons.MID)); key.setContentDescription(Lang.t("What is said here?", "Was wird hier gesagt?")); key.setOnClickListener(v -> { try { pause.run(); } catch (RuntimeException ignored) {} EarsScreen.open(a, uri, title); }); return key;
    }
    private static void sound(final Activity a, final Host h, String title, final Runnable download, final Runnable closed, final Find where, final Uri heard) {
        final Handler ticks = new Handler(Looper.getMainLooper()); final Runnable[] tick = new Runnable[1]; final boolean[] ready = {false}, shut = {false};
        final TextView name = new TextView(a); name.setText(title == null ? "" : title); name.setTextSize(14); name.setSingleLine(true); name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        final TextView note = new TextView(a); note.setTextSize(14); note.setVisibility(View.GONE); note.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        final MediaPlayer player = new MediaPlayer();
        LinearLayout root = new LinearLayout(a); root.setOrientation(LinearLayout.VERTICAL); root.setBackgroundColor(h.surface()); root.setPadding(h.dp(8), h.dp(8), h.dp(8), h.dp(4));
        LinearLayout top = new LinearLayout(a); top.setOrientation(LinearLayout.HORIZONTAL); top.setGravity(Gravity.CENTER_VERTICAL);
        name.setTextColor(h.text()); name.setPadding(h.dp(12), 0, 0, 0); note.setTextColor(h.text()); note.setPadding(h.dp(12), h.dp(6), h.dp(12), h.dp(18));
        TextView close = chip(a, h, "✕", h.text());
        top.addView(name, new LinearLayout.LayoutParams(0, -2, 1f)); if (heard != null) top.addView(ears(a, h, h.text(), heard, title, () -> { if (ready[0] && player.isPlaying()) player.pause(); })); if (download != null) top.addView(more(a, h, h.text(), download)); top.addView(close); root.addView(top); root.addView(note);
        Control c = new Control() {
            public void start() { player.start(); } public void pause() { player.pause(); } public boolean playing() { return player.isPlaying(); }
            public int duration() { return Math.max(0, player.getDuration()); } public int position() { return Math.max(0, player.getCurrentPosition()); } public void seek(int ms) { player.seekTo(ms); }
        };
        final SkeletonFrame keys = new SkeletonFrame(a, look(h), SkeletonFrame.ROWS, 1); keys.setMinimumHeight(h.dp(64)); final View bar = controls(a, h, c, ticks, tick, ready); root.addView(keys, new LinearLayout.LayoutParams(-1, -2));
        volumeHint(a, h, root);
        try { player.setAudioAttributes(new android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_MEDIA).setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC).build()); } catch (RuntimeException ignored) {}
        final Dialog d = new Dialog(a, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar);
        d.setVolumeControlStream(android.media.AudioManager.STREAM_MUSIC);
        d.setContentView(root);
        if (d.getWindow() != null) { d.getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT); d.getWindow().setGravity(Gravity.BOTTOM); d.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(h.surface())); }
        OPEN.add(d); Origin.page(d);
        close.setOnClickListener(v -> d.dismiss());
        final java.util.function.Consumer<String> failed = why -> { ready[0] = false; keys.setVisibility(View.GONE); note.setText(why); note.setVisibility(View.VISIBLE); };
        final String cannot = Lang.t("This sound cannot be played here.", "Dieser Ton lässt sich hier nicht abspielen.");
        player.setOnPreparedListener(mp -> { ready[0] = true; mp.start(); keys.show(bar); });
        player.setOnErrorListener((mp, what, extra) -> { failed.accept(cannot); return true; });
        d.setOnDismissListener(x -> { OPEN.remove(d); tick[0] = null; shut[0] = true; ready[0] = false; ticks.removeCallbacksAndMessages(null); try { player.release(); } catch (RuntimeException ignored) {} if (closed != null) closed.run(); });
        d.show();
        new Thread(() -> {
            Object[] at = null; try { at = where.find(); } catch (RuntimeException ignored) {} final Object[] got = at;
            ticks.post(() -> {
                if (shut[0]) return; if (got == null) { failed.accept(Lang.t("The website does not give this file out, so I cannot play its sound.", "Die Website gibt diese Datei nicht heraus, deshalb kann ich ihren Ton nicht abspielen.")); return; }
                @SuppressWarnings("unchecked") Map<String, String> with = (Map<String, String>) got[1];
                try { if (with != null) player.setDataSource(a, (Uri) got[0], with); else player.setDataSource(a, (Uri) got[0]); player.prepareAsync(); } catch (Exception e) { failed.accept(cannot); }
            });
        }, "genesis-listen").start();
        ticks.post(tick[0]);
    }
}
