"""Update 78: numbers as people write and say them, and calculations in their own words. Offline, made-up data only."""
import json,operator,pathlib,random,sys,tempfile
from fractions import Fraction
ROOT=pathlib.Path(__file__).resolve().parents[1];sys.path.insert(0,str(ROOT/'app/src/main/python'));sys.dont_write_bytecode=True
import native_numbers as z
n=0
def ok(value,label):
 global n
 assert value,label
 n+=1
def say(text,german=True):
 r=z.calculate(text,german);return r and r['answer']

# ---- what the writing of a number proves
for text,want in {'12':'','12,5':',','12.5':'.','1.234,50':',','1,234.50':'.','1.234.567':',','1,234,567':'.','1.500':'?','1,500':'?','0,125':',','0.500':'.','1234.500':'.','24.12.2026':None,'1.2.3':None,'1,234.567,8':None,'1 234':'','1 234,5':',','1 500.250':'.'}.items():ok(z.sign(text)==want,(text,z.sign(text)))
ok(z.decimal_sign(['1.500','2,5'],True)==(',',True) and z.decimal_sign(['1.500','2.5'],True)==('.',True) and z.decimal_sign(['1.500'],True)==(',',False) and z.decimal_sign(['1.500'],False)==('.',False) and z.decimal_sign(['7'],True)==(',',True) and z.decimal_sign(['7','1.2.3'],True)==(None,False),'the numbers beside it, then the language')
# Every value comes back the same, in both languages.
r=random.Random(78)
for _ in range(4000):
 v=Fraction(r.randrange(-10**r.randrange(1,12),10**r.randrange(1,12)),10**r.randrange(0,7))
 for german in (True,False):
  text,exact=z.write(v,german);assert exact and Fraction(z.machine(text,',' if german else '.'))==v,(v,text)
n+=1
ok([z.write(Fraction(x),True)[0] for x in ('1234','12345','1234567.25','0.5','-3.10')]==['1234','12.345','1.234.567,25','0,5','−3,1'],'German writing')
ok(z.write(Fraction(1,3),True)==('0,333333333333',False) and z.write(Fraction(2,3),False)==('0.666666666667',False) and z.write(Fraction(10**14,3),True)[0]=='33.333.333.333.333,33' and z.write(Fraction(7**400),True)[0].endswith(' × 10^338') and z.write(Fraction(1,3**40),False)[0]=='8.22526333997 × 10^−20','rounded, long and tiny values')

# ---- numbers in words: written here from the number, read there from the words
DE='null eins zwei drei vier fünf sechs sieben acht neun zehn elf zwölf dreizehn vierzehn fünfzehn sechzehn siebzehn achtzehn neunzehn'.split();DT='- - zwanzig dreißig vierzig fünfzig sechzig siebzig achtzig neunzig'.split()
EN='zero one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen eighteen nineteen'.split();ET='- - twenty thirty forty fifty sixty seventy eighty ninety'.split()
def de(i,end=True):
 if i<20:return DE[i] if i!=1 or end else 'ein'
 if i<100:return (de(i%10,False)+'und' if i%10 else '')+DT[i//10]
 if i<1000:return de(i//100,False)+'hundert'+(de(i%100) if i%100 else '')
 return de(i//1000,False)+'tausend'+(de(i%1000) if i%1000 else '')
def en(i,link):
 if i<20:return EN[i]
 if i<100:return ET[i//10]+('-'+EN[i%10] if i%10 else '')
 if i<1000:return EN[i//100]+' hundred'+(link+en(i%100,link) if i%100 else '')
 return en(i//1000,link)+' thousand'+(' '+en(i%1000,link) if i%1000 else '')
for i in [*range(2000),*r.sample(range(2000,1000000),3000)]:
 assert z.german_words(de(i))==i,(i,de(i),z.german_words(de(i)))
 for link in (' ',' and '):
  assert z.english_words(en(i,link))==i,(i,en(i,link))
  got=z.calculate(en(i,link)+' plus two',False);assert got and got['value']==i+2,(en(i,link),got)
n+=1
ok(all(z.german_words(w) is None for w in ('mal','hundertmal','und','undzwanzig','einsundzwanzig','zwanzigund','tausendtausend','hundertzweihundert','elfundzwanzig','hallo','dreist','einhorn','achtung')),'other words are no numbers')

# ---- the words of the task, both languages
for text,want in {
 'Was ist 5 mal 3?':'5 × 3 = 15','12,5 mal 4':'12,5 × 4 = 50','Was ist 100 geteilt durch 8?':'100 ÷ 8 = 12,5','30 durch 6':'30 ÷ 6 = 5','7 plus 5':'7 + 5 = 12','Wie viel ist 20 minus 25?':'20 − 25 = −5','2 hoch 10':'2 hoch 10 = 1024','Wurzel aus 144':'Wurzel aus 144 = 12',
 'Was ist die Quadratwurzel von 0,25?':'Wurzel aus 0,25 = 0,5','dritte Wurzel aus 27':'dritte Wurzel aus 27 = 3','Wie viel sind 15 Prozent von 80?':'15 % von 80 = 12','2,5 % von 10':'2,5 % von 10 = 0,25','200 plus 19 Prozent':'200 + 19 % = 238','100 - 10% - 10%':'100 − 10 % − 10 % = 81','5 im Quadrat':'5 im Quadrat = 25',
 'Was ist fünf mal drei?':'5 × 3 = 15','dreimal vier':'3 × 4 = 12','Bitte rechne mal 5 plus 3 aus':'5 + 3 = 8','Kannst du mir 15 Prozent von 80 ausrechnen?':'15 % von 80 = 12','Hey Gen, was macht 17 mal 23?':'17 × 23 = 391','(3 plus 4) mal 5':'(3 + 4) × 5 = 35','2 plus 3 mal 4':'2 + 3 × 4 = 14','minus 5 plus 3':'−5 + 3 = −2','2 hoch 3 hoch 2':'2 hoch 3 hoch 2 = 512',
 'Was ist 12:4?':'12 ÷ 4 = 3','1.234,50 minus 0,5':'1234,5 − 0,5 = 1234','1.234.567 durch 1.000':'1.234.567 ÷ 1000 = 1234,567','1 500 000 durch 3':'1.500.000 ÷ 3 = 500.000','7 durch 3':'7 ÷ 3 ≈ 2,33333333333 (genau 7/3)','Wurzel aus 2':'Wurzel aus 2 ≈ 1,41421356237','1 durch 3 mal 3':'1 ÷ 3 × 3 = 1',
 'What is 5 squared?':'5 squared = 25','3 times 4':'3 × 4 = 12','how much is 15 percent of 80':'15% of 80 = 12','What is the square root of 81?':'square root of 81 = 9','What’s 2 to the power of 8?':'2 to the power of 8 = 256','cube root of 27':'cube root of 27 = 3','two hundred and fifty times three':'250 × 3 = 750','200 plus 19 percent':'200 + 19% = 238'}.items():ok(say(text)==want,(text,say(text)))
ok(say('Was ist 5 durch 0?')=='5 ÷ 0: Durch null kann man nicht teilen, deshalb gibt es hier kein Ergebnis.' and say('0 hoch -1').endswith('kein Ergebnis.') and 'has no such root' in say('square root of -4') and 'zu lang' in say('9 hoch 99999') and 'zu lang' in say('2,5 hoch 9999,5') and say('dritte Wurzel aus -8')=='dritte Wurzel aus −8 = −2','no result, and the reason')
# ---- 1.500 can mean two things
two='1500 + 500 = 2000\nIch habe 1.500 als 1500 gelesen. Wenn du 1,5 meinst: 501,5.'
ok(say('Was ist 1.500 + 500?')==two and say('1.500 + 500')==two,'German: the thousands first, the other meaning is said, too')
ok(say('Was ist 1.500 + 2,5?')=='1500 + 2,5 = 1502,5' and say('Was ist 1.500 + 2.5?')=='1,5 + 2,5 = 4' and say('Was ist 1,500 mal 2?')=='1,5 × 2 = 3','the number beside it decides, and 1,500 is one and a half')
ok(say('What is 1,500 + 500?')=='1500 + 500 = 2000\nI read 1,500 as 1500. If you mean 1.5: 501.5.' and say('What is 1,500 + 500?',False)=='1500 + 500 = 2000' and say('What is 1.500 times 2?',False)=='1.5 × 2 = 3','English: a doubt only in a German app')
# ---- money and things that are counted
for text,want in {'Was sind 19 Prozent von 250 Euro?':'19 % von 250 Euro = 47,50 Euro','200 € plus 19 %':'200 € + 19 % = 238 €','12 Euro durch 4 Euro':'12 Euro ÷ 4 Euro = 3','100 Euro durch 3':'100 Euro ÷ 3 ≈ 33,33 Euro','What is 15% of $80?':'15% of $80 = $12','2 mal 3 Tage':'2 × 3 Tage = 6 Tage','1 Stunde plus 2 Stunden':'1 Stunde + 2 Stunden = 3 Stunden','(3 plus 4) Euro mal 2':'(3 + 4) Euro × 2 = 14 Euro','1,799 Euro mal 40':'1,799 Euro × 40 = 71,96 Euro'}.items():ok(say(text)==want,(text,say(text)))
# ---- everything else is left alone
for text in ('3 Euro mal 4 Euro','5 Euro plus 3','5 kg plus 300 g','2 mal täglich','Ich habe 2 mal 3 Äpfel gekauft','Nimm 5 mal 3 Tabletten','Was ist 5?','5 mal','mal 5','Was ist 1 von 3?','12:30','Was ist 12:30?','1920x1080','0171-123456','0171 123456 minus 3','24.12.2026','2026-12-24','10-12','7-8%','24/7','50/50','hundert Prozent','100 %','-5','+49','eins zwei drei',
 'Was ist plus?','Was ist die Wurzel aus?','Was ist die Hauptstadt von Bayern?','Wie viel ist das mal 3?','What is love?','What is 3?','times 3','3 mal 4 mal','(3 plus 4','3 plus 4)','3 + 1.2.3','1 5 + 3','Berechne 1 + 2; print(secret)','__import__("os") + 1','','  ','?','Was ist ','9'*500+' plus 1','('*40+'1+1'+')'*40,'1+'*200+'1',None,7):ok(z.calculate(text,True) is None,(text,z.calculate(text,True)))
# Nothing in an ordinary German or English text looks like a calculation.
prose=[l.strip() for f in ('native_starter.py','native_phrases.py','native_diary.py','native_english.py') for l in (ROOT/'app/src/main/python'/f).read_text(encoding='utf-8').splitlines()]
found=[l for l in prose if z.calculate(l.strip('\'",:|# '),True)];ok(len(prose)>1500 and not found,found[:5])

# ---- against Python's own arithmetic: random calculations in random writing
OPS={'+':('+','plus'),'-':('-','minus','−'),'*':('*','×','mal'),'/':('/','÷','geteilt durch','durch')}
def number(german):
 whole=r.randrange(0,10**r.randrange(1,8));tail=str(r.randrange(1,1000)) if r.random()<.4 else '';text=str(whole)
 if r.random()<.5:text=f'{whole:,}'.replace(',','.' if german else ',')
 return text+((',' if german else '.')+tail if tail else ''),Fraction(f'{whole}.{tail}' if tail else whole)
def build(depth,german):
 if depth==0 or r.random()<.25:
  text,v=number(german);return text,'Fraction(%d,%d)'%(v.numerator,v.denominator)
 a,x=build(depth-1,german);b,y=build(depth-1,german);op=r.choice('+-*/');word=r.choice(OPS[op][:3] if op!='/' else OPS[op]);word=word if german or word not in ('mal','durch','geteilt durch') else op
 return (f'({a}) {word} ({b})',f'({x}){op}({y})') if r.random()<.5 else (f'{a} {word} {b}',f'{x}{op}{y}')
done=0
for _ in range(6000):
 german=r.random()<.6;text,code=build(r.choice((1,1,2,3)),german)
 if len(text)>390 or z.calculate(text,german) is None and len(z.re.findall(z.NUMBER,text))<2:continue
 try:want=eval(code,{'Fraction':Fraction})
 except ZeroDivisionError:want=None
 got=z.calculate(('Was ist ' if german else 'What is ')+text+'?',german);assert got,text
 numbers=[w for w in z.re.findall(z.NUMBER,text)];sure=z.decimal_sign(numbers,german)[0]==(',' if german else '.')
 if sure:assert got['value']==want,(text,got,want);done+=1
ok(done>4000,done)
# ---- the check of calculations in her answers reads both ways
import native_evolution as e,native_reasoning as rr
for text in ('12,5 + 3 = 15,5','1.500 + 500 = 2.000','Das sind 2,5 × 4 = 10 Euro.','500 + 500 = 1.000','1,250 + 250 = 1,500','2.5 + 2.5 = 5','1.5 + 2 = 3.5.','2 + 2 = 4.0','127 × 34 = 4.318','0,1 + 0,2 = 0,3.','1.234,50 - 0,50 = 1.234'):ok(e.math_claim_problem(text)=='',(text,e.math_claim_problem(text)))
for text in ('2 + 2 = 5','127 × 34 = 306.','0.1 + 0.2 = 0.4.','12,5 + 3 = 16,5','1.500 + 500 = 2.100','Also 3 × 4 = 13.','2,5 × 4 = 11'):ok(e.math_claim_problem(text).startswith('Math review'),text)
# The right result is written in the way of the numbers beside it, also when their signs can be read in two ways.
for text,right in (('12,5 + 3 = 16,5','15,5'),('12.5 + 3 = 16.5','15.5'),('1.500 + 500 = 2.100','2000'),('1,500 + 500 = 2,100','2000'),('1.500,5 + 1 = 1.501','1501,5'),('1,500.5 + 1 = 1,501','1501.5'),('2,5 × 4 = 11','10'),('0.500 + 0.250 = 0.700','0.75')):ok(' equals '+right+', not ' in e.math_claim_problem(text),text+' → '+e.math_claim_problem(text)[:60])
# What the chat says about it: her words, both languages, nothing technical.
import native_english as words
for lang,start in (('en','I made a mistake here: 1,500 + 500 = 2000, not 2,100.'),('de','Hier habe ich mich verrechnet: 1,500 + 500 = 2000, nicht 2,100.')):
    words.set_language(lang);ok(words.noted(e.math_claim_problem('1,500 + 500 = 2,100'))==start,lang+' words for a wrong sum')
    for raw in (e.math_claim_problem('4 is a prime number.'),e.math_claim_problem('1 is prime.'),e.math_claim_problem('2 + 2 = 5'),'Question-aware check: the exact local result is 14. Review the model answer.','Owner marked this answer incorrect; exclude it from automatic context.','Possible inaccurate app-identity claim: the reasoning model is not the GENESIS application identity.','Some source services were unavailable. See access notes.','The summary cites no source. Rely on the evidence below.'):
        said=words.noted(raw);ok(raw and said!=raw and said.endswith('.') and not any(x in said for x in ('review','Review','{','}','app-identity')),lang+' '+said)
words.set_language('en');ok(words.noted('')=='' and words.noted('Something new.')=='Something new.','a text without own words stays')
ok(not rr.question_problem('Calculate 2500 * 3','7.500') and not rr.question_problem('Calculate 5 / 2','2,5') and rr.question_problem('Calculate 5 / 2','2,6') and rr.question_problem('What is 2 plus 2?','5'),'an answer in German writing is not called wrong')

# ---- in the app: the chat, a spoken question, a question that stays on the phone, and a step of a task
import native_bridge as b
def call(command,**data):return json.loads(b.dispatch(command,json.dumps(data)))
with tempfile.TemporaryDirectory() as t:
 b.configure(t);b.set_language('de');PW='Numbers-owner-test-7800';assert call('create',password=PW,confirm=PW).get('unlocked')
 for text,want in {'Was ist 5 mal 3?':'5 × 3 = 15','Was ist 100 / 8?':'100 ÷ 8 = 12,5','15% von 2.500':'15 % von 2500 = 375','Wie viel ist 1.250 mal 3?':'1250 × 3 = 3750','Wurzel aus 144':'Wurzel aus 144 = 12','Calculate 2+3*4':'2+3*4 = 14','What is 12 plus 7?':'12 + 7 = 19.','Wie viel Prozent sind 500 von 2.000?':'500 ÷ 2000 × 100 = 25%','prozentuale Änderung von 1.000 auf 1.250':'Von 1000 auf 1250 sind es 25 % mehr','12,5 um 10% erhöht':None}.items():
  got=call('ask',text=text)
  ok(got.get('needs_model') if want is None else got.get('answer','').startswith(want) and not got.get('needs_model'),(text,got))
 ok('Wenn du 2,5 meinst: 0,375.' in call('ask',text='15% von 2.500')['answer'] and '20.000%' in call('ask',text='Wie viel Prozent sind 500 von 2.500?')['answer'].replace('\n',' '),'both meanings also in the older percent questions')
 ok(call('voice_ask',text='was ist zwölf mal sieben',language='de')['answer']=='12 × 7 = 84' and call('voice_ask',text='what is seven times eight',language='en')['answer']=='7 × 8 = 56' and call('local_only_ask',text='Local only: 9 mal 9')['answer']=='9 × 9 = 81','spoken, and only on the phone')
 ok(call('ask',text='Nimm 2 mal täglich 3 Tropfen').get('needs_model') and call('ask',text='10-12').get('needs_model') and call('ask',text='2026-12-24').get('needs_model'),'a dose, a span and a day are no calculation')
 c=b._core;ok(c.objective_math_result('Berechne 1.500 + 2,5',c.deterministic_math('Berechne 1.500 + 2,5')).get('result_value')==1502.5 and c.objective_math_result('Calculate 0.5 + 0.25',c.deterministic_math('Calculate 0.5 + 0.25')).get('result_value')==0.75,'the next step of a task gets the same value')
 ok(all('possible_arithmetic_mismatch' not in c.structural_review('Rechne',a)['defects'] for a in ('1.500 + 500 = 2.000','2.5 + 2.5 = 5','1500 + 500 = 2000')) and all('possible_arithmetic_mismatch' in c.structural_review('Rechne',a)['defects'] for a in ('1.500 + 500 = 2.100','2.5 + 2.5 = 6')),'the check of a long answer reads both ways, too')
print('PASS update78 numbers',n,'checks')
