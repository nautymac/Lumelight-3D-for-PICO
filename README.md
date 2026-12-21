<p align="center">
  <img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher.png" width="128" alt="Lumelight 3D">
</p>

# Lumelight 3D for PICO Space Pro

**English** · [한국어](README.ko.md)

Streams your PC to a PICO Space Pro (PICO OS 6) and shows it in 3D. Based on Moonlight, through
[Artemis](https://github.com/ClassicOldSong/moonlight-android). The stream is decoded straight onto a
screen that gives each eye its own half. Nothing is captured from the display. It is made for the PICO Space Pro
only; other PICO headsets are not supported.

> **Work in progress.** Used on a PICO Space Pro (PICO OS 6.3.1): streams in 3D, a pinch as a touch, the menu on
> a held pinch and a gamepad as a remote work there. What was added last is checked on the emulator only; the
> notes of each pre-release say what.

## What you need

A PC with [Sunshine](https://github.com/LizardByte/Sunshine) or
[Apollo](https://github.com/ClassicOldSong/Apollo), on the same network.

## 3D

Settings › 3D Settings:

- **3D Source › As sent** when the PC already sends 3D (a game made stereo, a side-by-side film). Choose
  side by side or top and bottom under **3D Layout of the Stream**, or while streaming in the settings.
- **3D Source › 2D to 3D** has the headset turn a flat picture into 3D. It can also be switched while streaming.

## Settings

The Settings tab of the first window shows only what one changes on a headset:

| | |
|---|---|
| 3D | 2D-to-3D conversion and its depth, or the layout of a 3D picture the PC sends |
| Pinch on the screen | a touch, or the mouse |
| Controller | a gamepad, or mouse and remote; pointer speed |
| Keyboard · Mouse | how text is sent, key layout; remote desktop mode, side buttons |
| Picture quality | resolution, frames a second, bitrate |

**More** holds the rest by subject (advanced picture, sound, controller, input, performance display, app), and
at its end **All settings**, every remaining setting by subject. Settings profiles (under More → App) are edited
in the same pages. The settings beside the picture while streaming are in the same order and under the same names.

**Each PC can have its own picture.** ⋯ on a PC, or the gear above its apps, opens *Settings of this PC*:
resolution, frames a second, bitrate and codec, or all at once by the kind of PC: strong (4K, 90 a second,
80 Mbps), average (1440p, 90, 50 Mbps) or weak (1080p, 60, 20 Mbps), values chosen for what the PICO Space Pro
shows and decodes. It then asks whether the PC has an AV1 encoder (graphics cards from RTX 40, Radeon RX 7000
and Intel Arc on): AV1 gives a better picture at the same bitrate, and Automatic never picks it. They are used
for streams to that PC only; what is not set there follows the common settings.

## While streaming

The PC opens straight ahead. **Look at a spot and pinch to touch it.** Pinch and move, and it scrolls as on a tablet. For programs made for a mouse, make the pinch a mouse in the settings.

**Hold a pinch still on the picture** and the menu comes up under it. Do it again, or leave it for some eight
seconds, and it goes away.

| | |
|---|---|
| Back | closes an open panel; with none open, ends the stream and returns to the PC's apps. Programs on the PC keep running |
| Rewind · Play or pause · Fast forward · Skip the intro · Full screen | press the keys of Netflix and YouTube on the PC (←, space, →, S, F). The video's window has to be in front there. Can be hidden in the settings |
| Keyboard | the headset's keyboard types on the PC |
| Right click | makes the next pinch a right click |
| PC menu | quit the PC session, clipboard, special keys, task manager, performance figures |
| Settings | 2D to 3D and its depth, side by side, top and bottom, flat; where a pinch clicks in 3D; how large the screen is |

The picture moves aside while a menu is open and takes no clicks; pinch it to close the menu.

## With an Xbox controller

Switch on **Gamepad › Use it as a mouse and remote** in the settings, or hold Start (≡). Off, it is a gamepad on the PC again.

| | |
|---|---|
| Left stick | pointer |
| A / B | click / right click |
| Right stick, D-pad | scroll |
| X | play or pause |
| LB / RB | 10 s back / on |
| Y | full screen |

## Netflix, YouTube and other sites

Apollo shows only the apps in its list, and adding a streaming site there by hand means typing a command in its
web page. **Apollo OTT Add** does that on the PC: run it, tick the sites, press Apply. They then show in the PC's app
list here and open in Edge in full screen. It comes with a release as `ApolloOttAddSetup.exe`; the source and the
details are in [tools/apollo-ott-add](tools/apollo-ott-add/README.md).

## By voice

Registered with the headset's assistant: connect and disconnect, 3D layout, screen size, keyboard. Whether it calls
apps of other makers is unconfirmed.

## Install

Pre-releases are on the [Releases](https://github.com/nautymac/Lumelight-3D-for-PICO/releases) page: the APK
for the headset and, for the PC, `ApolloOttAddSetup.exe`. With developer mode and USB debugging on the headset:

```
adb install -r Lumelight3D-PICO-<version>-arm64.apk
```

Package `com.limelight.pico.noirdebug`. A build of your own is the arm64 APK in
`app/build/outputs/apk/nonRoot_gamePico/debug/`.

## Build

JDK 17, the Android SDK and NDK, and `git submodule update --init --recursive`. The path must not contain
spaces.

```
gradlew :app:assembleNonRoot_gamePicoDebug
```

## Known limits

- The headset's 2D-to-3D converter has no published interface. The app calls it inside PICO's own video
  player, as installed on the headset; if that fails the picture is shown flat. It refuses to run on the
  emulator, so it is unconfirmed.
- Pinches do left and right click only: no wheel or middle button.

How it is put together: [docs/pico-headset-notes.md](docs/pico-headset-notes.md).

## Related

The same app for Leia tablets: [Lumelight 3D](https://github.com/nautymac/Lumelight-3D). This repository
started from it and still contains those builds.

## Licence

GPL-3.0, like Moonlight and Artemis. See [LICENSE.txt](LICENSE.txt). The headset interface's icons are
Material Icons (Apache 2.0).
