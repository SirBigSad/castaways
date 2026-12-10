# Castaway — handoff for Claude

Pedro asked Muse to export everything for the island sim so you (Claude) can
finish it. This is the full working tree as of **Dec 9, 2026, ~3:45 PM EST**.
Read this file first, then `AGENTS.md` in this same folder, then
`docs/v2.0-design.md` and `suite-vlongevity/phase2c/REBUILD.md`.

## What this is

Castaway (`com.castaway.sim`, minSdk 26, targetSdk 35) — a real Android APK
that is **not a game**: a very realistic, in-depth, real-time 1:1 simulation
of 10 ordinary people with no survival skills stranded on an island. It keeps
simulating while closed. Every body part, need, feeling, relationship and
island resource is tracked; the UI is a living wiki that rewrites itself.
Pedro's framing: "It's not a game. There are no gameplay mechanics."

Build: plain Java + framework Views, **no Gradle**. `build.sh` runs
javac → d8 → aapt2 → `zipalign -p -f 4` → apksigner. `build.sh` hardcodes
APK filenames — grep version names before every build. On Muse's machine
the SDK was `~/workspace/android-sdk/build-tools/35.0.0` and Java was
`~/workspace/jdk/bin`; adapt those paths to your own machine.

**Signing: the release keystore is NOT in this export, deliberately.**
Same certificate SHA-256 begins `194462ed`, ends `30861`. Without the
keystore you can build unsigned/debug builds; Pedro holds the keystore and
must sign releases himself (or provide it). Never ask Pedro to share the
keystore password in chat — he keeps it.

## Current state (Dec 9, 2026)

- **v1.9.1 shipped Dec 2, 2026** — the version on Pedro's phone
  (`Castaway_v1.9.1.apk` included). The 30-year gate was first met there
  (children-may-stash lever; a second-generation adult, Ivy Reyes, 18,
  alive at year 30).
- **v2.0 is in progress, no v2.0 APK exists yet.** Dec 2 decision: fresh
  cast, clean slate, reset at v2.0 launch — chronicle, law tablets, marker
  stones, memorial pages, old history do not carry over. Island grows
  8 → 16 places with per-place resources and Codex entries.
  - Phase 0 (wart fixes) done. Phase 1 (16 places) done; the 30-year
    baseline was re-baselined to the Phase 1 tree: seed 42 alive 6 / born 8,
    seed 7 alive 2 / born 4, seed 99 alive 1 / born 1, 3-of-3 alive,
    second-gen 0. **Do not re-baseline without Pedro's call.**
  - Phase 2a (Valley farming + reef/mud fish, crabs, fruit bats, banana and
    chestnut trees) done; 30y failed 1-of-3. A one-line fix (V2) was adopted
    and a banana/chestnut firewood defect fixed; gate back to 3-of-3.
  - Phase 2b (households, school/apprenticeship, visible reconciliation)
    done and verified Dec 7: 30y seed 42 alive 8, seed 7 alive 3,
    seed 99 alive 13, 3-of-3 alive.
  - **Phase 2c (obsidian knapping, storage pots, Mangrove-reed thatch) —
    REBUILT Dec 9, ~1:21 AM EST, and this is where the work stands.**
    The first 2c build failed the gates; it was parked, redesigned, and
    rebuilt after Pedro approved all four redesign items (Dec 8, 10:27 PM).
    Rebuild results (parent-verified against raw logs):
    - Own probe **123 ok / 0 FAIL**; full suite **39 green / 4 red**
      (events byte-identical to parked; longevity/20y still fails on
      second-gen; **longpairs WORSE** — household 3 vs control 18, both
      checks fail; **bursts WORSE** — second seed over the bar, max 12).
    - Balance pooled 30d **9.60, in band** [9.0, 10.0]; 365d founders 6.5.
    - Sleep **0 violations**; Tier-1 uniqueness **0**; migration **PASS,
      byte-identical** on the real v1.9.1 save.
    - **30-year deciding gate: PASS** — seed 42 alive 9 / born 8,
      seed 7 alive 4 / born 3, seed 99 alive 2 / born 7; 3-of-3 alive.
    - **BUT the mechanism does NOT hold.** Fibre stock still collapses to
      ~1 through day 90. New wounds arrive ~2/day, so charged
      first-dressings are 48–67/month — the drain is first dressings, not
      re-dressings. The redesign's causal story is unproven; the 30y pass
      may be trajectory luck. Second-generation adults still **0**
      everywhere. Seed 99 fell 13 → 2 alive vs the 2b tree.
    - Full record: `suite-vlongevity/phase2c/REBUILD.md`; redesign:
      `suite-vlongevity/phase2c/REDESIGN.md`; parked build:
      `suite-vlongevity/phase2c/PLAN.md`; fibre diagnostic:
      `suite-vlongevity/phase2c/FIBRE-DIAG.md`.

## ⏳ Pending decision — Pedro's call, unanswered at export time

Pedro has **not yet decided** on the Phase 2c rebuild. His three options:

1. **Accept it — 2c is done** (gates pass, mechanism unproven).
2. **Keep digging at the fibre drain** (first-dressings, not re-dressings).
3. **Run more seeds first** (check whether the 30y pass is luck).

**Do not build an APK, upload, version-bump, re-baseline, or re-tune
anything until Pedro decides.** If you talk to Pedro first, that decision
is the first thing to settle.

## Where things live

- `DESIGN.md` — the spec. `BUILD-LOG.md` — full build history.
- `docs/v2.0-design.md` — the v2.0 design (§7 = Phase 2b/2c scope).
- `sim/ENGINE-API.md` — engine API. `sim/src/` — engine source.
  `sim/test/` — probes and harness.
- `src/com/` — app/UI source. `res/`, `assets/`, `assets-img/` — bundled
  resources (images, fonts). `AndroidManifest.xml`, `build.sh`,
  `run-harness.sh`, `run-suite-vlongevity.sh`.
- `docs/display-inventory.md` — every UI element and its home.
- `V-LONGEVITY-NOTES.md` — the longevity pass, rounds 1–10 and after.
- `suite-vlongevity/` — longevity work: `phase0/`, `phase1/`,
  `phase2a*/`, `phase2b/`, `phase2c/` (each with its own PLAN/notes and
  probe logs). `phase2b/classes/` is the compiled 2b tree, kept as the
  staged-comparison baseline — there is no git repo and no pre-2c source
  tree on disk, so this is the only 2b reference.
- `shots/` — 58 screenshots: Pedro's device renders and bug-report shots.
  His screenshots are the spec.
- `CODEX-DESIGN.md`, `REALISM-AUDIT-2026-11-28.md`,
  `REALISM-AUDIT-DEEP-2026-11-28.md` — UI direction and realism audits.
- The live tree in this export **is** the Phase 2c rebuild tree.

## What was left out (and why)

- `castaway-release.keystore` + `KEYSTORE.txt` — signing secret. Pedro
  holds them; they were deliberately excluded, same as the earlier CRM
  source export.
- Old APKs except v1.9.1 (superseded; all are also in Pedro's Drive
  "Castaway Builds" folder).
- Compiled classes / `build/` output — rebuild with `build.sh`.
- `vlong-variants/` + `v19-variants/` (~1.6 GB of historical variant
  trees) — documented in `V-LONGEVITY-NOTES.md`; too large to ship.
- Robolectric test-runtime scratch, harness screenshot baselines, and
  bisect/verify scratch trees — intermediate work products, not source.
- The picture link (SAF folder pick; the app writes
  `castaway-picture-requests.json`, fulfilled by a 30-minute cron) is
  Muse-side infrastructure, not part of this export.

## Working with Pedro

- Builds ship as **"ready for your check"** — his screenshots and crash
  logs are the specification. Never claim a mockup match from code checks
  alone.
- He decides by reacting ("let's do it" / "let's change this") and keeps
  the final say on anything that ships. Hold building until he says to
  start. "Fix all of them" means the whole list.
- When a measurement overturns something already told him, say so plainly
  in the same turn — that happened with the thatch→wound-dressing
  diagnosis correction on Dec 8, and it matters to him that it was
  corrected honestly.
- Verify against raw logs before reporting results; never report from a
  summary alone. See `AGENTS.md` for the verification rules.
