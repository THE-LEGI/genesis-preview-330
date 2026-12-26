/*
 * runner.js for "go" (Go).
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
var ID = 'go';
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
      ready.then(function (info) { say({ t: 'loaded', info: info }); }, function (x) { say({ t: 'loadfail', text: 'The runtime for Go could not be loaded: ' + (x && x.message || x) }); });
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

// ------------------------------------------------------------------------------------------------ Go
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

// Go = the real Go 1.26 compiler and linker (built for WASI); the finished program is again a WASI program.
function language(env) {
  var TOOLS = 'tools/package/bin/', STD = 'std/package/pkg/', root, libs = {}, dec = new TextDecoder(), enc = new TextEncoder(), count = 0;
  // names of the packages that a library archive imports: from the "autolib" block of its Go object
  function importsOf(b) {
    var at = 8, dv = new DataView(b.buffer, b.byteOffset, b.byteLength);
    while (at + 60 <= b.length) {
      var name = dec.decode(b.subarray(at, at + 16)).trim(), size = parseInt(dec.decode(b.subarray(at + 48, at + 58)), 10), p = at + 60;
      if (name === '_go_.o') {
        while (!(b[p] === 0 && b[p + 1] === 103 && b[p + 2] === 111 && b[p + 6] === 108 && b[p + 7] === 100)) p++;   // "\0go120ld"
        var from = dv.getUint32(p + 20, true), to = dv.getUint32(p + 24, true), out = [];
        for (var i = from; i < to; i += 16) { var n = dv.getUint32(p + i, true), o = dv.getUint32(p + i + 4, true); out.push(dec.decode(b.subarray(p + o, p + o + n))); }
        return out;
      }
      at += 60 + size + (size & 1);
    }
    return [];
  }
  function lib(name) {
    if (!libs[name]) libs[name] = (async function () {
      var b;
      try { b = await env.bytes(STD + name + '.a'); } catch (e) { delete libs[name]; throw new Error(name); }
      root.put('/std/' + name + '.a', b);
      await Promise.all(importsOf(b).map(function (n) { return n === 'unsafe' ? null : lib(n); }));
      return name;
    })();
    return libs[name];
  }
  async function tool(name, args, io) {
    var module = await env.module(TOOLS + name + '.wasm'), said = [], d = new TextDecoder();
    function take(b) { said.push(d.decode(b, { stream: true })); }
    var w = new Wasi({ root: root.root, args: [name].concat(args), env: { PWD: '/w', GOOS: 'wasip1', GOARCH: 'wasm', GOROOT: '/go', GOGC: '400', HOME: '/w', TMPDIR: '/tmp' }, preopens: ['/'], stdout: take, stderr: take });
    var code = w.start(await WebAssembly.instantiate(module, { wasi_snapshot_preview1: w.imports }));
    return { code: code, text: said.join('') };
  }
  // imports of the program, and names that it uses without importing them
  function importsIn(code) {
    var t = code.replace(/\/\*[\s\S]*?\*\/|\/\/.*|`[^`]*`/g, function (m) { return m[0] === '`' ? m : ' '; }), out = [], m, re = /^\s*import\s*(?:\(([^)]*)\)|(?:[\w.]+\s+)?"([^"]+)")/gm;
    while ((m = re.exec(t))) { if (m[2]) out.push(m[2]); else (m[1].match(/"([^"]+)"/g) || []).forEach(function (s) { out.push(s.slice(1, -1)); }); }
    return out.filter(function (n, i) { return n !== 'unsafe' && n !== 'C' && out.indexOf(n) === i; });
  }
  async function build(code) {
    var wanted = importsIn(code), missing = [];
    await Promise.all(['runtime', 'fmt'].concat(wanted).map(function (n) { return lib(n).catch(function () { missing.push(n); }); }));
    root.mkdir('/tmp'); root.put('/w/main.go', enc.encode(code));
    root.put('/w/importcfg', enc.encode(wanted.filter(function (n) { return missing.indexOf(n) < 0; }).map(function (n) { return 'packagefile ' + n + '=/std/' + n + '.a\n'; }).join('')));
    var t0 = performance.now(), r = await tool('compile', ['-o', '/w/main.a', '-p', 'main', '-complete', '-lang=go1.26', '-c=1', '-trimpath', '/w=>', '-importcfg', '/w/importcfg', '-pack', 'main.go']), times = { compileMs: Math.round(performance.now() - t0) };
    if (r.code) return { bad: r.text.replace(/^\.?\/?(w\/)?main\.go:/gm, 'main.go:').replace(/could not import (\S+) \(.*\)/g, function (m, n) { return 'package ' + n + ' does not exist here (only the standard library is available)'; }) };
    t0 = performance.now(); var all = {};
    (function add(names) { names.forEach(function (n) { if (n === 'unsafe' || all[n]) return; all[n] = 1; add(importsOf(root.read('/std/' + n + '.a'))); }); })(['runtime'].concat(importsOf(root.read('/w/main.a'))));
    root.put('/w/importcfg.link', enc.encode(Object.keys(all).map(function (n) { return 'packagefile ' + n + '=/std/' + n + '.a\n'; }).join('') + 'packagefile main=/w/main.a\n'));
    r = await tool('link', ['-o', '/w/main.wasm', '-importcfg', '/w/importcfg.link', '-buildmode=exe', '-w', '-buildid=', '/w/main.a']); times.linkMs = Math.round(performance.now() - t0);
    if (r.code) return { bad: r.text.replace(/^.*: relocation target /gm, 'missing: ').replace(/function main is undeclared in the main package/, 'function main is missing: a program needs func main()') };
    return { wasm: root.read('/w/main.wasm').slice(), times: times };
  }
  return {
    load: async function () {
      root = new Wasi({});
      await Promise.all([env.module(TOOLS + 'compile.wasm'), env.module(TOOLS + 'link.wasm'), lib('runtime'), lib('fmt'), lib('os'), lib('bufio'), lib('strings')]);
      return 'Go 1.26.5';
    },
    run: async function (code, input, io) {
      if (!/^\s*package\s+\w+/m.test(code)) code = 'package main;' + code;
      var b = await build(code);
      if (b.bad !== undefined) return io.bad(b.bad.replace(/^(main\.go:(\d+):\d+: .*)$/gm, function (m, l, n) { return l + '\n    ' + (code.split('\n')[n - 1] || '').trim(); }));
      var t0 = performance.now(), m = await WebAssembly.compile(b.wasm); b.times.size = b.wasm.length;
      var w = new Wasi({ args: ['main'], env: { PWD: '/', GOTRACEBACK: 'single' }, stdin: input, preopens: ['/'], stdout: function (x) { io.outBytes(x); }, stderr: function (x) { io.errBytes(x); } });
      var inst = await WebAssembly.instantiate(m, { wasi_snapshot_preview1: w.imports }); b.times.startMs = Math.round(performance.now() - t0);
      io.begin(); var exit;
      try { exit = w.start(inst); } catch (e) {
        if (io.flooded) throw e;
        if (e instanceof RangeError) { var deep = /at main\.([\w.()*]+) \(wasm/.exec(e.stack), n = deep && code.split('\n').findIndex(function (l) { return new RegExp('^func\\s+(\\([^)]*\\)\\s*)?' + deep[1].split('.').pop().replace(/\W/g, '') + '\\b').test(l); }) + 1; return io.bad(io.errText() + 'fatal error: stack overflow: ' + (deep ? 'the function ' + deep[1] + (n ? ' (main.go:' + n + ')' : '') : 'a function') + ' calls itself without end. A recursion needs an end condition.', b.times); }
        return io.bad(io.errText() + (e && e.message || e), b.times);
      }
      if (exit) return io.bad(io.errText().replace(/^\t(?!main\.go)\S+\/(\S+?:\d+).*$/gm, '\t$1').replace(/ \+0x[0-9a-f]+$/gm, '').replace(/\n?goroutine 1 (gp=\S+ m=\S+ (mp=\S+ )?)?\[running\]:/, '').replace(/\nexit status \d+\s*$/, '') || 'The program ended with exit code ' + exit, b.times);
      return Object.assign(io.good(), b.times);
    }
  };
}

})();
