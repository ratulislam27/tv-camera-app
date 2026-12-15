package com.ratul.cameras;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.ratul.cameras.data.Camera;
import com.ratul.cameras.data.CameraStore;
import com.ratul.cameras.ui.CameraTileView;
import com.ratul.cameras.ui.Ui;

import java.util.List;

/** One camera, full screen, in HD. Left and right switch cameras. */
public class ViewerActivity extends Activity {
    public static final String EXTRA_INDEX = "index";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private List<Camera> cameras;
    private int index;
    private CameraTileView view;
    private TextView position;

    private final Runnable hideChrome = new Runnable() {
        @Override
        public void run() {
            view.setLabelVisible(false);
            position.animate().alpha(0f).setDuration(300).start();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        cameras = new CameraStore(this).all();
        if (cameras.isEmpty()) {
            finish();
            return;
        }
        index = Math.max(0, Math.min(getIntent().getIntExtra(EXTRA_INDEX, 0), cameras.size() - 1));

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        view = new CameraTileView(this, true);
        root.addView(view, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // "2 of 4" in the top right, only when there is more than one camera
        position = Ui.text(this, 16, 0xFFFFFFFF, true);
        position.setBackground(Ui.rounded(0x66000000, Ui.dp(this, 16)));
        position.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8));
        FrameLayout.LayoutParams pl = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.END);
        pl.topMargin = Ui.dp(this, 32);
        pl.rightMargin = Ui.dp(this, 48);
        root.addView(position, pl);
        setContentView(root);
        show(index);
    }

    private void show(int i) {
        index = (i + cameras.size()) % cameras.size();
        view.bind(cameras.get(index), Camera.STREAM_HD);
        position.setText((index + 1) + " of " + cameras.size());
        position.setVisibility(cameras.size() > 1 ? FrameLayout.VISIBLE : FrameLayout.GONE);
        showChrome();
    }

    private void showChrome() {
        view.setLabelVisible(true);
        position.animate().alpha(1f).setDuration(200).start();
        handler.removeCallbacks(hideChrome);
        handler.postDelayed(hideChrome, 4000);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (view != null) view.setActive(true);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (view != null) view.setActive(false);
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_CHANNEL_UP:
            case KeyEvent.KEYCODE_MEDIA_NEXT:
                if (cameras.size() > 1) show(index + 1); else showChrome();
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_CHANNEL_DOWN:
            case KeyEvent.KEYCODE_MEDIA_PREVIOUS:
                if (cameras.size() > 1) show(index - 1); else showChrome();
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_INFO:
                showChrome();
                return true;
            default:
                return super.onKeyDown(keyCode, event);
        }
    }
}
