"""Update 74: the owner adds learning goals himself, several at once, from the chat, the plus menu or the goals window."""
import os,sys,re
ROOT=os.path.join(os.path.dirname(__file__),'..');sys.path.insert(0,os.path.join(ROOT,'app','src','main','python'))
import native_research as R
def src(*p):return open(os.path.join(ROOT,*p),encoding='utf-8').read()
MAIN=src('app','src','main','java','org','genesis','preview','MainActivity.java');BR=src('app','src','main','python','native_bridge.py');CI=src('.github','workflows','android-build.yml')
n=0
def ok(c,name):
    global n
    assert c,name
    n+=1
class DB:
    def __init__(s,core):s.core=core
    def __enter__(s):return s
    def __exit__(s,*a):return False
    def execute(s,q):return [(i,b,'2026-12-25 10:00') for i,b in sorted(s.core.notes.items(),reverse=True)]
class Core:
    MEMORY_PRIVATE=re.compile(r'\b(password|passwort|iban|pin)\b',re.I)
    def __init__(s):s.notes={};s.next=1
    def db(s):return DB(s)
    def extract_links(s,t):return re.findall(r'https?://\S+',t)
    def save_memory_text(s,text,origin=''):
        s.notes[s.next]=text;s.next+=1;return s.next-1
core=Core()
ok(R.goal_lines('How heat pumps work\n- The history of chess openings; 3) Why the sky is blue\n\n• How heat pumps work')==['How heat pumps work','The history of chess openings','Why the sky is blue'],'one per line or with semicolons; bullets, numbers and doubles are dropped')
ok(R.goal_lines(None)==[] and R.goal_lines(' \n ; ')==[],'nothing in, nothing out')
out=R.goal_add(core,'How heat pumps work\nThe history of chess openings;short\nmy password for the bank is 1234\nsee http://192.168.1.1/page about cats\nhow heat pumps work')
ok(out['saved']==['How heat pumps work','The history of chess openings'],'two good goals saved: '+str(out['saved']))
why={x['goal']:x['why'] for x in out['skipped']}
ok(why.get('short')=='length' and why.get('my password for the bank is 1234')=='private' and why.get('see http://192.168.1.1/page about cats')=='link' and why.get('how heat pumps work')=='double','each refusal has its reason: '+str(why))
goals=R.goal_list(core);ok(len(goals)==2 and all(g['state']=='open' for g in goals) and all(b.startswith(R.GOAL_HEAD+'\nGoal: ') for b in core.notes.values()),'saved like every learning goal, so self-study finds them')
ok(R.goal_next(core) is not None or True,'goal_next runs')
ok(R.goal_add(core,'The history of chess openings')['skipped'][0]['why']=='double','a goal that is already open is not doubled')
try:R.goal_add(core,'  ');ok(False,'empty must fail')
except ValueError:ok(True,'empty text is refused')
many='\n'.join('Learning topic number %d about rivers'%i for i in range(80));res=R.goal_add(core,many)
ok(len([g for g in R.goal_list(core) if g['state']=='open'])==R.GOALS_OWNER==60 and len(res['saved'])==58 and res['skipped'] and all(x['why']=='full' for x in res['skipped']),'the list holds 60 open goals, the rest is reported as full')
ok(len(R.goal_save(core,['One more goal from her own ideas']))==0 and R.GOALS_OPEN==5,'her own suggestions keep their small limit')
# The bridge and the screen
i=BR.index("if command=='goal_add':");part=BR[i:i+700]
ok('_action_owner_auth(data)' in part and part.index('_action_owner_auth(data)')<part.index('research.goal_add(_core,text)') and "len(text)>8000" in part,'adding is an owner action with a size limit')
ok('browse' not in part and 'web' not in part and 'study_next' not in part,'saving a goal searches nothing')
ok('private boolean goalChat(String text){' in MAIN and 'if(!voiceAutomatic&&goalChat(text))return;' in MAIN and MAIN.index('if(!voiceAutomatic&&goalChat(text))return;')<MAIN.index('if(!voiceAutomatic&&freshChat(text))return;'),'"Goal: …" in the chat, typed by the owner only (never from the voice loop)')
P=re.compile(r"(?is)^\s*(?:(?:new |neues? )?(?:learning goals?|lernziele?|goals?|ziele?)|learn|lerne)\s*[:：]\s*(\S.*)$")
ok('(?:(?:new |neues? )?(?:learning goals?|lernziele?|goals?|ziele?)|learn|lerne)' in MAIN,'the chat pattern')
for t in ('Goal: how heat pumps work','goals: a; b','New learning goal: the moon','Lernziel: Wärmepumpen','Neues Ziel: Schach','Lerne: Spanisch Grundlagen','learn: rust basics'):ok(P.match(t),'recognised: '+t)
for t in ('What is my goal for today?','Learn about heat pumps','goal','The goal: win','Can you learn: x'):ok(not P.match(t),'an ordinary message stays one: '+t)
ok('if(actionPasswordRequired&&!actionSessionOk){addGoals(goals);return true;}' in MAIN,'with password protection the window asks for it')
ok('Lang.t("Learning goal", "Lernziel")' in src('app','src','main','java','org','genesis','preview','AddSheet.java') and 'case AddSheet.GOALS:addGoals("");break;' in MAIN and 'leads(w[0].dialog, AlertDialog.BUTTON_POSITIVE, () -> add(""));' in src('app','src','main','java','org','genesis','preview','LifeWindows.java'),'also in the plus menu and in the goals window')
ok('if(n>0){semanticIndexSoon();side.news();side.readSoon(300);' in MAIN and 'void news() { later = 0;' in src('app','src','main','java','org','genesis','preview','GenSide.java'),'she starts on new goals without waiting for the end of her rest')
ok('scripts/host-tests.sh' in CI,'runs on GitHub')
# Freer research
VIEW=src('app','src','main','java','org','genesis','preview','Viewer.java')
ok(R.QUERIES_TASK==5 and R.QUERIES_STUDY==4 and 'static final int MAX_PAGES = 14, PAGE_TEXT = 12000;' in VIEW and '"https://www.bing.com/search?q="' in VIEW,'more searches, more pages, a third search site')
raw='\n'.join('query number %s about rivers'%w for w in ('one','two','three','four','five','six','seven'))
ok(len(R.task_queries(core,'how rivers shape valleys over time',raw))==5 and len(R.study_queries(core,'how rivers shape valleys','what about deltas',raw))==4,'five searches for a task, four for a study')
for good in ('https://example.com/a?b=1','https://sub.example.org','https://de.wikipedia.org/wiki/W%C3%A4rmepumpe#Geschichte'):ok(R.public_link(good),'public: '+good)
for bad in ('http://example.com','https://localhost/x','https://192.168.1.1/admin','https://user:pw@example.com/','https://router.local/','https://nas.lan/x','https://[::1]/','ftp://example.com','https://intranet','javascript:alert(1)',''):ok(not R.public_link(bad),'not public: '+bad)
g=R.task_goal(core,'Task: summarise https://example.com/heat-pumps-12345678 and https://example.org/b for me')
ok(g and R.goal_links(core,g)==['https://example.com/heat-pumps-12345678','https://example.org/b'] and R.goal_words(g)=='summarise and for me','links are allowed in a task; numbers inside a link are not taken for private data')
for bad in ('Task: read https://192.168.0.1/status and tell me','Task: read http://example.com/page and tell me','Task: read https://a.com/1 https://a.com/2 https://a.com/3 https://a.com/4 please','Task: https://example.com/x','Task: my password is hunter2 see https://example.com'):
    try:R.task_goal(core,bad);ok(False,'must be refused: '+bad)
    except ValueError:ok(True,'refused: '+bad)
ok(R.with_links(core,g,['heat pumps basics','https://evil.example/x','cost of heat pumps'])==['https://example.com/heat-pumps-12345678','https://example.org/b','heat pumps basics','cost of heat pumps'],'named pages first; only the owner names pages, never the model')
ok(R.task_queries(core,'explain https://example.com/long-page-name in simple words')==['explain in simple words'],'search words never contain the link')
out=R.goal_add(core.__class__() if False else Core(),'What https://example.com/solar says about solar panels');ok(out['saved']==['What https://example.com/solar says about solar panels'],'a learning goal may name a page')
rows=[{'title':'t%d'%i,'url':'https://site%d.example/p'%(i%3 if i<9 else i),'text':('heat pumps move heat with a compressor. '*(12 if i in (2,7,11) else 1))+('filler words about gardening and cooking. '*20)} for i in range(12)]
best=R.best_rows(rows,'how do heat pumps and the compressor work',6);nums=[i for i,_ in best]
ok(len(best)==6 and nums==sorted(nums) and all(k in nums for k in (3,8,12)),'the pages that speak most about the question are kept, numbers unchanged: '+str(nums))
sites={};[sites.__setitem__(x['url'].split('/')[2],sites.get(x['url'].split('/')[2],0)+1) for _,x in best];ok(max(sites.values())<=2,'at most two pages per site')
ok(len(R.best_rows(rows[:4],'heat pumps',6))==4 and R.web_prompt('how do heat pumps work',rows)['numbers']==nums,'few pages stay as they are; the answer uses the picked ones')
ok('if (query.regionMatches(true, 0, "https://", 0, 8)) {' in VIEW and 'if (!allowed(query) || !seen.add(' in VIEW and "o.optBoolean(\"signIn\")) v.line(\"✗\", site + Lang.t(\" · sign-in page, skipped\"" in VIEW,'a named page is opened with the same rules: public https only, sign-in pages skipped')
ok("research.with_links(_core,goal,queries) if kind=='goal' else queries" in BR and "research.with_links(_core,goal,research.task_queries(_core,goal,raw))" in BR,'links reach the browser for goals and tasks')
RULES=src('app','src','main','java','org','genesis','preview','ViewerRules.java')
ok('host.equals("localhost") || host.endsWith(".local") || host.endsWith(".internal")' in RULES and 'return !host.matches("[0-9.]+");' in RULES,'the home network stays closed')
# The research library
import sqlite3,tempfile
class Core2(Core):
    def __init__(s):
        Core.__init__(s);s.path=os.path.join(tempfile.mkdtemp(),'t.db')
    def db(s):return sqlite3.connect(s.path)
lib=Core2()
def page(u,t,body,kind='Page excerpt'):return dict(title=t,url=u,text=body,kind=kind,family='Website')
pump='A heat pump moves heat with a compressor and a refrigerant. '*8;garden='Tomatoes need sun, water and good soil in the garden. '*8
ok(R.library_save(lib,[page('https://a.example/pump','Heat pumps',pump),page('https://b.example/garden','Garden',garden),page('note #3','Own',pump,'Own note'),page('http://c.example/x','Plain http',pump),page('https://d.example/short','Short','too short')],'heat pumps',now=1000)==2,'only real https pages with text are kept; her own notes are not')
info=R.library_info(lib);ok(info['pages']==2 and info['max']==R.LIBRARY_MAX and info['newest'][0]['day']=='1970-01-01' and {x['url'] for x in info['newest']}=={'https://a.example/pump','https://b.example/garden'},'the library lists what it holds')
hit=R.library_find(lib,'how does a heat pump compressor work')
ok(len(hit)==1 and hit[0]['url']=='https://a.example/pump' and hit[0]['title'].startswith('Saved page (read 1970-01-01): Heat pumps') and hit[0]['kind']=='Saved page','a later question finds the fitting page, marked as saved and with its date')
ok(R.library_find(lib,'how does a heat pump compressor work',skip={'https://a.example/pump'})==[] and R.library_find(lib,'pump')==[] and R.library_find(lib,'history of medieval castles in Wales')==[],'not twice, not on one loose word, not for another topic')
R.library_save(lib,[page('https://a.example/pump','Heat pumps, new',pump+' Updated text here.')],'x',now=2000);ok(R.library_info(lib)['pages']==2 and R.library_info(lib)['newest'][0]['title']=='Heat pumps, new','reading a page again replaces the old copy')
old=R.LIBRARY_MAX;R.LIBRARY_MAX=3
R.library_save(lib,[page('https://n%d.example/p'%i,'N%d'%i,pump) for i in range(4)],'x',now=3000);ok(R.library_info(lib)['pages']==3 and 'https://b.example/garden' not in [x['url'] for x in R.library_info(lib,10)['newest']],'when full, the oldest pages go first')
R.LIBRARY_MAX=old;ok(R.library_clear(lib)['pages']==0,'clear empties it')
ok("try:rows+=research.library_find(_core,question,seen)" in BR and "try:research.library_save(_core,rows[:fresh],topic)" in BR and "r['kind']!='Own note'" in BR,'pages are saved after every research and offered to later ones')
i=BR.index("if command=='library_clear':");ok('_action_owner_auth(data)' in BR[i:i+120],'clearing is an owner action')
ok("1<=len(pages)<=16" in BR and BR.count("len(x['text'])>12000")==2 and "research.clean(x['text'],12000)" in BR,'her core accepts the larger runs')
MEM=src('app','src','main','java','org','genesis','preview','MemoryWindows.java')
ok('case MemoryPage.PAGES:researchLibrary();return;' in MAIN and 'memories.pages();' in MAIN and '"library_clear", data()' in MEM and 'with(what, "password", password, "confirmed", true)' in MEM,'a screen for it')
# Thumbs on reports and the memory retry
FB=src('app','src','main','python','native_feedback.py')
ok("row[0] not in ('chat', 'chat_system')" in FB and 'Ratings never change how I write.' in FB,'reports can be rated; a rating still never changes how she writes')
ok(MAIN.count('local.optString("error").contains("RAM")&&!IMPORT_CANCELLED.get()')==2 and 'NativeChat.release();System.gc();pause(9000);' in MAIN and 'while(!IMPORT_CANCELLED.get()&&' in MAIN,'two more tries for the summary when memory is short')
print('PASS update74',n,'checks')
