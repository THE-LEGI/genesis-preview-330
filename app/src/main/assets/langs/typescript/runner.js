/*
 * runner.js for "typescript" (TypeScript).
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
var ID = 'typescript';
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
      ready.then(function (info) { say({ t: 'loaded', info: info }); }, function (x) { say({ t: 'loadfail', text: 'The runtime for TypeScript could not be loaded: ' + (x && x.message || x) }); });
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

// ------------------------------------------------------------------------------------------------ TypeScript
// A small Node-like surrounding for programs that run as JavaScript inside the worker: console, process, require('fs' | 'readline' | 'util' | 'assert' | 'events' | 'os' | 'path' | 'perf_hooks' | 'timers/promises'), timers.
// nodeLike(inspectLib) -> { start(io, input, fileName), names, values, wait(), exitCode, stopped, extra } ; one object per program run
function nodeLike(util) {
  var io, input, active = 0, timers = new Map(), nextTimer = 1, failed = null, wake = null, over = false, files = {}, exitHooks = [];
  var N = { exitCode: 0, extra: {} };
  function Exit(code) { this.exit = code | 0; this.message = 'process.exit(' + code + ')'; }
  function fail(e) { if (e instanceof Exit) { over = true; } else if (!failed) failed = { error: e }; if (wake) wake(); }
  function tick(f) { active++; realSetTimeout(function () { active--; if (over || failed) { if (wake) wake(); return; } try { f(); } catch (e) { fail(e); } if (wake) wake(); }, 0); }
  function fmt(args) { return util.formatWithOptions.apply(util, [{ colors: false, depth: 2 }].concat([].slice.call(args))); }

  // --- events
  function EventEmitter() { this._ev = {}; }
  EventEmitter.prototype = {
    constructor: EventEmitter,
    on: function (n, f) { (this._ev || (this._ev = {}))[n] = (this._ev[n] || []).concat(f); if (this._onlisten) this._onlisten(n); return this; },
    once: function (n, f) { var me = this; function g() { me.off(n, g); return f.apply(me, arguments); } g.listener = f; return this.on(n, g); },
    off: function (n, f) { var l = this._ev && this._ev[n]; if (l) this._ev[n] = l.filter(function (x) { return x !== f && x.listener !== f; }); return this; },
    emit: function (n) { var l = this._ev && this._ev[n], a = [].slice.call(arguments, 1); if (!l || !l.length) { if (n === 'error') throw a[0]; return false; } for (var i = 0; i < l.length; i++) l[i].apply(this, a); return true; },
    listenerCount: function (n) { return ((this._ev || {})[n] || []).length; },
    listeners: function (n) { return ((this._ev || {})[n] || []).slice(); },
    removeAllListeners: function (n) { if (n === undefined) this._ev = {}; else if (this._ev) delete this._ev[n]; return this; },
    setMaxListeners: function () { return this; }
  };
  EventEmitter.prototype.addListener = EventEmitter.prototype.on; EventEmitter.prototype.removeListener = EventEmitter.prototype.off; EventEmitter.EventEmitter = EventEmitter;
  Object.getOwnPropertyNames(EventEmitter.prototype).forEach(function (k) { Object.defineProperty(EventEmitter.prototype, k, { enumerable: false }); });

  // --- bytes
  function Buffer() { throw new TypeError('Use Buffer.from() or Buffer.alloc()'); }
  var Buf = class Buffer extends Uint8Array {
    toString(enc) {
      if (enc === 'hex') return Array.from(this, function (b) { return (b < 16 ? '0' : '') + b.toString(16); }).join('');
      if (enc === 'base64') { var s = ''; for (var i = 0; i < this.length; i++) s += String.fromCharCode(this[i]); return btoa(s); }
      if (enc === 'latin1' || enc === 'binary') return Array.from(this, function (b) { return String.fromCharCode(b); }).join('');
      return new TextDecoder('utf-8', { ignoreBOM: true }).decode(this);
    }
    toJSON() { return { type: 'Buffer', data: Array.from(this) }; }
    equals(o) { return this.length === o.length && this.every(function (b, i) { return b === o[i]; }); }
    static from(v, enc) {
      if (typeof v === 'string') {
        if (enc === 'hex') return Buf.from((v.match(/../g) || []).map(function (h) { return parseInt(h, 16); }));
        if (enc === 'base64') return Buf.from(Array.from(atob(v), function (c) { return c.charCodeAt(0); }));
        if (enc === 'latin1' || enc === 'binary') return Buf.from(Array.from(v, function (c) { return c.charCodeAt(0) & 255; }));
        v = new TextEncoder().encode(v);
      }
      var b = new Buf(v.byteLength !== undefined && v.length === undefined ? new Uint8Array(v) : v.length); if (v.length !== undefined) b.set(v); else b.set(new Uint8Array(v)); return b;
    }
    static alloc(n, f) { var b = new Buf(n); if (f) b.fill(typeof f === 'string' ? f.charCodeAt(0) : f); return b; }
    static concat(l) { var n = 0; l.forEach(function (x) { n += x.length; }); var b = new Buf(n); n = 0; l.forEach(function (x) { b.set(x, n); n += x.length; }); return b; }
    static byteLength(s) { return new TextEncoder().encode(s).length; }
    static isBuffer(b) { return b instanceof Buf; }
  };

  // --- standard input
  var stdin = new EventEmitter(); stdin.fd = 0; stdin.isTTY = false; stdin.readable = true;
  var enc = null, flowing = false, used = false;
  function chunk() { return enc ? input : Buf.from(input); }
  stdin.setEncoding = function (e) { enc = e || 'utf8'; return stdin; };
  stdin.resume = stdin.pause = stdin.ref = stdin.unref = function () { return stdin; };
  stdin.setRawMode = function () { return stdin; };
  stdin.read = function () { if (used) return null; used = true; return input === '' ? null : chunk(); };
  stdin.pipe = function (to) { stdin.on('data', function (d) { to.write(d); }); return to; };
  stdin._onlisten = function (n) {
    if (flowing || !/^(data|end|readable|close)$/.test(n)) return;
    flowing = true;
    tick(function () { if (stdin.listenerCount('readable')) { stdin.emit('readable'); if (!used) used = true; stdin.emit('readable'); } else if (!used) { used = true; if (input !== '') stdin.emit('data', chunk()); } tick(function () { stdin.emit('end'); stdin.emit('close'); }); });
  };
  stdin[Symbol.asyncIterator] = async function* () { if (!used && input !== '') { used = true; yield chunk(); } };

  function linesOf(t) { var l = t.split(/\r\n|\n|\r/); if (l[l.length - 1] === '') l.pop(); return l; }
  function out(t) { io.out(typeof t === 'string' ? t : t instanceof Uint8Array ? Buf.prototype.toString.call(t) : String(t)); return true; }

  // --- readline: all interfaces of one program share the not yet read lines
  var rest = null;
  function pending() { if (!rest) rest = linesOf(used ? '' : input); used = true; return rest; }
  function createInterface(o) {
    var rl = new EventEmitter(), closed = false, busy = false, asked = [], prompt = '> ', output = o && o.output;
    if (o && o.prompt !== undefined) prompt = o.prompt;
    function pump() {
      if (busy || closed) return; busy = true;
      tick(function step() {
        busy = false; if (closed) return;
        var l = pending();
        if (asked.length) { if (l.length) { asked.shift()(l.shift()); if (asked.length || rl.listenerCount('line')) pump(); } else { rl.close(); } return; }
        if (!rl.listenerCount('line') && !rl.listenerCount('close')) return;
        while (l.length && !closed && !asked.length && rl.listenerCount('line')) rl.emit('line', l.shift());
        if (asked.length) pump(); else if (!closed && !l.length) rl.close();
      });
    }
    rl._onlisten = function (n) { if (n === 'line' || n === 'close') pump(); };
    rl.close = function () { if (closed) return; closed = true; rl.closed = true; rl.emit('close'); };
    rl.question = function (q, opt, f) { if (typeof opt === 'function') f = opt; if (output && output.write) output.write(q); asked.push(f || function () {}); pump(); };
    rl.setPrompt = function (p) { prompt = p; }; rl.getPrompt = function () { return prompt; }; rl.prompt = function () { if (output && output.write) output.write(prompt); };
    rl.write = rl.pause = rl.resume = function () { return rl; }; rl.terminal = false; rl.line = '';
    rl[Symbol.asyncIterator] = async function* () { var l = pending(); while (l.length) yield l.shift(); if (!closed) rl.close(); };
    return rl;
  }
  var readline = { createInterface: createInterface, clearLine: function () { return true; }, cursorTo: function () { return true; }, moveCursor: function () { return true; }, emitKeypressEvents: function () {} };
  readline.promises = { createInterface: function (o) { var rl = createInterface(o), q = rl.question; rl.question = function (t) { return new Promise(function (r) { q(t, r); }); }; return rl; } };

  // --- files: standard input, standard output, and files that only live while the program runs
  function encOf(o) { return typeof o === 'string' ? o : o && o.encoding; }
  function noent(p, call) { var e = new Error("ENOENT: no such file or directory, " + call + " '" + p + "'. This box has no files; read the input with fs.readFileSync(0, 'utf8')."); e.code = 'ENOENT'; e.path = p; return e; }
  var fs = {
    readFileSync: function (p, o) {
      var e = encOf(o), b;
      if (p === 0 || p === '/dev/stdin' || p === 'CONIN$' || p === '/proc/self/fd/0') { b = used ? (rest && rest.length ? rest.splice(0).join('\n') + '\n' : '') : input; used = true; return e ? b : Buf.from(b); }
      if (!Object.prototype.hasOwnProperty.call(files, p)) throw noent(p, 'open');
      return e ? files[p].toString(e) : files[p];
    },
    writeFileSync: function (p, d, o) { if (p === 1 || p === '/dev/stdout') { out(d); return; } if (p === 2 || p === '/dev/stderr') { io.err(String(d)); return; } files[p] = Buf.from(typeof d === 'string' || d instanceof Uint8Array ? d : String(d), encOf(o)); },
    appendFileSync: function (p, d) { if (p === 1 || p === '/dev/stdout') { out(d); return; } files[p] = Buf.concat([files[p] || Buf.alloc(0), Buf.from(d)]); },
    writeSync: function (fd, d) { if (fd === 1) out(d); else io.err(String(d)); return d.length; },
    existsSync: function (p) { return p === '/dev/stdin' || Object.prototype.hasOwnProperty.call(files, p); },
    unlinkSync: function (p) { if (!files[p]) throw noent(p, 'unlink'); delete files[p]; },
    mkdirSync: function () {}, readdirSync: function () { return Object.keys(files); }, createReadStream: function () { return stdin; }
  };
  fs.promises = {}; ['readFile', 'writeFile', 'appendFile'].forEach(function (n) {
    fs.promises[n] = async function () { var a = [].slice.call(arguments); if (n === 'readFile' && a[0] === '/dev/stdin') a[0] = 0; return fs[n + 'Sync'].apply(null, a); };
    fs[n] = function () { var a = [].slice.call(arguments), f = a.pop(); tick(function () { var r; try { r = fs[n + 'Sync'].apply(null, a); } catch (e) { return f(e); } f(null, r); }); };
  });

  // --- timers (counted, so that the end of the program is known)
  var realSetTimeout = self.setTimeout.bind(self), realClear = self.clearTimeout.bind(self);
  function Timeout(id) { this._id = id; }
  Timeout.prototype = { ref: function () { return this; }, unref: function () { return this; }, hasRef: function () { return true; }, [Symbol.toPrimitive]: function () { return this._id; } };
  function setT(repeat) {
    return function (f, ms) {
      if (typeof f !== 'function') throw new TypeError('The "callback" argument must be of type function. Received ' + util.inspect(f));
      var id = nextTimer++, args = [].slice.call(arguments, 2);
      function go() {
        if (!timers.has(id)) return;
        if (over || failed) { timers.delete(id); if (wake) wake(); return; }
        if (repeat) timers.set(id, realSetTimeout(go, Math.max(1, +ms || 0))); else timers.delete(id);
        try { f.apply(null, args); } catch (e) { fail(e); }
        if (wake) wake();
      }
      timers.set(id, realSetTimeout(go, Math.max(0, +ms || 0)));
      return new Timeout(id);
    };
  }
  function clearT(t) { var id = +t; if (timers.has(id)) { realClear(timers.get(id)); timers.delete(id); if (wake) realSetTimeout(function () { if (wake) wake(); }, 0); } }
  var setTimeout_ = setT(false), setInterval_ = setT(true), setImmediate_ = function (f) { return setTimeout_.apply(null, [f, 0].concat([].slice.call(arguments, 1))); };
  function sleep(ms, v) { return new Promise(function (r) { setTimeout_(function () { r(v); }, ms); }); }

  // --- console
  var indent = '', times = {}, counts = {};
  function line(t) { return (indent ? t.replace(/^/gm, indent) : t) + '\n'; }
  function print() { io.out(line(fmt(arguments))); }
  function warn() { io.err(line(fmt(arguments))); }
  function wide(s) { var n = 0; for (var c of s) n += /[\u1100-\u115f\u2e80-\ua4cf\uac00-\ud7a3\uf900-\ufaff\ufe30-\ufe6f\uff00-\uff60\uffe0-\uffe6]|\p{Extended_Pictographic}/u.test(c) ? 2 : 1; return n; }
  function table(data) {
    if (data === null || typeof data !== 'object') return print(data);
    var rows = data instanceof Map ? [...data.entries()].map(function (e, i) { return [i, { Key: e[0], Values: e[1] }]; }) : Object.keys(data).map(function (k) { return [k, data[k]]; }), cols = [], plain = false;
    rows.forEach(function (r) { if (r[1] !== null && typeof r[1] === 'object') Object.keys(r[1]).forEach(function (k) { if (cols.indexOf(k) < 0) cols.push(k); }); else plain = true; });
    var head = ['(index)'].concat(cols, plain ? ['Values'] : []);
    var body = rows.map(function (r) { var o = r[1] !== null && typeof r[1] === 'object'; return [String(r[0])].concat(cols.map(function (c) { return o && c in r[1] ? util.inspect(r[1][c], { depth: 0 }) : ''; }), plain ? [o ? '' : util.inspect(r[1])] : []); });
    var w = head.map(function (h, i) { return Math.max.apply(null, [wide(h)].concat(body.map(function (b) { return wide(b[i]); }))) + 2; });
    function row(c) { return '│' + c.map(function (t, i) { return ' ' + t + ' '.repeat(w[i] - 1 - wide(t)); }).join('│') + '│'; }
    function rule(a, b, c) { return a + w.map(function (n) { return '─'.repeat(n); }).join(b) + c; }
    print([rule('┌', '┬', '┐'), row(head), rule('├', '┼', '┤')].concat(body.map(row), rule('└', '┴', '┘')).join('\n'));
  }
  var console_ = {
    log: print, info: print, debug: print, error: warn, warn: warn, trace: warn, table: table,
    dir: function (o, p) { io.out(line(util.inspect(o, p))); },
    group: function () { if (arguments.length) print.apply(null, arguments); indent += '  '; }, groupEnd: function () { indent = indent.slice(2); },
    assert: function (c) { if (!c) { var a = [].slice.call(arguments, 1); warn.apply(null, a.length ? ['Assertion failed: ' + (typeof a[0] === 'string' ? a.shift() : '')].concat(a) : ['Assertion failed']); } },
    time: function (l) { times[l || 'default'] = performance.now(); }, timeEnd: function (l) { l = l || 'default'; print(l + ': ' + (performance.now() - (times[l] || 0)).toFixed(3) + 'ms'); delete times[l]; },
    timeLog: function (l) { l = l || 'default'; print(l + ': ' + (performance.now() - (times[l] || 0)).toFixed(3) + 'ms'); },
    count: function (l) { l = l || 'default'; counts[l] = (counts[l] || 0) + 1; print(l + ': ' + counts[l]); }, countReset: function (l) { delete counts[l || 'default']; }, clear: function () {}
  };
  console_.groupCollapsed = console_.group;

  // --- process
  var began = performance.now(), process_ = new EventEmitter();
  Object.assign(process_, {
    argv: ['node', '/app/main'], argv0: 'node', execArgv: [], env: {}, platform: 'linux', arch: 'wasm', pid: 1, version: 'v24.0.0', versions: { node: '24.0.0' }, stdin: stdin,
    stdout: Object.assign(new EventEmitter(), { fd: 1, isTTY: false, columns: 80, writable: true, write: function (t, e, f) { out(t); f = typeof e === 'function' ? e : f; if (typeof f === 'function') tick(f); return true; }, end: function (t) { if (t !== undefined) out(t); } }),
    stderr: Object.assign(new EventEmitter(), { fd: 2, isTTY: false, writable: true, write: function (t) { io.err(String(t)); return true; }, end: function () {} }),
    exit: function (c) { N.exitCode = c === undefined ? +process_.exitCode || 0 : +c || 0; over = true; throw new Exit(N.exitCode); },
    cwd: function () { return '/app'; }, uptime: function () { return (performance.now() - began) / 1000; }, umask: function () { return 18; },
    hrtime: Object.assign(function (p) { var t = performance.now() - began, s = Math.floor(t / 1000), n = Math.round((t % 1000) * 1e6); if (p) { s -= p[0]; n -= p[1]; if (n < 0) { s--; n += 1e9; } } return [s, n]; }, { bigint: function () { return BigInt(Math.round((performance.now() - began) * 1e6)); } }),
    memoryUsage: function () { return { rss: 5e7, heapTotal: 2e7, heapUsed: 1e7, external: 0, arrayBuffers: 0 }; },
    nextTick: function (f) { var a = [].slice.call(arguments, 1); queueMicrotask(function () { try { f.apply(null, a); } catch (e) { fail(e); } }); },
    emitWarning: function (w) { io.err('Warning: ' + (w && w.message || w) + '\n'); }
  });

  // --- assert
  function AssertionError(m, a, b, op) { var e = new Error(m); e.name = 'AssertionError'; e.code = 'ERR_ASSERTION'; e.actual = a; e.expected = b; e.operator = op; return e; }
  function same(a, b, loose) {
    if (Object.is(a, b) || loose && a == b) return true;
    if (a === null || b === null || typeof a !== 'object' || typeof b !== 'object' || Object.getPrototypeOf(a) !== Object.getPrototypeOf(b)) return false;
    if (a instanceof Date) return +a === +b;
    if (a instanceof RegExp || a instanceof Error) return String(a) === String(b);
    if (a instanceof Map) return a.size === b.size && [...a].every(function (e) { return b.has(e[0]) && same(e[1], b.get(e[0]), loose); });
    if (a instanceof Set) return a.size === b.size && [...a].every(function (e) { return b.has(e) || [...b].some(function (f) { return same(e, f, loose); }); });
    var k = Object.keys(a); return k.length === Object.keys(b).length && k.every(function (x) { return Object.prototype.hasOwnProperty.call(b, x) && same(a[x], b[x], loose); });
  }
  function assert(v, m) { if (!v) throw m instanceof Error ? m : AssertionError(m || 'The expression evaluated to a falsy value', v, true, '=='); }
  function check(test, text) { return function (a, b, m) { if (!test(a, b)) throw m instanceof Error ? m : AssertionError(m || text + '\n\n' + util.inspect(a) + ' !== ' + util.inspect(b) + '\n', a, b, text); }; }
  Object.assign(assert, {
    ok: assert, AssertionError: AssertionError, fail: function (m) { throw m instanceof Error ? m : AssertionError(m || 'Failed'); },
    equal: check(function (a, b) { return a == b; }, 'Expected values to be loosely equal:'), notEqual: check(function (a, b) { return a != b; }, 'Expected "actual" to be loosely unequal to:'),
    strictEqual: check(Object.is, 'Expected values to be strictly equal:'), notStrictEqual: check(function (a, b) { return !Object.is(a, b); }, 'Expected "actual" to be strictly unequal to:'),
    deepEqual: check(function (a, b) { return same(a, b, true); }, 'Expected values to be loosely deep-equal:'), deepStrictEqual: check(same, 'Expected values to be strictly deep-equal:'), notDeepStrictEqual: check(function (a, b) { return !same(a, b); }, 'Expected "actual" not to be strictly deep-equal to:'),
    match: function (s, r, m) { if (!r.test(s)) throw AssertionError(m || 'The input did not match the regular expression ' + r + '. Input:\n\n' + util.inspect(s) + '\n'); },
    throws: function (f, want, m) { try { f(); } catch (e) { if (want instanceof RegExp && !want.test(String(e)) || typeof want === 'function' && want.prototype && !(e instanceof want)) throw e; return; } throw AssertionError(typeof m === 'string' ? m : 'Missing expected exception.'); },
    doesNotThrow: function (f) { f(); }, rejects: async function (p) { try { await (typeof p === 'function' ? p() : p); } catch (e) { return; } throw AssertionError('Missing expected rejection.'); }
  });
  assert.strict = assert;

  // --- the remaining small modules
  var path = {
    sep: '/', basename: function (p, x) { var b = p.replace(/\/+$/, '').split('/').pop(); return x && b.endsWith(x) ? b.slice(0, -x.length) : b; }, extname: function (p) { var m = /[^/.][^/]*(\.[^/.]*)$/.exec(p); return m ? m[1] : ''; },
    dirname: function (p) { var i = p.lastIndexOf('/'); return i > 0 ? p.slice(0, i) : i === 0 ? '/' : '.'; },
    normalize: function (p) { var o = []; p.split('/').forEach(function (s) { if (s === '..' && o.length && o[o.length - 1] !== '..') o.pop(); else if (s && s !== '.') o.push(s); }); return (p[0] === '/' ? '/' : '') + o.join('/') || '.'; },
    join: function () { return path.normalize([].filter.call(arguments, Boolean).join('/')); }, resolve: function () { return path.normalize([].reduce.call(arguments, function (a, b) { return b[0] === '/' ? b : a + '/' + b; }, '/app')); }
  };
  var utilMod = Object.assign({}, util, {
    promisify: function (f) { return function () { var a = [].slice.call(arguments), me = this; return new Promise(function (y, n) { f.apply(me, a.concat(function (e, v) { if (e) n(e); else y(v); })); }); }; },
    isDeepStrictEqual: function (a, b) { return same(a, b); }, inherits: function (c, s) { Object.setPrototypeOf(c.prototype, s.prototype); }, types: { isPromise: function (p) { return p instanceof Promise; } }, TextEncoder: TextEncoder, TextDecoder: TextDecoder, deprecate: function (f) { return f; }
  });
  var modules = {
    fs: fs, 'fs/promises': fs.promises, readline: readline, 'readline/promises': readline.promises, util: utilMod, assert: assert, 'assert/strict': assert, events: EventEmitter, path: path, process: process_, buffer: { Buffer: Buf },
    os: { EOL: '\n', platform: function () { return 'linux'; }, cpus: function () { return [{}]; }, tmpdir: function () { return '/tmp'; } }, perf_hooks: { performance: performance }, timers: { setTimeout: setTimeout_, setInterval: setInterval_, setImmediate: setImmediate_, clearTimeout: clearT, clearInterval: clearT }, 'timers/promises': { setTimeout: sleep, setImmediate: function (v) { return sleep(0, v); } },
    crypto: { randomUUID: function () { return crypto.randomUUID(); }, randomInt: function (a, b) { if (b === undefined) { b = a; a = 0; } return a + Math.floor(Math.random() * (b - a)); }, randomBytes: function (n) { return Buf.from(crypto.getRandomValues(new Uint8Array(n))); }, webcrypto: crypto }
  };
  function require_(name) {
    var n = String(name).replace(/^node:/, '');
    if (Object.prototype.hasOwnProperty.call(modules, n)) return modules[n];
    if (Object.prototype.hasOwnProperty.call(N.extra, name)) return N.extra[name];
    var e = new Error("Cannot find module '" + name + "'. Only these exist here: " + Object.keys(N.extra).concat('fs, readline, readline/promises, util, assert, events, path, os, crypto, perf_hooks, timers/promises').join(', ') + '.'); e.code = 'MODULE_NOT_FOUND'; throw e;
  }
  var module_ = { exports: {} }; require_.main = module_;
  // names that a program sees; the last ones are hidden because they belong to the worker around it
  var seen = { require: require_, module: module_, exports: module_.exports, process: process_, console: console_, Buffer: Buf, setTimeout: setTimeout_, setInterval: setInterval_, setImmediate: setImmediate_, clearTimeout: clearT, clearInterval: clearT, clearImmediate: clearT, __filename: '/app/main', __dirname: '/app', global: globalThis,
    prompt: function (q) { var l = pending(); return l.length ? l.shift() : null; }, alert: print, postMessage: undefined, importScripts: undefined, close: undefined, onmessage: undefined };
  N.names = Object.keys(seen); N.values = N.names.map(function (k) { return seen[k]; });
  N.start = function (io_, input_) { io = io_; input = input_; };
  N.modules = modules;
  // waits until the program has nothing left to do, like Node: main is the promise of the program itself
  N.wait = async function (main) {
    var done = false;
    main.then(function () { done = true; if (wake) wake(); }, function (e) { done = true; fail(e); });
    function lost(e) { e.preventDefault(); fail(e.reason); }
    self.addEventListener('unhandledrejection', lost);
    try {
      for (;;) {
        for (var i = 0; i < 3; i++) await new Promise(function (r) { realSetTimeout(r, 0); });
        if (over || failed || !active && !timers.size) break;
        await new Promise(function (r) { wake = r; if (over || failed || !active && !timers.size) r(); }); wake = null;
      }
    } finally { self.removeEventListener('unhandledrejection', lost); timers.forEach(function (t) { realClear(t); }); timers.clear(); }
    if (!failed && !over) { try { process_.emit('beforeExit', 0); process_.emit('exit', +process_.exitCode || 0); } catch (e) { fail(e); } }
    if (!over && process_.exitCode) N.exitCode = +process_.exitCode || 0;
    over = true;
    if (failed) throw failed.error;
    return done;
  };
  N.isExit = function (e) { return e instanceof Exit; };
  return N;
}
// Takes back what a program changed in the shared world (added globals, changed prototypes)
function worldGuard() {
  var watch = [self, Object, Array, String, Number, Function, Promise, Map, Set, Date, RegExp, Math, JSON, Error, Symbol, Reflect, BigInt, Boolean, Uint8Array], list = [];
  watch.forEach(function (o) { list.push(o); if (typeof o === 'function' && o.prototype) list.push(o.prototype); });
  var before = list.map(function (o) { var m = new Map(); Reflect.ownKeys(o).forEach(function (k) { m.set(k, Object.getOwnPropertyDescriptor(o, k)); }); return m; });
  return function () {
    list.forEach(function (o, i) {
      Reflect.ownKeys(o).forEach(function (k) { if (!before[i].has(k)) { try { delete o[k]; } catch (e) { /* stays */ } } });
      before[i].forEach(function (d, k) { var n = Object.getOwnPropertyDescriptor(o, k); if (!n || 'value' in d && (n.value !== d.value) && !(o === self && !d.writable)) { try { Object.defineProperty(o, k, d); } catch (e) { /* fixed */ } } });
    });
  };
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

// TypeScript = the TypeScript 6 compiler itself: checks the types, writes JavaScript, which runs here in a small Node-like surrounding.
function language(env) {
  var ts, util, texts = {}, trees = {}, last = null, restore, options, LIB = 'lib/', DTS = "interface Console { log(...a: any[]): void; info(...a: any[]): void; debug(...a: any[]): void; error(...a: any[]): void; warn(...a: any[]): void; trace(...a: any[]): void; table(d: any, c?: string[]): void; dir(o: any, p?: any): void; group(...a: any[]): void; groupCollapsed(...a: any[]): void; groupEnd(): void; assert(c?: any, ...a: any[]): void; time(l?: string): void; timeEnd(l?: string): void; timeLog(l?: string, ...a: any[]): void; count(l?: string): void; countReset(l?: string): void; clear(): void }\ndeclare var console: Console;\ninterface TextEncoder { encode(s?: string): Uint8Array<ArrayBuffer> } declare var TextEncoder: { new(): TextEncoder };\ninterface TextDecoder { decode(b?: ArrayBufferView | ArrayBuffer, o?: any): string } declare var TextDecoder: { new(l?: string, o?: any): TextDecoder };\ndeclare var performance: { now(): number; mark(n: string): any; measure(n: string, a?: string, b?: string): any; timeOrigin: number };\ndeclare var crypto: { randomUUID(): string; getRandomValues<T extends ArrayBufferView>(a: T): T; subtle: any };\ndeclare function structuredClone<T>(v: T): T; declare function queueMicrotask(f: () => void): void; declare function atob(s: string): string; declare function btoa(s: string): string;\ndeclare function prompt(q?: string): string | null; declare function alert(m?: any): void;\ndeclare class URL { constructor(u: string, b?: string); href: string; host: string; hostname: string; pathname: string; search: string; hash: string; protocol: string; searchParams: URLSearchParams; toString(): string }\ndeclare class URLSearchParams { constructor(i?: any); get(n: string): string | null; getAll(n: string): string[]; set(n: string, v: string): void; append(n: string, v: string): void; has(n: string): boolean; delete(n: string): void; toString(): string; forEach(f: (v: string, k: string) => void): void; [Symbol.iterator](): IterableIterator<[string, string]> }\ndeclare class AbortController { signal: AbortSignal; abort(r?: any): void } interface AbortSignal { aborted: boolean; reason: any; addEventListener(n: string, f: () => void): void; throwIfAborted(): void }\ndeclare namespace NodeJS {\n  interface Timeout { ref(): this; unref(): this; hasRef(): boolean; [Symbol.toPrimitive](): number }\n  type Timer = Timeout; type Immediate = Timeout; interface ErrnoException extends Error { code?: string; errno?: number; path?: string }\n  interface EventEmitter { on(e: string | symbol, f: (...a: any[]) => void): this; once(e: string | symbol, f: (...a: any[]) => void): this; off(e: string | symbol, f: (...a: any[]) => void): this; addListener(e: string | symbol, f: (...a: any[]) => void): this; removeListener(e: string | symbol, f: (...a: any[]) => void): this; removeAllListeners(e?: string | symbol): this; emit(e: string | symbol, ...a: any[]): boolean; listenerCount(e: string | symbol): number; listeners(e: string | symbol): Function[]; setMaxListeners(n: number): this }\n  interface ReadStream extends EventEmitter { fd: 0; isTTY: boolean; setEncoding(e?: string): this; resume(): this; pause(): this; read(n?: number): any; setRawMode(b: boolean): this; pipe(to: any): any; unref(): this; [Symbol.asyncIterator](): AsyncIterableIterator<any> }\n  interface WriteStream extends EventEmitter { fd: number; isTTY: boolean; columns: number; write(t: string | Uint8Array, e?: any, f?: any): boolean; end(t?: string): void }\n  interface Process extends EventEmitter { argv: string[]; env: Record<string, string | undefined>; exitCode?: number | string; exit(c?: number | string): never; stdin: ReadStream; stdout: WriteStream; stderr: WriteStream; platform: string; arch: string; pid: number; version: string; versions: Record<string, string>; cwd(): string; uptime(): number; hrtime: { (p?: [number, number]): [number, number]; bigint(): bigint }; memoryUsage(): { rss: number; heapTotal: number; heapUsed: number; external: number; arrayBuffers: number }; nextTick(f: (...a: any[]) => void, ...a: any[]): void; emitWarning(w: any): void }\n}\ndeclare var process: NodeJS.Process; declare var global: typeof globalThis; declare var module: { exports: any }; declare var exports: any; declare var __filename: string; declare var __dirname: string;\ndeclare function setTimeout<A extends any[]>(f: (...a: A) => void, ms?: number, ...a: A): NodeJS.Timeout; declare function setInterval<A extends any[]>(f: (...a: A) => void, ms?: number, ...a: A): NodeJS.Timeout; declare function setImmediate<A extends any[]>(f: (...a: A) => void, ...a: A): NodeJS.Timeout;\ndeclare function clearTimeout(t?: NodeJS.Timeout | number | string | null): void; declare function clearInterval(t?: NodeJS.Timeout | number | string | null): void; declare function clearImmediate(t?: NodeJS.Timeout | number | null): void;\ntype BufferEncoding = 'utf8' | 'utf-8' | 'hex' | 'base64' | 'latin1' | 'binary' | 'ascii' | 'utf16le' | 'ucs2';\ninterface Buffer extends Uint8Array<ArrayBuffer> { toString(e?: BufferEncoding): string; equals(o: Uint8Array): boolean; toJSON(): { type: 'Buffer'; data: number[] } }\ndeclare var Buffer: { from(v: string | ArrayLike<number> | ArrayBuffer, e?: BufferEncoding): Buffer; alloc(n: number, f?: number | string): Buffer; concat(l: readonly Uint8Array[]): Buffer; byteLength(s: string): number; isBuffer(b: any): b is Buffer };\ndeclare module 'fs' {\n  type Enc = BufferEncoding | { encoding: BufferEncoding; flag?: string };\n  export function readFileSync(p: string | number, o: Enc): string; export function readFileSync(p: string | number, o?: { encoding?: null; flag?: string } | null): Buffer;\n  export function writeFileSync(p: string | number, d: string | Uint8Array, o?: any): void; export function appendFileSync(p: string | number, d: string | Uint8Array, o?: any): void; export function writeSync(fd: number, d: string | Uint8Array): number;\n  export function existsSync(p: string): boolean; export function unlinkSync(p: string): void; export function mkdirSync(p: string, o?: any): void; export function readdirSync(p: string): string[]; export function createReadStream(p: string, o?: any): NodeJS.ReadStream;\n  export function readFile(p: string | number, o: Enc, f: (e: NodeJS.ErrnoException | null, d: string) => void): void; export function writeFile(p: string, d: string | Uint8Array, f: (e: NodeJS.ErrnoException | null) => void): void;\n  export namespace promises { function readFile(p: string | number, o: Enc): Promise<string>; function readFile(p: string | number): Promise<Buffer>; function writeFile(p: string, d: string | Uint8Array, o?: any): Promise<void>; function appendFile(p: string, d: string | Uint8Array): Promise<void> }\n}\ndeclare module 'fs/promises' { import { promises } from 'fs'; export = promises; }\ndeclare module 'events' { class EventEmitter { constructor(o?: any); on(e: string | symbol, f: (...a: any[]) => void): this; once(e: string | symbol, f: (...a: any[]) => void): this; off(e: string | symbol, f: (...a: any[]) => void): this; addListener(e: string | symbol, f: (...a: any[]) => void): this; removeListener(e: string | symbol, f: (...a: any[]) => void): this; removeAllListeners(e?: string | symbol): this; emit(e: string | symbol, ...a: any[]): boolean; listenerCount(e: string | symbol): number; listeners(e: string | symbol): Function[]; setMaxListeners(n: number): this } namespace EventEmitter { export { EventEmitter } } export = EventEmitter; }\ndeclare module 'readline' {\n  export interface Interface extends NodeJS.EventEmitter { question(q: string, f: (a: string) => void): void; question(q: string, o: any, f: (a: string) => void): void; close(): void; prompt(b?: boolean): void; setPrompt(p: string): void; pause(): this; resume(): this; write(d: any): void; closed: boolean; [Symbol.asyncIterator](): AsyncIterableIterator<string> }\n  export type ReadLine = Interface; export interface ReadLineOptions { input?: any; output?: any; terminal?: boolean; crlfDelay?: number; prompt?: string; historySize?: number }\n  export function createInterface(o: ReadLineOptions): Interface; export function createInterface(i: any, o?: any): Interface;\n}\ndeclare module 'readline/promises' { import * as r from 'readline'; export interface Interface extends Omit<r.Interface, 'question'> { question(q: string, o?: any): Promise<string>; [Symbol.asyncIterator](): AsyncIterableIterator<string> } export function createInterface(o: r.ReadLineOptions): Interface; }\ndeclare module 'util' { export function inspect(o: any, p?: any): string; export function format(f?: any, ...a: any[]): string; export function promisify(f: Function): (...a: any[]) => Promise<any>; export function isDeepStrictEqual(a: any, b: any): boolean; export function inherits(a: any, b: any): void; export function stripVTControlCharacters(s: string): string; export const types: any; }\ndeclare module 'assert' { function assert(v: any, m?: string | Error): asserts v; namespace assert { function ok(v: any, m?: string | Error): asserts v; function equal(a: any, b: any, m?: string | Error): void; function notEqual(a: any, b: any, m?: string | Error): void; function strictEqual<T>(a: any, b: T, m?: string | Error): asserts a is T; function notStrictEqual(a: any, b: any, m?: string | Error): void; function deepEqual(a: any, b: any, m?: string | Error): void; function deepStrictEqual<T>(a: any, b: T, m?: string | Error): asserts a is T; function notDeepStrictEqual(a: any, b: any, m?: string | Error): void; function throws(f: () => any, w?: any, m?: string): void; function doesNotThrow(f: () => any): void; function rejects(p: any, w?: any): Promise<void>; function match(s: string, r: RegExp, m?: string): void; function fail(m?: string | Error): never; const strict: typeof assert; class AssertionError extends Error { actual: any; expected: any } } export = assert; }\ndeclare module 'assert/strict' { import a from 'assert'; export = a; }\ndeclare module 'path' { export function join(...p: string[]): string; export function resolve(...p: string[]): string; export function basename(p: string, x?: string): string; export function dirname(p: string): string; export function extname(p: string): string; export function normalize(p: string): string; export const sep: string; }\ndeclare module 'os' { export const EOL: string; export function platform(): string; export function cpus(): any[]; export function tmpdir(): string; }\ndeclare module 'process' { const p: NodeJS.Process; export = p; }\ndeclare module 'buffer' { const B: typeof Buffer; export { B as Buffer }; }\ndeclare module 'perf_hooks' { const p: typeof performance; export { p as performance }; }\ndeclare module 'timers/promises' { export function setTimeout<T = void>(ms?: number, v?: T): Promise<T>; export function setImmediate<T = void>(v?: T): Promise<T>; }\ndeclare module 'crypto' { export function randomUUID(): string; export function randomInt(a: number, b?: number): number; export function randomBytes(n: number): Buffer; }\ndeclare module 'node:fs' { export * from 'fs'; } declare module 'node:fs/promises' { export * from 'fs/promises'; } declare module 'node:events' { import e from 'events'; export = e; } declare module 'node:readline' { export * from 'readline'; } declare module 'node:readline/promises' { export * from 'readline/promises'; } declare module 'node:util' { export * from 'util'; }\ndeclare module 'node:assert' { import a from 'assert'; export = a; } declare module 'node:assert/strict' { import a from 'assert'; export = a; } declare module 'node:path' { export * from 'path'; } declare module 'node:os' { export * from 'os'; } declare module 'node:process' { import p from 'process'; export = p; } declare module 'node:buffer' { export * from 'buffer'; } declare module 'node:perf_hooks' { export * from 'perf_hooks'; } declare module 'node:timers/promises' { export * from 'timers/promises'; } declare module 'node:crypto' { export * from 'crypto'; }\ndeclare function require(m: 'fs' | 'node:fs'): typeof import('fs'); declare function require(m: 'readline' | 'node:readline'): typeof import('readline'); declare function require(m: 'readline/promises' | 'node:readline/promises'): typeof import('readline/promises'); declare function require(m: string): any;\n";
  async function lib(name) {                                                      // the standard library files and all files they refer to
    if (texts[name] !== undefined) return;
    texts[name] = '';
    texts[name] = name === 'node.d.ts' ? DTS : await env.text(LIB + name);
    await Promise.all((texts[name].match(/\/\/\/ <reference lib="[^"]+"/g) || []).map(function (r) { return lib('lib.' + r.split('"')[1] + '.d.ts'); }));
  }
  function compile(code) {
    var out = {}, host = {
      getSourceFile: function (n, v) { var b = n.replace(/^.*\//, ''); if (n === 'main.ts') return ts.createSourceFile(n, code, v, true); if (texts[b] === undefined) return undefined; return trees[b] || (trees[b] = ts.createSourceFile(n, texts[b], v, true)); },
      getDefaultLibFileName: function () { return 'lib.esnext.d.ts'; }, getDefaultLibLocation: function () { return ''; }, writeFile: function (n, t) { out[n] = t; }, getCurrentDirectory: function () { return ''; }, getCanonicalFileName: function (n) { return n; }, useCaseSensitiveFileNames: function () { return true; }, getNewLine: function () { return '\n'; },
      fileExists: function (n) { return n === 'main.ts' || texts[n.replace(/^.*\//, '')] !== undefined; }, readFile: function (n) { return n === 'main.ts' ? code : texts[n.replace(/^.*\//, '')]; }, directoryExists: function () { return false; }, getDirectories: function () { return []; }
    };
    last = ts.createProgram({ rootNames: ['main.ts', 'node.d.ts'], options: options, host: host, oldProgram: last });
    return { program: last, out: out };
  }
  function show(d, code) {                                                         // main.ts(7,5): error TS1005: ',' expected.   and the source line
    var text = ts.flattenDiagnosticMessageText(d.messageText, '\n  ');
    if (!d.file || d.file.fileName !== 'main.ts') return 'error TS' + d.code + ': ' + text;
    var p = d.file.getLineAndCharacterOfPosition(d.start);
    return 'main.ts(' + (p.line + 1) + ',' + (p.character + 1) + '): error TS' + d.code + ': ' + text + '\n    ' + (code.split(/\r\n|\n|\r/)[p.line] || '').trim();
  }
  return {
    load: async function () {
      self.importScripts(env.url(LIB + 'typescript.js'), env.url('dist/inspect.js'));
      ts = self.ts; util = self.util;
      options = { target: ts.ScriptTarget.ES2022, module: ts.ModuleKind.CommonJS, moduleResolution: ts.ModuleResolutionKind.Bundler, moduleDetection: ts.ModuleDetectionKind.Force, lib: ['lib.esnext.d.ts'], types: [], strict: true, noImplicitAny: false, useUnknownInCatchVariables: false,
        sourceMap: true, noLib: false, skipLibCheck: true, skipDefaultLibCheck: true, removeComments: true, experimentalDecorators: false, allowImportingTsExtensions: false, ignoreDeprecations: '6.0', noEmitOnError: false, newLine: ts.NewLineKind.LineFeed };
      await Promise.all([lib('lib.esnext.d.ts'), lib('node.d.ts')]);
      var first = compile('const a: number = 1; console.log(a);'); first.program.getSemanticDiagnostics(first.program.getSourceFile('main.ts')); first.program.emit();   // wakes the compiler
      restore = worldGuard();
      return 'TypeScript ' + ts.version;
    },
    run: async function (code, input, io) {
      var t0 = performance.now(), c = compile(code), file = c.program.getSourceFile('main.ts');
      var broken = c.program.getSyntacticDiagnostics(file);
      if (broken.length) return io.bad(broken.slice(0, 6).map(function (d) { return show(d, code); }).join('\n'));
      var types = c.program.getSemanticDiagnostics(file).filter(function (d) { return d.category === ts.DiagnosticCategory.Error && [1375, 1378, 1431, 1432, 1309, 1470, 2354].indexOf(d.code) < 0; });
      c.program.emit(file);
      var js = c.out['main.js'].replace(/\n\/\/# sourceMappingURL=.*\s*$/, ''), warn = types.slice(0, 8).map(function (d) { return show(d, code); }).join('\n');
      var node = nodeLike(util), map = null, more = { buildMs: Math.round(performance.now() - t0) };
      function place(l, col) { map = map || sourceMap(c.out['main.js.map']); return map(l, l === 1 ? Math.max(1, col - head.length) : col); }
      var head = '(async function main__(' + node.names.join(',') + '){';
      node.start(io, input); io.begin();
      try {
        var main = (0, eval)(head + js + '\n})\n//# sourceURL=main.js');
        var done = await node.wait(main.apply(undefined, node.values));
        if (!done && !node.exitCode) io.err('Note: the program ended while something was still being waited for.\n');
      } catch (e) {
        if (io.flooded) throw e;
        return io.bad(io.errText() + explain(e, place, 'main.ts', code) + (warn ? '\nType check:\n' + warn : ''), more);
      } finally { restore(); }
      if (node.exitCode) return io.bad(io.errText() + 'The program ended with exit code ' + node.exitCode + (warn ? '\nType check:\n' + warn : ''), more);
      var r = Object.assign(io.good(), more);
      if (warn) r.warn = (r.warn || '') + 'Type check (the program ran all the same):\n' + warn;
      return r;
    }
  };
}

})();
