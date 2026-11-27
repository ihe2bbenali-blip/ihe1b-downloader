# Publishing ihe1b Downloader (public release)

Release file: `dist/release/ihe1b-Downloader-2.0.0.apk` (+ `SHA256.txt`). Signed with `credentials/downloader-release.jks`
— **keep this key safe and private**: every future update must be signed with it, and its SHA-1 is registered in Google Cloud.

## What is in the APK
No personal data: no email, password, API key, client secret or token. Permissions: internet, network state,
notifications, foreground service (downloads + media playback), wake lock. Users' data stays on their phones
(see `docs/PRIVACY_POLICY.md`).

## "Connect YouTube" for every user
Google sign-in is configured in Google Cloud project `ihe1b-downloader` (Google Auth Platform):
1. **Audience → Publishing status: In production** (instead of Testing). Then any Google account can sign in.
2. Until Google **verifies** the app, users see "Google hasn't verified this app" → they tap **Advanced → Go to ihe1b Downloader**.
   Unverified apps with `youtube.readonly` (a sensitive scope) are limited to **100 users in total**.
3. To remove the warning and the 100-user limit, submit **verification** (Verification Center): needs an app home page,
   a public privacy policy URL (publish `docs/PRIVACY_POLICY.md`), a support email you are happy to show users,
   a short demo video of the sign-in flow, and a justification for `youtube.readonly`.
   ⚠ Google reviewers check the YouTube API Services Terms; an app that downloads YouTube videos or plays them in the
   background is likely to be **refused**, and the API project can be suspended.

## Where to publish
- **Not Google Play**: Play rejects apps that download from YouTube.
- Possible: your own website / Telegram / GitHub Releases (APK + SHA256), or F-Droid-style stores.
- Android 13+ users installing an APK must allow "Install unknown apps" for their browser/file app.

## License obligations (GPL-3.0)
The app bundles **youtubedl-android (GPL-3.0)**, so a public release must be offered under GPL-3.0 **with its full source
code** (e.g. a public GitHub repository without the `credentials/` folder). Do not publish `credentials/`.

## Legal note
Downloading content may break the terms of the sites and copyright law in some countries. Tell users to download only
content they have the right to save.
