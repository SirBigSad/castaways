package com.castaway.sim.engine;
import java.util.*;
/** Every death with its note, age and context. Measurement only. args: years seeds... */
public final class Deaths {
    public static void main(String[] a) throws Exception {
        int years = Integer.parseInt(a[0]);
        for (int i = 1; i < a.length; i++) {
            long seed = Long.parseLong(a[i]);
            Sim sim = Sim.create(seed, 1795737600000L);
            Set<Integer> dead = new HashSet<>();
            double py = 0, pyKid = 0;
            for (int d = 0; d < years * 365; d++) {
                sim.advance(Sim.DAY_MINUTES);
                for (Person p : sim.people) {
                    if (p.alive) { py += 1 / 365.0; if (p.ageYears < 18) pyKid += 1 / 365.0; continue; }
                    if (p.deathCause == null || !dead.add(p.id)) continue;
                    String kind = p.motherId >= 0 ? "born" : (p.id < 10 ? "founder" : "arrival");
                    System.out.println("D|" + seed + "|day" + d + "|" + kind + "|age" + p.ageYears + "|" + p.deathCause + "|" + p.deathNote);
                }
            }
            System.out.printf("T|%d|personYears=%.1f|childYears=%.1f|deaths=%d%n", seed, py, pyKid, dead.size());
            System.out.flush();
        }
    }
}
