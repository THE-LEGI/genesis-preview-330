package org.genesis.preview;

/** Update 39: the plain rules of the browser view and the players, kept apart so a host test can check them. */
final class ViewerRules {
    private ViewerRules() {}

    /** Only HTTPS, no addresses inside the phone or the home network. Plain rule, checked by a host test. */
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
}
