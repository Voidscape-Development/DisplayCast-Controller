# DisplayCast Controller

An Android app for controlling [DisplayCast](https://github.com/Voidscape-Development/DisplayCast) instances from a phone or
tablet, with boards of your own keys for the actions you use most.

- **Finds DisplayCasts on its own**: listens for the instances' LAN announcements (UDP multicast `239.255.68.67:5368`),
  scans its Wi-Fi subnet (up to 1022 addresses) on port 8080 for networks that drop multicast to Wi-Fi, and follows the *Other DisplayCasts* each one lists, so instances on other subnets show up too. Add any other by IP
  (`192.168.1.20`, or `host:port` if not on 8080). Passwords, favorites and hidden instances are kept per instance.
- **Live**: every instance's state streams in over its event stream, so the app follows changes made anywhere else.
- **Full control of each display**: show/hide, layout, the source in each slot (with thumbnails and signal), slot labels,
  fit/fill, audio slot, output device, volume and mute, source labels and show on startup. Show all, hide all, identify.
- **Admin**: presets (apply, save, delete, export and import), the schedule, custom layouts drawn on the phone, the
  instance's settings (name, port, password, discovery), *Run at Windows startup* and a force restart of its PC.
- **Boards**: grids of keys, each for any instance: show/hide a display (or all), route a source to a slot, set a
  layout, mute, recall a preset, identify, or force restart the PC (after confirming). Each key has its own label, color and icon, and lights up while its target is
  in the state it sets. Several boards, 2–6 keys per row, exported and imported as a file.
- **Appearance**: system, dark or light theme, accent color or wallpaper colors (Android 12+), thumbnails on or off,
  vibrate on key press, keep the screen on.

## Install

Every push to `main` publishes a signed APK as the rolling
[nightly release](https://github.com/Voidscape-Development/DisplayCast-Controller/releases/tag/nightly). Android 8.0 or later.
The phone must be on the same network as the DisplayCasts (or able to reach them by IP).

## Build

With the Android SDK and JDK 17+: `./gradlew assembleDebug` (output in `app/build/outputs/apk`), or open the folder in
Android Studio.

Release builds are signed with the key in the repository secrets `KEYSTORE_BASE64` (the `.jks` file, base64-encoded),
`KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD`. Without them the APK is signed with the runner's debug key, which
changes from build to build, so each nightly then has to be uninstalled before the next is installed.
