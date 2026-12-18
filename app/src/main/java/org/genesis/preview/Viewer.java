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
        /** The owner confirmed saving one file of the page. */
        void save(String fileUrl, String mime, String userAgent, String pageUrl);
        int background(); int surface(); int text(); int secondary(); int accent();
        int dp(int n);
    }

    private static final List<Dialog> OPEN = new ArrayList<>();
    /** Closes the browser view and every player (leaving the app, locking). */
    static void closeAll() { for (Dialog d : new ArrayList<>(OPEN)) try { d.dismiss(); } catch (RuntimeException ignored) {} OPEN.clear(); }
    static boolean showing() { return !OPEN.isEmpty(); }

    static boolean allowed(String url) { return ViewerRules.allowed(url); }
    static String kind(String url) { return ViewerRules.kind(url); }
    static String clock(int millis) { return ViewerRules.clock(millis); }

    private static final String READ_JS = "(function(){var b=document.body;return JSON.stringify({title:document.title||'',text:(b?b.innerText:'').slice(0,60000),signIn:!!document.querySelector('input[type=password]')});})()";
    private static final String FILES_JS = "(function(){var out=[],seen={};function add(u,k,l){try{u=new URL(u,location.href).href}catch(e){return}if(u.indexOf('https://')!==0||seen[u]||out.length>=60)return;seen[u]=1;out.push({u:u,k:k,l:(l||'').replace(/\\s+/g,' ').trim().slice(0,80)});}"
        + "document.querySelectorAll('video,audio').forEach(function(m){var k=m.tagName==='AUDIO'?'audio':'video';if(m.currentSrc)add(m.currentSrc,k,m.title);if(m.src)add(m.src,k,m.title);m.querySelectorAll('source[src]').forEach(function(s){add(s.src,k,m.title);});});"
        + "document.querySelectorAll('a[href]').forEach(function(a){var p=a.href.split(/[?#]/)[0].toLowerCase();if(/\\.(mp4|webm|m4v|mov|mkv|3gp)$/.test(p))add(a.href,'video',a.innerText);else if(/\\.(mp3|ogg|oga|opus|m4a|aac|wav|flac)$/.test(p))add(a.href,'audio',a.innerText);});"
        + "document.querySelectorAll('img').forEach(function(i){if(i.naturalWidth>=200&&i.naturalHeight>=200)add(i.currentSrc||i.src,'image',i.alt);});return JSON.stringify(out);})()";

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
    static void browse(final Activity a, final String url, final Host h) {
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
        final boolean[] loaded = {false};
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                // Only HTTPS pages; links into other apps, files or plain http are not followed.
                return !allowed(String.valueOf(request.getUrl()));
            }
            @Override public void onPageStarted(WebView view, String target, android.graphics.Bitmap icon) { loaded[0] = false; read.setAlpha(0.4f); files.setAlpha(0.4f); where.setText(target == null ? "" : target.replaceFirst("^https://", "")); }
            @Override public void onPageFinished(WebView view, String target) { loaded[0] = true; read.setAlpha(1f); files.setAlpha(1f); where.setText(target == null ? "" : target.replaceFirst("^https://", "")); }
        });
        web.setWebChromeClient(new WebChromeClient() {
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
        });
        final String agent = s.getUserAgentString();
        web.setDownloadListener((fileUrl, userAgent, disposition, mime, length) -> {
            if (!allowed(fileUrl)) return;
            askSave(a, h, fileUrl, mime == null ? "" : mime, length, agent, web.getUrl());
        });
        web.setOnLongClickListener(v -> {
            WebView.HitTestResult hit = web.getHitTestResult();
            if (hit == null || hit.getExtra() == null) return false;
            int type = hit.getType();
            if ((type == WebView.HitTestResult.IMAGE_TYPE || type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE) && allowed(hit.getExtra())) { askSave(a, h, hit.getExtra(), "image/*", -1, agent, web.getUrl()); return true; }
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
            web.evaluateJavascript(FILES_JS, value -> {
                try { showFiles(a, h, array(value), agent, page); }
                catch (Exception e) { where.setText(Lang.t("No files found on this page.", "Keine Dateien auf dieser Seite gefunden.")); }
            });
        });
        dialog.setOnKeyListener((d, code, event) -> {
            if (code != KeyEvent.KEYCODE_BACK || event.getAction() != KeyEvent.ACTION_UP) return false;
            if (custom[0] != null) { web.getWebChromeClient().onHideCustomView(); return true; }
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

    private static void showFiles(final Activity a, final Host h, JSONArray found, final String agent, final String page) {
        final List<JSONObject> items = new ArrayList<>();
        for (int i = 0; i < found.length(); i++) { JSONObject o = found.optJSONObject(i); if (o != null && allowed(o.optString("u"))) items.add(o); }
        if (items.isEmpty()) { new AlertDialog.Builder(a).setMessage(Lang.t("I found no pictures, videos or sounds that this page offers as files. A video that only plays inside the page can be watched here, but not saved.", "Ich habe keine Bilder, Videos oder Töne gefunden, die diese Seite als Datei anbietet. Ein Video, das nur in der Seite läuft, kannst du hier ansehen, aber nicht speichern.")).setPositiveButton(Lang.t("Close", "Schließen"), null).show(); return; }
        String[] labels = new String[items.size()];
        for (int i = 0; i < labels.length; i++) {
            JSONObject o = items.get(i); String k = o.optString("k"), name = o.optString("l");
            if (name.isEmpty()) name = Uri.parse(o.optString("u")).getLastPathSegment();
            labels[i] = ("video".equals(k) ? "🎬  " : "audio".equals(k) ? "🎵  " : "🖼  ") + (i + 1) + " · " + (name == null || name.isEmpty() ? o.optString("u") : name);
        }
        new AlertDialog.Builder(a).setTitle(Lang.t("Files on this page", "Dateien auf dieser Seite")).setItems(labels, (d, i) -> {
            final JSONObject o = items.get(i); final String u = o.optString("u"), k = o.optString("k");
            if ("image".equals(k)) { askSave(a, h, u, "image/*", -1, agent, page); return; }
            new AlertDialog.Builder(a).setTitle(labels[i]).setItems(new String[]{Lang.t("▶  Play here", "▶  Hier abspielen"), Lang.t("⬇  Save to my card", "⬇  Auf meiner Karte speichern")}, (dd, which) -> {
                if (which == 0) { Map<String, String> headers = new HashMap<>(); headers.put("User-Agent", agent); if (page != null) headers.put("Referer", page); play(a, h, Uri.parse(u), k, labels[i], headers); }
                else askSave(a, h, u, "video".equals(k) ? "video/*" : "audio/*", -1, agent, page);
            }).show();
        }).setNegativeButton(Lang.t("Close", "Schließen"), null).show();
    }

    private static void askSave(Activity a, final Host h, final String fileUrl, final String mime, long length, final String agent, final String page) {
        String name = Uri.parse(fileUrl).getLastPathSegment();
        new AlertDialog.Builder(a).setTitle(Lang.t("Save this file?", "Diese Datei speichern?"))
            .setMessage((name == null ? fileUrl : name) + (length > 0 ? " · " + PagePictures.size(length) : "") + "\n\n" + Lang.t("It is saved unchanged, sorted by website, on your memory card when one is in the phone.", "Sie wird unverändert gespeichert, nach Website sortiert, auf deiner Speicherkarte, wenn eine im Handy steckt."))
            .setNegativeButton(Lang.t("Cancel", "Abbrechen"), null)
            .setPositiveButton(Lang.t("Save", "Speichern"), (d, w) -> h.save(fileUrl, mime, agent, page)).show();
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
    static void play(final Activity a, final Host h, final Uri uri, String kindOrMime, String title, final Map<String, String> headers) {
        if (uri == null || a.isFinishing()) return;
        final boolean video = kindOrMime != null && kindOrMime.startsWith("video");
        final Handler ticks = new Handler(Looper.getMainLooper()); final Runnable[] tick = new Runnable[1]; final boolean[] ready = {false};
        final TextView name = new TextView(a); name.setText(title == null ? "" : title); name.setTextSize(14); name.setSingleLine(true); name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        final TextView note = new TextView(a); note.setTextSize(12); note.setText(Lang.t("Loading…", "Lädt…"));
        if (video) {
            LinearLayout root = new LinearLayout(a); root.setOrientation(LinearLayout.VERTICAL); root.setBackgroundColor(Color.BLACK);
            LinearLayout top = new LinearLayout(a); top.setOrientation(LinearLayout.HORIZONTAL); top.setGravity(Gravity.CENTER_VERTICAL);
            TextView close = chip(a, h, "✕", Color.WHITE); name.setTextColor(Color.WHITE); note.setTextColor(0xFFB5B4C4); note.setPadding(h.dp(12), 0, h.dp(12), 0);
            top.addView(close); top.addView(name, new LinearLayout.LayoutParams(0, -2, 1f)); root.addView(top);
            FrameLayout stage = new FrameLayout(a); final VideoView view = new VideoView(a);
            stage.addView(view, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER)); root.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1f));
            root.addView(note);
            Control c = new Control() {
                public void start() { view.start(); } public void pause() { view.pause(); } public boolean playing() { return view.isPlaying(); }
                public int duration() { return Math.max(0, view.getDuration()); } public int position() { return Math.max(0, view.getCurrentPosition()); } public void seek(int ms) { view.seekTo(ms); }
            };
            Host dark = new Host() {
                public void read(String t, String u, String x, boolean s) {} public void save(String f, String m, String ua, String p) {}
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
        top.addView(name, new LinearLayout.LayoutParams(0, -2, 1f)); top.addView(close); root.addView(top); root.addView(note);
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
