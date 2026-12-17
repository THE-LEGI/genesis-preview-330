"""Workspace regression tests. Network mocked; not a provider/device test."""
import json,pathlib,sys,tempfile
from unittest.mock import patch
sys.path.insert(0,str(pathlib.Path(__file__).resolve().parents[1]/'app/src/main/python'))
import native_nexus as n
import native_workspace as w
import native_bridge as b
count=0
requests=[]
reply={'status':'completed','output':[{'type':'message','content':[{'type':'output_text','text':'Useful proposal.'}]}]}
def ok(value,label):
 global count
 assert value,label
 count+=1;print('PASS',label,flush=True)
def transport(url,cred,body,epoch,**kw):
 requests.append((url,body));return reply,''
def rejects(fn,label):
 try:fn()
 except ValueError:ok(True,label)
 else:ok(False,label)
s=n.Session();e=s.epoch();s.configure('openai','gpt-5-mini','test-only',e)
with patch.object(s,'request',side_effect=transport):
 s.ask_workspace('hello','reasoning',e);body=requests[-1][1]
 ok(body['input']==[{'role':'user','content':'hello'}] and body['store'] is False,'initial prompt only')
 ok('tools' not in body and w.BRIEF not in body['instructions'],'ordinary reasoning no tools or project brief')
 s.ask_workspace('follow up','reasoning',e);ok(len(requests[-1][1]['input'])==3,'foreground followup')
 s.ask_workspace('improve voice','development',e);body=requests[-1][1]
 ok(len(body['input'])==1 and body['instructions']==w.BRIEF,'development isolated and bundled brief')
 s.ask_workspace('public news','research',e);body=requests[-1][1]
 ok(body['input']==[{'role':'user','content':'public news'}] and body['tools']==[{'type':'web_search'}],'research sends current topic only')
 s.ask_workspace('next news','research',e);ok(len(requests[-1][1]['input'])==1,'research history not sent')
 s.ask_workspace('next update','development',e);ok(len(requests[-1][1]['input'])==3,'same-mode development continuity')
 rejects(lambda:s.ask_workspace('','development',e),'empty prompt refused')
 rejects(lambda:s.ask_workspace('a','execute',e),'invalid mode refused')
 rejects(lambda:s.ask_workspace('a'*2001,'reasoning',e),'oversized prompt refused')
 s.clear_workspace();s.ask_workspace('new','development',e);ok(len(requests[-1][1]['input'])==1,'clear history')
 s.configure('openai','gpt-5-mini','new-key',e);s.ask_workspace('new provider','development',e);ok(len(requests[-1][1]['input'])==1,'credential replacement clears history')
 reply['status']='incomplete';result=s.ask_workspace('partial','development',e);ok(result['incomplete'],'incomplete response detected')
 reply['status']='completed';s.ask_workspace('next','development',e);ok(all(t['content']!='partial' for t in requests[-1][1]['input']),'incomplete turn not reused')
 reply['output'][0]['content'][0]['text']='a'*18000;r=s.ask_workspace('large','development',e);ok(r['incomplete'] and len(r['answer'])<=15000,'oversized output marked incomplete')
 reply['output'][0]['content'][0]['text']='Useful proposal.'
 for i in range(5):s.ask_workspace('😀'*1000,'development',e)
 ok(len(json.dumps(requests[-1][1],ensure_ascii=True).encode())<=n.MAX_REQUEST,'multibyte context bounded')
 s.revoke();rejects(lambda:s.ask_workspace('next','development',e),'revoked epoch refused')
with tempfile.TemporaryDirectory() as d:
 b.configure(d);pw='Workspace-owner-test-12345'
 def c(op,**data):return json.loads(b.dispatch(op,json.dumps(data)))
 ok('error' in c('workspace_plan'),'locked plan refused')
 ok(c('create',password=pw,confirm=pw)['unlocked'],'owner setup')
 ok('roadmap' in c('workspace_plan')['answer'],'local plan available')
 c('research_online',enabled=False,password=pw,confirmed=True)
 params=dict(text='test',mode='development',password=pw,confirmed=True)
 ok('error' in c('workspace_chat',**params),'web off denies')
 c('research_online',enabled=True,password=pw,confirmed=True)
 ok('error' in c('workspace_chat',**params),'unconfigured denies')
 c('nexus_connect',kind='openai',value='gpt-5-mini',token='test-token',password=pw,confirmed=True)
 with patch.object(n.SESSION,'request',side_effect=transport):
  ok('error' in c('workspace_chat',**dict(params,confirmed=False)),'consent required')
  ok('error' in c('workspace_chat',**dict(params,password='wrong')),'protected passphrase required')
  c('record_chat',text='private local question',answer='PRIVATE_LOCAL_TEST',kind='tool',tool_origin='local test')
  result=c('workspace_chat',**params);ok(result.get('nexus_model') and 'PRIVATE_LOCAL_TEST' not in json.dumps(requests[-1]),'external call excludes local history')
  saved=c('record_chat',text='test',answer=result['answer'],kind='nexus',tool_origin=result['origin'],runtime=result['runtime']);ok(saved['history'][-1]['origin'].startswith('OpenAI API'),'saved provenance')
  ok('Useful proposal' not in json.dumps(c('native_context',text='question')),'external answers excluded from local model context')
  c('new_chat',confirmed=True);c('workspace_chat',**params);ok(len(requests[-1][1]['input'])==1,'new chat resets online context')
  c('convenience_mode',required=False,password=pw,confirmed=True);ok(c('workspace_chat',**dict(params,password='')).get('nexus_model'),'convenience confirmation works')
  c('suspend');ok('error' in c('workspace_chat',**params),'suspension denies access')
print(f'{count} workspace checks passed.')
