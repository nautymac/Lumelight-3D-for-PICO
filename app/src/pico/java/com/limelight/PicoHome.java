package com.limelight;

import android.app.Service;
import android.content.ComponentName;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.net.Uri;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.opengl.GLES20;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;

import androidx.preference.PreferenceManager;

import com.limelight.binding.PlatformBinding;
import com.limelight.binding.crypto.AndroidCryptoProvider;
import com.limelight.computers.ComputerManagerService;
import com.limelight.grid.assets.CachedAppAssetLoader;
import com.limelight.grid.assets.DiskAssetLoader;
import com.limelight.grid.assets.NetworkAssetLoader;
import com.limelight.grid.assets.ScaledBitmap;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.NvApp;
import com.limelight.nvstream.http.NvHTTP;
import com.limelight.nvstream.http.PairingManager;
import com.limelight.nvstream.http.PairingManager.PairState;
import com.limelight.nvstream.wol.WakeOnLanSender;
import com.limelight.preferences.GlPreferences;
import com.limelight.preferences.PreferenceConfiguration;
import com.limelight.preferences.StreamSettings;
import com.limelight.utils.DebugReport;
import com.limelight.utils.HelpLauncher;
import com.limelight.utils.ServerHelper;
import com.limelight.utils.UiHelper;
import com.nautymac.lumelight.home.HomeActivity;
import com.nautymac.lumelight.home.HomeApp;
import com.nautymac.lumelight.home.HomeField;
import com.nautymac.lumelight.home.HomePc;
import com.nautymac.lumelight.home.HomeSetting;
import com.nautymac.lumelight.home.HomeUi;

import java.io.InputStream;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The first window on a PICO headset: the PCs, what is on them, and the settings one changes
 * often. It does what PcView and AppView do elsewhere, in a window of the headset's own kind
 * (the :picohome module), and leaves the long list of settings to StreamSettings.
 *
 * Nothing here uses a dialog or a toast of Android's: those come up in the flat style of a phone.
 */
public class PicoHome extends HomeActivity implements HomeUi.Host {
    private static final String RESOLUTION = "list_resolution";
    private static final String FPS = "list_fps";
    private static final String BITRATE = "seekbar_bitrate_kbps";
    private static final String SOURCE = "render_mode_list";
    private static final String LAYOUT = "stereo_output_mode_list";
    private static final String LANGUAGE = "list_languages";
    private static final String HOST_AUDIO = "checkbox_host_audio";
    private static final String ALL = "all";
    private static final String PROFILES = "profiles";
    private static final String HELP = "help";
    private static final int[] MBPS = {10, 20, 30, 50, 80, 100, 150, 200, 300};

    private final Map<String, ComputerDetails> computers = new LinkedHashMap<>();
    private final List<NvApp> apps = new ArrayList<>();
    private ComputerManagerService.ComputerManagerBinder manager;
    private ComputerManagerService.ApplistPoller poller;
    private boolean bound;
    private boolean resumed;
    private boolean polling;
    /** The PC whose apps are shown, or null. */
    private String openId;
    private String appsRead;

    private final ServiceConnection connection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            ComputerManagerService.ComputerManagerBinder ready =
                    (ComputerManagerService.ComputerManagerBinder) binder;
            new Thread(() -> {
                ready.waitForReady();
                runOnUiThread(() -> {
                    manager = ready;
                    startPolling();
                });
                // Made now, or the first pairing would have to wait for it.
                new AndroidCryptoProvider(PicoHome.this).getClientCertificate();
            }).start();
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            manager = null;
            polling = false;
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        getHome().setHost(this);
        super.onCreate(state);
        UiHelper.setLocale(this);
        PreferenceManager.setDefaultValues(this, R.xml.preferences, false);
        noteRenderer();
        bound = bindService(new Intent(this, ComputerManagerService.class), connection,
                Service.BIND_AUTO_CREATE);
    }

    @Override
    protected void onResume() {
        super.onResume();
        DebugReport.promptAfterCrash(this);
        resumed = true;
        showSettings();
        startPolling();
    }

    @Override
    protected void onPause() {
        super.onPause();
        resumed = false;
        stopPolling();
    }

    @Override
    protected void onDestroy() {
        if (bound) {
            unbindService(connection);
        }
        super.onDestroy();
    }

    @SuppressWarnings("deprecation")
    @Override
    public void onBackPressed() {
        if (!getHome().back()) {
            super.onBackPressed();
        }
    }

    // ---- the PCs -------------------------------------------------------------------------------

    private void startPolling() {
        if (manager == null || !resumed || polling) {
            return;
        }
        polling = true;
        manager.startPolling(details -> runOnUiThread(() -> {
            if (polling) {
                onUpdate(details);
            }
        }));
        startAppPolling();
    }

    private void stopPolling() {
        stopAppPolling();
        if (manager != null && polling) {
            manager.stopPolling();
        }
        polling = false;
    }

    private void startAppPolling() {
        ComputerDetails computer = openId == null ? null : computers.get(openId);
        if (computer != null && manager != null && polling && poller == null) {
            poller = manager.createAppListPoller(computer);
            poller.start();
        }
    }

    private void stopAppPolling() {
        if (poller != null) {
            poller.stop();
            poller = null;
        }
    }

    private void onUpdate(ComputerDetails details) {
        computers.put(details.uuid, details);
        showPcs();
        if (!details.uuid.equals(openId)) {
            return;
        }
        if (details.state == ComputerDetails.State.OFFLINE) {
            getHome().say(getString(R.string.lost_connection));
            onBack();
        } else if (details.state == ComputerDetails.State.ONLINE && details.pairState != PairState.PAIRED) {
            onBack();
        } else {
            showApps(details);
        }
    }

    private static boolean paired(ComputerDetails details) {
        return details.state == ComputerDetails.State.ONLINE && details.pairState == PairState.PAIRED;
    }

    private void showPcs() {
        List<HomePc> shown = new ArrayList<>();
        for (ComputerDetails details : computers.values()) {
            String status;
            if (details.state == ComputerDetails.State.OFFLINE) {
                status = getString(R.string.pico_pc_off);
            } else if (details.state != ComputerDetails.State.ONLINE) {
                status = getString(R.string.pico_pc_checking);
            } else if (details.pairState != PairState.PAIRED) {
                status = getString(R.string.pico_pc_pair);
            } else {
                String running = runningName(details);
                status = running == null ? getString(R.string.pico_pc_on)
                        : getString(R.string.pico_pc_running, running);
            }
            shown.add(new HomePc(details.uuid, details.name, status,
                    details.state == ComputerDetails.State.ONLINE));
        }
        getHome().setPcs(shown);
    }

    private static String runningName(ComputerDetails details) {
        if (details.runningGameId == 0) {
            return null;
        }
        for (NvApp app : read(details.rawAppList)) {
            if (app.getAppId() == details.runningGameId) {
                return app.getAppName();
            }
        }
        return "…";
    }

    private static List<NvApp> read(String raw) {
        if (raw == null) {
            return Collections.emptyList();
        }
        try {
            return NvHTTP.getAppListByReader(new StringReader(raw));
        } catch (Exception e) {
            LimeLog.warning("App list not read: " + e);
            return Collections.emptyList();
        }
    }

    @Override
    public void onPc(String id) {
        ComputerDetails details = computers.get(id);
        if (details == null) {
            return;
        }
        if (details.state != ComputerDetails.State.ONLINE) {
            onPcMore(id);
        } else if (details.pairState != PairState.PAIRED) {
            pair(details);
        } else {
            open(details);
        }
    }

    private void open(ComputerDetails details) {
        stopAppPolling();
        openId = details.uuid;
        appsRead = null;
        apps.clear();
        getHome().openPc(details.name);
        showApps(details);
        startAppPolling();
    }

    @Override
    public void onBack() {
        openId = null;
        stopAppPolling();
        getHome().closePc();
    }

    @Override
    public void onPcMore(String id) {
        ComputerDetails details = computers.get(id);
        if (details == null) {
            return;
        }
        Menu menu = new Menu();
        if (details.state != ComputerDetails.State.ONLINE) {
            menu.add(R.string.pico_wake, () -> wake(details));
        } else if (details.pairState != PairState.PAIRED) {
            menu.add(R.string.pcview_menu_pair_pc, () -> pair(details));
        } else {
            if (details.runningGameId != 0) {
                menu.add(R.string.applist_menu_resume, () -> start(details,
                        new NvApp("app", null, details.runningGameId, false), false));
                menu.add(R.string.applist_menu_quit, () -> quit(details));
            }
            menu.add(R.string.pico_apps, () -> open(details));
        }
        if (details.activeAddress != null && !details.nvidiaServer) {
            menu.add(R.string.pico_server_page, () -> HelpLauncher.launchUrl(this,
                    "https://" + details.activeAddress.address + ":" + (details.guessExternalPort() + 1)));
        }
        menu.add(R.string.pcview_menu_details, () ->
                getHome().tell(getString(R.string.title_details), details.toString()));
        menu.add(R.string.pcview_menu_delete_pc, () -> getHome().ask(details.name,
                getString(R.string.delete_pc_msg), Collections.emptyList(),
                getString(R.string.pcview_menu_delete_pc), values -> remove(details)));
        menu.show(details.name);
    }

    private void remove(ComputerDetails details) {
        if (manager == null) {
            return;
        }
        manager.removeComputer(details);
        new DiskAssetLoader(this).deleteAssetsForComputer(details.uuid);
        getSharedPreferences(AppView.HIDDEN_APPS_PREF_FILENAME, MODE_PRIVATE).edit()
                .remove(details.uuid).apply();
        computers.remove(details.uuid);
        showPcs();
    }

    private void wake(ComputerDetails details) {
        if (details.macAddress == null) {
            getHome().say(getString(R.string.wol_no_mac));
            return;
        }
        new Thread(() -> {
            int told;
            try {
                WakeOnLanSender.sendWolPacket(details);
                told = R.string.wol_waking_msg;
            } catch (Exception e) {
                told = R.string.wol_fail;
            }
            say(getString(told));
        }).start();
    }

    private void pair(ComputerDetails details) {
        if (manager == null || details.activeAddress == null) {
            getHome().say(getString(R.string.error_manager_not_running));
            return;
        }
        ComputerManagerService.ComputerManagerBinder binder = manager;
        String pin = PairingManager.generatePinString();
        getHome().tell(getString(R.string.pair_pairing_title), getString(R.string.pair_pairing_msg)
                + " " + pin + "\n\n" + getString(R.string.pair_pairing_help));
        stopPolling();
        new Thread(() -> {
            String failed = null;
            try {
                binder.waitForPollingStopped();
                NvHTTP http = new NvHTTP(ServerHelper.getCurrentAddressFromComputer(details),
                        details.httpsPort, binder.getUniqueId(), details.serverCert,
                        PlatformBinding.getCryptoProvider(this));
                if (http.getPairState() != PairState.PAIRED) {
                    PairingManager pairing = http.getPairingManager();
                    PairState result = pairing.pair(http.getServerInfo(true), pin, null);
                    if (result == PairState.PAIRED) {
                        // Pinned for the encrypted connection from now on.
                        binder.getComputer(details.uuid).serverCert = pairing.getPairedCert();
                        binder.invalidateStateForComputer(details.uuid);
                    } else if (result == PairState.PIN_WRONG) {
                        failed = getString(R.string.pair_incorrect_pin);
                    } else if (result == PairState.ALREADY_IN_PROGRESS) {
                        failed = getString(R.string.pair_already_in_progress);
                    } else {
                        failed = getString(details.runningGameId != 0
                                ? R.string.pair_pc_ingame : R.string.pair_fail);
                    }
                }
            } catch (Exception e) {
                LimeLog.warning("Pairing: " + e);
                failed = getString(R.string.pair_fail);
            }
            String message = failed;
            runOnUiThread(() -> {
                getHome().closeDialog();
                if (message != null) {
                    getHome().say(message);
                }
                startPolling();
                if (message == null) {
                    open(details);
                }
            });
        }).start();
    }

    @Override
    public void onAddPc() {
        getHome().ask(getString(R.string.pico_add_pc), "",
                Collections.singletonList(new HomeField(getString(R.string.ip_hint), "", false)),
                getString(R.string.pico_add), values -> add(values[0].trim()));
    }

    private void add(String address) {
        if (address.isEmpty()) {
            getHome().say(getString(R.string.addpc_enter_ip));
            return;
        }
        Uri uri = Uri.parse("art://" + address);
        if (uri.getHost() == null || uri.getHost().isEmpty()) {
            uri = Uri.parse("art://[" + address + "]");
        }
        if (manager == null || uri.getHost() == null || uri.getHost().isEmpty()) {
            getHome().say(getString(R.string.addpc_unknown_host));
            return;
        }
        ComputerManagerService.ComputerManagerBinder binder = manager;
        ComputerDetails details = new ComputerDetails();
        details.manualAddress = new ComputerDetails.AddressTuple(uri.getHost(),
                uri.getPort() == -1 ? NvHTTP.DEFAULT_HTTP_PORT : uri.getPort());
        getHome().say(getString(R.string.msg_add_pc));
        new Thread(() -> {
            int told;
            try {
                told = binder.addComputerBlocking(details) ? R.string.addpc_success : R.string.addpc_fail;
            } catch (IllegalArgumentException e) {
                told = R.string.addpc_unknown_host;
            } catch (InterruptedException e) {
                return;
            }
            say(getString(told));
        }).start();
    }

    // ---- what is on a PC -----------------------------------------------------------------------

    private void showApps(ComputerDetails details) {
        if (details.rawAppList != null && !details.rawAppList.equals(appsRead)) {
            appsRead = details.rawAppList;
            apps.clear();
            apps.addAll(read(details.rawAppList));
        }
        if (appsRead == null) {
            return;
        }
        List<HomeApp> shown = new ArrayList<>();
        for (NvApp app : apps) {
            shown.add(new HomeApp(app.getAppId(), app.getAppName(), app.getAppId() == details.runningGameId,
                    new CachedAppAssetLoader.LoaderTuple(details, app)));
        }
        getHome().setApps(shown);
    }

    private NvApp app(int id) {
        for (NvApp app : apps) {
            if (app.getAppId() == id) {
                return app;
            }
        }
        return null;
    }

    @Override
    public void onApp(int id) {
        ComputerDetails details = computers.get(openId);
        NvApp app = app(id);
        if (details == null || app == null) {
            return;
        }
        boolean virtual = PreferenceConfiguration.readPreferences(this).useVirtualDisplay;
        if (details.runningGameId == 0 || details.runningGameId == id) {
            start(details, app, virtual);
        } else {
            startInstead(details, app, virtual);
        }
    }

    /** Another app is running there, and it ends when this one starts. */
    private void startInstead(ComputerDetails details, NvApp app, boolean virtual) {
        getHome().ask(app.getAppName(), getString(R.string.applist_quit_confirmation),
                Collections.emptyList(), getString(R.string.pico_start),
                values -> start(details, app, virtual));
    }

    @Override
    public void onAppMore(int id) {
        ComputerDetails details = computers.get(openId);
        NvApp app = app(id);
        if (details == null || app == null) {
            return;
        }
        Menu menu = new Menu();
        if (details.runningGameId == id) {
            menu.add(R.string.applist_menu_resume, () -> start(details, app, false));
            menu.add(R.string.applist_menu_quit, () -> quit(details));
        } else if (details.runningGameId == 0) {
            menu.add(R.string.pico_start, () -> start(details, app, false));
            menu.add(R.string.pico_start_virtual, () -> start(details, app, true));
        } else {
            menu.add(R.string.pico_instead, () -> startInstead(details, app, false));
            menu.add(R.string.pico_instead_virtual, () -> startInstead(details, app, true));
        }
        menu.add(R.string.applist_menu_details, () ->
                getHome().tell(getString(R.string.title_details), app.toString()));
        menu.show(app.getAppName());
    }

    private void start(ComputerDetails details, NvApp app, boolean virtual) {
        if (manager == null || !paired(details) || details.activeAddress == null) {
            getHome().say(getString(R.string.pair_pc_offline));
            return;
        }
        if (virtual && !(details.vDisplaySupported && details.vDisplayDriverReady)) {
            getHome().ask(app.getAppName(), getString(details.vDisplaySupported
                            ? R.string.vdisplay_not_ready : R.string.vdisplay_not_supported),
                    Collections.emptyList(), getString(R.string.proceed),
                    values -> ServerHelper.doStart(this, app, details, manager, true));
            return;
        }
        ServerHelper.doStart(this, app, details, manager, virtual);
    }

    private void quit(ComputerDetails details) {
        getHome().ask(getString(R.string.applist_menu_quit), getString(R.string.applist_quit_confirmation),
                Collections.emptyList(), getString(R.string.applist_menu_quit), values -> {
                    ComputerManagerService.ComputerManagerBinder binder = manager;
                    new Thread(() -> {
                        boolean done = false;
                        try {
                            done = new NvHTTP(ServerHelper.getCurrentAddressFromComputer(details),
                                    details.httpsPort, binder.getUniqueId(), details.serverCert,
                                    PlatformBinding.getCryptoProvider(this)).quitApp();
                        } catch (Exception e) {
                            LimeLog.warning("Quit: " + e);
                        }
                        say(getString(done ? R.string.pico_quit_done : R.string.pico_quit_failed));
                        runOnUiThread(() -> {
                            if (poller != null) {
                                poller.pollNow();
                            }
                        });
                    }).start();
                });
    }

    /** From the disk, or from the PC and then from the disk. Not on the main thread. */
    @Override
    public Bitmap picture(Object source) {
        CachedAppAssetLoader.LoaderTuple wanted = (CachedAppAssetLoader.LoaderTuple) source;
        DiskAssetLoader disk = new DiskAssetLoader(this);
        ComputerManagerService.ComputerManagerBinder binder = manager;
        if (!disk.checkCacheExists(wanted) && binder != null && wanted.computer.activeAddress != null) {
            try (InputStream in = new NetworkAssetLoader(this, binder.getUniqueId()).getBitmapStream(wanted)) {
                if (in != null) {
                    disk.populateCacheWithStream(wanted, in);
                }
            } catch (Exception e) {
                LimeLog.warning("Cover: " + e);
            }
        }
        ScaledBitmap found = disk.checkCacheExists(wanted) ? disk.loadBitmapFromCache(wanted, 1) : null;
        return found == null ? null : found.bitmap;
    }

    // ---- settings ------------------------------------------------------------------------------

    private SharedPreferences prefs() {
        return PreferenceManager.getDefaultSharedPreferences(this);
    }

    private String[] texts(int array) {
        return getResources().getStringArray(array);
    }

    private static int at(String[] values, String value) {
        return Arrays.asList(values).indexOf(value);
    }

    /** The name of what is set, or the bare value of one that only the long list offers. */
    private String named(int names, int values, String value) {
        int i = at(texts(values), value);
        return i < 0 ? value : texts(names)[i];
    }

    private void showSettings() {
        SharedPreferences prefs = prefs();
        List<HomeSetting> rows = new ArrayList<>();
        rows.add(HomeSetting.header(getString(R.string.pico_3d)));
        String source = prefs.getString(SOURCE, "0");
        rows.add(new HomeSetting(SOURCE, getString(R.string.pico_set_source),
                named(R.array.render_mode_names, R.array.render_mode_values, source)));
        if ("0".equals(source)) {
            rows.add(new HomeSetting(LAYOUT, getString(R.string.pico_set_layout), named(
                    R.array.stereo_output_mode_names, R.array.stereo_output_mode_values,
                    prefs.getString(LAYOUT, "0"))));
        }
        rows.add(HomeSetting.header(getString(R.string.pico_set_picture)));
        rows.add(new HomeSetting(RESOLUTION, getString(R.string.pico_set_resolution), named(
                R.array.resolution_names, R.array.resolution_values,
                prefs.getString(RESOLUTION, "1280x720"))));
        rows.add(new HomeSetting(FPS, getString(R.string.pico_set_fps), named(
                R.array.fps_names, R.array.fps_values, prefs.getString(FPS, "60"))));
        rows.add(new HomeSetting(BITRATE, getString(R.string.pico_set_bitrate), mbps(bitrate() / 1000)));
        rows.add(new HomeSetting(HOST_AUDIO, getString(R.string.title_checkbox_host_audio),
                getString(prefs.getBoolean(HOST_AUDIO, false) ? R.string.yes : R.string.no)));
        rows.add(HomeSetting.header(getString(R.string.pico_set_app)));
        rows.add(new HomeSetting(LANGUAGE, getString(R.string.title_language_list), named(
                R.array.language_names, R.array.language_values, prefs.getString(LANGUAGE, "default"))));
        rows.add(new HomeSetting(PROFILES, getString(R.string.pico_set_profiles), ""));
        rows.add(new HomeSetting(ALL, getString(R.string.pico_set_all), getString(R.string.pico_set_all_how)));
        rows.add(new HomeSetting(HELP, getString(R.string.pico_help), ""));
        getHome().setSettings(rows);
    }

    private static String mbps(int value) {
        return value + " Mbps";
    }

    private int bitrate() {
        return prefs().getInt(BITRATE, PreferenceConfiguration.getDefaultBitrate(this));
    }

    @Override
    public void onSetting(String key) {
        switch (key) {
            case SOURCE:
                pick(key, R.string.pico_set_source, R.array.render_mode_names, R.array.render_mode_values, "0");
                break;
            case LAYOUT:
                pick(key, R.string.pico_set_layout, R.array.stereo_output_mode_names,
                        R.array.stereo_output_mode_values, "0");
                break;
            case RESOLUTION:
                pick(key, R.string.pico_set_resolution, R.array.resolution_names, R.array.resolution_values,
                        "1280x720");
                break;
            case FPS:
                pick(key, R.string.pico_set_fps, R.array.fps_names, R.array.fps_values, "60");
                break;
            case LANGUAGE:
                pick(key, R.string.title_language_list, R.array.language_names, R.array.language_values,
                        "default");
                break;
            case BITRATE:
                pickBitrate();
                break;
            case HOST_AUDIO:
                prefs().edit().putBoolean(key, !prefs().getBoolean(key, false)).apply();
                showSettings();
                break;
            case PROFILES:
                startActivity(new Intent(this, ProfilesActivity.class));
                break;
            case ALL:
                startActivity(new Intent(this, StreamSettings.class));
                break;
            case HELP:
                HelpLauncher.launchSetupGuide(this);
                break;
            default:
                break;
        }
    }

    private void pickBitrate() {
        List<String> names = new ArrayList<>();
        int now = -1;
        for (int i = 0; i < MBPS.length; i++) {
            names.add(mbps(MBPS[i]));
            if (MBPS[i] == bitrate() / 1000) {
                now = i;
            }
        }
        getHome().choose(getString(R.string.pico_set_bitrate), names, now, index -> {
            prefs().edit().putInt(BITRATE, MBPS[index] * 1000).apply();
            showSettings();
        });
    }

    private void pick(String key, int title, int names, int values, String usual) {
        String[] all = texts(values);
        getHome().choose(getString(title), Arrays.asList(texts(names)), at(all, prefs().getString(key, usual)),
                index -> {
                    SharedPreferences.Editor edit = prefs().edit().putString(key, all[index]);
                    if (key.equals(RESOLUTION) || key.equals(FPS)) {
                        // As the long list does: the right amount of data goes with the picture.
                        edit.putInt(BITRATE, PreferenceConfiguration.getDefaultBitrate(
                                key.equals(RESOLUTION) ? all[index] : prefs().getString(RESOLUTION, "1280x720"),
                                key.equals(FPS) ? all[index] : prefs().getString(FPS, "60")));
                    }
                    edit.apply();
                    showSettings();
                });
    }

    // ---- odds and ends -------------------------------------------------------------------------

    private void say(String text) {
        runOnUiThread(() -> getHome().say(text));
    }

    /** Lines of a menu, each with what it does. */
    private final class Menu {
        private final List<String> labels = new ArrayList<>();
        private final List<Runnable> acts = new ArrayList<>();

        void add(int label, Runnable act) {
            labels.add(getString(label));
            acts.add(act);
        }

        void show(String title) {
            getHome().choose(title, labels, -1, index -> acts.get(index).run());
        }
    }

    /** The decoder is chosen by the GPU's name, which PcView reads from a view; here from nothing. */
    private void noteRenderer() {
        GlPreferences saved = GlPreferences.readPreferences(this);
        if (saved.savedFingerprint.equals(Build.FINGERPRINT) && !saved.glRenderer.isEmpty()) {
            return;
        }
        new Thread(() -> {
            EGLDisplay display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
            int[] version = new int[2];
            if (!EGL14.eglInitialize(display, version, 0, version, 1)) {
                return;
            }
            EGLConfig[] configs = new EGLConfig[1];
            int[] count = new int[1];
            EGL14.eglChooseConfig(display, new int[]{EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                    EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT, EGL14.EGL_NONE}, 0, configs, 0, 1, count, 0);
            EGLContext context = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT,
                    new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE}, 0);
            EGLSurface surface = EGL14.eglCreatePbufferSurface(display, configs[0],
                    new int[]{EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE}, 0);
            if (EGL14.eglMakeCurrent(display, surface, surface, context)) {
                String name = GLES20.glGetString(GLES20.GL_RENDERER);
                if (name != null) {
                    saved.glRenderer = name;
                    saved.savedFingerprint = Build.FINGERPRINT;
                    saved.writePreferences();
                    LimeLog.info("Fetched GL Renderer: " + name);
                }
            }
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
            EGL14.eglDestroySurface(display, surface);
            EGL14.eglDestroyContext(display, context);
        }).start();
    }
}
