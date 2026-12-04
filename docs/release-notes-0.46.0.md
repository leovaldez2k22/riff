# Riff 0.46.0 (version code 39) — draft, not published

**Android 11 or later**, 64-bit ARM phones. Riff and Riff+ use the same certificate as 0.20.0 to 0.45.0 and update 0.45.0 in place: downloads, the queue, history, pins, settings and placed widgets are kept. Riff for Windows is not part of this version.

## Pages made of covers

- **Home** greets you by the time of day and takes its colour from the cover in front of the shelf you are looking at. Moods have a sheet of their own with covers. Speed dial is as it was.
- **Library** is a field of covers you can drag in every direction, or a list. History, Downloads, On this phone and Encore are always in view.
- **Search** has its field at the bottom, under the thumb. The best match is a large cover that grows, and recent finds keep their pictures.
- **Artist pages** show the songs, then the records as a shelf: the one in front opens with its songs. **See all** is a field of covers or a wall of posters.
- **Radio** is a building: every station on air is a lit window. A station has its own room with **Listen** and **Watch**, and the ones you keep are on the top floor. Listening no longer loads the picture at full size: about 60 MB an hour signed in and about 250 MB signed out, when it could be almost 3 GB before.
- **Podcasts** have their own page and player: the episode's pictures are its seek bar, with chapters, 15 and 30 second steps and speed. Riff remembers where you stopped in each episode.

## Your listening

- **Encore** has a new page. Everything you played lies in a heap of covers, each as large as the time you spent with it: pick them up, throw them, tilt the phone. Below are your days, a clock you turn, facts, top lists, a calendar of covers and coins to collect.
- **Toybox**, the story of your year, is on Home and Encore from 1 December to 31 January: small scenes to watch, push and share, made of what you played. For 2026 it tells your time since October, when Riff began to count.

## Queue, player and widgets

- **The queue** shows the next songs largest, each with the time it starts. Hold a song or its handle to move it, swipe to remove it, with Undo.
- **Eight widgets** in the colour of the song: Small, Bar, Cover, Player, Up next, Ring, Speed dial and Encore. Widgets you placed earlier stay where they are and get the new look. Their buttons work while Riff is closed.
- New icons in the player for headphones, earphones, laptops, TVs and other outputs, with their names.
- The update notice is a small window on Home, with **Later** and **Skip this version**.

## Fixes

- On some phones with Android 11, pausing or selecting songs could close Riff: their vibration motor said it could do something that it cannot. This was in 0.45.0 as well.
- Songs that a label had also put into a podcast are songs again: they count in Encore, and their playlists play as music.
- **See all** on an artist's page no longer closes Riff when YouTube lists a record twice. The On device page had the same fault.
- **Android 12:** glass no longer keeps showing the page you were on before.
- The notification shows the next song's cover with its title, sharper and without black bars, and a download's cover offline.
- Riff no longer closes when it is opened after a widget started it.
- Live stations start at the live moment; they could start hours behind.
- Live stations no longer fail at random with "could not be reached". YouTube hands out its player in two builds, and Riff could read only one of them. This was in 0.45.0 as well.
- Phones older than Android 13 showed a speaker as the icon for themselves.

## Known limits

- Checked on one phone, signed out; signed-in pages with real data still need a look: see the [plan's log](implementation-plan-0.46.0-2026-12-04.md) for what each part still needs.
- The notification that kept the old cover on one Android 12 phone could not be made to happen here, so that fix is not proven.
- The limits listed for [0.45.0](release-notes-0.45.0.md) still apply, except where this page changes them.
