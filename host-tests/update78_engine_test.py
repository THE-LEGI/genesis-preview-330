"""Update 78, the language engine: what the C++ part, the Java part, the Python part and the build file must agree about."""
import json,os,re,sys,tempfile,shutil
ROOT=os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
sys.path.insert(0,os.path.join(ROOT,'app','src','main','python'))
def src(*p):return open(os.path.join(ROOT,*p),encoding='utf-8').read()
n=0
def ok(good,what):
    global n
    assert good,what
    n+=1
J=('app','src','main','java','org','genesis','preview')
NC=src(*J,'NativeChat.java');MAIN=src(*J,'MainActivity.java');POLICY=src(*J,'GenerationPolicy.java');CAT=src(*J,'ModelCatalog.java')
STORE=src(*J,'ModelStore.java')
CPP=src('app','src','main','cpp','native_chat.cpp');BUILD=src('app','src','main','cpp','CMakeLists.txt');MOCK=src('host-tests','mock-llama','llama.h')

# 1. One place names the engine version; the start file of the chat is tied to it
commit=re.search(r'set\(LLAMA_COMMIT ([0-9a-f]{40})\)',BUILD)
ok(bool(commit),'the engine version is a full commit id')
ok(BUILD.count(commit.group(1))==1 and 'GIT_REPOSITORY https://github.com/ggml-org/llama.cpp.git GIT_TAG ${LLAMA_COMMIT})' in BUILD,'it is named once and used for the download')
ok('target_compile_definitions(genesis_native PRIVATE GENESIS_ENGINE="${LLAMA_COMMIT}")' in BUILD and '"GENESIS start 1\\n" GENESIS_ENGINE "\\n"' in CPP,'and it stands in the start file, so a new version never reads an old one')
release=re.search(r'release (b\d+)',BUILD).group(1)
ok(release in MOCK.split('\n')[0],'the fake engine names the same release: '+release)

# 2. The fixed beginning of the chat: what Java looks for is what Python writes
begin=re.search(r'CHAT_SYSTEM="([^"]+)"',NC).group(1);notes=re.search(r'OWN_NOTES="([^"]+)"',NC).group(1)
import native_bridge as b,native_self as S
def call(cmd,**d):return json.loads(b.dispatch(cmd,json.dumps(d)))
fixed=[]
for owner,page in (('First-owner-4821x','I like tides, old maps and the way small programs grow. I work slowly and check twice.'),('Second-owner-993y','Now I read about bees and bridges. I am unsure about many things and say so.')):
    b._root=None;b._core=None;b._conversations_ready=False;sys.modules.pop('genesis_core',None)
    d=tempfile.mkdtemp();b.configure(d);b.set_language('en');call('create',password=owner,confirm=owner)
    before=b._system_context()
    ok(before.startswith(begin) and notes not in before,'without her own page the whole text is the fixed beginning')
    S.keep(b._core,page,'her');text=call('native_context',text='Hello',budget=6400)['system']
    ok(text.startswith(begin) and text.count(notes)==1 and page in text,'her page follows behind the marker')
    ok(text[:text.index(notes)]==before,'the part before the marker does not change with her page')
    fixed.append(before);shutil.rmtree(d,ignore_errors=True)
ok(fixed[0]==fixed[1],'and it is the same for every owner: nothing private can be in it')
ok(len(fixed[0].encode())<16384,'it is short enough to be read once')
ok(re.search(r'NativeChat\.ask(Form)?\(path,modelPrompt,history,context\.optString\("system"\),',MAIN),'the chat hands that text to the engine unchanged')
ok(sorted(re.findall(r'"/(start-\w+\.state)"',CPP))==sorted(re.findall(r'"(start-\w+\.state)"',STORE))==['start-both.state','start-keys.state','start-wide.state'],'the model store knows the files of every kind of memory and removes them with the model')

# 3. A model that never thinks
old=CAT.index('"qwen3-4b-q4km"');new=CAT.index('"qwen3-4b-2507-q4km"')
ok(new<old,'of two models that need the same memory the first one is recommended: the new one')
ok('2497281120L, "3605803b982cb64aead44f6c1b2ae36e3acdb41d8e46c8a94c6533bc4c67e597", 7000, false, "Apache-2.0"' in CAT and '"a06e946bb6b655725eafa393f4a9745d460374c9"' in CAT,'its file is pinned by commit, size and SHA-256, and it is marked as not thinking')
ok('if(!ModelCatalog.thinks(new java.io.File(path).length()))policy=policy.direct();' in NC and 'think_budget >= 0 && template_thinks(tmpl)' in CPP,'both sides leave the think block out for it')

# 4. Threads
ok('gen=Math.min(cores,4),batch=Math.min(cores,4);' in POLICY,'reading uses four threads like writing')
ok('ggml_threadpool_free' in CPP and CPP.count('ggml_threadpool_free')==1 and 'ctx.reset(); for (auto &c : crews) ggml_threadpool_free(c.pool);' in CPP,'a group of threads is freed in one place only: after its context')
print('PASS update78 engine',n,'checks')
