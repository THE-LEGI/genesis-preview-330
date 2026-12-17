"""Update 30: semantic memory storage and recall rules. Offline fixtures (no model needed)."""
import base64,json,pathlib,struct,sys,tempfile
sys.path.insert(0,str(pathlib.Path(__file__).resolve().parents[1]/'app/src/main/python'))
import native_bridge as b,native_semantic as sem
n=0
def ok(value,label):
 global n
 assert value,label
 n+=1;print('PASS '+label,flush=True)
def call(cmd,**data):return json.loads(b.dispatch(cmd,json.dumps(data)))
def vec(*values,dim=16):
 v=list(values)+[0.0]*(dim-len(values));return base64.b64encode(struct.pack('<%de'%dim,*v)).decode()
M='0123456789abcdef0123456789abcdef'
with tempfile.TemporaryDirectory() as d:
 root=pathlib.Path(d);b.configure(root);pw='Owner-semantic-test-3000'
 ok(call('create',password=pw,confirm=pw)['unlocked'],'owner setup')
 a=b._core.save_memory_text('Der Schlüssel für den Keller hängt neben der Haustür.')
 c=b._core.save_memory_text('Lieblingsessen: Lasagne mit Spinat.')
 r=b._core.save_memory_text('Web excerpt about cellars',origin='research')
 todo=call('semantic_todo',model=M,limit=16)
 ok({x['id'] for x in todo['items']}=={a,c,r} and todo['remaining']==0,'all notes offered for indexing')
 ok('error' in call('semantic_todo',model='bad'),'model id validated')
 ok('error' in call('semantic_todo',model=M,limit=0),'batch size validated')
 small=call('semantic_todo',model=M,limit=1);ok(len(small['items'])==1 and small['remaining']==2,'batching reports remaining notes')
 items=[{'id':x['id'],'revision':x['revision'],'vector':vec(1.0 if x['id']==a else 0.0,1.0 if x['id']==c else 0.0,1.0 if x['id']==r else 0.0)} for x in todo['items']]
 ok(call('semantic_put',model=M,items=items)['stored']==3,'vectors stored')
 ok(call('semantic_todo',model=M)['items']==[],'nothing left to index')
 raw=b._core.db().execute('SELECT CAST(vec AS BLOB) FROM note_vectors LIMIT 1');raw.row_factory=None
 ok(raw.fetchone()[0].startswith(b._core.ENC_MAGIC),'vectors sealed with the vault key')
 ok('note_vectors' in b._core.TEXT_FIELDS,'vectors covered by backup verification')
 got=call('semantic_vectors',model=M);ok(got['dim']==16 and len(got['items'])==3,'vectors served for scoring')
 ok('error' in call('semantic_put',model=M,items=[{'id':a,'revision':todo['items'][0]['revision'],'vector':vec(1.0,dim=24)}]),'mixed vector sizes rejected')
 ok('error' in call('semantic_put',model=M,items=[{'id':a,'revision':'x','vector':vec(1.0)}]),'revision format checked')
 ok('error' in call('semantic_put',model=M,items=[{'id':a,'revision':'0'*64,'vector':vec(0.0)}]),'zero vector rejected')
 ok('error' in call('semantic_put',model=M,items=[{'id':a,'revision':'0'*64,'vector':'@@@@'}]),'bad encoding rejected')
 ok(call('semantic_put',model=M,items=[{'id':a,'revision':'0'*64,'vector':vec(1.0)}])['stored']==0,'outdated revision not stored')
 detail=b._core.note_detail(c);b._core.edit_note(c,'Lieblingsessen: Pizza.',detail['revision'])
 ok([x['id'] for x in call('semantic_todo',model=M)['items']]==[c],'edited note offered again')
 ok(len(call('semantic_vectors',model=M)['items'])==2,'stale vector not served')
 b._core.edit_note(r,'',b._core.note_detail(r)['revision'],delete=True)
 ok(b._core.db().execute('SELECT count(*) FROM note_vectors WHERE note_id=?',(r,)).fetchone()[0]==0,'deleted note loses its vector')
 call('recall_enable',password=pw,confirmed=True)
 q='Wo finde ich das Ding für unten?'
 ctx=call('native_context',text=q,recall_owner_notes=True,semantic_hits=[{'id':a,'score':0.71}])
 ok('Keller' in ctx.get('owner_note_context',''),'meaning-based recall without shared keywords')
 ok('Keller' not in call('native_context',text=q,recall_owner_notes=True).get('owner_note_context',''),'keyword-only recall unchanged without hits')
 ok('owner_note_context' not in call('native_context',text=q,semantic_hits=[{'id':a,'score':0.71}]),'still requires the owner recall switch')
 rn=b._core.save_memory_text('Research says cellars are cold',origin='research')
 ok('cellars' not in call('native_context',text=q,recall_owner_notes=True,semantic_hits=[{'id':rn,'score':0.9}]).get('owner_note_context',''),'research notes never injected')
 ok('error' in call('native_context',text=q,recall_owner_notes=True,semantic_hits=[{'id':'1','score':0.5}]),'invalid hit rejected')
 ok('error' in call('native_context',text=q,recall_owner_notes=True,semantic_hits=[{'id':a,'score':5}]),'invalid score rejected')
 ok('error' in call('native_context',text=q,recall_owner_notes=True,semantic_hits=[{'id':a,'score':0.5}]*13),'hit count bounded')
 s=call('search',text='unten',semantic_hits=[{'id':a,'score':0.7},{'id':999,'score':0.6}])
 ok('Related by meaning' in s['answer'] and 'Keller' in s['answer'],'memory search shows meaning matches')
 ok('Related by meaning' not in call('search',text='unten')['answer'],'keyword search still works alone')
 ok('error' in call('semantic_clear',model=M) and call('semantic_clear',model=M,confirmed=True)['ok'],'index removal needs confirmation')
 ok(call('semantic_vectors',model=M)['items']==[],'index cleared')
 ok(call('model_info',slot='embed')=={'installed':False,'slot':'embed'} and 'error' in call('model_info',slot='other'),'embedding slot reported')
 call('lock');ok('error' in call('semantic_todo',model=M),'locked vault denies index access')
P=sem.profile
ok(P({'name':'Qwen3-Embedding-0.6B','architecture':'qwen3'})['dims']==512 and P({'name':'multilingual-e5-small','architecture':'bert'})['query']=='query: ','model prefixes chosen by name')
ok(P({'name':'x','architecture':'bert'})=={'query':'','document':'','dims':0,'min_score':0.55},'unknown model uses no prefix')
print(f'{n} semantic memory checks passed')
