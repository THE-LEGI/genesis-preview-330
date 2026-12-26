"""Bounded, exact local reasoning. No eval, external calls or model execution."""
import re
from fractions import Fraction
from decimal import Decimal, localcontext
import native_numbers as numbers

N=r'[+-]?[0-9]{1,9}(?:\.[0-9]{1,8})?'
U=r'[0-9]{1,9}(?:\.[0-9]{1,8})?'
ORIGIN='GENESIS exact local reasoning'

def display(x):
    if x.denominator==1:return str(x.numerator)
    d=x.denominator;twos=fives=0
    while d%2==0:d//=2;twos+=1
    while d%5==0:d//=5;fives+=1
    places=max(twos,fives)
    if d==1 and places<=32:
        digits=str(abs(x.numerator)*2**(places-twos)*5**(places-fives)).zfill(places+1)
        return ('-' if x<0 else '')+digits[:-places]+'.'+digits[-places:]
    with localcontext() as c:
        c.prec=15
        return str(x)+' (approximately '+str(Decimal(x.numerator)/Decimal(x.denominator))+')'

def result(answer,problem=''):
    return {'answer':answer,'origin':ORIGIN,'problem':problem}

def percent_question(text):
    patterns=(
        ('share',r'what percent(?:age)? of ('+N+r') is ('+N+r')'),
        ('share_reverse',r'('+N+r') is what percent(?:age)? of ('+N+r')'),
        ('change',r'(?:what is the )?percentage change from ('+N+r') to ('+N+r')'),
        ('change',r'percent change from ('+N+r') to ('+N+r')'),
        ('increase',r'increase ('+N+r') by ('+U+r')\s*%'),
        ('decrease',r'decrease ('+N+r') by ('+U+r')\s*%'))
    for kind,pattern in patterns:
        m=re.fullmatch(pattern,text,re.I)
        if m:
            a,b=map(Fraction,m.groups())
            if kind=='share_reverse':a,b=b,a;kind='share'
            if kind in ('share','change'):
                if a==0:return result('A percentage relative to zero is undefined.','Zero baseline.')
                if kind=='change' and a<0:return result('Percentage change from a negative baseline is convention-dependent. Specify the convention before calculating.','Ambiguous negative baseline.')
                val=(b if kind=='share' else b-a)/a*100
                formula=f'{b} ÷ {a} × 100' if kind=='share' else f'({b} − {a}) ÷ {a} × 100'
                return result(f'{display(val)}%. Calculation: {formula}.')
            val=a*(1+(b if kind=='increase' else -b)/100)
            return result(f'{display(val)}. Calculation: {a} × (1 {"+" if kind=="increase" else "−"} {b}/100).')
    return None

# Linear expressions with x, signed constants and explicit multiplication or division.
# Parse a tiny grammar with exact affine pairs (coefficient, constant). Reject nonlinear terms.
def affine(text):
    text=text.replace('×','*').replace('÷','/').replace('−','-').lower()
    tokens=re.findall(U+r'|[x()+*/-]',text)
    if not tokens or len(tokens)>64 or ''.join(tokens)!=re.sub(r'[ \t]','',text):raise ValueError('Unsupported equation syntax.')
    if any(a[-1].isdigit() and b[0].isdigit() for a,b in zip(tokens,tokens[1:])):raise ValueError('Invalid numeric literal.')
    # Only conventional adjacent numeric coefficient x (2x), not arbitrary implicit multiplication.
    seq=[]
    for t in tokens:
        if seq and seq[-1][0].isdigit() and t=='x':seq.append('*')
        seq.append(t)
    tokens=seq;i=0
    def bounded(pair):
        if any(max(v.numerator.bit_length(),v.denominator.bit_length())>512 for v in pair):raise ValueError('Equation exceeds exact arithmetic budget.')
        return pair
    def factor(depth):
        nonlocal i
        if depth>16 or i>=len(tokens):raise ValueError('Invalid or excessively nested expression.')
        tok=tokens[i];i+=1
        if tok in ('+','-'):
            a,b=factor(depth+1);return (a,b) if tok=='+' else (-a,-b)
        if tok=='(':
            v=expression(depth+1)
            if i>=len(tokens) or tokens[i]!=')':raise ValueError('Unbalanced parentheses.')
            i+=1;return v
        if tok=='x':return Fraction(1),Fraction(0)
        if tok[0].isdigit():return Fraction(0),Fraction(tok)
        raise ValueError('Expected a number or x.')
    def term(depth):
        nonlocal i
        a,b=factor(depth)
        while i<len(tokens) and tokens[i] in ('*','/'):
            op=tokens[i];i+=1;c,d=factor(depth)
            if op=='*':
                if a and c:raise ValueError('Nonlinear equation is outside this exact solver.')
                a,b=bounded((a*d+b*c,b*d))
            else:
                if c:raise ValueError('Variable denominator is outside this exact solver.')
                if not d:raise ValueError('Division by zero is undefined.')
                a,b=bounded((a/d,b/d))
        return a,b
    def expression(depth):
        nonlocal i
        a,b=term(depth)
        while i<len(tokens) and tokens[i] in ('+','-'):
            op=tokens[i];i+=1;c,d=term(depth)
            a,b=bounded((a+c,b+d) if op=='+' else (a-c,b-d))
        return a,b
    v=expression(0)
    if i!=len(tokens):raise ValueError('Unexpected equation token.')
    return v

def equation(text):
    m=re.fullmatch(r'(?:solve(?: for x)?\s*:?\s*|find x\s*:\s*)([0-9.xX()+*/×÷−= \t-]{1,160})',text,re.I)
    if not m:return None
    eq=m[1].strip()
    if eq.count('=')!=1 or 'x' not in eq.lower():return None
    try:
        a,b=affine(eq.split('=')[0]);c,d=affine(eq.split('=')[1])
        k,v=a-c,d-b
        if not k:return result('Infinitely many real solutions: both sides are identical.' if not v else 'No solution: the variable terms cancel but the constants differ.')
        x=v/k;left=a*x+b;right=c*x+d
        assert left==right
        return result(f'x = {display(x)}.\nCollect variable terms: ({k})x = {v}.\nSubstitution check: both sides equal {display(left)}.')
    except ValueError as exc:return result(str(exc),'Exact linear solver could not resolve the equation.')

def reply(text):
    if not isinstance(text,str) or not 1<=len(text)<=2000 or '\n' in text or '\r' in text:return None
    text=text.strip().rstrip('?!.').strip()
    return percent_question(text) or equation(text)

def arithmetic_expected(question):
    """Independent exact reference for narrow existing arithmetic intents."""
    q=question.strip().rstrip('?!.' ).strip()
    m=re.fullmatch(r'(?:calculate|compute|what is)\s+([0-9.()+*/×÷− \t-]{1,128})',q,re.I)
    if m:
        try:
            a,b=affine(m[1])
            if not a:return b
        except ValueError:pass
    m=re.fullmatch(r'(?:calculate|compute|what is)\s+('+N+r')\s+(plus|minus|times|multiplied by|divided by)\s+('+N+r')',q,re.I)
    if m:
        x,y=Fraction(m[1]),Fraction(m[3]);op=m[2].lower()
        if op=='plus':return x+y
        if op=='minus':return x-y
        if op in ('times','multiplied by'):return x*y
        if y:return x/y
    return None

def question_problem(question,answer):
    """Detect only unambiguous wrong standalone final answers to known exact questions.
    Do not infer errors from free-form prose, quotes, approximations or partial answers."""
    if not isinstance(question,str) or not isinstance(answer,str) or len(question)>2000 or len(answer)>16000:return ''
    m=re.fullmatch(r'\s*(?:answer\s*:\s*|antwort\s*:\s*)?(x\s*=\s*)?([+-]?'+numbers.NUMBER+r')(%)?\s*[.!]?\s*',answer,re.I)
    if not m or len(m[2])>80 or numbers.sign(m[2]) is None:return ''
    said={Fraction(numbers.machine(m[2],mark)) for mark in '.,'}      # Update 78: 7.500 and 2,5 are right in German writing
    r=reply(question)
    if r:
        if r.get('problem'):return ''
        expected=re.match(r'(x = )?('+N+r')(%)?\.(?:\s|$)',r['answer'])
        if not expected:return '' # fraction approximations are intentionally not classified
        if bool(m[1])!=bool(expected[1]) or bool(m[3])!=bool(expected[3]):return ''
        if Fraction(expected[2]) not in said:return 'Question-aware check: the exact local result is '+expected[0].strip()+' Review the model answer.'
    elif not m[1] and not m[3]:
        expected=arithmetic_expected(question)
        if expected is not None:
            exact=display(expected)
            if re.fullmatch(N,exact) and expected not in said:return 'Question-aware check: the exact local result is '+exact+'. Review the model answer.'
    return ''

def prompt_hint(text):
    if not isinstance(text,str):return ''
    t=text.lower()
    if re.search(r'\b(compare|evaluate|trade.?offs|recommend|choose|decide)\b',t):return ' For comparisons, use consistent criteria, separate facts from assumptions, and explain the decisive trade-off.'
    if re.search(r'\b(calculate|solve|prove|derive|debug|why|reason)\b',t):return ' For reasoning, check constraints and the final result; distinguish a proven result from a plausible explanation.'
    return ''
