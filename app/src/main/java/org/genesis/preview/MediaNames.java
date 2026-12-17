package org.genesis.preview;

import java.util.Locale;

/** File names for exported creations (Update 31). Pure Java so host tests can check it. */
final class MediaNames {
    private MediaNames() {}

    static String extension(String mime) {
        switch (mime == null ? "" : mime) {
            case "image/png": return ".png";
            case "image/jpeg": return ".jpg";
            case "video/mp4": return ".mp4";
            case "text/html": return ".html";
            case "application/json": return ".json";
            case "application/pdf": return ".pdf";
            case "application/vnd.openxmlformats-officedocument.wordprocessingml.document": return ".docx";
            case "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet": return ".xlsx";
            case "application/vnd.openxmlformats-officedocument.presentationml.presentation": return ".pptx";
            default: return "";
        }
    }

    /** A safe file name: letters, digits, spaces, dashes; at most 60 characters plus the extension. */
    static String fileName(String title, String mime) {
        String t = title == null ? "" : title.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]+", " ").replaceAll("\\s+", " ").trim();
        t = t.replaceAll("^[.\\s]+", "");
        if (t.length() > 60) t = t.substring(0, 60).trim();
        if (t.isEmpty()) t = "GENESIS";
        String ext = extension(mime);
        return t.toLowerCase(Locale.ROOT).endsWith(ext) ? t : t + ext;
    }
}
