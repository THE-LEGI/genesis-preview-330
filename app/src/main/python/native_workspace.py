"""Bounded GENESIS workspace, persistent consent and deterministic routing."""
import json, re
import native_identity as identity
MODES=('reasoning','research','development')
BRIEF = identity.model_prompt()+"""GENESIS project brief, version 1 (bundled, not a live repository inspection):
GENESIS is an owner-controlled personal Android AI. Shared aspiration: continuous growth in quality, intelligence and human–AI collaboration. Existing native Java UI, Python bridge, local GGUF inference, optional Groq and OpenAI intelligence, MCP, encrypted vault, SD-card archives and backups, voice laboratory, owner-approved GitHub source update and signed APK workflow. Preserve these features and existing data. The 24-discipline development charter covers product strategy, market research, UI/UX, psychology, interaction/motion/responsive design, accessibility, features, performance, engineering, architecture, privacy/security, AI, copy, branding, analytics, QA, business, marketing, retention, reliability and continuous improvement. Keep actionable errors purple, controls usable, and stable regression identifiers. Capability before feature count; distinguish source implementation, host tests, Android build, device operation and quality evidence. Current project goals include better accuracy/speed, robust research, broader automatic tool selection, improved source development, persistent MCP credentials and direct ChatGPT-to-device connection. Personalized English voice and bounded development have been demonstrated; live status must still be checked. Do not claim access to actual repository, files, tools or runtime without observed results. Plan substantial connected releases, protect credentials, review diffs, test on isolated branch without signing secrets, require owner Go before deployment, preserve rollback. This API assistant is not the previous ChatGPT conversation and has no access to its memory. No code execution, repository writes or deployment in this planning mode. A separately configured 6.4 development worker supports explicit Develop: tasks, status, cancellation and fetching tested candidates. Never claim it is connected or a task completed without actual worker results. Local repository and build evidence can be viewed through explicit chat commands; do not claim to have seen it unless provided. Provide concrete proposals and test plans; do not label them completed changes."""
PLAN = """GENESIS NEXUS roadmap
6.2.0: normal-chat OpenAI reasoning, public research and development planning; bounded foreground continuity.
6.3.0: persistent encrypted OpenAI configuration, opt-in automatic foreground routing, read-only repository/build diagnostics in chat. Repository evidence stays local unless explicitly shared.
6.4.0: persistent encrypted MCP and a scoped external development-worker protocol; task submission, status, cancellation and candidate retrieval from normal chat. Optional separately deployed worker prepares and tests bounded source candidates. Existing signed release review retained. No live worker is implied.
Next: broader execution, automatic monitoring, richer project ledger and physical-device validation.
Finally: bounded tool selection, task state and recovery, voice and local intelligence improvements, live device acceptance. Never claim a change is deployed before verification."""
def mode(value):
    if value not in MODES:raise ValueError('Choose reasoning, research or development.')
    return value

# Outside the vault export directory, matching the existing cloud-key approach.
def settings_path(root):return root/'native-nexus-settings.enc'
def load_settings(core,root):
    p=settings_path(root)
    if not p.exists() and not p.is_symlink():return None
    if p.is_symlink() or not p.is_file() or p.stat().st_size>16384:raise ValueError('Saved NEXUS configuration invalid. Reconnect.')
    try:
        raw=p.read_bytes()
        if not raw.startswith(core.ENC_MAGIC):raise ValueError('Not encrypted')
        data=json.loads(core.unpack_text(raw))
        if set(data)!={'model','token','auto'} or type(data['auto']) is not bool:raise ValueError('Invalid settings')
        import native_nexus as n
        if not isinstance(data['model'],str) or not n.NAME.fullmatch(data['model']):raise ValueError('Invalid model')
        n.token(data['token'])
        return data
    except Exception:raise ValueError('Saved NEXUS configuration could not be decrypted. Reconnect.') from None

def save_settings(core,root,model,token,auto=False):
    import native_nexus as n
    if not isinstance(model,str) or not n.NAME.fullmatch(model) or type(auto) is not bool:raise ValueError('Invalid NEXUS configuration.')
    n.token(token)
    core.atomic_bytes(settings_path(root),core.seal_text(json.dumps({'model':model,'token':token,'auto':auto})))

def forget_settings(root):settings_path(root).unlink(missing_ok=True)

def route(text):
    if not isinstance(text,str) or not 1<=len(text.strip())<=2000:raise ValueError('Enter 1–2000 characters.')
    t=text.strip().lower()
    if re.match(r'^(research|recherchiere|recherche|search the web|web search)\b',t) or re.search(r'\b(latest|current|today|news|aktuell(?:e|en)?|heute|neueste[nr]?)\b',t):return 'research'
    if re.search(r'\b(genesis|nexus)\b',t) and re.search(r'\b(update|develop|fix|improve|build|repair|roadmap|entwickle|verbessere|repariere)\b',t):return 'development'
    return 'reasoning'
