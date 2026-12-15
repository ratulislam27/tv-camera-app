package com.ratul.cameras.ui;

import android.content.Context;
import android.graphics.Rect;
import android.text.InputType;
import android.view.Gravity;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/** A labelled text box. The box lights up with a blue outline when the remote is on it. */
public class TextField extends LinearLayout {
    public final EditText input;

    public TextField(Context c, String label, String hint, int inputType) {
        super(c);
        setOrientation(VERTICAL);
        TextView l = Ui.text(c, 13, Ui.ON_SURFACE_VARIANT, true);
        l.setText(label);
        LayoutParams ll = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        ll.leftMargin = Ui.dp(c, 4);
        ll.bottomMargin = Ui.dp(c, 8);
        addView(l, ll);

        input = new EditText(c) {
            @Override
            protected void onFocusChanged(boolean focused, int direction, Rect previous) {
                super.onFocusChanged(focused, direction, previous);
                style(this, focused);
            }
        };
        input.setHint(hint);
        input.setHintTextColor(0xFF6E7079);
        input.setTextColor(Ui.ON_SURFACE);
        input.setTextSize(18);
        input.setTypeface(Ui.regular());
        input.setSingleLine(true);
        input.setInputType(inputType);
        input.setImeOptions(EditorInfo.IME_ACTION_NEXT | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        input.setGravity(Gravity.CENTER_VERTICAL);
        int h = Ui.dp(c, 18);
        input.setPadding(h, 0, h, 0);
        input.setMinHeight(Ui.dp(c, 56));
        if ((inputType & InputType.TYPE_TEXT_VARIATION_PASSWORD) == InputType.TYPE_TEXT_VARIATION_PASSWORD) {
            input.setTypeface(Ui.regular());
        }
        style(input, false);
        addView(input, new LayoutParams(LayoutParams.MATCH_PARENT, Ui.dp(c, 56)));
    }

    private static void style(EditText e, boolean focused) {
        Context c = e.getContext();
        e.setBackground(focused
                ? Ui.roundedStroke(Ui.SURFACE_HIGHEST, Ui.PRIMARY, Ui.dp(c, 2), Ui.dp(c, 12))
                : Ui.rounded(Ui.SURFACE_HIGH, Ui.dp(c, 12)));
    }

    public String value() {
        return input.getText().toString().trim();
    }

    public void setValue(String v) {
        input.setText(v == null ? "" : v);
    }
}
