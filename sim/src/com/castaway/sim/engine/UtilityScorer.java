package com.castaway.sim.engine;

/**
 * v1.8.12 W6 (research R1, BOUNDED): needs as a utility scorer, not a
 * schedule — for the productive pick only. Every candidate job gets
 * {@code utility = need deficit × personality × feasibility}, and the
 * pick's existing weight is multiplied by the resulting factor.
 *
 * <p>BOUNDED on purpose: the full {@code decide()} rewrite is
 * DEFERRED (it would destabilise the 35-gap decide() work). This
 * scorer touches one place — the productive-pick bias loop in
 * {@link Agent} — and nothing else. It draws no RNG and is a pure
 * function of sim state, so it cannot disturb the world's fate except
 * through the pick itself.
 *
 * <p>The factor is clamped to [0.5, 1.6]: a job is never zeroed out
 * (the camp still needs someone to do the unpopular jobs) and never
 * more than roughly one-and-a-half times as attractive. Beliefs (R2)
 * and the shared purpose (R9) bias it further, inside the same clamp.
 */
public final class UtilityScorer {

    private UtilityScorer() {}

    /** The multiplier for one candidate job, 0.5..1.6. */
    public static double factor(Sim sim, Person p, Types.Activity a) {
        if (sim == null || p == null || a == null) return 1.0;
        double f = 1.0;
        f *= needFactor(p, a);
        f *= personalityFactor(p, a);
        f *= feasibilityFactor(p, a);
        f *= Beliefs.activityBias(sim, p, a);
        f *= purposeFactor(sim, a);
        f *= routineFactor(sim, a);
        f = Math.max(0.5, Math.min(1.6, f));
        // v2.0 "their own person": what this person is drawn to, applied after the old clamp
        // so that a calling shows. Food work moves least: the camp's meals depend on it.
        double own = Self.calling(p, a);
        if (a == Types.Activity.FORAGE || a == Types.Activity.FISH) own = Math.max(0.8, Math.min(1.3, own));
        return f * own;
    }

    /** Need deficit: the job that answers the loudest need scores
     *  highest. A fed, watered person does not chase food; a thirsty
     *  one does. */
    static double needFactor(Person p, Types.Activity a) {
        Body b = p.body;
        Mind m = p.mind;
        switch (a) {
            case FORAGE: case FISH: case HUNT:
                return 0.8 + 0.6 * (100 - b.hunger) / 100.0;
            case COLLECT_WATER: case DRINK:
                return 0.8 + 0.6 * (100 - b.thirst) / 100.0;
            case MAKE_FIRE: case TEND_FIRE: case COLLECT_FIREWOOD:
                return 0.8 + 0.5 * (100 - b.warmth) / 100.0;
            case BUILD_SHELTER: case MAINTAIN:
                return 0.8 + 0.5 * (100 - b.shelter) / 100.0;
            case REST: case SLEEP:
                return 0.8 + 0.5 * (100 - b.sleep) / 100.0;
            case COMFORT: case SOCIALIZE:
                return 0.85 + 0.4 * (100 - b.social) / 100.0;
            case GATHER_HERBS: case TEND_WOUND:
                return 0.9 + 0.3 * (100 - b.overallHealth()) / 100.0;
            case COOK:
                return 0.85 + 0.4 * (100 - b.hunger) / 100.0;
            case TEACH:
                return 0.9 + 0.2 * m.extraversion / 100.0;
            default:
                return 1.0;
        }
    }

    /** Personality: conscientious people lean into work, open people
     *  into exploring, extraverts into company, the anxious away
     *  from risk. Small levers — a trait must be visible, not decisive.
     *  All factors here are SYMMETRIC around 1.0 except the dangerous
     *  ones (CLIMB/SWIM, penalty-only — see below): the first cut had
     *  the risk factor at 1.0 − 0.25·neuroticism (always ≤ 1, so HUNT
     *  — base weight 4, the smallest — was shaved on every axis at
     *  once and ProbeV1812Events (d) saw zero pig catches in 6 seeds;
     *  W6-neutralized: 8 catches). */
    static double personalityFactor(Person p, Types.Activity a) {
        Mind m = p.mind;
        double f = 1.0;
        switch (a) {
            case FORAGE: case FISH: case COLLECT_FIREWOOD: case BUILD_SHELTER:
            case MAKE_TOOL: case MAINTAIN: case DIG_LATRINE: case BUILD_COLLECTOR:
                f *= 0.9 + 0.2 * m.conscientiousness / 100.0;
                break;
            case EXPLORE:
                f *= 1.0 + 0.3 * (m.openness - 50) / 100.0;
                break;
            case SOCIALIZE: case COMFORT:
                f *= 1.0 + 0.3 * (m.extraversion - 50) / 100.0;
                break;
            case HUNT:
                f *= 1.0 + 0.2 * (50 - m.neuroticism) / 100.0;
                break;
            case CLIMB: case SWIM:
                // Penalty-only, like the first cut: a calm person is
                // NOT talked into the water or up the rocks by this
                // scorer. The symmetric form (2026-11-29) lifted SWIM
                // for everyone and Balance10 30d fell 9.75 -> 8.75 with
                // two early drownings on seed 2024 (W6-neutralized on
                // the same tree: 10.00). HUNT stays symmetric — the
                // events probe proved hunting needs it (0 catches with
                // the always-<=1 form, 8 with the symmetric form).
                f *= 1.0 - 0.25 * m.neuroticism / 100.0;
                break;
            default:
                break;
        }
        return f;
    }

    /** Feasibility: skill at the job helps, and a body that cannot do
     *  the job should not pick it. (The W3 mobility gate already bars
     *  the worst cases in startActivity; this is a nudge, not a bar.)
     *  The skill term is 0.9..1.1 — a novice is barely penalised for
     *  trying, since W7's R12 already prices early failure; the first
     *  cut's 0.85 floor stacked with the other shaves on HUNT. */
    static double feasibilityFactor(Person p, Types.Activity a) {
        Types.Skill skill = skillFor(a);
        double f = 1.0;
        if (skill != null) {
            f *= 0.9 + 0.2 * p.skill(skill) / 100.0;
        }
        if (p.body.pain > 60) {
            switch (a) {
                case HUNT: case CLIMB: case BUILD_SHELTER: case COLLECT_FIREWOOD:
                    f *= 0.7;
                    break;
                default:
                    break;
            }
        }
        return f;
    }

    /** The skill a job leans on, or null when none fits. */
    static Types.Skill skillFor(Types.Activity a) {
        switch (a) {
            case FISH: return Types.Skill.FISHING;
            case FORAGE: return Types.Skill.FORAGING;
            case MAKE_FIRE: case TEND_FIRE: return Types.Skill.FIRE_MAKING;
            case BUILD_SHELTER: return Types.Skill.SHELTER_BUILDING;
            case COOK: return Types.Skill.COOKING;
            case COLLECT_WATER: return Types.Skill.WATER_FINDING;
            case MAKE_TOOL: return Types.Skill.TOOL_MAKING;
            case HUNT: return Types.Skill.HUNTING;
            case GATHER_HERBS: case TEND_WOUND: return Types.Skill.HEALING;
            case MAKE_CLOTHES: return Types.Skill.KNOT_TYING;
            case TEACH: return Types.Skill.TEACHING;
            default: return null;
        }
    }

    /** Shared purpose (R9): the job the camp has chosen together
     *  scores higher. No purpose, no bias. */
    static double purposeFactor(Sim sim, Types.Activity a) {
        if (sim == null || sim.routine == null) return 1.0;
        String purpose = sim.routine.purposeKind;
        if (purpose == null || purpose.isEmpty()) return 1.0;
        // Hunger gate (v1.8.12 W6b fix): a camp with less than a day's
        // food stored does not follow a non-food purpose. Seed 20261127
        // chose RESCUE on day 10 with ~0 meals stored and starved 5/10
        // in weeks 3-4 while the x1.2 sea-watching bias bled labour off
        // foraging; the purpose never cleared (routine stayed 53-65
        // because hand-to-mouth eating still counts as "ate"). Need
        // decides instead until a day's food is stored again. FOOD
        // purpose is never gated — it IS the food bias. Covered by
        // ProbeV1812Research6 (f), which stocks the camp before
        // asserting the lift and asserts the gate on empty stores.
        if (!Routine.PURPOSE_FOOD.equals(purpose)
                && sim.island.totalMeals(sim.elapsedMinutes) < sim.aliveCount()) {
            return 1.0;
        }
        switch (purpose) {
            case Routine.PURPOSE_FIRE:
                if (a == Types.Activity.MAKE_FIRE || a == Types.Activity.TEND_FIRE
                        || a == Types.Activity.COLLECT_FIREWOOD) return 1.2;
                break;
            case Routine.PURPOSE_RAFT:
                if (a == Types.Activity.BUILD_RAFT) return 1.2;
                break;
            case Routine.PURPOSE_RESCUE:
                if (a == Types.Activity.WATCH_SEA || a == Types.Activity.TEND_SIGNAL_FIRE
                        || a == Types.Activity.MAKE_SOS) return 1.2;
                break;
            case Routine.PURPOSE_FOOD:
                if (a == Types.Activity.FORAGE || a == Types.Activity.FISH
                        || a == Types.Activity.HUNT) return 1.15;
                break;
            default:
                break;
        }
        return 1.0;
    }

    /** Routine (R9): a camp in a good rhythm coordinates better — work
     *  jobs score a little higher when the routine is strong. */
    static double routineFactor(Sim sim, Types.Activity a) {
        if (sim == null || sim.routine == null) return 1.0;
        if (sim.routine.routineStrength < 60) return 1.0;
        switch (a) {
            case FORAGE: case FISH: case HUNT: case COLLECT_FIREWOOD: case BUILD_SHELTER:
            case MAKE_TOOL: case MAINTAIN: case COOK: case GATHER_HERBS:
            case COLLECT_WATER: case BUILD_COLLECTOR: case DIG_LATRINE:
                return 1.0 + sim.routine.routineStrength / 400.0;
            default:
                return 1.0;
        }
    }
}
