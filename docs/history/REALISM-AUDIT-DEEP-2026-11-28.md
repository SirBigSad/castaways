# Deep realism audit — Castaway (second pass)

Audited Nov 28, 2026 ~3:10 PM. Read-only. Ran the real engine twice (seeds 20261127 and 777, 7–9 sim-days each, ~900 log lines per run) plus code reads. All quotes below are real log lines from those runs, not templates. The first audit's 15 gaps are **not** repeated here; these are new. Two of them qualify claims the first audit made.

**What's actually solid (don't rebuild):** fruit grows on countable trees and foraging takes real fruit off a real tree (`Forest.harvest`); firewood is gathered fallen-first, then by felling mature trees with a 10-tree floor; fire fuel burns ~37 hours per full load and must be tended; seasons have real multipliers (wet ×1.8 rain, dry ×0.4); grief, memories, and grave vigils work (Tyler "has not been the same since Frank died"); children age day by day (`Aging.java:51`); planted trees take 1–3 years to bear, so "it will be years before it bears fruit" is honest.

---

## Ranked gaps (most fake first)

### 1. The log's clock is 8 hours off the island's clock
**Where:** `Sim.java:42` (`START_HOUR = 8`), `Sim.java:584` (`clockMinute()`), `Phrasing.java:250` (suffixes use `hourOfDay()`); the log prints elapsed minutes.
**Evidence:** every timestamp the reader sees is elapsed-since-landfall, while every time-of-day word in the text uses the island clock (elapsed + 8h). Live lines from one run:
- `D1 11:00 [moment] In the dark, Frank heard something rustled in the dark beyond the firelight…` — island time 19:00, actually dark. The reader sees 11:00 AM and "in the dark."
- `D4 10:15 [thought] … Dusk was coming on.` — island 18:15. Reader sees 10:15 AM.
- `D6 07:57 [thought] … It was late in the afternoon.` — island 15:57. Reader sees 7:57 AM.
- Dreams are logged at elapsed 13:00–21:00 (island 21:00–05:00) — the reader sees people dreaming at 1 PM, 3 PM, 5 PM.
- `D2 14:00 [social] Tonight Sophie watches.` / `D3 14:00 [social] Maya is on night watch tonight` — night watch at 2 PM as printed.
**Fix:** display `clockMinute()` (island time) everywhere a time is shown — log chips, journal, transport readout — instead of elapsed minutes. The v1.8.9 12-hour conversion is the moment to do it; converting elapsed time to 12-hour just makes the wrong time prettier.
**Status:** folded into v1.8.9 (urgent send to the running coordinator).

### 2. The uniqueness probe is defeated by random suffixes — the same sentence repeats 12 times in a week
**Where:** `Phrasing.java:250–285` (time/weather/witness suffixes appended to nearly every line); the probe compares full lines.
**Evidence (seed 20261127, 7 days; base sentence counted with suffixes stripped):**
- `The tide line is full of things the sea did not want. I pick through them slowly, looking for anything useful.` — **12×** (11× on seed 777)
- `Sand everywhere. In my shoes, in my hair, in my food. I have stopped minding.` — **11×**
- `My fingers are stained with juice and my basket is heavy. That is a good kind of tired.` — 6×
- `I dreamt the whole island smelled like baking bread, and I woke up almost believing it.` — 5×
- `I used to buy fish in a shop. Now I stand in the sea and ask it nicely.` — 5×
Each instance carries a different suffix ("Maya was close by.", "It was a clear, still day.", "Down at the beach, the waves kept coming in."), so the full-line comparison passes 0 dups while the reader reads the identical sentence a dozen times. **This qualifies the first audit's premise:** the uniqueness gate is real, but it measures the wrong string.
**Fix:** dedup on the base sentence with suffixes stripped, at write time — or give the common thought pools real rotation/retirement so a line can't recur within a week.

### 3. A man at sea is still in camp — the voyage removes the crew from the needs tick only
**Where:** `Agent.java:37` (`Escape.isAtSea` → `tickAtSea`, needs only); `Phrasing.java:276–277, 284` (`nearbyOther` = "any other living adult", no at-sea check); dialogue/meal-gift/medicine/thought systems have no at-sea check at all.
**Evidence (seed 20261127):** Frank sailed at `D4 00:33 [daily] Frank took the raft out at first light, paddling for the open sea…` — then, while adrift for 4 days:
- `D4 02:00 [dialogue] Frank: "You know what this island needs? A coffee shop."`
- `D4 02:16 [craft] Rosa has started building a raft… Frank was nearby, watching.` — "Frank was nearby, watching" appears dozens of times, D4–D8.
- `D5 00:31 [health] Frank has taken his last metformin pill.` — taking medicine while adrift.
- `D5 01:16 [social] Sophie gave her meal to Frank, who needed it more.` — fed by hand while at sea.
- `D4 00:44 [craft] There is woven cloth now — Frank worked it up from fibre…` — credited with camp work 11 minutes after sailing.
The front page can simultaneously say "The raft is out at sea with 1 aboard" (`Escape.raftSummary`) while the log shows that person chatting, eating, and working in camp.
**Fix:** exclude at-sea (and missing/departed) people from dialogue pairing, witness suffixes, meal sharing, medicine, craft credit, and thought attribution — one "is this person actually here?" gate every display system reads.

### 4. A dying man dies mid-drink — Frank came ashore and died of thirst 49 minutes later
**Where:** `Agent.java:657–677` (energy→SLEEP checked before thirst→DRINK); `Agent.java:1204` (DRINK resolves only at activity end); `Escape.tickAtSea` (energy drains −0.02/min at sea, never restored).
**Evidence (seed 20261127):**
- `D8 01:00 [health] Frank came ashore from the wreck with a broken shin.`
- `D8 01:01 [health] Frank is confused and sweating — his blood sugar is crashing.`
- `D8 01:49 [death] Frank Delgado died of thirst after days without enough water.`
- `D8 02:00 [social] It took most of the afternoon to bury Frank properly.` (see gap 8 — it was 10:00 AM island time)
Mechanism: 4 days at sea drained Frank's energy to 0. Back in camp, `decide()` checks energy before thirst, so the exhausted, dying man was sent to SLEEP for 420 minutes instead of being given water; thirst stayed 0, dehydration severity ticked +0.03/min, and `checkDeath` (every minute) killed him before any drink could resolve. A drink also takes 15 minutes to land, so even a man who starts drinking can die holding the cup.
**Fix:** thirst under 25 outranks exhaustion (drink first, then sleep); make DRINK restore thirst at activity start; or run `checkDeath` after activity resolution, not before.

### 5. Exhaustion outranks thirst, so people sleep themselves into clinical dehydration
**Where:** `Agent.java:54–70` (survival interrupt never cuts SLEEP); `Agent.java:657` vs `671` (SLEEP before DRINK).
**Evidence (seed 777, days 6–7):** five separate "badly dehydrated" lines while a stream flows at 800 L/day and water is stored: `Kevin is badly dehydrated — his lips are cracked and his head is pounding.` / `Sophie is badly dehydrated…` / `Tyler can barely swallow any more. He is badly dehydrated.` / `Grace is badly dehydrated.` / `Maya can barely swallow any more…` A 7-hour sleep drains 42 thirst; anyone going to bed below ~45 wakes at 0 with the cracked-lips line — for what is really just "woke up thirsty." The v1.8.2 survival-instincts fix made thirst override withdrawal and giving-up, but not exhaustion.
**Fix:** same root cause as gap 4 — drink before sleep when thirst is low, and let the interrupt cut sleep for critical thirst. Soften the "badly dehydrated" line for a single night without water.

### 6. The first council meets 10 minutes after landfall — by a fire that doesn't exist
**Where:** `Customs.java:136` (`lastCouncilMinute = -100000`), `:827` (7-day cooldown, no minimum elapsed time); `Customs.java:868+` (every outcome hardcoded "sat down together by the fire").
**Evidence (seed 20261127):**
- `D1 00:10 [social] The camp sat down together by the fire — Tyler chaired it, and everyone had their say. They agreed to ration the food…`
- `D1 00:10 [social] Maya tried to speak at the council, and was talked over.` / `Sophie tried to speak at the council, and was talked over.`
Ten strangers who crawled ashore 10 minutes ago hold a chaired council with an agenda and pass rationing law. The first fire isn't lit until `D2 09:08 [fire] Maya got a fire going, the first fire`. The council also creates the memory every person then repeats for a week ("The council where we agreed to ration the food" — resurfaced 10+ times in 7 days).
**Fix:** no council before day 2–3 (a settling-in period); the "by the fire" line only when a fire is actually lit.

### 7. "They sang a song from home tonight" — at 8:30 in the morning
**Where:** `FaithArt.java:607+` (`maybeSong`: chance 0.15/0.22, no time-of-day gate, no fire gate).
**Evidence:** `D1 00:30 [social] They sang a song from home tonight, quietly at first, and then properly, as if the island could hear it too.` — elapsed 00:30 = island 08:30, 30 minutes after landfall, no fire in existence. The memory recorded is "We sang around the fire tonight." Dances have the same shape (a full-belly gate, no night gate).
**Fix:** gate songs/dances to night (island 18:00–06:00) and gate fire-lines on a lit fire.

### 8. Time-language templates that are wrong in any clock
**Evidence (all live lines):**
- `D8 02:00 [social] It took most of the afternoon to bury Frank properly.` — elapsed 02:00, island 10:00. Morning in both clocks.
- `D6 00:24 [craft] Daniel and Rosa spent the day on the raft and ruined half the logs.` — elapsed 00:24, island 08:24. "Spent the day" at 8:24 AM.
- `D2 20:11 [dialogue] Maya: "Home feels further every week, and closer too."` and `D2 23:44 [dialogue] Kevin: "Two fish! That is the best catch all week."` — "every week" / "all week" on day 2 (`Aliveness.java:1356, 1461` — no elapsed-time gate on week-language).
- `D2 00:00 [weather] No rain for weeks now, and the ground is starting to crack. A dry spell.` — fires the day a dry spell **starts** (`Macro.java:503–508`); the spell is 0 days old and the line claims weeks. (The wet-spell twin, "The rains have settled in — day after day of it," makes the same past-tense claim on day 1.)
**Fix:** gate "week" language on elapsed ≥ 7 days; spell lines should describe a spell beginning ("the rain has stopped — if this keeps up…"), not weeks already past; "spent the day"/"most of the afternoon" lines need a real time-of-day check.

### 9. Stale-number thoughts: Frank's pills
**Where:** `Thoughts.java:1093` — `supplyWorryName` returns `"metformin"` when `metforminPills <= 1`, **including 0**.
**Evidence (seed 20261127):**
- `D5 00:31 [health] Frank has taken his last metformin pill. From here on, his blood sugar is on its own.`
- `D5 11:17 [thought] I keep patting my pocket to check the pills are still there. They are. There's just not many of them.`
- `D7 15:58 [thought] One pill left. After that, my blood sugar is on its own, and I don't trust it.`
Two days after the last pill, Frank still thinks "one pill left" and that the pills "are still there." Same family: Kevin's inhaler line `Thoughts.java:1071` — `"Twenty-five puffs felt like a lot on the first day."` — is hardcoded regardless of puffs remaining.
**Fix:** the worry gate must exclude 0 (with a separate "out of pills" pool: "The pills are gone now…"), and any line asserting a count must read the live number.

### 10. The contest winner competes against himself
**Where:** `Play.java:481–510` (`contestLine`) — `who` lists **all** players including the winner.
**Evidence (seed 20261127):** `D6 02:11 [social] Kevin won the wrestling, though Kevin, Marcus, Grace and Sophie made him work for it.` The same template exists for race, swim, and shell-toss ("won the race down the beach, with [winner + others] close behind").
**Fix:** build `who` from the losers only.

### 11. A broken shin heals in two weeks
**Where:** `Agent.java:405–411` — splinted fracture severity −0.002/min = 2.88/day; severity 40 → ~14 days.
A real shin fracture needs 6–8 weeks, non-weight-bearing, even with a splint. Burns are the same shape: severity 50 at −0.003/min ≈ 12 days. (Sprains at −0.001/min ≈ 14 days for severity 20 is about right; cuts at ~3.5 days are fine.) The healed line will then claim a 2-week recovery for an injury a reader knows takes two months.
**Fix:** slow fracture knitting to ~6 weeks (and burn healing proportionally); the "has healed" line should name the time it took.

### 12. 87 body parts, but only a few of them matter
**Where:** `BodyPart.java:82` — 87 parts, every tooth included. Effects found: knees −0.05 forage/hunt (`Agent.java:1299`), glasses −0.10 forage (`Agent.java:1463`), lungs → oxygen penalty, intestines → nutrition factor, teeth never heal.
A gashed hand — the commonest injury in the runs (thorn cuts nearly every day, e.g. `Rosa gashed her left hand on a thorn. "Damn it."`) — slows nothing: the same hand fishes, climbs, builds, and weaves at full ability. A cut foot (`Kevin cut their foot on the reef… It bled into the water.`) doesn't slow walking or hunting. Eye/ear damage has no effect at all. The parts are numbers on a page, not a body.
**Fix:** hand injuries slow manual work (crafting, fishing, building); foot/leg injuries slow movement; eye injuries cut foraging/hunting. Extends the first audit's gap 1 (leg gate) to the rest of the body.

### 13. Pregnancy is narrated but not lived
**Where:** `Fertility.java:122–125` (stage 2 logs "She is showing, and moving more slowly"); `Agent.java:649` (`latePregnancy` only within 5 days of due).
For ~51 days of her third trimester Hannah does heavy work at full speed: `D2 02:49 [food] Hannah foraged in the jungle and returned with 4 meals of fruit.` / `D3 02:26 [food] Hannah hauled in 2 fish from the sea.` / `D5 13:14 [food] Hannah brought down a wild pig.` / `D2 00:32 [shelter] Hannah finished the lean-to` — while the sim itself says she is "moving more slowly." The late-pregnancy gate (no productive work) only engages in the last 5 days.
**Fix:** graded third-trimester limits from stage 2 — no hunting or heavy lifting, slower movement, more rest, and the stage lines should describe what she actually does.

### 14. Hannah brings down a wild pig — and nobody eats it
**Evidence (seed 20261127):** three pigs in 7 days — `D3 11:58 [food] Daniel caught a wild pig. There will be meat tonight.` / `D5 13:14 [food] Hannah brought down a wild pig. Meat tonight, for everyone.` / `D7 21:47 [food] Marcus caught a pig in the jungle. There will be meat tonight.` — and no butchering, no pork meal, no feast line ever follows. The 6-meal MEAT item (`Agent.java:1995`) goes into stores and is eaten silently as generic "meals." Separately: a 7-months-pregnant teacher bringing down a 100+ kg tusked wild pig with no weapon named, no struggle, no injury.
**Fix:** a butchering step with a log line and a real shared meal; pig hunting should need a spear and be dangerous for a lone hunter — let alone a pregnant one.

### 15. The stream makes the water crisis fake
**Where:** `WaterModel.java:48` — `streamFlow = 800` litres/day; 10 people need ~25–30 L/day.
The stream gives 25–40× what the camp drinks. The Day-1 UI panic ("0.1 gal") is about stored water only; nobody can ever actually run out while the stream flows — it only drops below 100 L/day after 5+ dry days (×0.85, then ×0.8). Meanwhile `resolveDrink` always finds water ("resolveDrink always finds water" — `Agent.java:628`), and drinking from the stream is a free +50 thirst. Water is the sim's first survival pressure and it never binds.
**Fix:** make the stream honestly scarce in dry spells (flow tied to recent rain, not a 800 L floor), or show stream state in the UI so "0.1 gal stored" isn't a false alarm. Longevity-adjacent: thirst never tests the year-20 gate.

### 16. Everyone hoards food against the law they just passed — and nobody ever notices
**Evidence (seed 20261127):** the D1 council agreed "anything set aside beyond what a person needs goes back to the camp" — then every single person builds a secret private store: `Frank tucked a meal away for later, where only he knows it is.` / `Hannah wrapped a meal in leaves and stashed it where only she would look.` / `Kevin saved a meal from the pot before anyone noticed, and hid it well.` / `Sophie tucked food away in a hollow log, for when the stores run low.` By D5–D7 every store is "full" (`Rosa has set aside all she needs for a few bad days. The private store is full.`). No discovery, no confrontation, no consequence; the rationing law is never mentioned again. (`Planning.stashMeal` runs for everyone; there is no discovery path.)
**Fix:** stash discovery (someone finds a hoard), a council reckoning, or drop the "goes back to the camp" line from the rationing decision.

### 17. Everything is built in a single work session
**Evidence (seed 20261127):** the raft is 4 stages, each one successful `BUILD_RAFT` resolve (chance 0.25 + skill) — Rosa starts `D1 00:01`, done `D1 13:27`, 13½ hours, by people with no tools (`Escape.java:636`, stages cost 14 wood / 14 fibre each). Three shelters finish within 2½ hours on day 2 (Hannah's lean-to 00:32, Frank's "proper shelter" 01:24, Sophie's 02:50). Frank weaves cloth from plant fibre in 45 minutes (`D1 00:45 [craft] Frank made cloth today, plain and strong.`). A real raft is days of work; a real shelter is a day; loom-less cloth is days.
**Fix:** multi-session builds with visible progress (the stage system exists — make each stage take several sessions), and multi-day crafts for cloth, rope, and tools.

### 18. Weather never changes what anyone does
**Where:** `Agent.java` — rain/storm appear only as small chance penalties (raft −0.15, fishing −0.08, fire −0.08) and the shelter need; no activity is ever barred, postponed, or redirected by weather.
People fish, forage, and build rafts through storms exactly as on calm days; nobody seeks shelter, nobody waits out rain. (The D2 storm, 14:00–16:00, produced no work lines at all for two hours — and the log never says why, so the reader can't tell whether the camp sheltered or the sim just went quiet.) The weather system itself is good (real storm/fire interaction, `Fire.hourlyFire`); the people just don't react to it.
**Fix:** a storm/rain branch in `decide()` — shelter, tend the fire, wait it out — with a log line saying so.

### 19. Two fires, one label
**Where:** campfire (`Island.fireLit`) vs signal fire (`Escape.signalFireLit`, `Escape.signalFuel`) are separate systems.
The log says `Tyler piled wood on the signal fire and fed the smoke.` (D2 23:51, D4 06:44, D5 23:04) while the daily summary says "No fire" and the UI shows one Fire line. The reader cannot tell there are two fires — "fed the smoke" of a fire the summary says doesn't exist. (The signal fire itself is coherent: 1.2 fuel/hour, storm-kill, its own out line.)
**Fix:** label them distinctly in the log and the UI ("signal fire" vs "cooking fire"), or fold the signal fire's state into the front-page fire line.

### 20. Small: the storm suffix contradicts itself
**Where:** `Phrasing.java` suffix pool — `if (sim.island.storm)` adds `"The storm was still out at sea."` The storm flag being on means the storm is overhead; the line says it hasn't arrived. One-line fix: use that suffix only when a storm is approaching, not during one.

---

## Top 3 recommendations for the deep pass

1. **Fix the clock and the voyage (gaps 1, 3).** These are the two things a reader trips over on every screen: times that contradict the words next to them, and a man at sea who is also in camp chatting, eating, and taking his pills. Displaying island time instead of elapsed minutes is a small change with a huge felt difference; gating every display system on "is this person actually here?" closes the voyage hole.
2. **Make the body and the numbers honest (gaps 11, 12, 13, 15).** A shin that heals in 2 weeks, hands that never slow work, a third trimester with no limits, and a stream that can never run dry — this is the "would make a real survivalist laugh" core, and it is all numbers, no new systems.
3. **Make events resolve (gaps 4, 5, 14, 16).** Dying mid-drink, a pig with no butchering, hoarding with no consequence, a council that meets before anyone has had breakfast — the sim starts stories it never finishes. The shared root cause for 4 and 5 is one ordering bug (energy before thirst) plus drink-resolves-at-end; fixing that ordering alone kills two of the most visible deaths.

## Belongs in the longevity pass (year-20 gate), not v1.8.11
- **Water over dry seasons:** the stream's 800 L/day floor means thirst never binds long-term; whether a dry season can actually threaten a year-2 colony is untested.
- **Forest vs firewood over years:** firewood gathering fells mature trees once fallen wood is gone, with a 10-tree floor — but saplings take 1–3 years to bear fruit, so a camp that burns its fruit trees for warmth is eating year 3 to survive year 1. Worth a multi-year probe.
- **First island birth and childhood:** no birth occurred in either run; `decideChild`/`tickInfant`/pair formation and whether the colony can actually grow are year-scale questions, untested here.
- **Fracture/sickness long-run lethality:** a 6-week shin (gap 11) changes year-1 survival odds; re-run the 10-seed balance after the healing change, since it moves the founder-survival numbers the longevity gate depends on.

## Overlap notes vs the first audit
- Gap 2 qualifies the first audit's uniqueness premise (0 dups holds only for full-line comparison; readers experience repeats).
- Gap 12 extends first-audit gap 1 (leg mobility gate) to hands/feet/eyes.
- Gap 9 is the same family as first-audit gap 10 (pronouns) but a different defect: stale numbers, not wrong pronouns.
- Gaps 4/5 share one root cause (energy-before-thirst ordering + drink-resolves-at-end); fixing it once closes both.
