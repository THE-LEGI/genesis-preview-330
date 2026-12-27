package org.genesis.preview;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/** Update 78: small windows of the main screen: the bell, her way into the internet with the websites that did not let her in, the games, and her bot on Discord. */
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

    // ---- her bot on Discord ----

    /** How the bot is, in one line. */
    static String bot(Context c) {
        if (!DiscordBot.hasToken(c)) return Lang.t("Off · no bot token yet", "Aus · noch kein Bot-Token");
        if (!DiscordBot.problem.isEmpty()) return DiscordBot.problem;
        return DiscordBot.live == null ? Lang.t("Off", "Aus") : DiscordBot.state.isEmpty() ? Lang.t("Starting…", "Startet…") : DiscordBot.state;
    }
    void discord() {
        final Rows.Is has = () -> DiscordBot.hasToken(a), runs = () -> has.is() && DiscordBot.live != null, on = () -> runs.is() || has.is() && DiscordBot.on(a) && DiscordBot.problem.isEmpty();
        final Sheet s = new Sheet(x -> x.show(new JSONObject()));
        s.says(Cards.DETAIL, LOOK.soft, () -> Lang.t("I answer on your Discord servers: /music, /chess, /tictactoe and /gen. I read no other messages there. The bot runs only while this is on and the phone is running.", "Ich antworte auf deinen Discord-Servern: /music, /chess, /tictactoe und /gen. Andere Nachrichten lese ich dort nicht. Der Bot läuft nur, solange er hier an ist und das Handy läuft.").replace("/", "/\u2060"));      // a command is never cut behind its slash
        s.add(s.rows.when(s.rows.flip(R.drawable.ic_discord_logo, Lang.t("My bot", "Mein Bot"), () -> bot(a), on, now -> { if (now) start(); else DiscordBot.stop(a); }), has));
        s.add(s.rows.when(s.rows.tap(R.drawable.ic_share_network, Lang.t("Invite the bot to a server","Bot auf einen Server einladen"), () -> Lang.t("You choose the server on a page of Discord", "Du wählst den Server auf einer Seite von Discord"), () -> h.from(s.dialog, this::invite)), () -> !DiscordBot.application(a).isEmpty()));
        s.add(s.rows.when(s.rows.tap(R.drawable.ic_music_notes, Lang.t("Who controls the music", "Wer die Musik steuert"), () -> DiscordBot.claimed(a) ? Lang.t("Only you", "Nur du") : Lang.t("Nobody yet · tap for your code", "Noch niemand · tippe für deinen Code"), () -> h.from(s.dialog, this::claim)), runs));
        s.add(s.rows.tap(R.drawable.ic_lock_key, Lang.t("Bot token", "Bot-Token"), () -> has.is() ? Lang.t("Saved · sealed on this phone", "Gespeichert · auf diesem Handy versiegelt") : Lang.t("Not entered yet", "Noch nicht eingegeben"), () -> h.from(s.dialog, this::token)));
        s.add(s.rows.tap(R.drawable.ic_info, Lang.t("How to set it up","So richtest du es ein"), () -> Lang.t("Six steps", "Sechs Schritte"), () -> h.from(s.dialog, this::steps)));
        final Runnable look = () -> s.page.post(Rows::all);      // the state comes from the bot's own threads
        s.page.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) { DiscordBot.watchers.add(look); }
            @Override public void onViewDetachedFromWindow(View v) { DiscordBot.watchers.remove(look); }
        });
        s.open(h.window().setTitle(Lang.t("Discord bot", "Discord-Bot")).setNegativeButton(close(), null));
    }
    private void start() { if (!DiscordBot.start(a)) h.tell(Lang.t("The bot could not start.", "Der Bot konnte nicht starten.")); }
    private void token() {
        final EditText e = field(Lang.t("Bot token", "Bot-Token"), 1); e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS); if (Build.VERSION.SDK_INT >= 26) e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        final AlertDialog[] d = new AlertDialog[1]; LinearLayout box = column(); boolean has = DiscordBot.hasToken(a);
        box.addView(reading(Lang.t("Copy it from the page \"Bot\" of your application in Discord's developer portal. I seal it on this phone and send it only to Discord.", "Kopiere es von der Seite „Bot“ deiner Anwendung im Entwicklerportal von Discord. Ich versiegle es auf diesem Handy und sende es nur an Discord."))); box.addView(e, below(px(10)));
        if (has) box.addView(last(d, Lang.t("Hold to forget the token", "Halten: Token vergessen"), () -> { DiscordBot.forget(a); d[0].dismiss(); Rows.all(); }));
        d[0] = h.window().setTitle(has ? Lang.t("A new bot token", "Ein neues Bot-Token") : Lang.t("Bot token", "Bot-Token")).setView(scroll(box)).setNegativeButton(back(), null).setPositiveButton(Lang.t("Save", "Speichern"), null).show(); quiet(d[0]); needs(d[0], e, 40, "");
        d[0].setOnCancelListener(x -> e.setText(""));
        saves(d[0], () -> {
            try { DiscordBot.stop(a); DiscordBot.saveToken(a, e.getText().toString()); } catch (Exception x) { h.tell(x.getMessage() == null ? Lang.t("The token could not be saved.", "Das Token konnte nicht gespeichert werden.") : ErrorsGerman.of(x.getMessage())); return; }
            e.setText(""); View later = a.getWindow().getDecorView(); d[0].dismiss(); later.postDelayed(this::start, 700);      // the old bot ends first
        });
    }
    private void invite() {
        final String link = DiscordRules.invite(DiscordBot.application(a)); LinearLayout box = column(); box.addView(reading(Lang.t("Discord asks you which server. The bot wants to do only three things there: send messages, embed links and use slash commands.", "Discord fragt dich, welcher Server. Der Bot will dort nur drei Dinge: Nachrichten senden, Links einbetten und Slash-Befehle nutzen."))); box.addView(text(link, Cards.LABEL, LOOK.soft), below(px(6)));
        final AlertDialog d = h.window().setTitle(Lang.t("Invite the bot to a server","Bot auf einen Server einladen")).setView(scroll(box)).setNegativeButton(back(), null).setNeutralButton(Lang.t("Copy the link", "Link kopieren"), null).setPositiveButton(Lang.t("Open", "Öffnen"), null).show();
        stays(d, AlertDialog.BUTTON_NEUTRAL, () -> copy(link));
        stays(d, AlertDialog.BUTTON_POSITIVE, () -> { try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(link)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (RuntimeException x) { h.tell(Lang.t("No app can open the link.", "Keine App kann den Link öffnen.")); } });
    }
    /** A code that works once. It shows Discord which account is the owner's. */
    private void claim() {
        String code = DiscordBot.claimCode(); if (code.isEmpty()) { h.tell(Lang.t("The bot is not running.", "Der Bot läuft nicht.")); return; }
        LinearLayout box = column(); TextView big = text(code, 34, LOOK.accent); big.setGravity(Gravity.CENTER); big.setLetterSpacing(0.12f); big.setTypeface(Cards.medium()); box.addView(big);
        box.addView(reading(Lang.t("Type this on Discord:\n/gen claim code:" + code + "\n\nThe code works once. After that only you control the music.", "Tippe das auf Discord:\n/gen claim code:" + code + "\n\nDer Code gilt einmal. Danach steuerst nur du die Musik.")));
        h.window().setTitle(Lang.t("Your code", "Dein Code")).setView(scroll(box)).setNegativeButton(back(), null).show();
    }
    private void steps() {
        LinearLayout box = column(); box.addView(reading(Lang.t(
            "1. Open discord.com/developers/applications in a browser and sign in.\n2. Tap \"New Application\" and give it a name.\n3. Go to \"Bot\", tap \"Reset Token\" and copy the token.\n4. Here: put in the bot token.\n5. Here: invite the bot to a server.\n6. Here: tap \"Who controls the music\" and type your code on Discord.\n\nYou need no special switches on the page \"Bot\". The first time it can take a few minutes until the commands appear.",
            "1. Öffne discord.com/developers/applications im Browser und melde dich an.\n2. Tippe auf „New Application“ und gib einen Namen ein.\n3. Geh zu „Bot“, tippe auf „Reset Token“ und kopiere das Token.\n4. Hier: Gib das Bot-Token ein.\n5. Hier: Lade den Bot auf einen Server ein.\n6. Hier: Tippe auf „Wer die Musik steuert“ und gib deinen Code auf Discord ein.\n\nAuf der Seite „Bot“ brauchst du keine besonderen Schalter. Beim ersten Mal dauert es ein paar Minuten, bis die Befehle erscheinen.")));
        h.window().setTitle(Lang.t("How to set it up","So richtest du es ein")).setView(scroll(box)).setNegativeButton(back(), null).show();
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
