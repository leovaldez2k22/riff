# Riff for Linux (CachyOS) — handoff plan

Written 1 December 2026 for an AI assistant taking over the private Linux build of Riff.
Part 1 is the prompt to paste. Parts 2–6 are the plan and the facts it relies on.

---

## Part 1 — Prompt to paste into the other AI

> You are taking over a private Linux build of **Riff**, a music player whose desktop app is Kotlin + Compose Multiplatform (JVM 21) with a C++ JNI audio library (`libriff_audio.so`: FFmpeg decode, PulseAudio output, vendored SoundTouch). The repo is a Windows checkout at `C:\Volume D\Riff`; the Linux work happens on the local branch `linux/cachyos-build` in the worktree `C:\Volume D\Riff-linux`, and is built and tested inside a CachyOS VirtualBox VM that you reach over SSH.
>
> **Goal:** a single portable **AppImage** of Riff that installs nothing and runs on the owner's friend's machine: **CachyOS (Arch-based, rolling), GNOME on Wayland, Intel Core i3**. It must play music, survive CachyOS updates to FFmpeg, and behave well under GNOME.
>
> **Read first:** `reports/linux-cachyos-handoff.md` (this file) in full, then `CLAUDE.md` (Releases and "Supported platforms").
>
> **Hard rules:**
> 1. Linux is **not** an official platform. The Linux build never goes into a GitHub release, release notes, the release checklist, or `main`'s release docs, and it never blocks a release.
> 2. **Never push** anything to GitHub (no `git push origin`, no PRs, no tags) unless the owner says so in words. Pushing to the VM's local bare repo over SSH is fine.
> 3. Commit only on `linux/cachyos-build` (it has no upstream on purpose). Don't touch the owner's other branches or the main checkout at `C:\Volume D\Riff`, except to add notes under `reports/` if asked.
> 4. **Never type the owner's passwords.** `sudo` in the VM needs the owner's password: type the command into the VM (see "Running sudo" below) and let the owner enter the password.
> 5. Don't change shared code paths that the Windows build or the Android app use, unless guarded by a Linux check (`hostIsLinux` in Gradle, `DesktopOs`/`LinuxOsAdapters` in Kotlin, `riff_audio_linux.cpp` in C++). The Windows MSI must build exactly as before.
> 6. Keep the VM to the resources it has (6 vCPU, 4 GB). If a Gradle build runs out of memory, raise the Gradle/Kotlin heap modestly rather than the VM.
>
> **Work through Parts 3 → 5 in order.** After each phase, write a short log entry at the end of this file (what you did, commands, results, commit hashes) and tell the owner in plain language what works and what doesn't. Ask the owner before any decision this plan leaves open. Done means: every box in Part 5's checklist is ticked with evidence, and the AppImage plus a short note for the friend are ready on the owner's laptop.

---

## Part 2 — Where everything is

### On the Windows laptop (owner's)
| What | Where |
|---|---|
| Main checkout (don't build Linux here) | `C:\Volume D\Riff` (branch `work/0.50.0-overnight`) |
| Linux worktree | `C:\Volume D\Riff-linux`, branch `linux/cachyos-build`, started at `origin/main` **5ab66979** (0.45.0 released, includes the Linux port e3926aa2), **no upstream** |
| VM | VirtualBox 7.2.22, VM name **RiffCachyOS**, files in `C:\Users\KIIT0001\VMs\RiffCachyOS` |
| VM state at handoff | **saved** (resume, don't cold-boot): `"C:\Program Files\Oracle\VirtualBox\VBoxManage.exe" startvm RiffCachyOS --type headless` |
| SSH key for the VM | `~/.ssh/riff_cachyos_vm` (Git Bash path; ed25519, no passphrase) |
| SSH | `ssh -i ~/.ssh/riff_cachyos_vm -p 2222 leovaldez@127.0.0.1` (NAT forward, 127.0.0.1 only) |
| CachyOS ISO (not needed again) | `C:\Users\KIIT0001\VMs\iso\cachyos-desktop-linux-261123.iso` |

### Inside the VM
- CachyOS rolling, kernel 7.3.6-cachyos, **GNOME** (Wayland), user **leovaldez**, 6 vCPU (VT-x, not Hyper-V/NEM), 4 GB RAM, 36 GB btrfs root (29 GB free). Default shell **fish** (use `bash -lc '…'` over SSH for bash syntax).
- Installed: `jdk21-openjdk` 21.0.13 (default java), `base-devel` (gcc 16.2), `git`, `python` 3.14, **`ffmpeg` 9.1** (headers included), `libpulse`, `pipewire-pulse`, `fuse2`, `file`, `xorg-server-xvfb`, `virtualbox-guest-utils` (vboxservice enabled).
- `ufw` firewall is on; port 22 is allowed.
- Repo: bare repo `~/src/riff.git`, working clone `~/src/riff` on `linux/cachyos-build`.
- Sync code laptop → VM: from `C:\Volume D\Riff-linux` run
  `GIT_SSH_COMMAND='ssh -i ~/.ssh/riff_cachyos_vm -p 2222' git push ssh://leovaldez@127.0.0.1/~/src/riff.git linux/cachyos-build`
  then in the VM `cd ~/src/riff && git pull --ff-only`.
  Commit fixes made in the VM there and fetch them back the same way (`git fetch ssh://…/~/src/riff.git linux/cachyos-build`), so both sides stay on one history.

### Running sudo (the owner types the password)
Type a command into the VM's own keyboard, then press Enter:
```
"C:\Program Files\Oracle\VirtualBox\VBoxManage.exe" controlvm RiffCachyOS keyboardputstring "sudo pacman -S --needed --noconfirm <pkgs> && echo DONE"
"C:\Program Files\Oracle\VirtualBox\VBoxManage.exe" controlvm RiffCachyOS keyboardputscancode 1c 9c
```
This needs a terminal (Ptyxis) open and focused in the VM's GNOME session, so the VM must run **with a window** (`--type gui`) for these moments. Then ask the owner to type the password in the VM. Batch all package installs into one command.

### Seeing the screen / GUI checks
- `VBoxManage controlvm RiffCachyOS screenshotpng <path.png>` captures the VM display without touching the owner's desktop.
- To launch Riff in the owner's GNOME session over SSH: `WAYLAND_DISPLAY=wayland-0 XDG_RUNTIME_DIR=/run/user/$(id -u) DISPLAY=:0 <app>` (check the values with `ls /run/user/$(id -u)` first; the session must be logged in).
- Only the owner can judge **sound quality** (stutter, gaps, Automix crossfades). Ask them to listen; don't claim it.

---

## Part 3 — What exists today, and the known problem

### Build pieces (all on the branch already)
- **Native library:** `scripts/desktop/build-linux-native.py` compiles `native/riff-audio/riff_audio_linux.cpp` + vendored SoundTouch 2.4.1 into `desktop/build/native/libriff_audio.so`, linking **dynamically** against the system's `libavformat`, `libavcodec`, `libswresample`, `libavutil`, `libpulse-simple`, `libpulse` (via `pkg-config`), with `-Wl,-rpath,$ORIGIN`. Gradle task: `:desktop:buildDesktopNative` (runs the script when `hostIsLinux`).
- **Loading:** `desktop/src/main/kotlin/com/musicglass/desktop/NativeAudio.kt` loads `libriff_audio.so` from the directory in system property `riff.native.dir` (`System.load`).
- **App image:** Compose `:desktop:createDistributable` → `desktop/build/compose/binaries/main/app/Riff` (native lib under `lib/app/native/`). Gradle `-PriffDesktop=true`.
- **.deb:** `:desktop:packageRiffDeb` (jpackage). **Useless on Arch;** ignore unless trivial to keep working.
- **AppImage:** `scripts/desktop/package-linux-appimage.sh <version>` wraps the app image with `appimagetool` (env `APPIMAGETOOL`), output `desktop/build/riff-installer/Riff-<version>-linux-x64.AppImage`. It does **not** bundle FFmpeg.
- **OS glue:** `desktop/src/main/kotlin/com/musicglass/desktop/os/LinuxOsAdapters.kt` (global shortcuts are a quiet stub on Wayland; media keys are expected via MPRIS), `os/DesktopOs.kt`.
- **CI:** `.github/workflows/desktop-linux.yml` builds on `ubuntu-latest` (FFmpeg 6.1 → `libavcodec.so.60`), runs selected desktop tests, packages `.deb` + AppImage, smoke-tests under Xvfb. It never ran on Arch.
- Version: `riffDesktopVersion` in `desktop/build.gradle.kts` (0.45.0).

### The known problem
The VM (and the friend) has **FFmpeg 9.1**, so a build linked on Ubuntu wants `libavcodec.so.60` and fails to load. Even a build made in the VM today will break when CachyOS ships the next FFmpeg major (sonames change roughly yearly). **The fix is to stop depending on the system FFmpeg.**

There is an existing script `scripts/desktop/build-ffmpeg-audio-only.sh` (used for the Windows build): read it first; it is the natural starting point for an **audio-only FFmpeg** built from source with only the decoders/demuxers Riff needs and no external codec libraries.

---

## Part 4 — The plan

### Phase 2 — Baseline build in the VM (no code changes)
1. Resume the VM headless, SSH in, `cd ~/src/riff && git status && git log --oneline -1` (expect 5ab66979).
2. `python3 scripts/desktop/build-linux-native.py` → confirm `desktop/build/native/libriff_audio.so` builds; `ldd` it and record which `libav*`/`libpulse*` it links.
3. `./gradlew :desktop:test --tests …` with the same test list as the CI workflow (`-PriffDesktop=true -Dorg.gradle.workers.max=2 --dependency-verification=lenient`). If the Gradle daemon runs out of memory in 4 GB, set `org.gradle.jvmargs` / `kotlin.daemon.jvmargs` in `~/.gradle/gradle.properties` **in the VM only** (e.g. `-Xmx2g`).
4. `./gradlew :desktop:createDistributable -PriffDesktop=true`, then run `desktop/build/compose/binaries/main/app/Riff/bin/Riff` in the GNOME session. Note: does it start, does the window render, does a local file play, any exceptions (log to a file).
5. Download `appimagetool` (x86_64, from the AppImage GitHub releases, same URL as the CI workflow) into `~/tools`, build the AppImage with the script, run it.
6. Log results. This baseline says what's broken beyond FFmpeg.

### Phase 3 — Make the AppImage self-contained (the main fix)
Recommended approach, in order of preference (ask the owner if you want to deviate):
- **A. Audio-only FFmpeg, linked statically into `libriff_audio.so`.** Build FFmpeg from source (pin a release tarball, verify its checksum, keep it out of git or under `native/riff-audio/vendor/` like SoundTouch) with `--disable-everything` plus only the needed decoders/demuxers/parsers/protocols (match what the Windows audio-only build enables; Riff plays YouTube Music streams and local files: at least AAC, Opus, Vorbis, MP3, FLAC, ALAC, WAV/PCM; demuxers mov/mp4, matroska/webm, ogg, mp3, flac, wav; the `file` protocol and whatever the stream path needs), `--enable-pic --disable-programs --disable-doc --enable-static --disable-shared`, no external libs. Then change `build-linux-native.py` (Linux-only script, safe to change) to link those static archives instead of `pkg-config` system libs. Result: `libriff_audio.so` needs only glibc, libstdc++, libpulse.
- **B. Bundle shared FFmpeg libs** next to `libriff_audio.so` in `lib/app/native/` (rpath `$ORIGIN` already set). Only acceptable with an audio-only FFmpeg build (option A's configure, but shared); copying the system's full FFmpeg drags in dozens of codec libraries.
- **PulseAudio client:** keep linking the system `libpulse` (CachyOS always has it via `pipewire-pulse`). Don't bundle it.
- **glibc/libstdc++:** building in the VM targets current CachyOS, which is what the friend runs. Note in the log that the AppImage is CachyOS/Arch-current only; portability to older distros is not a goal.
- Keep `.github/workflows/desktop-linux.yml` building; update it only if your change requires it, and don't run it (that would need a push).

Verify: `ldd libriff_audio.so` shows no `libav*`/`libsw*`; the AppImage runs; then **simulate the friend's next FFmpeg update** by temporarily removing the system FFmpeg from the library path (for example `env -u LD_LIBRARY_PATH` plus running the AppImage inside a fresh `systemd-nspawn`/container without ffmpeg installed, or simply checking `ldd` and `LD_DEBUG=libs`), and confirm playback still starts.

### Phase 4 — GNOME / Wayland behaviour
Check and fix only what's broken (all Linux-guarded):
1. **Window:** starts under XWayland, renders, resizes; title bar and glass effects don't glitch; HiDPI/fractional scaling readable (GNOME Settings → Displays, try 125%).
2. **Media keys / top-bar media controls:** GNOME shows media controls via **MPRIS** (D-Bus `org.mpris.MediaPlayer2`). If Riff doesn't expose MPRIS on Linux, decide with the owner whether to add it (it's the only way play/pause/next keys work on GNOME Wayland).
3. **Audio output:** plays through PipeWire (`pactl list sink-inputs` shows Riff), volume, pause/resume, seek, next track, Automix crossfade, device switch (if a second sink exists), no underruns in logs.
4. **Sign-in / network / storage:** first-run sign-in flow works on Linux (`MusicSignInBrowser.kt`), app data lands under `~/.local/share` or wherever `LinuxOsAdapters` puts it, a restart keeps settings and library.
5. **Desktop integration:** the AppImage shows the right icon and name (`riff.desktop`, `riff.png`); `--appimage-extract-and-run` works if FUSE is missing.

### Phase 5 — Hand over to the friend
1. Final AppImage built from a clean `git status` on `linux/cachyos-build`, with the commit hash in its file name or a side note.
2. Copy it out of the VM to the owner's laptop (`scp -i ~/.ssh/riff_cachyos_vm -P 2222 leovaldez@127.0.0.1:<path> "C:\Volume D\Riff-linux-out\"`).
3. Short README for the friend: `chmod +x Riff-*.AppImage && ./Riff-*.AppImage`; if it complains about FUSE: `sudo pacman -S fuse2` or run with `--appimage-extract-and-run`; where logs are; how to report a problem.
4. The friend's run on the real i3 machine is the final test; the VM can't stand in for real audio hardware or Bluetooth.

---

## Part 5 — Done checklist (tick with evidence in the log)
- [x] `libriff_audio.so` has no dependency on system FFmpeg (`ldd` output in the log)
- [x] AppImage starts on the VM's GNOME session and shows the main window
- [x] Local audio file plays, pauses, seeks, skips; owner confirmed by ear
- [x] A public track streams without sign-in (owner decision, 1 Dec 2026)
- [x] Automix crossfade between two tracks works. Owner confirmed by ear using streamed songs.
- [x] Settings/library survive an app restart
- [x] Media keys or GNOME media controls work, or the owner accepted that they don't
- [x] AppImage still runs after `sudo pacman -Syu` in the VM (owner types the password)
- [x] Windows build untouched: `git diff 5ab66979 -- ':!scripts/desktop/*linux*' ':!native/riff-audio/*linux*' ':!desktop/src/main/kotlin/com/musicglass/desktop/os/Linux*'` reviewed and every non-Linux change justified
- [x] Nothing pushed to GitHub; nothing in release notes or the checklist
- [x] AppImage + friend README on the owner's laptop

---

## Part 6 — Undo list for the owner's Windows (after the Linux work is finished)
To run the VM at full speed, Windows' hypervisor was turned off on 1 December. VirtualBox will be slow and unstable again once these are back on. To restore Windows' security exactly as before, in **Terminal (Admin)**:
```
bcdedit /set hypervisorlaunchtype auto
reg add "HKLM\SYSTEM\CurrentControlSet\Control\DeviceGuard" /v EnableVirtualizationBasedSecurity /t REG_DWORD /d 1 /f
reg add "HKLM\SYSTEM\CurrentControlSet\Control\DeviceGuard\Scenarios\WindowsHello" /v Enabled /t REG_DWORD /d 1 /f
```
then Windows Security → Device security → Core isolation → **Memory integrity: On**, and restart. Windows may ask to set up face/fingerprint sign-in again.

Also suggested: change the VM user's password (`passwd` in the VM), since it was shared in a chat on 1 December.

---

## Log
- **1 Dec 2026 (Claude):** VM created and CachyOS GNOME installed; build tools installed; SSH set up; `linux/cachyos-build` created from 5ab66979 and cloned into the VM. Nothing built yet. VM left in **saved** state. Next: Phase 2.
- **1 Dec 2026 (another assistant), Phase 2 baseline:** Resumed `RiffCachyOS` headlessly and verified the clean VM checkout at `5ab66979`. `python3 scripts/desktop/build-linux-native.py` produced the 227,912-byte JNI library. `ldd` resolved the system's `libavformat.so.63`, `libavcodec.so.63`, `libswresample.so.7`, `libavutil.so.61`, `libpulse-simple.so.0` and `libpulse.so.0`. `ldd -r` and `System.load` found unresolved SoundTouch `TDStretchSSE` and `FIRFilterSSE` symbols because the source list omits the corresponding optimized source. The Linux CI Gradle selection passed all 227 tests (124 desktop-data, 46 sync and 57 desktop) and `verifyProviderJvm`. The plan's lenient dependency verification reported missing metadata for the Linux Compose POM and the Skiko POM/JAR. `:desktop:createDistributable` succeeded. The workflow's upstream `appimagetool` (build 370, SHA-256 `e8c1169c4af66c3184d7ee110713d4be04befe671fa358e2c1591ee840553b03`) produced the baseline AppImage, SHA-256 `58c7230eb7daf17a601379eaf83750e37eb981f88db6dba1293873a5dd6ce9e3`. The tool identified `RiffAudioWorker` mode `0744`. The unpackaged distribution and both FUSE and extract-and-run AppImage launches reached `RIFF_FIRST_COMPOSE_FRAME` under isolated GNOME 51.1 Wayland/XWayland in the VM. Local playback failed: the jpackage launcher read the worker configuration but passed the raw `--data-dir` argument directly to the JVM when spawned by the app. A direct shell launch reached `AudioWorkerMain`. Phase 3 needs the static FFmpeg build and both baseline audio fixes. Evidence stays in the guest under `/tmp/riff-phase2-*.log`, `/tmp/riff-phase2-gnome.b87wn0` and `/tmp/riff-phase2-gnome.EAkP7E`. Phase 2 changed no source and made no commit.
- **1 Dec 2026 (another assistant), Phase 3 self-contained audio:** Commit `2d532682` adds a statically linked audio-only FFmpeg 9.1 from [upstream](https://ffmpeg.org/releases/ffmpeg-9.1.tar.xz) (SHA-256 `1a4d394ae63d190a526cd052eb4415c156b5c5e2df37efab41a7de0b8fde2433`, PGP signature verified against the published FFmpeg fingerprint `FCF986EA15E6E293A5644F10B4322F04D67658D8`). The AppImage includes a native source and rebuild archive. Linux now compiles the SoundTouch SSE code, checks undefined symbols at link time and starts the packaged worker with the bundled JDK Java launcher. `readelf`/`ldd -r` show `libpulse-simple.so.0`, `libpulse.so.0`, `libstdc++.so.6`, `libm.so.6`, `libgcc_s.so.1` and `libc.so.6` as direct dependencies. The JNI decoder passed AAC, ALAC, Opus, FLAC, MP3, PCM WAV and Vorbis over file and custom AVIO with matching rewind. The full Linux test selection passed again. All three GNOME startup paths drew the first Compose frame. An extracted package played a 15-second WAV through the normal worker IPC (PCM peak −23.0 dB on the guest-only PipeWire monitor, confirmed pause at 1,580 ms). The worker loader trace from that playback contains no system FFmpeg. Interactive player controls and human listening remain Phase 4/5 checks. Evidence: `/tmp/riff-phase3-*.log`, `/tmp/riff-phase2-gnome.PAc96G` and `/tmp/riff-phase3-packaged-worker.mELueJ` in the VM. The branch was fast-forwarded on the laptop through the VM's localhost SSH bare repository.
- **1 Dec 2026, owner decision:** Hand off local playback and public streaming without sign-in. The desktop sign-in browser and credential vault currently require Windows. The VM AppImage played the public `khnokW3Mw24` track without an account and the isolated PipeWire monitor captured audio (peak −0.7 dB). The same AppImage drew its first frame with `DBUS_SESSION_BUS_ADDRESS` unset. Guest evidence is in `/tmp/riff-phase4-public-stream.log` and `/tmp/riff-phase4-no-dbus.log`.
- **1 Dec 2026 (another assistant), Phase 4 GNOME:** Commit `9f826937` adds dbus-java 5.2.2 and its JDK Unix socket transport to Linux only. The adapter feeds the same `DesktopOSCoordinator` as SMTC, includes `jdk.security.auth` in the Linux runtime, and leaves unsupported seeking to the app. It also gives handshake replay requests fresh IDs on Linux after a guest thread trace showed the collision. The signed Arch `playerctl` 2.4.1 binary was extracted to the VM tools directory for headless tests. The staged AppImage passed `playerctl` play, play-pause, next, previous and stop, showed artist, album, duration and a local `file:///` cover URI, and rendered in an isolated no-D-Bus smoke. The actual GNOME panel screenshot showed the track and its cover. A guest virtual XF86AudioPlay key reached GNOME's media-keys service and toggled Riff to Paused. The guest-only PipeWire monitor captured local PCM (peak −23.0 dB). Evidence is under `/tmp/riff-phase2-gnome.TeGMEx` and in `/tmp/riff-phase4-gnome-restaged.log`. A guest memory-pressure event restarted the original GNOME session during an earlier run. Moving the AppImage extraction cache to guest disk recovered the VM at its original 6 vCPU / 4 GB allocation. The Windows-sensitive diff against `5ab66979` was reviewed and consists of Linux guards, an isolated fallback factory and dependency checksum entries. A Windows MSI rebuild was outside this check.
- **1 Dec 2026 (another assistant), Phase 5 handoff files:** Built the private AppImage from clean commit `9f826937` with strict Gradle dependency verification. The Linux CI selection passed 227 tests and `verifyProviderJvm`. The two-process restart check preserved a changed Reduced motion preference and both imported tracks (`/tmp/riff-phase4-restart.log`). The exact handoff file drew its first Compose frame in both normal FUSE and extract-and-run modes without D-Bus. Its extracted desktop entry has `Name=Riff` and `Icon=riff` and the icon is a 256×256 PNG. Guest evidence is in `/tmp/riff-phase5-clean-build.log`, `/tmp/riff-phase5-package.log` and `~/tools/riff-mpris/tmp/final-smoke.LeFgSQ`. Copied the 210,655,736-byte file to `C:\Volume D\Riff-linux-out\Riff-0.45.0-linux-x64-9f826937.AppImage` and verified SHA-256 `f43c1303bd0e77264269ad7abf047dc36f1a95e10c55a708cdcb4d1a37f7bdad` after copying. `C:\Volume D\Riff-linux-out\README.md` contains launch, FUSE and logging instructions. The guest's post-update run, the owner's by-ear playback and Automix checks, and the friend's physical i3 run are pending.
- **1 Dec 2026 (another assistant), final AppImage follow-up:** The exact `9f826937` AppImage passed local PCM playback, pause/resume, next/previous, stop and GNOME's virtual media key. A click at the GNOME panel's Play button used the isolated compositor's absolute coordinates and changed Riff to Playing (`/tmp/riff-phase5-absolute-panel.log`). The production host's seek landed at 30,000 ms and Automix advanced the two synthetic local tracks on the silent guest sink (`/tmp/riff-phase5-automix-transition.log`). This verifies the automatic handoff. The listening check remains open. The exact AppImage's extracted native library passed `ldd -r` without system FFmpeg and included the pinned source archive (`~/tools/riff-mpris/tmp/final-native.xkEOWz`). Sent the owner the VM update and listening steps. The VM remains available for those checks.
- **1 Dec 2026, guest update and public-track regression:** The owner ran `sudo pacman -Syu --needed playerctl`. Pacman logged the full upgrade check and completed the transaction at 22:05 IST. The transaction installed playerctl and listed no package upgrades. Riff started afterward and the owner reached playback for Lana Del Rey's “Cinnamon Girl” (`DCYmJDO2_IE`). It failed with `IllegalStateException: HTTP 302`. The same public track reproduced in the isolated provider probe. YouTube's watch URL returned a redirect to Google's verification page, which the pinned player config loader rejected. A Linux-only unsigned-in fallback to YouTube's public embed endpoint is under verification. The by-ear checks remain open.
- **1 Dec 2026, Cinnamon Girl retest:** Private Linux commit `da1e8930` retries the signed-out watch-page HTTP 302 through YouTube’s public embed player. The exact packaged AppImage played Lana Del Rey’s “Cinnamon Girl” unsigned in. MPRIS reported Playing and the expected title, and a silent PipeWire sink captured four seconds of audio at a peak of −7.3 dBFS. The strict Linux CI selection plus StreamLookupDeadlineTest passed 229 tests and verifyProviderJvm. Two additional PlaybackStartupSpeedTest cache fixtures failed when run separately on Linux. Both inject a loopback stream in place of provider lookup and their disk-cache expectations remain open. The AppImage uses the runtime from the previous verified handoff after the runtime download failed. The replacement file in C:\Volume D\Riff-linux-out is Riff-0.45.0-linux-x64-da1e8930.AppImage (210,659,832 bytes, SHA-256 7147487c1e45294ea5381b136134bfc8817c1d6be500168f5989f585f25c54e2). In the VM, bash ~/riff-check cinnamon opens the exact track using a separate test profile. The owner’s listening and Automix checks remain open. Guest logs are in /tmp/riff-cinnamon-appimage.log and /tmp/riff-cinnamon-ci.log.
- **1 Dec 2026, owner retest:** The owner confirmed that Lana Del Rey’s “Cinnamon Girl” played in the CachyOS VM after the signed-out playback fix in private build `da1e8930`. The owner also confirmed that both local test files, tone A and tone B, played in the VM. The owner also confirmed pause, seek and skip. The owner confirmed by ear that Automix worked between streamed songs in the VM. The physical CachyOS i3 test remains pending.
- **1 Dec 2026, handoff audit:** The owner put the physical CachyOS i3 test on hold. Every Part 5 checklist item is ticked. Both working checkouts were clean at private commit `da1e8930`. The AppImage on the laptop matched the SHA-256 in the friend README. The plan calls for separate GNOME checks for window resizing, glass rendering and 125% fractional scaling. No dedicated result for those checks was found in the handoff evidence. Switching audio outputs remains conditional on a second output. A Windows MSI rebuild and the Part 6 Windows settings restoration were not performed. The two extra disk-cache test failures remain recorded above.

**2 Dec 2026, 4 of 4 undone (owner asked):** `hypervisorlaunchtype` auto, VBS 1, WindowsHello 1, Memory Integrity 1, all set and read back. They take effect at the next restart. Face/fingerprint must be set up again by the owner. VirtualBox, the VM, the ISO and the SSH key `~/.ssh/riff_cachyos_vm` are kept for the friend's bug reports. The VM will be slow and may hang at boot while these are on.
