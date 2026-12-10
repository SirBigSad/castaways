package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Soil (v1.5: gaps M4, L2).
 *
 * <p>Before v1.5 there was no soil anywhere: no fertility, no
 * depletion, no compost, no difference between beach sand and jungle
 * loam. Nothing could ever be planted. Now every place has soil
 * quality, 0..100:
 *
 * <ul>
 *   <li><b>quality by place</b> — jungle loam is rich (80), the
 *       spring bank good (70), the beach is sand (25), the cliffs are
 *       nearly bare rock (15);</li>
 *   <li><b>depletion</b> — every harvest and every tree cut takes a
 *       little out of the ground under it. Soil worked hard without
 *       rest thins, and thin soil bears less fruit;</li>
 *   <li><b>compost</b> — spoiled food, fallen leaves and settled
 *       graves feed the soil back. Compost is the long-term food
 *       ceiling: a camp that returns waste to the ground can keep
 *       growing, one that only takes cannot;</li>
 *   <li><b>recovery</b> — left alone, soil recovers slowly, faster in
 *       the wet season.</li>
 * </ul>
 *
 * <p>Soil quality feeds {@link Forest} fruiting directly (a tree on
 * rich soil bears half again as much). All state persists in JSON with
 * tolerant defaults.
 */
public final class Soil {

    /** Starting quality per place. */
    public static double startingQuality(Types.Place place) {
        switch (place) {
            case JUNGLE: return 80;
            case SPRING: return 70;
            case COVE: return 55;
            case STREAM: return 60;
            case CAVE: return 30;
            case HILLTOP: return 40;
            case CLIFFS: return 15;
            case VALLEY: return 85; // terraced slopes — the best ground on the island
            case DEEP_JUNGLE: return 80; // deep leaf litter
            case FALLS: return 55;
            case OLD_SETTLEMENT: return 50; // old gardens, gone to weed
            case MANGROVE: return 45; // rich mud, too wet and salty to plant
            case SIGNAL_POINT: return 30;
            case CRATER: return 10; // bare rock and ash
            default: return 25; // BEACH — sand (and FAR_BEACH)
        }
    }

    /** Soil quality per place, 0..100, indexed by Place ordinal. */
    public final double[] quality = new double[Types.Place.values().length];
    /** Compost waiting to be worked in, per place. */
    public final double[] compost = new double[Types.Place.values().length];
    /** Sim minute of the last "soil thinning" log line. */
    public long lastThinLogMinute = -100000;

    public Soil() {
        for (Types.Place p : Types.Place.values()) quality[p.ordinal()] = startingQuality(p);
    }

    /** Soil quality at a place, 0..100. */
    public double quality(Types.Place place) {
        return quality[place.ordinal()];
    }

    /** Plain words for soil at a place, for the place page. */
    public String qualityWords(Types.Place place) {
        double q = quality(place);
        if (q >= 70) return "rich, dark soil";
        if (q >= 45) return "decent soil";
        if (q >= 25) return "thin soil";
        return "nearly bare ground";
    }

    /** Take fertility out of the ground at a place (harvest, cutting). */
    public void deplete(Sim sim, Types.Place place, double amount) {
        quality[place.ordinal()] = Body.clamp(quality[place.ordinal()] - amount, 0, 100);
        if (quality[place.ordinal()] < 25 && sim.elapsedMinutes - lastThinLogMinute > 7 * Sim.DAY_MINUTES) {
            lastThinLogMinute = sim.elapsedMinutes;
            sim.log(sim.elapsedMinutes, EventLog.FOOD, -1,
                    "The ground near camp is getting thin. They have taken a lot from it and given nothing back.");
        }
    }

    /** Add compost at a place — spoiled food, leaves, a settled grave.
     *  Compost is worked into the soil over the following days. */
    public void addCompost(Sim sim, Types.Place place, double amount) {
        compost[place.ordinal()] = Body.clamp(compost[place.ordinal()] + amount, 0, 50);
    }

    // ------------------------------------------------------------ daily hook

    /** One sim-day: compost works into the soil, and rested soil
     *  recovers a little — faster in the wet season. Called from
     *  {@code Sim.daily()}. */
    public void tickDaily(Sim sim) {
        double recovery = Seasons.seasonIndex(sim) == 0 ? 0.5 : 0.2;
        for (Types.Place place : Types.Place.values()) {
            int i = place.ordinal();
            if (compost[i] > 0) {
                double worked = Math.min(compost[i], 1.0);
                compost[i] -= worked;
                quality[i] = Body.clamp(quality[i] + worked * 0.8, 0, 100);
            }
            quality[i] = Body.clamp(quality[i] + recovery, 0, 100);
        }
    }

    /** One line for the island page. */
    public String summary() {
        return "Soil: jungle " + (int) quality(Types.Place.JUNGLE)
                + ", beach " + (int) quality(Types.Place.BEACH)
                + ", spring " + (int) quality(Types.Place.SPRING) + ".";
    }

    // ------------------------------------------------------------- persistence

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        List<Object> q = new ArrayList<>();
        for (double v : quality) q.add(v);
        m.put("quality", q);
        List<Object> c = new ArrayList<>();
        for (double v : compost) c.add(v);
        m.put("compost", c);
        m.put("lastThinLogMinute", lastThinLogMinute);
        return m;
    }

    public void fromJson(Map<String, Object> m) {
        List<Object> q = Json.list(m, "quality");
        for (int i = 0; i < quality.length && i < q.size(); i++) {
            if (q.get(i) instanceof Number) quality[i] = ((Number) q.get(i)).doubleValue();
        }
        List<Object> c = Json.list(m, "compost");
        for (int i = 0; i < compost.length && i < c.size(); i++) {
            if (c.get(i) instanceof Number) compost[i] = ((Number) c.get(i)).doubleValue();
        }
        lastThinLogMinute = Json.lng(m, "lastThinLogMinute", -100000);
    }
}
