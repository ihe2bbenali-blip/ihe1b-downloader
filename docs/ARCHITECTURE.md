# Architecture — ihe1b-downloader

## Goal and constraints
- Goal: download a video or song from a link on the phone, fast and simply.
- Users: Ihab (personal use).
- Constraints: free tools only, Android 10+, arm64 phones, needs internet.

## Overview

```mermaid
flowchart LR
  Link[Pasted or shared link] --> UI[MainActivity - Compose]
  UI --> VM[DownloadViewModel]
  VM --> YTDL[yt-dlp in bundled Python - youtubedl-android]
  YTDL --> FF[bundled FFmpeg - merge / MP3]
  FF --> Cache[cacheDir/job]
  Cache --> MS[MediaSaver - MediaStore]
  MS --> DL[Download/IHE1B]
```

## Components
| Component | Responsibility | Tech |
|---|---|---|
| `MainActivity.kt` | Tabs, paste, share intent, open file, keep screen on | Compose Material 3 |
| `ui/Hero.kt`, `ui/HomeScreen.kt` | Animated hero, search bar, tiles, preview/progress cards | Compose animations |
| `ui/OtherScreens.kt`, `ui/BottomBar.kt` | تحميلاتي / قائمتي / حسابي, sliding bottom bar | Compose |
| `ui/Theme.kt`, `ui/Components.kt` | Colours, enter/press animations, cards, toast | Compose |
| `Engine.kt` | App-wide: init yt-dlp, fast search, download queue, YouTube fast path + fallback, history, auto-update, last error | Coroutines, youtubedl-android |
| `DownloadService.kt` | Foreground service: keeps downloads alive, progress + done notifications | Android FGS (dataSync) |
| `QuickDownloadActivity.kt` + `ui/QuickPopup.kt` | Floating MP4/MP3 popup over the current app (share, text selection, tile) | Translucent activity, Compose |
| `QuickTileService.kt` | Quick-settings tile → popup with the copied link | TileService |
| `ClipboardReader.kt` | Privacy-safe clipboard read (focus only, once per clip, no sensitive clips) + notification-permission helper | ClipboardManager |
| `QuickLinks.kt` | Supported-link rules, link normalisation, duplicate fingerprint, popup/clipboard settings | Kotlin (unit-tested) |
| `App.kt` | Starts Engine, notification channel, crash recorder | Application |
| `Net.kt` | oEmbed + thumbnails over plain HTTP | HttpURLConnection |
| `DownloadViewModel.kt` | Screen state: search results, preview, outcome, favourites, settings | Coroutines |
| `Store.kt` | History/favourites encoding, search target, durations | Kotlin (unit-tested) |
| `DownloadOptions.kt` | Pure logic: URL extraction, yt-dlp options, MIME, Arabic errors | Kotlin (unit-tested) |
| `MediaSaver.kt` | Copy result to public Downloads/IHE1B | MediaStore |

## External services / APIs
| Service | Used for | Cost | Secret |
|---|---|---|---|
| Video sites (YouTube, TikTok…) | Source media, through yt-dlp | free | none |
| GitHub releases (yt-dlp) | Engine self-update | free | none |

## Folder structure
- `app/src/main/java/com/ihe1b/downloader/` — app code
- `app/src/test/` — JVM unit tests
- `scripts/` — build + keystore scripts
- `credentials/` — signing key (git-ignored, back up privately)
- `dist/` — built APK (git-ignored)

## Test strategy
- Unit: `DownloadOptionsTest` (7 tests) — run by `build-apk.ps1`.
- Integration: same yt-dlp options verified on the PC yt-dlp (video → H.264+AAC MP4, audio → MP3).
- Manual checks on a phone: see RUNBOOK checklist.
