# Security Policy & Architecture

EchoWrap is designed as a **100% air-gapped, offline-first** Android application.

## Built-in Protections

- **Zero Network Access:** `INTERNET` and `ACCESS_NETWORK_STATE` permissions are explicitly stripped via `tools:node="remove"` in `AndroidManifest.xml`, and `usesCleartextTraffic` is disabled.
- **No Unencrypted Cloud/ADB Backups:** `android:allowBackup="false"` prevents automatic device or ADB backups of your listening database. Use the manual offline JSON export in **Settings** instead.
- **Restricted MediaSession Control:** `EchoPlayerService` enforces caller validation in `MediaSession.Callback.onConnect`, allowing only EchoWrap itself, System UI media controls, and system/Bluetooth controllers.
- **Notification Privacy:** `MediaTrackerService` is protected by `BIND_NOTIFICATION_LISTENER_SERVICE`, does not override `onNotificationPosted`, and only reads media playback metadata when enabled.
- **Safe Local Storage & Backups:**
  - All SQLite queries use Room's compile-time parameterized SQL.
  - Cached album artwork filenames are SHA-256 hex digests verified against canonical directory boundaries.
  - Embedded artwork decoding uses two-pass downsampling (`BitmapFactory.Options.inSampleSize`) to prevent Out-Of-Memory crashes on large audio tags.
  - JSON backup imports enforce a 25 MB size cap, 250,000-event cap, schema checks, control-character stripping, and timestamp/duration bounds.

---

## Setting Up Private Release Signing for Public GitHub Builds

If you share EchoWrap APKs publicly on GitHub, configure your own private signing key so no one else can sign an update to your package ID:

1. Generate a keystore locally (never commit this `.jks` file to git):
   ```bash
   keytool -genkeypair -v -keystore echowrap-release.jks -keyalg RSA -keysize 2048 -validity 10000 -alias echowrap
   ```
2. Base64-encode `echowrap-release.jks` and add these 4 **Repository Secrets** on GitHub (**Settings → Secrets and variables → Actions**):
   - `KEYSTORE_BASE64`
   - `KEYSTORE_PASSWORD`
   - `KEY_ALIAS`
   - `KEY_PASSWORD`

When those secrets are present, `.github/workflows/build-apk.yml` automatically signs `app-release.apk` with your private key.
