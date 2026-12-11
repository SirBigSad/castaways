package com.castaway.sim.engine;

import java.util.HashMap;
import java.util.Map;

/**
 * The moon (v1.5: gap I2).
 *
 * <p>Before v1.5 there was no moon at all — night was only an hour test.
 * The lunar cycle is 29.53 days counted from the day they woke on the
 * beach (day 1 is a new moon, so the first full moon falls on day 15).
 * Everything here is derived from {@code Sim.elapsedMinutes}, so there
 * is no new state to persist except the log cooldowns: the moon is a
 * clock, not a stock.
 *
 * <p>What the moon does, for real:
 * <ul>
 *   <li><b>moonlight</b> — a full moon lights the night (level ~1),
 *       a new moon leaves it pitch black (level ~0). Moonlight eases
 *       night fear in {@code Sim.hourly} and helps night fishing;</li>
 *   <li><b>tides</b> — new and full moons bring spring tides (see
 *       {@link Tides#springFactor(Sim)}): higher highs, lower lows,
 *       better shellfish at the low;</li>
 *   <li><b>fishing</b> — fish feed more on bright nights
 *       ({@link #nightFishingBonus(Sim)}).</li>
 * </ul>
 *
 * <p>All randomness flows through {@code sim.rng} (only the log wording
 * uses it, via {@code Maturity.var}).
 */
public final class Moon {

    /** One lunar cycle, in days. */
    public static final double LUNAR_DAYS = 29.53;

    /** Sim minute of the last full/new moon log line. */
    public long lastPhaseLogMinute = -100000;

    // ------------------------------------------------------------ the cycle

    /** Days since the start (day 1 = day 0.0). */
    public static double daysSinceStart(Sim sim) {
        return sim.elapsedMinutes / (double) Sim.DAY_MINUTES;
    }

    /** Phase 0..1: 0 = new moon, 0.25 = first quarter, 0.5 = full moon,
     *  0.75 = last quarter. */
    public static double phase(Sim sim) {
        double cycles = daysSinceStart(sim) / LUNAR_DAYS;
        return cycles - Math.floor(cycles);
    }

    /** Illumination 0..1: 0 at new moon, 1 at full moon. */
    public static double illumination(Sim sim) {
        return (1 - Math.cos(2 * Math.PI * phase(sim))) / 2.0;
    }

    /** Plain name for the phase, for the log and the front page. */
    public static String phaseName(Sim sim) {
        double p = phase(sim);
        if (p < 0.06 || p >= 0.94) return "new moon";
        if (p < 0.19) return "waxing crescent";
        if (p < 0.31) return "first quarter";
        if (p < 0.44) return "waxing gibbous";
        if (p < 0.56) return "full moon";
        if (p < 0.69) return "waning gibbous";
        if (p < 0.81) return "last quarter";
        return "waning crescent";
    }

    /** Is the moon (nearly) full tonight? */
    public static boolean isFull(Sim sim) {
        return illumination(sim) > 0.9;
    }

    /** Is the moon (nearly) new tonight? */
    public static boolean isNew(Sim sim) {
        return illumination(sim) < 0.1;
    }

    /** Moonlight level at night, 0..1: illumination, less when it is
     *  cloudy or raining. At daytime this is 0 — the moon does not
     *  light the day. */
    public static double moonlight(Sim sim) {
        if (!sim.isNight()) return 0;
        double cloud = sim.island.storm ? 0.7 : Math.min(0.6, sim.island.rainMmPerHour / 10.0);
        return illumination(sim) * (1 - cloud);
    }

    /** Night-fishing bonus, 0..0.25: bright moonlight brings the fish
     *  up to feed. */
    public static double nightFishingBonus(Sim sim) {
        if (!sim.isNight()) return 0;
        return 0.25 * moonlight(sim);
    }

    /** How much moonlight steadies a frightened person at night, 0..1.
     *  Read by {@code Sim.hourly}: a full moon takes the edge off the
     *  dark; a new moon leaves it at its worst. */
    public static double fearEase(Sim sim) {
        return 0.5 * moonlight(sim);
    }

    // ------------------------------------------------------------ daily hook

    /** Once a day: mark the full and new moons in the log — the island's
     *  oldest calendar. Called from {@code Sim.daily()}. */
    public void tickDaily(Sim sim) {
        long now = sim.elapsedMinutes;
        if (now - lastPhaseLogMinute < Sim.DAY_MINUTES) return;
        double p = phase(sim);
        // Full moon: phase crosses 0.5 during today.
        double yesterday = (daysSinceStart(sim) - 1) / LUNAR_DAYS;
        double today = daysSinceStart(sim) / LUNAR_DAYS;
        if (Math.floor(yesterday + 0.5) != Math.floor(today + 0.5)) {
            lastPhaseLogMinute = now;
            sim.log(now, EventLog.WEATHER, -1, Maturity.var(sim,
                    "The moon will be full tonight, bright enough to read by on the beach.",
                    "Full moon tonight. The night will be almost like day.",
                    "The moon is full tonight. Even the jungle path will be lit well enough to walk."));
        } else if (Math.floor(yesterday) != Math.floor(today) && p < 0.06) {
            lastPhaseLogMinute = now;
            sim.log(now, EventLog.WEATHER, -1, Maturity.var(sim,
                    "There will be no moon tonight. The dark will be total, and the night will feel longer.",
                    "New moon tonight — all stars and black water, no light at all.",
                    "No moon tonight. The dark will press in close around the fire."));
        }
    }

    /** One line for the front page: phase and how bright the night is. */
    public static String summary(Sim sim) {
        return "Moon: " + phaseName(sim) + " (" + (int) Math.round(illumination(sim) * 100)
                + "% lit).";
    }

    // ------------------------------------------------------------- persistence

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        m.put("lastPhaseLogMinute", lastPhaseLogMinute);
        return m;
    }

    public void fromJson(Map<String, Object> m) {
        lastPhaseLogMinute = Json.lng(m, "lastPhaseLogMinute", -100000);
    }
}
