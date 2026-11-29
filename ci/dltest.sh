#!/bin/bash
# Video download tests (blob:, network capture fallback, HLS TS / AES-128 / fMP4 / byterange) on the emulator.
# Needs ci/www/media (ci/make_media.sh) and ffprobe on the host. Writes shots/dl_results.txt; exit 1 on failure.
set -x
P=app.bharosa.browser
A=$P/.MainActivity
H=http://10.0.2.2:8000
UI="python3 ci/ui.py"
mkdir -p shots/files
RES=shots/dl_results.txt
: > $RES
SEG_DELAY=0.6 nohup python3 ci/serve.py 8000 > shots/server_log.txt 2>&1 &
SRV=$!
sleep 2
curl -sf -o /dev/null $H/../ 2>/dev/null; curl -sf -o /dev/null http://127.0.0.1:8000/blob.html && echo "server up"
adb shell pm grant $P android.permission.POST_NOTIFICATIONS
adb shell cmd locale set-app-locales $P --user 0 --locales en-US
adb shell am force-stop $P
sleep 1
adb shell am start -W -n $A
sleep 3
adb shell ls -l /sdcard/Download/ > shots/dl_before.txt 2>&1
adb logcat -c

open_page() { adb shell am start -W -n $A -a android.intent.action.VIEW -d "$H/$1"; sleep ${2:-8}; }
# tap the floating "Download video (N)" button, then the list item, then the dialog's Download button
fab_pick() {
  $UI tap '^Download video.*' 25 || return 1
  sleep 1
  $UI tap "$1" 15 || return 1
  sleep 1
}
confirm() { $UI tap '^Download$' 15; }

# (a) blob: video fetched from an extension-less API URL
open_page blob.html 10
adb exec-out screencap -p > shots/dl_01_blob_page.png
fab_pick '^Video playing on this page.*' && adb exec-out screencap -p > shots/dl_02_blob_dialog.png && confirm
sleep 6

# (c) network capture: blob URL revoked, must fall back to the real .mp4 request
open_page capture.html 10
fab_pick '^Video playing on this page.*' && confirm && sleep 2 && adb exec-out screencap -p > shots/dl_03_capture_fallback.png
sleep 6

# (b) HLS: master playlist (TS), AES-128 with IV, AES-128 IV = sequence, fMP4, byterange
open_page hls_ts.html 8
fab_pick '^Streaming video \(HLS\).*' && adb exec-out screencap -p > shots/dl_04_hls_dialog.png && confirm
sleep 3
adb shell cmd statusbar expand-notifications
sleep 2
adb exec-out screencap -p > shots/dl_05_hls_progress_notification.png
adb shell cmd statusbar collapse
sleep 1
adb shell am start -W -n $A -a app.bharosa.browser.DOWNLOADS
sleep 2
adb exec-out screencap -p > shots/dl_06_downloads_in_progress.png
adb shell input keyevent 4
for pg in hls_aes hls_aes_seq hls_fmp4 hls_br; do
  open_page $pg.html 7
  fab_pick '^Streaming video \(HLS\).*' && confirm
  sleep 2
done
sleep 25
adb shell am start -W -n $A -a app.bharosa.browser.DOWNLOADS
sleep 3
adb exec-out screencap -p > shots/dl_07_downloads_done.png
adb shell input keyevent 4

adb shell ls -l /sdcard/Download/ > shots/dl_after.txt 2>&1
cat shots/dl_after.txt
adb logcat -d -s RangSaver:* chromium:* DownloadManager:* > shots/dl_logcat.txt 2>&1
adb logcat -d -b crash > shots/crash_dl.txt 2>&1
kill $SRV

# check each expected file: exists, non-zero, ffprobe duration
fail=0
check() { # name, min_seconds, expect (codec/format hint)
  f="/sdcard/Download/$1"
  if adb pull "$f" "shots/files/$1" >/dev/null 2>&1 && [ -s "shots/files/$1" ]; then
    sz=$(stat -c %s "shots/files/$1")
    info=$(ffprobe -v error -show_entries format=duration,format_name:stream=codec_name,width -of csv=p=0 "shots/files/$1" | tr '\n' ' ')
    dur=$(ffprobe -v error -show_entries format=duration -of csv=p=0 "shots/files/$1" | cut -d. -f1)
    if [ -n "$dur" ] && [ "$dur" -ge "$2" ] && echo "$info" | grep -q "$3"; then echo "PASS $1 size=$sz $info" >> $RES
    else echo "FAIL $1 size=$sz $info (want >=${2}s, $3)" >> $RES; fail=1; fi
  else echo "FAIL $1 missing" >> $RES; fail=1; fi
}
check "Blob test.mp4" 7 h264
check "Capture test.mp4" 7 h264
check "HLS master TS.ts" 29 "640"
check "HLS AES key IV.ts" 19 h264
check "HLS AES seq IV.ts" 29 h264
check "HLS fMP4.mp4" 19 h264
check "HLS byterange.ts" 11 h264
# only crashes of Rang One count (uiautomator itself sometimes dies with "Bad file descriptor")
grep -q "Process: $P" shots/crash_dl.txt && { echo "FAIL app crash" >> $RES; fail=1; }
rm -rf shots/files
cat $RES
exit $fail
