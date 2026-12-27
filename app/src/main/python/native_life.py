"""Update 78: the commands behind her own life, in one place: her work, what she makes, her inner state, her record and how she gets better.

native_bridge checks that she is unlocked and hands these over. Nothing here opens a connection or runs a program; the app does that, step by step.
"""
import re

import native_conversations as conversations
import native_english
import native_growth as growth
import native_making as making
import native_mind as mind
import native_record as record
import native_shelf as shelf
import native_team as team
import native_work as work
import native_workshop as workshop

COMMANDS = ('work_next', 'work_result', 'work_saved', 'work_messages', 'work_told', 'work_heard', 'work_state', 'work_drop', 'work_wish', 'work_clear', 'make', 'mind', 'mind_facts', 'mind_clear', 'growth', 'programs', 'team', 'opinion')
_ID = re.compile(r'[A-Za-z0-9_:-]{1,24}')


def _de():
    return native_english.language() == 'de'


def _text(data, key, most, least=0):
    value = data.get(key)
    if value is None and not least:
        return ''
    if not isinstance(value, str) or not least <= len(value.strip()) <= most:
        raise ValueError('Invalid text.')
    return value


def _confirmed(data):
    if data.get('confirmed') is not True:
        raise ValueError('Confirm deleting this.')


def run(core, command, data, model=''):
    model = str(data.get('model') or model or '')[:120]; language = native_english.language()
    if command == 'work_next':
        return work.next_step(core, data, model=model)
    if command == 'work_result':
        return work.result(core, data, model=model)
    if command == 'work_saved':
        item = _text(data, 'item', 80)
        return {'kept': bool(item) and making.item(core, item)}
    if command == 'work_messages':
        if data.get('all') is True:
            return {'messages': work.messages(core, False, 100)}
        hers = conversations.from_gen(core)
        return {'messages': [{k: m[k] for k in ('id', 'title', 'text', 'why', 'question', 'kind')} for m in work.messages(core)],
                'here': bool(hers) and conversations.active(core) == hers}          # the chat on the screen is the one that holds them already
    if command == 'work_told':
        ident = data.get('id'); how = data.get('how')
        return {'known': isinstance(ident, str) and bool(_ID.fullmatch(ident)) and isinstance(how, str) and work.told(core, ident, how)}
    if command == 'work_heard':
        return work.heard(core, data, model=model)
    if command == 'work_state':
        return work.state(core, model=model)
    if command == 'work_drop':
        what = data.get('what')
        if what not in ('job', 'all') and type(what) is not int and not (isinstance(what, str) and re.fullmatch(r'w\d{1,9}', what)):
            raise ValueError('Unknown task.')
        return {'dropped': work.drop(core, what), 'state': work.state(core, model=model)}
    if command == 'work_wish':
        return {'id': making.wish(core, data.get('kind'), data.get('request'), _text(data, 'examples', 6000), lang=_text(data, 'lang', 20)), 'state': work.state(core, model=model)}
    if command == 'work_clear':
        _confirmed(data); work.clear(core)
        return work.state(core, model=model)
    if command == 'make':
        return make(core, data, language, model)
    if command == 'mind':
        return page(core, data, model)
    if command == 'mind_facts':
        return {'facts': mind.facts(core, mind.load(core), german=_de())}
    if command == 'mind_clear':
        _confirmed(data)
        for part in {'thoughts': (mind.clear,), 'record': (record.clear,), 'shelf': (shelf.clear,), 'all': (mind.clear, record.clear, shelf.clear, growth.clear, work.clear)}.get(data.get('part') or 'all', ()):
            part(core)
        return page(core, data, model)
    if command == 'growth':
        return grow(core, data, model)
    if command == 'programs':
        return programs(core, data)
    if command == 'team':
        return team.run(core, data, model)
    if command == 'opinion':
        return team.opinion(core, data, model)
    raise ValueError('Unknown command.')


def programs(core, data):
    """Her shelf for the owner: all programs without their code, one with everything, or one less."""
    ident = data.get('id')
    if data.get('delete') is True:
        _confirmed(data)
        if not shelf.drop(core, ident):
            raise ValueError('Unknown program.')
    elif ident is not None:
        row = shelf.one(core, ident)
        if row is None:
            raise ValueError('Unknown program.')
        return {k: row.get(k, 0) for k in ('id', 't', 'src', 'good', 'bad', 'used', 'task')} | {k: row['spec'].get(k) for k in ('name', 'description', 'code', 'tests')} | {'lang': row['spec'].get('lang') or 'js'}
    line = lambda row: {k: row.get(k, 0) for k in ('id', 't', 'src', 'good', 'bad', 'used', 'task')} | {'name': row['spec']['name'], 'description': row['spec'].get('description', ''), 'lang': row['spec'].get('lang') or 'js'}
    return {'own': [line(row) for row in shelf.own(core)], 'starter': [line(row) for row in shelf.starter()]}


def make(core, data, language, model):
    """Her workshop in the window: begin, then one result after the other, then the end."""
    op = data.get('op')
    if op == 'begin':
        spec = data.get('spec') if isinstance(data.get('spec'), dict) else None
        if spec is not None and (not isinstance(spec.get('code'), str) or len(spec['code']) > 12000 or not isinstance(spec.get('tests'), list)):
            raise ValueError('The tool has no usable code.')
        return making.start(core, data.get('kind'), data.get('request'), _text(data, 'examples', 6000), language, spec, _text(data, 'html', 200000), _text(data, 'wish', 4000), lang=_text(data, 'lang', 20))
    if op == 'page':                                           # a saved program in JavaScript, ready for the sealed box
        spec = data.get('spec'); spec = spec if isinstance(spec, dict) else {}
        if not isinstance(spec.get('code'), str) or not spec['code'].strip() or len(spec['code']) > 12000 or spec.get('lang', 'js') != 'js':
            raise ValueError('The tool has no usable code.')
        return {'html': workshop.program_html({'code': spec['code']})}
    if op == 'took':
        return making.took(core, data, language)
    if op == 'kept':
        return making.kept(core, _text(data, 'item', 80), model)
    if op == 'failed':
        return {'wish': making.failed(core, model)}
    if op == 'forget':
        making.forget(core)
        return {}
    if op == 'left':
        return {'left': making.left(core, model=model)}
    if op == 'open':
        return making.open_job(core, language)
    if op == 'go_on':
        return making.go_on(core, language)
    raise ValueError('Unknown command.')


def page(core, data, model):
    """Everything the page "Gen" shows about her: how she is, what she does and wants, what she can, how she grows."""
    german = _de(); m = mind.load(core)
    if any(k in data for k in ('battery', 'celsius', 'free_mb')):
        mind.sense(core, m, data); mind.save(core, m)
    state = work.state(core, model=model)
    many = data.get('thoughts') if type(data.get('thoughts')) is int else 12
    return {**mind.show(core, m, bool(state['doing']) or data.get('working') is True, german, thoughts=max(1, min(many, 400))), 'work': state, 'record': record.overview(core, model, german), 'shelf': shelf.count(core), 'growth': growth.show(core, model, german)}


def grow(core, data, model):
    op = data.get('op') or 'show'
    if op == 'switch':
        growth.switch(core, data.get('enabled'))
    elif op == 'back':
        _confirmed(data); growth.back(core, str(data.get('family') or 'program'))
    elif op != 'show':
        raise ValueError('Unknown command.')
    return growth.show(core, model, _de())
