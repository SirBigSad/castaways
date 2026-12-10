package com.castaway.sim.engine;

/**
 * v1.7.6 coordinator audit #3 (NOT a release gate, NOT shipped): is the
 * 540-day aged-elder starvation cliff seed-specific fate or systematic?
 * Runs the ProbeV17EndsOfLife section (B) scenario (Frank 82, Grace 76)
 * on 6 seeds with G1 ON for 540 days each, and reports survival.
 *
 * Run: cd sim && javac --release 17 -d /tmp/v176audit3
 * $(find src test -name '*.java') && java -cp /tmp/v176audit3
 * com.castaway.sim.engine.AuditV176c
 */
public final class AuditV176c {

    private static final long START_EPOCH = 1795737600000L; // 2026-11-27 08:00 UTC

    public static void main(String[] args) {
        long[] seeds = {20261127L, 7L, 42L, 99L, 1234L, 555L};
        for (long seed : seeds) {
            Sim sim = Sim.create(seed, START_EPOCH);
            Person frank = sim.getPerson(0);
            Person grace = sim.getPerson(6);
            frank.ageYears = 82;
            grace.ageYears = 76;
            sim.advance(540 * Sim.DAY_MINUTES);
            StringBuilder deaths = new StringBuilder();
            for (Person p : sim.people) {
                if (!p.alive) {
                    if (deaths.length() > 0) deaths.append(", ");
                    deaths.append(p.firstName).append("/d").append(p.deathMinute / Sim.DAY_MINUTES + 1)
                            .append("/").append(p.deathCause);
                }
            }
            System.out.println("seed " + seed + ": alive=" + sim.aliveCount() + "/" + sim.people.size()
                    + " dementiaOnsets=" + sim.endsOfLife.dementiaOnsets
                    + " caregivingActs=" + sim.endsOfLife.caregivingActs
                    + " deaths=[" + deaths + "]");
        }
    }
}
