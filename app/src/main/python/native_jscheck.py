"""Update 78: her JavaScript, read before it runs in the sealed page.

  a loop that never ends    stops after a few seconds with its own line, so the page does not hang and the next answer knows where to look
  the real values           for a test that fails: which value every line gave, so that she repairs what she sees and not what she guesses

The page does both itself: acorn (native_acorn) reads the program, small marks are put into the same lines, and the marked program runs.
Her line numbers stay right, because no mark adds a line. What the parser cannot read runs as it is; then the browser names the fault.
"""
import json

FIRST, LATER = 4000, 800                # milliseconds for the loops of one input; once one of them hung, the others get less
LINES, SAME, WIDE = 26, 3, 90           # values she is shown: lines, times for the same line, letters of one value

_CODE = r'''(function (w) {
  'use strict';
  var A = w.acorn, W = A && A.walk, end = 0, hung = false, over = false, turns = 0, log = [], times = {};
  function fn(n) { return /Function/.test(n.type); }
  function put(code, marks) {
    marks = marks.map(function (m, i) { return [m[0], m[1], i]; }).sort(function (a, b) { return b[0] - a[0] || b[2] - a[2]; });
    marks.forEach(function (m) { code = code.slice(0, m[0]) + m[1] + code.slice(m[0]); });
    return code;
  }
  function mark(code, tree, values) {
    var marks = [];
    W.fullAncestor(tree, function (n, s, up) {
      var over = up[up.length - 2], line = n.loc.start.line, names = [], alone = over && over.type === 'IfStatement' && over.test !== n;      // alone: one statement without braces
      var own = over && (/^(Program|BlockStatement|SwitchCase|StaticBlock)$/.test(over.type) || alone || over.body === n && /^(For|While|Do)/.test(over.type));
      if (/^(For|ForIn|ForOf|While|DoWhile)Statement$/.test(n.type)) {
        if (n.body.type === 'BlockStatement') marks.push([n.body.start + 1, '__loop(' + line + ');']);
        else marks.push([n.body.start, '{__loop(' + line + ');'], [n.body.end, '}']);
      }
      if (!values || !up.some(fn)) return;
      if (n.type === 'VariableDeclaration' && own) names = n.declarations.filter(function (d) { return d.init && d.id.type === 'Identifier' && !fn(d.init); }).map(function (d) { return d.id.name; });
      if (n.type === 'ExpressionStatement' && own) {
        var e = n.expression, to = e.type === 'AssignmentExpression' ? e.left : e.type === 'UpdateExpression' ? e.argument : null;
        if (to && to.type === 'Identifier') names = [to.name];
      }
      if (names.length && alone) marks.push([n.start, '{']);
      if (names.length) marks.push([n.end, ';__see(' + line + ',{' + names.join(',') + '});' + (alone ? '}' : '')]);
      if (n.type === 'ReturnStatement' && n.argument) marks.push([n.argument.start, '__ret(' + line + ',('], [n.argument.end, '))']);
    });
    return put(code, marks);
  }
  function text(v) {
    var s; try { s = JSON.stringify(v, function (k, x) { return typeof x === 'number' && !isFinite(x) ? String(x) : x; }); } catch (e) { s = String(v); }
    s = s === undefined ? String(v) : s; return s.length > __WIDE__ ? s.slice(0, __WIDE__ - 1) + '…' : s;
  }
  function note(line, said) { times[line] = (times[line] || 0) + 1; if (times[line] <= __SAME__ && log.length < __LINES__) log.push('line ' + line + ': ' + said); }
  w.__loop = function (line) { if (over || ++turns % 256 === 0 && Date.now() > end) { over = hung = true; throw new Error('This loop never ends (line ' + line + ')'); } };
  w.__see = function (line, o) { for (var k in o) note(line, k + ' = ' + text(o[k])); };
  w.__ret = function (line, v) { note(line, 'returns ' + text(v)); return v; };
  w.__begin = function () { end = Date.now() + (hung ? __LATER__ : __FIRST__); over = false; turns = 0; log = []; times = {}; };
  w.__values = function () { return log.join('\n'); };
  w.__load = function (code, values) {
    w.__begin();
    try { code = mark(code, A.parse(code, { ecmaVersion: 'latest', locations: true }), values); } catch (e) {}
    var s = w.document.createElement('script'); s.text = '\n' + code; w.document.body.appendChild(s);
  };
})(window);'''


def _text(code):
    """Her program as a text inside a script of the page: nothing in it can end that script."""
    return json.dumps(code, ensure_ascii=False).replace('<', '\\u003c').replace('\u2028', '\\u2028').replace('\u2029', '\\u2029')


def plain(code):
    """The script block of a finished program: it runs as it is, and her first line is the second line of its script, as with the marks."""
    return '<script>(function(d){var s=d.createElement("script");s.text="\\n"+' + _text(code) + ';d.body.appendChild(s)})(document)</script>'


def scripts(code, values=False):
    """The script blocks of a page that read her program, mark it and run it."""
    import native_acorn as parser
    own = _CODE
    for word, n in (('__WIDE__', WIDE), ('__SAME__', SAME), ('__LINES__', LINES), ('__LATER__', LATER), ('__FIRST__', FIRST)):
        own = own.replace(word, str(n))
    return '<script>' + parser.ACORN + '</script><script>' + parser.WALK + '</script><script>' + own + '</script><script>window.__load(' + _text(code) + ',' + ('true' if values else 'false') + ')</script>'
