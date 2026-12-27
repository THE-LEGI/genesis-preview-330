#!/usr/bin/env python3
"""Runs after smoke-session on the same disposable emulator, which is locked."""
import pathlib, re, subprocess, sys, time, xml.etree.ElementTree as ET
sys.path.insert(0,str(pathlib.Path(__file__).resolve().parent))
import emulator_guard
REPORT=pathlib.Path('build-report')
VERSION=re.search(r"(?m)^\s*versionName '([^']+)'$",pathlib.Path('app/build.gradle').read_text()).group(1)
def adb(*args,timeout=35):
    return subprocess.check_output(['adb',*args],stderr=subprocess.STDOUT,timeout=timeout,text=True)
def tree(redact=True,_guarded=0):
    # Never read a stale dump: a failed dump (screen never idle) must not look like the old screen.
    adb('shell','rm','-f','/sdcard/genesis-inference.xml')
    out=adb('shell','uiautomator','dump','/sdcard/genesis-inference.xml')
    if 'dumped to' not in out: raise subprocess.SubprocessError('UI dump failed: '+out.strip()[:200])
    xml=adb('shell','cat','/sdcard/genesis-inference.xml')
    if _guarded<3 and emulator_guard.close_foreign_anr(adb,ET.fromstring(xml)):
        time.sleep(2);return tree(redact,_guarded+1)
    root=ET.fromstring(xml);safe=ET.fromstring(xml)
    for node in safe.iter('node'):
        if node.get('class')=='android.widget.EditText':node.set('text','[redacted]')
    (REPORT/'inference-ui.txt').write_text(ET.tostring(safe,encoding='unicode'))
    # The unredacted tree is only used to check the disposable CI question that was just typed.
    return safe if redact else root

def visible(root):
    return ' | '.join(t for t in ((n.get('text') or n.get('content-desc') or '').strip()[:120] for n in root.iter('node')) if t)

def diagnose(last):
    # CI log only: visible labels (input fields are redacted) and app crash or error lines.
    print('Last UI problem:',type(last).__name__ if last else 'none',str(last)[:200] if last else '',flush=True)
    try:
        print('Visible UI:',visible(ET.fromstring((REPORT/'inference-ui.txt').read_text()))[:2500],flush=True)
    except Exception as e: print('Visible UI unavailable:',type(e).__name__,flush=True)
    try:
        log=adb('logcat','-d','-v','brief','AndroidRuntime:E','DEBUG:E','python.stderr:W','GENESIS_SESSION:V','GENESIS_ROUTE:V','GENESIS_INFERENCE:V','ActivityManager:W','*:S',timeout=60)
        print('App log (tail):\n'+'\n'.join(log.splitlines()[-60:]),flush=True)
    except subprocess.SubprocessError as e: print('App log unavailable:',type(e).__name__,flush=True)

def wait_node(text,seconds=75,dialog_button=False):
    deadline=time.monotonic()+seconds;last=None
    while time.monotonic()<deadline:
        try:
            for n in tree().iter('node'):
                if dialog_button:
                    if n.get('class')=='android.widget.Button' and n.get('text','').strip().casefold()==text.casefold():return n
                elif n.get('text')==text or n.get('content-desc')==text:return n
        except (subprocess.SubprocessError,ET.ParseError) as e:last=e
        time.sleep(1)
    diagnose(last)
    raise RuntimeError('Expected UI missing: '+text)
def find_in_chat(text,tries=10):
    # A line of an earlier part of the answer can sit above the visible conversation: scroll back to it.
    for _ in range(tries):
        try:
            root=tree()
            if any((n.get('text') or '').strip()==text or n.get('content-desc')==text for n in root.iter('node')):return True   # a sign may stand before the words
            for n in root.iter('node'):
                b=list(map(int,re.findall(r'\d+',n.get('bounds',''))))
                if n.get('class')=='android.widget.ScrollView' and len(b)==4 and b[3]-b[1]>60:
                    x=(b[0]+b[2])//2;h=b[3]-b[1]
                    adb('shell','input','swipe',str(x),str(b[1]+h//4),str(x),str(b[1]+h*3//4),'400');break
        except (subprocess.SubprocessError,ET.ParseError):pass
        time.sleep(1)
    diagnose(None)
    raise RuntimeError('Expected chat text missing: '+text)
def tap(n):
    x1,y1,x2,y2=map(int,re.findall(r'\d+',n.get('bounds','')))
    adb('shell','input','tap',str((x1+x2)//2),str((y1+y2)//2))
def focus_report():
    # Which window has input focus, and any "not responding" or crash events (no message content).
    out=[]
    try:out.append(adb('shell',"dumpsys window | grep -E 'mCurrentFocus|mFocusedApp'").strip())
    except subprocess.SubprocessError as e:out.append('window focus unavailable '+type(e).__name__)
    try:out.append('\n'.join(adb('logcat','-d','-b','events','-v','time','-s','am_anr','am_crash','am_proc_died','am_kill',timeout=60).splitlines()[-12:]))
    except subprocess.SubprocessError as e:out.append('events unavailable '+type(e).__name__)
    return '\n'.join(x for x in out if x)

def edit(text,secret=False):
    # Type only into a field that really has input focus: keystrokes sent elsewhere would press buttons
    # (space activates a focused button) or reach another window. Passphrases are typed once and never
    # read back; a disposable CI question is checked in the composer before it is sent.
    got=''
    for attempt in range(4):
        fields=[n for n in tree(redact=False).iter('node') if n.get('class')=='android.widget.EditText']
        if not fields:
            print(f'No text field on screen (attempt {attempt+1}). Visible UI:',visible(tree())[:1500],'\n'+focus_report(),flush=True)
            time.sleep(3);continue
        tap(fields[0])
        focused=False
        for _ in range(8):
            time.sleep(0.5)
            if any(n.get('class')=='android.widget.EditText' and n.get('focused')=='true' for n in tree(redact=False).iter('node')):
                focused=True;break
        if not focused:
            print(f'Text field did not take focus (attempt {attempt+1}).',focus_report(),flush=True);continue
        if attempt and not secret:
            adb('shell','input','keyevent','KEYCODE_MOVE_END')
            adb('shell','input','keyevent',*(['67']*(len(got)+8)))
        adb('shell','input','text',text.replace(' ','%s'))
        if secret:return
        time.sleep(1.5)
        got=next(((n.get('text') or '') for n in tree(redact=False).iter('node') if n.get('class')=='android.widget.EditText' and n.get('focused')=='true'),'')
        if got==text:return
        print(f'Composer holds {got[:120]!r} instead of {text!r} (attempt {attempt+1}); typing again.',focus_report(),flush=True)
    raise RuntimeError('The test text could not be entered')

def hide_keyboard():
    if re.search(r'(?:mInputShown|mIsInputViewShown)=true',adb('shell','dumpsys','input_method')):adb('shell','input','keyevent','KEYCODE_BACK')
def metrics():
    return adb('logcat','-d','-s','GENESIS_INFERENCE')
wait_node('Unlock your GENESIS');edit('CI-Preview-Only-4821',secret=True);hide_keyboard();tap(wait_node('Unlock'));wait_node('How can I help?')
edit('Hey, who are?');hide_keyboard();tap(wait_node('Send message'))
time.sleep(2)
try:print('After sending:',visible(tree())[:1500],flush=True)
except (subprocess.SubprocessError,ET.ParseError) as e:print('After sending: screen unavailable',type(e).__name__,flush=True)
expected_identity=__import__('runpy').run_path('app/src/main/python/native_identity.py')['introduction'](VERSION)
if not expected_identity.startswith(f'I am GENESIS {VERSION}. ') or 'quality and intelligence' not in expected_identity:
    raise RuntimeError('Bundled identity does not satisfy the GENESIS charter')
wait_node(expected_identity)
wait_node('Answer details')
if 'first-output' in metrics():raise RuntimeError('Built-in identity unexpectedly invoked inference')
print('Built-in identity routing passed.',flush=True)
# Actual Android chat-to-research workflow. Use a disposable public query, never owner data.
# External services may be unavailable: a truthful access diagnostic is a valid result,
# but a model-generated refusal or an absent tool invocation is not.
tap(wait_node('New chat'));wait_node('How can I help?')  # Update 31: a new chat opens directly (no confirmation)
edit('Search the internet for information about quantum computing and provide your sources.');hide_keyboard();tap(wait_node('Send message'))
# Update 47: the passphrase was typed at unlock, so the action dialog does not ask for it again in this session.
wait_node('Confirm public research');assert not any(n.get('class')=='android.widget.EditText' for n in tree().iter('node'));tap(wait_node('Cancel',dialog_button=True))
if 'completed evidence=' in adb('logcat','-d','-s','GENESIS_RESEARCH'):raise RuntimeError('Cancelled research unexpectedly completed')
tap(wait_node('Send message'));wait_node('Confirm public research');tap(wait_node('Research',dialog_button=True))
# Update 30: with readable evidence and an installed model, the local model writes a cited answer
# from the sources (slow on the emulator CPU), so allow more time.
deadline=time.monotonic()+420
while time.monotonic()<deadline:
    research_log=adb('logcat','-d','-s','GENESIS_RESEARCH');(REPORT/'research-metrics.txt').write_text(research_log)
    result=re.search(r'completed evidence=(\d+) failures=(\d+) synthesis=(local|none|failed)',research_log)
    if result:break
    time.sleep(1)
else:raise RuntimeError('Chat research did not complete through the public adapter')
print('Web search path:',adb('logcat','-d','-s','GENESIS_WEB').strip().splitlines()[-1:],flush=True)
wait_node('Answer details')
if int(result[1])==0:
    find_in_chat('I found no page that I could read. Please try it with other words.')
    if result[3]!='none' or 'first-output' in metrics():raise RuntimeError('Research without evidence unexpectedly invoked local generation')
elif result[3]!='local':raise RuntimeError('Research evidence was not summarized by the installed local model: synthesis='+result[3])
synthesized=result[3]=='local'
print('Android research adapter completed; readable evidence='+result[1]+', access failures='+result[2]+', synthesis='+result[3],flush=True)

# Isolate the first real inference from the identity-routing test; the second
# inference stays in this conversation and still exercises history and reuse.
tap(wait_node('New chat'));wait_node('How can I help?')  # Update 31: a new chat opens directly (no confirmation)
for i,prompt in enumerate(('Say hello in one short sentence.','Say goodbye in one short sentence.')):
    print(f'Starting native reply {i+1}',flush=True)
    base=len(re.findall(r'complete tokens=(\d+) ms=(\d+) warm=(true|false)',metrics()))
    starts=len(re.findall(r'prompt-start tokens=\d+ ms=\d+ warm=(?:true|false) cached=(\d+)',metrics()))
    before=metrics();failed0=before.count('inference-failed');incomplete0=len(re.findall(r'\bincomplete tokens=',before))
    edit(prompt);hide_keyboard();tap(wait_node('Send message'))
    # Separate bounded prepare (150s), prompt (300s), and short generation
    # (150s) windows; allow UI overhead. Fail immediately on native error.
    deadline=time.monotonic()+630
    while time.monotonic()<deadline:
        log=metrics();(REPORT/'inference-metrics.txt').write_text(log)
        rows=re.findall(r'complete tokens=(\d+) ms=(\d+) warm=(true|false)',log)
        if log.count('inference-failed')>failed0 or len(re.findall(r'\bincomplete tokens=',log))>incomplete0:
            try:tree()
            except Exception:pass
            raise RuntimeError('Native inference failed or was incomplete; see phase metrics and UI')
        if len(rows)>=base+1:break
        time.sleep(1)
    else:
        try:tree()
        except Exception:pass
        raise RuntimeError('No completed native inference')
    tokens,ms,warm=rows[base]
    # The research summary may already have loaded the model; otherwise the first reply loads it.
    if int(tokens)<1 or (i==0 and not synthesized and warm!='false') or (i==1 and warm!='true'):raise RuntimeError('Expected nonempty cold then warm inference')
    cached=re.findall(r'prompt-start tokens=\d+ ms=\d+ warm=(?:true|false) cached=(\d+)',log)[starts]
    if i==1 and int(cached)<1:raise RuntimeError('Second reply did not reuse the conversation cache')
    # Wait until this answer was persisted and the composer becomes empty.
    deadline=time.monotonic()+45
    while time.monotonic()<deadline:
        try:
            raw=adb('shell','uiautomator','dump','/sdcard/genesis-inference.xml');root=ET.fromstring(adb('shell','cat','/sdcard/genesis-inference.xml'))
            details=sum(n.get('text')=='Answer details' for n in root.iter('node'))
            if details>=1 and any(n.get('class')=='android.widget.EditText' and n.get('text') in ('','Ask GENESIS') for n in root.iter('node')):break
        except (subprocess.SubprocessError,ET.ParseError):pass
        time.sleep(1)
    else:raise RuntimeError('Inference was not committed to chat UI')
    print(f'Native reply {i+1}: {tokens} tokens, {ms} ms, warm={warm}, prompt tokens reused={cached}',flush=True)
if len(re.findall(r'first-output',metrics()))<2:raise RuntimeError('Missing streaming callbacks')
print('Real local generation, progress callbacks, warm model and conversation cache reuse passed.',flush=True)
