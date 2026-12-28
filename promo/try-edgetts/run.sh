#!/usr/bin/env bash
# Rebuild Edge TTS candidates, mixes, and full comparison videos. Run from anywhere.
set -euo pipefail
cd "$(dirname "$0")/../.."
python3 promo/try-edgetts/gen_candidates.py
# recreate the original synthetic BGM stem used as the constant background in A/B tests
python3 promo/src/make_audio.py >/dev/null
cp promo/audio/music.wav promo/try-edgetts/audio/music_synth_ducked.wav
rm -f promo/audio/music.wav promo/audio/voice.wav
python3 promo/try-edgetts/build_try.py
bash promo/try-edgetts/build_audition.sh
