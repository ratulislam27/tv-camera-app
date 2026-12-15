package com.ratul.cameras;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.ratul.cameras.data.Camera;
import com.ratul.cameras.data.CameraStore;
import com.ratul.cameras.ui.SettingRow;
import com.ratul.cameras.ui.Ui;

import java.util.List;

/** Cameras and a few display choices. */
public class SettingsActivity extends Activity {

    private CameraStore store;
    private LinearLayout list;
    private SettingRow bootRow;
    private int focusedRow = -1;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        store = new CameraStore(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setBackgroundColor(Ui.BACKGROUND);
        root.setPadding(Ui.dp(this, 64), Ui.dp(this, 48), Ui.dp(this, 64), 0);

        TextView title = Ui.text(this, 34, Ui.ON_SURFACE, false);
        title.setText("Settings");
        root.addView(title, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.36f));

        ScrollView scroll = new ScrollView(this);
        scroll.setClipChildren(false);
        scroll.setClipToPadding(false);
        scroll.setVerticalScrollBarEnabled(false);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setClipChildren(false);
        list.setPadding(Ui.dp(this, 8), Ui.dp(this, 4), Ui.dp(this, 8), Ui.dp(this, 48));
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.64f));
        setContentView(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        View f = getCurrentFocus();
        if (f != null) focusedRow = list.indexOfChild(f);
        build();
    }

    private void build() {
        list.removeAllViews();
        header("Cameras", false);
        List<Camera> cameras = store.all();
        for (final Camera c : cameras) {
            SettingRow row = new SettingRow(this, R.drawable.ic_videocam, c.displayName(), c.address(), false);
            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Intent i = new Intent(SettingsActivity.this, CameraEditActivity.class);
                    i.putExtra(CameraEditActivity.EXTRA_ID, c.id);
                    startActivity(i);
                }
            });
            add(row);
        }
        SettingRow addRow = new SettingRow(this, R.drawable.ic_add, "Add camera", null, false);
        addRow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(SettingsActivity.this, CameraEditActivity.class));
            }
        });
        add(addRow);

        header("Display", true);
        toggleRow("Show camera names", null, CameraStore.PREF_SHOW_NAMES, true);
        toggleRow("Sharper grid", "Uses the HD stream in every tile. Needs strong Wi-Fi and a fast TV.",
                CameraStore.PREF_HD_IN_GRID, false);

        header("Startup", true);
        bootRow = toggleRow("Open when the TV starts", null, CameraStore.PREF_START_ON_BOOT, false);
        updateBootSubtitle();

        header("About", true);
        TextView about = Ui.text(this, 14, Ui.ON_SURFACE_VARIANT, false);
        about.setLineSpacing(Ui.dp(this, 4), 1f);
        about.setText("Cameras " + BuildInfo.VERSION + ". Video goes straight from your cameras to this TV "
                + "over your home network. Passwords are stored encrypted on this TV only.");
        about.setPadding(Ui.dp(this, 20), 0, Ui.dp(this, 20), 0);
        list.addView(about);

        if (focusedRow >= 0 && focusedRow < list.getChildCount() && list.getChildAt(focusedRow).isFocusable()) {
            list.getChildAt(focusedRow).requestFocus();
        } else if (list.getChildCount() > 1) {
            list.getChildAt(1).requestFocus();
        }
    }

    private void header(String text, boolean spaced) {
        TextView h = Ui.text(this, 14, Ui.PRIMARY, true);
        h.setText(text);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, spaced ? 32 : 8);
        lp.bottomMargin = Ui.dp(this, 12);
        lp.leftMargin = Ui.dp(this, 20);
        list.addView(h, lp);
    }

    private void add(View row) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(this, 8);
        list.addView(row, lp);
    }

    private SettingRow toggleRow(String title, String subtitle, final String key, boolean def) {
        final SettingRow row = new SettingRow(this, 0, title, subtitle, true);
        row.setChecked(store.getFlag(key, def));
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean on = !row.isChecked();
                row.setChecked(on);
                store.setFlag(key, on);
                if (key.equals(CameraStore.PREF_START_ON_BOOT)) {
                    if (on && needsOverlayPermission()) askOverlayPermission();
                    updateBootSubtitle();
                }
            }
        });
        add(row);
        return row;
    }

    /** Android 10 and later only let an app open itself at startup with "Display over other apps". */
    private boolean needsOverlayPermission() {
        return Build.VERSION.SDK_INT >= 29 && !Settings.canDrawOverlays(this);
    }

    private void askOverlayPermission() {
        try {
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName())));
        } catch (ActivityNotFoundException e) {
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION));
            } catch (ActivityNotFoundException ignored) {
                // Some TVs hide this screen. The subtitle explains what to do.
            }
        }
    }

    private void updateBootSubtitle() {
        if (bootRow == null) return;
        if (!bootRow.isChecked()) {
            bootRow.setSubtitle("Starts the camera wall after the TV restarts.");
        } else if (needsOverlayPermission()) {
            bootRow.setSubtitle("Needs \"Display over other apps\". Allow it in the TV's app settings, "
                    + "or see the setup notes.");
        } else {
            bootRow.setSubtitle("On. The camera wall opens after the TV restarts.");
        }
    }
}
