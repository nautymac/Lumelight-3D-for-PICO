package com.limelight;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.XmlResourceParser;

import androidx.preference.PreferenceManager;

import com.limelight.preferences.HostSettings;
import com.limelight.preferences.PreferenceConfiguration;
import com.limelight.preferences.StreamSettings;
import com.limelight.utils.DebugReport;
import com.limelight.utils.HelpLauncher;
import com.limelight.utils.PanelDriver;
import com.nautymac.lumelight.home.HomeField;
import com.nautymac.lumelight.home.HomeSetting;
import com.nautymac.lumelight.home.HomeTab;
import com.nautymac.lumelight.home.HomeUi;
import com.nautymac.picostereo.PicoScreen;

import org.xmlpull.v1.XmlPullParser;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The settings of the first window on a PICO headset.
 *
 * The app has some 130 settings, most of them for a phone. Here they are in three depths: the
 * few one really changes on a headset (3D, what a pinch and a gamepad do, keyboard, mouse,
 * picture quality) on the first page; the rest that still mean something on a headset one step
 * down, under More, by subject; and the whole long list as it always was, last of all.
 *
 * A page is rebuilt from the stored values every time it is shown, so it never shows a value
 * that something else has changed meanwhile. The same goes for the page of one PC's settings,
 * which is opened from the PCs.
 */
final class PicoSettings {
    private static final String RESOLUTION = HostSettings.RESOLUTION;
    private static final String FPS = HostSettings.FPS;
    private static final String BITRATE = HostSettings.BITRATE;
    private static final String CODEC = HostSettings.CODEC;
    private static final String SOURCE = "render_mode_list";
    private static final String LAYOUT = "stereo_output_mode_list";
    private static final String LANGUAGE = "list_languages";
    private static final int[] MBPS = {5, 10, 20, 30, 50, 80, 100, 150, 200, 300};
    private static final String ANDROID = "http://schemas.android.com/apk/res/android";
    private static final String SEEKBAR = "http://schemas.moonlight-stream.com/apk/res/seekbar";

    private static final String PAGE_3D = "3d";
    private static final String PAGE_PINCH = "pinch";
    private static final String PAGE_PAD = "pad";
    private static final String PAGE_KEYBOARD = "keyboard";
    private static final String PAGE_MOUSE = "mouse";
    private static final String PAGE_QUALITY = "quality";
    private static final String PAGE_MORE = "more";
    private static final String PAGE_APP = "app";
    private static final String PAGE_PC = "pc:";

    /** The pages under More that are nothing but settings of the long list, by their keys. */
    private static final Object[][] MORE = {
            {"video", R.string.pico_more_video, new String[]{"video_format", "checkbox_enable_hdr",
                    "frame_pacing", "checkbox_use_virtual_display", "checkbox_enable_sops",
                    "checkbox_unlock_fps", "checkbox_reduce_refresh_rate", "checkbox_full_range",
                    "checkbox_ultra_low_latency", "checkbox_prevent_packet_loss"}},
            {"sound", R.string.pico_more_sound, new String[]{"list_audio_config",
                    "checkbox_host_audio", "checkbox_enable_audiofx"}},
            {"padmore", R.string.pico_more_pad, new String[]{"seekbar_deadzone",
                    "checkbox_multi_controller", "checkbox_flip_face_buttons", "analog_scrolling",
                    "checkbox_enable_rumble", "checkbox_gamepad_motion_sensors",
                    "checkbox_enable_joyconfix", "checkbox_usb_driver",
                    "checkbox_gamepad_enable_battery_report"}},
            {"input", R.string.pico_more_input, new String[]{"checkbox_mouse_local_cursor", "checkbox_back_as_meta",
                    "checkbox_back_as_guide", "checkbox_ignore_synth_events",
                    "checkbox_smart_clipboard_sync", "checkbox_hide_clipboard_content"}},
            {"perf", R.string.pico_more_perf, new String[]{"checkbox_enable_perf_overlay",
                    "checkbox_enable_perf_overlay_lite", "checkbox_enable_perf_overlay_bottom",
                    "checkbox_enable_post_stream_toast"}},
    };

    /** One setting of the long list, as preferences.xml describes it. */
    private static final class Info {
        static final int BOOL = 0, LIST = 1, NUMBER = 2;
        int kind;
        String title = "";
        String summary = "";
        String[] names = {};
        String[] values = {};
        String suffix = "";
        int min, max;
        boolean usualBool;
        String usualText = "";
        int usualNumber;
    }

    private final PicoHome home;
    private final HomeUi ui;
    private final Deque<String> pages = new ArrayDeque<>();
    private final Map<String, Runnable> acts = new HashMap<>();
    private final Map<String, String> pcNames = new HashMap<>();
    private List<HomeSetting> rows = new ArrayList<>();
    private Map<String, Info> infos;
    /** A PC's page was opened from the PCs, and going back from it leads there again. */
    private boolean fromPcs;

    PicoSettings(PicoHome home, HomeUi ui) {
        this.home = home;
        this.ui = ui;
    }

    // ---- pages ---------------------------------------------------------------------------------

    void show() {
        rows = new ArrayList<>();
        acts.clear();
        String page = pages.peek();
        String title = null;
        if (page == null) {
            first();
        } else if (page.startsWith(PAGE_PC)) {
            String uuid = page.substring(PAGE_PC.length());
            title = text(R.string.pico_pc_settings_of, pcNames.get(uuid));
            pc(uuid);
        } else {
            title = build(page);
        }
        ui.setSettings(rows);
        ui.setSettingsTitle(title);
    }

    void onSetting(String key) {
        Runnable act = acts.get(key);
        if (act != null) {
            act.run();
        }
    }

    void back() {
        pages.poll();
        if (pages.isEmpty() && fromPcs) {
            fromPcs = false;
            ui.setTab(HomeTab.PCS);
        }
        show();
    }

    /** The settings of one PC, from the list of PCs. */
    void openPc(String uuid, String name) {
        pcNames.put(uuid, name);
        fromPcs = true;
        pages.clear();
        pages.push(PAGE_PC + uuid);
        ui.setTab(HomeTab.SETTINGS);
        show();
    }

    private void open(String page) {
        pages.push(page);
        show();
    }

    private void first() {
        SharedPreferences prefs = prefs();
        SharedPreferences screen = screenPrefs();
        header(R.string.pico_set_common);
        row(text(R.string.pico_3d), converts(prefs)
                        ? text(R.string.pico_3d_on_depth, depthName(depth()))
                        : text(R.string.pico_3d_off, layoutName(prefs.getString(LAYOUT, "0"))),
                () -> open(PAGE_3D));
        row(text(R.string.pico_pinch), text(screen.getBoolean(PanelDriver.PINCH_MOUSE, false)
                ? R.string.pico_pinch_mouse : R.string.pico_pinch_touch), () -> open(PAGE_PINCH));
        row(text(R.string.pico_pad), text(screen.getBoolean(PanelDriver.PAD_MOUSE, false)
                ? R.string.pico_pad_remote : R.string.pico_pad_gamepad), () -> open(PAGE_PAD));
        row(text(R.string.pico_set_keyboard), "", () -> open(PAGE_KEYBOARD));
        row(text(R.string.pico_set_mouse), "", () -> open(PAGE_MOUSE));
        row(text(R.string.pico_set_quality), quality(prefs.getString(RESOLUTION, "1280x720"),
                prefs.getString(FPS, "60"), bitrate()), () -> open(PAGE_QUALITY));
        header(R.string.pico_set_rest);
        row(text(R.string.pico_set_more), text(R.string.pico_set_more_how), () -> open(PAGE_MORE));
    }

    /** Fills the rows of a page and gives its title. */
    private String build(String page) {
        SharedPreferences prefs = prefs();
        SharedPreferences screen = screenPrefs();
        switch (page) {
            case PAGE_3D: {
                boolean converts = converts(prefs);
                toggle(text(R.string.pico_3d_convert), text(R.string.pico_3d_convert_how), converts, () -> {
                    prefs.edit().putString(SOURCE, converts ? "0" : "1").apply();
                    show();
                });
                if (converts) {
                    row(text(R.string.pico_depth), depthName(depth()), () -> ui.choose(
                            text(R.string.pico_depth), Arrays.asList(depthName(PicoScreen.DEPTH_SUBTLE),
                                    depthName(PicoScreen.DEPTH_MODERATE), depthName(PicoScreen.DEPTH_STRONG)),
                            depth() - PicoScreen.DEPTH_SUBTLE, index -> {
                                screen.edit().putInt(PanelDriver.CONVERT_DEPTH,
                                        PicoScreen.DEPTH_SUBTLE + index).apply();
                                show();
                            }));
                } else {
                    String[] values = {"0", "1", "2"};
                    row(text(R.string.pico_layout), layoutName(prefs.getString(LAYOUT, "0")),
                            () -> ui.choose(text(R.string.pico_layout), Arrays.asList(layoutName("0"),
                                            layoutName("1"), layoutName("2")),
                                    at(values, prefs.getString(LAYOUT, "0")), index -> {
                                        prefs.edit().putString(LAYOUT, values[index]).apply();
                                        show();
                                    }));
                    note(R.string.pico_layout_how);
                }
                note(R.string.pico_3d_note);
                return text(R.string.pico_3d);
            }
            case PAGE_PINCH: {
                boolean mouse = screen.getBoolean(PanelDriver.PINCH_MOUSE, false);
                option(text(R.string.pico_pinch_touch), text(R.string.pico_pinch_touch_how), !mouse,
                        () -> setScreen(PanelDriver.PINCH_MOUSE, false));
                option(text(R.string.pico_pinch_mouse), text(R.string.pico_pinch_mouse_how), mouse,
                        () -> setScreen(PanelDriver.PINCH_MOUSE, true));
                note(R.string.pico_hold_note);
                return text(R.string.pico_pinch);
            }
            case PAGE_PAD: {
                boolean remote = screen.getBoolean(PanelDriver.PAD_MOUSE, false);
                option(text(R.string.pico_pad_gamepad), text(R.string.pico_pad_gamepad_how), !remote,
                        () -> setScreen(PanelDriver.PAD_MOUSE, false));
                option(text(R.string.pico_pad_remote), text(R.string.pico_pad_remote_how), remote,
                        () -> setScreen(PanelDriver.PAD_MOUSE, true));
                note(R.string.pico_pad_keys);
                int speed = screen.getInt(PanelDriver.PAD_SPEED, PanelDriver.PAD_SPEED_USUAL);
                row(text(R.string.pico_pad_speed), speedName(speed), () -> ui.choose(
                        text(R.string.pico_pad_speed), Arrays.asList(speedName(0), speedName(1), speedName(2)),
                        speed, index -> {
                            screen.edit().putInt(PanelDriver.PAD_SPEED, index).apply();
                            show();
                        }));
                return text(R.string.pico_pad);
            }
            case PAGE_KEYBOARD:
                pref("checkbox_enable_commit_text", R.string.pico_key_text, R.string.pico_key_text_how);
                pref("checkbox_force_qwerty", R.string.pico_key_layout, R.string.pico_key_layout_how);
                return text(R.string.pico_set_keyboard);
            case PAGE_MOUSE:
                pref("checkbox_absolute_mouse_mode", R.string.pico_mouse_desktop, R.string.pico_mouse_desktop_how);
                pref("checkbox_mouse_nav_buttons", R.string.pico_mouse_side, 0);
                note(R.string.pico_mouse_note);
                return text(R.string.pico_set_mouse);
            case PAGE_QUALITY:
                row(text(R.string.pico_set_resolution), named(R.array.resolution_names,
                        R.array.resolution_values, prefs.getString(RESOLUTION, "1280x720")), () -> pick(
                        RESOLUTION, R.string.pico_set_resolution, R.array.resolution_names,
                        R.array.resolution_values, "1280x720"));
                row(text(R.string.pico_set_fps), named(R.array.fps_names, R.array.fps_values,
                        prefs.getString(FPS, "60")), () -> pick(FPS, R.string.pico_set_fps,
                        R.array.fps_names, R.array.fps_values, "60"));
                row(text(R.string.pico_set_bitrate), mbps(bitrate() / 1000), () -> pickBitrate(
                        bitrate(), false, kbps -> prefs.edit().putInt(BITRATE, kbps).apply()));
                note(R.string.pico_quality_note);
                return text(R.string.pico_set_quality);
            case PAGE_MORE:
                for (Object[] more : MORE) {
                    String id = (String) more[0];
                    row(text((Integer) more[1]), "", () -> open(id));
                }
                row(text(R.string.pico_more_app), "", () -> open(PAGE_APP));
                header(R.string.pico_set_rest);
                row(text(R.string.pico_set_all), text(R.string.pico_set_all_how),
                        () -> home.startActivity(new Intent(home, StreamSettings.class)));
                return text(R.string.pico_set_more);
            case PAGE_APP:
                row(text(R.string.title_language_list), named(R.array.language_names,
                        R.array.language_values, prefs.getString(LANGUAGE, "default")), () -> pick(
                        LANGUAGE, R.string.title_language_list, R.array.language_names,
                        R.array.language_values, "default"));
                row(text(R.string.pico_set_profiles), "",
                        () -> home.startActivity(new Intent(home, ProfilesActivity.class)));
                pref("checkbox_resume_without_confirm", 0, 0);
                pref("checkbox_disable_warnings", 0, 0);
                row(text(R.string.pico_help), "", () -> HelpLauncher.launchSetupGuide(home));
                row(text(R.string.pico_debug_report), "", () -> DebugReport.send(home));
                return text(R.string.pico_more_app);
            default:
                for (Object[] more : MORE) {
                    if (more[0].equals(page)) {
                        for (String key : (String[]) more[2]) {
                            pref(key, 0, 0);
                        }
                        return text((Integer) more[1]);
                    }
                }
                return "";
        }
    }

    // ---- one PC --------------------------------------------------------------------------------

    private void pc(String uuid) {
        SharedPreferences prefs = prefs();
        Map<String, Object> set = HostSettings.of(home, uuid);
        note(R.string.pico_pc_note);
        pcRow(uuid, set, RESOLUTION, R.string.pico_set_resolution, R.array.resolution_names,
                R.array.resolution_values, prefs.getString(RESOLUTION, "1280x720"));
        pcRow(uuid, set, FPS, R.string.pico_set_fps, R.array.fps_names, R.array.fps_values,
                prefs.getString(FPS, "60"));
        Integer own = (Integer) set.get(BITRATE);
        row(text(R.string.pico_set_bitrate), own != null ? mbps(own / 1000)
                        : text(R.string.pico_pc_common, mbps(bitrate() / 1000)),
                () -> pickBitrate(own == null ? -1 : own, true, kbps -> HostSettings.putBitrate(
                        home, uuid, kbps < 0 ? null : kbps)));
        pcRow(uuid, set, CODEC, R.string.pico_pc_codec, R.array.video_format_names,
                R.array.video_format_values, prefs.getString(CODEC, "auto"));
        header(R.string.pico_set_rest);
        row(text(R.string.pico_pc_preset), text(R.string.pico_pc_preset_how), () -> ui.choose(
                text(R.string.pico_pc_preset), Arrays.asList(text(R.string.pico_pc_high),
                        text(R.string.pico_pc_mid), text(R.string.pico_pc_low)), -1, index -> {
                    String size = index == 0 ? "3840x2160" : index == 1 ? "1920x1080" : "1280x720";
                    HostSettings.put(home, uuid, RESOLUTION, size);
                    HostSettings.put(home, uuid, FPS, "60");
                    HostSettings.putBitrate(home, uuid, PreferenceConfiguration.getDefaultBitrate(size, "60"));
                    show();
                }));
        if (!set.isEmpty()) {
            row(text(R.string.pico_pc_reset), "", () -> {
                HostSettings.clear(home, uuid);
                show();
            });
        }
    }

    /** A setting this PC either has of its own or takes from the common ones. */
    private void pcRow(String uuid, Map<String, Object> set, String key, int title, int names,
                       int values, String common) {
        String own = (String) set.get(key);
        String[] all = texts(values);
        row(text(title), own != null ? named(names, values, own)
                : text(R.string.pico_pc_common, named(names, values, common)), () -> {
            List<String> options = new ArrayList<>();
            options.add(text(R.string.pico_pc_follow));
            options.addAll(Arrays.asList(texts(names)));
            ui.choose(text(title), options, own == null ? 0 : at(all, own) + 1, index -> {
                HostSettings.put(home, uuid, key, index == 0 ? null : all[index - 1]);
                if (key.equals(RESOLUTION) || key.equals(FPS)) {
                    // The right amount of data goes with the picture, as with the common ones.
                    Map<String, Object> now = HostSettings.of(home, uuid);
                    boolean ownPicture = now.containsKey(RESOLUTION) || now.containsKey(FPS);
                    HostSettings.putBitrate(home, uuid, !ownPicture ? null
                            : PreferenceConfiguration.getDefaultBitrate(
                            now.containsKey(RESOLUTION) ? (String) now.get(RESOLUTION)
                                    : prefs().getString(RESOLUTION, "1280x720"),
                            now.containsKey(FPS) ? (String) now.get(FPS) : prefs().getString(FPS, "60")));
                }
                show();
            });
        });
    }

    // ---- lines ---------------------------------------------------------------------------------

    private String key(Runnable act) {
        String key = "k" + acts.size();
        acts.put(key, act);
        return key;
    }

    private void header(int label) {
        rows.add(HomeSetting.header(text(label)));
    }

    private void note(int sentence) {
        rows.add(HomeSetting.note(text(sentence)));
    }

    private void row(String label, String value, Runnable act) {
        rows.add(new HomeSetting(key(act), label, value));
    }

    private void toggle(String label, String how, boolean on, Runnable act) {
        rows.add(HomeSetting.toggle(key(act), label, how, on));
    }

    private void option(String label, String how, boolean on, Runnable act) {
        rows.add(HomeSetting.option(key(act), label, how, on));
    }

    /**
     * A setting of the long list, with its own name and explanation unless others are given
     * here. One that this build does not have is left out.
     */
    private void pref(String key, int title, int how) {
        Info info = infos().get(key);
        if (info == null) {
            return;
        }
        SharedPreferences prefs = prefs();
        String label = title != 0 ? text(title) : info.title;
        String explained = title != 0 ? (how != 0 ? text(how) : "") : info.summary;
        try {
            switch (info.kind) {
                case Info.BOOL: {
                    boolean on = prefs.getBoolean(key, info.usualBool);
                    toggle(label, explained, on, () -> {
                        prefs.edit().putBoolean(key, !on).apply();
                        show();
                    });
                    break;
                }
                case Info.LIST: {
                    String now = prefs.getString(key, info.usualText);
                    int index = at(info.values, now);
                    row(label, index < 0 ? now : info.names[index], () -> ui.choose(label,
                            Arrays.asList(info.names), index, chosen -> {
                                prefs.edit().putString(key, info.values[chosen]).apply();
                                show();
                            }));
                    break;
                }
                default: {
                    int now = prefs.getInt(key, info.usualNumber);
                    row(label, now + (info.suffix.isEmpty() ? "" : " " + info.suffix), () -> ui.ask(label,
                            text(R.string.pico_range, info.min, info.max),
                            Collections.singletonList(new HomeField("", String.valueOf(now), true)),
                            text(R.string.pico_set_change), values -> {
                                try {
                                    int wanted = Integer.parseInt(values[0].trim());
                                    if (wanted < info.min || wanted > info.max) {
                                        throw new NumberFormatException();
                                    }
                                    prefs.edit().putInt(key, wanted).apply();
                                } catch (NumberFormatException e) {
                                    ui.say(text(R.string.pico_range_bad, info.min, info.max));
                                }
                                show();
                            }));
                    break;
                }
            }
        } catch (ClassCastException e) {
            // Stored as another kind of value than the list says: the long list can deal with it.
            LimeLog.warning("Setting " + key + " left out: " + e);
        }
    }

    /** Reads what preferences.xml says about each setting: its kind, name, choices and limits. */
    private Map<String, Info> infos() {
        if (infos != null) {
            return infos;
        }
        infos = new HashMap<>();
        try (XmlResourceParser xml = home.getResources().getXml(R.xml.preferences)) {
            for (int event = xml.getEventType(); event != XmlPullParser.END_DOCUMENT; event = xml.next()) {
                if (event != XmlPullParser.START_TAG) {
                    continue;
                }
                String tag = xml.getName();
                String key = xml.getAttributeValue(ANDROID, "key");
                if (key == null) {
                    continue;
                }
                Info info = new Info();
                if (tag.endsWith("CheckBoxPreference") || tag.endsWith("SwitchPreference")) {
                    info.kind = Info.BOOL;
                    info.usualBool = xml.getAttributeBooleanValue(ANDROID, "defaultValue", false);
                } else if (tag.endsWith("ListPreference")) {
                    info.kind = Info.LIST;
                    info.names = array(xml, "entries");
                    info.values = array(xml, "entryValues");
                    info.usualText = string(xml, "defaultValue");
                    if (info.names.length == 0 || info.names.length != info.values.length) {
                        continue;
                    }
                } else if (tag.endsWith("SeekBarPreference")) {
                    info.kind = Info.NUMBER;
                    info.usualNumber = xml.getAttributeIntValue(ANDROID, "defaultValue", 0);
                    info.max = xml.getAttributeIntValue(ANDROID, "max", 100);
                    info.min = xml.getAttributeIntValue(SEEKBAR, "min", 1);
                    info.suffix = string(xml, "text");
                } else {
                    continue;
                }
                info.title = string(xml, "title");
                info.summary = string(xml, "summary");
                infos.put(key, info);
            }
        } catch (Exception e) {
            LimeLog.warning("The list of settings was not read: " + e);
        }
        return infos;
    }

    private String string(XmlResourceParser xml, String name) {
        int id = xml.getAttributeResourceValue(ANDROID, name, 0);
        if (id != 0) {
            return home.getString(id);
        }
        String plain = xml.getAttributeValue(ANDROID, name);
        return plain == null ? "" : plain;
    }

    private String[] array(XmlResourceParser xml, String name) {
        int id = xml.getAttributeResourceValue(ANDROID, name, 0);
        return id == 0 ? new String[0] : texts(id);
    }

    // ---- choosing ------------------------------------------------------------------------------

    private interface Kbps {
        void set(int kbps);
    }

    /** The amount of data a second. With [follow], the first choice (-1) is "as the common one". */
    private void pickBitrate(int now, boolean follow, Kbps to) {
        List<String> names = new ArrayList<>();
        int selected = -1;
        if (follow) {
            names.add(text(R.string.pico_pc_follow));
            selected = now < 0 ? 0 : -1;
        }
        for (int value : MBPS) {
            if (value == now / 1000) {
                selected = names.size();
            }
            names.add(mbps(value));
        }
        ui.choose(text(R.string.pico_set_bitrate), names, selected, index -> {
            int at = follow ? index - 1 : index;
            to.set(at < 0 ? -1 : MBPS[at] * 1000);
            show();
        });
    }

    private void pick(String key, int title, int names, int values, String usual) {
        String[] all = texts(values);
        ui.choose(text(title), Arrays.asList(texts(names)), at(all, prefs().getString(key, usual)),
                index -> {
                    SharedPreferences.Editor edit = prefs().edit().putString(key, all[index]);
                    if (key.equals(RESOLUTION) || key.equals(FPS)) {
                        // As the long list does: the right amount of data goes with the picture.
                        edit.putInt(BITRATE, PreferenceConfiguration.getDefaultBitrate(
                                key.equals(RESOLUTION) ? all[index] : prefs().getString(RESOLUTION, "1280x720"),
                                key.equals(FPS) ? all[index] : prefs().getString(FPS, "60")));
                    }
                    edit.apply();
                    show();
                });
    }

    private void setScreen(String key, boolean value) {
        screenPrefs().edit().putBoolean(key, value).apply();
        show();
    }

    // ---- words ---------------------------------------------------------------------------------

    private SharedPreferences prefs() {
        return PreferenceManager.getDefaultSharedPreferences(home);
    }

    private SharedPreferences screenPrefs() {
        return home.getSharedPreferences(PanelDriver.PREFS, Context.MODE_PRIVATE);
    }

    private String text(int id, Object... parts) {
        return home.getString(id, parts);
    }

    private String[] texts(int array) {
        return home.getResources().getStringArray(array);
    }

    private static int at(String[] values, String value) {
        return Arrays.asList(values).indexOf(value);
    }

    /** The name of what is set, or the bare value of one that only the long list offers. */
    private String named(int names, int values, String value) {
        int i = at(texts(values), value);
        return i < 0 ? value : texts(names)[i];
    }

    private static boolean converts(SharedPreferences prefs) {
        return !"0".equals(prefs.getString(SOURCE, "0"));
    }

    private int depth() {
        return screenPrefs().getInt(PanelDriver.CONVERT_DEPTH, PicoScreen.DEPTH_MODERATE);
    }

    private String depthName(int depth) {
        return text(depth == PicoScreen.DEPTH_SUBTLE ? R.string.pico_depth_subtle
                : depth == PicoScreen.DEPTH_STRONG ? R.string.pico_depth_strong
                : R.string.pico_depth_moderate);
    }

    private String layoutName(String value) {
        return text("1".equals(value) ? R.string.pico_layout_sbs
                : "2".equals(value) ? R.string.pico_layout_tb : R.string.pico_layout_flat);
    }

    private String speedName(int speed) {
        return text(speed <= 0 ? R.string.pico_speed_slow
                : speed == 1 ? R.string.pico_speed_normal : R.string.pico_speed_fast);
    }

    private int bitrate() {
        return prefs().getInt(BITRATE, PreferenceConfiguration.getDefaultBitrate(home));
    }

    private static String mbps(int value) {
        return value + " Mbps";
    }

    private String quality(String size, String fps, int kbps) {
        return named(R.array.resolution_names, R.array.resolution_values, size) + " · "
                + named(R.array.fps_names, R.array.fps_values, fps) + " · " + mbps(kbps / 1000);
    }
}
