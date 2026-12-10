package com.castaway.sim.engine;

import java.util.HashMap;
import java.util.Map;

/**
 * Seasons — a named wet/dry regime (v1.5: gap I3).
 *
 * <p>Before v1.5, {@code Island.seasonDay} drove temperature (±3 °C)
 * and the fruit cap and nothing else: no named seasons, no wet season
 * that changed anything. The year already has four named seasons in
 * {@link Calendar} (wet, hot, dry, storm); this class is what makes
 * them <i>do</i> something:
 *
 * <ul>
 *   <li><b>wet season</b> — rain ×1.8, insects and disease thrive,
 *       fruit is plentiful, moods sag under the grey;</li>
 *   <li><b>hot season</b> — hotter, drier air, fruit still good,
 *       sunburn and thirst bite harder;</li>
 *   <li><b>dry season</b> — rain ×0.4, the stream shrinks, fruit
 *       thins, disease eases off;</li>
 *   <li><b>storm season</b> — rain ×1.4, storms come often, the sea
 *       turns rough, fruit is scarce.</li>
 * </ul>
 *
 * <p>The multipliers are read by {@code Sim.updateWeather} (rain,
 * temperature), by {@link Forest} (fruiting), by {@link Insects} and
 * {@link Decomposition} (disease dose), and by the daily mood drift in
 * {@code Sim.daily}. Season changes are logged once, in plain words.
 * Persisted state is only the last season seen (for the change log);
 * everything else derives from the day of the year.
 */
public final class Seasons {

    /** Season index of the last season-change log line, -1 = none yet. */
    public int lastSeason = -1;

    /** Season index for the current day of the year: 0 wet, 1 hot,
     *  2 dry, 3 storm. Matches {@link Calendar#seasonName(Sim)}. */
    public static int seasonIndex(Sim sim) {
        int d = (int) sim.island.seasonDay;
        if (d < 91) return 0;
        if (d < 182) return 1;
        if (d < 273) return 2;
        return 3;
    }

    /** Named season, plain words. */
    public static String seasonName(Sim sim) {
        switch (seasonIndex(sim)) {
            case 0: return "the wet season";
            case 1: return "the hot season";
            case 2: return "the dry season";
            default: return "the storm season";
        }
    }

    /** Rain multiplier for the season. Read by {@code Sim.updateWeather}.
     *  Kept moderate: the season must be felt, not drown the first
     *  weeks — the sim starts in the wet season, and a 1.8× season on
     *  top of a wet regime on top of a wet year would rain almost every
     *  hour and pin every outdoor job at its worst. */
    public static double rainMultiplier(Sim sim) {
        switch (seasonIndex(sim)) {
            case 0: return 1.3;
            case 1: return 0.9;
            case 2: return 0.5;
            default: return 1.2;
        }
    }

    /** Temperature offset in °C for the season. Read by
     *  {@code Sim.updateWeather}. */
    public static double tempOffset(Sim sim) {
        switch (seasonIndex(sim)) {
            case 0: return -1.0;
            case 1: return 2.5;
            case 2: return 1.0;
            default: return -0.5;
        }
    }

    /** Fruit multiplier for the season: how much the trees bear.
     *  Read by {@link Forest}. */
    public static double fruitMultiplier(Sim sim) {
        switch (seasonIndex(sim)) {
            case 0: return 1.3;
            case 1: return 1.1;
            case 2: return 0.6;
            default: return 0.7;
        }
    }

    /** Disease multiplier for the season: wet warmth breeds sickness,
     *  dry air damps it down. Read by {@link Insects} and
     *  {@link Decomposition} as a dose multiplier. */
    public static double diseaseMultiplier(Sim sim) {
        switch (seasonIndex(sim)) {
            case 0: return 1.4;
            case 1: return 1.1;
            case 2: return 0.7;
            default: return 1.0;
        }
    }

    /** Mood drift per day from the season alone: the wet season wears
     *  people down, the hot season lifts them a little. Read by
     *  {@code Sim.daily}. */
    public static double moodDriftPerDay(Sim sim) {
        switch (seasonIndex(sim)) {
            case 0: return -0.6;
            case 1: return 0.4;
            case 2: return 0.0;
            default: return -0.3;
        }
    }

    /** Storm-start multiplier for the season: storms are rare in the
     *  dry season and common in the storm season. Read by
     *  {@code Sim.updateWeather}. */
    public static double stormMultiplier(Sim sim) {
        switch (seasonIndex(sim)) {
            case 0: return 1.2;
            case 1: return 0.6;
            case 2: return 0.3;
            default: return 2.0;
        }
    }

    // ------------------------------------------------------------ daily hook

    /** Once a day: log the turn of a season, and nudge everyone's mood
     *  with it. Called from {@code Sim.daily()}. */
    public void tickDaily(Sim sim) {
        int s = seasonIndex(sim);
        if (s != lastSeason) {
            if (lastSeason >= 0) {
                long now = sim.elapsedMinutes;
                String text;
                switch (s) {
                    case 0:
                        text = "The rains have come. The island turns green overnight, and everything is wet all the time.";
                        break;
                    case 1:
                        text = "The hot season is here. The sun is hard by midday, and the shade is worth fighting for.";
                        break;
                    case 2:
                        text = "The dry season has settled in. The stream is lower, the ground is hard, and the fruit is thinning.";
                        break;
                    default:
                        text = "Storm season. The sea turns grey and the wind never quite drops. They watch the horizon every morning.";
                        break;
                }
                sim.log(now, EventLog.WEATHER, -1, text);
            }
            lastSeason = s;
        }
        double drift = moodDriftPerDay(sim);
        if (drift != 0) {
            for (Person p : sim.people) {
                if (p.alive && p.ageYears > 0) {
                    p.mind.mood = Mind.clamp(p.mind.mood + drift);
                }
            }
        }
    }

    /** One line for the front page. */
    public static String summary(Sim sim) {
        return "Season: " + seasonName(sim) + ".";
    }

    // ------------------------------------------------------------- persistence

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        m.put("lastSeason", lastSeason);
        return m;
    }

    public void fromJson(Map<String, Object> m) {
        lastSeason = Json.integer(m, "lastSeason", -1);
    }
}
