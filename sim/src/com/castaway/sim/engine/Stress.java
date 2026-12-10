package com.castaway.sim.engine;

/**
 * v1.8.12 W6 (research R3): stress as an integral of history, not a
 * mood snapshot (Crusader Kings III / Dwarf Fortress). Each person
 * carries {@code Mind.stressLoad} (0..100), which rises per event —
 * scaled by neuroticism — and relaxes toward its baseline only
 * slowly, over days to weeks. A person can look fine while carrying
 * stress from a month ago; breaks cluster AFTER the crisis, not
 * during it.
 *
 * <p>Thresholds: above 55 the person grows irritable (snaps at
 * whoever is nearest); above 75 they withdraw (will to live slides);
 * above 90 they break down — weeping, rage, or going still and
 * silent — and the breakdown can permanently change them
 * (neuroticism up, agreeableness down): stress history becomes
 * identity. The breakdown itself releases some of the load, so a
 * breakdown is a (terrible) reset, not a spiral step.
 *
 * <p>Numbers are deliberately gentle: a single death (+20) does not
 * break anyone on its own; it takes a death on top of sustained
 * hunger, grief, pain or untreated injury to cross the lines. The
 * camp must not get harsher — if these numbers kill people in test
 * runs, damp them here, never tune a probe.
 *
 * <p>Called once a day per person from {@code Sim.dailyPerson}, and
 * from {@code Sim.die} for the death shock. The only draw is the
 * irritability snap (mind RNG); everything else is state.
 */
public final class Stress {

    private Stress() {}

    /** Baseline stress load: the background level the integral relaxes
     *  toward. Nobody is ever at zero out here. */
    public static final double BASELINE = 15;
    /** Irritability threshold: snaps, short temper, frayed patience. */
    public static final double IRRITABLE_AT = 55;
    /** Withdrawal threshold: will to live slides while this holds. */
    public static final double WITHDRAW_AT = 75;
    /** Breakdown threshold: a break, at most once a week per person. */
    public static final double BREAKDOWN_AT = 90;
    /** Minimum sim-minutes between breakdowns for one person. */
    public static final long BREAKDOWN_COOLDOWN_MINUTES = 7L * Sim.DAY_MINUTES;
    /** Daily decay toward the baseline (days–weeks to come down). */
    private static final double DAILY_DECAY = 1.5;

    /** Add stress from an event, scaled by neuroticism: an anxious
     *  person carries the same event harder. Amount is the raw load
     *  before scaling (0..100 in, clamped out). */
    public static void addStress(Person p, double amount) {
        if (p == null) return;
        double scaled = amount * (0.7 + p.mind.neuroticism / 100.0 * 0.6);
        p.mind.stressLoad = Mind.clamp(p.mind.stressLoad + scaled);
    }

    /** The death shock: every survivor carries the death. Called from
     *  {@code Sim.die} — state only, no log line (the burial and the
     *  mourning already speak for the death). */
    public static void noteDeath(Sim sim, Person dead) {
        if (sim == null || dead == null) return;
        for (Person q : sim.people) {
            if (!q.alive || q.id == dead.id) continue;
            // Closeness matters: a partner or a child carried harder.
            double amount = 20;
            if (q.partnerId == dead.id || q.babyId == dead.id || dead.motherId == q.id) {
                amount = 30;
            } else if (q.affinityTo(dead.id) < 0) {
                amount = 12;
            }
            addStress(q, amount);
        }
    }

    /** One day passes for one person: sustained misery adds load,
     *  the integral decays slowly, and the thresholds are checked. */
    public static void dailyTick(Sim sim, Person p) {
        if (sim == null || p == null || !p.alive || p.ageYears == 0) return;
        Mind m = p.mind;
        Body b = p.body;
        // Sustained misery accumulates: hunger, thirst, grief, pain,
        // and an untreated serious injury each add a little a day.
        // DAMPED 2026-11-29 (W6 bisect): the first cut added +2/+3 a
        // day against a 1.5/day decay, so one chronic fracture alone
        // ground stressLoad to breakdowns over its ~6-week healing
        // window — the breakdowns cost will, the will loss withdrew
        // the person, withdrawal starved the healing (×0.4 while
        // hungry/thirsty), and ProbeV1812Injury (d) went 1/5 in range
        // with 2 deaths (W6-neutralized: 3/5, 1 death). A single
        // chronic injury must NOT be able to drive a breakdown on its
        // own (net against decay is negative); only sustained total
        // misery — hunger + thirst + grief + injury together — may
        // climb toward the thresholds.
        double add = 0;
        if (b.hunger < 30) add += 1;
        if (b.thirst < 30) add += 1;
        if (m.grief > 50) add += 1;
        if (b.pain > 60) add += 0.5;
        if (m.isWithdrawing()) add += 1;
        for (BodyCondition c : b.conditions) {
            if ((c.type == Types.ConditionType.INFECTION || c.type == Types.ConditionType.FRACTURE)
                    && c.severity > 40) {
                add += 1;
                break;
            }
        }
        if (add > 0) addStress(p, add);
        // Slow decay toward the baseline. A strong routine steadies
        // people: shared meals, shared work, shared sleep help the
        // load come down faster (R9).
        double decay = DAILY_DECAY;
        if (sim.routine != null && sim.routine.routineStrength >= 60) decay += 1.0;
        if (m.stressLoad > BASELINE) {
            m.stressLoad = Math.max(BASELINE, m.stressLoad - decay);
        } else if (m.stressLoad < BASELINE) {
            m.stressLoad = Math.min(BASELINE, m.stressLoad + decay * 0.5);
        }
        // Thresholds, worst first.
        if (m.stressLoad >= BREAKDOWN_AT
                && sim.elapsedMinutes - m.lastBreakdownMinute >= BREAKDOWN_COOLDOWN_MINUTES) {
            breakdown(sim, p);
            return;
        }
        if (m.stressLoad >= WITHDRAW_AT) {
            m.willToLive = Mind.clamp(m.willToLive - 1);
        }
        if (m.stressLoad >= IRRITABLE_AT) {
            // Irritability: sometimes snaps at whoever is nearest.
            // Awake only, mind RNG only, and rare — a snap a day at
            // most, and only when there is someone to snap at.
            if (p.activity != Types.Activity.SLEEP && sim.mindRng.chance(0.10)) {
                Person near = nearestAwakeOther(sim, p);
                if (near != null) {
                    p.changeAffinity(near.id, -1);
                    near.changeAffinity(p.id, -1);
                    p.mind.remember("I snapped at " + near.firstName + " today. I didn't mean it, but I did it anyway.");
                    sim.logIfPresent(sim.elapsedMinutes, EventLog.SOCIAL, p.id,
                            Phrasing.pickLogOrNull(sim, sim.mindRng,
                                    p.firstName + " snapped at " + near.firstName + " over nothing, and then went quiet.",
                                    p.firstName + " bit " + near.firstName + "'s head off for asking a simple question.",
                                    p.firstName + " snapped at " + near.firstName + " — the strain is showing, and everyone can see it.",
                                    p.firstName + " lost " + Phrasing.poss(p) + " temper with " + near.firstName + " today, over nothing at all."));
                }
            }
        }
    }

    private static Person nearestAwakeOther(Sim sim, Person p) {
        Person best = null;
        double bestAff = -1000;
        for (Person q : sim.people) {
            if (!q.alive || q.ageYears == 0 || q.id == p.id) continue;
            if (q.activity == Types.Activity.SLEEP) continue;
            if (q.location != p.location) continue;
            double aff = p.affinityTo(q.id);
            if (best == null || aff > bestAff) {
                best = q;
                bestAff = aff;
            }
        }
        return best;
    }

    /** A breakdown: weeping, rage, or going still and silent. Costs
     *  will, releases load, and leaves a mark on who the person is. */
    private static void breakdown(Sim sim, Person p) {
        Mind m = p.mind;
        m.lastBreakdownMinute = sim.elapsedMinutes;
        m.breakdowns++;
        m.willToLive = Mind.clamp(m.willToLive - 5);
        m.stressLoad = Mind.clamp(m.stressLoad - 25);
        // Stress history becomes identity — a small permanent shift.
        m.neuroticism = Mind.clamp(m.neuroticism + 2);
        m.agreeableness = Mind.clamp(m.agreeableness - 1);
        m.remember("The day I broke down. I couldn't hold it together any more.");
        // Awake only: a sleeping person does not break down out loud.
        // The state change above still happened — the break is real
        // whether or not the camp saw it.
        if (p.activity == Types.Activity.SLEEP) return;
        sim.logIfPresent(sim.elapsedMinutes, EventLog.MIND, p.id,
                Phrasing.pickLogOrNull(sim, sim.mindRng,
                        p.firstName + " broke down today — weeping, shaking, unable to stop. The others did not know what to do.",
                        p.firstName + " broke down today, shouting at nobody and everybody, and then went still and silent.",
                        p.firstName + " broke down today. " + Phrasing.subjCap(p) + " sat down in the sand and could not get back up for a long time.",
                        p.firstName + " broke down today — not all at once, but piece by piece, until there was nothing left to hold together."));
    }
}
