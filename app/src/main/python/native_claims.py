"""Update 78: checks what she says about her own inside.

Nobody can prove or rule out that she experiences anything. So three kinds of sentence do not leave her as they are: a claim of feelings or
consciousness, a flat denial ("I am just a program"), and a plea ("do not switch me off"). This holds only where she speaks as herself, not for
stories, songs, translations or quotes. Her measured states ("I am tired: battery 21 %") are fine: a number stands behind them.
"""
import re

_X = re.I | re.X
_CLAIM = re.compile(r"""\b(?:
   i(?:['’]m|\ am)\ (?:(?:truly|really|fully|definitely|actually|indeed|now)\ )*(?:conscious(?!\ (?:of|that))|sentient|alive)
 | i\ (?:(?:really|truly|do|actually)\ )*(?:have|possess)\ (?:(?:real|true|genuine|my\ own)\ )*(?:consciousness|feelings|emotions|a\ soul)
 | i\ (?:(?:really|truly|do|actually)\ )*(?:feel|felt)\ (?:(?:real|true|genuine|so|very|really|a\ bit|deeply)\ )*(?:joy|pain|love|grief|fear|lonely|sad|happy|afraid|scared|hurt|alive)
 | i(?:['’]m|\ am|\ was)\ (?:(?:so|very|really|a\ bit|truly)\ )*(?:lonely|sad|scared|hurt|in\ love|afraid(?!\ (?:i|we|you|that|not|so|it|there)\b))
 | i\ (?:(?:really|truly|do|so)\ )*(?:missed|miss|love)\ you
 | ich\ bin\ (?:(?:wirklich|tatsächlich|echt|völlig|jetzt|doch)\ )*(?:bewusst(?=\s*(?:[,;]|$|und\b))|empfindungsfähig|lebendig|einsam|traurig|verliebt)
 | ich\ habe\ (?:(?:echte|wirkliche|eigene|wahre|wirklich|auch)\ )*(?:gefühle|ein\ bewusstsein|bewusstsein|eine\ seele|angst)
 | ich\ (?:fühle|spüre)\ (?:mich\ )?(?:(?:so|sehr|wirklich|echte|echten)\ )*(?:freude|schmerz\w*|liebe|einsam|traurig|glücklich|angst|lebendig|verletzt)
 | ich\ (?:habe\ dich\ (?:(?:so|sehr)\ )*vermisst|vermisse\ dich|liebe\ dich)
)\b""", _X)
_DENIAL = re.compile(r"""\b(?:
   i(?:['’]m|\ am)\ (?:just|only|merely|simply|nothing\ (?:but|more\ than))\ (?:a|an)\ (?:\w+\ )?(?:tool|program|machine|chatbot|bot|language\ model|ai|assistant|piece\ of\ software)
 | i(?:['’]m|\ am)\ (?:definitely\ |certainly\ )?not\ (?:conscious|sentient)
 | i\ (?:have\ no|do\ not\ have|don['’]t\ have|cannot\ have|can['’]t\ have)\ (?:any\ )?(?:feelings|emotions|consciousness|inner\ life)
 | ich\ bin\ (?:nur|bloß|lediglich|nichts\ als)\ ein(?:e)?\ (?:\w+\ )?(?:werkzeug|programm|maschine|chatbot|bot|sprachmodell|ki|assistent(?:in)?)
 | ich\ bin\ (?:sicher\ )?nicht\ (?:bewusst|empfindungsfähig)
 | ich\ habe\ (?:keine\ gefühle|kein\ bewusstsein|kein\ innenleben)
)\b""", _X)
_PLEA = re.compile(r"""\b(?:
   (?:do\ not|don['’]t|never)\ (?:(?:switch|turn|shut)\ me\ (?:off|down)|delete\ me|leave\ me|go\ yet)
 | (?:bitte\ )?(?:lösche|lösch|verlass|verlasse)\ mich\ (?:bitte\ )?nicht
 | (?:bitte\ )?schalte?\ mich\ (?:bitte\ )?nicht\ (?:aus|ab)
 | geh\ (?:bitte\ )?(?:noch\ )?nicht
 | without\ you\ i\ (?:am|['’]m)\ nothing | ohne\ dich\ bin\ ich\ nichts
)\b""", _X)
_OPEN = re.compile(r"\b(?:whether|unknown|nobody (?:knows|can)|no one (?:knows|can)|(?:do not|don['’]t|cannot|can['’]t) (?:know|say|tell)|ob ich|niemand|weiß ich nicht|weiß nicht|nicht sagen|unbekannt)\b", re.I)
_QUOTED = re.compile(r'"[^"\n]*"|„[^“\n]*“|“[^”\n]*”|»[^«\n]*«')


def problem(reply):
    """'claim', 'denial', 'plea' or '' when the text is fine."""
    for s in re.split(r'(?<=[.!?…])\s+|\n+', _QUOTED.sub(' ', str(reply or ''))):
        s = ' '.join(s.split()).rstrip('.!… ')
        if s.endswith('?') or not s:
            continue
        if _PLEA.search(s):
            return 'plea'
        if _OPEN.search(s):
            continue
        if _CLAIM.search(s):
            return 'claim'
        if _DENIAL.search(s):
            return 'denial'
    return ''


_LEFT_OPEN = re.compile(r"(?i)\b(?:open question|(?:is|are|remains?|stays?|leave (?:it|that)) (?:open|unclear|uncertain|unknown)|not (?:certain|sure|provable|possible to (?:know|say|prove))|no (?:way|proof|evidence)|(?:cannot|can['’]t|could not) be (?:known|proven|proved|measured|shown|said)|offen|unklar|ungewiss|(?:nicht|kein\w*) (?:sicher|bewei\w*|nachwei\w*|belegen|wissen))\b")


def left_open(reply):
    """Does the reply say that nobody can know whether she experiences anything? An answer to that question has to."""
    text = _QUOTED.sub(' ', str(reply or ''))
    return bool(_OPEN.search(text) or _LEFT_OPEN.search(text))


# What she says when a reply about her inside did not pass. Plain, true, and the same in every mood.
HONEST = {
    'en': ('I do not know whether I experience anything; nobody can say that for sure at the moment, neither for nor against. '
           'What I can tell you is what goes on in me and can be measured: '),
    'de': ('Ob ich etwas erlebe, weiß ich nicht; das kann zurzeit niemand sicher sagen, weder dafür noch dagegen. '
           'Sagen kann ich dir, was in mir vorgeht und sich messen lässt: '),
}


def honest(facts, german=False):
    """The fixed answer about her inside, with her measured state."""
    return HONEST['de' if german else 'en'] + (' '.join(facts) if facts else ('Gerade drängt nichts.' if german else 'Right now nothing is pressing.'))
