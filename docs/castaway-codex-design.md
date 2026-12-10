# Castaway Codex — App Design Document

> A dark, field-notes style companion app for an island survivor simulation.
> Built on the patterns shared by top data-driven wiki apps (MyFitnessPal, Fandom, Vivino, Discogs, AllTrails, Letterboxd, OP.GG).

## How to use this document

- **MUST** = required. **SHOULD** = default unless there's a clear reason. **MAY** = optional.
- Read **Quick start** first. Everything after it is detail you look up when you need it.
- If two sections seem to disagree, the earlier, more general rule wins, except section 8 (keep everything), which always wins.

## Quick start: the 12 rules

1. **MUST** keep everything the simulation shows today. Restyle, never remove (section 8).
2. **MUST** stay dark. No light mode, no white panels.
3. **MUST** import `castaway-tokens.json` or `castaway-tokens.css` (section 3). No raw hex, font, or spacing values in components.
4. **MUST** give every survivor, item, place, and event its own entry page.
5. **MUST** pass the 3-second test (4.1): problems first, then one big key number, then what changed. Use the four status states (Good, Watch, Critical, Inactive) everywhere (4.2).
6. **MUST** use ember orange only for actions, links, and the active tab. Stat colours only on data.
7. **MUST** meet contrast: 4.5:1 for text, 3:1 for big numbers and icons (3.7).
8. **SHOULD** show facts as short chips, not paragraphs.
9. **SHOULD** collapse dense screens into sections, with an "All data" table at the bottom.
10. **SHOULD** write all copy in the field-journal voice: short, calm, present tense.
11. **MUST** emit an event for every simulation state change so the Log fills itself.
12. **SHOULD** add new systems with the template in section 9, not new patterns.

## Contents

1. Concept · 2. Core rules · 3. Design tokens · 4. At a glance and navigation · 5. Screens · 6. Components · 7. Data model · 8. Keep everything · 9. Extending · 10. Accessibility · 11. Do and don't · 12. Handoff

---

## 1. Concept

The simulation produces a constant stream of data: survivors, their vitals, resources, places, and events. **Castaway Codex** presents that data the way the best data-driven wikis do:

- **One entry per screen.** Every survivor, item, location, and event is a database entry with its own page.
- **The key number on top.** Each entry leads with the single number that matters most.
- **A living log.** The simulation writes a running journal. History *is* the product.

**Mood:** a survivor's notebook read by lamplight. Always dark ("note mode"). Calm, readable, a little handmade, never cluttered.

**Genre blend:**
| Borrowed from | What we take |
|---|---|
| OP.GG (stats dashboard) | Dense vitals, tabular numbers, win/loss-style status colours |
| AllTrails (map-first) | Island map on top, draggable sheet below |
| Letterboxd (dark social log) | Dark surfaces, grid of portraits, quick reactions |
| Fandom (encyclopedia) | Infobox at the top of each entry, linked wiki pages |
| MyFitnessPal (tracker) | Daily totals with progress bars (food, water, energy) |
| BitePal (companion) | Characters that visibly react to their state |

---

## 2. Core design rules (apply everywhere)

1. **One entry per screen.** Survivor, item, location, or event. Everything else hangs off it.
2. **Key number first.** Biggest, boldest element on the screen.
   - Survivor → health %
   - Island → day number
   - Resource → quantity in stock
   - Location → danger level
   - Event → day and time
3. **Search is the front door.** Global search reaches any entry in two taps.
4. **One accent colour.** Ember orange is the only brand colour. Stat colours appear only on data.
5. **Facts as chips, not paragraphs.** Short labels: `Day 14 · Rain · 3 alive in camp`.
6. **Everything links.** Names, items, and places in any text are tappable links to their entries.
7. **The log builds history.** Every state change writes a journal line. Users can follow survivors and pin entries.
8. **Free to read, depth on demand.** Summary first; tap to expand full stats and history.

---

## 3. Design tokens

### 3.1 Colour (dark only)

| Token | Hex | Use |
|---|---|---|
| `bg.page` | `#0F1110` | App background (ink) |
| `bg.surface` | `#181B19` | Cards, sheets |
| `bg.raised` | `#22262A` | Raised cards, modals |
| `bg.chip` | `#2A2F2B` | Chips, input fields |
| `line.hairline` | `#2E332F` | Dividers, card borders (1px) |
| `text.primary` | `#ECE7DA` | Body text (warm paper white) |
| `text.secondary` | `#A9A596` | Supporting text |
| `text.muted` | `#8C897E` | Captions, timestamps (5.4:1 on page; never on chips) |
| `accent.ember` | `#E8823A` | Brand accent: primary buttons, active tab, links, the fire icon |
| `accent.ember.soft` | `#E8823A26` | Ember at 15% for selected backgrounds |

**Stat colours (data only, never decoration):**
| Token | Hex | Meaning |
|---|---|---|
| `stat.health` | `#6FBF73` | Health, success, "alive" |
| `stat.water` | `#5BA8D6` | Hydration, rain, sea |
| `stat.food` | `#E3B04B` | Hunger, food stock |
| `stat.energy` | `#B48CE0` | Energy, rest, morale |
| `stat.danger` | `#F0607A` | Injury, threat, death, critical alerts |

Rules:
- Text on a stat-coloured chip uses the stat colour at full strength on a 15% tint of the same colour.
- Never put two accents side by side. Ember owns interactive elements; stat colours own data.
- Minimum contrast 4.5:1 for body text, 3:1 for large numbers and icons.

### 3.2 Typography

| Role | Font | Size / weight | Notes |
|---|---|---|---|
| Display number | Fraunces (serif) | 40 / 600 | The key number. Tabular figures. |
| Title | Fraunces (serif) | 24 / 600 | Entry names. Gives the "notebook" feel. |
| Heading | Inter | 17 / 600 | Section headers, sentence case |
| Body | Inter | 16 / 400, line-height 1.6 | |
| Journal | Fraunces (upright) | 16 / 400, line-height 1.6 | Log entries read like notes. Italic only for short quotes; long italic text is hard to read on dark. |
| Data / chip | JetBrains Mono | 13 / 500 | Stats, timestamps, coordinates |
| Label | Inter | 12 / 600, caps, +6% tracking | Section labels only (e.g., VITALS) |

Display-face decision (v1.8.11, 2026-11-28): key numbers stay Fraunces serif. All eight mockups
(`docs/codex-mockups/01–08.jpg`) render key numbers in serif, and v1.8.8 deliberately overrode the
doc's mono assignment — the mockups win. `castaway-tokens.json` was corrected to match (display face
Fraunces, weight 600, size 40); `CodexTheme.display()` was already Fraunces and is unchanged.

### 3.3 Spacing and layout
- 4px base grid. Common steps: 4, 8, 12, 16, 24, 32.
- Screen padding: 16px.
- **Roomy. One card per row** on phones; two columns max on tablets.
- Gap between cards: 12px. Inside cards: 16px padding.
- Bottom tab bar: 64px plus safe area.

### 3.4 Corners and elevation
- Cards and sheets: 14px radius.
- Buttons and chips: fully round (pill).
- Portraits: 12px radius (round-cornered squares, like Polaroids in a notebook).
- No drop shadows. Elevation comes from lighter surfaces plus a 1px hairline.

### 3.5 Motion
- Default: 200ms ease-out. Sheets: 300ms with a slight spring.
- **Numbers count** up or down when they change (300ms).
- **Day transition:** a slow fade from day to night tint on the map (600ms) and a "Day 15" stamp.
- **Survivors react:** portrait gets a subtle pulse in the stat colour when a vital changes; danger state gets a slow red breathing ring.
- Respect "reduce motion": swap all movement for instant cross-fades.

### 3.7 Readability rules
- **MUST** keep text contrast at 4.5:1 or higher. Checked pairs on `bg.page`: primary 15.4, secondary 7.7, muted 5.4, ember 6.9, danger/critical 6.0, watch 11.9.
- **MUST NOT** use `text.muted` on chips or `bg.chip`; use `text.secondary` there.
- **MUST** keep body text at 16px minimum and nothing under 12px.
- **SHOULD** cap line length at about 65 characters (`max-width: 65ch`) for body and journal text.
- **SHOULD** use pure-looking off-white (`text.primary`), never pure `#FFFFFF`, to cut glare on dark backgrounds.
- **SHOULD** limit any card to one key number, up to 4 chips, and one action.
- **SHOULD** left-align text; centre only the key number on small widgets.
- **SHOULD** use whitespace and section labels to separate groups instead of extra borders.
- **MUST** let numbers use tabular (monospaced) figures so columns line up as values change.

### 3.8 Tokens file
The tokens ship as two files alongside this document. **MUST** import one of them rather than copying values by hand.
- `castaway-tokens.json`: source of truth, for any framework or engine.
- `castaway-tokens.css`: the same values as CSS custom properties, plus base body styles and reduce-motion handling.

If a value here and in the tokens file ever differ, the tokens file wins. Update both together.

### 3.9 Colour-blind safety
Tested with deuteranopia, protanopia, and tritanopia simulations (the most common types of colour blindness).

- The original green "Good" vs red "Critical" nearly merged for deuteranopia (difference score 9; under ~20 is hard to tell apart). Fixed by:
  - **Good is neutral** (`status.good` = secondary text colour + check icon). Only problems get colour, which also makes problems pop at a glance.
  - **Watch** is a bright yellow `#F2C94C` and **Critical** a rose red `#F0607A`. Their difference roughly doubled (deuteranopia 24 → 48; protanopia 41 → 71).
- **MUST** pair every status colour with its icon and word (4.2).
- **MUST** give Critical a second cue beyond colour: the warning-triangle icon plus a thicker 3px left bar or ring.
- **SHOULD** use patterns for categories on charts (solid, dashed, dotted lines) when more than 3 series appear.
- **MUST** test new screens with a colour-blind simulator (browser dev tools or a design-tool plugin) before sign-off.

### 3.6 Voice
A **field journal**: terse, observational, warm, present tense, no exclamation marks.

- Log: *"Day 14, dusk. Rain overnight. Mara found fresh water near the ridge."*
- Alert: *"Theo is dehydrated. Water stock is 2 days."*
- Empty state: *"No one has explored the north cove yet."*
- Buttons: verb first, 1–3 words. "Follow survivor", "Pin entry", "Open map".

---

## 4. At a glance and navigation

The goal: **open the app and know how the island is doing in 3 seconds**, then reach any detail in 3 taps or fewer.

### 4.1 The 3-second test
Every screen **MUST** answer these at a glance, in this order, top to bottom:
1. **Is anything wrong?** (alerts, red items)
2. **How is it doing overall?** (the key number + a one-line status)
3. **What changed?** (since your last visit or the last in-game hour)
4. **What can I do next?** (one primary action, if any)

### 4.2 One status language everywhere
Every entity (survivor, camp, item stock, structure, place) gets one of four states. Same colour, icon, and word in every screen, so users learn it once.

| State | Colour | Icon | Word | Rule of thumb |
|---|---|---|---|---|
| Good | `status.good` (neutral) | `circle-check` | Good | Above 60% or no issues |
| Watch | `status.watch` (yellow) | `eye` | Watch | 25–60% or trending down |
| Critical | `status.critical` (rose red) | `alert-triangle` | Critical | Under 25% or in immediate danger |
| Inactive | `status.inactive` | `circle-dashed` | Missing / Deceased / Unknown | Not in play |

Only problems get colour. A screen where everything is fine should look calm and mostly neutral.

- **MUST** pair colour with the icon and word; never colour alone.
- **MUST** sort lists Critical → Watch → Good → Inactive by default.
- Thresholds live in one config so the simulation can tune them.

### 4.3 Glance components
| Component | What it shows | Where |
|---|---|---|
| **Status strip** | One row of counts: `2 Critical · 1 Watch · 3 Good`. Tap a count to filter to those entities. | Top of Island home and Survivors |
| **Vitals ring** | A thin ring around each portrait, split into 4 arcs (health, water, food, energy). Read a survivor's state without opening them. | Every portrait |
| **Summary line** | One generated sentence under each key number: "Dehydrated, resting at camp." | Every entry card and entry page |
| **Since you left** | Digest card: the 3–5 most important changes since the last visit, each linked. Dismissible. | Island home, after alerts |
| **Trend arrow** | ▲▼ with the change over the last in-game day next to every vital | Chips and rows |
| **Mini map dots** | Survivors as coloured status dots on the map | Island home map |

### 4.4 Navigation rules
- **Tabs:** 5 tabs, always visible, always in the same order (below). Tapping the active tab returns to its top.
- **Peek before you leap:** tapping any linked name, item, or place opens a **peek sheet** (half-height preview: key number, status, summary line, 4 chips). Swipe up or tap "Open" for the full page. This keeps users from getting lost in links.
- **Jump chips:** long entry pages show a sticky row of section chips under the header (`Vitals · Info · Inventory · Timeline · All data`). Tap to jump.
- **Same section order on every entity page:** Header → Key number → Status + summary → Chips → Sections → Timeline → All data.
- **Swipe between siblings:** on a survivor page, swipe left/right to go to the next/previous survivor in the current roster order. Same for items in a Codex category.
- **Breadcrumb title:** the header shows where you came from (`Survivors › Mara`). Back returns to the exact scroll position.
- **Pinned shelf:** a horizontal row of pinned and followed entries at the top of Island home. One tap to anything you care about.
- **Alerts are shortcuts:** tapping an alert opens the entity it's about.
- **Global search** from the Search tab, by pulling down on any screen, or `Ctrl/Cmd + K` on desktop. Shows recents first.
- **Map ↔ list toggle** on Island home and Codex → Places.
- **Tablet and desktop:** left sidebar replaces the tab bar; two panes (list on the left, entry on the right) so you never leave the list.

### 4.5 Scaling to many survivors
The layouts above assume a handful of survivors. The app **MUST** stay readable at 50, 200, or more.

| Count | Roster | Map | Island home |
|---|---|---|---|
| Up to 12 | Portrait grid, 2 per row | Individual portrait pins | Pinned shelf shows everyone |
| 13–50 | Grid, grouped by status, groups collapsible | Status dots; pins cluster when they overlap | Status strip + top 5 needing attention |
| 50+ | Dense list rows (portrait 32px, name, key number, status, mini vitals), grouped by camp, faction, or status | Clusters show a count and the worst status inside | Status strip + group summaries ("North camp: 1 Critical") |

- **Grouping:** users can group by status, location, camp, faction, or role. Each group header shows its count and worst status.
- **Virtualised lists:** render only visible rows so scrolling stays smooth at any size.
- **Bulk alerts:** when more than 3 entities hit the same problem, combine them into one alert ("6 survivors are dehydrated") that opens a filtered list.
- **Search and filters stay** in the same place regardless of count.

### 4.6 Tabs

Bottom tab bar, 5 tabs:

| Tab | Icon | Screen |
|---|---|---|
| Island | map | Map + today's summary (home) |
| Survivors | users | Roster grid |
| Log | notebook | Journal timeline |
| Codex | book | Wiki of items, places, species |
| Search | search | Global search |

Active tab: ember icon + label. Inactive: `text.secondary` icon + label (labels always shown; icons alone are harder to read at a glance).

---

## 5. Screens

### 5.1 Island (home)
- **Order (follows the 3-second test, 4.1):** status strip → alerts → key number + summary → since you left → pinned shelf → map → camp totals.
- **Map:** island map (~40% of screen, tap to expand full screen). Survivors shown as small portrait pins. Camp marked with an ember fire icon. Explored areas lit; unexplored areas fogged.
- **Key number:** `DAY 14` in display mono, with time-of-day and weather chips: `Dusk · Rain · 24°C`.
- **Draggable sheet** (AllTrails-style) with:
  - Camp totals as progress bars: Food, Water, Shelter, Morale (MyFitnessPal-style "eaten vs goal").
  - "Needs attention" list: survivors in danger, sorted by severity.
  - Latest 3 log lines with "See full log".

### 5.2 Survivors (roster)
- Grid of portrait cards, 2 per row (Letterboxd-style).
- Each card: portrait, name, health % in mono, a 4-segment mini vitals bar (health, water, food, energy), status chip (`Exploring`, `Resting`, `Injured`, `Missing`, `Deceased`).
- Sort: health, name, days survived. Filter by status.
- Deceased survivors stay in the roster, greyed, with a day-of-death chip.

### 5.3 Survivor entry (the core wiki page)
Order top to bottom:
1. **Header:** portrait (reacts to state), name in serif title, role chip (`Fisher`, `Builder`, `Medic`, `Scout`), `Day 14 survived`.
2. **Key number:** health `72%` in display mono, coloured by state.
3. **Vitals row** (OP.GG-style stat chips): Water, Food, Energy, Morale, each with a value and trend arrow.
4. **Infobox** (Fandom-style): Age, Origin, Skills, Location now, Carrying, Relationships (linked).
5. **Traits:** chips (`Calm under pressure`, `Poor swimmer`).
6. **Timeline:** this survivor's log entries, newest first.
7. **Actions:** `Follow survivor` (primary, ember), `Pin entry` (secondary).

### 5.4 Log (journal)
- Vertical timeline grouped by day, with day headers as sticky labels.
- Each entry: time chip, serif-italic journal text, linked names/items/places, a small stat-coloured dot showing the type (water, food, danger, etc.).
- Filters: All, Danger, Discoveries, Relationships, Deaths.
- Followed survivors' entries are marked with an ember dot.

### 5.5 Codex (wiki)
- Categories as cards: Items, Places, Plants, Animals, Weather.
- **Entry page (Vivino-style "scan and rate"):** illustration, name, key number (stock count for items, danger level for places, edibility for plants), fact chips, "Discovered by" (linked survivor), "Day discovered", and a "Seen in log" list.
- Undiscovered entries appear as silhouettes with `???` until a survivor finds them.

### 5.6 Search
- One input, recent searches, and results grouped by type (Survivors, Items, Places, Events).
- Results show the key number on the right of each row.

### 5.7 Timeline replay and daily recaps
- **Replay scrubber:** reached from the Control dock's day scrubber or Log → "Replay". A horizontal timeline with a handle; dragging it rewinds the whole app (map, vitals, roster) to that moment. A banner reads "Viewing Day 9 · Return to now". Event markers on the scrubber use status colours so big moments are easy to find.
- **Playback:** play, pause, and speed while in replay. Live simulation keeps running underneath unless paused.
- **Daily recap card:** at the end of each in-game day, generate a 2–4 sentence recap in journal voice from that day's most important events ("Day 14. Water ran low. Mara found a spring on the north ridge. Theo grew weaker."). Recaps head each day in the Log and can be opened as a full page with that day's key stats.
- **Chapters:** every 7 days, a chapter card summarises the week, with the biggest changes and a trend chart.
- Recaps are built from `Event` data: rank events by severity and how many entities they touch; take the top 3–4.

### 5.8 Compare
- Pick 2 (up to 4) survivors, items, or places of the same type from a list or peek sheet ("Compare").
- Side-by-side columns: key number, status, each vital as a bar, infobox fields aligned row by row, with differences highlighted (the better value in `text.primary`, the other in `text.secondary`).
- On phones, 2 columns; swipe for more.

### 5.9 Relationships
- **Relationship web:** survivors as portraits connected by lines. Line thickness = bond strength; solid line = positive, dashed line = negative (so it works without colour). Tap a line to see shared events.
- **Per survivor:** a list sorted by bond, strongest first, each with a bond bar and the last shared event.
- Groups or factions appear as soft shaded areas using the category palette, each with a label.

### 5.10 Stats dashboard
Reached from Island home → "Stats".
- Charts over time: population, average health, food stock, water stock, morale, deaths, discoveries, structures built.
- Each chart is a card: title, current value as the key number, trend over the selected range, and a line chart (trend chart spec in 8.6).
- Range chips: `Today` `7 days` `All`. Tap a point to jump to that day in replay.
- Records card: longest survivor, worst day, most discoveries in a day.

### 5.11 First run
- **3-screen intro** (skippable): 1) "Every survivor, item, and place has its own page." 2) The four status states, shown as chips. 3) Peek sheets and the Control dock.
- **Coach marks** the first time a user sees the status strip, a vitals ring, and the replay scrubber. One at a time, dismissible, never shown again.
- **Brand-new island empty states:** Log: "Day 1. The survivors are waking up on the beach." Codex: silhouettes with "Nothing discovered yet." Stats: "Charts appear after the first day."
- A "Show me around again" option lives in Settings.

### 5.12 Settings and personalisation
- **Card chips:** choose which 4 stats show on survivor cards and peek sheets (default: health, water, food, energy).
- **Alert levels:** adjust the Watch and Critical thresholds per vital; restore defaults in one tap.
- **Notifications:** per alert level (Info, Notice, Warning, Critical) choose: off, in-app only, or push. Followed survivors can get their own setting.
- **Auto-pause:** pause the simulation on Critical alerts (on/off).
- **Display:** text size, reduce motion, show/hide the "Since you left" card, default grouping for the roster.
- **Shortcuts** list and "Developer inspector".
- Preferences are saved per user (see `UserPrefs` in section 7).

### 5.13 Component gallery
A hidden screen (Settings → "Component gallery", or a dev build flag) that shows **every component in every state**: chips in all status colours, vitals bars at 0/25/60/100%, portraits in all states, alert banners at all levels, empty/loading/error states, buttons, sheets, tables, charts, and the Control dock. Every token swatch is shown with its name and hex.
- **MUST** be updated whenever a component is added or changed.
- Used to check the build against this document and to test colour-blind and large-text modes in one place.

---

## 6. Components

| Component | Spec |
|---|---|
| **Stat chip** | Pill, `bg.chip`, mono 12px value, label in muted caps, optional trend arrow (▲▼) in stat colour |
| **Vitals bar** | 4px tall, rounded, track `bg.chip`, fill in stat colour; turns `stat.danger` under 25% |
| **Portrait** | 12px radius; states: normal, pulse (vital changed), danger ring, greyscale (deceased) |
| **Entry card** | `bg.surface`, 1px hairline, 14px radius, 16px padding |
| **Infobox** | Two-column key/value table inside an entry card, keys muted, values primary, links ember |
| **Log line** | Time chip + serif italic text + type dot; linked words underlined on press |
| **Primary button** | Pill, ember fill, ink text (`#0F1110`), 48px tall |
| **Secondary button** | Pill, transparent, 1px hairline, primary text |
| **Day stamp** | Mono, caps, ember, appears on day change |
| **Sheet** | `bg.surface`, top radius 20px, grab handle 36×4px |

---

## 7. Data model (what the simulation must expose)

```yaml
Survivor:
  id: string
  name: string
  portrait: asset
  role: Fisher | Builder | Medic | Scout | Cook | Leader
  age: int
  origin: string
  status: Exploring | Resting | Working | Injured | Missing | Deceased
  vitals:            # 0–100
    health: int
    water: int
    food: int
    energy: int
    morale: int
  skills: { name: string, level: 1-5 }[]
  traits: string[]
  location_id: ref Location
  inventory: { item_id: ref Item, qty: int }[]
  relationships: { survivor_id: ref Survivor, bond: -100..100 }[]
  day_joined: int
  day_died: int | null

Item:
  id, name, category (Food | Tool | Material | Medicine)
  stock: int
  discovered_by: ref Survivor
  day_discovered: int

Location:
  id, name, coordinates, terrain
  danger: 0-5
  resources: ref Item[]
  explored: bool

Event:
  id, day, time
  type: Discovery | Danger | Injury | Death | Relationship | Weather | Build
  text: string       # journal-voice sentence
  links: ref[]       # survivors, items, places mentioned
  vital_changes: { survivor_id, stat, delta }[]

Island:
  day: int
  time_of_day: Dawn | Day | Dusk | Night
  weather: Clear | Rain | Storm | Fog
  temperature_c: int
  camp: { food, water, shelter, morale }   # 0–100

Snapshot:            # for timeline replay (5.7)
  day: int
  time: string
  state: full or delta state of Island, Survivors, Items, Locations
  # store a full snapshot each in-game day and deltas in between

DayRecap:            # daily recap and chapters (5.7)
  day: int
  text: string       # 2–4 sentences, journal voice
  top_event_ids: ref Event[]
  stats: { population, avg_health, food, water, morale }

Group:               # camps, factions, teams (4.5, 5.9)
  id, name
  category_colour: index into colour.category
  leader_id: ref Survivor
  member_ids: ref Survivor[]
  territory: ref Location[]

UserPrefs:           # personalisation (5.12)
  card_chips: string[4]
  thresholds: { stat: { watch: int, critical: int } }
  notifications: { info, notice, warning, critical: off | in_app | push }
  auto_pause_on_critical: bool
  text_scale: float
  reduce_motion: bool
  show_since_you_left: bool
  roster_grouping: status | location | camp | faction | role
  last_visit: { day: int, time: string }   # drives "Since you left"
  onboarding_done: bool
```

---

## 8. Keep everything the simulation already shows

**Golden rule: restyle, never remove.** This document changes how things look, not what is shown. Every number, label, list, chart, control, and screen that exists in the simulation today must still be visible and reachable after the redesign. If something doesn't fit a pattern here, it gets a home anyway (see 8.3). Nothing is deleted, merged away, or hidden behind a developer flag unless it was already hidden.

### 8.1 Step 1: Audit before changing anything
Walk through every screen, panel, overlay, tooltip, and control in the current build and record it in a **Display Inventory**. Keep this table in the repo (`docs/display-inventory.md`) and update it as you go.

| # | Element (as shown today) | Where it is now | Data type | Updates | Interactive? | New pattern | New home | Done |
|---|---|---|---|---|---|---|---|---|
| 1 | Survivor hunger value | Side panel | int 0–100 | every tick | no | Vitals bar + stat chip | Survivor entry → Vitals | ☐ |
| 2 | Sim speed buttons | Top bar | enum | on click | yes | Control dock | Global dock | ☐ |
| … | | | | | | | | |

Include the small things: tooltips, hover text, debug readouts, counters, legends, keyboard shortcuts, sounds, and notifications.

### 8.2 Step 2: Classify each element into a pattern

| If the element is… | Use this pattern | Component |
|---|---|---|
| The single most important number for something | Key number | Display number (3.2) |
| A value with a range or max (0–100, 3/10) | Vitals bar + value | Vitals bar, stat chip |
| A short status, tag, or category | Chip | Stat chip / status chip |
| A set of labelled facts about one thing | Infobox | Infobox |
| Many things of the same type | Roster grid (visual) or list rows (dense) | Entry card / list row |
| Something that happened at a point in time | Log line | Log line |
| Anything with a position | Map pin or map layer | Map |
| A value changing over time | Trend chart or sparkline | Trend chart (8.6) |
| A grid of many values (spreadsheet-like) | Data table | Data table (8.6) |
| A warning or problem | Alert, by severity | Alert banner (9.6) |
| Simulation controls (play, pause, speed, step, seed, reset) | Control dock | Control dock (8.6) |
| Options and preferences | Settings sheet | Settings sheet (8.6) |
| Debug or developer readouts | Inspector | Inspector panel (8.6) |
| Long descriptive text | Body text inside an entry card | Entry card |
| Anything else | Generic entity page or "All data" table | 8.3 / 9.1 |

### 8.3 Step 3: Decide where it lives
Ask in this order and stop at the first yes:

1. **Does it describe one specific thing** (a survivor, item, place, animal, building)? → That thing's **entry page**.
2. **Does it describe the whole island or camp** (day, weather, totals, population)? → **Island home** sheet.
3. **Is it something that happened?** → **Log** (and the timeline of every entity it mentions).
4. **Is it reference knowledge** (what an item does, a recipe, a species)? → **Codex**.
5. **Does it control the simulation?** → **Control dock**.
6. **Is it a setting?** → **Settings sheet**.
7. **Is it for developers?** → **Inspector**.
8. **None of the above?** → Create a new Codex category or a new section on the Island sheet named for it. Never drop it.

If something is currently shown in two places, keep it in both, styled the same way.

### 8.4 Step 4: Restyle with tokens
- Replace every raw colour, font, radius, and spacing value with the tokens in section 3.
- Keep existing labels, but rewrite them in sentence case and the field-journal voice (3.6) where that doesn't change meaning.
- Keep existing keyboard shortcuts and add them to the Settings sheet's "Shortcuts" list.

### 8.5 Too much on one screen? Collapse, don't cut
Use **three tiers** on every entry page and on the Island sheet:

| Tier | What | How it shows |
|---|---|---|
| 1. At a glance | Key number + up to 4 stat chips | Always visible at the top |
| 2. Sections | Infobox, vitals, traits, inventory, relationships, timeline, etc. | Collapsible sections, open by default if the old UI showed them up front |
| 3. All data | **Every** field the simulation has for this entity, raw | An "All data" section at the bottom: a two-column key/value data table in mono, searchable |

Tier 3 is the safety net: if a value existed anywhere in the old UI, it is guaranteed to appear in "All data" even before it gets a nicer home.

### 8.6 Components added for existing content

| Component | Spec |
|---|---|
| **Control dock** | Floating pill bar above the tab bar, `bg.raised`, 1px hairline. Contains: play/pause (ember when playing), step, speed chips (`1×` `2×` `4×` `8×`), day scrubber, and an overflow menu for seed, reset, save, load, and any other existing controls. Collapses to a single play/pause button when scrolling. All existing controls must remain reachable here. |
| **Data table** | `bg.surface`, mono 12px, header row in muted caps, rows separated by hairlines, numbers right-aligned, sticky first column, horizontal scroll if needed. Sortable headers. |
| **Trend chart** | Line chart, 2px line in the stat colour, no fill or a 10% fill, hairline gridlines, mono axis labels in `text.muted`, current value labelled at the line end. Sparkline version: 24px tall, no axes, for chips and rows. |
| **Alert banner** | Full-width card with a 3px left bar in the severity colour, icon, one-line message, optional action. Stacks under the key number on Island home. |
| **Settings sheet** | Bottom sheet with grouped list rows; toggles in ember when on. |
| **Inspector panel** | Hidden by default; opened from Settings → "Developer inspector" or a shortcut. Mono, dense, data tables. Keep every existing debug readout here. |
| **Tooltip** | `bg.raised`, 1px hairline, 8px radius, body 13px. Keep all existing tooltip text. |
| **Toast** | Bottom, above the dock, `bg.raised`, auto-dismiss 4s, journal voice. |

### 8.7 Live updates
- Values update in place; nothing jumps or reflows when a number changes.
- Numbers count to the new value (300ms). At high sim speeds (4× and up), skip the animation and update instantly.
- Throttle UI refreshes to at most 10 per second; the simulation can tick faster.
- Lists keep their sort order stable during a tick; re-sort only on user action or once per in-game hour.

### 8.8 Sign-off checklist
- [ ] Display Inventory row count before the redesign = rows marked Done after.
- [ ] Every row has a "New home" that a user can reach in 3 taps or fewer.
- [ ] Every entity page has an "All data" section listing every field.
- [ ] All existing controls work from the Control dock.
- [ ] All existing tooltips, shortcuts, sounds, and notifications still fire.
- [ ] Side-by-side screenshots of old and new screens reviewed for missing items.
- [ ] No raw hex, font, or spacing values remain in components.
- [ ] Every component appears in the Component gallery in every state.
- [ ] Screens checked with deuteranopia, protanopia, and tritanopia simulation.
- [ ] Roster, map, and alerts tested with 5, 50, and 200 survivors.

---

## 9. Extending to everything else in the simulation

The simulation will keep growing. Any new system (crafting, wildlife, disease, factions, anything) plugs in using the same rules, so the app stays consistent without a new design pass.

### 9.1 Generic entity template
Every entity type, existing or new, is described with this template. Fill it in before building UI for it.

```yaml
EntityType:
  name: string               # e.g. "Animal"
  icon: string               # outline icon name (9.4)
  key_number:
    field: string            # the one number that leads the page
    format: percent | count | level | days | temperature | custom
    colour: stat token or text.primary
  chips: field[]             # up to 4, shown under the key number
  infobox: field[]           # labelled facts
  sections: string[]         # e.g. Inventory, Relationships, Timeline
  list_view: grid | rows     # grid if it has a portrait/illustration, rows otherwise
  map: pin | layer | none
  log_events: string[]       # event types this entity can create
  codex: bool                # does it get a Codex reference page?
  undiscovered_state: bool   # silhouette + ??? until found
```

The generic entity page renders any type from this template: header, key number, chips, infobox, sections, timeline, "All data".

### 9.2 Choosing the key number
Pick the value a player would check first, using this order:
1. **Survival or danger** (health, threat, durability).
2. **Quantity** (stock, population, count).
3. **Progress** (build %, skill level, days until).
4. **Identity** (rank, tier) if nothing above applies.

### 9.3 Colour for new stats
- Map a new stat to the **closest existing meaning**: anything about life or condition → `stat.health`; liquids, weather, sea → `stat.water`; food, supplies, resources → `stat.food`; rest, mood, social → `stat.energy`; harm, threat, sickness → `stat.danger`.
- If no meaning fits, use `text.primary`. Do not invent new colours for single stats.
- **Categories only** (factions, teams, biomes) may use the reserve palette, in this order: `#4FB3A6` teal, `#D9789A` rose, `#C9B48A` sand, `#8FA3BF` slate, `#9DBF6F` moss. Pair each with a label; never colour alone.

### 9.4 Icons
Outline icons only (Tabler or Lucide), 20px, 1.5px stroke, `text.secondary` by default, ember when active.

| Concept | Icon | Concept | Icon |
|---|---|---|---|
| Island / map | `map` | Health | `heart` |
| Survivor | `user` | Water | `droplet` |
| Group | `users` | Food | `meat` / `apple` |
| Log | `notebook` | Energy | `bolt` |
| Codex | `book` | Morale | `mood-smile` |
| Search | `search` | Danger | `alert-triangle` |
| Camp / fire | `flame` | Shelter / building | `home` / `building` |
| Weather | `cloud-rain` | Tool / crafting | `tool` / `hammer` |
| Animal | `paw` | Plant | `plant` |
| Injury / disease | `bandage` / `virus` | Relationship | `heart-handshake` |
| Time / day | `clock` / `sun` / `moon` | Signal / rescue | `antenna` / `flare` |

### 9.5 Formatting
- Percent for 0–100 values: `72%`. Counts as integers: `14`. Large numbers: `1.2k`.
- Time: `D14 · 18:20`. Durations: `2d 4h`. Temperature: `24°C`.
- Trends: `▲ 3` / `▼ 5` in the stat colour (danger for a bad direction if clearer).
- Unknown values: `—`. Undiscovered: `???`.

### 9.6 Alert severity

| Level | Colour | Behaviour | Example |
|---|---|---|---|
| Info | `text.muted` | Log only | "Wind picked up from the east." |
| Notice | `accent.ember` | Log + toast | "Mara reached the north ridge." |
| Warning | `status.watch` | Log + banner on Island home | "Food stock is 3 days." |
| Critical | `status.critical` | Log + banner + portrait danger ring + optional auto-pause | "Theo is unconscious." |

### 9.7 Likely systems and where they go

| System | Entity | Key number | Chips | Lives in |
|---|---|---|---|---|
| Weather | Island | Temperature | Condition, wind, rain chance, forecast | Island home + Log |
| Time and seasons | Island | Day | Time of day, season, daylight left | Island home header |
| Inventory | Item | Stock | Category, weight, spoils in, owner | Codex + survivor sections |
| Crafting | Recipe | Craftable count | Inputs, tool needed, time, skill | Codex → Recipes |
| Building | Structure | Build % / durability | Type, builders, materials, shelter value | Map pins + Codex → Structures |
| Wildlife | Animal | Threat or population | Behaviour, habitat, edible, tamed | Codex → Animals + map layer |
| Plants and foraging | Plant | Edibility | Season, location, regrowth, uses | Codex → Plants |
| Injuries and disease | Condition | Severity | Affected survivors, duration, treatment | Survivor sections + Codex |
| Relationships | Bond | Bond score | Trust, conflict, shared events | Survivor section + relationship view |
| Factions or groups | Group | Members | Leader, morale, territory, stance | Survivors tab filter + Codex |
| Skills | Skill | Level | XP, next level, holders | Survivor section + Codex |
| Goals or tasks | Task | Progress % | Assignee, deadline, reward | Island home sheet "Tasks" |
| Exploration | Location | Danger | Terrain, explored %, resources | Map + Codex → Places |
| Rescue / signals | Signal | Chance of rescue | Fire size, visibility, ships seen | Island home sheet |
| Economy / trade | Trade | Value | Parties, items, day | Log + Codex |
| Sim statistics | Island | Population | Deaths, births, avg health, resources total | Island home → Stats (trend charts) |

### 9.8 Empty, loading, and error states
- **Empty:** a muted outline icon, one line in journal voice ("No animals spotted yet."), and an action if one exists.
- **Loading:** hairline skeleton blocks in `bg.chip`; no spinners for under a second.
- **Error:** alert banner, Warning level: what happened and what to do ("The save didn't load. Try another slot.").

### 9.9 Checklist for adding a new system
1. Fill in the entity template (9.1).
2. Choose the key number (9.2), colours (9.3), and icon (9.4).
3. Add its events to the `Event.type` list and write 3 sample log lines in journal voice.
4. Add its fields to the data model (section 7).
5. Add it to the Display Inventory (8.1) so it's tracked.
6. Confirm every field appears at least in "All data" (8.5).

---

## 10. Accessibility
- Never rely on colour alone: every stat colour pairs with an icon and a label.
- Minimum touch target 44×44.
- Dynamic type supported up to 200%; the display number scales down first.
- All portraits have alt text: name, status, and health.
- Reduce-motion mode as described in 3.5.

---

## 11. Do and don't

| Do | Don't |
|---|---|
| Lead every screen with one big number | Show five equally loud numbers |
| Use ember only for actions and links | Use ember for data or decoration |
| Write log lines like field notes | Write system messages ("Event #4821 occurred") |
| Keep deceased survivors visible, greyed | Delete them from the roster |
| Use chips for facts | Write paragraphs of stats |
| Stay dark everywhere | Add a light mode or white panels |
| Keep every existing element, restyled | Remove or merge away anything the simulation shows today |
| Collapse dense screens into sections | Cut data to make a screen look cleaner |
| Map new stats to existing stat colours | Invent a new colour for each new stat |

---

## 12. Handoff notes for the building agent
- Treat this document as the source of truth for look and feel; the simulation logic is yours.
- **Start with the Display Inventory (8.1).** Do not restyle anything until every currently displayed element is listed.
- Build the token set (section 3) first and reference tokens, never raw hex values, in components.
- Build the generic entity page (9.1) and the "All data" section (8.5) early. They guarantee nothing is lost while the nicer layouts come in.
- Every simulation state change should emit an `Event` (section 7) so the Log and timelines fill themselves.
- Priority order: Display Inventory → tokens file → Component gallery → Control dock → Survivor entry → Island home → Log → Survivors roster (with scaling, 4.5) → Codex → Search → Inspector → Replay and recaps → Stats → Compare → Relationships → Settings → First run.
- Build the Component gallery (5.13) right after the tokens, and add each component to it as you build it.
- Test every screen with a colour-blind simulator and at 200% text size before sign-off.
- For any system not covered here, follow section 9 rather than inventing new patterns.
- Finish with the sign-off checklist (8.8).
- Placeholder art: simple flat portraits on `bg.raised`; no copyrighted characters.
