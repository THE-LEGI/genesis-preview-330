package org.genesis.preview;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import org.json.JSONObject;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

/**
 * Update 78: the page "Live data": the one switch for all of it, the owner's place, questions to try, and what goes out to whom.
 */
final class LiveScreen {
    interface Ask { void ask(String question); }
    /** One question for each kind, in both languages. A test asks them all. */
    private static final Object[][] TRY = {
        {R.drawable.ic_cloud_rain, "Do I need an umbrella tomorrow?", "Brauche ich morgen einen Regenschirm?"},
        {R.drawable.ic_chart_line_up, "How much is 100 dollars in euros?", "Wie viel sind 100 Dollar in Euro?"},
        {R.drawable.ic_calendar_blank, "When is the next public holiday?", "Wann ist der nächste Feiertag?"},
        {R.drawable.ic_trophy, "When does Bayern play next?", "Wann spielt der 1. FC Köln?"},
        {R.drawable.ic_newspaper, "What are the headlines today?", "Was sind heute die Schlagzeilen?"},
        {R.drawable.ic_leaf, "What is in the food with the bar code 3017620422003?", "Was steckt im Lebensmittel mit dem Strichcode 3017620422003?"},
        {R.drawable.ic_waveform, "Was there an earthquake today?", "Gab es heute ein Erdbeben?"}};

    /** May she ask the services? The owner's switch; web access must be on as well. */
    static boolean on(Context c) { return c.getSharedPreferences("genesis_live", Context.MODE_PRIVATE).getBoolean("on", true); }
    static void set(Context c, boolean on) { c.getSharedPreferences("genesis_live", Context.MODE_PRIVATE).edit().putBoolean("on", on).apply(); if (!on) LiveData.forget(); }

    private final Activity a; private final Motion.Look k; private final LiveData.Core core; private final boolean online; private final Dialog dialog; private final FrameLayout frame; private final Rows rows;
    private final ExecutorService work = Executors.newSingleThreadExecutor(); private final Handler main = new Handler(Looper.getMainLooper());
    private String place = "", told = ""; private boolean read, closed;

    /** @param online whether the owner allows web access
     *  @param ask runs with a question the owner has tapped, after the page has closed */
    static void open(Activity a, Motion.Look look, int ground, LiveData.Core core, boolean online, Ask ask) {
        if (a == null || a.isFinishing()) return;
        final LiveScreen s = new LiveScreen(a, look, ground, core, online, ask); BookScreen.show(s.dialog, s.frame, look, ground);
        s.dialog.setOnDismissListener(d -> { s.closed = true; s.work.shutdownNow(); Viewer.track(s.dialog, false); });
        Origin.page(s.dialog); s.dialog.show(); s.read();
    }

    private LiveScreen(Activity a, Motion.Look k, int ground, LiveData.Core core, boolean online, final Ask ask) {
        this.a = a; this.k = k; this.core = core; this.online = online; dialog = new Dialog(a, android.R.style.Theme_DeviceDefault_NoActionBar); rows = new Rows(a, k, () -> !closed);
        frame = new FrameLayout(a); frame.setBackgroundColor(ground); LinearLayout all = new LinearLayout(a); all.setOrientation(LinearLayout.VERTICAL); frame.addView(all);
        LinearLayout top = new LinearLayout(a); top.setGravity(Gravity.CENTER_VERTICAL); top.setPadding(px(Cards.SIDE), px(Cards.GAP), px(4), px(Cards.GAP));
        top.addView(Cards.title(a, k, Lang.t("Live data", "Live-Daten")), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)); top.addView(BookScreen.button(a, k, R.drawable.ic_x, Lang.t("Close", "Schließen"), v -> dialog.dismiss()), BookScreen.square(a)); all.addView(top);
        LinearLayout list = new LinearLayout(a); list.setOrientation(LinearLayout.VERTICAL); list.setPadding(px(Cards.SIDE), 0, px(Cards.SIDE), px(Cards.GROUP)); ScrollView scroll = new ScrollView(a); scroll.setClipToPadding(false); scroll.addView(list);
        all.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        list.addView(rows.flip(R.drawable.ic_lightning, Lang.t("Look up exact numbers", "Genaue Zahlen nachschlagen"), () -> online ? Lang.t("She asks the service that knows it, instead of guessing", "Sie fragt den Dienst, der es weiß, statt zu raten") : Lang.t("Web access is off. Without it she cannot ask.", "Der Webzugriff ist aus. Ohne ihn kann sie nicht fragen."), () -> on(a), on -> set(a, on)));
        list.addView(rows.tap(R.drawable.ic_push_pin, Lang.t("Your place", "Dein Ort"), () -> !told.isEmpty() ? told : !read ? "…" : place.isEmpty() ? Lang.t("Not known. With it you can ask for the weather without naming a place.", "Nicht bekannt. Damit kannst du nach dem Wetter fragen, ohne einen Ort zu nennen.") : place, this::where));
        list.addView(Cards.group(a, k, Lang.t("Try it", "Probier es aus")));
        for (Object[] t : TRY) { final String q = Lang.t((String) t[1], (String) t[2]); list.addView(rows.tap((Integer) t[0], q, null, () -> { dialog.dismiss(); ask.ask(q); })); }
        list.addView(Cards.group(a, k, Lang.t("What leaves the phone", "Was das Handy verlässt")));
        list.addView(BookScreen.words(a, k, Lang.t(
            "Only the place, the team, the currency or the product from your question, and only to the service that knows it. No login, no cookies, nothing else about you; like every website the service sees your internet address. Your place is kept encrypted on this phone; for the weather it goes out as a point on the map, rounded to about a kilometre.\n\n"
                + "Weather, air and pollen: Open-Meteo\nCurrencies: Frankfurter (central banks)\nBitcoin and others: Coinbase\nHolidays: OpenHolidays\nFootball: OpenLigaDB\nNews: tagesschau, DW, BBC, heise\nFood: Open Food Facts\nEarthquakes: USGS",
            "Nur der Ort, der Verein, die Währung oder das Produkt aus deiner Frage, und nur an den Dienst, der es weiß. Keine Anmeldung, keine Cookies, sonst nichts über dich; wie jede Webseite sieht der Dienst deine Internetadresse. Dein Ort liegt verschlüsselt auf diesem Handy; für das Wetter geht er als Punkt auf der Karte hinaus, auf etwa einen Kilometer gerundet.\n\n"
                + "Wetter, Luft und Pollen: Open-Meteo\nWährungen: Frankfurter (Zentralbanken)\nBitcoin und andere: Coinbase\nFeiertage und Ferien: OpenHolidays\nFußball: OpenLigaDB\nNachrichten: tagesschau, DW, BBC, heise\nLebensmittel: Open Food Facts\nErdbeben: USGS")));
        Cards.join(list);
    }

    private int px(float dp) { return Cards.px(a, dp); }
    private void beside(Runnable slow) { if (!closed) try { work.execute(slow); } catch (RejectedExecutionException late) { /* the page is closed */ } }
    private void show(String now, String name) { main.post(() -> { if (closed) return; told = now; if (name != null) { place = name; read = true; } rows.refresh(); }); }
    private void read() { beside(() -> show("", known())); }
    private String known() { try { return core.call("live_place", new JSONObject()).optString("place"); } catch (Exception silent) { return ""; } }

    /** Names the place, or forgets it. */
    private void where() {
        final EditText field = new EditText(a); field.setSingleLine(true); field.setHint(Lang.t("Town or postcode", "Stadt oder Postleitzahl")); field.setText(place); field.setSelection(field.length()); field.setTextColor(DialogStyle.TEXT); field.setHintTextColor(DialogStyle.SOFT); field.setMinHeight(px(48));
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS); field.setImeOptions(EditorInfo.IME_ACTION_DONE | 0x1000000 /* no personal learning by the keyboard */); field.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(60)});
        FrameLayout box = new FrameLayout(a); box.setPadding(px(20), px(8), px(20), 0); box.addView(field);
        android.app.AlertDialog.Builder b = DialogStyle.builder(a).setTitle(Lang.t("Your place", "Dein Ort")).setView(box).setNegativeButton(Lang.t("Cancel", "Abbrechen"), null).setPositiveButton(Lang.t("Save", "Speichern"), (d, w) -> keep(field.getText().toString()));
        if (!place.isEmpty()) b.setNeutralButton(Lang.t("Forget it", "Vergessen"), (d, w) -> { show("…", null); beside(() -> { try { core.call("live_place", new JSONObject().put("forget", true)); } catch (Exception silent) { /* the row shows what is still there */ } show("", known()); }); });
        final android.app.AlertDialog window = b.create(); if (window.getWindow() != null) window.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE); window.show();
        field.setOnEditorActionListener((v, id, e) -> { keep(field.getText().toString()); window.dismiss(); return true; });
    }

    /** The same way as "My place is …" in the chat: the service must know the place. */
    private void keep(String typed) {
        final String name = typed.replaceAll("\\s+", " ").trim(); if (name.isEmpty() || name.equals(place)) return;
        show(Lang.t("I look it up…", "Ich schlage ihn nach…"), null);
        beside(() -> {
            String says; try { JSONObject r = LiveData.answer(core, Lang.t("My place is ", "Mein Ort ist ") + name, online, () -> closed, null); says = r == null ? "" : r.optString("answer"); } catch (Exception silent) { says = ""; }
            show(says.isEmpty() ? Lang.t("That did not work. Please try again.", "Das hat nicht geklappt. Bitte versuch es noch einmal.") : says, known());
        });
    }
}
