package com.castaway.sim.engine;

import java.util.HashMap;
import java.util.Map;

/**
 * Climate drift over decades (v1.5: gap L3).
 *
 * <p>Before v1.5 the temperature baseline was fixed forever (27 ± 3 °C
 * seasonal) and the wildlife and fruit caps were fixed constants — year
 * 10 felt exactly like year 1. The climate now drifts, one slow step a
 * year: each new year rolls a small change to the temperature offset
 * and the rainfall offset, so some years are wetter, some hotter, some
 * drier, and a decade on the island is not the same island.
 *
 * <p>The drift is a bounded random walk (temperature offset clamped
 * ±2.5 °C, rainfall offset clamped ±0.35), rolled once a year on the
 * world RNG, so it is deterministic per seed. The offsets feed
 * {@code Sim.updateWeather} (temperature, rain chance) and
 * {@link Forest} (fruiting), so a hot dry decade really does move
 * water and food — a background force with real consequences when it
 * moves. Big swings are logged; small ones just accumulate.
 */
public final class Climate {

    /** Temperature offset in °C from the fixed baseline, -2.5..+2.5. */
    public double tempOffset = 0;
    /** Rainfall multiplier offset, -0.35..+0.35 (added to 1.0). */
    public double rainOffset = 0;
    /** Last year a drift step was rolled, -1 = never. */
    public int lastDriftYear = -1;
    /** Sim minute of the last "notable year" log line. */
    public long lastLogMinute = -100000;

    /** Temperature offset in °C, for {@code Sim.updateWeather}. */
    public static double tempOffset(Sim sim) {
        return sim.climate.tempOffset;
    }

    /** Rain multiplier, 0.65..1.35, for {@code Sim.updateWeather}. */
    public static double rainMultiplier(Sim sim) {
        return Body.clamp(1.0 + sim.climate.rainOffset, 0.65, 1.35);
    }

    /** Plain words for how this year runs, for the front page. */
    public static String yearCharacter(Sim sim) {
        double tempOffset = sim.climate.tempOffset;
        double rainOffset = sim.climate.rainOffset;
        String temp = tempOffset > 1.0 ? "a hot year" : tempOffset < -1.0 ? "a cool year" : "a middling year";
        String rain = rainOffset > 0.15 ? "wet" : rainOffset < -0.15 ? "dry" : "ordinary";
        return temp + ", " + rain + ".";
    }

    // ------------------------------------------------------------ daily hook

    /** Once a day: on the first day of a new year, roll the drift step.
     *  Called from {@code Sim.daily()}. */
    public void tickDaily(Sim sim) {
        int year = Calendar.yearOf(sim);
        if (year == lastDriftYear) return;
        lastDriftYear = year;
        if (year <= 1) return; // year 1 is the baseline; drift starts in year 2
        double tempStep = sim.rng.range(-0.6, 0.6);
        double rainStep = sim.rng.range(-0.12, 0.12);
        tempOffset = Body.clamp(tempOffset + tempStep, -2.5, 2.5);
        rainOffset = Body.clamp(rainOffset + rainStep, -0.35, 0.35);
        long now = sim.elapsedMinutes;
        if (Math.abs(tempStep) > 0.45 || Math.abs(rainStep) > 0.09) {
            lastLogMinute = now;
            String text;
            if (tempOffset > 1.0 && rainOffset < -0.15) {
                text = "This year is running hot and dry. The old hands would say the island has changed since they arrived — and it has.";
            } else if (rainOffset > 0.15) {
                text = "This year is a wet one. The rain hardly stops, and the stream runs high and brown.";
            } else if (tempOffset > 1.0) {
                text = "This year is hotter than the last. The heat sits on the island from morning to night.";
            } else if (rainOffset < -0.15) {
                text = "This year is a dry one. The rain comes rarely, and every drop is counted.";
            } else {
                text = "Another year turns. The island feels a little different than it did — hotter, or wetter, in ways nobody can quite name.";
            }
            sim.log(now, EventLog.WEATHER, -1, text);
        }
    }

    /** One line for the front page. */
    public static String summary(Sim sim) {
        return "Climate: year " + Calendar.yearOf(sim) + ", " + yearCharacter(sim);
    }

    // ------------------------------------------------------------- persistence

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        m.put("tempOffset", tempOffset);
        m.put("rainOffset", rainOffset);
        m.put("lastDriftYear", lastDriftYear);
        m.put("lastLogMinute", lastLogMinute);
        return m;
    }

    public void fromJson(Map<String, Object> m) {
        tempOffset = Json.num(m, "tempOffset", 0);
        rainOffset = Json.num(m, "rainOffset", 0);
        lastDriftYear = Json.integer(m, "lastDriftYear", -1);
        lastLogMinute = Json.lng(m, "lastLogMinute", -100000);
    }
}
