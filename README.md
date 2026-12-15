# Cameras for Android TV

A small, ad-free Android TV app that shows your Tapo C200 cameras live, nonstop. It keeps the screen awake, reconnects by itself and can open when the TV starts.

The `docs` folder has preview images of each screen. They are mockups drawn from the app's own layout, not photos from a TV.

## 1. Set up each camera (once, in the Tapo phone app)

1. Open the camera in the Tapo app, then tap the gear icon > **Advanced Settings** > **Camera Account**.
2. Make a username and password for it. Use only letters and numbers in the password, since Tapo cameras can refuse some symbols.
3. Find the camera's IP address under gear icon > **Device Info** (for example 192.168.0.105).
4. In your Wi-Fi router, reserve that IP for the camera (often called "DHCP reservation" or "address binding"), so it doesn't change after a power cut.

A Tapo camera can run only two of these three at once: Tapo Care cloud recording, SD card recording, and this kind of live viewing. If a camera won't connect, turn one of the other two off for that camera.

## 2. Install on the TV

1. Copy `Cameras.apk` to the TV. The easiest ways: a USB stick, the "Send files to TV" app on your phone and TV, or Google Drive opened in a TV file manager.
2. On the TV, open the file with a file manager (for example "File Commander" or "X-plore"). When the TV asks, turn on **Install unknown apps** for that file manager.
3. Open **Cameras** from the TV's app row.

## 3. Add your cameras

Press **+** at the top, then fill in the name, IP address and the camera account username and password. Press **Test connection** to check before saving. Passwords stay on the TV only, encrypted with the TV's own key store.

## Using it

- **Home screen:** all cameras in a grid. Move with the arrows, press OK to open one full screen.
- **Full screen:** left and right (or channel up and down) switch cameras. Back returns to the grid.
- **Edit or remove a camera:** hold OK on its tile, or press the Menu key.
- **Settings (gear icon):** camera names on or off, a sharper grid, and "Open when the TV starts".
- The top bar hides after a few seconds. Any key brings it back.

## Opening when the TV starts

Turn on **Open when the TV starts** in Settings. On Android TV 10 and newer, the app also needs **Display over other apps**; the switch takes you to that screen. If your TV hides that screen, this command from a computer does the same:

```
adb shell appops set com.ratul.cameras SYSTEM_ALERT_WINDOW allow
```

The app keeps the screen awake while it's open. If the TV still turns itself off after some hours, that's the TV's own power timer: look in the TV's Settings > System > Power (or Energy) and turn off auto power off or sleep timer.

## Known limits

- Built and tested against a test camera stream (H.264 and H.265, with password), but not yet on your TV or your real cameras.
- Video only, no sound.
- Waking the TV from standby isn't a restart, so the app opens on its own only after a full power on.
- The grid uses each camera's SD stream to keep things smooth. "Sharper grid" switches the grid to HD, which needs a fast TV and strong Wi-Fi.

## Rebuilding (for a developer)

The code is plain Java with no outside libraries.

- **Android Studio:** open this folder and build. The Gradle files are standard but weren't run here.
- **Command line:** `build.sh` builds with aapt2, javac, dx (or d8, by setting `D8`), zipalign and apksigner. Set `ANDROID_JAR` to an SDK `android.jar` (API 29 or newer).

The signing key (`signing/cameras.keystore`) is kept out of this repo on purpose. Copy it into `signing/` before building, and set `KS_PASS` (for `build.sh`) or `CAMERAS_KS_PASS` in `~/.gradle/gradle.properties` (for Android Studio). An update must be signed with the same key, or the TV will refuse to install it over the old one.
