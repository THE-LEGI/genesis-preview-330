"""Read-through unified memory; no new database, automatic learning or external transfer.
All stored text is unverified data. Automatic recall retains the existing owner-note consent.
"""
import collections
import json
import re
import native_cognition as cognition
import native_evolution as evolution
import native_maintenance as maintenance
import native_phrases as phrases
import native_search as finder

ORIGIN='GENESIS unified local memory'
GENERIC={'topic','title','source','date','url','correction','status','summary','note','author','question'}


def safe(core,text):
    return isinstance(text,str) and not core.MEMORY_PRIVATE.search(text) and not cognition.SECRET.search(text) and '\x00' not in text


def objectives(core):
    with core.db() as c:
        rows=c.execute('SELECT id,body FROM native_cognitive900 ORDER BY id DESC LIMIT ?', (cognition.MAX_GOALS,)).fetchall()
    result=[]
    for ident,raw in rows:
        obj=json.loads(raw);cognition.validate(obj);result.append((ident,obj))
    return result


def references(goals):
    out=collections.defaultdict(list)
    for ident,obj in goals:
        for ref in obj.get('evidence',[]):out[ref['note']].append((ident,ref))
    return out


def state(detail,ref):
    if detail['revision']!=ref['revision']:return 'stale'
    return ref.get('assessment') or 'unassessed'


def provenance(detail):
    origin=detail.get('origin') or {}
    kind=origin.get('kind','legacy')
    # Use fixed labels; provenance may itself contain untrusted text.
    label='owner note' if kind=='owner' else 'research evidence' if kind=='research' else 'other stored material'
    return label+(' · edited' if origin.get('edited') else '')+' · unverified'


def candidates(core,topic,limit=16,**only):
    rows=[]
    for hit in core.lexical_relevant_notes(topic,limit,**only):
        if not safe(core,hit['text']):continue
        detail=core.note_detail(hit['id'])
        if not safe(core,detail['text']) or detail['text']!=hit['text']:continue
        excerpt=core.context_excerpt(topic,hit['excerpt'],300).strip()
        if not excerpt or not safe(core,excerpt):continue
        rows.append((dict(detail,created=hit.get('created','')),excerpt))
    return rows


def semantic_candidates(core,query,hits):
    """Notes found by meaning (on-device embeddings), best first; same safety checks as keyword hits."""
    rows=[]
    for ident,_ in hits:
        try:detail=core.note_detail(ident)
        except ValueError:continue
        if not safe(core,detail['text']):continue
        excerpt=core.context_excerpt(query,detail['text'][:20000],300).strip()
        if not excerpt or not safe(core,excerpt):continue
        rows.append((detail,excerpt))
    return rows


def meaning_section(core,query,hits,limit=4):
    """Extra results for an owner's memory search, found by meaning. Data only, fixed labels."""
    rows=semantic_candidates(core,query,hits)[:limit]
    if not rows:return ''
    lines=['Related by meaning (on-device embeddings, unverified):']
    for detail,excerpt in rows:
        lines.append('• #'+str(detail['id'])+' · '+provenance(detail)+' · '+' '.join(excerpt.split())[:240])
    return '\n'.join(lines)


def conflicts(core,details):
    groups=core.labelled_values(details);out=[]
    for key,values in groups.items():
        if key in GENERIC or not safe(core,key):continue
        ids=set().union(*(v['ids'] for v in values.values()))
        if len(values)>1 and len(ids)>1:out.append((key,ids))
        if len(out)>=20:break
    return out


def owner_context(core,query,semantic=(),local=False,skip=()):
    """Up to three passages from the owner's own notes that fit the message, as JSON. Never research, screen or archive text.
    Edited owner records may warn of conflicts but cannot be injected. Notes found by meaning (semantic) need no shared words.

    local=True is the ordinary chat with the model on this phone (Update 78): words are compared by their stem ("heiße" and "heißt"),
    one uncommon word is enough ("Wo ist der Ersatzschlüssel?"), and each passage carries the day it was written.
    Without it the older, stricter rule counts: two shared words. `skip`: notes the model gets anyway."""
    words=phrases.stems(query) if local else evolution.terms(query)
    if not safe(core,query) or (len(words)<(1 if local else 2) and not semantic):return ''
    shared_words=(lambda text:words & phrases.stems(text)) if local else (lambda text:words & evolution.terms(text))
    refs=references(objectives(core));sample=[];seen_ids=set(skip);by_meaning={i for i,_ in semantic}
    finder.index(core)
    found=semantic_candidates(core,query,semantic)+candidates(core,query,24,kinds=('owner',))      # Update 78: only among the owner's notes, however many others there are
    owned=[(detail,excerpt) for detail,excerpt in found if (detail.get('origin') or {}).get('kind')=='owner']
    # An uncommon word: long enough, and in at most three of the notes that were found.
    common=collections.Counter(w for _,excerpt in owned for w in shared_words(excerpt)) if local else {}
    for detail,excerpt in owned:
        if detail['id'] in seen_ids:continue
        shared=shared_words(excerpt)
        if detail['id'] not in by_meaning and len(shared)<2 and not (local and any(len(w)>=5 and common[w]<=3 for w in shared)):continue
        seen_ids.add(detail['id']);sample.append((detail,excerpt))
    blocked=set().union(*(ids for _,ids in conflicts(core,[d for d,_ in sample])))
    eligible=[]
    for detail,excerpt in sample:
        ident=detail['id']
        if detail['origin'].get('edited') or ident in blocked or any(state(detail,ref) in ('stale','uncertain','disputed') for _,ref in refs.get(ident,[])):continue
        eligible.append((detail,excerpt,shared_words(excerpt)))
    rows=[];covered=set();seen=set()
    while eligible and len(rows)<3:
        # Preserve the strongest initial lexical hit; then favor uncovered query topics.
        index=max(range(len(eligible)),key=lambda i:(len(eligible[i][2]-covered),-i)) if rows else 0
        detail,excerpt,shared=eligible.pop(index)
        fingerprint=core.memory_text_key(excerpt).casefold()
        if fingerprint in seen:continue
        seen.add(fingerprint);covered.update(shared)
        row={'note_id':detail['id'],'excerpt':excerpt.removeprefix('Owner said: ')}
        if local and detail.get('created'):row['written']=str(detail['created'])[:10]
        rows.append(row)
    return json.dumps(rows,ensure_ascii=False) if rows else ''


def followup_query(core,query,turns):
    """Only a narrow, content-free follow-up may reuse the latest eligible local turn.
    Never consult older chats, model answers, or ambiguous topic changes.
    """
    key=' '.join(query.casefold().split()).rstrip('?!.,')
    if key not in {'tell me more','more about that','explain that further','mehr dazu','erzähl mir mehr','erkläre das genauer'} or not turns:return query
    previous=turns[-1].get('question','')
    if not safe(core,previous) or len(previous)>500 or len(evolution.terms(previous))<2:return query
    return previous


def timeline(core,topic):
    """Explicit local chronological view of matching notes and owner prompts.
    No generated answers, inferred life events, writes or automatic model context.
    """
    topic=cognition.safe_text(core,topic,180)
    words=evolution.terms(topic)
    if not words or not safe(core,topic):raise ValueError('Enter a specific non-secret topic.')
    events=[]
    for detail,excerpt in candidates(core,topic,16):
        if len(words & evolution.terms(excerpt))<min(2,len(words)):continue
        events.append((detail['created'],detail['id'],'Note',provenance(detail),excerpt))
    with core.db() as c:
        for ident,q,created in c.execute("SELECT id,prompt,created FROM history WHERE mode='chat' ORDER BY id DESC LIMIT 200"):
            if not safe(core,q) or len(words & evolution.terms(q[:2000]))<min(2,len(words)):continue
            excerpt=core.context_excerpt(topic,q,240)
            if safe(core,excerpt):events.append((created,ident,'Chat','stored owner prompt',excerpt))
    events.sort(key=lambda e:(e[0] or '',e[2],e[1]))
    lines=['Personal memory timeline · '+topic,'Chronological local records, not verified events. Note dates reflect original storage, not necessarily event or edit dates.']
    for created,ident,kind,label,excerpt in events[-12:]:
        lines.append(f'{created or "Date unavailable"} · {kind} #{ident} · {label}\n{excerpt}')
    if not events:lines.append('No matching records in the bounded local search.')
    lines.append(f'Showing {min(12,len(events))} of {len(events)} sampled matches. Stored notes and up to 200 prior chat records were searched. No model answers, network requests or memory changes.')
    return reply('\n\n'.join(lines))


def reply(text,problem=''):
    return {'answer':text[:10000],'origin':ORIGIN,'problem':problem}


def overview(core):
    with core.db() as c:
        counts=[c.execute('SELECT count(*) FROM '+table).fetchone()[0] for table in ('notes','history','knowledge_edges','native_cognitive900')]
    goals=objectives(core);refs=references(goals)
    try:maint=str(len(maintenance.ledger(core)))+' maintenance records'
    except ValueError:maint='Maintenance history needs authentication review.'
    return reply(f'Unified memory · local vault\n{counts[0]} stored notes · {counts[1]} history records · {counts[2]} saved relationships · {counts[3]} objectives · {sum(map(len,refs.values()))} objective evidence references · {maint}.\n\nSay Recall unified memory: TOPIC to review connections, or Review memory conflicts: TOPIC to review possible contradictions. Say Recall timeline: TOPIC to review dated local records, or Remember lesson: TEXT to explicitly save a lesson. Automatic local inference recall still requires the existing session opt-in; archived chats, research and development records are not automatically injected. Counts do not establish accuracy or completeness.')


def review(core,topic,conflict_only=False):
    topic=cognition.safe_text(core,topic,180)
    if not safe(core,topic) or not evolution.terms(topic):raise ValueError('Enter a specific non-secret topic.')
    words=evolution.terms(topic);goals=objectives(core);refs=references(goals)
    rows=candidates(core,topic);matches={d['id']:d for d,_ in rows}
    related=[]
    for hit in core.linked_note_context([{'id':i} for i in matches],5):
        d=core.note_detail(hit['id'])
        if safe(core,d['text']) and hit['linked_to'] in matches:related.append((hit['linked_to'],d))
    all_details=[*matches.values(),*(d for _,d in related)]
    findings=conflicts(core,all_details)
    if conflict_only:
        lines=['Possible memory conflicts · '+topic,'Different labelled values are a review signal, not proof of contradiction.']
        lines.extend(f'{key}: notes '+', '.join('#'+str(i) for i in sorted(ids)) for key,ids in findings[:10])
        if not findings:lines.append('No labelled-value conflict in the sampled notes. This does not establish accuracy.')
        lines.append('Review and edit the original notes or reassess their objective evidence. Nothing was merged, deleted or treated as verified.')
        return reply('\n\n'.join(lines))
    lines=['Unified memory · '+topic,'Local read-only review. Stored claims, owner assessments and relationships are not independent verification.']
    for d,excerpt in rows[:8]:
        label=provenance(d);links=refs.get(d['id'],[])
        suffix='; '.join(f'objective #{i}: {state(d,r)}' for i,r in links[:4])
        lines.append(f'Note #{d["id"]} · {label}'+(' · '+suffix if suffix else '')+'\n'+excerpt)
    if not rows:lines.append('No matching notes in the bounded local search.')
    for anchor,d in related:
        lines.append(f'Saved relationship: note #{anchor} ↔ #{d["id"]} · {provenance(d)}\n'+core.context_excerpt(topic,d['text'],200))
    lines.append('Related objectives:')
    ids=set(d['id'] for d in all_details);shown=0
    for ident,obj in goals:
        linked=[r for r in obj.get('evidence',[]) if r['note'] in ids]
        if not safe(core,obj['title']) or not (words&evolution.terms(obj['title']) or linked):continue
        status='complete' if len(obj['progress'])==len(cognition.STEPS) else 'paused' if obj.get('paused') else 'blocked' if obj.get('blocker') else 'active'
        states=collections.Counter(state(next(d for d in all_details if d['id']==r['note']),r) for r in linked)
        # Non-matching bodies stay unread; missing links still appear as review needs.
        with core.db() as c:
            for ref in obj.get('evidence',[]):
                if ref['note'] not in ids and not c.execute('SELECT 1 FROM notes WHERE id=?',(ref['note'],)).fetchone():states['missing']+=1
        lines.append(f'Objective #{ident} · {obj["title"]} · {status} · {len(obj["progress"])}/{len(cognition.STEPS)} stages'+(' · matching evidence: '+', '.join(f'{k} {v}' for k,v in sorted(states.items())) if states else ''))
        shown+=1
        if shown>=6:break
    if not shown:lines.append('No matching objectives.')
    # Explicit archive query: only original owner prompts, never old generated answers.
    archive=[]
    with core.db() as c:
        for ident,q,created in c.execute("SELECT id,prompt,created FROM history WHERE mode IN ('chat','chat_system') ORDER BY id DESC LIMIT 200"):
            if not safe(core,q) or re.match(r'(?i)^(?:recall unified memory|review memory conflicts|remember lesson|recall timeline)\s*:',q.strip()):continue
            hit=len(words&evolution.terms(q[:2000]))
            if hit>=min(2,len(words)):archive.append((hit,ident,q,created))
    lines.append('Matching past owner prompts (not model answers):')
    for _,ident,q,created in sorted(archive,key=lambda x:(-x[0],-x[1]))[:4]:lines.append(f'Chat #{ident} · {created}\n'+core.context_excerpt(topic,q,200))
    if not archive:lines.append('No matches in the latest 200 stored turns.')
    if findings:lines.append('Possible conflicting labelled values: '+ '; '.join(key+' in '+', '.join('#'+str(i) for i in sorted(ids)) for key,ids in findings[:5])+'. Review originals.')
    else:lines.append('No labelled-value conflict detected in these sampled notes.')
    if words & {'development','repair','maintenance','performance','reasoning','intelligence','failure','failures','timeout','errors'}:
        try:
            ledger=maintenance.ledger(core)
            if ledger:
                last=ledger[-1];lines.append(f'Latest maintenance record: {last["action"]} · {last["state"]} · {last["priority"]} · recorded {last["count"]}/{last["sample"]} response signals (if sampled).')
            else:lines.append('No saved maintenance records.')
        except ValueError:lines.append('Maintenance history unavailable; authentication review needed.')
    lines.append('Bounded read-through search; no new fact, note, connection, network request or model training performed.')
    return reply('\n\n'.join(lines))


def command(core,text):
    if not isinstance(text,str):return None
    raw=text.strip()
    reserved=re.match(r'(?i)^(?:recall unified memory|review memory conflicts|remember lesson|recall timeline)\s*:',raw)
    if '\n' in raw or '\r' in raw:
        if reserved:raise ValueError('Enter one line for a local memory command.')
        return None
    if raw.startswith(('"',"'",'`','“')):return None
    if re.fullmatch(r'(?i)(?:unified memory|memory overview|unified memory overview)\??',raw):return overview(core)
    m=re.fullmatch(r'(?i)(recall unified memory|review memory conflicts)\s*:\s*(.{2,180})',raw)
    if m:return review(core,m[2],m[1].casefold()=='review memory conflicts')
    m=re.fullmatch(r'(?i)recall timeline\s*:\s*(.{2,180})',raw)
    if m:return timeline(core,m[1])
    m=re.fullmatch(r'(?i)remember lesson\s*:\s*(.{3,1500})',raw)
    if m:
        lesson=cognition.safe_text(core,m[1],1500)
        if not safe(core,lesson):raise ValueError('Do not store secrets as lessons.')
        ident=core.save_memory_text('Owner lesson (unverified)\n'+lesson,'owner')
        return reply(f'Lesson saved in encrypted note #{ident}. It is owner-provided, not independently verified. Existing note editing and deletion remain available.')
    if reserved:raise ValueError('Enter a non-empty local memory topic (2–180 characters) or lesson (3–1500 characters).')
    return None
