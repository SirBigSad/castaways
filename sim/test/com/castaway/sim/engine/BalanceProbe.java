package com.castaway.sim.engine;

import java.lang.reflect.Method;
import java.util.TreeMap;

/** Multi-seed survival + density probe for the v1.6.2 aliveness pass.
 *  New v1.6.2 API is reached by reflection so the same probe runs on the
 *  v1.6.1 baseline (where it reports "n/a") and on the new build.
 *  Usage: java -cp <classes> com.castaway.sim.engine.BalanceProbe [days] */
public final class BalanceProbe {
    public static void main(String[] args) {
        int days = args.length > 0 ? Integer.parseInt(args[0]) : 30;
        long[] seeds = {20261127L, 7L, 42L, 99L, 1234L, 555L};
        for (long seed : seeds) {
            Sim sim = Sim.create(seed, 1795737600000L);
            sim.advance(days * Sim.DAY_MINUTES);
            int alive = sim.aliveCount();
            StringBuilder deaths = new StringBuilder();
            for (Person p : sim.people) {
                if (!p.alive && !p.departed) {
                    deaths.append(p.firstName).append("/d").append(p.deathMinute / Sim.DAY_MINUTES + 1)
                            .append("/").append(p.deathCause).append(" ");
                }
            }
            int thoughts = 0, dialogues = 0, moments = 0;
            TreeMap<String, Integer> trig = new TreeMap<>();
            for (EventLog.Entry e : sim.log.entries()) {
                if (EventLog.THOUGHT.equals(e.category)) thoughts++;
                else if ("dialogue".equals(e.category)) dialogues++;
                else if ("moment".equals(e.category)) moments++;
            }
            for (Person p : sim.people) {
                for (Thought t : p.mind.thoughts) trig.merge(t.trigger, 1, Integer::sum);
            }
            double thoughtRate = thoughts / (double) sim.people.size() / days;
            System.out.println("seed=" + seed + " alive=" + alive + "/" + sim.people.size()
                    + " deaths=[" + deaths.toString().trim() + "]"
                    + " rngState=" + sim.rng.getState()
                    + " log=" + sim.log.size()
                    + " thoughts=" + thoughts + " (" + String.format("%.2f", thoughtRate) + "/pp/day)"
                    + " dialogues=" + dialogues + " moments=" + moments);
            System.out.println("  triggers=" + trig);
            // --- v1.6.2-only checks, via reflection (n/a on baseline) ---
            try {
                Class<?> al = Class.forName("com.castaway.sim.engine.Aliveness");
                Method sent = al.getMethod("activitySentence", Sim.class, Person.class);
                Method why = al.getMethod("activityWhy", Sim.class, Person.class);
                Method comp = al.getMethod("companionNow", Sim.class, Person.class);
                Method latest = al.getMethod("latestThought", Person.class);
                Method recent = al.getMethod("recentDialogues", Sim.class, int.class, int.class);
                int bad = 0;
                for (Person p : sim.people) {
                    if (!p.alive) {
                        if (!"".equals(sent.invoke(null, sim, p))) bad++;
                        continue;
                    }
                    String s = (String) sent.invoke(null, sim, p);
                    String w = (String) why.invoke(null, sim, p);
                    if (s == null || s.isEmpty() || w == null || w.isEmpty()) {
                        bad++;
                        System.out.println("  BAD SENTENCE for " + p.firstName + ": [" + s + "] / [" + w + "]");
                    }
                }
                System.out.println("  aliveness: badSentences=" + bad
                        + " dialoguesKept=" + ((java.util.List<?>) sim.getClass().getField("dialogues").get(sim)).size()
                        + " aliveRngState=" + ((Rng) sim.getClass().getField("aliveRng").get(sim)).getState()
                        + " companion(Frank)=" + ((Person) comp.invoke(null, sim, sim.people.get(0)) == null
                                ? "none" : ((Person) comp.invoke(null, sim, sim.people.get(0))).firstName)
                        + " latestThought(Frank)=" + (latest.invoke(null, sim.people.get(0)) == null
                                ? "none" : ((Thought) latest.invoke(null, sim.people.get(0))).trigger)
                        + " recentDialogues(0,3)=" + ((java.util.List<?>) recent.invoke(null, sim, 0, 3)).size());
                System.out.println("  sample: " + sim.people.get(0).firstName + " — "
                        + sent.invoke(null, sim, sim.people.get(0)) + " — "
                        + why.invoke(null, sim, sim.people.get(0)));
            } catch (ClassNotFoundException e) {
                System.out.println("  aliveness: n/a (baseline build)");
            } catch (Exception e) {
                System.out.println("  aliveness: REFLECTION ERROR " + e);
                e.printStackTrace(System.out);
            }
        }
    }
}
