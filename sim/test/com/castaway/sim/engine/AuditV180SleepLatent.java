package com.castaway.sim.engine;

/**
 * v1.8.0 audit (coordinator-owned, NOT a ship gate): verify the G6
 * worker's latent-sleep-violation finding — long 365d runs on the live
 * seeds show a handful of sleepViolations from pre-existing systems
 * (DarkDeeds, Skills, Customs, FactionLife) that ProbeSleepCoherence's
 * seed set does not hit. Prints the counter + samples per seed so the
 * parent gets numbers, not a rumor. Audit-only, never shipped.
 *
 * Run: cd sim && javac --release 17 -d /tmp/v180audit
 * $(find src test -name '*.java') && java -cp /tmp/v180audit
 * com.castaway.sim.engine.AuditV180SleepLatent
 */
public final class AuditV180SleepLatent {

    private static final long START_EPOCH = 1795737600000L; // 2026-11-27 08:00 UTC

    public static void main(String[] args) {
        long[] seeds = {20261127L, 42L, 99L};
        for (long seed : seeds) {
            Sim sim = Sim.create(seed, START_EPOCH);
            sim.advance(365 * Sim.DAY_MINUTES);
            int alive = 0;
            for (Person p : sim.people) if (p.alive) alive++;
            System.out.println("seed=" + seed + " alive=" + alive
                    + " sleepViolations=" + sim.sleepViolations);
            for (String s : sim.sleepViolationSamples) {
                System.out.println("  sample: " + s);
            }
        }
        System.out.println("AUDIT DONE");
    }
}
