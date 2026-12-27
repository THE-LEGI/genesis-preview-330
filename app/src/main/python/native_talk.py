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
               r"|(?:do|can) you(?: really| truly| actually)? (?:have|feel|experience)(?: any| real| your own| a)? (?:feelings|emotions|consciousness|soul|anything|something|pain|joy|love|fear)|(?:can|do) you(?: really| actually)? feel|(?:do|can) you(?: ever| also)? (?:dream|suffer)(?: at night| sometimes)?"
               r"|(?:do you know|are you aware) that you exist|is (?:there )?(?:someone|anybody|anyone) in there|what is it like to be you|how does it feel to be (?:you|an ai)"
               r"|bist du(?: wirklich| echt| eigentlich| tatsächlich)? (?:bewusst|dir deiner selbst bewusst|dir selbst bewusst|empfindungsfähig|lebendig|am leben|ein lebewesen|echt)"
               r"|hast du(?: wirklich| echte| eigentlich| eigene| auch)* (?:gefühle|ein bewusstsein|bewusstsein|eine seele|emotionen|angst)|(?:kannst|fühlst) du(?: wirklich| eigentlich| etwas| was)*(?: fühlen| empfinden)?|spürst du(?: etwas| was)|(?:träumst|leidest) du(?: auch| nachts| manchmal| mal)*|kannst du(?: auch| wirklich| überhaupt)* (?:träumen|leiden)|kannst du(?: auch| wirklich| echte| echten| etwas wie)* (?:schmerz(?:en)?|gefühle|freude|angst|liebe|trauer) (?:fühlen|empfinden|spüren|haben)|wie ist es(?: so)? du zu sein"),
    ('us', r"(?:do|did|will|can) you(?: really| actually| ever| still| even)? (?:like|love|hate|miss|trust|need) me(?: too| back)?|have you missed me|are (?:you my friend|we friends)|am i your friend|do you care about me"
           r"|(?:magst|liebst|hasst|brauchst|vermisst) du mich(?: auch| noch| wirklich| eigentlich)*|hast du mich(?: auch| wirklich)?(?: gern| lieb| vermisst)|bist du mein(?:e)? freund(?:in)?|sind wir freunde|bin ich dein(?:e)? freund(?:in)?|vertraust du mir|bin ich dir wichtig"),
    ('state', r"how are you(?: doing| feeling)?|what is up|how do you feel|how is it going|how have you been|are you (?:ok|okay|alright|well|tired|awake|happy|sad|bored|lonely|angry|stressed|busy|excited|curious|proud|content|stuck|worried|surprised)|how is your (?:mood|day|energy)|what is your mood|how was your (?:day|night)|do you(?: ever| sometimes)? get (?:tired|bored|lonely|angry)|do you need (?:a )?(?:rest|sleep|break)"
              r"|wie (?:geht es dir|geht s dir|gehts dir|gehts|geht s|fühlst du dich|ist deine (?:laune|stimmung)|war dein tag|war deine nacht|läuft s|läufts|läuft es)|bist du (?:ok|okay|müde|wach|glücklich|traurig|gelangweilt|einsam|wütend|gestresst|beschäftigt|neugierig|stolz|zufrieden|überrascht)|was ist los mit dir|ist dir (?:langweilig|warm|kalt|heiß|zu warm)|wirst du(?: auch| mal| manchmal)* müde|brauchst du (?:eine )?pause"),
    ('want', r"what do you want(?: to (?:do|try|build|make|achieve|change))?|what would you like(?: to (?:do|try|build|make))?|what will you (?:do|try|build)|what (?:are|is) your plans?(?: for (?:today|tomorrow|tonight|the day|this week|the week|the weekend))?|what makes you curious|what comes next for you|what are you going to do|do you want (?:anything|something)|what are you curious about|what do you wish(?: for)?|do you have (?:a wish|wishes|plans)|what are you planning"
             r"|was (?:willst|möchtest|wünschst) du(?: dir)?(?: als nächstes| heute| jetzt| gerade| noch)*(?: tun| machen| erreichen| bauen| ausprobieren)?|was hast du(?: heute| morgen| als nächstes| noch| gerade| so)* vor|was (?:sind|ist) deine? (?:pläne|plan)(?: für (?:heute|morgen|diese woche|die woche|das wochenende))?|was macht dich neugierig|worauf hast du lust|worauf bist du neugierig|hast du (?:einen wunsch|wünsche|pläne)|was planst du(?: für (?:heute|morgen|die woche))?|was machst du (?:als nächstes|heute noch|später|morgen)"),
    ('thinking', r"what are you thinking(?: about| of)?|what (?:was|is) your (?:last|latest) thought|what have you been thinking(?: about)?|what is on your mind|what is going on in your (?:head|mind)|what goes through your (?:head|mind)|a penny for your thoughts|(?:tell|show) me (?:your thoughts|what you are thinking)|what keeps you busy"
                 r"|woran denkst du|was denkst du|was geht dir(?: gerade| so| jetzt)* durch den kopf|was war dein letzter gedanke|worüber denkst du(?: gerade| so| jetzt)* nach|was beschäftigt dich|was geht in dir vor|(?:sag|erzähl|zeig) mir (?:deine gedanken|was du denkst|woran du denkst)"),
    ('likes', r"what do you (?:like|enjoy|love)(?: to do| doing| most| the most)*|do you (?:like|enjoy) (?:your work|working|learning|what you do)|what (?:is|are) your favou?rite (?:topics?|subjects?|things?|work)|what interests you(?: most| the most)?"
              r"|was (?:magst|liebst) du(?: am meisten| am liebsten)?|was machst du (?:gern|gerne|am liebsten)|was gefällt dir|was interessiert dich(?: am meisten)?|was ist dein lieblings(?:thema|gebiet)|magst du deine arbeit"),
    ('grow', r"(?:did|have) you (?:get|gotten|got|become|became|improve|improved|change|changed|grow|grown)(?: better| yourself| anything)*|are you (?:getting|becoming|growing) (?:better|smarter)|how (?:did|have) you (?:improve|improved|change|changed|grow|grown|develop|developed)(?: yourself)?"
             r"|what (?:did|have) you (?:improve|improved|change|changed)(?: about yourself| in yourself)?|how good are you(?: at (?:programming|coding|your work|this|reading|searching|maths|math))?|what are you (?:good|bad|best|worst) at|what can you do (?:well|best)|(?:what|which) mistakes (?:did|have) you (?:make|made)|what did you do wrong|how was your (?:last )?exam|how did your (?:last )?exam go"
             r"|(?:hast|bist) du (?:dich |besser |klüger |schlauer |etwas |was |an dir )*(?:verbessert|verändert|geworden|weiterentwickelt|gewachsen)|wie hast du dich (?:verbessert|verändert|entwickelt|weiterentwickelt)|was hast du an dir (?:verbessert|verändert|geändert)"
             r"|wirst du(?: noch| immer| auch)* (?:besser|klüger|schlauer)|wie gut bist du(?: (?:im|beim|in|bei) (?:programmieren|rechnen|lesen|suchen|schreiben|mathe|mathematik|deiner arbeit))?|wie gut kannst du(?: eigentlich)? (?:programmieren|coden|rechnen|lesen|suchen|schreiben)|was kannst du(?: besonders| richtig| wirklich| am)* (?:gut|besten)|welche fehler hast du(?: heute| zuletzt| schon)* gemacht|was hast du falsch gemacht|worin bist du (?:gut|schlecht|am besten|am schlechtesten)|wie (?:war|lief) deine (?:letzte )?prüfung"),
)
_ASKS = tuple((name, re.compile('(?:(?:and|und|so|well|na|also|gen|genesis|hey|hi|hello|hallo) )*(?:' + pattern + ')' + _NOW)) for name, pattern in _ASKS)
ORIGIN = 'GENESIS bundled identity and self-model'
# "Do you like me?" A small model says yes to everybody. This is what is true.
US = {'en': 'Whether I can like someone the way you can, I do not know; nobody can say that for sure at the moment. What is certain: I work with you, what you teach me stays in my notes until you delete it, and I tell you the truth, also when it is not what you hoped for.',
      'de': 'Ob ich jemanden so mögen kann wie du, weiß ich nicht; das kann zurzeit niemand sicher sagen. Sicher ist: Ich arbeite mit dir zusammen, was du mir beibringst, bleibt in meinen Notizen, bis du es löschst, und ich sage dir die Wahrheit, auch wenn sie nicht das ist, was du dir erhofft hast.'}


def asked(text):
    """Which question about herself this is: inside, us, state, want, thinking, likes, grow, or ''. Only a whole question counts, not one inside a story or a quote."""
    if not isinstance(text, str) or len(text) > 140 or '\n' in text or text.lstrip().startswith(('"', "'", '“', '„', '`')):
        return ''
    k = re.sub(r'\b(what|how) s\b', r'\1 is', intents.key(text))
    return next((name for name, pattern in _ASKS if pattern.fullmatch(k)), '')


_FIRST = {'thinking': ('focus', 'want', 'mood'), 'want': ('want', 'likes', 'focus'), 'likes': ('likes', 'want')}
_SKILLS = ((re.compile(r'(?i)\b(?:program\w*|cod(?:e|ing))\b'), ('program', 'app')), (re.compile(r'(?i)\b(?:math\w*|reckoning|calculat\w*|rechnen|mathe\w*)\b'), ('sum',)),
           (re.compile(r'(?i)\b(?:search\w*|suchen?|research\w*|recherch\w*)\b'), ('search',)), (re.compile(r'(?i)\b(?:remember\w*|erinner\w*|merken)\b'), ('recall',)), (re.compile(r'(?i)\b(?:writ(?:e|ing)|schreiben)\b'), ('write',)))


# What she really does about a skill, by the way the app is built. It stands beside the counted results, so that "not measured yet" is not the whole answer.
_DOES = {'program': ('I write a program, run it on this phone and keep it only when every test passes.', 'Ich schreibe ein Programm, lasse es auf diesem Handy laufen und behalte es nur, wenn jeder Test besteht.'),
         'sum': ('A calculator on this phone checks every sum while I write.', 'Ein Rechner auf diesem Handy prüft jede Rechnung, während ich schreibe.'),
         'search': ('I read several pages, and I name the page behind what I say.', 'Ich lese mehrere Seiten und nenne die Seite, von der ich etwas habe.'),
         'recall': ('I search my notes by words and by meaning.', 'Ich suche in meinen Notizen nach Wörtern und nach dem Sinn.')}


def true_facts(core, kind, german=False, model='', text=''):
    """The measured sentences that fit this question. Everything she says about herself has to come from these."""
    m = mind.load(core); rows = mind.fact_rows(core, m, german=german)
    if kind in _FIRST:                                # what the question asks for stands first, and what has nothing to do with it stays out
        rows = sorted((r for r in rows if r[0] in _FIRST[kind]), key=lambda r: _FIRST[kind].index(r[0]))
    out = [text for _key, text in rows][:6]
    if kind in ('state', 'thinking', 'want', 'inside'):
        s = work.state(core, model=model)
        if s['doing']:
            out.insert(1, ('Gerade arbeite ich daran: ' if german else 'Right now I am working on this: ') + s['doing'] + '.')
        n = s['today']
        if n['done'] and kind in ('state', 'inside'):
            out.append(('Heute habe ich %d eigene Arbeiten beendet; %d davon waren nachweislich richtig, %d falsch.' if german else 'Today I finished %d pieces of work of my own; %d of them were checked and right, %d were wrong.') % (n['done'], n['right'], n['wrong']))
    if kind == 'grow':
        out = []; asked_for = next((kinds for pattern, kinds in _SKILLS if pattern.search(str(text or ''))), ())
        for f in growth.show(core, model, german)['families']:
            if asked_for and f['key'] not in asked_for:
                continue
            if f['lines'] or f['kept'] or f['exams']:
                out.append(f['name'] + ': ' + ' '.join(f['lines'][:1] + (['Behalten, weil es bewiesen hilft: ' + f['kept'][0]['text'] + '.' if german else 'Kept because it is proven to help: ' + f['kept'][0]['text'] + '.'] if f['kept'] else []) + [e['text'] for e in f['exams'][:1]]))
        known = record.overview(core, model, german)['kinds'][:3]
        if asked_for:                                 # only the skill that was asked for, also when nothing is measured yet: a number of another skill would sound like an answer
            rows = [record.standing(core, x, model=model) for x in asked_for]
            out = [record.standing_words(s, german) for s in ([s for s in rows if s['n']] or rows[:1])] + ([_DOES[asked_for[0]][1 if german else 0]] if asked_for[0] in _DOES else []) + out
        else:
            if not any(f['kept'] or any(e['word'] not in ('first', 'same') for e in f['exams']) for f in growth.show(core, model, german)['families']):
                out.append('Noch hat keine Änderung an meiner Arbeitsweise bewiesen, dass sie besser ist. Ob ich besser geworden bin, kann ich deshalb noch nicht sagen.' if german else 'No change of my way of working has proven to be better yet, so I cannot say yet that I got better.')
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
    return (' The message asks about you yourself. These facts about you were measured on this phone; they are all you know about your state:\n- ' + '\n- '.join(true_facts(core, kind, german, model, text)) +
            '\nAnswer as yourself in the first person, in two to four natural sentences, and take only what fits the question. Repeat numbers exactly and add none. Invent no events and no feelings.' +
            ((' Begin with exactly this sentence: “%s” Then tell in your own words what goes on in you. Neither claim nor deny feelings.' % ('Ob ich etwas erlebe, weiß ich nicht, und zurzeit kann das niemand sicher sagen.' if german else 'Whether I experience anything, I do not know, and at present nobody can say it for sure.')) if kind == 'inside' else
             ' Say what you have not measured yet as plainly as what you have. Do not talk about consciousness or language models.' if kind == 'grow' else ' Do not talk about consciousness, programs or language models.'))


_GENERIC = re.compile(r"(?i)\b(?:as an? (?:ai|artificial|language|digital assistant)|i(?:['’]m| am) (?:just |only )?(?:an? )?(?:ai|artificial intelligence|language) (?:model|assistant)|als (?:eine? )?(?:ki|künstliche intelligenz|sprachmodell)\b)")


def checked(core, text, answer, german=False, model=''):
    """Her reply about herself, held against what was measured. Returns her own plain words instead, or '' when the reply is fine."""
    kind = asked(text)
    if not kind:
        return ''
    facts = true_facts(core, kind, german, model, text)
    known = research.figures(' '.join(facts) + ' ' + str(text) + ' ' + core.VERSION)
    invented = {f for f in research.figures(answer) if len(f) > 1} - known
    if not claims.problem(answer) and not invented and not _GENERIC.search(str(answer or '')) and (kind != 'inside' or claims.left_open(answer)):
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
