"""Update 78: reads all documents that are no PDF: Word, Excel, PowerPoint, OpenDocument, e-books, web pages, RTF, saved mails, tables and plain text.

Every kind comes out as pages of the same parts a PDF page has (see native_layout.py), so everything after it (reading, searching, asking, saving) is the same.
A file is untrusted: nothing in it is run, nothing is loaded from the network, and the size of everything that is unpacked has a limit.
"""
import csv
import datetime
import email
import email.policy
import html
import html.parser
import io
import os
import posixpath
import re
import struct
import xml.etree.ElementTree as ET
import zipfile

MAX_FILE, MAX_PART, MAX_ALL = 300_000_000, 60_000_000, 400_000_000
MAX_PAGES, MAX_ROWS, MAX_CELLS, MAX_TEXT = 5000, 20000, 600_000, 12_000_000
PAGE = 3000                     # letters on a "part" of a text that has no pages of its own
ROWS = 60                       # rows of a sheet that are shown as one page

KINDS = ('docx', 'xlsx', 'pptx', 'odt', 'ods', 'odp', 'epub', 'html', 'rtf', 'eml', 'csv', 'md', 'txt')
_ENDS = {'docm': 'docx', 'dotx': 'docx', 'dotm': 'docx', 'xlsm': 'xlsx', 'xltx': 'xlsx', 'pptm': 'pptx', 'ppsx': 'pptx', 'potx': 'pptx', 'ott': 'odt', 'fodt': 'odt', 'ots': 'ods', 'otp': 'odp', 'htm': 'html', 'xhtml': 'html',
         'mht': 'eml', 'mhtml': 'eml', 'tsv': 'csv', 'markdown': 'md', 'text': 'txt', 'log': 'txt', 'json': 'txt', 'xml': 'txt', 'yaml': 'txt', 'yml': 'txt', 'ini': 'txt', 'ics': 'txt', 'vcf': 'txt', 'srt': 'txt'}
_SPACES = re.compile(r'[ \t\r\n\xa0]+')
_UNSEEN = re.compile('[\xad\u200b\u200c\u200e\u200f\u2060\ufeff\x00-\x08\x0b\x0c\x0e-\x1f\ufffe\uffff]')


# ---- which kind is it ------------------------------------------------------------------------------------------------------------------
def kind_of(name, head, names=()):
    """The kind of a file by what is in it; its name only helps with plain text. '' = cannot be read here, 'pdf' and 'picture' are read elsewhere."""
    end = os.path.splitext(str(name or ''))[1].lower().lstrip('.')
    end = _ENDS.get(end, end)
    if head[:1024].find(b'%PDF-') >= 0:
        return 'pdf'
    if head[:3] == b'\xff\xd8\xff' or head[:8] == b'\x89PNG\r\n\x1a\n' or head[:4] == b'GIF8' or head[:4] == b'RIFF' and head[8:12] == b'WEBP' or head[4:12] in (b'ftypheic', b'ftypheix', b'ftypmif1', b'ftypavif') or head[:4] in (b'II*\0', b'MM\0*') and end in ('tif', 'tiff'):
        return 'picture'
    if head[:4] == b'PK\3\4':
        have = set(names)
        if any(n.startswith('word/') for n in have):
            return 'docx'
        if any(n.startswith('xl/') for n in have):
            return 'xlsx'
        if any(n.startswith('ppt/') for n in have):
            return 'pptx'
        if 'META-INF/container.xml' in have:
            return 'epub'
        if 'content.xml' in have:
            return end if end in ('odt', 'ods', 'odp') else 'odt'
        return ''
    if head[:8] == b'\xd0\xcf\x11\xe0\xa1\xb1\x1a\xe1':
        return 'old'
    if head[:5] == b'{\\rtf':
        return 'rtf'
    start = head[:3000].lstrip(b'\xef\xbb\xbf\xff\xfe \r\n\t').lower().replace(b'\0', b'')
    if start.startswith((b'<!doctype html', b'<html')) or end == 'html' or start.startswith(b'<?xml') and b'<html' in start:
        return 'html'
    if end == 'eml' or re.match(rb'(?:(?:received|return-path|delivered-to|from|to|subject|date|message-id|mime-version|x-[a-z-]+):[^\n]*\n(?:[ \t][^\n]*\n)*){3}', start.replace(b'\r', b'')):
        return 'eml'
    if b'\0' in head[:4000] and not head.startswith((b'\xff\xfe', b'\xfe\xff')) or sum(1 for c in head[:4000] if c < 9 or 13 < c < 27) > 0.02 * max(1, len(head[:4000])):
        return ''
    return end if end in ('csv', 'md') else 'txt'


_SAID = ('This file is too large to read.', 'This file is locked with a password.', 'This file is broken and cannot be opened.')


class Flow:
    """A document as pages of parts. unit: what a "page" of it is: page, part, slide, sheet or chapter; names: a name for each page, or ''."""

    def __init__(self, source, name='', german=True):
        self.unit, self.names, self.pages, self.title, self.german, self.cut, self.torn = 'part', [], [], '', german, False, False
        if isinstance(source, (bytes, bytearray)):
            data = bytes(source)
        else:
            with open(source, 'rb') as f:
                data = f.read(MAX_FILE + 1)
        if len(data) > MAX_FILE:
            raise ValueError('This file is too large to read.')
        if not data.strip(b'\0 \r\n\t'):
            raise ValueError('This file is empty.')
        self.zip, self.used = None, 0
        names = ()
        if data[:4] == b'PK\3\4':
            try:
                self.zip = zipfile.ZipFile(io.BytesIO(data))
                names = self.zip.namelist()
            except (zipfile.BadZipFile, ValueError, OSError, NotImplementedError):
                raise ValueError('This file is broken and cannot be opened.') from None
            if len(names) > 20000:
                raise ValueError('This file is too large to read.')
        self.kind = kind_of(name, data[:65536], names)
        if self.kind == 'old':
            self._old(data, name)
            return
        if self.kind not in KINDS:
            raise ValueError('I cannot read this kind of file.')
        try:
            getattr(self, '_' + self.kind)(data, str(name or ''))
        except Exception as e:
            if isinstance(e, ValueError) and str(e) in _SAID:
                raise
            if isinstance(e, MemoryError):
                raise ValueError('This file is too large to read.') from None
            if isinstance(e, RuntimeError) and 'encrypted' in str(e):
                raise ValueError('This file is locked with a password.') from None
            if not any(self.pages):
                raise ValueError('This file is broken and cannot be opened.') from None
            self.torn = True                    # what was read before the broken place is kept
        self.zip = None
        self._limit()
        self.names = (self.names + [''] * len(self.pages))[:len(self.pages)]
        if not any(self.pages):
            raise ValueError('There is no text in this file.')

    def _limit(self):
        """At most so many letters: a small file can hold the same long text a million times."""
        pages, n = [], 0
        for p in self.pages:
            for q in p:
                n += len(q.get('t', '')) + sum(len(_plain(c)) for r in q.get('r', ()) for c in r)
            if n > MAX_TEXT:
                self.cut = True
                break
            if p:
                pages.append(_typed([_tidy(q) for q in p]))
        self.pages = pages or [[]]

    @property
    def count(self):
        return len(self.pages)

    def page(self, n):
        return self.pages[n]

    # -- help for all kinds
    def _bytes(self, path):
        info = self.zip.getinfo(path)
        self.used += info.file_size
        if info.file_size > MAX_PART or self.used > MAX_ALL:
            raise ValueError('This file is too large to read.')
        with self.zip.open(info) as f:
            data = f.read(MAX_PART + 1)
        if len(data) > MAX_PART:
            raise ValueError('This file is too large to read.')
        return data

    def _xml(self, path):
        data = self._bytes(path)
        if re.search(rb'<!\s*(?:DOCTYPE|ENTITY)', data[:20000].replace(b'\0', b''), re.I):
            raise ValueError('This file is broken and cannot be opened.')
        return ET.fromstring(data)

    def _maybe(self, path):
        try:
            return self._xml(path)
        except (KeyError, ET.ParseError):
            return None

    def _links(self, path):
        """What the short names inside a part of an Office file stand for: {id: (path, kind)}."""
        folder, name = posixpath.split(path)
        root = self._maybe('%s/_rels/%s.rels' % (folder, name) if folder else '_rels/%s.rels' % name)
        out = {}
        for r in root if root is not None else ():
            if r.get('TargetMode') != 'External':
                to = r.get('Target', '')
                out[r.get('Id')] = (posixpath.normpath(to.lstrip('/') if to.startswith('/') else posixpath.join(folder, to)), r.get('Type', '').rsplit('/', 1)[-1])
        return out

    def _split(self, parts, unit='part'):
        """Pages of a text that has none: about as long as a printed page, and never inside of a paragraph or right after a heading."""
        self.unit = unit
        page, n = [], 0
        for p in parts:
            size = len(p.get('t', '')) + sum(len(c) for r in p.get('r', ()) for c in r if isinstance(c, str))
            if page and (n + size > PAGE * 1.25 or n > PAGE * 0.75 and p['k'] == 'h') and page[-1]['k'] != 'h':
                self.pages.append(page)
                page, n = [], 0
                if len(self.pages) >= MAX_PAGES:
                    self.cut = True
                    return
            if p['k'] == 't' and len(p['r']) > 80:
                rows = p['r']
                for i in range(0, len(rows), 60):
                    self.pages.append(page + [dict(p, r=rows[i:i + 60], **({'c': 1} if i else {}))])
                    page, n = [], 0
                continue
            page.append(p)
            n += size
        self.pages.append(page)

    # -- Word
    def _docx(self, data, name):
        W = '{http://schemas.openxmlformats.org/wordprocessingml/2006/main}'
        V = '{http://schemas.openxmlformats.org/markup-compatibility/2006}'
        main = next((p for p, k in self._links('').values() if k == 'officeDocument'), 'word/document.xml')
        body = self._xml(main).find(W + 'body')
        links = self._links(main)
        styles, numbers = self._word_styles(W, links), self._word_numbers(W, links)
        self._title()
        counts, breaks, shown = {}, [0], []
        notes = {}
        for kind in ('footnotes', 'endnotes'):
            path = next((p for p, k in links.values() if k == kind), None)
            root = self._maybe(path) if path else None
            for f in root if root is not None else ():
                if f.get(W + 'type') in (None, 'normal'):
                    notes[kind[:3] + str(f.get(W + 'id'))] = f

        def text_of(p, boxes):
            """The text of a paragraph; pages that begin in it are noted, text boxes are read after it."""
            out, state = [], []
            stack = [iter(p)]
            while stack:
                e = next(stack[-1], None)
                if e is None:
                    stack.pop()
                    continue
                tag = e.tag
                if tag == W + 't':
                    if 'code' not in state[-1:]:
                        out.append(e.text or '')
                elif tag in (W + 'tab', W + 'ptab'):
                    out.append('\t')
                elif tag in (W + 'br', W + 'cr'):
                    if e.get(W + 'type') == 'page':
                        breaks[0] += 1
                        out.append('\f')
                    else:
                        out.append('\n')
                elif tag == W + 'lastRenderedPageBreak':
                    out.append('\v')
                elif tag == W + 'noBreakHyphen':
                    out.append('-')
                elif tag == W + 'sym':
                    out.append(_sign(e.get(W + 'char', ''), e.get(W + 'font', '')))
                elif tag == W + 'fldChar':
                    kind = e.get(W + 'fldCharType')
                    if kind == 'begin':
                        state.append('code')
                        if e.find(W + 'ffData/' + W + 'checkBox') is not None:
                            box = e.find(W + 'ffData/' + W + 'checkBox')
                            on = box.find(W + 'checked')
                            on = on if on is not None else box.find(W + 'default')
                            out.append('☒' if on is not None and on.get(W + 'val', '1') not in ('0', 'false') else '☐')
                    elif kind == 'separate' and state:
                        state[-1] = 'text'
                    elif kind == 'end' and state:
                        state.pop()
                elif tag in (W + 'footnoteReference', W + 'endnoteReference'):
                    k = ('foo' if tag.endswith('footnoteReference') else 'end') + str(e.get(W + 'id'))
                    if k in notes and k not in shown:
                        shown.append(k)
                        out.append('[%d]' % len(shown))
                elif tag == W + 'txbxContent':
                    boxes.append(e)
                elif tag in (W + 'del', W + 'moveFrom', W + 'instrText', W + 'delText', V + 'Fallback', W + 'pPr', W + 'rPr'):
                    pass
                else:
                    stack.append(iter(e))
            return ''.join(out)

        def paragraph(p, deep):
            boxes, pr = [], p.find(W + 'pPr')
            t = text_of(p, boxes)
            sid = pr.find(W + 'pStyle').get(W + 'val') if pr is not None and pr.find(W + 'pStyle') is not None else None
            level, num, lvl, bold = styles.get(sid, (0, None, 0, False))
            got = pr.find(W + 'numPr') if pr is not None else None
            if got is not None:
                n, i = got.find(W + 'numId'), got.find(W + 'ilvl')
                num = n.get(W + 'val') if n is not None else num
                lvl = int(i.get(W + 'val') or 0) if i is not None else lvl
            out = pr.find(W + 'outlineLvl') if pr is not None else None
            if out is not None and (out.get(W + 'val') or '9').isdigit() and int(out.get(W + 'val') or 9) < 9:
                level = int(out.get(W + 'val')) + 1
            mark = _word_mark(numbers, counts, num, lvl)
            for piece in re.split(r'([\f\v])', t):
                if piece in ('\f', '\v'):
                    yield {'k': piece}
                    continue
                lines = [_SPACES.sub(' ', x.replace('\t', '  ')).strip() for x in piece.split('\n')]
                s = '\n'.join(x for x in lines if x)
                if not s:
                    continue
                if level and not deep:
                    yield {'k': 'h', 'd': min(4, level), 't': (mark + ' ' if mark and mark != '•' else '') + s.replace('\n', ' ')}
                elif mark:
                    yield {'k': 'i', 'm': mark, 'd': min(5, lvl), 't': s.replace('\n', ' ')}
                    mark = ''
                else:
                    yield {'k': 'l' if '\n' in s else 'p', 't': s, 'b': int(bold or _all_bold(p, W))}
            for b in boxes:
                yield from blocks(b, deep + 1)

        def blocks(root, deep=0):
            if deep > 12:
                return
            for e in root:
                if e.tag == W + 'p':
                    yield from paragraph(e, deep)
                elif e.tag == W + 'tbl':
                    r = table(e, deep)
                    if r:
                        yield {'k': 't', 'r': r}
                elif e.tag in (W + 'sdt', W + 'sdtContent', W + 'ins', W + 'smartTag', W + 'customXml', W + 'moveTo', V + 'AlternateContent', V + 'Choice'):
                    yield from blocks(e, deep)

        def table(e, deep):
            rows = []
            for tr in _deep(e, W + 'tr', W + 'tbl'):
                row = []
                pr = tr.find(W + 'trPr')
                before = pr.find(W + 'gridBefore') if pr is not None else None
                row += [''] * min(60, int(before.get(W + 'val') or 0) if before is not None else 0)
                for tc in _deep(tr, W + 'tc', W + 'tbl'):
                    pr = tc.find(W + 'tcPr')
                    span = pr.find(W + 'gridSpan') if pr is not None else None
                    down = pr.find(W + 'vMerge') if pr is not None else None
                    inner = [('\n'.join(' '.join(_plain(c) for c in r if _plain(c)) for r in q['r']) if q['k'] == 't' else (q.get('m', '') + ' ' if q['k'] == 'i' else '') + q['t']) for q in blocks(tc, deep + 1) if q['k'] not in '\f\v']
                    t = '\n'.join(x for x in inner if x)
                    if down is not None and down.get(W + 'val') != 'restart' and rows and len(row) < len(rows[-1]):
                        t = [_plain(rows[-1][len(row)])]
                    row.append(t)
                    row += [[t if isinstance(t, str) else t[0]]] * (min(60, int(span.get(W + 'val') or 1)) - 1 if span is not None else 0)
                rows.append(row)
                if len(rows) > MAX_ROWS:
                    break
            return _even(rows)

        parts = list(blocks(body))
        for i, k in enumerate(shown):
            t = ' '.join(q['t'] for q in blocks(notes[k]) if q.get('t') and q['k'] not in 't\f\v')
            if t:
                parts.append({'k': 'i', 'm': '[%d]' % (i + 1), 'd': 0, 't': t})
        edges = self._word_edges(W, body, links, blocks)
        real, soft = sum(1 for p in parts if p['k'] == '\f'), sum(1 for p in parts if p['k'] == '\v')
        if real or soft:
            # the last program that showed this document wrote down where its pages began
            sign = '\v' if soft >= real else '\f'
            pages = [[]]
            for p in parts:
                if p['k'] in '\f\v':
                    if p['k'] == sign and (pages[-1] or sign == '\v'):
                        pages.append([])
                else:
                    pages[-1].append(p)
            self.unit, self.pages = 'page', pages[:MAX_PAGES]
        else:
            self._split(parts)
        if self.pages and edges:
            self.pages[0] = [e for e in edges if e['w'] == 'top'] + self.pages[0] + [e for e in edges if e['w'] == 'low']

    def _title(self):
        root = self._maybe('docProps/core.xml')
        for e in root if root is not None else ():
            if e.tag.endswith('}title'):
                self.title = (e.text or '').strip()[:200]

    def _word_styles(self, W, links):
        """{style: (heading level or 0, list, its level, bold)}."""
        path = next((p for p, k in links.values() if k == 'styles'), None)
        root = self._maybe(path) if path else None
        raw, out = {}, {}
        for s in root.iter(W + 'style') if root is not None else ():
            if s.get(W + 'type') not in (None, 'paragraph'):
                continue
            nm, on = s.find(W + 'name'), s.find(W + 'basedOn')
            nm = (nm.get(W + 'val') or '').lower() if nm is not None else ''
            pr, rp = s.find(W + 'pPr'), s.find(W + 'rPr')
            m = re.match(r'(?:heading|überschrift) (\d)', nm)
            level = int(m[1]) if m else 1 if nm in ('title', 'titel') else None
            if level is None and pr is not None and pr.find(W + 'outlineLvl') is not None:
                v = pr.find(W + 'outlineLvl').get(W + 'val') or '9'
                level = int(v) + 1 if v.isdigit() and int(v) < 9 else 0
            num = pr.find(W + 'numPr') if pr is not None else None
            n = num.find(W + 'numId').get(W + 'val') if num is not None and num.find(W + 'numId') is not None else None
            i = int(num.find(W + 'ilvl').get(W + 'val') or 0) if num is not None and num.find(W + 'ilvl') is not None else None
            b = rp.find(W + 'b') if rp is not None else None
            raw[s.get(W + 'styleId')] = (level, n, i, None if b is None else b.get(W + 'val') not in ('0', 'false'), on.get(W + 'val') if on is not None else None)
        for k in raw:
            level = n = i = bold = None
            at, seen = k, 0
            while at in raw and seen < 20:
                a = raw[at]
                level, n, i, bold = a[0] if level is None else level, a[1] if n is None else n, a[2] if i is None else i, a[3] if bold is None else bold
                at, seen = a[4], seen + 1
            out[k] = level or 0, n, i or 0, bool(bold)
        return out

    def _word_numbers(self, W, links):
        """{list: {level: (how the number is written, the pattern, the first number)}}."""
        path = next((p for p, k in links.values() if k == 'numbering'), None)
        root = self._maybe(path) if path else None
        if root is None:
            return {}
        kinds, out = {}, {}

        def levels(e):
            d = {}
            for v in e.iter(W + 'lvl'):
                f, t, s = v.find(W + 'numFmt'), v.find(W + 'lvlText'), v.find(W + 'start')
                d[int(v.get(W + 'ilvl') or 0)] = (f.get(W + 'val') if f is not None else 'decimal', t.get(W + 'val') or '' if t is not None else '', int(s.get(W + 'val') or 1) if s is not None else 1)
            return d
        for a in root.findall(W + 'abstractNum'):
            kinds[a.get(W + 'abstractNumId')] = levels(a)
        for a in root.findall(W + 'num'):
            to = a.find(W + 'abstractNumId')
            d = dict(kinds.get(to.get(W + 'val') if to is not None else None, {}))
            for o in a.findall(W + 'lvlOverride'):
                d.update(levels(o))
                s = o.find(W + 'startOverride')
                i = int(o.get(W + 'ilvl') or 0)
                if s is not None and i in d:
                    d[i] = d[i][:2] + (int(s.get(W + 'val') or 1),)
            out[a.get(W + 'numId')] = (to.get(W + 'val') if to is not None else a.get(W + 'numId'), d)
        return out

    def _word_edges(self, W, body, links, blocks):
        """The head and the foot of the first page: a letter often has its sender and its bank account there."""
        R = '{http://schemas.openxmlformats.org/officeDocument/2006/relationships}'
        got = {}
        for s in list(body.iter(W + 'sectPr'))[:1]:
            for tag, where in ((W + 'headerReference', 'top'), (W + 'footerReference', 'low')):
                for r in s.findall(tag):
                    if r.get(W + 'type') in ('first', 'default') and (where not in got or r.get(W + 'type') == 'first' and s.find(W + 'titlePg') is not None):
                        got[where] = links.get(r.get(R + 'id'), ('', ''))[0]
        out = []
        for where, path in got.items():
            root = self._maybe(path) if path else None
            lines = []
            for q in blocks(root) if root is not None else ():
                if q['k'] == 't':
                    lines += ['  '.join(_plain(c) for c in r if isinstance(c, str) and c) for r in q['r']]
                elif q['k'] not in '\f\v':
                    lines.append(q['t'])
            t = '\n'.join(x for x in lines if x.strip())
            if t:
                out.append({'k': 'e', 't': t[:2000], 'w': where, 'q': 9})
        return out

    # -- Excel
    def _xlsx(self, data, name):
        S = '{http://schemas.openxmlformats.org/spreadsheetml/2006/main}'
        R = '{http://schemas.openxmlformats.org/officeDocument/2006/relationships}'
        main = next((p for p, k in self._links('').values() if k == 'officeDocument'), 'xl/workbook.xml')
        book, links = self._xml(main), self._links(main)
        self._title()
        self.unit = 'sheet'
        path = next((p for p, k in links.values() if k == 'sharedStrings'), None)
        root = self._maybe(path) if path else None
        words = [''.join(t.text or '' for r in si for t in ([r] if r.tag == S + 't' else r.findall(S + 't') if r.tag == S + 'r' else ())) for si in (root if root is not None else ())]
        path = next((p for p, k in links.values() if k == 'styles'), None)
        root = self._maybe(path) if path else None
        forms, looks = {}, []
        if root is not None:
            forms = {int(f.get('numFmtId')): f.get('formatCode', '') for f in root.iter(S + 'numFmt')}
            cells = root.find(S + 'cellXfs')
            looks = [int(x.get('numFmtId') or 0) for x in (cells if cells is not None else ())]
        early = (book.find(S + 'workbookPr').get('date1904') if book.find(S + 'workbookPr') is not None else '') in ('1', 'true')
        total = 0
        for sheet in book.iter(S + 'sheet'):
            if sheet.get('state') in ('hidden', 'veryHidden'):
                continue
            path = links.get(sheet.get(R + 'id'), ('', ''))[0]
            root = self._maybe(path) if path else None
            if root is None:
                continue
            rows, at = {}, 0
            for row in root.iter(S + 'row'):
                at = int(row.get('r') or at + 1)
                col = 0
                for c in row.findall(S + 'c'):
                    m = re.match(r'([A-Z]{1,3})\d', c.get('r') or '')
                    col = _column(m[1]) if m else col + 1
                    v, kind = c.findtext(S + 'v') or '', c.get('t') or 'n'
                    if kind == 's':
                        v = words[int(v)] if v.isdigit() and int(v) < len(words) else ''
                    elif kind == 'inlineStr':
                        v = ''.join(t.text or '' for t in c.iter(S + 't'))
                    elif kind == 'b':
                        v = ('WAHR' if v == '1' else 'FALSCH') if self.german else ('TRUE' if v == '1' else 'FALSE')
                    elif kind == 'n' and v:
                        k = int(c.get('s') or 0)
                        k = looks[k] if k < len(looks) else 0
                        v = number_text(v, forms.get(k) or _FORMS.get(k, ''), self.german, early)
                    if v.strip() and col <= 400:
                        rows.setdefault(at, {})[col] = v.strip()
                        total += 1
                if len(rows) >= MAX_ROWS or total >= MAX_CELLS:
                    self.cut = True
                    break
            spans = [m for m in (re.match(r'([A-Z]{1,3})(\d+):([A-Z]{1,3})(\d+)$', x.get('ref') or '') for x in root.iter(S + 'mergeCell')) if m]
            self._sheet(sheet.get('name') or '', rows, [(_column(m[1]), int(m[2]), _column(m[3]), int(m[4])) for m in spans[:5000]])

    def _sheet(self, title, rows, spans=()):
        """The cells of a sheet as pages with tables: empty rows cut it into several tables."""
        for x0, y0, x1, y1 in spans:
            t = rows.get(y0, {}).get(x0)
            if t and (x1 - x0 + 1) * (y1 - y0 + 1) < 2000:
                for y in range(y0, y1 + 1):
                    for x in range(x0, x1 + 1):
                        if (x, y) != (x0, y0) and y in rows:
                            rows[y].setdefault(x, [t])
        groups, last = [], None
        for y in sorted(rows):
            if last is None or y > last + 1 or not groups:
                groups.append([])
            groups[-1].append(rows[y])
            last = y
        pages, page, n = [], [], 0
        for g in groups:
            used = sorted({x for r in g for x in r})
            if len(g) == 1 and len(used) <= 1 or len(used) == 1:
                page += [{'k': 'p', 't': _plain(r[x])} for r in g for x in used if x in r]
                n += len(g)
                continue
            table = [[r.get(x, '') for x in used] for r in g]
            for i in range(0, len(table), ROWS):
                if page and n + min(ROWS, len(table) - i) > ROWS * 1.5:
                    pages.append(page)
                    page, n = [], 0
                page.append(dict({'k': 't', 'r': table[i:i + ROWS]}, **({'c': 1} if i else {})))
                n += len(table[i:i + ROWS])
        if page:
            pages.append(page)
        for i, p in enumerate(pages):
            self.pages.append(([{'k': 'h', 'd': 1, 't': title}] if title and not i else []) + p)
            self.names.append(title + (' (%d)' % (i + 1) if len(pages) > 1 else ''))

    # -- PowerPoint
    def _pptx(self, data, name):
        A = '{http://schemas.openxmlformats.org/drawingml/2006/main}'
        P = '{http://schemas.openxmlformats.org/presentationml/2006/main}'
        R = '{http://schemas.openxmlformats.org/officeDocument/2006/relationships}'
        main = next((p for p, k in self._links('').values() if k == 'officeDocument'), 'ppt/presentation.xml')
        root, links = self._xml(main), self._links(main)
        self._title()
        self.unit = 'slide'

        def text_of(p):
            return _SPACES.sub(' ', ''.join('\n' if e.tag == A + 'br' else e.text or '' for e in p.iter() if e.tag in (A + 't', A + 'br')).replace('\n', ' ')).strip()

        def shapes(tree, deep=0):
            for e in tree:
                if e.tag == P + 'grpSp' and deep < 8:
                    yield from shapes(e, deep + 1)
                elif e.tag == P + 'sp':
                    ph = e.find('%snvSpPr/%snvPr/%sph' % (P, P, P))
                    kind = ph.get('type', 'body') if ph is not None else ''
                    if kind in ('sldNum', 'dt', 'ftr'):
                        continue
                    body = e.find(P + 'txBody')
                    ps = [(p, text_of(p)) for p in (body.findall(A + 'p') if body is not None else ())]
                    ps = [(p, t) for p, t in ps if t]
                    if kind in ('title', 'ctrTitle') and ps:
                        yield {'k': 'h', 'd': 1, 't': ' '.join(t for _, t in ps)}
                        continue
                    many, count = len(ps) > 1, {}
                    for p, t in ps:
                        pr = p.find(A + 'pPr')
                        deep_ = int(pr.get('lvl') or 0) if pr is not None else 0
                        auto = pr.find(A + 'buAutoNum') if pr is not None else None
                        none = pr is not None and pr.find(A + 'buNone') is not None
                        if auto is not None:
                            count[deep_] = count.get(deep_, int(auto.get('startAt') or 1) - 1) + 1
                            yield {'k': 'i', 'm': '%d.' % count[deep_], 'd': deep_, 't': t}
                        elif not none and (kind in ('body', '') and ph is not None and many or pr is not None and pr.find(A + 'buChar') is not None):
                            yield {'k': 'i', 'm': '•', 'd': deep_, 't': t}
                        else:
                            yield {'k': 'p', 't': t}
                elif e.tag == P + 'graphicFrame':
                    for t in e.iter(A + 'tbl'):
                        rows = []
                        for tr in t.findall(A + 'tr'):
                            row = []
                            for tc in tr.findall(A + 'tc'):
                                v = '\n'.join(x for x in (text_of(p) for p in tc.iter(A + 'p')) if x)
                                if tc.get('hMerge') == '1' and row:
                                    v = [_plain(row[-1])]
                                elif tc.get('vMerge') == '1' and rows and len(row) < len(rows[-1]):
                                    v = [_plain(rows[-1][len(row)])]
                                row.append(v)
                            rows.append(row)
                        rows = _even(rows)
                        if rows:
                            yield {'k': 't', 'r': rows}
        for s in root.iter(P + 'sldId'):
            path = links.get(s.get(R + 'id'), ('', ''))[0]
            slide = self._maybe(path) if path else None
            if slide is None or slide.get('show') == '0':
                continue
            tree = slide.find('%scSld/%sspTree' % (P, P))
            parts = list(shapes(tree)) if tree is not None else []
            parts.sort(key=lambda p: p['k'] != 'h')
            notes = next((p for p, k in self._links(path).values() if k == 'notesSlide'), None)
            notes = self._maybe(notes) if notes else None
            tree = notes.find('%scSld/%sspTree' % (P, P)) if notes is not None else None
            said = [p['t'] for p in shapes(tree) if p.get('t')] if tree is not None else []
            if said:
                parts.append({'k': 'h', 'd': 3, 't': 'Notizen' if self.german else 'Notes'})
                parts += [{'k': 'p', 't': t} for t in said]
            self.pages.append(parts)
            self.names.append(next((p['t'] for p in parts if p['k'] == 'h'), '')[:80])
        keep = [(p, n) for p, n in zip(self.pages, self.names) if p]
        self.pages, self.names = [p for p, _ in keep], [n for _, n in keep]

    # -- OpenDocument
    def _odt(self, data, name):
        self._open(name)

    _ods = _odp = _odt

    def _open(self, name):
        O = '{urn:oasis:names:tc:opendocument:xmlns:%s:1.0}'
        T, TB, D, OF, X = O % 'text', O % 'table', O % 'drawing', O % 'office', '{http://purl.org/dc/elements/1.1/}'
        root = self._xml('content.xml')
        meta = self._maybe('meta.xml')
        for e in meta.iter(X + 'title') if meta is not None else ():
            self.title = (e.text or '').strip()[:200]
        lists = {}
        for s in root.iter(T + 'list-style'):
            lists[s.get(O % 'style' + 'name')] = {int(v.get(T + 'level') or 1): (v.tag.endswith('number'), v.get(O % 'style' + 'num-suffix') or '', v.get(O % 'style' + 'num-format') or '1', int(v.get(T + 'start-value') or 1)) for v in s if v.tag in (T + 'list-level-style-number', T + 'list-level-style-bullet')}
        notes = []

        def text_of(e):
            out = [e.text or '']
            for c in e:
                if c.tag == T + 's':
                    out.append(' ' * min(200, int(c.get(T + 'c') or 1)))
                elif c.tag == T + 'tab':
                    out.append('  ')
                elif c.tag == T + 'line-break':
                    out.append('\n')
                elif c.tag == T + 'note':
                    body = c.find(T + 'note-body')
                    if body is not None:
                        notes.append(_SPACES.sub(' ', ' '.join(text_of(p) for p in body.iter(T + 'p'))).strip())
                        out.append('[%d]' % len(notes))
                elif c.tag in (OF + 'annotation', T + 'tracked-changes'):
                    pass
                elif c.tag in (D + 'frame', D + 'custom-shape', D + 'text-box'):
                    t = ' '.join(text_of(p) for p in c.iter(T + 'p'))
                    if t.strip():
                        out.append(' ' + t + ' ')
                else:
                    out.append(text_of(c))
                out.append(c.tail or '')
            return ''.join(out)

        def clean(t):
            return '\n'.join(x for x in (_SPACES.sub(' ', x).strip() for x in t.split('\n')) if x)

        def blocks(e, deep=0, style='', count=None):
            for c in e:
                if c.tag == T + 'h':
                    t = clean(text_of(c)).replace('\n', ' ')
                    if t:
                        yield {'k': 'h', 'd': min(4, int(c.get(T + 'outline-level') or 1)), 't': t}
                elif c.tag == T + 'p':
                    t = clean(text_of(c))
                    if t:
                        yield {'k': 'l' if '\n' in t else 'p', 't': t}
                elif c.tag == T + 'list' and deep < 10:
                    own = c.get(T + 'style-name') or style
                    number, end, form, start = lists.get(own, {}).get(deep + 1, (False, '', '1', 1))
                    n = start - 1
                    for li in c:
                        if li.tag != T + 'list-item':
                            continue
                        n += 1
                        first = True
                        for q in blocks(li, deep + 1, own):
                            if q['k'] in 'pl' and first:
                                yield {'k': 'i', 'm': (_counted(n, form) + (end or '.')) if number else '•', 'd': deep, 't': q['t'].replace('\n', ' ')}
                                first = False
                            else:
                                yield q
                elif c.tag == TB + 'table':
                    r = table(c)
                    if r:
                        yield {'k': 't', 'r': r}
                elif c.tag in (D + 'frame', D + 'text-box', T + 'section', D + 'g', D + 'custom-shape', T + 'index-body', T + 'table-of-content', D + 'object') or c.tag.startswith(T) and c.tag.endswith(('-index', '-list-item', 'list-header')):
                    yield from blocks(c, deep, style)

        def table(e):
            return _even([row for row, _ in _open_rows(e, TB, lambda c: clean('\n'.join(p['t'] if 't' in p else '' for p in blocks(c))))])
        body = root.find(OF + 'body')
        book, show = body.find(OF + 'spreadsheet'), body.find(OF + 'presentation')
        if book is not None:
            self.unit = 'sheet'
            for sheet in book.findall(TB + 'table'):
                rows = {}
                for row, at in _open_rows(sheet, TB, lambda c: clean('\n'.join(text_of(p) for p in c.findall(T + 'p'))), True):
                    cells = {i + 1: v for i, v in enumerate(row) if v and i < 400}
                    if cells:
                        rows[at] = cells
                self._sheet(sheet.get(TB + 'name') or '', rows)
        elif show is not None:
            self.unit = 'slide'
            for page in show.findall(D + 'page'):
                parts = []
                for f in page:
                    kind = f.get(O % 'presentation' + 'class') or ''
                    if f.tag == O % 'presentation' + 'notes':
                        continue
                    if kind in ('header', 'footer', 'date-time', 'page-number'):
                        continue
                    got = list(blocks([f]))
                    if kind in ('title',) and got:
                        got = [{'k': 'h', 'd': 1, 't': ' '.join(q.get('t', '') for q in got)}]
                    parts += got
                parts.sort(key=lambda p: p['k'] != 'h')
                if parts:
                    self.pages.append(parts)
                    self.names.append(next((p['t'] for p in parts if p['k'] == 'h'), '')[:80])
        else:
            text = body.find(OF + 'text')
            parts = list(blocks(text if text is not None else body))
            parts += [{'k': 'i', 'm': '[%d]' % (i + 1), 'd': 0, 't': t} for i, t in enumerate(notes) if t]
            self._split(parts)

    # -- e-books and web pages
    def _epub(self, data, name):
        C = '{urn:oasis:names:tc:opendocument:xmlns:container}'
        root = self._xml('META-INF/container.xml')
        opf = next(e.get('full-path') for e in root.iter(C + 'rootfile'))
        pack = self._xml(opf)
        folder = posixpath.dirname(opf)
        items, order = {}, []
        for e in pack.iter():
            tag = e.tag.rsplit('}', 1)[-1]
            if tag == 'item':
                items[e.get('id')] = (posixpath.normpath(posixpath.join(folder, html.unescape(re.sub(r'%([0-9A-Fa-f]{2})', lambda m: chr(int(m[1], 16)), e.get('href') or '')))), e.get('media-type') or '')
            elif tag == 'itemref' and e.get('linear') != 'no':
                order.append(e.get('idref'))
            elif tag == 'title' and e.text and not self.title:
                self.title = e.text.strip()[:200]
        self.unit = 'chapter'
        for ref in order:
            path, kind = items.get(ref, ('', ''))
            if 'html' not in kind and not path.endswith(('html', 'htm')):
                continue
            try:
                parts = web_parts(_decode(self._bytes(path)))
            except KeyError:
                continue
            if not parts:
                continue
            was, unit = self.pages, self.unit
            self.pages = []
            self._split(parts, unit)
            here, self.pages = self.pages, was
            title = next((p['t'] for p in parts if p['k'] == 'h'), '')[:80]
            for i, p in enumerate(here):
                self.pages.append(p)
                self.names.append(title + (' (%d)' % (i + 1) if title and len(here) > 1 else ''))
            if len(self.pages) >= MAX_PAGES:
                self.cut = True
                return

    def _html(self, data, name):
        text = _decode(data)
        m = re.search(r'<title[^>]*>(.*?)</title>', text[:200000], re.I | re.S)
        self.title = _SPACES.sub(' ', html.unescape(m[1])).strip()[:200] if m else ''
        self._split(web_parts(text))

    # -- a saved mail
    def _eml(self, data, name):
        mail = email.message_from_bytes(data, policy=email.policy.default)
        self.title = str(mail.get('subject') or '').strip()[:200]
        names = (('Von', 'from'), ('An', 'to'), ('Kopie', 'cc'), ('Datum', 'date'), ('Betreff', 'subject')) if self.german else (('From', 'from'), ('To', 'to'), ('Copy', 'cc'), ('Date', 'date'), ('Subject', 'subject'))
        head = [[a, _SPACES.sub(' ', str(mail.get(b))).strip()] for a, b in names if mail.get(b)]
        parts = [{'k': 't', 'r': head}] if len(head) > 1 else []
        body = mail.get_body(preferencelist=('html', 'plain'))
        if body is not None:
            text = body.get_content()
            parts += web_parts(text) if body.get_content_type() == 'text/html' else text_parts(text)
        files = [a.get_filename() for a in mail.iter_attachments() if a.get_filename()]
        if files:
            parts.append({'k': 'h', 'd': 3, 't': 'Anhänge' if self.german else 'Attachments'})
            parts += [{'k': 'i', 'm': '•', 'd': 0, 't': str(f)[:200]} for f in files[:100]]
        self._split(parts)

    # -- text
    def _txt(self, data, name):
        self._split(text_parts(_decode(data)))

    def _md(self, data, name):
        self._split(text_parts(_decode(data), True))

    def _csv(self, data, name):
        text = _decode(data)
        try:
            form = csv.Sniffer().sniff(text[:20000], delimiters=';,\t|')
        except csv.Error:
            form = csv.excel_tab if '\t' in text[:2000] else csv.excel
        rows = {}
        for i, r in enumerate(csv.reader(io.StringIO(text, newline=''), form)):
            cells = {j + 1: v.strip() for j, v in enumerate(r[:400]) if v.strip()}
            if cells:
                rows[i + 1] = cells
            if i >= MAX_ROWS:
                self.cut = True
                break
        self.unit = 'part'
        self._sheet('', rows)

    def _rtf(self, data, name):
        self._split(rtf_parts(data))

    def _old(self, data, name):
        """Files of Word before 2007: the text without its looks."""
        if b'E\0n\0c\0r\0y\0p\0t\0e\0d\0P\0a\0c\0k\0a\0g\0e\0' in data:
            raise ValueError('This file is locked with a password.')
        text = _old_word(data)
        if text is None:
            raise ValueError('This is a file of an old Office program. Save it as a new file (.docx, .xlsx, .pptx) or as PDF, then I can read it.')
        self.kind = 'doc'
        self._split(text)
        self._limit()
        self.names = [''] * len(self.pages)
        if not any(self.pages):
            raise ValueError('There is no text in this file.')


# ---- small help ------------------------------------------------------------------------------------------------------------------------
_TYPED = re.compile(r'([•·▪◦–-]|\(?\d{1,3}[.)]|\(?[a-z]\))\s+(\S.*)$', re.S)


def _typed(parts):
    """Lists whose numbers were typed by hand: two such paragraphs one after the other."""
    got = [_TYPED.match(p['t']) if p['k'] == 'p' else None for p in parts]
    out = []
    for i, p in enumerate(parts):
        m = got[i]
        if m and any(0 <= j < len(parts) and (got[j] and got[j][1][-1:] == m[1][-1:] or parts[j]['k'] == 'i') for j in (i - 1, i + 1)):
            p = {'k': 'i', 'm': '•' if m[1] in '•·▪◦–-' else m[1], 'd': 0, 't': m[2]}
        out.append(p)
    return out


def _tidy(part):
    """Without places where a word could be cut and without signs nobody sees."""
    if 'r' in part:
        return dict(part, r=[[_UNSEEN.sub('', c) if isinstance(c, str) else [_UNSEEN.sub('', c[0])] for c in r] for r in part['r']])
    return dict(part, t=_UNSEEN.sub('', part['t'])) if 't' in part else part


def _plain(c):
    return c[0] if isinstance(c, (list, tuple)) else c


def _even(rows):
    """All rows of a table equally long, without empty rows and columns at the end; None for a table without text."""
    rows = [r for r in rows if any(_plain(c) for c in r)]
    if not rows:
        return None
    wide = max(len(r) for r in rows)
    rows = [r + [''] * (wide - len(r)) for r in rows]
    keep = [j for j in range(wide) if any(isinstance(r[j], str) and r[j] for r in rows)]
    return [[r[j] for j in keep] for r in rows] if keep else None


def _deep(e, want, stop):
    """The nearest elements with this name, through the frames of forms, but not inside of another table."""
    for c in e:
        if c.tag == want:
            yield c
        elif c.tag != stop:
            yield from _deep(c, want, stop)


def _all_bold(p, W):
    runs = [r for r in p.iter(W + 'r') if any((t.text or '').strip() for t in r.findall(W + 't'))]
    return bool(runs) and all(r.find(W + 'rPr') is not None and r.find(W + 'rPr').find(W + 'b') is not None and r.find(W + 'rPr').find(W + 'b').get(W + 'val') not in ('0', 'false') for r in runs)


def _sign(code, font):
    try:
        k = int(code, 16)
    except ValueError:
        return ''
    if 0xf000 <= k < 0xf100:
        import native_pdf
        k -= 0xf000
        return native_pdf._WINGS.get(k, '•') if 'wing' in font.lower() else native_pdf._SYMBOL.get(k) or chr(k)
    return chr(k)


def _counted(n, form):
    if form in ('a', 'lowerLetter', 'A', 'upperLetter'):
        t = ''
        while n > 0:
            n, r = divmod(n - 1, 26)
            t = chr(97 + r) + t
        return t.upper() if form in ('A', 'upperLetter') else t
    if form in ('i', 'lowerRoman', 'I', 'upperRoman') and 0 < n < 4000:
        t = ''
        for v, s in ((1000, 'm'), (900, 'cm'), (500, 'd'), (400, 'cd'), (100, 'c'), (90, 'xc'), (50, 'l'), (40, 'xl'), (10, 'x'), (9, 'ix'), (5, 'v'), (4, 'iv'), (1, 'i')):
            while n >= v:
                t, n = t + s, n - v
        return t.upper() if form in ('I', 'upperRoman') else t
    return '%02d' % n if form == 'decimalZero' else str(n)


def _word_mark(numbers, counts, num, lvl):
    """The bullet or number in front of a paragraph of a list; counts on."""
    if num in (None, '0') or num not in numbers:
        return ''
    key, levels = numbers[num]
    form, pattern, start = levels.get(lvl, ('bullet', '', 1))
    if form == 'none':
        return ''
    if form == 'bullet':
        return '•'
    have = counts.setdefault(key, {})
    have[lvl] = have.get(lvl, start - 1) + 1
    for k in [k for k in have if k > lvl]:
        del have[k]
    return re.sub(r'%(\d)', lambda m: _counted(have.get(int(m[1]) - 1, levels.get(int(m[1]) - 1, ('', '', 1))[2]), levels.get(int(m[1]) - 1, ('decimal',))[0]), pattern).strip() or '•'


def _column(letters):
    n = 0
    for c in letters:
        n = n * 26 + ord(c) - 64
    return n


_FORMS = {1: '0', 2: '0.00', 3: '#,##0', 4: '#,##0.00', 9: '0%', 10: '0.00%', 14: 'dd.mm.yyyy', 15: 'd-mmm-yy', 16: 'd-mmm', 17: 'mmm-yy', 18: 'h:mm', 19: 'h:mm:ss', 20: 'h:mm', 21: 'h:mm:ss', 22: 'dd.mm.yyyy h:mm',
          37: '#,##0', 38: '#,##0', 39: '#,##0.00', 40: '#,##0.00', 45: 'mm:ss', 46: '[h]:mm:ss', 47: 'mm:ss'}


def number_text(raw, form, german=True, early=False):
    """A number of a sheet the way it is seen: dates, percent, money, digits after the comma."""
    try:
        v = float(raw)
    except ValueError:
        return raw
    if v != v or abs(v) > 1e300:
        return raw
    form = (form or '').split(';')[0] if v >= 0 or ';' not in (form or '') else (form or '').split(';')[1]
    bare = re.sub(r'"[^"]*"|\\.|\[[^\]]*\]|_.', '', form).lower()
    if re.search(r'[dy]|h|m.*s|^m+$', bare) and not re.search(r'[0#?]', bare.replace('s.0', '').replace('ss.00', '')):
        if v < 0:
            return raw
        days, rest = divmod(round(v * 86400), 86400)
        clock = '%d:%02d' % (rest // 3600, rest % 3600 // 60) + (':%02d' % (rest % 60) if 's' in bare else '')
        if not re.search(r'[dy]', bare) and 'mmm' not in bare:
            return '%d:%02d' % (rest // 60 if not days else days * 1440 + rest // 60, rest % 60) if 'h' not in bare else '%d:%02d' % (days * 24 + rest // 3600, rest % 3600 // 60) + (':%02d' % (rest % 60) if 's' in bare else '') if '[h' in form.lower() else clock
        try:
            day = (datetime.date(1904, 1, 1) if early else datetime.date(1899, 12, 30)) + datetime.timedelta(days=days)
        except OverflowError:
            return raw
        if 'd' not in bare:
            t = '%02d.%d' % (day.month, day.year) if 'y' in bare else day.strftime('%m')
        else:
            t = ('%02d.%02d.' % (day.day, day.month) + (str(day.year) if 'y' in bare else '')) if german else day.strftime('%d %b' + (' %Y' if 'y' in bare else ''))
        return t + (' ' + clock if 'h' in bare else '')
    percent = '%' in bare
    if percent:
        v *= 100
    m = re.search(r'[0#?][0#?,. ]*', bare)
    if m:
        digits = m[0].strip()
        after = len(re.sub(r'[^0#?]', '', digits.split('.', 1)[1])) if '.' in digits else 0
        must = digits.split('.', 1)[1].count('0') if '.' in digits else 0
        scale = len(digits) - len(digits.rstrip(',')) if '.' not in digits else 0
        t = '%.*f' % (after, abs(v) / 1000 ** scale)
        if after > must:
            whole, frac = t.split('.')
            while len(frac) > must and frac.endswith('0'):
                frac = frac[:-1]
            t = whole + ('.' + frac if frac else '')
        thousand = ',' in digits.rstrip(',').split('.')[0]
    else:
        t = repr(abs(v)) if abs(v) < 1e15 and v != int(v) else '%d' % abs(v)
        if 'e' not in t and '.' in t and len(t.split('.')[1]) > 10:
            t = ('%.10f' % abs(v)).rstrip('0').rstrip('.')
        thousand = False
    if thousand and 'e' not in t:
        whole, dot, frac = t.partition('.')
        whole = re.sub(r'(?<=\d)(?=(?:\d{3})+$)', '\x01', whole)
        t = whole + dot + frac
    if german:
        t = t.replace('.', ',')
    t = t.replace('\x01', '.' if german else ',')
    if float(raw) < 0 and re.search(r'[1-9]', t):
        t = ('−' if False else '-') + t
    money = re.search(r'€|\$|£|EUR|USD|CHF', re.sub(r'\[\$([^\]-]*)[^\]]*\]', r'\1', form))
    if percent:
        t += ' %'
    elif money:
        t = t + ' ' + money[0] if german or money[0] in ('EUR', 'USD', 'CHF') else money[0] + t
    return t


def _open_rows(table, TB, said, places=False):
    """Rows of an OpenDocument table with what repeats: (cells, number of the row)."""
    at, cells = 0, 0
    for tr in table.iter(TB + 'table-row'):
        again = min(int(tr.get(TB + 'number-rows-repeated') or 1), 1_100_000)
        row = []
        for tc in tr:
            if tc.tag not in (TB + 'table-cell', TB + 'covered-table-cell'):
                continue
            k = min(int(tc.get(TB + 'number-columns-repeated') or 1), 17000)
            if tc.tag.endswith('covered-table-cell'):
                row += [[_plain(row[-1])] if row and not places else ''] * min(k, 400)
                continue
            v = said(tc)
            row += [v] * (k if v or k < 400 else 1)
        while row and not row[-1]:
            row.pop()
        at += 1
        if row:
            for i in range(min(again, 1000)):
                yield list(row), at + i
                cells += len(row)
                if cells > MAX_CELLS:
                    return
        at += again - 1


def _decode(data):
    """Text of a file whose way of writing is not known."""
    if data[:3] == b'\xef\xbb\xbf':
        return data[3:].decode('utf-8', 'replace')
    if data[:2] in (b'\xff\xfe', b'\xfe\xff'):
        return data.decode('utf-16', 'replace')
    m = re.search(rb'(?:charset|encoding)\s*=\s*["\']?([A-Za-z0-9_.:-]{3,20})', data[:3000])
    try:
        return data.decode('utf-8')
    except UnicodeDecodeError:
        pass
    if m:
        try:
            return data.decode(m[1].decode('ascii'), 'replace')
        except LookupError:
            pass
    if data.count(b'\0') > 0.3 * len(data):
        return data.decode('utf-16-le' if data[1:2] == b'\0' else 'utf-16-be', 'replace')
    return data.decode('cp1252', 'replace')


def text_parts(text, marks=False):
    """Plain text: empty lines part paragraphs, short lines stay lines. "marks": it is Markdown."""
    lines = text.replace('\r\n', '\n').replace('\r', '\n').replace('\f', '\n\n').expandtabs(4).split('\n')
    if len(lines) > 400_000:
        lines = lines[:400_000]
    if marks or sum(1 for x in lines[:3000] if re.match(r'#{1,6} \S|```|\|.*\|$', x)) >= 3:
        return _mark_parts(lines)
    out, group = [], []
    wide = sorted(len(x) for x in lines if x.strip())
    wide = wide[int(0.9 * (len(wide) - 1))] if wide else 0

    def close():
        if not group:
            return
        t = [x.strip() for x in group]
        if len(t) == 1 or max(map(len, t)) > 200:
            out.extend({'k': 'p', 't': x} for x in t)
        elif wide < 50 or sum(1 for a, b in zip(t, t[1:]) if len(a) + 1 + len(b.split(' ', 1)[0]) <= max(wide - 2, 50)) > 0.4 * (len(t) - 1):
            out.append({'k': 'l', 't': '\n'.join(t)})
        else:
            import native_layout
            out.append({'k': 'p', 't': native_layout._paragraph(t)})
        group.clear()
    for x in lines:
        m = re.match(r'(\s*)([-*•–]|\(?\d{1,3}[.)]|[a-z]\))\s+(\S.*)$', x)
        if not x.strip():
            close()
        elif m and (not group or out and out[-1]['k'] == 'i'):
            close()
            out.append({'k': 'i', 'm': '•' if m[2] in '-*•–' else m[2], 'd': min(5, len(m[1]) // 3), 't': m[3].strip()})
        elif out and out[-1]['k'] == 'i' and not group and re.match(r'\s{2,}\S', x):
            out[-1]['t'] += ' ' + x.strip()
        else:
            group.append(x)
    close()
    return out


def _mark_parts(lines):
    out, i = [], 0
    clean = lambda t: re.sub(r'(\*\*|__)(\S(?:.*?\S)?)\1', r'\2', re.sub(r'!?\[([^\]]*)\]\([^)]*\)', r'\1', t)).replace('`', '').strip()
    para = []

    def close():
        if para:
            out.append({'k': 'p', 't': clean(' '.join(x.strip() for x in para))})
            para.clear()
    while i < len(lines):
        x = lines[i]
        s = x.strip()
        m = re.match(r'(#{1,6})\s+(.*?)\s*#*$', s)
        n = re.match(r'(\s*)([-*+]|\d{1,3}[.)])\s+(\S.*)$', x)
        if s.startswith('```'):
            close()
            j = i + 1
            while j < len(lines) and not lines[j].strip().startswith('```'):
                j += 1
            if j > i + 1:
                out.append({'k': 'l', 't': '\n'.join(lines[i + 1:j]).rstrip()})
            i = j
        elif m:
            close()
            if clean(m[2]):
                out.append({'k': 'h', 'd': min(4, len(m[1])), 't': clean(m[2])})
        elif s.startswith('|') and i + 1 < len(lines) and re.match(r'\s*\|?[\s:|-]+\|?\s*$', lines[i + 1]) and '-' in lines[i + 1]:
            close()
            rows = [s]
            i += 2
            while i < len(lines) and lines[i].strip().startswith('|'):
                rows.append(lines[i].strip())
                i += 1
            t = _even([[clean(c) for c in r.strip('|').split('|')] for r in rows])
            if t:
                out.append({'k': 't', 'r': t})
            continue
        elif not s or re.match(r'([-*_])(?:\s*\1){2,}$', s):
            close()
        elif n:
            close()
            out.append({'k': 'i', 'm': '•' if n[2] in '-*+' else n[2], 'd': min(5, len(n[1]) // 2), 't': clean(n[3])})
        elif out and out[-1]['k'] == 'i' and not para and x[:1] in ' \t':
            out[-1]['t'] += ' ' + clean(s)
        else:
            para.append(s.lstrip('> '))
        i += 1
    close()
    return [p for p in out if p.get('t') or p.get('r')]


# ---- web pages -------------------------------------------------------------------------------------------------------------------------
_BLOCKS = {'p', 'div', 'section', 'article', 'main', 'blockquote', 'address', 'figure', 'figcaption', 'dl', 'dt', 'dd', 'header', 'footer', 'form', 'fieldset', 'body', 'aside', 'details', 'summary', 'center', 'caption', 'legend', 'hr'}
_SILENT = {'script', 'style', 'noscript', 'template', 'svg', 'math', 'head', 'nav', 'iframe', 'object', 'select', 'button', 'canvas', 'audio', 'video'}


class _Web(html.parser.HTMLParser):
    def __init__(self):
        super().__init__(convert_charrefs=True)
        self.out, self.text, self.off, self.head, self.lists, self.tables, self.pre, self.item = [], [], [], 0, [], [], 0, None

    def close_text(self):
        t = ''.join(self.text)
        self.text = []
        if self.pre:
            t = t.strip('\n')
        else:
            t = '\n'.join(x for x in (_SPACES.sub(' ', x).strip() for x in t.split('\x01')) if x)
        if not t.strip():
            return
        if self.head:
            self.out.append({'k': 'h', 'd': min(4, self.head), 't': t.replace('\n', ' ')})
        elif self.item is not None:
            self.out.append({'k': 'i', 'm': self.item, 'd': max(0, len(self.lists) - 1), 't': t.replace('\n', ' ')})
            self.item = None
        else:
            self.out.append({'k': 'l' if '\n' in t else 'p', 't': t})

    def handle_starttag(self, tag, attrs):
        if tag in _SILENT:
            if not (tag == 'math'):
                self.off.append(tag)
            return
        if self.off:
            return
        if tag == 'br':
            self.text.append('\x01')
        elif tag == 'img':
            a = dict(attrs).get('alt')
            if a and len(a) > 3 and self.tables == []:
                self.text.append(' [%s] ' % a.strip()[:200])
        elif tag in ('h1', 'h2', 'h3', 'h4', 'h5', 'h6'):
            self.close_text()
            self.head = int(tag[1])
        elif tag in ('ul', 'ol', 'menu'):
            self.close_text()
            a = dict(attrs)
            self.lists.append([tag == 'ol', int(a['start']) - 1 if (a.get('start') or '').isdigit() else 0, a.get('type') or '1'])
        elif tag == 'li':
            self.close_text()
            if self.lists and self.lists[-1][0]:
                self.lists[-1][1] += 1
                self.item = _counted(self.lists[-1][1], self.lists[-1][2]) + '.'
            else:
                self.item = '•'
        elif tag == 'table':
            self.close_text()
            self.tables.append({'rows': [], 'down': {}, 'was': (self.out, self.lists, self.item, self.head)})
            self.out, self.lists, self.item, self.head = [], [], None, 0
        elif tag == 'tr' and self.tables:
            self.cell()
            self.tables[-1]['rows'].append([])
        elif tag in ('td', 'th') and self.tables:
            self.cell()
            t = self.tables[-1]
            if not t['rows']:
                t['rows'].append([])
            a = dict(attrs)
            size = lambda k: min(200, int(a[k])) if (a.get(k) or '').isdigit() and int(a[k]) > 0 else 1
            t['open'] = size('rowspan'), size('colspan')
            self.out = []
        elif tag == 'pre':
            self.close_text()
            self.pre += 1
        elif tag in _BLOCKS:
            self.close_text()

    def cell(self):
        """Closes an open cell of the table."""
        self.close_text()
        t = self.tables[-1]
        if not t.get('open'):
            return
        (down, wide), t['open'] = t['open'], None
        v = '\n'.join((q.get('m', '') + ' ' if q['k'] == 'i' else '') + q['t'] if 't' in q else '\n'.join(' '.join(_plain(c) for c in r if _plain(c)) for r in q['r']) for q in self.out)
        self.out = []
        y, row = len(t['rows']) - 1, t['rows'][-1]
        while (y, len(row)) in t['down']:
            row.append([t['down'][y, len(row)]])
        x = len(row)
        for i in range(wide):
            row.append(v if not i else [v])
            for j in range(1, down):
                t['down'][y + j, x + i] = v

    def handle_endtag(self, tag):
        if tag in _SILENT:
            if tag in self.off:
                while self.off.pop() != tag:
                    pass
            return
        if self.off:
            return
        if tag in ('h1', 'h2', 'h3', 'h4', 'h5', 'h6'):
            self.close_text()
            self.head = 0
        elif tag in ('ul', 'ol', 'menu'):
            self.close_text()
            if self.lists:
                self.lists.pop()
            self.item = None
        elif tag == 'li':
            self.close_text()
            self.item = None
        elif tag in ('td', 'th', 'tr') and self.tables:
            self.cell()
        elif tag == 'table' and self.tables:
            self.cell()
            t = self.tables.pop()
            rest = self.out
            self.out, self.lists, self.item, self.head = t['was']
            for y, row in enumerate(t['rows']):
                while (y, len(row)) in t['down']:
                    row.append([t['down'][y, len(row)]])
            rows = _even(t['rows'])
            if rows and (len(rows) == 1 or len(rows[0]) == 1 or max(len(_plain(c)) for r in rows for c in r) > 1500):
                # a table that only puts the page in order
                self.out += [q for r in rows for c in r if isinstance(c, str) and c for q in ({'k': 'l' if '\n' in c else 'p', 't': c},)]
            elif rows:
                self.out.append({'k': 't', 'r': rows})
            self.out += rest
        elif tag == 'pre':
            self.close_text()
            self.pre = max(0, self.pre - 1)
        elif tag in _BLOCKS:
            self.close_text()

    def handle_data(self, data):
        if not self.off:
            self.text.append(data)


def web_parts(text):
    """The text of a web page or of a chapter of an e-book, without menus and programs."""
    w = _Web()
    w.feed(text.replace('\x01', ' ')[:20_000_000])
    w.close()
    while w.tables:
        w.handle_endtag('table')
    w.close_text()
    return w.out


# ---- RTF -------------------------------------------------------------------------------------------------------------------------------
_RTF = re.compile(rb"\\([a-z]{1,32})(-?\d{1,10})? ?|\\'([0-9a-fA-F]{2})|\\([^a-z])|([{}])|[\r\n]+|([^\\{}\r\n]+)")
_RTF_SKIP = {b'fonttbl', b'colortbl', b'stylesheet', b'info', b'pict', b'object', b'header', b'headerf', b'headerl', b'headerr', b'footer', b'footerf', b'footerl', b'footerr', b'themedata', b'datastore', b'listtable', b'listoverridetable',
             b'rsidtbl', b'generator', b'latentstyles', b'xmlnstbl', b'mmathPr', b'fldinst', b'bkmkstart', b'bkmkend', b'revtbl', b'filetbl', b'pntext', b'colorschememapping', b'nonshppict', b'shpinst'}
_RTF_PAGES = {b'ansi': 'cp1252', b'mac': 'mac_roman', b'pc': 'cp437', b'pca': 'cp850'}


def rtf_parts(data):
    page, out, text, rows, row = 'cp1252', [], [], [], []
    stack, skip, count, jump, bold, kept, inside, level, deep, mark = [], False, 1, 0, False, b'', False, 0, 0, 0
    styles = {int(m[1]): int(m[2]) for m in re.finditer(rb'\{\\s(\d+)[^{}]{0,2000} (?:heading|Heading|\xdcberschrift|\\\'dcberschrift) (\d);\}', data[:2_000_000])}
    styles.update({int(m[1]): int(m[2]) + 1 for m in re.finditer(rb'\{\\s(\d+)[^{}]{0,2000}?\\outlinelevel(\d)', data[:2_000_000]) if int(m[2]) < 9})

    def flush():
        nonlocal kept
        if kept:
            text.append(kept.decode(page, 'replace'))
            kept = b''

    def said():
        flush()
        t = '\n'.join(x for x in (_SPACES.sub(' ', x).strip() for x in ''.join(text).split('\x01')) if x)
        text.clear()
        return t

    def table():
        if rows:
            r = _even(list(rows))
            if r and len(r) > 1 and len(r[0]) > 1:
                out.append({'k': 't', 'r': r})
            elif r:
                out.extend({'k': 'p', 't': c} for x in r for c in x if c)
            rows.clear()
    for m in _RTF.finditer(data):
        word, arg = m[1], m[2]
        if m[5] == b'{':
            flush()
            stack.append((skip, count, bold))
            continue
        if m[5] == b'}':
            flush()
            if stack:
                skip, count, bold = stack.pop()
            mark = 0 if len(stack) < mark else mark
            continue
        if word is not None:
            if word == b'u' and arg is not None:
                if not skip:
                    flush()
                    k = int(arg) % 65536
                    text.append('•' if 0xf000 <= k < 0xf100 else '' if 0xdc00 <= k < 0xe000 else chr(k))
                    if 0xdc00 <= k < 0xe000 and text[-2:-1] and '\ud800' <= text[-2][-1:] < '\udc00':
                        text[-2] = text[-2][:-1] + chr(0x10000 + (ord(text[-2][-1]) - 0xd800) * 1024 + k - 0xdc00)
                jump = count
                continue
            if word in _RTF_SKIP:
                skip = True
            elif skip:
                pass
            elif word == b'uc':
                count = int(arg or 1)
            elif word == b'ansicpg':
                page = 'cp' + arg.decode() if arg else page
                try:
                    ''.encode(page)
                except LookupError:
                    page = 'cp1252'
            elif word in _RTF_PAGES:
                page = _RTF_PAGES[word]
            elif word in (b'par', b'sect', b'page'):
                if inside:
                    flush()
                    text.append('\x01')
                else:
                    t = said()
                    if t:
                        table()
                        m2 = re.match(r'([•·▪–-]|\(?\d{1,3}[.)])\s+(\S.*)$', t, re.S)
                        if level:
                            out.append({'k': 'h', 'd': min(4, level), 't': t.replace('\n', ' ')})
                        elif m2:
                            out.append({'k': 'i', 'm': '•' if m2[1] in '•·▪–-' else m2[1], 'd': min(5, deep), 't': m2[2].replace('\n', ' ')})
                        else:
                            out.append({'k': 'l' if '\n' in t else 'p', 't': t, 'b': int(bold and not styles)})
            elif word == b'line':
                flush()
                text.append('\x01')
            elif word == b'tab':
                flush()
                text.append('  ')
            elif word == b'b':
                bold = arg != b'0'
            elif word == b'plain':
                bold = False
            elif word == b's' and arg is not None and not mark:
                level = styles.get(int(arg), 0)
            elif word == b'outlinelevel' and arg is not None:
                level = int(arg) + 1 if int(arg) < 9 else 0
            elif word == b'ilvl' and arg is not None:
                deep = int(arg)
            elif word == b'intbl':
                inside = True
            elif word == b'listtext':
                mark = len(stack)       # the bullet stands in a group of its own; what is said there about a paragraph is not meant for this one
            elif word == b'pard' and not mark:
                inside, level, deep = False, 0, 0
            elif word == b'cell':
                row.append(said())
            elif word == b'row':
                rows.append(row[:])
                row.clear()
                inside = False
            elif word in (b'emdash', b'endash', b'bullet', b'lquote', b'rquote', b'ldblquote', b'rdblquote'):
                flush()
                text.append({b'emdash': '—', b'endash': '–', b'bullet': '•', b'lquote': '‘', b'rquote': '’', b'ldblquote': '“', b'rdblquote': '”'}[word])
        elif m[4] is not None:
            if m[4] == b'*':
                skip = True
            elif not skip and m[4] in (b'~', b'_', b'\\'):
                flush()
                text.append({b'~': ' ', b'_': '-', b'\\': '\\'}[m[4]])
        elif m[3] is not None:
            if jump:
                jump -= 1
            elif not skip:
                kept += bytes([int(m[3], 16)])
        elif m[6] is not None and not skip:
            raw = m[6]
            if jump:
                n = min(jump, len(raw))
                raw, jump = raw[n:], jump - n
            kept += raw
    t = said()
    table()
    if t:
        out.append({'k': 'p', 't': t})
    return [{'k': 'h', 'd': 2, 't': p['t']} if p.get('b') and p['k'] == 'p' and len(p['t']) < 100 and p['t'][-1:] not in '.,;:' else p for p in out]


# ---- Word before 2007 ------------------------------------------------------------------------------------------------------------------
def _u16(b, i):
    return int.from_bytes(b[i:i + 2], 'little')


def _u32(b, i):
    return int.from_bytes(b[i:i + 4], 'little')


def _streams(data):
    """The small file system inside of an old Office file: a function that gives a file by its name, and the names."""
    size, small = 1 << min(16, _u16(data, 30)), 1 << min(16, _u16(data, 32))
    if size not in (512, 4096) or small > size:
        raise KeyError
    sector = lambda n: data[(n + 1) * size:(n + 2) * size]
    difat = [_u32(data, 76 + 4 * i) for i in range(109)]
    n, seen = _u32(data, 68), 0
    while n < 0xfffffff0 and seen < 1000:
        s = sector(n)
        if len(s) < size:
            break
        difat += [_u32(s, 4 * i) for i in range(size // 4 - 1)]
        n, seen = _u32(s, size - 4), seen + 1
    fat = b''.join(sector(n) for n in difat if n < 0xfffffff0)

    def chain(n, table, get):
        out, seen = [], 0
        while n < 0xfffffff0 and 4 * n + 4 <= len(table) and seen <= len(table) // 4:
            out.append(get(n))
            n, seen = _u32(table, 4 * n), seen + 1
        return b''.join(out)
    folder, files = chain(_u32(data, 48), fat, sector), {}
    for i in range(0, len(folder) - 127, 128):
        e = folder[i:i + 128]
        files[e[:max(0, _u16(e, 64) - 2)].decode('utf-16-le', 'ignore')] = (_u32(e, 116), _u32(e, 120))
    mini = chain(files['Root Entry'][0], fat, sector) if 'Root Entry' in files else b''
    minifat = chain(_u32(data, 60), fat, sector)

    def stream(name):
        n, long = files[name]
        if long < _u32(data, 56):
            return chain(n, minifat, lambda k: mini[k * small:(k + 1) * small])[:long]
        return chain(n, fat, sector)[:long]
    return stream, files


def _looks_of(b):
    """What a list of paragraph settings says: {number of the setting: value}."""
    out, i = {}, 0
    while i + 2 < len(b):
        k = _u16(b, i)
        i += 2
        size = (1, 1, 2, 4, 2, 2, 0, 3)[k >> 13]
        if k >> 13 == 6:
            size = _u16(b, i) + 1 if k == 0xd608 else b[i] + 1
        out[k] = int.from_bytes(b[i:i + size], 'little') if size <= 4 else 0
        i += size
    return out


def _old_lists(doc, table):
    """The lists of an old Word file in the form of _word_numbers()."""
    at, long, n = _u32(doc, 0x2e2), _u32(doc, 0x2e6), 0
    kinds, i = {}, at + long
    if long < 2:
        return {}
    forms = {0: 'decimal', 1: 'upperRoman', 2: 'lowerRoman', 3: 'upperLetter', 4: 'lowerLetter', 22: 'decimalZero', 23: 'bullet', 255: 'none'}
    for k in range(min(_u16(table, at), 2000)):
        f, levels = table[at + 2 + 28 * k:at + 30 + 28 * k], {}
        for v in range(1 if f[26] & 1 else 9):
            head = table[i:i + 28]
            i += 28 + head[24] + head[25]
            n = _u16(table, i)
            text = table[i + 2:i + 2 + 2 * n].decode('utf-16-le', 'replace')
            i += 2 + 2 * n
            levels[v] = (forms.get(head[4], 'decimal'), ''.join('%' + str(ord(c) + 1) if ord(c) < 9 else c for c in text), _u32(head, 0) & 0xffff)
        kinds[_u32(f, 0)] = levels
    at, out = _u32(doc, 0x2ea), {}
    for k in range(min(_u32(table, at), 5000) if _u32(doc, 0x2ee) >= 4 else 0):
        lsid = _u32(table, at + 4 + 16 * k)
        if lsid in kinds:
            out[k + 1] = (lsid, kinds[lsid])
    return out


def _old_word(data):
    """The parts of a .doc file, or None when it is another old file. The text lies in pieces, the looks of its paragraphs in pages of their own."""
    try:
        stream, files = _streams(data)
        if 'WordDocument' not in files:
            return None
        doc = stream('WordDocument')
        if _u16(doc, 0) != 0xa5ec or _u16(doc, 2) < 101:
            return None
        if _u16(doc, 10) & 0x100:
            raise ValueError('This file is locked with a password.')
        table = stream('1Table' if _u16(doc, 10) & 0x200 else '0Table')
        at, long = _u32(doc, 0x1a2), _u32(doc, 0x1a6)
        clx, i = table[at:at + long], 0
        while i < len(clx) and clx[i] == 1:
            i += 3 + _u16(clx, i + 1)
        if i >= len(clx) or clx[i] != 2:
            return None
        plc = clx[i + 5:i + 5 + _u32(clx, i + 1)]
        n, main = (len(plc) - 4) // 12, _u32(doc, 0x4c)         # main: letters of the document itself, without foot notes and heads
        text, spots = [], []                                    # spots: (first letter, its place in the file, bytes for a letter)
        for k in range(n):
            a, b = _u32(plc, 4 * k), min(_u32(plc, 4 * k + 4), main)
            if a >= b:
                continue
            fc = _u32(plc, 4 * (n + 1) + 8 * k + 2)
            wide = 1 if fc & 0x40000000 else 2
            fc = (fc & 0x3fffffff) // 2 if wide == 1 else fc & 0x3fffffff
            t = doc[fc:fc + wide * (b - a)].decode('cp1252' if wide == 1 else 'utf-16-le', 'replace')
            spots.append((sum(map(len, text)), fc, wide))
            text.append(t)
    except (IndexError, KeyError, ZeroDivisionError, OverflowError, struct.error):
        return None
    text = ''.join(text)
    try:
        looks = _old_looks(doc, table)
        lists = _old_lists(doc, table)
    except (IndexError, KeyError, OverflowError):
        looks, lists = [], {}
    import bisect
    starts, firsts = [x[0] for x in looks], [x[0] for x in spots]

    def look(cp):
        k = bisect.bisect_right(firsts, cp) - 1
        if k < 0 or not looks:
            return 0, {}
        fc = spots[k][1] + (cp - spots[k][0]) * spots[k][2]
        j = bisect.bisect_right(starts, fc) - 1
        return looks[j][2:] if j >= 0 and fc < looks[j][1] else (0, {})
    out, rows, row, cell, counts = [], [], [], [], {}

    def close():
        got = _even(rows)
        if got:
            out.append({'k': 't', 'r': got})
        rows.clear()
    for m in re.finditer('([^\r\x07\x0c]*)([\r\x07\x0c]|$)', text):
        style, says = look(m.end(1))
        t = _old_fields(m[1])
        if m[2] == '\x07' or says.get(0x2416) or says.get(0x6649):
            if m[2] == '\x07' and (says.get(0x2417) or says.get(0x244c) or not looks and not t and row and not row[-1]):
                rows.append(row)
                row, cell = [], []
                continue
            if t:
                cell.append(t)
            if m[2] == '\x07' or says.get(0x244b):
                row.append('\n'.join(cell))
                cell = []
            continue
        if row:
            rows.append(row)
            row = []
        if not t:
            continue
        close()
        level = style if 1 <= style <= 9 else says[0x2640] + 1 if says.get(0x2640, 9) < 9 else 0
        mark = _word_mark(lists, counts, says.get(0x460b, 0), says.get(0x260a, 0)) if says.get(0x460b) in lists else ''
        if level:
            out.append({'k': 'h', 'd': min(4, level), 't': (mark + ' ' if mark and mark != '•' else '') + t.replace('\n', ' ')})
        elif mark:
            out.append({'k': 'i', 'm': mark, 'd': min(5, says.get(0x260a, 0)), 't': t.replace('\n', ' ')})
        else:
            out.append({'k': 'l' if '\n' in t else 'p', 't': t})
    if row:
        rows.append(row)
    close()
    return out


def _old_fields(t):
    """A paragraph without the commands behind page numbers, links and the like: only what is seen of them."""
    out, code = [], []
    for c in t:
        if c == '\x13':
            code.append(True)
        elif c == '\x14' and code:
            code[-1] = False
        elif c == '\x15' and code:
            code.pop()
        elif not any(code):
            out.append(c)
    t = ''.join(out).replace('\x1e', '-').replace('\x1f', '').replace('\x0b', '\n')
    return '\n'.join(x for x in (_SPACES.sub(' ', _UNSEEN.sub('', x)).strip() for x in t.split('\n')) if x)


def _old_looks(doc, table):
    """Where the settings of paragraphs begin and end in an old Word file: [(from, to, style, settings)]."""
    at, long = _u32(doc, 0x102), _u32(doc, 0x106)
    n, out = max(0, (long - 4) // 8), []
    for k in range(min(n, 200_000)):
        page = doc[(_u32(table, at + 4 * (n + 1) + 4 * k) & 0x3fffff) * 512:][:512]
        if len(page) < 512:
            continue
        many = page[511]
        for i in range(many):
            p = page[4 * (many + 1) + 13 * i] * 2
            if not p:
                out.append((_u32(page, 4 * i), _u32(page, 4 * i + 4), 0, {}))
                continue
            size, p = (2 * page[p] - 1, p + 1) if page[p] else (2 * page[p + 1], p + 2)
            out.append((_u32(page, 4 * i), _u32(page, 4 * i + 4), _u16(page, p), _looks_of(page[p + 2:p + size])))
    out.sort(key=lambda x: x[:2])
    return out
