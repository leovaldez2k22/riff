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

### Step 3: the running app (11 December 2026)

The offscreen measurement cannot see what the window does after start, so `:desktop:run -PriffRecomposeLog` (3e5dffbb)
counts the composables Riff runs every five seconds and which snapshot fields changed. Composables run in the first
50 s after start, warm launches of the developer's profile:

| Launch | Composables run |
|---|---|
| After step 2 | 63,066 |
| Row ramp as a `State` (6b257859) | 54,916 |
| Catalog local not static (283b1da4) | 60,045 (noise; the storm was elsewhere) |
| Workspace lambda remembered and skippable in `RiffPlayerHost` (f9747609) | 38,561 |
| Scan reports at most every 250 ms (fc3651b6) | 22,124 |

The storm was 20-30 s after start: the library scan published each file as a new snapshot (about 40 a second); each
reran `main`'s window scopes, which gave `RiffPlayerHost` a new workspace lambda, which rebuilt the workspace and the
four kept pages (about 400 page frames in 5 s). After the fixes no page frame reruns in that window, and from 35 s on
the app runs nothing at rest.

Left from step 3: `main` still reads the whole snapshot, so its own window scopes (theme, title bar, overlays: about 75
composables) rerun on any change. With the storms gone that is a few times a second at most during start and
nothing at rest; slicing it is the next step if a later profile shows it.
