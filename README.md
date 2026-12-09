# EchoWrap

A **100% offline, zero-polling Android music monitor & Spotify Wrapped–style recap** built with Kotlin, Jetpack Compose, and Room.

EchoWrap watches what you listen to in **any** music player (Huawei Music, Poweramp, Musicolet, VLC, Retro Music, etc.) without needing Google Play Services or internet access, and builds your Wrapped stories and stats offline.

---

## Multi-Day Monitoring & Huawei EMUI Survival

- **Event-driven `MediaSession` listener:** Uses Android's `NotificationListenerService` + `MediaSessionManager` with zero polling loops and zero wake locks.
- **Keep-Alive Monitor + Auto-Rebind:** Includes an optional silent, minimal foreground service (`MonitorKeepAliveService`) plus boot/app-open `requestRebind()` so Huawei EMUI / PowerGenie doesn't kill tracking overnight.
- **Live Health Indicator:** Activity shows whether the listener is actively connected right now, with a 1-tap **Reconnect Now** button if Android ever unbinds it.

---

## Threshold-Gated & Pause-Safe Recording

- **Only records once minimum length is crossed:** Songs under `30s` or `50%` (whichever comes first, customizable in Settings) are not added to your log.
- **Pausing never resets progress:** Pausing freezes accumulated time cleanly; even if a player briefly drops and recreates its `MediaSession` during a pause (up to 15 minutes), EchoWrap resumes from your banked progress and upgrades the same single record to `FULL` (`85%+`).
- **Automatic watermark cleaner:** Strips download-site suffixes (such as `MassTamilan.com`, `MassTamilan.dev`, `Starmusiq`, etc.) from titles and artist tags before saving.

---

## Features

- **Activity Tab:** Personalized greeting, live Monitor Health pill, Now Monitoring card with threshold progress bar, Today's Offline Pulse, and Recorded Listening Log.
- **Wrapped Tab:** Switch between **This Year**, **This Month**, **Last 30 Days**, and **All Time**. Interactive 2026-style vertical Story Mode + 1080x1920 thermal PNG poster export to `Pictures/EchoWrap`.
- **Settings Tab:** Display name, Theme & Color Studio (5 themes + 6 accent colors), 24/7 Keep-Alive toggle, threshold sliders, app filter whitelist, and offline `.json` backup/merge.
- **100% Air-Gapped Security:** `INTERNET` and `ACCESS_NETWORK_STATE` permissions are stripped at manifest level, `allowBackup` is disabled, and backups are validated locally.
