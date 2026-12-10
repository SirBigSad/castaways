# Castaway Engine — API for the UI layer

Pure Java 17, zero dependencies, zero Android imports. Package
`com.castaway.sim.engine`. Compiles with plain `javac` and runs on any JVM.

```sh
# from ~/workspace/island-apk/sim
javac --release 17 -d <classes> $(find src -name '*.java')
java -cp <classes> com.castaway.sim.engine.SimTest [seed] [days]   # 30-day test
```

**File rule:** exactly one public top-level class per `.java` file, named
after the file. (The skeleton build's `javac` step failed on this before the
split — do not re-merge classes into shared files.)

## Concepts

- **Tick = 1 sim-minute.** Real time is 1:1: one real minute = one sim minute.
- **Sim minute 0 = 08:00 on day 1.** `Sim.elapsedMinutes` counts minutes since
  the start. `Sim.currentTimeMillis()` maps a sim minute onto a real epoch
  (start epoch + minutes × 60,000).
- **Deterministic given the seed.** All randomness flows through one seeded
  `Rng` (SplitMix64, state = one `long`, persisted in JSON). Same seed +
  same start epoch ⇒ byte-identical JSON after the same number of ticks
  (verified in testing).
- **No player actions.** The UI only reads state and advances time. There is
  no method that lets the user change the world.
- **The dead stay in the record.** A dead person's `alive` is `false`,
  `deathCause` / `deathMinute` / `deathNote` are set, and they remain in
  `Sim.people` forever (their page becomes a memorial).

## Entry point: `Sim`

```java
Sim sim = Sim.create(seed, startEpochMillis); // fresh world, 10 castaways
Sim sim = Sim.createDefault();                // random seed, starts now
Sim sim = Sim.loadFromFile(path);             // resume
sim.saveToFile(path);                         // persist (JSON, UTF-8)
String json = sim.toJson();
Sim sim = Sim.fromJson(json);
```

| Member | Meaning |
|---|---|
| `long seed`, `long startEpochMillis` | creation parameters (persisted) |
| `int loadedVersion` | save version the world was loaded from (v1.5 E1; `VERSION` for a fresh world) |
| `long elapsedMinutes` | sim minutes since start |
| `long lastSeenMinute` | sim minute the user last looked — **the UI sets this** when the user opens the app, then calls `summarizeSince(lastSeenMinute)`; update it to `elapsedMinutes` after showing the summary |
| `Rng rng` | seeded RNG (do not use directly; the engine owns it) |
| `Rng thoughtRng` | seeded RNG used only for thought generation (see `Mind`); the inner voice never draws from `rng` |
| `Rng dreamRng` | v1.4: seeded RNG used only for the consciousness systems (dreams, moral choices, surprises); the inner life never draws from `rng` or `thoughtRng` |
| `Rng mindRng` | v1.4: seeded RNG used only for the personality/memory systems (memory resurfacing, memory-driven comfort, attachment shifts) |
| `RelationshipStore relationships` | v1.4: pair texture, inner conflicts, own RNG stream (see below) |
| `int memoryComforts`, `int resurfaces` | v1.4: diagnostic counters (persisted) — how many memory-driven comforts fired, how many memories resurfaced |
| `List<Person> people` | all people ever (alive + dead + babies born on the island) |
| `Island island` | geography, resources, weather, structures, tools, food, fire |
| `List<Faction> factions` | factions, including inactive/broken ones (`active == false`) |
| `EventLog log` | the full event log, oldest first |
| `int nextPersonId`, `int nextFactionId` | id counters (persisted) |

### Time

```java
void advance(int minutes)   // run N ticks. FAST: 24h catch-up ≈ 2–9 ms on desktop
                            // JVM; a few seconds at most on a phone. minutes >= 0.
void tick()                 // one sim-minute
int dayNumber()             // 0-based day (day 1 = 0)
int hourOfDay()             // 0..23
boolean isNight()           // hour < 6 or >= 18
long currentTimeMillis()    // epoch millis for the current sim minute
long timeMillisForMinute(long minute)
```

Catch-up pattern on open: `sim.advance((int) ((nowMillis - sim.currentTimeMillis()) / 60000))`.

### Queries

```java
Person getPerson(int id)                 // null if no such id
List<Person> alivePeople()
int aliveCount()
int countAliveNear(Person self, Place place)
Person randomAliveOther(Person self)     // null if none
Person findStrugglingPerson(Person self) // withdrawing/grieving, same place, else null
Person findUncaredBaby()                // hungry/thirsty baby, else null
Person findMostInjured(Person self)     // worst health < 85, else null
Person findLearnerFor(Person teacher)   // someone they could teach, else null
boolean hasUndiscoveredPlace()
boolean needsMaintenance()              // any structure condition < 60
boolean hasTool(ToolType type)
int countTools(ToolType type)
boolean needsTool()                     // any useful tool type missing
boolean hasRawFish(long nowMinute)
double storedWaterLitres(long nowMinute)
FoodItem takeMeal(Person eater)         // removes one meal from stores, null if none
                                        // (never gives shellfish to Sophie)
String drinkStoredWater(double litres) // drinks stored water; returns where it came
                                        // from — "boiled" for boiled water, else the
                                        // source ("rain", "stream", "spring",
                                        // "salvage"); v1.5 M5: boiled first, then
                                        // rain, then the rest (v1.5 E3: was `void`)
String summarizeSince(long sinceMinute) // "While you were away" text — headline counts
                                        // with full text, the most important entries
                                        // from every category, and archived-day
                                        // summaries when the range reaches the
                                        // archive (v1.5 E4). `summarizeEntries(list)`
                                        // is the same surfacing over a caller-
                                        // supplied entry list, for the UI's own
                                        // away summary.
void die(Person p, DeathCause cause, String note) // engine use; UI must not call
void beginBirth(Person mother)          // engine use; UI must not call
void log(long minute, String category, int personId, String text)
```

## `Person` — one person

```java
int id; String firstName, lastName; String fullName();
int ageYears; int ageDays;              // ageDays counts up only for island-born babies (ageYears == 0)
boolean female;
String background;                      // e.g. "retired accountant"
String notes;                           // distinguishing facts
// Traits (from the spec)
boolean diabetic, asthmatic, smoker, shellfishAllergy, badKnees,
        needsGlasses, quickTemper, pregnant;
long dueMinute;                         // sim minute the baby is due (-1 if not pregnant)
int babyId;                             // -1 until their baby is born
int motherId;                           // -1, or the mother's id for island-born babies
// Personal supplies
int metforminPills, inhalerPuffs, cigarettes;
boolean hasEpiPen, hasGlasses;
Body body; Mind mind;
double[] skills;                        // indexed by Skill.ordinal(), 0..100
int[] skillAttempts;                    // attempts per skill (audit trail)
Map<Integer, Double> affinity, trust;   // vs other person ids, -100..+100
double affinityTo(int otherId); double trustTo(int otherId);
Activity activity; int activityMinutesLeft; int activityTargetId;
Place location; String activityDetail;  // plain words for the "right now" line
boolean alive; DeathCause deathCause; long deathMinute; String deathNote;
long lastAteMinute, lastDrankMinute, lastSleptMinute;
String worstConditionText();            // "healthy" or e.g. "infection (62%)"
```

Helpers: `skill(Skill s)`, `practice(Skill s, double gain)` (engine use only).

### `Body` — anatomy, vitals, needs, conditions

```java
double[] parts;                    // condition 0..100 per part, indexed by BodyPart.ordinal()
                                   // 100 = healthy. BodyPart.COUNT == 87 (incl. 32 teeth)
double partCondition(BodyPart part);
double overallHealth();            // 0..100, worst-part weighted
// Vitals
double coreTempC, heartRate, systolic, diastolic, bloodSugar, hydration,
       bloodOxygen, energy;
// Needs, 0..100 (100 = fully satisfied)
double hunger, thirst, sleep, warmth, shelter, safety, social, hygiene, comfort;
// Conditions
List<BodyCondition> conditions;
boolean hasCondition(ConditionType type);
BodyCondition getCondition(ConditionType type);
```

`BodyCondition`: `ConditionType type; BodyPart part` (null = whole-body);
`double severity` (0..100, higher is worse); `long onsetMinute`;
`boolean treated; String note`.

### `Mind` — personality, state, will to live

```java
// Big Five, 0..100
double openness, conscientiousness, extraversion, agreeableness, neuroticism;
// State, 0..100
double mood, stress, fear, hope, morale, homesickness, grief;
double willToLive;                 // 0..100. < 30 = withdrawing, < 15 = has given up
boolean isWithdrawing(); boolean hasGivenUp();
List<String> memories;             // plain-language recollections, capped at 200
List<Thought> thoughts;            // recent inner thoughts, newest last, capped at 50
long lastThoughtMinute;            // sim minute of the last thought (generation cooldown)
int despairStreak;                 // consecutive despair thoughts (deepens the will drop)
long lastComfortedMinute;          // sim minute someone last sat with this person
Map<String, Long> lastTriggerMinute; // last sim minute each thought trigger fired
```

### `Maturity` — PG to R (v1.1)

Static helpers in `Maturity.java`, all deterministic through `sim.rng`
(world RNG — maturity never touches `thoughtRng`). No new balance
numbers; it reuses the existing affinity, stress and health effects.

- `var(sim, lines...)` — pick one line from a pool (varied phrasing
  for swearing, pain, fear, grief, colds, toothache, withdrawal).
- `tensePair(sim, a, b)` — are these two primed to argue (hungry /
  thirsty / sleepless + stressed, short-tempered, on bad terms, or
  prickly)? `mostTenseOther(sim, p)` / `closestOther(sim, p)` pick the
  partner for a spontaneous argument / evening social.
- `argument(sim, a, b)` — a caused argument (food, fire, work, water),
  composed from cause × outburst × aftermath via the anti-repeat
  `unique()` helper (a composed line already in the log is re-rolled,
  up to 8 tries, so the same maturity line never repeats in a run).
  Cooldown: 2 days per person. Returns false if a cooldown blocks it.
  An argument that went badly can escalate: `fight(sim, a, b)` —
  escalation only, never involving a pregnant or weak person, never
  fatal, 14-day cooldown, affinity at or below −10, 30% chance.
- `apologize(sim, a, b)` — making up after a row (mutual affinity ≤ −5).
- `maybeIntimacy(sim, a, b)` — consensual adult intimacy, fade-to-black
  only (the log records that it happened and how they felt, never
  detail). Gates: both adults, mutual affinity ≥ 40, mutual trust ≥ 12,
  day 14+, 7-day cooldown, 35% chance from a friendly moment; sets
  `partnerId` on a first intimate moment. Jealousy: a partner has a
  50% chance to notice infidelity. Called from `Agent.resolveSocialize`
  and from `eveningCheck`.
- `eveningCheck(sim)` — once per day at 18:00 from `Sim.hourly()`,
  warm pairs may spend the night together.
- `burial(sim, dead)` — called from `Sim.die()`: the living bury the
  dead in their own words. `mourn(sim)` — once per day from
  `Sim.daily()`: the living mourn recent deaths (one mourning per
  death, guarded by `lastMourningMinute`).

New `Person` fields (persisted, defaulted on v1.0.0 saves — see below):
`partnerId` (−1), `lastArgumentMinute`, `lastFightMinute`,
`lastIntimacyMinute`, `lastMourningMinute` (all −100000 = long past).

Routing note (found in integration, 2026-11-27): `Agent.decide()`'s
work-options block absorbs nearly every daytime decision — the
needs-first returns (thirst, hunger, sleep, warmth, shelter, comfort,
baby care) fire before the social paths are ever reached, so the
`SOCIALIZE` / `ARGUE` paths in `decide()` almost never run natively.
Friction and romance therefore live where contact actually happens:
post-activity bonding in `Agent.resolveActivity` (25% chance, same
place — +1 affinity, or a short argument if the pair is tense and
both cooldowns are clear, 6% of those) and the 18:00 dusk check
(`Maturity.eveningCheck`), plus `resolveSocialize` itself when an
evening social does start. Any future social feature should hook
there, not into `decide()`'s tail.

### Thoughts

A `Thought` is one inner thought: `long minute`, `int personId`,
`String trigger` (`fear`, `doubt`, `attraction`, `resentment`, `hope`,
`homesickness`, `hunger`, `thirst`, `despair`, `answer`, `grief`,
`pregnancy`, `supplies`, `cold`, `lonely`, `success`, `reflection` —
v1.4: self-reflection, "who they are becoming", slow — days between),
`String text`
(first person, in-world, no meta language), `double willDelta` (the
will-to-live change applied when it was generated). Thoughts are
generated by `Thoughts.maybeThink(sim, person)` once per person per
sim-hour from `Sim.hourly()`, behind a global cooldown (10 h, 3 h
while will to live is low) and a per-trigger cooldown (3 h for despair
up to 5 days for doubt), plus a probability gate — about 0.6–1.0
thoughts per person per day. All thought randomness flows through
`Sim.thoughtRng`, a second seeded RNG that never touches the world
RNG, so thoughts never re-roll the world's luck; a despair thought
drops will to live by 1.0 (1.5 on a run of three or more), a hopeful
thought or the answering voice lifts it by 1.0–1.5. Thought entries
in the log use category `"thought"`.

### Deep minds (v1.4)

**Personality** (`Personality.java`, on `Mind.personality`) — the rest of
a person beyond the Big Five: values 0–100 (`family`, `faith`,
`loyalty`, `ambition`, `freedom`, `kindness`), `fears` / `desires` /
`regrets` / `habits` (plain words), coping styles 0–100 (`humor`,
`withdrawal`, `anger`, `caretaking`, `prayer`, `denial`), `attachment`
(`secure` / `anxious` / `avoidant` / `fearful`), and trauma `marks`
(weight fades ~0.4/day). Each cast member is seeded from their bio
(`Personality.forCastMember(id)`); island-born babies start blank.
`driftDaily(sim, person)` runs once a day from `Mind.dailyMemoryUpkeep`
and nudges the Big Five, the values and the attachment from what the
person has actually lived through (measured: max |Big Five drift| 5.7
over 180 days; Daniel and Tyler went avoidant → secure). Shown on the
person page ("Who they are").

**Memory** (`Memory.java`, `Mind.episodic`, capped) — episodic memories
with `text`, `kind` (`kindness_received`, `kindness_given`, `betrayal`,
`conflict`, `loss`, `joy`, `fear`, `discovery`, `repair`, `intimacy`,
`belonging`, `survival`, `regret`, `general`), `weight`, `minuteFormed`,
`people` involved, `vividness` (fades ~daily unless retold;
`retell()` restores it). Recorded with `Mind.rememberEvent(...)`
(which also mirrors into the plain `memories` list). Memories are READ
by decisions, not just displayed: `gratitudeTo(other)` /
`resentmentTo(other)` feed `helpScore(self, other)` (threshold 55 to
help, below 25 they refuse outright — `willHelp` / `willRefuse`, drawn
only on `mindRng`); `maybeResurface` (hourly, `mindRng`) retells a
memory in the log; `dailyMemoryUpkeep` fades them. Ordinary play now
writes kindness memories — `Agent.resolveComfort`, teaching, wound
treatment, shared last meals, surprise shares — so gratitude bonds
form on their own (measured: 267 KINDNESS_RECEIVED memories held and
47 gratitude bonds > 10 after 180 days). A withdrawing person may be
sat with *because* someone remembers being helped:
`Sim.memoryDrivenComfort` (hourly, 6-hour cooldown, counted in
`sim.memoryComforts`).

**Relationships with texture** (`Relationship.java`,
`RelationshipStore.java`, owned by `Sim.relationships`, own RNG stream
seeded from the world seed and persisted) — every directed pair holds
`trust`, `resentment`, `attraction`, `rivalry`, `gratitude`, `debt` and
`secretsKnown`/`secretsTold`, separately from the flat `affinity`/`trust`
maps, so two people can trust each other and still resent each other.
`helpProbability` / `forgiveProbability` / `confideProbability` /
`avoidProbability` / `shareProbability` / `spillProbability` read the
texture; the store's `helpBias` / `forgiveBias` / `confideBias` /
`avoidBias` / `shareBias` / `spillBias` accessors are what
`Agent.decide()` / `resolveSocialize()` roll against (comfort gate,
apology gate, evening/social avoidance, confidences, spilled secrets).
`noteSharedWork` / `noteArgument` / `noteFight` / `noteApology` /
`noteKindness` / `noteRescue` / `noteComfort` / `noteIntimacy` /
`noteJealousy` keep the texture in step with what happened (the
Maturity hooks call the argument/fight/apology/intimacy/jealousy ones;
the integration wired the rest into Agent/Sim/Surprise/MoralChoice).
`noteSecretShared` records the secret on the LISTENER's pair (the one
who learned it); `noteSecretSpilled` returns the first untold secret
and costs the spiller trust with the person talked about.
Seeding is lazy and idempotent (`ensureSeeded`); a v1.3.0 save with no
`relationships` key seeds from the loaded affinity/trust maps.

**Inner conflict** (`Conflict.java`, 2 per cast member, in the store) —
two competing pulls (`pullA` / `pullB`) and a `lean` (−100..+100) with
`tension` (0..100). Events move the lean via `deltaFor(conflictId,
event)` — e.g. `failed-physical-work`, `craving`, `treated-as-fragile`,
`asthma-scare`, `protected-baby`, `praised`, `success` / `failure` —
applied by `RelationshipStore.noteConflictEvent`, which the engine
calls from the natural sites (failed/succeeded strenuous work, Rosa
smoking and running out, late-pregnancy light work, teaching, baby
care, nightmares, waiting by the fire). When tension crosses 70 (1-day
cooldown per conflict) the conflict flares into a MIND log line in the
person's own words (`describe()`). `decisionModifier("A"|"B")`
(−0.5..+0.5) biases decisions: `Agent.decide()` scales physical-work
option weights by the summed work bias of the person's conflicts.
Shown on the person page ("Inner conflicts").

**Faction beliefs** (`Faction.Belief`: SHARING, SELF_RELIANCE, LOYALTY,
WORK_FIRST, CAUTION, BOLDNESS, CARE_FOR_WEAK) — every faction is seeded
with two beliefs of its own (deterministic from its id) plus the two
plain-word formation beliefs (LOYALTY, WORK_FIRST). The static
modifiers — `shareModifier` (±0.20), `riskModifier` (±0.25),
`careModifier` (+0.25/−0.10), `workModifier` (+0.10),
`loyaltyModifier` (+0.10, same faction only) — are read by
`shareBias` and by `Agent.decide()` (work-option weights, hunt/explore
risk). Shown on the faction page ("Shared beliefs").

**Dreams** (`Dream.java`, category `"dream"`, rendered italic like a
thought) — hourly from `Sim.hourly()` for each sleeping adult at night
(12%/hour, 20-hour cooldown, `dreamRng` only). The dream comes from
what the day left in them: a recent death, the baby, homesickness
(per-person home pools), low will (nightmares), a good day by a lit
fire, or the island/boat/sea. A nightmare costs a little hope, a good
dream gives a little back; nightmares also fire the `night-fear`
conflict event. Dreams live in the log only — no new per-person
storage. Measured: 3.5–4.3 dreams per person per week across seeds.
Shown on the person page ("Dreams", newest 6, deduped by text).

**Moral choices** (`MoralChoice.java`, category `"moral"`, first
person, rendered italic) — hourly from `Sim.hourly()`, at most one per
person per day (`dreamRng` only). Site 1, the last food: when food is
nearly gone and two people are hungry, the least hungry weighs sharing
the last meal against keeping it — and lives with the choice (sharing
writes a KINDNESS_RECEIVED memory; keeping writes a BETRAYAL one).
Site 2, help or walk past: a withdrawing/grieving person and the
nearest person who does not help easily — helping writes a kindness
memory, walking past writes a CONFLICT memory. Measured: 12–20 moral
entries per 30 days (site 1); site 2 needs will < 45 or grief > 40, so
it rarely arises in comfortable runs (verified staged, not live).

**Surprise** (`Surprise.java`) — one hook in `Agent.decide()`, after
the giving-up / withdrawal / childbirth / exhaustion gates and before
the needs chain, 0.6% per decision (`dreamRng` only). Five reasoned
out-of-character acts — the selfish person shares a meal, the brave
one freezes, the quiet one comforts a rival, the impatient one waits
by the fire, the fearful one volunteers — each logged in plain language
with the person's own words for why, each with real consequences.
Measured: 11–20 per 30 days across seeds (2.7–2.9 per week camp-wide
over 180 days).

**Reflection trigger** — see Thoughts above: `reflection` thoughts are
the person's self-reflection ("who they are becoming"), chosen from
what their history actually says (a skill learned, a despair climbed
out of, a death carried). Shown on the person page ("Reflections",
newest 6, deduped by text). Measured: ~0.7–0.8 per person per week.

**Routing note (v1.4 integration):** as with Maturity's routing note
above, the relationship/conflict systems hook where contact actually
happens — the comfort gate, post-activity bonding
(`noteSharedWork`), `resolveSocialize` (apology/confide/spill),
`resolveComfort`/`resolveTeach`/herb treatment, and the hourly/daily
Sim hooks — not into `decide()`'s tail, which the needs-first returns
never reach.

### Clothing, tools, fire & skills (v1.5: H4, H17, H18, H20, H21, H23)

**Clothing** (`Garment.java`, `Clothing.java`, on `Person.garments`) —
garments as items with condition 0..100 and dirt 0..100, per-kind warmth /
rain / sun / insect values. `Clothing.warmthBonus` (0..20) feeds the
warmth target in `Agent.decayNeeds`; rain protection blunts the rain
penalty; sun protection scales the hourly sunburn chance; insect
protection eases sleep outdoors at night. Garments wear hourly (0.012/hr
dry, more when strenuous or raining), soil, and get rinsed by rain and by
swimming (`washOnSwim`); at 0 a garment is gone, and losing the last
covering for a slot is logged as a modesty moment. The cast arrives
dressed (`seedArrivalOutfit`, per-person; a dress covers upper and lower).
`MAKE_CLOTHES` weaves the most-needed garment from 4 fibre (practises
knot-tying). `Clothing.outfitSummary(p)` is the plain-language line for
the person page ("wearing a shirt and trousers, both worn thin").
v1.4.0 saves (no "garments" key) seed the arrival outfit on load.

**Tool wear and repair** (`ToolWear.java`) — tools wear with use
(fishing line 1.0/trip, spear 2/hunt, basket 0.5, sharp stone 1, rope 1,
torch 0.5; hooks in the `Agent` resolve methods), degrade below usability
at condition ≤ 10 (`Sim.hasTool` already treats those as unusable), and
bottom out at 5 — broken, never destroyed. MAINTAIN repairs structures
as before and now also the most worn tool (+15, practises tool-making);
the decide option fires when a structure needs it OR any tool is broken
(`hasBrokenTool`). Threshold crossings log once each (wearing out / bad
shape / broke / patched up). `describeTools(sim)` is the camp-page line.

**Fire as a mechanic** (`Fire.java`, on `Island.fireFuel` /
`fireIntensity`) — intensity drifts toward the fuel level each tick (a
starving fire burns low), and gates cooking (`cookingPower`: embers < 0.30
cook nothing, < 0.60 cook half), warmth (`warmthFactor`, scales the old
flat +25 at the beach), and water-boiling (`boilsWater`, intensity ≥ 40 —
a lit-but-low fire no longer purifies stream water). Wind and rain
multiply the fuel burn (`burnMultiplier`: 1 + wind/60 + rain×0.12);
heavy rain drags intensity down hourly and a storm kills the fire outright
(5%/hour in driving rain, same hope/morale hit as a burnout). A roaring
fire (≥ 60) in dry wind (≥ 20 km/h, no rain, humidity < 85) can spread
(~0.04%/hour at intensity 70 in a 30 km/h wind): to a beach structure
(65% of spreads — a shelter can burn to the ground) or into the jungle
(firewood −15); a spread spends 35 intensity so it cannot chain.
`fireSummary(sim)` is the front-page line ("a roaring fire" / "dying
embers"). `Island.lastFireRoarMinute` (persisted) puts the "burning
strong" log line on a 5-day cooldown.

**Skills** (`Skills.java`) — see the `Skill` note above for decay.
New `Person` fields (persisted, defaulted on older saves):
`garments` (list; absent = arrival outfit seeded),
`skillLastPracticedMinute` (per skill; absent = −1 = never practised =
no decay). Probe: `sim/test/.../ProbeV15ClothingFireSkills.java`
(staged + 60-day live + migration; all checks pass).

**Macro — sun, sky, catastrophe (v1.5: X1–X6)**

**The sun and UV** (`Macro.java`, on `Sim.macro`) — UV is a real variable,
not a dice roll: `uvIndex(sim)` = 11 × solar-elevation sine × seasonal
(1 ± 0.25) × cloud factor, clamped 0–12 (+1.5 during a flare). It replaces
the old random hourly sunburn roll in `Sim.hourly()`: sunburn chance per
hour ≈ 0.0006 × (uv/5) × (1 − clothing sun protection); existing sunburn
deepens at UV ≥ 8; strong sun costs extra thirst (sweating, −0.5/hr,
−1.0/hr at UV ≥ 10). Solar flares (~once per 80 days, hourly p=0.0005)
and sunspots (`solarActivity` 5–95, drifting daily, logged above 70) are
background only — a log line, a brighter sky, a UV spike; a flare changes
nothing on the island, there is no electronics to fry. `uvSummary(sim)`
is the front-page line ("UV 8 — high.").

**Stars and the night sky** (`Macro.java`) — background: constellations
by season quarter (Southern Cross, Scorpius, Orion…), the Milky Way, and
shooting stars; once a night at 21:00 on clear nights, a 30% chance of a
log line — a constellation, time told by the stars ("By the Southern
Cross it was past midnight…"), or meaning made of them. Meteor showers
(daily p=0.008, ~once per 125 days) last 1–3 nights. `nightSkySummary`
and `skySummary` are the front-page lines.

**Earthquakes** (`Macro.java`) — background force with real consequences:
daily p=0.001 (~once per 2.7 years), magnitude 4.0–7.8. Under 5: a log
line only. 5–6: structures −10..−25 condition, the spring drops 100 L
and runs cloudy. 6+: structures −25..−55, the spring drops 200 L, 1–2
adults hurt (usually a bruise, 30% a fracture), the weakest shelter
collapses, the beach changes, aftershocks for 1–3 days. 7+: a 15% chance
someone dies crushed by a shelter and a 25% chance a tsunami follows.
Big quakes raise volcano unrest (+8, +20 at 6+).

**Tsunamis** (`Macro.java`) — background force with real consequences,
daily p=0.0004 (~once per 6.8 years): the single most catastrophic thing
that can happen, precisely because it almost never happens. Beach
structures take 90–140 damage (a full-condition structure is destroyed
about 4 times in 5); the fire is drowned; food stores fall to 30%; fish
−50%, shellfish +30%; people on the beach are bruised or run for high
ground, and a weak person alone at the beach has a 50% chance of
drowning (deaths capped at 2). People elsewhere are untouched (hope −8,
morale −5). Two log lines: the sea pulling back, then the wall of water.

**Climate patterns** (`Macro.java`) — background: each year rolls a
wet/normal/dry regime (−1/0/+1, Markov 60% keep, strength 0.7–1.3,
logged at the year start) with multi-week wet and dry spells inside the
year (start ~6%/day when none is running, 7–21 days; wet 60% of spells,
dry 30% in dry years). The shared accessors `Macro.rainMultiplier(sim)`
(wet 1.6×, dry 0.5×, × strength, × spell 1.25/0.75) and
`Macro.tempDelta(sim)` (dry +1.0°C, wet −0.5°C, spells ±0.3) feed
`Sim.updateWeather()` — the same numbers the island-systems weather
regimes read, so there is one climate, not two. `climateSummary(sim)` is
the front-page line. `Climate.java` (gap L3, climate drift over
decades) is a parallel system with its own
`Climate.rainMultiplier` / `Climate.tempOffset`; the v1.5 integration
pass confirmed the two are NOT double-counting the same phenomenon —
they stack as four distinct timescales in `updateWeather()`: Macro year
regime (rain 0.26–2.6× incl. spell/strength, temp −0.8..+1.3 °C),
Climate decade drift (rain 0.65–1.35×, temp ±2.5 °C), Seasons annual
cycle (rain 0.5–1.3×, temp −1..+2.5 °C), WeatherSystems week regime
(rain 0.3–1.5×). Rain chance = base 0.10–0.23 × all four, capped 0.45.
Measured after storm rain was scaled by the Macro multiplier (clamped
0.5–1.6, v1.5 integration): wet year 8,465 mm / 1,495 rain-hours vs dry
year 1,423 mm / 552 rain-hours over 120 days (ProbeV15Macro X5) — the
regimes now separate cleanly.

**Volcanoes — DECIDED** (`Macro.java`) — the island is a dormant-volcano
island: a tropical Pacific island built by an old cone, quiet for longer
than anyone alive remembers; the high ground inland is the old crater
rim, the hilltop is part of it. `volcanoUnrest` 0–100 mean-reverts toward
15, jumps after big quakes; rumbles are logged above 60 (7-day
cooldown); eruption daily p = 0.00002 + (unrest/100) × 0.0006 (~once in
25 years at baseline). An eruption brings 2–7 days of ash: fruit −40%,
herbs −30%, firewood −10%, 2 people fall ill breathing ash, hope and
morale drop, unrest resets to 10. `volcanoSummary(sim)` is the front-page
line ("The old volcano sleeps above the jungle.").

**Persistence** — `Sim` persists `macro` as one JSON object
(`"macro"` key; tolerant defaults — a v1.4.0 save with no `"macro"` key
loads as regime 0/normal, unrest 15, zero counts). Hooks in `Sim.java`
(each marked `// v1.5 <gap-id>:`): `Macro.tickHourly` in `hourly()`,
`Macro.tickDaily` in `daily()`, the weather terms in `updateWeather()`,
and `summarizeSince` counts macro events ("N island-shaking event(s).").
Probe: `sim/test/.../ProbeV15Macro.java` (staged + 60-day live +
migration; all checks pass).

### `Types` — enums

- `Skill` (16): FISHING, FORAGING, FIRE_MAKING, SHELTER_BUILDING, COOKING,
  WATER_FINDING, TOOL_MAKING, HUNTING, HEALING, PLANT_KNOWLEDGE, SWIMMING,
  CLIMBING, KNOT_TYING, PRESERVING, LEADERSHIP, TEACHING. All start at 0
  except Grace's PLANT_KNOWLEDGE = 8 (book theory). Skills grow only by
  doing; v1.5 H17: they also fade slowly with disuse (0.05/day after 14
  idle days, never below 0, never for a skill with no recorded practice —
  see `Skills.dailyDecay`). `Person.practice(s, gain, minute)` records
  when a skill was last practised; the two-argument form keeps the old
  behaviour. SWIMMING grows from the H6 wash activity, PRESERVING from
  drying and salting food (I11 landed in v1.5; the cooking wire was
  deliberately retired — cooking no longer grows PRESERVING).
- `Place` (8): BEACH, JUNGLE, STREAM, SPRING, CAVE, HILLTOP, CLIFFS, COVE.
- `Resource` (9): FRESH_WATER, FISH, FRUIT, FIREWOOD, STONE, CLAY, HERBS,
  FIBRE, SHELLFISH.
- `Wildlife` (6): BIRDS, CRABS, FISH, PIGS, SNAKES, INSECTS.
- `ConditionType` (26): CUT, BRUISE, SPRAIN, FRACTURE, BURN, SUNBURN,
  BLISTER, INFECTION, FEVER, FOOD_POISONING, DEHYDRATION, STARVATION,
  HYPOTHERMIA, HEATSTROKE, BITE, TOOTHACHE, ILLNESS, EXHAUSTION,
  NICOTINE_WITHDRAWAL, ASTHMA_ATTACK, ALLERGIC_REACTION, DIABETIC_CRISIS,
  CHILDBIRTH, GRIEF, WITHDRAWAL.
- `Activity` (33): IDLE, REST, SLEEP, EAT, DRINK, FORAGE, FISH,
  COLLECT_WATER, COLLECT_FIREWOOD, MAKE_FIRE, TEND_FIRE, BUILD_SHELTER, COOK,
  EXPLORE, HUNT, GATHER_HERBS, MAKE_TOOL, MAINTAIN, SOCIALIZE, COMFORT,
  ARGUE, SWIM, CLIMB, CARE_FOR_BABY, GIVE_BIRTH, WITHDRAWN, TEACH, LEAD,
  BUILD_COLLECTOR, DIG_LATRINE, TEND_WOUND, TREAT_TOOTH, MAKE_CLOTHES
  (v1.5 H4: weave a garment from fibre).
- `DeathCause` (12): DEHYDRATION, STARVATION, INFECTION, INJURY, ILLNESS,
  EXPOSURE, DROWNING, CHILDBIRTH, GIVING_UP, DIABETIC_CRISIS, ASTHMA,
  ALLERGIC_REACTION.
- `FoodKind`: FRUIT, FISH_RAW, FISH_COOKED, SHELLFISH, CRAB, MEAT, HERBS,
  SALVAGE_FOOD, SALVAGE_WATER.
- `StructureType`: SHELTER, FIRE_PIT, WATER_COLLECTOR, TRAP, DRYING_RACK, LEAN_TO.
- `ToolType`: SHARP_STONE, WOODEN_SPEAR, FISHING_LINE, BASKET, ROPE, CLUB,
  DIGGING_STICK, TORCH.

### `BodyPart` — 87 parts

Enum with `displayName` and `category` (`head`, `torso`, `arm`, `leg`,
`finger`, `toe`, `tooth`). `BodyPart.ALL` is the full list in stable
(ordinal) order; `BodyPart.COUNT == 87`. Includes head, brain, eyes, ears,
nose, mouth, tongue, neck, chest, abdomen, heart, lungs, liver, stomach,
intestines, kidneys, bladder, skin, spine, pelvis, arms/forearms/hands,
10 fingers, thighs/shins/feet, 10 toes, and **32 individually tracked teeth**
(`TOOTH_U_R_WISDOM` … `TOOTH_L_R_WISDOM`).

## `Island`

```java
boolean[] discovered; long[] discoveredMinute;   // indexed by Place.ordinal()
boolean isDiscovered(Place p);
double[] resources;                              // indexed by Resource.ordinal()
double resource(Resource r); void addResource(Resource r, double delta);
double[] wildlife;                               // indexed by Wildlife.ordinal()
double wildlife(Wildlife w);
// Weather (current)
double tempC, humidity, windKmh, rainMmPerHour, seasonDay; boolean storm;
// Fire
boolean fireLit; double fireFuel; double fireIntensity; // fuel 0..100
List<Structure> structures; List<Tool> tools; List<FoodItem> foodStores;
int salvageMealsLeft; double salvageWaterLitresLeft;    // wreck salvage on the beach
boolean hasShelter(); boolean hasFirePit();
double totalMeals(long nowMinute);               // unspoiled meals in store
double storedWaterLitres(long nowMinute);
```

`Structure`: `StructureType type; Place place; double condition` (0..100);
`long builtMinute; String description`.
`Tool`: `ToolType type; double condition; int ownerId` (-1 = shared camp tool);
`String description`.
`FoodItem`: `FoodKind kind; double meals; long expiryMinute`
(`Long.MAX_VALUE` = does not spoil); `double litres` (for SALVAGE_WATER);
`boolean isSpoiled(long nowMinute)`.

## `Faction`

```java
int id; String name; List<Integer> memberIds;     // person ids
List<String> beliefs;                            // plain words
Map<Integer, String> tensions;                   // other faction id -> description
long formedMinute; int mergedIntoId;             // -1 if never merged
boolean active;                                  // false once it has fallen apart
```

Factions form when 3+ living people share mutual affinity ≥ 30; members
drift away when their affinity to every other member drops to ≤ 0, and a
faction dissolves below 3 members.

## `EventLog`

```java
List<Entry> entries(); int size();
List<Entry> since(long minute);                   // entries from a minute onwards
List<Entry> between(long fromMinute, long toMinute);
int archivedCount(); int totalEntryCount();       // v1.5 L4: archive + whole history
void compactOld(long cutoffMinute);               // v1.5 L4: fold old entries into the archive
LogArchive archive;                               // v1.5 L4: one compact summary per old day
```

`Entry`: `long minute` (sim minute, ≥ 0, non-decreasing); `String category`
(`birth`, `death`, `health`, `food`, `water`, `fire`, `shelter`, `weather`,
`discovery`, `social`, `faction`, `mind`, `skill`, `craft`, `daily`,
`thought` — a private inner thought, rendered distinctly in the UI);
`int personId` (-1 = nobody in particular); `String text` (plain language,
in-world voice). Use `sim.timeMillisForMinute(entry.minute)` for a real
timestamp. A 30-day run produces ~150–300 non-thought entries plus
~200–300 thought entries; a 180-day run ~770 non-thought entries.

**v1.5 L4 — the log archive.** Full text is kept for the recent 90 days
and forever for permanent-record categories (`death`, `birth`,
`milestone`, `faction`, `discovery`); older everyday entries are folded
once a day into `LogArchive` — one `DaySummary` per day with per-category
counts and up to 3 representative texts — so a 10-year run stays bounded
in memory and in the save file. The archive survives save/load under the
`logArchive` key (a v1.0.0–v1.4.0 save has none and loads with an empty
archive). The UI reads it through `log.archive.days()` /
`betweenDays(fromDay, toDay)`; `DaySummary.render()` is the one-line
form for the away summary. `log.size()` counts full-text entries only;
`totalEntryCount()` is the whole history.

## Persistence (JSON)

Everything serializes through `toJson()` / `fromJson(Map)` on `Sim`,
`Person`, `Body`, `Mind`, `Island`, `Faction`, `EventLog` (hand-rolled
`Json` helper — no library). `Sim.toJson()` includes: version, seed,
start epoch, elapsed minutes, `lastSeenMinute`, RNG state (world and
thought RNGs), id counters, people, island, factions, full log, log
archive.
**Save versions (v1.5 E1):** `version` is now read, not just written.
`Sim.VERSION` is 2 for v1.5 (1 = v1.0.0–v1.4.0). `SaveMigrator.migrate`
runs at the top of `Sim.fromJsonMap` and fills in every key an older
version may lack — RNG stream states, v1.4 relationships, v1.5 system
keys, per-person thought/maturity/life-cycle keys, and an empty
`logArchive` — so v1.0.0–v1.4.0 saves load explicitly, not merely by
tolerant defaults. Two keys are deliberately left absent by the
migrator because their absence is meaningful: `garments` (seeds the
arrival outfit) and `mind.personality` (re-seeded from the cast bio).
`Sim.loadedVersion` records the version a save arrived as. A save from
a newer version than the build loads tolerantly (unknown keys ignored).
**v1.0.0 saves load cleanly**: a v1.0.0 save has no thought data
(`thoughts`, `lastThoughtMinute`, `despairStreak`,
`lastComfortedMinute`, `lastTriggerMinute`, `thoughtRngState`) — all
default to an empty thought history, and the person starts thinking
from the next hour — and no maturity data (`partnerId`,
`lastArgumentMinute`, `lastFightMinute`, `lastIntimacyMinute`,
`lastMourningMinute`) — all default to no partner and cooldowns long
past, so arguments, fights, intimacy and mourning behave as if the
run had just started socially. Round-trip verified: elapsed minutes,
people, alive flags, log size and RNG state are identical after
save → load, and the reloaded world keeps advancing.

## The cast (starting state)

| # | Person | Notes |
|---|---|---|
| 0 | Frank Delgado, 63, M | retired accountant; bad knees; type 2 diabetes, 4 metformin pills |
| 1 | Maya Thompson, 19, F | fast-food worker; phone died day one |
| 2 | Hannah Brooks, 29, F | **7 months pregnant** (due ~day 56 ± 7); teacher |
| 3 | Kevin Osei, 34, M | rideshare driver; asthma, inhaler 25 puffs |
| 4 | Rosa Jimenez, 45, F | hairdresser; smoker, 3 cigarettes |
| 5 | Daniel Park, 27, M | software developer; learns fast (×1.3 skill gain) |
| 6 | Grace Whitfield, 58, F | retired librarian; needs reading glasses; PLANT_KNOWLEDGE 8 (book theory) |
| 7 | Tyler Nguyen, 23, M | barista |
| 8 | Marcus Webb, 38, M | forklift operator; quick temper when hungry |
| 9 | Sophie Laurent, 31, F | wedding photographer; shellfish allergy, 1 EpiPen (never eats shellfish) |

Starting needs ~65–85 (tired, thirsty, shaken, not yet in danger). Starting
affinities are small and seeded (−5..+12, a few warmer pairs). Salvage on the
beach: 6 packaged meals, 4 litres of water.

## v1.5 — total simulation (what landed)

Save version is now 2 (`Sim.VERSION`). A v1.4.0-format save (all v1.5
keys stripped) and a v1.0.0-format save both load cleanly with tolerant
defaults and advance a day (`SaveMigrator`, `ProbeV15Engineering` E1,
`LifeCycleProbe` part F). All 60 gaps from `AUDIT-v1.5.md` are
implemented except the 4 the re-audit closed (L6 memories, L7
personality, H16 dreams, self-reflection/moral reasoning — already
complete in v1.4, not rebuilt) plus the re-audit follow-ups A (values
wiring), B (inner growth), C (willRefuse/shareBias live). New systems,
by class:

- **Life-cycle** (`Aging`, `Development`, `Fertility`, `Calendar`): age
  caps per body part (healing restores up to the cap, never past it —
  Frank's shin caps at 70, eyes at 80 at age 65, 400-day probe);
  babies grow through infant → toddler → child → teenager → adult with
  milestones (first steps, crawl, first words); fertility cycles and
  conception (~22% in the fertile window, ~0% outside); a 365-day
  calendar with named months/seasons, arrival and death anniversaries.
  UI: `Calendar.todaySummary(sim)` on the front page.
- **Water & disease** (`WaterModel`, `Disease`, `Sanitation`,
  `Spoilage`): stream/spring/rain/salvage water with quality, flow and
  dry days; rain collectors; boiled-first drinking order
  (`drinkStoredWater` returns the source, was `void`); latrines and
  camp contamination; food spoilage with mould; infections from bad
  water/food/insects/corpses plus person-to-person contagion, with
  recovery and immunity. UI: `WaterModel.summary(sim)`,
  `Sanitation.summary()`, manifested infections listed on the front page
  and the person page.
- **Body & care** (`WoundCare`, `Blood`, `Pain`, `Dental`,
  `PartHealing`, `InjuryEvents`, `Organs`, `ImmuneSystem`): wound
  cleaning/bandaging/splinting, bleeding and blood volume, pain that
  blocks work, tooth decay/loss, part healing capped by age, injury
  events (fractures, burns, sprains, drowning, exhaustion, grief,
  shellfish allergy with one EpiPen), organs with distinct failure
  causes, immune strength and acquired immunities. UI: pain and immune
  strength on the person page.
- **Clothing / tools / fire / skills** (`Garment`, `Clothing`,
  `ToolWear`, `Fire`, `Skills`): arrival outfits that wear, tear and
  protect (warmth/rain/sun/insects), weaving replacement clothes from
  fibre; tool wear, breakage and repair; fire intensity (embers →
  roaring) driving cooking power, fuel burn by wind/rain/storm, fire
  spread; 16 skills that grow only by doing and fade after 14 idle
  days. UI: `Clothing.outfitSummary(p)`,
  `ToolWear.describeTools(sim)`, `Fire.fireSummary(sim)`.
- **Island systems** (`Insects`, `Forest`, `Soil`, `Tides`, `Moon`,
  `Seasons`, `WeatherSystems`, `Ocean`, `Erosion`, `Decomposition`,
  `WildlifePopulations`, `FoodLocation`, `SaltAndPreserving`,
  `Climate`): mosquito bites and insect infections; per-tree fruit
  ripening and firewood; soil quality and depletion; tides (shellfish
  1.8× at low tide, 0.2× at high); moon phases and night light; seasons
  (wet 1.3× rain/fruit, dry 0.5×/0.6×); week-scale weather regimes;
  ocean swell/current and swim risk; cliff erosion and collapse; graves
  that rot to skeleton with ground contamination; wildlife populations
  with a real extinction floor (pigs, see above); food caches away from
  camp; salt making and drying/salting preservation; decade climate
  drift. UI: `Tides.summary`, `Moon.summary`, `Seasons.summary`,
  `Ocean.summary`, `Climate.summary`, `FoodLocation.summary`,
  `Decomposition.graveDescription` (graves section on the camp page,
  grave line on memorial pages).
- **Macro** (`Macro`): sun/UV (noon summer 12.0, storm 2.1, sunburns),
  stars and night sky (constellations, meteor showers), earthquakes
  (~1/1000 days, can destroy structures and shift the spring),
  tsunamis (~1/2500 days, stores fall to 30%, beach people may drown),
  climate years (wet/normal/dry regimes — wet 8,465 mm vs dry 1,423 mm
  over 120 days after the v1.5 storm-scaling fix), and the DECIDED
  dormant-volcano island (unrest mean ~15, eruption ~once/25 years,
  2–7 ash days, fruit −40%). UI: `Macro.uvSummary`,
  `Macro.climateSummary`, `Macro.volcanoSummary` on the front page.
- **Social & long-term** (`Planning`, `FactionLife`, `Morale`,
  `DarkDeeds`, `ValuesWiring`, `InnerGrowth`): personal food reserves
  with seasonal targets; factions that recruit, merge, split and carry
  tensions and shared beliefs; hope/morale drift (good week 50→70,
  bad week 50→27); homesickness that falls for rooted people and rises
  for lonely ones; lying, theft, weapons, murder (with grief and
  standing consequences); values that change decisions (family,
  loyalty, anxiety/avoidance); inner growth (marks, regrets, habits).
  UI: `Planning.describeStores(sim, p)` on the person page; merged-into
  line on faction pages.
- **Engineering** (`LogArchive`, `SaveMigrator`): log archiving — a
  10-year run compacts 146,126 entries to 3,726 live + 142,400 archived
  in ~1.67 MB (a full log would be ~16 MB); permanent record (births,
  deaths) never archived; save version 2 with tolerant migration;
  real-time 1-minute ticking exact.

Integration balance decisions (v1.5, measured on the final tree,
10 seeds × 30/60/365 days): contagion spread halved (0.003→0.0015/day,
0.008→0.004/night) and illness severity growth 0.20→0.12/hr under
health 60; wound-infection growth slowed; Sophie's post-EpiPen
shellfish exposure cut (camp learns); affair chance 0.05→0.12 (jealousy
still ~never fires — it needs an affair *and* a notice roll);
forage success 0.20→0.28, fishing 0.15→0.20, forage yield 1–2→1–3
meals (the v1.5 forest/fish/cache/spoilage gates layered on the v1.1
rates starved camps through the dry season — seed 3 wiped day 242
before this fix); hungry people try MAKE_FIRE when firewood ≥ 20
(30% chance) instead of the camp starting with the fire lit — fire
must still be earned; desperate-needs override lets withdrawn people
eat/drink. Final sweep: 10/10 alive at 30 days on all 10 seeds, 9–11
at 60 days, 5–8 at 365 days, no wipe; deaths spread across INFECTION
(2–4/seed), ASTHMA (~1), ALLERGIC (0–1), CHILDBIRTH (rare).

## Behaviour the UI can rely on

- Needs decay in real time; thirst matters first, then hunger, sleep, warmth.
- Activities take minutes to hours; a person's `activity` / `activityDetail`
  / `location` is the live "what they're doing now" line.
- Fire goes out when fuel hits 0 and must be remade from nothing; firewood
  and tending keep it alive.
- Food stores spoil (fish 1 day raw / 2 days cooked, fruit 3 days); spoiled
  food is removed hourly.
- Wildlife and fruit regrow. Pigs have a real extinction floor in v1.5
  (I9, `WildlifePopulations`): births need a breeding pair — a pig
  population with no females declines and never recovers (probe: 4 → 3
  over 30 days, no births). The old scalar `regrowWildlife()` (+0.5/day
  unconditional, which made extinction impossible) is deleted, and
  hunting still only succeeds while more than 2 pigs remain. Fruit
  regrows per tree (ripening rate × season × rain × soil), and trees
  bear only after a year; saplings the camp plants bear nothing until
  then.
- Will to live falls with hunger, thirst, grief and hopelessness; a person
  below 30 withdraws (stops seeking food/company), below 15 stops trying.
  Others may comfort them (raises will) or not notice in time. A person
  who has given up for 3+ days while their health fails can die of giving up.
  v1.5 integration: desperate needs override withdrawal for eating and
  drinking only — hunger < 25 with food reachable, or thirst < 25 with
  water stored, lets the person eat/drink despite withdrawal (withdrawal
  still blocks work and socialising). A motherless baby is fed from camp
  stores by any adult (one meal/day); the death note reads "without
  enough to eat".
- Deaths are realistic only; each death is logged plainly with behaviour and
  state only — no graphic detail. The dead are remembered by the living
  (grief, will-to-live drop, memories).
- Childbirth happens at `dueMinute` (labour ~6 h). Outcome: ~5% maternal
  complication risk (higher if weak/hungry, lower with a skilled helper),
  ~88% infant survival. A surviving baby joins `people` as a new `Person`
  (`ageYears == 0`, `motherId` set, breastfed by the mother while she lives).

## What the engine does NOT do

- No Android imports, no UI, no notifications, no foreground-service code —
  that is the shell's job. The shell must call `advance()` for elapsed
  wall-clock time on open (and/or tick from a service) and persist with
  `saveToFile()` regularly; the engine never touches the clock or disk
  itself except through those explicit calls.
- No player influence: there is deliberately no API to give food, heal
  someone, or change the weather.

## v1.6 — The small world (group 4)

Individuals, not counts — only where a person could plausibly notice an
individual; populations everywhere else. `SmallWorld` (`Sim.smallWorld`,
`"smallWorld"` key in the save, tolerant defaults — a v1.5 save loads
with seeded colonies/fish and pigs seeded from the structure on the
first day).

- **Named pigs** — the pig population is ~12 animals, so each pig is an
  individual (`SmallWorld.Pig`: name, sex, age in days, who named it).
  The population structure stays authoritative for counts; the
  individuals reconcile to it daily (`syncPigsFromStructure`, from
  `WildlifePopulations.tickDaily`), so the individual list and the
  population total never drift. A hunt takes a real pig (`takePig`, via
  `WildlifePopulations.take` — males first, never the last breeding
  pair); a named pig hunted or dead is logged by name. Pigs are named
  rarely and fed rarely (one fruit meal) — feeding only when the camp
  holds surplus (more than one meal per person alive), so a fed
  pig never takes the last meals. UI: `SmallWorld.summary(sim)`
  lists named pigs.
- **Individual trees** — `Forest.Tree` gains a name ("Maya's mango"),
  planter id/minute, and a visible growth stage (`stageName`: sapling →
  young → bearing → old → dead). Firewood gathering cuts an anonymous
  tree while one stands; a planted tree outliving its planter is logged
  once. `Forest.summary()` lists named living trees with stages.
- **Ant colonies** — 3–4 named colonies with a place and a size (a count,
  never ant objects). They steal at most one meal a day from the stores
  — only from surplus (more than one meal per person alive), never
  the last meals — bite a sleeper at night, and move — smoke drives them
  out of camp, no fire and food in camp draws them back in.
- **RNG** — all SmallWorld draws run on a separate seeded stream,
  `Sim.smallWorldRng` (persisted as `smallWorldRngState`), so the
  small world never re-rolls the world's luck; the world RNG stream
  stays identical to a world without this group. (The first cut drew
  on `sim.rng` and tipped the v1.5 Macro probe's sunburn check; the
  separate stream fixed it.)
- **Balance note** — the ungated food drains starved a baby in the
  LifeCycleProbe scenario (fixed by the surplus gate above); the
  surplus-gated drains cost the camp almost nothing. Ant-bite stacking
  is capped at severity 20 so my bites alone can never push a wound
  into the infectable range. 7-seed 310-day sweep: 5.43 alive mean vs
  5.71 with no small world. LifeCycleProbe part A (birthday count) is
  fate-sensitive and does not pass on the v1.6 tree with or without
  this group — see BUILD-LOG.md.
- **Notable fish** — at most 3, one per area ("the big one off the reef",
  catchable; "the big one in the cove pool", seen and never caught). A
  notable fish is one of the counted fish, never an extra — catching it
  is part of an ordinary fishing take and does not move the population.
- **Camp birds** — at most 3 ever (Pip, Rusty, Wren), each with a
  description. They visit camp, become regulars after 3 visits, and may
  move on. They are a few of the counted birds.
- Probe: `sim/test/.../ProbeV16SmallWorld.java` (staged + 60-day live +
  migration + determinism; all checks pass).

## v1.6 — Integration (the other six groups + device fixes)

Group 4's section above is part of this release. Save version is 3
(`Sim.VERSION`); `SaveMigrator` chains v1→v2→v3, all v1.6 keys have
tolerant defaults (a v1.5 save loads with seeded generations /
knowledge / customs / escape / outside / slow-sickness state).

- **Escape** (`Escape`, `Sim.escape`): raft build in stages from real
  materials; seaworthiness from build quality; signal fire (kept
  burning costs fuel); SOS spelled in the sand; ship sightings on
  `sim.rng`; voyages resolve per launch (sail away / lost at sea /
  come back / die at sea, 20%/day once a raft is finished).
  Departures set `alive=false, departed=true, deathCause=null`,
  `departedMinute` recorded; the memorial renders "sailed away day X
  (fate unknown)". No rescue is ever scripted.
- **Generations** (`Generations` + `Genetics` + `Lexicon` + `Myth`,
  `Sim.generations`, dedicated `generationsRng`): inheritance from the
  mid-parent value at birth (`Genetics.processNewborns`, from the
  mother's `conceptionFatherId`, −1 for Hannah's scripted pregnancy);
  inbreeding coefficient from the pedigree; lexicon generation turns
  at year 20; myth retellings drift the story and venerate founders;
  anniversaries lift a dead founder's child's hope. Second-generation
  births are recorded (`birthsRecorded`, inbred count, infant deaths
  inbred/outbred).
- **Knowledge** (`Knowledge`, `Sim.knowledge`): per-craft level per
  person; `status(sim, craft)` is KNOWN / BOOK / PARTIAL / LOST.
  A craft's last knower dying logs the loss (unless a watcher kept a
  fragment or a book holds a copy); books have condition and rot;
  dangerous relearns are counted (`relearnDangerous`). TEACH exists
  but never fires in live play (decide() routing); knowledge spreads
  by doing/watching/reading. Knower counts use alive people only.
- **Slow sickness** (`SlowSickness`, `Sim.slowSickness`): per-person
  ledgers — vitamin C (scurvy), parasites (raw-fish dose 0.3),
  red-tide exposure, Frank's metformin pills, Rosa's cigarettes.
  `stateFor(person)` is the UI's read path.
- **Customs** (`Customs`, `Sim.customs`): marriage (`married`,
  `weddingMinute`), wills (named heir), trials (one pending, 30-day
  cooldown per accused), exile (`exiled`, `exileMinute`, reason),
  mourning (`mourningUntil`), funerals/rites, inheritance
  distribution, marker stones, sharing rules, praise. Death
  anniversaries: the closest living person grieves +5 and remembers;
  the log line itself belongs to `Calendar.daily` (one anniversary,
  one line).
- **Outside world** (`OutsideWorld`, `Sim.outside`): driftwood,
  bottles with notes, planes overhead, sharks, rip tides. Planes are
  OutsideWorld; ships are Escape — never both for one sighting.
- **Small world — integration change**: the surplus gate for ant
  theft and pig feeding is one meal per person in stores
  (`hasSurplus`: `totalMeals > aliveCount`), down from two. At two,
  theft fired 2 meals in 720 seed-days (the camp is hand-to-mouth
  around the clock); at one it fires in live play while still
  protecting a starving camp. The class-level doc and the gate
  comment record the measurement.
- **Balance constants (v1.6, measured — see BUILD-LOG.md)**:
  contagion 0.00075/hr (night shelter 0.002); parasite dose 0.3;
  dusk chance 0.10, intimacy cooldown 5d; disease severity>70
  runaway term 0.07, middle band −0.05, baseChance quartered from
  v1.5, weak-health delta 0.06, severe term gated to health<60;
  `Body.overallHealth()` = 0.8×average + 0.2×worst part;
  infection-backed ILLNESS does not decay in
  `Agent.progressConditions`; wound INFECTION growth 0.0022/0.0015
  per min; forage 0.34, fishing 0.26.
- **Units** (`Units`, display layer only; engine stays SI):
  `fahrenheit`, `mph`, `rainPerHour` (in/h), `gallons`,
  `gallonsWhole`, `pounds`, `feet`, `inches`. The UI converts every
  displayed measurement; `ProbeV16Units` scans 2,165 rendered
  surfaces for metric strings.
- **Clock** (`Sim.clockOffsetMinutes`, persisted): `minuteOfDay()`
  and `hourOfDay()` add the offset; `alignClockToDevice()` sets it
  from the device local clock (follows travel) and is called after
  load/create and at the top of `advanceToNow()`; idempotent. The
  Day counter advances with real days. Probes never call it, so
  probe behaviour is unchanged (offset 0).
- **UI pages**: `MainActivity` page kinds ESCAPE (8) and KNOWLEDGE
  (9), `renderEscape` / `renderKnowledge`; front-page island-today
  card gains OutsideWorld / Escape / knowledge / Generations /
  customs summaries; person page gains father / married / exiled /
  slow-sickness rows plus "Family & blood" and "What they own & owe"
  sections; camp page gains structure owners, "Leaving the island",
  "What they know", "The camp's ways", "The small world".
