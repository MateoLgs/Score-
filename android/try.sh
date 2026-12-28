#!/usr/bin/env bash
# Opens the app on a simulated phone and takes pictures of what it shows.
set -x
APK=$1; PKG=com.mateolgs.lastminutewinner.tryout; OUT=$PWD/try; mkdir -p "$OUT"
export PATH="$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$PATH"
echo 'KERNEL=="kvm", GROUP="kvm", MODE="0666", OPTIONS+="static_node=kvm"' | sudo tee /etc/udev/rules.d/99-kvm4all.rules >/dev/null
sudo udevadm control --reload-rules; sudo udevadm trigger --name-match=kvm
export ANDROID_AVD_HOME="$HOME/.android/avd"; mkdir -p "$ANDROID_AVD_HOME"
IMG="system-images;android-36;google_apis;x86_64"
yes | sdkmanager --install emulator platform-tools "$IMG" >/dev/null 2>&1
echo no | avdmanager create avd -n p -k "$IMG" -d pixel_6 --force; avdmanager list avd
emulator -avd p -no-window -no-audio -no-boot-anim -no-snapshot -gpu swangle_indirect -memory 4096 -cores 3 >"$OUT/emulator.txt" 2>&1 &
sleep 15; kill -0 $! || { cat "$OUT/emulator.txt"; exit 1; }
timeout 300 adb wait-for-device || { cat "$OUT/emulator.txt"; exit 1; }
for i in $(seq 1 120); do [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break; sleep 3; done
sleep 20
adb shell settings put global window_animation_scale 0
adb shell settings put secure immersive_mode_confirmations confirmed
adb shell settings put global hide_error_dialogs 1
adb shell wm size 540x1200; adb shell wm density 210   # no graphics chip here: a small screen keeps it moving
adb shell dumpsys package com.google.android.webview | grep versionName | tee "$OUT/webview.txt"
adb install -r "$APK" || exit 1
adb logcat -c
shot(){ timeout 20 adb exec-out screencap -p >"$OUT/$1.png"; }
at(){ adb shell input swipe $((540*$1/100)) $((1200*$2/100)) $((540*$1/100)) $((1200*$2/100)) 90; }
timeout 60 adb shell am start -W -n $PKG/com.mateolgs.lastminutewinner.MainActivity
for i in $(seq 1 60); do sleep 5; shot 1-open; [ "$(stat -c %s "$OUT/1-open.png")" -gt 250000 ] && break; done; echo "opened after about $((i*5)) s"
sleep 10; shot 2-menu
adb forward tcp:9222 localabstract:webview_devtools_remote_$(adb shell pidof $PKG | tr -d '\r')
google-chrome --headless=new --remote-debugging-port=9333 --user-data-dir=/tmp/friend --window-size=400,800 --use-angle=swiftshader --enable-unsafe-swiftshader --disable-features=WebRtcHideLocalIpsWithMdns about:blank >/dev/null 2>&1 &
timeout 600 node android/try.mjs "$OUT" 2>&1 | tee "$OUT/inside.txt"
shot 6-end
for i in 1 2 3 4 5 6 7 8; do adb shell input keyevent BACK; sleep 3; done; shot 8-left
adb shell dumpsys activity activities | grep -m3 -i "ResumedActivity" | tee "$OUT/top.txt"
timeout 60 adb shell am start -W -n $PKG/com.mateolgs.lastminutewinner.MainActivity; sleep 25; shot 9-return
adb logcat -d >"$OUT/log.txt"
grep -iE "chromium|AndroidRuntime|FATAL|lastminutewinner" "$OUT/log.txt" | tail -60
! grep -q "FATAL EXCEPTION" "$OUT/log.txt"
