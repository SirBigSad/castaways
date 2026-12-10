package com.castaway.sim.engine;

import java.util.HashSet;
import java.util.Set;

/**
 * v1.9.1 gate probe: proves the SHIPPED build contains all four longevity
 * systems (L1 food preserving, L2 fire keeping, L3 treatment, L4 pair
 * formation) plus both v1.9.1 wart fixes, and that the four systems
 * actually move in live play.
 *
 * <p>NOT shipped in the APK — lives in sim/test/. Run:
 * {@code cd sim && javac --release 17 -d /tmp/vlonggate
 * $(find src test -name '*.java') && java -cp /tmp/vlonggate
 * com.castaway.sim.engine.ProbeVLongGate}
 *
 * <p>L1 is the quiet one in live 365d: smoking needs surplus + lit fire
 * + raw fish/meat, so its meal counters can be small on a given seed.
 * Its tick is proven by preserveDays (incremented every day someone
 * can preserve); the meal counters are printed, and the move check
 * gates on preserved meals actually existing in store.
 */
public final class ProbeVLongGate {

    private static final long START_EPOCH = 1795737600000L; // 2026-11-27 00:00 UTC (kept from v1.8.0/v1.8.1 gates)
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

    public static void main(String[] args) throws Exception {
        flags();
        Sim s30 = fresh(20261127L);
        s30.advance(30 * Sim.DAY_MINUTES);
        System.out.println("=== longevity systems move (30d, seed 20261127) ===");
        System.out.println("  alive=" + aliveCount(s30) + " logDups=" + countDups(s30));
        check(countDups(s30) == 0, "uniqueness: 0 exact duplicate log lines in 30d");
        check(aliveCount(s30) >= 9, "30d balance: at least 9 alive (got " + aliveCount(s30) + ")");

        Sim s365 = fresh(42L);
        s365.advance(365 * Sim.DAY_MINUTES);
        System.out.println("=== longevity systems move (365d, seed 42) ===");
        shippedMove(s365);
        System.out.println("  alive=" + aliveCount(s365) + " foundersAlive=" + foundersAliveCount(s365)
                + " logDups=" + countDups(s365));
        check(countDups(s365) == 0, "uniqueness: 0 exact duplicate log lines in 365d");
        // Single-seed range, NOT the mean band: the 5-8 band is the
        // 10-seed mean (Balance10). A single seed at 4 is established
        // variance. The range applies to FOUNDERS (ids 0-9).
        check(foundersAliveCount(s365) >= 4 && foundersAliveCount(s365) <= 8,
                "365d single-seed founders alive in 4-8 (got " + foundersAliveCount(s365)
                        + " of 10 founders, " + aliveCount(s365) + " total alive)");

        // Save/load round-trip keeps the four systems' state: exact right
        // after load, then monotonic (counters only grow) after +1d.
        // (Sim.toJson() already returns the stringified save — do NOT
        // Json.stringify it again, or fromJson gets a quoted string.)
        String json = s365.toJson();
        Sim loaded = Sim.fromJson(json);
        check(loaded.foodPreserving.preserveDays == s365.foodPreserving.preserveDays,
                "migration: foodPreserving state survives save/load");
        check(loaded.fireKeeping.daysBanked == s365.fireKeeping.daysBanked,
                "migration: fireKeeping state survives save/load");
        check(loaded.treatment.treatmentsGiven == s365.treatment.treatmentsGiven,
                "migration: treatment state survives save/load");
        check(loaded.pairFormation.householdsFormed == s365.pairFormation.householdsFormed,
                "migration: pairFormation state survives save/load");
        loaded.advance(Sim.DAY_MINUTES);
        check(loaded.foodPreserving.preserveDays >= s365.foodPreserving.preserveDays,
                "migration: foodPreserving state holds after +1d");
        check(loaded.fireKeeping.daysBanked >= s365.fireKeeping.daysBanked,
                "migration: fireKeeping state holds after +1d");
        check(loaded.treatment.treatmentsGiven >= s365.treatment.treatmentsGiven,
                "migration: treatment state holds after +1d");
        check(loaded.pairFormation.householdsFormed >= s365.pairFormation.householdsFormed,
                "migration: pairFormation state holds after +1d");

        System.out.println("\nPROBE DONE — " + (failures == 0 ? "ALL CHECKS PASSED"
                : failures + " CHECK(S) FAILED"));
        if (failures > 0) throw new AssertionError(failures + " probe check(s) failed");
    }

    private static void flags() {
        System.out.println("=== release flags (Sim.java) ===");
        check(Sim.VLONG_L1_PRESERVE, "L1 food preserving flag is true");
        check(Sim.VLONG_L2_FIREKEEP, "L2 fire keeping flag is true");
        check(Sim.VLONG_L3_TREATMENT, "L3 treatment flag is true");
        check(Sim.VLONG_L4_PAIRS, "L4 pair formation flag is true");
    }

    /** The shipped longevity systems must actually do things in live play. */
    private static void shippedMove(Sim sim) {
        // L1 Food preserving. preserveDays proves the tick runs; the meal
        // counters prove food actually got put by.
        int preserved = sim.foodPreserving.mealsSmoked + sim.foodPreserving.mealsCached
                + sim.foodPreserving.mealsFetched;
        check(sim.foodPreserving.preserveDays > 100,
                "L1 ticks: preserveDays=" + sim.foodPreserving.preserveDays);
        System.out.println("  L1: smoked=" + sim.foodPreserving.mealsSmoked
                + " cached=" + sim.foodPreserving.mealsCached
                + " fetched=" + sim.foodPreserving.mealsFetched
                + " raids=" + sim.foodPreserving.cachesRaided
                + " preserveDays=" + sim.foodPreserving.preserveDays);
        check(preserved > 0, "L1 moves: preserved meals exist (got " + preserved + ")");
        // L2 Fire keeping.
        check(sim.fireKeeping.daysBanked > 0,
                "L2 moves: daysBanked=" + sim.fireKeeping.daysBanked
                        + " banked=" + sim.fireKeeping.timesBanked
                        + " relits=" + sim.fireKeeping.timesRelitFromEmbers
                        + " lost=" + sim.fireKeeping.timesLost);
        System.out.println("  L2: daysBanked=" + sim.fireKeeping.daysBanked
                + " banked=" + sim.fireKeeping.timesBanked
                + " relits=" + sim.fireKeeping.timesRelitFromEmbers
                + " lost=" + sim.fireKeeping.timesLost
                + " signal=" + sim.fireKeeping.timesRelitSignal);
        // L3 Treatment.
        check(sim.treatment.treatmentsGiven > 0,
                "L3 moves: treatmentsGiven=" + sim.treatment.treatmentsGiven
                        + " infections=" + sim.treatment.infectionsTreated
                        + " fevers=" + sim.treatment.feversBroken
                        + " wounds=" + sim.treatment.woundsDressed
                        + " births=" + sim.treatment.birthsAttended);
        System.out.println("  L3: treatments=" + sim.treatment.treatmentsGiven
                + " infections=" + sim.treatment.infectionsTreated
                + " fevers=" + sim.treatment.feversBroken
                + " wounds=" + sim.treatment.woundsDressed
                + " birthsAttended=" + sim.treatment.birthsAttended
                + " loreLost=" + sim.treatment.knowledgeLostEvents);
        // L4 Pair formation.
        check(sim.pairFormation.householdsFormed > 0,
                "L4 moves: householdsFormed=" + sim.pairFormation.householdsFormed
                        + " standing=" + sim.pairFormation.activeHouseholds()
                        + " childrenInHouseholds=" + sim.pairFormation.childrenBornInHouseholds
                        + " islandBorn=" + sim.pairFormation.islandBornCount(sim));
        System.out.println("  L4: formed=" + sim.pairFormation.householdsFormed
                + " standing=" + sim.pairFormation.activeHouseholds()
                + " ended=" + sim.pairFormation.householdsEnded
                + " childrenInHouseholds=" + sim.pairFormation.childrenBornInHouseholds
                + " islandBornAdults=" + sim.pairFormation.secondGenAdults(sim));
    }

    private static int aliveCount(Sim sim) {
        int n = 0;
        for (Person p : sim.people) if (p.alive) n++;
        return n;
    }

    /** Founders only (ids 0-9): babies and far-island strangers get ids >= 10. */
    private static int foundersAliveCount(Sim sim) {
        int n = 0;
        for (Person p : sim.people) if (p.alive && p.id < 10) n++;
        return n;
    }

    private static int countDups(Sim sim) {
        Set<String> seen = new HashSet<>();
        int dups = 0;
        for (EventLog.Entry e : sim.log.entries()) {
            if (e.text == null) continue;
            if (!seen.add(e.text)) dups++;
        }
        return dups;
    }
}
