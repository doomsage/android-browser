# Browser

A phone-first Android browser built on the system WebView, with its own UI shell.
Kotlin, no third-party UI libraries, no stock-browser look.

## What is in v1

- Multiple tabs with a bottom sheet tab switcher (tap the tab counter in the bar).
- One address bar that takes a URL or a search query (searches go to DuckDuckGo).
- Home screen with speed dial tiles for doomsage.in, locker.doomsage.in, fetch.doomsage.in and doomcloud.doomsage.in.
- Ad and tracker blocking from a bundled host list (about 87k domains), with a per-run blocked counter in the menu.
- Desktop site toggle, which switches the user agent and reloads.
- Downloads through Android's download manager, saved to the Downloads folder.
- Back, forward and reload (reload turns into stop while a page loads).
- Long-press a link for open in new tab, open in background, copy link or share link.
- Dark UI: black surfaces with a gold accent, cream text.

## Not in v1

- Bookmarks and history UI (WebView keeps session history only).
- Reading mode, find in page, incognito tabs, sync, tab restore across app restarts.
- Per-site settings.

## Build

The project is a normal Gradle Android project.

```
./gradlew assembleDebug
```

The APK lands in `app/build/outputs/apk/debug/app-debug.apk`.

GitHub Actions builds the same APK on every push to `main` and publishes it as a
release asset (`v1.0`, file `browser-debug.apk`), so no local Android SDK or
Android Studio is needed.

## Install

Open the release APK link on the phone and install it. Android asks once for
permission to install from that source. Requires Android 7.0 (API 24) or newer.

## Layout

```
app/src/main/java/com/doomsage/browser/MainActivity.kt   UI shell, tabs, WebView wiring
app/src/main/java/com/doomsage/browser/AdBlocker.kt      host-list request blocking
app/src/main/java/com/doomsage/browser/Prefs.kt          the two toggles
app/src/main/assets/hosts.txt                           bundled block list
app/src/main/res/layout/activity_main.xml               shell layout
```
