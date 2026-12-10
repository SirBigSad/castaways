package com.castaway.sim.engine;

/**
 * v1.8.8 audit (coordinator-owned, NOT a ship gate): name the latent
 * sleep-violation sites on the 10 Balance10 seeds x 365d with G1 on,
 * so the coordinator gates only the sites the probe actually names
 * and reports the rest to the parent with counts. The asserted release
 * gate is ProbeSleepCoherence (0 on its seed set) — this audit covers
 * the wider live set where the base tree's baseline is nonzero.
 *
 * Run: cd sim && javac -d <classes> $(find src test -name '*.java')
 * && java -cp <classes> com.castaway.sim.engine.AuditV188SleepLatent
 */
public final class AuditV188SleepLatent {

    private static final long START_EPOCH = 1795737600000L; // 2026-11-27 08:00 UTC

    public static void main(String[] args) {
        long[] seeds = {20261127L, 7L, 42L, 99L, 1234L, 555L, 13L, 77L, 2024L, 31337L};
        int total = 0;
        for (long seed : seeds) {
            Sim sim = Sim.create(seed, START_EPOCH);
            sim.advance(365 * Sim.DAY_MINUTES);
            int alive = 0;
            for (Person p : sim.people) if (p.alive) alive++;
            System.out.println("seed=" + seed + " alive=" + alive
                    + " sleepViolations=" + sim.sleepViolations);
            total += sim.sleepViolations;
            for (String s : sim.sleepViolationSamples) {
                System.out.println("  sample: " + s);
            }
        }
        System.out.println("TOTAL sleepViolations across 10 seeds x 365d: " + total);
        System.out.println("AUDIT DONE");
    }
}
