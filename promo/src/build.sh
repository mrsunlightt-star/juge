#!/usr/bin/env bash
# Rebuild the promo video from source assets. Requires macOS (`say`), Python 3 with PIL/NumPy/SciPy, Playwright + Chrome, and ffmpeg.
set -euo pipefail
cd "$(dirname "$0")/../.."

FPS=30
DUR=42
OUT="promo/juge-promo-1080x1920.mp4"

python3 promo/src/make_cards.py
python3 promo/src/make_vo.py
python3 promo/src/make_audio.py

rm -rf promo/frames && mkdir -p promo/frames
python3 promo/src/capture.py --start 0 --end "$DUR" --fps "$FPS" --out promo/frames --job full

ffmpeg -y -hide_banner -loglevel error \
  -framerate "$FPS" -i promo/frames/frame_%05d.jpg \
  -i promo/audio/mix_raw.wav \
  -filter_complex "[0:v]scale=1080:1920:flags=lanczos,format=yuv420p[v];[1:a]volume=0.8dB,aresample=48000[a]" \
  -map "[v]" -map "[a]" \
  -c:v libx264 -preset slow -crf 17 -profile:v high -level 4.2 \
  -x264-params "keyint=60:min-keyint=30:scenecut=0" \
  -colorspace bt709 -color_primaries bt709 -color_trc bt709 -color_range tv \
  -c:a aac -b:a 256k -ar 48000 -ac 2 -movflags +faststart -shortest \
  "promo/_untagged.mp4"

ffmpeg -y -hide_banner -loglevel error -i "promo/_untagged.mp4" -map 0 -c copy \
  -bsf:v h264_metadata=colour_primaries=1:transfer_characteristics=1:matrix_coefficients=1 \
  -movflags +faststart "$OUT"
rm -f "promo/_untagged.mp4"
echo "built $OUT"
