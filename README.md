# DMusic — Offline Music Player (Android)

Ad-free local music player. Kotlin · Jetpack Compose · Media3 ExoPlayer + MediaSession · Room · DataStore · WorkManager · Hilt.
minSdk 29 (Android 10) · targetSdk 34 · glass UI · black & white "D" logo.

## Get the APK (easiest: GitHub)
1. Create a repo on GitHub and push this folder (all files, including `.github/`).
2. Open the **Actions** tab → **Build APK** runs automatically (or press *Run workflow*).
3. When it finishes (~5 min), download the **DMusic-APK** artifact → `app-debug.apk` / `app-release-unsigned`-style `app-release.apk` (release is signed with the debug key, so it installs directly).
4. Copy to your phone, allow "install unknown apps", install.

## Build locally
Open the folder in **Android Studio (Koala or newer, JDK 17)** → *Build ▸ Build APK(s)*.
CLI: install Gradle 8.9, then `gradle wrapper` once, then `./gradlew assembleDebug`.
APK path: `app/build/outputs/apk/debug/app-debug.apk`.

## Features
Library: all songs, albums, artists, folders, genres, playlists, favorites, recently played/added, most played, hidden folders, custom sort & filter (format / min length).
Formats: MP3, FLAC, WAV, AAC, M4A, OGG, OPUS (WMA where the device decoder supports it).
Playback: play/pause, prev/next, shuffle, repeat one/all, seek (waveform), speed, sleep timer, queue (play next / add / remove / reorder), gapless toggle, fade-style crossfade, volume, audio focus, pause on headphone unplug, resume on startup.
Visuals: full-screen artwork, optional rotating vinyl, dynamic background colour, waveform seek bar, animated equalizer bars, swipe to change song, expandable mini player.
System: media notification (play/pause/prev/next, title, artist, artwork, progress), lock-screen controls, Bluetooth / earphone buttons, Android Auto browsing, equalizer + bass boost + loudness.
Settings: appearance (theme, accent, language EN/বাংলা, animations, font size), playback, audio, library, notification, privacy & backup (export/import JSON, clear cache).

## Notes
- Waveform bars are a visual generated per track, not decoded audio data.
- Crossfade is a fade-out/fade-in between tracks (ExoPlayer has no overlapping crossfade).
- Android requires a notification while music plays; "Show notification" only changes its lock-screen visibility.
- Only the main UI strings are translated to Bangla; add more in `res/values-bn/strings.xml`.

## Developer
Dipro Saha · sahadipro.vercel.app · WhatsApp 01821646983


## New in this update

**Backup & settings**
- Auto backup (daily / weekly / monthly, keeps the latest N) and manual "Back up now" – both write a `.zip` to `Download/DMusic Backups` on the phone, no cloud.
- "Save backup as…" to pick any folder, "Restore from this phone" (list of DMusic backups) and "Restore from file…" (zip, or old json).
- Backup zip = `settings.json` + `library.json` (favorites, play counts, playlists; songs are re-matched by id, then file name + length).
- "Reset all settings" (library, playlists and favorites are kept).

**Recording** (separate sections in Settings)
- Voice recording: start/stop button, own quality option, saved to `Music/DMusic Recordings/Voice`.
- Call recording: own switch + quality, saved to `Music/DMusic Recordings/Calls`. Android only lets normal apps record the microphone, so the other person is heard on speakerphone only.

**Widgets** – Player (art + shuffle/prev/play/next/favorite), Mini bar, Shortcuts (shuffle all, favorites, record, open).

**UI** – liquid press/wave effect on buttons, rows, chips and nav bar (sliding liquid highlight), liquid slider thumb, screen transitions, see-through menus/sheets/dialogs, pop-up blurred search, Explore search bar folds into an icon on scroll (logo + name always visible), swipe down to close the player and song sheets, white logo in dark mode / black logo in light mode.
