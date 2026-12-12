package com.castaway.sim.engine;

import java.util.List;

/**
 * v1.8.12 W6 (research R13): moral cost as a durable, person-specific
 * memory (This War of Mine's mechanic, without its scripted dilemma
 * cards). Stealing food, hoarding, abandoning the sick, eating a
 * companion's share: each creates a moral memory in the actor (guilt)
 * and in the witnesses (trust), which decays slowly and biases future
 * sharing and cooperation. There is NO global karma meter — the cost
 * lives in specific relationships, and in the actor's own head.
 *
 * <p>Called from {@link MoralChoice}'s four outcome sites (share the
 * last meal / keep it / sit with the struggler / walk past). The
 * actor's guilt also feeds {@link Mind#helpScore} — a guilty person
 * helps more, trying to make amends — and, past 50, costs a little
 * will and mood a day until it eases.
 */
public final class MoralCost {

    private MoralCost() {}

    /** Kinds of moral act. */
    /** The actor shared something scarce, or sat with someone. */
    public static final String GOOD = "good";
    /** The actor took, hoarded, or walked past someone in need. */
    public static final String BAD = "bad";

    /** Guilt added by a bad act; guilt eased by a good one. */
    private static final double GUILT_BAD = 25;
    private static final double GUILT_GOOD = 10;
    /** Guilt decays this much per day. Slow: a bad act sits for weeks. */
    private static final double GUILT_DECAY_PER_DAY = 2;
    /** Above this guilt, the actor's will and mood slip a little daily. */
    private static final double GUILT_HEAVY_AT = 50;
    /** Trust witnesses lose (bad) or gain (good) toward the actor. */
    private static final double WITNESS_TRUST_BAD = 6;
    private static final double WITNESS_TRUST_GOOD = 3;

    /** Record a moral act: actor guilt, witness trust, episodic
     *  memories on both sides, and an itemised entry on each
     *  witness's pair with the actor (R5). {@code witnesses} are the
     *  people who saw it (usually just the other person involved);
     *  a null or empty list means nobody saw — the actor still
     *  carries it alone. */
    public static void record(Sim sim, Person actor, String kind, String text,
                              List<Person> witnesses) {
        if (sim == null || actor == null || text == null || text.isEmpty()) return;
        boolean bad = BAD.equals(kind);
        long now = sim.elapsedMinutes;
        // The actor carries it: guilt, and a regret they can retell.
        if (bad) {
            actor.mind.guilt = Mind.clamp(actor.mind.guilt + GUILT_BAD);
            actor.mind.rememberEvent(text, Memory.REGRET, 60, now,
                    witnesses == null || witnesses.isEmpty() ? new int[0]
                            : new int[]{witnesses.get(0).id});
        } else {
            actor.mind.guilt = Mind.clamp(actor.mind.guilt - GUILT_GOOD);
            actor.mind.rememberEvent(text, Memory.KINDNESS_GIVEN, 35, now,
                    witnesses == null || witnesses.isEmpty() ? new int[0]
                            : new int[]{witnesses.get(0).id});
        }
        if (witnesses == null) return;
        for (Person w : witnesses) {
            if (w == null || !w.alive || w.id == actor.id) continue;
            if (bad) {
                w.changeTrust(actor.id, -WITNESS_TRUST_BAD);
                w.changeAffinity(actor.id, -3);
                w.mind.rememberEvent(actor.firstName + " " + witnessText(text) + ".",
                        Memory.BETRAYAL, 40, now, actor.id);
            } else {
                w.changeTrust(actor.id, WITNESS_TRUST_GOOD);
                w.changeAffinity(actor.id, 2);
                w.mind.rememberEvent(actor.firstName + " " + witnessText(text) + ".",
                        Memory.KINDNESS_RECEIVED, 30, now, actor.id);
            }
            sim.relationships.noteItem(sim, w, actor, RelEntry.MORAL, text,
                    bad ? 55 : 40, bad ? 30 : 21);
            // The store's texture moves with the memory, not just the
            // flat maps: a witness's resentment/gratitude toward the
            // actor is the durable part.
            Relationship rel = sim.relationships.relationship(sim, w, actor);
            if (bad) {
                rel.resentment = Relationship.clamp(rel.resentment + 8);
                rel.trust = Relationship.clamp(rel.trust - 6);
            } else {
                rel.gratitude = Relationship.clamp(rel.gratitude + 5);
                rel.trust = Relationship.clamp(rel.trust + 3);
            }
            rel.lastInteractionMinute = now;
        }
    }

    /** Witness-side phrasing of the actor's act ("took the last meal
     *  while I went hungry"), derived from the actor-side text. The
     *  actor-side texts passed in are written in this form already;
     *  this keeps the witness memory grammatical. */
    private static String witnessText(String actorText) {
        return actorText;
    }

    /** One day passes for one person: guilt decays slowly, and heavy
     *  guilt costs a little will and mood until it eases. Called from
     *  {@code Sim.dailyPerson}. */
    public static void dailyTick(Sim sim, Person p) {
        if (sim == null || p == null || !p.alive || Realism.young(p)) return;
        Mind m = p.mind;
        if (m.guilt <= 0) return;
        m.guilt = Mind.clamp(m.guilt - GUILT_DECAY_PER_DAY);
        if (m.guilt > GUILT_HEAVY_AT) {
            m.willToLive = Mind.clamp(m.willToLive - 0.3);
            m.mood = Mind.clamp(m.mood - 1);
        }
    }
}
