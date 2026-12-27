package org.genesis.preview;

import android.app.AlertDialog;
import android.widget.TextView;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Update 78: whose open work she uses, and under which terms. */
final class Licences extends Windows {
    private final GenWindows.Host h;
    Licences(GenWindows.Host host) { super(host); h = host; }

    void open() {
        final ListWindow[] w = new ListWindow[1];
        w[0] = ListWindow.open(a, h.window().setNegativeButton(close(), null), Lang.t("Licences", "Lizenzen"), "", (item, row) -> h.from(w[0].dialog, () -> read(item.title.toString(), (String) item.about)), window -> {
            List<ListWindow.Item> out = new ArrayList<>();
            add(out, R.drawable.ic_cpu, Lang.t("Models and engines", "Modelle und Motoren"), Lang.t("Language, pictures, eyes, ears, exam tasks", "Sprache, Bilder, Augen, Ohren, Prüfungsaufgaben"), "models.txt");
            add(out, R.drawable.ic_books, Lang.t("Offline knowledge and live data", "Offline-Wissen und Live-Daten"), Lang.t("Wikipedia, dictionaries, weather, news", "Wikipedia, Wörterbücher, Wetter, Nachrichten"), "knowledge.txt");
            add(out, R.drawable.ic_brackets_curly, Lang.t("Programming languages", "Programmiersprachen"), Lang.t("Python, Java, C++ and more", "Python, Java, C++ und mehr"), "languages.txt");
            add(out, R.drawable.ic_puzzle_piece, Lang.t("Modules for her programs", "Bausteine für ihre Programme"), Lang.t("Sounds, physics, confetti, code checker", "Klänge, Physik, Konfetti, Code-Prüfer"), "modules.txt");
            add(out, R.drawable.ic_palette, Lang.t("Signs", "Zeichen"), Lang.t("The icons of this app", "Die Symbole dieser App"), "icons.txt"); window.show(out);
        });
    }
    private static void add(List<ListWindow.Item> out, int icon, String title, String about, String file) { out.add(new ListWindow.Item(icon, title, about, false, file)); }
    private void read(String title, String file) {
        String text; try (InputStream in = a.getAssets().open("licences/" + file)) { java.io.ByteArrayOutputStream all = new java.io.ByteArrayOutputStream(); byte[] part = new byte[16384]; int n; while ((n = in.read(part)) > 0) all.write(part, 0, n); text = new String(all.toByteArray(), StandardCharsets.UTF_8); } catch (IOException e) { text = Lang.t("I cannot read this text.", "Ich kann diesen Text nicht lesen."); }
        TextView t = text(text.trim(), Cards.LABEL, LOOK.text); t.setTextIsSelectable(true); t.setPadding(px(22), px(4), px(22), px(12)); AlertDialog.Builder b = h.window().setTitle(title).setView(scroll(t)).setNegativeButton(back(), null); b.show();
    }
}
