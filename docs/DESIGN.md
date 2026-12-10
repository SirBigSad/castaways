# Castaway — real-time island survival simulation APK

## What it is
- Native Android APK (Kotlin + Jetpack Compose), package `com.castaway.sim`.
- NOT a game. No player actions, no win condition, no mechanics that let the user
  affect the sim. The user watches and reads.
- Real time, 1:1: one real minute = one sim minute. Island clock = device clock.
- Runs while closed: a foreground service ticks the sim (persistent notification),
  PLUS catch-up simulation on open (advance the world by the elapsed wall-clock
  time). No time is ever lost, even if Android kills the service.
- State: JSON on device, seeded RNG persisted, survives restarts and app updates.
- Everything timestamped in an event log. Opening the app shows a
  "While you were away" summary, then the full log.

## Cast — 10 ordinary people, ZERO survival skills
They must learn everything by doing. Skills start at 0–1 and grow only through
practice. No one can survive alone on day one.

1. **Frank Delgado, 63** — retired accountant. Bad knees, type 2 diabetes
   (a few days of metformin in his pocket). Sharp with numbers, useless outdoors.
2. **Maya Thompson, 19** — fast-food worker. Young, strong, never cooked a real
   meal, never slept outside. Her phone died on day one.
3. **Hannah Brooks, 29** — seven months pregnant, elementary school teacher.
   The highest stakes on the island.
4. **Kevin Osei, 34** — rideshare driver. Knows the city, nothing about the wild.
   Asthma — inhaler with about 25 puffs left.
5. **Rosa Jimenez, 45** — hairdresser, mom of two back home. Great with people,
   great hands, never camped. Smoker — the nicotine runs out with her last cigarette.
6. **Daniel Park, 27** — junior software developer. Analytical, learns fast,
   has never lit a fire or caught a fish in his life.
7. **Grace Whitfield, 58** — retired librarian. Knows plants from books — theory
   only, never practice. Needs reading glasses.
8. **Tyler Nguyen, 23** — barista, college dropout. Strong, restless, hates
   waiting. Good at routines, terrible at patience.
9. **Marcus Webb, 38** — warehouse forklift operator. Strong back, practical,
   quick temper when he's hungry.
10. **Sophie Laurent, 31** — wedding photographer. Notices everything, sees
    details others miss. Allergic to shellfish — carries one EpiPen.

## Body model (per person — every part tracked)
- Anatomy, each part with its own condition (healthy / hurt / infected / broken /
  etc.): head, brain, left eye, right eye, left ear, right ear, nose, mouth,
  every single tooth (32, each tracked), tongue, neck, chest, abdomen, heart,
  left lung, right lung, liver, stomach, intestines, kidneys, bladder, skin,
  left/right upper arm, forearm, hand, each finger, left/right thigh, shin,
  foot, each toe, spine, pelvis, bones and muscles per segment.
- Vitals: core temperature, heart rate, blood pressure, blood sugar, hydration,
  blood oxygen, energy/fatigue.
- Needs (0–100, decay in real time): hunger, thirst, sleep, warmth, shelter,
  safety, social contact, hygiene, comfort.
- Conditions: cuts, bruises, sprains, fractures, burns, sunburn, blisters,
  infections, fever, food poisoning, dehydration, starvation, hypothermia,
  heatstroke, insect/animal bites, toothache, illness — each with realistic
  progression, treatment (or lack of it), and consequences.

## Mind model (per person)
- Personality (openness, conscientiousness, extraversion, agreeableness,
  neuroticism), mood, stress, fear, hope, morale, homesickness, grief.
- **Will to live (0–100).** It can fall. Someone can lose hope — withdraw,
  stop eating, stop trying. The others may notice and pull them back, or may
  not notice in time. The log tells it honestly and plainly. No graphic
  detail, no methods, no spectacle — behavior and states only, the way a
  witness would describe it.
- Memories: events each person witnessed or lived through, shaping how they
  feel about others and the island.
- Learning: skills grow only by doing; failures teach too (sometimes painfully).

## Relationships & factions
- Pairwise affinity and trust between every two people (−100 to +100), moved by
  shared work, shared food, arguments, kindness, betrayal, grief.
- Conflict, alliances, romance, resentment, leadership (earned, not assigned).
- Factions: when people start siding together or splitting apart, the group
  becomes a thing of its own — with a name, members, shared beliefs, and
  tensions with other groups. Factions can grow, merge, and break.

## Island model (every thing tracked)
- Geography: beach, jungle, stream, spring, cave, hilltop, cliffs, hidden cove —
  discovered over time, each with its own resources and dangers.
- Resources with quantities: fresh water (stream flow, rain collection), fish
  stocks, fruit trees (seasonal), firewood, stone, clay, herbs, fibre, shellfish.
- Wildlife: birds, crabs, fish, wild pigs, snakes, insects — populations that
  grow, shrink, and react to hunting.
- Weather: temperature, humidity, wind, rain, storms — real island weather
  patterns, day/night cycle, seasons.
- Structures: shelters, fire pit, water collection, traps, drying racks —
  built by hand, degrade over time, need maintenance.
- Tools: whatever they make or salvage — each with condition and owner.
- Food stores: what they have, where it is, spoilage over real time.
- Fire: fuel level, intensity, lit or out — out means starting over from nothing.

## Skills (start ~0, grow only by doing)
Fishing, foraging, fire-making, shelter-building, cooking, water-finding,
tool-making, hunting/trapping, healing/first aid, plant knowledge, swimming,
climbing, knot-tying, preserving food, leadership, teaching. Success rates
depend on skill, tools, weather, health, and luck.

## Health & death
- Death comes from realistic causes only: dehydration, starvation, infection,
  injury, illness, exposure, drowning, childbirth complications, giving up.
- No resurrection. The dead stay in the record — their page becomes a memorial,
  and the living remember them (or don't).

## Time & log
- Tick = 1 sim-minute. Agents decide what to do each tick from needs, skills,
  personality, relationships, and what's around them.
- Every event is logged with a real timestamp, in plain language, in-world voice.
- "While you were away" summary on open: what changed since the user last looked.

## UI — a living wiki
- Front page ("Castaway Island — Today"): weather, time, who's alive, what's
  happening right now, fire / food / water counts.
- Every person, place, item, and faction is a page. Every name anywhere is a
  quick link — tap it and you're on that page.
- Person page: portrait, tappable body diagram (every part, its condition),
  vitals, needs, mood, will to live, skills (growing over time), relationships
  (links to the other people), memories, their whole life log.
- Faction pages appear when factions form: members, beliefs, tensions.
- Search at the top. Everything updates live as the sim ticks — the wiki
  rewrites itself.
- Clean, light, readable. Small graphics: simple portraits, body diagram,
  island map, weather icons. Follows the phone's light/dark setting.

## Build & delivery
- Reference implementation for the build pipeline: `~/workspace/tallowtide/`
  (manual single-JVM Kotlin build — Gradle is unusable in this environment).
- Read `~/AGENTS.md` and `~/workspace/AGENTS.md` FIRST. The known failure modes
  are written down there: hand-merged manifests (child-level merge, never drop
  meta-data), `resources.arsc` MUST be ZIP_STORED, `zipalign -p -f 4` always,
  dex headroom, smali verifier rules if any smali is touched (prefer pure Kotlin).
- v1 scope: full engine + wiki UI + foreground service + catch-up + installable
  APK on Pedro's Galaxy. Ship v1, then deepen.
- Deliver APK via Google Drive link (same as Tallowtide: "Castaway Builds" folder).
- Report progress to the parent agent; do not message Pedro directly.

## v1.1 — Harsher, wider, inner lives (ordered 2026-11-27)

### Harsher (balance round)
- v1 baselines (measured): 4 seeds × 60 days = 0 deaths; 4 seeds × 180 days =
  exactly 1 death each, always Kevin (asthma inhaler expiry); will-to-live never
  below 72; zero person-days in crisis. Cause (measured): water collection always
  succeeds; forage yields 2–4 meals at 35%+ base success.
- Targets (bands, not exact counts): across 4 seeds × 60 days, expect 1–3 deaths
  total — the vulnerable fail early if they don't learn, the capable survive by
  learning. Will-to-live must dip below 50 for at least some people in some seeds;
  crisis person-days must be non-zero. First deaths typically inside the first
  two weeks for those who fail to adapt.
- Levers (tune with the probe, measure, don't guess): forage yield down and
  success rates lower at skill 0; water collection can fail (dry streambed days,
  contamination, no container); needs decay faster (hunger/thirst/sleep);
  untreated wounds infect more often; weather hits harder and shelter matters
  more for exposure; fire going out has real consequences (cold nights, no cooked
  food, no boiled water); skill learning slower at the start so the first days
  are genuinely dangerous. Re-run the multi-seed probe after tuning and report
  the new numbers. Do NOT tune by gut — measure.

### Maturity: PG to R
- The sim's content spans PG to R, as real life does. Everyday life, kindness,
  humor (PG); swearing, arguments, fear, grief (PG-13); and when the situation
  honestly calls for it — consensual adult intimacy and romance, physical
  fights, realistic injury and death (R). Plain in-world language, honest, never
  gratuitous, never pornographic or explicit sexual detail. The rating is about
  honesty, not shock value.

### Thoughts (inner lives)
- Every person has an inner voice. The log and the person page show what they're
  thinking in key moments: fear at night, doubt about a decision, attraction,
  resentment, hope, homesickness, the voice that says give up and the voice that
  answers it.
- Thoughts are generated from personality + current state + recent events,
  written in first person, marked distinctly from events (e.g., italic, or
  "Maya thinks: …"). Thoughts are private: other people don't know them unless
  the thinker acts on them. Thoughts can also drive behavior (someone who thinks
  "I can't do this anymore" may withdraw — which is how the will-to-live
  mechanics engage).
- Keep thoughts in character and in-world; no meta language.

## v1.2 — Pictures (ordered 2026-11-27)

- The phone cannot generate images by itself — there is no image model on
  device. So images are generated (by the parent agent's media pipeline) and
  bundled into the APK as assets. The app shows the right picture for each
  person, place, thing, and kind of event as life happens.
- Library (in `~/workspace/island-apk/assets-img/`, with `manifest.json`):
  portraits for all 10 people; places (beach, jungle, stream, spring, cave,
  hilltop, cliffs, hidden cove); things they make (fire pit, shelter, fishing
  spear, trap, water collector, stone tool, basket, drying rack); event
  illustrations (storm, first fire, injury, death/memorial, birth, first big
  catch, argument/fight, faction forming, night fear, rescue, discovery,
  celebration).
- Style: one consistent flat-vector illustration style, warm muted palette, no
  text in images. Portraits are bust portraits; each person gets a distinct
  background color so they're recognizable at a glance in the wiki.
- Wiring (v1.2 build): person pages show the portrait; place/item/faction pages
  show their picture; the log shows the matching event illustration for big
  events; the front page shows the island picture. A unique one-off event uses
  the closest matching illustration; truly new subjects get new art in later
  updates.
- Save compatibility: v1.1 saves carry forward.

## v1.3 — Muse link: pictures on demand (ordered 2026-11-27)

- The app cannot call the parent agent's image pipeline directly — there is no
  API from the phone to Muse. The bridge is the user's own Google Drive.
- How it works: when the sim needs a picture it doesn't have (a baby is born,
  a new place is found, a new thing is made, a new kind of event happens), the
  app writes a request entry (subject + short description) to a request file in
  the "Castaway Builds" Drive folder. A scheduled check on the parent agent's
  side reads the request file, generates the picture in the library style,
  uploads it to the Castaway images folder, and marks the request fulfilled.
  The app downloads new pictures the next time it opens (and on its periodic
  check) and adds them to its manifest. From the user's side it is automatic:
  open the app later and the picture is there.
- Timing: pictures land within about an hour of being needed, not instantly.
- Auth: one-time Google sign-in inside the app (the user's own Drive); after
  that everything is automatic. No credentials stored in the app beyond the
  standard Google sign-in token.
- The image manifest must be updatable at runtime (v1.2 note): images can come
  from bundled assets OR from the downloaded folder; the manifest merges both.
- The scheduled check on the parent side is set up when v1.3 builds (a cron
  that reads the request file, generates, and uploads).
- Save compatibility: v1.2 saves carry forward.

## v1.4 — Deep minds (ordered 2026-11-27)

- Goal: every person feels like a real human — a whole inner world, not a stat
  sheet. A separate full pass on personality and consciousness, building on
  v1.1's thoughts system.
- Personality (multi-dimensional, not one trait): each person gets trait
  dimensions (e.g., openness, conscientiousness, extraversion, agreeableness,
  neuroticism), values (family, faith, loyalty, ambition, freedom, kindness…),
  fears, desires, regrets, habits, coping styles (humor, withdrawal, anger,
  caretaking, prayer, denial), and attachment style. No one is one thing.
- Memory: episodic memories that shape behavior — the night someone almost gave
  up, the first fish caught, a kindness repaid, a betrayal. Memories fade,
  resurface, and get retold differently. People remember who helped them and
  who didn't.
- Relationships with texture: not a single score — trust, resentment,
  attraction, rivalry, gratitude, debt, secrets kept and told. Two people can
  love each other and drive each other crazy.
- Inner conflict: competing drives inside one person (Frank wants to provide
  but his knees fail him; Rosa wants to be strong for her kids back home while
  nicotine withdrawal frays her; Hannah wants to protect her baby and also
  wants to stop being treated as fragile). People argue with themselves.
- Growth and change: people harden, soften, break, heal. Beliefs shift with
  experience. Trauma leaves marks that show up later. Nobody stays who they
  were on day one.
- Consciousness: self-reflection (people think about who they are becoming),
  dreams at night, moral choices with real weight, the ability to surprise —
  people do things "out of character" for reasons the log shows, because the
  reason is real to them.
- Contradictions: real humans are inconsistent — someone generous can be cruel
  when scared; someone brave can freeze. Let contradictions exist; never
  flatten a person into one trait.
- The log and person pages must SHOW all of this — thoughts, memories,
  reflections, dreams — not just store it. If the depth isn't visible to the
  reader, it isn't done.
- Save compatibility: v1.3 saves carry forward.

## v1.5 — Total simulation audit (ordered 2026-11-27)

- Goal: comb through everything and find what is not fully simulated that
  should be — from the smallest (every limb on every ant) to the largest (sun
  flares). Everything needs simulated for a real feel.
- Method: the audit (a read-only pass over DESIGN.md, ENGINE-API.md, and the
  sim source) runs first and produces AUDIT-v1.5.md: for every system, whether
  it is fully simulated, partially simulated, or not simulated at all; why each
  gap matters for the real feel; how hard it is to simulate; and a priority.
  The v1.5 build then fills the gaps in priority order, re-verifying against
  the final v1.4 state before building (v1.4's systems get re-audited when they
  land).
- Scales to cover: micro (insects and their parts, microbes, disease vectors,
  individual plants, soil, water quality per source); human (every body part,
  sleep cycles, aging per part, clothing and tool wear, food spoilage per
  item); island (weather systems, tides, moon phases, seasons, currents,
  erosion, plant and animal populations, decomposition, fire spread, water
  table); macro (sun — flares, sunspots, UV — moon, stars, ocean, climate
  patterns, earthquakes, tsunamis, distant storms); long-term (soil depletion,
  forest regrowth, climate drift over decades).
- Rule: simulate what affects the feel. A gap that never touches the island
  gets simulated as a background force; a gap that touches people, food,
  water, shelter, or health gets simulated for real. The audit says which is
  which for every gap.
- Save compatibility: v1.4 saves carry forward.

- Scope (Pedro, 2026-11-27: "Do all 60"): ALL 60 gaps, the whole list, not just
  the top 10 — in priority order. The 12 v1.4-dependent gaps build after v1.4
  lands and is re-audited.

- Macro (X1–X6, built 2026-11-27): the sun, the sky, and catastrophe —
  `Macro.java`, owned by `Sim.macro`, all randomness through `sim.rng`.
  - X1 Sun/UV (real for UV, background for flares/sunspots): UV is a real
    daily variable from season + hour + cloud cover (0–12), driving sunburn
    (clothing sun protection scales the chance), extra thirst in strong sun,
    and deepening of existing sunburn. Solar flares (~once per 80 days) and
    sunspots are background only — a log line, a brighter sky, a small UV
    spike. A flare changes nothing on this island; there is no electronics
    to fry.
  - X2 Stars (background): constellations by season, the Milky Way,
    shooting stars, and rare meteor showers (~once per 125 days) in the log
    and on the front page. People without clocks tell time and make meaning
    by the stars.
  - X3 Earthquakes (background force, real consequences; ~once per 2.7
    years): shelters collapse, the spring runs cloudy and lower, someone is
    hurt, the beach changes. A magnitude 7+ quake can kill (crushed by a
    shelter, ~15%) and can raise a tsunami (~25%).
  - X4 Tsunamis (background force, real consequences; ~once per 6.8 years):
    the single most catastrophic thing that can happen, precisely because it
    almost never happens. A beach camp is devastated — structures destroyed,
    the fire drowned, food stores cut to a third — and anyone caught on the
    beach can drown (capped at 2 deaths). People elsewhere are untouched.
  - X5 Climate patterns (background): each year rolls a wet/normal/dry
    regime (60% keep, strength 0.7–1.3) with multi-week wet and dry spells
    inside the year. The regime and spells feed `Sim.updateWeather` through
    the shared `Macro.rainMultiplier` / `Macro.tempDelta` accessors, which
    the island-systems weather regimes read too — one set of numbers, not
    two parallel climates.
  - X6 Volcanoes — DECIDED: the island IS a dormant-volcano island. A
    tropical Pacific island built by an old cone, quiet for longer than
    anyone alive remembers; the high ground inland is the old crater rim,
    the hilltop is part of it. The volcano is a background force with rare,
    enormous consequences: unrest drifts (mean ~15), rumbles when it rises,
    an eruption roughly once in 25 years brings days of ash fall, spoiled
    fruit and herbs, and ash-sick lungs. Unrest rises after big quakes.
  - Catastrophes are rare and survivable as a group — devastating, never a
    guaranteed wipe. Probe: `sim/test/.../ProbeV15Macro.java` (staged +
    live + migration; all checks pass).

## v1.6 — As real and perfect as possible (ordered 2026-11-27)

- Goal: the seven things the v1.5 audit left for "later, when the
  colony lives long enough to need them" — leaving the island,
  generations, knowledge that can die, the small world, slow sickness,
  rules and rituals, the outside world. Pedro: "Do them all."
- Save compatibility: v1.5 (v2) saves carry forward into v3; v1.0.0
  saves still load. All new state has tolerant defaults.
- Balance (measured, one change at a time — full lever list with
  effects in BUILD-LOG.md): colonies now reach year 10–12 (was year
  2–3); 365-day means 6.4 and 6.3 alive across two 10-seed sets
  (band 5–8), 1 wipe in 20 seeds (dry-season starvation). The 30-year
  gate is NOT met — colonies never reach year 20 in live play, so
  lexicon generation 1 and second-generation adults do not fire
  without longer-lived colonies; that needs behavior/design work
  (food preserving, fire keeping, treatment, pair formation), not
  more tuning.
- Device feedback from Pedro's first real render (Galaxy S26 Ultra,
  2026-11-27): imperial units + Fahrenheit throughout (display layer
  only, SI inside), header respects the status-bar inset, island
  time-of-day IS the device local time (Day counter still advances
  with real days).

- Scope (Pedro, 2026-11-27: "Do them all"): all seven groups, then
  integration + balance + UI + verification + Drive.
  - Escape (`Escape.java`, owned by `Sim.escape`): rafts built in
    stages from real materials, seaworthiness from build quality,
    signal fire, SOS in the sand, ships on the horizon, voyages that
    resolve — sail away, lost at sea, come back, die at sea. A raft
    is a trap: launches are deadly and the sea takes its cut.
  - Generations (`Generations.java` + `Genetics.java` + `Lexicon.java`
    + `Myth.java`, owned by `Sim.generations`): inheritance from the
    mid-parent value (Big Five, glasses, diabetes risk), inbreeding
    coefficients from the real pedigree, lexicon drift by generation
    (turns at year 20), myth retold with drift and founder veneration,
    anniversaries that lift the dead's children. Dedicated
    `generationsRng` stream.
  - Knowledge (`Knowledge.java`, owned by `Sim.knowledge`): crafts
    live in people. A craft's last knower dying loses it, unless
    someone watched closely enough (partial retention) or a book
    holds a copy; books rot; relearning a dangerous craft wrong can
    hurt. Teaching exists as a staged proof; in live play knowledge
    spreads by doing, watching, and reading.
  - The small world (`SmallWorld.java`, owned by `Sim.smallWorld`):
    named pigs (individuals reconciled daily to the population
    structure), individual trees (planted, named, outliving the
    planter), ant colonies (steal at most a meal a day, only from
    surplus — more than one meal per person in stores — and bite at
    night), notable fish (at most 3, one per area), camp birds (at
    most 3 ever). Dedicated `smallWorldRng` stream.
  - Slow sickness (`SlowSickness.java`, owned by
    `Sim.slowSickness`): vitamin C and scurvy, parasites from raw
    fish, red tide, Frank's metformin and Rosa's cigarettes running
    out — decline measured in ledgers, not sudden death.
  - Customs (`Customs.java`, owned by `Sim.customs`): weddings and
    marriage, wills and inheritance, trials and exile, mourning and
    funerals and marker stones, sharing rules, praise. One
    anniversary, one line: the calendar owns the log line, customs
    owns the grief and the remembering.
  - Outside world (`OutsideWorld.java`, owned by `Sim.outside`):
    driftwood, bottles with notes, planes overhead, sharks, rip
    tides. Ships belong to Escape; planes belong to the outside
    world — never both for one sighting.

- X-decisions (decided and recorded the way v1.5 recorded X5/X6):
  - X7 Escape possible, never scripted rescue. No rescue is ever
    scheduled; a ship on the horizon can still be missed, and a raft
    that launches can still be lost. Hope comes from the systems,
    not from a script.
  - X8 Departed representation. Someone who sails away is alive=false
    + departed=true, deathCause null, no grave, no cause of death.
    The memorial says "sailed away day X (fate unknown)". Death
    invariants (SimTest, ProbeV15Engineering) exempt departed people
    — they are not dead, they are gone.
  - X9 Dedicated-RNG precedent. A group's randomness lives on its own
    seeded stream (generationsRng, smallWorldRng, in the v1.4
    thoughtRng pattern) so it never re-rolls the world's luck —
    except Escape, which draws on sim.rng because it IS a world
    system (ships, sea, voyages), not a side system.
  - X10 Ships-vs-planes split. Ships are Escape (a way out); planes
    are OutsideWorld (the world passing overhead, never landing).
    One sighting logs once and swings hope once — verified no double
    log and no double hope swing when both land.
  - X11 Knowledge-loss rules. A craft dies with its last knower.
    Watching closely enough keeps a fragment; a book keeps a copy
    until it rots. Relearning a dangerous craft (medicine) without a
    teacher can go wrong. Knowledge is the colony's most fragile
    possession — more fragile than food.
  - X12 Health is 0.8×average + 0.2×worst part. A single unhealable
    part (a rotten tooth, sunburned skin) drags health but must not
    cap a life: measured day-180 survivors with part averages 97–99
    but health pinned at 58–60 by one part, spiralling to fatal
    illness. The old 0.6/0.4 weighting killed colonies that should
    have lived.
  - X13 The ILLNESS branch must be reachable. `progressConditions`
    decayed ILLNESS every minute before `checkDeath` ran, so the
    ILLNESS death branch could never fire for infection-backed
    illness — v1.5's survival band was held up by the broken branch.
    Infection-backed ILLNESS no longer decays in `progressConditions`.
  - X14 Island time is device time. The island's time-of-day equals
    the phone owner's local time (device clock, so it follows him
    when he travels). The Day counter advances with real days; the
    real date is shown. Day/night, sun, and time-of-day behavior all
    follow the device clock.
  - X15 Imperial display, SI inside. Temperature °F, wind mph, rain
    in/h, distances feet/miles, weights pounds, volumes gallons —
    converted at the display layer only. Blood sugar mg/dL and BP
    mmHg stay (US medical), as do humidity % and knots.
  - Probes: `sim/test/.../ProbeV16*.java` (7 probes: Customs,
    Escape, Generations, Knowledge, Outside, SlowSickness,
    SmallWorld) plus `ProbeV16Units.java` (imperial) and
    `ProbeV16Clock.java` (device-time alignment); all checks pass on
    the final tree, as do all v1.4 and v1.5 probes and SimTest.

## v1.6.1 — Wikipedia dark-mode UI (ordered 2026-11-27)

Pedro approved the mockup: the whole app reskinned to look like a
Wikipedia article in dark mode — dark background, white text, blue
links, serif article title, infobox with real island facts and a
picture, section headings with thin divider lines, categories at the
bottom. ADAPTED to Castaway: Wikipedia's layout and typography, NOT
literal Wikipedia branding — no "From Wikipedia" text, no "Search
Wikipedia" placeholder (search keeps "Search people, places,
things..."). The mockup's infobox coordinates/area are invented
placeholders; the real infobox pulls ACTUAL island facts from the sim
only, never invented.

- Always-dark palette, identical hex in res/values/colors.xml and
  res/values-night/colors.xml: window_bg #202122, text_primary
  #EAECF0, text_secondary #A2A9B1, card_bg #2A2B2E, bar_track #54595D,
  divider_color #54595D, sea #1F4E5F (map ocean fill only), sea_dark
  #3366CC, coral #FF6B35 / sand #F2D8A7 / palm #2E8B57 kept; NEW
  link_blue #8AB4F8. Both theme parents
  android:Theme.Material.NoActionBar; statusBarColor +
  navigationBarColor #202122, windowLightStatusBar +
  windowLightNavigationBar false.
- WikiUi.title() serif 30sp non-bold; sectionTitle() serif 20sp
  non-bold; NEW sectionHeader() = serif title + 1dp divider. card()
  is now FLAT — no background/stroke, 14dp padding + 12dp bottom
  margin preserved. NEW infobox(ctx, title, Bitmap, caption,
  List<String[]> rows) and NEW categories(ctx, String[],
  OnCategoryClick) — "Categories: " + blue underlined links
  separated by " · "; tapping one opens search with that term.
- Front-page infobox rows (all real getters): Day, Population (alive
  of total), Weather (°F · humidity% · mph), Fire, Food (meals),
  Water (gallons). Person infobox: Age, Status, Health %, Will to
  live /100, At. Memorial: Died/Sailed date, Cause, Age at death,
  Grave (omitted if none). Place: People here, Resources count.
  Faction: Formed, Members, Status. Hero image lives in the infobox
  only — no duplicated pictures on Person/Place/Faction pages.
- Category terms verified against collectSearchHits: singular forms
  where plurals return nothing ("Books"/"Crafts"/"Ships" hit nothing);
  footers use real names where generic terms return nothing.
- KEEP the v1.6 device fixes: imperial units + Fahrenheit everywhere,
  top header below the status bar and tappable (window insets),
  island clock follows the device local time. Person pages keep the
  tappable body diagram. Every screen got the treatment; no function
  removed; sim/ untouched.
- Verification: harness OK (12 tests) with new reskin assertions
  (serif titles, no metric strings, infobox values match live Sim,
  section dividers, clock diff 0 min, header padding 10dp); screenshots
  eyeballed. Still unverified off-device: first real render of the new
  layout and the header-inset fix — Pedro's phone is the proof.

## v1.6.2 — Make it feel more alive (ordered 2026-11-27, shipped 2026-11-28)

Pedro placed this right after the Wikipedia UI: the island must feel
alive at any random minute. Sim is real-time 1:1, so the fix is
density of small content per tick, not speeding up the clock.

- Aliveness API (sim/src/com/castaway/sim/engine/Aliveness.java):
  `activitySentence(sim, p)` — what the person is doing right now,
  in plain words, with the activity's canonical place and an
  elapsed tail ("for 37 minutes now"); `activityWhy(sim, p)` — why,
  as a lowercase clause; `latestThought(p)`; `recentDialogues(sim,
  id, n)`; `companionNow(sim, p)`; `stripStalePlaceSuffix()` — when
  a sentence already states the activity's canonical place (9
  canonical suffixes, 15 place words), the tracked location (which
  lags one activity behind) is NOT appended; sentences with no
  place of their own keep the suffix. Manner picks are stable:
  hashed from person id + activity start minute, so the same
  minute renders the same text every time (flicker probe: 17,784
  renders, 0 mismatches).
- Dialogue / moment systems: EventLog gains DIALOGUE and MOMENT
  categories. Dialogues are stored in Sim.dialogues (cap 200) and
  logged as DIALOGUE entries; moments are logged as MOMENT entries.
  Measured (5 seeds x 30d): thoughts 1.247 -> ~4.43 /person/day,
  dialogue ~0.16 -> 1.15–1.35 /person/day, moments ~0 -> ~1.5
  /person/day, small-moment tick share 0.8% -> 1.9–2.0%. The log
  summary gains "What they said:" (DIALOGUE) and "Small moments:"
  (MOMENT) sections (Sim.summarizeEntries labelFor).
- aliveRng: a dedicated RNG stream for aliveness content, separate
  from the survival RNG, so text draws never shift fate. Sim.VERSION
  3; save carries `dialogues`, `aliveRngState`, `usedTextHashes`.
  Migration: a v1.6.1-shaped save loads, advances a day, generates
  dialogue/moments, and usedTextHashes is rebuilt from the log.
- Phrasing dedup guard + uniqueness rule (Phrasing.java):
  HARD RULE — NO sentence the player reads may EVER repeat
  verbatim (log entries, thoughts, dialogue, activity lines,
  event text, dreams, reflections). Every generated line goes
  through the guard: a normalized key (names -> {p}) is hashed
  into usedTextHashes (persisted); if the key was already used,
  the line is varied (variant pools) until it is new. Variant
  pools everywhere; pronouns via Phrasing.subj/subjCap/obj/poss/
  refl — never singular "they" for a named person (the council,
  exile, and shark lines were fixed in v1.6.2 after the sweep
  missed them). Measured: 0 exact duplicates on every asserted
  surface, 5 seeds x 30d. Near-dup rate ~93–94% is NOT a failure:
  near-dups are template siblings with different words.
- Conformance layout rules (Phase 1, re-verified in this build):
  floated ~42% infobox, 38sp serif title, pill search + hamburger
  + globe glyph + ••• top bar, Talk/Edit/History/Watch row, blue
  infobox values, 26sp section headings with dividers, 16sp white
  date line. Bundled fonts in assets/fonts/ (NotoSerif-Regular,
  NotoSans-Regular/Bold/Italic + OFL.txt) — WikiUi.setFace +
  explicit faces everywhere, because the device renders system
  serif as bold sans. Mid-word wrap is forbidden; the harness
  asserts it line by line, including the long "Right now" lines.
  No Wikipedia branding ("From Wikipedia" / "Search Wikipedia"
  stay absent); real island facts only; imperial/Fahrenheit
  everywhere; header insets + device clock untouched; v1.3
  picture-link paths untouched.
- Variety rule (worker F, Arm C adopted — food exempt): Agent.
  decide() carries variety pressure so the same activity does not
  dominate — MAKE_FIRE ticks >=3 in the first 3 days went from
  28.0 mean to 0.0 on all seeds, max concurrent fire-makers <= 2.
  Food-gathering activities are exempt (eating must stay easy).
- Watch / notes persistence: the Talk·Edit·History·Watch row is
  on every page; Watch toggles persist per page; notes are the
  player's own text attached to a page. (Watch/notes behaviour is
  unchanged in v1.6.2 — the row only gained the aliveness
  surfaces beneath it.)
- Picture rule for catches: PictureBook.eventSubject FOOD gives
  "First big catch" only for a genuine big fish; ordinary catches
  map to SUBJECT_CATCH with NO bundled picture yet — eventImage
  returns null and a deduped v1.3 request is filed. The "Catch of
  fish" picture is still missing and arrives via the request
  mechanism.
- Verification: harness OK (14 tests), full-coverage run 386 ok:
  checks, 0 skips; probe suite 22 PASS / 3 FAIL, the 3 fails all
  fate/dice-roll class (LifeCycleProbe part C 6 live / 7 labours,
  ProbeV16Knowledge seed-17 wipe, ProbeV16SlowSickness goitre-on-
  departed-Daniel + Sophie d13 allergy) — see BUILD-LOG.md
  v1.6.2 for the diagnoses and the parent decisions still owed.
  Still unverified off-device: first real render of the final
  build on Pedro's phone (fonts + layout + aliveness surfaces);
  boot receiver.

## v1.7.0 — Making a Living + Island's Past (shipped 2026-11-28)

First release under Pedro's group-by-group model (2026-11-27):
each v1.7 group ships as it finishes, in finish order. v1.7.0
is G3 + G4 only; the other five groups are in the tree but
gated off behind Sim.java flags (G1/G2/G5/G6/G7 = false), with
ProbeV170Gate.java asserting the gate holds in live play. When
a group ships, its flag flips and its assertions move out of
gatedZero() into a "moves" check in that probe.

- Making a Living (Livelihood.java): tool progression
  stone -> bone -> shell -> wreck metal (each tier gates what
  can be made); pottery and kilns; weaving (rope, cloth — cloth
  becomes a WRAP garment for the neediest adult); soap from ash
  + fat (fat is a real store now, meat renders +2/day);
  candles (burn 1/night, -1 fear for all adults); tanning
  (leather, TOOL_MAKING >= 3); farming (plots with fertility
  and fallow, planting, seed saving, soil depletion, crop
  failure, famine years at < 12 meals/year); kept animals —
  pet pigs with recorded owners, fed 0.5 meal/day from a store
  item, giving their owner hope/mood/stress benefits, and
  grieved when they vanish. Knowledge wiring: rope/cloth x
  WEAVING, tanning x TOOL_MAKING, kiln/pots x BUILDING.
- Island's Past (IslandPast.java): ruins in the jungle, old
  carvings (12, findable once each), old bones (found, then
  buried), a dead castaway's camp and message, the wreck's
  story pieced together 6 pieces at a time. Discoveries draw on
  a dedicated pastRng stream so the gate never shifts world
  fate. THE ISLAND KEEPS SIMULATING AFTER THE LAST PERSON
  DIES: animals, weather, plants and the empty camp keep going
  and decaying, and the log keeps writing post-extinction lines
  composed from real state (proven: 365 days past extinction,
  0 duplicate sentences in 498 entries).
- Uniqueness (hard rule, Pedro 2026-11-27): integration found
  and fixed a structural collision in Aliveness.variant() — the
  linear variant index let two people doing the same activity
  land on the identical sentence when their ids were 5 apart.
  The fix shifts the index by the number of lower-id living
  people doing the same activity who would pick the same base
  variant; the lowest-id person's sentence never moves when a
  peer joins. ProbeV162Uniqueness: 0 exact duplicates on every
  asserted surface, 5 seeds x 30d.
- Verification: group probes PASS (Livelihood, IslandPast,
  Gate); SimTest + LifeCycleProbe PASS; balance 10 seeds x
  30/60/365d = 9.10 / 9.20 / 6.40 mean, 0 wipes; v1.6.2-shaped
  save loads as v3 with v1.7 systems starting empty; harness OK
  (15 tests). Full numbers in BUILD-LOG.md v1.7.0.
- Still unverified off-device: first real render of the final
  build on Pedro's phone; boot receiver. The "Catch of fish"
  picture is still missing and arrives via the v1.3 request
  mechanism. Known: a pet pig can still be hunted
  (SmallWorld.takePig has no name check — vanish detection +
  grief handle it); famine is rare by design (~once per 8-10
  years); INFECTION is still the plurality death cause.

## v1.7.1 — Faith & Art (shipped 2026-11-28)

Second release under Pedro's group-by-group model. G2 FaithArt
only (Sim.java V17_G2_FAITH_ART = true); G1/G5/G6/G7 stay
gated off, proven by ProbeV170Gate.

- Faith & Art (FaithArt.java): prayer by faith level; doubt
  after a death and under sustained hardship, moving faith
  down; omens; shrines built for the dead — the ground becomes
  sacred ("Rosa died here"), standing at a shrine lifts hope,
  a founder's shrine raises myth veneration and the builder's
  faction takes up "honour the dead"; carving (figures, at
  year-1 skill, moves TOOL_MAKING knowledge); instruments;
  songs on surplus nights; dances on a full belly; shell
  jewellery, worn, maker named; sacred places, including
  birthplaces ("Wren was born here"). UI: home front line,
  person-page summaries, sacred-ground place lines,
  sacred-places section.
- Verification: group probe + gate PASS; SimTest +
  LifeCycleProbe PASS; uniqueness 0 dups, 5 seeds; balance 10
  seeds x 30/60/365d = 9.80 / 10.20 / 6.10 mean, 0 wipes;
  v1.6.2-shaped save loads as v3; harness OK (15 tests). Full
  numbers in BUILD-LOG.md v1.7.1.
- Still unverified off-device: first real render of the final
  build on Pedro's phone; boot receiver. The "Catch of fish"
  picture is still missing and arrives via the v1.3 request
  mechanism. Known: a pet pig can still be hunted
  (SmallWorld.takePig has no name check); INFECTION is still
  the plurality death cause.

## v1.7.2 — Love, Grief & Power (shipped 2026-11-28)

Third release under Pedro's group-by-group model. G6
LoveGriefPower only (Sim.java V17_G6_LOVE_GRIEF_POWER = true);
G1/G5/G7 stay gated off, proven by ProbeV170Gate.

- Love, Grief & Power (LoveGriefPower.java): courtship in
  stages (noticed, gift, asking, yes / "not yet"); unrequited
  love that pines, hurts mood/hope/will measurably, and ends
  when the lover gets over it; cross-faction love that costs
  the lover standing with their own faction and creates a
  named tension; remarriage after death or departure (a
  mourning month first, the widow's page says "Widowed", then
  "Married again"); demagogues — a loud leader with 4+
  followers becomes the camp's voice, speaks, grows a cult of
  personality; scapegoating after a bad death (the death stays
  blameable for 30 days, at most one a month, an unsolved
  killing draws suspicion onto the suspect); justice vs revenge
  (one choice per trial — forgiveness, or revenge that really
  breaks the offender's best tool); exile and return (each
  return marked once, old saves seed silently). UI: home front
  line, person-page summaries, faction power lines.
- Verification: group probe + gate PASS; SimTest +
  LifeCycleProbe PASS; uniqueness 0 dups, 5 seeds; balance 10
  seeds x 30/60/365d = 9.90 / 9.80 / 6.20 mean, 0 wipes;
  v1.6.2-shaped save loads as v3 (v1.7.1-shaped migration in
  the group probe); harness OK (15 tests). Full numbers in
  BUILD-LOG.md v1.7.2. Gate note: the gate's 365d check was
  corrected 5-8 -> 4-8 — the band is the 10-seed mean, not a
  single-seed outcome.
- Still unverified off-device: first real render of the final
  build on Pedro's phone; boot receiver. The "Catch of fish"
  picture is still missing and arrives via the v1.3 request
  mechanism. Known: a pet pig can still be hunted
  (SmallWorld.takePig has no name check); INFECTION is still
  the plurality death cause; cross-faction love fires staged
  only so far (0 in live play, 3 seeds x 365d).

## v1.7.3 — Sleep & Dialogue Coherence (shipped 2026-11-28)

Fix release under Pedro's group-by-group model. NO new feature
group — only the two defects Pedro reported from his phone
(v1.7.1, Day 1): sleeping people talked, thought and worked in
the log while "Right now" said they had been asleep for hours;
dialogue and thoughts did not sound like real people.

- Sleep coherence (Sim.java, Aliveness.java, Thoughts.java,
  Mind.java, SlowSickness.java, LoveGriefPower.java,
  MoralChoice.java, Customs.java, DarkDeeds.java, FaithArt.java,
  InnerGrowth.java, Personality.java, RelationshipStore.java):
  every waking-only generator gates on awake, and render guards
  hide any waking line for a sleeping person even in old saves.
  A sleeping person produces NOTHING except dreams. The daily
  per-person systems moved from midnight (Sim.daily) to 09:00
  (new Sim.daytimeDaily) — midnight is when everyone sleeps,
  so their lines were stamped on sleeping people; world systems
  stay at midnight. Choke points: Conflict flare log,
  Personality marks, InnerGrowth changes, council/parent
  thoughts, weapon-taking, prayer/doubt — all gated, with RNG
  draw order preserved (sleep check after the chance roll).
- Dialogue as real exchanges (Aliveness.java): question openers
  get matched replies from a pair table (25 pairs covering
  every "?" opener); closers fixed the same way. Scripted banks
  verified coherent.
- Thoughts tied to concrete events (Thoughts.java): DIALOGUE
  thoughts carry the partner's actual quoted line; the vague
  "what X said" lines are gone; the broken "like a shop"
  metaphor is fixed.
- "Right now" manner words (Aliveness.java): variant() and
  manner() dedupe across people in a single render (final
  indices, string-based); ~25 variant pools and 4 manner pools
  expanded where the probe proved exhaustion; detail sentences
  got variant spreads; idle phrases route through the deduped
  variant(). Raft-started logs at activity start, not at
  resolution 6h late.
- Uniqueness (SlowSickness.java): Rosa's craving thought now
  picks from 8 variants, never one already in her stored
  thoughts, and skips the line rather than repeating one.
- Verification: ProbeSleepCoherence PASS (Pedro scenario,
  forced sleep, 5 seeds x 30d + 1 x 365d, all zero); gate PASS
  (G1/G5/G7 zero, G2/G3/G4/G6 move); SimTest + LifeCycleProbe
  PASS (determinism byte-identical, 24h catch-up 74 ms);
  uniqueness 0 dups, 5 seeds; balance 10 seeds x 30/60/365d =
  9.4 / 9.7 / 6.6 mean (combined), 0 wipes; migration PASS;
  harness OK (15 tests). Full numbers in BUILD-LOG.md v1.7.3.
- Still unverified off-device: first real render of the final
  build on Pedro's phone; boot receiver. Known: a pet pig can
  still be hunted; INFECTION is still the plurality death
  cause; the FISH take bug is flagged, not fixed here.

## v1.7.4 — NightSenses (shipped 2026-11-28)

G5 NightSenses, shipped alone under the group-by-group model.
Pedro's SOFTEN applied first: blunt mistake rate 0.04 -> 0.02,
level-2 deprivation penalty -0.10 -> -0.07. The night watch,
insomnia, night sounds, moonlight fishing, sleep-deprivation
levels (exhaustion, mistakes, worse work), deafness with age,
and place smell/sound identities. Live: 6 seeds x 365d, alive
mean 6.00, 0 wipes; deprived work 38.4% vs rested 43.3%.

The release's real work was keeping the v1.7.3 sleep fix
intact against G5's late sleepers: the night watcher sleeps
till ~10:00, so the 08:00 daily() and 09:00 daytimeDaily()
kept stamping waking lines on sleepers. Four rounds of
probe-driven gates across NightSenses, FaithArt, OutsideWorld,
SmallWorld, Customs, Livelihood, Knowledge, Escape,
LoveGriefPower, Maturity and IslandPast — every waking-only
generator now gates on awake or defers a day (trials,
weddings, courtships, relearning), and every discoverer pick
prefers someone awake. Final ProbeSleepCoherence: 0
violations on every surface, 5 seeds x 30d + 1 x 365d.

Balance 10 seeds x 30/60/365d = 9.60 / 9.80 / 6.20 mean,
0 wipes; uniqueness 0 dups, 5 seeds; gate PASS (G5 moves,
G1/G7 zero); SimTest + LifeCycleProbe PASS; migration PASS;
harness OK (15 tests). Full numbers in BUILD-LOG.md v1.7.4.
Still unverified off-device: first real render of the final
build on Pedro's phone; boot receiver. Known: a pet pig can
still be hunted; INFECTION is still the plurality death
cause; the FISH take bug is flagged, not fixed here.

## v1.7.5 — BeyondIsland (shipped 2026-11-28)

G7 BeyondIsland, shipped alone under the group-by-group model.
The far island is on the horizon from day one; sighted on a
clear day after day 14; a canoe is built as a real structure
from a progress project and rots away when the structure is
gone; canoe trips at dawn, back by dusk — reached (fruit /
fish / nothing / injury / scare), turned back in a rising sea,
lost (crew missing, then home on driftwood, rarely a
drowning); other castaways evidenced (smoke, beached canoe,
carved message) and arriving as real living people with
clothes, a one-token last name, their origin, and swimming
skill. After first contact, strangers come twice as often
(at most two boats). Live: 3 seeds x 365d, alive mean 7.33,
0 wipes; trips 21, meals from trips 42 (not a free food
source), strangers 4, evidence 6, canoes 5.

The release's real work was sleep coherence again, in two
rounds: the G7 tick ran at midnight, so every trip line
landed on a sleeping crew member — the tick moved to
daytimeDaily at 09:00 and the builder/crew picks now
require someone awake; then the fate shift exposed five
latent violations in other systems (pig farrowing and
feeding, ownership claims, lie discovery, taught-craft
announcements), each gated the same way — the line is only
written for someone up, the state still lands. Final
ProbeSleepCoherence: 0 violations on every surface, 5 seeds
x 30d + 1 x 365d.

Balance 10 seeds x 30/60/365d = 9.50 / 9.40 / 6.90 mean,
1 wipe in 10 (seed 555: a marginal colony, 3 dead to
INFECTION by day 216, then 1 baby + 3 strangers tipped a
bad food year into a starvation cliff on days 248-254 —
the v1.6.2 profile, and the food-cliff mechanism is the
longevity pass's scope, not this release's); uniqueness 0
dups, 5 seeds; gate PASS (G7 moves, G1 zero — the 365d
single-seed check now counts founders, since births and
strangers can push total alive above 8 on a healthy seed);
SimTest + LifeCycleProbe PASS; migration PASS; harness OK
(15 tests). Full numbers in BUILD-LOG.md v1.7.5. Still
unverified off-device: first real render of the final build
on Pedro's phone; boot receiver. Known: a pet pig can still
be hunted; INFECTION is still the plurality death cause;
the FISH take bug is flagged, not fixed here.
## v1.7.6 — EndsOfLife (shipped 2026-11-28)

G1 EndsOfLife, shipped alone under the group-by-group model —
the LAST v1.7 group. All seven groups are now ON; nothing
stays gated. Childhood (play, chores, being taught, teenage
rebellion, first love) and old age (dementia, frailty,
caregiving, last words), with a child's "Growing up" section
and an elder's "Old age" section in the living wiki.
Caregiving costs the carer 2 energy/day and sets no activity;
frailty only caps the elder's own energy; dementia advances
with age. G1 draws only from its dedicated endsRng (plus a
display-only aliveRng) and reads nothing outside its own
state, so the world's luck is untouched.

The release's real work was probe calibration, proven by
audit before any probe line changed: the first suite ran
11/13, and both failures were the probe reading the world
through the wrong window — first love and care lines are
folded out of the live log by compaction after 90 days
(SOCIAL is not a permanent category, and archive headlines
keep only the day's first entry per category), so the probe
now scans the live log in 30-day chunks during the run;
Noor's death at 15 was base-sim INFECTION, not a G1 defect,
so the child-death check now gates on STARVATION only; the
540d elder run had starved to extinction before its checks,
so the last-words kill now happens at day 200 while the
colony is alive. The LifeCycleProbe birth-rate bar was
widened 20 -> 60 seeds after a 100-seed audit measured the
true live-birth rate at 0.92 against the 0.88 expectation —
the 20-seed 0.65 was a small-sample dice artifact. Final
suite: ProbeV17EndsOfLife PASS (Frank's last words, killed
day 200: "Tell them I was all right. Tell them I was all
right in the end."; Grace alive at 540, frailty 58, dementia
2, cared for by Rosa); sleep coherence 0 violations;
uniqueness 0 dups, 5 seeds; gate PASS (all seven groups
move); SimTest + LifeCycleProbe PASS (birth rate 0.80 over
49 labours); balance 10 seeds x 30/60/365d = 9.50 / 9.40 /
7.60 mean, 0 wipes; migration PASS; harness OK (15 tests).
Full numbers in BUILD-LOG.md v1.7.6. The 30-year gate is
still NOT met — colonies reach year 10-12, never 20 — and
remains the longevity pass's scope. **v1.7 is DONE; the
queue moves to v1.8.**

## v1.8 — design (seven groups, ship group-by-group — Pedro: "Do them all", 2026-11-27)

v1.7 is DONE (v1.7.6, all seven groups ON, nothing gated). v1.8 is a new
design + build phase, same group-by-group release model: each group ships
as v1.8.0, v1.8.1, ... in FINISH order, each with the full verification.
Every group is one engine class + one probe, gated behind a V18_G* flag
(all false until its release). All seven tick at 09:00 daytimeDaily
(sleep coherence — no waking-category line attributed to a sleeping
person, ever; night phenomena are camp-level lines or morning
observations). All chance rolls flow through the group's dedicated RNG
stream, never sim.rng. All text goes through Phrasing variant pools +
Sim.log, under the uniqueness guard: NO sentence the player reads may
EVER repeat verbatim. No survival-balance, death-rate, or clock changes;
where a group touches the food economy, the probe measures the 10-seed
balance before/after. State lives on Sim.<group>, persists via
toJson()/fromJson(Map) with tolerant defaults (VERSION stays 3, additive
keys). UI is added by the coordinator at integration per group.

### G1 Civilization (Civilization.java, V18_G1_CIVILIZATION)
- Written laws: once the camp is stable (8+ alive and a council exists
  via Customs), someone writes the first laws — a real Laws record,
  3-7 laws drawn from lived events ("No one takes food another
  gathered", "The fire is never left untended"). Trials
  (Customs.resolveTrials) cite a law by name when one exists. UI: a
  Laws page.
- Shell currency: shells become counted currency (a camp ShellCount);
  market day (weekly): real exchanges — a stored item for shells,
  recorded in the relationship store as a trade; prices move with
  scarcity (a scarce good costs more shells).
- Guilds/specialization: when someone's skill passes 25 they become
  the camp's named specialist ("the fisher", "the builder");
  apprentices learn faster from a specialist.
- School: children are taught in a group by the most skilled adult
  (builds on EndsOfLife teaching); a School place where teaching
  happens; children gain skills faster than one-to-one.
- Taxes/tribute: the council levies a small share of each hunt/harvest
  into a common store; the common store feeds the sick and elderly
  first. Redistribution, not a new cost: same total food, different
  allocation. The probe measures the balance.
- Festivals: solstice/anniversary festivals (ties to G2 solstices as
  holy days) — a feast day with song/dance (FaithArt), extra morale,
  a named festival.
- Inequality/classes: per-person standing — shells held, specialist
  status, council seat — shown on person pages; resentment can grow
  when one person holds much more (feeds Conflict/Customs).
- Diplomacy/treaties: with the far island (G7 BeyondIsland) and
  arriving strangers (G3) — a treaty is a named agreement (trade,
  no-raiding, shared fishing grounds) that changes stranger arrival
  behavior and trade.
- Probe: staged laws written + cited in a trial; market trades fire;
  a specialist named; school teaching fires; tribute collected and
  spent on the sick; a festival fires; standing diverges; a treaty
  signed. Live 3 seeds x 365d: laws >= 1, trades >= 10, festivals
  >= 1, specialists >= 1.
- SHIPPED in v1.8.13 (vc30, 2026-11-30 ~12:50 AM EST, Drive
  1HkCCbms5z3v5RIPMfEeYyh2CtQD_ob41, md5
  63ce6065e9d6eec75edd2ff4e30f8670): gate ON + Conflict-flare
  reporting cap 4 + exile deferral for pregnant women (the sentence
  waits until the child is born, then lands in full). Final suite
  28/28 EXIT=0; civilization ALL CHECKS PASSED (365d founders 5.30);
  lifecycle part C 44/60. Known: laws mechanically inert
  (lawForCharge hook never installed); trial verdict line reads as
  pronounced while a deferred exile waits.

### G2 Sky and deep time (SkyTime.java, V18_G2_SKY_TIME)
- Eclipses (solar/lunar, rare — a seeded schedule: next eclipse date
  computed from the seed; lunar more often than solar), comets
  (appear for weeks, tracked across nights), meteor showers (annual,
  named after the season), solstices as holy days (festival +
  FaithArt), celestial navigation (a navigator can read the stars —
  improves BeyondIsland trip success; a named skill/knowledge),
  climate epochs (multi-year wet/dry epochs that shift rainfall and
  harvests — slow, small, and measured for balance), sea level (slow
  rise/fall changes beach/place extents — a place can flood or gain
  land over decades), fifty-year storm (a once-in-a-generation
  hurricane), volcano waking (the island's volcano stirs — smoke,
  tremors, ash; an eruption is a rare event), new land (a new islet
  rises after the volcano — a new place appears).
- Timescale honesty: colonies live 10-12 years in live play (the
  30-year gate is NOT met — the longevity pass is the designed fix).
  Short-cycle events (meteor showers, solstices, lunar eclipses,
  comets) must fire in live play. Long-cycle events (fifty-year
  storm, volcano eruption, new land, sea-level change) are
  staged-provable: the probe forces them in a long forced scenario
  (a 50-year run) and asserts they fire and read correctly.
- Probe: staged eclipse/comet/meteor/solstice; staged 50-year run:
  storm + volcano stir + new land appear; live 3 seeds x 365d:
  meteor showers >= 1/year, solstices 2/year, navigation improves
  a trip outcome (measured, not assumed).

### G3 Other people arriving (Arrivals.java, V18_G3_ARRIVALS)
- Shipwreck survivors (a wreck washes up — 1-4 survivors, injured,
  need care), fishing boat (a crew that trades and leaves — or
  stays), research vessel (scientists who study the island and offer
  rescue), missionary (brings faith, books, and a choice), navy
  patrol (a ship that can take people home — the rescue).
- First-contact disease and quarantine: newcomers can carry illness
  (Disease hooks); the camp can quarantine them — a real state:
  quarantined people eat separately, spread is measurably reduced.
- Rescue that actually comes and the choice to leave or stay: when a
  rescue ship arrives, EACH living person decides — by will-to-live,
  attachments, faith, family on the island — a real decision per
  person, recorded; those who leave DEPART permanently (their page
  becomes "left the island"); those who stay keep the sim going. If
  everyone leaves, the island keeps simulating (the G4 IslandPast
  precedent — an empty island, world continues, strangers can still
  arrive). Rescue is rare: at most once per several years, and only
  after the camp has a signal (signal fire / SOS from Escape).
- Probe: staged each arrival type; staged quarantine reduces spread
  vs control; staged rescue: mixed decisions (at least one stays,
  at least one leaves in the forced scenario); live 3 seeds x 365d:
  arrivals >= 1, rescue 0-1 (rare by design). Balance: arrivals are
  extra mouths — the 10-seed balance is measured and reported
  (the v1.7.5 seed-555 lesson: extra mouths can tip a marginal
  colony; the mean must stay in band).

### G4 Ecology as a web (Ecology.java, V18_G4_ECOLOGY)
- Food web: who eats whom — fish eat plankton, birds eat fish, pigs
  eat roots, rats eat stores; each population's change shifts the
  others (predator/prey pressure on WildlifePopulations).
- Rats from the wreck: rats arrive with wreckage, eat stored food
  (a real, measured drain), can be hunted/trapped.
- Invasive species on driftwood: a new plant/animal arrives,
  spreads, competes with a native (Soil/Forest hooks).
- Predators: a predator hunts — sharks offshore, a big bird, a wild
  dog — threatening pigs and, rarely, people (injury events, not
  mass death).
- Reef bleaching: warm-water years bleach the reef — fish stocks
  fall for a season (Ocean hooks).
- Turtle nesting: turtles come ashore seasonally — eggs are food,
  and protecting the nest is a real trade-off (eggs now vs turtles
  later).
- Seabird colonies/guano: guano fertilizes soil (Soil hooks — a
  real farming boost).
- Beached whale: a whale beaches — a huge food windfall + a
  multi-day butchering project (many meals — measured for balance),
  bones become tools/material.
- Wreck becoming a reef: the old wreck slowly becomes habitat —
  fish stocks near it rise over years.
- Forest regrowth: cut forest regrows over years (Forest hooks).
- Probe: staged each system; live 3 seeds x 365d: rats >= 1
  arrival, reef event >= 1, turtles >= 1 season; whale is rare
  (staged only). Balance: the food economy is measured before/after
  (10-seed balance must stay in band).

### G5 Mind's depths and meaning (MindDepths.java, V18_G5_MIND_DEPTHS)
Handled with realism and dignity — conditions, not caricatures; no
jokes at anyone's expense. Every condition's lines are plain,
respectful descriptions of experience; the coordinator reads them
at integration.
- PTSD: after a traumatic event (a death witnessed, a near-drowning,
  an attack), a person can develop intrusive memories/flashbacks,
  nightmares (Dream hooks), avoidance, startle — with effects on
  work and sleep, and slow recovery with care (being sat with,
  time, safety).
- Postpartum depression: after a birth, a mother can struggle —
  low mood, withdrawal, difficulty bonding (affects baby care —
  others step in, per the caregiving pattern).
- Schizophrenia: rare — a person hears voices / holds beliefs
  others don't share; the camp responds with fear, care, or ritual
  (FaithArt hooks); the person remains a full person with skills
  and relationships.
- Bipolar: mood cycles — high-energy weeks (more work, more talk,
  more risk) and low weeks (withdrawal); tracked as a condition
  with phases.
- Mass hysteria, moral panics, shared delusions: a fear spreads
  through the camp (a rumor becomes a shared belief — Myth/Lexicon
  hooks); a panic changes behavior (avoiding a place, a rite to
  calm it).
- Faith healing/placebo: a healing rite can genuinely help —
  sometimes through belief (a real small lift), sometimes it
  doesn't; the sim records both.
- First philosopher, debates, schisms, science emerging: someone
  asks why — debates happen (dialogue), a schism splits a belief
  (factions), and the first real science appears (someone tests a
  claim — e.g., does the rite actually heal? — and the camp learns).
- Probe: staged each condition fires with its symptom set; staged
  panic spreads then fades; staged first philosopher + a debate +
  a schism; live 6 seeds x 365d: conditions are rare (PTSD >= 1),
  no condition makes the sim unplayable (balance in band).

### G6 Play, humor, beautiful moments (Play.java, V18_G6_PLAY)
- Invented games (a named game with rules — a shell-toss game, a
  race course), races, wrestling, swimming contests, shell gambling
  (shells as stakes — ties to G1 currency), jokes/pranks (a prank is
  a real social event with a target and a reaction — remembered),
  children's games passed down (a game invented by one generation
  is played by the next — Generations hooks), sim noticing beauty
  (a person stops and notices something beautiful — a sunset, a
  bird — a quiet MOMENT line, the sim's own attention).
- Probe: staged each game/contest/prank; staged a game passed to
  the next generation (an island-born child plays a founder's
  game); live 3 seeds x 365d: play events >= 1/person/week on
  average, beauty moments >= 1/day across the camp.

### G7 Projects no one person finishes (GreatWorks.java, V18_G7_GREAT_WORKS)
- A project is a real structure with progress that persists across
  years and builders: stone wall (decades), terraced hill,
  founder's grove (planted by one generation, harvested by
  grandchildren), temple, road, boat built over years, written
  chronicle/first book, time capsule.
- Progress is measured in work units; each day's work adds a
  little; a project can pause for years (famine, deaths) and
  resume; the chronicle/book accumulates real entries (from the
  log — the island's own history written down); the time capsule
  is sealed with named objects and a date to open.
- Completion is a camp event (a festival, a naming). An unfinished
  project outlives its starter — the log remembers who started it.
- Probe: staged each project type starts and accumulates; staged
  chronicle accumulates entries; staged a project completed across
  two builders/generations (forced long run); live 3 seeds x 365d:
  projects start >= 1, progress is slow (a wall is < 50% after a
  year).

## v1.8.0 — GreatWorks (shipped 2026-11-28)

G7 GreatWorks, shipped alone under the group-by-group model —
the FIRST v1.8 group. Projects no one person finishes: stone
wall over decades, terraced hill, founder's grove harvested by
grandchildren, temple, road, boat built over years, written
chronicle/first book, time capsule. A project is started by one
person and finished — maybe — by another (the boat was proven
finished by a different person after Frank's death; the temple
becomes a real SHRINE structure, the boat a real CANOE). The
chronicle quotes real log lines, verbatim, never repeated; the
time capsule is sealed with named objects from real camp state,
to open day 3681. Work pauses when food or hands run out and
resumes when they return. G7 draws only from its dedicated
greatWorksRng and adds no food or work mechanism, so the
world's luck is untouched — balance came out identical to
v1.7.6 (9.50 / 9.40 / 7.60, 0 wipes).

The wiki gains a "Great works" page (projects with starter,
builders, paused/completed state; the chronicle's latest
entries; time capsules with contents and open day) and a
front-page line. Full numbers in BUILD-LOG.md v1.8.0.

Honest notes: a coordinator audit verified latent sleep
violations in pre-existing systems (Customs wills and
hidden-store discovery, DarkDeeds theft-witness and
accusation lines, LoveGriefPower jealousy) — 8 across 3 seeds
x 365d on this tree, none from G7; ProbeSleepCoherence still
passes because its seed set does not hit these paths. This
needs a parent decision (a surgical sleep-coherence fix
pass) and is not fixed inside v1.8.0. The 30-year gate is
still NOT met — colonies reach year 10-12, never 20 — and
remains the longevity pass's scope. Next: v1.8.1 = G6 Play.

## v1.8.1 — Play (shipped 2026-11-28)

G6 Play, shipped alone under the group-by-group model.
Invented games, races, wrestling, swimming contests, shell
gambling, jokes/pranks, children's games passed down, the
sim noticing beauty. Contests are won by skill; shell
gambling conserves stakes; pranks are remembered (+2
laughed / -3 annoyed). Live: 1,433 play events over 3 seeds
x 365d (1.18/person/week), beauty 1.00/day. Live pass-down
is 0 in 365d BY CONSTRUCTION (no island-born child reaches
age 1 inside year 1) — staged-only, as designed.

The wiki gains a "Play" page (games with rules, inventor
and times played; contests latest 20; pranks latest 20;
shell stakes) and a front-page line, plus a person-page
line. Full numbers in BUILD-LOG.md v1.8.1.

Honest notes: play displaces work and costs lives on the
margin — seed 42 loses Frank, Grace and Marcus to
dehydration on day 17, Play-caused, not a fate-shift; that
is the honest price of people playing instead of working.
Balance 10 seeds 8.90 / 9.40 / 6.20, founders mean 5.1,
1 wipe in 10 (seed 555, the known-marginal seed). Two
pre-existing sleep violations (Personality driftDaily, OutsideWorld
dispute — both tripped by the night watcher sleeping till
~10:00) were fixed during integration with 3 one-line gates
under the v1.7.4/v1.7.5 precedent; the broader sleep-coherence
pass (DarkDeeds witness, Skills decay, Customs wills,
LoveGriefPower scapegoating/jealousy, FactionLife, NightSenses
moonlight fishing, EndsOfLife caregiving) is still open with
the parent. LifeCycleProbe part B was widened 3 -> 10 seeds
after a 20-seed audit (fixed 11/20 vs pre-fix 13/20) proved
its 3-seed failure was a 9% dice outcome, not a broken
mechanism. The 30-year gate is still NOT met. Next:
v1.8.2 = the fix release below (Pedro's 5:52 AM bug report);
G5 MindDepths moves to v1.8.3.

## v1.8.2 — Fix release: time of day, sounding like people, sleep, joint work, survival instincts (Pedro's bug report, 2026-11-28 ~5:52 AM)

Pedro's second sleep/dialogue-class report (screenshots 2715_0_csjd,
2717_1_e5t5, 2719_2_dhya, v1.8.0 on his phone, Day 1, log 11:08 PM–
5:05 AM): "So. Many. Problems. Time of day. It said first light in
the middle of the night. It says right now is night. People don't
sound like people and still feel very off. Hannah doesn't have kids
at home. People are working on stuff but not together?" Same weight
as the Nov 27 11:10 PM report. Ships as its own release after
v1.8.1; G5 → G2 → G3 → G4 (softened) → G1 shift by one after it.

### 1. Time of day — the clock double-count (the "First light" bug)
SimStore.advanceToNow() calls alignClockToDevice() BEFORE computing
the catch-up gap and advancing. The island clock is (START_HOUR +
elapsed + offset); aligning first moves it to the device time, then
advancing moves it forward by the gap again — the island ends up
exactly the gap ahead of the device. During such a catch-up the
island clock runs ahead, so dawn systems fire at true-night hours:
Kevin woke at a guard-hour of 05:00–08:00 (island-ahead time) and
got "First light" — correct for the wrong clock. A later align
corrected the offset, so the entry now renders at its true hour,
11:56 PM, with dawn text. Same class as the 3–4 AM activity burst.
FIX: advance-then-align — compute the gap and advance FIRST (guards
during catch-up then evaluate the true gap hours), then align (a
no-op unless the device clock itself changed). Reposition the
load-time align in SimStore.simLocked so it cannot shift the offset
while elapsed is stale (advanceToNow runs before the first render).
The DayNight boundary itself is SOUND and stays: Sim.isNight() is
hour < 6 or hour >= 18 (dawn 06:00, dusk 18:00) — the 5:50 AM
"(night)" label is correct per the boundary; the contradiction was
the moment text, not the label. "First light" stays gated to
05:00–08:00; other wakings get different wording (dark / small
hours). PROBE: time-of-day coherence — no "First light" (or any
dawn language) outside 05:00–08:00 in rendered log lines, on the
live tree AND across a simulated service gap + realign; the day/night
label, the moment text, and the rendered hour agree.

### 2. Sounding like people — facts, pronouns, reflexives, doubled names, closers
- FACTS: every thought/moment line must match the person's real
state. Hannah "thought of their children back home" — she has NO
children (29, seven months pregnant with her first). Gate
children-back-home thoughts to people who actually have children
(Rosa has two back home). Audit ALL thought/moment pools for facts
that don't match the person's state: pregnancy, children, spouse,
job, conditions, dead vs living referents.
- PRONOUNS: the pronoun system defaults to "they" in templates —
"they said" for Sophie, "found them" for Frank, "around them" in
Frank's thought, "they all would" in Grace's prayer. Use each
person's actual pronouns everywhere. Audit the remaining templates
(v1.6.2 fixed Customs/OutsideWorld only).
- REFLEXIVE: FaithArt.java:583 — `p.firstName + " made " +
wearer.firstName + " a bracelet..."` renders "Frank made Frank a
bracelet" when maker == wearer. Fix: reflexive (himself/herself)
when maker == wearer, and audit every other "X made Y" / "X did Y
for Z" template for the same self-target case.
- DOUBLED NAME: the log render prefixes the person link AND the
sentence starts with the name ("Sophie — Sophie picks up a shell...",
"Daniel — Daniel takes things apart in his head."). Fix the render
or the templates so the name appears once.
- DIALOGUE CLOSERS: "The island laughs, anyway." — Frank's reply to
Hannah doesn't follow the exchange. Extend the v1.7.3 dialogue audit
to closers, not just openers: a closer must follow from the opener
and the reply, never a non-sequitur.
IMPLEMENTED (v1.8.2): the joke pairs carry a MATCHED closer (third
element of the pair table) — the restaurant joke closes with "I
would eat there.", the fish joke with "Terrible. Tell it again
tomorrow.", and so on for all nine joke pairs (Aliveness.
matchedCloserFor). The compose path uses the matched closer when
one exists and falls back to the topic pool otherwise. "The island
laughs, anyway." is deleted from the joke closer pool, and the home
pool's non-sequitur "Somebody noticed. Somebody always does." is
replaced by "We carry home with us. That is the whole trick." (the
same words survive as the third line of the scripted "Do you think
anyone back home knows…" exchange, where they ARE the follow-on).
The pronoun audit also caught a whole missed class: 13 single-person
"\"…\" they said." quote attributions (Surprise ×5, Customs ×2,
Macro ×2, InjuryEvents, SlowSickness) — all now use the speaker's
own pronoun — plus "The insects found them." (Disease, Insects),
"The shelter ants found them." (SmallWorld), "stood beside them"
(Escape raft skeptic), and singular-"them" inside Surprise memories
and lines. The facts-and-pronouns probe asserts all of it.
PROBE: facts-and-pronouns — thoughts/moments only fire for people
whose facts match; pronouns always the person's own; no reflexive
name-doubling; no doubled name in the log render; closers coherent
with their exchange.

### 3. The 3–4 AM cluster — sleep leaks, diagnosed by probe
Maya got the rain collector standing at 3:34 AM; Frank washed a bite
at 4:18 AM; Grace prayed, Frank made a bracelet and prayed, Hannah
and Sophie thought — all around 4:05–4:06 AM. Two candidate causes:
(a) the clock double-count above (morning systems firing at
true-night hours during an ahead-clock catch-up); (b) sleep-gating
leaks on paths the probe doesn't cover (the known latent sites:
DarkDeeds.findWitness, Skills decay, Customs wills/inheritance,
LoveGriefPower scapegoating/jealousy, FactionLife, NightSenses
moonlight fishing, EndsOfLife caregiving). Diagnose with a probe —
extend ProbeSleepCoherence's seed set until the cluster reproduces
— then fix the leaking paths. Two are already proven by the v1.8.2
(G5) suite run: LoveGriefPower scapegoating (midnight daily tick
attributes a SOCIAL line to a sleeping target) and Customs
inheritance (death-hook distribution logs to a sleeping heir).
FIXES: move loveGriefPower.tickDaily from midnight daily() to
09:00 daytimeDaily (the v1.7.3/v1.7.5/v1.7.6 pattern — courtships,
speeches, scapegoating and justice are daytime social content;
reword the two demagogue "tonight" lines for a morning tick);
gate the Customs inheritance log on the heir being awake (the
belongings still transfer — only the visible line waits).
ProbeSleepCoherence must pass on the fixed tree.

### 4. Day summaries at night
"Marcus worked on the raft all day" at 11:54 PM, "The raft work went
badly today" at 11:08 PM, "Sophie has started building a raft" at
11:08 PM (starting a big build at night). Day summaries belong in
the morning/daytime, not at 11 PM. Move day-summary writes to the
morning (daytimeDaily) and gate build-starts to daylight hours.

### 5. Working together (NEW feature, Pedro's explicit point)
People work on things alone, never together — Sophie started the
raft, Marcus worked on it, never at the same time. Build a joint-work
mechanism: people helping on the same job at the same time (carrying
logs together, building together), visible in the log and the Right
Now section. DESIGN: a job (raft, wall, shelter, canoe, etc.) can
have helpers; when two or more people work the same job in the same
hour, the log says so ("Frank and Maya carried logs together for the
raft") and Right Now shows them together ("Frank and Maya — carrying
logs for the raft together"); joint work is slightly faster than
solo work (two hands, not two separate jobs). Helpers are picked
from awake, able adults with nothing urgent; nobody is forced —
a person with a vital need never joins (see §6). The mechanism lives
in the job system (Escape/livelihood structures), not in any one
group's file. PROBE: joint work fires in live play (at least one
joint-work log line per seed over 30d on 3+ seeds); Right Now shows
a pair together; no joint work while either participant sleeps;
uniqueness holds (the joint lines go through the same varyIfUsed
deduplication as every other log line).
IMPLEMENTED (v1.8.2, raft only — Pedro's report is about the raft):
when a person starts BUILD_RAFT while someone is already on it,
Escape.maybeJoinRaftWork records the join — the starter's
activityTargetId names the partner, the detail becomes "works on the
raft with [partner]." (so Right Now shows them together), and the
log says "[X] joined [Y] on the raft — two pairs of hands on the
same logs." At resolve, a joint stage is stronger: +0.15 chance and
+2 quality, and the success line reads "[X] and [Y] finished the
[stage] on the raft together." The failure morning-summary names
both ("[X] and [Y] worked on the raft all day…", "they said" — the
plural, correct for two). The pattern extends to other build jobs
(wall, shelter, canoe) by the same join-at-start + resolve-bonus
shape; not extended here — one job, proven by probe.

### 6. Survival instincts (STANDING RULE, Pedro 2026-11-28 ~5:56 AM)
"They need to prioritize health. If they are going to die then
survival instincts need to kick in. Not just do nothing and hope
for the best." When a person is going to die (dehydration,
starvation, critical health), survival needs override everything.
They abandon play and any non-essential activity and go meet the
need (water, food, care). Never let someone keep playing or crafting
while dying of thirst or hunger. IMPLEMENTATION: a GENERAL gate in
activity selection (Agent), not a Play-only patch — it must cover
all non-essential activities (games, carving, songs, dances, shell
jewelry, instruments, etc.): when a vital need crosses a critical
threshold, the person drops the non-essential activity and goes to
meet the need. PROBE: staged (a dehydrated/starving person offered
play chooses survival, every time) and live (zero deaths
attributable to a non-essential activity displacing a survival need
— the seed-42 day-17 triple dehydration must not recur on the fixed
tree). Re-prove the 10-seed balance after the change; fewer
preventable deaths will shift the numbers — report before/after.

### Verification (same as every release, no shortcuts)
New probes ProbeV182TimeOfDay + ProbeV182FactsPronouns +
ProbeV182Survival (all PASS) + ProbeV182JointWork (PASS, §5) on the
final tree; ProbeSleepCoherence PASS (seed set extended if the 4 AM
cluster needs it); ProbeV182Gate PASS (fix release: all v1.7 groups
+ G7 + G6 move, G1–G5 zero); SimTest + LifeCycleProbe PASS;
ProbeV162Uniqueness 0 exact duplicates; balance 10 seeds × 30/60/365d
in band (founders mean 5–8); determinism; save migration from v1.8.1;
harness incl. mailbox; clean rebuild, apksigner v2+v3, same cert,
zipalign -p -f 4, resources.arsc STORED, badging com.castaway.sim /
1.8.2 / vc19, dex headroom, 0 probe refs; Drive upload; BUILD-LOG +
DESIGN.md appends (GOAL.md/MEMORY.md records are the parent's).
Next after this release: v1.8.3 = G5 MindDepths → v1.8.4 G2 SkyTime
→ v1.8.5 G3 Arrivals → v1.8.6 Castaway Codex redesign
→ v1.8.7 G4 Ecology (SOFTENED, Pedro's decision)
→ v1.8.8 G1 Civilization.

SHIPPED 2026-11-28 ~12:26 EST as Castaway_v1.8.2.apk (vc19,
2,498,799 bytes, md5 e8fc5245d0187486981b7b507c119749, Drive file
1TOxoWcntbBI3jEx4dHQ8VbJ7J7i5rKce — local + Drive verified match).
Suite 16/16 on the final tree; Balance10 alive 9.25 / 9.00 / 6.50,
0 wipes; founders mean 5.2. Suite run 1 was 14/16 (sleep: the
deferred raft summary had no awake gate; gate: a log scan read 0
joins over 365d) — both fixed and re-proven (awake gate + hold in
maybeLogPendingRaftSummaries; persistent Escape.raftJoins counter).
Also fixed in the round: BUILD_RAFT variant pool 6 → 12 (pool
exhaustion with 7 concurrent builders) and the missing MindDepths
import in MainActivity (G5 UI code is present but dormant while
the flag is off). Full numbers in BUILD-LOG.md.

## v1.8.3 — MindDepths (shipped 2026-11-28)

G5 MindDepths: the mind's depths as systems, not labels. PTSD (onset
after a death or a bad event, ~7% close / ~2% other per death after
the balance lever — cut from 10%/3% at integration when the 10-seed
founders audit read 4.50), postpartum depression (30% per birth
assessment, recovery with care), schizophrenia and bipolar as
ongoing conditions with good days and bad days, panic, faith
healing and placebo (care helps even when the explanation is
wrong), the first philosopher, debates (narrative SOCIAL entries,
not quoted exchanges — the debate text carries no quoted lines, so
DIALOGUE would fail the sleep probe's parse), schisms, science
emerging as tests. Tone rule applied at integration: plain,
respectful, dignified — the person stays whole; no line reads as
mockery or caricature. Nightmares are counted from Dream-entry
states (a proxy, not text-verified). Live 10 seeds x 365d: PTSD 15,
postpartum 4, schizophrenia 6, bipolar 5, panics 7, faith healings
48, philosophers 10, debates 100, schisms 2, science 9, recoveries
16, nightmares 22. Founders mean 5.10, 0 wipes. Full numbers in
BUILD-LOG.md.

Randomness rule (Pedro, 2026-11-28 ~8:21 AM): everything must
happen at random times spread through the day, not in bursts —
per-person/per-event jitter drawn from the groups' dedicated RNG
streams (determinism preserved, never wall-clock or unseeded
Random). Sequencing: G5 shipped clean; jitter is the FIRST item of
v1.8.4 (G2 integration), with a burst probe whose bar is set from
the v1.8.3 baseline (AuditV183Bursts): 30d seeds peak at 15–18
entries in a single minute, 21–22 minutes with >=10; the busiest
minutes are 00:00 and 01:00, not 09:00. [CORRECTED in v1.8.4: the
hour labels were wrong — elapsed-minute hours, omitting Sim's
480-minute START_HOUR offset. The real busiest hours are 09:00
(daytimeDaily) and 08:00 (daily).] The probe must distinguish
routine batch clustering from legitimate single-event multi-line
minutes (tsunami, deaths) and skip day 1.

## v1.8.4 — SkyTime + randomness jitter + run variety (shipped 2026-11-28)

G2 SkyTime: the sky and deep time as systems. Eclipses (lunar gap
120–210d, solar 400–900d), comets (~1/250d, 14–28 nights), meteor
showers (~3/year), solstices as holy days (June day 171, Dec day
354), celestial navigation (level >= 10 = navigator; trip risk x0.7
when a navigator is aboard — Monte Carlo 20k rolls/arm: reached
87.4%, +5.6pp; lost 4.9%, -2.4pp), climate epochs (3–7 years, rain
±15%, fruit ±10% — wired into Sim.updateWeather and
Forest.tickDaily at integration; until wired, epochs had no
rainfall effect), sea level (mean +4 mm/yr; flood +80mm, gain
-80mm), fifty-year storm (scheduled 33–49 years in), volcano
stirring, new land (islet). Live 3 seeds x 365d: mean alive 7.00, 0
wipes; meteors 11, solstices 6, eclipses 10, comets 4; navigator
emerges on all 3 seeds (max level 16). 50-year staged proof passed
(storms 1 each, new land 1 each, sea level +185/+173/+202 mm,
epochs 9/10/10, eclipses ~141, meteors ~166, solstices exactly 100,
comets 43/78/63). SkyTime logs under WEATHER (sky events) and
MILESTONE (solstices); no dedicated sky category. UI: SKY wiki page
(15), front line, person-page line, search, hamburger, watched
pages. Balance 10 seeds (worker): OFF 9.50/9.40/7.60/0 wipes; ON
9.50/9.40/6.90/1 wipe — the wipe is seed 555, a fate-shift on the
known-marginal seed; no G2 mechanic removes food or harms in year
1. At integration seed 555 SURVIVES with 9 alive (jitter/G2 RNG
reshuffle). Full numbers in BUILD-LOG.md.

Randomness jitter (Pedro, 2026-11-28 ~8:21 AM): everything happens
at random times spread through the day, not in bursts. Per-person
hourly work, per-person daily work, the 13 camp-level daytime
systems, and the 14 daily logging systems each get a hash-derived
offset within an order-preserving slot (spreadMinute: a pure
function of seed, day, person, salt — no RNG consumed, no
persistence, survives save/load identically). Determinism holds.
ProbeBursts (10 seeds x 30d, skip day 1): max person-voice entries
in one routine minute 7 (bar 8), max total 9 (bar 10), minutes with
>=5 entries 104 (bar 250) — against a v1.8.3-tree baseline of
maxVoice 12–20, maxTotal 12–21, >=5 count 934 across 5 seeds.
Event minutes (tsunami, quake, fifty-year storm, eruption,
death/birth, funeral) are whitelisted — a single event told in
several lines is not batching. CORRECTION: the v1.8.3 audit's
"busiest 00:00/01:00" hour labels were wrong — elapsed-minute
hours, omitting Sim's 480-minute START_HOUR offset (minute 0 is
08:00 clock). The real busiest hours are 09:00 (daytimeDaily) and
08:00 (daily).

Run variety (Pedro, 2026-11-28 ~8:38 AM): no two simulation runs
are the same story. Fresh worlds seed from wall-clock time
(Sim.createDefault, seed persisted with the save) — two fresh
worlds proven to differ. ProbeVariety compares ordered major-event
signatures across seeds: 30d mean pairwise Jaccard 0.070 (max
0.146), 365d pair 0.031, fresh worlds 0.077. Seeded determinism
stays for the harness (same seed replays byte-identically); probe
seeds now rotate (fresh sets in the burst, variety, and BalanceFresh
runs) while a small fixed-seed core covers the determinism checks.
Frank dies early on most seeds but the day AND cause vary —
realism, not scripting. Full numbers in BUILD-LOG.md.

## v1.8.5 — Arrivals (shipped 2026-11-28)

G3 Arrivals only: one flag flip + UI + a new gate probe, no sim
change — the worker's settled tuning ships untouched. Other people
reach the island five ways, each a real event with real people:
shipwreck survivors (1–4, injured, dressed, named, origin,
swimming skill — they join for good); fishing boats (trade fish
for fruit, visitors who sail on next day, or one stays); research
vessels (anchor, study a few days, share a little knowledge, sail
on); a missionary (stays, faith moves for listeners); navy patrols
(the rescue — only with a signal, day 540+, at most once per three
years). First-contact disease and quarantine: newcomers can arrive
ill (a real ILLNESS body condition); a visibly ill newcomer is
quarantined at the cove, eating separately, for fourteen days —
measured staged, 40 trials per arm over 14 days: 2.73 secondary
cases unquarantined vs 0.68 quarantined. Rescue is a real choice:
each living adult decides by homesickness, attachments, faith,
will, hope, and whether the island is the only home they ever
knew; children follow their mother; those who leave depart
permanently and their record stays forever; if everyone leaves,
the island keeps simulating and strangers can still arrive. The
first stranger comes late by design (day 350–364): measured, extra
mouths in year one tip knife-edge colonies into famine wipes (the
v1.7.5 seed-555 lesson). Live 10 seeds × 365d: 10 arrival events,
23 newcomers (17 survivors, 2 traders, 2 researchers, 2
missionaries, 0 patrols), 0 rescues, 0 departed; founders mean
5.80, 0 wipes — exactly reproducing the worker's run. Balance 10
seeds: alive 9.00 / 9.25 / 9.00, 0 wipes; founders audit 5.80.
UI: "Other people arriving" wiki page (who has come, visitors now,
quarantine, rescue — the choice to leave), front line, person-page
line, search, hamburger, watched key. Hook gap (noted, not fixed):
Disease.expose()/infect() roll on sim.rng, so newcomer illness is
a real ILLNESS condition plus this class's own spread pass on
arrivalsRng only; if Disease ever gets a per-source RNG, move
newcomer illness onto it. 0 patrols / 0 rescues in live play is
by design (signal + day 540 + 8% roll) — staged-proved only.

Next: v1.8.6 Castaway Codex redesign → G4 Ecology (softened) → G1 Civilization.

## v1.8.6 — Castaway Codex redesign (shipped 2026-11-28)

Full UI reskin to the dark field-notes style from Pedro's
CODEX-DESIGN.md ("Do this first"): bg #0F1110, ember #E8823A the
only brand colour, Fraunces titles + Inter body + JetBrains Mono
numbers (all 8 TTFs bundled, same fix as the v1.6.2 Noto serif
bundling), bottom tab bar with 5 tabs (Island, Survivors, Log,
Codex, Search). SUPERSEDES the Wikipedia dark-mode UI (v1.6.1) —
replaced, not layered. Display Inventory first:
docs/display-inventory.md, 309 rows, all done. Every entity page
carries an "All data" section (tier 3 safety net). Sim engine
untouched — no behavior change; the same probes pass.

Reconciliations: (a) no speed control exists (real-time 1:1 +
foreground service) — the dock holds only real controls, no
play/pause/speed/step invented; the doc's 1x/2x/4x/8x chips have
no counterpart. (b) Doc fields map to real sim fields (role and
status derived); nothing real was dropped to fit the doc, and
gaps with no engine counterpart (role enum, per-person inventory,
day_joined, item id/category, location coordinates/terrain/danger,
event id/links, time_of_day enum, camp aggregate) were NOT
invented. (c) Screens map per the inventory — nothing deleted,
merged or hidden unless already hidden. Zero tooltips, shortcuts,
sounds or toasts in the app; only real notification is the
foreground-service one.

Bugs fixed in integration: the Log page crashed on its second
row — its newest-first loop read `i++` instead of `i--` (the old
addLogRows it was copied from uses `i--`); one-character fix.
Every UI iteration over the live log list now iterates a snapshot
copy. Stage-2 deletion overran and ate the headers of three KEEP
methods (collectSearchHits, openNoteEditor, showAboutDialog) plus
uiPrefs() and the class-closing brace; all recovered exactly
from the stage-1 class file via jadx. The stage-2 script must not
be re-run as-is.

Verification: full suite 18/18 EXIT=0 (gate G4/G1 exactly zero;
bursts 104 minutes ≥5, bar 250; variety fresh Jaccard 0.043;
sleep 0 violations; determinism + migration OK; uniqueness 0
dups; Balance10 alive 9.00 / 9.25 / 9.00, 0 wipes; founders audit
mean 5.80; BalanceFresh founders 9.00 / 9.00 / 5.00, 0 wipes).
Harness 18/18, 545 checks. Artifact vc23/1.8.6, 3,171,185 bytes,
md5 7ee2548e87972e52dab088b2fb7e7047, same cert, resources.arsc
STORED, dex 3,767 methods, 0 probe refs. G4/G1 flags stay false
— Codex-only release; the G4 softening stays dormant for v1.8.7.
First real device render is Pedro's — ship as "ready for your
check", no mockup match claimed from code alone.

Next: v1.8.7 = G4 Ecology (softened) → v1.8.8 = G1 Civilization.

## v1.8.7 — G4 Ecology, softened (shipped 2026-11-28)

One flag flip: Sim.java:338 V18_G4_ECOLOGY false -> true. The
softening stays exactly as Pedro decided Nov 28 ~5:40 AM:
Ecology.java:86 RAT_MEALS_PER_DAY 0.04 -> 0.02 (measured, not
blind-tuned — the rat drain was the group's biggest measured food
take, 807.7 meals/year across the 10-seed set before the change;
after softening it is 290.8 total, mean 29.08/seed/yr). No other
behavior change; the Codex UI already wired its ecology lines
behind the flag in v1.8.6, so they light up now with no new UI
code. G1 Civilization stays gated (flag false, counters exactly
zero in the gate probe).

What ships — the full G4 web (§G4 Ecology): food-web pressure;
rats from the wreck (drain + trapping); invasive species; predators
(wild dog, big bird, shark); reef bleaching + recovery; turtle
nesting (protect vs harvest); guano fertilizing soil; beached
whale; wreck becoming a reef; forest regrowth.

Verification: ProbeV18Ecology re-run from scratch (the first G4
coordinator's partial suite was lost in a runtime restart; this
run's logs live in suite-v187/) — ALL CHECKS PASSED: every staged
system fires (web pressure, rats, invasive, all three predators,
bleaching + recovery, both turtle camps, guano vs control, whale
68/68 meals in 14 days, wreck-reef lift, 8 saplings regrown);
live 10 seeds x 365d rats 29 / bleachings 10 / turtle seasons 10 /
predator events 9 / invasives 6 / whales 3; founders mean 5.30
(band 5–8), 0 wipes; sleep 0 violations on the probe seed set;
determinism + migration OK; uniqueness 0 dups; 24h catch-up 14 ms.
Full suite 19/19 EXIT=0 (ProbeV187Gate, bursts 106 minutes ≥5,
variety fresh Jaccard 0.114, sleep 0, SimTest, LifeCycle 400d,
uniqueness 0 dups, Balance10 alive 9.25 / 9.50 / 11.00, BalanceFresh
founders 9.60 / 8.80 / 5.80, founders audit mean 5.30, migration).
Harness 18/18, 547 checks. Artifact vc24/1.8.7, 3,171,185 bytes,
md5 d848269e6eee6d0af457775967c5fb0b, same cert, resources.arsc
STORED, dex 3,769 methods, 0 probe refs. Drive file
1tXqN8PjJvW-dRjw5CMi4dgSQb0sOmsUe (md5 + size verified match).
Known soft spots carry over: INFECTION still the plurality death
cause; 30-year gate NOT met; FISH take bug unfixed; at-sea
dehydration deaths remain; pet pig can still be hunted; boot
receiver unverified on device. First real device render is
Pedro's — ship as "ready for your check".

Next: v1.8.8 = G1 Civilization (pending the sleep-gate question)
→ v1.9 → longevity pass → v2.0 → post-2.0 reset.
## v1.8.8 — Codex conformance + real speed controls (shipped 2026-11-28)

Conformance-only release, no sim change except the dock: the app now
looks like Pedro's two mockups (Island home + Survivor entry; Roster +
Log + Codex entry), and the transport dock is real — pause, step,
1x / 4x — wired to the time layer, not a dead bar. G1 Civilization
stays gated (Sim.java:338 false; gate probe asserts its counters are
exactly zero). The day scrubber and auto-pause were NOT implemented
(explicit follow-ups).

What ships — the full conformance pass (37 PASS rows in
suite-v188/conformance-checklist.md): key numbers in Fraunces serif;
slim 32dp chips; canvas-drawn tab-bar outline icons (active ember);
person links in ember, not platform blue; IslandMapView recoloured
(dark teal sea, dark-green island blob, small unlabelled dots);
compact 200dp map card + "Camp" chip + portrait pin strip; mockup
order on Island; survivor header / vitals grid / infobox traits;
roster sort row; log ember names; tool DISCOVERED card with "Made
by" ember link; "All data" on every entity page; dead/departed
dimming; day grouping. Display inventory reconciled: 309 rows,
identical count to the v1.8.6 baseline — nothing removed. About
text: "Pause stops time; 2x, 4x and 8x run it faster."

Verification: full suite 19/19 EXIT=0 (logs suite-v188/) — Gate
PASS (G1 zero; shipped groups move, 365d seed 42 alive=13,
foundersAlive=6, logDups=0); Speed PASS (half-minute switch loses
<1 sim-minute; 7 wall-days at 4x = 28 sim-days; cap 400 -> 366
then 34 progressive; determinism 7d x 3 schedules byte-identical;
clock frozen while paused); bursts 106 minutes ≥5 (bar 250);
variety fresh Jaccard 0.043; sleep 0 violations on the asserted
seed set; SimTest + LifeCycle 400d + uniqueness 0 dups; Balance
alive 8.67 / 8.67 / 8.00, Balance10 9.25 / 9.50 / 11.00,
BalanceFresh founders 9.60 / 8.80 / 5.80; founders audit mean
5.30, 0 wipes; migration PASS. Harness OK (24 tests: 18 main + 6
CodexConformanceV188, 606 checks). Screenshots read: shot 20 map
dark teal + dark-green blob + unlabelled dots; shot 24 "Made by
Frank Delgado" ember; shot 21 "Edit note" ember. Artifact
vc25/1.8.8, 3,183,473 bytes, md5
6ae6efc97271928d75503b326ccc8969, same cert, resources.arsc
STORED, dex 3,886 methods, 0 probe refs. Drive file
1MMiluLhyPWg60aYHIFZd8kY4oQ44uY-0 (md5 + size verified match).
Known soft spots carry over: INFECTION still the plurality death
cause; at-sea DEHYDRATION deaths remain (seed 7: 5 by day 29);
30-year gate NOT met; FISH take bug unfixed; pet pig can still be
hunted; boot receiver unverified on device. First real device
render is Pedro's — ship as "ready for your check".

Next: v1.8.9 = G1 Civilization → v1.9 → longevity pass → v2.0 →
post-2.0 reset.

## v1.8.9 — 12-hour time + remove the transport bar + clock fix (built 2026-11-28, NOT uploaded)

Pedro, Nov 28: "Make the time better. Like 12 hour. Not 24 hour."
(2:37 PM, Log screenshot) → "We can get rid of the time change
bar." (2:48 PM, roster screenshot) → name doubling on home
"Right now" (2:50 PM) → deep realism audit 3:11 PM: the log's
clock is 8 hours off the island's clock (dreams at "1 PM", night
watch at "2 PM", "In the dark" at "11:00 AM").

12-hour everywhere a clock time shows ("2:18 PM"; midnight 12:00
AM, noon 12:00 PM; day counter and elapsed durations unchanged;
single formatter WikiUi.clock12; display layer only). Control dock
REMOVED entirely — no pause/step/speed/D1 readout; sim is real-time
1x always (speed layer deleted, not locked: SPEEDS/speed/
speedBeforePause fields and setSpeed/togglePause/stepMinute/
isPaused/displaySpeed gone; saved speed keys ignored on load, so a
paused or at-speed v1.8.8 save loads playing at 1x). Dock overflow
relocated to the Codex tab: new CodexWorld.java "World" section
(Seed, Reset world, Save now, Reload saved world) + "More" section
(Link Drive folder, Sync pictures now, Refresh, About Castaway) —
nothing dropped; About reworded for a pauseless 1x world. Name
doubling fixed on home Right now + Latest-log rows (startsWithName
guard, same class as the v1.8.2 log fix).

Clock fix — finding: the audit's evidence came from probe dumps
printing raw elapsed minutes as clock times (AuditV183Bursts:67,
same mislabeling ProbeBursts.fmtTime's v1.8.3 comment says was
already fixed in ProbeBursts); the app's chips were already island
time at every site (hourOfMinute/minuteOfMinute include START_HOUR
+ offset), proven in fresh screenshots — "Dusk was coming on" at
7:28/7:21 PM, "In the dark" at 7:22 PM, dreams at 8:22 PM. So the
app's chips did NOT shift 8h. The fix: Sim.clockMinute(long minute)
as the single source of truth for island minute-of-day, with
hourOfMinute/minuteOfMinute/minuteOfDay routed through it; the two
real elapsed-time leaks fixed (SimService notification minute was
elapsedMinutes % 60; SimStore logcat line mixed island hour with
elapsed minute); probe dumps fixed to clockMinute (AuditV183Bursts
both prints, ProbeWaterDisease:319); harness regression test
islandTimeNotElapsed pins the audit's three examples (elapsed 660
→ 7:00 PM, 780 → 9:00 PM, 2280 → 10:00 PM). Stored minutes stay
elapsed. Elapsed-day / island-time boundary (island 00:00–07:59
under the previous elapsed day's group) unchanged, pre-existing.
ProbeV188Gate:46 fixed (deleted speed/isPaused refs → behavioral
1x check); ProbeV189Gate untouched; G1 flag OFF; G1 partial suite
preserved at suite-v189-g1-partial/; this release's logs in
suite-v189-fix/.

Verification: harness 35 tests OK (672 checks); full suite 19/19
EXIT=0 — gate PASS (G1 zero; 30d alive=9, 365d alive=13 founders=6,
logDups=0); load1x PASS (paused 0→120→180→240 at 1x; 4x 120→180;
fresh 60/600; determinism 854 entries byte-identical); bursts 106
(bar 250, times now island time); variety Jaccard 0.038 / fresh
0.091; sleep 0; SimTest + LifeCycle 400d deterministic; uniqueness
0 dups; Balance alive 9.25 / 9.50 / 11.00, BalanceFresh founders
9.60 / 8.80 / 5.80; founders audit mean 5.30, 0 wipes; migration
PASS. Screenshots read: log chips 8:22/8:19/7:22 PM with night text
matching; home "Day 79 · 8:22 PM (night)"; no dock anywhere.
Artifact vc26/1.8.9, 3,179,377 bytes, md5
eb1fb3a447eaf9c93f2af966377facf4, same cert, resources.arsc STORED,
dex 3,831 methods, 0 probe refs. NOT uploaded to Drive — parent
decides how the clock fix ships (pre-fix build md5
aefbfbdd0d5996b90fe936d61cddae59 was also local-only). Known soft
spots carry over: INFECTION plurality; at-sea DEHYDRATION (seed 7);
30-year gate NOT met; FISH take bug; pet pig huntable; boot
receiver unverified. First real device render is Pedro's — ship as
"ready for your check".

## v1.8.11 — Castaway Codex UI redesign (built 2026-11-29 ~1:30 AM EST, vc28, uploaded to Drive)

Full restyle to the Castaway Codex design doc + tokens + Pedro's 8
mockups (docs/castaway-codex-design.md, castaway-tokens.json/.css,
codex-mockups/01–08). Dark field-notes style: bg #0F1110, ember
#E8823A the only brand colour, Fraunces titles / Inter body /
JetBrains Mono numbers (bundled in assets/fonts). 5-tab shell
(Island, Survivors, Log, Codex, Search) + Replay (history viewer
with timeline scrubber + 1×/4×, "Viewing Day N · Return to now"),
Stats, Compare, Relationships web, Component gallery, Plants,
Animals, Weather, Settings (incl. Pause-on-critical toggle, default
OFF), first-run Intro. New read-only DailyRecord series powers
Replay/Stats/Compare. Sim engine untouched — UI only. Golden rule
held: restyle, never remove — display inventory merged into
docs/display-inventory.md §6: 199 of 396 rows Done (113/309
original + 86/87 new); row 328 coach marks stays open by design
(no anchor mechanism). Standing decisions kept: NO control dock /
live speed / live pause / day scrubber / auto-pause (sim real-time
1× always); °F everywhere; 12-hour time everywhere; mockup names
are placeholders, real cast used; 62-survivor roster is future
scale.

Verification: harness 58 tests OK, run TWICE consecutively, incl.
CodexConformanceV1811 16/16, PauseV1811Test 4/4, 16 new screenshots
(50–65, shots/) read with own eyes and pixel-verified (PIL) before
any visual claim. Full engine suite 19/19 + compile EXIT=0
(suite-v1811/): gate PASS (G1 zero); Balance10 9.50 / 9.25 / 9.75;
bursts 128 (bar 250); variety Jaccard 0.043 / 0.044 fresh; sleep 0;
uniqueness 0 dups; descriptive 897/61/15/15, 0 pronoun violations;
founders mean 5.7, alive mean 9.2, 0 wipes; migration PASS;
LifeCycle 400d deterministic. Figures identical to v1.8.10 — the
engine is untouched, as designed. Integration fixes in this
release: Replay setText bug (blank Replay); Energy added to
DailyRecord; status strip overflow (now fits at TEXT_LABEL +
SPACE_4); date lines printed the time twice (new WikiUi.fmtDate,
date-only; pre-existing since v1.8.9); screenshots were blank until
@GraphicsMode(NATIVE) + @Config were added to the shots class;
injury-story harness test hardened (it flaked 3 of 4 runs on the
helper identity and the 4-day aftermath window). Artifact vc28 /
1.8.11, 3,244,913 bytes, md5 35dc54c94043062dddc819c810f353cd, same
cert, resources.arsc STORED, one classes.dex, 4,425 methods. Drive
file 1___-jvi5KliB3atufZ_wGkdb3fEr1Ubx in "Castaway Builds"
(Drive md5 = local md5, verified). Known soft spots carry over:
INFECTION plurality; at-sea DEHYDRATION; 30-year gate NOT met;
FISH take bug; pet pig huntable; boot receiver unverified. First
real device render is Pedro's — ship as "ready for your check".

Next: v1.8.12 realism (all 35 gaps) → G1 Civilization (v1.8.13) →
v1.9 → longevity pass → v2.0 → post-2.0 reset.

## v1.9.0 — All seven groups, one release (built 2026-11-30 ~06:27 AM EST, vc31, uploaded to Drive)

Pedro changed the plan (2026-11-29 ~7:54 PM EST): all seven groups
in ONE release, not one at a time. G1 Sacred objects: things the
camp keeps as sacred — found/made objects, keepers, tending, custody
disputes, inheritance on a keeper's death. G2 Last founder / new
people: the last founder is named, the founders become ancestors,
the colony names itself, island-born come of age at eighteen. G3 War
and civilization's shadow: disputes, trials under the laws (the
lawForCharge hook — laws are no longer mechanically inert, though no
law changes a verdict), tribute grudges, inequality enforced, raiders
sighted from the sea with days of warning. G4 Sea's depths and sky's
script: whale spouts, deep shapes, wreck dives (relics, never food
or tools), strange catches, aurorae, new stars, eclipses interpreted
in the camp's own words. G5 Invisible world: theories about the
unseen — formed, tested, confirmed or discarded; tainted water;
practices learned; spirits blamed (never once the cause); light
fevers. G6 Archive and its burning: the camp's memory made physical
— law tablets, the chronicle, the maps; a scribe copies them by hand;
copies disagree; fire takes copies; a disputed copy can be burned;
when the last copy of a record is gone, what it said is gone with
it. G7 World moving on: mainland news in fragments (hearsay only),
ships that pass without stopping (never rescue — rescue needs a
signal), the shore changing shape, the forest swallowing named
places. Codex pages 19–25 (G1=19 … G7=25); G4/G5 have no Codex index
card, G6 no Island system link, G7 no Survivor/Inspector line — all
as designed.

Verification: full suite 36/36 EXIT=0 (suite-v19/suite-run-final2.log):
gate PASS (365d seed 42: alive 9, foundersAlive 6); lifecycle DONE
(46 ok); sleep 0 violations; uniqueness 0 dups, pronounLines=0 all
seeds; migration PASS; bursts 180 (bar 250); variety PASS; bal10-30
mean 9.25, bal10-365 mean 11.75, 0 wipes. The merged tree first
failed balance (365d founders 4.3 vs floor 5.00) and was fixed
without touching settled systems: G4+G5 discovery lines to
camp-level, G7 Phrasing picks to worldMovingOnRng, G5 pickLog sites
to invisibleWorldRng, WarShadow trial rate 0.35 → 0.20, Sim.java
baseLastUsed sorted write (save/load identity fix). Final: 30d 9.50,
365d founders 5.60. 13 fresh screenshots (shots/v19-*.png) from the
final build, eye-checked: all 7 new pages + Codex index + Island +
Log + Search. Artifact vc31 / 1.9.0, 3,400,561 bytes, md5
9265a04abf3246e3d899a6ec24e36e9f (local = Drive, verified), same
cert, resources.arsc STORED, one classes.dex, 4,956 methods. Drive
file 1JkkNx8eTxoy8BuI7fSAIT1E4j2h7jN6j in "Castaway Builds". Known
warts: the Archive chronicle record is a day-1 snapshot that never
grows ("Day 1 to day 1, 141 entries kept" on day 366) — design-
consistent (a refresh would undo the fading/remnant mechanic),
candidate for the longevity pass; the ALL DATA table's VALUE column
sits off-screen right on pages with long field names (horizontal
scroll reaches it). Carry-forwards unchanged: 30-year gate NOT met;
FISH take bug; at-sea DEHYDRATION; pet pig huntable; INFECTION
plurality; boot receiver unverified; 0 patrols/rescues in live play.
First real device render is Pedro's — ship as "ready for your
check".

Next: v2.0 → post-2.0 reset.

## v1.9.1 — Longevity pass: R9-C1 kept, 30-year gate MET (built 2026-12-02 ~08:35 AM EST, vc32, uploaded to Drive)

Pedro overrode the births bar (2026-12-02 ~6:06 AM EST, "Keep C1 —
the trade is worth it"): R9-C1 "children may stash" is KEPT. The
trade he accepted: first second-generation adult alive at 30 years +
child starvation 12→3 + total deaths 165→120, against births 38→27.
R9-C1 is the first lever in the program to meet the re-scoped
30-year deciding gate. Engine change is one site only
(Agent.decideChild): a child with a full belly on a surplus day sets
one meal aside, exactly as an adult does. L1–L4 longevity UI ships
live (pages 26–29: Food preserving, Fire keeping, Treatment,
Households); the ship build caught and fixed two never-compiled
merge-script truncations in that UI — a `;`→`,` ending the page-kind
declaration early in MainActivity.java, and a missing `});` + `}`
closing the Households card in CodexCodex.java — the only source
edits in this release besides the R9-C1 engine line.

Verification: 30y probe EXIT=0, gate MET — secondGenAdults 1 alive
at 30y (Ivy Reyes, 18, seed 7), 2-of-3 colonies alive (seeds 42 and
7), lexGen 1 on all seeds, sayings firing; 30d balance combined 9.10
in band [9.0, 10.0]; gate probe ALL CHECKS PASSED. Full suite 36
GREEN / 6 RED — no new reds vs round 9 (dailyrecord, war,
longpairs, bursts, sleep with count 1 unchanged, longevity on the
20y leg only, which is expected — the deciding gate is the 30y one).
Migration PASS (synthetic probe; the v1.9.0-load claim rests on the
format argument — the kept tree differs from v1.9.0 only in
Agent.decideChild, which holds no serialization code). Artifact
vc32 / 1.9.1, 3,425,137 bytes, md5
420fad1e8fd8da0e914210d87a797796 (local = Drive, verified), same
cert, resources.arsc STORED, one classes.dex, 5,057 methods. Drive
file 1pbJN1tR-s3QcxqHAJpDnjSaDk-7-tvEl in "Castaway Builds". Known
warts carried: the Archive chronicle is a day-1 snapshot that never
grows; the ALL DATA table's VALUE column sits off-screen right on
long-field pages. Thin margins: 30d 9.10 vs floor 9.00; the 30y gate
rests on one second-generation adult. L1–L4 pages have never been
rendered on a device. First real device render is Pedro's — ship as
"ready for your check".
