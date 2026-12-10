package com.castaway.sim.engine;

/**
 * v1.9.1 longevity M3 probe: resentment decay (round5-m3-spec).
 *
 * <p>M3 accelerates fading of BETRAYAL and CONFLICT memories by 1.5x
 * (half-life / 1.5) in {@link Memory#fadeOneDay()}; all other kinds fade
 * at the old rate. The murder gate reads {@link Mind#resentmentTo}, the
 * present weight of BETRAYAL (full) + CONFLICT (half) memories — so only
 * those two kinds move the gate. The texture field
 * {@link Relationship#resentment} is untouched.
 *
 * <p>Arms (spec section 6):
 * <ul>
 *   <li>A — unit fade (deterministic; the detector). Direct fadeOneDay
 *       loops; analytic values from spec section 3.
 *   <li>B — live grudge window (mechanism, ratio-barred). 12 sims,
 *       seeds 201-212, canonical stack S2 (BETRAYAL w75 + CONFLICT w50,
 *       fresh resentmentTo 81.25) on Marcus -&gt; victim, 90 daily
 *       samples. Bars are ratios against the OLD-tree mean/median
 *       measured in the fail-on-old run and recorded below.
 *   <li>C — a fresh betrayal still lands (guard against over-decay).
 *   <li>D — pair formation does not regress (guard). Seeds 42/7/99,
 *       365d householdsFormed; bar is no-regression vs the M1-tree
 *       pooled number recorded below. D2 (dusk bonus) is NOT
 *       re-implemented here — it is verified by the ProbeVLongPairs
 *       run in the measurement plan (spec section 10 step 13).
 *   <li>E — save/load preserves the faded memory (guard).
 *   <li>F — apology still works on the texture field (guard).
 * </ul>
 *
 * <p>Sampling minute: daily memory upkeep runs at each person's spread
 * minute of the morning (minuteOfDay 0-179 of the sim day), so every
 * live sample below is read at minuteOfDay 180 — post-fade for all
 * persons that day.
 *
 * <p>Measured OLD-tree (M1) baselines — recorded from the fail-on-old
 * runs, before the engine edit (spec section 6):
 * <ul>
 *   <li>Arm B pair-days above 70, old-tree mean: 10.92 (131/12),
 *       median: 11.50; distribution [5, 6, 6, 8, 10, 11, 12, 12, 12,
 *       13, 16, 20] (probe-resentment-m3-old-measure.log). The live
 *       windows are ~2x the analytic unretold 5.63d — retells stretch
 *       them (spec section 4), as predicted.
 *   <li>Arm D pooled householdsFormed (seeds 42/7/99, 365d), old-tree:
 *       14 (seed 42: 4, seed 7: 6, seed 99: 4).
 * </ul>
 *
 * <p>EVICTION FINDING (spec section 12 check — the assumption was
 * wrong): a founder DOES hit the MAX_EPISODIC = 200 cap inside 90
 * days, and the staged BETRAYAL (oldest memory) is evicted on 7/12
 * Arm B seeds by day 90. Arm B therefore measures the live window
 * (fade + retells + eviction + new grudges), not the fade alone; the
 * ratio bar still compares like with like because eviction is
 * formation-rate driven and M3 does not change formation. Each Arm B
 * seed now also reports the day the staged BETRAYAL was evicted, so
 * fade-driven window ends can be told apart from eviction-driven
 * ones.
 *
 * <p>SPEC CORRECTION (A6, found while implementing): the spec's A6 band
 * [14, 19] with "analytic 16.40; old tree 26.61" is the VIVIDNESS of a
 * single CONFLICT w50 after 30 fades, not the resentmentTo sum. Two
 * CONFLICT w50 memories contribute presentWeight x 0.5 each:
 * fresh sum 35.00; after 30 fades the correct analytic resentmentTo is
 * 8.21 on the new tree (vividness 16.42 -&gt; 50x16.42/100x0.5x2) and
 * 13.30 on the old tree (vividness 26.61). The band below is [6, 11]:
 * it passes on the new tree and fails on the old tree, which is what
 * a detector must do. The spec's band would fail on BOTH trees.
 *
 * <p>Compile/run (implementer's own classes dir, never
 * suite-vlongevity/classes/):
 * {@code cd sim && javac --release 17 -d <classes-m3> $(find src test -name '*.java')
 * && java -cp <classes-m3> com.castaway.sim.engine.ProbeVLongResentment}
 *
 * <p>NOT shipped in the APK — lives in sim/test/.
 */
public final class ProbeVLongResentment {

    private static final long START_EPOCH = 1795737600000L; // 2026-11-27 08:00 UTC
    private static int failures = 0;

    /** Old-tree (M1) Arm B mean pair-days above 70; NaN until measured.
     *  Measured 10.92 (131/12) on the M1 tree, fail-on-old run 1. */
    private static double oldBMean = 131.0 / 12.0;
    /** Old-tree (M1) Arm B median pair-days above 70; NaN until measured.
     *  Measured 11.50 on the M1 tree, fail-on-old run 1. */
    private static double oldBMedian = 11.5;
    /** Old-tree (M1) Arm D pooled householdsFormed (seeds 42/7/99, 365d); -1 until measured.
     *  Measured 14 on the M1 tree, fail-on-old run 1 (4/6/4). */
    private static int oldDPooled = 14;

    private static void check(boolean ok, String msg) {
        if (!ok) {
            failures++;
            System.out.println("FAIL: " + msg);
        }
    }

    private static Sim fresh(long seed) {
        return Sim.create(seed, START_EPOCH);
    }

    /**
     * Pick a founder victim for Marcus (id 8) whose baseline
     * resentmentTo is &lt; 5, so the staged grudge sits on a clean pair.
     * Tries Sophie, Rosa, Maya, Frank, Hannah, Grace, Daniel, Tyler,
     * Kevin in order; records which one was picked.
     */
    private static Person pickVictim(Sim sim, Person attacker) {
        int[] candidates = {9, 4, 1, 0, 2, 6, 5, 7, 3};
        for (int id : candidates) {
            Person v = sim.getPerson(id);
            if (v == null || !v.alive) continue;
            double base = attacker.mind.resentmentTo(v.id);
            if (base < 5) {
                System.out.println("  victim=" + v.firstName + " #" + v.id
                        + " baseline resentmentTo=" + String.format("%.2f", base));
                return v;
            }
            System.out.println("  victim candidate " + v.firstName + " #" + v.id
                    + " skipped, baseline resentmentTo=" + String.format("%.2f", base));
        }
        return null;
    }

    /** Stage the canonical stack S2: BETRAYAL w75 + CONFLICT w50 about the victim. */
    private static void stageStackS2(Sim sim, Person attacker, Person victim) {
        attacker.mind.rememberEvent("They betrayed me and I will never forgive them.",
                Memory.BETRAYAL, 75, sim.elapsedMinutes, victim.id);
        attacker.mind.rememberEvent("We had a furious argument.",
                Memory.CONFLICT, 50, sim.elapsedMinutes, victim.id);
    }

    /** Find a staged memory: kind + weight about the victim. Returns null if absent. */
    private static Memory findStaged(Person attacker, int victimId, String kind, double weight) {
        for (Memory m : attacker.mind.episodic) {
            if (kind.equals(m.kind) && m.weight == weight && m.people.contains(victimId)) return m;
        }
        return null;
    }

    public static void main(String[] args) throws Exception {
        armAUnitFade();
        armBLiveWindow();
        armCFreshBetrayal();
        armDPairs();
        armESaveLoad();
        armFApology();
        System.out.println("\nPROBE DONE — " + (failures == 0 ? "ALL CHECKS PASSED"
                : failures + " CHECK(S) FAILED"));
        if (failures > 0) throw new AssertionError(failures + " probe check(s) failed");
    }

    // ------------------------------------------------------------ Arm A

    private static void armAUnitFade() {
        System.out.println("=== Arm A: unit fade (deterministic) ===");
        Memory b85 = new Memory("test", Memory.BETRAYAL, 85, 0);
        for (int i = 0; i < 30; i++) b85.fadeOneDay();
        System.out.println("  A1 BETRAYAL w85 vividness after 30 fades=" + String.format("%.2f", b85.vividness)
                + " (analytic new 32.46, old 45.76)");
        check(b85.vividness >= 30 && b85.vividness <= 35,
                "A1: BETRAYAL w85 vividness in [30, 35] (got " + String.format("%.2f", b85.vividness) + ")");

        Memory c50 = new Memory("test", Memory.CONFLICT, 50, 0);
        for (int i = 0; i < 30; i++) c50.fadeOneDay();
        System.out.println("  A2 CONFLICT w50 vividness after 30 fades=" + String.format("%.2f", c50.vividness)
                + " (analytic new 16.40, old 26.61)");
        check(c50.vividness >= 14 && c50.vividness <= 19,
                "A2: CONFLICT w50 vividness in [14, 19] (got " + String.format("%.2f", c50.vividness) + ")");

        Memory k85 = new Memory("test", Memory.KINDNESS_RECEIVED, 85, 0);
        for (int i = 0; i < 30; i++) k85.fadeOneDay();
        System.out.println("  A3 KINDNESS_RECEIVED w85 vividness after 30 fades=" + String.format("%.2f", k85.vividness)
                + " (analytic 45.76 both trees — control)");
        check(k85.vividness >= 43 && k85.vividness <= 48,
                "A3: KINDNESS_RECEIVED w85 vividness in [43, 48] (got " + String.format("%.2f", k85.vividness) + ")");

        Memory b85b = new Memory("test", Memory.BETRAYAL, 85, 0);
        for (int i = 0; i < 30; i++) b85b.fadeOneDay();
        double pw = b85b.presentWeight();
        System.out.println("  A4 BETRAYAL w85 presentWeight after 30 fades=" + String.format("%.2f", pw)
                + " (analytic new 27.59, old 38.90)");
        check(pw >= 25 && pw <= 30,
                "A4: BETRAYAL w85 presentWeight in [25, 30] (got " + String.format("%.2f", pw) + ")");

        Mind mind = new Mind(50, 50, 50, 50, 50);
        mind.rememberEvent("They betrayed me.", Memory.BETRAYAL, 85, 0, 9);
        for (int i = 0; i < 30; i++) {
            for (Memory m : mind.episodic) m.fadeOneDay();
        }
        double r5 = mind.resentmentTo(9);
        System.out.println("  A5 Mind resentmentTo after 30 fade-all=" + String.format("%.2f", r5)
                + " (analytic new 27.59, old 38.90)");
        check(r5 >= 25 && r5 <= 30,
                "A5: resentmentTo in [25, 30] (got " + String.format("%.2f", r5) + ")");

        Mind mind2 = new Mind(50, 50, 50, 50, 50);
        mind2.rememberEvent("We had a furious argument.", Memory.CONFLICT, 50, 0, 9);
        mind2.rememberEvent("We had another furious argument.", Memory.CONFLICT, 50, 0, 9);
        for (int i = 0; i < 30; i++) {
            for (Memory m : mind2.episodic) m.fadeOneDay();
        }
        double r6 = mind2.resentmentTo(9);
        System.out.println("  A6 Mind resentmentTo (2x CONFLICT w50) after 30 fade-all="
                + String.format("%.2f", r6)
                + " (CORRECTED analytic new 8.21, old 13.30 — spec band [14,19] was the vividness, not the sum)");
        check(r6 >= 6 && r6 <= 11,
                "A6: resentmentTo in [6, 11] (got " + String.format("%.2f", r6) + ")");
    }

    // ------------------------------------------------------------ Arm B

    private static void armBLiveWindow() {
        System.out.println("=== Arm B: live grudge window (seeds 201-212, stack S2, 90d) ===");
        int[] daysAbove70 = new int[12];
        int[] daysAbove50 = new int[12];
        String[] notes = new String[12];
        for (int s = 0; s < 12; s++) {
            long seed = 201 + s;
            Sim sim = fresh(seed);
            Person marcus = sim.getPerson(8);
            Person victim = pickVictim(sim, marcus);
            if (victim == null) {
                System.out.println("  seed " + seed + ": NO clean victim pair — seed skipped");
                daysAbove70[s] = -1;
                daysAbove50[s] = -1;
                notes[s] = "no-victim";
                continue;
            }
            stageStackS2(sim, marcus, victim);
            double freshRes = marcus.mind.resentmentTo(victim.id);
            System.out.println("  seed " + seed + ": staged fresh resentmentTo="
                    + String.format("%.2f", freshRes) + " (analytic 81.25)");
            check(freshRes >= 80 && freshRes <= 83,
                    "B0 seed " + seed + ": staged fresh resentmentTo in [80, 83] (got "
                    + String.format("%.2f", freshRes) + ")");
            int above70 = 0, above50 = 0;
            String note = "full-90d";
            int stagedEvictedDay = -1;
            // Day 0 sample at minuteOfDay 180 (post-fade); then one sample
            // per day at minuteOfDay 180 for days 1..89.
            for (int d = 0; d < 90; d++) {
                if (d == 0) sim.advance(180);
                else sim.advance(Sim.DAY_MINUTES);
                if (stagedEvictedDay < 0 && findStaged(marcus, victim.id, Memory.BETRAYAL, 75) == null) {
                    stagedEvictedDay = d;
                }
                // Truncation: a murder of the staged victim by Marcus ends
                // this seed's window at the murder day; an attacker death
                // freezes his memories, so it ends the window too.
                if (!victim.alive && victim.deathCause == Types.DeathCause.INJURY
                        && (victim.deathNote.contains("was killed by Marcus")
                        || sim.darkDeeds.unsolvedSuspectId == marcus.id)) {
                    note = "truncated-murder-d" + (victim.deathMinute / Sim.DAY_MINUTES);
                    if (d <= victim.deathMinute / Sim.DAY_MINUTES) {
                        double r = marcus.mind.resentmentTo(victim.id);
                        if (r > 70) above70++;
                        if (r > 50) above50++;
                    }
                    break;
                }
                if (!marcus.alive) {
                    note = "truncated-attacker-died-d" + d;
                    break;
                }
                if (!victim.alive) {
                    // Victim died of another cause: the grudge memories
                    // persist and keep fading, so keep sampling.
                    note = "victim-died-d" + (victim.deathMinute / Sim.DAY_MINUTES) + "-other-cause";
                }
                double r = marcus.mind.resentmentTo(victim.id);
                if (r > 70) above70++;
                if (r > 50) above50++;
            }
            daysAbove70[s] = above70;
            daysAbove50[s] = above50;
            notes[s] = note;
            int episodic = marcus.mind.episodic.size();
            Memory staged = findStaged(marcus, victim.id, Memory.BETRAYAL, 75);
            System.out.println("  seed " + seed + ": days>70=" + above70 + " days>50=" + above50
                    + " (" + note + ") marcusEpisodic=" + episodic
                    + " stagedBetrayalPresent=" + (staged != null)
                    + (staged != null ? " retells=" + staged.retellCount : "")
                    + " stagedEvictedDay=" + stagedEvictedDay);
        }
        // Mean / median over completed seeds (skip -1 no-victim seeds).
        int n = 0;
        double sum = 0;
        java.util.List<Integer> vals = new java.util.ArrayList<>();
        for (int i = 0; i < 12; i++) {
            if (daysAbove70[i] < 0) continue;
            n++;
            sum += daysAbove70[i];
            vals.add(daysAbove70[i]);
        }
        java.util.Collections.sort(vals);
        double mean = n == 0 ? Double.NaN : sum / n;
        double median = n == 0 ? Double.NaN
                : (n % 2 == 1 ? vals.get(n / 2) : (vals.get(n / 2 - 1) + vals.get(n / 2)) / 2.0);
        System.out.println("  Arm B distribution days>70=" + vals
                + " mean=" + String.format("%.2f", mean) + " median=" + String.format("%.2f", median)
                + " (n=" + n + ")");
        System.out.println("  OLD-BASELINE mean=" + oldBMean + " median=" + oldBMedian);
        if (Double.isNaN(oldBMean) || Double.isNaN(oldBMedian)) {
            System.out.println("  B1/B2 REPORTING ONLY: old-tree baseline not yet recorded —"
                    + " record mean=" + String.format("%.2f", mean)
                    + " median=" + String.format("%.2f", median)
                    + " in the probe constants and re-run for the fail-on-old check.");
        } else {
            System.out.println("  B1 ratio new/old mean=" + String.format("%.3f", mean / oldBMean) + " (bar <= 0.75)");
            check(mean <= 0.75 * oldBMean,
                    "B1: mean pair-days above 70 <= 0.75 x old mean (got "
                    + String.format("%.2f", mean) + " vs old " + String.format("%.2f", oldBMean) + ")");
            System.out.println("  B2 median new=" + String.format("%.2f", median)
                    + " vs old=" + String.format("%.2f", oldBMedian) + " (bar: strictly less)");
            check(median < oldBMedian,
                    "B2: median pair-days above 70 strictly less than old median (got "
                    + String.format("%.2f", median) + " vs old " + String.format("%.2f", oldBMedian) + ")");
        }
    }

    // ------------------------------------------------------------ Arm C

    private static void armCFreshBetrayal() {
        System.out.println("=== Arm C: a fresh betrayal still lands (seeds 221-224) ===");
        for (long seed = 221; seed <= 224; seed++) {
            Sim sim = fresh(seed);
            Person marcus = sim.getPerson(8);
            Person victim = pickVictim(sim, marcus);
            if (victim == null) {
                System.out.println("  seed " + seed + ": NO clean victim pair — seed skipped");
                continue;
            }
            marcus.mind.rememberEvent("They betrayed me and I will never forgive them.",
                    Memory.BETRAYAL, 85, sim.elapsedMinutes, victim.id);
            double freshRes = marcus.mind.resentmentTo(victim.id);
            System.out.println("  seed " + seed + ": fresh resentmentTo=" + String.format("%.2f", freshRes)
                    + " (analytic 77.35)");
            check(freshRes >= 75 && freshRes <= 80,
                    "C1 seed " + seed + ": fresh resentmentTo in [75, 80] (got "
                    + String.format("%.2f", freshRes) + ")");
            sim.advance(3 * Sim.DAY_MINUTES);
            double r3 = marcus.mind.resentmentTo(victim.id);
            Memory staged = findStaged(marcus, victim.id, Memory.BETRAYAL, 85);
            int retells = staged == null ? -1 : staged.retellCount;
            System.out.println("  seed " + seed + ": resentmentTo at day 3=" + String.format("%.2f", r3)
                    + " staged retells=" + retells
                    + " (unretold analytic new 69.8 / old 72.2 — C2 is retell-inclusive by design)");
            check(r3 > 70,
                    "C2 seed " + seed + ": resentmentTo still > 70 at day 3 (got "
                    + String.format("%.2f", r3) + ", retells=" + retells + ")");
        }
    }

    // ------------------------------------------------------------ Arm D

    private static void armDPairs() {
        System.out.println("=== Arm D: pair formation does not regress (seeds 42/7/99, 365d) ===");
        long[] seeds = {42L, 7L, 99L};
        int pooled = 0;
        for (long seed : seeds) {
            Sim sim = fresh(seed);
            sim.advance(365 * Sim.DAY_MINUTES);
            int formed = sim.pairFormation.householdsFormed;
            int active = sim.pairFormation.activeHouseholds();
            pooled += formed;
            System.out.println("  seed " + seed + ": householdsFormed=" + formed + " active=" + active
                    + " alive=" + sim.aliveCount());
        }
        System.out.println("  Arm D pooled householdsFormed=" + pooled + " (old-tree baseline=" + oldDPooled + ")");
        if (oldDPooled < 0) {
            System.out.println("  D1 REPORTING ONLY: old-tree pooled not yet recorded — record pooled="
                    + pooled + " in the probe constants and re-run for the fail-on-old check.");
        } else {
            check(pooled >= oldDPooled,
                    "D1: pooled householdsFormed >= old-tree pooled (got " + pooled + " vs old " + oldDPooled + ")");
        }
        System.out.println("  D2 (dusk bonus): NOT re-implemented here — verified by the ProbeVLongPairs run"
                + " (stagedHouseholdDuskBonus) in measurement-plan step 13.");
    }

    // ------------------------------------------------------------ Arm E

    private static void armESaveLoad() throws Exception {
        System.out.println("=== Arm E: save/load preserves the faded memory (seed 231) ===");
        Sim sim = fresh(231L);
        Person marcus = sim.getPerson(8);
        Person victim = pickVictim(sim, marcus);
        if (victim == null) {
            System.out.println("  NO clean victim pair — arm skipped");
            return;
        }
        marcus.mind.rememberEvent("They betrayed me and I will never forgive them.",
                Memory.BETRAYAL, 85, sim.elapsedMinutes, victim.id);
        sim.advance(30 * Sim.DAY_MINUTES);
        double pre = marcus.mind.resentmentTo(victim.id);
        String json = sim.toJson();
        Sim loaded = Sim.fromJson(json);
        Person lm = loaded.getPerson(8);
        double post = lm.mind.resentmentTo(victim.id);
        System.out.println("  resentmentTo pre-load=" + String.format("%.2f", pre)
                + " post-load=" + String.format("%.2f", post) + " (bar: within +/-2)");
        check(Math.abs(post - pre) <= 2,
                "E1: post-load resentmentTo within +/-2 of pre-load (pre=" + String.format("%.2f", pre)
                + " post=" + String.format("%.2f", post) + ")");
    }

    // ------------------------------------------------------------ Arm F

    private static void armFApology() {
        System.out.println("=== Arm F: apology still works on the texture field ===");
        Sim sim = fresh(20261127L);
        Person a = sim.getPerson(0); // Frank
        Person b = sim.getPerson(1); // Maya
        Relationship rel = sim.relationships.relationship(sim, a, b);
        rel.resentment = 60;
        double affABBefore = a.affinityTo(b.id);
        double affBABefore = b.affinityTo(a.id);
        Maturity.apologize(sim, a, b);
        double fieldAfter = sim.relationships.relationship(sim, a, b).resentment;
        double affABAfter = a.affinityTo(b.id);
        double affBAAfter = b.affinityTo(a.id);
        System.out.println("  field resentment 60 -> " + String.format("%.2f", fieldAfter)
                + " (bar 48); affinity A->B " + String.format("%.2f", affABBefore) + " -> "
                + String.format("%.2f", affABAfter) + "; B->A " + String.format("%.2f", affBABefore)
                + " -> " + String.format("%.2f", affBAAfter) + " (bar +7 each)");
        check(fieldAfter == 48,
                "F1: field resentment is 48 after apology (got " + String.format("%.2f", fieldAfter) + ")");
        check(affABAfter - affABBefore == 7 && affBAAfter - affBABefore == 7,
                "F1: mutual affinity rose by 7 (got A->B +" + String.format("%.2f", affABAfter - affABBefore)
                + ", B->A +" + String.format("%.2f", affBAAfter - affBABefore) + ")");
    }
}
