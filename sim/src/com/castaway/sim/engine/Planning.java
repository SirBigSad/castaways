package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Planning, hoarding and foresight (v1.5 H19).
 *
 * <p>Before v1.5, {@code Agent.decide()} was a strict reactive priority
 * chain: thirst, hunger, sleep, warmth, shelter, comfort, then a weighted
 * productive pick. There were no personal stockpiles, no reserve targets,
 * no "store food for the dry season" — food and water were communal island
 * stores, and the only forward-looking number was the communal
 * {@code totalMeals < 10} weight. Real humans plan. Now:
 *
 * <ul>
 *   <li>every adult has a <b>reserve target</b> (meals set aside for bad
 *       days) that rises in the dry and storm seasons, when a baby is in
 *       camp, and for people who value family highly;</li>
 *   <li>people <b>stash meals</b> into a personal store when they are fed
 *       and the communal stores can spare one, and <b>eat from their own
 *       store</b> when the communal stores are empty;</li>
 *   <li>someone below their reserve while the communal stores run low
 *       works harder at finding food ({@link #forageUrgency});</li>
 *   <li>the turn of the seasons is marked in the log, with the camp
 *       setting food aside as the lean season approaches.</li>
 * </ul>
 *
 * <p>Personal stores are abstract meals (the kind is not tracked — a
 * stashed meal is a stashed meal), keyed by person id and persisted on
 * {@link Sim#planning}. All randomness flows through {@code sim.rng}.
 */
public final class Planning {

    /** Meals each person has set aside for themself, by person id. */
    private final Map<Integer, Double> personalMeals = new HashMap<>();
    /** Where each person's stash is hidden, by person id — a
     * discoverable fact, not just a number (v1.8.12 W5, deep gap 16:
     * Customs.countSupplies reads this when a hoard is found). The
     * spot is fixed per person, derived from their id — no new RNG
     * draw, so the stash itself stays on the existing draw order. */
    private final Map<Integer, String> stashSpots = new HashMap<>();
    /** Hiding places a stash can be in. */
    private static final String[] STASH_SPOTS = {
        "a hollow log", "under a palm leaf", "a crack in the rocks",
        "behind the lean-to", "a woven basket buried in the sand",
        "a niche in the cliff"
    };
    /** Diagnostic: meals ever stashed / ever eaten from a personal store. */
    public int totalStashed = 0;
    public int totalEatenFromStore = 0;
    /** Sim minute of the last seasonal-planning log line. */
    public long lastSeasonLogMinute = -100000;

    public Planning() {}

    // ------------------------------------------------------------ state

    /** Meals this person has set aside. */
    public double personalMeals(Person p) {
        Double v = personalMeals.get(p.id);
        return v == null ? 0 : v;
    }

    private void addPersonal(int personId, double delta) {
        double v = personalMeals.getOrDefault(personId, 0.0) + delta;
        if (v <= 0) personalMeals.remove(personId);
        else personalMeals.put(personId, v);
    }

    /** Move meals into a personal store (theft into a reserve). */
    public void addPersonalMeals(int personId, double meals) {
        addPersonal(personId, meals);
    }

    /** Take meals out of a personal store (theft from it). Returns how many were taken. */
    public double takePersonalMeals(int personId, double want) {
        double have = personalMeals.getOrDefault(personId, 0.0);
        double taken = Math.min(have, want);
        addPersonal(personId, -taken);
        // An emptied store has no stash left to find.
        if (personalMeals.getOrDefault(personId, 0.0) <= 0) stashSpots.remove(personId);
        return taken;
    }

    /** Where this person's stash is hidden, or null when they have none. */
    public String stashSpot(int personId) {
        return stashSpots.get(personId);
    }

    /** True when this person has a recorded stash with meals in it. */
    public boolean hasStash(int personId) {
        return stashSpots.containsKey(personId)
                && personalMeals.getOrDefault(personId, 0.0) > 0;
    }

    /** Forget where a stash is — called once a found hoard is pooled
     *  back, so the same stash cannot be "found" twice. */
    public void clearStashSpot(int personId) {
        stashSpots.remove(personId);
    }

    // ------------------------------------------------------------ targets

    /**
     * How many meals this person wants set aside. Base 3; 6 in the dry
     * season and 5 in the storm season (the lean times); +1 while a baby
     * is in camp, +1 for someone who values family highly. Capped at 8.
     */
    public static double reserveTarget(Sim sim, Person p) {
        double target = 3;
        String season = Calendar.seasonName(sim);
        if ("the dry season".equals(season)) target = 6;
        else if ("the storm season".equals(season)) target = 5;
        for (Person q : sim.people) {
            if (q.alive && q.ageYears == 0) { target += 1; break; }
        }
        if (p.mind.personality.family > 70) target += 1;
        return Math.min(8, target);
    }

    /** True when this person is below their reserve and could stash. */
    public static boolean shouldStash(Sim sim, Person p) {
        if (!p.alive || p.ageYears == 0) return false;
        if (p.body.hunger < 55) return false; // do not starve yourself to stash
        if (personalMealsOf(sim, p) >= reserveTarget(sim, p)) return false;
        return sim.island.totalMeals(sim.elapsedMinutes) > 6;
    }

    private static double personalMealsOf(Sim sim, Person p) {
        return sim.planning.personalMeals(p);
    }

    /**
     * How urgently this person needs to find food for the reserve: 1.5
     * when below target while the communal stores run low, 1.0 otherwise.
     * Read by the work-option weights in {@code Agent.decide()}.
     */
    public static double forageUrgency(Sim sim, Person p) {
        if (personalMealsOf(sim, p) >= reserveTarget(sim, p)) return 1.0;
        if (sim.island.totalMeals(sim.elapsedMinutes) < 10) return 1.5;
        return 1.0;
    }

    // ------------------------------------------------------------ actions

    /**
     * Move one meal from the communal stores into this person's own
     * store. Called from {@code Agent.decide()} when
     * {@link #shouldStash} holds. Logged about a third of the time —
     * stashing is a quiet habit, not an announcement.
     */
    public static void stashMeal(Sim sim, Person p) {
        FoodItem meal = sim.takeMeal(p);
        if (meal == null) return;
        sim.planning.addPersonal(p.id, 1);
        sim.planning.totalStashed++;
        // v1.8.12 W5 (deep gap 16): the stash is a discoverable fact —
        // note who stashed and where, in a form Customs can read.
        // Fixed per person (no RNG draw): the same person always uses
        // the same hiding place.
        sim.planning.stashSpots.put(p.id,
                STASH_SPOTS[Math.abs(p.id) % STASH_SPOTS.length]);
        if (sim.rng.chance(0.35)) {
            // v1.6.2 uniqueness: pronoun fix — "where only they know
            // it is" for Frank (singular he) — plus eight wordings.
            sim.log(sim.elapsedMinutes, EventLog.FOOD, p.id,
                    Phrasing.pick(sim,
                            p.firstName + " tucked a meal away for later, where only " + Phrasing.subj(p) + " knows it is.",
                            p.firstName + " hid a meal under a palm leaf for a bad day. " + Phrasing.subjCap(p) + " did not tell anyone where.",
                            p.firstName + " set aside one meal in " + Phrasing.poss(p) + " own little store, out of sight.",
                            p.firstName + " wrapped a meal in leaves and stashed it where only " + Phrasing.subj(p) + " would look.",
                            p.firstName + " quietly put a meal by for later, in a spot " + Phrasing.subj(p) + " picked " + Phrasing.refl(p) + ".",
                            p.firstName + " tucked food away in a hollow log, for when the stores run low.",
                            p.firstName + " saved a meal from the pot before anyone noticed, and hid it well.",
                            p.firstName + " put one meal aside in " + Phrasing.poss(p) + " private store — insurance against a hungry day."));
        }
        if (sim.planning.personalMeals(p) >= reserveTarget(sim, p)
                && sim.rng.chance(0.5)) {
            sim.log(sim.elapsedMinutes, EventLog.FOOD, p.id,
                    Phrasing.pick(sim,
                            p.firstName + " has a full reserve now — enough set aside for a few bad days.",
                            p.firstName + "'s own store is full now — enough tucked away for a few lean days.",
                            p.firstName + " has set aside all " + Phrasing.subj(p) + " needs for a few bad days. The private store is full.",
                            "The little store " + p.firstName + " keeps is full — three bad days covered, at least.",
                            p.firstName + " finally has a proper reserve put by. A few bad days would not catch " + Phrasing.obj(p) + " out.",
                            p.firstName + "'s stash is as big as it needs to be. Enough for a few hard days."));
        }
    }

    /**
     * Eat one meal from this person's own store. Returns true when a
     * meal was eaten. Called from {@code Agent.resolveEat()} when the
     * communal stores (and salvage) are empty — the reserve is what a
     * reserve is for.
     */
    public static boolean eatFromPersonalStore(Sim sim, Person p) {
        if (sim.planning.personalMeals(p) < 1) return false;
        sim.planning.addPersonal(p.id, -1);
        sim.planning.totalEatenFromStore++;
        p.body.hunger = Body.clamp(p.body.hunger + 40, 0, 100);
        p.body.bloodSugar = Body.clamp(p.body.bloodSugar + 12, 40, 300);
        p.lastAteMinute = sim.elapsedMinutes;
        if (sim.rng.chance(0.5)) {
            sim.log(sim.elapsedMinutes, EventLog.FOOD, p.id,
                    Phrasing.pick(sim,
                            p.firstName + " ate from the little store " + Phrasing.subj(p) + " had set aside. It is a good thing it was there.",
                            p.firstName + " went to " + Phrasing.poss(p) + " private store and ate. Good thing " + Phrasing.subj(p) + " had put it by.",
                            p.firstName + " ate the meal " + Phrasing.subj(p) + " had saved for a day like this. The stash earned its keep.",
                            "The stores were empty, so " + p.firstName + " ate from " + Phrasing.poss(p) + " own reserve. That is what it is for."));
        }
        return true;
    }

    /** Plain line for the person page: what they have set aside. */
    public static String describeStores(Sim sim, Person p) {
        double have = sim.planning.personalMeals(p);
        double want = reserveTarget(sim, p);
        if (have <= 0) return "nothing set aside yet (aiming for " + (int) want + " meals in reserve)";
        if (have >= want) return (int) have + " meals set aside — a full reserve";
        return (int) have + " meals set aside of " + (int) want + " they would like in reserve";
    }

    // ------------------------------------------------------------ daily

    /**
     * Seasonal planning, once a day from {@link Sim#daily()}: as the dry
     * or storm season approaches, the camp starts setting food aside,
     * and the log says so (90-day cooldown so it is a season marker,
     * not a daily nag).
     */
    public static void daily(Sim sim) {
        String season = Calendar.seasonName(sim);
        boolean lean = "the dry season".equals(season) || "the storm season".equals(season);
        if (!lean) return;
        if (sim.elapsedMinutes - sim.planning.lastSeasonLogMinute < 90L * Sim.DAY_MINUTES) return;
        sim.planning.lastSeasonLogMinute = sim.elapsedMinutes;
        sim.log(sim.elapsedMinutes, EventLog.FOOD, -1,
                "With " + season + " coming, people have started setting food aside — a little each day, against the lean weeks.");
    }

    // ------------------------------------------------------------ persistence

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        Map<String, Object> pm = new HashMap<>();
        for (Map.Entry<Integer, Double> e : personalMeals.entrySet()) {
            pm.put(String.valueOf(e.getKey()), e.getValue());
        }
        m.put("personalMeals", pm);
        Map<String, Object> ss = new HashMap<>();
        for (Map.Entry<Integer, String> e : stashSpots.entrySet()) {
            ss.put(String.valueOf(e.getKey()), e.getValue());
        }
        m.put("stashSpots", ss);
        m.put("totalStashed", totalStashed);
        m.put("totalEatenFromStore", totalEatenFromStore);
        m.put("lastSeasonLogMinute", lastSeasonLogMinute);
        return m;
    }

    @SuppressWarnings("unchecked")
    public void fromJson(Map<String, Object> m) {
        if (m == null || m.isEmpty()) return; // v1.4.0 save: no reserves yet
        personalMeals.clear();
        for (Map.Entry<String, Object> e : Json.obj(m, "personalMeals").entrySet()) {
            try {
                if (e.getValue() instanceof Number) {
                    personalMeals.put(Integer.parseInt(e.getKey()), ((Number) e.getValue()).doubleValue());
                }
            } catch (NumberFormatException ignored) {}
        }
        totalStashed = Json.integer(m, "totalStashed", 0);
        totalEatenFromStore = Json.integer(m, "totalEatenFromStore", 0);
        lastSeasonLogMinute = Json.lng(m, "lastSeasonLogMinute", -100000);
        stashSpots.clear();
        for (Map.Entry<String, Object> e : Json.obj(m, "stashSpots").entrySet()) {
            try {
                if (e.getValue() instanceof String) {
                    stashSpots.put(Integer.parseInt(e.getKey()), (String) e.getValue());
                }
            } catch (NumberFormatException ignored) {}
        }
    }
}
