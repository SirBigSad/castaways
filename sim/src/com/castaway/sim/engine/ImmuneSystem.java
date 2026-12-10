package com.castaway.sim.engine;

/**
 * Immune system (v1.5 H9). Until now infection progression used only the
 * {@code treated} flag and overall health — no immune strength, no
 * antibodies, no per-person resistance, no acquired immunity after
 * surviving an illness. The same person got the same infection the same
 * way forever. Now:
 *
 * <ul>
 *   <li>every person has an immune strength (see Body.immuneStrength),
 *       set at the start from age and chronic conditions — the young
 *       start stronger than the old, diabetics and smokers weaker;</li>
 *   <li>resistance is read from the body and the life lived: health,
 *       food, water and sleep feed it, and the trauma marks v1.4 leaves
 *       behind count — a body that nearly died and came back is a body
 *       that has been tested;</li>
 *   <li>surviving an illness leaves acquired immunity (see
 *       Body.immunities): the next time that illness comes around it
 *       starts milder and grows more slowly, and the person is a
 *       little hardier for having beaten it.</li>
 * </ul>
 *
 * <p>State lives on {@link Body} (immuneStrength, immunities) and
 * persists with the save. All randomness flows through {@code sim.rng}
 * (this class itself draws none).
 */
public final class ImmuneSystem {

    private ImmuneSystem() {}

    /** Baseline immune strength from age and chronic conditions. */
    public static double baseline(int ageYears, boolean diabetic, boolean smoker) {
        double s = 82 - ageYears * 0.35; // a 19-year-old near 75, a 63-year-old near 60
        if (diabetic) s -= 10;
        if (smoker) s -= 5;
        return Body.clamp(s, 25, 90);
    }

    /**
     * Resistance to infection and illness right now, 0..100. Immune
     * strength is the base; health, food, water and sleep move it; the
     * trauma marks v1.4 leaves behind count too — "nearly died" and
     * "nearly starved" are bodies that have been tested.
     */
    public static double resistance(Sim sim, Person p) {
        double r = p.body.immuneStrength * 0.55 + p.body.overallHealth() * 0.25;
        if (p.body.hunger < 30 || p.body.thirst < 30) r -= 10;
        if (p.body.sleep < 30) r -= 5;
        if (p.mind.personality != null) {
            r += p.mind.personality.markWeight("nearly died") * 0.05;
            r += p.mind.personality.markWeight("nearly starved") * 0.03;
        }
        return Body.clamp(r, 0, 100);
    }

    /**
     * How much a wound's chance of infecting is multiplied by this
     * person's resistance (and by immunity to that kind of infection).
     */
    public static double infectionChanceFactor(Sim sim, Person p, String kind) {
        double f = 1.0 - resistance(sim, p) / 200.0; // 0.5..1.0
        if (p.body.immunities.contains(kind)) f *= 0.6;
        return Math.max(0.3, f);
    }

    /**
     * How much an infection or illness grows per minute, multiplied by
     * this person's resistance (and by immunity to that kind).
     */
    public static double growthFactor(Sim sim, Person p, String kind) {
        double f = 1.0 - resistance(sim, p) / 250.0; // 0.6..1.0
        if (p.body.immunities.contains(kind)) f *= 0.55;
        return Math.max(0.3, f);
    }

    /**
     * Record that this person beat an illness. The first time for a
     * kind, it is logged — their body knows this one now — and the
     * immune strength rises a little, permanently.
     */
    public static void noteRecovery(Sim sim, Person p, String kind) {
        if (kind == null) return;
        if (!p.body.immunities.contains(kind)) {
            p.body.immunities.add(kind);
            sim.log(sim.elapsedMinutes, EventLog.HEALTH, p.id,
                    p.firstName + " has fought off " + kind + " and seems hardier for it.");
        }
        p.body.immuneStrength = Body.clamp(p.body.immuneStrength + 2, 0, 95);
    }

    /** Hourly drift: good food, water and rest build immunity up; hunger
     *  and thirst wear it down. */
    public static void driftHourly(Sim sim, Person p) {
        if (!p.alive || p.ageYears == 0) return;
        if (p.body.hunger > 50 && p.body.thirst > 50 && p.body.sleep > 40) {
            p.body.immuneStrength = Body.clamp(p.body.immuneStrength + 0.05, 0, 95);
        } else if (p.body.hunger < 25 || p.body.thirst < 25) {
            p.body.immuneStrength = Body.clamp(p.body.immuneStrength - 0.08, 0, 95);
        }
    }
}
