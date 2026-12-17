"""Pictures of a public web page (Update 35).

When the owner has confirmed reading a link, the app may also fetch a few pictures of that page so the
on-device vision model can look at them. The same rules as for page text apply: HTTPS only, public
addresses only, robots.txt respected, no cookies, no sign-in, bounded size and time. Pictures are passed
to the app in memory and are not stored; only their descriptions are kept as a note.
"""
import base64, html, http.client, re, ssl, time
from urllib.parse import urljoin, urlsplit, urlunsplit
import native_research as research

MAX_PAGE = 2_000_000
MAX_PICTURE = 6_000_000
MAX_TOTAL = 14_000_000
PICTURE_TYPES = ('image/jpeg', 'image/png', 'image/webp')
PAGE_TYPES = ('text/html', 'application/xhtml+xml')
_SKIP = re.compile(r'(?i)(?:^|[/_.\-])(?:logo|icon|favicon|sprite|avatar|badge|button|banner|pixel|tracking|spacer|emoji|thumb(?:nail)?s?)(?:[/_.\-]|\d|$)|\.svg(?:$|\?)|\.gif(?:$|\?)|\.ico(?:$|\?)')
_TAG = re.compile(r'(?is)<(img|meta)\b([^>]{0,2000})>')
_ATTR = re.compile(r'''(?is)([a-z][a-z0-9:_-]*)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'>]+))''')


def _attrs(text):
    return {m.group(1).lower(): html.unescape(m.group(2) or m.group(3) or m.group(4) or '').strip() for m in _ATTR.finditer(text)}


def _number(value):
    m = re.match(r'\s*(\d{1,5})', value or '')
    return int(m.group(1)) if m else None


def picture_links(page, base, limit=8):
    """Likely content pictures of an HTML page, the page's own preview picture first. HTTPS links only."""
    first, rest, seen = [], [], set()

    def add(target, value):
        if not value or value.startswith('data:') or len(value) > 2000: return
        link = urljoin(base, value)
        p = urlsplit(link)
        if p.scheme != 'https' or not p.hostname or p.username or p.password: return
        link = urlunsplit((p.scheme, p.netloc, p.path, p.query, ''))
        if link in seen or _SKIP.search(p.path): return
        seen.add(link); target.append(link)

    for m in _TAG.finditer(page[:MAX_PAGE]):
        a = _attrs(m.group(2))
        if m.group(1).lower() == 'meta':
            if (a.get('property') or a.get('name') or '').lower() in ('og:image', 'og:image:secure_url', 'twitter:image', 'twitter:image:src'): add(first, a.get('content'))
            continue
        w, h = _number(a.get('width')), _number(a.get('height'))
        if (w is not None and w < 160) or (h is not None and h < 160): continue
        source = a.get('src') or a.get('data-src') or ''
        if not source and a.get('srcset'): source = a['srcset'].split(',')[-1].strip().split(' ')[0]
        add(rest, source)
    return (first[:2] + rest)[:limit]


def _robots_policy(core):
    robots = {}

    def policy(target):
        research.check(core)
        p = core.validate_url(target)
        if p.scheme != 'https': raise ValueError('HTTPS only.')
        origin = urlunsplit((p.scheme, p.netloc, '', '', ''))
        if origin not in robots:
            def same_origin(dest):
                q = core.validate_url(dest)
                if q.scheme != 'https' or q.netloc != p.netloc: raise ValueError('robots.txt redirect outside origin')
            rr = core.fetch_public(origin + '/robots.txt', policy=same_origin, allow_short=True)
            if rr.get('http_status') in (404, 410): robots[origin] = ''
            elif rr.get('status') == 'retrieved' and not rr.get('truncated') and urlsplit(rr.get('final_url', '')).netloc == p.netloc: robots[origin] = rr.get('text', '')
            else: raise ValueError('robots.txt could not be verified')
        if not core.web_robots120(robots[origin], target): raise ValueError('robots.txt disallows automated access')
    return policy


def raw_get(core, url, policy, types, limit, seconds=15):
    """One bounded GET with the page reader's connection rules. Returns (bytes, content type, final url)."""
    current, deadline = url, time.monotonic() + seconds
    for _ in range(5):
        policy(current)
        p = core.validate_url(current); port = p.port or 443
        if p.scheme != 'https': raise ValueError('HTTPS only.')
        host = p.hostname.encode('idna').decode('ascii')
        addresses = core.public_addresses(host, port)
        remaining = deadline - time.monotonic()
        if remaining <= 0: raise TimeoutError()
        conn = http.client.HTTPSConnection(host, port, timeout=min(5, remaining), context=ssl.create_default_context())
        conn._create_connection = lambda addr, timeout=None, source_address=None: core.connect140(addresses, port, timeout, source_address)
        try:
            conn.request('GET', urlunsplit(('', '', p.path or '/', p.query, '')), headers={
                'User-Agent': 'GENESIS-AI/' + core.VERSION + ' (personal local research application)', 'Accept': ','.join(types), 'Accept-Encoding': 'identity'})
            response = conn.getresponse()
            if response.status in (301, 302, 303, 307, 308):
                dest = response.getheader('Location')
                if not dest: raise ValueError('Redirect has no destination.')
                current = urljoin(current, dest); continue
            if response.status != 200: raise ValueError('HTTP %d' % response.status)
            kind = response.getheader('Content-Type', '').split(';')[0].strip().lower()
            if kind not in types: raise ValueError('Unsupported format.')
            if response.getheader('Content-Encoding', 'identity').lower() not in ('identity', ''): raise ValueError('Unsupported encoding.')
            declared = response.getheader('Content-Length')
            if declared and declared.isdigit() and int(declared) > limit: raise ValueError('Too large.')
            chunks, total = [], 0
            while True:
                remaining = deadline - time.monotonic()
                if remaining <= 0: raise TimeoutError()
                if conn.sock: conn.sock.settimeout(min(5, remaining))
                piece = response.read1(65536)
                if not piece: break
                total += len(piece)
                if total > limit: raise ValueError('Too large.')
                chunks.append(piece)
            return b''.join(chunks), kind, current
        finally:
            conn.close()
    raise ValueError('Too many redirects.')


def looks_like_picture(data):
    return data[:3] == b'\xff\xd8\xff' or data[:8] == b'\x89PNG\r\n\x1a\n' or (data[:4] == b'RIFF' and data[8:12] == b'WEBP')


def page_pictures(core, url, limit=3, get=None):
    """Up to `limit` content pictures of a public page as [{'url', 'data' (base64)}]. Failures are skipped quietly."""
    research.check(core)
    url = core.web_url120(url)
    get = get or raw_get
    policy = _robots_policy(core)
    try:
        raw, _kind, final = get(core, url, policy, PAGE_TYPES, MAX_PAGE)
    except (ValueError, OSError, TimeoutError, http.client.HTTPException, UnicodeError):
        return []
    out, total = [], 0
    for link in picture_links(raw.decode('utf-8', errors='replace'), final):
        if len(out) >= limit or total >= MAX_TOTAL: break
        research.check(core)
        try:
            data, _kind, _final = get(core, link, policy, PICTURE_TYPES, MAX_PICTURE)
        except (ValueError, OSError, TimeoutError, http.client.HTTPException, UnicodeError):
            continue
        if len(data) < 4000 or not looks_like_picture(data): continue
        total += len(data)
        out.append({'url': link, 'data': base64.b64encode(data).decode('ascii')})
    return out


def note_text(url, pictures):
    """The note kept for the pictures of a page: descriptions only, clearly marked as machine-made."""
    lines = []
    for p in pictures[:6]:
        link, text = p.get('url'), p.get('text')
        if not isinstance(link, str) or not isinstance(text, str) or not link.startswith('https://') or len(link) > 2000: continue
        text = ' '.join(text.split())[:1500]
        if text: lines.append('- ' + link + '\n  ' + text)
    if not lines: return ''
    return 'Pictures on a public page (described by the on-device vision model; not verified)\nPage: ' + url + '\n\n' + '\n'.join(lines)
