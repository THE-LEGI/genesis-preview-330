"""Update 78: she reads documents. The files are made here by hand, so every letter and every place on the page is known. Offline.

First part: what stands in a PDF (native_pdf.py, native_layout.py) and in other documents (native_office.py). Second part: what she makes of it (native_papers.py)."""
import io, json, os, pathlib, random, re, sys, tempfile, time, zipfile, zlib
ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'app/src/main/python')); sys.dont_write_bytecode = True
os.environ['TZ'] = 'Europe/Berlin'; time.tzset()
import native_layout as layout, native_office as office, native_pdf as pdf
SHOW = '-v' in sys.argv
n = 0


def ok(value, label):
    global n
    assert value, label
    n += 1
    if SHOW:
        print('PASS', label)


def refused(work, *words):
    """The sentence of the error, which has to be one of a few known ones."""
    try:
        work()
    except ValueError as e:
        return any(w in str(e) for w in words) or str(e)
    return False


# ---- a small PDF maker ---------------------------------------------------------------------------------------------------------------------
W, B = 'F1', 'F2'                                               # plain and bold


def esc(t):
    return b''.join(b'\\' + bytes([c]) if c in b'()\\' else bytes([c]) if 32 <= c < 127 else b'\\%03o' % c for c in t.encode('cp1252'))


def at(x, y, text, size=11, font=W):
    return b'BT /%s %g Tf %g %g Td (%s) Tj ET\n' % (font.encode(), size, x, y, esc(text))


def block(x, y, lines, size=11, font=W, step=1.3):
    return b''.join(at(x, y - i * size * step, t, size, font) for i, t in enumerate(lines))


def made(pages, size=(595, 842), objects=(), fonts='', page='', root=''):
    """The bytes of a PDF with these pages; a page is the commands that draw it. objects: more objects, their numbers begin at 5 + 2 * pages."""
    kids = ' '.join('%d 0 R' % (5 + 2 * i) for i in range(len(pages)))
    body = ['<< /Type /Catalog /Pages 2 0 R %s >>' % root, '<< /Type /Pages /Kids [%s] /Count %d >>' % (kids, len(pages)),
            '<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>', '<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold /Encoding /WinAnsiEncoding >>']
    for i, p in enumerate(pages):
        p = p if isinstance(p, bytes) else p.encode('latin-1')
        body.append('<< /Type /Page /Parent 2 0 R /MediaBox [0 0 %g %g] /Contents %d 0 R /Resources << /Font << /F1 3 0 R /F2 4 0 R %s >> /XObject << /X0 %d 0 R >> >> %s >>' % (*size, 6 + 2 * i, fonts, 5 + 2 * len(pages), page))
        body.append(b'<< /Length %d >>\nstream\n' % len(p) + p + b'\nendstream')
    out, places = b'%PDF-1.7\n', []
    for i, o in enumerate(body + list(objects), 1):
        places.append(len(out))
        out += b'%d 0 obj\n' % i + (o if isinstance(o, bytes) else o.encode('latin-1')) + b'\nendobj\n'
    start = len(out)
    out += b'xref\n0 %d\n0000000000 65535 f \n' % (len(places) + 1) + b''.join(b'%010d 00000 n \n' % p for p in places)
    return out + b'trailer\n<< /Size %d /Root 1 0 R >>\nstartxref\n%d\n%%%%EOF\n' % (len(places) + 1, start)


def read(raw, password=''):
    book = pdf.Book(raw, password)
    pages = layout.settle([layout.parts(book.page(i)) for i in range(book.count)])
    book.close()
    return pages


def text(raw, edges=True):
    return '\n\f\n'.join(layout.text(p, edges) for p in read(raw))


LOREM = 'Die Versicherung zahlt den Schaden, wenn er innerhalb von vierzehn Tagen gemeldet wird. Bitte schreiben Sie dazu, wann und wo er entstanden ist und wer ihn gesehen hat.'


def wrap(t, width):
    import textwrap
    return textwrap.wrap(t, width)


# ---- letters, words, paragraphs --------------------------------------------------------------------------------------------------------------
t = text(made([block(70, 760, ['Sehr geehrte Frau Müßig,', '', 'für Ihre Zählerstände danken wir. Die neue monatliche Abschlags-', 'zahlung beträgt 88,00 €. Die Haupt- und Nebenkosten bleiben gleich',
                               'und ändern sich nicht. Bitte schicken Sie uns eine kurze E-Mail-', 'Nachricht an die Adresse unserer Kundenbetreuung, das ist buero@stadt-', 'werke.example, und zwar noch in diesem Monat.'])]))
ok('Sehr geehrte Frau Müßig,' in t and 'Zählerstände' in t and '88,00 €' in t, 'letters with marks and the euro sign are read')
ok('monatliche Abschlagszahlung beträgt' in t, 'a word cut at the end of a line is one word again')
ok('Haupt- und Nebenkosten bleiben gleich und' in t, '"Haupt- und" keeps its hyphen')
ok('E-Mail-Nachricht' in t and 'buero@stadt-werke.example' in t, 'a hyphen that belongs to the word or the address stays')
ok(t.count('\n') == 2, 'a paragraph is one paragraph, whatever its lines')
kerned = b'BT /F1 12 Tf 70 700 Td [(Rech) 15 (nungs) -20 (betrag) -330 (und) -300 (Datum)] TJ ET BT /F1 12 Tf 70 670 Td 3 Tc (GESPERRT) Tj 0 Tc ET BT 1 0 0 1 70 640 Tm /F1 12 Tf (Summe) Tj 1 0 0 1 115 640 Tm (brutto) Tj ET'
t = text(made([kerned]))
ok('Rechnungsbetrag und Datum' in t and 'GESPERRT' in t and 'Summe brutto' in t, 'spaces come from the gaps, not from the pieces a program writes')
cmap = b'/CIDInit /ProcSet findresource begin begincmap 1 begincodespacerange <0000> <FFFF> endcodespacerange 4 beginbfchar <0001> <0066006C> <0002> <00DF> <0003> <0053> <0004> <00FC> endbfchar 1 beginbfrange <0010> <0029> <0061> endbfrange endcmap end'
own = ['<< /Type /Font /Subtype /Type0 /BaseFont /AAAAAA+Own /Encoding /Identity-H /DescendantFonts [7 0 R] /ToUnicode 9 0 R >>']
# object numbers: one page, so the extra objects are 7, 8, 9, ... (7 is also /X0, which is not used)
extra = ['<< /Type /Font /Subtype /CIDFontType2 /BaseFont /AAAAAA+Own /CIDSystemInfo << /Registry (Adobe) /Ordering (Identity) /Supplement 0 >> /DW 500 /FontDescriptor 8 0 R >>',
         '<< /Type /FontDescriptor /FontName /AAAAAA+Own /Flags 4 /Ascent 800 /Descent -200 /FontBBox [0 -200 1000 800] >>',
         b'<< /Length %d >>\nstream\n' % len(cmap) + cmap + b'\nendstream', own[0]]
code = lambda w: ''.join({'fl': '0001', 'ß': '0002', 'S': '0003', 'ü': '0004'}.get(c) or '%04X' % (ord(c) - 97 + 16) for c in w)
t = text(made(['BT /F9 12 Tf 70 700 Td <%s> Tj 70 0 Td <%s> Tj ET' % (code(['S', 'ü', 'ß']) + code('kirsche'), code(['fl']) + code('iegt'))], objects=extra, fonts='/F9 10 0 R'))
ok('Süßkirsche' in t and 'fliegt' in t, 'letters are found through the table of the font, joined letters come apart: ' + t)

# ---- columns, headings, lists, running heads ---------------------------------------------------------------------------------------------------
left, right = wrap('Links steht der Anfang. ' + LOREM * 2, 42), wrap('Rechts geht es weiter. ' + LOREM[::1] * 2, 42)
raw = made([at(70, 790, 'Ein Blatt in zwei Spalten', 18, B) + block(70, 750, left) + block(320, 750, right)])
t = text(raw)
ok(t.startswith('# Ein Blatt in zwei Spalten'), 'a big bold line is a heading')
ok(t.index('Links steht') < t.index('gesehen hat') < t.index('Rechts geht es weiter'), 'the left column is read before the right one')
ok(' '.join(left[:3]) in t.replace('\n', ' ') and ' '.join(right[:3]) in t.replace('\n', ' '), 'no line runs over the gap between the columns')
body = lambda k: at(70, 810, 'Handbuch AquaLine', 8) + at(480, 810, 'Kapitel %d' % k, 8) + block(70, 760, wrap('Abschnitt %d. ' % k + LOREM * 3, 85)) + b''.join(at(82, 560 - 16 * i, '•', 11) + at(96, 560 - 16 * i, z) for i, z in enumerate(['Tür schließen', 'Programm wählen', 'Start drücken'])) + at(290, 40, 'Seite %d von 4' % k, 8)
pages = read(made([body(k) for k in (1, 2, 3, 4)]))
ok(all([p['w'] for p in pg if p['k'] == 'e'] and any(p['k'] == 'e' and 'Handbuch' in p['t'] for p in pg) and any(p['k'] == 'e' and 'Seite' in p['t'] for p in pg) for pg in pages), 'running heads and page numbers are known as such')
ok(all([p['t'] for p in pg if p['k'] == 'i'] == ['Tür schließen', 'Programm wählen', 'Start drücken'] for pg in pages), 'a list keeps its points')
ok('Handbuch' not in layout.text(pages[1], False) and 'Handbuch' in layout.text(pages[1]), 'running heads can be left out')
ok(all(set(p) >= {'k', 'x'} and len(p['x']) == 4 and all(0 <= v <= 1000 for v in p['x']) for pg in pages for p in pg), 'every part knows its place on the page in thousandths')

# ---- tables --------------------------------------------------------------------------------------------------------------------------------------
rows = [['Position', 'Menge', 'Betrag'], ['Arbeitspreis', '2.846 kWh', '894,21 €'], ['Grundpreis', '12 Monate', '154,80 €'], ['Summe', '', '1.049,01 €']]
xs, top, high = [70, 250, 380, 500], 700, 20
net = b'0.5 w ' + b''.join(b'%d %d m %d %d l S ' % (70, top - high * i, 500, top - high * i) for i in range(5)) + b''.join(b'%d %d m %d %d l S ' % (x, top, x, top - 4 * high) for x in xs)
cells = b''.join(at(xs[j] + 4, top - 14 - high * i, c, 10, B if not i else W) for i, r in enumerate(rows) for j, c in enumerate(r) if c)
found = [p['r'] for p in read(made([at(70, 760, 'Rechnung', 16, B) + net + cells + block(70, 560, wrap(LOREM, 85))]))[0] if p['k'] == 't']
ok(found == [rows], 'a table with lines: every cell stands in its row and column, an empty one stays empty')
free = b''.join(at(xs[j], top - 16 * i, c, 10, B if not i else W) for i, r in enumerate(rows) for j, c in enumerate(r) if c)
found = [p['r'] for p in read(made([block(70, 770, wrap(LOREM, 85)) + free + block(70, 560, wrap(LOREM, 85))]))[0] if p['k'] == 't']
ok(found == [rows], 'a table without any line is found too: %s' % found)
ok(layout.table_text(rows).split('\n')[2] == '| Arbeitspreis | 2.846 kWh | 894,21 € |', 'a table as text')
long = [['Name', ['Name'], 'Wert'], ['Ein sehr langer Satz, der über zwei Spalten geht und der trotzdem nur ein einziges Mal gesagt wird.', ['Ein sehr langer Satz, der über zwei Spalten geht und der trotzdem nur ein einziges Mal gesagt wird.'], '1'], ['a', 'b', '2']]
ok(layout.table_text(long).count('sehr langer') == 1 and layout.table_text(long).startswith('| Name | Name |'), 'a long text over several columns is said once, a short name of a column for each')

# ---- turned pages, forms, hidden things ----------------------------------------------------------------------------------------------------------
turned = b''.join(b'BT /F1 11 Tf 0 1 -1 0 %d 60 Tm (%s) Tj ET\n' % (100 + 15 * i, esc(z)) for i, z in enumerate(wrap(LOREM * 2, 90)))
t = text(made([turned], page='/Rotate 90'))
ok('Die Versicherung zahlt den Schaden, wenn er innerhalb von vierzehn Tagen gemeldet wird.' in t, 'a page that lies on its side is read like any other')
form = ['<< /Fields [8 0 R 9 0 R 10 0 R] >>', '<< /Type /Annot /Subtype /Widget /FT /Tx /T (name) /V (Jonas Feldmann) /Rect [150 690 300 706] /P 5 0 R /DA (/F1 11 Tf) >>',
        '<< /Type /Annot /Subtype /Widget /FT /Btn /T (ja) /V /On /AS /On /Rect [150 660 162 672] /P 5 0 R >>', '<< /Type /Annot /Subtype /Widget /FT /Btn /T (nein) /V /Off /AS /Off /Rect [220 660 232 672] /P 5 0 R >>']
t = text(made([at(70, 693, 'Name:') + at(168, 663, 'ja') + at(238, 663, 'nein') + at(70, 663, 'Mitglied?')], objects=form, page='/Annots [8 0 R 9 0 R 10 0 R]', root='/AcroForm 7 0 R'))
ok('Name: Jonas Feldmann' in t, 'what was typed into a form is read: ' + t)
ok('☒ ja' in t and '☐ nein' in t, 'a ticked box and an empty one are told apart')

# ---- passwords and what the maker allows ------------------------------------------------------------------------------------------------------------
import pypdf
plain = made([block(70, 760, ['Der Zugangscode lautet nicht hier.', 'Er steht in einem anderen Brief.'])])


def locked(user, owner, kind, rights=-1):
    w = pypdf.PdfWriter(clone_from=io.BytesIO(plain)); w.encrypt(user, owner, algorithm=kind, permissions_flag=pypdf.constants.UserAccessPermissions(rights & 0xffffffff) if rights != -1 else pypdf.constants.UserAccessPermissions.all())
    b = io.BytesIO(); w.write(b); return b.getvalue()


for kind in ('RC4-128', 'AES-128', 'AES-256'):
    raw = locked('Blume 7', 'Chef', kind)
    ok(refused(lambda: pdf.Book(raw), 'This file is locked with a password.') is True, kind + ': a locked file says that it is locked')
    ok(refused(lambda: pdf.Book(raw, 'falsch'), 'The password is not right.') is True, kind + ': a wrong password opens nothing')
    ok('Der Zugangscode lautet nicht hier.' in text_of(raw, 'Blume 7') if (text_of := lambda r, p: '\n'.join(layout.text(x) for x in read(r, p))) else False, kind + ': the right password opens it')
try:
    pdf.Book(locked('x', 'y', 'AES-256'))
except pdf.Locked:
    ok(True, 'the app can tell a locked file from a broken one')
some = pypdf.constants.UserAccessPermissions
raw = locked('', 'Chef', 'AES-256', int(some.PRINT))
book = pdf.Book(raw); ok(book.copy is False and book.count == 1, 'a file that must not be copied can be read, and the app knows about the ban'); book.close()
book = pdf.Book(plain); ok(book.copy is True, 'a normal file may be copied'); book.close()

# ---- broken files, bombs, endless pages ---------------------------------------------------------------------------------------------------------------
CLEAR = ('This file is empty.', 'This is not a PDF file.', 'This PDF is broken and cannot be opened.', 'This PDF has no pages.', 'This file takes too long to open.', 'This file is too large to read.', 'This file is locked with a password.', 'I do not know this kind of protection')
ok(refused(lambda: pdf.Book(b''), CLEAR[0]) is True and refused(lambda: pdf.Book(b'\0' * 5000), CLEAR[0]) is True, 'an empty file')
ok(refused(lambda: pdf.Book(b'Das ist nur ein Text, der .pdf heisst. ' * 50), CLEAR[1]) is True, 'a file that only is called .pdf')
r, sound, bad = random.Random(5), made([block(70, 760, wrap(LOREM * 3, 85)) for _ in range(3)]), []
for k in range(120):
    raw = bytearray(sound)
    kind = k % 4
    if kind == 0:
        raw = raw[:r.randrange(20, len(raw))]                    # the end is missing
    elif kind == 1:
        for _ in range(30):
            raw[r.randrange(len(raw))] = r.randrange(256)       # wrong bytes
    elif kind == 2:
        a = r.randrange(len(raw)); del raw[a:a + r.randrange(1, 400)]
    else:
        raw = raw.replace(b' 0 R', b' %d R' % r.randrange(0, 3), r.randrange(1, 9)).replace(b'/Length', b'/Lengtg', r.randrange(0, 2))
    began = time.time()
    try:
        book = pdf.Book(bytes(raw))
        for i in range(book.count):
            layout.settle([layout.parts(book.page(i))])
    except ValueError as e:
        if not any(c in str(e) for c in CLEAR):
            bad.append((k, str(e)))
    except Exception as e:
        bad.append((k, type(e).__name__, str(e)))
    if time.time() - began > 8:
        bad.append((k, 'slow'))
ok(not bad, '120 broken files: a clear sentence or what is left of the text, no crash, no waiting: %s' % bad[:3])
ok(LOREM[:40] in text(sound.replace(b'startxref', b'startxxxx')), 'a file whose list of places is broken is read all the same')
book = pdf.Book(sound[:len(sound) * 4 // 5]); ok(book.torn and book.count == 3 and LOREM[:40] in layout.text(layout.parts(book.page(0))), 'a file that was not loaded completely: what is there can be read, and the app knows that something is missing'); book.close()
circle = made(['/X0 Do ' + at(70, 700, 'Text neben dem Kreis').decode('latin-1')], objects=['<< /Type /XObject /Subtype /Form /BBox [0 0 600 850] /Resources << /XObject << /X0 7 0 R >> >> /Length 12 >>\nstream\n/X0 Do /X0 Do\nendstream'])
began = time.time(); ok('Text neben dem Kreis' in text(circle) and time.time() - began < 5, 'a drawing that contains itself does not turn in a circle')
endless = zlib.compress(b'BT /F1 8 Tf 1 0 0 1 50 500 Tm (a) Tj ET\n' * 1_500_000, 1)
big = made([b'']).replace(b'<< /Length 0 >>\nstream\n\nendstream', b'<< /Filter /FlateDecode /Length %d >>\nstream\n' % len(endless) + endless + b'\nendstream')
book = pdf.Book(big); began = time.time(); page = book.page(0, seconds=1.5); took = time.time() - began; book.close()
ok(took < 6 and page.late, 'a page that never ends is stopped, and the page says so (%.1f s)' % took)
bomb = zlib.compress(b'\0' * 300_000_000, 9)
raw = made([b'']).replace(b'<< /Length 0 >>\nstream\n\nendstream', b'<< /Filter /FlateDecode /Length %d >>\nstream\n' % len(bomb) + bomb + b'\nendstream')
book = pdf.Book(raw); began = time.time(); page = book.page(0, seconds=4); book.close(); ok(time.time() - began < 8, 'a small file that unpacks to a huge one does no harm')

# ---- all other documents ---------------------------------------------------------------------------------------------------------------------------------
import native_documents as documents
MD = '# Mietvertrag\n\nZwischen Petra Sommerfeld und Jonas Feldmann.\n\n## § 1 Mietsache\n\n- drei Zimmer\n- Küche\n\n1. Erstens\n2. Zweitens\n\n| Teil | Betrag |\n|---|---|\n| Kaltmiete | 742,00 € |\n| Heizung | 96,00 € |\n\nKiel, den 12. Februar 2026'


def flow(raw, name):
    return office.Flow(raw, name)


def all_text(f):
    return '\n'.join(layout.text(p) for p in f.pages)


f = flow(documents.build('docx', MD, 'Mietvertrag')[0], 'vertrag.docx'); t = all_text(f)
ok(f.kind == 'docx' and '# Mietvertrag' in t and '§ 1 Mietsache' in t and '- drei Zimmer' in t and '| Kaltmiete | 742,00 € |' in t and 'Kiel, den 12. Februar 2026' in t, 'a Word file: headings, points, tables, text')
f = flow(documents.build('xlsx', MD, 'Mietvertrag')[0], 'vertrag.xlsx'); t = all_text(f)
ok(f.kind == 'xlsx' and f.unit == 'sheet' and 'Kaltmiete' in t and '742' in t, 'an Excel file: ' + t[:200])
f = flow(documents.build('pptx', MD, 'Mietvertrag')[0], 'vertrag.pptx'); t = all_text(f)
ok(f.kind == 'pptx' and f.unit == 'slide' and 'drei Zimmer' in t and f.count >= 2, 'a PowerPoint file, one page for each slide')
raw = documents.build('pdf', MD, 'Mietvertrag')[0]; t = text(raw)
ok('# Mietvertrag' in t and '- drei Zimmer' in t and '| Kaltmiete | 742,00 € |' in t, 'a PDF she wrote herself reads like its source: ' + t[:300])
page = '<!DOCTYPE html><html><head><title>Fahrplan</title><style>p{color:red}</style></head><body><nav>Menü Menü</nav><h1>Fahrplan</h1><p>Der Bus f&auml;hrt<br>um 8 Uhr.</p><script>alert("nein")</script><ol start=3><li>Einsteigen<li>Aussteigen</ol><table><tr><th>Ort<th colspan=2>Zeit<tr><td rowspan=2>Kiel<td>8:00<td>9:00<tr><td>10:00<td>11:00</table></body></html>'
f = flow(page.encode('utf-8'), 'plan.html'); t = all_text(f)
ok(f.title == 'Fahrplan' and '# Fahrplan' in t and 'Der Bus fährt  \num 8 Uhr.' in t and '3. Einsteigen' in t and 'nein' not in t and 'Menü' not in t and 'color' not in t, 'a web page without its menus and programs')
ok([p['r'] for p in f.pages[0] if p['k'] == 't'] == [[['Ort', 'Zeit', ['Zeit']], ['Kiel', '8:00', '9:00'], [['Kiel'], '10:00', '11:00']]], 'cells that reach over several rows and columns')
rtf = rb"{\rtf1\ansi\ansicpg1252{\fonttbl{\f0 Arial;}}{\stylesheet{\s1 \outlinelevel0 heading 1;}}\pard\s1\b K\'fcndigung\par\pard\plain\b0 Hiermit k\'fcndige ich \u8222?fristlos\u8220? zum 31.\~M\'e4rz.\par\pard Gr\'fc\'dfe\line Jonas\par{\*\generator x;}}"
t = all_text(flow(rtf, 'brief.rtf'))
ok('# Kündigung' in t and 'Hiermit kündige ich „fristlos“ zum 31. März.' in t and 'Grüße  \nJonas' in t and 'Arial' not in t, 'an RTF file: ' + t)
mail = 'From: Anna <anna@example.org>\nTo: jonas@example.org\nSubject: =?utf-8?q?Schl=C3=BCssel?=\nDate: Mon, 4 Jan 2027 08:00:00 +0100\nMIME-Version: 1.0\nContent-Type: text/plain; charset=utf-8\n\nHallo Jonas,\n\nder Schlüssel liegt bei Frau Weber.\n\nAnna\n'
f = flow(mail.encode('utf-8'), 'post.eml'); t = all_text(f)
ok(f.title == 'Schlüssel' and '| Von | Anna <anna@example.org> |' in t and 'der Schlüssel liegt bei Frau Weber.' in t, 'a saved mail with its sender and its day')
f = flow('Datum;Empfänger;Betrag\n04.01.2027;Bäckerei;-12,40\n05.01.2027;Miete;-1.023,00\n'.encode('cp1252'), 'konto.csv')
ok(f.pages[0][-1]['r'][2] == ['05.01.2027', 'Miete', '-1.023,00'], 'a table as text, in the old Windows letters')
box = io.BytesIO(); z = zipfile.ZipFile(box, 'w')
z.writestr('mimetype', 'application/epub+zip'); z.writestr('META-INF/container.xml', '<container xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles><rootfile full-path="b/x.opf"/></rootfiles></container>')
z.writestr('b/x.opf', '<package xmlns="http://www.idpf.org/2007/opf"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>Das Meer</dc:title></metadata><manifest><item id="a" href="eins.xhtml" media-type="application/xhtml+xml"/><item id="c" href="zwei.xhtml" media-type="application/xhtml+xml"/></manifest><spine><itemref idref="c"/><itemref idref="a"/></spine></package>')
z.writestr('b/eins.xhtml', '<html><body><h1>Ebbe</h1><p>Das Wasser geht.</p></body></html>'); z.writestr('b/zwei.xhtml', '<html><body><h1>Flut</h1><p>Das Wasser kommt.</p></body></html>'); z.close()
f = flow(box.getvalue(), 'meer.epub'); ok(f.title == 'Das Meer' and f.unit == 'chapter' and f.names == ['Flut', 'Ebbe'] and 'Das Wasser kommt.' in layout.text(f.pages[0]), 'an e-book in the order of its chapters')
box = io.BytesIO(); z = zipfile.ZipFile(box, 'w'); o = 'urn:oasis:names:tc:opendocument:xmlns:'
z.writestr('mimetype', 'application/vnd.oasis.opendocument.text')
z.writestr('content.xml', '<office:document-content xmlns:office="%soffice:1.0" xmlns:text="%stext:1.0" xmlns:table="%stable:1.0"><office:body><office:text><text:h text:outline-level="1">Protokoll</text:h><text:p>Es kamen<text:s text:c="3"/>zwölf<text:line-break/>Leute.</text:p><table:table><table:table-row><table:table-cell><text:p>Ja</text:p></table:table-cell><table:table-cell><text:p>9</text:p></table:table-cell></table:table-row><table:table-row><table:table-cell><text:p>Nein</text:p></table:table-cell><table:table-cell><text:p>3</text:p></table:table-cell></table:table-row></table:table></office:text></office:body></office:document-content>' % (o, o, o)); z.close()
t = all_text(flow(box.getvalue(), 'p.odt')); ok('# Protokoll' in t and 'Es kamen zwölf' in t and '| Nein | 3 |' in t, 'an OpenDocument text')
for value, form, want in (('46023', 'dd.mm.yyyy', '01.01.2026'), ('0.19', '0%', '19 %'), ('1234.5', '#,##0.00 "€"', '1.234,50 €'), ('0.3333333333333', '', '0,3333333333'), ('-12.4', '0.00', '-12,40'), ('44197.5', 'dd.mm.yyyy hh:mm', '01.01.2021 12:00'), ('7', '', '7')):
    ok(office.number_text(value, form) == want, 'a number of a sheet as it is seen: %s %s: %s' % (value, form, office.number_text(value, form)))
SAID = ('This file is empty.', 'I cannot read this kind of file.', 'This file is broken and cannot be opened.', 'This file is too large to read.', 'There is no text in this file.', 'This is a file of an old Office program.', 'This file is locked with a password.')
ok(refused(lambda: flow(b'', 'a.docx'), SAID[0]) is True and refused(lambda: flow(bytes(range(256)) * 40, 'a.bin'), SAID[1]) is True and refused(lambda: flow(b'PK\3\4 not a zip at all', 'a.docx'), SAID[2]) is True, 'files that hold nothing to read say so')
bad, sound = [], documents.build('docx', MD, 'Mietvertrag')[0]
for k in range(60):
    raw = bytearray(sound)
    if k % 2:
        raw = raw[:r.randrange(10, len(raw))]
    else:
        for _ in range(12):
            raw[r.randrange(len(raw))] = r.randrange(256)
    try:
        flow(bytes(raw), 'a.docx')
    except ValueError as e:
        if not any(s in str(e) for s in SAID):
            bad.append(str(e))
    except Exception as e:
        bad.append((type(e).__name__, str(e)))
ok(not bad, '60 broken Word files: no crash: %s' % bad[:3])
box = io.BytesIO(); z = zipfile.ZipFile(box, 'w', zipfile.ZIP_DEFLATED); z.writestr('word/document.xml', b'<a>' + b' ' * 70_000_000 + b'</a>'); z.close()
ok(refused(lambda: flow(box.getvalue(), 'a.docx'), SAID[3]) is True, 'a small file that unpacks to a huge one is refused')
box = io.BytesIO(); z = zipfile.ZipFile(box, 'w'); z.writestr('word/document.xml', '<!DOCTYPE x [<!ENTITY a "aaaaaaaaaa">]><x>&a;</x>'); z.close()
ok(refused(lambda: flow(box.getvalue(), 'a.docx'), SAID[2]) is True, 'a file with its own abbreviations (a known trick) is refused')
kinds = {'a.pdf': (b'%PDF-1.4', 'pdf'), 'a.jpg': (b'\xff\xd8\xff\xe0abc', 'picture'), 'a.txt': ('Hallo'.encode(), 'txt'), 'liste.csv': (b'a;b', 'csv'), 'x': (b'<!DOCTYPE HTML><p>', 'html'), 'a.zip': (b'PK\3\4', ''), 'a.png': (b'\x89PNG\r\n\x1a\n', 'picture')}
ok(all(office.kind_of(k, v[0]) == v[1] for k, v in kinds.items()), 'the kind of a file is known by what is in it')
import genesis_core as core
ok(core.pdf_extract_local(plain) == ['Der Zugangscode lautet nicht hier.\nEr steht in einem anderen Brief.'] or 'Zugangscode' in core.pdf_extract_local(plain)[0], 'the old way into a PDF works again, with the new reader')
print('PASS papers:', n, 'checks')
