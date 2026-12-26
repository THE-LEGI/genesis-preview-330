"""Update 78: looks at the head of a model file with plain code, before the engine ever sees it.

A model file from the internet is untrusted: a head that lies about its lengths can make a program written in C read or write where it must not. So
everything is counted here first, with hard limits, and what goes beyond them is refused. No weight is read. The same check runs twice: on the first
bytes of a find before anything is loaded (native_scout), and on the whole file before it becomes a guest (native_team).
"""
import re
import struct

HEAD_MAX = 32 * 1024 * 1024         # the longest head measured so far has 15.8 MB
ENTRIES, TENSORS, ITEMS = 2000, 20000, 4000000
WORD, TEMPLATE, TEXT = 4096, 65536, 1 << 20
_KIND = {0: ('B', 1), 1: ('b', 1), 2: ('H', 2), 3: ('h', 2), 4: ('I', 4), 5: ('i', 4), 6: ('f', 4), 7: ('?', 1), 10: ('Q', 8), 11: ('q', 8), 12: ('d', 8)}
FILES = {0: 'F32', 1: 'F16', 2: 'Q4_0', 3: 'Q4_1', 7: 'Q8_0', 8: 'Q5_0', 9: 'Q5_1', 10: 'Q2_K', 11: 'Q3_K_S', 12: 'Q3_K_M', 13: 'Q3_K_L', 14: 'Q4_K_S', 15: 'Q4_K_M', 16: 'Q5_K_S', 17: 'Q5_K_M', 18: 'Q6_K', 32: 'BF16'}

# What the engine of this app can load (LLM_ARCH_NAMES of llama.cpp b13719) and what writes text. Everything else needs an update of the app first.
ENGINE = 'b13719'
ARCHITECTURES = frozenset(('llama llama4 deci falcon grok gpt2 gptj gptneox mpt baichuan starcoder refact bloom stablelm qwen qwen2 qwen2moe qwen2vl qwen3 qwen3moe qwen3next qwen3vl qwen3vlmoe qwen35 qwen35moe phi2 phi3 phimoe plamo plamo2 plamo3 '
                           'codeshell orion internlm2 minicpm minicpm3 gemma gemma2 gemma3 gemma3n gemma4 starcoder2 mamba mamba2 jamba falcon-h1 xverse command-r cohere2 dbrx olmo olmo2 olmoe openelm arctic deepseek deepseek2 chatglm glm4 glm4moe bitnet jais '
                           'nemotron nemotron_h exaone exaone4 exaone-moe rwkv6 rwkv6qwen2 rwkv7 granite granitemoe granitehybrid graniteswitch granite_swa bailingmoe bailingmoe2 dots1 arcee afmoe minicpm5_moe ernie4_5 ernie4_5-moe hunyuan-moe hunyuan-dense '
                           'hy_v3 hy_v4 hy_v4_flash smollm3 gpt-oss lfm2 lfm2moe lfm3 smallthinker seed_oss apertus mistral3 mistral4').split())


class More(Exception):
    """The head goes on behind the bytes that are here."""


class _Reader:
    def __init__(self, data):
        self.b = data; self.at = 0

    def take(self, n):
        if n < 0 or n > HEAD_MAX or self.at + n > HEAD_MAX:
            raise ValueError('This model file has a head that cannot be right.')
        if self.at + n > len(self.b):
            raise More()
        v = self.b[self.at:self.at + n]; self.at += n
        return v

    def number(self, kind):
        fmt, size = _KIND[kind]
        return struct.unpack('<' + fmt, self.take(size))[0]

    def long(self):
        return struct.unpack('<Q', self.take(8))[0]

    def text(self, most):
        n = self.long()
        if n > most:
            raise ValueError('This model file has a head that cannot be right.')
        return self.take(n)

    def texts(self, count):
        """A list of words: every length is looked at, nothing is kept."""
        b = self.b; at = self.at; end = len(b); unpack = struct.Struct('<Q').unpack_from
        for _ in range(count):
            if at + 8 > end:
                raise More()
            n = unpack(b, at)[0]
            if n > WORD:
                raise ValueError('This model file has a head that cannot be right.')
            at += 8 + n
        if at > HEAD_MAX:
            raise ValueError('This model file has a head that cannot be right.')
        if at > end:
            raise More()
        self.at = at

    def value(self, kind, most):
        if kind in _KIND:
            return self.number(kind)
        if kind == 8:
            return self.text(most).decode('utf-8', 'replace')
        if kind != 9:
            raise ValueError('This model file has a head that cannot be right.')
        inner = struct.unpack('<I', self.take(4))[0]; count = self.long()
        if count > ITEMS or inner not in _KIND and inner != 8:                       # no list inside a list
            raise ValueError('This model file has a head that cannot be right.')
        if inner == 8:
            if count <= 16 and most:                                              # a short list such as the languages is kept
                return [self.text(WORD).decode('utf-8', 'replace') for _ in range(count)]
            self.texts(count)
        else:
            self.take(count * _KIND[inner][1])
        return count


def _start(r):
    if r.take(4) != b'GGUF':
        raise ValueError('This is no model file.')
    version = struct.unpack('<I', r.take(4))[0]; tensors = r.long(); entries = r.long()
    if version != 3 or not 0 < tensors <= TENSORS or not 0 < entries <= ENTRIES:
        raise ValueError('This model file has a head that cannot be right.')
    return version, tensors, entries


def _entry(r, keys):
    name = r.text(256).decode('utf-8', 'replace'); kind = struct.unpack('<I', r.take(4))[0]
    if name in keys:
        raise ValueError('This model file has a head that cannot be right.')
    keys[name] = r.value(kind, TEMPLATE if name.startswith('tokenizer.chat_template') else TEXT)


def head(data):
    """The entries of a head: {'version', 'tensors', 'keys': {name: value}, 'bytes'}. Long lists stand there only with their length. More: give a longer piece."""
    r = _Reader(data); version, tensors, entries = _start(r); keys = {}
    for _ in range(entries):
        _entry(r, keys)
    return {'version': version, 'tensors': tensors, 'keys': keys, 'bytes': r.at}


def begin(data, architecture):
    """The first bytes of a file that is not here yet: its entries as far as they go, by the same rules. The vocabulary makes the whole head up to 16 MB long; the rest is looked at when the file is here."""
    r = _Reader(data); keys = {}
    try:
        for _ in range(_start(r)[2]):
            _entry(r, keys)
    except More:
        pass
    if keys.get('general.architecture') != architecture:
        raise ValueError('This model file is not what its page says.')
    if type(keys.get('split.count')) is int and keys['split.count'] > 1:
        raise ValueError('This model comes in several parts. That does not work here.')
    return keys


def of_file(path):
    with open(path, 'rb') as f:
        data = f.read(HEAD_MAX)
    try:
        return head(data)
    except More:
        raise ValueError('This model file has a head that cannot be right.')


def form(template):
    """The way of talking the engine will use for this file, by the same marks as the engine itself, or '' when it knows none that was tried here."""
    t = template or ''
    if '<|im_start|>' in t:
        return '' if '<|im_sep|>' in t or '<end_of_utterance>' in t else 'chatml'
    if '[INST]' in t:
        return 'mistral' if '[SYSTEM_PROMPT]' in t else ''
    if '<|assistant|>' in t and '<|end|>' in t:
        return 'phi3'
    if '<|assistant|>' in t and '<|user|>' in t:
        return ''
    if '<start_of_turn>' in t:
        return 'gemma'
    if '<|start_header_id|>' in t and '<|end_header_id|>' in t:
        return 'llama3'
    if '<|start_of_role|>' in t:
        return 'granite'
    if '<\uff5chy_Assistant\uff5c>' in t:
        return 'hunyuan'
    return ''


# One root, one vote: two models that were made from the same one, or by the same makers, make the same mistakes.
_ROOTS = (('qwen', 'qwen'), ('granite', 'granite'), ('mistral', 'mistral'), ('ministral', 'mistral'), ('gemma', 'gemma'), ('llama', 'llama'), ('minicpm', 'minicpm'), ('smollm', 'smollm'), ('phi', 'phi'), ('hunyuan', 'hunyuan'), ('hy_v', 'hunyuan'), ('hy-', 'hunyuan'), ('lfm', 'lfm'), ('olmo', 'olmo'),
          ('exaone', 'exaone'), ('falcon', 'falcon'), ('deepseek', 'deepseek'), ('nemotron', 'nemotron'), ('gpt-oss', 'gpt-oss'), ('apertus', 'apertus'), ('k2', 'k2'))


def family(architecture='', base='', name=''):
    """The root of a model: the model it was made from, else its kind of net, else its name. '' when nothing says it."""
    for text in (base, architecture, name):
        t = str(text or '').casefold().rsplit('/', 1)[-1]
        hit = next((root for mark, root in _ROOTS if re.search(r'(?:^|[^a-z])' + re.escape(mark), t)), '')
        if hit:
            return hit
    return re.sub(r'[^a-z0-9]+', '-', str(architecture or name or '').casefold()).strip('-')[:24]


def facts(h):
    """What the app wants to know about a model, from its head."""
    k = h['keys']; arch = str(k.get('general.architecture') or '')[:40]; text = lambda name: str(k.get(name) or '')[:120] if isinstance(k.get(name), str) else ''
    template = k.get('tokenizer.chat_template'); template = template if isinstance(template, str) else ''; kind = k.get('general.file_type')
    base = text('general.base_model.0.repo_url') or text('general.base_model.0.name'); after = template.rfind('add_generation_prompt'); words = k.get('tokenizer.ggml.tokens'); context = k.get(arch + '.context_length')
    return {'name': text('general.name'), 'architecture': arch, 'quantization': FILES.get(kind, ''), 'form': form(template), 'thinks': after >= 0 and '<think>' in template[after:], 'family': family(arch, base, text('general.name')),
            'context': context if type(context) is int else 0, 'words': words if type(words) is int else len(words) if isinstance(words, list) else 0}


def check(h, architecture=''):
    """Refuses a file that cannot be one of her team, with the reason. architecture: what the publisher's page said."""
    k = h['keys']; f = facts(h); arch = f['architecture']
    if architecture and arch != architecture:
        raise ValueError('This model file is not what its page says.')
    if arch not in ARCHITECTURES:
        raise ValueError('The engine of this app does not know this kind of model yet.')
    if type(k.get('split.count')) is int and k['split.count'] > 1:
        raise ValueError('This model comes in several parts. That does not work here.')
    if arch + '.pooling_type' in k or any(n.startswith('clip.') for n in k) or k.get('general.type', 'model') != 'model':
        raise ValueError('This model cannot hold a conversation.')
    if not f['form']:
        raise ValueError('The engine of this app does not know how to talk to this model.')
