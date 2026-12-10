# Castaway — house rules (read before touching code)

These are the standing rules Muse and Pedro built up across v1.0–v1.9.1 and
the v2.0 longevity pass. They are load-bearing: breaking one has shipped
crashes or silently changed the simulation's fate before.

## The sim is load-bearing text

- **Log lines are load-bearing, not just wording.** `Sim.log` routes
  through `Phrasing.varyIfUsed`, which can draw on `aliveRng`. A wording
  change or an added log line can shift dialogue, affinity, pairing,
  births and deaths over decades. Measure wording/log changes at **20 and
  30 years**, not 30 days. (Proven twice: a "feet" wording change broke
  the 30y gate; shared-meal log lines counted as social talk shifted
  fates until recategorized as daily events.)
- **New RNG draws only from dedicated streams; never `aliveRng` /
  `sim.rng`.** A new draw on a shared stream is a fate shift even when
  the feature never fires. (Proven: the Phase 2a fishing split pulled
  from a separate stream and shifted the paths that feed grudges.)
- **Sleep coherence is a hard gate: zero violations.** Gate probe-named
  sleep sites surgically; do not expand into a broader sleep pass
  unilaterally. A sleeping person never talks, thinks, works, or is
  named as doing something awake.
- **Uniqueness:** voice lines never repeat verbatim. Tier-1 gate: 0 exact
  duplicates and 0 Tier-1 near-dups (5 seeds × 30d). Fixed
  event-notification lines may repeat through variant banks; the rate is
  reported, not treated as automatic failure.
- **12-hour time:** all displayed clock times use 12-hour AM/PM with no
  leading zero. Display layer only; sim time untouched.
- **Simulation always runs real-time 1×.** No transport/speed controls;
  the old transport bar was removed by Pedro's call.
- **Survival instincts:** a dying person abandons play and non-essentials
  and goes to meet the need (water, food, care).
- **Randomness:** events at random times spread through the day, not in
  bursts.
- **Run variety:** no two runs the same; same seed replays byte-identically
  (that's how fixes are proven and saves reload).

## Do not re-tune settled balance fixes

Meal trades, tool-sales spare, tribute kind-exact, Conflict-flare cap
4/minute, exile deferral for pregnancy, G4/G5 discovery lines at camp
level, G7 Phrasing picks to `worldMovingOnRng`, G5 pickLog sites to
`invisibleWorldRng`, WarShadow trial rate 0.20, sorted `Sim.java`
baseLastUsed write, settled v1.6 dusk constants. If a gate fails, diagnose
the mechanism first; do not tune a settled number to chase it.

## Verification before delivery

A release (or a phase result) is verified only when, on the real tree:
own probe passes, the full suite is run and every red is accounted for
with its FAIL lines, the 30-year gate is measured on seeds 42/7/99 against
the Phase-1 baseline (seed 42 alive 6 / born 8, seed 7 alive 2 / born 4,
seed 99 alive 1 / born 1, 3-of-3 alive, secondGen 0), balance pooled 30d
is in [9.0, 10.0], sleep is 0 violations, Tier-1 uniqueness is 0, and
migration passes byte-identical on the real v1.9.1 save. Verify against
**raw logs**, never from a summary alone. Report honest misses in the same
turn as the result (e.g. "gates pass, mechanism unproven").

## Build

- `build.sh` hardcodes APK filenames — grep version names before every
  build. One `classes.dex`. Align with `zipalign -p -f 4`.
  `resources.arsc` must be ZIP_STORED (Android refuses a deflated one).
- Same signing certificate for every release (SHA-256 begins `194462ed`,
  ends `30861`). The keystore is NOT in this export; Pedro holds it.
- Boot receiver is unverified on device. Picture link uses a SAF folder
  pick, not Google sign-in.

## Known soft spots (Dec 9, 2026)

Infection remains a plurality death cause in some live-play contexts;
at-sea dehydration deaths remain; drowning significant; pet pig can still
be hunted; no patrols or rescues in live play (rescue needs signal, day
540+, 8% patrol roll, staged-proved only). Second-generation adults are
still 0 on all seeds — the v2.0 fresh-world ambition, not a regression.
