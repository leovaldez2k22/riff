# Desktop state split, 11 December 2026

Owner, 11 December 2026: "Start the state split", after the profile in
[perf-profile-2026-12-11.md](perf-profile-2026-12-11.md) showed that one change to any of `HostSnapshot`'s 205 fields
reruns 189 (Home) to 492 (Settings) composables, whatever the field.

## Where the cost is, and so where the split goes

The cost is on the reading side. The window collects the whole snapshot and passes it down as a plain value: every
composable that takes it, or a lambda that captures it, reruns on each emission. The writing side (about 400
`snapshot.copy(...)` sites) costs 2-9 µs per change (copy and compare), which is not where the time goes.

So the split is made where the snapshot is read: the window passes a `State<HostSnapshot>`, never the value, and each
region reads its own slice through `derivedStateOf` (`rememberSlice`), which reruns that region only when its slice
changes. This gives every area its own subscription, as one stream per area would, without moving the 400 writers.
Moving the writers into separate flows stays possible later, area by area, behind the same slices; nothing measured
calls for it now.

## Steps (each its own commit, measured with `StateFanOutMeasurement`)

1. `rememberSlice` and a `State` overload of `DesktopWorkspace`; the frame (rail, search, back button, banner, page
   host, blend layer, dock, mini player) reads slices. `RouteHost` takes the `State` and gives each page its own; a
   hidden kept page still holds its last state until its own content changes.
2. Each page's branch reads only its page's slice (Settings first: it rebuilt all 492 composables).
3. `main()` passes the `State` and reads slices for the theme, window and notices.

The old `HostSnapshot` overloads stay for tests and galleries.

## Log

Measured with `StateFanOutMeasurement` (composables rerun per change of a field the open page does not show; the kept
sections are built before measuring).

| Step | Home | Library | Settings |
|---|---|---|---|
| Before (be519248) | 189 | 202 | 492 |
| 1: frame reads slices (a9d72278) | 15 | 28 | 325 |
| 2: each page reads its own fields | 6 | 6 | 6 |

After step 2 the 6 left are the player-bar layer (`WorkspaceDockLayer`), which still reads the whole state. A change a
page does show still reruns that page: the cache size reruns all of Settings (318), because Settings builds one
`DesktopSettings` for the whole page. A hidden kept section takes a change to its own content, as designed: a new
Podcasts feed rebuilds the hidden Podcasts page (1,005 with this test's 8 x 14 feed), a new radio category the Radio page
(158).

Album, artist, now-playing and video pages still follow every change (`HostSlice(..., null)`): they hand the whole state
to a helper (`collectionScreenState`, `nowPlayingState`, `EpisodePlayerRedesign`), as before.
