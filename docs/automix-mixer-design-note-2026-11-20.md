# Automix mixer: design note (20 November 2026)

For the owner, before any mixer code (the Automix plan's question 10: "Design note first"). It covers fix 4.2 of
[the Automix plan](automix-audit-and-improvement-plan-2026-11-13.md): one output for both songs, so a blend's two
songs are placed against each other by sample count instead of by two players' clocks. The owner chooses a shape; then
a debug prototype measures gate G2 (section 8.3) before anything reaches the app.

## What happens today

Two ExoPlayers, each with its own AudioTrack:

- The **main player** carries everything outside the blend: the media session (through `CastPlayer`, local player
  `shown`), the queue, the notification, Android Auto, Encore, lyrics, the stats panel, and a `LoudnessEnhancer` on its
  audio session.
- The **tail player** is created for each blend. It is first aligned to the main player on the same song (speed nudges,
  within 120 ms). Then the outgoing song moves to it, and the main player seeks to the incoming song.

So the main player never changes, and the outgoing song is the one that moves. The two songs meet as well as two
AudioTracks started separately can. 3.4 measured that on the phone: about ±45 ms from blend to blend, and the
learned lead cannot reduce it.

## What any shape must solve

A seek on an ExoPlayer flushes its AudioTrack and its audio stages, so nothing comes out of that player until the new
place decodes. On the phone that took a median of 186 ms (files) and 244 ms (cache) in fix 0.1. Whichever player the
mix runs through must therefore not seek during a blend. Otherwise both songs stop for about a fifth of a second in the
middle of the blend.

## Three shapes

### A. The plan as written: deck B in the main player's chain, main player fixed

Deck B (the tail, outgoing song) renders into a ring. A `DeckMixProcessor` at the head of the main player's chain adds
its frames.

- **Fails on the rule above:** at the handover the main player seeks to the incoming song. That flushes the mix, and the
  outgoing song stops for about 200 ms mid-blend.
- It works only if the main player never seeks during a blend, which is shape B.

### B. Role swap: the incoming song on deck B, then the session moves to it

The main player keeps the outgoing song to its end, while deck B decodes the incoming one into a ring that the main
player's chain adds in. When the blend ends, deck B becomes the main player.

- **The swap is the problem.** Deck B has to leave the ring for its own AudioTrack exactly where the main player's
  output runs out. Starting a new AudioTrack on a given sample is the two-player problem again (the ±45 ms).
- Every holder of the player must follow the swap:
  - `MediaLibrarySession` (`setPlayer`);
  - `CastPlayer`, which is built once around `shown`;
  - the queue, which must be copied to deck B;
  - `AudioTransitionCoordinator`, Encore, lyrics, the stats panel and the `LoudnessEnhancer`.
- Gate G2 lists "session, notification and queue unchanged through 50 role swaps" because this is the risky part.

### C. The main player fixed, its output never flushed during a blend (recommended)

The main player's audio sink becomes a thin wrapper around today's `DefaultAudioSink`.

- **Outside a blend** it passes everything through unchanged.
- **During a blend:**
  - Deck B (the tail, outgoing song, as today) decodes into a ring that records each frame's place in its song. It is
    throttled by how full the ring is, so it runs no faster than it is used.
  - The wrapper writes to the one AudioTrack the sum of the main player's frames and deck B's, under the blend's lanes
    (3.1) and one limiter.
  - When the main player seeks to the incoming song, the wrapper flushes the main player's stages but **not the
    AudioTrack**. It keeps the track fed from deck B's ring, with the main player's part silent.
  - The incoming song's first frame is placed at its planned output frame. 3.4's early start becomes exact, and there
    is no lead to learn.
- The wrapper reports the main player's position from its own frame count. So the seek, the meeting and the reported
  places come from one clock.
- **Unchanged:** the session, queue, notification, Cast, Android Auto, Encore, lyrics and the main player's
  `LoudnessEnhancer`. There is nothing to swap.
- **Hard parts, for the prototype to settle:**
  1. **Feeding the track while the main player seeks.** Media3 calls the sink only from the playback thread. If it does
     not call often enough while buffering, the wrapper needs its own feeder under one lock.
  2. **Media3's continuity check.** The wrapper must give the inner sink one unbroken timeline across the main player's
     seek, while the main player itself sees an ordinary seek.
  3. **Pause, skip or stop during a blend.** Both songs stop at once. This is simpler than today's two players, but it
     is new code on the path every song plays through.
  4. **Deck B's ring running dry.** If the ring empties (a stall on a stream), deck B goes silent and the blend falls
     back to a plain fade. This is 4.2's planned test.

### Comparison

| | A | B | C |
|---|---|---|---|
| Gap mid-blend | ~200 ms at the handover | none | none |
| Songs placed by | sample count, until the seek breaks it | sample count, until the swap | sample count throughout |
| Session, Cast, Auto, queue | unchanged | moved each blend | unchanged |
| New code on every song's path | small | small | the wrapper (pass-through outside blends) |
| Fits G2 as written | no | yes, the swap is the risk | yes; "50 role swaps" becomes "50 blends with nothing changed" |

## Recommendation

**C.** It is the only shape without a gap and without a swap. It keeps everything that holds the main player as it
is, and it keeps today's roles (the outgoing song moves to deck B). The cost is a wrapper on the path every song plays
through, so the prototype stays in debug builds until G2's measures pass:

- click alignment within 2 ms over 10 minutes;
- no underrun of deck B's ring in 30 minutes with the phone warm;
- no level step over 0.5 dB at the handover;
- 50 blends with the session, notification and queue unchanged.

Size: Kotlin only, in `main`, both editions, no library.

## Where this stands against G1

G1 asks whether two free players are good enough for assisted beat-matching. It needs measure 1 (the AudioTrack
timestamps), checked once against measure 2 (a recording of the phone).

- `TwoPlayerTimingDeviceTest` (debug, test code only) gives measure 1 and measure 3's steering, and has a mode
  (`-e seeks true`) for 3.4's question: whether the ±45 ms is real or only the reported places.
- `scripts/automix/loopback_offset.py` reads a recording against its log.

Both wait for the phone. If G1 fails and G2 passes, stage 3 goes straight to C (section 8.3).

## For the owner

1. Shape C, B, or neither for now?
2. For measure 2, a recording of the phone while the test plays. Either works:
   - **Cable:** a USB-C to 3.5 mm adapter into the PC's line or mic input.
   - **Microphone:** the laptop's microphone next to the phone's speaker. The two players' clicks differ in pitch, so one
     microphone is enough.

   Either way the phone has to play at a volume above 0. Only you set that; the test refuses to play unless it is 0 and
   muted, or you have asked for sound.
