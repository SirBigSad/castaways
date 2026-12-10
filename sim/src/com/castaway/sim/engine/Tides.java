package com.castaway.sim.engine;

import java.util.HashMap;
import java.util.Map;

/**
 * Tides (v1.5: gap I1).
 *
 * <p>Before v1.5 there was no tide at all — fishing, shellfish and the
 * beach itself never varied with any tidal cycle. The tide is a sine
 * with a 12.42-hour period (two highs and two lows a day), its amplitude
 * swelled at new and full moons (spring tides) and flattened at the
 * quarters (neap tides), via {@link Moon}.
 *
 * <p>What the tide does, for real:
 * <ul>
 *   <li><b>shellfish</b> — exposed at low tide, unreachable at high
 *       tide ({@link #shellfishMultiplier(Sim)}: ~1.8 at the low,
 *       ~0.2 at the high);</li>
 *   <li><b>fishing</b> — best on the turn, when the water is moving
 *       ({@link #fishingMultiplier(Sim)});</li>
 *   <li><b>the beach</b> — at high spring tide the water comes right up
 *       to the camp ({@link #beachAccess(Sim)}), and the log says so.</li>
 * </ul>
 *
 * <p>Derived from {@code Sim.elapsedMinutes} plus the moon, so the only
 * persisted state is the log cooldown. All randomness flows through
 * {@code sim.rng} (log wording only).
 */
public final class Tides {

    /** One tidal cycle, in sim-minutes (12.42 hours). */
    public static final double TIDE_MINUTES = 12.42 * 60;

    /** Sim minute of the last low-tide log line. */
    public long lastLowLogMinute = -100000;
    /** Sim minute of the last high-spring-tide log line. */
    public long lastHighLogMinute = -100000;

    // ------------------------------------------------------------ the tide

    /** Tide height, -1 (low) to +1 (high). 0 at the start (08:00 day 1
     *  is mid-tide, rising). */
    public static double height(Sim sim) {
        double cycles = sim.elapsedMinutes / TIDE_MINUTES;
        double phase = (cycles - Math.floor(cycles)) * 2 * Math.PI;
        return Math.sin(phase);
    }

    /** Spring-tide factor, 0..1: 1 at new/full moon (biggest tides),
     *  0 at the quarters (neapest). */
    public static double springFactor(Sim sim) {
        // Illumination is 0 at new moon and 1 at full moon; springs
        // happen at both, neaps at the quarters (illumination 0.5).
        return Math.abs(2 * Moon.illumination(sim) - 1);
    }

    /** Tide height with the spring/neap swell applied: springs run
     *  further in both directions. */
    public static double heightWithSprings(Sim sim) {
        double amp = 0.7 + 0.3 * springFactor(sim);
        return height(sim) * amp;
    }

    /** Is the tide low right now (below -0.5)? */
    public static boolean isLowTide(Sim sim) {
        return height(sim) < -0.5;
    }

    /** Is the tide high right now (above +0.5)? */
    public static boolean isHighTide(Sim sim) {
        return height(sim) > 0.5;
    }

    /** Is the tide turning (near slack water, |height| < 0.25)? */
    public static boolean isTurning(Sim sim) {
        return Math.abs(height(sim)) < 0.25;
    }

    /** Plain words for the tide right now, for the front page. */
    public static String describe(Sim sim) {
        double h = height(sim);
        if (h < -0.5) return "low tide — the shallows are exposed";
        if (h < -0.25) return "tide going out";
        if (h < 0.25) return "slack tide — the water is barely moving";
        if (h < 0.5) return "tide coming in";
        return "high tide — the water is right up the beach";
    }

    // ------------------------------------------------------------ what it does

    /** Shellfish multiplier, 0.2..1.8: the low tide lays the shallows
     *  bare; at high tide there is almost nothing to gather. Spring
     *  lows are the best of all. */
    public static double shellfishMultiplier(Sim sim) {
        double h = heightWithSprings(sim);
        // h = -1 (spring low) -> 1.8; h = +1 (spring high) -> 0.2.
        return Body.clamp(1.0 - h * 0.8, 0.2, 1.8);
    }

    /** Fishing multiplier, 0.8..1.4: the turn of the tide moves the
     *  water and the fish with it; slack water fishes worst. The water
     *  moves fastest mid-tide (|height| ~ 0.6); at the extremes it
     *  stands still. */
    public static double fishingMultiplier(Sim sim) {
        double speed = 1 - Math.abs(Math.abs(height(sim)) - 0.6) * 1.4;
        double m = 0.8 + 0.6 * Body.clamp(speed, 0, 1);
        return m + Moon.nightFishingBonus(sim);
    }

    /** Beach access, 0..1: 1 when the sand is wide and dry, falling
     *  toward 0 at a high spring tide, when the water comes up to the
     *  camp itself. */
    public static double beachAccess(Sim sim) {
        double h = heightWithSprings(sim);
        return Body.clamp(1.0 - Math.max(0, h) * 0.8, 0.2, 1.0);
    }

    // ------------------------------------------------------------ hourly hook

    /** Once an hour: log the low tide (the gathering hour) and the
     *  high spring tide (the water at the camp). Called from
     *  {@code Sim.hourly()}. */
    public void tickHourly(Sim sim) {
        long now = sim.elapsedMinutes;
        if (isLowTide(sim) && now - lastLowLogMinute > Sim.DAY_MINUTES) {
            lastLowLogMinute = now;
            sim.log(now, EventLog.WEATHER, -1, Maturity.var(sim,
                    "Low tide. The shallows are bare, and the shellfish are there for the taking.",
                    "The tide is out. Rock pools and wet sand stretch far from the camp.",
                    "Low tide — the best hour for gathering in the shallows."));
        } else if (heightWithSprings(sim) > 0.9 && springFactor(sim) > 0.7
                && now - lastHighLogMinute > 3 * Sim.DAY_MINUTES) {
            lastHighLogMinute = now;
            sim.log(now, EventLog.WEATHER, -1, Maturity.var(sim,
                    "A spring high tide. The water comes right up to the camp, lapping at the sand where they sleep.",
                    "The tide is running high on a spring tide. The beach is almost gone under the water.",
                    "High spring tide — the sea has taken the whole beach for an hour."));
        }
    }

    /** One line for the front page. */
    public static String summary(Sim sim) {
        return "Tide: " + describe(sim) + ".";
    }

    // ------------------------------------------------------------- persistence

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        m.put("lastLowLogMinute", lastLowLogMinute);
        m.put("lastHighLogMinute", lastHighLogMinute);
        return m;
    }

    public void fromJson(Map<String, Object> m) {
        lastLowLogMinute = Json.lng(m, "lastLowLogMinute", -100000);
        lastHighLogMinute = Json.lng(m, "lastHighLogMinute", -100000);
    }
}
