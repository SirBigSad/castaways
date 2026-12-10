package com.castaway.sim.engine;

/**
 * Fire as a real mechanic — v1.5 H20, H21, H23.
 *
 * <p>Before v1.5, {@code fireIntensity} was written on lighting (+70) and
 * tending (+10) but never read: a roaring fire and a dying ember cooked,
 * warmed and purified equally, and wind and rain never touched the fire
 * at all. Now:
 *
 * <ul>
 *   <li><b>H20 — intensity matters.</b> Intensity drifts toward the fuel
 *       level (a starving fire burns low), gates cooking
 *       ({@link #cookingPower}), warmth ({@link #warmthFactor}) and
 *       water-boiling ({@link #boilsWater}). Embers and a roaring fire
 *       are logged when the fire crosses those states.</li>
 *   <li><b>H21 — weather matters.</b> Wind and rain multiply the fuel
 *       burn rate ({@link #burnMultiplier}); heavy rain drags the
 *       intensity down every hour; a storm can kill the fire outright
 *       ({@link #hourlyFire}).</li>
 *   <li><b>H23 — fire spreads.</b> A roaring fire in dry wind can jump
 *       to a shelter or into the jungle ({@link #maybeSpread}). A spread
 *       spends the fire's intensity, so it cannot chain every hour.</li>
 * </ul>
 *
 * <p>All randomness flows through {@code sim.rng}. No new persisted state:
 * the spread brake is the intensity drop, and the ember/roaring logs are
 * threshold crossings.
 */
public final class Fire {

    private Fire() {}

    /** Intensity below which the fire is only embers. */
    public static final double EMBER_BELOW = 25;
    /** Intensity at or above which the fire is roaring. */
    public static final double ROARING_AT = 60;
    /** Intensity at or above which water boils (purifies). */
    public static final double BOIL_AT = 40;
    /** Cooking power below which nothing cooks at all. */
    public static final double COOK_MIN = 0.30;
    /** Cooking power below which only half the fish cooks. */
    public static final double COOK_HALF_BELOW = 0.60;

    // ------------------------------------------------------------- H20: read it

    /** How well the fire cooks, warms and boils: 0 (no fire) to 1
     *  (roaring). The cooking gate, the warmth factor and the boil test
     *  all read this one number. */
    public static double cookingPower(Sim sim) {
        if (!sim.island.fireLit) return 0;
        return Body.clamp(sim.island.fireIntensity / 100.0, 0, 1);
    }

    /** Warmth the fire gives to someone at the beach, 0..1. A dying
     *  ember barely warms anyone; a roaring fire warms the whole camp. */
    public static double warmthFactor(Sim sim) {
        return cookingPower(sim);
    }

    /** True when the fire is hot enough to boil (purify) water. */
    public static boolean boilsWater(Sim sim) {
        return sim.island.fireLit && sim.island.fireIntensity >= BOIL_AT;
    }

    /** Per-tick: intensity drifts toward the fuel level — a fire with
     *  little fuel left burns low, a well-fed fire burns hot. Logs when
     *  the fire crosses into embers or back up to a roaring fire. */
    public static void driftIntensity(Sim sim) {
        if (!sim.island.fireLit) return;
        double prev = sim.island.fireIntensity;
        sim.island.fireIntensity += (sim.island.fireFuel - sim.island.fireIntensity) * 0.002;
        sim.island.fireIntensity = Body.clamp(sim.island.fireIntensity, 0, 100);
        double now = sim.island.fireIntensity;
        if (prev >= EMBER_BELOW && now < EMBER_BELOW) {
            sim.log(sim.elapsedMinutes, EventLog.FIRE, -1,
                    "The fire has burned down to embers. It gives almost no heat now.");
        } else if (prev < ROARING_AT && now >= ROARING_AT
                && sim.elapsedMinutes - sim.island.lastFireRoarMinute > 5 * Sim.DAY_MINUTES) {
            // 5-day cooldown: tending the fire back over the threshold
            // every day would spam the log (59 lines in one 60-day run).
            sim.island.lastFireRoarMinute = sim.elapsedMinutes;
            sim.log(sim.elapsedMinutes, EventLog.FIRE, -1,
                    "The fire is burning strong, flames high enough to cook on properly.");
        }
    }

    // ------------------------------------------------------------ H21: weather

    /** Fuel burn multiplier: wind and rain make a fire eat its fuel
     *  faster. Calm and dry is 1.0; a 40 km/h wind is ~1.7; 10 mm/h of
     *  rain adds ~1.2 on top. */
    public static double burnMultiplier(Sim sim) {
        double m = 1.0 + sim.island.windKmh / 60.0 + sim.island.rainMmPerHour * 0.12;
        return Math.max(1.0, m);
    }

    /** Hourly fire/weather interaction. Called once per hour from
     *  {@link Sim#hourly()}, after the weather update: heavy rain drags
     *  the intensity down, and a storm can kill the fire outright. */
    public static void hourlyFire(Sim sim) {
        if (!sim.island.fireLit) return;
        long now = sim.elapsedMinutes;
        double rain = sim.island.rainMmPerHour;
        // Heavy rain soaks the fire down; light rain only troubles it.
        if (rain > 8) {
            sim.island.fireIntensity = Body.clamp(sim.island.fireIntensity - 8, 0, 100);
        } else if (rain > 2) {
            sim.island.fireIntensity = Body.clamp(sim.island.fireIntensity - 3, 0, 100);
        }
        // A storm can kill an untended fire outright: about 5% per hour
        // in driving rain, so roughly two in five fires die in a long storm.
        if (sim.island.storm && rain > 10 && sim.rng.chance(0.05)) {
            sim.island.fireLit = false;
            sim.island.fireIntensity = 0;
            sim.log(now, EventLog.FIRE, -1,
                    "The storm killed the fire — rain hammered it flat and the embers hissed out.");
            for (Person p : sim.people) {
                if (p.alive) {
                    p.mind.hope = Mind.clamp(p.mind.hope - 4);
                    p.mind.morale = Mind.clamp(p.mind.morale - 4);
                }
            }
            return;
        }
        maybeSpread(sim);
    }

    // ------------------------------------------------------------ H23: spread

    /** Hourly spread roll: a roaring fire in dry wind can jump. Called
     *  from {@link #hourlyFire}; also public so the probe can stage it.
     *  Base chance ~0.04%/hour at intensity 70 in a 30 km/h wind — about
     *  one spread per hundred dry, windy, well-fed days. A spread spends
     *  35 intensity, so it cannot chain hour after hour. */
    public static void maybeSpread(Sim sim) {
        if (!sim.island.fireLit) return;
        if (sim.island.fireIntensity < ROARING_AT) return;
        if (sim.island.rainMmPerHour >= 0.5) return; // wet ground does not carry fire
        if (sim.island.humidity >= 85) return;
        if (sim.island.windKmh < 20) return;
        double p = 0.0004 * (sim.island.fireIntensity / 70.0) * (sim.island.windKmh / 30.0);
        if (!sim.rng.chance(p)) return;
        spreadFire(sim);
    }

    /** A spread event: the fire jumps to a camp structure (a shelter
     *  burning down is a real island event) or into the dry jungle. */
    public static void spreadFire(Sim sim) {
        long now = sim.elapsedMinutes;
        // Burnable structures at the beach camp (the fire pit itself is stone).
        Structure target = null;
        for (Structure s : sim.island.structures) {
            if (s.place != Types.Place.BEACH) continue;
            if (s.type == Types.StructureType.FIRE_PIT) continue;
            if (s.condition <= 0) continue;
            if (target == null || s.condition < target.condition) target = s;
        }
        if (target != null && sim.rng.chance(0.65)) {
            double damage = 30 + sim.rng.range(0, 40);
            target.condition = Body.clamp(target.condition - damage, 0, 100);
            String what = target.type.name().toLowerCase().replace('_', ' ');
            if (target.condition <= 0) {
                sim.island.structures.remove(target);
                sim.log(now, EventLog.FIRE, -1,
                        "The fire jumped to the " + what + ". By the time anyone got water on it,"
                        + " the " + what + " had burned to the ground.");
            } else {
                sim.log(now, EventLog.FIRE, -1,
                        "The fire jumped to the " + what + ". They beat it out with wet leaves,"
                        + " but the " + what + " is scorched and weakened.");
            }
        } else {
            sim.island.addResource(Types.Resource.FIREWOOD, -15);
            sim.log(now, EventLog.FIRE, -1,
                    "The wind threw sparks into the dry jungle. A patch of undergrowth caught"
                    + " and burned before the damp stopped it.");
        }
        // The spread spends the fire: it cannot immediately jump again.
        sim.island.fireIntensity = Body.clamp(sim.island.fireIntensity - 35, 0, 100);
        for (Person p : sim.people) {
            if (p.alive) p.mind.hope = Mind.clamp(p.mind.hope - 2);
        }
    }

    /** Plain-language summary of the cooking fire for the front page.
     *  v1.8.12 W5 (deep gap 19): this is the COOKING fire, and it says
     *  so — the camp has two fires, and the signal fire has its own
     *  line (Escape.signalSummary). A bare "fire" here is what let the
     *  summary say "No fire" while the signal fire burned. */
    public static String fireSummary(Sim sim) {
        if (!sim.island.fireLit) return "no cooking fire";
        double i = sim.island.fireIntensity;
        if (i >= ROARING_AT) return "a roaring cooking fire";
        if (i >= BOIL_AT) return "a good cooking fire, hot enough to cook on";
        if (i >= EMBER_BELOW) return "a low cooking fire, barely enough to cook on";
        return "dying cooking embers";
    }
}
