package org.genesis.preview;

/** Update 78: the seven movements as numbers: they arrive, they do not jump when interrupted, and holding needs real time. */
public final class MotionMathTest {
    static int n;
    static void check(boolean ok, String what) { n++; if (!ok) throw new AssertionError(what); }
    static boolean near(float a, float b, float d) { return Math.abs(a - b) <= d; }
    interface Moves { boolean step(float s); }
    /** Seconds until it rests, at the given frame time; -1 when it never rests within 5 s. */
    static float rest(Moves m, float frame) { float t = 0; while (t < 5f) { t += frame; if (!m.step(frame)) return t; } return -1f; }

    public static void main(String[] a) {
        // Spring: arrives exactly, the same way at every frame rate, and is stable after a long pause.
        for (float frame : new float[] {1 / 120f, 1 / 60f, 1 / 20f, 0.25f}) {
            MotionMath.Spring s = new MotionMath.Spring(0, 20, 0.7f, 0.001f); s.go(1);
            float t = rest(s::step, frame); check(t > 0 && s.at == 1f && s.speed == 0f, "spring rests on its target at " + frame);
        }
        MotionMath.Spring fine = new MotionMath.Spring(0, 20, 0.7f, 0.001f), rough = new MotionMath.Spring(0, 20, 0.7f, 0.001f); fine.go(1); rough.go(1);
        for (int i = 0; i < 12; i++) fine.step(1 / 120f); for (int i = 0; i < 3; i++) rough.step(1 / 30f);
        check(near(fine.at, rough.at, 0.0005f), "the same place after 0.1 s at 120 and 30 frames a second");
        MotionMath.Spring over = new MotionMath.Spring(0, 20, 0.6f, 0.001f); over.go(1); float top = 0; for (int i = 0; i < 200; i++) { over.step(1 / 120f); top = Math.max(top, over.at); }
        check(top > 1.05f && top < 1.15f, "damping 0.6 swings over by about 9 %, was " + top);
        MotionMath.Spring calm = new MotionMath.Spring(0, 20, 1f, 0.001f); calm.go(1); top = 0; for (int i = 0; i < 200; i++) { calm.step(1 / 120f); top = Math.max(top, calm.at); }
        check(top <= 1.0001f, "damping 1 never swings over");
        MotionMath.Spring turn = new MotionMath.Spring(0, 20, 0.8f, 0.001f); turn.go(1); for (int i = 0; i < 10; i++) turn.step(1 / 120f);
        float before = turn.at, speed = turn.speed; turn.go(0); turn.step(1 / 1000f);
        check(near(turn.at, before, 0.02f) && turn.speed > speed * 0.7f, "a new target keeps place and speed");
        MotionMath.Spring late = new MotionMath.Spring(0, 20, 1f, 0.001f); late.go(1, 20, 1f, 0.1f); check(late.step(0.09f) && late.at == 0f, "a delayed start waits"); late.step(0.05f); check(late.at > 0f, "and then moves");

        // 1 · Switch
        MotionMath.Toggle g = new MotionMath.Toggle(); g.set(false, false); check(!g.on() && g.width() == 1f && g.tone() == 0f, "switch off: round thumb at the left");
        g.pressed = true; for (int i = 0; i < 18; i++) g.step(1 / 120f); check(g.width() > 1.45f && g.place.at == 0f, "pressed 0.15 s: stretched, still at its side, " + g.width());
        g.pressed = false; g.set(true, true); for (int i = 0; i < 9; i++) g.step(1 / 120f); check(g.place.at > 0.1f && g.place.at < 0.9f && g.width() > 1.4f, "travels while stretched");
        float t = rest(g::step, 1 / 120f); check(t > 0 && t < 0.75f && g.on() && g.width() == 1f && g.tone() == 1f, "arrives round and on in " + t);
        g.set(false, true); for (int i = 0; i < 8; i++) g.step(1 / 120f); float mid = g.place.at; g.set(true, true); g.step(1 / 1000f); check(near(g.place.at, mid, 0.03f), "switching back half way does not jump");
        g.set(false, false); check(g.place.at == 0f, "without animation it is there at once");

        // 2 · Hold to confirm
        MotionMath.Hold h = new MotionMath.Hold(); h.press(); boolean fired = false; for (int i = 0; i < 60; i++) fired |= h.step(1 / 120f);
        check(!fired && h.fill > 0.4f && h.fill < 0.5f, "half a second fills less than half: " + h.fill);
        h.release(); for (int i = 0; i < 48; i++) fired |= h.step(1 / 120f); check(!fired && h.fill < 0.03f && !h.done, "let go early: runs back within 0.4 s and nothing happens");
        for (int i = 0; i < 400; i++) fired |= h.step(1 / 120f); check(!fired && h.fill == 0f && !h.moving(), "it stays empty");
        h.press(); int fires = 0; float held = 0; for (int i = 0; i < 240; i++) { if (h.step(1 / 120f)) { fires++; held = i / 120f; } } check(fires == 1 && held > 1.05f && held < 1.15f, "fires exactly once after about 1.1 s, was " + held);
        h.release(); h.press(); for (int i = 0; i < 300; i++) if (h.step(1 / 120f)) fires++; check(fires == 1 && h.done && h.doneLabel() == 1f && h.oldLabel() == 0f, "after that it does not fire again and shows the done label");
        MotionMath.Hold pop = new MotionMath.Hold(); pop.press(); float big = 0; for (int i = 0; i < 240; i++) { pop.step(1 / 120f); if (pop.done) big = Math.max(big, pop.scale.at); } check(big > 1.02f && big < 1.06f, "a short pop of about 4 %, was " + big);
        MotionMath.Hold taps = new MotionMath.Hold(); boolean any = false; for (int k = 0; k < 40; k++) { taps.press(); for (int i = 0; i < 12; i++) any |= taps.step(1 / 120f); taps.release(); for (int i = 0; i < 40; i++) any |= taps.step(1 / 120f); } check(!any, "many short taps never add up to a hold");
        h.reset(); check(!h.done && h.fill == 0f && !h.moving(), "can be used again");

        // 4 · Gliding pill
        MotionMath.Pill p = new MotionMath.Pill(); p.go(0, 100); check(p.left.at == 0 && p.right.at == 100 && !p.moving(), "the first place is taken without a glide");
        p.go(300, 400); for (int i = 0; i < 12; i++) p.step(1 / 120f); check(p.right.at > 230 && p.left.at < 5, "to the right the right edge leads: " + p.left.at + " " + p.right.at);
        t = rest(p::step, 1 / 120f); check(t > 0 && t < 0.7f && p.left.at == 300 && p.right.at == 400, "both edges arrive");
        p.go(100, 200); for (int i = 0; i < 12; i++) p.step(1 / 120f); check(p.left.at < 200 && p.right.at > 395, "to the left the left edge leads");
        p.go(300, 400); for (int i = 0; i < 300; i++) { p.step(1 / 120f); check(p.right.at >= p.left.at, "the pill never turns inside out"); }

        // 5 · Placeholder and handoff
        MotionMath.Sweep quick = new MotionMath.Sweep(); quick.step(0.05f); quick.ready(); check(quick.finished() && quick.uncovered() == 1f && quick.strength() == 0f, "quick content never shows a placeholder");
        MotionMath.Sweep w = new MotionMath.Sweep(); float last = -1; for (int i = 0; i < 60; i++) w.step(1 / 60f); check(w.strength() == 1f && w.uncovered() == 0f, "the placeholder is there");
        w.ready(); for (int i = 0; i < 60; i++) { w.step(1 / 60f); check(w.uncovered() >= last, "uncovering only goes forward"); last = w.uncovered(); } check(w.finished() && last == 1f, "everything is uncovered in the end");

        // 6 · Button to progress
        MotionMath.Morph m = new MotionMath.Morph(); check(m.open.at == 0f && m.label == 1f && !m.moving(), "a normal button at rest");
        m.start(); for (int i = 0; i < 60; i++) m.step(1 / 120f); check(m.open.at > 0.9f && m.label == 0f && m.percent > 0f, "half a second later it is a bar"); m.progress(0.4f); for (int i = 0; i < 90; i++) m.step(1 / 120f); check(near(m.fill.at, 0.4f, 0.02f), "the fill follows the real progress");
        m.progress(0.2f); for (int i = 0; i < 60; i++) m.step(1 / 120f); check(m.fill.at >= 0.38f, "progress never runs backwards");
        m.finish(); for (int i = 0; i < 240; i++) m.step(1 / 120f); check(m.state == MotionMath.Morph.DONE && m.open.at == 0f && m.label == 1f && !m.moving(), "grows back into a button with its new label");
        MotionMath.Morph endless = new MotionMath.Morph(); endless.progress(-1f); for (int i = 0; i < 240; i++) endless.step(1 / 120f); check(endless.endless && endless.moving() && endless.fill.at == 0f, "without a number it keeps running and invents no percent"); endless.cancel(); for (int i = 0; i < 240; i++) endless.step(1 / 120f); check(endless.state == MotionMath.Morph.IDLE && !endless.moving(), "stopped: a button again");

        // 7 · Menu
        MotionMath.Pop o = new MotionMath.Pop(); check(near(o.scale.at, 0.3f, 0.001f) && o.fade == 0f, "starts small and unseen"); top = 0; float peak = 0, now = 0; for (int i = 0; i < 120; i++) { now += 1 / 120f; o.step(1 / 120f); if (o.scale.at > top) { top = o.scale.at; peak = now; } }
        check(top > 1.03f && top < 1.07f && peak > 0.15f && peak < 0.26f && o.fade == 1f && o.scale.at == 1f, "about 5 % over after 0.2 s: " + top + " at " + peak);
        o.close(); t = rest(o::step, 1 / 120f); check(o.closed() && t < 0.17f && o.fade == 0f, "closes in 0.15 s");

        // 7 · Where a menu stands: 411 x 891 dp phone at 2.625 (1080 x 2340), bars at the top and bottom, a frame of 37 around the card
        int fl = 0, ft = 80, fr = 1080, fb = 2214, in = 37, gap = 16; MotionMath.Place spot = MotionMath.Place.menu(30, 1950, 156, 2076, fl, ft, fr, fb, 940, 1300, in, gap);
        check(spot.attached && spot.x == 30 - in && spot.y + 1300 - in == 1950 - gap, "above a button at the bottom, left edges in line"); check(spot.pivotY == 1300 - in && near(spot.pivotX, 93 - spot.x, 0.01f), "grows out of the button's own place");
        spot = MotionMath.Place.menu(930, 100, 1056, 226, fl, ft, fr, fb, 940, 700, in, gap); check(spot.attached && spot.x + 940 - in == 1056 && spot.y + in == 226 + gap && spot.pivotY == in, "below a button at the top, right edges in line");
        spot = MotionMath.Place.menu(900, 1100, 1026, 1226, fl, ft, fr, fb, 940, 1900, in, gap); check(!spot.attached && spot.y + in >= ft && spot.y + 1900 - in <= fb && spot.pivotY > in && spot.pivotY < 1900 - in, "no room above or below: it stays on the screen and grows from the finger's height");
        spot = MotionMath.Place.menu(1040, 300, 1080, 340, fl, ft, fr, fb, 1080, 600, in, gap); check(spot.x == 0 || spot.x + in >= 0 && spot.x + 1080 - in <= 1080, "a wide menu never leaves the screen: " + spot.x);
        for (int ax = -50; ax < 1130; ax += 45) for (int ay = -50; ay < 2400; ay += 70) for (int hh = 300; hh < 2600; hh += 460) {
            spot = MotionMath.Place.menu(ax, ay, ax + 100, ay + 100, fl, ft, fr, fb, 900, hh, in, gap); boolean small = hh - 2 * in <= fb - ft;
            if (spot.x + in < fl || spot.x + 900 - in > fr || small && (spot.y + in < ft || spot.y + hh - in > fb) || spot.pivotX < in || spot.pivotX > 900 - in || spot.pivotY < in || spot.pivotY > Math.max(in, hh - in)) throw new AssertionError("menu leaves the screen: anchor " + ax + "," + ay + " height " + hh + " -> " + spot.x + "," + spot.y);
        }
        n++; spot = MotionMath.Place.middle(0, 500, 540, 2000, 1080, 800, in); check(spot.pivotX == 540 && spot.pivotY == 800 - in, "a window in the middle grows from the edge that is next to the finger");
        check(MotionMath.Place.third(10, 300) == 0 && MotionMath.Place.third(150, 300) == 1 && MotionMath.Place.third(299, 300) == 2 && MotionMath.Place.third(5, 0) == 1, "thirds for the way back");
        // The bounce uses only the room there is.
        check(MotionMath.Pop.room(100, 500, 100, 0, 1080) == MotionMath.Pop.OVER, "plenty of room: the full bounce"); float tight = MotionMath.Pop.room(37, 1043, 93, 10, 1070); check(tight > 0.02f && tight < 0.03f, "a wide card bounces less: " + tight); check(MotionMath.Pop.room(10, 1070, 540, 10, 1070) == 0f, "no room, no bounce");
        for (float allowed : new float[] {0.05f, tight, 0.01f, 0f}) for (float from : new float[] {0.3f, 0.62f, 0.86f, 0.93f}) {
            MotionMath.Pop q = new MotionMath.Pop(from, allowed); top = 0; for (int i = 0; i < 240; i++) { q.step(1 / 120f); top = Math.max(top, q.scale.at); } check(top <= 1f + allowed + 0.002f && q.scale.at == 1f, "from " + from + " it never springs over by more than " + allowed + ": " + top);
        }
        check(MotionMath.Pop.startFor(300, 300) == MotionMath.Pop.SMALL && MotionMath.Pop.startFor(400, 800) == 0.62f, "small menus start tiny, full windows bigger");

        // 8 · Search
        MotionMath.Expand e = new MotionMath.Expand(); e.go(true); for (int i = 0; i < 12; i++) e.step(1 / 120f); check(e.open.at > 0.2f && e.hint == 0f, "first the field, the hint comes later"); t = rest(e::step, 1 / 120f); check(t > 0 && t < 0.8f && e.open.at == 1f && e.hint == 1f, "open with hint after " + t); e.go(false); t = rest(e::step, 1 / 120f); check(t < 0.5f && e.open.at == 0f && e.hint == 0f, "closes faster");

        // Words in one line: smaller with a little to spare, measured again, because letters do not shrink evenly
        MotionMath.Wide even = s -> 10f * s, steps = s -> 13f * (float) Math.ceil(s * 0.55f);      // the second one: every letter rounded up to a whole pixel, as on some phones
        check(MotionMath.fit(even, 14f, 140f, 10f) == 14f, "words that just fit keep their size"); float less = MotionMath.fit(even, 14f, 120f, 8f); check(less < 11.7f && less > 11.4f, "about 3 % smaller than the exact size: " + less);
        check(MotionMath.fit(even, 14f, 20f, 10f) == 10f && MotionMath.fit(even, 14f, 0f, 10f) == 10f && MotionMath.fit(even, 14f, -5f, 10f) == 10f, "never below the smallest size, whatever the room is");
        for (float room = 120f; room < 290f; room += 0.7f) { float s = MotionMath.fit(steps, 39f, room, 1f); if (steps.of(s) > room) throw new AssertionError("still too wide: " + room + " " + s + " " + steps.of(s)); if (s < 39f && steps.of(s * 1.2f) <= room) throw new AssertionError("needlessly small: " + room + " " + s); } n++;

        // Places side by side
        float[] five = MotionMath.share(new float[] {31, 58, 48, 68, 84}, 338); check(near(five[0], 62, 0.01f) && five[0] == five[1] && five[1] == five[2] && five[3] == 68 && five[4] == 84, "long words get what they need, the others share the rest equally: " + java.util.Arrays.toString(five));
        float[] same = MotionMath.share(new float[] {10, 30, 20}, 300); check(near(same[0], 100, 0.01f) && near(same[1], 100, 0.01f) && near(same[2], 100, 0.01f), "with room for all every place is the same"); float[] few = MotionMath.share(new float[] {100, 300}, 200); check(few[0] == 50 && few[1] == 150, "too little room: all give up the same part");
        java.util.Random dice = new java.util.Random(7); for (int i = 0; i < 4000; i++) {
            float[] need = new float[1 + dice.nextInt(7)]; float all = 0; for (int k = 0; k < need.length; k++) all += need[k] = 10 + 90 * dice.nextFloat(); float room = all * (0.5f + 1.5f * dice.nextFloat()), sum = 0, level = 1e9f; float[] got = MotionMath.share(need, room);
            for (int k = 0; k < got.length; k++) { sum += got[k]; if (got[k] > need[k] + 0.01f) level = Math.min(level, got[k]); }
            for (int k = 0; k < got.length; k++) if (room > all && (got[k] < need[k] - 0.01f || got[k] > need[k] + 0.01f && got[k] > level + 0.01f)) throw new AssertionError("a place is too small or not equal: " + java.util.Arrays.toString(need) + " " + java.util.Arrays.toString(got)); if (!near(sum, room, 0.05f)) throw new AssertionError("the width is not used up: " + sum + " of " + room);
        } n++;

        check(MotionMath.mixColor(0xFF000000, 0xFFFFFFFF, 0.5f) == 0xFF808080 && MotionMath.mixColor(0x00FF0000, 0xFF0000FF, 0f) == 0x00FF0000 && MotionMath.mixColor(0x00FF0000, 0xFF0000FF, 1f) == 0xFF0000FF, "colours mix by channel");
        check(MotionMath.alpha(0xFFA991F7, 0.5f) == 0x80A991F7, "transparency keeps the colour");
        System.out.println("PASS motion " + n + " checks");
    }
}
