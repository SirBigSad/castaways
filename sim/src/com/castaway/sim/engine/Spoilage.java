package com.castaway.sim.engine;

import java.util.HashMap;
import java.util.Map;

/**
 * Microbes in food — spoilage as a process (v1.5: gap M6).
 *
 * <p>Before v1.5 spoilage was a fixed deadline: a fish was fresh until
 * its expiry minute and then gone, with nothing in between. Now food
 * turns in <b>mould stages</b>, and the log says so:
 *
 * <ul>
 *   <li>stage 0 fresh, 1 "starting to turn" (a smell), 2 "mouldy"
 *       (spots you can see), 3 rotten (inedible, and removed as
 *       spoiled);</li>
 *   <li>spoilage is <b>partial</b>: heavily moulded food loses meals
 *       as the edible part rots away, and eating food that has started
 *       to turn can make you sick (see {@link Disease.Kind#BAD_FOOD});
 *       people still eat it when they are hungry — that is the
 *       judgement call;</li>
 *   <li>storage matters: a fish left in the sun at midday turns
 *       half again as fast, food kept cool in the shade of a shelter
 *       lasts longer, and heat speeds everything up.</li>
 * </ul>
 *
 * <p>All state lives on {@link FoodItem} ({@code mould},
 * {@code mouldStage}) plus one throttle minute here, so a hundred
 * small items turning at once do not flood the log: at most one
 * spoilage cue a day, naming the worst of it. Called once per sim-hour
 * from {@link Sim#hourly()}. The only randomness is the log line's
 * wording, which uses {@code sim.rng} via the caller.
 */
public final class Spoilage {

    /** Sim minute of the last spoilage cue written to the log. */
    public long lastCueMinute = -100000;

    /** Shelf life in hours at mild temperature, in the shade. A fish in
     *  the sun at 32°C turns in well under this; kept cool, longer. */
    public static double shelfHours(FoodItem f) {
        switch (f.kind) {
            case FISH_RAW: return 24;
            case FISH_COOKED: return 48;
            case FRUIT: return 72;
            case MEAT: return 48;
            case SHELLFISH: return 24;
            case CRAB: return 24;
            case HERBS: return 96;
            case SALVAGE_FOOD: return 720;
            default: return 48;
        }
    }

    /** Mould stage, 0 fresh to 3 rotten. */
    public static int stage(FoodItem f) {
        return f.mouldStageNow();
    }

    /** Plain words for a stage, for the log and the UI. */
    public static String stageText(FoodItem f) {
        switch (stage(f)) {
            case 1: return "starting to turn";
            case 2: return "mouldy";
            case 3: return "rotten";
            default: return "fresh";
        }
    }

    /** Chance (0..1) that eating this item carries a bad-food exposure. */
    public static double eatingRisk(FoodItem f) {
        switch (stage(f)) {
            case 1: return 0.05;
            case 2: return 0.20;
            case 3: return 0.50;
            default: return 0;
        }
    }

    /** One sim-hour: every stored food item moulds a little, faster in
     *  heat and sun, slower in cool shade. Stage changes are logged at
     *  most once a day — a hundred small items turning at once must not
     *  flood the log — with a smell or a sight cue. */
    public void tickHourly(Sim sim) {
        long now = sim.elapsedMinutes;
        for (FoodItem f : sim.island.foodStores) {
            if (f.kind == Types.FoodKind.SALVAGE_WATER || f.kind == Types.FoodKind.SALVAGE_FOOD) {
                continue; // packaged food and water do not mould
            }
            if (f.meals <= 0) continue;
            double tempFactor = sim.island.tempC > 30 ? 1.6
                    : sim.island.tempC < 25 ? 0.8 : 1.0;
            // In the sun at midday it turns half again as fast; in the
            // shade of a shelter it keeps noticeably longer.
            double sunFactor = (!sim.isNight() && !sim.island.hasShelter()) ? 1.5 : 0.8;
            double rate = tempFactor * sunFactor / shelfHours(f);
            // v1.5 I11: dried food turns four times as slowly — that is
            // the point of drying it.
            if (f.dried) rate *= 0.25;
            // v1.9.1 L1: smoked food moulds slower still on top of the
            // drying (0.25 x 0.6 = 0.15 of the raw rate); cached food,
            // buried cool and dark, moulds at 0.4 of the raw rate.
            // v2.0 Phase 2c: potted food, sealed under a clay lid,
            // moulds at 0.5 of the raw rate.
            if (f.smoked) rate *= 0.6;
            if (f.cached) rate *= 0.4;
            if (f.potted) rate *= 0.5;
            int oldStage = f.mouldStage;
            f.mould = Body.clamp(f.mould + rate, 0, 1);
            f.mouldStage = f.mouldStageNow();
            if (f.mouldStage > oldStage && now - lastCueMinute >= Sim.DAY_MINUTES) {
                lastCueMinute = now;
                sim.log(now, EventLog.FOOD, -1, cueText(f));
            }
            // Past "mouldy", the edible part rots away meal by meal.
            if (f.mould >= 0.75 && f.meals > 0) {
                f.meals = Math.max(0, f.meals - 0.05);
            }
        }
    }

    // ------------------------------------------------------------- persistence

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        m.put("lastCueMinute", lastCueMinute);
        return m;
    }

    public void fromJson(Map<String, Object> m) {
        lastCueMinute = Json.lng(m, "lastCueMinute", -100000);
    }


    private static String cueText(FoodItem f) {
        String what = foodName(f);
        switch (f.mouldStage) {
            case 1:
                return "The " + what + " in the stores is starting to turn. It smells off.";
            case 2:
                return "Green mould is spreading over the " + what + " in the stores. It will not keep much longer.";
            case 3:
                return "The " + what + " in the stores has gone bad. Nobody will touch it now.";
            default:
                return "The " + what + " in the stores looks fresh.";
        }
    }

    private static String foodName(FoodItem f) {
        switch (f.kind) {
            case FISH_RAW: return "raw fish";
            case FISH_COOKED: return "cooked fish";
            case FRUIT: return "fruit";
            case MEAT: return "meat";
            case SHELLFISH: return "shellfish";
            case CRAB: return "crab";
            case HERBS: return "herbs";
            default: return "food";
        }
    }
}
