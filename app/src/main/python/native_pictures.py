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
GALLERY_LIMIT = 40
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
    for p in pictures[:GALLERY_LIMIT]:
        link, text = p.get('url'), p.get('text')
        if not isinstance(link, str) or not isinstance(text, str) or not link.startswith('https://') or len(link) > 2000: continue
        text = ' '.join(text.split())[:1500]
        if text: lines.append('- ' + link + '\n  ' + text)
    if not lines: return ''
    return 'Pictures on a public page (described by the on-device vision model; not verified)\nPage: ' + url + '\n\n' + '\n'.join(lines)


# ---- Update 36: every picture of a page, numbered, and one of them in the best resolution the site offers ----
MAX_BEST = 30_000_000
GALLERY_TYPES = PICTURE_TYPES + ('image/gif',)
_NOISE = re.compile(r'(?i)(?:^|[/_.\-])(?:favicon|sprite|pixel|tracking|spacer|blank|1x1)(?:[/_.\-]|\d|$)|\.svg(?:$|\?)|\.ico(?:$|\?)')
_GTAG = re.compile(r'(?is)<(img|source|meta|a)\b([^>]{0,6000})>|<(/a)\s*>')
_FILE = re.compile(r'(?i)\.(?:jpe?g|png|webp|gif)$')
_SIZED_NAME = re.compile(r'(?i)-\d{2,5}x\d{2,5}(?=\.(?:jpe?g|png|webp|gif)$)')
_SIZE_KEYS = {'w', 'width', 'h', 'height', 'resize', 'fit', 'size', 'quality', 'q', 'dpr', 'crop', 'scale', 'maxwidth', 'maxheight'}
_WIKI_THUMB = re.compile(r'^(/wikipedia/[a-z0-9_.\-]+)/thumb/([0-9a-f]/[0-9a-f]{2}/[^/]+)/[^/]+$')


def _clean_link(base, value):
    if not value or value.startswith('data:') or len(value) > 2000: return None
    try:
        p = urlsplit(urljoin(base, value.strip()))
    except ValueError:
        return None
    if p.scheme != 'https' or not p.hostname or p.username or p.password: return None
    return urlunsplit((p.scheme, p.netloc, p.path, p.query, ''))


def srcset_links(value):
    """Links of a srcset attribute, the largest first."""
    found = []
    for n, part in enumerate(re.split(r'\s*,\s+|(?<=\d[wx])\s*,\s*', value or '')):
        bits = part.split()
        if not bits: continue
        m = re.fullmatch(r'(\d+(?:\.\d+)?)([wx])', bits[1]) if len(bits) > 1 else None
        found.append((float(m.group(1)) * (1 if m.group(2) == 'w' else 10000) if m else 0.0, -n, bits[0]))
    return [link for _size, _n, link in sorted(found, reverse=True)]


def larger_variants(link):
    """Public addresses that usually hold the same picture unscaled. They are only tried, never assumed."""
    out = []
    p = urlsplit(link)
    if p.hostname == 'upload.wikimedia.org':
        m = _WIKI_THUMB.match(p.path)
        if m: out.append(urlunsplit((p.scheme, p.netloc, m.group(1) + '/' + m.group(2), '', '')))
    if _SIZED_NAME.search(p.path): out.append(urlunsplit((p.scheme, p.netloc, _SIZED_NAME.sub('', p.path), p.query, '')))
    if p.query:
        kept = [x for x in p.query.split('&') if x.split('=')[0].lower() not in _SIZE_KEYS]
        if len(kept) != len(p.query.split('&')): out.append(urlunsplit((p.scheme, p.netloc, p.path, '&'.join(kept), '')))
    return out


def gallery_links(page, base, limit=GALLERY_LIMIT):
    """All content pictures of an HTML page in page order: [{'show', 'best' (candidates, most promising first), 'alt'}]."""
    out, seen, linked, pending = [], set(), None, []

    def add(show, candidates, alt):
        show = _clean_link(base, show)
        ordered = []
        for c in candidates:
            c = _clean_link(base, c)
            if c and c not in ordered and not _NOISE.search(urlsplit(c).path): ordered.append(c)
        if not show: show = ordered[-1] if ordered else None
        if not show or _NOISE.search(urlsplit(show).path) or show in seen: return
        seen.add(show)
        best = []
        for c in ordered + [show]:
            for v in larger_variants(c) + [c]:
                if v not in best: best.append(v)
        out.append({'show': show, 'best': best[:5], 'alt': ' '.join(html.unescape(alt or '').split())[:160]})

    for m in _GTAG.finditer(page[:MAX_PAGE]):
        if len(out) >= limit: break
        if m.group(3): linked = None; continue
        kind, a = m.group(1).lower(), _attrs(m.group(2))
        if kind == 'a':
            target = a.get('href') or ''
            linked = target if _FILE.search(urlsplit(target).path) else None
        elif kind == 'meta':
            if (a.get('property') or a.get('name') or '').lower() in ('og:image', 'og:image:secure_url', 'twitter:image', 'twitter:image:src'): add(a.get('content'), [], '')
        elif kind == 'source':
            if a.get('type', 'image/').lower().startswith('image/') and a.get('type', '').lower() not in ('image/avif', 'image/svg+xml'): pending += srcset_links(a.get('srcset') or a.get('data-srcset'))[:2]
        else:
            w, h = _number(a.get('width')), _number(a.get('height'))
            extra, pending = pending, []
            if (w is not None and w < 64) or (h is not None and h < 64): continue
            sets = srcset_links(a.get('srcset') or a.get('data-srcset'))
            lazy = [a.get(k) for k in ('data-full', 'data-original', 'data-zoom-src', 'data-large', 'data-large-file', 'data-orig-file', 'data-src', 'data-lazy-src') if a.get(k)]
            add(a.get('src') if a.get('src') and not a['src'].startswith('data:') else (lazy[-1] if lazy else None),
                ([linked] if linked else []) + sets[:2] + extra + lazy, a.get('alt'))
    return out


def looks_like_gallery_picture(data):
    return looks_like_picture(data) or data[:6] in (b'GIF87a', b'GIF89a')


def dimensions(data):
    """(width, height) of JPEG, PNG, WebP or GIF bytes, or (0, 0)."""
    try:
        if data[:8] == b'\x89PNG\r\n\x1a\n': return int.from_bytes(data[16:20], 'big'), int.from_bytes(data[20:24], 'big')
        if data[:6] in (b'GIF87a', b'GIF89a'): return int.from_bytes(data[6:8], 'little'), int.from_bytes(data[8:10], 'little')
        if data[:4] == b'RIFF' and data[8:12] == b'WEBP':
            chunk = data[12:16]
            if chunk == b'VP8X': return 1 + int.from_bytes(data[24:27], 'little'), 1 + int.from_bytes(data[27:30], 'little')
            if chunk == b'VP8 ': return int.from_bytes(data[26:28], 'little') & 0x3fff, int.from_bytes(data[28:30], 'little') & 0x3fff
            if chunk == b'VP8L':
                bits = int.from_bytes(data[21:25], 'little')
                return (bits & 0x3fff) + 1, ((bits >> 14) & 0x3fff) + 1
        if data[:3] == b'\xff\xd8\xff':
            i = 2
            while i + 9 < len(data):
                if data[i] != 0xff: i += 1; continue
                marker = data[i + 1]
                if marker == 0xff: i += 1; continue
                if 0xc0 <= marker <= 0xcf and marker not in (0xc4, 0xc8, 0xcc): return int.from_bytes(data[i + 7:i + 9], 'big'), int.from_bytes(data[i + 5:i + 7], 'big')
                if marker in (0xd8, 0x01) or 0xd0 <= marker <= 0xd7: i += 2; continue
                i += 2 + int.from_bytes(data[i + 2:i + 4], 'big')
    except (IndexError, ValueError):
        pass
    return 0, 0


def _extension(data):
    return 'jpg' if data[:3] == b'\xff\xd8\xff' else 'png' if data[:4] == b'\x89PNG' else 'gif' if data[:3] == b'GIF' else 'webp'


_FAILED = (ValueError, OSError, TimeoutError, http.client.HTTPException, UnicodeError)


def page_gallery(core, url, get=None):
    """The picture list of a public page. Nothing is downloaded but the page itself."""
    research.check(core)
    url = core.web_url120(url)
    raw, _kind, final = (get or raw_get)(core, url, _robots_policy(core), PAGE_TYPES, MAX_PAGE)
    return {'url': url, 'items': gallery_links(raw.decode('utf-8', errors='replace'), final)}


def gallery_picture(core, item, folder, name, best=False, get=None):
    """Fetches one listed picture into `folder`. With best=True every candidate is tried and the one with the most
    pixels is kept. Returns {'path', 'url', 'width', 'height', 'bytes'}; raises ValueError when none could be fetched."""
    import os
    get = get or raw_get
    policy = _robots_policy(core)
    chosen = None
    for link in (item['best'] if best else [item['show']] + item['best'][:2]):
        research.check(core)
        try:
            data, _kind, _final = get(core, link, policy, GALLERY_TYPES, MAX_BEST if best else MAX_PICTURE, 40 if best else 15)
        except _FAILED:
            continue
        if len(data) < 800 or not looks_like_gallery_picture(data): continue
        w, h = dimensions(data)
        if chosen is None or (w * h, len(data)) > (chosen[2] * chosen[3], len(chosen[0])): chosen = (data, link, w, h)
        if not best: break
    if chosen is None: raise ValueError('The picture could not be fetched.')
    data, link, w, h = chosen
    path = os.path.join(folder, name + '.' + _extension(data))
    with open(path, 'wb') as f: f.write(data)
    return {'path': path, 'url': link, 'width': w, 'height': h, 'bytes': len(data)}
