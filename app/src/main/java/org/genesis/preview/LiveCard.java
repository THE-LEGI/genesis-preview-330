package org.genesis.preview;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.text.TextUtils;
import android.transition.ChangeBounds;
import android.transition.TransitionManager;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Update 78: the weather as a card under her answer: now, and the next hours or the next seven days. A tap shows both; so the card stays
 * small enough that her words above it can still be seen. The values come from native_liveweather.
 * Every sign is drawn here with a few lines, so the card needs no pictures and fits the dark and the light look.
 */
final class LiveCard extends View {
    private static final class Hour { String at, sign; int temp, rain; boolean night; }
    private static final class Day { String name, sign; int low, high, rain; }

    private final Motion.Look k; private final float dp, sp; private final boolean de = "de".equals(Lang.code());
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG); private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG); private final Path path = new Path(), bite = new Path();
    private final String place, words, sun, note, sign; private final List<String> facts = new ArrayList<>(); private final boolean night; private final int temp; private final List<Hour> hours = new ArrayList<>(); private final List<Day> days = new ArrayList<>(); private final boolean ahead; private boolean all;
    private static final int NONE = -1;

    /** The card for the values, or null when they are none. */
    static LiveCard of(Context c, Motion.Look k, JSONObject card) {
        if (card == null || !"weather".equals(card.optString("kind")) || !card.has("temp") || card.isNull("temp")) return null;
        return new LiveCard(c, k, card);
    }

    private LiveCard(Context c, Motion.Look look, JSONObject o) {
        super(c); k = look; dp = c.getResources().getDisplayMetrics().density; sp = dp * Math.min(1.35f, Math.max(0.85f, c.getResources().getConfiguration().fontScale));
        place = o.optString("place"); words = o.optString("words"); sign = o.optString("sign"); night = o.optBoolean("night"); temp = o.optInt("temp"); note = o.optString("note");
        if (!o.isNull("feels")) facts.add((de ? "gefühlt " : "feels like ") + degrees(o.optInt("feels")));
        if (!o.isNull("wind")) facts.add("Wind " + o.optInt("wind") + " km/h");
        if (!o.isNull("humidity")) facts.add((de ? "Luftfeuchte " : "humidity ") + o.optInt("humidity") + " %");
        ahead = o.optBoolean("ahead"); sun = o.optString("up").isEmpty() || o.optString("down").isEmpty() ? "" : o.optString("up") + " – " + o.optString("down");
        JSONArray h = o.optJSONArray("hours"), d = o.optJSONArray("days");
        for (int i = 0; h != null && i < Math.min(12, h.length()); i++) { JSONObject x = h.optJSONObject(i); if (x == null) continue; Hour a = new Hour(); a.at = x.optString("at"); a.sign = x.optString("sign"); a.temp = x.optInt("temp"); a.rain = x.isNull("rain") ? NONE : x.optInt("rain"); a.night = x.optBoolean("night"); hours.add(a); }
        for (int i = 0; d != null && i < Math.min(7, d.length()); i++) { JSONObject x = d.optJSONObject(i); if (x == null) continue; Day a = new Day(); a.name = x.optString("name"); a.sign = x.optString("sign"); a.low = x.optInt("low"); a.high = Math.max(a.low, x.optInt("high")); a.rain = x.isNull("rain") ? NONE : x.optInt("rain"); days.add(a); }
        setBackground(Cards.touch(c, k, k.surface, Cards.CARD)); setContentDescription(spoken()); if (!folds()) return;
        setOnClickListener(v -> unfold()); setAccessibilityDelegate(new AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) { super.onInitializeAccessibilityNodeInfo(host, info); info.addAction(new AccessibilityNodeInfo.AccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK, more())); }
        });
    }

    // ---- folding ----
    private boolean folds() { return !hours.isEmpty() && !days.isEmpty(); }
    private boolean showsHours() { return !hours.isEmpty() && (all || !ahead || days.isEmpty()); }
    private boolean showsDays() { return !days.isEmpty() && (all || ahead || hours.isEmpty()); }
    private String more() { return all ? (de ? "Weniger" : "Less") : ahead ? (de ? "Die nächsten Stunden" : "The next hours") : (de ? "Die nächsten Tage" : "The next days"); }
    private void unfold() {
        all = !all; if (!Motion.off(getContext()) && getParent() instanceof ViewGroup) TransitionManager.beginDelayedTransition((ViewGroup) getParent(), new ChangeBounds().setDuration(220).addTarget(this));
        requestLayout(); invalidate();
    }

    private static String degrees(int t) { return (t < 0 ? "−" + -t : String.valueOf(t)) + "°"; }

    /** What TalkBack reads: the same values in words. */
    private String spoken() {
        StringBuilder s = new StringBuilder(de ? "Wetterkarte für " : "Weather card for ").append(place).append(": ").append(temp).append(de ? " Grad, " : " degrees, ").append(words).append('.');
        for (String f : facts) s.append(' ').append(f.replace("°", de ? " Grad" : " degrees")).append('.');
        for (Day d : days) s.append(' ').append(d.name).append(": ").append(d.low).append(de ? " bis " : " to ").append(d.high).append(de ? " Grad" : " degrees").append(d.rain == NONE ? "" : (de ? ", Regen " : ", rain ") + d.rain + " %").append('.');
        return s.toString();
    }

    // ---- size ----
    private float pad() { return 16 * dp; }
    private float head() { return pad() + 18 * sp + 52 * sp + 20 * sp + (facts.isEmpty() ? 0 : 20 * sp) + 12 * dp; }
    private float strip() { return !showsHours() ? 0 : 12 * dp + 16 * sp + 6 * dp + 26 * dp + 20 * sp + 16 * sp + 10 * dp; }
    private float line() { return Math.max(34 * dp, 26 * sp); }
    private float list() { return !showsDays() ? 0 : 8 * dp + line() * days.size() + 4 * dp; }
    private float handle() { return folds() ? 26 * dp + 14 * sp : 0; }
    private float foot() { return 8 * dp + 16 * sp + 14 * dp; }
    @Override protected void onMeasure(int w, int h) { setMeasuredDimension(getDefaultSize(getSuggestedMinimumWidth(), w), Math.round(head() + strip() + list() + handle() + foot())); }

    // ---- drawing ----
    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), left = pad(), right = w - pad(), y = pad(), big = 68 * dp;
        sign(c, sign, night, right - big / 2, y + big / 2 + 2 * dp, big);
        float room = right - big - 8 * dp - left;
        say(c, place, left, y + 14 * sp, 14, k.soft, true, room); y += 18 * sp;
        text.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL)); text.setTextSize(46 * sp); text.setColor(k.text); text.setTextAlign(Paint.Align.LEFT); c.drawText(degrees(temp), left - 2 * dp, y + 42 * sp, text); y += 52 * sp;
        if (!words.isEmpty()) say(c, words.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + words.substring(1), left, y + 14 * sp, 16, k.text, false, right - left); y += 20 * sp;
        String line = ""; for (String f : facts) { String more = line.isEmpty() ? f : line + "  ·  " + f; if (width(more, 13) <= right - left) line = more; }      // what has no room is left out whole
        say(c, line, left, y + 14 * sp, 13, k.soft, false, right - left); y = head();
        float under = getHeight() - foot() - handle(); int whole = c.save(); c.clipRect(0, 0, w, under);                              // while the card grows, the end moves down over the days
        if (showsHours()) { rule(c, left, right, y); hours(c, left, right, y + 12 * dp); y += strip(); }
        if (showsDays()) { rule(c, left, right, y); days(c, left, right, y + 8 * dp); }
        c.restoreToCount(whole); rule(c, left, right, under); if (folds()) handle(c, left, right, under + handle() / 2 + 2 * dp); y = getHeight() - foot() + 8 * dp + 13 * sp;
        float end = right - width(note, 12);
        if (!sun.isEmpty() && left + 26 * dp + width(sun, 12) < end - 12 * dp) { horizon(c, left + 9 * dp, y - 4 * sp, 18 * dp); say(c, sun, left + 24 * dp, y, 12, k.soft, false, room); }
        say(c, note, Math.max(left, end), y, 12, k.soft, false, right - left);
    }

    private void rule(Canvas c, float a, float b, float y) { paint.setShader(null); paint.setStyle(Paint.Style.FILL); paint.setColor(k.edge); c.drawRect(a, y, b, y + Math.max(1, dp), paint); }
    private float width(String s, int size) { text.setTypeface(Typeface.DEFAULT); text.setTextSize(size * sp); return text.measureText(s); }
    private void say(Canvas c, String s, float x, float y, int size, int color, boolean medium, float room) {
        text.setTypeface(medium ? Cards.medium() : Typeface.DEFAULT); text.setTextSize(size * sp); text.setColor(color); text.setTextAlign(Paint.Align.LEFT);
        c.drawText(TextUtils.ellipsize(s, text, Math.max(0, room), TextUtils.TruncateAt.END).toString(), x, y, text);
    }
    private void put(Canvas c, String s, float x, float y, int size, int color, boolean medium, Paint.Align side) { text.setTypeface(medium ? Cards.medium() : Typeface.DEFAULT); text.setTextSize(size * sp); text.setColor(color); text.setTextAlign(side); c.drawText(s, x, y, text); }

    private void handle(Canvas c, float left, float right, float mid) {
        String s = more(); float arrow = 5 * dp, x = left; put(c, s, x, mid + 5 * sp, 14, k.accent, true, Paint.Align.LEFT); x += text.measureText(s) + 8 * dp + arrow;
        stroke(k.accent, 2 * dp); path.reset(); path.moveTo(x - arrow, mid + (all ? 2.5f : -2.5f) * dp); path.lineTo(x, mid + (all ? -2.5f : 2.5f) * dp); path.lineTo(x + arrow, mid + (all ? 2.5f : -2.5f) * dp); paint.setStrokeCap(Paint.Cap.ROUND); paint.setStrokeJoin(Paint.Join.ROUND); c.drawPath(path, paint);
    }

    private void hours(Canvas c, float left, float right, float top) {
        int n = Math.max(4, Math.min(hours.size(), (int) ((right - left) / Math.max(40 * dp, 36 * sp)))); n = Math.min(n, hours.size()); float step = (right - left) / n;
        for (int i = 0; i < n; i++) {
            Hour h = hours.get(i); float x = left + step * (i + 0.5f), y = top;
            put(c, h.at, x, y + 11 * sp, 12, k.soft, false, Paint.Align.CENTER); y += 16 * sp + 6 * dp;
            sign(c, h.sign, h.night, x, y + 13 * dp, 28 * dp); y += 26 * dp;
            put(c, degrees(h.temp), x, y + 16 * sp, 14, k.text, true, Paint.Align.CENTER); y += 20 * sp;
            if (h.rain >= 20) put(c, h.rain + " %", x, y + 12 * sp, 11, water(), false, Paint.Align.CENTER);
        }
    }

    private void days(Canvas c, float left, float right, float top) {
        int least = Integer.MAX_VALUE, most = Integer.MIN_VALUE; for (Day d : days) { least = Math.min(least, d.low); most = Math.max(most, d.high); }
        float name = 0; for (Day d : days) name = Math.max(name, width(d.name, 14)); float signAt = left + name + 12 * dp + 13 * dp, rainAt = signAt + 13 * dp + 8 * dp, lowAt = rainAt + 38 * sp + 30 * sp, highAt = right - 30 * sp;
        float a = lowAt + 8 * dp, b = Math.max(a + 12 * dp, highAt - 4 * dp), all = Math.max(1, most - least);
        for (int i = 0; i < days.size(); i++) {
            Day d = days.get(i); float mid = top + line() * (i + 0.5f), base = mid + 5 * sp;
            put(c, d.name, left, base, 14, k.text, i == 0, Paint.Align.LEFT); sign(c, d.sign, false, signAt, mid, 26 * dp);
            if (d.rain >= 20) put(c, d.rain + " %", rainAt, base - sp, 12, water(), false, Paint.Align.LEFT);
            put(c, degrees(d.low), lowAt, base, 14, k.soft, false, Paint.Align.RIGHT); put(c, degrees(d.high), right, base, 14, k.text, true, Paint.Align.RIGHT);
            float r = 2.5f * dp, from = a + (b - a) * (d.low - least) / all, to = Math.max(from + 2 * r, a + (b - a) * (d.high - least) / all);
            paint.setStyle(Paint.Style.FILL); paint.setShader(null); paint.setColor(k.edge); c.drawRoundRect(a, mid - r, b, mid + r, r, r, paint);
            paint.setColor(0xFFFFFFFF); paint.setShader(new LinearGradient(from, 0, Math.max(from + 1, to), 0, warmth(d.low), warmth(d.high), Shader.TileMode.CLAMP)); c.drawRoundRect(from, mid - r, Math.min(to, b), mid + r, r, r, paint); paint.setShader(null);
        }
    }

    // ---- colours ----
    private int water() { return k.light ? 0xFF1F6FC4 : 0xFF6DB3FF; }
    private int cloudy() { return k.light ? 0xFF93A0B3 : 0xFFC3CBD8; }
    private int gold() { return k.light ? 0xFFF0A20A : 0xFFFFC84A; }
    private int moon() { return k.light ? 0xFFB98F1E : 0xFFF1DC93; }
    private static final int[] HEAT_AT = {-10, 0, 10, 20, 30}, HEAT = {0xFF6F8DFF, 0xFF5FB4FF, 0xFF58C7A0, 0xFFFFBE3D, 0xFFFF6B3D};
    private static int warmth(int t) {
        if (t <= HEAT_AT[0]) return HEAT[0];
        for (int i = 1; i < HEAT.length; i++) if (t <= HEAT_AT[i]) return MotionMath.mixColor(HEAT[i - 1], HEAT[i], (t - HEAT_AT[i - 1]) / (float) (HEAT_AT[i] - HEAT_AT[i - 1]));
        return HEAT[HEAT.length - 1];
    }

    // ---- signs ----
    private void sign(Canvas c, String what, boolean dark, float x, float y, float s) {
        paint.setShader(null); paint.setStrokeCap(Paint.Cap.ROUND);
        switch (what) {
            case "sun": if (dark) crescent(c, x, y, s * 0.36f); else rays(c, x, y, s, false); break;
            case "partly": if (dark) crescent(c, x + s * 0.16f, y - s * 0.16f, s * 0.24f); else rays(c, x + s * 0.17f, y - s * 0.15f, s * 0.68f, true); cloud(c, x - s * 0.07f, y + s * 0.12f, s * 0.74f, cloudy(), true); break;
            case "cloud": cloud(c, x, y, s * 0.88f, cloudy(), false); break;
            case "fog": cloud(c, x, y - s * 0.12f, s * 0.74f, cloudy(), false); stroke(cloudy(), s * 0.07f); c.drawLine(x - s * 0.34f, y + s * 0.24f, x + s * 0.24f, y + s * 0.24f, paint); c.drawLine(x - s * 0.2f, y + s * 0.38f, x + s * 0.36f, y + s * 0.38f, paint); break;
            case "drizzle": cloud(c, x, y - s * 0.12f, s * 0.8f, cloudy(), false); drop(c, x - s * 0.13f, y + s * 0.26f, s * 0.1f); drop(c, x + s * 0.15f, y + s * 0.32f, s * 0.1f); break;
            case "rain": cloud(c, x, y - s * 0.12f, s * 0.8f, cloudy(), false); drop(c, x - s * 0.21f, y + s * 0.27f, s * 0.17f); drop(c, x + s * 0.02f, y + s * 0.32f, s * 0.17f); drop(c, x + s * 0.25f, y + s * 0.27f, s * 0.17f); break;
            case "sleet": cloud(c, x, y - s * 0.12f, s * 0.8f, cloudy(), false); drop(c, x - s * 0.15f, y + s * 0.29f, s * 0.17f); flake(c, x + s * 0.17f, y + s * 0.31f, s * 0.1f); break;
            case "snow": cloud(c, x, y - s * 0.12f, s * 0.8f, cloudy(), false); flake(c, x - s * 0.22f, y + s * 0.27f, s * 0.09f); flake(c, x + s * 0.02f, y + s * 0.36f, s * 0.09f); flake(c, x + s * 0.25f, y + s * 0.26f, s * 0.09f); break;
            case "storm": cloud(c, x, y - s * 0.12f, s * 0.8f, cloudy(), false); bolt(c, x, y + s * 0.2f, s * 0.52f); break;
            default: stroke(k.soft, s * 0.06f); c.drawLine(x - s * 0.12f, y, x + s * 0.12f, y, paint);                       // the service named no weather
        }
    }
    private void stroke(int color, float wide) { paint.setStyle(Paint.Style.STROKE); paint.setColor(color); paint.setStrokeWidth(wide); }
    private void fill(int color) { paint.setStyle(Paint.Style.FILL); paint.setColor(color); }
    private void rays(Canvas c, float x, float y, float s, boolean covered) {
        fill(gold()); c.drawCircle(x, y, s * 0.23f, paint); stroke(gold(), s * 0.07f);
        for (int i = 0; i < 8; i++) if (!covered || i < 2 || i > 4) { double a = Math.PI * i / 4; float ux = (float) Math.cos(a), uy = (float) Math.sin(a); c.drawLine(x + ux * s * 0.34f, y + uy * s * 0.34f, x + ux * s * 0.44f, y + uy * s * 0.44f, paint); }
    }
    private void crescent(Canvas c, float x, float y, float r) {
        path.reset(); path.addCircle(x, y, r, Path.Direction.CW); bite.reset(); bite.addCircle(x + r * 0.52f, y - r * 0.34f, r * 0.86f, Path.Direction.CW); path.op(bite, Path.Op.DIFFERENCE); fill(moon()); c.drawPath(path, paint);
    }
    /** apart: a thin gap in the colour of the card around the cloud, so that it stands in front of the sun. */
    private void cloud(Canvas c, float x, float y, float w, int color, boolean apart) {
        path.reset(); path.setFillType(Path.FillType.WINDING); path.addCircle(x - w * 0.27f, y + w * 0.08f, w * 0.19f, Path.Direction.CW); path.addCircle(x - w * 0.03f, y - w * 0.07f, w * 0.26f, Path.Direction.CW); path.addCircle(x + w * 0.26f, y + w * 0.06f, w * 0.21f, Path.Direction.CW); path.addRoundRect(x - w * 0.46f, y + w * 0.02f, x + w * 0.47f, y + w * 0.27f, w * 0.125f, w * 0.125f, Path.Direction.CW);
        if (apart) { stroke(k.surface, w * 0.12f); c.drawPath(path, paint); }
        fill(color); c.drawPath(path, paint);
    }
    private void drop(Canvas c, float x, float y, float length) { stroke(water(), length * 0.38f); c.drawLine(x + length * 0.22f, y - length * 0.5f, x - length * 0.22f, y + length * 0.5f, paint); }
    private void flake(Canvas c, float x, float y, float r) { stroke(k.light ? 0xFF5B93CF : 0xFFE4F0FF, r * 0.42f); for (int i = 0; i < 3; i++) { double a = Math.PI * i / 3 + Math.PI / 6; float ux = (float) Math.cos(a) * r, uy = (float) Math.sin(a) * r; c.drawLine(x - ux, y - uy, x + ux, y + uy, paint); } }
    private void bolt(Canvas c, float x, float y, float h) {
        path.reset(); path.moveTo(x + h * 0.12f, y - h * 0.5f); path.lineTo(x - h * 0.28f, y + h * 0.08f); path.lineTo(x - h * 0.02f, y + h * 0.08f); path.lineTo(x - h * 0.12f, y + h * 0.5f); path.lineTo(x + h * 0.28f, y - h * 0.12f); path.lineTo(x + h * 0.02f, y - h * 0.12f); path.close();
        stroke(k.surface, h * 0.16f); paint.setStrokeJoin(Paint.Join.ROUND); c.drawPath(path, paint); fill(gold()); c.drawPath(path, paint);
    }
    private void horizon(Canvas c, float x, float y, float s) {
        stroke(k.soft, s * 0.09f); c.drawLine(x - s * 0.5f, y + s * 0.22f, x + s * 0.5f, y + s * 0.22f, paint); path.reset(); path.addArc(x - s * 0.26f, y - s * 0.04f, x + s * 0.26f, y + s * 0.48f, 180, 180); c.drawPath(path, paint);
        for (int i = 1; i < 4; i++) { double a = Math.PI * (1 + i / 4.0); float ux = (float) Math.cos(a), uy = (float) Math.sin(a), top = y + s * 0.22f; c.drawLine(x + ux * s * 0.4f, top + uy * s * 0.4f, x + ux * s * 0.5f, top + uy * s * 0.5f, paint); }
    }
}
