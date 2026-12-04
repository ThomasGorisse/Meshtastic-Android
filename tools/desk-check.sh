#!/usr/bin/env bash
# Placement, link and relay on a replayed ARCore session. Logs only: no screen capture.
set -uo pipefail
P=com.geeksville.mesh.google.debug.deskreplay
A=$P/org.meshtastic.app.xr.DeskTableReplayActivity
D=/sdcard/Android/data/$P/files
a() { timeout 60 adb "$@"; }
say() { echo "[desk $(date +%s)] $*" | tee -a "$AR_OUT/timeline.txt"; }
infra() { say "infra: $*"; echo infra > "$AR_OUT/verdict.txt"; exit 1; }
a uninstall $P >/dev/null 2>&1
a install -t "$(find "$APK_DIR" -name '*.apk' | head -1)" | grep -q Success || infra install
a shell pm grant $P android.permission.CAMERA
a shell mkdir -p $D
a push "$AR_CLIP" $D/desk.mp4 || infra push
a logcat -G 16M; a logcat -c
trap 'a logcat -d -s DeskTable:V ARCore:W SceneView:V AndroidRuntime:E > "$AR_OUT/logcat.txt"' EXIT
wait_log() { for _ in $(seq 1 $(($2 / 2))); do a logcat -d -s DeskTable:V | grep -q -i "$1" && return 0; sleep 2; done; return 1; }
a shell am start -n $A --es ar_playback_file $D/desk.mp4 --es ar_action place
rc=0
wait_log "table placed" 200 && say "PLACED" || { say "NOT PLACED"; rc=1; }
a shell am start --activity-single-top -n $A --es ar_action link --el ar_from 1 --el ar_to 3
wait_log "link shown" 60 && say "LINK" || { say "NO LINK"; rc=1; }
a logcat -d -s DeskTable:V > "$AR_OUT/logcat-pass1.txt"
# Second pass over the same clip: relay right after placement, while the table is still in view.
a logcat -c
a shell am start -S -n $A --es ar_playback_file $D/desk.mp4 --es ar_action place
wait_log "table placed" 200 && say "PLACED (pass 2)" || { say "NOT PLACED (pass 2)"; rc=1; }
a shell am start --activity-single-top -n $A --es ar_action relay
wait_log "relay placed" 90 && say "RELAY" || { say "NO RELAY"; rc=1; }
exit $rc
