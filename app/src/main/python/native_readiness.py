"""Local, owner-initiated integration report. No network, inference, repair or credential disclosure."""
import native_maintenance as maintenance
import native_memory as memory
import native_reasoning as reasoning
import native_learning as learning
import native_autonomy as autonomy

COMMANDS = frozenset(('release readiness', 'readiness report', 'system readiness', 'run integrated self test'))

def matches(text):
    return isinstance(text,str) and text.strip().lower().removesuffix('?') in COMMANDS

def report(core,root,research,cloud,recall_authorized):
    lines=['GENESIS '+core.VERSION+' · Integrated release readiness',
           'Local checks only. A passing check is not proof of general intelligence or end-to-end availability.']
    priorities=[]
    def add(label,state,detail,next_step=None):
        lines.append(f'{label} [{state}]: {detail}')
        if next_step and state in ('ATTENTION','BLOCKED','SETUP'):priorities.append(next_step)
    try:
        state,detail=maintenance.db_probe(core)
    except Exception:
        state,detail='blocked','Vault check unavailable; preserve existing data.'
    add('Encrypted vault',{'ok':'PASS','attention':'ATTENTION','blocked':'BLOCKED'}.get(state,'ATTENTION'),detail,'Verify an existing encrypted backup; run Maintenance report before changing data.')
    vault_state=state
    if vault_state=='ok':
        try:
            # Count only; validate objective objects without echoing private text.
            with core.db() as c:
                notes,history,investigations=[c.execute('SELECT count(*) FROM '+table).fetchone()[0] for table in ('notes','history','native_investigations1700')]
            goals=memory.objectives(core)
            add('Unified memory','PASS',f'{notes} notes, {history} history records, {len(goals)} recent validated objectives, {investigations} investigation checkpoints. Counts are not quality scores.')
        except Exception:
            add('Unified memory','ATTENTION','Memory index or objective validation did not complete.','Review Memory overview and existing backups; do not clear the vault.')
        try:
            count,stats=learning.summary(core)
            add('Independent learning','PASS',f'{count} exact-error cases; {stats["checks"]} reference rechecks. Model training not tested or performed.')
        except Exception:
            add('Independent learning','ATTENTION','Learning records could not be read. Preserve the vault.','Review Learning report.')
        try:
            with core.db() as c:cycles=autonomy.rows(core,c)
            add('Evolution planning','PASS',f'{len(cycles)} authenticated development baselines; no worker execution verified.')
        except Exception:
            add('Evolution planning','ATTENTION','Development baselines could not be authenticated.','Preserve the vault and review Evolution history.')
        try:
            rows=maintenance.ledger(core)
            add('Maintenance history','PASS',f'{len(rows)} authenticated recent records (zero is valid).')
        except Exception:
            add('Maintenance history','ATTENTION','History could not be authenticated.','Review Maintenance report; preserve the original history.')
    else:
        add('Memory and maintenance','NOT CHECKED','Vault did not pass; no further private record checks.')
    try:
        total,failed=maintenance.regressions()
        add('Deterministic reasoning','PASS' if not failed else 'ATTENTION',f'{total-len(failed)}/{total} fixed local checks passed. Model reasoning not tested.','Run Reasoning self test and review the failing case.')
    except Exception:
        add('Deterministic reasoning','ATTENTION','Self-test unavailable.','Run Reasoning self test.')
    try:
        checks=[reasoning.reply('Solve (x+2)/3=5')['answer'].startswith('x = 13.'),
                reasoning.reply('What percent of 200 is 50?')['answer'].startswith('25%.'),
                bool(reasoning.question_problem('Calculate 2+3*4','20')),
                not reasoning.question_problem('Calculate 1/3','0.33333')]
        add('Exact reasoning expansion','PASS' if all(checks) else 'ATTENTION',f'{sum(checks)}/4 fixed local cases passed. Not a general intelligence measure.','Review exact reasoning before relying on calculations.')
    except Exception:
        add('Exact reasoning expansion','ATTENTION','Local tests unavailable.','Review local reasoning diagnostics.')
    try:
        plan=research.investigation_queries(core,'photosynthesis')
        if len(plan)!=3 or len(set(plan))!=3:raise ValueError()
        try:research.investigation_queries(core,'https://example.com/private')
        except ValueError:pass
        else:raise ValueError()
        add('Research planning','PASS','Three distinct public-query stages; private URL rejection checked. No requests sent.')
    except Exception:
        add('Research planning','ATTENTION','Local research planning test failed.','Review Investigation plan: photosynthesis.')
    try:
        state,detail=maintenance.storage_probe(core)
        add('Storage','PASS' if state=='ok' else 'ATTENTION',detail,'Free private storage or verify an external backup.')
    except Exception:
        add('Storage','ATTENTION','Storage measurement unavailable.','Review Performance report.')
    if vault_state=='ok':
        try:
            web=core.online_enabled()
            add('Public research','NOT TESTED' if web else 'DISABLED','Web permission '+('on; connectivity not checked.' if web else 'off; offline tools remain available.'))
        except Exception:add('Public research','NOT CHECKED','Setting unavailable.')
    try:
        model=root/'native-model/local.gguf'
        present=not model.is_symlink() and model.is_file() and model.stat().st_size>0
        add('Local free-form chat','NOT TESTED' if present else 'SETUP','Model file present; compatibility and inference not tested.' if present else 'No local model file detected.','Import a compatible local GGUF model.')
    except OSError:add('Local free-form chat','ATTENTION','Model storage inaccessible.','Inspect Local model settings.')
    try:
        configured=cloud.configured(root)
        add('Online reasoning','NOT TESTED' if configured else 'OPTIONAL','Provider credential file present; authentication and connectivity not tested.' if configured else 'No Groq credential configured; local tools can still operate.')
    except Exception:add('Online reasoning','NOT CHECKED','Provider setting unavailable.')
    lines.append('Personal note recall: '+('authorized for this local session.' if recall_authorized else 'off; explicit memory commands remain local.'))
    lines.extend(['Voice and perception: provider/device checks require the native Android interface.',
                  'Development: reviewed source changes and signed release gates remain required; autonomous code repair is not verified.',
                  'Next steps:'] + (list(dict.fromkeys(priorities)) or ['No priority from these local checks. Test free-form chat, speech, live research, update installation and backup recovery on your device.']))
    return {'answer':'\n'.join(lines),'origin':'GENESIS integrated local readiness','problem':'Readiness has actionable items; inspect the report.' if priorities else ''}
