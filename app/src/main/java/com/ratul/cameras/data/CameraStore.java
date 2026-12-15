package com.ratul.cameras.data;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Saves cameras and settings in the app's private storage on the TV. */
public final class CameraStore {
    private static final String PREFS = "cameras";
    private static final String KEY_LIST = "list";
    public static final String PREF_START_ON_BOOT = "start_on_boot";
    public static final String PREF_HD_IN_GRID = "hd_in_grid";
    public static final String PREF_SHOW_NAMES = "show_names";

    private final SharedPreferences prefs;

    public CameraStore(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public List<Camera> all() {
        List<Camera> out = new ArrayList<Camera>();
        try {
            JSONArray arr = new JSONArray(prefs.getString(KEY_LIST, "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Camera c = new Camera();
                c.id = o.optString("id");
                c.name = o.optString("name");
                c.host = o.optString("host");
                c.port = o.optInt("port", 554);
                c.username = o.optString("user");
                c.password = SecretBox.open(o.optString("pass"));
                out.add(c);
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    public Camera get(String id) {
        for (Camera c : all()) if (c.id.equals(id)) return c;
        return null;
    }

    public void save(Camera camera) {
        List<Camera> list = all();
        if (camera.id == null || camera.id.length() == 0) {
            camera.id = UUID.randomUUID().toString();
            list.add(camera);
        } else {
            boolean replaced = false;
            for (int i = 0; i < list.size(); i++) {
                if (list.get(i).id.equals(camera.id)) {
                    list.set(i, camera);
                    replaced = true;
                }
            }
            if (!replaced) list.add(camera);
        }
        write(list);
    }

    public void delete(String id) {
        List<Camera> list = all();
        for (int i = list.size() - 1; i >= 0; i--) {
            if (list.get(i).id.equals(id)) list.remove(i);
        }
        write(list);
    }

    public void move(String id, int delta) {
        List<Camera> list = all();
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id.equals(id)) {
                int j = i + delta;
                if (j < 0 || j >= list.size()) return;
                Camera c = list.remove(i);
                list.add(j, c);
                write(list);
                return;
            }
        }
    }

    private void write(List<Camera> list) {
        JSONArray arr = new JSONArray();
        try {
            for (Camera c : list) {
                JSONObject o = new JSONObject();
                o.put("id", c.id);
                o.put("name", c.name == null ? "" : c.name);
                o.put("host", c.host == null ? "" : c.host);
                o.put("port", c.port);
                o.put("user", c.username == null ? "" : c.username);
                o.put("pass", SecretBox.seal(c.password));
                arr.put(o);
            }
        } catch (Exception ignored) {
        }
        prefs.edit().putString(KEY_LIST, arr.toString()).apply();
    }

    public boolean getFlag(String key, boolean def) {
        return prefs.getBoolean(key, def);
    }

    public void setFlag(String key, boolean value) {
        prefs.edit().putBoolean(key, value).apply();
    }
}
