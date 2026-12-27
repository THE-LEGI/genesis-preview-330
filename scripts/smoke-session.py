#!/usr/bin/env python3
"""Emulator-only owner setup, quick app switch and manual lock tests.
Uses a disposable fixture, never a real owner account or passphrase.
"""
import pathlib, re, subprocess, sys, time, xml.etree.ElementTree as ET
sys.path.insert(0,str(pathlib.Path(__file__).resolve().parent))
import emulator_guard
REPORT=pathlib.Path('build-report')
REPORT.mkdir(exist_ok=True)

def adb(*args, timeout=30):
    return subprocess.check_output(['adb',*args],stderr=subprocess.STDOUT,timeout=timeout,text=True)

def tree(_guarded=0):
    # Never read a stale dump: a failed dump (screen never idle) must not look like the old screen.
    adb('shell','rm','-f','/sdcard/genesis-session.xml')
    out=adb('shell','uiautomator','dump','/sdcard/genesis-session.xml',timeout=30)
    if 'dumped to' not in out: raise subprocess.SubprocessError('UI dump failed: '+out.strip()[:200])
    xml=adb('shell','cat','/sdcard/genesis-session.xml')
    if _guarded<3 and emulator_guard.close_foreign_anr(adb,ET.fromstring(xml)):
        time.sleep(2);return tree(_guarded+1)
    # Persist only non-secret test UI; fixture passphrases are not real credentials.
    parsed=ET.fromstring(xml)
    for node in parsed.iter('node'):
        if node.get('class')=='android.widget.EditText': node.set('text','[redacted]')
    (REPORT/'session-ui.txt').write_text(ET.tostring(parsed,encoding='unicode'))
    return ET.fromstring(xml)

def diagnose():
    # CI log only: visible labels (input fields are already redacted) and app crash or error lines.
    try:
        texts=[(n.get('text') or n.get('content-desc') or '').strip() for n in ET.fromstring((REPORT/'session-ui.txt').read_text()).iter('node')]
        print('Visible UI:',' | '.join(t for t in texts if t)[:1500],flush=True)
    except Exception as e: print('Visible UI unavailable:',type(e).__name__,flush=True)
    try:
        log=adb('logcat','-d','-v','brief','AndroidRuntime:E','DEBUG:E','python.stderr:W','GENESIS_SESSION:V','GENESIS_STARTUP:V','ActivityManager:W','*:S',timeout=60)
        print('App log (tail):\n'+'\n'.join(log.splitlines()[-60:]),flush=True)
    except subprocess.SubprocessError as e: print('App log unavailable:',type(e).__name__,flush=True)

def scroll_down():
    # Reveal lower items of a long dialog: swipe up inside the first scrollable container.
    for n in tree().iter('node'):
        b=list(map(int,re.findall(r'\d+',n.get('bounds',''))))
        if n.get('scrollable')=='true' and len(b)==4 and b[3]-b[1]>80:
            x=(b[0]+b[2])//2
            adb('shell','input','swipe',str(x),str(b[1]+(b[3]-b[1])*3//4),str(x),str(b[1]+(b[3]-b[1])//4),'400');return True
    return False

def await_node(pred, seconds=45, scroll=False):
    # scroll=True: the item may sit below the visible part of a long dialog on small screens.
    deadline=time.monotonic()+seconds
    last=None
    while time.monotonic()<deadline:
        try:
            for n in tree().iter('node'):
                if pred(n): return n
            if scroll: scroll_down()
        except (subprocess.SubprocessError,ET.ParseError) as e:
            last=e
        time.sleep(1)
    diagnose()
    raise RuntimeError('Expected session UI did not appear: '+getattr(pred,'expected','unnamed node')+(' ('+type(last).__name__+')' if last else ''))

def text_is(s):
    def matches(n):
        if n.get('text')==s or n.get('content-desc')==s: return True
        # Android AlertDialog buttons are rendered in uppercase on some themes.
        # Only accept a case-folded match on an enabled, clickable button.
        return (n.get('class')=='android.widget.Button' and n.get('clickable')=='true'
                and n.get('enabled')=='true' and (n.get('text') or '').casefold()==s.casefold())
    matches.expected=s
    return matches

def tap(n):
    coords=list(map(int,re.findall(r'\d+',n.get('bounds',''))))
    if len(coords)!=4 or coords[2]<=coords[0] or coords[3]<=coords[1]: raise RuntimeError('Invalid UI bounds')
    adb('shell','input','tap',str((coords[0]+coords[2])//2),str((coords[1]+coords[3])//2))

def field(index):
    fields=[n for n in tree().iter('node') if n.get('class')=='android.widget.EditText']
    if len(fields)!=2: raise RuntimeError('Expected two owner setup fields')
    return fields[index]

await_node(text_is('Create new installation'))
for i in range(2):
    tap(field(i)); adb('shell','input','text','CI-Preview-Only-4821')
# Dismiss the soft keyboard only if it is visible; do not navigate away accidentally.
try:
    ime=adb('shell','dumpsys','input_method')
    if re.search(r'(?:mInputShown|mIsInputViewShown)=true',ime): adb('shell','input','keyevent','KEYCODE_BACK')
except subprocess.SubprocessError: pass
tap(await_node(text_is('Create new installation')))
await_node(text_is('How can I help?'),seconds=90)
print('Disposable owner setup passed.',flush=True)
def creates():
    return re.findall(r'GENESIS_SESSION\s*:\s*create activity=([0-9a-f]+)', adb('logcat','-d','-s','GENESIS_SESSION'))

def reopen(launcher=True):
    args=['shell','am','start','-W']
    if launcher: args+=['-a','android.intent.action.MAIN','-c','android.intent.category.LAUNCHER','-f','0x10200000']
    print(adb(*args,'-n','org.genesis.preview/.MainActivity'),flush=True)

initial=creates()
if len(initial)!=1:
    # Say what was seen, so a failure can be understood from the build log alone.
    print('Activity creations seen: %d %s' % (len(initial), initial), flush=True)
    print(adb('logcat','-d','-v','time','-s','GENESIS_SESSION','GENESIS_STARTUP')[-5000:], flush=True)
    print(adb('logcat','-d','-v','time','-b','events','-s','configuration_changed','wm_relaunch_activity','wm_relaunch_resume_activity','am_proc_died','am_crash','wm_destroy_activity')[-3000:], flush=True)
    raise RuntimeError('Expected exactly one initial Activity creation, saw %d' % len(initial))
for launcher in (True,False):
    adb('shell','input','keyevent','KEYCODE_HOME');time.sleep(3)
    reopen(launcher)
    await_node(text_is('How can I help?'))
    if creates()!=initial: raise RuntimeError('Short app switch created another Activity')
    print('Short app switch preserves unlocked session (launcher='+str(launcher)+').',flush=True)
# Update 78: the version line opens the Update Center itself, one page of rows. What needs a key opens from it and leads back to it.
tap(await_node(text_is('Updates and installed version')))
for row in ('Connect GitHub','Install downloaded update','Check builds on GitHub','Export encrypted backup'):
    await_node(text_is(row),scroll=True)
tap(await_node(text_is('Updates from source files'),scroll=True))
tap(await_node(text_is('Connect build authorization'),scroll=True))
await_node(text_is('Separate source-write token'),scroll=True)
await_node(text_is('Owner passphrase'),scroll=True)
tap(await_node(text_is('Cancel')))
await_node(text_is('Connect build authorization'),scroll=True)
tap(await_node(text_is('Back')))
await_node(text_is('Update Center'))
tap(await_node(text_is('Close')))
await_node(text_is('How can I help?'))
tap(await_node(text_is('Updates and installed version')))
tap(await_node(text_is('Connect GitHub'),scroll=True))
await_node(text_is('Fine-grained GitHub token'),scroll=True)
await_node(text_is('Owner passphrase'),scroll=True)
tap(await_node(text_is('Cancel')))
await_node(text_is('Update Center'))
tap(await_node(text_is('Close')))
await_node(text_is('How can I help?'))
print('Version opens the update menu.',flush=True)
# Update 33: one place for every setting, the Settings tab (the old top-left menu is gone).
tap(await_node(text_is('Settings')));tap(await_node(text_is('Lock now'),scroll=True))
await_node(text_is('Unlock your GENESIS'))
print('Manual lock still requires owner authentication.',flush=True)

# A real process restart must still require the passphrase.
tap(await_node(text_is('Owner passphrase')))
adb('shell','input','text','CI-Preview-Only-4821')
tap(await_node(text_is('Unlock')))
await_node(text_is('How can I help?'))
adb('shell','am','force-stop','org.genesis.preview')
reopen()
await_node(text_is('Unlock your GENESIS'))
print('Cold restart still requires owner authentication.',flush=True)

# Opt-out requires the current owner password, persists across a process restart,
# and must not weaken explicit manual locking.
def owner_input(hint):
    tap(await_node(text_is(hint)))
    adb('shell','input','text','CI-Preview-Only-4821')
    try:
        if re.search(r'(?:mInputShown|mIsInputViewShown)=true',adb('shell','dumpsys','input_method')): adb('shell','input','keyevent','KEYCODE_BACK')
    except subprocess.SubprocessError: pass

def set_password_mode(required):
    print('Testing password protection '+('on' if required else 'off')+'.',flush=True)
    tap(await_node(text_is('Settings')));tap(await_node(text_is('Password protection'),scroll=True))
    owner_input('Current owner passphrase')
    tap(await_node(text_is('Turn on' if required else 'Turn off')))
    await_node(text_is('Password protection on.' if required else 'App password protection off.'))
    tap(await_node(text_is('Chat')));await_node(text_is('How can I help?'))
    print('Password mode change confirmed.',flush=True)

owner_input('Owner passphrase');tap(await_node(text_is('Unlock')));await_node(text_is('How can I help?'))
set_password_mode(False)
adb('shell','am','force-stop','org.genesis.preview');reopen()
await_node(text_is('How can I help?'),seconds=90)
print('Password-free access persists across process restart.',flush=True)
set_password_mode(True)
adb('shell','am','force-stop','org.genesis.preview');reopen()
await_node(text_is('Unlock your GENESIS'))
print('Re-enabled protection survives process restart.',flush=True)
owner_input('Owner passphrase');tap(await_node(text_is('Unlock')));await_node(text_is('How can I help?'))
set_password_mode(False)
tap(await_node(text_is('Settings')));tap(await_node(text_is('Lock now'),scroll=True))
await_node(text_is('Unlock your GENESIS'))
adb('shell','am','force-stop','org.genesis.preview');reopen()
await_node(text_is('Unlock your GENESIS'))
print('Explicit Lock restores protection permanently.',flush=True)
