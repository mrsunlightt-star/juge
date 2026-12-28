#!/usr/bin/env bash
# Build the 4-voice audition video (first 7.8s of each full sample, with a voice label).
set -euo pipefail
cd "$(dirname "$0")/../.."
D="promo/try-edgetts"
ffmpeg -y -hide_banner -loglevel error \
 -i "$D/juge-edgetts-xiaoxiao-mixkit.mp4" \
 -i "$D/juge-edgetts-xiaoyi-mixkit.mp4" \
 -i "$D/juge-edgetts-yunxi-mixkit.mp4" \
 -i "$D/juge-edgetts-yunyang-mixkit.mp4" \
 -loop 1 -i "$D/labels/xiaoxiao.png" \
 -loop 1 -i "$D/labels/xiaoyi.png" \
 -loop 1 -i "$D/labels/yunxi.png" \
 -loop 1 -i "$D/labels/yunyang.png" \
 -filter_complex "
 [0:v]trim=duration=7.8,setpts=PTS-STARTPTS[va];[0:a]atrim=duration=7.8,asetpts=PTS-STARTPTS[aa];
 [1:v]trim=duration=7.8,setpts=PTS-STARTPTS[vb];[1:a]atrim=duration=7.8,asetpts=PTS-STARTPTS[ab];
 [2:v]trim=duration=7.8,setpts=PTS-STARTPTS[vc];[2:a]atrim=duration=7.8,asetpts=PTS-STARTPTS[ac];
 [3:v]trim=duration=7.8,setpts=PTS-STARTPTS[vd];[3:a]atrim=duration=7.8,asetpts=PTS-STARTPTS[ad];
 [va][4:v]overlay=0:0:shortest=1[v0];[vb][5:v]overlay=0:0:shortest=1[v1];[vc][6:v]overlay=0:0:shortest=1[v2];[vd][7:v]overlay=0:0:shortest=1[v3];
 [v0][aa][v1][ab][v2][ac][v3][ad]concat=n=4:v=1:a=1[v][a]
 " -map "[v]" -map "[a]" -c:v libx264 -preset medium -crf 19 -pix_fmt yuv420p -r 30 -c:a aac -b:a 192k -ar 48000 -movflags +faststart "$D/voice-audition-mixkit.mp4"
