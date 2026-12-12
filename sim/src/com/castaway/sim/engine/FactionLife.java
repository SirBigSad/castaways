package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Faction life (v1.5 L5): factions grow, merge and split, and carry
 * tensions with each other.
 *
 * <p>Before v1.5, factions formed by union-find over mutual affinity and
 * then only shrank: {@code Sim.evaluateFactions()} skipped any group
 * containing a person already in a faction, so nobody ever joined an
 * existing faction; {@code mergedIntoId} was never set; {@code tensions}
 * was never populated. Beliefs already shape behaviour through v1.4
 * (share/risk/care/work/loyalty modifiers) — that wiring is kept, and
 * this class supplies the missing life:
 *
 * <ul>
 *   <li><b>recruit</b> — an unaffiliated person who gets on well with a
 *       faction's members may join it;</li>
 *   <li><b>merge</b> — two factions that like each other, hold no
 *       opposing beliefs, and fit together may become one; the smaller
 *       merges into the larger, {@code mergedIntoId} is set, beliefs
 *       unite, and tensions carry over;</li>
 *   <li><b>split</b> — a faction of five or more can break apart when a
 *       tight subgroup stops getting on with the rest;</li>
 *   <li><b>tensions</b> — the average feeling between two factions is
 *       tracked daily: bad blood becomes a named tension, and a real
 *       improvement can mend it. Cross-faction harm (see
 *       {@link DarkDeeds}) can also open a tension at once.</li>
 * </ul>
 *
 * <p>Called once a day from {@link Sim#daily()}, after
 * {@code evaluateFactions()} has formed new factions and pruned broken
 * ones. All randomness flows through {@code sim.rng}. Cooldown state
 * lives here and persists in JSON with tolerant defaults.
 */
public final class FactionLife {

    /** Faction names for splits (the same pool Sim uses for formation). */
    private static final String[] FACTION_NAMES = {
        "The Beach Crew", "The Fire Keepers", "The Cave Folk", "The Foragers",
        "The Hilltop Group", "The Cove People", "The Builders", "The Fishers"
    };

    /** Sim minute each faction last recruited / merged / split. */
    private final Map<Integer, Long> lastRecruitMinute = new HashMap<>();
    private final Map<Integer, Long> lastMergeMinute = new HashMap<>();
    private final Map<Integer, Long> lastSplitMinute = new HashMap<>();

    public FactionLife() {}

    // ------------------------------------------------------------ daily

    /** Daily faction life: recruit, merge, split, tensions. */
    public static void daily(Sim sim) {
        sim.factionLife.recruit(sim);
        sim.factionLife.merge(sim);
        sim.factionLife.split(sim);
        sim.factionLife.updateTensions(sim);
    }

    // ------------------------------------------------------------ recruit

    private void recruit(Sim sim) {
        long now = sim.elapsedMinutes;
        List<Person> unaffiliated = new ArrayList<>();
        for (Person p : sim.alivePeople()) {
            if (Realism.young(p)) continue;
            if (Faction.of(sim, p) == null) unaffiliated.add(p);
        }
        if (unaffiliated.isEmpty()) return;
        for (Faction f : new ArrayList<>(sim.factions)) {
            if (!f.active || f.memberIds.size() >= 8) continue;
            if (now - lastRecruitMinute.getOrDefault(f.id, -100000L) < 3L * Sim.DAY_MINUTES) continue;
            Person best = null;
            double bestAvg = 0;
            for (Person p : unaffiliated) {
                double avg = avgAffinityTo(sim, p, f);
                double max = maxAffinityTo(sim, p, f);
                if (avg >= 25 && max >= 40 && avg > bestAvg) { best = p; bestAvg = avg; }
            }
            if (best == null) continue;
            if (!sim.rng.chance(0.12)) continue;
            f.memberIds.add(best.id);
            unaffiliated.remove(best);
            lastRecruitMinute.put(f.id, now);
            sim.log(now, EventLog.FACTION, best.id,
                    best.firstName + " has joined " + f.name + ". " + Phrasing.subjCap(best) + " has been spending all " + Phrasing.poss(best) + " time with them anyway.");
            best.mind.remember("The day I joined " + f.name + ".");
        }
    }

    // ------------------------------------------------------------ merge

    private void merge(Sim sim) {
        long now = sim.elapsedMinutes;
        List<Faction> active = new ArrayList<>();
        for (Faction f : sim.factions) if (f.active) active.add(f);
        for (int i = 0; i < active.size(); i++) {
            for (int j = i + 1; j < active.size(); j++) {
                Faction a = active.get(i);
                Faction b = active.get(j);
                if (!a.active || !b.active) continue;
                if (a.memberIds.size() + b.memberIds.size() > 9) continue;
                if (now - lastMergeMinute.getOrDefault(a.id, -100000L) < 30L * Sim.DAY_MINUTES) continue;
                if (now - lastMergeMinute.getOrDefault(b.id, -100000L) < 30L * Sim.DAY_MINUTES) continue;
                if (crossAffinity(sim, a, b) < 20) continue;
                if (opposedBeliefs(a, b)) continue;
                if (!sim.rng.chance(0.10)) continue;
                // The smaller merges into the larger (ties: lower id wins).
                Faction survivor = a.memberIds.size() >= b.memberIds.size() ? a : b;
                Faction gone = survivor == a ? b : a;
                for (int id : new ArrayList<>(gone.memberIds)) {
                    if (!survivor.memberIds.contains(id)) survivor.memberIds.add(id);
                }
                for (Faction.Belief belief : gone.beliefSet()) survivor.addBelief(belief);
                for (Map.Entry<Integer, String> e : gone.tensions.entrySet()) {
                    if (e.getKey() != survivor.id && !survivor.tensions.containsKey(e.getKey())) {
                        survivor.tensions.put(e.getKey(), e.getValue());
                    }
                }
                gone.memberIds.clear();
                gone.active = false;
                gone.mergedIntoId = survivor.id;
                lastMergeMinute.put(survivor.id, now);
                lastMergeMinute.put(gone.id, now);
                sim.log(now, EventLog.FACTION, -1,
                        gone.name + " and " + survivor.name + " have become one group. From now on they are all "
                        + survivor.name + ".");
                for (int id : survivor.memberIds) {
                    Person p = sim.getPerson(id);
                    if (p != null && p.alive) p.mind.remember("The day " + gone.name + " joined " + survivor.name + ".");
                }
            }
        }
    }

    // ------------------------------------------------------------ split

    private void split(Sim sim) {
        long now = sim.elapsedMinutes;
        for (Faction f : new ArrayList<>(sim.factions)) {
            if (!f.active || f.memberIds.size() < 5) continue;
            if (now - lastSplitMinute.getOrDefault(f.id, -100000L) < 30L * Sim.DAY_MINUTES) continue;
            // The member least at home in the group, and the friends who
            // still stand with them: mutually warm to each other, cold
            // toward the rest.
            Person loneliest = null;
            double worstAvg = 100;
            for (int id : f.memberIds) {
                Person p = sim.getPerson(id);
                if (p == null || !p.alive) continue;
                double avg = avgAffinityTo(sim, p, f);
                if (avg < worstAvg) { worstAvg = avg; loneliest = p; }
            }
            if (loneliest == null || worstAvg > 5) continue;
            List<Person> subgroup = new ArrayList<>();
            subgroup.add(loneliest);
            for (int id : f.memberIds) {
                if (id == loneliest.id) continue;
                Person q = sim.getPerson(id);
                if (q == null || !q.alive) continue;
                if (loneliest.affinityTo(id) >= 30 && q.affinityTo(loneliest.id) >= 30) subgroup.add(q);
            }
            if (subgroup.size() < 2) continue;
            if (f.memberIds.size() - subgroup.size() < 3) continue;
            double toRest = 0;
            int n = 0;
            for (Person s : subgroup) {
                for (int id : f.memberIds) {
                    if (subgroupContains(subgroup, id)) continue;
                    toRest += s.affinityTo(id);
                    n++;
                }
            }
            if (n > 0 && toRest / n >= 10) continue;
            if (!sim.rng.chance(0.15)) continue;
            String name = nextFactionName(sim);
            Faction splitOff = new Faction(sim.nextFactionId++, name, now);
            for (Person s : subgroup) {
                f.memberIds.remove(Integer.valueOf(s.id));
                splitOff.memberIds.add(s.id);
            }
            splitOff.beliefs.add("stick together");
            splitOff.beliefs.add("keep the fire lit");
            sim.factions.add(splitOff);
            lastSplitMinute.put(f.id, now);
            lastSplitMinute.put(splitOff.id, now);
            sim.log(now, EventLog.FACTION, -1,
                    joinNames(subgroup) + " have broken away from " + f.name + ". They are calling themselves " + name + " now.");
            for (Person s : subgroup) s.mind.remember("The day we broke away from " + f.name + ".");
        }
    }

    // ------------------------------------------------------------ tensions

    /**
     * Daily tension bookkeeping between every pair of active factions.
     * Average cross-affinity below −10 becomes a named tension; above +15
     * mends one that exists.
     */
    private void updateTensions(Sim sim) {
        List<Faction> active = new ArrayList<>();
        for (Faction f : sim.factions) if (f.active) active.add(f);
        for (int i = 0; i < active.size(); i++) {
            for (int j = i + 1; j < active.size(); j++) {
                Faction a = active.get(i);
                Faction b = active.get(j);
                double cross = crossAffinity(sim, a, b);
                if (cross < -10 && !a.tensions.containsKey(b.id)) {
                    String reason = tensionReason(sim);
                    a.tensions.put(b.id, reason);
                    b.tensions.put(a.id, reason);
                    sim.log(sim.elapsedMinutes, EventLog.FACTION, -1,
                            "There is bad blood between " + a.name + " and " + b.name + " now. " + reason);
                } else if (cross > 15 && a.tensions.containsKey(b.id)) {
                    a.tensions.remove(b.id);
                    b.tensions.remove(a.id);
                    sim.log(sim.elapsedMinutes, EventLog.FACTION, -1,
                            a.name + " and " + b.name + " have made their peace. The bad blood is gone, for now.");
                }
            }
        }
    }

    /**
     * Open a tension between the factions of two people at once, because
     * something just happened between them (a theft, a killing, a bad
     * fight). No-op when they share a faction or one of them has none.
     */
    public static void noteTension(Sim sim, Person a, Person b, String reason) {
        Faction fa = Faction.of(sim, a);
        Faction fb = Faction.of(sim, b);
        if (fa == null || fb == null || fa.id == fb.id) return;
        if (fa.tensions.containsKey(fb.id)) return;
        fa.tensions.put(fb.id, reason);
        fb.tensions.put(fa.id, reason);
        sim.log(sim.elapsedMinutes, EventLog.FACTION, -1,
                "There is bad blood between " + fa.name + " and " + fb.name + " now. " + reason);
    }

    private static String tensionReason(Sim sim) {
        String[] reasons = {
            "They argue over food and the fire, and neither side will give way.",
            "Nobody can quite say when it started, but they do not trust each other any more.",
            "A row that should have blown over did not, and now it sits between them."
        };
        return reasons[sim.rng.nextInt(reasons.length)];
    }

    // ------------------------------------------------------------ helpers

    /** Average affinity one person holds toward a faction's members. */
    public static double avgAffinityTo(Sim sim, Person p, Faction f) {
        double total = 0;
        int n = 0;
        for (int id : f.memberIds) {
            if (id == p.id) continue;
            Person q = sim.getPerson(id);
            if (q == null || !q.alive) continue;
            total += p.affinityTo(id);
            n++;
        }
        return n == 0 ? 0 : total / n;
    }

    private static double maxAffinityTo(Sim sim, Person p, Faction f) {
        double best = -100;
        for (int id : f.memberIds) {
            if (id == p.id) continue;
            best = Math.max(best, p.affinityTo(id));
        }
        return best;
    }

    /** Average mutual affinity between two factions' members. */
    public static double crossAffinity(Sim sim, Faction a, Faction b) {
        double total = 0;
        int n = 0;
        for (int x : a.memberIds) {
            Person px = sim.getPerson(x);
            if (px == null || !px.alive) continue;
            for (int y : b.memberIds) {
                Person py = sim.getPerson(y);
                if (py == null || !py.alive) continue;
                total += px.affinityTo(y) + py.affinityTo(x);
                n += 2;
            }
        }
        return n == 0 ? 0 : total / n;
    }

    private static boolean opposedBeliefs(Faction a, Faction b) {
        for (Faction.Belief x : a.beliefSet()) {
            for (Faction.Belief y : b.beliefSet()) {
                if (Faction.Belief.opposite(x, y)) return true;
            }
        }
        return false;
    }

    private static boolean subgroupContains(List<Person> subgroup, int id) {
        for (Person p : subgroup) if (p.id == id) return true;
        return false;
    }

    private String nextFactionName(Sim sim) {
        java.util.Set<String> used = new java.util.HashSet<>();
        for (Faction f : sim.factions) used.add(f.name);
        for (String n : FACTION_NAMES) if (!used.contains(n)) return n;
        return "The Group " + sim.nextFactionId;
    }

    private static String joinNames(List<Person> g) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < g.size(); i++) {
            if (i > 0) sb.append(i == g.size() - 1 ? " and " : ", ");
            sb.append(g.get(i).firstName);
        }
        return sb.toString();
    }

    // ------------------------------------------------------------ persistence

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        m.put("lastRecruit", minutesMap(lastRecruitMinute));
        m.put("lastMerge", minutesMap(lastMergeMinute));
        m.put("lastSplit", minutesMap(lastSplitMinute));
        return m;
    }

    private static Map<String, Object> minutesMap(Map<Integer, Long> in) {
        Map<String, Object> out = new HashMap<>();
        for (Map.Entry<Integer, Long> e : in.entrySet()) out.put(String.valueOf(e.getKey()), e.getValue());
        return out;
    }

    @SuppressWarnings("unchecked")
    public void fromJson(Map<String, Object> m) {
        if (m == null || m.isEmpty()) return; // v1.4.0 save: no cooldowns yet
        readMinutes(Json.obj(m, "lastRecruit"), lastRecruitMinute);
        readMinutes(Json.obj(m, "lastMerge"), lastMergeMinute);
        readMinutes(Json.obj(m, "lastSplit"), lastSplitMinute);
    }

    private static void readMinutes(Map<String, Object> raw, Map<Integer, Long> into) {
        into.clear();
        for (Map.Entry<String, Object> e : raw.entrySet()) {
            try {
                if (e.getValue() instanceof Number) {
                    into.put(Integer.parseInt(e.getKey()), ((Number) e.getValue()).longValue());
                }
            } catch (NumberFormatException ignored) {}
        }
    }
}
