package com.castaway.sim.engine;

/**
 * Pain (v1.5 H10). Until now there was no pain field anywhere: a person
 * with a fractured shin would carry on at full speed. Pain is derived
 * from what the body is actually suffering — conditions, weighted by
 * how much each kind hurts, plus the worst damaged part — and it is
 * stored on {@link Body#pain} so the person page can show it:
 *
 * <ul>
 *   <li>pain at 70 or above is too much to work through — the person
 *       lies down instead;</li>
 *   <li>pain slows strenuous work and makes it more likely to fail;</li>
 *   <li>pain keeps a person from sleeping properly, and it wears on
 *       mood, stress and the will to live over hours.</li>
 * </ul>
 *
 * <p>Pain is computed, not stored as an independent state: {@link #update}
 * recomputes it from conditions and parts each minute, so it can never
 * drift out of step with the body. It persists in the save only so a
 * loaded world shows the same value before its first tick.
 */
public final class Pain {

    private Pain() {}

    /** Pain at or above this is too much to work through. */
    public static final double REST_THRESHOLD = 70;
    /** Pain above this starts to spoil sleep and work. */
    public static final double NOTICEABLE = 40;

    /** Current pain level for a person, 0..100, from conditions + parts. */
    public static double level(Sim sim, Person p) {
        double pain = 0;
        for (BodyCondition c : p.body.conditions) {
            switch (c.type) {
                case FRACTURE: pain += c.severity * 2.0; break; // v1.8.12 W3: a fresh break (sev 35-45) lands at 70-90, at/above REST_THRESHOLD 70, so fracture pain pushes toward REST instead of sitting at 31-41 while the person works through it
                case BURN: pain += c.severity * 0.8; break;
                case CHILDBIRTH: pain += c.severity * 0.7; break;
                case TOOTHACHE: pain += c.severity * 0.6; break;
                case SPRAIN: pain += c.severity * 0.5; break;
                case CUT: case BITE: pain += c.severity * 0.4; break;
                case INFECTION: pain += c.severity * 0.3; break;
                // v1.6 slowsick: scurvy gums, salt cramps, goitre pressure,
                // red-tide poisoning and parasites all hurt.
                case SCURVY: pain += c.severity * 0.3; break;
                case SALT_DEFICIENCY: pain += c.severity * 0.5; break;
                case GOITRE: pain += c.severity * 0.2; break;
                case RED_TIDE_POISONING: pain += c.severity * 0.4; break;
                case PARASITES: pain += c.severity * 0.3; break;
                case BLISTER: pain += c.severity * 0.3; break;
                case SUNBURN: pain += c.severity * 0.2; break;
                case ASTHMA_ATTACK: pain += c.severity * 0.2; break;
                default: break;
            }
        }
        // The worst damaged part hurts on its own, even once its
        // condition has cleared.
        double worst = 100;
        for (double v : p.body.parts) if (v < worst) worst = v;
        if (worst < 70) pain += (70 - worst) * 0.3;
        return Body.clamp(pain, 0, 100);
    }

    /** Recompute and store this person's pain (one sim-minute). */
    public static void update(Sim sim, Person p) {
        p.body.pain = level(sim, p);
    }

    /** Is this person in too much pain to work? */
    public static boolean needsRest(Person p) {
        return p.body.pain >= REST_THRESHOLD;
    }

    /**
     * Work-speed factor for strenuous jobs, 1.0 when pain-free down to
     * 0.6 at maximum pain. Read by Agent's work-option weights.
     */
    public static double workFactor(Person p) {
        return 1.0 - Body.clamp(p.body.pain, 0, 100) / 250.0;
    }

    /**
     * Sleep-recovery factor, 1.0 when pain-free down to 0.5 at maximum
     * pain. Read by Agent's sleep gain — pain keeps you from resting.
     */
    public static double sleepFactor(Person p) {
        return 1.0 - Body.clamp(p.body.pain, 0, 100) / 200.0;
    }
}
