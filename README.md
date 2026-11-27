# ihe1b Downloader

Android app to **download, watch and listen** — paste or share a link from YouTube, TikTok, Instagram, Facebook, X,
SoundCloud and more, and save it as **MP4** or **MP3/M4A**. Includes **ihe1b Music**: search YouTube, play in the
background with the screen off, playlists, likes, and offline playback of your downloads.

**Download:** [ihe1b-Downloader-2.0.0.apk](https://github.com/ihe2bbenali-blip/ihe1b-downloader/raw/main/download/ihe1b-Downloader-2.0.0.apk) (Android 10+, SHA-256 in [download/SHA256.txt](download/SHA256.txt)) ·
**Privacy:** [docs/PRIVACY_POLICY.md](docs/PRIVACY_POLICY.md) · **License:** GPL-3.0

## Features
- Paste a link or **Share → ihe1b Downloader** from any app (floating popup), text-selection menu, quick-settings tile.
- Video MP4 (H.264, choose quality) or audio MP3 / M4A. Up to 3 downloads at once, pause / resume / cancel.
- Each link downloads once; downloads play inside the app, even offline.
- Music on the Home page: search, chips (Music, Rap, Chill…), liked songs, playlists, history.
- Player: background play, lock-screen controls, sleep timer, queue, shuffle/repeat, Song ⇄ Video.
- Optional **Connect YouTube Account** (official Google sign-in, read-only) for your likes, subscriptions and playlists.
- No login needed for downloading. No ads, no analytics, no tracking.

## Install
Android 10+ (arm64). Download the APK from Releases, open it and allow "Install unknown apps" if asked.

## Build from source
Requirements: JDK 17, Android SDK (platform 34), Gradle 8.7.
```powershell
powershell -ExecutionPolicy Bypass -File scripts\build-apk.ps1   # runs unit tests + builds a signed release APK
```
The first build creates your own signing key in `credentials/` (never commit it). For "Connect YouTube" with your own
build, create a Google Cloud OAuth client for your package name + signing SHA-1: [docs/YOUTUBE_SETUP.md](docs/YOUTUBE_SETUP.md).

## Credits
Download engine: [yt-dlp](https://github.com/yt-dlp/yt-dlp) via [youtubedl-android](https://github.com/JunkFood02/youtubedl-android) (GPL-3.0).
Player: AndroidX Media3.

## Disclaimer
Only download content you have the right to save. Respect the terms of each site and copyright law in your country.
This project is not affiliated with YouTube, Google or any other platform.
