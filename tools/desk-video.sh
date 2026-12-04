#!/usr/bin/env bash
# Films the desk table in the emulator's synthetic virtual scene (no real room involved).
set -uo pipefail
P=com.geeksville.mesh.google.debug.deskreplay
A=$P/org.meshtastic.app.xr.DeskTableReplayActivity
OUT="$AR_OUT"; mkdir -p "$OUT/frames"
MACROS="${ANDROID_HOME:-$ANDROID_SDK_ROOT}/emulator/resources/macros"
a() { timeout 60 adb "$@"; }
say() { echo "[desk $(date +%s)] $*" | tee -a "$OUT/timeline.txt"; }
a uninstall $P >/dev/null 2>&1
a install -t "$(find "$APK_DIR" -name '*.apk' | head -1)" | grep -q Success || { echo infra > "$OUT/verdict.txt"; exit 1; }
a shell pm grant $P android.permission.CAMERA
a logcat -G 16M
a logcat -c
a shell wm size "${DESK_SIZE:-1080x2400}"; a shell wm density "${DESK_DENSITY:-420}"
a shell am start -n $A
( while :; do timeout 20 adb exec-out screencap -p > "$OUT/frames/$(date +%s%3N).png" 2>/dev/null; done ) &
SHOTS=$!
trap 'kill $SHOTS 2>/dev/null; a logcat -d > "$OUT/logcat-full.txt"; a logcat -d -s DeskTable:V ARCore:W AndroidRuntime:E > "$OUT/logcat.txt"; a logcat -d -b crash > "$OUT/crash.txt"' EXIT
wait_log() { # pattern seconds
  for _ in $(seq 1 $(($2 / 3))); do a logcat -d -s DeskTable:V | grep -q -i "$1" && return 0; sleep 3; done; return 1; }
sleep 60
say "camera: move to find the plane"
for i in $(seq 1 8); do
  say "macro $i: $(a emu automation play "$MACROS/Track_horizontal_plane" 2>&1 | tr -d '\r' | tr '\n' ' ')"
  sleep 20
  wait_log "plane" 6 && break
done
a logcat -d > "$OUT/logcat-tracking.txt"
if ! wait_log "plane" 3; then say "NO PLANE"; exit 1; fi
say "place"
a shell am start --activity-single-top -n $A --es ar_action place
wait_log "table placed" 90 || say "NOT PLACED"
sleep 30; say "link 1-3"
a shell am start --activity-single-top -n $A --es ar_action link --el ar_from 1 --el ar_to 3
wait_log "link shown" 60 || say "NO LINK"
sleep 30; say "link 2-4"
a shell am start --activity-single-top -n $A --es ar_action link --el ar_from 2 --el ar_to 4
sleep 30; say "relay"
a shell am start --activity-single-top -n $A --es ar_action relay
wait_log "relay" 60 || say "NO RELAY"
sleep 30; say "done"
wait_log "table placed" 3
