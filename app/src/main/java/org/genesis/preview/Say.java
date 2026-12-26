package org.genesis.preview;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Person;
import android.app.RemoteInput;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.drawable.Icon;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.service.notification.StatusBarNotification;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import org.genesis.preview.SayRules.Hold;
import org.genesis.preview.WorkRules.Why;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Update 78: she writes first. Her head decides what is worth it; here it is only decided when it may appear. The owner can
 * answer right in the notice, and the conversation goes on there. There is never more than one unread notice from her: a new
 * message joins it. At night, with Do Not Disturb and during a call she waits. The lock screen shows only that there is something.
 *
 * Outside her encrypted data stand only how many messages wait, and which numbers were shown, opened, answered or swiped away.
 */
final class Say {
    private Say() {}
    static final int NOTICE = 90103;
    /** Two numbers in turn: planning the number that is running right now would stop it. */
    static final int JOB = 90103, JOB_B = 90105;
    static final String CHANNEL = "gen_first";
    /** In the intent that opens Gen: the number of the message the owner tapped. */
    static final String MESSAGE = "genesis_message";
    private static final String TYPED = "typed", LINES = "gen_lines", MINE = "gen_mine", TIMES = "gen_times", LAST = "gen_last";

    /** One line of the conversation in the notice. mine: the owner wrote it. */
    private static final class Line { final String text; final long time; final boolean mine; Line(String t, long at, boolean m) { text = t; time = at; mine = m; } }
    /** What was shown a moment ago. Android takes a notice in with a delay, and the next message must join it all the same. */
    private static List<Line> shown; private static String shownId = ""; private static long shownAt;
    private static final long DELAY = 2_000L;

    // ---- from her to the owner ----

    /** Shows a message of hers, or lets it wait. reply: it answers something the owner has just written in the notice. */
    static void tell(Context c, Head head, JSONObject message, boolean reply) throws Exception {
        Hold hold = hold(c, reply);
        if (hold != Hold.NONE) { hold(c, hold); return; }
        List<JSONObject> one = new ArrayList<>(); one.add(message); show(c, one, reply);
        head.ask("work_told", new JSONObject().put("id", message.optString("id")).put("how", "shown"));
    }

    /** Shows what had to wait, when the time is right, and tells her head what the owner did with earlier messages. Costs nothing when there is neither. */
    static void flush(Context c, Head head) throws Exception {
        SharedPreferences p = SelfWork.prefs(c);
        String told = p.getString("say_told", "");
        if (!told.isEmpty()) {
            for (String one : told.split(",")) { String[] at = one.split("=", 2); if (at.length == 2) head.ask("work_told", new JSONObject().put("id", at[0]).put("how", at[1])); }
            synchronized (Say.class) { String now = p.getString("say_told", ""); p.edit().putString("say_told", now.length() > told.length() ? now.substring(told.length() + 1) : "").apply(); }      // what came in meanwhile stays
        }
        if (p.getInt("say_waits", 0) == 0 || hold(c, false) != Hold.NONE) return;
        JSONObject waiting = head.ask("work_messages", new JSONObject()); if (waiting.has("error")) return;
        p.edit().remove("say_waits").apply();
        JSONArray all = waiting.optJSONArray("messages"); List<JSONObject> some = new ArrayList<>();
        for (int i = 0; all != null && i < all.length(); i++) { JSONObject m = all.optJSONObject(i); if (m != null && !"shown".equals(m.optString("state"))) some.add(m); }      // her head also names those the owner has seen but not opened
        if (some.isEmpty()) return;
        show(c, some, false);
        for (JSONObject m : some) head.ask("work_told", new JSONObject().put("id", m.optString("id")).put("how", "shown"));
    }
    static int waiting(Context c) { return SelfWork.prefs(c).getInt("say_waits", 0); }

    static boolean mine(int job) { return job == JOB || job == JOB_B; }
    /** The planned time has come. When nothing else of hers is running, her head is opened only for the messages. */
    static void deliver(Context c, int job, Runnable done) {
        Hold hold = hold(c, false);
        if (waiting(c) == 0 || SelfWork.running()) { done.run(); return; }
        if (hold != Hold.NONE) { plan(c, hold, job); done.run(); return; }
        new Thread(() -> { try { SelfWork.visit(c, head -> flush(c, head)); } finally { done.run(); } }, "genesis-say").start();
    }

    private static void hold(Context c, Hold why) {
        SharedPreferences p = SelfWork.prefs(c); p.edit().putInt("say_waits", p.getInt("say_waits", 0) + 1).apply(); plan(c, why, 0);
    }
    /** The next try: in the morning, or a little later. Without permission for notices the messages wait in the chat. running: the number of the job that asks, or 0. */
    private static void plan(Context c, Hold why, int running) {
        long wait = why == Hold.NIGHT ? SayRules.toMorning(minute()) * 60_000L : why == Hold.DO_NOT_DISTURB ? WorkRules.HOUR : why == Hold.CALL ? 15 * WorkRules.MINUTE : 0;
        if (wait == 0) return;
        try {
            JobScheduler js = c.getSystemService(JobScheduler.class); if (js == null) return;
            for (int job : new int[]{JOB, JOB_B}) if (job != running && js.getPendingJob(job) != null) return;                   // planned already
            js.schedule(new JobInfo.Builder(running == JOB ? JOB_B : JOB, new ComponentName(c, SelfWorkJob.class)).setMinimumLatency(wait).setPersisted(true).build());
        } catch (RuntimeException ignored) {}
    }

    // ---- when ----

    private static Hold hold(Context c, boolean reply) { return SayRules.hold(allowed(c), call(c), doNotDisturb(c), minute(), reply); }
    private static boolean quiet(Context c) { return call(c) || doNotDisturb(c) || SayRules.night(minute()); }
    static boolean allowed(Context c) {
        if (Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return false;
        NotificationManager nm = c.getSystemService(NotificationManager.class); if (nm == null || !nm.areNotificationsEnabled()) return false;
        if (Build.VERSION.SDK_INT >= 26) { NotificationChannel ch = nm.getNotificationChannel(CHANNEL); if (ch != null && ch.getImportance() == NotificationManager.IMPORTANCE_NONE) return false; }
        return true;
    }
    private static boolean call(Context c) { AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE); int mode = am == null ? AudioManager.MODE_NORMAL : am.getMode(); return mode >= AudioManager.MODE_RINGTONE && mode <= 4; }
    private static boolean doNotDisturb(Context c) { NotificationManager nm = c.getSystemService(NotificationManager.class); return nm != null && nm.getCurrentInterruptionFilter() > NotificationManager.INTERRUPTION_FILTER_ALL; }
    private static int minute() { Calendar now = Calendar.getInstance(); return now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE); }

    // ---- the notice ----

    private static void show(Context c, List<JSONObject> news, boolean reply) {
        List<Line> lines = new ArrayList<>(); String before = current(c, lines); boolean unread = before != null; long now = System.currentTimeMillis(); String id = "", why = "";
        for (JSONObject m : news) {
            String title = m.optString("title").trim(), text = m.optString("text").trim();
            lines.add(new Line(SayRules.fit(title.isEmpty() || text.startsWith(title) ? text : text.isEmpty() ? title : title + "\n" + text, 1200), now, false));
            id = m.optString("id"); why = m.optString("why").trim();
        }
        post(c, lines, id, why.isEmpty() ? "" : SayRules.fit(why, 60), SayRules.sound(unread, reply, quiet(c)));
    }

    /** What stands in her notice right now. Returns the number of its last message, or null when there is no notice. */
    private static synchronized String current(Context c, List<Line> lines) {
        if (shown != null && System.currentTimeMillis() - shownAt < DELAY && System.currentTimeMillis() >= shownAt) { lines.addAll(shown); return shownId; }
        try {
            NotificationManager nm = c.getSystemService(NotificationManager.class); if (nm == null) return null;
            for (StatusBarNotification n : nm.getActiveNotifications()) if (n.getId() == NOTICE) {
                Bundle x = n.getNotification().extras; String[] text = x.getStringArray(LINES); boolean[] mine = x.getBooleanArray(MINE); long[] time = x.getLongArray(TIMES);
                for (int i = 0; text != null && mine != null && time != null && i < text.length && i < mine.length && i < time.length; i++) lines.add(new Line(text[i], time[i], mine[i]));
                return x.getString(LAST, "");
            }
        } catch (RuntimeException ignored) {}
        return null;
    }

    private static synchronized void post(Context c, List<Line> all, String id, String under, boolean sound) {
        NotificationManager nm = c.getSystemService(NotificationManager.class); if (nm == null || all.isEmpty()) return;
        List<Line> lines = all.subList(SayRules.firstShown(all.size()), all.size()); Line newest = lines.get(lines.size() - 1);
        String[] text = new String[lines.size()]; boolean[] mine = new boolean[text.length]; long[] time = new long[text.length];
        for (int i = 0; i < text.length; i++) { text[i] = lines.get(i).text; mine[i] = lines.get(i).mine; time[i] = lines.get(i).time; }
        Bundle kept = new Bundle(); kept.putStringArray(LINES, text); kept.putBooleanArray(MINE, mine); kept.putLongArray(TIMES, time); kept.putString(LAST, id);
        try {
            channel(c, nm);
            Icon face = Icon.createWithResource(c, R.drawable.genesis_face);
            Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(c, CHANNEL) : new Notification.Builder(c);OneNotice.join(c,b);
            b.setSmallIcon(R.drawable.ic_stat_gen).setLargeIcon(face).setContentTitle("Gen").setContentText(newest.text).setWhen(newest.time).setShowWhen(true).setAutoCancel(true)
                .setCategory(Notification.CATEGORY_MESSAGE).setVisibility(Notification.VISIBILITY_PRIVATE).setPublicVersion(locked(c)).setContentIntent(open(c, id)).setDeleteIntent(swiped(c, id))
                .setOnlyAlertOnce(!sound).addExtras(kept).addAction(answer(c, id));
            if (!under.isEmpty()) b.setSubText(under);
            // Silent on purpose: in a bundle in which only the head may sound, a single notice makes none.
            if (Build.VERSION.SDK_INT >= 26 && !sound) b.setGroupAlertBehavior(Notification.GROUP_ALERT_SUMMARY);
            if (Build.VERSION.SDK_INT >= 28) {
                Person gen = new Person.Builder().setName("Gen").setIcon(face).setKey("gen").build(), owner = new Person.Builder().setName(Lang.t("You", "Du")).setKey("owner").build();
                Notification.MessagingStyle talk = new Notification.MessagingStyle(owner);
                for (Line l : lines) talk.addMessage(l.text, l.time, l.mine ? null : gen);
                b.setStyle(talk);
            } else {
                StringBuilder whole = new StringBuilder(); for (Line l : lines) whole.append(whole.length() == 0 ? "" : "\n").append(l.mine ? Lang.t("You: ", "Du: ") : "Gen: ").append(l.text);
                b.setStyle(new Notification.BigTextStyle().bigText(whole));
            }
            nm.notify(NOTICE, b.build()); shown = new ArrayList<>(lines); shownId = id; shownAt = System.currentTimeMillis();
        } catch (RuntimeException e) { DiagLog.add("own", "her message could not be shown: " + e.getClass().getSimpleName()); }
    }
    /** Android's page for this kind of notice; there the owner can switch it off and on. */
    static android.content.Intent settings(Context c) {
        android.content.Intent all = new android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, c.getPackageName());
        NotificationManager nm = c.getSystemService(NotificationManager.class); if (Build.VERSION.SDK_INT < 26 || nm == null) return all;
        channel(c, nm); return new android.content.Intent(android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, c.getPackageName()).putExtra(android.provider.Settings.EXTRA_CHANNEL_ID, CHANNEL);
    }
    private static void channel(Context c, NotificationManager nm) {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationChannel ch = new NotificationChannel(CHANNEL, Lang.t("Gen writes first", "Gen schreibt von sich aus"), NotificationManager.IMPORTANCE_DEFAULT);
        ch.setDescription(Lang.t("Results, ideas and questions of her own. Never at night, with Do Not Disturb or during a call.", "Ergebnisse, Ideen und Fragen von ihr. Nie nachts, bei „Bitte nicht stören“ oder während eines Anrufs."));
        ch.setLockscreenVisibility(Notification.VISIBILITY_PRIVATE); nm.createNotificationChannel(ch);
    }
    private static Notification locked(Context c) {
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(c, CHANNEL) : new Notification.Builder(c);OneNotice.join(c,b);
        return b.setSmallIcon(R.drawable.ic_stat_gen).setContentTitle("Gen").setContentText(Lang.t("Gen has something for you", "Gen hat etwas für dich")).build();
    }
    private static PendingIntent open(Context c, String id) {
        return PendingIntent.getActivity(c, NOTICE, new Intent(c, MainActivity.class).setAction("org.genesis.preview.say.OPEN").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra(MESSAGE, id), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
    private static PendingIntent swiped(Context c, String id) { return PendingIntent.getBroadcast(c, NOTICE, new Intent(c, Swiped.class).putExtra(MESSAGE, id), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE); }
    /** The answer goes straight to the service. Android writes the typed text into the intent, so this one must be changeable; it names its target exactly. */
    private static Notification.Action answer(Context c, String id) {
        Intent to = new Intent(c, SelfWorkService.class).setAction(SelfWorkService.REPLY).putExtra(MESSAGE, id); int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
        PendingIntent send = Build.VERSION.SDK_INT >= 26 ? PendingIntent.getForegroundService(c, NOTICE, to, flags) : PendingIntent.getService(c, NOTICE, to, flags);
        Notification.Action.Builder a = new Notification.Action.Builder(Icon.createWithResource(c, R.drawable.ic_stat_gen), Lang.t("Answer", "Antworten"), send)
            .addRemoteInput(new RemoteInput.Builder(TYPED).setLabel(Lang.t("Write to Gen…", "Schreib Gen …")).build());
        if (Build.VERSION.SDK_INT >= 28) a.setSemanticAction(Notification.Action.SEMANTIC_ACTION_REPLY);
        if (Build.VERSION.SDK_INT >= 31) a.setAuthenticationRequired(true);              // on a locked phone only the owner can answer
        return a.build();
    }

    // ---- from the owner to her ----

    /**
     * The owner's answer from the notice. It stands in the notice at once. Returns {number, text} for the loop, or null when
     * there is no text or the open window of Gen took it.
     */
    static String[] answer(Context c, Intent i) {
        Bundle typed = RemoteInput.getResultsFromIntent(i); CharSequence raw = typed == null ? null : typed.getCharSequence(TYPED);
        String text = raw == null ? "" : raw.toString().trim(), id = i.getStringExtra(MESSAGE); if (id == null) id = "";
        List<Line> lines = new ArrayList<>(); current(c, lines);
        if (text.isEmpty()) { if (!lines.isEmpty()) post(c, lines, id, "", false); return null; }
        if (text.length() > 2000) text = text.substring(0, 2000);
        lines.add(new Line(SayRules.fit(text, 1200), System.currentTimeMillis(), true));
        post(c, lines, id, Lang.t("Gen is writing…", "Gen schreibt …"), false);         // without a new notice Android's little wheel would turn forever
        note(c, id, "answered");
        SelfWork.OpenApp app = SelfWork.openApp;
        try { if (app != null && SelfWork.open() && app.reply(id, text)) return null; } catch (RuntimeException ignored) {}      // behind other apps the owner expects the reply here, in the notice
        return new String[]{id, text};
    }

    /** She has read it and has nothing to say to it: the notice no longer promises a reply. */
    static void read(Context c) { List<Line> lines = new ArrayList<>(); String id = current(c, lines); if (id != null) post(c, lines, id, Lang.t("Read", "Gelesen"), false); }

    /** She cannot answer at the moment. She says so and why, instead of leaving the owner waiting. */
    static void cannotAnswer(Context c, Why why) {
        List<Line> lines = new ArrayList<>(); String id = current(c, lines); if (id == null) return;
        String text = why == Why.SEALED ? Lang.t("Password protection is on, so I can only read this when you open Gen.", "Der Passwortschutz ist an, deshalb kann ich das erst lesen, wenn du Gen öffnest.")
            : why == Why.OPEN ? Lang.t("Gen is open. Please write to me there.", "Gen ist offen. Bitte schreib mir dort.")
            : why == Why.STOPPED && !SelfWork.on(c) ? Lang.t("You stopped me. I will answer when you open Gen.", "Du hast mich gestoppt. Ich antworte, wenn du Gen öffnest.")
            : Lang.t("I cannot answer right now: ", "Ich kann gerade nicht antworten: ") + SelfWork.reason(why, SelfWork.now(c)) + Lang.t(". I will answer as soon as I can.", ". Ich antworte, sobald es geht.");
        lines.add(new Line(text, System.currentTimeMillis(), false)); post(c, lines, id, "", false);
    }

    // ---- what the owner did with it ----

    /** Remembered until her head runs again: only the number and what happened, never the text. */
    private static synchronized void note(Context c, String id, String how) {
        if (id == null || !id.matches("[A-Za-z0-9_-]{1,24}")) return;
        SharedPreferences p = SelfWork.prefs(c); String all = p.getString("say_told", ""); if (all.length() > 2000) all = "";
        p.edit().putString("say_told", (all.isEmpty() ? "" : all + ",") + id + "=" + how).apply();
    }
    /** The owner tapped the notice; the window of Gen calls this with the number from the intent. */
    static void opened(Context c, String id) { note(c, id, "opened"); }
    /** The window of Gen calls this when it has put her messages into the chat: the notice and the waiting ones are over. */
    static synchronized void seen(Context c) {
        SelfWork.prefs(c).edit().remove("say_waits").apply(); shown = null;
        try { NotificationManager nm = c.getSystemService(NotificationManager.class); if (nm != null) nm.cancel(NOTICE); JobScheduler js = c.getSystemService(JobScheduler.class); if (js != null) { js.cancel(JOB); js.cancel(JOB_B); } } catch (RuntimeException ignored) {}
    }
    /** Swiped away. Not exported: only Gen's own notice can reach it. */
    public static final class Swiped extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) { synchronized (Say.class) { shown = null; } note(c, i == null ? null : i.getStringExtra(MESSAGE), "swiped"); }
    }
}
