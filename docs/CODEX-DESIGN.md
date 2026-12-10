# Castaway Codex — App Design Document

> A dark, field-notes style companion app for an island survivor simulation.
> Built on the patterns shared by top data-driven wiki apps (MyFitnessPal, Fandom, Vivino, Discogs, AllTrails, Letterboxd, OP.GG).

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
| `text.muted` | `#6F6C62` | Captions, timestamps |
| `accent.ember` | `#E8823A` | Brand accent: primary buttons, active tab, links, the fire icon |
| `accent.ember.soft` | `#E8823A26` | Ember at 15% for selected backgrounds |

**Stat colours (data only, never decoration):**
| Token | Hex | Meaning |
|---|---|---|
| `stat.health` | `#6FBF73` | Health, success, "alive" |
| `stat.water` | `#5BA8D6` | Hydration, rain, sea |
| `stat.food` | `#E3B04B` | Hunger, food stock |
| `stat.energy` | `#B48CE0` | Energy, rest, morale |
| `stat.danger` | `#E05A4F` | Injury, threat, death, critical alerts |

Rules:
- Text on a stat-coloured chip uses the stat colour at full strength on a 15% tint of the same colour.
- Never put two accents side by side. Ember owns interactive elements; stat colours own data.
- Minimum contrast 4.5:1 for body text, 3:1 for large numbers and icons.

### 3.2 Typography

| Role | Font | Size / weight | Notes |
|---|---|---|---|
| Display number | JetBrains Mono | 40 / 600 | The key number. Tabular figures. |
| Title | Fraunces (serif) | 24 / 600 | Entry names. Gives the "notebook" feel. |
| Heading | Inter | 17 / 600 | Section headers, sentence case |
| Body | Inter | 15 / 400, line-height 1.5 | |
| Journal | Fraunces italic | 15 / 400 | Log entries read like handwritten notes |
| Data / chip | JetBrains Mono | 12–13 / 500 | Stats, timestamps, coordinates |
| Label | Inter | 11 / 600, caps, +6% tracking | Section labels only (e.g., VITALS) |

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

### 3.6 Voice
A **field journal**: terse, observational, warm, present tense, no exclamation marks.

- Log: *"Day 14, dusk. Rain overnight. Mara found fresh water near the ridge."*
- Alert: *"Theo is dehydrated. Water stock is 2 days."*
- Empty state: *"No one has explored the north cove yet."*
- Buttons: verb first, 1–3 words. "Follow survivor", "Pin entry", "Open map".

---

## 4. Navigation

Bottom tab bar, 5 tabs:

| Tab | Icon | Screen |
|---|---|---|
| Island | map | Map + today's summary (home) |
| Survivors | users | Roster grid |
| Log | notebook | Journal timeline |
| Codex | book | Wiki of items, places, species |
| Search | search | Global search |

Active tab: ember icon + label. Inactive: `text.muted`.

---

## 5. Screens

### 5.1 Island (home)
- **Top:** island map (~55% of screen). Survivors shown as small portrait pins. Camp marked with an ember fire icon. Explored areas lit; unexplored areas fogged.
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
| Warning | `stat.food` | Log + banner on Island home | "Food stock is 3 days." |
| Critical | `stat.danger` | Log + banner + portrait danger ring + optional auto-pause | "Theo is unconscious." |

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
- Priority order: Display Inventory → tokens → Control dock → Survivor entry → Island home → Log → Survivors roster → Codex → Search → Inspector.
- For any system not covered here, follow section 9 rather than inventing new patterns.
- Finish with the sign-off checklist (8.8).
- Placeholder art: simple flat portraits on `bg.raised`; no copyrighted characters.
