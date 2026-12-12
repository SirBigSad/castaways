package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.List;

/**
 * Moral choices with real weight (v1.4 consciousness).
 *
 * <p>The site: the last food. When the stores are down to the last few
 * meals and two people are hungry, one of them — the one holding the
 * meal, the one who is a little less hungry — has to decide: eat it, or
 * give it to the person who needs it more. The log shows the weighing
 * (first person, category {@link EventLog#MORAL}, rendered italic like a
 * thought) and then the outcome, and both people remember it afterwards:
 * a gift remembered is trust earned; a meal taken while someone else went
 * hungry is a debt that sits in the relationship.
 *
 * <p>The second site: help or walk past. When someone is withdrawing or
 * grieving hard and the person nearest them is not the kind who helps
 * easily, that person has to decide: sit with them, or keep walking.
 * Same shape — deliberation in the log, a real outcome, memories on
 * both sides.
 *
 * <p>Checked once per sim-hour from {@link Sim#hourly()}; at most one
 * moral decision per decider per day (cooldown in the decider's
 * per-trigger map, like thoughts). All randomness flows through
 * {@link Sim#dreamRng}, the v1.4 consciousness stream.
 */
public final class MoralChoice {

    private MoralChoice() {}

    /** The stores are down to this many meals when the choice bites.
     *  Five meals for ten people is half a day of food — genuinely the
     *  last food, not a comfortable surplus. */
    private static final double LAST_FOOD_MEALS = 5;
    /** Hunger below this counts as hungry for the last-food site. */
    private static final double HUNGRY_BELOW = 50;
    /** How much hungrier the other person must be than the decider.
     *  Small on purpose: when food is scarce everyone's hunger falls
     *  together, so the hungry cluster within a few points of each
     *  other — a big gap almost never opens up (measured: 3–7 points). */
    private static final double HUNGER_GAP = 3;
    /** Chance per hour the last-food choice arises while the conditions hold.
     *  High on purpose: the alignment itself is rare, so when it comes
     *  the choice should usually actually arise. */
    private static final double ARISE_CHANCE_PER_HOUR = 0.6;
    /** Chance per hour the help-or-walk-past choice arises.
     *  v1.6 customs: was 0.25 with a will &lt; 45 / grief &gt; 40 gate,
     *  and measured 0 fires in 6 seeds x 180 days — the gate almost
     *  never opens in comfortable runs. Now 0.40, and 0.60 when the
     *  struggler is among others (more chances to be seen). */
    private static final double HELP_ARISE_CHANCE_PER_HOUR = 0.40;
    /** The same chance when the struggler is among others at their place. */
    private static final double HELP_ARISE_CROWDED_CHANCE_PER_HOUR = 0.60;
    /** Sim-minutes before the same person can face a moral choice again
     *  (both sites share one cooldown: at most one a day). */
    private static final long MORAL_COOLDOWN_MINUTES = 24 * 60;

    /** Hourly check: maybe a moral decision arises right now. */
    public static void maybeDecide(Sim sim) {
        if (maybeLastFood(sim)) return;
        maybeHelpOrWalkPast(sim);
    }

    /** Site 1: the last food. Returns true when a decision was made. */
    private static boolean maybeLastFood(Sim sim) {
        long now = sim.elapsedMinutes;
        // Only when the food is genuinely almost gone (salvage counts too).
        if (sim.island.totalMeals(now) > LAST_FOOD_MEALS) return false;
        if (sim.island.salvageMealsLeft > 0) return false;
        List<Person> hungry = new ArrayList<>();
        for (Person p : sim.people) {
            // v1.8.12 W8 (W1 leftover): a person at sea is not in camp
            // to be the subject of the last-meal decision — the decider
            // cannot hand a meal to someone who is not there.
            if (p.alive && p.ageYears > 0 && p.body.hunger < HUNGRY_BELOW
                    && !Escape.isAway(sim, p.id)) hungry.add(p);
        }
        if (hungry.size() < 2) return false;
        // The decider: the least hungry of the hungry — the one holding the
        // meal, deciding about the person worst off. The hungriest person
        // is the one the choice is about.
        Person hungriest = null;
        Person leastHungry = null;
        for (Person p : hungry) {
            if (hungriest == null || p.body.hunger < hungriest.body.hunger) hungriest = p;
            if (leastHungry == null || p.body.hunger > leastHungry.body.hunger) leastHungry = p;
        }
        if (hungriest == null || leastHungry == null || hungriest.id == leastHungry.id) return false;
        if (hungriest.body.hunger > leastHungry.body.hunger - HUNGER_GAP) return false;
        Person decider = leastHungry;
        Person other = hungriest;
        // v1.7.3 sleep coherence: the decider deliberates — a sleeping
        // person makes no moral choice. The choice waits for a waking hour.
        if (decider.activity == Types.Activity.SLEEP) return false;
        long last = lastMoralMinute(decider.mind);
        if (now - last < MORAL_COOLDOWN_MINUTES) return false;
        if (!sim.dreamRng.chance(ARISE_CHANCE_PER_HOUR)) return false;
        // No deliberation about nothing: the meal must actually be takable
        // (e.g. the only meals left are shellfish and the decider is
        // Sophie, who cannot eat them).
        if (!hasEdibleMeal(sim, decider)) return false;
        decider.mind.lastTriggerMinute.put("moral", now);
        decideLastMeal(sim, decider, other);
        return true;
    }

    /** Site 2: help or walk past. Someone is withdrawing or grieving
     *  hard; the person nearest them is not the kind who helps easily
     *  (the naturally kind help on their own — see Agent's comfort
     *  path). Returns true when a decision was made. */
    private static boolean maybeHelpOrWalkPast(Sim sim) {
        long now = sim.elapsedMinutes;
        Person struggler = null;
        for (Person p : sim.people) {
            if (!p.alive || p.ageYears == 0) continue;
            // v1.7.3 sleep coherence: a sleeping person is not helped or
            // walked past — the decision waits until they are awake.
            if (p.activity == Types.Activity.SLEEP) continue;
            // Struggling, not only collapsed: will below 55 means going
            // quiet and giving up ground; grief above 25 means a death
            // is still sitting on them. (Full withdrawal below 30 is
            // rare in this balance — measured — so the site would never
            // arise if it waited for that. v1.6 customs: the old
            // will &lt; 45 / grief &gt; 40 gate measured 0 fires in
            // 6 seeds x 180 days, so both thresholds are lowered.)
            if (p.mind.willToLive < 55 || p.mind.grief > 25) {
                if (struggler == null || p.mind.willToLive < struggler.mind.willToLive) {
                    struggler = p;
                }
            }
        }
        if (struggler == null) return false;
        Person decider = null;
        for (Person p : sim.people) {
            if (!p.alive || Realism.young(p) || p.id == struggler.id) continue;
            // v1.7.3 sleep coherence: the decider decides — a sleeping
            // person makes no moral choice.
            if (p.activity == Types.Activity.SLEEP) continue;
            if (p.location != struggler.location) continue;
            if (p.mind.agreeableness > 55) continue;
            if (decider == null || p.mind.agreeableness < decider.mind.agreeableness) {
                decider = p;
            }
        }
        if (decider == null) return false;
        long last = lastMoralMinute(decider.mind);
        if (now - last < MORAL_COOLDOWN_MINUTES) return false;
        // v1.6 customs: more chances when the struggler is among others —
        // a withdrawing person near others is seen more often.
        int nearby = 0;
        for (Person p : sim.people) {
            if (p.alive && p.id != struggler.id && p.location == struggler.location) nearby++;
        }
        double arise = nearby >= 2 ? HELP_ARISE_CROWDED_CHANCE_PER_HOUR : HELP_ARISE_CHANCE_PER_HOUR;
        if (!sim.dreamRng.chance(arise)) return false;
        decider.mind.lastTriggerMinute.put("moral", now);
        decideHelp(sim, decider, struggler);
        return true;
    }

    private static long lastMoralMinute(Mind m) {
        Long v = m.lastTriggerMinute.get("moral");
        return v == null ? -100000 : v;
    }

    /** The last-meal decision: weigh it aloud, then live with the choice.
     *  Nothing is logged unless a meal can actually be taken — a
     *  deliberation with no food behind it would be a choice about
     *  nothing (e.g. the only meals left are shellfish and the decider
     *  is Sophie, who cannot eat them). */
    private static void decideLastMeal(Sim sim, Person decider, Person other) {
        long now = sim.elapsedMinutes;
        if (!hasEdibleMeal(sim, decider)) return;
        // The weighing, in the decider's own first-person voice.
        sim.log(now, EventLog.MORAL, decider.id, weighLine(sim, decider, other));
        // The choice: kindness, closeness and need pull toward sharing;
        // hunger and a hard streak pull toward keeping it.
        // v1.5 A: values weigh in too — faith and family pull toward
        // sharing, and loyalty toward a fellow faction member.
        double pShare = 0.25
                + (decider.mind.agreeableness - 50) / 150.0
                + decider.affinityTo(other.id) / 150.0
                + (45 - decider.body.hunger) / 300.0
                + decider.mind.personality.faith * 0.0008
                + decider.mind.personality.family * 0.0005;
        Faction shared = Faction.of(sim, decider);
        if (shared != null && Faction.of(sim, other) == shared) {
            pShare += decider.mind.personality.loyalty * 0.001;
        }
        pShare = Math.max(0.05, Math.min(0.9, pShare));
        boolean shares = sim.dreamRng.chance(pShare);
        if (shares) {
            shareMeal(sim, decider, other);
        } else {
            keepMeal(sim, decider, other);
        }
    }

    /** Is there a meal this person could actually take? Mirrors
     *  {@link Sim#takeMeal}'s edibility rules (unspoiled, in store,
     *  never shellfish for Sophie). */
    private static boolean hasEdibleMeal(Sim sim, Person decider) {
        long now = sim.elapsedMinutes;
        for (FoodItem f : sim.island.foodStores) {
            if (f.isSpoiled(now) || f.meals <= 0) continue;
            if (f.kind == Types.FoodKind.SALVAGE_WATER) continue;
            if (decider.shellfishAllergy && f.kind == Types.FoodKind.SHELLFISH) continue;
            return true;
        }
        return false;
    }

    private static String weighLine(Sim sim, Person d, Person o) {
        String[] lines = {
            "There's barely anything left to eat, and " + o.firstName + " is worse off than me. If I take the last of it, I eat tonight and " + Phrasing.subj(o) + " doesn't. If I give it to " + Phrasing.obj(o) + ", I go hungry. I keep turning it over and I can't make it sit right either way.",
            "One meal left, more or less, and " + o.firstName + " hasn't eaten properly in days. My stomach is telling me to eat it. The rest of me isn't so sure.",
            "I could take the last meal. Nobody would blame me — I'm hungry too. But " + o.firstName + " is shaking when " + Phrasing.subj(o) + " stands up, and I keep seeing that. I have to decide, and whatever I choose, I'll have to live with it."};
        return lines[sim.dreamRng.nextInt(lines.length)];
    }

    /** The decider gives the last meal to the other person. */
    private static void shareMeal(Sim sim, Person decider, Person other) {
        long now = sim.elapsedMinutes;
        FoodItem meal = sim.takeMeal(decider);
        if (meal == null) return; // nothing edible after all — no choice made
        other.body.hunger = Body.clamp(other.body.hunger + 40, 0, 100);
        other.lastAteMinute = now;
        decider.changeAffinity(other.id, 4);
        other.changeAffinity(decider.id, 8);
        other.changeTrust(decider.id, 8);
        decider.mind.mood = Mind.clamp(decider.mind.mood + 2);
        other.mind.willToLive = Mind.clamp(other.mind.willToLive + 2);
        other.mind.hope = Mind.clamp(other.mind.hope + 3);
        other.mind.remember(decider.firstName + " gave me the last meal when we were both hungry. I won't forget that.");
        // v1.4 integration: the shared last meal is a kindness the other
        // remembers episodically — it feeds gratitude and can be repaid.
        other.mind.rememberEvent(decider.firstName + " gave me the last meal when we were both hungry.",
                Memory.KINDNESS_RECEIVED, 70, now, decider.id);
        decider.mind.rememberEvent("I gave " + other.firstName + " the last meal when we were both hungry.",
                Memory.KINDNESS_GIVEN, 40, now, other.id);
        sim.relationships.noteKindness(sim, decider, other, 10);
        // v1.8.12 W6 (R13): sharing the last meal is a moral act the
        // decider carries lightly and the other remembers warmly.
        MoralCost.record(sim, decider, MoralCost.GOOD,
                "gave " + other.firstName + " the last meal when we were both hungry",
                java.util.List.of(other));
        sim.log(now, EventLog.MORAL, decider.id, Phrasing.pickLog(sim,
                decider.firstName + " gave the last meal to " + other.firstName + ".",
                decider.firstName + " handed the last meal to " + other.firstName + " and went without.",
                decider.firstName + " gave " + other.firstName + " the last meal, though " + Phrasing.subj(decider) + " was hungry too.",
                decider.firstName + " passed the last meal to " + other.firstName + " without hesitating."));
    }

    /** The decider eats the last meal while the other person goes hungry. */
    private static void keepMeal(Sim sim, Person decider, Person other) {
        long now = sim.elapsedMinutes;
        FoodItem meal = sim.takeMeal(decider);
        if (meal == null) return; // nothing edible after all — no choice made
        decider.body.hunger = Body.clamp(decider.body.hunger + 40, 0, 100);
        decider.lastAteMinute = now;
        decider.mind.mood = Mind.clamp(decider.mind.mood - 3);
        decider.mind.willToLive = Mind.clamp(decider.mind.willToLive - 0.5);
        other.changeAffinity(decider.id, -4);
        other.changeTrust(decider.id, -2);
        decider.mind.remember("I ate the last meal while " + other.firstName + " went hungry. I keep thinking about it.");
        // v1.5 B: keeping the last meal becomes a regret that stays with them.
        InnerGrowth.addRegret(sim, decider, "eating the last meal while " + other.firstName + " went hungry");
        // v1.4 integration: taking the last meal while someone goes hungry
        // is a betrayal the other remembers episodically — it feeds
        // resentment and can be refused later. rememberEvent mirrors into
        // the plain list, so no separate remember() for the other.
        other.mind.rememberEvent(decider.firstName + " took the last meal while I went hungry.",
                Memory.BETRAYAL, 50, now, decider.id);
        sim.log(now, EventLog.MORAL, decider.id, Phrasing.pickLog(sim,
                decider.firstName + " ate the last meal. " + other.firstName + " went hungry.",
                decider.firstName + " ate the last meal while " + other.firstName + " watched, hungry.",
                decider.firstName + " took the last meal for " + Phrasing.obj(decider) + "self. " + other.firstName + " went hungry.",
                decider.firstName + " ate the last meal, and " + other.firstName + " went without."));
        // v1.8.12 W6 (R13): keeping the last meal is a moral act — guilt
        // in the decider, trust lost with the witness.
        MoralCost.record(sim, decider, MoralCost.BAD,
                "took the last meal while " + other.firstName + " went hungry",
                java.util.List.of(other));
    }

    // ------------------------------------------------------- site 2: help or walk past

    /** The help-or-walk-past decision: weigh it aloud, then live with it. */
    private static void decideHelp(Sim sim, Person decider, Person struggler) {
        long now = sim.elapsedMinutes;
        // v1.5 C: willRefuse actually gates refusals — when the remembered
        // resentment has sunk the help score below the floor, there is no
        // weighing to do: they walk past.
        if (decider.mind.willRefuse(decider, struggler, sim)) {
            walkPast(sim, decider, struggler);
            return;
        }
        sim.log(now, EventLog.MORAL, decider.id, helpWeighLine(sim, decider, struggler));
        double pHelp = 0.30
                + (decider.mind.agreeableness - 50) / 150.0
                + decider.affinityTo(struggler.id) / 150.0
                // v1.5 A: faith steadies a hard choice toward helping, and
                // family pulls hardest when the struggler is kin.
                + decider.mind.personality.faith * 0.0008;
        if (struggler.id == decider.babyId || struggler.id == decider.motherId) {
            pHelp += decider.mind.personality.family * 0.001;
        }
        pHelp = Math.max(0.10, Math.min(0.85, pHelp));
        if (sim.dreamRng.chance(pHelp)) {
            helpStruggler(sim, decider, struggler);
        } else {
            walkPast(sim, decider, struggler);
        }
    }

    private static String helpWeighLine(Sim sim, Person d, Person o) {
        String[] lines = {
            o.firstName + " is sitting alone again. Nobody's going over there. I could go. Or I could keep walking like everyone else, and tell myself it's not my problem. It is my problem, though. We're all we've got.",
            o.firstName + " looks like " + Phrasing.subj(o) + "'s falling apart, and I'm the nearest person. I don't even like " + Phrasing.obj(o) + " much. But nobody should sit alone like that, and I know it, and knowing it doesn't make it easier.",
            "Everyone's walking past " + o.firstName + " like they can't see " + Phrasing.obj(o) + ". I can see " + Phrasing.obj(o) + ". If I go over there, it's real — I can't pretend I didn't notice. If I don't go, I have to live with that too."};
        return lines[sim.dreamRng.nextInt(lines.length)];
    }

    /** The decider sits with the struggler: real comfort, remembered. */
    private static void helpStruggler(Sim sim, Person decider, Person struggler) {
        long now = sim.elapsedMinutes;
        struggler.mind.willToLive = Mind.clamp(struggler.mind.willToLive + 3);
        struggler.mind.grief = Mind.clamp(struggler.mind.grief - 5);
        struggler.mind.hope = Mind.clamp(struggler.mind.hope + 3);
        struggler.mind.mood = Mind.clamp(struggler.mind.mood + 3);
        struggler.mind.lastComfortedMinute = now; // the answering voice remembers being sat with
        decider.changeAffinity(struggler.id, 3);
        struggler.changeAffinity(decider.id, 5);
        struggler.changeTrust(decider.id, 5);
        decider.mind.mood = Mind.clamp(decider.mind.mood + 2);
        // v1.4 integration: as in Agent.resolveComfort — an episodic
        // kindness memory, and the store's comfort record. (rememberEvent
        // mirrors into the plain list itself, so no separate remember()
        // call here — it would duplicate the line on the person page.)
        struggler.mind.rememberEvent(decider.firstName + " sat with me when nobody else would.",
                Memory.KINDNESS_RECEIVED, 55, now, decider.id);
        decider.mind.rememberEvent("I sat with " + struggler.firstName + " today. I didn't want to, and then I did.",
                Memory.KINDNESS_GIVEN, 30, now, struggler.id);
        sim.relationships.noteComfort(sim, decider, struggler);
        // v1.8.12 W6 (R13): sitting with someone is a moral act the
        // decider carries lightly and the struggler remembers warmly.
        MoralCost.record(sim, decider, MoralCost.GOOD,
                "sat with " + struggler.firstName + " when nobody else would",
                java.util.List.of(struggler));
        sim.log(now, EventLog.MORAL, decider.id, Phrasing.pickLog(sim,
                decider.firstName + " sat with " + struggler.firstName + " for a long time, though nobody expected " + Phrasing.obj(decider) + " to.",
                decider.firstName + " sat with " + struggler.firstName + " for a long time, though " + Phrasing.subj(decider) + " had every reason to walk past.",
                decider.firstName + " stayed with " + struggler.firstName + " a long while, though nobody thought " + Phrasing.subj(decider) + " would.",
                decider.firstName + " sat beside " + struggler.firstName + " for a long time, though the camp expected " + Phrasing.obj(decider) + " to keep walking.",
                decider.firstName + " sat with " + struggler.firstName + " for a long time, and nobody said a word about it, then or later."));
    }

    /** The decider walks past: the struggler slides a little further, and
     *  both of them remember it. */
    private static void walkPast(Sim sim, Person decider, Person struggler) {
        long now = sim.elapsedMinutes;
        struggler.mind.willToLive = Mind.clamp(struggler.mind.willToLive - 1);
        struggler.changeAffinity(decider.id, -3);
        struggler.changeTrust(decider.id, -2);
        decider.mind.mood = Mind.clamp(decider.mind.mood - 2);
        decider.mind.remember("I walked past " + struggler.firstName + " today when they needed someone. I told myself it wasn't my problem.");
        // v1.4 integration: being walked past is a slight the struggler
        // remembers episodically (a conflict memory, at half resentment
        // weight — not a full betrayal, but it counts against the next
        // time the decider needs help). rememberEvent mirrors into the
        // plain list, so no separate remember() for the struggler.
        struggler.mind.rememberEvent(decider.firstName + " saw me sitting alone and kept walking.",
                Memory.CONFLICT, 45, now, decider.id);
        sim.log(now, EventLog.MORAL, decider.id,
                decider.firstName + " saw " + struggler.firstName + " sitting alone and kept walking.");
        // v1.8.12 W6 (R13): walking past is a moral act — guilt in the
        // decider, trust lost with the one left sitting alone.
        MoralCost.record(sim, decider, MoralCost.BAD,
                "walked past " + struggler.firstName + " when they needed someone",
                java.util.List.of(struggler));
    }
}
