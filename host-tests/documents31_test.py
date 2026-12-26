"""Update 31: GENESIS's own document writers. Files are opened again with independent libraries
(python-docx, openpyxl, python-pptx, pypdf) to prove that real office software can read them."""
import io,pathlib,sys,zipfile
sys.path.insert(0,str(pathlib.Path(__file__).resolve().parents[1]/'app/src/main/python'))
import native_documents as d
from xml.dom import minidom
import docx,openpyxl,pptx,pypdf
n=0
def ok(value,label):
 global n
 assert value,label
 n+=1;print('PASS '+label,flush=True)

MD='''# Reiseplan für Mailand

Ein **kurzer** Plan für drei Tage mit *Ideen* und `Code`.

## Tag 1
- Dom besichtigen
- Galleria Vittorio Emanuele II
- Abendessen: Risotto alla milanese

## Kosten
| Posten | Betrag | Anteil |
|---|---|---|
| Hotel | 1.234,50 | 60% |
| Essen | 420 | 25% |
| Summe | =SUM(B2:B3) | |

1. Erster Schritt
2. Zweiter Schritt

```
print("hallo")
```

---

Letzte Seite mit Umlauten: äöüß € – “Zitat”. Emoji 😀 wird ersetzt.
'''
blocks=d.parse_markdown(MD)
types=[b['type'] for b in blocks]
ok(types==['heading','paragraph','heading','bullets','heading','table','numbered','code','pagebreak','paragraph'],'markdown parsed into blocks')
ok(blocks[5]['rows'][0]==['Posten','Betrag','Anteil'] and len(blocks[5]['rows'])==4,'table separator row dropped')
ok(d.runs('a **b** *c* `d`')==[('a ',False,False,False),('b',True,False,False),(' ',False,False,False),('c',False,True,False),(' ',False,False,False),('d',False,False,True)],'inline runs')
ok(d.title_of(blocks)=='Reiseplan für Mailand','title from first heading')
ok(d._number('1.234,50')==1234.5 and d._number('1,234.50')==1234.5 and d._number('420')==420 and d._number('60%')==0.6 and d._number('3,5')==3.5,'German and English numbers')
ok(d._number('Hotel') is None and d._number('12a') is None and d._number('')is None,'text is not a number')

def wellformed(data):
 z=zipfile.ZipFile(io.BytesIO(data))
 for name in z.namelist():
  if name.endswith('.xml') or name.endswith('.rels'):minidom.parseString(z.read(name))
 return z.testzip() is None

# Word
data,mime,ext,title=d.build('docx',MD)
ok(ext=='.docx' and mime.endswith('wordprocessingml.document') and title=='Reiseplan für Mailand','docx metadata')
ok(wellformed(data),'docx XML well-formed')
doc=docx.Document(io.BytesIO(data))
texts=[p.text for p in doc.paragraphs]
ok('Reiseplan für Mailand' in texts and doc.paragraphs[0].style.name=='Heading 1','docx heading with style')
ok(any(r.bold and r.text=='kurzer' for p in doc.paragraphs for r in p.runs),'docx bold run')
ok(any(r.italic and r.text=='Ideen' for p in doc.paragraphs for r in p.runs),'docx italic run')
ok('Dom besichtigen' in texts and any(p.style.name=='List Paragraph' for p in doc.paragraphs),'docx bullet list')
ok(len(doc.tables)==1 and doc.tables[0].cell(1,0).text=='Hotel' and doc.tables[0].cell(0,1).text=='Betrag','docx table')
ok(any('äöüß' in t for t in texts),'docx keeps umlauts')
ok(doc.core_properties.title=='Reiseplan für Mailand' and doc.core_properties.author=='GENESIS','docx core properties')

# Excel
data,mime,ext,title=d.build('xlsx',MD)
ok(wellformed(data),'xlsx XML well-formed')
wb=openpyxl.load_workbook(io.BytesIO(data))
ws=wb.worksheets[0]
ok(ws.title=='Kosten','sheet named after heading')
ok(ws['A1'].value=='Posten' and ws['A1'].font.b,'header row bold')
ok(ws['B2'].value==1234.5 and ws['B3'].value==420,'numbers stored as numbers')
ok(ws['C2'].value==0.6 and ws['C2'].number_format in ('0%','0.00%'),'percent stored as number with percent format')
ok(ws['B4'].value=='=SUM(B2:B3)','safe formula kept as formula')
evil=d.xlsx([{'name':'x','rows':[['a'],['=WEBSERVICE("http://evil")'],['=HYPERLINK("http://x","y")'],['=cmd|\' /C calc\'!A0']]}],'t')
we=openpyxl.load_workbook(io.BytesIO(evil)).worksheets[0]
ok(all(we.cell(r,1).data_type=='s' for r in (2,3,4)),'dangerous formulas stored as plain text')
multi=d.xlsx([{'name':'A/B:C','rows':[['x']]},{'name':'A/B:C','rows':[['y']]}],'t')
mw=openpyxl.load_workbook(io.BytesIO(multi))
ok(len(mw.worksheets)==2 and mw.sheetnames[0]=='A B C' and mw.sheetnames[0]!=mw.sheetnames[1],'sheet names cleaned and unique')
plain=d.build('xlsx','- Äpfel\n- Birnen')[0]
ok(openpyxl.load_workbook(io.BytesIO(plain)).worksheets[0]['A2'].value=='Äpfel','lists without tables still give a sheet')

# PowerPoint
data,mime,ext,title=d.build('pptx',MD)
ok(wellformed(data),'pptx XML well-formed')
pres=pptx.Presentation(io.BytesIO(data))
ok(len(pres.slides)==3,'one slide per heading')
s1={sh.name:sh.text_frame.text for sh in pres.slides[0].shapes if sh.has_text_frame}
s2={sh.name:sh.text_frame.text for sh in pres.slides[1].shapes if sh.has_text_frame}
ok('Reiseplan für Mailand' in s1['Title'],'first slide title')
ok('Tag 1' in s2['Title'] and 'Dom besichtigen' in s2['Content'],'slide title and bullets')
ok(pres.slide_width==12192000,'16:9 slides')
big=d.pptx([{'title':'T%d'%i,'bullets':['b']*20} for i in range(30)],'big')
many=[{sh.name:sh.text_frame for sh in sl.shapes if sh.has_text_frame} for sl in pptx.Presentation(io.BytesIO(big)).slides]
ok(len(many)>=30 and sum(1 for sl in many for p in sl['Content'].paragraphs if p.text=='b')==600 and {t['Title'].text.split(' ')[0] for t in many}=={'T%d'%i for i in range(30)},'many slides, and no point is missing')

# PDF
data,mime,ext,title=d.build('pdf',MD)
ok(data.startswith(b'%PDF-1.4') and data.rstrip().endswith(b'%%EOF'),'pdf header and trailer')
r=pypdf.PdfReader(io.BytesIO(data))
ok(len(r.pages)==2,'page break gives two pages')
t1=r.pages[0].extract_text();t2=r.pages[1].extract_text()
ok('Reiseplan für Mailand' in t1 and 'Dom besichtigen' in t1 and 'Hotel' in t1,'pdf text extractable')
ok('äöüß' in t2 and '€' in t2,'pdf keeps umlauts and euro')
ok('1 / 2' in t1 and '2 / 2' in t2,'page numbers')
ok(r.metadata.title=='Reiseplan für Mailand','pdf title')
long=d.build('pdf','# Lang\n\n'+('Wort '*4000))[0]
ok(len(pypdf.PdfReader(io.BytesIO(long)).pages)>=3,'long text flows over pages')
wide=d.build('pdf','x'*3000)[0]
ok(len(pypdf.PdfReader(io.BytesIO(wide)).pages)>=1,'very long word wraps')

# kinds and limits
ok(d.kind_from_text('Mach mir eine PowerPoint über Bienen')=='pptx' and d.kind_from_text('erstelle eine Excel-Tabelle')=='xlsx','kind detection presentation and sheet')
ok(d.kind_from_text('als PDF bitte')=='pdf' and d.kind_from_text('schreib einen Brief an die Bank')=='docx' and d.kind_from_text('Wie spät ist es?') is None,'kind detection pdf, letter, none')
for bad in (('doc','x'),('docx',''),('docx','x'*400001),('docx',None)):
 try:d.build(*bad);ok(False,'bad input accepted')
 except ValueError:ok(True,'rejected '+repr(bad[0])+' '+str(len(bad[1] or '')))
ok('## ' in d.writing_prompt('pptx','Bienen','de') and 'Task:' in d.writing_prompt('docx','bees','en'),'writing instructions in both languages')
ok(all(ord(ch)>=32 or ch in '\n\t' for ch in d.x('a\x01b\x0bc')),'control characters removed from XML')
print(n,'document checks passed')
