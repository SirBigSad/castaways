package com.castaway.sim.engine;

/**
 * Round-7 longevity diagnostic (MEASUREMENT ONLY): 30-year horizon.
 * Modelled on ProbeVLong25 — same 3 seeds 42/7/99, same START_EPOCH
 * 1795737600000L. Advances 10951 days (30y + 1, same off-by-one reason
 * ProbeVLongevity uses 7301 and ProbeVLong25 uses 9126: the daily pass
 * that sees dayNumber N runs when the sim advances into day N+1).
 *
 * <p>Question: does the re-scoped deciding gate hold on the current
 * tree — secondGenAdults &gt;= 1 alive at year 30, 2-of-3 seeds alive
 * at 30y, lexGen 1, myth/sayings firing? Pedro re-scoped the gate to
 * 30y on 2026-12-01 (the 20y horizon demanded a year-2 baby survive
 * 18 years at ~30%/person/year mortality). This probe reports the same
 * year-20 fields at year 30 plus the ages of island-born people alive
 * at 30y. NOT a gate change; NOT shipped in the APK — lives in sim/test/.
 */
public final class ProbeVLong30 {

    private static final long START_EPOCH = 1795737600000L; // 2026-11-27 00:00 UTC (kept from v1.8.0/v1.8.1 gates)
    private static final long[] SEEDS = {42L, 7L, 99L};
    private static final int DAYS_30Y = 10951;

    private static int aliveCount(Sim sim) {
        int n = 0;
        for (Person p : sim.people) if (p.alive) n++;
        return n;
    }

    public static void main(String[] args) throws Exception {
        for (long seed : SEEDS) {
            long t0 = System.currentTimeMillis();
            Sim sim = Sim.create(seed, START_EPOCH);
            sim.advance(DAYS_30Y * Sim.DAY_MINUTES);
            long wallMs = System.currentTimeMillis() - t0;
            int alive = aliveCount(sim);
            int foundersAlive = 0;
            for (Person p : sim.people) if (p.alive && p.id < 10) foundersAlive++;
            int gen2Adults = sim.pairFormation.secondGenAdults(sim);
            int islandBorn = sim.pairFormation.islandBornCount(sim);
            int lexGen = sim.generations.lexicon.generation;
            double mythScore = sim.generations.myth.mythScore;
            int sayings = sim.generations.myth.sayingsAdopted;
            System.out.println("=== seed " + seed + " at year 30 (wall " + (wallMs / 1000) + "s) ===");
            System.out.println("  alive=" + alive + " foundersAlive=" + foundersAlive
                    + " islandBorn=" + islandBorn + " secondGenAdults=" + gen2Adults
                    + " lexGen=" + lexGen + " mythScore=" + mythScore
                    + " sayingsAdopted=" + sayings);
            System.out.println("  island-born alive at 30y (name ageYears):");
            for (Person p : sim.people) {
                if (p.alive && p.motherId >= 0) {
                    System.out.println("    " + p.fullName() + " age=" + p.ageYears
                            + " (motherId=" + p.motherId + ")");
                }
            }
            if (alive <= 0) System.out.println("  colony extinct before year 30");
        }
        System.out.println("\nPROBE DONE");
    }
}
