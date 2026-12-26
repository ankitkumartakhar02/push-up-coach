<div align="center">

# 🏋️ Push-Up Coach

### Your camera counts. Your coach corrects. You just push.

A native Android app that watches your push-up form through the camera,
counts only clean reps, and corrects you by voice — **fully on-device, no account, no cloud.**

[![Download APK](https://img.shields.io/badge/⬇️_Download_APK-V1.0_Pre--release-F97316?style=for-the-badge)](https://github.com/ankitkumartakhar02/push-up-coach/releases/tag/V1.0)
[![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://github.com/ankitkumartakhar02/push-up-coach/releases)
[![Kotlin](https://img.shields.io/badge/Kotlin-Native-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](#-built-with)
[![MediaPipe](https://img.shields.io/badge/MediaPipe-33--Point_Pose-00897B?style=for-the-badge)](#-built-with)

</div>

---

## Why it exists

Counting your own reps while holding form is hard. A normal counter app just adds numbers —
it cannot see a half rep, sagging hips, or flared elbows. Push-Up Coach **sees** your body
and coaches every rep like a trainer standing next to you.

## How a set works

| 1️⃣ Set up | 2️⃣ Train | 3️⃣ Review |
|:---:|:---:|:---:|
| Phone placed so your full body is visible; app checks distance and light, then 3-2-1 countdown. | Skeleton overlay tracks 33 body points live. Voice counts reps and corrects form in Hinglish/English. | Full report: clean %, best set, streak, charts, history and set recording playback. |

## ✨ Features

| Feature | Detail |
|---|---|
| 📷 **Live pose tracking** | 33 body landmarks per frame, skeleton overlay, on-device MediaPipe |
| 🔢 **Honest counting** | Elbow angle + body line decide clean reps vs half reps, with form score |
| 🗣️ **Voice coach** | Rep counts plus corrections: hips sagging/piking, elbows flaring, depth, tempo |
| 🎥 **Set recording** | Record, play back, share/download, history |
| 👥 **Profiles & targets** | Different people, daily goals |
| 📊 **Full report** | Today/week/all-time, best set, streak, reps/min, leaderboard, 14-day & 8-week charts, CSV export |
| 🔒 **Private by design** | Everything stays on your phone |

## ⬇️ Install

1. Download the APK from the [**V1.0 pre-release**](https://github.com/ankitkumartakhar02/push-up-coach/releases/tag/V1.0).
2. Open it on an Android 8.0+ phone; allow **Install unknown apps** if asked.
3. Allow camera, place the phone for full-body view, tap **START**.

## ⚠️ Honest status

This is a **pre-release**. Counting can occasionally register movement when you are not
doing push-ups — a counting fix is planned. Feedback in [Issues](https://github.com/ankitkumartakhar02/push-up-coach/issues) helps.

## 🛠️ Built with

| Layer | Technology |
|---|---|
| Language | Kotlin (native Android) |
| Pose tracking | MediaPipe PoseLandmarker (on-device) |
| Camera | CameraX |
| Min Android | 8.0 (API 26) |

## 📁 Project structure

```
app/src/main/java/com/ankit/pushupcoach/   # Tracking, counting, voice, report
app/src/main/res/                          # Layouts, drawables, themes
scripts/download-model.sh                  # Fetches the pose model before building
```

## 🔨 Build from source

JDK 17 + Android SDK (API 34) + Android 8.0+ device.
The pose model is a binary asset kept out of git — run `scripts/download-model.sh` first.

---

<div align="center"><b>Ankit Kumar</b> · B.Tech CSE, Government Engineering College Bharatpur<br/>
<a href="https://github.com/ankitkumartakhar02">GitHub</a> · <a href="https://ankit-portfolio-brown.vercel.app">Portfolio</a></div>
