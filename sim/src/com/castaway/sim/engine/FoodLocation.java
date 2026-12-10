package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Food location — where the food actually is (v1.5: gap I10).
 *
 * <p>Before v1.5 all food was one global pool: a person in the jungle
 * ate from the same store as a person at camp, and "who has the food"
 * was not a question anyone could ask. Now every {@link FoodItem} has
 * a {@code place}:
 *
 * <ul>
 *   <li><b>camp store</b> — the beach. Food the group carries home
 *       lives here, and anyone at camp eats from it;</li>
 *   <li><b>per-place caches</b> — food left where it was found. A
 *       forager can only carry so much ({@link #carryCapacity(Person)}:
 *       4 meals, 8 with a basket); the rest stays in a pile under the
 *       trees at that place, and someone has to go back for it;</li>
 *   <li><b>eating is local</b> — a person eats food at their own place
 *       first, then the camp store if they are close enough to walk
 *       back for it (beach, stream, spring, cave). Out in the jungle,
 *       the cliffs, the cove or the hilltop, they eat only what is
 *       there — or go hungry until they come back.</li>
 * </ul>
 *
 * <p>{@link Sim#takeMeal(Person)} delegates here. The global
 * {@code Island.foodStores} list is unchanged — the place lives on
 * the item, so old code that iterates the stores keeps working.
 */
public final class FoodLocation {

    private FoodLocation() {}

    /** Meals one person can carry in a trip: 4, or 8 with a basket. */
    public static int carryCapacity(Sim sim, Person p) {
        return sim.hasTool(Types.ToolType.BASKET) ? 8 : 4;
    }

    /** Is this place close enough to camp that a person there can walk
     *  back and eat from the camp store? */
    public static boolean canReachCamp(Types.Place place) {
        switch (place) {
            case BEACH: case STREAM: case SPRING: case CAVE:
                return true;
            default:
                return false; // JUNGLE, HILLTOP, CLIFFS, COVE — too far to pop back
        }
    }

    /** Meals stored at a place right now (unspoiled, not water). */
    public static double mealsAt(Sim sim, Types.Place place) {
        double total = 0;
        for (FoodItem f : sim.island.foodStores) {
            if (f.place == place && !f.isSpoiled(sim.elapsedMinutes)
                    && f.kind != Types.FoodKind.SALVAGE_WATER && f.meals > 0) {
                total += f.meals;
            }
        }
        return total;
    }

    /** Is there a cache of food sitting at a place away from camp? */
    public static boolean hasCache(Sim sim, Types.Place place) {
        return place != Types.Place.BEACH && mealsAt(sim, place) > 0;
    }

    /** Take one meal for a person: food at their own place first (the
     *  freshest of it), then the camp store if they can reach it.
     *  Shellfish is never given to Sophie. Returns null if nothing
     *  edible is reachable.
     *
     *  <p>If there is nothing where they are but the camp store has
     *  food, they walk back to camp and eat there — a hungry person
     *  goes to the food. What this does NOT do is fetch a cache left
     *  out in the jungle, the cliffs or the cove: that food is only
     *  eaten by someone who is actually there. */
    public static FoodItem takeMeal(Sim sim, Person eater) {
        FoodItem meal = takeMealAt(sim, eater);
        if (meal == null && eater.location != Types.Place.BEACH
                && mealsAt(sim, Types.Place.BEACH) > 0) {
            eater.location = Types.Place.BEACH; // walk back to camp to eat
            meal = takeMealAt(sim, eater);
        }
        return meal;
    }

    /** One attempt at the meal above, without the walk back. */
    private static FoodItem takeMealAt(Sim sim, Person eater) {
        FoodItem best = null;
        for (FoodItem f : sim.island.foodStores) {
            if (f.isSpoiled(sim.elapsedMinutes) || f.meals <= 0) continue;
            if (f.kind == Types.FoodKind.SALVAGE_WATER) continue;
            if (eater.shellfishAllergy && f.kind == Types.FoodKind.SHELLFISH) continue;
            boolean reachable = f.place == eater.location
                    || (f.place == Types.Place.BEACH && canReachCamp(eater.location));
            if (!reachable) continue;
            if (best == null || mealScore(f) > mealScore(best)
                    || (mealScore(f) == mealScore(best) && f.mould < best.mould)) {
                best = f;
            }
        }
        if (best == null) return null;
        best.meals -= 1;
        if (best.meals <= 0) sim.island.foodStores.remove(best);
        return best;
    }

    /** Score for picking which meal to eat first (same ranking the old
     *  global takeMeal used). */
    public static int mealScore(FoodItem f) {
        switch (f.kind) {
            case FISH_COOKED: case MEAT: return 4;
            case FRUIT: return 3;
            case SALVAGE_FOOD: return 3;
            case FISH_RAW: return 2;
            case CRAB: return 2;
            default: return 1;
        }
    }

    /** Split a haul into what the gatherer carries home to camp and
     *  what stays as a cache where it was found. The carried part goes
     *  into the stores at BEACH; the rest is left at the gather place
     *  and logged, so the group knows it is there. */
    public static void stashHaul(Sim sim, Person p, Types.FoodKind kind, int meals,
                                 long expiryMinute, Types.Place foundAt) {
        int capacity = carryCapacity(sim, p);
        int carried = Math.min(meals, capacity);
        int left = meals - carried;
        if (carried > 0) {
            FoodItem home = new FoodItem(kind, carried, expiryMinute);
            home.place = Types.Place.BEACH;
            sim.island.foodStores.add(home);
        }
        if (left > 0) {
            FoodItem cache = new FoodItem(kind, left, expiryMinute);
            cache.place = foundAt;
            sim.island.foodStores.add(cache);
            sim.log(sim.elapsedMinutes, EventLog.FOOD, p.id,
                    p.firstName + " left " + left + " meal" + (left > 1 ? "s" : "")
                    + " worth of food in a pile at the " + placeWord(foundAt)
                    + " — too much to carry. Someone will have to go back for it.");
        }
    }

    private static String placeWord(Types.Place place) {
        switch (place) {
            case JUNGLE: return "jungle";
            case STREAM: return "stream";
            case SPRING: return "spring";
            case CAVE: return "cave";
            case HILLTOP: return "hilltop";
            case CLIFFS: return "cliffs";
            case COVE: return "cove";
            case CRATER: return "crater";
            case FAR_BEACH: return "far beach";
            case MANGROVE: return "mangrove";
            case VALLEY: return "valley";
            case OLD_SETTLEMENT: return "old settlement";
            case FALLS: return "falls";
            case SIGNAL_POINT: return "signal point";
            case DEEP_JUNGLE: return "deep jungle";
            default: return "beach";
        }
    }

    /** Per-place stores, in plain words, for the camp page. */
    public static String summary(Sim sim) {
        StringBuilder sb = new StringBuilder("Food: ");
        for (Types.Place place : Types.Place.values()) {
            double m = mealsAt(sim, place);
            if (m > 0) sb.append(placeWord(place)).append(" ").append((int) m).append(", ");
        }
        String s = sb.toString();
        return s.endsWith(", ") ? s.substring(0, s.length() - 2) + " meals." : "Food: none stored.";
    }
}
