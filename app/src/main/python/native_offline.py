"""Bounded, dependency-free offline operations; no model, network or filesystem writes."""
from datetime import date, timedelta
from fractions import Fraction
from decimal import Decimal, localcontext
import re

ORIGIN='GENESIS offline toolkit'
N=r'[+-]?[0-9]{1,12}(?:\.[0-9]{1,9})?'
UNITS={}
def units(group, pairs):
    for key, factor in pairs.items(): UNITS[key]=(group,Fraction(factor))
units('length',{'mm':'0.001','cm':'0.01','m':1,'km':1000,'in':'0.0254','ft':'0.3048','yd':'0.9144','mi':'1609.344'})
units('mass',{'mg':'0.000001','g':'0.001','kg':1,'oz':'0.028349523125','lb':'0.45359237'})
units('time',{'ms':'0.001','s':1,'min':60,'h':3600,'day':86400})
units('storage',{'b':1,'kb':1000,'mb':1000000,'gb':1000000000,'tb':1000000000000,'kib':1024,'mib':1048576,'gib':1073741824,'tib':1099511627776})
units('volume',{'ml':'0.001','l':1,'us-gal':'3.785411784'})
units('speed',{'m/s':1,'km/h':Fraction(5,18),'mph':'0.44704'})
PREFIX={'offline convert','offline days','offline date','offline statistics','offline tools','offline report'}

def fmt(value):
    with localcontext() as ctx:
        ctx.prec=16
        return format((Decimal(value.numerator)/Decimal(value.denominator)).normalize(),'f') if value else '0'

def reply(text,core=None,root=None):
    if not isinstance(text,str):return None
    key,sep,raw=text.strip().partition(':');key=key.strip().lower();raw=raw.strip()
    if key not in PREFIX:return None
    if key in {'offline report','offline tools'}:
        if sep:raise ValueError('Use Offline tools or Offline report without a colon.')
        if key=='offline tools':
            answer='Offline tools (no external model or internet):\nOffline convert: 2 mi to km\nOffline days: 2026-01-01 to 2026-12-31\nOffline date: 2026-12-31 + 2\nOffline statistics: 1, 2, 3, 4\nOffline report\nLocal only: your question (uses local model for free-form chat, no cloud fallback)\nUnits: mm cm m km in ft yd mi; mg g kg oz lb; ms s min h day; B KB MB GB TB KiB MiB GiB TiB; ml l us-gal; m/s km/h mph; C F K.'
        else:
            if core is None or root is None:raise ValueError('Offline report requires local runtime.')
            path=root/'native-model/local.gguf';present=path.is_file() and not path.is_symlink() and path.stat().st_size>0
            answer='Offline readiness (no network probe)\nLocal GGUF: '+('present; inference not tested' if present else 'not installed; import a compatible model')+'\nWeb permission: '+('on' if core.online_enabled() else 'off')+'\nBuilt-in reasoning, offline toolkit, encrypted memory and maintenance: local execution.\nLive research, cloud models and remote development require network access. Android speech providers may require their own downloads or connectivity. This is not a device-wide network firewall.'
        return {'answer':answer,'origin':ORIGIN}
    if not sep or not raw:raise ValueError('Use Offline tools for the supported syntax.')
    if len(raw)>1600:raise ValueError('Offline input is limited to 1600 characters.')
    if key=='offline convert':
        m=re.fullmatch(r'('+N+r')\s+([a-zA-Z/\-]{1,12})\s+to\s+([a-zA-Z/\-]{1,12})',raw,re.I)
        if not m:raise ValueError('Use Offline convert: 2 mi to km.')
        v=Fraction(m[1]);a,b=m[2].lower(),m[3].lower()
        if a in {'c','f','k'} and b in {'c','f','k'}:
            c=(v-32)*Fraction(5,9) if a=='f' else v-Fraction('273.15') if a=='k' else v
            if c < -Fraction('273.15'):raise ValueError('Temperature below absolute zero.')
            result=c*Fraction(9,5)+32 if b=='f' else c+Fraction('273.15') if b=='k' else c
        elif a in UNITS and b in UNITS and UNITS[a][0]==UNITS[b][0]:result=v*UNITS[a][1]/UNITS[b][1]
        else:raise ValueError('Unsupported units or incompatible dimensions. Use Offline tools.')
        answer=f'{m[1]} {m[2]} = {fmt(result)} {m[3]} (up to 16 significant digits).'
    elif key in {'offline days','offline date'}:
        pattern=r'([0-9]{4}-[0-9]{2}-[0-9]{2})\s+to\s+([0-9]{4}-[0-9]{2}-[0-9]{2})' if key=='offline days' else r'([0-9]{4}-[0-9]{2}-[0-9]{2})\s+([+-])\s*([0-9]{1,6})'
        m=re.fullmatch(pattern,raw,re.I)
        if not m:raise ValueError('Use ISO dates YYYY-MM-DD and the syntax in Offline tools.')
        try:
            start=date.fromisoformat(m[1]);answer=str((date.fromisoformat(m[2])-start).days)+' days (end minus start).' if key=='offline days' else (start+timedelta(days=int(m[2]+m[3]))).isoformat()
        except (ValueError,OverflowError):raise ValueError('Invalid date or date outside supported range.') from None
    else:
        parts=[p.strip() for p in raw.split(',')]
        if not 1<=len(parts)<=100 or any(not re.fullmatch(N,p) for p in parts):raise ValueError('Enter 1–100 comma-separated decimal numbers.')
        vals=sorted(map(Fraction,parts));n=len(vals);mean=sum(vals)/n;median=(vals[(n-1)//2]+vals[n//2])/2
        answer=f'Statistics (up to 16 significant digits)\nCount: {n}\nSum: {fmt(sum(vals))}\nMean: {fmt(mean)}\nMedian: {fmt(median)}\nMinimum: {fmt(vals[0])}\nMaximum: {fmt(vals[-1])}\nRange: {fmt(vals[-1]-vals[0])}'
    return {'answer':answer,'origin':ORIGIN}
