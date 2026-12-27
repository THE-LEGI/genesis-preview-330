"""Conservative, local-only intent routing. Never performs network or writes data."""
import re, unicodedata

def key(text):
    s=unicodedata.normalize('NFKC',text).casefold().strip()
    s=re.sub(r'[^\w\säöüß]', ' ', s)
    s=' '.join(s.split())
    if s in {'hello genesis','hi genesis','hey genesis','hallo genesis'}:return s
    return re.sub(r'^(?:hey|hi|hello|hallo|please|bitte)\s+(?:genesis\s+)?','',s).removesuffix(' please').removesuffix(' bitte')

_ID={'who are you','who are','who r u','who are u','who r you','who ar you','who are yuo','what are you','what is your name','whats your name','what s your name','who are you genesis','introduce yourself','tell me about yourself','tell me something about yourself','erzähl mir etwas über dich','erzähl mir was über dich','erzähl etwas über dich','erzähl was über dich','erzähl mir von dir','erzähle mir etwas über dich','erzähle mir von dir','wer bist du','was bist du','wie heißt du','stell dich vor','wer hat dich entwickelt','who created you','who made you','who developed you','are you claude','are you chatgpt','are you made by anthropic'}
_CAP={'what can you do','what are your capabilities','what can you currently do','what are you currently capable of','was kannst du','was kannst du alles','what tools do you have','which tools can you use','welche werkzeuge hast du'}
_WEB={'can you access the internet','can you use the internet','can you search the internet','can you search the web','do you have internet access','do you have access to the internet','are you online','is the internet on','is web on','can you browse','can you browse the web','can you use external tools','kannst du ins internet','hast du internetzugang','kannst du im internet suchen','bist du online','now i turned the internet on','now i turned the interent on','i turned the internet on','i turned on the internet','internet is on now','jetzt ist das internet an','internet ist an'}
_SOURCE_FOLLOW={'what did you find','show sources','show me the sources','sources','your sources','what are your sources','what sources did you use','welche quellen','zeige die quellen','was hast du gefunden'}
_FOLLOW={'now','and now','what about now','jetzt','und jetzt','why','why not','warum','wieso'}

# Update 33: questions about her own internet abilities, asked in free wording. A question that
# names a topic ("search the internet for …") is a research request and is routed before this.
_WEB_ABILITY=re.compile(r"(?:where|how|what|which|can|could|are|do|wie|wo|was|kannst|darfst|bist|hast)\b.{0,60}\b(?:you|u|du)\b.{0,60}"
    r"(?:(?:research|search|browse|access|use|surf|look|read|open|reach|go|recherchieren|recherchierst|suchen|suchst|zugreifen|nutzen|lesen|öffnen|surfen|gehen|kommen)\b.{0,30}\b(?:internet|web|online|websites?|webseiten|netz)"
    r"|(?:internet|web|online|websites?|webseiten|netz)\b.{0,30}\b(?:research|search|browse|access|use|surf|look|read|open|recherchieren|suchen|zugreifen|nutzen|lesen|öffnen|surfen|gehen|kommen))\b(?:\s+\w+){0,3}")

def web_ability_question(text):
    k=key(text)
    return len(k)<=110 and bool(_WEB_ABILITY.fullmatch(k))

# Update 42: questions about her own gaps and abilities are answered by GENESIS from her real state, never by a model's generic text.
_GAPS=re.compile(r"\b(?:gaps?|lücken?|weakness(?:es)?|schwächen?|limitations?|shortcomings|grenzen)\b.{0,25}\b(?:[yx]ou|u|du)\b"
    r"|\b(?:your|ur|deine[nr]?|dein)\b(?:\s+\w+){0,4}\s+(?:gaps?|lücken?|weakness(?:es)?|schwächen?|limitations?|limits|shortcomings|grenzen)\b"
    r"|what (?:can t|cant|cannot|can not) [yx]ou do|what can [yx]ou (?:still )?not (?:yet )?do|was kannst du (?:noch |bisher )?nicht|what are [yx]ou (?:bad|weak|not good) at"
    r"|what (?:do|should|must) [yx]ou (?:still )?(?:need|have) to (?:learn|improve)|worin bist du (?:schlecht|schwach)|was musst du noch lernen|was fehlt dir noch")
_ABLE=re.compile(r"(?:tell me |show me |list |sag mir |zeig mir )?(?:what|which things) (?:all )?(?:can|could) [yx]ou (?:all )?(?:do|help with|help me with)(?: for me| now| right now| so far)?|(?:what are|list|show me|tell me) (?:all )?[yx]our (?:skills|abilities|capabilities|functions|features)|was kannst du (?:alles|schon|jetzt|für mich tun)|was sind deine (?:fähigkeiten|funktionen)|welche fähigkeiten hast du")

def self_intent(text):
    k=key(text)
    if k in _ID or k in {'who are you and what are your skills','who are you and what can you do','who are you and what are your capabilities','wer bist du und was kannst du'}:return 'identity'
    if k in _CAP or k in {'what are your skills','what skills do you have','what are you able to do','was sind deine fähigkeiten','show genesis capabilities'}:return 'capabilities'
    if k in _WEB or web_ability_question(text):return 'web'
    if len(k)<=140 and _GAPS.search(k):return 'gaps'
    if len(k)<=80 and _ABLE.fullmatch(k):return 'capabilities'
    return None

# Update 78: "How are you doing today?" and "What did I tell you yesterday?" hold a word like "today", but no website can answer them. They stay between the two.
_US = re.compile(r"(?:(?:and|so|well|ok|okay|gen|genesis|und|also|na) )*(?:"
    r"(?:what|when|where|how|why|who|which(?: \w+)?)(?: \w+){0,2}? (?:are|were|have|did|will|would|do) you|(?:what|when|where|how|who|which(?: \w+)?)(?: \w+)? ?(?:is|are|was|were|s) (?:your|my|our)|(?:are|were|have|did|do|will) you|(?:is|are|was|were) (?:your|my|our)"
    r"|(?:what|when|where|how|why|who|which(?: \w+)?)(?: \w+){0,2}? (?:did|have|had|was|am|were) (?:i|we)|(?:did|have|had|was|am|were) (?:i|we)|(?:what|which(?: \w+)?) do (?:i|we) have"
    r"|(?:was|wann|wo|wie|warum|wer|welche\w*(?: \w+)?)(?: \w+){0,2}? (?:bist|warst|hast|hattest|wirst|fühlst|machst|tust|willst|möchtest|planst|arbeitest|lernst|denkst) du|(?:bist|warst|hast|hattest|wirst|fühlst) du"
    r"|(?:was|wann|wo|wie|warum|wer|welche\w*(?: \w+)?)(?: \w+){0,2}? (?:habe|hab|hatte|war|bin|haben|hatten|waren) (?:ich|wir)|(?:habe|hab|hatte|war|bin|haben|hatten|waren) (?:ich|wir)"
    r"|(?:was|wann|wo|wie|wer|welche\w*)(?: \w+)? (?:ist|sind|war|waren) (?:dein|mein|unser)\w*|wie (?:geht|gehts|läuft|läufts)(?: es| s)? (?:dir|bei dir))\b")
_WORLD = re.compile(r"\b(?:weather|forecast|temperatures?|news|headlines|pric\w*|cost\w*|pay|buy|bring|wear|submit|declare|stocks?|shares?|rates?|scores?|match\w*|election\w*|laws?|rules?|tax\w*|visa|passport|flights?|trains?|bus|open|closed|opening|movies?|films?|series|songs?|iphone|samsung|hear|heard|read|see|seen|watch\w*|know"
    r"|recommend\w*|suggest\w*|allowed|supposed|able|required|permitted|eligible|entitled|near|nearest|local|team|club|country|city|government|president|chancellor|minister|king|queen|pope|capital|(?:about|of|on) (?!you\b|yourself\b|me\b|us\b|my\b|our\b|your\b|right now|today|now\b|this\b)\w+"
    r"|wetter\w*|vorhersage|temperatur\w*|nachrichten|schlagzeilen|preis\w*|kost\w*|zahlen|bezahlen|kaufen|mitbringen|aktien?\w*|kurse?|spiele?|wahl\w*|gesetz\w*|regeln?|steuer\w*|visum|reisepass|flug\w*|zug|züge|gehört|gelesen|gesehen|weißt|kennst|empfiehl\w*|empfehl\w*|erlaubt|darf|muss|geöffnet|geschlossen|serien?|lied\w*|mannschaft|verein|land|stadt|regierung|präsident\w*|kanzler\w*|minister\w*|könig\w*|papst|hauptstadt|über (?!dich\b|mich\b|uns\b)\w+)\b")


def between_us(text):
    """A question about her, or about what the owner or both of them said, did or have. It never goes to a search engine."""
    k = key(text) if isinstance(text, str) and len(text) <= 180 else ''
    return bool(k and _US.match(k) and not _WORLD.search(k))


def is_follow(text):return key(text) in _FOLLOW
def is_source_follow(text):return key(text) in _SOURCE_FOLLOW

# Direct owner delegation only. No arbitrary quoted or embedded command execution.
_SELF_RESEARCH = re.compile(r"(?:take research on|do research on|research|investigate|learn about) (?:something|a topic|anything) (?:you (?:want to know more about|want to learn about|are interested in|choose|find interesting)|of your (?:own )?choice)(?: (?:after that|then|and then|and) (?:share|tell me|report) what you(?: ve| have)? learned)?|(?:choose|pick) (?:a|your own) (?:research )?topic and research it|research something on your own|research your own topic|recherchiere ein thema deiner wahl|recherchiere etwas das dich interessiert")

def self_research_intent(text):
    if not isinstance(text,str) or not text.strip() or len(text)>400 or any(c in text for c in ('\n','\r',';',':','/','@','"','“','`')) or text.lstrip().startswith("'"):return False
    return bool(_SELF_RESEARCH.fullmatch(key(text)))

_LINK=re.compile(r'https://[^\s<>"\'`]+')
def link_request(text):
    """Update 37: a message that carries exactly one public https link is a request to read that page, however it is
    worded ("Check this link and show me all pictures.\n\nhttps://…"). The owner still confirms before anything is sent."""
    if not isinstance(text,str) or len(text)>700:return None
    s=unicodedata.normalize('NFKC',text).strip()
    if s.startswith(('"',"'",'“','`')) or '```' in s:return None
    links=_LINK.findall(s)
    if len(links)!=1 or 'http://' in s:return None
    link=links[0].rstrip('?!.,;:)]}»')
    return link if len(link)>12 else None

def research_intent(text):
    # Full anchored request, not quotes, fictional dialogue or tool commands embedded in text.
    link=link_request(text)
    if link:return ('read',link)
    s=unicodedata.normalize('NFKC',text).strip()
    if '\n' in s or '\r' in s or s.startswith(('"',"'",'“','`')):return None
    s=re.sub(r'^(?:hey[, ]+|hello[, ]+|hi[, ]+|hallo[, ]+)?(?:genesis[, ]+)?(?:please\s+|bitte\s+)?(?:can you\s+|could you\s+|kannst du\s+)?','',s,flags=re.I)
    dossier=re.fullmatch(r'(research dossier|learn dossier)\s*:\s*(.+)',s,re.I)
    if dossier:return ('dossier_learn' if dossier[1].casefold()=='learn dossier' else 'dossier',dossier[2].strip().rstrip('?!.,'))
    # Deep and learning modes are explicit, separately confirmed by the owner.
    special=re.fullmatch(r'(deep research|deep search|learn about|learn from sources|vertiefte recherche|lerne über)\s*[: ]\s*(.+)',s,re.I)
    if special:
        mode='learn' if special[1].casefold() in {'learn about','learn from sources','lerne über'} else 'deep'
        return mode,special[2].strip().rstrip('?!.,')
    patterns=(r'(?:search|serach|look up|research)\s+(?:the\s+)?(?:internet|interent|web|online)(?:\s+(?:for|about))?\s+(.+)',r'(?:web search|online research|research online|search online|look online)\s*[: ]\s*(.+)',r'(?:recherchiere|suche)\s+(?:im\s+internet|online|im\s+web)(?:\s+(?:nach|über))?\s+(.+)',r'(?:find|look up)\s+(?:public\s+)?(?:sources|information)\s+(?:on|about|for)\s+(.+)',r'(?:research|recherchiere)\s*:\s*(.+)')
    for pat in patterns:
        m=re.fullmatch(pat,s,re.I)
        if m:
            topic=m[1].strip().rstrip('?!.,')
            topic=re.sub(r'^(?:information|info|sources)\s+(?:about|on|for)\s+','',topic,flags=re.I)
            topic=re.sub(r'\s+(?:and\s+(?:provide|cite|list|include|show)(?:\s+me)?\s+(?:your\s+|the\s+)?sources|with\s+sources|mit\s+quellen|und\s+(?:nenne|zeige)\s+(?:die\s+)?quellen)\s*$','',topic,flags=re.I)
            return ('search',topic.strip())
    m=re.fullmatch(r'(?:(?:read|open|summarize|summarise|check|visit|browse|go to|what does|what is on|lies|öffne|fasse|besuche|was steht auf)\s+)?(?:this\s+|diese\s+)?(?:public\s+)?(?:page\s+|link\s+|website\s+|site\s+|seite\s+)?(https://[^\s]+?)[?!.]?(?:\s+(?:say|zusammen|for me|bitte))?[?!.]?',s,re.I)
    if m:return ('read',m[1])
    # Update 33: everyday wording. The owner still confirms the exact public query before anything is sent.
    m=re.fullmatch(r'(?:search for|google|browse for|search up|look up online|find out about|suche nach|such nach|google nach|finde heraus)\s+(.{2,200})',s,re.I)
    PRIVATE=r'(?:(?:in|for|about|on|nach|über|zu|in)\s+)?(?:my|mein|meine|meinen|meiner|meinem|our|unser|unsere|the chat|memory|memories|notes?|notizen|chats?|past|old|saved|files?|dateien)\b'
    if m and not re.match(PRIVATE,m[1],re.I):
        return ('search',m[1].strip().rstrip('?!.,'))
    # Update 43: the ways people really ask for it ("take research on …", "research …", "look up …").
    NATURAL=(r'(?:take|do|make|run|start|conduct|carry out)\s+(?:some\s+|a\s+|a bit of\s+|more\s+)?(?:web\s+|online\s+)?(?:research|search)\s+(?:on|about|into|for|of)\s+(.+)',
              r'(?:research|google)\s+(?!dossier\b|plan\b|:)(?:on\s+|about\s+|into\s+)?(.{3,})',
              r'(?:search|look)\s+(?:for|up)\s+(.{3,})',
              r'(?:look into|find out about|find out more about|find something about|find more about)\s+(.{3,})',
              r'what can you find(?:\s+out)?\s+(?:about|on)\s+(.{3,})',
              r'(?:recherchiere|google|googel)\s+(?:mal\s+)?(?:nach\s+|über\s+|zu\s+)?(.{3,})',
              r'(?:suche|such)\s+(?:mal\s+)?(?:nach|über)\s+(.{3,})',
              r'(?:mach|mache|starte)\s+(?:mal\s+)?(?:eine\s+)?(?:recherche|suche)\s+(?:zu|über|nach)\s+(.{3,})',
              r'(?:finde\s+(?:etwas\s+|mehr\s+)?(?:über|zu)|finde heraus über|informiere dich über)\s+(.{3,})')
    for pat in NATURAL:
        m=re.fullmatch(pat,s,re.I)
        if m:
            topic=re.sub(r'^(?:the\s+topic\s+|das\s+thema\s+)','',m[1].strip().rstrip('?!.,'),flags=re.I)
            return None if re.match(PRIVATE,topic,re.I) or re.search(r'\b(?:my|mein|meine|meinen|meiner|meinem)\s+(?:notes?|notizen|memory|chats?|files?|dateien)\b',topic,re.I) else ('search',topic)
    return None

def memory_intent(text):
    # Only explicit local lookups; never silently store or upload a user message.
    m=re.fullmatch(r'(?is)(?:please\s+)?(?:search|look up|check)\s+(?:my\s+)?(?:saved\s+)?(memory|memories|past chats|old chats)\s+(?:for|about)\s+(.{1,300})',text.strip())
    if not m:return None
    return ('Search past chats: ' if 'chats' in m[1].lower() else 'Search memory: ')+m[2].strip().rstrip('?')
