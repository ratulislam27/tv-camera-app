package com.ratul.cameras;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;

import com.ratul.cameras.data.Camera;
import com.ratul.cameras.data.CameraStore;
import com.ratul.cameras.player.StreamPlayer;
import com.ratul.cameras.ui.CameraGrid;
import com.ratul.cameras.ui.CameraTileView;
import com.ratul.cameras.ui.IconButton;
import com.ratul.cameras.ui.PillButton;
import com.ratul.cameras.ui.Ui;

import java.util.ArrayList;
import java.util.List;

/** The camera wall: every camera live at once. */
public class MainActivity extends Activity {

    private CameraStore store;
    private CameraGrid grid;
    private LinearLayout emptyState;
    private PillButton emptyAdd;
    private final List<CameraTileView> tiles = new ArrayList<CameraTileView>();
    private int focusIndex;
    private LinearLayout bar;
    private final android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());
    private static final long HIDE_BAR_AFTER_MS = 8000;
    private int swallowUpFor = -1;

    /** When nobody is using the remote, the top bar steps aside so the cameras get the whole screen. */
    private final Runnable hideBar = new Runnable() {
        @Override
        public void run() {
            if (tiles.isEmpty() || bar.getVisibility() != View.VISIBLE) return;
            if (!(getCurrentFocus() instanceof CameraTileView)) return;
            bar.animate().alpha(0f).setDuration(250).withEndAction(new Runnable() {
                @Override
                public void run() {
                    bar.setVisibility(View.GONE);
                }
            }).start();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        store = new CameraStore(this);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Ui.BACKGROUND);

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(Ui.dp(this, 48), Ui.dp(this, 28), Ui.dp(this, 48), Ui.dp(this, 28));
        column.setClipChildren(false);
        column.setClipToPadding(false);

        // Top bar: title, clock, add, settings
        bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setClipChildren(false);
        TextView title = Ui.text(this, 26, Ui.ON_SURFACE, false);
        title.setText(R.string.app_name);
        bar.addView(title, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextClock clock = new TextClock(this);
        clock.setFormat12Hour("h:mm");
        clock.setFormat24Hour("HH:mm");
        clock.setTextSize(20);
        clock.setTextColor(Ui.ON_SURFACE_VARIANT);
        clock.setTypeface(Ui.regular());
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        cl.rightMargin = Ui.dp(this, 20);
        bar.addView(clock, cl);

        int ib = Ui.dp(this, 44);
        IconButton add = new IconButton(this, R.drawable.ic_add, "Add camera");
        add.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, CameraEditActivity.class));
            }
        });
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(ib, ib);
        al.rightMargin = Ui.dp(this, 8);
        bar.addView(add, al);
        IconButton settings = new IconButton(this, R.drawable.ic_settings, "Settings");
        settings.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, SettingsActivity.class));
            }
        });
        bar.addView(settings, new LinearLayout.LayoutParams(ib, ib));
        column.addView(bar, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        grid = new CameraGrid(this);
        LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        gl.topMargin = Ui.dp(this, 24);
        column.addView(grid, gl);
        root.addView(column, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        emptyState = buildEmptyState();
        root.addView(emptyState, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        setContentView(root);
    }

    private LinearLayout buildEmptyState() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setClipChildren(false);

        ImageView icon = new ImageView(this);
        icon.setImageResource(R.drawable.ic_videocam);
        icon.setImageTintList(Ui.tint(Ui.PRIMARY));
        int p = Ui.dp(this, 22);
        icon.setPadding(p, p, p, p);
        icon.setBackground(Ui.rounded(Ui.SURFACE_HIGH, Ui.dp(this, 40)));
        int s = Ui.dp(this, 80);
        box.addView(icon, new LinearLayout.LayoutParams(s, s));

        TextView h = Ui.text(this, 28, Ui.ON_SURFACE, false);
        h.setText("Add your first camera");
        h.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        hl.topMargin = Ui.dp(this, 28);
        box.addView(h, hl);

        TextView body = Ui.text(this, 16, Ui.ON_SURFACE_VARIANT, false);
        body.setText("You'll need its IP address and the Camera Account\nyou created in the Tapo app.");
        body.setGravity(Gravity.CENTER);
        body.setLineSpacing(Ui.dp(this, 4), 1f);
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        bl.topMargin = Ui.dp(this, 12);
        box.addView(body, bl);

        emptyAdd = new PillButton(this, "Add camera");
        emptyAdd.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, CameraEditActivity.class));
            }
        });
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        pl.topMargin = Ui.dp(this, 32);
        box.addView(emptyAdd, pl);
        return box;
    }

    @Override
    protected void onResume() {
        super.onResume();
        rebuild();
        showBar();
    }

    private void showBar() {
        bar.animate().cancel();
        bar.setAlpha(1f);
        bar.setVisibility(View.VISIBLE);
        handler.removeCallbacks(hideBar);
        handler.postDelayed(hideBar, HIDE_BAR_AFTER_MS);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        int code = event.getKeyCode();
        boolean back = code == KeyEvent.KEYCODE_BACK;
        if (event.getAction() == KeyEvent.ACTION_UP && code == swallowUpFor) {
            swallowUpFor = -1;
            return true;
        }
        if (bar.getVisibility() != View.VISIBLE && !back && event.getAction() == KeyEvent.ACTION_DOWN) {
            // The first press only brings the top bar back, so focus doesn't jump.
            showBar();
            swallowUpFor = code;
            return true;
        }
        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            handler.removeCallbacks(hideBar);
            handler.postDelayed(hideBar, HIDE_BAR_AFTER_MS);
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(hideBar);
        View f = getCurrentFocus();
        int idx = tiles.indexOf(f);
        if (idx >= 0) focusIndex = idx;
        // Free the camera connections: Tapo cameras allow only a few viewers at a time.
        List<StreamPlayer> stopping = new ArrayList<StreamPlayer>();
        for (CameraTileView t : tiles) {
            StreamPlayer p = t.detachPlayer();
            if (p != null) stopping.add(p);
        }
        for (StreamPlayer p : stopping) p.awaitStop();
    }

    private void rebuild() {
        List<Camera> cameras = store.all();
        boolean showNames = store.getFlag(CameraStore.PREF_SHOW_NAMES, true);
        String path = store.getFlag(CameraStore.PREF_HD_IN_GRID, false) ? Camera.STREAM_HD : Camera.STREAM_SD;
        if (cameras.size() == 1) path = Camera.STREAM_HD; // one camera fills the screen, so show it sharp

        // Reuse tiles where possible so the screen doesn't flash.
        while (tiles.size() > cameras.size()) {
            CameraTileView t = tiles.remove(tiles.size() - 1);
            t.setActive(false);
            grid.removeView(t);
        }
        for (int i = 0; i < cameras.size(); i++) {
            final CameraTileView tile;
            if (i < tiles.size()) {
                tile = tiles.get(i);
            } else {
                tile = new CameraTileView(this, false);
                tiles.add(tile);
                grid.addView(tile);
                final int index = i;
                tile.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        Intent intent = new Intent(MainActivity.this, ViewerActivity.class);
                        intent.putExtra(ViewerActivity.EXTRA_INDEX, tiles.indexOf(tile));
                        startActivity(intent);
                    }
                });
                tile.setOnLongClickListener(new View.OnLongClickListener() {
                    @Override
                    public boolean onLongClick(View v) {
                        editCamera(tile);
                        return true;
                    }
                });
                tile.setOnKeyListener(new View.OnKeyListener() {
                    @Override
                    public boolean onKey(View v, int keyCode, KeyEvent event) {
                        if (keyCode == KeyEvent.KEYCODE_MENU && event.getAction() == KeyEvent.ACTION_UP) {
                            editCamera(tile);
                            return true;
                        }
                        return false;
                    }
                });
            }
            tile.bind(cameras.get(i), path);
            tile.setShowName(showNames);
            tile.setActive(true);
        }
        boolean empty = cameras.isEmpty();
        emptyState.setVisibility(empty ? View.VISIBLE : View.GONE);
        grid.setVisibility(empty ? View.GONE : View.VISIBLE);
        grid.requestLayout();
        if (empty) {
            emptyAdd.requestFocus();
        } else {
            View f = getCurrentFocus();
            if (!(f instanceof CameraTileView)) {
                tiles.get(Math.min(focusIndex, tiles.size() - 1)).requestFocus();
            }
        }
    }

    private void editCamera(CameraTileView tile) {
        Camera c = tile.camera();
        if (c == null) return;
        Intent i = new Intent(this, CameraEditActivity.class);
        i.putExtra(CameraEditActivity.EXTRA_ID, c.id);
        startActivity(i);
    }
}
