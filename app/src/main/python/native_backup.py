"""Update 78: copies of her memory that open on any phone with the owner's passphrase.

One file, written and read in pieces, so its size does not matter (before: at most 32 MB, all of it in memory at once):

    b'GENESIS-VAULT-2\\0' · length of the head (2 bytes) · head (readable JSON) · pieces of 1 MiB, each sealed with AES-GCM

The head says how the key is made from the passphrase. It is part of what every piece authenticates, so nobody can change it unnoticed,
and pieces cannot be left out, moved or added. The content is the vault key (32 bytes) and the database, as in the old form, which can still be read.

The app knows the passphrase only while the owner types it. learn() then makes the backup key once and keeps it sealed in the vault; that is
how the daily copy for the memory card gets along without asking. This key opens nothing but such copies, and whoever could read it already
has the vault itself. The copy on the card is as safe as the passphrase: the key is made with scrypt (64 MB of memory for every single guess).
"""
import base64
import hashlib
import json
import os
import pathlib
import re
import secrets
import shutil
import sqlite3
import struct
import tempfile
import time
from contextlib import closing

from cryptography.hazmat.primitives import hashes
from cryptography.hazmat.primitives.ciphers.aead import AESGCM
from cryptography.hazmat.primitives.kdf.hkdf import HKDF

import native_snapshot as snapshot

MAGIC = b'GENESIS-VAULT-2\0'
OLD_MAGIC = b'GENESIS-VAULT-1\0'
PIECE = 1024 * 1024
RESERVE = 32 * 1024 * 1024              # free space that always stays
SETTING = 'backup_key78'
SCRYPT = 65536                          # 64 MB, twice: about a third of a second on a computer
PBKDF2 = 1000000                        # only where this Python has no scrypt
NAME = re.compile(r'[A-Za-z0-9][A-Za-z0-9 ._()-]{0,120}\.gvault')
NEWEST, WEEKS = 3, 4                    # on the card stay the three newest copies and the newest one of each of the last four weeks
KEPT = re.compile(r'replaced-\d{9,12}')   # data that a restore has replaced: kept whole beside the live data
SWAP, KEPT_MAX = 'replaced-now', 3


# ---- the key ------------------------------------------------------------------------------------------------------------

def _derive(password, kdf, cost, salt):
    if kdf == 'scrypt':
        return hashlib.scrypt(password.encode('utf-8'), salt=salt, n=cost, r=8, p=2, maxmem=192 * 1024 * 1024 * max(1, cost // 65536), dklen=32)
    return hashlib.pbkdf2_hmac('sha512', password.encode('utf-8'), salt, cost, 32)


def _new_key(password):
    salt = secrets.token_bytes(16)
    try:
        return {'kdf': 'scrypt', 'cost': SCRYPT, 'salt': salt.hex(), 'key': _derive(password, 'scrypt', SCRYPT, salt).hex()}
    except (AttributeError, ValueError, MemoryError, OSError):
        return {'kdf': 'pbkdf2-sha512', 'cost': PBKDF2, 'salt': salt.hex(), 'key': _derive(password, 'pbkdf2-sha512', PBKDF2, salt).hex()}


def _owner(core):
    """Names the passphrase a key was made from, without telling anything about it."""
    return hashlib.sha256(b'genesis backup owner\0' + core.setting('owner_password_hash', '').encode()).hexdigest()[:24]


def _known(core):
    raw = core.setting(SETTING, '')
    try:
        found = json.loads(core.unpack_text(base64.b64decode(raw, validate=True))) if raw else None
        return found if found and found['owner'] == _owner(core) and len(bytes.fromhex(found['key'])) == 32 else None
    except Exception:
        return None


def ready(core):
    """True when a copy that opens on another phone can be made without asking for the passphrase."""
    return _known(core) is not None


def learn(core, password):
    """The owner has just typed the right passphrase: make the key for copies, once. Returns the key."""
    found = _known(core)
    if found is None:
        found = {**_new_key(password), 'owner': _owner(core)}
        core.put_setting(SETTING, base64.b64encode(core.seal_text(json.dumps(found))).decode('ascii'))
    return found


# ---- the file -----------------------------------------------------------------------------------------------------------

def _file_key(master, ident):
    return HKDF(algorithm=hashes.SHA256(), length=32, salt=bytes.fromhex(ident), info=b'genesis vault copy v2').derive(master)


def _head(f):
    """(head, its bytes) of an open file, or (None, b'') when it is no copy of the new form."""
    start = f.read(len(MAGIC) + 2)
    if start[:len(MAGIC)] != MAGIC or len(start) != len(MAGIC) + 2:
        return None, b''
    size = struct.unpack('>H', start[len(MAGIC):])[0]
    text = f.read(size) if 40 <= size <= 2000 else b''
    try:
        head = json.loads(text)
        fine = (len(text) == size and head['kdf'] in ('scrypt', 'pbkdf2-sha512') and type(head['cost']) is int
                and (head['cost'] in (16384, 32768, 65536, 131072, 262144) if head['kdf'] == 'scrypt' else 100000 <= head['cost'] <= 10000000)
                and len(bytes.fromhex(head['salt'])) == 16 and len(bytes.fromhex(head['id'])) == 16
                and type(head['size']) is int and 48 <= head['size'] < 1 << 40 and type(head['created']) is int)
    except (ValueError, KeyError, TypeError):
        fine = False
    if not fine:
        raise ValueError('The copy is damaged.')
    return head, start + text


def _write(vault, plain, known, target, version):
    """Seals vault key and database into target. Returns (head, SHA-256 of the content)."""
    size = 32 + os.path.getsize(plain)
    head = {'v': 2, 'kdf': known['kdf'], 'cost': known['cost'], 'salt': known['salt'], 'id': secrets.token_hex(16), 'created': int(time.time()), 'app': str(version)[:20], 'size': size}
    text = json.dumps(head, separators=(',', ':')).encode()
    raw = MAGIC + struct.pack('>H', len(text)) + text
    aead, digest, done, index = AESGCM(_file_key(bytes.fromhex(known['key']), head['id'])), hashlib.sha256(), 0, 0
    with open(plain, 'rb') as src, open(target, 'wb') as out:
        out.write(raw)
        while done < size:
            piece = vault + src.read(PIECE - 32) if index == 0 else src.read(PIECE)
            done += len(piece)
            if not piece or done > size:
                raise ValueError('The database changed while it was copied.')
            digest.update(piece)
            sealed = aead.encrypt(struct.pack('>IQ', done == size, index), piece, raw)
            out.write(struct.pack('>I', len(sealed)) + sealed)
            index += 1
        out.flush()
        os.fsync(out.fileno())
    return head, digest.hexdigest()


def _read(path, password=None, known=None, into=None):
    """Opens a copy of the new form piece by piece. Returns (vault key, head, SHA-256 of the content); the database goes into the file `into`."""
    with open(path, 'rb') as src:
        head, raw = _head(src)
        if head is None:
            raise ValueError('This file is no copy of my memory.')
        master = bytes.fromhex(known['key']) if known else _derive(password, head['kdf'], head['cost'], bytes.fromhex(head['salt']))
        aead, digest, done, index, last, vault = AESGCM(_file_key(master, head['id'])), hashlib.sha256(), 0, 0, False, b''
        out = open(into, 'wb') if into else None
        try:
            while not last:
                size = src.read(4)
                n = struct.unpack('>I', size)[0] if len(size) == 4 else 0
                sealed = src.read(n) if 17 <= n <= PIECE + 16 else b''
                if len(sealed) != n or not n:
                    raise ValueError('The copy is damaged.')
                last = done + n - 16 >= head['size']
                try:
                    piece = aead.decrypt(struct.pack('>IQ', last, index), sealed, raw)
                except Exception:
                    raise ValueError('The passphrase does not open this copy, or the file is damaged.' if index == 0 else 'The copy is damaged.') from None
                done += len(piece)
                digest.update(piece)
                if index == 0:
                    vault, piece = piece[:32], piece[32:]
                    if not piece.startswith(b'SQLite format 3\0'):
                        raise ValueError('The copy is damaged.')
                if out:
                    out.write(piece)
                index += 1
            if done != head['size'] or src.read(1):
                raise ValueError('The copy is damaged.')
            if out:
                out.flush()
                os.fsync(out.fileno())
        finally:
            if out:
                out.close()
    return vault, head, digest.hexdigest()


def unpack(core, path, password, into):
    """Opens a copy, new or old form, and writes its database into the file `into`. Returns the vault key of the copy."""
    if not isinstance(password, str) or not 12 <= len(password) <= 256:
        raise ValueError('Passphrase: 12–256 characters.')
    path = pathlib.Path(path)
    if path.is_symlink() or not path.is_file():
        raise ValueError('Backup not found.')
    if shutil.disk_usage(pathlib.Path(into).parent).free < path.stat().st_size + RESERVE:
        raise ValueError('Not enough free storage to restore safely.')
    with open(path, 'rb') as f:
        old = f.read(len(OLD_MAGIC)) == OLD_MAGIC
    if not old:
        return _read(path, password, into=into)[0]
    try:
        payload = core.read_vault_export(path, password)
    except ValueError:
        raise
    except Exception:
        raise ValueError('The passphrase does not open this copy, or the file is damaged.') from None
    with open(into, 'wb') as f:
        f.write(payload[32:])
        f.flush()
        os.fsync(f.fileno())
    return payload[:32]


def check(core, path, vault, every=True):
    """The database is whole, and its sealed fields open with this key: all of them, or a few of each kind."""
    count, aead = 0, AESGCM(vault)
    with closing(sqlite3.connect(pathlib.Path(path).as_uri() + '?mode=ro', uri=True)) as c:
        if c.execute('PRAGMA quick_check').fetchone()[0] != 'ok':
            raise ValueError('Database copy failed the integrity check.')
        tables = [r[0] for r in c.execute("SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' ORDER BY name")]
        if not {'settings', 'notes', 'history', 'identity'} <= set(tables):
            raise ValueError('This file is no copy of my memory.')
        for table in tables:
            quoted = '"' + table.replace('"', '""') + '"'
            for col in [r[1] for r in c.execute('PRAGMA table_info(' + quoted + ')')]:
                name = '"' + col.replace('"', '""') + '"'
                for (raw,) in c.execute('SELECT ' + name + ' FROM ' + quoted + ' WHERE substr(' + name + ',1,4)=?' + ('' if every else ' LIMIT 2'), (core.ENC_MAGIC,)):
                    try:
                        aead.decrypt(raw[4:16], raw[16:], core.ENC_MAGIC)
                    except Exception:
                        raise ValueError('Encrypted fields in the copy do not open with its key.') from None
                    count += 1
    return {'integrity': 'ok', 'tables': len(tables), 'encrypted_fields_verified': count}


# ---- making a copy ------------------------------------------------------------------------------------------------------

def _room(root):
    """A private folder inside the app for the moment of copying."""
    return pathlib.Path(tempfile.mkdtemp(prefix='backup-', dir=root))


def _plain(core, room):
    """A consistent copy of the live database, inside the app."""
    size = os.path.getsize(core.DB)
    if shutil.disk_usage(room).free < size * 2 + RESERVE:
        raise ValueError('Not enough free storage for the copy.')
    plain = room / 'copy.db'
    os.close(os.open(plain, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600))
    with closing(sqlite3.connect(core.DB)) as src, closing(sqlite3.connect(plain)) as dst:
        src.backup(dst)
    return plain


def _sealed(core, vault, plain, known, target, version, every):
    """Checks the copy, seals it into target and reads it back. target appears only when all of that went well."""
    target = pathlib.Path(target)
    part = target.with_name(target.name + '.part')
    if shutil.disk_usage(target.parent).free < os.path.getsize(plain) + RESERVE:
        raise ValueError('Not enough free storage for the copy.')
    try:
        report = check(core, plain, vault, every)
        head, digest = _write(vault, plain, known, part, version)
        if _read(part, known=known)[2] != digest:
            raise ValueError('Backup verification failed.')
        os.replace(part, target)
    finally:
        part.unlink(missing_ok=True)
    return {**report, 'bytes': target.stat().st_size, 'created': head['created']}


def export(core, root, password, target, version=''):
    """First half of a copy the owner asked for. The passphrase has been checked. Returns the second half, which needs no database any more."""
    known, vault, room = learn(core, password), core.vault_key(), _room(root)
    try:
        plain = _plain(core, room)
    except BaseException:
        shutil.rmtree(room, ignore_errors=True)
        raise

    def rest():
        try:
            return _sealed(core, vault, plain, known, target, version, True)
        finally:
            shutil.rmtree(room, ignore_errors=True)
    return rest


def card(core, root, folder, version=''):
    """First half of the daily copy for the memory card (or any folder). Returns the second half."""
    known, folder = _known(core), pathlib.Path(folder)
    folder.mkdir(parents=True, exist_ok=True)
    if known is None:
        # The passphrase was not typed since the update: as before, a copy that only this installation can open.
        made = snapshot.take(core, root, 'card', version, '', into=folder)
        return lambda: {'snapshot': {**made, 'portable': False}, 'needs_passphrase': True}
    vault, room = core.vault_key(), _room(root)
    try:
        plain = _plain(core, room)
    except BaseException:
        shutil.rmtree(room, ignore_errors=True)
        raise

    def rest():
        try:
            name = 'gen-' + time.strftime('%Y%m%d-%H%M%S', time.gmtime()) + '-' + secrets.token_hex(3)
            made = _sealed(core, vault, plain, known, folder / (name + '.gvault'), version, False)
            _tidy(folder)
            return {'snapshot': {'name': name, 'created': made['created'], 'reason': 'card', 'from_version': version, 'to_version': '', 'bytes': made['bytes'], 'tables': made['tables'], 'portable': True}, 'needs_passphrase': False}
        finally:
            shutil.rmtree(room, ignore_errors=True)
    return rest


def _tidy(folder, now=None):
    """The three newest copies stay, and the newest of each of the last weeks, so a mistake found late can still be undone."""
    own = [c for c in copies(folder) if c['name'].startswith('gen-') and c['portable']]
    keep, weeks = {c['name'] for c in own[:NEWEST]}, []
    for c in own:
        week = c['created'] // 604800
        if week not in weeks and len(weeks) < WEEKS:
            weeks.append(week)
            keep.add(c['name'])
    for c in own:
        if c['name'] not in keep:
            (folder / c['name']).unlink(missing_ok=True)
    for left in folder.glob('gen-*.part'):
        if time.time() - left.stat().st_mtime > 1800:
            left.unlink(missing_ok=True)
    if len(own) >= NEWEST:                          # copies that open only here are no longer needed next to three better ones
        for f in folder.glob('snap-*.gsnap'):
            f.unlink(missing_ok=True)
            f.with_suffix('.json').unlink(missing_ok=True)


# ---- finding and restoring ----------------------------------------------------------------------------------------------

def _folder(value):
    if not isinstance(value, str) or not value.startswith('/') or '..' in value or len(value) > 400:
        raise ValueError('Invalid memory card folder.')
    return pathlib.Path(value)


def copies(folder, core=None):
    """The copies in a folder, newest first. Reads only their heads; nothing is opened, no passphrase is needed."""
    folder, found = pathlib.Path(folder), []
    if not folder.is_dir():
        return []
    mine = None
    if core is not None:
        try:
            mine = snapshot._key_id(snapshot._subkey(core)) if core.VAULT_KEY.exists() else None
        except Exception:
            mine = None
    for f in sorted(folder.iterdir())[:400]:
        try:
            if f.is_symlink() or not f.is_file():
                continue
            size = f.stat().st_size
            if NAME.fullmatch(f.name):
                with open(f, 'rb') as src:
                    head, _ = _head(src)
                    src.seek(0)
                    old = head is None and src.read(17) == OLD_MAGIC + b'P'
                if head:
                    found.append({'name': f.name, 'created': head['created'], 'bytes': size, 'app': str(head.get('app', ''))[:20], 'portable': True})
                elif old:
                    found.append({'name': f.name, 'created': int(f.stat().st_mtime), 'bytes': size, 'app': '', 'portable': True})
            elif f.suffix == '.gsnap' and snapshot.NAME.match(f.stem):
                meta = snapshot._meta(f)
                if meta:
                    found.append({'name': f.name, 'created': int(meta.get('created', 0)), 'bytes': size, 'app': str(meta.get('from_version', ''))[:20], 'portable': False, 'here': mine is not None and meta.get('key_id') == mine})
        except (OSError, ValueError):
            continue
    return sorted(found, key=lambda c: (-c['created'], c['name']))


def test(core, root, path, password=None):
    """First half of a check. A copy that was made with the passphrase of today opens without typing it. Returns the second half, which opens all of the
    file and needs nothing of hers any more: {'fine','sealed','created'}, or {'needs_passphrase'}."""
    path = pathlib.Path(path)
    if path.is_symlink() or not path.is_file():
        raise ValueError('Backup not found.')
    if path.suffix == '.gsnap':                     # the older kind: it opens only with the key of this installation
        key, meta = snapshot._subkey(core), snapshot._meta(path) or {}
        return lambda: {'fine': bool(snapshot._decrypt(path, None, key)), 'sealed': 0, 'created': int(meta.get('created', 0))}
    with open(path, 'rb') as f:
        new = f.read(len(MAGIC)) == MAGIC
        f.seek(0)
        head = _head(f)[0] if new else None
    known = None
    if not password:
        known = _known(core)
        if not head or not known or any(head[k] != known[k] for k in ('kdf', 'cost', 'salt')):
            return lambda: {'needs_passphrase': True}

    def rest():
        room = _room(root)
        try:
            plain = room / 'copy.db'
            os.close(os.open(plain, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600))
            if shutil.disk_usage(room).free < path.stat().st_size + RESERVE:
                raise ValueError('Not enough free storage for the copy.')
            vault = _read(path, known=known, into=plain)[0] if known else unpack(core, path, password, plain)
            return {'fine': True, 'sealed': check(core, plain, vault)['encrypted_fields_verified'], 'created': head['created'] if head else int(path.stat().st_mtime)}
        finally:
            shutil.rmtree(room, ignore_errors=True)
    return rest


def verify(core, root, path, password):
    """Opens a copy for a test: the file, the database in it and every sealed field. Nothing of it stays."""
    room = _room(root)
    try:
        plain = room / 'copy.db'
        os.close(os.open(plain, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600))
        return check(core, plain, unpack(core, path, password, plain))
    finally:
        shutil.rmtree(room, ignore_errors=True)


def stage(core, root, path, password):
    """Opens a copy into a new private folder and checks all of it. Returns the folder; nothing of the present data is touched."""
    room = pathlib.Path(tempfile.mkdtemp(prefix='restore-', dir=root))
    try:
        dest = room / 'verified'
        dest.mkdir(mode=0o700)
        db = dest / 'genesis.db'
        os.close(os.open(db, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600))
        vault = unpack(core, path, password, db)
        report = check(core, db, vault)
        core.atomic_bytes(dest / 'knowledge-vault.key', vault)
        with closing(sqlite3.connect(db)) as c:
            # No trust in browsers moves along, and nothing runs by itself before the owner has opened the restored data.
            for k, v in (('trusted_browser_hash', ''), ('trusted_browser_enabled', '0'), ('protection_stopped', '1')):
                c.execute('INSERT OR REPLACE INTO settings VALUES(?,?)', (k, v))
            row = c.execute("SELECT value FROM settings WHERE name='learning_config'").fetchone()
            try:
                config = json.loads(row[0]) if row else {}
            except ValueError:
                config = {}
            c.execute("INSERT OR REPLACE INTO settings VALUES('learning_config',?)", (json.dumps({**core.LEARN_DEFAULT, **(config if isinstance(config, dict) else {}), 'enabled': False, 'cloud': False}, ensure_ascii=False),))
            c.commit()
            if c.execute('PRAGMA quick_check').fetchone()[0] != 'ok':
                raise ValueError('Database copy failed the integrity check.')
        core.atomic_bytes(dest / 'migration-verified.json', json.dumps(report).encode())
        return room
    except BaseException:
        shutil.rmtree(room, ignore_errors=True)
        raise


def publish(root, room):
    """The checked data takes the place of the data folder. What was there is kept whole beside it, so the owner can go back.
    Every step is a rename; repair() finishes or undoes one that was interrupted."""
    _exchange(pathlib.Path(root), room / 'verified')
    shutil.rmtree(room, ignore_errors=True)


def _exchange(root, new):
    data, swap = root / 'data', root / SWAP
    if data.is_dir() and any(data.iterdir()):
        shutil.rmtree(swap, ignore_errors=True)
        os.replace(data, swap)
        os.utime(swap)
    os.replace(new, data)
    _keep(root)


def _keep(root):
    """The replaced data gets its lasting name. Three of them stay: the oldest, which was there first, and the newest ones."""
    swap = root / SWAP
    if swap.is_dir():
        stamp = int(swap.stat().st_mtime)
        while (root / ('replaced-%d' % stamp)).exists():
            stamp += 1
        os.replace(swap, root / ('replaced-%d' % stamp))
    names = [r['name'] for r in replaced(root)]                     # newest first
    for name in names[KEPT_MAX - 1:-1]:
        shutil.rmtree(root / name, ignore_errors=True)


def repair(root):
    """At the start of the app, before anything opens the data: an exchange of the data folder that was interrupted is finished,
    or undone when the new data is missing. What an interrupted copy or restore left behind is removed."""
    root = pathlib.Path(root)
    data, swap = root / 'data', root / SWAP
    if swap.is_dir():
        if (data / 'genesis.db').is_file():
            _keep(root)
        else:
            shutil.rmtree(data, ignore_errors=True)
            os.replace(swap, data)
    for left in [*root.glob('backup-*'), *root.glob('restore-*')]:
        if left.is_dir():
            shutil.rmtree(left, ignore_errors=True)


def replaced(root):
    """Data that earlier restores have replaced, newest first: [{'name','since','bytes'}]."""
    found = []
    for f in pathlib.Path(root).glob('replaced-*'):
        if KEPT.fullmatch(f.name) and (f / 'genesis.db').is_file():
            found.append({'name': f.name, 'since': int(f.name[9:]), 'bytes': (f / 'genesis.db').stat().st_size})
    return sorted(found, key=lambda r: -r['since'])


def _replaced(root, name):
    if name not in [r['name'] for r in replaced(root)]:
        raise ValueError('There is no earlier data to go back to.')
    return pathlib.Path(root) / name


def go_back(root, name):
    """The data from before a restore is live again; the data that was live takes its place beside it."""
    _exchange(pathlib.Path(root), _replaced(root, name))


def owner_of(root, name):
    """The passphrase record inside replaced data, for going back while the app is locked."""
    with closing(sqlite3.connect((_replaced(root, name) / 'genesis.db').as_uri() + '?mode=ro', uri=True)) as c:
        row = c.execute("SELECT value FROM settings WHERE name='owner_password_hash'").fetchone()
    return row[0] if row else ''


def drop(root, name):
    """The owner deletes data that a restore has replaced."""
    shutil.rmtree(_replaced(root, name), ignore_errors=True)
