package com.ratul.cameras.ui;

import android.content.Context;
import android.graphics.Rect;
import android.widget.ImageView;

/** Round icon button for the top bar. */
public class IconButton extends ImageView {

    public IconButton(Context c, int iconRes, String description) {
        super(c);
        setImageResource(iconRes);
        setContentDescription(description);
        setScaleType(ScaleType.CENTER_INSIDE);
        int p = Ui.dp(c, 11);
        setPadding(p, p, p, p);
        setFocusable(true);
        setClickable(true);
        apply(false);
    }

    @Override
    protected void onFocusChanged(boolean focused, int direction, Rect previous) {
        super.onFocusChanged(focused, direction, previous);
        apply(focused);
        Ui.focusScale(this, focused, 1.1f);
    }

    private void apply(boolean focused) {
        setBackground(Ui.rounded(focused ? Ui.FOCUS : 0x00000000, Ui.dp(getContext(), 24)));
        setImageTintList(Ui.tint(focused ? Ui.ON_FOCUS : Ui.ON_SURFACE_VARIANT));
        setElevation(focused ? Ui.dp(getContext(), 6) : 0);
    }
}
