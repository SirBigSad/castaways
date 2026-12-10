package com.castaway.sim.engine;

/**
 * Blood and bleeding (v1.5 H8). Until now there was no blood volume, no
 * bleeding, and blood pressure was a dead stored number — 120/80 forever.
 * Now blood is real:
 *
 * <ul>
 *   <li>every open cut or bite bleeds, at a rate set by its severity —
 *       deep wounds bleed fast, shallow ones clot within hours, a
 *       bandage nearly stops the bleeding, lying down slows it;</li>
 *   <li>blood comes back slowly, and only when the person is fed and
 *       watered — a starving body cannot replace what it lost;</li>
 *   <li>blood pressure is a derived vital: it falls as blood is lost
 *       and the heart races to compensate, so a bleeding person shows
 *       it in their vitals long before they collapse;</li>
 *   <li>losing too much blood kills — pale and shaky, then barely
 *       conscious, then gone.</li>
 * </ul>
 *
 * <p>State lives on {@link Body} (bloodVolumeMl, bloodWarnLevel) and
 * persists with the save. All randomness flows through {@code sim.rng}
 * (this class itself draws none — thresholds are deterministic).
 */
public final class Blood {

    private Blood() {}

    /** Blood volume of a full, healthy adult, in millilitres. */
    public static final double FULL_VOLUME_ML = 5000;
    /** Below this volume the body can no longer keep going. */
    public static final double FATAL_VOLUME_ML = 1400;
    /** Warning thresholds, in millilitres (see Body.bloodWarnLevel). */
    public static final double WARN_SHAKY_ML = 3500;
    public static final double WARN_FAINT_ML = 2500;
    public static final double WARN_CRITICAL_ML = 1800;

    /**
     * Bleed rate of one wound, in millilitres per minute. Only open
     * cuts and bites bleed. Severity is the depth, and bleeding grows
     * with the square of it: a shallow cut (severity 20) loses about
     * 0.16 ml/min — a few mouthfuls over the hours it takes to close —
     * while a deep wound (severity 80) loses about 2.6 ml/min and can
     * kill in a day or two if nobody binds it. Untreated shallow wounds
     * clot after about six hours; deep wounds keep bleeding.
     */
    public static double bleedRateMlPerMin(Sim sim, Person p, BodyCondition c) {
        if (c.type != Types.ConditionType.CUT && c.type != Types.ConditionType.BITE) return 0;
        if (WoundCare.isInsectBite(c)) return 0;
        double rate = 0.0004 * c.severity * c.severity;
        if (c.severity > 50) rate *= 1.5; // deep wounds bleed faster
        long ageMin = sim.elapsedMinutes - c.onsetMinute;
        // v2.0 realism pass (Pedro 2026-12-09): a shallow cut stops bleeding within the hour; a deep
        // one slows over a day. (Was: every cut kept seeping for days and
        // people bled to death from thorn scratches.)
        if (c.severity <= 50) {
            if (ageMin > 60) return 0;
        } else if (ageMin > 1440) {
            rate *= 0.1;
        } else if (ageMin > 360) {
            rate *= 0.6;
        }
        rate *= WoundCare.bleedFactor(c); // a bandage nearly stops it
        if (p.activity == Types.Activity.REST || p.activity == Types.Activity.SLEEP) rate *= 0.7;
        return rate;
    }

    /** One sim-minute of bleeding and blood recovery for one person. */
    public static void tick(Sim sim, Person p) {
        Body b = p.body;
        double loss = 0;
        for (BodyCondition c : b.conditions) loss += bleedRateMlPerMin(sim, p, c);
        if (loss > 0) {
            b.bloodVolumeMl = Body.clamp(b.bloodVolumeMl - loss, 0, FULL_VOLUME_ML);
        } else {
            // The body replaces blood slowly — faster when fed and watered.
            double regen = (b.hunger > 50 && b.thirst > 50) ? 0.4 : 0.1;
            b.bloodVolumeMl = Body.clamp(b.bloodVolumeMl + regen, 0, FULL_VOLUME_ML);
        }
        // Low blood leaves a person weak and drained.
        if (b.bloodVolumeMl < WARN_SHAKY_ML) {
            b.energy = Body.clamp(b.energy - 0.01, 0, 100);
        }
        if (b.bloodVolumeMl < WARN_FAINT_ML) {
            b.energy = Body.clamp(b.energy - 0.01, 0, 100);
        }
        warn(sim, p);
        if (b.bloodVolumeMl <= FATAL_VOLUME_ML) {
            sim.die(p, Types.DeathCause.INJURY, "bled out from a wound no one could stop");
        }
    }

    /** Log each blood-loss threshold exactly once, as the person crosses it. */
    private static void warn(Sim sim, Person p) {
        Body b = p.body;
        long now = sim.elapsedMinutes;
        if (b.bloodVolumeMl < WARN_CRITICAL_ML && b.bloodWarnLevel < 3) {
            b.bloodWarnLevel = 3;
            sim.log(now, EventLog.HEALTH, p.id, Maturity.var(sim,
                    p.firstName + " is barely conscious. They have lost far too much blood.",
                    p.firstName + " is grey and barely conscious — they have lost far too much blood.",
                    p.firstName + " can hardly stay awake. The blood loss is catching up with them."));
        } else if (b.bloodVolumeMl < WARN_FAINT_ML && b.bloodWarnLevel < 2) {
            b.bloodWarnLevel = 2;
            sim.log(now, EventLog.HEALTH, p.id, Maturity.var(sim,
                    p.firstName + " is dizzy and faint from blood loss.",
                    p.firstName + " is dizzy and faint. They have lost a lot of blood.",
                    p.firstName + " sways on their feet. They have lost too much blood."));
        } else if (b.bloodVolumeMl < WARN_SHAKY_ML && b.bloodWarnLevel < 1) {
            b.bloodWarnLevel = 1;
            sim.log(now, EventLog.HEALTH, p.id, Maturity.var(sim,
                    p.firstName + " looks pale and shaky from blood loss.",
                    p.firstName + " looks pale and shaky. The wound is still bleeding.",
                    p.firstName + " is pale and shaky — they have lost blood and it shows."));
        } else if (b.bloodVolumeMl > 4000 && b.bloodWarnLevel > 0) {
            b.bloodWarnLevel = 0; // recovered: the warnings can fire again
        }
    }

    /**
     * Blood pressure as a derived vital, called from Agent.updateVitals.
     * Pressure falls as blood is lost (about 65/38 at half volume) and
     * the heart races to compensate. Both values ease toward their
     * targets rather than jumping, the way the other vitals do.
     */
    public static void deriveVitals(Sim sim, Person p) {
        Body b = p.body;
        double lostFraction = Body.clamp((FULL_VOLUME_ML - b.bloodVolumeMl) / FULL_VOLUME_ML, 0, 1);
        double targetSys = 120 - 65 * lostFraction;
        double targetDia = 80 - 38 * lostFraction;
        b.systolic = b.systolic + (targetSys - b.systolic) * 0.01;
        b.diastolic = b.diastolic + (targetDia - b.diastolic) * 0.01;
        // The heart compensates: a racing pulse on a bleeding person.
        double targetHr = 72 + 55 * lostFraction;
        b.heartRate = b.heartRate + (targetHr - b.heartRate) * 0.01;
    }

    /** Fraction of blood lost, 0..1 — read by the organs (kidneys, brain). */
    public static double lostFraction(Person p) {
        return Body.clamp((FULL_VOLUME_ML - p.body.bloodVolumeMl) / FULL_VOLUME_ML, 0, 1);
    }
}
