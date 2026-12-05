# Cleanup plan, 3 December 2026

Status: **plan only, nothing here has been deleted.** Sizes were measured on 3 December. The C: drive has 137 GB free of 475 GB.

| Part | What | Frees | When |
|---|---|---|---|
| A | Leftovers from finished releases and tests | about 13 GB | Now |
| B | Linux VM, its installer and VirtualBox | about 22 GB | After the friend confirms Riff works |
| C | Optional | up to about 5 GB | Only if space is needed |

## Part A: safe now (about 13 GB)

| # | Item | Size | Why it is safe |
|---|---|---|---|
| A1 | `C:\Volume D\Riff-0.45.0` (the second checkout used to build 0.45.0) | 3.2 GB | Clean. Its branch and tag `v0.45.0` are on GitHub, and its font file is also in `Riff\local-fonts`. Its test evidence (0.15 GB) moves to `Riff\artifacts\quality` first. |
| A2 | Saved quick-start states of the two test emulators (`.toolchain\avd\*\snapshots`) | 6.4 GB | The emulators stay and start from cold instead. A saved state may be written again after the next run. |
| A3 | `artifacts\release\0.45.0-rc2` | 0.5 GB | Its installer and source zip were replaced. Its APKs are identical to the published ones. |
| A4 | In `artifacts\release\0.45.0-rc1`: the MSI, source zip and two APKs only | 0.5 GB | The same reasons as A3. **The two mapping files stay**: they decode 0.45.0 crash reports and are the saved copy. The dependency and licence lists stay too. |
| A5 | Old test evidence in `artifacts\quality`: the 29 and 30 November folders (`349d08b3`, `72ca69eb`, `3495eb89`, `b59a9730`), and the copied `app.apk` and `test.apk` files in `455808ff` | about 1.5 GB | Those runs are finished and their results are in the docs. The `lanes` folder, the 81ae3627 release evidence and the reports in `455808ff` stay. |
| A6 | Build leftovers in Windows' Temp folder (`robolectric-*`, `riff-mix-host-*`, `riff-search-*`, `jpk`, `kotlin-*`) | 0.9 GB | Temporary files left by finished builds and tests. |
| A7 | Local branches `phone-0.45.0-rc1`, `-rc2`, `-rc3` | none | All three are on GitHub, and stay there. Tidying only. |

**The main hazard is in A1.** `Riff-0.45.0\.toolchain` is a link to the real `Riff\.toolchain`. Deleting the folder carelessly could delete the Android SDK, emulators and build tools. The link must be removed on its own first, and the real folder checked, before anything else in there is touched.

**Order**
1. Check that no build, test or emulator is running, and that no other AI session is building in `C:\Volume D\Riff`.
2. A1: move the evidence, remove the link only (`cmd /c rmdir`, without `/s`), confirm that `Riff\.toolchain` is still about 39 GB, then run `git worktree remove`.
3. A2 to A6: list the exact paths, then delete them.
4. A7: `git branch -d`, after A1. If Git refuses, stop and check instead of forcing it.
5. Check: `git status` is unchanged, the published 0.45.0 files still match their checksums, an offline compile of the phone and desktop apps passes, and one emulator starts.

## Part B: the VM and VirtualBox (about 22 GB)

| # | Item | Size |
|---|---|---|
| B1 | VM `RiffCachyOS` (`C:\Users\KIIT0001\VMs\RiffCachyOS`) | 18.9 GB |
| B2 | CachyOS installer (`C:\Users\KIIT0001\VMs\iso`) | 3.2 GB |
| B3 | VirtualBox 7.2.22 and its virtual network adapter | 0.25 GB |
| B4 | VirtualBox's settings folder (`~\.VirtualBox`) and the VM's SSH key (`~\.ssh\riff_cachyos_vm` and `.pub`) | tiny |

**Wait for the friend.** The VM is the only place here that can build and test the Linux app. If the friend reports a bug after it is gone, fixing it means downloading CachyOS again, reinstalling it and setting up the build tools. Steps are in `reports/linux-cachyos-handoff.md`. Using the VM at full speed also means turning Windows' protections off again, so it is of little use while they are on.

**Before deleting**
1. **Back up the Linux code.** The 10 commits on `linux/cachyos-build` are not on GitHub. Once the VM is gone, this laptop has the only copy. Save the branch as one file (`git bundle`) in `C:\Volume D\Riff-linux-out`, verify it, and copy it somewhere off the laptop. Nothing is pushed to GitHub.
2. **Check the VM for work that was never copied out.** This has not been checked since it was shut down, because it needs the VM to start. If it will not start with Windows' protections on, the fallback is to compare the laptop branch with the commit that built the current AppImage. Both are `10d1eb85`, so the shipped code is safe either way.

**Order**
1. Delete the VM through VirtualBox, so its disk and registration go together.
2. Delete the installer file and the empty `VMs` folder.
3. Uninstall VirtualBox from Settings > Apps. Windows asks for permission, and the owner clicks Yes.
4. Delete the settings folder and the SSH key, and remove the VM's lines from `known_hosts`.
5. Restart, then check that the VirtualBox network adapter is gone and Wi-Fi works.

**Two other VMs are listed in VirtualBox: `wcn` and `Mininet-VM 1`.** They are not part of Riff. Their files are no longer where VirtualBox expects them, so removing VirtualBox deletes nothing of theirs. If VirtualBox is still needed for coursework, skip B3 and keep `~\.VirtualBox`.

## Part C: optional

| Item | Size | Trade-off |
|---|---|---|
| Build folders in `Riff` (`app\build`, `desktop\build`, `build`, `.gradle`) | 4.1 GB | Comes back with the next build, which will be slow. Not worth it while 0.46.0 is being worked on. |
| `.toolchain\beat-this` | 0.9 GB | Needed only to re-mark songs or re-export the Automix beat model. The apps carry their own copy of the model. Reinstalling needs a download. |
| `C:\Volume D\Riff-linux` (the Linux checkout) | 0.2 GB | Remove it only with Part B. The branch itself stays. |
| `Riff\tmp` and `C:\Volume D\rc10-build.log` | 0.03 GB | Old logs. `tmp` is mentioned in one document, so check that first. |

## Keep

- **All source, docs, `output` and `reports`**, including files not yet in Git: the Encore prototypes, the 0.46.0 list and the artist page pictures exist only on this laptop.
- **Every mapping file** in `artifacts\release`, 0.10.0 to 0.45.0. Crash reports from those versions cannot be read without them.
- **`artifacts\release\0.45.0-rc3`**, the exact published files, and `0.40.0-final`.
- **`artifacts\automix`** (2.6 GB): the 50-song test set and the listening renders. They are not in Git and would be hard to recreate.
- **`artifacts\phone-backup`**: two old copies of the owner's installed app.
- **`.toolchain`**, apart from A2 and the optional item above: SDK, emulators, Java, Gradle and the Windows audio tools. Every build and release check needs them.
- **`C:\Users\KIIT0001\.gradle`** (1.1 GB): looks like a duplicate, but it has twice repaired the project's build cache.
- **`Riff\local-fonts`**: without it, builds silently use a different font.
- **`%LOCALAPPDATA%\Riff App` and `%LOCALAPPDATA%\Riff`**: the installed app and its data.
- **The AppImage and `README.md`** in `Riff-linux-out`.

## Not Riff, but the biggest item found

Google Drive's local folder (`%LOCALAPPDATA%\Google\DriveFS`) holds **56.7 GB**. Never delete it by hand, because it can hold files that have not uploaded yet. In Google Drive, first check that syncing has finished. Then look for large folders marked "Available offline", or a setting that mirrors files instead of streaming them.
