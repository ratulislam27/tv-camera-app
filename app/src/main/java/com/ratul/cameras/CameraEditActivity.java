package com.ratul.cameras;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.ratul.cameras.data.Camera;
import com.ratul.cameras.data.CameraStore;
import com.ratul.cameras.rtsp.RtspClient;
import com.ratul.cameras.rtsp.Sdp;
import com.ratul.cameras.ui.PillButton;
import com.ratul.cameras.ui.TextField;
import com.ratul.cameras.ui.Ui;

import java.io.IOException;
import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;

/** Add or edit a camera. Two columns: what you need on the left, the form on the right. */
public class CameraEditActivity extends Activity {
    public static final String EXTRA_ID = "id";

    private final Handler main = new Handler(Looper.getMainLooper());
    private CameraStore store;
    private Camera editing;
    private TextField name;
    private TextField address;
    private TextField user;
    private TextField pass;
    private TextView status;
    private PillButton delete;
    private boolean deleteArmed;
    private int testRun;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN
                | WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
        store = new CameraStore(this);
        String id = getIntent().getStringExtra(EXTRA_ID);
        editing = id == null ? null : store.get(id);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setBackgroundColor(Ui.BACKGROUND);
        root.setPadding(Ui.dp(this, 64), Ui.dp(this, 48), Ui.dp(this, 64), Ui.dp(this, 32));

        // Left: title and where to find things in the Tapo app
        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        TextView title = Ui.text(this, 34, Ui.ON_SURFACE, false);
        title.setText(editing == null ? "Add camera" : "Edit camera");
        left.addView(title);
        TextView body = Ui.text(this, 16, Ui.ON_SURFACE_VARIANT, false);
        body.setLineSpacing(Ui.dp(this, 6), 1f);
        body.setText("In the Tapo app, open the camera, then:\n\n"
                + "Settings  ›  Advanced Settings  ›  Camera Account\nfor the username and password.\n\n"
                + "Settings  ›  Device Info\nfor the IP address.\n\n"
                + "Your Tapo (TP-Link ID) login won't work here.");
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        bl.topMargin = Ui.dp(this, 20);
        left.addView(body, bl);
        root.addView(left, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.42f));

        // Right: the form
        ScrollView scroll = new ScrollView(this);
        scroll.setClipChildren(false);
        scroll.setClipToPadding(false);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setClipChildren(false);
        form.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8));

        name = new TextField(this, "Name", "Front door",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        address = new TextField(this, "IP address", "192.168.0.120",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        user = new TextField(this, "Camera account username", "",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        pass = new TextField(this, "Camera account password", "",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        addField(form, name);
        addField(form, address);
        addField(form, user);
        addField(form, pass);

        if (editing != null) {
            name.setValue(editing.name);
            address.setValue(editing.address());
            user.setValue(editing.username);
            pass.setValue(editing.password);
        }

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setClipChildren(false);
        PillButton save = new PillButton(this, "Save");
        save.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                save();
            }
        });
        buttons.addView(save, buttonParams());
        PillButton test = new PillButton(this, "Test connection");
        test.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                test();
            }
        });
        buttons.addView(test, buttonParams());
        if (editing != null) {
            delete = new PillButton(this, "Remove").danger();
            delete.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    remove();
                }
            });
            delete.setOnFocusChangeListener(new View.OnFocusChangeListener() {
                @Override
                public void onFocusChange(View v, boolean hasFocus) {
                    if (!hasFocus && deleteArmed) {
                        deleteArmed = false;
                        delete.setText("Remove");
                    }
                }
            });
            buttons.addView(delete, buttonParams());
        }
        LinearLayout.LayoutParams btl = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        btl.topMargin = Ui.dp(this, 12);
        form.addView(buttons, btl);

        status = Ui.text(this, 15, Ui.ON_SURFACE_VARIANT, false);
        status.setLineSpacing(Ui.dp(this, 4), 1f);
        status.setGravity(Gravity.START);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        sl.topMargin = Ui.dp(this, 20);
        sl.leftMargin = Ui.dp(this, 4);
        form.addView(status, sl);

        scroll.addView(form);
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.58f);
        rl.leftMargin = Ui.dp(this, 48);
        root.addView(scroll, rl);
        setContentView(root);
        name.input.requestFocus();
    }

    private void addField(LinearLayout form, TextField f) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(this, 18);
        form.addView(f, lp);
    }

    private LinearLayout.LayoutParams buttonParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, Ui.dp(this, 48));
        lp.rightMargin = Ui.dp(this, 12);
        return lp;
    }

    private Camera fromForm() {
        Camera c = new Camera();
        c.id = editing == null ? null : editing.id;
        c.name = name.value();
        c.setAddress(address.value());
        c.username = user.value();
        c.password = pass.input.getText().toString(); // passwords may have spaces at the ends
        return c;
    }

    private boolean validate(Camera c) {
        if (c.host == null || c.host.length() == 0) {
            say("Enter the camera's IP address.", Ui.ERROR);
            address.input.requestFocus();
            return false;
        }
        if (c.username.length() == 0 || c.password.length() == 0) {
            say("Enter the Camera Account username and password from the Tapo app.", Ui.ERROR);
            (c.username.length() == 0 ? user : pass).input.requestFocus();
            return false;
        }
        return true;
    }

    private void save() {
        Camera c = fromForm();
        if (!validate(c)) return;
        if (c.name == null || c.name.length() == 0) c.name = "Camera " + (store.all().size() + (editing == null ? 1 : 0));
        store.save(c);
        finish();
    }

    private void remove() {
        if (editing == null) return;
        if (!deleteArmed) {
            deleteArmed = true;
            delete.setText("Press again to remove");
            return;
        }
        store.delete(editing.id);
        finish();
    }

    private void test() {
        final Camera c = fromForm();
        if (!validate(c)) return;
        final int run = ++testRun;
        say("Connecting to " + c.address() + " …", Ui.ON_SURFACE_VARIANT);
        new Thread(new Runnable() {
            @Override
            public void run() {
                String msg;
                int color;
                try {
                    Sdp.VideoTrack t = new RtspClient(c.host, c.port, Camera.STREAM_HD, c.username, c.password)
                            .probe(6000);
                    String codec = "H265".equals(t.codec) ? "H.265" : "H.264";
                    msg = "Connected. The camera is sending " + codec + " video.";
                    color = Ui.LIVE;
                } catch (RtspClient.AuthException e) {
                    msg = "The camera didn't accept this username or password. Use the Camera Account "
                            + "from the Tapo app, not your Tapo login.";
                    color = Ui.ERROR;
                } catch (SocketTimeoutException e) {
                    msg = "No answer from " + c.address() + ". Check the IP address and that the TV and "
                            + "camera are on the same Wi-Fi.";
                    color = Ui.ERROR;
                } catch (ConnectException e) {
                    msg = c.address() + " refused the connection. Check the IP address, and that the Camera "
                            + "Account is turned on in the Tapo app.";
                    color = Ui.ERROR;
                } catch (NoRouteToHostException e) {
                    msg = "Can't find " + c.address() + " on this network.";
                    color = Ui.ERROR;
                } catch (UnknownHostException e) {
                    msg = "That doesn't look like an IP address.";
                    color = Ui.ERROR;
                } catch (IOException e) {
                    msg = "The camera answered but wouldn't stream: " + e.getMessage();
                    color = Ui.ERROR;
                }
                final String m = msg;
                final int col = color;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (run == testRun && !isFinishing()) say(m, col);
                    }
                });
            }
        }, "camera-test").start();
    }

    private void say(String text, int color) {
        status.setText(text);
        status.setTextColor(color);
    }
}
