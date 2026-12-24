package org.genesis.preview;

/** Update 39: the plain rules of the browser view and the players, kept apart so a host test can check them. */
final class ViewerRules {
    /** Whether a file of this size fits: unknown sizes and unknown free space count as fitting. */
    static boolean fits(long need, long free) { return need <= 0 || free < 0 || free >= need + 32L * 1024 * 1024; }
    private ViewerRules() {}

    /** Only HTTPS, no addresses inside the phone or the home network. Plain rule, checked by a host test. */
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
