package com.ratul.cameras.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** A settings line in the Google TV style: the whole row turns white when the remote is on it. */
public class SettingRow extends LinearLayout {
    private final TextView title;
    private final TextView subtitle;
    private final ImageView icon;
    private final Toggle toggle;
    private boolean checked;

    public SettingRow(Context c, int iconRes, String titleText, String subtitleText, boolean isToggle) {
        super(c);
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setFocusable(true);
        setClickable(true);
        int ph = Ui.dp(c, 20);
        int pv = Ui.dp(c, 14);
        setPadding(ph, pv, ph, pv);
        setMinimumHeight(Ui.dp(c, 64));

        icon = new ImageView(c);
        if (iconRes != 0) {
            icon.setImageResource(iconRes);
            LayoutParams il = new LayoutParams(Ui.dp(c, 24), Ui.dp(c, 24));
            il.rightMargin = Ui.dp(c, 18);
            addView(icon, il);
        }

        LinearLayout texts = new LinearLayout(c);
        texts.setOrientation(VERTICAL);
        title = Ui.text(c, 17, Ui.ON_SURFACE, true);
        title.setText(titleText);
        texts.addView(title);
        subtitle = Ui.text(c, 14, Ui.ON_SURFACE_VARIANT, false);
        LayoutParams sl = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        sl.topMargin = Ui.dp(c, 6);
        texts.addView(subtitle, sl);
        setSubtitle(subtitleText);
        addView(texts, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        toggle = isToggle ? new Toggle(c) : null;
        if (toggle != null) {
            LayoutParams tl = new LayoutParams(Ui.dp(c, 44), Ui.dp(c, 26));
            tl.leftMargin = Ui.dp(c, 16);
            addView(toggle, tl);
        }
        apply(false);
    }

    public void setSubtitle(String s) {
        subtitle.setText(s == null ? "" : s);
        subtitle.setVisibility(s == null || s.length() == 0 ? GONE : VISIBLE);
    }

    public void setChecked(boolean on) {
        checked = on;
        if (toggle != null) toggle.invalidate();
    }

    public boolean isChecked() {
        return checked;
    }

    @Override
    protected void onFocusChanged(boolean focused, int direction, Rect previous) {
        super.onFocusChanged(focused, direction, previous);
        apply(focused);
        Ui.focusScale(this, focused, 1.02f);
    }

    private void apply(boolean focused) {
        setBackground(Ui.rounded(focused ? Ui.FOCUS : Ui.SURFACE, Ui.dp(getContext(), 14)));
        title.setTextColor(focused ? Ui.ON_FOCUS : Ui.ON_SURFACE);
        subtitle.setTextColor(focused ? 0xFF46474F : Ui.ON_SURFACE_VARIANT);
        icon.setImageTintList(Ui.tint(focused ? Ui.ON_FOCUS : Ui.ON_SURFACE_VARIANT));
        setElevation(focused ? Ui.dp(getContext(), 6) : 0);
        if (toggle != null) toggle.invalidate();
    }

    /** Material 3 style switch, drawn by hand so it matches the row's focus colours. */
    private final class Toggle extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();

        Toggle(Context c) {
            super(c);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            boolean focused = SettingRow.this.isFocused();
            float w = getWidth();
            float h = getHeight();
            float stroke = Ui.dp(getContext(), 2);
            r.set(stroke / 2, stroke / 2, w - stroke / 2, h - stroke / 2);
            if (checked) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(focused ? 0xFF1F5FBF : Ui.PRIMARY);
                canvas.drawRoundRect(r, h / 2, h / 2, paint);
                paint.setColor(focused ? 0xFFFFFFFF : 0xFF062E6F);
                float rad = h / 2 - Ui.dp(getContext(), 5);
                canvas.drawCircle(w - h / 2, h / 2, rad, paint);
            } else {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(focused ? 0xFFE0E1E6 : Ui.SURFACE_HIGHEST);
                canvas.drawRoundRect(r, h / 2, h / 2, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(stroke);
                paint.setColor(focused ? 0xFF5E5F66 : 0xFF8E9099);
                canvas.drawRoundRect(r, h / 2, h / 2, paint);
                paint.setStyle(Paint.Style.FILL);
                float rad = h / 2 - Ui.dp(getContext(), 8);
                canvas.drawCircle(h / 2, h / 2, rad, paint);
            }
        }
    }
}
