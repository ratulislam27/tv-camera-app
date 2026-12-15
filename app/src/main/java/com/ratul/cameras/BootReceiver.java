package com.ratul.cameras;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import com.ratul.cameras.data.CameraStore;

/** Opens the camera wall when the TV finishes starting up, if the user turned that on. */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        if (action == null) return;
        if (!action.equals(Intent.ACTION_BOOT_COMPLETED)
                && !action.equals("android.intent.action.QUICKBOOT_POWERON")
                && !action.equals(Intent.ACTION_MY_PACKAGE_REPLACED)) {
            return;
        }
        CameraStore store = new CameraStore(context);
        if (!store.getFlag(CameraStore.PREF_START_ON_BOOT, false)) return;
        if (action.equals(Intent.ACTION_MY_PACKAGE_REPLACED)) return; // don't pop up after an update
        Intent open = new Intent(context, MainActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        try {
            context.startActivity(open);
        } catch (RuntimeException ignored) {
            // Blocked by the system (no "Display over other apps"); nothing else to do.
        }
    }
}
