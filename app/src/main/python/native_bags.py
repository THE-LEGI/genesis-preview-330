"""Update 78: the different words of every page she kept and of every chat turn. A search looks here first and then opens only the few that fit,
because opening means unsealing, and that takes seconds for a thousand pages. The words lie only in memory. They are read the newest first, a little at
a time when somebody waits, and they are gone as soon as other data is opened."""
import re
import time
import unicodedata

_MARKS = re.compile('[\u0300-\u036f]+')         # accents and dots that stand apart from their letter
_WORD = re.compile(r'\w+')
_kept = {}                                       # {'page': {key: words}, 'turn': {key: words}}
_of = [None]                                     # the core these words belong to


def fold(text):
    """Letters as a search compares them: small, without accents, ß as ss."""
    text = str(text).casefold()
    return text if text.isascii() else _MARKS.sub('', unicodedata.normalize('NFKD', text))


def words(text):
    return _WORD.findall(fold(text))


def clear():
    _kept.clear(); _of[0] = None


def fill(core, name, keys, read, until=None):
    """The words of all rows with these keys, and whether that is everything. keys: newest first; a changed row has another key.
    read(some keys) gives (key, text) for them. until: a time of time.monotonic after which the rest waits for the next search."""
    if _of[0] is not core:
        clear(); _of[0] = core
    old = _kept.get(name, {})
    table = _kept[name] = {k: old[k] for k in keys if k in old}
    todo = [k for k in keys if k not in table]
    for i in range(0, len(todo), 20):
        if until is not None and time.monotonic() > until:
            return table, False
        for k in todo[i:i + 20]:
            table[k] = ''                        # one that cannot be opened is not tried again and again
        for k, text in read(todo[i:i + 20]):
            table[k] = ''.join(' ' + w for w in dict.fromkeys(words(text)))      # with a space before every word, so ' bri' finds a word that begins with bri
    return table, True
