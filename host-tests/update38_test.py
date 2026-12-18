"""Update 38: one language at a time. Core messages follow the app language."""
import sys,os,re,json,pathlib,tempfile
ROOT=pathlib.Path(__file__).resolve().parents[1];sys.path.insert(0,str(ROOT/'app/src/main/python'))
import native_english as ne
n=0
def ok(c,m):
 global n
 if not c:raise AssertionError(m)
 n+=1;print('PASS',m)
src=(ROOT/'app/src/main/python/genesis_core.py').read_text(encoding='utf-8')
ok(len(ne.TEXT)==258 and all(k in src for k in ne.TEXT),'every entry of the table is a message the core really has')
raised=set(re.findall(r"raise ValueError\('((?:[^'\\]|\\.)*)'",src))
german=[m for m in raised if re.search('[äöüßÄÖÜ]',m)]
ok(german and all(m in ne.TEXT for m in german),'every core error with German letters has an English wording: '+str([m for m in german if m not in ne.TEXT][:3]))
ok(all(v and not re.search('[äöüßÄÖÜ]',v) for v in ne.TEXT.values()),'the English wordings contain no German letters')
ok(all(k.endswith((' ',':'))==v.endswith((' ',':')) and k[-1:].isalnum()==v[-1:].isalnum() for k,v in ne.TEXT.items()),'endings match, so sentences that continue still continue')
ne.set_language('de');ok(ne.shown('Bitte bestätigen.')=='Bitte bestätigen.','German app: the message stays German')
ne.set_language('en');ok(ne.shown('Bitte bestätigen.')=='Please confirm.','English app: the message is English')
ok(ne.shown('Office-Datei nicht lesbar: BadZipFile')=='The Office file cannot be read: BadZipFile','a message with a changing ending keeps its ending')
ok(ne.shown('Already English.')=='Already English.' and ne.shown(ValueError('Ungültige Einstellung.'))=='Invalid setting.','other messages pass through unchanged; exceptions are accepted')
ok(ne.set_language('en-GB')=='en' and ne.set_language('system')=='de' and ne.set_language(None)=='de','only English switches; anything else keeps German')
import native_bridge as b
with tempfile.TemporaryDirectory() as d:
 b.configure(pathlib.Path(d)/'app');pw='Owner-update38-test-3800'
 def call(c,**k):return json.loads(b.dispatch(c,json.dumps(k)))
 ok(call('create',password=pw,confirm=pw)['unlocked'],'owner setup')
 gc=b._core
 def boom(*a,**k):raise ValueError('Nur öffentliche HTTPS-Links ohne Parameter oder Fragment.')
 old=b._status;b._status=boom
 try:
  b.set_language('en');ok(call('status')['error']=='Only public HTTPS links without parameters or fragment.','the bridge answers in English when the app is English')
  b.set_language('de');ok(call('status')['error']=='Nur öffentliche HTTPS-Links ohne Parameter oder Fragment.','and in German when the app is German')
 finally:b._status=old
main=(ROOT/'app/src/main/java/org/genesis/preview/MainActivity.java').read_text(encoding='utf-8')
ok('bridge.callAttr("set_language",code)' in main and 'Lang.code()' in main,'the app tells the bridge its language before a call whenever it changed')
print(n,'Update 38 checks passed')
