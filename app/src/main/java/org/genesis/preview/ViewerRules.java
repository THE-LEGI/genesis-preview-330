package org.genesis.preview;

/** Update 39: the plain rules of the browser view and the players, kept apart so a host test can check them. */
final class ViewerRules {
    /** Whether a file of this size fits: unknown sizes and unknown free space count as fitting. */
    static boolean fits(long need, long free) { return need <= 0 || free < 0 || free >= need + 32L * 1024 * 1024; }
    private ViewerRules() {}

    /** Only HTTPS, no addresses inside the phone or the home network. Plain rule, checked by a host test. */
    /**
     * Update 71: likely addresses of a larger version of the same picture, best guess first, at most four. They are only guesses from how
     * websites usually name their small copies; each one is checked against the website before it is used.
     */
    static java.util.List<String> bigger(String url) {
        java.util.LinkedHashSet<String> out = new java.util.LinkedHashSet<>(); if (url == null || !url.startsWith("https://")) return new java.util.ArrayList<>();
        String base = url, query = ""; int q = url.indexOf('?'); if (q >= 0) { base = url.substring(0, q); query = url.substring(q + 1); } String pic = "(?i)\\.(jpe?g|png|webp|gif|avif)$";
        java.util.regex.Matcher wiki = java.util.regex.Pattern.compile("^(https://upload\\.wikimedia\\.org/.+?)/thumb/(.+?\\.[A-Za-z0-9]+)/[^/]+$").matcher(base); if (wiki.matches()) out.add(wiki.group(1) + "/" + wiki.group(2));
        if (base.matches("^https://i\\.pinimg\\.com/\\d+x\\d*/.+")) out.add(base.replaceFirst("^(https://i\\.pinimg\\.com)/\\d+x\\d*/", "$1/originals/"));
        if (base.startsWith("https://preview.redd.it/")) out.add("https://i.redd.it/" + base.substring("https://preview.redd.it/".length()));
        if (base.startsWith("https://pbs.twimg.com/media/") && query.contains("name=")) out.add(base + "?" + query.replaceAll("name=[a-z0-9]+", "name=orig"));
        if (base.matches(".*=(s\\d+|w\\d+(-h\\d+)?)(-[a-z0-9-]+)?$") && base.contains("googleusercontent.com")) out.add(base.replaceFirst("=(s\\d+|w\\d+(-h\\d+)?)(-[a-z0-9-]+)?$", "=s0"));
        String cut = base.replaceFirst("(?i)-\\d{2,4}x\\d{2,4}(?=\\.(jpe?g|png|webp|gif|avif)$)", ""); if (!cut.equals(base)) out.add(cut);                       // WordPress: name-300x200.jpg
        cut = base.replaceFirst("(?i)_(\\d{2,4}x\\d{0,4}|x\\d{2,4}|pico|icon|thumb|small|compact|medium|large|grande)(?=\\.(jpe?g|png|webp|gif|avif)$)", ""); if (!cut.equals(base)) out.add(cut);   // shops: name_300x300.jpg
        cut = base.replaceFirst("(?i)[-_.](thumb|thumbnail|small|preview|th)(?=\\.(jpe?g|png|webp|gif|avif)$)", ""); if (!cut.equals(base)) out.add(cut);
        if (!query.isEmpty() && base.matches(".*" + pic)) {      // size wishes in the address: ?w=640&quality=70
            StringBuilder keep = new StringBuilder(); boolean dropped = false;
            for (String part : query.split("&")) { String name = part.split("=")[0].toLowerCase(java.util.Locale.ROOT); if (name.matches("w|h|width|height|resize|fit|crop|quality|q|size|maxwidth|maxheight|dpr|auto|scale|zoom|thumb|thumbnail")) { dropped = true; continue; } if (keep.length() > 0) keep.append('&'); keep.append(part); }
            if (dropped) out.add(keep.length() == 0 ? base : base + "?" + keep);
        }
        out.remove(url); java.util.List<String> list = new java.util.ArrayList<>(out); return list.size() > 4 ? list.subList(0, 4) : list;
    }
    /**
     * Update 71: how much a picture is enlarged when the owner taps "4K": 4× when it is small enough that 2× would stay under 4K,
     * otherwise 2×; 0 when even 2× would pass 4096 pixels on a side (the limit of the sharpening module on the phone).
     */
    static int sharpenFactor(int width, int height) {
        if (width <= 0 || height <= 0) return 0; int longest = Math.max(width, height);
        if (longest * 4 <= 4096 && longest * 2 < 3840) return 4;
        return longest * 2 <= 4096 ? 2 : 0;
    }

    /** Update 70: a download counts as asked for by the owner when they touched the page within the last eight seconds. */
    static boolean fresh(long touchedAt, long now) { return touchedAt > 0 && now >= touchedAt && now - touchedAt <= 8000; }
    static boolean allowed(String url) {
        if (url == null) return false;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^https://([^/?#@\\s]+)(?:[/?#].*)?$").matcher(url.trim());
        if (!m.matches()) return false;
        String host = m.group(1).toLowerCase(java.util.Locale.ROOT).replaceAll(":\\d+$", "");
        if (host.isEmpty() || host.startsWith("[") || host.equals("localhost") || host.endsWith(".local") || host.endsWith(".internal") || !host.contains(".")) return false;
        return !host.matches("[0-9.]+");
    }

    /** "video", "audio", "image" or "" from the address of a file. */
    static String kind(String url) {
        String p = url == null ? "" : url.toLowerCase(java.util.Locale.ROOT).replaceAll("[?#].*$", "");
        if (p.matches(".*\\.(mp4|webm|m4v|mov|mkv|3gp)$")) return "video";
        if (p.matches(".*\\.(mp3|ogg|oga|opus|m4a|aac|wav|flac)$")) return "audio";
        if (p.matches(".*\\.(jpe?g|png|gif|webp|avif|bmp)$")) return "image";
        return "";
    }

    static String clock(int millis) {
        int s = Math.max(0, millis / 1000);
        return s >= 3600 ? String.format(java.util.Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) : String.format(java.util.Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    /** A safe file name: from the server's own name for the download when it gives one, else from the address. */
    static String fileName(String disposition, String url) {
        String name = "";
        if (disposition != null) {
            java.util.regex.Matcher star = java.util.regex.Pattern.compile("(?i)filename\\*\\s*=\\s*(?:UTF-8|ISO-8859-1)''([^;]+)").matcher(disposition);
            java.util.regex.Matcher plain = java.util.regex.Pattern.compile("(?i)filename\\s*=\\s*\"?([^\";]+)\"?").matcher(disposition);
            if (star.find()) { try { name = java.net.URLDecoder.decode(star.group(1).trim(), "UTF-8"); } catch (Exception e) { name = ""; } }
            else if (plain.find()) name = plain.group(1).trim();
        }
        if (name.isEmpty() && url != null) {
            String path = url.replaceAll("[?#].*$", ""); path = path.replaceAll("/+$", "");
            name = path.substring(path.lastIndexOf('/') + 1);
            try { name = java.net.URLDecoder.decode(name, "UTF-8"); } catch (Exception ignored) {}
        }
        name = name.replaceAll(".*[/\\\\]", "").replaceAll("[^\\p{L}\\p{N}._ ()\\[\\]-]", "_").replaceAll("^[. ]+", "").trim();
        if (name.length() > 90) name = name.substring(name.length() - 90).replaceAll("^[. _]+", "");
        return name.isEmpty() ? "file-" + System.currentTimeMillis() : name;
    }

    /** A usable type when the server only says "some file": kind from the name ("video"), detail from the ending. */
    static String mime(String kind, String fileName) {
        String ext = fileName == null || !fileName.contains(".") ? "" : fileName.substring(fileName.lastIndexOf('.') + 1).toLowerCase(java.util.Locale.ROOT);
        switch (ext) {
            case "jpg": case "jpeg": return "image/jpeg";
            case "mp3": return "audio/mpeg"; case "m4a": case "aac": return "audio/mp4"; case "oga": case "opus": return "audio/ogg";
            case "mkv": return "video/x-matroska"; case "mov": return "video/quicktime"; case "m4v": return "video/mp4"; case "3gp": return "video/3gpp";
            case "": return kind + "/*";
            default: return kind + "/" + ext;
        }
    }

    /** The usual ending for a type, for files whose name has none. */
    static String extension(String mime) {
        String m = mime == null ? "" : mime.toLowerCase(java.util.Locale.ROOT);
        switch (m) {
            case "image/jpeg": return "jpg"; case "audio/mpeg": return "mp3"; case "audio/mp4": return "m4a"; case "video/quicktime": return "mov";
            case "video/x-matroska": return "mkv"; case "video/3gpp": return "3gp"; case "image/svg+xml": return "svg";
            default: String e = m.contains("/") ? m.substring(m.indexOf('/') + 1).replaceAll("[^a-z0-9]", "") : ""; return e.isEmpty() ? "bin" : e;
        }
    }

    // ---- Update 78 ----

    /** Documents a website may hand out, by their ending: the type they are saved as. Programs to install are not among them on purpose. */
    private static final String[][] DOCUMENTS = {
        {"pdf", "application/pdf"}, {"doc", "application/msword"}, {"docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"},
        {"xls", "application/vnd.ms-excel"}, {"xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"},
        {"ppt", "application/vnd.ms-powerpoint"}, {"pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation"},
        {"odt", "application/vnd.oasis.opendocument.text"}, {"ods", "application/vnd.oasis.opendocument.spreadsheet"}, {"odp", "application/vnd.oasis.opendocument.presentation"},
        {"rtf", "application/rtf"}, {"epub", "application/epub+zip"}, {"txt", "text/plain"}, {"md", "text/markdown"}, {"csv", "text/csv"}, {"ics", "text/calendar"}, {"json", "application/json"}, {"xml", "application/xml"},
        {"zip", "application/zip"}, {"7z", "application/x-7z-compressed"}, {"rar", "application/vnd.rar"}, {"tar", "application/x-tar"}, {"gz", "application/gzip"}};
    /** The type to save this file as when it is a document (PDF, Office, text, archive), or "" when it is a page or something else. */
    static String document(String mime, String fileName) {
        String m = mime == null ? "" : mime.toLowerCase(java.util.Locale.ROOT).replaceAll(";.*$", "").trim(), ext = ending(fileName);
        if (m.equals("text/html") || m.equals("application/xhtml+xml")) return "";      // a page, also when its address looks like a file: often a sign-in page
        for (String[] d : DOCUMENTS) if (d[0].equals(ext)) return d[1];
        if (ext.isEmpty()) for (String[] d : DOCUMENTS) if (d[1].equals(m) && !m.equals("text/plain")) return m;
        return "";
    }
    /** The usual ending of a document type, or "". */
    static String documentEnding(String mime) { for (String[] d : DOCUMENTS) if (d[1].equals(mime)) return d[0]; return ""; }
    /** The ending of a file name in small letters, "" without one. */
    static String ending(String fileName) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\.([A-Za-z0-9]{1,6})$").matcher(fileName == null ? "" : fileName.trim());
        return m.find() ? m.group(1).toLowerCase(java.util.Locale.ROOT) : "";
    }

    /** The secure address that shows the same as this link: http becomes https, a link into another app becomes the web page it names. Null when there is none. */
    static String secure(String link) {
        if (link == null) return null; String l = link.trim();
        if (allowed(l)) return l;
        if (l.regionMatches(true, 0, "http://", 0, 7)) { String s = "https://" + l.substring(7); return allowed(s) ? s : null; }
        if (!l.startsWith("intent:")) return null;
        java.util.regex.Matcher back = java.util.regex.Pattern.compile("[;#]S\\.browser_fallback_url=([^;]+)").matcher(l);
        if (back.find()) try { String s = secure(java.net.URLDecoder.decode(back.group(1), "UTF-8")); if (s != null) return s; } catch (Exception ignored) {}
        java.util.regex.Matcher web = java.util.regex.Pattern.compile("^intent://([^#]+)#Intent;(?:.*;)?scheme=https?;").matcher(l);
        return web.find() && allowed("https://" + web.group(1)) ? "https://" + web.group(1) : null;
    }
    /** Why a link is not followed: 'a' it belongs to another app (mail, phone, shop), 'n' it leads to an address inside the phone or the home network, 0 it is only part of the page. */
    static char refused(String link) {
        String l = link == null ? "" : link.trim().toLowerCase(java.util.Locale.ROOT);
        if (l.startsWith("http://") || l.startsWith("https://")) return 'n';
        return l.isEmpty() || l.matches("^(?:about|blob|data|javascript|file|content|chrome|android-app-resource):.*") || !l.contains(":") ? 0 : 'a';
    }

    /** What the owner typed above the page: an address, or words that are searched for with DuckDuckGo. "" when nothing was typed. */
    static String typed(String text) {
        String t = text == null ? "" : text.trim(); if (t.isEmpty()) return "";
        if (t.matches("(?i)^https?://\\S+$")) return "https://" + t.substring(t.indexOf("://") + 3);
        if (t.matches("^(?:[\\p{L}\\p{N}](?:[\\p{L}\\p{N}-]*[\\p{L}\\p{N}])?\\.)+(?:\\p{L}{2,24}|\\d{1,3})(?::\\d{1,5})?(?:[/?#]\\S*)?$")) return "https://" + t;
        try { return "https://duckduckgo.com/?q=" + java.net.URLEncoder.encode(t, "UTF-8"); } catch (java.io.UnsupportedEncodingException e) { return ""; }
    }

    /** A stopped download goes on only when the website sends exactly the part that is still missing. */
    static boolean goesOn(int code, String range, long got, long total) {
        if (code != 206 || range == null || got <= 0) return false;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?i)^\\s*bytes\\s+(\\d{1,18})-\\d{1,18}/(\\d{1,18}|\\*)\\s*$").matcher(range);
        return m.matches() && Long.parseLong(m.group(1)) == got && (total <= 0 || m.group(2).equals("*") || Long.parseLong(m.group(2)) == total);
    }

    /** The time that is left, in steps one can read while it runs. */
    static String left(long seconds) {
        if (seconds < 8) return Lang.t("a few seconds left", "noch wenige Sekunden");
        if (seconds < 90) return Lang.t("about ", "noch etwa ") + (seconds + 9) / 10 * 10 + Lang.t(" s left", " s");
        if (seconds < 3600) return Lang.t("about ", "noch etwa ") + (seconds + 30) / 60 + Lang.t(" min left", " Min.");
        long m = (seconds + 150) / 300 * 5; return Lang.t("about ", "noch etwa ") + m / 60 + " h" + (m % 60 > 0 ? " " + m % 60 + Lang.t(" min", " Min.") : "") + Lang.t(" left", "");
    }
}
