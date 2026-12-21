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
print('update51_test: '+str(n)+' checks passed')
