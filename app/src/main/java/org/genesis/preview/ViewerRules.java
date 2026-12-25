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
}
