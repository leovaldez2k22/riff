# Riff Windows bridge

Build with `python scripts/desktop/build-windows-native.py`; run the hidden-window/no-audio OS component
acceptance with `:desktop:windowsPlatformAcceptance -PriffDesktop=true`. See
[ADR 002](../../docs/desktop/adr-002-smtc-bridge.md) for toolchain provenance and acceptance boundaries.

C ABI exports use the cdecl calling convention. Status values are HRESULTs (nonnegative succeeds), except
`rw_instance_poll` (message byte count or zero) and `rw_instance_forward` (1 acknowledged, 0 retry, negative
rejected/error). Session IDs are not OS handles. All session calls must remain on their creating COM thread.

- `rw_session_create(uint64 hwnd, callback(int32 command,int64 valueMs,int64 generation), uint64* session)`
- `rw_session_publish(session,title,artist,album,durationMs,positionMs,status,canSeek,canNext,canPrevious,generation)`
- `rw_session_set_modes(session,shuffle,repeat)`: shuffle 0 or 1; repeat 0 none, 1 track, 2 list.
- `rw_session_set_art(session,localPath,generation)`; a stale generation returns S_FALSE without changing art.
- `rw_session_close(session)`; disables, revokes and destroys COM objects before uninitializing its apartment.
- `rw_session_count()` and `rw_handle_count()` expose real registry/process counts for acceptance.
- `rw_instance_acquire(scope,uint64* instance)` returns S_FALSE if a primary already exists.
- `rw_instance_poll(instance,buffer,65536)` / `rw_instance_reply(instance,accepted)` stay on one polling owner.
- `rw_instance_forward(scope,bytes,size)` uses bounded nonblocking waits; `rw_instance_close(instance)` closes OS objects.

Media commands: Play 1, Pause 2, Next 4, Previous 5, Stop 6, Seek 7, Shuffle 8 (value 0/1), Repeat 9 (value 0 none, 1 track, 2 list). Media status: Stopped 0, Paused 1,
Playing 2, Changing 3. Text is UTF-16, bounded to 16,384 code units; art is an existing local file, at most 16 MiB.
Instance frames carry a 16-byte per-primary nonce challenge followed by at most 65,520 JSON bytes, with UUID request IDs deduplicated after accepted enqueue.
The native bridge accepts no provider URL and starts no audio. `observer.cpp` is a separate test executable and
is never copied into the release image. Microsoft projection license is in `licenses/CPPWINRT-MIT.txt` at repository root.
