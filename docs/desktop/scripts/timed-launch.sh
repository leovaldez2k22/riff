# Timed launch of the Riff for Windows dev app (Git Bash). Used for the 12 December 2026 start-up and player work.
#
# usage: docs/desktop/scripts/timed-launch.sh <name> [jfr]
#   Launches `:desktop:run`, waits for RIFF_STARTUP_FRAMES (start-up done), waits 20 s more so the warm-ups run and get
#   into the class archive, then closes the window gracefully (CloseMainWindow, never a kill: a graceful close writes
#   desktop/build/cds/riff-app.jsa). Prints the start-up lines. The log goes to $OUT/<name>.log.
#
#   Environment: OUT (log folder, default: a temp folder), SAMPLER=1 (RIFF_STARTUP_SAMPLER), NOPIC=1.
#
# It opens a visible window: the owner's rule is to ask before every visible launch, and never to click in it.
cd "$(dirname "$0")/../../.." || exit 1
export JAVA_HOME="C:/Volume D/Riff/.toolchain/jdk-21.0.12.1+1" GRADLE_USER_HOME="C:/Volume D/Riff/.toolchain/gradle-user-home" ANDROID_HOME="C:/Volume D/Riff/.toolchain/sdk"
S="${OUT:-$(mktemp -d)}"; N=$1
JFR=""; [ "$2" = jfr ] && JFR="-PriffJfr=$S/$N.jfr"
echo "log: $S/$N.log"
echo "load before: $(powershell -NoProfile -Command "(1..3 | ForEach-Object { (Get-CimInstance Win32_Processor).LoadPercentage; Start-Sleep -Seconds 1 }) -join ' '")"
(RIFF_EXP_NO_PICTURES=${NOPIC:-0} RIFF_STARTUP_SAMPLER=${SAMPLER:-0} ./gradlew.bat -PriffDesktop=true --offline --console=plain :desktop:run -x buildDesktopNative -x buildWindowsNative -x buildWebView2Native $JFR > "$S/$N.log" 2>&1; echo exit=$? >> "$S/$N.log") &
for i in $(seq 1 195); do grep -qE "RIFF_STARTUP_FRAMES|^exit=|FAILURE:" "$S/$N.log" 2>/dev/null && break; sleep 2; done
sleep 20
grep -E "RIFF_UI_PRIORITY|RIFF_STARTUP_TRACE|RIFF_STARTUP_FRAMES|RIFF_PLAYER_GHOST|FAILURE|exit=" "$S/$N.log"
powershell -NoProfile -Command "Get-CimInstance Win32_Process -Filter \"name='java.exe'\" | Where-Object { \$_.CommandLine -match 'MainKt' -and \$_.CommandLine -notmatch 'AudioWorker' } | ForEach-Object { [void](Get-Process -Id \$_.ProcessId).CloseMainWindow() }"
for i in $(seq 1 60); do grep -qE "^exit=" "$S/$N.log" && break; sleep 2; done; tail -1 "$S/$N.log"
