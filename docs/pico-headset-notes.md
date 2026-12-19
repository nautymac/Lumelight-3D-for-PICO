# PICO headset build (PICO OS 6, Space Pro)

Branch `pico-main`, flavour `pico`. Started 2026-12-14 on the PICO emulator 6.3.0; not yet run
on a headset.

## What it is

The app stays an ordinary Android app. PICO OS shows its activities as flat windows, exactly as
it shows any phone app. One thing is added: a second window, the **stereo screen**, which takes a
video `Surface` and shows the left half of each frame to the left eye and the right half to the
right. The stream is decoded straight into that surface. Nothing is captured from the display.

```
decoder ──► stereo screen surface ──► PICO VideoMaterial (flat / side by side / top-bottom)
decoder ──► headset 2D-to-3D converter ──► stereo screen surface      (3D Source = 2D to 3D)
```

| Piece | Where |
|---|---|
| Stereo screen window, per-eye panel, converter bridge, self-test | `picostereo/` (Kotlin, PICO Spatial SDK 6.3.4) |
| Panel driver for PICO | `app/src/pico/java/com/limelight/utils/PanelDriver.java` |
| The one change in shared code | `StreamContainer.init`: on PICO the driver owns the picture for every stream |

`picostereo/` is shared, file for file, with the PICO build of DepthFlix (`pico` branch of
nautymac/DepthFlix, `app3d/picostereo`). Change it in one and copy it to the other.

## The screen as the viewer has it (2026-12-15)

The first version was a tablet's screens in windows: the picture opened above one's head and an
empty control window stood straight ahead. Now:

- **The picture is straight ahead**, one 16:9 window in front of the app's own, covering it. It
  opens 78 degrees wide (1600 dp) and goes from 52 to 105 in the 3D panel. PICO OS keeps a window's
  apparent size when it is pushed away and limits how far it goes. Measured: it opens at
  1.685 m, where 1920 dp are 88 degrees.
- **Nothing to pick from lies over the picture.** For an open panel the picture shrinks and moves
  aside (`PictureArea`), and a pinch on it closes the panel instead of clicking on the PC. With the
  panel over the picture one could not tell which of the two a glance would hit (seen on the
  headset).
- **Under it is the same bar as in DepthFlix**, gone while it is not used. A short pinch on the
  picture is a click on the PC, so a pinch that is *held still* (0.6 s) brings the bar and sends it
  away (`PicoScreen.BAR_HOLD`). The bar has back, the keys of a video
  (left, space, right, S, F), keyboard, right click (for the next pinch), drag, the PC's menu and
  settings; 3D and the screen size are in the settings panel. Back closes an open panel
  first; with none open it ends the stream and returns to the apps.
- **Nothing may be shown on the activity while a stream is open**: a dialog or toast there is
  behind the picture. `StreamOverlay` carries the menu, questions, errors, progress, toasts and
  performance figures to the screen. Only the PICO driver sets a host; without one, every other
  device behaves as before.
- The menu leaves out what works on the activity's own window (zoom, on-screen buttons, touch
  modes, rotation).
- **The first window is the headset's own kind** (`PicoHome` on `:picohome`, SpatialUI on glass): the
  PCs, what is on one of them, and the settings one changes often. It does the work of `PcView` and
  `AppView`, which stay for shortcuts and links; whatever opens `PcView` ends up in `PicoHome`
  (`PicoBackButton`). Questions and messages go through `HomeUi`, never through Android's dialogs.
  The long settings and the profiles were ordinary Android screens until 2026-12-19 (see "No dark screens
  left" below); help opens in the headset's browser.
- **Every screen but the first has a back button** (`PicoBackButton`). A headset window has
  neither Android's back button nor its gesture.
- The PC and app lists and the settings use larger copies of their layouts in `src/pico/res`.

## Build and install

```
gradlew :app:assembleNonRoot_gamePicoDebug        # JDK 17
adb install -r app/build/outputs/apk/nonRoot_gamePico/debug/app-nonRoot_game-pico-arm64-v8a-debug.apk
```

Package `com.limelight.pico.noirdebug`. Only the arm64 APK is of use: the Spatial SDK ships
arm64 libraries only. The pico variants are not shrunk (`minifyEnabled` is switched off for them).

## Settings that mean something else here

| Setting | On PICO |
|---|---|
| 3D Output (`stereo_output_mode`) | How the eyes sit in the frames the PC sends: flat, side by side, top-bottom. Can also be changed under the picture while streaming. |
| 3D Source (`render_mode`) | "As sent", or "2D to 3D": the headset's own converter turns a flat stream into a pair. The MiDaS depth model of the other builds is never started. |

The converter is chosen when the stream starts, because the decoder keeps the surface it was
started with. The eye layout can change at any time.

## Self-test (no PC needed)

```
adb shell am start -n com.limelight.pico.noirdebug/com.nautymac.picostereo.PicoStereoTestActivity --es mode sbs
```

Modes `sbs`, `tb`, `mono`, `convert`. With `sbs` the left eye must see only "L" on red and the
right eye only "R" on blue. `--es make sbs` writes a six-second test video to
`Movies/PicoStereoTest`.

## Depth and backing (2026-12-17)

- "3D and screen" has a depth for 2D to 3D: subtle, moderate, strong (`PicoScreen.setDepth`). It is the fifth
  argument of `runAlgorithmNoOutput`, 1 to 3 as in PICO's own player, and works while the stream runs.
- The screen window is transparent except right behind the picture, and takes the picture's shape.
- Checked on the emulator with the self-test only; the converter, and so the depth, needs the headset.

## The headset's 2D-to-3D converter

PICO ships the converter inside its video player (`com.picoxr.videoplayer`), not in the Spatial
SDK, and publishes no interface. `PicoConverter` loads the player's code into this process as it
is installed on the headset and calls `Mono2StereoManager` by name. Nothing of PICO's is bundled
or changed. A player update that renames anything makes it throw, and the picture is then shown
flat.

- **It refuses to start on an emulator, by PICO's own design.** `initAlgorithm` asks an
  `EmulatorDetector` first and returns -1 without touching the native pipeline. So on the
  emulator everything up to that call can be checked and nothing after it.
- It only works on frames this app decoded. Protected video never reaches it.
- The interface names and call order were learned from wzp21142/Kazumi-for-pico-space-pro
  (GPL-3.0). No code was taken from it.

## Things PICO OS does that matter

- **Opening the screen pauses the app's own activity.** Only the focused window's activity of an
  app is resumed; the other is paused though it stays visible. `Game` switches 3D off on its way
  through `onPause`, which the PICO driver undoes. The stream itself keeps running until `onStop`.
- Keys and gamepad input go to whichever window has the focus, which is the screen once the
  viewer looks at it. `PicoScreenActivity` passes them on to the stream.
- **Pinching on the picture is a direct mouse on the PC.** PICO OS turns "look at a spot and
  pinch" into an ordinary pointer on the window; the screen reports it as a fraction of the
  picture and `Game.handleScreenPointer` sends the cursor there with the left button down
  until the pinch is let go. The button goes down only once the pinch is let go or moves (24 dp),
  because until then it may be one that is held for the bar; a mouse button cannot be held without
  moving. A pinch that moves turns the wheel (`PinchScroll`, one direction at a time) unless the
  bar's drag button is on. This ignores the touch mode setting on purpose. Left button
  only for now. In side-by-side or top-and-bottom 3D one eye sees half of the PC's screen, so the
  click goes to that half; for games that squeeze themselves into each half the 3D panel has
  "over the whole PC screen" instead. The self-test draws a ring where the pinch landed.
- **What a pinch looks like on the headset** (log of 2026-12-18): a down, then moves driven by the
  hand, not by the eyes, and the pointer travels far for a small movement. A hold that was meant
  went past 24 dp within 0.6 s two times out of five, so the slop for a hold is 72 dp
  (`ScreenContent`), and a hold only ever shows the bar. Each pinch leaves a line "pinch ..." in the
  log with how far it went.
- **A pinch is a touch on the PC by default** (`Game.handleScreenTouch`, `LI_TOUCH_EVENT_*`): a mouse
  click pauses a video where a touch shows its controls, and a touch that moves scrolls. The mouse
  is still there in the settings; a PC that takes no touches gets it by itself.
- **A gamepad can be the mouse and a remote** (`ControllerHandler`, only when `PICO_BUILD`): the
  mouse emulation the app already had, with X, Y, LB and RB as space, F, left and right.
- The screen opens where PICO OS puts any window, straight ahead (`Placement.none`). Started
  before the app's window has been placed (a cold start straight into a stream) it comes out
  lower and tilted; from the app list it does not.
- The bar and the panel are not focusable. If they take the focus, keys, the gamepad and the
  on-screen keyboard no longer reach the screen window.
- A plain Android launcher activity and a Spatial SDK window registered from `Application`
  coexist; no `DefaultWindowContainer` is needed.

## The assistant

PICO's assistant finds what apps can do through Android 16's App Functions and calls it there. The app
declares its functions in `src/pico/assistant.json`; `picostereo/tools/app_functions.py` turns that into
the two asset files Android indexes (run it after a change), `PicoAssistantService` takes the calls and
`PicoActions` carries them out. No library is needed. Try one without the assistant:

```
adb shell cmd app_function execute-app-function --package com.limelight.pico.noirdebug \
    --function com.limelight.pico.assistant#stop_streaming --parameters '{}'
```

An app out of sight cannot open a screen (the attempt is dropped silently), so it answers that it has to
be opened first. All functions ran on the emulator this way; the assistant itself has not been tried.

## Checked and not checked

Checked on the emulator: build, launch, PC discovery, the screen opening above the app window,
per-eye split (side by side and top-bottom), frame updates at 30 fps, the stream screen reaching
"starting connection" with the screen's surface, converter bridge up to `initAlgorithm`, eye and
pinch input on the app's buttons, on the screen's layout switch and on the picture (the ring
lands where the pinch was aimed).

Not checked: a real stream (needs a paired PC), so also the pinch actually moving the PC's
cursor; the converter producing pairs (needs a headset); input from a gamepad while the screen
has the focus; decoder behaviour when the screen window is closed mid-stream.

## Windows (2026-12-16)

- PICO OS answers the app's icon with one more window whenever the first is out of sight, whatever the
  launch mode says. `PicoStereo.OwnWindows` closes the new one and brings back what was open.
- A hidden window is missing from the app's `AppTask` list; only `ActivityManager.moveTaskToFront` with its
  number brings it back (`REORDER_TASKS`), and only while something of the app is in sight.
- An app can neither read nor set a window's place. The stereo screen is therefore hidden, not closed, between
  streams, and comes back where the viewer had left it. Quitting the app forgets the place; the size is kept.
- "Usual size and place" opens the window anew during the stream; see the next section.

## Changing the picture during a stream (2026-12-16)

- 2D to 3D is in the streaming menu ("3D and screen") and switches at once. The converter needs a surface of its own,
  so the decoder is moved with `MediaCodec.setOutputSurface`; while neither surface is there it writes into an
  `ImageReader` that throws the frames away (`MediaCodecDecoderRenderer.moveOutput`). No reconnection, no key frame.
- What is picked there is written to the settings `render_mode_list` and `stereo_output_mode_list`.
- Checked on the emulator, where the converter itself never starts. The move into the converter on the headset's own
  decoder is not checked yet.

## Settings in three depths, and a PC's own settings (2026-12-19)

- The long list has 128 settings in 16 groups, some 50 of them for a phone (on-screen pads and keyboards, PIP,
  orientation). `PicoSettings` shows the few that matter on a headset first, the rest that still mean something
  under More by subject, and the long list itself last. The pages under More are lists of keys: name, choices and
  limits of each setting are read from `preferences.xml` at run time, so nothing is described twice.
- A page of settings is one more state of the settings tab (`HomeUi.settingsTitle`), not a window or a dialog; the
  system's way back leaves it. A PC's page opened from the PCs goes back to the PCs.
- A PC's own settings (`HostSettings`: resolution, frames a second, bitrate, codec) are kept by the PC's UUID and
  laid over the common ones through the place where a settings profile already is
  (`ProfilesManager.getOverlayingSharedPreferences`), from `Game.onCreate` to `onDestroy`. The stream that lays them
  holds a token, because the `onDestroy` of the stream before can come after the next one has started.
- Apollo does not say what GPU the PC has (`gputype` is GeForce Experience only), so "by the kind of PC" asks the
  viewer: strong, average, weak.
- Checked on the emulator: every page, the switches and choices, a number, the PC's page from both places; with
  1080p set for the PC and 720p common, the screen for a stream to it is made 1920x1080, and 1280x720 again after
  "back to the common settings". Not checked: the settings beside the picture during a stream in their new order,
  and the pointer speed of a gamepad (the emulator's device may not start an app on the PC).

## No dark screens left (2026-12-19)

- The long list (`StreamSettings`), the profile screens and "debug info" were ordinary dark Android screens, and
  from the first window they looked like another app. They are pages of the settings tab now (`PicoSettings`):
  "All settings" is the groups of `preferences.xml`, each a page made from the file like the pages under More.
- Left out there: the two groups drawn over a touch screen (on-screen controls, special key layout) with their
  files to pick and layouts to reset, and the links to where the app this one comes from is released.
- A profile here is a patch: only what it sets is in it, and each line is "follow the common setting" or a value
  (the old editor stored a copy of everything; such a profile shows every line as set). A number read back from
  the profiles file is a `Double`, so it is read as a `Number`.
- The two questions of the debug report (after a crash, and where to send it) go through `DebugReport.Asker`,
  which the first window implements with its own dialog. The error of a stream that does not start was already
  drawn by the stream's own panel (`StreamOverlay.host()`).
- Checked on the emulator, in Korean and partly in English: the groups and their pages, a profile made, one
  value set in it (stored as `{"checkbox_flip_face_buttons":true}`), put in use, deleted; the device page; the
  debug report's question. Not checked: on the headset; a typed resolution or refresh rate; sharing the
  performance log.

## What "by the kind of PC" sets, and the codec (2026-12-19)

- Read from a Space Pro (SM8850P, `dumpsys media.player`): hardware decoders for AV1, HEVC and H.264, each with
  a low-latency one; the low-latency HEVC and AV1 decoders take 4K at 120 a second and 1080p at 240, up to
  80 Mbps. The screen runs at 90 a second. So the headset is never the limit; the PC's encoder and the Wi-Fi are.
- The three kinds are therefore 4K·90·80 Mbps, 1440p·90·50 Mbps and 1080p·60·20 Mbps: 90 because a stream of 60
  on a screen of 90 stutters slightly, and nothing under 1080p because the picture is looked at large.
- `findAv1Decoder` uses AV1 only when it is forced: "Automatic" always ends in HEVC. The app cannot see what the
  PC encodes with, so after the kind it asks whether the PC has an AV1 encoder and sets `forceav1` or `auto`.
  The codec's line says beside its name that AV1 looks better where the PC supports it.
- Checked on the emulator: "average" and "it has" store 2560x1440, 90, 50000 kbps and `forceav1` for that PC.
  Not measured: latency and picture of AV1 against HEVC on the headset.

## One window for a stream (2026-12-19)

- A stream had three windows: the first window, the stream's own activity (`Game`, a plain dark window that
  must stay in sight or the stream stops) and the screen window with the picture. Now `Game` is the activity of
  a window of the SDK's and the picture is shown inside it (`PicoHost` in `:picostereo`, as in DroidDeck 3D):
  `Game.onCreate` first asks `PanelDriver.passOn`, which starts the activity again through
  `openWindowContainer` and ends this instance; the second instance gives its views to `PanelDriver.setContent`
  instead of `setContentView`. `findViewById` is answered from those views, which are not the activity's content.
- The first window closes when the stream's window is up (`PicoHome.leaveToStream`) and is opened again when
  the stream ends (`PicoHome.back`), at the apps of the PC it was showing. Hidden instead of closed, PICO OS
  would bring it back after the task list.
- What had to change for it:
  - `activity_game` is a `<merge>`: it is inflated into a frame of its own for the hosted window.
  - `Game`'s theme on a headset is a see-through one (`PicoStreamTheme`). Around an opaque activity PICO OS
    shows black wherever the picture is not, which showed as soon as the picture made room for the settings.
    The window's format and background were already transparent; it is the activity's `windowIsTranslucent`.
  - No pointer capture in the hosted window: the pinch on the picture is in the same window now.
  - `PicoStreamView` (the hint in the stream's old window) draws nothing there.
- `adb shell setprop log.tag.LumelightOldWindows DEBUG` brings the three windows back for the next stream, to
  tell whether a trouble comes from this.
- The viewer used it on the headset (2026-12-19) and it works.
- Checked on the emulator, with the PC's running desktop (a device without the right to start apps may still
  join what runs): one activity and one window, the picture, a tap as a touch, the held pinch and the bar, the
  settings beside the picture with nothing behind, back to the first window at that PC's apps. Not checked: on a
  headset; a stream that fails to start; the size and place of the window from the settings; a real mouse over
  the picture; a gamepad; 2D to 3D (the emulator has no converter).
