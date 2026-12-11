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

(filled in as steps land)
