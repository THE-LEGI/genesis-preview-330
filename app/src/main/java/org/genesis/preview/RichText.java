package org.genesis.preview;

import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.LeadingMarginSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.text.style.TypefaceSpan;

/**
 * Update 56: one place that turns written marks into real formatting, for every window and not only the chat:
 * "# Heading" becomes a large bold line, "**bold**" bold, "*italic*" italic, "- point" a bullet, "---" a line,
 * `code` a fixed-width font. The marks themselves are not shown. Uses the same rules as the chat (ChatFormat).
 */
final class RichText {
    private RichText() {}
    private static final java.util.regex.Pattern MARKS = java.util.regex.Pattern.compile(
        "(?m)^\\s{0,3}#{1,4} \\S|\\*\\*\\S[^\\n]*?\\*\\*|^\\s{0,3}-{3,}\\s*$|^\\s{0,3}[-*] \\S|`[^`\\n]+`");
    private static final java.util.regex.Pattern RULE_LINE = java.util.regex.Pattern.compile("(?m)^\\s*-{3,}\\s*$");

    /** True when the text holds marks worth formatting. */
    static boolean marked(CharSequence text) { return text != null && text.length() <= 20000 && MARKS.matcher(text).find(); }

    /** Notes written in two languages with a line of dashes between them: the half for the app language. Which one comes first does not matter; when that is not clear, German does, as in every version up to 78. */
    static String half(String notes, boolean german) {
        if (notes == null) return "";
        String[] parts = RULE_LINE.split(notes, 2);
        if (parts.length < 2 || parts[0].trim().length() < 40 || parts[1].trim().length() < 40) return notes.trim();
        boolean english = "en".equals(VoicePolicy.language(parts[0], "de")) && "de".equals(VoicePolicy.language(parts[1], "en"));
        return (german != english ? parts[0] : parts[1]).trim();
    }

    /** A program with its colours (CodeInk). */
    static CharSequence code(String code, String language, Motion.Look look) {
        if (code == null) return "";
        try {
            java.util.List<int[]> marks = CodeInk.marks(code, language); if (marks.isEmpty()) return code;
            SpannableStringBuilder out = new SpannableStringBuilder(code); for (int[] m : marks) out.setSpan(new ForegroundColorSpan(CodeInk.color(m[2], look.light)), m[0], m[1], Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            return out;
        } catch (RuntimeException e) { return code; }
    }

    static CharSequence of(String text, float density) {
        try {
            ChatFormat.Styled f = ChatFormat.inline(ChatFormat.plainMath(text == null ? "" : text.trim()));
            SpannableStringBuilder out = new SpannableStringBuilder(f.text); int flags = Spanned.SPAN_EXCLUSIVE_EXCLUSIVE;
            for (int[] span : f.spans) {
                int a = Math.max(0, Math.min(span[0], out.length())), e = Math.max(a, Math.min(span[1], out.length())); if (a == e) continue;
                switch (span[2]) {
                    case ChatFormat.BOLD: out.setSpan(new StyleSpan(Typeface.BOLD), a, e, flags); break;
                    case ChatFormat.CODE: out.setSpan(new TypefaceSpan("monospace"), a, e, flags); out.setSpan(new BackgroundColorSpan(0x33FFFFFF), a, e, flags); break;
                    case ChatFormat.HEADING: out.setSpan(new StyleSpan(Typeface.BOLD), a, e, flags); out.setSpan(new RelativeSizeSpan(1.3f), a, e, flags); out.setSpan(new ForegroundColorSpan(0xFFD6CBFF), a, e, flags); break;
                    case ChatFormat.SUBHEADING: out.setSpan(new StyleSpan(Typeface.BOLD), a, e, flags); out.setSpan(new RelativeSizeSpan(1.15f), a, e, flags); break;
                    case ChatFormat.ITALIC: out.setSpan(new StyleSpan(Typeface.ITALIC), a, e, flags); break;
                    case ChatFormat.RULE: out.setSpan(new ForegroundColorSpan(0xFF6E6A80), a, e, flags); break;
                    default:
                        int end = e < out.length() && out.charAt(e) == '\n' ? e + 1 : e;
                        if (a == 0 || out.charAt(a - 1) == '\n') out.setSpan(new LeadingMarginSpan.Standard(Math.round(4 * density), Math.round((span[2] == ChatFormat.BULLET ? 18 : 22) * density)), a, end, Spanned.SPAN_PARAGRAPH);
                }
            }
            return out;
        } catch (RuntimeException e) { return text == null ? "" : text; }
    }
}
