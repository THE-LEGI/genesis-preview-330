"""Update 30: owner-chosen routing rule and online conversation context. Offline fixtures only."""
import io,json,pathlib,sys,tempfile
from unittest.mock import patch
sys.path.insert(0,str(pathlib.Path(__file__).resolve().parents[1]/'app/src/main/python'))
import native_cloud as c,native_bridge as b
n=0
def ok(value,label):
 global n
 assert value,label
 n+=1;print('PASS '+label,flush=True)
def call(cmd,**data):return json.loads(b.dispatch(cmd,json.dumps(data)))
def stream(answer):
 events=[{'choices':[{'delta':{'content':answer},'finish_reason':None}]},{'choices':[{'delta':{},'finish_reason':'stop'}]}]
 return io.BytesIO(b''.join(b'data: '+json.dumps(x).encode()+b'\n\n' for x in events)+b'data: [DONE]\n\n')
with tempfile.TemporaryDirectory() as d:
 root=pathlib.Path(d);b.configure(root);pw='Owner-routing-test-3000';key='gsk_'+'B'*40
 ok(call('create',password=pw,confirm=pw)['unlocked'],'owner setup')
 s=call('status')
 ok(s['route_policy']=='online' and s['cloud_context']=='online','defaults keep earlier behaviour')
 ok('error' in call('routing_setting',route='smart',context='online'),'confirmation required')
 ok('error' in call('routing_setting',route='fast',context='online',confirmed=True),'unknown route rejected')
 ok('error' in call('routing_setting',route='smart',context='everything',confirmed=True),'unknown context rejected')
 ok(call('routing_setting',route='smart',context='online',confirmed=True)['route_policy']=='smart','smart routing saved')
 s=call('routing_setting',route='smart',context='chat',confirmed=True,password=pw)
 ok(s['cloud_context']=='chat' and s['route_policy']=='smart','chat context saved with authorization')
 ok(call('routing_setting',route='online',context='chat',confirmed=True)['route_policy']=='online','narrowing or keeping context needs no new passphrase')
 call('cloud_key',key=key,password=pw,confirmed=True)
 calls=[]
 def fake(key_arg,path,body=None,content_type='application/json',stream_=False,**kw):
  calls.append(json.loads(body) if body else None)
  return stream('Antwort')
 def fake_request(key_arg,path,body=None,content_type='application/json',stream=False):return fake(key_arg,path,body,content_type,stream)
 call('remember',text='PRIVATE NOTE 4711')
 for i in range(10):call('record_chat',text=f'Local question {i}',answer=f'Local answer {i}',kind='model',model='local')
 call('record_chat',text='Research topic X',answer='EXCERPT FROM WEB',kind='tool',tool_origin='Public research · test')
 ok(call('cloud_enable',mode='quality',password=pw,confirmed=True)['mode']=='quality','session authorization')
 with patch.object(c,'request',fake_request):
  r=json.loads(b.cloud_chat_json(json.dumps({'text':'Wie geht es weiter?'})))
  ok(r['answer']=='Antwort','online answer')
  msgs=calls[-1]['messages'];contents=json.dumps(msgs)
  users=[m['content'] for m in msgs if m['role']=='user']
  ok(len(msgs)==1+2*8+1 and users[-2]=='Local question 9' and users[0]=='Local question 2','chat context: the 8 most recent exchanges in order')
  ok('PRIVATE NOTE' not in contents and 'EXCERPT FROM WEB' not in contents,'notes and research excerpts never sent')
  ok('owner’s language' in msgs[0]['content'] and 'Respond in English' not in msgs[0]['content'],'online model answers in the owner\'s language')
  call('routing_setting',route='online',context='online',confirmed=True)
  json.loads(b.cloud_chat_json(json.dumps({'text':'Und jetzt?'})))
  msgs=calls[-1]['messages']
  ok(len(msgs)==1+2*1+1 and msgs[1]['content']=='Wie geht es weiter?','online-only context: earlier online exchange only')
  ok('Local question' not in json.dumps(msgs),'local chat not sent without the owner\'s choice')
 try:c.messages('hi',[],'s',9);raise AssertionError('oversized context accepted')
 except ValueError:ok(True,'online context size bounded')
 ok('error' in call('routing_setting',route='smart',context='chat',confirmed=True,password='wrong-password'),'wider online context needs owner authorization')
 ok(call('status')['cloud_context']=='online','failed authorization leaves context unchanged')
 call('lock');ok('error' in call('routing_setting',route='smart',context='online',confirmed=True),'locked settings denied')
print(f'{n} routing and online context checks passed')
