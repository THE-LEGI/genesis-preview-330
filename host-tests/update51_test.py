"""Update 51 (fixes from the phone test): formatting while she writes, live information goes to a web search,
a long answer continues once by itself, and reopening after closing mid-answer says what happens."""
import sys,os,re
sys.path.insert(0,os.path.join(os.path.dirname(__file__),'..','app','src','main','python'))
import native_research as R
ROOT=os.path.join(os.path.dirname(__file__),'..')
def src(*p):return open(os.path.join(ROOT,*p),encoding='utf-8').read()
JAVA=src('app','src','main','java','org','genesis','preview','MainActivity.java');BRIDGE=src('app','src','main','python','native_bridge.py')
n=0
def ok(cond,name):
    global n
    assert cond,name
    n+=1
# live information
for q in ('What is the weather in Berlin today?','Wie wird das Wetter morgen in Hamburg?','latest news about the election','Aktienkurs von Siemens','Who won the match yesterday?','exchange rate euro dollar'):
    ok(R.needs_fresh(q),'live question: '+q)
for q in ('Explain how a heat pump works','What should I cook today?','Tell me a joke','Whether or not I should go','newspaper history in Germany'):
    ok(not R.needs_fresh(q),'ordinary question: '+q)
ok('Never state current weather' in R.FRESH_HINT and 'Do not ask for a link' in R.FRESH_HINT and 'needs_fresh(query)' in BRIDGE,'without web she is told not to invent live data')
java=re.search(r'static final String FRESH="(.*?)";',JAVA).group(1).replace('\\\\','\\')
ok(java==R.FRESH.pattern,'the app and the core use the same word list')
m=re.search(r'private boolean freshChat\(final String text\)\{(.*?)\n    \}',JAVA,re.S).group(1)
ok('if(!online||' in m and 'search the web' in m and 'question.setText("Search the web for "' in m and 'sendChat();' in m,'with web on the search is proposed (and shown first) instead of an answer from memory')
ok(JAVA.index('if(!voiceAutomatic&&phoneChat(text))return;')<JAVA.index('if(!voiceAutomatic&&freshChat(text))return;'),'phone actions come first')
pat=re.search(r'NO_ACCESS=java\.util\.regex\.Pattern\.compile\("(.*?)"\);',JAVA).group(1).replace('\\\\','\\')
ok(re.search(pat,"I can't check real-time data, but I can tell you") and re.search(pat,'I cannot provide live weather') and not re.search(pat,'A heat pump moves heat.'),'her "I can\'t check real-time data" now also offers the web search')
# auto-continue once
ok('"length".equals(latest.optString("finish"))' in JAVA and '!"Continue answer".equals(text)' in JAVA and 'continuing once by herself' in JAVA,'an answer at its length limit continues once by itself')
# formatting while writing and reopen notice
ok(JAVA.count('liveAnswer.setText(liveStyled(preview))')==1 and 'liveStyled(preview));' in JAVA and 'catch(RuntimeException e){return text;}' in JAVA,'the answer is formatted while she writes, and formatting can never stop the text')
ok('private static volatile boolean jobRunning;' in JAVA and 'final boolean carry=jobRunning;' in JAVA and 'I am still finishing the answer I started before Gen was closed' in JAVA,'reopening mid-answer explains the wait')
# browser window: full screen, bottom bar, direct download, sound of videos
VIEW=src('app','src','main','java','org','genesis','preview','Viewer.java'); LIST=src('app','src','main','java','org','genesis','preview','FileList.java')
ok('static void immerse(Window w)' in VIEW and 'statusBars()' in VIEW and 'BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE' in VIEW and VIEW.count('immerse(w);')==1,'her windows hide the phone\'s top bar; a swipe shows it')
ok('Viewer.immerse(getWindow())' in JAVA and 'getBoolean("full_screen",true)' in JAVA and 'case SettingsPage.FULL:Viewer.fullScreenOn=on;' in JAVA and 'flip(FULL,' in src('app','src','main','java','org','genesis','preview','SettingsPage.java').replace('add(rows.flip(','flip('),'Gen itself too, with a switch in Settings')
ok(0<VIEW.index('root.addView(bar, new LinearLayout.LayoutParams(-1, -2));\n        final FrameLayout address')<VIEW.index('final LoadLine progress = new LoadLine(a, h.accent(), 0);')<VIEW.index('root.addView(holder, new LinearLayout.LayoutParams(-1, 0, 1f));') and 'files.setMinHeight(h.dp(56))' in VIEW,'the browser buttons are at the top (the phone bar is gone) and larger')
ok('final Runnable download = () -> { note(u); download(a, h, u, agent, page); };' in VIEW and 'row.addView(arrow(a, h, h.accent(), download));' in VIEW,'one tap downloads from the files list')
ok(VIEW.count('askSave(a, h,')>=3 and '} else askSave(a, h, fileUrl, m, length, agent, page, media);' in VIEW,'a download a page starts by itself is still asked first (Update 70: only a fresh tap by the owner saves at once)')
ok('if (code == 402) problem' in VIEW and 'I do not download it.' in VIEW,'what costs money is still not downloaded')
ok('else if (code == 401 || code == 403) problem' in VIEW and 'Sign in on the website yourself' in VIEW and 'CookieManager.getInstance().flush()' in VIEW and 'c.setRequestProperty("Cookie", cookies)' in VIEW,'the owner signs in by hand in her browser; that sign-in is kept and used for downloads')
ok('input[type=password]' in VIEW and 'sign-in page, skipped' in VIEW,'she still does not read or fill in password pages')
m=re.search(r'private static String finalAddress\(.*?\n    \}',VIEW,re.S).group(0)
ok('if (!allowed(at)) return null;' in m and 'setInstanceFollowRedirects(false)' in m,'every redirect of a sound address is checked like any address she opens')
ok('static void saveSound(' in VIEW and 'MUXER_OUTPUT_MPEG_4' in VIEW and 'MUXER_OUTPUT_WEBM' in VIEW and 'String at = finalAddress(url, agent, page);' in VIEW,'the sound of a video can be saved as its own file')
ok('static void listen(' in VIEW and 'Sound of the videos on this page' in VIEW and 'Listen to the sound only' in VIEW,'the sound of a video can be heard alone, also from the Audio list')
ok('private static void volumeHint(' in VIEW and VIEW.count('volumeHint(a, h, root);')==3 and VIEW.count('setVolumeControlStream(android.media.AudioManager.STREAM_MUSIC)')==2,'media volume at zero is said and fixed with one tap; volume keys change the media volume')
ok('private static void thumb(' in VIEW and 'thumb(a, small, u, agent, page, pool, closed, thumbs, h.dp(FileList.SIZE));' in VIEW and 'addView(square, new LayoutParams(h.dp(SIZE), h.dp(SIZE)));' in LIST and 'setClipToOutline(true)' in LIST and 'pool.shutdownNow()' in VIEW,'the files list shows small square pictures; loading stops when the list closes')
m=re.search(r'private static void thumb\(.*?\n    \}',VIEW,re.S).group(0)
ok('if (closed.get() || !allowed(at)) return;' in m and 'setInstanceFollowRedirects(false)' in m and '6 * 1024 * 1024' in m,'preview pictures follow the same address rules and are size-limited')
ok('private static void fullPicture(' in VIEW and 'Open its page for the full picture' not in VIEW and 'if (thumbnail) fullPicture(a, h, o, pageOfPicture, u, best -> picture(' in VIEW,'one tap on a preview shows the full picture, without a question')
ok('fullPicture(a, h, o, pageOfPicture, u, best -> download(' in VIEW,'the arrow on a preview row saves the full picture, not the preview')
ok('private static void videoInfo(' in VIEW and 'String at = finalAddress(url, agent, page); if (at == null || closed.get()) return;' in VIEW and 'METADATA_KEY_DURATION' in VIEW and 'videoPool.shutdownNow()' in VIEW,'video rows show a frame of the video and its length; addresses are checked first')
ok('videoInfo(a, null, sub,' in VIEW and VIEW.count('GradientDrawable.OVAL')==0,'sound rows show only the length of their video; no round icons are left')
ok('Lang.t("Open website", "Website öffnen")' in VIEW and '() -> browse(a, pageOfPicture, h)));' in VIEW,'the picture screen offers Download and Open website')
print('update51_test: '+str(n)+' checks passed')
