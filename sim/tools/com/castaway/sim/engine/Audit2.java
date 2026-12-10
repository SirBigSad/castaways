package com.castaway.sim.engine;
import java.util.*;
/** Counts true infection episodes (Disease.Infection objects) by kind/source, and days sick. args: years seed */
public final class Audit2 {
    public static void main(String[] a) throws Exception {
        int years = Integer.parseInt(a[0]);
        Sim sim = Sim.create(Long.parseLong(a[1]), 1795737600000L);
        Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        Map<String,Integer> ep = new TreeMap<>(); Map<String,Double> maxSev = new HashMap<>();
        double py = 0, sickDays = 0, fpDays = 0;
        for (int h = 0; h < years * 365 * 24; h++) {
            sim.advance(60);
            for (Disease.Infection inf : sim.disease.active) {
                if (inf.manifested && seen.add(inf)) {
                    String src = inf.source == null ? "" : inf.source.replaceAll("\\b[A-Z][a-z]+\\b", "X");
                    ep.merge(inf.kind + "|" + src, 1, Integer::sum);
                }
            }
            for (Person p : sim.people) {
                if (!p.alive) continue;
                py += 1 / 8760.0;
                if (p.body.hasCondition(Types.ConditionType.FEVER) || p.body.hasCondition(Types.ConditionType.ILLNESS)) sickDays += 1 / 24.0;
                if (p.body.hasCondition(Types.ConditionType.FOOD_POISONING)) fpDays += 1 / 24.0;
            }
        }
        System.out.println("PY|" + py + "|" + sickDays + "|" + fpDays);
        for (var e : ep.entrySet()) System.out.println("E|" + e.getKey() + "|" + e.getValue());
    }
}
