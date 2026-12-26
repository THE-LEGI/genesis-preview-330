package org.genesis.preview;

import android.app.Activity;
import android.app.AlertDialog;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.json.JSONArray;
import org.json.JSONObject;

/** Update 78: the windows behind her page: what she is doing, what waits, what she wrote, what she thought, something new to do for her, and how she gets better. */
final class GenWindows extends Windows {
    interface Then { void then(JSONObject answer); }
    interface Host {
        Activity activity();
        /** A window of Gen that knows which window it was opened from. */
        AlertDialog.Builder window();
        /** The same for one step on the way: when the owner has saved or removed something in it, it leads back to the window before. */
        AlertDialog.Builder step();
        /** Does something that may open another window. That one then leads back to {@code from}. */
        void from(AlertDialog from, Runnable open);
        /** Asks her head beside the main thread and answers on it. A problem is shown by the app; then nothing comes back. */
        void ask(String command, JSONObject data, Then then);
        /** Something about her has changed: her page reads itself again. */
        void changed();
        /** One sentence for the owner. */
        void tell(String text);
        /** The owner answers one of her messages. {@code kept} runs when her head has the words. */
        void reply(String id, String text, Runnable kept);
        /** The owner gives her questions to find out by herself, one per line. {@code left} gets the lines she could not take ("" when she took all); the reasons are shown by the app. */
        void goal(String text, Consumer<String> left);
        /** What she does at this moment, or why she waits. */
        String state();
        /** Lets her begin with her next piece of work right now. */
        void begin();
        /** One of her programs shall stand among the things of the owner. */
        void keep(JSONObject program);
    }

    private final Host h;
    GenWindows(Host host) { super(host); h = host; }

    // ---- what she does now ----

    void now(JSONObject mind) {
        JSONObject work = mind.optJSONObject("work"), focus = mind.optJSONObject("focus"); final String doing = work == null ? "" : work.optString("doing"); LinearLayout box = column();
        box.addView(text(h.state(), Cards.READ, LOOK.text));
        if (!doing.isEmpty()) {
            String why = focus == null ? "" : focus.optString("why"); if (!why.isEmpty()) box.addView(text(Lang.t("Why I chose this: ", "Warum ich das gewählt habe: ") + why + ".", Cards.READ, LOOK.text));
            box.addView(text(Lang.t("Begun ", "Begonnen ") + work.optString("since") + Lang.t(", step ", ", Schritt ") + (work.optInt("steps") + 1) + ".", Cards.DETAIL, LOOK.soft));
            box.addView(text(Lang.t("When you set this aside, I leave it alone until tomorrow. What I have found so far stays.", "Wenn du das zurückstellst, lasse ich es bis morgen ruhen. Was ich schon gefunden habe, bleibt."), Cards.DETAIL, LOOK.soft));
        } else box.addView(text(Lang.t("I choose my next piece of work by my needs, by what you gave me and by what is still open.", "Ich wähle meine nächste Arbeit nach meinen Bedürfnissen, nach dem, was du mir gegeben hast, und nach dem, was noch offen ist."), Cards.DETAIL, LOOK.soft));
        AlertDialog.Builder b = h.window().setTitle(doing.isEmpty() ? Lang.t("What I do now", "Was ich gerade tue") : GenPage.capital(doing)).setView(scroll(box)).setNegativeButton(close(), null);
        if (doing.isEmpty()) b.setPositiveButton(Lang.t("Begin now", "Jetzt anfangen"), (d, w) -> h.begin());
        else b.setNeutralButton(Lang.t("Set aside", "Zurückstellen"), (d, w) -> h.ask("work_drop", data("what", "job"), r -> { h.tell(Lang.t("I set it aside until tomorrow.", "Ich stelle es bis morgen zurück.")); h.changed(); }));
        b.show();
    }

    // ---- what waits ----

    void waiting() {
        ListWindow[] w = new ListWindow[1];
        w[0] = ListWindow.open(a, h.window().setNegativeButton(close(), null), Lang.t("What waits", "Was wartet"), Lang.t("Nothing waits. I am free for something new.", "Nichts wartet. Ich bin frei für etwas Neues."), (item, row) -> h.from(w[0].dialog, () -> waitingOne((JSONObject) item.about)),
            window -> h.ask("work_state", data(), r -> {
                List<ListWindow.Item> out = new ArrayList<>(); JSONArray wishes = list(r, "wishes"), waits = list(r, "waiting");
                for (int i = 0; i < wishes.length(); i++) { JSONObject x = wishes.optJSONObject(i); int tries = x.optInt("tries"); out.add(new ListWindow.Item(R.drawable.ic_target, GenPage.capital(x.optString("text")), tries == 0 ? Lang.t("Not begun yet", "Noch nicht begonnen") : tries == 1 ? Lang.t("One try so far", "Bisher ein Versuch") : tries + Lang.t(" tries so far", " Versuche bisher"), false, data("what", x.optString("id"), "text", x.optString("text")))); }
                for (int i = waits.length() - 1; i >= 0; i--) { JSONObject x = waits.optJSONObject(i); out.add(new ListWindow.Item(R.drawable.ic_hourglass_medium, GenPage.capital(x.optString("text")), Lang.t("Begun, goes on later", "Begonnen, geht später weiter"), false, data("what", x.optInt("n"), "text", x.optString("text")))); }
                window.show(out); h.changed();
            }));
    }
    private void waitingOne(JSONObject x) {
        h.step().setTitle(GenPage.capital(x.optString("text"))).setMessage(Lang.t("I go on with this by myself. When you remove it, I leave it alone.", "Ich mache hier von selbst weiter. Wenn du es entfernst, lasse ich es ruhen.")).setNegativeButton(back(), null)
            .setPositiveButton(Lang.t("Remove", "Entfernen"), (d, w) -> h.ask("work_drop", data("what", x.opt("what")), r -> h.changed())).show();
    }

    // ---- what she wrote ----

    void messages() {
        ListWindow[] w = new ListWindow[1];
        w[0] = ListWindow.open(a, h.window().setNegativeButton(close(), null), Lang.t("What I wrote to you", "Was ich dir geschrieben habe"), Lang.t("Nothing yet. I write to you when I have a result, a question or an idea.", "Noch nichts. Ich schreibe dir, wenn ich ein Ergebnis, eine Frage oder eine Idee habe."), (item, row) -> h.from(w[0].dialog, () -> message((JSONObject) item.about)),
            window -> h.ask("work_messages", data("all", true), r -> {
                List<ListWindow.Item> out = new ArrayList<>(); JSONArray all = list(r, "messages");
                for (int i = 0; i < all.length(); i++) {
                    JSONObject m = all.optJSONObject(i); boolean unread = !("opened".equals(m.optString("state")) || "answered".equals(m.optString("state"))); String text = m.optString("text").replaceAll("\\s+", " ").trim(), start = text.length() > 110 ? text.substring(0, 110) + "…" : text, title = m.optString("title"); boolean reply = "reply".equals(m.optString("kind"));      // an answer of hers has no title of its own: its words say it
                    out.add(new ListWindow.Item(m.optBoolean("question") ? R.drawable.ic_question : R.drawable.ic_chat_circle_text, reply ? start : title, when(m.optLong("t")) + (reply || text.isEmpty() ? "" : "\n" + start), unread, m));
                }
                window.show(out);
            }));
    }
    /** One message of hers, with a field to answer it. */
    void message(final JSONObject m) {
        final String id = m.optString("id"); LinearLayout box = column(); box.addView(reading(m.optString("text")));
        String why = m.optString("why"); box.addView(text((why.isEmpty() ? "" : why + "\n") + (m.optLong("t") > 0 ? when(m.optLong("t")) : ""), Cards.LABEL, LOOK.soft));
        final EditText answer = field(m.optBoolean("question") ? Lang.t("Your answer", "Deine Antwort") : Lang.t("Answer me", "Antworte mir"), 1); box.addView(answer, below(px(8)));
        AlertDialog d = h.window().setTitle("reply".equals(m.optString("kind")) ? Lang.t("My answer", "Meine Antwort") : m.optString("title")).setView(scroll(box)).setNegativeButton(Lang.t("Back", "Zurück"), null).setPositiveButton(Lang.t("Send", "Senden"), null).show(); quiet(d); needs(d, answer, 1, ""); saves(d, () -> h.reply(id, answer.getText().toString().trim(), d::dismiss));
        h.ask("work_told", data("id", id, "how", "opened"), r -> h.changed());
    }

    // ---- what she thought ----

    void thoughts() {
        ListWindow.open(a, h.window().setNegativeButton(close(), null), Lang.t("My thoughts", "Meine Gedanken"), Lang.t("No thought written down yet.", "Noch kein Gedanke aufgeschrieben."), null, window -> h.ask("mind", data("thoughts", 300), r -> {
            List<ListWindow.Item> out = new ArrayList<>(); JSONArray all = list(r, "thoughts"); for (int i = 0; i < all.length(); i++) { JSONObject t = all.optJSONObject(i); out.add(new ListWindow.Item(GenPage.sign(t.optString("kind")), t.optString("text"), when(t.optLong("t")), false, t)); }
            window.show(out);
        }));
    }

    // ---- her programs ----

    void programs() {
        ListWindow[] w = new ListWindow[1];
        w[0] = ListWindow.open(a, h.window().setNegativeButton(close(), null), Lang.t("My programs", "Meine Programme"), Lang.t("No program yet.", "Noch kein Programm."), (item, row) -> h.from(w[0].dialog, () -> h.ask("programs", data("id", ((JSONObject) item.about).optInt("id")), this::program)),
            window -> h.ask("programs", data(), r -> {
                List<ListWindow.Item> out = new ArrayList<>(); JSONArray own = list(r, "own"), starter = list(r, "starter");
                for (int i = 0; i < own.length(); i++) {
                    JSONObject p = own.optJSONObject(i); int used = p.optInt("used");
                    out.add(new ListWindow.Item(R.drawable.ic_code, p.optString("name"), p.optString("description") + "\n" + (LangPacks.known(p.optString("lang")) ? LangPacks.name(p.optString("lang")) + " · " : "") + when(p.optLong("t")) + (used == 0 ? "" : used == 1 ? Lang.t(" · used once", " · einmal genutzt") : Lang.t(" · used ", " · ") + used + Lang.t(" times", "-mal genutzt")), true, p));
                }
                for (int i = 0; i < starter.length(); i++) { JSONObject p = starter.optJSONObject(i); out.add(new ListWindow.Item(R.drawable.ic_code, p.optString("name"), p.optString("description"), false, p)); }
                window.show(out);
            }));
    }
    private void program(final JSONObject p) {
        LinearLayout box = column(); box.addView(text(p.optString("description"), Cards.READ, LOOK.text));
        int id = p.optInt("id"), good = p.optInt("good"), bad = p.optInt("bad");
        box.addView(text(id < 0 ? Lang.t("I had this program from the beginning.", "Dieses Programm hatte ich von Anfang an.") : Lang.t("Written ", "Geschrieben ") + (LangPacks.known(p.optString("lang")) ? "in " + LangPacks.name(p.optString("lang")) + " · " : "") + when(p.optLong("t")) + (good + bad == 0 ? "" : Lang.t(" · worked ", " · lief ") + good + Lang.t(" of ", " von ") + (good + bad) + Lang.t(" times", "-mal richtig")), Cards.DETAIL, LOOK.soft));
        JSONArray tests = list(p, "tests"); StringBuilder all = new StringBuilder(); for (int i = 0; i < tests.length(); i++) { JSONObject t = tests.optJSONObject(i); if (i > 0) all.append('\n'); all.append(t.optString("input").replace("\n", " ⏎ ")).append("  →  ").append(t.optString("expect").replace("\n", " ⏎ ")); }
        if (all.length() > 0) { box.addView(text(Lang.t("It passed these tests", "Diese Tests hat es bestanden"), Cards.DETAIL, LOOK.soft)); box.addView(code(all.toString())); }
        box.addView(text(Lang.t("The code", "Der Code"), Cards.DETAIL, LOOK.soft)); box.addView(code(p.optString("code")));
        final AlertDialog[] d = new AlertDialog[1]; if (id > 0) box.addView(last(d, Lang.t("Hold to delete", "Zum Löschen halten"), () -> h.ask("programs", data("id", id, "delete", true, "confirmed", true), r -> { h.changed(); d[0].dismiss(); })));
        d[0] = h.window().setTitle(p.optString("name")).setView(scroll(box)).setNegativeButton(back(), null).setPositiveButton(Lang.t("Put under Create", "Unter Erstellen ablegen"), (x, w) -> h.keep(p)).show();
    }
    /** Code and tests in letters of one width; long lines can be pushed aside. */
    private View code(String s) {
        TextView v = text(s, Cards.LABEL, LOOK.text); v.setTypeface(android.graphics.Typeface.MONOSPACE); v.setTextIsSelectable(true); v.setHorizontallyScrolling(true); v.setPadding(px(12), px(10), px(12), px(10));
        android.widget.HorizontalScrollView s2 = new android.widget.HorizontalScrollView(a); s2.setBackground(Cards.shape(a, LOOK.raised, Cards.SMALL)); s2.addView(v); return s2;
    }

    // ---- something to do ----

    void wish() {
        final LinearLayout box = column(); final String[] kinds = {Lang.t("Question", "Frage"), Lang.t("Program", "Programm"), "App"}; final int[] at = {0};
        final EditText what = field("", 3), examples = field(Lang.t("Examples, one per line, like: 100, 5 => 105", "Beispiele, eins pro Zeile, etwa: 100, 5 => 105"), 2); final TextView info = text("", Cards.DETAIL, LOOK.soft);
        final Runnable words = () -> {
            what.setHint(at[0] == 0 ? Lang.t("What shall I find out? For example: How do heat pumps work in winter?", "Was soll ich herausfinden? Zum Beispiel: Wie arbeiten Wärmepumpen im Winter?") : at[0] == 1 ? Lang.t("What shall the program do? For example: work out a loan from the amount, the interest and the years", "Was soll das Programm tun? Zum Beispiel: einen Kredit aus Betrag, Zins und Jahren berechnen") : Lang.t("What shall the app do? For example: a shopping list I can tick off", "Was soll die App tun? Zum Beispiel: eine Einkaufsliste zum Abhaken"));
            info.setText(at[0] == 0 ? Lang.t("I search the public web for it, check what I find and write a report. You can add a link to a public page. Leave out private things.", "Ich suche dazu im öffentlichen Netz, prüfe, was ich finde, und schreibe einen Bericht. Du kannst einen Link zu einer öffentlichen Seite dazuschreiben. Lass Privates weg.") : Lang.t("I write it, test it in my sealed box and correct it until it works. You find it under Create.", "Ich schreibe es, teste es in meiner abgeschlossenen Box und verbessere es, bis es geht. Du findest es unter Erstellen."));
            examples.setVisibility(at[0] == 1 ? View.VISIBLE : View.GONE);
        };
        box.addView(new PillTabs(a, LOOK, kinds, 0, i -> { at[0] = i; words.run(); }), below(px(4))); box.addView(what, below(px(12))); box.addView(examples, below(px(8))); box.addView(info, below(px(4))); words.run();
        AlertDialog d = h.window().setTitle(Lang.t("Give me something to do", "Gib mir etwas zu tun")).setView(scroll(box)).setNegativeButton(Lang.t("Cancel", "Abbrechen"), null).setPositiveButton(Lang.t("Give it to me", "Gib es mir"), null).show(); saves(d, () -> {
            String s = what.getText().toString().trim(); if (s.isEmpty()) return; if (at[0] == 0) { h.goal(s, left -> { if (left.isEmpty()) d.dismiss(); else what.setText(left); }); return; }
            h.ask("work_wish", data("kind", at[0] == 1 ? "program" : "app", "request", s, "examples", at[0] == 1 ? examples.getText().toString().trim() : ""), r -> { h.tell(Lang.t("I have noted it. I begin as soon as I am free, and I write to you when it works.", "Ich habe es mir notiert. Ich fange an, sobald ich frei bin, und schreibe dir, wenn es geht.")); h.changed(); h.begin(); d.dismiss(); });
        }); quiet(d); needs(d, what, 2, "");
    }

    // ---- how she gets better ----

    void growth(final JSONObject f) {
        LinearLayout box = column(); GenPage.family(a, LOOK, box, f, true); box.removeViewAt(0);      // its name stands in the title already
        box.addView(text(Lang.t("How I decide: I solve the same practice task in my old way and in a new way. Only when the new way wins clearly do I keep it. Then new tasks test it once more. An exam with tasks that I never practise with shows whether I really got better. My judge is always a program, never my own opinion.",
            "So entscheide ich: Ich löse dieselbe Übungsaufgabe auf meine alte und auf eine neue Art. Nur wenn die neue klar gewinnt, behalte ich sie. Danach prüfen neue Aufgaben sie noch einmal. Eine Prüfung mit Aufgaben, mit denen ich nie übe, zeigt, ob ich wirklich besser geworden bin. Mein Richter ist immer ein Programm, nie meine eigene Meinung."), Cards.DETAIL, LOOK.soft), below(px(12)));
        AlertDialog.Builder b = h.window().setTitle(f.optString("name") + " · " + Lang.t("version ", "Version ") + f.optInt("version", 1)).setView(scroll(box)).setNegativeButton(close(), null);
        if (f.optBoolean("changed")) box.addView(new HoldButton(a, LOOK, Lang.t("Hold: work as on my first day again", "Halten: wieder wie am ersten Tag arbeiten"), Lang.t("Done", "Erledigt"), () -> h.ask("growth", data("op", "back", "family", f.optString("key"), "confirmed", true), r -> h.changed())).icon(false), below(px(8)));
        b.show();
    }
}
