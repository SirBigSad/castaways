package com.castaway.sim.engine;

import java.util.HashMap;
import java.util.Map;

/**
 * Weather systems — pressure, fronts, regimes (v1.5: gap I5).
 *
 * <p>Before v1.5 the weather was a formula plus a random walk with no
 * memory: temperature from sines, rain chance from a few additive
 * terms, storms as a bare boolean with a geometric duration. It forgot
 * itself every hour, so there were no wet weeks, no droughts, no
 * seasons of storms to plan around.
 *
 * <p>Now the sky has a state:
 * <ul>
 *   <li><b>pressure</b> (hPa, ~1005–1025): a slow random walk. Falling
 *       pressure means weather coming; rising pressure means it clearing;</li>
 *   <li><b>regimes</b> — DRY, CALM, WET, STORMY — lasting days to
 *       weeks. A wet regime is a wet week; a dry regime is a drought
 *       to plan around. Regimes change on a roll, weighted by season
 *       and pressure;</li>
 *   <li><b>fronts</b> — when the regime turns wet or stormy, a front
 *       arrives: pressure drops sharply, the wind turns, and the rain
 *       sets in for days. The log names the arrival, not just the rain.</li>
 * </ul>
 *
 * <p>{@code Sim.updateWeather} reads the multipliers here (rain chance,
 * storm chance) — the regime is what gives the hourly weather its
 * memory. All randomness flows through {@code sim.rng}; all state
 * persists in JSON with tolerant defaults.
 */
public final class WeatherSystems {

    /** Weather regimes. Each lasts days to weeks. */
    public enum Regime {
        DRY, CALM, WET, STORMY
    }

    /** Sea-level pressure, hPa. */
    public double pressure = 1013;
    /** Current regime. */
    public Regime regime = Regime.CALM;
    /** Sim minute the current regime started. */
    public long regimeStartMinute = 0;
    /** Days the current regime is meant to last (rolled at the change).
     *  The opening regime runs a full fortnight: the landing weeks
     *  are settled weather, so the camp can build shelter, a fire and
     *  food stores before the first front arrives. A wet spell in
     *  week one, with no reserves at all, starved the camp outright
     *  in testing — the will collapse that follows a hungry week
     *  does not forgive a camp that has not had time to prepare. */
    public int regimeDays = 14;
    /** True while a front is passing (the first day of a wet/stormy turn). */
    public boolean frontPassing = false;
    /** Sim minute of the last front/regime log line. */
    public long lastLogMinute = -100000;
    /** Diagnostic: fronts that have arrived. */
    public int fronts;

    // ------------------------------------------------------------ multipliers

    /** Rain-chance multiplier for the regime. Read by
     *  {@code Sim.updateWeather}. Kept moderate for the same reason as
     *  {@link Seasons#rainMultiplier(Sim)}: regimes stack with season
     *  and year, and the product must leave dry hours in a wet week. */
    public double rainMultiplier() {
        switch (regime) {
            case DRY: return 0.3;
            case CALM: return 0.9;
            case WET: return 1.2;
            default: return 1.5; // STORMY
        }
    }

    /** Storm-start multiplier for the regime. Read by
     *  {@code Sim.updateWeather}. */
    public double stormMultiplier() {
        switch (regime) {
            case DRY: return 0.1;
            case CALM: return 0.5;
            case WET: return 1.5;
            default: return 3.0; // STORMY
        }
    }

    /** Plain words for the regime, for the front page. */
    public String regimeName() {
        switch (regime) {
            case DRY: return "a dry spell";
            case CALM: return "settled weather";
            case WET: return "a wet spell";
            default: return "stormy weather";
        }
    }

    /** Days the current regime has run. */
    public int regimeAgeDays(Sim sim) {
        return (int) ((sim.elapsedMinutes - regimeStartMinute) / Sim.DAY_MINUTES);
    }

    // ------------------------------------------------------------ hourly hook

    /** One sim-hour: pressure wanders, fronts pass, regimes turn.
     *  Called from {@code Sim.hourly()} BEFORE {@code updateWeather()},
     *  so the weather for this hour already knows the regime. */
    public void tickHourly(Sim sim) {
        long now = sim.elapsedMinutes;
        // Pressure: a slow walk, pulled toward the regime's home value.
        double home;
        switch (regime) {
            case DRY: home = 1021; break;
            case CALM: home = 1015; break;
            case WET: home = 1008; break;
            default: home = 1002; // STORMY
        }
        pressure += (home - pressure) * 0.01 + sim.rng.nextGaussian() * 0.25;
        pressure = Body.clamp(pressure, 985, 1035);

        // A front passes in its first day, then clears.
        if (frontPassing && regimeAgeDays(sim) >= 1) frontPassing = false;

        // Regime change: only once the regime has run its rolled length,
        // and only on an hourly roll so the change lands on a real hour.
        if (regimeAgeDays(sim) >= regimeDays && sim.rng.chance(0.05)) {
            changeRegime(sim);
        }
    }

    /** Roll a new regime, weighted by season and pressure, and log the
     *  front when the weather turns wet or stormy. */
    private void changeRegime(Sim sim) {
        long now = sim.elapsedMinutes;
        int season = Seasons.seasonIndex(sim);
        // Weights per season: dry season favours DRY, storm season
        // favours STORMY, wet season favours WET.
        double wDry = season == 2 ? 3.0 : season == 0 ? 0.5 : 1.0;
        double wCalm = 1.5;
        double wWet = season == 0 ? 2.2 : season == 3 ? 2.0 : 1.0;
        double wStorm = season == 3 ? 3.0 : season == 0 ? 1.0 : 0.5;
        if (pressure < 1005) { wWet *= 1.5; wStorm *= 1.5; wDry *= 0.5; }
        if (pressure > 1018) { wDry *= 1.5; wWet *= 0.5; wStorm *= 0.3; }
        double total = wDry + wCalm + wWet + wStorm;
        double roll = sim.rng.nextDouble() * total;
        Regime next;
        if (roll < wDry) next = Regime.DRY;
        else if (roll < wDry + wCalm) next = Regime.CALM;
        else if (roll < wDry + wCalm + wWet) next = Regime.WET;
        else next = Regime.STORMY;
        if (next == regime) {
            regimeDays += sim.rng.nextInt(2, 5); // same again, longer
            return;
        }
        Regime old = regime;
        regime = next;
        regimeStartMinute = now;
        regimeDays = sim.rng.nextInt(3, 11); // regimes last 3–10 days
        lastLogMinute = now;
        if (next == Regime.WET || next == Regime.STORMY) {
            frontPassing = true;
            fronts++;
            sim.log(now, EventLog.WEATHER, -1, Maturity.var(sim,
                    "A front is coming in off the sea. The pressure is falling and the sky has gone grey to the horizon.",
                    "The wind has turned and the clouds are piling up. A front is arriving — the rain will sit for days.",
                    "The barometer is dropping fast. A front is on its way, and it looks like a wet one."));
        } else if (next == Regime.DRY && (old == Regime.WET || old == Regime.STORMY)) {
            sim.log(now, EventLog.WEATHER, -1, Maturity.var(sim,
                    "The rain has cleared at last. The sky is opening up, and it looks like a dry spell is coming.",
                    "The front has passed. Blue sky, drying wind — the wet spell is over."));
        } else if (next == Regime.DRY) {
            sim.log(now, EventLog.WEATHER, -1,
                    "The weather has settled into a dry spell. Day after day of sun, and no rain in sight.");
        }
    }

    /** One line for the front page. */
    public String summary() {
        return "Weather: " + regimeName() + ", pressure " + (int) pressure + " hPa"
                + (frontPassing ? " — a front is passing." : ".");
    }

    // ------------------------------------------------------------- persistence

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        m.put("pressure", pressure);
        m.put("regime", regime.name());
        m.put("regimeStartMinute", regimeStartMinute);
        m.put("regimeDays", regimeDays);
        m.put("frontPassing", frontPassing);
        m.put("lastLogMinute", lastLogMinute);
        m.put("fronts", fronts);
        return m;
    }

    public void fromJson(Map<String, Object> m) {
        pressure = Json.num(m, "pressure", 1013);
        try {
            regime = Regime.valueOf(Json.str(m, "regime", "CALM"));
        } catch (IllegalArgumentException e) {
            regime = Regime.CALM;
        }
        regimeStartMinute = Json.lng(m, "regimeStartMinute", 0);
        regimeDays = Json.integer(m, "regimeDays", 4);
        frontPassing = Json.bool(m, "frontPassing", false);
        lastLogMinute = Json.lng(m, "lastLogMinute", -100000);
        fronts = Json.integer(m, "fronts", 0);
    }
}
