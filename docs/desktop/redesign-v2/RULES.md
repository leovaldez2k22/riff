# Riff for Windows redesign (v2): the phone's rules, carried to the desktop

Started 7 December 2026. This replaces the earlier attempt in `../revamp-2026-12-07/` (owner: not satisfied; disregard it).
Every rule below comes from the phone app's code (0.50.0, `app/src/main/java/com/musicglass/personal/`), with the file it comes from. Where a phone rule cannot work on a 1920×1080 window with a mouse, the desktop version says what changes and why.

Mockups are local HTML in this folder, rendered to 1920×1080 PNG with SF Pro Display from `app/src/main/res/font/`. One section at a time; the owner approves each before the next.

## 1. Colour (RiffApp.kt, DesignTokens.kt, PageColour.kt)

| Token | Phone | Desktop |
|---|---|---|
| Ink (ground) | `#000000` | same |
| Raised (surfaces) | `#181A22` | same |
| White (text) | `#F9F8FC` | same |
| Muted (second lines) | `#ADB0BF` | same |
| Pink (anything pressable that is "on") | `#FF5EAC`, or the Riff+ accent | same |
| Round buttons on any page | black at 20 % (`PageColour.button`) | same |
| Empty slot | white at 8 % | same |

- One dark theme only. Text over pictures carries its own shadow (`RiffOverPicture`), never a patch.
- Contrast: 4.5:1 for text, 3:1 for controls, measured on the worst (white) cover (`RiffContrast`).

## 2. Backgrounds (AmbientTheme.kt, HomePage.kt, PageColour.kt)

- **Dark glow** is the default page: black, a top-down wash of the palette's top colour (74 %) into its middle (42 %), gone by 53 % of the height, plus three soft radial glows (top left, top right, upper middle). Twelve palettes, changing every two hours, eased over 1.2 s.
  - Desktop: identical maths, measured against the window. On a 16:9 window the glows are sized from the height, as on the phone, so they stay in the upper part and the lower half is black.
- **Mood tint:** while a mood is chosen, Home takes the colour of the cover in view (`pageTone`, darkened until second lines reach 4.5:1), with a 30 % black fade to the bottom, eased over 500 ms.
- **Artist, album, Encore** pages take their cover's colour (deeper: 8.4:1 on artist pages).
- **Living backdrop** stays in the player only.

## 3. Type (DesignTokens.kt `RiffText`, `RIFF_TYPE_SCALE`)

SF Pro Display everywhere. Phone sizes are multiplied by 0.88; tracking tightens as the size grows.

| Role | Phone (after ×0.88) | Desktop px | Why |
|---|---|---|---|
| Page title (Home, Library…) | 30, bold, −0.8 | 44, bold, −1.2 | the title anchors a much wider page |
| Greeting / mood line | 22 bold | 26 bold | |
| Shelf heading | 22, bold, −0.9 | 24, bold, −0.6 | |
| Row / tile title | 14–15 semibold | 15 semibold | read at arm's length, same as phone |
| Second line | 11.5–13 regular, Muted | 13 regular, Muted | |
| Times and counts | tabular figures | same | |

## 4. Space and size (DesignTokens.kt `RiffSpace`, PageTokens.kt)

The phone's spacing steps are kept: 4 · 6 · 8 · 10 · 12 · 16 · 20 · 34. The desktop only doubles the page edge (phone 20 → desktop 40) and lets rows hold more at once.

- Screen edge 40 (phone 20). Between shelves 34 (`RiffHome.between`). Inside a card 16. Between covers in a row 16.
- A list row with artwork is 60 tall with a 48 cover (`listRow`, `listArtwork`); the desktop keeps that exactly.
- Pressable things: 48 on the phone (touch); 40 on the desktop (pointer), but rows stay 60.
- Corners: artwork 12, card 14, hero 24, pills and fields at half their height (`RiffRadius`). Speed-dial tiles 13. Mix cards 26. Menus and pop-outs 28.

## 5. Glass (RiffKyantTabs.kt, RiffKyantBottomTabs.kt, DesignTokens.kt `RiffMenu`)

- Controls float over the content as glass; content runs under them. Nothing is a solid bar.
- The phone has a floating glass tab bar, a separate round glass Search button beside it, and a floating mini player above them.
  - **Desktop:** the tab bar stands up as a floating glass rail on the left, vertically centred; Search is its own round glass button under the rail (the phone's gap of 8). The mini player floats at the bottom centre of the page.
- The chosen tab is a lighter glass lens inside the bar, 4 in from its edge (`RiffLiquidTabs.pillInset`), magnified 1.2× while held.
- Pop-outs: one neutral grey glass panel (`#2A2C31` at 72 %), 28 corners, a 10 % white hairline rim, rows of 48 led by an icon.
- Dark fades at the top (72 %) and bottom (62 %) of the page so text passing under the glass stays faint but readable (`RiffEdgeFade`).

## 6. Motion (GlassMotion.kt)

Owner, 23 December 2026 (shorter for a pointer and a large window): press 90 ms · selection 160 · screen 220, and a page that leaves is gone in 90 · menu 150 in, 90 out · sheet 240 · player 380 (open 380, close 280) · artwork 180 · page colour 300 · ambient 1200 · list stagger 35 per item, at most 280. A pointer hover on the desktop uses the press timing.

## 7. Content rules (HomePage.kt, HomeShelves.kt)

- Pictures first. Text is only titles, names and short shelf names; no explanations on pages.
- A shelf of songs comes as pages of 4 rows, with Play all on a round dark button. The song playing shows in the row.
- Forgotten favourites are grey until they are the ones looked at.
- A mix is three of its covers fanned on the first cover's colour; the whole card plays it.
- The speed dial is pages of 3×3 square tiles, title on a dark fade at the bottom, a pin on pinned tiles, dots under the pages.
- Riff asks YouTube Music in English and keeps its shelves and moods.
