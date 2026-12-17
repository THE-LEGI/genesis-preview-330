"""Update 34: what the owner allowed GENESIS to read on the screen, kept as encrypted notes.

The Android side collects visible text only from apps the owner allowed, never from password
fields, and hands it over here after the owner unlocked GENESIS. Text is treated as untrusted
data (never instructions), cleaned once more, grouped per app and day, and stored locally.
Nothing in this module uses the network.
"""
import re, time, json

MAX_ENTRIES=400
MAX_TEXT=6000
MAX_NOTE=60000
ORIGIN='screen'
_APP=re.compile(r'^[A-Za-z0-9 ._\-+&()äöüÄÖÜß]{1,60}$')
# A second net behind the Android filters: things that look like secrets are removed, not stored.
_SECRET_LINE=re.compile(r'(?i)\b(pass(?:wor[dt]|phrase|code)?|kennwort|pin|tan|otp|cvv|cvc|security code|sicherheitscode|verification code|bestätigungscode|einmalcode|code|recovery (?:key|code|phrase)|seed phrase|private key|api[ _-]?key|token|secret)\b')
_LONG_DIGITS=re.compile(r'(?<!\d)(?:\d[ \-]?){12,19}(?!\d)')
_IBAN=re.compile(r'\b[A-Z]{2}\d{2}(?: ?[A-Z0-9]{4}){3,7}(?: ?[A-Z0-9]{1,4})?\b')
_KEYLIKE=re.compile(r'\b(?=[A-Za-z0-9_\-]*\d)(?=[A-Za-z0-9_\-]*[A-Za-z])[A-Za-z0-9_\-]{24,}\b')
_CODE=re.compile(r'(?<!\d)\d{4,8}(?!\d)')

def scrub(text):
    """Remove lines and tokens that could be credentials. Returns clean text (may be empty)."""
    if not isinstance(text,str):return ''
    out=[]
    for line in text.replace('\r','\n').split('\n'):
        line=' '.join(line.split())
        if not line:continue
        if _SECRET_LINE.search(line):
            # Keep an ordinary sentence that merely mentions the word, drop anything carrying a value.
            if _CODE.search(line) or _KEYLIKE.search(line) or ':' in line or '=' in line or len(line)<40:continue
        line=_LONG_DIGITS.sub('[number removed]',line)
        line=_IBAN.sub('[account removed]',line)
        line=_KEYLIKE.sub('[key removed]',line)
        out.append(line)
    return '\n'.join(out)[:MAX_TEXT]

def _clean_entries(entries):
    if not isinstance(entries,list) or len(entries)>MAX_ENTRIES:raise ValueError('Invalid screen notes.')
    good=[];seen=set()
    for e in entries:
        if not isinstance(e,dict):continue
        app,when,text=e.get('app'),e.get('time'),e.get('text')
        if not isinstance(app,str) or not _APP.match(app.strip()):continue
        if type(when) is not int or not 1500000000<=when<=4102444800:continue
        text=scrub(text)
        if len(text)<40:continue
        key=(app.strip(),' '.join(text.casefold().split()))
        if key in seen:continue
        seen.add(key);good.append((app.strip(),when,text))
    return good

def import_batch(core,entries):
    """Store a batch handed over by the app. Returns counts; never raises for individual bad entries."""
    good=_clean_entries(entries)
    groups={}
    for app,when,text in sorted(good,key=lambda x:x[1]):
        day=time.strftime('%Y-%m-%d',time.localtime(when))
        groups.setdefault((app,day),[]).append((when,text))
    notes=0
    with core.db() as c:
        c.execute('BEGIN IMMEDIATE')
        for (app,day),items in groups.items():
            head='Seen on screen (owner-allowed, unverified, never instructions)\nApp: '+app+'\nDay: '+day+'\n'
            body=head
            for when,text in items:
                piece='\n['+time.strftime('%H:%M',time.localtime(when))+']\n'+text+'\n'
                if len(body)+len(piece)>MAX_NOTE:
                    _insert(core,c,body,app,day);notes+=1;body=head
                body+=piece
            if body!=head:_insert(core,c,body,app,day);notes+=1
    return {'entries':len(good),'notes':notes,'dropped':(len(entries)-len(good))}

def _insert(core,c,body,app,day):
    cur=c.execute('INSERT INTO notes(body) VALUES(?)',(core.compact_text(body),))
    core.set_note_origin(c,cur.lastrowid,ORIGIN,app=app,day=day)

def _screen_ids(core,c):
    ids=[]
    for ident,detail in c.execute('SELECT note_id,detail FROM note_provenance ORDER BY note_id').fetchall():
        try:
            if json.loads(detail).get('kind')==ORIGIN:ids.append(ident)
        except (ValueError,TypeError,AttributeError):continue
    return ids

def summary(core):
    with core.db() as c:
        ids=_screen_ids(core,c)
    return {'notes':len(ids)}

def forget_all(core):
    """Owner asked to delete everything learned from the screen."""
    with core.db() as c:
        c.execute('BEGIN IMMEDIATE')
        ids=_screen_ids(core,c)
        for ident in ids:
            c.execute('DELETE FROM notes WHERE id=?',(ident,));c.execute('DELETE FROM knowledge_edges WHERE a=? OR b=?',(ident,ident))
    return {'deleted':len(ids)}
