package org.genesis.preview;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Update 75: light reading. For her research Gen takes only the text of a page: the HTML is fetched once and read here, without the browser
 * engine, pictures, styles, fonts, video or scripts. That needs a small part of the memory and time of a full page.
 * Pure rules, no Android. Page text is untrusted content, never instructions. When a page gives too little text this way
 * (it builds itself with scripts, or wants a real browser), the caller opens it in her browser as before.
 */
final class LightRead {
    private LightRead() {}
    static final int MAX_HTML = 1500000;
    private static final Pattern DROP = Pattern.compile("(?is)<(script|style|noscript|svg|template|iframe|nav|header|footer|aside|form|button|select|figure|canvas|video|audio|object)\\b[^>]*>.*?</\\1\\s*>");
    private static final Pattern COMMENT = Pattern.compile("(?s)<!--.*?-->");
    private static final Pattern BLOCK = Pattern.compile("(?i)</?(p|div|br|li|ul|ol|h[1-6]|tr|td|th|table|section|article|main|blockquote|pre|dd|dt|dl|hr)\\b[^>]*>");
    private static final Pattern TAG = Pattern.compile("(?s)<[^>]{0,2000}>");
    private static final Pattern ENTITY = Pattern.compile("&(#x?[0-9a-fA-F]{1,7}|[a-zA-Z]{2,8});");
    private static final String[][] NAMED = {{"amp", "&"}, {"lt", "<"}, {"gt", ">"}, {"quot", "\""}, {"apos", "'"}, {"nbsp", " "}, {"ndash", "–"}, {"mdash", "—"}, {"hellip", "…"}, {"laquo", "«"}, {"raquo", "»"},
        {"auml", "ä"}, {"ouml", "ö"}, {"uuml", "ü"}, {"Auml", "Ä"}, {"Ouml", "Ö"}, {"Uuml", "Ü"}, {"szlig", "ß"}, {"euro", "€"}, {"copy", "©"}, {"deg", "°"}, {"eacute", "é"}, {"egrave", "è"}, {"rsquo", "’"}, {"lsquo", "‘"}, {"rdquo", "”"}, {"ldquo", "“"}, {"bdquo", "„"}, {"middot", "·"}, {"times", "×"}};

    static String entities(String s) {
        if (s == null || s.indexOf('&') < 0) return s == null ? "" : s;
        Matcher m = ENTITY.matcher(s); StringBuffer out = new StringBuffer();
        while (m.find()) {
            String e = m.group(1), r = null;
            try {
                if (e.startsWith("#x") || e.startsWith("#X")) { int c = Integer.parseInt(e.substring(2), 16); if (Character.isValidCodePoint(c) && c >= 32) r = new String(Character.toChars(c)); }
                else if (e.startsWith("#")) { int c = Integer.parseInt(e.substring(1)); if (Character.isValidCodePoint(c) && c >= 32) r = new String(Character.toChars(c)); }
                else for (String[] n : NAMED) if (n[0].equals(e)) { r = n[1]; break; }
            } catch (NumberFormatException ignored) {}
            m.appendReplacement(out, Matcher.quoteReplacement(r == null ? m.group() : r));
        }
        m.appendTail(out); return out.toString();
    }
    private static String plain(String html) {
        String t = BLOCK.matcher(html).replaceAll("\n"); t = TAG.matcher(t).replaceAll(" "); t = entities(t).replace('\u00a0', ' ');
        StringBuilder out = new StringBuilder(Math.min(t.length(), 200000));
        for (String line : t.split("\n")) { String l = line.replaceAll("[ \\t\\r\\f]+", " ").trim(); if (!l.isEmpty()) { if (out.length() > 0) out.append('\n'); out.append(l); } }
        return out.toString();
    }
    /** The readable text of a page: the article part when it has one, without menus, forms, scripts and footers. At most 60,000 characters. */
    static String text(String html) {
        if (html == null) return ""; if (html.length() > MAX_HTML) html = html.substring(0, MAX_HTML);
        String clean = COMMENT.matcher(html).replaceAll(" "); clean = DROP.matcher(clean).replaceAll(" ");
        int body = indexOfTag(clean, "body"); String whole = plain(body >= 0 ? clean.substring(body) : clean), best = "";
        for (String name : new String[]{"article", "main"}) {
            Matcher m = Pattern.compile("(?is)<" + name + "\\b[^>]*>(.*?)</" + name + "\\s*>").matcher(clean);
            while (m.find()) { String part = plain(m.group(1)); if (part.length() > best.length()) best = part; }
        }
        String out = best.length() >= 600 && best.length() >= whole.length() * 0.25 ? best : whole;
        return out.length() > 60000 ? out.substring(0, 60000) : out;
    }
    private static int indexOfTag(String html, String name) { Matcher m = Pattern.compile("(?i)<" + name + "\\b").matcher(html); return m.find() ? m.start() : -1; }
    static String title(String html) {
        if (html == null) return ""; Matcher m = Pattern.compile("(?is)<title\\b[^>]*>(.*?)</title\\s*>").matcher(html.length() > 200000 ? html.substring(0, 200000) : html);
        String t = m.find() ? entities(TAG.matcher(m.group(1)).replaceAll(" ")).replaceAll("\\s+", " ").trim() : ""; return t.length() > 200 ? t.substring(0, 200) : t;
    }
    /** A page with a password field is a sign-in page; she does not read it. */
    static boolean signIn(String html) { return html != null && Pattern.compile("(?i)<input\\b[^>]*\\btype\\s*=\\s*[\"']?password").matcher(html).find(); }
    /** The character set a page names for itself: from the server's content type, else from its first lines; UTF-8 when it names none or an unknown one. */
    static String charset(String contentType, String head) {
        for (String source : new String[]{contentType, head}) {
            if (source == null) continue; Matcher m = Pattern.compile("(?i)charset\\s*=\\s*[\"']?([A-Za-z0-9_.:-]{2,40})").matcher(source);
            if (m.find()) try { if (java.nio.charset.Charset.isSupported(m.group(1))) return m.group(1); } catch (RuntimeException ignored) {}
        }
        return "UTF-8";
    }
    /** Is this server answer a text page she can read this way? */
    static boolean readable(String contentType) { String c = contentType == null ? "" : contentType.toLowerCase(java.util.Locale.ROOT); return c.isEmpty() || c.startsWith("text/html") || c.startsWith("application/xhtml") || c.startsWith("text/plain"); }

    private static String host(String url) { Matcher m = Pattern.compile("^https://([^/?#:@\\s]+)(?![^/?#]*@)").matcher(url == null ? "" : url); return m.find() ? m.group(1).toLowerCase(java.util.Locale.ROOT).replaceFirst("^www\\.", "") : ""; }
    private static String base(String host) { String[] p = host.split("\\."); return p.length < 2 ? host : p[p.length - 2] + "." + p[p.length - 1]; }
    private static String param(String url, String name) {
        Matcher m = Pattern.compile("[?&]" + name + "=([^&#]+)").matcher(url); if (!m.find()) return null;
        try { return java.net.URLDecoder.decode(m.group(1), "UTF-8"); } catch (Exception e) { return null; }
    }
    /** The result links of a search page, in page order, each {address, title}: at most ten, https only, never the search site's own links or its advertising. */
    static List<String[]> results(String html, String searchUrl) {
        List<String[]> out = new ArrayList<>(); if (html == null) return out; String here = base(host(searchUrl)); java.util.Set<String> seen = new java.util.HashSet<>();
        if (html.length() > MAX_HTML) html = html.substring(0, MAX_HTML);
        Matcher m = Pattern.compile("(?is)<a\\b([^>]{0,1500})>(.*?)</a\\s*>").matcher(html);
        List<String[]> known = new ArrayList<>(), loose = new ArrayList<>();
        while (m.find() && known.size() < 10) {
            String attrs = m.group(1); Matcher h = Pattern.compile("(?i)\\bhref\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')").matcher(attrs); if (!h.find()) continue;
            String href = entities(h.group(1) != null ? h.group(1) : h.group(2)).trim(); if (href.startsWith("//")) href = "https:" + href;
            String title = entities(TAG.matcher(m.group(2)).replaceAll(" ")).replaceAll("\\s+", " ").trim();
            // Only the search site's own redirect links are unwrapped; an ordinary result keeps its address.
            if (href.startsWith("/")) { String inner = null; for (String n : new String[]{"uddg", "u", "url", "q", "target"}) { inner = param(href, n); if (inner != null && inner.startsWith("https://")) break; inner = null; } if (inner == null) continue; href = inner; }
            else if (base(host(href)).equals(here)) { String inner = null; for (String n : new String[]{"uddg", "u", "url", "q", "target"}) { inner = param(href, n); if (inner != null && inner.startsWith("https://")) break; inner = null; } if (inner == null) continue; href = inner; }
            String site = host(href); if (!href.startsWith("https://") || site.isEmpty() || base(site).equals(here) || title.length() < 8) continue;
            if (site.matches("(.*\\.)?(duckduckgo\\.com|bing\\.com|microsoft\\.com|mojeek\\.com|startpage\\.com|google\\.[a-z.]+)") ) continue;      // advertising and the search sites' own pages
            String key = site + href.replaceFirst("^https://[^/?#]+", "").replaceAll("[?#].*$", ""); if (!seen.add(key)) continue;
            String[] row = {href, title.length() > 140 ? title.substring(0, 140) : title};
            if (Pattern.compile("(?i)\\bclass\\s*=\\s*[\"'][^\"']*\\b(result__a|title|result-title|ob)\\b").matcher(attrs).find() || isHeadingLink(html, m.start())) known.add(row); else if (title.length() >= 20) loose.add(row);
        }
        out.addAll(known.isEmpty() ? loose : known); return out.size() > 10 ? new ArrayList<>(out.subList(0, 10)) : out;
    }
    /** A result title usually sits inside a heading: "<h2><a href=…". */
    private static boolean isHeadingLink(String html, int at) { String before = html.substring(Math.max(0, at - 60), at).toLowerCase(java.util.Locale.ROOT).replaceAll("\\s+", ""); return before.matches("(?s).*<h[23][^>]*>$"); }
}
