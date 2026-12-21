#!/usr/bin/env bash
# Downloads the MediaPipe PoseLandmarker model into app assets.
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p app/src/main/assets
curl -L -o app/src/main/assets/pose_landmarker_full.task \
  https://storage.googleapis.com/mediapipe-models/pose_landmarker/pose_landmarker_full/float16/1/pose_landmarker_full.task
echo "Model downloaded to app/src/main/assets/pose_landmarker_full.task"
