package org.genesis.preview;

import android.app.AlertDialog;
import android.text.SpannableStringBuilder;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Update 78: the windows behind the page "Memory": what the owner told her, what she learned, her reports, the pages she
 * read, the chats, the corrections and rules, the ratings. Everything can be read here, and everything can be deleted.
 */
final class MemoryWindows extends Windows {
    interface Host extends GenWindows.Host {
        /** Something only the owner may do. The passphrase is asked for first when one is set. */
        void owner(String title, Act act);
        /** Opens one of the chats; 0: a new one. */
        void chat(int id);
        /** The open chat may have changed: it is drawn again. */
        void redraw();
        /** Puts words into the writing bar and shows the chat. Nothing is sent. */
        void write(String text);
        /** Opens a page in her browser. */
        void site(String address);
        /** Her notes have changed: the memory model reads them again when there is time. */
        void noted();
    }

    private static final int PART = 100;                                      // so many entries of a long list are read at once
    private final Host h;
    MemoryWindows(Host host) { super(host); h = host; }

    // ---- shared ----

    /** The third button copies the words and leaves the window open. */
    void copies(AlertDialog d, final String words) { stays(d, AlertDialog.BUTTON_NEUTRAL, () -> { copy(words); h.tell(Lang.t("Copied.", "Kopiert.")); }); }

    /** A list of her notes, newest first, in parts. {@code key} is the command and the name of the list in its answer. */
    private void notes(ListWindow window, String key, int before, Function<JSONObject, ListWindow.Item> line) {
        h.ask(key, before == 0 ? data("limit", PART) : data("limit", PART, "before", before), r -> {
            JSONArray all = list(r, key); List<ListWindow.Item> out = new ArrayList<>(); for (int i = 0; i < all.length(); i++) out.add(line.apply(all.optJSONObject(i)));
            final int last = all.length() == 0 ? 0 : all.optJSONObject(all.length() - 1).optInt("id"); ListWindow.Reads next = all.length() < PART ? null : w -> notes(w, key, last, line);
            if (before == 0) window.show(out, next); else window.add(out, next);
        });
    }
    /** Deletes something for good, closes the window and lets the list behind it read itself again. */
    private Runnable gone(final AlertDialog[] window, final String title, final String command, final JSONObject what) {
        return () -> h.owner(title, password -> h.ask(command, with(what, "password", password, "confirmed", true), r -> { h.noted(); h.changed(); if (window[0] != null) window[0].dismiss(); }));
    }
    /** A page that a text of hers names, as a row that opens it. */
    private View source(String line) {
        int cut = line.lastIndexOf("https://"); final String address = cut < 0 ? "" : line.substring(cut).trim(); String name = cut < 0 ? line : line.substring(0, cut).replaceAll("[\\s—–-]+$", "").trim();
        Cards.Row r = new Cards.Row(a, LOOK, address.isEmpty() ? R.drawable.ic_file_text : R.drawable.ic_globe_simple, name.isEmpty() ? PictureSaver.site(address) : name, name.isEmpty() || address.isEmpty() ? "" : PictureSaver.site(address), address.isEmpty() ? Cards.none(a) : null);
        r.setPadding(0, px(8), 0, px(8)); r.setBackground(address.isEmpty() ? null : Cards.touch(a, LOOK, 0, Cards.SMALL)); r.title.setTextSize(Cards.DETAIL); if (!address.isEmpty()) { r.setClickable(true); r.setFocusable(true); r.setOnClickListener(v -> h.site(address)); } return r;
    }

    // ---- what the owner told her ----

    void save() {
        final EditText e = field(Lang.t("For example: the spare key lies under the blue flower pot", "Zum Beispiel: Der Ersatzschlüssel liegt unter dem blauen Blumentopf"), 3); LinearLayout box = column(); box.addView(e, below(px(4)));
        box.addView(text(Lang.t("I use it when it fits what we talk about. It stays encrypted on this phone.", "Ich nutze es, wenn es zu unserem Gespräch passt. Es bleibt verschlüsselt auf diesem Handy."), Cards.DETAIL, LOOK.soft));
        AlertDialog d = h.window().setTitle(Lang.t("What shall I remember?", "Was soll ich mir merken?")).setView(scroll(box)).setNegativeButton(cancel(), null).setPositiveButton(Lang.t("Save", "Speichern"), null).show(); quiet(d); needs(d, e, 2, "");
        saves(d, () -> h.ask("remember", data("text", e.getText().toString().trim()), r -> { d.dismiss(); h.tell(Lang.t("I remember it.", "Ich habe es mir gemerkt.")); h.noted(); h.changed(); }));
    }
    void told() {
        final ListWindow[] w = new ListWindow[1];
        w[0] = ListWindow.open(a, h.window().setNegativeButton(close(), null).setPositiveButton(Lang.t("Save a note", "Notiz speichern"), null), Lang.t("What you told me", "Was du mir gesagt hast"),
            Lang.t("Nothing yet. Tell me something about you in the chat, or save a note.", "Noch nichts. Erzähl mir im Chat etwas über dich oder speichere eine Notiz."), (item, row) -> h.from(w[0].dialog, () -> tell((JSONObject) item.about)),
            window -> notes(window, "owner_notes", 0));
        leads(w[0].dialog, AlertDialog.BUTTON_POSITIVE, this::save);
    }
    /** The owner's notes come in an answer of their own form. */
    private void notes(ListWindow window, String key, int before) {
        h.ask(key, data("limit", PART, "before", before), r -> {
            JSONArray all = list(r, "notes"); List<ListWindow.Item> out = new ArrayList<>();
            for (int i = 0; i < all.length(); i++) { JSONObject n = all.optJSONObject(i); out.add(new ListWindow.Item(n.optBoolean("pinned") ? R.drawable.ic_push_pin : R.drawable.ic_user_circle, n.optString("text"), origin(n), false, n)); }
            final int last = all.length() == 0 ? 0 : all.optJSONObject(all.length() - 1).optInt("id"); ListWindow.Reads next = r.optBoolean("more") ? w -> notes(w, key, last) : null;
            if (before == 0) window.show(out, next); else window.add(out, next);
        });
    }
    private static String origin(JSONObject n) { return day(n.optString("created")) + (n.optBoolean("auto") ? Lang.t(" · I noticed it in a chat", " · im Chat gemerkt") : "") + (n.optBoolean("pinned") ? Lang.t(" · always at hand", " · immer dabei") : ""); }
    /** One note of the owner: read it, correct it, delete it. */
    void tell(final JSONObject n) {
        final int id = n.optInt("id"); final String before = n.optString("text"); final AlertDialog[] d = new AlertDialog[1]; LinearLayout box = column(); final EditText e = field("", 2); e.setText(before); box.addView(e, below(px(4)));
        String when = n.has("when") ? day(n.optString("when")) : origin(n); if (!when.isEmpty()) box.addView(text(when, Cards.LABEL, LOOK.soft));
        box.addView(last(d, Lang.t("Hold to delete", "Zum Löschen halten"), gone(d, Lang.t("Delete this note", "Notiz löschen"), "owner_note_delete", data("id", id))));
        d[0] = h.window().setTitle(Lang.t("You told me", "Du hast mir gesagt")).setView(scroll(box)).setNegativeButton(back(), null).setPositiveButton(Lang.t("Save", "Speichern"), null).show(); quiet(d[0]); needs(d[0], e, 1, before);
        saves(d[0], () -> h.ask("owner_note_change", data("id", id, "text", e.getText().toString().trim(), "confirmed", true), r -> { d[0].dismiss(); h.tell(Lang.t("I remember it this way now.", "Ich merke es mir jetzt so.")); h.noted(); h.changed(); }));
    }

    // ---- what she learned ----

    void facts() {
        final ListWindow[] w = new ListWindow[1];
        w[0] = ListWindow.open(a, h.window().setNegativeButton(close(), null), Lang.t("What I learned", "Was ich gelernt habe"),
            Lang.t("Nothing yet. When I finish a report, I keep its proven statements here, each with its source.", "Noch nichts. Wenn ich einen Bericht fertig habe, behalte ich hier seine belegten Aussagen, jede mit ihrer Quelle."), (item, row) -> h.from(w[0].dialog, () -> fact((JSONObject) item.about)),
            window -> notes(window, "facts", 0, f -> new ListWindow.Item(proof(f), f.optString("fact"), day(f.optString("created")) + " · " + brief(f.optString("task"), 70), false, f)));
    }
    private static int proof(JSONObject f) { String c = f.optString("check"); return c.startsWith("confirmed") ? R.drawable.ic_seal_check : c.startsWith("sources disagree") ? R.drawable.ic_warning_circle : R.drawable.ic_graduation_cap; }
    void fact(final JSONObject f) {
        final AlertDialog[] d = new AlertDialog[1]; LinearLayout box = column(); String check = f.optString("check"), when = f.optString("created"); box.addView(reading(f.optString("fact")));
        SpannableStringBuilder line = new SpannableStringBuilder(Icons.line(a, proof(f), Icons.SMALL, check.startsWith("confirmed") ? Lang.t("A second source says the same.", "Eine zweite Quelle sagt dasselbe.") : check.startsWith("sources disagree") ? Lang.t("Sources disagree about this.", "Quellen sind sich hier nicht einig.") : Lang.t("I have one source for this so far.", "Dafür habe ich bisher eine Quelle.")));
        box.addView(text(line, Cards.DETAIL, LOOK.soft)); if (!check.isEmpty()) box.addView(text(check, Cards.LABEL, LOOK.soft));
        box.addView(text(Lang.t("From: ", "Aus: ") + f.optString("task") + " · " + day(when), Cards.DETAIL, LOOK.soft)); JSONArray sources = list(f, "sources"); for (int i = 0; i < sources.length(); i++) box.addView(source(sources.optString(i)));
        box.addView(last(d, Lang.t("Hold to forget this", "Halten: das vergessen"), gone(d, Lang.t("Forget this key fact", "Merksatz vergessen"), "fact_delete", data("id", f.optInt("id")))));
        d[0] = h.window().setTitle(Lang.t("Key fact", "Merksatz")).setView(scroll(box)).setNegativeButton(back(), null).show();
    }

    // ---- her reports ----

    void reports() {
        final ListWindow[] w = new ListWindow[1];
        w[0] = ListWindow.open(a, h.window().setNegativeButton(close(), null), Lang.t("My reports", "Meine Berichte"),
            Lang.t("No report yet. Write \"Task: …\" in the chat, or give me a question on the Gen page.", "Noch kein Bericht. Schreib „Aufgabe: …“ in den Chat oder gib mir eine Frage auf der Seite Gen."), (item, row) -> h.from(w[0].dialog, () -> report((JSONObject) item.about)),
            window -> notes(window, "reports", 0, r -> { String task = r.optString("task"); boolean own = task.contains(" — open point: ") || task.contains(" — offener Punkt: "); return new ListWindow.Item(R.drawable.ic_file_text, brief(task, 160), day(r.optString("created")) + (own ? Lang.t(" · I went on by myself", " · ich habe allein weitergemacht") : "") + (r.optString("open").isEmpty() ? "" : Lang.t(" · something is open", " · etwas ist offen")), false, r); }));
    }
    /** One report, to read, to go on with, to copy or to delete. {@code entry} needs its {@code id}; {@code open} is the point she could not answer. */
    void report(final JSONObject entry) {
        h.ask("report", data("id", entry.optInt("id")), r -> {
            final String task = r.optString("task"), open = entry.optString("open"), words = r.optString("text"); final AlertDialog[] d = new AlertDialog[1]; LinearLayout box = column(); box.addView(reading(words));
            box.addView(last(d, Lang.t("Hold to delete", "Zum Löschen halten"), gone(d, Lang.t("Delete this report", "Bericht löschen"), "report_delete", data("id", entry.optInt("id")))));
            d[0] = h.window().setTitle(brief(task, 90)).setView(scroll(box)).setNegativeButton(back(), null).setNeutralButton(Lang.t("Copy", "Kopieren"), null)
                .setPositiveButton(Lang.t("Go on with it", "Weiter daran arbeiten"), (x, w) -> { String next = Lang.t("Task: ", "Aufgabe: ") + (open.isEmpty() ? task : open + " (" + task + ")"); h.write(next.length() > 400 ? next.substring(0, 400) : next); }).show(); copies(d[0], task + "\n\n" + words);
        });
    }

    // ---- the pages she read ----

    void pages() {
        final ListWindow[] w = new ListWindow[1];
        w[0] = ListWindow.open(a, h.window().setNegativeButton(close(), null).setNeutralButton(Lang.t("Delete all", "Alle löschen"), null), Lang.t("Pages I have read", "Seiten, die ich gelesen habe"),
            Lang.t("No page yet. I keep every page I read for an answer or a study, and I use it again later.", "Noch keine Seite. Ich behalte jede Seite, die ich für eine Antwort oder ein Thema lese, und nutze sie später wieder."), (item, row) -> h.from(w[0].dialog, () -> h.ask("memory_note", data("page", ((JSONObject) item.about).optString("id")), this::page)),
            window -> pages(window, 0));
        leads(w[0].dialog, AlertDialog.BUTTON_NEUTRAL, this::clear); w[0].only(AlertDialog.BUTTON_NEUTRAL);
    }
    private void pages(ListWindow window, int skip) {
        h.ask("library", data("limit", PART, "skip", skip), r -> {
            JSONArray all = list(r, "newest"); List<ListWindow.Item> out = new ArrayList<>(); if (skip == 0 && r.optInt("pages") > 0) window.title(Lang.t("Pages I have read", "Seiten, die ich gelesen habe") + " (" + r.optInt("pages") + ")");
            for (int i = 0; i < all.length(); i++) { JSONObject p = all.optJSONObject(i); out.add(new ListWindow.Item(R.drawable.ic_globe_simple, p.optString("title"), day(p.optString("day")) + " · " + PictureSaver.site(p.optString("url")), false, p)); }
            ListWindow.Reads next = all.length() < PART ? null : w -> pages(w, skip + PART); if (skip == 0) window.show(out, next); else window.add(out, next);
        });
    }
    /** One page, or something else she read, as {@code memory_note} answers it. */
    void page(final JSONObject p) {
        final AlertDialog[] d = new AlertDialog[1]; final String address = p.optString("link"), words = p.optString("text"); LinearLayout box = column(); if (!address.isEmpty()) box.addView(source(address));
        box.addView(text(day(p.optString("when")) + (p.optString("topic").isEmpty() ? "" : Lang.t(" · read for: ", " · gelesen für: ") + p.optString("topic")), Cards.LABEL, LOOK.soft)); box.addView(reading(words.length() > 20000 ? words.substring(0, 20000) + " …" : words));
        box.addView(last(d, Lang.t("Hold to delete", "Zum Löschen halten"), gone(d, Lang.t("Delete this page", "Seite löschen"), "memory_forget", p.has("page") ? data("page", p.optString("page")) : data("id", p.optInt("id")))));
        AlertDialog.Builder b = h.window().setTitle(brief(p.optString("title"), 90)).setView(scroll(box)).setNegativeButton(back(), null); if (!address.isEmpty()) b.setPositiveButton(Lang.t("Open the page", "Seite öffnen"), null); d[0] = b.show(); stays(d[0], AlertDialog.BUTTON_POSITIVE, () -> h.site(address));
    }
    private void clear() {
        final AlertDialog[] d = new AlertDialog[1]; LinearLayout box = column(); box.addView(text(Lang.t("My reports and key facts stay. I can read the pages again when I need them.", "Meine Berichte und Merksätze bleiben. Ich kann die Seiten wieder lesen, wenn ich sie brauche."), Cards.READ, LOOK.text));
        box.addView(last(d, Lang.t("Hold to delete all pages", "Halten: alle Seiten löschen"), gone(d, Lang.t("Delete all pages", "Alle Seiten löschen"), "library_clear", data()))); d[0] = h.window().setTitle(Lang.t("Delete all pages I have read?", "Alle gelesenen Seiten löschen?")).setView(box).setNegativeButton(cancel(), null).show();
    }

    // ---- the chats ----

    void chats() {
        final ListWindow[] w = new ListWindow[1];
        w[0] = ListWindow.open(a, h.window().setNegativeButton(close(), null).setPositiveButton(Lang.t("New chat", "Neuer Chat"), (d, x) -> h.chat(0)), Lang.t("Conversations", "Unterhaltungen"), Lang.t("No chat yet.", "Noch kein Chat."),
            (item, row) -> h.chat(((JSONObject) item.about).optInt("id")),
            window -> h.ask("conversations_list", data(), r -> {
                List<ListWindow.Item> out = new ArrayList<>(); JSONArray all = list(r, "conversations");
                for (int i = 0; i < all.length(); i++) {
                    JSONObject c = all.optJSONObject(i); boolean open = c.optBoolean("active"); int n = c.optInt("turns"); String preview = c.optString("preview");
                    out.add(new ListWindow.Item(c.optBoolean("pinned") ? R.drawable.ic_push_pin : c.optBoolean("from_gen") ? R.drawable.ic_stat_gen : R.drawable.ic_chat_circle, c.optString("title"), (open ? Lang.t("Open now · ", "Gerade offen · ") : "") + (n == 1 ? Lang.t("1 message", "1 Nachricht") : n + Lang.t(" messages", " Nachrichten")) + (preview.isEmpty() ? "" : "\n" + preview), open, c));
                }
                window.show(out);
            }));
        w[0].more((item, dots) -> chat(w[0], (JSONObject) item.about, dots));
    }
    private void chat(final ListWindow window, final JSONObject c, View dots) {
        final int id = c.optInt("id"); final boolean pinned = c.optBoolean("pinned"); final String title = c.optString("title");
        Origin.menu(a, dots, new CharSequence[]{Icons.line(a, R.drawable.ic_pencil_simple, Icons.MID, Lang.t("  Rename", "  Umbenennen")), Icons.line(a, R.drawable.ic_push_pin, Icons.MID, pinned ? Lang.t("  Unpin", "  Lösen") : Lang.t("  Pin to top", "  Oben anheften")), Icons.line(a, R.drawable.ic_trash, Icons.MID, Lang.t("  Delete", "  Löschen"))}, new Runnable[]{
            () -> h.from(window.dialog, () -> {
                final EditText e = field(Lang.t("Name", "Name"), 1); e.setText(title); e.setSingleLine(true); LinearLayout box = column(); box.addView(e, below(px(4)));
                AlertDialog d = h.window().setTitle(Lang.t("Rename", "Umbenennen")).setView(box).setNegativeButton(cancel(), null).setPositiveButton(Lang.t("Save", "Speichern"), null).show(); quiet(d); needs(d, e, 1, title); saves(d, () -> h.ask("conversation_rename", data("id", id, "title", e.getText().toString().trim()), r -> d.dismiss()));
            }),
            () -> h.ask("conversation_pin", data("id", id, "pinned", !pinned), r -> window.again()),
            () -> h.from(window.dialog, () -> {
                final AlertDialog[] d = new AlertDialog[1]; LinearLayout box = column(); box.addView(text(Lang.t("Its messages are removed for good. What you told me and what I learned stays.", "Seine Nachrichten werden endgültig entfernt. Was du mir gesagt hast und was ich gelernt habe, bleibt."), Cards.READ, LOOK.text));
                box.addView(last(d, Lang.t("Hold to delete", "Zum Löschen halten"), () -> h.ask("conversation_delete", data("id", id, "confirmed", true), r -> { if (c.optBoolean("active")) h.redraw(); h.changed(); d[0].dismiss(); })));
                d[0] = h.window().setTitle(brief(title, 60)).setView(box).setNegativeButton(cancel(), null).show();
            })});
    }

    // ---- corrections, rules and ratings ----

    void lessons() {
        final ListWindow[] w = new ListWindow[1];
        w[0] = ListWindow.open(a, h.window().setNegativeButton(close(), null).setNeutralButton(Lang.t("Forget all", "Alle vergessen"), null), Lang.t("Your corrections and rules", "Deine Korrekturen und Regeln"),
            Lang.t("Nothing yet. Correct me in the chat (\"No, …\") or give me a rule (\"From now on …\"). I show you each time what I keep. I learn only from your words, never from which answers you like.", "Noch nichts. Korrigiere mich im Chat („Nein, …“) oder gib mir eine Regel („Ab jetzt …“). Ich zeige dir jedes Mal, was ich behalte. Ich lerne nur aus deinen Worten, nie daraus, welche Antworten dir gefallen."),
            (item, row) -> h.from(w[0].dialog, () -> lesson((JSONObject) item.about)), window -> h.ask("lessons", data("language", Lang.code()), r -> {
                List<ListWindow.Item> out = new ArrayList<>(); JSONArray all = list(r, "items"); for (int i = 0; i < all.length(); i++) { JSONObject x = all.optJSONObject(i); boolean rule = "rule".equals(x.optString("kind")); out.add(new ListWindow.Item(rule ? R.drawable.ic_list_checks : R.drawable.ic_pencil_simple, x.optString("text"), used(x, rule), false, x)); }
                window.show(out);
            }));
        leads(w[0].dialog, AlertDialog.BUTTON_NEUTRAL, this::forget); w[0].only(AlertDialog.BUTTON_NEUTRAL);
    }
    private static String used(JSONObject x, boolean rule) { int n = x.optInt("used"); return (rule ? Lang.t("Rule", "Regel") : Lang.t("Correction", "Korrektur")) + " · " + day(x.optString("created")) + " · " + (n == 0 ? Lang.t("not used yet", "noch nicht benutzt") : n == 1 ? Lang.t("used once", "einmal benutzt") : Lang.t("used " + n + " times", n + "-mal benutzt")); }
    private void lesson(final JSONObject x) {
        final AlertDialog[] d = new AlertDialog[1]; boolean rule = "rule".equals(x.optString("kind")); LinearLayout box = column(); box.addView(reading(x.optString("text"))); box.addView(text(used(x, rule), Cards.DETAIL, LOOK.soft));
        box.addView(last(d, Lang.t("Hold to forget this", "Halten: das vergessen"), () -> h.ask("lesson_forget", data("id", x.optInt("id")), r -> { h.changed(); d[0].dismiss(); }))); d[0] = h.window().setTitle(rule ? Lang.t("Your rule", "Deine Regel") : Lang.t("Your correction", "Deine Korrektur")).setView(scroll(box)).setNegativeButton(back(), null).show();
    }
    private void forget() {
        final AlertDialog[] d = new AlertDialog[1]; LinearLayout box = column(); box.addView(text(Lang.t("All corrections and rules go. Chats and notes stay.", "Alle Korrekturen und Regeln verschwinden. Chats und Notizen bleiben."), Cards.READ, LOOK.text));
        box.addView(last(d, Lang.t("Hold to forget all", "Halten: alle vergessen"), () -> h.ask("lesson_forget", data("all", true, "confirmed", true), r -> { h.changed(); d[0].dismiss(); }))); d[0] = h.window().setTitle(Lang.t("Forget all corrections and rules?", "Alle Korrekturen und Regeln vergessen?")).setView(box).setNegativeButton(cancel(), null).show();
    }
    void ratings() {
        h.ask("feedback_summary", data("language", Lang.code()), r -> {
            final AlertDialog[] d = new AlertDialog[1]; LinearLayout box = column(); int up = r.optInt("up"), down = r.optInt("down");
            if (up + down > 0) box.addView(text(new SpannableStringBuilder(Icons.line(a, R.drawable.ic_thumbs_up, Icons.MID, "  " + up + "        ")).append(Icons.line(a, R.drawable.ic_thumbs_down, Icons.MID, "  " + down)), Cards.TITLE, LOOK.text));
            box.addView(text((up + down == 0 ? Lang.t("No rating yet. ", "Noch keine Bewertung. ") : "") + Lang.t("Ratings never change how I write. I do not use an answer again that you marked as wrong.", "Bewertungen ändern nie, wie ich schreibe. Eine Antwort, die du als falsch markiert hast, benutze ich nicht wieder."), Cards.READ, LOOK.text));
            if (up + down > 0) box.addView(last(d, Lang.t("Hold to remove all ratings", "Halten: alle Bewertungen entfernen"), () -> h.ask("feedback_reset", data("confirmed", true, "language", Lang.code()), x -> { h.changed(); d[0].dismiss(); })));
            d[0] = h.window().setTitle(Lang.t("Your ratings", "Deine Bewertungen")).setView(box).setNegativeButton(close(), null).show();
        });
    }

    // ---- what the search found ----

    /** Opens one entry of an answer of {@code memory_find}. */
    void found(JSONObject x) {
        int id = x.optInt("id");
        switch (x.optString("kind")) {
            case "chat": h.chat(id); return;
            case "report": report(data("id", id)); return;
            case "page": if (x.has("page")) { h.ask("memory_note", data("page", x.optString("page")), this::page); return; } break;
            default:
        }
        note(id);
    }
    /** Every entry of one kind that fits the words. */
    void every(final String words, final String kind, String title) {
        final ListWindow[] w = new ListWindow[1];
        w[0] = ListWindow.open(a, h.window().setNegativeButton(close(), null), title + ": " + words, Lang.t("Nothing fits any more.", "Es passt nichts mehr."), (item, row) -> h.from(w[0].dialog, () -> found((JSONObject) item.about)), window -> h.ask("memory_find", data("text", words, "kind", kind, "limit", 200), r -> {
            List<ListWindow.Item> out = new ArrayList<>(); JSONArray all = list(r, "items"); for (int i = 0; i < all.length(); i++) { JSONObject x = all.optJSONObject(i); out.add(new ListWindow.Item(MemoryPage.sign(kind), MemoryPage.mark(MemoryPage.head(x), words, LOOK), MemoryPage.mark(MemoryPage.rest(x), words, LOOK), false, x)); } window.show(out);
        }));
    }
    /** Opens any of her notes by its number: a report, a key fact, a page, something of the owner, or her own work. */
    void note(final int id) {
        h.ask("memory_note", data("id", id), n -> {
            switch (n.optString("kind")) {
                case "report": report(data("id", id)); return;
                case "fact": fact(n.optJSONObject("fact")); return;
                case "you": tell(n); return;
                case "page": page(n); return;
                default:
            }
            final String words = n.optString("text"); LinearLayout box = column(); box.addView(reading(words)); box.addView(text(day(n.optString("when")), Cards.LABEL, LOOK.soft));
            copies(h.window().setTitle(brief(n.optString("title"), 90)).setView(scroll(box)).setNegativeButton(back(), null).setNeutralButton(Lang.t("Copy", "Kopieren"), null).show(), words);
        });
    }
}
