/*
 * runner.js for "csharp" (C#).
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
var ID = 'csharp';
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
      ready.then(function (info) { say({ t: 'loaded', info: info }); }, function (x) { say({ t: 'loadfail', text: 'The runtime for C# could not be loaded: ' + (x && x.message || x) }); });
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

// ------------------------------------------------------------------------------------------------ C#
// C# = the full .NET 10 class library on Mono plus the Roslyn compiler, both in WebAssembly. Console.ReadLine() and Console.In read the input, Console.WriteLine() prints.
function language(env) {
  var LEAVE_OUT = /^(Microsoft\.AspNetCore\.|Microsoft\.Extensions\.|Microsoft\.JSInterop|Microsoft\.Net\.Http|Microsoft\.Win32|Npgsql|System\.Security\.Cryptography\.(Pkcs|Xml)|System\.Data\.|System\.Diagnostics\.EventLog|System\.ServiceProcess|System\.DirectoryServices|Microsoft\.VisualBasic|WindowsBase)/;
  var NEEDED = /^(Microsoft\.Extensions\.(Hosting|Hosting\.Abstractions|DependencyInjection|DependencyInjection\.Abstractions|Logging|Logging\.Abstractions|Features|Options|Primitives|Configuration\.Abstractions|FileProviders\.Abstractions|Diagnostics\.Abstractions)|Npgsql|System\.Data\.Common|Microsoft\.AspNetCore\.(Hosting\.Server\.Abstractions|Http\.Abstractions|Http\.Features))\.dll$/;
  var DEFINES = ['TRACE', 'NET', 'NETCOREAPP', 'NET10_0'].concat([5, 6, 7, 8, 9, 10].map(function (v) { return 'NET' + v + '_0_OR_GREATER'; }));
  var host, FS, api, io = null, count = 0, exited = null, fatal = '', logError = console.error;
  console.error = function () { var t = [].join.call(arguments, ' '); if (io && fatal.length < 4000) fatal += t + '\n'; if (!io) logError.apply(console, arguments); };   // Mono writes its last words there
  function read(name) { try { return FS.readFile('/app/' + name, { encoding: 'utf8' }); } catch (e) { return ''; } }
  function gone(name) { try { FS.unlink('/app/' + name); } catch (e) { /* not there */ } }
  function over_(x, code) {                                                       // the runtime itself gave up, e.g. on a stack overflow, which cannot be caught in .NET
    var deep = /at (?:[\w.]+\.)?(?:<.*?>g__)?([\w$]+)/.exec(fatal), r;
    if (/StackOverflow/.test(fatal)) r = x.bad('System.StackOverflowException: ' + (deep ? deep[1] : 'a method') + ' calls itself without end. A recursion needs an end condition.');
    else if (code === 0) r = x.good();
    else r = x.bad(x.errText() + (fatal || (typeof code === 'number' ? 'The program ended with exit code ' + code : code)));
    r.dead = true; return r;
  }
  return {
    load: async function () {
      env.shareWasm();
      var hidden = '';
      var manifest = await env.json('manifest.json');
      var boot = await import(env.url('_framework/dotnet.js'));
      api = await boot.dotnet.withModuleConfig({
        onExit: function (c) { if (exited) exited(c); },
        onConfigLoaded: function (c) { c.resources.assembly = c.resources.assembly.filter(function (a) { return !LEAVE_OUT.test(a.name) || NEEDED.test(a.name); }); }
      }).create();
      api.setModuleImports('bfwc', {
        stdout: function (t) { if (io) io.out(t); else hidden += t; }, stderr: function (t) { if (io) io.err(t); },
        listen: function () { return false; }, unlisten: function () {}, respondHead: function () {}, respondChunk: function () {}, respondEnd: function () {}, dial: async function () { return -1; }, send: function () {}, hangUp: function () {}
      });
      host = (await api.getAssemblyExports('Bfwc.DotnetHost')).Bfwc.Host.Exports; FS = api.Module.FS;
      // the time limit counts from the start of the program: the helper opens built.txt when compiling is over (its text output would arrive only at the end)
      var open = FS.open; FS.open = function (p) { if (io && /\/built\.txt$/.test(String(p))) io.begin(); return open.apply(FS, arguments); };
      // the reference assemblies for the compiler, and Roslyn itself for the helper below
      var pack = await env.bytes(manifest.references.netcore.pack), refs = []; FS.mkdirTree('/refs'); FS.mkdirTree('/roslyn'); FS.mkdirTree('/app');
      manifest.references.netcore.files.forEach(function (f) { FS.writeFile('/refs/' + f.name, pack.subarray(f.offset, f.offset + f.length)); refs.push('/refs/' + f.name); });
      await Promise.all(['Microsoft.CodeAnalysis.dll', 'Microsoft.CodeAnalysis.CSharp.dll'].map(async function (n) { FS.writeFile('/roslyn/' + n, await env.bytes('_framework/' + n)); refs.push('/roslyn/' + n); }));
      host.Init();
      var helper = env.kept('helper');
      if (helper) FS.writeFile('/app/genesis.dll', helper);
      else {
        FS.writeFile('/app/Genesis.cs', "// Compiles /app/Program.cs with Roslyn, runs it and names the source line of an exception. Exit codes: 0 good, 101 compiler errors, 102 exception, else the program's own.\nusing System; using System.Collections.Generic; using System.IO; using System.Linq; using System.Reflection; using System.Reflection.Metadata; using System.Runtime.Loader; using System.Text; using System.Threading.Tasks;\nusing Microsoft.CodeAnalysis; using Microsoft.CodeAnalysis.CSharp; using Microsoft.CodeAnalysis.CSharp.Syntax; using Microsoft.CodeAnalysis.Emit;\n\npublic static class Genesis {\n  const string Extra = @\"\nglobal using System; global using System.Collections.Generic; global using System.IO; global using System.Linq; global using System.Text; global using System.Threading; global using System.Threading.Tasks;\nclass Genesis__Exit : System.Exception {\n  public readonly int Code; Genesis__Exit(int c) { Code = c; }\n  public static void Now(int c) { throw new Genesis__Exit(c); }\n  public static System.ConsoleKeyInfo Key(bool hide = false) { return default(System.ConsoleKeyInfo); }\n}\";\n  static T Keep<T>(string name, Func<T> make) where T : class { var d = AppDomain.CurrentDomain; var v = d.GetData(name) as T; if (v == null) d.SetData(name, v = make()); return v; }\n\n  public static async Task<int> Main(string[] args) {\n    var parse = new CSharpParseOptions(LanguageVersion.CSharp14, DocumentationMode.None, SourceCodeKind.Regular, args[1].Split(','));\n    var refs = Keep(\"genesis.refs\", () => Directory.GetFiles(\"/refs\", \"*.dll\").Select(f => (MetadataReference)MetadataReference.CreateFromFile(f)).ToArray());\n    var extra = Keep(\"genesis.extra\", () => (SyntaxTree)CSharpSyntaxTree.ParseText(Extra, parse, \"Genesis.cs\", Encoding.UTF8));\n    var tree = CSharpSyntaxTree.ParseText(File.ReadAllText(\"/app/Program.cs\"), parse, \"Program.cs\", Encoding.UTF8);\n    var root = tree.GetRoot();\n    var calls = root.DescendantNodes().OfType<InvocationExpressionSyntax>().Where(i => i.Expression is MemberAccessExpressionSyntax m && (m.ToString() is \"Environment.Exit\" or \"System.Environment.Exit\" or \"Console.ReadKey\" or \"System.Console.ReadKey\")).ToArray();\n    if (calls.Length > 0) {\n      root = root.ReplaceNodes(calls, (o, n) => n.WithExpression(SyntaxFactory.ParseExpression(o.Expression.ToString().EndsWith(\"Exit\") ? \"Genesis__Exit.Now\" : \"Genesis__Exit.Key\").WithTriviaFrom(n.Expression)));\n      tree = CSharpSyntaxTree.Create((CSharpSyntaxNode)root, parse, \"Program.cs\", Encoding.UTF8);\n    }\n    var comp = CSharpCompilation.Create(args[0], new[] { tree, extra }, refs, new CSharpCompilationOptions(OutputKind.ConsoleApplication, optimizationLevel: OptimizationLevel.Debug, allowUnsafe: true, concurrentBuild: false, reportSuppressedDiagnostics: false));\n    var dll = new MemoryStream(); var pdb = new MemoryStream();\n    var made = comp.Emit(dll, pdb, options: new EmitOptions(debugInformationFormat: DebugInformationFormat.PortablePdb));\n    if (!made.Success) {\n      var said = new StringBuilder();\n      foreach (var d in made.Diagnostics.Where(d => d.Severity == DiagnosticSeverity.Error).OrderBy(d => d.Location.SourceSpan.Start).Take(8)) {\n        var at = d.Location.GetLineSpan().StartLinePosition;\n        said.Append(d.Location.IsInSource ? $\"{d.Location.SourceTree.FilePath}({at.Line + 1},{at.Character + 1}): \" : \"\").Append($\"error {d.Id}: {d.GetMessage()}\\n\");\n        if (d.Location.IsInSource) said.Append(\"    \" + d.Location.SourceTree.GetText().Lines[at.Line].ToString().Trim() + \"\\n\");\n      }\n      File.WriteAllText(\"/app/errors.txt\", said.ToString()); return 101;\n    }\n    dll.Position = 0; pdb.Position = 0;\n    var context = new AssemblyLoadContext(args[0], isCollectible: true);\n    var asm = context.LoadFromStream(dll);\n    Console.SetIn(new StreamReader(\"/app/input.txt\"));\n    File.WriteAllText(\"/app/built.txt\", \"1\");   // the page sees this file being opened: compiling is over, the program starts\n    try {\n      MethodInfo entry = asm.EntryPoint;\n      if (entry.Name == \"<Main>\") entry = entry.DeclaringType.GetMethods(BindingFlags.Static | BindingFlags.Public | BindingFlags.NonPublic).First(m => m.Name is \"Main\" or \"<Main>$\");   // the async original, which needs no waiting\n      object result = entry.Invoke(null, BindingFlags.DoNotWrapExceptions, null, entry.GetParameters().Length == 0 ? null : new object[] { Array.Empty<string>() }, null);\n      int code = result is int n ? n : 0;\n      if (result is Task<int> t) code = await t; else if (result is Task u) await u;\n      Console.Out.Flush(); return code > 100 ? 100 : code;\n    } catch (Exception e) {\n      Console.Out.Flush();\n      if (e.GetType().Name == \"Genesis__Exit\") { int c = (int)e.GetType().GetField(\"Code\").GetValue(e); return c > 100 ? 100 : c; }\n      pdb.Position = 0; File.WriteAllText(\"/app/errors.txt\", Describe(e, asm, pdb)); return 102;\n    }\n  }\n\n  static string Describe(Exception e, Assembly asm, Stream pdb) {\n    var said = new StringBuilder(\"Unhandled exception. \");\n    var symbols = MetadataReaderProvider.FromPortablePdbStream(pdb).GetMetadataReader();\n    for (int depth = 0; e != null && depth < 4; e = e.InnerException, depth++) {\n      if (depth > 0) said.Append(\" ---> \");\n      said.Append(e.GetType().FullName).Append(\": \").Append(e.Message).Append('\\n');\n      int shown = 0;\n      foreach (var f in new System.Diagnostics.StackTrace(e, false).GetFrames()) {\n        var m = f.GetMethod(); if (m == null || m.Module.Assembly != asm || shown++ > 11) continue;\n        int line = 0, il = f.GetILOffset();\n        try {\n          foreach (var p in symbols.GetMethodDebugInformation((MethodDefinitionHandle)System.Reflection.Metadata.Ecma335.MetadataTokens.EntityHandle(m.MetadataToken)).GetSequencePoints()) { if (p.IsHidden) continue; if (p.Offset > il && line > 0) break; line = p.StartLine; }\n        } catch (Exception) { }\n        string type = m.DeclaringType?.Name ?? \"\", name = m.Name;\n        var inner = System.Text.RegularExpressions.Regex.Match(name == \"MoveNext\" ? type : name, @\"^<(?:<(\\w+)>\\$|(\\w+))>(?:g__(\\w+))?\");   // \"<<Main>$>g__F|0_0\" is the local function F of Main\n        if (inner.Success) { name = inner.Groups[3].Success ? inner.Groups[3].Value : (inner.Groups[1].Value + inner.Groups[2].Value) + (name.Contains(\">b__\") ? \" (lambda)\" : \"\"); }\n        if (name == \"<Main>$\") name = \"Main\";\n        for (var outer = m.DeclaringType; type.StartsWith(\"<\"); type = outer?.Name ?? \"\") { outer = outer.DeclaringType; if (outer == null) { type = \"\"; break; } }\n        said.Append(\"   at \").Append(type == \"\" ? \"\" : type + \".\").Append(name).Append(line > 0 ? \" (Program.cs, line \" + line + \")\" : \"\").Append('\\n');\n      }\n    }\n    return said.ToString();\n  }\n}\n");
        var bad = await host.Build(JSON.stringify({
          projectFile: '/app/app.csproj', projectDir: '/app', assemblyName: 'genesis', outputKind: 'exe', outputPath: '/app/genesis.dll', sources: ['/app/Genesis.cs'], globalUsings: '', references: refs,
          nullable: 'disable', allowUnsafe: true, langVersion: '14', targetFramework: 'net10.0', fileBased: false, defines: DEFINES, optimize: true, warningsAsErrors: false, noWarn: [], quiet: false
        }));
        host.Flush(); if (bad) throw new Error(hidden);
        ['Microsoft.CodeAnalysis.dll', 'Microsoft.CodeAnalysis.CSharp.dll'].forEach(function (n) { FS.unlink('/roslyn/' + n); });
        env.keep('helper', FS.readFile('/app/genesis.dll'));
      }
      FS.writeFile('/app/Program.cs', 'Console.WriteLine(1);'); FS.writeFile('/app/input.txt', ''); await host.Run('/app/genesis.dll', ['warm', DEFINES.join(',')], '/app'); host.Flush();   // wakes the compiler
      return 'C# 14 (.NET ' + manifest.runtimeVersion + ')';
    },
    run: async function (code, input, x) {
      var t0 = performance.now(), more = {}, exit; io = x;
      FS.writeFile('/app/Program.cs', code); FS.writeFile('/app/input.txt', input); gone('errors.txt'); gone('built.txt'); fatal = '';
      var over = new Promise(function (r) { exited = r; });
      try {
        exit = await Promise.race([host.Run('/app/genesis.dll', ['app' + ++count, DEFINES.join(',')], '/app'), over.then(function (c) { return { exit: c }; })]);
        if (typeof exit === 'object') return over_(x, exit.exit);
        host.Flush();
      } catch (e) { if (x.flooded) throw e; return over_(x, e && e.status !== undefined ? e.status : e && e.message || e); }
      finally { io = null; }
      more.totalMs = Math.round(performance.now() - t0);
      if (exit === 101) return x.bad(read('errors.txt'), more);
      if (exit === 102) return x.bad(x.errText() + read('errors.txt'), more);
      if (exit) return x.bad(x.errText() + 'The program ended with exit code ' + exit, more);
      return Object.assign(x.good(), more);
    }
  };
}

})();
