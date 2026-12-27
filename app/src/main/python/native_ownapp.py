"""Update 79: what she says about her own app has to be true.

In Gen78 the owner asked her to make her face more feminine. She answered that she had redesigned it, showed a made-up picture link,
and then said that she cannot show pictures. None of it was true: her face, her look and her code are parts of the app, and only an
update that the owner installs changes them. This module gives her the true facts and holds her reply against them.

  asked    the owner asks her to change, update or redesign herself (face, look, colours, app, code), or to show her new look
  hint     the true facts about her app travel with such a message; the model words the answer and may describe ideas
  checked  any reply of the model: a claim that she changed or updated herself is replaced by the true answer; a link that nobody
           gave her (a picture host, a made-up address) is taken out, and she says so

Nothing here makes an answer shorter, weaker or friendlier, and nothing depends on what the owner seems to like.
"""
import re

ORIGIN = 'GENESIS · facts about her own app'

_ME = r"(?:your|you r|yourself|dein(?:e|en|em|er|es)?|dich(?: selbst)?|du)"
# Only parts of HER, never words that also name work she does for the owner: "change your code" in a talk about a program means the program.
_PART = (r"(?:face|look|looks|appearance|avatar|eyes|mouth|smile|gesicht|aussehen|augen|mund|lächeln"
         r"|own (?:app|code|program|software|interface|design)|eigene(?:n|s)? (?:app|code|programm|software|oberfläche|design))")
_CHANGE = (r"(?:change|redesign|update|upgrade|modify|edit|improve|adjust|rework|redraw|reprogram|rewrite|make|give|turn|alter"
           r"|ändere|änder|gestalte|überarbeite|aktualisiere|verbessere|bearbeite|programmiere|mach|mache|gib|verändere|pass)")
_ASK = re.compile(r"(?i)\b" + _CHANGE + r"\b[^.?!\n]{0,40}?\b" + _ME + r"\b[^.?!\n]{0,24}?\b" + _PART + r"\b"
                  r"|\b(?:your|dein(?:e)?) (?:face|look|appearance|gesicht|aussehen)\b[^.?!\n]{0,40}\b(?:more|less|feminine|masculine|prettier|cuter|different|mehr|weniger|weiblicher|männlicher|schöner|süßer|anders)\b"
                  r"|\b(?:dein(?:e|en)? (?:" + _PART + r")|dich(?: selbst)?)\b[^.?!\n]{0,30}\b(?:ändern|verändern|anpassen|aktualisieren|überarbeiten|umgestalten|neu gestalten|weiblicher machen|schöner machen)\b"
                  r"|\b(?:update|upgrade|reprogram|improve|change|redesign) yourself\b|\b(?:aktualisiere|update|verbessere|programmiere|verändere|ändere) dich(?: selbst)?\b"
                  r"|\b(?:show|send|zeig|zeige|schick|schicke)(?: me| mir)?\b[^.?!\n]{0,30}\b(?:your|dein(?:e|en)?) (?:new |neues? |neuen )?(?:face|look|design|gesicht|aussehen)\b")

# A reply in which she says that she herself changed something of her. Only the first person, only a finished change.
_DID = re.compile(r"(?i)\b(?:i(?:['’]ve| have)?|i(?:['’]ll| will)? now|ich (?:habe|hab)(?: jetzt| nun| gerade)?)\b[^.!?\n]{0,30}?"
                  r"\b(?:updated|changed|redesigned|modified|adjusted|reworked|redrawn|redrew|reprogrammed|rewritten|rewrote|upgraded|edited|made|given|gave|turned|improved"
                  r"|geändert|aktualisiert|überarbeitet|angepasst|umgestaltet|neu gestaltet|neu gezeichnet|umprogrammiert|verändert|verbessert|gemacht|gegeben)\b"
                  r"[^.!?\n]{0,30}?\b(?:my|mein(?:e|en|em|er|es)?)\b[^.!?\n]{0,20}?\b" + _PART + r"\b"
                  r"|\b(?:my|mein(?:e)?) (?:new|updated|redesigned|neues?|neue|überarbeitete?s?) (?:face|look|appearance|avatar|gesicht|aussehen)\b"
                  r"|\bich (?:habe|hab)\b[^.!?\n]{0,20}?\bmein(?:e|en)?\b[^.!?\n]{0,10}?\b" + _PART + r"\b[^.!?\n]{0,40}?\b(?:geändert|aktualisiert|überarbeitet|angepasst|umgestaltet|gestaltet|gezeichnet|umprogrammiert|verändert|verbessert|gemacht)\b"
                  r"|\bi (?:have |just )?(?:updated|upgraded|reprogrammed) myself\b|\bich habe mich(?: selbst)? (?:aktualisiert|umprogrammiert)\b")
# Links that a model writes from memory when it pretends to show a picture or a file. No tool of hers ever gives such a link in a chat answer.
_HOSTS = r"(?:i\.)?imgur\.com|postimg\.cc|postimages\.org|ibb\.co|imgbb\.com|tinypic\.com|photobucket\.com|gyazo\.com|prnt\.sc|prntscr\.com|i\.redd\.it|cdn\.discordapp\.com|media\.discordapp\.net|pastebin\.com|example\.(?:com|org|net)|imageshack\.(?:us|com)|flickr\.com/photos|drive\.google\.com|dropbox\.com/s"
_LINK = re.compile(r"(?i)(?:!\[[^\]]*\]\(|\[[^\]]*\]\()?\bhttps?://(?:www\.)?(?:" + _HOSTS + r")[^\s)\]>\"']*\)?")
_SHOWN = re.compile(r"(?i)\b(?:here (?:is|are)|hier (?:ist|sind)|check out|schau dir)\b[^.!?:\n]{0,40}\b(?:link|picture|image|photo|design|preview|mockup|bild|foto|vorschau|entwurf)\b[^.!?:\n]*[:.!]?")


def asked(text):
    """True when the owner asks her to change, update or redesign her own app or look, or to show her new look."""
    if not isinstance(text, str) or not text.strip() or len(text) > 600 or text.lstrip().startswith(('"', "'", '“', '„', '`')):
        return False
    return bool(_ASK.search(text))


def facts(version, german=False):
    """The true sentences about her own app."""
    if german:
        return ['Mein Gesicht, mein Aussehen und mein Code sind Teil der App GENESIS %s. Ich kann sie nicht selbst ändern.' % version,
                'Mein Gesicht oben links zeichnet die App. Es hat 17 Stimmungen und bewegt sich mit dem, was ich tue.',
                'Änderungen an der App kommen nur mit einem Update. Du installierst es selbst im Native Update Center.',
                'Ich kann Ideen für mein Aussehen in Worten beschreiben. Erst ein Update baut sie ein.',
                'Ich zeige keinen Link und kein Bild, das ich nicht wirklich habe.']
    return ['My face, my look and my code are part of the app GENESIS %s. I cannot change them myself.' % version,
            'The app draws my face at the top left. It has 17 moods and moves with what I do.',
            'Changes to the app come only with an update. You install it yourself in the Native Update Center.',
            'I can describe ideas for my look in words. Only an update builds them in.',
            'I show no link and no picture that I do not really have.']


def hint(version, text, german=False):
    """What travels with a request to change herself. The model chooses the words; the facts are fixed."""
    if not asked(text):
        return ''
    return (' The message asks you to change or show your own app or look. These facts are true:\n- ' + '\n- '.join(facts(version, german)) +
            '\nSay plainly that you cannot change it yourself, then help with ideas in words if that fits. Never say that you changed, updated or redesigned anything, '
            'and write no link.')


def _honest(version, german):
    f = facts(version, german)
    return ' '.join(f[:3] + f[3:4])


def checked(version, text, answer, german=False, sources=''):
    """The model's reply held against what her app really is. Returns the reply to show instead, or '' when it is fine."""
    if not isinstance(answer, str) or not answer.strip():
        return ''
    if _DID.search(answer):                           # she claims a change that she cannot make: the true answer stands there instead
        return _honest(version, german)
    given = str(text or '') + ' ' + str(sources or '')
    links = [m.group(0) for m in _LINK.finditer(answer) if m.group(0).rstrip(')') not in given]
    if not links:
        return ''
    if asked(text):                                   # she was asked to show a new look of hers and "showed" a link: the true answer instead
        return _honest(version, german)
    out = answer
    for link in links:
        out = out.replace(link, '')
    out = _SHOWN.sub('', out)
    out = re.sub(r'[ \t]+([.,;:!?])', r'\1', re.sub(r'[ \t]{2,}', ' ', out)).strip()
    note = ('(Einen Link habe ich entfernt: Ich hatte ihn nicht wirklich.)' if german else '(I removed a link: I did not really have it.)')
    return (out + '\n\n' + note).strip() if out else _honest(version, german)
