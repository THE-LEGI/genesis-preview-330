package org.genesis.preview;

import android.annotation.SuppressLint;
import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;

/** Update 78: the page "Settings". What has only two or three states changes right here; everything else opens its window. */
@SuppressLint("ViewConstructor")
final class SettingsPage extends LinearLayout {
    static final int LANGUAGE = 0, LOOK = 1, FULL = 2, VOICE = 3, BODY = 4, PLUGINS = 5, MIND = 6, WEB = 7, LIVE = 8, DISCORD = 9, PASSWORD = 10, QUICK = 11, LOCK = 12, UPDATES = 13, LICENCES = 14, ADVANCED = 15;

    interface Host {
        boolean free();
        boolean is(int key);
        void set(int key, boolean on);
        CharSequence says(int key);
        void open(int key);
        /** Which of a short choice is taken, and the owner takes another one. */
        int at(int key);
        void pick(int key, int index);
    }

    private final Context c; private final Motion.Look look; private final Host host; private final Rows rows;

    SettingsPage(Context c, Motion.Look look, Host host) {
        super(c); this.c = c; this.look = look; this.host = host; rows = new Rows(c, look, host::free); setOrientation(VERTICAL);
        View title = Cards.title(c, look, Lang.t("Settings", "Einstellungen")); LayoutParams t = new LayoutParams(-1, -2); t.setMargins(Cards.px(c, Cards.SIDE), Cards.px(c, Cards.GAP), Cards.px(c, Cards.SIDE), 0); addView(title, t);

        group(Lang.t("General", "Allgemein"));
        add(rows.pick(R.drawable.ic_translate, Lang.t("Language", "Sprache"), null, new String[]{"English", "Deutsch"}, () -> host.at(LANGUAGE), i -> host.pick(LANGUAGE, i)));
        add(rows.pick(R.drawable.ic_palette, Lang.t("Appearance", "Darstellung"), null, new String[]{Lang.t("Dark", "Dunkel"), Lang.t("Light", "Hell"), Lang.t("Like the phone", "Wie Handy")}, () -> host.at(LOOK), i -> host.pick(LOOK, i)));
        flip(FULL, R.drawable.ic_arrows_out, Lang.t("Full screen", "Vollbild"), false);
        tap(VOICE, R.drawable.ic_speaker_high, Lang.t("Voice and conversation", "Stimme und Gespräch"));
        flip(BODY, R.drawable.ic_heartbeat, Lang.t("Body check", "Körper-Check"), true);

        group(Lang.t("Intelligence", "Intelligenz"));
        tap(PLUGINS, R.drawable.ic_puzzle_piece, "Plugins");
        tap(MIND, R.drawable.ic_cpu, Lang.t("Thinking and online help", "Denken und Online-Hilfe"));

        group(Lang.t("Connections", "Verbindungen"));
        flip(WEB, R.drawable.ic_globe_simple, Lang.t("Search the internet", "Im Internet suchen"), true);
        flip(LIVE, R.drawable.ic_lightning, Lang.t("Live data", "Live-Daten"), true);
        tap(DISCORD, R.drawable.ic_discord_logo, Lang.t("Discord bot", "Discord-Bot"));

        group(Lang.t("Security", "Sicherheit"));
        flip(PASSWORD, R.drawable.ic_lock_key, Lang.t("Password protection", "Passwortschutz"), false);
        flip(QUICK, R.drawable.ic_fingerprint, Lang.t("Unlock with fingerprint or PIN", "Mit Fingerabdruck oder PIN entsperren"), false);
        tap(LOCK, R.drawable.ic_lock_simple, Lang.t("Lock now", "Jetzt sperren"));

        group("System");
        tap(UPDATES, R.drawable.ic_download_simple, Lang.t("Updates and version", "Updates und Version"));
        tap(LICENCES, R.drawable.ic_scroll, Lang.t("Licences", "Lizenzen"));
        tap(ADVANCED, R.drawable.ic_sliders_horizontal, Lang.t("Advanced", "Erweitert"));
        addView(new View(c), new LayoutParams(1, Cards.px(c, Cards.GROUP))); Cards.join(this);
    }

    private void add(View v) { addView(v, new LayoutParams(-1, -2)); }
    private void group(String title) { add(Cards.group(c, look, title)); }
    private void tap(int key, int icon, String title) { add(rows.tap(icon, title, () -> host.says(key), () -> host.open(key))); }
    private void flip(int key, int icon, String title, boolean details) {
        add(details ? rows.flip(icon, title, () -> host.says(key), () -> host.is(key), on -> host.set(key, on), () -> host.open(key)) : rows.flip(icon, title, () -> host.says(key), () -> host.is(key), on -> host.set(key, on)));
    }
    void refresh() { rows.refresh(); }
}
