package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A faction: a named group that formed when people started siding together
 * or splitting apart. Has members, shared beliefs and tensions with other
 * groups. Factions can grow, merge and break.
 */
public final class Faction {
    public int id;
    public String name;
    public final List<Integer> memberIds = new ArrayList<>();
    /** Shared beliefs, in plain words. */
    public final List<String> beliefs = new ArrayList<>();
    /** Tensions with other factions: faction id -> short description. */
    public final Map<Integer, String> tensions = new HashMap<>();
    public long formedMinute;
    /** Id of the faction this one merged into, or -1. */
    public int mergedIntoId = -1;
    public boolean active = true;

    // v1.4 relationships: beliefs are real, not decorative. Each faction
    // holds beliefs that shift what its members do (see the static
    // modifiers below — the integration agent reads them in decide()).
    // Every faction is seeded with two beliefs of its own, drawn
    // deterministically from its id, so different factions hold different
    // beliefs; the two plain-word beliefs Sim adds at formation
    // ("stick together", "keep the fire lit") map to LOYALTY and
    // WORK_FIRST below.
    public enum Belief {
        SHARING("share everything", "food, water and work are shared out, no matter who found them"),
        SELF_RELIANCE("look after yourself first", "everyone is responsible for their own share"),
        LOYALTY("stick together", "the group comes before any one person in it"),
        WORK_FIRST("keep the fire lit", "the work that keeps everyone alive comes first"),
        CAUTION("stay safe, don't take risks", "no chances taken with lives or with food"),
        BOLDNESS("take the chance", "fortune favours the ones who try"),
        CARE_FOR_WEAK("look after the weakest first", "the sick, the young and the pregnant eat first");

        public final String label;
        public final String description;

        Belief(String label, String description) {
            this.label = label;
            this.description = description;
        }

        /** The two beliefs that cannot live in one faction. */
        public static boolean opposite(Belief x, Belief y) {
            return (x == SHARING && y == SELF_RELIANCE) || (x == SELF_RELIANCE && y == SHARING)
                    || (x == CAUTION && y == BOLDNESS) || (x == BOLDNESS && y == CAUTION);
        }

        public static Belief fromLabel(String label) {
            if (label == null) return null;
            for (Belief b : values()) if (b.label.equals(label)) return b;
            return null;
        }
    }

    /** Beliefs a faction can be seeded with (LOYALTY and WORK_FIRST come
     *  from the formation lines Sim adds, so they are not in this pool). */
    private static final Belief[] SEEDED_POOL = {
        Belief.SHARING, Belief.SELF_RELIANCE, Belief.CAUTION, Belief.BOLDNESS, Belief.CARE_FOR_WEAK
    };

    public Faction(int id, String name, long formedMinute) {
        this.id = id;
        this.name = name;
        this.formedMinute = formedMinute;
        // v1.4 relationships: seed two beliefs of this faction's own,
        // drawn from its id alone — deterministic, different per faction,
        // and drawing from no shared RNG stream.
        Rng rng = new Rng(0xFA7C7105L ^ (id * 0x9E3779B97F4A7C15L));
        Belief first = SEEDED_POOL[rng.nextInt(SEEDED_POOL.length)];
        Belief second = first;
        for (int tries = 0; tries < 8 && (second == first || Belief.opposite(first, second)); tries++) {
            second = SEEDED_POOL[rng.nextInt(SEEDED_POOL.length)];
        }
        addBelief(first);
        addBelief(second);
    }

    /** This faction's beliefs, parsed from the plain-word list. */
    public java.util.EnumSet<Belief> beliefSet() {
        java.util.EnumSet<Belief> out = java.util.EnumSet.noneOf(Belief.class);
        for (String s : beliefs) {
            Belief b = Belief.fromLabel(s);
            if (b != null) out.add(b);
        }
        return out;
    }

    public boolean hasBelief(Belief b) {
        return beliefSet().contains(b);
    }

    /** Add a belief (plain words, kept in sync with the parsed set). */
    public void addBelief(Belief b) {
        if (b != null && !beliefs.contains(b.label)) beliefs.add(b.label);
    }

    /** Plain words for the faction page, e.g. "share everything, take the chance". */
    public String describeBeliefs() {
        StringBuilder sb = new StringBuilder();
        for (Belief b : beliefSet()) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(b.label);
        }
        return sb.toString();
    }

    // ------------------------------------------------- belief-driven behaviour
    // Read by decisions (via RelationshipStore.shareBias and the
    // integration agent's decide() wiring). All return 0 when the person
    // belongs to no active faction.

    /** The person's active faction, or null. */
    public static Faction of(Sim sim, Person p) {
        if (sim == null || p == null) return null;
        for (Faction f : sim.factions) {
            if (f.active && f.memberIds.contains(p.id)) return f;
        }
        return null;
    }

    /** Added to share probability: sharing factions share more,
     *  self-reliant ones hoard. */
    public static double shareModifier(Sim sim, Person p) {
        Faction f = of(sim, p);
        if (f == null) return 0;
        double m = 0;
        if (f.hasBelief(Belief.SHARING)) m += 0.20;
        if (f.hasBelief(Belief.SELF_RELIANCE)) m -= 0.20;
        if (f.hasBelief(Belief.LOYALTY)) m += 0.05;
        return m;
    }

    /** Added to risk-taking probability: bold factions take chances,
     *  cautious ones don't. */
    public static double riskModifier(Sim sim, Person p) {
        Faction f = of(sim, p);
        if (f == null) return 0;
        double m = 0;
        if (f.hasBelief(Belief.BOLDNESS)) m += 0.25;
        if (f.hasBelief(Belief.CAUTION)) m -= 0.25;
        return m;
    }

    /** Added to help/comfort probability toward a weak person. */
    public static double careModifier(Sim sim, Person p) {
        Faction f = of(sim, p);
        if (f == null) return 0;
        double m = 0;
        if (f.hasBelief(Belief.CARE_FOR_WEAK)) m += 0.25;
        if (f.hasBelief(Belief.SELF_RELIANCE)) m -= 0.10;
        return m;
    }

    /** Added to work-vs-rest/social preference: work-first factions
     *  keep people at the fire and the woodpile. */
    public static double workModifier(Sim sim, Person p) {
        Faction f = of(sim, p);
        if (f == null) return 0;
        return f.hasBelief(Belief.WORK_FIRST) ? 0.10 : 0;
    }

    /** Added to help/forgive probability toward a fellow member of the
     *  same faction, when that faction values loyalty. */
    public static double loyaltyModifier(Sim sim, Person a, Person b) {
        Faction fa = of(sim, a);
        if (fa == null || of(sim, b) != fa) return 0;
        return fa.hasBelief(Belief.LOYALTY) ? 0.10 : 0;
    }

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        m.put("id", id);
        m.put("name", name);
        List<Object> mem = new ArrayList<>();
        for (int v : memberIds) mem.add(v);
        m.put("memberIds", mem);
        m.put("beliefs", new ArrayList<>(beliefs));
        Map<String, Object> ten = new HashMap<>();
        for (Map.Entry<Integer, String> e : tensions.entrySet()) ten.put(String.valueOf(e.getKey()), e.getValue());
        m.put("tensions", ten);
        m.put("formedMinute", formedMinute);
        m.put("mergedIntoId", mergedIntoId);
        m.put("active", active);
        return m;
    }

    public static Faction fromJson(Map<String, Object> m) {
        Faction f = new Faction(Json.integer(m, "id", 0), Json.str(m, "name", "Unnamed group"),
                Json.lng(m, "formedMinute", 0));
        for (Object o : Json.list(m, "memberIds")) {
            if (o instanceof Number) f.memberIds.add(((Number) o).intValue());
        }
        // v1.4 relationships: the constructor seeds two beliefs of its
        // own — a loaded save replaces them with the saved list.
        f.beliefs.clear();
        for (Object o : Json.list(m, "beliefs")) {
            if (o instanceof String) f.beliefs.add((String) o);
        }
        for (Map.Entry<String, Object> e : Json.obj(m, "tensions").entrySet()) {
            try { f.tensions.put(Integer.parseInt(e.getKey()), String.valueOf(e.getValue())); }
            catch (Exception ignored) {}
        }
        f.mergedIntoId = Json.integer(m, "mergedIntoId", -1);
        f.active = Json.bool(m, "active", true);
        return f;
    }
}
