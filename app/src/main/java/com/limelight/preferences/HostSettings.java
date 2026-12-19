package com.limelight.preferences;

import android.content.Context;
import android.content.SharedPreferences;

import com.limelight.profiles.ProfilesManager;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Settings that belong to one PC: a strong desktop and a thin laptop do not want the same picture.
 *
 * What is set here for a PC is laid over the common settings while a stream to that PC runs, the
 * same way a settings profile is, so nothing that reads a setting has to know about it. A setting
 * that is not set for the PC stays the common one.
 */
public final class HostSettings {
    public static final String RESOLUTION = "list_resolution";
    public static final String FPS = "list_fps";
    public static final String BITRATE = "seekbar_bitrate_kbps";
    public static final String CODEC = "video_format";

    private static final String FILE = "host_settings";
    private static final String[] TEXTS = {RESOLUTION, FPS, CODEC};

    private static Object owner;

    private HostSettings() {
    }

    private static SharedPreferences store(Context context) {
        return context.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    private static String at(String uuid, String key) {
        return uuid + "/" + key;
    }

    /** What is set for this PC; empty when it follows the common settings in everything. */
    public static Map<String, Object> of(Context context, String uuid) {
        Map<String, Object> set = new LinkedHashMap<>();
        if (uuid == null) {
            return set;
        }
        SharedPreferences store = store(context);
        for (String key : TEXTS) {
            String value = store.getString(at(uuid, key), null);
            if (value != null) {
                set.put(key, value);
            }
        }
        if (store.contains(at(uuid, BITRATE))) {
            set.put(BITRATE, store.getInt(at(uuid, BITRATE), 0));
        }
        return set;
    }

    /** Sets one of the texts for this PC; null lets it follow the common setting again. */
    public static void put(Context context, String uuid, String key, String value) {
        SharedPreferences.Editor edit = store(context).edit();
        if (value == null) {
            edit.remove(at(uuid, key));
        } else {
            edit.putString(at(uuid, key), value);
        }
        edit.apply();
    }

    /** Kilobits a second for this PC; null lets it follow the common setting again. */
    public static void putBitrate(Context context, String uuid, Integer kbps) {
        SharedPreferences.Editor edit = store(context).edit();
        if (kbps == null) {
            edit.remove(at(uuid, BITRATE));
        } else {
            edit.putInt(at(uuid, BITRATE), kbps);
        }
        edit.apply();
    }

    /** Forgets everything set for this PC. */
    public static void clear(Context context, String uuid) {
        SharedPreferences.Editor edit = store(context).edit();
        for (String key : TEXTS) {
            edit.remove(at(uuid, key));
        }
        edit.remove(at(uuid, BITRATE)).apply();
    }

    /**
     * Lays this PC's settings over the common ones from now on. What comes back is handed to
     * {@link #release}: a stream that ends late must not take away what the next one has laid.
     */
    public static synchronized Object use(Context context, String uuid) {
        owner = new Object();
        ProfilesManager.getInstance().setHostPatch(of(context, uuid));
        return owner;
    }

    public static synchronized void release(Object token) {
        if (token != null && token == owner) {
            owner = null;
            ProfilesManager.getInstance().setHostPatch(null);
        }
    }
}
