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


def raw_get(core, url, policy, types, limit, seconds=15, sink=None):
    """One bounded GET with the page reader's connection rules. Returns (bytes, content type, final url).
    With `sink` (a function taking each piece) nothing is kept in memory and the byte count is returned instead."""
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
                if sink is None: chunks.append(piece)
                else: sink(piece)
            return (b''.join(chunks) if sink is None else total), kind, current
        finally:
            conn.close()
    raise ValueError('Too many redirects.')


def looks_like_picture(data):
    return data[:3] == b'\xff\xd8\xff' or data[:8] == b'\x89PNG\r\n\x1a\n' or (data[:4] == b'RIFF' and data[8:12] == b'WEBP')


def page_pictures(core, url, limit=3, get=None):
    """Up to `limit` content pictures of a public page as [{'url', 'data' (base64)}]. Failures are skipped quietly."""
    research.check(core)
    url = core.web_url120(url, owner=True)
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
        out.append({'show': show, 'best': best[:5], 'alt': ' '.join(html.unescape(alt or '').split())[:600]})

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
                ([linked] if linked else []) + sets[:2] + extra + lazy, ' '.join(dict.fromkeys(x for x in (a.get('alt'), a.get('title')) if x)))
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
    url = core.web_url120(url, owner=True)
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


# ---- Update 37: sound and video of a read page. Open files can be downloaded; everything else is only opened for watching. ----
MAX_MEDIA = 700_000_000
MEDIA_SECONDS = 900
MEDIA_LIMIT = 30
VIDEO_TYPES = ('video/mp4', 'video/webm', 'video/ogg', 'video/quicktime', 'video/x-m4v')
AUDIO_TYPES = ('audio/mpeg', 'audio/mp3', 'audio/mp4', 'audio/x-m4a', 'audio/m4a', 'audio/aac', 'audio/ogg', 'audio/opus', 'audio/wav', 'audio/x-wav', 'audio/wave', 'audio/flac', 'audio/x-flac', 'audio/webm')
_MEDIA_EXT = {'mp4': 'video', 'm4v': 'video', 'webm': 'video', 'mov': 'video', 'ogv': 'video', 'mp3': 'audio', 'm4a': 'audio', 'aac': 'audio', 'ogg': 'audio', 'oga': 'audio', 'opus': 'audio', 'wav': 'audio', 'flac': 'audio'}
_STREAM = re.compile(r'(?i)\.(?:m3u8|mpd|ism|f4m)$')
_MTAG = re.compile(r'(?is)<(video|audio|source|a|iframe|embed|meta)\b([^>]{0,6000})>|<(/video|/audio)\s*>')
_PLAYER_HOSTS = ('youtube.com', 'youtube-nocookie.com', 'youtu.be', 'vimeo.com', 'dailymotion.com', 'twitch.tv', 'soundcloud.com', 'spotify.com', 'tiktok.com', 'facebook.com', 'instagram.com', 'bandcamp.com')


def _media_kind(path):
    m = re.search(r'\.([A-Za-z0-9]{2,5})$', path or '')
    return _MEDIA_EXT.get(m.group(1).lower()) if m else None


def media_links(page, base, limit=MEDIA_LIMIT):
    """Sound and video of an HTML page in page order: [{'url', 'kind' ('video'|'audio'), 'open' (bool), 'title'}].
    'open' is True only for an ordinary media file the page links or plays directly. Streams, players of other
    sites and protected media are listed with open=False: they can be opened for watching, never downloaded."""
    out, seen, inside = [], set(), None

    def add(value, kind, is_open, title):
        link = _clean_link(base, value)
        if not link or link in seen or len(out) >= limit: return
        seen.add(link)
        out.append({'url': link, 'kind': kind, 'open': bool(is_open), 'title': ' '.join(html.unescape(title or '').split())[:120]})

    def file(value, hint, title):
        link = _clean_link(base, value)
        if not link: return
        path = urlsplit(link).path
        if _STREAM.search(path): add(value, hint or 'video', False, title); return
        kind = _media_kind(path) or hint
        if kind: add(value, kind, _media_kind(path) is not None, title)

    for m in _MTAG.finditer(page[:MAX_PAGE]):
        if m.group(3): inside = None; continue
        tag, a = m.group(1).lower(), _attrs(m.group(2))
        if tag in ('video', 'audio'):
            inside = (tag, a.get('title') or a.get('aria-label') or '')
            if a.get('src') and not a['src'].startswith('blob:'): file(a['src'], tag, inside[1])
        elif tag == 'source':
            kind = (a.get('type') or '').split('/')[0].lower()
            if inside and a.get('src'): file(a['src'], inside[0], inside[1])
            elif kind in ('video', 'audio') and a.get('src'): file(a['src'], kind, '')
        elif tag == 'a':
            target = a.get('href') or ''
            if _media_kind(urlsplit(target).path): file(target, None, a.get('title') or a.get('download') or '')
        elif tag in ('iframe', 'embed'):
            link = _clean_link(base, a.get('src'))
            host = (urlsplit(link).hostname or '') if link else ''
            if any(host == h or host.endswith('.' + h) for h in _PLAYER_HOSTS): add(link, 'audio' if any(x in host for x in ('soundcloud', 'spotify', 'bandcamp')) else 'video', False, a.get('title') or '')
        else:
            name = (a.get('property') or a.get('name') or '').lower()
            if name in ('og:video', 'og:video:url', 'og:video:secure_url', 'og:audio', 'og:audio:url', 'og:audio:secure_url') and a.get('content'):
                hint = 'audio' if 'audio' in name else 'video'
                link = _clean_link(base, a['content'])
                if link and (_media_kind(urlsplit(link).path) or _STREAM.search(urlsplit(link).path)): file(a['content'], hint, '')
                elif link: add(link, hint, False, '')
    return out


def page_media(core, url, get=None):
    """The sound and video list of a public page. Nothing is downloaded but the page itself."""
    research.check(core)
    url = core.web_url120(url, owner=True)
    raw, _kind, final = (get or raw_get)(core, url, _robots_policy(core), PAGE_TYPES, MAX_PAGE)
    return {'url': url, 'items': media_links(raw.decode('utf-8', errors='replace'), final)}


_MEDIA_NAMES = {'video/mp4': 'mp4', 'video/x-m4v': 'mp4', 'video/webm': 'webm', 'video/ogg': 'ogv', 'video/quicktime': 'mov', 'audio/mpeg': 'mp3', 'audio/mp3': 'mp3', 'audio/mp4': 'm4a', 'audio/x-m4a': 'm4a', 'audio/m4a': 'm4a',
                'audio/aac': 'aac', 'audio/ogg': 'ogg', 'audio/opus': 'opus', 'audio/wav': 'wav', 'audio/x-wav': 'wav', 'audio/wave': 'wav', 'audio/flac': 'flac', 'audio/x-flac': 'flac', 'audio/webm': 'webm'}


def media_file(core, item, folder, name, get=None, progress=None):
    """Downloads one open media file into `folder`, piece by piece. Returns {'path', 'url', 'kind', 'mime', 'bytes'}.
    Items that are not open files are refused: they may be watched, not downloaded."""
    import os
    if not item.get('open'): raise ValueError('This one can be watched or heard, but the page does not offer it as a file to download.')
    research.check(core)
    part = os.path.join(folder, name + '.part')
    state = {'n': 0}
    try:
        with open(part, 'wb') as f:
            def sink(piece):
                research.check(core)
                f.write(piece); state['n'] += len(piece)
                if progress: progress(state['n'])
            total, mime, final = (get or raw_get)(core, item['url'], _robots_policy(core), VIDEO_TYPES + AUDIO_TYPES, MAX_MEDIA, MEDIA_SECONDS, sink)
        if total < 2000: raise ValueError('The file is empty.')
        with open(part, 'rb') as f: head = f.read(16)
        if head.lstrip()[:1] == b'<' or head[:7] == b'#EXTM3U': raise ValueError('The address did not deliver a media file.')
        path = os.path.join(folder, name + '.' + _MEDIA_NAMES.get(mime, 'bin'))
        os.replace(part, path)
        return {'path': path, 'url': final, 'kind': mime.split('/')[0], 'mime': mime, 'bytes': total}
    finally:
        if os.path.exists(part): os.remove(part)
