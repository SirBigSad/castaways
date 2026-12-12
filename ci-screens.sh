#!/bin/bash
# Installs the freshly built APK on an emulator, lets the island run, and photographs each screen.
set -u
mkdir -p shots
adb install -r Castaway.apk
adb shell pm grant com.castaway.sim android.permission.POST_NOTIFICATIONS || true
adb shell am start -n com.castaway.sim/.MainActivity
sleep 25
adb exec-out screencap -p > shots/00-first-launch.png
# Swap in an island five years old, with a second camp people are living at.
adb shell am force-stop com.castaway.sim
adb root || true; sleep 5
D=/data/data/com.castaway.sim/files
OWNER=$(adb shell stat -c %u:%g $D | tr -d '\r')
adb push old-island.json /data/local/tmp/castaway-state.json
adb shell "cp /data/local/tmp/castaway-state.json $D/castaway-state.json && chown $OWNER $D/castaway-state.json && chmod 600 $D/castaway-state.json && restorecon $D/castaway-state.json"
adb shell ls -la $D
adb shell am start -n com.castaway.sim/.MainActivity
sleep 45
shot() { adb exec-out screencap -p > "shots/$1.png"; }
tap() { adb shell input tap "$1" "$2"; sleep 3; }
up() { adb shell input swipe 540 1700 540 600 400; sleep 2; }
# Tap the first on-screen element showing exactly this text.
tt() {
  adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1
  b=$(adb shell cat /sdcard/u.xml | tr '>' '\n' | grep "text=\"$1\"" | head -1 | sed -E 's/.*bounds="\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\]".*/\1 \2 \3 \4/')
  read x1 y1 x2 y2 <<< "$b"
  if [ -n "${y2:-}" ]; then adb shell input tap $(( (x1+x2)/2 )) $(( (y1+y2)/2 )); sleep 3; else echo "no element: $1"; fi
}
shot 01-intro; adb shell input keyevent 4; sleep 2
shot 01-today; up; shot 02-today-b; up; shot 03-today-c
adb shell input swipe 540 700 540 1900 300; adb shell input swipe 540 700 540 1900 300; sleep 2
tap 422 2190; shot 04-people; up; shot 05-people-b
adb shell input swipe 540 700 540 1900 300; sleep 2
tap 300 900; shot 06-person; up; shot 07-person-b
adb shell input keyevent 4; sleep 2; shot 08-back-to-people
tap 300 900; up; up; up; up; shot 09-person-end
adb shell input tap 780 1970; sleep 3; shot 09b-person-detail; up; shot 09c-person-detail-b
tap 658 2190; shot 10-island; up; shot 11-island-b
adb shell input swipe 540 700 540 1900 300; sleep 2; tap 300 1500; shot 11b-place; up; shot 11c-place-b
# Scroll down until this text is on screen, then tap it.
stt() {
  for i in 1 2 3 4 5 6 7 8 9 10 11 12; do
    adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1
    b=$(adb shell cat /sdcard/u.xml | tr '>' '\n' | grep "text=\"$1\"" | head -1 | sed -E 's/.*bounds="\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\]".*/\1 \2 \3 \4/')
    read x1 y1 x2 y2 <<< "$b"
    # The dump lists rows that are scrolled off screen too; only tap one that is really showing.
    if [ -n "${y2:-}" ] && [ "$y2" -gt "$y1" ] && [ $(( (y1+y2)/2 )) -gt 260 ] && [ $(( (y1+y2)/2 )) -lt 2060 ]; then
      adb shell input tap $(( (x1+x2)/2 )) $(( (y1+y2)/2 )); sleep 3; return
    fi
    adb shell input swipe 540 1500 540 900 400; sleep 2
  done
  echo "never found: $1"
}
bk() { adb shell input keyevent 4; sleep 2; }
top() { for i in 1 2 3 4 5 6; do adb shell input swipe 540 700 540 1900 200; done; sleep 2; }
tap 658 2190; stt Lake; shot 11d-lake; up; shot 11e-lake-b; bk
fg() { adb shell am start -n com.castaway.sim/.MainActivity >/dev/null; sleep 4; }
# History first, while the app is certainly in front.
fg; tap 894 2190; shot 12-history; up; shot 12b-history-b; adb shell input swipe 540 700 540 1900 300; sleep 2
tap 540 700; shot 12c-history-day-open; tap 780 390; shot 13-history-everything
bk; fg
tap 658 2190; stt More; shot 14-more; tt "Island speed"; sleep 4; shot 14a-more-fast; tt "Island speed"; sleep 4
stt "The camp"; shot 16-ref-camp; up; shot 16b-ref-camp-b; bk
stt "Food"; shot 17-ref-food; bk
stt "Couples and families"; shot 18-ref-pairs; bk
stt "Getting off the island"; shot 19-ref-escape; up; shot 19b-ref-escape-b; bk
stt "Numbers"; shot 20-ref-numbers; bk
stt "Weather and seasons"; shot 21-ref-weather; bk
top; shot 14b-more-top
adb shell input swipe 540 700 540 1900 300; sleep 2; tt "Search people, places and events"; adb shell input tap 540 400; sleep 2; adb shell input text "fire"; sleep 4; shot 15-search; bk; bk; fg
adb logcat -d -s MainActivity:* AndroidRuntime:E SimStore:* | tail -60 > shots/log.txt
ls -la shots
