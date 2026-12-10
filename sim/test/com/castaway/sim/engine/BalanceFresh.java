package com.castaway.sim.engine;

/**
 * v1.8.4 seed rotation (run-variety rule, 2026-11-28 ~8:38 AM): the
 * suite keeps re-proving on the same seeds, which is why the team
 * keeps seeing the same story. The fixed-seed core stays for the
 * determinism checks (SimTest, LifeCycleProbe, BalanceProbe,
 * Balance10), but the balance runs get a FRESH seed set here so
 * variety actually gets exercised. Same seeds as ProbeBursts' fresh
 * half, so the rotated set is consistent across probes.
 *
 * <p>Reports total-alive mean and wipes at the requested days, plus
 * the founders mean. Bar: 0 wipes. The 5-8 founders band is the
 * 10-seed gate's (BalanceProbe + Balance10); this probe's job is to
 * prove fresh seeds do not collapse or wipe, not to re-derive the
 * band.
 *
 * <p>NOT shipped in the APK — lives in sim/test/.
 * Usage: java -cp &lt;classes&gt; com.castaway.sim.engine.BalanceFresh [days]
 */
public final class BalanceFresh {
    public static void main(String[] args) {
        int days = args.length > 0 ? Integer.parseInt(args[0]) : 30;
        long[] seeds = {20261128L, 20261129L, 20261130L, 20261131L, 777L};
        int total = 0, foundersTotal = 0, wipes = 0;
        for (long seed : seeds) {
            Sim sim = Sim.create(seed, 1795737600000L);
            sim.advance(days * Sim.DAY_MINUTES);
            int alive = sim.aliveCount();
            int founders = 0;
            for (Person p : sim.people) if (p.alive && p.id < 10) founders++;
            total += alive;
            foundersTotal += founders;
            if (alive == 0) wipes++;
            StringBuilder deaths = new StringBuilder();
            for (Person p : sim.people) {
                if (!p.alive && !p.departed) {
                    deaths.append(p.firstName).append("/d").append(p.deathMinute / Sim.DAY_MINUTES + 1)
                            .append("/").append(p.deathCause).append(" ");
                }
            }
            System.out.println("seed=" + seed + " alive=" + alive + "/" + sim.people.size()
                    + " founders=" + founders + " deaths=[" + deaths.toString().trim() + "]");
        }
        System.out.println("BALANCEFRESH days=" + days + " mean=" + String.format("%.2f", total / 5.0)
                + " foundersMean=" + String.format("%.2f", foundersTotal / 5.0)
                + " wipes=" + wipes);
        if (wipes > 0) throw new AssertionError(wipes + " wipe(s) on fresh seeds at " + days + "d");
    }
}
