"""Update 77: her programming workshop.

Gen writes a program, runs it in her sealed box (JavaScript only: no network, no files, no bridge into the app),
reads what failed, and fixes it herself, round after round. Two kinds:

  program  function run(input) with tests "input => expected output". A program is only saved when every test passes.
  app      one HTML page with its own interface. It is loaded once in the sealed box; script errors go back to her.

This module only builds prompts and checks text. It runs nothing and opens no network connection. What the model
writes is data: it is checked here before the box sees it, and nothing it writes reaches the rest of the app.
"""
import re

import native_creations as creations

ROUNDS = 4                 # model answers per build: the first draft and up to three repairs
APP_MAX = 16000
TESTS_MAX = 12
_ARROW = re.compile(r'\s*(?:=>|⇒|→|->)\s*')
_EMPTY = re.compile(r'^\(?(?:empty|leer|nothing|nichts)\)?$', re.I)


def _lang(language):
    return 'German' if language == 'de' else 'English'


def _request(text):
    if not isinstance(text, str) or not text.strip() or len(text) > 4000:
        raise ValueError('Describe what to create (up to 4000 characters).')
    return text.strip()


def examples(text):
    """The owner's own examples, one per line: input => expected output. They are fixed tests she cannot change."""
    out = []
    if not isinstance(text, str):
        return out
    for line in text[:6000].split('\n'):
        line = line.strip()
        line = re.sub(r'^(?:[-*•]|\d{1,2}[.)])\s+', '', line)
        parts = _ARROW.split(line, 1)
        if len(parts) != 2 or not parts[1].strip():
            continue
        given = parts[0].strip()
        out.append({'input': '' if _EMPTY.match(given) else given[:2000], 'expect': parts[1].strip()[:2000]})
        if len(out) >= 8:
            break
    return out


def _tests_text(tests):
    return '\n'.join((t['input'] if t['input'] else '(empty)') + ' => ' + t['expect'] for t in tests)


_FORMAT = ('Answer in exactly this form and nothing else:\n'
           'NAME: a short name\n'
           'ABOUT: one sentence that says what it does\n'
           '```js\nfunction run(input) {\n  // input is a string; return a string\n}\n```\n'
           'TESTS:\n'
           'first input => exact expected output\n'
           'second input => exact expected output\n'
           'third input => exact expected output\n')
_RULES = ('Rules: plain JavaScript, one function run(input) that takes a string and returns a string. Helper functions are fine. '
          'No network, no libraries, no DOM, no timers. Each test is one line: the input, then =>, then the exact text run must return. '
          'Write at least 3 tests, and work each expected output out by hand, step by step, before you write it down.')


def program_prompt(request, owner_tests=(), language='en'):
    fixed = ('\nThe person gave these examples. They must pass exactly; do not change them:\n' + _tests_text(owner_tests) + '\n') if owner_tests else ''
    return ('Write a small program.\n' + _FORMAT + _RULES + fixed + '\nWrite NAME and ABOUT in ' + _lang(language) + '.\nTask: ' + _request(request))


def _code(draft, tag):
    """The first fenced block with this tag, else the first fenced block, else ''."""
    m = re.search(r'```(?:' + tag + r')[^\n]*\n(.*?)```', draft, flags=re.S | re.I) or re.search(r'```[^\n]*\n(.*?)```', draft, flags=re.S)
    return m.group(1).strip() if m else ''


def program_parse(draft, owner_tests=()):
    """The checked program {name, description, code, tests} or ValueError with a reason she can act on."""
    if not isinstance(draft, str) or not draft.strip():
        raise ValueError('The answer was empty.')
    text = re.sub(r'<think>.*?</think>', '', draft[:creations.MAX_TEXT], flags=re.S)
    code = _code(text, 'js|javascript')
    name = ''; about = ''; tests = []
    if code:
        rest = text.split('```')
        tail = rest[-1] if len(rest) >= 3 else ''
        for line in tail.split('\n'):
            line = line.strip()
            if not line or re.match(r'(?i)^tests?\s*[:：]?$', line):
                continue
            parts = _ARROW.split(re.sub(r'^(?:[-*•]|\d{1,2}[.)])\s+', '', line), 1)
            if len(parts) == 2 and parts[1].strip():
                given = parts[0].strip().strip('`')
                tests.append({'input': '' if _EMPTY.match(given) else given, 'expect': parts[1].strip().strip('`')})
        m = re.search(r'(?im)^\s*NAME\s*[:：]\s*(.+)$', text)
        name = m.group(1).strip() if m else ''
        m = re.search(r'(?im)^\s*(?:ABOUT|DESCRIPTION|BESCHREIBUNG)\s*[:：]\s*(.+)$', text)
        about = m.group(1).strip() if m else ''
    else:
        try:
            plan = creations.extract_json(text)            # the older form: one JSON object
        except ValueError:
            raise ValueError('I found no code block. The code must stand between ```js and ```.')
        code = plan.get('code') if isinstance(plan.get('code'), str) else ''
        name = str(plan.get('name') or ''); about = str(plan.get('description') or '')
        tests = [t for t in (plan.get('tests') or []) if isinstance(t, dict)] if isinstance(plan.get('tests'), list) else []
    fixed = [dict(t) for t in owner_tests][:8]
    seen = {t['input'] for t in fixed}
    merged = fixed + [t for t in tests if isinstance(t.get('input'), (str, int, float)) and str(t.get('input')) not in seen]
    spec = creations.tool_spec({'name': name, 'description': about, 'code': code, 'tests': merged[:TESTS_MAX]})
    spec['fixed'] = len(fixed)
    return spec


def program_html(spec):
    """The page for the sealed box. A syntax error in her code is caught and reported as a failed run, with its message."""
    code = spec['code'].replace('</', '<\\/')
    return ('<!DOCTYPE html><html><head><meta charset="utf-8"><meta http-equiv="Content-Security-Policy" content="' + creations._CSP + '"></head><body>'
            '<script>"use strict";window.__genesisErr="";window.onerror=function(m,s,l){window.__genesisErr=String(m)+(l?" (line "+l+")":"");return true;};'
            'window.__genesisRun=function(input){if(typeof run!=="function")return JSON.stringify({ok:false,out:"The code did not load: "+(window.__genesisErr||"function run is missing")});'
            'try{var r=run(String(input));return JSON.stringify({ok:true,out:String(r)});}catch(e){return JSON.stringify({ok:false,out:"Error: "+String(e&&e.message||e)});}};</script>'
            '<script>\n' + code + '\n</script></body></html>')


def judge(spec, results):
    """Compares what the box returned with what was expected. results: [[input, 'ok'|'error', output], …] in test order."""
    tests = spec.get('tests') or []
    rows = []; failures = []
    for i, t in enumerate(tests):
        r = results[i] if isinstance(results, list) and i < len(results) and isinstance(results[i], list) and len(results[i]) == 3 else None
        got = str(r[2]) if r else 'no result (the run was stopped)'
        good = bool(r) and r[1] == 'ok' and got.strip() == t['expect'].strip()
        rows.append({'input': t['input'], 'expect': t['expect'], 'got': got[:400], 'ok': good, 'fixed': i < int(spec.get('fixed') or 0)})
        if not good:
            failures.append(rows[-1])
    return {'passed': len(tests) - len(failures), 'total': len(tests), 'rows': rows, 'failures': failures}


def program_repair_prompt(request, spec, failures=(), problem='', owner_tests=(), language='en'):
    """What failed, with her own code, so the next answer fixes it."""
    lines = []
    for f in list(failures)[:6]:
        lines.append('input: ' + (f['input'] or '(empty)')[:300] + '\n  expected: ' + f['expect'][:300] + '\n  your program returned: ' + f['got'][:300]
                     + ('\n  (this example comes from the person; it must not be changed)' if f.get('fixed') else ''))
    what = ('These tests failed when your program really ran:\n' + '\n'.join(lines)) if lines else ('Your answer could not be used: ' + str(problem)[:400])
    code = ('\nYour program so far:\n```js\n' + spec['code'][:9000] + '\n```\n') if spec and spec.get('code') else '\n'
    fixed = ('The person gave these examples. They must pass exactly; do not change them:\n' + _tests_text(owner_tests) + '\n') if owner_tests else ''
    return ('You wrote a program and it was run. It is not right yet.\n' + what + '\n' + code + fixed +
            'Find the cause. If the program is wrong, fix the program. If one of your own tests expected the wrong output, correct that test; do not bend the program to a wrong test. '
            'Then write the whole corrected answer again.\n' + _FORMAT + _RULES + '\nWrite NAME and ABOUT in ' + _lang(language) + '.\nTask: ' + _request(request))


def program_change_prompt(spec, wish, language='en'):
    return ('Here is a program that works, with its tests.\n```js\n' + spec['code'][:9000] + '\n```\nTESTS:\n' + _tests_text(spec.get('tests') or []) + '\n\n'
            'Change it as asked below. Keep what still applies, adjust or add tests for the new behaviour, and write the whole answer again.\n'
            + _FORMAT + _RULES + '\nWrite NAME and ABOUT in ' + _lang(language) + '.\nChange: ' + _request(wish))


# ---- apps --------------------------------------------------------------------------------------------------------

_APP_RULES = ('Rules: ONE complete HTML file between ```html and ```. All CSS in a <style> tag and all JavaScript in a <script> tag inside this file. '
              'No external files, no links to load, no images from the web, no network, no storage. It runs offline on a phone: use large touch targets, '
              'a dark background, readable text, and make it fit a narrow upright screen (width 100%). Keep it under 250 lines and make sure every button really works.')


def app_prompt(request, language='en'):
    return ('Write a small app as one HTML page.\n' + _APP_RULES + '\nFirst line of your answer: TITLE: a short name in ' + _lang(language)
            + '. All visible text in ' + _lang(language) + '.\nTask: ' + _request(request))


_GUARD = ('<meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><meta http-equiv="Content-Security-Policy" content="' + creations._CSP + '">'
          '<script>window.__genesisErr=[];window.onerror=function(m,s,l){if(window.__genesisErr.length<8)window.__genesisErr.push(String(m)+(l?" (line "+l+")":""));return true;};'
          'window.addEventListener("unhandledrejection",function(e){if(window.__genesisErr.length<8)window.__genesisErr.push("Promise: "+String(e&&e.reason&&e.reason.message||e&&e.reason||""));});</script>')
_STRIP = re.compile(r'<meta\b[^>]*http-equiv[^>]*>|<base\b[^>]*>|<link\b[^>]*>|<script\b[^>]*\bsrc\s*=[^>]*>\s*(?:</script\s*>)?|</?(?:iframe|object|embed|frame|frameset|applet)\b[^>]*>', re.I)


def app_parse(draft, request=''):
    """The checked page {title, html} or ValueError with a reason she can act on. The page gets a strict content policy and an error catcher."""
    if not isinstance(draft, str) or not draft.strip():
        raise ValueError('The answer was empty.')
    text = re.sub(r'<think>.*?</think>', '', draft[:creations.MAX_TEXT], flags=re.S)
    page = _code(text, 'html')
    if not page:
        m = re.search(r'(?is)(<!doctype html.*?</html\s*>|<html\b.*?</html\s*>)', text)
        page = m.group(1).strip() if m else ''
    if not page:
        raise ValueError('I found no page. The whole HTML file must stand between ```html and ```.')
    if len(page) > APP_MAX:
        raise ValueError('The page is too long (%d characters; at most %d). Write it shorter.' % (len(page), APP_MAX))
    page = _STRIP.sub('', page)
    if not re.search(r'(?i)<script\b', page):
        raise ValueError('The page has no <script>, so nothing in it would work.')
    if re.search(r'(?i)<script\b', page) and len(re.findall(r'(?i)<script\b', page)) != len(re.findall(r'(?i)</script\s*>', page)):
        raise ValueError('A <script> tag is not closed. The answer was probably cut off; write the page shorter.')
    if not re.search(r'(?i)<html\b', page):
        page = '<!DOCTYPE html><html><head></head><body>' + page + '</body></html>'
    if not re.search(r'(?i)<head\b[^>]*>', page):
        page = re.sub(r'(?i)(<html\b[^>]*>)', lambda m: m.group(1) + '<head></head>', page, count=1)
    page = re.sub(r'(?i)(<head\b[^>]*>)', lambda m: m.group(1) + _GUARD, page, count=1)     # no new line: her line numbers stay right
    m = re.search(r'(?im)^\s*TITLE\s*[:：]\s*(.+)$', text.split('```')[0]) or re.search(r'(?is)<title\b[^>]*>(.*?)</title\s*>', page)
    title = creations._s(re.sub(r'<[^>]+>', '', m.group(1)) if m else '', creations._s(request, 'App', 48), 48)
    return {'title': title, 'html': page}


def app_source(html):
    """The page as she wrote it, without the guard, for showing and for a repair."""
    return html.replace(_GUARD, '') if isinstance(html, str) else ''


def app_repair_prompt(request, html, errors=(), problem='', language='en'):
    found = [str(e)[:300] for e in list(errors)[:6] if str(e).strip()]
    what = ('The page was opened and these script errors appeared:\n' + '\n'.join('- ' + e for e in found)) if found else ('Your answer could not be used: ' + str(problem)[:400])
    page = ('\nYour page so far:\n```html\n' + app_source(html)[:APP_MAX] + '\n```\n') if html else '\n'
    return ('You wrote an app and it was opened. It is not right yet.\n' + what + '\n' + page +
            'Find the cause, fix it, and write the whole corrected page again.\n' + _APP_RULES + '\nFirst line of your answer: TITLE: a short name in ' + _lang(language)
            + '.\nTask: ' + _request(request))


def app_change_prompt(html, wish, language='en'):
    return ('Here is an app that works.\n```html\n' + app_source(html)[:APP_MAX] + '\n```\n\nChange it as asked below and write the whole page again.\n' + _APP_RULES
            + '\nFirst line of your answer: TITLE: a short name in ' + _lang(language) + '.\nChange: ' + _request(wish))
