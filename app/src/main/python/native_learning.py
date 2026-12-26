"""Bounded local experience ledger. Numeric evidence only; never trains model weights."""
import json
import re
from fractions import Fraction
import native_reasoning as reasoning
import native_cognition as cognition

ORIGIN='GENESIS local learning ledger'
TABLE='native_learning2200'
LIMIT=128
MAX_COUNT=1000000

def key(question):
    return ' '.join(question.strip().rstrip('?!.' ).casefold().split())

def exact(question):
    if not isinstance(question,str) or len(question)>2000 or '\n' in question or '\r' in question:return None
    r=reasoning.reply(question)
    if r:
        if r.get('problem'):return None
        m=re.match(r'(x = )?('+reasoning.N+r')(%)?\.(?:\s|$)',r['answer'])
        if m:return ('equation' if m[1] else 'percent' if m[3] else 'number',Fraction(m[2]),r['answer'])
        return None
    v=reasoning.arithmetic_expected(question)
    if v is not None and re.fullmatch(reasoning.N,reasoning.display(v)):
        return ('number',v,reasoning.display(v)+'.')
    return None

def safe(core,text):
    return isinstance(text,str) and not core.MEMORY_PRIVATE.search(text) and not cognition.SECRET.search(text) and not any(ord(ch)<32 for ch in text)

def validate(obj):
    if not isinstance(obj,dict) or obj.get('version')!=1 or not isinstance(obj.get('question'),str) or not 1<=len(obj['question'])<=2000 or not isinstance(obj.get('expected'),str) or len(obj['expected'])>2000:
        raise ValueError('Learning record needs integrity review.')
    for k in ('wrong','correct','local','checks','failed_checks'):
        if type(obj.get(k)) is not int or not 0<=obj[k]<=MAX_COUNT:raise ValueError('Learning counters need integrity review.')
    if not obj['wrong'] or obj['failed_checks']>obj['checks']:raise ValueError('Invalid learning evidence counts.')
    return obj

def rows(c):
    # No plaintext index of personal questions; bounded by capacity.
    raw=c.execute('SELECT id,body FROM '+TABLE+' ORDER BY id').fetchmany(LIMIT+1)
    if len(raw)>LIMIT:raise ValueError('Learning ledger exceeds its supported capacity.')
    return [(ident,validate(json.loads(body))) for ident,body in raw]

def store(core,c,ident,obj):
    validate(obj);blob=core.seal_text(json.dumps(obj,ensure_ascii=False))
    if ident is None:c.execute('INSERT INTO '+TABLE+'(body) VALUES(?)',(blob,))
    else:c.execute('UPDATE '+TABLE+' SET body=? WHERE id=?',(blob,ident))

def bump(obj,name):obj[name]=min(MAX_COUNT,obj[name]+1)

def observe(core,c,question,answer,kind,finish,origin=''):
    """Record only comparable, complete numeric responses. Caller owns the transaction."""
    if finish!='eos' or kind not in ('model','cloud','nexus','tool') or not safe(core,question):return
    ref=exact(question)
    if not ref:return
    style,value,expected=ref
    if kind=='tool':
        if origin!=reasoning.ORIGIN and origin!=ORIGIN:return
        if answer!=expected:return
        outcome='local'
    else:
        m=re.fullmatch(r'\s*(?:answer\s*:\s*)?(x\s*=\s*)?('+reasoning.N+r')(%)?\s*[.!]?\s*',answer,re.I)
        if not m or style!=('equation' if m[1] else 'percent' if m[3] else 'number'):return
        outcome='correct' if Fraction(m[2])==value else 'wrong'
        if outcome=='wrong' and not reasoning.question_problem(question,answer):return
    records=rows(c);matches=[(ident,obj) for ident,obj in records if key(obj['question'])==key(question)]
    if len(matches)>1:raise ValueError('Duplicate learning records need review.')
    if matches:
        ident,obj=matches[0]
        if obj['expected']!=expected:return # changed solver behavior is not a comparable attempt
    else:
        if outcome!='wrong' or len(records)>=LIMIT:return
        ident=None;obj={'version':1,'question':question.strip(),'expected':expected,'wrong':0,'correct':0,'local':0,'checks':0,'failed_checks':0}
    bump(obj,outcome);store(core,c,ident,obj)

def learned_reply(core,question):
    # Recompute, never trust stored text as a fact; no private data is passed to the model.
    ref=exact(question)
    if not ref or not safe(core,question):return None
    try:
        with core.db() as c:
            matches=[obj for _,obj in rows(c) if key(obj['question'])==key(question)]
    except Exception:return None # ordinary deterministic tools remain usable if the optional ledger is unavailable
    if len(matches)==1 and matches[0]['expected']==ref[2]:
        return {'answer':ref[2],'origin':ORIGIN,'problem':''}
    return None

def summary(core):
    with core.db() as c:items=rows(c)
    counts={name:sum(obj[name] for _,obj in items) for name in ('wrong','correct','local','checks','failed_checks')}
    return len(items),counts

def report(core,run=False):
    if run:
        with core.db() as c:
            c.execute('BEGIN IMMEDIATE');items=rows(c)
            # Rotate across all cases, keeping each owner-triggered run bounded.
            batch=sorted(items,key=lambda pair:(pair[1]['checks'],pair[0]))[:16]
            passed=0
            for ident,obj in batch:
                current=exact(obj['question']);ok=bool(current and current[2]==obj['expected'])
                bump(obj,'checks')
                if ok:passed+=1
                else:bump(obj,'failed_checks')
                store(core,c,ident,obj)
        prefix=f'Local review: {passed}/{len(batch)} stored reference cases reproduced; {len(items)-len(batch)} not reviewed in this run.\n'
    else:prefix=''
    n,c=summary(core)
    queue=cognition.learning_queue(core)['answer']
    text=(prefix+f'Independent learning · {n}/{LIMIT} exact-error cases\nRecorded comparable model errors: {c["wrong"]}; later correct model responses: {c["correct"]}; exact local replays: {c["local"]}.\nReference rechecks: {c["checks"]-c["failed_checks"]}/{c["checks"]} passed historically. These are narrow regression observations, not a model accuracy rate or general intelligence score.\n\n'+queue+'\n\nAutomatic capture only records supported numeric errors and comparable subsequent attempts. No network request or model training. At capacity, existing cases continue to be tracked; new cases are not added.')
    return {'answer':text,'origin':ORIGIN,'problem':''}

def owner_notes(core):
    """(number, text) of every note of the owner, newest first. Read in blocks, so that thousands of notes need little memory."""
    ids=sorted(core.note_ids_of('owner'),reverse=True)
    for k in range(0,len(ids),200):
        with core.db() as c:part=c.execute('SELECT id,body FROM notes WHERE id IN ('+','.join(map(str,ids[k:k+200]))+') ORDER BY id DESC').fetchall()
        yield from part

def recall_correction(core,question):
    if not 2<=len(question)<=500 or not safe(core,question):raise ValueError('Enter the original non-secret question (2–500 characters, one line).')
    prefix='Owner correction (unverified) for question: '
    matches=[]
    for ident,body in owner_notes(core):
        if not isinstance(body,str) or not body.startswith(prefix):continue
        original,sep,value=body[len(prefix):].partition('\nCorrection: ')
        if not sep or key(original)!=key(question):continue
        detail=core.note_detail(ident);origin=detail.get('origin') or {}
        if origin.get('kind')!='owner' or origin.get('edited') or not safe(core,value):continue
        matches.append((ident,value))
    unique={value for _,value in matches}
    if len(unique)>1:answer='Conflicting owner corrections found in notes '+', '.join('#'+str(i) for i,_ in matches)+'. Review the original notes; no correction selected.'
    elif unique:answer='Owner correction (unverified), note #'+str(matches[0][0])+':\n'+matches[0][1]
    else:answer='No matching unchanged owner correction found in your notes.'
    return {'answer':answer,'origin':ORIGIN,'problem':''}

def command(core,text):
    if not isinstance(text,str):return None
    raw=text.strip();k=raw.casefold().removesuffix('?')
    if k=='learning report':return report(core)
    if k=='run learning review':return report(core,True)
    m=re.match(r'(?i)^recall correction\s*:',raw)
    if m:return recall_correction(core,raw[m.end():].strip())
    return None
