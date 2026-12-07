# Riff for Windows redesign v2: implementation log

Branch: `desktop/redesign-v2-impl` (cut from `desktop/0.50.0` at `b20018ec`).
Owner decisions G1–G8: defaults accepted (7 December 2026).

### T0.1 Mockup render verification (2026-12-07)
Rendered all 77 locked mockup states with headless Edge (`--headless=new --disable-gpu --hide-scrollbars --force-device-scale-factor=1 --window-size=1920,1080 --virtual-time-budget=3000`) into `artifacts/desktop/redesign-v2/mock/` and compared against the committed PNGs in `docs/desktop/redesign-v2/`:
- 77 / 77 identical dimensions (1920 × 1080)
- 76 / 77 pixel-for-pixel identical (MAD = 0.0000, max channel diff = 0)
- 1 / 77 (`10-player-queue.png`) effectively identical (MAD = 0.0000, max channel diff = 3 from backdrop blur rounding)
### T0.2 Baseline gallery and comparison (2026-12-07)
Built `RedesignGallery`, `RedesignFixtures` (deterministic procedural covers ingested into `ArtworkRepository` with RAM URL aliases), `OffscreenGallery` `"redesign-v2"` dispatch, and `scripts/desktop/redesign/compare.py`.
Rendered today's Home (`01-home-top.png`, `01-home-top@1280.png`, `01-home-top@800.png`) and ran `compare.py`:
- `01-home-top`: `edge_mad = 9.7428` (`-side.png`, `-blend.png`, `-edges.png` verified).
- Expected baseline gaps confirmed: two-row title bar pushing page down ~120 px; wide floating sidebar instead of centred 76 px rail + 76 px round Search button; content left inset ~272 px vs 140 px; Home header chips/greeting/size; single-row Speed dial without 3×3 vertical-paged grid or Mixed for you fan cards beside it; Quick picks 2 columns instead of 4; Satoshi/Inter instead of SF Pro Display; brighter `GlowAlpha` backdrop. Player bar already aligns closely at the bottom.

---

## 1. Progress

| Task | Title | State | Commit | Date |
|---|---|---|---|---|
| T0.1 | Branch, log, and mockup render check | Done | `6cb65838` | 2026-12-07 |
| T0.2 | Redesign gallery, fixtures, and comparison script | Done | *(this commit)* | 2026-12-07 |
| T0.3 | Codebase inventory (19 sections) | In progress | — | 2026-12-07 |
| T1.1 | Font (SF Pro Display) | Not started | — | — |
| T1.2 | Tokens and helpers (`mockSp`, colours, `RiffRedesignShell`) | Not started | — | — |
| T1.3 | Routes and navigation (`Charts`, `ThisPc`, `History`, `Browse`, `SeeAll`, `WifiSync`, `VideoPlayer`, origin, G7) | Not started | — | — |
| T1.4 | The rail and the Search button | Not started | — | — |
| T1.5 | The title bar (G2) | Not started | — | — |
| T1.6 | Page frame, grounds, and fades | Not started | — | — |
| T1.7 | Building blocks and `00-kit.png` | Not started | — | — |
| T1.8 | Shell check (`01-home-top`) | Not started | — | — |
| T2.1 | Home (`01-home-top`, `01-home-scroll`, `01-home-mood`) | Not started | — | — |
| T3.1 | Search, before typing (`02-search-empty`) | Not started | — | — |
| T3.2 | Search, typing (`02-search-typing`) | Not started | — | — |
| T3.3 | Search, results (`02-search-results`) | Not started | — | — |
| T3.4 | Charts shelf on Search (`02-search-charts`) | Not started | — | — |
| T3.5 | Charts page (`11-charts-top`, `11-charts-scroll`, `11-charts-country`) | Not started | — | — |
| T4.1 | Library (`05-library-*`) | Not started | — | — |
| T4.2 | On this PC (`14-this-pc-*`) | Not started | — | — |
| T4.3 | Downloads (`13-downloads-*`) | Not started | — | — |
| T4.4 | History (`15-history-*`) | Not started | — | — |
| T5.1 | Album (`06-album-*`) | Not started | — | — |
| T5.2 | Playlist (`07-playlist-*`) | Not started | — | — |
| T5.3 | See all (`18-see-all-*`) | Not started | — | — |
| T5.4 | Mood and genre (`17-mood-*`) | Not started | — | — |
| T6.1 | Artist (`08-artist-*`) | Not started | — | — |
| T7.1 | Podcasts (`03-podcasts-*`) | Not started | — | — |
| T7.2 | Radio (`04-radio-*`) | Not started | — | — |
| T8.1 | Full player: player & menu (`10-player-player`, `10-player-menu`) | Not started | — | — |
| T8.2 | Full player: lyrics & queue (`10-player-lyrics`, `10-player-queue`) | Not started | — | — |
| T8.3 | Wi-Fi sync in the player (`10-player-phone*`, `-devices`, `-handoff`) | Not started | — | — |
| T9.1 | Settings (`09-settings-*`) | Not started | — | — |
| T9.2 | Wi-Fi sync page & remote player bar (`19-wifi-sync-*`) | Not started | — | — |
| T10.1 | Encore (`12-encore-*`) | Not started | — | — |
| T11.1 | Video player (`16-video-*`) | Not started | — | — |
| T12.1 | Clean-up unused code & shrink lint budgets | Not started | — | — |
| T12.2 | Full redesign-v2 gallery & comparison close-out | Not started | — | — |
| T12.3 | Verification lanes (`--lane desktop`, `--lane pr`) | Not started | — | — |
| T12.4 | Hand-over summary | Not started | — | — |
| T13 | Owner screen check (waits for owner to lift screen hold) | Not started | — | — |

---

## 2. Accepted differences

| Render | Element | Difference | Reason |
|---|---|---|---|
| — | — | — | — |

---

## 3. Data gaps

| Page | Element | Why | What would make it possible |
|---|---|---|---|
| — | — | — | — |

---

## 4. Changed tests

| Test | Old assertion | New assertion | Why |
|---|---|---|---|
| — | — | — | — |

---

## 5. Plan corrections

| Plan statement | What the code showed | Action taken |
|---|---|---|
| — | — | — |

---

## 6. Questions for the owner

*(None yet.)*
