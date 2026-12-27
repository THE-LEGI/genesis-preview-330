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
import native_appcheck                                                          # noqa: E402
import native_creations                                                         # noqa: E402
import native_phone                                                             # noqa: E402
import native_workshop                                                          # noqa: E402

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
PRESS = constant('PRESS')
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

# ---- apps with a fault behind a button. The driver presses as QuietBox does and tells what it saw. -------------------
APPS = {
    'good': '<h1>T</h1><input type="number" id="a"><select id="s"><option>x<option>y</select><button onclick="go()">Add  up</button><p id="o"></p><script>var got=[];document.getElementById("a").addEventListener("input",function(e){got.push(e.target.value)});'
            'document.getElementById("s").onchange=function(e){got.push(e.target.value)};function go(){got.push("go");document.getElementById("o").textContent=got.join()}</script>',
    'broken': '<button id="one" onclick="fine=1">One</button><button onclick="nothing.here()">Two</button><div role="button" onclick="setTimeout(function(){later.on()},10)">Three</div><button disabled onclick="no.no()">Off</button><button style="display:none" onclick="no.no()">Hidden</button>',
    'empty': '<div onclick="document.body.innerHTML=\'\'">Clear</div>',
    'nothing': '<p>Only a text.</p>',
    'names': '<button aria-label="Start the clock" onclick="this.remove()">&#9654;</button><input type="submit" value="Send"><input type="checkbox" id="done"><label><input type="checkbox"> With sugar</label><details><summary>More</summary>x</details>',
}
CATCH = '<script>window.__genesisErr=[];window.onerror=function(m,s,l){if(window.__genesisErr.length<8)window.__genesisErr.push(String(m));return true};</script>'


# The watcher of native_appcheck. Everything in "lively" does something, each in its own way; the others hold a fault that brings no error.
WATCHED = {
    'lively': '<canvas id="c" width="40" height="40"></canvas><p id="o">0</p><input id="i" value="a"><div id="l" style="height:40px;overflow:auto"><p style="height:400px">x</p></div>'
              '<button id="back">Back</button><button id="next">Next</button><button id="draw">Draw</button><button id="tone">Tone</button><button id="noise">Noise</button><button id="late">Late</button><button id="type">Type</button>'
              '<button id="aim">Aim</button><button id="look">Look</button><button id="roll">Roll</button><button id="down">Down</button><button id="touch">Touch</button><button id="drag">Drag</button><button id="file">File</button>'
              '<div role="button" id="role">Role</div><div id="tile">Tile</div><p id="quiet">Quiet</p><script>\nconst $=n=>document.getElementById(n),on=(n,f,t)=>$(n).addEventListener(t||"click",f);let page=0,ac=new AudioContext(),log="";'
              'on("back",()=>{if(page>0){page--;$("o").textContent=page}});on("next",()=>{page++;$("o").textContent=page});on("draw",()=>$("c").getContext("2d").fillRect(1,1,9,9));on("tone",()=>{const s=ac.createOscillator();s.connect(ac.destination);s.start()});'
              'on("noise",()=>{const s=ac.createBufferSource();s.buffer=ac.createBuffer(1,99,44100);s.connect(ac.destination);s.start()});on("late",()=>setTimeout(()=>{log+="late"},400));on("type",()=>{$("i").value="b"});on("aim",()=>$("i").focus());'
              'on("look",()=>document.body.classList.toggle("x"));on("roll",()=>{$("l").scrollTop=90});on("down",()=>{$("c").getContext("2d").clearRect(0,0,9,9)},"pointerdown");on("touch",e=>{e.preventDefault();$("o").textContent="t"+e.touches.length},"touchstart");'
              'on("drag",e=>{e.target.setPointerCapture(e.pointerId);$("o").textContent="d"},"pointerdown");on("file",()=>{log+=URL.createObjectURL(new Blob(["x"],{type:"text/plain"}))});on("role",()=>{$("o").textContent="r"});on("tile",()=>{$("tile").textContent="Tile "});</script>',
    'dead': '<button onclick="send()">Submit</button><button onclick="document.getElementById(\'o\').textContent=1">Works</button><button onclick="mark(2)">Red</button><p id="o"></p><div id="d">Tile</div><script>\nlet chosen=null,colour=0;function send(){if(!chosen)return;document.getElementById("o").textContent=chosen}'
            'function mark(n){colour=n}document.getElementById("d").addEventListener("click",()=>{colour=0});</script>',
    'field': '<button onclick="check(0)">Paris</button><p id="o"></p><script>\nconst list=[{q:"x",right:0}];\nfunction check(i){document.getElementById("o").textContent=i===list[0].answer?"yes":"no"}\n'
             'const zone=Intl.DateTimeFormat().resolvedOptions().timeZone,parts=new Intl.NumberFormat("de").formatToParts(1)[0].type,m="a1".match(/(?<year>\\d)/).groups.year,v=new Map([[1,2]]).entries().next().value,u=document.body.style.userSelect,h=[1].at(0).toFixed(1).padStart(3);</script>',
    'poor': '<canvas id="week" width="70" height="40"></canvas><canvas id="fine" width="70" height="40"></canvas><p id="o"></p><input id="i"><button onclick="more()">More</button><script>\nlet list=[{day:"Mon",value:3}],sum;function more(){sum+=2;document.getElementById("o").textContent=sum+" glasses, "+list[0].amount;'
            'const g=document.getElementById("week").getContext("2d");list.forEach((x,i)=>g.fillRect(i*9,40-x,9,x));document.getElementById("fine").getContext("2d").fillRect(1,1,9,9)}</script>',
    'game': '<canvas id="c" width="70" height="40"></canvas><button id="go">Start</button><button id="stop">Pause</button><button id="help">Help</button><script>\nlet run=false,hint=0;const g=document.getElementById("c").getContext("2d");'
            '(function frame(){if(run)g.fillRect(Math.random()*60,1,9,9);requestAnimationFrame(frame)})();document.getElementById("go").onclick=()=>{run=true};document.getElementById("stop").onclick=()=>{run=!run};document.getElementById("help").onclick=()=>{hint++};</script>',
    'paint': '<canvas id="sheet" width="70" height="40"></canvas><button onclick="document.title=\'undefined\'">Clear</button><script>\ndocument.getElementById("sheet").addEventListener("pointermove",e=>{});</script>',
}


def watched(name, body):
    page = native_appcheck.tried('<html><head><meta charset="utf-8">' + CATCH + '</head><body style="background:#fff">' + body + '</body></html>', CATCH, 'en')
    head, tail = page.split('<head>', 1); return driven(name, '').split('<html>', 1)[0] + head + '<head>' + tail.replace('</body>', driver(name) + '</body>')


def driver(name, tell='o?o.textContent:""'):
    return ('<script>addEventListener("load",function(){var out=[],i=0;(function next(){var r=JSON.parse(' + PRESS + 'i++));out.push([r.k===undefined?null:r.k,r.e.length,r.b]);'
            'if(r.k!==undefined&&i<60)return Promise.resolve().then(function(){setTimeout(next,70)});var o=document.getElementById("o");new Image().src="http://127.0.0.1:' + PORT + '/press-' + name + '?"+encodeURIComponent(JSON.stringify({s:out,e:r.e,o:' + tell + '}))})()});</script>')


def driven(name, body):
    return '<!DOCTYPE html>' + GUARD.replace('<meta http-equiv="Content-Security-Policy" content="require-trusted-types-for \'script\'; trusted-types default">', '') + STEADY + '<html><head><meta charset="utf-8">' + CATCH + '</head><body>' + body + driver(name) + '</body></html>'


# Pages as a small model writes them, for a wide screen with a keyboard, on a screen of 384 x 700 points (native_phone): style, body, script, what was asked for,
# and what is told at the end.
SIDES = '[].every.call(document.querySelectorAll("%s"),function(b){var r=Element.prototype.getBoundingClientRect.call(b);return r.left>=-1&&r.right<=385})'
MANY = 'for(let i=0;i<14;i++){const b=document.createElement("button");b.textContent="Button "+i;b.onclick=()=>{b.textContent+="!"};document.getElementById("l").append(b)}'
PHONE = {
    'dim': ('body{background:#1a1a1a}.card{background:#333}button{background:#222;color:#000}#go{background:#ffeb3b}input{background:#111}', '<h1>Title</h1><div class="card">In a card <b>bold</b></div><button>One</button><button>Two</button><button id="go">Go</button><input id="i" value="abc"><p id="o"></p>',
            'document.querySelectorAll("button").forEach(b=>b.onclick=()=>{document.getElementById("o").textContent+=b.textContent});', 'colours', '[].map.call(document.querySelectorAll("h1,.card,b,button,input"),function(e){return getComputedStyle(e).color.replace(/[^0-9,]/g,"")}).join(" ")'),
    'row': ('body{background:#111;color:#fff;display:flex;justify-content:center;align-items:center;height:100vh;margin:0}button{padding:20px;font-size:24px}', ''.join('<button>%s</button>' % x for x in ('Coin', 'Jump', 'Laser', 'Explosion', 'Win', 'Lose')) + '<p id="o"></p>',
            'document.querySelectorAll("button").forEach(b=>b.onclick=()=>{document.getElementById("o").textContent+=b.textContent[0]});', 'sounds', SIDES % 'button'),
    'cells': ('body{background:#111;color:#fff}.board{display:grid;grid-template-columns:repeat(8,60px)}.cell{height:60px;border:1px solid #555}', '<div class="board" id="b"></div>',
              'for(let i=0;i<16;i++){const c=document.createElement("div");c.className="cell";c.textContent=i;c.onclick=()=>{c.textContent+="x"};document.getElementById("b").append(c)}', 'a board', SIDES % '.cell'),
    'tall': ('body{background:#111;color:#fff;margin:0;height:100vh;display:flex;flex-direction:column;align-items:center;justify-content:center}button{display:block;height:60px;margin:10px;flex:none}', '<h1>Top line</h1><div id="l"></div>', MANY, 'buttons', 'document.querySelector("h1").getBoundingClientRect().top+scrollY>=0'),
    'under': ('body{background:#111;color:#fff;overflow:hidden}button{display:block;height:60px;margin:10px}', '<div id="l"></div>', MANY, 'buttons', '[getComputedStyle(document.documentElement).overflowY,document.documentElement.scrollHeight>innerHeight]'),
    'lost': ('body{background:#111;color:#fff}', '<p id="q">Capital of France?</p>', 'const list=["Paris","Rome"].map(x=>{const b=document.createElement("button");b.textContent=x;b.onclick=()=>{document.getElementById("q").textContent=x};return b});', 'a quiz', '0'),
    'bare': ('body{background:#111;color:#fff}', '<p>Capital of France?</p>', 'let points=0;', 'a quiz', '0'),
    'page': ('body{background:#111;color:#fff}', '<p id="o">Tap anywhere</p>', 'let n=0;document.onclick=()=>{document.getElementById("o").textContent=++n};', 'a game', '0'),
    'clock': ('body{background:#111;color:#fff}', '<p id="t">12:00</p>', 'let hours=12;', 'show the time', '0'),
    'keys': ('body{background:#111;color:#fff}', '<canvas id="c" width="300" height="200"></canvas><p id="o"></p>', 'const g=document.getElementById("c").getContext("2d");g.fillStyle="#f00";g.fillRect(1,1,20,20);let down="";\n'
             'document.addEventListener("keydown",e=>{if(e.key==="ArrowLeft"||e.keyCode===39||e.code==="Space")down+=e.key+e.code+e.keyCode+e.which+";"});document.addEventListener("keyup",e=>{down+="-"});document.addEventListener("click",()=>{down+="CLICK"});', 'a game', '[down,innerHeight<700,document.querySelectorAll("[data-keys] [role=button]").length]'),
    'finger': ('body{background:#222;color:#eee;margin:0}', '<canvas id="c" width="768" height="600"></canvas>', 'const c=document.getElementById("c"),g=c.getContext("2d"),at=[];g.fillStyle="#fc0";g.fillRect(600,300,60,60);const put=(x,y)=>at.push(Math.round(x)+","+Math.round(y));\n'
               'c.addEventListener("click",e=>{const r=c.getBoundingClientRect();put(e.clientX-r.left,e.clientY-r.top);put(e.offsetX,e.offsetY);put(e.pageX-c.offsetLeft,e.pageY-c.offsetTop)});c.addEventListener("touchstart",e=>{const r=c.getBoundingClientRect();put(e.touches[0].clientX-r.left,e.touches[0].clientY-r.top)});\n'
               'addEventListener("load",()=>{c.dispatchEvent(new MouseEvent("click",{clientX:320,clientY:160,bubbles:true}));c.dispatchEvent(new TouchEvent("touchstart",{touches:[new Touch({identifier:1,target:c,clientX:320,clientY:160})]}))});', 'a game', 'at.join(" ")'),
    'hides': ('body{background:#111;color:#fff}.card{display:inline-block;width:70px;height:70px;background:#336;color:#336}.card.open{background:#eee;color:#111}.strip{display:flex;overflow-x:auto}.strip button{flex:none;width:150px}.menu{position:fixed;left:-250px;width:240px}',
              '<div class="menu"><button onclick="more()">Entry</button></div><div class="strip"><button onclick="more()">1a</button><button onclick="more()">2a</button><button onclick="more()">3a</button><button onclick="more()">4a</button></div><p id="o">0</p>',
              'let n=0;function more(){document.getElementById("o").textContent=++n}["A","B"].forEach(x=>{const b=document.createElement("div");b.className="card";b.textContent=x;b.addEventListener("click",()=>b.classList.toggle("open"));document.body.append(b)})', 'a memory game', '0'),
    'light': ('body{background:#fff;font-family:serif}.btn{background:#1976d2;color:#fff;border:0;padding:12px}', '<h1>Notes</h1><button class="btn">Add</button><ul id="l"></ul>', 'let n=0;document.querySelector(".btn").onclick=()=>{const l=document.createElement("li");l.textContent="Note "+(++n);document.getElementById("l").append(l)}', 'notes',
              '[getComputedStyle(document.body).fontFamily,getComputedStyle(document.querySelector(".btn")).padding,getComputedStyle(document.body).backgroundColor]'),
    'sky': ('body{margin:0}#hud{position:absolute;top:10px;left:10px;font-size:24px}', '<canvas id="c" width="384" height="600"></canvas><div id="hud">Points: 0</div>', 'const g=document.getElementById("c").getContext("2d");g.fillStyle="#87ceeb";g.fillRect(0,0,384,600);const best={};g.fillText("Best: "+best.points,50,90);let n=0;document.getElementById("c").onclick=()=>{hud.textContent="Points: "+(++n)}', 'a game',
            '[getComputedStyle(hud).color,getComputedStyle(document.documentElement).backgroundColor]'),
    'world': ('body{background:#111;color:#fff}', '<canvas id="p" width="100%" height="100%"></canvas><button id="b">Drop</button>', 'const world=physics("p");let ticks=0,hits=0;world.gravity=1;const floor=world.platform(180,500,360,20);const ball=world.circle(60,40,12,"#f80");world.rect(200,40,30,30,"#08f");world.onHit(()=>{hits++});\n'
              'world.loop(()=>{ticks++;for(const o of world.objects)if(o.y>9000)world.remove(o)});world.draw(g=>{g.fillText("x",9,9)});document.getElementById("b").onclick=()=>world.circle(90,40,10,"red");', 'falling balls', '[document.getElementById("p").width,world.objects.length>=3,world.balls.length>=3,ticks>0]'),
    # a layer that catches every tap, cards that are only a line, a function that is named and never called
    'layer': ('body{background:#111;color:#fff}.card{width:100%;height:100%;border:2px solid #444}#game{display:flex;flex-wrap:wrap}#party{position:fixed;top:0;left:0;width:100%;height:100%;z-index:9}', '<div id="party"></div><p id="o">0</p><div id="game"></div>',
              'let n=0;function flip(){document.getElementById("o").textContent=++n}for(let i=0;i<8;i++){const card=document.createElement("div");card.className="card";card.addEventListener("click",()=>flip);document.getElementById("game").append(card)}', 'a memory game',
              '(function(b){var r=b.getBoundingClientRect();return [r.width>60&&Math.abs(r.width-r.height)<2,document.elementFromPoint(r.left+9,r.top+9)===b,document.querySelectorAll(".card")[4].getBoundingClientRect().top>r.top,document.getElementById("o").textContent]})(document.querySelector(".card"))'),
    'dialog': ('body{background:#111;color:#fff}.over{position:fixed;top:0;left:0;width:100%;height:100%;background:#000}', '<button id="a">Under</button><div class="over"><button id="go">Start</button></div><p id="o">0</p>', 'let n=0;["a","go"].forEach(k=>{document.getElementById(k).onclick=()=>{document.getElementById("o").textContent=++n}});', 'a game', '0'),
    'anywhere': ('body{background:#111;color:#fff}#start{position:fixed;top:0;left:0;width:100%;height:100%;background:#000}', '<button id="a">Under</button><div id="start">Tap anywhere</div><canvas id="c" width="9" height="9"></canvas><p id="o">0</p>',
                 'let n=0;document.addEventListener("pointerdown",()=>{document.getElementById("start").style.display="none"});document.getElementById("a").onclick=()=>{document.getElementById("o").textContent=++n};', 'a game', '[document.getElementById("c").getContext("webgl")!==null||document.createElement("canvas").getContext("webgl")===null]'),
    'tiles': ('body{background:#111;color:#fff}.k,.m{width:60px;height:60px}', '<p id="o">0</p>', 'let n=0,last=null;["A","B"].forEach(x=>{for(const kind of ["k","m"]){const t=document.createElement("div");t.className=kind;t.textContent=x+kind;t.addEventListener("click",()=>{last=t;if(kind==="m"&&x==="B")document.getElementById("o").textContent=++n});document.body.append(t)}});', 'tiles', '0'),
    # answers that are made and never shown, a box used like a sound file, a parameter that hides a ready function: all put right before the first look
    'answers': ('body{background:#111;color:#fff}.choice{padding:12px}', '<div id="question"></div><div class="choices" id="choices"></div><div id="sound"></div><p id="o">0</p>',
                'let n=0,round=0;const kept=[],rounds=[["Paris","London"],["Rome","Milan"]];const played=[];const old=__gen.sound,beep=document.getElementById("sound");function show(){for(let i=0;i<2;i++){const choice=document.createElement("div");choice.className="choice";choice.textContent=rounds[round%2][i];choice.addEventListener("click",()=>{tone("C4");beep.play();document.getElementById("o").textContent=++n;round++;show()});kept[i]=choice}}\n'
                'function tone(note){note("C4",.1);note("coin")}\nshow();', 'a quiz', '(function(l){return [l.length,l.map(function(x){return x.textContent}).join(","),document.getElementById("o").textContent]})([].slice.call(document.querySelectorAll("#choices .choice")))'),
    # a field that the script reads and that the page never has
    'missing': ('body{background:#111;color:#fff}', '<div class="box"><p id="t">00:00</p><button onclick="setAlarm()">Set</button></div>', 'let set=0;function setAlarm(){const minutesInput=document.getElementById("minutes");const n=parseInt(minutesInput.value);if(isNaN(n)){alert("Please enter a number.");return}document.getElementById("t").textContent=n+":00"}', 'a timer',
              '[document.getElementById("minutes").type,document.getElementById("t").textContent!=="00:00",document.getElementById("minutes").nextElementSibling.textContent]'),
    'class': ('.key{width:50px;height:150px}body{background:#111;color:#fff}', '<h1>Piano</h1>', 'document.querySelectorAll(".key").forEach(k=>{k.onclick=()=>note("C4")});document.querySelectorAll(".open").forEach(k=>k.classList.remove("open"));', 'a piano', '0'),
    'ground': ('body{background:#111;color:#fff}', '<canvas id="p"></canvas>' + ''.join('<button onclick="this.textContent+=1">%s</button>' % x for x in 'abcdef'), 'const world=physics("p"),c=document.getElementById("p");world.gravity(0,0);const one=world.ball(100,100,30,"#ff0000"),two=world.ball(250,100,30,"ball");world.paint(g=>{g.fillStyle="white";g.fillRect(0,0,world.width,world.height)});'
               'const at=(x,y)=>[...c.getContext("2d").getImageData(x,y,1,1).data].slice(0,3).join(",");', 'falling balls', '[c.width,c.height,at(85,85),at(235,85),at(20,300)]'),
    'pen': ('', '<canvas id="c" width="300" height="300"></canvas><p>Draw something</p>', 'const c=document.getElementById("c"),g=c.getContext("2d");let on=false;c.addEventListener("pointerdown",e=>{on=true;g.moveTo(e.offsetX,e.offsetY)});c.addEventListener("pointermove",e=>{if(on){g.lineTo(e.offsetX,e.offsetY);g.stroke()}});', 'a drawing app', '0'),
    'night': ('#hud{position:absolute;top:20px;left:20px}', '<canvas id="g" width="300" height="300"></canvas><div id="hud">Points</div>', 'const g=document.getElementById("g").getContext("2d");g.fillRect(200,200,40,40);g.beginPath();g.arc(150,150,20,0,7);g.fill();', 'a picture', '[getComputedStyle(hud).color]'),
}
# the style rules that the watcher finds by itself, and that the finished page keeps
RULED = {'layer': 'div.card{flex:0 0 22%;height:auto;aspect-ratio:1}#party{pointer-events:none}', 'pen': 'html{background:#111}body{color:#fff}#c{background:#fafafa}', 'night': 'html{background:#111}body{color:#fff}#g{background:#fafafa}#hud{color:#111}',
         'dim': 'body{color:#fff}button{color:#fff}#go{color:#111}', 'row': 'body{flex-wrap:wrap}', 'cells': 'div.board{grid-template-columns:repeat(8,minmax(0,1fr))}', 'tall': 'body{height:auto;min-height:100vh}',
         'under': 'html,body{overflow:auto;height:auto;min-height:100%;touch-action:manipulation}', 'sky': 'html{background:#111}body{color:#fff}#hud{color:#111}'}


PHONE.update({n + '-kept': PHONE[n] for n in RULED})


def phoned(name, css, body, js, request, tell):
    text = '<!DOCTYPE html><html><head><meta charset="utf-8"><title>T</title><style>' + css + '</style></head><body>' + body + '<script>\n' + js + '\n</script></body></html>'
    made = native_workshop.app_parse('```html\n' + text + '\n```')['html']
    if name.endswith('-kept'):
        made = native_phone.mend(made, native_phone.told([native_appcheck.SOFT + native_phone.TOLD + RULED[name[:-5]]], native_appcheck.SOFT))
    test = native_appcheck.tried(made, native_workshop._GUARD, 'en', request)
    return plain(test).replace(RULES, '').replace('<!DOCTYPE html>', '<!DOCTYPE html>' + GUARD + STEADY, 1).replace('</body>', driver(name, tell) + '</body>')


# ---- her games, played for two seconds with the guard as Sandbox.play adds it: start, move, tap, answer, open cards. -------
QUIZ = [{'q': 'Which one?', 'options': ['one', 'two', 'three'], 'answer': 1}] * 3
PLAY = ("<script>addEventListener('load',function(){var n=0;document.getElementById('go').click();(function play(){var b=document.querySelector('#quiz button,#grid .card:not(.open)');if(b&&b.offsetParent)b.click();else{"
        "cv.dispatchEvent(new PointerEvent('pointerdown',{clientX:30+n*12,clientY:60}));dispatchEvent(new KeyboardEvent('keydown',{key:n%2?'ArrowUp':'ArrowRight'}))}if(++n<16)return setTimeout(play,120);"
        "var d=g.getImageData(0,0,cv.width||1,cv.height||1).data,drawn=0;for(var i=0;i<d.length;i+=4)if(d[i]||d[i+1]||d[i+2])drawn++;"
        "new Image().src='http://127.0.0.1:PORT/game-NAME?'+encodeURIComponent(JSON.stringify([window.fault||'',drawn>50||document.querySelectorAll('#quiz button,#grid .card').length>2,running||document.getElementById('ot').textContent!==S.title]))})()})</script>")


def played(kind):
    html = native_creations.game_html(native_creations.game_spec({'game': kind, 'questions': QUIZ, 'title': 'Test'})); assert RULES in html
    return GUARD + plain(html).replace(RULES, FAULT).replace('</body>', PLAY.replace('PORT', PORT).replace('NAME', kind) + '</body>')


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
pages += [played(kind) for kind in native_creations.GAMES]
for kind, guard in (('open', ''), ('sealed', GUARD)):
    pages += list(direct(guard, port_of(kind)).values())
    pages.append(page('<body><script>' + REQUESTS.replace('PORT', PORT).replace('WHO', kind) + '</script></body>', guard, rules=kind == 'sealed'))
pages += [driven(n, body) for n, body in APPS.items()] + [watched(n, body) for n, body in WATCHED.items()]
# no sound from a page without a window, and the building blocks of her apps
for n, guard in (('open', GUARD), ('still', GUARD + STEADY)):
    pages.append(page('<body><script>var c=new OfflineAudioContext(1,4410,44100),o=c.createOscillator(),done=false;o.connect(c.destination);o.onended=function(){done=true};o.start();o.stop(.05);c.startRendering().then(function(b){var m=0;b.getChannelData(0).forEach(function(v){m=Math.max(m,Math.abs(v))});'
                      'setTimeout(function(){new Image().src="http://127.0.0.1:' + PORT + '/loud-' + n + '?"+encodeURIComponent(JSON.stringify([m,done]))},300)})</script></body>', guard, rules=False))
BUILT = ('<!DOCTYPE html><html><head><title>Blocks</title></head><body style="background:#123"><canvas id="a" style="width:300px;height:160px"></canvas><canvas id="b" style="width:300px;height:160px"></canvas><canvas id="p" width="300" height="200"></canvas><button onclick="note(\'C4\',.2)">Play</button><script>\n'
         'chart("a","bar",["Mon","Tue"],[3,-5]);new Chart(document.getElementById("b"),{type:"pie",data:{labels:["x","y"],datasets:[{data:[1,3]}]}});sound("coin");confetti();\n'
         'const world=physics("p");let hits=0,edge="";const ball=world.ball(150,30,12,"#f80","ball");world.box(150,150,40,20,"#08f");const gone=world.ball(20,20,5);world.hit((a,b)=>{hits++;if(b.wall)edge=b.name;if(a.wall)edge=a.name});gone.remove();\n'
         'function ink(n){const c=document.getElementById(n),d=c.getContext("2d").getImageData(0,0,c.width,c.height).data;let k=0;for(let i=3;i<d.length;i+=4)if(d[i])k++;return k}\n'
         'let t=0;document.querySelector("button").click();const wait=setInterval(()=>{if(hits<2&&++t<60)return;clearInterval(wait);new Image().src="http://127.0.0.1:' + PORT + '/blocks?"+encodeURIComponent(JSON.stringify({faults:window.__genesisErr,drawn:ink("a"),other:ink("b"),fell:ball.y>60,hits,edge,things:world.things.length,over:document.querySelectorAll("canvas").length-3,own:gone.gone}))},250)\n</script></body></html>')
made = native_workshop.app_parse('```html\n' + BUILT + '\n```')['html']; check('a page gets the blocks it calls', native_workshop.app_source(made) == BUILT and all('data-block="%s"' % n in made for n in ('sound', 'confetti', 'chart', 'physics')))
pages.append(plain(made).replace(RULES, '').replace('<!DOCTYPE html>', '<!DOCTYPE html>' + GUARD + STEADY))
# what she wrote in place of a call: a copy of a ready function, empty functions, and sound files that cannot be there
FILLED = ('<!DOCTYPE html><html><head><title>Filled</title></head><body style="background:#123"><canvas id="a" style="width:300px;height:160px"></canvas><canvas id="b" style="width:300px;height:160px"></canvas><audio id="boom"><source src="boom.wav"></audio>'
          '<div id="inside"></div><button onclick="playSound(\'laser\')">L</button><script>\nconst chart = (id, type, data) => {\n  document.getElementById(id).getContext("2d").fillRect(0, 0, 1, 1);\n};\nfunction playSound(sound) {\n  // placeholder\n}\nfunction playTone(freq, ms) { console.log(freq) }\n'
          'const playWin = () => { /* sound */ };\nfunction showConfetti() { console.log("yay") }\nchart("a", "bar", [3, 5, 2]);chart("b", "pie", [{name: "x", amount: 2}, {name: "y", amount: 5}]);\nchart("nowhere", "line", ["Mon", "Tue"], [1, 2]);chart("nowhere", "line", ["Mon", "Tue"], [1, 3]);chart("inside", "bar", ["a"], [2]);sound("tick");const rows = [];window.__sound = r => rows.push(Math.round(r[2]));\n'
          'document.querySelector("button").click();playTone(440, 200);playWin();new Audio("https://example.org/sounds/big-coin.mp3?x=1").play().then(() => rows.push("played"));document.getElementById("boom").play();sound("strange");showConfetti();\n'
          'function ink(n){const c=document.getElementById(n),d=c.getContext("2d").getImageData(0,0,c.width,c.height).data;let k=0;for(let i=3;i<d.length;i+=4)if(d[i])k++;return k}\n'
          'setTimeout(() => {new Image().src="http://127.0.0.1:' + PORT + '/filled?"+encodeURIComponent(JSON.stringify({faults:window.__genesisErr,drawn:ink("a"),other:ink("b"),free:ink("nowhere"),kept:document.querySelectorAll("#inside canvas").length,rows,over:document.querySelectorAll("canvas").length-4}))},400)\n</script></body></html>')
made = native_workshop.app_parse('```html\n' + FILLED + '\n```')
check('empty functions are filled before the page opens', 'empty' not in made and all('data-block="%s"' % n in made['html'] for n in ('sound', 'confetti', 'chart')) and 'physics' not in made['html'].split('</title>')[0])
pages.append(plain(made['html']).replace(RULES, '').replace('<!DOCTYPE html>', '<!DOCTYPE html>' + GUARD + STEADY))
# her own programs as the box tries them out: the marks of native_jscheck and the lines of her errors, in a real page engine
TRIED = {'line': ('function run(input) {\n  let a = 1;\n  return null.length + a;\n}', False), 'loop': ('function run(input) {\n  let i = 0;\n  while (i < 10) { i = i; }\n  return String(i);\n}', False),
         'load': ('function run(input) {\n  let x = input.split(",";\n  return x;\n}', False), 'values': ('const run = input => {\n  let n = 0;\n  for (const c of input) n += 1;\n  return n;\n}', True)}
for n, (code, values) in TRIED.items():
    pages.append(native_workshop.run_step({'code': code}, ['ab'], '', values)['html'].replace(RULES, '').replace('<!DOCTYPE html>', '<!DOCTYPE html>' + GUARD).replace('</body>',
                 '<script>new Image().src="http://127.0.0.1:' + PORT + '/tried-' + n + '?"+encodeURIComponent(window.__genesisRun("ab"))</script></body>'))
frames = ''.join('<iframe src="data:text/html;charset=utf-8;base64,' + base64.b64encode(p.encode('utf-8')).decode() + '"></iframe>' for p in pages)
# all of them at one place, because the browser lets pages rest that lie outside of its window
frames += ''.join('<iframe style="position:fixed;left:0;top:0;border:0;width:384px;height:700px" src="data:text/html;charset=utf-8;base64,' + base64.b64encode(phoned(n, *p).encode('utf-8')).decode() + '"></iframe>' for n, p in PHONE.items())

with tempfile.TemporaryDirectory(ignore_cleanup_errors=True) as tmp:
    start = pathlib.Path(tmp, 'all.html'); start.write_text('<!doctype html><body>' + frames, encoding='utf-8')
    run = subprocess.Popen([browser, '--headless=new', '--no-sandbox', '--no-first-run', '--no-proxy-server', '--disable-gpu', '--window-size=1500,1000', '--user-data-dir=' + tmp + '/profile', '--remote-debugging-port=0',
                            '--disable-features=LocalNetworkAccessChecks,PrivateNetworkAccessChecks,BlockInsecurePrivateNetworkRequests,LocalNetworkAccessChecksWebRTC', start.as_uri()], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    try:
        end = time.time() + 40
        # every page that reports something at its end; the building blocks wait for a ball that falls, so they are the last ones
        awaited = {'usual-result', 'guarded-result', 'steady-result', 'blocks', 'filled', 'loud-open', 'loud-still'} | {'press-' + n for n in (*APPS, *WATCHED, *PHONE)} | {'game-' + n for n in native_creations.GAMES} | {'tried-' + n for n in TRIED}
        while time.time() < end and not (awaited <= set(hits) and sum(1 for k in packets if k[0] == 'open') >= 25):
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
said = {n: json.loads(hits.get('press-' + n) or '{}') for n in (*APPS, *WATCHED, *PHONE)}
check('fields get a value, a list another choice, and the button is pressed, all of it twice: ' + str(said['good']), said['good'].get('s') == [['x y', 0, 1], ['Add up', 0, 1]] * 2 + [[None, 0, 1]] and said['good']['o'] == '12,y,go,x,go')
check('a fault belongs to the button before it, also a late one; what is off or hidden is left alone: ' + str(said['broken']), [x[:2] for x in said['broken'].get('s', [])] == [['One', 0], ['Two', 0], ['Three', 1], ['One', 2], ['Two', 2], ['Three', 3], [None, 4]] and 'nothing is not defined' in said['broken']['e'][0] and 'later is not defined' in said['broken']['e'][1])
check('an app that shows nothing any more is noticed: ' + str(said['empty']), said['empty'].get('s') == [['Clear', 0, 1], [None, 0, 0]])
check('a page without buttons is fine: ' + str(said['nothing']), said['nothing'].get('s') == [[None, 0, 1]])
check('every button has a name: ' + str(said['names']), [x[0] for x in said['names'].get('s', [])] == ['Start the clock'] + ['Send', 'done', 'With sugar', 'More'] * 2 + [None])
check('whatever a button does is noticed, also what begins with the finger, and a tile without a button is tapped: ' + str(said['lively']), said['lively'].get('e') == [] and [x[0] for x in said['lively']['s']].count('Tile') == 2 and 'Quiet' not in [x[0] for x in said['lively']['s']] and len(said['lively']['s']) == 33)
check('a button that never does anything is a doubt: ' + str(said['dead']), said['dead'].get('e') == ['\u2060Nothing happens after a press on “Submit”, “Red”, “Tile”, also not the second time.'])
check('a chart that stays empty and a sum with nothing are doubts: ' + str(said['poor']), said['poor'].get('e') == ['\u2060The canvas “week” stays empty: nothing that can be seen is ever drawn in it.', '\u2060The page shows “NaN”. A calculation or a text in it uses something that is not there.',
                                                                                                                      '\u2060The page shows “undefined”. A calculation or a text in it uses something that is not there.', '\u2060Line 2 reads the field “amount”, but nothing in this page ever sets it, so it is always undefined.'])
check('a button that only stops the game does something, one beside it does not: ' + str(said['game']), said['game'].get('e') == ['\u2060Nothing happens after a press on “Help”, also not the second time.'])
check('an empty sheet to draw on is fine: ' + str(said['paint']), said['paint'].get('e') == [])
check('a field that nothing sets is a doubt, what the browser gives is none: ' + str(said['field']), said['field'].get('e') == ['\u2060Line 3 reads the field “answer”, but nothing in this page ever sets it, so it is always undefined.'])
# pages for a wide screen, on a phone
told = {n: (said[n].get('e'), said[n].get('o')) for n in PHONE}; tried_out = native_appcheck.SOFT + native_phone.TOLD; WHITE = '255,255,255'
for n, end in (('dim', ' '.join([WHITE] * 5 + ['17,17,17', WHITE])), ('row', True), ('cells', True), ('tall', True), ('under', ['auto', True]), ('layer', [True, True, True, '16']), ('pen', 0), ('night', ['rgb(17, 17, 17)'])):
    check('what cannot be read or lies beside the screen is put right: %s %s' % (n, told[n]), told[n] == ([tried_out + RULED[n]], end))
    check('and the finished page stays so, without a word of the watcher: %s %s' % (n, told[n + '-kept']), told[n + '-kept'] == ([], end))
check('tiles and buttons under the edge are pressed: ' + str([len(said[n].get('s', [])) for n in ('cells', 'under', 'under-kept')]), [len(said[n].get('s', [])) for n in ('cells', 'under', 'under-kept')] == [33, 29, 29] and all(x[1] == 0 for x in said['cells']['s'][:-1]))
check('answers that are made and never shown are a doubt: ' + str(told['lost']), told['lost'][0] == ['\u2060The page makes things to press, but it never puts them into the page: “Paris”, “Rome”.'])
check('a quiz without anything to press is one too, a clock is none, and the whole page can be the button: ' + str([told[n] for n in ('bare', 'clock', 'page')]), told['bare'][0] == ['\u2060Nothing on the page can be pressed or typed in.'] and told['clock'][0] == [] == told['page'][0])
check('a game that only knows keys gets buttons, and it hears each of them like a key: ' + str(told['keys']), told['keys'][0] == [] and told['keys'][1] == ['ArrowLeftArrowLeft3737;-ArrowRightArrowRight3939;- Space3232;-' * 2, True, 3] and [x[0] for x in said['keys']['s']] == ['Left', 'Right', 'Action'] * 2 + [None])
check('a finger hits the right point of a canvas that is shown smaller: ' + str(told['finger']), told['finger'] == ([], '640,320 640,320 640,320 640,320'))
check('hidden cards, a strip that moves and a menu beside the edge stay as they are: ' + str(told['hides']), told['hides'][0] == [])
check('a page that is right stays as it is: ' + str(told['light']), told['light'] == ([], ['serif', '12px', 'rgb(255, 255, 255)']))
check('words over a picture are read against its colour, and what is drawn is read too: ' + str(told['sky']), told['sky'][0][0] == tried_out + RULED['sky'] and 'The page shows “undefined”' in told['sky'][0][1] and told['sky'][1] == ['rgb(17, 17, 17)', 'rgb(17, 17, 17)'] and told['sky-kept'][0][0] == told['sky'][0][1])
check('the falling things also know the usual other names: ' + str(told['world']), told['world'] == ([], [360, True, True, True]))
check('a window with a button in it stays over the page: ' + str(told['dialog']), told['dialog'][0] == [])
check('a page that waits for a tap anywhere keeps its layer, and the watcher opens no canvas: ' + str(told['anywhere']), told['anywhere'] == ([], [True]))
check('tiles are a doubt only when none of their kind does anything: ' + str(told['tiles']), told['tiles'][0] == ['\u2060Nothing happens after a press on “Ak”, “Bk”, also not the second time.'])
check('answers that were never shown stand in their part, each round starts empty, and the sounds do not fail: ' + str(told['answers']), told['answers'][0] == [] and told['answers'][1][0] == 2 and told['answers'][1][1] in ('Paris,London', 'Rome,Milan') and int(told['answers'][1][2]) >= 2)
check('a field that is missing stands before its button, and it works: ' + str(told['missing']), told['missing'] == ([], ['number', True, 'Set']))
check('a class that the page never has is named: ' + str(told['class']), told['class'][0] == ['\u2060The script looks for elements of the class “key”, but the page never has one.'])
check('what she paints over everything becomes the ground, a colour that does not exist becomes ours, and a canvas without a size gets one: ' + str(told['ground']), told['ground'] == ([], [360, 480, '255,0,0', '139,124,246', '255,255,255']))
tried = {n: json.loads(hits.get('tried-' + n) or '{}').get('out') for n in TRIED}
check('her programs: a crash and a loop without end name their line, and every line tells its value: ' + str(tried), tried == {
    'line': "Error: Cannot read properties of null (reading 'length') (line 3)", 'loop': 'Error: This loop never ends (line 3)', 'load': 'The code did not load: SyntaxError: missing ) after argument list (line 2)',
    'values': 'line 2: n = 0\nline 3: n = 1\nline 3: n = 2\nline 4: returns 2\n'})
loud = {n: json.loads(hits.get('loud-' + n) or 'null') for n in ('open', 'still')}
check('a page that nobody sees makes no sound: ' + str(loud), loud['open'] and loud['open'][0] > 0.3 and loud['still'] == [0, True])
built = json.loads(hits.get('blocks') or '{}')
check('the building blocks work behind the guard: ' + str(built), built.get('faults') == [] and built.get('drawn', 0) > 400 and built.get('other', 0) > 400 and built.get('fell') is True and built.get('hits', 0) >= 2 and built.get('edge') == 'floor' and built.get('things') == 2 and built.get('over', 0) >= 1 and built.get('own') is True)
filled = json.loads(hits.get('filled') or '{}')
check('what she left empty makes its sound, and her copy of the chart is not used: ' + str(filled), filled.get('faults') == [] and filled.get('drawn', 0) > 2000 and filled.get('other', 0) > 2000 and filled.get('free', 0) > 400 and filled.get('kept') == 1 and filled.get('over') == 1 and filled.get('rows') == [880, 440, 523, 988, 70, 420, 'played'])
games = {n: hits.get('game-' + n) for n in native_creations.GAMES}
check('every game of hers starts, draws and is played without a fault behind the guard: ' + str(games), all(x and json.loads(x) == ['', True, True] for x in games.values()))
print(('' if direct_works else 'Direct connections could not be tried on this computer. ') + 'Update 78 box: %d checks passed; %d ways to a direct connection and %d kinds of requests were open without the guard, none with it' % (checks, len(seen), len(asked)))
