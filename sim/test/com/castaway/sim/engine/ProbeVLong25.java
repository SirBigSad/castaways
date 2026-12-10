package com.castaway.sim.engine;

/**
 * Round-3 longevity diagnostic (MEASUREMENT ONLY): 25-year horizon.
 * Modelled on ProbeVLongevity — same 3 seeds 42/7/99, same START_EPOCH
 * 1795737600000L. Advances 9126 days (25y + 1, same off-by-one reason
 * ProbeVLongevity uses 7301: the daily pass that sees dayNumber N runs
 * when the sim advances into day N+1).
 *
 * <p>Question: does the second generation arrive at 23-25? Round 2 left
 * secondGenAdults=0 at year 20 on all seeds, with the colonies mostly
 * island-born children under 18. This probe reports the same year-20
 * fields at year 25 plus the ages of island-born people alive at 25y.
 * NOT a gate change; NOT shipped in the APK — lives in sim/test/.
 */
public final class ProbeVLong25 {

    private static final long START_EPOCH = 1795737600000L; // 2026-11-27 00:00 UTC (kept from v1.8.0/v1.8.1 gates)
    private static final long[] SEEDS = {42L, 7L, 99L};
    private static final int DAYS_25Y = 9126;

    private static int aliveCount(Sim sim) {
        int n = 0;
        for (Person p : sim.people) if (p.alive) n++;
        return n;
    }

    public static void main(String[] args) throws Exception {
        for (long seed : SEEDS) {
            long t0 = System.currentTimeMillis();
            Sim sim = Sim.create(seed, START_EPOCH);
            sim.advance(DAYS_25Y * Sim.DAY_MINUTES);
            long wallMs = System.currentTimeMillis() - t0;
            int alive = aliveCount(sim);
            int foundersAlive = 0;
            for (Person p : sim.people) if (p.alive && p.id < 10) foundersAlive++;
            int gen2Adults = sim.pairFormation.secondGenAdults(sim);
            int islandBorn = sim.pairFormation.islandBornCount(sim);
            int lexGen = sim.generations.lexicon.generation;
            double mythScore = sim.generations.myth.mythScore;
            int sayings = sim.generations.myth.sayingsAdopted;
            System.out.println("=== seed " + seed + " at year 25 (wall " + (wallMs / 1000) + "s) ===");
            System.out.println("  alive=" + alive + " foundersAlive=" + foundersAlive
                    + " islandBorn=" + islandBorn + " secondGenAdults=" + gen2Adults
                    + " lexGen=" + lexGen + " mythScore=" + mythScore
                    + " sayingsAdopted=" + sayings);
            System.out.println("  island-born alive at 25y (name ageYears):");
            for (Person p : sim.people) {
                if (p.alive && p.motherId >= 0) {
                    System.out.println("    " + p.fullName() + " age=" + p.ageYears
                            + " (motherId=" + p.motherId + ")");
                }
            }
            if (alive <= 0) System.out.println("  colony extinct before year 25");
        }
        System.out.println("\nPROBE DONE");
    }
}
