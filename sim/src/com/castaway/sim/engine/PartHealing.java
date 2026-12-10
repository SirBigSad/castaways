package com.castaway.sim.engine;

/**
 * Part-condition healing (v1.5 H13). {@link Body#healPart} existed with
 * zero call sites: a thorn cut left the hand at 92 forever, childbirth
 * left the pelvis damaged forever, while the condition attached to the
 * same injury healed — the body model and the condition model were
 * disconnected. Now they heal together:
 *
 * <ul>
 *   <li>when a condition's severity falls, the part it sits on heals
 *       alongside it (see {@link #healAlongside}) — a cut hand recovers
 *       as the cut closes;</li>
 *   <li>parts with no active condition heal slowly on their own, faster
 *       when the person is fed and watered (see {@link #passiveHeal}).</li>
 * </ul>
 *
 * <p>Two exceptions, both honest: teeth never heal (enamel does not
 * regrow — see Dental), and an unsplinted fracture never knits (see
 * WoundCare). Organs heal more slowly than flesh.
 */
public final class PartHealing {

    private PartHealing() {}

    /** How much of a condition's severity drop becomes part healing. */
    public static final double ALONGSIDE_FACTOR = 0.6;
    /** Organs heal at this fraction of the flesh rate. */
    public static final double ORGAN_FACTOR = 0.3;
    /** Passive healing per hour for a damaged part with no condition. */
    public static final double PASSIVE_PER_HOUR = 0.15;

    /** Is this part an organ (heart, lungs, liver, stomach, intestines,
     *  kidneys, bladder, brain)? */
    public static boolean isOrgan(BodyPart part) {
        switch (part) {
            case HEART: case LUNG_LEFT: case LUNG_RIGHT: case LIVER:
            case STOMACH: case INTESTINES: case KIDNEYS: case BLADDER:
            case BRAIN:
                return true;
            default:
                return false;
        }
    }

    /**
     * Heal the part a condition sits on, in step with the condition's
     * own recovery. Called whenever a condition's severity falls.
     * Teeth never heal; an unsplinted fracture never knits.
     */
    public static void healAlongside(Sim sim, Person p, BodyCondition c, double severityDrop) {
        if (c.part == null || severityDrop <= 0) return;
        if (c.part.isTooth()) return; // enamel does not regrow
        if (c.type == Types.ConditionType.FRACTURE && !c.splinted) return;
        double factor = isOrgan(c.part) ? ORGAN_FACTOR : ALONGSIDE_FACTOR;
        // v1.6 slowsick: scurvy and uncontrolled diabetes slow the knitting.
        factor *= sim.slowSickness.healRateFactor(p);
        p.body.healPart(c.part, severityDrop * factor);
    }

    /**
     * Hourly passive healing: every damaged part with no active
     * condition on it knits a little on its own — the pelvis after
     * childbirth, the shin after a pig charge once the bruise has
     * cleared. Starving or parched bodies heal at a fraction of the
     * rate; teeth never heal; an unsplinted fracture never knits.
     */
    public static void passiveHeal(Sim sim, Person p) {
        if (!p.alive || p.ageYears == 0) return;
        double base = PASSIVE_PER_HOUR;
        if (p.body.hunger < 30 || p.body.thirst < 30) base *= 0.4;
        if (p.body.hasCondition(Types.ConditionType.STARVATION)) base *= 0.3;
        // v1.6 slowsick: scurvy and uncontrolled diabetes slow the knitting.
        base *= sim.slowSickness.healRateFactor(p);
        for (BodyPart part : BodyPart.ALL) {
            if (part.isTooth()) continue;
            double v = p.body.partCondition(part);
            if (v >= 100) continue;
            if (hasConditionOnPart(p, part)) continue;
            double rate = isOrgan(part) ? base * ORGAN_FACTOR : base;
            p.body.healPart(part, rate);
        }
    }

    /** Is there an active condition sitting on this part? */
    public static boolean hasConditionOnPart(Person p, BodyPart part) {
        for (BodyCondition c : p.body.conditions) {
            if (c.part == part) return true;
        }
        return false;
    }
}
