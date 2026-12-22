# Privacy Policy — YT MultiUploader

**Effective Date:** December 22, 2026  
**Last Updated:** December 22, 2026  
**Package Name:** `com.ytmultiuploader.app`  
**Developer:** Rizwanami2  
**Live Policy URL:** https://rizwanami2.github.io/yt-multiuploader/privacy.html  
**App Home Page:** https://rizwanami2.github.io/yt-multiuploader/

## Summary

YT MultiUploader is a **local-first, open-source Android application**. It operates **no developer backend server**, contains **no ads or analytics SDKs**, and **never sells, rents, or shares** your Google or YouTube data with third parties.

## 1. Google & YouTube Data Accessed

When you explicitly connect a YouTube channel via Google OAuth 2.0 (PKCE `S256` in your system browser), the App requests only:

| OAuth Scope | Data Accessed | Purpose |
| --- | --- | --- |
| `openid`, `email` | Google account email address from the OAuth ID token | Identifies which Google account owns each connected YouTube channel |
| `https://www.googleapis.com/auth/youtube.upload` | Resumable upload session URI, byte offset, uploaded video ID | Streams user-selected videos directly from your device to YouTube |
| `https://www.googleapis.com/auth/youtube.force-ssl` | Channel profile (ID, title, handle, avatar, subscriber count, long-upload eligibility), playlists, video categories/languages, processing status, editable video metadata | Manages channels, uploads thumbnails & `.srt`/`.vtt` captions, assigns playlists, polls processing status, and edits metadata you explicitly update |

Short-lived OAuth access tokens and refresh tokens are received solely to maintain your channel connection and resume interrupted uploads. The App does **not** access Gmail, Google Drive, Contacts, Calendar, location, microphone, camera, comments, or watch history.

## 2. Device Files & Android Permissions

- **User-selected media:** Videos, thumbnails, and caption files are accessed only via Android's file picker / Storage Access Framework or Share Intents. No background gallery scanning.
- **Local app data:** Stored exclusively in the private Room database and DataStore (channels, encrypted tokens, upload queue, drafts, templates, cached categories/languages/playlists, quota counters, upload history, preferences).
- **Declared permissions:** `INTERNET`, `ACCESS_NETWORK_STATE`, `WAKE_LOCK`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC`, `POST_NOTIFICATIONS`, `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`, `REQUEST_INSTALL_PACKAGES` (only for SHA-256 + signing-cert verified APK updates), and `READ_EXTERNAL_STORAGE` (`maxSdkVersion="32"`).

## 3. How Data Is Used

- Authenticating chosen YouTube channels and refreshing expired tokens during active uploads.
- Uploading videos, thumbnails (compressed locally under 2 MB), and captions directly from device to YouTube.
- Resuming interrupted chunked uploads from YouTube's last confirmed byte offset.
- Showing channel stats, playlists, categories, languages, progress, history, and local quota usage.
- Saving reusable drafts and templates locally, and editing metadata for videos you select.

Data is **never** used for profiling, advertising, or training AI/ML models.

## 4. Data Sharing & Transfer

No data is sold, rented, or disclosed to third parties, advertisers, brokers, or analytics providers. Network requests go only to:
- Official Google/YouTube APIs (`accounts.google.com`, `oauth2.googleapis.com`, `www.googleapis.com`) to execute your requests.
- GitHub Releases (`api.github.com` / `github.com`) strictly to check/download signed APK updates — **zero Google user data is ever sent to GitHub**.

## 5. Storage, Encryption & Security

- Sandboxed on-device Room database & DataStore; no developer server.
- OAuth access & refresh tokens encrypted with **Android Keystore AES-256-GCM** using a unique random IV per record.
- `android:allowBackup="false"` and backup/extraction exclusions enabled.
- `android:usesCleartextTraffic="false"` — HTTPS/TLS enforced app-wide.
- OAuth 2.0 PKCE (`S256`) with zero embedded client secrets.
- APK updates verified against SHA-256 checksum, package name, anti-downgrade version code, and matching signing certificate.

## 6. Data Retention & Deletion

- **Server-side copies:** None (0 days).
- **Local data:** Retained on your device until you delete it, clear storage, or uninstall the App.
- **Disconnect a channel:** Tap delete in the **Channels** tab — calls `https://oauth2.googleapis.com/revoke`, clears tokens, and removes the channel and its queued items locally.
- **Revoke via Google:** https://myaccount.google.com/permissions
- **Erase all data:** Android Settings → Apps → YT MultiUploader → Storage → Clear storage, or uninstall the App.

## 7. Google API Services User Data Policy (Limited Use)

YT MultiUploader's use and transfer to any other app of information received from Google APIs will adhere to the [Google API Services User Data Policy](https://developers.google.com/terms/api-services-user-data-policy), including the Limited Use requirements. Google/YouTube data is never used for advertising, sold to brokers, read by humans, or used to train AI/ML models.

## 8. Cookies, Analytics & Ads

No ads, no third-party analytics SDKs, and no tracking cookies in the App or on the static documentation site.

## 9. Third-Party Policies

- YouTube Terms of Service: https://www.youtube.com/t/terms
- Google Privacy Policy: https://policies.google.com/privacy
- Google Account Permissions: https://myaccount.google.com/permissions
- GitHub Privacy Statement: https://docs.github.com/site-policy/privacy-policies/github-general-privacy-statement

## 10. Rights, Children & Changes

You retain full GDPR/UK GDPR/CCPA-style control directly on-device (access, edit, revoke, delete anytime). Not directed to children under 13. Updates will be posted to https://rizwanami2.github.io/yt-multiuploader/privacy.html with an updated "Last Updated" date.

## 11. Contact

- GitHub Issues: https://github.com/Rizwanami2/yt-multiuploader/issues
- Repository: https://github.com/Rizwanami2/yt-multiuploader
- App Home Page: https://rizwanami2.github.io/yt-multiuploader/
