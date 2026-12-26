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
ok(len(ne.TEXT)==240 and all(k in src for k in ne.TEXT),'every entry of the table is a message the core really has')
raised=set(re.findall(r"raise ValueError\('((?:[^'\\]|\\.)*)'",src))
german=[m for m in raised if re.search('[äöüßÄÖÜ]',m)]
ok(german and all(m in ne.TEXT for m in german),'every core error with German letters has an English wording: '+str([m for m in german if m not in ne.TEXT][:3]))
ok(all(v and not re.search('[äöüßÄÖÜ]',v) for v in ne.TEXT.values()),'the English wordings contain no German letters')
ok(all(k.endswith((' ',':'))==v.endswith((' ',':')) and k[-1:].isalnum()==v[-1:].isalnum() for k,v in ne.TEXT.items()),'endings match, so sentences that continue still continue')
ne.set_language('de');ok(ne.shown('Bitte bestätigen.')=='Bitte bestätigen.','German app: the message stays German')
ne.set_language('en');ok(ne.shown('Bitte bestätigen.')=='Please confirm.','English app: the message is English')
ok(ne.shown('Office-Datei nicht lesbar: BadZipFile')=='The Office file cannot be read: BadZipFile','a message with a changing ending keeps its ending')
ok(ne.shown('Already English.')=='Already English.' and ne.shown(ValueError('Ungültiger Wissensschlüssel.'))=='Invalid knowledge key.','other messages pass through unchanged; exceptions are accepted')
ok(ne.set_language('de-AT')=='de' and ne.set_language('en-GB')=='en' and ne.set_language('system')=='en' and ne.set_language(None)=='en','since Update 78 only German switches; anything else is English')
import native_bridge as b
with tempfile.TemporaryDirectory() as d:
 b.configure(pathlib.Path(d)/'app');b.set_language('de');pw='Owner-update38-test-3800'
 def call(c,**k):return json.loads(b.dispatch(c,json.dumps(k)))
 ok(call('create',password=pw,confirm=pw)['unlocked'],'owner setup')
 gc=b._core
 ok(call('draft')['draft']=='' and call('draft_save',draft='Half a sentence I did not send yet')['saved'] and call('draft')['draft']=='Half a sentence I did not send yet','a message that was typed but not sent is kept')
 raw=gc.setting('draft380','');ok(raw and 'Half a sentence' not in raw and b'Half a sentence' not in __import__('base64').b64decode(raw),'the kept message is stored encrypted')
 ok(call('draft_save',draft='')['saved'] and call('draft')['draft']=='' and 'error' in call('draft_save',draft='x'*2001),'an empty bar removes it; oversized text is refused')
 page='The lighthouse on the northern pier was built in 1887 and is open to visitors every weekend. '*12
 r=call('browser_read',text='https://example.org/lighthouse?tab=2',url='https://example.org/lighthouse?tab=2',title='Lighthouse',page=page)
 ok(r.get('evidence')==1 and r['saved'] and 'Summarise the web page' in r['synthesis_prompt'] and '🔗 Lighthouse\nhttps://example.org/lighthouse?tab=2' in r['answer'],'a page opened in the browser view is read, kept as a note and prepared for a summary')
 m=call('research_synthesis',text='https://example.org/lighthouse?tab=2',topic=r['topic'],answer='A page about a lighthouse.\n- Built in 1887.')
 ok(m['answer'].startswith('A page about a lighthouse.') and 'problem' not in m,'the summary of a browser page is combined like any read page')
 ok('Anmeldeseite' in call('browser_read',text='x',url='https://example.org/login',title='Login',page=page,sign_in=True).get('error','') and 'error' in call('browser_read',text='x',url='http://example.org/a',title='t',page=page) and 'error' in call('browser_read',text='x',url='https://example.org/a?token=abc',title='t',page=page),'sign-in pages, plain http and links that carry a key are not read')
 ok(call('browser_read',text='x',url='https://example.org/empty',title='t',page='short').get('evidence')==0,'a page without readable text says so')
 st=call('self_test');ok(len(st['checks'])==6 and all(c[1] for c in st['checks']),'her core self-test passes: '+str([c for c in st['checks'] if not c[1]]))
 call('lock');ok('error' in call('draft') and 'error' in call('draft_save',draft='x'),'locked: no draft is read or written');call('unlock',password=pw)
 def boom(*a,**k):raise ValueError('Nur öffentliche HTTPS-Links ohne Parameter oder Fragment.')
 old=b._status;b._status=boom
 try:
  b.set_language('en');ok(call('status')['error']=='Only public HTTPS links without parameters or fragment.','the bridge answers in English when the app is English')
  b.set_language('de');ok(call('status')['error']=='Nur öffentliche HTTPS-Links ohne Parameter oder Fragment.','and in German when the app is German')
 finally:b._status=old
main=(ROOT/'app/src/main/java/org/genesis/preview/MainActivity.java').read_text(encoding='utf-8')
import native_research as nr
rows=[{'kind':'Web page','title':'Harbour news','url':'https://example.org/news?id=4','text':'The harbour reopens on Monday after two weeks of repairs. '*30}]
plan=nr.page_prompt('https://example.org/news?id=4',rows,'en')
ok(plan and plan['page']['url']=='https://example.org/news?id=4' and 'Summarise the web page' in plan['prompt'] and 'The person also wrote' not in plan['prompt'] and 'https://' not in plan['prompt'].split('Page title')[0],'a bare link asks for a page summary, not for an answer to a link')
ok('The person also wrote: "when does it reopen?"' in nr.page_prompt('https://example.org/news?id=4 when does it reopen?',rows,'en')['prompt'] and 'Write in German' in nr.page_prompt('https://example.org/x',rows,'de')['prompt'],'words next to the link become the task; the app language decides for a bare link')
ok(nr.page_prompt('x',rows+rows) is None and nr.page_prompt('x',[{'kind':'Metadata only','title':'t','url':'u','text':'x'*200}]) is None,'several sources or no readable text: the ordinary research answer is used')
out=nr.page_text(plan['page'],'The harbour reopens on Monday [1].\n- Repairs took two weeks [1].')
ok(out.startswith('The harbour reopens on Monday.') and '[1]' not in out and '🔗 Harbour news\nhttps://example.org/news?id=4' in out and 'From the page:' in out and 'cites no source' not in out and len(out)<1400,'the answer is summary, source and a short excerpt, without citation numbers or warnings')
ok(nr.page_text(plan['page'],german=True).startswith('🔗 Harbour news') and 'Auszug aus der Seite:' in nr.page_text(plan['page'],german=True),'without a model the page is still shown tidily')
face=(ROOT/'app/src/main/java/org/genesis/preview/Face.java').read_text(encoding='utf-8')
card=(ROOT/'app/src/main/java/org/genesis/preview/StatusCard.java').read_text(encoding='utf-8')
ok(all(k in face for k in ('HAPPY = 0','SMILE = 1','NEUTRAL = 2','SAD = 3','SURPRISED = 4','ANGRY = 5')) and 'gen=statusCard.face' in main and 'face = new FaceView(c, look)' in card and 'gen.state(now)' in main and 'Lang.t("Occupied","Beschäftigt")' in main and 'Lang.t("Updating","Aktualisiert")' in main,'six drawn faces show the state next to a word')
bridge=(ROOT/'app/src/main/python/native_bridge.py').read_text(encoding='utf-8')
ok('the website refused my request' in bridge and 'browser view' in bridge and 'refusedRead[0]&&!r.has("error")){root.post(()->openBrowser(topic))' in main,'a refused page gets a plain explanation instead of an empty research report')
viewer=(ROOT/'app/src/main/java/org/genesis/preview/Viewer.java').read_text(encoding='utf-8')
ok('PER_KIND = 100' in viewer and 'Lang.t("Videos", "Videos"), Lang.t("Pictures", "Bilder"), Lang.t("Audio", "Audio")' in viewer and 'chip(a, h, "⋮"' in viewer and 'Lang.t("Download", "Herunterladen")' in viewer,'the page library has three buttons, up to 100 entries each and a three-dot download menu')
ok('setAllowFileAccess(false)' in viewer and 'MIXED_CONTENT_NEVER_ALLOW' in viewer and 'setSupportMultipleWindows(false)' in viewer and "input[type=password]" in viewer and 'addJavascriptInterface' not in viewer,'the browser view keeps to HTTPS, exposes nothing of the app to pages and notices sign-in pages')
js=(ROOT/'app/src/main/assets/viewer_files.js').read_text(encoding='utf-8')
ok(js.startswith('(function(mode,arg){') and js.rstrip().endswith('})') and 'data-original' in js and 'srcset' in js and "closest('a[href]')" in js and 'og:video' in js and "indexOf('https://')===0" in js,'the page-file finder prefers the largest picture address and only returns HTTPS addresses')
ok('static void download(' in viewer and 'PictureSaver.begin(' in viewer and 'w.progress(got / (float) total, (got * 100 / total) + " % · "' in viewer and '} else w.progress(-1f, PagePictures.size(got)' in viewer and 'Lang.t("Stop", "Stoppen")' in viewer and 'Lang.t("Not saved", "Nicht gespeichert")' in viewer,'a download shows its progress, can be stopped and says why it failed')
ok('static void watch(' in viewer and 'else watch(a, h, u, kind, shown, page, download, listen, sound);' in viewer,'videos and sounds of a page play in the browser engine itself')
ok('static Pending begin(' in saver_src if (saver_src:=(ROOT/'app/src/main/java/org/genesis/preview/PictureSaver.java').read_text(encoding='utf-8')) else False,'a download is written straight to the card, without a second copy on the phone')
saver=(ROOT/'app/src/main/java/org/genesis/preview/PictureSaver.java').read_text(encoding='utf-8')
ok('"/GENESIS/" + ("image/gif".equals(mime) ? "GIFs" : "Web")' in saver and 'StorageHome.wanted' not in saver and ',lastReadPage);' in main,'downloads are sorted by kind and website, and go to the card whenever one is in the phone')
ok('waiting.add(text)' in main and 'root.post(this::nextWaiting)' in main and 'if(busy){if(!voiceAutomatic)queueMessage();return;}' in main and '{waiting.clear();cloudOff()' in main and 'hidePrivateUi(){hideRemembered()' in main,'a message sent while she works waits and is handled when she is ready; a short leave keeps the queue, locking empties it')
ok('question.setText("");keepDraft();// sent' in main and 'giveBack(text)' in main and 'protected void onPause(){keepDraft();' in main and 'questionActions(' in main and all((ROOT/('app/src/main/res/drawable/ic_act_%s.xml'%k)).is_file() for k in ('copy','speak','share','up','down')),'the bar empties on send, an unsent message returns, the draft is kept on leaving, own messages have actions, five line icons exist')
ok('bridge.callAttr("set_language",code)' in main and 'Lang.code()' in main,'the app tells the bridge its language before a call whenever it changed')
print(n,'Update 38 checks passed')
