"""Update 31: turning the local model's text into games, video storyboards and own tools.

The model only fills in a small JSON plan; the working parts (game engines, the video renderer, the tool
sandbox) are fixed, tested code. Everything here is plain data processing: no network, no file access.
"""
import json
import re

MAX_TEXT = 60000

# ----------------------------------------------------------------------------------------------- JSON from model text

def extract_json(text):
    """The first JSON object in the model's answer, tolerating code fences, comments and trailing commas."""
    if not isinstance(text, str) or not text.strip():
        raise ValueError('empty')
    t = text[:MAX_TEXT]
    t = re.sub(r'<think>.*?</think>', '', t, flags=re.S)
    fence = re.search(r'```(?:json)?\s*(\{.*?\})\s*```', t, flags=re.S)
    if fence:
        t = fence.group(1)
    start = t.find('{')
    if start < 0:
        raise ValueError('no object')
    depth, end, quote, esc = 0, -1, False, False
    for i in range(start, len(t)):
        ch = t[i]
        if quote:
            if esc:
                esc = False
            elif ch == '\\':
                esc = True
            elif ch == '"':
                quote = False
            continue
        if ch == '"':
            quote = True
        elif ch == '{':
            depth += 1
        elif ch == '}':
            depth -= 1
            if depth == 0:
                end = i
                break
    if end < 0:
        raise ValueError('unclosed')
    raw = t[start:end + 1]
    for attempt in (raw, re.sub(r',\s*([}\]])', r'\1', re.sub(r'//[^\n"]*\n', '\n', raw))):
        try:
            value = json.loads(attempt)
            if isinstance(value, dict):
                return value
        except ValueError:
            continue
    raise ValueError('invalid json')


def _s(value, default='', limit=120):
    if not isinstance(value, (str, int, float)) or isinstance(value, bool):
        return default
    v = ' '.join(str(value).replace('\x00', '').split())
    return (v[:limit] if v else default)


def _n(value, default, low, high):
    try:
        v = float(value)
    except (TypeError, ValueError):
        return default
    if v != v:
        return default
    return max(low, min(high, v))


def _emoji(value, default):
    v = _s(value, '', 8)
    if not v or any(ch.isascii() and ch.isalnum() for ch in v) or len(v) > 4:
        return default
    return v

# ----------------------------------------------------------------------------------------------- games

GAMES = ('dodge', 'snake', 'breakout', 'quiz', 'memory', 'flyer')
THEMES = {
    'night': ('#05030d', '#a78bfa', '#f5f3ff'), 'ocean': ('#021626', '#38bdf8', '#e0f2fe'), 'forest': ('#03130a', '#4ade80', '#ecfdf5'),
    'fire': ('#1a0503', '#fb923c', '#fff7ed'), 'candy': ('#1a0414', '#f472b6', '#fdf2f8'), 'space': ('#000000', '#facc15', '#fefce8'),
}
GAME_KEYWORDS = [
    ('quiz', ('quiz', 'fragen', 'question', 'trivia', 'wissen')), ('memory', ('memory', 'pairs', 'paare', 'karten', 'cards')),
    ('snake', ('snake', 'schlange')), ('breakout', ('breakout', 'bricks', 'steine', 'arkanoid', 'paddle')),
    ('flyer', ('flappy', 'fly', 'flieg', 'vogel', 'bird', 'jump through')), ('dodge', ('dodge', 'ausweich', 'catch', 'fang', 'fallen', 'falling')),
]


def game_kind(text):
    t = str(text or '').lower()
    for kind, words in GAME_KEYWORDS:
        if any(w in t for w in words):
            return kind
    return None


def game_prompt(request, language='de'):
    de = language == 'de'
    schema = ('{"game":"dodge|snake|breakout|quiz|memory|flyer","title":"…","subtitle":"…","theme":"night|ocean|forest|fire|candy|space",'
              '"player":"🙂","good":"⭐","bad":"💣","speed":2,"goal":"…","pairs":["🍎","🍌",…],'
              '"questions":[{"q":"…","options":["…","…","…","…"],"answer":0}]}')
    rules = ('Plane ein kleines Handyspiel. Antworte nur mit einem JSON-Objekt nach diesem Schema: ' if de else
             'Plan a small phone game. Answer only with one JSON object following this schema: ')
    extra = (' Wähle das Spiel, das am besten passt. Emojis für player/good/bad/pairs. speed 1 (ruhig) bis 3 (schnell). '
             'Für quiz 5–10 Fragen mit genau 4 Antworten und dem Index der richtigen. Texte auf Deutsch.' if de else
             ' Choose the game that fits best. Use emojis for player/good/bad/pairs. speed 1 (calm) to 3 (fast). '
             'For quiz 5–10 questions with exactly 4 options and the index of the correct one.')
    return rules + schema + extra + ('\nWunsch: ' if de else '\nRequest: ') + str(request)[:2000]


def game_spec(plan, request=''):
    """A complete, safe game specification from the model's plan (missing parts get good defaults)."""
    p = plan if isinstance(plan, dict) else {}
    kind = p.get('game') if p.get('game') in GAMES else (game_kind(request) or 'dodge')
    theme = p.get('theme') if p.get('theme') in THEMES else 'night'
    spec = {
        'game': kind, 'theme': theme,
        'title': _s(p.get('title'), 'GENESIS Game', 48), 'subtitle': _s(p.get('subtitle'), '', 90), 'goal': _s(p.get('goal'), '', 120),
        'player': _emoji(p.get('player'), '🙂'), 'good': _emoji(p.get('good'), '⭐'), 'bad': _emoji(p.get('bad'), '💣'),
        'speed': _n(p.get('speed'), 2, 1, 3),
    }
    pairs = [e for e in (_emoji(x, '') for x in (p.get('pairs') or [])[:16] if isinstance(p.get('pairs'), list)) if e]
    defaults = ['🍎', '🍌', '🍇', '🍒', '🥝', '🍋', '🍑', '🍍']
    seen = []
    for e in pairs + defaults:
        if e not in seen:
            seen.append(e)
    spec['pairs'] = seen[:8]
    questions = []
    for q in (p.get('questions') or [])[:20] if isinstance(p.get('questions'), list) else []:
        if not isinstance(q, dict):
            continue
        opts = [_s(o, '', 80) for o in (q.get('options') or [])][:4] if isinstance(q.get('options'), list) else []
        opts = [o for o in opts if o]
        ans = q.get('answer')
        if len(opts) >= 2 and isinstance(ans, int) and not isinstance(ans, bool) and 0 <= ans < len(opts) and _s(q.get('q')):
            questions.append({'q': _s(q.get('q'), '', 160), 'options': opts, 'answer': ans})
    if kind == 'quiz' and len(questions) < 3:
        raise ValueError('quiz needs at least three valid questions')
    spec['questions'] = questions
    return spec


_CSP = "default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; img-src data:; media-src 'none'; connect-src 'none'; frame-src 'none'; form-action 'none'"


def _js_json(value):
    """JSON that is safe inside an inline <script>."""
    return json.dumps(value, ensure_ascii=False).replace('</', '<\\/').replace('\u2028', '\\u2028').replace('\u2029', '\\u2029').replace('<!--', '<\\!--')


_SHELL = r'''<!DOCTYPE html><html><head><meta charset="utf-8"><meta http-equiv="Content-Security-Policy" content="__CSP__">
<meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no"><title></title>
<style>html,body{margin:0;height:100%;background:var(--bg);color:var(--fg);font-family:sans-serif;overflow:hidden;touch-action:none;user-select:none}
#hud{position:fixed;top:0;left:0;right:0;display:flex;justify-content:space-between;padding:10px 14px;font-size:18px;z-index:2}
#c{display:block;width:100vw;height:100vh}#ov{position:fixed;inset:0;display:flex;flex-direction:column;align-items:center;justify-content:center;
text-align:center;padding:24px;background:rgba(0,0,0,.72);z-index:3}#ov h1{margin:.2em 0;font-size:30px;color:var(--ac)}#ov p{max-width:520px;line-height:1.4}
button{font-size:18px;padding:14px 28px;border-radius:24px;border:0;background:var(--ac);color:#000;margin:8px;min-width:48px;min-height:48px}
#quiz{position:fixed;inset:60px 16px 16px;display:none;flex-direction:column;z-index:2}#quiz h2{font-size:22px}#quiz button{background:#ffffff18;color:var(--fg);text-align:left}
#grid{position:fixed;inset:60px 10px 10px;display:none;grid-template-columns:repeat(4,1fr);gap:8px;z-index:2}
.card{display:flex;align-items:center;justify-content:center;font-size:38px;border-radius:14px;background:#ffffff14}.card.open{background:var(--ac)}</style></head>
<body><div id="hud"><span id="t"></span><span id="s">0</span></div><canvas id="c"></canvas><div id="quiz"></div><div id="grid"></div>
<div id="ov"><h1 id="ot"></h1><p id="op"></p><button id="go">▶</button></div>
<script>"use strict";const S=__SPEC__;const TH=__THEME__;document.documentElement.style.setProperty('--bg',TH[0]);
document.documentElement.style.setProperty('--ac',TH[1]);document.documentElement.style.setProperty('--fg',TH[2]);document.title=S.title;
const $=i=>document.getElementById(i),cv=$('c'),g=cv.getContext('2d');let W,H,score=0,best=0,running=false,last=0;
function fit(){W=cv.width=innerWidth*devicePixelRatio;H=cv.height=innerHeight*devicePixelRatio;}addEventListener('resize',fit);fit();
function setScore(v){score=v;$('s').textContent=score+(best?' · '+best:'');}$('t').textContent=S.title;
function over(title,text){running=false;best=Math.max(best,score);$('ot').textContent=title;$('op').textContent=text;$('go').textContent='↻';$('ov').style.display='flex';}
function emoji(e,x,y,size){g.font=size+'px sans-serif';g.textAlign='center';g.textBaseline='middle';g.fillText(e,x,y);}
let px=null,py=null,tapped=false;cv.addEventListener('pointerdown',e=>{px=e.clientX*devicePixelRatio;py=e.clientY*devicePixelRatio;tapped=true;});
cv.addEventListener('pointermove',e=>{if(e.buttons||e.pointerType==='touch'){px=e.clientX*devicePixelRatio;py=e.clientY*devicePixelRatio;}});
let sx=0,sy=0,swipe=null;cv.addEventListener('touchstart',e=>{sx=e.touches[0].clientX;sy=e.touches[0].clientY;},{passive:true});
cv.addEventListener('touchend',e=>{const dx=e.changedTouches[0].clientX-sx,dy=e.changedTouches[0].clientY-sy;if(Math.max(Math.abs(dx),Math.abs(dy))>24)swipe=Math.abs(dx)>Math.abs(dy)?(dx>0?'R':'L'):(dy>0?'D':'U');},{passive:true});
addEventListener('keydown',e=>{const k={ArrowLeft:'L',ArrowRight:'R',ArrowUp:'U',ArrowDown:'D'}[e.key];if(k)swipe=k;if(e.key===' ')tapped=true;});
__GAME__
$('ot').textContent=S.title;$('op').textContent=(S.subtitle?S.subtitle+' — ':'')+(S.goal||HELP);
$('go').onclick=()=>{$('ov').style.display='none';setScore(0);running=true;start();last=performance.now();requestAnimationFrame(loop);};
function loop(t){if(!running)return;const dt=Math.min(0.05,(t-last)/1000);last=t;step(dt);requestAnimationFrame(loop);}
</script></body></html>'''

_GAMES_JS = {
    'dodge': r'''const HELP='Drag to move. Catch '+S.good+', avoid '+S.bad+'.';let items=[],spawn=0,lives=3,x;
function start(){items=[];lives=3;x=W/2;spawn=0;}
function step(dt){if(px!==null)x+=(px-x)*Math.min(1,dt*12);spawn-=dt;const sp=(160+score*4)*S.speed*devicePixelRatio;
if(spawn<=0){spawn=Math.max(0.25,0.9-score*0.01)/S.speed*1.4;items.push({x:Math.random()*W*0.9+W*0.05,y:-40,good:Math.random()<0.55});}
g.fillStyle=TH[0];g.fillRect(0,0,W,H);const s=44*devicePixelRatio,py2=H-s*1.6;
for(const it of items){it.y+=sp*dt;emoji(it.good?S.good:S.bad,it.x,it.y,s*0.9);if(Math.abs(it.x-x)<s*0.8&&Math.abs(it.y-py2)<s*0.8){it.y=H*3;if(it.good)setScore(score+1);else if(--lives<=0)over('Game over','Score '+score);}}
items=items.filter(i=>i.y<H+60);emoji(S.player,x,py2,s);g.fillStyle=TH[1];g.font=(20*devicePixelRatio)+'px sans-serif';g.fillText('♥'.repeat(Math.max(0,lives)),W/2,64*devicePixelRatio);}''',
    'snake': r'''const HELP='Swipe to steer. Eat '+S.good+'.';let N=16,body,dir,food,acc;
function start(){body=[[8,8],[7,8],[6,8]];dir='R';swipe=null;acc=0;place();}
function place(){do{food=[Math.floor(Math.random()*N),Math.floor(Math.random()*N)];}while(body.some(b=>b[0]===food[0]&&b[1]===food[1]));}
function step(dt){acc+=dt;const every=0.22/S.speed*1.5;const c=Math.min(W,H*0.8)/N,ox=(W-c*N)/2,oy=(H-c*N)/2+20;
if(swipe){const opp={L:'R',R:'L',U:'D',D:'U'};if(swipe!==opp[dir])dir=swipe;swipe=null;}
while(acc>=every){acc-=every;const h=body[0],d={L:[-1,0],R:[1,0],U:[0,-1],D:[0,1]}[dir],n=[h[0]+d[0],h[1]+d[1]];
if(n[0]<0||n[1]<0||n[0]>=N||n[1]>=N||body.some(b=>b[0]===n[0]&&b[1]===n[1])){over('Game over','Length '+body.length);return;}
body.unshift(n);if(n[0]===food[0]&&n[1]===food[1]){setScore(score+1);place();}else body.pop();}
g.fillStyle=TH[0];g.fillRect(0,0,W,H);g.strokeStyle=TH[1]+'55';g.strokeRect(ox,oy,c*N,c*N);emoji(S.good,ox+food[0]*c+c/2,oy+food[1]*c+c/2,c*0.9);
body.forEach((b,i)=>{g.fillStyle=i?TH[1]:TH[2];g.beginPath();g.roundRect(ox+b[0]*c+1,oy+b[1]*c+1,c-2,c-2,c/4);g.fill();});}''',
    'breakout': r'''const HELP='Drag the paddle. Break every brick.';let bx,by,vx,vy,pad,bricks,lives;
function start(){lives=3;bricks=[];const cols=7,rows=6;for(let r=0;r<rows;r++)for(let c=0;c<cols;c++)bricks.push({c,r,on:true});reset();pad=W/2;}
function reset(){bx=W/2;by=H*0.6;const s=(380+score*3)*S.speed*0.7*devicePixelRatio;vx=s*0.6*(Math.random()<.5?-1:1);vy=-s;}
function step(dt){if(px!==null)pad+=(px-pad)*Math.min(1,dt*14);const pw=W*0.22,ph=14*devicePixelRatio,py2=H-60*devicePixelRatio,r=9*devicePixelRatio;
bx+=vx*dt;by+=vy*dt;if(bx<r||bx>W-r)vx=-vx;if(by<90*devicePixelRatio)vy=Math.abs(vy);
if(by>py2-r&&by<py2+ph&&Math.abs(bx-pad)<pw/2){vy=-Math.abs(vy);vx+=(bx-pad)*4;}
if(by>H){if(--lives<=0){over('Game over','Score '+score);return;}reset();}
const bw=W/7,bh=26*devicePixelRatio,top=110*devicePixelRatio;g.fillStyle=TH[0];g.fillRect(0,0,W,H);
for(const b of bricks){if(!b.on)continue;const x=b.c*bw,y=top+b.r*bh;if(bx>x&&bx<x+bw&&by>y&&by<y+bh){b.on=false;vy=-vy;setScore(score+1);}
g.fillStyle=`hsl(${260+b.r*18} 80% ${55+b.r*4}%)`;g.fillRect(x+2,y+2,bw-4,bh-4);}
if(bricks.every(b=>!b.on)){over('You win!','Score '+score);return;}
g.fillStyle=TH[2];g.fillRect(pad-pw/2,py2,pw,ph);g.beginPath();g.arc(bx,by,r,0,7);g.fill();g.fillStyle=TH[1];g.font=(20*devicePixelRatio)+'px sans-serif';g.fillText('♥'.repeat(lives),W/2,70*devicePixelRatio);}''',
    'quiz': r'''const HELP='Tap the right answer.';let qi=0;const box=$('quiz');
function start(){qi=0;cv.style.display='none';box.style.display='flex';show();}
function show(){if(qi>=S.questions.length){box.style.display='none';cv.style.display='block';over('Done!',score+' / '+S.questions.length);return;}
const q=S.questions[qi];box.innerHTML='';const h=document.createElement('h2');h.textContent=(qi+1)+'. '+q.q;box.appendChild(h);
q.options.forEach((o,i)=>{const b=document.createElement('button');b.textContent=o;b.onclick=()=>{const ok=i===q.answer;b.style.background=ok?'#16a34a':'#b91c1c';
if(ok)setScore(score+1);else box.children[q.answer+1].style.background='#16a34a';setTimeout(()=>{qi++;show();},ok?600:1400);};box.appendChild(b);});}
function step(){}''',
    'memory': r'''const HELP='Find all pairs.';const grid=$('grid');let open=[],found=0,moves=0,lock=false;
function start(){const deck=S.pairs.concat(S.pairs).map(e=>({e,k:Math.random()})).sort((a,b)=>a.k-b.k);grid.innerHTML='';open=[];found=0;moves=0;lock=false;
cv.style.display='none';grid.style.display='grid';deck.forEach(d=>{const c=document.createElement('div');c.className='card';c.dataset.e=d.e;c.textContent='';
c.onclick=()=>{if(lock||c.classList.contains('open'))return;c.classList.add('open');c.textContent=d.e;open.push(c);if(open.length===2){moves++;lock=true;
const [a,b]=open;if(a.dataset.e===b.dataset.e){found++;setScore(found);open=[];lock=false;if(found===S.pairs.length)setTimeout(()=>{grid.style.display='none';cv.style.display='block';over('Solved!',moves+' moves');},500);}
else setTimeout(()=>{a.classList.remove('open');b.classList.remove('open');a.textContent='';b.textContent='';open=[];lock=false;},800);}};grid.appendChild(c);});}
function step(){}''',
    'flyer': r'''const HELP='Tap to fly. Pass through the gaps.';let y,v,walls,acc;
function start(){y=H/2;v=0;walls=[];acc=0;tapped=false;}
function step(dt){const gr=1500*devicePixelRatio,sp=(200+score*5)*S.speed*0.8*devicePixelRatio,s=40*devicePixelRatio,x=W*0.25,gap=Math.max(H*0.22,H*0.34-score*4);
if(tapped){v=-520*devicePixelRatio;tapped=false;}v+=gr*dt;y+=v*dt;acc-=dt;if(acc<=0){acc=1.6/S.speed*1.3;walls.push({x:W+40,top:Math.random()*(H-gap-200)+100,passed:false});}
g.fillStyle=TH[0];g.fillRect(0,0,W,H);g.fillStyle=TH[1];
for(const w of walls){w.x-=sp*dt;g.fillRect(w.x,0,60*devicePixelRatio,w.top);g.fillRect(w.x,w.top+gap,60*devicePixelRatio,H);
if(!w.passed&&w.x+60*devicePixelRatio<x){w.passed=true;setScore(score+1);}
if(x+s/2>w.x&&x-s/2<w.x+60*devicePixelRatio&&(y-s/2<w.top||y+s/2>w.top+gap)){over('Game over','Score '+score);return;}}
walls=walls.filter(w=>w.x>-100);if(y>H||y<0){over('Game over','Score '+score);return;}emoji(S.player,x,y,s);}''',
}


def game_html(spec):
    """A complete offline HTML5 game. It cannot load anything: a strict Content Security Policy blocks every request."""
    kind = spec['game']
    return (_SHELL.replace('__CSP__', _CSP).replace('__SPEC__', _js_json(spec)).replace('__THEME__', _js_json(list(THEMES[spec['theme']])))
            .replace('__GAME__', _GAMES_JS[kind]))

# ----------------------------------------------------------------------------------------------- video storyboard

COLORS = {'night': '#0b0618', 'purple': '#3b1d6e', 'blue': '#0c2a4a', 'green': '#0b3320', 'red': '#4a0c0c', 'orange': '#4a2a06', 'black': '#000000',
          'gold': '#3d2f05', 'teal': '#063b3b', 'pink': '#4a0c35', 'grey': '#1f1f24'}


def video_prompt(request, language='de'):
    de = language == 'de'
    schema = ('{"title":"…","scenes":[{"title":"…","text":"kurzer Bildschirmtext","narration":"gesprochener Satz","seconds":5,"color":"night|purple|blue|green|red|orange|black|gold|teal|pink|grey","icon":"🎬"}]}'
              if de else
              '{"title":"…","scenes":[{"title":"…","text":"short on-screen text","narration":"spoken sentence","seconds":5,"color":"night|purple|blue|green|red|orange|black|gold|teal|pink|grey","icon":"🎬"}]}')
    return (('Plane ein kurzes Erklär- oder Story-Video aus 4–10 Szenen. Antworte nur mit JSON nach diesem Schema: ' if de else
             'Plan a short explainer or story video of 4–10 scenes. Answer only with JSON following this schema: ') + schema
            + (' Bildschirmtext höchstens 2 kurze Zeilen. Sprache: Deutsch.' if de else ' On-screen text at most 2 short lines.')
            + ('\nWunsch: ' if de else '\nRequest: ') + str(request)[:2000])


def video_plan(plan, request=''):
    p = plan if isinstance(plan, dict) else {}
    scenes = []
    for sc in (p.get('scenes') or [])[:30] if isinstance(p.get('scenes'), list) else []:
        if not isinstance(sc, dict):
            continue
        title, text, narration = _s(sc.get('title'), '', 70), _s(sc.get('text'), '', 160), _s(sc.get('narration'), '', 400)
        if not (title or text or narration):
            continue
        scenes.append({'title': title, 'text': text, 'narration': narration, 'seconds': _n(sc.get('seconds'), 5, 2, 15),
                       'color': COLORS.get(sc.get('color'), COLORS['night']), 'icon': _emoji(sc.get('icon'), '')})
    if not scenes:
        raise ValueError('no scenes')
    return {'title': _s(p.get('title'), _s(request, 'GENESIS Video', 60), 60), 'scenes': scenes,
            'seconds': round(sum(s['seconds'] for s in scenes), 1)}

# ----------------------------------------------------------------------------------------------- own tools

# Names a tool may not touch (matched as whole identifiers). The sandbox blocks the network anyway; this keeps tools pure.
FORBIDDEN_JS = ('fetch', 'XMLHttpRequest', 'WebSocket', 'EventSource', 'import', 'require', 'eval', 'Function', 'setTimeout', 'setInterval',
                'localStorage', 'sessionStorage', 'indexedDB', 'document', 'navigator', 'window', 'location', 'postMessage', 'Worker',
                'sendBeacon', 'GENESIS', 'Android', 'prompt', 'alert', 'confirm', 'innerHTML', '__proto__', 'constructor', 'globalThis',
                'top', 'parent', 'opener', 'self', 'frames', 'caches', 'crypto', 'WebAssembly', 'Proxy', 'Reflect')
_FORBIDDEN_RE = re.compile(r'(?<![\w$.])(?:' + '|'.join(re.escape(w) for w in FORBIDDEN_JS) + r')(?![\w$])|\.\s*(?:constructor|__proto__)\b')


def tool_prompt(request, language='de'):
    de = language == 'de'
    return (('Schreibe ein kleines JavaScript-Werkzeug. Antworte nur mit JSON: {"name":"…","description":"…","code":"function run(input){ … return text; }",'
             '"tests":[{"input":"…","expect":"…"}]}. run bekommt einen Text und gibt einen Text zurück. Kein Netzwerk, keine Bibliotheken, '
             'kein DOM. Mindestens 3 Tests mit exakt erwarteter Ausgabe.' if de else
             'Write a small JavaScript tool. Answer only with JSON: {"name":"…","description":"…","code":"function run(input){ … return text; }",'
             '"tests":[{"input":"…","expect":"…"}]}. run receives a string and returns a string. No network, no libraries, no DOM. '
             'At least 3 tests with the exact expected output.') + ('\nAufgabe: ' if de else '\nTask: ') + str(request)[:2000])


_BEFORE_REGEX = re.compile(r'(?:^|[(,=:\[!&|?{};+\-*%<>~^\n]|\b(?:return|typeof|case|in|of|do|else|void|delete))\s*$')


def code_only(code, texts=None):
    """The code without comments and without the contents of strings and patterns: those are data. What stands in ${…} of a template runs, so it stays.
    texts: a list that takes the contents of the strings."""
    out = []; i = 0; n = len(code); depth = 0; templates = []; text = False; since = 0
    texts = [] if texts is None else texts
    while i < n:
        ch = code[i]
        if text:                                                      # inside a template string
            if ch == '\\':
                i += 2
            elif ch == '`':
                texts.append(code[since:i]); text = False; out.append('" '); i += 1
            elif code.startswith('${', i):
                texts.append(code[since:i]); templates.append(depth); depth += 1; text = False; out.append('"+('); i += 2
            else:
                i += 1
            continue
        if code.startswith('//', i):
            j = code.find('\n', i); i = n if j < 0 else j
        elif code.startswith('/*', i):
            j = code.find('*/', i + 2); i = n if j < 0 else j + 2; out.append(' ')
        elif ch in '"\'':
            j = i + 1
            while j < n and code[j] != ch and code[j] != '\n':
                j += 2 if code[j] == '\\' else 1
            texts.append(code[i + 1:j]); i = j + 1; out.append('""')
        elif ch == '`':
            text = True; out.append(' "'); i += 1; since = i
        elif ch == '}' and templates and depth - 1 == templates[-1]:
            templates.pop(); depth -= 1; text = True; out.append(')+"'); i += 1; since = i
        elif ch == '/' and _BEFORE_REGEX.search(''.join(out[-24:])):
            j = i + 1; group = False
            while j < n and code[j] != '\n' and (group or code[j] != '/'):
                if code[j] == '\\':
                    j += 1
                elif code[j] == '[':
                    group = True
                elif code[j] == ']':
                    group = False
                j += 1
            j += 1
            while j < n and code[j].isalpha():
                j += 1
            i = j; out.append('""')
        else:
            depth += (ch == '{') - (ch == '}'); out.append(ch); i += 1
    return ''.join(out)


_ESCAPE = re.compile(r'\\(?:u\{([0-9A-Fa-f]{1,8})\}|u([0-9A-Fa-f]{4})|x([0-9A-Fa-f]{2})|.)', re.S)


def disguised(texts):
    """A plain letter, digit, _ or $ written as an escape hides a name: "con\\u0073tructor". Umlauts, signs and emojis written this way are fine."""
    for t in texts:
        for m in _ESCAPE.finditer(t):
            value = m.group(1) or m.group(2) or m.group(3)
            if value and int(value, 16) < 128 and re.match(r'[\w$]', chr(int(value, 16))):
                return True
    return False


# Names that run text as code or reach outside stay closed even when a program gives one of its own variables such a name.
_OWN_NAMES = frozenset(('document', 'navigator', 'window', 'location', 'prompt', 'alert', 'confirm', 'top', 'parent', 'opener', 'self', 'frames', 'caches', 'crypto'))


_NAME = re.compile(r'[A-Za-z_$][\w$]*')


def declared(bare):
    """Names the program gives itself. "top" or "parent" as a variable of hers has nothing to do with the browser window."""
    names = set(re.findall(r'\b(?:function|class)\s+([A-Za-z_$][\w$]*)', bare))
    for m in re.finditer(r'\b(?:let|const|var)\b', bare):              # let a = f(1, 2), b = [], {c, d: e} = x;
        depth = 0; wanted = True; i = m.end(); n = len(bare)
        while i < n:
            ch = bare[i]
            if wanted and ch in '[{':                                  # a pattern: every name in it counts
                end = i; inner = 0
                while end < n:
                    inner += (bare[end] in '[{(') - (bare[end] in ']})'); end += 1
                    if not inner:
                        break
                names |= set(_NAME.findall(bare[i:end])); i = end; wanted = False
                continue
            if wanted and (ch.isalpha() or ch in '_$'):
                word = _NAME.match(bare, i); names.add(word.group(0)); i = word.end(); wanted = False
                continue
            if ch in '([{':
                depth += 1
            elif ch in ')]}':
                depth -= 1
                if depth < 0:
                    break
            elif ch == ';' and not depth:
                break
            elif ch == ',' and not depth:
                wanted = True
            i += 1
    for part in re.findall(r'\bfunction\b[^(]*\(([^)]*)\)', bare) + re.findall(r'\(([^()]*)\)\s*=>', bare):
        names |= set(_NAME.findall(part))
    return names | set(re.findall(r'(?<![\w$.])([A-Za-z_$][\w$]*)\s*=>', bare))


def tool_spec(plan):
    p = plan if isinstance(plan, dict) else {}
    code = p.get('code') if isinstance(p.get('code'), str) else ''
    if not code.strip() or len(code) > 12000:
        raise ValueError('The tool has no usable code.')
    if not re.search(r'function\s+run\s*\(', code):
        raise ValueError('The tool must define function run(input).')
    texts = []; bare = code_only(code, texts)
    own = declared(bare) & _OWN_NAMES
    hit = next((m for m in _FORBIDDEN_RE.finditer(bare) if m.group(0) not in own), None)
    if not hit and re.search(r'constructor|__proto__', code) or '\\' in bare or disguised(texts):
        raise ValueError('The tool uses something that is not allowed: escape sequences or prototype access')
    if hit:
        raise ValueError('The tool uses something that is not allowed: ' + hit.group(0).strip('. '))
    return _proved_by(p, code)


def _proved_by(p, code):
    """Name, description and tests of a program. Without two tests nothing is proven."""
    tests = []
    for t in (p.get('tests') or [])[:12] if isinstance(p.get('tests'), list) else []:
        if isinstance(t, dict) and isinstance(t.get('input'), (str, int, float)) and isinstance(t.get('expect'), (str, int, float)):
            tests.append({'input': str(t['input'])[:2000], 'expect': str(t['expect'])[:2000]})
    if len(tests) < 2:
        raise ValueError('The tool needs at least two tests.')
    name = _s(p.get('name'), 'Tool', 48)
    return {'name': name, 'description': _s(p.get('description'), '', 200), 'code': code, 'tests': tests}


def program_spec(plan, lang):
    """Update 78: a program in another language (native_langs). It only ever runs in a sealed page of its own, without a network, without files
    and without a way into the app; so no word has to be forbidden here. It must be there, it must be her own answer, and it needs tests."""
    import native_langs as langs
    p = plan if isinstance(plan, dict) else {}
    code = langs.whole(lang, p['code'].replace('\r\n', '\n')) if isinstance(p.get('code'), str) else ''
    if not code.strip() or len(code) > 12000 or '\x00' in code:
        raise ValueError('The tool has no usable code.')
    if langs.copied(lang, code):
        raise ValueError('The answer repeats the example instead of solving the task.')
    return {**_proved_by(p, code), 'lang': lang}


def tool_html(spec):
    """Sandbox page: runs run(input) for each test (or one owner input) with no network and reports results."""
    return ('<!DOCTYPE html><html><head><meta charset="utf-8"><meta http-equiv="Content-Security-Policy" content="' + _CSP + '"></head><body><script>"use strict";\n'
            + spec['code'] + '\n;window.__genesisRun=function(input){try{var r=run(String(input));return JSON.stringify({ok:true,out:String(r)});}'
            'catch(e){return JSON.stringify({ok:false,out:String(e&&e.message||e)});}};</script></body></html>')

# ----------------------------------------------------------------------------------------------- dispatch helpers

def creation_prompt(kind, request, language='de'):
    import native_documents as documents
    if not isinstance(request, str) or not request.strip() or len(request) > 4000:
        raise ValueError('Describe what to create (up to 4000 characters).')
    if kind in ('docx', 'xlsx', 'pptx', 'pdf'):
        return {'prompt': documents.writing_prompt(kind, request, language), 'tokens': 1536 if kind != 'xlsx' else 1024, 'seconds': 900}
    if kind == 'game':
        return {'prompt': game_prompt(request, language), 'tokens': 900, 'seconds': 600}
    if kind == 'video':
        return {'prompt': video_prompt(request, language), 'tokens': 1100, 'seconds': 600}
    if kind == 'tool':
        return {'prompt': tool_prompt(request, language), 'tokens': 1100, 'seconds': 600}
    raise ValueError('Unknown creation.')


def strip_thinking(text):
    """The answer without a model's private reasoning block or surrounding code fence."""
    t = re.sub(r'<think>.*?</think>', '', str(text or ''), flags=re.S).strip()
    m = re.fullmatch(r'```(?:markdown|md)?\s*\n(.*?)\n```', t, flags=re.S)
    return m.group(1) if m else t
