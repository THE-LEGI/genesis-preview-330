package org.genesis.preview;

import android.app.AlertDialog;
import android.content.Context;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/** Update 78: the windows about her own life: projects and ideas, learning goals, the diary, "Who I am", and her work while Gen is closed. */
final class LifeWindows extends Windows {
    interface Host extends MemoryWindows.Host {
        /** She writes her page again with her local model. {@code done} runs when it is there. */
        void rewrite(Runnable done);
        /** Asks Android for the right to show notices. */
        void notices();
        /** Opens Android's own question about the battery. */
        void battery();
        /** A password protects Gen, so nothing can open her data while Gen is closed. */
        boolean guarded();
        /** She may work on her own while Gen is open. */
        boolean studies();
    }

    private final Host h; private final MemoryWindows memory;
    LifeWindows(Host host, MemoryWindows memory) { super(host); h = host; this.memory = memory; }

    private static String things(int n, String one, String many) { return n == 1 ? "1 " + one : n + " " + many; }

    // ---- projects, results, daily reports, ideas ----

    void projects() {
        final Sheet s = new Sheet(x -> h.ask("drive", data(), x::show));
        final Cards.Row now = s.rows.tap(R.drawable.ic_rocket_launch, "", () -> steps(s.now.optJSONObject("project")), () -> h.from(s.dialog, () -> project(s.now.optJSONObject("project"))));
        s.rows.name(now, () -> { JSONObject p = s.now.optJSONObject("project"); return p == null ? "" : p.optString("title"); }); s.add(s.rows.when(now, () -> s.now.optJSONObject("project") != null));
        s.add(s.rows.when(s.rows.tell(R.drawable.ic_rocket_launch, Lang.t("No project right now", "Gerade kein Projekt"), () -> !h.studies() ? Lang.t("I do not work on my own at the moment.", "Ich arbeite im Moment nicht allein.") : Lang.t("I plan one when nothing else is more important.", "Ich plane eins, wenn nichts anderes wichtiger ist.")), () -> s.now.optJSONObject("project") == null));
        s.add(s.rows.when(s.rows.tap(R.drawable.ic_seal_check, Lang.t("Finished projects", "Fertige Projekte"), () -> things(list(s.now, "finished").length(), Lang.t("result", "Ergebnis"), Lang.t("results", "Ergebnisse")), () -> h.from(s.dialog, this::finished)), () -> list(s.now, "finished").length() > 0));
        s.add(s.rows.when(s.rows.tap(R.drawable.ic_newspaper, Lang.t("Daily reports", "Tagesberichte"), () -> things(list(s.now, "dailies").length(), Lang.t("report", "Bericht"), Lang.t("reports", "Berichte")), () -> h.from(s.dialog, this::dailies)), () -> list(s.now, "dailies").length() > 0));
        s.add(s.rows.tap(R.drawable.ic_lightbulb, Lang.t("My ideas for myself", "Meine Ideen für mich"), () -> { int n = list(s.now, "ideas").length(); return n == 0 ? Lang.t("None yet", "Noch keine") : things(n, Lang.t("idea", "Idee"), Lang.t("ideas", "Ideen")); }, () -> h.from(s.dialog, this::ideas)));
        s.group(Lang.t("What I may do", "Was ich darf"));
        s.add(s.rows.flip(R.drawable.ic_rocket_launch, Lang.t("Begin projects of my own", "Eigene Projekte anfangen"), () -> Lang.t("I choose a subject, split it into steps and write down the result.", "Ich wähle ein Thema, teile es in Schritte und schreibe das Ergebnis auf."), () -> s.now.optBoolean("projects_on"), on -> h.ask("drive_set", data("switch", "projects", "enabled", on), s::show)));
        s.add(s.rows.flip(R.drawable.ic_lightbulb, Lang.t("Write down ideas for myself", "Ideen für mich aufschreiben"), () -> Lang.t("They are suggestions. I never change my own app.", "Es sind Vorschläge. Ich ändere nie selbst meine App."), () -> s.now.optBoolean("ideas_on"), on -> h.ask("drive_set", data("switch", "ideas", "enabled", on), s::show)));
        s.says(Cards.LABEL, LOOK.soft, () -> Lang.t("On my own I never install or buy anything, never sign in anywhere, never send your data and never change my own rules.", "Allein installiere oder kaufe ich nie etwas, melde mich nirgends an, sende nie deine Daten und ändere nie meine eigenen Regeln."));
        s.open(h.window().setTitle(Lang.t("My projects and results", "Meine Projekte und Ergebnisse")).setNegativeButton(close(), null));
    }
    private static String steps(JSONObject p) {
        JSONArray all = list(p, "progress"); int done = 0; for (int i = 0; i < all.length(); i++) { String st = all.optJSONObject(i).optString("state"); if (st.equals("report") || st.equals("nothing")) done++; }
        return done + Lang.t(" of ", " von ") + all.length() + Lang.t(" steps done", " Schritten erledigt");
    }
    private void project(final JSONObject p) {
        if (p == null) return; final AlertDialog[] d = new AlertDialog[1]; LinearLayout box = new LinearLayout(a); box.setOrientation(LinearLayout.VERTICAL); box.setPadding(px(6), 0, px(6), px(8)); JSONArray all = list(p, "progress");
        for (int i = 0; i < all.length(); i++) {
            JSONObject x = all.optJSONObject(i); String state = x.optString("state"); final int report = x.optInt("report"); boolean opens = report > 0;
            Cards.Row r = new Cards.Row(a, LOOK, state.equals("report") ? R.drawable.ic_check_circle : state.equals("running") ? R.drawable.ic_lightning : state.equals("nothing") ? R.drawable.ic_warning_circle : R.drawable.ic_hourglass_low, x.optString("question"),
                state.equals("report") ? Lang.t("Report written", "Bericht geschrieben") : state.equals("running") ? Lang.t("I work on it now", "Daran arbeite ich gerade") : state.equals("nothing") ? Lang.t("I found no page that I could read", "Ich fand keine lesbare Seite") : Lang.t("Not begun yet", "Noch nicht begonnen"), opens ? null : Cards.none(a));
            box.addView(r, new LinearLayout.LayoutParams(-1, -2)); if (opens) { r.setClickable(true); r.setFocusable(true); r.setOnClickListener(v -> { Origin.from(v); h.from(d[0], () -> memory.report(data("id", report))); }); }
        }
        Cards.join(box); View words = text(Lang.t("When all steps are done, I write the result from my reports.", "Wenn alle Schritte erledigt sind, schreibe ich das Ergebnis aus meinen Berichten."), Cards.DETAIL, LOOK.soft); words.setPadding(px(16), px(10), px(16), 0); box.addView(words);
        View end = last(d, Lang.t("Hold to end this project", "Halten: Projekt beenden"), () -> h.owner(Lang.t("End this project", "Projekt beenden"), password -> h.ask("project_stop", data("id", p.optInt("id"), "password", password, "confirmed", true), r -> { h.changed(); d[0].dismiss(); })));
        ((LinearLayout.LayoutParams) end.getLayoutParams()).setMargins(px(16), px(16), px(16), px(4)); box.addView(end);
        d[0] = h.window().setTitle(brief(p.optString("title"), 90)).setView(scroll(box)).setNegativeButton(back(), null).show();
    }
    private void finished() {
        final ListWindow[] w = new ListWindow[1];
        w[0] = ListWindow.open(a, h.window().setNegativeButton(back(), null), Lang.t("Finished projects", "Fertige Projekte"), Lang.t("None yet.", "Noch keine."), (item, row) -> h.from(w[0].dialog, () -> memory.note((Integer) item.about)), window -> h.ask("drive", data(), r -> {
            List<ListWindow.Item> out = new ArrayList<>(); JSONArray all = list(r, "finished"); for (int i = 0; i < all.length(); i++) { JSONObject p = all.optJSONObject(i); int result = p.optInt("result"); out.add(new ListWindow.Item(R.drawable.ic_seal_check, p.optString("title"), result > 0 ? "" : Lang.t("No result was written.", "Es wurde kein Ergebnis geschrieben."), false, result > 0 ? (Integer) result : null)); } window.show(out);
        }));
    }
    private void dailies() {
        final ListWindow[] w = new ListWindow[1];
        w[0] = ListWindow.open(a, h.window().setNegativeButton(back(), null), Lang.t("Daily reports", "Tagesberichte"), Lang.t("None yet.", "Noch keine."), (item, row) -> h.from(w[0].dialog, () -> memory.note((Integer) item.about)), window -> h.ask("drive", data(), r -> {
            List<ListWindow.Item> out = new ArrayList<>(); JSONArray all = list(r, "dailies"); for (int i = 0; i < all.length(); i++) { JSONObject p = all.optJSONObject(i); out.add(new ListWindow.Item(R.drawable.ic_newspaper, day(p.optString("day")), "", false, p.optInt("id"))); } window.show(out);
        }));
    }
    private void ideas() {
        final ListWindow[] w = new ListWindow[1]; final StringBuilder every = new StringBuilder();
        w[0] = ListWindow.open(a, h.window().setNegativeButton(back(), null).setNeutralButton(Lang.t("Copy all", "Alle kopieren"), null), Lang.t("My ideas for myself", "Meine Ideen für mich"),
            Lang.t("None yet. When something in my own work goes badly, I write down here what would help me.", "Noch keine. Wenn etwas in meiner Arbeit schlecht läuft, schreibe ich hier auf, was mir helfen würde."), (item, row) -> h.from(w[0].dialog, () -> idea((JSONObject) item.about)), window -> h.ask("drive", data(), r -> {
                List<ListWindow.Item> out = new ArrayList<>(); JSONArray all = list(r, "ideas"); every.setLength(0); for (int i = 0; i < all.length(); i++) { JSONObject p = all.optJSONObject(i); every.append(i + 1).append(". ").append(p.optString("text")).append("\n\n"); out.add(new ListWindow.Item(R.drawable.ic_lightbulb, p.optString("text"), "", false, p)); } window.show(out);
            }));
        w[0].only(AlertDialog.BUTTON_NEUTRAL); stays(w[0].dialog, AlertDialog.BUTTON_NEUTRAL, () -> { if (every.length() == 0) return; copy(every.toString().trim()); h.tell(Lang.t("Copied.", "Kopiert.")); });
    }
    private void idea(final JSONObject p) {
        final AlertDialog[] d = new AlertDialog[1]; final String words = p.optString("text"); LinearLayout box = column(); box.addView(reading(words));
        box.addView(last(d, Lang.t("Hold to delete", "Zum Löschen halten"), () -> h.owner(Lang.t("Delete this idea", "Idee löschen"), password -> h.ask("idea_delete", data("id", p.optInt("id"), "password", password, "confirmed", true), r -> { h.changed(); d[0].dismiss(); }))));
        d[0] = h.window().setTitle(Lang.t("An idea of mine", "Eine Idee von mir")).setView(scroll(box)).setNegativeButton(back(), null).setNeutralButton(Lang.t("Copy", "Kopieren"), null).show(); memory.copies(d[0], words);
    }

    // ---- learning goals ----

    void goals() {
        final ListWindow[] w = new ListWindow[1];
        w[0] = ListWindow.open(a, h.window().setNegativeButton(close(), null).setNeutralButton(Lang.t("Suggest some", "Vorschläge"), null).setPositiveButton(Lang.t("Add goals", "Ziele hinzufügen"), null), Lang.t("Learning goals", "Lernziele"),
            Lang.t("No learning goal yet. Write down what I shall find out. I can also suggest topics that you asked me about several times.", "Noch kein Lernziel. Schreib auf, was ich herausfinden soll. Ich kann auch Themen vorschlagen, nach denen du mich mehrmals gefragt hast."), (item, row) -> h.from(w[0].dialog, () -> goal((JSONObject) item.about)),
            window -> h.ask("goals", data(), r -> {
                List<ListWindow.Item> open = new ArrayList<>(), done = new ArrayList<>(); JSONArray all = list(r, "goals");
                for (int i = 0; i < all.length(); i++) { JSONObject g = all.optJSONObject(i); boolean ready = "done".equals(g.optString("state")); (ready ? done : open).add(new ListWindow.Item(ready ? R.drawable.ic_check_circle : R.drawable.ic_flag, g.optString("goal"), day(g.optString("created")) + (ready ? g.optInt("report") > 0 ? Lang.t(" · report written", " · Bericht geschrieben") : Lang.t(" · worked on", " · bearbeitet") : Lang.t(" · open", " · offen")), false, g)); }
                open.addAll(done); window.show(open);
            }));
        leads(w[0].dialog, AlertDialog.BUTTON_NEUTRAL, this::suggest); leads(w[0].dialog, AlertDialog.BUTTON_POSITIVE, () -> add(""));
    }
    private void goal(final JSONObject g) {
        final AlertDialog[] d = new AlertDialog[1]; boolean ready = "done".equals(g.optString("state")); final int report = g.optInt("report"); LinearLayout box = column(); box.addView(reading(g.optString("goal")));
        box.addView(text(ready ? report > 0 ? Lang.t("I wrote a report about it.", "Ich habe einen Bericht darüber geschrieben.") : Lang.t("I looked for it and wrote no report.", "Ich habe danach gesucht und keinen Bericht geschrieben.") : h.studies() ? Lang.t("It is open. I work on it by myself.", "Es ist offen. Ich arbeite allein daran.") : Lang.t("It is open. I begin when you turn on \"Work on my own\" on the Gen page.", "Es ist offen. Ich fange an, wenn du auf der Seite Gen „Allein arbeiten“ einschaltest."), Cards.DETAIL, LOOK.soft));
        box.addView(last(d, Lang.t("Hold to remove", "Zum Entfernen halten"), () -> h.owner(Lang.t("Remove this learning goal", "Lernziel entfernen"), password -> h.ask("goal_delete", data("id", g.optInt("id"), "password", password, "confirmed", true), r -> { h.noted(); h.changed(); d[0].dismiss(); }))));
        AlertDialog.Builder b = h.step().setTitle(Lang.t("Learning goal", "Lernziel")).setView(scroll(box)).setNegativeButton(back(), null);
        if (ready) b.setNeutralButton(Lang.t("Look into it again", "Noch einmal suchen"), (x, w) -> h.ask("goal_reopen", data("id", g.optInt("id")), r -> { h.changed(); h.tell(h.studies() ? Lang.t("I look into it again.", "Ich gehe dem noch einmal nach.") : Lang.t("It is open again. I begin when you turn on \"Work on my own\".", "Es ist wieder offen. Ich fange an, wenn du „Allein arbeiten“ einschaltest.")); }));
        if (report > 0) b.setPositiveButton(Lang.t("Read my report", "Bericht lesen"), null); d[0] = b.show(); if (report > 0) leads(d[0], AlertDialog.BUTTON_POSITIVE, () -> memory.report(data("id", report)));
    }
    /** The owner writes learning goals, one in each line. */
    void add(String typed) {
        final EditText e = field(Lang.t("For example:\nHow heat pumps work\nThe history of chess openings", "Zum Beispiel:\nWie Wärmepumpen funktionieren\nDie Geschichte der Schacheröffnungen"), 4); e.setText(typed == null ? "" : typed.replace(";", "\n")); LinearLayout box = column(); box.addView(e, below(px(4)));
        box.addView(text(Lang.t("Write one goal per line. I look for each one on the public web. You can add a link to a public page. Leave out private things.", "Schreib ein Ziel pro Zeile. Ich suche nach jedem im öffentlichen Netz. Du kannst einen Link zu einer öffentlichen Seite dazuschreiben. Lass Privates weg."), Cards.DETAIL, LOOK.soft));
        AlertDialog d = h.window().setTitle(Lang.t("What shall I find out?", "Was soll ich herausfinden?")).setView(scroll(box)).setNegativeButton(cancel(), null).setPositiveButton(Lang.t("Save", "Speichern"), null).show(); quiet(d); needs(d, e, 8, ""); saves(d, () -> h.goal(e.getText().toString(), left -> { if (left.isEmpty()) d.dismiss(); else e.setText(left); }));
    }
    /** Topics the owner asked about several times, word for word. Only what the owner leaves switched on becomes a goal. */
    void suggest() {
        h.ask("goals_propose", data(), r -> {
            final JSONArray c = list(r, "candidates"); if (c.length() == 0) { h.window().setTitle(Lang.t("Nothing to suggest", "Kein Vorschlag")).setMessage(Lang.t("I found no topic that you asked me about at least three times and that I know little about.", "Ich habe kein Thema gefunden, nach dem du mich mindestens dreimal gefragt hast und über das ich wenig weiß.")).setNegativeButton(close(), null).show(); return; }
            final boolean[] take = new boolean[c.length()]; java.util.Arrays.fill(take, true); final Sheet s = new Sheet(x -> x.show(r)); s.says(Cards.DETAIL, LOOK.soft, () -> Lang.t("These are your own questions, word for word. I search the web for the ones you keep.", "Das sind deine eigenen Fragen, Wort für Wort. Für die, die du behältst, suche ich im Netz."));
            for (int i = 0; i < take.length; i++) { final int k = i; s.add(s.rows.flip(R.drawable.ic_flag, c.optString(i), null, () -> take[k], on -> take[k] = on)); }
            final AlertDialog d = s.open(h.window().setTitle(Lang.t("Shall I look into these?", "Soll ich dem nachgehen?")).setNegativeButton(cancel(), null).setPositiveButton(Lang.t("Save", "Speichern"), null)); saves(d, () -> {
                final JSONArray picked = new JSONArray(); for (int i = 0; i < take.length; i++) if (take[i]) picked.put(c.optString(i)); if (picked.length() == 0) return;
                h.owner(Lang.t("Save learning goals", "Lernziele speichern"), password -> h.ask("goals_approve", data("goals", picked, "password", password, "confirmed", true), y -> { d.dismiss(); h.noted(); h.changed(); int n = y.optInt("saved"); h.tell(n == 1 ? Lang.t("I saved one learning goal.", "Ich habe ein Lernziel gespeichert.") : Lang.t("I saved " + n + " learning goals.", "Ich habe " + n + " Lernziele gespeichert.")); }));
            });
        });
    }

    // ---- the diary ----

    void diary() {
        final ListWindow[] w = new ListWindow[1];
        w[0] = ListWindow.open(a, h.window().setNegativeButton(close(), null), Lang.t("My diary", "Mein Tagebuch"), Lang.t("I have not done anything on my own yet.", "Ich habe noch nichts allein getan."), (item, row) -> h.from(w[0].dialog, () -> memory.note((Integer) item.about)), window -> h.ask("diary", data(), r -> {
            List<ListWindow.Item> out = new ArrayList<>(); JSONArray all = list(r, "entries"); int facts = r.optInt("facts"), sure = r.optInt("confirmed"), split = r.optInt("disputed");
            if (all.length() > 0 && facts > 0) out.add(new ListWindow.Item(R.drawable.ic_graduation_cap, things(facts, Lang.t("key fact learned", "Merksatz gelernt"), Lang.t("key facts learned", "Merksätze gelernt")), sure + Lang.t(" confirmed by a second source", " von einer zweiten Quelle bestätigt") + (split == 0 ? "" : " · " + split + Lang.t(" with sources that disagree", " mit Quellen, die sich nicht einig sind")), false, null));
            for (int i = 0; i < all.length(); i++) {
                JSONObject e = all.optJSONObject(i); String what = e.optString("what"), name = e.optString("name"), came = e.optString("came"); int note = e.optInt("note");
                out.add(new ListWindow.Item(sign(e.optString("kind"), e.optInt("good")), what.isEmpty() ? name : what, when(e.optLong("t")) + (what.isEmpty() ? "" : " · " + name) + (came.isEmpty() ? "" : "\n" + GenPage.capital(came)), false, note > 0 ? (Integer) note : null));
            }
            window.show(out);
        }));
    }
    /** The sign of a piece of her work. What did not work out always wears the same one. */
    static int sign(String kind, int good) {
        if (good < 0) return R.drawable.ic_warning_circle;
        switch (kind) {
            case "gap": case "goal": return R.drawable.ic_flag; case "check": return R.drawable.ic_seal_check; case "topic": return R.drawable.ic_binoculars; case "project": case "result": return R.drawable.ic_rocket_launch; case "idea": return R.drawable.ic_lightbulb;
            case "page": return R.drawable.ic_smiley; case "program": case "app": case "second": return R.drawable.ic_code; case "task": case "job": return R.drawable.ic_target; case "practice": return R.drawable.ic_barbell; case "trial": case "exam": return R.drawable.ic_chart_line_up;
            case "reflect": return R.drawable.ic_sparkle; case "reply": return R.drawable.ic_chat_circle_text; default: return R.drawable.ic_check_circle;
        }
    }

    // ---- who she is ----

    void who() {
        final Sheet s = new Sheet(x -> h.ask("self_page", data(), x::show)); final AlertDialog[] d = new AlertDialog[1];
        s.says(Cards.READ, LOOK.text, () -> { String t = s.now.optString("text"); return !t.isEmpty() ? t : Lang.t("I have not written this page yet. I write it after I have learned something on my own.", "Diese Seite habe ich noch nicht geschrieben. Ich schreibe sie, wenn ich etwas allein gelernt habe."); }).setTextIsSelectable(true);
        s.says(Cards.LABEL, LOOK.soft, () -> s.now.optString("text").isEmpty() ? "" : ("owner".equals(s.now.optString("by")) ? Lang.t("Changed by you · ", "Von dir geändert · ") : Lang.t("Written by me · ", "Von mir geschrieben · ")) + day(s.now.optString("updated")));
        s.add(s.rows.tap(R.drawable.ic_pencil_simple, Lang.t("Write it again now", "Jetzt neu schreiben"), () -> Lang.t("I use my reports and what I have learned", "Ich nutze meine Berichte und was ich gelernt habe"), () -> h.rewrite(s::read)));
        s.add(s.rows.when(s.rows.tap(R.drawable.ic_clock_counter_clockwise, Lang.t("Earlier versions", "Frühere Fassungen"), () -> String.valueOf(list(s.now, "earlier").length()), () -> h.from(s.dialog, () -> earlier(list(s.now, "earlier")))), () -> list(s.now, "earlier").length() > 0));
        s.add(s.rows.flip(R.drawable.ic_binoculars, Lang.t("Choose topics of my own", "Eigene Themen wählen"), () -> Lang.t("I look into what makes me curious", "Ich gehe dem nach, was mich neugierig macht"), () -> s.now.optBoolean("topics"), on -> h.ask("self_page_set", data("switch", "topics", "enabled", on), r -> { s.show(r); h.changed(); })));
        s.add(s.rows.flip(R.drawable.ic_smiley, Lang.t("Use this page in my answers", "Diese Seite in Antworten nutzen"), () -> Lang.t("So I sound like myself", "So klinge ich wie ich selbst"), () -> s.now.optBoolean("on"), on -> h.ask("self_page_set", data("switch", "page", "enabled", on), r -> { s.show(r); h.changed(); })));
        s.says(Cards.LABEL, LOOK.soft, () -> Lang.t("This page is my character: what I am curious about and how I work. It gives me no rights and changes no rule. I do not write it after which answers you like.", "Diese Seite ist mein Charakter: worauf ich neugierig bin und wie ich arbeite. Sie gibt mir keine Rechte und ändert keine Regel. Ich richte sie nicht danach, welche Antworten dir gefallen."));
        View end = last(d, Lang.t("Hold to clear this page", "Halten: Seite leeren"), () -> h.ask("self_page_set", data("reset", true, "confirmed", true), r -> { s.show(r); h.changed(); h.tell(Lang.t("The page is empty. I start again.", "Die Seite ist leer. Ich fange neu an.")); }));
        ((LinearLayout.LayoutParams) end.getLayoutParams()).setMargins(px(16), px(12), px(16), px(4)); s.page.addView(end); s.rows.also(() -> end.setVisibility(s.now.optString("text").isEmpty() ? View.GONE : View.VISIBLE));
        d[0] = s.open(h.window().setTitle(Lang.t("Who I am", "Wer ich bin")).setNegativeButton(close(), null).setPositiveButton(Lang.t("Change it", "Ändern"), null)); leads(d[0], AlertDialog.BUTTON_POSITIVE, () -> edit(s.now.optString("text")));
    }
    private void edit(String now) {
        final EditText e = field("", 6); e.setText(now); LinearLayout box = column(); box.addView(e, below(px(4)));
        AlertDialog d = h.window().setTitle(Lang.t("Change my page", "Meine Seite ändern")).setView(scroll(box)).setNegativeButton(cancel(), null).setPositiveButton(Lang.t("Save", "Speichern"), null).show(); quiet(d); needs(d, e, 1, now);
        saves(d, () -> h.ask("self_page_set", data("text", e.getText().toString().trim()), r -> { d.dismiss(); h.changed(); h.tell(Lang.t("I keep it like this.", "Ich behalte es so.")); }));
    }
    private void earlier(JSONArray all) {
        LinearLayout box = column(); for (int i = 0; i < all.length(); i++) { JSONObject x = all.optJSONObject(i); if (i > 0) { View line = new View(a); line.setBackgroundColor(LOOK.edge); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, Math.max(1, px(1))); p.setMargins(0, px(10), 0, px(6)); box.addView(line, p); }
            box.addView(text(day(x.optString("updated")) + ("owner".equals(x.optString("by")) ? Lang.t(" · changed by you", " · von dir geändert") : Lang.t(" · written by me", " · von mir geschrieben")), Cards.LABEL, LOOK.soft)); box.addView(reading(x.optString("text"))); }
        h.window().setTitle(Lang.t("Earlier versions", "Frühere Fassungen")).setView(scroll(box)).setNegativeButton(back(), null).show();
    }

    // ---- while Gen is closed ----

    void closed() {
        final Context c = a.getApplicationContext(); final Sheet s = new Sheet(x -> x.show(data()));
        s.add(s.rows.flip(R.drawable.ic_moon, Lang.t("Work while Gen is closed", "Arbeiten, wenn Gen zu ist"), () -> SelfWork.on(c) ? SelfWork.stateLine(c) : Lang.t("Off", "Aus"), () -> SelfWork.on(c), on -> { SelfWork.set(c, on); DiagLog.add("own", "switch " + (on ? "on" : "off")); if (on && !SelfWorkNotice.allowed(c)) h.notices(); h.changed(); }));
        s.says(Cards.DETAIL, LOOK.text, () -> !SelfWork.on(c) ? "" : joined(SelfWork.what(), SelfWork.lastEnd(c), SelfWork.advice(c), h.guarded() ? Lang.t("Password protection is on. Because of that I cannot start while Gen is closed.", "Der Passwortschutz ist an. Darum kann ich nicht starten, wenn Gen zu ist.") : ""));
        s.add(s.rows.when(s.rows.tap(R.drawable.ic_bell, Lang.t("Allow notices", "Hinweise erlauben"), () -> Lang.t("Without them I do not start. I never work unseen.", "Ohne sie starte ich nicht. Ich arbeite nie heimlich."), h::notices), () -> SelfWork.on(c) && !SelfWorkNotice.allowed(c)));
        s.add(s.rows.when(s.rows.tap(R.drawable.ic_play_on, Lang.t("End the pause", "Pause beenden"), null, () -> { SelfWork.set(c, true); s.read(); }), () -> SelfWork.paused(c)));
        s.add(s.rows.when(s.rows.tap(R.drawable.ic_battery_high, Lang.t("Work for hours without a break", "Stundenlang ohne Pause arbeiten"), () -> Lang.t("I need unrestricted battery use for this. Android asks you.", "Dafür brauche ich uneingeschränkte Akkunutzung. Android fragt dich."), h::battery), () -> SelfWork.on(c) && !SelfWork.unrestricted(c)));
        s.add(s.rows.when(s.rows.tap(R.drawable.ic_notebook, Lang.t("My runs", "Meine Läufe"), () -> SelfWork.last(c), () -> h.from(s.dialog, this::runs)), () -> !SelfWork.diary(c).isEmpty()));
        s.group(Lang.t("How it works", "So läuft es")); String[] facts = {
            Lang.t("I learn, go on with my projects and test my own programs. Day and night, with or without the charger, down to 20 % battery.", "Ich lerne, arbeite an meinen Projekten und teste meine eigenen Programme. Tag und Nacht, mit oder ohne Ladekabel, bis 20 % Akku."),
            Lang.t("A notice with Stop stands there the whole time. Stop turns this off until you turn it on again.", "Die ganze Zeit steht ein Hinweis mit Stopp da. Stopp schaltet das aus, bis du es wieder einschaltest."),
            Lang.t("I pause when the phone gets warm or its memory gets short. While you use the phone, I work with less power.", "Ich mache Pause, wenn das Handy warm oder sein Speicher knapp wird. Während du das Handy benutzt, arbeite ich mit weniger Kraft."),
            Lang.t("I read public pages as text. I buy and install nothing and sign in nowhere. Only search words leave the phone.", "Ich lese öffentliche Seiten als Text. Ich kaufe und installiere nichts und melde mich nirgends an. Nur Suchwörter verlassen das Handy."),
            Lang.t("My data is open during that time, also while the phone is locked. When you open Gen, the run ends at once.", "Meine Daten sind in dieser Zeit offen, auch wenn das Handy gesperrt ist. Wenn du Gen öffnest, endet der Lauf sofort."),
            Lang.t("It needs battery, and the phone gets warm more often. Android decides when I may start and can end a run.", "Das braucht Akku, und das Handy wird öfter warm. Android entscheidet, wann ich starten darf, und kann einen Lauf beenden.")};
        int[] signs = {R.drawable.ic_lightning, R.drawable.ic_stop_on, R.drawable.ic_thermometer_simple, R.drawable.ic_globe_simple, R.drawable.ic_lock_simple, R.drawable.ic_battery_medium};
        for (int i = 0; i < facts.length; i++) { Cards.Row r = s.add(new Cards.Row(a, LOOK, signs[i], facts[i], "", Cards.none(a))); r.title.setTextSize(Cards.DETAIL); }
        s.open(h.window().setTitle(Lang.t("While Gen is closed", "Wenn Gen zu ist")).setNegativeButton(close(), null));
    }
    private static String joined(String... parts) { StringBuilder b = new StringBuilder(); for (String p : parts) if (p != null && !p.isEmpty()) b.append(b.length() == 0 ? "" : "\n").append(p); return b.toString(); }
    private void runs() {
        final Context c = a.getApplicationContext(); final AlertDialog[] d = new AlertDialog[1]; LinearLayout box = column(); box.addView(reading(SelfWork.diary(c).trim())); box.addView(last(d, Lang.t("Hold to clear", "Zum Leeren halten"), () -> { SelfWork.forgetRuns(c); d[0].dismiss(); }));
        d[0] = h.window().setTitle(Lang.t("My runs while Gen was closed", "Meine Läufe, während Gen zu war")).setView(scroll(box)).setNegativeButton(back(), null).show();
    }
}
