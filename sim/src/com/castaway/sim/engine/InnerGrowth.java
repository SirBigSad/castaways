package com.castaway.sim.engine;

import java.util.List;

/**
 * How a person changes inside (v1.5 follow-up B): fears, desires,
 * regrets and habits are no longer frozen at seeding.
 *
 * <p>The re-audit found the lists never changed after
 * {@code Personality.forCastMember}: a person could live a year on the
 * island and still fear exactly the two things they feared on day one.
 * Only trauma marks were ever appended by experience. Now the lists
 * live:
 *
 * <ul>
 *   <li><b>fears form</b> from lived events — nearly dying, going
 *       hungry, a bad night, a betrayal remembered — and fade when the
 *       thing they feared stops happening;</li>
 *   <li><b>desires shift</b> — a new parent wants to keep the baby safe,
 *       a faction member wants to belong, a fulfilled desire (a safe
 *       birth, proving they can handle this) leaves the list and is
 *       replaced by what comes next;</li>
 *   <li><b>regrets accumulate</b> — a lie found out, a meal kept while
 *       someone went hungry, a person walked past in need;</li>
 *   <li><b>habits form and break</b> — repeated work becomes a routine,
 *       and a habit with nothing left to feed on (cigarettes that ran
 *       out weeks ago) quietly dies.</li>
 * </ul>
 *
 * <p>Coping styles drift a little too: prayer and humor grow when they
 * are the thing that got a person through the day; anger and denial
 * soften in a calm week. Called once a day per living adult from
 * {@link Sim#daily()} (via the daily-memory-upkeep loop). All randomness
 * flows through {@code sim.mindRng}, the personality stream.
 */
public final class InnerGrowth {

    private InnerGrowth() {}

    private static final int MAX_FEARS = 5;
    private static final int MAX_DESIRES = 4;
    private static final int MAX_REGRETS = 5;
    private static final int MAX_HABITS = 4;

    /** One day of becoming someone slightly different. */
    public static void daily(Sim sim, Person p) {
        if (!p.alive || p.ageYears == 0) return;
        Personality per = p.mind.personality;
        Mind m = p.mind;
        Body b = p.body;
        // Fears form from what actually happened.
        if (b.overallHealth() < 35) addFear(sim, p, "dying out here");
        if (b.hunger < 20) addFear(sim, p, "going hungry again");
        if (m.fear > 70 && sim.isNight()) addFear(sim, p, "the dark out here");
        double worstResentment = 0;
        for (Person q : sim.people) {
            if (q.id != p.id) worstResentment = Math.max(worstResentment, m.resentmentTo(q.id));
        }
        if (worstResentment > 50) addFear(sim, p, "someone here turning on " + Phrasing.obj(p));
        // A fear fades when its cause has not recurred in a long while:
        // hunger fear fades after a month of full bellies.
        if (b.hunger > 70 && per.fears.contains("going hungry again")
                && sim.mindRng.chance(0.02)) {
            per.fears.remove("going hungry again");
            logChange(sim, p, Phrasing.pickLogOrNull(sim,
                    p.firstName + " has stopped being afraid of going hungry. There has been enough to eat, for a while now.",
                    p.firstName + " is not afraid of going hungry any more. The food has held, for a while now.",
                    p.firstName + " has let go of the fear of going hungry. There has been enough to eat, for a while now.",
                    p.firstName + " no longer fears going hungry. The full bellies did that, day after day."));
        }
        // Desires shift with life.
        if (p.babyId != -1 || Morale.hasLivingChild(sim, p)) {
            addDesire(sim, p, "to keep the baby safe");
            dropDesire(per, "a safe birth");
        }
        if (Faction.of(sim, p) != null) addDesire(sim, p, "to belong here");
        if (sim.island.hasShelter()) addDesire(sim, p, "a real home, not a lean-to");
        double bestSkill = 0;
        for (Types.Skill s : Types.Skill.values()) bestSkill = Math.max(bestSkill, p.skill(s));
        if (bestSkill > 30) dropDesire(per, "to prove she can handle this");
        // Regrets: a death carried, a kindness not given.
        if (m.grief > 60 && sim.mindRng.chance(0.05)) {
            addRegret(sim, p, "not being there when it mattered");
        }
        // Habits form from repeated work, and break when starved of cause.
        if (p.skill(Types.Skill.FORAGING) > 25) addHabit(sim, p, "checks the fruit trees every morning");
        if (p.skill(Types.Skill.FISHING) > 20) addHabit(sim, p, "mends the line every evening");
        if (p.skill(Types.Skill.FIRE_MAKING) > 20) addHabit(sim, p, "banks the fire before sleeping");
        if (p.smoker && p.cigarettes == 0 && per.habits.contains("reaches for a cigarette that is not there")
                && sim.mindRng.chance(0.10)) {
            per.habits.remove("reaches for a cigarette that is not there");
            logChange(sim, p, Phrasing.pickLogOrNull(sim,
                    p.firstName + " has stopped reaching for cigarettes that are not there. The habit is finally gone.",
                    p.firstName + " no longer reaches for cigarettes that are not there. The habit has finally let go.",
                    p.firstName + " has stopped reaching for cigarettes. The habit is gone, at last."));
        }
        // Coping styles drift with use: what gets a person through the
        // day grows; anger and denial soften in a calm week.
        if (per.prayer > 55 && m.stress > 50) per.prayer = Mind.clamp(per.prayer + 0.05);
        if (per.humor > 60 && m.stress > 40) per.humor = Mind.clamp(per.humor + 0.05);
        if (m.stress < 30) {
            per.anger = Mind.clamp(per.anger - 0.05);
            per.denial = Mind.clamp(per.denial - 0.05);
        }
    }

    // ------------------------------------------------------------ add / drop

    /** Add a fear, capped; logs the change (once a day per person max). */
    public static void addFear(Sim sim, Person p, String fear) {
        List<String> fears = p.mind.personality.fears;
        if (fear == null || fears.contains(fear)) return;
        if (fears.size() >= MAX_FEARS) return;
        fears.add(fear);
        logChange(sim, p, Phrasing.pickLogOrNull(sim,
                p.firstName + " is afraid of " + fear + " now. It was not a fear " + Phrasing.subj(p) + " carried ashore.",
                p.firstName + " has a new fear: " + fear + ". " + Phrasing.subjCap(p) + " did not carry it ashore.",
                p.firstName + " is afraid of " + fear + " now, and " + Phrasing.subj(p) + " was not afraid of it before the island.",
                p.firstName + " has started fearing " + fear + ". It is a new fear, born here, not carried ashore."));
    }

    /** Add a desire, capped. */
    public static void addDesire(Sim sim, Person p, String desire) {
        List<String> desires = p.mind.personality.desires;
        if (desire == null || desires.contains(desire)) return;
        if (desires.size() >= MAX_DESIRES) desires.remove(desires.size() - 1);
        desires.add(desire);
    }

    /** Add a regret, capped; logs the change. */
    public static void addRegret(Sim sim, Person p, String regret) {
        List<String> regrets = p.mind.personality.regrets;
        if (regret == null || regrets.contains(regret)) return;
        if (regrets.size() >= MAX_REGRETS) regrets.remove(0);
        regrets.add(regret);
        logChange(sim, p, Phrasing.pickLogOrNull(sim,
                p.firstName + " carries a new regret: " + regret + ".",
                p.firstName + " is still carrying a regret: " + regret + ".",
                p.firstName + " cannot shake the regret: " + regret + ".",
                p.firstName + " has a new regret to carry: " + regret + "."));
    }

    /** Add a habit, capped. */
    public static void addHabit(Sim sim, Person p, String habit) {
        List<String> habits = p.mind.personality.habits;
        if (habit == null || habits.contains(habit)) return;
        if (habits.size() >= MAX_HABITS) return;
        habits.add(habit);
    }

    private static void dropDesire(Personality per, String desire) {
        per.desires.remove(desire);
    }

    /** One MIND log line per person per day at most, for inner change. */
    private static void logChange(Sim sim, Person p, String text) {
        // v1.8.12 W8: the variants are picked through pickLogOrNull —
        // null when the whole pool was used within 7 days. A null is
        // the voice staying quiet, not an error: skip the line (the
        // fear/desire/regret itself was already recorded by the caller)
        // and do not consume the day's one visible slot.
        if (text == null) return;
        // v1.7.3 sleep coherence: no line for a sleeping person, and
        // the throttle is not set either — a suppressed line must not
        // consume the day's one visible slot, or the next (awake)
        // change would be hidden too. The fear/desire/regret itself
        // was already recorded by the caller.
        if (p.activity == Types.Activity.SLEEP) return;
        Long last = p.mind.lastTriggerMinute.get("inner-growth");
        if (last != null && sim.elapsedMinutes - last < Sim.DAY_MINUTES) return;
        // v1.8.12 W8 (uniqueness TIER 1 — the missing-name leak): the
        // variants MUST carry the person's name, because logChange logs
        // the full line and the base gate hashes the full line. The old
        // call sites passed name-less variants ("carries a new regret:
        // ...") and logChange prepended the name at log time — the gate
        // checked a base that was never recorded, so the same regret
        // base fired 4x in 30 days. The variants now include the name
        // and logChange logs the text as picked.
        p.mind.lastTriggerMinute.put("inner-growth", sim.elapsedMinutes);
        sim.log(sim.elapsedMinutes, EventLog.MIND, p.id, text);
    }
}
