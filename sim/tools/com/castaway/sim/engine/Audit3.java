package com.castaway.sim.engine;
import java.util.*;
/** Episodes (debounced: type absent >=12h then present) and days-with-condition per person-year. args: years seed */
public final class Audit3 {
    public static void main(String[] a) throws Exception {
        int years = Integer.parseInt(a[0]);
        Sim sim = Sim.create(Long.parseLong(a[1]), 1795737600000L);
        Map<String,Long> lastSeen = new HashMap<>();
        Map<String,Integer> ep = new TreeMap<>(); Map<String,Double> days = new TreeMap<>();
        double py = 0;
        for (long h = 0; h < years * 365L * 24; h++) {
            sim.advance(60);
            for (Person p : sim.people) {
                if (!p.alive) continue;
                py += 1 / 8760.0;
                Set<String> types = new HashSet<>();
                for (BodyCondition c : p.body.conditions) {
                    String t = c.type.name();
                    if (c.type == Types.ConditionType.BITE || c.type == Types.ConditionType.CUT || c.type == Types.ConditionType.FRACTURE || c.type == Types.ConditionType.SPRAIN)
                        t += ":" + (c.note == null ? "" : c.note.replaceAll("\\b[A-Z][a-z]+\\b", "X"));
                    types.add(t);
                }
                for (String t : types) {
                    String k = p.id + "|" + t;
                    Long ls = lastSeen.get(k);
                    if (ls == null || h - ls >= 12) ep.merge(t, 1, Integer::sum);
                    lastSeen.put(k, h);
                    days.merge(t, 1 / 24.0, Double::sum);
                }
            }
        }
        System.out.println("PY|" + py);
        for (var e : ep.entrySet()) System.out.println("E|" + e.getKey() + "|" + e.getValue() + "|" + days.get(e.getKey()));
    }
}
