# Castaway v2.0 realism pass (9 December 2026)

Pedro's brief: make the simulation as close to real as possible, and make the
castaways feel like people, not code. This document records what was found,
what was changed and why, and what the measurements show. Every change is
marked in the source with a `v2.0` comment at the line it touches.

## How this was measured

The old gate ran three seeds for 30 years and compared head counts. The sim
is chaotic, so three seeds mostly measure luck, and "alive at year 30" counted
newcomers who had just washed ashore. The probes in `sim/tools/` replace it:

| Probe | What it reports |
| --- | --- |
| `Census` | Year by year, per seed: alive, founders, births, children, island-born adults, newcomers, killings, couples; then every person's fate and cause of death |
| `Audit3` | Every injury and illness as true episodes and days per person-year |
| `FoodAudit` | Yearly food stocks, store, hunger, and the island's state at each starvation |
| `DayDump` | The full log for chosen days, for reading |
| `ReloadCheck` | Save, reload, run both: the reloaded world must stay identical |

## What was found in the handed-over tree

- About two thirds of all deaths were murder plus the exile that followed.
  The killing rule had a 180-day cooldown and fired soon after it expired.
  Children were murdered and exiled.
- Rip tides were about a fifth of deaths.
- Each seed received 60 to 77 newcomers in 30 years. Three of four colonies
  emptied completely at least once and were refilled, so the 30-year gate
  passed on strangers.
- No island-born child reached 18 on any seed.
- Fibre and wound dressings, the subject of Phase 2c, were not a cause of death.

## Changes to hazards and demography

| Area | Before | After | Basis |
| --- | --- | --- | --- |
| Killing | 1 in 1,000 per hour per grudge | 1 in 40,000; adults only, as killer and victim | Pedro: "keep it but make it rare" |
| Exile | Anyone, including children | Adults only | Every exile follows a killing |
| Newcomers | Every 8 to 16 months | Every 6 to 12 years, first after 4 to 8 | Pedro: "much more rare" |
| Rip tides | Frequent, often fatal | One fifth as frequent, mostly survivable | WHO drowning figures |
| Rough-water drowning | 1% per rough fishing session | 0.2%, and most get back to shore | Judgement |
| Far-island crossings | Every three weeks, 12% loss | A few a year, 3% loss | Judgement |
| Rafts | Any adult, any time | Not parents of under-16s or partners of the pregnant; four adults must stay; three years between launches | Measured: six children left to starve |
| Food poisoning | About 21 bouts a year each; permanent liver damage | About 1 to 2; no liver damage | 0.6 acute bouts a year in a general population |
| Broken bones | About 0.9 a year each | About 0.02 | Tibia fractures about 10 per 100,000 a year |
| Snake bites | About 0.9 a year each | About 0.01 | Amazon 53 to 150 per 100,000; Shiwiar lifetimes |
| Tired-hands cuts, fire burns | 7 and 5 a year each | About 1 to 2 each | Judgement |
| Insect bites | Bandaged with fibre; bled | An itch, not a wound | — |
| Bleeding | Every cut seeped for days | Shallow cuts stop within the hour | Judgement |
| Childbirth | 5% base, up to 15% | About 1.5% | 1.2 to 1.7% before modern medicine |
| Asthma, shellfish allergy | Certain death once the inhaler or pen was gone | Most attacks pass; a minority kill | Judgement |
| Illness deaths | None | By age: 17% in the first year, falling, rising after 60 | Gurven and Kaplan 2007; Volk and Atkinson 2013 |
| Conception | Only from a logged "intimate moment", about ten a year | Settled couples at about one chance in five per cycle; nursing spaces births | Natural fertility |
| Couples | Could go eight years with none | Free adults who get on settle within a year or so | Judgement |
| Shellfish | Never gathered on purpose; beds grew past 4,000 | Gathered at low tide; beds have a ceiling | Measured: adults starved beside them |
| Fish | A sealed pond, fished to zero by year four | Fish move in from open water; stocks three times larger | Measured: nine starved in one week |

Sources: Gurven and Kaplan, "Longevity Among Hunter-Gatherers" (2007);
Sugiyama, "Illness, injury and disability among Shiwiar forager-horticulturalists" (2004);
Our World in Data on child mortality and on violent deaths; WHO drowning fact sheet;
Cambridge Group for the History of Population on childbirth.

## Changes to how people behave and talk

- **No padding.** The scenery sentences glued onto repeated lines and the
  verbal tics added to repeated speech are gone. A person with nothing new to
  say says nothing. (`Phrasing.varyIfUsed`, `Sim.log`, `Aliveness.varyLine`)
- **Grounded conversation.** `Talk` builds each exchange from what is true at
  that moment: the listener's injury or illness, a sick or dead third person,
  a dead fire, an empty store, a storm, a debt or grudge between the two, who
  is not pulling their weight. The reply follows the listener's mood. A line
  may only claim what the log shows happened.
- **Words lead to actions.** Saying "I will try the shallows" sets a promise;
  the person goes; the one they told asks how it went, and is answered from
  the actual result. A broken promise is remembered.
- **The situation drives the day.** An empty store or dead fire dominates the
  choice of work. Someone feeds the fire before it gets low and banks it at
  dusk. A fire that burned down overnight leaves embers.
- **Night is for sleeping.** From nine until first light nobody starts a job.
- **Grief.** Kin and close friends sit by the grave and skip work for weeks.
- **Ripples.** The laid-up remember who fed them; those who carry a share for
  long resent it; the camp notices a fit adult who brings nothing home.
- **Shared history.** People raise specific things the other did, once.
- **Voices.** `Voice` says each line the way its speaker talks: full sentences
  for the old and bookish, contractions for most, looser for the young.
- **Feelings shown.** The "two voices, the first is winning" lines and quoted
  internal labels are gone; a memory surfaces as something said aloud.
- **Evening meal.** One line built from the day's facts.
- **Children.** They play together, attach to one adult, and have their own talk.
- **Fixed on the way.** Four people rinsing one cut in twenty minutes; a
  dying patient reported as "easing"; "heard a crab clicked"; three people
  each "finishing" the same tool.

## Results

Complete build, 30 years, seeds 42, 7, 99 and 1:

- All four colonies survived and none was ever empty; 9 to 20 people at year 30.
- 69 deaths: 48 fever, 8 at sea, 6 asthma or allergy, 3 killings, none from hunger.
- 69 children born; 30 died before 15.
- Three killings in 120 colony-years; no child victims.

Checks from the old suite run against the new engine: sleep coherence passes
with zero violations; the save-migration check passes; a saved island reloads
and continues identically at day 120.

## Known gaps

- The rest of the old probe suite has not been run. Many of its tests assert
  the old wording and old rates and will need rewriting or retiring.
- Saves from late in a long run do not reload identically. This is also true
  of the handed-over tree, so it predates this pass.
- The island's size, and so how many people its sea can feed, is a judgement
  (roughly 25 to 30 before food runs short).
- Some old stock exchanges and jokes remain as a fallback when nothing is
  pressing.
- The app's screens have not been built against this engine yet; that
  happens in the automatic build.
