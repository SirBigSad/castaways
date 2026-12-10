package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Myth and founder veneration (v1.6 generations).
 *
 * <p>The arrival story is retold once a year, on the anniversary of the
 * day they woke on the beach. Each retelling drifts a little: details
 * change, the founders become larger than life, and the story the
 * children hear is not quite the story the castaways lived. Four story
 * elements carry the drift — the boat, the arrival, the first fire, the
 * first child — each with variants from plain fact to legend.
 *
 * <p>As founders die, veneration grows: each dead founder carries a
 * score (0..100) that rises slowly year by year and jumps on the
 * anniversary of their death. The most-venerated founder is named in
 * the retellings; on an anniversary their living children take a little
 * hope from remembering them. Culture drifts with it: once a year a
 * faction may take up a plain-word saying from the myth — "remember the
 * dead", "the island provides" — added to its beliefs list, where the
 * faction page already shows plain words (no enum change; these beliefs
 * carry no behaviour modifier, they are culture, not rules).
 *
 * <p>All randomness flows through {@code sim.generationsRng}. State persists through
 * {@link Generations}.
 */
public final class Myth {

    /** Veneration gained per year after a founder's death. */
    public static final double VENERATION_PER_YEAR = 1.5;
    /** Veneration gained on the anniversary of a founder's death. */
    public static final double VENERATION_ON_ANNIVERSARY = 5;
    /** Myth score gained per retelling / per founder death. */
    public static final double MYTH_PER_RETELLING = 1;
    public static final double MYTH_PER_FOUNDER_DEATH = 5;

    /** The story, in four elements. Each element's variants run from the
     *  plain fact the castaways lived to the legend the grandchildren
     *  will tell. */
    static final String[][] STORY = {
        { // the boat
            "the boat sank in a storm",
            "the sea took the boat in a storm",
            "the sea swallowed the great boat whole",
            "the sea-god swallowed the boat, and spat them out on the sand",
        },
        { // the arrival
            "ten people woke on the beach",
            "ten strangers woke on the sand",
            "ten souls woke where the sea had left them",
            "the Ten woke where the sea had left them, and the island chose them",
        },
        { // the first fire
            "they made fire from dry wood",
            "they coaxed fire from the wood",
            "the first fire was coaxed from dead wood by patient hands",
            "fire came to them from the wood, as a gift, and never left",
        },
        { // the first child
            "a child was already on the way",
            "a child was coming, even then",
            "the island's first child was already on its way",
            "the island's first child was promised before they ever landed",
        },
    };

    /** Plain-word sayings a faction may take up from the myth. */
    static final String[] FACTION_SAYINGS = {
        "remember the dead", "the island provides",
        "honour the first ones", "keep the story alive",
    };

    // ------------------------------------------------------------ state

    /** Retellings of the arrival story so far. */
    public int retellings;
    /** How far the story has drifted from the fact, 0..1. */
    public double drift;
    /** How fully formed the myth is, 0..100. */
    public double mythScore;
    /** Veneration per dead founder, by founder id (0..100). */
    final Map<Integer, Double> veneration = new HashMap<>();
    /** Current variant index per story element. */
    final int[] storyVariant = new int[STORY.length];
    /** Faction sayings adopted so far. */
    public int sayingsAdopted;
    /** Last day a retelling happened (guards against double retelling
     *  on a reloaded world). */
    public long lastRetellingDay = -1;

    /** True for one of the ten founders (ids 0–9, no island parents). */
    static boolean isFounder(Person p) {
        return p != null && p.id < 10 && p.motherId == -1 && p.fatherId == -1;
    }

    /** Daily: notice founder deaths, grow veneration, and retell the
     *  story on the arrival anniversary. A myth needs the living to
     *  carry it — with nobody left alive, nothing here moves. */
    static void daily(Sim sim) {
        if (sim.aliveCount() == 0) return;
        Myth myth = sim.generations.myth;
        long now = sim.elapsedMinutes;
        int day = sim.dayNumber();
        // A founder's death starts their veneration (the death itself
        // is already logged by Sim.die and mourned by Maturity). A
        // founder who DEPARTED (sailed away, fate unknown — the escape
        // group's Sim.depart, deathCause null) is not dead and is not
        // venerated: the living do not know if they are alive or dead.
        for (Person p : sim.people) {
            if (!isFounder(p) || p.alive || p.deathCause == null) continue;
            if (!myth.veneration.containsKey(p.id)) {
                myth.veneration.put(p.id, 10.0);
                myth.mythScore = Math.min(100, myth.mythScore + MYTH_PER_FOUNDER_DEATH);
            }
        }
        // Veneration grows slowly, year by year.
        for (Map.Entry<Integer, Double> e : myth.veneration.entrySet()) {
            e.setValue(Math.min(100, e.getValue() + VENERATION_PER_YEAR / 365.0));
        }
        // Death anniversaries: a jump in veneration, hope for their
        // living children, and a line when a threshold is crossed.
        // Departed founders have no deathMinute and no deathCause, so
        // this branch never fires for them.
        for (Person p : sim.people) {
            if (!isFounder(p) || p.alive || p.deathMinute < 0 || p.deathCause == null) continue;
            int deathDay = (int) (p.deathMinute / Sim.DAY_MINUTES);
            int since = day - deathDay;
            if (since <= 0 || since % 365 != 0) continue;
            int years = since / 365;
            double before = myth.veneration.getOrDefault(p.id, 10.0);
            double after = Math.min(100, before + VENERATION_ON_ANNIVERSARY);
            myth.veneration.put(p.id, after);
            for (Person child : sim.people) {
                if (!child.alive) continue;
                if (child.motherId == p.id || child.fatherId == p.id) {
                    child.mind.hope = Mind.clamp(child.mind.hope + 1);
                }
            }
            if ((int) (before / 25) != (int) (after / 25)) {
                sim.log(now, EventLog.MILESTONE, p.id,
                        "It has been " + (years == 1 ? "a year" : years + " years") + " since "
                        + p.firstName + " died. The children who never met them speak their name like they knew them.");
            }
        }
        // The arrival anniversary: the story is retold, and it drifts.
        if (day > 0 && day % 365 == 0 && myth.lastRetellingDay != day) {
            myth.lastRetellingDay = day;
            myth.retell(sim);
        }
    }

    /** One retelling: the story drifts, the myth grows, a faction may
     *  take up a saying. Public so the probe can stage a century of
     *  retellings. */
    public void retell(Sim sim) {
        retellings++;
        drift = Math.min(1, drift + 0.05);
        mythScore = Math.min(100, mythScore + MYTH_PER_RETELLING);
        // Each element may move one variant toward legend.
        for (int i = 0; i < STORY.length; i++) {
            if (storyVariant[i] < STORY[i].length - 1 && sim.generationsRng.chance(0.30)) {
                storyVariant[i]++;
            }
        }
        // The teller and the telling, in the log.
        List<Person> adults = new ArrayList<>();
        for (Person p : sim.people) {
            if (p.alive && Development.isAdult(p)) adults.add(p);
        }
        String teller = adults.isEmpty() ? "Someone" : adults.get(sim.generationsRng.nextInt(adults.size())).firstName;
        int element = mostDriftedElement();
        Person mostVenerated = mostVeneratedFounder(sim);
        StringBuilder line = new StringBuilder();
        line.append("Around the fire, ").append(teller)
                .append(" told the story of the arrival again. The way they tell it now, ")
                .append(STORY[element][storyVariant[element]]).append(".");
        if (mostVenerated != null && sim.generationsRng.chance(0.5)) {
            line.append(" They spoke of ").append(mostVenerated.firstName)
                    .append(" as if they had been larger than life.");
        }
        sim.log(sim.elapsedMinutes, EventLog.MILESTONE, -1, line.toString());
        // Culture drift: a faction may take up a saying from the myth.
        for (Faction f : sim.factions) {
            if (!f.active) continue;
            if (!sim.generationsRng.chance(0.25)) continue;
            String saying = FACTION_SAYINGS[sim.generationsRng.nextInt(FACTION_SAYINGS.length)];
            if (f.beliefs.contains(saying)) continue;
            f.beliefs.add(saying);
            sayingsAdopted++;
            sim.log(sim.elapsedMinutes, EventLog.FACTION, -1,
                    f.name + " has taken up a new saying: '" + saying + "'.");
            break; // one faction a year, at most
        }
    }

    /** The story element that has drifted furthest (ties: the boat). */
    private int mostDriftedElement() {
        int best = 0;
        for (int i = 1; i < STORY.length; i++) {
            if (storyVariant[i] > storyVariant[best]) best = i;
        }
        return best;
    }

    /** The dead founder the living venerate most, or null. */
    public Person mostVeneratedFounder(Sim sim) {
        Person best = null;
        double bestScore = -1;
        for (Map.Entry<Integer, Double> e : veneration.entrySet()) {
            if (e.getValue() > bestScore) {
                Person p = sim.getPerson(e.getKey());
                if (p != null) { best = p; bestScore = e.getValue(); }
            }
        }
        return best;
    }

    /** Veneration of one founder (0 when they live, or never died). */
    public double venerationOf(int founderId) {
        return veneration.getOrDefault(founderId, 0.0);
    }

    /** The story as it is told now, element by element, for the reader. */
    public List<String> storyAsTold() {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < STORY.length; i++) out.add(STORY[i][storyVariant[i]]);
        return out;
    }

    /** One line for the front page: how the myth stands. */
    public static String summary(Sim sim) {
        Myth myth = sim.generations.myth;
        if (myth.retellings == 0) return "The arrival is still fresh memory, not yet a story.";
        Person v = myth.mostVeneratedFounder(sim);
        String who = v == null ? "the dead" : v.firstName;
        return "The arrival has been retold " + myth.retellings + " time" + (myth.retellings == 1 ? "" : "s")
                + ". They speak of " + who + " as if they had been larger than life.";
    }

    // ------------------------------------------------------------ persistence

    Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        m.put("retellings", retellings);
        m.put("drift", drift);
        m.put("mythScore", mythScore);
        Map<String, Object> ven = new HashMap<>();
        for (Map.Entry<Integer, Double> e : veneration.entrySet()) ven.put(String.valueOf(e.getKey()), e.getValue());
        m.put("veneration", ven);
        List<Object> sv = new ArrayList<>();
        for (int v : storyVariant) sv.add(v);
        m.put("storyVariant", sv);
        m.put("sayingsAdopted", sayingsAdopted);
        m.put("lastRetellingDay", lastRetellingDay);
        return m;
    }

    void fromJson(Map<String, Object> m) {
        retellings = Json.integer(m, "retellings", 0);
        drift = Json.num(m, "drift", 0);
        mythScore = Json.num(m, "mythScore", 0);
        veneration.clear();
        for (Map.Entry<String, Object> e : Json.obj(m, "veneration").entrySet()) {
            try { veneration.put(Integer.parseInt(e.getKey()), ((Number) e.getValue()).doubleValue()); }
            catch (Exception ignored) {}
        }
        List<Object> sv = Json.list(m, "storyVariant");
        for (int i = 0; i < storyVariant.length && i < sv.size(); i++) {
            if (sv.get(i) instanceof Number) storyVariant[i] = ((Number) sv.get(i)).intValue();
        }
        sayingsAdopted = Json.integer(m, "sayingsAdopted", 0);
        lastRetellingDay = Json.lng(m, "lastRetellingDay", -1);
    }
}
