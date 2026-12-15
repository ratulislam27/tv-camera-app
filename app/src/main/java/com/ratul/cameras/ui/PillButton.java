package com.ratul.cameras.ui;

import android.content.Context;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.widget.TextView;

/** Rounded TV button: quiet when idle, white when focused. */
public class PillButton extends TextView {
    private int idleFill = Ui.SURFACE_HIGHEST;
    private int idleText = Ui.ON_SURFACE;
    private int focusFill = Ui.FOCUS;
    private int focusText = Ui.ON_FOCUS;
    private Drawable icon;

    public PillButton(Context c, String label) {
        super(c);
        setText(label);
        setTextSize(16);
        setTypeface(Ui.medium());
        setGravity(Gravity.CENTER);
        setIncludeFontPadding(false);
        setFocusable(true);
        setClickable(true);
        setSingleLine(true);
        int h = Ui.dp(c, 22);
        setPadding(h, 0, h, 0);
        setMinHeight(Ui.dp(c, 48));
        setMinimumHeight(Ui.dp(c, 48));
        setCompoundDrawablePadding(Ui.dp(c, 10));
        apply(false);
    }

    /** A button that warns: turns red when focused. */
    public PillButton danger() {
        focusFill = Ui.ERROR_STRONG;
        focusText = 0xFFFFFFFF;
        apply(isFocused());
        return this;
    }

    public PillButton withIcon(Drawable d) {
        icon = d == null ? null : d.mutate();
        if (icon != null) {
            int s = Ui.dp(getContext(), 20);
            icon.setBounds(0, 0, s, s);
        }
        setCompoundDrawables(icon, null, null, null);
        apply(isFocused());
        return this;
    }

    @Override
    protected void onFocusChanged(boolean focused, int direction, Rect previous) {
        super.onFocusChanged(focused, direction, previous);
        apply(focused);
        Ui.focusScale(this, focused, 1.06f);
    }

    private void apply(boolean focused) {
        setBackground(Ui.rounded(focused ? focusFill : idleFill, Ui.dp(getContext(), 24)));
        int tc = focused ? focusText : idleText;
        setTextColor(tc);
        if (icon != null) icon.setTint(tc);
        setElevation(focused ? Ui.dp(getContext(), 6) : 0);
    }
}
