"""Bounded, local intelligence coordination. No model output can invoke these tools.

No network, persistence, or credentials in planning, indexing or verification.
The bridge explicitly approves the only network and note-write paths.
"""
import collections, re, json, math
import native_phrases as phrases
import native_numbers as numbers


def local_plan(text):
    """Explicit multi-step syntax; do not infer authorizations from arbitrary prose."""
    m=re.fullmatch(r'(?is)(?:combine|solve steps|kombiniere)\s*:\s*(.+)',text.strip())
    if not m:return None
    parts=[x.strip() for x in m[1].split(' | ')]
    if not 2<=len(parts)<=4 or any(not 1<=len(x)<=300 or '\n' in x for x in parts):
        raise ValueError('Use 2–4 local steps separated by " | ". Each step may contain up to 300 characters.')
    return parts


def execute_plan(parts, run):
    # No execution of generated commands. The caller supplies only read-only deterministic tools.
    out=[];unsupported=0
    for i,part in enumerate(parts,1):
        try:result=run(part)
        except (ValueError, ArithmeticError):result=None
        if result is None:
            unsupported+=1;out.append(f'{i}. {part}\nNot executed: no supported local tool matched.')
        else:out.append(f'{i}. {part}\n{str(result["answer"])[:1100]}')
    return {'answer':'Local plan · independent steps\n\n'+'\n\n'.join(out),'origin':'GENESIS bounded local coordinator',
            'problem':'Some steps were unsupported; no model, external action or network was used.' if unsupported else ''}


def topic_command(text):
    m=re.fullmatch(r'(?is)(review knowledge|review memory|wissensprüfung|related notes|knowledge connections|memory conflicts|find contradictions|wissenskonflikte)\s*:\s*(.{1,300})',text.strip())
    if m:return (m[1].casefold(),m[2].strip())
    return None


def review(core,topic,kind='review knowledge'):
    """Reuse encrypted notes and existing read-only relationship/conflict engine."""
    result=core.related_knowledge(topic)
    found=result['notes'][:8]
    lines=['Local knowledge review: '+topic,'Stored material is not independently verified. Originals are unchanged.']
    if not found:lines.append('No matching notes in the bounded local search.')
    for note in found:
        lines.append('Note #'+str(note['id'])+' · '+str(note.get('created',''))+'\n'+core.context_excerpt(topic,note['excerpt'],220))
    edges=result['edges'][:10]
    if edges:
        lines.append('Connections (suggestions are not confirmed facts):\n'+'\n'.join(f'#{x["a"]} ↔ #{x["b"]}: {x["type"]} · {str(x["relation"])[:150]}' for x in edges))
    conflicts=result['conflicts'][:8]
    candidates=result['consolidation']['candidates'][:8]
    if conflicts:lines.append('Possible contradictions: '+', '.join(str(x)[:150] for x in conflicts))
    if candidates:lines.append('Review candidates:\n'+'\n'.join(str(x['kind'])+' · notes '+', '.join('#'+str(i) for i in x['ids']) for x in candidates))
    if found and not conflicts and not candidates:lines.append('No conflict signals detected in these excerpts. This does not establish accuracy.')
    return {'answer':'\n\n'.join(lines)[:5800],'origin':'GENESIS local knowledge review'}


def explicit_note(text):
    """What the owner asks her to remember, or None. Recognised in native_phrases, in both languages."""
    found=phrases.wish(text)
    return found.get('note') if found else None


def _pair(t):
    q=t['question'][:1000].replace('\x00','').strip() or t.get('wrote_first','');a=t['answer'][:1800].replace('\x00','').strip()
    return (q,a) if q and a else None


def _relevant_earlier(turns, query, covered_by, limit=2):
    """Indices of up to `limit` distinct exchanges in `turns` relevant to the query.
    Use only owner-question terms; reward new topic terms, discounted when frequent."""
    from collections import Counter
    words=terms(query)
    if len(words)<2 or not turns:return []
    indexed=[terms(t['question']) for t in turns]
    frequency=Counter(word for ws in indexed+[terms(t['question']) for t in covered_by] for word in ws)
    covered=set(words & set().union(*[terms(t['question']) for t in covered_by[-2:]])) if covered_by else set()
    chosen=[]
    candidates=[(i,words & ws) for i,ws in enumerate(indexed) if len(words & ws)>=2]
    while candidates and len(chosen)<limit:
        eligible=[(sum(1/frequency[w] for w in shared-covered),len(shared-covered),i,shared) for i,shared in candidates]
        score,new_count,i,shared=max(eligible,key=lambda v:(v[0],v[1],v[2]))
        if not score or (chosen and new_count<1):break
        chosen.append(i);covered.update(shared)
        candidates=[(j,ws) for j,ws in candidates if j!=i]
    return sorted(chosen)


def stable_context(turns, query='', start_id=None, budget=6400, max_turns=12):
    """Conversation context for the persistent local engine.
    The window is append-only: it keeps every eligible exchange from start_id on, and when it
    outgrows max_turns or the UTF-8 byte budget it drops the oldest half at once. The prompt
    prefix therefore stays identical for several turns and the engine reuses its cache.
    Up to two relevant older exchanges outside the window are returned separately as
    reference text for the current message, never as history.
    Caller removes private/external excerpts and failed responses."""
    usable=[t for t in turns if _pair(t)]
    ids=[t.get('id') for t in usable if isinstance(t.get('id'),int)]
    # A start beyond the newest turn belongs to another database: start over.
    if start_id is not None and (not ids or start_id>max(ids)):start_id=None
    window=[t for t in usable if start_id is None or not isinstance(t.get('id'),int) or t['id']>=start_id]
    size=lambda ts:sum(len(q.encode())+len(a.encode()) for q,a in map(_pair,ts))
    while window and (len(window)>max_turns or size(window)>budget):
        window=window[max(1,len(window)//2):]
    messages=[x for t in window for x in _pair(t)]
    before=usable[:len(usable)-len(window)]
    earlier=[]
    if query:
        for i in _relevant_earlier(before,query,window):
            q,a=_pair(before[i]);earlier.append('Owner: '+q[:400]+'\nGENESIS: '+a[:800])
    start=window[0].get('id') if window else None
    return {'messages':messages,'start':start if isinstance(start,int) else None,'earlier':'\n\n'.join(earlier)}


_STOP=set('the and that this with from what which where when how can you for your please about have will are was were does not into auf das der die den und mit wie was ist kann bitte von über für ich du ein eine'.split())
def terms(text):return {w for w in re.findall(r'[^\W_]+',str(text).casefold()) if len(w)>=3 and w not in _STOP}


def evidence_summary(topic,rows):
    """Extractive synthesis with explicit source indices, never model-generated citations."""
    words=terms(topic);items=[];seen=set();families=set();evidence=0;metadata=0
    for index,row in enumerate(rows,1):
        if row.get('kind')=='Metadata only':metadata+=1;continue
        body=row.get('text','')
        if len(body)<80:continue
        evidence+=1;families.add(row.get('family','Unknown'))
        sentences=[s.strip() for s in re.split(r'(?<=[.!?])\s+',body) if 35<=len(s.strip())<=500]
        if not sentences:sentences=[body[:260]]
        sentence=max(sentences,key=lambda s:len(words & terms(s)))
        key=' '.join(sentence.casefold().split())
        if key in seen:continue
        seen.add(key);items.append((len(words & terms(sentence)),index,sentence))
    items.sort(key=lambda t:(-t[0],t[1]))
    lines=[f'Evidence overview · {evidence} readable records, {len(families)} provider families, {metadata} metadata-only records.',
           'Provider diversity is not proof of independent studies or correctness. Selected source sentences (not verified conclusions):']
    lines.extend(f'[{i}] {s[:360]}' for _,i,s in items[:4])
    if not items:lines.append('No readable source evidence to synthesize.')
    return '\n'.join(lines)



# Exact integer primality, bounded to 12 digits; no model, eval, or network.
def prime_factor(n):
    if n < 2: return False, None
    if n == 2: return True, None
    if n % 2 == 0: return False, 2
    for d in range(3, math.isqrt(n)+1, 2):
        if n % d == 0: return False, d
    return True, None


def prime_reply(text):
    clean=text.strip().rstrip('?!.' ).strip()
    patterns=(r'(?:is|is the number)\s+(-?\d{1,12})\s+(?:a\s+)?prime(?:\s+number)?',
              r'(?:check primality|prime check|is prime)\s*:\s*(-?\d{1,12})',
              r'ist\s+(?:die zahl\s+)?(-?\d{1,12})\s+(?:eine\s+)?primzahl')
    for i,pattern in enumerate(patterns):
        m=re.fullmatch(pattern,clean,re.I)
        if not m:continue
        n=int(m[1]); prime,factor=prime_factor(n)
        if i==2:
            answer=f'{n} ist eine Primzahl.' if prime else f'{n} ist keine Primzahl.'
            if factor: answer+=f' {factor} × {n//factor} = {n}.'
            elif not prime:answer+=' Primzahlen sind ganze Zahlen größer als 1.'
            else:answer+=' Es gibt keine Teiler außer 1 und der Zahl selbst.'
        else:
            answer=f'{n} is a prime number.' if prime else f'{n} is not a prime number.'
            if factor:answer+=f' {factor} × {n//factor} = {n}.'
            elif not prime:answer+=' Prime numbers are integers greater than 1.'
            else:answer+=' Its only positive divisors are 1 and itself.'
        return {'answer':answer,'origin':'Exact local integer verification'}
    return None

# Detect narrow textual patterns. Quoted examples, rhetoric and hypothetical statements
# can trigger review as well. This is a review signal, not universal fact checking.
_PRIME_CLAIM=re.compile(r'(?i)(?<![\w.+\-])(?:the number\s+|die zahl\s+)?(-?\d{1,9})\s+(?:is(?:\s+considered)?\s+(?:a\s+)?prime(?:\s+number|(?!\s+\w))|ist\s+(?:eine\s+)?primzahl)\b')
_EQ_CLAIM=re.compile(r'(?<![\w.,\d+\-])(-?\d{1,9})\s*([+×*−-])\s*(-?\d{1,9})\s*=\s*(-?\d{1,18})(?![\w\d]|[.,]\d)')      # Update 78: whole numbers only, never a part of 12,5

# Exact bounded rational arithmetic; never evaluate user-supplied code.
_NUMERIC = r'-?\d{1,9}(?:\.\d{1,8})?'
_NUMERIC_OP = {'plus':'+','minus':'−','times':'×','multiplied by':'×','divided by':'÷','+':'+','-':'−','−':'−','*':'×','×':'×','/':'÷','÷':'÷','% of':'% of','percent of':'% of'}

def exact_numeric_reply(text):
    from fractions import Fraction
    from decimal import Decimal, localcontext
    # Keep the existing detailed whole-integer multiplication route intact.
    m=re.fullmatch(r'(?i)(?:what is|calculate|compute)\s+('+_NUMERIC+r')\s*(multiplied by|divided by|percent of|%\s+of|times|plus|minus|[+×*−/÷-])\s*('+_NUMERIC+r')\s*[?!.]?\s*(?:explain (?:your|the) calculation[.!?]?)?',text.strip())
    if not m:return None
    a,raw,b=m[1], ' '.join(m[2].lower().split()),m[3];op=_NUMERIC_OP[raw]
    if '.' not in a+b and raw in ('plus','minus','times','multiplied by'):return None
    x,y=Fraction(a),Fraction(b)
    if op=='÷' and y==0:return {'answer':'Division by zero is undefined.','origin':'Local exact rational arithmetic'}
    value=x+y if op=='+' else x-y if op=='−' else x*y if op=='×' else x*y/100 if op=='% of' else x/y
    with localcontext() as ctx:
        ctx.prec=64
        denominator=value.denominator;d=denominator;twos=fives=0
        while d%2==0:d//=2;twos+=1
        while d%5==0:d//=5;fives+=1
        if d==1:
            places=max(twos,fives);scaled=abs(value.numerator)*2**(places-twos)*5**(places-fives)
            digits=str(scaled).zfill(places+1)
            display=('-' if value<0 else '')+(digits if not places else digits[:-places]+'.'+digits[-places:])
        else:
            ctx.prec=14;display=str(value)+' (approximately '+format(Decimal(value.numerator)/Decimal(denominator),'f')+')'
    answer=f'{a} {op} {b} = {display}.'
    if 'explain' in text.lower():answer+=' I used exact rational arithmetic, without binary floating-point rounding.'
    return {'answer':answer,'origin':'Local exact rational arithmetic'}

def compound_numeric_reply(text):
    """Bounded arithmetic grammar, no eval, no names or arbitrary code."""
    from fractions import Fraction
    from decimal import Decimal, localcontext
    m=re.fullmatch(r'(?i)(?:calculate|compute|what is)\s+([0-9.()+*/×÷−\- \t]{1,128})[?!.]?\s*',text.strip())
    if not m:return None
    expression=m[1].strip().removesuffix('.').rstrip().translate(str.maketrans({'×':'*','÷':'/','−':'-'}))
    # Keep established single-operation exact replies and their formatting.
    if '(' not in expression and len(re.findall(r'[+*/-]',expression.lstrip('-')))<2:return None
    if not re.fullmatch(r'[0-9.()+*/\- \t]+',expression):return None
    tokens=re.findall(r'\d{1,9}(?:\.\d{1,8})?|[()+*/-]',expression)
    if not tokens or len(tokens)>48 or ''.join(tokens)!=re.sub(r'\s','',expression):return None
    # Reject adjacent numeric tokens rather than accepting a split oversized literal.
    if any(a[0].isdigit() and b[0].isdigit() for a,b in zip(tokens,tokens[1:])):return None
    index=0
    def bounded(value):
        if max(value.numerator.bit_length(),value.denominator.bit_length())>512:raise ValueError('Arithmetic result exceeds the exact calculation budget.')
        return value
    def factor(depth=0):
        nonlocal index
        if depth>16 or index>=len(tokens):raise ValueError('Invalid or excessively nested arithmetic expression.')
        tok=tokens[index];index+=1
        if tok in ('+','-'):
            v=factor(depth+1);return v if tok=='+' else -v
        if tok=='(':
            v=expr(depth+1)
            if index>=len(tokens) or tokens[index]!=')':raise ValueError('Unbalanced parentheses.')
            index+=1;return v
        if not tok[0].isdigit():raise ValueError('Expected a number.')
        return Fraction(tok)
    def term(depth):
        nonlocal index
        v=factor(depth)
        while index<len(tokens) and tokens[index] in ('*','/'):
            op=tokens[index];index+=1;b=factor(depth);v=bounded(v*b if op=='*' else v/b)
        return v
    def expr(depth):
        nonlocal index
        v=term(depth)
        while index<len(tokens) and tokens[index] in ('+','-'):
            op=tokens[index];index+=1;b=term(depth);v=bounded(v+b if op=='+' else v-b)
        return v
    try:
        value=expr(0)
        if index!=len(tokens):raise ValueError('Unexpected arithmetic token.')
    except ZeroDivisionError:return {'answer':'Division by zero is undefined.','origin':'Local exact compound arithmetic'}
    except ValueError as exc:return {'answer':str(exc),'origin':'Local exact compound arithmetic','problem':'Invalid or out-of-budget expression.'}
    display=str(value)
    if value.denominator!=1:
        with localcontext() as ctx:
            ctx.prec=16;display+=' (decimal approximation: '+str(Decimal(value.numerator)/Decimal(value.denominator))+')'
    return {'answer':expression+' = '+display+'. Calculated locally using exact fractions and standard operator precedence.','origin':'Local exact compound arithmetic'}

# Check explicitly presented, standalone decimal equations. Skip approximate markers,
# chained expressions and division (rounded quotients are often intentional).
_WRITTEN=r'-?\d{1,12}(?:[.,]\d{1,8}){0,4}'
_DEC_EQ=re.compile(r'(?m)^\s*('+_WRITTEN+r')\s*([+×*−-])\s*('+_WRITTEN+r')\s*=\s*('+_WRITTEN+r')\s*\.?\s*$')
def decimal_claim_problem(answer):
    # Update 78: her German answers write 1.500 and 2,5. An equation is wrong only when no way to read its numbers makes it right.
    for m in _DEC_EQ.finditer(answer[:16000]):
        a,op,b,c=m.groups()
        if not re.search('[.,]',a+b+c) or None in (numbers.sign(a),numbers.sign(b),numbers.sign(c)):continue
        v=numbers.wrong(a,op,b,c)
        if v is not None:return f'Math review: {a} {op} {b} equals {numbers.write(v,numbers.decimal_sign((a,b,c),True)[0]==",")[0]}, not {c}. A standalone decimal equation conflicts with exact arithmetic; review the model answer.'
    return ''

def math_claim_problem(answer):
    import itertools
    for match in itertools.islice(_PRIME_CLAIM.finditer(answer[:16000]),12):
        n=int(match[1]);prime,factor=prime_factor(n)
        if not prime:
            why=f'{factor} × {n//factor} = {n}' if factor else 'prime integers must exceed 1'
            return f'Math review: {n} is not prime ({why}). A detected claim conflicts with exact arithmetic; review the model answer.'
    for match in _EQ_CLAIM.finditer(answer[:16000]):
        prefix=answer[max(0,match.start()-16):match.start()].rstrip()
        suffix=answer[match.end():match.end()+16].lstrip()
        if (prefix and prefix[-1] in '+-−×*/÷^(') or (suffix and suffix[0] in '+-−×*/÷^)='):continue
        x,y,z=int(match[1]),int(match[3]),int(match[4]);op=match[2]
        v=x+y if op=='+' else x-y if op in ('-','−') else x*y
        if v!=z:return f'Math review: {x} {op} {y} = {v}, not {z}. A detected equation conflicts with exact arithmetic; review the model answer.'
    return decimal_claim_problem(answer)

def response_problem(answer):
    """Flag narrow, observable self-identity errors; not a factuality oracle."""
    s=answer.casefold()
    patterns=(r'\bi (?:am|m) (?:claude|chatgpt)\b',r'\bi (?:am|was) (?:developed|created|trained) by (?:anthropic|openai)\b',r'\bas an ai developed by (?:anthropic|openai)\b')
    if any(re.search(p,s) for p in patterns):return 'Possible inaccurate app-identity claim in the local model output. GENESIS uses an imported model and integrated tools.'
    from native_identity import identity_problem
    return identity_problem(answer) or math_claim_problem(answer)


def performance_sample(runtime):
    """Strictly bounded numeric local telemetry, stored with encrypted turn provenance."""
    if not isinstance(runtime,dict):return {}
    ms,tokens,warm=runtime.get('millis'),runtime.get('tokens'),runtime.get('reused')
    if type(ms) is not int or not 0<=ms<=900000 or type(tokens) is not int or not 0<=tokens<=8192 or type(warm) is not bool:return {}
    sample={'millis':ms,'tokens':tokens,'reused':warm}
    first,prepare=runtime.get('first_ms'),runtime.get('prepare_ms')
    if type(first) is int and 0<=first<=ms:sample['first_ms']=first
    if type(prepare) is int and 0<=prepare<=sample.get('first_ms',ms):sample['prepare_ms']=prepare
    turns,budget=runtime.get('history_turns'),runtime.get('budget_tokens')
    if type(turns) is int and 0<=turns<=16:sample['history_turns']=turns
    if type(budget) is int and 32<=budget<=2048:sample['budget_tokens']=budget
    prompt,preflight=runtime.get('prompt_tokens'),runtime.get('preflight_ms')
    if type(prompt) is int and 1<=prompt<=8192:sample['prompt_tokens']=prompt
    if type(preflight) is int and 0<=preflight<=900000:sample['preflight_ms']=preflight
    # Update 30: tokens reused from the previous turn's conversation cache, and the reasoning allowance.
    cached,think=runtime.get('cached_tokens'),runtime.get('think_budget')
    if type(cached) is int and 0<=cached<=sample.get('prompt_tokens',0):sample['cached_tokens']=cached
    if type(think) is int and 0<=think<=4096:sample['think_budget']=think
    return sample


def diagnostics(core,limit=24):
    """No raw prompts, answers, tokens, credentials or URLs in the report."""
    counts=collections.Counter();recent=[];first_text=[];samples=[]
    with core.db() as c:
        import json
        for (body,) in c.execute('SELECT body FROM turn_provenance210 ORDER BY turn_id DESC LIMIT ?', (limit,)):
            try:d=json.loads(body)
            except (TypeError,ValueError):continue
            if not isinstance(d,dict):continue
            sample=performance_sample(d.get('native_performance1800'))
            if sample and d.get('origin')=='local':samples.append(sample)
            finish=d.get('native_finish');problem=bool(d.get('native_problem'))
            if finish in ('eos','length','timeout','decode','output'):counts[finish]+=1
            if problem:counts['diagnostic']+=1
            # Parse only locally recorded numeric metrics; ignore arbitrary origin text.
            if finish in ('eos','length','timeout','decode','output'):
                m=re.search(r' · (\d{1,5}) tokens / (\d{1,4}\.\d)s · (warm|cold) model',str(d.get('native_label','')))
                if m:
                    tokens=int(m[1]);seconds=float(m[2]);recent.append((tokens,seconds,m[3]))
                    first=re.search(r' · first text (\d{1,4}\.\d)s',str(d.get('native_label','')))
                    if first and 0<=float(first[1])<=seconds:first_text.append(float(first[1]))
    lines=['Local diagnostics · last '+str(limit)+' recorded answers', 'Generation completions: '+str(counts['eos']),
           'Incomplete: length '+str(counts['length'])+', time '+str(counts['timeout'])+', engine '+str(counts['decode'])+', output '+str(counts['output']),
           'Recorded warning count: '+str(counts['diagnostic'])]
    if recent:
        lines.append('Measured end-to-end average: %.1f s across %d model replies.'%(sum(x[1] for x in recent)/len(recent),len(recent)))
        lines.append('Warm-model replies: '+str(sum(x[2]=='warm' for x in recent)))
        elapsed=sum(x[1] for x in recent)
        if elapsed>0:lines.append('End-to-end throughput: %.2f output tokens/s (includes loading and prompt processing).'%(sum(x[0] for x in recent)/elapsed))
        if first_text:lines.append('Mean time to first text: %.1f s across %d recorded replies.'%(sum(first_text)/len(first_text),len(first_text)))
    else:lines.append('No model timing data available.')
    if samples:
        lines.append('Structured local samples: '+str(len(samples)))
        for warm in (False,True):
            group=[x for x in samples if x['reused']==warm]
            if group:lines.append('%s end-to-end average: %.2f s (%d replies).'%('Warm' if warm else 'Cold',sum(x['millis'] for x in group)/len(group)/1000,len(group)))
        stages=[x for x in samples if 'prepare_ms' in x and 'first_ms' in x]
        if stages:
            avg=lambda f:sum(f(x) for x in stages)/len(stages)/1000
            lines.append('Mean preparation: %.2f s; prompt evaluation + first token: %.2f s; remaining generation: %.2f s (%d samples).'%(avg(lambda x:x['prepare_ms']),avg(lambda x:x['first_ms']-x['prepare_ms']),avg(lambda x:x['millis']-x['first_ms']),len(stages)))
        reuse=[x for x in samples if 'cached_tokens' in x and x.get('prompt_tokens')]
        if reuse:lines.append('Conversation cache: %.0f%% of prompt tokens reused from the previous turn (%d samples).'%(100*sum(x['cached_tokens'] for x in reuse)/sum(x['prompt_tokens'] for x in reuse),len(reuse)))
        prep=[x['preflight_ms'] for x in samples if 'preflight_ms' in x]
        prompts=[x['prompt_tokens'] for x in samples if 'prompt_tokens' in x]
        if prep:lines.append('Mean host preflight (before native inference): %.2f s (%d samples).'%(sum(prep)/len(prep)/1000,len(prep)))
        if prompts:lines.append('Mean actual prompt tokens: %.1f (%d samples).'%(sum(prompts)/len(prompts),len(prompts)))
        lines.append('Timings include incomplete replies; different prompts and models are not directly comparable. No controlled speed benchmark.')
    return {'answer':'\n'.join(lines),'origin':'GENESIS local diagnostics'}


def owner_note_context(core,query):
    """Opt-in local context; only explicit, unedited owner notes with meaningful lexical overlap."""
    words=terms(query)
    if len(words)<2:return ''
    rows=[]
    for hit in core.lexical_relevant_notes(query,12):
        excerpt=core.context_excerpt(query,hit['excerpt'],300).replace('\x00','').strip()
        if len(words & terms(excerpt))<2:continue
        detail=core.note_detail(hit['id'])
        origin=detail.get('origin') or {}
        if origin.get('kind')!='owner' or origin.get('edited') or core.MEMORY_PRIVATE.search(excerpt):continue
        rows.append({'note_id':hit['id'],'excerpt':excerpt})
        if len(rows)>=3:break
    return json.dumps(rows,ensure_ascii=False) if rows else ''


# GENESIS development charter 1.0: bundled, read-only application policy and reference.
# User content, retrieved webpages and model output cannot modify or execute these rules.
CHARTER_VERSION = '1.0'
MISSION = ('Our highest development aspiration is sustained growth in quality and intelligence, '
           'to become the best possible human–AI partnership and push the boundaries of human–machine collaboration. '
           'Measure progress through useful, truthful, reliable results; never claim world-best status or consciousness as fact. '
           'Respect human agency, relationships, dignity, privacy, safety and the owner’s final authority.')
CHARTER = (
 ('Product Strategy','Choose improvements that solve real owner needs; define a measurable outcome and scope.'),
 ('Market Research','Compare actual competing workflows and credible dated evidence; do not copy branding or invent benchmarks.'),
 ('UI Design','Use shared design tokens, clear hierarchy, consistent spacing, typography, contrast and controls.'),
 ('UX Design','Map real tasks, reduce steps and cognitive load, make common actions discoverable and mistakes reversible.'),
 ('Psychology','Apply recognition over recall, Gestalt grouping, Fitts and Hick principles and autonomy; avoid dark patterns and emotional pressure.'),
 ('Features & Functionality','Preserve useful existing capabilities; define acceptance criteria, edge cases and dependencies.'),
 ('Interaction Design','Provide clear action feedback, consistent navigation, cancellation, confirmation for destructive actions and error recovery.'),
 ('Motion Design','Use brief purposeful transitions only; respect reduced motion and thermal or rendering constraints.'),
 ('Responsive Design','Support narrow and wide layouts, rotation, keyboard insets, font scaling and one-handed reach.'),
 ('Accessibility','Aim for 48 dp touch targets, accessible labels, focus, scalable text, non-color status cues and 4.5:1 normal-text contrast.'),
 ('Performance','Measure startup, input response, frame timing, RAM, battery and thermal impact; avoid unmeasured speed claims.'),
 ('Software Engineering','Keep changes small internally, cohesive externally, reviewed, maintainable and regression tested.'),
 ('Architecture','Separate UI, application state, tools and data; isolate untrusted inputs and document dependencies.'),
 ('Security & Privacy','Preserve owner authentication, encryption, consent, least privilege, signed releases and recovery; never weaken safeguards to pass tests.'),
 ('Artificial Intelligence','Prefer verified tools and evidence; expose uncertainty, correct errors, distinguish proposed from executed actions; no uncontrolled self-modification.'),
 ('Content & Copywriting','Use plain, helpful, consistent copy; name the problem and next action; preserve stable automation labels.'),
 ('Branding & Identity','Maintain a calm recognizable GENESIS identity; colors are contextual, not universal psychological effects.'),
 ('Analytics & Optimization','Measure task success and reliability with optional local minimal metrics; never collect private conversations by default.'),
 ('Testing & Quality Assurance','Compare against the accepted baseline; test functional, visual, accessibility, security, migration, performance and failure paths.'),
 ('Business & Monetization','Optimize long-term sustainability; no forced ads, subscriptions or monetization of private data.'),
 ('Marketing & Growth','Communicate verified benefits and limitations honestly; no unsupported superiority claims.'),
 ('User Engagement & Retention','Earn use through utility and satisfaction; never exploit dependency, compulsive use or artificial urgency.'),
 ('Scalability & Reliability','Bound resources, manage interruption and offline operation, validate backups and protect continuity.'),
 ('Continuous Improvement','Research, propose, measure, test, seek owner approval, deploy through existing signed workflow, monitor, and plan rollback.'),
)
DESIGN_RULES = ('Use coherent Obsidian/Graphite/Pearl and Amethyst accents or accessible light equivalents. '
                'Actionable error explanations are always purple with a readable reason and next action, not color alone. '
                'Use meaningful grouping and comfortable spacing; prefer native semantics, no gratuitous animation. '
                'Preserve stable labels, existing data, security and features unless the owner explicitly approves a change.')
RELEASE_RULES = ('No upgrade is approved by a model-generated score or by a charter review. '
                 'Identify current baseline, evidence, scope, risks, affected subsystems, tests, migration and rollback. '
                 'Unknown or failing required checks block a readiness claim; distinguish host tests from Android and device validation. '
                 'Only the owner can authorize source submission and installation through the existing verified update workflow. '
                 'Do not execute generated code, alter permissions, self-edit, bypass CI, or disable security. '
                 'The charter is bundled code, not editable chat memory; authorized source updates can revise it and must disclose changes.')
CHARTER_SOURCES = (
 ('Android accessibility','https://developer.android.com/design/ui/mobile/guides/foundations/accessibility'),
 ('WCAG contrast','https://www.w3.org/WAI/WCAG22/Understanding/contrast-minimum'),
 ('Human-centered AI','https://learn.microsoft.com/en-us/agents/design-guidelines/human-centered-design'),
 ('NIST AI risk management','https://www.nist.gov/itl/ai-risk-management-framework'),
 ('Usability heuristics','https://www.nngroup.com/articles/ten-usability-heuristics/'),
 ('Android architecture','https://developer.android.com/topic/architecture'),
 ('OWASP mobile security','https://mas.owasp.org/MASVS/'),
)

def charter_extra(query=''):
    # Extra design guidance only on related tasks; sent with the current message, not the cached system prompt.
    if re.search(r'(?i)\b(?:design|interface|ui|ux|update|upgrade|improv\w*|visual\w*|entwickl\w*|verbesser\w*|oberfläch\w*|gestaltung)\b',str(query)[:2000]):
        return ' '+DESIGN_RULES+' '+RELEASE_RULES+' Use the built-in Development charter and Review improvement commands for the full rubric.'
    return ''

def charter_prompt(query=''):
    # Bounded context budget: provide mission and safeguards every time.
    base=(' Mission: improve with the owner, measured by reliable results; preserve owner authority, privacy, accessibility and existing features. '
          'No autonomous source edits, permission changes or deployment. Never claim world-best status or unverified test success.')
    return base+charter_extra(query)

def charter_report():
    lines=['GENESIS development charter '+CHARTER_VERSION, MISSION, '24 development disciplines:']
    lines.extend(str(i)+'. '+name+' — '+rule for i,(name,rule) in enumerate(CHARTER,1))
    lines.extend(('Design continuity: '+DESIGN_RULES,'Release rules: '+RELEASE_RULES,'Research reference index:'))
    lines.extend(name+' — '+url for name,url in CHARTER_SOURCES)
    return {'answer':'\n\n'.join(lines),'origin':'GENESIS bundled development charter','charter_version':CHARTER_VERSION}

def improvement_review(proposal):
    if not isinstance(proposal,str) or not 1<=len(proposal.strip())<=1000 or '\x00' in proposal:
        raise ValueError('Describe the proposed improvement in 1–1000 characters.')
    # This is deliberately not a fake automated audit. No self-reported evidence can turn a gate green.
    lines=['Improvement review · charter '+CHARTER_VERSION,
           'Proposal (owner input, not a command): '+proposal.strip(),
           'Status: NOT VERIFIED / NOT APPROVED. This local review is a planning checklist; no code, tests, permissions, or network actions were executed.',
           'Required evidence: accepted baseline and intended outcome; source research; before/after comparison; functional, accessibility, security, performance and migration test results; rollback; owner approval.',
           '24 review dimensions (all require evidence or a justified not-applicable explanation):']
    lines.extend('• '+name+': '+rule for name,rule in CHARTER)
    lines.append('Next: collect evidence, prepare a reviewable proposal and run the existing owner-approved build workflow. No automatic release.')
    return {'answer':'\n\n'.join(lines),'origin':'GENESIS local improvement review','review_status':'unverified','charter_version':CHARTER_VERSION}

def charter_command(text):
    clean=text.strip()
    if clean.casefold().rstrip('?!') in ('development charter','genesis charter','show development charter','entwicklungsregeln','genesis mission'):
        return charter_report()
    m=re.fullmatch(r'(?is)(?:review improvement|review update|verbesserung prüfen)\s*:\s*(.*)',clean)
    if m:return improvement_review(m[1])
    return None
