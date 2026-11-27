# Connect YouTube — one-time setup (app owner)

ihe1b Music reads the user's **liked videos, subscriptions and playlists** through the official
YouTube Data API v3 with Google's official authorization (read-only scope
`https://www.googleapis.com/auth/youtube.readonly`). Users never enter an API key, and the APK
contains **no client secret and no API key**: Google recognises the app by its package name and
signing certificate.

Search, browsing, playback, background audio and downloads work **without** this setup.

## Values you need

| Field | Value |
|---|---|
| Package name | `com.ihe1b.downloader` |
| SHA-1 signing certificate | `7A:7A:E0:87:2D:AF:DB:D9:D1:6E:04:E3:20:91:70:70:F0:F1:62:6B` |

(SHA-1 of `credentials/downloader-release.jks`; it is public, not a secret. If the key ever
changes, run `apksigner verify --print-certs dist\IHE1B-Downloader.apk` and update it in Google Cloud.)

## Steps (about 10 minutes, free)

1. Open <https://console.cloud.google.com/> with your Google account → **New project** (e.g. `ihe1b`).
2. **APIs & Services → Library** → search **YouTube Data API v3** → **Enable**.
3. **APIs & Services → OAuth consent screen** (Google Auth Platform):
   - User type **External**, app name `ihe1b Downloader`, your email as support/developer contact.
   - **Data access / Scopes**: add `.../auth/youtube.readonly`.
   - **Audience / Test users**: add the Google account(s) you will connect with.
   - Leave the app in **Testing** (no Google review needed for your own accounts).
4. **APIs & Services → Credentials → Create credentials → OAuth client ID**:
   - Application type **Android**, package `com.ihe1b.downloader`, SHA-1 from the table above → **Create**.
5. On the phone: ihe1b → **Music → Library → Connect YouTube Account** → choose the account → allow.

No rebuild of the app is needed after these steps.

## Notes

- In **Testing** mode Google may ask you to approve again after about 7 days; tap Connect again.
- Daily quota: 10,000 API units per day (one page of likes/subscriptions costs about 1 unit).
- Disconnect in **Music → Library → Disconnect**: ihe1b revokes its access at Google and forgets the account.
- Errors shown in the app:
  - "Google sign-in isn't set up for this app yet" → step 4 missing or wrong SHA-1/package.
  - "YouTube Data API is not enabled…" → step 2.
  - Access blocked / not a test user → add the account in step 3.
