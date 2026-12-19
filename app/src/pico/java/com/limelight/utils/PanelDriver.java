package com.limelight.utils;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.preference.PreferenceManager;
import android.util.Log;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.View;
import android.widget.Toast;

import com.limelight.Game;
import com.limelight.R;
import com.limelight.binding.input.KeyboardTranslator;
import com.limelight.preferences.PreferenceConfiguration;
import com.limelight.ui.StreamContainer;
import com.limelight.ui.StreamOverlay;
import com.limelight.PicoHome;
import com.nautymac.picostereo.PicoButton;
import com.nautymac.picostereo.PicoHost;
import com.nautymac.picostereo.PicoIcons;
import com.nautymac.picostereo.PicoRow;
import com.nautymac.picostereo.PicoScreen;
import com.nautymac.picostereo.PicoStereo;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * PICO headset build of the panel driver.
 *
 * A headset has no panel to weave for: each eye has its own display. What this driver does
 * instead is hand the decoder a surface of the headset's stereo screen window (the :picostereo
 * module), which shows the left half of each frame to the left eye and the right half to the
 * right. The split of work:
 *
 *   this class   : open the screen for a stream, pass its surface to the decoder, relay 3D
 *                  on/off and the input that lands on the screen window (keys, gamepad, and
 *                  pinches on the picture, which become a direct mouse on the PC)
 *                  the bar under the picture (back, 3D, keyboard, right click, menu), and
 *                  the stream's menus and messages, which would otherwise come up in the
 *                  activity's window, behind the picture (StreamOverlay)
 *   :picostereo  : the window, the per-eye panel, and the headset's own 2D-to-3D converter
 *
 * Two settings are read here rather than passed in, because the shared code describes them in
 * panel terms:
 *
 *   3D Output (stereo_output_mode) : 0 flat, 1 side by side, 2 top and bottom -- how the two
 *                                    eyes sit in the frames the host sends
 *   3D Source (render_mode)        : 0 as sent, anything else = the headset converts a flat
 *                                    stream into a pair
 *
 * Both can change while the stream runs. The eye layout is only a property of how the surface is
 * shown. The converter needs a surface of its own, so the decoder is moved to it, by way of a
 * surface that shows nothing for the moment in between (MediaCodecDecoderRenderer.moveOutput).
 * What the viewer picks during a stream is written back to the settings.
 */
public final class PanelDriver {

    private static final String TAG = "PanelDriver";

    /** Receives the surface the stream should be decoded into, once the screen has one. */
    public interface SurfaceListener {
        void onPanelSurfaceReady(Surface surface);
    }

    /** Declared to match the other drivers; the conversion here takes the decoder's frames. */
    public interface ConversionListener {
        void onConversionInputReady(Surface input, int width, int height);
    }

    // Game and StreamContainer both ask for a driver, and there is one screen window.
    private static PanelDriver instance;

    // Kept as state for the debug report, which is sent long after the log has moved on.
    private static volatile String screenNote = "not opened yet";

    private final Context appContext;
    private WeakReference<Activity> activityRef = new WeakReference<>(null);
    private WeakReference<View> streamViewRef = new WeakReference<>(null);

    private PicoScreen screen;
    private boolean surfaceDelivered;
    private boolean converting;
    private int layout = PicoScreen.LAYOUT_MONO;
    private int frameWidth;
    private int frameHeight;
    private float frameRate = 60f;

    // Where a pinch lands while the two halves of the PC's screen go to the two eyes. One eye
    // then sees only half of that screen. On a desktop or in a video player the spot looked at
    // is in that half; a game drawn in 3D squeezes itself into each half and still takes the
    // mouse over the whole screen. The picture does not tell which, so the viewer does.
    public static final String PREFS = "pico_screen";
    private static final String CLICK_WHOLE = "click_whole_screen";
    public static final String CONVERT_DEPTH = "convert_depth";
    private boolean clickWhole;

    // The next pinch on the picture is a right click.
    private boolean rightClickNext;

    // What a pinch is on the PC: a finger on its screen, or its mouse.
    public static final String PINCH_MOUSE = "pinch_is_mouse";
    private boolean pinchMouse;
    // The PC of this stream does not take touches.
    private boolean noTouch;
    // What the pinch that is on its way began as.
    private boolean pinchAsMouse;

    // Gamepads work the mouse and a video's keys.
    public static final String PAD_MOUSE = "pad_is_mouse";
    private boolean padMouse;
    // How fast a stick moves the pointer then: 0 slow, 1 as usual, 2 fast.
    public static final String PAD_SPEED = "pad_pointer_speed";
    public static final int PAD_SPEED_USUAL = 1;
    private static final float[] PAD_SPEEDS = {0.55f, 1f, 1.8f};
    private int padSpeed;

    // Buttons for a video on the PC, by the keys that Netflix and YouTube share.
    public static final String VIDEO_BUTTONS = "video_buttons";
    private boolean videoButtons;

    // 3D on/off. Game switches it off on its way through onPause; see onPause below.
    private boolean threeD = true;
    private boolean threeDBeforeLastOff = true;
    private long lastOffAt;

    private PanelDriver(Context context) {
        this.appContext = context.getApplicationContext();
        clickWhole = prefs().getBoolean(CLICK_WHOLE, false);
        pinchMouse = prefs().getBoolean(PINCH_MOUSE, false);
        padMouse = prefs().getBoolean(PAD_MOUSE, false);
        padSpeed = Math.max(0, Math.min(PAD_SPEEDS.length - 1, prefs().getInt(PAD_SPEED, PAD_SPEED_USUAL)));
        videoButtons = prefs().getBoolean(VIDEO_BUTTONS, true);
    }

    private SharedPreferences prefs() {
        return appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** A few lines for the debug report, in the same shape as the other drivers'. */
    public static String status() {
        PanelDriver driver = instance;
        StringBuilder out = new StringBuilder();
        out.append("  driver       : PICO stereo screen\n");
        out.append("  screen       : ").append(screenNote).append('\n');
        if (driver != null) {
            out.append("  stream frame : ").append(driver.frameWidth).append('x')
                    .append(driver.frameHeight).append('\n');
            out.append("  eye layout   : ").append(layoutName(driver.layout)).append('\n');
            out.append("  2D to 3D     : ").append(driver.converting ? "asked for" : "off")
                    .append('\n');
            out.append("  3d wanted    : ").append(driver.threeD).append('\n');
            out.append("  clicks       : ")
                    .append(driver.clickWhole ? "over the whole PC screen" : "where one looks")
                    .append('\n');
        }
        return out.toString();
    }

    private static String layoutName(int layout) {
        switch (layout) {
            case PicoScreen.LAYOUT_SBS:
                return "side by side";
            case PicoScreen.LAYOUT_TB:
                return "top and bottom";
            default:
                return "flat";
        }
    }

    public static synchronized PanelDriver get(Context context) {
        if (instance == null) {
            instance = new PanelDriver(context);
        }
        if (context instanceof Activity) {
            instance.activityRef = new WeakReference<>((Activity) context);
        }
        return instance;
    }

    // What the headset's assistant asks for (PicoActions). Main thread.

    public static final int CHOSEN = 0;
    public static final int NO_STREAM = 1;
    public static final int UNKNOWN = 2;

    /** The screen of the stream that is up, or null. */
    public static PicoScreen activeScreen() {
        return instance == null ? null : instance.screen;
    }

    public static boolean stopStream() {
        Game game = activeScreen() == null ? null : instance.game();
        if (game == null) {
            return false;
        }
        game.disconnect();
        return true;
    }

    public static int chooseLayout(String name) {
        PicoScreen current = activeScreen();
        if (current == null) {
            return NO_STREAM;
        }
        switch (name) {
            case "flat":
                instance.choose(PicoScreen.LAYOUT_MONO, false);
                break;
            case "side_by_side":
                instance.choose(PicoScreen.LAYOUT_SBS, false);
                break;
            case "top_and_bottom":
                instance.choose(PicoScreen.LAYOUT_TB, false);
                break;
            case "convert_2d":
                instance.choose(PicoScreen.LAYOUT_MONO, true);
                break;
            default:
                return UNKNOWN;
        }
        return CHOSEN;
    }

    /** Shows the stream in another way from now on, also the next time. Main thread. */
    private void choose(int wanted, boolean convert) {
        PicoScreen current = screen;
        if (current == null) {
            return;
        }
        PreferenceManager.getDefaultSharedPreferences(appContext).edit()
                .putString("render_mode_list", convert ? "1" : "0")
                .putString("stereo_output_mode_list", wanted == PicoScreen.LAYOUT_SBS ? "1"
                        : wanted == PicoScreen.LAYOUT_TB ? "2" : "0")
                .apply();
        boolean other = convert != converting;
        layout = wanted;
        converting = convert;
        threeD = true;
        if (other) {
            current.reconfigure(config());
        } else {
            current.setLayout(wanted);
        }
        apply3D();
    }

    private PicoScreen.Config config() {
        return new PicoScreen.Config(frameWidth, frameHeight,
                eyeAspect(frameWidth, frameHeight, layout), layout, converting, false, frameRate);
    }

    /** Always: on a headset the picture is on the stereo screen for every stream. */
    public boolean ownsInterlacing() {
        return true;
    }

    public View createStreamView(Context context, int width, int height,
                                 final SurfaceListener listener) {
        try {
            PreferenceConfiguration prefs = PreferenceConfiguration.readPreferences(context);
            frameWidth = width;
            frameHeight = height;
            converting = prefs.renderMode != 0;
            if (converting) {
                // The converter is handed flat frames; what the screen shows is its output.
                layout = PicoScreen.LAYOUT_MONO;
            } else if (prefs.stereoOutputMode == 1) {
                layout = PicoScreen.LAYOUT_SBS;
            } else if (prefs.stereoOutputMode == 2) {
                layout = PicoScreen.LAYOUT_TB;
            } else {
                layout = PicoScreen.LAYOUT_MONO;
            }
            noTouch = false;
            surfaceDelivered = false;
            threeD = true;

            frameRate = prefs.fps > 0 ? prefs.fps : 60f;
            screen = PicoStereo.open(context, config(), new ScreenListener(listener));
            screen.setDepth(convertDepth());
            screenNote = "opened for " + width + "x" + height + ", " + layoutName(layout)
                    + (converting ? ", 2D to 3D asked for" : "");
            Log.i(TAG, "Stereo screen " + screenNote);
            rightClickNext = false;
            StreamOverlay.setHost(new Overlay(screen));
            screen.showStatus(context.getString(R.string.conn_establishing_msg));
            updateBar();

            PicoStreamView view = new PicoStreamView(context, screen.getHosted());
            streamViewRef = new WeakReference<View>(view);
            return view;
        } catch (Throwable t) {
            Log.w(TAG, "Could not open the stereo screen", t);
            screenNote = "could not be opened: " + t;
            return null;
        }
    }

    /**
     * The shape one eye should see. A frame that is far wider than a screen holds two
     * full-width eyes side by side, and one that is taller than wide holds two stacked; a
     * half-width pair has the shape of the frame itself.
     */
    private static float eyeAspect(int width, int height, int layout) {
        float frame = height > 0 ? (float) width / height : 16f / 9f;
        if (layout == PicoScreen.LAYOUT_SBS && frame > 2.6f) {
            return frame / 2f;
        }
        if (layout == PicoScreen.LAYOUT_TB && frame < 1.05f) {
            return frame * 2f;
        }
        return frame;
    }

    private final class ScreenListener implements PicoScreen.Listener {
        private final SurfaceListener target;

        ScreenListener(SurfaceListener target) {
            this.target = target;
        }

        @Override
        public void onSurfaceReady(Surface surface, int width, int height) {
            if (surfaceDelivered) {
                Game game = game();
                if (game == null || !game.moveVideo(surface)) {
                    Log.w(TAG, "The stream could not be moved to the new surface");
                    if (screen != null) {
                        screen.showStatus(text(R.string.pico_reconnect));
                    }
                }
                return;
            }
            surfaceDelivered = true;
            target.onPanelSurfaceReady(surface);
        }

        @Override
        public void onSurfaceLost() {
            if (surfaceDelivered && game() != null) {
                game().moveVideo(null);
            }
        }

        @Override
        public void onScreenClosed() {
            screenNote = "closed by the viewer";
            screen = null;
            StreamOverlay.setHost(null);
            Activity activity = activityRef.get();
            if (activity != null && !activity.isFinishing()) {
                Toast.makeText(activity, R.string.pico_screen_closed, Toast.LENGTH_LONG).show();
                activity.finish();
            }
        }

        @Override
        public void onScreenVisible(boolean visible) {
            // The stream's own activity is still there and is told the same by the system.
        }

        @Override
        public boolean onConverterFailed(String reason) {
            screenNote = "2D to 3D failed: " + reason;
            Log.w(TAG, "The headset's converter is not available: " + reason);
            // The screen says so itself and carries on flat; the wish stays in the settings.
            converting = false;
            if (screen != null && screen.isPanelOpen()) {
                showSettings();
            }
            return true;
        }

        @Override
        public boolean onTouch(int action, float x, float y) {
            // A pinch on the picture is a direct mouse on the PC: click where one looks.
            if (!converting && threeD && !clickWhole) {
                if (layout == PicoScreen.LAYOUT_SBS) {
                    x /= 2f;
                } else if (layout == PicoScreen.LAYOUT_TB) {
                    y /= 2f;
                }
            }
            if (action == MotionEvent.ACTION_DOWN) {
                pinchAsMouse = pinchMouse || noTouch || rightClickNext;
            }
            Game game = game();
            if (!pinchAsMouse && game != null) {
                if (game.handleScreenTouch(action, x, y)) {
                    return true;
                }
                if (action != MotionEvent.ACTION_DOWN) {
                    return false;
                }
                // An older Sunshine, or a PC that is not Windows.
                noTouch = true;
                pinchAsMouse = true;
            }
            return click(action, x, y);
        }

        private boolean click(int action, float x, float y) {
            Activity activity = activityRef.get();
            boolean handled = activity instanceof Game
                    && ((Game) activity).handleScreenPointer(action, x, y, rightClickNext);
            if (rightClickNext && (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL)) {
                rightClickNext = false;
                updateBar();
            }
            return handled;
        }

        @Override
        public boolean onKeyEvent(KeyEvent event) {
            Activity activity = activityRef.get();
            if (!(activity instanceof StreamContainer.InputCallbacks)) {
                return false;
            }
            StreamContainer.InputCallbacks input = (StreamContainer.InputCallbacks) activity;
            if (event.getAction() == KeyEvent.ACTION_MULTIPLE) {
                // A character no key stands for, such as a Korean one.
                return activity instanceof Game && ((Game) activity).handleKeyMultiple(event);
            }
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                return input.handleKeyDown(event);
            }
            if (event.getAction() == KeyEvent.ACTION_UP) {
                return input.handleKeyUp(event);
            }
            return false;
        }

        @Override
        public boolean onMotionEvent(MotionEvent event) {
            Activity activity = activityRef.get();
            View view = streamViewRef.get();
            if (activity instanceof View.OnGenericMotionListener && view != null) {
                return ((View.OnGenericMotionListener) activity).onGenericMotion(view, event);
            }
            return false;
        }

        @Override
        public boolean onText(CharSequence text) {
            Activity activity = activityRef.get();
            return activity instanceof StreamContainer.InputCallbacks
                    && ((StreamContainer.InputCallbacks) activity).handleCommitText(text);
        }

        @Override
        public boolean onDeleteText(int before) {
            Activity activity = activityRef.get();
            return activity instanceof StreamContainer.InputCallbacks
                    && ((StreamContainer.InputCallbacks) activity).handleDeleteSurroundingText(before, 0);
        }
    }

    private String text(int id) {
        return appContext.getString(id);
    }

    /**
     * The same bar as in DepthFlix: the way back, what is used now and then, and the settings.
     * A short pinch on the picture belongs to the PC, so the bar comes with one that is held.
     */
    private void updateBar() {
        PicoScreen current = screen;
        if (current == null) {
            return;
        }
        List<PicoButton> back = new ArrayList<>();
        back.add(new PicoButton(PicoIcons.BACK, text(R.string.pico_back), true, this::goBack));
        List<PicoButton> rest = new ArrayList<>();
        if (videoButtons) {
            back.add(keyButton(PicoIcons.REWIND, R.string.pico_rewind, KeyboardTranslator.VK_LEFT, true));
            back.add(keyButton(PicoIcons.PLAY_PAUSE, R.string.pico_play, KeyboardTranslator.VK_SPACE, false));
            back.add(keyButton(PicoIcons.FORWARD, R.string.pico_forward, KeyboardTranslator.VK_RIGHT, true));
            rest.add(keyButton(PicoIcons.NEXT, R.string.pico_skip_intro, KeyboardTranslator.VK_S, false));
            rest.add(keyButton(PicoIcons.FULLSCREEN, R.string.pico_fullscreen,
                    KeyboardTranslator.VK_A + ('F' - 'A'), false));
        }
        rest.addAll(Arrays.asList(
                new PicoButton(PicoIcons.KEYBOARD, text(R.string.pico_keyboard), false,
                        current::toggleKeyboard),
                new PicoButton(PicoIcons.RIGHT_CLICK, text(R.string.pico_right_click), false, () -> {
                    rightClickNext = !rightClickNext;
                    updateBar();
                    if (rightClickNext) {
                        current.showMessage(text(R.string.pico_right_click_hint));
                    }
                }, rightClickNext),
                new PicoButton(PicoIcons.MENU, text(R.string.pico_menu), false, this::showMenu),
                new PicoButton(PicoIcons.SETTINGS, text(R.string.pico_settings), true, () -> {
                    if (current.isPanelOpen()) {
                        current.closePanel();
                    } else {
                        showSettings();
                    }
                })));
        current.setBar(PicoScreen.BAR_HOLD, back, rest);
    }

    /** Presses a key on the PC; it goes to the window that is in front there. */
    private PicoButton keyButton(int icon, int label, int key, boolean repeats) {
        return new PicoButton(icon, text(label), false, () -> {
            if (game() != null) {
                game().sendKeys(new short[]{(short) key});
                Log.i(TAG, "key " + key + " for the PC");
            }
        }, false, repeats);
    }

    private Game game() {
        Activity activity = activityRef.get();
        return activity instanceof Game ? (Game) activity : null;
    }

    /** Closes what is open beside the picture; with nothing open, goes back to the PC's apps. */
    private void goBack() {
        if (screen != null && screen.isPanelOpen()) {
            screen.closePanel();
        } else if (game() != null) {
            game().disconnect();
        }
    }

    private void showMenu() {
        if (game() != null) {
            game().showGameMenu(null);
        }
    }

    private void showSettings() {
        PicoScreen current = screen;
        if (current == null) {
            return;
        }
        List<PicoRow> rows = new ArrayList<>();
        // In the order and under the names of the first window's settings (PicoSettings).
        // 3D can be off altogether (a key on a controller does that); the picture is flat then.
        int shown = threeD ? layout : PicoScreen.LAYOUT_MONO;
        boolean shownConverted = threeD && converting;
        rows.add(PicoRow.header(text(R.string.pico_3d)));
        rows.add(layoutRow(R.string.pico_3d_convert, R.string.pico_3d_convert_how,
                shownConverted, PicoScreen.LAYOUT_MONO, true));
        if (shownConverted) {
            int depth = convertDepth();
            rows.add(PicoRow.stepper(text(R.string.pico_depth),
                    text(depth == PicoScreen.DEPTH_SUBTLE ? R.string.pico_depth_subtle
                            : depth == PicoScreen.DEPTH_STRONG ? R.string.pico_depth_strong
                            : R.string.pico_depth_moderate),
                    () -> turnDepth(-1), () -> turnDepth(1)));
        }
        rows.add(layoutRow(R.string.pico_layout_sbs, R.string.pico_3d_pair_source,
                shown == PicoScreen.LAYOUT_SBS, PicoScreen.LAYOUT_SBS, false));
        rows.add(layoutRow(R.string.pico_layout_tb, R.string.pico_3d_pair_source,
                shown == PicoScreen.LAYOUT_TB, PicoScreen.LAYOUT_TB, false));
        rows.add(layoutRow(R.string.pico_layout_flat, 0,
                shown == PicoScreen.LAYOUT_MONO && !shownConverted, PicoScreen.LAYOUT_MONO, false));
        if (shown != PicoScreen.LAYOUT_MONO) {
            rows.add(PicoRow.header(text(R.string.pico_click)));
            rows.add(PicoRow.option(text(R.string.pico_click_seen),
                    text(R.string.pico_click_seen_when), !clickWhole, () -> setClickWhole(false)));
            rows.add(PicoRow.option(text(R.string.pico_click_whole),
                    text(R.string.pico_click_whole_when), clickWhole, () -> setClickWhole(true)));
        }
        rows.add(PicoRow.header(text(R.string.pico_pinch)));
        rows.add(PicoRow.option(text(R.string.pico_pinch_touch), text(R.string.pico_pinch_touch_how),
                !pinchMouse, () -> setPinchMouse(false)));
        rows.add(PicoRow.option(text(R.string.pico_pinch_mouse), text(R.string.pico_pinch_mouse_how),
                pinchMouse, () -> setPinchMouse(true)));
        rows.add(PicoRow.header(text(R.string.pico_pad)));
        rows.add(PicoRow.option(text(R.string.pico_pad_gamepad), text(R.string.pico_pad_gamepad_how),
                !padMouse, () -> setPadMouse(false)));
        rows.add(PicoRow.option(text(R.string.pico_pad_remote), text(R.string.pico_pad_remote_how),
                padMouse, () -> setPadMouse(true)));
        if (padMouse) {
            rows.add(PicoRow.stepper(text(R.string.pico_pad_speed),
                    text(padSpeed <= 0 ? R.string.pico_speed_slow
                            : padSpeed == 1 ? R.string.pico_speed_normal : R.string.pico_speed_fast),
                    () -> turnPadSpeed(-1), () -> turnPadSpeed(1)));
            rows.add(PicoRow.text(text(R.string.pico_pad_keys)));
        }
        rows.add(PicoRow.header(text(R.string.pico_screen)));
        rows.add(PicoRow.stepper(text(R.string.pico_size), current.getSizeText(),
                () -> resize(-1), () -> resize(1)));
        rows.add(PicoRow.action(text(R.string.pico_reset_place), "", () -> {
            current.closePanel();
            current.resetPlace();
        }));
        rows.add(PicoRow.header(text(R.string.pico_bar)));
        rows.add(PicoRow.toggle(text(R.string.pico_video_buttons), videoButtons, () -> {
            videoButtons = !videoButtons;
            prefs().edit().putBoolean(VIDEO_BUTTONS, videoButtons).apply();
            updateBar();
            showSettings();
        }));
        // What this stream was started with; it is the PC's own when the PC has settings.
        PreferenceConfiguration with = PreferenceConfiguration.readPreferences(appContext);
        rows.add(PicoRow.header(text(R.string.pico_set_quality)));
        rows.add(PicoRow.text(appContext.getString(R.string.pico_stream_quality, with.width + "x" + with.height,
                String.valueOf(with.fps), String.valueOf(with.bitrate / 1000))));
        current.showPanel(text(R.string.pico_settings), rows, null);
    }

    private PicoRow layoutRow(int label, int explanation, boolean on, int wanted, boolean convert) {
        return PicoRow.option(text(label), explanation == 0 ? "" : text(explanation), on, () -> {
            choose(wanted, convert);
            showSettings();
        });
    }

    /** How deep the headset's converter makes the stream, 1 to 3 as in PICO's own player. */
    private int convertDepth() {
        return appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getInt(CONVERT_DEPTH, PicoScreen.DEPTH_MODERATE);
    }

    private void turnDepth(int steps) {
        int depth = Math.max(PicoScreen.DEPTH_SUBTLE,
                Math.min(PicoScreen.DEPTH_STRONG, convertDepth() + steps));
        appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putInt(CONVERT_DEPTH, depth).apply();
        if (screen != null) {
            screen.setDepth(depth);
            showSettings();
        }
    }

    private void resize(int steps) {
        if (screen != null) {
            screen.changeSize(steps);
            showSettings();
        }
    }

    private void setPadMouse(boolean mouse) {
        padMouse = mouse;
        prefs().edit().putBoolean(PAD_MOUSE, mouse).apply();
        if (game() != null) {
            game().setPadAsMouse(mouse);
        }
        showSettings();
    }

    private void turnPadSpeed(int steps) {
        padSpeed = Math.max(0, Math.min(PAD_SPEEDS.length - 1, padSpeed + steps));
        prefs().edit().putInt(PAD_SPEED, padSpeed).apply();
        if (game() != null) {
            game().setPadPointerSpeed(PAD_SPEEDS[padSpeed]);
        }
        showSettings();
    }

    private void setPinchMouse(boolean mouse) {
        pinchMouse = mouse;
        prefs().edit().putBoolean(PINCH_MOUSE, mouse).apply();
        showSettings();
    }

    private void setClickWhole(boolean whole) {
        clickWhole = whole;
        appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putBoolean(CLICK_WHOLE, whole).apply();
        showSettings();
    }

    /** The stream's menus and messages, on the screen instead of behind it. */
    private final class Overlay implements StreamOverlay.Host {
        private final PicoScreen on;
        private boolean hinted;

        Overlay(PicoScreen on) {
            this.on = on;
        }

        @Override
        public void showMenu(String title, List<String> labels, StreamOverlay.OnPick onPick,
                             Runnable back) {
            List<PicoRow> rows = new ArrayList<>();
            for (int i = 0; i < labels.size(); i++) {
                final int which = i;
                rows.add(PicoRow.action(labels.get(i), "", () -> {
                    on.closePanel();
                    onPick.onPick(which);
                }));
            }
            on.showPanel(title, rows, back);
        }

        @Override
        public void hideMenu() {
            on.closePanel();
        }

        @Override
        public boolean isMenuOpen() {
            return on.isPanelOpen();
        }

        @Override
        public void ask(String title, String message, String yes, Runnable onYes) {
            on.showPanel(title, Arrays.asList(
                    PicoRow.text(message),
                    PicoRow.action(yes, "", () -> {
                        on.closePanel();
                        onYes.run();
                    }),
                    PicoRow.action(text(R.string.no), "", on::closePanel)), null);
        }

        @Override
        public void showNotice(String title, String message, Runnable onOk) {
            on.showPanel(title, Arrays.asList(
                    PicoRow.text(message),
                    PicoRow.action(text(android.R.string.ok), "", () -> {
                        on.closePanel();
                        if (onOk != null) {
                            onOk.run();
                        }
                    })), null);
        }

        @Override
        public void showMessage(CharSequence message) {
            on.showMessage(message.toString());
        }

        @Override
        public void setStatus(String status) {
            on.showStatus(status);
            if (status == null && !hinted) {
                // The PC's picture is there: the bar for a moment, and how to get it back.
                hinted = true;
                if (game() != null) {
                    game().setPadPointerSpeed(PAD_SPEEDS[padSpeed]);
                    if (padMouse) {
                        game().setPadAsMouse(true);
                    }
                }
                on.holdBar(true);
                on.holdBar(false);
                on.showMessage(text(R.string.pico_hold_hint));
            }
        }

        @Override
        public void setPerformance(String figures) {
            on.showInfo(figures);
        }

        @Override
        public void toggleKeyboard() {
            on.toggleKeyboard();
        }
    }

    /** The headset's converter takes the decoder's frames directly; nothing is drawn for it. */
    public boolean startConversion(Context context, Surface out, int eyeWidth, int eyeHeight,
                                   float strength, ConversionListener listener) {
        return false;
    }

    /** Called when the app is paused. The converter belongs to the screen and stays with it. */
    public void stopConversion() {
    }

    /** The layout comes from the settings (createStreamView); nothing more to learn here. */
    public void setStereoContent(boolean sideBySide) {
    }

    public void setSourceSize(int width, int height) {
        frameWidth = width;
        frameHeight = height;
    }

    /** No second view to slide: the two eyes are shown exactly as the frames hold them. */
    public void setConvergence(float ratio) {
    }

    /** Not offered yet: the screen shows the left half to the left eye. */
    public void setEyeSwap(boolean swap) {
    }

    /** The PC app being streamed. Kept only so the shape matches the other drivers. */
    public void setApp(String key) {
    }

    public void set3DMode(boolean enabled) {
        if (!enabled) {
            threeDBeforeLastOff = threeD;
            lastOffAt = SystemClock.uptimeMillis();
        }
        threeD = enabled;
        apply3D();
    }

    public void onResume() {
    }

    /**
     * Game switches 3D off just before it calls this, which is right for a panel that would
     * otherwise split the next app's picture between the eyes. Here the app's window is paused
     * whenever the viewer does something else with it while the screen window carries on, and
     * the screen is its own window, so that switch-off is undone.
     */
    public void onPause() {
        if (!threeD && SystemClock.uptimeMillis() - lastOffAt < 100) {
            threeD = threeDBeforeLastOff;
            apply3D();
        }
    }

    public void onWindowFocusChanged(boolean hasFocus) {
    }

    private void apply3D() {
        PicoScreen current = screen;
        if (current != null) {
            current.setStereoEnabled(threeD);
        }
    }

    // The stream's activity in a window of the headset's own, with the picture inside it
    // (PicoHost). Game calls these; on other devices they do nothing.

    /** First thing in Game.onCreate. True: this instance only passed the stream on and must end. */
    public static boolean passOn(androidx.activity.ComponentActivity game) {
        // For looking into trouble: `adb shell setprop log.tag.LumelightOldWindows DEBUG` brings
        // back the windows as they were (the stream's own, and one for the picture).
        if (Log.isLoggable("LumelightOldWindows", Log.DEBUG)) {
            Log.i(TAG, "The stream keeps its plain window: LumelightOldWindows is set");
            return false;
        }
        return PicoHost.passOn(game);
    }

    /** Whether this instance came up in the headset's own kind of window. */
    public static boolean hosts(androidx.activity.ComponentActivity game) {
        return PicoHost.isHosted(game);
    }

    /** In place of setContentView. False: the window is a plain one, set the view as usual. */
    public static boolean setContent(androidx.activity.ComponentActivity game, View content) {
        if (!PicoHost.setContent(game, content)) {
            return false;
        }
        hostedGame = new WeakReference<>(game);
        // The stream has the window now; the first window would stand beside it.
        PicoHome.leaveToStream();
        return true;
    }

    private static WeakReference<androidx.activity.ComponentActivity> hostedGame = new WeakReference<>(null);

    /** The stream is over: the screen window goes with it. */
    public static synchronized void shutdown() {
        androidx.activity.ComponentActivity hosted = hostedGame.get();
        hostedGame = new WeakReference<>(null);
        if (hosted != null) {
            PicoHost.release(hosted);
            // Its window goes with it, so the first window comes back.
            PicoHome.back(hosted.getApplicationContext());
        }
        StreamOverlay.setHost(null);
        PanelDriver driver = instance;
        if (driver != null && driver.screen != null) {
            PicoScreen closing = driver.screen;
            driver.screen = null;
            screenNote = "closed with the stream";
            closing.close();
        }
    }
}
