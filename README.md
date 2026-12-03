# EchoWrap

A **100% offline, zero-polling Android listening tracker & Spotify Wrapped–style recap** built with Kotlin, Jetpack Compose, and Room.

Designed to work with **any local music player** (Huawei Music, Poweramp, Musicolet, VLC, Retro Music, etc.) without needing Google Play Services or an internet connection.

---

## Why It Doesn't Drain Battery

- **Event-driven `MediaSession` listener:** Uses Android's `NotificationListenerService` + `MediaSessionManager`. No background polling loops, no wake locks, and no per-second timers.
- **Timestamp math:** Stores monotonic `elapsedRealtime()` timestamps on play/pause/track changes to compute exact active listening duration.
- **Fast-path app filtering:** Non-music apps (social, video, messaging, browsers) are ignored immediately without decoding album artwork or touching SQLite.
- **Deduplicated artwork cache:** Cover art is downscaled (512px max) and stored once per album/track as WebP on disk, never duplicated inside Room.

---

## How "Listened" vs. "Skipped" Works

When you pause, stop, or switch tracks:
- **Under 5 seconds:** Ignored (prevents clutter when tapping Next quickly).
- **5s up to threshold:** Logged as **Skipped** (excluded from Top Songs play counts, tracked for skip stats).
- **30 seconds OR 50% of the song** *(whichever comes first)*: Counted as **Listened**.
- **85%+ of the song:** Tagged as a **Full Listen**.
- **Repeat-One loops:** Detected via playback position resets so looping the same track logs each play accurately.

All thresholds and player filters are customizable in **Settings**.

---

## Features

- **Activity Tab:** Live "Now Tracking" banner, Today's summary, and recent play log (`FULL`, `PLAY`, `SKIP`).
- **Wrapped Tab:** Switch between **This Year**, **This Month**, **Last 30 Days**, and **All Time**. Includes Listening Persona, Top Songs/Artists/Albums, 24-hour Listening Clock, Monthly Minutes, Streaks, and Player Breakdown.
- **Story Mode:** Interactive full-screen animated Wrapped slides (tap left/right, hold to pause).
- **Offline PNG Export:** Renders a 1080x1920 Wrapped summary poster straight to `Pictures/EchoWrap`.
- **Offline JSON Backup:** Export and merge your listening history across devices via local `.json` files.

---

## Huawei / EMUI Setup

1. Install the APK built by GitHub Actions (see **Actions -> EchoWrap-APKs**).
2. Open **EchoWrap** and tap **Enable Notification Access**.
3. On Huawei devices, open **Settings -> Apps -> App launch -> EchoWrap**, turn **OFF** *Manage automatically*, and enable **Auto-launch**, **Secondary launch**, and **Run in background** so EMUI doesn't unbind the listener when the screen locks.

---

## Building from Source

This repo includes a GitHub Actions workflow (`.github/workflows/build-apk.yml`) that runs unit tests and builds both `app-release.apk` (R8-minified) and `app-debug.apk` automatically on every push.

To build locally with Android Studio or Gradle 8.9+ and JDK 17:
```bash
gradle testDebugUnitTest assembleRelease
```
