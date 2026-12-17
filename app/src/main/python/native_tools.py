"""Bounded native adapters. Only fixed build-time dependencies; no pip, shell or eval."""
import importlib.metadata as md
import re, threading

PINS={'sympy':'1.14.0','mpmath':'1.3.0','networkx':'3.6.1','packaging':'25.0'}
TOOLS={
 'linear':{'label':'Exact equations','package':'sympy','deps':('sympy','mpmath'),'description':'Solve two linear equations exactly.','input_hint':'Enter a,b,c,d,e,f for ax + by = c and dx + ey = f.','example':'2, 1, 5, 1, -1, 1'},
 'route':{'label':'Shortest route','package':'networkx','deps':('networkx',),'description':'Find a shortest route in your own weighted graph.','input_hint':'Enter positive weighted undirected links, then | start > end. Labels: letters and digits.','example':'A-B:2, B-C:3, A-C:9 | A > C'},
 'version':{'label':'Version compatibility','package':'packaging','deps':('packaging',),'description':'Check a Python package version against a requirement.','input_hint':'Enter version | requirement, using standard Python version operators.','example':'1.2.3 | >=1,<2'},
}
_LOCK=threading.RLock()
_TESTED={}

def _get(ident):
    if not isinstance(ident,str) or ident not in TOOLS:raise ValueError('Choose a supported local tool.')
    return TOOLS[ident]

def _versions(tool):
    out={}
    for name in tool['deps']:
        try:out[name]=md.version(name)
        except md.PackageNotFoundError:out[name]=None
    return out

def _ready(tool):return all(v==PINS[n] for n,v in _versions(tool).items())

def _signature(tool):return tuple(_versions(tool).items())

def _linear(text):
    from sympy import Matrix
    parts=[x.strip() for x in text.split(',')]
    if len(parts)!=6 or any(not re.fullmatch(r'[+-]?\d{1,6}',x,flags=re.ASCII) for x in parts):raise ValueError('Enter exactly six integers, each up to six digits.')
    a,b,c,d,e,f=map(int,parts);m=Matrix([[a,b],[d,e]]);rhs=Matrix([c,f])
    det=m.det()
    if det==0:
        return {'answer':'Infinitely many solutions.' if m.rank()==m.row_join(rhs).rank() else 'No solution.','kind':'singular'}
    x,y=m.inv()*rhs
    if m*Matrix([x,y])!=rhs:raise RuntimeError('Equation verification failed.')
    return {'answer':f'x = {x}; y = {y}','kind':'unique','x':str(x),'y':str(y)}

def _route(text):
    import networkx as nx
    fields=text.split('|')
    if len(fields)!=2:raise ValueError('Enter links | start > end.')
    edges=fields[0].split(','); ends=re.fullmatch(r'\s*([A-Za-z0-9]{1,12})\s*>\s*([A-Za-z0-9]{1,12})\s*',fields[1])
    if not ends or not 1<=len(edges)<=40:raise ValueError('Use 1–40 links and valid start/end labels.')
    g=nx.Graph()
    for item in edges:
        m=re.fullmatch(r'\s*([A-Za-z0-9]{1,12})\s*-\s*([A-Za-z0-9]{1,12})\s*:\s*([0-9]{1,5})\s*',item)
        if not m:raise ValueError('Use A-B:2 style links with positive weights.')
        a,b,w=m.groups();w=int(w)
        if a==b or w<=0 or g.has_edge(a,b):raise ValueError('Links must be positive, unique and connect different nodes.')
        g.add_edge(a,b,weight=w)
    a,b=ends.groups()
    if a not in g or b not in g:raise ValueError('Start and end must exist in the graph.')
    try:path=nx.shortest_path(g,a,b,weight='weight');cost=nx.shortest_path_length(g,a,b,weight='weight')
    except nx.NetworkXNoPath:return {'answer':'No connected route.','kind':'disconnected'}
    if sum(g[u][v]['weight'] for u,v in zip(path,path[1:]))!=cost:raise RuntimeError('Route verification failed.')
    return {'answer':' → '.join(path)+f' · Total: {cost}','path':path,'cost':cost}

def _version(text):
    from packaging.version import Version, InvalidVersion
    from packaging.specifiers import SpecifierSet, InvalidSpecifier
    parts=text.split('|')
    if len(parts)!=2 or not all(1<=len(p.strip())<=120 for p in parts):raise ValueError('Enter version | requirement.')
    v,r=map(str.strip,parts)
    if '===' in r:raise ValueError('Use standard version comparison operators.')
    try:matches=Version(v) in SpecifierSet(r)
    except (InvalidVersion,InvalidSpecifier):raise ValueError('Invalid version or requirement.') from None
    return {'answer':f'{v} '+('matches' if matches else 'does not match')+f' {r}. Version check only, not Android compatibility.','matches':matches}

_RUN={'linear':_linear,'route':_route,'version':_version}

def _compute(ident,text):
    if not isinstance(text,str) or not 1<=len(text.strip())<=1600:raise ValueError('Enter 1–1600 characters.')
    return _RUN[ident](text.strip())

def test(ident):
    tool=_get(ident)
    with _LOCK:
        _TESTED.pop(ident,None)
        if not _ready(tool):raise ValueError('Required pinned package versions unavailable. Rebuild the app with its configured dependencies.')
        checks={'linear':lambda r:r.get('x')=='2' and r.get('y')=='1','route':lambda r:r.get('path')==['A','B','C'] and r.get('cost')==5,'version':lambda r:r.get('matches') is True}
        try:
            r=_compute(ident,tool['example'])
            if not checks[ident](r):raise RuntimeError('Unexpected sample result.')
        except Exception:raise ValueError('Tool test failed. Check the installed dependencies.') from None
        _TESTED[ident]=_signature(tool)
        return {'answer':tool['label']+' passed its local sample test.','origin':tool['package'],'tested':True}

def run(ident,text):
    tool=_get(ident)
    with _LOCK:
        if not _ready(tool):raise ValueError('Required package versions unavailable. Rebuild the app.')
        if _TESTED.get(ident)!=_signature(tool):test(ident)
        try:r=_compute(ident,text)
        except ValueError:raise
        except Exception:
            _TESTED.pop(ident,None)
            raise ValueError('Tool failed. Please test again.') from None
        return {**r,'origin':tool['package']+' '+PINS[tool['package']]+' · local tool','tested':True}

def status(core):
    rows=[]
    with _LOCK:
        for ident,tool in TOOLS.items():
            ready=_ready(tool);tested=ready and _TESTED.get(ident)==_signature(tool)
            rows.append({**{k:v for k,v in tool.items() if k!='deps'},'id':ident,'detected':ready,'tested':tested,'versions':_versions(tool),'reason':'Sample passed in this process.' if tested else 'Pinned dependencies detected; sample test required.' if ready else 'Build dependencies missing or version mismatch.'})
    return {'tools':rows,'answer':'\n'.join(r['label']+': '+r['reason'] for r in rows)+'\n\n'+str(len(core.PKG_CATALOG))+' technologies in the knowledge catalog.','origin':'Local package metadata; no network.'}

def search(core,text):
    if not isinstance(text,str) or not 1<=len(text.strip())<=300:raise ValueError('Enter a package name or task, up to 300 characters.')
    rows,total=core.package_search110(text.strip(),limit=8)
    ready={t['package']:t for t in status(core)['tools']}
    lines=[]
    for r in rows:
        t=ready.get(r['id']);label='Catalog only · separate integration needed'
        if t:label='Local adapter · '+('tested' if t['tested'] else 'test required' if t['detected'] else 'build dependency missing')
        lines.append(r['name']+' — '+r['description']+'\n'+label+'\n'+r['source'])
    return {'answer':'\n\n'.join(lines) if lines else 'No matching package in the local catalog. Try a broader task.','origin':f'{len(rows)} of {total} catalog matches · no installation or online search','count':len(rows)}

# Explicit chat commands only; no model-generated tool names or arbitrary code.
_CHAT=re.compile(r'^(exact equations|gleichungssystem exakt|shortest route|kürzester weg|version check|versionsprüfung)\s*:\s*(.*)$',re.I|re.S)
_CHAT_IDS={'exact equations':'linear','gleichungssystem exakt':'linear','shortest route':'route','kürzester weg':'route','version check':'version','versionsprüfung':'version'}
def chat(text):
    m=_CHAT.fullmatch(text.strip())
    if not m:return None
    return run(_CHAT_IDS[m.group(1).casefold()],m.group(2))
