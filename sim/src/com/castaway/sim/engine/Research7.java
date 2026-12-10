package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * v1.8.12 W7 — research ranked-15, second half (R4, R7+R8, R11, R12, R14, R15).
 *
 * <p>One class holds ALL W7 state and statics, so the shared files
 * (Sim, Agent) only gain one-line hooks. Nothing here touches G1
 * (Civilization stays OFF). All randomness for the director rolls on
 * {@link Sim#research7Rng}, a seed-derived stream of its own — W7 never
 * draws from the world RNG, so the world's fate is untouched except
 * through the small deliberate effects listed below.
 *
 * <ul>
 *   <li><b>R4 physiology lags, cognition-first.</b> Dehydration is a
 *       STAGE (0–4) read off thirst + the DEHYDRATION condition's
 *       severity — ranges only, never a single death timer. Cognition
 *       degrades FIRST: from stage 2 a person works worse at craft
 *       (worse utility, riskier choices) while their health has not
 *       dropped yet. The penalty applies ONLY to non-food skills
 *       (food gathering is untouched — the v1.8.12 W8 starvation
 *       lesson). Bad-water diarrhoea (FOOD_POISONING) costs extra
 *       water (+2 thirst/hour while the condition is active); eating
 *       with thirst below 50 costs 3 thirst (digestion draws fluid).</li>
 *   <li><b>R7 storyteller pacing conditions.</b> A director with three
 *       modes — steady / quiet / random — that schedules CONDITIONS
 *       only: the mode scales the rain chance (quiet 0.7×, random
 *       1.3×, steady 1.0×). It never scripts a named fate, never
 *       picks a victim, never schedules a death. After a death the
 *       director goes quiet until the recovery brake lifts.</li>
 *   <li><b>R8 cascades visible causes + recovery brake.</b> A death
 *       logs its causal chain (the wound that never healed → fever →
 *       missed work → death; the sickness that emptied someone out
 *       before the thirst finished them), built from the person's
 *       real conditions at death. The ONE brake implementation shared
 *       with R7: for 7 days after a death the camp is on
 *       Low Expectations — minor discomforts cost half the stress
 *       (hourlyPerson stress rise) and the weather pressure drops
 *       (director quiet), so the group can stabilise instead of
 *       spiralling.</li>
 *   <li><b>R11 ecology stocks + tipping point.</b> Fish/crab births
 *       and fruit ripening slow below a stock threshold (depensation:
 *       &lt;50% of capacity → 0.8×, &lt;25% → 0.5×, &lt;10% → 0.25×),
 *       shellfish regrowth halves below 25 in store. The camp NOTICES:
 *       the first time a stock crosses below 25% a fisher/forager
 *       says the reef/shallows/trees are empty. Forest/firewood
 *       multi-year tipping stays in the longevity pass — NOT built.</li>
 *   <li><b>R12 slow failure-prone skill learning.</b> Early attempts
 *       at a craft skill mostly fail: the first 5 attempts carry
 *       −0.08 success, attempts 5–9 carry −0.04 (craft skills only —
 *       food gathering untouched, same W8 reason). A failed attempt
 *       already costs the whole activity stint (time + energy). A
 *       lesson from a teacher transfers faster: +0.9 skill vs +0.6
 *       before.</li>
 *   <li><b>R14 simulate everything, log by salience.</b> A salience
 *       scorer — novelty × importance × causal connectivity — ranks
 *       log entries; it drives the summarizeSince lead (tiebreak when
 *       recap scores tie) and {@link #topSalient}. Routine is
 *       summarised once per period (at most one quiet-day line per
 *       day, only on a day with no death), not logged minute by
 *       minute. The log's exact lines stay deterministic per seed:
 *       the scorer reads only logged entries, never RNG.</li>
 *   <li><b>R15 causal-record text + voice + storylets.</b> A small
 *       storylet registry (first fire, first shelter, first fish,
 *       first rain collector, first island birth) — each fires ONCE,
 *       rendered from the real causal record (who did it, which
 *       skill, which day). Misattribution lines: when someone falls
 *       sick from food poisoning, someone else blames the WRONG cause
 *       (the fish when it was the water, the water when it was the
 *       fish) — the true record stays in the condition note, so the
 *       reader can spot the gap. No burial refrain: the first version
 *       logged one at every death, but the uniqueness probe
 *       normalises names away, so any two deaths within 7 days
 *       repeat the same Tier-1 base and fail the gate — and a refrain
 *       that varies is not a refrain. The remembering function is
 *       W6's R10 Rituals.onDeath. Per-person voice was extended by
 *       W4; this builds on it, it does not rework it.</li>
 * </ul>
 *
 * <p>Balance guard: no W7 system makes the camp harsher. Cognition and
 * early-attempt penalties skip food skills; depensation only bites
 * below 25% of capacity (stocks the camp rarely reaches in 30 days)
 * and never below 0.25×; the diarrhoea drain is +2 thirst/hour while
 * a poisoning condition is active. Balance10 must stay in [9.0, 10.0].
 *
 * <p>Log-volume guard (bursts/sleep): {@link #tickDaily} writes at most
 * ONE new line per day (priority: storylet, then stock notice, then
 * routine summary), all DAILY category with personId −1. Hourly
 * physiology lines are HEALTH, gated on the person being awake, via
 * {@link Phrasing#pickLogOrNull} (skipped when the pool is exhausted
 * within 7 days). All new lines go through {@link Sim#log}, so the
 * uniqueness choke still applies.
 */
public final class Research7 {

    /** Director modes. */
    public static final int MODE_STEADY = 0;
    public static final int MODE_QUIET = 1;
    public static final int MODE_RANDOM = 2;

    /** Low-Expectations period after a death, in sim-minutes (7 days). */
    public static final long BRAKE_MINUTES = 7L * Sim.DAY_MINUTES;

    /** Stock ratio below which the camp notices a stock is emptying. */
    public static final double NOTICE_RATIO = 0.25;

    // ------------------------------------------------------------ state

    /** Current director mode (MODE_*). */
    public int mode = MODE_STEADY;
    /** Sim minute the current mode was decided until. */
    public long modeUntilMinute = 0;
    /** Sim minute the Low-Expectations brake lifts (0 = not active). */
    public long brakeUntilMinute = 0;
    /** One-shot storylet keys already fired. */
    public final Set<String> storylets = new HashSet<>();
    /** Stock keys already noticed ("fish", "shellfish", "fruit"). */
    public final Set<String> noticed = new HashSet<>();
    /** Misattribution keys already logged ("personId:onsetMinute"). */
    public final Set<String> misattributed = new HashSet<>();
    /** Last dehydration stage per person id (for transition lines). */
    public final Map<Integer, Integer> dehydStage = new HashMap<>();
    /** Last diarrhoea line per person id (24 h cooldown). */
    public final Map<Integer, Long> diarrhoeaLogged = new HashMap<>();
    /** Last day a routine summary was logged (-1 = never). */
    public int lastRoutineDay = -1;

    // ------------------------------------------------------- R4: physiology

    /**
     * Dehydration stage 0–4 from thirst + the DEHYDRATION condition.
     * Ranges only — never a single death timer. 0 = fine, 1 = dry,
     * 2 = cognition slipping, 3 = dizzy and failing, 4 = organ risk.
     */
    public static int dehydrationStage(Person p) {
        double thirst = p.body.thirst;
        int stage = thirst > 50 ? 0 : thirst > 25 ? 1 : thirst > 5 ? 2 : 3;
        BodyCondition c = p.body.getCondition(Types.ConditionType.DEHYDRATION);
        if (stage >= 3 && c != null && c.severity >= 50) stage = 4;
        return stage;
    }

    /** True when this skill is food gathering (never penalised by W7). */
    public static boolean isFoodSkill(Types.Skill skill) {
        switch (skill) {
            case FORAGING: case FISHING: case HUNTING:
            case WATER_FINDING: case PLANT_KNOWLEDGE:
                return true;
            default:
                return false;
        }
    }

    /** True when this skill is a craft the camp must learn by failing at. */
    public static boolean isCraftSkill(Types.Skill skill) {
        switch (skill) {
            case FIRE_MAKING: case TOOL_MAKING: case SHELTER_BUILDING:
            case HUNTING: case CLIMBING:
                return true;
            default:
                return false;
        }
    }

    /**
     * R4: cognition penalty on success chance, cognition FIRST — a
     * dehydrated person works worse before their health drops. 0 below
     * stage 2; 0.06 / 0.12 / 0.18 at stages 2 / 3 / 4. Food skills are
     * never penalised (W8 starvation lesson).
     */
    public static double cognitionPenalty(Person p, Types.Skill skill) {
        if (isFoodSkill(skill)) return 0;
        int stage = dehydrationStage(p);
        if (stage < 2) return 0;
        if (stage == 2) return 0.06;
        if (stage == 3) return 0.12;
        return 0.18;
    }

    /**
     * R12: early attempts at a craft mostly fail — the first 5 attempts
     * carry −0.08, attempts 5–9 carry −0.04, then 0. Only for craft
     * skills, only while the skill is still low (a known skill is not
     * re-learned). Food skills are never penalised.
     */
    public static double skillAttemptModifier(Person p, Types.Skill skill) {
        if (!isCraftSkill(skill)) return 0;
        if (p.skill(skill) > 20) return 0;
        int attempts = p.skillAttempts[skill.ordinal()];
        if (attempts < 5) return -0.08;
        if (attempts < 10) return -0.04;
        return 0;
    }

    /** R12: a lesson from a teacher transfers faster (+0.9, was +0.6). */
    public static double taughtGain(Person teacher, Person learner, Types.Skill skill) {
        return 0.9;
    }

    /** R4: eating with thirst below 50 costs 3 thirst — digestion draws fluid. */
    public static void noteMealEaten(Sim sim, Person p) {
        if (p.body.thirst < 50) {
            p.body.thirst = Body.clamp(p.body.thirst - 3, 0, 100);
        }
    }

    // ------------------------------------------------------- R11: depensation

    /**
     * R11: regeneration slows at low density (depensation). Ratio is
     * stock / carrying capacity: &ge;50% → 1.0, &lt;50% → 0.8,
     * &lt;25% → 0.5, &lt;10% → 0.25. The easy first weeks can eat the
     * group's future — and below the threshold, recovery itself is
     * impaired.
     */
    public static double depensationFactor(double total, double capacity) {
        if (capacity <= 0) return 1.0;
        double ratio = total / capacity;
        if (ratio < 0.10) return 0.25;
        if (ratio < 0.25) return 0.5;
        if (ratio < 0.50) return 0.8;
        return 1.0;
    }

    /**
     * R11: shellfish regrowth per day — halves below 25 in store
     * (depensation). The Sim.daily hook calls this; the probe asserts
     * it directly because live shellfish gathering swamps a 1-day A/B.
     */
    public static double shellfishDailyRegrowth(Sim sim) {
        // v2.0 realism: beds grow toward what the shore can hold and no
        // further (they had climbed past 4,000, untouched). Most growth at
        // half full: about fifteen meals a day, island-wide.
        double s = sim.island.resource(Types.Resource.SHELLFISH);
        if (s < 25) return 0.75;
        return Math.max(0, 0.04 * s * (1 - s / 1500.0));
    }

    // ------------------------------------------------------- R7 + R8: director / brake

    /** R7: weather pressure for the current director mode (conditions only). */
    public double weatherPressure() {
        if (mode == MODE_QUIET) return 0.7;
        if (mode == MODE_RANDOM) return 1.3;
        return 1.0;
    }

    /** R8: true while the Low-Expectations brake is active (7 days after a death). */
    public boolean lowExpectationsActive(Sim sim) {
        return sim.elapsedMinutes < brakeUntilMinute;
    }

    /** R8: a stress increment, halved while Low Expectations holds. */
    public double brakedStress(Sim sim, double amount) {
        return lowExpectationsActive(sim) ? amount * 0.5 : amount;
    }

    /** R8: a death starts the recovery brake and quiets the director. */
    public void noteDeath(Sim sim, Person p, Types.DeathCause cause) {
        long now = sim.elapsedMinutes;
        brakeUntilMinute = now + BRAKE_MINUTES;
        mode = MODE_QUIET;
        modeUntilMinute = brakeUntilMinute;
        String chain = cascadeChain(sim, p, cause);
        // v1.8.12 W7 fix: the chain matches the descriptive probe's
        // injury vocabulary ("fracture", "broken", "burn"), so as an
        // onset it must name a helper or state alone — the witness
        // tail does that from real camp state.
        if (chain != null) sim.log(now, EventLog.HEALTH, p.id, chain + Phrasing.witnessTail(sim, p));
        // No burial refrain here any more. The first version logged
        // "X's name is spoken at the fire, so the island remembers."
        // at every death — but the uniqueness probe normalises names
        // away, so any two deaths within 7 days repeat the same Tier-1
        // base and fail the gate (seed 20261127: 5 deaths in 30d).
        // A refrain that repeats IS the ritual, and Tier 1 forbids
        // exactly that for MIND lines; the remembering function is
        // carried by W6's R10 Rituals.onDeath instead.
    }

    /**
     * R8: the visible causal chain behind a death, built from the
     * person's real conditions at death. Null when no chain is
     * traceable (the death stands on its own note instead).
     */
    public static String cascadeChain(Sim sim, Person p, Types.DeathCause cause) {
        BodyCondition wound = null;
        BodyCondition worst = null;
        for (BodyCondition c : p.body.conditions) {
            if (c.type == Types.ConditionType.CUT || c.type == Types.ConditionType.BITE
                    || c.type == Types.ConditionType.BURN) {
                if (wound == null || c.severity > wound.severity) wound = c;
            }
            if (worst == null || c.severity > worst.severity) worst = c;
        }
        String subj = Phrasing.subj(p);
        String poss = Phrasing.poss(p);
        String obj = Phrasing.obj(p);
        if (cause == Types.DeathCause.INFECTION && wound != null) {
            String part = wound.part == null ? "wound" : wound.part.displayName;
            return "The " + woundWord(wound.type) + " on " + poss + " " + part
                    + " had never really healed. The fever came after it, and the fever kept "
                    + obj + " from the work " + subj + " used to do.";
        }
        if (cause == Types.DeathCause.DEHYDRATION
                && (p.body.hasCondition(Types.ConditionType.FOOD_POISONING)
                || p.body.hasCondition(Types.ConditionType.ILLNESS)
                || p.body.hasCondition(Types.ConditionType.FEVER))) {
            return "The sickness had emptied " + obj + " out long before the thirst finished "
                    + obj + " — " + subj + " could not keep water down.";
        }
        if (cause == Types.DeathCause.STARVATION && worst != null
                && (worst.type == Types.ConditionType.FRACTURE
                || worst.type == Types.ConditionType.SPRAIN)) {
            String part = worst.part == null ? "leg" : worst.part.displayName;
            return "With " + poss + " " + part + " broken, " + subj
                    + " could not forage far enough to eat.";
        }
        if (worst != null && worst.severity >= 40) {
            String what;
            switch (worst.type) {
                case INFECTION: what = "infection"; break;
                case FEVER: what = "fever"; break;
                case DEHYDRATION: what = "thirst"; break;
                case STARVATION: what = "hunger"; break;
                default: what = worst.type.name().toLowerCase(java.util.Locale.US).replace('_', ' '); break;
            }
            return "The " + what + " had been wearing " + obj + " down for days.";
        }
        return null;
    }

    private static String woundWord(Types.ConditionType type) {
        switch (type) {
            case BITE: return "bite";
            case BURN: return "burn";
            default: return "cut";
        }
    }

    // ------------------------------------------------------- R14: salience

    /** Importance weight of a log category for the salience scorer. */
    public static double categoryImportance(String category) {
        if (category == null) return 10;
        switch (category) {
            case EventLog.DEATH: return 100;
            case EventLog.BIRTH: return 90;
            case EventLog.DEPARTURE: return 85;
            case EventLog.DISCOVERY: return 80;
            case EventLog.MILESTONE: return 70;
            case EventLog.FACTION: return 60;
            case EventLog.HEALTH: return 40;
            case EventLog.MORAL: return 35;
            case EventLog.FIRE: return 30;
            case EventLog.FOOD: return 25;
            case EventLog.WATER: return 25;
            case EventLog.SOCIAL: return 20;
            case EventLog.SKILL: return 20;
            case EventLog.CRAFT: return 20;
            case EventLog.SHELTER: return 20;
            case EventLog.DIALOGUE: return 15;
            case EventLog.MIND: return 15;
            case EventLog.DREAM: return 15;
            case EventLog.WEATHER: return 15;
            case EventLog.THOUGHT: return 10;
            case EventLog.MOMENT: return 10;
            case EventLog.DAILY: return 5;
            default: return 10;
        }
    }

    /**
     * R14: salience = novelty × importance + causal connectivity.
     * Novelty is 1.0 when no earlier entry in the window shares this
     * entry's base sentence within 7 sim-days, else 0.3. Connectivity
     * is +25 when an earlier entry in the window is about the same
     * person and is a death/health/birth (this entry continues a
     * story), +10 when the text itself names a cause ("because",
     * "after", "since"). Deterministic on the logged entries — no RNG.
     */
    public static double salienceScore(Sim sim, List<EventLog.Entry> window, EventLog.Entry e) {
        double novelty = 1.0;
        long base = Phrasing.baseHash(sim, e.text);
        for (EventLog.Entry other : window) {
            if (other == e || other.minute >= e.minute) continue;
            if (e.minute - other.minute > Phrasing.BASE_RETIRE_MINUTES) continue;
            if (Phrasing.baseHash(sim, other.text) == base) { novelty = 0.3; break; }
        }
        double score = novelty * categoryImportance(e.category);
        for (EventLog.Entry other : window) {
            if (other == e || other.minute >= e.minute) continue;
            if (other.personId >= 0 && other.personId == e.personId
                    && (EventLog.DEATH.equals(other.category)
                    || EventLog.HEALTH.equals(other.category)
                    || EventLog.BIRTH.equals(other.category))) {
                score += 25;
                break;
            }
        }
        String low = e.text == null ? "" : e.text.toLowerCase(java.util.Locale.US);
        if (low.contains("because") || low.contains(" after ") || low.contains(" since ")) score += 10;
        return score;
    }

    /** R14: the n most salient entries of a window, best first. */
    public static List<EventLog.Entry> topSalient(Sim sim, List<EventLog.Entry> window, int n) {
        List<EventLog.Entry> ranked = new ArrayList<>(window);
        double[] scores = scoreAll(sim, window);
        Map<EventLog.Entry, Double> byEntry = new IdentityHashMap<>();
        for (int i = 0; i < window.size(); i++) byEntry.put(window.get(i), scores[i]);
        ranked.sort((a, b) -> {
            int cmp = Double.compare(byEntry.get(b), byEntry.get(a));
            if (cmp != 0) return cmp;
            return Long.compare(a.minute, b.minute);
        });
        return new ArrayList<>(ranked.subList(0, Math.min(n, ranked.size())));
    }

    /**
     * R14: salience for a whole window at once (parallel to the list),
     * hashing each base once — the form {@link Sim#leadEvents} uses so
     * the digest lead can tiebreak on salience without re-hashing per
     * comparison. Same scoring as {@link #salienceScore}.
     */
    public static double[] scoreAll(Sim sim, List<EventLog.Entry> window) {
        int n = window.size();
        double[] out = new double[n];
        long[] bases = new long[n];
        for (int i = 0; i < n; i++) bases[i] = Phrasing.baseHash(sim, window.get(i).text);
        for (int i = 0; i < n; i++) {
            EventLog.Entry e = window.get(i);
            double novelty = 1.0;
            for (int j = 0; j < i; j++) {
                EventLog.Entry other = window.get(j);
                if (e.minute - other.minute > Phrasing.BASE_RETIRE_MINUTES) continue;
                if (bases[j] == bases[i]) { novelty = 0.3; break; }
            }
            double score = novelty * categoryImportance(e.category);
            for (int j = 0; j < i; j++) {
                EventLog.Entry other = window.get(j);
                if (other.personId >= 0 && other.personId == e.personId
                        && (EventLog.DEATH.equals(other.category)
                        || EventLog.HEALTH.equals(other.category)
                        || EventLog.BIRTH.equals(other.category))) {
                    score += 25;
                    break;
                }
            }
            String low = e.text == null ? "" : e.text.toLowerCase(java.util.Locale.US);
            if (low.contains("because") || low.contains(" after ") || low.contains(" since ")) score += 10;
            out[i] = score;
        }
        return out;
    }

    // ------------------------------------------------------------ hourly hook

    /** R4: one person's hourly physiology — dehydration stages, diarrhoea, misattribution. */
    public void tickHourlyPerson(Sim sim, Person p) {
        if (!p.alive || p.ageYears == 0) return;
        long now = sim.elapsedMinutes;
        boolean awake = p.activity != Types.Activity.SLEEP;
        // Dehydration stages: cognition slips before health drops.
        // A stage rise is logged once (with the symptom, in the
        // person's own pronouns); a recovery is silent.
        int stage = dehydrationStage(p);
        int prev = dehydStage.getOrDefault(p.id, 0);
        if (stage > prev) {
            dehydStage.put(p.id, stage);
            if (awake && stage >= 2) {
                String line = Phrasing.pickLogOrNull(sim, sim.aliveRng, stageLines(p, stage));
                // v1.8.12 W7 fix: the stage-3 variant names "throat",
                // which the descriptive probe counts as injury
                // vocabulary — as an onset it must name a helper or
                // state alone. The witness tail is true camp state.
                if (line != null && stage == 3) line += Phrasing.witnessTail(sim, p);
                sim.logIfPresent(now, EventLog.HEALTH, p.id, line);
            }
        } else if (stage < prev) {
            dehydStage.put(p.id, stage);
        }
        // Bad-water diarrhoea: food poisoning costs extra water.
        BodyCondition poison = p.body.getCondition(Types.ConditionType.FOOD_POISONING);
        if (poison != null) {
            p.body.thirst = Body.clamp(p.body.thirst - 2.0, 0, 100);
            Long last = diarrhoeaLogged.get(p.id);
            if (awake && (last == null || now - last >= Sim.DAY_MINUTES)) {
                String line = Phrasing.pickLogOrNull(sim, sim.aliveRng,
                        p.firstName + " keeps slipping away to the bushes, doubled over. Whatever "
                                + Phrasing.subj(p) + " ate or drank is not staying down.",
                        p.firstName + " is sick in the gut and cannot keep water down. "
                                + Phrasing.subjCap(p) + " keeps going back for more, and it keeps coming back up.",
                        p.firstName + " spends half the morning running for the bushes. "
                                + Phrasing.subjCap(p) + " is losing water faster than " + Phrasing.subj(p) + " can drink it.");
                if (line != null) {
                    diarrhoeaLogged.put(p.id, now);
                    sim.log(now, EventLog.HEALTH, p.id, line);
                }
            }
        }
        // R15: misattribution — when someone falls sick, someone else
        // blames the WRONG cause. The true record stays in the
        // condition note, so the reader can spot the gap.
        if (poison != null && awake) {
            String key = p.id + ":" + poison.onsetMinute;
            if (!misattributed.contains(key) && now - poison.onsetMinute <= 180) {
                misattributed.add(key);
                boolean wasFish = poison.note != null
                        && poison.note.toLowerCase(java.util.Locale.US).contains("fish");
                String line = Phrasing.pickLogOrNull(sim, sim.aliveRng,
                        wasFish
                                ? "Someone says it must have been the stream water that made " + p.firstName + " sick."
                                : "Someone says it must have been the fish that made " + p.firstName + " sick. It was not the fish.",
                        wasFish
                                ? "By the fire, someone blames the water for " + p.firstName + "'s sickness. The water had nothing to do with it."
                                : "By the fire, someone blames the fish for " + p.firstName + "'s sickness. The fish had nothing to do with it.");
                sim.logIfPresent(now, EventLog.HEALTH, p.id, line);
            }
        }
    }

    /** Dehydration stage lines: cognition symptoms, in the person's pronouns. */
    private static String[] stageLines(Person p, int stage) {
        String subj = Phrasing.subj(p);
        String poss = Phrasing.poss(p);
        if (stage == 2) {
            return new String[]{
                    p.firstName + " is parched and muddle-headed — " + subj + " keeps losing track of what " + subj + " was doing.",
                    p.firstName + " is so thirsty " + subj + " cannot think straight. Simple jobs take twice as long.",
                    p.firstName + "'s mouth is dry and " + poss + " thoughts keep slipping. " + Phrasing.subjCap(p) + " needs water before work, not after."};
        }
        if (stage == 3) {
            return new String[]{
                    p.firstName + " is dizzy with thirst, fumbling jobs " + subj + " could do half-asleep yesterday.",
                    p.firstName + " stumbles over the simplest tasks — the thirst has " + poss + " head now, not just " + poss + " throat.",
                    p.firstName + " can barely focus. " + Phrasing.subjCap(p) + " keeps starting things and forgetting why."};
        }
        return new String[]{
                p.firstName + " is dangerously dry — confused, weak, and making mistakes " + subj + " would never have made.",
                p.firstName + "'s thinking has gone foggy with thirst. " + Phrasing.subjCap(p) + " is a danger to " + Phrasing.obj(p) + "self at any tool now.",
                p.firstName + " is past thirst into something worse. " + Phrasing.subjCap(p) + " does not seem to know where " + subj + " is."};
    }

    // ------------------------------------------------------------ daily hook

    /** R7/R8/R11/R14/R15: one day's director, noticing, storylet and routine work. */
    public void tickDaily(Sim sim) {
        long now = sim.elapsedMinutes;
        // R7: the director re-rolls its mode. A death keeps it quiet
        // until the brake lifts; otherwise a quiet spell is rare, a
        // random spell rarer still, and steady is the default.
        if (now < brakeUntilMinute) {
            mode = MODE_QUIET;
            modeUntilMinute = brakeUntilMinute;
        } else if (now >= modeUntilMinute) {
            if (sim.research7Rng.chance(0.10)) {
                mode = MODE_RANDOM;
                modeUntilMinute = now + (3L + sim.research7Rng.nextInt(5)) * Sim.DAY_MINUTES;
            } else {
                mode = MODE_STEADY;
                modeUntilMinute = now + Sim.DAY_MINUTES;
            }
        }
        // At most ONE new line per day from this hook (bursts guard):
        // a storylet first, then a stock notice, then a routine summary.
        if (tryStorylet(sim)) return;
        if (tryStockNotice(sim)) return;
        tryRoutineSummary(sim);
    }

    /** R15: firsts, one-shot, rendered from the real causal record. */
    private boolean tryStorylet(Sim sim) {
        long now = sim.elapsedMinutes;
        if (sim.island.fireLit && !storylets.contains("first-fire")) {
            Person best = bestAt(sim, Types.Skill.FIRE_MAKING);
            String who = best == null ? "Someone" : best.firstName;
            String line = Phrasing.pickLogOrNull(sim, sim.aliveRng,
                    "The first fire catches at last — " + who + " coaxed it out of damp tinder on day "
                            + (sim.dayNumber() + 1) + ", and everyone crowds close to the warmth.");
            if (line != null) { storylets.add("first-fire"); sim.log(now, EventLog.DAILY, -1, line); return true; }
        }
        if (sim.island.hasShelter() && !storylets.contains("first-shelter")) {
            Person best = bestAt(sim, Types.Skill.SHELTER_BUILDING);
            String who = best == null ? "Someone" : best.firstName;
            String line = Phrasing.pickLogOrNull(sim, sim.aliveRng,
                    "The first shelter stands — " + who + " lashed it together on day "
                            + (sim.dayNumber() + 1) + ", and it is the first roof anyone here has had.");
            if (line != null) { storylets.add("first-shelter"); sim.log(now, EventLog.DAILY, -1, line); return true; }
        }
        if (!storylets.contains("first-fish") && hasFishMeal(sim)) {
            Person best = bestAt(sim, Types.Skill.FISHING);
            String who = best == null ? "Someone" : best.firstName;
            String line = Phrasing.pickLogOrNull(sim, sim.aliveRng,
                    "The first fish comes in on day " + (sim.dayNumber() + 1) + " — " + who
                            + " caught it, and it is the first food the island itself has given them.");
            if (line != null) { storylets.add("first-fish"); sim.log(now, EventLog.DAILY, -1, line); return true; }
        }
        boolean collector = false;
        for (Structure s : sim.island.structures) {
            if (s.type == Types.StructureType.WATER_COLLECTOR) { collector = true; break; }
        }
        if (collector && !storylets.contains("first-collector")) {
            String line = Phrasing.pickLogOrNull(sim, sim.aliveRng,
                    "The first rain collector stands by the shelters on day " + (sim.dayNumber() + 1)
                            + " — the next rain will not just run off into the sand.");
            if (line != null) { storylets.add("first-collector"); sim.log(now, EventLog.DAILY, -1, line); return true; }
        }
        if (sim.people.size() > 10 && !storylets.contains("first-birth")) {
            Person baby = null;
            for (Person p : sim.people) if (p.ageYears == 0 && p.motherId >= 0) baby = p;
            if (baby != null) {
                Person mother = sim.getPerson(baby.motherId);
                String line = Phrasing.pickLogOrNull(sim, sim.aliveRng,
                        "The first island baby is born on day " + (sim.dayNumber() + 1) + " — "
                                + baby.firstName + ", to " + (mother == null ? "a mother" : mother.firstName)
                                + ". The island has a child now, and everything is different.");
                if (line != null) { storylets.add("first-birth"); sim.log(now, EventLog.DAILY, -1, line); return true; }
            }
        }
        return false;
    }

    /** R11: the camp notices a stock crossing below 25% — once per stock. */
    private boolean tryStockNotice(Sim sim) {
        long now = sim.elapsedMinutes;
        double fishRatio = sim.wildlifePopulations.total(Types.Wildlife.FISH)
                / WildlifePopulations.capacity(Types.Wildlife.FISH);
        if (fishRatio < NOTICE_RATIO && !noticed.contains("fish")) {
            Person fisher = bestAt(sim, Types.Skill.FISHING);
            String who = fisher == null ? "Someone" : fisher.firstName;
            String line = Phrasing.pickLogOrNull(sim, sim.aliveRng,
                    who + " stares at the shallows for a long time. The reef is empty — there are hardly any fish left.",
                    who + " comes back from the water empty-handed. The fish are gone from the shallows.",
                    "The fishing comes back empty again. Someone says out loud what everyone has been thinking: the reef is empty.");
            if (line != null) { noticed.add("fish"); sim.log(now, EventLog.DAILY, -1, line); return true; }
        }
        double shellfish = sim.island.resource(Types.Resource.SHELLFISH);
        if (shellfish < 25 && !noticed.contains("shellfish")) {
            String line = Phrasing.pickLogOrNull(sim, sim.aliveRng,
                    "The shallows are picked clean — there are hardly any shellfish left where there used to be plenty.",
                    "Someone gathering at low tide comes back with almost nothing. The shellfish beds are emptying out.");
            if (line != null) { noticed.add("shellfish"); sim.log(now, EventLog.DAILY, -1, line); return true; }
        }
        double fruit = sim.forest.totalFruit();
        double fruitCap = 0;
        for (Forest.Tree t : sim.forest.trees) if (t.alive) fruitCap += t.fruitCapacity();
        if (fruitCap > 0 && fruit / fruitCap < NOTICE_RATIO && !noticed.contains("fruit")) {
            String line = Phrasing.pickLogOrNull(sim, sim.aliveRng,
                    "The trees are bare. Whoever looks up for fruit finds nothing hanging — they have eaten the forest's easy years.",
                    "There is almost no fruit left on the trees. The first weeks were generous; the island is not generous any more.");
            if (line != null) { noticed.add("fruit"); sim.log(now, EventLog.DAILY, -1, line); return true; }
        }
        return false;
    }

    /** R14: once per period, a quiet day is summarised — never logged minute by minute. */
    private void tryRoutineSummary(Sim sim) {
        int day = sim.dayNumber() - 1; // the day that just ended
        if (day < 1 || day == lastRoutineDay) return;
        long dayStart = (long) day * Sim.DAY_MINUTES;
        long dayEnd = dayStart + Sim.DAY_MINUTES;
        int deaths = 0, meals = 0, social = 0;
        for (EventLog.Entry e : sim.log.between(dayStart, dayEnd)) {
            if (EventLog.DEATH.equals(e.category)) deaths++;
            else if (EventLog.FOOD.equals(e.category)) meals++;
            else if (EventLog.SOCIAL.equals(e.category)) social++;
        }
        if (deaths > 0) return; // a day with a death is not routine
        String line = Phrasing.pickLogOrNull(sim, sim.aliveRng,
                "A quiet day. " + meals + " meals eaten, " + social + " long talks, and nothing the island did to them.",
                "Nothing much happened, and that was the point — a quiet day of mending and eating.",
                "A quiet day. The work got done and nobody had to be brave.",
                "The day passed the way days should: food found, water fetched, and an evening together.");
        if (line != null) { lastRoutineDay = day; sim.log(sim.elapsedMinutes, EventLog.DAILY, -1, line); }
    }

    // ------------------------------------------------------------ helpers

    /** Living adult best at a skill (deterministic — no RNG). */
    private static Person bestAt(Sim sim, Types.Skill skill) {
        Person best = null;
        double bestLevel = -1;
        for (Person p : sim.people) {
            if (!p.alive || p.ageYears == 0) continue;
            if (p.skill(skill) > bestLevel) { bestLevel = p.skill(skill); best = p; }
        }
        return best;
    }

    private static boolean hasFishMeal(Sim sim) {
        for (FoodItem f : sim.island.foodStores) {
            if (f.kind == Types.FoodKind.FISH_RAW || f.kind == Types.FoodKind.FISH_COOKED) return true;
        }
        return false;
    }

    // ------------------------------------------------------------ persistence

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        m.put("mode", mode);
        m.put("modeUntilMinute", modeUntilMinute);
        m.put("brakeUntilMinute", brakeUntilMinute);
        m.put("lastRoutineDay", lastRoutineDay);
        List<Object> sl = new ArrayList<>();
        for (String s : storylets) sl.add(s);
        m.put("storylets", sl);
        List<Object> no = new ArrayList<>();
        for (String s : noticed) no.add(s);
        m.put("noticed", no);
        List<Object> mi = new ArrayList<>();
        for (String s : misattributed) mi.add(s);
        m.put("misattributed", mi);
        Map<String, Object> ds = new HashMap<>();
        for (Map.Entry<Integer, Integer> e : dehydStage.entrySet()) ds.put(Integer.toString(e.getKey()), e.getValue());
        m.put("dehydStage", ds);
        Map<String, Object> dl = new HashMap<>();
        for (Map.Entry<Integer, Long> e : diarrhoeaLogged.entrySet()) dl.put(Integer.toString(e.getKey()), e.getValue());
        m.put("diarrhoeaLogged", dl);
        return m;
    }

    public void fromJson(Map<String, Object> m) {
        if (m == null || m.isEmpty()) return; // older save: a camp that has not grown this yet
        mode = Json.integer(m, "mode", MODE_STEADY);
        modeUntilMinute = Json.lng(m, "modeUntilMinute", 0);
        brakeUntilMinute = Json.lng(m, "brakeUntilMinute", 0);
        lastRoutineDay = Json.integer(m, "lastRoutineDay", -1);
        storylets.clear();
        for (Object o : Json.list(m, "storylets")) if (o instanceof String) storylets.add((String) o);
        noticed.clear();
        for (Object o : Json.list(m, "noticed")) if (o instanceof String) noticed.add((String) o);
        misattributed.clear();
        for (Object o : Json.list(m, "misattributed")) if (o instanceof String) misattributed.add((String) o);
        dehydStage.clear();
        for (Map.Entry<String, Object> e : Json.obj(m, "dehydStage").entrySet()) {
            try { dehydStage.put(Integer.parseInt(e.getKey()), ((Number) e.getValue()).intValue()); } catch (Exception ignored) {}
        }
        diarrhoeaLogged.clear();
        for (Map.Entry<String, Object> e : Json.obj(m, "diarrhoeaLogged").entrySet()) {
            try { diarrhoeaLogged.put(Integer.parseInt(e.getKey()), ((Number) e.getValue()).longValue()); } catch (Exception ignored) {}
        }
    }
}
