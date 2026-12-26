/*
 * runner.js for "dart" (Dart).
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
var ID = 'dart';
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
      ready.then(function (info) { say({ t: 'loaded', info: info }); }, function (x) { say({ t: 'loadfail', text: 'The runtime for Dart could not be loaded: ' + (x && x.message || x) }); });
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

// ------------------------------------------------------------------------------------------------ Dart
// Some libraries ask for a page although they only compute. This is an empty one for the worker; it can do nothing.
function fakePage() {
  function el(tag) { var e = { tagName: String(tag || '').toUpperCase(), style: {}, children: [], childNodes: [], classList: { add: function () {}, remove: function () {}, contains: function () { return false; } }, attributes: {}, nodeType: 1, innerHTML: '', textContent: '' };
    ['addEventListener', 'removeEventListener', 'setAttribute', 'removeAttribute', 'focus', 'blur', 'click', 'remove'].forEach(function (k) { e[k] = function () {}; });
    e.appendChild = e.insertBefore = e.removeChild = function (c) { return c; }; e.getAttribute = e.getContext = e.querySelector = e.closest = function () { return null; }; e.querySelectorAll = e.getElementsByTagName = function () { return []; }; e.getBoundingClientRect = function () { return { left: 0, top: 0, width: 0, height: 0 }; }; e.cloneNode = function () { return el(tag); }; return e; }
  var d = el('#document'); d.nodeType = 9; d.body = el('body'); d.head = el('head'); d.documentElement = el('html'); d.styleSheets = []; d.title = ''; d.hidden = false; d.visibilityState = 'visible'; d.readyState = 'complete'; d.cookie = ''; d.location = self.location; d.currentScript = null;
  d.createElement = el; d.createElementNS = function (n, t) { return el(t); }; d.createTextNode = function (t) { return { nodeType: 3, data: t, textContent: t }; }; d.createDocumentFragment = function () { return el('fragment'); }; d.getElementById = function () { return null; }; d.implementation = { createHTMLDocument: function () { return d; } };
  self.document = d; self.window = self;
}

// Finds the place in the original text for a place in generated JavaScript (source map version 3, one source or several)
function sourceMap(json) {
  var A = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/', D = {}, map = typeof json === 'string' ? JSON.parse(json) : json, lines = [];
  for (var i = 0; i < 64; i++) D[A[i]] = i;
  var src = 0, line = 0, col = 0;
  map.mappings.split(';').forEach(function (l) {
    var out = [], gen = 0;
    if (l) l.split(',').forEach(function (seg) {
      var v = [], shift = 0, n = 0;
      for (var c of seg) { var d = D[c]; n += (d & 31) << shift; if (d & 32) shift += 5; else { v.push(n & 1 ? -(n >> 1) : n >> 1); n = shift = 0; } }
      gen += v[0]; if (v.length > 3) { src += v[1]; line += v[2]; col += v[3]; out.push([gen, src, line, col]); }
    });
    lines.push(out);
  });
  // both counted from 1, like in a stack trace
  return function (l, c) {
    var segs = lines[l - 1] || [], best = null;
    for (var i = 0; i < segs.length; i++) { if (segs[i][0] > c - 1) break; best = segs[i]; }
    best = best || segs[0];
    return best ? { source: map.sources[best[1]], line: best[2] + 1, col: best[3] + 1 } : null;
  };
}
// Error of a program as text: message, the calls inside the program with their places, and the source line. place(line, col) -> {line, col} in the user's text
function explain(e, place, name, source) {
  if (!(e instanceof Error) && !(e && e.stack && e.message !== undefined)) return 'Uncaught ' + (typeof e === 'string' ? e : (self.util ? self.util.inspect(e) : String(e)));
  var stack = String(e.stack || ''), head = (e.name || 'Error') + ': ' + e.message, frames = [], first = null;
  stack.split('\n').forEach(function (l) {
    var m = /^\s*at (?:(.*?) \()?.*?main\.js:(\d+):(\d+)\)?/.exec(l); if (!m) return;
    var p = place(+m[2], +m[3]); if (!p) return;
    if (!first) first = p;
    if (frames.length < 6) frames.push('    at ' + (m[1] && !/^(eval|Object\.eval|main__|async main__)$/.test(m[1]) ? m[1].replace(/^Object\./, '') + ' (' + name + ':' + p.line + ':' + p.col + ')' : name + ':' + p.line + ':' + p.col));
  });
  if (e.name === 'RangeError' && /call stack/i.test(e.message)) { head += ' (a function calls itself without end)'; frames = frames.slice(0, 3); }
  var text = first ? String(source).split(/\r\n|\n|\r/)[first.line - 1] : '';
  return head + (text && text.trim() ? '\n' + String(first.line).padStart(4) + ' | ' + text.trim() : '') + (frames.length ? '\n' + frames.join('\n') : '');
}

// Dart = the compiler of the Dart project (DDC, made for DartPad); it makes JavaScript, which runs here in the same worker.
function language(env) {
  var IO = "// The parts of dart:io that a program with input and output as text needs; dart:io itself does not exist in browsers.\nimport 'dart:async';\nimport 'dart:convert';\nimport 'dart:js_interop';\n\n@JS('genesisDart.line')\nexternal JSString? _line();\n@JS('genesisDart.rest')\nexternal JSString _rest();\n@JS('genesisDart.byte')\nexternal JSNumber _byte();\n@JS('genesisDart.write')\nexternal void _write(JSString text, JSBoolean error);\n@JS('genesisDart.exit')\nexternal void _exit(JSNumber code);\n\nclass Stdin extends Stream<List<int>> {\n  bool echoMode = false, lineMode = true, echoNewlineMode = false;\n  bool get hasTerminal => false;\n  bool get supportsAnsiEscapes => false;\n  Encoding encoding = utf8;\n  String? readLineSync({Encoding encoding = utf8, bool retainNewlines = false}) {\n    final l = _line()?.toDart;\n    return l == null || !retainNewlines ? l : '$l\\n';\n  }\n  int readByteSync() => _byte().toDartInt;\n  @override\n  StreamSubscription<List<int>> listen(void Function(List<int>)? onData, {Function? onError, void Function()? onDone, bool? cancelOnError}) {\n    final all = utf8.encode(_rest().toDart);\n    return Stream<List<int>>.fromIterable(all.isEmpty ? const [] : [all]).listen(onData, onError: onError, onDone: onDone, cancelOnError: cancelOnError);\n  }\n}\n\nclass IOSink implements StringSink {\n  final bool _error;\n  Encoding encoding = utf8;\n  String lineTerminator = '\\n';\n  IOSink._(this._error);\n  void add(List<int> data) => write(utf8.decode(data, allowMalformed: true));\n  @override\n  void write(Object? o) => _write('$o'.toJS, _error.toJS);\n  @override\n  void writeln([Object? o = '']) => write('$o\\n');\n  @override\n  void writeAll(Iterable<Object?> all, [String separator = '']) => write(all.join(separator));\n  @override\n  void writeCharCode(int c) => write(String.fromCharCode(c));\n  Future<void> addStream(Stream<List<int>> s) => s.forEach(add);\n  Future<void> flush() async {}\n  Future<void> close() async {}\n  Future<void> get done async {}\n}\n\nclass Stdout extends IOSink {\n  Stdout._(super.error) : super._();\n  bool get hasTerminal => false;\n  bool get supportsAnsiEscapes => false;\n  int get terminalColumns => 80;\n  int get terminalLines => 25;\n  IOSink get nonBlocking => this;\n}\n\nfinal Stdin stdin = Stdin();\nfinal Stdout stdout = Stdout._(false);\nfinal Stdout stderr = Stdout._(true);\nint exitCode = 0;\nNever exit(int code) {\n  _exit(code.toJS);\n  throw 'exit';\n}\nvoid sleep(Duration d) {}\n\nclass Platform {\n  static const operatingSystem = 'web', operatingSystemVersion = 'web', pathSeparator = '/', localeName = 'en_US', lineTerminator = '\\n', version = '3.14', localHostname = 'localhost', executable = 'dart';\n  static const isLinux = false, isMacOS = false, isWindows = false, isAndroid = false, isIOS = false, isFuchsia = false, numberOfProcessors = 1;\n  static final Map<String, String> environment = {};\n  static final Uri script = Uri.parse('main.dart');\n}\n\nclass IOException implements Exception {}\n\nclass FileSystemException implements IOException {\n  final String message;\n  final String? path;\n  const FileSystemException([this.message = '', this.path = '']);\n  @override\n  String toString() => \"FileSystemException: $message, path = '$path'\";\n}\n\nclass StdinException implements IOException {\n  final String message;\n  const StdinException(this.message);\n  @override\n  String toString() => 'StdinException: $message';\n}\n\n// Files live only as long as the program runs; /dev/stdin is the input.\nclass File {\n  static final Map<String, List<int>> _all = {};\n  final String path;\n  File(this.path);\n  List<int> _get() => path == '/dev/stdin' ? utf8.encode(_rest().toDart) : _all[path] ?? (throw FileSystemException('There are no files here', path));\n  bool existsSync() => path == '/dev/stdin' || _all.containsKey(path);\n  Future<bool> exists() async => existsSync();\n  String readAsStringSync({Encoding encoding = utf8}) => utf8.decode(_get());\n  Future<String> readAsString({Encoding encoding = utf8}) async => readAsStringSync();\n  List<String> readAsLinesSync({Encoding encoding = utf8}) => const LineSplitter().convert(readAsStringSync());\n  Future<List<String>> readAsLines({Encoding encoding = utf8}) async => readAsLinesSync();\n  List<int> readAsBytesSync() => _get();\n  Future<List<int>> readAsBytes() async => _get();\n  Stream<List<int>> openRead() => Stream.fromIterable([_get()]);\n  void writeAsStringSync(String text, {FileMode mode = FileMode.write, Encoding encoding = utf8, bool flush = false}) {\n    _all[path] = [if (mode == FileMode.append || mode == FileMode.writeOnlyAppend) ...?_all[path], ...utf8.encode(text)];\n  }\n  Future<File> writeAsString(String text, {FileMode mode = FileMode.write, Encoding encoding = utf8, bool flush = false}) async {\n    writeAsStringSync(text, mode: mode);\n    return this;\n  }\n  void writeAsBytesSync(List<int> bytes) => _all[path] = [...bytes];\n  void deleteSync() => _all.remove(path) ?? (throw FileSystemException('Cannot delete file', path));\n  int lengthSync() => _get().length;\n}\n\nenum FileMode { read, write, append, writeOnly, writeOnlyAppend }\n";
  var D = 'dart/', rpc, ws, folder, box, run = 0;
  // messages between here and the compiler: JSON-RPC over a message channel
  function Rpc(port, answers) {
    var wait = {}, n = 0;
    port.onmessage = async function (e) {
      var m = JSON.parse(e.data.payload), body = m.params || m.result || {}; if (e.data.port) body.port = e.data.port; if (e.data.bytes) body.bytes = e.data.bytes;
      if (!m.method) { var w = wait[m.id]; delete wait[m.id]; if (w) { if (m.error) w[1](Object.assign(new Error(m.error.message), { data: m.error })); else w[0](body); } return; }
      var r, bad; try { r = answers[m.method] ? await answers[m.method](body) : {}; } catch (x) { bad = { code: -32000, message: String(x && x.message || x) }; }
      if (m.id !== undefined) port.postMessage({ payload: JSON.stringify(bad ? { jsonrpc: '2.0', id: m.id, error: bad } : { jsonrpc: '2.0', id: m.id, result: r || {} }) });
    };
    this.ask = function (method, params) {
      var p = params.port; delete params.port;
      return new Promise(function (ok, no) { wait[++n] = [ok, no]; var m = { payload: JSON.stringify({ jsonrpc: '2.0', id: n, method: method, params: params }) }; if (p) { m.port = p; port.postMessage(m, [p]); } else port.postMessage(m); });
    };
  }
  function gz(p, type) { return env.get(p).then(function (r) { return new Response(r.body.pipeThrough(new DecompressionStream('gzip')), { headers: { 'content-type': type } }); }); }
  async function connect() {
    var c = new MessageChannel(); box = { modules: [] };
    new Rpc(c.port1, { loadModule: function (m) { box.modules.push(m); return {}; }, run: function (m) { box.uri = m.libraryUri; return { status: 'running' }; }, hotRestart: function () { return { generation: 0 }; }, getHotRestartGeneration: function () { return { generation: 0 }; } });
    box.id = (await rpc.ask('workspace/connectSandbox', { workspaceId: ws, port: c.port2 })).sandboxId;
  }
  // the compiler lists errors by kind; here they are put in the order of the lines
  function order(t) {
    var parts = t.replace(/\n+$/, '').split(/\n(?=\S*?:\d+:\d+: (?:Error|Warning)|Error: )/); if (parts.length < 2) return t;
    return parts.map(function (x, i) { var m = /^main\.dart:(\d+):(\d+)/.exec(x); return [m ? +m[1] * 1000 + +m[2] : 1e9 + i, x]; }).sort(function (a, b) { return a[0] - b[0]; }).map(function (x) { return x[1]; }).join('\n');
  }
  async function compile(code) {
    await rpc.ask('workspace/writeFileFromText', { workspaceId: ws, uri: 'main.dart', text: code.replace(/^(\s*import\s+)(['"])dart:io\2/gm, "$1'io.dart'") });
    await connect(); await rpc.ask('workspace/sandbox/run', { workspaceId: ws, sandboxId: box.id, path: 'main.dart', mode: 'console' });
  }
  // timers and errors of the program are watched here: it has ended when main() is through and no timer is left
  var clock = { set: self.setTimeout.bind(self), clear: self.clearTimeout.bind(self), every: self.setInterval.bind(self), stop: self.clearInterval.bind(self) }, live = new Map(), state = {};
  function guard(f, args) { try { return f.apply(self, args); } catch (e) { fail(e); } }
  function fail(e) { if (state.over || state.exit !== undefined) return; if (e && e.genesisExit) return; state.over = { error: e }; }
  self.setTimeout = function (f, ms) { var args = [].slice.call(arguments, 2), id = clock.set(function () { live.delete(id); guard(f, args); }, ms); live.set(id, clock.clear); return id; };
  self.setInterval = function (f, ms) { var args = [].slice.call(arguments, 2), id = clock.every(function () { guard(f, args); }, ms); live.set(id, clock.stop); return id; };
  self.clearTimeout = self.clearInterval = function (id) { var c = live.get(id); if (c) { live.delete(id); c(id); } };
  self.scheduleImmediate = function (f) { queueMicrotask(function () { guard(f, []); }); };
  self.addEventListener('unhandledrejection', function (e) { e.preventDefault(); fail(e.reason); });
  async function start(first) {
    function define() { box.modules.forEach(function (m) { (0, eval)(m.code + '\n//# sourceURL=main.js'); }); }
    state = {};
    try {
      if (first) { define(); self.dartDevEmbedder.runMain(box.uri, {}); return; }
      self.$dartReloadModifiedModules = function (app, next) { define(); next(); };
      await self.dartDevEmbedder.hotRestart();
    } catch (e) { fail(e); }
    do { await new Promise(function (ok) { clock.set(ok, live.size ? 5 : 0); }); } while (live.size && !state.over && state.exit === undefined);
    live.forEach(function (stop, id) { stop(id); }); live.clear();
  }
  function problem(e, code) {
    if (e instanceof RangeError && /call stack/i.test(e.message)) e = { message: 'StackOverflowError: a function calls itself without end', stack: e.stack.split('\n').slice(0, 4).join('\n') };
    var map = self.dartDevEmbedder.debugger.getSourceMap('main'), find = map && sourceMap(map), src = code.split('\n'), frames = [];
    String(e && e.stack || '').split('\n').forEach(function (l) {
      var m = /^\s*at (?:(.*?) \()?main\.js:(\d+):(\d+)\)?$/.exec(l), p = m && find && find(+m[2], +m[3]); if (!p || !/main\.dart$/.test(p.source)) return;
      var name = (/\[as (\w+)\]$/.exec(m[1] || '') || [])[1] || (m[1] || '').replace(/^.*?defineLibrary\.main\./, '').replace(/^(Object|main)\./, '').replace(/\.new\b/g, '').replace(/^(async )?/, '').replace(/\$\d*$/, '');
      var t = '  at ' + (name && !/anonymous|^\W|^eval$/.test(name) ? name + ' (main.dart:' + p.line + ':' + p.col + ')' : 'main.dart:' + p.line + ':' + p.col) + '   ' + (src[p.line - 1] || '').trim();
      if (frames[frames.length - 1] !== t && frames.length < 8) frames.push(t);
    });
    var text = String(e && e.message !== undefined ? e.message : e); if (text === 'Unexpected null value.') text = 'Null check operator used on a null value'; if (text === 'Unsupported operation: Infinity' || text === 'Unsupported operation: NaN') text += ' (division of whole numbers by zero)';
    return 'Unhandled exception: ' + text + (frames.length ? '\n' + frames.join('\n') : '');
  }
  return {
    load: async function () {
      env.shareWasm();
      var next = self.fetch, wasm = env.url(D + 'worker.wasm');
      self.fetch = function (u, o) { var url = new URL(typeof u === 'string' ? u : u.url || u.href, self.location.href).href; return /\/sdk\.tar$/.test(url) ? gz(D + 'sdk.tar.gz', 'application/octet-stream') : next(u, o); };
      var tool = await import(env.url(D + 'worker.mjs')), r = env.kept(wasm) ? next(wasm) : gz(D + 'worker.wasm.gz', 'application/wasm').then(function (r) { Object.defineProperty(r, 'url', { value: wasm }); return r; });
      var app = await (await tool.compileStreaming(r)).instantiate({}), session = await new Promise(function (ok, no) { self._workerOptions = { assetBaseUrl: env.url(D), resolve: ok, reject: no }; app.invokeMain(); });
      var c = new MessageChannel(); session(c.port1); rpc = new Rpc(c.port2, {});
      var w = await rpc.ask('createWorkspace', {}); ws = w.workspaceId; folder = w.workspaceFolder;
      await rpc.ask('workspace/writeFileFromText', { workspaceId: ws, uri: 'pubspec.yaml', text: 'name: app\nenvironment:\n  sdk: ^3.0.0\n' });
      await rpc.ask('workspace/writeFileFromText', { workspaceId: ws, uri: 'io.dart', text: IO });
      await rpc.ask('workspace/pub', { workspaceId: ws, uri: '.', command: 'get', args: [] });
      // the library of Dart as JavaScript
      fakePage(); document.currentScript = { src: env.url(D + 'ddc_module_loader.js') };
      var out = console.log; console.log = function (t) { if (!/^(Starting application|Hot restarting)/.test(t)) out.apply(console, arguments); };
      importScripts(env.url(D + 'ddc_module_loader.js'));
      (0, eval)(await (await gz(D + 'dart_sdk.js.gz', 'text/javascript')).text());
      await compile('void main() {}'); await start(true);
      return 'Dart 3.14';
    },
    run: async function (code, input, io) {
      code = code.replace(/\r\n?/g, '\n');
      try { await compile(code); } catch (e) { if (!e.data) throw e; return io.bad(order(e.data.message.split(folder).join(''))); }
      var at = 0, over = function () { return state.exit !== undefined; };
      self.genesisDart = {
        line: function () { if (at >= input.length) return null; var e = input.indexOf('\n', at); if (e < 0) e = input.length; var l = input.slice(at, e); at = e + 1; return l.replace(/\r$/, ''); },
        rest: function () { var r = input.slice(at); at = input.length + 1; return r; },
        byte: function () { var c = input.codePointAt(at); if (at >= input.length) return -1; if (c < 128) { at++; return c; } var b = self.genesisDart.b || (self.genesisDart.b = Array.from(new TextEncoder().encode(String.fromCodePoint(c)))), r = b.shift(); if (!b.length) { self.genesisDart.b = null; at += c > 65535 ? 2 : 1; } return r; },
        write: function (t, e) { if (over()) return; if (e) io.err(t); else io.out(t); },
        exit: function (n) { state.exit = n; throw { genesisExit: true, message: 'exit' }; }
      };
      self.dartPrint = function (t) { if (!over()) io.out(t + '\n'); };
      io.begin(); await start();
      if (io.flooded) throw new Error('too much output');
      if (state.exit) return io.bad(io.errText() || 'The program ended with exit code ' + state.exit);
      return state.over ? io.bad((io.errText() ? io.errText().replace(/\n*$/, '\n') : '') + problem(state.over.error, code)) : io.good();
    }
  };
}

})();
