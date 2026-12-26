/*
 * runner.js for "java" (Java).
 * One file, two roles:
 *   - loaded with <script> in the page it defines window.__genesisLang = { load, run, stop }
 *   - loaded by that object as a dedicated Worker it holds the language runtime
 * Everything the runtime needs is read from the folder pack/ next to this file. Nothing else is requested.
 *
 *   await __genesisLang.load()                       -> loads the runtime (throws an Error with a readable text if that fails)
 *   await __genesisLang.run(code, input, options)    -> { ok:true, out:"what the program printed" }
 *                                                       { ok:false, out:"readable error with line number", printed:"what was printed before it" }
 *        options.timeoutMs  stop the program by itself after this time (loading the runtime and compiling do not count)
 *        options.prepareMs  the longest time for compiling (default 120000); only used together with timeoutMs
 *        options.maxOutput  stop the program when it prints more characters than this (default 1000000)
 *   __genesisLang.stop()                             -> ends the running program at once; its run() answers { ok:false, stopped:true }
 *                                                       the next run() starts a new worker by itself
 * The same without a promise, because WebView.evaluateJavascript does not wait for one:
 *   __genesisLang.start(code, input, options)        -> a number for this run
 *   __genesisLang.poll(number)                       -> null while it is running, then the result of run() (once)
 */
(function () {
'use strict';
var ID = 'java';
if (typeof document !== 'undefined') { host(); } else { worker(); }

// ------------------------------------------------------------------------------------------------ page side
function host() {
  var src = document.currentScript && document.currentScript.src || new URL('runner.js', location.href).href;
  var w = null, loading = null, job = null, queue = Promise.resolve(), kept = {}, seq = 0, tickets = 0, results = {};

  function start() {
    if (loading) return loading;
    var t0 = performance.now();
    loading = new Promise(function (resolve, reject) {
      var me = new Worker(src, { name: ID });
      w = me;
      me.fail = function (text) { if (w === me) drop(); reject(new Error(text)); };
      me.onerror = function (e) {
        e.preventDefault && e.preventDefault();
        var text = 'The language worker failed: ' + (e.message || 'it could not be started') + (e.lineno ? ' (line ' + e.lineno + ')' : '');
        if (job && job.w === me) finish(job, { ok: false, out: text, crashed: true });
        me.fail(text);
      };
      me.onmessage = function (e) {
        var m = e.data;
        if (m.t === 'keep') { kept[m.url] = m.module; return; }                // compiled code is kept for a quick restart after stop()
        if (m.t === 'loaded') { resolve({ ok: true, ms: Math.round(performance.now() - t0), info: m.info }); return; }
        if (m.t === 'loadfail') { me.fail(m.text); return; }
        if (!job || job.w !== me || m.id !== job.id) return;
        if (m.t === 'begin') { job.began = performance.now(); arm(job, m.early); return; }
        if (m.t === 'part') { job.part += m.text; return; }
        if (m.t === 'flood') { cut(job, { ok: false, out: 'Stopped: the program printed more than ' + job.max + ' characters. Is there an endless loop?', printed: job.part.slice(0, 4000), flood: true }); return; }
        if (m.t === 'done') { m.r.ms = Math.round(performance.now() - (job.began || job.t0)); if (m.r.dead) drop(); finish(job, m.r); }   // dead: the runtime cannot be used again
      };
      me.postMessage({ t: 'load', kept: kept });
    });
    loading.catch(function () {});
    return loading;
  }
  function drop() { if (w) { w.terminate(); w = null; } loading = null; }
  function finish(j, r) { if (j.over) return; j.over = true; clearTimeout(j.timer); if (job === j) job = null; j.resolve(r); }
  function cut(j, r) { r.ms = Math.round(performance.now() - (j.began || j.t0)); drop(); finish(j, r); }
  function arm(j, early) {                                                        // early: the program is still being compiled
    clearTimeout(j.timer); if (!(j.limit > 0)) return;
    var ms = early ? Math.max(j.limit, j.prepare) : j.limit;
    j.timer = setTimeout(function () {
      cut(j, { ok: false, out: early ? 'Stopped: the program could not be prepared within ' + (ms / 1000) + ' seconds.' : 'Stopped: the program was still running after ' + (ms / 1000) + ' seconds. Is there an endless loop?', printed: j.part.slice(0, 4000), timeout: true });
    }, ms);
  }
  function runNow(code, input, options) {
    return new Promise(function (resolve) {
      var j = { id: ++seq, resolve: resolve, part: '', t0: performance.now(), limit: options && options.timeoutMs || 0, prepare: options && options.prepareMs || 120000, max: options && options.maxOutput || 1000000 };
      job = j;
      start().then(function () {
        if (j.over) return;
        j.w = w;
        w.postMessage({ t: 'run', id: j.id, code: String(code), input: input == null ? '' : String(input), max: j.max });
      }, function (e) { finish(j, { ok: false, out: e.message, loadFailed: true }); });
    });
  }
  window.__genesisLang = {
    id: ID,
    load: async function () { return start(); },
    run: async function (code, input, options) {                                 // runs are queued: one program at a time
      var p = queue.then(function () { return runNow(code, input, options); });
      queue = p.catch(function () {});
      return p;
    },
    stop: function () {
      if (job) { cut(job, { ok: false, out: 'Stopped.', printed: job.part.slice(0, 4000), stopped: true }); return true; }
      drop(); return false;
    },
    start: function (code, input, options) {
      var n = ++tickets; results[n] = null;
      window.__genesisLang.run(code, input, options).then(function (r) { results[n] = r; }, function (e) { results[n] = { ok: false, out: String(e && e.message || e) }; });
      return n;
    },
    poll: function (n) {
      if (!(n in results)) return { ok: false, out: 'There is no run with the number ' + n + '.' };
      var r = results[n]; if (r) delete results[n]; return r;
    }
  };
}

// ------------------------------------------------------------------------------------------------ worker side
function worker() {
  var BASE = new URL('pack/', self.location.href).href;
  // Files of the pack are read with fetch. Nothing else that opens a connection is left to a program, although the page's policy forbids it as well.
  ['WebSocket', 'WebSocketStream', 'WebTransport', 'EventSource', 'RTCPeerConnection'].forEach(function (n) { try { Object.defineProperty(self, n, { value: undefined }); } catch (e) { /* the policy stands */ } });
  var kept = {}, ready = null, cur = null;
  var realFetch = self.fetch.bind(self), realStream = WebAssembly.compileStreaming.bind(WebAssembly), realInst = WebAssembly.instantiate.bind(WebAssembly);
  var say = self.postMessage.bind(self);
  function keep(url, module) { kept[url] = module; try { say({ t: 'keep', url: url, module: module }); } catch (e) { /* only a speed-up */ } }

  // rewrites the memory section of a WebAssembly file while it streams by: "at least n pages" becomes "n to max pages"
  function memoryLimit(max) {
    var head = new Uint8Array(0), done = false;
    function leb(b, i) { var r = 0, s = 0, c; do { c = b[i++]; if (c === undefined) return null; r += (c & 127) * Math.pow(2, s); s += 7; } while (c & 128); return [r, i]; }
    function num(n) { var o = []; do { var c = n & 127; n >>>= 7; o.push(n ? c | 128 : c); } while (n); return o; }
    return new TransformStream({
      transform: function (part, c) {
        if (done) { c.enqueue(part); return; }
        var b = new Uint8Array(head.length + part.length), i = 8; b.set(head); b.set(part, head.length); head = b;
        while (i < b.length) {
          var id = b[i], l = leb(b, i + 1); if (!l || l[1] + (id === 5 ? l[0] : 0) > b.length) return;
          if (id === 5 && b[l[1]] === 1 && b[l[1] + 1] === 0) {
            var body = [1, 1].concat(Array.from(b.subarray(l[1] + 2, l[1] + l[0])), num(max));
            c.enqueue(b.subarray(0, i)); c.enqueue(new Uint8Array([5].concat(num(body.length), body))); c.enqueue(b.subarray(l[1] + l[0])); done = true; return;
          }
          if (id >= 5 && id !== 0) { done = true; c.enqueue(b); return; }
          i = l[1] + l[0];
        }
      },
      flush: function (c) { if (!done) c.enqueue(head); }
    });
  }

  // Tools for the language part below
  var env = {
    base: BASE, kept: function (url) { return kept[url]; }, keep: keep,
    url: function (p) { return new URL(p, BASE).href; },
    get: async function (p) {
      var r = await realFetch(env.url(p));
      if (!r.ok) throw new Error('The file ' + p + ' of the language pack is missing (' + r.status + ')');
      return r;
    },
    bytes: async function (p) { return new Uint8Array(await (await env.get(p)).arrayBuffer()); },
    text: async function (p) { return (await env.get(p)).text(); },
    json: async function (p) { return (await env.get(p)).json(); },
    gunzip: async function (p) { return new Uint8Array(await new Response((await env.get(p)).body.pipeThrough(new DecompressionStream('gzip'))).arrayBuffer()); },
    // compiled WebAssembly, taken from the last worker when there was one; maxPages (64 KB each) sets an upper limit for a memory that has none
    module: async function (p, gz, maxPages) {
      var url = env.url(p);
      if (kept[url]) return kept[url];
      var r = await env.get(p);
      if (gz || maxPages) { var b = gz ? r.body.pipeThrough(new DecompressionStream('gzip')) : r.body; r = new Response(maxPages ? b.pipeThrough(memoryLimit(maxPages)) : b, { headers: { 'content-type': 'application/wasm' } }); }
      var m = /application\/wasm/.test(r.headers.get('content-type') || '') ? await realStream(r) : await WebAssembly.compile(await r.arrayBuffer());
      keep(url, m);
      return m;
    },
    // libraries that load their .wasm themselves get the kept module too
    shareWasm: function () {
      self.fetch = function (u, o) {
        var url = typeof u === 'string' ? new URL(u, self.location.href).href : u && (u.url || u.href);
        if (kept[url]) { var r = new Response(new Uint8Array(0), { headers: { 'content-type': 'application/wasm' } }); Object.defineProperty(r, 'url', { value: url }); return Promise.resolve(r); }
        return realFetch(u, o);
      };
      WebAssembly.compileStreaming = async function (s, options) {
        var r = await s, url = r.url;
        if (kept[url]) return kept[url];
        var m = await realStream(r, options); if (url) keep(url, m); return m;
      };
      WebAssembly.instantiateStreaming = async function (s, imports, options) {
        var m = await WebAssembly.compileStreaming(s, options);
        return { module: m, instance: await realInst(m, imports) };
      };
    }
  };

  // What the program prints is collected here
  function Io(m) {
    this.id = m.id; this.max = m.max; this.input = m.input; this.chunks = []; this.size = 0; this.sent = 0; this.last = 0; this.wait = '';
    this.errs = []; this.errSize = 0;
    this.dec = new TextDecoder(); this.dec2 = new TextDecoder();
  }
  Io.prototype.out = function (text) {
    if (!text) return;
    this.chunks.push(text); this.size += text.length;
    if (this.sent < 4000) {                                                      // the page sees the first part at once, for the case that the program must be stopped
      this.wait += text; var now = performance.now();
      if (now - this.last > 100 || this.wait.length > 2000) { say({ t: 'part', id: this.id, text: this.wait }); this.sent += this.wait.length; this.wait = ''; this.last = now; }
    }
    if (this.size > this.max) { if (!this.flooded) { this.flooded = true; say({ t: 'flood', id: this.id }); } throw new Error('too much output'); }
  };
  Io.prototype.err = function (text) { if (text && this.errSize < 60000) { this.errs.push(text); this.errSize += text.length; } };
  Io.prototype.outBytes = function (b) { this.out(this.dec.decode(b, { stream: true })); };
  Io.prototype.errBytes = function (b) { this.err(this.dec2.decode(b, { stream: true })); };
  Io.prototype.text = function () { return this.chunks.join(''); };
  Io.prototype.errText = function () { return this.errs.join(''); };
  Io.prototype.begin = function (early) { say({ t: 'begin', id: this.id, early: !!early }); };   // the time limit counts from here; early: only compiling starts
  // answers of the language part
  Io.prototype.good = function () { return { ok: true, out: this.text(), warn: this.errText() || undefined }; };
  Io.prototype.bad = function (text, more) {
    text = String(text == null ? '' : text).replace(/\s+$/, '') || 'The program failed without a message.';
    if (text.length > 6000) text = text.slice(0, 4000) + '\n[...]\n' + text.slice(-1500);
    var r = { ok: false, out: text, printed: this.text().slice(0, 4000) };
    for (var k in more) r[k] = more[k];
    return r;
  };

  var lang = language(env);
  self.addEventListener('message', function (e) {
    var m = e.data;
    if (!m || typeof m !== 'object' || (m.t !== 'load' && m.t !== 'run')) return;
    e.stopImmediatePropagation();
    if (m.t === 'load') {
      kept = m.kept || {};
      ready = (async function () { return lang.load(); })();
      ready.then(function (info) { say({ t: 'loaded', info: info }); }, function (x) { say({ t: 'loadfail', text: 'The runtime for Java could not be loaded: ' + (x && x.message || x) }); });
      return;
    }
    (async function () {
      await ready;
      var io = cur = new Io(m), r;
      try {
        io.begin(true);
        r = await lang.run(m.code, m.input, io);
        if (!r) r = io.good();
      } catch (x) {
        r = io.bad(x && (x.message || x) || 'unknown error');
      }
      say({ t: 'done', id: m.id, r: r });
    })();
  });
}

// ------------------------------------------------------------------------------------------------ Java
// Java = OpenJDK's javac plus the TeaVM compiler, both compiled to WebAssembly: source -> class files -> WebAssembly -> run.
// System.in reads the input, System.out prints. Class library: the part of java.* that TeaVM offers.
function language(env) {
  var rt, compiler, messages = [], enc = new TextEncoder(), dec = new TextDecoder(), T = 'dist/teavm/';
  function u8(x) { return x == null ? new Uint8Array(0) : x instanceof ArrayBuffer ? new Uint8Array(x) : new Uint8Array(x.buffer, x.byteOffset, x.byteLength); }
  function files() {                                                             // java.io files live in memory for one run
    var disk = new Map(), ops = new Map(), n = 0;
    function good(b) { var r = new Int8Array(b.length + 1); r.set(b, 1); return r; }
    function fail(t) { var b = enc.encode(t), r = new Int8Array(b.length + 1); r[0] = 1; r.set(b, 1); return r; }
    function store(r) { ops.set(++n, r); return n; }
    function get(id) { return ops.get(id | 0) || fail('released'); }
    function done(id, r) { var p = self.__teavmActiveProgram, f = p && p.instance.exports.teavm_file_open_complete; if (f) f(id | 0, r | 0); }
    function open(p, m) { var name = dec.decode(u8(p)), mode = dec.decode(u8(m)) || 'read', d = disk.get(name); return d ? good(d) : mode === 'read' ? fail('File not found: ' + name) : good(new Uint8Array(0)); }
    function write(p, b) { disk.set(dec.decode(u8(p)), u8(b).slice()); return good(new Uint8Array(0)); }
    return {
      loadFileSystem: function () { return null; }, saveFileSystem: function () {}, setActiveProgram: function (p) { self.__teavmActiveProgram = p; },
      errorResult: function (e) { return fail(String(e && e.message || e)); }, storeOperationBytes: function (b) { return store(u8(b)); },
      operationBytes: function (x) { return typeof x === 'number' ? get(x) : u8(x); }, operationByteLength: function (x) { return get(x).length | 0; }, operationByteAt: function (x, i) { return get(x)[i | 0] | 0; },
      releaseOperationBytes: function (x) { ops.delete(x | 0); }, open: open, openAsyncStart: function (id, p, m) { done(id, store(open(p, m))); },
      write: write, writeSync: function (p, b) { return store(write(p, b)); }, close: function (p, m, b) { return b != null ? write(p, b) : good(new Uint8Array(0)); }, closeSync: function (p, m, b) { return store(b != null ? write(p, b) : good(new Uint8Array(0))); },
      loadImageAsyncStart: function (id) { done(id, store(fail('not supported'))); }, loadFontAsyncStart: function (id) { done(id, store(fail('not supported'))); }
    };
  }
  // Null pointers, wrong indexes, wrong casts and too deep recursion are WebAssembly traps in TeaVM: name them as Java does and look up the source lines
  var TRAPS = [[/null (pointer|reference)|null value/i, 'java.lang.NullPointerException'], [/array.*out of bounds|array too large/i, 'java.lang.ArrayIndexOutOfBoundsException'], [/illegal cast/i, 'java.lang.ClassCastException'], [/call stack|recursion/i, 'java.lang.StackOverflowError'], [/divide by zero|remainder by zero/i, 'java.lang.ArithmeticException: / by zero'], [/memory|allocation/i, 'java.lang.OutOfMemoryError']];
  var finder;
  async function trap(e, app) {
    var msg = String(e && e.message || e), name = TRAPS.filter(function (t) { return t[0].test(msg); })[0], at = [], lines = [];
    String(e && e.stack || '').split('\n').forEach(function (l) { var m = /:wasm-function\[\d+\]:0x([0-9a-f]+)/.exec(l); if (m) at.push(parseInt(m[1], 16)); });
    if (at.length) try {
      finder = finder || (await rt.load(env.url(T + 'compiler.wasm-deobfuscator.wasm'), { stackDeobfuscator: { enabled: false } })).instance.exports.createForModule.value;
      var map = finder(app);
      lines = at.slice(0, 24).map(function (a) { var f, first; for (var back = 0; back <= 40; back++) { f = Array.from(map.deobfuscate([a - back]))[0]; first = first || f; if (!f || f.line > 0) break; } return f || first; }).filter(Boolean).map(function (f) { return '\tat ' + f.className + '.' + f.method + '(' + f.file + (f.line > 0 ? ':' + f.line : '') + ')'; });
    } catch (x) { lines = []; }
    return 'Exception in thread "main" ' + (name ? name[1] : msg) + '\n' + lines.join('\n') + (name && /ArrayIndex/.test(name[1]) ? '\n(When the program writes into an array, the line shown can be the one of a neighbouring statement.)' : '');
  }
  function user(text) { return text.split('\n').filter(function (l) { return !/^\s*at (org\.teavm\.|(?:[\w.]+\.)?Genesis__Run\.)/.test(l); }).slice(0, 24).join('\n'); }
  function errors() {
    return messages.filter(function (m) { return m.severity === 'error'; }).slice(0, 8).map(function (m) { return (m.file ? m.file + (m.line > 0 ? ':' + m.line : '') + ': ' : '') + 'error: ' + m.text; }).join('\n');
  }
  // the class that holds "static void main(String...": found by counting braces in the text without strings and comments
  function mainClass(bare) {
    var depth = 0, type = '', m, re = /[{}]|\b(?:class|interface|enum|record)\s+(\w+)|\bstatic\s+(?:final\s+)?void\s+main\s*\(\s*(?:final\s+)?String\b/g;
    while ((m = re.exec(bare))) { if (m[0] === '{') depth++; else if (m[0] === '}') depth--; else if (m[1]) { if (!depth) type = m[1]; } else if (depth === 1 && type) return type; }
    return '';
  }
  // TeaVM has no System.exit and tells JavaScript only the message of an exception, so a small class of our own starts the program
  function starter(pack, type) {
    return pack + 'public class Genesis__Run {\n' +
      '  static final class Exit extends Error { final int code; Exit(int c) { super("exit"); code = c; } }\n' +
      '  public static void exit(int code) { throw new Exit(code); }\n' +
      '  public static void main(String[] args) {\n' +
      '    try { ' + type + '.main(args); System.out.flush(); }\n' +
      '    catch (Exit e) { System.out.flush(); System.err.print("\\u0007" + e.code); }\n' +
      '    catch (Throwable t) { System.out.flush(); System.err.print("Exception in thread \\"main\\" "); t.printStackTrace(); System.err.print("\\u0007E"); }\n' +
      '    System.err.flush();\n  }\n}\n';
  }
  function pairs(s) { return s.replace(/(^|[^\uD800-\uDBFF])((?:[\uDC00-\uDFFF][\uD800-\uDBFF])+)(?![\uDC00-\uDFFF])/g, function (a, p, x) { var r = p; for (var i = 0; i < x.length; i += 2) r += x[i + 1] + x[i]; return r; }); }   // StringBuilder.reverse() of TeaVM turns emoji halves round
  return {
    load: async function () {
      env.shareWasm();
      rt = await import(env.url(T + 'compiler.wasm-runtime.js'));
      var all = await Promise.all([rt.load(env.url(T + 'compiler.wasm')), env.bytes(T + 'compile-classlib-teavm.bin'), env.bytes(T + 'runtime-classlib-teavm.bin')]);
      compiler = all[0].exports.createCompiler();
      compiler.setSdk(new Int8Array(all[1].buffer)); compiler.setTeaVMClasslib(new Int8Array(all[2].buffer));
      compiler.onDiagnostic(function (d) { function f(k) { try { var v = d[k]; return typeof v === 'string' || typeof v === 'number' ? v : v == null ? '' : String(v); } catch (e) { return ''; } } messages.push({ severity: f('severity'), file: f('fileName'), line: f('lineNumber'), text: f('message') }); });
      return 'Java (javac + TeaVM)';
    },
    run: async function (code, input, io) {
      var bare = code.replace(/\/\*[\s\S]*?\*\/|\/\/.*|"""[\s\S]*?"""|"(?:\\.|[^"\\\n])*"|'(?:\\.|[^'\\\n])+'/g, function (s) { return s.replace(/[^\n]/g, ' '); });
      var pub = /\bpublic\s+(?:(?:final|abstract|sealed|strictfp)\s+)*(?:class|interface|enum|record)\s+(\w+)/.exec(bare), pack = /^\s*package\s+[\w.]+\s*;/m.exec(bare), t0 = performance.now();
      var type = mainClass(bare), name = pub ? pub[1] : type || 'Main', m, re = /\bSystem\s*\.\s*exit(?=\s*\()/g, text = '', from = 0;
      if (type) { while ((m = re.exec(bare))) { text += code.slice(from, m.index) + 'Genesis__Run.exit'; from = m.index + m[0].length; } }
      text += code.slice(from);
      messages = []; compiler.clearSourceFiles(); compiler.clearOutputFiles();
      compiler.addSourceFile(name + '.java', text);
      if (type) compiler.addSourceFile('Genesis__Run.java', starter(pack ? pack[0].trim() + '\n' : '', type));
      if (!compiler.compile()) return io.bad(errors() || 'The program could not be compiled.');
      var main = (pack ? pack[0].replace(/^\s*package\s+|\s*;$/g, '') + '.' : '') + 'Genesis__Run';
      if (!type) { var mains = Array.from(compiler.detectMainClasses()); main = mains[0]; if (!main) return io.bad('error: no class with a method "public static void main(String[] args)" was found'); }
      messages = [];
      if (!compiler.generateWebAssembly({ outputName: 'app', mainClass: main, optimizationLevel: 'SIMPLE', debugInformation: true })) return io.bad(errors() || 'The class files could not be turned into WebAssembly.');
      var app = compiler.getWebAssemblyOutputFile('app.wasm'), bytes = enc.encode(input), at = 0, hold = '', holdErr = '', built = performance.now() - t0, code2 = '';
      function put() { var t = pairs(hold); hold = ''; io.out(t); }
      function putErr() { var t = holdErr, i = t.indexOf('\u0007'); holdErr = ''; if (i >= 0) { code2 = t.slice(i + 1); t = t.slice(0, i); } if (t) io.err(t); }
      var program = await rt.load(app, {
        stackDeobfuscator: { enabled: true, infoLocation: 'embedded', path: env.url(T + 'compiler.wasm-deobfuscator.wasm') },
        installImports: function (x) {
          x.teavmConsole = x.teavmConsole || {};
          x.teavmConsole.readStdin = function () { return at < bytes.length ? bytes[at++] : -1; };
          x.teavmConsole.putcharStdout = function (c) { c &= 65535; hold += String.fromCharCode(c); if (c === 10 || hold.length > 500 && (c < 0xD800 || c > 0xDFFF)) put(); };
          x.teavmConsole.putcharStderr = function (c) { holdErr += String.fromCharCode(c & 65535); if (c === 10) putErr(); };
          self.teavmFile = x.teavmFile = files();
        }
      });
      io.begin();
      var over = false, stopped = program.instance.exports.teavm_stopped, bad = null;
      try { program.exports.main([], function (e) { over = true; if (e) bad = e; }); while (!over && !(stopped && stopped())) await new Promise(function (r) { setTimeout(r, 0); }); }
      catch (e) { bad = e; }
      if (hold) put(); if (holdErr) putErr();
      var more = { buildMs: Math.round(built) };
      if (bad) return io.bad(user(await trap(bad, program.module)), more);
      if (code2 === 'E') return io.bad(user(io.errText()), more);
      if (code2 && code2 !== '0') return io.bad(io.errText() + 'The program ended with exit code ' + code2, more);
      return Object.assign(io.good(), more);
    }
  };
}

})();
