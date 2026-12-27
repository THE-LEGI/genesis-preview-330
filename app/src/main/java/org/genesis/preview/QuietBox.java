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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.function.BooleanSupplier;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Update 78: a sealed page without a window, in which she tries out her own programs while Gen is closed. It is sealed like
 * the pages of Sandbox: JavaScript only, no network, no files, no storage, no permissions, no way into Gen. The guard below
 * closes what neither the page's own rules nor the request filter can stop.
 *
 * Every call blocks the thread of her loop and ends soon after stop(). A program that hangs loses its page, not her run.
 */
final class QuietBox {
    /** In the background Android often gives only the small cores, so a page may take longer than in front of the owner. */
    private static final long LOAD_MS = 20_000L, CALL_MS = 8_000L, LOOK_MS = 1_200L;
    private static final int TEXT = 4000, FAULTS = 8, FAULT = 300;
    /**
     * Stands before everything else in the page and adds no line, so that the line numbers in her error messages stay right. The
     * page's own rules (CSP) and the request filter stop every ordinary request. Three things pass both: direct connections
     * between phones (WebRTC), loading in advance, and looking up a name. A real browser shows that this guard closes them, also
     * for a page that fights it, and that games, tools and apps behave the same with it.
     */
    static final String GUARD = "<meta http-equiv=\"x-dns-prefetch-control\" content=\"off\"><meta http-equiv=\"Content-Security-Policy\" content=\"require-trusted-types-for 'script'; trusted-types default\"><script>"
        + "(function(w,d){"
        + "var O=Object,call=Reflect.apply,s=''.constructor.prototype,low=s.toLowerCase,cut=s.slice,last=s.lastIndexOf,swap=s.replace,R=RegExp.prototype,test=R.test,plain=w.decodeURIComponent,read=JSON.parse,E=Element.prototype,no=O.create(null),rooms=[d];"   // the tools it needs, taken before a page could change them
        + "function put(o,k,v){try{O.defineProperty(o,k,{value:v,writable:true,configurable:true})}catch(e){}}"   // may be changed as before: a program can have a variable called open; what was there before is out of reach
        + "function fix(r,f){put(r,Symbol.replace,R[Symbol.replace]);put(r,'exec',R.exec);put(r,'flags',f);put(r,'global',f==='gi');put(r,'unicode',false);return r}"
        + "var tag=fix(/<(\\/?(?:[^\\s<>\\/:]*:)?)(?=i?frame|object|embed|fencedframe|portal|applet|link)/gi,'gi'),entity=fix(/<!(?=entity)/gi,'gi'),shadow=fix(/shadowrootmode/gi,'gi'),note=fix(/\\/\\/|\\/\\*|<!--|-->/,''),pre=fix(/^pre/,''),kinds=fix(/^(?:image\\/(?!svg)|audio\\/|video\\/|text\\/(?:plain|csv)$|application\\/(?:json|pdf|zip)$)/,'');"
        + "['iframe','frame','frameset','object','embed','fencedframe','portal','applet','link'].forEach(function(n){no[n]=1});"
        + "['RTCPeerConnection','webkitRTCPeerConnection','WebTransport'].forEach(function(n){put(w,n,undefined)});"   // no direct connections
        + "['HTMLIFrameElement','HTMLFrameElement','HTMLFrameSetElement','HTMLObjectElement','HTMLEmbedElement','HTMLFencedFrameElement','HTMLLinkElement','XSLTProcessor'].forEach(function(n){if(w[n])put(w,n,function(){throw new TypeError('Illegal constructor')})});"
        + "put(w,'open',function(){return null});"   // no second window, no frame: each one would bring a fresh engine with everything that was taken out here
        + "function bad(n){n=call(low,n,[]);return no[call(cut,n,[call(last,n,[':'])+1])]}"
        + "function hook(o,k,i){var f=o[k];put(o,k,function(){var a=arguments;if(a.length>i&&a[i]!==null){var n=''+a[i];a[i]=bad(n)?'x-none':n}return call(f,this,a)})}"
        + "hook(Document.prototype,'createElement',0);hook(Document.prototype,'createElementNS',1);hook(DOMImplementation.prototype,'createDocument',1);"
        + "function ahead(c){try{var o=read(c),k;for(k in o)if(call(test,pre,[k]))return true}catch(e){}return false}"
        + "if(w.trustedTypes)trustedTypes.createPolicy('default',{"   // every text that becomes a page or a script passes here, whatever the page calls
        + "createHTML:function(h,t,k){h=call(swap,call(swap,call(swap,h,[tag,'<$1x-']),[entity,'<!x']),[shadow,'data-x']);if(k==='Document write'||k==='Document writeln'){var a=call(last,h,['<']);if(a>call(last,h,['>']))h=call(cut,h,[0,a])}return h},"
        + "createScript:function(c,t,k){if(call(cut,''+k,[0,8])!=='Location')return ahead(c)?'0':c;try{return call(test,note,[c])||call(test,note,[plain(c)])?null:c+';void 0'}catch(e){return null}},"
        + "createScriptURL:function(u){return u}});"
        + "function part(o,k){return O.getOwnPropertyDescriptor(o,k).get}"   // a page cannot replace itself by one it has made in memory
        + "var type=part(Blob.prototype,'type'),size=part(Blob.prototype,'size'),slice=Blob.prototype.slice,url=URL.createObjectURL;"
        + "put(URL,'createObjectURL',function(b){try{if(!call(test,kinds,[call(type,b,[])]))b=call(slice,b,[0,call(size,b,[]),'application/octet-stream'])}catch(e){}return call(url,URL,[b])});"
        + "var gone=E.remove,name=part(E,'localName'),find=[Document.prototype.querySelectorAll,DocumentFragment.prototype.querySelectorAll],halt=Event.prototype.stopImmediatePropagation,all='iframe,frame,frameset,object,embed,fencedframe,link,script[type=\"speculationrules\" i]';"   // what stood in the text of the page itself goes before the next script runs
        + "function sweep(){for(var r=0;r<rooms.length;r++)for(var l=call(find[r?1:0],rooms[r],[all]),i=0;i<l.length;i++)call(gone,l[i],[])}"
        + "var watch=new MutationObserver(sweep),see=watch.observe,all2={childList:true,subtree:true},room=E.attachShadow;"
        + "function look(r){call(see,watch,[r,all2])}look(d);"
        + "put(E,'attachShadow',function(){var r=call(room,this,arguments);rooms[rooms.length]=r;look(r);return r});"
        + "['load','DOMNodeInserted'].forEach(function(t){d.addEventListener(t,function(e){var x=e.target;try{if(bad(call(name,x,[]))){call(halt,e,[]);call(gone,x,[])}}catch(z){}},true)});"
        + "})(window,document)"
        + "</script>";

    /** A page without a window gets no pictures to draw, so a game would stand still in the test and hide its faults. Its clock gives the beat instead. And nobody hears a page that nobody sees. */
    private static final String STEADY = "<script>window.requestAnimationFrame=function(f){return setTimeout(function(){f(performance.now())},16)};window.cancelAnimationFrame=function(n){clearTimeout(n)};"
        + "(function(w){var N=w.AudioNode,D=w.AudioDestinationNode,c=N&&D&&N.prototype.connect;if(!c)return;N.prototype.connect=function(t){if(!(t instanceof D))return c.apply(this,arguments);"
        + "var x=t.context,m=x.__still;if(!m){m=x.__still=x.createGain();m.gain.value=0;c.call(m,t)}c.call(this,m,arguments[1]||0);return t}})(window)</script>";

    /**
     * Tries out an app the way a person does: every empty field gets a value, then everything that can be pressed is tapped one after the other
     * (finger down, finger up, click, as on a phone), one with each call, and then all of it once more, because "Back" or "Reset" can do nothing
     * before something else has happened.
     * k: what was pressed, missing when nothing is left. Before the press: e: the faults up to then, so a new one belongs to the button before;
     * b: something is still shown. A page with a watcher (native_appcheck) tells at the end what it noticed; such a doubt begins with DOUBT.
     */
    static final String PRESS = "(function(w,d,i){var K=w.__genesisKeys,E=w.__genesisErr||[],B=d.body&&(d.body.children.length||d.body.innerText.length)?1:0,k;"
        + "function seen(e){var r=e.getBoundingClientRect();return r.width>0&&r.height>0&&w.getComputedStyle(e).visibility!=='hidden'}"
        + "function say(e,n){e.dispatchEvent(new Event(n,{bubbles:true}))}function each(q,f){[].forEach.call(d.querySelectorAll(q),f)}"
        + "function fill(){each('input,textarea',function(e){var v={number:'12',text:'test',search:'test',email:'a@b.de',tel:'123',url:'https://example.org',password:'test',date:'2024-05-17',time:'12:30',textarea:'test'}[e.type];if(v&&!e.value&&!e.disabled&&!e.readOnly&&seen(e)){e.value=v;say(e,'input');say(e,'change')}})}"
        + "function list(){var N=[];function put(e){if(N.length<24&&e.isConnected&&!e.disabled&&seen(e)&&N.indexOf(e)<0)N.push(e)}"
        + "each('button,input[type=button],input[type=submit],input[type=reset],input[type=checkbox],input[type=radio],select,summary,[role=button],[onclick]',put);(w.__genesisTaps||[]).forEach(put);return N}"
        + "function tap(e){var r=e.getBoundingClientRect(),x=r.left+r.width/2,y=r.top+r.height/2,g={pointerId:1,pointerType:'touch',isPrimary:true};"
        + "function fire(C,n,more){try{return e.dispatchEvent(new w[C](n,Object.assign({bubbles:true,cancelable:true,composed:true,clientX:x,clientY:y},more)))}catch(z){return true}}"
        + "function touch(n,on){try{var t=new Touch({identifier:1,target:e,clientX:x,clientY:y}),l=on?[t]:[];return fire('TouchEvent',n,{touches:l,targetTouches:l,changedTouches:[t]})}catch(z){return true}}"
        + "var m=fire('PointerEvent','pointerdown',g),a=touch('touchstart',1);fire('PointerEvent','pointerup',g);var b=touch('touchend',0);if(!a||!b||!e.isConnected)return;if(m){fire('MouseEvent','mousedown');fire('MouseEvent','mouseup')}if(e.isConnected)e.click()}"
        + "try{if(!K){['setPointerCapture','releasePointerCapture'].forEach(function(n){var f=Element.prototype[n];Element.prototype[n]=function(){try{return f.apply(this,arguments)}catch(z){}}});fill();K=w.__genesisKeys=list()}else if(!K[i]&&i>0&&!w.__genesisTwice){w.__genesisTwice=1;fill();K=w.__genesisKeys=K.concat(list())}"
        + "var e=K[i],L=w.__genesisLook;if(!e&&L){w.__genesisLook=null;L()}E=(w.__genesisErr||[]).slice(0);"
        + "if(e){k=String(e.getAttribute('aria-label')||e.innerText||(e.labels&&e.labels[0]?e.labels[0].innerText:'')||(/^(checkbox|radio)$/.test(e.type)?'':e.value)||e.id||e.tagName).trim().replace(/\\s+/g,' ').slice(0,30)||'?';"
        + "if(e.isConnected&&!e.disabled&&seen(e)){if(e.tagName==='SELECT'){if(e.options.length>1){e.selectedIndex=(e.selectedIndex+1)%e.options.length;say(e,'input');say(e,'change')}}else tap(e)}}}catch(x){}"
        + "return JSON.stringify({k:k,e:E,b:B})})(window,document,";
    /** In front of what the watcher in a page noticed: a doubt, no error, and it belongs to no single button. */
    static final String DOUBT = "\u2060";
    /** After each press the page gets this long to show a fault. */
    private static final long PRESS_MS = 70L;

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

    /** Opens an app once, presses its buttons and returns the faults it showed; an empty list means that it ran. */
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
            if (faults.length() == 0) hung = !press(page, faults);                       // with a fault at the start the buttons would only show the same fault again
            return faults;
        } finally { page.close(hung); }
    }
    /** False when the page does not answer any more. */
    private boolean press(Page page, JSONArray faults) throws Hands.Failed {
        String last = ""; int known = 0; List<String> said = new ArrayList<>();
        for (int i = 0; faults.length() < FAULTS; i++) {
            String value = page.value(PRESS + i + ")", CALL_MS), after = last.isEmpty() ? "" : Lang.t("After pressing “" + last + "”: ", "Nach dem Druck auf „" + last + "“: ");
            if (value == null) { faults.put(after + Lang.t("the page does not answer any more. A script in it probably runs without end.", "die Seite antwortet nicht mehr. Wahrscheinlich läuft ein Skript darin ohne Ende.")); return false; }
            JSONObject r = object(value); if (r == null) return true;
            JSONArray e = r.optJSONArray("e");
            for (int k = known; e != null && k < e.length() && faults.length() < FAULTS; k++) if (!said.contains(e.optString(k))) { said.add(e.optString(k)); faults.put(cut((e.optString(k).startsWith(DOUBT) ? "" : after) + e.optString(k), FAULT)); }
            known = e == null ? known : e.length();
            if (r.optInt("b", 1) == 0) { faults.put(after + Lang.t("the page is empty.", "die Seite ist leer.")); return true; }
            last = r.optString("k"); if (last.isEmpty()) return true;
            rest(PRESS_MS);
        }
        return true;
    }

    private static String tooLong() { return Lang.t("The tool took too long and was stopped.", "Das Werkzeug brauchte zu lange und wurde gestoppt."); }
    private static void put(JSONArray out, String input, boolean ok, String text) { out.put(new JSONArray().put(input).put(ok ? "ok" : "error").put(cut(text, TEXT))); }
    private static String cut(String s, int max) { return s.length() > max ? s.substring(0, max) : s; }
    /** What a script gave back is JSON that holds a text, and that text is JSON again. Null when it is nothing of the kind. */
    private static JSONObject object(String value) {
        try { String raw = new JSONArray("[" + value + "]").optString(0, "null"); return "null".equals(raw) ? null : new JSONObject(raw); } catch (JSONException e) { return null; }
    }

    /** What a page shows, and what its requests get from the app itself. Whatever is not answered here is refused. */
    interface Source { void open(WebView w); default WebResourceResponse answer(String url) { return null; } }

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
    void rest(long ms) throws Hands.Failed { await(() -> false, ms); }

    /** One sealed page. The page itself lives on the main thread, her loop waits on its own. */
    final class Page {
        private WebView w;                                                              // main thread only
        private boolean loaded, gone, broken; private int asked, answered; private String answer;       // guarded by bell

        Page(String html) { this(w -> w.loadDataWithBaseURL(null, first(plain(html), GUARD + STEADY), "text/html", "utf-8", null)); }
        Page(Source source) {
            main.post(() -> {
                try {
                    synchronized (bell) { if (stopped) return; }
                    w = sealed(c, this, source);
                    // A page without a window has no size. The one of the phone is what her programs are made for.
                    DisplayMetrics m = c.getResources().getDisplayMetrics(); w.layout(0, 0, Math.max(1, m.widthPixels), Math.max(1, m.heightPixels));
                    source.open(w);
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
        /** Says something to the page without waiting for an answer. */
        void tell(String script) { main.post(() -> { if (w != null) w.evaluateJavascript(script, null); }); }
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
    static String guarded(String html) { return first(plain(html), GUARD); }
    /** Two things act while the text is still being read, before any script could stop them: a hidden part of the page with its own frames, and links that open connections. */
    private static String plain(String html) { return html.replaceAll("(?i)shadowrootmode", "data-x").replaceAll("(?i)<link(?=[\\s/>])", "<x-link"); }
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
    private static WebView sealed(Context c, Page page, Source source) {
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
                WebResourceResponse own = source.answer(String.valueOf(r.getUrl())); if (own != null) return own;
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
