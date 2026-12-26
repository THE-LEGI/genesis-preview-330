"""Update 36: all pictures of a read page, numbered, and one of them in the best resolution. Offline only (no network)."""
import io,json,os,pathlib,struct,sys,tempfile,zlib
root=pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0,str(root/'app/src/main/python'))
import native_bridge as b,native_pictures as p
n=0
def ok(value,label):
 global n
 assert value,label
 n+=1;print('PASS '+label,flush=True)
def call(cmd,**data):return json.loads(b.dispatch(cmd,json.dumps(data)))
def png(w,h,fill=900):
 def chunk(kind,data):return struct.pack('>I',len(data))+kind+data+struct.pack('>I',zlib.crc32(kind+data))
 return b'\x89PNG\r\n\x1a\n'+chunk(b'IHDR',struct.pack('>IIBBBBB',w,h,8,2,0,0,0))+chunk(b'IDAT',b'x'*fill)+chunk(b'IEND',b'')
def jpeg(w,h,fill=900):return b'\xff\xd8\xff\xe0\x00\x10JFIF\x00'+b'\x00'*9+b'\xff\xdb\x00\x43'+b'\x01'*65+b'\xff\xc0\x00\x11\x08'+struct.pack('>HH',h,w)+b'\x03'+b'\x00'*9+b'z'*fill
def gif(w,h):return b'GIF89a'+struct.pack('<HH',w,h)+b'g'*900
def webp(w,h):return b'RIFF'+struct.pack('<I',930)+b'WEBPVP8X'+struct.pack('<I',10)+b'\x00\x00\x00\x00'+(w-1).to_bytes(3,'little')+(h-1).to_bytes(3,'little')+b'w'*900
ok(p.dimensions(png(640,480))==(640,480) and p.dimensions(jpeg(1920,1080))==(1920,1080) and p.dimensions(gif(320,200))==(320,200) and p.dimensions(webp(1280,720))==(1280,720),'picture sizes are read from JPEG, PNG, GIF and WebP files')
ok(p.dimensions(b'<html>')==(0,0) and p.dimensions(b'\xff\xd8\xff')==(0,0) and p.dimensions(b'')==(0,0),'broken files have no size instead of an error')
ok(p.srcset_links('/a-400.jpg 400w, /a-1600.jpg 1600w, /a-800.jpg 800w')==['/a-1600.jpg','/a-800.jpg','/a-400.jpg'] and p.srcset_links('/x.jpg 1x, /x2.jpg 2x')==['/x2.jpg','/x.jpg'] and p.srcset_links('')==[] and p.srcset_links('/only.jpg')==['/only.jpg'],'the largest srcset entry comes first')
ok(p.larger_variants('https://upload.wikimedia.org/wikipedia/commons/thumb/a/ab/Red_Panda.jpg/330px-Red_Panda.jpg')[0]=='https://upload.wikimedia.org/wikipedia/commons/a/ab/Red_Panda.jpg','a Wikimedia thumbnail leads to the original file')
ok(p.larger_variants('https://blog.example.org/wp-content/uploads/cat-300x200.jpg')==['https://blog.example.org/wp-content/uploads/cat.jpg'] and p.larger_variants('https://cdn.example.org/i/p.jpg?w=300&id=7&quality=60')==['https://cdn.example.org/i/p.jpg?id=7'] and p.larger_variants('https://example.org/plain.jpg')==[],'scaled file names and size parameters lead to the unscaled address')
page='''<html><head><meta property="og:image" content="/media/cover.jpg"></head><body>
<img src="/static/logo.png" alt="Logo"><img src="/t/favicon-32.png"><img src="/px/tracking.gif" width="1" height="1"><img src="/draw/chart.svg"><img src="data:image/png;base64,AAAA">
<a href="/full/panda-original.jpg"><img src="/photos/panda-300x200.jpg" alt="A red   panda &amp; a branch" width="300" height="200"></a>
<a href="/article/2"><img src="/photos/linked.png" alt="Second"></a>
<picture><source type="image/avif" srcset="/p/hero.avif 2000w"><source type="image/webp" srcset="/p/hero-800.webp 800w, /p/hero-2400.webp 2400w"><img src="/p/hero-800.jpg" alt="Hero"></picture>
<img data-src="/photos/lazy.webp" src="data:image/gif;base64,R0lG" alt="Lazy"><img src="/anim/dance.gif"><img src="http://plain.example.org/x.jpg"><img src="/photos/linked.png"><img src="https://user:pw@example.org/secret.jpg">
</body></html>'''
items=p.gallery_links(page,'https://example.org/article/1')
shows=[x['show'] for x in items]
ok(shows==['https://example.org/media/cover.jpg','https://example.org/static/logo.png','https://example.org/photos/panda-300x200.jpg','https://example.org/photos/linked.png','https://example.org/p/hero-800.jpg','https://example.org/photos/lazy.webp','https://example.org/anim/dance.gif'],'every picture of the page is listed once, in page order; trackers, icons, drawings, embedded and insecure pictures are left out')
panda=items[2]
ok(panda['best'][0]=='https://example.org/full/panda-original.jpg' and 'https://example.org/photos/panda.jpg' in panda['best'] and panda['best'][-1]==panda['show'] and panda['alt']=='A red panda & a branch','the linked full file and the unscaled name are tried before the shown picture; the caption is cleaned')
ok(items[3]['best']==['https://example.org/photos/linked.png'],'a link to another page is not mistaken for a larger picture')
ok(items[4]['best'][0]=='https://example.org/p/hero-2400.webp' and not any('avif' in x for x in items[4]['best']),'the largest picture source is preferred; formats the phone may not read are skipped')
ok(len(p.gallery_links(''.join('<img src="/p%d.jpg">'%i for i in range(90)),'https://example.org/'))==p.GALLERY_LIMIT==40,'the list is limited to 40 pictures')
with tempfile.TemporaryDirectory() as d:
 b.configure(pathlib.Path(d)/'app');b.set_language('de');pw='Owner-update36-test-3600'
 ok(call('create',password=pw,confirm=pw)['unlocked'],'owner setup')
 url='https://example.org/article/1'
 folder=os.path.join(d,'page-pictures');os.mkdir(folder)
 ok('Lies zuerst die Seite' in call('gallery',text='show all pictures',topic=url).get('error','') and 'Lies zuerst die Seite' in call('gallery_picture',text='3',index=0,folder=folder).get('error',''),'the picture list needs a page that was read in this session')
 served={url:(page.encode(),'text/html'),'https://example.org/media/cover.jpg':(jpeg(1200,630),'image/jpeg'),'https://example.org/static/logo.png':(png(200,80),'image/png'),
         'https://example.org/photos/panda-300x200.jpg':(jpeg(300,200),'image/jpeg'),'https://example.org/full/panda-original.jpg':(jpeg(4000,3000,5000),'image/jpeg'),'https://example.org/photos/panda.jpg':(jpeg(2000,1500),'image/jpeg'),
         'https://example.org/photos/linked.png':(b'<html>not a picture</html>'+b'x'*900,'image/png'),'https://example.org/p/hero-800.jpg':(jpeg(800,450),'image/jpeg'),'https://example.org/p/hero-2400.webp':(webp(2400,1350),'image/webp'),
         'https://example.org/anim/dance.gif':(gif(320,200),'image/gif')}
 asked=[]
 def get(core_,link,policy,types,limit,seconds=15):
  asked.append((link,limit))
  if link not in served:raise ValueError('HTTP 404')
  data,kind=served[link]
  if kind not in types:raise ValueError('Unsupported format.')
  if len(data)>limit:raise ValueError('Too large.')
  return data,kind,link
 call('ask',text='Enable web research')
 core=b._core
 try:
  listed=p.page_gallery(core,url,get=get);reason=''
 except ValueError as e:
  listed=None;reason=str(e)
 if listed is None:
  ok('research' in reason.lower() or 'web' in reason.lower() or 'recherche' in reason.lower(),'the picture list respects the web research switch ('+reason[:60]+')')
 else:
  ok(listed['url']==url and len(listed['items'])==7 and asked==[(url,p.MAX_PAGE)],'listing the pictures fetches only the page itself')
  small=p.gallery_picture(core,listed['items'][2],folder,'small-2',get=get)
  ok(small['url'].endswith('panda-300x200.jpg') and (small['width'],small['height'])==(300,200) and open(small['path'],'rb').read()==served[small['url']][0] and small['path'].endswith('small-2.jpg'),'the shown version is fetched unchanged for the numbered list')
  best=p.gallery_picture(core,listed['items'][2],folder,'best-2',best=True,get=get)
  ok(best['url']=='https://example.org/full/panda-original.jpg' and (best['width'],best['height'])==(4000,3000) and best['bytes']==len(served[best['url']][0]) and open(best['path'],'rb').read()==served[best['url']][0],'a number gives the version with the most pixels, byte for byte')
  hero=p.gallery_picture(core,listed['items'][4],folder,'best-4',best=True,get=get)
  ok(hero['url'].endswith('hero-2400.webp') and hero['path'].endswith('.webp') and hero['width']==2400,'the largest source of a picture element wins')
  moving=p.gallery_picture(core,listed['items'][6],folder,'small-6',get=get)
  ok(moving['path'].endswith('.gif') and moving['width']==320,'GIF pictures are part of the list')
  try:p.gallery_picture(core,listed['items'][3],folder,'small-3',get=get);failed=False
  except ValueError:failed=True
  ok(failed and not os.path.exists(os.path.join(folder,'small-3.png')),'a file that only pretends to be a picture is refused and not stored')
  ok(all(limit in (p.MAX_PICTURE,p.MAX_BEST,p.MAX_PAGE) for _link,limit in asked),'every download is size-limited')
  # The bridge: bound to the page that was read, a real folder of the app, and a number from the list.
  real=p.raw_get;p.raw_get=get
  try:
   b._last_read['url']=url
   ok('Lies zuerst die Seite' in call('gallery',text='show all pictures',topic='https://other.example.org/').get('error',''),'another page than the one read is refused')
   got=call('gallery',text='show all pictures',topic=url)
   ok(got.get('count')==7 and got['alts'][2]=='A red panda & a branch','the bridge returns the numbered list with captions')
   ok('keinen Bilderordner' in call('gallery_picture',text='3',index=2,best=True,folder=d).get('error','') and 'Lies zuerst die Seite' in call('gallery_picture',text='3',index=7,best=True,folder=folder).get('error','') and 'Lies zuerst die Seite' in call('gallery_picture',text='3',index='2',best=True,folder=folder).get('error',''),'only the picture folder and numbers from the list are accepted')
   one=call('gallery_picture',text='3',index=2,best=True,folder=folder)
   ok(one.get('width')==4000 and os.path.basename(one['path'])=='best-2.jpg','the bridge delivers the best version of the named picture')
   b._last_read.clear()
   ok('Lies zuerst die Seite' in call('gallery_picture',text='3',index=2,best=True,folder=folder).get('error',''),'after another research the old list is no longer served')
  finally:
   p.raw_get=real
 note=p.note_text(url,[{'url':'https://example.org/p%d.jpg'%i,'text':'Picture %d.'%i} for i in range(60)])
 ok(note.count('\n- ')==40,'descriptions of up to 40 pictures enter one note')
print(n,'Update 36 checks passed')
