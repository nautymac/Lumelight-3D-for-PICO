# Apollo OTT Add

A small Windows program that puts streaming sites in the app list of
[Apollo](https://github.com/ClassicOldSong/Apollo) or Sunshine, so that Lumelight (or any
Moonlight client) shows Netflix, YouTube and the others as apps of their own.

Without it, each site is an entry made by hand in Apollo's web page, with a command to type.

## Use

1. Install Apollo (or Sunshine) and pair the headset with it, as usual.
2. On the PC, run `ApolloOttAddSetup.exe` and press **Install**. The program starts when setup
   is done, and is in the Start menu afterwards. It asks for administrator rights, because
   Apollo keeps its settings in `Program Files`.
3. Tick the sites and press **Apply**. Apollo is restarted, so a stream that is running is cut.
4. Sign in to each site once in Edge on the PC.

In Lumelight the sites are now in the PC's app list. Starting one opens it in Edge, in full
screen. Unticking a site and pressing **Apply** takes it out again.

- An entry you made yourself is never changed, also when it has the same name as a site here.
- The first `apps.json` is kept as `apps.json.before-ott-add`, the one before the last change
  as `apps.json.bak`.
- If a site is in the list but does not start, give the device the right to start apps, in
  Apollo's web page.
- A film can show as a black picture: Windows keeps protected video out of a screen capture,
  and that is not something this program changes.

To remove the program: Settings → Apps → Installed apps → Apollo OTT Add → Uninstall. The
sites it added stay in Apollo's list; untick them and press **Apply** first to take them out.

`ApolloOttAdd.exe` also runs by itself, without being installed.

## What it writes

In Apollo's settings folder (`C:\Program Files\Apollo\config`):

| File | What |
|---|---|
| `apps.json` | one entry for each ticked site |
| `ott-open.ps1` | opens a site in an Edge app window and makes it full screen |
| `covers\ott-<site>.png` | a plain picture with the site's name |

## Build

```powershell
.\build.ps1
```

It uses the C# compiler that ships with Windows, so nothing has to be installed, neither to
build nor to run. It makes `build\ApolloOttAdd.exe` and the setup program
`build\ApolloOttAddSetup.exe`, which carries the first inside it. The setup program is in
English; the program itself is in Korean on a Korean Windows and in English otherwise.

`ApolloOttAddSetup.exe /silent` installs without a window, and
`"C:\Program Files\Apollo OTT Add\Uninstall.exe" /uninstall /silent` removes it the same way.

`ApolloOttAdd.exe --trial <folder> netflix,youtube` changes the `apps.json` in that folder
and restarts nothing; the result is in `ott-add-trial.log` there.
