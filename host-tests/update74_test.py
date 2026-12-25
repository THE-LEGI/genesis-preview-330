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
out=R.goal_add(core,'How heat pumps work\nThe history of chess openings;short\nmy password for the bank is 1234\nsee https://example.com/page about cats\nhow heat pumps work')
ok(out['saved']==['How heat pumps work','The history of chess openings'],'two good goals saved: '+str(out['saved']))
why={x['goal']:x['why'] for x in out['skipped']}
ok(why.get('short')=='length' and why.get('my password for the bank is 1234')=='private' and why.get('see https://example.com/page about cats')=='private' and why.get('how heat pumps work')=='double','each refusal has its reason: '+str(why))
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
ok('Lang.t("🎯  New learning goals","🎯  Neue Lernziele")' in MAIN and 'case 13:addGoals("");break;' in MAIN and 'setNeutralButton(Lang.t("＋ Add my own","＋ Eigene hinzufügen"),(d,w)->addGoals(""))' in MAIN,'also in the plus menu and in the goals window')
ok('if(n>0){semanticIndexSoon();studyIdleUntil=0;studySoon();}' in MAIN,'she starts on new goals without the half-hour wait')
ok('update74_test.py' in CI,'runs on GitHub')
print('PASS update74',n,'checks')
