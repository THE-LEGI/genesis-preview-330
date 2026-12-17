"""Persistent NEXUS and automatic routing regressions; no network or device claims."""
import json,pathlib,sys,tempfile
from unittest.mock import patch
sys.path.insert(0,str(pathlib.Path(__file__).resolve().parents[1]/'app/src/main/python'))
import native_bridge as b
import native_workspace as w
import native_nexus as n
count=0
requests=[]
reply={'status':'completed','output':[{'type':'message','content':[{'type':'output_text','text':'Fixture answer.'}]}]}
def ok(value,label):
 global count
 assert value,label
 count+=1;print('PASS',label,flush=True)
def transport(url,cred,body,epoch,**kw):
 requests.append((url,cred,body));return reply,''
for text,expected in [('Explain gravity','reasoning'),('Research: public astronomy','research'),('What is the latest news?','research'),('Improve GENESIS build','development'),('Repariere Genesis','development')]:ok(w.route(text)==expected,'route '+expected)
with tempfile.TemporaryDirectory() as d:
 root=pathlib.Path(d);b.configure(d);pw='Nexus-automatic-owner-12345';key='test-key-only-never-real'
 def c(op,**data):return json.loads(b.dispatch(op,json.dumps(data)))
 ok(c('create',password=pw,confirm=pw)['unlocked'],'owner setup')
 c('research_online',enabled=True,password=pw,confirmed=True)
 ok('error' in c('workspace_auto_setting',enabled=True,password=pw,confirmed=True),'missing saved connection blocks auto')
 r=c('nexus_connect',kind='openai',value='gpt-5-mini',token=key,password=pw,confirmed=True,save=True)
 ok('error' not in r and c('nexus_status')['openai_saved'],'save encrypted credentials')
 path=w.settings_path(root);ok(path.is_file() and key.encode() not in path.read_bytes(),'no plaintext credential')
 ok(not c('status')['nexus_auto'],'saving key alone does not grant auto')
 ok('error' in c('workspace_auto_setting',enabled=True,password=pw,confirmed=True),'protected mode blocks auto')
 c('convenience_mode',required=False,password=pw,confirmed=True)
 ok('error' in c('workspace_auto_setting',enabled=True,confirmed=False),'explicit consent required')
 ok(c('workspace_auto_setting',enabled=True,confirmed=True)['nexus_auto'],'auto consent in convenience mode')
 c('record_chat',text='private question',answer='PRIVATE_LOCAL_ONLY',kind='tool',tool_origin='local test')
 c('record_chat',text='Inspect source: app/build.gradle',answer='PRIVATE_REPOSITORY_ONLY',kind='tool',tool_origin='GENESIS repository read-only · GitHub evidence')
 ok('PRIVATE_REPOSITORY_ONLY' not in json.dumps(c('native_context',text='gradle')),'repository output excluded from local model context')
 with patch.object(n.SESSION,'request',side_effect=transport):
  ok('error' in c('workspace_auto_chat',text='hello',confirmed=False),'auto requires actual native send')
  ok(c('workspace_auto_chat',text='Improve GENESIS build',confirmed=True)['nexus_model'],'automatic development')
  ok(requests[-1][2]['instructions']==w.BRIEF and 'PRIVATE_LOCAL_ONLY' not in json.dumps(requests[-1][2]) and 'PRIVATE_REPOSITORY_ONLY' not in json.dumps(requests[-1][2]),'only submitted prompt and public brief')
  ok(c('workspace_auto_chat',text='Research: public astronomy',confirmed=True)['nexus_model'] and requests[-1][2]['tools']==[{'type':'web_search'}],'automatic public research')
  ok(len(requests[-1][2]['input'])==1,'research does not include previous exchanges')
  c('suspend');ok('error' in c('workspace_auto_chat',text='hello',confirmed=True),'suspended denies auto')
  ok(c('resume')['nexus_auto'],'saved consent restored after resume')
  ok(c('workspace_auto_chat',text='hello',confirmed=True)['nexus_model'] and requests[-1][1]==key,'encrypted credential restored on request')
  ok(not c('workspace_auto_setting',enabled=False,confirmed=True)['nexus_auto'],'disable auto without deleting credential')
  ok('error' in c('workspace_auto_chat',text='hello',confirmed=True),'disabled auto fails closed')
  ok(c('nexus_status')['openai_saved'],'credential remains available for manual mode')
  c('workspace_auto_setting',enabled=True,confirmed=True)
  c('research_online',enabled=False,confirmed=True);ok(not c('status')['nexus_auto'],'Web off revokes auto')
  c('research_online',enabled=True,confirmed=True);ok(not c('status')['nexus_auto'],'Web on does not regrant automatic mode')
  c('workspace_auto_setting',enabled=True,confirmed=True)
  c('lock');c('unlock',password=pw);ok(not c('status')['nexus_auto'],'explicit lock revokes automatic consent')
  c('convenience_mode',required=False,password=pw,confirmed=True);ok(not c('status')['nexus_auto'],'return to convenience does not regrant auto')
  c('workspace_auto_setting',enabled=True,confirmed=True)
  path.write_bytes(b'corrupted');ok(not c('status')['nexus_auto'],'corrupted encrypted settings fail closed')
  ok('error' in c('workspace_auto_chat',text='hello',confirmed=True),'corrupted settings cannot authorize auto')
  c('nexus_disconnect');ok(not path.exists() and not c('nexus_status')['openai_saved'],'disconnect deletes saved secret')
print(f'{count} automatic workspace checks passed.')
