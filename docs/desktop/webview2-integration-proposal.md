# WebView2 integration proposal for Steps 15–20

Prepared 13 November 2026. **Approved by the owner 13 November 2026** for the pinned SDK download, verification and static native integration. Implementation and live acceptance remain pending. ADR-003 already selects inside-Riff Music sign-in; it explicitly reserves the concrete SDK/runtime approval. This proposal introduces no live sign-in or screen check.

## Proposed integration

Use Microsoft's native Microsoft.Web.WebView2 SDK **1.0.3650.58**, fetched once for development from `https://api.nuget.org/v3-flatcontainer/microsoft.web.webview2/1.0.3650.58/microsoft.web.webview2.1.0.3650.58.nupkg`. This is a pinned published stable SDK, not a claim to be the newest release. Use its native Win32 headers and x64 static loader library in the existing Windows-native bridge, invoked from Kotlin through the existing JNA dependency. No third-party Kotlin browser wrapper, new Gradle runtime dependency or separately shipped managed .NET runtime.

The SDK is under Microsoft's WebView2 license, not the AutoEq MIT license. Preserve package license/notice and document shipped loader code in NOTICE/SBOM. After owner approval and before using the package, verify its official package identity/signature where tooling supports it, record the archive SHA-256 and selected native-file hashes, and make the build reject changed bytes. An unverified package is not accepted merely because a download succeeded.

Require the **already-installed Evergreen WebView2 Runtime**. Detect availability without creating a browser. Do not install, download, update or bundle a Runtime in this work. If absent, display an honest unavailable state; actual runtime provisioning and distribution remain separate owner/installer work. No new installer/update host is added by Riff. Edge Stable is not a supported replacement for the Runtime.

Native acquisition runs on an owned STA/message-pump thread and uses a Riff-only user-data folder. The sign-in page is created only on the owner's explicit UI action; unattended tests use fakes and never instantiate it. Never borrow Chrome/Edge profiles, spoof the user agent or bypass a provider refusal. Bound candidate cookies/visitor/data-sync/account index; verify the candidate with the existing isolated provider before committing a Music identity. Secrets travel neither via command lines nor environment/receipts/logs. Disable arbitrary page-to-native messaging and reject external/non-HTTPS navigation or popups unless explicitly handled by the sign-in policy. The exact Google login-resource origins must follow Android's existing flow and be recorded before enabling the real surface.

On cancellation/sign-out close the browser/controller and clear owned browser state as well as the DPAPI session; preserve account-local music/history. Cookie rotation remains fenced by owner, generation and revision. Steps 15–19 implement typed session storage/provider/worker delivery with fakes; real Google acceptance and account-only playback remain unproven until the owner's separately authorized session.

## Already-recorded owner choices

13 November: retain the old read-only OAuth code **disabled**, rather than offering it as Music sign-in. D8 permits account-write features, implemented and tested with fake providers only; a real account write still requires the owner's approval for that specific action at that time.

## Approval granted

The owner approved the pinned Microsoft SDK download from api.nuget.org, its license and static native loader integration, using only the existing Evergreen Runtime. Screen, credential entry, real-account writes and runtime installation remain held.

## Primary references checked 13 November 2026

- [Microsoft-owned NuGet SDK 1.0.3650.58](https://www.nuget.org/packages/Microsoft.Web.WebView2/1.0.3650.58)
- [Runtime distribution and loader requirements](https://learn.microsoft.com/en-us/microsoft-edge/webview2/concepts/distribution)
- [Required STA thread/message pump](https://learn.microsoft.com/en-us/microsoft-edge/webview2/concepts/threading-model)

These establish interfaces and deployment requirements, not successful Riff/Google compatibility. At approval time no package had been downloaded; subsequent artifact verification is recorded in the integration status/dependency manifest.

## Verified artifact and approved packaging correction — 13 November 2026

Downloaded the approved archive: 8,965,153 bytes; SHA-256 `911a472128c82ac8baa0c486c23342cc9dd6e7dc50d754e676726642ca065c60`. Exact unsigned-ZIP hash matches the signed NuGet SHA-256 content. The primary Microsoft Corporation CMS signature and RFC3161 timestamp (2025-12-01 09:38:26 UTC) verify; code-signing/timestamp chains build against Windows roots offline, without a revocation query. The x64 loader DLL separately has Valid Microsoft Authenticode. The package's actual LICENSE.txt is Microsoft's BSD-three-clause text; preserve it unchanged. No .NET SDK/NuGet CLI was installed for verification.

Five build approaches found that the static MSVC library cannot link cleanly with the existing Zig/MinGW toolchain (first a missing EventToken declaration/default-library directives, then required MSVC security, initialization and C++ runtime ABI symbols). No security checks or CFG functions were stubbed. **The owner approved shipping the signed x64 WebView2Loader.dll from this exact SDK instead.** No additional SDK, compiler, runtime installation or host is required. The deployment proposal above is superseded only as to static versus dynamic loader packaging. Pin the DLL SHA-256 `8427b1fc58ec707813e5c0a51eb5d69397bb333250a7b891be4d3b123f1e0f1c` (160,320 bytes), load it by absolute owned path and restrict its dependent-DLL search to its own/system directory. Prototype files remain ignored build artifacts, not release code.
