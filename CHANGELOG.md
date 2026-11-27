# Changelog

Format: [Keep a Changelog](https://keepachangelog.com). Newest first.

## [2.0.0] - 2026-11-27

### Release
- First public release build: `dist/release/ihe1b-Downloader-2.0.0.apk` + SHA256. Checked: no personal data, keys or tokens in the APK; minimal permissions.
- Added `docs/PRIVACY_POLICY.md` (needed for Google sign-in in production) and `docs/PUBLISHING.md` (sign-in for all users, verification, where to publish, GPL source obligation).

## [1.8.3] - 2026-11-27

### Fixed
- After Disconnect, connecting again reused the revoked token cached by Google Play services, so likes/subscriptions showed "Please reconnect your YouTube account" forever and the account could not be changed. Now the cached token is dropped on disconnect and on any 401 (GoogleAuthUtil.clearToken), and a dead cached token is detected and replaced while connecting.

### Added
- Connect / Switch account opens Android's account list: pick any Google account (or add one). The chosen account is remembered so silent renewals stay on it.
- "Reconnect" button (instead of Retry) when access expired; Library shows Switch account + Disconnect.

## [1.8.2] - 2026-11-27

### Fixed
- Sharing a link could refuse to download ("Already in your downloads"): a link downloaded before was blocked even if the file had been deleted, and a paused copy blocked it too. Now: file still on the phone -> "already downloaded"; file deleted -> downloads again; paused/failed copy -> resumed. Clear message for each case.

### Changed (speed)
- Downloads and searches no longer force IPv4. On IPv6 mobile networks (most 5G) forced IPv4 went through the phone's slow software translator; IPv4 is now used only for an automatic retry after a network error. (Player stream links keep IPv4.)
- Background song prefetch runs one at a time and never while a download is running.
- Checked on PC with the bundled yt-dlp 2026.11.23 (latest): YouTube video 28 MB in 15 s, TikTok 12 MB, Instagram reels 22 MB and 9 MB, all without login.

### Removed
- "How it works" card on Home.

## [1.8.1] - 2026-11-26

### Fixed
- Player "Video" (watch) mode stayed audio-only: the video item had the same URI as the audio item, so Media3 updated the playing item in place and kept the audio-only source. The video item now has its own URI. (Streams checked on PC: H.264 720p + m4a links answer HTTP 206.)

## [1.8.0] - 2026-11-26

### Added
- Download buttons show their state everywhere (player and Home results): percent while downloading, Waiting / Paused / Retry, "Audio ✓ / Video ✓" when saved.
- Each link + format downloads only once: a saved file is not downloaded again (message points to Downloads). Finished downloads now remember their source link.
- Downloads: tap a file to play it inside ihe1b (offline too, background and lock-screen controls; videos show the picture).
- Home button in the bottom bar closes every music page and the full player at once.

### Changed
- Faster music: the audio links of the top search results, the first songs of a list and the next song in the queue are fetched in the background ahead of time (max 2 at once, shared with a tap on the same song); search and list results are cached for 30 minutes; playback starts after 1 s of buffer instead of 2.5 s.
- Favorites tab removed (liked songs are on Home); the Home tile is now "Liked songs".

## [1.7.0] - 2026-11-26

### Changed
- Music is now part of the Home page (no separate Music tab): chips, quick access, recently played and songs sit under the search; Library, playlists, channels and lists open full screen over Home.
- Tapping a Home search result plays it (the playing one is highlighted); MP3/MP4 buttons still download.

### Fixed
- No media controls in the notification shade / lock screen while music played: the MediaSession was never registered with the service (no MediaController connects), so Media3 never posted the notification. The service now adds its session itself.

## [1.6.1] - 2026-11-26

### Fixed
- App froze on open (blank purple screen, then a grey screen / not responding): ihe1b Music ran its first yt-dlp search on the main thread at startup. yt-dlp now always runs on a background thread, and Music loads its first list only when the Music tab is opened.

## [1.6.0] - 2026-11-26

### Added
- **ihe1b Music** tab (Home / Explore / Library): real YouTube search (songs, videos, channels, playlists) via the app's yt-dlp engine, no account needed; home chips run real searches; quick access, recently played; channel and playlist pages with Load more; loading / empty / error states; search history.
- **Player** (Media3 ExoPlayer + MediaSession service): plays YouTube audio and downloaded files in the background and with the screen off, media notification and lock-screen controls, audio focus / calls / unplugged headphones, sleep timer, queue, shuffle, repeat, seek, video mode (H.264 + audio merged) with fullscreen, mini-player on every tab.
- **Local library**: liked songs, playlists (create, rename, cover, add, remove, reorder, play, shuffle, delete with confirmation), play history (remove item / clear) — app-owned, never claimed as synced to YouTube.
- **Connect YouTube Account** (official Google authorization, read-only scope): liked videos, subscriptions, playlists with paging; token kept in memory only; disconnect revokes access. Needs one-time Google Cloud setup: docs/YOUTUBE_SETUP.md.
- Download Audio / Video from Music items through the existing download manager.

### Removed
- Popup on Copy (accessibility copy detection), at Ihab's request; share popup, tile, text selection and in-app link detection kept.

## [1.5.1] - 2026-11-26

### Fixed
- Crash (ExceptionInInitializerError / PatternSyntaxException) when copy detection started: the copy-word regex used an inline flag Android's ICU engine rejects. Now explicit Unicode look-arounds + Kotlin lowercase; patterns load lazily and, if refused, copy detection turns itself off instead of crashing. CopyWatchService catches every error per event, skips irrelevant events early and debounces.
- Instagram 'isn't available to everyone / certain audiences' -> 'Not available to everyone'; warnings like 'No CSRF token' no longer decide the message. Retry is hidden for errors it cannot fix (private, restricted, DRM, removed, unsupported), and no auto engine-update is attempted for them.
- Unit test guards against Android-incompatible regex flags (41 tests).

## [1.5.0] - 2026-11-26

### Added
- **Instant popup on copy** (optional, `CopyWatchService` accessibility service + probe mode in `QuickDownloadActivity`): when a copy action is noticed ("Copy link", "Link copied", system "Copied"), an invisible 1-px window briefly takes focus, reads the clipboard (Android 10+ allows this only with focus) and shows the small card "ihe1b Ã¢â‚¬â€ Link detected / Video Ã‚Â· MP4 / Audio Ã‚Â· MP3 / Close" only for a new supported link. Card sits at the bottom, touches outside go to the app below, focus is given back after the read, auto-hides after 15 s. Off by default; Settings explains how to turn it on (incl. Android 13+ "Allow restricted settings").
- **Download manager** (`Tasks.kt`, `Engine`): up to 3 downloads at once, Pause / Resume (keeps partial files, tested on PC: resume reuses fragments and the final file is valid) / Cancel / Retry, Pause all / Resume all, speed and time left, tasks restored as Paused after the app is closed. Done/failed notifications (`Notifier`).
- New launcher icon from Ihab's logo (cleaned: stray specks removed, body made fully opaque; adaptive icon inside the 66dp safe zone, round icon, themed monochrome layer), in-app logo, app name **ihe1b Downloader**.

### Changed
- Whole UI in English (screens, popup, notifications, error messages). Tabs: Home, Downloads, Favorites, Settings.
- Pause is refused while converting/merging (the library only stops python; ffmpeg would keep running).

## [1.4.0] - 2026-11-25

### Added
- **Floating quick-download popup** (`QuickDownloadActivity` + `ui/QuickPopup.kt`): a see-through screen with a compact dark-purple card over the current app Ã¢â‚¬â€ link/title/thumbnail, MP4 and MP3 (or M4A) buttons, close button, drag down or tap outside to dismiss. Picking a format enqueues in the existing `Engine`, starts the notification service, shows a short toast and closes; the main app does not open.
- Entry points without any special permission: **Share Ã¢â€ â€™ IHE1B**, **select a link Ã¢â€ â€™ "IHE1B Ã˜ÂªÃ˜Â­Ã™â€¦Ã™Å Ã™â€ž" in the text menu** (`PROCESS_TEXT`), and a **quick-settings tile** (`QuickTileService`) that reads the copied link.
- **Clipboard detection** (`ClipboardReader`): when ihe1b gains focus, a NEW copied link from a known video site is offered in the same popup. Each clip is read once (timestamp), sensitive clips are skipped, Android 12+ clips classified as "no link" are not read, only a SHA-256 of the last offered link is stored (`QuickLinks.kt`).
- Settings: "Ã˜Â§Ã™â€žÃ˜ÂªÃ˜Â­Ã™â€¦Ã™Å Ã™â€ž Ã˜Â§Ã™â€žÃ˜Â³Ã˜Â±Ã™Å Ã˜Â¹" section with **Floating popup** and **Clipboard detection** switches and an "add tile" button (one tap on Android 13+).
- 6 unit tests for supported-link detection, link normalisation and duplicate detection (30 total).

### Removed
- Account linking: `LoginActivity`, Instagram/TikTok login buttons and status, cookie handling (`--cookies`, cookie builders). Cookies saved by older versions are deleted on start.

### Changed
- Share no longer opens the full app (unless the popup switch is off). Settings regrouped: Ã˜Â§Ã™â€žÃ˜ÂªÃ˜Â­Ã™â€¦Ã™Å Ã™â€ž / Ã˜Â§Ã™â€žÃ˜ÂªÃ˜Â­Ã™â€¦Ã™Å Ã™â€ž Ã˜Â§Ã™â€žÃ˜Â³Ã˜Â±Ã™Å Ã˜Â¹ / Ã˜Â§Ã™â€žÃ™â€¦Ã˜Â­Ã˜Â±Ã™Æ’ / Ã™â€¦Ã™Æ’Ã˜Â§Ã™â€  Ã˜Â§Ã™â€žÃ˜Â­Ã™ÂÃ˜Â¸ / Ã˜Â³Ã˜Â¬Ã™â€ž Ã˜Â§Ã™â€žÃ˜Â£Ã˜Â®Ã˜Â·Ã˜Â§Ã˜Â¡.

## [1.3.0] - 2026-11-25

### Fixed
- **Instagram/TikTok asking for login**: the phone was still running the library's bundled yt-dlp 2025.11.12 (reproduced on PC: Instagram fails with "login required" on that version, works on the current one). The library's updater uses the GitHub API, which mobile networks hit the 60/hour limit of. Now yt-dlp 2026.11.23 ships inside the app (overrides the library's resource, SHA256-verified) and a new updater uses the plain release redirect + asset download with checksum check, every 3 hours and on failure.
- No message asks to sign in any more; account linking is marked "not required".
- Vimeo links go through the embed player (works without account). DRM-protected videos get a clear message.

### Changed (speed)
- YouTube `formats=dashy` + 8 parallel chunks: ~1.8x faster on PC, and failed chunks are retried instead of failing the file.
- MP3: LAME fast mode (`compression_level 7`) at ~190 kbps, no extra metadata pass: conversion about twice as fast.
- If a download fails, the app checks for a newer yt-dlp by itself and retries once.

### Tested (PC, Python without curl_cffi like the phone, bundled yt-dlp)
YouTube MP3/MP4, TikTok MP4/MP3, Instagram MP4/MP3, Facebook, X, Vimeo, Pinterest, SoundCloud, Dailymotion: all OK without login. Reddit now requires an account for everyone (site-side block).

## [1.2.0] - 2026-11-25

### Fixed
- **Crash** when the card under the tiles changed (search again after a download, or typing after a result): the animation read data that was already gone (`!!` on null). Every animated slot now carries its own data.
- **App closing / downloads dying** when a link was shared from TikTok/Instagram: the screen opened inside their app and died when you went back. MainActivity is now `singleTask`, and downloads run in an app-wide engine kept alive by a foreground service with a progress notification.
- **Slow search**: name search no longer opens the video (full extraction + JS challenge in QuickJS). It now lists 10 YouTube results in one fast request (`--flat-playlist`).
- **Slow downloads**: one yt-dlp run per download (before: info + download = two extractions). YouTube uses `player_skip=js` (no slow JS solving on the phone), retries once on a stray 403, then falls back to the full method. `--force-ipv4` avoids IPv6 stalls.
- Link preview (title + thumbnail) comes from oEmbed in under a second instead of yt-dlp.

### Added
- Search results list with MP3/MP4 buttons and Ã¢Ëœâ€¦ on each row; download queue (wait list, clear).
- Settings: video quality (360/480/720/1080/best, by the short side so vertical videos work), audio MP3 or M4A (faster, no re-encoding), engine channel stable/nightly.
- Optional Instagram/TikTok sign-in (their own page in a WebView; only cookies are kept, app-private) for posts those sites refuse anonymously.
- Error card with retry / details / sign-in; "Ã˜Â³Ã˜Â¬Ã™â€ž Ã˜Â§Ã™â€žÃ˜Â£Ã˜Â®Ã˜Â·Ã˜Â§Ã˜Â¡" in Ã˜Â­Ã˜Â³Ã˜Â§Ã˜Â¨Ã™Å  with last error and last crash, copy button; crash recorder.
- 17 unit tests, including parsing of real yt-dlp search output.

## [1.1.0] - 2026-11-25

### Changed
- New interface from Ihab's design: neon purple hero (art cropped from the mockup), logo header with Premium badge, search bar, four gradient tiles (MP3, MP4, from link, favourites), floating bottom bar.
- Search accepts a link **or a song/video name** (first YouTube match) and shows a preview card (thumbnail, title, duration).

### Added
- Tabs: Ã˜ÂªÃ˜Â­Ã™â€¦Ã™Å Ã™â€žÃ˜Â§Ã˜ÂªÃ™Å  (download history), Ã™â€šÃ˜Â§Ã˜Â¦Ã™â€¦Ã˜ÂªÃ™Å  (favourites Ã¢Ëœâ€¦), Ã˜Â­Ã˜Â³Ã˜Â§Ã˜Â¨Ã™Å  (version, engine update, save folder).
- Light animations: staggered fade-in, breathing hero art with neon pulse and sparks, floating rocket, self-drawing underline, press-scale on buttons, sliding tab indicator, smooth progress bar, animated tab changes and toasts.
- 4 unit tests for history/favourites storage, search target and durations (11 total).
- A shared link received while the engine is still starting is searched as soon as it is ready.

## [1.0.0] - 2026-11-25

### Added
- Android app (Kotlin + Jetpack Compose) to download a video (MP4) or song (MP3) from a link.
- Share-target for links from other apps; paste from clipboard.
- Saving to `Download/IHE1B` via MediaStore (no storage permission).
- yt-dlp engine via youtubedl-android 0.18.1 with daily auto-update and manual update button.
- Signed release build script (`scripts/build-apk.ps1`) and keystore script; 7 unit tests.
