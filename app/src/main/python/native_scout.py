"""Update 78: once a week she looks for better open models, in one place: the model library huggingface.co.

What she can do there is little. She reads what the library says about nine makers, about their models and files, and the first 64 KB of one file. The app
puts the address of the library in front of every call and lets no other kind of call through (Hub.java). No word of the owner and no name goes there.

What comes back is data. Single fields are read, each against a fixed rule. The page of a model is never read, so nothing on it can ask her for anything.
Nothing is loaded in here: a find becomes one message with a question, and the owner loads it with a tap, or not. Whether it is any good shows her exam.
"""
import datetime as dt
import json
import re

import native_gguf as gguf
import native_livetime as livetime
import native_team as team

# Who may offer her something. The number belongs to the account and stays when somebody else takes over the name. Never files that were converted by unknown
# people: a model can be changed so that it turns bad only in the converted file, and many downloads are no sign of trust.
PUBLISHERS = {'Qwen': ('64c8b5837fe12ecd0a7e92eb', 'Qwen (Alibaba)'), 'ibm-granite': ('6624c149a8d1362ebc6bc6da', 'IBM'), 'mistralai': ('64edf4004f42c35eea1b1632', 'Mistral AI'),
              'google': ('5e6aca39878b8b2bf9806447', 'Google'), 'ggml-org': ('655609527f8195872ea8b6a1', 'ggml-org'), 'openbmb': ('633fe81429b5a95f6e16e34a', 'OpenBMB'),
              'tencent': ('66543b6e420092799d2f625c', 'Tencent'), 'IFM': ('654bd1effb8732d0553a2a5b', 'IFM'), 'HuggingFaceTB': ('65116f902408819fa5329c6f', 'Hugging Face')}
LICENSES = {'apache-2.0': 'Apache-2.0', 'mit': 'MIT'}
KINDS = ('text-generation', 'image-text-to-text', None)      # a chat model that can look at pictures, too, is used for its words alone
# Words in a name that say: not a model to talk to, or one for a single trade, or one that writes hundreds of words before every short answer.
OTHER = frozenset(('base pretrain pretrained speech audio tts stt asr voice music omni video vision vl v image ocr embedding embeddings embed rerank reranker guard guardian safety reward judge '
                   'mmproj mtp dspark draft drafter eagle lora adapter imatrix reasoning thinking thinker ecom medical legal finance test testing').split())
WEIGHTS = (300000000, 5000000000)
FILES = (('Q8_0', 2000000000), ('Q4_K_M', 2700000000))       # the best form of the numbers that this phone can hold in its memory
HELPER = 0.45                                                 # bytes per weight: a file with fewer is only a part of a model
# Models the app offers by itself. A test compares this list with ModelCatalog.java.
LISTED = frozenset(('mistralai/Ministral-3-3B-Instruct-2512-GGUF', 'tencent/Hy-MT3-1.8B-GGUF'))
WEAKER = frozenset(('ibm-granite/granite-4.2-3b-GGUF',))      # measured already and of less help than the one that is offered (see ModelCatalog.java), so she does not suggest it

EVERY, FIRST, BACK = 7 * 86400, 120 * 86400, 10 * 86400       # once a week; the first look goes four months back, the later ones ten days further than the last one
AT_ONCE, OPEN, LATER, SEEN = 3, 2, 12, 400
TRIES = 5                                                     # so often in vain, then a maker or a model waits for the next round
_NAME = r'[A-Za-z0-9][A-Za-z0-9._-]{0,95}'
_REPO, _FILE, _REV, _SHA = (re.compile(p) for p in (_NAME + '/' + _NAME, _NAME + '(?:/' + _NAME + r'){0,2}\.gguf', '[0-9a-f]{40}', '[0-9a-f]{64}'))
_WHO = '/api/organizations/%s/overview'
_ALL = '/api/models?author=%s&filter=gguf&sort=createdAt&direction=-1&limit=40' + ''.join('&expand%%5B%%5D=' + x for x in ('createdAt', 'sha', 'gguf', 'cardData', 'gated', 'pipeline_tag'))


def name(repo):
    """What she calls a find: "ibm-granite/granite-4.2-3b-GGUF" is "Granite 4.2 3B"."""
    words = [x for x in re.split(r'[-_]+', re.sub(r'(?i)[-_.]?gguf$', '', repo.split('/')[-1])) if x and x.casefold() not in ('instruct', 'it', 'chat')]
    t = ' '.join(re.sub(r'^(\d+(?:\.\d+)?)b$', r'\1B', x) for x in words)[:60]
    return t[:1].upper() + t[1:]


def _day(seconds, german):
    d = dt.datetime.fromtimestamp(seconds, dt.timezone.utc)
    return '%d. %s %d' % (d.day, livetime.MONTHS_DE[d.month - 1], d.year) if german else '%d %s %d' % (d.day, livetime.MONTHS_EN[d.month - 1], d.year)


def _time(text):
    try:
        return int(dt.datetime.strptime(str(text)[:19], '%Y-%m-%dT%H:%M:%S').replace(tzinfo=dt.timezone.utc).timestamp())
    except ValueError:
        return 0


# ---- the rules ------------------------------------------------------------------------------------------------------

def unfit(x, since=0):
    """Why a model of the list is nothing for her, or ''. One word each, for the count at the end."""
    if not isinstance(x, dict) or not _REPO.fullmatch(str(x.get('id') or '')) or not _REV.fullmatch(str(x.get('sha') or '')):
        return 'odd'
    g = x.get('gguf') if isinstance(x.get('gguf'), dict) else {}; card = x.get('cardData') if isinstance(x.get('cardData'), dict) else {}; licence = card.get('license'); n = g.get('total')
    licence = licence[0] if isinstance(licence, list) and len(licence) == 1 else licence
    if x['id'] in LISTED | WEAKER:
        return 'listed'
    if _time(x.get('createdAt')) < since:
        return 'old'
    if x.get('gated') is not False or licence not in LICENSES:
        return 'licence'
    if x.get('pipeline_tag') not in KINDS or OTHER & set(re.split(r'[^a-z0-9]+', x['id'].split('/')[1].casefold())):
        return 'kind'
    if type(n) is not int or not WEIGHTS[0] <= n <= WEIGHTS[1]:
        return 'size'
    if g.get('architecture') not in gguf.ARCHITECTURES:
        return 'engine'
    return '' if isinstance(g.get('chat_template'), str) and gguf.form(g['chat_template']) else 'talk'


def pick(files, weights):
    """The one file of a model that fits this phone, or None. It has to be whole and to be the model itself, not a helper of it."""
    good = []
    for x in files if isinstance(files, list) else []:
        path = str(x.get('path') or '') if isinstance(x, dict) else ''; size = x.get('size') if path else 0; sha = (x.get('lfs') or {}).get('oid') if path and isinstance(x.get('lfs'), dict) else ''
        if _FILE.fullmatch(path) and type(size) is int and _SHA.fullmatch(str(sha or '')) and size >= HELPER * weights and not re.search(r'-\d{5}-of-\d{5}', path) and not OTHER & set(re.split(r'[^a-z0-9]+', path.rsplit('/', 1)[-1].casefold())):
            good.append({'file': path, 'size': size, 'sha': sha})
    for form, most in FILES:
        for x in good:
            if form.casefold() in x['file'].rsplit('/', 1)[-1].casefold() and x['size'] <= most:
                return x
    return None


# ---- one round, as a job of her own work ----------------------------------------------------------------------------

def offers(w):
    """Once a week, with web access, a leader to compare with, and not while two finds still wait for the owner's word."""
    s = team.load(w.core); looked = s['scout'].get('looked') or 0
    if not w.s['leader'] or not w.able('web') or looked <= w.now < looked + EVERY or any(p['kind'] == 'scout' for p in w.s['parked']) or len(waiting(s)) >= OPEN:
        return []
    return [{'key': 'scout', 'en': 'look for better open models', 'de': 'nach besseren offenen Modellen schauen', 'be': ('I want to know whether there is something better than me', 'ich will wissen, ob es etwas Besseres gibt als mich'),
             'urgency': 0.25, 'relevance': 0.6, 'drive': 'curiosity', 'novelty': 0.6, 'cost': 0.1, 'data': {'kind': 'scout', 'stage': 'go', 'd': {'makers': list(PUBLISHERS), 'look': [], 'why': {}, 'newer': []}}}]


def _hub(w, calls):
    """Calls to the model library. They are no searches, so they do not use up the searches of this hour."""
    return {'op': 'web', 'queries': [], 'hub': calls, 'line': w.words('Looking for better open models…', 'Schaue nach besseren offenen Modellen…')}


def _calls(d):
    if d['makers']:
        return [c % m for m in d['makers'][:AT_ONCE] for c in (_WHO, _ALL)]
    if d['look'] and not d.get('find'):
        x = d['look'][0]; at = '/%s/resolve/%s/%s' % (x['repo'], x['rev'], x.get('file'))
        return ['head ' + at, 'first ' + at] if x.get('file') else ['/api/models/%s/tree/%s?recursive=true' % (x['repo'], x['rev']), '/api/models/%s/scan' % x['repo']]
    return []


def go(w, j):
    calls = _calls(j['d'])
    if calls:
        return _hub(w, calls)
    j['stage'] = 'close'
    return None


def _late(p):
    """No answer yet: there was no network, the library wants a pause, or something there is out of order. The same call is made again later."""
    n = p.get('status') if p else 0
    return type(n) is not int or n in (0, 408, 429) or n >= 500


def _tired(d, what):
    n = d.setdefault('late', {}); n[what] = n.get(what, 0) + 1
    return n[what] >= TRIES


def went(w, j, r):
    d = j['d']; calls = _calls(d); said = {}
    for p in r.get('pages') if isinstance(r.get('pages'), list) else []:
        if isinstance(p, dict) and p.get('query') in calls:
            said[p['query']] = p
    late = any(_late(said.get(c)) for c in calls)
    if d['makers']:
        _makers(w, d, said)
    elif late:
        if _tired(d, d['look'][0]['repo']):
            d['again'] = d.get('again', []) + [d['look'].pop(0)]
    else:
        x = d['look'][0]; ok = (_file if not x.get('file') else _head)(x, *[said[c] for c in calls])
        if ok is None:
            d['look'].pop(0); d['why']['file'] = d['why'].get('file', 0) + 1
        elif ok:
            d['find'] = d['look'].pop(0)
    if late:
        pause = max([p.get('wait') for p in said.values() if p.get('status') == 429 and type(p.get('wait')) is int] or [0])
        w.rest('scout', min(3600, pause + 10) if pause else 900); w.park()


def _json(p):
    try:
        return json.loads(p['text']) if p and p.get('status') == 200 else None
    except (KeyError, TypeError, ValueError):
        return None


def _makers(w, d, said):
    """What nine makers have published. A maker whose number is not the known one is left out: somebody else has the name now."""
    s = team.load(w.core); c = s['scout']; again = c.get('looked') and c.get('engine') == gguf.ENGINE; seen = set(c.get('seen') or [])      # a newer engine knows more kinds: then she goes back as far as the first time
    for m in list(d['makers'][:AT_ONCE]):
        both = [said.get(x % m) for x in (_WHO, _ALL)]
        if any(map(_late, both)):
            if _tired(d, m):
                d['makers'].remove(m); d['missed'] = d.get('missed', []) + [m]
            continue                                                              # no answer yet: asked again
        d['makers'].remove(m); who, models = map(_json, both); since = c['looked'] - BACK if again and m not in (c.get('missed') or []) else w.now - FIRST
        if not isinstance(who, dict) or who.get('_id') != PUBLISHERS[m][0] or not isinstance(models, list):
            d['why']['maker'] = d['why'].get('maker', 0) + 1; continue
        for x in models[:40]:
            why = unfit(x, since) or ('maker' if x['id'].split('/')[0] != m else 'seen' if x['id'] in seen else '')
            if why:
                d['why'][why] = d['why'].get(why, 0) + 1
                if why == 'engine' and x['id'] not in seen:
                    d['newer'] = (d['newer'] + [name(x['id'])])[-6:]
                continue
            d['look'].append({'repo': x['id'], 'rev': x['sha'], 'maker': PUBLISHERS[m][1], 'license': LICENSES[x['cardData']['license'] if isinstance(x['cardData']['license'], str) else x['cardData']['license'][0]], 'arch': x['gguf']['architecture'],
                              'weights': x['gguf']['total'], 'made': _time(x['createdAt'])})
    if d['makers']:
        return
    # The largest one first: with the same way of building, more weights mostly know more. Those of the last round that had no turn come along again. One model, one place: the maker's own files go before copies.
    d['look'] += [x for x in c.get('later') or [] if x['repo'] not in [y['repo'] for y in d['look']] and x['repo'] not in seen]
    d['look'].sort(key=lambda x: (-round(x['weights'] / 2e8), x['repo'].startswith('ggml-org/'), -x['made'])); names = set()
    d['look'] = [x for x in d['look'] if not (name(x['repo']).casefold() in names or names.add(name(x['repo']).casefold()))][:LATER]


def _file(x, tree, scan):
    """Which file, and does the library's own scanner object to it? An empty scan proves nothing, but a find of the scanner is enough. None: this model is nothing. False: go on."""
    f = pick(_json(tree), x['weights']); found = _json(scan)
    if not f or isinstance(found, dict) and f['file'] in json.dumps(found.get('filesWithIssues') or [], ensure_ascii=False):
        return None
    x.update(f)
    return False


def _head(x, head, first):
    """The server has to give the same file as its list says, and the first bytes have to be the head of such a model. True: this is the find."""
    if head.get('status') not in (200, 302) or (head.get('size'), head.get('sha'), head.get('commit')) != (x['size'], x['sha'], x['rev']) or first.get('status') not in (200, 206):
        return None
    try:
        k = gguf.begin(bytes.fromhex(str(first.get('text') or '')), x['arch'])
    except ValueError:
        return None
    x['family'] = gguf.family(x['arch'], str(k.get('general.base_model.0.repo_url') or k.get('general.base_model.0.name') or ''), str(k.get('general.name') or ''))
    return True


def close(w, j):
    """The end of a round: at most one find, as a question to the owner."""
    import native_work as work
    d = j['d']; s = team.load(w.core); c = s['scout']; x = d.get('find'); missed = d.get('missed') or []
    if len(missed) == len(PUBLISHERS):
        w.rest('scout', 86400); w.finish(j, en='I wanted to look for better open models, but the model library did not answer. I will try again.', de='Ich wollte nach besseren offenen Modellen schauen, aber die Modell-Bibliothek hat nicht geantwortet. Ich versuche es wieder.', count=False)
        return None
    c.update(looked=w.now, engine=gguf.ENGINE, newer=d['newer'], missed=missed, later=[{k: v for k, v in y.items() if k not in ('file', 'size', 'sha')} for y in (d['look'] + d.get('again', []))[:LATER]])
    if not x:
        team.store(w.core, s)
        w.finish(j, en='I looked for better open models and found none that fits this phone.', de='Ich habe nach besseren offenen Modellen geschaut und keines gefunden, das auf dieses Handy passt.', count=False)
        return None
    x = {**x, 'id': re.sub(r'[^a-z0-9._]+', '-', name(x['repo']).casefold()).strip('-.')[:40] + '-' + x['sha'][:8], 'label': name(x['repo']), 't': w.now, 'state': ''}
    c['seen'] = ((c.get('seen') or []) + [x['repo']])[-SEEN:]; s['finds'] = ([f for f in s['finds'] if f['id'] != x['id']] + [x])[-12:]; team.store(w.core, s)
    
    work.tell(w, 'find', w.words('I found a model: ', 'Ich habe ein Modell gefunden: ') + x['label'],
              w.words('I found %s by %s, published on %s, with the licence %s. It needs %s. May I test it?\n\nOnly you can load it: open "My team" on my page. Then it takes the same exam as I did, and I tell you who of us is better at what. Until then I know nothing about how good it is.',
                      'Ich habe %s von %s gefunden, veröffentlicht am %s, mit der Lizenz %s. Es braucht %s. Darf ich es testen?\n\nLaden kannst nur du es: Öffne „Mein Team“ auf meiner Seite. Dann macht es dieselbe Prüfung wie ich, und ich sage dir, wer von uns was besser kann. Bis dahin weiß ich nicht, wie gut es ist.')
              % (x['label'], x['maker'], _day(x['made'], w.de), x['license'], size_text(x['size'], w.de)),
              w.words('Once a week I look for better open models.', 'Einmal in der Woche schaue ich nach besseren offenen Modellen.'), question=True, key='find:' + x['id'], do={'do': 'find', 'id': x['id']})
    w.finish(j, en='I found a model I would like to test: ' + x['label'] + '.', de='Ich habe ein Modell gefunden, das ich gern testen würde: ' + x['label'] + '.', count=False)
    return None


# ---- what became of a find ------------------------------------------------------------------------------------------

def size_text(size, german):
    """The same number as on the key that loads it."""
    t = '%.1f GB' % (size / 1073741824) if size >= 1 << 30 else '%d MB' % (size >> 20)
    return t.replace('.', ',') if german else t


def waiting(s):
    """Finds the owner has said nothing about yet and that were never here."""
    return [f for f in s['finds'] if not f.get('state') and f['id'] not in s['members']]


def shown(s, german):
    """For the page of the team, the newest first."""
    return [{**{k: f[k] for k in ('id', 'label', 'repo', 'rev', 'file', 'size', 'sha', 'maker', 'license', 'family')}, 'made': _day(f['made'], german)} for f in waiting(s)[::-1]]


def leave(core, ident):
    """The owner does not want it. She does not come back to it."""
    s = team.load(core); f = next((x for x in s['finds'] if x['id'] == ident), None)
    if f is None:
        raise ValueError('This model does not belong to the team.')
    f['state'] = 'no'; team.store(core, s)


def answered(w, do, yes):
    """The owner's answer to her question. Yes is not a tap: only the owner loads a model, on the page where its size and its maker stand."""
    if not yes:
        try:
            leave(w.core, do.get('id'))
        except ValueError:
            pass
        return w.words('All right, I leave it.', 'In Ordnung, ich lasse es.')
    return w.words('Good. Open "My team" on my page and tap the key with its size: only you can load a model. Then I give it my exam and tell you what came out.', 'Gut. Öffne „Mein Team“ auf meiner Seite und tippe auf die Taste mit der Größe: Nur du kannst ein Modell laden. Dann mache ich mit ihm meine Prüfung und sage dir, was herauskam.')
