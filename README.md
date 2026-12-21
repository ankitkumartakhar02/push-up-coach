# Push-Up Coach

A native Android app that counts push-ups with real-time, on-device body
tracking. Point the front camera at yourself, tap START, and the app tracks
33 body landmarks per frame, counts clean vs half reps, corrects your form
by voice, records the set, and keeps a full training report.

## Features

- Full-screen front camera with setup check (full body, distance, light)
  and a 3-2-1 countdown
- MediaPipe PoseLandmarker running on-device, per frame — 33 coordinate
  points plus skeleton overlay aligned to the preview
- Rep counting from elbow angle and body line: clean reps, half reps,
  form score, big live counter
- Voice coach in Hinglish or English: rep counts and form corrections
  (hips sagging/piking, elbows flaring, depth, tempo)
- Set recording with in-app playback, share/download, and history
- Profiles for different people (he/she), daily targets
- Report: today/week/all-time, best set, streak, clean %, half reps,
  reps/min, leaderboard, 14-day and 8-week charts, insights, CSV export
- All data stays on the phone — no account, no cloud

## Build

Requirements: JDK 17, Android SDK (API 34), Android 8.0+ device.

The pose model is a binary asset and is not stored in this repository.
Download it before building:

```bash
./scripts/download-model.sh
./gradlew assembleDebug
```

The APK is generated at `app/build/outputs/apk/debug/app-debug.apk`.

## How rep counting works

Each frame, the app reads shoulder, elbow, wrist, hip, knee and ankle
landmarks. A rep state machine watches the elbow angle and shoulder/hip
movement: go down past the depth threshold and come back up for a clean
rep; shallow dips count as half reps, and jitter is debounced so one
push-up is never counted twice. Form cues come from the shoulder-hip-ankle
body line, elbow flare, depth and tempo.

## Privacy

Camera frames are processed on the device. Recordings and training history
are stored locally in the app's private storage.
