package org.genesis.preview;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.text.InputType;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.View;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Update 78: the memory card, and the copies of her memory. A copy is made every day, can be checked, brought back, saved somewhere else and
 * opened on another phone. Bringing one back never destroys anything: what was there before stays whole on the phone.
 */
final class StoreWindows extends Windows {
    /** Work with files. It runs on a thread of its own and may call her core. */
    interface Work { JSONObject work() throws Exception; }

    interface Host extends LifeWindows.Host {
        /** Work beside everything else; it never holds up an answer. {@code then} gets what came out, or null after the reason has been shown. */
        void beside(Work work, GenWindows.Then then);
        /** Her core, inside such work. */
        JSONObject core(String command, JSONObject data) throws Exception;
        /** Makes a copy of her memory now. Only inside such work. */
        JSONObject copy() throws Exception;
        /** Her memory becomes another one: {@code work} runs alone, then the windows close and she opens with {@code password} (empty: as before). {@code failed} runs when nothing was changed. */
        void exchange(Work work, String password, Runnable failed);
        /** Android's own window for choosing a file or a folder: {@link #SAVE}, {@link #FILE}, {@link #FOLDER}, {@link #ARCHIVE}. */
        void pick(int what);
        /** The big files go to the card, or back to the phone. How far that is, comes through {@link #begins}, {@link #moves} and {@link #over}. */
        void move(boolean toCard);
        /** There is no memory on this phone yet. */
        boolean empty();
        /** There is one, but it is locked. */
        boolean locked();
        /** She is doing something the owner asked for. */
        boolean busy();
        SharedPreferences prefs();
        boolean developer();
    }
    static final int SAVE = 97, FILE = 473, FOLDER = 470, ARCHIVE = 471;
    static final String TIME = "card-copy-time", TROUBLE = "card-copy-trouble", OWN_TROUBLE = "own-folder-trouble";

    private final Host h;
    StoreWindows(Host host) { super(host); h = host; }

    // ---- shared ----

    /** So many bytes, the way Android's own storage page says it. */
    static String size(long bytes) {
        double v = bytes / 1000.0; String unit = " KB"; if (v >= 999.5) { v /= 1000; unit = " MB"; } if (v >= 999.5) { v /= 1000; unit = " GB"; }
        if (v >= 9.95 || unit.equals(" KB")) return Math.max(bytes > 0 ? 1 : 0, Math.round(v)) + unit;
        long tenth = Math.round(v * 10); return tenth / 10 + (tenth % 10 == 0 ? "" : Lang.t(".", ",") + tenth % 10) + unit;
    }
    /** A moment the way people say it: today, 14:05. */
    static String ago(long t) {
        SimpleDateFormat day = new SimpleDateFormat("yyyyMMdd", Locale.ROOT); String then = day.format(new Date(t * 1000)), clock = new SimpleDateFormat("HH:mm", Locale.ROOT).format(new Date(t * 1000)); long now = System.currentTimeMillis();
        if (then.equals(day.format(new Date(now)))) return Lang.t("today, ", "heute, ") + clock;
        java.util.Calendar c = java.util.Calendar.getInstance(); c.setTimeInMillis(now); c.add(java.util.Calendar.DAY_OF_MONTH, -1); if (then.equals(day.format(c.getTime()))) return Lang.t("yesterday, ", "gestern, ") + clock;
        return new SimpleDateFormat(then.startsWith(day.format(new Date(now)).substring(0, 4)) ? Lang.t("d MMM, HH:mm", "d. MMM, HH:mm") : Lang.t("d MMM yyyy", "d. MMM yyyy"), Lang.german() ? Locale.GERMAN : Locale.ENGLISH).format(new Date(t * 1000));
    }
    private static String copies(int n) { return n == 1 ? Lang.t("1 copy", "1 Kopie") : n + Lang.t(" copies", " Kopien"); }
    private static void clear(File folder) { File[] all = folder.listFiles(); if (all != null) for (File f : all) if (f.isFile()) f.delete(); folder.delete(); }
    private File inside(String name) { return new File(a.getFilesDir(), "genesis-preview/" + name); }
    private static String folder(Context c) { File card = StorageHome.card(c); return card == null ? "" : new File(card, StorageHome.COPIES).getAbsolutePath(); }

    /** A field for a passphrase. The phone neither fills it in nor learns it. */
    private EditText secret(String hint) {
        EditText e = field(hint, 1); e.setSingleLine(true); e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD); e.setTypeface(Typeface.DEFAULT); if (Build.VERSION.SDK_INT >= 26) e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO); return e;
    }
    private static void covered(AlertDialog d) { if (d.getWindow() != null) d.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE); }
    private static void say(TextView t, String words, int color) { t.setTextColor(color); t.setText(words); t.setVisibility(words.isEmpty() ? View.GONE : View.VISIBLE); }

    // ---- copies of her memory ----

    /** What her core and the phone know about the copies. */
    private JSONObject state() throws Exception {
        String folder = folder(a); JSONObject r = h.core("copies", folder.isEmpty() ? data() : data("folder", folder)); if (r.has("error")) return r;
        return with(r, "folder", folder, "own", StorageArchive.name(a), "own_trouble", StorageArchive.trouble(a).isEmpty() ? h.prefs().getString(OWN_TROUBLE, "") : StorageArchive.trouble(a));
    }
    private static JSONObject copy(Sheet s, int at) { return list(s.now, "copies").optJSONObject(at); }
    private static String kind(JSONObject c) {
        return c.optBoolean("portable") ? Lang.t("opens on every phone with the passphrase", "geht auf jedem Handy mit der Passphrase auf") : c.optBoolean("here") ? Lang.t("opens only on this phone", "geht nur auf diesem Handy auf") : Lang.t("opens only on the phone where it was made", "geht nur auf dem Handy auf, auf dem sie entstand");
    }
    /** One sentence for the row that leads here: how old the newest copy is, or what went wrong. */
    static String brief(Context c, SharedPreferences p) {
        String trouble = p.getString(TROUBLE, ""); long last = p.getLong(TIME, 0); if (!trouble.isEmpty()) return Lang.t("The last copy did not work", "Die letzte Kopie ging nicht");
        return last > 0 ? Lang.t("Last copy: ", "Letzte Kopie: ") + ago(last / 1000) : StorageHome.card(c) == null ? Lang.t("Save one, so that nothing gets lost", "Sichere eine, damit nichts verloren geht") : Lang.t("There is no copy yet", "Es gibt noch keine Kopie");
    }

    void copies() {
        final Sheet s = new Sheet(x -> h.beside(this::state, r -> { if (r != null) x.show(r); })); final Rows.Is card = () -> !s.now.optString("folder").isEmpty();
        final Cards.Row head = s.rows.tell(R.drawable.ic_archive, "", () -> {
            JSONObject c = copy(s, 0); String trouble = h.prefs().getString(TROUBLE, "");
            return !trouble.isEmpty() ? ErrorsGerman.of(trouble) : c != null ? GenPage.capital(kind(c)) : card.is() ? Lang.t("Make the first one now. I keep it on the memory card.", "Mach jetzt die erste. Ich lege sie auf die Speicherkarte.") : Lang.t("There is no memory card in the phone. Save a copy somewhere else, so that nothing gets lost when the phone breaks.", "Im Handy ist keine Speicherkarte. Sichere eine Kopie woanders, damit nichts verloren geht, wenn das Handy kaputtgeht.");
        });
        s.rows.name(head, () -> { JSONObject c = copy(s, 0); return !h.prefs().getString(TROUBLE, "").isEmpty() ? Lang.t("The last copy did not work", "Die letzte Kopie ging nicht") : c == null ? Lang.t("There is no copy yet", "Es gibt noch keine Kopie") : Lang.t("Last copy: ", "Letzte Kopie: ") + ago(c.optLong("created")); }); s.add(head);

        final String now = Lang.t("Copy now", "Jetzt kopieren"); final ProgressButton make = new ProgressButton(a, LOOK, now, true); final View.OnClickListener[] act = new View.OnClickListener[1];
        act[0] = v -> { make.progress(-1f); h.beside(h::copy, r -> {
            if (r == null) make.back(now); else { make.finish(Lang.t("Copied", "Kopiert"), act[0]); make.postDelayed(() -> { if (!make.running()) make.reset(now, act[0]); }, 2600); }
            s.read(); if (r != null && r.optBoolean("needs_passphrase")) h.from(s.dialog, () -> passphrase(() -> make.performClick()));
        }); };
        make.setOnClickListener(act[0]); s.add(s.rows.when(make, card)); LinearLayout.LayoutParams p = (LinearLayout.LayoutParams) make.getLayoutParams(); p.setMargins(px(16), px(12), px(16), px(12));

        s.add(s.rows.when(s.rows.flip(R.drawable.ic_clock_counter_clockwise, Lang.t("A copy every day", "Jeden Tag eine Kopie"), () -> Lang.t("Encrypted, on the memory card", "Verschlüsselt, auf der Speicherkarte"), () -> StorageHome.daily(a), on -> StorageHome.daily(a, on)), card));
        s.add(s.rows.when(s.rows.tap(R.drawable.ic_lock_key, Lang.t("Make them open on another phone", "Auch auf einem anderen Handy öffnen"), () -> Lang.t("Type your passphrase once. Until then, new copies open only on this phone.", "Tippe einmal deine Passphrase ein. Bis dahin gehen neue Kopien nur auf diesem Handy auf."), () -> h.from(s.dialog, () -> passphrase(() -> make.performClick()))), () -> card.is() && !s.now.optBoolean("ready", true)));
        s.add(s.rows.when(s.rows.tap(R.drawable.ic_folder, Lang.t("A folder of your own", "Ein eigener Ordner"), () -> {
            String own = s.now.optString("own"), trouble = s.now.optString("own_trouble");
            return own.isEmpty() ? Lang.t("If you uninstall Gen, Android deletes my folder on the card. Yours stays.", "Deinstallierst du Gen, löscht Android meinen Ordner auf der Karte. Deiner bleibt.") : !trouble.isEmpty() ? ErrorsGerman.of(trouble) : Lang.t("“" + own + "”", "„" + own + "“") + Lang.t(" · the newest copies also lie there", " · die neuesten Kopien liegen auch dort");
        }, () -> { if (s.now.optString("own").isEmpty()) h.pick(FOLDER); else h.from(s.dialog, () -> own(s)); }), card));

        final TextView there = s.add(Cards.group(a, LOOK, Lang.t("On the memory card", "Auf der Speicherkarte"))); s.rows.when(there, () -> copy(s, 0) != null);
        for (int i = 0; i < 3; i++) {
            final int at = i; Cards.Row r = s.rows.tap(R.drawable.ic_floppy_disk, "", () -> { JSONObject c = copy(s, at); return c == null ? "" : size(c.optLong("bytes")) + " · " + kind(c); }, () -> { final JSONObject c = copy(s, at); if (c != null) h.from(s.dialog, () -> one(c, s.now.optString("folder"), false)); });
            s.rows.name(r, () -> { JSONObject c = copy(s, at); return c == null ? "" : GenPage.capital(ago(c.optLong("created"))); }); s.add(s.rows.when(r, () -> copy(s, at) != null));
        }
        s.add(s.rows.when(s.rows.tap(R.drawable.ic_list, Lang.t("All copies", "Alle Kopien"), () -> copies(list(s.now, "copies").length()), () -> h.from(s.dialog, this::fromCard)), () -> list(s.now, "copies").length() > 3));

        s.group(Lang.t("Other places", "Andere Orte"));
        s.add(s.rows.tap(R.drawable.ic_share_network, Lang.t("Save a copy somewhere else", "Kopie woanders sichern"), () -> saving ? Lang.t("I write the copy…", "Ich schreibe die Kopie…") : saved.isEmpty() ? Lang.t("In a cloud, on a USB stick or in another folder", "In eine Cloud, auf einen USB-Stick oder in einen anderen Ordner") : saved, () -> { if (saving) return; if (s.now.optBoolean("ready", true)) h.pick(SAVE); else h.from(s.dialog, () -> passphrase(() -> h.pick(SAVE))); }));
        s.add(s.rows.tap(R.drawable.ic_folder_open, Lang.t("Bring back a copy from a file", "Kopie aus einer Datei zurückholen"), () -> Lang.t("Also one from another phone", "Auch eine von einem anderen Handy"), () -> h.pick(FILE)));
        s.add(s.rows.tap(R.drawable.ic_clock_counter_clockwise, Lang.t("From before updates", "Von vor den Updates"), () -> { int n = s.now.optInt("updates"); return n == 0 ? Lang.t("None yet. I make one before every update.", "Noch keine. Ich mache vor jedem Update eine.") : copies(n) + Lang.t(" on this phone", " auf diesem Handy"); }, () -> h.from(s.dialog, this::updates)));
        s.add(s.rows.when(s.rows.tap(R.drawable.ic_arrow_counter_clockwise, Lang.t("My memory from before", "Mein Gedächtnis von vorher"), () -> Lang.t("A copy has taken its place. You can go back.", "Eine Kopie hat es ersetzt. Du kannst zurück."), () -> h.from(s.dialog, this::before)), () -> list(s.now, "replaced").length() > 0));
        if (h.developer()) developer(s);
        s.says(Cards.LABEL, LOOK.soft, () -> Lang.t("A copy holds my whole memory: chats, notes, facts, goals and settings. Pictures and other things that I made are not in it. They open only on this phone.", "Eine Kopie enthält mein ganzes Gedächtnis: Chats, Notizen, Fakten, Ziele und Einstellungen. Bilder und anderes, was ich erstellt habe, sind nicht dabei. Das geht nur auf diesem Handy auf."));
        s.open(h.window().setTitle(Lang.t("Copies of my memory", "Kopien meines Gedächtnisses")).setNegativeButton(close(), null)); open = s;
    }
    /** The window with the copies while it is open, and what has just been saved somewhere else. */
    private Sheet open; private boolean saving; private String saved = "";
    private void again() { if (open != null && open.dialog != null && open.dialog.isShowing()) open.read(); }

    /** A key for copies that open on another phone is made from the passphrase. She has to see it once. */
    void passphrase(final Runnable then) {
        final EditText pass = secret(Lang.t("Your passphrase", "Deine Passphrase")); LinearLayout box = column();
        box.addView(text(Lang.t("I put an encrypted copy of my memory on the card. At the moment it opens only on this phone. Type your passphrase once. I make a key for the copies from it, and new copies then open on another phone too.", "Ich lege eine verschlüsselte Kopie meines Gedächtnisses auf die Karte. Im Moment geht sie nur auf diesem Handy auf. Tippe einmal deine Passphrase ein. Ich mache daraus einen Schlüssel für die Kopien, und neue Kopien gehen dann auch auf einem anderen Handy auf."), Cards.READ, LOOK.text)); box.addView(pass, below(px(12)));
        final AlertDialog d = h.window().setTitle(Lang.t("Copies for another phone", "Kopien für ein anderes Handy")).setView(scroll(box)).setNegativeButton(Lang.t("Later", "Später"), null).setPositiveButton("OK", null).show(); quiet(d); covered(d); needs(d, pass, 12, "");
        saves(d, () -> h.beside(() -> h.core("check_passphrase", data("password", pass.getText().toString())), r -> { if (r == null) return; pass.setText(""); d.dismiss(); h.tell(Lang.t("Done. New copies open on every phone.", "Fertig. Neue Kopien gehen auf jedem Handy auf.")); again(); if (then != null) then.run(); }));
    }

    /** The owner's own folder on the card. */
    private void own(final Sheet s) {
        LinearLayout box = column(); String trouble = s.now.optString("own_trouble"); if (!trouble.isEmpty()) box.addView(text(ErrorsGerman.of(trouble), Cards.READ, LOOK.dangerText));
        box.addView(text(Lang.t("My three newest copies also lie in this folder. It stays when you uninstall Gen. I delete only my own older copies there.", "Meine drei neuesten Kopien liegen auch in diesem Ordner. Er bleibt, wenn du Gen deinstallierst. Ich lösche dort nur meine eigenen älteren Kopien."), Cards.READ, LOOK.text));
        h.window().setTitle(s.now.optString("own")).setView(scroll(box)).setNegativeButton(back(), null).setNeutralButton(Lang.t("Stop using it", "Nicht mehr nutzen"), (d, w) -> h.beside(() -> { StorageArchive.disconnect(a); h.prefs().edit().remove(OWN_TROUBLE).apply(); return data(); }, r -> { h.tell(Lang.t("I no longer use the folder. Its files stay.", "Ich nutze den Ordner nicht mehr. Seine Dateien bleiben.")); again(); }))
            .setPositiveButton(Lang.t("Choose another", "Anderen wählen"), (d, w) -> h.pick(FOLDER)).show();
    }
    /** The owner has chosen a folder on the card. */
    void folder(final Uri tree, final int granted) {
        h.owner(Lang.t("A folder for my copies", "Ein Ordner für meine Kopien"), password -> h.beside(() -> {
            JSONObject may = h.core("authorize_local_action", data("password", password, "confirmed", true)); if (may.has("error")) return may; StorageArchive.select(a, tree, granted); return h.copy();
        }, r -> { if (r == null) { again(); return; } String trouble = h.prefs().getString(OWN_TROUBLE, ""); h.tell(!trouble.isEmpty() ? ErrorsGerman.of(trouble) : r.optBoolean("needs_passphrase") ? Lang.t("The folder is chosen. I need your passphrase once before copies go there.", "Der Ordner ist gewählt. Bevor Kopien dorthin gehen, brauche ich einmal deine Passphrase.") : Lang.t("Done. My newest copy also lies in your folder.", "Fertig. Meine neueste Kopie liegt auch in deinem Ordner.")); again(); }));
    }

    /** The name for a copy that goes somewhere else. */
    static String fileName() { return "Gen-" + new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new Date()) + ".gvault"; }
    /** The owner has chosen where a copy goes. It is written, and read back from there. */
    void save(final Uri to) {
        saving = true; Rows.all();
        h.beside(() -> {
            File out = inside("outgoing"); clear(out);
            try {
                JSONObject r = h.core("card_snapshot", data("folder", out.getAbsolutePath())); if (r.has("error")) return r; if (r.optBoolean("needs_passphrase")) return data("error", Lang.t("I need your passphrase once for that. Then save the copy again.", "Dafür brauche ich einmal deine Passphrase. Sichere die Kopie dann noch einmal."));
                File f = new File(out, r.getJSONObject("snapshot").getString("name") + ".gvault"); StoragePolicy.Result written;
                try (InputStream in = new FileInputStream(f); OutputStream o = a.getContentResolver().openOutputStream(to, "w")) { if (o == null) throw new IOException(); written = StoragePolicy.transfer(in, o, StoragePolicy.VAULT_LIMIT, () -> false, () -> true); }
                try (InputStream in = a.getContentResolver().openInputStream(to)) { if (!written.matches(StoragePolicy.transfer(in, null, written.size, () -> false, () -> true))) throw new IOException(); }
                return data("bytes", written.size);
            } catch (IOException | RuntimeException e) { return data("error", Lang.t("The copy did not arrive whole there. Delete the file and try another place.", "Die Kopie kam dort nicht vollständig an. Lösche die Datei und nimm einen anderen Ort.")); } finally { clear(out); }
        }, r -> { saving = false; if (r != null) { saved = Lang.t("Saved and read back: ", "Gesichert und zurückgelesen: ") + size(r.optLong("bytes")); h.tell(saved); } Rows.all(); again(); });
    }

    /** The owner has picked a file. It is brought into the app only for this moment, because her core reads no foreign places. */
    void file(final Uri from) {
        h.tell(Lang.t("I look into the file…", "Ich sehe in die Datei…")); final File in = inside("incoming");
        h.beside(() -> {
            clear(in); if (!in.isDirectory() && !in.mkdirs()) throw new IOException("File unavailable.");
            try (InputStream s = a.getContentResolver().openInputStream(from)) { StoragePolicy.bring(s, new File(in, "picked.gvault"), () -> false); }
            return h.core("copies", data("folder", in.getAbsolutePath()));
        }, r -> {
            JSONObject c = list(r, "copies").optJSONObject(0); if (r == null) return;
            if (c == null) { h.beside(() -> { clear(in); return data(); }, null); h.tell(Lang.t("This file is no copy of my memory.", "Diese Datei ist keine Kopie meines Gedächtnisses.")); return; }
            one(c, in.getAbsolutePath(), true);
        });
    }
    /** All copies on the card. Also on a phone where she has no memory yet. */
    void fromCard() {
        final ListWindow[] w = new ListWindow[1]; final String folder = folder(a);
        w[0] = ListWindow.open(a, h.window().setNegativeButton(h.empty() ? close() : back(), null), Lang.t("Copies on the memory card", "Kopien auf der Speicherkarte"), Lang.t("There is no copy on the card.", "Auf der Karte liegt keine Kopie."), (item, row) -> h.from(w[0].dialog, () -> one((JSONObject) item.about, folder, false)), window -> h.beside(() -> folder.isEmpty() ? data() : h.core("copies", data("folder", folder)), r -> {
            List<ListWindow.Item> out = new ArrayList<>(); JSONArray all = list(r, "copies"); for (int i = 0; i < all.length(); i++) { JSONObject c = all.optJSONObject(i); out.add(new ListWindow.Item(R.drawable.ic_floppy_disk, GenPage.capital(ago(c.optLong("created"))), size(c.optLong("bytes")) + " · " + kind(c), false, c)); } window.show(out);
        }));
    }

    /** One copy: what it is, a test of the whole file, and bringing it back. {@code brought}: a picked file, which leaves the app when the window closes. */
    private void one(final JSONObject c, final String folder, final boolean brought) {
        final AlertDialog[] d = new AlertDialog[1]; final boolean portable = c.optBoolean("portable"), usable = portable || c.optBoolean("here"), fresh = h.empty(); final String name = c.optString("name"), by = c.optString("app"); final boolean[] works = {false};
        LinearLayout box = new LinearLayout(a) { @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); if (brought && !works[0]) h.beside(() -> { clear(new File(folder)); return data(); }, null); } };
        box.setOrientation(LinearLayout.VERTICAL); box.setPadding(px(22), px(4), px(22), px(8));
        box.addView(text(size(c.optLong("bytes")) + (by.isEmpty() ? "" : Lang.t(" · made by Gen", " · gemacht von Gen") + by.replaceAll("\\..*", "")), Cards.DETAIL, LOOK.soft));
        box.addView(text(portable ? Lang.t("It opens with the passphrase that you had when I made it.", "Sie geht mit der Passphrase auf, die du damals hattest.") : usable ? Lang.t("It opens only on this phone.", "Sie geht nur auf diesem Handy auf.") : Lang.t("It was made on another phone or in an earlier installation. Only there it can be opened.", "Sie entstand auf einem anderen Handy oder in einer früheren Installation. Nur dort geht sie auf."), Cards.READ, LOOK.text));
        final EditText pass = portable ? secret(Lang.t("Passphrase of this copy", "Passphrase dieser Kopie")) : null; if (pass != null) box.addView(pass, below(px(8)));
        final TextView found = text("", Cards.DETAIL, LOOK.soft); found.setVisibility(View.GONE); box.addView(found);
        final Runnable[] free = {null}; final Runnable bring;
        if (usable) {
            box.addView(text(fresh ? Lang.t("This copy becomes my memory on this phone.", "Diese Kopie wird mein Gedächtnis auf diesem Handy.") : Lang.t("If you bring it back, it takes the place of what I know today. That is not lost: it stays on the phone, and you can go back to it.", "Wenn du sie zurückholst, ersetzt sie, was ich heute weiß. Das geht nicht verloren: Es bleibt auf dem Handy, und du kannst dorthin zurück."), Cards.DETAIL, LOOK.soft));
            free[0] = () -> works[0] = false;
            bring = () -> {
                final String typed = pass == null ? "" : pass.getText().toString(); if (works[0]) return; if (portable && typed.trim().isEmpty()) { say(found, Lang.t("Type the passphrase of this copy first.", "Tippe zuerst die Passphrase dieser Kopie ein."), LOOK.dangerText); box.post(free[0]); return; }
                works[0] = true; say(found, Lang.t("I open and check the whole copy first…", "Ich öffne und prüfe zuerst die ganze Kopie…"), LOOK.soft); final Runnable failed = () -> { say(found, "", LOOK.soft); free[0].run(); };
                Act go = password -> h.exchange(() -> { JSONObject r = h.core("copy_restore", data("folder", folder, "name", name, "password", portable ? typed : password, "confirmed", true, "replace", !fresh)); if (brought && !r.has("error")) clear(new File(folder)); return r; }, typed, failed);
                if (portable) go.with(typed); else { h.owner(Lang.t("Bring back this copy", "Diese Kopie zurückholen"), go); box.postDelayed(() -> { if (!h.busy()) failed.run(); }, 2500); }
            };
            if (!fresh) {
                final HoldButton b = new HoldButton(a, LOOK, Lang.t("Hold to bring it back", "Zum Zurückholen halten"), Lang.t("One moment…", "Moment…"), bring::run).icon(false).tick(false).shape(0, 22); free[0] = () -> { works[0] = false; b.again(); };
                LinearLayout.LayoutParams p = below(px(16)); p.bottomMargin = px(4); box.addView(b, p);
            }
        } else bring = null;
        AlertDialog.Builder w = h.window().setTitle(Lang.t("Copy: ", "Kopie: ") + ago(c.optLong("created"))).setView(scroll(box)).setNegativeButton(brought || fresh ? cancel() : back(), null); if (usable && !fresh) w.setNeutralButton(Lang.t("Check it", "Prüfen"), null); if (usable && fresh) w.setPositiveButton(Lang.t("Bring it back", "Zurückholen"), null);
        d[0] = w.show(); quiet(d[0]); if (portable) covered(d[0]); if (usable && fresh) { if (pass != null) needs(d[0], pass, 1, ""); saves(d[0], bring); }
        stays(d[0], AlertDialog.BUTTON_NEUTRAL, () -> {
            if (works[0]) return; works[0] = true; say(found, Lang.t("I open the whole copy…", "Ich öffne die ganze Kopie…"), LOOK.soft); final String typed = pass == null ? "" : pass.getText().toString();
            h.beside(() -> h.core("copy_check", data("folder", folder, "name", name, "password", typed)), r -> {
                works[0] = false; if (r == null) { say(found, "", LOOK.soft); return; } int n = r.optInt("sealed");
                if (r.optBoolean("needs_passphrase")) say(found, Lang.t("Type the passphrase of this copy, then I can check it.", "Tippe die Passphrase dieser Kopie ein, dann kann ich sie prüfen."), LOOK.dangerText);
                else say(found, Lang.t("The copy is whole.", "Die Kopie ist vollständig.") + (n > 0 ? Lang.t(" I opened all " + String.format(Locale.ENGLISH, "%,d", n) + " sealed entries.", " Ich habe alle " + String.format(Locale.GERMAN, "%,d", n) + " versiegelten Einträge geöffnet.") : ""), LOOK.accent);
            });
        });
    }

    /** Copies that she makes by herself before an update. They open only here; also reached from the locked screen, when nothing else helps. */
    void updates() {
        final ListWindow[] w = new ListWindow[1];
        w[0] = ListWindow.open(a, h.window().setNegativeButton(Lang.t("Close", "Schließen"), null), Lang.t("From before updates", "Von vor den Updates"), Lang.t("None yet. I make a copy before every update and at the first start of a new version.", "Noch keine. Ich mache vor jedem Update und beim ersten Start einer neuen Version eine Kopie."), (item, row) -> h.from(w[0].dialog, () -> update((JSONObject) item.about)), window -> h.beside(() -> h.core("pre_update_list", data()), r -> {
            List<ListWindow.Item> out = new ArrayList<>(); JSONArray all = list(r, "snapshots");
            for (int i = 0; i < all.length(); i++) { JSONObject x = all.optJSONObject(i); out.add(new ListWindow.Item(R.drawable.ic_floppy_disk, GenPage.capital(ago(x.optLong("created"))), reason(x) + " · " + size(x.optLong("bytes")), false, x)); } window.show(out);
        }));
    }
    private static String reason(JSONObject x) {
        String to = x.optString("to_version").replaceAll("\\..*", ""), why = x.optString("reason");
        return why.equals("update") ? Lang.t("Before the update to Gen", "Vor dem Update auf Gen") + to : why.equals("migration") ? Lang.t("First start of Gen", "Erster Start von Gen") + to : Lang.t("Before another copy came back", "Bevor eine andere Kopie zurückkam");
    }
    private void update(final JSONObject x) {
        final AlertDialog[] d = new AlertDialog[1]; final boolean locked = h.locked(); LinearLayout box = column(); box.addView(text(reason(x) + " · " + size(x.optLong("bytes")), Cards.DETAIL, LOOK.soft));
        box.addView(text(Lang.t("If you bring it back, it takes the place of what I know today. That is not lost: I make a copy of it first.", "Wenn du sie zurückholst, ersetzt sie, was ich heute weiß. Das geht nicht verloren: Ich mache zuerst eine Kopie davon."), Cards.READ, LOOK.text));
        final EditText pass = locked ? secret(Lang.t("Passphrase of that time", "Passphrase von damals")) : null; if (pass != null) box.addView(pass, below(px(8)));
        final HoldButton[] b = new HoldButton[1];
        b[0] = new HoldButton(a, LOOK, Lang.t("Hold to bring it back", "Zum Zurückholen halten"), Lang.t("One moment…", "Moment…"), () -> {
            final String typed = pass == null ? "" : pass.getText().toString(); final Runnable free = () -> b[0].again(); if (pass != null && typed.trim().isEmpty()) { b[0].post(free); return; }
            Act go = password -> h.exchange(() -> h.core("pre_update_restore", data("name", x.optString("name"), "password", password, "confirmed", true)), typed, free); if (locked) go.with(typed); else { h.owner(Lang.t("Bring back this copy", "Diese Kopie zurückholen"), go); b[0].postDelayed(free, 2500); }
        }).icon(false).tick(false).shape(0, 22);
        LinearLayout.LayoutParams p = below(px(16)); p.bottomMargin = px(4); box.addView(b[0], p);
        d[0] = h.window().setTitle(Lang.t("Copy: ", "Kopie: ") + ago(x.optLong("created"))).setView(scroll(box)).setNegativeButton(back(), null).show(); quiet(d[0]); if (locked) covered(d[0]);
    }

    /** What a copy has replaced. The owner can go back to it, or delete it for good. */
    private void before() {
        final ListWindow[] w = new ListWindow[1];
        w[0] = ListWindow.open(a, h.window().setNegativeButton(back(), null), Lang.t("My memory from before", "Mein Gedächtnis von vorher"), Lang.t("There is nothing from before.", "Es gibt nichts von vorher."), (item, row) -> h.from(w[0].dialog, () -> earlier(w[0], (JSONObject) item.about)), window -> h.beside(() -> h.core("copies", data()), r -> {
            List<ListWindow.Item> out = new ArrayList<>(); JSONArray all = list(r, "replaced"); for (int i = 0; i < all.length(); i++) { JSONObject x = all.optJSONObject(i); out.add(new ListWindow.Item(R.drawable.ic_brain, Lang.t("Until ", "Bis ") + ago(x.optLong("since")), size(x.optLong("bytes")), false, x)); } window.show(out);
        }));
    }
    private void earlier(final ListWindow from, final JSONObject x) {
        final AlertDialog[] d = new AlertDialog[1]; LinearLayout box = column(); final String name = x.optString("name");
        box.addView(text(Lang.t("This is my whole memory as it was until ", "Das ist mein ganzes Gedächtnis, wie es war bis ") + ago(x.optLong("since")) + ". " + Lang.t("If you go back to it, what I know now takes its place here.", "Gehst du dorthin zurück, kommt das, was ich jetzt weiß, an seine Stelle."), Cards.READ, LOOK.text));
        final EditText pass = secret(Lang.t("Your passphrase at that time", "Deine Passphrase von damals")); box.addView(pass, below(px(8)));
        box.addView(last(d, Lang.t("Hold to delete it for good", "Zum endgültigen Löschen halten"), () -> h.owner(Lang.t("Delete my memory from before", "Gedächtnis von vorher löschen"), password -> h.beside(() -> h.core("copy_drop", data("name", name, "password", password, "confirmed", true)), r -> { if (r == null) return; d[0].dismiss(); from.again(); again(); }))));
        d[0] = h.window().setTitle(Lang.t("Until ", "Bis ") + ago(x.optLong("since"))).setView(scroll(box)).setNegativeButton(back(), null).setPositiveButton(Lang.t("Go back to it", "Dorthin zurück"), null).show(); quiet(d[0]); covered(d[0]); needs(d[0], pass, 1, "");
        saves(d[0], () -> h.exchange(() -> h.core("copy_undo", data("name", name, "confirmed", true)), pass.getText().toString(), () -> { }));
    }

    /** Only in developer mode: the folder on the card can also hold public files. */
    private void developer(final Sheet s) {
        s.group(Lang.t("For developers", "Für Entwickler"));
        s.add(s.rows.tap(R.drawable.ic_file_text, Lang.t("Put a public file into the folder", "Öffentliche Datei in den Ordner legen"), () -> Lang.t("Not encrypted, read back and checked", "Unverschlüsselt, zurückgelesen und geprüft"), () -> h.pick(ARCHIVE)));
        s.add(s.rows.tap(R.drawable.ic_list_checks, Lang.t("What lies in the folder", "Was im Ordner liegt"), null, () -> report(s, () -> StorageArchive.inventory(a, () -> false))));
        s.add(s.rows.tap(R.drawable.ic_info, Lang.t("Storage report", "Speicherbericht"), null, () -> report(s, () -> StorageArchive.report(a))));
    }
    private interface Words { String words() throws Exception; }
    private void report(final Sheet s, final Words words) { h.beside(() -> data("text", words.words()), r -> { if (r != null) h.from(s.dialog, () -> h.window().setTitle(Lang.t("Storage", "Speicher")).setView(scroll(pad(reading(r.optString("text"))))).setNegativeButton(back(), null).show()); }); }
    private View pad(View v) { LinearLayout l = column(); l.addView(v); return l; }
    void archive(final Uri from) {
        h.owner(Lang.t("Put a public file into the folder", "Öffentliche Datei in den Ordner legen"), password -> h.beside(() -> {
            JSONObject may = h.core("authorize_local_action", data("password", password, "confirmed", true)); if (may.has("error")) return may;
            try (InputStream in = a.getContentResolver().openInputStream(from)) { return data("text", StorageArchive.archive(a, in, StorageArchive.size(a, from), StorageArchive.displayName(a, from), false, () -> false)); }
        }, r -> { if (r != null) h.window().setTitle(Lang.t("Archived and checked", "Abgelegt und geprüft")).setView(scroll(pad(reading(r.optString("text"))))).setNegativeButton(close(), null).show(); }));
    }

    // ---- the memory card ----

    /** Her folders with their names for the owner. The first four move with the switch, books always lie on the card when there is one. */
    private static final String[] PLACES = {"picture-models", "genesis-media", "languages", "books", StorageHome.COPIES, "genesis-preview/native-model", "genesis-preview/data"};
    private static final int[] SIGNS = {R.drawable.ic_puzzle_piece, R.drawable.ic_magic_wand, R.drawable.ic_brackets_curly, R.drawable.ic_books, R.drawable.ic_archive, R.drawable.ic_cpu, R.drawable.ic_brain};
    private static String place(int i) {
        switch (i) {
            case 0: return Lang.t("Models for pictures, eyes and ears", "Modelle für Bilder, Augen und Ohren"); case 1: return Lang.t("What I made", "Was ich erstellt habe"); case 2: return Lang.t("Programming languages", "Programmiersprachen");
            case 3: return Lang.t("Books", "Bücher"); case 4: return Lang.t("Copies of my memory", "Kopien meines Gedächtnisses"); case 5: return Lang.t("Language models", "Sprachmodelle"); default: return Lang.t("My memory", "Mein Gedächtnis");
        }
    }
    private JSONObject places() {
        File card = StorageHome.card(a), phone = a.getFilesDir(); JSONArray on = new JSONArray(), here = new JSONArray(); long rest = 0;
        for (int i = 0; i < PLACES.length; i++) { on.put(card == null ? 0 : StorageHome.size(new File(card, PLACES[i]))); long n = StorageHome.size(new File(phone, PLACES[i])); here.put(n); if (i < StorageHome.BIG.length) rest += n; }
        return data("card", card != null, "on", on, "here", here, "rest", rest, "mine", card == null ? 0 : StorageHome.size(card), "total", card == null ? 0 : card.getTotalSpace(), "free", card == null ? 0 : card.getUsableSpace(), "phone_free", phone.getUsableSpace());
    }
    private boolean moving, target, done; private float part; private Runnable shows;
    /** The big files are on their way now, also when that began by itself. Main thread. */
    void begins(boolean toCard) { moving = true; target = toCard; part = 0f; if (shows != null) shows.run(); Rows.all(); }
    void moves(float part) { this.part = part; if (moving && shows != null) shows.run(); }
    void over(boolean done) { moving = false; this.done = done; if (shows != null) shows.run(); Rows.all(); }

    void card() {
        final Sheet s = new Sheet(x -> h.beside(this::places, r -> { if (r != null) x.show(r); })); final Rows.Is card = () -> s.now.optBoolean("card");
        final Space space = new Space(a); s.add(space); s.rows.also(() -> { space.setVisibility(card.is() ? View.VISIBLE : View.GONE); space.show(s.now.optLong("mine"), s.now.optLong("free"), s.now.optLong("total")); });
        s.says(Cards.READ, LOOK.text, () -> card.is() ? "" : Lang.t("There is no memory card in the phone. Put one in, and I keep my big files there.", "Im Handy ist keine Speicherkarte. Leg eine ein, dann lagere ich meine großen Dateien dort."));

        final ProgressButton move = new ProgressButton(a, LOOK, "", true); final boolean[] shown = {false};
        final boolean[] ended = {false};
        shows = () -> {
            if (moving) { if (ended[0]) { ended[0] = false; move.reset("", null); } shown[0] = true; move.progress(part); return; } if (!shown[0] || ended[0]) return; ended[0] = true;
            if (done) move.finish(Lang.t("Moved", "Verschoben"), null); else move.back(null); s.read(); move.postDelayed(() -> { if (moving || !ended[0]) return; ended[0] = shown[0] = false; move.reset("", null); s.rows.refresh(); }, done ? 1800 : 0);
        };
        s.add(s.rows.when(s.rows.flip(R.drawable.ic_sd_card, Lang.t("Keep my files on the card", "Meine Dateien auf der Karte lagern"), () -> Lang.t("Models, languages, pictures, videos, documents and programs", "Modelle, Sprachen, Bilder, Videos, Dokumente und Programme"), () -> moving ? target : StorageHome.wanted(a), on -> { if (!moving) h.move(on); }), card));
        s.add(move); LinearLayout.LayoutParams p = (LinearLayout.LayoutParams) move.getLayoutParams(); p.setMargins(px(16), px(12), px(16), px(4));
        s.rows.also(() -> {
            long rest = s.now.optLong("rest"); boolean left = card.is() && StorageHome.wanted(a) && rest > 1_000_000; if (!moving && !move.running() && left) { String words = Lang.t("Move ", "") + size(rest) + Lang.t(" to the card", " auf die Karte verschieben"); if (!words.contentEquals(move.getText())) move.reset(words, v -> { if (!moving) h.move(true); }); }
            int want = moving || shown[0] || move.running() || left ? View.VISIBLE : View.GONE; if (move.getVisibility() != want) move.setVisibility(want);
        });
        shows.run();

        s.group(Lang.t("What lies where", "Was wo liegt"));
        for (int i = 0; i < PLACES.length; i++) {
            final int at = i; final Rows.Is any = () -> bytes(s, "on", at) + bytes(s, "here", at) > 0;
            s.add(s.rows.when(s.rows.tell(SIGNS[i], place(i), () -> { long on = bytes(s, "on", at), here = bytes(s, "here", at); String card1 = Lang.t(" on the card", " auf der Karte"), phone = Lang.t(" on the phone", " auf dem Handy"); return on > 0 && here > 0 ? size(on) + card1 + ", " + size(here) + phone : on > 0 ? size(on) + card1 : size(here) + phone; }), any));
        }
        s.says(Cards.LABEL, LOOK.soft, () -> Lang.t("My memory and my language model stay on the phone: a card can fail or be taken out, and the model loads faster from the phone. Every day I put a copy of my memory on the card.\n\nIf you take the card out, I go on with what is on the phone. If you uninstall Gen, Android also deletes my folder on the card.", "Mein Gedächtnis und mein Sprachmodell bleiben auf dem Handy: Eine Karte kann kaputtgehen oder fehlen, und vom Handy lädt das Modell schneller. Jeden Tag lege ich eine Kopie meines Gedächtnisses auf die Karte.\n\nNimmst du die Karte heraus, mache ich mit dem weiter, was auf dem Handy ist. Deinstallierst du Gen, löscht Android auch meinen Ordner auf der Karte."));
        s.open(h.window().setTitle(Lang.t("Memory card", "Speicherkarte")).setNegativeButton(close(), null));
    }
    private static long bytes(Sheet s, String where, int i) { JSONArray l = list(s.now, where); return l.optLong(i); }

    /** The room on the card: what is hers, what is there besides, and what is free. */
    private static final class Space extends LinearLayout {
        private final TextView big, words; private final Bar bar;
        Space(Context c) {
            super(c); setOrientation(VERTICAL); setPadding(Cards.px(c, 16), Cards.px(c, 8), Cards.px(c, 16), Cards.px(c, 16));
            big = Cards.text(c, "", 20, LOOK.text); big.setTypeface(Cards.medium()); addView(big);
            bar = new Bar(c); LayoutParams p = new LayoutParams(LayoutParams.MATCH_PARENT, Cards.px(c, 10)); p.topMargin = Cards.px(c, 10); p.bottomMargin = Cards.px(c, 8); addView(bar, p);
            words = Cards.text(c, "", Cards.LABEL, LOOK.soft); addView(words);
        }
        void show(long mine, long free, long total) {
            if (total <= 0) return; long other = Math.max(0, total - free - mine); big.setText(size(free) + Lang.t(" of ", " von ") + size(total) + Lang.t(" free", " frei")); bar.show(mine / (float) total, other / (float) total);
            SpannableStringBuilder s = new SpannableStringBuilder(); dot(s, LOOK.accent); s.append("Gen ").append(size(mine)).append("     "); dot(s, Bar.OTHER); s.append(Lang.t("Other things ", "Anderes ")).append(size(other)); words.setText(s); setContentDescription(big.getText() + ". " + words.getText().toString().replace("●", ""));
        }
        private static void dot(SpannableStringBuilder s, int color) { int at = s.length(); s.append("● "); s.setSpan(new ForegroundColorSpan(color), at, at + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); }
    }
    /** Two parts in a track, with a small gap between them. They grow from the left when they are first known. */
    private static final class Bar extends View {
        static final int OTHER = MotionMath.mixColor(LOOK.surface, LOOK.soft, 0.62f);
        private final Paint paint = Motion.paint(); private final RectF box = new RectF(); private final MotionMath.Spring one = new MotionMath.Spring(0f, 9f, 1f, 0.002f), two = new MotionMath.Spring(0f, 9f, 1f, 0.002f); private final Motion.Loop loop = new Motion.Loop(this, s -> one.step(s) | two.step(s));
        Bar(Context c) { super(c); }
        void show(float mine, float other) { float m = MotionMath.clamp(mine, 0f, 1f), o = MotionMath.clamp(other, 0f, 1f - m); if (m == one.to && o == two.to) return; if (Motion.off(getContext())) { one.jump(m); two.jump(o); invalidate(); } else { one.go(m); two.go(o); loop.start(); } }
        @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); if (one.moving() || two.moving()) loop.start(); }
        @Override protected void onDraw(Canvas c) {
            float h = getHeight(), w = getWidth(), r = h / 2f, gap = 2 * getResources().getDisplayMetrics().density, first = one.to <= 0f ? 0f : Math.max(h, w * one.at), second = two.to <= 0f ? 0f : Math.max(h, w * two.at); boolean right = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            paint.setColor(LOOK.raised); box.set(0, 0, w, h); c.drawRoundRect(box, r, r, paint); if (right) { c.save(); c.scale(-1f, 1f, w / 2f, 0f); }
            if (first > 0f) { paint.setColor(LOOK.accent); box.set(0, 0, Math.min(w, first), h); c.drawRoundRect(box, r, r, paint); }
            if (second > 0f) { float at = first > 0f ? first + gap : 0f; paint.setColor(OTHER); box.set(at, 0, Math.min(w, at + second), h); c.drawRoundRect(box, r, r, paint); }
            if (right) c.restore();
        }
    }
}
