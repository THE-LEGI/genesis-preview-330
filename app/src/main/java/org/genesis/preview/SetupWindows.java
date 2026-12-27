package org.genesis.preview;

import android.Manifest;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.os.Build;
import android.speech.tts.Voice;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONObject;

/**
 * Update 78: the windows behind the page Settings: her voice and ears, updates, how things stand, learning from the screen, thinking
 * and online help, the phone as her body, and the tools for rare cases. A choice counts at once and nothing has to be saved.
 * Turning something off never asks; turning something on asks only when words, sound or pictures may leave the phone or show other people.
 */
final class SetupWindows extends Windows {
    /** What only the main window can open, start or say. */
    enum Do {
        TALK, HANDS_FREE, HUSH, SPEECH_PAGE, PHONE_LANGUAGE, REFERENCE, LABORATORY, VOICE_REPORT,
        INSTALL, FILE, BUILDS, GITHUB, GITHUB_OFF, BUILD, BUILD_OFF, SOURCE, PROGRESS, FOLDER, NOTICES, HISTORY, UNBLOCK,
        WORK, MESSAGE, ENGINE, WEB, PLACE, SCREEN, SCREEN_HELP, PICTURES, EYES, PROTECTION,
        SELF_TEST, DIAGNOSTICS, SERVICES, TOOLS, LEARN, WORKSPACE, CHARTER, CHATS_WITH, CHESS, TIC_TAC_TOE,
        KEY, KEY_OFF, LOCAL, FREE, FAST, STRONG, ACCESS, PROBE
    }
    interface Host extends PluginWindows.Host {
        void go(Do what);
        /** The same fact in a few words. */
        String says(Do what);
        boolean is(Do what);
        /** The language she listens and speaks in at this moment: "en" or "de". */
        String speaks();
        /** The voices this phone has for a language; null when it has none or cannot tell. */
        void voices(String lang, Consumer<List<Voice>> then);
        void say(String text, String lang);
        /** Voices that need the internet may be used, or not. */
        void online(boolean on);
        /** She may search the internet and read public pages, or not. */
        void web(boolean on);
        /** Looks for a new version, or loads it. {@code line} tells how far it is; {@code then} gets version, newer, ready and size, or failed. */
        void release(boolean load, Consumer<String> line, GenWindows.Then then);
        /** Where her answers come from: local, free, fast, quality or another service. */
        String mode();
        String route();
        String context();
        void routed(String route, String context);
        /** Something on the screen depends on what was changed here. */
        void card();
    }

    private static final String ALOUD = "voice-auto-english", TONGUE = "voice-language-16", NATURAL = "speech-natural", WORDS = "speech-pronunciations", NET = "voice-network-approved", PHONE = "microphone-system-approved", WHISPER = "whisper-standing";
    private static final String[] TONGUES = {"auto", "en", "de"};

    private final Host h; private final PluginWindows plug; private final StoreWindows store;
    SetupWindows(Host host, PluginWindows plug, StoreWindows store) { super(host); h = host; this.plug = plug; this.store = store; }

    private boolean on(String key) { return h.prefs().getBoolean(key, false); }
    private void put(String key, boolean on) { h.prefs().edit().putBoolean(key, on).apply(); Rows.all(); }
    private int value(String key, int usual, int min, int max) { return VoicePolicy.bounded(h.prefs().getInt(key, usual), min, max); }
    private Sheet sheet() { return new Sheet(x -> x.show(new JSONObject())); }
    /** Opens the next window from this one, and that one leads back here. */
    private Runnable next(final Sheet s, final Runnable open) { return () -> h.from(s.dialog, open); }
    private Runnable go(final Sheet s, final Do what) { return next(s, () -> h.go(what)); }
    /** One question before something is turned on. */
    private void ask(String title, String words, String yes, final Runnable then) { h.step().setTitle(title).setMessage(words).setNegativeButton(cancel(), null).setPositiveButton(yes, (d, w) -> { then.run(); Rows.all(); }).show(); }
    /** The colour of a row's second line while something is wrong. */
    private void warns(Sheet s, final Cards.Row r, final Rows.Is wrong) { s.rows.also(() -> r.detail.setTextColor(wrong.is() ? LOOK.dangerText : LOOK.soft)); }

    // ---- her voice and her ears ----

    void voice() {
        final Sheet s = sheet();
        s.add(s.rows.flip(R.drawable.ic_speaker_high, Lang.t("Read answers aloud", "Antworten vorlesen"), () -> on(ALOUD) ? Lang.t("On · people near you may hear it", "An · Leute in der Nähe hören vielleicht mit") : Lang.t("Off · tap the speaker under an answer", "Aus · tippe auf den Lautsprecher unter einer Antwort"),
            () -> on(ALOUD), on -> { if (!on) h.go(Do.HUSH); put(ALOUD, on); }));
        s.add(s.rows.tap(R.drawable.ic_waveform, Lang.t("My voice", "Meine Stimme"), this::voiceName, next(s, this::voices)));
        s.add(s.rows.tap(R.drawable.ic_sliders_horizontal, Lang.t("How I speak", "Wie ich spreche"), () -> Lang.t("Speed ", "Tempo ") + value(rate(), 100, 60, 150) + Lang.t(" %, pauses, own words", " %, Pausen, eigene Wörter"), next(s, this::speech)));
        s.add(s.rows.pick(R.drawable.ic_translate, Lang.t("Language I speak and hear", "Sprache beim Reden und Hören"), null, new String[]{Lang.t("Automatic", "Automatisch"), "English", "Deutsch"}, this::tongue, i -> h.prefs().edit().putString(TONGUE, TONGUES[i]).apply()));
        s.add(s.rows.tap(R.drawable.ic_ear, Lang.t("How I listen", "Wie ich zuhöre"), this::ears, next(s, this::listening)));
        s.group(Lang.t("Conversation", "Gespräch"));
        s.add(s.rows.tap(R.drawable.ic_microphone, Lang.t("Talk with me", "Mit mir reden"), () -> Lang.t("You check your words, then you send them.", "Du prüfst deine Worte und sendest sie dann."), go(s, Do.TALK)));
        s.add(s.rows.tap(R.drawable.ic_chat_circle_text, Lang.t("Talk hands-free", "Freihändig reden"), () -> Lang.t("Your words are sent by themselves after 3 seconds.", "Deine Worte werden nach 3 Sekunden von selbst gesendet."), go(s, Do.HANDS_FREE)));
        s.open(h.window().setTitle(Lang.t("Voice and conversation", "Stimme und Gespräch")).setNegativeButton(close(), null));
    }
    private int tongue() { String now = h.prefs().getString(TONGUE, "auto"); for (int i = 0; i < TONGUES.length; i++) if (TONGUES[i].equals(now)) return i; return 0; }
    private String rate() { return h.is(Do.REFERENCE) ? "neural-rate" : "voice-rate"; }
    private static String tongueName(String lang) { return "de".equals(lang) ? Lang.t("German", "Deutsch") : Lang.t("English", "Englisch"); }
    private String voiceName() {
        if (h.is(Do.REFERENCE)) return Lang.t("Your reference voice (Pocket TTS)", "Deine Referenzstimme (Pocket TTS)");
        String lang = h.speaks(), name = h.prefs().getString("voice-name-" + lang, ""), title = h.prefs().getString("voice-title-" + lang, "");
        return tongueName(lang) + " · " + (name.isEmpty() ? Lang.t("your phone chooses it", "dein Handy sucht sie aus") : title.isEmpty() ? name : title);
    }
    private String ears() {
        return VoiceController.ownEars(a) ? Lang.t("With my own ears, without the internet", "Mit meinen eigenen Ohren, ohne Internet") : VoiceController.phoneRecognition(a) ? Lang.t("With the recognition of your phone", "Mit der Erkennung deines Handys")
            : on(PHONE) ? Lang.t("With the speech service of your phone", "Mit dem Sprachdienst deines Handys") : Lang.t("Not possible yet · tap to change that", "Noch nicht möglich · tippe, um das zu ändern");
    }
    /** Words that show how she sounds: a greeting, or a time, a percentage, a question and one long sentence. */
    private static String sample(String lang, boolean all) {
        boolean de = "de".equals(lang);
        return !all ? de ? "Hallo, ich bin Gen. So klinge ich. Soll ich diese Stimme behalten?" : "Hi, I'm Gen. This is how I sound. Shall I keep this voice?"
            : de ? "Hallo, ich bin Gen. Es ist 21:30 Uhr und der Akku steht bei 80 %. Soll ich weitermachen? Hier ist ein längerer Satz, damit du hörst, wie ich vor einem langen Satz kurz Luft hole."
            : "Hi, I'm Gen. It's 9:30 pm and the battery is at 80%. Shall I continue? Here's a longer sentence, so you can hear how I take a short breath before I say all of it.";
    }

    /** The voices of the phone. A tap takes one and lets the owner hear it; the list stays, so that several can be tried. */
    void voices() {
        final String lang = h.speaks(); final ListWindow[] w = new ListWindow[1]; final List<Voice> all = new ArrayList<>();
        w[0] = ListWindow.open(a, h.window().setNegativeButton(back(), null).setNeutralButton(Lang.t("More voices", "Mehr Stimmen"), null), "de".equals(lang) ? Lang.t("My German voice", "Meine deutsche Stimme") : Lang.t("My English voice", "Meine englische Stimme"),
            Lang.t("Your phone has no voice for this language yet. Tap \"More voices\".", "Dein Handy hat noch keine Stimme für diese Sprache. Tippe auf „Mehr Stimmen“."), (item, row) -> {
                Voice v = item.about instanceof Voice ? (Voice) item.about : null;
                h.prefs().edit().putBoolean("neural-voice-mode", false).putString("voice-name-" + lang, v == null ? "" : v.getName()).putString("voice-title-" + lang, v == null ? "" : item.title.toString()).apply();
                w[0].show(choices(lang, all)); Rows.all(); h.say(sample(lang, false), lang);
            }, window -> h.voices(lang, found -> {
                if (found == null && all.isEmpty()) { window.show(java.util.Collections.singletonList(new ListWindow.Item(R.drawable.ic_warning, Lang.t("I could not read the voices of your phone", "Ich konnte die Stimmen deines Handys nicht lesen"), Lang.t("Please open this window again in a moment.", "Öffne dieses Fenster bitte gleich noch einmal."), false, null))); return; }
                if (found != null) { all.clear(); all.addAll(found); } window.show(all.isEmpty() ? new ArrayList<>() : choices(lang, all));
            }));
        leads(w[0].dialog, AlertDialog.BUTTON_NEUTRAL, this::more);
    }
    private List<ListWindow.Item> choices(String lang, List<Voice> all) {
        List<ListWindow.Item> out = new ArrayList<>(); String now = h.is(Do.REFERENCE) ? null : h.prefs().getString("voice-name-" + lang, ""); boolean places = false; for (Voice v : all) places |= !all.get(0).getLocale().getCountry().equals(v.getLocale().getCountry());
        out.add(new ListWindow.Item(R.drawable.ic_waveform, Lang.t("Automatic", "Automatisch"), Lang.t("The best voice on your phone", "Die beste Stimme auf deinem Handy"), "".equals(now), ""));
        for (int i = 0; i < all.size(); i++) {
            Voice v = all.get(i); String place = places ? v.getLocale().getDisplayCountry(Lang.german() ? Locale.GERMAN : Locale.ENGLISH) : "";
            out.add(new ListWindow.Item(R.drawable.ic_waveform, Lang.t("Voice ", "Stimme ") + (i + 1) + (place.isEmpty() ? "" : " · " + place), good(v.getQuality()) + (v.isNetworkConnectionRequired() ? Lang.t(" · needs the internet", " · braucht das Internet") : Lang.t(" · on your phone", " · auf deinem Handy")), v.getName().equals(now), v));
        }
        return out;
    }
    private static String good(int quality) { return quality >= Voice.QUALITY_VERY_HIGH ? Lang.t("Very good sound", "Sehr guter Klang") : quality >= Voice.QUALITY_HIGH ? Lang.t("Good sound", "Guter Klang") : quality >= Voice.QUALITY_NORMAL ? Lang.t("Normal sound", "Normaler Klang") : Lang.t("Simple sound", "Einfacher Klang"); }
    private void more() {
        final Sheet s = sheet();
        s.add(s.rows.tap(R.drawable.ic_download_simple, Lang.t("Voices of your phone", "Stimmen deines Handys"), () -> Lang.t("Load more of them on Android's own page.", "Lade weitere auf Androids eigener Seite."), go(s, Do.SPEECH_PAGE)));
        s.add(s.rows.flip(R.drawable.ic_cloud, Lang.t("Voices from the internet", "Stimmen aus dem Internet"), () -> on(NET) ? Lang.t("Allowed · they get the text I read aloud", "Erlaubt · sie bekommen den vorgelesenen Text") : Lang.t("Off · only voices on your phone", "Aus · nur Stimmen auf deinem Handy"), () -> on(NET), on -> {
            if (!on) { h.online(false); put(NET, false); return; }
            ask(Lang.t("Voices from the internet?", "Stimmen aus dem Internet?"), Lang.t("Some of the best voices of Google and Samsung need the internet. The text that is read aloud then goes to that company, and it makes the sound.\n\nOnly what I read aloud is sent. The voices on your phone still work without the internet.",
                "Einige der besten Stimmen von Google und Samsung brauchen das Internet. Der vorgelesene Text geht dann an diese Firma, und sie macht daraus den Ton.\n\nGesendet wird nur, was ich vorlese. Die Stimmen auf deinem Handy gehen weiterhin ohne Internet."), Lang.t("Allow", "Erlauben"), () -> { h.online(true); put(NET, true); });
        }));
        s.open(h.window().setTitle(Lang.t("More voices", "Mehr Stimmen")).setNegativeButton(back(), null));
    }

    private void speech() {
        final Sheet s = sheet(); final boolean own = h.is(Do.REFERENCE);
        slider(s, R.drawable.ic_gauge, Lang.t("Speed", "Tempo"), rate(), 100, own ? 70 : 60, own ? 130 : 150);
        slider(s, R.drawable.ic_speaker_high, Lang.t("Volume", "Lautstärke"), "voice-volume", 85, 0, 100);
        if (!own) slider(s, R.drawable.ic_waveform, Lang.t("Pitch", "Tonhöhe"), "voice-pitch", 100, 70, 150);
        slider(s, R.drawable.ic_pause_on, Lang.t("Pauses", "Pausen"), "speech-pauses", 100, 50, 150);
        s.add(s.rows.flip(R.drawable.ic_leaf, Lang.t("Speak naturally", "Natürlich sprechen"), () -> Lang.t("I say numbers, times and units as words and breathe before long sentences.", "Ich spreche Zahlen, Zeiten und Einheiten als Wörter und atme vor langen Sätzen."), () -> h.prefs().getBoolean(NATURAL, true), on -> { put(NATURAL, on); h.say(sample(h.speaks(), true), h.speaks()); }));
        s.add(s.rows.tap(R.drawable.ic_book_open, Lang.t("How I say your words", "Wie ich deine Wörter ausspreche"), () -> { int n = SpeechText.dictionary(h.prefs().getString(WORDS, "")).size(); return n == 0 ? Lang.t("For names and words that I say wrong", "Für Namen und Wörter, die ich falsch sage") : n == 1 ? Lang.t("One word", "Ein Wort") : n + Lang.t(" words", " Wörter"); }, next(s, this::words)));
        AlertDialog d = s.open(h.window().setTitle(Lang.t("How I speak", "Wie ich spreche")).setNegativeButton(back(), null).setNeutralButton(Lang.t("Listen", "Anhören"), null)); stays(d, AlertDialog.BUTTON_NEUTRAL, () -> h.say(sample(h.speaks(), true), h.speaks()));
    }
    /** A value from {@code min} to {@code max}. It counts when the owner lets go, and then they hear it. */
    private void slider(Sheet s, int icon, String title, final String key, int usual, final int min, int max) {
        final SeekBar bar = new SeekBar(a); bar.setMax(max - min); bar.setProgress(value(key, usual, min, max) - min); bar.setContentDescription(title); bar.setMinimumHeight(px(48)); bar.setPadding(px(10), 0, px(10), 0);
        bar.setProgressTintList(ColorStateList.valueOf(LOOK.accent)); bar.setThumbTintList(ColorStateList.valueOf(LOOK.accent)); bar.setProgressBackgroundTintList(ColorStateList.valueOf(LOOK.off));
        final Cards.Row r = s.rows.tell(icon, title, () -> bar.getProgress() + min + " %"); r.under(bar); s.add(r);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar b, int p, boolean user) { r.say(p + min + " %"); }
            @Override public void onStartTrackingTouch(SeekBar b) { h.go(Do.HUSH); }
            @Override public void onStopTrackingTouch(SeekBar b) { h.prefs().edit().putInt(key, b.getProgress() + min).apply(); Rows.all(); h.say(sample(h.speaks(), false), h.speaks()); }
        });
    }
    private void words() {
        final EditText e = field(Lang.t("SQL = sequel\nAlex = Allix", "WLAN = Weh-Lahn\nChloe = Klo-i"), 5); e.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS); e.setText(h.prefs().getString(WORDS, ""));
        LinearLayout box = column(); box.addView(e, below(px(4))); box.addView(text(Lang.t("Write one word per line: the word, an equals sign, and how I shall say it.", "Schreib ein Wort pro Zeile: das Wort, ein Gleichheitszeichen und wie ich es sagen soll."), Cards.DETAIL, LOOK.soft));
        final AlertDialog d = h.step().setTitle(Lang.t("How I say your words", "Wie ich deine Wörter ausspreche")).setView(scroll(box)).setNegativeButton(cancel(), null).setPositiveButton(Lang.t("Save", "Speichern"), null).show(); quiet(d);
        saves(d, () -> {
            String raw = e.getText().toString(); if (raw.length() > 8000) { h.tell(Lang.t("The list is too long.", "Die Liste ist zu lang.")); return; }
            int lines = 0, known = SpeechText.dictionary(raw).size(); for (String l : raw.split("\n")) if (!l.trim().isEmpty()) lines++;
            h.prefs().edit().putString(WORDS, raw).apply(); Rows.all();
            if (known < lines) h.tell(Lang.t("Saved. I did not understand " + (lines - known) + " of " + lines + " lines. Write them like this: word = how to say it.", "Gespeichert. " + (lines - known) + " von " + lines + " Zeilen habe ich nicht verstanden. Schreib sie so: Wort = Aussprache.")); else d.dismiss();
        });
    }

    private void listening() {
        final Sheet s = sheet();
        s.add(s.rows.tap(R.drawable.ic_ear, Lang.t("My own ears", "Meine eigenen Ohren"), () -> VoiceController.ownEars(a) ? Lang.t("Loaded · nothing leaves your phone", "Geladen · nichts verlässt dein Handy") : Lang.t("Not loaded yet · the best way, without the internet", "Fehlen noch · der beste Weg, ohne Internet"), next(s, () -> plug.ears(""))));
        if (Build.VERSION.SDK_INT >= 33 && VoiceController.phoneRecognition(a)) s.add(s.rows.tap(R.drawable.ic_download_simple, Lang.t("Language for your phone's recognition", "Sprache für die Erkennung deines Handys"), () -> { String news = h.says(Do.PHONE_LANGUAGE); return news.isEmpty() ? Lang.t("I check it and load it: ", "Ich prüfe und lade sie: ") + tongueName(h.speaks()) : news; }, () -> h.go(Do.PHONE_LANGUAGE)));
        s.add(s.rows.flip(R.drawable.ic_cloud, Lang.t("Speech service of your phone", "Sprachdienst deines Handys"), () -> on(PHONE) ? Lang.t("Allowed · I use it only when nothing else works", "Erlaubt · ich nutze ihn nur, wenn nichts anderes geht") : Lang.t("Off · it may send your voice to its company", "Aus · er kann deine Stimme an seine Firma senden"), () -> on(PHONE), on -> { if (on) phoneService(null); else put(PHONE, false); }));
        if (!"local".equals(h.mode()) || on(WHISPER)) s.add(s.rows.flip(R.drawable.ic_lightning, Lang.t("Send recordings to Groq without a question", "Aufnahmen ohne Rückfrage an Groq senden"), () -> Lang.t("Only while online help is on", "Nur während die Online-Hilfe an ist"), () -> on(WHISPER), on -> {
            if (!on) { put(WHISPER, false); return; }
            ask(Lang.t("Send recordings without a question?", "Aufnahmen ohne Rückfrage senden?"), Lang.t("While online help is on, a finished recording goes to Groq, which turns it into text. I do not ask again each time.\n\nA recording is at most 15 seconds long and is deleted afterwards. The text goes only into your message.",
                "Während die Online-Hilfe an ist, geht eine fertige Aufnahme an Groq und wird dort zu Text. Ich frage nicht jedes Mal nach.\n\nEine Aufnahme dauert höchstens 15 Sekunden und wird danach gelöscht. Der Text kommt nur in deine Nachricht."), Lang.t("Allow", "Erlauben"), () -> put(WHISPER, true));
        }));
        s.open(h.window().setTitle(Lang.t("How I listen", "Wie ich zuhöre")).setNegativeButton(back(), null));
    }
    /** @param then what the owner wanted when the question came by itself, or null */
    void phoneService(final Runnable then) {
        ask(Lang.t("Speech service of your phone?", "Sprachdienst deines Handys?"), Lang.t("Without my own ears, the speech service of your phone can turn your words into text. It usually comes from Google or Samsung and may send the sound to that company, under its own privacy terms.\n\nI keep no recording. The text goes only into your message, and you send it yourself.\n\nWith my own ears nothing leaves your phone: Settings → Plugins → Ears.",
            "Ohne meine eigenen Ohren kann der Sprachdienst deines Handys deine Worte in Text umwandeln. Er kommt meist von Google oder Samsung und kann den Ton an diese Firma senden, nach deren Datenschutzregeln.\n\nIch behalte keine Aufnahme. Der Text kommt nur in deine Nachricht, und du sendest sie selbst.\n\nMit meinen eigenen Ohren verlässt nichts dein Handy: Einstellungen → Plugins → Ohren."), Lang.t("Allow", "Erlauben"), () -> { put(PHONE, true); if (then != null) then.run(); });
    }

    // ---- updates ----

    private static final Pattern PART = Pattern.compile("(\\d{1,3})\\s*%");
    /** "Gen79" for 79.0.0. */
    static String named(String version) { String s = version == null ? "" : version.trim(); return "Gen" + (s.endsWith(".0.0") ? s.substring(0, s.length() - 4) : s.isEmpty() ? "" : " " + s); }
    private String installed() { try { return a.getPackageManager().getPackageInfo(a.getPackageName(), 0).versionName; } catch (PackageManager.NameNotFoundException e) { return ""; } }

    /** How it stands with new versions, in one line. */
    private String versions() {
        if (!RemoteUpdates.connected(a)) return Lang.t("Connect GitHub once. Then I find and load my updates.", "Verbinde einmal GitHub. Dann finde und lade ich meine Updates.");
        String ready = RemoteUpdates.waiting(a), there = RemoteUpdates.latest(a);
        return RemoteUpdates.problem(a) ? ErrorsGerman.of(RemoteUpdates.status(a)) : !ready.isEmpty() ? named(ready) + Lang.t(" is loaded and checked", " ist geladen und geprüft") : !there.isEmpty() ? named(there) + Lang.t(" is there", " ist da")
            : RemoteUpdates.newest(a) ? Lang.t("The newest version · I looked on ", "Die neueste Version · nachgesehen am ") + when(RemoteUpdates.checked(a) / 1000) : ErrorsGerman.of(RemoteUpdates.status(a));
    }
    /** What the one button of the Update Center does next. */
    private String nextStep() {
        String ready = RemoteUpdates.waiting(a), there = RemoteUpdates.latest(a); long size = RemoteUpdates.size(a);
        return !ready.isEmpty() ? Lang.t("Install ", "Installieren: ") + named(ready) : there.isEmpty() ? Lang.t("Check for updates", "Nach Updates suchen") : Lang.t("Load ", "Laden: ") + named(there) + (size > 0 ? " · " + Lang.size(size) : "");
    }

    void updates() { updates(false); }
    /** One button does it all: look, load, install. On mobile data it asks before it loads. @param look true when it shall look at once */
    void updates(boolean look) {
        final Sheet s = sheet(); final ProgressButton go = new ProgressButton(a, LOOK, "", true); final String[] shown = {""};
        final Cards.Row top = s.rows.tell(R.drawable.ic_download_simple, named(installed()), this::versions);
        s.add(top); warns(s, top, () -> RemoteUpdates.connected(a) && RemoteUpdates.problem(a));
        s.add(s.rows.when(go, () -> RemoteUpdates.connected(a))); ((LinearLayout.LayoutParams) go.getLayoutParams()).setMargins(px(12), px(12), px(12), px(4));
        final Runnable[] act = new Runnable[1];
        final Consumer<Boolean> run = new Consumer<Boolean>() {
            @Override public void accept(final Boolean load) {
                if (h.busy()) { h.tell(Lang.t("I am still working. Please try again when I am done.", "Ich arbeite noch. Versuch es bitte noch einmal, wenn ich fertig bin.")); return; }
                go.start(); go.note(load ? Lang.t("I load the update", "Ich lade das Update") : Lang.t("I look for updates", "Ich suche nach Updates"));
                h.from(s.dialog, () -> h.release(load, line -> { Matcher m = PART.matcher(line); if (m.find()) { go.note(""); go.progress(Integer.parseInt(m.group(1)) / 100f); } }, r -> {
                    shown[0] = nextStep();
                    if (r == null || r.has("failed")) {   // the row at the top already says in red what went wrong, unless it was only stopped
                        if (r != null && !r.optString("failed").equals(RemoteUpdates.status(a))) h.tell(ErrorsGerman.of(r.optString("failed"))); go.back(shown[0]); go.setOnClickListener(v -> act[0].run()); Rows.all(); return;
                    }
                    Rows.all(); if (!r.optBoolean("newer")) { go.finish(Lang.t("This is the newest version", "Das ist die neueste Version"), v -> act[0].run()); return; }
                    if (!load && !r.optBoolean("ready") && !BookService.mobile(a)) { accept(true); return; }   // on Wi-Fi it loads at once
                    go.finish(shown[0], v -> act[0].run());
                }));
            }
        };
        act[0] = () -> { if (!RemoteUpdates.waiting(a).isEmpty()) install(s); else run.accept(!RemoteUpdates.latest(a).isEmpty()); };
        s.rows.also(() -> { String next = nextStep(); if (go.running() || next.equals(shown[0])) return; shown[0] = next; go.reset(next, v -> act[0].run()); });
        s.add(s.rows.when(s.rows.tap(R.drawable.ic_scroll, Lang.t("What is new", "Was neu ist"), null, next(s, this::notes)), () -> RemoteUpdates.connected(a) && !RemoteUpdates.notes(a).isEmpty()));
        Cards.Row[] daily = {s.rows.flip(R.drawable.ic_calendar_blank, Lang.t("Look for updates every day", "Jeden Tag nach Updates suchen"), () -> Lang.t("I ask only GitHub and tell you when there is one.", "Ich frage nur GitHub und sage dir, wenn es eins gibt."), () -> RemoteUpdates.auto(a), on -> plan(on, on && RemoteUpdates.autoDownload(a))),
            s.rows.flip(R.drawable.ic_wifi_high, Lang.t("Load them on Wi-Fi", "Im WLAN laden"), () -> Lang.t("You still install them yourself.", "Installieren musst du sie weiterhin selbst."), () -> RemoteUpdates.autoDownload(a), on -> plan(true, on))};
        s.add(s.rows.when(daily[0], () -> RemoteUpdates.connected(a))); s.add(s.rows.when(daily[1], () -> RemoteUpdates.auto(a)));
        s.group(Lang.t("Other ways and access", "Andere Wege und Zugang"));
        final Cards.Row hub = s.rows.tap(R.drawable.ic_link_simple, "", () -> RemoteUpdates.connected(a) ? Lang.t("Tap to replace or remove the key", "Tippe, um den Schlüssel zu ersetzen oder zu entfernen") : Lang.t("With a key that can only read. It stays encrypted on this phone.", "Mit einem Schlüssel, der nur lesen kann. Er bleibt verschlüsselt auf diesem Handy."),
            next(s, () -> { if (RemoteUpdates.connected(a)) access("GitHub", Do.GITHUB, Do.GITHUB_OFF, x -> x.show(data()), x -> RemoteUpdates.connected(a)); else h.go(Do.GITHUB); }));
        s.rows.name(hub, () -> RemoteUpdates.connected(a) ? Lang.t("GitHub is connected", "GitHub ist verbunden") : Lang.t("Connect GitHub", "GitHub verbinden")); s.add(hub);
        s.add(s.rows.tap(R.drawable.ic_file_text, Lang.t("Install downloaded update", "Heruntergeladenes Update installieren"), () -> Lang.t("From a file on this phone", "Aus einer Datei auf diesem Handy"), () -> h.go(Do.FILE)));
        s.add(s.rows.tap(R.drawable.ic_globe_simple, Lang.t("Check builds on GitHub", "Builds auf GitHub ansehen"), null, () -> h.go(Do.BUILDS)));
        s.add(s.rows.tap(R.drawable.ic_archive, Lang.t("Export encrypted backup", "Verschlüsselte Sicherung exportieren"), () -> Lang.t("I also make a copy by myself before every update.", "Vor jedem Update mache ich auch von selbst eine Kopie."), next(s, store::copies)));
        final Cards.Row source = s.rows.tap(R.drawable.ic_code, Lang.t("Updates from source files", "Updates aus Quelldateien"), () -> BuildSubmit.pending(a) > 0 || AutomaticUpdateJob.enabled(a) ? ErrorsGerman.of(BuildSubmit.status(a)) : Lang.t("For development", "Für die Entwicklung"), next(s, this::source)); s.add(source); warns(s, source, () -> BuildSubmit.pending(a) > 0 && BuildSubmit.problem(a));
        s.open(h.window().setTitle(Lang.t("Update Center", "Update-Center")).setNegativeButton(close(), null));
        if (look && RemoteUpdates.connected(a) && RemoteUpdates.waiting(a).isEmpty()) s.page.post(() -> { if (s.dialog.isShowing() && !go.running()) run.accept(!RemoteUpdates.latest(a).isEmpty()); });
    }
    /** The way to Android's own installer starts on the main page, where its lines can be seen. */
    private void install(Sheet s) { s.dialog.dismiss(); h.go(Do.INSTALL); }
    private void notes() {
        CharSequence words = RichText.half(RemoteUpdates.notes(a), Lang.german()); LinearLayout box = column(); box.addView(reading(words.toString()));
        h.window().setTitle(Lang.t("What is new", "Was neu ist")).setView(scroll(box)).setNegativeButton(back(), null).show();
    }
    private void plan(boolean look, boolean load) {
        try { RemoteUpdates.settings(a, look, load); } catch (IOException | RuntimeException e) { h.tell(ErrorsGerman.of(String.valueOf(e.getMessage()))); return; }
        if (look && Build.VERSION.SDK_INT >= 33 && a.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) a.requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 96);
    }
    /** A key that is there can be replaced or removed. */
    private void access(String title, Do replace, Do remove, Reads reads, final java.util.function.Predicate<JSONObject> there) {
        final Sheet s = new Sheet(reads); s.lives(() -> there.test(s.now));
        s.add(s.rows.tap(R.drawable.ic_arrows_clockwise, Lang.t("Replace the key", "Schlüssel ersetzen"), null, go(s, replace))); s.add(s.rows.tap(R.drawable.ic_trash, Lang.t("Remove the key", "Schlüssel entfernen"), null, go(s, remove)));
        s.open(h.window().setTitle(title).setNegativeButton(back(), null));
    }
    /** Everything about building an update out of a source file on GitHub. */
    void source() {
        final Sheet s = sheet(); final Cards.Row state = s.rows.tell(R.drawable.ic_info, Lang.t("Last source file", "Letzte Quelldatei"), () -> ErrorsGerman.of(BuildSubmit.status(a))); s.add(state); warns(s, state, () -> BuildSubmit.problem(a));
        final Cards.Row key = s.rows.tap(R.drawable.ic_link_simple, "", () -> BuildSubmit.connected(a) ? Lang.t("Tap to replace or remove the key", "Tippe, um den Schlüssel zu ersetzen oder zu entfernen") : Lang.t("With a key that can change the source code. Only for files you trust.", "Mit einem Schlüssel, der den Quelltext ändern kann. Nur für Dateien, denen du vertraust."),
            next(s, () -> { if (BuildSubmit.connected(a)) access(Lang.t("Build access", "Build-Zugang"), Do.BUILD, Do.BUILD_OFF, x -> x.show(data()), x -> BuildSubmit.connected(a)); else h.go(Do.BUILD); }));
        s.rows.name(key, () -> BuildSubmit.connected(a) ? Lang.t("Build access is connected", "Build-Zugang ist verbunden") : Lang.t("Connect build authorization", "Build-Zugang verbinden")); s.add(key);
        s.add(s.rows.when(s.rows.tap(R.drawable.ic_file_text, Lang.t("Import a source file", "Quelldatei importieren"), () -> Lang.t("A .gupdate file. You check it before it is sent.", "Eine .gupdate-Datei. Du prüfst sie, bevor sie gesendet wird."), () -> h.go(Do.SOURCE)), () -> BuildSubmit.connected(a)));
        s.add(s.rows.when(s.rows.tap(R.drawable.ic_hourglass_medium, Lang.t("Look at the build", "Build ansehen"), () -> Lang.t("I ask GitHub how far it is.", "Ich frage GitHub, wie weit er ist."), () -> h.go(Do.PROGRESS)), () -> BuildSubmit.pending(a) > 0));
        final Cards.Row folder = s.rows.tap(R.drawable.ic_folder, Lang.t("Update folder", "Update-Ordner"), () -> ErrorsGerman.of(AutomaticUpdateJob.state(a)), next(s, this::folder)); s.add(folder); warns(s, folder, () -> AutomaticUpdateJob.problem(a));
        s.open(h.window().setTitle(Lang.t("Updates from source files", "Updates aus Quelldateien")).setNegativeButton(back(), null));
    }
    /** Files in one folder of the owner's become updates by themselves. */
    void folder() {
        final Sheet s = sheet(); final AlertDialog[] d = new AlertDialog[1]; final Cards.Row state = s.rows.tell(R.drawable.ic_info, AutomaticUpdateJob.enabled(a) ? Lang.t("The folder is in use", "Der Ordner ist in Gebrauch") : Lang.t("The folder is not in use", "Der Ordner ist nicht in Gebrauch"), () -> ErrorsGerman.of(AutomaticUpdateJob.state(a)));
        s.rows.name(state, () -> AutomaticUpdateJob.enabled(a) ? Lang.t("The folder is in use", "Der Ordner ist in Gebrauch") : Lang.t("The folder is not in use", "Der Ordner ist nicht in Gebrauch")); s.add(state); warns(s, state, () -> AutomaticUpdateJob.problem(a));
        s.add(s.rows.tap(R.drawable.ic_folder_open, Lang.t("Authorize / change update folder", "Update-Ordner erlauben oder ändern"), () -> Lang.t("Read access: ", "Lesezugriff: ") + ErrorsGerman.of(AutomaticUpdateJob.folderAccess(a)), go(s, Do.FOLDER)));
        s.add(s.rows.tap(R.drawable.ic_bell, Lang.t("Allow phone notifications", "Mitteilungen erlauben"), () -> AutomaticUpdateJob.notificationsAllowed(a) ? Lang.t("Allowed", "Erlaubt") : Lang.t("Not allowed", "Nicht erlaubt"), () -> h.go(Do.NOTICES)));
        s.add(s.rows.when(s.rows.tap(R.drawable.ic_magnifying_glass, Lang.t("Scan now", "Jetzt nachsehen"), () -> Lang.t("Last time: ", "Zuletzt: ") + ErrorsGerman.of(AutomaticUpdateJob.lastScan(a)), () -> {
            try { AutomaticUpdateJob.ensure(a); AutomaticUpdateJob.scanNow(a); h.tell(Lang.t("Android looks into the folder as soon as it can.", "Android sieht in den Ordner, sobald es kann.")); } catch (RuntimeException e) { h.tell(Lang.t("Android could not plan it. Please try again.", "Android konnte es nicht einplanen. Versuch es bitte noch einmal.")); }
        }), () -> AutomaticUpdateJob.enabled(a)));
        s.add(s.rows.tap(R.drawable.ic_list_checks, Lang.t("View update notifications", "Mitteilungen über Updates ansehen"), null, go(s, Do.HISTORY)));
        s.add(s.rows.tap(R.drawable.ic_wrench, Lang.t("Resolve stopped submission", "Abgebrochene Übergabe klären"), () -> Lang.t("I compare it with GitHub first.", "Ich vergleiche es zuerst mit GitHub."), go(s, Do.UNBLOCK)));
        s.says(Cards.LABEL, LOOK.soft, () -> Lang.t("Put only files into this folder that you trust. They change the source code of Gen.", "Leg nur Dateien in diesen Ordner, denen du vertraust. Sie ändern den Quelltext von Gen."));
        if (AutomaticUpdateJob.enabled(a)) { View end = last(d, Lang.t("Hold to stop using it", "Halten: nicht mehr benutzen"), () -> { AutomaticUpdateJob.disable(a); h.changed(); d[0].dismiss(); h.tell(Lang.t("The folder is not in use any more.", "Der Ordner ist nicht mehr in Gebrauch.")); }); LinearLayout.LayoutParams p = (LinearLayout.LayoutParams) end.getLayoutParams(); s.page.addView(end, p); p.setMargins(px(16), px(16), px(16), px(4)); }
        d[0] = s.open(h.window().setTitle(Lang.t("Update folder", "Update-Ordner")).setNegativeButton(back(), null));
    }

    // ---- how things stand ----

    /** What the owner sees after a tap on the card at the top: only facts, each in its own row. */
    void status() {
        final Sheet s = new Sheet(x -> h.beside(this::places, r -> x.show(r == null ? new JSONObject() : r)));
        s.group(Lang.t("Right now", "Gerade"));
        final Cards.Row now = s.rows.tell(R.drawable.ic_smiley, "", () -> h.says(Do.MESSAGE)); s.rows.name(now, () -> h.busy() ? Lang.t("I work on your request", "Ich arbeite an deiner Anfrage") : Lang.t("I am ready", "Ich bin bereit")); s.add(now);
        s.add(s.rows.tell(R.drawable.ic_rocket_launch, Lang.t("My own work", "Meine eigene Arbeit"), () -> h.says(Do.WORK)));
        s.add(s.rows.when(s.rows.tell(R.drawable.ic_magic_wand, Lang.t("Creations and loads", "Erstelltes und Geladenes"), SetupWindows::jobs), () -> !jobs().isEmpty()));
        s.group(Lang.t("What I work with", "Womit ich arbeite"));
        s.add(s.rows.tell(R.drawable.ic_brain, Lang.t("My answers", "Meine Antworten"), () -> h.says(Do.ENGINE) + (s.now.optString("brain").isEmpty() ? "" : " · " + s.now.optString("brain"))));
        s.add(s.rows.tell(R.drawable.ic_globe_simple, "Internet", () -> h.is(Do.WEB) ? Lang.t("On · I search and read public pages", "An · ich suche und lese öffentliche Seiten") : Lang.t("Off · I use only what is on this phone", "Aus · ich nutze nur, was auf diesem Handy ist")));
        s.add(s.rows.tell(R.drawable.ic_device_mobile, Lang.t("Learning from the screen", "Vom Bildschirm lernen"), () -> { int n = ScreenInbox.waiting(a); return GenPage.capital(h.says(Do.SCREEN)) + (n == 0 ? "" : " · " + n + (n == 1 ? Lang.t(" note waits", " Notiz wartet") : Lang.t(" notes wait", " Notizen warten"))); }));
        s.group(Lang.t("Where things are", "Wo alles liegt"));
        s.add(s.rows.tell(R.drawable.ic_hard_drives, Lang.t("Models and creations", "Modelle und Erstelltes"), () -> GenPage.capital(h.says(Do.PLACE)) + " · " + Lang.t("free on the phone: ", "frei auf dem Handy: ") + Lang.size(s.now.optLong("phone")) + (s.now.has("card") ? Lang.t(", on the card: ", ", auf der Karte: ") + Lang.size(s.now.optLong("card")) : "")));
        s.add(s.rows.tell(R.drawable.ic_archive, Lang.t("Copy of my memory", "Kopie meines Gedächtnisses"), () -> StoreWindows.brief(a, h.prefs())));
        s.add(s.rows.tell(R.drawable.ic_lock_key, Lang.t("Protection", "Schutz"), () -> h.says(Do.PROTECTION)));
        s.open(h.window().setTitle(named(installed())).setNegativeButton(close(), null));
    }
    private JSONObject places() {
        File card = StorageHome.card(a); long n = ModelStore.slot(Loads.dir(a), ModelStore.CHAT).length(); ModelCatalog.Entry e = n == 0 ? null : PluginWindows.entry(ModelStore.CHAT, n);
        JSONObject o = data("phone", a.getFilesDir().getUsableSpace(), "brain", e == null ? "" : Loads.name(e, null)); return card == null ? o : with(o, "card", card.getUsableSpace());
    }
    private static String jobs() {
        StringBuilder m = new StringBuilder(); for (StudioJobs.Job j : StudioService.JOBS.snapshot()) if (!j.finished()) m.append(m.length() == 0 ? "" : "\n").append(StudioService.label(j)).append(j.title.isEmpty() ? "" : " · " + j.title).append(" · ").append(j.state != StudioJobs.State.RUNNING ? Lang.t("waits", "wartet") : j.progress > 0 ? Math.round(j.progress * 100) + " %" : Lang.t("running", "läuft"));
        return m.toString();
    }

    // ---- learning from the screen ----

    private SharedPreferences screenPrefs() { return ScreenLearnService.prefs(a); }
    private boolean screen(String key) { return screenPrefs().getBoolean(key, false); }
    private void screen(String key, boolean on) { SharedPreferences.Editor e = screenPrefs().edit().putBoolean(key, on); if (key.equals(ScreenLearnService.ON)) e.putBoolean(ScreenLearnService.PAUSED, false); e.apply(); ScreenLearnService.refresh(a); h.card(); Rows.all(); }
    void screen() {
        final Sheet s = new Sheet(x -> h.ask("screen_summary", data(), x::show)); final AlertDialog[] d = new AlertDialog[1]; final Rows.Is on = () -> screen(ScreenLearnService.ON);
        s.says(Cards.READ, LOOK.text, () -> Lang.t("While you use other apps, I read the text on the screen and keep it as encrypted notes on this phone. So I can find it again later.", "Während du andere Apps benutzt, lese ich den Text auf dem Bildschirm und behalte ihn als verschlüsselte Notizen auf diesem Handy. So finde ich ihn später wieder."));
        s.add(s.rows.flip(R.drawable.ic_device_mobile, Lang.t("Learn from my screen", "Von meinem Bildschirm lernen"), () -> { int n = s.now.optInt("notes"); return GenPage.capital(h.says(Do.SCREEN)) + (n == 0 ? "" : " · " + n + (n == 1 ? Lang.t(" note", " Notiz") : Lang.t(" notes", " Notizen"))); }, on, want -> { screen(ScreenLearnService.ON, want); if (want && !ScreenLearnService.connected()) h.from(s.dialog, () -> h.go(Do.SCREEN_HELP)); }));
        s.add(s.rows.when(s.rows.tap(R.drawable.ic_hand_pointing, Lang.t("Give Android's permission", "Androids Erlaubnis geben"), () -> Lang.t("Without it I see nothing.", "Ohne sie sehe ich nichts."), go(s, Do.SCREEN_HELP)), () -> on.is() && !ScreenLearnService.connected()));
        s.add(s.rows.when(s.rows.flip(R.drawable.ic_pause_on, Lang.t("Take a break", "Pause machen"), () -> Lang.t("I look away until you turn this off.", "Ich sehe weg, bis du das ausschaltest."), () -> screen(ScreenLearnService.PAUSED), want -> screen(ScreenLearnService.PAUSED, want)), () -> on.is() && ScreenLearnService.connected()));
        s.add(s.rows.when(s.rows.flip(R.drawable.ic_chat_circle_text, Lang.t("Messengers, mail, SMS and photos", "Messenger, Mail, SMS und Fotos"), () -> screen(ScreenLearnService.PRIVATE_APPS) ? Lang.t("I read them too", "Ich lese sie mit") : Lang.t("I leave them out", "Ich lasse sie aus"), () -> screen(ScreenLearnService.PRIVATE_APPS), want -> {
            if (!want) { screen(ScreenLearnService.PRIVATE_APPS, false); return; }
            ask(Lang.t("Read private conversations too?", "Auch private Unterhaltungen lesen?"), Lang.t("These apps show messages of other people, and they did not agree to this. The notes stay encrypted on your phone, and I never send them.", "Diese Apps zeigen Nachrichten anderer Menschen, und sie haben dem nicht zugestimmt. Die Notizen bleiben verschlüsselt auf deinem Handy, und ich sende sie nie."), Lang.t("Allow", "Erlauben"), () -> screen(ScreenLearnService.PRIVATE_APPS, true));
        }), on));
        s.add(s.rows.when(s.rows.flip(R.drawable.ic_image, Lang.t("Pictures of the screen", "Bilder des Bildschirms"), () -> Lang.t("At most one every three minutes. It also shows what you typed.", "Höchstens eins alle drei Minuten. Es zeigt auch, was du getippt hast."), () -> screen(ScreenLearnService.PICTURES), want -> {
            if (!want) { screen(ScreenLearnService.PICTURES, false); return; } if (Build.VERSION.SDK_INT < 30) { h.tell(Lang.t("This needs Android 11 or newer.", "Dafür braucht es Android 11 oder neuer.")); return; }
            if (!Eyes.ready(a)) { h.from(s.dialog, () -> plug.eyes(Lang.t("To look at pictures I need eyes. Load them here once.", "Um Bilder anzusehen, brauche ich Augen. Lade sie hier einmal."))); return; }
            ask(Lang.t("Keep pictures of the screen too?", "Auch Bilder des Bildschirms behalten?"), Lang.t("A picture shows everything on the screen at that moment, also text you typed and pictures of other people.\n\nI take at most one every three minutes, only in apps that I may read, and never with a password field on the screen. The pictures wait encrypted on this phone until you let me look at them. Then I delete them.\n\nIf no picture comes, turn my entry in Android's accessibility settings off and on once.",
                "Ein Bild zeigt alles, was gerade auf dem Bildschirm ist, auch Text, den du getippt hast, und Bilder anderer Menschen.\n\nIch mache höchstens eins alle drei Minuten, nur in Apps, die ich lesen darf, und nie, wenn ein Passwortfeld zu sehen ist. Die Bilder warten verschlüsselt auf diesem Handy, bis du sie mich ansehen lässt. Danach lösche ich sie.\n\nWenn kein Bild kommt, schalte meinen Eintrag in Androids Bedienungshilfen einmal aus und wieder ein."), Lang.t("Turn on", "Einschalten"), () -> screen(ScreenLearnService.PICTURES, true));
        }), on));
        s.add(s.rows.when(s.rows.tap(R.drawable.ic_eye, Lang.t("Look at the waiting pictures", "Wartende Bilder ansehen"), () -> { int n = ScreenInbox.waitingPictures(a); return n == 1 ? Lang.t("One picture. I write down what I see and delete it.", "Ein Bild. Ich schreibe auf, was ich sehe, und lösche es.") : n + Lang.t(" pictures. I write down what I see and delete them.", " Bilder. Ich schreibe auf, was ich sehe, und lösche sie."); }, () -> { s.dialog.dismiss(); h.go(Do.PICTURES); }), () -> ScreenInbox.waitingPictures(a) > 0));
        s.add(s.rows.tap(R.drawable.ic_eye_slash, Lang.t("What I never read", "Was ich nie lese"), () -> Lang.t("Passwords, banks, payments and more", "Passwörter, Banken, Zahlungen und mehr"), next(s, this::never)));
        View end = last(d, Lang.t("Hold to delete everything I saw", "Halten: alles Gesehene löschen"), () -> { ScreenInbox.clear(a); h.ask("screen_forget", data("confirmed", true), r -> { h.changed(); h.card(); d[0].dismiss(); int n = r.optInt("deleted"); h.tell(n == 1 ? Lang.t("One note deleted.", "Eine Notiz gelöscht.") : n + Lang.t(" notes deleted.", " Notizen gelöscht.")); }); });
        LinearLayout.LayoutParams p = (LinearLayout.LayoutParams) end.getLayoutParams(); p.setMargins(px(16), px(16), px(16), px(4)); s.page.addView(end, p); s.rows.when(end, () -> s.now.optInt("notes") + ScreenInbox.waiting(a) + ScreenInbox.waitingPictures(a) > 0);
        d[0] = s.open(h.window().setTitle(Lang.t("Learn from my screen", "Von meinem Bildschirm lernen")).setNegativeButton(close(), null));
    }
    private void never() {
        LinearLayout box = column(); for (String line : new String[]{
            Lang.t("Password fields, and anything you type", "Passwortfelder und alles, was du tippst"), Lang.t("Screens that ask for a password, a PIN or a code", "Bildschirme, die nach Passwort, PIN oder Code fragen"),
            Lang.t("Apps for banking, payment, passwords, codes and identity cards", "Apps für Bank, Bezahlen, Passwörter, Codes und Ausweise"), Lang.t("In a browser: private tabs, and pages for signing in, banking, payment and health", "Im Browser: private Tabs und Seiten zum Anmelden, für Bank, Bezahlen und Gesundheit"),
            Lang.t("Lines that look like a code, a card number or an account number", "Zeilen, die wie ein Code, eine Karten- oder Kontonummer aussehen"), Lang.t("Anything while the phone is locked", "Alles, während das Handy gesperrt ist")}) box.addView(text("•  " + line, Cards.READ, LOOK.text));
        box.addView(text(Lang.t("I never tap or change anything there, and I send nothing. A notice shows while I read. You can pause me there.", "Ich tippe oder ändere dort nie etwas und sende nichts. Eine Mitteilung zeigt, während ich lese. Dort kannst du mich anhalten."), Cards.DETAIL, LOOK.soft), below(px(8)));
        h.window().setTitle(Lang.t("What I never read", "Was ich nie lese")).setView(scroll(box)).setNegativeButton(back(), null).show();
    }

    // ---- the phone, her body ----

    void body() {
        final Context app = a.getApplicationContext(); final Sheet s = new Sheet(x -> h.beside(() -> { Body.Report r = Body.report(app); return data("level", r.level, "text", r.text, "headline", r.headline); }, r -> x.show(r != null ? r : data("level", BodyRules.WARN, "headline", Lang.t("I could not measure the phone.", "Ich konnte das Handy nicht messen.")))));
        final Cards.Row top = s.rows.tell(R.drawable.ic_heartbeat, "", null); s.rows.name(top, () -> s.now.optString("headline")); s.add(top);
        s.rows.also(() -> { int level = s.now.optInt("level"); top.title.setTextColor(level == BodyRules.SERIOUS ? FaceView.signal(LOOK, FaceView.ERROR) : level == BodyRules.WARN ? FaceView.signal(LOOK, FaceView.WARNING) : LOOK.text); });
        s.add(s.rows.flip(R.drawable.ic_clock, Lang.t("Look every hour", "Jede Stunde nachsehen"), () -> Lang.t("I tell you when something is wrong.", "Ich sage dir, wenn etwas nicht stimmt."), () -> Body.watching(app), on -> { Body.watch(app, on); BodyJob.ensure(app); }));
        s.add(s.rows.tap(R.drawable.ic_battery_high, Lang.t("Battery use of your apps", "Akkuverbrauch deiner Apps"), () -> Lang.t("On Android's own page", "Auf Androids eigener Seite"), () -> page(Intent.ACTION_POWER_USAGE_SUMMARY, Lang.t("Open Settings → Battery on your phone.", "Öffne auf deinem Handy Einstellungen → Akku."))));
        s.add(s.rows.when(s.rows.tap(R.drawable.ic_app_window, Lang.t("Let me see how long apps run", "Mich sehen lassen, wie lange Apps laufen"), () -> Lang.t("Find Gen in the list and turn it on.", "Suche Gen in der Liste und schalte es ein."), () -> page(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS, Lang.t("This phone does not have this page.", "Dieses Handy hat diese Seite nicht."))), () -> !Body.usageAllowed(app)));
        final TextView report = text("", Cards.DETAIL, LOOK.text); report.setPadding(px(16), px(12), px(16), px(4)); report.setTextIsSelectable(true); final String[] shown = {""}; s.add(report);
        s.rows.also(() -> { String t = s.now.optString("text"); if (t.equals(shown[0])) return; shown[0] = t; report.setText(Icons.levels(a, RichText.marked(t) ? RichText.of(t, a.getResources().getDisplayMetrics().density) : t, 0f, LOOK)); });
        s.open(h.window().setTitle(Lang.t("Body check", "Körper-Check")).setNegativeButton(close(), null));
    }
    /** A page of Android's settings. */
    private void page(String action, String without) { try { a.startActivity(new Intent(action)); } catch (RuntimeException e) { h.tell(without); } }

    // ---- where her answers come from ----

    void mind() {
        final Sheet s = new Sheet(x -> h.ask("cloud_status", data(), x::show));
        s.group(Lang.t("Who answers", "Wer antwortet"));
        way(s, R.drawable.ic_device_mobile, Lang.t("My own model", "Mein eigenes Modell"), "local", Do.LOCAL, Lang.t("On your phone. Nothing is sent.", "Auf deinem Handy. Nichts wird gesendet."));
        way(s, R.drawable.ic_cloud, Lang.t("Online, free of charge", "Online, kostenlos"), "free", Do.FREE, Lang.t("Groq answers. Your messages go there.", "Groq antwortet. Deine Nachrichten gehen dorthin."));
        way(s, R.drawable.ic_lightning, Lang.t("Online, quick", "Online, schnell"), "fast", Do.FAST, Lang.t("A model with 20 billion values, until you leave Gen", "Ein Modell mit 20 Milliarden Werten, bis du Gen verlässt"));
        way(s, R.drawable.ic_diamond, Lang.t("Online, strong", "Online, stark"), "quality", Do.STRONG, Lang.t("A model with 120 billion values, until you leave Gen", "Ein Modell mit 120 Milliarden Werten, bis du Gen verlässt"));
        s.group(Lang.t("Settings", "Einstellungen"));
        s.add(s.rows.tap(R.drawable.ic_lock_key, Lang.t("Key for Groq", "Schlüssel für Groq"), () -> s.now.optBoolean("configured") ? Lang.t("Saved, encrypted on this phone", "Gespeichert, verschlüsselt auf diesem Handy") : Lang.t("None. You get one for free at console.groq.com.", "Keiner. Du bekommst kostenlos einen auf console.groq.com."), next(s, () -> { if (s.now.optBoolean("configured")) access(Lang.t("Key for Groq", "Schlüssel für Groq"), Do.KEY, Do.KEY_OFF, x -> h.ask("cloud_status", data(), x::show), x -> x.optBoolean("configured")); else h.go(Do.KEY); })));
        s.add(s.rows.when(s.rows.tap(R.drawable.ic_share_network, Lang.t("What goes online", "Was online geht"), () -> ("smart".equals(h.route()) ? Lang.t("Only hard questions", "Nur schwere Fragen") : Lang.t("All questions", "Alle Fragen")) + " · " + ("chat".equals(h.context()) ? Lang.t("with the last messages", "mit den letzten Nachrichten") : Lang.t("without this chat", "ohne diesen Chat")), next(s, this::routing)), () -> s.now.optBoolean("configured")));
        s.add(s.rows.tap(R.drawable.ic_gauge, Lang.t("Length and speed of my own answers", "Länge und Tempo meiner eigenen Antworten"), () -> LENGTHS[length()][0], next(s, this::lengths)));
        if (h.developer()) {
            s.add(s.rows.when(s.rows.tap(R.drawable.ic_list_checks, Lang.t("Check provider model access", "Zugang zu den Modellen prüfen"), null, () -> h.go(Do.ACCESS)), () -> !"local".equals(h.mode())));
            s.add(s.rows.when(s.rows.tap(R.drawable.ic_flask, Lang.t("Test online intelligence", "Online-Intelligenz testen"), () -> Lang.t("One fixed calculation", "Eine feste Rechnung"), () -> h.go(Do.PROBE)), () -> !"local".equals(h.mode())));
            s.says(Cards.LABEL, LOOK.soft, () -> { JSONObject l = s.now.optJSONObject("last"); if (l == null) return ""; StringBuilder m = new StringBuilder(); for (java.util.Iterator<String> it = l.keys(); it.hasNext(); ) { String k = it.next(); m.append(m.length() == 0 ? "" : "\n").append(k).append(": ").append(l.optString(k)); } return m; });
        }
        s.says(Cards.LABEL, LOOK.soft, () -> Lang.t("Notes, files and what I found in my research never go online by themselves.", "Notizen, Dateien und was ich bei Recherchen fand gehen nie von selbst online."));
        s.open(h.window().setTitle(Lang.t("Thinking and online help", "Denken und Online-Hilfe")).setNegativeButton(close(), null));
    }
    /** One of the ways an answer can come. The one in use wears the accent colour. */
    private void way(Sheet s, int icon, String title, final String mode, final Do go, final String more) {
        final Cards.Row r = s.rows.tap(icon, title, () -> (mode.equals(h.mode()) ? Lang.t("In use · ", "Im Einsatz · ") : "") + more, () -> { if (!mode.equals(h.mode())) h.from(s.dialog, () -> { if (go != Do.LOCAL && !s.now.optBoolean("configured")) h.go(Do.KEY); else h.go(go); }); });
        s.rows.also(() -> { boolean now = mode.equals(h.mode()); r.title.setTextColor(now ? LOOK.accent : LOOK.text); if (r.sign != null) r.sign.setColorFilter(now ? LOOK.accent : LOOK.soft); }); s.add(r);
    }
    private void routing() {
        final Sheet s = sheet();
        s.add(s.rows.pick(R.drawable.ic_share_network, Lang.t("Questions", "Fragen"), () -> "smart".equals(h.route()) ? Lang.t("My own model answers first. Online: thinking tasks, long or current questions, and what my model cannot do.", "Mein eigenes Modell antwortet zuerst. Online: Denkaufgaben, lange oder aktuelle Fragen und was mein Modell nicht kann.") : Lang.t("Every question for a model goes online.", "Jede Frage an ein Modell geht online."), new String[]{Lang.t("All", "Alle"), Lang.t("Only hard ones", "Nur schwere")}, () -> "smart".equals(h.route()) ? 1 : 0, i -> route(i == 1 ? "smart" : "online", h.context())));
        s.add(s.rows.pick(R.drawable.ic_chat_circle_text, Lang.t("Messages that go with them", "Nachrichten, die mitgehen"), () -> "chat".equals(h.context()) ? Lang.t("Up to 8 of the last questions and answers of this chat", "Bis zu 8 der letzten Fragen und Antworten dieses Chats") : Lang.t("Up to 3 questions and answers that were online already", "Bis zu 3 Fragen und Antworten, die schon online waren"), new String[]{Lang.t("Online ones", "Nur Online"), Lang.t("This chat", "Dieser Chat")}, () -> "chat".equals(h.context()) ? 1 : 0, i -> route(h.route(), i == 1 ? "chat" : "online")));
        s.says(Cards.LABEL, LOOK.soft, () -> Lang.t("This counts while \"Online, free of charge\" is in use. What I can calculate exactly I always do on your phone.", "Das gilt, während „Online, kostenlos“ im Einsatz ist. Was ich exakt berechnen kann, mache ich immer auf deinem Handy."));
        s.open(h.window().setTitle(Lang.t("What goes online", "Was online geht")).setNegativeButton(back(), null));
    }
    private void route(final String route, final String context) { h.owner(Lang.t("What goes online", "Was online geht"), password -> h.ask("routing_setting", data("route", route, "context", context, "password", password, "confirmed", true), r -> { h.routed(r.optString("route_policy", route), r.optString("cloud_context", context)); Rows.all(); })); }

    private static final String[] MODES = {"adaptive", "balanced", "compact", "detailed", "battery"};
    private final String[][] LENGTHS = {{Lang.t("As the question needs it", "Wie die Frage es braucht"), Lang.t("Short questions get quick answers.", "Kurze Fragen bekommen schnelle Antworten.")}, {Lang.t("Always the same", "Immer gleich"), Lang.t("The same room for every answer", "Gleich viel Platz für jede Antwort")}, {Lang.t("Short", "Kurz"), Lang.t("Less of the chat and shorter answers", "Weniger vom Chat und kürzere Antworten")},
        {Lang.t("Long", "Ausführlich"), Lang.t("More room when you ask for details", "Mehr Platz, wenn du nach Einzelheiten fragst")}, {Lang.t("Save battery", "Akku sparen"), Lang.t("Slower, with less of the chat", "Langsamer, mit weniger vom Chat")}};
    private int length() { String now = h.prefs().getString("generation-profile", MODES[0]); for (int i = 0; i < MODES.length; i++) if (MODES[i].equals(now)) return i; return 0; }
    void lengths() {
        final ListWindow[] w = new ListWindow[1]; w[0] = ListWindow.open(a, h.window().setNegativeButton(back(), null), Lang.t("Length and speed", "Länge und Tempo"), "", (item, row) -> { h.prefs().edit().putString("generation-profile", MODES[(Integer) item.about]).apply(); w[0].again(); Rows.all(); }, window -> {
            List<ListWindow.Item> all = new ArrayList<>(); for (int i = 0; i < MODES.length; i++) all.add(new ListWindow.Item(new int[]{R.drawable.ic_sparkle, R.drawable.ic_list, R.drawable.ic_lightning, R.drawable.ic_scroll, R.drawable.ic_battery_charging}[i], LENGTHS[i][0], LENGTHS[i][1], i == length(), i)); window.show(all);
        });
    }

    // ---- rare cases ----

    void advanced() {
        final Sheet s = sheet();
        s.add(s.rows.tap(R.drawable.ic_flask, Lang.t("Self-test", "Selbsttest"), () -> h.busy() ? Lang.t("I check myself …", "Ich prüfe mich …") : Lang.t("I check my own functions on this phone", "Ich prüfe meine eigenen Funktionen auf diesem Handy"), () -> { h.go(Do.SELF_TEST); Rows.all(); }));
        s.add(s.rows.tap(R.drawable.ic_bug, Lang.t("Error log", "Fehlerprotokoll"), () -> Lang.t("What went wrong", "Was schiefging"), next(s, this::log)));
        s.add(s.rows.tap(R.drawable.ic_stethoscope, Lang.t("System diagnostics", "Systemdiagnose"), () -> Lang.t("Working memory, storage and the state of my model", "Arbeitsspeicher, Ablage und Zustand meines Modells"), () -> { h.go(Do.DIAGNOSTICS); Rows.all(); }));
        s.add(s.rows.tap(R.drawable.ic_terminal_window, Lang.t("Developer", "Entwickler"), () -> h.developer() ? Lang.t("Developer mode is on", "Entwicklermodus ist an") : Lang.t("Services, tools and tests for development", "Dienste, Werkzeuge und Tests für die Entwicklung"), next(s, this::developer)));
        s.open(h.window().setTitle(Lang.t("Advanced", "Erweitert")).setNegativeButton(close(), null));
    }
    void developer() {
        final Sheet s = sheet();
        s.add(s.rows.flip(R.drawable.ic_code, Lang.t("Developer mode", "Entwicklermodus"), () -> h.developer() ? Lang.t("On · more entries, and typed development commands work", "An · mehr Einträge, und getippte Entwicklungsbefehle gehen") : Lang.t("Off · menus stay simple", "Aus · Menüs bleiben einfach"), h::developer, on -> put("developer-mode", on)));
        s.add(s.rows.tap(R.drawable.ic_cloud, Lang.t("Chat engine", "Chat-Engine"), () -> h.says(Do.ENGINE), go(s, Do.CHATS_WITH)));
        s.add(s.rows.tap(R.drawable.ic_microphone, Lang.t("Voice laboratory", "Stimmlabor"), () -> Lang.t("Reference voice (Pocket TTS), samples, engine", "Referenzstimme (Pocket TTS), Hörproben, Engine"), go(s, Do.LABORATORY)));
        s.add(s.rows.tap(R.drawable.ic_wrench, Lang.t("Voice diagnostics", "Stimm-Diagnose"), null, go(s, Do.VOICE_REPORT)));
        s.add(s.rows.tap(R.drawable.ic_link_simple, Lang.t("Connected services", "Verbundene Dienste"), () -> Lang.t("OpenAI, MCP servers, development worker", "OpenAI, MCP-Server, Entwicklungs-Worker"), go(s, Do.SERVICES)));
        s.add(s.rows.tap(R.drawable.ic_package, Lang.t("Package tools", "Paket-Werkzeuge"), () -> Lang.t("Python packages for calculations and files", "Python-Pakete für Berechnungen und Dateien"), () -> h.go(Do.TOOLS)));
        s.add(s.rows.tap(R.drawable.ic_toolbox, Lang.t("Workspace", "Arbeitsbereich"), () -> Lang.t("Workflows and documents", "Abläufe und Dokumente"), go(s, Do.WORKSPACE)));
        s.add(s.rows.tap(R.drawable.ic_scroll, Lang.t("Development charter", "Entwicklungs-Charta"), () -> Lang.t("Goals and review of proposed improvements", "Ziele und Prüfung vorgeschlagener Verbesserungen"), go(s, Do.CHARTER)));
        s.open(h.window().setTitle(Lang.t("Developer", "Entwickler")).setNegativeButton(back(), null));
    }
    void log() {
        final String log = DiagLog.read(); final boolean none = log.isEmpty(); final AlertDialog[] d = new AlertDialog[1]; LinearLayout box = column();
        TextView t = text(none ? Lang.t("The log is empty. Nothing went wrong since it was last cleared.", "Das Protokoll ist leer. Seit dem letzten Leeren ging nichts schief.") : log, none ? Cards.READ : Cards.LABEL, LOOK.text); t.setTextIsSelectable(true); box.addView(t);
        AlertDialog.Builder b = h.window().setTitle(Lang.t("Error log", "Fehlerprotokoll")).setView(scroll(box)).setNegativeButton(back(), null); if (!none) b.setPositiveButton(Lang.t("Share", "Teilen"), null).setNeutralButton(Lang.t("Clear", "Leeren"), null);
        d[0] = b.show(); if (none) return;
        stays(d[0], AlertDialog.BUTTON_POSITIVE, () -> { Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, named(installed()) + " · Android " + Build.VERSION.RELEASE + " · " + Build.MODEL + "\n\n" + log); try { a.startActivity(Intent.createChooser(i, Lang.t("Share", "Teilen"))); } catch (RuntimeException e) { h.tell(Lang.t("No app can take this text.", "Keine App kann diesen Text annehmen.")); } });
        leads(d[0], AlertDialog.BUTTON_NEUTRAL, () -> h.step().setTitle(Lang.t("Clear the error log?", "Fehlerprotokoll leeren?")).setMessage(Lang.t("The entries are gone for good.", "Die Einträge sind dann endgültig weg.")).setNegativeButton(cancel(), null).setPositiveButton(Lang.t("Clear", "Leeren"), (x, w) -> { DiagLog.clear(); d[0].dismiss(); }).show());
    }
}
