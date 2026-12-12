package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.List;

/**
 * v1.8.12 W6 (research R5, gossip half): reputation spreads without
 * direct observation — this is how ten strangers become a society,
 * not 45 independent dyads. When A witnesses B doing something worth
 * remembering, A may tell C, and C gets a weaker, possibly distorted
 * copy in C's pair with B: the trust shift is halved, and the itemised
 * entry is marked "heard from A".
 *
 * <p>Distortion (store RNG, 15%): the copy is exaggerated (weight
 * ×1.5) or, rarely, the valence flips — C hears it the wrong way
 * round. The log line always names the teller, the subject and the
 * listener, so the reader can trace the rumour back to its source —
 * and spot when it went wrong.
 *
 * <p>Called hourly per person from {@code Sim.hourlyPerson} (the
 * spread-through-the-day path). Gated: teller and listener awake, in
 * the same place, not at sea; one gossip per camp-day at most (the
 * store's {@code lastGossipMinute}); only entries that are actually
 * worth retelling (weight ≥ 40, not already gossiped about by this
 * teller to this listener — tracked by the entry text in the
 * listener's items).
 */
public final class Gossip {

    private Gossip() {}

    /** Per-person chance per hour that a gossip starts (while the
     *  gates hold). Rare by design: rumours should be occasional. */
    private static final double GOSSIP_CHANCE_PER_HOUR = 0.02;
    /** Chance the retold copy is distorted (exaggerated or flipped). */
    private static final double DISTORTION_CHANCE = 0.15;
    /** The weaker copy: half the weight, half the trust shift. */
    private static final double GOSSIP_STRENGTH = 0.5;
    /** Gossip entries stay on the record this many days. */
    private static final int GOSSIP_EXPIRY_DAYS = 7;
    /** Camp-wide cooldown between gossips (sim-minutes). */
    static final long GOSSIP_COOLDOWN_MINUTES = Sim.DAY_MINUTES;

    /** Maybe start a gossip from this person, right now. */
    public static void maybeGossip(Sim sim, Person teller) {
        if (sim == null || teller == null || !teller.alive || Realism.small(teller)) return;
        if (teller.activity == Types.Activity.SLEEP) return;
        if (Escape.isAway(sim, teller.id)) return;
        if (sim.elapsedMinutes - sim.relationships.lastGossipMinute < GOSSIP_COOLDOWN_MINUTES) return;
        if (!sim.relationships.rng.chance(GOSSIP_CHANCE_PER_HOUR)) return;
        // What does the teller know that is worth retelling? Their
        // heaviest fresh itemised entry about someone else.
        RelEntry item = null;
        Relationship aboutRel = null;
        Person about = null;
        List<Relationship> pairs = sim.relationships.pairsFor(sim, teller);
        for (Relationship rel : pairs) {
            Person b = sim.getPerson(rel.bId);
            if (b == null || !b.alive || b.id == teller.id) continue;
            for (RelEntry e : rel.items) {
                if (e.weight < 40 || RelEntry.GOSSIP.equals(e.kind)) continue;
                if (item == null || e.weight > item.weight) {
                    item = e;
                    aboutRel = rel;
                    about = b;
                }
            }
        }
        if (item == null || about == null || aboutRel == null) return;
        // Who is here to hear it? Awake, same place, not the subject.
        List<Person> listeners = new ArrayList<>();
        for (Person q : sim.people) {
            if (!q.alive || Realism.small(q) || q.id == teller.id || q.id == about.id) continue;
            if (q.activity == Types.Activity.SLEEP) continue;
            if (q.location != teller.location) continue;
            if (Escape.isAway(sim, q.id)) continue;
            listeners.add(q);
        }
        if (listeners.isEmpty()) return;
        Person listener = listeners.get(sim.relationships.rng.nextInt(listeners.size()));
        passOn(sim, teller, listener, about, item);
    }

    /** The retelling itself: a weaker, possibly distorted copy lands
     *  in the listener's pair with the subject. */
    static void passOn(Sim sim, Person teller, Person listener, Person about, RelEntry item) {
        sim.relationships.lastGossipMinute = sim.elapsedMinutes;
        boolean distorted = sim.relationships.rng.chance(DISTORTION_CHANCE);
        boolean flipped = distorted && sim.relationships.rng.chance(0.3);
        double weight = item.weight * GOSSIP_STRENGTH * (distorted && !flipped ? 1.5 : 1.0);
        weight = Mind.clamp(weight);
        // The trust shift the copy carries: half the original's, with
        // the sign from the item's kind (flipped when distorted wrong).
        double shift = trustShiftFor(item) * GOSSIP_STRENGTH;
        if (flipped) shift = -shift;
        Relationship listenerRel = sim.relationships.relationship(sim, listener, about);
        listenerRel.trust = Relationship.clamp(listenerRel.trust + shift);
        if (shift < 0) listenerRel.resentment = Relationship.clamp(listenerRel.resentment - shift * 0.5);
        else listenerRel.gratitude = Relationship.clamp(listenerRel.gratitude + shift * 0.5);
        sim.relationships.noteItem(sim, listener, about, RelEntry.GOSSIP, item.text,
                weight, GOSSIP_EXPIRY_DAYS, teller.firstName);
        listenerRel.lastInteractionMinute = sim.elapsedMinutes;
        // The line names teller, listener and subject, so the rumour
        // is traceable — and a distorted one is spottable against the
        // true record. pickLog: the frame retires its base for 7 days.
        // v2.0: gossip says what was said. Before, the log read "Maya
        // told Frank about Marcus." and nothing more; the deed itself was
        // already on record, so the line now carries it, in the teller's
        // words (and notes when the telling has drifted from the truth).
        String gist = item.text == null ? "" : item.text.trim();
        if (gist.endsWith(".")) gist = gist.substring(0, gist.length() - 1);
        String they = teller.female ? "she" : "he", them = teller.female ? "her" : "him";
        boolean ownDeed = gist.startsWith(teller.firstName + " ");
        if (ownDeed) {
            gist = they + gist.substring(teller.firstName.length());
            gist = gist.replace(they + " was kind to ", they + " had been looking out for ");
        }
        gist = gist.replace(" " + teller.firstName, " " + them);
        if (gist.contains(listener.firstName)) gist = gist.replace(listener.firstName, "you");
        // v2.0 grammar: a deed recorded without its subject ("took the last meal while X went hungry")
        // gets one, and "while him went hungry" becomes "while he went hungry".
        if (!ownDeed && !gist.isEmpty() && Character.isLowerCase(gist.charAt(0)) && !gist.startsWith("you ")) {
            gist = (about.id == listener.id ? "you" : about.id == teller.id ? they : about.firstName) + " " + gist;
        }
        gist = gist.replace(" while " + them + " went", " while " + they + " went");
        String line;
        if (gist.isEmpty()) {
            line = teller.firstName + " told " + listener.firstName + " about " + about.firstName + ".";
        } else {
            String drift = distorted ? (flipped ? " It was not how it happened." : " It had grown in the telling.") : "";
            line = Phrasing.pickLog(sim, sim.relationships.rng,
                    teller.firstName + " told " + listener.firstName + " that " + gist + "." + drift,
                    ownDeed ? teller.firstName + " mentioned to " + listener.firstName + " that " + gist + "." + drift
                            : teller.firstName + " passed it on to " + listener.firstName + ": \"" + Character.toUpperCase(gist.charAt(0)) + gist.substring(1) + ".\"" + drift,
                    teller.firstName + " was telling " + listener.firstName + " by the fire that " + gist + "." + drift,
                    listener.firstName + " heard from " + teller.firstName + " that " + gist.replace("you", listener.firstName) + "." + drift);
        }
        sim.log(sim.elapsedMinutes, EventLog.SOCIAL, teller.id, line);
    }

    /** The trust shift an itemised entry carries when retold: kindness
     *  and comfort lift trust, betrayal and moral failures sink it. */
    static double trustShiftFor(RelEntry item) {
        switch (item.kind) {
            case RelEntry.KINDNESS: return 6;
            case RelEntry.COMFORT: return 4;
            case RelEntry.APOLOGY: return 3;
            case RelEntry.BETRAYAL: return -10;
            case RelEntry.ARGUMENT: return -4;
            case RelEntry.MORAL: return item.text.contains("took") || item.text.contains("stole") ? -8 : 5;
            default: return 0;
        }
    }
}
