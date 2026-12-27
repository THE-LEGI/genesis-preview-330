package org.genesis.preview;

import android.app.AlertDialog;
import android.net.Uri;
import android.view.View;
import android.widget.LinearLayout;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/** Update 78: small windows of the main screen: the bell, her way into the internet with the websites that did not let her in, and the games. */
final class SmallWindows extends Windows {
    private final SetupWindows.Host h; private final GenWindows messages;
    SmallWindows(SetupWindows.Host host, GenWindows messages) { super(host); h = host; this.messages = messages; }

    private static String nothing() { return Lang.t("Nothing new", "Nichts Neues"); }

    /** The bell. When she has written something, the main window opens that at once instead. */
    void bell() {
        final Sheet s = new Sheet(x -> h.ask("inbox", data(), x::show));
        s.add(s.rows.tap(R.drawable.ic_chat_circle_text, Lang.t("What I wrote to you", "Was ich dir geschrieben habe"), SmallWindows::nothing, () -> h.from(s.dialog, messages::messages)));
        s.add(s.rows.tap(R.drawable.ic_arrow_clockwise, Lang.t("Updates of me", "Updates von mir"), () -> AutomaticUpdateJob.unread(a) ? Lang.t("New", "Neu") : nothing(), () -> h.from(s.dialog, () -> h.go(SetupWindows.Do.HISTORY))));
        s.add(refused(s));
        s.open(h.window().setTitle(Lang.t("What is new", "Was es Neues gibt")).setNegativeButton(close(), null));
    }

    /** May she use the internet, and what she does there. */
    void web() {
        final Sheet s = new Sheet(x -> h.ask("inbox", data(), x::show)); final Rows.Is on = () -> h.is(SetupWindows.Do.WEB);
        s.add(s.rows.flip(R.drawable.ic_globe_simple, Lang.t("I may use the internet", "Ich darf ins Internet"), () -> on.is() ? Lang.t("On · I search and read public pages", "An · ich suche und lese öffentliche Seiten") : Lang.t("Off · I use only what is on this phone", "Aus · ich nutze nur, was auf diesem Handy ist"), on, h::web));
        s.add(s.rows.when(refused(s), on));
        if (h.developer()) s.add(s.rows.when(s.rows.tap(R.drawable.ic_wrench, Lang.t("Research tools", "Werkzeuge für Recherche"), () -> Lang.t("For developers", "Für Entwickler, auf Englisch"), () -> h.from(s.dialog, () -> h.go(SetupWindows.Do.LEARN))), on));
        s.says(Cards.DETAIL, LOOK.soft, () -> Lang.t(
            "With the internet I look things up for you, check facts that I am not sure about, and learn about your goals. For this I send the words I search for and open public pages.\n\nI never sign in and I never pay. If a website needs a sign-in, you do it once by hand in my browser window. After that I can read it too.",
            "Mit dem Internet schlage ich Dinge für dich nach, prüfe Angaben, bei denen ich unsicher bin, und lerne zu deinen Zielen. Dafür schicke ich die Wörter, nach denen ich suche, und öffne öffentliche Seiten.\n\nIch melde mich nie an und bezahle nie. Wenn eine Website eine Anmeldung braucht, machst du sie einmal von Hand in meinem Browserfenster. Danach kann ich sie auch lesen."));
        s.open(h.window().setTitle(Lang.t("Search the internet", "Im Internet suchen")).setNegativeButton(close(), null));
    }

    void games() {
        final Sheet s = new Sheet(x -> x.show(new JSONObject()));
        s.add(s.rows.tap(R.drawable.ic_chess, Lang.t("Chess", "Schach"), () -> Lang.t("Against me or a friend, puzzles, all rules", "Gegen mich oder einen Freund, Aufgaben, alle Regeln"), () -> h.go(SetupWindows.Do.CHESS)));
        s.add(s.rows.tap(R.drawable.ic_x, Lang.t("Tic Tac Toe", "Tic-Tac-Toe"), () -> Lang.t("Against me or a friend", "Gegen mich oder einen Freund"), () -> h.go(SetupWindows.Do.TIC_TAC_TOE)));
        s.open(h.window().setTitle(Lang.t("Games", "Spiele")).setNegativeButton(close(), null));
    }

    private static int open(JSONObject inbox) { int n = 0; JSONArray all = list(inbox, "items"); for (int i = 0; i < all.length(); i++) if (!all.optJSONObject(i).optBoolean("resolved")) n++; return n; }
    private View refused(final Sheet s) {
        return s.rows.tap(R.drawable.ic_lock_simple, Lang.t("Websites that refused me", "Websites, die mich abgewiesen haben"), () -> { int n = open(s.now); return n == 0 ? Lang.t("None", "Keine") : n == 1 ? Lang.t("1 website", "1 Website") : n + Lang.t(" websites", " Websites"); }, () -> h.from(s.dialog, this::refusals));
    }
    /** The list. What the owner has settled stays there, but without a mark. */
    private void refusals() {
        final ListWindow[] w = new ListWindow[1];
        w[0] = ListWindow.open(a, h.window().setNegativeButton(back(), null).setNeutralButton(Lang.t("All done", "Alle erledigt"), null), Lang.t("Websites that refused me", "Websites, die mich abgewiesen haben"), Lang.t("No website has refused me.", "Keine Website hat mich abgewiesen."),
            (item, row) -> h.from(w[0].dialog, () -> one((JSONObject) item.about)), window -> h.ask("inbox", data(), r -> {
                final List<ListWindow.Item> out = new ArrayList<>(); JSONArray all = list(r, "items");
                for (int i = 0; i < all.length(); i++) {
                    JSONObject x = all.optJSONObject(i); boolean done = x.optBoolean("resolved"); int times = x.optInt("count", 1);
                    out.add(new ListWindow.Item(done ? R.drawable.ic_check_circle : R.drawable.ic_lock_simple, name(x.optString("url")), x.optString("message") + (done ? " · " + Lang.t("done", "erledigt") : times > 1 ? " · " + times + Lang.t(" times", "-mal") : ""), !done, x));
                }
                window.show(out); View all1 = window.dialog.getButton(AlertDialog.BUTTON_NEUTRAL); if (all1 != null) all1.setVisibility(open(r) == 0 ? View.GONE : View.VISIBLE);
            }));
        stays(w[0].dialog, AlertDialog.BUTTON_NEUTRAL, () -> settle("all", null));
    }
    private void settle(String id, final AlertDialog window) { h.ask("resolve_notice", data("id", id, "confirmed", true), r -> { if (window != null) window.dismiss(); ListWindow.all(); fresh(); }); }
    private void one(final JSONObject x) {
        final String address = x.optString("url"); final boolean open = !x.optBoolean("resolved"), page = address.startsWith("https://"); LinearLayout box = column();
        box.addView(reading(x.optString("message"))); box.addView(text(address, Cards.LABEL, LOOK.soft), below(px(6)));
        AlertDialog.Builder b = h.window().setTitle(name(address)).setView(scroll(box)).setNegativeButton(back(), null);
        if (open) b.setNeutralButton(Lang.t("Done", "Erledigt"), null); if (page) b.setPositiveButton(Lang.t("Open the page", "Seite öffnen"), null);
        final AlertDialog d = b.show(); if (open) stays(d, AlertDialog.BUTTON_NEUTRAL, () -> settle(x.optString("id"), d)); if (page) leads(d, AlertDialog.BUTTON_POSITIVE, () -> h.site(address));
    }
    /** The website, and the way to the page when it is short. */
    static String name(String address) {
        Uri u = Uri.parse(address); String site = u.getHost() == null ? address : u.getHost().replaceFirst("^www\\.", ""), way = u.getPath() == null || u.getPath().length() < 2 ? "" : u.getPath(); return site + (way.length() > 34 ? way.substring(0, 32) + "…" : way);
    }
}
