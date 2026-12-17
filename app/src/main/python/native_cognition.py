"""Owner-directed cognitive workspace. Encrypted local records; no network or model calls.
Research, remote development and installation still use their separate approval boundaries.
"""
import json, re, collections, hashlib
import native_evolution as evolution

MAX_GOALS=120
MAX_EVIDENCE=24
MAX_TOPICS=16
ORIGIN='GENESIS cognitive workspace'
STEPS=('Clarify objective and acceptance criteria','Review existing knowledge and identify gaps','Research missing evidence if authorized','Evaluate findings and complete the task','Verify outcome and record lessons')
SECRET=re.compile(r'(?i)\b(?:gsk_|ghp_|github_pat_|sk-)[A-Za-z0-9_-]{10,}')

def safe_text(core,text,limit=500):
    value=text.strip()
    if not 2<=len(value)<=limit or core.MEMORY_PRIVATE.search(value) or SECRET.search(value):
        raise ValueError('Enter a non-secret objective or evidence description within the length limit.')
    return value

def result(text,problem=''):
    return {'answer':text[:10000],'origin':ORIGIN,'problem':problem}

def get(core,ident):
    with core.db() as c:
        row=c.execute('SELECT body FROM native_cognitive900 WHERE id=?',(ident,)).fetchone()
    if not row:raise ValueError('Objective not found.')
    obj=json.loads(row[0]);validate(obj);return obj

def validate(obj):
    if not isinstance(obj,dict) or obj.get('version')!=1 or obj.get('kind') not in ('learning','project') or not isinstance(obj.get('title'),str) or not 2<=len(obj['title'])<=500 or type(obj.get('priority')) is not int or not 1<=obj['priority']<=3:raise ValueError('Invalid saved objective.')
    if type(obj.get('paused',False)) is not bool:raise ValueError('Invalid objective pause state.')
    blocker=obj.get('blocker','')
    if not isinstance(blocker,str) or len(blocker)>500:raise ValueError('Invalid objective blocker.')
    refs=obj.get('evidence',[])
    if not isinstance(refs,list) or len(refs)>MAX_EVIDENCE:raise ValueError('Invalid objective evidence.')
    seen=set()
    for ref in refs:
        if not isinstance(ref,dict) or type(ref.get('note')) is not int or ref['note']<=0 or ref['note'] in seen or not isinstance(ref.get('revision'),str) or not re.fullmatch(r'[a-f0-9]{64}',ref['revision']):raise ValueError('Invalid evidence reference.')
        assessment=ref.get('assessment','')
        if assessment not in ('','supported','uncertain','disputed'):raise ValueError('Invalid evidence assessment.')
        seen.add(ref['note'])
    topics=obj.get('topics',[])
    if not isinstance(topics,list) or len(topics)>MAX_TOPICS:raise ValueError('Invalid learning agenda.')
    seen_topics=set()
    for t in topics:
        if not isinstance(t,dict) or not isinstance(t.get('topic'),str) or not 2<=len(t['topic'])<=180 or t['topic'].casefold() in seen_topics or type(t.get('note',0)) is not int or t.get('note',0)<0:raise ValueError('Invalid learning topic.')
        seen_topics.add(t['topic'].casefold())
    improvement=obj.get('improvement')
    if improvement is not None:
        if obj['kind']!='project' or not isinstance(improvement,dict) or improvement.get('signal') not in IMPROVEMENT_FIXES or type(improvement.get('boundary')) is not int or improvement['boundary']<0 or not isinstance(improvement.get('anchor'),str) or not re.fullmatch(r'[a-f0-9]{64}',improvement['anchor']) or type(improvement.get('sample')) is not int or not 1<=improvement['sample']<=200 or type(improvement.get('count')) is not int or not 1<=improvement['count']<=improvement['sample']:raise ValueError('Invalid improvement baseline.')
    entries=obj.get('progress')
    if not isinstance(entries,list) or len(entries)>len(STEPS) or any(not isinstance(x,str) or not 2<=len(x)<=500 for x in entries):raise ValueError('Invalid objective progress.')

def create(core,title,kind,topics=None,improvement=None):
    title=safe_text(core,title);obj={'version':1,'kind':kind,'title':title,'priority':2,'progress':[]}
    if improvement is not None:obj['improvement']=improvement
    if topics is not None:obj['topics']=[{'topic':public_topic(core,t),'note':0} for t in topics]
    validate(obj)
    with core.db() as c:
        c.execute('BEGIN IMMEDIATE');rows=c.execute('SELECT id,body FROM native_cognitive900 ORDER BY id').fetchall()
        for ident,raw in rows:
            item=json.loads(raw);validate(item)
            if item['kind']==kind and item['title'].casefold()==title.casefold():
                if improvement is not None and not item.get('improvement') and len(item['progress'])<len(STEPS) and not item.get('paused') and not item.get('blocker'):
                    item['improvement']=improvement;validate(item)
                    c.execute('UPDATE native_cognitive900 SET body=? WHERE id=?',(core.seal_text(json.dumps(item,ensure_ascii=False)),ident))
                    return result(f'Objective #{ident} already exists. Measured baseline added; progress preserved. Use Review improvement {ident}.')
                return result(f'Objective #{ident} already exists. Progress and any prior baseline preserved. Use Show objective {ident}.')
        if len(rows)>=MAX_GOALS:raise ValueError('Objective limit reached. Delete a completed objective first.')
        ident=c.execute('INSERT INTO native_cognitive900(body) VALUES(?)',(core.seal_text(json.dumps(obj,ensure_ascii=False)),)).lastrowid
    return show(core,ident)

def show(core,ident):
    obj=get(core,ident);progress=obj['progress'];lines=[f'Objective #{ident} · {obj["kind"]} · {len(progress)}/{len(STEPS)} stages recorded · priority {obj["priority"]}',obj['title']]
    if obj.get('improvement'):
        lines.append('Acceptance: '+IMPROVEMENT_FIXES[obj['improvement']['signal']][1])
        lines.append(f'Compare recorded signals: Review improvement {ident}.')
    if obj.get('paused'):lines.append('Paused by owner.')
    if obj.get('blocker'):lines.append('Blocked: '+obj['blocker'])
    lines.append(f'Linked evidence notes: {len(obj.get("evidence",[]))}/{MAX_EVIDENCE}. Use Review objective evidence {ident}.')
    if obj.get('topics'):lines.append(f'Learning agenda: {len(obj["topics"])} topics. Use Show learning agenda {ident}.')
    for i,step in enumerate(STEPS):lines.append(f'{i+1}. {step}'+ ('\nOwner-recorded evidence: '+progress[i] if i<len(progress) else '\nPending'))
    if len(progress)<len(STEPS) and not obj.get('paused') and not obj.get('blocker'):
        lines.append(f'Next: {STEPS[len(progress)]}. Record completed stage with: Complete objective stage {ident}: your evidence')
        if obj['kind']=='learning':lines.append('Use Learning plan: '+obj['title']+' for a local evidence review. Use Learn dossier: '+obj['title']+' to request public research separately.')
    elif len(progress)==len(STEPS):lines.append('All stages marked complete by the owner; external correctness is not automatically established.')
    else:lines.append('Resume or resolve the blocker before recording more progress.')
    return result('\n\n'.join(lines))

def list_goals(core,page=1):
    with core.db() as c:rows=c.execute('SELECT id,body FROM native_cognitive900 ORDER BY id').fetchall()
    records=[]
    for ident,raw in rows:
        obj=json.loads(raw);validate(obj);records.append((len(obj['progress'])==len(STEPS),obj['priority'],ident,obj))
    records.sort(key=lambda t:(t[0],bool(t[3].get('paused') or t[3].get('blocker')),t[1],t[2]));pages=max(1,(len(records)+29)//30)
    if not 1<=page<=pages:raise ValueError(f'Choose objective page 1–{pages}.')
    lines=[f'Persistent objectives · stored locally and encrypted · {len(records)} total · page {page}/{pages}']
    if page<pages:lines.append(f'Next page: Show objectives page {page+1}')
    for done,priority,ident,obj in records[(page-1)*30:page*30]:lines.append(f'#{ident} · {"Complete" if done else "Paused" if obj.get("paused") else "Blocked" if obj.get("blocker") else "Open"} · P{priority} · {len(obj["progress"])}/{len(STEPS)} · {obj["title"][:100]}')
    if not records:lines.append('None. Say "Create a learning goal: topic" or "Create an objective: goal".')
    next_item=next((x for x in records if not x[0] and not x[3].get("paused") and not x[3].get("blocker")),None)
    if next_item:lines.append(f'Next suggested objective: #{next_item[2]} · {STEPS[len(next_item[3]["progress"])]}. No external actions taken.')
    return result('\n'.join(lines))

def update(core,ident,operation,value):
    with core.db() as c:
        c.execute('BEGIN IMMEDIATE');row=c.execute('SELECT body FROM native_cognitive900 WHERE id=?',(ident,)).fetchone()
        if not row:raise ValueError('Objective not found.')
        obj=json.loads(row[0]);validate(obj)
        if operation=='delete':c.execute('DELETE FROM native_cognitive900 WHERE id=?',(ident,));return result(f'Objective #{ident} deleted. Original notes and chats unchanged.')
        if operation=='priority':obj['priority']=int(value)
        elif operation=='pause':obj['paused']=True
        elif operation=='resume':obj['paused']=False
        elif operation=='block':obj['blocker']=safe_text(core,value)
        elif operation=='unblock':obj['blocker']=''
        elif operation=='complete':
            if obj.get('paused') or obj.get('blocker'):raise ValueError('Resume the objective and resolve its blocker before recording progress.')
            value=safe_text(core,value)
            if len(obj['progress'])>=len(STEPS):raise ValueError('All stages are already recorded.')
            obj['progress'].append(value)
        validate(obj);c.execute('UPDATE native_cognitive900 SET body=? WHERE id=?',(core.seal_text(json.dumps(obj,ensure_ascii=False)),ident))
    return show(core,ident)

def link_note(core,ident,note):
    """Link an existing note without copying its body. Refuse missing/stale or private material."""
    with core.db() as c:
        c.execute('BEGIN IMMEDIATE')
        row=c.execute('SELECT body FROM native_cognitive900 WHERE id=?',(ident,)).fetchone()
        if not row:raise ValueError('Objective not found.')
        obj=json.loads(row[0]);validate(obj)
        cur=c.execute('SELECT CAST(body AS BLOB) FROM notes WHERE id=?',(note,));cur.row_factory=None;record=cur.fetchone()
        if not record:raise ValueError('Evidence note not found.')
        rev=core.note_revision(record[0]);body=core.unpack_text(record[0]);body=body.decode('utf-8') if isinstance(body,bytes) else body
        if core.MEMORY_PRIVATE.search(body) or SECRET.search(body):raise ValueError('Evidence note may contain sensitive material; not linked.')
        refs=obj.setdefault('evidence',[]);previous=next((x for x in refs if x['note']==note),None)
        if previous is not None:
            if previous['revision']==rev:return result(f'Note #{note} is already linked to objective #{ident}.')
            previous['revision']=rev # explicit relinking acknowledges a changed note
            previous.pop('assessment',None) # a different revision needs a fresh review
        else:
            if len(refs)>=MAX_EVIDENCE:raise ValueError('Objective evidence limit reached. Unlink a note first.')
            refs.append({'note':note,'revision':rev})
        validate(obj);c.execute('UPDATE native_cognitive900 SET body=? WHERE id=?',(core.seal_text(json.dumps(obj,ensure_ascii=False)),ident))
    return result(f'Linked evidence note #{note} to objective #{ident}. Source material is not independently verified. Use Review objective evidence {ident}.')

def unlink_note(core,ident,note):
    with core.db() as c:
        c.execute('BEGIN IMMEDIATE');row=c.execute('SELECT body FROM native_cognitive900 WHERE id=?',(ident,)).fetchone()
        if not row:raise ValueError('Objective not found.')
        obj=json.loads(row[0]);validate(obj);obj['evidence']=[x for x in obj.get('evidence',[]) if x['note']!=note]
        c.execute('UPDATE native_cognitive900 SET body=? WHERE id=?',(core.seal_text(json.dumps(obj,ensure_ascii=False)),ident))
    return result(f'Unlinked note #{note} from objective #{ident}. The original note remains unchanged.')

def evidence_review(core,ident,page=1):
    obj=get(core,ident);lines=[f'Objective #{ident} evidence review: '+obj['title'],'Local evidence inventory; matching references are not proof of truth.'];valid=stale=missing=0
    refs=obj.get('evidence',[]);pages=max(1,(len(refs)+11)//12)
    if not 1<=page<=pages:raise ValueError(f'Choose evidence page 1–{pages}.')
    lines.append(f'{len(refs)} total references · page {page}/{pages}. Counts below describe this page.')
    if page<pages:lines.append(f'Next page: Review objective evidence {ident} page {page+1}')
    for ref in refs[(page-1)*12:page*12]:
        note=ref['note']
        try:detail=core.note_detail(note)
        except ValueError:missing+=1;lines.append(f'Note #{note}: deleted or unavailable.');continue
        if detail['revision']!=ref['revision']:
            stale+=1;lines.append(f'Note #{note}: changed since linking. Review the current note and explicitly relink if appropriate.');continue
        text=detail['text']
        if core.MEMORY_PRIVATE.search(text) or SECRET.search(text):
            stale+=1;lines.append(f'Note #{note}: sensitive content omitted.');continue
        valid+=1;origin=detail.get('origin',{});assessment=ref.get('assessment','')
        label=('owner assessment: '+assessment+' · independently unverified') if assessment else 'unverified'
        lines.append(f'Note #{note} · {origin.get("kind","unknown")} · '+('edited · ' if origin.get('edited') else '')+label+'\n'+core.context_excerpt(obj['title'],text,350))
    lines.insert(1,f'{valid} current links; {stale} need review; {missing} missing.')
    if not valid:lines.append('No current evidence links. Use Research objective '+str(ident)+': public topic, or Link note N to objective '+str(ident)+'.')
    if stale or missing:lines.append('Resolve stale evidence before treating this objective as supported. Original notes are preserved.')
    if valid:lines.append(f'Assess evidence with: Assess note N for objective {ident}: supported, uncertain or disputed. This records your judgment, not independent fact verification.')
    return result('\n\n'.join(lines),'Some evidence needs review.' if stale or missing else '')

def assess_note(core,ident,note,assessment):
    if assessment not in ('supported','uncertain','disputed'):raise ValueError('Choose supported, uncertain or disputed.')
    with core.db() as c:
        c.execute('BEGIN IMMEDIATE');row=c.execute('SELECT body FROM native_cognitive900 WHERE id=?',(ident,)).fetchone()
        if not row:raise ValueError('Objective not found.')
        obj=json.loads(row[0]);validate(obj)
        ref=next((x for x in obj.get('evidence',[]) if x['note']==note),None)
        if ref is None:raise ValueError('Link the evidence note first.')
        cur=c.execute('SELECT CAST(body AS BLOB) FROM notes WHERE id=?',(note,));cur.row_factory=None;record=cur.fetchone()
        if not record or core.note_revision(record[0])!=ref['revision']:raise ValueError('Evidence changed or disappeared. Review and explicitly relink the current note first.')
        body=core.unpack_text(record[0]);body=body.decode('utf-8') if isinstance(body,bytes) else body
        if core.MEMORY_PRIVATE.search(body) or SECRET.search(body):raise ValueError('Sensitive evidence cannot be assessed here.')
        ref['assessment']=assessment;validate(obj)
        c.execute('UPDATE native_cognitive900 SET body=? WHERE id=?',(core.seal_text(json.dumps(obj,ensure_ascii=False)),ident))
    return result(f'Owner assessment saved: note #{note}, objective #{ident}, {assessment}. This is not independent verification. Use Review objective evidence {ident}.')

def eligible_learning(core):
    # Shared read-only queue for reports and owner-approved research routing.
    with core.db() as c:rows=c.execute('SELECT id,body FROM native_cognitive900 ORDER BY id').fetchall()
    items=[];skipped=collections.Counter();states=collections.Counter()
    for ident,raw in rows:
        obj=json.loads(raw);validate(obj)
        if len(obj['progress'])==len(STEPS):skipped['complete']+=1;continue
        if obj.get('paused') or obj.get('blocker'):skipped['paused or blocked']+=1;continue
        if core.MEMORY_PRIVATE.search(obj['title']) or SECRET.search(obj['title']):skipped['private title']+=1;continue
        topics=obj.get('topics',[])
        if not topics:skipped['no topics']+=1;continue
        unresolved=[]
        for entry in topics:
            state=agenda_state(core,obj,entry);states[state]+=1
            if state!='evidence linked (unverified)':unresolved.append(entry)
        if not unresolved:continue
        if len(obj.get('evidence',[]))>=MAX_EVIDENCE:skipped['evidence limit']+=1;continue
        items.append((obj['priority'],ident,obj,unresolved))
    items.sort(key=lambda t:(t[0],t[1]))
    return items,skipped,states

def learning_queue(core):
    items,skipped,states=eligible_learning(core)
    lines=['Learning queue · local prioritization only',f'{len(items)} ready objectives · {states["pending"]} pending topics · {states["needs review"]} stale or disputed topics.']
    if skipped:lines.append('Excluded objectives: '+', '.join(f'{k}: {v}' for k,v in sorted(skipped.items())))
    for priority,ident,obj,entries in items[:8]:
        lines.append(f'P{priority} · Objective #{ident}: {obj["title"][:100]} · {len(entries)} unresolved · Next: {entries[0]["topic"]}')
    if items:lines.append(f'Next command: Research next topic {items[0][1]}. Review and approve the exact public query before any connection.')
    else:lines.append('No eligible research tasks. Add learning topics, review evidence or resume an objective.')
    lines.append('No research, AI requests or model training performed by this report.')
    return result('\n'.join(lines))

def public_topic(core,text):
    # Same public-topic validation as the research bridge; no private data in a queued query.
    import native_research as research
    return research.query_text(core,safe_text(core,text,180))

def agenda_state(core,obj,entry):
    note=entry.get('note',0)
    if not note:return 'pending'
    ref=next((x for x in obj.get('evidence',[]) if x['note']==note),None)
    if not ref:return 'needs review'
    try:detail=core.note_detail(note)
    except ValueError:return 'needs review'
    if detail.get('revision')!=ref['revision'] or ref.get('assessment')=='disputed':return 'needs review'
    if core.MEMORY_PRIVATE.search(detail['text']) or SECRET.search(detail['text']):return 'needs review'
    return 'evidence linked (unverified)'

def agenda_add(core,ident,raw):
    parts=[public_topic(core,x.strip()) for x in raw.split(' | ')]
    if not 1<=len(parts)<=MAX_TOPICS:raise ValueError(f'Add one to {MAX_TOPICS} public topics separated by |.')
    with core.db() as c:
        c.execute('BEGIN IMMEDIATE');row=c.execute('SELECT body FROM native_cognitive900 WHERE id=?',(ident,)).fetchone()
        if not row:raise ValueError('Objective not found.')
        obj=json.loads(row[0]);validate(obj);entries=obj.setdefault('topics',[]);known={t['topic'].casefold() for t in entries}
        for part in parts:
            if part.casefold() not in known:entries.append({'topic':part,'note':0});known.add(part.casefold())
        if len(entries)>MAX_TOPICS:raise ValueError('Learning agenda limit reached. Remove an existing topic first.')
        validate(obj);c.execute('UPDATE native_cognitive900 SET body=? WHERE id=?',(core.seal_text(json.dumps(obj,ensure_ascii=False)),ident))
    return agenda_show(core,ident)

def agenda_remove(core,ident,index):
    with core.db() as c:
        c.execute('BEGIN IMMEDIATE');row=c.execute('SELECT body FROM native_cognitive900 WHERE id=?',(ident,)).fetchone()
        if not row:raise ValueError('Objective not found.')
        obj=json.loads(row[0]);validate(obj);entries=obj.get('topics',[])
        if not 1<=index<=len(entries):raise ValueError('Learning topic not found.')
        entries.pop(index-1);c.execute('UPDATE native_cognitive900 SET body=? WHERE id=?',(core.seal_text(json.dumps(obj,ensure_ascii=False)),ident))
    return agenda_show(core,ident)

def agenda_show(core,ident):
    obj=get(core,ident);entries=obj.get('topics',[]);lines=[f'Learning agenda for objective #{ident}: '+obj['title']]
    for i,entry in enumerate(entries,1):lines.append(f'{i}. {entry["topic"]} · {agenda_state(core,obj,entry)}')
    if not entries:lines.append(f'Add learning topics {ident}: public topic A | public topic B')
    if obj.get('paused') or obj.get('blocker'):lines.append('Objective paused or blocked. Resume before researching.')
    elif any(agenda_state(core,obj,t)!='evidence linked (unverified)' for t in entries):lines.append(f'Next: Research next topic {ident}. You will review the exact public query before it is sent.')
    else:lines.append('No unresolved queued topics. Review linked evidence; source retrieval is not proof of truth.')
    return result('\n'.join(lines))

def agenda_next(core,ident):
    obj=get(core,ident)
    if obj.get('paused') or obj.get('blocker'):raise ValueError('Resume or resolve this objective before starting research.')
    if len(obj['progress'])==len(STEPS):raise ValueError('This objective is complete. Create another objective to research more.')
    if len(obj.get('evidence',[]))>=MAX_EVIDENCE:raise ValueError('Unlink an evidence note before researching this objective.')
    for entry in obj.get('topics',[]):
        if agenda_state(core,obj,entry)!='evidence linked (unverified)':return ident,public_topic(core,entry['topic'])
    raise ValueError('No unresolved public learning topics. Add topics or review evidence.')

def agenda_record(core,ident,topic,note):
    # Mark only an exact owner-queued topic with an already-linked, current evidence note.
    with core.db() as c:
        c.execute('BEGIN IMMEDIATE');row=c.execute('SELECT body FROM native_cognitive900 WHERE id=?',(ident,)).fetchone()
        if not row:raise ValueError('Objective not found.')
        obj=json.loads(row[0]);validate(obj)
        entry=next((t for t in obj.get('topics',[]) if t['topic']==topic),None)
        if entry is None:return False
        if not any(r['note']==note for r in obj.get('evidence',[])):raise ValueError('Evidence note not linked.')
        entry['note']=note;validate(obj);c.execute('UPDATE native_cognitive900 SET body=? WHERE id=?',(core.seal_text(json.dumps(obj,ensure_ascii=False)),ident))
    return True

def research_request(core,text):
    if re.fullmatch(r'(?i)(?:research next(?: learning)? topic|learn the next topic|continue my learning)\??',text.strip()):
        items,_,_=eligible_learning(core)
        if not items:raise ValueError('No eligible public learning topic. Add a learning agenda or resume an objective.')
        return agenda_next(core,items[0][1])
    queued=re.fullmatch(r'(?i)research next (?:learning )?topic\s*#?([1-9]\d{0,8})',text.strip())
    if queued:return agenda_next(core,int(queued[1]))
    m=re.fullmatch(r'(?i)research objective\s*#?([1-9]\d{0,8})\s*:\s*(.{2,180})',text.strip())
    if not m:return None
    ident=int(m[1]);obj=get(core,ident)
    if obj.get('paused') or obj.get('blocker'):raise ValueError('Resume or resolve this objective before starting research.')
    if len(obj['progress'])==len(STEPS):raise ValueError('This objective is complete. Create another objective to research more.')
    if len(obj.get('evidence',[]))>=MAX_EVIDENCE:raise ValueError('Unlink an evidence note before researching this objective.')
    return ident,safe_text(core,m[2],180)

def review_failures(core):
    """Find recorded warnings across sessions; no invented diagnoses or external requests."""
    lines=['Recent response issues · up to 200 stored turns across conversations.','Only recorded metadata is inspected; no full answer is reused as an instruction.'];counts=collections.Counter();examples=[]
    with core.db() as c:
        for ident,q,raw in c.execute("SELECT h.id,h.prompt,p.body FROM history h JOIN turn_provenance210 p ON p.turn_id=h.id WHERE h.mode IN ('chat','chat_system') ORDER BY h.id DESC LIMIT 200"):
            try:meta=json.loads(raw)
            except (TypeError,ValueError):continue
            if not isinstance(meta,dict):continue
            finish=meta.get('native_finish');problem=meta.get('native_problem');categories=[]
            if finish in ('length','timeout','decode','output'):categories.append('incomplete: '+finish)
            if problem:categories.append('recorded warning')
            if not categories:continue
            counts.update(categories)
            if len(examples)<8:
                # Exclude private and credential-bearing questions even in the local report.
                excerpt='[question omitted]' if not isinstance(q,str) or core.MEMORY_PRIVATE.search(q) or SECRET.search(q) else ' '.join(q.split())[:180]
                examples.append(f'Chat #{ident} · {", ".join(categories)} · {excerpt}')
    lines.extend(f'{name}: {count}' for name,count in sorted(counts.items()))
    lines.extend(examples or ['No recorded issues found in this bounded scan. This is not a factual-accuracy test.'])
    if counts:lines.append('Suggested next step: use Cognitive review for current answers, review relevant evidence, and record a reproducible development objective for recurring failures.')
    return result('\n\n'.join(lines))

def dashboard(core,turns):
    with core.db() as c:
        rows=c.execute('SELECT id,body FROM native_cognitive900 ORDER BY id').fetchall()
        notes=c.execute('SELECT count(*) FROM notes').fetchone()[0]
    counts=collections.Counter();links=0
    for ident,raw in rows:
        obj=json.loads(raw);validate(obj);links+=len(obj.get('evidence',[]));counts['complete' if len(obj['progress'])==len(STEPS) else 'paused' if obj.get('paused') else 'blocked' if obj.get('blocker') else 'active']+=1
    header=f'Intelligence dashboard · local evidence\nNotes: {notes} · linked evidence references: {links}\nObjectives: {counts["active"]} active, {counts["blocked"]} blocked, {counts["paused"]} paused, {counts["complete"]} complete.'
    return result(header+'\n\n'+list_goals(core)['answer']+'\n\n'+audit(turns)['answer']+'\n\nNo external action or model training performed.')

def recall(core,topic):
    """Explicit local cross-chat lookup. Return only owner question excerpts and note excerpts, not old model answers."""
    topic=safe_text(core,topic,180);words=evolution.terms(topic)
    if not words:raise ValueError('Give a specific memory topic.')
    scored=[]
    with core.db() as c:
        for ident,q,created in c.execute("SELECT id,prompt,created FROM history WHERE mode IN ('chat','chat_system') ORDER BY id DESC LIMIT 200"):
            if not isinstance(q,str) or core.MEMORY_PRIVATE.search(q) or SECRET.search(q):continue
            hit=len(words&evolution.terms(q[:2000]))
            if hit:scored.append((hit,ident,q,created))
    scored.sort(key=lambda x:(-x[0],-x[1]));lines=['Local memory review: '+topic,'Owner questions from recent stored conversations (not verified claims):']
    lines.extend(f'Chat #{i} · {t}\n{core.context_excerpt(topic,q,300)}' for _,i,q,t in scored[:6])
    if not scored:lines.append('No matching owner questions in the latest 200 stored turns.')
    known=evolution.review(core,topic);lines.extend(['\nStored knowledge and possible conflicts:',known['answer']])
    return result('\n\n'.join(lines))

def audit(turns):
    eligible=[t for t in turns if isinstance(t,dict) and isinstance(t.get('answer'),str)]
    flags=collections.Counter();origins=collections.Counter()
    for t in eligible:
        if t.get('problem') or evolution.response_problem(t['answer']):flags['flagged response']+=1
        if t.get('incomplete'):flags['incomplete response']+=1
        origin=t.get('origin','');origins['online model' if origin.startswith(('Online Groq','OpenAI API')) else 'local model' if origin.startswith('Local llama.cpp') else 'tool/other']+=1
    lines=[f'Cognitive review · {len(eligible)} recent turns in this conversation.','\n'.join(f'{k}: {v}' for k,v in sorted(origins.items())) or 'No turns available.']
    lines.extend(f'{k}: {flags[k]}' for k in ('flagged response','incomplete response'))
    lines.append('Suggested next step: '+('Review flagged claims and save an owner correction. ' if flags['flagged response'] else 'No flagged claim found in this bounded scan. ')+('Review response-length or connection limits. ' if flags['incomplete response'] else '')+'Check evidence for important facts. These metrics do not measure general intelligence.')
    return result('\n\n'.join(lines))

def objective_brief(core,ident):
    """Bounded, local evidence triage. No implicit research, commits or model calls."""
    obj=get(core,ident); title=safe_text(core,obj['title']); refs=obj.get('evidence',[])
    terms=evolution.terms(title); current=[]; stale=[]; missing=[]; relevant=set()
    for ref in refs:
        note=ref['note']
        try:detail=core.note_detail(note)
        except ValueError:missing.append(note);continue
        body=detail['text']
        if detail['revision']!=ref['revision'] or ref.get('assessment')=='disputed' or core.MEMORY_PRIVATE.search(body) or SECRET.search(body):
            stale.append(note);continue
        hit=terms & evolution.terms(body[:12000]);relevant.update(hit)
        current.append((len(hit),note))
    current.sort(key=lambda t:(-t[0],t[1])); gaps=sorted(terms-relevant)[:12]
    lines=[f'Objective #{ident} · next-step brief',title,
           f'{len(current)} current evidence links; {len(stale)} need review; {len(missing)} missing.',
           'Topic coverage is lexical only, not a measure of truth or completeness.']
    if current:lines.append('Evidence review order: '+', '.join(f'#{i} ({n} matching terms)' for n,i in current))
    if stale or missing:lines.append('Resolve stale or missing notes: '+', '.join(f'#{i}' for i in stale+missing))
    if gaps:lines.append('Potential knowledge gaps (review before using): '+', '.join(gaps))
    if obj.get('paused') or obj.get('blocker'):lines.append('Objective is paused or blocked. No external action proposed until resumed.')
    elif len(obj['progress'])==len(STEPS):lines.append('All stages recorded; verify the outcome separately.')
    elif stale or missing:lines.append(f'Next: Review objective evidence {ident}')
    elif not current or gaps:
        lines.append('Next: review local knowledge. If more evidence is needed, request public research explicitly.')
        if len(title)<=180 and '://' not in title:lines.append(f'Optional command: Research objective {ident}: {title}')
    else:lines.append('Next: '+STEPS[len(obj['progress'])]+'. Record evidence after verifying it.')
    return result('\n\n'.join(lines),'Some evidence needs review.' if stale or missing else '')

def objective_queue(core):
    """Choose actionable objectives deterministically; never mark work complete automatically."""
    with core.db() as c:rows=c.execute('SELECT id,body FROM native_cognitive900 ORDER BY id').fetchall()
    active=[]; skipped=0
    for ident,raw in rows:
        obj=json.loads(raw);validate(obj)
        if obj.get('paused') or obj.get('blocker') or len(obj['progress'])==len(STEPS):skipped+=1;continue
        if core.MEMORY_PRIVATE.search(obj['title']) or SECRET.search(obj['title']):skipped+=1;continue
        active.append((obj['priority'],ident,obj))
    active.sort(key=lambda x:(x[0],x[1]));lines=['Learning and project queue · local only',f'{len(active)} actionable objectives; {skipped} paused, blocked, completed or excluded.']
    for priority,ident,obj in active[:10]:lines.append(f'#{ident} · P{priority} · {obj["title"]}\nNext: {STEPS[len(obj["progress"])]}')
    if active:lines.append(f'Use Plan next step for objective {active[0][1]} for an evidence-based brief.')
    else:lines.append('Create a learning goal or resume an existing objective.')
    return result('\n\n'.join(lines))

IMPROVEMENT_FIXES={
        'length':('Reduce incomplete answers','Reproduce a truncated reply; measure completed response rate without increasing timeout or memory usage.'),
        'timeout':('Improve response latency','Compare cold and warm generation times; reproduce a timeout and measure the correction.'),
        'decode':('Improve local inference reliability','Reproduce one recorded inference failure, identify its cause and test recovery.'),
        'output':('Improve generation completion','Reproduce an incomplete output and test correct completion handling.'),
        'identity':('Improve identity consistency','Check local, online and built-in identity responses against the bundled charter.'),
        'arithmetic':('Improve exact reasoning','Reproduce the failed mathematical claim and add an exact regression check.'),
        'other warning':('Review recorded warnings','Inspect the specific warning, verify evidence and reproduce the issue before changing software.')}

def history_anchor(c,ident):
    cursor=c.execute('SELECT CAST(prompt AS BLOB),CAST(answer AS BLOB),created FROM history WHERE id=?',(ident,));cursor.row_factory=None
    row=cursor.fetchone()
    if row is None:return None
    digest=hashlib.sha256()
    for value in row:
        value=value if isinstance(value,bytes) else str(value).encode()
        digest.update(len(value).to_bytes(8,'big'));digest.update(value)
    return digest.hexdigest()

def failure_sample(core,after=None):
    """Count only recorded chat metadata; never reuse question/answer contents as instructions."""
    counts=collections.Counter();sample=0;boundary=0
    with core.db() as c:
        boundary=c.execute('SELECT coalesce(max(id),0) FROM history').fetchone()[0]
        if after is None:
            rows=c.execute("SELECT p.body FROM turn_provenance210 p JOIN history h ON h.id=p.turn_id WHERE h.mode='chat' ORDER BY p.turn_id DESC LIMIT 200")
        else:
            rows=c.execute("SELECT p.body FROM turn_provenance210 p JOIN history h ON h.id=p.turn_id WHERE h.mode='chat' AND p.turn_id>? ORDER BY p.turn_id DESC LIMIT 200",(after,))
        for (raw,) in rows:
            try:meta=json.loads(raw)
            except (TypeError,ValueError):continue
            if not isinstance(meta,dict):continue
            # Diagnostic/tool responses are not model performance observations.
            label=str(meta.get('native_label',''))
            if label.startswith(('Local tool','Public research','Local system')):continue
            sample+=1
            finish=meta.get('native_finish');problem=meta.get('native_problem')
            if finish in ('length','timeout','decode','output'):counts[finish]+=1
            if isinstance(problem,str) and problem:
                counts['identity' if 'identity' in problem.casefold() else 'arithmetic' if problem.startswith('Math review:') else 'other warning']+=1
        anchor=history_anchor(c,boundary)
    return counts,sample,boundary,anchor

def improvement_plan(core):
    """Evidence-driven next steps based on stored runtime metadata; never auto-submit code."""
    counts,sample,_,_=failure_sample(core)
    lines=[f'My improvement plan · {sample} recorded answers inspected', 'These are proposals, not completed tasks or intelligence scores.']
    if counts:
        for key,n in sorted(counts.items(),key=lambda x:(-x[1],x[0])):
            title,acceptance=IMPROVEMENT_FIXES[key];lines.append(f'{title} · {n} recorded signal(s)\nAcceptance: {acceptance}\nSave as an objective: Create an objective: {title}')
    else:lines.append('No recorded failure signals in this sample. Next: run a local reasoning self-test and review one real task outcome before proposing code changes.')
    if counts:lines.append('To save the highest-frequency issue with a measurable baseline, say: Adopt improvement plan.')
    lines.append('I will not submit a development job, alter permissions or claim that a proposed fix works without evidence.')
    return result('\n\n'.join(lines))


def adopt_improvement(core):
    counts,sample,boundary,anchor=failure_sample(core)
    if not counts:return result('No recorded failure signals to adopt. Run Self test intelligence or work on an existing objective.')
    signal=sorted(counts,key=lambda k:(-counts[k],k))[0]
    title,criterion=IMPROVEMENT_FIXES[signal]
    # The existing create transaction deduplicates titles, preserving old baselines.
    return create(core,title,'project',improvement={'signal':signal,'boundary':boundary,'anchor':anchor,'sample':sample,'count':counts[signal]})

def review_improvement(core,ident):
    obj=get(core,ident);base=obj.get('improvement')
    if not base:raise ValueError('No measured baseline for this objective. Use Adopt improvement plan.')
    counts,n,boundary,_=failure_sample(core,base['boundary']);key=base['signal'];count=counts[key]
    with core.db() as c:anchor=history_anchor(c,base['boundary'])
    lines=[f'Improvement #{ident} · {obj["title"]}', 'Acceptance: '+IMPROVEMENT_FIXES[key][1],f'Baseline: {base["count"]}/{base["sample"]} recorded answers ({100*base["count"]/base["sample"]:.1f}%).']
    if boundary<base['boundary'] or anchor!=base['anchor']:lines.append('Original history boundary no longer matches; comparison unavailable after history reset or replacement.')
    elif n<10:lines.append(f'New sample: {count}/{n}. Collect at least 10 newer recorded answers before comparing rates.')
    else:
        before=base['count']/base['sample'];after=count/n
        lines.append(f'New sample: {count}/{n} ({100*after:.1f}%). Observed difference: {100*(after-before):+.1f} percentage points.')
    lines.append('Different tasks, model modes and missing metadata can affect these counts. This is not a controlled benchmark or proof of a fix. No stage is automatically marked complete.')
    return result('\n'.join(lines))

def evidence_health(core,ident):
    """Revision-aware evidence inventory with conservative possible-conflict signals."""
    obj=get(core,ident);counts=collections.Counter();notes=[];lines=[f'Evidence health · objective #{ident}', 'No source is independently verified by this local review.']
    for ref in obj.get('evidence',[]):
        try:detail=core.note_detail(ref['note'])
        except ValueError:counts['missing']+=1;continue
        if detail['revision']!=ref['revision']:counts['stale']+=1;continue
        text=detail['text']
        if core.MEMORY_PRIVATE.search(text) or SECRET.search(text):counts['private omitted']+=1;continue
        state=ref.get('assessment') or 'unassessed';counts[state]+=1
        if state!='disputed':notes.append({'id':ref['note'],'text':text})
    if counts:lines.append('References: '+', '.join(f'{k}: {v}' for k,v in sorted(counts.items())))
    else:lines.append('No linked evidence.')
    groups=core.labelled_values(notes)
    conflicts=0
    for label,values in groups.items():
        # Generic dossier headings cannot establish a conflict between claims.
        if label in {'topic','source','title','date','url','correction'}:continue
        ids=set().union(*(v['ids'] for v in values.values()))
        if len(values)>1 and len(ids)>1:
            lines.append('Possible conflicting labelled values in notes '+', '.join('#'+str(i) for i in sorted(ids))+'. Compare the original notes.')
            conflicts+=1
            if conflicts>=5:break
    if not conflicts:lines.append('No supported labelled-value conflict detected; this does not establish agreement or truth.')
    if counts['stale'] or counts['missing'] or counts['disputed']:lines.append('Resolve stale, missing or disputed evidence before relying on it.')
    if counts['uncertain'] or counts['unassessed']:lines.append('Review uncertain or unassessed evidence before recording conclusions.')
    return result('\n'.join(lines))

def growth_cycle(core):
    """Execute a local self-check and choose a next step from live state. No external actions."""
    test=reasoning_self_test();counts,n,_,_=failure_sample(core);items,_,_=eligible_learning(core)
    lines=['My cognitive growth cycle',test['answer']]
    if test.get('problem'):lines.append('Next: repair the failing local reasoning check before expanding capability.')
    elif counts:
        key=sorted(counts,key=lambda k:(-counts[k],k))[0]
        title=IMPROVEMENT_FIXES[key][0]
        with core.db() as c:rows=c.execute('SELECT id,body FROM native_cognitive900 ORDER BY id').fetchall()
        existing=None
        for ident,raw in rows:
            obj=json.loads(raw);validate(obj)
            if obj.get('improvement',{}).get('signal')==key and not obj.get('paused') and not obj.get('blocker') and len(obj['progress'])<len(STEPS):existing=ident;break
        if existing:lines.append(f'Observed priority: {title} ({counts[key]}/{n} recorded answers). Existing measured objective #{existing}: use Review improvement {existing} and Plan next step for objective {existing}.')
        else:lines.append(f'Observed priority: {title} ({counts[key]}/{n} recorded answers). Say Adopt improvement plan to save a measured objective.')
    elif items:
        _,ident,obj,entries=items[0]
        lines.append(f'Next learning topic: objective #{ident} · {entries[0]["topic"]}. Say Research next topic {ident}; the exact public query still requires approval.')
    else:lines.append('No measured failure or eligible research topic. Review the objective queue or create a learning goal.')
    lines.append('Local inspection and deterministic checks completed. No network request, code change or model training performed.')
    return result('\n\n'.join(lines),test.get('problem',''))

def reasoning_self_test():
    """Execute small deterministic checks on actual local reasoning helpers, not an LLM benchmark."""
    checks=[('Composite recognition',lambda: evolution.prime_factor(4)[0] is False),
            ('Prime recognition',lambda: evolution.prime_factor(97)[0] is True),
            ('False equation warning',lambda: bool(evolution.math_claim_problem('127 × 34 = 306.'))),
            ('Correct equation accepted',lambda: not evolution.math_claim_problem('127 × 34 = 4318.')),
            ('Negative prime warning',lambda: bool(evolution.math_claim_problem('-2 is a prime number.'))),
            ('Identity mismatch warning',lambda: bool(evolution.response_problem('I am ChatGPT.'))),
            ('Exact decimal multiplication',lambda: '37.5' in evolution.exact_numeric_reply('Calculate 12.5 times 3')['answer']),
            ('Exact percentage',lambda: '= 30.' in evolution.exact_numeric_reply('Calculate 12.5% of 240')['answer']),
            ('Decimal inconsistency warning',lambda: bool(evolution.decimal_claim_problem('0.1 + 0.2 = 0.4.')))]
    lines=['Local reasoning self-test · deterministic tools only'];passed=0
    for label,check in checks:
        try:ok=bool(check())
        except Exception:ok=False
        passed+=int(ok);lines.append(('PASS' if ok else 'FAIL')+' · '+label)
    lines.append(f'{passed}/{len(checks)} checks passed. This does not test the underlying model, factual research, voice or general intelligence.')
    return result('\n'.join(lines),'' if passed==len(checks) else 'Local reasoning self-test needs review.')

def knowledge_connections(core,topic):
    """Join actual objective/evidence references with the existing local knowledge graph."""
    topic=safe_text(core,topic,180);words=evolution.terms(topic)
    if not words:raise ValueError('Give a specific knowledge topic.')
    with core.db() as c:rows=c.execute('SELECT id,body FROM native_cognitive900 ORDER BY id').fetchall()
    matches=[]
    for ident,raw in rows:
        obj=json.loads(raw);validate(obj)
        title=obj['title']
        if core.MEMORY_PRIVATE.search(title) or SECRET.search(title):continue
        hit=len(words & evolution.terms(title))
        if not hit:continue
        states=collections.Counter(agenda_state(core,obj,t) for t in obj.get('topics',[]))
        matches.append((hit,ident,title,states,len(obj.get('evidence',[]))))
    matches.sort(key=lambda x:(-x[0],x[1]));lines=['Knowledge connections · '+topic,'Matching objectives (lexical relevance, not verified meaning):']
    lines.extend(f'#{ident} · {title} · {count} linked notes · {states["pending"]} pending topics · {states["needs review"]} need review' for _,ident,title,states,count in matches[:8])
    if not matches:lines.append('No matching objective titles.')
    lines.append(recall(core,topic)['answer']);lines.append('No notes changed or external query sent.')
    return result('\n\n'.join(lines))

def command(core,text,history):
    # Full anchored owner text, no model-generated actions and no inference of permission.
    raw=text.strip()
    if '\n' in raw or '\r' in raw or raw.startswith(('"',"'",'`')):return None
    if re.fullmatch(r'(?i)(?:run cognitive growth cycle|run learning cycle|review my growth)\??',raw):return growth_cycle(core)
    if re.fullmatch(r'(?i)adopt improvement plan\??',raw):return adopt_improvement(core)
    m=re.fullmatch(r'(?i)review improvement\s*#?([1-9]\d{0,8})\??',raw)
    if m:return review_improvement(core,int(m[1]))
    m=re.fullmatch(r'(?i)(?:check|review) evidence health\s*#?([1-9]\d{0,8})\??',raw)
    if m:return evidence_health(core,int(m[1]))
    if re.fullmatch(r'(?i)(?:self improvement plan|plan your own improvement|what should you improve)\??',raw):return improvement_plan(core)
    if re.fullmatch(r'(?i)(?:self test intelligence|test your reasoning|reasoning self test)\??',raw):return reasoning_self_test()
    m=re.fullmatch(r'(?i)(?:connect my knowledge about|show knowledge connections for|knowledge connections:)\s+(.{2,180})',raw)
    if m:return knowledge_connections(core,m[1].rstrip('?'))
    m=re.fullmatch(r'(?i)(?:start a learning goal about|create a learning goal about|start learning plan for)\s+(.{2,500})',raw)
    if m:
        topic=public_topic(core,m[1].rstrip('?'));topics=[topic]+[topic+' '+suffix for suffix in ('fundamentals','practical applications','limitations and evidence') if len(topic)+1+len(suffix)<=180]
        return create(core,topic,'learning',topics)
    if re.fullmatch(r'(?i)(?:learning queue|show learning queue|what should i learn next|what should we research next)\??',raw):
        research_queue=learning_queue(core);project_queue=objective_queue(core)
        return result(research_queue['answer']+'\n\n'+project_queue['answer'])
    if re.fullmatch(r'(?i)(?:show learning priorities|objective queue|show objective queue)\??',raw):return objective_queue(core)
    m=re.fullmatch(r'(?i)(?:plan next step for objective|objective brief)\s*#?([1-9]\d{0,8})\??',raw)
    if m:return objective_brief(core,int(m[1]))
    m=re.fullmatch(r'(?i)assess note\s*#?([1-9]\d{0,8})\s+for objective\s*#?([1-9]\d{0,8})\s*:\s*(supported|uncertain|disputed)',raw)
    if m:return assess_note(core,int(m[2]),int(m[1]),m[3].lower())
    m=re.fullmatch(r'(?i)add learning topics?\s*#?([1-9]\d{0,8})\s*:\s*(.{2,1600})',raw)
    if m:return agenda_add(core,int(m[1]),m[2])
    m=re.fullmatch(r'(?i)(?:show|review) learning agenda\s*#?([1-9]\d{0,8})',raw)
    if m:return agenda_show(core,int(m[1]))
    m=re.fullmatch(r'(?i)remove learning topic\s*#?([1-9]\d{0,8})\s+from objective\s*#?([1-9]\d{0,8})',raw)
    if m:return agenda_remove(core,int(m[2]),int(m[1]))
    if re.fullmatch(r'(?i)(?:review recent errors|review past errors|review response issues)\??',raw):return review_failures(core)
    if re.fullmatch(r'(?i)(?:intelligence dashboard|show intelligence dashboard|show my workspace)\??',raw):return dashboard(core,history())
    m=re.fullmatch(r'(?i)(?:review objective evidence|review evidence for objective)\s*#?([1-9]\d{0,8})(?: page ([1-9]\d{0,2}))?',raw)
    if m:return evidence_review(core,int(m[1]),int(m[2] or 1))
    m=re.fullmatch(r'(?i)(link|unlink) note\s*#?([1-9]\d{0,8})\s+(?:to|from) objective\s*#?([1-9]\d{0,8})',raw)
    if m:return (link_note if m[1].lower()=='link' else unlink_note)(core,int(m[3]),int(m[2]))
    m=re.fullmatch(r'(?i)(pause|continue|unblock) objective\s*#?([1-9]\d{0,8})',raw)
    if m:return update(core,int(m[2]),{'pause':'pause','continue':'resume','unblock':'unblock'}[m[1].lower()],'')
    m=re.fullmatch(r'(?i)block objective\s*#?([1-9]\d{0,8})\s*:\s*(.{2,500})',raw)
    if m:return update(core,int(m[1]),'block',m[2])
    m=re.fullmatch(r'(?i)(?:show (?:my )?objectives|list (?:my )?goals)(?: page ([1-9]\d{0,2}))?',raw)
    if m:return list_goals(core,int(m[1] or 1))
    if re.fullmatch(r'(?i)what should we work on next\??',raw):return list_goals(core)
    if re.fullmatch(r'(?i)(?:cognitive review|review your reasoning|identify your weaknesses)\??',raw):return audit(history())
    m=re.fullmatch(r'(?i)(?:create (?:a |an )?)?(learning goal|objective)\s*:\s*(.{2,500})',raw)
    if m:return create(core,m[2],'learning' if m[1].lower()=='learning goal' else 'project')
    m=re.fullmatch(r'(?i)(?:show objective|resume objective)\s*#?([1-9]\d{0,8})',raw)
    if m:return show(core,int(m[1]))
    m=re.fullmatch(r'(?i)complete objective stage\s*#?([1-9]\d{0,8})\s*:\s*(.{2,500})',raw)
    if m:return update(core,int(m[1]),'complete',m[2])
    m=re.fullmatch(r'(?i)set objective\s*#?([1-9]\d{0,8})\s+priority\s+([1-3])',raw)
    if m:return update(core,int(m[1]),'priority',m[2])
    m=re.fullmatch(r'(?i)delete objective\s*#?([1-9]\d{0,8})\s+confirm',raw)
    if m:return update(core,int(m[1]),'delete','')
    m=re.fullmatch(r'(?i)(?:recall what we discussed about|review my memory of|recall topic:)\s+(.{2,180})',raw)
    if m:return recall(core,m[1].rstrip('?'))
    return None
