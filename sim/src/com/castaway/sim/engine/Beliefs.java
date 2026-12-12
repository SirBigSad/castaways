package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.List;

/**
 * v1.8.12 W6 (research R2): nightly reflection, Park et al. structure
 * without an LLM. Each person's episodic memories carry importance;
 * when the summed present weight of memories formed since the last
 * reflection passes a threshold, the person reflects — compressing
 * the most important recent memories into 1–3 durable {@link Belief}s
 * stored on their {@link Mind}. Beliefs are first-class state: they
 * bias {@link Mind#helpScore} and {@link UtilityScorer}.
 *
 * <p>Called once a day per person from {@code Sim.dailyPerson} (the
 * morning spread — the reflection compresses yesterday). The log line
 * that surfaces a new belief is awake-gated: a sleeping person forms
 * the belief silently and the line waits for no one — the state is
 * the point, the line is a courtesy.
 *
 * <p>Determinism: the only draw is the wrongness roll (1-in-4 for a
 * belief formed from a single memory), on {@code sim.mindRng} — the
 * world RNG stream is untouched.
 */
public final class Beliefs {

    private Beliefs() {}

    /** Park et al.'s reflection threshold: summed importance since the
     *  last reflection above this means something worth concluding
     *  happened. */
    public static final double REFLECTION_THRESHOLD = 150;
    /** A person holds at most this many beliefs; the weakest leaves. */
    public static final int MAX_BELIEFS = 12;
    /** Chance a belief formed from a single thin memory is wrong. */
    private static final double WRONG_CHANCE = 0.25;

    /** Reflect: compress recent important memories into beliefs.
     *  Also fades old beliefs a little — a belief nobody has fed in
     *  weeks loosens its grip. */
    public static void reflectNightly(Sim sim, Person p) {
        if (sim == null || p == null || !p.alive || Realism.small(p)) return;
        Mind m = p.mind;
        // Old beliefs fade slowly (durable, not permanent).
        for (Belief b : m.beliefs) b.strength = Mind.clamp(b.strength - 0.5);
        m.beliefs.removeIf(b -> b.strength < 5);
        // Sum the present weight of memories formed since the last
        // reflection. A quiet day sums low and nothing is concluded.
        double sum = 0;
        List<Memory> recent = new ArrayList<>();
        for (Memory mem : m.episodic) {
            if (mem.minuteFormed >= m.lastReflectionMinute) {
                sum += mem.presentWeight();
                recent.add(mem);
            }
        }
        m.lastReflectionMinute = sim.elapsedMinutes;
        if (sum < REFLECTION_THRESHOLD || recent.isEmpty()) return;
        // The most important recent memories, heaviest first.
        recent.sort((a, b) -> Double.compare(b.presentWeight(), a.presentWeight()));
        int formed = 0;
        for (Memory mem : recent) {
            if (formed >= 3) break;
            Belief b = beliefFromMemory(sim, p, mem);
            if (b == null) continue;
            // A belief already held about the same subject and kind
            // strengthens instead of duplicating.
            Belief existing = findBelief(m, b.kind, b.subjectId);
            if (existing != null) {
                existing.strength = Mind.clamp(existing.strength + b.strength * 0.5);
                existing.minuteFormed = sim.elapsedMinutes;
            } else {
                m.beliefs.add(b);
                while (m.beliefs.size() > MAX_BELIEFS) dropWeakest(m);
            }
            formed++;
            // Surface the conclusion, once, in the person's own words.
            // Awake only — a sleeping person does not think out loud.
            // v2.0: the same conclusion is spoken once, not twice in a minute in two wordings.
            String told = "belief " + p.id + " " + b.text;
            if (p.activity != Types.Activity.SLEEP && !Phrasing.usedWithin(sim, told, 3L * Sim.DAY_MINUTES)) {
                Phrasing.markUsed(sim, told);
                sim.logIfPresent(sim.elapsedMinutes, EventLog.MIND, p.id,
                        Phrasing.pickLogOrNull(sim, sim.mindRng,
                                p.firstName + " has been turning it over, and has decided: " + b.text + ".",
                                p.firstName + " keeps coming back to it. " + capFirst(b.text) + ".",
                                p.firstName + " has settled on it now: " + b.text + ".",
                                p.firstName + " has made up " + Phrasing.poss(p) + " mind. " + capFirst(b.text) + "."));
            }
        }
    }

    private static String capFirst(String s) {
        if (s == null || s.isEmpty()) return s;
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static Belief findBelief(Mind m, String kind, int subjectId) {
        for (Belief b : m.beliefs) {
            if (kind.equals(b.kind) && b.subjectId == subjectId) return b;
        }
        return null;
    }

    private static void dropWeakest(Mind m) {
        Belief weakest = null;
        for (Belief b : m.beliefs) {
            if (weakest == null || b.strength < weakest.strength) weakest = b;
        }
        if (weakest != null) m.beliefs.remove(weakest);
    }

    /** One memory becomes one belief, or null when the memory says
     *  nothing concludable (a plain recollection with no people and
     *  no strong kind). */
    static Belief beliefFromMemory(Sim sim, Person self, Memory mem) {
        long now = sim.elapsedMinutes;
        int otherId = mem.people.isEmpty() ? -1 : mem.people.get(0);
        Person other = otherId < 0 ? null : sim.getPerson(otherId);
        String otherName = other == null ? null : other.firstName;
        double strength = Mind.clamp(30 + mem.weight * 0.5);
        // Thin evidence — one memory, one witness — can be wrong.
        boolean wrong = sim.mindRng.chance(WRONG_CHANCE);
        switch (mem.kind) {
            case Memory.KINDNESS_RECEIVED:
                if (otherName == null) return null;
                return new Belief(otherName + " can be counted on",
                        Belief.TRUST, otherId, strength, now, wrong);
            case Memory.BETRAYAL:
                if (otherName == null) return null;
                return new Belief(otherName + " will look out for " + Phrasing.obj(other) + "self first",
                        Belief.DISTRUST, otherId, strength, now, wrong);
            case Memory.CONFLICT:
                if (otherName == null) return null;
                return new Belief(otherName + " and I do not get along",
                        Belief.FRICTION, otherId, strength, now, wrong);
            case Memory.FEAR:
                return new Belief("the island is dangerous, and I should be careful",
                        Belief.DANGER, -1, strength, now, wrong);
            case Memory.SURVIVAL:
            case Memory.JOY:
                return new Belief("we can make it through this",
                        Belief.HOPE, -1, strength, now, wrong);
            case Memory.LOSS:
                return new Belief("the dead are still with us, in what we do",
                        Belief.HOPE, -1, strength * 0.7, now, wrong);
            default:
                return null;
        }
    }

    /** Trust bias toward one other person from this person's beliefs,
     *  −10..+10: what they have concluded about someone moves whether
     *  they help them, on top of the memories themselves. ASYMMETRIC
     *  by design (v1.8.12 W6b fix): the positive side stays +10 — a
     *  believed-in friend is helped sooner — but the negative side is
     *  damped (DISTRUST −4, FRICTION −3). A belief that someone cannot
     *  be counted on must not veto helping them when they are
     *  struggling: Balance10 30d sat at 8.50 with the symmetric form
     *  (Kevin starved, Marcus died of injury, Daniel of dehydration —
     *  all struggling people left unhelped on helpScore), and rose to
     *  9.50 with the negative side damped (full removal scored 9.00 —
     *  the positive side earns its keep). Beliefs can be wrong (25%
     *  at formation), and a wrong veto costs a life. */
    public static double trustBias(Person self, int otherId) {
        double bias = 0;
        for (Belief b : self.mind.beliefs) {
            if (b.subjectId != otherId) continue;
            double w = b.strength / 100.0;
            if (Belief.TRUST.equals(b.kind)) bias += 10 * w;
            else if (Belief.DISTRUST.equals(b.kind)) bias -= 4 * w;
            else if (Belief.FRICTION.equals(b.kind)) bias -= 3 * w;
        }
        return Math.max(-10, Math.min(10, bias));
    }

    /** Utility multiplier for one activity from danger/hope beliefs,
     *  0.85..1.15. A person who believes the island is dangerous
     *  shies from risky work; one who believes they can make it leans
     *  into the work that gets them home. SPLIT HOPE (v1.8.12 W6b
     *  fix): MAKE_FIRE is never gated — fire is how food gets cooked,
     *  and gating it starved seed 77 outright (hopeoff/hopegate runs:
     *  5x STARVATION); the sea/raft half (WATCH_SEA, MAKE_SOS,
     *  BUILD_RAFT, TEND_SIGNAL_FIRE) stops while stores hold less
     *  than a day's food, same rule as the purpose gate — hope does
     *  not send people to watch the sea on an empty stomach (the
     *  ungated form left seed 20261127 at 5/10; the split form holds
     *  it at 10/10 with Balance10 9.25). */
    public static double activityBias(Sim sim, Person self, Types.Activity a) {
        double bias = 1.0;
        for (Belief b : self.mind.beliefs) {
            double w = b.strength / 100.0;
            if (Belief.DANGER.equals(b.kind)) {
                if (a == Types.Activity.HUNT || a == Types.Activity.EXPLORE
                        || a == Types.Activity.CLIMB || a == Types.Activity.SWIM) {
                    bias -= 0.15 * w;
                }
            } else if (Belief.HOPE.equals(b.kind)) {
                if (a == Types.Activity.MAKE_FIRE) {
                    bias += 0.15 * w;
                } else if (a == Types.Activity.BUILD_RAFT
                        || a == Types.Activity.TEND_SIGNAL_FIRE || a == Types.Activity.MAKE_SOS
                        || a == Types.Activity.WATCH_SEA) {
                    boolean fed = sim == null
                            || sim.island.totalMeals(sim.elapsedMinutes) >= sim.aliveCount();
                    if (fed) bias += 0.15 * w;
                }
            }
        }
        return Math.max(0.85, Math.min(1.15, bias));
    }
}
