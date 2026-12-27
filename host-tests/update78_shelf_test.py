"""Update 78: every program of the starter shelf passes its tests in a box like the app's own, and her shelf finds the right one."""
import json,os,pathlib,re,subprocess,sys,tempfile
R=pathlib.Path(__file__).resolve().parents[1];sys.dont_write_bytecode=True;sys.path.insert(0,str(R/'app/src/main/python'))
import native_starter as starter,native_workshop as W,native_creations as C,native_shelf as shelf
n=0
def ok(c,name):
    global n
    assert c,name
    n+=1
P=starter.programs()
from fakebox import boxes as box
if __name__=='__main__':
    ok(len(P)>=100 and len({p['name'] for p in P})==len(P),'at least a hundred different programs')
    runs=box([[W.program_html(p),[t['input'] for t in p['tests']]] for p in P]);bad=[]
    for p,r in zip(P,runs):
        ok(len(p['tests'])>=2 and p['ask'] and p['about'],p['name']+' is complete')
        C.tool_spec({'name':p['name'],'description':p['about'],'code':p['code'],'tests':p['tests']})      # passes the same check as everything she writes
        for t,x in zip(p['tests'],r):
            if x[1]!='ok' or x[2].strip()!=t['expect'].strip():bad.append((p['name'],t['input'],t['expect'],x[2]))
            else:n+=1
    for b in bad:print('FAIL %s: %r => expected %r, got %r'%b)
    ok(not bad,'%d tests of the starter shelf fail'%len(bad))
    find=lambda q:shelf.find(None,q,mine=False);name=lambda q:(lambda f:f and (f['row']['spec']['name'],f['same']))(find(q))
    for p in P:
        for a in p['ask']+[p['name']]:ok(name(a)==(p['name'],True),'"%s" finds its own program: %s'%(a,name(a)))
    # the way people really ask, in both languages
    for want,asked in (('Word count','Schreib ein Programm, das die Wörter in einem Text zählt|Write a program that counts words|Ein Programm, das zählt, wie viele Wörter ein Text hat'),('Prime check','Write a program that checks if a number is prime|Schreib ein Programm, das prüft, ob eine Zahl eine Primzahl ist'),
            ('Fahrenheit to Celsius','Write a program that converts Fahrenheit to Celsius|Schreib ein Programm, das Fahrenheit in Celsius umrechnet'),('Reverse text','Write a program that reverses a text|Schreib ein Programm, das einen Text umdreht'),('Remove duplicate lines','Schreib ein Programm, das doppelte Zeilen entfernt|Schreib ein Programm, das doppelte Zeilen löscht'),
            ('Average','Write a program that calculates the average of numbers|Schreib ein Programm, das den Durchschnitt von Zahlen berechnet'),('Longest word','Write a program that finds the longest word|Schreib ein Programm, das das längste Wort findet'),('Morse code','Write a program that converts text to Morse code|Schreib ein Programm, das Text in Morsecode umwandelt'),
            ('Read Morse code','Write a program that converts Morse code to text'),('Roman numerals to number','Write a program that converts Roman numerals to numbers|Ein Programm, das römische Zahlen in Zahlen umwandelt'),('Number to Roman numerals','Write a program that converts numbers to Roman numerals|Ein Programm, das Zahlen in römische Zahlen umwandelt')):
        for q in asked.split('|'):ok(name(q)==(want,True),'%s: %s'%(q,name(q)))
    # one that only checks is another task than one that lists, and other tasks are not taken for the same
    for q in ('Write a program that prints prime numbers','Schreib ein Programm, das Primzahlen findet','count the words longer than 3 letters','Schreib ein Programm, das Wörter zählt, die mit A beginnen','make a password generator','find the shortest word','translate hello to French','Write a program that counts sentences'):ok(not (name(q) or ('',False))[1] or name(q)[0]=='Prime numbers up to a limit','not the same: %s: %s'%(q,name(q)))
    print('PASS update78 shelf %d checks'%n)
