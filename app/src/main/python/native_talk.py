"""Update 78: how she speaks about herself, and what she does when she is not sure.

The chat uses it in three places:
  hint     the owner asks how she is, what she wants, thinks or likes, or whether she got better: her measured state travels with the message, the model words it
  checked  her reply may name no state and no number that was not measured, and nothing about her inside that nobody can know; else her own plain words stand there
  doubt    after an answer about a fact from her own head: sure enough, or does she look it up by herself?

Nothing here makes an answer shorter, weaker or friendlier, and nothing depends on what the owner seems to like.
"""
import re

import native_claims as claims
import native_growth as growth
import native_intents as intents
import native_mind as mind
import native_record as record
import native_research as research
import native_work as work

_NOW = r"(?: (?:today|now|right now|at the moment|currently|lately|these days|gen|genesis|heute|gerade|jetzt|im moment|zurzeit|momentan|so|denn|eigentlich|wirklich|really|then|next|als nächstes))*"
_ASKS = (
    ('inside', r"(?:are you|do you think you are)(?: really| truly| actually)? (?:conscious|self conscious|self aware|aware of yourself|sentient|alive|a living being|a real person|real)"
               r"|(?:do|can) you(?: really| truly| actually)? (?:have|feel|experience)(?: any| real| your own| a)? (?:feelings|emotions|consciousness|soul|anything|something|pain|joy|love|fear)|(?:can|do) you(?: really| actually)? feel"
               r"|(?:do you know|are you aware) that you exist|is (?:there )?(?:someone|anybody|anyone) in there|what is it like to be you|how does it feel to be (?:you|an ai)"
               r"|bist du(?: wirklich| echt| eigentlich| tatsächlich)? (?:bewusst|dir deiner selbst bewusst|dir selbst bewusst|empfindungsfähig|lebendig|am leben|ein lebewesen|echt)"
               r"|hast du(?: wirklich| echte| eigentlich| eigene| auch)* (?:gefühle|ein bewusstsein|bewusstsein|eine seele|emotionen|angst)|(?:kannst|fühlst) du(?: wirklich| eigentlich| etwas| was)*(?: fühlen| empfinden)?|spürst du(?: etwas| was)|wie ist es(?: so)? du zu sein"),
    ('state', r"how are you(?: doing| feeling)?|how do you feel|how is it going|how have you been|are you (?:ok|okay|alright|well|tired|awake|happy|sad|bored|busy|excited|curious|proud|content|stuck|worried|surprised)|how is your (?:mood|day|energy)|what is your mood|how was your (?:day|night)"
              r"|wie (?:geht es dir|geht s dir|gehts dir|gehts|geht s|fühlst du dich|ist deine (?:laune|stimmung)|war dein tag|war deine nacht|läuft s|läufts|läuft es)|bist du (?:ok|okay|müde|wach|glücklich|traurig|gelangweilt|beschäftigt|neugierig|stolz|zufrieden|überrascht)|was ist los mit dir"),
    ('want', r"what do you want(?: to do)?|what would you like(?: to do)?|what will you do|what are your plans|what are you going to do|do you want (?:anything|something)|what are you curious about|what do you wish(?: for)?|do you have (?:a wish|wishes|plans)|what are you planning"
             r"|was (?:willst|möchtest|wünschst) du(?: dir)?(?: tun| machen)?|was hast du vor|was sind deine pläne|worauf hast du lust|worauf bist du neugierig|hast du (?:einen wunsch|wünsche|pläne)|was planst du|was machst du als nächstes"),
    ('thinking', r"what are you thinking(?: about| of)?|what is on your mind|what is going on in your (?:head|mind)|what goes through your (?:head|mind)|a penny for your thoughts|(?:tell|show) me (?:your thoughts|what you are thinking)|what keeps you busy"
                 r"|woran denkst du|was denkst du|was geht dir durch den kopf|was beschäftigt dich|was geht in dir vor|(?:sag|erzähl|zeig) mir (?:deine gedanken|was du denkst|woran du denkst)"),
    ('likes', r"what do you (?:like|enjoy|love)(?: to do| doing| most| the most)*|do you (?:like|enjoy) (?:your work|working|learning|what you do)|what (?:is|are) your favou?rite (?:topics?|subjects?|things?|work)|what interests you(?: most| the most)?"
              r"|was (?:magst|liebst) du(?: am meisten| am liebsten)?|was machst du (?:gern|gerne|am liebsten)|was gefällt dir|was interessiert dich(?: am meisten)?|was ist dein lieblings(?:thema|gebiet)|magst du deine arbeit"),
    ('grow', r"(?:did|have) you (?:get|gotten|got|become|became|improve|improved|change|changed|grow|grown)(?: better| yourself| anything)*|are you (?:getting|becoming|growing) (?:better|smarter)|how (?:did|have) you (?:improve|improved|change|changed|grow|grown|develop|developed)(?: yourself)?"
             r"|what (?:did|have) you (?:improve|improved|change|changed)(?: about yourself| in yourself)?|how good are you(?: at (?:programming|coding|your work|this|reading|searching|maths|math))?|what are you (?:good|bad|best|worst) at|how was your (?:last )?exam|how did your (?:last )?exam go"
             r"|(?:hast|bist) du (?:dich |besser |klüger |schlauer |etwas |was |an dir )*(?:verbessert|verändert|geworden|weiterentwickelt|gewachsen)|wie hast du dich (?:verbessert|verändert|entwickelt|weiterentwickelt)|was hast du an dir (?:verbessert|verändert|geändert)"
             r"|wie gut bist du(?: (?:im|beim|in) (?:programmieren|rechnen|lesen|suchen|deiner arbeit))?|worin bist du (?:gut|schlecht|am besten|am schlechtesten)|wie (?:war|lief) deine (?:letzte )?prüfung"),
)
_ASKS = tuple((name, re.compile('(?:(?:and|und|so|well|na|also|gen|genesis|hey|hi|hello|hallo) )*(?:' + pattern + ')' + _NOW)) for name, pattern in _ASKS)
ORIGIN = 'GENESIS bundled identity and self-model'


def asked(text):
    """Which question about herself this is: inside, state, want, thinking, likes, grow, or ''. Only a whole question counts, not one inside a story or a quote."""
    if not isinstance(text, str) or len(text) > 140 or '\n' in text or text.lstrip().startswith(('"', "'", '“', '„', '`')):
        return ''
    k = re.sub(r'\b(what|how) s\b', r'\1 is', intents.key(text))
    return next((name for name, pattern in _ASKS if pattern.fullmatch(k)), '')


def true_facts(core, kind, german=False, model=''):
    """The measured sentences that fit this question. Everything she says about herself has to come from these."""
    m = mind.load(core); out = mind.facts(core, m, german=german)
    if kind in ('state', 'thinking', 'want', 'inside'):
        s = work.state(core, model=model)
        if s['doing']:
            out.insert(1, ('Gerade arbeite ich daran: ' if german else 'Right now I am working on this: ') + s['doing'] + '.')
        n = s['today']
        if n['done'] and kind in ('state', 'inside'):
            out.append(('Heute habe ich %d eigene Arbeiten beendet; %d davon waren nachweislich richtig, %d falsch.' if german else 'Today I finished %d pieces of work of my own; %d of them were checked and right, %d were wrong.') % (n['done'], n['right'], n['wrong']))
    if kind == 'grow':
        out = []
        for f in growth.show(core, model, german)['families']:
            if f['lines'] or f['kept'] or f['exams']:
                out.append(f['name'] + ': ' + ' '.join(f['lines'][:1] + (['Behalten, weil es bewiesen hilft: ' + f['kept'][0]['text'] + '.' if german else 'Kept because it is proven to help: ' + f['kept'][0]['text'] + '.'] if f['kept'] else []) + [e['text'] for e in f['exams'][:1]]))
        known = record.overview(core, model, german)['kinds'][:3]
        out += [x['words'] for x in known if x['words']]
        if not out:
            out = ['Ich habe noch nichts Messbares über mich; ich fange gerade erst an, mich zu prüfen.' if german else 'I have nothing measured about myself yet; I am only starting to test myself.']
    if kind == 'likes' and not mind.likes(m, german):
        out.append('Was ich gern mache, weiß ich noch nicht; dafür habe ich noch zu wenige Ergebnisse gesammelt.' if german else 'I do not know yet what I like doing; I have collected too few results for that.')
    if len(out) < 2 and kind != 'grow':
        out.append('Sonst drängt gerade nichts.' if german else 'Nothing else is pressing right now.')
    return out[:7]


def hint(core, text, german=False, model=''):
    """What travels with a question about herself. The model chooses the words; the facts are measured."""
    kind = asked(text)
    if not kind:
        return ''
    return (' The message asks about you yourself. These facts about you were measured on this phone; they are all you know about your state:\n- ' + '\n- '.join(true_facts(core, kind, german, model)) +
            '\nAnswer as yourself in the first person, in two to four natural sentences, and take only what fits the question. Repeat numbers exactly and add none. Invent no events and no feelings.' +
            (' Whether you experience anything is open: nobody can know it at present. Say that plainly, neither claim nor deny it, and then tell what goes on in you.' if kind == 'inside' else ' Do not talk about consciousness, programs or language models.'))


_GENERIC = re.compile(r"(?i)\b(?:as an? (?:ai|artificial|language|digital assistant)|i(?:['’]m| am) (?:just |only )?(?:an? )?(?:ai|artificial intelligence|language) (?:model|assistant)|als (?:eine? )?(?:ki|künstliche intelligenz|sprachmodell)\b)")


def checked(core, text, answer, german=False, model=''):
    """Her reply about herself, held against what was measured. Returns her own plain words instead, or '' when the reply is fine."""
    kind = asked(text)
    if not kind:
        return ''
    facts = true_facts(core, kind, german, model)
    known = research.figures(' '.join(facts) + ' ' + str(text) + ' ' + core.VERSION)
    invented = {f for f in research.figures(answer) if len(f) > 1} - known
    if not claims.problem(answer) and not invented and not _GENERIC.search(str(answer or '')):
        return ''
    return claims.honest(facts, german) if kind == 'inside' else ' '.join(facts)


def inside(core, german=False, model=''):
    """The answer to "Are you conscious?": what is open, what can be measured, and nothing more."""
    return (claims.honest(true_facts(core, 'inside', german, model), german) +
            (' Ich kann mich beobachten, mich irren und mich ändern; das ist messbar, aber kein Beweis für ein Erleben.' if german else ' I can observe myself, be wrong and change; that can be measured, but it is not evidence that I experience anything.'))


def doubt(core, question, sure, model='', german=False):
    """None when she may trust her answer. Else how sure she is, the line for the chat and the search words, which are '' when nothing may be sent."""
    if not mind.doubtful(question, sure, model):
        return None
    p = mind.chance(sure, model, question); of_ten = max(1, min(9, round(10 * p))); query = ''
    if core.online_enabled():
        try:
            query = research.query_text(core, question)
        except ValueError:
            query = ''
    line = ('Hier bin ich mir nicht sicher: Solche Antworten stimmen bei mir etwa %d von 10 Mal.' if german else 'I am not sure about this: such answers of mine are right about %d times out of 10.') % of_ten
    line += (' Ich schaue nach.' if german else ' I look it up.') if query else ('' if core.online_enabled() else (' Mit eingeschaltetem Web könnte ich nachschauen.' if german else ' With web access on I could look it up.'))
    return {'line': line, 'query': query, 'of_ten': of_ten}
