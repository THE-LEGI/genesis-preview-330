"""English-first routing, deterministic arithmetic, private learning plan and voice UI source checks.
Android synthesis, rendering and permissions still need device tests."""
import json,pathlib,sys,tempfile,re
from unittest.mock import patch
root=pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0,str(root/'app/src/main/python'))
import native_bridge as b,native_free as f,native_cloud as c
n=0
def check(x,description):
 global n
 assert x,description
 n+=1;print('PASS',description)
def call(op,**data):return json.loads(b.dispatch(op,json.dumps(data)))
with tempfile.TemporaryDirectory() as d:
 b.configure(d);pw='Genesis-English-Owner-123456'
 check('error' in call('ask',text='Intelligence review'),'locked review fails closed')
 check(call('create',password=pw,confirm=pw)['unlocked'],'fresh vault')
 expected=re.search(r"(?m)^\s*versionName\s+'([^']+)'",(root/'app/build.gradle').read_text()).group(1)
 check(call('status')['version']==expected,'core and Android version agree')
 b.set_language('en')     # Update 78: like the app, which always says its language first; built-in answers follow it
 check('Hello' in call('ask',text='hallo')['answer'],'English greeting')
 check(any(w in call('ask',text='show genesis capabilities')['answer'] for w in ('software development jobs','Entwicklungsaufträge')),'self-developed capability command preserved in local fixture')
 check(any(w in call('ask',text='Was kannst du?')['answer'] for w in ('software development jobs','Entwicklungsaufträge')),'capability response')
 for question,result in [('What is 127 multiplied by 34? Explain your calculation.',4318),('Calculate 999999999 times 999999999',999999998000000001),('Compute -8 plus 3',-5),('Calculate 10 minus -3',13),('What is 0 multiplied by 12?',0)]:
  response=call('ask',text=question);check(response['origin']=='Local exact integer arithmetic' and str(result) in response['answer'],question)
 check('Use the owner’s language' in call('native_context')['system'],'local model answers in the owner\'s language')
 with patch.object(b._core,'fetch_public',side_effect=AssertionError('unexpected network')):
  before=b._core.DB.stat().st_size
  p=call('ask',text='Learning plan: photosynthesis');check('local review only' in p['answer'] and 'Learn dossier:' in p['answer'] and p['origin']=='GENESIS local learning plan','local learning plan no web')
  check('Reviewed 0 recent turns' in call('ask',text='Intelligence review')['answer'],'empty review')
  call('record_chat',text='bad example',answer='4 is prime.',kind='model',model='fixture')
  check('1 flagged' in call('ask',text='Intelligence review')['answer'],'recorded diagnostic aggregated')
  call('record_chat',text='Learning plan: photosynthesis',answer=p['answer'],kind='tool',tool_origin=p['origin'])
  check(not call('native_context')['messages'],'learning-plan output excluded from context')
 call('research_online',enabled=False,password=pw,confirmed=True)
 check(call('ask',text='Learn dossier: photosynthesis').get('error'),'web-disabled learning still blocked')
 call('research_online',enabled=True,password=pw,confirmed=True)
 check(call('ask',text='Learn dossier: photosynthesis').get('research_action')=='dossier_learn','learning still requires preview and owner approval')
 check('error' in call('chat_research',text='Learn dossier: photosynthesis',topic='photosynthesis',mode='dossier_learn'),'no unconfirmed memory write')
java=(root/'app/src/main/java/org/genesis/preview/MainActivity.java').read_text()
setup=(root/'app/src/main/java/org/genesis/preview/SetupWindows.java').read_text();voice=(root/'app/src/main/java/org/genesis/preview/VoiceController.java').read_text()
panel=setup.split('    void voice() {',1)[1].split('    private int tongue()',1)[0]
# Update 30: speech is bilingual (German first, English second); the English-only routing checks are obsolete.
# Update 78: one window of plain rows: reading aloud, her voice, how she speaks and listens, and the language.
check(all(x in panel for x in ('"Read answers aloud"','"My voice"','"How I speak"','"Language I speak and hear"','"How I listen"')),'top-level voice controls with language choice')
check('private void voiceMenu(){if(unlocked&&!closed&&hostReady)setup.voice();}' in java and 'case SettingsPage.VOICE:voiceMenu();return;' in java,'the voice window opens from the page Settings')
check('ALOUD = "voice-auto-english"' in setup and 'if (!on) h.go(Do.HUSH); put(ALOUD, on);' in setup and 'getBoolean("voice-auto-english",false)' in java and 'VoicePolicy.canAutoRead(' in java,'persistent opt-in gates automatic speech, off at first')
check('FINISHED="Speech finished."' in voice and 'VoiceController.FINISHED' in java and '"Keep this voice?"' in java and 'referenceAuthorized()' in java,'audition before owner acceptance source wiring')
check('candidateForVersion(this,installedVersion())' in java and 'pendingSourceBuild()' in java,'pending build and stale candidate checks')
print(f'{n} English voice/intelligence source and host checks passed')
