# Native update bootstrapper

Task 11.5 and owner decision D28 use the existing Zig 0.15.2 Windows C++ toolchain. The stable, signed bootstrapper starts Riff. A signed helper outside the version folders owns installation, activation and rollback. The Kotlin [helper and its tests](../../desktop/src/updateHelper/) define the transaction and journal. [Production report F3 and F4](../../reports/Riff%20Windows%20production%20completion%202026-11-02.md#f3-locked-files-msi-and-compatible-data-rollback) specify the acceptance and signing gates.

## Startup and rollback

The helper takes the per-user, application and channel install lease, rechecks the signed offer and MSI, prepares a compatible data generation, and waits for the owned host and worker to exit by PID and creation time. The MSI stages an immutable payload under the trusted install root at versions/<version>-<artifact digest>. The helper atomically replaces current.pointer in its state directory after staging. The format names both the exact binary directory and the data generation.

The C++ reader opens one bounded file snapshot, rejects a reparse-point record, validates the format and both directory names, and checks the record's SHA-256 using Windows CNG. The digest catches corrupt or torn records. It supplies no publisher authentication. Before launch integration, resolve both names beneath the trusted roots, refuse path escapes or reparse-point hops, and require the matching accepted-install receipt or an in-progress candidate recorded in the journal. Launch the fixed Riff executable by absolute path with the selected data generation and the worker from the same binary folder. Missing or inconsistent state leads to helper recovery or RecoveryRequired. Rollback restores the last accepted binary and data pair and quarantines the candidate. Remote freshness and version floors stay in force.

## Candidate health

Create a fresh, local-only named pipe before each candidate launch. Give the current user SID access through an explicit DACL, reject remote clients, and bind the connection to the launched PID and creation time. Keep the 32-byte random nonce out of command lines and logs. Send it as a one-use challenge through the pipe after checking the peer. The candidate returns it with its generated build and ABI, data generation and storage integrity, controller readiness and a responsive UI loop. A missing audio device on a VM is a capability state. A bad reply, candidate exit or timeout within the initial 30-second window triggers rollback. Retain the previous generation until two healthy starts and release of owned handles. The pipe and process launch are pending integration. The native code in this change reads and validates the pointer. The standalone test builds activation_pointer.cpp and activation_pointer_test.cpp for x86_64-windows-gnu with C++20 and links bcrypt. It takes a disposable pointer-file path.

## Signing and packaging

Build and test the unsigned payload. Authenticode-sign and timestamp Riff's app and worker launchers, native DLLs, bootstrapper and helper before assembling the MSI. Preserve upstream runtime signatures. Sign and verify the assembled MSI and any wrapper. Compute exact size and SHA-256 from the signed installer bytes, then sign the channel metadata with Ed25519 and independently verify both chains. Use test keys on a clean VM. Production publisher identity, timestamp endpoint and signing custody follow D11.

## Side-by-side fixture

WiX 3.11.2.4516 ([MS-RL](https://github.com/wixtoolset/wix3/blob/wix3112rtm/LICENSE.TXT)) built two inert per-user packages from [the isolated fixture](../../desktop/packaging/wix/experiments/side-by-side.wxs). [Read-only MSI table inspection](../../desktop/packaging/wix/experiments/inspect_side_by_side.py) found separate product codes, component GUIDs, HKCU key paths, and version directories under LocalAppData. The packages share an UpgradeCode and have no Upgrade table or RemoveExistingProducts action. Each uninstall row removes only its own version directory. The fixture build and MSI table report are under artifacts/desktop/update-packaging. No package was installed.

The tables support side-by-side registration and staging for the fixture. Clean-VM evidence is still required for install, repair, uninstall, locked files, power interruption, candidate startup and rollback with the real payload. The installer path and automatic updates remain disabled.
