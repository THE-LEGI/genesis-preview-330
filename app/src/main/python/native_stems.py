"""Update 78: cuts endings off words, so that "Einwohnern", "Einwohner" and "invented", "inventions" meet their word again.
These are the well-known Snowball rules for German and for English; the search index of a book is made with the same rules."""
import re

_VOWELS_DE = 'aeiouyäöü'
_VOWELS_EN = 'aeiouy'


def _region(word, start, vowels):
    """Where the part begins that follows the first consonant after a vowel."""
    for i in range(max(start, 0) + 1, len(word)):
        if word[i] not in vowels and word[i - 1] in vowels:
            return i + 1
    return len(word)


def _cut(word, endings, region):
    """The longest of these endings the word has, when it lies inside the region."""
    for e in endings:
        if word.endswith(e):
            return e if len(word) - len(e) >= region else ''
    return ''


def german(word):
    w = re.sub('(?<=[aeiouyäöü])([uy])(?=[aeiouyäöü])', lambda m: m[1].upper(), word.lower().replace('ß', 'ss'))
    r1 = _region(w, 0, _VOWELS_DE)
    r2 = _region(w, r1, _VOWELS_DE) if r1 < len(w) else len(w)
    r1 = max(r1, 3) if len(w) >= 3 else len(w)
    e = next((e for e in ('ern', 'em', 'er', 'en', 'es', 'e') if w.endswith(e)), '')
    if e and len(w) - len(e) >= r1:
        w = w[:-len(e)]
        if e in ('e', 'en', 'es') and w.endswith('niss'):
            w = w[:-1]
    elif not e and w.endswith('s') and len(w) - 1 >= r1 and w[-2:-1] in tuple('bdfghklmnrt'):
        w = w[:-1]
    e = next((e for e in ('est', 'en', 'er', 'st') if w.endswith(e)), '')
    if e and len(w) - len(e) >= r1 and (e != 'st' or len(w) >= 6 and w[-3] in 'bdfghklmnt'):
        w = w[:-len(e)]
    e = next((e for e in ('isch', 'lich', 'heit', 'keit', 'end', 'ung', 'ig', 'ik') if w.endswith(e)), '')
    if e and len(w) - len(e) >= r2:
        rest = w[:-len(e)]
        if e in ('end', 'ung'):
            w = rest
            if w.endswith('ig') and len(w) - 2 >= r2 and not w.endswith('eig'):
                w = w[:-2]
        elif e in ('ig', 'ik', 'isch'):
            if not rest.endswith('e'):
                w = rest
        elif e in ('lich', 'heit'):
            w = rest
            if w.endswith(('er', 'en')) and len(w) - 2 >= r1:
                w = w[:-2]
        else:
            w = rest
            for x in ('lich', 'ig'):
                if w.endswith(x) and len(w) - len(x) >= r2:
                    w = w[:-len(x)]
                    break
    return w.lower().translate(str.maketrans('äöü', 'aou'))


_FIXED = {'skis': 'ski', 'skies': 'sky', 'dying': 'die', 'lying': 'lie', 'tying': 'tie', 'idly': 'idl', 'gently': 'gentl', 'ugly': 'ugli', 'early': 'earli',
          'only': 'onli', 'singly': 'singl', 'sky': 'sky', 'news': 'news', 'howe': 'howe', 'atlas': 'atlas', 'cosmos': 'cosmos', 'bias': 'bias', 'andes': 'andes'}
_LEFT = ('inning', 'outing', 'canning', 'herring', 'earring', 'proceed', 'exceed', 'succeed')
_TWO = {'tional': 'tion', 'enci': 'ence', 'anci': 'ance', 'abli': 'able', 'entli': 'ent', 'izer': 'ize', 'ization': 'ize', 'ational': 'ate', 'ation': 'ate', 'ator': 'ate',
        'alism': 'al', 'aliti': 'al', 'alli': 'al', 'fulness': 'ful', 'ousli': 'ous', 'ousness': 'ous', 'iveness': 'ive', 'iviti': 'ive', 'biliti': 'ble', 'bli': 'ble',
        'ogi': 'og', 'fulli': 'ful', 'lessli': 'less', 'li': ''}
_THREE = {'tional': 'tion', 'ational': 'ate', 'alize': 'al', 'icate': 'ic', 'iciti': 'ic', 'ical': 'ic', 'ful': '', 'ness': '', 'ative': ''}
_FOUR = ('ement', 'ance', 'ence', 'able', 'ible', 'ment', 'ant', 'ent', 'ism', 'ate', 'iti', 'ous', 'ive', 'ize', 'ion', 'al', 'er', 'ic')
_LONG = lambda table: sorted(table, key=len, reverse=True)
_TWO_L, _THREE_L = _LONG(_TWO), _LONG(_THREE)


def _short_end(w):
    """The word ends in a short syllable, as in hop, trap, bed."""
    n = len(w)
    if n == 2:
        return w[0] in _VOWELS_EN and w[1] not in _VOWELS_EN
    return n > 2 and w[-1] not in 'aeiouywxY' and w[-2] in _VOWELS_EN and w[-3] not in _VOWELS_EN


def english(word):
    w = word.lower().replace('\u2019', "'").strip("'") if word[:1] == "'" else word.lower().replace('\u2019', "'")
    if len(w) <= 2:
        return w
    if w in _FIXED:
        return _FIXED[w]
    w = re.sub('^y|(?<=[aeiouy])y', 'Y', w)
    first = next((p for p in ('gener', 'commun', 'arsen') if w.startswith(p)), '')
    r1 = len(first) if first else _region(w, 0, _VOWELS_EN)
    r2 = _region(w, r1, _VOWELS_EN) if r1 < len(w) else len(w)
    for e in ("'s'", "'s", "'"):
        if w.endswith(e):
            w = w[:-len(e)]
            break
    if w.endswith('sses'):
        w = w[:-2]
    elif w.endswith(('ied', 'ies')):
        w = w[:-2] if len(w) > 4 else w[:-1]
    elif w.endswith('s') and not w.endswith(('us', 'ss')) and re.search('[aeiouy]', w[:-2]):
        w = w[:-1]
    if w in _LEFT:
        return w
    e = next((e for e in ('eedly', 'ingly', 'edly', 'eed', 'ing', 'ed') if w.endswith(e)), '')
    if e in ('eed', 'eedly'):
        if len(w) - len(e) >= r1:
            w = w[:-len(e)] + 'ee'
    elif e and re.search('[aeiouy]', w[:-len(e)]):
        w = w[:-len(e)]
        if w.endswith(('at', 'bl', 'iz')):
            w += 'e'
        elif w.endswith(('bb', 'dd', 'ff', 'gg', 'mm', 'nn', 'pp', 'rr', 'tt')):
            w = w[:-1]
        elif _short_end(w) and r1 >= len(w):
            w += 'e'
    if len(w) > 2 and w[-1] in 'yY' and w[-2] not in _VOWELS_EN:
        w = w[:-1] + 'i'
    e = next((e for e in _TWO_L if w.endswith(e)), '')
    if e and len(w) - len(e) >= r1 and (e != 'ogi' or w[-4:-3] == 'l') and (e != 'li' or w[-3] in 'cdeghkmnrt'):
        w = w[:-len(e)] + _TWO[e]
    e = next((e for e in _THREE_L if w.endswith(e)), '')
    if e and len(w) - len(e) >= r1 and (e != 'ative' or len(w) - 5 >= r2):
        w = w[:-len(e)] + _THREE[e]
    e = next((e for e in _FOUR if w.endswith(e)), '')
    if e and len(w) - len(e) >= r2 and (e != 'ion' or w[-4:-3] in ('s', 't')):
        w = w[:-len(e)]
    if w.endswith('e'):
        if len(w) - 1 >= r2 or len(w) - 1 >= r1 and not _short_end(w[:-1]):
            w = w[:-1]
    elif w.endswith('ll') and len(w) - 1 >= r2:
        w = w[:-1]
    return w.lower()
