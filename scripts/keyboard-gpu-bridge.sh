#!/usr/bin/env bash
# Maintain the shell GPU bridge across ADB disconnects, APK updates and emulator restarts.
set -euo pipefail
serial="${1:-emulator-5554}"
mode="${2:-start}"
script_path="$(realpath "$0")"
run_dir="$(dirname "$script_path")/../build/keyboard-gpu"
mkdir -p "$run_dir"
if [[ "$serial" == *[!a-zA-Z0-9._:-]* ]]; then
    echo 'Invalid ADB serial.' >&2; exit 1
fi
pid_file="$run_dir/$serial.pid"
log_file="$run_dir/$serial.log"
if [[ "$mode" == --once ]]; then
    exec 8>"$run_dir/$serial.start.lock"
    flock -w 10 8 || exit 0
    [[ "$(timeout 5 adb -s "$serial" get-state 2>/dev/null)" == device ]] || exit 0
    if adb -s "$serial" shell pidof buwin-gpu-bridge 2>/dev/null | tr -d '\r' | grep -q '[0-9]'; then exit 0; fi
    package_path="$(adb -s "$serial" shell pm path com.monet.inputmethod.hyper | tr -d '\r' | sed -n 's/^package://p' | head -n 1)"
    [[ "$package_path" == /data/app/*/base.apk ]] || exit 0
    [[ "$package_path" != *[!a-zA-Z0-9/._=+~-]* ]] || exit 1
    # Detach on the device too: closing the ADB invocation must not stop rendering.
    adb -s "$serial" shell "CLASSPATH='$package_path' nohup app_process /system/bin --nice-name=buwin-gpu-bridge vn.honor.viettype.GlassGpuServer >/data/local/tmp/buwin-gpu-bridge.log 2>&1 </dev/null & sleep 1; pidof buwin-gpu-bridge"
    exit 0
fi
if [[ "$mode" == --watch ]]; then
    exec 9>"$run_dir/$serial.lock"
    flock -n 9 || exit 0
    echo "GPU bridge supervisor started for $serial"
    while true; do
        timeout 15 "$script_path" "$serial" --once || true
        sleep 3
    done
fi
if [[ "$mode" == stop ]]; then
    if [[ -f "$pid_file" ]]; then
        supervisor="$(cat "$pid_file")"
        if [[ "$supervisor" =~ ^[0-9]+$ ]]; then kill "$supervisor" 2>/dev/null || true; fi
        rm -f "$pid_file"
    fi
    adb -s "$serial" shell 'for p in $(pidof buwin-gpu-bridge); do kill "$p"; done' || true
    exit 0
fi
if [[ -f "$pid_file" ]] && kill -0 "$(cat "$pid_file")" 2>/dev/null; then
    echo "GPU bridge supervisor already running: $(cat "$pid_file")"
else
    python3 - "$script_path" "$serial" "$pid_file" "$log_file" <<'PY'
import subprocess,sys
script,serial,pid_file,log_file=sys.argv[1:]
with open(log_file,'ab',buffering=0) as log:
    child=subprocess.Popen([script,serial,'--watch'],stdin=subprocess.DEVNULL,stdout=log,stderr=log,start_new_session=True,close_fds=True)
with open(pid_file,'w') as f:f.write(str(child.pid))
print('GPU bridge supervisor:',child.pid)
PY
fi
"$script_path" "$serial" --once
