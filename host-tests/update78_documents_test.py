"""Update 78: her documents keep what was written: German numbers, codes and formulas in Excel, every letter in a PDF, every point on the slides.
The files are opened with independent readers (openpyxl, pypdf, python-pptx, python-docx). The font of the phone is built here, so the test needs none."""
import io,pathlib,re,struct,sys,tempfile,textwrap
sys.path.insert(0,str(pathlib.Path(__file__).resolve().parents[1]/'app/src/main/python'))
import native_documents as d,native_english as english,native_letters as letters,native_sheets as sheets
import docx,openpyxl,pptx,pypdf
n=0
def ok(value,label):
 global n
 assert value,label
 n+=1
english.set_language('de')

# ---------------------------------------------------------------- numbers of a table
for text,mark,want in (('1.234,50 €',',','1234.50'),('$1,234.50','.','1234.50'),('12,5 %',',','0.125'),('60%','.','0.60'),('−5',',','-5'),('+3,2',',','3.2'),('1.500.000',',','1500000'),('1.500',',','1500'),('1.500','.','1.500'),
 ('CHF 12.50',',','12.50'),('0,333','.','0.333'),('12345678901234567',',','12345678901234567'),('24.12.2026',',',None),('1.2.3',',',None),('12 Äpfel',',',None),('-',',',None),('',',',None),('1-2',',',None),('5 % €',',',None)):
 ok(sheets.number(text,mark)==want,'%r with %r'%(text,mark))
for text,mark,want in (('1.234,50 €',',','#,##0.00\\ "€"'),('420 €',',','0\\ "€"'),('$1,234.50','.','"$"#,##0.00'),('60%',',','0%'),('12,5 %',',','0.0%'),('1999',',',''),('1.500',',','#,##0'),('0,333',',','0.000'),('+5 %',',','+0%;-0%;0%'),('1234567890123',',','0')):
 ok(sheets.look(text,mark)==want,'look of %r is %r'%(text,sheets.look(text,mark)))
def col(*cells,german=True):return [r[0] for r in sheets.read([['Kopf']]+[[c] for c in cells],german)][1:]
ok([c[1] for c in col('1.234','1.234,50')]==['1234','1234.50'],'one clear number decides for its column')
ok([c[1] for c in col('1,234','1,234.50')]==['1234','1234.50'],'… also an English one')
ok([c[1] for c in col('1.234','2.500')]==['1234','2500'] and [c[1] for c in col('1.234','2.500',german=False)]==['1.234','2.500'],'else the language decides')
for code in ('01067','0171 1234567','030-123','+49 171 1234567','12345678901234567890','007'):ok(col(code,'5')[0]==('text',code),code+' stays as it is')
ok(col('10115','01067')[0]==('text','10115'),'a column with one code holds only codes')
ok(sheets.read([['PLZ','Menge'],['10115','10115']],True)[1]==[('text','10115'),('number','10115','')],'the heading says it, too')
ok(col('24.12.2026','10:30','1.2.3')==[('text','24.12.2026'),('text','10:30'),('text','1.2.3')],'dates, times and versions stay')

# ---------------------------------------------------------------- formulas
names={'kosten 2026':'Kosten 2026',"anna's":"Anna's"}
for text,want in (('=SUMME(B2;B3)','SUM(B2,B3)'),('=SUMME(B2:B5)*1,19','SUM(B2:B5)*1.19'),('=SUM(B2:B5)*1,19','SUM(B2:B5)*1.19'),('=RUNDEN(B2*1,19;2)','ROUND(B2*1.19,2)'),('=ROUND(B2*1.19,2)','ROUND(B2*1.19,2)'),
 ('=WENN(UND(B2>=1.000,5;C2<>"");"größer; ja";"nein")','IF(AND(B2>=1000.5,C2<>""),"größer; ja","nein")'),('=SVERWEIS("Apfel";$A$2:$C$9;3;FALSCH)','VLOOKUP("Apfel",$A$2:$C$9,3,FALSE)'),('=IF(A1,,0)','IF(A1,,0)'),('=SUM(1,5)','SUM(1,5)'),
 ('=B2×C2÷2−1','B2*C2/2-1'),("='Kosten 2026'!B2",'\'Kosten 2026\'!B2'),("='Anna''s'!B2","'Anna''s'!B2"),('=heute()-a2','TODAY()-A2'),('=TEXTVERKETTEN(", ";WAHR;A2:A9)','_xlfn.TEXTJOIN(", ",TRUE,A2:A9)'),('=-B2^2%','-B2^2%'),('=SUMME(B:B)','SUM(B:B)'),('=KKLEINSTE(A1:A9;1)','SMALL(A1:A9,1)')):
 ok(sheets.formula(text,names)==want,'%s gives %s'%(text,sheets.formula(text,names)))
for text in ('=SUM(B2:B3','=SUM()','=B2*','=Andere!B2','=[1]Tabelle1!A1','=ERFUNDEN(B2)','=Umsatz*2','=XFE1','=A0','=B2**2','=WEBSERVICE("http://evil")','=WEBDIENST("http://evil")','=HYPERLINK("http://x","y")',"=cmd|' /C calc'!A0",'=DDE("a";"b")','=1;2','="offen','=','=INDIREKT','=A1:B2:C3','=ROUND(1.5)'):
 ok(sheets.formula(text,names) is None,text+' stays text')
ok(sheets.is_german('Summe der Kosten',False) and not sheets.is_german('Total of the costs',True) and sheets.is_german('| a | b |',True) and not sheets.is_german('| a | b |',False),'language of a table')

BOOK='''# Haushalt 2026
## Kosten
| Posten | Betrag | Anteil | PLZ | Menge |
|---|---|---|---|---|
| Miete | 1.234,50 € | 60% | 01067 | 1.500 |
| Strom | 420 € | 12,5 % | 10115 | 2.000 |
| **Summe** | =SUMME(B2;B3) | `=SUMME(C2:C3)` | | =(E2)*(1+C2)*(E3) |
| Kaputt | =SUMME(B2 | =ERFUNDEN(C2) | | |
## Kosten: Übersicht?
| Was | Wert |
|---|---|
| Miete | =Kosten!B2 |
'''
book=openpyxl.load_workbook(io.BytesIO(d.build('xlsx',BOOK)[0]));w=book['Kosten']
ok([c.value for c in w[2]]==['Miete',1234.5,.6,'01067',1500] and [c.value for c in w[3]]==['Strom',420,.125,'10115',2000],'numbers and codes arrive in Excel')
ok([c.number_format for c in w[2]][1:3]==['#,##0.00\\ "€"','0%'] and w['E2'].number_format=='#,##0' and w['B4'].number_format=='#,##0.00\\ "€"','they look as they were written, a sum like its column')
ok([c.value for c in w[4]]==['Summe','=SUM(B2,B3)','=SUM(C2:C3)',None,'=(E2)*(1+C2)*(E3)'],'formulas of the table, and stars in a formula are no bold letters')
ok([(c.value,c.data_type) for c in w[5]][1:3]==[('=SUMME(B2','s'),('=ERFUNDEN(C2)','s')],'an incomplete formula is only shown')
ok(book.worksheets[1]['B2'].value=="='Kosten'!B2" and book.calculation.fullCalcOnLoad,'a formula reaches another sheet, and Excel calculates when it opens the file')
ok(openpyxl.load_workbook(io.BytesIO(d.build('xlsx','- milk\n- bread and the butter')[0])).sheetnames==['Sheet1'] and openpyxl.load_workbook(io.BytesIO(d.build('xlsx','- Äpfel')[0])).sheetnames==['Tabelle1'],'sheets are named in the language of the text')

# ---------------------------------------------------------------- a font of the phone, built by hand
def font(chars,rights=0,form=4,unit=1000):
 """A box for every letter; the last one is put together from the first two."""
 count=len(chars)+1
 def box(w):return struct.pack('>5h',1,50,0,w-50,700)+struct.pack('>HH',3,0)+b'\1\1\1\1'+struct.pack('>8h',50,0,w-100,0,0,700,0,-700)
 glyphs=[box(500)]+[box(400+k%7*50) for k in range(count-2)]+[struct.pack('>5h',-1,50,0,450,700)+struct.pack('>HHhh',0x23,1,0,0)+struct.pack('>HHhh',3,2,10,10)]
 glyphs=[g+bytes(-len(g)%4) for g in glyphs];places=[sum(map(len,glyphs[:k])) for k in range(count+1)]
 order=sorted((ord(c),k) for k,c in enumerate(chars,1))
 if form==4:
  low=order+[(0xFFFF,0)];m=len(low);sub=b''.join(struct.pack('>%dH'%m,*v) for v in ([c for c,_ in low],)) + b'\0\0'+struct.pack('>%dH'%m,*[c for c,_ in low])+struct.pack('>%dH'%m,*[(g-c)&0xFFFF for c,g in low])+bytes(2*m)
  sub=struct.pack('>7H',4,14+len(sub),0,2*m,0,0,0)+sub
 else:sub=struct.pack('>HHIII',12,0,16+12*len(order),0,len(order))+b''.join(struct.pack('>III',c,c,g) for c,g in order)
 t={'OS/2':struct.pack('>HhHHH',4,500,400,5,rights)+bytes(86),'cmap':struct.pack('>HHHHI',0,1,3,1 if form==4 else 10,12)+sub,'glyf':b''.join(glyphs),'head':struct.pack('>IIIIHHQQ4hHHhhh',0x10000,0x10000,0,0x5F0F3CF5,0,unit,0,0,0,-200,900,800,0,8,2,1,0),
  'hhea':struct.pack('>IhhhH11hH',0x10000,800,-200,0,900,*([0]*11),count),'hmtx':b''.join(struct.pack('>Hh',400+(k-1)%7*50 if k else 500,50) for k in range(count)),'loca':struct.pack('>%dI'%(count+1),*places),'maxp':struct.pack('>IH',0x10000,count)+bytes(26)}
 at=12+16*len(t);head=struct.pack('>IHHHH',0x10000,len(t),0,0,0);body=b''
 for k in sorted(t):head+=k.encode()+struct.pack('>III',0,at+len(body),len(t[k]));body+=t[k]+bytes(-len(t[k])%4)
 return head+body
WEST=''.join(chr(c) for c in range(32,127))+'äöüßáíóéÄÖÜ€–„“'
def read(raw):
 r=pypdf.PdfReader(io.BytesIO(raw));return '\n'.join(p.extract_text() for p in r.pages),r
def flat(text):return ' '.join(text.split())
folder=pathlib.Path(tempfile.mkdtemp());letters.FOLDERS=(str(folder),)
text,_=read(d.build('pdf','# Ziel → fertig\n\nGröße ≥ 5 cm, 3 ≈ π, H₂O und x⁴; ✅ gut, ❌ schlecht, ⭐⭐ und ☐. Dvořák aus Łódź 😀!\n\nFlagge 🇩🇪, 1️⃣ zuerst, No\u00adsoft, a\u0308 und ⅓')[0]);text=flat(text)
ok('?' not in text and 'Ziel → fertig' in text and 'Größe ≥ 5 cm, 3 ≈ π, H2O und' in text and '✔ gut, ✘ schlecht, ★★' in text,'signs without any font of the phone: '+text)
ok('Dvorák aus Lódz!' in text and 'Flagge DE, 1 zuerst, Nosoft, ä und 1' in text,'without a font the letters lose only their accent: '+text)
text,r=read(d.build('pdf','Hallo Привет und שלום, 日本.\n\nHello')[0])
ok('3 Wörter haben hier Zeichen, die nur eine Word-Datei zeigen kann.' in flat(text),'she says which words are missing')

(folder/'A-Broken.ttf').write_bytes(b'\0\1\0\0nothing');(folder/'B-Forbidden.ttf').write_bytes(font(WEST+'ЖřŁźЯшла',rights=2));(folder/'Roboto-Regular.ttf').write_bytes(font(WEST+'řŁźąęłżćńśЖЯшлаПривет→ő'))
(folder/'NotoOther.ttf').write_bytes(font('日本ab',form=12,unit=2048))
raw=d.build('pdf','# Antonín Dvořák und die Musik in Prag\n\nEr war **ein Freund von Łódź** und kannte (dort) viele Leute; das Haus der Musik steht noch heute in der alten Straße mit den vielen Bäumen, und wer es besucht, der hört Musik.\n\n日本 heißt Japan.\n\n'+'Das ist ein ganz normaler deutscher Satz. '*6)[0]
text,r=read(raw);fonts=r.pages[0]['/Resources']['/Font'];text=flat(text)
ok('Antonín Dvořák und die Musik in Prag' in text and 'ein Freund von Łódź und kannte (dort)' in text and '日本 heißt Japan.' in text and '?' not in text,'letters of the phone: '+text)
content=r.pages[0].get_contents().get_data().decode('latin-1');used=[f for f in fonts if f.startswith('/G')]
ok(len(used)==2 and '(Anton' in content and '(ein Freund von )' in content,'one foreign name changes only its own font')
def embedded(reader,name):return reader.pages[0]['/Resources']['/Font'][name]['/DescendantFonts'][0]['/FontDescriptor']['/FontFile2'].get_data()
def kept(small):at,size=tables(small)['loca'];places=struct.unpack('>%dI'%(size//4),small[at:at+size]);return [k for k in range(len(places)-1) if places[k+1]>places[k]]
tables=lambda f:{f[12+16*k:16+16*k].decode():struct.unpack('>II',f[20+16*k:28+16*k]) for k in range(struct.unpack('>H',f[4:6])[0])}
base=font(WEST+'řŁźąęłżćńśЖЯшлаПривет→ő');small=embedded(r,used[0]);have=kept(small)
ok(0<len(have)<30 and 'cmap' not in tables(small) and tables(small)['glyf'][1]<tables(base)['glyf'][1]//2,'only the used letters go into the file')
ok(1+(WEST+'řŁź').index('ř') in have and 1+WEST.index('Q') not in have,'… exactly these')
ok(all('Roboto' in str(fonts[f]['/BaseFont']) or 'Noto' in str(fonts[f]['/BaseFont']) for f in used),'a font that forbids it is left alone, a damaged one is skipped')
have=kept(embedded(read(d.build('pdf','ő')[0])[1],'/G0'))
ok(have[:3]==[0,1,2] and have[-1]==len(WEST+'řŁźąęłżćńśЖЯшлаПривет→ő'),'a letter put together from two others brings both along: %s'%have)
text,r=read(d.build('pdf','# Zażółć gęślą jaźń\n\nTo jest list → w całości po polsku i ma jedną czcionkę.')[0]);content=r.pages[0].get_contents().get_data().decode('latin-1')
ok('Zażółć gęślą jaźń' in flat(text) and not re.search(r'\((?!\\)[A-Za-z ]+\) Tj',content.rsplit('BT',1)[0]),'a Polish letter has one font from the first to the last word')
ok(r.metadata.title=='Zażółć gęślą jaźń','the title of the file, too')

# ---------------------------------------------------------------- the page
text,r=read(d.build('pdf','```\ndef f(x):\n    if x → y:\n        return "'+'i'*150+'"\n```')[0]);content=r.pages[0].get_contents().get_data().decode('latin-1')
ok('(        return "' in content.replace(')(',''),'code keeps its place in the line')
rows=[re.sub(r'[()]','',t) for t in re.findall(r'/F3 9\.00 Tf \[(.*?)\] TJ',content)]
ok(max(map(len,rows))<=88 and ''.join(rows).count('i')>=150,'long code goes on in the next line')
wide='\n'.join('| %d | Zeile %d | %s |'%(i,i,'Wort '*(i%30)) for i in range(60));huge=' '.join('W%d'%i for i in range(2600))
text,r=read(d.build('pdf','| Nr | Name | Text |\n|---|---|---|\n'+wide+'\n| 60 | riesig | '+huge+' |\n| 61 | danach | Schluss |')[0]);got=set(text.split())
ok(all('W%d'%i in got for i in range(2600)) and 'Schluss' in got,'a cell that is longer than a page loses nothing')
ok(all('Name' in p.extract_text() and 'Nr' in p.extract_text() for p in r.pages),'the headings stand on every page')
ok('Zeile 59' in flat(text) and not re.search(r'Zeile\n\s*\d+\s*\n',text),'a short column stays on one line')
content=read(d.build('pdf','3. Drei\n4. Vier\n\n5. Fünf\n\nDas kostet **sehr viel** Geld.')[0])[1].pages[0].get_contents().get_data().decode('latin-1')
ok(re.findall(r'\((\d\.)\) Tj',content)==['3.','4.','5.'],'lists keep their numbers')
ok(re.search(r'/F2 11\.00 Tf \(sehr viel\) Tj /F1',content),'bold words are bold')
line='Der Weg ist '+'so '*23+'5 km lang und ganz gerade.';first=read(d.build('pdf',line)[0])[0].split('\n')
ok(not any(l.rstrip().endswith(' 5') for l in first),'a number and its unit stay together')
ok('Ende' in read(d.build('pdf','x'*3000+' Ende')[0])[0],'a word wider than the page')

# ---------------------------------------------------------------- slides and Word
deck='# Plan\n## Viele\n'+'\n'.join('- Punkt %d mit einigen weiteren Wörtern, damit die Zeile voll wird'%i for i in range(41))+'\n## Lang\n'+' '.join('Satz %d geht noch etwas weiter.'%i for i in range(200))+'\n## Schritte\n4. Vier\n5. Fünf\n'
pres=pptx.Presentation(io.BytesIO(d.build('pptx',deck)[0]));shown=[({s.name:s.text_frame for s in sl.shapes if s.has_text_frame}) for sl in pres.slides]
titles=[s['Title'].text for s in shown];words_=' '.join(p.text for s in shown if 'Content' in s for p in s['Content'].paragraphs)
ok(all('Punkt %d mit'%i in words_ for i in range(41)) and all('Satz %d geht'%i in words_ for i in range(200)),'no point and no sentence is lost')
ok(titles[:4]==['Plan','Viele (1/3)','Viele (2/3)','Viele (3/3)'] and titles[-1]=='Schritte','the slides say that they belong together: %s'%titles)
room={24:(12,62),20:(14,76),16:(18,96)}                                 # letters of this size: lines on a slide, letters in a line
for s in shown:
 if 'Content' in s:
  size,=({run.font.size.pt for p in s['Content'].paragraphs for run in p.runs});ok(sum(len(textwrap.wrap(p.text,room[size][1])) for p in s['Content'].paragraphs)<=room[size][0],'every slide has room for its text')
ok('startAt="4"' in shown[-1]['Content']._txBody.xml and shown[-1]['Content'].text=='Vier\nFünf','steps are numbered')
word=docx.Document(io.BytesIO(d.build('docx','1. Eins\n2. Zwei\n\nText\n\n1. Neu\n\n4. Vier')[0]));W='{http://schemas.openxmlformats.org/wordprocessingml/2006/main}'
nums=[p._p.pPr.numPr.numId.val for p in word.paragraphs if p._p.pPr is not None and p._p.pPr.numPr is not None];starts={e.get(W+'numId'):[s.get(W+'val') for s in e.iter(W+'startOverride')] for e in word.part.numbering_part.element.iter(W+'num')}
ok(nums[0]==nums[1]!=nums[2]!=nums[3] and starts[str(nums[2])]==['1'] and starts[str(nums[3])]==['4'],'every list in Word counts for itself')
lang=lambda md:docx.Document(io.BytesIO(d.build('docx',md)[0])).styles.element.find('.//'+W+'lang').get(W+'val')
ok(lang('Das ist ein Brief an die Bank.')=='de-DE' and lang('This is a letter to the bank.')=='en-US','Word knows the language of the text')
ok('☐ offen' in d.parse_markdown('- [ ] offen\n- [x] fertig')[0]['items'] and d.parse_markdown('- [x] fertig')[0]['items']==['☑ fertig'],'tasks get their box')
print('PASS update78 documents %d checks'%n)
