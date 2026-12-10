package com.castaway.sim.engine;

/**
 * Organs with distinct functions (v1.5 H12). Organs existed as BodyPart
 * entries only — the only two ever referenced were LUNG_LEFT (asthma)
 * and STOMACH (food poisoning) — and every part fed identically into
 * overallHealth(). A failing liver and a broken finger were
 * interchangeable. They are not any more: each organ has its own job,
 * its own way of being damaged, and its own way of failing.
 *
 * <ul>
 *   <li>heart — pumps blood; a weak heart drains energy and, at the
 *       edge, simply gives out;</li>
 *   <li>liver — clears toxins; food poisoning damages it, and a failing
 *       liver makes the person sick in a way no wound does;</li>
 *   <li>kidneys — keep water in the body; dehydration damages them, and
 *       failing kidneys cannot hold water at all;</li>
 *   <li>brain — thinking and staying upright; heat and hard falls
 *       damage it, and a badly hurt brain leaves a person confused;</li>
 *   <li>intestines — take nourishment from food; damaged guts absorb
 *       only part of every meal;</li>
 *   <li>bladder — failing, it is constant discomfort, not a crisis;</li>
 *   <li>lungs — damaged lungs cannot take in enough air, so energy and
 *       blood oxygen fall;</li>
 *   <li>stomach — food poisoning hurts it directly.</li>
 * </ul>
 *
 * <p>Organ failure kills differently from a broken finger: the heart
 * and the brain kill as INJURY, the liver and kidneys as ILLNESS, and
 * each is logged in plain language when it starts to fail. State is the
 * part condition itself (Body.parts) — no new persisted fields.
 */
public final class Organs {

    private Organs() {}

    /** Organ condition below this is failing, not just hurt. */
    public static final double FAILING = 50;
    /** Organ condition at or below this is fatal without a miracle. */
    public static final double FATAL = 15;

    /**
     * Hourly organ upkeep: damage from what the body went through, and
     * failure when an organ gives out. Called once an hour from
     * Sim.hourly for every living adult.
     */
    public static void tick(Sim sim, Person p) {
        if (!p.alive || p.ageYears == 0) return;
        Body b = p.body;
        long now = sim.elapsedMinutes;

        // Damage sources: what the day did to the organs.
        if (b.hasCondition(Types.ConditionType.FOOD_POISONING)) {
            // v2.0 realism pass (Pedro 2026-12-09): a stomach bug does not destroy the liver (was -0.05/tick, never healed; liver failure was 36% of deaths).
            b.damagePart(BodyPart.STOMACH, 0.03);
            b.damagePart(BodyPart.INTESTINES, 0.03);
        }
        if (b.thirst < 20) b.damagePart(BodyPart.KIDNEYS, 0.05); // dehydration
        if (b.coreTempC > 40) b.damagePart(BodyPart.BRAIN, 0.1); // heatstroke
        if (Blood.lostFraction(p) > 0.5) { // heavy blood loss starves organs
            b.damagePart(BodyPart.KIDNEYS, 0.05);
            b.damagePart(BodyPart.BRAIN, 0.03);
        }
        if (p.smoker) b.damagePart(BodyPart.LUNG_LEFT, 0.01); // years of smoke

        // Heart: a weak heart drains energy, and at the edge it gives out.
        double heart = b.partCondition(BodyPart.HEART);
        if (heart < FAILING) {
            b.energy = Body.clamp(b.energy - 1, 0, 100);
            if (heart < 25 && sim.rng.chance(0.02)) {
                sim.log(now, EventLog.HEALTH, p.id,
                        p.firstName + " clutched their chest, breathless. Their heart is struggling.");
            }
        }
        if (heart <= FATAL) {
            sim.die(p, Types.DeathCause.INJURY, "died when their heart gave out");
            return;
        }

        // Liver: a failing liver poisons the person from inside.
        double liver = b.partCondition(BodyPart.LIVER);
        if (liver < FAILING && !b.hasCondition(Types.ConditionType.ILLNESS)) {
            b.addCondition(new BodyCondition(Types.ConditionType.ILLNESS, null, 20, now,
                    "sick from a failing liver"));
            sim.log(now, EventLog.HEALTH, p.id, Maturity.var(sim,
                    p.firstName + " looks yellow and weak. Their liver is failing.",
                    p.firstName + " is yellow around the eyes and getting weaker. Something inside is failing.",
                    p.firstName + " can barely keep food down any more. Their liver is failing."));
        }
        if (liver <= FATAL) {
            sim.die(p, Types.DeathCause.ILLNESS, "died when their liver failed");
            return;
        }

        // Kidneys: failing kidneys cannot hold water.
        double kidneys = b.partCondition(BodyPart.KIDNEYS);
        if (kidneys < FAILING) {
            b.thirst = Body.clamp(b.thirst - 0.5, 0, 100);
            if (kidneys < 30 && sim.rng.chance(0.02)) {
                sim.log(now, EventLog.HEALTH, p.id,
                        p.firstName + " is thirsty all the time now, no matter how much they drink. Their kidneys are failing.");
            }
        }
        if (kidneys <= FATAL) {
            sim.die(p, Types.DeathCause.ILLNESS, "died when their kidneys failed");
            return;
        }

        // Brain: a hurt brain leaves a person confused and unsteady.
        double brain = b.partCondition(BodyPart.BRAIN);
        if (brain < FAILING) {
            p.mind.stress = Mind.clamp(p.mind.stress + 1);
            p.mind.willToLive = Mind.clamp(p.mind.willToLive - 0.5);
            if (brain < 30 && sim.rng.chance(0.02)) {
                sim.log(now, EventLog.HEALTH, p.id, Maturity.var(sim,
                        p.firstName + " seems confused — forgets what they were doing halfway through.",
                        p.firstName + " stares at the fire, confused. They forget what they were doing.",
                        p.firstName + " cannot seem to think straight since the blow to the head."));
            }
        }
        if (brain <= FATAL) {
            sim.die(p, Types.DeathCause.INJURY, "died of a head injury");
            return;
        }

        // Bladder: failing, it is constant discomfort — not a crisis,
        // but it wears a person down.
        double bladder = b.partCondition(BodyPart.BLADDER);
        if (bladder < FAILING) {
            b.comfort = Body.clamp(b.comfort - 0.5, 0, 100);
            b.hygiene = Body.clamp(b.hygiene - 0.3, 0, 100);
        }

        // Lungs: damaged lungs cannot take in enough air.
        double lungs = Math.min(b.partCondition(BodyPart.LUNG_LEFT), b.partCondition(BodyPart.LUNG_RIGHT));
        if (lungs < FAILING) {
            b.energy = Body.clamp(b.energy - 0.5, 0, 100);
        }
    }

    /**
     * Fraction of a meal's nourishment the intestines can actually take
     * in: full when the gut is healthy, down to half when it is badly
     * damaged. Read by Agent.resolveEat.
     */
    public static double nutritionFactor(Person p) {
        double gut = p.body.partCondition(BodyPart.INTESTINES);
        if (gut >= FAILING) return 1.0;
        return 0.5 + gut / 100.0;
    }

    /**
     * Blood-oxygen penalty from damaged lungs, in SpO2 points. Read by
     * Agent.updateVitals.
     */
    public static double lungOxygenPenalty(Person p) {
        double lungs = Math.min(p.body.partCondition(BodyPart.LUNG_LEFT),
                p.body.partCondition(BodyPart.LUNG_RIGHT));
        if (lungs >= FAILING) return 0;
        return (FAILING - lungs) * 0.3;
    }

    /** Plain-language organ summary for the person page (worst organ). */
    public static String worstOrganText(Person p) {
        BodyPart worst = null;
        double worstCond = 100;
        for (BodyPart part : new BodyPart[]{BodyPart.HEART, BodyPart.LUNG_LEFT, BodyPart.LUNG_RIGHT,
                BodyPart.LIVER, BodyPart.STOMACH, BodyPart.INTESTINES, BodyPart.KIDNEYS,
                BodyPart.BLADDER, BodyPart.BRAIN}) {
            double v = p.body.partCondition(part);
            if (v < worstCond) { worstCond = v; worst = part; }
        }
        if (worst == null || worstCond >= 90) return "organs healthy";
        return worst.displayName + " " + (int) worstCond + "%";
    }
}
