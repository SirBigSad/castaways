package com.castaway.sim.engine;
import java.util.*;
/** Realism audit: every new condition and every death, per person-year. args: years seed */
public final class Audit {
    public static void main(String[] a) throws Exception {
        int years = Integer.parseInt(a[0]);
        long seed = Long.parseLong(a[1]);
        Map<String,Integer> cond = new TreeMap<>(), death = new TreeMap<>();
        Sim sim = Sim.create(seed, 1795737600000L);
        Set<BodyCondition> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        Set<Integer> dead = new HashSet<>();
        double py = 0, pyChild = 0; int pregnancies = 0; Set<Integer> preg = new HashSet<>();
        for (int t = 0; t < years * 365 * 96; t++) {
            sim.advance(15);
            if (t % 96 == 0) seen.removeIf(c -> c.severity <= 0 && false);
            for (Person p : sim.people) {
                if (!p.alive) {
                    if (p.deathCause != null && dead.add(p.id)) {
                        String n = p.deathNote.replaceAll("killed by \\S+", "killed by X").replaceAll("at \\d+", "at N").replaceAll("found dead at [^.]+", "found dead");
                        death.merge((p.ageYears < 18 ? "child" : "adult") + "|" + p.deathCause + "|" + n, 1, Integer::sum);
                    }
                    continue;
                }
                py += 1 / 35040.0; if (p.ageYears < 18) pyChild += 1 / 35040.0;
                if (p.pregnant) { if (preg.add(p.id)) pregnancies++; } else preg.remove(p.id);
                for (BodyCondition c : p.body.conditions) {
                    if (!seen.add(c)) continue;
                    String n = c.note == null ? "" : c.note.replaceAll("\\b[A-Z][a-z]+\\b", "X").replaceAll("\\d+", "#");
                    if (n.length() > 70) n = n.substring(0, 70);
                    cond.merge(c.type.name() + "|" + n, 1, Integer::sum);
                }
            }
        }
        System.out.println("PY|" + py + "|" + pyChild + "|" + pregnancies);
        for (var e : cond.entrySet()) System.out.println("C|" + e.getKey() + "|" + e.getValue());
        for (var e : death.entrySet()) System.out.println("D|" + e.getKey() + "|" + e.getValue());
    }
}
