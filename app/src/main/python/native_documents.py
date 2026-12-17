"""GENESIS Update 31: documents written on the phone by GENESIS's own writers.

Word (.docx), Excel (.xlsx), PowerPoint (.pptx) and PDF from a small document model, usually parsed
from Markdown that the local model wrote. Pure Python standard library; no network, no third-party code.
"""
import datetime
import io
import re
import zipfile
from xml.sax.saxutils import escape as _esc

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
                items.append(re.sub(r'^\s*[-*•]\s+', '', lines[i]).strip())
                i += 1
            blocks.append({'type': 'bullets', 'items': items})
            continue
        elif re.match(r'^\d+[.)]\s+', s):
            flush()
            items = []
            while i < len(lines) and re.match(r'^\s*\d+[.)]\s+', lines[i]):
                items.append(re.sub(r'^\s*\d+[.)]\s+', '', lines[i]).strip())
                i += 1
            blocks.append({'type': 'numbered', 'items': items})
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


_RELS_HEAD = '<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">'
_R = 'http://schemas.openxmlformats.org/officeDocument/2006/relationships'


# ---------------------------------------------------------------- Word
def docx(blocks, title):
    W = 'xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"'
    body = []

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
            body.extend(para(i, 'ListParagraph', 2) for i in b['items'])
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
              '<w:docDefaults><w:rPrDefault><w:rPr><w:rFonts w:ascii="Calibri" w:hAnsi="Calibri" w:eastAsia="Calibri" w:cs="Calibri"/><w:sz w:val="22"/><w:lang w:val="de-DE"/></w:rPr></w:rPrDefault>'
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
                 '<w:num w:numId="1"><w:abstractNumId w:val="0"/></w:num><w:num w:numId="2"><w:abstractNumId w:val="1"/></w:num></w:numbering>')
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


_NUMBER = re.compile(r'^[-+]?(?:\d{1,3}(?:[.,]\d{3})+|\d+)(?:[.,]\d+)?%?$')


def _number(value):
    """German or English number text to float, or None. '1.234,5' -> 1234.5, '12%' -> 0.12."""
    s = str(value).strip().replace('\u00a0', '').replace(' ', '')
    for sym in ('€', '$', '£'):
        s = s.replace(sym, '')
    if not s or not _NUMBER.match(s):
        return None
    pct = s.endswith('%')
    s = s.rstrip('%')
    if ',' in s and '.' in s:
        s = s.replace('.', '').replace(',', '.') if s.rfind(',') > s.rfind('.') else s.replace(',', '')
    elif ',' in s:
        head, _, tail = s.rpartition(',')
        s = s.replace(',', '') if len(tail) == 3 and head.replace('-', '').isdigit() and len(head.lstrip('-+')) <= 3 else s.replace(',', '.')
    elif s.count('.') > 1:
        s = s.replace('.', '')
    try:
        v = float(s)
    except ValueError:
        return None
    return v / 100 if pct else v


_SAFE_FORMULA = re.compile(r'^=[A-Z0-9_ (),.:;+\-*/<>=&"$%!]{1,500}$')
_BLOCKED_FUNCS = re.compile(r'(?i)\b(?:WEBSERVICE|FILTERXML|HYPERLINK|IMPORTDATA|IMPORTXML|IMPORTHTML|IMPORTRANGE|IMAGE|CALL|REGISTER|EXEC|DDE)\s*\(')


def xlsx(sheets, title):
    """sheets: [{'name': str, 'rows': [[cell, ...], ...]}]. Numbers become numbers, safe '=…' cells formulas."""
    sheets = [s for s in sheets if s.get('rows')][:20] or [{'name': 'Tabelle1', 'rows': [['']]}]
    files, names = [], []
    for idx, sh in enumerate(sheets, 1):
        name = re.sub(r'[\[\]:*?/\\]', ' ', str(sh.get('name') or f'Tabelle{idx}')).strip()[:31] or f'Tabelle{idx}'
        while name in names:
            name = (name[:28] + f' {idx}')[:31]
        names.append(name)
        rows = sh['rows'][:100000]
        width = max(len(r) for r in rows)
        widths = [10] * width
        data = []
        for ri, r in enumerate(rows):
            cells = []
            for ci, raw in enumerate(r[:16384]):
                ref = f'{_col(ci)}{ri + 1}'
                value = '' if raw is None else raw
                text = str(value)
                widths[ci] = min(60, max(widths[ci], len(text) + 2))
                style = ' s="1"' if ri == 0 else ''
                if isinstance(value, (int, float)) and not isinstance(value, bool):
                    cells.append(f'<c r="{ref}"{style}><v>{value!r}</v></c>')
                elif text.startswith('=') and _SAFE_FORMULA.match(text.upper()) and not _BLOCKED_FUNCS.search(text):
                    cells.append(f'<c r="{ref}"{style}><f>{x(text[1:])}</f></c>')
                elif ri > 0 and _number(text) is not None:
                    num = _number(text)
                    pstyle = ' s="2"' if text.strip().endswith('%') else style
                    cells.append(f'<c r="{ref}"{pstyle}><v>{num!r}</v></c>')
                elif text:
                    # Text that merely starts with "=" (or a blocked formula) is stored as text, never evaluated.
                    cells.append(f'<c r="{ref}" t="inlineStr"{style}><is><t xml:space="preserve">{x(text)}</t></is></c>')
            data.append(f'<row r="{ri + 1}">' + ''.join(cells) + '</row>')
        cols = '<cols>' + ''.join(f'<col min="{i + 1}" max="{i + 1}" width="{w}" customWidth="1"/>' for i, w in enumerate(widths)) + '</cols>'
        files.append((f'xl/worksheets/sheet{idx}.xml',
                      '<?xml version="1.0" encoding="UTF-8" standalone="yes"?><worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">'
                      '<sheetViews><sheetView workbookViewId="0"><pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews>'
                      + cols + '<sheetData>' + ''.join(data) + '</sheetData></worksheet>'))
    workbook = ('<?xml version="1.0" encoding="UTF-8" standalone="yes"?><workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" '
                f'xmlns:r="{_R}"><sheets>' + ''.join(f'<sheet name="{x(n)}" sheetId="{i}" r:id="rId{i}"/>' for i, n in enumerate(names, 1)) + '</sheets></workbook>')
    wb_rels = (_RELS_HEAD + ''.join(f'<Relationship Id="rId{i}" Type="{_R}/worksheet" Target="worksheets/sheet{i}.xml"/>' for i in range(1, len(names) + 1)) +
               f'<Relationship Id="rId{len(names) + 1}" Type="{_R}/styles" Target="styles.xml"/></Relationships>')
    styles = ('<?xml version="1.0" encoding="UTF-8" standalone="yes"?><styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">'
              '<fonts count="2"><font><sz val="11"/><name val="Calibri"/></font><font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font></fonts>'
              '<fills count="3"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill>'
              '<fill><patternFill patternType="solid"><fgColor rgb="FF5B3A9E"/><bgColor indexed="64"/></patternFill></fill></fills>'
              '<borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders>'
              '<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>'
              '<cellXfs count="3"><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>'
              '<xf numFmtId="0" fontId="1" fillId="2" borderId="0" xfId="0" applyFont="1" applyFill="1"/>'
              '<xf numFmtId="10" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/></cellXfs>'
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


def sheets_from_blocks(blocks):
    """Every Markdown table becomes a sheet named after the heading above it."""
    out, heading = [], None
    for b in blocks:
        if b['type'] == 'heading':
            heading = plain(b['text'])
        elif b['type'] == 'table':
            out.append({'name': heading or f'Tabelle{len(out) + 1}', 'rows': [[plain(c) for c in r] for r in b['rows']]})
    if not out:
        rows = [[plain(t)] for b in blocks for t in (b.get('items') or [b.get('text', '')]) if t]
        out.append({'name': 'Tabelle1', 'rows': [['Inhalt']] + rows})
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
        if b['type'] in ('bullets', 'numbered'):
            cur['bullets'].extend(plain(i) for i in b['items'])
        elif b['type'] in ('paragraph', 'code'):
            cur['bullets'].append(plain(b['text']))
        elif b['type'] == 'table':
            cur['bullets'].extend(' · '.join(plain(c) for c in r) for r in b['rows'])
    return slides[:200] or [{'title': title, 'bullets': []}]


_P = 'xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"'
_CX, _CY = 12192000, 6858000


def _sp(ident, name, x0, y0, cx, cy, paras, ph=None):
    phx = f'<p:nvPr><p:ph type="{ph}"/></p:nvPr>' if ph else '<p:nvPr/>'
    return (f'<p:sp><p:nvSpPr><p:cNvPr id="{ident}" name="{x(name)}"/><p:cNvSpPr><a:spLocks noGrp="1"/></p:cNvSpPr>{phx}</p:nvSpPr>'
            f'<p:spPr><a:xfrm><a:off x="{x0}" y="{y0}"/><a:ext cx="{cx}" cy="{cy}"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom></p:spPr>'
            f'<p:txBody><a:bodyPr wrap="square" anchor="t"><a:normAutofit/></a:bodyPr><a:lstStyle/>{paras}</p:txBody></p:sp>')


def _para(text, size, bold=False, color='FFFFFF', bullet=False):
    ppr = ('<a:pPr marL="342900" indent="-342900"><a:buFont typeface="Arial"/><a:buChar char="•"/></a:pPr>' if bullet else '<a:pPr><a:buNone/></a:pPr>')
    return (f'<a:p>{ppr}<a:r><a:rPr lang="de-DE" sz="{size}" b="{1 if bold else 0}" dirty="0"><a:solidFill><a:srgbClr val="{color}"/></a:solidFill></a:rPr>'
            f'<a:t>{x(text)}</a:t></a:r></a:p>')


def pptx(slides, title):
    """slides: [{'title': str, 'bullets': [str]}]. Dark GENESIS look: black background, purple accent."""
    n = len(slides)
    slide_files = []
    for i, s in enumerate(slides, 1):
        bullets = s.get('bullets') or []
        size = 2400 if len(bullets) <= 5 else 2000 if len(bullets) <= 8 else 1600
        body = ''.join(_para(b[:400], size, bullet=True, color='EDEAF5') for b in bullets[:14]) or _para('', size)
        first = i == 1 and not bullets
        title_shape = _sp(2, 'Title', 685800, 2400000 if first else 457200, _CX - 1371600, 1500000 if first else 1000000,
                          _para(s.get('title') or title, 4400 if first else 3200, True, 'B59CFF'), 'title')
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
# Helvetica / Helvetica-Bold advance widths (1/1000 em) for ASCII 32..126 (Adobe AFM).
_HV = [278, 278, 355, 556, 556, 889, 667, 191, 333, 333, 389, 584, 278, 333, 278, 278, 556, 556, 556, 556, 556, 556, 556, 556, 556, 556, 278, 278, 584, 584, 584, 556,
       1015, 667, 667, 722, 722, 667, 611, 778, 722, 278, 500, 667, 556, 833, 722, 778, 667, 778, 722, 667, 611, 722, 667, 944, 667, 667, 611, 278, 278, 278, 469, 556,
       333, 556, 556, 500, 556, 556, 278, 556, 556, 222, 222, 500, 222, 833, 556, 556, 556, 556, 333, 500, 278, 556, 500, 722, 500, 500, 500, 334, 260, 334, 584]
_HB = [278, 333, 474, 556, 556, 889, 722, 238, 333, 333, 389, 584, 278, 333, 278, 278, 556, 556, 556, 556, 556, 556, 556, 556, 556, 556, 333, 333, 584, 584, 584, 611,
       975, 722, 722, 722, 722, 667, 611, 778, 722, 278, 556, 722, 611, 833, 722, 778, 667, 778, 722, 667, 611, 722, 667, 944, 667, 667, 611, 333, 278, 333, 584, 556,
       333, 556, 611, 556, 611, 556, 333, 611, 611, 278, 278, 556, 278, 889, 611, 611, 611, 611, 389, 556, 333, 611, 556, 778, 556, 556, 500, 389, 280, 389, 584]


def _win(text):
    """Text in WinAnsi (cp1252) for the standard PDF fonts; unsupported characters become '?'."""
    t = str(text).replace('\u2011', '-').replace('\u00ad', '')
    return t.encode('cp1252', 'replace').decode('cp1252')


def _width(text, size, bold=False):
    table = _HB if bold else _HV
    w = 0
    for ch in text:
        o = ord(ch)
        w += table[o - 32] if 32 <= o <= 126 else 556
    return w * size / 1000.0


def _pdf_str(text):
    b = _win(text).encode('cp1252', 'replace')
    return '(' + b.replace(b'\\', b'\\\\').replace(b'(', b'\\(').replace(b')', b'\\)').decode('latin-1') + ')'


def pdf(blocks, title):
    """A4 pages, Helvetica, headings, paragraphs, lists, simple tables, code, page breaks, page numbers."""
    W, H, M = 595.28, 841.89, 56.0
    pages, ops = [], []
    y = [H - M]

    def new_page():
        if ops:
            pages.append(list(ops))
        ops.clear()
        y[0] = H - M

    def need(h):
        if y[0] - h < M + 20:
            new_page()

    def line(text, size, bold=False, indent=0.0, color=(0.12, 0.11, 0.16), font=None):
        need(size * 1.45)
        y[0] -= size * 1.45
        f = font or ('F2' if bold else 'F1')
        ops.append(f'BT /{f} {size} Tf {color[0]} {color[1]} {color[2]} rg {M + indent:.2f} {y[0]:.2f} Td {_pdf_str(text)} Tj ET')

    def wrap(text, size, bold=False, width=W - 2 * M):
        out, cur = [], ''
        for word in _win(text).split(' '):
            trial = (cur + ' ' + word) if cur else word
            if _width(trial, size, bold) <= width or not cur:
                while _width(trial, size, bold) > width and len(trial) > 1:   # very long word
                    cut = len(trial)
                    while cut > 1 and _width(trial[:cut], size, bold) > width:
                        cut -= 1
                    out.append(trial[:cut])
                    trial = trial[cut:]
                cur = trial
            else:
                out.append(cur)
                cur = word
        if cur:
            out.append(cur)
        return out or ['']

    for b in blocks:
        t = b['type']
        if t == 'heading':
            size = {1: 20, 2: 16}.get(b['level'], 13)
            y[0] -= 6
            need(size * 3)
            for ln in wrap(plain(b['text']), size, True):
                line(ln, size, True, color=(0.29, 0.16, 0.55))
            y[0] -= 2
        elif t == 'paragraph':
            for ln in wrap(plain(b['text']), 11):
                line(ln, 11)
            y[0] -= 6
        elif t in ('bullets', 'numbered'):
            for k, item in enumerate(b['items'], 1):
                mark = '\u2022' if t == 'bullets' else f'{k}.'
                for j, ln in enumerate(wrap(plain(item), 11, width=W - 2 * M - 18)):
                    if j == 0:
                        need(16)
                        ops.append(f'BT /F1 11 Tf 0.29 0.16 0.55 rg {M + 2:.2f} {y[0] - 15.95:.2f} Td {_pdf_str(mark)} Tj ET')
                    line(ln, 11, indent=18)
            y[0] -= 6
        elif t == 'code':
            for raw in b['text'].split('\n'):
                for ln in wrap(raw.replace('\t', '    '), 9, width=W - 2 * M - 8) if raw else ['']:
                    line(ln, 9, indent=6, font='F3', color=(0.2, 0.2, 0.25))
            y[0] -= 6
        elif t == 'table':
            rows = b['rows']
            cols = max(len(r) for r in rows)
            cw = (W - 2 * M) / cols
            for ri, r in enumerate(rows):
                cells = [wrap(plain(r[c]) if c < len(r) else '', 9.5, ri == 0, cw - 8) for c in range(cols)]
                height = max(len(c) for c in cells) * 13 + 6
                need(height)
                top = y[0]
                if ri == 0:
                    ops.append(f'0.93 0.91 0.97 rg {M:.2f} {top - height:.2f} {W - 2 * M:.2f} {height:.2f} re f')
                ops.append(f'0.6 0.6 0.65 RG 0.5 w {M:.2f} {top - height:.2f} {W - 2 * M:.2f} {height:.2f} re S')
                for c, lines_ in enumerate(cells):
                    for k, ln in enumerate(lines_):
                        f = 'F2' if ri == 0 else 'F1'
                        ops.append(f'BT /{f} 9.5 Tf 0.12 0.11 0.16 rg {M + c * cw + 4:.2f} {top - 13 - k * 13:.2f} Td {_pdf_str(ln)} Tj ET')
                y[0] = top - height
            y[0] -= 10
        elif t == 'pagebreak':
            new_page()
    if ops or not pages:
        pages.append(list(ops))
    # Assemble objects: 1 catalog, 2 pages, 3-5 fonts, 6 info, then page/content pairs.
    objs = {1: '<< /Type /Catalog /Pages 2 0 R >>',
            3: '<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>',
            4: '<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold /Encoding /WinAnsiEncoding >>',
            5: '<< /Type /Font /Subtype /Type1 /BaseFont /Courier /Encoding /WinAnsiEncoding >>',
            6: f'<< /Title {_pdf_str(title)} /Creator (GENESIS) /Producer (GENESIS) >>'}
    kids, nxt = [], 7
    for i, page_ops in enumerate(pages, 1):
        footer = f'BT /F1 8 Tf 0.5 0.5 0.55 rg {W / 2 - 10:.2f} {M / 2:.2f} Td {_pdf_str(f"{i} / {len(pages)}")} Tj ET'
        stream = '\n'.join(page_ops + [footer]).encode('latin-1', 'replace')  # _pdf_str already holds cp1252 bytes as latin-1
        objs[nxt + 1] = ('<< /Length %d >>\nstream\n' % len(stream)).encode('latin-1') + stream + b'\nendstream'
        objs[nxt] = (f'<< /Type /Page /Parent 2 0 R /MediaBox [0 0 {W} {H}] /Resources << /Font << /F1 3 0 R /F2 4 0 R /F3 5 0 R >> >> '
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
    if kind == 'docx':
        data = docx(blocks, name)
    elif kind == 'xlsx':
        data = xlsx(sheets_from_blocks(blocks), name)
    elif kind == 'pptx':
        data = pptx(slides_from_blocks(blocks, name), name)
    else:
        data = pdf(blocks, name)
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
