package com.castaway.sim.engine;

/**
 * Conception (v1.5 H3): new pregnancies, so the colony can grow as well
 * as shrink.
 *
 * <p>How it works:
 * <ul>
 *   <li>Every adult woman has a 28-day cycle ({@code cycleStartMinute}
 *       on the person, persisted with a tolerant default; cycles are
 *       staggered deterministically so the women are not all in step).
 *       The fertile window is cycle days 10–16, with a small chance
 *       either side of it.</li>
 *   <li>{@link #maybeConceive(Sim, Person, Person)} is called from
 *       {@code Maturity.doIntimacy} — the one funnel every intimate
 *       moment passes through. Conception needs a man and a woman, both
 *       adults (18–45 for the woman, fertility falling after 38), the
 *       woman not already pregnant, not breastfeeding a baby under six
 *       months, and not seriously ill or starving. The per-act chance in
 *       the fertile window is about one in five — the honest rate.</li>
 *   <li>Pregnancy then progresses through the existing machinery: the
 *       due date is set ({@code dueMinute}), labour starts at the due
 *       minute, and {@code Sim.resolveBirth} delivers the baby. Stages
 *       are logged in plain language as the pregnancy becomes certain,
 *       reaches halfway, and nears its end — never explicit, never
 *       clinical.</li>
 *   <li>Hannah's scripted pregnancy is folded in: the first daily tick
 *       derives her conception minute from her due date and sets her
 *       stage from how far along she already is, so she is not
 *       re-announced as newly pregnant.</li>
 * </ul>
 *
 * <p>All randomness flows through {@code sim.rng}. New state lives on
 * the person ({@code cycleStartMinute}, {@code conceptionMinute},
 * {@code pregnancyStage}) with tolerant defaults, so v1.4.0 saves load
 * cleanly.
 */
public final class Fertility {

    private Fertility() {}

    /** Length of a cycle, in days. */
    public static final int CYCLE_DAYS = 28;
    /** Fertile window, in cycle days (0-based): days 10–16. */
    public static final int FERTILE_START = 10;
    public static final int FERTILE_END = 16;
    /** Conception to due date, in days. */
    public static final int GESTATION_DAYS = 266;
    /** Chance of conception from one intimate moment inside the
     *  fertile window. */
    public static final double FERTILE_CHANCE = 0.22;
    /** Chance just outside the window (days 7–9 and 17–19). */
    public static final double SHOULDER_CHANCE = 0.05;
    /** Chance on any other day. */
    public static final double BASE_CHANCE = 0.005;

    /** Daily fertility housekeeping, called once a day from
     *  {@link Sim#daily()}: roll cycles forward, fold scripted
     *  pregnancies in, log pregnancy progression, and reset the cycle
     *  after a birth. */
    public static void daily(Sim sim) {
        for (Person p : sim.people) {
            if (!p.alive || !p.female) continue;
            if (p.ageYears < 18 || p.ageYears > 45) continue;
            if (p.cycleStartMinute < 0) {
                // Stagger cycles deterministically by id, so the women
                // are not all fertile in the same week.
                p.cycleStartMinute = sim.elapsedMinutes
                        - (long) ((p.id * 37) % CYCLE_DAYS) * Sim.DAY_MINUTES;
            }
            // Roll the cycle forward, however long it has been.
            while (sim.elapsedMinutes - p.cycleStartMinute >= (long) CYCLE_DAYS * Sim.DAY_MINUTES) {
                p.cycleStartMinute += (long) CYCLE_DAYS * Sim.DAY_MINUTES;
            }
            if (!p.pregnant) maybeCoupleConceives(sim, p);
            if (p.pregnant) {
                if (p.conceptionMinute < 0) {
                    // A scripted pregnancy (Hannah): derive conception
                    // from the due date and set the stage from how far
                    // along she already is.
                    p.conceptionMinute = p.dueMinute - (long) GESTATION_DAYS * Sim.DAY_MINUTES;
                    long days = (sim.elapsedMinutes - p.conceptionMinute) / Sim.DAY_MINUTES;
                    p.pregnancyStage = days >= 230 ? 3 : days >= 140 ? 2 : days >= 42 ? 1 : 0;
                }
                progressPregnancy(sim, p);
            } else if (p.conceptionMinute >= 0) {
                // Was pregnant, now is not: the birth (or the loss) has
                // happened. The cycle restarts from today.
                p.conceptionMinute = -1;
                p.pregnancyStage = 0;
                p.cycleStartMinute = sim.elapsedMinutes;
            }
        }
    }

    /**
     * v2.0 realism pass (Pedro 2026-12-09). A settled couple living
     * together conceives at the natural human rate — roughly one chance
     * in five per cycle — without the log narrating every night. Before
     * this, pregnancy needed a logged "intimate moment" (about ten a
     * year per pair), and colonies averaged twelve births in thirty
     * years; one never had a birth at all. Nursing spaces births the way
     * it does in real forager groups: no conception while a child under
     * eighteen months is at the breast. Reproducible hash roll, no RNG.
     */
    private static void maybeCoupleConceives(Sim sim, Person woman) {
        if (woman.partnerId < 0) return;
        Person man = sim.getPerson(woman.partnerId);
        if (man == null || !man.alive || man.departed || man.female || man.ageYears < 18) return;
        if (man.partnerId != woman.id) return;
        if (woman.exiled || man.exiled || Escape.isAway(sim, woman.id) || Escape.isAway(sim, man.id)) return;
        if (woman.body.overallHealth() < 40 || woman.body.hunger < 20) return;
        for (Person c : sim.people) {
            if (c.alive && c.motherId == woman.id && Development.ageInDays(c) < 540) return;
        }
        double perCycle = 0.20;
        if (woman.ageYears > 42) perCycle *= 0.2;
        else if (woman.ageYears > 38) perCycle *= 0.45;
        else if (woman.ageYears > 34) perCycle *= 0.75;
        if (woman.body.hunger < 35) perCycle *= 0.5;
        if (woman.body.overallHealth() < 60) perCycle *= 0.7;
        if (Math.min(woman.affinityTo(man.id), man.affinityTo(woman.id)) < 10) perCycle *= 0.3;
        if (IllnessToll.roll(sim, woman, sim.dayNumber(), 53) >= perCycle / CYCLE_DAYS) return;
        woman.pregnant = true;
        woman.conceptionFatherId = man.id;
        woman.conceptionMinute = sim.elapsedMinutes;
        woman.pregnancyStage = 0;
        woman.dueMinute = sim.elapsedMinutes + (long) GESTATION_DAYS * Sim.DAY_MINUTES;
        sim.log(sim.elapsedMinutes, EventLog.HEALTH, woman.id,
                woman.firstName + " thinks she might be pregnant.");
    }

    /** Log a pregnancy as it becomes certain, reaches halfway, and
     *  nears its end. One line per stage, in plain language. */
    private static void progressPregnancy(Sim sim, Person p) {
        long days = (sim.elapsedMinutes - p.conceptionMinute) / Sim.DAY_MINUTES;
        long now = sim.elapsedMinutes;
        if (p.pregnancyStage == 0 && days >= 42) {
            p.pregnancyStage = 1;
            sim.log(now, EventLog.HEALTH, p.id,
                    p.firstName + " is pregnant. She missed her cycle, and then she knew. "
                    + "The others are quietly thrilled.");
        } else if (p.pregnancyStage == 1 && days >= 140) {
            p.pregnancyStage = 2;
            // v1.8.12 W3 (deep gap 13): the stage line says what she
            // actually does now — graded third-trimester limits from
            // here on (no hunting or heavy lifting, slower movement,
            // more rest; see Agent's third-trimester gate and bar).
            sim.log(now, EventLog.HEALTH, p.id,
                    p.firstName + " is halfway through her pregnancy now. She is showing, and moving more slowly — "
                    + "no more hunting or hauling, only light work near camp, and she rests more often.");
        } else if (p.pregnancyStage == 2 && days >= 230) {
            p.pregnancyStage = 3;
            sim.log(now, EventLog.HEALTH, p.id,
                    p.firstName + " is nearly due. She is heavy and tired, and the others keep her close to camp — "
                    + "she does little now but rest, eat, and wait.");
        }
    }

    /**
     * The conception roll, called from {@code Maturity.doIntimacy} after
     * an intimate moment. One of the two must be a fertile woman, the
     * other a man; both adults. Conception is a chance, not a promise —
     * the fertile window, age, health and hunger all move it.
     */
    public static void maybeConceive(Sim sim, Person a, Person b) {
        Person woman = a.female ? a : (b.female ? b : null);
        Person man = a.female ? b : a;
        if (woman == null || man == null || man.female) return;
        if (!woman.alive || !man.alive) return;
        if (woman.ageYears < 18 || woman.ageYears > 45) return;
        if (man.ageYears < 18) return;
        if (woman.pregnant) return;
        if (woman.body.overallHealth() < 40) return;
        // Breastfeeding a baby under six months: not fertile.
        if (woman.babyId >= 0) {
            Person baby = sim.getPerson(woman.babyId);
            if (baby != null && baby.alive && Development.ageInDays(baby) < 180) return;
        }
        if (woman.cycleStartMinute < 0) {
            woman.cycleStartMinute = sim.elapsedMinutes
                    - (long) ((woman.id * 37) % CYCLE_DAYS) * Sim.DAY_MINUTES;
        }
        int cycleDay = (int) ((sim.elapsedMinutes - woman.cycleStartMinute) / Sim.DAY_MINUTES) % CYCLE_DAYS;
        if (cycleDay < 0) cycleDay += CYCLE_DAYS;
        double chance;
        if (cycleDay >= FERTILE_START && cycleDay <= FERTILE_END) chance = FERTILE_CHANCE;
        else if (cycleDay >= 7 && cycleDay <= 19) chance = SHOULDER_CHANCE;
        else chance = BASE_CHANCE;
        if (woman.ageYears > 42) chance *= 0.35;
        else if (woman.ageYears > 38) chance *= 0.6;
        if (woman.body.hunger < 30) chance *= 0.5;
        if (woman.body.overallHealth() < 60) chance *= 0.7;
        if (!sim.rng.chance(chance)) return;
        woman.pregnant = true;
        // v1.6 generations: remember who the father is, so the baby's
        // fatherId (and its inbreeding coefficient) is real, not guessed.
        woman.conceptionFatherId = man.id;
        woman.conceptionMinute = sim.elapsedMinutes;
        woman.pregnancyStage = 0;
        woman.dueMinute = sim.elapsedMinutes
                + (long) (GESTATION_DAYS + sim.rng.nextInt(-7, 7)) * Sim.DAY_MINUTES;
        sim.log(sim.elapsedMinutes, EventLog.HEALTH, woman.id,
                woman.firstName + " thinks she might be pregnant.");
    }
}
