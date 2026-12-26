/*
 * runner.js for "cpp" (C++).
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
var ID = 'cpp';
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
      ready.then(function (info) { say({ t: 'loaded', info: info }); }, function (x) { say({ t: 'loadfail', text: 'The runtime for C++ could not be loaded: ' + (x && x.message || x) }); });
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

// ------------------------------------------------------------------------------------------------ C++
// C and C++ = Clang and LLD 22 compiled to WebAssembly: source -> main.wasm -> run with a small WASI host. printf/cout print, scanf/cin read the input.
// ---- a small WASI preview1 host with an in-memory file system (one thread, no network) ----
// files: { 'dir/name': Uint8Array | string }. Result of start(): exit code.
function Wasi(o) {
  var enc = new TextEncoder(), dec = new TextDecoder();
  var E = { ok: 0, acces: 2, badf: 8, exist: 20, inval: 28, io: 29, isdir: 31, noent: 44, nosys: 52, notdir: 54, notempty: 55, perm: 63, notcapable: 76 };
  var Dir = Wasi.Dir, File = Wasi.File;
  var root = o.root || new Dir();
  var self_ = this;
  this.root = root; this.Dir = Dir; this.File = File;

  function parts(path) { var out = []; path.split('/').forEach(function (p) { if (!p || p === '.') return; if (p === '..') out.pop(); else out.push(p); }); return out; }
  function find(dir, path) { var n = dir, p = parts(path); for (var i = 0; i < p.length; i++) { if (!(n instanceof Dir)) return null; n = n.kids.get(p[i]); if (!n) return null; } return n; }
  function parent(dir, path) { var p = parts(path), name = p.pop(), n = dir; for (var i = 0; i < p.length; i++) { n = n.kids && n.kids.get(p[i]); if (!(n instanceof Dir)) return null; } return name ? { dir: n, name: name } : null; }
  this.put = function (path, data) {
    var p = parts(path), name = p.pop(), n = root;
    p.forEach(function (x) { var k = n.kids.get(x); if (!k) { k = new Dir(); n.kids.set(x, k); } n = k; });
    var f = new File(typeof data === 'string' ? enc.encode(data) : data); f.shared = typeof data !== 'string'; n.kids.set(name, f); return f;
  };
  this.mkdir = function (path) { var n = root; parts(path).forEach(function (x) { var k = n.kids.get(x); if (!k) { k = new Dir(); n.kids.set(x, k); } n = k; }); return n; };
  this.read = function (path) { var f = find(root, path); return f instanceof File ? f.data.subarray(0, f.size) : null; };
  this.remove = function (path) { var q = parent(root, path); return q ? q.dir.kids.delete(q.name) : false; };
  if (o.files) Object.keys(o.files).forEach(function (k) { self_.put(k, o.files[k]); });

  var stdin = o.stdin == null ? new Uint8Array(0) : typeof o.stdin === 'string' ? enc.encode(o.stdin) : o.stdin, at = 0;
  var fds = [{ std: 0 }, { std: 1 }, { std: 2 }];
  (o.preopens || ['/']).forEach(function (name) { fds.push({ node: name === '/' || name === '.' ? root : self_.mkdir(name), pre: enc.encode(name) }); });
  var args = (o.args || ['main']).map(function (s) { return enc.encode(s + '\0'); });
  var envs = Object.keys(o.env || {}).map(function (k) { return enc.encode(k + '=' + o.env[k] + '\0'); });
  var mem = null, dv = null, u8 = null;
  function view() { if (!dv || dv.buffer !== mem.buffer) { dv = new DataView(mem.buffer); u8 = new Uint8Array(mem.buffer); } return dv; }
  function str(p, n) { view(); return dec.decode(u8.slice(p, p + n)); }
  function table(list, ptrs, buf) { view(); list.forEach(function (b) { dv.setUint32(ptrs, buf, true); ptrs += 4; u8.set(b, buf); buf += b.length; }); return 0; }
  function sizes(list, n, len) { view(); dv.setUint32(n, list.length, true); dv.setUint32(len, list.reduce(function (s, b) { return s + b.length; }, 0), true); return 0; }
  function freeFd(x) { for (var i = 3; i < fds.length; i++) if (!fds[i]) { fds[i] = x; return i; } fds.push(x); return fds.length - 1; }
  var born = 1700000000000000000n;
  function stat(p, node, std) {
    view(); dv.setBigUint64(p, 1n, true); dv.setBigUint64(p + 8, BigInt(node ? node.ino : 0), true);
    dv.setUint8(p + 16, std !== undefined ? 2 : node instanceof Dir ? 3 : 4); dv.setBigUint64(p + 24, 1n, true);
    dv.setBigUint64(p + 32, BigInt(node instanceof File ? node.size : 0), true);
    dv.setBigUint64(p + 40, born, true); dv.setBigUint64(p + 48, born, true); dv.setBigUint64(p + 56, born, true);
  }
  function Exit(code) { this.code = code; }
  this.Exit = Exit;
  var nap = null;
  function sleep(ms) {                                                            // real waiting without burning the battery
    if (ms <= 0) return;
    try { if (!nap) nap = new Int32Array(new WebAssembly.Memory({ initial: 1, maximum: 1, shared: true }).buffer); Atomics.wait(nap, 0, 0, ms); }
    catch (e) { var t = performance.now() + ms; while (performance.now() < t); }
  }
  function readAt(file, iovs, n, pos) {
    var total = 0; view();
    for (var i = 0; i < n; i++) { var p = dv.getUint32(iovs + i * 8, true), len = dv.getUint32(iovs + i * 8 + 4, true); if (!len) continue; var part = file.data.subarray(pos, Math.min(file.size, pos + len)); if (!part.length) break; u8.set(part, p); pos += part.length; total += part.length; if (part.length < len) break; }
    return total;
  }
  function writeAt(file, iovs, n, pos) {
    var total = 0; view();
    for (var i = 0; i < n; i++) { var p = dv.getUint32(iovs + i * 8, true), len = dv.getUint32(iovs + i * 8 + 4, true); if (!len) continue; file.room(pos + len); file.data.set(u8.subarray(p, p + len), pos); pos += len; if (pos > file.size) file.size = pos; total += len; }
    return total;
  }
  var w = {
    args_sizes_get: function (n, l) { return sizes(args, n, l); },
    args_get: function (p, b) { return table(args, p, b); },
    environ_sizes_get: function (n, l) { return sizes(envs, n, l); },
    environ_get: function (p, b) { return table(envs, p, b); },
    clock_res_get: function (id, p) { view().setBigUint64(p, 1000000n, true); return 0; },
    clock_time_get: function (id, prec, p) { view().setBigUint64(p, id === 0 ? BigInt(Math.round(Date.now() * 1000)) * 1000n : BigInt(Math.round(performance.now() * 1000)) * 1000n, true); return 0; },
    random_get: function (p, n) { view(); for (var i = 0; i < n; i += 65536) crypto.getRandomValues(u8.shared ? u8 : new Uint8Array(mem.buffer, p + i, Math.min(65536, n - i))); return 0; },
    sched_yield: function () { return 0; },
    proc_exit: function (c) { throw new Exit(c); },
    proc_raise: function () { return E.nosys; },
    fd_close: function (fd) { if (!fds[fd]) return E.badf; fds[fd] = null; return 0; },
    fd_renumber: function (a, b) { if (!fds[a]) return E.badf; fds[b] = fds[a]; fds[a] = null; return 0; },
    fd_advise: function () { return 0; }, fd_allocate: function () { return 0; }, fd_datasync: function () { return 0; }, fd_sync: function () { return 0; },
    fd_fdstat_get: function (fd, p) {
      var f = fds[fd]; if (!f) return E.badf; view();
      dv.setUint8(p, f.std !== undefined ? 2 : f.node instanceof Dir ? 3 : 4); dv.setUint16(p + 2, f.append ? 1 : 0, true); dv.setUint32(p + 4, 0, true);
      var r = f.std !== undefined ? 0x1fffffdbn : 0x1fffffffn; dv.setBigUint64(p + 8, r, true); dv.setBigUint64(p + 16, 0x1fffffffn, true); return 0;
    },
    fd_fdstat_set_flags: function (fd, flags) { if (!fds[fd]) return E.badf; fds[fd].append = !!(flags & 1); return 0; },
    fd_fdstat_set_rights: function () { return 0; },
    fd_filestat_get: function (fd, p) { var f = fds[fd]; if (!f) return E.badf; stat(p, f.node, f.std); return 0; },
    fd_filestat_set_size: function (fd, n) { var f = fds[fd]; if (!f || !(f.node instanceof File)) return E.badf; n = Number(n); f.node.room(n); if (n < f.node.size) f.node.data.fill(0, n, f.node.size); f.node.size = n; return 0; },
    fd_filestat_set_times: function () { return 0; },
    fd_prestat_get: function (fd, p) { var f = fds[fd]; if (!f || !f.pre) return E.badf; view(); dv.setUint32(p, 0, true); dv.setUint32(p + 4, f.pre.length, true); return 0; },
    fd_prestat_dir_name: function (fd, p, n) { var f = fds[fd]; if (!f || !f.pre) return E.badf; view(); u8.set(f.pre.subarray(0, n), p); return 0; },
    fd_read: function (fd, iovs, n, out) {
      var f = fds[fd]; if (!f) return E.badf; var total = 0;
      if (f.std === 0) {
        view();
        for (var i = 0; i < n; i++) { var p = dv.getUint32(iovs + i * 8, true), len = dv.getUint32(iovs + i * 8 + 4, true); var part = stdin.subarray(at, at + len); u8.set(part, p); at += part.length; total += part.length; if (part.length < len) break; }
      } else if (f.node instanceof File) { total = readAt(f.node, iovs, n, f.pos); f.pos += total; }
      else return f.node ? E.isdir : E.badf;
      view().setUint32(out, total, true); return 0;
    },
    fd_pread: function (fd, iovs, n, off, out) { var f = fds[fd]; if (!f || !(f.node instanceof File)) return E.badf; var t = readAt(f.node, iovs, n, Number(off)); view().setUint32(out, t, true); return 0; },
    fd_write: function (fd, iovs, n, out) {
      var f = fds[fd]; if (!f) return E.badf; var total = 0;
      if (f.std !== undefined) {
        view();
        for (var i = 0; i < n; i++) { var p = dv.getUint32(iovs + i * 8, true), len = dv.getUint32(iovs + i * 8 + 4, true); if (!len) continue; total += len; var b = u8.slice(p, p + len); if (f.std === 2) { if (o.stderr) o.stderr(b); } else if (o.stdout) o.stdout(b); }
      } else if (f.node instanceof File) { if (f.append) f.pos = f.node.size; total = writeAt(f.node, iovs, n, f.pos); f.pos += total; }
      else return E.isdir;
      view().setUint32(out, total, true); return 0;
    },
    fd_pwrite: function (fd, iovs, n, off, out) { var f = fds[fd]; if (!f || !(f.node instanceof File)) return E.badf; var t = writeAt(f.node, iovs, n, Number(off)); view().setUint32(out, t, true); return 0; },
    fd_seek: function (fd, off, whence, out) {
      var f = fds[fd]; if (!f) return E.badf; if (!(f.node instanceof File)) return 70;
      var pos = Number(off) + (whence === 0 ? 0 : whence === 1 ? f.pos : f.node.size); if (pos < 0) return E.inval; f.pos = pos; view().setBigUint64(out, BigInt(pos), true); return 0;
    },
    fd_tell: function (fd, out) { var f = fds[fd]; if (!f || !(f.node instanceof File)) return E.badf; view().setBigUint64(out, BigInt(f.pos), true); return 0; },
    fd_readdir: function (fd, buf, len, cookie, out) {
      var f = fds[fd]; if (!f || !(f.node instanceof Dir)) return E.badf; view();
      var list = [['.', f.node], ['..', f.node]].concat(Array.from(f.node.kids)), used = 0;
      for (var i = Number(cookie); i < list.length; i++) {
        var name = enc.encode(list[i][0]), e = new Uint8Array(24 + name.length), d = new DataView(e.buffer);
        d.setBigUint64(0, BigInt(i + 1), true); d.setBigUint64(8, BigInt(list[i][1].ino), true); d.setUint32(16, name.length, true); d.setUint8(20, list[i][1] instanceof Dir ? 3 : 4); e.set(name, 24);
        var cut = Math.min(e.length, len - used); u8.set(e.subarray(0, cut), buf + used); used += cut; if (used >= len) break;
      }
      dv.setUint32(out, used, true); return 0;
    },
    path_open: function (fd, dflags, p, n, oflags, rights, inherit, fdflags, out) {
      var f = fds[fd]; if (!f || !(f.node instanceof Dir)) return E.badf; var path = str(p, n), node = find(f.node, path);
      if (node && (oflags & 5) === 5) return E.exist;
      if (!node) {
        if (!(oflags & 1)) return E.noent;
        var q = parent(f.node, path); if (!q) return E.noent; node = new File(); q.dir.kids.set(q.name, node);
      }
      if ((oflags & 2) && !(node instanceof Dir)) return E.notdir;
      if (node instanceof Dir && (BigInt(rights) & 64n) && !(oflags & 2)) return E.isdir;
      if ((oflags & 8) && node instanceof File) { node.data = new Uint8Array(0); node.size = 0; node.shared = false; }
      view().setUint32(out, freeFd({ node: node, pos: 0, append: !!(fdflags & 1) }), true); return 0;
    },
    path_filestat_get: function (fd, flags, p, n, out) { var f = fds[fd]; if (!f || !(f.node instanceof Dir)) return E.badf; var x = find(f.node, str(p, n)); if (!x) return E.noent; stat(out, x); return 0; },
    path_filestat_set_times: function () { return 0; },
    path_create_directory: function (fd, p, n) { var f = fds[fd]; if (!f || !(f.node instanceof Dir)) return E.badf; var path = str(p, n); if (find(f.node, path)) return E.exist; var q = parent(f.node, path); if (!q) return E.noent; q.dir.kids.set(q.name, new Dir()); return 0; },
    path_unlink_file: function (fd, p, n) { var f = fds[fd]; if (!f || !(f.node instanceof Dir)) return E.badf; var q = parent(f.node, str(p, n)); if (!q || !q.dir.kids.has(q.name)) return E.noent; if (q.dir.kids.get(q.name) instanceof Dir) return E.isdir; q.dir.kids.delete(q.name); return 0; },
    path_remove_directory: function (fd, p, n) { var f = fds[fd]; if (!f || !(f.node instanceof Dir)) return E.badf; var q = parent(f.node, str(p, n)), d = q && q.dir.kids.get(q.name); if (!d) return E.noent; if (!(d instanceof Dir)) return E.notdir; if (d.kids.size) return E.notempty; q.dir.kids.delete(q.name); return 0; },
    path_rename: function (fd, p, n, fd2, p2, n2) { var a = fds[fd], b = fds[fd2]; if (!a || !b) return E.badf; var x = parent(a.node, str(p, n)), y = parent(b.node, str(p2, n2)); if (!x || !y || !x.dir.kids.has(x.name)) return E.noent; y.dir.kids.set(y.name, x.dir.kids.get(x.name)); if (x.dir !== y.dir || x.name !== y.name) x.dir.kids.delete(x.name); return 0; },
    path_link: function (fd, fl, p, n, fd2, p2, n2) { var a = fds[fd], b = fds[fd2]; if (!a || !b) return E.badf; var x = find(a.node, str(p, n)), y = parent(b.node, str(p2, n2)); if (!x || !y) return E.noent; y.dir.kids.set(y.name, x); return 0; },
    path_symlink: function () { return E.nosys; },
    path_readlink: function (fd, p, n) { var f = fds[fd]; if (!f || !(f.node instanceof Dir)) return E.badf; return find(f.node, str(p, n)) ? E.inval : E.noent; },
    poll_oneoff: function (inp, out, n, count) {
      view(); var wait = Infinity, done = 0, i;
      for (i = 0; i < n; i++) if (dv.getUint8(inp + i * 48 + 8) === 0) {
        var t = Number(dv.getBigUint64(inp + i * 48 + 24, true)) / 1e6, abs = dv.getUint16(inp + i * 48 + 40, true) & 1;
        if (abs) t -= dv.getUint32(inp + i * 48 + 16, true) === 0 ? Date.now() : performance.now(); wait = Math.min(wait, Math.max(0, t));
      } else wait = 0;
      if (wait !== Infinity && !o.noSleep) sleep(wait); view();
      for (i = 0; i < n; i++) {
        var s = inp + i * 48, e = out + done * 32, tag = dv.getUint8(s + 8);
        dv.setBigUint64(e, dv.getBigUint64(s, true), true); dv.setUint16(e + 8, 0, true); dv.setUint8(e + 10, tag);
        if (tag) { dv.setBigUint64(e + 16, 1n, true); dv.setUint16(e + 24, 0, true); }
        done++;
      }
      dv.setUint32(count, done, true); return 0;
    },
    sock_accept: function () { return E.nosys; }, sock_recv: function () { return E.nosys; }, sock_send: function () { return E.nosys; }, sock_shutdown: function () { return E.nosys; }
  };
  w.random_get = function (p, n) { view(); var t = new Uint8Array(Math.min(n, 65536)); for (var i = 0; i < n; i += t.length) { var part = t.subarray(0, Math.min(t.length, n - i)); crypto.getRandomValues(part); u8.set(part, p + i); } return 0; };
  this.imports = w;
  this.setMemory = function (m) { mem = m; dv = null; };
  this.start = function (instance, memory) {
    this.setMemory(memory || instance.exports.memory);
    try { instance.exports._start(); return 0; } catch (e) { if (e instanceof Exit) return e.code; throw e; }
  };
}
Wasi.ino = 10;
Wasi.Dir = function Dir() { this.kids = new Map(); this.ino = ++Wasi.ino; };        // one kind of folder and file for all hosts, so that several programs can share a tree
Wasi.File = function File(data) { this.data = data || new Uint8Array(0); this.size = this.data.length; this.ino = ++Wasi.ino; };
Wasi.File.prototype.room = function (n) {                                         // grow in steps; data handed in from outside is copied on the first write
  if (n > this.data.length || this.shared) { var b = new Uint8Array(Math.max(n, this.data.length + (this.data.length >> 1), 1024)); b.set(this.data.subarray(0, this.size)); this.data = b; this.shared = false; }
};

// ---- source lines for WebAssembly traps: reads .debug_line and the inlined calls of .debug_info (DWARF 2 to 5) of a module ----
// wasmLines(bytes) -> function(moduleOffset, wanted) -> { file, line } ; wanted(file) filters the files that interest us: the row itself, else the call from such a file
// that was inlined there, else the nearest row before the address
function wasmLines(bytes) {
  var dec = new TextDecoder(), p = 8, code = 0, sec = {};
  function leb() { var r = 0, m = 1, b; do { b = bytes[p++]; r += (b & 127) * m; m *= 128; } while (b & 128); return r; }
  while (p < bytes.length) {
    var id = bytes[p++], n = leb(), end = p + n;
    if (id === 10) code = p;
    else if (id === 0) { var l = leb(), name = dec.decode(bytes.subarray(p, p + l)); p += l; if (/^\.debug_(line|line_str|str|info|abbrev|ranges|rnglists)$/.test(name)) sec[name] = bytes.subarray(p, end); }
    p = end;
  }
  var L = sec['.debug_line'], rows = [], seqs = [], tables = {};
  if (!L) return null;
  var dv = new DataView(L.buffer, L.byteOffset, L.length), q = 0;
  function u() { var r = 0, m = 1, b; do { b = L[q++]; r += (b & 127) * m; m *= 128; } while (b & 128); return r; }
  function s() { var r = 0, sh = 0, b; do { b = L[q++]; r |= (b & 127) << sh; sh += 7; } while (b & 128); if (sh < 32 && (b & 64)) r |= -1 << sh; return r; }
  function str(a, o) { var e = o; while (a[e]) e++; return dec.decode(a.subarray(o, e)); }
  function cstr() { var t = str(L, q); while (L[q]) q++; q++; return t; }
  function form(f) {
    switch (f) {
      case 0x08: return cstr();
      case 0x1f: q += 4; return sec['.debug_line_str'] ? str(sec['.debug_line_str'], dv.getUint32(q - 4, true)) : '';
      case 0x0e: q += 4; return sec['.debug_str'] ? str(sec['.debug_str'], dv.getUint32(q - 4, true)) : '';
      case 0x0b: return L[q++]; case 0x05: q += 2; return dv.getUint16(q - 2, true); case 0x06: q += 4; return dv.getUint32(q - 4, true); case 0x07: q += 8; return 0;
      case 0x0f: return u(); case 0x1e: q += 16; return ''; case 0x09: var k = u(); q += k; return '';
    }
    throw new Error('dwarf form ' + f);
  }
  while (q < L.length) {
    var at = q, len = dv.getUint32(q, true); q += 4; var stop = q + len, ver = dv.getUint16(q, true); q += 2;
    if (ver < 2 || ver > 5) { q = stop; continue; }
    if (ver >= 5) q += 2;
    var hl = dv.getUint32(q, true); q += 4; var prog = q + hl, minInst = L[q++]; if (ver >= 4) q++;
    q++; var base = dv.getInt8(q++), range = L[q++], opBase = L[q++], lens = [0], i;
    for (i = 1; i < opBase; i++) lens.push(L[q++]);
    var dirs = [], files = [];
    if (ver >= 5) {
      [dirs, files].forEach(function (list) {
        var fmt = [], c = L[q++]; while (c--) fmt.push([u(), u()]);
        var cnt = u(); while (cnt--) { var e = {}; fmt.forEach(function (f) { e[f[0]] = form(f[1]); }); list.push(e); }
      });
      dirs = dirs.map(function (d) { return d[1]; }); files = files.map(function (f) { return [f[1], f[2] || 0]; });
    } else {
      dirs.push(''); while (L[q]) dirs.push(cstr()); q++;
      files.push(['', 0]); while (L[q]) { var nm = cstr(), d = u(); u(); u(); files.push([nm, d]); } q++;
    }
    var names = files.map(function (f) { return (f[1] && dirs[f[1]] && f[0][0] !== '/' ? dirs[f[1]] + '/' : '') + f[0]; });
    q = prog; tables[at] = names;
    var addr = 0, file = 1, line = 1, first = rows.length;
    function row(endSeq) { rows.push([addr, names[file] || '', line]); if (endSeq) { if (rows.length - first > 1 && rows[first][0] !== 0) seqs.push([rows[first][0], addr, first, rows.length]); addr = 0; file = 1; line = 1; first = rows.length; } }
    while (q < stop) {
      var op = L[q++];
      if (op >= opBase) { op -= opBase; addr += Math.floor(op / range) * minInst; line += base + op % range; row(); }
      else if (op === 0) { var m = u(), next = q + m, sub = L[q++]; if (sub === 1) row(true); else if (sub === 2) addr = dv.getUint32(q, true); q = next; }
      else if (op === 1) row(); else if (op === 2) addr += u() * minInst; else if (op === 3) line += s(); else if (op === 4) file = u();
      else if (op === 8) addr += Math.floor((255 - opBase) / range) * minInst; else if (op === 9) { addr += dv.getUint16(q, true); q += 2; }
      else for (i = 0; i < lens[op]; i++) u();
    }
    q = stop;
  }
  // inlined calls: [low, high, file, line, depth]
  var calls = [];
  try { inlined(); } catch (e) { calls = []; }
  function inlined() {
    var I = sec['.debug_info'], A = sec['.debug_abbrev'], R = sec['.debug_ranges']; if (!I || !A) return;
    var v = new DataView(I.buffer, I.byteOffset, I.length), rv = R && new DataView(R.buffer, R.byteOffset, R.length), i = 0, cache = {};
    function ul(a) { var r = 0, m = 1, b; do { b = a[i++]; r += (b & 127) * m; m *= 128; } while (b & 128); return r; }
    function abbrevs(o) {
      if (cache[o]) return cache[o]; var keep = i, t = {}; i = o;
      for (;;) { var c = ul(A); if (!c) break; var tag = ul(A), kids = A[i++], list = []; for (;;) { var n = ul(A), f = ul(A), k = 0; if (f === 0x21) k = ul(A); if (!n && !f) break; list.push([n, f, k]); } t[c] = { tag: tag, kids: kids, list: list }; }
      i = keep; return cache[o] = t;
    }
    function value(f, k, size, ver) {
      var n;
      switch (f) {
        case 0x01: case 0x06: case 0x0e: case 0x13: case 0x17: case 0x1f: i += 4; return v.getUint32(i - 4, true);
        case 0x10: i += ver < 3 ? size : 4; return 0; case 0x0b: case 0x0c: case 0x11: case 0x25: case 0x29: return I[i++]; case 0x05: case 0x12: case 0x26: case 0x2a: i += 2; return v.getUint16(i - 2, true);
        case 0x07: case 0x14: case 0x20: i += 8; return v.getUint32(i - 8, true); case 0x0d: case 0x0f: case 0x15: case 0x1a: case 0x1b: case 0x22: case 0x23: return ul(I);
        case 0x08: while (I[i++]); return 0; case 0x0a: n = I[i++]; i += n; return 0; case 0x03: n = v.getUint16(i, true); i += 2 + n; return 0; case 0x04: n = v.getUint32(i, true); i += 4 + n; return 0;
        case 0x09: case 0x18: n = ul(I); i += n; return 0; case 0x19: return 1; case 0x21: return k; case 0x1e: i += 16; return 0; case 0x27: case 0x2b: i += 3; return 0; case 0x28: case 0x2c: i += 4; return 0;
      }
      throw new Error('form ' + f);
    }
    while (i + 11 < I.length) {
      var len = v.getUint32(i, true), end = i + 4 + len, ver = v.getUint16(i + 4, true), t, size; i += 6;
      if (ver > 4) { var kind = I[i++]; size = I[i++]; t = abbrevs(v.getUint32(i, true)); i += 4; if (kind > 3) i += 8; } else { t = abbrevs(v.getUint32(i, true)); i += 4; size = I[i++]; }
      var depth = 0, names = null, base = 0;
      while (i < end) {
        var c = ul(I); if (!c) { depth--; continue; } var d = t[c]; if (!d) break; var x = {}, isAddr = false;
        d.list.forEach(function (a) { var y = value(a[1], a[2], size, ver); x[a[0]] = y; if (a[0] === 0x12) isAddr = a[1] === 1; });
        if (d.tag === 0x11) { names = tables[x[0x10] || 0]; base = x[0x11] || 0; }
        if (d.tag === 0x1d && names) {
          var f = names[x[0x58]] || '', l = x[0x59] || 0;
          if (x[0x12] !== undefined) calls.push([x[0x11], isAddr ? x[0x12] : x[0x11] + x[0x12], f, l, depth]);
          else if (x[0x55] !== undefined && rv && ver < 5) for (var o = x[0x55], b0 = base; o + 8 <= R.length; o += 8) { var lo = rv.getUint32(o, true), hi = rv.getUint32(o + 4, true); if (!lo && !hi) break; if (lo === 0xffffffff) { b0 = hi; continue; } calls.push([b0 + lo, b0 + hi, f, l, depth]); }
        }
        if (d.kids) depth++;
      }
      i = end;
    }
  }
  return function (offset, wanted) {
    var a = offset - code;
    for (var i = 0; i < seqs.length; i++) if (a >= seqs[i][0] && a < seqs[i][1]) {
      var best = null, exact = null;
      for (var j = seqs[i][2]; j < seqs[i][3]; j++) { if (rows[j][0] > a) break; if (rows[j][2] > 0) { exact = rows[j]; if (!wanted || wanted(rows[j][1])) best = rows[j]; } }
      if (exact && exact === best) return { file: best[1], line: best[2] };
      var hit = null; calls.forEach(function (c) { if (a >= c[0] && a < c[1] && c[3] > 0 && (!wanted || wanted(c[2])) && (!hit || c[4] > hit[4])) hit = c; });
      if (hit) return { file: hit[2], line: hit[3] };
      if (best) return { file: best[1], line: best[2] };
    }
    return null;
  };
}
// The lines of the user's own file for a JavaScript error (or stack text) that came out of the module: [{ fn, line }]
function trapLines(error, find, wanted) {
  var out = [];
  String(error && error.stack || error || '').split('\n').forEach(function (l) {
    var m = /^\s*at (?:(.*?) \()?.*wasm-function\[\d+\]:0x([0-9a-f]+)/.exec(l); if (!m || !find) return;
    var hit = find(parseInt(m[2], 16), wanted); if (hit) out.push({ fn: (m[1] || '').replace(/^.*\.wasm\./, ''), line: hit.line, file: hit.file });
  });
  return out;
}

// ---- reads a .tgz (gzip + tar) into a tree { dir: { file: Uint8Array } }; pick(name) may answer a new path or '' to leave the file out ----
async function untar(response, pick, zipped) {
  var b = new Uint8Array(await (zipped === false ? response : new Response(response.body.pipeThrough(new DecompressionStream('gzip')))).arrayBuffer()), dec = new TextDecoder(), o = 0, root = {}, long = '';
  function str(at, n) { var e = at; while (e < at + n && b[e]) e++; return dec.decode(b.subarray(at, e)); }
  while (o + 512 <= b.length && b[o]) {
    var size = parseInt(str(o + 124, 12).trim() || '0', 8), type = String.fromCharCode(b[o + 156]), pre = str(o + 257, 5) === 'ustar' ? str(o + 345, 155) : '', name = long || (pre ? pre + '/' : '') + str(o, 100), data = b.subarray(o + 512, o + 512 + size);
    o += 512 + Math.ceil(size / 512) * 512;
    if (type === 'x') { var m = /\d+ path=(.*)\n/.exec(dec.decode(data)); if (m) long = m[1]; continue; }
    if (type === 'L') { long = dec.decode(data).replace(/\0.*$/, ''); continue; }
    if (type === 'g') continue;
    long = '';
    if (type !== '0' && type !== '\0') continue;
    var to = pick ? pick(name) : name; if (!to) continue;
    var p = to.split('/'), last = p.pop(), d = root; p.forEach(function (x) { if (x) d = d[x] = d[x] || {}; }); d[last] = data;
  }
  return root;
}

function language(env) {
  var CPP = 'cpp' === 'cpp', MAIN = CPP ? 'main.cpp' : 'main.c', clang, sys = null, extra = {}, core = env.url('gen/llvm.core.wasm.br');
  var CHECKS = ['-fsanitize=integer-divide-by-zero,bounds,null,return,unreachable,vla-bound', '-fno-sanitize-recover=all'];
  var BASE = ['-O1', '-gline-tables-only', '-gdwarf-4', '-fwrapv', '-fno-strict-aliasing', '-ftrivial-auto-var-init=zero', '-fno-color-diagnostics', '-ferror-limit=6', '-fno-caret-diagnostics'];
  var WARN = ['-Wall', '-Wno-unused', '-Wno-sign-compare', '-Wno-parentheses', '-Wno-unused-result', '-Wno-missing-braces'];
  var EH = ['-fwasm-exceptions', '-mllvm', '-wasm-use-legacy-eh=false', '-nostdinc++', '-isystem', '/sys/include/wasm32-wasip1/eh/c++/v1', '-D_LIBCPP_HARDENING_MODE=_LIBCPP_HARDENING_MODE_EXTENSIVE'], SYS = ['--target=wasm32-wasip1', '--sysroot=/sys'];
  // Every program may use the whole usual library, also when it forgot an #include; compiled once in advance, that makes the runs quick
  var HEADS = 'algorithm array bitset cassert cctype cerrno cfloat chrono climits cmath complex cstdint cstdio cstdlib cstring ctime deque exception fstream functional iomanip iostream iterator limits list map memory numeric optional queue random ranges regex set sstream stack stdexcept string string_view tuple type_traits unordered_map unordered_set utility variant vector'.split(' ');
  var pre = null, preKey = env.url('#std.pch');
  // The bundle copies the whole output file for every few kilobytes written. Its stream class is not exported, so it is caught when the first one is
  // stored in a table, and gets a write method that grows in steps (6 s -> 1 s for a typical program).
  function fastWrites() {
    var set = Map.prototype.set;
    Map.prototype.set = function (k, v) {
      if (v && v.file && typeof v.offset === 'bigint' && typeof v.write === 'function') {
        Map.prototype.set = set;
        Object.getPrototypeOf(v).write = function (c) {
          var f = this.file, o = Number(this.offset), end = o + c.length, d = f.data;
          if (!f.room || f.room.buffer !== d.buffer || end > f.room.length) { f.room = new Uint8Array(Math.max(end, d.length * 2, 65536)); f.room.set(d); d = f.room.subarray(0, d.length); }
          if (end > d.length) d = f.room.subarray(0, end);
          d.set(c, o); f.data = d; this.offset += BigInt(c.length);
        };
      }
      return set.call(this, k, v);
    };
  }

  // one call of the compiler; answers { files } or { code, text }
  async function call(args, files) {
    var text = '', d = new TextDecoder(), add = function (b) { if (b) text += d.decode(b, { stream: true }); };
    try { return { files: await clang.runClang(args, files, { stdout: add, stderr: add, decodeASCII: false }), text: text }; }
    catch (e) { if (typeof e.code !== 'number' || !e.files) throw e; return { code: e.code || 1, text: text }; }
  }
  function heads() { return HEADS.map(function (h) { return '#include <' + h + '>\n'; }).join(''); }
  async function precompile() {
    var r = await call(['clang++', '-x', 'c++-header', 'std.h', '-o', 'std.pch', '-std=gnu++20'].concat(SYS, EH, BASE, CHECKS), tree({ 'std.h': heads() }));
    if (r.code) throw new Error('The C++ headers could not be prepared: ' + r.text);
    env.keep(preKey, r.files['std.pch'].slice());
    return r.files['std.pch'];
  }
  function tree(more) { var t = {}; if (sys) { t.sys = sys; t.extra = { bits: { 'stdc++.h': '#include "/std.h"\n' } }; } for (var k in more) t[k] = more[k]; return t; }
  // the libraries' own chatter is useless for the reader: keep the messages about the program; an error inside a library header is shown at the user's line that led to it
  function tidy(t) {
    t = t.replace(/^(clang(\+\+)?|wasm-ld): error: linker command failed.*\n?/mg, '').replace(/^\d+ (warning|error)s?( and \d+ errors?)? generated\.\n?/mg, '').replace(/^fatal error: too many errors.*\n?/mg, '').replace(/^In file included from .*\n?/mg, '')
      .replace(/wasm-ld: error: \S+: undefined symbol: main\b.*/g, 'error: the program has no main function').replace(/wasm-ld: error: [^\s:]*\.o: /g, 'error: ').replace(/\/sys\/include\/wasm32-wasip1\/(eh\/c\+\+\/v1\/)?/g, '<library>/').replace(/std::__2::/g, 'std::').trim();
    var blocks = []; t.split('\n').forEach(function (l) { if (!blocks.length || /^\S+?:(\d+:\d+:)? (fatal )?(error|warning): /.test(l)) blocks.push([l]); else blocks[blocks.length - 1].push(l); });
    return blocks.map(function (k) {
      var m = /^(<library>\S*?): ((?:fatal )?(?:error|warning): .*)$/.exec(k[0]); if (!m) return k.slice(0, 12).join('\n');
      var mine = k.slice(1).filter(function (l) { return l.indexOf(MAIN + ':') === 0; });
      return mine.length ? mine[mine.length - 1].replace(/: note: .*/, '') + ': ' + m[2] + '  [in the library, ' + m[1] + ', called from this line]' : k.slice(0, 6).join('\n');
    }).join('\n');
  }
  return {
    load: async function () {
      env.shareWasm();
      // the bundle wraps its downloads, so its four modules arrive without a URL, always in the same order: number them to keep them for the next worker
      var stream = WebAssembly.compileStreaming, fetch1 = self.fetch, count = 0;
      self.fetch = function (u, o) { return env.kept(core + '#0') && String(u && u.href || u) === core ? Promise.resolve(new Response(new Uint8Array(0))) : fetch1(u, o); };
      WebAssembly.compileStreaming = async function (s, o) { var r = await s; if (r.url) return stream(r, o); var key = core + '#' + count++; if (env.kept(key)) return env.kept(key); var m = await stream(r, o); env.keep(key, m); return m; };
      fastWrites();
      clang = await import(env.url('gen/bundle.js'));
      var jobs = [clang.runClang(null, {}, { fetchProgress: function () {} })];
      if (CPP) jobs.push(env.get('sysroot.tgz').then(function (r) {
        return untar(r, function (n) {
          var m = /^package\/(include\/wasm32-wasip1\/.*|lib\/wasm32-wasip1\/.*)$/.exec(n);
          return m && !/\/noeh\/|\/__cxx03\/|\/experimental\/|modulemap$|\.imp$/.test(n) ? m[1] : '';
        });
      }).then(function (t) {                                                       // a wrong index into a vector shall say so instead of only stopping
        var v1 = t.include['wasm32-wasip1'].eh['c++'].v1, name = '__assertion_handler';
        v1[name] = new TextEncoder().encode(new TextDecoder().decode(v1[name]).replace(/_LIBCPP_VERBOSE_TRAP\(message\)/g, '_LIBCPP_VERBOSE_ABORT("%s", message)'));
        sys = t;
      }));
      await Promise.all(jobs);
      extra = await prepare();
      if (CPP) { pre = env.kept(preKey) ? Promise.resolve(env.kept(preKey)) : new Promise(function (r) { setTimeout(r, 30); }).then(precompile); pre.catch(function () {}); }     // goes on in the background after load()
      return (CPP ? 'C++20' : 'C17') + ' (Clang 22)';
    },
    run: async function (code, input, io) {
      var t0 = performance.now(), src = {}, args, r; src[MAIN] = code;
      Object.assign(src, extra);
      if (CPP) { src['std.pch'] = await pre; src['std.h'] = heads(); io.begin(true); }
      args = CPP ? ['clang++', '-include-pch', 'std.pch', MAIN, 'rt.o', 'rtpp.o', '-std=gnu++20', '-I/extra'].concat(SYS, EH, ['-L/sys/lib/wasm32-wasip1/eh', '-lunwind', '-Wl,--wrap=__main_void', '-Wl,--wrap=__cxa_throw']) : ['clang', MAIN, 'rt.o', '-std=gnu17', '-lm'];
      r = await call(args.concat(BASE, WARN, CHECKS, ['-Wl,-z,stack-size=4194304', '-Wl,--stack-first', '-o', 'main.wasm']), tree(src));
      if (r.code) return io.bad(tidy(r.text) || 'The compiler stopped with code ' + r.code);
      var bytes = r.files['main.wasm'], module = await WebAssembly.compile(bytes), more = { buildMs: Math.round(performance.now() - t0) }, thrown = '', find;
      if (r.text) io.err(tidy(r.text) + '\n');
      var wasi = new Wasi({ args: ['main'], stdin: input, stdout: function (b) { io.outBytes(b); }, stderr: function (b) { io.errBytes(b); } });
      var instance = await WebAssembly.instantiate(module, { wasi_snapshot_preview1: wasi.imports, genesis: { thrown: function () { Error.stackTraceLimit = 40; thrown = new Error('x').stack; } } });
      function where(e) { try { find = find || wasmLines(bytes); return trapLines(e, find, function (f) { return f.slice(-MAIN.length) === MAIN; }).filter(function (x, i, a) { return !i || x.line !== a[i - 1].line; }).slice(0, 8).map(function (x) { return '    at ' + MAIN + ':' + x.line + (x.fn ? ' in ' + x.fn.replace(/^__original_main$|^__main_\w+$/, 'main').replace(/std::__2::/g, 'std::').replace(/, std::allocator<[^<>]*>/g, '') : ''); }).join('\n'); } catch (x) { return ''; } }
      io.begin(); Error.stackTraceLimit = 60;
      try {
        var exit = wasi.start(instance);
        if (exit === 253 && thrown) return io.bad(io.errText() + where(thrown), more);
        if (exit) return io.bad(io.errText() + (/runtime error:/.test(io.errText()) ? '' : 'The program ended with exit code ' + exit), more);
      } catch (e) {
        if (io.flooded) throw e;
        var said = io.errText(), hard = /^\S+:\d+: libc\+\+ Hardening assertion .*? failed: (.*)$/m;
        if (hard.test(said)) return io.bad(said.replace(hard, 'runtime error: $1').trim() + '\n' + where(e), more);
        var msg = String(e && e.message || e), text = /call stack|recursion/i.test(msg) ? 'runtime error: stack overflow (endless recursion?)' : /out of bounds/.test(msg) ? 'runtime error: access to memory outside of the program (wrong pointer or index, or too deep recursion)' : /unreachable/.test(msg) ? 'runtime error: the program was aborted' : 'runtime error: ' + msg;
        return io.bad(said + text + '\n' + where(e), more);
      }
      return Object.assign(io.good(), more);
    }
  };
  // compiles the small helper runtime once per worker
  async function prepare() {
    var out = {}, r = await call(['clang', '-c', 'rt.c', '-O1', '-std=gnu17', '-o', 'rt.o'].concat(CPP ? SYS : []), tree({ 'rt.c': "// Small runtime of our own: turns undefined behaviour into \"main.c:5:12: runtime error: division by zero\"\n#include <stdio.h>\n#include <stdlib.h>\n#include <stdint.h>\ntypedef struct { const char *file; uint32_t line, col; } Loc;\ntypedef struct { uint16_t kind, info; char name[1]; } Type;\ntypedef struct { Loc loc; const Type *a, *b; } Data;\ntypedef struct { Loc loc; const Type *type; uint8_t align, kind; } Mismatch;\nstatic _Noreturn void stop(const Loc *l, const char *what) {\n  fflush(stdout);\n  fprintf(stderr, \"%s:%u:%u: runtime error: %s\\n\", l->file, (unsigned)l->line, (unsigned)l->col, what);\n  _Exit(1);\n}\nstatic long long value(const Type *t, uintptr_t v) {\n  unsigned bits = 1u << (t->info >> 1);\n  if (bits > 32) return *(long long *)v;\n  return (t->info & 1) ? (long long)(int32_t)v : (long long)(uint32_t)v;\n}\n#define BOTH(name, args, body) _Noreturn void __ubsan_handle_##name args body _Noreturn void __ubsan_handle_##name##_abort args body\nBOTH(divrem_overflow, (Data *d, uintptr_t l, uintptr_t r), { stop(&d->loc, value(d->a, r) == 0 ? \"division by zero\" : \"division result does not fit into the type\"); })\nBOTH(out_of_bounds, (Data *d, uintptr_t i), { char t[200]; snprintf(t, sizeof t, \"index %lld is outside of the array of type %.120s\", value(d->b, i), d->a->name); stop(&d->loc, t); })\nBOTH(type_mismatch_v1, (Mismatch *d, uintptr_t p), { char t[200]; snprintf(t, sizeof t, p ? \"wrong pointer for type %.120s\" : \"use of a null pointer of type %.120s\", d->type->name); stop(&d->loc, t); })\nBOTH(vla_bound_not_positive, (Data *d, uintptr_t v), { stop(&d->loc, \"the length of the array must be greater than 0\"); })\n_Noreturn void __ubsan_handle_missing_return(Loc *l) { stop(l, \"the function reached its end without returning a value\"); }\n_Noreturn void __ubsan_handle_builtin_unreachable(Loc *l) { stop(l, \"unreachable code was reached\"); }\n" }));
    if (r.code) throw new Error(r.text); out['rt.o'] = r.files['rt.o'];
    if (CPP) { r = await call(['clang++', '-c', 'rt.cpp', '-O1', '-std=gnu++20', '-o', 'rtpp.o'].concat(SYS, EH), tree({ 'rt.cpp': "// Small runtime of our own: names an exception that nobody caught and tells JavaScript where exceptions are thrown\n#include <cstdio>\n#include <cstdlib>\n#include <cxxabi.h>\n#include <exception>\n#include <iostream>\n#include <new>\n#include <typeinfo>\nextern \"C\" {\n__attribute__((import_module(\"genesis\"), import_name(\"thrown\"))) void genesis_thrown();\nint __real___main_void();\n[[noreturn]] void __real___cxa_throw(void *, std::type_info *, void (*)(void *));\n[[noreturn]] void __wrap___cxa_throw(void *a, std::type_info *b, void (*c)(void *)) { genesis_thrown(); __real___cxa_throw(a, b, c); }\n}\nstatic void tell(const char *what) {\n  int bad = 0; const std::type_info *t = abi::__cxa_current_exception_type();\n  char *n = t ? abi::__cxa_demangle(t->name(), nullptr, nullptr, &bad) : nullptr;\n  std::cout.flush(); std::fflush(stdout);\n  std::fprintf(stderr, \"uncaught exception of type %s%s%s\\n\", n ? n : \"unknown\", what ? \": \" : \"\", what ? what : \"\");\n  std::_Exit(253);\n}\nextern \"C\" int __wrap___main_void() {\n  try { return __real___main_void(); }\n  catch (const std::exception &e) { tell(e.what()); }\n  catch (const std::string &s) { tell(s.c_str()); }\n  catch (const char *s) { tell(s); }\n  catch (int n) { char t[20]; std::snprintf(t, sizeof t, \"%d\", n); tell(t); }\n  catch (...) { tell(nullptr); }\n  return 1;\n}\n" })); if (r.code) throw new Error(r.text); out['rtpp.o'] = r.files['rtpp.o']; }
    return out;
  }
}


})();
