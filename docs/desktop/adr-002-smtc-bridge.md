# ADR 002: Windows media-session bridge

Accepted for Phase 4 implementation, 8 November 2026. Physical player and screen acceptance remains open.

Use C++/WinRT under the existing Zig 0.15.2 `x86_64-windows-gnu` compiler. No MSVC installation or runtime
was needed. The installed machine has no usable Windows SDK projections, so the pinned Microsoft.Windows.CppWinRT
3.0.260818.1 generator produces headers from installed Windows WinMetadata (SysWOW64 is named explicitly for the x86 generator). The official NuGet archive's
SHA-256 is checked before extraction, the extracted generator is compared to the archive and its Microsoft
Authenticode signature is verified before execution. The recorded hash is our archive pin, not a claim that a
published `.sha512` file was available (that endpoint returned 404). `dependencies.json` records the source and license.
Native build receipts retain metadata hashes, the exact compiler command, package hash and output hash.

Reproduce the spike without opening a visible window or starting audio:

```powershell
python scripts/desktop/build-windows-native.py --spike
```

Output:

```text
SMTC_REJECTED window=message-only hresult=80070057
SMTC_ACQUIRED window=hidden-top-level enabled=0
```

The compile route is `zig c++ -target x86_64-windows-gnu -std=c++20 -O2 -fms-extensions`, with the generated
projection include directory. It links the WinRT activation/string/error API sets, ole32, oleaut32, uuid,
user32, shell32 and advapi32. The complete absolute command is in `spike.exe.build.json`. Raw ABI and MSVC
fallbacks were unnecessary after this first route succeeded.

`GetForWindow` requires a top-level window belonging to the calling process; see the
[Microsoft interop contract](https://learn.microsoft.com/en-us/windows/win32/api/systemmediatransportcontrolsinterop/nf-systemmediatransportcontrolsinterop-isystemmediatransportcontrolsinterop-getforwindow).
The experiment confirms the documented constraint. The production binding uses the Compose frame's HWND;
the acceptance harness owns a hidden top-level window. Tray shell broadcasts also use a hidden top-level
window because message-only windows do not receive broadcast messages. No hidden helper is ever shown or activated.

`riff_windows.dll` exports a C ABI. Session handles are registry IDs, callbacks contain only command, position
and generation primitives, and every session operation checks its creating thread. Kotlin queues all calls on
one `RiffMediaSession` COM MTA owner. Position/duration at this ABI are **milliseconds**, converted to WinRT
100 ns ticks in C++; this deliberately differs from the draft's `Us` argument names. Objects and event handlers
are destroyed before `uninit_apartment`. Callback state is deactivated before revocation and release.
A failed native call closes the binding and publishes a capability failure; it never manufactures playback.

The separate native observer uses GlobalSystemMediaTransportControlsSessionManager, locates the unique test
title, reads its timeline and thumbnail, then sends Play, Next and Seek. Kotlin verifies actual callbacks and
track-generation fences. These are controlled OS component tests, not evidence of an audible player or physical keys.

```powershell
.\gradlew.bat :desktop:windowsPlatformAcceptance -PriffDesktop=true --offline
```

The same no-window harness launches separate JVMs to test named-pipe handoff, Unicode paths, simultaneous cold
launches, killed-owner recovery, malformed messages and independent data directories. The mutex and pipe name
include the actual token SID, Windows session and canonical data-directory digest. Both objects use an explicit
SID-only DACL; the pipe rejects remote clients, and clients verify the server process token SID before writing.
The protocol uses a per-primary 128-bit nonce challenge echoed on the same pipe, then versioned JSON with a UUID request ID. Accepted IDs are retained in a bounded 128-entry replay cache so an acknowledgement retry cannot enqueue twice. The complete frame is at most 64 KiB / 128 arguments, admitting only existing absolute supported audio
files or supported YouTube links. Acceptance is acknowledged only after validated enqueue; remote execution,
account writes and arbitrary CLI switches are not protocol operations. Startup and per-connection waits are bounded.

JDK 21 on this Windows ANSI code page replaces non-ANSI launch arguments before `main`. Riff recovers only a
matching literal argument tail using GetCommandLineW/CommandLineToArgvW. It does not guess expanded @file
contents. This corrects the production entry point as well as the separate-JVM harness; no system locale was changed.
The launcher behavior is documented by [OpenJDK release notes](https://www.oracle.com/java/technologies/javase/24all-relnotes.html)
under JDK-8337506. The Unicode test verifies file existence and the exact received UTF-8 message.

Defaults follow the plan's recommended D5/D6 choices under the owner's Phase 4 implementation authorization:
close means Quit, hide-to-tray is opt-in, and Discord is removed until a real application identity exists. D11
package/channel/signing identity remains deferred; the display name is shared as Riff. APPCOMMAND fallback is
implemented behind `-Driff.windows.appCommandFallback=true`, disabled until physical keyboard acceptance decides
whether it should be kept. Same-source rapid presses remain separate; opposite-source duplicates within 50 ms
are suppressed. No global VK_MEDIA reservation is permitted even when optional shortcuts are enabled.
