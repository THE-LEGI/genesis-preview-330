"""Deterministic research and document workspace. No execution of document/source text.
Only explicit, bridge-authenticated requests may save notes or retrieve public data.
"""
import collections, csv, datetime, json, math, re, statistics, time
from decimal import localcontext
import native_english, native_numbers as numbers, native_sheets as sheets
from native_evolution import terms

# Bounded session cache. Never persisted; bridge clears it when locking/suspending.
_CACHE=collections.OrderedDict()
TTL=900

def clear(): _CACHE.clear()
def cache_put(topic, result):
    key=topic.casefold(); _CACHE[key]=(time.monotonic(),result);_CACHE.move_to_end(key)
    while len(_CACHE)>3:_CACHE.popitem(last=False)
def cache_get(topic):
    key=topic.casefold();v=_CACHE.get(key)
    if v is None:return None
    if time.monotonic()-v[0]>TTL:_CACHE.pop(key,None);return None
    return v[1]

def command(text):
    m=re.fullmatch(r'(?is)(research plan|review dossier|document summary|text statistics|keyword analysis|csv analysis|json analysis|workflow preview|local workflow|save workflow|run saved workflow|view workflow|delete workflow)\s*:\s*(.+)',text.strip())
    return (m[1].casefold(),m[2].strip()) if m else None

def plan(topic):
    return {'answer':'Research plan (not executed): '+topic+'\n1. Retrieve overview and publication records.\n2. Separate readable evidence from metadata.\n3. Deduplicate records and rank by topic overlap.\n4. Identify reported publication dates and conflicting numeric statements for manual review.\n5. Report evidence gaps and links.\nUse Research dossier: '+topic+' to approve public retrieval.','origin':'GENESIS research planner'}

def year(value):
    m=re.match(r'^(\d{4})(?:-|$)',str(value or ''))
    if not m:return None
    y=int(m[1]);return y if 1450<=y<=datetime.date.today().year+1 else None

def crossref_year(row):
    for key in ('published','published-print','published-online','issued'):
        obj=row.get(key)
        dates=obj.get('date-parts') if isinstance(obj,dict) else None
        if isinstance(dates,list) and dates and isinstance(dates[0],list) and dates[0] and type(dates[0][0]) is int:
            y=year(dates[0][0])
            if y:return y
    return None

def dossier(result):
    topic=result['topic'];words=terms(topic);rows=result['rows'];now=datetime.date.today().year
    ranked=[];numbers={};readable=metadata=0;families=set();recent=unknown=0
    for i,r in enumerate(rows,1):
        y=year(r.get('year'));recent+=bool(y and y>=now-5);unknown+=y is None
        if r.get('kind')=='Metadata only':metadata+=1;continue
        body=r.get('text','');
        if len(body)<80:continue
        readable+=1;families.add(r.get('family','Unknown'))
        sentences=[s.strip() for s in re.split(r'(?<=[.!?])\s+',body) if 35<=len(s.strip())<=500]
        if not sentences:sentences=[body[:400]]
        best=max(sentences,key=lambda s:len(words&terms(s)))
        score=len(words&terms(r.get('title','')+' '+best))
        ranked.append((score,i,best))
        # Only a review cue; different populations/units/time periods can legitimately differ.
        for n in re.findall(r'(?<![\w.])(\d{1,5}(?:\.\d+)?)\s*%',best):numbers.setdefault(n,set()).add(i)
    ranked.sort(key=lambda t:(-t[0],t[1]))
    lines=[f'Research dossier: {topic}',f'Readable records: {readable}; metadata only: {metadata}; readable provider families: {len(families)}.',f'Reported publication dates: {recent} dated {now-5} or later; {unknown} unknown. Dates do not establish current validity.', 'Evidence coverage (not a truth or credibility score): '+('multi-provider' if len(families)>1 else 'limited')+'.', 'Ranked excerpts (lexical relevance, not verified claims):']
    lines += [f'[{i}] {s[:360]}' for _,i,s in ranked[:5]] or ['No readable evidence retrieved.']
    if len(numbers)>1 and len(set().union(*numbers.values()))>1:lines.append('Numeric review cue: different percentage values appear across excerpts. Check their measurement, population and context; this is not a detected contradiction.')
    if result.get('failures'):lines.append('Access gaps: '+'; '.join(result['failures'])[:900])
    lines.append('Source inventory (provider and reported year are provenance, not proof of quality):')
    for i,r in enumerate(rows,1):lines.append(f'[{i}] {r.get("title","")} · {r.get("kind","")} · {r.get("family","")} · {year(r.get("year")) or "date unknown"}\n{r.get("url","")}')
    return {'answer':'\n\n'.join(lines)[:10000],'origin':'Public research · GENESIS dossier · retrieved evidence, not independently verified','evidence':readable,'sources':len(rows),'failures':len(result.get('failures',[])),'problem':'Some sources unavailable; see access gaps.' if result.get('failures') else ('No readable evidence.' if not readable else '')}

MAX_DOC=262144

def validate_text(text):
    if not isinstance(text,str) or not text.strip() or len(text)>MAX_DOC or '\x00' in text or any(ord(c)<32 and c not in '\n\r\t' for c in text):raise ValueError('Use nonempty UTF-8 text up to 256 KiB; binary documents are not supported.')
    if len(text.encode('utf-8'))>MAX_DOC:raise ValueError('Text exceeds 256 KiB.')
    return text

def document(text,mode='document summary'):
    text=validate_text(text);lines=text.splitlines();words=re.findall(r'[^\W_]+',text.casefold());vocab=terms(text);counts=collections.Counter(w for w in words if w in vocab);freq=counts.most_common(12)
    german=native_english.language()=='de';counted=(len(text),len(words),len(lines),len(text.encode('utf-8')))
    stats=('Zeichen: %d · Wörter: %d · Zeilen: %d · Bytes in UTF-8: %d' if german else 'Characters: %d · Words: %d · Lines: %d · UTF-8 bytes: %d')%counted
    keywords=('Häufige Wörter: ' if german else 'Frequent content terms: ')+(', '.join(f'{w} ({n})' for w,n in freq) or ('keine' if german else 'None'))
    if mode=='text statistics':out=stats
    elif mode=='keyword analysis':out=keywords
    elif mode=='csv analysis':out=csv_report(text)
    elif mode=='json analysis':out=json_report(text)
    elif mode=='document summary':
        sentences=[s.strip() for s in re.split(r'(?<=[.!?])\s+|\n+',text) if len(s.strip())>=20][:2000]
        ranked=sorted(enumerate(sentences),key=lambda p:(-sum(counts[w] for w in terms(p[1][:600])),p[0]))[:5]
        out=stats+'\n'+keywords+('\nStellen aus dem Text, Wort für Wort:\n' if german else '\nSelected original excerpts (not generated conclusions):\n')+'\n'.join('- '+s[:400] for _,s in sorted(ranked))
    else:raise ValueError('Unsupported document operation.')
    return {'answer':out[:8000],'origin':'GENESIS local document analysis · no network'}

def _shown(v,unit,german):
    """A result of a table: exact when it ends, else six digits and never fewer than two places: 33.3333, 0.666667, 1234567.89."""
    text,exact=numbers.measured(v,unit,german)
    return text if exact else numbers.measured(round(v,max(2,5-v.adjusted())),unit,german)[0]

def csv_report(text):
    """A table in a text, with ";" or "," between its columns: what every column holds. Numbers are read and written in the way of their language (native_sheets)."""
    german=native_english.language()=='de'
    try:between,rows=sheets.split(text)
    except (csv.Error,OverflowError):raise ValueError('Invalid or oversized CSV.') from None
    header=rows.pop(0)
    if len(header)>32:raise ValueError('CSV requires 1–32 columns.')
    if len(rows)>10000:raise ValueError('CSV must have consistent columns and at most 10,000 rows.')
    mark={';':',',',':'.'}.get(between,',' if german else '.')
    many=lambda n,one,more:f'{n} {one if n==1 else more}'
    out=['Tabelle: '+many(len(rows),'Zeile','Zeilen')+' mit Daten, '+many(len(header),'Spalte','Spalten')+' (die erste Zeile sind die Überschriften).' if german else 'CSV: '+many(len(rows),'data row','data rows')+', '+many(len(header),'column','columns')+' (first row is header).']
    for i,head in enumerate(header):
        cells=[r[i] for r in rows if r[i].strip()];found,unit=sheets.values(head,cells,mark);col=[v for v in found if v is not None];other=len(cells)-len(col);missing=len(rows)-len(cells)
        name=head.strip()[:60] or ('Spalte ' if german else 'Column ')+str(i+1)
        item=f'{name}: {missing} leer, {other} ohne Zahl.' if german else f'{name}: {missing} missing; {other} nonnumeric/unsupported.'
        if col and not other:
            with localcontext() as c:
                c.prec=60;total=sum(col);results=(min(col),max(col),total/len(col),statistics.median(col),total)
                shown=[_shown(v,unit,german) for v in results]
            item+=(' '+many(len(col),'Zahl','Zahlen')+': kleinste %s, größte %s, Mittelwert %s, Median %s, Summe %s.' if german else ' Numeric count '+str(len(col))+', min %s, max %s, mean %s, median %s, sum %s.')%tuple(shown)
        out.append(item)
    return '\n'.join(out)

def json_report(text):
    def reject_constant(_):raise ValueError('JSON contains nonstandard numeric values.')
    def unique(pairs):
        d={}
        for k,v in pairs:
            if k in d:raise ValueError('JSON has duplicate keys.')
            d[k]=v
        return d
    try:obj=json.loads(text,parse_constant=reject_constant,object_pairs_hook=unique)
    except (ValueError,RecursionError):raise ValueError('Invalid, duplicate-key or excessively nested JSON.') from None
    stack=[(obj,0)];counts=collections.Counter();max_depth=0;n=0
    while stack:
        value,depth=stack.pop();n+=1;max_depth=max(max_depth,depth)
        if n>50000 or depth>64:raise ValueError('JSON structure exceeds analysis limits.')
        if isinstance(value,float) and not math.isfinite(value):raise ValueError('JSON contains an out-of-range numeric value.')
        counts[type(value).__name__]+=1
        if isinstance(value,dict):stack.extend((v,depth+1) for v in value.values())
        elif isinstance(value,list):stack.extend((v,depth+1) for v in value)
    return 'JSON structure · '+type(obj).__name__+' root · '+str(n)+' values · depth '+str(max_depth)+'\n'+', '.join(k+': '+str(v) for k,v in sorted(counts.items()))+('\nTop-level keys: '+', '.join(k[:60] for k in list(obj)[:20]) if isinstance(obj,dict) else '')

def workflow(text,run=None,stopped=lambda:False):
    steps=workflow_steps(text)
    # Every step is explicit and independent. No chaining of generated text as commands.
    if run is None:return {'answer':'Local workflow preview · no actions executed\n'+'\n'.join(f'{i}. {s}' for i,s in enumerate(steps,1))+'\nRun with Local workflow: ... Only supported read-only tools may execute.','origin':'GENESIS workflow planner'}
    results=[];failed=0;done=0
    for i,s in enumerate(steps,1):
        if stopped():raise ValueError('Workflow stopped.')
        try:r=run(s)
        except (ValueError,ArithmeticError):r=None
        if not r:failed+=1;results.append(f'{i}. {s}\nNot executed: unsupported or failed local step.')
        else:done+=1;results.append(f'{i}. {s}\n{str(r["answer"])[:850]}')
    return {'answer':f'Local workflow · {done} completed / {failed} unavailable\n\n'+'\n\n'.join(results),'origin':'GENESIS read-only workflow','problem':'Some steps unavailable; no external actions taken.' if failed else ''}


def workflow_steps(text):
    steps=[s.strip() for s in text.split(' | ')]
    if not 2<=len(steps)<=8 or any(not 1<=len(s)<=300 or '\n' in s or '\r' in s for s in steps):raise ValueError('Use 2–8 local steps separated by " | ".')
    return steps


def _workspace_record(core,ident):
    with core.db() as c:row=c.execute('SELECT body FROM native_workspaces440 WHERE id=?',(ident,)).fetchone()
    if row is None:raise ValueError('Workflow not found.')
    obj=json.loads(row[0]);steps=obj.get('steps');results=obj.get('results')
    if obj.get('version')!=1 or not isinstance(steps,list) or not 2<=len(steps)<=8 or any(not isinstance(s,str) or not 1<=len(s)<=300 for s in steps) or not isinstance(results,list) or len(results)>len(steps):raise ValueError('Invalid saved workflow.')
    for r in results:
        if not isinstance(r,dict) or r.get('state') not in ('done','unavailable') or not isinstance(r.get('answer'),str) or len(r['answer'])>850:raise ValueError('Invalid saved workflow result.')
    return obj


def _workspace_id(value):
    if not re.fullmatch(r'[1-9]\d{0,8}',value):raise ValueError('Enter a workflow number.')
    return int(value)


def save_workflow(core,text):
    steps=workflow_steps(text)
    if any(core.MEMORY_PRIVATE.search(x) or re.search(r'\S+@\S+|\b\d{7,}\b',x) for x in steps):raise ValueError('Do not save credentials or private identifiers in a workflow.')
    obj={'version':1,'steps':steps,'results':[]}
    with core.db() as c:
        c.execute('BEGIN IMMEDIATE')
        rows=c.execute('SELECT id,body FROM native_workspaces440 ORDER BY id').fetchall()
        for ident,body in rows:
            if json.loads(body).get('steps')==steps:return {'answer':f'Identical workflow already saved as #{ident}. Existing progress kept.','origin':'GENESIS saved workflow'}
        if len(rows)>=20:raise ValueError('Saved workflow limit (20). Delete an unused workflow first.')
        ident=c.execute('INSERT INTO native_workspaces440(body) VALUES(?)',(core.compact_text(json.dumps(obj,ensure_ascii=False)),)).lastrowid
    return {'answer':f'Encrypted local workflow #{ident} saved with {len(steps)} steps. Nothing executed. Use Run saved workflow: {ident}.','origin':'GENESIS saved workflow'}


def list_workflows(core):
    with core.db() as c:rows=c.execute('SELECT id FROM native_workspaces440 ORDER BY id DESC LIMIT 20').fetchall()
    lines=['Saved read-only workflows (encrypted; no automatic execution)']
    for (ident,) in rows:
        o=_workspace_record(core,ident);lines.append(f'#{ident} · {len(o["results"])}/{len(o["steps"])} processed · {o["steps"][0][:80]}')
    if not rows:lines.append('None. Use Save workflow: step | step.')
    return {'answer':'\n'.join(lines),'origin':'GENESIS saved workflow'}


def view_workflow(core,ident):
    o=_workspace_record(core,ident);steps=o['steps'];results=o['results'];lines=[f'Workflow #{ident} · {len(results)}/{len(steps)} processed.']
    for i,step in enumerate(steps):
        r=results[i] if i<len(results) else None
        lines.append(f'{i+1}. {step}\n'+(r['state']+': '+r['answer'] if r else 'Pending'))
    if len(results)<len(steps):lines.append(f'Use Run saved workflow: {ident} to process remaining steps.')
    return {'answer':'\n\n'.join(lines)[:10000],'origin':'GENESIS saved workflow','problem':'Some steps unavailable; no external actions taken.' if any(r['state']=='unavailable' for r in results) else ''}


def run_workflow(core,ident,run,stopped):
    o=_workspace_record(core,ident)
    for i in range(len(o['results']),len(o['steps'])):
        if stopped():raise ValueError('Workflow stopped. Completed steps saved; run the same workflow to resume.')
        try:r=run(o['steps'][i])
        except (ValueError,ArithmeticError):r=None
        if stopped():raise ValueError('Workflow stopped. Completed steps saved; run the same workflow to resume.')
        o['results'].append({'state':'done' if r else 'unavailable','answer':str(r['answer'])[:850] if r else 'Unsupported or failed read-only step.'})
        with core.db() as c:
            c.execute('UPDATE native_workspaces440 SET body=? WHERE id=?',(core.compact_text(json.dumps(o,ensure_ascii=False)),ident))
    return view_workflow(core,ident)


def delete_workflow(core,value):
    match=re.fullmatch(r'([1-9]\d{0,8}) confirm',value,re.I)
    if not match:raise ValueError('To delete this workflow and its saved results, enter Delete workflow: NUMBER confirm.')
    ident=int(match[1]);_workspace_record(core,ident)
    with core.db() as c:c.execute('DELETE FROM native_workspaces440 WHERE id=?',(ident,))
    return {'answer':f'Deleted workflow #{ident}. Original notes and chat records were not changed.','origin':'GENESIS saved workflow'}
