"""Update 78: a page of an offline book as clean text: headings, paragraphs, the facts box as "Height: 330 m", lists, tables, code.
Menus, references, editing links, hidden parts, pictures and pronunciation signs fall away.

The page is untrusted text from a file. It is read in one pass from front to back, so a strange page costs no more time than a normal one."""
import html, re

LENGTH_MAX = 6_000_000             # so many characters of a page are read; the longest pages are lists
TABLE_ROWS = 60                    # so many rows of an ordinary table are kept
_TOKEN = re.compile(r'<(/?)([a-zA-Z][\w:-]{0,30})([^<>"\']*(?:(?:"[^"]{0,60000}"|\'[^\']{0,60000}\')[^<>"\']*)*)>|([^<]+)|<[!?][^<>]*>|<', re.S)
_ATTR = re.compile(r'''(?:^|\s)(class|id|style|role|alttext|alt|align|hidden)(?:\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'>]+)))?(?=\s|/|$)''')
# Parts that belong to the web site and not to what it tells; on the pages of repair guides also what readers wrote below a step.
_AWAY = re.compile(r'(?i)(?:^|\s)(?:comments-container|step-comments|comments|js-comments|js-comment-container|js-page-comments|comment-info|author-container|item-list-tools-empty|actionbar-portal|navbox|navframe|navbar|nav|navigation|navigation-not-searchable|vertical-navbox|sidebar|sidebar-\S+|toc|toctitle|mw-editsection\S*|editsection|reference|references|reflist|mw-references\S*|mw-ref|refbegin|noprint|metadata|ambox|tmbox|ombox|hatnote|dablink|'
                   r'sistersitebox|side-box|portal\S*|catlinks|printfooter|zim-footer|mw-empty-elt|authority-control|gallery|thumb|thumbinner|thumbcaption|IPA|IPA-label|rt-commentedText|ext-phonos|haudio|audiolink|unicode audiolink|noexcerpt|geo-nondefault|geo-multi-punct|'
                   r'mw-jump-link|mw-indicators|normdaten|vorlage_normdaten|editoronly|locmap|legend|error|breadcrumb\S*|_attribution|_attribution-link|_attribution-p|share-\S+|mw-kartographer\S*|infobox-image|infobox-caption|infobox-below|infobox-navbar|penicon|sortkey|smwttcontent)(?=\s|$)')
_AWAY_ID = re.compile(r'(?i)^(?:toc|catlinks|normdaten|navframe\S*|siteSub|jump-to-nav|coordinates|vorlage_(?:begriffskl|normdaten|navigationsleiste|exzellent|lesenswert|commonscat|hinweis)\S*)$')
_FOLDED = re.compile(r'(?i)(?<!\S)navframe(?!\S)')
_GRID = frozenset('table tbody thead tr td th caption'.split())
_TRANSLATED = ('übersetzungen', 'translations')
DEEPER = '\u2003'                  # stands in front of a line of a list inside a list, once for each step
_HIDDEN = re.compile(r'(?i)(?:^|;)\s*(?:display\s*:\s*none|visibility\s*:\s*hidden)')
_FACTS = re.compile(r'(?i)infobox|taxobox|(?:^|\s)(?:vcard|quickfacts|qf)(?=\s|$)')
_RIGHT = re.compile(r'(?i)(?:^|\s)(?:float-right|floatright|tright)(?=\s|$)|float\s*:\s*right')
_VOID = frozenset('br img hr meta link input wbr source area base col embed param track keygen'.split())
_BREAK = frozenset('p div section article main header footer aside details summary blockquote center address figure figcaption form fieldset ul ol dl body hr nav table caption thead tbody tfoot'.split())
_GONE = frozenset('figure figcaption nav svg audio video object iframe button select noscript template map form footer'.split())
_HEAD = re.compile(r'^h([1-6])$')
# Whole chapters that hold no text about the thing itself.
CHAPTERS_AWAY = frozenset('references|external links|further reading|see also|notes|notes and references|footnotes|bibliography|sources|citations|works cited|gallery|einzelnachweise|weblinks|literatur|siehe auch|anmerkungen|fußnoten|quellen|belege|anmerkungen und einzelnachweise|'
                          'einzelnachweise und anmerkungen|quellen und einzelnachweise|galerie|bilder|filmografie (auswahl)|other websites|related pages|referenzen|references and notes|explanatory notes|general references|quellen:|referenzen und weiterführende informationen:|'
                          'übersetzungen|translations'.split('|'))
# A heading inside the facts box that says nothing about the line below it.
_PLAIN_GROUP = re.compile(r'(?i)(?:kurz|basis|grund|eck|stamm)?daten$|allgemeines?$|details?$|eigenschaften$|übersicht$|steckbrief$|profil$|general|overview$|properties$|information(?:en)?$|(?:basic |quick )?facts$')
# "Welt > Europa > Deutschland > Köln": where the thing lies.
_WAY = re.compile(r'(?:[^<>]{2,60} > ){2,12}[^<>]{2,80}$')
_EMPTY = re.compile(r'(?<!\w)\(\s*(?:[;,:/|–-]\s*)*\)|\(\s*(?:[;,:/|–-]\s*)+\)|(?<!\w)\[\s*(?:[;,:/|–-]\s*)*\]')            # what is left of "(/kœln/)"; the brackets of "open()" stay
_NONE = dict.fromkeys(map(ord, '\u00ad\u200b\u200c\u200d\u200e\u200f\u2060\ufeff'))        # signs that nobody sees
_UP = {'1': '¹', '2': '²', '3': '³', '-1': '⁻¹', '−1': '⁻¹', '-2': '⁻²', '−2': '⁻²', '-3': '⁻³', '−3': '⁻³'}


def drop(text, start, end):
    """Everything between start and end goes, read once from front to back."""
    if start not in text:
        return text
    out, at = [], 0
    while True:
        a = text.find(start, at)
        if a < 0:
            out.append(text[at:])
            break
        out.append(text[at:a])
        b = text.find(end, a)
        if b < 0:
            break
        at = b + len(end)
    return ''.join(out)


def neat(text):
    """One line of clean text."""
    text = ' '.join(text.translate(_NONE).split())
    if '(' in text or '[' in text:
        text = _EMPTY.sub('', text)
        text = re.sub(r'([(\[])\s*[;,]\s*', r'\1', re.sub(r'\s*[;,]\s*([)\]])', r'\1', text))
    return re.sub(r'\s+([.,;:!?%)\]])(?=\s|$)', r'\1', ' '.join(text.split())).strip()


def _formula(text):
    """A formula in plain signs."""
    text = re.sub(r'\\(?:displaystyle|textstyle|mathrm|mathbf|mathit|text|operatorname|left|right|,|;|!|quad|qquad)\s*', ' ', text or '')
    text = re.sub(r'\\d?frac\s*\{([^{}]*)\}\s*\{([^{}]*)\}', r'(\1)/(\2)', text)
    for a, b in ((r'\cdot', '·'), (r'\times', '×'), (r'\approx', '≈'), (r'\leq', '≤'), (r'\geq', '≥'), (r'\neq', '≠'), (r'\pm', '±'), (r'\infty', '∞'), (r'\sqrt', '√'), (r'\to', '→'), (r'\sum', '∑'), (r'\int', '∫')):
        text = text.replace(a, b)
    text = re.sub(r'\\([a-zA-Z]+)', r'\1', text)
    return ' '.join(re.sub(r'[{}]', '', text).split())[:300]


class _Table:
    def __init__(self, facts, right):
        self.facts, self.right, self.rows, self.row, self.title = facts, right, [], None, ''


class Page:
    """title, and blocks: ('h', level, text), ('p', text), ('l', text), ('f', name, value), ('t', [cells]), ('c', code)."""

    def __init__(self, title, blocks):
        self.title, self.blocks = title, blocks


def read(source, title='', dictionary=False):
    """The page as a list of blocks. In a dictionary the lists of translations stay: there they are what people look for."""
    text = source[:LENGTH_MAX]
    for start, end in (('<!--htdig_noindex-->', '<!--/htdig_noindex-->'), ('<!--', '-->'), ('<script', '</script>'), ('<style', '</style>')):
        text = drop(text, start, end)
    top = re.search(r'<head[\s>]', text)                                    # not <header>, which every page of a real Wikipedia book has
    end = text.find('</head>', top.end()) if top else -1
    if end >= 0:
        text = text[:top.start()] + text[end + 7:]
    out, buf, tables, kind = [], [], [], 'p'
    skip, depth, level, away, pre = '', 0, 0, 0, 0
    head, nest, loose = [], 0, False              # nest: lists inside lists; loose: a table that only arranges a list of translations

    def flush():
        """What was collected becomes a block; inside a table it stays in the cell."""
        nonlocal buf
        if not buf:
            return
        if tables:
            buf.append('\n')
            return
        if level:
            return
        raw = ''.join(buf)
        buf = []
        if pre:
            return
        for line in raw.split('\n'):
            line = neat(line)
            if line and not away:
                out.append((kind, DEEPER * min(3, nest - 1) + line if kind == 'l' and nest > 1 else line))

    def cell_text():
        nonlocal buf
        parts = [p for p in (neat(x) for x in ''.join(buf).split('\n')) if p]
        buf = []
        joined = ''
        for p in parts:
            joined += ('' if not joined else ' ' if joined[-1] in ':(–-/,;' or p[:1] in '(,;)' else ', ') + p
        return joined

    for m in _TOKEN.finditer(text):
        words = m.group(4)
        if words is not None:
            if skip:
                continue
            buf.append(html.unescape(words) if '&' in words else words)
            if not pre and '\n' in words:
                buf[-1] = buf[-1].replace('\n', ' ')
            continue
        tag = m.group(2)
        if tag is None:
            continue
        tag, close, attrs = tag.lower(), m.group(1), m.group(3)
        if skip:
            if tag == skip and not attrs.endswith('/'):
                depth += -1 if close else 1
                if depth <= 0:
                    skip = ''
            continue
        if not close:
            cls = ident = style = role = ''
            if tag == 'img' and 'math-fallback' in attrs:                # a formula is a picture; its text stands beside it
                buf.append(next((' ' + _formula(html.unescape(a.group(2) or a.group(3) or '')) + ' ' for a in _ATTR.finditer(attrs) if a.group(1) == 'alt'), ''))
                continue
            if attrs and ('=' in attrs or 'hidden' in attrs):
                for a in _ATTR.finditer(attrs):
                    name, value = a.group(1), a.group(2) or a.group(3) or a.group(4) or ''
                    if name == 'class':
                        cls = _FOLDED.sub('', value) if dictionary else value
                    elif name == 'id':
                        ident = value
                    elif name == 'style':
                        style = value
                    elif name == 'role':
                        role = value
                    elif name == 'hidden':
                        style = 'display:none'
                    elif name == 'alttext' and tag == 'math':
                        buf.append(' ' + _formula(html.unescape(value)) + ' ')
                        cls = 'nav'
                if tag not in _VOID and (tag in _GONE or cls and _AWAY.search(cls) and tag != 'body' or ident and _AWAY_ID.match(ident) or style and _HIDDEN.search(style) or role in ('navigation', 'note', 'presentation') and tag != 'table'):
                    if not attrs.endswith('/'):
                        skip, depth = tag, 1
                        if tag in _BREAK:
                            flush()
                    continue
            elif tag in _GONE:
                skip, depth = tag, 1
                continue
        if tag == 'br':
            buf.append('\n')
        elif loose and not tables and tag in _GRID:
            flush()
        elif tag == 'table':
            flush()
            if close:
                if tables:
                    if tables[-1].row is not None:
                        tables[-1].row.append((False, cell_text()))
                        tables[-1].rows.append(tables[-1].row)
                    done = tables.pop()
                    if tables:
                        buf = done_buf.pop() if (done_buf := getattr(done, 'outer', None)) else []
                        buf.append('\n' + '\n'.join(', '.join(c for _, c in r if c) for r in done.rows[:20]) + '\n')
                    elif not away:
                        _render(done, out)
            else:
                t = _Table(bool(_FACTS.search(cls) or _FACTS.search(ident)), bool(_RIGHT.search(cls) or _RIGHT.search(style)))
                t.outer = [buf]
                buf = []
                tables.append(t)
                if len(tables) > 20:
                    break
        elif tables and tag in ('tr', 'td', 'th', 'caption'):
            t = tables[-1]
            if tag == 'caption':
                if close:
                    t.title = cell_text()
                else:
                    buf = []
            elif tag == 'tr':
                if t.row is not None and buf and ''.join(buf).strip():
                    t.row.append((False, cell_text()))
                if t.row:
                    t.rows.append(t.row)
                t.row = None if close else []
                buf = []
            elif close:
                if t.row is not None:
                    t.row.append((tag == 'th', cell_text()))
                buf = []
            else:
                if t.row is None:
                    t.row = []
                buf = []
        elif (h := _HEAD.match(tag)) and not tables:
            if close:
                if level:
                    name = neat(''.join(buf))
                    buf, at, level = [], level, 0
                    if away and at <= away:
                        away = 0
                    loose, nest = dictionary and name.lower() in _TRANSLATED, 0
                    if not away and name:
                        if name.lower() in CHAPTERS_AWAY and not loose:
                            away = at
                        elif at == 1 and not head:
                            head.append(name)                    # the title of the page itself
                        else:
                            out.append(('h', at, name))
            else:
                flush()
                level, kind = int(h.group(1)), 'p'
                buf = []
        elif tag in ('li', 'dd', 'dt'):
            flush()
            kind = 'p' if close else 'l'
        elif tag == 'pre':
            if close and pre:
                code = ''.join(buf).strip('\n')
                buf, pre = [], 0
                if code.strip() and not away and not tables:
                    out.append(('c', code[:6000]))
            elif not close:
                flush()
                pre = 1 if not tables else 0
        elif tag == 'sup' or tag == 'sub':
            if not close:
                buf.append('\ue000' if tag == 'sup' else '\ue002')
            else:
                _raise(buf)
        elif tag in _BREAK:
            if not pre:
                flush()
            if tag in ('ul', 'ol', 'dl'):
                nest = max(0, nest + (-1 if close else 1))
                if close:
                    kind = 'p' if not nest else kind
    flush()
    while out and out[0][0] == 'p' and re.match(r'<\s?\S[^<>]{0,80}$|(?:[^|.!?]{2,40} \| ){3,}', out[0][1]):
        out.pop(0)                               # "< Kochbuch", "Cookbook | Recipes | Ingredients | …": the ways to other pages
    if out and out[0][0] == 'p' and _WAY.match(out[0][1]):
        out[0] = ('f', 'Lage' if out[0][1].startswith('Welt > ') else 'Location', re.sub(r'^(?:Welt|World) > ', '', out[0][1]))
    return Page(title or (head[0] if head else ''), _tidy(out))


def _raise(buf):
    """Small raised or lowered letters as plain signs: km², 10^6, CO2, 1st."""
    for i in range(len(buf) - 1, max(-1, len(buf) - 40), -1):
        if buf[i] in ('\ue000', '\ue002'):
            inner = ''.join(buf[i + 1:]).strip()
            up = buf[i] == '\ue000'
            del buf[i:]
            if inner:
                buf.append(_UP.get(inner, '^' + inner if re.match(r'^[-−+]?\d', inner) and buf and buf[-1][-1:].isdigit() else inner) if up else inner)
            return


def _render(table, out):
    """A finished table as blocks: the facts box line by line, other tables row by row."""
    rows = [[(h, c) for h, c in r] for r in table.rows]
    rows = [r for r in rows if any(c for _, c in r)]
    pairs = [r for r in rows if len([1 for _, c in r if c]) == 2]
    if table.facts or table.right and len(pairs) >= 3 and len(pairs) * 2 >= len(rows):
        group, told = '', False
        if table.title:
            out.append(('f', '', table.title))
        for r in rows:
            full = [c for _, c in r if c]
            if len(full) == 1:
                one = full[0]
                if len(one) <= 80:
                    # Below "Height" stands only "Tip: 330 m": the word goes with it. The first line is just the name of the thing.
                    group = one.rstrip(':') if told or len(rows) > 1 and r is not rows[0] else ''
                    out.append(('f', '', one))
                elif len(one) <= 400:
                    out.append(('f', '', one))
                continue
            name, value = full[0].rstrip(': '), ', '.join(full[1:])
            told, dot = True, name[:1] in '•-–'
            name = name.lstrip('•-– ')
            if group and (dot or re.match(r'^[^\W\d_]+(?: \(.*\))?$', group)):
                name = name if _PLAIN_GROUP.match(group) else group + ', ' + name
            if len(name) <= 90:
                out.append(('f', name, value[:400]))
        return
    if len(rows) < 2 or max(len(r) for r in rows) < 2:
        out.extend(('p', c) for r in rows for _, c in r if len(c) > 20)          # a table that only arranges text
        return
    if table.title:
        out.append(('p', table.title))
    out.extend(('t', [c[:300] for _, c in r][:12], all(h for h, c in r if c)) for r in rows[:TABLE_ROWS])


def _tidy(blocks):
    """Headings without anything below them go, and so do lines that only repeat themselves."""
    out = []
    for b in blocks:
        if b[0] == 'h':
            while out and out[-1][0] == 'h' and out[-1][1] >= b[1]:
                out.pop()
        elif out and b == out[-1]:
            continue
        out.append(b)
    while out and out[-1][0] == 'h':
        out.pop()
    return out


def beginning(source, most=3):
    """The first real paragraphs of a page, quickly and roughly: only for a look whether the page is worth reading."""
    out, at = [], 0
    for _ in range(16):
        at = source.find('<p', at)
        end = source.find('</p>', at) if at >= 0 else -1
        if end < 0 or len(out) >= most:
            break
        if source[at + 2:at + 3] in ' >':
            text = neat(html.unescape(re.sub(r'<style\b.*?</style>|<[^<>]*>', '', source[at:min(end, at + 6000)], flags=re.S)))
            if len(text) >= 60:
                out.append(text[:900])
        at = end
    return out


def lines(page):
    """The blocks as text for a prompt: [(chapter, kind, text)]. Rows of a table carry the names of their columns, so each line can stand alone."""
    out, path, names = [], [], []
    for b in page.blocks:
        kind = b[0]
        if kind == 'h':
            path = [p for p in path if p[0] < b[1]] + [(b[1], b[2])]
            names = []
            continue
        chapter = ' – '.join(p[1] for p in path)
        if kind == 'f':
            text = b[1] + ': ' + b[2] if b[1] else b[2]
        elif kind == 't':
            if b[2]:
                names = b[1]
                continue
            cells = b[1]
            text = '; '.join((names[i] + ': ' if i < len(names) and names[i] and len(names) == len(cells) else '') + c for i, c in enumerate(cells) if c)
        else:
            names = [] if kind != 'l' else names
            text = b[1].lstrip(DEEPER)
        if text.strip():
            out.append((chapter, kind, text))
    return out


def plain(page, limit=200000):
    """The whole page as text, for tests and for reading aloud."""
    out, chapter = [page.title], ''
    for c, kind, text in lines(page):
        if c != chapter:
            out.append('\n## ' + c)
            chapter = c
        out.append(('- ' if kind == 'l' else '') + text)
    return '\n'.join(out)[:limit]
