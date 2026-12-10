package com.castaway.sim.engine;

/**
 * Coordinator scratch runner (NOT part of the tree, NOT shipped): the
 * 4 extra seeds that take BalanceProbe's 6-seed set to the 10 seeds the
 * v1.7 integration checklist requires, at 30/60/365 days. Compile against
 * the probe classes: javac -cp /tmp/v17final -d /tmp/v17final Balance10.java
 * Usage: java -cp /tmp/v17final com.castaway.sim.engine.Balance10 [days]
 */
public final class Balance10 {
    public static void main(String[] args) {
        int days = args.length > 0 ? Integer.parseInt(args[0]) : 30;
        long[] seeds = {13L, 77L, 2024L, 31337L};
        int total = 0, wipes = 0;
        for (long seed : seeds) {
            Sim sim = Sim.create(seed, 1795737600000L);
            sim.advance(days * Sim.DAY_MINUTES);
            int alive = sim.aliveCount();
            total += alive;
            if (alive == 0) wipes++;
            StringBuilder deaths = new StringBuilder();
            for (Person p : sim.people) {
                if (!p.alive && !p.departed) {
                    deaths.append(p.firstName).append("/d").append(p.deathMinute / Sim.DAY_MINUTES + 1)
                            .append("/").append(p.deathCause).append(" ");
                }
            }
            System.out.println("seed=" + seed + " alive=" + alive + "/" + sim.people.size()
                    + " deaths=[" + deaths.toString().trim() + "]");
        }
        System.out.println("BALANCE10 days=" + days + " mean=" + String.format("%.2f", total / 4.0)
                + " wipes=" + wipes);
    }
}
