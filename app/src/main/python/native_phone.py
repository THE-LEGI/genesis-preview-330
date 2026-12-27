"""GENESIS makes a page she wrote fit a phone, the way a person sees it. Offline.

A small model writes for a wide screen with a keyboard and a mouse. On a phone such a page is cut off, dark on dark, or cannot be steered.
  parts(page)    what stands in front of every page: a calm base style that any rule of hers beats; large arrow buttons when her game only listens to keys;
                 the right place of a finger on a canvas that is shown smaller than it is
  EYES           what the watcher of the test looks at: words that can hardly be read, things beside the screen or above its edge, things that are made but never shown.
                 It tries small style rules at once and tells which ones helped
  mend(html, …)  puts exactly these rules into the page: it was already tried out with them
Nothing here can add anything but plain style rules and the parts in this file."""
import json
import re

TOLD = '\u2061'                                                        # in front of the rules that the watcher tried out

# Every rule here gives way to any rule of hers: :where() weighs nothing.
BASE = ('<style data-block="base">*,*::before,*::after{box-sizing:border-box}:where(html){font-family:system-ui,sans-serif}:where(canvas,img,video){max-width:100%;height:auto}'
        ':where(svg,table,button,input,select,textarea){max-width:100%}:where(button,input,select,textarea){font:inherit}'
        ':where(button){color:#fff;background:#5b4bd6 padding-box;border:2px solid transparent;border-radius:12px;padding:.6em 1em;touch-action:manipulation}:where(button:disabled){opacity:.45}'
        ':where(input:not([type=checkbox],[type=radio],[type=range],[type=color]),select,textarea){color:inherit;background:transparent;border:1px solid;border-color:color-mix(in srgb,currentColor 45%,transparent);'
        'border-radius:10px;padding:.5em .7em}</style>')


def points(page):
    """A canvas counts in points: width="100%" would make it 100 points small, and one without any size is only a strip. It gets the size of a phone instead."""
    code = _code(page); css = re.sub(r'(?s)/\*.*?\*/', '', ' '.join(re.findall(r'(?is)<style\b(?![^>]*\bdata-block)[^>]*>(.*?)</style\s*>', page)))

    def side(tag, name, full):
        size = r'(\d{1,3})(?:\.\d+)?\s*(?:%|v[wh])'
        return re.sub(r'(?i)(\s' + name + r'\s*=\s*)(?:"\s*' + size + r'\s*"|\'\s*' + size + r'\s*\'|' + size + r'(?=[\s/>]))',
                      lambda x: '%s"%d"' % (x.group(1), max(40, round(full * min(100, int(x.group(2) or x.group(3) or x.group(4))) / 100))), tag)

    def whole(m):
        tag = side(side(m.group(0), 'width', 360), 'height', 520); names = re.findall(r'(?i)\s(?:id|class)\s*=\s*["\']?([^"\'>]+)', tag); mine = r'(?<![\w-])canvas(?![\w-])' + ''.join('|(?<![\\w-])%s(?![\\w-])' % re.escape(w) for n in names for w in n.split())
        if re.search(r'(?i)\s(?:width|height)\s*=|\bheight\s*:', tag) or re.search(r'(?:\.|\b)(?:width|height)\s*=(?!=)|["\'`](?:width|height)["\'`]\s*,|\bChart\s*\(', code) or any(re.search(r'\bchart\s*\(\s*["\'`]#?%s["\'`]' % re.escape(n), code) for n in names):
            return tag
        if any(re.search(r'(?<![\w-])(?:height|aspect-ratio)\s*:', body) and re.search(mine, head) for head, body in re.findall(r'([^{}]+)\{([^{}]*)\}', css)):
            return tag
        return tag[:7] + ' width="360" height="480"' + tag[7:]
    return re.sub(r'(?i)<canvas\b[^>]*>', whole, page)


# ---- a canvas that is shown smaller than it is ---------------------------------------------------------------------------------
# Her code counts in points of the canvas. When the screen shows it smaller, a finger would hit another place. A page that calculates this itself is left alone.
TAPS = r"""(function(w){'use strict';
var C=w.HTMLCanvasElement,rect=w.Element.prototype.getBoundingClientRect;
function size(c){var r=rect.call(c);return r.width&&r.height?{r:r,x:c.width/r.width,y:c.height/r.height}:null}
function other(s){return s&&(Math.abs(s.x-1)>.01||Math.abs(s.y-1)>.01)}
C.prototype.getBoundingClientRect=function(){var s=size(this);return other(s)?new w.DOMRect(s.r.left,s.r.top,this.width,this.height):rect.call(this)};
function give(P,k,by,side,page){var was=P&&Object.getOwnPropertyDescriptor(P,k);if(!was||!was.get)return;
  Object.defineProperty(P,k,{configurable:true,enumerable:true,get:function(){
    var v=was.get.call(this),c=this.target,s=c instanceof C?size(c):null;if(!other(s))return v;if(!side)return v*s[by];
    var more=page?w[page]:0;return s.r[side]+(v-more-s.r[side])*s[by]+more}})}
[w.MouseEvent,w.Touch].forEach(function(K){var P=K&&K.prototype;
  give(P,'clientX','x','left');give(P,'clientY','y','top');give(P,'x','x','left');give(P,'y','y','top');give(P,'pageX','x','left','scrollX');give(P,'pageY','y','top','scrollY');give(P,'offsetX','x');give(P,'offsetY','y')});
})(window);"""
_PLACE = re.compile(r'\b(?:clientX|pageX|offsetX|layerX)\b')
_ITSELF = re.compile(r'devicePixelRatio|\b(?:client|offset)Width\b|\.width\s*/\s*[\w.$()]*\.width\b')

# ---- a game that only knows keys ----------------------------------------------------------------------------------------------
KEYS = r"""(function(w,d){'use strict';
var K=__KEYS__,two=K.some(function(k){return k[0]==='u'}),high=Object.getOwnPropertyDescriptor(w,'innerHeight');
if(high&&high.get)Object.defineProperty(w,'innerHeight',{configurable:true,get:function(){return Math.max(200,high.get.call(w)-(two?146:82))}});      // a canvas as high as the window ends above the buttons
function send(type,k){
  var e=new w.KeyboardEvent(type,{key:k[1],code:k[2],keyCode:k[3],which:k[3],bubbles:true,cancelable:true});
  ['keyCode','which'].forEach(function(n){if(e[n]!==k[3])Object.defineProperty(e,n,{value:k[3]})});(d.body||d).dispatchEvent(e);
}
function knob(k){
  var b=d.createElement('div'),wait=0,beat=0;b.setAttribute('role','button');b.setAttribute('aria-label',k[5]);b.textContent=k[4];
  b.style.cssText='width:58px;height:58px;border-radius:16px;display:flex;align-items:center;justify-content:center;font:24px/1 sans-serif;color:#fff;background:rgba(70,66,96,.72);border:1px solid rgba(255,255,255,.4);pointer-events:auto;touch-action:none;user-select:none;-webkit-user-select:none;grid-area:'+k[0];
  function up(){if(!wait&&!beat)return;clearTimeout(wait);clearInterval(beat);wait=beat=0;b.style.opacity=1;send('keyup',k)}
  b.addEventListener('pointerdown',function(e){e.preventDefault();up();b.style.opacity=.6;send('keydown',k);wait=setTimeout(function(){beat=setInterval(function(){send('keydown',k)},60)},280)});
  ['pointerup','pointercancel','pointerleave'].forEach(function(n){b.addEventListener(n,up)});return b;
}
function make(){
  if(!d.body)return;var all=d.createElement('div'),pad=d.createElement('div'),act=d.createElement('div');all.setAttribute('data-keys','');
  all.style.cssText='position:fixed;left:0;right:0;bottom:0;z-index:2147483000;display:flex;justify-content:space-between;align-items:flex-end;padding:0 14px 18px;pointer-events:none';
  pad.style.cssText='display:grid;gap:6px;grid-template-areas:'+(two?'". u ." "l d r"':'"l d r"');act.style.cssText='display:flex;gap:6px';
  K.forEach(function(k){(k[0]==='a'?act:pad).appendChild(knob(k))});all.appendChild(pad);all.appendChild(act);d.documentElement.appendChild(all);
  ['pointerdown','pointerup','mousedown','mouseup','touchstart','touchend','click'].forEach(function(n){all.addEventListener(n,function(e){e.stopPropagation()})});
  d.body.style.setProperty('padding-bottom',(all.offsetHeight+6)+'px','important');
}
if(d.readyState==='loading')d.addEventListener('DOMContentLoaded',make);else make();
})(window,document);"""
# place in the pad, key, code, old number, sign, name, how her code asks for it
_KNOBS = (('l', 'ArrowLeft', 'ArrowLeft', 37, '◀', 'Left', r'ArrowLeft|["\']Left["\']'), ('r', 'ArrowRight', 'ArrowRight', 39, '▶', 'Right', r'ArrowRight|["\']Right["\']'),
          ('u', 'ArrowUp', 'ArrowUp', 38, '▲', 'Up', r'ArrowUp|["\']Up["\']'), ('d', 'ArrowDown', 'ArrowDown', 40, '▼', 'Down', r'ArrowDown|["\']Down["\']'),
          ('l', 'a', 'KeyA', 65, '◀', 'Left', r'KeyA|(?<!\w)["\'][aA]["\']'), ('r', 'd', 'KeyD', 68, '▶', 'Right', r'KeyD|(?<!\w)["\'][dD]["\']'),
          ('u', 'w', 'KeyW', 87, '▲', 'Up', r'KeyW|(?<!\w)["\'][wW]["\']'), ('d', 's', 'KeyS', 83, '▼', 'Down', r'KeyS|(?<!\w)["\'][sS]["\']'),
          ('a', ' ', 'Space', 32, '●', 'Action', r'["\'](?:Space(?:bar)?| )["\']'), ('a', 'Enter', 'Enter', 13, '↵', 'Enter', r'["\']Enter["\']'))
_LISTENS = re.compile(r'["\'`]key(?:down|up|press)["\'`]|\bonkey(?:down|up|press)\b')
_FINGER = re.compile(r'["\'`](?:touch(?:start|move|end)|pointer(?:down|move|up)|mouse(?:down|move|up))["\'`]|\bon(?:touch|pointer|mouse)(?:start|move|end|down|up)\b')
_STEERS = re.compile(r'(?is)<button\b[^>]*>\s*(?:[←→↑↓◀▶▲▼⬅➡⬆⬇⏴⏵⏶⏷]|&[lrud]arr;|(?:go |move |turn )?(?:left|right|up|down|jump|fire|shoot|links|rechts|hoch|runter|oben|unten|springen?|sprung|schie(?:ß|ss)en)\b)')


def _code(page):
    return '\n'.join(re.findall(r'(?is)<script\b(?![^>]*\bdata-block)[^>]*>(.*?)</script\s*>', page)) + '\n' + '\n'.join(a or b for a, b in re.findall(r'(?is)\son\w+\s*=\s*(?:"([^"]*)"|\'([^\']*)\')', page))


def knobs(page):
    """The keys that a game of hers waits for though a phone has none. [] when it can be steered with a finger, or when it only waits for Enter in a field."""
    code = _code(page)
    if not _LISTENS.search(code) or _FINGER.search(code + ' '.join(re.findall(r'(?is)<\w+[^>]*>', page))) or _STEERS.search(page) or re.search(r'textContent\s*=\s*["\'`]\s*[←→↑↓◀▶▲▼⬅➡⬆⬇]', code):
        return []
    found = []; numbers = re.search(r'\b(?:keyCode|which|charCode)\b', code)
    for k in _KNOBS:
        if re.search(k[6] + (r'|(?<![\w.])%d(?![\w.%%])' % k[3] if numbers else ''), code) and not any(f[0] == k[0] and k[0] != 'a' for f in found):
            found.append(k[:6])
    return found if any(f[1] != 'Enter' for f in found) else []


def parts(page, script):
    """What stands in front of this page. script: how a ready part is written into one line of the page (native_blocks)."""
    code = _code(page); out = BASE; keys = knobs(page)
    if re.search(r'(?i)<canvas\b|["\'`]canvas["\'`]', page) and _PLACE.search(code) and not _ITSELF.search(code):
        out += script('taps', TAPS)
    if keys:
        out += script('keys', KEYS.replace('__KEYS__', json.dumps(keys, ensure_ascii=False)))
    return out


# ---- what the watcher of the test sees --------------------------------------------------------------------------------------
# It stands inside native_appcheck._LOOK and uses: w, d, shown(e), taps, made, placed, watch.
EYES = r"""
var rules=[],sheet=null;
function rect(e){return w.Element.prototype.getBoundingClientRect.call(e)}                     // the real place, also of a canvas
function tint(s){var m=/^rgba?\(([\d.]+), ([\d.]+), ([\d.]+)(?:, ([\d.]+))?\)$/.exec(s);return m?[+m[1],+m[2],+m[3],m[4]===undefined?1:+m[4]]:null}
function bright(c){var v=c.slice(0,3).map(function(x){x/=255;return x<=.04045?x/12.92:Math.pow((x+.055)/1.055,2.4)});return .2126*v[0]+.7152*v[1]+.0722*v[2]}
function apart(a,b){a=bright(a);b=bright(b);return (Math.max(a,b)+.05)/(Math.min(a,b)+.05)}
function words(e){for(var c=e.firstChild;c;c=c.nextSibling)if(c.nodeType===3&&/[\p{L}\p{N}]/u.test(c.data))return true;return /^(?:INPUT|TEXTAREA)$/.test(e.tagName)&&!/^(?:checkbox|radio|range|color|file|image|hidden)$/.test(e.type)&&/[\p{L}\p{N}]/u.test(e.value)}
function all(f){return d.body?[].filter.call([].slice.call(d.body.querySelectorAll('*'),0,900),function(e){return !/^(?:SCRIPT|STYLE|OPTION|TEMPLATE)$/.test(e.tagName)&&!e.closest('[data-keys]')&&shown(e)&&f(e)}):[]}
function label(e){return String(e.getAttribute('aria-label')||e.innerText||e.value||e.id||e.tagName.toLowerCase()).trim().replace(/\s+/g,' ').slice(0,26)}
function pages(x){return !x||x===d.body||x===d.documentElement}
function behind(e){                                                     // the colour behind the words, or null when a picture lies there
  var r=rect(e),x=r.left+Math.min(r.width/2,40),y=r.top+Math.min(r.height/2,20),l=d.elementsFromPoint(x,y),i=l.indexOf(e),a=[];
  if(i>=0)a=l.slice(i);else for(var z=e;z&&z.nodeType===1;z=z.parentElement)a.push(z);
  for(i=0;i<a.length;i++){var s=w.getComputedStyle(a[i]),c=tint(s.backgroundColor),clear=false;
    if(a[i].tagName==='CANVAS')try{var q=rect(a[i]),p=a[i].getContext('2d').getImageData((x-q.left)*a[i].width/q.width,(y-q.top)*a[i].height/q.height,1,1).data;if(p[3]>150)return {c:[p[0],p[1],p[2],1],at:a[i]};clear=!p[3]}catch(z){return null}
    if(!clear&&/^(?:CANVAS|IMG|VIDEO|svg)$/.test(a[i].tagName)||s.backgroundImage!=='none')return null;if(c&&c[3]>=.6)return {c:c,at:a[i]}}
  return {c:[0,0,0,1],at:null};                                           // the window behind a page is black
}
function hard(){                                                        // words that can hardly be read; the very same colour on a card hides something on purpose
  var out=[];all(words).forEach(function(e){var s=w.getComputedStyle(e),c=tint(s.color),g=behind(e);if(!c||!g||c[3]<.5||s.opacity<.3)return;
    if(!pages(g.at)&&c[0]===g.c[0]&&c[1]===g.c[1]&&c[2]===g.c[2])return;if(apart(c,g.c)<2.2)out.push([e,g])});return out;
}
function free(e){for(var x=e;x&&x!==d.body;x=x.parentElement){var s=w.getComputedStyle(x);if(/fixed|absolute/.test(s.position)||s.transform!=='none'||x!==e&&/auto|scroll/.test(s.overflowX))return true}return false}
function solid(e){return /^(?:BUTTON|INPUT|SELECT|TEXTAREA|CANVAS|IMG|VIDEO|TABLE)$/.test(e.tagName)||words(e)}
function beside(){var W=d.documentElement.clientWidth;return all(function(e){if(!solid(e))return false;var r=rect(e);return (r.right>W+8||r.left<-8)&&!free(e)})}
function above(){return all(function(e){return solid(e)&&rect(e).top+w.scrollY<-8&&!free(e)})}
function below(){                                                       // buttons under the edge of a page that cannot be moved
  if(w.getComputedStyle(d.documentElement).overflowY!=='hidden'&&(!d.body||w.getComputedStyle(d.body).overflowY!=='hidden'))return [];
  return all(function(e){return /^(?:BUTTON|INPUT|SELECT|TEXTAREA)$/.test(e.tagName)&&rect(e).top>w.innerHeight-12&&!free(e)});
}
function tag(e){if(pages(e))return e===d.documentElement?'html':'body';var c=[].filter.call(e.classList||[],function(x){return /^[A-Za-z][\w-]*$/.test(x)})[0];return e.tagName.toLowerCase()+(c?'.'+c:'')}
function mark(e){return e.id&&/^[A-Za-z][\w-]*$/.test(e.id)?'#'+e.id:''}
function rule(sel,text){var r=sel+'{'+text+'}';if(!sel||rules.indexOf(r)>=0||rules.length>15)return false;rules.push(r);return true}
function wear(){if(!sheet)sheet=d.createElement('style');sheet.textContent=rules.join('');(d.body||d.head).appendChild(sheet);watch.takeRecords()}
function up(e,f){for(var x=e.parentElement;x;x=x.parentElement){if(f(x,w.getComputedStyle(x)))return x;if(x===d.documentElement)break}return null}
function field(e){return /^(?:BUTTON|INPUT|SELECT|TEXTAREA)$/.test(e.tagName)}
function eyes(end){
  for(var n=0,m=0;n<9;n++){
    var did=false,root=w.getComputedStyle(d.documentElement),body=w.getComputedStyle(d.body);
    var paint=function(sel,b){if(rule(sel,'color:'+(bright(b[1].c)<.2?'#fff':'#111')))did=true};
    if([root,body].every(function(s){var c=tint(s.backgroundColor);return (!c||c[3]<.6)&&s.backgroundImage==='none'})){              // a page without a ground of its own gets the dark one of this app
      if(rule('html','background:#111'))did=true;if(body.color==='rgb(0, 0, 0)'&&rule('body','color:#fff'))did=true}
    if(did){wear();continue}
    var dim=hard().slice(0,40),bad=dim.map(function(b){return b[0]});
    dim.forEach(function(b){if(!field(b[0])&&pages(b[1].at))paint('body',b)});                                                        // most words get their colour from the page
    if(did){wear();continue}
    dim.forEach(function(b){var g=b[1].at;if(!field(b[0])&&!pages(g)&&g!==b[0]&&g.contains(b[0]))paint(tag(g),b)});                  // or from the card they stand on
    if(did){wear();continue}
    dim.forEach(function(b){var k=tag(b[0]),same=bad.filter(function(x){return x.matches(k)}),fine=all(function(x){return words(x)&&x.matches(k)&&bad.indexOf(x)<0});
      if(mark(b[0])&&(fine.length||same.length===1))paint(mark(b[0]),b);else if(fine.every(mark))paint(k,b)});
    m++;
    beside().slice(0,40).forEach(function(e){var W=d.documentElement.clientWidth,row=up(e,function(x,s){return /flex/.test(s.display)&&/^row/.test(s.flexDirection)&&s.flexWrap==='nowrap'&&x.children.length>1});
      if(row&&m<3){if(rule(tag(row),'flex-wrap:wrap'))did=true;return}
      var grid=up(e,function(x,s){return /grid/.test(s.display)});
      if(grid&&rect(grid).width<=W+8&&m<4){if(rule(tag(grid),'grid-template-columns:repeat('+w.getComputedStyle(grid).gridTemplateColumns.split(' ').length+',minmax(0,1fr))'))did=true;return}
      for(var x=e;x&&x!==d.documentElement;x=x.parentElement)if(rect(x).width>W+1&&rule(m<4?tag(x):mark(x),'max-width:100%;min-width:0'))did=true;
      if(rule(m<4?tag(e):mark(e),'max-width:100%;min-width:0'))did=true});
    if(above().length){var top=above()[0],box=up(top,function(x,s){return /flex|grid/.test(s.display)&&x.scrollHeight>=x.clientHeight&&rect(x).top>rect(top).top});
      if(rule(box?tag(box):'body','height:auto;min-height:100vh'))did=true}
    var had=rules.length;flat();pale(end);over(pressable());if(rules.length>had)did=true;
    if(below().length&&rule('html,body','overflow:auto;height:auto;min-height:100%;touch-action:manipulation'))did=true;
    if(!did)break;wear();
  }
}
function over(press){                                                   // a layer over the things to press, with nothing on it that can be pressed: it only catches every tap
  press.slice(0,30).forEach(function(e){
    var r=rect(e),t=d.elementFromPoint(r.left+r.width/2,r.top+r.height/2),out=null;if(!t||e.contains(t)||t.contains(e))return;
    for(;t&&!pages(t)&&!t.contains(e);t=t.parentElement)out=t;
    if(!out||!/fixed|absolute/.test(w.getComputedStyle(out).position)||hands.has(out)||out.closest('[data-keys]')||press.some(function(p){return out===p||out.contains(p)}))return;
    var k=mark(out)||(tag(out).indexOf('.')>0?tag(out):'');if(k)rule(k,'pointer-events:none')});
}
function flat(){                                                        // tiles that are only a line, because the box around them has no height
  var l=taps.filter(function(e){if(!e.isConnected||e.closest('[data-keys]')||/^(?:INPUT|SELECT)$/.test(e.tagName)||!e.getClientRects().length)return false;var s=w.getComputedStyle(e),r=rect(e);return s.display!=='inline'&&s.visibility!=='hidden'&&(r.width<14||r.height<14)}),many={};
  l.forEach(function(e){(many[tag(e)]=many[tag(e)]||[]).push(e)});
  Object.keys(many).forEach(function(k){if(many[k].length<2)return;var p=w.getComputedStyle(many[k][0].parentElement||d.body);
    rule(k,/grid/.test(p.display)?'height:auto;aspect-ratio:1':/flex/.test(p.display)&&p.flexWrap==='wrap'&&many[k].length>5?'flex:0 0 22%;height:auto;aspect-ratio:1':'min-width:48px;min-height:48px')});
}
function pale(end){                                                        // drawings that have almost the colour of what lies behind them: they get a sheet of their own
  all(function(e){return e.tagName==='CANVAS'}).slice(0,6).forEach(function(c){
    var g=null,p,x,n=0,seen=0,dark=0;for(x=c;x&&!g;x=x.parentElement){var s=w.getComputedStyle(x),t=tint(s.backgroundColor);if(s.backgroundImage!=='none')return;if(t&&t[3]>=.6)g=t}
    g=g||[0,0,0,1];try{x=c.getContext('2d');p=x.getImageData(0,0,c.width,c.height).data}catch(z){return}
    for(var i=0,step=4*Math.max(1,Math.floor(p.length/160000));i<p.length;i+=step)if(p[i+3]>150){n++;var q=[p[i],p[i+1],p[i+2]];if(apart(q,g)>=1.7)seen++;if(bright(q)<.2)dark++}
    if(n?n*step/p.length>.6||seen>n*.12:!end||!hands.has(c)||c.__world||apart(ink(x.strokeStyle),g)>=1.7)return;                    // still nothing at the end: a sheet to draw on, so the pen counts
    rule(mark(c)||'canvas','background:'+((n?dark>n/2:bright(ink(x.strokeStyle))<.2)?'#fafafa':'#111'))});                    // not quite white, so that white words on it count as a fault
}
function ink(s){var m=/^#(..)(..)(..)$/.exec(s);return m?[1,2,3].map(function(i){return parseInt(m[i],16)}):tint(s)||[128,128,128]}
function lost(){                                                        // made to be pressed, but never put into the page
  return made.filter(function(e){return !placed.has(e)&&!e.isConnected&&(/^(?:BUTTON|INPUT|SELECT)$/.test(e.tagName)||e.onclick||taps.indexOf(e)>=0)&&/\S/.test(e.textContent)});
}
function pressable(){return all(function(e){return e.matches('button,input,select,textarea,summary,a[href],[onclick],[role=button],[contenteditable]')||!!e.onclick||taps.indexOf(e)>=0})}
"""
_ACTS = re.compile(r'(?i)button|knopf|knöpf|\btap|tipp|press|drück|click|klick|quiz|game|spiel|choos|wähl|select|enter\b|eingeb|\btype\b|\badd\b|hinzu|calculator|rechner|\blist|liste|piano|klavier|timer|stopwatch|stoppuhr|start|counter|zähler|\bnotes?\b|notiz|tracker|survey|umfrage|vote|draw|mal(?:en|t)\b|zeichn')


def acts(request):
    """Is this a request for something that a person uses, not only looks at?"""
    return bool(_ACTS.search(str(request or '')))


# ---- the rules that helped ---------------------------------------------------------------------------------------------------
_RULE = re.compile(r'(?:html,body|[a-z][a-z0-9]*(?:\.[A-Za-z][\w-]*)?|#[A-Za-z][\w-]*)\{(?:color:#(?:fff|111)|background:#(?:fafafa|111)|flex-wrap:wrap|max-width:100%;min-width:0|height:auto;min-height:100vh|'
                   r'overflow:auto;height:auto;min-height:100%;touch-action:manipulation|pointer-events:none|(?:flex:0 0 22%;)?height:auto;aspect-ratio:1|min-width:48px;min-height:48px|grid-template-columns:repeat\(\d{1,2},minmax\(0,1fr\)\))\}')


def told(said, soft):
    """The style rules the watcher tried out. A page is not trusted: only rules of exactly these forms count."""
    out = []
    for line in (str(e)[len(soft) + 1:] for e in said or [] if str(e).startswith(soft + TOLD)):
        at = 0; m = _RULE.match(line)
        while m and len(out) < 16:
            out.append(m.group(0)); at = m.end(); m = _RULE.match(line, at)
    return out


def mend(html, rules):
    """The page with these rules behind all rules of its own."""
    if not rules:
        return html
    style = '<style data-block="mend">' + ''.join(rules) + '</style>'
    ends = [m.start() for m in re.finditer(r'(?i)</body\s*>', html)] or [m.start() for m in re.finditer(r'(?i)</html\s*>', html)] or [len(html)]
    heads = [m.start() for m in re.finditer(r'(?i)</head\s*>', html)]; at = ends[-1]
    if heads and not re.search(r'(?i)<style\b', html[heads[-1]:]):
        at = heads[-1]
    return html[:at] + style + html[at:]


def strip(html):
    return re.sub(r'<style data-block="\w+">.*?</style>', '', html, flags=re.S)
