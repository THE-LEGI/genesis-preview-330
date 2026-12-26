"""Owner-initiated evidence-to-development cycle. No network, code execution or installation."""
import json, re, time
from contextlib import closing
import native_cognition as cognition
import native_maintenance as maintenance
import native_learning as learning

ORIGIN='GENESIS local evolution cycle'
TABLE='native_evolution2300'
LIMIT=1000      # Update 78: with 32 the record was full one day, and nothing new was written down any more
SHOWN=60
COMMANDS={'run evolution cycle','evolution report','evolution history','review evolution result'}
TASKS={k:v[1] for k,v in maintenance.SIGNALS.items() if k!='other warning'}
TASKS.update(reasoning='Reproduce the failing deterministic reasoning regression with fixed public fixtures; correct the cause and preserve existing regression checks.',learning='Reproduce an exact-reference mismatch using synthetic numeric fixtures; investigate changes in the solver and add a regression without copying private learning records.')
PRIORITIES=set(TASKS)|{'vault','storage','other warning','none'}

def answer(text,problem=''):
    return {'answer':text,'origin':ORIGIN,'problem':problem}

def validate(r):
    fields={'schema','version','time','priority','sample','count','boundary','anchor','tests','failed','learning_cases','learning_checked','learning_failed'}
    if not isinstance(r,dict) or set(r)!=fields or r['schema']!=1 or not isinstance(r['version'],str) or not re.fullmatch(r'\d{1,3}\.\d{1,2}\.\d{1,2}',r['version']) or r['priority'] not in PRIORITIES:raise ValueError('Evolution record requires integrity review.')
    for key,limit in [('time',2**63-1),('sample',200),('count',200),('boundary',2**63-1),('tests',100),('failed',100),('learning_cases',128),('learning_checked',16),('learning_failed',16)]:
        if type(r[key]) is not int or not 0<=r[key]<=limit:raise ValueError('Evolution record has invalid counters.')
    if r['count']>r['sample'] or r['failed']>r['tests'] or r['learning_failed']>r['learning_checked'] or r['learning_checked']>r['learning_cases']:raise ValueError('Evolution counters disagree.')
    if (r['boundary']==0 and r['anchor'] is not None) or (r['boundary']>0 and (not isinstance(r['anchor'],str) or not re.fullmatch(r'[0-9a-f]{64}',r['anchor']))):raise ValueError('Evolution history boundary is invalid.')
    return r

def rows(core,c):
    cursor=c.execute('SELECT id, length(body), CASE WHEN length(body)<=8192 THEN body ELSE NULL END FROM '+TABLE+' ORDER BY id');cursor.row_factory=None
    raw=cursor.fetchmany(LIMIT+1)
    if len(raw)>LIMIT:raise ValueError('Evolution history exceeds its capacity; preserve records.')
    out=[]
    for ident,size,blob in raw:
        if not isinstance(blob,bytes) or not blob.startswith(core.ENC_MAGIC):raise ValueError('Evolution record is not authenticated.')
        out.append((ident,validate(json.loads(core.unpack_text(blob)))))
    return out

def snapshot(core):
    vault,_=maintenance.db_probe(core);storage,_=maintenance.storage_probe(core)
    if vault!='ok':return None,'Vault check did not pass; no evolution record written. Verify backup or retry maintenance.'
    if storage!='ok':return None,'Storage check needs attention; no evolution record written. Preserve GENESIS data.'
    total,failed=maintenance.regressions()
    counts,sample,boundary,anchor=cognition.failure_sample(core)
    with closing(core.db()) as c:items=learning.rows(c)
    batch=items[:16];failed_refs=0
    for _,obj in batch:
        ref=learning.exact(obj['question']);failed_refs+=int(not ref or ref[2]!=obj['expected'])
    priority='reasoning' if failed else 'learning' if failed_refs else sorted(counts,key=lambda k:(-counts[k],k))[0] if counts else 'none'
    r=validate(dict(schema=1,version=core.VERSION,time=int(time.time()),priority=priority,sample=sample,count=counts.get(priority,0),boundary=boundary,anchor=anchor,tests=total,failed=len(failed),learning_cases=len(items),learning_checked=len(batch),learning_failed=failed_refs))
    return r,''

def describe(r):
    lines=[f'GENESIS {r["version"]} · evolution baseline',f'Fixed local checks: {r["tests"]-r["failed"]}/{r["tests"]} passed.',f'Exact learning references: {r["learning_checked"]-r["learning_failed"]}/{r["learning_checked"]} reproduced (first 16 of {r["learning_cases"]}; no model inference).',f'Prioritized evidence: {r["priority"]}; {r["count"]}/{r["sample"]} recorded model-response signals for that category.']
    if r['priority'] in TASKS:
        lines.extend(['Suggested worker task (fixed, nonprivate template):','Develop: '+TASKS[r['priority']], 'Acceptance: reproduce the issue first, add targeted tests, pass existing checks, preserve owner controls and signed release gates. Review and explicitly submit the task using the existing worker.'])
    elif r['priority']=='other warning':lines.append('Inspect the actual warning locally before proposing a source change.')
    else:lines.append('No sampled defect justifies a new source change. Test actual device tasks before proposing a repair.')
    return '\n'.join(lines)

def command(core,text):
    if not isinstance(text,str):return None
    key=text.strip().lower().removesuffix('?')
    if key not in COMMANDS:return None
    if key=='run evolution cycle':
        r,problem=snapshot(core)
        if r is None:return answer(problem,problem)
        with closing(core.db()) as c, c:
            c.execute('BEGIN IMMEDIATE');history=rows(core,c)
            if history and all(history[-1][1][k]==v for k,v in r.items() if k not in ('time','boundary','anchor')):
                ident,r=history[-1];note='Existing equivalent evidence baseline reused.'
            elif len(history)>=LIMIT:
                return answer(f'Evolution history is full ({LIMIT} records). Existing evidence preserved; no new baseline written.','History capacity reached.')
            else:
                ident=c.execute('INSERT INTO '+TABLE+'(body) VALUES(?)',(core.seal_text(json.dumps(r,separators=(',',':'))),)).lastrowid;note='Encrypted baseline saved.'
        return answer(f'Cycle #{ident} · {note}\n'+describe(r)+'\nNo external job started, source edited or software installed.')
    with closing(core.db()) as c:history=rows(core,c)
    if not history:return answer('No evolution baseline yet. Say Run evolution cycle.')
    if key=='evolution history':
        many=len(history);history=history[-SHOWN:]
        return answer('Evolution history · local encrypted baselines'+(f' · the newest {SHOWN} of {many}' if many>SHOWN else '')+'\n'+'\n'.join(f'#{i} · {r["version"]} · {r["priority"]} · {r["tests"]-r["failed"]}/{r["tests"]} fixed checks' for i,r in history))
    ident,base=history[-1]
    if key=='evolution report':return answer(f'Cycle #{ident}\n'+describe(base)+'\nRecorded baseline, not a live check. No external job started.')
    # Prefer the last earlier-version baseline even if a new cycle has already been saved.
    older=[(i,r) for i,r in history if tuple(map(int,r['version'].split('.')))<tuple(map(int,core.VERSION.split('.')))]
    if older:ident,base=older[-1]
    current,problem=snapshot(core)
    if current is None:return answer(problem,problem)
    lines=[f'Review cycle #{ident}: {base["version"]} → {current["version"]}',f'Fixed local checks: {base["tests"]-base["failed"]}/{base["tests"]} → {current["tests"]-current["failed"]}/{current["tests"]} passed. Test definitions may change between versions; counts are not proof of improvement.',f'Exact learning references: {current["learning_checked"]-current["learning_failed"]}/{current["learning_checked"]} currently reproduced; samples may differ.']
    if base['priority'] in maintenance.SIGNALS and base['sample']:
        counts,n,boundary,_=cognition.failure_sample(core,base['boundary'])
        with closing(core.db()) as c:anchor=cognition.history_anchor(c,base['boundary'])
        if boundary<base['boundary'] or anchor!=base['anchor']:lines.append('History changed; response-rate comparison unavailable.')
        elif n<10:lines.append(f'Only {n} newer model-response metadata records; at least 10 required for a descriptive comparison.')
        else:
            after=counts.get(base['priority'],0);diff=100*(after/n-base['count']/base['sample']);lines.append(f'{base["priority"]}: {base["count"]}/{base["sample"]} → {after}/{n}; observed change {diff:+.1f} percentage points. Different tasks and models can affect this result.')
    else:lines.append('No baseline response signal to compare.')
    if not older:lines.append('No newer installed version relative to the selected baseline; this is a local recheck, not a release verification.')
    lines.append('No automatic completion, source submission or repair. A controlled reproduction, signed build and device validation are still required.')
    return answer('\n'.join(lines))
