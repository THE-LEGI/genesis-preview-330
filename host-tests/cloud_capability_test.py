"""Offline fixtures for real request adapters. No live credentials, device audio or network."""
import io,json,pathlib,sys,tempfile
from unittest.mock import patch
sys.path.insert(0,str(pathlib.Path(__file__).resolve().parents[1]/'app/src/main/python'))
import native_cloud as c,native_bridge as b
n=0
def ok(value,label):
 global n
 assert value,label
 n+=1;print('PASS '+label,flush=True)
def rejects(fn,label):
 try:fn()
 except ValueError:ok(True,label)
 else:raise AssertionError(label)
def call(cmd,**data):return json.loads(b.dispatch(cmd,json.dumps(data)))
def stream(answer='42',finish='stop',done=True):
 events=[{'choices':[{'delta':{'reasoning':'PRIVATE REASONING'},'finish_reason':None}]},{'choices':[{'delta':{'content':answer},'finish_reason':None}]},{'choices':[{'delta':{},'finish_reason':finish}]}]
 return io.BytesIO(b''.join(b'data: '+json.dumps(x).encode()+b'\n\n' for x in events)+(b'data: [DONE]\n\n' if done else b''))
class Progress:
 def __init__(self):self.outputs=[]
 def update(self,text):self.outputs.append(text)
with tempfile.TemporaryDirectory() as d:
 root=pathlib.Path(d);b.configure(root);pw='Owner-cloud-test-600';key='gsk_'+'A'*40
 ok('error' in call('cloud_status'),'locked status rejected')
 ok('error' in json.loads(b.cloud_chat_json(json.dumps({'text':'private'}))),'locked cloud blocked')
 ok(call('create',password=pw,confirm=pw)['unlocked'],'owner setup')
 ok('error' in call('cloud_key',key=key,password=pw),'key storage requires confirmation')
 ok('error' in call('cloud_key',key='not-a-key',password=pw,confirmed=True),'invalid key rejected')
 ok(call('cloud_key',key=key,password=pw,confirmed=True)['configured'],'key encrypted and stored')
 ok(key.encode() not in c.key_path(root).read_bytes(),'no plaintext credential')
 ok(key not in json.dumps(call('cloud_status')),'status never exposes key')
 ok('error' in json.loads(b.cloud_chat_json(json.dumps({'text':'private'}))),'saved key not consent')
 ok(call('cloud_enable',mode='fast',password=pw,confirmed=True)['mode']=='fast','explicit session authorization')
 ok('error' in call('cloud_transcribe',language='en'),'recording upload requires separate approval')
 calls=[]
 def fake(key_arg,path,body=None,content_type='application/json',stream=False):
  assert key_arg==key
  calls.append((path,body,content_type,stream))
  if path=='models':return io.BytesIO(json.dumps({'data':[{'id':'openai/gpt-oss-20b'},{'id':'openai/gpt-oss-120b'},{'id':'whisper-large-v3-turbo'}]}).encode())
  if path=='audio/transcriptions':return io.BytesIO(b'{"text":"Hello Genesis"}')
  payload=json.loads(body)
  if stream:return globals()['stream']('42')
  return io.BytesIO(json.dumps({'choices':[{'finish_reason':'stop','message':{'content':'Evidence-based answer.','annotations':[{'type':'url_citation','url_citation':{'url':'https://example.org/study','title':'Example study'}}]}}]}).encode())
 with patch.object(c,'request',fake):
  ok(call('cloud_models')['models']=={'fast':True,'quality':True,'hearing':True,'english_neural_preview':False},'authenticated model list parsed')
  ok('PASS' in call('cloud_probe')['answer'],'fixed actual inference fixture probe')
  call('remember',text='PRIVATE NOTE UNIQUE 987');call('record_chat',text='PRIVATE LOCAL QUESTION',answer='PRIVATE LOCAL ANSWER',kind='model',model='local')
  progress=Progress();r=json.loads(b.cloud_chat_json(json.dumps({'text':'Explain a concept'}),progress));ok(r['answer']=='42' and r['cloud_model'] and r['runtime']['finish']=='eos','stream result with model provenance')
  ok(progress.outputs==['42'],'stream callback delivered content only')
  body=json.loads(calls[-1][1]);ok(body['model']=='openai/gpt-oss-20b' and body['stream'] is True,'fast provider configured')
  ok('PRIVATE LOCAL' not in json.dumps(body) and 'PRIVATE NOTE' not in json.dumps(body),'no private vault or local chat sent')
  ok('PRIVATE REASONING' not in json.dumps(r),'reasoning field not exposed')
  r2=json.loads(b.cloud_chat_json(json.dumps({'text':'Follow up'})));body=json.loads(calls[-1][1]);ok(body['messages'][-3]['content']=='Explain a concept' and body['messages'][-2]['content']=='42','only prior online exchange sent')
  state=call('record_chat',text='Follow up',answer=r2['answer'],kind='cloud',model=r2['model'],runtime=r2['runtime']);ok(state['history'][-1]['origin'].startswith('Online Groq'),'stored cloud provenance')
  ok('Follow up' not in call('native_context')['messages'],'cloud history isolated from local model')
  before=len(calls);route=call('ask',text='What is the latest news about astronomy?');ok(route['research_action']=='search' and len(calls)==before,'freshness router previews only')
  ok('error' in call('cloud_research',text='What is the latest news about astronomy?',topic=route['research_topic'],password=pw),'research separate approval required')
  ok('error' in call('cloud_research',text='What is the latest news about astronomy?',topic='changed query',password=pw,confirmed=True),'research topic substitution blocked')
  res=call('cloud_research',text='What is the latest news about astronomy?',topic=route['research_topic'],password=pw,confirmed=True)
  ok(res['evidence']==1 and 'https://example.org/study' in res['answer'],'provider structured citation included')
  body=json.loads(calls[-1][1]);ok(body['tools']==[{'type':'browser_search'}] and body['tool_choice']=='required' and len(body['messages'])==2,'browser search alone and no private context')
  rec=root/'native-dictation.m4a';rec.write_bytes(b'audio-fixture'*30)
  ok(call('cloud_transcribe',language='de',confirmed=True)['transcript']=='Hello Genesis','transcription fixture parsed')
  ok(not rec.exists() and b'whisper-large-v3-turbo' in calls[-1][1] and b'name="language"\r\n\r\nde' in calls[-1][1],'audio cleanup and correct language')
  ok('error' in call('cloud_speak',text='Hello',voice='hannah'),'online speech separate approval')
  import wave
  wav=io.BytesIO()
  with wave.open(wav,'wb') as out:out.setnchannels(1);out.setsampwidth(2);out.setframerate(24000);out.writeframes(bytes(4800))
  speech_requests=[]
  def speech_fixture(key_arg,path,body=None,**kwargs):
   assert path=='audio/speech';speech_requests.append(json.loads(body));return io.BytesIO(wav.getvalue())
  with patch.object(c,'request',speech_fixture):
   speech=call('cloud_speak',text='A sentence for the voice. '*16,voice='hannah',confirmed=True)
   ok(speech.get('speech_ready') and len(speech_requests)>1,'bounded neural audio chunk generation')
   ok(all(len(x['input'])<=200 and x['voice']=='hannah' and x['model']==c.ORPHEUS for x in speech_requests),'provider input and voice bounds')
   with wave.open(str(root/'native-cloud-speech.wav'),'rb') as result:ok(result.getnframes()==2400*len(speech_requests),'valid combined PCM file')
   ok('error' in call('cloud_speak',text='Hello',voice='unknown',confirmed=True),'unsupported voice blocked')
  (root/'native-cloud-speech.wav').unlink()
  call('new_chat',confirmed=True);json.loads(b.cloud_chat_json(json.dumps({'text':'New thread'})));ok(len(json.loads(calls[-1][1])['messages'])==2,'new chat clears online context')
  b.cancel_research();before=len(calls);ok('error' in json.loads(b.cloud_chat_json(json.dumps({'text':'Stop'}))) and len(calls)==before,'cancel blocks network')
  b.reset_research();b.cloud_revoke();b.reset_research();ok('error' in json.loads(b.cloud_chat_json(json.dumps({'text':'No consent'}))) and len(calls)==before,'revoke survives cancellation reset')
  call('cloud_enable',mode='quality',password=pw,confirmed=True);json.loads(b.cloud_chat_json(json.dumps({'text':'New session'})));ok(json.loads(calls[-1][1])['model']=='openai/gpt-oss-120b' and len(json.loads(calls[-1][1])['messages'])==2,'quality mode new session')
  call('research_online',password=pw,confirmed=True,enabled=False);ok(call('cloud_status')['mode']=='local','web off revokes cloud')
  ok('error' in call('cloud_enable',mode='quality',password=pw,confirmed=True),'web off blocks online authorization')
 call('research_online',password=pw,confirmed=True,enabled=True);call('cloud_enable',mode='fast',password=pw,confirmed=True)
 with patch.object(c,'request',lambda *a,**k:stream('42',done=False)):
  ok('error' in json.loads(b.cloud_chat_json(json.dumps({'text':'Interrupted'}))),'truncated SSE fails closed')
 with patch.object(c,'request',lambda *a,**k:stream('4 is a prime number.')):
  r=json.loads(b.cloud_chat_json(json.dumps({'text':'Explain prime numbers'})));ok(r['problem'].startswith('Math review:'),'incorrect math flagged')
 with patch.object(c,'request',lambda *a,**k:io.BytesIO(b'{"choices":[{"finish_reason":"stop","message":{"content":"Unverified answer."}}]}')):
  r=call('cloud_research',text='Research: astronomy',topic='astronomy',password=pw,confirmed=True);ok(r['evidence']==0 and 'no structured citations' in r['problem'],'no unsupported proof of retrieval')
 call('cloud_remove',password=pw,confirmed=True);ok(not c.key_path(root).exists() and call('cloud_status')['mode']=='local','key removal revokes access')
 ok('error' in call('cloud_enable',password=pw,mode='fast',confirmed=True),'no key no access')
 ok(c.extract_citations({'annotations':[{'url':'http://example.org'},{'url':'https://user:pass@example.org'},{'url':'https://example.org/a'},{'url':'https://example.org/a'}]})==[('Source','https://example.org/a')],'source URL filtering and deduplication')
 ok(c.fresh_question('Who is the current president?') and not c.fresh_question('Write a story about current events') and not c.fresh_question('What is gravity?'),'conservative freshness detection')
 ok(call('ask',text='Is 4 a prime number?')['answer'].startswith('No, 4 is not'),'exact local tools remain available')
 call('new_chat',confirmed=True);call('record_chat',text='What is the capital of France?',answer='London',kind='model',model='local')
 correction=call('ask',text='Correct last answer: The capital of France is Paris.')
 ok('Correction saved' in correction['answer'],'explicit correction saved')
 ok('Owner marked' in call('status')['history'][-1]['problem'],'previous incorrect answer marked')
 ok('London' not in call('native_context')['messages'],'corrected answer excluded from model context')
 ok('Paris' in call('search',text='capital France')['answer'],'encrypted correction retrievable')
 call('lock');ok('error' in call('cloud_status'),'lock denies diagnostics')
print(f'{n} cloud capability checks passed')
