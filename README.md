<p align="center">
  <img src="assets/logo/yt-multiuploader-logo.png" alt="YT MultiUploader Logo" width="128" />
</p>

# YT MultiUploader (Android / Kotlin / Jetpack Compose)

Production-grade, personal-use Android application to upload videos across unlimited YouTube channels (including Brand Accounts) using resumable chunked uploads, Android Keystore AES-256-GCM encrypted token storage, WorkManager foreground sync (`dataSync`), and full metadata controls.

## Project Structure

```text
app/src/main/kotlin/com/ytmultiuploader/app/
├── YTMultiUploaderApp.kt             # @HiltAndroidApp + HiltWorkerFactory + notification channels
├── MainActivity.kt                   # AppCompatActivity (locales, dark mode, POST_NOTIFICATIONS, ACTION_SEND / ACTION_SEND_MULTIPLE)
├── data/
│   ├── local/db/                     # Room DB v1 (exportSchema = true)
│   │   ├── AppDatabase.kt & Converters.kt
│   │   ├── entity/                   # ChannelEntity (encrypted tokens), UploadQueueEntity, DraftEntity, TemplateEntity, Cached*, History, QuotaUsage
│   │   └── dao/                      # ChannelDao, UploadQueueDao, DraftDao, TemplateDao, MetadataCacheDao, UploadHistoryDao, QuotaUsageDao
│   ├── local/prefs/AppPreferences.kt # DataStore preferences
│   ├── security/                     # TokenCipher + KeystoreCryptoManager (AES-256-GCM)
│   ├── media/                        # MediaUriHelper, ThumbnailProcessor (<2 MB + frame extraction), PartialFileHasher
│   ├── remote/api/                   # YouTubeApiService (Retrofit), OAuthTokenApi, ResumableUploadClient (OkHttp streaming)
│   ├── remote/dto/YouTubeDtos.kt     # @Keep @Serializable DTOs
│   └── repository/                   # AuthManager, ChannelRepository, MetadataRepository, QuotaRepository, UploadRepository, UploadErrorMapper
├── domain/
│   ├── model/DomainModels.kt
│   ├── validator/UploadMetadataValidator.kt
│   └── usecase/UploadUseCases.kt     # PreflightCheckUseCase & EstimateUploadTimeUseCase
├── worker/
│   ├── ResumableUploadWorker.kt      # Streaming 8-16 MB chunks, WakeLock, 401 refresh, 404/410 re-init, Android 14/15 dataSync timeout guard
│   ├── ProcessingStatusPollWorker.kt
│   ├── UploadNotificationHelper.kt
│   └── UploadScheduler.kt
├── di/                               # DatabaseModule, NetworkModule, SecurityModule
└── ui/
    ├── theme/                        # Light / Dark Material 3 creator palette
    ├── components/                   # QuotaUsageBanner, ChannelPickerDialog, ScheduleDateTimeDialog
    ├── navigation/AppNavigation.kt   # Queue / Upload / Channels / History / Settings + EditVideo
    └── screens/                      # Queue, UploadForm, Channels, History, Edit, Settings
```

Localization: English (`res/values/strings.xml`) and Bangla (`res/values-bn/strings.xml`) with in-app runtime toggle via `AppCompatDelegate.setApplicationLocales`.

---

## 1. Google Cloud Console Setup (Manual Prerequisites)

1. Create a Google Cloud Project and enable **YouTube Data API v3**.
2. Configure the **OAuth Consent Screen**:
   - Add scopes:
     - `https://www.googleapis.com/auth/youtube.upload`
     - `https://www.googleapis.com/auth/youtube.force-ssl`
   - **Testing mode**: add personal Google accounts as **Test users** (max 100; note tokens expire every **7 days**).
   - Alternatively, click **Publish app** (for personal use, you'll click through the unverified app screen once per channel).
3. Create an **Android OAuth Client ID**:
   - Package name: `com.ytmultiuploader.app`
   - SHA-1 fingerprint:
     ```bash
     keytool -list -v -keystore <your-keystore.jks> -alias <your-alias>
     ```
   - Under **Advanced settings**, check **Enable custom URI scheme** (required for VidIQ-style direct Chrome Custom Tab + OAuth 2.0 PKCE Brand Account selection).
   - Set `ANDROID_OAUTH_CLIENT_ID=<your-client-id>.apps.googleusercontent.com` in `local.properties` and as GitHub Actions secret `ANDROID_OAUTH_CLIENT_ID`.
4. **Never commit or hard-code client secrets inside the APK.** (The Android OAuth Client ID is public and uses PKCE `S256` with zero client secret.)

### Optional Offline Refresh Proxy Mode
By default the app runs in `GIS_DIRECT` mode (pure Android OAuth Client ID via Google Identity Services `AuthorizationClient` — zero backend, zero secrets).

If you also want raw OAuth `refresh_token` strings stored encrypted in Room DB via `AuthorizationClient.requestOfflineAccess(webClientId)`:
1. Create a **Web Application** OAuth Client ID in Google Cloud Console.
2. Deploy a tiny HTTPS token-exchange proxy (e.g., Cloudflare Worker or Cloud Run) keeping the Web Client Secret strictly server-side with two endpoints:
   - `POST /exchange` with `{"server_auth_code": "..."}` → returns `{"access_token": "...", "refresh_token": "...", "expires_in": 3599}`
   - `POST /refresh` with `{"refresh_token": "..."}` → returns `{"access_token": "...", "refresh_token": "...", "expires_in": 3599}`
3. Set `WEB_CLIENT_ID` and `TOKEN_EXCHANGE_ENDPOINT` in `local.properties` or **Settings → Optional Offline Token Exchange Proxy**.

---

## 2. Build & Release Signing

1. Generate a release keystore once and **back it up in Google Drive / Email** so future APK updates always install in-place without losing app data:
   ```bash
   keytool -genkeypair -v -keystore signing/yt-multiuploader-release.jks -alias yt-multiuploader -keyalg RSA -keysize 4096 -validity 10000
   ```
2. Copy `keystore.properties.example` to `keystore.properties` (never commit it) and fill in passwords/alias.
3. Build & test:
   ```powershell
   .\gradlew.bat assembleDebug testDebugUnitTest
   .\gradlew.bat assembleRelease
   ```
   Release builds run full R8 minification & resource shrinking using `app/proguard-rules.pro`.

---

## 3. Multi-Channel Test Matrix

Verify across 3+ channels (including at least 1 Brand Account):
- [ ] **Public**, **Unlisted**, and **Scheduled** (`private` + future ISO-8601 UTC `publishAt`).
- [ ] **Multi-item queue**: pick 3+ videos (or share via `ACTION_SEND_MULTIPLE`), pause/resume/cancel/retry individual items.
- [ ] **Airplane mode mid-upload resume**: toggle airplane mode during a chunk upload; reconnect and confirm resume from exact byte (`Content-Range: bytes */total`).
- [ ] **1 GB+ video upload**: confirm low RAM usage, steady speed (MB/s), accurate ETA, and battery/storage pre-flight.
- [ ] **Force-kill mid-upload resume**: force-stop app during upload, reopen, resume cleanly from saved `session_uri`.
- [ ] **Duplicate partial hash check**: re-select an already uploaded video and confirm warning dialog triggers instantly.
- [ ] **Post-upload edit**: edit title, description, tags, privacy, and replace thumbnail from History.
- [ ] **Bangla/English & Dark Mode toggle** in Settings.
