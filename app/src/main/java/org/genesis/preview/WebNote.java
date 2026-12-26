package org.genesis.preview;

import android.annotation.SuppressLint;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

/** Update 78: a short message at the lower edge of one of her full-screen windows. A toast shows only two lines on newer phones; this one can be read to its end, and a tap takes it away. */
final class WebNote {
    private static final String TAG = "gen-web-note";
    private WebNote() {}

    @SuppressLint("ClickableViewAccessibility")
    static boolean show(Dialog d, String text) {
        ViewGroup root = d == null || d.getWindow() == null ? null : d.getWindow().findViewById(android.R.id.content); if (root == null) return false;
        View old = root.findViewWithTag(TAG); if (old != null) root.removeView(old);
        Motion.Look look = CreateStudio.WINDOW; float dp = root.getResources().getDisplayMetrics().density; final TextView t = new TextView(root.getContext()); t.setTag(TAG);
        t.setText(text); t.setTextSize(14); t.setTextColor(look.text); t.setLineSpacing(2 * dp, 1f); int side = Math.round(16 * dp), high = Math.round(13 * dp); t.setPadding(side, high, side, high); t.setElevation(6 * dp); t.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        GradientDrawable g = new GradientDrawable(); g.setColor(look.raised); g.setCornerRadius(16 * dp); g.setStroke(Math.max(1, Math.round(dp)), look.edge); t.setBackground(g);
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL); int m = Math.round(14 * dp); p.setMargins(m, m, m, m + (root.getChildCount() > 0 ? root.getChildAt(0).getPaddingBottom() : 0));
        root.addView(t, p);
        final Runnable leave = () -> { if (t.getParent() == null) return; t.animate().cancel(); t.animate().alpha(0f).translationY(12 * dp).setDuration(160).withEndAction(() -> { if (t.getParent() instanceof ViewGroup) ((ViewGroup) t.getParent()).removeView(t); }); };
        if (!Motion.off(root.getContext())) { t.setAlpha(0f); t.setTranslationY(22 * dp); t.animate().alpha(1f).translationY(0f).setDuration(220).setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f)); }
        t.setOnClickListener(v -> leave.run()); t.postDelayed(leave, 3200 + 60L * text.length());
        return true;
    }
}
