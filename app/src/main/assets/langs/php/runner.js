/*
 * runner.js for "php" (PHP).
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
var ID = 'php';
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
      ready.then(function (info) { say({ t: 'loaded', info: info }); }, function (x) { say({ t: 'loadfail', text: 'The runtime for PHP could not be loaded: ' + (x && x.message || x) }); });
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

// ------------------------------------------------------------------------------------------------ PHP
// Some libraries ask for a page although they only compute. This is an empty one for the worker; it can do nothing.
function fakePage() {
  function el(tag) { var e = { tagName: String(tag || '').toUpperCase(), style: {}, children: [], childNodes: [], classList: { add: function () {}, remove: function () {}, contains: function () { return false; } }, attributes: {}, nodeType: 1, innerHTML: '', textContent: '' };
    ['addEventListener', 'removeEventListener', 'setAttribute', 'removeAttribute', 'focus', 'blur', 'click', 'remove'].forEach(function (k) { e[k] = function () {}; });
    e.appendChild = e.insertBefore = e.removeChild = function (c) { return c; }; e.getAttribute = e.getContext = e.querySelector = e.closest = function () { return null; }; e.querySelectorAll = e.getElementsByTagName = function () { return []; }; e.getBoundingClientRect = function () { return { left: 0, top: 0, width: 0, height: 0 }; }; e.cloneNode = function () { return el(tag); }; return e; }
  var d = el('#document'); d.nodeType = 9; d.body = el('body'); d.head = el('head'); d.documentElement = el('html'); d.styleSheets = []; d.title = ''; d.hidden = false; d.visibilityState = 'visible'; d.readyState = 'complete'; d.cookie = ''; d.location = self.location; d.currentScript = null;
  d.createElement = el; d.createElementNS = function (n, t) { return el(t); }; d.createTextNode = function (t) { return { nodeType: 3, data: t, textContent: t }; }; d.createDocumentFragment = function () { return el('fragment'); }; d.getElementById = function () { return null; }; d.implementation = { createHTMLDocument: function () { return d; } };
  self.document = d; self.window = self;
}

// PHP = the command line version of PHP 8.5 with mbstring. Every run gets a fresh copy of the program, so nothing is left over from the run before.
function language(env) {
  var make, files = {}, spare = null, version = '';
  self.addEventListener('unhandledrejection', function (e) { if (/ExitStatus/.test(String(e.reason && e.reason.name))) e.preventDefault(); });
  var INI = ['extension=/lib/php8.5-mbstring.so', 'display_errors=stderr', 'display_startup_errors=0', 'log_errors=0', 'html_errors=0', 'error_reporting=E_ALL', 'max_execution_time=0', 'memory_limit=128M', 'fatal_error_backtraces=0', 'precision=14', 'date.timezone=UTC', 'zend.assertions=1', 'assert.exception=1', 'default_charset=UTF-8'].join('\n') + '\n';
  function Pipe(to) { this.b = new Uint8Array(8192); this.n = 0; this.to = to; }                     // collects single bytes
  Pipe.prototype.put = function (c) { if (c === null || c === undefined) return; this.b[this.n++] = c; if (this.n === this.b.length) this.flush(); };
  Pipe.prototype.flush = function () { if (!this.n) return; var part = this.b.slice(0, this.n); this.n = 0; if (this.io) this.io[this.to](part); };
  async function fresh() {
    var box = { input: new Uint8Array(0), at: 0, out: new Pipe('outBytes'), err: new Pipe('errBytes') };
    box.php = await make({
      stdin: function () { return box.at < box.input.length ? box.input[box.at++] : null; }, stdout: function (c) { box.out.put(c); }, stderr: function (c) { box.err.put(c); },
      print: function () {}, printErr: function (t) { if (box.err.io) box.err.io.err(t + '\n'); }, locateFile: function (p) { return p === 'libxml2.so' ? 'data:,' : /\.so$/.test(p) ? env.url('mbstring/' + p.replace(/^.*\//, '')) : env.url('cli/' + p); }, noInitialRun: true,
      // readline() asks this list instead of standard input; it hands out the next line of the same input
      inputDataQueue: new Proxy([], { get: function (t, k) {
        if (k === 'length') return 1; if (k !== 'shift') return t[k];
        return function () { if (box.at >= box.input.length) return null; var end = box.input.indexOf(10, box.at); if (end < 0) end = box.input.length; var l = new TextDecoder().decode(box.input.subarray(box.at, end)); box.at = end + 1; return l; };
      } })
    });
    var FS = box.php.FS; if (!FS.analyzePath('/lib').exists) FS.mkdir('/lib'); FS.mkdir('/app');
    for (var n in files) FS.writeFile('/lib/' + n, files[n]);
    FS.writeFile('/php.ini', INI); FS.chdir('/app');
    return box;
  }
  function tidy(t) { return t.replace(/^munmap\(\) failed: .*$/gm, '').replace(/ in \/app\/main\.php/g, ' in main.php').replace(/\/app\/main\.php/g, 'main.php').replace(/^\s*\n/gm, '').replace(/Allowed memory size of \d+ bytes exhausted.*(?= in main)/, 'Allowed memory size exhausted (128 MB): an endless recursion or a list that grows without end'); }
  function next() { spare = fresh(); spare.catch(function () {}); return spare; }
  async function main(box, args) {
    var php = box.php, all = ['php', '-c', '/php.ini'].concat(args).map(function (a) { var n = php.lengthBytesUTF8(a) + 1, p = php._malloc(n); php.stringToUTF8(a, p, n); return p; }), v = php._malloc(4 * (all.length + 1));
    all.concat(0).forEach(function (p, i) { php.setValue(v + 4 * i, p, '*'); });
    try { return await php.ccall('wasm_sapi_cli_main', 'number', ['number', 'number'], [all.length, v], { async: true }); }
    catch (e) { if (e && typeof e.status === 'number') return e.status; throw e; }
    finally { box.out.flush(); box.err.flush(); }
  }
  return {
    load: async function () {
      env.shareWasm(); fakePage();                                                 // the "web" build asks for a page
      make = (await import(env.url('cli/php8.5-cli-web.mjs'))).default;
      files = { 'php8.5-mbstring.so': await env.bytes('mbstring/php8.5-mbstring.so') };
      var box = await next(), text = ''; box.out.io = { outBytes: function (b) { text += new TextDecoder().decode(b); } }; box.err.io = { errBytes: function (b) { text += new TextDecoder().decode(b); }, err: function (t) { text += t; } };
      await main(box, ['-r', 'echo PHP_VERSION, " ", extension_loaded("mbstring") ? "mbstring" : "without mbstring";']);
      version = text; await next();
      return 'PHP ' + version;
    },
    run: async function (code, input, io) {
      if (!/<\?(php|=)/i.test(code)) code = '<?php ' + code;
      var box = await (spare || next()); spare = null;
      box.input = new TextEncoder().encode(input); box.out.io = io; box.err.io = io; box.php.FS.writeFile('/app/main.php', code);
      io.begin(); var exit;
      try { exit = await main(box, ['-f', '/app/main.php']); }
      catch (e) { if (io.flooded) throw e; return io.bad(tidy(io.errText()) + (e instanceof RangeError ? 'PHP Fatal error: a function calls itself without end (stack overflow)' : e && e.message || e)); }
      finally { next(); }
      var said = tidy(io.errText());
      if (exit) return io.bad(said || 'The program ended with exit code ' + exit);
      var r = io.good(); r.warn = said || undefined; return r;
    }
  };
}

})();
