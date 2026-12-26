"""Update 37: sound and video of a read page. Open files can be downloaded, everything else is only opened. Offline only."""
import json,os,pathlib,sys,tempfile
root=pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0,str(root/'app/src/main/python'))
import native_bridge as b,native_pictures as p
n=0
def ok(value,label):
 global n
 assert value,label
 n+=1;print('PASS '+label,flush=True)
def call(cmd,**data):return json.loads(b.dispatch(cmd,json.dumps(data)))
import native_intents as intents
ok(intents.research_intent('Check this link and show me all pictures.\n\nhttps://example.org/index.php?page=post&s=list&tags=all')==('read','https://example.org/index.php?page=post&s=list&tags=all'),'a link in a longer message with a line break is a request to read that page')
ok(intents.research_intent('Check this link and show me everything.\n\nhttps://www.tagesschau.de/')==('read','https://www.tagesschau.de/') and intents.research_intent('Schau dir das an: https://example.org/a.')==('read','https://example.org/a') and intents.research_intent('https://example.org/x?y=1')==('read','https://example.org/x?y=1'),'any wording around one link leads to the read question')
ok(intents.research_intent('Vergleiche https://a.example.org und https://b.example.org') is None and intents.research_intent('"quoted https://example.org/x"') is None and intents.research_intent('Open http://plain.example.org/') is None and intents.research_intent('What is https?') is None and intents.link_request('x'*800+' https://example.org/') is None,'two links, quoted text, insecure links and long texts are not turned into a read')
page='''<html><head><meta property="og:video" content="https://www.youtube.com/embed/abc123"><meta property="og:audio" content="/audio/theme.mp3"></head><body>
<video src="/media/intro.mp4" title="Intro  film"></video>
<video poster="/p.jpg"><source src="/media/talk.webm" type="video/webm"><source src="/media/talk.mp4" type="video/mp4"></video>
<video src="blob:https://example.org/1234"></video><video><source src="/live/stream.m3u8" type="application/x-mpegURL"></video>
<audio controls><source src="/audio/song.ogg" type="audio/ogg"></audio><audio src="/audio/theme.mp3"></audio>
<a href="/downloads/album.flac" title="Album">FLAC</a><a href="/article/2">next</a><a href="/files/report.pdf">pdf</a><a href="http://plain.example.org/x.mp4">insecure</a>
<iframe src="https://www.youtube.com/embed/abc123" title="A clip"></iframe><iframe src="https://w.soundcloud.com/player/?url=x"></iframe><iframe src="https://ads.example.net/frame"></iframe>
<a href="https://user:pw@example.org/secret.mp4">x</a></body></html>'''
items=p.media_links(page,'https://example.org/article/1')
got=[(x['url'].replace('https://example.org',''),x['kind'],x['open']) for x in items]
ok(got==[('https://www.youtube.com/embed/abc123','video',False),('/audio/theme.mp3','audio',True),('/media/intro.mp4','video',True),('/media/talk.webm','video',True),('/media/talk.mp4','video',True),('/live/stream.m3u8','video',False),('/audio/song.ogg','audio',True),('/downloads/album.flac','audio',True),('https://w.soundcloud.com/player/?url=x','audio',False)],'videos and sounds are listed once in page order; files are open, players and streams are watch-only: '+str(got))
ok(items[2]['title']=='Intro film' and items[7]['title']=='Album' and items[0]['title']=='','titles are cleaned')
ok(not any(x in json.dumps(items) for x in ('blob:','plain.example','secret','report.pdf','ads.example','article/2')),'script-made, insecure, signed-in and unrelated links are left out')
ok(len(p.media_links(''.join('<a href="/v%d.mp4">v</a>'%i for i in range(80)),'https://example.org/'))==p.MEDIA_LIMIT,'the list is limited')
with tempfile.TemporaryDirectory() as d:
 b.configure(pathlib.Path(d)/'app');b.set_language('de');pw='Owner-update37-test-3700'
 ok(call('create',password=pw,confirm=pw)['unlocked'],'owner setup')
 url='https://example.org/article/1';folder=os.path.join(d,'page-pictures');os.mkdir(folder)
 gc=b._core
 long_link='https://board.example.org/index.php?page=post&s=list&tags=all'
 ok(gc.web_url120(long_link,owner=True)==long_link and gc.web_url120('https://example.org/a?b=1#top',owner=True)=='https://example.org/a?b=1','a link the owner typed keeps its ordinary parameters; the part after # is dropped')
 def refused(link,owner):
  try:gc.web_url120(link,owner=owner);return False
  except ValueError:return True
 ok(refused(long_link,False) and refused('https://example.org/a?b=1',False),'links she finds herself still never carry parameters')
 ok(all(refused(x,True) for x in ('https://example.org/doc?token=abc123','https://example.org/doc?id=1&access_token=xyz','https://files.example.org/f?X-Amz-Signature=ab12','https://example.org/login?password=hunter2','https://example.org/a?session_id=77','http://example.org/a?b=1','https://example.org/reset-password/abc','https://example.org/a?'+'x'*2100)),'links with a login, key, signature or session are refused even from the owner')
 ok('Lies zuerst die Seite' in call('media',text='show all videos',topic=url).get('error','') and 'Lies zuerst die Seite' in call('media_file',text='2',index=0,folder=folder).get('error',''),'the list needs a page that was read in this session')
 mp4=b'\x00\x00\x00\x20ftypisom'+b'v'*300000;ogg=b'OggS'+b'a'*9000
 served={url:(page.encode(),'text/html'),'https://example.org/media/intro.mp4':(mp4,'video/mp4'),'https://example.org/audio/song.ogg':(ogg,'audio/ogg'),'https://example.org/media/talk.webm':(b'<html>Please sign in</html>'+b' '*5000,'video/webm'),
         'https://example.org/media/talk.mp4':(b'tiny','video/mp4'),'https://example.org/audio/theme.mp3':(b'ID3'+b'm'*5000,'text/html'),'https://example.org/downloads/album.flac':(b'fLaC'+b'f'*5000,'audio/flac')}
 asked=[]
 def get(core_,link,policy,types,limit,seconds=15,sink=None):
  asked.append((link,limit,seconds))
  if link not in served:raise ValueError('HTTP 404')
  data,kind=served[link]
  if kind not in types:raise ValueError('Unsupported format.')
  if len(data)>limit:raise ValueError('Too large.')
  if sink is None:return data,kind,link
  for i in range(0,len(data),65536):sink(data[i:i+65536])
  return len(data),kind,link
 call('ask',text='Enable web research')
 core=b._core
 try:
  listed=p.page_media(core,url,get=get);reason=''
 except ValueError as e:
  listed=None;reason=str(e)
 if listed is None:
  ok('research' in reason.lower() or 'web' in reason.lower() or 'recherche' in reason.lower(),'the media list respects the web research switch ('+reason[:60]+')')
 else:
  it=listed['items']
  ok(len(it)==9 and asked==[(url,p.MAX_PAGE,15)],'listing fetches only the page itself')
  seen=[]
  video=p.media_file(core,it[2],folder,'media-2',get=get,progress=seen.append)
  ok(video['path'].endswith('media-2.mp4') and video['mime']=='video/mp4' and video['kind']=='video' and video['bytes']==len(mp4) and open(video['path'],'rb').read()==mp4 and seen[-1]==len(mp4) and len(seen)>1,'an open video is downloaded piece by piece, byte for byte')
  sound=p.media_file(core,it[6],folder,'media-6',get=get)
  ok(sound['path'].endswith('.ogg') and sound['kind']=='audio' and open(sound['path'],'rb').read()==ogg,'an open sound is downloaded unchanged')
  ok(p.media_file(core,it[7],folder,'media-7',get=get)['path'].endswith('.flac'),'the file ending follows the real type')
  def refused(i):
   try:p.media_file(core,it[i],folder,'media-%d'%i,get=get);return ''
   except ValueError as e:return str(e)
  ok('watched or heard' in refused(0) and 'watched or heard' in refused(5) and 'watched or heard' in refused(8),'players of other services and streams are never downloaded')
  ok(not any(a[0].startswith('https://www.youtube.com') or a[0].endswith('.m3u8') or 'soundcloud' in a[0] for a in asked),'watch-only entries are not even requested')
  ok('did not deliver a media file' in refused(3) and 'empty' in refused(4) and 'Unsupported format' in refused(1),'a sign-in page, an empty file and a wrong type are refused')
  ok(sorted(os.listdir(folder))==['media-2.mp4','media-6.ogg','media-7.flac'],'failed downloads leave no partial file behind')
  ok(all(l==p.MAX_MEDIA and s==p.MEDIA_SECONDS for (u,l,s) in asked if u!=url),'every download has a size and a time limit')
  import native_research as research
  research.CANCEL.set()
  try:
   stopped=refused(2)
  finally:
   research.CANCEL.clear()
  ok('stopped' in stopped.lower() and 'media-2.part' not in os.listdir(folder),'Stop ends a download and removes the partial file')
  real=p.raw_get;p.raw_get=get
  try:
   b._last_read['url']=url
   ok('Lies zuerst die Seite' in call('media',text='show all videos',topic='https://other.example.org/').get('error',''),'another page than the one read is refused')
   lst=call('media',text='show all videos',topic=url)
   ok(lst.get('count')==9 and lst['items'][2]['open'] is True and lst['items'][0]['open'] is False,'the bridge returns the list with what is open')
   ok('keinen Bilderordner' in call('media_file',text='3',index=2,folder=d).get('error','') and 'Lies zuerst die Seite' in call('media_file',text='3',index=9,folder=folder).get('error',''),'only the app folder and numbers from the list are accepted')
   one=call('media_file',text='3',index=2,folder=folder)
   ok(one.get('bytes')==len(mp4) and os.path.basename(one['path'])=='media-2.mp4','the bridge downloads the named open file')
   ok('ansehen oder anhören' in call('media_file',text='1',index=0,folder=folder).get('error',''),'the bridge refuses watch-only entries')
   b._last_read.clear()
   ok('Lies zuerst die Seite' in call('media_file',text='3',index=2,folder=folder).get('error',''),'after another research the old list is no longer served')
  finally:
   p.raw_get=real
 # the picture path still returns bytes
 ok(p.raw_get.__defaults__==(15,None),'the ordinary fetch is unchanged when nothing is streamed')
print(n,'Update 37 checks passed')
