"""GENESIS Update 31: documents written on the phone by GENESIS's own writers.

Word (.docx), Excel (.xlsx), PowerPoint (.pptx) and PDF from a small document model, usually parsed
from Markdown that the local model wrote. Pure Python standard library; no network, no third-party code.
"""
import datetime
import io
import re
import textwrap
import zipfile
import zlib
from xml.sax.saxutils import escape as _esc

import native_english
import native_letters
import native_sheets

MAX_BLOCKS = 2000
MAX_TEXT = 400000
KINDS = {
    'docx': ('application/vnd.openxmlformats-officedocument.wordprocessingml.document', '.docx'),
    'xlsx': ('application/vnd.openxmlformats-officedocument.spreadsheetml.sheet', '.xlsx'),
    'pptx': ('application/vnd.openxmlformats-officedocument.presentationml.presentation', '.pptx'),
    'pdf': ('application/pdf', '.pdf'),
}
_CTRL = re.compile('[\x00-\x08\x0b\x0c\x0e-\x1f\ufffe\uffff]')


def x(text):
    """XML-safe text: control characters removed, entities escaped."""
    return _esc(_CTRL.sub('', str(text)), {'"': '&quot;'})


# ---------------------------------------------------------------- document model
def parse_markdown(md):
    """Markdown subset to blocks: headings, paragraphs, bullets, numbers, tables, code, page breaks."""
    md = str(md or '')[:MAX_TEXT].replace('\r\n', '\n')
    blocks, para, lines = [], [], md.split('\n')

    def flush():
        if para:
            blocks.append({'type': 'paragraph', 'text': ' '.join(s.strip() for s in para)})
            para.clear()

    i = 0
    while i < len(lines) and len(blocks) < MAX_BLOCKS:
        line = lines[i]
        s = line.strip()
        if s.startswith('```'):
            flush()
            code = []
            i += 1
            while i < len(lines) and not lines[i].strip().startswith('```'):
                code.append(lines[i])
                i += 1
            blocks.append({'type': 'code', 'text': '\n'.join(code)})
            i += 1
            continue
        m = re.match(r'^(#{1,6})\s+(.*)$', s)
        if m:
            flush()
            blocks.append({'type': 'heading', 'level': len(m.group(1)), 'text': m.group(2).strip().strip('#').strip()})
        elif s in ('---', '***', '<pagebreak>', '\\pagebreak', '\\newpage'):
            flush()
            blocks.append({'type': 'pagebreak'})
        elif re.match(r'^[-*•]\s+', s):
            flush()
            items = []
            while i < len(lines) and re.match(r'^\s*[-*•]\s+', lines[i]):
                items.append(re.sub(r'^\[( |[xX])\] ', lambda m: '☐ ' if m[1] == ' ' else '☑ ', re.sub(r'^\s*[-*•]\s+', '', lines[i]).strip()))
                i += 1
            blocks.append({'type': 'bullets', 'items': items})
            continue
        elif re.match(r'^\d+[.)]\s+', s):
            flush()
            items, start = [], int(re.match(r'\d+', s)[0][:9])
            while i < len(lines) and re.match(r'^\s*\d+[.)]\s+', lines[i]):
                items.append(re.sub(r'^\s*\d+[.)]\s+', '', lines[i]).strip())
                i += 1
            blocks.append({'type': 'numbered', 'items': items, 'start': start})
            continue
        elif s.startswith('|') and s.endswith('|') and s.count('|') >= 2:
            flush()
            rows = []
            while i < len(lines) and lines[i].strip().startswith('|'):
                cells = [c.strip() for c in lines[i].strip().strip('|').split('|')]
                if not all(re.fullmatch(r':?-{2,}:?', c) for c in cells if c):
                    rows.append(cells)
                i += 1
            if rows:
                blocks.append({'type': 'table', 'rows': rows})
            continue
        elif not s:
            flush()
        else:
            para.append(s)
        i += 1
    flush()
    return blocks


def runs(text):
    """Splits **bold**, *italic* and `code` into (text, bold, italic, code) runs."""
    out = []
    for part in re.split(r'(\*\*[^*]+\*\*|`[^`]+`|(?<![*\w])\*[^*\s][^*]*\*(?![*\w]))', str(text)):
        if not part:
            continue
        if part.startswith('**') and part.endswith('**') and len(part) > 4:
            out.append((part[2:-2], True, False, False))
        elif part.startswith('`') and part.endswith('`') and len(part) > 2:
            out.append((part[1:-1], False, False, True))
        elif part.startswith('*') and part.endswith('*') and len(part) > 2:
            out.append((part[1:-1], False, True, False))
        else:
            out.append((part, False, False, False))
    return out


def plain(text):
    return ''.join(r[0] for r in runs(text))


def title_of(blocks, fallback='GENESIS'):
    for b in blocks:
        if b['type'] == 'heading':
            return plain(b['text'])[:120] or fallback
    for b in blocks:
        if b['type'] == 'paragraph':
            return ' '.join(plain(b['text']).split()[:8])[:120] or fallback
    return fallback


def _zip(files):
    buf = io.BytesIO()
    with zipfile.ZipFile(buf, 'w', zipfile.ZIP_DEFLATED) as z:
        for name, data in files:
            info = zipfile.ZipInfo(name, (2026, 1, 1, 0, 0, 0))
            info.compress_type = zipfile.ZIP_DEFLATED
            z.writestr(info, data if isinstance(data, bytes) else data.encode('utf-8'))
    return buf.getvalue()


def _core_props(title):
    now = datetime.datetime.now(datetime.timezone.utc).strftime('%Y-%m-%dT%H:%M:%SZ')
    return ('<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
            '<cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties" '
            'xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:dcterms="http://purl.org/dc/terms/" '
            'xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance">'
            f'<dc:title>{x(title)}</dc:title><dc:creator>GENESIS</dc:creator>'
            f'<dcterms:created xsi:type="dcterms:W3CDTF">{now}</dcterms:created></cp:coreProperties>')


def _language(german):
    """So the spelling check of the office program does not mark every word."""
    return 'de-DE' if german else 'en-US'


_RELS_HEAD = '<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">'
_R = 'http://schemas.openxmlformats.org/officeDocument/2006/relationships'


# ---------------------------------------------------------------- Word
def docx(blocks, title, german=True):
    W = 'xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"'
    body, lists = [], []

    def run_xml(t, bold=False, italic=False, code=False):
        props = ''
        if bold:
            props += '<w:b/>'
        if italic:
            props += '<w:i/>'
        if code:
            props += '<w:rFonts w:ascii="Courier New" w:hAnsi="Courier New"/>'
        parts = str(t).split('\n')
        out = ''
        for k, p in enumerate(parts):
            if k:
                out += '<w:r><w:br/></w:r>'
            out += f'<w:r>{"<w:rPr>" + props + "</w:rPr>" if props else ""}<w:t xml:space="preserve">{x(p)}</w:t></w:r>'
        return out

    def para(text, style=None, num=None):
        ppr = ''
        if style or num:
            ppr = '<w:pPr>' + (f'<w:pStyle w:val="{style}"/>' if style else '')
            if num:
                ppr += f'<w:numPr><w:ilvl w:val="0"/><w:numId w:val="{num}"/></w:numPr>'
            ppr += '</w:pPr>'
        return '<w:p>' + ppr + ''.join(run_xml(*r) for r in runs(text)) + '</w:p>'

    for b in blocks:
        t = b['type']
        if t == 'heading':
            body.append(para(b['text'], 'Heading%d' % min(3, b['level'])))
        elif t == 'paragraph':
            body.append(para(b['text']))
        elif t == 'bullets':
            body.extend(para(i, 'ListParagraph', 1) for i in b['items'])
        elif t == 'numbered':
            lists.append(b.get('start', 1))                                 # every list counts for itself, from the number it was written with
            body.extend(para(i, 'ListParagraph', len(lists) + 1) for i in b['items'])
        elif t == 'code':
            body.append('<w:p><w:pPr><w:pStyle w:val="Code"/></w:pPr>' + run_xml(b['text'], code=True) + '</w:p>')
        elif t == 'pagebreak':
            body.append('<w:p><w:r><w:br w:type="page"/></w:r></w:p>')
        elif t == 'table':
            width = max(len(r) for r in b['rows'])
            rows = ''
            for ri, r in enumerate(b['rows']):
                cells = ''
                for ci in range(width):
                    cell = r[ci] if ci < len(r) else ''
                    cells += f'<w:tc><w:tcPr><w:tcW w:w="{9072 // width}" w:type="dxa"/></w:tcPr>' + (para(f'**{cell}**') if ri == 0 and cell else para(cell)) + '</w:tc>'
                rows += '<w:tr>' + cells + '</w:tr>'
            body.append('<w:tbl><w:tblPr><w:tblStyle w:val="TableGrid"/><w:tblW w:w="0" w:type="auto"/>'
                        '<w:tblBorders>' + ''.join(f'<w:{s} w:val="single" w:sz="4" w:space="0" w:color="999999"/>' for s in ('top', 'left', 'bottom', 'right', 'insideH', 'insideV')) +
                        '</w:tblBorders></w:tblPr><w:tblGrid>' + f'<w:gridCol w:w="{9072 // width}"/>' * width + '</w:tblGrid>' + rows + '</w:tbl><w:p/>')
    document = (f'<?xml version="1.0" encoding="UTF-8" standalone="yes"?><w:document {W} xmlns:r="{_R}"><w:body>' + ''.join(body) +
                '<w:sectPr><w:pgSz w:w="11906" w:h="16838"/><w:pgMar w:top="1417" w:right="1417" w:bottom="1134" w:left="1417" w:header="708" w:footer="708" w:gutter="0"/></w:sectPr></w:body></w:document>')

    def style(sid, name, size, bold=True, base='Normal', extra=''):
        return (f'<w:style w:type="paragraph" w:styleId="{sid}"><w:name w:val="{name}"/><w:basedOn w:val="{base}"/><w:next w:val="Normal"/><w:qFormat/>'
                f'<w:pPr><w:keepNext/><w:spacing w:before="240" w:after="120"/>{extra}</w:pPr><w:rPr>{"<w:b/>" if bold else ""}<w:color w:val="4B2A8C"/><w:sz w:val="{size}"/></w:rPr></w:style>')
    styles = (f'<?xml version="1.0" encoding="UTF-8" standalone="yes"?><w:styles {W}>'
              '<w:docDefaults><w:rPrDefault><w:rPr><w:rFonts w:ascii="Calibri" w:hAnsi="Calibri" w:eastAsia="Calibri" w:cs="Calibri"/><w:sz w:val="22"/><w:lang w:val="' + _language(german) + '"/></w:rPr></w:rPrDefault>'
              '<w:pPrDefault><w:pPr><w:spacing w:after="120" w:line="276" w:lineRule="auto"/></w:pPr></w:pPrDefault></w:docDefaults>'
              '<w:style w:type="paragraph" w:default="1" w:styleId="Normal"><w:name w:val="Normal"/><w:qFormat/></w:style>'
              + style('Heading1', 'heading 1', 36, extra='<w:outlineLvl w:val="0"/>') + style('Heading2', 'heading 2', 30, extra='<w:outlineLvl w:val="1"/>')
              + style('Heading3', 'heading 3', 26, extra='<w:outlineLvl w:val="2"/>') +
              '<w:style w:type="paragraph" w:styleId="ListParagraph"><w:name w:val="List Paragraph"/><w:basedOn w:val="Normal"/><w:pPr><w:ind w:left="720"/><w:contextualSpacing/></w:pPr></w:style>'
              '<w:style w:type="paragraph" w:styleId="Code"><w:name w:val="Code"/><w:basedOn w:val="Normal"/><w:pPr><w:shd w:val="clear" w:color="auto" w:fill="F2F0F7"/><w:spacing w:after="0"/></w:pPr><w:rPr><w:sz w:val="19"/></w:rPr></w:style>'
              '<w:style w:type="table" w:styleId="TableGrid"><w:name w:val="Table Grid"/><w:tblPr><w:tblCellMar><w:left w:w="108" w:type="dxa"/><w:right w:w="108" w:type="dxa"/></w:tblCellMar></w:tblPr></w:style>'
              '</w:styles>')

    def abstract(aid, fmt, text):
        return (f'<w:abstractNum w:abstractNumId="{aid}"><w:multiLevelType w:val="singleLevel"/><w:lvl w:ilvl="0"><w:start w:val="1"/>'
                f'<w:numFmt w:val="{fmt}"/><w:lvlText w:val="{text}"/><w:lvlJc w:val="left"/><w:pPr><w:ind w:left="720" w:hanging="360"/></w:pPr></w:lvl></w:abstractNum>')
    numbering = (f'<?xml version="1.0" encoding="UTF-8" standalone="yes"?><w:numbering {W}>' + abstract(0, 'bullet', '•') + abstract(1, 'decimal', '%1.') +
                 '<w:num w:numId="1"><w:abstractNumId w:val="0"/></w:num>'
                 + ''.join(f'<w:num w:numId="{k}"><w:abstractNumId w:val="1"/><w:lvlOverride w:ilvl="0"><w:startOverride w:val="{start}"/></w:lvlOverride></w:num>' for k, start in enumerate(lists, 2)) + '</w:numbering>')
    types = ('<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">'
             '<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/>'
             '<Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>'
             '<Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/>'
             '<Override PartName="/word/numbering.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.numbering+xml"/>'
             '<Override PartName="/docProps/core.xml" ContentType="application/vnd.openxmlformats-package.core-properties+xml"/></Types>')
    rels = (_RELS_HEAD + f'<Relationship Id="rId1" Type="{_R}/officeDocument" Target="word/document.xml"/>'
            '<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties" Target="docProps/core.xml"/></Relationships>')
    doc_rels = (_RELS_HEAD + f'<Relationship Id="rId1" Type="{_R}/styles" Target="styles.xml"/><Relationship Id="rId2" Type="{_R}/numbering" Target="numbering.xml"/></Relationships>')
    return _zip([('[Content_Types].xml', types), ('_rels/.rels', rels), ('docProps/core.xml', _core_props(title)),
                 ('word/document.xml', document), ('word/styles.xml', styles), ('word/numbering.xml', numbering), ('word/_rels/document.xml.rels', doc_rels)])


# ---------------------------------------------------------------- Excel
def _col(n):
    s = ''
    n += 1
    while n:
        n, r = divmod(n - 1, 26)
        s = chr(65 + r) + s
    return s


def _number(value, mark=','):
    """German or English number text to float, or None. '1.234,5' -> 1234.5, '12%' -> 0.12. mark: the decimal sign when the writing does not say it."""
    v = native_sheets.number(value, mark)
    return None if v is None else float(v)


_BUILT_IN = {'': 0, '0': 1, '0.00': 2, '#,##0': 3, '#,##0.00': 4, '0%': 9, '0.00%': 10}      # number formats every spreadsheet knows by number


def xlsx(sheets, title, german=None):
    """sheets: [{'name': str, 'rows': [[cell, ...], ...]}]. Numbers become numbers with the look they were written with, complete '=…' cells formulas, codes like 01067 stay text.
    german: the language of the tables; it decides what 1.500 means when nothing else in the sheet says it."""
    sheets = [s for s in sheets if s.get('rows')][:200] or [{'name': '', 'rows': [['']]}]
    german = native_english.language() == 'de' if german is None else german
    files, names, known, looks = [], [], {}, []
    for idx, sh in enumerate(sheets, 1):
        name = re.sub(r'[\[\]:*?/\\]', ' ', str(sh.get('name') or f'Tabelle{idx}')).strip()[:31] or f'Tabelle{idx}'
        while name in names:
            name = (name[:28] + f' {idx}')[:31]
        names.append(name)
        known.setdefault(str(sh.get('name') or '').strip().lower(), name)       # so a formula finds the sheet by its heading, too
        known[name.lower()] = name
    for idx, sh in enumerate(sheets, 1):
        rows = [r[:16384] for r in sh['rows'][:100000]]
        width = max(len(r) for r in rows)
        widths = [10] * width
        data = []
        for ri, r in enumerate(native_sheets.read(rows, german, known)):
            line = []
            for ci, cell in enumerate(r):
                if cell is None:
                    continue
                ref = f'{_col(ci)}{ri + 1}'
                kind, text = cell[:2]
                widths[ci] = min(60, max(widths[ci], (len(text) if kind == 'text' else 12 if kind == 'formula' else len(str(rows[ri][ci]))) + 2))
                look = cell[2] if len(cell) > 2 else ''
                if look and look not in looks:
                    looks.append(look)
                style = ' s="1"' if ri == 0 else f' s="{looks.index(look) + 2}"' if look else ''
                if kind == 'number':
                    line.append(f'<c r="{ref}"{style}><v>{text}</v></c>')
                elif kind == 'formula':
                    line.append(f'<c r="{ref}"{style}><f>{x(text)}</f></c>')
                else:
                    # Text that merely starts with "=" (a broken or a blocked formula) is stored as text, never evaluated.
                    line.append(f'<c r="{ref}" t="inlineStr"{style}><is><t xml:space="preserve">{x(text)}</t></is></c>')
            data.append(f'<row r="{ri + 1}">' + ''.join(line) + '</row>')
        cols = '<cols>' + ''.join(f'<col min="{i + 1}" max="{i + 1}" width="{w}" customWidth="1"/>' for i, w in enumerate(widths)) + '</cols>'
        files.append((f'xl/worksheets/sheet{idx}.xml',
                      '<?xml version="1.0" encoding="UTF-8" standalone="yes"?><worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">'
                      '<sheetViews><sheetView workbookViewId="0"><pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews>'
                      + cols + '<sheetData>' + ''.join(data) + '</sheetData></worksheet>'))
    workbook = ('<?xml version="1.0" encoding="UTF-8" standalone="yes"?><workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" '
                f'xmlns:r="{_R}"><sheets>' + ''.join(f'<sheet name="{x(n)}" sheetId="{i}" r:id="rId{i}"/>' for i, n in enumerate(names, 1)) + '</sheets><calcPr calcId="191029" fullCalcOnLoad="1"/></workbook>')
    wb_rels = (_RELS_HEAD + ''.join(f'<Relationship Id="rId{i}" Type="{_R}/worksheet" Target="worksheets/sheet{i}.xml"/>' for i in range(1, len(names) + 1)) +
               f'<Relationship Id="rId{len(names) + 1}" Type="{_R}/styles" Target="styles.xml"/></Relationships>')
    own = [f for f in looks if f not in _BUILT_IN]
    styles = ('<?xml version="1.0" encoding="UTF-8" standalone="yes"?><styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">'
              + (f'<numFmts count="{len(own)}">' + ''.join(f'<numFmt numFmtId="{164 + i}" formatCode="{x(f)}"/>' for i, f in enumerate(own)) + '</numFmts>' if own else '') +
              '<fonts count="2"><font><sz val="11"/><name val="Calibri"/></font><font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font></fonts>'
              '<fills count="3"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill>'
              '<fill><patternFill patternType="solid"><fgColor rgb="FF5B3A9E"/><bgColor indexed="64"/></patternFill></fill></fills>'
              '<borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders>'
              '<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>'
              f'<cellXfs count="{len(looks) + 2}"><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>'
              '<xf numFmtId="0" fontId="1" fillId="2" borderId="0" xfId="0" applyFont="1" applyFill="1"/>'
              + ''.join(f'<xf numFmtId="{_BUILT_IN[f] if f in _BUILT_IN else 164 + own.index(f)}" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/>' for f in looks) + '</cellXfs>'
              '<cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles></styleSheet>')
    types = ('<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">'
             '<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/>'
             '<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>'
             '<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>'
             + ''.join(f'<Override PartName="/xl/worksheets/sheet{i}.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>' for i in range(1, len(names) + 1)) +
             '<Override PartName="/docProps/core.xml" ContentType="application/vnd.openxmlformats-package.core-properties+xml"/></Types>')
    rels = (_RELS_HEAD + f'<Relationship Id="rId1" Type="{_R}/officeDocument" Target="xl/workbook.xml"/>'
            '<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties" Target="docProps/core.xml"/></Relationships>')
    return _zip([('[Content_Types].xml', types), ('_rels/.rels', rels), ('docProps/core.xml', _core_props(title)), ('xl/workbook.xml', workbook),
                 ('xl/_rels/workbook.xml.rels', wb_rels), ('xl/styles.xml', styles)] + files)


def _cell_text(cell):
    """The words of a table cell without **bold**; a formula keeps its stars: =B2*(1+C2)*D2."""
    bare = cell.strip('` ')
    return bare if bare.startswith('=') else plain(cell)


def sheets_from_blocks(blocks, german=True):
    """Every Markdown table becomes a sheet named after the heading above it."""
    out, heading, sheet = [], None, 'Tabelle' if german else 'Sheet'
    for b in blocks:
        if b['type'] == 'heading':
            heading = plain(b['text'])
        elif b['type'] == 'table':
            out.append({'name': heading or f'{sheet}{len(out) + 1}', 'rows': [[_cell_text(c) for c in r] for r in b['rows']]})
    if not out:
        rows = [[plain(t)] for b in blocks for t in (b.get('items') or [b.get('text', '')]) if t]
        out.append({'name': f'{sheet}1', 'rows': [['Inhalt' if german else 'Content']] + rows})
    return out


# ---------------------------------------------------------------- PowerPoint
def slides_from_blocks(blocks, title):
    """'#'/'##' start a slide; bullets, numbers and paragraphs fill it."""
    slides, cur = [], None
    for b in blocks:
        if b['type'] == 'heading':
            cur = {'title': plain(b['text']), 'bullets': []}
            slides.append(cur)
            continue
        if cur is None:
            cur = {'title': title, 'bullets': []}
            slides.append(cur)
        if b['type'] == 'bullets':
            cur['bullets'].extend(plain(i) for i in b['items'])
        elif b['type'] == 'numbered':
            cur['bullets'].extend(f'{k}. {plain(i)}' for k, i in enumerate(b['items'], b.get('start', 1)))
        elif b['type'] in ('paragraph', 'code'):
            cur['bullets'].append(plain(b['text']))
        elif b['type'] == 'table':
            cur['bullets'].extend(' · '.join(plain(c) for c in r) for r in b['rows'])
    return slides or [{'title': title, 'bullets': []}]


_SIZES = ((2400, 12, 62), (2000, 14, 76), (1600, 18, 96))       # letters, how many lines a slide has room for, and letters in a line


def _high(point, wide):
    return sum(len(textwrap.wrap(row, wide)) or 1 for row in point.split('\n'))


def _pieces(point, high, wide):
    """A point that is longer than a slide, cut at the end of a sentence, else at a space."""
    out = []
    for part in re.split(r'(?<=[.!?…])\s+|\n', point):
        for row in [part] if _high(part, wide) <= high else ['\n'.join(rows) for rows in _packs(textwrap.wrap(part, wide), high)]:
            row = row.replace('\n', ' ')
            if out and _high(out[-1] + ' ' + row, wide) <= high:
                out[-1] += ' ' + row
            else:
                out.append(row)
    return out


def _packs(items, size):
    return [items[i:i + size] for i in range(0, len(items), size)]


def _filled(points, high, wide):
    out, used = [[]], 0
    for p in points:
        h = _high(p, wide)
        if out[-1] and used + h > high:
            out.append([]); used = 0
        out[-1].append(p); used += h
    return out


def spread(points):
    """[(letter size, points)]: what stands under one heading on one slide, or evenly on as many as it needs. Nothing is left out and no letter gets too small to read."""
    points = [p for p in points if p.strip()]
    for size, high, wide in _SIZES:
        if sum(_high(p, wide) for p in points) <= high:
            return [(size, points)]
    size, high, wide = _SIZES[1]
    points = [x_ for p in points for x_ in ([p] if _high(p, wide) <= high else _pieces(p, high, wide))]
    most = len(_filled(points, high, wide))
    even = next(h for h in range(1, high + 1) if len(_filled(points, h, wide)) == most)
    return [(size, part) for part in _filled(points, even, wide)]


_P = 'xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"'
_CX, _CY = 12192000, 6858000


def _sp(ident, name, x0, y0, cx, cy, paras, ph=None):
    phx = f'<p:nvPr><p:ph type="{ph}"/></p:nvPr>' if ph else '<p:nvPr/>'
    return (f'<p:sp><p:nvSpPr><p:cNvPr id="{ident}" name="{x(name)}"/><p:cNvSpPr><a:spLocks noGrp="1"/></p:cNvSpPr>{phx}</p:nvSpPr>'
            f'<p:spPr><a:xfrm><a:off x="{x0}" y="{y0}"/><a:ext cx="{cx}" cy="{cy}"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom></p:spPr>'
            f'<p:txBody><a:bodyPr wrap="square" anchor="t"><a:normAutofit/></a:bodyPr><a:lstStyle/>{paras}</p:txBody></p:sp>')


def _para(text, size, bold=False, color='FFFFFF', bullet=False, language='de-DE'):
    number = re.match(r'(\d{1,4})\. (?=\S)', text) if bullet else None
    mark = f'<a:buFont typeface="+mj-lt"/><a:buAutoNum type="arabicPeriod" startAt="{max(1, int(number[1]))}"/>' if number else '<a:buFont typeface="Arial"/><a:buChar char="•"/>'
    text = text[number.end():] if number else text
    ppr = f'<a:pPr marL="342900" indent="-342900">{mark}</a:pPr>' if bullet else '<a:pPr><a:buNone/></a:pPr>'
    look = f'lang="{language}" sz="{size}" b="{1 if bold else 0}" dirty="0"><a:solidFill><a:srgbClr val="{color}"/></a:solidFill></a:rPr>'
    return f'<a:p>{ppr}' + f'<a:br><a:rPr {look}</a:br>'.join(f'<a:r><a:rPr {look}<a:t>{x(row)}</a:t></a:r>' for row in str(text).split('\n')) + '</a:p>'


def pptx(slides, title, german=True):
    """slides: [{'title': str, 'bullets': [str]}]. Dark GENESIS look: black background, purple accent."""
    pages, language = [], _language(german)
    for s in slides:
        parts = spread([str(b) for b in s.get('bullets') or []])
        pages += [(str(s.get('title') or title) + (f' ({k}/{len(parts)})' if len(parts) > 1 else ''), size, points) for k, (size, points) in enumerate(parts, 1)]
    n = len(pages)
    slide_files = []
    for i, (head, size, bullets) in enumerate(pages, 1):
        body = ''.join(_para(b, size, bullet=True, color='EDEAF5', language=language) for b in bullets) or _para('', size, language=language)
        first = i == 1 and not bullets
        big = (4400 if len(head) <= 70 else 3200 if len(head) <= 150 else 2400) if first else 3200 if len(head) <= 95 else 2000
        title_shape = _sp(2, 'Title', 685800, 2400000 if first else 457200, _CX - 1371600, 1500000 if first else 1000000,
                          _para(head, big, True, 'B59CFF', language=language), 'title')
        accent = (f'<p:sp><p:nvSpPr><p:cNvPr id="4" name="Accent"/><p:cNvSpPr/><p:nvPr/></p:nvSpPr><p:spPr><a:xfrm><a:off x="685800" y="{3900000 if first else 1480000}"/>'
                  '<a:ext cx="1600000" cy="60000"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom><a:solidFill><a:srgbClr val="8B5CF6"/></a:solidFill></p:spPr></p:sp>')
        content = '' if first else _sp(3, 'Content', 685800, 1700000, _CX - 1371600, _CY - 2300000, body, 'body')
        xml = (f'<?xml version="1.0" encoding="UTF-8" standalone="yes"?><p:sld {_P}><p:cSld><p:bg><p:bgPr><a:solidFill><a:srgbClr val="0B0A10"/></a:solidFill><a:effectLst/></p:bgPr></p:bg>'
               '<p:spTree><p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="0" cy="0"/><a:chOff x="0" y="0"/><a:chExt cx="0" cy="0"/></a:xfrm></p:grpSpPr>'
               + title_shape + accent + content + '</p:spTree></p:cSld><p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr></p:sld>')
        slide_files.append((f'ppt/slides/slide{i}.xml', xml))
        slide_files.append((f'ppt/slides/_rels/slide{i}.xml.rels', _RELS_HEAD + f'<Relationship Id="rId1" Type="{_R}/slideLayout" Target="../slideLayouts/slideLayout1.xml"/></Relationships>'))
    presentation = (f'<?xml version="1.0" encoding="UTF-8" standalone="yes"?><p:presentation {_P} saveSubsetFonts="1">'
                    '<p:sldMasterIdLst><p:sldMasterId id="2147483648" r:id="rId1"/></p:sldMasterIdLst><p:sldIdLst>'
                    + ''.join(f'<p:sldId id="{255 + i}" r:id="rId{i + 2}"/>' for i in range(1, n + 1)) +
                    f'</p:sldIdLst><p:sldSz cx="{_CX}" cy="{_CY}"/><p:notesSz cx="6858000" cy="9144000"/></p:presentation>')
    pres_rels = (_RELS_HEAD + f'<Relationship Id="rId1" Type="{_R}/slideMaster" Target="slideMasters/slideMaster1.xml"/>'
                 f'<Relationship Id="rId2" Type="{_R}/theme" Target="theme/theme1.xml"/>'
                 + ''.join(f'<Relationship Id="rId{i + 2}" Type="{_R}/slide" Target="slides/slide{i}.xml"/>' for i in range(1, n + 1)) + '</Relationships>')
    empty_tree = ('<p:spTree><p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="0" cy="0"/>'
                  '<a:chOff x="0" y="0"/><a:chExt cx="0" cy="0"/></a:xfrm></p:grpSpPr></p:spTree>')
    master = (f'<?xml version="1.0" encoding="UTF-8" standalone="yes"?><p:sldMaster {_P}><p:cSld><p:bg><p:bgRef idx="1001"><a:schemeClr val="bg1"/></p:bgRef></p:bg>{empty_tree}</p:cSld>'
              '<p:clrMap bg1="dk1" tx1="lt1" bg2="dk2" tx2="lt2" accent1="accent1" accent2="accent2" accent3="accent3" accent4="accent4" accent5="accent5" accent6="accent6" hlink="hlink" folHlink="folHlink"/>'
              '<p:sldLayoutIdLst><p:sldLayoutId id="2147483649" r:id="rId1"/></p:sldLayoutIdLst><p:txStyles><p:titleStyle/><p:bodyStyle/><p:otherStyle/></p:txStyles></p:sldMaster>')
    master_rels = (_RELS_HEAD + f'<Relationship Id="rId1" Type="{_R}/slideLayout" Target="../slideLayouts/slideLayout1.xml"/>'
                   f'<Relationship Id="rId2" Type="{_R}/theme" Target="../theme/theme1.xml"/></Relationships>')
    layout = (f'<?xml version="1.0" encoding="UTF-8" standalone="yes"?><p:sldLayout {_P} type="obj" preserve="1"><p:cSld name="Title and Content">{empty_tree}</p:cSld>'
              '<p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr></p:sldLayout>')
    layout_rels = _RELS_HEAD + f'<Relationship Id="rId1" Type="{_R}/slideMaster" Target="../slideMasters/slideMaster1.xml"/></Relationships>'

    def clr(name, val):
        return f'<a:{name}><a:srgbClr val="{val}"/></a:{name}>'
    font = '<a:latin typeface="Calibri"/><a:ea typeface=""/><a:cs typeface=""/>'
    fill = '<a:solidFill><a:schemeClr val="phClr"/></a:solidFill>'
    line = '<a:ln w="9525"><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:ln>'
    theme = ('<?xml version="1.0" encoding="UTF-8" standalone="yes"?><a:theme xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" name="GENESIS">'
             '<a:themeElements><a:clrScheme name="GENESIS">' + clr('dk1', '0B0A10') + clr('lt1', 'FFFFFF') + clr('dk2', '1A1726') + clr('lt2', 'EDEAF5')
             + clr('accent1', '8B5CF6') + clr('accent2', 'B59CFF') + clr('accent3', '6D28D9') + clr('accent4', 'C4B5FD') + clr('accent5', '4C1D95') + clr('accent6', 'A78BFA')
             + clr('hlink', 'B59CFF') + clr('folHlink', '8B5CF6') + '</a:clrScheme>'
             f'<a:fontScheme name="GENESIS"><a:majorFont>{font}</a:majorFont><a:minorFont>{font}</a:minorFont></a:fontScheme>'
             f'<a:fmtScheme name="GENESIS"><a:fillStyleLst>{fill}{fill}{fill}</a:fillStyleLst><a:lnStyleLst>{line}{line}{line}</a:lnStyleLst>'
             '<a:effectStyleLst><a:effectStyle><a:effectLst/></a:effectStyle><a:effectStyle><a:effectLst/></a:effectStyle><a:effectStyle><a:effectLst/></a:effectStyle></a:effectStyleLst>'
             f'<a:bgFillStyleLst>{fill}{fill}{fill}</a:bgFillStyleLst></a:fmtScheme></a:themeElements></a:theme>')
    types = ('<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">'
             '<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/>'
             '<Override PartName="/ppt/presentation.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml"/>'
             '<Override PartName="/ppt/slideMasters/slideMaster1.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slideMaster+xml"/>'
             '<Override PartName="/ppt/slideLayouts/slideLayout1.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slideLayout+xml"/>'
             '<Override PartName="/ppt/theme/theme1.xml" ContentType="application/vnd.openxmlformats-officedocument.theme+xml"/>'
             + ''.join(f'<Override PartName="/ppt/slides/slide{i}.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slide+xml"/>' for i in range(1, n + 1)) +
             '<Override PartName="/docProps/core.xml" ContentType="application/vnd.openxmlformats-package.core-properties+xml"/></Types>')
    rels = (_RELS_HEAD + f'<Relationship Id="rId1" Type="{_R}/officeDocument" Target="ppt/presentation.xml"/>'
            '<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties" Target="docProps/core.xml"/></Relationships>')
    return _zip([('[Content_Types].xml', types), ('_rels/.rels', rels), ('docProps/core.xml', _core_props(title)), ('ppt/presentation.xml', presentation),
                 ('ppt/_rels/presentation.xml.rels', pres_rels), ('ppt/slideMasters/slideMaster1.xml', master),
                 ('ppt/slideMasters/_rels/slideMaster1.xml.rels', master_rels), ('ppt/slideLayouts/slideLayout1.xml', layout),
                 ('ppt/slideLayouts/_rels/slideLayout1.xml.rels', layout_rels), ('ppt/theme/theme1.xml', theme)] + slide_files)


# ---------------------------------------------------------------- PDF
BOLD = native_letters.BOLD
_W, _H, _M = 595.28, 841.89, 56.0                               # A4 and its margin
_INK, _VIOLET, _DARK, _GREY = (0.12, 0.11, 0.16), (0.29, 0.16, 0.55), (0.2, 0.2, 0.25), (0.5, 0.5, 0.55)


_UNIT = re.compile(r'(?<=\d) (?=[€$£%‰°]|(?:EUR|CHF|USD|km|cm|mm|m|kg|mg|g|ml|l|h|min|kWh|GB|MB|Uhr)(?![^\W\d_]))')      # 5 km stays on one line


def _marked(text):
    """The words with a sign where bold letters begin and end."""
    return ''.join(f'{BOLD}{t}{BOLD}' if bold else t for t, bold, _, _ in runs(text.replace(BOLD, '')))


def _said(blocks):
    """Everything a document says."""
    return '\n'.join(str(t) for b in blocks for t in [b.get('text', ''), *b.get('items', ()), *(c for r in b.get('rows', ()) for c in r)])


def _columns(rows, letters):
    """How wide the columns of a table are: every one as much as its words need, long texts share what is left."""
    count, total = max(map(len, rows)), _W - 2 * _M; least, wish = [24.0] * count, [24.0] * count
    for ri, r in enumerate(rows):
        for c, cell in enumerate(r):
            each = [sum(letters.widths(w, ri == 0)) * .0095 for w in _UNIT.sub('\xa0', letters.clean(_marked(cell)).strip()).split(' ')]
            least[c] = max(least[c], max(each) + 9); wish[c] = max(wish[c], sum(each) + 2.7 * len(each) + 9)
    if sum(wish) <= total:
        return [w + (total - sum(wish)) / count for w in wish]
    out, long = [0.0] * count, sorted(range(count), key=wish.__getitem__)
    while len(long) > 1 and wish[long[0]] <= total / len(long) and total - wish[long[0]] >= sum(least[c] for c in long[1:]):
        c = long.pop(0); out[c] = wish[c]; total -= wish[c]             # a short column stays on one line
    if sum(least[c] for c in long) >= total:                            # no room even for the single words: they are cut
        least = [min(w, total / len(long)) for w in least]
    more = sum(wish[c] - least[c] for c in long) or 1; free = total - sum(least[c] for c in long)
    for c in long:
        out[c] = least[c] + free * (wish[c] - least[c]) / more
    return out


def pdf(blocks, title, german=True):
    """A4 pages, Helvetica, headings, paragraphs, lists, simple tables, code, page breaks, page numbers."""
    letters = native_letters.Letters(_said(blocks))
    pages, ops = [], []
    y = [_H - _M]

    def new_page():
        if ops:
            pages.append(list(ops))
        ops.clear()
        y[0] = _H - _M

    def need(h):
        if y[0] - h < _M + 20:
            new_page()

    def line(text, size, bold=False, indent=0.0, color=_INK, font=None):
        need(size * 1.45)
        y[0] -= size * 1.45
        ops.append(letters.show(_M + indent, y[0], text, size, font or ('F2' if bold else 'F1'), color))

    def wrap(text, size, bold=False, width=_W - 2 * _M):
        """The lines of a text; only a word that is wider than a line is cut."""
        room, gap, out, cur, used, strong = width * 1000 / size, 278, [], None, 0, 0
        for word in _UNIT.sub('\xa0', letters.clean(text).strip()).split(' '):
            each = letters.widths(BOLD * strong + word, bold)[strong:]
            strong = (strong + word.count(BOLD)) % 2
            if cur is not None and used + gap + sum(each) <= room:
                cur += ' ' + word
                used += gap + sum(each)
                continue
            if cur is not None:
                out.append(cur)
            start = used = 0
            for k, w in enumerate(each):
                if used + w > room and k > start:
                    out.append(word[start:k])
                    start, used = k, 0
                used += w
            cur = word[start:]
        out.append(cur)
        for k in range(1, len(out)):                                    # bold words go on in the next line
            out[k] = BOLD * (out[k - 1].count(BOLD) % 2) + out[k]
        return out

    def row(cells, widths, head):
        """One row of a table where the page is now."""
        height, top, left = max(map(len, cells)) * 13 + 6, y[0], _M
        if head:
            ops.append(f'0.93 0.91 0.97 rg {_M:.2f} {top - height:.2f} {_W - 2 * _M:.2f} {height:.2f} re f')
        ops.append(f'0.6 0.6 0.65 RG 0.5 w {_M:.2f} {top - height:.2f} {_W - 2 * _M:.2f} {height:.2f} re S')
        for lines_, width in zip(cells, widths):
            for k, ln in enumerate(lines_):
                if ln:
                    ops.append(letters.show(left + 4, top - 13 - k * 13, ln, 9.5, 'F2' if head else 'F1'))
            left += width
        y[0] = top - height

    def table(rows):
        widths = _columns(rows, letters)
        cells = [[wrap(_marked(r[c]) if c < len(r) else '', 9.5, ri == 0, w - 8) for c, w in enumerate(widths)] for ri, r in enumerate(rows)]
        again = len(max(cells[0], key=len)) <= 4                        # the headings stand on every page, unless they are long texts
        whole = int((_H - 2 * _M - 26) // 13) - (len(max(cells[0], key=len)) + 1 if again else 0)
        for ri, rest in enumerate(cells):
            while rest:
                high, fits = len(max(rest, key=len)), int((y[0] - _M - 26) // 13)
                if high > fits and (high <= whole or fits < 3):
                    new_page()
                    if ri and again:
                        row(cells[0], widths, True)
                    fits = int((y[0] - _M - 26) // 13)
                row([lines_[:fits] for lines_ in rest], widths, ri == 0)
                rest = [lines_[fits:] for lines_ in rest] if high > fits else None

    for b in blocks:
        t = b['type']
        if t == 'heading':
            size = {1: 20, 2: 16}.get(b['level'], 13)
            y[0] -= 6
            need(size * 3)
            for ln in wrap(plain(b['text']), size, True):
                line(ln, size, True, color=_VIOLET)
            y[0] -= 2
        elif t == 'paragraph':
            for ln in wrap(_marked(b['text']), 11):
                line(ln, 11)
            y[0] -= 6
        elif t in ('bullets', 'numbered'):
            marks = ['\u2022' if t == 'bullets' else f'{k}.' for k in range(b.get('start', 1), b.get('start', 1) + len(b['items']))]
            indent = max(18.0, max((sum(letters.widths(m)) for m in marks), default=0) * .011 + 7)
            for mark, item in zip(marks, b['items']):
                for j, ln in enumerate(wrap(_marked(item), 11, width=_W - 2 * _M - indent)):
                    line(ln, 11, indent=indent)
                    if j == 0:
                        ops.append(letters.show(_M + 2, y[0], mark, 11, color=_VIOLET))
            y[0] -= 6
        elif t == 'code':
            for raw in b['text'].split('\n'):
                raw = letters.clean(raw.replace('\t', '    ')).rstrip()
                for k in range(0, max(1, len(raw)), 88):                # 88 letters of 5.4 points fill a line
                    line(raw[k:k + 88], 9, indent=6, font='F3', color=_DARK)
            y[0] -= 6
        elif t == 'table':
            y[0] -= 5
            table(b['rows'])
            y[0] -= 10
        elif t == 'pagebreak':
            new_page()
    if letters.missing:
        n = len(letters.missing)
        note = (f'{n} {"Wort hat" if n == 1 else "Wörter haben"} hier Zeichen, die nur eine Word-Datei zeigen kann.' if german else
                f'{n} {"word has" if n == 1 else "words have"} letters here that only a Word file can show.')
        line(note, 8, color=_GREY)
    if ops or not pages:
        pages.append(list(ops))
    # Assemble objects: 1 catalog, 2 pages, 3-5 fonts, 6 info, then page/content pairs, then the fonts of other letters.
    objs = {1: f'<< /Type /Catalog /Pages 2 0 R /Lang ({_language(german)}) >>',
            3: '<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>',
            4: '<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold /Encoding /WinAnsiEncoding >>',
            5: '<< /Type /Font /Subtype /Type1 /BaseFont /Courier /Encoding /WinAnsiEncoding >>',
            6: f'<< /Title {native_letters.words(title)} /Creator (GENESIS) /Producer (GENESIS) >>'}
    for i, page_ops in enumerate(pages, 1):
        page_ops.append(letters.show(_W / 2 - 10, _M / 2, f'{i} / {len(pages)}', 8, color=_GREY))
    more, fonts = letters.objects(7 + 2 * len(pages))               # after the last word: only now it is known which letters were used
    objs.update(more)
    kids, nxt = [], 7
    for page_ops in pages:
        stream = zlib.compress('\n'.join(page_ops).encode('latin-1', 'replace'))       # the letters are cp1252 bytes already
        objs[nxt + 1] = ('<< /Filter /FlateDecode /Length %d >>\nstream\n' % len(stream)).encode('latin-1') + stream + b'\nendstream'
        objs[nxt] = (f'<< /Type /Page /Parent 2 0 R /MediaBox [0 0 {_W} {_H}] /Resources << /Font << /F1 3 0 R /F2 4 0 R /F3 5 0 R {fonts} >> >> '
                     f'/Contents {nxt + 1} 0 R >>')
        kids.append(f'{nxt} 0 R')
        nxt += 2
    objs[2] = f'<< /Type /Pages /Kids [{" ".join(kids)}] /Count {len(kids)} >>'
    out = io.BytesIO()
    out.write(b'%PDF-1.4\n%\xe2\xe3\xcf\xd3\n')
    offsets = {}
    for k in sorted(objs):
        offsets[k] = out.tell()
        body = objs[k] if isinstance(objs[k], bytes) else objs[k].encode('latin-1', 'replace')
        out.write(f'{k} 0 obj\n'.encode() + body + b'\nendobj\n')
    xref = out.tell()
    count = max(objs) + 1
    out.write(f'xref\n0 {count}\n0000000000 65535 f \n'.encode())
    for k in range(1, count):
        out.write((f'{offsets[k]:010d} 00000 n \n' if k in offsets else '0000000000 65535 f \n').encode())
    out.write(f'trailer\n<< /Size {count} /Root 1 0 R /Info 6 0 R >>\nstartxref\n{xref}\n%%EOF\n'.encode())
    return out.getvalue()


# ---------------------------------------------------------------- entry point
def build(kind, markdown, title=None):
    """Returns (bytes, mime, extension, title) for kind in docx/xlsx/pptx/pdf."""
    if kind not in KINDS:
        raise ValueError('Unknown document type.')
    if not isinstance(markdown, str) or not markdown.strip():
        raise ValueError('The document has no content.')
    if len(markdown) > MAX_TEXT:
        raise ValueError('The document is too long.')
    blocks = parse_markdown(markdown)
    name = ' '.join(str(title or '').split())[:120] or title_of(blocks)
    german = native_sheets.is_german(markdown, native_english.language() == 'de')
    if kind == 'docx':
        data = docx(blocks, name, german)
    elif kind == 'xlsx':
        data = xlsx(sheets_from_blocks(blocks, german), name, german)
    elif kind == 'pptx':
        data = pptx(slides_from_blocks(blocks, name), name, german)
    else:
        data = pdf(blocks, name, german)
    mime, ext = KINDS[kind]
    return data, mime, ext, name


_KIND_WORDS = (
    ('pptx', r'\b(?:powerpoint|pptx|präsentation|praesentation|presentation|folien|slides?|slide deck)\b'),
    ('xlsx', r'\b(?:excel|xlsx|tabelle|spreadsheet|kalkulation|tabellenkalkulation|sheet)\b'),
    ('pdf', r'\bpdf\b'),
    ('docx', r'\b(?:word|docx|dokument|document|brief|letter|bericht|report|lebenslauf|cv|resume|aufsatz|essay|vertrag|contract)\b'),
)


def kind_from_text(text):
    """Which document the owner asked for, or None."""
    t = str(text or '').lower()
    for kind, pattern in _KIND_WORDS:
        if re.search(pattern, t):
            return kind
    return None


def writing_prompt(kind, request, language='de'):
    """Instructions for the local model so its Markdown converts cleanly into the requested file."""
    de = language == 'de'
    shape = {
        'docx': ('Schreibe ein vollständiges Dokument in Markdown: eine Überschrift mit #, Abschnitte mit ##, Absätze, Listen mit - und bei Bedarf Tabellen mit |.',
                 'Write a complete document in Markdown: one # title, ## sections, paragraphs, - lists and | tables where useful.'),
        'pdf': ('Schreibe ein vollständiges Dokument in Markdown: eine Überschrift mit #, Abschnitte mit ##, Absätze, Listen mit - und bei Bedarf Tabellen mit |.',
                'Write a complete document in Markdown: one # title, ## sections, paragraphs, - lists and | tables where useful.'),
        'xlsx': ('Schreibe die Daten als Markdown-Tabellen (Zeilen mit |, erste Zeile Spaltennamen). Zahlen ohne Einheit in eigene Spalten. Formeln dürfen mit = beginnen. Vor jeder Tabelle eine ## Überschrift als Blattname.',
                 'Write the data as Markdown tables (| rows, first row column names). Put numbers without units in their own columns. Formulas may start with =. Put a ## heading before each table as the sheet name.'),
        'pptx': ('Schreibe eine Präsentation in Markdown: # Titel der ersten Folie, dann für jede Folie ## Folientitel und 3–6 kurze Stichpunkte mit -.',
                 'Write a presentation in Markdown: # title of the first slide, then for every slide a ## slide title and 3–6 short - bullet points.'),
    }[kind]
    return (shape[0] if de else shape[1]) + ('\nAufgabe: ' if de else '\nTask: ') + str(request)[:4000] + ('\nNur das Dokument ausgeben, keine Erklärungen davor oder danach.' if de else '\nOutput only the document, no explanation before or after.')
