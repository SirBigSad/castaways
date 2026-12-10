package com.castaway.sim.engine;

/**
 * Teeth (v1.5 H11). All 32 teeth are tracked as body parts, but until now
 * they were a one-way ratchet: a toothache grew forever, never treated,
 * and a tooth could never be lost or pulled. Now teeth have a real life:
 *
 * <ul>
 *   <li>decay: poor hygiene slowly rots teeth; a tooth that reaches
 *       condition 0 is lost, not merely hurt — the loss is logged
 *       exactly once (see Body.teethLostMask) and the tooth never grows
 *       back;</li>
 *   <li>toothache follows the tooth: a mild ache can pass on its own,
 *       a rotting tooth keeps hurting until it is dealt with, and once
 *       the tooth is gone the ache goes with it;</li>
 *   <li>care: chewing a bitter healing leaf eases an aching tooth, and
 *       a dead tooth (condition 20 or below) can be pulled — painful
 *       and bloody, but the ache ends.</li>
 * </ul>
 *
 * <p>All randomness flows through {@code sim.rng}. Lost teeth persist
 * in {@link Body#teethLostMask}.
 */
public final class Dental {

    private Dental() {}

    /** First tooth ordinal (BodyPart.TOOTH_U_R_WISDOM). */
    private static final int FIRST_TOOTH = BodyPart.TOOTH_U_R_WISDOM.ordinal();
    /** A tooth at or below this condition is dead and ready to be pulled. */
    public static final double DEAD_TOOTH_CONDITION = 20;
    /** Blood lost pulling a tooth, in millilitres. */
    public static final double EXTRACTION_BLOOD_ML = 50;

    /** Is this tooth already lost? */
    public static boolean isToothLost(Body body, BodyPart tooth) {
        if (!tooth.isTooth()) return false;
        int i = tooth.ordinal() - FIRST_TOOTH;
        return (body.teethLostMask & (1L << i)) != 0;
    }

    /** How many teeth has this person lost? */
    public static int lostTeethCount(Body body) {
        return Long.bitCount(body.teethLostMask);
    }

    /**
     * Lose a tooth. Sets the part condition to 0, marks the bit so the
     * loss is logged exactly once and the tooth never regrows, and ends
     * any toothache that was coming from that tooth.
     */
    public static void loseTooth(Sim sim, Person p, BodyPart tooth, String how) {
        if (!tooth.isTooth() || isToothLost(p.body, tooth)) return;
        int i = tooth.ordinal() - FIRST_TOOTH;
        p.body.teethLostMask |= (1L << i);
        p.body.parts[tooth.ordinal()] = 0;
        BodyCondition ache = p.body.getCondition(Types.ConditionType.TOOTHACHE);
        if (ache != null && ache.part == tooth) p.body.removeCondition(Types.ConditionType.TOOTHACHE);
        sim.log(sim.elapsedMinutes, EventLog.HEALTH, p.id,
                p.firstName + " lost a tooth — " + how + ".");
    }

    /**
     * Hourly tooth upkeep: decay from poor hygiene, and any tooth that
     * has reached 0 (for instance from the hourly toothache event in
     * Sim) is recorded as lost. Babies have no teeth to lose yet.
     */
    public static void tickHourly(Sim sim, Person p) {
        if (!p.alive || p.ageYears == 0) return;
        // Decay: a dirty mouth rots teeth — and decay deepens where
        // damage already is, the way a cavity does: the worst tooth
        // takes the hit.
        if (p.body.hygiene < 50 && sim.rng.chance(0.015)) {
            BodyPart worst = null;
            double worstCond = 100;
            for (int i = 0; i < 32; i++) {
                BodyPart t = BodyPart.ALL.get(FIRST_TOOTH + i);
                if (!isToothLost(p.body, t) && p.body.partCondition(t) < worstCond) {
                    worstCond = p.body.partCondition(t);
                    worst = t;
                }
            }
            if (worst != null) {
                p.body.damagePart(worst, 5);
                if (p.body.partCondition(worst) <= 0) {
                    loseTooth(sim, p, worst, "it rotted away");
                }
            }
        }
        // A tooth already at 0 is lost, however it got there.
        for (int i = 0; i < 32; i++) {
            BodyPart tooth = BodyPart.ALL.get(FIRST_TOOTH + i);
            if (p.body.partCondition(tooth) <= 0 && !isToothLost(p.body, tooth)) {
                loseTooth(sim, p, tooth, "it gave out");
            }
        }
    }

    /**
     * Resolve a TREAT_TOOTH activity: the person tends their own aching
     * tooth. A dead tooth gets pulled — it hurts and it bleeds, but the
     * ache is over. A living tooth gets a chewed healing leaf if there
     * are herbs, or a cold stone pressed to it if there are not.
     */
    public static void resolveTreatTooth(Sim sim, Person p) {
        long now = sim.elapsedMinutes;
        BodyCondition ache = p.body.getCondition(Types.ConditionType.TOOTHACHE);
        if (ache == null) return;
        BodyPart tooth = ache.part;
        if (tooth == null || !tooth.isTooth()) {
            // Find the worst tooth to blame the ache on.
            BodyPart worst = null;
            double worstCond = 100;
            for (int i = 0; i < 32; i++) {
                BodyPart t = BodyPart.ALL.get(FIRST_TOOTH + i);
                if (!isToothLost(p.body, t) && p.body.partCondition(t) < worstCond) {
                    worstCond = p.body.partCondition(t);
                    worst = t;
                }
            }
            tooth = worst;
        }
        if (tooth != null && p.body.partCondition(tooth) <= DEAD_TOOTH_CONDITION) {
            // Pull it. It hurts, it bleeds a little, and then it is over.
            p.body.bloodVolumeMl = Body.clamp(p.body.bloodVolumeMl - EXTRACTION_BLOOD_ML, 0, Blood.FULL_VOLUME_ML);
            loseTooth(sim, p, tooth, "they pulled it out");
            p.practice(Types.Skill.HEALING, 0.3, now);
            sim.log(now, EventLog.HEALTH, p.id, Maturity.var(sim,
                    p.firstName + " pulled the dead tooth out themself. The ache is gone; their mouth is bloody.",
                    p.firstName + " worked the dead tooth loose and pulled it. It hurt, and then the ache was gone.",
                    p.firstName + " pulled their own rotten tooth. They spat blood, and the throbbing stopped."));
            return;
        }
        if (sim.island.resource(Types.Resource.HERBS) >= 1) {
            sim.island.addResource(Types.Resource.HERBS, -1);
            ache.severity = Math.max(0, ache.severity - 20);
            if (ache.severity <= 0) p.body.removeCondition(Types.ConditionType.TOOTHACHE);
            p.practice(Types.Skill.PLANT_KNOWLEDGE, 0.2, now);
            sim.log(now, EventLog.HEALTH, p.id,
                    p.firstName + " chewed a bitter leaf against the toothache. It numbs the worst of it.");
        } else {
            ache.severity = Math.max(0, ache.severity - 5);
            if (ache.severity <= 0) p.body.removeCondition(Types.ConditionType.TOOTHACHE);
            sim.log(now, EventLog.HEALTH, p.id,
                    p.firstName + " pressed a cold stone to their aching tooth and waited for it to ease.");
        }
    }
}
