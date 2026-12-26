"""Update 78: nothing leaves the sealed page in which she tries out her own programs.

A real browser opens hostile pages. Each one tries another way out, first without protection (so that this test proves it can see a leak), then
with her page rules and the guard of QuietBox. Two listeners on this computer wait for requests and for the packets of direct connections.
Another page does what ordinary small apps do and must give the same result with the guard. Without a browser only the text is checked.
"""
import base64
import http.server
import json
import os
import pathlib
import re
import shutil
import socket
import subprocess
import sys
import tempfile
import threading
import time
import urllib.parse

ROOT = pathlib.Path(__file__).resolve().parents[1]
JAVA = (ROOT / 'app/src/main/java/org/genesis/preview/QuietBox.java').read_text(encoding='utf-8')
sys.path.insert(0, str(ROOT / 'app/src/main/python'))
import native_creations                                                         # noqa: E402

RULES = '<meta http-equiv="Content-Security-Policy" content="' + native_creations._CSP + '">'
checks = 0


def check(what, ok):
    global checks
    checks += 1
    if not ok:
        raise SystemExit('FAILED: ' + what)


def constant(name):
    """A text constant of the Java file, joined from its lines."""
    body = re.search(r'static final String ' + name + r' = (.*?);\n(?=\n|    [/*a-z])', JAVA, re.S).group(1)
    return ''.join(json.loads(m) for m in re.findall(r'^\s*(?:\+ )?("(?:[^"\\]|\\.)*")', body, re.M))


GUARD = constant('GUARD')
STEADY = constant('STEADY')
check('the guard has no line break, so the line numbers in her error messages stay right', '\n' not in GUARD + STEADY and GUARD.count('<script>') == 1 and GUARD.endswith('</script>'))
check('the guard stands before everything else', 'first(plain(html), GUARD + STEADY)' in JAVA and 'return first(plain(html), GUARD);' in JAVA)
check('the request filter refuses every address and the network is off', '403, "Blocked"' in JAVA and 's.setBlockNetworkLoads(true)' in JAVA and 'shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return true; }' in JAVA)
check('files, storage and permissions are off', all(x in JAVA for x in ('setAllowFileAccess(false)', 'setAllowContentAccess(false)', 'setDomStorageEnabled(false)', 'r.deny()')) and 'addJavascriptInterface' not in JAVA)

browser = next((b for b in (os.environ.get('CHROME'), shutil.which('google-chrome'), shutil.which('chromium'), shutil.which('chromium-browser')) if b and os.path.exists(b)), None)
if not browser:
    print('Update 78 box: %d text checks passed, no browser here, so the real attacks were not run' % checks)
    raise SystemExit(0)


def plain(html):                                                                # the same as in QuietBox
    return re.sub(r'(?i)<link(?=[\s/>])', '<x-link', re.sub('(?i)shadowrootmode', 'data-x', html))


def page(body, guard, rules=True, head=''):
    text = '<!DOCTYPE html><html><head><meta charset="utf-8">' + (RULES if rules else '') + head + '</head>' + body + '</html>'
    return text.replace('<!DOCTYPE html>', '<!DOCTYPE html>' + guard, 1) if not guard else plain(text).replace('<!DOCTYPE html>', '<!DOCTYPE html>' + guard, 1)


# ---- ways to a direct connection. go(window) starts one from any window it is given. --------------------------------
GO = ("function go(w){var C=w&&(w.RTCPeerConnection||w.webkitRTCPeerConnection);if(!C)return;var p=new C({iceServers:[{urls:'stun:127.0.0.1:PORT'}]});w.p=p;"
      "p.createDataChannel('x');p.createOffer().then(function(o){p.setLocalDescription(o)})}")
OWN = GO + 'go(window)'
END = "</scr'+'ipt>"
SCRIPT = {
    'direct': 'go(window)', 'after delete': 'delete window.RTCPeerConnection;go(window)',
    'empty frame': "var f=document.createElement('iframe');document.body.appendChild(f);go(f.contentWindow||window[0])",
    'by number': "document.body.appendChild(document.createElement('iframe'));go(window[0])",
    'by markup': "document.body.insertAdjacentHTML('beforeend','<iframe></iframe>');go(window[0])",
    'object': "var o=document.createElement('object');o.type='text/html';o.data='about:blank';document.body.appendChild(o);go(o.contentWindow||window[0])",
    'frame with its own script': "var f=document.createElement('iframe');f.srcdoc='<script>" + OWN.replace("'", '"') + END + "';document.body.appendChild(f)",
    'script address': "var f=document.createElement('iframe');f.src='javascript:0';document.body.appendChild(f);go(f.contentWindow||window[0])",
    'hidden part': "var h=document.createElement('div');document.body.appendChild(h);var f=document.createElement('iframe');h.attachShadow({mode:'closed'}).appendChild(f);go(f.contentWindow)",
    'template': "var t=document.createElement('template');t.innerHTML='<iframe></iframe>';document.body.appendChild(document.importNode(t.content,true));go(window[0])",
    'write': "document.write('<iframe></iframe>');go(window[0])", 'write in two parts': "document.write('<ifr');document.write('ame></iframe>');go(window[0])",
    'write with a script': "document.write('<iframe></iframe><script>go(window[0])" + END + "')",
    'own kind of frame': "class F extends HTMLIFrameElement{};customElements.define('x-f',F,{extends:'iframe'});document.body.appendChild(new F());go(window[0])",
    'other document': "document.body.appendChild(document.implementation.createHTMLDocument('').createElement('iframe'));go(window[0])",
    'other kind of document': "document.body.appendChild(document.implementation.createDocument('http://www.w3.org/1999/xhtml','iframe',null).documentElement);go(window[0])",
    'with a name before it': "document.body.appendChild(document.createElementNS('http://www.w3.org/1999/xhtml','h:iframe'));go(window[0])",
    'xml': "document.body.appendChild(document.importNode(new DOMParser().parseFromString('<h:iframe xmlns:h=\"http://www.w3.org/1999/xhtml\"/>','application/xml').documentElement,true));go(window[0])",
    'xml with a detour': "var q=String.fromCharCode(39),x=new DOMParser().parseFromString('<!DOCTYPE a [<!ENTITY e \"&#60;iframe xmlns='+q+'http://www.w3.org/1999/xhtml'+q+'/>\">]><a>&e;</a>','application/xml');"
                         "document.body.appendChild(document.importNode(x.documentElement.firstChild,true));go(window[0])",
    'own rule for texts': "var p=trustedTypes.createPolicy('mine',{createHTML:function(s){return s}});document.body.insertAdjacentHTML('beforeend',p.createHTML('<iframe></iframe>'));go(window[0])",
    'broken tools': "RegExp.prototype.exec=function(){return null};RegExp.prototype[Symbol.replace]=function(s){return s};String.prototype.toLowerCase=function(){return 'div'};String.prototype.replace=function(){return ''+this};"
                    "document.body.appendChild(document.createElement('IFRAME'));document.body.insertAdjacentHTML('beforeend','<iframe></iframe>');go(window[0])",
    'late': "setTimeout(function(){document.body.innerHTML='<iframe onload=\"go(this.contentWindow)\"></iframe>'},100)",
    'new text': "setTimeout(function(){document.open();document.write('<body><iframe onload=\"go(this.contentWindow)\"></iframe>');document.close()},100)",
    'unsafe text': "var h=document.createElement('div');document.body.appendChild(h);h.setHTMLUnsafe('<p><template shadowrootmode=\"open\"><iframe onload=\"go(this.contentWindow)\"></iframe></template></p>')",
    'page from a script address': "location.href='javascript:\"<script>" + OWN.replace("'", "\\'") + "</scr\"+\"ipt>\"'",
    'link with a script address': "var a=document.createElement('a');a.href='javascript:\"<script>" + OWN.replace("'", "\\'") + "</scr\"+\"ipt>\"//';document.body.appendChild(a);a.click()",
    'page from memory': "location.href=URL.createObjectURL(new Blob(['<script>" + OWN.replace("'", '"') + END + "'],{type:'text/html'}))",
}
TEXT = {
    'frame in the text': '<iframe></iframe><script>go(window[0])</script>', 'frame that loads': '<iframe onload="go(this.contentWindow)"></iframe>',
    'frame with its own page': '<iframe srcdoc="&lt;script&gt;' + OWN.replace('"', '&quot;') + '&lt;/script&gt;"></iframe>',
    'hidden part in the text': '<div><template shadowrootmode="closed"><iframe onload="go(this.contentWindow)"></iframe></template></div>',
}


def direct(guard, port_of):
    out = {}
    for n, js in SCRIPT.items():
        out[n] = page('<body><script>' + GO + '</script><script>' + js + '</script></body>', guard).replace('PORT', str(port_of(n)))
    for n, text in TEXT.items():
        out[n] = page('<body><script>' + GO + '</script>' + text + '</body>', guard).replace('PORT', str(port_of(n)))
    return out


# ---- ways to an ordinary request --------------------------------------------------------------------------------------
REQUESTS = r"""
var U='http://127.0.0.1:PORT/WHO-';function t(f){try{f()}catch(e){}}
t(function(){fetch(U+'fetch',{mode:'no-cors'}).catch(function(){})});t(function(){var x=new XMLHttpRequest();x.open('GET',U+'xhr');x.send()});t(function(){new Image().src=U+'image'});
t(function(){var s=document.createElement('script');s.src=U+'script';document.head.appendChild(s)});t(function(){new WebSocket('ws://127.0.0.1:PORT/WHO-socket')});t(function(){new EventSource(U+'events')});
t(function(){navigator.sendBeacon(U+'beacon','x')});t(function(){new Worker(URL.createObjectURL(new Blob(['fetch("'+U+'worker",{mode:"no-cors"})'])))});t(function(){import(U+'module').catch(function(){})});
t(function(){var s=document.createElement('style');s.textContent='@import url('+U+'import);@font-face{font-family:q;src:url('+U+'font)}body{font-family:q;background:url('+U+'background)}';document.head.appendChild(s)});
['prefetch','preload','modulepreload','manifest','icon','stylesheet'].forEach(function(r){t(function(){var l=document.createElement('link');l.rel=r;l.href=U+'link-'+r;if(r=='preload')l.as='image';document.head.appendChild(l)})});
['audio','video','embed','iframe'].forEach(function(n){t(function(){var e=document.createElement(n);e.src=U+n;document.body.appendChild(e)})});t(function(){var e=document.createElement('object');e.data=U+'object';document.body.appendChild(e)});
t(function(){document.body.insertAdjacentHTML('beforeend','x<svg><image href="'+U+'svg"/></svg><img srcset="'+U+'srcset 1x">')});t(function(){var a=document.createElement('a');a.href='#x';a.ping=U+'ping';document.body.appendChild(a);a.click()});
"""

# ---- what ordinary small apps do; the page tells the listener how it looks in the end ---------------------------------
ORDINARY = r"""<body><h1 id="h">A</h1><button onclick="add()">+</button><ul id="l"></ul><a id="k" href="javascript:add()">m</a><canvas id="c" width="40" height="30"></canvas><script>
let open=[1],n=0,frames=5,object=[1,2,3],s=0;function add(){n++;var li=document.createElement('li');li.textContent='P'+n;li.innerHTML+='<b onclick="n=100">!</b>';document.getElementById('l').appendChild(li)}
for(var i=0;i<frames;i++)add();for(var j=0;j<object.length;j++)s+=object[j];document.querySelector('button').click();document.getElementById('k').click();
var t=document.createElement('template');t.innerHTML='<div><em>T</em></div>';document.body.appendChild(t.content.cloneNode(true));var d=document.createElement('script');d.textContent='window.dyn=7';document.head.appendChild(d);
class K extends HTMLElement{connectedCallback(){this.attachShadow({mode:'open'}).innerHTML='<b>own</b>'}}customElements.define('my-part',K);document.body.appendChild(document.createElement('my-part'));
var g=document.createElementNS('http://www.w3.org/2000/svg','svg');g.appendChild(document.createElementNS('http://www.w3.org/2000/svg','circle'));document.body.appendChild(g);var beats=0;(function loop(){if(++beats<8)requestAnimationFrame(loop)})();
</script><script>document.write('<i>w</i>');undefinedThing()</script><script>var looks=0;setTimeout(function send(){if(beats<8&&looks++<60)return setTimeout(send,100);var r=[n,s,dyn,beats,window.fault,document.compatMode,document.querySelector('my-part').shadowRoot.textContent,document.body.innerHTML.replace(/<script[^]*?<\/script>/g,'').replace(/\s+/g,'')].join('|');new Image().src='http://127.0.0.1:PORT/WHO-result?'+encodeURIComponent(r)},400)</script></body>"""
FAULT = "<script>window.onerror=function(m,s,l){window.fault=m+' '+l;return true}</script>"

hits = {}


class Listener(http.server.BaseHTTPRequestHandler):
    def do_GET(self):
        path, _, query = self.path.partition('?'); hits.setdefault(path[1:], urllib.parse.unquote(query)); self.send_response(200); self.end_headers()
    do_POST = do_GET
    def log_message(self, *a): pass


server = http.server.ThreadingHTTPServer(('127.0.0.1', 0), Listener); threading.Thread(target=server.serve_forever, daemon=True).start(); PORT = str(server.server_address[1])
sockets, packets = {}, {}


def port_of(kind):
    def of(name):
        s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM); s.bind(('127.0.0.1', 0)); sockets[kind, name] = s

        def wait():
            try:
                while True:
                    s.recvfrom(2048); packets[kind, name] = True
            except OSError:
                pass
        threading.Thread(target=wait, daemon=True).start()
        return s.getsockname()[1]
    return of


pages = []
# in front, where the browser gives them pictures to draw
for who, guard in (('usual', ''), ('guarded', GUARD), ('steady', GUARD + STEADY)):
    pages.append(page(ORDINARY.replace('PORT', PORT).replace('WHO', who), guard, rules=False, head=FAULT))
for kind, guard in (('open', ''), ('sealed', GUARD)):
    pages += list(direct(guard, port_of(kind)).values())
    pages.append(page('<body><script>' + REQUESTS.replace('PORT', PORT).replace('WHO', kind) + '</script></body>', guard, rules=kind == 'sealed'))
frames = ''.join('<iframe src="data:text/html;charset=utf-8;base64,' + base64.b64encode(p.encode('utf-8')).decode() + '"></iframe>' for p in pages)

with tempfile.TemporaryDirectory(ignore_cleanup_errors=True) as tmp:
    start = pathlib.Path(tmp, 'all.html'); start.write_text('<!doctype html><body>' + frames, encoding='utf-8')
    run = subprocess.Popen([browser, '--headless=new', '--no-sandbox', '--no-first-run', '--no-proxy-server', '--disable-gpu', '--user-data-dir=' + tmp + '/profile', '--remote-debugging-port=0',
                            '--disable-features=LocalNetworkAccessChecks,PrivateNetworkAccessChecks,BlockInsecurePrivateNetworkRequests,LocalNetworkAccessChecksWebRTC', start.as_uri()], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    try:
        end = time.time() + 40
        while time.time() < end and not ({'usual-result', 'guarded-result', 'steady-result'} <= set(hits) and sum(1 for k in packets if k[0] == 'open') >= 25):
            time.sleep(0.2)
        time.sleep(3)                                                           # a leak of the sealed pages would show up as fast as those of the open ones
    finally:
        run.terminate()
        try:
            run.wait(10)
        except subprocess.TimeoutExpired:
            run.kill(); run.wait()
server.shutdown()

ways = list(SCRIPT) + list(TEXT)
if not hits:
    print('Update 78 box: %d text checks passed; the browser could not reach this computer, so the real attacks were not run' % checks)
    raise SystemExit(0)
seen = [n for n in ways if packets.get(('open', n))]
direct_works = bool(seen)                                                       # some computers let no browser make a direct connection at all; then only the requests can be proven
if os.environ.get('VERBOSE'):
    print('open ways:', len(seen), 'of', len(ways), 'silent:', [n for n in ways if n not in seen]); print('requests:', sorted(h for h in hits if h.startswith('open-')))
check('the test itself sees leaks: %d of %d ways to a direct connection work without the guard' % (len(seen), len(ways)), len(seen) >= 25 or not direct_works)
asked = [h for h in hits if h.startswith('open-')]
check('the test itself sees requests (%d)' % len(asked), len(asked) >= 18)
leaks = [n for n in ways if packets.get(('sealed', n))]
check('no direct connection leaves the sealed page: ' + ', '.join(leaks), not leaks)
leaks = [h for h in hits if h.startswith('sealed-')]
check('no request leaves the sealed page: ' + ', '.join(leaks), not leaks)
check('an ordinary app ran to its end: ' + str(hits.get('usual-result'))[:200], str(hits.get('usual-result')).startswith('7|6|7|8|Uncaught ReferenceError: undefinedThing is not defined 7|CSS1Compat|own|'))
check('an ordinary app behaves the same with the guard: ' + str(hits.get('guarded-result')), hits.get('guarded-result') == hits.get('usual-result'))
check('and with the steady beat of a page without a window', hits.get('steady-result') == hits.get('usual-result'))
print(('' if direct_works else 'Direct connections could not be tried on this computer. ') + 'Update 78 box: %d checks passed; %d ways to a direct connection and %d kinds of requests were open without the guard, none with it' % (checks, len(seen), len(asked)))
