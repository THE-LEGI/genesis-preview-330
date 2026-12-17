"""Bounded math verification and answer provenance, using recovered bridge."""
import json,pathlib,sys,tempfile
sys.path.insert(0,str(pathlib.Path(__file__).resolve().parents[1]/'app/src/main/python'))
import native_evolution as e,native_bridge as b
n=0
def check(x,label):
 global n
 assert x,label
 n+=1;print('PASS',label,flush=True)
for v,prime,factor in [(-7,False,None),(0,False,None),(1,False,None),(2,True,None),(4,False,2),(17,True,None),(49,False,7),(999983,True,None),(999999999999,False,3)]:
 check(e.prime_factor(v)==(prime,factor),f'prime {v}')
for q in ('Is 4 a prime number?','is the number 4 prime?','Check primality: 4','Ist 4 eine Primzahl?'):
 check('2 × 2 = 4' in e.prime_reply(q)['answer'],q)
check(e.prime_reply('Write a story about a prime number') is None,'free-form question not intercepted')
check(e.prime_reply('Is 1234567890123456 prime?') is None,'bounded integer input')
wrong='Sure! Did you know that the number 4 is considered a prime number? That means it can only be divided by 1 and itself.'
check('4 is not prime' in e.math_claim_problem(wrong),'exact screenshot claim detected')
check(not e.math_claim_problem('4 is not a prime number.'),'correct negated claim not flagged')
check(not e.math_claim_problem('7 is a prime number.'),'correct claim not flagged')
check(not e.math_claim_problem('4 is a prime example.'),'nonmathematical phrase ignored')
check('not prime' in e.math_claim_problem('-2 is a prime number.'),'negative claim flagged')
check('not prime' in e.math_claim_problem('4 ist eine Primzahl.'),'German false claim flagged')
check('2 + 2 = 4' in e.math_claim_problem('2 + 2 = 5.'),'incorrect arithmetic detected')
check('3 × 4 = 12' in e.math_claim_problem('3 × 4 = 14.'),'multiplication checked')
check(not e.math_claim_problem('3 + 4 = 7.'),'correct equation not flagged')
check(not e.math_claim_problem('2 + 3 + 4 = 9.'),'chained arithmetic not misread')
check(not e.math_claim_problem('1.5 + 2 = 3.5.'),'decimal not misread')
check(not e.math_claim_problem('2 + 2 = 4.0'),'decimal output not misread')
check('identity' in e.response_problem('I am ChatGPT.'),'existing identity diagnostic preserved')
def call(cmd,**data):return json.loads(b.dispatch(cmd,json.dumps(data)))
with tempfile.TemporaryDirectory() as d:
 b.configure(d);pw='Review-Owner-123456'
 check('error' in call('ask',text='Is 4 prime?'),'locked tools inaccessible')
 check(call('create',password=pw,confirm=pw)['unlocked'],'vault created')
 check('No previous' in call('ask',text='Review last answer')['answer'],'empty review')
 r=call('ask',text='Is 4 prime?');check(r['origin']=='Exact local integer verification' and '2 × 2' in r['answer'],'deterministic tool routes before model')
 r=call('record_chat',text='Say something',answer=wrong,kind='model',model='fixture');check('4 is not prime' in r['history'][-1]['problem'],'bad generated answer flagged at save')
 check(call('native_context')['messages']==[],'flagged answer excluded from future context')
 check('4 is not prime' in call('ask',text='Review last answer')['answer'],'previous answer review')
 # Simulate previous-version record without diagnostic; no live data migration needed.
 with b._core.db() as c:
  c.execute('UPDATE turn_provenance210 SET body=?',('{}',))
 check('4 is not prime' in call('status')['history'][-1]['problem'],'legacy error visible without rewriting history')
 check(call('native_context')['messages']==[],'legacy error excluded from model context')
 r=call('record_chat',text='What is 2 plus 2?',answer='2 + 2 = 4.',kind='model',model='fixture');check(not r['history'][-1]['problem'],'correct answer accepted')
 check('does not verify general facts' in call('ask',text='Review last answer')['answer'],'review does not claim general verification')
print(n,'accuracy checks passed')
