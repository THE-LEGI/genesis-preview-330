"""Groq-only automatic routing. Local request budget, no paid-provider fallback."""
import datetime, json
import native_cloud as cloud
import native_workspace as workspace
import native_evolution as evolution
import native_identity as identity
import native_reasoning as reasoning
DAILY=40

def enabled(core):return core.setting('free_auto','0')=='1'
# Owner-chosen rules for automatic mode (Update 30). Defaults keep the earlier behaviour.
def route_policy(core):return 'smart' if core.setting('route_policy','online')=='smart' else 'online'
def context_policy(core):return 'chat' if core.setting('cloud_context','online')=='chat' else 'online'
def set_policy(core,route,context):
    if route not in ('online','smart') or context not in ('online','chat'):raise ValueError('Invalid routing choice.')
    core.put_setting('route_policy',route);core.put_setting('cloud_context',context)
def disable(core):
    if core.DB.exists():core.put_setting('free_auto','0')
def enable(core,root):
    cloud.load_key(core,root)
    core.put_setting('free_auto','1')
def reserve(core):
    day=datetime.datetime.now(datetime.timezone.utc).date().isoformat()
    raw=core.setting('free_daily_requests','')
    if raw:
        try:state=json.loads(raw);count=state['count'] if state['day']==day else 0
        except (ValueError,TypeError,KeyError):raise ValueError('Free request counter invalid. Repair settings.') from None
    else:count=0
    if type(count) is not int or count<0:raise ValueError('Invalid free request counter.')
    if count>=DAILY:raise ValueError('GENESIS daily automatic Groq request budget reached. Use local mode or try tomorrow (UTC). No paid fallback.')
    core.put_setting('free_daily_requests',json.dumps({'day':day,'count':count+1}))
    return DAILY-count-1

def answer(core,root,text,mode,history,progress=None,turns=3):
    key=cloud.load_key(core,root);remaining=reserve(core)
    if mode=='research':
        result=cloud.research_answer(key,text,'quality')
        # Preserve the existing public-research provenance and explicit evidence warnings.
        result.update(cloud_model=False,model_name=cloud.MODELS['quality'])
    else:
        # Prefer the stronger model for development, reasoning and complex tasks.
        choice='fast' if mode=='reasoning' and len(text)<=100 and text.strip().lower().startswith(('define ','translate ','summarize ','what does ')) else 'quality'
        system=(('Answer in the owner’s language (German or English) unless asked otherwise. Check assumptions and consistency. '+workspace.BRIEF) if mode=='development' else identity.model_prompt()+'You are using Groq for GENESIS reasoning. Answer in the owner’s language (German or English) unless asked otherwise. Check assumptions, arithmetic and consistency. Be accurate, clear and candid. Never claim access to private files or that tools ran without evidence. No web tool in this mode.')+reasoning.prompt_hint(text)
        result=cloud.stream_answer(key,choice,text,history,system[:4500],progress,turns=turns)
        # Retry only a narrow, observable error from an automatic response. A second request is bounded
        # and charged to the existing local request allowance. No external tools or paid fallback.
        # For short questions only, retry a truncated response once with a concise instruction.
        truncated=result.get('finish')=='length' and len(text)<=500 and mode=='reasoning'
        if evolution.response_problem(result['answer']) or reasoning.question_problem(text,result['answer']) or truncated:
            try:
                cloud.require_running();remaining=reserve(core)
                retry=cloud.stream_answer(key,'quality',text,history,system[:4500]+' Recheck exact arithmetic and identity claims. Give a complete concise answer; prioritize the direct result.',progress,turns=turns)
                cloud.require_running()
                if retry.get('finish')=='stop' and not (evolution.response_problem(retry['answer']) or reasoning.question_problem(text,retry['answer'])):result=retry
            except ValueError:
                cloud.require_running()  # never swallow explicit cancellation
        result.update(cloud_model=True,model_name=result['model'],origin='Online Groq · automatic · '+result['model'],runtime={'finish':'eos' if result['finish']=='stop' else 'length','millis':result['millis'],'first_ms':result['first_ms']})
    result['origin']+=' · local automatic requests remaining today: '+str(remaining)+' (provider quota separate)'
    return result
