#!/bin/bash
# Installs the freshly built APK on an emulator, lets the island run, and photographs each screen.
set -u
mkdir -p shots
adb install -r Castaway.apk
adb shell pm grant com.castaway.sim android.permission.POST_NOTIFICATIONS || true
adb shell am start -n com.castaway.sim/.MainActivity
sleep 25
adb exec-out screencap -p > shots/00-first-launch.png
# Jump the clock forward so the island has months of history, then let it catch up.
adb shell am force-stop com.castaway.sim
adb root || true; sleep 5
adb shell settings put global auto_time 0
adb shell "date $(date -d '+25 days' +%m%d%H%M%Y.%S)" || true
adb shell am start -n com.castaway.sim/.MainActivity
sleep 150
shot() { adb exec-out screencap -p > "shots/$1.png"; }
tap() { adb shell input tap "$1" "$2"; sleep 3; }
up() { adb shell input swipe 540 1700 540 600 400; sleep 2; }
shot 01-intro; adb shell input keyevent 4; sleep 2
shot 01-today; up; shot 02-today-b; up; shot 03-today-c
tap 422 2190; shot 04-people; up; shot 05-people-b
adb shell input swipe 540 700 540 1900 300; sleep 2
tap 300 900; shot 06-person; up; shot 07-person-b
adb shell input keyevent 4; sleep 2; shot 08-back-to-people
tap 658 2190; shot 10-island; up; shot 11-island-b
tap 894 2190; shot 12-history; up; shot 13-history-b
adb logcat -d -s MainActivity:* AndroidRuntime:E SimStore:* | tail -60 > shots/log.txt
ls -la shots
