# Decisions (ADR log)

One entry per significant decision. Newest at the bottom. Never edit an old decision — add a new one that supersedes it.

## ADR-001: Project template — 2026-11-25
- **Status:** accepted
- **Context:** New project bootstrapped.
- **Decision:** Use the empty template.
- **Consequences:** Standard docs, formatting and testing setup from day one.

## ADR-002: Native Kotlin + youtubedl-android — 2026-11-25
- **Status:** accepted (Ihab approved the library download)
- **Context:** Ihab wants a phone app. yt-dlp is the most reliable free downloader; on Android it needs Python.
- **Decision:** Kotlin + Compose with `io.github.junkfood02.youtubedl-android` 0.18.1 (library + ffmpeg; GPL-3.0), which bundles Python, yt-dlp, FFmpeg and QuickJS.
- **Consequences:** APK ~71 MB. Personal use only (GPL-3.0 would require publishing source if distributed). Gradle 8.7 / AGP 8.5.2 / Kotlin 2.0.21 reused from the local cache.

## ADR-003: arm64 only, Android 10+ — 2026-11-25
- **Decision:** `abiFilters = arm64-v8a`, `minSdk = 29`.
- **Consequences:** Smaller APK; saving through MediaStore needs no storage permission. Very old phones are not supported.

## ADR-005: UI from Ihab's mockup (v1.1.0) — 2026-11-25
- **Decision:** Hero art and rocket are cropped from Ihab's own mockup (`res/drawable-nodpi/hero_*.png`, Premium badge removed with ffmpeg delogo); logo and icons are vectors. Layout is LTR like the mockup, Arabic text right-aligned. The "most downloaded" row from the mockup is left out on Ihab's request. No new libraries (no Coil, no icon pack): thumbnails load with `URL` + `BitmapFactory`.
- **Mapping of mockup buttons:** "من رابط" = paste link from clipboard; "المفضلة" and "قائمتي" = favourites list; "حسابي" and ⚙ = settings page; "Premium" = toast (everything is free, no payments).

## ADR-009: Instant popup via accessibility copy signals + focus probe (v1.5.0) — 2026-11-26
- **Context:** Ihab wants the popup to appear by itself when a link is copied in any app, without Share.
- **Verified (AOSP source, 5 research agents):** no non-privileged app can read the clipboard or receive clip-changed callbacks without input focus (ClipboardService.clipboardAccessAllowed; listener dispatch re-checks; READ_CLIPBOARD_IN_BACKGROUND is signature|role). An enabled AccessibilityService may start activities from the background (BIND_ALLOW_BACKGROUND_ACTIVITY_STARTS).
- **Decision:** opt-in `CopyWatchService` (canRetrieveWindowContent=false) only matches the short text of clicks/toasts/announcements against copy keywords (`CopyTrigger.kt`, unit-tested); on a hint it starts a 1-px, ALT_FOCUSABLE_IM probe activity that reads the clipboard in onWindowFocusChanged, then shows the card or finishes. Clips are read once (timestamp), sensitive clips skipped, Android 12+ non-URL clips not read.
- **Limits:** Android 12+ shows "pasted from your clipboard"; snackbar-only "copied" UIs rely on the click text; Samsung SystemUI behaviour unverified; sideloaded installs need "Allow restricted settings" (Android 13+); Force stop disables the service.

## ADR-008: Quick popup without overlay permission; clipboard only in focus (v1.4.0) — 2026-11-25
- **Context:** Ihab asked for a floating MP4/MP3 popup over other apps and automatic detection of copied links.
- **Android limits:** since Android 10, an app can read the clipboard only while it is the default keyboard or has input focus; background clipboard listeners get nothing. Getting around that (invisible focused overlays, accessibility services, a custom keyboard) would bypass a privacy protection, so it is not done. A popup that appears *by itself* at the moment of copying is therefore not possible on any Android version this app supports (minSdk 29).
- **Decision:** the popup is a translucent activity (`Theme.IHE1B.Popup`) started by a user action — Share, text-selection menu (`PROCESS_TEXT`), or the quick-settings tile — so it draws over the current app with **no SYSTEM_ALERT_WINDOW permission**. Copied links are detected when ihe1b gains focus or when the tile is tapped. Downloads reuse `Engine` + `DownloadService` (no second engine).
- **Consequences:** zero new runtime permissions. Android 12+ shows its own "ihe1b pasted from your clipboard" notice when a new link is read (expected, transparent). Account linking removed entirely; old cookie files deleted.

## ADR-007: Ship yt-dlp in the app + own updater (v1.3.0) — 2026-11-25
- **Context:** On the phone Instagram/TikTok still failed and asked for login. The library ships yt-dlp 2025.11.12 and updates through `api.github.com` (60 req/h per IP; mobile carriers share IPs), so the update silently failed. Running 2025.11.12 on PC reproduced the exact Instagram error.
- **Decision:** `app/src/main/res/raw/ytdlp` (yt-dlp 2026.11.23, SHA256 e8665ed6…5256 from the official SHA2-256SUMS) overrides the library resource. `YtDlpUpdater` installs it on first run/app update, then checks `github.com/yt-dlp/yt-dlp/releases/latest` (redirect, no API) and downloads the `yt-dlp` asset, verified against `SHA2-256SUMS`. When replacing the bundled file, update `YtDlpUpdater.BUNDLED_VERSION` (a unit test checks both match).
- **Speed:** `youtube:formats=dashy` with `--concurrent-fragments 8` instead of aria2c (no extra 19 MB library, tested faster on PC). Skipping YouTube's webpage request was tested and rejected (bot check).
- **Not possible without account:** Reddit (blocks all anonymous access), DRM-protected videos.

## ADR-006: Speed + reliability engine (v1.2.0) — 2026-11-25
- **Context:** Ihab: search and downloads slow, TikTok/Instagram fail, app closes by itself. PC tests with plain Python yt-dlp (no curl_cffi, like the phone) showed TikTok and Instagram download fine with the app's options, so the failures came from the app (screen opened inside the sharing app's task, killed on return) and the crash came from an animation reading null data. The library always adds `--js-runtimes quickjs`, so every YouTube run solved JS challenges in slow QuickJS — twice per song.
- **Decision:** Application-wide `Engine` + foreground `DownloadService`; `singleTask`; flat YouTube search; oEmbed previews; one yt-dlp run per download; YouTube `player_skip=js` first (tested 8/8 OK on PC, one stray 403 seen → one fast retry), full extraction as last resort; format choice by `-S res:N` (short side). aria2c (19 MB) not added: untestable without a device, and the gains above come first.
- **Consequences:** Downloads survive leaving the app. If YouTube ever blocks the fast path, the app still works through the fallback (slower). Instagram may still need the optional sign-in on some mobile networks.

## ADR-004: Prefer H.264 video — 2026-11-25
- **Context:** First test returned AV1, which older phones play badly.
- **Decision:** Format order H.264+M4A → MP4 → anything (merged to MP4).
