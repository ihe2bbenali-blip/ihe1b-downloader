# Runbook — ihe1b-downloader

## Requirements (already on this PC)
- JDK 17 `C:\Users\ihe1b\Tools\jdk17`, Android SDK `C:\Users\ihe1b\Tools\android-sdk`, Gradle `C:\Users\ihe1b\Tools\gradle-8.7`.

## Build
| Task | Command |
|---|---|
| Test + build signed APK | `powershell -ExecutionPolicy Bypass -File scripts\build-apk.ps1` |
| Output | `dist\IHE1B-Downloader.apk` |

First run creates the signing key in `credentials\` (random password, never printed). **Back up `credentials\` privately** — updates must be signed with the same key.

## Install on the phone
1. Copy `IHE1B-Downloader.apk` to the phone (USB, Google Drive, Telegram "Saved messages"…).
2. Open it in **Files** → allow "Install unknown apps" for that app → Install.
3. First launch: wait for "الصق رابط فيديو أو أغنية" (it updates yt-dlp once; needs internet).

## Phone test checklist — quick popup (v1.4.0, not run yet: no device/emulator on the PC)
- [ ] Share a YouTube/TikTok/Instagram link → IHE1B: popup over the app, MP4 starts, popup closes, notification shows progress
- [ ] Same with MP3; with M4A selected in settings the button says M4A
- [ ] Select a link in a browser/notes → menu → "IHE1B تحميل" → popup
- [ ] Settings → add tile; copy a link; tap tile → popup with the link; clipboard detection off → tile shows "لصق"
- [ ] Copy a link, open ihe1b → popup once; reopen → not shown again for the same link (also with a different ?si=)
- [ ] Copy normal text / a Google link → no popup
- [ ] Popup switch off → Share opens the full app with the link
- [ ] Share while the app was closed (killed) and while it is in the background
- [ ] Settings show no account-linking section

## Phone test checklist (not done yet)
- [ ] YouTube video → MP4 plays in Gallery
- [ ] YouTube → MP3 plays in a music app
- [ ] Share from TikTok / Instagram works
- [ ] Cancel stops the job
- [ ] "تحديث المحرك" says updated / up to date

## Refreshing the bundled yt-dlp (before a release)
1. Latest tag: open `https://github.com/yt-dlp/yt-dlp/releases/latest` (redirects to `/tag/<version>`).
2. Download `yt-dlp` and `SHA2-256SUMS` from that release; check the SHA256 of `yt-dlp`.
3. Replace `app/src/main/res/raw/ytdlp`, set `YtDlpUpdater.BUNDLED_VERSION`, update the hash in `YtDlpUpdaterTest`, rebuild.
4. Test on PC like the phone: `C:\Users\ihe1b\Tools\Python313\python.exe -I app\src\main\res\raw\ytdlp <url>` (no curl_cffi, same as Android).

## Updating the app
Bump `versionCode` and `versionName` in `app/build.gradle.kts`, rebuild, install over the old one.

## Checkpoints and backups
- Checkpoint: `powershell -File C:\Users\ihe1b\Dev\scripts\checkpoint.ps1 -Path . -Message "..."`
- Backup: `powershell -File C:\Users\ihe1b\Dev\scripts\backup-projects.ps1 -Path .`

## Troubleshooting
| Symptom | Cause | Fix |
|---|---|---|
| "صار خطأ في التحميل" on a site that worked before | site changed, yt-dlp outdated | tap "تحديث المحرك", retry |
| "ما فيه اتصال بالإنترنت" | no network | check Wi-Fi/data |
| "الفيديو خاص أو يحتاج تسجيل دخول" | private / age-restricted | not supported (no login in v1) |
| App closes on launch | phone is 32-bit or < Android 10 | not supported |
| Errors in detail | — | `adb logcat -s IHE1B` |
