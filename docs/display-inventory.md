# Castaway — Display Inventory (v1.8.6, Step 1 of CODEX-DESIGN.md §8.1)

> Source of truth for the format: `CODEX-DESIGN.md` §8.1 (columns below) and §8.8 (sign-off checklist).
> App audited: **v1.8.5, versionCode 22** (`AndroidManifest.xml`), package `com.castaway.sim`.
> Walked by reading code, not by guessing: `src/com/castaway/sim/MainActivity.java` (4,860 lines, read in full),
> `WikiUi.java` (899 lines, read in full), `AvatarView.java`, `BodyDiagramView.java`, `IslandMapView.java`,
> `WeatherIconView.java`, `PictureBook.java`, `DriveLink.java`, `PictureRequests.java`, `SimService.java`,
> `BootReceiver.java`, `CastawayApp.java`, `SimStore.java`, `res/values/` + `res/values-night/`,
> `harness/com/castaway/sim/CastawayHarness.java` (15 tests), `sim/ENGINE-API.md` (975 lines) and the
> engine classes under `sim/src/com/castaway/sim/engine/` (field lists taken from the source).
> Line numbers cite `MainActivity.java` unless another file is named. "Done" is ☐ for every row:
> this inventory is the audit only — no restyle has been done.
>
> Conventions used below:
> - **Updates** — the visible page re-renders every 10 s (`REFRESH_MS = 10_000`, L116) and on resume
>   (`onResume` L266), unless the search box is focused/non-empty; values are otherwise static until the
>   next re-render. Sim time itself runs 1 real minute = 1 sim minute, including while closed
>   (`SimService`, tick every 60 s; catch-up in `SimStore.advanceToNow()`).
> - **Interactive?** — "yes" means a tap/click does something (navigates, opens a dialog, toggles state).
>   Plain text/links are marked yes only when tappable.
> - **"computed, display unconfirmed"** — a real sim field that the code computes/stores but that no
>   render path in `MainActivity.java` was found to display. It is listed, never dropped (§8.3 rule 8
>   / §8.5 Tier 3 "All data").
> - **Gates** — `Sim.V17_G*` are all `true` in v1.8.5 except where noted; `Sim.V18_G1_CIVILIZATION = false`
>   (`Sim.java` L335) — Civilization exists in the engine but has **no page and no rendered line at all**
>   (see reconciliation (c), item C-12). All other `V18_G*` are `true`.
> - Page kinds (`MainActivity.java` L122–124): HOME=0, PERSON=1, PLACE=2, FACTION=3, TOOL=4, FOOD=5, CAMP=6,
>   LOG=7, ESCAPE=8, KNOWLEDGE=9, PAST=10, BEYOND=11, WORKS=12, PLAY=13, MIND=14, SKY=15, ARRIVALS=16, ECOLOGY=17.
> - The current UI is the Wikipedia-style dark theme (see rows 400–408), **not** the Codex design:
>   no bottom tab bar, no control dock, no ember accent, no search tab — search is the top-bar pill.

## 1. Inventory table

| # | Element (as shown today) | Where it is now | Data type | Updates | Interactive? | New pattern | New home | Done |
|---|---|---|---|---|---|---|---|---|
| 1 | Top bar — hamburger (three drawn bars, 28×28dp) | `buildRoot` L318–397, every page | button | static | yes — opens Pages menu (row 33) | Settings sheet / nav | Island home header (hamburger stays; menu becomes tab nav) | ☐ |
| 2 | Top bar — pill search field, hint "Search people, places, things…" | `buildRoot` L399–452, every page | text input | on keystroke (`onSearchText` L838) | yes — typing opens search overlay | Search (5.6) | Search tab | ☐ |
| 3 | Top bar — magnifier icon in pill (`ic_menu_search`) | `buildRoot` L436–444 | icon | static | no | Search (5.6) | Search tab | ☐ |
| 4 | Top bar — globe icon (`ic_menu_mapmode`) | `buildRoot` L454–470, every page | button | static | yes — home + scroll to "The island" | Map (5.1) | Island home → map | ☐ |
| 5 | Top bar — "•••" menu button | `buildRoot` L472–484, every page | button | static | yes — opens More menu (row 34) | Settings sheet (8.6) | Settings sheet / Control dock overflow | ☐ |
| 6 | Top bar — status-bar inset padding (Android 15 edge-to-edge) | `buildRoot` L360–380 | layout | on insets | no | — (layout) | Island home header | ☐ |
| 7 | Divider under top bar (1dp, `divider_color`) | `buildRoot` L485 (`WikiUi.divider`) | rule | static | no | Hairline (3.1) | Every screen header | ☐ |
| 8 | Search results overlay (280dp tall ScrollView, hidden until query) | `buildRoot` L487–498; `onSearchText` L838–898 | overlay list | on keystroke | yes — rows navigate | Search (5.6) | Search tab results | ☑ |
| 9 | Search result row — label link (16sp bold link-blue) + sub-line (13sp secondary) + divider | `onSearchText` L873–893 | link + text | on keystroke | yes — navigates to hit page | Search result row (5.6) | Search tab | ☐ |
| 10 | Search "no match" line: `Nothing on the island matches "…"`. | `onSearchText` L869–872 | text | on keystroke | no | Empty state (9.8) | Search tab | ☐ |
| 11 | Search hit kinds (what is searchable) | `collectSearchHits` L900–1029 | index | on keystroke | yes | Search (5.6) | Search tab, grouped by type | ☑ |
| 12 | Search hit — person: name; sub `Alive` or `Died day N · background` | `collectSearchHits` L901–908 | text | on keystroke | yes | Search result row | Search tab → Survivor entry | ☐ |
| 13 | Search hit — discovered place only (`isDiscovered` gate); sub `Place on the island` | `collectSearchHits` L909–915 | text | on keystroke | yes | Search result row | Search tab → Place entry | ☐ |
| 14 | Search hit — active faction only; sub `Faction · N members` | `collectSearchHits` L916–921 | text | on keystroke | yes | Search result row | Search tab → Faction entry | ☑ |
| 15 | Search hit — tool: name; sub `Tool · condition N%` | `collectSearchHits` L922–931 | text | on keystroke | yes | Search result row | Search tab → Tool entry | ☐ |
| 16 | Search hit — food store: `Name (food store)`; sub `N meals in store` | `collectSearchHits` L932–938 | text | on keystroke | yes | Search result row | Search tab → Food entry | ☐ |
| 17 | Search hit — structure: name; sub `Structure at Place` (→ Camp page) | `collectSearchHits` L939–945 | text | on keystroke | yes | Search result row | Search tab → Camp / Structure entry | ☐ |
| 18 | Search hit — keyword pages: Raft/Escape, Know/Craft/Book, Ruin/Past/Wreck/Bone/Carving/Marisol/Elias, Far island/Canoe/Beyond/Horizon/Stranger, Great work/Chronicle/Stone wall/Temple/Capsule/Grove/Terrace, Play/Game/Contest/Prank/Gamble/Race/Wrestl/Shell toss, Mind/Trauma/Depress/Panic/Fear/Philosoph/Debate/Schism/Healing/Voices/Bipolar, Sky/Eclipse/Comet/Meteor/Solstice/Navigator/Stars/Volcano/Sea level/Epoch, Arrival/Newcomer/Shipwreck/Rescue/Quarantine/Missionary/Fishing boat/Navy/Research vessel/Stranger, Ecolog/Rat/Invasive/Predator/Reef/Bleach/Turtle/Whale/Guano/Seabird/Sapling/Food web/Shark/Wild dog | `collectSearchHits` L946–1022 (BEYOND/WORKS/PLAY/MIND/SKY/ARRIVALS/ECOLOGY hits gated on their `V18_G*` flags) | keyword index | on keystroke | yes | Search (5.6) | Search tab → the matching system page | ☐ |
| 19 | Search dedupe + cap: max 25 unique hits | `collectSearchHits` L1024–1035 | behaviour | on keystroke | no | Search (5.6) | Search tab | ☐ |
| 20 | Back behaviour — (1) hides search overlay, (2) clears search text, (3) pops page stack, (4) else exits | `onBackPressed` L294–312 | behaviour | on back press | yes | Navigation (4) | Bottom tabs + system back | ☐ |
| 21 | Page stack navigation — `navigate()` / `navigateHome()`, scroll-to-top on navigate, scroll position preserved on re-render | `navigate` L471–495, `renderCurrent` L781–830 | behaviour | on navigate / 10 s | yes (via links) | Navigation (4) | Bottom tabs + entity pages | ☑ |
| 22 | Scroll-to-section (exact title / prefix) used by globe + Talk | `scrollToSectionExact/Prefix` L1206–1249 | behaviour | on tap | yes | Navigation (4) | Island home map anchor; Survivor entry "Their log" anchor | ☑ |
| 23 | Loading state — title "Castaway" + `The island keeps going — catching up on lost time…` | `showLoading` L687–692 | text | once per launch | no | Loading (9.8) | Island home skeleton | ☐ |
| 24 | Load-failure state — title "Castaway" + `The island could not be loaded. Close the app and try again. (exception)` | `onWorldReady` L713–726 | error text | on load failure | no | Error (9.8) | Island home error banner | ☐ |
| 25 | Render-failure fallback — `This page could not be drawn. (exception)` appended to page | `renderCurrent` L821–825 | error text | on render exception | no | Error (9.8) | Current entity page error banner | ☐ |
| 26 | Auto re-render every 10 s, suppressed while searching; catch-up on open + on resume, then save | `refreshRunnable` L213–223, `onResume` L266–287, `onCreate` L240–261 | behaviour | 10 s / resume | no | Live updates (8.7) | All screens (throttled ≤10/s) | ☐ |
| 27 | Notification-permission dialog (Android 13+ only, asked once, `notif_asked` pref) — title "Keep the island running", message about the quiet notification, buttons "Allow" / "Not now" | `maybeRequestNotificationPermission` L497–528 | dialog | once, on first launch | yes — Allow requests `POST_NOTIFICATIONS` | Settings sheet (8.6) | Settings sheet → Notifications | ☑ |
| 28 | Article header (all article pages) — serif title 38sp + white date line + subtitle + Talk · Edit · History · Watch row + saved player note (italic small, `Note: …`) + optional floated narrow infobox (58/42 split) | `addArticleHeader` L1097–1133, `articleTabs` L1139–1163, `WikiUi.floatedHeader` | header composite | 10 s re-render | yes — Talk scrolls / Log, Edit opens note editor, History → Log, Watch toggles | Entry header (5.3) + Infobox (6) | Every entity page header | ☐ |
| 29 | Date line under every article title — `Day N · h:mm AM/PM (day/night) · EEE, MMM d, yyyy · h:mm a` (island clock + real date/time) | `islandDateLine` L1091–1095, `WikiUi.dateLine`, `WikiUi.fmtIslandTime` / `fmtDateTime` | text | 10 s re-render | no | Key number / chips (5.1) | Island home header; entity page date line | ☑ |
| 30 | Talk · Edit · History · Watch tab row (blue bold links, no underline) | `articleTabs` L1139–1163 | links | on tap | yes — Talk → section/Log; Edit → note editor; History → Log; Watch/Unwatch toggles + re-renders | Entry actions (5.3) | Survivor/place/faction/tool/food/camp/log/escape/knowledge/past/beyond/works/play/mind/sky/arrivals/ecology headers; Watch → Follow/Pin (5.3) | ☐ |
| 31 | Note editor dialog — title `Note on <page>`, text field prefilled with saved note, Save / Cancel | `openNoteEditor` L1181–1200 | dialog + input | on tap (Edit) | yes — Save persists `note:<key>` in `castaway-ui` prefs, re-renders | Entry actions (5.3) | Entity page → note affordance (keep text, restyle) | ☐ |
| 32 | Watch toggle — `Watch`/`Unwatch` label in tab row; watched keys persisted (`watch:<key>`, `watched_keys` set) | `isWatched/setWatched` L1073–1090, `articleTabs` L1143–1161 | toggle | on tap | yes | Follow survivor (5.3) | Entity page Follow/Pin; Watched pages → Island home sheet | ☑ |
| 33 | Pages menu (hamburger) — AlertDialog titled "Pages", 13 items: Home, The camp, The log, Leaving the island, What they know, Food stores, The island's past, Great works, Play, Mind's depths, Sky and deep time, Other people arriving, Ecology as a web | `showPageMenu` L1231–1260 | dialog menu | on tap | yes — each navigates | Navigation (4) | Bottom tabs (Island, Survivors, Log, Codex, Search) + Codex categories; note: no Survivors roster item exists today (see C-3) | ☐ |
| 34 | More menu ("•••") — AlertDialog titled "More": Link Drive folder, Sync pictures now, Refresh, About Castaway | `showMoreMenu` L1262–1278 | dialog menu | on tap | yes — picker / sync / re-render / About dialog | Settings sheet (8.6) | Settings sheet; Sync → Island pictures section | ☑ |
| 35 | About dialog — title "About Castaway", text `Castaway is a living wiki over a real-time island simulation. One real minute is one minute on the island, even while the app is closed. Tap any name to open that page.`, OK button | `showAboutDialog` L1280–1290 | dialog | on tap | yes — OK dismisses | Settings sheet (8.6) | Settings sheet → About | ☑ |
| 36 | Categories footer — divider + `Categories: A · B · C` (blue underlined links); tapping a category opens search overlay with that term | `addCategories` L1057–1060, `WikiUi.categories`, `categoryClick` L1046–1055 | footer links | on tap | yes — runs search | Search (5.6) | Entity page footer → Codex categories | ☑ |
| 37 | Section header — serif section title 26sp + full-width divider rule | `WikiUi.sectionHeader` (every page) | heading | static layout | no | Heading (3.2) | Every screen section | ☐ |
| 38 | Card — flat section block, 10dp padding, 8dp bottom margin (no background drawable in code) | `WikiUi.card` (every page) | container | static layout | no | Entry card (6) | Every screen section | ☐ |
| 39 | Infobox — bordered box, centred bold title, optional full-width image + italic centred caption, kv rows (empty values skipped) | `WikiUi.infobox` (kept; article pages use narrow form, row 40) | infobox | 10 s re-render | no | Infobox (6) | Entity pages | ☐ |
| 40 | Infobox narrow (floated) — same box ~42% wide, 120dp CENTER_CROP picture band, 12sp rows, label white bold, value link-blue | `WikiUi.infoboxNarrow` | infobox | 10 s re-render | no | Infobox (6) | Every entity page header | ☐ |
| 41 | kv row — bold label (132dp) + value, wraps | `WikiUi.kvRow` | key/value | 10 s re-render | no | Infobox (6) | Entity pages / All data | ☐ |
| 42 | kv row narrow — 12sp, label WRAP_CONTENT bold white, value link-blue flex | `WikiUi.kvRowNarrow` | key/value | 10 s re-render | no | Infobox (6) | Entity page infobox | ☐ |
| 43 | Bar row — label (108dp) + horizontal ProgressBar (max 100, 12dp tall) + numeric value (44dp, right-aligned), optional `%` suffix; colour green/amber/red by thresholds | `WikiUi.barRow` | bar + value | 10 s re-render | no | Vitals bar (6) | Survivor entry Vitals/Needs/Mind; Camp structures | ☑ |
| 44 | Link — link-blue (#8AB4F8), underlined, bold sans, WRAP_CONTENT | `WikiUi.link` | link | static | yes | Link (3.1) | Every screen | ☐ |
| 45 | Body text — 15sp sans, primary colour, 1.25 line spacing, word-boundary wrap | `WikiUi.body` | text | 10 s re-render | no | Body (3.2) | Every screen | ☑ |
| 46 | Small text — 13sp sans, secondary colour | `WikiUi.small` | text | 10 s re-render | no | Caption (3.2) | Every screen | ☐ |
| 47 | Title — 38sp serif, primary colour | `WikiUi.title` | heading | static | no | Title (3.2) | Loading/error/undiscovered pages | ☑ |
| 48 | Section title — 26sp serif | `WikiUi.sectionTitle` | heading | static | no | Heading (3.2) | Section headers | ☐ |
| 49 | Date line — 16sp sans, primary colour | `WikiUi.dateLine` | text | 10 s re-render | no | Data / chip (3.2) | Article headers | ☑ |
| 50 | Divider — 1dp rule, 6dp margins | `WikiUi.divider` | rule | static | no | Hairline (3.1) | Every screen | ☐ |
| 51 | Picture — full-width CENTER_CROP ImageView, height param (120/140/180/220dp), null bitmap → null (skipped) | `WikiUi.picture` | image | on render | no | Illustration (5.5) | Entity pages / Log event thumbs | ☐ |
| 52 | Linked-name line — `Name — rest` (or name linked in place when text already starts with it), name link-blue underlined bold, 14sp, 6dp bottom margin | `WikiUi.linkedNameLine` | log line | 10 s re-render | yes — name → person page | Log line (6) | Log; person "Their log"; place/faction "What happened here" | ☐ |
| 53 | Thought line — `Name thinks: "…"` italic, name link | `WikiUi.thoughtLine` | log line | 10 s re-render | yes — name → person page | Log line (6) | Log; person page "Right now" + "What they're thinking" | ☐ |
| 54 | Dream line — `Name dreams: "…"` italic, name link | `WikiUi.dreamLine` | log line | 10 s re-render | yes — name → person page | Log line (6) | Log; person page "Dreams" | ☐ |
| 55 | Italic line (moral deliberation) — `Name — …` italic, name link | `WikiUi.italicLine` | log line | 10 s re-render | yes — name → person page | Log line (6) | Log; (person page uses thought/dream lines) | ☐ |
| 56 | Log row time line — `Day N, h:mm AM/PM · category` (13sp secondary) above each entry | `addLogRows` L1467–1555 | text | 10 s re-render | no | Log line (6) | Log; timelines | ☑ |
| 57 | Log event illustration — 140dp picture above a big event's text (missing picture skipped) | `addLogRows` L1481–1487, `PictureBook.eventImage` | image | 10 s re-render | no | Log line (6) | Log; person/place/faction timelines | ☑ |
| 58 | Log "Showing the newest N of M entries." cap note | `addLogRows` L1549–1552 | text | 10 s re-render | no | Log line (6) | Log; timelines (caps 10 home / 20 place & faction / 50 person / 300 log) | ☑ |
| 59 | Health colour scale — green ≥90, amber ≥70, orange ≥50, red <50 (`healthColor`); good-high / bad-high bar colours (green ≥60, amber ≥35, red else / inverted) | `WikiUi.healthColor/goodHighColor/badHighColor` | colour semantics | on value | no | Stat colours (3.1) | Vitals bars, part-condition values | ☑ |
| 60 | Bundled fonts — Noto Serif Regular (titles), Noto Sans Regular/Bold/Italic (`assets/fonts/`), applied explicitly everywhere; fallback to system faces on load failure | `WikiUi` fonts block + `setFace` | typography | static | no | Typography (3.2) | All text → Fraunces/Inter/JetBrains Mono per tokens | ☑ |
| 61 | No-mid-word-break — `BREAK_STRATEGY_SIMPLE`, no hyphenation, on every flowing text helper | `WikiUi.noMidWordBreak` | behaviour | static | no | — (layout) | All flowing text | ☐ |

| 62 | HOME — infobox rows: Day (dayNumber+1); Population (`N alive of M`); Weather (`F · humidity% · wind mph`); Fire (Lit/Unlit); Food (`N meals`); Water (gallons) | `renderHome` L1678–1700 | int / text | 10 s re-render | no | Key number + Infobox (5.1/6) | Island home infobox; Day = key number (5.1) | ☑ |
| 63 | HOME — hero picture in infobox (island aerial; missing → no image) + caption "Aerial view of Castaway Island" | `renderHome` L1685–1699 | image + caption | on render | no | Map-first hero (5.1) | Island home map header | ☑ |
| 64 | HOME — "Right now" section (header directly after article header): one `linkedNameLine` per living person — name link + Aliveness activity sentence; fallback `is here on the island.` | `addRightNowSection` L1414–1440 | list of log lines | 10 s re-render | yes — name → person page | Log line (6) | Island home sheet "Right now" | ☑ |
| 65 | HOME — "While you were away" section: `Last looked: <date>`, `N new log entries since then.`, `N of M alive.`, fire state, archived-month summaries, per-category surfacing (`Sim.summarizeEntries`), or `Nothing happened while you were away.` | `buildAwaySummary` L435–460, `renderHome` L1707–1711 | text block | once per launch | no | Alert / summary (9.6) | Island home sheet "While you were away" | ☑ |
| 66 | HOME — first-run "Welcome to the island" card (instead of away summary): `Ten people woke on a beach they do not know…` | `renderHome` L1712–1719 | text | first run only | no | Empty state (9.8) | Island home sheet | ☑ |
| 67 | HOME — extinction state "No one is left alive": card with `IslandPast.emptyIslandSummary`, links `The island's past…` and `Read the log — it is still being written` | `renderHome` L1721–1737 | text + links | 10 s re-render | yes — links navigate | Alert banner (9.6) | Island home sheet (population 0 state) | ☑ |
| 68 | HOME — "Island pictures" section: unlinked explainer text (`When the island needs a picture it does not have yet… Link the Castaway Builds folder once…`) + error line if any + link "Link Drive folder" | `addPictureLinkCard` L632–660 | text + link | on render / state change | yes — opens SAF folder picker | Settings sheet (8.6) | Island home → Island pictures section | ☑ |
| 69 | HOME — picture-link "lost" state: `The Drive folder link was lost — the folder permission is gone…` + link "Re-link Drive folder" | `addPictureLinkCard` L661–672 | error text + link | on render / state change | yes — opens SAF picker | Alert banner (9.6) | Island home → Island pictures section | ☐ |
| 70 | HOME — picture-link error state: error text + link "Try syncing again" | `addPictureLinkCard` L673–682 | error text + link | on render / state change | yes — runs sync | Alert banner (9.6) | Island home → Island pictures section | ☐ |
| 71 | HOME — picture-link quiet line (linked, no problem): `Island pictures: linked · last sync <date> — new pictures arrive automatically.` + link "Sync now" | `addPictureLinkCard` L683–706 | text + link | on render / sync | yes — runs sync | Settings sheet (8.6) | Island home → Island pictures section | ☑ |
| 72 | HOME — "Weather" section: WeatherIconView 56×56dp (sun/moon/cloud/rain/storm) + line `F · humidity N% · wind N mph · raining N in/hr` or `· dry` + `· STORM` | `renderHome` L1740–1764, `WeatherIconView` | icon + text | 10 s re-render | no | Key number chips (5.1) | Island home header chips (`Dusk · Rain · 24°C` pattern) | ☑ |
| 73 | HOME — "The island today" card, line 1: `Calendar.todaySummary` (calendar line) | `renderHome` L1767–1773 | text | 10 s re-render | no | Body text (5.1) | Island home sheet "The island today" | ☐ |
| 74 | HOME — "The island today" card, line 2: `Tides.summary` | `renderHome` L1774 | text | 10 s re-render | no | Body text | Island home sheet | ☐ |
| 75 | HOME — "The island today" card, line 3: `Moon.summary` | `renderHome` L1775 | text | 10 s re-render | no | Body text | Island home sheet | ☐ |
| 76 | HOME — "The island today" card, line 4: `Ocean.summary` | `renderHome` L1776 | text | 10 s re-render | no | Body text | Island home sheet | ☐ |
| 77 | HOME — "The island today" card, line 5: `Macro.uvSummary` | `renderHome` L1777 | text | 10 s re-render | no | Body text | Island home sheet | ☐ |
| 78 | HOME — "The island today" card, line 6: `Macro.climateSummary` | `renderHome` L1778 | text | 10 s re-render | no | Body text | Island home sheet | ☐ |
| 79 | HOME — "The island today" card, line 7: `Macro.volcanoSummary` | `renderHome` L1779 | text | 10 s re-render | no | Body text | Island home sheet | ☐ |
| 80 | HOME — "The island today" card, line 8: `Climate.summary` | `renderHome` L1780 | text | 10 s re-render | no | Body text | Island home sheet | ☐ |
| 81 | HOME — "The island today" card, line 9: `OutsideWorld.summary` | `renderHome` L1781 | text | 10 s re-render | no | Body text | Island home sheet | ☐ |
| 82 | HOME — "The island today" card, line 10: `Escape.escapeSummary` | `renderHome` L1782 | text | 10 s re-render | no | Body text | Island home sheet | ☐ |
| 83 | HOME — "The island today" card, line 11: `Knowledge.knowledgeSummary` | `renderHome` L1783 | text | 10 s re-render | no | Body text | Island home sheet | ☐ |
| 84 | HOME — "The island today" card, line 12: `Generations.summary` | `renderHome` L1784 | text | 10 s re-render | no | Body text | Island home sheet | ☐ |
| 85 | HOME — "The island today" card, line 13: customs line (`The camp's ways: N weddings, N trials…; X leads the council.`; null → omitted) | `customsSummary` L2003–2020, `renderHome` L1785–1786 | text | 10 s re-render | no | Body text | Island home sheet | ☐ |
| 86 | HOME — "The island today" card, front lines (one per system, only when non-empty): FaithArt, Livelihood, IslandPast, NightSenses, LoveGriefPower, BeyondIsland, GreatWorks, Play, MindDepths, SkyTime, Arrivals, Ecology | `renderHome` L1787–1800, `addFrontLineIfAny` L1442–1446 | text lines | 10 s re-render | no | Body text | Island home sheet (each system also has its own page) | ☐ |
| 87 | HOME — system-page links under "The island today" (10): Leaving the island; What they know; The far island (gated `V17_G7`); The island's past; Great works (gated `V18_G7`); Play (gated `V18_G6`); Mind's depths (gated `V18_G5`); Sky and deep time (gated `V18_G2`); Other people arriving (gated `V18_G3`); Ecology as a web (gated `V18_G4`) | `renderHome` L1801–1839 | links | static | yes — navigate | Navigation (4) | Island home sheet links → Codex / system pages | ☑ |
| 88 | HOME — "Night" section (gated `V17_G5_NIGHT_SENSES`): card with `NightSenses.nightSummary` (moon, watch, short-on-sleep, what the dark brought) | `renderHome` L1841–1849 | text | 10 s re-render | no | Body text | Island home sheet "Night" section | ☑ |
| 89 | HOME — "The island" section: IslandMapView (360×230 virtual space, 210dp tall) — sea, sand, jungle blob, stream, cliffs; coral marker + label per DISCOVERED place only; tap marker (within 22 virtual px) → place page | `renderHome` L1851–1864, `IslandMapView.java` | map + pins | 10 s re-render | yes — tap marker navigates | Map (5.1) | Island home map (~55% of screen, 5.1) | ☑ |
| 90 | HOME — map caption: `Tap a marker to open that place. Places appear on the map only once the group discovers them.` | `renderHome` L1865–1866 | caption | static | no | Caption (9.8) | Island home map caption | ☑ |
| 91 | HOME — "Who's alive — N of M" section: one activity row per living person (`Name — <activity detail> at <Place>`, both name and place are links in one flowing TextView) | `renderHome` L1868–1877, `addPersonActivityRow` L1382–1412 | list of lines | 10 s re-render | yes — name → person, place → place | Log line / roster row (5.2) | Island home sheet; Survivors roster | ☑ |
| 92 | HOME — "Who's alive" empty state: `No one is left alive on the island.` | `renderHome` L1873–1875 | empty text | 10 s re-render | no | Empty state (9.8) | Island home sheet | ☑ |
| 93 | HOME — "Remembered" section (dead/departed): person link + `— died day N (Cause)` or `— sailed away day N (fate unknown)` | `renderHome` L1879–1908 | list of lines | 10 s re-render | yes — name → memorial | Roster row (5.2) | Survivors roster (deceased, greyed, 5.2) | ☑ |
| 94 | HOME — "Fire, food & water" card, kv "Fire": `Fire.fireSummary · fuel N% · intensity N%` or `Out — starting over means starting from nothing` | `renderHome` L1910–1916 | text | 10 s re-render | no | Vitals bar + stat chip (8.2) | Island home sheet camp totals (5.1 progress bars) | ☐ |
| 95 | HOME — same card, kv "Water": `WaterModel.summary` | `renderHome` L1917–1918 | text | 10 s re-render | no | Vitals bar + stat chip | Island home sheet camp totals | ☐ |
| 96 | HOME — same card, kv "Sanitation": `Sanitation.summary` | `renderHome` L1919–1920 | text | 10 s re-render | no | Body text | Island home sheet camp totals | ☐ |
| 97 | HOME — same card, kv "Sickness": manifested infections only, `FirstName (Condition), …` or `No one is ill.` | `renderHome` L1921–1933 | text | 10 s re-render | no | Alert banner (9.6) | Island home "Needs attention" (5.1) | ☐ |
| 98 | HOME — same card, kv "Food in store": `N meals` | `renderHome` L1934–1935 | int | 10 s re-render | no | Vitals bar + stat chip | Island home sheet camp totals | ☐ |
| 99 | HOME — same card, kv "Water in store": gallons | `renderHome` L1936–1937 | double (gal) | 10 s re-render | no | Vitals bar + stat chip | Island home sheet camp totals | ☐ |
| 100 | HOME — same card, kv "Salvage left": `N meals · N gallons` | `renderHome` L1938–1940 | text | 10 s re-render | no | Infobox | Island home sheet camp totals | ☐ |
| 101 | HOME — same card, kv "Shelters": `N built` (SHELTER + LEAN_TO only) | `renderHome` L1941–1942, `countStructures` L2022–2029 | int | 10 s re-render | no | Stat chip | Island home sheet camp totals | ☐ |
| 102 | HOME — same card, kv "Tools": `N made or salvaged` | `renderHome` L1943–1944 | int | 10 s re-render | no | Stat chip | Island home sheet camp totals | ☐ |
| 103 | HOME — link `Open the camp — structures, tools & food stores` | `renderHome` L1945–1949 | link | static | yes — → Camp page | Navigation (4) | Island home sheet → Camp entry | ☑ |
| 104 | HOME — "Factions" section (only when ≥1 active): faction link + `— N members` per active faction | `renderHome` L1951–1972 | list | 10 s re-render | yes — name → faction page | Roster row (5.2) | Codex → Factions; Survivors tab filter (9.7) | ☑ |
| 105 | HOME — "Places" section: discovered place link + `— N here now` per place | `renderHome` L1974–1991 | list | 10 s re-render | yes — name → place page | Map pin list (5.1) | Island home map + Codex → Places | ☑ |
| 106 | HOME — "Recently on the island" section: newest 10 log rows (`addLogRows`, cap 10) | `renderHome` L1993–1995 | log lines | 10 s re-render | yes — names link | Log line (6) | Island home sheet "Latest 3 log lines" (5.1 shows 3; today shows 10 — keep 10, do not trim) | ☑ |
| 107 | HOME — link `Read the full log (N entries)` | `renderHome` L1996–2000 | link | 10 s re-render | yes — → Log page | Navigation (4) | Island home sheet → Log tab ("See full log") | ☑ |
| 108 | HOME — "Watched pages" section (only when ≥1 watched): one link per watched page (home/person/place/faction/tool/food/camp/log/escape/knowledge/past/works/play/mind/sky/arrivals/ecology); stale keys skipped silently | `addWatchedSection` L1292–1360, `renderHome` L2001 | links | 10 s re-render | yes — navigate | Follow/Pin (5.3) | Island home sheet "Watched pages" (pinned entries) | ☑ |
| 109 | HOME — categories footer: `Beach · Jungle · Stream · Raft · Book` | `renderHome` L2002–2005 | footer links | static | yes — search | Search (5.6) | Island home footer → Codex categories | ☑ |

| 110 | PERSON — "No such person" error page: title + `That page no longer exists.` | `renderPerson` L2021–2026 | error text | on bad id | no | Error (9.8) | Survivor entry error state | ☐ |
| 111 | PERSON — portrait in infobox (bundled/downloaded portrait by full name) OR AvatarView circle 72×72dp fallback (initials, palette colour by id, grey #6B7280 when dead) above name | `renderPerson` L2034–2051, `AvatarView.java` | image / avatar | on render | no | Portrait (6) | Survivor entry header portrait (5.3) | ☑ |
| 112 | PERSON — header subtitle: `N years old · background` (or `Born on the island · N days old` for babies) + optional `notes` line | `renderPerson` L2052–2055 | text | 10 s re-render | no | Infobox (6) | Survivor entry header | ☐ |
| 113 | PERSON — infobox rows (alive): Age; Status `Alive`; Health `N%`; Will to live `N / 100`; At `Place` | `renderPerson` L2063–2071 | int / text | 10 s re-render | no | Key number + Infobox (5.3) | Survivor entry: Health % = key number; rest infobox | ☑ |
| 114 | PERSON — infobox rows (dead): Died `Day N, h:mm AM/PM`; Cause; Age at death; Grave (description, if any) | `renderPerson` L2072–2087 | text | static | no | Infobox (6) | Survivor entry (memorial infobox) | ☑ |
| 115 | PERSON — infobox rows (departed): Sailed away `Day N, h:mm AM/PM`; Cause `Fate unknown`; Age at death | `renderPerson` L2073–2082 | text | static | no | Infobox (6) | Survivor entry (departed infobox) | ☐ |
| 116 | PERSON — "Right now" card, line 1: activity detail sentence (`FirstName <activityDetail>` or `FirstName is <activity>.`) | `renderPerson` L2113–2119 | text | 10 s re-render | no | Log line (6) | Survivor entry "Right now" | ☐ |
| 117 | PERSON — "Right now" card, row: `At the <Place link> · health N% · <worst condition text>` | `renderPerson` L2120–2141 | text + link | 10 s re-render | yes — place link | Stat chip (6) | Survivor entry vitals row (5.3) | ☑ |
| 118 | PERSON — "Right now" card, pregnancy line: `Expecting a baby — due around day N.` (dueMinute ≥ 0) | `renderPerson` L2142–2146 | text | 10 s re-render | no | Chip (8.2) | Survivor entry infobox/status | ☐ |
| 119 | PERSON — "Right now" card, `Mother of <baby link>` row | `renderPerson` L2147–2162 | link row | 10 s re-render | yes — baby → person page | Infobox (6) | Survivor entry relationships | ☐ |
| 120 | PERSON — "Right now" card, `Child of <mother link>` row | `renderPerson` L2163–2178 | link row | 10 s re-render | yes | Infobox (6) | Survivor entry relationships | ☐ |
| 121 | PERSON — "Right now" card, `Child of <father link>` row | `renderPerson` L2179–2197 | link row | 10 s re-render | yes | Infobox (6) | Survivor entry relationships | ☐ |
| 122 | PERSON — "Right now" card, `Married to <partner link> — wed day N.` (only if partner alive; widowed reads in "Island life" instead) | `renderPerson` L2198–2225 | link row | 10 s re-render | yes | Infobox (6) | Survivor entry relationships | ☐ |
| 123 | PERSON — "Right now" card, exile line: `Exiled from the camp since day N — living alone at the cliffs.` | `renderPerson` L2226–2230 | text | 10 s re-render | no | Chip (8.2) | Survivor entry status chip | ☐ |
| 124 | PERSON — "Right now" card, divider, then doing+why sentence (`Aliveness.activitySentence` + `activityWhy`, joined with comma/period) | `renderPerson` L2231–2249, `joinDoingWhy` L1457–1472 | text | 10 s re-render | no | Log line (6) | Survivor entry "Right now" | ☐ |
| 125 | PERSON — "Right now" card, newest VISIBLE thought line (`Name thinks: "…"`, sleep-stint-hidden thoughts skipped) | `renderPerson` L2250–2265 | thought line | 10 s re-render | yes — name → self page | Log line (6) | Survivor entry timeline | ☐ |
| 126 | PERSON — "Right now" card, companion block: `Alone right now.` OR `With <person link> right now.` OR `Talking with <person link>:` + up to 3 recent dialogues, each with time line + alternating speaker lines `Name: "…"`, sleep-hidden exchanges filtered | `renderPerson` L2266–2345 | dialogue block | 10 s re-render | yes — companion link | Log line (6) | Survivor entry timeline / relationships | ☐ |
| 127 | PERSON — "Right now" card, `Small moments:` label + up to 3 newest unique MOMENT entries (`• text`), sleep-hidden filtered | `renderPerson` L2346–2370 | text list | 10 s re-render | no | Log line (6) | Survivor entry timeline | ☐ |
| 128 | PERSON — "Island life" section (only when ≥1 line applies): one joined paragraph from FaithArt, Livelihood, NightSenses, LoveGriefPower, Play, MindDepths, SkyTime, Arrivals (quarantine/visitor/departed/newcomer line), Ecology summaries | `renderPerson` L2372–2394, `arrivalsPersonLine` L4301–4320 | text | 10 s re-render | no | Body text | Survivor entry sections (each system keeps its own section too) | ☐ |
| 129 | PERSON — Ends-of-life section (title from `EndsOfLife.sectionTitle`, e.g. growing-up / old-age): summary line (child learning + teacher, or elder frailty/memory/carer) | `renderPerson` L2396–2406 | text | 10 s re-render | no | Body text | Survivor entry section "Ends of life" | ☐ |
| 130 | PERSON — "Clothes & stores" card, outfit line: `Clothing.outfitSummary + "."` | `renderPerson` L2408–2414 | text | 10 s re-render | no | Infobox (6) | Survivor entry infobox / inventory | ☐ |
| 131 | PERSON — same card, pain line (only if pain > 0): `In pain (N / 100)` + `— too much to work.` if ≥ 50 | `renderPerson` L2415–2419 (`Pain.level`) | int 0–100 | 10 s re-render | no | Vitals bar + stat chip | Survivor entry vitals | ☐ |
| 132 | PERSON — same card, immune line: `Immune strength N / 100 · immune to a, b, …` | `renderPerson` L2420–2429 | text | 10 s re-render | no | Vitals bar + stat chip | Survivor entry vitals | ☐ |
| 133 | PERSON — same card, personal store line: `Personal store: <Planning.describeStores>.` | `renderPerson` L2430 | text | 10 s re-render | no | Infobox (6) | Survivor entry inventory | ☐ |
| 134 | PERSON — same card, slow-sickness line (`SlowSickness.summary`: vitamin C / salt / iodine / Rosa-Frank arcs; empty → omitted) | `renderPerson` L2431–2435 | text | 10 s re-render | no | Body text | Survivor entry conditions section | ☐ |
| 135 | PERSON — same card, per manifested infection line: `Ill with <kind> — <source>.` | `renderPerson` L2436–2441 | text | 10 s re-render | no | Alert banner (9.6) | Survivor entry conditions section | ☐ |
| 136 | PERSON — "Body — tap a part" section: BodyDiagramView 330dp tall (17 tappable regions: Eyes, Nose, Mouth & teeth, Ears, Head & brain, Neck, Chest & heart & lungs, Abdomen & organs, Left/Right arm, Left/Right hand & fingers, Left/Right leg, Left/Right foot & toes, Skin (whole body); region fill colour = worst part condition; labels head/chest/abdomen/arm/hand/leg/foot/skin drawn on figure) | `renderPerson` L2443–2455, `BodyDiagramView.java` L53–215 | diagram | on tap / 10 s | yes — tap region → part detail (row 137) | Generic entity page (9.1) | Survivor entry "Body" section (keep tap-to-detail) | ☐ |
| 137 | PERSON — part-detail panel under diagram (default: worst region): region title (16sp bold) + per-part row `displayName … N%` (value coloured by `healthColor`) + conditions touching those parts (`Type — part · severity N% — note`) + teeth special: `N of 32 teeth healthy.` + up to 10 worst teeth `name — N%` | `showPartDetail` L2693–2762, `worstRegionIndex` L2669–2691 | list | on tap | no | Data table (8.6) | Survivor entry "Body" section → All data | ☐ |
| 138 | PERSON — "Conditions" section (only when non-empty): per condition `Type — part · severity N% · being treated/untreated — note` | `renderPerson` L2457–2472 | list | 10 s re-render | no | Data table (8.6) | Survivor entry conditions section | ☐ |
| 139 | PERSON — "Vitals" card kv rows: Core temp (F); Heart rate `N bpm`; Blood pressure `N / N`; Blood sugar `N mg/dL`; Hydration `N%`; Blood oxygen `N%`; Energy `N%` | `renderPerson` L2474–2487 | kv values | 10 s re-render | no | Vitals bar + stat chip (8.2) | Survivor entry Vitals (5.3) — health % is the key number | ☑ |
| 140 | PERSON — "Needs (100 = satisfied)" card, 9 bar rows: Hunger, Thirst, Sleep, Warmth, Shelter, Safety, Social, Hygiene, Comfort (each 0–100, good-high colour) | `renderPerson` L2489–2501 | bars 0–100 | 10 s re-render | no | Vitals bar (6) | Survivor entry Vitals (5.3) | ☑ |
| 141 | PERSON — "Mind" card: `Will to live — N / 100` (17sp bold) + full-width bar + note (`Has given up…` / `Withdrawing…` / `Hope is wearing thin.` / `Still holding on.`) + divider | `renderPerson` L2503–2521 | bar + text | 10 s re-render | no | Key number + Vitals bar (5.3) | Survivor entry Vitals / Mind | ☐ |
| 142 | PERSON — "Mind" card, 6 bar rows: Mood, Stress, Fear, Hope, Morale (good-high); Homesick, Grief (bad-high) — note: 7 rows listed in code (Mood, Stress, Fear, Hope, Morale, Homesick, Grief) | `renderPerson` L2522–2528 | bars 0–100 | 10 s re-render | no | Vitals bar (6) | Survivor entry Mind section | ☑ |
| 143 | PERSON — "What they're thinking" section: up to 8 newest unique thoughts, each `Day N, h:mm AM/PM` + `"text"` italic, sleep-hidden filtered; omitted when none | `addThoughtsSection` L1557–1585 | list | 10 s re-render | no | Log line (6) | Survivor entry timeline | ☐ |
| 144 | PERSON — "Dreams" section: up to 6 newest unique dream log entries, time + `"text"` italic; omitted when none | `addDreamsSection` L1587–1609 | list | 10 s re-render | no | Log line (6) | Survivor entry timeline | ☐ |
| 145 | PERSON — "Reflections" section: up to 6 newest unique thoughts with trigger `reflection`, time + `"text"` italic; omitted when none | `addReflectionsSection` L1611–1637 | list | 10 s re-render | no | Log line (6) | Survivor entry timeline | ☐ |
| 146 | PERSON — "Who they are" card (age > 0 only; omitted if no values/fears/conflicts): `Values X and Y most. Attachment: <attachment>.` + `Afraid of: <first fear>.` + `Wants: <first desire>.` + per mark `Carries: <mark text>` | `addInnerLifeSection` L1639–1676 | text | 10 s re-render | no | Infobox (6) | Survivor entry traits/infobox (5.3 Traits chips) | ☐ |
| 147 | PERSON — "Inner conflicts" card: per conflict `Name — <describe(person)>` | `addInnerLifeSection` L1667–1675 | list | 10 s re-render | no | Body text | Survivor entry Mind section | ☐ |
| 148 | PERSON — "Carried ashore" section (only when non-empty): one `·`-joined line of supplies/conditions — metformin pills, inhaler puffs, cigarettes, EpiPen, reading glasses, type 2 diabetes, asthma, smoker, shellfish allergy, bad knees | `renderPerson` L2530–2549 | text | 10 s re-render | no | Infobox (6) | Survivor entry inventory / infobox | ☐ |
| 149 | PERSON — "Skills — learned only by doing" section: babies → `Too young to have skills yet.`; else all 16 skills sorted best-first, each a bar row (0-value + 0 attempts → grey track bar) + `N attempts` small line when attempted | `renderPerson` L2551–2582 | bars + counts | 10 s re-render | no | Data table (8.6) | Survivor entry Skills section (9.7) | ☑ |
| 150 | PERSON — "Family & blood" card: `Genetics.describeInheritance` line (if any) + island-speech line (`They speak generation N island speech — fire is 'x', the sea is 'y'.`, only when lexicon generation > 0) + venerated-founder line (only if this person is most venerated) + fallback `Born before the island — no island family yet.` | `renderPerson` L2584–2607 | text | 10 s re-render | no | Infobox (6) | Survivor entry relationships / Codex → Language | ☐ |
| 151 | PERSON — "What they own & owe" card: owned tools (`Name (lent to X until day N)`) + owned structures (`Type at Place`); empty → `Owns nothing yet — everything is shared.`; debt lines `Owes X N meal(s).` / `X owes <me> N meal(s).` (debt ≥ 8, 8 = 1 meal) | `renderPerson` L2609–2646 | list | 10 s re-render | no | Infobox (6) | Survivor entry inventory + relationships | ☐ |
| 152 | PERSON — "Relationships" card: one row per other person ever — person link + `— affinity +N, trust +N (word)` + `· died` if dead | `renderPerson` L2648–2675 | list | 10 s re-render | yes — name → person page | Data table (8.6) | Survivor entry relationships (5.3) | ☑ |
| 153 | PERSON — "Memories" section (only when non-empty): newest-first `• <memory>` lines | `renderPerson` L2677–2685 | list | 10 s re-render | no | Log line (6) | Survivor entry timeline | ☐ |
| 154 | PERSON — "Their log" section: up to 50 newest log entries for this person (`addLogRows`, cap 50) or `Nothing in the log about <FirstName> yet.` | `renderPerson` L2687–2696 | log lines | 10 s re-render | yes — names link | Log line (6) | Survivor entry timeline (5.3) | ☑ |
| 155 | PERSON — categories footer: first name + background (or first name only) | `renderPerson` L2697–2701 | footer links | static | yes — search | Search (5.6) | Survivor entry footer | ☐ |
| 156 | MEMORIAL (dead person page; header/infobox from rows 111–115, then this body) — memorial picture 220dp (`Death / memorial` event image; missing → skipped) | `renderMemorial` L2764–2774 | image | static | no | Illustration (5.5) | Survivor entry (deceased) | ☐ |
| 157 | MEMORIAL — card: `Died on Day N, h:mm AM/PM` (17sp bold) + `Cause: <cause>.` + death note sentence + `Arrived on the island on day 1, aged N · background.` + grave description (if any) + last words (`EndsOfLife.lastWordsOf`, if any) | `renderMemorial` L2795–2833 | text | static | no | Entry card (6) | Survivor entry (deceased) | ☐ |
| 158 | MEMORIAL — "Final readings" card kv rows: Health `N% — <worst condition>`; Will to live `N / 100`; Core temp (F); Heart rate `N bpm` | `renderMemorial` L2835–2844 | kv values | static (frozen at death) | no | Infobox (6) | Survivor entry (deceased) → All data | ☐ |
| 159 | MEMORIAL — "Remembered by" section: person links of living people whose memories mention this person's first name, or `No one on the island carries a memory of <FirstName> yet.` | `renderMemorial` L2846–2861 | links / text | 10 s re-render | yes | Relationships (5.3) | Survivor entry (deceased) | ☐ |
| 160 | MEMORIAL — dead page reuses: Memories section, "What they were thinking", Dreams, Reflections, Inner life, "Their log" (cap 50), categories footer | `renderMemorial` L2863–2896 | sections | 10 s re-render | yes — names link | Log line (6) | Survivor entry (deceased) timeline | ☐ |
| 161 | MEMORIAL — departed variant (sailed away): card `Sailed away on Day N…` (17sp bold) + `Fate unknown — no rescue, no return, no word since.` + depart note + `Arrived on the island on day 1, aged N · background.`; NO final readings, NO grave; then "Remembered by" + Memories + Thoughts/Dreams/Reflections/Inner life + "Their log" + categories | `renderMemorial` L2775–2794 | text + sections | static | yes — rememberer links | Entry card (6) | Survivor entry (departed) | ☐ |

| 162 | PLACE — "Undiscovered" error page: title + `The group has not found this place yet. It will appear here once they do.` | `renderPlace` L2934–2939 | error text | on undiscovered | no | Undiscovered state (5.5) | Place entry silhouette + `???` (5.5) | ☑ |
| 163 | PLACE — infobox rows: People here (count); Resources (count of PLACE_RESOURCES entries) | `renderPlace` L2940–2965 | int | 10 s re-render | no | Key number + Infobox (5.5) | Place entry: danger level is doc key number — NOT shown today (no danger field exists in sim; see (b) B-9) | ☑ |
| 164 | PLACE — place picture in infobox + caption `Discovered Day N, h:mm AM/PM.` or `Known since day 1.` | `renderPlace` L2940–2965 | image + caption | on render | no | Illustration (5.5) | Place entry | ☑ |
| 165 | PLACE — description body text (static per-place text in `PLACE_DESCRIPTIONS`, 8 places) | `renderPlace` L2966–2967 | text | static | no | Body text | Place entry | ☑ |
| 166 | PLACE — atmosphere line (`NightSenses.atmosphere`: what the place smells/sounds like today; gated `V17_G5`) | `renderPlace` L2968–2970 | text | 10 s re-render | no | Body text | Place entry | ☑ |
| 167 | PLACE — sacred-ground lines (if `FaithArt.isSacred`): `Sacred ground: <reason>.` + shrine description line (if shrine with description) | `renderPlace` L2971–2977 | text | 10 s re-render | no | Body text | Place entry / Camp sacred places | ☑ |
| 168 | PLACE — Jungle ruins lines (if `ruinsFound`): ruins text + link `The island's past — ruins, carvings, and old bones` | `renderPlace` L2978–2986 | text + link | 10 s re-render | yes | Body text | Place entry → Past page | ☑ |
| 169 | PLACE — Beach wreck lines (if `wreckPiecesFound > 0`): `Pieces of the wreck's story have washed up here: N of 6 found.` (+ `The boat was the MARISOL.` when complete) + link `The wreck's story — every piece found so far` | `renderPlace` L2987–2996 | text + link | 10 s re-render | yes | Body text | Place entry → Past page | ☑ |
| 170 | PLACE — "Who is here now" section: activity row per living person here, or `No one is here right now.` | `renderPlace` L2998–3008 | list | 10 s re-render | yes — name/place links | Roster row (5.2) | Place entry | ☑ |
| 171 | PLACE — "Resources here" card kv rows (per static PLACE_RESOURCES list): resource name → quantity (fresh water in whole gallons, others `%.0f`) | `renderPlace` L3010–3023 | kv numbers | 10 s re-render | no | Data table (8.6) | Place entry resources | ☑ |
| 172 | PLACE — "Built here" section: one card per structure at this place — `Type · condition N% · built day N` + description small line | `renderPlace` L3025–3044 | cards | 10 s re-render | no | Entry card (6) | Place entry → Structures | ☑ |
| 173 | PLACE — "The small world here" card (only when non-empty): named trees (`Name (stage)`), ant colonies (`Name — an ant colony`), uncaught notable fish (`Name — a notable fish`) | `renderPlace` L3050–3069 | list | 10 s re-render | no | Body text | Place entry / Codex → Small world | ☑ |
| 174 | PLACE — "What happened here" section: up to 20 log entries whose text mentions the place name, or `Nothing in the log mentions this place yet.` | `renderPlace` L3046–3049, L3070–3080 | log lines | 10 s re-render | yes — names link | Log line (6) | Place entry timeline | ☑ |
| 175 | PLACE — categories footer: place name + Beach/Jungle/Stream | `renderPlace` L3081–3085 | footer links | static | yes — search | Search (5.6) | Place entry footer | ☑ |
| 176 | FACTION — "No such faction" error page: title + `That group no longer exists — or never did.` | `renderFaction` L3086–3092 | error text | on bad id | no | Error (9.8) | Faction entry error state | ☑ |
| 177 | FACTION — infobox rows: Formed `Day N, h:mm AM/PM`; Members (count); Status `Active` / `Merged` / `Fallen apart`; picture = "Faction forming" event image | `renderFaction` L3093–3113 | text / image | 10 s re-render | no | Key number + Infobox (9.7) | Faction entry: Members = key number | ☑ |
| 178 | FACTION — inactive notice: `This group has fallen apart. Its members went their own ways.` | `renderFaction` L3114–3117 | text | static | no | Status chip (8.2) | Faction entry status | ☑ |
| 179 | FACTION — merged notice row: `Merged into <faction link>` | `renderFaction` L3118–3139 | link row | static | yes | Link (3.1) | Faction entry | ☑ |
| 180 | FACTION — "Members" section: person link + `· died` if dead per member id; empty → `No members left.` | `renderFaction` L3141–3158 | list | 10 s re-render | yes | Roster row (5.2) | Faction entry members | ☑ |
| 181 | FACTION — "Shared beliefs" card: `• <belief>` per belief | `renderFaction` L3160–3167 | list | 10 s re-render | no | Chip (8.2) | Faction entry beliefs | ☑ |
| 182 | FACTION — "Tensions" card: per tension — other-faction link + `— <tension text>` (or plain body text if other faction gone) | `renderFaction` L3169–3194 | list | 10 s re-render | yes | Body text | Faction entry tensions | ☑ |
| 183 | FACTION — "Power" section (gated `V17_G6`): card with `LoveGriefPower.factionPowerLine` (leader, weight, demagogue influence) | `renderFaction` L3196–3204 | text | 10 s re-render | no | Body text | Faction entry power | ☑ |
| 184 | FACTION — "In the log" section: up to 20 FACTION-category entries mentioning the faction name, or `Nothing in the log about this group yet.` | `renderFaction` L3206–3219 | log lines | 10 s re-render | yes — names link | Log line (6) | Faction entry timeline | ☑ |
| 185 | FACTION — categories footer: active name and/or first member's first name, else `Raft` | `renderFaction` L3220–3222 | footer links | static | yes — search | Search (5.6) | Faction entry footer | ☑ |
| 186 | TOOL — "No such tool" error page: title + `That tool is gone — broken, lost, or never made.` | `renderTool` L3224–3229 | error text | on bad index | no | Error (9.8) | Tool entry error state | ☑ |
| 187 | TOOL — infobox rows: Condition `N%`; Owner (full name or `Shared`); picture = thing image by tool type name | `renderTool` L3230–3250 | int / text / image | 10 s re-render | no | Key number + Infobox (5.5) | Tool entry: Condition % = key number (or stock — tools have no stock; see (b) B-9) | ☑ |
| 188 | TOOL — description body text (if non-empty) | `renderTool` L3251–3253 | text | static | no | Body text | Tool entry | ☑ |
| 189 | TOOL — owner row: `Made by <owner link>` or `A shared camp tool — anyone may use it.` | `renderTool` L3254–3269 | link row / text | 10 s re-render | yes | Infobox (6) | Tool entry | ☑ |
| 190 | TOOL — link `All tools & food stores` (→ Camp page) | `renderTool` L3270–3274 | link | static | yes | Navigation (4) | Tool entry → Camp | ☑ |
| 191 | TOOL — categories footer: tool type name + owner's first name (if any) | `renderTool` L3275–3284 | footer links | static | yes — search | Search (5.6) | Tool entry footer | ☑ |
| 192 | FOOD — header "Food stores" (no infobox) + totals card kv rows: Meals in store; Water stored (gallons); Salvage meals left | `renderFood` L3287–3299 | kv numbers | 10 s re-render | no | Key number + Infobox (5.5) | Item/Codex entry: stock = key number (5.5); totals → Island home sheet | ☑ |
| 193 | FOOD — empty state: `The stores are empty.` (+ categories Raft/Book) | `renderFood` L3314–3320 | empty text | 10 s re-render | no | Empty state (9.8) | Food entry empty state | ☑ |
| 194 | FOOD — "By kind" section: one card per stored food kind (alphabetical, spoiled excluded): kind name (body) + kv Meals (if > 0) + kv Gallons (if litres > 0) + kv Spoils (`Nd Nh left` / `does not spoil` / `spoiled`) from earliest expiry | `renderFood` L3300–3356 | cards | 10 s re-render | no | Data table (8.6) | Codex → Items (per-kind entry) | ☑ |
| 195 | FOOD — footnote: `Spoiled food is thrown out every hour. Fish keeps 1 day raw, 2 days cooked; fruit keeps 3 days.` | `renderFood` L3357 | small text | static | no | Caption (3.2) | Food entry footnote | ☑ |
| 196 | FOOD — categories footer: up to 3 stored kind names, else Raft/Book | `renderFood` L3358–3359 | footer links | static | yes — search | Search (5.6) | Food entry footer | ☑ |
| 197 | CAMP — "Structures" section: empty → `Nothing built yet — no shelter, no fire pit.`; else one card per structure — thing picture 120dp (if any) + name (16sp bold) + `at <Place link>` + Condition bar row (with `%`) + `Owned by <FirstName>.` (if owner) + `Built day N — <description>` | `renderCamp` L3360–3410 | cards | 10 s re-render | yes — place link | Entry card (6) | Camp entry structures (9.7 Building) | ☑ |
| 198 | CAMP — "Sacred places" section (only when `FaithArt.sacredPlaces` non-empty): per place `Place — reason.` + shrine description sentence; footer small `N shrine(s) built, tended M time(s).` | `renderCamp` L3412–3437 | card | 10 s re-render | no | Body text | Camp entry sacred places | ☑ |
| 199 | CAMP — "Leaving the island" section: `Escape.escapeSummary + "."` + link `Open the escape page — raft, signal fire, SOS, sightings` | `renderCamp` L3439–3445 | text + link | 10 s re-render | yes | Body text | Camp entry → Escape page | ☑ |
| 200 | CAMP — "What they know" section: `Knowledge.knowledgeSummary` + link `Open the knowledge page — crafts, knowers, books` | `renderCamp` L3447–3453 | text + link | 10 s re-render | yes | Body text | Camp entry → Knowledge page | ☑ |
| 201 | CAMP — "The camp's ways" card: customs line (or `No weddings, trials or councils yet — the camp is still finding its ways.`) + `N will(s) made.` + `N hoard(s) found.` + `N debt(s) repaid.` + per trial `Trial: <FirstName> — <charge> (<verdict>).` | `renderCamp` L3455–3477 | card | 10 s re-render | no | Body text | Camp entry customs | ☑ |
| 202 | CAMP — "The small world" card: `SmallWorld.summary` + `Forest.summary` | `renderCamp` L3479–3485 | text | 10 s re-render | no | Body text | Camp entry / Codex → Small world | ☑ |
| 203 | CAMP — "Making a living" card: one body line per `Livelihood.campLines` (tools by tier, kiln/pots, crafts, farm plots, pets) | `renderCamp` L3487–3494 | list | 10 s re-render | no | Body text | Camp entry livelihood | ☑ |
| 204 | CAMP — "Tools" section: one-line wear summary `ToolWear.describeTools + "."`; empty → `No tools yet.`; else per tool row — tool link + `— condition N% · owned by X / shared · lent to Y until day N · taken without asking` | `renderCamp` L3496–3547 | list | 10 s re-render | yes — tool link → tool page | Data table (8.6) | Camp entry tools | ☑ |
| 205 | CAMP — "Food & water" section: `FoodLocation.summary` + `Salt in store: N lb.` + link `<N meals> · <N gallons> — open food stores` | `renderCamp` L3549–3563 | text + link | 10 s re-render | yes | Body text | Camp entry → Food page | ☑ |
| 206 | CAMP — "Wildlife" card kv rows (all 6): Birds, Crabs, Fish, Pigs, Snakes, Insects → count each | `renderCamp` L3565–3571 | kv numbers | 10 s re-render | no | Data table (8.6) | Camp entry wildlife / Codex → Animals | ☑ |
| 207 | CAMP — "Graves" section: empty → `No graves yet.`; else card with one `Decomposition.graveDescription` line per grave | `renderCamp` L3573–3585 | list | 10 s re-render | no | Body text | Camp entry graves | ☑ |
| 208 | CAMP — categories footer: first structure type name (if any) + Raft + Book | `renderCamp` L3586–3592 | footer links | static | yes — search | Search (5.6) | Camp entry footer | ☑ |
| 209 | ESCAPE — intro body: `Nobody has ever been rescued from this island. A raft can still be built…` | `renderEscape` L3594–3600 | text | static | no | Body text | Escape entry intro | ☐ |
| 210 | ESCAPE — "The raft" card: voyage state (`Out at sea with A, B aboard — N% seaworthy, N meals and N gal of water aboard.`) OR completed raft (`A raft waits on the beach, N% seaworthy.`) OR in-progress (`A raft is taking shape — stage N of 4 (quality N%).` + `Being built by A, B.`) OR `No raft yet.`; plus counts line `N raft(s) started, N finished, N launch(es): N sailed away, N lost at sea, N came back, N died at sea.` | `renderEscape` L3602–3631 | text | 10 s re-render | no | Key number + Body text (9.7 Rescue) | Escape entry: raft stage/seaworthiness = key number | ☐ |
| 211 | ESCAPE — "Signal fire & SOS" card: `Escape.signalSummary` + `Fuel N%.` (if signal built) + `Escape.sosSummary` | `renderEscape` L3633–3641 | text | 10 s re-render | no | Body text | Escape entry signal | ☐ |
| 212 | ESCAPE — "Ships on the horizon" card: `N ship(s) passed, N seen.` + last-sighting line (`Last sighting: day N — hope moved +N.`, if seen) + `N plane(s) seen and gone.` | `renderEscape` L3643–3653 | text | 10 s re-render | no | Body text | Escape entry ships | ☐ |
| 213 | ESCAPE — "Those who sailed away" section: departed person link + `— sailed away day N.` each, or `No one has left the island yet.` | `renderEscape` L3655–3676 | list | 10 s re-render | yes | Roster row (5.2) | Escape entry departed | ☐ |
| 214 | ESCAPE — categories footer: Raft · Signal · Ship · Leaving | `renderEscape` L3677–3678 | footer links | static | yes — search | Search (5.6) | Escape entry footer | ☐ |
| 215 | KNOWLEDGE — intro body: `Knowledge lives in people here, not in books — and people die…` | `renderKnowledge` L3680–3686 | text | static | no | Body text | Knowledge entry intro | ☐ |
| 216 | KNOWLEDGE — "Crafts" card: one line per `Knowledge.Craft` — `Name — known by A, B.` / `no living knower — a book holds it` / `no one knows it fully — fragments remain` / `lost` / `never known` | `renderKnowledge` L3688–3710 | list | 10 s re-render | no | Data table (8.6) | Codex → Crafts/Recipes (9.7) | ☐ |
| 217 | KNOWLEDGE — "Books" section: empty → `No books left.`; else card with `Title (Craft) — condition N%.` per book | `renderKnowledge` L3712–3723 | list | 10 s re-render | no | Entry card (6) | Codex → Books | ☐ |
| 218 | KNOWLEDGE — "Knowers" section: per living person with any known/partial craft — person link + `— knows A, B; partly knows C.` (persons with nothing skipped entirely) | `renderKnowledge` L3725–3752 | list | 10 s re-render | yes | Data table (8.6) | Codex → Knowers / Survivor entry skills | ☐ |
| 219 | KNOWLEDGE — categories footer: Craft · Book · Lost | `renderKnowledge` L3753–3754 | footer links | static | yes — search | Search (5.6) | Knowledge entry footer | ☐ |
| 220 | PAST — infobox rows: Ruins (`Found day N` / `Not found yet`); Carvings (`N of <total> found`); Old bones (`N set(s) found, N buried`); The castaway before (`N of <total> lines read` / `Camp not found yet`); The wreck's story (`N of 6 pieces found`); After the end (`Day N`, only when population is 0) | `renderIslandPast` L4715–4744 | int / text | 10 s re-render | no | Key number + Infobox (5.5) | Past entry | ☐ |
| 221 | PAST — intro body: `This island was not empty when the ten arrived…` | `renderIslandPast` L4745–4749 | text | static | no | Body text | Past entry intro | ☐ |
| 222 | PAST — "The old ruins" section: not found → explainer; found → card `Old stone in the jungle… Found day N by <FirstName>. People lived here once, long ago.` | `renderIslandPast` L4751–4765 | text | 10 s re-render | no | Body text | Past entry ruins | ☐ |
| 223 | PAST — "Old carvings" section: none → explainer; else card `• <carving>.` per found carving | `renderIslandPast` L4767–4777 | list | 10 s re-render | no | Body text | Past entry carvings | ☐ |
| 224 | PAST — "Old bones" section: none → explainer; else card `N set(s) of old bones found by the ruins, N buried with stones on top, because someone should.` | `renderIslandPast` L4779–4788 | text | 10 s re-render | no | Body text | Past entry bones | ☐ |
| 225 | PAST — "The castaway before" section: not found → explainer; found → card with camp line (`…found day N by <FirstName>.`) + revealed message lines `Line N: "…"` + small `More of the message is still to be read — N line(s) left.` (or `The message carved in the wood has not been read yet…` when 0 revealed) | `renderIslandPast` L4790–4821 | text list | 10 s re-render | no | Body text | Past entry predecessor | ☐ |
| 226 | PAST — "The wreck's story" section: none → explainer (`Six pieces are out there…`); else card `Piece N: <text>.` per piece + whole-story line `The story is whole now: the boat was the MARISOL.` or small `N piece(s) of the story still to be found.` | `renderIslandPast` L4823–4844 | list | 10 s re-render | no | Body text | Past entry wreck | ☐ |
| 227 | PAST — "After the end" section: alive → explainer (not written yet); extinct → card with `emptyIslandSummary` + `The weather still turns, the forest still grows, the graves settle into the ground one by one. The log is still being written.` + link `Read the log — it is still being written` | `renderIslandPast` L4846–4864 | text + link | 10 s re-render | yes | Body text | Past entry after-the-end | ☐ |
| 228 | PAST — categories footer: Ruins · Wreck · Past | `renderIslandPast` L4865–4866 | footer links | static | yes — search | Search (5.6) | Past entry footer | ☐ |
| 229 | BEYOND — infobox rows: Distance `On the horizon`; Status (`Seen clearly day N` / `Too far to swim to`); Canoe (`A canoe waits on the beach` / `Being built (N%)` / `No canoe yet`); Canoe trips (count); Strangers (count) | `renderBeyond` L3669–3680 | text / int | 10 s re-render | no | Key number + Infobox (5.5) | Far-island entry | ☐ |
| 230 | BEYOND — intro body: `There is another island out there — low and green on the horizon…` + `Nobody has really looked at it yet. One clear morning, someone will.` (when not sighted) | `renderBeyond` L3681–3694 | text | static | no | Body text | Far-island entry intro | ☐ |
| 231 | BEYOND — "The canoe" card: built (`A dugout canoe waits on the beach, condition N%. On a calm day, two people can paddle it…`) / in progress (`A canoe is taking shape — N% hollowed, worked by <FirstName>.`) / none (with sighted-dependent hint); plus `N canoe(s) built, N broken or lost.` | `renderBeyond` L3696–3716 | text | 10 s re-render | no | Body text | Far-island entry canoe | ☐ |
| 232 | BEYOND — "Canoe trips" section: none → `No one has paddled to the far island yet.`; else card with up to 20 newest trips `Day N — A and B <outcome sentence>.` + totals line `N trip(s): N turned back, N lost, N injury(ies), N meals brought back.` | `renderBeyond` L3718–3752 | list | 10 s re-render | no | Log line (6) | Far-island entry trips | ☐ |
| 233 | BEYOND — "Missing at sea" section: none → `No one is missing.`; else person link + `— lost on the way to the far island, and not yet home.` per missing person | `renderBeyond` L3754–3772 | list | 10 s re-render | yes | Roster row (5.2) | Far-island entry missing | ☐ |
| 234 | BEYOND — "Signs of other people" card: `N smoke column(s) seen…, N broken canoe(s) washed up, N carved message(s) found.` + contact line or `Nothing yet — no smoke, no wreckage, no word…` | `renderBeyond` L3774–3788 | text | 10 s re-render | no | Body text | Far-island entry signs | ☐ |
| 235 | BEYOND — "Strangers from the far island" section: none → `No one has arrived from the far island yet.`; else person link + `— arrived from the far island.` / `— arrived…, died day N.` | `renderBeyond` L3790–3810 | list | 10 s re-render | yes | Roster row (5.2) | Far-island entry strangers | ☐ |
| 236 | BEYOND — "What happened here" section: up to 20 log entries mentioning "far island" or "canoe", or `Nothing in the log mentions the far island yet.` | `renderBeyond` L3812–3823 | log lines | 10 s re-render | yes — names link | Log line (6) | Far-island entry timeline | ☐ |
| 237 | BEYOND — categories footer: Far island · Canoe · Horizon | `renderBeyond` L3824–3825 | footer links | static | yes — search | Search (5.6) | Far-island entry footer | ☐ |

| 238 | WORKS — infobox rows: Projects (`N started, N finished`); The chronicle (`N entries`, + `, volume N` when > 1); Time capsules (`N sealed`) | `renderGreatWorks` L3913–3924 | int | 10 s re-render | no | Key number + Infobox (5.5) | Great-works entry | ☐ |
| 239 | WORKS — intro body: `Some things take longer than a life. A stone wall, a terraced hill…` | `renderGreatWorks` L3925–3932 | text | static | no | Body text | Great-works entry intro | ☐ |
| 240 | WORKS — "The projects" section: none → `No great work has been started yet…`; else one card per project — `Name — started day N by X. Finished day N by Y.` / `Paused at N% — too few hands, or too little food.` / `N% done.` + starter-died note + `Worked on by A, B and C.` | `renderGreatWorks` L3934–3968 | cards | 10 s re-render | no | Entry card (6) | Great-works entry projects (9.7 Building) | ☐ |
| 241 | WORKS — "The chronicle" section: none → `Nothing written yet…`; else `The book of the island holds N entries across M finished volume(s). The latest:` + card with up to 10 newest chronicle texts in quotes | `renderGreatWorks` L3970–3988 | text + list | 10 s re-render | no | Log line (6) | Great-works entry chronicle | ☐ |
| 242 | WORKS — "Time capsules" section: one card per TIME_CAPSULE project — `Name — sealed day N, to be opened day N. Inside: a, b and c.`; none → `No time capsule has been sealed yet…` | `renderGreatWorks` L3990–4010 | cards / text | 10 s re-render | no | Entry card (6) | Great-works entry capsules | ☐ |
| 243 | PLAY — infobox rows (7): Games invented; Contests held; Pranks played; Quiet moments; Games passed down; Jokes told; Shell gambles | `renderPlay` L4012–4024 | int | 10 s re-render | no | Key number + Infobox (5.5) | Play entry | ☐ |
| 244 | PLAY — intro body: `Not everything on the island is survival. Somebody invents a game…` | `renderPlay` L4025–4033 | text | static | no | Body text | Play entry intro | ☐ |
| 245 | PLAY — "The games" section: none → `No game has been invented yet…`; else one card per game — `Name — invented day N by <FirstName>. <rules> Played N time(s).` | `renderPlay` L4035–4056 | cards | 10 s re-render | no | Entry card (6) | Play entry games | ☐ |
| 246 | PLAY — "The contests" section: none → `No contest has been held yet.`; else card with up to 20 newest `Day N — <type>, won by <FirstName>.` | `renderPlay` L4058–4075 | list | 10 s re-render | no | Log line (6) | Play entry contests | ☐ |
| 247 | PLAY — "The pranks" section: none → `No prank has been played yet.`; else card with up to 20 newest `Day N — A played a prank on B. <reaction>` | `renderPlay` L4077–4096 | list | 10 s re-render | no | Log line (6) | Play entry pranks | ☐ |
| 248 | PLAY — "Shell gambling" section: none → explainer (`Nobody holds any shells from gambling yet…`); else card `<FirstName> holds N shell(s).` per holder with > 0 | `renderPlay` L4098–4118 | list / text | 10 s re-render | no | Body text | Play entry gambling | ☐ |
| 249 | MIND — infobox rows (8): Carrying now; Came through; Panics; Healing rites; Philosophers; Debates; Schisms; Claims tested | `renderMindDepths` L4120–4133 | int | 10 s re-render | no | Key number + Infobox (5.5) | Mind entry | ☐ |
| 250 | MIND — intro body: `The island does not only wear on the body. Somebody carries what happened after a death…` | `renderMindDepths` L4134–4143 | text | static | no | Body text | Mind entry intro | ☐ |
| 251 | MIND — "Carrying now" section: none → `Nobody is carrying anything heavy in their mind right now…`; else card per active condition — `<FirstName> — <kind words>, since day N. It is heavy right now. / It is there most days. / It is easing, slowly.` (severity ≥60 / ≥30 / else) | `renderMindDepths` L4145–4166, `mindKindWords` L4690–4700 | list | 10 s re-render | no | Entry card (6) | Mind entry conditions (9.7 Injuries and disease) | ☐ |
| 252 | MIND — "Came through" section: none → `Nobody has come through a hard time yet…`; else card `<FirstName> — <kind words>, and came through it, with help, by day N.` per recovered condition | `renderMindDepths` L4168–4187 | list | 10 s re-render | no | Log line (6) | Mind entry recoveries | ☐ |
| 253 | MIND — "Panics" section: none → `No fear has swept the camp yet.`; else card with up to 10 newest `Day N — a fear spread through the camp: <topic>. It is still moving… / It faded after N day(s).` | `renderMindDepths` L4189–4204 | list | 10 s re-render | no | Log line (6) | Mind entry panics | ☐ |
| 254 | MIND — "Faith healing" section: none → `No healing rite has been held yet.`; else card with up to 10 newest `Day N — <healer> held <rite> for <patient>, and it helped, a little. / did not help. They were grateful for the trying, even so.` | `renderMindDepths` L4206–4221 | list | 10 s re-render | no | Log line (6) | Mind entry healings | ☐ |
| 255 | MIND — "The first philosopher" section: none → `Nobody has asked the camp why yet.`; else `Day N — <FirstName> asked the camp: <question> Nobody had an answer. That was the beginning of something.` | `renderMindDepths` L4223–4233 | text | 10 s re-render | no | Body text | Mind entry philosopher | ☐ |
| 256 | MIND — "Debates" section: none → `No debate has been held yet.`; else card with up to 10 newest `Day N — A and B argued about <question>. Neither won. Both thought harder.` | `renderMindDepths` L4235–4250 | list | 10 s re-render | no | Log line (6) | Mind entry debates | ☐ |
| 257 | MIND — "Schisms" section: none → `The camp has not split over a belief yet.`; else card with up to 10 newest `Day N — the camp split over '<belief>'. N person(s) left to hold the new belief. They still share the fire.` | `renderMindDepths` L4252–4266 | list | 10 s re-render | no | Log line (6) | Mind entry schisms | ☐ |
| 258 | MIND — "Science" section: 0 tests → `Nobody has tested a belief yet — only held it.`; else `Someone kept count of the healing rites: <findings>. The rite helps sometimes…` | `renderMindDepths` L4268–4277 | text | 10 s re-render | no | Body text | Mind entry science | ☐ |
| 259 | SKY — infobox rows (10): Eclipses seen; Comets seen; Meteor showers; Solstices held; Great storms; Volcano stirrings; New land; Sea level (`+N mm` / `-N mm`); Epoch (name); Navigator (first name or `None yet`) | `renderSkyTime` L4587–4603 | int / text | 10 s re-render | no | Key number + Infobox (5.5) | Sky entry | ☐ |
| 260 | SKY — intro body: `The sky keeps its own calendar. The moon darkens and comes back…` | `renderSkyTime` L4604–4613 | text | static | no | Body text | Sky entry intro | ☐ |
| 261 | SKY — "The sky so far" body: nothing-yet explainer, or composed sentences for eclipses (count + last kind/day), comets (visible now / come and gone + name + count), meteor showers (count), solstices held (count, holy days) | `renderSkyTime` L4615–4653 | text | 10 s re-render | no | Body text | Sky entry sky | ☐ |
| 262 | SKY — "The deep time" body: epoch name + epochs seen + sea level (risen/fallen/about where it was; beach flooded / new sand gained) + great storms survived + volcano stirrings + new land risen (`<Islet name> has risen from the sea on day N`) | `renderSkyTime` L4655–4690 | text | 10 s re-render | no | Body text | Sky entry deep time | ☐ |
| 263 | SKY — "Navigation" body: navigator line (`<FirstName> can read the stars and steer by them… A crew with <FirstName> aboard comes home more often.`) or `Nobody can steer by the stars yet…`; plus `N other person(s) are learning the stars too.` when learners exist | `renderSkyTime` L4692–4713 | text | 10 s re-render | no | Body text | Sky entry navigation | ☐ |
| 264 | ARRIVALS — infobox rows (11): Newcomers arrived (total); Shipwreck survivors; Traders; Researchers; Missionaries; Navy patrols; Rescues offered; People departed; Trades done; Quarantined now; Visitors now | `renderArrivals` L4303–4319 | int | 10 s re-render | no | Key number + Infobox (5.5) | Arrivals entry | ☐ |
| 265 | ARRIVALS — intro body: `The ten were not the last people to reach this island. Wrecks wash up…` | `renderArrivals` L4320–4327 | text | static | no | Body text | Arrivals entry intro | ☐ |
| 266 | ARRIVALS — "Who has come" section: none → `No one new has come to the island yet…`; else card `• FirstName LastName — background (left on a rescue ship, day N) / (dead) / (quarantined at the cove).` per arrival id | `renderArrivals` L4329–4352 | list | 10 s re-render | no | Roster row (5.2) | Arrivals entry newcomers | ☐ |
| 267 | ARRIVALS — "Visitors now" section: none → explainer (fishing boat / research vessel, eat at the fire, sail on unless one asks to stay); else card `• FirstName LastName — a researcher, studying the island. / a fisher, trading fish for fruit.` per visitor | `renderArrivals` L4354–4370 | list | 10 s re-render | no | Roster row (5.2) | Arrivals entry visitors | ☐ |
| 268 | ARRIVALS — "Quarantine" section: never → explainer (14 days at the cove, eating separately); else counts `N person(s) have been quarantined; N release(s) so far.` + secondary-cases sentence + `Quarantined at the cove now: A, B.` | `renderArrivals` L4372–4405 | text | 10 s re-render | no | Body text | Arrivals entry quarantine | ☐ |
| 269 | ARRIVALS — "Rescue — the choice to leave" section: none → explainer (patrol only with a signal, years between ships, each adult decides, children go with mother); else `N rescue(s) offered. N person(s) stayed, N left. The last was the <ship name>, on day N.` | `renderArrivals` L4407–4424 | text | 10 s re-render | no | Body text | Arrivals entry rescue | ☐ |
| 270 | ECOLOGY — infobox rows (16): Rats arrived; Rats now; Rats trapped; Meals rats ate; Invasive arrivals; Predator visits; Pigs taken by predators; Reef bleachings; Fish lost to bleaching; Turtle seasons; Turtle eggs harvested; Turtle nests protected; Whales beached; Whale meals butchered; Wreck-reef grown (`a reef now` / `N%`); Saplings regrown | `renderEcology` L4427–4446 | int / text | 10 s re-render | no | Key number + Infobox (5.5) | Ecology entry | ☐ |
| 271 | ECOLOGY — intro body: `The island is one food web, not a set of separate counters…` | `renderEcology` L4447–4454 | text | static | no | Body text | Ecology entry intro | ☐ |
| 272 | ECOLOGY — "Rats" body: none → explainer; else colonies arrived + current rats + meals eaten + trapped count | `renderEcology` L4456–4473 | text | 10 s re-render | no | Body text | Ecology entry rats | ☐ |
| 273 | ECOLOGY — "Invasive species" body: none → explainer; else `Driftwood brought <kind> ashore, and it has spread to N% of its ground, thinning the jungle soil as it goes.` | `renderEcology` L4475–4484 | text | 10 s re-render | no | Body text | Ecology entry invasives | ☐ |
| 274 | ECOLOGY — "Predators" body: none → explainer; else hunts count + pigs taken + `A <kind> is hunting on the island now.` when active | `renderEcology` L4486–4502 | text | 10 s re-render | no | Body text | Ecology entry predators | ☐ |
| 275 | ECOLOGY — "Reef bleaching" body: none → explainer; else bleachings count + fish lost + `It is bleached now…` / `The reef has recovered, for now.` | `renderEcology` L4504–4520 | text | 10 s re-render | no | Body text | Ecology entry reef | ☐ |
| 276 | ECOLOGY — "Turtles" body: none → explainer (harvest vs protect choice); else seasons + eggs harvested + nests protected + `N protected nests will pay back as more turtles next year.` | `renderEcology` L4522–4533 | text | 10 s re-render | no | Body text | Ecology entry turtles | ☐ |
| 277 | ECOLOGY — "Beached whale" body: none → explainer; active → `A whale beached, and the camp is butchering it — N meals left on the carcass, N already cut and stored.`; past → `N whale(s) have beached here, and the camp butchered N meals from them. The best bones became tools.` | `renderEcology` L4535–4548 | text | 10 s re-render | no | Body text | Ecology entry whale | ☐ |
| 278 | ECOLOGY — "The wreck and the forest" body: wreck-reef state (reef now / N% grown / still a wreck) + saplings regrown + guano compost line (`Seabird guano has fed the soil — N measures of compost from the colonies on the cliffs.`, when > 0) | `renderEcology` L4550–4570 | text | 10 s re-render | no | Body text | Ecology entry wreck/forest | ☐ |
| 279 | LOG — header "The log" (no infobox) + small line `N entries, oldest first in the record — newest first here.` | `renderLog` L4852–4856 | text | 10 s re-render | no | Log line (6) | Log tab header | ☑ |
| 280 | LOG — full log rows, newest first, cap 300 (time line + thought/dream/moral/person-linked/plain variants + event thumbs; sleep-hidden waking entries filtered) | `renderLog` L4857, `addLogRows` L1467–1555 | log lines | 10 s re-render | yes — names link | Log line (6) | Log tab timeline (5.4) | ☑ |
| 281 | LOG — categories footer: Raft · Book · Beach | `renderLog` L4858–4859 | footer links | static | yes — search | Search (5.6) | Log tab footer | ☑ |
| 282 | LOG — entry categories shown (from `EventLog`): birth, death, health, food, water, fire, shelter, weather, discovery, social, faction, mind, thought, dream, moral, dialogue, moment, skill, craft, daily, milestone, departure (+ any other category string the engine logs) | `EventLog.java` L29–62, `addLogRows` L1467 | category label | 10 s re-render | no | Log line (6) | Log tab filters (5.4: All, Danger, Discoveries, Relationships, Deaths — filters do NOT exist today; see (c) C-9) | ☑ |
| 283 | LOG — archived entries: old entries compacted into `LogArchive` (90-day recent window, `RECENT_DAYS`); archive totals surface only via the away summary (`archivedSummarySince`) — the Log page itself shows only the live 300 newest | `EventLog.java` L120–162, `buildAwaySummary` L449–451 | behaviour | on render | no | Log line (6) | Log tab (archive reachable via away summary; flag for redesign — see (c) C-10) | ☑ |
| 284 | PICTURES — home hero / portrait / place / thing / event illustrations from `PictureBook` (bundled `assets/pictures/` + downloaded overlay `pictures/` in files dir, 8 KB LRU bitmap cache, max side 1024px); subjects: 10 portraits, 8 places, 8 things, 12 event subjects (Birth, Death/memorial, Discovery, Faction forming, Storm, First fire, Injury, Argument/fight, First big catch, Catch of fish, Night fear, Rescue); missing → skipped, never a placeholder | `PictureBook.java`, `renderHome` L1685, `renderPerson` L2035, `renderPlace` L2941, `renderTool` L3231, `renderMemorial` L2766, `renderFaction` L3094, `renderCamp` L3370, `addLogRows` L1483 | image | on render | no | Illustration (5.5) | Entity pages / Log thumbs (keep; Codex uses illustration per entry, 5.5) | ☐ |
| 285 | PICTURES — event-subject matching: log text keywords map an entry to an event picture (`PictureBook.eventSubject`, L266–368) — computed, display is the thumb in row 57 | `PictureBook.java` L266–368 | behaviour | on render | no | Log line (6) | Log thumbs | ☐ |
| 286 | PICTURES — picture requests: missing pictures are computed (`PictureRequests.computeMissing`: portraits for anyone without one, discovered-but-unpictured places, tools/structures/events named in the log) and written to `castaway-picture-requests.json` in the linked Drive folder during sync; request fields id/category/subject/description/requestedAt/status/fulfilledFile/fulfilledAt — the request list itself has NO on-screen UI in the app | `PictureRequests.java`, `DriveLink.sync` L279–460 | file (no UI) | on sync (hourly / manual) | no | Inspector (8.6) | Inspector panel (picture-request queue) — computed, display unconfirmed in-app | ☐ |
| 287 | DRIVE — SAF folder picker intent for the "Castaway Builds" Drive folder (folder id `1TlRhdFuNfVX5KxdLRQPjOx8yce43rOy5`); picker-refused message: `The Drive folder picker would not open on this phone — Drive may not allow folder access here. Pictures already in the app still work, and new ones can be added in a future update. You can try again later.` | `DriveLink.java` L69–83, L137–150, `MainActivity.openDriveFolderPicker` L580–605 | system picker + text | on tap | yes — picker | Settings sheet (8.6) | Settings sheet → Island pictures | ☑ |
| 288 | DRIVE — sync cadence: auto-sync when linked + permission held + last success > 1 hour ago (`SYNC_INTERVAL_MS = 3600_000`); manual "Sync pictures now" (More menu / home card); sync downloads new delivered pictures + fulfils requests + writes the request file back; re-renders only when something changed | `DriveLink.java` L83, L241–246, `MainActivity.maybeSyncPictures/syncPicturesNow` L542–578 | behaviour | hourly / on tap | yes (manual) | Settings sheet (8.6) | Island pictures section | ☑ |
| 289 | DRIVE — link-state error strings shown on home card (from `DriveLink.linkError`): permission lost / stored link invalid / folder would not open / request file unreadable / could not write or create request file / generic sync problem — exact wording lives in `DriveLink.java` L290–460 | `DriveLink.java` L205–216, L290–460 | error text | on sync / render | no | Alert banner (9.6) | Island pictures section | ☐ |
| 290 | SERVICE — foreground-service notification (ongoing, channel "Island simulation", IMPORTANCE_LOW): title `Castaway — Day N, HH:MM`, text `N alive · Fire lit` / `N alive · Fire out — needs remaking`, app icon; refreshed every tick (60 s); hidden (no-op) if `POST_NOTIFICATIONS` denied, service keeps running | `SimService.java` buildNotification/updateNotification; `strings.xml` notification_* | notification | every 60 s | yes — tapping notification opens the app (default launcher behaviour; no explicit PendingIntent set — verify in redesign) | Toast / notification (8.6) | System notification (keep text; tap → Island home) | ☐ |
| 291 | SERVICE — sim ticker: foreground service `dataSync`, START_STICKY, tick aligned to wall-clock minute boundaries, catch-up after Doze gaps, save every 5 ticks + on destroy + on task-removed; no wake locks, no exact alarms | `SimService.java` | behaviour | every 60 s | no | Control dock (8.6) — see (a): no user-facing speed control exists | Control dock (speed chips have NO counterpart — see (a)) | ☐ |
| 292 | BOOT — BootReceiver restarts SimService on BOOT_COMPLETED (failure → log only; next open catches up); no UI | `BootReceiver.java`, `AndroidManifest.xml` | behaviour | on boot | no | — (invisible) | No UI surface; keep behaviour | ☐ |
| 293 | APP — CastawayApp: only `SimStore.init(this)`; no UI | `CastawayApp.java` | behaviour | on launch | no | — (invisible) | No UI surface | ☐ |
| 294 | THEME — always-dark Wikipedia theme: `Theme.Castaway` parent `android:Theme.Material.NoActionBar`, identical in `values/` and `values-night/`; window bg #202122, text #EAECF0 / secondary #A2A9B1, card #2A2B2E, sea #1F4E5F, coral #FF6B35, sand #F2D8A7, palm #2E8B57, link blue #8AB4F8, bar track / divider #54595D; status + nav bar #202122, light bars false | `res/values/colors.xml`, `res/values/themes.xml` (night copies identical) | theme | static | no | Tokens (3.1) | Replace with Codex tokens (§3.1–3.2) | ☑ |
| 295 | STRINGS — `app_name` "Castaway"; notification title "Castaway", text "Castaway — the island keeps going", channel name "Island simulation", channel description "Keeps the island simulation running while the app is closed." | `res/values/strings.xml` | strings | static | no | Tokens (3.1) | Keep strings; channel name/description → Settings | ☑ |
| 296 | MANIFEST — portrait only, `configChanges="orientation|screenSize|keyboardHidden"`; permissions FOREGROUND_SERVICE, FOREGROUND_SERVICE_DATA_SYNC, POST_NOTIFICATIONS, RECEIVE_BOOT_COMPLETED; launcher activity MainActivity; service SimService (dataSync); receiver BootReceiver | `AndroidManifest.xml` (v1.8.5, vc22, minSdk 26, targetSdk 35) | manifest | static | no | — | Keep; notification permission prompt → Settings sheet | ☑ |
| 297 | AVATAR — AvatarView: coloured circle + white bold initials (first+last initial, `?` fallback), palette of 10 fixed hues by person id, grey #6B7280 when dead; 72×72dp on person page when no portrait exists | `AvatarView.java` | avatar | on render | no | Portrait (6) | Survivor entry portrait fallback (5.3) | ☐ |
| 298 | WEATHER ICON — WeatherIconView: canvas-drawn sun (8 rays), moon (with craters), cloud, rain (cloud + 6 drops), storm (cloud + yellow lightning bolt); inputs storm / rainMmPerHour>0.2 / night | `WeatherIconView.java` | icon | 10 s re-render | no | Icon (9.4) | Island home weather chip | ☐ |
| 299 | ISLAND MAP — IslandMapView: sea round-rect, sand island path, jungle blobs, stream polyline, cliffs circle; coral marker + text label per discovered place; tap within 22 virtual px of a marker → place page; undiscovered places not drawn at all | `IslandMapView.java` | map | 10 s re-render | yes — tap marker | Map (5.1) | Island home map | ☑ |
| 300 | BODY DIAGRAM — BodyDiagramView: front-figure outline with 17 regions (row 136), region fill = worst part condition colour, selected region outlined; face (eyes/mouth line) drawn over head; labels head/chest/abdomen/arm/hand/leg/foot + `skin — tap for whole-body skin`; tap → `onPartSelected(title, parts)` | `BodyDiagramView.java` L30–240 | diagram | on tap / 10 s | yes — tap region | Generic entity page (9.1) | Survivor entry "Body" section | ☐ |
| 301 | BODY DIAGRAM — region hit order: smallest-first (eyes/nose/mouth/ears before head) so small face features are tappable | `BodyDiagramView.java` L228–240 | behaviour | on tap | yes | — (interaction) | Survivor entry "Body" section | ☐ |
| 302 | TOOLTIPS — none found. Grep for `tooltip|setTooltip` across `src/`, `res/`, `AndroidManifest.xml`: zero hits. No hover text, no long-press help anywhere in the app. | grep, 2026-11-28 | (absent) | — | — | Tooltip (8.6) | Nothing to carry over; §8.8 "all existing tooltips" is vacuously satisfied | ☐ |
| 303 | KEYBOARD SHORTCUTS — none found. Grep for `KeyEvent|onKeyDown|dispatchKey|shortcut` across `src/` + `res/`: zero hits. Only keyboard surface is the search EditText (IME_ACTION_SEARCH) and the note-editor EditText. | grep, 2026-11-28 | (absent) | — | — | Settings sheet (8.6) | No shortcuts to list; §8.4 "keep existing shortcuts" is vacuously satisfied | ☑ |
| 304 | SOUNDS — none found. Grep for `sound|playSound|MediaPlayer|vibrat|Ringtone|AudioManager` across `src/`: zero hits (only the word "sounds" inside NightSenses prose). No sound, no haptics, no vibration anywhere. | grep, 2026-11-28 | (absent) | — | — | — | Nothing to carry over | ☐ |
| 305 | TOASTS — none found. Grep for `Toast` across `src/`: zero hits. The only transient user-facing message channel is the foreground-service notification (row 290) and the home-card error lines (rows 69–70). | grep, 2026-11-28 | (absent) | — | — | Toast (8.6) | Nothing to carry over; new toasts (8.6) are for future notices only | ☐ |
| 306 | DEBUG READOUTS — none on screen. No debug overlay, no inspector, no counters shown in the UI. Diagnostic counters exist in the engine only (`Sim.memoryComforts`, `Sim.resurfaces`, `Sim.usedTextHashes`, per-system counters) — computed, display unconfirmed. Logcat only (`Log.e/w/i` in MainActivity/SimService/SimStore/DriveLink). | grep + full read | (absent) | — | — | Inspector (8.6) | Inspector panel gets the engine counters (see (b) B-11) | ☐ |
| 307 | COUNTERS / LEGENDS — no legend anywhere (map has no legend; bar colours have no key; health-colour thresholds are code-only, `WikiUi.java`). Counters shown are the data themselves (log entry counts, project counts, infobox counts). No separate counter widget. | full read | (absent) | — | — | — | Add a legend only as new UI; nothing existing to preserve | ☐ |
| 308 | EMPTY STATES (catalogue) — "No one is left alive" (home + person list), "The stores are empty." (food), "Nothing built yet" (camp structures), "No tools yet.", "No graves yet.", "No one has left the island yet." (escape), "No books left.", "No game/contest/prank yet." (play), "No one is missing." (beyond), "No one new has come…" (arrivals), "Nothing in the log…" variants (place/faction/person), "No members left." (faction), "No one is here right now." (place), "No one has explored…" — see individual rows; all are plain body text, no icon, no action except where a link is listed | various | empty text | 10 s re-render | mostly no | Empty state (9.8) | Each screen's empty state per §9.8 (muted icon + one journal-voice line + action if one exists) | ☐ |
| 309 | UNDISCOVERED STATES — place page "Undiscovered" (row 162); map omits undiscovered places entirely (row 299); search skips undiscovered places (row 13); infobox picture/caption absent until discovered | various | behaviour | on render | no | Undiscovered state (5.5) | Silhouette + `???` per §5.5 | ☑ |

## 2. Reconciliation (a) — Sim controls that actually exist

Verified by grep over `src/com/castaway/sim/*.java` and a full read of `MainActivity.java`.

**The `paused` field is NOT a sim control.** `MainActivity.java` L199 declares `private boolean paused;`
— it is only the Activity lifecycle flag: set `false` in `onResume` (L267) and `true` in `onPause` (L290),
where it gates the 10-second UI `refreshRunnable` (L213–223). It never touches the simulation.
The sim itself cannot be paused, sped up, stepped, seeded, reset, saved, or loaded by the user at all:
it runs at fixed real time (1 real minute = 1 sim minute) via `SimService`, including while the app is
closed, and catch-up is automatic (`SimStore.advanceToNow()`). Grep for `play|pause|speed|step|seed|reset`
in `MainActivity.java` returns only lifecycle uses, the word "Play" (the v1.8 play system), `p.paused`
(a GreatWorks project field), and prose. **The design doc's Control-dock speed chips (1×/2×/4×/8×),
play/pause, step, day scrubber, seed, reset, save, load (§5, §8.6) have NO counterpart in the current
app. Do not invent them — the Control dock will be a new surface, and §8.8 "All existing controls work
from the Control dock" covers only the controls listed below.**

Complete list of real user-facing controls (every one is in the table above):

| # | Control | Where | What it does |
|---|---|---|---|
| A-1 | Hamburger → Pages menu (13 items) | Top bar, row 1/33 | Navigates to Home / Camp / Log / Escape / Knowledge / Food / Past / Works / Play / Mind / Sky / Arrivals / Ecology |
| A-2 | Pill search + search overlay | Top bar, rows 2, 8–19 | Free-text search over people, places, factions, tools, food, structures, keyword pages; max 25 hits |
| A-3 | Globe button | Top bar, row 4 | Home, scrolled to "The island" (map) |
| A-4 | "•••" → More menu | Top bar, rows 5, 34 | Link Drive folder / Sync pictures now / Refresh / About Castaway |
| A-5 | System back | Android, row 20 | Hide search → clear search → pop page → exit |
| A-6 | Talk / Edit / History / Watch | Article headers, rows 28–32 | Talk scrolls to section (or Log); Edit opens note editor; History → Log; Watch toggles + persists |
| A-7 | Note editor (Save/Cancel) | Row 31 | Per-page player note, persisted in `castaway-ui` prefs, shown under the tab row |
| A-8 | Category links (footer) | Row 36 | Opens search overlay with that term |
| A-9 | Every name/place/faction/tool link | Throughout | Navigates to that entity's page (page stack) |
| A-10 | Body-diagram region tap | Rows 136–137, 300–301 | Rebuilds the part-detail panel under the diagram (default: worst region) |
| A-11 | Island-map marker tap | Rows 89, 299 | Opens that place's page |
| A-12 | "Link Drive folder" / "Re-link Drive folder" / "Try syncing again" / "Sync now" / "Sync pictures now" | Rows 68–71, 287–288 | SAF folder picker; manual picture sync |
| A-13 | Refresh (More menu) | Row 34 | Re-renders the current page immediately |
| A-14 | About Castaway (More menu) | Row 35 | Info dialog, OK to dismiss |
| A-15 | Notification permission Allow / Not now | Row 27 | One-time Android 13+ runtime-permission prompt (asked once) |
| A-16 | Foreground-service notification (tap) | Row 290 | Opens the app (default behaviour; no explicit PendingIntent is set in code — verify during redesign) |

Not controls (frequently mistaken for them): the 10-second auto re-render (fixed, not user-settable);
the "While you were away" summary (read-only); Watch (a bookmark, not a sim control); the Drive
picture sync (a content sync, not a sim control); the boot receiver (automatic, no UI).

## 3. Reconciliation (b) — Data model mapping (doc §7 → actual engine fields)

Field lists below are taken from `sim/src/com/castaway/sim/engine/*.java` and `sim/ENGINE-API.md`.
"Shown" means at least one render path in `MainActivity.java` displays it (row numbers point at the table).
"Computed, display unconfirmed" means the field exists and is simulated/persisted, but no render path
was found that displays it — per §8.5 it belongs in the entity's "All data" (Tier 3) section.
"NO FIELD" means the doc's field has no engine counterpart at all.

### B-1. Survivor (doc §7) → `Person` (`Person.java`, `Body.java`, `Mind.java`, `Personality.java`)

| Doc field | Actual field(s) | Status |
|---|---|---|
| id | `Person.id` (int) | Shown (used for navigation; not printed as a number — put in All data) |
| name | `Person.firstName`, `lastName`, `fullName()` | Shown everywhere (rows 111–112) |
| portrait | NO SIM FIELD — `PictureBook.portraitFor(fullName)` (bundled/downloaded asset, rows 111, 284) | Shown; portrait is an asset lookup, not sim data |
| role (Fisher/Builder/Medic/Scout/Cook/Leader) | NO FIELD — no role exists. Closest: `Person.activity` (42-value enum, `Types.Activity`) and `Person.skills[]` (16 skills) | Shown as activity text (rows 116, 124) and skill bars (row 149). Role chips (§5.3) must be derived, not read — flag for the building agent |
| age | `Person.ageYears` (int), `ageDays` (island-born babies only) | Shown (rows 112–114) |
| origin | `Person.background` (one-line backstory) + `Person.notes` | Shown (rows 112, 157) |
| status (Exploring/Resting/Working/Injured/Missing/Deceased) | NO SUCH ENUM. Actual: `Person.alive` (bool), `departed` (bool), `exiled` (bool), `activity` (enum), `body.overallHealth()`, `mind.willToLive`; "Missing" exists only as `BeyondIsland.missing` list | Shown piecemeal (rows 113–115, 117, 123, 233). Status chips (§5.2) must be derived from these fields — flag |
| vitals.health/water/food/energy/morale (0–100) | health = `Body.overallHealth()` (computed from `Body.parts[87]` + conditions); water/food/energy/morale have NO single fields — closest are `Body.hydration`, `Body.hunger`/`thirst`, `Body.energy`, `Mind.morale` (each shown separately, rows 139–142) | Shown as Vitals + Needs + Mind bars. Doc's 5-number vitals row (§5.3) must map: health→overallHealth, water→hydration, food→hunger (inverted: 100=satisfied), energy→energy, morale→morale |
| skills {name, level 1–5} | `Person.skills[]` (double, 0–100 scale, `Types.Skill` 16 values) + `skillAttempts[]` (int) + `skillLastPracticedMinute[]` (long) | skills + attempts shown (row 149, sorted best-first, bars); `skillLastPracticedMinute` — computed, display unconfirmed |
| traits | `Mind.personality` — values family/faith/loyalty/ambition/freedom/kindness (top 2 shown), `fears[]` (first shown), `desires[]` (first shown), `marks[]` (all shown as "Carries:"), `attachment` (string) | Shown (row 146). NOT shown: `regrets[]`, `habits[]`, `humor`, `withdrawal`, `anger`, `caretaking`, `prayer`, `denial` (all computed, display unconfirmed) |
| location_id | `Person.location` (`Types.Place`, 8 values) | Shown (rows 113, 117, 170) |
| inventory {item_id, qty} | NO PER-PERSON INVENTORY LIST. Closest, all shown: "Carried ashore" supplies (`metforminPills`, `inhalerPuffs`, `cigarettes`, `hasEpiPen`, `hasGlasses`, `diabetic`, `asthmatic`, `smoker`, `shellfishAllergy`, `badKnees` — row 148), owned tools/structures (row 151), `Planning.describeStores` prose (row 133) | No doc-shaped inventory exists — flag; All data must carry the supply fields + owned items |
| relationships {survivor_id, bond −100..100} | `Person.affinity` / `trust` (Map<Integer,Double>, shown as `affinity +N, trust +N (word)`, row 152) + `RelationshipStore`/`Relationship` fields: `trust`, `resentment`, `attraction`, `rivalry`, `gratitude`, `debt` (debt shown ≥8 as meals owed, row 151), `secretsKnown[]`, `secretsTold[]`, `lastInteractionMinute` | affinity/trust/debt shown. `resentment`, `attraction`, `rivalry`, `gratitude`, `secretsKnown`, `secretsTold`, `lastInteractionMinute` — computed, display unconfirmed |
| day_joined | NO FIELD — founders are day 1 by construction; island-born have `ageDays` (birth minute is derivable from `ageDays` only approximately) | Not shown; do not invent — All data shows `ageDays` / "Arrived on the island on day 1" prose (rows 157, 161) |
| day_died | `Person.deathMinute` (long; day = minute/1440 + 1), `deathCause` (`Types.DeathCause`, 13 values), `deathNote` | Shown (rows 93, 114, 157) |
| — (extra, no doc slot) | `Person.female` (bool) — computed, display unconfirmed (never rendered; pronouns in prose are name-based) | All data |
| — (extra) | `Person.pregnant`, `dueMinute`, `babyId`, `motherId`, `fatherId`, `conceptionFatherId` | Shown (rows 118–121); `conceptionFatherId` — computed, display unconfirmed |
| — (extra) | `Person.childrenBackHome` (int) — computed, display unconfirmed | All data |
| — (extra) | `Person.partnerId`, `married`, `weddingMinute`, `exiled`, `exileMinute` | Shown (rows 122–123) |
| — (extra) | `Person.lastArgumentMinute`, `lastFightMinute`, `lastIntimacyMinute`, `lastMourningMinute` — computed, display unconfirmed (surface only indirectly via log/dialogue) | All data |
| — (extra) | `Person.birthDayOfYear`, `milestones` (int), `cycleStartMinute`, `conceptionMinute`, `pregnancyStage`, `lastAteMinute`, `lastDrankMinute`, `lastSleptMinute`, `givenUpSinceMinute`, `activityElapsed`, `activityMinutesLeft`, `activityTargetId`, `activityDetail` | `activityDetail` shown (rows 91, 116); all others computed, display unconfirmed |
| — (extra) | `Person.garments[]` (`Garment`) — shown only as `Clothing.outfitSummary` prose (row 130); individual garment fields — computed, display unconfirmed | All data (via outfit prose + garment rows) |
| — (extra) | `Person.needsGlasses`, `Person.quickTemper` (bool) — computed, display unconfirmed | All data |
| — (extra, Mind) | `Mind` Big Five: `openness`, `conscientiousness`, `extraversion`, `agreeableness`, `neuroticism` — computed, display unconfirmed | All data |
| — (extra, Mind) | `Mind.mood`, `stress`, `fear`, `hope`, `morale`, `homesickness`, `grief`, `willToLive` — shown (rows 113, 141–142) | Shown |
| — (extra, Mind) | `Mind.memories[]` (max 200, shown newest-first, row 153), `Mind.thoughts[]` (shown, rows 125, 143), `Mind.episodic[]` (`Memory`, max 200) — computed, display unconfirmed | Memories/thoughts shown; episodic list → All data |
| — (extra, Mind) | `Mind.lastThoughtMinute`, `thoughtWillDay`, `thoughtWillToday`, `despairStreak`, `lastComfortedMinute`, `lastTriggerMinute` (map), `lastMemoryComfortMinute` — computed, display unconfirmed | All data |
| — (extra, Body) | `Body.parts[87]` (`BodyPart`, 87 parts: head/brain, eyes, ears, nose, mouth, tongue, neck, chest, abdomen, heart, lungs, liver, stomach, intestines, kidneys, bladder, skin, spine, pelvis, arms, forearms, hands, 10 fingers, legs, feet, 10 toes, 32 teeth) — shown via diagram + part detail (rows 136–137) | Shown (worst-part default; teeth list capped at 10 worst — the other 22 teeth are in All data) |
| — (extra, Body) | `Body.coreTempC`, `heartRate`, `systolic`, `diastolic`, `bloodSugar`, `hydration`, `bloodOxygen`, `energy` — shown (row 139) | Shown |
| — (extra, Body) | `Body.hunger`, `thirst`, `sleep`, `warmth`, `shelter`, `safety`, `social`, `hygiene`, `comfort` (0–100, 100=satisfied) — shown as Needs bars (row 140) | Shown |
| — (extra, Body) | `Body.conditions[]` (`BodyCondition`: `type` 30-value `ConditionType`, `part`, `severity`, `onsetMinute`, `treated`, `note`) — shown (rows 135, 138, 137); `onsetMinute` — computed, display unconfirmed | Shown except onsetMinute → All data |
| — (extra, Body) | `Body.pain` (shown via `Pain.level`, row 131), `Body.immuneStrength`, `Body.immunities[]` (shown, row 132), `Body.teethLostMask` (long bitmask) — computed, display unconfirmed | All data |
| — (extra, Body) | `Body.bloodVolumeMl`, `Body.bloodWarnLevel` — computed, display unconfirmed | All data |

### B-2. Item (doc §7) → no unified Item type exists

| Doc field | Actual | Status |
|---|---|---|
| id | NO ID — tools are list indices (`sim.island.tools[i]`), food is aggregated by kind, structures are list entries | Shown via position/name; All data shows list index |
| name | `Tool.type` (`ToolType`, 8 values), `FoodItem.kind` (`FoodKind`, 9 values), `Structure.type` (`StructureType`, 11 values) | Shown (rows 187, 194, 197) |
| category (Food/Tool/Material/Medicine) | NO CATEGORY FIELD — kind/type enums only; medicine is not a category (conditions/treatment live in `BodyCondition` + `Knowledge.Craft`) | Not shown; do not invent categories — Codex groups by the existing enums |
| stock | Tools: count only (no per-type stock). Food: `FoodItem.meals` + `litres` aggregated by kind (rows 192, 194). Structures: count | Shown as aggregates |
| discovered_by / day_discovered | Places: `Island.discoveredMinute[]` (day shown, row 164); discoverer recorded only for ruins/predecessor camp (`IslandPast.ruinsDiscovererId`, `predecessorCampDiscovererId`). Tools/food/structures: NO discoverer fields | Shown where it exists; absent elsewhere — do not invent |
| — (extra, Tool) | `Tool.condition`, `ownerId`, `lentToId`, `lentUntilMinute`, `takenFromId`, `description` | Shown (rows 187–189, 204) |
| — (extra, FoodItem) | `FoodItem.meals`, `expiryMinute`, `litres` — shown (rows 192, 194); `mould`, `mouldStage`, `source`, `boiled`, `place`, `dried`, `salted` — computed, display unconfirmed | All data |
| — (extra, Structure) | `Structure.type`, `place`, `condition`, `builtMinute`, `ownerId`, `description` | Shown (rows 172, 197) |

### B-3. Location (doc §7) → `Types.Place` + `Island`

| Doc field | Actual | Status |
|---|---|---|
| id / name | `Types.Place` (8 values: BEACH, JUNGLE, STREAM, SPRING, CAVE, HILLTOP, CLIFFS, COVE) | Shown (rows 105, 163–165) |
| coordinates | NO FIELD — map marker positions are fixed virtual coordinates in `IslandMapView` (360×230 space, row 299), not sim data | Not shown; map pins are the location's position |
| terrain | NO FIELD — static prose in `PLACE_DESCRIPTIONS` (row 165) | Shown as prose |
| danger (0–5) | NO FIELD — no danger value exists anywhere in the sim | NOT shown anywhere. Doc §5.5 key number "danger level" has no source — flag: the building agent must either derive it (e.g. from wildlife/conditions) with Pedro's say-so or show `—` (§9.5), never invent a stored value |
| resources | Static `PLACE_RESOURCES` map (per place, 0–3 `Types.Resource`) + live quantities `Island.resources[]` (9 resources) | Shown (row 171) |
| explored | `Island.discovered[]` (bool) + `discoveredMinute[]` | Shown (rows 13, 162–164, 299) |

### B-4. Event (doc §7) → `EventLog.Entry`

| Doc field | Actual | Status |
|---|---|---|
| id | NO ID — list position only | Not shown |
| day, time | `Entry.minute` (long) → formatted `Day N, h:mm AM/PM` | Shown (row 56) |
| type | `Entry.category` (string; constants in `EventLog.java`: birth, death, health, food, water, fire, shelter, weather, discovery, social, faction, mind, thought, dream, moral, dialogue, moment, skill, craft, daily, milestone, departure) | Shown as the category label after the time (row 56, 282) |
| text | `Entry.text` (journal-voice sentence; uniqueness-enforced via `Sim.usedTextHashes`) | Shown (rows 52–58, 280) |
| links | NO LINKS FIELD — only `Entry.personId` (int, −1 = none); place/faction links are derived by text matching (place page) or category+name matching (faction page) | Person link shown (rows 52–55); no item/place links exist as data — flag |
| vital_changes | NO FIELD — vital changes are prose in the text, never structured deltas | Not shown; do not invent |
| — (extra) | `EventLog` archive (`LogArchive`, `RECENT_DAYS = 90`, `archivedCount`, `totalEntryCount`) | Shown only via away summary (row 65, 283); archive itself is not browsable — see (c) C-10 |

### B-5. Island (doc §7) → `Sim` + `Island`

| Doc field | Actual | Status |
|---|---|---|
| day | `Sim.dayNumber()` (0-based) + 1; `Sim.elapsedMinutes`; `Sim.startEpochMillis`, `seed`, `loadedVersion` | Shown (rows 29, 62) |
| time_of_day (Dawn/Day/Dusk/Night) | NO FIELD — derived: `Sim.hourOfDay()`, `isNight()` (hour < 6 or ≥ 18); island clock = device clock (`alignClockToDevice`) | Shown as `(day)`/`(night)` + time (row 29) |
| weather (Clear/Rain/Storm/Fog) | `Island.tempC`, `humidity`, `windKmh`, `rainMmPerHour`, `storm` (bool) — no "Clear/Fog" enum; fog does not exist as a state | Shown (rows 62, 72) |
| temperature_c | `Island.tempC` — displayed in Fahrenheit via `Units.temp` | Shown (rows 62, 72) |
| camp {food, water, shelter, morale} 0–100 | NO SUCH AGGREGATE. Actual: food = `Island.totalMeals()` (meals), water = `Island.storedWaterLitres()` (litres→gallons), shelter = structure count + per-person `Body.shelter` need, morale = per-person `Mind.morale` (no camp aggregate) | Shown as meals/gallons/counts (rows 62, 94–102). Doc §5.1 "Camp totals as progress bars" must be built from these raw values, not from a 0–100 camp object that does not exist — flag |

### B-6. Sim subsystems — what surfaces and what does not

Shown (at least one rendered line; row refs in table): `water` (WaterModel.summary, row 95),
`disease` (active manifested infections, rows 97, 135), `sanitation` (row 96), `decomposition`
(graves, rows 114, 157, 207), `forest` (summary, row 202; named trees, row 173), `smallWorld`
(summary, row 202; colonies/fish, row 173), `salt` (`saltKg` as "Salt in store", row 205),
`climate` (row 80), `customs` (rows 85, 201), `macro` (UV + climate + volcano, rows 77–79),
`escape` (rows 82, 199, 209–213), `outside` (rows 81, 212 — planes seen), `knowledge` (rows 83, 200, 215–218),
`generations` (row 84; lexicon + myth lines, row 150), `endsOfLife` (rows 129, 157),
`faithArt` (rows 86, 128, 167, 183, 198), `livelihood` (rows 86, 128, 203), `islandPast` (rows 67, 86, 220–227),
`nightSenses` (rows 86, 88, 128, 166), `loveGriefPower` (rows 86, 128, 183), `beyondIsland` (rows 86, 229–236),
`greatWorks` (rows 86, 238–242), `play` (rows 86, 128, 243–248), `mindDepths` (rows 86, 128, 249–258),
`skyTime` (rows 86, 128, 259–263), `arrivals` (rows 86, 128, 264–269), `ecology` (rows 86, 128, 270–278),
`foodLocation` (FoodLocation.summary, row 205), `calendar`/`tides`/`moon`/`ocean` (rows 73–76),
`slowSickness` (row 134), `planning` (describeStores, row 133), `clothing` (outfitSummary, row 130),
`pain` (Pain.level, row 131), `genetics` (describeInheritance, row 150), `toolWear` (describeTools, row 204),
`fire` (fireSummary, row 94), `aliveness` (activitySentence/Why, talkingPartner, rows 64, 124–126).

Computed, display unconfirmed (real sim state with NO render path found — all go to "All data" / Inspector, §8.5 Tier 3 / §8.6):
`Sim.seed`, `startEpochMillis`, `loadedVersion`, `lastSeenMinute`, all `Rng` streams (`rng`, `thoughtRng`,
`dreamRng`, `mindRng`, `generationsRng`, `smallWorldRng`, `aliveRng`, `loveRng`, `endsRng`, `faithArtRng`,
`pastRng`, `livelihoodRng`, `beyondRng`, `nightRng`, `civilizationRng`, `skyTimeRng`, `arrivalsRng`,
`ecologyRng`, `mindDepthsRng`, `playRng`, `greatWorksRng`), `Sim.memoryComforts`, `Sim.resurfaces`,
`Sim.usedTextHashes`, `Sim.dialogues` (the raw list — only recent per-person slices render),
`Sim.nextPersonId`, `Sim.nextFactionId`; `Island.seasonDay`, `lastFireRoarMinute`, `firstFireMinute`;
`Escape` unshown counters (raftStartedMinute, raftJoins, raftRopeUsed, pendingRaftSummaries, sighting fields,
voyageStart/EndMinute, voyageStrain, launches* breakdowns beyond the shown line, seaDeaths shown only in the
counts line row 210); `Knowledge` counters (`everKnownMask`, `everHeldMask`, `scratchLogMask`, `lossesLogged`,
`craftsRecovered`, `booksLost`, `booksSaved`, `partialRetentions`, `relearnAttempts`, `relearnDangerous`,
`lessonsGiven`); `IslandPast` counters (`carvingIndices`, `ruinsDiscovered`, `carvingsDiscovered`,
`predecessorLinesRead`, `structuresAtExtinction`); `BeyondIsland` counters (`sightings`, `canoesBuilt`,
`canoesBroken` shown only in row 231's totals, `tripsTurnedBack`/`tripsLost`/`tripDeaths`/`tripInjuries`/
`mealsFromTrips` shown only in row 232's totals, `strangerEvents`, `smokeSightings` shown in row 234,
`beachedCanoes`, `messagesFound`); `GreatWorks` internals (`chronicleVolume` shown, `nextChronicleMinute`,
per-project `builders` shown, `starterDeathNoted` shown); `Play` internals (`passedDownPairs`,
`lastBeautyDay`, `kidsGamesPlayed` — NOT shown anywhere although `gamesPassedDown` and `jokesTold` are in the
infobox; `shellStakes` shown row 248); `MindDepths` counters (`traumaSeenDeathIds`,
`postpartumAssessedMothers`, `lastSchismMinute`, `lastDeathMinute`, `lastNightmareScanMinute`,
`scienceFindings` shown row 258, per-kind onset/symptom-day counters, `careSessions`, `postpartumStepIns`);
`SkyTime` scheduling fields (`nextLunarDay`, `nextSolarDay`, `nextMeteorDay`, `nextStormDay`, `cometNightsLeft`,
`cometNightsSeen`, `cometStartDay`, `lastShowerDay`, `lastShowerName`, `showerNightsLeft`, `lastSolsticeDay`,
`lastSolsticeName`, `epochKind`, `epochStrength`, `epochStartDay`, `epochEndDay`, `lastSeaYear`,
`lastSeaEventDay`, `seaLevelEvents`, `stormDay`, `lastStormDay`, `stirLevel`, `lastStirMinute`,
`greatStirrings`, `lastMacroEruptions`); `Arrivals` internals (`nextArrivalDay`, `lastArrivalDay`,
`lastRescueDay` shown only if ≥0 in row 269, `arrivalEvents`, `lastArrivalKind`, `mealsTradedIn`,
`mealsTradedOut`, `visitorsDeparted`, `quarantineSecondaryCases` shown only inside row 268's sentence);
`Ecology` internals (`webModifier[]`, `webShifts`, `fishEatenByBirds`, `birdTakeCooldown`,
`bleachTakeCooldown`, `lastRatArrivalMinute`, `invasiveActive`, `lastInvasiveMinute`,
`invasiveTakenOverLogged`, `predatorDaysLeft`, `lastPredatorMinute`, `bleachingActive` shown in row 275's
sentence, `bleachDaysLeft`, `lastBleachMinute`, `turtleNests`, `turtleSeasonDaysLeft`,
`lastTurtleSeasonMinute`, `guanoColonies`, `lastGuanoLogMinute`, `whaleMealsTotal`, `whaleBonesMade`,
`lastWhaleMinute`, `wreckReefMilestone`); `Customs` unshown counters (`vigils`, `markersPlaced`,
`anniversaries`, `trialsGuilty`, `trialsAcquitted`, `trialsFalseAccusation`, `exileReturns`, `exileDeaths`,
`councilDecisions`, `ownershipClaims`, `ownershipGifts`, `ownershipLends`, `ownershipDisputes`,
`inheritances`, `mealsPooled`, `griefComforts`, `countSuppliesEvents`, `leaderId`, `lastCouncilMinute`,
`rationingUntilMinute`, `sharingRule`, `sharingRuleUntilMinute` — only weddings/trials/exiles/councils/
trades/rationing/leader/wills/hoards/debts-repaid/trial records render, rows 85, 201);
whole subsystems with NO render path at all: `Civilization` (flag `V18_G1_CIVILIZATION = false`; its
`summary`/`frontLine` exist in code but are never called — see (c) C-12), `DarkDeeds`, `FactionLife`,
`Erosion`, `Insects`, `Soil`, `Spoilage`, `WeatherSystems`, `WildlifePopulations`, `Seasons`, `Lexicon`
(only via the generation-speech line, row 150), `Myth` (only via the venerated line, row 150),
`Seasons`/`Erosion`/`Insects`/`Soil`/`Spoilage`/`WeatherSystems`/`WildlifePopulations` have `summary()`
methods that no render path calls — computed, display unconfirmed.

### B-7. Doc §7 fields with no counterpart (summary)

Role, status enum, per-person inventory list, day_joined, Item id/category/discovered_by,
Location coordinates/terrain/danger, Event id/links/vital_changes, Island time_of_day enum and
camp {food, water, shelter, morale} 0–100 aggregate. None of these may be invented during the redesign;
derive or show `—` per §9.5, and keep the real fields above in "All data".

## 4. Reconciliation (c) — Screen mapping (current → new)

| # | Current screen (page kind / chrome) | New home | Notes / flag |
|---|---|---|---|
| C-1 | HOME (0) — `renderHome` L1678 | Island tab (5.1) | Map + key number DAY + weather chips + draggable sheet (camp totals, needs-attention, latest log). "Right now", "While you were away", "Fire food & water", "Factions", "Places", "Recently" all live in the sheet. |
| C-2 | PERSON (1) — `renderPerson` L2019 (+ memorial `renderMemorial` L2764) | Survivor entry (5.3) + Survivors tab (5.2) | Full mapping in rows 110–161. Deceased stay greyed in the roster (5.2). |
| C-3 | — NO survivors roster exists today | Survivors tab (5.2) — NEW | Flag: home lists people (rows 91, 93) but there is no roster page, no grid, no sort (health/name/days survived), no status filter. The roster must be built from the same rows; nothing is lost, but the screen itself is new. |
| C-4 | PLACE (2) — `renderPlace` L2933 | Place entry (5.5) + Island map pin | Danger-level key number has no source (see B-3) — flag. |
| C-5 | FACTION (3) — `renderFaction` L3085 | Codex → Factions + Survivors tab filter (9.7) | No faction list page exists today (factions are reached from home rows 104 or search); the Codex category is the list home. |
| C-6 | TOOL (4) — `renderTool` L3223 | Codex → Items (5.5) | Tool entry key number: condition % (stock does not apply to tools). |
| C-7 | FOOD (5) — `renderFood` L3286 | Codex → Items (per-kind entries, 5.5) + Island sheet totals | One page today aggregates all kinds; the redesign splits it into per-kind entries. Keep the totals card on the Island sheet too (§8.3: shown in two places today → keep in both). |
| C-8 | CAMP (6) — `renderCamp` L3358 | Island home sheet "Camp" section + Codex → Structures | Flag: the doc has no "Camp" screen. Per §8.3 rule 8, Camp becomes a named section on the Island sheet (structures, tools, food & water, wildlife, graves, sacred places, customs, small world, livelihood) plus Codex categories for Structures/Tools. Do not delete it. |
| C-9 | LOG (7) — `renderLog` L4852 | Log tab (5.4) | Flag: doc §5.4 filters (All, Danger, Discoveries, Relationships, Deaths) and followed-survivor ember dots do NOT exist today — log is one unfiltered newest-first list (cap 300). Filters are new UI over existing data; the category labels (row 282) already exist. |
| C-10 | LOG archive | Log tab | Flag: the 90-day archive is not browsable today (row 283); it surfaces only in the away summary. The redesign must keep it reachable (Log tab archive section or the away summary), not drop it. |
| C-11 | ESCAPE (8) — `renderEscape` L3571 | Codex → Rescue/Signals (new category, §8.3 rule 8) + Island sheet link | No doc screen fits it exactly; new Codex category. The departed list also belongs on the Survivors roster (departed state). |
| C-12 | KNOWLEDGE (9) — `renderKnowledge` L3832 | Codex → Crafts + Books (5.5) | Crafts/knowers/books map to Codex categories. |
| C-13 | PAST (10) — `renderIslandPast` L4715 | Codex → The island's past (new category, §8.3 rule 8) | Ruins/carvings/bones/predecessor/wreck/after-the-end are reference knowledge + log. |
| C-14 | BEYOND (11) — `renderBeyond` L3667 | Codex → Places (far island as a place entry) + map layer | The far island is a place; trips/missing/strangers are its timeline + roster links. |
| C-15 | WORKS (12) — `renderGreatWorks` L3911 | Codex → Great works (new category, §8.3 rule 8) | Projects/chronicle/capsules. |
| C-16 | PLAY (13) — `renderPlay` L4011 | Codex → Play (new category, §8.3 rule 8) + Survivor "Island life" lines | Games/contests/pranks/gambling. |
| C-17 | MIND (14) — `renderMindDepths` L4119 | Codex → Mind (new category, §8.3 rule 8) + Survivor Mind sections | Conditions/panics/healings/philosopher/debates/schisms/science. |
| C-18 | SKY (15) — `renderSkyTime` L4585 | Island home (sky + deep-time section) + Codex → Sky (new category) | Sky/deep-time/navigation; epoch + sea level are island-level facts → Island home section, full detail in Codex. |
| C-19 | ARRIVALS (16) — `renderArrivals` L4301 | Codex → Arrivals (new category, §8.3 rule 8) + Survivors roster | Newcomers/visitors are people — they belong in the Survivors roster too (status: newcomer/visitor/quarantined). |
| C-20 | ECOLOGY (17) — `renderEcology` L4425 | Codex → Ecology (new category, §8.3 rule 8) + Island home | Rats/invasives/predators/reef/turtles/whale/wreck-reef/forest. |
| C-21 | CIVILIZATION — no page, no render call | — | Flag: `Sim.civilization` exists and ticks daily (gated `V18_G1_CIVILIZATION = false`, `Sim.java` L335, L1018), its `summary(Sim, Person)` / `frontLine(Sim)` exist in `Civilization.java` L1059–1087, but NO render path in `MainActivity.java` calls them and no page kind exists for it. It is not displayed anywhere, so there is nothing to restyle — but it must NOT be silently dropped from the engine either. When the flag turns on, it needs a home (Codex → Civilization, new category) before it ships. |
| C-22 | Top bar (hamburger / pill search / globe / •••) — `buildRoot` L318–499 | Bottom tab bar (4) + Island header | Hamburger menu → tab navigation; pill search → Search tab; globe → Island map anchor; ••• → Settings sheet. |
| C-23 | Pages menu (row 33) | Bottom tabs + Codex categories | 13 items map: Home→Island, Camp→Island sheet Camp section, Log→Log, Escape/Knowledge/Food/Past/Works/Play/Mind/Sky/Arrivals/Ecology→Codex categories. |
| C-24 | More menu (row 34) + About (row 35) + notification-permission dialog (row 27) | Settings sheet (8.6) | Link Drive folder / Sync pictures now / Refresh / About / Notifications all live in Settings. |
| C-25 | Article header + Talk/Edit/History/Watch + note editor (rows 28–32) | Every entity page header (5.3 pattern) | Talk→timeline anchor, Edit→note, History→Log, Watch→Follow/Pin. Nothing removed. |
| C-26 | Categories footer (row 36) | Codex categories (5.5) | Footer terms become real Codex category links. |
| C-27 | Search overlay (rows 8–19) | Search tab (5.6) | Same index, same 25-hit cap, grouped by type (new grouping UI over existing hits). |
| C-28 | IslandMapView (rows 89, 299) | Island home map (5.1) | Explored-lit / unexplored-fogged: today undiscovered places are simply not drawn (row 309) — fog is new rendering of the same rule. |
| C-29 | BodyDiagramView + part detail (rows 136–137, 300–301) | Survivor entry "Body" section | Keep tap-to-detail; the 87-part data goes to "All data" too. |
| C-30 | Foreground-service notification (row 290) + boot restart (row 292) | System notification (unchanged text) | No new-screen home needed; keep the exact text (`Day N, HH:MM` / `N alive · Fire lit/out`). |
| C-31 | Loading / load-failure / render-failure states (rows 23–25) | Loading skeleton + error banner (§9.8) | Keep all three states. |
| C-32 | Picture library + Drive link (rows 68–71, 284–289) | Island home "Island pictures" section + Settings | The request queue itself has no on-screen UI today (row 286) — it goes to the Inspector (§8.6), not to a user screen. |

Nothing in this mapping is deleted, merged away, or hidden unless it was already hidden:
already-hidden today are the picture-request queue (row 286), the log archive beyond 300 rows (row 283),
the Civilization system (C-21), and every "computed, display unconfirmed" field in §3 (B-1–B-6) —
those move to "All data" (Tier 3, §8.5) / Inspector (§8.6), which is where the doc puts them.

## 5. Row count and coverage note

- **Total inventory rows: 309** (numbered 1–309 in §1; verified by count, no duplicates, no gaps).
- **Coverage — what the harness renders:** `harness/com/castaway/sim/CastawayHarness.java` has **15 tests**:
  `bundledFontsAndWrap` (L177), `homeRenders` (L543), `personPage` (L656), `memorialPage` (L780),
  `placePages` (L797), `factionPage` (L822), `searchWorks` (L846), `toolPageAndEventThumbs` (L862),
  `driveLinkCardAndCampThumbs` (L913), `overlayManifestFromDownload` (L961), `personPageDepthV14` (L1019),
  `watchToggleListsPageOnHome` (L1077), `campFoodAndLog` (L1112), `escapeAndKnowledgePages` (L1131),
  `firstFirePictureMatches` (L1151).
  Covered pages: Home, Person, Memorial, Place, Faction, Tool, Camp, Food, Log, Escape, Knowledge,
  plus search, watch, Drive card, fonts/wrap, picture matching.
- **Coverage — what the harness does NOT render:** Beyond (11), Great Works (12), Play (13),
  Mind's depths (14), SkyTime (15), Arrivals (16), Ecology (17) — **no test renders any of the seven
  v1.8 system pages**; the Past page (10) is also untested as a page (only referenced via home links).
  Also untested: the Pages menu, More menu, About dialog, note editor, Talk/History tabs, the
  notification-permission dialog, the search-overlay keyword pages, the body-diagram tap → part detail,
  the map tap → place navigation, the "While you were away" summary, the extinction (0-alive) home state,
  and every empty state except the ones hit incidentally. The inventory above was therefore built by
  reading the render code, not from harness output — the harness cannot confirm rows 220–278 (Past,
  Beyond, Works, Play, Mind, Sky, Arrivals, Ecology) render correctly on device; that is a gap the
  redesign's side-by-side screenshot check (§8.8) must close.
- **Sign-off checklist status (§8.8):** the v1.8.5 audit is Step 1. After the v1.8.11 restyle (see §6):
  Rows marked Done: **113 of 309** original rows, plus **86 of 87 new rows** added in §6 (row 328, coach
  marks, stays open — not built by design). **Total 199 Done of 396 rows.** The 196 original rows still
  ☐ are unchanged-code rows the v1.8.11 harness does not re-render (seven v1.8 system pages + top-bar/menu
  rows); their proof is the device side-by-side screenshot check. Every row has a "New pattern" and a
  "New home" reachable in ≤3 taps (tab → category/entry → section). "All data" sections (§8.5 Tier 3)
  exist on entity pages (`CodexEntity.allData`, survivor/place/faction/tool/food/camp entries). The
  no-raw-literals audit (Step 4) is covered for the new files by `CodexConformanceV1811`
  (0 violations in the 6 new files); the older files were not re-audited. Tooltips/shortcuts/sounds/
  notifications: verified absent except the one real notification (row 290) and the one permission
  dialog (row 27) — §8.8's "all existing tooltips, shortcuts, sounds, and notifications still fire" is
  satisfied for the notification and vacuously for the rest. (`tooltip`/`toast` builders were dead code
  with zero callers and were deleted in v1.8.11, chunk B.)

## 6. v1.8.11 restyle record (Codex UI redesign, versionCode 28)

> Restyle: **v1.8.11** (vc28), Castaway Codex design (`docs/castaway-codex-design.md` + `docs/castaway-tokens.json`).
> Method: gap analysis (`V1811-GAP.md`) + 18 implementation chunks (A–M, J1–J5, K, L, PROBE) + integration
> fixes (Replay `setText` bug found by the conformance probe, Gallery hex-mask literal). Each chunk wrote a
> delta file `V1811-INVENTORY-<chunk>.md` (project root); this section merges them. Per-chunk detail lives in
> those deltas — this section is the sign-off roll-up.
>
> Counts: **113 of the 309 original rows are Done** (marked ☑ in §1). **87 new rows** are added below
> (D-1…M-new, J4-1…J4-11, 310–328), of which **86 are Done and 1 stays open** (row 328, coach marks).
> **Total: 199 Done of 396 rows.** The 196 original rows still ☐ are mostly the seven v1.8 system pages
> (Past, Beyond, Great Works, Play, Mind's depths, SkyTime, Arrivals, Ecology — rows ~210–278) and
> top-bar/menu rows whose code is UNCHANGED by this restyle: they render through the same renderers under
> the new theme tokens, but the v1.8.11 harness does not re-render them, so they are NOT claimed Done here.
> Their proof is the device side-by-side screenshot check (§8.8) — Pedro's screenshots are the spec.
>
> Harness coverage for this restyle: `harness/com/castaway/sim/CodexConformanceV1811.java` (16 tests:
> tokens, page kinds 103–110, all 8 new screens render, status derivation, DailyRecord/dayRecap, prefs
> defaults, 12-hour time, °F, no raw literals in the 6 new files, G1 still gated) — 16/16 pass after the
> integration Replay fix; `PauseV1811Test.java` (4 tests) — 4/4 pass. The 15 original harness tests still
> run in `run-harness.sh`. Screenshots for every new screen land in `shots/` from `run-harness.sh`.
>
> Recorded deviations from the design doc / mockups (Pedro's standing decisions or engine limits):
> - No control dock, no live speed controls, no live pause, no day scrubber, no auto-pause on the live sim
>   (v1.8.9 removal stands). The replay scrubber + 1×/4× is a HISTORY viewer only.
> - No map rewind in Replay (no discovered-by-day data). No dashed critical line on the water chart
>   (`trendChart` draws one line). Compare shows numbers without bars and no "Brighter value = better"
>   footnote. Record values render in `text.primary`, not ember (ember is reserved for actions/links).
> - Coach-mark overlays not built (row 328) — no anchor mechanism; intro screen 3 is the static coach content.
> - `???` on Plants/Animals means "no living record", not "never seen" (no discovered flag in the engine).
> - No multi-camp groups: camps do not exist as entities (one camp only); the roster groups by
>   place/faction/status/role. No place danger value invented ("Resources here" stays the place key number).
> - The ↔ glyph in the Relationships detail card relies on system-font fallback, unverified on device.
> - Text-size scaling applies on the next activity creation (next launch), not instantly from Settings.
> - 200-survivor smoothness is NOT promised — no virtualisation; the roster scales by grouping + dense rows.
> - Mockup names (Mara/Theo/Iris/Sam/Rafe/June) and the 62-survivor roster are placeholders/future scale;
>   the real cast (10 founders) is used everywhere. All temperatures °F. All times 12-hour.

| # | Element (as shown) | Where it is now | Data type | Updates | Interactive? | New pattern | New home | Done |
|---|---|---|---|---|---|---|---|---|
| D-1 | Status strip: `N Critical · N Watch · N Good · N Inactive` counts | Island home, top | counts by `CodexWidgets.statusFor` | 10 s re-render | yes — tap a count → roster filtered | Status strip (4.3) | Island home | ☑ |
| D-2 | Paused banner: "Sim paused" + "Resume" | Island home, very top, only when paused | pref flag | on render | yes — Resume clears the flag + refresh | Alert banner (8.6) | Island home | ☑ |
| D-3 | "Since you left" digest card: 3–5 verbatim log lines since last seen, ranked by severity then recency; "Dismiss" chip | Island home, after NEEDS ATTENTION | `EventLog.since(lastSeenMinute)` | on render | yes — log lines link to people; Dismiss stores `syl_dismissed` | Since-you-left digest (4.3) | Island home | ☑ |
| D-4 | Pinned shelf: horizontal row of chips for the `pinned_keys` pref | Island home, after Since-you-left | pinned key set | on render | yes — tap navigates | Pinned shelf (4.4) | Island home | ☑ |
| D-5 | CAMP card — Shelter bar (4th bar: Food / Water / Shelter / Morale) | Island home CAMP card | shelter/lean-to count, full bar at 1 per living person | 10 s re-render | no | Vitals bar + stat chip (5.1) | Island home CAMP card | ☑ |
| D-6 | Stats entry point: card with a "Stats" chip → Stats dashboard (PAGE_STATS = 104) | Island home, after CAMP card | navigation only | static | yes — opens Stats | Navigation (4) | Island home → Stats (5.10) | ☑ |
| D-7 | Map survivor status dots (tap dot → person page; tap cluster pin → roster filtered to that place) | Island home map card | `IslandMapView.setSurvivors` / listeners | 10 s re-render | yes | Map (5.1) | Island home map | ☑ |
| E-1 | Status strip on the roster: "N Critical · N Watch · N Good · N Inactive", tappable counts filter the roster | Survivors tab top | counts by status | 10 s re-render | yes | Status strip (4.3) | Survivors tab | ☑ |
| E-2 | Bulk-alert banner: "N survivors are dehydrated / starving / in critical health / injured" + View → filtered list | Survivors tab top; shown only when ≥2 living people share the largest problem | counts | 10 s re-render | yes | Bulk alert banner (4.5) | Survivors tab | ☑ |
| E-3 | Roster grouping by status / place / faction / role, collapsible group headers (name + count + worst status) | Survivors tab, 13+ people | grouping pref | 10 s re-render | yes — collapse toggle | Collapsible groups (4.5) | Survivors tab | ☑ |
| E-4 | Dense list rows at 50+: portrait/glyph, first name, status dot + word, health % in mono | Survivors tab, 50+ people | per-person | 10 s re-render | yes — tap → person page | Dense list rows (4.5) | Survivors tab | ☑ |
| E-5 | Status-coloured card borders: Watch yellow, Critical rose, Good hairline | Survivor cards, Survivors tab | status | 10 s re-render | no | Status border (4.2) | Survivors tab | ☑ |
| F-1 | Jump chips under the survivor header (alive: Infobox · Right now · Vitals · Relationships · Their log · All data; died/departed variants) | Survivor entry, under header | navigation | static | yes — tap scrolls to the section | Jump chips (4.4) | Survivor entry | ☑ |
| F-2 | Swipe between survivors (left → next, right → previous, `sim.people` order, clamped, no wrap) | Survivor entry content + ScrollView-level | navigation | on fling | yes | Swipe (4.4) | Survivor entry | ☑ |
| F-3 | Breadcrumb header: "Survivors › First name" (Survivors tappable → roster) | Survivor entry, above title | navigation | static | yes | Breadcrumb (4.4) | Survivor entry | ☑ |
| F-4 | Vitals trend arrows: "▲ N" / "▼ N" / "–" from the DailyRecord series (Water/Food/Energy/Morale) | Survivor entry vitals grid | per-person series | 10 s re-render | no | Trend arrow (4.3) | Survivor entry Vitals | ☑ |
| F-5 | Relationship bond bars (`warmth()` mapped 0–100) + last-shared-event line (verbatim memory or log entry) under each Relationships row | Survivor entry Relationships card | bond + verbatim text | 10 s re-render | no | Bond bar (5.3) | Survivor entry Relationships | ☑ |
| F-6 | "Compare" button beside Follow/Pin → Compare screen with this person preselected | Survivor entry actions | navigation | static | yes | Button (6) | Survivor entry → Compare (5.8) | ☑ |
| G-1 | Daily recap card: "Recap" label + the day's top entries (≤ 4, verbatim) + counts line, under each "Day N" header | Log tab, heading each day section | `Sim.DayRecap` | 10 s re-render | yes — person names link | Entry card (6) | Log tab → day section (5.7) | ☑ |
| G-2 | 7-day chapter cards: top 3 entries from the union of 7 recaps by severity, after the week's oldest day | Log tab, newest-first list | `Sim.DayRecap` × 7 | 10 s re-render | yes — person names link | Entry card (6) | Log tab (5.7) | ☑ |
| G-3 | Archive section: "Archive" header + one card per archived day not in the live log, newest first (counts + headlines verbatim, plain text) | Log tab, after the count line, before the Categories footer | `LogArchive.DaySummary` | 10 s re-render | no | Entry card (6) | Log tab (5.4 / C-10) | ☑ |
| J1-1 | Replay banner: "Viewing Day N · Return to now" | Replay screen, top | day index | on navigation | yes — Return to now → home | Alert banner (8.6) | Replay (5.7) | ☑ |
| J1-2 | Replay recap card: verbatim top entries of the viewed day + counts line | Replay screen, under banner | `Sim.dayRecap(day)` | on navigation | yes — person names link | Entry card (6) | Replay (5.7) | ☑ |
| J1-3 | Replay key numbers: ALIVE / MORALE with ▲/▼/– deltas vs previous day + WATER/FOOD stat chips | Replay screen | `DailyRecord` island row | on navigation | no | Key number (5.1) | Replay (5.7) | ☑ |
| J1-4 | Replay roster: that day's people from `DailyRecord.people`, sorted Critical → Watch → Good → deceased/departed | Replay screen | per-person day rows | on navigation | yes — tap → survivor page | Roster row (5.2) | Replay (5.7) | ☑ |
| J1-5 | Timeline scrubber: one 44dp-tappable cell per day D1–current, dot colours rose ≥1 death / ember ≥1 discovery / muted; viewed day larger + ringed; "Dots = big moments" | Replay screen, bottom | `DailyRecord` days | on navigation | yes — tap a day | Timeline scrubber (5.7) | Replay (5.7) | ☑ |
| J1-6 | Chapter card: "Days A–B" with summed counts + population trend chart | Replay screen, under roster | `DailyRecord` range | on navigation | no | Entry card (6) | Replay (5.7) | ☑ |
| J1-7 | Replay playback: 1× (2,000 ms/step) / 4× (500 ms/step) via Handler, steps `nav.go(103, nextDay)`; stops on dot-tap / Return-to-now / person tap / latest day; never touches the live sim | Replay screen, scrubber row | timer | on tap | yes — play / 1× / 4× | Playback (5.7) | Replay (5.7) | ☑ |
| J2-1 | Stats range chips: Today / 7 days / All (default 7 days) | Stats screen, top | pref (static field) | on tap | yes — tap re-renders | Chip picker (5.10) | Stats (5.10) | ☑ |
| J2-2 | Stats chart: Population (trend chart + key number) | Stats screen | `DailyRecord` series | 10 s re-render | no | Trend chart (8.6) | Stats (5.10) | ☑ |
| J2-3 | Stats chart: Average health (trend chart + key number) | Stats screen | `DailyRecord` series | 10 s re-render | no | Trend chart (8.6) | Stats (5.10) | ☑ |
| J2-4 | Stats chart: Water stock in litres (key number in gallons) | Stats screen | `DailyRecord` series | 10 s re-render | no | Trend chart (8.6) | Stats (5.10) | ☑ |
| J2-5 | Stats chart: Food (trend chart + key number) | Stats screen | `DailyRecord` series | 10 s re-render | no | Trend chart (8.6) | Stats (5.10) | ☑ |
| J2-6 | Stats chart: Morale (trend chart + key number) | Stats screen | `DailyRecord` series | 10 s re-render | no | Trend chart (8.6) | Stats (5.10) | ☑ |
| J2-7 | Stats "Replay" day-chip row (cap 14, → Replay for that day) | Stats screen, under charts | `DailyRecord` days | 10 s re-render | yes — tap → Replay | Chip row (5.10) | Stats → Replay (5.7) | ☑ |
| J2-8 | Stats Records card: Longest survivor (max days-survived), Worst day (most deaths, ties → earliest), Most finds in a day (most discoveries); "—" when none | Stats screen, bottom | log scan + `DailyRecord` | 10 s re-render | no | Records (5.10) | Stats (5.10) | ☑ |
| N-1 | Compare pick row — first-name chips for every person; living selectable, deceased / departed dimmed | Compare screen, top | per-person | on selection change | yes — tap toggles selection (max 4, min 1) | Chip picker (5.8) | Compare screen | ☑ |
| N-2 | Compare instruction line: "Pick at least 2 survivors to compare." (shown when fewer than 2 selected; the screen's only sentence) | Compare screen, under pick row | selection state | on selection change | no | Empty state (9.8) | Compare screen | ☑ |
| N-3 | Compare table — Status row (Good / Watch / Critical / Inactive word per §4.2) | Compare screen | status word | 10 s re-render | no | Data table (8.6) | Compare screen | ☑ |
| N-4 | Compare table — Role row (derived role: named Civilization specialist, else top skill; no Scout, Medic = "Healer", Leader = "the speaker") | Compare screen | derived role | 10 s re-render | no | Data table (8.6) | Compare screen | ☑ |
| N-5 | Compare table — better-value highlighting (better cell `text.primary`, other `text.muted`) | Compare screen | comparison | 10 s re-render | no | Data table (8.6) | Compare screen | ☑ |
| N-6 | Compare column headers — tappable first names above the table, one per selected person | Compare screen, above table | per-person | on selection change | yes — tap opens that survivor's entry | Link (3.1) | Compare screen | ☑ |
| N-7 | Compare horizontal scroll — table in a `HorizontalScrollView`, label + 2 columns visible at once, 3rd/4th by swipe | Compare screen | layout | static | yes — swipe | Data table (8.6) | Compare screen | ☑ |
| J4-1 | RELATIONSHIPS — page title "Relationships" (or "<First> — Relationships" when centred) + count line ("N alive · M pairs" / "<Full name> · N living connections") | Relationships page, top | counts | 10 s re-render | no | Title (3.2) | Relationships page (5.9) | ☑ |
| J4-2 | RELATIONSHIPS — relationship web canvas: portrait nodes for living people on a circle (centre person in the middle when centred), connected by bond lines | Relationships page, ~320dp canvas | portraits + lines | 10 s re-render | yes — node tap → survivor page; line tap → detail card | Relationship web (5.9) | Relationships page (5.9) | ☑ |
| J4-3 | RELATIONSHIPS — bond line encoding: thickness = \|bond\| (1–5dp), solid = trust (bond ≥ 0), dashed = conflict (bond < 0); ember / rose / muted for near-zero (\|bond\| < 10) | Relationships web | line style | 10 s re-render | no (encoding only) | Relationship web (5.9) | Relationships page (5.9) | ☑ |
| J4-4 | RELATIONSHIPS — faction shaded areas: soft rounded-rect backdrop behind a faction's members in the faction reserve colour at 15% alpha + faction name label; only active factions with ≥ 2 living members | Relationships web | canvas | 10 s re-render | no | Relationship web (5.9) | Relationships page (5.9) | ☑ |
| J4-5 | RELATIONSHIPS — legend: "— Trust", "- - Conflict", "Thicker = stronger" | Relationships page, under web | text | static | no | Relationship web (5.9) | Relationships page (5.9) | ☑ |
| J4-6 | RELATIONSHIPS — tap-a-line detail card: "FIRSTA ↔ FIRSTB · BOND N" + last shared event verbatim underneath, or nothing when there is none | Relationships page, under web | names + number + verbatim line | on tap (selection survives the 10 s rebuild) | yes — row tap also selects the pair | Relationship web (5.9) | Relationships page (5.9) | ☑ |
| J4-7 | RELATIONSHIPS — last-shared-event derivation: newest shared episodic memory, else newest log entry mentioning both first names | Relationships detail card + list rows | verbatim text | 10 s re-render | no | Log line (6) | Relationships page (5.9) | ☑ |
| J4-8 | RELATIONSHIPS — bond list, centred: that person's connections sorted by bond descending; each row: both names, bond bar + "BOND N", last-shared-event line | Relationships page, under web | per-pair | 10 s re-render | yes — row tap selects the pair | Relationships (5.9) | Relationships page (5.9) | ☑ |
| J4-9 | RELATIONSHIPS — bond list, whole web: ALL pairs (living + deceased) sorted by \|bond\| descending, top 12; same row shape as J4-8 | Relationships page, under web | per-pair | 10 s re-render | yes — row tap selects the pair | Relationships (5.9) | Relationships page (5.9) | ☑ |
| J4-10 | RELATIONSHIPS — deceased people in the list only: row dimmed (0.6 alpha) + "Died D<N>" after the name; never a web node | Relationships bond list | list row state | 10 s re-render | yes (row tap still selects the pair) | Relationships (5.9) | Relationships page (5.9) | ☑ |
| J4-11 | RELATIONSHIPS — empty states: "No one is alive on the island." (0 alive) / "No one else to relate to." (1 alive); no web rendered in either case | Relationships page | text | 10 s re-render | no | Empty state (9.8) | Relationships page (5.9) | ☑ |
| 310 | GALLERY — "Component gallery" title | Component gallery | text | static | no | Title | Component gallery | ☑ |
| 311 | GALLERY — Status chips, all four states (Good / Watch / Critical / Inactive) | Component gallery → Status chips | component sample | static | no | Status chip (4.2) | Component gallery | ☑ |
| 312 | GALLERY — Vitals bars at 0 / 25 / 60 / 100 | Component gallery → Vitals bar | component sample | static | no | Vitals bar (6) | Component gallery | ☑ |
| 313 | GALLERY — Portraits in all states (Normal / Pulse / Danger / Deceased) + glyph fallback, real founders' portraits | Component gallery → Portraits | component sample | static | no | Portrait (6) | Component gallery | ☑ |
| 314 | GALLERY — Alert banners at all levels (Info / Notice / Warning / Critical) | Component gallery → Alert banners | component sample | static | no | Alert banner (8.6) | Component gallery | ☑ |
| 315 | GALLERY — Primary + Secondary buttons | Component gallery → Buttons | component sample | static | no (samples, no-op) | Button (6) | Component gallery | ☑ |
| 316 | GALLERY — Chips (plain chip, stat chip, status strip sample) | Component gallery → Chips | component sample | static | no | Chip / stat chip / status strip | Component gallery | ☑ |
| 317 | GALLERY — Sheet sample (grab handle + sample chip) | Component gallery → Sheet | component sample | static | no | Sheet (6) | Component gallery | ☑ |
| 318 | GALLERY — Data table sample | Component gallery → Data table | component sample | static | no | Data table (8.6) | Component gallery | ☑ |
| 319 | GALLERY — Compare table sample | Component gallery → Compare table | component sample | static | no | Compare table (5.8) | Component gallery | ☑ |
| 320 | GALLERY — Trend chart sample, values {20, 35, 30, 60, 55, 80}, labelled "Sample" | Component gallery → Trend chart | component sample | static | no | Trend chart (8.6) | Component gallery | ☑ |
| 321 | GALLERY — Collapsible section sample (open, "Sample") | Component gallery → Collapsible section | component sample | static | yes (collapse toggle) | Collapsible section (8.5 Tier 2) | Component gallery | ☑ |
| 322 | GALLERY — Token swatches, one row per token: name + hex from CodexTheme (18 tokens) | Component gallery → Tokens | token display | static | no | Token swatch (5.13) | Component gallery | ☑ |
| 323 | GALLERY — Empty / loading / error state samples ("No entries in the log yet." / "The island keeps going — catching up on lost time…" / "This page could not be drawn.") | Component gallery → Empty / loading / error | component sample | static | no | Empty / loading / error (9.8) | Component gallery | ☑ |
| 324 | INTRO — Screen 1: title "Castaway" + About text verbatim | First-run intro, screen 1 of 3 | text | first run only | no | First run (5.11) | First-run intro | ☑ |
| 325 | INTRO — Screen 2: title "Four states tell you everything" + "Only problems get colour. Calm means fine." + four status chips | First-run intro, screen 2 of 3 | text + component sample | first run only | no | First run (5.11) | First-run intro | ☑ |
| 326 | INTRO — Screen 3: title "Where things live" + five labelled rows (Island — today; Survivors — people; Log — history; Codex — the wiki; Search — find anything) | First-run intro, screen 3 of 3 | text | first run only | no | First run (5.11) | First-run intro | ☑ |
| 327 | INTRO — "Next" advance, "Skip" on every screen, page dots + "N of 3"; finishing or skipping sets intro-seen | First-run intro (all screens) | control | on tap | yes | First run (5.11) | First-run intro | ☑ |
| 328 | INTRO — Coach marks (status strip, vitals ring, replay scrubber) | NOT BUILT — no anchor mechanism exists in this UI; screen 3 of the intro is the coach content in static form | n/a | n/a | n/a | Coach marks (5.11) | NOT BUILT — recorded deviation | ☐ |
| K-1 | Tap-active-tab-returns-to-top (Island/Survivors/Log/Codex/Search re-tap scrolls to top instead of re-rendering; entity-page re-taps still re-render) | Every tab page | navigation | on tap | yes | Navigation (4) | Bottom tabs + entity pages | ☑ |
| K-2 | Peek sheets on LONG-PRESS of person links (name, health key number, status word, summary fragments, ≤4 chips, "Open" button); tap still navigates directly | Every person link | per-person | on long-press | yes — Open → full page | Peek sheet (4.4) | Survivor entry (peek) | ☑ |
| K-3 | Sticky day headers: pinned "Day N" bar above the ScrollView on the Log page, updates on scroll and after re-render; hidden at page top and on non-Log pages | Log tab | day index | on scroll | no | Sticky header (5.4) | Log tab | ☑ |
| K-4 | ScrollView-level swipe between survivors on the person page (\|dx\| > 120dp, \|dy\| < 60dp, `sim.people` order, clamped, no wrap) | Survivor entry | navigation | on fling | yes | Swipe (4.4) | Survivor entry | ☑ |
| K-5 | Text size pref app-wide: Small 0.9 / Default 1.0 / Large 1.15 applied as `fontScale` via `attachBaseContext`; applies on next activity creation (next launch) | Every screen | pref | on launch | no | Display (5.12) | Settings → Display | ☑ |
| K-6 | First-run intro launch check: after the world is ready, if `!isIntroSeen` then `CodexIntro.show` once | Launch | pref flag | on launch | no | First run (5.11) | First-run intro | ☑ |
| K-7 | About dialog text aligned to the intro's verbatim About text ("— the island never pauses." removed) | Settings → About | text | static | no | About (8.6) | Settings sheet → About | ☑ |
| K-8 | Page-kind wiring: Replay 103, Stats 104, Compare 105, Relationships 106, Gallery 107, Plants 108, Animals 109, Weather 110 through the existing stack/back, all five tabs inactive | Navigation | page kinds | on navigation | no | Navigation (4) | CodexNav + renderCurrent | ☑ |
| M-1 | Map fog: semi-transparent ink veil over unexplored map, clear pools cut around discovered places + camp (BEACH) | Island home map | canvas | 10 s re-render | no | Map (5.1) | Island home map | ☑ |
| M-2 | Map survivor status dots: one dot per living person at their place's marker (golden-angle ring), colour = worst of health/water/food; critical dots get a thicker ring; deceased/departed/missing get no dot | Island home map | per-person status | 10 s re-render | yes — tap dot → person page | Map (5.1) | Island home map | ☑ |
| M-3 | Map cluster pins at ≥50 living people sharing a place: one status-coloured dot (worst status inside) + count badge; tap → roster filtered to that place | Island home map, 50+ scale | per-place counts | 10 s re-render | yes | Map (5.1) | Island home map | ☑ |
| H-1 | Plants page: Forest species (COCONUT/BREADFRUIT/MANGO) aggregated from `sim.forest.trees` + plant food kinds (FRUIT/HERBS) in stores, linking to the Food page | Codex → Plants | per-species counts | 10 s re-render | yes — links to Food | Codex category (5.5) | Codex → Plants | ☑ |
| H-2 | Animals page: six `Types.Wildlife` kinds counted from `sim.island.wildlife`, linking to Ecology (flag on) / Camp (flag off) | Codex → Animals | per-kind counts | 10 s re-render | yes — links | Codex category (5.5) | Codex → Animals | ☑ |
| H-3 | Weather page: current conditions (same line composition as the home Weather section, °F) + regime name + climate summary + weather log entries (cap 50, 12-hour chips) | Codex → Weather | conditions + log | 10 s re-render | yes — log person links | Codex category (5.5) | Codex → Weather | ☑ |

> Data source for the new screens (not a display row): `Sim.dailyRecords` (`DailyRecord`, chunk L) — one island
> row per day kept forever, per-person rows kept for the most recent 365 days; `Sim.dayRecap(day)` returns the
> day's top ≤ 4 verbatim entries + counts + island row. JSON key `"dailyRecords"`, tolerant read (a save
> without the key loads with an empty series). Energy was added to `PersonDay` at integration
> (`body.energy`, default 85 on old saves) so the survivor entry's Energy trend arrow works.
>
> Sign-off (§8.8) after v1.8.11: 199 Done of 396 rows. The remaining 196 original rows are unchanged-code
> rows the v1.8.11 harness does not re-render (see the note at the top of this section); the device
> side-by-side screenshot check is their proof. The one open new row is 328 (coach marks, not built by
> design — no anchor mechanism). No row was dropped: every original row either renders in the new UI,
> renders through unchanged code, or is recorded above as a deliberate deviation.
