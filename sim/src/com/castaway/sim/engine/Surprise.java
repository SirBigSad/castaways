package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.List;

/**
 * Surprise / out-of-character acts (v1.4 consciousness).
 *
 * <p>People do things "out of character" for reasons the log shows,
 * because the reason is real to them: the most selfish person shares,
 * the bravest freezes, the quiet one comforts a rival, the impatient
 * one waits, the fearful one volunteers. Each act is rare, reasoned and
 * logged in plain language with the person's own words for why — and
 * each one has real consequences (food changes hands, comfort lands,
 * the fire gets tended).
 *
 * <p>One hook only: {@link Agent#decide} calls {@link #maybeAct} at the
 * marked insertion point (`// v1.4 surprise hook`), after the
 * giving-up / withdrawal / childbirth / exhaustion gates and before the
 * needs chain. Returning true means the surprise overrode the normal
 * decision. All randomness flows through {@link Sim#dreamRng}, the v1.4
 * consciousness stream.
 */
public final class Surprise {

    private Surprise() {}

    /** Chance per decision point that an out-of-character act fires.
     *  Decisions come every hour or two per person, so this is roughly
     *  one surprise a day across the whole camp — rare, not routine. */
    private static final double SURPRISE_CHANCE = 0.006;

    private static final String SHARES = "shares";
    private static final String FREEZES = "freezes";
    private static final String COMFORTS_RIVAL = "comforts-rival";
    private static final String WAITS = "waits";
    private static final String VOLUNTEERS = "volunteers";

    /** Maybe override this person's next decision with a reasoned,
     *  out-of-character act. Returns true when it acted. */
    public static boolean maybeAct(Sim sim, Person p) {
        if (!p.alive || Realism.small(p)) return false;
        if (!sim.dreamRng.chance(SURPRISE_CHANCE)) return false;
        List<String> kinds = new ArrayList<>();
        List<Integer> weights = new ArrayList<>();
        if (selfishSharesApplies(sim, p)) { kinds.add(SHARES); weights.add(3); }
        if (braveFreezesApplies(sim, p)) { kinds.add(FREEZES); weights.add(1); }
        if (comfortsRivalApplies(sim, p) != null) { kinds.add(COMFORTS_RIVAL); weights.add(3); }
        if (impatientWaitsApplies(sim, p)) { kinds.add(WAITS); weights.add(2); }
        if (fearfulVolunteersApplies(sim, p)) { kinds.add(VOLUNTEERS); weights.add(2); }
        if (kinds.isEmpty()) return false;
        int total = 0;
        for (int w : weights) total += w;
        int roll = sim.dreamRng.nextInt(total);
        String kind = kinds.get(0);
        for (int i = 0; i < kinds.size(); i++) {
            roll -= weights.get(i);
            if (roll < 0) { kind = kinds.get(i); break; }
        }
        switch (kind) {
            case SHARES: return doSelfishShares(sim, p);
            case FREEZES: return doBraveFreezes(sim, p);
            case COMFORTS_RIVAL: return doComfortsRival(sim, p, comfortsRivalApplies(sim, p));
            case WAITS: return doImpatientWaits(sim, p);
            case VOLUNTEERS: return doFearfulVolunteers(sim, p);
            default: return false;
        }
    }

    // ------------------------------------------------------------ applicability

    /** The least generous person, food scarce, someone much hungrier. */
    private static boolean selfishSharesApplies(Sim sim, Person p) {
        if (p.mind.agreeableness >= 50) return false;
        if (sim.island.totalMeals(sim.elapsedMinutes) <= 0 && sim.island.salvageMealsLeft <= 0) return false;
        return hungrierOther(sim, p) != null;
    }

    /** Someone who is normally steady and unafraid. */
    private static boolean braveFreezesApplies(Sim sim, Person p) {
        return p.mind.neuroticism <= 40 && p.mind.conscientiousness >= 60 && p.mind.fear < 40;
    }

    /** A disliked person who is withdrawing or grieving, at the same place. */
    private static Person comfortsRivalApplies(Sim sim, Person p) {
        if (p.mind.extraversion >= 55) return null;
        for (Person q : sim.people) {
            if (!q.alive || q.id == p.id || Realism.small(q)) continue;
            if (q.location != p.location) continue;
            if (p.affinityTo(q.id) > -10) continue;
            if (q.mind.isWithdrawing() || q.mind.grief > 60) return q;
        }
        return null;
    }

    /** The impatient one, with a fire that needs tending. */
    private static boolean impatientWaitsApplies(Sim sim, Person p) {
        return p.mind.conscientiousness < 50 && sim.island.fireLit && sim.island.fireFuel < 60;
    }

    /** The fearful one, in daylight, with somewhere to go. */
    private static boolean fearfulVolunteersApplies(Sim sim, Person p) {
        return p.mind.neuroticism >= 60 && !sim.isNight()
                && (sim.hasUndiscoveredPlace() || sim.island.wildlife(Types.Wildlife.PIGS) > 2);
    }

    /** The hungriest other living adult, if one is much hungrier than p. */
    private static Person hungrierOther(Sim sim, Person p) {
        Person worst = null;
        for (Person q : sim.people) {
            if (!q.alive || q.id == p.id || Realism.small(q)) continue;
            if (q.body.hunger < p.body.hunger - 20) {
                if (worst == null || q.body.hunger < worst.body.hunger) worst = q;
            }
        }
        return worst;
    }

    // ------------------------------------------------------------------- acts

    /** The selfish person shares their meal with someone hungrier. */
    private static boolean doSelfishShares(Sim sim, Person p) {
        Person other = hungrierOther(sim, p);
        if (other == null) return false;
        FoodItem meal = sim.takeMeal(p);
        if (meal == null && sim.island.salvageMealsLeft <= 0) return false;
        if (meal == null) {
            sim.island.salvageMealsLeft--;
        }
        other.body.hunger = Body.clamp(other.body.hunger + 40, 0, 100);
        other.lastAteMinute = sim.elapsedMinutes;
        p.changeAffinity(other.id, 3);
        other.changeAffinity(p.id, 8);
        other.changeTrust(p.id, 8);
        other.mind.willToLive = Mind.clamp(other.mind.willToLive + 2);
        other.mind.remember(p.firstName + " gave me " + Phrasing.poss(p) + " meal. I didn't expect that from " + Phrasing.obj(p) + ".");
        // v1.4 integration: the shared meal is a kindness the receiver
        // remembers episodically — the gratitude that repays it later.
        // (The giver's rememberEvent below mirrors the same words into
        // their plain list, so there is no separate remember() for them —
        // it would duplicate the line on the person page.)
        other.mind.rememberEvent(p.firstName + " gave me " + Phrasing.poss(p) + " meal when I was hungry. I did not expect that from " + Phrasing.obj(p) + ".",
                Memory.KINDNESS_RECEIVED, 70, sim.elapsedMinutes, p.id);
        p.mind.rememberEvent("I gave " + other.firstName + " my meal, and I don't know why I did it.",
                Memory.KINDNESS_GIVEN, 40, sim.elapsedMinutes, other.id);
        sim.relationships.noteKindness(sim, p, other, 10);
        sim.log(sim.elapsedMinutes, EventLog.SOCIAL, p.id,
                p.firstName + ", who never shares anything, handed " + Phrasing.poss(p) + " meal to " + other.firstName
                + ". \"I don't know why I did that,\" " + Phrasing.subj(p) + " said. \"It just felt wrong to eat while " + Phrasing.subj(other) + " was shaking.\"");
        return true;
    }

    /** The bravest person freezes — and says so, out loud. */
    private static boolean doBraveFreezes(Sim sim, Person p) {
        p.mind.fear = Mind.clamp(p.mind.fear + 10);
        start(sim, p, Types.Activity.REST, 60, "sits by the fire, shaken.");
        p.mind.remember("I froze today. Me. I still don't know why.");
        sim.log(sim.elapsedMinutes, EventLog.SOCIAL, p.id,
                p.firstName + " stood at the tree line for a long time and then came back to camp. "
                + "\"I couldn't make my feet move,\" " + Phrasing.subj(p) + " said. \"Me. Of all people.\"");
        return true;
    }

    /** The quiet one sits with a rival nobody else will go near. */
    private static boolean doComfortsRival(Sim sim, Person p, Person rival) {
        if (rival == null) return false;
        start(sim, p, Types.Activity.COMFORT, 60, "sits with " + rival.firstName + ".");
        p.activityTargetId = rival.id;
        p.mind.remember("I sat with " + rival.firstName + " today. I don't even like " + Phrasing.obj(rival) + ". But nobody should sit alone like that.");
        sim.log(sim.elapsedMinutes, EventLog.SOCIAL, p.id,
                p.firstName + " sat down beside " + rival.firstName + " — the last person anyone expected " + Phrasing.obj(p) + " to go near. "
                + "\"I don't even like you,\" " + Phrasing.subj(p) + " said. \"But nobody should sit alone like that.\"");
        return true;
    }

    /** The impatient one waits by the fire and tends it, properly. */
    private static boolean doImpatientWaits(Sim sim, Person p) {
        start(sim, p, Types.Activity.TEND_FIRE, 45, "tends the fire, patiently.");
        // v1.4 integration: waiting is the event Tyler's "acting now vs.
        // waiting" conflict tracks.
        sim.relationships.noteConflictEvent(sim, p, "waited");
        p.mind.remember("I waited by the fire today and watched it catch. It felt fine. That surprised me.");
        sim.log(sim.elapsedMinutes, EventLog.SOCIAL, p.id,
                p.firstName + " — who never waits for anything — sat by the fire and tended it, patiently, for the better part of an hour. "
                + "\"I don't know,\" " + Phrasing.subj(p) + " said when someone stared. \"It felt fine.\"");
        return true;
    }

    /** The fearful one walks into the jungle anyway. */
    private static boolean doFearfulVolunteers(Sim sim, Person p) {
        boolean explore = sim.hasUndiscoveredPlace() && sim.dreamRng.chance(0.5);
        start(sim, p, explore ? Types.Activity.EXPLORE : Types.Activity.FORAGE, explore ? 120 : 90,
                explore ? "explores the island." : "looks for food in the jungle.");
        p.mind.remember("I was scared of the jungle and I went in anyway. Someone had to.");
        sim.log(sim.elapsedMinutes, EventLog.SOCIAL, p.id,
                p.firstName + " went into the jungle alone, though everyone knows how much it frightens " + Phrasing.obj(p) + ". "
                + "\"I'm scared,\" " + Phrasing.subj(p) + " said, before they went. \"I'm going anyway. Someone has to.\"");
        return true;
    }

    /** Mirror of Agent.startActivity (private there): set the activity
     *  fields directly — same shape, same defaults. */
    private static void start(Sim sim, Person p, Types.Activity a, int minutes, String detail) {
        p.activity = a;
        p.activityMinutesLeft = minutes;
        p.activityElapsed = 0;
        p.activityTargetId = -1;
        p.activityDetail = detail;
    }
}
