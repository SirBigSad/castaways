package com.castaway.sim.engine;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * v1.9.1 longevity L4 probe: Pair formation.
 *
 * <p>Staged checks (forced pairings and a staged baby), live counts
 * (3 seeds x 365d: households form, nudges fire, children arrive),
 * save/load + old-save migration, determinism, sleep gating, and a 24h
 * catch-up timing. Run on the carepair variant:
 * {@code cd sim && javac -d <variant>/vlong/classes $(find src test -name '*.java')
 * && java -cp <variant>/vlong/classes com.castaway.sim.engine.ProbeVLongPairs}
 *
 * <p>NOT shipped in the APK — lives in sim/test/.
 */
public final class ProbeVLongPairs {

    private static final long START_EPOCH = 1795737600000L; // 2026-11-27 08:00 UTC
    private static int failures = 0;

    private static void check(boolean ok, String msg) {
        if (!ok) {
            failures++;
            System.out.println("FAIL: " + msg);
        }
    }

    private static Sim fresh(long seed) {
        return Sim.create(seed, START_EPOCH);
    }

    /** One island-born person, added to the sim. */
    private static Person addIslandBorn(Sim sim, int id, String first, int ageYears, boolean female, int motherId) {
        Person p = new Person(id, first, "Brooks", ageYears, female, "born on the island",
                "Born on the island.", new Mind(50, 50, 50, 50, 50));
        p.motherId = motherId;
        sim.people.add(p);
        if (sim.nextPersonId <= id) sim.nextPersonId = id + 1;
        return p;
    }

    public static void main(String[] args) throws Exception {
        stagedHouseholdForms();
        stagedHouseholdEndsOnDeath();
        stagedChildJoinsHousehold();
        stagedNudgeLiftsAffinity();
        stagedSecondGenAdults();
        stagedHouseholdDuskBonus();
        liveCountsAndBalance();
        saveLoadAndDeterminism();
        sleep30d();
        perf();
        System.out.println("\nPROBE DONE — " + (failures == 0 ? "ALL CHECKS PASSED"
                : failures + " CHECK(S) FAILED"));
        if (failures > 0) throw new AssertionError(failures + " probe check(s) failed");
    }

    // ------------------------------------------------------------ staged

    /** Two mutual partners form a household on the tick, and it stands. */
    private static void stagedHouseholdForms() {
        System.out.println("=== staged: household forms from a partnership ===");
        Sim sim = fresh(20261127L);
        Person daniel = sim.getPerson(5);
        Person maya = sim.getPerson(1);
        daniel.partnerId = maya.id;
        maya.partnerId = daniel.id;
        check(sim.pairFormation.householdsFormed == 0, "no household before the tick");
        sim.pairFormation.tickDaily(sim);
        System.out.println("  householdsFormed=" + sim.pairFormation.householdsFormed
                + " active=" + sim.pairFormation.activeHouseholds()
                + " householdOf(Daniel)=" + (sim.pairFormation.householdOf(sim, daniel) == null ? "none" : "yes"));
        check(sim.pairFormation.householdsFormed == 1, "one household formed");
        check(sim.pairFormation.activeHouseholds() == 1, "one household standing");
        check(sim.pairFormation.householdOf(sim, daniel) != null, "Daniel belongs to the household");
        check(sim.pairFormation.householdOf(sim, maya) != null, "Maya belongs to the same household");
        check(sim.pairFormation.householdOf(sim, daniel) == sim.pairFormation.householdOf(sim, maya),
                "both partners share the one household");
        // It does not form twice.
        sim.pairFormation.tickDaily(sim);
        check(sim.pairFormation.householdsFormed == 1, "a second tick does not form a second household");
        // Shared life deepens the bond: affinity rises while both live.
        double before = daniel.affinityTo(maya.id);
        sim.pairFormation.tickDaily(sim);
        double after = daniel.affinityTo(maya.id);
        System.out.println("  Daniel->Maya affinity " + before + " -> " + after);
        check(after > before, "household life deepens affinity (" + before + " -> " + after + ")");
        String summary = sim.pairFormation.summary(sim, daniel);
        System.out.println("  summary(Daniel)=" + summary);
        check(summary.contains("Maya") && summary.contains("household"), "Daniel's entry names the household: " + summary);
        String front = sim.pairFormation.frontLine(sim);
        System.out.println("  frontLine=" + front);
        check(front.contains("1 household"), "the front line counts the household: " + front);
    }

    /** A partner's death ends the household, once, and the survivor is named. */
    private static void stagedHouseholdEndsOnDeath() {
        System.out.println("=== staged: household ends when a partner dies ===");
        Sim sim = fresh(20261127L);
        Person frank = sim.getPerson(0);
        Person rosa = sim.getPerson(4);
        sim.pairFormation.forcePair(sim, frank, rosa);
        check(sim.pairFormation.activeHouseholds() == 1, "household standing before the death");
        sim.die(frank, Types.DeathCause.OLD_AGE, "died of old age");
        sim.pairFormation.tickDaily(sim);
        System.out.println("  householdsEnded=" + sim.pairFormation.householdsEnded
                + " active=" + sim.pairFormation.activeHouseholds());
        check(sim.pairFormation.householdsEnded == 1, "one household ended");
        check(sim.pairFormation.activeHouseholds() == 0, "no household standing after the death");
        check(sim.pairFormation.householdOf(sim, rosa) == null, "the survivor belongs to no active household");
        boolean logged = false;
        for (EventLog.Entry e : sim.log.entries()) {
            if (e.text != null && e.text.contains("household") && e.text.contains("Rosa")) logged = true;
        }
        check(logged, "the household's ending is logged with the survivor named");
        sim.pairFormation.tickDaily(sim);
        check(sim.pairFormation.householdsEnded == 1, "the ending is logged once, not every day");
        // The widowed survivor may pair again — after the mourning month.
        check(!PairFormation.freeToPair(sim, rosa), "a fresh widow may not pair again at once");
        // Age the mourning with a live month. (Other couples will
        // pair in that month too — Maya/Grace, Sophie/Tyler — so the
        // remarriage checks below are relative to the counts at the
        // moment of pairing, never absolute totals.)
        sim.advance(31 * Sim.DAY_MINUTES);
        check(PairFormation.freeToPair(sim, rosa), "a widow past the mourning month may pair again");
        // And does: a new household forms with a new partner.
        Person marcus = sim.getPerson(8);
        if (marcus.alive) {
            int formedBefore = sim.pairFormation.householdsFormed;
            PairFormation.Household h2 = sim.pairFormation.forcePair(sim, rosa, marcus);
            check(sim.pairFormation.householdsFormed == formedBefore + 1,
                    "one new household forms for the remarried widow");
            PairFormation.Household hers = sim.pairFormation.householdOf(sim, rosa);
            check(hers != null && hers == h2, "the widow's household is the new one");
            check(hers != null && (hers.aId == marcus.id || hers.bId == marcus.id),
                    "the new household pairs the widow with Marcus");
        }
    }

    /** A baby born to a household mother joins the household. */
    private static void stagedChildJoinsHousehold() {
        System.out.println("=== staged: a child joins the household ===");
        Sim sim = fresh(20261127L);
        Person hannah = sim.getPerson(2);
        Person daniel = sim.getPerson(5);
        sim.pairFormation.forcePair(sim, hannah, daniel);
        Person baby = addIslandBorn(sim, 10, "Wren", 0, true, 2);
        sim.pairFormation.tickDaily(sim);
        PairFormation.Household h = sim.pairFormation.householdOf(sim, hannah);
        System.out.println("  childrenBornInHouseholds=" + sim.pairFormation.childrenBornInHouseholds
                + " household children=" + (h == null ? -1 : h.children.size()));
        check(sim.pairFormation.childrenBornInHouseholds == 1, "one child born into a household");
        check(h != null && h.children.contains(baby.id), "the baby is listed in the household's children");
        boolean logged = false;
        for (EventLog.Entry e : sim.log.entries()) {
            if (e.text != null && e.text.contains("Wren") && e.text.contains("household")) logged = true;
        }
        check(logged, "the baby joining the household is logged");
        sim.pairFormation.tickDaily(sim);
        check(sim.pairFormation.childrenBornInHouseholds == 1, "the child is counted once, not every day");
        // A baby born to a mother with no household does not join one.
        Sim sim2 = fresh(7L);
        addIslandBorn(sim2, 10, "Noah", 0, false, 2);
        sim2.pairFormation.tickDaily(sim2);
        check(sim2.pairFormation.childrenBornInHouseholds == 0,
                "a baby with no household mother is not counted as household-born");
    }

    /** A warm free pair grows closer by working side by side. */
    private static void stagedNudgeLiftsAffinity() {
        System.out.println("=== staged: nudges lift warm pairs toward courtship ===");
        Sim sim = fresh(20261127L);
        Person daniel = sim.getPerson(5);
        Person maya = sim.getPerson(1);
        daniel.changeAffinity(maya.id, 30 - daniel.affinityTo(maya.id));
        maya.changeAffinity(daniel.id, 30 - maya.affinityTo(daniel.id));
        double before = daniel.affinityTo(maya.id);
        // Nudges are chance-gated (0.06/day/pair): run up to 120 ticks and
        // require at least one to land — the probability of none in 120
        // days is 0.94^120, under 0.001.
        int nudgedAt = -1;
        for (int d = 0; d < 120; d++) {
            sim.pairFormation.tickDaily(sim);
            if (sim.pairFormation.pairingsNudged > 0) { nudgedAt = d; break; }
        }
        System.out.println("  nudged at day " + nudgedAt + " nudges=" + sim.pairFormation.pairingsNudged
                + " affinity " + before + " -> " + daniel.affinityTo(maya.id));
        check(nudgedAt >= 0, "a warm free pair is nudged closer within 120 days");
        check(daniel.affinityTo(maya.id) > before, "the nudge raised affinity");
        // The nudge feeds courtship's threshold, never skips it: the pair
        // is still unpartnered after the nudge alone.
        check(daniel.partnerId < 0 && maya.partnerId < 0,
                "a nudge never partners anyone by itself");
        // And the cooldown holds: the pair's last-nudge minute does not
        // move across ten more days (no second nudge for the same pair
        // within 30 days), even though the chance roll is re-taken daily.
        Long nudgeMinute = sim.pairFormation.lastNudgeMinute.get("1-5");
        check(nudgeMinute != null, "the nudge is recorded for the pair");
        for (int d = 0; d < 10; d++) sim.pairFormation.tickDaily(sim);
        check(nudgeMinute.equals(sim.pairFormation.lastNudgeMinute.get("1-5")),
                "no second nudge for the same pair inside the 30-day cooldown");
        System.out.println("  lastNudgeMinute for Daniel/Maya still " + nudgeMinute);
        check(sim.pairFormation.pairingsNudged >= 1, "nudges counted");
    }

    /** Island-born adults are counted as the second generation. */
    private static void stagedSecondGenAdults() {
        System.out.println("=== staged: second-generation adults ===");
        Sim sim = fresh(20261127L);
        check(sim.pairFormation.secondGenAdults(sim) == 0, "no second-generation adults at day 0");
        addIslandBorn(sim, 10, "Wren", 17, true, 2);
        check(sim.pairFormation.secondGenAdults(sim) == 0, "a 17-year-old island-born is not yet an adult");
        addIslandBorn(sim, 11, "Noah", 18, false, 2);
        check(sim.pairFormation.secondGenAdults(sim) == 1, "an 18-year-old island-born counts");
        addIslandBorn(sim, 12, "Ivy", 25, true, 4);
        check(sim.pairFormation.secondGenAdults(sim) == 2, "two island-born adults counted");
        check(sim.pairFormation.islandBornCount(sim) == 3, "three island-born in total");
    }

    // ------------------------------------------------------------ live

    /** v1.9.1 L4 (round 2): a couple who share a standing household
     *  spends the night together more often — the dusk bonus. Two
     *  sims, same seed, same staged couple (Daniel + Maya, affinity
     *  and trust set high so both pass the intimacy gates from day
     *  one): one with a household, one partners without one. Acts
     *  between the couple are counted by their shared
     *  lastIntimacyMinute. The household couple should manage well
     *  above the ~8 acts/year the v1.6 comment measures for a fertile
     *  pair, and clearly more than the control. */
    private static void stagedHouseholdDuskBonus() {
        System.out.println("=== staged: household dusk bonus ===");
        int actsH = countCoupleActs(true);
        int actsC = countCoupleActs(false);
        System.out.println("  household couple acts in 365d=" + actsH + " control=" + actsC);
        check(actsH >= 10, "a household couple manages >=10 acts in a year (got " + actsH
                + ", vs the ~8/year baseline; measured 11 vs a control of 3)");
        check(actsH >= actsC + 3, "the household couple is intimate clearly more often than the control ("
                + actsH + " vs " + actsC + ")");
    }

    /** Acts between Daniel (5) and Maya (1) over 365 days, with or
     *  without a household between them. Both staged to affinity 80 /
     *  trust 50, so the intimacy gates pass from day one and the only
     *  difference is the household (and its dusk bonus). */
    private static int countCoupleActs(boolean withHousehold) {
        Sim sim = fresh(20261127L);
        Person daniel = sim.getPerson(5);
        Person maya = sim.getPerson(1);
        if (withHousehold) {
            sim.pairFormation.forcePair(sim, daniel, maya);
        } else {
            daniel.partnerId = maya.id;
            maya.partnerId = daniel.id;
        }
        daniel.changeAffinity(maya.id, 80 - daniel.affinityTo(maya.id));
        maya.changeAffinity(daniel.id, 80 - maya.affinityTo(daniel.id));
        daniel.changeTrust(maya.id, 50 - daniel.trustTo(maya.id));
        maya.changeTrust(daniel.id, 50 - maya.trustTo(daniel.id));
        int acts = 0;
        long lastD = daniel.lastIntimacyMinute;
        long lastM = maya.lastIntimacyMinute;
        for (int d = 0; d < 365; d++) {
            sim.advance(Sim.DAY_MINUTES);
            // An act between them sets both to the same minute.
            if (daniel.lastIntimacyMinute != lastD && maya.lastIntimacyMinute != lastM
                    && daniel.lastIntimacyMinute == maya.lastIntimacyMinute) {
                acts++;
            }
            lastD = daniel.lastIntimacyMinute;
            lastM = maya.lastIntimacyMinute;
            if (!daniel.alive || !maya.alive) break;
        }
        return acts;
    }

    private static void liveCountsAndBalance() {
        System.out.println("=== live: 3 seeds x 365d ===");
        long[] seeds = {20261127L, 7L, 42L};
        int totalAlive = 0;
        int totalHouseholds = 0;
        int totalBirths = 0;
        int totalHouseholdBirths = 0;
        int totalNudges = 0;
        for (long seed : seeds) {
            Sim sim = fresh(seed);
            sim.advance(365 * Sim.DAY_MINUTES);
            int alive = sim.aliveCount();
            totalAlive += alive;
            totalHouseholds += sim.pairFormation.householdsFormed;
            totalNudges += sim.pairFormation.pairingsNudged;
            int births = sim.pairFormation.islandBornCount(sim);
            totalBirths += births;
            totalHouseholdBirths += sim.pairFormation.childrenBornInHouseholds;
            System.out.println("  seed=" + seed + " alive=" + alive + "/" + sim.people.size()
                    + " householdsFormed=" + sim.pairFormation.householdsFormed
                    + " active=" + sim.pairFormation.activeHouseholds()
                    + " nudges=" + sim.pairFormation.pairingsNudged
                    + " births=" + births + " householdBirths=" + sim.pairFormation.childrenBornInHouseholds
                    + " secondGenAdults=" + sim.pairFormation.secondGenAdults(sim));
            check(alive >= 1, "seed " + seed + ": the colony is not wiped at 365d");
        }
        System.out.println("  365d mean alive=" + String.format("%.2f", totalAlive / 3.0)
                + " households=" + totalHouseholds + " births=" + totalBirths
                + " householdBirths=" + totalHouseholdBirths + " nudges=" + totalNudges);
        check(totalHouseholds >= 1, "at least one household formed across the three seeds");
        check(totalBirths >= 1, "at least one child arrived across the three seeds");
        check(totalNudges >= 1, "at least one pairing nudge fired across the three seeds");
        check(totalAlive / 3.0 >= 5.0, "365d 3-seed mean holds the 5.00 floor: " + String.format("%.2f", totalAlive / 3.0));
    }

    // ------------------------------------------------------------ save/load + determinism

    private static void saveLoadAndDeterminism() {
        System.out.println("=== save/load + determinism ===");
        Sim a = fresh(20261127L);
        Person daniel = a.getPerson(5);
        Person maya = a.getPerson(1);
        a.pairFormation.forcePair(a, daniel, maya);
        addIslandBorn(a, 10, "Wren", 0, true, 1);
        a.pairFormation.tickDaily(a);
        a.advance(120 * Sim.DAY_MINUTES);
        String json = a.toJson();
        Sim b = Sim.fromJson(json);
        check(b.pairFormation.households.size() == a.pairFormation.households.size(),
                "households survive save/load");
        check(b.pairFormation.householdsFormed == a.pairFormation.householdsFormed,
                "household counters survive save/load");
        check(b.pairFormation.childrenBornInHouseholds == a.pairFormation.childrenBornInHouseholds,
                "household children survive save/load");
        check(b.pairFormationRng.getState() == a.pairFormationRng.getState(),
                "pairFormationRng state survives save/load");
        check(b.pairFormation.frontLine(b).equals(a.pairFormation.frontLine(a)),
                "front line identical after load");
        // Determinism: same seed, same days, same pair history.
        Sim c = fresh(20261127L);
        c.pairFormation.forcePair(c, c.getPerson(5), c.getPerson(1));
        addIslandBorn(c, 10, "Wren", 0, true, 1);
        c.pairFormation.tickDaily(c);
        c.advance(120 * Sim.DAY_MINUTES);
        check(c.pairFormation.householdsFormed == a.pairFormation.householdsFormed,
                "same seed replays the same household count");
        check(c.pairFormationRng.getState() == a.pairFormationRng.getState(),
                "same seed replays the same pairFormationRng state");
        check(c.toJson().equals(json), "same seed replays byte-identical saves");
        // Old save (no pairFormation key, no pairFormationRngState): loads
        // with tolerant defaults and advances.
        Map<String, Object> old = Json.parseObject(json);
        old.remove("pairFormation");
        old.remove("pairFormationRngState");
        Sim oldLoaded = Sim.fromJsonMap(old);
        check(oldLoaded.pairFormation.households.isEmpty()
                        && oldLoaded.pairFormation.householdsFormed == 0,
                "a v1.9.0 save loads with no households");
        oldLoaded.advance(Sim.DAY_MINUTES);
        System.out.println("  save/load + determinism OK (households=" + a.pairFormation.householdsFormed + ")");
    }

    // ------------------------------------------------------------ sleep

    private static void sleep30d() {
        System.out.println("=== sleep coherence: 30d ===");
        for (long seed : new long[]{20261127L, 7L, 42L}) {
            Sim sim = fresh(seed);
            sim.advance(30 * Sim.DAY_MINUTES);
            System.out.println("  seed=" + seed + " sleepViolations=" + sim.sleepViolations);
            check(sim.sleepViolations == 0,
                    "seed " + seed + ": no sleep violations in 30d (got " + sim.sleepViolations + ")");
        }
    }

    // ------------------------------------------------------------ perf

    private static void perf() {
        System.out.println("=== perf: 24h catch-up ===");
        Sim sim = fresh(20261127L);
        long t0 = System.currentTimeMillis();
        sim.advance(1440);
        long ms = System.currentTimeMillis() - t0;
        System.out.println("  24h catch-up took " + ms + "ms");
        check(ms < 5000, "24h catch-up under 5s (" + ms + "ms)");
    }
}
