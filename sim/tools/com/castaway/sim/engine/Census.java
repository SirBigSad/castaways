package com.castaway.sim.engine;

import java.util.*;

/** Many-seed demographic census. Measurement only; not shipped.
 *  args: years seed [seed...]. One line per seed-year, then a death table. */
public final class Census {
    private static final long START_EPOCH = 1795737600000L;
    static int fertile(Sim sim, boolean partnered) {
        int n = 0;
        for (Person p : sim.people) {
            if (!p.alive || p.departed || !p.female || p.ageYears < 18 || p.ageYears > 45) continue;
            if (partnered) {
                Person m = sim.getPerson(p.partnerId);
                if (m == null || !m.alive || m.departed || m.female || m.partnerId != p.id) continue;
            }
            n++;
        }
        return n;
    }
    static int men(Sim sim) {
        int n = 0;
        for (Person p : sim.people) if (p.alive && !p.departed && !p.female && p.ageYears >= 18 && p.ageYears <= 60) n++;
        return n;
    }

    public static void main(String[] a) throws Exception {
        int years = Integer.parseInt(a[0]);
        for (int i = 1; i < a.length; i++) {
            long seed = Long.parseLong(a[i]);
            long t0 = System.currentTimeMillis();
            Sim sim = Sim.create(seed, START_EPOCH);
            int extinctYear = -1;
            for (int y = 1; y <= years; y++) {
                sim.advance((y == 1 ? 366 : 365) * Sim.DAY_MINUTES);
                int alive = 0, founders = 0, born = 0, kids = 0, arrivals = 0;
                for (Person p : sim.people) {
                    if (p.motherId >= 0) born++;
                    else if (p.id >= 10) arrivals++;
                    if (!p.alive) continue;
                    alive++;
                    if (p.id < 10) founders++;
                    if (p.motherId >= 0 && !Development.isAdult(p)) kids++;
                }
                System.out.println("Y," + seed + "," + y + "," + alive + "," + founders + "," + born + ","
                        + kids + "," + sim.pairFormation.secondGenAdults(sim) + "," + arrivals + ","
                        + (System.currentTimeMillis() - t0) / 1000 + "," + sim.island.resource(Types.Resource.FIBRE) + "," + sim.darkDeeds.totalMurders + ",0" + "," + fertile(sim, false) + "," + fertile(sim, true) + "," + men(sim));
                if (alive == 0 && extinctYear < 0) extinctYear = y;
            }
            for (Person p : sim.people) {
                String kind = p.motherId >= 0 ? "born" : (p.id < 10 ? "founder" : "arrival");
                String fate = p.alive ? "ALIVE" : (p.deathCause == null ? "DEPARTED" : p.deathCause.name());
                long dday = p.alive || p.deathCause == null ? -1 : p.deathMinute / Sim.DAY_MINUTES;
                System.out.println("P," + seed + "," + p.id + "," + kind + "," + p.ageYears + "," + fate + "," + dday + "," + (p.deathNote == null ? "" : p.deathNote.replaceAll("killed by \\S+", "killed by X").replace(',', ';')));
            }
            System.out.println("E," + seed + "," + extinctYear);
            System.out.flush();
        }
    }
}
