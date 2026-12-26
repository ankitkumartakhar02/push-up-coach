<div align="center">

# 🏋️ Push-Up Coach

**Your camera counts your push-ups. Your form gets corrected by voice.**

A native Android app that tracks your body in real time, counts clean reps,
corrects your form, and keeps your full training report — all on-device.

[![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://github.com/ankitkumartakhar02/push-up-coach/releases)
[![Release](https://img.shields.io/badge/Release-V1.0%20Pre--release-orange?style=for-the-badge)](https://github.com/ankitkumartakhar02/push-up-coach/releases/tag/V1.0)
[![Kotlin](https://img.shields.io/badge/Kotlin-Native-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](#-tech-stack)
[![MediaPipe](https://img.shields.io/badge/MediaPipe-Pose%20Tracking-00897B?style=for-the-badge)](#-tech-stack)

[**⬇️ Download Push-Up Coach APK**](https://github.com/ankitkumartakhar02/push-up-coach/releases/tag/V1.0)

</div>

---

## ✨ Features

- 📷 **Full-screen front camera** with setup check (full body, distance, light) and 3-2-1 countdown
- 🦴 **33 body landmarks tracked per frame** with skeleton overlay, fully on-device
- 🔢 **Smart rep counting** from elbow angle and body line — clean reps, half reps, form score, big live counter
- 🗣️ **Voice coach** (Hinglish / English) — rep counts and form corrections: hips sagging/piking, elbows flaring, depth, tempo
- 🎥 **Set recording** with in-app playback, share/download, and history
- 👥 **Profiles** for different people, with daily targets
- 📊 **Full report** — today / week / all-time, best set, streak, clean %, reps/min, leaderboard, 14-day and 8-week charts, CSV export
- 🔒 **Private by design** — all data stays on your phone, no account, no cloud

## ⬇️ Installation

1. Download the APK from the [V1.0 pre-release](https://github.com/ankitkumartakhar02/push-up-coach/releases/tag/V1.0).
2. Open it on an Android 8.0+ phone and allow **Install unknown apps** if asked.
3. Allow camera permission, place the phone so your full body is visible, and tap **START**.

## ⚠️ Known issue

This is a **pre-release**. Rep counting can occasionally count movement when you are not doing push-ups. A counting fix is planned — please share your feedback in Issues.

## 🛠️ Tech Stack

| Layer | Technology |
|---|---|
| Language | Kotlin (native Android) |
| Pose tracking | MediaPipe PoseLandmarker (on-device) |
| Camera | CameraX |
| Min Android | 8.0 (API 26) |

## 📁 Project Structure

```
app/src/main/java/com/ankit/pushupcoach/   # App code: tracking, counting, voice, report
app/src/main/res/                          # Layouts, drawables, themes
scripts/download-model.sh                  # Downloads the pose model before building
```

## 🔨 Build from source

Requirements: JDK 17, Android SDK (API 34), Android 8.0+ device.
The pose model is a binary asset and is not stored in this repository — run `scripts/download-model.sh` before building.

## 👨‍💻 Author

**Ankit Kumar** — B.Tech CSE, Government Engineering College Bharatpur
[GitHub](https://github.com/ankitkumartakhar02) · [Portfolio](https://ankit-portfolio-brown.vercel.app)
