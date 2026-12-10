package com.castaway.sim.engine;
import java.util.*;
/** Counts every new body condition by type and note over N days. Measurement only. */
public final class WoundSources {
    public static void main(String[] a) throws Exception {
        int days = Integer.parseInt(a[0]);
        Map<String,Integer> byType = new TreeMap<>(), byNote = new HashMap<>();
        int seeds = 0; double personDays = 0;
        for (int i = 1; i < a.length; i++) {
            seeds++;
            Sim sim = Sim.create(Long.parseLong(a[i]), 1795737600000L);
            Set<BodyCondition> seen = Collections.newSetFromMap(new IdentityHashMap<>());
            for (int t = 0; t < days * 24 * 4; t++) {
                sim.advance(15);
                int alive = 0;
                for (Person p : sim.people) {
                    if (!p.alive) continue;
                    alive++;
                    for (BodyCondition c : p.body.conditions) {
                        if (!seen.add(c)) continue;
                        byType.merge(c.type.name(), 1, Integer::sum);
                        if (WoundCare.isOpenWound(c) || c.type == Types.ConditionType.FRACTURE || c.type == Types.ConditionType.SPRAIN || c.type==Types.ConditionType.BURN) {
                            String n = c.type.name() + " | " + (c.note == null ? "" : c.note.replaceAll("[A-Z][a-z]+", "X").replaceAll("\\d+", "#"));
                            if (n.length() > 90) n = n.substring(0, 90);
                            byNote.merge(n, 1, Integer::sum);
                        }
                    }
                }
                personDays += alive / 96.0;
            }
            System.out.println("seed " + a[i] + " fibre=" + sim.island.resource(Types.Resource.FIBRE));
        }
        System.out.printf("person-days=%.0f over %d seeds x %d days%n", personDays, seeds, days);
        for (var e : byType.entrySet()) System.out.printf("  %-22s %5d  = %.2f per person-year%n", e.getKey(), e.getValue(), e.getValue() / personDays * 365);
        System.out.println("--- wound sources (top 40) ---");
        byNote.entrySet().stream().sorted((x, y) -> y.getValue() - x.getValue()).limit(40)
            .forEach(e -> System.out.printf("  %5d  %s%n", e.getValue(), e.getKey()));
    }
}
