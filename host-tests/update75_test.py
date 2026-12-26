"""Update 75: less memory. Research reads pages as text only; the browser engine starts only when a page needs it; the model leaves memory when idle and gets a context sized to the job."""
import os,re
ROOT=os.path.join(os.path.dirname(__file__),'..')
def src(*p):return open(os.path.join(ROOT,*p),encoding='utf-8').read()
J=('app','src','main','java','org','genesis','preview')
VIEW=src(*J,'Viewer.java');MAIN=src(*J,'MainActivity.java');LIGHT=src(*J,'LightRead.java');POL=src(*J,'GenerationPolicy.java');CPP=src('app','src','main','cpp','native_chat.cpp');CI=src('.github','workflows','android-build.yml')
n=0
def ok(c,name):
    global n
    assert c,name
    n+=1
# Light reading
f=VIEW[VIEW.index('static String[] lightFetch('):];f=f[:f.index('\n    }\n')]
ok('if (!allowed(url)) return null;' in f and f.index('for (int hop = 0; hop < 5; hop++)')<f.index('if (!allowed(url)) return null;') and 'c.setInstanceFollowRedirects(false)' in f,'public https only, checked again after every redirect')
ok('if (code != 200 || !LightRead.readable(c.getContentType())) return null;' in f and 'LightRead.MAX_HTML' in f,'only text pages, with a size limit')
ok('TrustManager' not in f and 'HostnameVerifier' not in f and 'setRequestProperty("User-Agent", agent)' in f and 'WebSettings.getDefaultUserAgent(a)' in VIEW,'her own browser name, no disguise, certificate checks untouched')
ok('android' not in LIGHT.split('final class LightRead')[1] and 'import android' not in LIGHT,'the reader is pure rules')
ok('private static String lightPage(String[] got, int least)' in VIEW and 'if (!signIn && text.length() < Math.max(least, 400)) return null;' in VIEW,'too little text this way: her browser opens the page instead')
ok(VIEW.count('v.light(')==3 and 'else v.visit(search, resultsJs, 900, results[0]);' in VIEW and 'else v.visit(u, ARTICLE_JS, 1300, pageRead);' in VIEW and 'else v.visit(query, ARTICLE_JS, 1300, namedRead);' in VIEW,'search page, result pages and named pages: text first, browser as fallback')
ok("o.optBoolean(\"signIn\")) v.line(\"✗\", site + Lang.t(\" · sign-in page, skipped\"" in VIEW and 'put("signIn", signIn)' in VIEW,'sign-in pages are still skipped')
# The browser engine only when needed
ok('WebView web; final FrameLayout holder;' in VIEW and 'void ensureWeb() {' in VIEW and 'if (web != null || over()) return; final Activity a = activity; host.heavy(); web = new WebView(a);' in VIEW,'the browser engine starts late, and the model makes room first')
ok('if (over()) return; ensureWeb(); if (web == null) { then.onReceiveValue(null); return; }' in VIEW and 'if (web != null) { web.stopLoading(); web.loadUrl("about:blank"); holder.removeAllViews(); web.destroy(); web = null; }' in VIEW,'it is destroyed when the research window closes')
ok('default void heavy() {}' in VIEW and '@Override public void heavy(){freeForBrowser();}' in MAIN and 'freeForBrowser();Viewer.research(' not in MAIN and MAIN.count('Viewer.research(')==5 and 'private void freeForBrowser(){releaseModel();' in MAIN,'the model stays loaded during light research')
ok('s.setBlockNetworkImage(true);' in VIEW,'also in her browser, research loads no pictures')
# The model
ok('return 180000;' in POL and 'if(severe)return 0;' in POL and 'if(saving||hot)return 20000;' in POL,'three idle minutes; sooner when the phone is hot, saving power or short of memory')
ok('if(!closed){scheduleRelease();' in MAIN and 'if(wasChat&&!closed)scheduleRelease();' not in MAIN and 'if(this.busy||GenSide.working()||SelfWork.running()){scheduleRelease();return;}' in MAIN,'after every job, and never while she works')
ok('if (!had && whole(n_ctx)) {' in CPP and 'n_ctx = std::clamp(sized, std::min(2048, n_ctx), n_ctx);' in CPP and 'whole(chat.n_ctx)) { kind = chat.memory; n_ctx = chat.n_ctx; }' in CPP,'a fresh context is sized to the job; a running conversation keeps its context')
ok('org.genesis.preview.LightReadTest' in CI and 'scripts/host-tests.sh' in CI,'runs on GitHub')
print('PASS update75',n,'checks')
