package org.genesis.preview;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Dialog;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.os.SystemClock;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

/**
 * Update 78: the pages of a document as they look, large. Two fingers or a double tap make a page larger; then the part in view is drawn again, so that small
 * print stays sharp. A push sideways shows the next page. A place Gen has named is marked.
 */
final class PaperSheet {
    private PaperSheet() {}

    /** Where the pages come from. */
    interface Book {
        int count();
        String name(int page);
        /** Height of a page for a width of 1. */
        float shape(int page);
        /** Draws a page into the picture and says on the main thread whether that worked. The matrix turns the page, which is 1000 wide, into points of the picture. "still" is asked just before. */
        void draw(int page, Bitmap into, Matrix at, GalleryRules.Reader.Wish still, java.util.function.Consumer<Boolean> done);
    }

    /** @param box the place to mark in thousandths of the page, or null */
    static void open(Activity a, Motion.Look k, Book book, int page, int[] box) {
        if (a.isFinishing()) return; final Dialog d = new Dialog(a, android.R.style.Theme_DeviceDefault_NoActionBar); final Frame f = new Frame(a, d, k, book, Math.max(0, Math.min(book.count() - 1, page)), box);
        d.setContentView(f); MusicScreen.insets(f); Window w = d.getWindow(); if (w != null) { w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT); w.setBackgroundDrawable(new ColorDrawable(f.ground)); }
        Viewer.immerse(w); Viewer.track(d, true); d.setOnDismissListener(x -> { Viewer.track(d, false); f.sheet.end(); }); Origin.page(d); d.show();
    }

    @SuppressLint("ViewConstructor")
    static final class Frame extends FrameLayout {
        final int ground; final Sheet sheet; private final Book book; private final TextView name; private final ImageView before, after; private final SeekBar bar;
        Frame(Activity a, Dialog d, Motion.Look k, Book book, int page, int[] box) {
            super(a); this.book = book; ground = k.light ? 0xFFDEDBE6 : 0xFF000000; setBackgroundColor(ground); LinearLayout all = new LinearLayout(a); all.setOrientation(LinearLayout.VERTICAL); addView(all, new LayoutParams(-1, -1));
            LinearLayout top = new LinearLayout(a); top.setGravity(Gravity.CENTER_VERTICAL); top.setPadding(px(4), 0, px(16), 0); all.addView(top, new LinearLayout.LayoutParams(-1, px(56))); top.addView(key(a, k, R.drawable.ic_arrow_left, Lang.t("Back", "Zurück"), v -> d.dismiss()), new LinearLayout.LayoutParams(px(48), px(48)));
            name = Cards.text(a, "", 17, k.text); name.setTypeface(Cards.medium()); name.setSingleLine(true); name.setEllipsize(android.text.TextUtils.TruncateAt.END); name.setPadding(px(4), 0, 0, 0); name.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE); top.addView(name, new LinearLayout.LayoutParams(0, -2, 1f));
            sheet = new Sheet(this, k, book, page, box); all.addView(sheet, new LinearLayout.LayoutParams(-1, 0, 1f)); LinearLayout low = new LinearLayout(a); low.setGravity(Gravity.CENTER_VERTICAL); low.setPadding(px(8), px(4), px(8), px(4)); if (book.count() > 1) all.addView(low, new LinearLayout.LayoutParams(-1, px(56)));
            before = key(a, k, R.drawable.ic_arrow_left, Lang.t("The page before", "Seite davor"), v -> sheet.go(sheet.page - 1)); after = key(a, k, R.drawable.ic_arrow_left, Lang.t("The next page", "Nächste Seite"), v -> sheet.go(sheet.page + 1)); after.setRotation(180);
            bar = new SeekBar(a); bar.setMax(book.count() - 1); bar.setProgressTintList(android.content.res.ColorStateList.valueOf(k.accent)); bar.setThumbTintList(android.content.res.ColorStateList.valueOf(k.accent)); bar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(k.soft)); bar.setContentDescription(Lang.t("Go to page", "Zu Seite")); bar.setVisibility(book.count() > 2 ? VISIBLE : INVISIBLE);
            low.addView(before, new LinearLayout.LayoutParams(px(48), px(48))); low.addView(bar, new LinearLayout.LayoutParams(0, px(48), 1f)); low.addView(after, new LinearLayout.LayoutParams(px(48), px(48)));
            bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() { @Override public void onProgressChanged(SeekBar b, int at, boolean user) { if (user) say(at); } @Override public void onStartTrackingTouch(SeekBar b) {} @Override public void onStopTrackingTouch(SeekBar b) { sheet.go(b.getProgress()); } }); show(page);
        }
        private int px(float dp) { return Cards.px(getContext(), dp); }
        private ImageView key(Activity a, Motion.Look k, int icon, String says, OnClickListener tap) { ImageView v = Icons.view(a, icon, k.text, Icons.BIG); v.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES); v.setContentDescription(says); v.setBackground(Cards.touch(a, k, 0, 24)); v.setFocusable(true); v.setOnClickListener(tap); return v; }
        private void say(int page) { name.setText(book.count() > 1 ? book.name(page) + Lang.t(" of ", " von ") + book.count() : book.name(page)); }
        void show(int page) { say(page); bar.setProgress(page); before.setEnabled(page > 0); before.setAlpha(page > 0 ? 1f : 0.35f); after.setEnabled(page + 1 < book.count()); after.setAlpha(page + 1 < book.count() ? 1f : 0.35f); }
    }

    /** One page that is made larger and moved with the fingers, and its neighbours while it is pushed aside. */
    @SuppressLint("ViewConstructor")
    static final class Sheet extends View {
        private static final float MOST = 8f; private final Frame f; private final Motion.Look k; private final Book book; private final float d; private int[] box; private int boxPage; int page; private boolean gone;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG); private final Matrix at = new Matrix(); private final RectF to = new RectF();
        /** The whole pages: the one before, this one, the next one · the part in view, drawn again, and the zoom and place it was drawn for. */
        private final Bitmap[] whole = new Bitmap[3]; private final int[] of = {-1, -1, -1}, failed = {-1}; private Bitmap sharp, spare; private float sz, sx, sy; private int asked;
        /** Zoom and place, measured from the middle of the window. A glide moves all three together. */
        private float zoom = 1f, x, y, z0, x0, y0, z1, x1, y1, glide = 1f, wide, high, flung; private int drag;
        private final MotionMath.Spring push = new MotionMath.Spring(0f, 21f, 1f, 0.4f); private final Motion.Loop loop = new Motion.Loop(this, this::step); private final ScaleGestureDetector pinch; private final GestureDetector moves; private final Runnable again = this::sharpen;

        Sheet(Frame f, Motion.Look k, Book book, int page, int[] box) {
            super(f.getContext()); this.f = f; this.k = k; this.book = book; this.page = boxPage = page; this.box = box; d = getResources().getDisplayMetrics().density; setFocusable(true); setClickable(true); if (Build.VERSION.SDK_INT >= 26) setDefaultFocusHighlightEnabled(false); describe();
            pinch = new ScaleGestureDetector(getContext(), new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override public boolean onScale(ScaleGestureDetector g) {
                    if (drag != 0) return true; float z = Math.max(1f, Math.min(MOST, zoom * g.getScaleFactor())), r = z / zoom, px = g.getFocusX() - getWidth() / 2f, py = g.getFocusY() - getHeight() / 2f; zoom = z; x = px - (px - x) * r; y = py - (py - y) * r; glide = 1f; moved(); return true;      // the place under the fingers stays under them
                }
            });
            moves = new GestureDetector(getContext(), new GestureDetector.SimpleOnGestureListener() {
                @Override public boolean onDown(MotionEvent e) { return true; }
                @Override public boolean onDoubleTap(MotionEvent e) { if (drag != 0) return false; if (zoom > 1.01f) glideTo(1f, 0f, 0f); else glideTo(2.5f, (getWidth() / 2f - e.getX()) * 1.5f, (getHeight() / 2f - e.getY()) * 1.5f); return true; }
                @Override public boolean onScroll(MotionEvent a, MotionEvent b, float dx, float dy) {
                    if (zoom > 1.01f) { glide = 1f; x -= dx; y -= dy; moved(); return true; } if (b.getPointerCount() > 1) return true; if (drag == 0 && Math.abs(dx) > Math.abs(dy)) drag = 1;
                    if (drag == 1) { float next = push.at - dx; push.jump(push.at - dx * (next > 0 && page == 0 || next < 0 && page + 1 >= Sheet.this.book.count() ? 0.35f : 1f)); invalidate(); } return true;
                }
                @Override public boolean onFling(MotionEvent a, MotionEvent b, float vx, float vy) {
                    flung = drag == 1 ? vx : 0f; if (zoom > 1.01f && drag == 0) { size(); glide(zoom, x + vx * 0.18f, y + vy * 0.18f); } return true;
                }
            });
        }
        private void describe() { setContentDescription(Lang.t("Picture of ", "Bild von ") + book.name(page)); }
        void end() { gone = true; removeCallbacks(again); loop.stop(); }

        // ------------------------------------------------------------------------------------ pages and pictures

        /** Shows this page as a whole. */
        void go(int to) { to = Math.max(0, Math.min(book.count() - 1, to)); if (to == page) return; page = to; if (page != boxPage) box = null; zoom = 1f; x = y = 0f; glide = 1f; sharp = null; asked++; describe(); f.show(page); pages(); invalidate(); }
        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh); for (int i = 0; i < 3; i++) { whole[i] = null; of[i] = -1; } sharp = spare = null; hold(); pages();
            if (box != null && ow == 0 && w > 0) { size(); float z = Math.max(1f, Math.min(2.6f, 0.92f * w / Math.max(1f, (box[2] - box[0]) / 1000f * wide))); glide(z, wide * z * (0.5f - (box[0] + box[2]) / 2000f), high * z * (0.5f - (box[1] + box[3]) / 2000f)); }
        }
        private float fit(int n) { float s = book.shape(n); return Math.min(getWidth() - 16 * d, (getHeight() - 8 * d) / s); }
        private void size() { wide = fit(page); high = wide * book.shape(page); }
        /** Keeps the pictures of this page and its neighbours and asks for the ones that are missing, this page first. */
        private void pages() {
            if (getWidth() == 0 || getHeight() == 0) return; Bitmap[] had = whole.clone(); int[] were = of.clone(); for (int i = 0; i < 3; i++) { int n = page + i - 1; whole[i] = null; of[i] = -1; for (int j = 0; j < 3; j++) if (were[j] == n && had[j] != null) { whole[i] = had[j]; of[i] = n; } }
            for (int i : new int[]{1, 2, 0}) { int n = page + i - 1; if (n >= 0 && n < book.count() && of[i] != n) ask(n); }
        }
        private void ask(final int n) {
            float w = fit(n); final Bitmap b; try { b = Bitmap.createBitmap(Math.max(1, Math.round(w)), Math.max(1, Math.round(w * book.shape(n))), Bitmap.Config.ARGB_8888); } catch (OutOfMemoryError e) { return; } b.eraseColor(Color.WHITE); Matrix m = new Matrix(); m.setScale(w / 1000f, w / 1000f);
            book.draw(n, b, m, () -> !gone && Math.abs(n - page) <= 1, good -> { if (gone || Math.abs(n - page) > 1) return; if (good) { whole[n - page + 1] = b; of[n - page + 1] = n; } else if (n == page) failed[0] = n; invalidate(); });
        }
        /** Something has moved: the sharp part is drawn anew as soon as it rests. */
        private void moved() { hold(); invalidate(); removeCallbacks(again); postDelayed(again, 140); }
        private void sharpen() {
            if (gone || zoom < 1.05f || getWidth() == 0 || glide < 1f || drag != 0) { if (zoom < 1.05f) sharp = null; return; } final int turn = ++asked, n = page; final float z = zoom, ox = x, oy = y; final Bitmap b; size();
            try { b = spare != null ? spare : Bitmap.createBitmap(getWidth(), getHeight(), Bitmap.Config.ARGB_8888); } catch (OutOfMemoryError e) { return; } spare = null; b.eraseColor(0); place(at, z, ox, oy); to.set(0, 0, 1000, 1000 * high / wide); at.mapRect(to); paint.setColor(Color.WHITE); new Canvas(b).drawRect(to, paint);
            book.draw(n, b, new Matrix(at), () -> !gone && turn == asked, good -> { if (gone || turn != asked || !good) { spare = b; return; } spare = sharp; sharp = b; sz = z; sx = ox; sy = oy; invalidate(); });
        }
        /** Points of the page to points of the window. */
        private void place(Matrix m, float z, float ox, float oy) { m.setScale(wide * z / 1000f, wide * z / 1000f); m.postTranslate(getWidth() / 2f + ox - wide * z / 2f, getHeight() / 2f + oy - high * z / 2f); }

        // ------------------------------------------------------------------------------------ fingers

        private boolean step(float s) {
            boolean more = push.step(s); if (glide < 1f) { glide = Math.min(1f, glide + s / 0.28f); float t = MotionMath.easeOut(glide); zoom = MotionMath.mix(z0, z1, t); x = MotionMath.mix(x0, x1, t); y = MotionMath.mix(y0, y1, t); if (glide < 1f) more = true; else moved(); } invalidate(); return more;
        }
        private void glideTo(float z, float nx, float ny) { size(); glide(z, nx, ny); }
        private void glide(float z, float nx, float ny) { z0 = zoom; x0 = x; y0 = y; z1 = z; x1 = GalleryRules.hold(nx, wide * z, getWidth()); y1 = GalleryRules.hold(ny, high * z, getHeight()); if (Motion.off(getContext())) { zoom = z1; x = x1; y = y1; glide = 1f; moved(); return; } glide = 0f; loop.start(); }
        private void hold() { size(); x = GalleryRules.hold(x, wide * zoom, getWidth()); y = GalleryRules.hold(y, high * zoom, getHeight()); }
        @SuppressLint("ClickableViewAccessibility")      // TalkBack turns the page with its own scroll actions
        @Override public boolean onTouchEvent(MotionEvent e) {
            int what = e.getActionMasked(); if (what == MotionEvent.ACTION_DOWN) { flung = 0f; drag = 0; glide = 1f; if (push.moving()) { push.jump(push.at); drag = 1; } } pinch.onTouchEvent(e); moves.onTouchEvent(e);
            if (what == MotionEvent.ACTION_UP || what == MotionEvent.ACTION_CANCEL) { if (drag == 1) release(what == MotionEvent.ACTION_CANCEL); else if (glide >= 1f) moved(); drag = 0; } return true;
        }
        private void release(boolean stopped) {
            int by = stopped ? 0 : GalleryRules.turn(push.at, getWidth(), flung, 420 * d); if (page + by < 0 || page + by >= book.count()) by = 0; float from = push.at; if (by != 0) { go(page + by); from += by * (getWidth() + 24 * d); }
            push.jump(from); if (Motion.off(getContext())) push.jump(0f); else { push.go(0f); push.speed = by == 0 ? 0f : MotionMath.clamp(flung, -6000 * d, 6000 * d); } loop.start(); invalidate();
        }
        @Override public boolean onKeyDown(int code, android.view.KeyEvent e) { int by = code == android.view.KeyEvent.KEYCODE_DPAD_RIGHT || code == android.view.KeyEvent.KEYCODE_PAGE_DOWN ? 1 : code == android.view.KeyEvent.KEYCODE_DPAD_LEFT || code == android.view.KeyEvent.KEYCODE_PAGE_UP ? -1 : 0; if (by == 0) return super.onKeyDown(code, e); go(page + by); return true; }
        @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info); info.setScrollable(book.count() > 1); if (page + 1 < book.count()) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD); if (page > 0) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
        }
        @Override public boolean performAccessibilityAction(int what, android.os.Bundle args) { int by = what == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD ? 1 : what == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD ? -1 : 0; if (by == 0) return super.performAccessibilityAction(what, args); go(page + by); return true; }

        // ------------------------------------------------------------------------------------ drawing

        @Override protected void onDraw(Canvas c) {
            if (getWidth() == 0) return; float side = push.at, step = getWidth() + 24 * d; if (side > 0 && page > 0) whole(c, 0, side - step, 1f, 0, 0); if (side < 0 && page + 1 < book.count()) whole(c, 2, side + step, 1f, 0, 0); whole(c, 1, side, zoom, x, y);
            if (sharp != null && side == 0f && zoom > 1.02f) { float r = zoom / sz; at.setScale(r, r); at.postTranslate(getWidth() / 2f + x - (getWidth() / 2f + sx) * r, getHeight() / 2f + y - (getHeight() / 2f + sy) * r); paint.setColor(Color.WHITE); c.drawBitmap(sharp, at, paint); }
            if (box != null && page == boxPage) {      // the place she has named
                size(); place(at, zoom, x + side, y); float tall = high / wide; to.set(box[0] - 8, box[1] * tall - 6, box[2] + 8, box[3] * tall + 6); at.mapRect(to); paint.setColor(MotionMath.alpha(k.light ? k.accent : 0xFF6946B7, 0.20f)); c.drawRoundRect(to, 6 * d, 6 * d, paint);
                paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(2 * d); paint.setColor(0xFF6946B7); c.drawRoundRect(to, 6 * d, 6 * d, paint); paint.setStyle(Paint.Style.FILL);
            }
        }
        private void whole(Canvas c, int which, float side, float z, float ox, float oy) {
            int n = page + which - 1; float w = fit(n), h = w * book.shape(n); to.set(getWidth() / 2f + side + ox - w * z / 2f, getHeight() / 2f + oy - h * z / 2f, getWidth() / 2f + side + ox + w * z / 2f, getHeight() / 2f + oy + h * z / 2f); paint.setColor(Color.WHITE);
            if (whole[which] != null && of[which] == n) c.drawBitmap(whole[which], null, to, paint); else { c.drawRect(to, paint); if (failed[0] == n) { paint.setColor(0xFF514E61); paint.setTextAlign(Paint.Align.CENTER); paint.setTextSize(15 * getResources().getDisplayMetrics().scaledDensity); c.drawText(Lang.t("This page cannot be drawn.", "Diese Seite lässt sich nicht zeichnen."), to.centerX(), to.centerY(), paint); } }
        }
        @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); if (glide < 1f) loop.start(); }
    }
}
