package org.genesis.preview;

import java.util.Calendar;
import java.util.TimeZone;
import org.genesis.preview.WorkRules.End;
import org.genesis.preview.WorkRules.Now;
import org.genesis.preview.WorkRules.Why;

/** Update 78: the rules of her own work and of writing first, without a phone. */
public final class WorkRulesTest {
    private static int passed;
    private static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); passed++; }

    /** A phone on which nothing speaks against working: not plugged in, half full, cool. */
    private static Now good() { Now n = new Now(); n.battery = 50; n.clock = 1000; n.freeMb = 3000; n.celsius = 30; return n; }

    public static void main(String[] args) {
        mayWork(); heat(); breaks(); jobs(); phone(); ends(); quiet(); notice();
        System.out.println("WorkRulesTest: " + passed + " checks passed");
    }

    private static void mayWork() {
        Now n = good(); check(WorkRules.why(n) == Why.NONE, "cool, half full, no charger: she works");
        check(!new Now().plugged && WorkRules.FLOOR == 20, "the owner's floor");
        n = good(); n.battery = 20; check(WorkRules.why(n) == Why.NONE, "exactly 20 % is still enough");
        n = good(); n.battery = 19; check(WorkRules.why(n) == Why.BATTERY, "below 20 % she stops");
        n.plugged = true; check(WorkRules.why(n) == Why.NONE, "with the cable the level does not matter");
        n.battery = 1; check(WorkRules.why(n) == Why.NONE, "not even 1 %");
        n.lost = 2; check(WorkRules.why(n) == Why.NONE, "a small dip with the cable is no weak cable");
        n.lost = 3; check(WorkRules.why(n) == Why.BATTERY, "a weak cable: the level falls although it is plugged in");
        n.battery = 40; check(WorkRules.why(n) == Why.NONE, "a weak cable does not matter while the level is good");
        n = good(); n.battery = -1; check(WorkRules.why(n) == Why.BATTERY, "an unknown level is not taken for a good one");
        n = good(); n.saver = true; check(WorkRules.why(n) == Why.SAVER, "Android's power saving");
        n = good(); n.screenOn = true; check(WorkRules.why(n) == Why.NONE, "a screen that is on does not stop her");
        n = good(); n.memoryShort = true; check(WorkRules.why(n) == Why.MEMORY, "memory");
        n = good(); n.open = true; check(WorkRules.why(n) == Why.OPEN, "never beside the open app");
        check(WorkRules.body(n) == Why.NONE, "the open app asks only for the phone");
        n = good(); n.busy = true; check(WorkRules.why(n) == Why.BUSY, "work for the owner comes first");

        // The owner's own words come first, whatever the phone says.
        n = good(); n.battery = 5; n.heat = WorkRules.HOT; n.open = true; n.notices = false; n.sealed = true; n.studyOff = true; n.pausedUntil = 2000; n.on = false;
        check(WorkRules.why(n) == Why.OFF, "the switch comes first");
        n.on = true; check(WorkRules.why(n) == Why.PAUSED, "then the pause");
        n.clock = 2000; n.halted = true; check(WorkRules.why(n) == Why.HALTED, "the pause is over at its time; then a stop in the phone's settings");
        n.halted = false; check(WorkRules.why(n) == Why.NO_NOTICE, "then the notices");
        n.notices = true; check(WorkRules.why(n) == Why.SEALED, "then password protection");
        n.sealed = false; check(WorkRules.why(n) == Why.STUDY_OFF, "then self-study");
        n.studyOff = false; check(WorkRules.why(n) == Why.OPEN, "then the open app");
        n.open = false; check(WorkRules.why(n) == Why.BATTERY, "then the battery");
        n.battery = 50; check(WorkRules.why(n) == Why.WARM, "then the heat");

        n = good(); n.heat = WorkRules.WARM; check(WorkRules.why(n) == Why.WARM, "she does not begin on a warm phone");
        n.working = true; check(WorkRules.why(n) == Why.NONE, "in the middle of a run warm only means fewer threads");
        n.warmMs = WorkRules.WARM_MS; check(WorkRules.why(n) == Why.WARM, "a phone that stays warm gets its break");
        n.warmMs = 0; n.heat = WorkRules.HOT; check(WorkRules.why(n) == Why.WARM, "hot ends the run");
    }

    private static void heat() {
        float none = Float.NaN;
        check(WorkRules.heatNow(30, none, 0) == WorkRules.COOL, "30 °C");
        check(WorkRules.heatNow(37.9f, 0.84f, 0) == WorkRules.COOL, "just below warm");
        check(WorkRules.heatNow(38, none, 0) == WorkRules.WARM && WorkRules.heatNow(30, 0.85f, 0) == WorkRules.WARM && WorkRules.heatNow(30, none, 1) == WorkRules.WARM, "warm by each value");
        check(WorkRules.heatNow(40, none, 0) == WorkRules.HOT && WorkRules.heatNow(30, 0.95f, 0) == WorkRules.HOT && WorkRules.heatNow(30, none, 2) == WorkRules.HOT, "hot by each value");
        check(WorkRules.heatNow(43, none, 0) == WorkRules.TOO_HOT && WorkRules.heatNow(30, none, 3) == WorkRules.TOO_HOT && WorkRules.heatNow(30, none, 6) == WorkRules.TOO_HOT, "too hot by each value");
        check(WorkRules.heatNow(none, none, 0) == WorkRules.COOL, "unknown values never count as warm");

        int step = WorkRules.COOL; step = WorkRules.heat(step, 38.2f, none, 0); check(step == WorkRules.WARM, "it gets warm");
        step = WorkRules.heat(step, 37.0f, none, 0); check(step == WorkRules.WARM, "37 °C after warm is still warm");
        step = WorkRules.heat(step, 36.0f, none, 0); check(step == WorkRules.WARM, "36.0 is not below 36");
        step = WorkRules.heat(step, 35.9f, none, 0); check(step == WorkRules.COOL, "below 36 °C she goes on");
        step = WorkRules.heat(step, 37.5f, none, 0); check(step == WorkRules.COOL, "from below, 37.5 °C is not warm yet");
        step = WorkRules.heat(step, 43.5f, none, 0); check(step == WorkRules.TOO_HOT, "it jumps up at once");
        step = WorkRules.heat(step, 39f, none, 0); check(step == WorkRules.TOO_HOT, "and stays there while it is still warm");
        step = WorkRules.heat(step, 35f, 0.80f, 0); check(step == WorkRules.TOO_HOT, "a cool battery is not enough while the chip has no room");
        step = WorkRules.heat(step, 35f, 0.70f, 1); check(step == WorkRules.TOO_HOT, "nor while Android itself says warm");
        step = WorkRules.heat(step, 35f, 0.70f, 0); check(step == WorkRules.COOL, "all three are cool: she goes on");
        int changes = 0, last = WorkRules.COOL; step = last;
        for (int i = 0; i < 200; i++) { step = WorkRules.heat(step, i % 2 == 0 ? 38.1f : 37.8f, none, 0); if (step != last) changes++; last = step; }
        check(changes == 1, "a value that swings around the limit switches once, not two hundred times");
    }

    private static void breaks() {
        long min = WorkRules.MINUTE, hour = WorkRules.HOUR;
        check(WorkRules.pause(Why.TIME, WorkRules.COOL, 0) == 0, "a cool phone needs no break");
        check(WorkRules.pause(Why.TIME, WorkRules.WARM, 0) == 10 * min, "warm at the end of a piece: ten minutes");
        check(WorkRules.pause(Why.WARM, WorkRules.HOT, 0) == 15 * min, "hot: fifteen minutes");
        check(WorkRules.pause(Why.WARM, WorkRules.TOO_HOT, 0) == hour, "too hot: an hour");
        check(WorkRules.pause(Why.IDLE, 0, 1_800_000) == 1_800_000, "nothing to do: as long as her head says");
        check(WorkRules.pause(Why.IDLE, 0, 0) == min && WorkRules.pause(Why.IDLE, 0, -5) == min && WorkRules.pause(Why.IDLE, 0, 99 * hour) == 6 * hour, "but never at once and never for days");
        check(WorkRules.pause(Why.ERROR, 0, 0) == 30 * min, "after a fault half an hour, as agreed with her head");
        check(WorkRules.pause(Why.OPEN, 0, 0) == 15 * min, "she looks again soon after Gen was closed");
        check(WorkRules.keepsTime(Why.NONE, Why.IDLE) && WorkRules.keepsTime(Why.NONE, Why.TIME) && WorkRules.keepsTime(Why.NONE, Why.ERROR), "a run that waits for its turn keeps its time");
        for (Why w : new Why[]{Why.OPEN, Why.BUSY, Why.PAUSED, Why.SAVER, Why.WARM, Why.MEMORY, Why.BATTERY, Why.NO_NOTICE, Why.SEALED, Why.STUDY_OFF, Why.HALTED}) {
            check(!WorkRules.keepsTime(Why.NONE, w), "what it waited for is over, so it begins: " + w);
            check(WorkRules.keepsTime(w, w), "still the same reason: it goes on waiting: " + w);
        }
        for (Why w : Why.values()) if (w != Why.TIME && w != Why.NONE) check(WorkRules.pause(w, WorkRules.COOL, 0) >= min, "every reason has a break: " + w);
        check(WorkRules.next(Why.BATTERY, 0, 0, false)[1] == 1 && WorkRules.next(Why.BATTERY, 0, 0, false)[0] <= min, "an empty battery waits for the charger, which then wakes her at once");
        check(WorkRules.next(Why.BATTERY, 0, 0, true)[1] == 0 && WorkRules.next(Why.BATTERY, 0, 0, true)[0] == hour, "a weak cable: an hour of charging without her");
        for (Why w : Why.values()) if (w != Why.BATTERY) for (int plug = 0; plug < 2; plug++) check(WorkRules.next(w, WorkRules.COOL, 5 * min, plug == 1)[1] == 0 && WorkRules.next(w, WorkRules.COOL, 5 * min, plug == 1)[0] == WorkRules.pause(w, WorkRules.COOL, 5 * min), "everything else waits for time: " + w);
        check(WorkRules.pieceMs(35) == 25 * min && WorkRules.pieceMs(31) == 25 * min && WorkRules.pieceMs(30) == 8 * min, "a piece fits into the time Android gives a job");

        TimeZone berlin = TimeZone.getTimeZone("Europe/Berlin"); Calendar c = Calendar.getInstance(berlin); c.clear();
        c.set(2026, Calendar.DECEMBER, 26, 14, 30); check(at(WorkRules.tomorrow(c.getTimeInMillis(), berlin), berlin).equals("27 8:0"), "in the afternoon: tomorrow at 8");
        c.set(2026, Calendar.DECEMBER, 27, 1, 0); check(at(WorkRules.tomorrow(c.getTimeInMillis(), berlin), berlin).equals("27 8:0"), "at one in the night: after sleeping");
        c.set(2026, Calendar.DECEMBER, 27, 7, 0); check(at(WorkRules.tomorrow(c.getTimeInMillis(), berlin), berlin).equals("28 8:0"), "at seven in the morning: not in an hour, but the next day");
        c.set(2026, Calendar.MARCH, 28, 20, 0); check(at(WorkRules.tomorrow(c.getTimeInMillis(), berlin), berlin).equals("29 8:0"), "8 o'clock stays 8 o'clock when the clocks change");
    }
    private static String at(long t, TimeZone z) { Calendar c = Calendar.getInstance(z); c.setTimeInMillis(t); return c.get(Calendar.DAY_OF_MONTH) + " " + c.get(Calendar.HOUR_OF_DAY) + ":" + c.get(Calendar.MINUTE); }

    private static void jobs() {
        int job = WorkRules.JOB_A;
        for (int i = 0; i < 6; i++) { int next = WorkRules.other(job); check(next != job && (next == WorkRules.JOB_A || next == WorkRules.JOB_B), "never the number that is running"); job = next; }
        check(WorkRules.other(90076) == WorkRules.JOB_A, "any other number leads into the chain");
    }

    private static void phone() {
        check(WorkRules.web(true, true, false, false), "Wi-Fi");
        check(!WorkRules.web(true, false, false, false), "mobile data only when the owner allowed it");
        check(WorkRules.web(true, false, false, true), "allowed mobile data");
        check(!WorkRules.web(true, false, true, true), "never while roaming on mobile data");
        check(WorkRules.web(true, true, true, false), "Wi-Fi abroad is fine");
        check(!WorkRules.web(false, true, false, true), "no network, no pages");
        check(!WorkRules.memoryShort(false, 600, false) && WorkRules.memoryShort(false, 600, true), "she gives way earlier while the owner uses the phone");
        check(WorkRules.memoryShort(true, 5000, false) && WorkRules.memoryShort(false, 511, false) && !WorkRules.memoryShort(false, 900, true), "limits of free memory");
        check(WorkRules.roomFor(2400, 3200, false) && !WorkRules.roomFor(2400, 3200, true) && WorkRules.roomFor(2400, 3600, true) && !WorkRules.roomFor(2400, 3100, false), "room for the model");
        for (long free = 0; free < 8000; free += 50) for (int on = 0; on < 2; on++) if (WorkRules.roomFor(2400, free, on == 1)) check(!WorkRules.memoryShort(false, free - 2400, on == 1), "after loading there is still enough");
        check(WorkRules.cores("0-3,6", 8) == 5 && WorkRules.cores("0-7", 1) == 8 && WorkRules.cores("4", 1) == 1 && WorkRules.cores(" 0-1 , 4-5 ", 1) == 4, "lists of cores");
        check(WorkRules.cores("", 8) == 8 && WorkRules.cores("ff", 6) == 6 && WorkRules.cores("7-3", 4) == 4, "a list that makes no sense");
    }

    private static void ends() {
        check(WorkRules.end(3, "", false) == End.MEMORY && WorkRules.end(13, "MemoryLimiter:AnonSwap", false) == End.MEMORY, "memory");
        check(WorkRules.end(10, "fully stop org.genesis.preview/0 by user request", false) == End.OWNER, "Stop in the list of active apps");
        check(WorkRules.end(10, "stop org.genesis.preview due to from pid 1234", false) == End.OWNER, "a forced stop");
        check(WorkRules.end(10, "remove task", false) == End.NORMAL && WorkRules.end(10, null, false) == End.NORMAL, "swiped away is no stop");
        check(WorkRules.end(10, "stop org.genesis.preview due to installPackageLI", true) == End.UPDATED && WorkRules.end(16, "", false) == End.UPDATED, "an update is no stop");
        check(WorkRules.end(9, "", false) == End.TOO_MUCH_WORK && WorkRules.end(4, "crash", false) == End.OTHER && WorkRules.end(11, "stop user 150", false) == End.NORMAL, "the others");
    }

    private static void quiet() {
        check(SayRules.night(22 * 60) && SayRules.night(23 * 60 + 59) && SayRules.night(0) && SayRules.night(7 * 60 + 59), "night");
        check(!SayRules.night(8 * 60) && !SayRules.night(12 * 60) && !SayRules.night(21 * 60 + 59), "day");
        check(SayRules.toMorning(22 * 60) == 600 && SayRules.toMorning(0) == 480 && SayRules.toMorning(7 * 60 + 59) == 1 && SayRules.toMorning(8 * 60) == 1440, "how long until the morning");
        int noon = 12 * 60, night = 2 * 60;
        check(SayRules.hold(true, false, false, noon, false) == SayRules.Hold.NONE, "a normal day");
        check(SayRules.hold(false, false, false, noon, true) == SayRules.Hold.NOT_ALLOWED, "without permission nothing, not even a reply");
        check(SayRules.hold(true, true, false, noon, false) == SayRules.Hold.CALL, "not during a call");
        check(SayRules.hold(true, false, true, noon, false) == SayRules.Hold.DO_NOT_DISTURB, "not while Do Not Disturb is on");
        check(SayRules.hold(true, false, false, night, false) == SayRules.Hold.NIGHT, "not at night");
        check(SayRules.hold(true, true, true, night, true) == SayRules.Hold.NONE, "the reply to an answer never waits");
        for (int m = 0; m < SayRules.DAY; m++) {
            boolean quietHour = m / 60 >= 22 || m / 60 < 8;
            check((SayRules.hold(true, false, false, m, false) == SayRules.Hold.NIGHT) == quietHour, "every minute of the day: " + m);
            if (SayRules.night(m)) check(!SayRules.night((m + SayRules.toMorning(m)) % SayRules.DAY), "the wait ends in the day: " + m);
        }
    }

    private static void notice() {
        check(SayRules.sound(false, false, false), "a new notice sounds");
        check(!SayRules.sound(true, false, false), "one that joins an unread one does not");
        check(SayRules.sound(true, true, false), "her reply sounds");
        check(!SayRules.sound(false, true, true) && !SayRules.sound(false, false, true), "nothing sounds at a quiet time");
        check(SayRules.firstShown(3) == 0 && SayRules.firstShown(10) == 0 && SayRules.firstShown(14) == 4, "the newest ten lines");
        check(SayRules.fit("  short ", 20).equals("short") && SayRules.fit(null, 5).equals(""), "short texts stay");
        check(SayRules.fit("one two three four five", 14).equals("one two three…"), "cut between words: " + SayRules.fit("one two three four five", 14));
        String rockets = "🚀🚀🚀🚀🚀🚀"; String cut = SayRules.fit(rockets, 6);
        check(cut.length() <= 6 && cut.endsWith("…") && !Character.isHighSurrogate(cut.charAt(cut.length() - 2)), "never half a character");
    }
}
