package com.ratul.cameras.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.TextView;

/** Colours, type and motion shared by every screen. Dark Material 3 tones tuned for TVs. */
public final class Ui {
    private Ui() {}

    public static final int BACKGROUND = 0xFF0F1013;
    public static final int SURFACE = 0xFF1B1C20;
    public static final int SURFACE_HIGH = 0xFF26272C;
    public static final int SURFACE_HIGHEST = 0xFF303137;
    public static final int ON_SURFACE = 0xFFE4E4E9;
    public static final int ON_SURFACE_VARIANT = 0xFFA6A8B1;
    public static final int OUTLINE = 0xFF45464D;
    public static final int FOCUS = 0xFFF1F2F6;     // focused containers turn near-white
    public static final int ON_FOCUS = 0xFF16171B;
    public static final int PRIMARY = 0xFFA8C7FA;
    public static final int LIVE = 0xFF6DD58C;
    public static final int WARNING = 0xFFF5C26B;
    public static final int ERROR = 0xFFF2B8B5;
    public static final int ERROR_STRONG = 0xFFE5534B;

    public static final long FOCUS_ANIM_MS = 150;

    public static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                c.getResources().getDisplayMetrics()));
    }

    public static Typeface medium() {
        return Typeface.create("sans-serif-medium", Typeface.NORMAL);
    }

    public static Typeface regular() {
        return Typeface.create("sans-serif", Typeface.NORMAL);
    }

    public static TextView text(Context c, float sp, int color, boolean medium) {
        TextView t = new TextView(c);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(medium ? medium() : regular());
        t.setIncludeFontPadding(false);
        return t;
    }

    public static GradientDrawable rounded(int color, float radiusPx) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radiusPx);
        return d;
    }

    public static GradientDrawable roundedStroke(int fill, int stroke, int strokePx, float radiusPx) {
        GradientDrawable d = rounded(fill, radiusPx);
        d.setStroke(strokePx, stroke);
        return d;
    }

    /** The gentle grow-on-focus used across Google TV. */
    public static void focusScale(View v, boolean focused, float scale) {
        v.animate().cancel();
        v.animate()
                .scaleX(focused ? scale : 1f)
                .scaleY(focused ? scale : 1f)
                .setDuration(FOCUS_ANIM_MS)
                .setInterpolator(new DecelerateInterpolator())
                .start();
    }

    public static ColorStateList tint(int color) {
        return ColorStateList.valueOf(color);
    }
}
