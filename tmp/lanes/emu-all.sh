#!/bin/bash
# 0.45.0 emulator lanes: Riff and Riff+ on API 30 and 36, headless, one at a time.
cd "/c/Volume D/Riff"
export ANDROID_AVD_HOME="$PWD/.toolchain/avd" ANDROID_HOME="$PWD/.toolchain/sdk" ANDROID_SDK_ROOT="$PWD/.toolchain/sdk"
export JAVA_HOME="$PWD/.toolchain/jdk-21.0.12.1+1" GRADLE_USER_HOME="$PWD/.toolchain/gradle-user-home"
ADB="$ANDROID_HOME/platform-tools/adb.exe"; EMU="$ANDROID_HOME/emulator/emulator.exe"
SUM=tmp/lanes/emu-summary.txt; : > $SUM
for api in ${APIS:-30 36}; do
  "$EMU" -avd riff-glass-$api -port 5580 -no-window -no-snapshot-save -no-boot-anim -no-audio > tmp/lanes/emu-$api-emulator.log 2>&1 &
  for i in $(seq 1 120); do [ "$("$ADB" -s emulator-5580 shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break; sleep 3; done
  echo "$(date +%H:%M) API $api booted (try $i)" >> $SUM
  sleep 20
  for ed in ${EDS:-riff plus}; do
    log=tmp/lanes/emu-$ed-$api.log
    python scripts/quality/verify.py --lane emulator --allow-install --serial emulator-5580 --edition $ed > $log 2>&1
    echo "$(date +%H:%M) API $api $ed exit=$? $(grep -E 'PASS|FAIL|BLOCKED' $log | tail -3 | tr '\n' ' ')" >> $SUM
  done
  "$ADB" -s emulator-5580 emu kill; sleep 15
done
./gradlew --stop >/dev/null 2>&1
echo "$(date +%H:%M) ALL DONE" >> $SUM
