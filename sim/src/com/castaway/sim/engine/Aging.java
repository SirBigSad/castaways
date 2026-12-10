package com.castaway.sim.engine;

/**
 * Aging (v1.5 H1): people get older, their bodies wear with age, and the
 * old can die of old age.
 *
 * <p>Rules, kept deliberately slow and visible:
 * <ul>
 *   <li>Every person has a birthday (day of the year). Castaways get one
 *       derived deterministically from their id, so it never moves across
 *       loads; island-born babies are born on a known day, so theirs is
 *       the day they were born.</li>
 *   <li>On a castaway's birthday their age rises by one and the log says
 *       so. Island-born children age day by day (ageDays rolls into
 *       ageYears on their birthday — see {@link Development}).</li>
 *   <li>Per-part aging: from about 45 on, knees and legs, eyes, spine,
 *       heart and lungs wear with age. The wear is an <b>age cap</b>,
 *       not a wound: each day the cap for a part is recomputed from the
 *       person's age and the part is brought down to it if it sits
 *       above it. That is deliberate, and it is how aging coexists with
 *       the part-healing system (H13): a knee can heal from a cut, but
 *       it can never heal back past what a 63-year-old's knee is.
 *       Teeth are the exception — enamel never regrows, so teeth wear a
 *       little every day and never come back. Bad knees and poor
 *       eyesight wear faster.</li>
 *   <li>Old-age death: from 70 on, each birthday carries a rising chance
 *       of dying peacefully in their sleep — about 2% a year at 70,
 *       rising to roughly a third a year past 95. It is a real death
 *       (OLD_AGE), logged plainly like any other.</li>
 * </ul>
 *
 * <p>All randomness flows through {@code sim.rng}. No state beyond the
 * per-person {@code birthDayOfYear} on {@link Person} (persisted with
 * tolerant defaults — v1.4.0 saves load with it unassigned and get one
 * on the first daily tick).
 */
public final class Aging {

    private Aging() {}

    /** Daily aging for the whole camp, called once a day from
     *  {@link Sim#daily()}. Also owns the island-born age rollover
     *  (ageDays into ageYears), which used to live as a bare loop in
     *  Sim.daily(). */
    public static void daily(Sim sim) {
        for (Person p : sim.people) {
            if (!p.alive) continue;
            ensureBirthday(sim, p);
            if (p.motherId != -1) {
                // Island-born: age in days; a birthday rolls a year over.
                p.ageDays++;
                if (p.ageDays >= 365) {
                    p.ageDays -= 365;
                    p.ageYears++;
                }
                if (p.ageYears >= 1) enforceAgeCaps(sim, p);
            } else if (p.ageYears > 0) {
                // Castaway: a year passes on their birthday.
                if (Calendar.dayOfYear(sim) == p.birthDayOfYear) {
                    p.ageYears++;
                    birthday(sim, p);
                }
                enforceAgeCaps(sim, p);
            }
        }
    }

    /** Assign a birthday if this person does not have one yet. Castaways
     *  get a fixed day from their id (stable across loads); island-born
     *  babies get the day they were born, recovered from their age in
     *  days. Public so the calendar can say whose birthday it is today
     *  without waiting for the next daily tick. */
    public static void ensureBirthday(Sim sim, Person p) {
        if (p.birthDayOfYear >= 0) return;
        if (p.motherId != -1) {
            int d = (Calendar.dayOfYear(sim) - p.ageDays) % 365;
            if (d < 0) d += 365;
            p.birthDayOfYear = d;
        } else {
            p.birthDayOfYear = (p.id * 97 + 13) % 365;
        }
    }

    /** A castaway's birthday: the age rises, the log marks it, the body
     *  takes its yearly step, and the old-age roll is made. */
    private static void birthday(Sim sim, Person p) {
        long now = sim.elapsedMinutes;
        sim.log(now, EventLog.MILESTONE, p.id,
                "Today is " + p.firstName + "'s birthday. "
                + (p.female ? "She" : "He") + " is " + p.ageYears + ".");
        // Milestone lines: the body saying what the years have done.
        if (p.ageYears == 65) {
            sim.log(now, EventLog.MILESTONE, p.id, Maturity.var(sim,
                    p.firstName + "'s knees ache more than they used to when they climb the hill.",
                    p.firstName + " moves a little slower these days, and gets up from the ground in stages."));
        } else if (p.ageYears == 70) {
            sim.log(now, EventLog.MILESTONE, p.id, Maturity.var(sim,
                    p.firstName + "'s eyesight is not what it was. Small things blur unless they are held close.",
                    p.firstName + " is seventy now. The others made a fuss, and they pretended not to like it."));
        } else if (p.ageYears == 75) {
            sim.log(now, EventLog.MILESTONE, p.id, Maturity.var(sim,
                    p.firstName + " is seventy-five. Their hands are stiff in the mornings now.",
                    p.firstName + "'s back hurts most days. They do not complain about it, mostly."));
        } else if (p.ageYears == 80) {
            sim.log(now, EventLog.MILESTONE, p.id, Maturity.var(sim,
                    p.firstName + " is eighty. They have outlived every expectation, including their own.",
                    p.firstName + " tires easily now. A morning's work is a whole day's work."));
        } else if (p.ageYears >= 90 && p.ageYears % 5 == 0) {
            sim.log(now, EventLog.MILESTONE, p.id,
                    p.firstName + " is " + p.ageYears + ". Nobody on the island can quite believe it, least of all them.");
        }
        // The birthday step for teeth only: enamel never regrows, so a
        // birthday costs two teeth a little more. Knees, eyes, spine,
        // heart and lungs are governed by the age cap (see
        // enforceAgeCaps), which already moves every year.
        double scale = 1.0 + Math.max(0, p.ageYears - 60) * 0.06;
        for (int i = 0; i < 2; i++) {
            BodyPart tooth = BodyPart.ALL.get(BodyPart.TOOTH_U_R_WISDOM.ordinal() + sim.rng.nextInt(32));
            p.body.damagePart(tooth, 1.5 * scale);
        }
        // Old age itself can end a life, peacefully, in their sleep.
        double risk = annualOldAgeRisk(p.ageYears);
        if (risk > 0 && p.body.overallHealth() < 40) risk *= 1.5;
        if (risk > 0 && sim.rng.chance(risk)) {
            sim.die(p, Types.DeathCause.OLD_AGE,
                    "died in their sleep, of old age, at " + p.ageYears);
        }
    }

    /** Yearly chance of dying of old age on a birthday. Zero before 70,
     *  then rising: ~2% at 70, ~6% at 80, ~15% at 90, capped near 50%. */
    static double annualOldAgeRisk(int age) {
        if (age < 70) return 0;
        if (age < 80) return 0.02 + (age - 70) * 0.004;
        if (age < 90) return 0.06 + (age - 80) * 0.008;
        return Math.min(0.5, 0.15 + (age - 90) * 0.02);
    }

    /** The age cap: the best a part can be at this age. A part above
     *  its cap is brought down to it, once a day — healing (H13) can
     *  restore a part up to the cap, never past it. An injured part
     *  below its cap is untouched here; it heals normally. */
    private static void enforceAgeCaps(Sim sim, Person p) {
        if (p.ageYears < 45) return;
        int age = p.ageYears;
        double knees = Math.min(60, (age - 45) * 1.0) * (p.badKnees ? 1.5 : 1.0);
        capPart(p, BodyPart.SHIN_LEFT, 100 - knees);
        capPart(p, BodyPart.SHIN_RIGHT, 100 - knees);
        capPart(p, BodyPart.THIGH_LEFT, 100 - knees * 0.7);
        capPart(p, BodyPart.THIGH_RIGHT, 100 - knees * 0.7);
        double eyes = Math.min(50, (age - 40) * 0.8) * (p.needsGlasses ? 1.3 : 1.0);
        capPart(p, BodyPart.EYE_LEFT, 100 - eyes);
        capPart(p, BodyPart.EYE_RIGHT, 100 - eyes);
        if (age > 50) {
            capPart(p, BodyPart.SPINE, 100 - Math.min(40, (age - 50) * 0.8));
            capPart(p, BodyPart.HEART, 100 - Math.min(35, (age - 50) * 0.6));
            capPart(p, BodyPart.LUNG_LEFT, 100 - Math.min(35, (age - 50) * 0.6));
            capPart(p, BodyPart.LUNG_RIGHT, 100 - Math.min(35, (age - 50) * 0.6));
        }
        // Teeth never heal, so a little daily wear accumulates for good.
        if (sim.rng.chance(0.2)) {
            BodyPart tooth = BodyPart.ALL.get(BodyPart.TOOTH_U_R_WISDOM.ordinal() + sim.rng.nextInt(32));
            p.body.damagePart(tooth, (age - 40) * 0.00035);
        }
    }

    private static void capPart(Person p, BodyPart part, double cap) {
        double cur = p.body.partCondition(part);
        if (cur > cap) p.body.damagePart(part, cur - cap);
    }
}
