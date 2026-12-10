package com.castaway.sim.engine;

import java.util.HashMap;
import java.util.Map;

/**
 * Currents and the ocean — sea state (v1.5: gap I6).
 *
 * <p>Before v1.5 there were no currents, no waves, no swell, no sea
 * state: fishing success never varied with the sea, and swimming
 * carried no current risk. The ocean now has a state, driven by wind,
 * storms, tide and regime:
 *
 * <ul>
 *   <li><b>sea state</b> 0–5 (calm to violent), from the Beaufort-ish
 *       scale the islanders would feel: 0 glass, 1 ripples, 2 chop,
 *       3 rough, 4 very rough, 5 violent;</li>
 *   <li><b>swell</b> (metres) and <b>current</b> (knots, with a
 *       direction that swings with the tide);</li>
 *   <li><b>fishing</b> — a calm sea fishes best, a rough sea fishes
 *       badly ({@link #fishingMultiplier(Sim)});</li>
 *   <li><b>swimming risk</b> — a strong current in rough water can
 *       sweep someone in ({@link #swimRisk(Sim)}), read by
 *       {@link InjuryEvents#maybeDrowning(Sim, Person)}.</li>
 * </ul>
 *
 * <p>Sea state is derived hourly from wind/storm/tide, so the only
 * persisted state is the log cooldowns and the current direction.
 * All randomness flows through {@code sim.rng} (log wording only).
 */
public final class Ocean {

    /** Swell height in metres. */
    public double swellMetres = 0.5;
    /** Current speed in knots. */
    public double currentKnots = 0.4;
    /** Current direction in degrees (0 = north, 90 = east). Swings
     *  with the tide. */
    public double currentDegrees = 90;
    /** Sim minute of the last rough-sea log line. */
    public long lastRoughLogMinute = -100000;
    /** Sim minute of the last calm-sea log line. */
    public long lastCalmLogMinute = -100000;

    /** Sea state 0..5, from wind, storm and swell. 0 glass, 1 ripples,
     *  2 chop, 3 rough, 4 very rough, 5 violent. */
    public static int seaState(Sim sim) {
        double wind = sim.island.windKmh;
        if (sim.island.storm) wind += 25;
        if (wind < 5) return 0;
        if (wind < 12) return 1;
        if (wind < 22) return 2;
        if (wind < 35) return 3;
        if (wind < 55) return 4;
        return 5;
    }

    /** Plain words for the sea state, for the front page. */
    public static String seaStateName(Sim sim) {
        switch (seaState(sim)) {
            case 0: return "glass calm";
            case 1: return "rippled";
            case 2: return "choppy";
            case 3: return "rough";
            case 4: return "very rough";
            default: return "violent";
        }
    }

    /** Fishing multiplier, 0.4..1.1: a calm sea fishes best; a rough
     *  sea is barely worth casting into. */
    public static double fishingMultiplier(Sim sim) {
        switch (seaState(sim)) {
            case 0: return 1.1;
            case 1: return 1.0;
            case 2: return 0.95;
            case 3: return 0.7;
            case 4: return 0.45;
            default: return 0.4;
        }
    }

    /** Swimming risk, 0..1: the chance a swim in the sea right now
     *  turns dangerous. Calm water is safe; a strong current in rough
     *  water is not. */
    public static double swimRisk(Sim sim) {
        double risk = seaState(sim) * 0.06 + sim.ocean.currentKnots * 0.05;
        if (Tides.isHighTide(sim)) risk += 0.05; // the flood tide pulls
        return Body.clamp(risk, 0, 0.6);
    }

    /** Is the sea rough enough that fishing from the shore is a bad idea? */
    public static boolean isRough(Sim sim) {
        return seaState(sim) >= 3;
    }

    // ------------------------------------------------------------ hourly hook

    /** One sim-hour: swell follows wind and storm, the current swings
     *  with the tide, and the log marks the sea turning rough or
     *  calming. Called from {@code Sim.hourly()} after the weather. */
    public void tickHourly(Sim sim) {
        long now = sim.elapsedMinutes;
        double wind = sim.island.windKmh;
        double targetSwell = 0.3 + wind * 0.04 + (sim.island.storm ? 1.5 : 0);
        swellMetres += (targetSwell - swellMetres) * 0.05;
        swellMetres = Body.clamp(swellMetres, 0.1, 6);
        // The current runs east on the flood tide, west on the ebb,
        // stronger at mid-tide when the water is moving fastest.
        double tide = Tides.height(sim);
        currentDegrees = tide >= 0 ? 90 : 270;
        currentKnots = 0.2 + Math.abs(tide) * 0.9 + (sim.island.storm ? 0.6 : 0);
        if (isRough(sim) && now - lastRoughLogMinute > 2 * Sim.DAY_MINUTES) {
            lastRoughLogMinute = now;
            sim.log(now, EventLog.WEATHER, -1, Maturity.var(sim,
                    "The sea is rough today, white horses all the way to the horizon. Nobody is fishing far out.",
                    "A rough sea is breaking on the beach. The fishing is poor and the current is strong.",
                    "The sea has turned rough. Waves are coming over the sand where they usually gather shellfish."));
        } else if (!isRough(sim) && seaState(sim) <= 1 && now - lastCalmLogMinute > 5 * Sim.DAY_MINUTES) {
            lastCalmLogMinute = now;
            sim.log(now, EventLog.WEATHER, -1,
                    "The sea is calm and flat today, like glass. A good day to be out in it.");
        }
    }

    /** One line for the front page. */
    public static String summary(Sim sim) {
        return "Sea: " + seaStateName(sim) + ", swell " + Units.feet(sim.ocean.swellMetres)
                + ", current " + String.format("%.1f", sim.ocean.currentKnots) + " knots.";
    }

    // ------------------------------------------------------------- persistence

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        m.put("swellMetres", swellMetres);
        m.put("currentKnots", currentKnots);
        m.put("currentDegrees", currentDegrees);
        m.put("lastRoughLogMinute", lastRoughLogMinute);
        m.put("lastCalmLogMinute", lastCalmLogMinute);
        return m;
    }

    public void fromJson(Map<String, Object> m) {
        swellMetres = Json.num(m, "swellMetres", 0.5);
        currentKnots = Json.num(m, "currentKnots", 0.4);
        currentDegrees = Json.num(m, "currentDegrees", 90);
        lastRoughLogMinute = Json.lng(m, "lastRoughLogMinute", -100000);
        lastCalmLogMinute = Json.lng(m, "lastCalmLogMinute", -100000);
    }
}
