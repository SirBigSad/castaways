package com.castaway.sim.engine;

/**
 * v1.9.1 longevity gate probe: proves colonies reach year 20+ in live play
 * and that the long-horizon systems actually fire with a living population.
 *
 * <p>NOT shipped in the APK — lives in sim/test/. Slow by design: three
 * seeds x 7300 days (20 years) each. Run:
 * {@code cd sim && javac --release 17 -d /tmp/vlongevity
 * $(find src test -name '*.java') && java -cp /tmp/vlongevity
 * com.castaway.sim.engine.ProbeVLongevity}
 *
 * <p>What "fires" means — each is read WITH a living population, never
 * on the calendar alone (W2 showed lexGen turns on the calendar at day
 * 7300 even with nobody alive, and the myth score grows in dying
 * colonies too):
 * <ul>
 *   <li>lexicon generation 1 — {@code sim.generations.lexicon.generation}
 *       is 1 (GENERATION_YEARS = 20) while people are alive to speak it;
 *   <li>myth drift — the myth has been taken up in living speech,
 *       {@code sim.generations.myth.sayingsAdopted} &gt;= 1;
 *   <li>second-generation adults — island-born people alive at 18+,
 *       {@code sim.pairFormation.secondGenAdults(sim)} &gt;= 1.
 * </ul>
 * Bar: at least 2 of the 3 seeds alive at year 20, and every surviving
 * seed shows all three firings. The 30-year gate remains a separate,
 * still-open goal — this probe does not claim it.
 */
public final class ProbeVLongevity {

    private static final long START_EPOCH = 1795737600000L; // 2026-11-27 00:00 UTC (kept from v1.8.0/v1.8.1 gates)
    private static final long[] SEEDS = {42L, 7L, 99L};
    // 7301 days, not 7300: the lexicon generation turns on the daily
    // pass of day 7301 (currentGeneration is dayNumber/7300, and the
    // pass that sees dayNumber 7300 runs when the sim advances into
    // day 7301). Reading at exactly 7300 days sees generation 0 even
    // with a living population — a probe off-by-one, not an engine bug
    // (verified: seed 42 reads lexGen 0 at 7300d, 1 at 7301d).
    private static final int DAYS_20Y = 7301;
    private static int failures = 0;

    private static void check(boolean ok, String msg) {
        if (!ok) {
            failures++;
            System.out.println("FAIL: " + msg);
        }
    }

    private static int aliveCount(Sim sim) {
        int n = 0;
        for (Person p : sim.people) if (p.alive) n++;
        return n;
    }

    public static void main(String[] args) throws Exception {
        int survived = 0;
        for (long seed : SEEDS) {
            long t0 = System.currentTimeMillis();
            Sim sim = Sim.create(seed, START_EPOCH);
            sim.advance(DAYS_20Y * Sim.DAY_MINUTES);
            long wallMs = System.currentTimeMillis() - t0;
            int alive = aliveCount(sim);
            int foundersAlive = 0;
            for (Person p : sim.people) if (p.alive && p.id < 10) foundersAlive++;
            int gen2Adults = sim.pairFormation.secondGenAdults(sim);
            int islandBorn = sim.pairFormation.islandBornCount(sim);
            int lexGen = sim.generations.lexicon.generation;
            double mythScore = sim.generations.myth.mythScore;
            int sayings = sim.generations.myth.sayingsAdopted;
            System.out.println("=== seed " + seed + " at year 20 (wall " + (wallMs / 1000) + "s) ===");
            System.out.println("  alive=" + alive + " foundersAlive=" + foundersAlive
                    + " islandBorn=" + islandBorn + " secondGenAdults=" + gen2Adults
                    + " lexGen=" + lexGen + " mythScore=" + mythScore
                    + " sayingsAdopted=" + sayings);
            if (alive <= 0) {
                System.out.println("  colony extinct before year 20");
                continue;
            }
            survived++;
            check(lexGen >= 1, "seed " + seed + ": lexicon generation 1 turned with a living population (got " + lexGen + ")");
            check(sayings >= 1, "seed " + seed + ": myth drift — sayings adopted in living speech (got " + sayings + ")");
            check(gen2Adults >= 1, "seed " + seed + ": second-generation adults alive (got " + gen2Adults + ")");
        }
        System.out.println("=== gate: " + survived + " of " + SEEDS.length + " seeds alive at year 20 ===");
        check(survived >= 2, "longevity gate: at least 2 of 3 seeds reach year 20 alive (got " + survived + ")");
        System.out.println("\nPROBE DONE — " + (failures == 0 ? "ALL CHECKS PASSED"
                : failures + " CHECK(S) FAILED"));
        if (failures > 0) throw new AssertionError(failures + " probe check(s) failed");
    }
}
