package com.castaway.sim.engine;

/**
 * v2.0 realism pass (Pedro, 2026-12-09: "as realistic as possible",
 * including illness deaths among children).
 *
 * <p>Among real foragers illness is about 70% of all deaths, about 27% of
 * babies die in their first year and about half of children die before
 * 15 (Gurven &amp; Kaplan 2007; Volk &amp; Atkinson 2013). The sim had
 * illness that never killed. This adds the missing toll: a small daily,
 * age-dependent chance that a fever takes hold and, three days later,
 * kills.
 *
 * <p>No RNG stream and no saved state: every roll is a pure hash of
 * (seed, person, day), so it cannot shift any other system's draws, a
 * save reloads identically, and the onset can look three days ahead to
 * the outcome.
 */
public final class IllnessToll {
    private IllnessToll() {}

    private static final int COURSE_DAYS = 3;

    /** Yearly chance of a fatal illness by age. First-year figure sits on
     *  top of the 12% lost at birth, giving roughly the forager 27%. */
    static double yearlyRisk(Person p) {
        int a = p.ageYears;
        if (a < 1) return 0.17;
        if (a < 5) return 0.054;
        if (a < 15) return 0.013;
        if (a < 40) return 0.006;
        if (a < 60) return 0.012;
        return 0.04;
    }

    private static long mix(long z) {
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    private static double unit(Sim sim, int personId, long key, long salt) {
        long h = mix(mix(sim.seed * 0x9E3779B97F4A7C15L + personId) + key * 0xD1B54A32D192ED03L + salt);
        return (h >>> 11) / (double) (1L << 53);
    }

    /** A reproducible 0..1 roll keyed to person, moment and purpose. */
    public static double roll(Sim sim, Person p, long key, long salt) {
        return unit(sim, p.id, key, salt);
    }

    private static boolean fatalOn(Sim sim, Person p, long day) {
        return unit(sim, p.id, day, 17) < yearlyRisk(p) / 365.0;
    }

    /** True while this person is in the last days of a fever that will kill them. */
    public static boolean isDying(Sim sim, Person p) {
        if (p == null || !p.alive) return false;
        long day = sim.dayNumber();
        for (int d = 0; d <= COURSE_DAYS; d++) if (fatalOn(sim, p, day + d)) return true;
        return false;
    }

    /** Is this episode (asthma attack, allergic reaction) one of the
     *  severe ones? Fixed for the whole episode by its onset minute. */
    public static boolean severeEpisode(Sim sim, Person p, BodyCondition c, double share) {
        return unit(sim, p.id, c.onsetMinute, 29) < share;
    }

    public static void tickDaily(Sim sim) {
        long day = sim.dayNumber();
        long now = sim.elapsedMinutes;
        for (Person p : new java.util.ArrayList<>(sim.people)) {
            if (!p.alive || p.departed) continue;
            if (fatalOn(sim, p, day)) {
                boolean small = p.ageYears < 5;
                sim.die(p, Types.DeathCause.ILLNESS, small
                        ? "died of a fever, too small to fight it"
                        : "died of a fever that would not break");
                continue;
            }
            if (isDying(sim, p)) {
                BodyCondition f = p.body.getCondition(Types.ConditionType.FEVER);
                if (f != null && f.severity < 80) f.severity = Math.min(95, f.severity + 12);
            }
            if (fatalOn(sim, p, day + COURSE_DAYS)
                    && !p.body.hasCondition(Types.ConditionType.FEVER)) {
                p.body.addCondition(new BodyCondition(Types.ConditionType.FEVER, null, 70, now,
                        "a fever that would not break"));
                sim.log(now, EventLog.HEALTH, p.id, p.ageYears < 5
                        ? p.firstName + " is burning with fever and will not feed. Nobody in camp knows what to do for it."
                        : p.firstName + " has come down with a high fever, and it is not easing.");
            }
        }
    }
}
