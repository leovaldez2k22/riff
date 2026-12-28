# Riff 1.0: playlists from links, and widgets on Samsung's blurred home screen

26 December 2026, branch `feature/riff-1.0`, full Riff only. Points 1 and 2 of the last checklist for 1.0. No test build was made (owner).

## A playlist from a link

**Ways in:** Library › New playlist › "From a YouTube link", and Phone playlists › "From a YouTube link". The page is `Route.PlaylistLink`; Riff Lite has neither.

- **Links:** playlist and album links of YouTube and YouTube Music, also a link to a song that plays inside a playlist, and an address without `https://`. A mix has no end and is refused with a sentence that says so. The clipboard is read only on a tap on Paste.
- **Reading:** through Watch's reader (`WatchCatalog.playlist`), with YouTube's hidden videos asked for too, so that private and deleted ones are counted ("3 videos are private or deleted and stay out"). At most 5,000, which is what one YouTube playlist holds. A page that does not come is an error, never a shorter playlist.
- **Review:** name, songs with covers, each can be left out. It works signed out.
- **Saving:** needs signing in. A **private playlist of the user's own** (owner: "Own copy"), 50 songs per request, repeats kept. The playlist is made once; when YouTube does not answer a request, Riff reads what is in the new playlist before it sends more, so no song lands there twice. "Carry on" goes on where it stopped. The copy goes on when the page is left, and stops if the account changes.

Code: `PlaylistLink.kt` (links, reading, copying, state), `PlaylistLinkPage.kt`. `WatchActs` has a new `allowed`, since Listen's playlists never waited for Watch's own switch.

**Not proven:** saving was tried only against made-up answers. It has never run on a real account; that needs the owner's go-ahead.
**If the making of the playlist itself goes unanswered,** Riff cannot know whether it exists: it says that YouTube did not confirm, and saving again could leave a second one of that name.

## Widgets that let the blur through

One UI 7 blurs the wallpaper behind a widget when three things are true. Samsung does not document them; they come from [a public demo](https://github.com/thatjoshguy67/blur-widget-demo) (MIT):

1. the outermost view has the id `@android:id/background` and a background that is neither solid nor clear;
2. the provider file says `widgetStyle="colorful"`;
3. it names its sizes in `widgetSize`.

So every widget's root has Android's own id now (both editions; no change to look), the full Riff has its own copies of the provider files with the two attributes (`app/src/plus/res/xml`; `GlassWidgetsTest` holds them equal to the shared ones otherwise), and `GlassWidgets.on` turns the glass on only with Samsung's home screen on Android 15 or newer. Everywhere else widgets keep their solid colour.

The cover's colour covers 62 %, over a thin dark veil. A colour that would leave the words below 4.5 to 1 over a white wallpaper is darkened first (`WidgetGlass.tone`). The two Watch lists have one deeper glass. Ring stays as it is: it is round and has no ground.

**Not proven:** the blur itself. It needs a real Galaxy with One UI 7 or newer, for example through Samsung's Remote Test Lab. The reply on GitHub is the owner's to approve.

## Checks

Focused only; full checks wait until every feature is final (owner).

- Full Riff: 240 tests of links, playlists, widgets, navigation and Watch's lists, then 65 again after the last changes; no failure left. `EditionBuildTest` fails under the side-by-side test build, whose package name differs, and passes without it.
- Riff Lite: widgets, navigation, playlists and edition pass (130 fresh together with the full Riff's `EditionBuildTest`). Static checks: 0 findings.
- Emulator (Android 12, signed out): a YouTube Music playlist and an ordinary one of 182 songs over several pages were read; leaving a song out counts right; a mix, a missing playlist and plain words each say what is wrong. Player, Speed dial and Encore on its home screen look as before.
- Drawn in a test as on a Samsung, over pure white: the wallpaper shows through all but Ring, and the words can be read.
