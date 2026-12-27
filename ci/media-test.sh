#!/usr/bin/env bash
set -euo pipefail
pkg=com.dcard.lite.debug
trap 'adb logcat -d -t 400 -s MediaProbe AndroidRuntime ExoPlayerImplInternal; adb uninstall "$pkg" || true' EXIT
adb install -r probe/app-debug.apk
adb shell input keyevent 82
read -r w h < <(adb shell wm size | tail -1 | grep -oE '[0-9]+x[0-9]+' | tr x ' ')
check_marker() {
  for i in {1..18}; do
    if adb logcat -d -s MediaProbe:I | grep -F "$1"; then return; fi
    sleep 1
  done
  exit 1
}
launch_probe() {
  adb shell am force-stop "$pkg"
  adb logcat -c
  adb shell am start -W -n "$pkg/com.dcard.lite.MediaProbe" --es mode "$1"
}
for type in list article; do
  launch_probe "$type"
  check_marker "FAB passed $type"
done
launch_probe photos
check_marker 'centered 1'
adb shell input swipe "$((w*8/10))" "$((h/2))" "$((w*2/10))" "$((h/2))" 300
check_marker 'centered 2'
adb logcat -c
adb shell input swipe "$((w*2/10))" "$((h/2))" "$((w*8/10))" "$((h/2))" 300
check_marker 'centered 1'
adb shell input keyevent 4
for type in mp4 m3u8 mpd; do
  launch_probe "$type"
  check_marker "first-frame $type"
  adb shell input keyevent 4
  sleep 1
  adb shell pidof "$pkg"
done
