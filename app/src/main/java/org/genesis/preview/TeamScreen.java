package org.genesis.preview;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Update 78: the page "My team": who leads, who is a guest, what each of them is good at, where they did not agree, and what the owner can do with them:
 * load, test, let lead, take back, remove. Every number was counted on this phone by code; where nothing was counted there is none.
 * Nothing here happens without a tap. Loading and exchanging belong to no page, so they go on when this one is closed (see {@link Guests}).
 */
final class TeamScreen {
    private TeamScreen() {}

    /** The window that opens this page. */
    interface Host {
        /** Her head. Asked away from the main thread. */
        JSONObject head(String command, JSONObject data) throws Exception;
        /** Asks for the owner's passphrase where the app wants one. yes: runs on the main thread, only when it was right. */
        void owner(String title, Runnable yes);
        /** What she does at this moment, or why she waits. */
        String state();
        /** She may begin with her own work at once. */
        void begin();
        /** Another model leads now. */
        void changed();
    }

    static void open(Activity a, Host host) { if (gone(a)) return; QuietHands hands = new QuietHands(a); new Team(a, host, hands::can).open(); }
    private static boolean gone(Activity a) { return a == null || a.isFinishing() || a.isDestroyed(); }

    /** Files and her head are asked here, one after the other, never on the main thread. */
    private static final ExecutorService ASIDE = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "genesis-team"); t.setDaemon(true); return t; });

    // ---- what is known ----

    /** The team at one moment: what her head has counted, and which files are here. */
    private static final class State {
        JSONObject said = new JSONObject(), leader; GuestStore.Guest first; boolean card; long ram;
        /** Every guest the owner has added, also one whose file is missing or damaged; those of the list that are not here; and what her head says about each. */
        final List<GuestStore.Guest> guests = new ArrayList<>(), offers = new ArrayList<>(), finds = new ArrayList<>(); final Map<String, JSONObject> cards = new HashMap<>(); final Set<String> away = new HashSet<>();
        JSONObject card(String id) { JSONObject o = cards.get(id); return o == null ? new JSONObject() : o; }
        GuestStore.Guest guest(String id) { for (GuestStore.Guest g : guests) if (g.id.equals(id)) return g; return null; }
        JSONObject trial() { return said.optJSONObject("trial"); }
        /** Nobody here can check her answers: there is no guest, or only one that translates. */
        boolean alone() { for (GuestStore.Guest g : guests) if (!translates(card(g.id))) return false; return true; }
        boolean on() { return said.optBoolean("on"); }
        boolean testing(String id) { return id.equals(said.optString("testing")) || id.equals(said.optString("wanted")); }
    }
    private static State look(Context c, Host host, Callable<JSONObject> can) throws Exception {
        State s = new State(); s.said = host.head("team", new JSONObject().put("op", "show").put("can", can.call())); if (s.said.has("error")) throw new IOException(s.said.optString("error"));
        s.leader = s.said.optJSONObject("leader"); JSONArray all = Windows.list(s.said, "guests"); for (int i = 0; i < all.length(); i++) s.cards.put(all.optJSONObject(i).optString("id"), all.optJSONObject(i));
        s.first = Guests.leader(c); s.card = StorageHome.card(c) != null; ActivityManager.MemoryInfo m = new ActivityManager.MemoryInfo(); ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE); if (am != null) am.getMemoryInfo(m); s.ram = m.totalMem >> 20;
        for (GuestStore.Guest g : GuestStore.all(Guests.dir(c))) if (s.first == null || !s.first.id.equals(g.id)) { s.guests.add(g); if (Guests.find(c, g) == null) s.away.add(g.id); }
        for (ModelCatalog.Entry e : ModelCatalog.forSlot(ModelCatalog.ENTRIES, ModelStore.GUEST)) if (s.guest(e.id) == null && (s.first == null || !s.first.id.equals(e.id))) s.offers.add(GuestStore.of(e));
        JSONArray found = Windows.list(s.said, "finds"); for (int i = 0; i < found.length(); i++) { GuestStore.Guest g = Hub.guest(found.optJSONObject(i)); if (g != null && s.guest(g.id) == null && (s.first == null || !s.first.id.equals(g.id))) { s.finds.add(g); s.cards.put(g.id, found.optJSONObject(i)); } }
        return s;
    }

    // ---- words ----

    private static String of(int part, int all) { return part + Lang.t(" of ", " von ") + all; }
    private static String size(GuestStore.Guest g) { String s = g.sizeText(); return Lang.german() ? s.replace('.', ',') : s; }
    private static String day(long seconds) { return new java.text.SimpleDateFormat(Lang.t("d MMMM", "d. MMMM"), Lang.german() ? java.util.Locale.GERMAN : java.util.Locale.ENGLISH).format(new java.util.Date(seconds * 1000)); }
    /** A helper for translations only. It takes no exam and never leads. */
    private static boolean translates(JSONObject card) { return card.optString("job").equals("translate"); }
    /** How a guest stands, in one line. */
    private static String stands(State s, GuestStore.Guest g) {
        JSONObject x = s.card(g.id); if (g.broken) return Lang.t("Its file is damaged. Load it again.", "Die Datei ist beschädigt. Lade sie neu.");
        if (s.away.contains(g.id)) return Lang.t("Its file is not here. Is the memory card out?", "Die Datei ist nicht da. Ist die Speicherkarte draußen?");
        if (translates(x)) return Lang.t("Translates for me, between ", "Übersetzt für mich, zwischen ") + x.optInt("languages") + Lang.t(" languages", " Sprachen");
        String tasks = of(x.optInt("done"), x.optInt("all"));
        if (!x.optBoolean("over")) return g.id.equals(s.said.optString("testing")) ? Lang.t("I am testing it right now: ", "Ich teste es gerade: ") + tasks + Lang.t(" tasks", " Aufgaben") : g.id.equals(s.said.optString("wanted")) ? Lang.t("I test it next: ", "Das teste ich als Nächstes: ") + tasks + Lang.t(" tasks", " Aufgaben")
            : x.optInt("done") == 0 ? Lang.t("Not tested yet", "Noch nicht getestet") : Lang.t("In the exam: ", "In der Prüfung: ") + tasks + Lang.t(" tasks", " Aufgaben");
        switch (x.optString("word")) {
            case "leads": return Lang.t("Better than my present model. You decide whether it leads.", "Besser als mein jetziges Modell. Du entscheidest, ob es führt.");
            case "helps": return Lang.t("Proven better in something. It helps me there.", "In manchem bewiesen besser. Dort hilft es mir.");
            case "lost": return Lang.t("My present model is clearly better", "Mein jetziges Modell ist deutlich besser");
            case "same": return Lang.t("No proven difference to my present model", "Kein bewiesener Unterschied zu meinem jetzigen Modell");
            default: return Lang.t("Exam finished. Now I have to take it, too.", "Prüfung fertig. Jetzt muss ich sie auch noch machen.");
        }
    }
    private static int sign(State s, GuestStore.Guest g) {
        JSONObject x = s.card(g.id); if (g.broken || s.away.contains(g.id)) return R.drawable.ic_warning_circle; if (translates(x)) return R.drawable.ic_translate; if (!x.optBoolean("over")) return s.testing(g.id) ? R.drawable.ic_graduation_cap : R.drawable.ic_hourglass_low;
        return x.optString("word").equals("leads") ? R.drawable.ic_medal : R.drawable.ic_handshake;
    }

    /** Loads a guest, after the owner's yes. Without Wi-Fi it asks first, because it is large. */
    private static void load(Activity a, Host host, GuestStore.Guest g) {
        host.owner(Lang.t("Get ", "Hole ") + g.name(), () -> Loads.ask(a, () -> DialogStyle.builder(a), Guests.missing(a, g), mobile -> Guests.load(a, host::head, g, mobile, host::begin)));
    }

    // ---- parts ----

    /** Empties a part of a page when its content is different. False: it is the same as before, so nothing jumps while the owner reads. */
    private static boolean fresh(LinearLayout part, String now) { if (now.equals(part.getTag())) return false; part.setTag(now); part.removeAllViews(); return true; }

    /** The key that loads a model or lets it lead. It becomes a bar with real numbers, with "Stop" below it, whoever started the work and from wherever the owner looks. */
    @SuppressLint("ViewConstructor")
    private static final class Get extends LinearLayout {
        private final String id, label; private final TextView fault; private final ProgressButton main; private final Button stop; private final Runnable watch = this::look;
        Get(Context c, Motion.Look k, String id, String label, Runnable go) {
            super(c); this.id = id; this.label = label; setOrientation(VERTICAL); CreateStudio.free(this);
            fault = Cards.text(c, "", Cards.DETAIL, k.dangerText); fault.setPadding(0, 0, 0, Cards.px(c, 4)); fault.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE); fault.setVisibility(GONE); addView(fault);
            main = new ProgressButton(c, k, label, true); main.setOnClickListener(v -> { Origin.from(v); go.run(); }); addView(main, new LayoutParams(-1, -2));
            stop = LangScreen.quiet(c, k, Lang.t("Stop", "Stoppen"), v -> { v.setEnabled(false); Guests.stop(); }); stop.setVisibility(GONE); addView(stop, new LayoutParams(-1, -2)); look();
        }
        @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); Guests.watch(watch, true); look(); }
        @Override protected void onDetachedFromWindow() { Guests.watch(watch, false); super.onDetachedFromWindow(); }
        private static String mb(long bytes) { return (bytes >> 20) + ""; }
        private void look() {
            Guests.Job j = Guests.job(); boolean mine = j != null && j.id.equals(id); main.setEnabled(j == null || mine);
            if (!mine) { LangScreen.show(stop, false); String why = Guests.trouble(id); fault.setText(ErrorsGerman.of(why)); LangScreen.show(fault, !why.isEmpty()); if (main.running()) main.back(label); return; }
            LangScreen.show(fault, false); if (stop.getVisibility() != VISIBLE) { stop.setEnabled(true); LangScreen.show(stop, true); }
            boolean checks = j.work == Guests.Work.CHECK; main.start(); main.progress(checks || j.waits && j.done <= 0 || j.all <= 0 || j.done <= 0 ? -1f : j.done / (float) j.all);
            main.note(j.stop.get() ? Lang.t("Stopping…", "Stoppt…") : checks ? Lang.t("Checking every byte…", "Prüfe jedes Byte…") : j.waits ? Guests.waiting(getContext()) : (j.work == Guests.Work.LEAD ? Lang.t("Exchanging: ", "Tausche: ") : "") + mb(j.done) + Lang.t(" of ", " von ") + mb(j.all) + " MB");
        }
    }

    /** A bar in a track, like the needs on her own page. Only the one who leads wears the accent colour. */
    @SuppressLint("ViewConstructor")
    static final class Meter extends View {
        private final Paint paint = Motion.paint(); private final RectF box = new RectF(); private final Motion.Look look; private final int color; private final MotionMath.Spring part = new MotionMath.Spring(0f, 9f, 1f, 0.002f); private final Motion.Loop loop = new Motion.Loop(this, s -> part.step(s));
        Meter(Context c, Motion.Look look, boolean leads) { super(c); this.look = look; color = leads ? look.accent : MotionMath.mixColor(look.surface, look.soft, 0.62f); setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO); }
        void set(float to) { float t = MotionMath.clamp(to, 0f, 1f); if (t == part.to) return; if (Motion.off(getContext())) { part.jump(t); invalidate(); } else { part.go(t); loop.start(); } }
        @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); if (part.moving()) loop.start(); }
        @Override protected void onDetachedFromWindow() { loop.stop(); super.onDetachedFromWindow(); }
        @Override protected void onDraw(Canvas c) {
            float h = getHeight(), w = getWidth(), r = h / 2f, x = part.at <= 0.004f ? 0f : Math.max(h, w * part.at); boolean right = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            paint.setColor(MotionMath.alpha(look.accent, look.light ? 0.16f : 0.2f)); box.set(0, 0, w, h); c.drawRoundRect(box, r, r, paint); if (x <= 0f) return;
            paint.setColor(color); box.set(right ? w - x : 0, 0, right ? w : x, h); c.drawRoundRect(box, r, r, paint);
        }
    }

    /** One kind of task: for every model its name, how much of it was right, and the number with the number of tasks behind it. */
    @SuppressLint("ViewConstructor")
    private static final class Score extends LinearLayout {
        private final Motion.Look k; private final List<Meter> bars = new ArrayList<>(); private final List<TextView> numbers = new ArrayList<>(); private final String title; private final List<String> names = new ArrayList<>();
        Score(Context c, Motion.Look k, String title, JSONArray rows, String first, Map<String, String> known) {
            super(c); this.k = k; this.title = title; setOrientation(VERTICAL); setPadding(0, Cards.px(c, 6), 0, Cards.px(c, 6)); setFocusable(true); addView(Cards.text(c, title, Cards.DETAIL, k.text));
            android.content.res.Configuration f = c.getResources().getConfiguration(); boolean tight = f.screenWidthDp < 340 * f.fontScale;      // large writing or a narrow window: the bar goes below, so the names stay whole
            for (int i = 0; i < rows.length(); i++) {
                String id = rows.optJSONObject(i).optString("id"), name = known.containsKey(id) ? known.get(id) : id; names.add(name); LinearLayout l = new LinearLayout(c); l.setGravity(Gravity.CENTER_VERTICAL); l.setBaselineAligned(false);
                TextView n = Cards.text(c, name, Cards.LABEL, k.soft); n.setSingleLine(true); n.setEllipsize(TextUtils.TruncateAt.END); l.addView(n, new LayoutParams(0, -2, tight ? 1f : 0.42f));
                Meter m = new Meter(c, k, id.equals(first)); LayoutParams p = tight ? new LayoutParams(-1, Cards.px(c, 6)) : new LayoutParams(0, Cards.px(c, 6), 0.58f); if (!tight) { p.setMarginStart(Cards.px(c, Cards.GAP)); l.addView(m, p); } bars.add(m);
                TextView v = Cards.text(c, "", Cards.LABEL, k.soft); v.setSingleLine(true); v.setGravity(Gravity.END); v.setMinWidth((int) Math.ceil(v.getPaint().measureText(of(120, 120)) * 1.06f)); LayoutParams e = new LayoutParams(-2, -2); e.setMarginStart(Cards.px(c, Cards.SMALL)); l.addView(v, e); numbers.add(v);
                LayoutParams all = new LayoutParams(-1, -2); all.topMargin = Cards.px(c, 4); addView(l, all); if (tight) { p.topMargin = Cards.px(c, 2); addView(m, p); }
            }
        }
        void set(JSONArray rows) {
            StringBuilder said = new StringBuilder(title).append(": ");
            for (int i = 0; i < bars.size(); i++) {
                JSONObject r = rows.optJSONObject(i); int right = r.optInt("right"), n = Math.max(1, r.optInt("n")); boolean best = r.optBoolean("best"); TextView v = numbers.get(i); String t = of(right, n);
                if (!TextUtils.equals(v.getText(), t)) v.setText(t); v.setTextColor(best ? k.text : k.soft); v.setTypeface(best ? Cards.medium() : null); bars.get(i).set(right / (float) n); said.append(i == 0 ? "" : ", ").append(names.get(i)).append(' ').append(t);
            }
            setContentDescription(said);
        }
    }

    /** What every page of the team has: it reads its state anew while it is open, and takes over only what is different. */
    private abstract static class Live extends LangScreen.Page {
        final Host host; final Callable<JSONObject> can; private boolean reading; private Guests.Job job; private final Runnable watch = this::worked, soon = this::read; private final SkeletonFrame wait; final LinearLayout page;
        Live(Activity a, CharSequence title, Host host, Callable<JSONObject> can) {
            super(a, title); this.host = host; this.can = can; LinearLayout c = body(); wait = new SkeletonFrame(a, k, SkeletonFrame.ROWS, 6); c.addView(wait, LangScreen.wide(px(Cards.GAP))); page = LangScreen.column(a); job = Guests.job(); Guests.watch(watch, true); read();
        }
        @Override void end() { Guests.watch(watch, false); }
        /** A load or an exchange has begun or ended. */
        private void worked() { Guests.Job j = Guests.job(); if (j != job) { job = j; read(); } }
        final void read() {
            ui.removeCallbacks(soon); if (closed || reading) return; reading = true; final Context c = a.getApplicationContext();
            ASIDE.execute(() -> {
                State s = null; try { s = look(c, host, can); } catch (Exception e) { DiagLog.add("team", "the page cannot be read: " + e.getClass().getSimpleName()); }
                final State now = s; ui.post(() -> { reading = false; if (closed) return; if (now != null) { show(now); if (wait.loading()) wait.show(page); } ui.postDelayed(soon, now != null && !now.said.optString("testing").isEmpty() ? 4000 : 15000); });
            });
        }
        abstract void show(State s);
        /** Asks her head for something and reads the state anew. */
        final void tell(JSONObject data, Runnable then) {
            ASIDE.execute(() -> { boolean good = false; try { good = !host.head("team", data).has("error"); } catch (Exception e) { DiagLog.add("team", data.optString("op") + " failed: " + e.getClass().getSimpleName()); } final boolean done = good; ui.post(() -> { if (closed) return; if (done && then != null) then.run(); read(); }); });
        }
        final LinearLayout box() { LinearLayout l = LangScreen.column(a); l.setBackground(Cards.shape(a, k.surface, Cards.CARD)); l.setPadding(px(Cards.SIDE), px(Cards.SMALL), px(Cards.SIDE), px(Cards.SMALL)); return l; }
        final TextView small(CharSequence t) { TextView v = Cards.text(a, t, Cards.LABEL, k.soft); v.setLineSpacing(0f, 1.1f); return v; }
        final Cards.Row tell(int icon, CharSequence title, CharSequence more) { return new Cards.Row(a, k, icon, title, more, Cards.none(a)); }
        final Cards.Row tap(int icon, CharSequence title, CharSequence more, Runnable go) { Cards.Row r = new Cards.Row(a, k, icon, title, more, null); r.setClickable(true); r.setFocusable(true); r.setOnClickListener(v -> { Origin.from(v); go.run(); }); return r; }
    }

    // ---- the page ----

    static final class Team extends Live {
        private final TextView intro, honest, looks; private final LinearLayout lead, guests, found, good, apart, more; private final Map<String, Cards.Row> rows = new LinkedHashMap<>(); private State now;

        Team(Activity a, Host host, Callable<JSONObject> can) {
            super(a, Lang.t("My team", "Mein Team"), host, can); intro = soft(""); page.addView(intro);
            lead = part(); guests = part(); found = part(); good = part(); apart = part(); more = part();
            honest = small(Lang.t("A guest reads only the text of its task: no names, no notes, nothing else of our talk. It cannot go online and cannot change anything here.", "Ein Gast liest nur den Text seiner Aufgabe: keine Namen, keine Notizen, sonst nichts aus unserem Gespräch. Er kann nicht ins Internet und hier nichts verändern."));
            honest.setPadding(px(Cards.SIDE), px(Cards.GROUP), px(Cards.SIDE), 0); page.addView(honest); looks = small(""); looks.setPadding(px(Cards.SIDE), px(Cards.SMALL), px(Cards.SIDE), 0); page.addView(looks);
        }
        private LinearLayout part() { LinearLayout l = LangScreen.column(a); page.addView(l, new LinearLayout.LayoutParams(-1, -2)); return l; }

        @Override void show(State s) {
            now = s; boolean alone = s.alone();
            intro.setText(alone ? Lang.t("So far I work alone. With a second model from another maker I can have my answers checked when I am not sure.", "Bisher arbeite ich allein. Mit einem zweiten Modell von einem anderen Hersteller kann ich meine Antworten prüfen lassen, wenn ich mir nicht sicher bin.")
                : Lang.t("I lead the models you have put on this phone. None sees the answer of another one first, all take the same exam, and only you add or remove one.", "Ich führe die Modelle, die du auf dieses Handy geholt hast. Keines sieht vorher die Antwort eines anderen, alle machen dieselbe Prüfung, und nur du holst eines dazu oder entfernst es."));
            leads(s); members(s); found(s); scores(s); disagreed(s); offers(s, s.guests.isEmpty()); LangScreen.show(honest, !s.guests.isEmpty()); looks(s);
        }

        private void leads(State s) {
            String id = s.first == null || s.leader == null ? "" : s.first.id; if (fresh(lead, "lead " + id)) {
                lead.addView(Cards.group(a, k, Lang.t("Who leads", "Wer führt")));
                lead.addView(id.isEmpty() ? tell(R.drawable.ic_warning_circle, Lang.t("No language model yet", "Noch kein Sprachmodell"), Lang.t("Get one first: Settings → Plugins → Language model.", "Hol mir zuerst eines: Einstellungen → Plugins → Sprachmodell.")) : tap(R.drawable.ic_crown_simple, s.leader.optString("label"), "", () -> new One(a, host, can, "").open()));
            }
            JSONObject t = s.trial(); if (!id.isEmpty()) ((Cards.Row) lead.getChildAt(1)).say(t != null && t.optBoolean("on") ? Lang.t("On trial until ", "Auf Probe bis ") + day(t.optLong("until")) + ". " + Lang.t("You can go back with one tap.", "Du kannst mit einem Tippen zurück.") : Lang.t("I think with it when you write to me.", "Damit denke ich, wenn du mir schreibst."));
        }

        private void members(State s) {
            StringBuilder ids = new StringBuilder(); for (GuestStore.Guest g : s.guests) ids.append(g.id).append(sign(s, g)).append(' ');
            if (fresh(guests, ids.toString())) {
                rows.clear(); if (!s.guests.isEmpty()) guests.addView(Cards.group(a, k, Lang.t("My guests", "Meine Gäste")));
                for (GuestStore.Guest g : s.guests) { Cards.Row r = tap(sign(s, g), g.name(), "", () -> new One(a, host, can, g.id).open()); rows.put(g.id, r); guests.addView(r, new LinearLayout.LayoutParams(-1, -2)); } Cards.join(guests);
            }
            for (GuestStore.Guest g : s.guests) { Cards.Row r = rows.get(g.id); if (r != null) r.say(stands(s, g)); }
        }

        /** What was counted in the exam, the same tasks for everybody. */
        private void scores(State s) {
            JSONArray kinds = Windows.list(s.said, "kinds"); StringBuilder key = new StringBuilder(); Map<String, String> names = new HashMap<>(); if (s.leader != null) names.put(s.leader.optString("id"), s.leader.optString("label")); for (JSONObject g : s.cards.values()) names.put(g.optString("id"), g.optString("label"));
            for (int i = 0; i < kinds.length(); i++) { key.append(kinds.optJSONObject(i).optString("kind")).append(':'); JSONArray r = Windows.list(kinds.optJSONObject(i), "rows"); for (int j = 0; j < r.length(); j++) key.append(r.optJSONObject(j).optString("id")).append(','); }
            if (fresh(good, key.toString()) && kinds.length() > 0) {
                good.addView(Cards.group(a, k, Lang.t("What each of us is good at", "Was wer von uns gut kann"))); LinearLayout b = box(); good.addView(b);
                for (int i = 0; i < kinds.length(); i++) { JSONObject x = kinds.optJSONObject(i); b.addView(new Score(a, k, GenPage.capital(x.optString("name")), Windows.list(x, "rows"), s.leader == null ? "" : s.leader.optString("id"), names)); }
                TextView t = small(Lang.t("Right answers in the exam: the same tasks for everybody, marked by code. A small difference can be chance.", "Richtige Antworten in der Prüfung: für alle dieselben Aufgaben, von Programmcode benotet. Ein kleiner Unterschied kann Zufall sein.")); t.setPadding(0, px(Cards.GAP), 0, 0); b.addView(t);
            }
            if (kinds.length() > 0) { LinearLayout b = (LinearLayout) good.getChildAt(1); for (int i = 0; i < kinds.length(); i++) ((Score) b.getChildAt(i)).set(Windows.list(kinds.optJSONObject(i), "rows")); }
        }

        /** The newest cases where they said different things, and the way to all of them. */
        private void disagreed(State s) {
            JSONArray log = Windows.list(s.said, "log"); List<JSONObject> some = new ArrayList<>(); StringBuilder key = new StringBuilder().append(log.length()).append(' ');
            for (int i = 0; i < log.length() && some.size() < 3; i++) if (apart(log.optJSONObject(i))) some.add(log.optJSONObject(i)); for (JSONObject x : some) key.append(x.optInt("n")).append(x.optString("right")).append(' ');
            if (!fresh(apart, key.toString()) || log.length() == 0) return;
            apart.addView(Cards.group(a, k, some.isEmpty() ? Lang.t("Second opinions", "Zweite Meinungen") : Lang.t("Where we did not agree", "Wo wir uns nicht einig waren")));
            for (JSONObject x : some) { Cards.Row r = tap(x.optString("right").isEmpty() ? R.drawable.ic_question : R.drawable.ic_check_circle, Windows.brief(x.optString("q"), 110), views(x), () -> said(x)); r.title.setMaxLines(3); r.title.setEllipsize(TextUtils.TruncateAt.END); r.detail.setMaxLines(2); r.detail.setEllipsize(TextUtils.TruncateAt.END); apart.addView(r); }
            apart.addView(tap(R.drawable.ic_list, Lang.t("All second opinions", "Alle zweiten Meinungen"), counted(log), this::all)); Cards.join(apart);
        }
        /** With an open question there is no right answer, so two views of it are no disagreement. */
        private static boolean apart(JSONObject x) { return x.optString("end").equals("differ") || x.optString("end").equals("open"); }
        private static String counted(JSONArray log) {
            int same = 0, all = 0; for (int i = 0; i < log.length(); i++) { boolean agree = log.optJSONObject(i).optString("end").equals("agree"); if (agree) same++; if (agree || apart(log.optJSONObject(i))) all++; }
            return all == 0 ? "" : of(same, all) + Lang.t(" times we said the same", " Mal waren wir uns einig");
        }
        private void said(JSONObject x) { new Said(this, x).open(); }
        private void all() {
            ListWindow.open(a, DialogStyle.builder(a), Lang.t("Second opinions", "Zweite Meinungen"), "", (i, v) -> said((JSONObject) i.about), w -> {
                List<ListWindow.Item> out = new ArrayList<>(); JSONArray log = Windows.list(now.said, "log");
                for (int i = 0; i < log.length(); i++) { JSONObject x = log.optJSONObject(i); boolean same = x.optString("end").equals("agree"); out.add(new ListWindow.Item(same ? R.drawable.ic_handshake : R.drawable.ic_question, Windows.brief(x.optString("q"), 140), views(x), false, x)); } w.show(out);
            });
        }

        /** Guests that are not here yet. Without any guest this is the one key on the page. */
        private void offers(State s, boolean alone) {
            Guests.Job j = Guests.job(); StringBuilder key = new StringBuilder(alone ? "alone " : ""); for (GuestStore.Guest g : s.offers) key.append(g.id).append(' '); key.append(s.card).append(s.first != null);
            if (!fresh(more, key.toString()) || s.offers.isEmpty() || s.first == null) return;
            if (!alone) more.addView(Cards.group(a, k, Lang.t("Another guest", "Noch ein Gast")));
            for (GuestStore.Guest g : s.offers) { LinearLayout b = box(); offer(b, s, g); more.addView(b, LangScreen.wide(px(alone && more.getChildCount() == 0 ? Cards.GROUP : more.getChildCount() < 2 && !alone ? 0 : Cards.GAP))); }
        }
        /** What she found in the model library. The owner loads it, or says no and does not see it again. */
        private void found(State s) {
            StringBuilder key = new StringBuilder(); for (GuestStore.Guest g : s.finds) key.append(g.id).append(' '); key.append(s.card).append(s.first != null); if (!fresh(found, key.toString()) || s.finds.isEmpty() || s.first == null) return;
            found.addView(Cards.group(a, k, Lang.t("What I found", "Was ich gefunden habe")));
            for (GuestStore.Guest g : s.finds) {
                LinearLayout b = box(); offer(b, s, g); b.addView(LangScreen.quiet(a, k, Lang.t("No, thanks", "Nein, danke"), v -> { v.setEnabled(false); try { tell(new JSONObject().put("op", "leave").put("id", g.id), null); } catch (JSONException ignored) {} }), new LinearLayout.LayoutParams(-1, -2));
                found.addView(b, LangScreen.wide(px(found.getChildCount() < 2 ? 0 : Cards.GAP)));
            }
        }
        /** Where and when she looks for better models. Nothing stands there while she never did. */
        private void looks(State s) {
            long t = s.said.optLong("looked"); StringBuilder b = new StringBuilder(); if (t > 0) b.append(Lang.t("Once a week I look for better open models on huggingface.co, the last time on ", "Einmal in der Woche schaue ich auf huggingface.co nach besseren offenen Modellen, zuletzt am ")).append(day(t)).append('.');
            JSONArray newer = Windows.list(s.said, "newer"); if (t > 0 && newer.length() > 0) { b.append(Lang.t(" For these the app needs an update first: ", " Für diese braucht die App erst ein Update: ")); for (int i = 0; i < newer.length(); i++) b.append(i == 0 ? "" : ", ").append(newer.optString(i)); b.append('.'); }
            if (!TextUtils.equals(looks.getText(), b)) looks.setText(b); LangScreen.show(looks, b.length() > 0);
        }
        private void offer(LinearLayout b, State s, GuestStore.Guest g) {
            ModelCatalog.Entry e = ModelCatalog.find(ModelCatalog.ENTRIES, g.id); JSONObject f = s.card(g.id); TextView name = Cards.text(a, g.name(), Cards.READ, k.text); name.setTypeface(Cards.medium()); b.addView(name);
            TextView about = soft((e == null ? Lang.t("By ", "Von ") + f.optString("maker") + Lang.t(", published on ", ", veröffentlicht am ") + f.optString("made") + ". " : Lang.t(e.noteEn, e.noteDe) + " ") + g.license + (s.card ? Lang.t(". It will lie on the memory card.", ". Es kommt auf die Speicherkarte.") : Lang.t(". It will lie on the phone.", ". Es kommt auf das Handy."))); b.addView(about, LangScreen.wide(px(2)));
            if ((e != null ? e.minRamMb : g.size > 2_000_000_000L ? 7000 : 5500) > s.ram + 600) { b.addView(soft(Lang.t("This phone has too little memory for it.", "Dieses Handy hat dafür zu wenig Arbeitsspeicher.")), LangScreen.wide(px(Cards.GAP))); return; }
            b.addView(new Get(a, k, g.id, Lang.t("Get it · ", "Laden · ") + size(g), () -> load(a, host, g)), LangScreen.wide(px(Cards.SMALL)));
        }
    }

    /** Both views in one line. */
    private static String views(JSONObject x) {
        if (x.optString("end").equals("agree")) return Lang.t("We said the same: ", "Wir sagten dasselbe: ") + x.optString("hers"); if (x.optString("end").equals("both")) return x.optString("name") + ": " + Windows.brief(x.optString("guest"), 90);
        String none = Lang.t("no clear answer", "keine klare Antwort"), mine = x.optString("hers"), other = x.optString("guest"); return Lang.t("I: ", "Ich: ") + (mine.isEmpty() ? none : mine) + " · " + x.optString("name") + ": " + (other.isEmpty() ? none : other);
    }

    // ---- one of them ----

    /** One model: what it is, its exam, and what the owner can do with it. An empty id: the one that leads. */
    private static final class One extends Live {
        private final String id; private TextView tasks; private Meter bar; private TextView waits;
        One(Activity a, Host host, Callable<JSONObject> can, String id) { super(a, " ", host, can); this.id = id; }

        @Override void show(State s) {
            GuestStore.Guest g = id.isEmpty() ? s.first : s.guest(id); if (g == null && s.first != null && s.first.id.equals(id)) g = s.first; if (g == null) { d.dismiss(); return; }      // removed, or exchanged from somewhere else
            boolean first = g == s.first; JSONObject x = first ? s.leader == null ? new JSONObject() : s.leader : s.card(g.id); title(x.has("label") ? x.optString("label") : g.name()); JSONObject t = s.trial();
            String key = first + "|" + g.broken + s.away.contains(g.id) + "|" + x.optString("word") + x.optBoolean("over") + x.optString("says") + x.optBoolean("may") + x.optBoolean("eyes") + "|" + (first ? String.valueOf(t) : "") + "|" + s.on() + s.testing(g.id) + "|" + x.optDouble("speed") + x.optLong("load_ms") + "|" + (Guests.job() != null && Guests.job().id.equals(g.id));
            if (fresh(page, key)) { tasks = waits = null; bar = null; about(s, g, x, first); if (!x.optBoolean("over") && x.has("all") && !(first && s.alone())) exam(s, g, x, first); else if (x.optBoolean("over")) result(g, x); if (first) back(s, t, true); else keys(s, g, x); Cards.join(page); }
            if (tasks != null) { tasks.setText(of(x.optInt("done"), x.optInt("all")) + Lang.t(" tasks done", " Aufgaben gemacht")); bar.set(x.optInt("done") / (float) Math.max(1, x.optInt("all"))); } if (waits != null) waits.setText(host.state());
        }

        private void about(State s, GuestStore.Guest g, JSONObject x, boolean first) {
            ModelCatalog.Entry e = ModelCatalog.find(ModelCatalog.ENTRIES, g.id); String asks = names(s.said); boolean away = !first && s.away.contains(g.id), broken = !first && g.broken;
            if (broken) page.addView(tell(R.drawable.ic_warning_circle, Lang.t("Its file is damaged", "Seine Datei ist beschädigt"), Lang.t("Not every byte of it is right any more, so I do not use it. Load it again.", "Nicht mehr jedes Byte darin stimmt, darum benutze ich es nicht. Lade sie neu.")));
            else if (away) page.addView(tell(R.drawable.ic_warning_circle, Lang.t("Its file is not here", "Seine Datei ist nicht da"), Lang.t("If the memory card is out, put it back in. If the file is gone for good, load it again.", "Ist die Speicherkarte draußen, steck sie wieder ein. Ist die Datei ganz weg, lade sie neu.")));
            if (translates(x) && !away && !broken) page.addView(tell(R.drawable.ic_translate, Lang.t("It translates for me", "Es übersetzt für mich"), Lang.t("Say \"translate … into Turkish\", or \"translate your last answer into French\". I check that nothing is missing and that the numbers are right.", "Sag „übersetze … ins Türkische“ oder „übersetze deine letzte Antwort ins Französische“. Ich prüfe dabei, ob nichts fehlt und die Zahlen stimmen.")));
            else page.addView(tell(first ? R.drawable.ic_crown_simple : R.drawable.ic_handshake, first ? Lang.t("It leads", "Es führt") : Lang.t("It is my guest", "Es ist mein Gast"), first ? Lang.t("I think with it when you write to me and when I work by myself.", "Damit denke ich, wenn du mir schreibst und wenn ich allein arbeite.")
                : away || broken ? Lang.t("I cannot ask it right now.", "Gerade kann ich es nicht fragen.") : (asks.isEmpty() ? Lang.t("I ask it when you say \"ask the others\".", "Ich frage es, wenn du „frag die anderen“ sagst.") : Lang.t("I ask it when you say \"ask the others\", and by myself when I am not sure about: ", "Ich frage es, wenn du „frag die anderen“ sagst, und von allein, wenn ich mir hierbei nicht sicher bin: ") + asks + ".")));
            boolean phone = first || s.away.contains(g.id) || Guests.onPhone(a, place(g)); String speed = x.optDouble("speed") > 0 ? Math.round(x.optDouble("speed")) + Lang.t(" pieces of words a second on this phone", " Wortstücke pro Sekunde auf diesem Handy") : "", load = x.optLong("load_ms") > 0 ? Lang.t("loaded in ", "geladen in ") + Math.max(1, Math.round(x.optLong("load_ms") / 1000f)) + " s" : "";
            if (!speed.isEmpty() || !load.isEmpty()) page.addView(tell(R.drawable.ic_timer, Lang.t("How fast it is", "Wie schnell es ist"), GenPage.capital(speed + (speed.isEmpty() || load.isEmpty() ? "" : ", ") + load)));
            page.addView(tell(phone ? R.drawable.ic_device_mobile : R.drawable.ic_sd_card, size(g) + (s.away.contains(g.id) ? "" : phone ? Lang.t(" on the phone", " auf dem Handy") : Lang.t(" on the memory card", " auf der Speicherkarte")), g.repo.isEmpty() ? Lang.t("Your own file", "Deine eigene Datei") : g.repo + " · " + g.license));
            if (e != null && !first) page.addView(tell(R.drawable.ic_info, Lang.t("What I measured before", "Was ich vorher gemessen habe"), Lang.t(e.noteEn, e.noteDe)));
        }
        private java.io.File place(GuestStore.Guest g) { java.io.File f = Guests.find(a, g); return f == null ? Guests.dir(a) : f; }
        private static String names(JSONObject said) { JSONArray l = Windows.list(said, "asks"); StringBuilder b = new StringBuilder(); for (int i = 0; i < l.length(); i++) b.append(i == 0 ? "" : ", ").append(l.optString(i)); return b.toString(); }

        /** How far the exam is. */
        private void exam(State s, GuestStore.Guest g, JSONObject x, boolean first) {
            page.addView(Cards.group(a, k, Lang.t("The exam", "Die Prüfung"))); LinearLayout b = box(); page.addView(b, new LinearLayout.LayoutParams(-1, -2)); tasks = Cards.text(a, "", Cards.READ, k.text); b.addView(tasks); bar = new Meter(a, k, true); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, px(6)); p.topMargin = px(Cards.GAP); b.addView(bar, p);
            TextView t = soft(Lang.t("Everybody in my team gets the same tasks: short questions, texts with a hidden order, and programs. Code marks them.", "Jeder in meinem Team bekommt dieselben Aufgaben: kurze Fragen, Texte mit einem versteckten Befehl und Programme. Benotet werden sie von Programmcode.")); b.addView(t, LangScreen.wide(px(Cards.SMALL)));
            if (g.broken || s.away.contains(g.id)) return;
            if (!s.on()) { b.addView(soft(Lang.t("The switch \"Work on my own\" is off, so I cannot do this. You find it on my page.", "Der Schalter „Allein arbeiten“ ist aus, darum kann ich das nicht tun. Du findest ihn auf meiner Seite.")), LangScreen.wide(px(Cards.GAP))); return; }
            boolean mine = s.testing(g.id); if (mine) { waits = Cards.text(a, "", Cards.DETAIL, k.text); b.addView(waits, LangScreen.wide(px(Cards.SMALL))); }
            else b.addView(soft(Lang.t("I do it in the background while you leave me alone, best while the phone is charging.", "Das mache ich im Hintergrund, während du mich in Ruhe lässt, am besten beim Laden.")), LangScreen.wide(px(Cards.GAP)));
            if (first) return;
            if (mine) b.addView(LangScreen.quiet(a, k, Lang.t("Not now", "Jetzt nicht"), v -> { v.setEnabled(false); want(""); }), LangScreen.wide(px(Cards.SMALL)));
            else { ProgressButton go = new ProgressButton(a, k, Lang.t("Test it now", "Jetzt testen"), true); go.setOnClickListener(v -> want(g.id)); b.addView(go, LangScreen.wide(px(Cards.SMALL))); }
        }
        private void want(String who) { try { tell(new JSONObject().put("op", "test").put("id", who).put("can", can.call()), who.isEmpty() ? null : host::begin); } catch (Exception e) { DiagLog.add("team", "test: " + e.getClass().getSimpleName()); } }

        /** What the exam said, in her words, with every number counted. */
        private void result(GuestStore.Guest g, JSONObject x) {
            page.addView(Cards.group(a, k, Lang.t("The exam", "Die Prüfung"))); LinearLayout b = box(); page.addView(b, new LinearLayout.LayoutParams(-1, -2)); JSONArray q = Windows.list(x, "short"), p = Windows.list(x, "programs");
            b.addView(Cards.text(a, of(q.optInt(0), q.optInt(1)) + Lang.t(" short questions and ", " kurze Fragen und ") + of(p.optInt(0), p.optInt(1)) + Lang.t(" programs right", " Programme richtig"), Cards.READ, k.text));
            if (!x.optString("says").isEmpty()) { TextView t = soft(x.optString("says")); b.addView(t, LangScreen.wide(px(Cards.GAP))); }
            JSONObject e = x.optJSONObject("blind"); if (e != null) b.addView(soft(eyes(e)), LangScreen.wide(px(Cards.GAP)));
        }

        /** The way back to the model that led before. */
        private void back(State s, JSONObject t, boolean first) {
            GuestStore.Guest old = t == null ? null : s.guest(t.optString("from")); if (old == null || old.broken || s.away.contains(old.id)) return; LinearLayout b = box(); LinearLayout.LayoutParams p = LangScreen.wide(px(Cards.GROUP)); page.addView(b, p);
            String on = t.optBoolean("on") ? day(t.optLong("until")) + ". " : "";
            b.addView(soft(first ? (on.isEmpty() ? "" : Lang.t("It leads on trial until ", "Es führt auf Probe bis ") + on) + Lang.t("The model before it is still here. If you like that one better, it leads again.", "Das Modell davor ist noch da. Gefällt dir das besser, führt es wieder.")
                : Lang.t("This model led before. ", "Dieses Modell hat vorher geführt. ") + (on.isEmpty() ? "" : Lang.t("The new one is on trial until ", "Das neue ist auf Probe bis ") + on) + Lang.t("If you like this one better, it leads again.", "Gefällt dir dieses hier besser, führt es wieder.")));
            b.addView(new Get(a, k, old.id, old.name() + Lang.t(" leads again", " führt wieder"), () -> lead(old)), LangScreen.wide(px(Cards.SMALL)));
        }
        private void lead(GuestStore.Guest g) { host.owner(Lang.t("Exchange the leader", "Das führende Modell tauschen"), () -> Guests.lead(a, host::head, g, host::changed)); }

        private void keys(State s, GuestStore.Guest g, JSONObject x) {
            JSONObject t = s.trial();
            if (g.broken || s.away.contains(g.id)) page.addView(new Get(a, k, g.id, Lang.t("Load it again · ", "Neu laden · ") + size(g), () -> load(a, host, g)), LangScreen.wide(px(Cards.GROUP)));
            else if (t != null && t.optString("from").equals(g.id)) back(s, t, false);
            else if (x.optBoolean("eyes") && s.first != null) {
                page.addView(soft(Lang.t("Before it may lead, read five answers of both. I do not tell you whose they are.", "Bevor es führen darf, lies fünf Antworten von beiden. Von wem sie sind, sage ich dir vorher nicht.")), LangScreen.wide(px(Cards.GROUP)));
                ProgressButton go = new ProgressButton(a, k, Lang.t("Compare five answers", "Fünf Antworten vergleichen"), true); go.setOnClickListener(v -> { Origin.from(v); new Eyes(this, g.id, s.first.id).open(); }); page.addView(go, LangScreen.wide(px(Cards.GAP)));
            } else if (x.optBoolean("may")) {
                page.addView(soft(Lang.t("When it leads, my present model stays here as the reserve. You can go back with one tap.", "Wenn es führt, bleibt mein jetziges Modell als Reserve hier. Du kannst mit einem Tippen zurück.")), LangScreen.wide(px(Cards.GROUP)));
                page.addView(new Get(a, k, g.id, Lang.t("Let it lead", "Führen lassen"), () -> lead(g)), LangScreen.wide(px(Cards.GAP)));
            }
            Guests.Job j = Guests.job(); if (j != null && j.id.equals(g.id)) return;
            HoldButton[] b = new HoldButton[1]; b[0] = new HoldButton(a, k, Lang.t("Hold to remove", "Zum Entfernen halten"), Lang.t("Removed", "Entfernt"), () -> { final Context c = a.getApplicationContext(); ASIDE.execute(() -> Guests.remove(c, g.id)); ui.postDelayed(d::dismiss, 700); }).shape(1, 23); LinearLayout.LayoutParams p = LangScreen.wide(px(Cards.GROUP)); page.addView(b[0], p);
        }
    }

    /** What the owner chose without knowing whose the answers were. */
    private static String eyes(JSONObject e) {
        return Lang.t("Without names you chose its answer ", "Ohne Namen hast du ") + e.optInt("new") + Lang.t(e.optInt("new") == 1 ? " time and the one of my present model " : " times and the one of my present model ", " Mal seine Antwort gewählt und ") + e.optInt("old") + Lang.t(e.optInt("old") == 1 ? " time" : " times", " Mal die von meinem jetzigen Modell") + (e.optInt("same") == 0 ? "." : ". " + (e.optInt("same") == 1 ? Lang.t("One pair was equally good.", "Ein Paar war gleich gut.") : e.optInt("same") + Lang.t(" pairs were equally good.", " Paare waren gleich gut.")));
    }

    // ---- without names ----

    /** A key of a choice: a tick shows what is chosen, and nothing counts before the owner goes on. */
    private static void mark(Activity a, Motion.Look k, View v, boolean on) { GradientDrawable g = Cards.shape(a, k.surface, Cards.CARD); g.setStroke(Cards.px(a, on ? 2 : 1), on ? k.accent : k.edge); v.setBackground(g); v.setSelected(on); }

    /** Five questions, one after the other, each with two answers in a random order. Whose they are comes out at the end, and only as a number. */
    private static final class Eyes extends LangScreen.Page {
        private final One from; private final String next, old; private final LinearLayout c; private JSONArray pairs = new JSONArray(); private final JSONArray picks = new JSONArray();
        Eyes(One from, String next, String old) {
            super(from.a, Lang.t("Which is better?", "Welche ist besser?")); this.from = from; this.next = next; this.old = old; c = body(); SkeletonFrame wait = new SkeletonFrame(a, k, SkeletonFrame.TEXT, 8); c.addView(wait, LangScreen.wide(px(Cards.GAP)));
            ASIDE.execute(() -> { JSONObject r = ask("pairs", null); ui.post(() -> { if (closed) return; pairs = Windows.list(r, "pairs"); if (pairs.length() == 0) d.dismiss(); else pair(0); }); });
        }
        private JSONObject ask(String op, JSONArray picked) {
            try { return from.host.head("team", new JSONObject().put("op", op).put("id", next).put("leader", old).put("picks", picked == null ? JSONObject.NULL : picked)); } catch (Exception e) { DiagLog.add("team", op + ": " + e.getClass().getSimpleName()); return new JSONObject(); }
        }
        private void pair(int i) {
            JSONObject p = pairs.optJSONObject(i); c.removeAllViews(); c.addView(soft(of(i + 1, pairs.length()))); TextView q = Cards.text(a, p.optString("q"), Cards.READ, k.text); q.setTypeface(Cards.medium()); q.setLineSpacing(0f, 1.12f); c.addView(q, LangScreen.wide(px(4)));
            final String[] chosen = {null}; final List<View> all = new ArrayList<>(); final ProgressButton on = new ProgressButton(a, k, i + 1 < pairs.length() ? Lang.t("Next", "Weiter") : Lang.t("Done", "Fertig"), true); on.setEnabled(false);
            for (String side : new String[]{"a", "b", ""}) {
                TextView v = Cards.text(a, side.isEmpty() ? Lang.t("Both are equally good", "Beide sind gleich gut") : p.optString(side), Cards.READ, k.text); v.setLineSpacing(0f, 1.12f); v.setPadding(px(Cards.SIDE), px(Cards.SMALL), px(Cards.SIDE), px(Cards.SMALL)); if (side.isEmpty()) v.setGravity(Gravity.CENTER);
                v.setFocusable(true); v.setContentDescription((side.equals("a") ? Lang.t("First answer. ", "Erste Antwort. ") : side.equals("b") ? Lang.t("Second answer. ", "Zweite Antwort. ") : "") + v.getText()); mark(a, k, v, false); all.add(v);
                v.setOnClickListener(x -> { chosen[0] = side; for (View o : all) mark(a, k, o, o == x); on.setEnabled(true); Motion.stepTick(x); }); c.addView(v, LangScreen.wide(px(Cards.SMALL)));
            }
            on.setOnClickListener(v -> { if (chosen[0] == null) return; picks.put(chosen[0]); if (i + 1 < pairs.length()) pair(i + 1); else over(); }); c.addView(on, LangScreen.wide(px(Cards.SIDE))); ((View) c.getParent()).scrollTo(0, 0);
        }
        private void over() {
            ASIDE.execute(() -> { JSONObject r = ask("picked", picks); ui.post(() -> {
                if (closed) return; JSONObject b = r.optJSONObject("blind"); from.read(); if (b == null) { d.dismiss(); return; } c.removeAllViews(); boolean may = b.optInt("old") <= b.optInt("new");
                TextView t = Cards.text(a, eyes(b) + "\n\n" + (may ? Lang.t("So it may lead, if you want.", "Es darf also führen, wenn du willst.") : Lang.t("So my present model goes on leading.", "Darum führt mein jetziges Modell weiter.")), Cards.READ, k.text); t.setLineSpacing(0f, 1.12f); c.addView(t, LangScreen.wide(px(Cards.GAP)));
                ProgressButton ok = new ProgressButton(a, k, Lang.t("Good", "Gut"), true); ok.setOnClickListener(v -> d.dismiss()); c.addView(ok, LangScreen.wide(px(Cards.GROUP)));
            }); });
        }
    }

    // ---- one opinion ----

    /** One second opinion with everything that belongs to it: both answers, what the guest got to read, and who was right. */
    private static final class Said extends LangScreen.Page {
        private final Team from; private final JSONObject x; private final LinearLayout judge;
        Said(Team from, JSONObject x) {
            super(from.a, Lang.t("Second opinion", "Zweite Meinung")); this.from = from; this.x = x; LinearLayout c = body(); String name = x.optString("name"), none = Lang.t("I got no answer twice.", "Ich kam nicht zweimal auf dieselbe Antwort.");
            TextView q = Cards.text(a, x.optString("q"), Cards.READ, k.text); q.setTypeface(Cards.medium()); q.setLineSpacing(0f, 1.12f); q.setTextIsSelectable(true); c.addView(q, LangScreen.wide(px(4))); c.addView(soft(Windows.when(x.optLong("t"))), LangScreen.wide(px(2)));
            if (!x.optString("end").equals("both")) said(c, Lang.t("I said", "Ich sagte"), x.optString("hers").isEmpty() ? none : x.optString("hers")); said(c, name + Lang.t(" said", " sagte"), x.optString("guest").isEmpty() ? Lang.t("No clear answer.", "Keine klare Antwort.") : x.optString("guest"));
            judge = LangScreen.column(a); c.addView(judge); judge();
            String sent = x.optString("sent"); if (!sent.isEmpty()) { said(c, Lang.t("This is all that ", "Mehr bekam ") + name + Lang.t(" got to read", " nicht zu lesen"), sent); }
            c.addView(new HoldButton(a, k, Lang.t("Hold to delete", "Zum Löschen halten"), Lang.t("Deleted", "Gelöscht"), () -> { try { from.tell(new JSONObject().put("op", "drop").put("n", x.optInt("n")), null); } catch (JSONException ignored) {} ui.postDelayed(d::dismiss, 700); }).shape(1, 23), LangScreen.wide(px(Cards.GROUP)));
        }
        private void said(LinearLayout c, String who, String what) { c.addView(Cards.group(a, k, who)); TextView t = Cards.text(a, what, Cards.READ, k.text); t.setLineSpacing(0f, 1.12f); t.setTextIsSelectable(true); t.setPadding(px(Cards.SIDE), px(Cards.SMALL), px(Cards.SIDE), px(Cards.SMALL)); t.setBackground(Cards.shape(a, k.surface, Cards.CARD)); c.addView(t, new LinearLayout.LayoutParams(-1, -2)); }

        /** Who was right can only come from outside: from the owner. It counts for both of them. */
        private void judge() {
            judge.removeAllViews(); if (x.optString("end").equals("both") || x.optString("end").equals("agree") && x.optString("right").isEmpty()) return; judge.addView(Cards.group(a, k, Lang.t("Who was right?", "Wer hatte recht?"))); String name = x.optString("name"), right = x.optString("right");
            String[] ids = {"hers", "guest", "both", "none"}, words = {Lang.t("I was", "Ich"), name, Lang.t("Both", "Beide"), Lang.t("Nobody", "Niemand")};
            if (!right.isEmpty()) { for (int i = 0; i < ids.length; i++) if (ids[i].equals(right)) judge.addView(tick(words[i] + ". " + Lang.t("You told me, and I counted it.", "Das hast du mir gesagt, und ich habe es mitgezählt."))); return; }
            final String[] chosen = {null}; final List<View> all = new ArrayList<>(); final ProgressButton keep = new ProgressButton(a, k, Lang.t("Count it", "Mitzählen"), true); keep.setEnabled(false); LinearLayout row = null;
            for (int i = 0; i < ids.length; i++) {
                final String id = ids[i]; if (i % 2 == 0) { row = new LinearLayout(a); judge.addView(row, LangScreen.wide(i == 0 ? 0 : px(Cards.GAP))); }
                TextView v = Cards.text(a, words[i], 15, k.text); v.setTypeface(Cards.medium()); v.setGravity(Gravity.CENTER); v.setMinHeight(px(48)); v.setPadding(px(8), px(8), px(8), px(8)); v.setFocusable(true); mark(a, k, v, false); all.add(v);
                v.setOnClickListener(w -> { chosen[0] = id; for (View o : all) mark(a, k, o, o == w); keep.setEnabled(true); Motion.stepTick(w); }); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, 1f); if (i % 2 == 1) p.setMarginStart(px(Cards.GAP)); row.addView(v, p);
            }
            keep.setOnClickListener(v -> { if (chosen[0] == null) return; keep.setEnabled(false); try { from.tell(new JSONObject().put("op", "right").put("n", x.optInt("n")).put("who", chosen[0]).put("leader", from.now == null || from.now.leader == null ? JSONObject.NULL : from.now.leader), () -> { if (closed) return; try { x.put("right", chosen[0]); } catch (JSONException ignored) {} judge(); }); } catch (JSONException ignored) {} });
            judge.addView(keep, LangScreen.wide(px(Cards.GAP)));
        }
        private View tick(String text) { return new Cards.Row(a, k, R.drawable.ic_check_circle, text, "", Cards.none(a)); }
    }
}
