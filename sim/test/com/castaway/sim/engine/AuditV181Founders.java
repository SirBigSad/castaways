package com.castaway.sim.engine;

/**
 * v1.8.1 audit (coordinator-owned, NOT a ship gate): founders-alive
 * per seed for the standard 10-seed balance set, so the 365d band
 * (founders mean 5-8) can be judged on founders, not total alive.
 * Audit-only, never shipped.
 *
 * Run: cd sim && javac --release 17 -d /tmp/v181audit
 * $(find src test -name '*.java') && java -cp /tmp/v181audit
 * com.castaway.sim.engine.AuditV181Founders
 */
public final class AuditV181Founders {

    private static final long START_EPOCH = 1795737600000L; // 2026-11-27 08:00 UTC

    public static void main(String[] args) {
        long[] seeds = {20261127L, 7L, 42L, 99L, 1234L, 555L, 13L, 77L, 2024L, 31337L};
        int foundersTotal = 0;
        int aliveTotal = 0;
        int wipes = 0;
        for (long seed : seeds) {
            Sim sim = Sim.create(seed, START_EPOCH);
            sim.advance(365 * Sim.DAY_MINUTES);
            int alive = 0;
            int founders = 0;
            for (Person p : sim.people) {
                if (p.alive) {
                    alive++;
                    if (p.id < 10) founders++;
                }
            }
            foundersTotal += founders;
            aliveTotal += alive;
            if (alive == 0) wipes++;
            System.out.println("seed=" + seed + " alive=" + alive + " founders=" + founders);
        }
        System.out.println("FOUNDERS mean=" + (foundersTotal / 10.0)
                + " alive mean=" + (aliveTotal / 10.0) + " wipes=" + wipes);
        System.out.println("AUDIT DONE");
    }
}
