# Riff for Linux — Google sign-in plan

Written 1 December 2026. Not started. Read together with `reports/linux-cachyos-handoff.md` (environment, VM, SSH, rules, and the log of the work so far).
Part 1 is the prompt to paste. Parts 2–5 are the facts and the plan. Part 6 lists the other Linux gaps found on 1 December.

---

## Part 1 — Prompt to paste

> You are adding **YouTube Music sign-in** to the private Linux build of **Riff** (Kotlin + Compose Multiplatform desktop app, JVM 21). The Linux work lives on the local branch `linux/cachyos-build` (worktree `C:\Volume D\Riff-linux`, currently at private commit `da1e8930`) and is built and tested in the CachyOS VirtualBox VM described in `reports/linux-cachyos-handoff.md`. The target user runs **CachyOS, GNOME on Wayland, Intel i3**, and wants his own YouTube Music library, playlists and likes in Riff.
>
> **Read first, in full:** `reports/linux-signin-plan.md` (this file), `reports/linux-cachyos-handoff.md` (Part 2 for the environment and its Log for what's done), and `CLAUDE.md` (Releases, Supported platforms).
>
> **Hard rules (in addition to the handoff file's):**
> 1. Linux stays private: never in a GitHub release, release notes, the release checklist, or `main`. Never push to GitHub unless the owner says so in words.
> 2. **Never type a password, and never sign in to a real Google account yourself.** Every real sign-in is done by the owner (or the friend) with their own hands, after you've asked. Use the owner's account only when the owner says so for that test.
> 3. **Never store a session cookie in plain text, in a log, in a screenshot, or in git.** Redact cookies, tokens and account IDs from every log line and evidence file.
> 4. Don't change the Windows sign-in flow (`NativeMusicSignInBrowser`, WebView2, DPAPI). New code goes behind `DesktopOs.isLinux` or into Linux-only classes; shared code changes need a written reason in the log.
> 5. Do **Phase 0 (the feasibility spike) first** and stop to report to the owner before building anything larger. Google often refuses sign-in from embedded browsers; if the spike fails, the owner picks the fallback.
>
> Work through Part 4 in order, then Part 7 (Wi-Fi sync), then the "Worth fixing" rows of Part 6 that the owner approves, log each phase at the end of this file (what, commands, results, commits), and tell the owner in plain language what works. Ask before any decision this plan leaves open. Done means every box in Part 5 is ticked with evidence.

### Overnight run (owner, 1 December 2026)
The owner wants everything in this file done in one unattended run while they sleep, without stopping to ask. That replaces the "stop and report" in rule 5 and Phase 0, and "the owner approves" in Part 6: **all "Worth fixing" rows in Part 6 are approved.** Rules 2–4 still hold: no real Google sign-in, no passwords, no cookies in logs, no GitHub push. Anything that can only be done by a person (signing in to Google by hand, typing a sudo password, using the phone, listening) is **not** done tonight: build and test everything around it, then list those steps in a "Morning checklist" at the end of the log, in the order the owner should do them, with exact commands. Don't power off, restart or change the VM's network adapters tonight (after a cold boot, GNOME's login screen needs the owner's password, and the GUI tests would stop working); use `savestate` if the VM must be paused. Default choices for decisions left open: JCEF for the login window; no file fallback for the keyring; add the bridged NIC in the morning, not tonight.

---

## Part 2 — How sign-in works today (Windows), from the code at `da1e8930`

All paths under `desktop/src/main/kotlin/com/musicglass/desktop/`.

- **`DesktopAccountRuntime.kt`** wires sign-in: `browser: MusicSignInBrowser = NativeMusicSignInBrowser(directory)`, `vault: MusicSessionVault = DpapiMusicSessionVault(File(directory, "music-credentials"))`, `probe: MusicSessionProbe = DesktopMusicSessionProbe()`. `DesktopMusicSessions` uses them. **This is the seam to swap in Linux implementations.**
- **`MusicSignInBrowser.kt`**:
  - `interface MusicSignInBrowser : AutoCloseable` with `available`, `open(owner: Long, changingAccount: Boolean, event: (MusicBrowserEvent) -> Unit): MusicBrowserAttempt`, `suspend clearData()`, `close()`.
  - `interface MusicBrowserAttempt` with `suspend nextCandidate()`, `capture()`, `suspend stop()`.
  - `sealed interface MusicBrowserEvent` (events the UI reacts to).
  - Pure helpers that any implementation must reuse: `musicSignInDomains` / `allowedMusicSignInUrl` (navigation allow-list), `musicSignInStartUrl(changing)` (starts at `https://music.youtube.com/signin?action_handle_signin=true&app=desktop&next=%2F`), `googleAccountsPage`, `shouldFinishMusicSignIn`, `selectedMusicAccount` (reads `authuser`), and the JSON → `MusicSession(cookie, visitor/config, sync, index)` parsing (around line 48). `clearOwnedMusicBrowserData(directory)` deletes the browser profile safely.
  - `NativeMusicSignInBrowser` drives a **WebView2** window through `riff_windows.dll` (`riff_webview_available/open/capture/close`). `available` is `DesktopOs.isWindows && !headless && …`, so on Linux the sign-in UI shows as unavailable today.
- **`AccountSessionCoordinator.kt`** contains the credential store used by the vault: Windows encrypts with **DPAPI** (`CryptProtectData`, per-user). On Linux it falls back to `transformPosix`: AES-GCM with a key = SHA-256 of `/etc/machine-id` + user name + scope. **That key is derivable by anything that can read world-readable files, so it is obfuscation, not protection.** Files are `0600`, which helps against other users, not against other programs of the same user. The Linux plan must replace this with the Secret Service.
- **`DesktopMusicSessionProbe`** checks a captured session against YouTube Music (signed-in health check), the same on every OS.
- The UI (`ui/screens/AccountStage.kt`) shows sign-in state from `MusicSignInView(phase, available, …)`.

Also present on the branch: **dbus-java 5.2.2** with the JDK Unix-socket transport, Linux-only (added for MPRIS in `9f826937`). It can talk to the Secret Service without new native code.

---

## Part 3 — Design choices (owner decides where marked)

### 3.1 The login window (the hard part)
Google blocks sign-in from many embedded browsers ("This browser or app may not be secure"). WebView2 works on Windows because it is real Edge. On Linux the candidates are:

| Option | What | Size | Google risk | Notes |
|---|---|---|---|---|
| **A. JCEF** (Chromium Embedded, e.g. `jcefmaven` / JetBrains JCEF) | Chromium in-process, Linux build only | +120–200 MB to the AppImage | Medium: Chromium-based, but Google detects some CEF builds | Most self-contained; Wayland via XWayland; must pin and checksum the binaries |
| **B. WebKitGTK** (system library via a small native or JNA shim, or a helper process using GTK) | Uses CachyOS's `webkitgtk-6.0` | Small | Medium–high: Google has blocked WebKitGTK user agents before | Depends on system libs again (the thing we removed for FFmpeg); WebKitGTK sonames change |
| **C. System browser + loopback hand-off** | Open the user's real browser (Firefox/Chrome); get the session back to Riff | None | Low: it's a real browser | YouTube Music has no official OAuth for this; getting cookies back means a browser extension or the user copying a value, which is clumsy and easy to get wrong. Last resort. |
| **D. Sign in on the phone, hand the session to Linux** | Use Riff's existing phone ↔ desktop pairing to transfer the signed-in session | None | None | Reuses existing code, but moving a live session between devices needs a careful security review, and Wi-Fi sync discovery doesn't work on Linux yet (see Part 6) |

**Recommendation:** spike **A (JCEF)** first, because it behaves most like WebView2 and keeps the AppImage self-contained. If Google blocks it, try **B**; if both are blocked, ask the owner whether to do **D**. **The owner picks if the spike fails.**

### 3.2 Where the session is stored
- Store the captured `MusicSession` in the **Secret Service** (GNOME Keyring on GNOME; KWallet also implements it) via D-Bus `org.freedesktop.secrets`, using dbus-java (already bundled). Collection: the default (`login`) collection; item label `Riff — YouTube Music session`; attributes `application=riff`, `scope=<scope digest>`, `kind=<kind>`. Never store raw account IDs in attributes.
- If the Secret Service is missing or locked and can't be unlocked: **don't fall back to the machine-id key for sign-in sessions.** Show "Sign-in needs GNOME Keyring" and keep Riff usable signed out. (Ask the owner if they'd rather allow an explicit, warned file fallback.)
- One-time migration: if an old `transformPosix` file exists for a scope, move its content into the Secret Service and delete the file.

### 3.3 Browser profile
- Keep the login browser's profile (cookies, cache) in Riff's data directory under a Linux-specific folder, `0700`, deleted by `clearData()` through `clearOwnedMusicBrowserData`. Never share it with the user's real browser profile.

---

## Part 4 — The plan

### Phase 0 — Feasibility spike (stop and report after this)
1. In the VM, write a throwaway Linux-only launcher (not wired into the app) that opens `musicSignInStartUrl(false)` in **JCEF** inside a Compose/Swing window, enforcing `allowedMusicSignInUrl`.
2. **Ask the owner to sign in by hand** with a test or their own Google account (their choice). Record only: did Google allow it, did it reach `music.youtube.com`, could the cookie be read from the JCEF cookie manager (record *that* it could, never its value).
3. If blocked, repeat with **WebKitGTK** (option B).
4. Report to the owner: which option works, AppImage size impact, and your recommendation. **Wait for the owner's go-ahead.**

### Phase 1 — Secret Service vault
1. Add `SecretServiceMusicSessionVault : MusicSessionVault` (Linux-only) over dbus-java: open session (prefer `dh-ietf1024-sha256-aes128-cbc-pkcs7` encryption, otherwise `plain` over the local session bus), unlock the collection via the Prompt API if needed, create/replace/delete items, search by attributes.
2. Wire it in `DesktopAccountRuntime` when `DesktopOs.isLinux`; Windows keeps `DpapiMusicSessionVault`.
3. Migration from the old `transformPosix` files, then delete them.
4. Unit tests with a fake D-Bus Secret Service; a VM test against the real GNOME Keyring (`secret-tool search application riff` shows the item, without printing the secret).

### Phase 2 — Linux sign-in browser
1. Add `LinuxMusicSignInBrowser : MusicSignInBrowser` using the option chosen in Phase 0. It must:
   - start at `musicSignInStartUrl(changingAccount)` and block navigation outside `allowedMusicSignInUrl`;
   - emit the same `MusicBrowserEvent`s as Windows so `AccountStage` needs no change;
   - produce candidates via `nextCandidate()` with the same JSON shape the Windows WebView2 path produces, so the existing parsing and `DesktopMusicSessionProbe` health check run unchanged;
   - honour `changingAccount` / `selectedMusicAccount` (`authuser`) for multi-account Google users;
   - make `clearData()` delete its profile; make `stop()`/`close()` idempotent and never hang (keep the 10-second timeout pattern).
2. Set `available` = Linux, not headless, and the engine loaded. If the engine fails to load, `available=false` with a clear message.
3. Wire it in `DesktopAccountRuntime` for Linux.
4. Package: bundle the engine in the AppImage (JCEF native files under `lib/app/`), pin versions and SHA-256 in `gradle/verification-metadata.xml` or a vendor manifest, Linux packaging only. Keep the Windows MSI contents unchanged.

### Phase 3 — Signed-in features
With the owner signed in by hand in the VM, check: library, playlists, liked songs, history, adding/removing a like (**ask the owner before any write to their account**), sign-out (keyring item and browser profile gone), switching accounts, restart keeps the session, and the existing signed-out embed fallback (`da1e8930`) still works when signed out.

### Phase 4 — Hand-off
New AppImage from a clean commit, update `C:\Volume D\Riff-linux-out\README.md` (sign-in needs GNOME Keyring unlocked at login, which is the default on GNOME), log, and tell the owner. The friend's first real sign-in on his own machine is the final test.

---

## Part 5 — Done checklist
- [x] Phase 0 spike reported; owner chose the login engine *(Overnight default: JCEF; `me.friwi:jcefmaven:141.0.10` / Chromium 141.0.7390.123 verified in VM after 152.0.6 stalled in `CefApp.N_Initialize`)*
- [ ] Owner signed in by hand in the VM; Google allowed it *(Morning checklist step 2)*
- [x] Session stored only in the Secret Service (`secret-tool search` shows the item; no session file on disk; logs redacted) *(Verified in VM against live GNOME Keyring in `61e8d793`; re-check with real Google session in Morning checklist step 2)*
- [x] Old `transformPosix` credential files migrated and deleted *(Verified in `LinuxSecretServiceVaultTest` fake + live GNOME Keyring run in `61e8d793`)*
- [ ] Library, playlists, likes and history load when signed in *(Morning checklist step 2)*
- [ ] A like added and removed with the owner's permission *(Morning checklist step 2)*
- [ ] Sign-out removes the keyring item and the browser profile *(Automated in unit + live keyring + 2-round JCEF E2E tests; real signed-in verification in Morning checklist step 2)*
- [ ] Session survives an app restart and a VM reboot (keyring unlocked at GNOME login) *(Morning checklist step 2)*
- [x] Keyring missing/locked: Riff stays usable signed out with a clear message *(Verified in `LinuxSecretServiceVaultTest`, `AccountScreenTest`, and packaged AppImage `env -u DBUS_SESSION_BUS_ADDRESS --smoke-test`)*
- [x] Signed-out streaming still works *(Verified in packaged AppImage at `fd48b534`: `DCYmJDO2_IE` resolved Opus WebM via OkHttp and reached MPRIS `Playing` with advancing position `0.80 s → 1.83 s`)*
- [x] Windows sign-in code unchanged (`git diff` reviewed; only Linux guards and wiring) *(Audited `git diff da1e8930..fd48b534`: `NativeMusicSignInBrowser`, WebView2, DPAPI, `WindowsSyncAnnouncer`, and Windows MSI packaging untouched)*
- [x] Nothing pushed to GitHub; AppImage and README updated on the owner's laptop *(Verified `C:\Volume D\Riff-linux-out\Riff-0.45.0-linux-x64-fd48b534.AppImage` SHA-256 `04441e04f0f7ff97aaa4a10e01c7e5743b07bbc20d49f00a1f20bf545b2cacb7` and `README.md`)*
- [ ] Phone discovers Riff on Linux via Avahi *(VM `avahi-browse -r -t -p _riff._tcp` verified in `6c29598d`; physical Android phone check in Morning checklist step 4)*
- [ ] QR pairing works *(Morning checklist step 4)*
- [ ] Sync + remote work through ufw with the documented rule *(Morning checklist steps 3–4)*
- [x] Windows announcer unchanged *(`WindowsSyncAnnouncer` untouched; Linux selection guarded behind `DesktopOs.isLinux` in `DesktopWifiSyncController.kt`)*

---

## Part 6 — Other features not available on Linux (found 1 December at `da1e8930`)
Checked by reading every `isWindows` branch and Windows-only API in the desktop code. Not all were tested in the VM.

| Feature | Linux state | Evidence | Worth fixing? |
|---|---|---|---|
| **Google sign-in / own library** | Missing | `NativeMusicSignInBrowser` is WebView2-only | This plan |
| **Credential protection** | Weak fallback (machine-id key) | `AccountSessionCoordinator.transformPosix` | Fixed by Phase 1 |
| **Wi-Fi sync / remote with the phone: discovery** | Probably broken: Riff can't announce itself on the network | `sync/SyncAnnouncer.kt` uses Windows mDNS only (`riff_windows.dll`) | Yes if the friend uses Riff on Android: add Linux mDNS (Avahi over D-Bus via dbus-java, or a JVM mDNS library). QR pairing may still work; untested |
| **Automix background song analysis** | Likely never runs: the battery check is Windows-only and fails safe to "on battery saver" | `automix/DownloadAnalysis.kt` `windowsPowerSave()` / `windowsOnMainsPower()` via `kernel32` | Yes, small: read `/sys/class/power_supply` or UPower over D-Bus. Automix still crossfades (owner heard it), but without the pre-analysis transitions may be less precise |
| **Metered network detection** (streaming quality on metered Wi-Fi) | Not detected | `WindowsNetworkCost.kt` | Small: NetworkManager's `Metered` property over D-Bus |
| **In-app updates** | Not available (off on Windows too) | `UpdateEligibilityPolicy` requires Windows | No: the friend replaces the AppImage by hand |
| **Tray icon / close to tray** | Not available | `WindowsTray.kt`; `shouldHideOnClose` needs a ready tray | Low: GNOME has no tray without an extension |
| **Global keyboard shortcuts** | Stubbed | `LinuxGlobalShortcuts`; Wayland forbids them | No: media keys work through MPRIS |
| **Choosing the audio output device** | Implemented, untested with two outputs | `LinuxDefaultOutput` | Test when a second output exists |
| **Windows title bar / resize chrome** | Uses a generic 8 dp resize border; no native snap/edge-tiling handling like `WindowsChrome`'s `WM_NCHITTEST` | `WindowsChrome.undecoratedResizerThicknessFor`, `Main.kt` | Check together with the open GNOME resize/scaling test: drag to top to maximize, Super+Left/Right tiling, double-click title to maximize |
| **Opening Riff a second time** | The second launch exits silently; the running window is **not** brought to the front, and file/URL arguments are not passed on (Windows forwards them to the running instance) | `os/SingleInstance.kt` non-Windows path is a lock file only | Yes, small: forward the launch over a local Unix socket in Riff's data dir and raise the window (MPRIS `Raise` already exists) |
| **Following the system's default output** | Picking a device calls `pactl set-default-sink` (equivalent). Not checked: whether Riff follows when the default changes in GNOME Settings, as it follows Windows | `LinuxDefaultOutput`, `audio/WindowsDefaultOutput.kt` | Test with a second sink (`pactl load-module module-null-sink`) |
| **Keep awake while playing** | Equivalent: `systemd-inhibit --what=idle` | `LinuxPowerAdapter` | Test only |
| **Local file identity** (library survives rename/move) | Equivalent: uses the inode file key | `WindowsFileIdentity.of` | Test only |

---

## Part 7 — Wi-Fi sync and phone remote on Linux (do in the same round)

### What the code does today (`da1e8930`)
- The sync server (`sync/SyncListener.kt`, `sync/DesktopWifiSyncController.kt`) is plain JVM networking on `SYNC_DEFAULT_PORT` and starts on Linux.
- Network announcement is Windows-only: `DesktopWifiSyncController` builds `WindowsSyncAnnouncer()`, whose `register` throws "Windows mDNS is unavailable on this operating system". `SyncListener.startAnnouncementLocked` turns that into `AnnounceState.Failed(reason, connectAddresses, port)`, and the Wi-Fi Sync screen (`ui/screens/WifiSyncStage.kt`) still shows the addresses and the pairing QR code. So **QR/manual pairing probably works; automatic discovery does not.**
- CachyOS enables **ufw** (deny incoming), which blocks the phone's connection to the sync port.
- Never tested on Linux. The VM uses VirtualBox NAT, so a phone on the Wi-Fi can't reach it.

### Plan
1. **Linux announcer.** Add `AvahiSyncAnnouncer : SyncAnnouncer` (Linux-only) that registers the same service type, instance name and TXT records as the Windows announcer (read `WindowsSyncAnnouncer` and the native `rw_mdns_register` for the exact values) through **Avahi's D-Bus API** (`org.freedesktop.Avahi.Server.EntryGroupNew` → `AddService` → `Commit`) using the bundled dbus-java. Unregister on `stop()`/`close()`. If Avahi isn't running, fail the same way as today (QR still shown). Choose it in `DesktopWifiSyncController`'s `announcerFactory` when `DesktopOs.isLinux`. Windows keeps `WindowsSyncAnnouncer`.
2. **Firewall.** Detect whether ufw or firewalld is active (`ufw status` needs root, so instead try a loopback-independent hint: check `systemctl is-active ufw firewalld`). If one is active, show a one-line note on the Wi-Fi Sync screen with the exact command (`sudo ufw allow <port>/tcp`). Never run sudo from Riff. Put the same command in the friend README.
3. **Test setup.** Switch the VM's network to **bridged** (VirtualBox: `VBoxManage modifyvm RiffCachyOS --nic1 bridged --bridgeadapter1 "<Wi-Fi adapter name>"`; ask the owner first, and note that SSH then moves from `127.0.0.1:2222` to the VM's LAN address, so add a second NIC instead if simpler: keep `nic1` NAT for SSH and add `nic2` bridged). Allow the port in the VM's ufw (owner types the sudo password).
4. **Checks with the owner's Android phone (owner operates the phone):** the phone finds the Linux computer without a QR code; QR pairing works; library sync and backup work; the remote controls play/pause/next/volume; the phone reconnects after the VM restarts; behaviour after the VM's IP address changes.
5. **Checklist additions:** tick in Part 5 with evidence: "Phone discovers Riff on Linux via Avahi", "QR pairing works", "Sync + remote work through ufw with the documented rule", "Windows announcer unchanged".

---

## Log
- **1 Dec 2026 (Claude):** Plan written. Nothing implemented.
- **2 Dec 2026 (Overnight run), Phase 1 — Secret Service vault:** Commit `61e8d793` adds `SecretServiceMusicSessionVault` (`desktop/src/main/kotlin/com/musicglass/desktop/os/LinuxSecretServiceVault.kt`) and its Linux D-Bus backend (`desktop/src/linux/kotlin/com/musicglass/desktop/os/LinuxSecretServiceDbus.kt`, neutral non-Linux stub in `desktop/src/nonLinux/kotlin/...`) over the bundled dbus-java 5.2.2. It prefers `dh-ietf1024-sha256-aes128-cbc-pkcs7` encryption (falling back to `plain` only if the daemon rejects DH), unlocks the default (`login`) collection via the Secret Service Prompt API, stores items labelled `Riff — YouTube Music session` with attributes `application=riff`, `scope=<sha256 digest>`, `kind=<kind>` (never raw account IDs), performs one-time migration from legacy `transformPosix` `.dpapi` files and deletes them, and never falls back to files when GNOME Keyring is missing or locked (leaving Riff usable signed out with `"Sign-in needs GNOME Keyring"`). Shared wiring changes in `DesktopAccountRuntime.kt`, `DesktopMusicSession.kt`, `AccountSessionCoordinator.kt`, and `AccountStage.kt` are Linux-guarded; Windows DPAPI and WebView2 paths are unchanged. Verified in the VM: `./gradlew :desktop:test --tests LinuxSecretServiceVaultTest --tests AccountSessionTest --tests AccountScreenTest` passed all unit tests (fake D-Bus Secret Service, DH encryption, plain fallback, locked/missing keyring, legacy POSIX migration), and direct JUnit run with `-Driff.test.realKeyring=true` passed all 6 tests against the live GNOME Keyring (`secret-tool search --all application riff` confirmed the label and attributes without exposing secrets, zero files written to disk, and test item deleted).
- **2 Dec 2026 (Overnight run), Phase 0 + Phase 2 — JCEF Linux sign-in browser:** Spiked JCEF in the CachyOS VM first: `me.friwi:jcefmaven:152.0.6` stalled inside `CefApp.N_Initialize` on Linux, whereas `me.friwi:jcefmaven:141.0.10` (`Chromium 141.0.7390.123`, `jcef-natives-linux-amd64` 135 MB JAR) resolved all system libs via `ldd`, initialized in ~1 s with Chromium userns sandboxing active (no `--no-sandbox`), loaded `https://accounts.google.com/v3/signin/identifier` (HTTP 200, genuine Chrome 141 UA, `navigator.webdriver=false`, Google sign-in form rendered), read cookies via `CefCookieManager`, and returned JS results via `CefMessageRouter`. Commit `a4a7f8ac` implements `LinuxProcessMusicSignInBrowser` (`desktop/src/main/kotlin/com/musicglass/desktop/os/LinuxMusicSignInBrowser.kt`) and its Linux-only isolated JCEF helper process `LinuxJcefSignInHelperMain` (`desktop/src/linux/kotlin/com/musicglass/desktop/os/LinuxJcefSignInHelper.kt`, neutral non-Linux stub in `desktop/src/nonLinux/kotlin/...`). Running JCEF in a short-lived helper JVM (using the bundled `lib/runtime/bin/java` and newline-delimited JSON over private stdin/stdout pipes, never CLI/disk/logs) keeps Compose/Skiko free of native CEF conflicts, releases profile locks cleanly on `stop()` (10 s timeout + forced kill), lets `clearData()` remove `jcef-profile` (`0700`) cleanly, and supports repeated sign-in / account-switch sessions. Fixed `clearOwnedMusicBrowserData` in `MusicSignInBrowser.kt` to use `LinkOption.NOFOLLOW_LINKS` for symlinks (so Chromium's dangling `SingletonCookie`/`SingletonLock` symlinks delete safely inside the owned profile directory; shared change justified by Linux Chromium profile layout, default folder `"webview2-profile"` unchanged for Windows). Wired into `DesktopAccountRuntime.kt` behind `DesktopOs.isLinux` and bundled Linux-only JCEF natives into `lib/app/jcef` via `prepareLinuxJcefNatives` in `desktop/build.gradle.kts`, with all SHA-256 checksums pinned in `gradle/verification-metadata.xml` (Windows MSI untouched). Verified in the VM with strict dependency verification (`./gradlew :desktop:test --tests LinuxMusicSignInBrowserTest --tests AccountScreenTest --tests AccountSessionTest`) plus a 2-round real Chromium 141 E2E loopback test (`-Driff.test.realJcef=true` under Xvfb, 5/5 passed: HttpOnly `SAPISID` + `ytcfg` capture, `authuser`, `stop()`, `clearData()` removing dangling symlinks, and clean second-round reopen). Real interactive Google sign-in by hand is deferred to the Morning checklist per rules.
- **2 Dec 2026 (Overnight run), Part 7 — Wi-Fi sync & Avahi discovery on Linux:** Commit `6c29598d` adds `AvahiSyncAnnouncer` (`desktop/src/main/kotlin/com/musicglass/desktop/sync/LinuxAvahiSyncAnnouncer.kt`) and its Linux system D-Bus backend (`desktop/src/linux/kotlin/com/musicglass/desktop/sync/LinuxAvahiDbus.kt`, neutral non-Linux stub in `desktop/src/nonLinux/kotlin/...`) registering `_riff._tcp` via `org.freedesktop.Avahi.Server.EntryGroupNew` → `AddService` → `Commit` with the exact Windows instance name sanitization and TXT keys (`id`, `v`, `name`), withdrawing on `stop()`/`close()`, and falling back to `AnnounceState.Failed` (QR still shown) if Avahi is unavailable. Wired in `DesktopWifiSyncController` behind `DesktopOs.isLinux` (`WindowsSyncAnnouncer` untouched). Added unprivileged firewall detection (`systemctl is-active --quiet ufw` / `firewalld`, never running sudo) and one-line `sudo ufw allow 47120/tcp` (or `firewall-cmd`) hint on `WifiSyncStage.kt` when active on Linux. Verified in the VM: `LinuxAvahiSyncAnnouncerTest`, `SyncAnnouncerTest`, `WifiSyncUiTest`, `SyncListenerTest`, and `DesktopSyncEndToEndIntegrationTest` all passed, and live Avahi test (`-Driff.test.realAvahi=true`) confirmed `avahi-browse -r -t -p _riff._tcp` resolved the published service, port, and `id`/`v`/`name` TXT records on IPv4/IPv6, detected active `ufw`, and withdrew cleanly on `stop()`. Bridged NIC, `sudo ufw allow`, and physical Android phone pairing/sync/remote checks are deferred to the Morning checklist per rules.
- **2 Dec 2026 (Overnight run), Part 6 — All "Worth fixing" Linux items & verification:** Commit `c29a633f` implements and verifies every approved Part 6 row:
  - **Automix power/mains probe:** Added `LinuxSystemProbes.kt` + Linux system D-Bus `LinuxSystemDbus.kt` (neutral non-Linux stub) reading `org.freedesktop.UPower.PowerProfiles` / `net.hadess.PowerProfiles`, `org.freedesktop.UPower` `OnBattery`, and `/sys/class/power_supply` (`Mains` `online`, `Battery` `status`), wired into `automix/DownloadAnalysis.kt` (`desktopPowerSave()` / `desktopOnMainsPower()`; Windows `kernel32` path unchanged). Live VM probe returned `onMains=true`, `powerSave=false`.
  - **Metered network detection:** Added `org.freedesktop.NetworkManager` `Metered` D-Bus probe (`1`/`3` → metered, `2`/`4` → unmetered, `0` → unknown), wired behind a 1-line `if (DesktopOs.isLinux)` guard in `WindowsNetworkCost.kt` (Windows unchanged). Live VM probe returned `unmetered=true`.
  - **Single-instance launch forwarding & raise:** Extended the non-Windows branch of `os/SingleInstance.kt` with a `0600` Java 21 `StandardProtocolFamily.UNIX` socket (`.riff-instance.sock`) so a second launch forwards empty-arg raise requests and validated file/URL arguments to the running instance (which raises the window and handles the arguments). Windows `Local\RiffSingleInstance` path unchanged.
  - **GNOME title bar double-click maximize:** Added a Linux-guarded double-tap handler on the `TitleBar` drag area in `Main.kt` to toggle maximize/restore.
  - **Keep-awake bug fixed (`LinuxPowerAdapter`):** Live `systemd-inhibit --list` testing uncovered a real process leak in `os/LinuxOsAdapters.kt` (`inhibitor.destroy()` killed only the parent `systemd-inhibit` wrapper, leaving 5 stale `sleep infinity` + inhibitor entries in the VM). Fixed `LinuxPowerAdapter` to terminate descendants before the wrapper with a 500 ms wait + force-kill fallback. Verified live `systemd-inhibit --list` count went `N → N+1 → N` cleanly.
  - **Local file identity & two-sink PipeWire switching:** Verified inode-based `WindowsFileIdentity.of` across file rename and directory move (`LinuxPlatformFeaturesTest`). Verified live two-sink audio output switching in the VM (`-Driff.test.twoSink=true` with `pactl load-module module-null-sink`: `RIFF_TWO_SINK_CHECK orig=alsa_output.pci-0000_00_05.0.analog-stereo sink2Id=74 movedActiveStream=true`, restoring the original default sink and unloading the null sink).
  - All 6 tests in `LinuxPlatformFeaturesTest` + `TitleBarTest` passed in the VM.
- **2 Dec 2026 (Overnight run), Linux provider HTTP engine fix:** While verifying signed-out streaming in the packaged AppImage, both the new build and the earlier `da1e8930` AppImage failed `DesktopProviderProbe` with `io.ktor.utils.io.charsets.TooLongLineException: Line exceeds limit of 8192 bytes` inside Ktor CIO's `HttpParserKt.parseHeaders`. Live `curl -sSI` confirmed YouTube now returns a 13,255–13,725-byte `connection-allowlist-report-only` HTTP response header on `/watch`, `/embed`, and `music.youtube.com/`. Commit `fd48b534` adds a Linux-only `defaultProviderHttpEngine()` seam (`desktop/src/linux/kotlin/com/musicglass/desktop/os/LinuxHttpEngine.kt` using `io.ktor:ktor-client-okhttp:3.6.0`, matching Riff on Android; `desktop/src/nonLinux/...` keeps `CIO.create{}` unchanged for Windows), wires `DesktopProvider.kt` and `DesktopMusicSessionProbe.kt` to it, and pins `com.squareup.okhttp3:okhttp-jvm:5.5.0` (verified SHA-1/SHA-256 against Maven Central) in `gradle/verification-metadata.xml`. With OkHttp on Linux, `DesktopProviderProbe DCYmJDO2_IE` resolved `VISIONOS itag=251 audio/webm opus` (`4,944,258` bytes) in 3.2 s.
- **2 Dec 2026 (Overnight run), Phase 4 — Final clean verification, AppImage packaging & hand-off:** Built cleanly in the VM from committed `fd48b534` (`git status` clean on `linux/cachyos-build` in both `C:\Volume D\Riff-linux` and VM `~/src/riff`; zero commits pushed to GitHub). Strict Gradle verification passed `:desktop-data:test`, `:riff-sync:test`, `:desktop:verifyProviderJvm`, all 11 targeted + full CI `:desktop:test` suites (`DesktopProviderTest`, `AccountSessionTest`, `AccountScreenTest`, `LinuxSecretServiceVaultTest`, `LinuxMusicSignInBrowserTest`, `LinuxAvahiSyncAnnouncerTest`, `SyncAnnouncerTest`, `WifiSyncUiTest`, `LinuxPlatformFeaturesTest`, `StreamLookupDeadlineTest`, `TitleBarTest`), and `:desktop:createDistributable`. Shared `git diff da1e8930..fd48b534` audited: Windows WebView2, DPAPI, `WindowsSyncAnnouncer`, CIO engine, and Windows MSI packaging are untouched. Packaged AppImage checks on `Riff-0.45.0-linux-x64.AppImage` (`349,854,200` bytes / 333.6 MB, SHA-256 `04441e04f0f7ff97aaa4a10e01c7e5743b07bbc20d49f00a1f20bf545b2cacb7`):
  - `--desktop-build-identity`: `RIFF_DESKTOP_IDENTITY 0.45.0 UPDATES_DISABLED CONFIGURATION_ERROR` — PASS.
  - Normal FUSE launch (`--smoke-test` under Xvfb): `RIFF_FIRST_COMPOSE_FRAME` — PASS.
  - `--appimage-extract-and-run` (`--smoke-test` under Xvfb): `RIFF_FIRST_COMPOSE_FRAME` — PASS.
  - Missing D-Bus / missing GNOME Keyring (`env -u DBUS_SESSION_BUS_ADDRESS --smoke-test`): `RIFF_FIRST_COMPOSE_FRAME` — PASS.
  - Extracted `libriff_audio.so` `ldd -r` (verified on identical native lib at `c29a633f`): zero system FFmpeg deps, zero undefined symbols — PASS.
  - Bundled `jlink` runtime launching `LinuxJcefSignInHelperMain` with packaged `usr/lib/app/jcef` (verified at `c29a633f`): emitted `navigation` → `loaded` (`https://accounts.google.com/v3/signin/identifier`) → `closed` — PASS.
  - Live signed-out public streaming playback in the packaged AppImage (`https://music.youtube.com/watch?v=DCYmJDO2_IE` under Xvfb): MPRIS reached `PlaybackStatus=Playing` with advancing position (`797000 µs` → `1827000 µs`) — PASS.
  - Copied to `C:\Volume D\Riff-linux-out\Riff-0.45.0-linux-x64-fd48b534.AppImage` (Windows `Get-FileHash -Algorithm SHA256` matched `04441e04f0f7ff97aaa4a10e01c7e5743b07bbc20d49f00a1f20bf545b2cacb7`) and updated `C:\Volume D\Riff-linux-out\README.md`.

### Morning checklist

Do these in order once you are awake. Everything below requires your hands (Google sign-in, sudo password, VM display/NIC change, Android phone, or ears).

1. **Open the VM window (if headless)**
   - In VirtualBox Manager, right-click **RiffCachyOS → Show** (the VM was left running headlessly with your GNOME session already logged in; no reboot needed yet).
   - Optionally remove stale `systemd-inhibit` processes left over from yesterday's pre-fix build inside the VM terminal:
     ```sh
     pkill -f 'systemd-inhibit --what=idle --who=Riff' || true
     ```

2. **Phase 0 / Phase 3 — Interactive Google sign-in by hand (in the VM GNOME desktop)**
   - Launch the new AppImage from a VM terminal:
     ```sh
     ~/src/riff/desktop/build/riff-installer/Riff-0.45.0-linux-x64.AppImage
     ```
   - Open **Account → Sign in** and sign in to Google by hand in the JCEF Chromium 141 window (click **Continue to Riff** if it pauses on the YouTube Music page).
   - Confirm:
     - Google accepted the JCEF 141 browser (no "This browser or app may not be secure" block).
     - Your library, playlists, liked songs, and history load.
     - In a VM terminal, verify the session is stored ONLY in GNOME Keyring (never as a file on disk, and never printing the secret):
       ```sh
       secret-tool search --all application riff
       ls -la ~/.riff/stable/music-credentials 2>/dev/null || echo "no disk credential files"
       ```
     - Optional write test (only if you want to test a write on your account): like a track, confirm it updates, then unlike it.
     - Close and reopen Riff: confirm you stay signed in.
     - Test switching accounts (if you have a second Google account) and **Sign out**: confirm the keyring item and `jcef-profile` are both gone:
       ```sh
       secret-tool search --all application riff
       ls -la ~/.riff/stable/jcef-profile 2>/dev/null || echo "jcef-profile removed"
       ```
     - Sign back in, then reboot the VM cleanly (`reboot` or GNOME Power Off → start VM, log into GNOME so `login` keyring unlocks) and reopen Riff to verify session survival across a reboot.
     - **If Google blocks JCEF 141:** stop here and tell me; we will try Option B (WebKitGTK) or Option D (phone-to-desktop session transfer).

3. **Part 7 — Add a bridged NIC and allow port 47120 in `ufw`**
   - On Windows (PowerShell), save or shut down the VM cleanly, then add a second bridged NIC (keeping `nic1` NAT for `127.0.0.1:2222` SSH):
     ```powershell
     & "C:\Program Files\Oracle\VirtualBox\VBoxManage.exe" controlvm RiffCachyOS acpipowerbutton
     # Wait until VM is powered off, then:
     & "C:\Program Files\Oracle\VirtualBox\VBoxManage.exe" modifyvm RiffCachyOS --nic2 bridged --bridgeadapter2 "Intel(R) Wi-Fi 6E AX211 160MHz"
     & "C:\Program Files\Oracle\VirtualBox\VBoxManage.exe" startvm RiffCachyOS --type gui
     ```
   - Log into GNOME in the VM, open a terminal, and allow Riff's Wi-Fi sync port in `ufw` (type your sudo password):
     ```sh
     sudo ufw allow 47120/tcp
     sudo ufw status
     ```
   - Check the VM's LAN IP (`ip -4 addr`) and confirm Riff's Wi-Fi Sync screen shows the LAN address and the Avahi announcement is active.

4. **Part 7 — Test Wi-Fi sync and phone remote with your Android phone**
   - On your Android phone (same Wi-Fi network), open Riff → Wi-Fi Sync:
     - Confirm the phone discovers the Linux VM automatically via Avahi (without scanning a QR code).
     - Test QR pairing as well.
     - Run a library sync & backup and confirm it completes through `ufw`.
     - Test the phone remote: play, pause, next, volume.
     - Restart Riff (or reboot the VM) and confirm the phone reconnects; if the VM's LAN IP changes, verify reconnection behaviour.

5. **Part 6 & visual/listening checks in GNOME**
   - Play a local track and a signed-in YouTube Music track and listen by ear (also verify Automix transition and MPRIS controls).
   - Test window chrome in GNOME: double-click the title bar to maximize/restore, drag to top edge to maximize, and `Super+Left`/`Super+Right` tiling.
   - Test single-instance raise: with Riff open behind another window, run `~/src/riff/desktop/build/riff-installer/Riff-0.45.0-linux-x64.AppImage` a second time and verify the running Riff window comes forward.
   - Open GNOME **Settings → Displays**, enable **125% fractional scaling**, and check Riff's layout, text sharpness, glass rendering, and resizing.

6. **Hand off to your friend**
   - Send `C:\Volume D\Riff-linux-out\Riff-0.45.0-linux-x64-fd48b534.AppImage` and `C:\Volume D\Riff-linux-out\README.md` once steps 2–5 look good. Remember to keep `linux/cachyos-build` local and unpushed.

### Owner checks, 2 Dec 2026 (evening, fd48b534 in the VM)

- Google accepted the owner's sign-in in JCEF 141. Signed-in streaming works (`RIFF_STREAM_LOOKUP signedIn=true`, client VISIONOS, itag 140).
- Session storage checked without reading secrets: three unlocked items in the login keyring, no `music-credentials` folder, no cookie names in the journal. The JCEF profile's cookies are `v11` (encrypted with a keyring key).
- Every launch since the first Linux build (1 Dec, 19:51) leaves a small core dump: a short-lived launcher process aborts on exit in `libapplauncher.so` ("pure virtual method called"). Riff itself keeps running. Not fixed.
- To fix: Settings → Devices shows "Windows will ask whether Riff can accept connections…" on Linux.
- Still open: session after a VM restart, sign-out cleanup, phone sync (needs the bridged adapter), look and listen checks.
- 20:15: session survived a clean VM shutdown and restart (signed in, song and position restored).
- 20:21: QR pairing with the owner's phone works over the phone's hotspot (VM nic2 bridged; not used on the laptop's WPA2-Enterprise network). First try was blocked by ufw until `sudo ufw allow 47120/tcp`; the phone had the right address. Paired phone shows "Linked now", "Synced never".
- To fix: the ufw hint on Devices is easy to miss (make it stand out); generic gear icon in the GNOME dock instead of Riff's logo.
- Still open: first sync, remote both ways, Avahi discovery on the phone, sign-out cleanup, look and listen checks.
- Owner: Sync now and the remote in both directions work between the phone and Riff on Linux. nic2 was unplugged afterwards (set to null) so the VM can't join the laptop's campus Wi-Fi.
- Still open: sign-out cleanup, look and listen checks, then the fixes above and a new AppImage.

- Fixes built (130af251, 10d1eb85, local and VM repo only): Linux wording on Devices, a firewall card with the command and a Copy button, and a desktop entry plus icon that the AppImage installs on first start. 25 focused tests pass in the VM (full suite not run); smoke test passes.
- Current AppImage: `C:\Volume D\Riff-linux-out\Riff-0.45.0-linux-x64-10d1eb85.AppImage`, 349,858,296 bytes, SHA-256 `5d28b493a6bc889a2bff5409f199a96b9012f260856da787e12ebcf118696799`. README updated.
- Still open on this build: dock icon by eye (VM was locked), sign-out cleanup (the owner was still signed in when checked).
- 20:34, build 10d1eb85: real sign-out verified. No keyring items, no `jcef-profile`, no cookie names or account name under `~/.riff`. The local library, history and phone pairing are kept by design.
- Lag in the VM: the VM has 3D acceleration off, so OpenGL is Mesa's `llvmpipe` (CPU). Skiko 0.150.2 refuses any adapter named `llvmpipe` or `virgl` on Linux with "Cannot create Linux GL context" and falls back to software drawing. A real GPU isn't on that list, but GPU rendering on Linux is still untested. Check: the friend's log must not contain `[SKIKO] warn: Fallback to next API`.
- 20:39, VM with 3D acceleration on (SVGA3D on the laptop's Iris Xe): Skiko uses OpenGL, no fallback message. Owner: "much smoother than before but still laggy". While playing, the app used about 80-110% of one core, the audio worker 20-35%. 40 samples of the drawing thread: 22 waiting, 18 in Skia/GL native calls (flush 10, draw picture 7, makeCurrent 1), none in Riff's own code. The laptop itself was at 59-94% CPU with about 1.1 GB free. The friend's PC is the real performance test.
- Owner, VM with 3D on: Glass quality Solid is almost as smooth as the Windows app, Frost a little laggy, Full very laggy. README has a tip for the friend; the default is unchanged.
