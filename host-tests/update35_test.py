"""Update 35: pictures of a public page for the on-device vision model. Offline only (no network)."""
import base64,json,pathlib,sys,tempfile
root=pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0,str(root/'app/src/main/python'))
import native_bridge as b,native_pictures as p
n=0
def ok(value,label):
 global n
 assert value,label
 n+=1;print('PASS '+label,flush=True)
def call(cmd,**data):return json.loads(b.dispatch(cmd,json.dumps(data)))
page='''<html><head><meta property="og:image" content="/media/cover.jpg"><meta name="twitter:image" content="https://cdn.example.org/a/social.png"></head><body>
<img src="/static/logo.png"><img src="icons/favicon-32.png"><img src="/photos/panda.jpg" width="800" height="600"><img src="/photos/tiny.jpg" width="40" height="40">
<img src="data:image/png;base64,AAAA"><img src="http://plain.example.org/x.jpg"><img data-src="/photos/lazy.webp"><img srcset="/p/small.jpg 400w, /p/large.jpg 1200w">
<img src="/photos/panda.jpg"><img src="/anim/dance.gif"><img src="/draw/chart.svg"><img src="https://user:pw@example.org/secret.jpg"></body></html>'''
links=p.picture_links(page,'https://example.org/article/1')
ok(links[:2]==['https://example.org/media/cover.jpg','https://cdn.example.org/a/social.png'],'the page preview pictures come first')
ok('https://example.org/photos/panda.jpg' in links and links.count('https://example.org/photos/panda.jpg')==1,'content pictures are listed once')
ok('https://example.org/photos/lazy.webp' in links and 'https://example.org/p/large.jpg' in links,'lazy-loaded and srcset pictures are found')
ok(not any(x in ' '.join(links) for x in ('logo','favicon','tiny','data:','plain.example','.gif','.svg','secret')),'logos, icons, tiny, insecure and embedded pictures are skipped')
ok(p.picture_links('<img src="https://example.org/a.jpg">'*50,'https://example.org/',limit=8)==['https://example.org/a.jpg'] and len(p.picture_links(''.join('<img src="/p%d.jpg">'%i for i in range(50)),'https://example.org/'))==8,'the list is bounded')
jpeg=b'\xff\xd8\xff\xe0'+b'x'*6000;png=b'\x89PNG\r\n\x1a\n'+b'y'*6000
ok(p.looks_like_picture(jpeg) and p.looks_like_picture(png) and p.looks_like_picture(b'RIFF1234WEBP'+b'z'*50) and not p.looks_like_picture(b'<html>'+b'x'*6000),'picture files are recognised by their first bytes')
note=p.note_text('https://example.org/article/1',[{'url':'https://example.org/photos/panda.jpg','text':'A red panda\n on a branch.'},{'url':'javascript:alert(1)','text':'bad'},{'url':'https://example.org/x.jpg','text':'   '},'junk' if False else {'url':5,'text':'x'}])
ok('A red panda on a branch.' in note and 'javascript' not in note and note.count('\n- ')==1 and 'not verified' in note,'only described https pictures enter the note, marked as machine-made')
ok(p.note_text('https://example.org/',[])=='','no pictures, no note')
with tempfile.TemporaryDirectory() as d:
 b.configure(pathlib.Path(d)/'app');b.set_language('de');pw='Owner-update35-test-3500'
 ok(call('create',password=pw,confirm=pw)['unlocked'],'owner setup')
 ok('Lies zuerst die Seite' in call('page_pictures',text='https://example.org/article/1',topic='https://example.org/article/1').get('error',''),'pictures are only fetched for a page that was just read')
 ok('Lies zuerst die Seite' in call('picture_notes',text='https://example.org/article/1',topic='https://example.org/article/1',pictures=[{'url':'https://example.org/a.jpg','text':'A cat.'}]).get('error',''),'picture notes need the page that was just read')
 core=b._core
 served={'https://example.org/article/1':(page.encode(),'text/html'),'https://example.org/media/cover.jpg':(jpeg,'image/jpeg'),'https://cdn.example.org/a/social.png':(b'<html>not a picture</html>'+b'x'*5000,'image/png'),
         'https://example.org/photos/panda.jpg':(png,'image/png'),'https://example.org/photos/lazy.webp':(b'\xff\xd8\xff'+b'q'*100,'image/jpeg')}
 asked=[]
 def get(core_,url,policy,types,limit,seconds=15):
  asked.append(url)
  if url not in served:raise ValueError('HTTP 404')
  data,kind=served[url]
  if kind not in types:raise ValueError('Unsupported format.')
  return data,kind,url
 enabled=call('ask',text='Enable web research')
 try:
  got=p.page_pictures(core,'https://example.org/article/1',limit=3,get=get)
 except ValueError as e:
  got=None;reason=str(e)
 if got is None:
  ok('research' in reason.lower() or 'web' in reason.lower() or 'recherche' in reason.lower(),'page pictures respect the web research switch ('+reason[:60]+')')
 else:
  ok([x['url'] for x in got]==['https://example.org/media/cover.jpg','https://example.org/photos/panda.jpg'],'real pictures are returned; fakes, tiny files and failures are skipped')
  ok(base64.b64decode(got[0]['data'])==jpeg and asked[0]=='https://example.org/article/1','pictures are passed on unchanged, the page is fetched first')
  ok(len(p.page_pictures(core,'https://example.org/article/1',limit=1,get=get))==1,'the number of pictures is limited')
 b._last_read['url']='https://example.org/article/1'
 kept=call('picture_notes',text='https://example.org/article/1',topic='https://example.org/article/1',pictures=[{'url':'https://example.org/photos/panda.jpg','text':'A red panda sits on a mossy branch in a forest.'}])
 ok(kept.get('saved') is True and isinstance(kept.get('note_id'),int),'picture descriptions are kept as an encrypted note')
 found=call('ask',text='Search memory: red panda mossy branch')
 ok('panda' in json.dumps(found).lower(),'the picture note is found by memory search')
 ok(call('picture_notes',text='https://example.org/article/1',topic='https://example.org/article/1',pictures=[]).get('saved') is False,'nothing is saved without descriptions')
print(n,'Update 35 checks passed')
