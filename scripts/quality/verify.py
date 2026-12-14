#!/usr/bin/env python3
"""Q16: one entry point for the quality lanes, on Windows and Linux, with no personal path in it.

    python scripts/quality/verify.py --lane pr                                    read-only, the CI lane
    python scripts/quality/verify.py --lane emulator --allow-install [--serial emulator-5580]
    python scripts/quality/verify.py --lane device --allow-install --serial <id> --tier R|L [--mode live]
    python scripts/quality/verify.py --lane benchmark --allow-install --serial <id> --tier R|L
    python scripts/quality/verify.py --lane packaging [--allow-install --previous-apk old.apk]
    python scripts/quality/verify.py --lane desktop                               read-only, the Windows app
    python scripts/quality/verify.py --lane pr --checks script-tests,static          only some steps
    python scripts/quality/verify.py --tools                                       where the tools were found

Lanes
  pr         Script tests, static checks, JVM and Compose tests, release lint, an unsigned shrunk release with
             its build identity, the release content check (merged manifest, components, permissions, leftovers),
             the 30 MiB Riff ceiling (Riff+ has no size limit) and Baseline Profile, and the solver seam in the R8 output. Installs nothing.
  emulator   The fixture suite (FIXTURE_CLASSES) on an emulator with its network turned off: a debug app and its
             test APK built together, their identities compared before anything is installed, then a strict read
             of the instrumentation output. Never a physical device.
  device     The same suite on an authorized physical test device, named by --serial. Fixture mode by default;
             --mode live only labels the run: credentials stay on the device, nothing here supplies them.
  benchmark  Macrobenchmark on a physical device of tier R or L, read by check_performance.py summary. An
             emulator is refused: its timings are not evidence.
  packaging  A source archive of the tracked files with its contents checked, the release APK's identity and
             certificate, SHA256SUMS, and, with --allow-install and --previous-apk on an emulator, an in-place
             upgrade from the previous APK (install -r, never an uninstall).
  desktop    The Windows app (desktop/, desktop-data/, built with -PriffDesktop=true): compile, unit tests read from
             their JUnit results, and :desktop:verifyProviderJvm. Opens no window and plays no audio. The tests kept
             out of it (DESKTOP_EXCLUDED_TESTS) and any a test skipped itself are listed in the summary. The pr lane
             does not include it. Source drift is reported separately as a non-blocking warning.

Each lane has a fixed list of required gates. The summary (lane-summary.json in the evidence directory) holds
every one of them: a gate that did not run is BLOCKED with the reason, and one that is missing is FAIL. Nothing
defaults to zero or to a pass. The summary names the device by tier, API level and a cleaned model name only,
never by serial.

Installing is separate and visible: without --allow-install no lane touches a device, and a lane that needs one
says BLOCKED. Two lanes never use the same device at once (a lock per device under artifacts/quality/.locks).

Tools are found in this order: ANDROID_HOME, ANDROID_SDK_ROOT, sdk.dir in local.properties, then the project's
own .toolchain/sdk; JAVA_HOME, then .toolchain/jdk-*, then PATH; GRADLE_USER_HOME, then .toolchain/gradle-user-home.
Exit status: 0 every required gate PASS, 2 any BLOCKED and none FAIL, 1 any FAIL.
"""
from __future__ import annotations

import argparse
from datetime import datetime, timezone
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import time
import zipfile
import uuid

sys.path.insert(0, str(Path(__file__).resolve().parent))
import collect_results  # noqa: E402
import check_release_content  # noqa: E402

ROOT = Path(__file__).resolve().parents[2]
PACKAGE = "com.musicglass.personal"
# Q18C1: the lanes build debug with -PriffSideBySide=true, which gives it its own package id, so they install beside
# Riff and Riff Preview. Its test APK is the debug package plus ".test"; the test classes keep the source namespace.
DEBUG_PACKAGE = f"{PACKAGE}.debug"
TEST_PACKAGE = f"{DEBUG_PACKAGE}.test"
RUNNER = f"{TEST_PACKAGE}/androidx.test.runner.AndroidJUnitRunner"
BUILD_TOOLS = "36.0.0"
# Q18-050: the benchmark lane installs these two itself and runs am instrument, rather than Gradle's connected task,
# which needs Android's test platform (42 artifacts outside the dependency-verification list). Both have their own
# package ids and the fixture feed, so neither can install over Riff or reach a provider.
BENCHMARK_APP = f"{PACKAGE}.benchmark"
MACROBENCHMARK = f"{PACKAGE}.macrobenchmark"
BENCHMARK_RUNNER = f"{MACROBENCHMARK}/androidx.test.runner.AndroidJUnitRunner"
BENCHMARK_OUTPUT = f"/sdcard/Android/media/{MACROBENCHMARK}/additional_test_output"
# Q18-023: on the owner's phone the runner can stop after a launch and wait for ever. Silence this long ends the run.
BENCHMARK_QUIET_SECONDS = 15 * 60

# The fixture suite: no account, no provider, synthetic audio and identities (docs/quality/deterministic-harness.md).
FIXTURE_CLASSES = [f"{PACKAGE}.{name}" for name in (
    "EditionJourneysDeviceTest", "AccountSwitchDeviceTest", "CrossfadeFixtureDeviceTest", "DownloadLifecycleDeviceTest", "FixturePlaybackTest",
    "LegacyUpgradeDeviceTest", "LocalDataDeviceTest", "LocalDataTransferDeviceTest", "NormalizationDeviceTest",
    "PlaybackOrderDeviceTest", "RecoveryDeviceTest", "LyricsKaraokeDeviceTest", "PlayerFixesDeviceTest",
    "LyricShareDeviceTest", "OwnerFeaturesDeviceTest", "SeekTimingDeviceTest", "HapticCuesDeviceTest", "CarBrowseDeviceTest", "SessionArtworkDeviceTest",
    "ZoomedSurfaceDeviceTest")]
# Run only where they apply, never skipped: a skip is not a pass. DownloadTimeLimitDeviceTest shortens Android 15's
# dataSync time limit with device_config, so emulators only, from API 35 (Q18-026). SignInScreensDeviceTest needs
# the network off for Google's page not to load, which only the emulator lane guarantees (Q19C3, Q18-044). StaleGlassDeviceTest needs glass that blurs, which starts with Android 12 (0.46.0, item 14).
EMULATOR_CLASSES = {f"{PACKAGE}.DownloadTimeLimitDeviceTest": 35, f"{PACKAGE}.SignInScreensDeviceTest": 31, f"{PACKAGE}.StaleGlassDeviceTest": 31}
# Device tests kept out of both lists, each with its reason (Q18-044: a new class must be placed on purpose).
OUTSIDE_THE_LANES = {
    "RingtoneDeviceTest": "Phase 0 MediaStore ringtone insert/readback/MediaPlayer check on API 33+ emulator",
    "WifiSyncDeviceTest": "standalone side-by-side Keystore, WebSocket and store loopback check with its own report",
    "KyantSurfacesDeviceTest": "owner-reviewed screenshot gallery of glass surfaces",
    "ShellLookDeviceTest": "owner-reviewed screenshot gallery of shell and Settings",
    "AutomixGaplessProbeDeviceTest": "requires an album query and analysis from prior provider playback",
    "BlendLongRunDeviceTest": "long-duration real-service trial with audio files provisioned on the phone",
    "DeckMixDeviceTest": "real AudioTrack timing of the Automix prototype",
    "AutomixWholeSongDeviceTest": "takes measurements from a generated audio file staged separately on the device",
    "TwoPlayerTimingDeviceTest": "real AudioTrack timing with a separate owner-recorded loopback",
    "AnalysisNightDeviceTest": "overnight device run with audio from a signed-in account",
    "CacheStage2And4DeviceTest": "physical-device cache measurements including metered mobile data",
    "CrossfadeDeviceTest": "two real players and decoders, about 3.5 minutes; run beside the lane by hand (Q08 to Q10)",
    "SongFadeDeviceTest": "run with CrossfadeDeviceTest beside the lane by hand (Q08 to Q10)",
    "CrossfadeServiceDeviceTest": "drives the real playback service, effects and media controller; run by hand on the phone",
    "ToyboxDeviceTest": "draws Toybox's 3D scenes on the device's graphics chip; run by hand",
    "FrostedPopupDeviceTest": "a pixel test of the platform's window blur, which differs by device; run by hand",
    "PodcastMetadataDeviceTest": "the player's lazy stream resolution with the real service; run by hand",
    "PlaylistSortDeviceTest": "live: needs a signed-in account and changes a playlist preference (case map CAT04)",
    "ProviderCanaryDeviceTest": "live: sends real provider requests, only when asked for (Q10A)",
}


# Q18-071: a device test that waits on something that never comes fails after this long instead of holding the lane.
TEST_TIMEOUT_MS = 300_000


def instrument_command(classes):
    """The am instrument call for the fixture classes, with a time limit on every test (AndroidJUnitRunner timeout_msec)."""
    return ["shell", "am", "instrument", "-w", "-r", "-e", "timeout_msec", str(TEST_TIMEOUT_MS), "-e", "class", ",".join(classes), RUNNER]


def fixture_classes(lane, api):
    """The fixture suite for this lane and API level."""
    return FIXTURE_CLASSES + [name for name, since in EMULATOR_CLASSES.items() if lane == "emulator" and (api or 0) >= since]

LANES = {
    "pr": ["script-tests", "static", "build", "artifactIdentity", "jvm", "lint", "release-content", "apk", "solver-seam"],
    "emulator": ["device", "pairing", "install", "instrumentation"],
    "device": ["device", "pairing", "install", "instrumentation"],
    "benchmark": ["device", "benchmark"],
    "packaging": ["source-archive", "release-identity", "checksums", "edition-switch", "upgrade"],
    "desktop": ["compile", "unit", "provider-jvm"],
}

# The Windows app (desktop/, desktop-data/), included in the build only with -PriffDesktop=true.
DESKTOP_PROJECTS = (":desktop", ":desktop-data")
# Tests the desktop lane does not run, each with its reason. They are kept out of `test` in the build files; the
# lane lists them in its summary so nothing is skipped silently. test_desktop_lane.py checks this table against the
# build files, so a new exclusion must be placed here on purpose.
DESKTOP_EXCLUDED_TESTS = {
    ":desktop": {
        "NativeAudioIntegrationTest": "needs the native audio library and the test corpus; run by :desktop:nativeBackgroundTest",
        "DownloadIntegrationTest": "needs the native audio library and the test corpus; run by :desktop:nativeBackgroundTest",
        "NativeAudioIntegrationTest.actualDualDeckPipelineReachesWindowsLoopback":
            "plays through the Windows audio device and records it; left out of nativeBackgroundTest too, run by hand",
        "CodecAcceptanceTest": "needs the codec corpus; run by :desktop:nativeCodecTest",
        "M4aCodecTest": "decode-only AAC remux/conversion exports need the codec corpus; run by :desktop:nativeCodecTest",
        "AutomixRecordedIntegrationTest": "needs the recorded Automix corpus; run by :desktop:automixRecordedTest",
        "PreparedNextTimingTest": "100 ms prepared-Next wall-clock budget; run alone by :desktop:preparedNextTimingTest (functional audio checks remain in test)",
        "LyricsSearchTimingTest": "10k-song warm query timing; run alone by :desktop:lyricsSearchTimingTest",
        "LargeLibraryBenchmarkTest": "a wall-clock 50k-row query limit, unstable in a loaded lane; run alone by :desktop:largeLibraryTimingTest",
    },
    ":desktop-data": {
        "EncoreLoadAcceptanceTest": "a timed 100k-play load acceptance; run by :desktop-data:encoreLoadAcceptance",
        "LibraryTableLoadAcceptanceTest": "a timed production-store 100k-row paging acceptance; run alone by :desktop-data:libraryTableLoadAcceptance",
        "LibraryIntegrationTest.fullText100kBenchmarkHasSeparateColdAndWarmObservations":
            "a 10 ms warm full-text p95, unstable in a loaded lane; run alone by :desktop-data:fullTextTimingTest",
    },
}
INSTALLING = {"emulator", "device", "benchmark", "packaging"}

# Never inside a source archive: build output, local tools and settings, keys, credentials, evidence.
FORBIDDEN_IN_SOURCE = re.compile(
    r"(^|/)(build|\.gradle|\.toolchain|artifacts|\.idea|\.kotlin)/|(^|/)local\.properties$|"
    r"\.(jks|keystore|p12|pfx|pem|key)$|(^|/)\.env(\.|$)|release-signing\.properties$|(^|/)cookies?(\.|$)|"
    r"^references/", re.I)
# D3 (owner, 19 October 2026): the design reference pictures are tracked but are not Riff's work, so they stay out
# of the source archive.
LEFT_OUT_OF_SOURCE = ("references/",)
SOURCE_REQUIRED = ["app/build.gradle.kts", "settings.gradle.kts", "gradlew", "gradle/wrapper/gradle-wrapper.properties",
                   "gradle/verification-metadata.xml", "app/src/main/AndroidManifest.xml", "LICENSE", "README.md"]


class Blocked(Exception):
    """A gate that could not run here; the message says what it needs."""


class Failed(Exception):
    pass


# ------------------------------------------------------------------ tools

def read_properties(path):
    values = {}
    try:
        for line in Path(path).read_text(encoding="utf-8").splitlines():
            line = line.strip()
            if line and not line.startswith(("#", "!")) and "=" in line:
                key, value = line.split("=", 1)
                values[key.strip()] = value.strip().replace("\\:", ":").replace("\\\\", "\\")
    except OSError:
        pass
    return values


def find_sdk(root=ROOT, env=os.environ):
    for candidate in (env.get("ANDROID_HOME"), env.get("ANDROID_SDK_ROOT"),
                      read_properties(root / "local.properties").get("sdk.dir"), str(root / ".toolchain/sdk")):
        if candidate and Path(candidate).is_dir():
            return Path(candidate)
    return None


def find_java(root=ROOT, env=os.environ):
    if env.get("JAVA_HOME") and Path(env["JAVA_HOME"]).is_dir():
        return Path(env["JAVA_HOME"])
    local = sorted((root / ".toolchain").glob("jdk-*")) if (root / ".toolchain").is_dir() else []
    return local[-1] if local else None


def executable(path, windows=os.name == "nt"):
    path = Path(path)
    for suffix in ((".exe", ".bat", "") if windows else ("",)):
        candidate = path.with_name(path.name + suffix)
        if candidate.is_file():
            return candidate
    return None


def main_checkout(root):
    """The main checkout when root is a git worktree, else None. Local tools (.toolchain) live only there."""
    try:
        common = subprocess.run(["git", "rev-parse", "--path-format=absolute", "--git-common-dir"], cwd=root,
                                capture_output=True, text=True, timeout=30, check=False).stdout.strip()
    except (OSError, subprocess.SubprocessError):
        return None
    main = Path(common).parent if common else None
    return main if main and main.resolve() != Path(root).resolve() else None


def tool_environment(root=ROOT, env=None):
    env = dict(os.environ if env is None else env)
    if not (root / ".toolchain").is_dir():
        root = main_checkout(root) or root
    sdk, java = find_sdk(root, env), find_java(root, env)
    if sdk:
        env["ANDROID_HOME"] = env["ANDROID_SDK_ROOT"] = str(sdk)
    if java:
        env["JAVA_HOME"] = str(java)
    if not env.get("GRADLE_USER_HOME") and (root / ".toolchain/gradle-user-home").is_dir():
        env["GRADLE_USER_HOME"] = str(root / ".toolchain/gradle-user-home")
    return env


def watched(command, log, quiet_seconds, total_seconds, cwd=None, env=None):
    """Runs command, writing its output to log; stops it after quiet_seconds without a line. (exit code, stalled)."""
    import queue
    import threading
    lines = queue.Queue()
    process = subprocess.Popen([str(c) for c in command], cwd=cwd, env=env, stdout=subprocess.PIPE,
                               stderr=subprocess.STDOUT, text=True, errors="replace")
    threading.Thread(target=lambda: [lines.put(line) for line in process.stdout] + [lines.put(None)], daemon=True).start()
    start = last = time.monotonic()
    with Path(log).open("w", encoding="utf-8", errors="replace") as out:
        while True:
            try:
                line = lines.get(timeout=5)
            except queue.Empty:
                line = ""
            if line is None:
                return process.wait(), False
            if line:
                out.write(line); out.flush(); last = time.monotonic()
            now = time.monotonic()
            if now - last > quiet_seconds or now - start > total_seconds:
                process.kill(); process.wait()
                return None, True


def gradle(root=ROOT):
    return root / ("gradlew.bat" if os.name == "nt" else "gradlew")


# ------------------------------------------------------------------ devices

def parse_devices(text):
    """(serial, state) for each device line of `adb devices`; daemon start-up lines before the list are skipped."""
    lines = text.splitlines()
    start = next((i + 1 for i, line in enumerate(lines) if line.startswith("List of devices")), len(lines))
    return [tuple(line.split()[:2]) for line in lines[start:] if len(line.split()) >= 2]


def is_emulator(serial):
    return serial.startswith("emulator-")


def choose_device(devices, serial=None, want_emulator=None):
    """The one device a lane may use. With no serial, exactly one ready device of the wanted kind."""
    ready = [s for s, state in devices if state == "device" and (want_emulator is None or is_emulator(s) == want_emulator)]
    if serial:
        state = dict(devices).get(serial)
        if state is None:
            raise Blocked("the named device is not connected")
        if state != "device":
            raise Blocked(f"the named device is {state}: unlock it and approve USB debugging")
        if want_emulator is not None and is_emulator(serial) != want_emulator:
            raise Failed("this lane runs on an emulator only" if want_emulator else "this lane runs on a physical device only")
        return serial
    if want_emulator is False:
        raise Blocked("name the physical test device with --serial; a phone is never chosen automatically")
    if len(ready) == 1:
        return ready[0]
    raise Blocked("no ready emulator" if not ready else "several ready devices: name one with --serial")


def clean_model(text):
    return re.sub(r"[^A-Za-z0-9 _.-]", "", text or "").strip()[:40] or None


class DeviceLock:
    """One lane per device at a time. The lock file holds no serial, only its hash, and is removed at the end."""
    def __init__(self, root, serial, max_age_s=6 * 3600):
        self.path = root / "artifacts/quality/.locks" / (hashlib.sha256(serial.encode()).hexdigest()[:16] + ".lock")
        self.max_age_s = max_age_s

    def __enter__(self):
        self.path.parent.mkdir(parents=True, exist_ok=True)
        if self.path.exists() and time.time() - self.path.stat().st_mtime > self.max_age_s:
            self.path.unlink()  # left by a run that died; older than any lane takes
        try:
            fd = os.open(self.path, os.O_CREAT | os.O_EXCL | os.O_WRONLY)
        except FileExistsError:
            raise Blocked("another lane is using this device") from None
        os.write(fd, f"{os.getpid()} {datetime.now(timezone.utc).isoformat()}\n".encode())
        os.close(fd)
        return self

    def __exit__(self, *exc):
        try:
            self.path.unlink()
        except OSError:
            pass


# ------------------------------------------------------------------ summary

def summarize(lane, gates, device=None):
    """The lane's verdict from its required gates. A gate not recorded is a FAIL, never a quiet pass."""
    required = LANES[lane]
    result = {name: gates.get(name) or dict(status="FAIL", reason="required gate missing from the results")
              for name in required}
    statuses = [g["status"] for g in result.values()]
    status = "FAIL" if "FAIL" in statuses or any(s not in ("PASS", "BLOCKED") for s in statuses) else \
        "BLOCKED" if "BLOCKED" in statuses else "PASS_LOCAL"
    extra = {k: v for k, v in gates.items() if k not in result}
    return dict(schemaVersion=1, lane=lane, status=status, required=required, gates=result, other=extra,
                device=device or dict(tier=None, api=None, model=None))


SERIAL_LIKE = re.compile(r"\b(?=[A-Za-z0-9]*[0-9])(?=[A-Za-z0-9]*[A-Za-z])[A-Za-z0-9]{10,20}\b")


def sanitize_summary(summary, serial=None):
    """The summary as written: the serial removed from every reason, whatever wrote it."""
    text = json.dumps(summary)
    if serial:
        text = text.replace(serial, "<device>")
    return json.loads(text)


# ------------------------------------------------------------------ runner

class Lane:
    def __init__(self, args, root=ROOT):
        self.args, self.root = args, root
        self.edition = getattr(args, "edition", "riff")
        self.edition_title = self.edition.capitalize()
        self.env = tool_environment(root)
        self.sdk = find_sdk(root, self.env)
        self.python = sys.executable or "python3"
        self.gates = {}
        self.evidence = Path(args.evidence_dir) if args.evidence_dir else \
            root / "artifacts/quality/lanes" / (args.lane + "-" + datetime.now(timezone.utc).strftime("%Y%m%dT%H%M%SZ"))
        self.evidence.mkdir(parents=True, exist_ok=True)
        self.serial = None
        self.device = None
        self.selected = set(args.checks.split(",")) if args.checks else None

    def wanted(self, name):
        return self.selected is None or name in self.selected

    def gate(self, name, action):
        if not self.wanted(name):
            self.gates[name] = dict(status="BLOCKED", reason="not selected with --checks")
            return None
        print(f"== {name}", flush=True)
        try:
            value = action()
            self.gates[name] = dict(status="PASS", **({"detail": value} if isinstance(value, (str, dict)) else {}))
            return value
        except Blocked as error:
            self.gates[name] = dict(status="BLOCKED", reason=str(error))
        except (Failed, collect_results.EvidenceError, check_release_content.ContentError, OSError, subprocess.SubprocessError, ValueError) as error:
            self.gates[name] = dict(status="FAIL", reason=str(error) or type(error).__name__)
        print(f"   {self.gates[name]['status']}: {self.gates[name].get('reason', '')}", flush=True)
        return None

    def run(self, command, log, timeout=7200, check=True):
        with (self.evidence / log).open("w", encoding="utf-8", errors="replace") as out:
            process = subprocess.run([str(c) for c in command], cwd=self.root, env=self.env, stdout=out,
                                     stderr=subprocess.STDOUT, timeout=timeout, check=False)
        if check and process.returncode:
            raise Failed(f"{Path(str(command[0])).name} exited {process.returncode} (see {log})")
        return process.returncode

    def sdk_tool(self, *parts):
        if not self.sdk:
            raise Blocked("no Android SDK: set ANDROID_HOME or sdk.dir in local.properties")
        found = executable(self.sdk.joinpath(*parts))
        if not found:
            raise Blocked(f"missing from the SDK: {'/'.join(parts)}")
        return found

    def adb(self, *args, timeout=600):
        command = [self.sdk_tool("platform-tools", "adb")] + (["-s", self.serial] if self.serial else []) + list(args)
        return subprocess.run([str(c) for c in command], capture_output=True, text=True, timeout=timeout,
                              env=self.env, check=False, errors="replace")

    def write_summary(self):
        summary = sanitize_summary(summarize(self.args.lane, self.gates, self.device), self.serial)
        (self.evidence / "lane-summary.json").write_text(json.dumps(summary, indent=2) + "\n", encoding="utf-8")
        lines = [f"# {summary['lane']} lane: {summary['status']}", ""] + [
            f"- {name}: {gate['status']}" + (f" ({gate['reason']})" if gate.get("reason") else "")
            for name, gate in summary["gates"].items()]
        for name, item in summary["other"].items():
            if isinstance(item, dict) and "tests" in item:
                lines += ["", f"## {name}: {item.get('note', '')}".rstrip(": ")] + [
                    f"- {test}: {reason}" for test, reason in item["tests"].items()]
            elif isinstance(item, dict) and "status" in item:
                lines += ["", f"- {name}: {item['status']} ({item.get('reason', '')})"]
        (self.evidence / "lane-summary.md").write_text("\n".join(lines) + "\n", encoding="utf-8")
        print("\n".join(lines), flush=True)
        return summary

    # -------------------------------------------------------------- pr

    def pr(self):
        self.gate("script-tests", lambda: self.run(
            [self.python, "-m", "unittest", "discover", "-s", "scripts/quality", "-p", "test_*.py"], "script-tests.log"))
        self.gate("static", lambda: self.run([self.python, "scripts/quality/static_checks.py"], "static-checks.log"))
        results = {name: {} for name in ("build", "artifactIdentity", "jvm", "lint", "release-content", "apk", "solver-seam")}
        for edition in ("riff", "plus"):
            manifest = None
            if any(self.wanted(n) for n in ("build", "artifactIdentity", "jvm", "lint")):
                command = [self.python, "scripts/quality/collect_results.py", "--variant", "release", "--edition", edition,
                           "--run-id", "lane-" + edition + "-" + self.evidence.name[-34:].replace(".", "-")]
                if self.args.offline:
                    command.append("--offline")
                self.run(command, f"collect-{edition}-release.log", check=False)
                output = (self.evidence / f"collect-{edition}-release.log").read_text(encoding="utf-8", errors="replace")
                paths = [line.strip() for line in output.splitlines() if line.strip().endswith("manifest.json")]
                if paths and Path(paths[-1]).is_file():
                    manifest = json.loads(Path(paths[-1]).read_text(encoding="utf-8"))
                    (self.evidence / f"{edition}-release-manifest.json").write_text(json.dumps(manifest, indent=2) + "\n", encoding="utf-8")
            for name in ("build", "artifactIdentity", "jvm", "lint"):
                results[name][edition] = (manifest or {}).get("gates", {}).get(name) or dict(
                    status="FAIL" if self.wanted(name) else "BLOCKED", reason="no edition manifest or gate")
            for name, command in (
                ("release-content", lambda: [self.python, "scripts/quality/check_release_content.py", "--apk", self.release_apk(edition), "--edition", edition,
                                            "--aapt2", self.sdk_tool("build-tools", BUILD_TOOLS, "aapt2")]),
                ("apk", lambda: [self.python, "scripts/quality/check_performance.py", "apk", "--apk", self.release_apk(edition), "--edition", edition]),
                ("solver-seam", lambda: [self.python, "scripts/quality/check_solver_seam.py", "--mapping",
                                        self.root / f"app/build/outputs/mapping/{edition}Release/mapping.txt"])):
                self.gate(name, lambda command=command, name=name: self.run(command(), f"{edition}-{name}.log"))
                results[name][edition] = self.gates[name]
        for name, editions in results.items():
            statuses = [gate["status"] for gate in editions.values()]
            status = "FAIL" if "FAIL" in statuses else "BLOCKED" if "BLOCKED" in statuses else "PASS"
            self.gates[name] = dict(status=status, editions=editions)

    # -------------------------------------------------------------- desktop

    def desktop_gradle(self, *tasks):
        command = [gradle(self.root), *tasks, "-PriffDesktop=true", "--console=plain"]
        return command + (["--offline"] if self.args.offline else [])

    def desktop(self):
        """The Windows app: compile, unit tests, and the provider graph check. Opens no window, plays no audio."""
        self.gates["excluded-tests"] = dict(
            note="not run by this lane, each run by its own task", tests={
                f"{project}:{name}": reason for project, names in DESKTOP_EXCLUDED_TESTS.items()
                for name, reason in names.items()})
        self.desktop_drift()
        def step(log, done, *tasks):
            self.run(self.desktop_gradle(*tasks), log)
            return done
        self.gate("compile", lambda: step("desktop-compile.log", "main and test sources compile",
                                          *[f"{p}:{t}" for p in DESKTOP_PROJECTS for t in ("compileKotlin", "compileTestKotlin")]))
        self.gate("unit", self.desktop_unit)
        self.gate("provider-jvm", lambda: step("desktop-provider-jvm.log", "no Android AAR; the desktop provider is present",
                                               ":desktop:verifyProviderJvm"))

    def desktop_drift(self):
        """Advisory only, including invalid maps or unavailable Git; never a required gate."""
        try:
            code = self.run([self.python, "scripts/desktop/drift-report.py", "--strict", "--json",
                             self.evidence / "drift-report.json"], "desktop-drift.log", timeout=300, check=False)
            status = "PASS" if code == 0 else "WARNING"
            reason = ("no source drift" if code == 0 else "Android originals changed" if code == 1 else
                      f"report could not complete (exit {code})") + "; see desktop-drift.log"
        except (OSError, subprocess.SubprocessError, Failed) as error:
            status, reason = "WARNING", f"report could not complete: {error}"
        self.gates["source-drift"] = dict(status=status, reason=reason)
        print(f"== source-drift (advisory): {status}: {reason}", flush=True)

    def desktop_unit(self):
        results = [self.root / p.strip(":") / "build/test-results/test" for p in DESKTOP_PROJECTS]
        for folder in results:  # old results would hide a test that no longer runs
            for old in folder.glob("TEST-*.xml") if folder.is_dir() else ():
                old.unlink()
        code = self.run(self.desktop_gradle(*[f"{p}:test" for p in DESKTOP_PROJECTS], "--continue"),
                        "desktop-unit.log", check=False)
        counts = junit_results(results)
        (self.evidence / "desktop-unit.json").write_text(json.dumps(counts, indent=2) + "\n", encoding="utf-8")
        if counts["failed"]:
            names = counts["failures"]
            raise Failed(f"{len(names)} of {counts['tests']} tests failed: " + ", ".join(names[:10]) +
                         (", ..." if len(names) > 10 else "") + " (see desktop-unit.log)")
        if code:
            raise Failed(f"Gradle exited {code} with no failed test recorded (see desktop-unit.log)")
        if not counts["tests"]:
            raise Failed("no test results were written")
        if counts["skipped"]:
            self.gates["skipped-tests"] = dict(note="skipped by the tests themselves",
                                               tests={name: "skipped" for name in counts["skippedNames"]})
        return dict(tests=counts["tests"], skipped=counts["skipped"], suites=counts["suites"])

    def release_apk(self, edition=None):
        edition = edition or getattr(self.args, "edition", "riff")
        apks = sorted((self.root / f"app/build/outputs/apk/{edition}/release").glob("*.apk"))
        if len(apks) != 1:
            raise Failed(f"exactly one {edition} release APK is expected, found {len(apks)}")
        return apks[0]

    # -------------------------------------------------------------- devices

    def attach(self, want_emulator):
        if not self.args.allow_install:
            raise Blocked("installs on a device: run again with --allow-install")
        listing = self.adb("devices")
        if listing.returncode:
            raise Blocked("adb could not list devices")
        self.serial = choose_device(parse_devices(listing.stdout), self.args.serial, want_emulator)
        boot = self.adb("shell", "getprop", "sys.boot_completed").stdout.strip()
        if boot != "1":
            raise Blocked("the device has not finished starting")
        api = self.adb("shell", "getprop", "ro.build.version.sdk").stdout.strip()
        model = clean_model(self.adb("shell", "getprop", "ro.product.model").stdout)
        tier = "emulator" if want_emulator else (self.args.tier or "unclassified")
        self.device = dict(tier=tier, api=int(api) if api.isdigit() else None, model=model)
        return dict(self.device)

    def build_pair(self):
        command = [gradle(self.root), f":app:assemble{self.edition_title}Debug", f":app:assemble{self.edition_title}DebugAndroidTest", "-PriffSideBySide=true",
                   "--console=plain"]
        if self.args.offline:
            command.append("--offline")
        self.run(command, "build-pair.log")
        app = sorted((self.root / f"app/build/outputs/apk/{self.edition}/debug").glob("*.apk"))
        test = sorted((self.root / f"app/build/outputs/apk/androidTest/{self.edition}/debug").glob("*.apk"))
        if len(app) != 1 or len(test) != 1:
            raise Failed("exactly one debug app APK and one test APK are required")
        return app[0], test[0]

    def pairing(self):
        """Builds the app and its test APK, and before anything is installed checks they come from one build."""
        app, test = self.build_pair()
        self.app, self.test = app, test
        a, t = collect_results.apk_identity(app), collect_results.apk_identity(test)
        if a != t:
            raise Failed("the app and test APKs were not built together")
        packages = self.package_names(app, test)
        if packages != (DEBUG_PACKAGE, TEST_PACKAGE):
            raise Failed(f"the APKs are {packages[0]} and {packages[1]}, not {DEBUG_PACKAGE} and {TEST_PACKAGE}: "
                         "nothing is installed over another app")
        hashes = dict(app=collect_results.sha256(app), test=collect_results.sha256(test))
        (self.evidence / "apks.sha256").write_text(f"{hashes['app']}  app.apk\n{hashes['test']}  test.apk\n", encoding="utf-8")
        return dict(revision=a["revision"], sourceState=a["sourceState"], sourceDigest=a["sourceDigest"], **hashes)

    def package_names(self, app, test):
        aapt2 = self.sdk_tool("build-tools", BUILD_TOOLS, "aapt2")
        names = []
        for apk in (app, test):
            result = subprocess.run([str(aapt2), "dump", "packagename", str(apk)], text=True, capture_output=True, timeout=120)
            if result.returncode or not result.stdout.strip():
                raise Failed("could not read the package name of " + apk.name)
            names.append(result.stdout.strip())
        return tuple(names)

    def network_quiet(self, settle_s=5, limit_s=300, sleep=time.sleep, clock=time.monotonic):
        """Q18-025: on a fresh API 36 image mobile data comes up minutes after boot and a "svc data disable" made
        before telephony is ready does not stick. The switches are set again until both read 0 and no default
        network is up for settle_s seconds in a row."""
        deadline, quiet_since = clock() + limit_s, None
        while clock() < deadline:
            self.adb("shell", "svc wifi disable; svc data disable")
            switches = self.adb("shell", "settings get global mobile_data; settings get global wifi_on").stdout.split()
            default = self.adb("shell", "dumpsys connectivity | grep -m 1 'Active default network'").stdout.strip()
            if switches == ["0", "0"] and default.endswith(": none"):
                quiet_since = clock() if quiet_since is None else quiet_since
                if clock() - quiet_since >= settle_s:
                    return "network off (mobile data and Wi-Fi 0, no default network)"
            else:
                quiet_since = None
            sleep(1)
        raise Failed("the emulator's network did not stay off (mobile data, Wi-Fi or a default network came back)")

    def install(self, app, test, network_off):
        if network_off:
            self.network_quiet()
        for apk in (app, test):
            result = self.adb("install", "-r", "-t", str(apk))
            (self.evidence / "install.log").open("a", encoding="utf-8").write(result.stdout + result.stderr)
            if result.returncode or "Success" not in result.stdout:
                raise Failed("install failed; never uninstall to get past a certificate mismatch (see install.log)")
        if network_off:
            ping = self.adb("shell", "ping -c 1 -W 2 8.8.8.8 >/dev/null 2>&1; echo $?").stdout.strip()
            if ping == "0":
                raise Failed("the emulator still reaches the network")
            return self.network_quiet() + ", ping exit " + ping

    def instrument(self):
        app, test = self.app, self.test
        log = self.evidence / "instrumentation.txt"
        start = datetime.now(timezone.utc).isoformat()
        result = self.adb(*instrument_command(fixture_classes(self.args.lane, self.device["api"])), timeout=7200)
        log.write_text(result.stdout + result.stderr, encoding="utf-8")
        end = datetime.now(timezone.utc).isoformat()
        command = [self.python, "scripts/quality/collect_results.py", "--collect-only", "--variant", "debug", "--edition", self.edition,
                   "--apk", app, "--test-apk", test, "--start-utc", start, "--end-utc", end, "--exit-code", str(result.returncode),
                   "--instrumentation", log, "--device-tier", self.device["tier"], "--device-api", str(self.device["api"] or 0),
                   "--device-model", self.device["model"] or "unknown", "--mode", self.args.mode,
                   "--run-id", "lane-instr-" + self.evidence.name[-34:].replace(".", "-"),
                   "--junit-dir", self.root / f"app/build/test-results/test{self.edition_title}DebugUnitTest",
                   "--lint-report", self.root / f"app/build/reports/lint-results-{self.edition}Debug.xml", "--checks-skipped"]
        self.run(command, "collect-instrumentation.log", check=False)
        # The collector binds the run to the exact APK pair and the source; its gates decide, not this script.
        text = (self.evidence / "collect-instrumentation.log").read_text(encoding="utf-8", errors="replace")
        paths = [line.strip() for line in text.splitlines() if line.strip().endswith("manifest.json")]
        if not paths or not Path(paths[-1]).is_file():
            raise Failed("the collector wrote no manifest (see collect-instrumentation.log)")
        manifest = json.loads(Path(paths[-1]).read_text(encoding="utf-8"))
        (self.evidence / "instrumentation-manifest.json").write_text(json.dumps(manifest, indent=2) + "\n", encoding="utf-8")
        for name in ("artifactIdentity", "instrumentation"):
            gate = manifest["gates"].get(name, dict(status="FAIL", reason="missing"))
            if gate["status"] != "PASS":
                raise Failed(f"{name}: {gate.get('reason', gate['status'])}")
        return dict(tests=manifest["instrumentation"]["tests"])

    def device_lane(self, emulator):
        if not self.gate("device", lambda: self.attach(emulator)):
            for name in ("pairing", "install", "instrumentation"):
                self.gates[name] = dict(status="BLOCKED", reason="no device")
            return
        with DeviceLock(self.root, self.serial):
            if self.gate("pairing", self.pairing) and \
                    self.gate("install", lambda: self.install(self.app, self.test, network_off=emulator) or "installed"):
                # Checked again just before the suite: the cellular network can come up during the install.
                self.gate("instrumentation", lambda: (self.network_quiet() if emulator else None, self.instrument())[1])
        for name in ("install", "instrumentation"):
            self.gates.setdefault(name, dict(status="BLOCKED", reason="an earlier gate did not pass"))

    def benchmark(self):
        def attach():
            if self.args.tier not in ("R", "L"):
                raise Blocked("benchmarks need --tier R or L and a physical device of that tier")
            return self.attach(False)
        if not self.gate("device", attach):
            self.gates["benchmark"] = dict(status="BLOCKED", reason="no physical R or L device")
            return
        def measure():
            command = [gradle(self.root), f":app:assemble{self.edition_title}BenchmarkRelease", ":benchmark:assembleBenchmarkRelease",
                       f"-PriffBenchmarkEdition={self.edition}",
                       "--console=plain"] + (["--offline"] if self.args.offline else [])
            self.run(command, "benchmark-build.log", timeout=3600)
            app = sorted((self.root / f"app/build/outputs/apk/{self.edition}/benchmarkRelease").glob("*.apk"))
            test = sorted((self.root / "benchmark/build/outputs/apk/benchmarkRelease").glob("*.apk"))
            if len(app) != 1 or len(test) != 1:
                raise Failed("exactly one Riff Benchmark APK and one macrobenchmark APK are required")
            for apk in (app[0], test[0]):
                result = self.adb("install", "-r", "-t", str(apk))
                (self.evidence / "install.log").open("a", encoding="utf-8").write(result.stdout + result.stderr)
                if result.returncode or "Success" not in result.stdout:
                    raise Failed("install failed; never uninstall to get past a certificate mismatch (see install.log)")
            self.adb("shell", "rm", "-rf", BENCHMARK_OUTPUT)
            adb = [self.sdk_tool("platform-tools", "adb"), "-s", self.serial]
            code, stalled = watched(adb + ["shell", "am", "instrument", "-w", "-r", "-e", "additionalTestOutputDir",
                                           BENCHMARK_OUTPUT, BENCHMARK_RUNNER], self.evidence / "benchmark.log",
                                    BENCHMARK_QUIET_SECONDS, 4 * 3600, cwd=self.root, env=self.env)
            if stalled:
                self.adb("shell", "am", "force-stop", MACROBENCHMARK); self.adb("shell", "am", "force-stop", BENCHMARK_APP)
                raise Blocked(f"the runner went quiet for {BENCHMARK_QUIET_SECONDS // 60} minutes (Q18-023; see benchmark.log)")
            results_dir = self.evidence / "benchmark-results"
            results_dir.mkdir(exist_ok=True)
            self.adb("pull", BENCHMARK_OUTPUT + "/.", str(results_dir), timeout=1800)
            self.adb("shell", "rm", "-rf", BENCHMARK_OUTPUT)
            log = (self.evidence / "benchmark.log").read_text(encoding="utf-8", errors="replace")
            if code or "FAILURES!!!" in log or "INSTRUMENTATION_FAILED" in log:
                raise Failed("the benchmark run failed (see benchmark.log)")
            results = sorted(results_dir.glob("**/*benchmarkData.json"))
            if not results:
                raise Failed("the benchmark wrote no results")
            status = self.run([self.python, "scripts/quality/check_performance.py", "summary", "--tier", self.args.tier, *results],
                              "benchmark-summary.log", check=False)
            if status == 3:
                raise Blocked("results are not evidence (see benchmark-summary.log)")
            if status:
                raise Failed("a budget was missed (see benchmark-summary.log)")
        with DeviceLock(self.root, self.serial):
            self.gate("benchmark", measure)

    # -------------------------------------------------------------- packaging

    def tracked_files(self):
        result = subprocess.run(["git", "-C", str(self.root), "ls-files", "-z"], capture_output=True, check=False)
        if result.returncode:
            raise Blocked("git is needed to know which files are source")
        return sorted(p for p in result.stdout.decode("utf-8").split("\0") if p)

    def source_archive(self):
        identity = collect_results.source_identity(self.root)
        files = [p for p in self.tracked_files() if (self.root / p).is_file() and not p.startswith(LEFT_OUT_OF_SOURCE)]
        archive = self.evidence / "source.zip"
        with zipfile.ZipFile(archive, "w", zipfile.ZIP_DEFLATED) as out:
            for name in files:
                info = zipfile.ZipInfo(name, date_time=(2020, 1, 1, 0, 0, 0))
                info.compress_type = zipfile.ZIP_DEFLATED
                out.writestr(info, (self.root / name).read_bytes())
        problems = check_source_archive(archive, self.root)
        if problems:
            raise Failed("; ".join(problems[:5]))
        note = "" if identity["sourceState"] == "clean" else " (working tree not clean: not an exact candidate)"
        return f"{len(files)} files, state {identity['sourceState']}{note}"

    def release_identity(self):
        apks = sorted((self.root / f"app/build/outputs/apk/{self.edition}/release").glob("*.apk"))
        if len(apks) != 1:
            raise Blocked("build the release first (the pr lane does)")
        identity = collect_results.apk_identity(apks[0])
        problems = release_source_problems(identity, collect_results.source_identity(self.root), self.edition)
        if problems:
            raise Failed("; ".join(problems))
        try:
            certificate = collect_results.certificate(apks[0], executable(self.sdk / "build-tools" / BUILD_TOOLS / "apksigner") if self.sdk else None)
        except collect_results.EvidenceError as error:
            raise Failed(str(error)) from error
        (self.evidence / "release-identity.json").write_text(json.dumps(dict(identity, certificateSha256=certificate), indent=2) + "\n", encoding="utf-8")
        if certificate is None:
            raise Blocked("the release APK is unsigned: the certificate needs a signed candidate (docs/release-signing.md)")
        signing = (self.root / "docs/release-signing.md").read_text(encoding="utf-8")
        pinned = re.search(r"Certificate SHA-256:\s*([0-9a-f]{64})", signing)
        if not pinned or certificate != pinned[1]:
            raise Failed("release APK does not carry the pinned release certificate")
        self.run([self.python, "scripts/quality/check_release_content.py", "--apk", apks[0], "--edition", self.edition,
                  "--aapt2", self.sdk_tool("build-tools", BUILD_TOOLS, "aapt2"),
                  "--apksigner", self.sdk_tool("build-tools", BUILD_TOOLS, "apksigner")], "signed-release-content.log")
        return dict(versionName=identity["versionName"], versionCode=identity["versionCode"],
                    sourceDigest=identity["sourceDigest"], certificate=certificate)

    def checksums(self):
        names = [p for p in ("source.zip",) if (self.evidence / p).is_file()]
        apks = [self.release_apk(edition) for edition in ("riff", "plus")]
        lines = [f"{collect_results.sha256(self.evidence / n)}  {n}" for n in names] + \
                [f"{collect_results.sha256(a)}  {a.name}" for a in apks]
        if not lines:
            raise Failed("nothing to list")
        (self.evidence / "SHA256SUMS").write_text("\n".join(lines) + "\n", encoding="utf-8")
        return f"{len(lines)} files"

    def packaging_preflight(self):
        probe = getattr(self.args, "probe_apk", None)
        if probe is None or not Path(probe).is_file():
            raise Blocked("build the signed test sidecar and provide --probe-apk (scripts/quality/build-packaging-probe.ps1)")
        if not isinstance(self.device.get("api"), int):
            raise Blocked("the emulator API could not be read")
        expected = collect_results.source_identity(self.root)
        signing = (self.root / "docs/release-signing.md").read_text(encoding="utf-8")
        pinned = re.search(r"Certificate SHA-256:\s*([0-9a-f]{64})", signing)
        if not pinned:
            raise Failed("release certificate pin missing")
        signer = self.sdk_tool("build-tools", BUILD_TOOLS, "apksigner")
        aapt = self.sdk_tool("build-tools", BUILD_TOOLS, "aapt2")
        apks = {edition: self.release_apk(edition) for edition in ("riff", "plus")}
        identities = {}
        for edition, apk in apks.items():
            identity = collect_results.apk_identity(apk)
            problems = release_source_problems(identity, expected, edition)
            if problems:
                raise Failed("; ".join(problems))
            identities[edition] = identity
            self.run([self.python, "scripts/quality/check_release_content.py", "--apk", apk, "--edition", edition,
                      "--aapt2", aapt, "--apksigner", signer], f"switch-{edition}-content.log")
        for field in ("versionName", "versionCode", "sourceDigest", "revision", "sourceState"):
            if identities["riff"][field] != identities["plus"][field]:
                raise Failed("edition pair differs: " + field)
        inputs = [("riff", apks["riff"], PACKAGE), ("plus", apks["plus"], PACKAGE), ("probe", Path(probe), "com.musicglass.packagingprobe")]
        if self.args.previous_apk:
            inputs.append(("previous", Path(self.args.previous_apk), PACKAGE))
        for name, apk, package in inputs:
            if collect_results.certificate(apk, signer) != pinned[1]:
                raise Failed(name + " APK does not carry the pinned release certificate")
            badging = subprocess.run([str(aapt), "dump", "badging", str(apk)], capture_output=True, text=True, check=False, timeout=120)
            package_match = re.search(r"^package: name='([^']+)'", badging.stdout, re.M)
            if badging.returncode or not package_match or package_match[1] != package:
                raise Failed(name + " APK has the wrong package")
            if package_min_api(badging.stdout) > self.device["api"]:
                raise Blocked(name + " APK requires a newer emulator API")
            if name == "probe":
                tree = check_release_content.parse_tree(check_release_content.run(aapt, "dump", "xmltree", str(apk), "--file", "AndroidManifest.xml"))
                instruments = tree.all("instrumentation")
                if len(instruments) != 1 or instruments[0].get("targetPackage") != PACKAGE or instruments[0].get("name") != "com.musicglass.quality.EditionSwitchProbe":
                    raise Failed("packaging probe has the wrong instrumentation target")
            if name == "previous" and not re.search(r"^package: .*versionName='0\.21\.0'", badging.stdout, re.M):
                raise Failed("the upgrade fixture must be the signed 0.21.0 release")
        try:
            with zipfile.ZipFile(probe) as archive:
                metadata = json.loads(archive.read("assets/packaging-probe.json"))
            if not isinstance(metadata, dict) or not isinstance(metadata.get("identity"), dict):
                raise ValueError("missing identity")
        except (KeyError, ValueError, zipfile.BadZipFile) as error:
            raise Failed("packaging probe metadata is missing or malformed") from error
        if release_source_problems(metadata.get("identity", {}), expected, "plus") and release_source_problems(metadata.get("identity", {}), expected, "riff"):
            raise Failed("packaging probe is not paired with this source")
        source = self.root / "scripts/quality/packaging/EditionSwitchProbe.java"
        if metadata.get("probeSourceSha256") != collect_results.sha256(source):
            raise Failed("packaging probe source changed after compilation")
        return apks, Path(probe)

    def probe_state(self, action, token, name):
        result = self.adb("shell", "am", "instrument", "-w", "-r", "-e", "action", action, "-e", "token", token,
                          "com.musicglass.packagingprobe/com.musicglass.quality.EditionSwitchProbe", timeout=240)
        output = result.stdout + result.stderr
        (self.evidence / (name + "-probe.log")).write_text(output, encoding="utf-8")
        if result.returncode:
            raise Failed("packaging probe command failed; see " + name + "-probe.log")
        return parse_packaging_probe(output)

    def install_packaging_apk(self, apk, name):
        result = self.adb("install", "-r", str(apk))
        (self.evidence / (name + "-install.log")).write_text(result.stdout + result.stderr, encoding="utf-8")
        if result.returncode or "Success" not in result.stdout:
            raise Failed(name + " install failed; never uninstall to get past certificate, version or ABI failures")
        if name != "probe":
            paths = self.adb("shell", "pm", "path", PACKAGE).stdout
            matches = re.findall(r"^package:(/[^\s]+/base\.apk)$", paths, re.M)
            if len(matches) != 1:
                raise Failed("installed base APK path is ambiguous")
            digest = self.adb("shell", "sha256sum", matches[0]).stdout.split()
            if not digest or digest[0] != collect_results.sha256(apk):
                raise Failed("installed APK bytes do not match " + name)

    def switch_install_paths(self):
        self.attach(True)
        with DeviceLock(self.root, self.serial):
            apks, probe = self.packaging_preflight()
            existing = self.adb("shell", "pm", "path", PACKAGE).stdout
            if existing.strip():
                raise Blocked("the packaging trial requires a fresh disposable emulator with no Riff install; no app was removed")
            self.network_quiet()
            base = Path(self.args.previous_apk) if self.args.previous_apk else apks["plus"]
            self.install_packaging_apk(base, "previous" if self.args.previous_apk else "initial-plus")
            self.install_packaging_apk(probe, "probe")
            token = uuid.uuid4().hex
            baseline = self.probe_state("seed", token, "seed")
            first = package_first_install_time(self.adb("shell", "dumpsys", "package", PACKAGE).stdout)
            (self.evidence / "seed-state.json").write_text(json.dumps(baseline, indent=2) + "\n", encoding="utf-8")
            stages = [("upgrade-plus", apks["plus"])] if self.args.previous_apk else []
            stages += [("switch-riff", apks["riff"]), ("switch-plus", apks["plus"])]
            for name, apk in stages:
                stopped = self.adb("shell", "am", "force-stop", PACKAGE)
                if stopped.returncode:
                    raise Failed("could not stop the fixture before " + name)
                self.install_packaging_apk(apk, name)
                now = package_first_install_time(self.adb("shell", "dumpsys", "package", PACKAGE).stdout)
                if now != first:
                    raise Failed("firstInstallTime changed: the app was reinstalled instead of updated")
                current = self.probe_state("verify", token, name)
                (self.evidence / (name + "-state.json")).write_text(json.dumps(current, indent=2) + "\n", encoding="utf-8")
                changed = sorted(key for key in set(baseline) | set(current) if baseline.get(key) != current.get(key))
                if changed:
                    raise Failed(name + " changed fixture data: " + ", ".join(changed))
            return dict(paths=[name for name, _ in stages], data="preferences, Encore, saved queue, download bytes and metadata, beat analysis, rendered Encore widget preserved")

    def packaging(self):
        self.gate("source-archive", self.source_archive)
        self.gate("release-identity", self.release_identity)
        self.gate("checksums", self.checksums)
        installs = ("edition-switch", "upgrade")
        selected = [name for name in installs if self.wanted(name)]
        for name in installs:
            self.gates[name] = dict(status="BLOCKED", reason="not selected with --checks" if name not in selected else "installs on a disposable emulator: provide --allow-install and --probe-apk")
        if not selected or not self.args.allow_install:
            return
        if any(self.gates[name]["status"] == "FAIL" for name in ("source-archive", "release-identity", "checksums")):
            for name in selected:
                self.gates[name] = dict(status="BLOCKED", reason="packaging inputs failed; no installation attempted")
            return
        first = selected[0]
        if first == "upgrade" and not self.args.previous_apk:
            self.gates[first] = dict(status="BLOCKED", reason="provide the signed 0.21.0 --previous-apk")
            return
        result = self.gate(first, self.switch_install_paths)
        for name in selected[1:]:
            if name == "upgrade" and not self.args.previous_apk:
                self.gates[name] = dict(status="BLOCKED", reason="provide the signed 0.21.0 --previous-apk")
            elif result is not None:
                self.gates[name] = dict(status="PASS", detail=result)
            else:
                self.gates[name] = dict(self.gates[first])


def junit_results(folders):
    """Counts and names from the JUnit XML files Gradle writes (TEST-*.xml) in the given folders."""
    import xml.etree.ElementTree as ElementTree
    counts = dict(suites=0, tests=0, failed=0, skipped=0, failures=[], skippedNames=[])
    for folder in folders:
        for path in sorted(Path(folder).glob("TEST-*.xml")) if Path(folder).is_dir() else ():
            suite = ElementTree.parse(path).getroot()
            counts["suites"] += 1
            for case in suite.iter("testcase"):
                name = f"{case.get('classname', '').rsplit('.', 1)[-1]}.{case.get('name', '')}"
                counts["tests"] += 1
                if case.find("failure") is not None or case.find("error") is not None:
                    counts["failed"] += 1
                    counts["failures"].append(name)
                elif case.find("skipped") is not None:
                    counts["skipped"] += 1
                    counts["skippedNames"].append(name)
    return counts


def package_min_api(text):
    values = re.findall(r"^(?:sdkVersion|minSdkVersion):'(\d+)'", text, re.M)
    if len(values) != 1:
        raise Failed("APK minimum API missing or ambiguous")
    return int(values[0])


def package_first_install_time(text):
    found = re.findall(r"firstInstallTime=(\S+ \S+)", text)
    if len(found) != 1:
        raise Failed("firstInstallTime missing or ambiguous")
    return found[0]


def parse_packaging_probe(text):
    reports = re.findall(r"^INSTRUMENTATION_RESULT: report=(.+)$", text, re.M)
    codes = re.findall(r"^INSTRUMENTATION_CODE:\s*(-?\d+)\s*$", text, re.M)
    if len(reports) != 1 or codes != ["-1"] or re.search(r"(?im)^INSTRUMENTATION_RESULT: error=|INSTRUMENTATION_FAILED|Process crashed", text):
        raise Failed("packaging probe did not complete successfully")
    try:
        report = json.loads(reports[0])
    except ValueError as error:
        raise Failed("packaging probe report is malformed") from error
    hashes = ("preferences", "history", "totals", "hourly", "queue", "download", "audio", "analysis")
    if not isinstance(report, dict) or any(not isinstance(report.get(key), str) or not re.fullmatch(r"[a-f0-9]{64}", report[key]) for key in hashes):
        raise Failed("packaging probe omitted complete fixture evidence")
    if type(report.get("widgetId")) is not int or report["widgetId"] <= 0 or report.get("widgetRenderedFixture") is not True:
        raise Failed("packaging probe did not preserve and render the Encore widget")
    if not isinstance(report.get("ready"), str) or not re.fullmatch(r"[1-9]\d*", report["ready"]):
        raise Failed("packaging probe lost the download marker")
    return report


def release_source_problems(identity, expected, edition):
    problems = []
    if identity.get("variant") != edition + "Release":
        problems.append("release APK has the wrong edition or build type")
    for field in ("sourceDigest", "revision", "sourceState"):
        if identity.get(field) != expected.get(field):
            problems.append(f"release APK and current source differ: {field}")
    return problems


def check_source_archive(path, source_root=None):
    """Validate contents and optionally their correspondence to the APK fingerprint inputs."""
    problems = []
    with zipfile.ZipFile(path) as archive:
        names = archive.namelist()
        seen = set()
        folded = set()
        for name in names:
            if name.casefold() in folded:
                problems.append(f"duplicate source entry: {name}")
            seen.add(name)
            folded.add(name.casefold())
            if FORBIDDEN_IN_SOURCE.search(name):
                problems.append(f"must not be in the source: {name}")
            if name.startswith("/") or ".." in name.split("/") or "\\" in name or ":" in name:
                problems.append(f"unsafe path: {name}")
        for name in SOURCE_REQUIRED:
            if name not in seen:
                problems.append(f"missing from the source: {name}")
        if source_root is not None:
            root = Path(source_root)
            inputs = {p.relative_to(root).as_posix(): p for p in collect_results.source_inputs(root)}
            for name in sorted(seen):
                if collect_results.is_source_input(name.casefold()) and not name.endswith("/") and name not in inputs:
                    problems.append(f"unexpected fingerprint input: {name}")
            for name, original in inputs.items():
                if name not in seen:
                    problems.append(f"missing fingerprint input: {name}")
                elif archive.getinfo(name).file_size != original.stat().st_size or archive.read(name) != original.read_bytes():
                    problems.append(f"source differs from current fingerprint input: {name}")
    return problems


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--lane", choices=sorted(LANES), default="pr")
    parser.add_argument("--check-source-archive", type=Path, help="validate a source ZIP against the current build inputs and stop")
    parser.add_argument("--archive-root", type=Path, default=ROOT, help="source tree for --check-source-archive")
    parser.add_argument("--edition", choices=("riff", "plus"), default="riff", help="device, packaging or benchmark edition; PR checks both")
    parser.add_argument("--checks", help="comma-separated gates of the lane to run; the others are BLOCKED")
    parser.add_argument("--serial", help="the device to use; required for a physical device")
    parser.add_argument("--tier", choices=("R", "L", "unclassified"))
    parser.add_argument("--mode", choices=("fixture", "live"), default="fixture")
    parser.add_argument("--evidence-dir")
    parser.add_argument("--allow-install", action="store_true", help="the lane may install on the selected device")
    parser.add_argument("--previous-apk", type=Path)
    parser.add_argument("--probe-apk", type=Path, help="signed platform-only packaging fixture sidecar")
    parser.add_argument("--offline", action="store_true")
    parser.add_argument("--tools", action="store_true", help="print where the tools were found and stop")
    args = parser.parse_args(argv)
    if args.check_source_archive:
        try:
            problems = check_source_archive(args.check_source_archive, args.archive_root)
        except (OSError, ValueError, zipfile.BadZipFile) as error:
            print(f"Source archive could not be checked: {error}")
            return 1
        for problem in problems:
            print(problem)
        if not problems:
            print("Source archive matches every current APK fingerprint input.")
        return 1 if problems else 0
    if args.tools:
        env = tool_environment()
        print(json.dumps(dict(sdk=env.get("ANDROID_HOME"), java=env.get("JAVA_HOME"), gradleUserHome=env.get("GRADLE_USER_HOME"),
                              gradle=str(gradle())), indent=2))
        return 0
    if args.checks and set(args.checks.split(",")) - set(LANES[args.lane]):
        parser.error("unknown gates for this lane: " + ",".join(sorted(set(args.checks.split(",")) - set(LANES[args.lane]))))
    mode = "INSTALLS ON A DEVICE" if args.allow_install and (args.lane in INSTALLING or args.previous_apk) else "READ-ONLY"
    print(f"Riff verify: lane {args.lane}, {mode}", flush=True)
    lane = Lane(args)
    if args.lane == "pr":
        lane.pr()
    elif args.lane == "emulator":
        lane.device_lane(emulator=True)
    elif args.lane == "device":
        lane.device_lane(emulator=False)
    elif args.lane == "benchmark":
        lane.benchmark()
    elif args.lane == "desktop":
        lane.desktop()
    else:
        lane.packaging()
    summary = lane.write_summary()
    return {"PASS_LOCAL": 0, "BLOCKED": 2}.get(summary["status"], 1)


if __name__ == "__main__":
    sys.exit(main())
