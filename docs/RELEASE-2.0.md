# Castaway 2.0

Castaway 2.0 is the rebuild of the 1.9 app handed over on 9 December 2026. The
simulation engine was kept and reworked; the app's screens were redrawn from
scratch.

## What is in it

**The app.** Dark, in the same look as the CRM app (blue-black ground, Barlow,
figures in even columns, hairline rows, square tags, blue for the thing to
press). Four tabs (Today, People, Island, History), pictures for
every person and place, a map with trails, a day-by-day history that can be
caught up on quickly, search, and reference pages for the camp's systems.
The island runs in real time; a switch under More runs it ten times faster.

**The island.** Ten kilometres across, 26 places. The near places are found in
the first weeks, the far ones over a year or more, and a few only after others
(the islet needs calm water and a way across). A grown colony sends a few
people to live at a second camp for weeks at a time.

**The people.** Each of the ten founders has their own thoughts, way of
starting a sentence, words for things and kinds of work they lean toward.
People born on the island have only ever known the island: they do not dream
of streets or miss a home they never saw, and they have their own fixations as
toddlers, passions as children and turns of phrase as adults. Newcomers arrive
rarely and bring a past of their own.

**Realism.** Killings are rare and never involve children. Nobody works
outdoors in a storm or forages in the dead of night. Lines are checked against
the clock, the calendar and who is actually present. Small children are not
part of the camp's adult affairs.

## How it was checked

Six islands are run for 30 years after every round of changes. On the release
engine they ended with 23, 19, 27, 18, 37 and 60 people; nobody starved; there
were two killings, both on one island, and one death from thirst. Island
totals swing widely between near-identical builds, so these runs show that
nothing is broken rather than measure small effects.

A saved and reloaded island stays identical to the unsaved one (checked at
days 120, 1500, 2500 and 3000 on four islands). A save from the previous
published build loads and runs on. The first 60 days on 12 islands pass with
no deaths.

`Sweep` runs an island and reports impossible states, broken sentences, wrong
pronouns and bad numbers. The release sweep covered five islands and about 1.7
million log lines; what it found is fixed, and a further pass on a fresh
island came back with false alarms only.

## Known gaps

- The earlier probe suite in `sim/test` still fails where it measures the 1.9
  design: 16 places, more founder deaths in the first year, lines never
  repeating, a second dressing of the same wound within 12 hours.
- A plan to build a raft set on day one can be dropped without a line saying so.
- One- to four-year-olds are sometimes awake at 2 a.m., eating or resting.
- The reference pages under More were restyled, not rebuilt.
- An exile asking to come back after three years has not come up in any test run.
