"""Update 78: memories that Gen77 really wrote (made-up data, host-tests/memory77.zip) open in this version, complete. Also the backups that Gen77 made of one of them."""
import io, json, os, shutil, sys, tempfile, zipfile
HERE = os.path.dirname(os.path.abspath(__file__)); sys.path.insert(0, os.path.join(HERE, '..', 'app', 'src', 'main', 'python'))
import native_bridge as b
n = 0


def ok(good, what):
    global n
    assert good, what
    n += 1


def call(command, **data): return json.loads(b.dispatch(command, json.dumps(data)))


def fresh(folder):
    b._root = None; b._core = None; b._conversations_ready = False; sys.modules.pop('genesis_core', None); b.configure(folder); b.set_language('en')


def tables():
    with b._core.db() as c:
        names = [x for (x,) in c.execute("SELECT name FROM sqlite_master WHERE type='table'").fetchall()]
        return {t: [[x if isinstance(x, (int, float, str, type(None))) else str(x) for x in r] for r in c.execute('SELECT * FROM "%s"' % t).fetchall()] for t in names}


def complete(old, where):
    """Every row that Gen77 read is still there. The pages of her library live in a sealed table now, and new settings may come along."""
    call('library'); now = tables()
    for t, rows in old['tables'].items():
        if t == 'research_library74':
            kept = {(u, title, text, topic, when) for page, when in ((r[1], r[3]) for r in now['research_library78']) for u, title, text, topic in [json.loads(page)]}
            ok(kept == {tuple(r[:5]) for r in rows} and 'research_library74' not in now, (where, 'the pages of her library')); continue
        wide = len(rows[0]); have = [r[:wide] for r in now.get(t, [])]
        if t == 'conversations': have, rows = [r[:3] for r in have], [r[:3] for r in rows]                 # the times may be those of the opening
        gone = [r for r in rows if r not in have]; ok(not gone, (where, t, gone[:2]))


zipped = zipfile.ZipFile(os.path.join(HERE, 'memory77.zip')); names = sorted({x.split('/')[0] for x in zipped.namelist()}); room = tempfile.mkdtemp(prefix='gen77-')
try:
    zipped.extractall(room); ok(len(names) == 5, names); seen = {}
    for folder, _dirs, files in os.walk(room):                                                             # as on the phone: nobody else may read them, or the core refuses the key
        os.chmod(folder, 0o700)
        for f in files: os.chmod(os.path.join(folder, f), 0o600)
    for name in names:
        old = json.load(open(os.path.join(room, name, 'read.json'), encoding='utf-8')); fresh(os.path.join(room, name, 'vault'))
        ok(call('status')['has_data'] is True and 'error' in call('unlock', password='Not-the-passphrase-1'), (name, 'a wrong passphrase stays wrong')); fresh(os.path.join(room, name, 'vault'))                 # after a wrong one she waits a moment; a new start does not
        ok(call('unlock', password=old['password']).get('unlocked') is True, (name, 'the same passphrase opens it')); status = call('status')
        ok({k: status.get(k) for k in old['status'] if k in status} == {k: v for k, v in old['status'].items() if k in status}, (name, 'the switches stay as they were'))
        ok([[h['id'], h['question'], h['answer']] for h in status['history']] == old['history'], (name, 'the chat, word for word'))
        for key, count in old['counts'].items():
            c, k = key.split('.'); got = call(c, **({'limit': 200} if c in ('facts', 'library') else {})); ok(len(got.get(k) or []) == count, (name, key, count, got.get('error')))
        complete(old, name)
        for t, rows in old['tables'].items(): seen[t] = seen.get(t, 0) + len(rows)
    ok(seen['notes'] > 55 and seen['history'] > 40 and seen['research_library74'] == 3, seen)
    # the backups that Gen77 made of one of them: the exported file on a new phone, the copy on the memory card
    home = os.path.join(room, 'update76'); old = json.load(open(os.path.join(home, 'read.json'), encoding='utf-8')); word = old['password']
    new = tempfile.mkdtemp(prefix='new-', dir=room); fresh(new); shutil.copy(os.path.join(home, 'export.gvault'), os.path.join(new, 'in.gvault'))
    ok('error' in call('restore', path=os.path.join(new, 'in.gvault'), password='Not-the-passphrase-1') and call('status')['has_data'] is False, 'an export with a wrong passphrase brings nothing'); fresh(new)
    ok(call('restore', path=os.path.join(new, 'in.gvault'), password=word).get('has_data') is True and call('unlock', password=word).get('unlocked') is True, 'the export of Gen77 opens on a new phone'); complete(old, 'export')
    room2 = tempfile.mkdtemp(prefix='new-', dir=room); fresh(room2); box = os.path.join(room, 'box'); os.makedirs(box); shutil.copy(os.path.join(home, 'export.gvault'), box)
    ok([x['name'] for x in call('copies', folder=box)['copies']] == ['export.gvault'] and call('copy_restore', folder=box, name='export.gvault', password=word, confirmed=True).get('has_data') is True, 'also through the window with the copies')
    ok(call('unlock', password=word).get('unlocked') is True, 'and it opens'); complete(old, 'copy')
    fresh(os.path.join(home, 'vault')); call('unlock', password=word); card = call('copies', folder=os.path.join(home, 'card'))['copies']
    ok(len(card) == 1 and card[0]['app'] == '77.0.0' and card[0]['here'] is True, card)
    ok(call('copy_restore', folder=os.path.join(home, 'card'), name=card[0]['name'], password=word, confirmed=True, replace=True).get('has_data') is True and call('unlock', password=word).get('unlocked') is True, 'the copy on the memory card comes back'); complete(old, 'card')
finally:
    shutil.rmtree(room, ignore_errors=True)
print('PASS update78 upgrade', n, 'checks; rows of Gen77:', sum(seen.values()))
