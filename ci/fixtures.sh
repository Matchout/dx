#!/usr/bin/env bash
set -euo pipefail
mkdir -p app/src/debug/assets
cd app/src/debug/assets
ffmpeg -v error -f lavfi -i testsrc2=size=320x180:rate=24 -t 6 -c:v libx264 -g 48 -pix_fmt yuv420p -y test.mp4
ffmpeg -v error -i test.mp4 -c copy -f hls -hls_time 2 -hls_playlist_type vod -y test.m3u8
ffmpeg -v error -i test.mp4 -c copy -f dash -seg_duration 2 -y test.mpd
