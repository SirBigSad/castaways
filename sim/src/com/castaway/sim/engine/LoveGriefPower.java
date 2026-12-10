package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Love, grief and power, deeper (v1.7, group 6): the camp's heart
 * keeps growing more complicated — courtship before partnership,
 * love that is not returned, love across a split camp, marrying again
 * after loss, and the other side of togetherness: the person who can
 * talk the whole camp round, the blame after a bad death, the cult of
 * a strong voice, and the choice between justice and revenge — and
 * forgiveness, when it comes.
 *
 * <ul>
 *   <li>Courtship: before anyone is a partner, there is noticing, a
 *       gift, and the asking — three stages, each with its own log
 *       line, and only then a partnership (the same {@code partnerId}
 *       the maturity system sets, so nothing downstream disagrees).
 *       The gift and the asking each deepen the bond, so a courtship
 *       that started warm normally ends in yes; one that cooled on
 *       the way ends kindly in "not yet". Unrequited love pines in
 *       the open: glances, a thought the person page can show, and
 *       a real cost to the lover's mood, hope and will to live.</li>
 *   <li>Cross-faction love: lovers in different factions strain both
 *       groups — the log says so, their own faction-mates cool
 *       toward them, and sometimes the factions gain a named tension
 *       over it. Remarriage: someone widowed (death) or left behind
 *       (a partner who sailed away) can court and marry again after
 *       thirty days of mourning — the log says "again", and the camp
 *       remembers the first one. A dead partner never frees the
 *       survivor in {@code Sim.die} (mourning still reads the bond),
 *       so this system treats a partnerId pointing at the dead as
 *       free once the mourning month has passed.</li>
 *   <li>Power: a person with a loud voice and real standing in camp
 *       can become the camp's demagogue — speeches that lift or sway
 *       the listeners, followers who hang on the word, and, if the
 *       following grows past four, a cult of personality in all but
 *       name. Scapegoating follows a bad death or a famine year:
 *       someone gets blamed, fairly or not, and the camp's affinity
 *       turns. A death stays blameable for thirty days (one chance a
 *       day, at most one scapegoating a month), so a single unlucky
 *       roll no longer buries the event; when DarkDeeds has an
 *       unsolved killing, suspicion falls on the suspect.</li>
 *   <li>Justice vs revenge: after a trial, the wronged person chooses
 *       — forgive (affinity mends, and the log says it was a choice)
 *       or take revenge (affinity breaks further, and the revenge is
 *       real: the offender's best tool ends up broken in the sea,
 *       or, owning no tool, they are shunned instead). Exile and
 *       return: when Customs lets someone back in from the cliffs,
 *       this system marks the return — a ceremony of a kind, and the
 *       slow work of being forgiven — once per return, even when
 *       two people come back the same day.</li>
 *   <li>All randomness flows through the dedicated {@code loveRng}
 *       stream ({@link Sim#loveRng}), never {@code sim.rng} — love
 *       never re-rolls the world's luck. All text goes through
 *       {@link Phrasing} variant pools and {@link Sim#log}, so the
 *       uniqueness guard applies. State lives on
 *       {@link Sim#loveGriefPower} and persists in JSON with tolerant
 *       defaults — a v1.6.2 save loads with no courtships, no
 *       demagogue and no scores to settle.</li>
 * </ul>
 *
 * <p>Called once a day from {@link Sim#daily()} (hook line marked
 * {@code // v1.7 love/grief/power:}).
 */
public final class LoveGriefPower {

    /** Days a widowed or left-behind person mourns before courting again. */
    private static final long WIDOW_GRACE_DAYS = 30;
    /** Days after a death during which the camp may still blame someone for it. */
    private static final long BLAME_WINDOW_DAYS = 30;
    /** Days between scapegoatings, at most. */
    private static final long SCAPEGOAT_COOLDOWN_DAYS = 30;
    /** Demagogue score (extraversion + leadership + standing) needed to be the camp's voice. */
    private static final double DEMAGOGUE_THRESHOLD = 105;
    /** A challenger must beat the sitting demagogue by this much to displace them. */
    private static final double DEMAGOGUE_HYSTERESIS = 5;
    /** Followers (affinity >= 50 to the demagogue) that make a cult of personality. */
    private static final int CULT_FOLLOWERS = 4;

    /** One courtship: two people, a stage, a start. */
    public static final class Courtship {
        public int aId;
        public int bId;
        /** Stage: 1 noticed, 2 a gift, 3 the asking (then partnership). */
        public int stage = 1;
        public long startedMinute;
        /** True when either of them was married before (a remarriage). */
        public boolean remarriage;

        public Map<String, Object> toJson() {
            Map<String, Object> m = new HashMap<>();
            m.put("a", aId);
            m.put("b", bId);
            m.put("stage", stage);
            m.put("started", startedMinute);
            m.put("remarriage", remarriage);
            return m;
        }

        public static Courtship fromJson(Map<String, Object> m) {
            Courtship c = new Courtship();
            c.aId = Json.integer(m, "a", -1);
            c.bId = Json.integer(m, "b", -1);
            c.stage = Json.integer(m, "stage", 1);
            c.startedMinute = Json.lng(m, "started", 0);
            c.remarriage = Json.bool(m, "remarriage", false);
            return c;
        }
    }

    /** Courtships in progress, oldest first. */
    public final List<Courtship> courtships = new ArrayList<>();
    /** Unrequited loves: lover person id -> beloved person id. */
    public final Map<Integer, Integer> unrequited = new HashMap<>();
    /** Id of the camp's demagogue (-1 = none yet). */
    public int demagogueId = -1;
    /** Id of the demagogue a cult of personality has already been named for (-1 = none). */
    public int cultDemagogueId = -1;
    /** Most followers any demagogue has held at once (for the front line). */
    public int maxFollowers;
    /** Sim minute of the last death a scapegoating was blamed for. */
    public long lastBlamedDeathMinute = -1;
    /** Sim minute of the last scapegoating. */
    public long lastScapegoatMinute = -100000;
    /** Famine years already seen (a new one opens a blame window). */
    public int famineYearsSeen;
    /** False on an old save: sync famineYearsSeen silently on the first tick. */
    public boolean famineSynced = true;
    /** Sim minute until which a famine year may still draw blame (-1 = none open). */
    public long famineBlameUntilMinute = -1;
    /** Exile returns already marked, as "personId:exileMinute" keys (one per return). */
    public final Set<String> returnsMarked = new HashSet<>();
    /** False on an old save whose returns were never marked: seed silently on the first tick. */
    public boolean returnsSeeded = true;
    /** People who have remarried on the island (person ids, for the person page). */
    public final Set<Integer> remarriedIds = new HashSet<>();
    /** Trials a justice choice has already been made for (accuser-accused-opened keys). */
    public final Set<String> justiceDecided = new HashSet<>();

    // ------------------------------------------------------------ counters (diagnostic, persisted)
    public int courtshipsStarted;
    public int courtshipsCompleted;
    public int remarriages;
    public int unrequitedLoves;
    public int speeches;
    public int cults;
    public int cultSpeeches;
    public int scapegoatings;
    public int forgiven;
    public int revenges;
    public int crossFactionLoves;
    public int crossFactionTensions;
    public int exileReturnsMarked;

    // ------------------------------------------------------------ daily tick

    /** Daily love, grief and power. */
    public void tickDaily(Sim sim) {
        tickCourtships(sim);
        maybeUnrequited(sim);
        maybeCrossFactionLove(sim);
        maybeDemagogue(sim);
        maybeScapegoat(sim);
        maybeJustice(sim);
        markExileReturns(sim);
    }

    private static String pairKey(int a, int b) {
        return Math.min(a, b) + "-" + Math.max(a, b);
    }

    private Courtship findCourtship(int a, int b) {
        String key = pairKey(a, b);
        for (Courtship c : courtships) {
            if (pairKey(c.aId, c.bId).equals(key)) return c;
        }
        return null;
    }

    /** The living partner, or null when this person has none. */
    private static Person livingPartner(Sim sim, Person p) {
        if (p == null || p.partnerId < 0) return null;
        Person partner = sim.getPerson(p.partnerId);
        return (partner != null && partner.alive) ? partner : null;
    }

    /**
     * True when this person may start a NEW courtship: unpartnered, or
     * widowed / left behind and past the mourning month. A dead partner
     * never frees the survivor in {@link Sim#die} — mourning still reads
     * the bond — so the stale partnerId is honoured here instead of
     * cleared anywhere else.
     */
    private static boolean freeToCourt(Sim sim, Person p) {
        if (p == null || livingPartner(sim, p) != null) return false;
        if (p.partnerId < 0) return true;
        Person partner = sim.getPerson(p.partnerId);
        if (partner == null) return true;
        long since = partner.departed ? partner.departedMinute : partner.deathMinute;
        if (since < 0) return true;
        return sim.elapsedMinutes - since >= WIDOW_GRACE_DAYS * Sim.DAY_MINUTES;
    }

    /** True when this person's partnerId points at someone living who is not {@code exceptId}. */
    private static boolean takenByLiving(Sim sim, Person p, int exceptId) {
        if (p == null || p.partnerId < 0 || p.partnerId == exceptId) return false;
        Person partner = sim.getPerson(p.partnerId);
        return partner != null && partner.alive;
    }

    /** Mean affinity the living adults hold toward this person (their standing in camp). */
    private static double standing(Sim sim, Person p) {
        double total = 0;
        int n = 0;
        for (Person q : sim.people) {
            if (!q.alive || q.id == p.id || !Development.isAdult(q)) continue;
            total += q.affinityTo(p.id);
            n++;
        }
        return n == 0 ? 0 : total / n;
    }

    /** How much weight this person's voice carries: loudness, leadership, and standing. */
    private static double demagogueScore(Sim sim, Person p) {
        return p.mind.extraversion + p.skill(Types.Skill.LEADERSHIP) + standing(sim, p);
    }

    private void tickCourtships(Sim sim) {
        // Start new courtships between free adults who like each other.
        List<Person> adults = new ArrayList<>();
        for (Person p : sim.people) {
            if (p.alive && Development.isAdult(p) && freeToCourt(sim, p) && !p.exiled) adults.add(p);
        }
        for (Person a : adults) {
            for (Person b : adults) {
                if (a.id >= b.id) continue;
                if (findCourtship(a.id, b.id) != null) continue;
                if (a.affinityTo(b.id) < 40 || b.affinityTo(a.id) < 40) continue;
                if (Math.abs(a.ageYears - b.ageYears) > 22) continue; // v2.0 realism (data check 2026-12-09): a 64-year-old and a 20-year-old were paired
                // v1.7.4 round-4 sleep coherence: nobody starts
                // noticing anyone in their sleep.
                if (a.activity == Types.Activity.SLEEP || b.activity == Types.Activity.SLEEP) continue;
                if (!sim.loveRng.chance(0.05)) continue;
                Courtship c = new Courtship();
                c.aId = a.id;
                c.bId = b.id;
                c.stage = 1;
                c.startedMinute = sim.elapsedMinutes;
                c.remarriage = a.married || b.married;
                courtships.add(c);
                courtshipsStarted++;
                sim.log(sim.elapsedMinutes, EventLog.SOCIAL, a.id, Phrasing.pick(sim,
                        a.firstName + " has started noticing " + b.firstName + " — properly noticing, in the way that means something.",
                        a.firstName + " and " + b.firstName + " keep ending up side by side, and neither of them is in a hurry to move.",
                        "Something has started between " + a.firstName + " and " + b.firstName + ". They have not said it yet. They do not need to."));
            }
        }
        // Advance existing courtships.
        for (Courtship c : new ArrayList<>(courtships)) {
            Person a = sim.getPerson(c.aId);
            Person b = sim.getPerson(c.bId);
            if (a == null || b == null || !a.alive || !b.alive) {
                courtships.remove(c);
                continue;
            }
            // Already together, or one of them has since taken a living
            // partner: the courtship is over. A partnerId pointing at
            // the dead does NOT end it — that is a widow courting again.
            if ((a.partnerId == b.id && b.partnerId == a.id)
                    || takenByLiving(sim, a, b.id) || takenByLiving(sim, b, a.id)) {
                courtships.remove(c);
                continue;
            }
            // v1.7.4 round-4 sleep coherence: courtship moves only
            // while both people are awake; a sleeping courtship waits.
            if (a.activity == Types.Activity.SLEEP || b.activity == Types.Activity.SLEEP) continue;
            if (!sim.loveRng.chance(0.10)) continue;
            if (c.stage == 1) {
                c.stage = 2;
                a.changeAffinity(b.id, 4);
                b.changeAffinity(a.id, 4);
                sim.relationships.noteKindness(sim, a, b, 3);
                sim.log(sim.elapsedMinutes, EventLog.SOCIAL, a.id, Phrasing.pick(sim,
                        a.firstName + " gave " + b.firstName + " a gift — a shell, smoothed and drilled, on a cord. " + b.firstName + " put it on at once.",
                        a.firstName + " left a flower where " + b.firstName + " would find it. " + b.firstName + " found it, and kept it.",
                        b.firstName + " found a carving by the fire, and knew at once who had made it. " + a.firstName + " said nothing, and smiled."));
            } else if (c.stage == 2) {
                c.stage = 3;
                a.changeAffinity(b.id, 6);
                b.changeAffinity(a.id, 6);
                sim.log(sim.elapsedMinutes, EventLog.SOCIAL, a.id, Phrasing.pick(sim,
                        a.firstName + " asked " + b.firstName + " to walk on the beach after dinner, and asked — properly, nervously — if they could be together.",
                        a.firstName + " asked " + b.firstName + " to be " + Phrasing.poss(a) + " partner, under the stars, with the sea doing the talking when the words ran out."));
            } else {
                completeCourtship(sim, c, a, b);
            }
        }
    }

    /** A courtship completes: a partnership (and, for the previously married, a remarriage). */
    private void completeCourtship(Sim sim, Courtship c, Person a, Person b) {
        courtships.remove(c);
        if (a.affinityTo(b.id) < 50 || b.affinityTo(a.id) < 50) {
            // The asking did not land: the courtship ends, kindly.
            sim.log(sim.elapsedMinutes, EventLog.SOCIAL, a.id, Phrasing.pick(sim,
                    a.firstName + " asked, and " + b.firstName + " said not yet — kindly, and honestly, and it stung anyway.",
                    b.firstName + " was not ready, and said so. " + a.firstName + " nodded, and they stayed friends, and it was harder than it looked."));
            return;
        }
        a.partnerId = b.id;
        b.partnerId = a.id;
        courtshipsCompleted++;
        a.changeAffinity(b.id, 10);
        b.changeAffinity(a.id, 10);
        sim.relationships.noteKindness(sim, a, b, 5);
        sim.relationships.noteKindness(sim, b, a, 5);
        long now = sim.elapsedMinutes;
        a.mind.rememberEvent("The day " + b.firstName + " said yes.", Memory.JOY, 85, now, b.id);
        b.mind.rememberEvent("The day " + a.firstName + " asked, and I said yes.", Memory.JOY, 85, now, a.id);
        if (c.remarriage) {
            remarriages++;
            remarriedIds.add(a.id);
            remarriedIds.add(b.id);
            // A remarriage is married at once, here — Customs only
            // marries couples who have never married, and only after
            // thirty days together, so leaving this to Customs would
            // strand it. The camp still gets the wedding in the log.
            a.married = true;
            b.married = true;
            a.weddingMinute = now;
            b.weddingMinute = now;
            sim.log(now, EventLog.SOCIAL, a.id, Phrasing.pick(sim,
                    a.firstName + " and " + b.firstName + " are married again — a second wedding, under the same sky, with the camp standing round and remembering the first ones.",
                    "They married again, " + a.firstName + " and " + b.firstName + ", and nobody pretended the ones they had lost were not there too."));
        } else {
            sim.log(now, EventLog.SOCIAL, a.id, Phrasing.pick(sim,
                    a.firstName + " and " + b.firstName + " are together now — properly together, the way the whole camp saw coming.",
                    b.firstName + " said yes, and " + a.firstName + " laughed out loud, and the camp cheered from the fire."));
        }
    }

    /** Love that is not returned: pining, in the open, and it hurts. */
    private void maybeUnrequited(Sim sim) {
        for (Person a : sim.people) {
            // v1.7.3 sleep coherence: unrequited love is registered (with
            // its pine thought and log line) only while the lover is
            // awake — a sleeping person does not pine in the log. The
            // registration simply waits for a waking hour.
            if (!a.alive || !Development.isAdult(a) || livingPartner(sim, a) != null
                    || a.activity == Types.Activity.SLEEP) continue;
            if (unrequited.containsKey(a.id)) continue;
            for (Person b : sim.people) {
                if (!b.alive || b.id == a.id || !Development.isAdult(b)) continue;
                // The lover cares deeply (30+); the beloved does not
                // return it. Two shapes: the beloved loves someone else
                // (taken, and plainly cold — below the 40 courtship bar),
                // or the beloved is free and simply never looked back
                // (below 15 — clearly cold, not merely slow). The old
                // bars (lover 50, beloved < 10) never opened in live
                // play: one-sided 50s almost never happen, and a seeded
                // +7 already cleared < 10.
                boolean takenCold = livingPartner(sim, b) != null && b.affinityTo(a.id) < 35;
                boolean freeCold = livingPartner(sim, b) == null && b.affinityTo(a.id) < 15;
                if (a.affinityTo(b.id) >= 30 && (takenCold || freeCold)) {
                    if (!sim.loveRng.chance(0.05)) continue;
                    unrequited.put(a.id, b.id);
                    unrequitedLoves++;
                    // It hurts, measurably: mood, hope and will to live
                    // all drop, and the pining is recorded in the pair
                    // texture as attraction that is not returned.
                    a.mind.mood = Mind.clamp(a.mind.mood - 3);
                    a.mind.hope = Mind.clamp(a.mind.hope - 2);
                    a.mind.willToLive = Mind.clamp(a.mind.willToLive - 1);
                    Relationship rel = sim.relationships.relationship(sim, a, b);
                    rel.attraction = Relationship.clamp(rel.attraction + 20);
                    String pineThought = Phrasing.pick(sim,
                            "I keep looking at " + b.firstName + " and " + b.firstName + " looks straight through me. I know. I still look.",
                            "I know " + b.firstName + " will never look at me that way. I catch myself hoping anyway, every single day.",
                            "I should stop watching " + b.firstName + " across the fire. I have told myself that a hundred times.");
                    Phrasing.markUsed(sim, pineThought);
                    a.mind.thoughts.add(new Thought(sim.elapsedMinutes, a.id, "attraction", pineThought, -1.0));
                    while (a.mind.thoughts.size() > 50) a.mind.thoughts.remove(0);
                    if (takenCold) {
                        sim.logIfPresent(sim.elapsedMinutes, EventLog.MIND, a.id, Phrasing.pickLogOrNull(sim,
                                a.firstName + " loves " + b.firstName + ", who loves someone else. " + a.firstName + " knows it, and carries it quietly.",
                                a.firstName + " keeps glancing at " + b.firstName + " across the fire, and then looking away very fast when " + b.firstName + " turns.",
                                a.firstName + " is in love with someone who will never love " + Phrasing.obj(a) + " back, and is trying very hard to be all right about it."));
                    } else {
                        sim.logIfPresent(sim.elapsedMinutes, EventLog.MIND, a.id, Phrasing.pickLogOrNull(sim,
                                a.firstName + " loves " + b.firstName + ", who has never once looked at " + Phrasing.obj(a) + " that way. " + a.firstName + " knows it, and carries it quietly.",
                                a.firstName + " keeps hoping " + b.firstName + " will notice, and " + b.firstName + " never does. It is the hoping that hurts most.",
                                a.firstName + " is in love with " + b.firstName + ", and " + b.firstName + " does not know — or does not want to know. Either way, it is not returned."));
                    }
                    break;
                }
            }
        }
        // Pining goes on hurting a little while it lasts, and ends when
        // the lover finds a partner, the beloved leaves, or the lover
        // gets over it.
        List<Integer> done = new ArrayList<>();
        for (Map.Entry<Integer, Integer> e : unrequited.entrySet()) {
            Person lover = sim.getPerson(e.getKey());
            Person beloved = sim.getPerson(e.getValue());
            if (lover == null || beloved == null || !lover.alive || !beloved.alive
                    || livingPartner(sim, lover) != null) {
                done.add(e.getKey());
                continue;
            }
            if (lover.affinityTo(beloved.id) < 25) {
                done.add(e.getKey());
                sim.logIfPresent(sim.elapsedMinutes, EventLog.MIND, lover.id, Phrasing.pickLogOrNull(sim,
                        lover.firstName + " has stopped watching " + beloved.firstName + " across the fire. It took a while, and it still aches sometimes, but it is over.",
                        lover.firstName + " does not look at " + beloved.firstName + " that way any more. The feeling went quietly, the way it came."));
                continue;
            }
            if (sim.loveRng.chance(0.10)) {
                lover.mind.mood = Mind.clamp(lover.mind.mood - 1);
            }
        }
        for (int id : done) unrequited.remove(id);
    }

    /** Lovers in different factions strain both groups. */
    private void maybeCrossFactionLove(Sim sim) {
        for (Person a : sim.people) {
            if (!a.alive || a.partnerId < 0) continue;
            Person b = sim.getPerson(a.partnerId);
            if (b == null || !b.alive || a.id >= b.id) continue; // each pair once
            Faction fa = factionOf(sim, a.id);
            Faction fb = factionOf(sim, b.id);
            if (fa == null || fb == null || fa == fb) continue;
            if (!sim.loveRng.chance(0.10)) continue;
            crossFactionLoves++;
            a.changeAffinity(b.id, 2);
            b.changeAffinity(a.id, 2);
            // Real tension: each lover's own faction-mates cool toward
            // the lover — loving across the line costs standing at home.
            coolFactionToward(sim, fa, a);
            coolFactionToward(sim, fb, b);
            // And sometimes the factions gain a named tension over it.
            if (!fa.tensions.containsKey(fb.id) && sim.loveRng.chance(0.25)) {
                FactionLife.noteTension(sim, a, b,
                        "One of theirs is in love with one of ours, and nobody on either side is comfortable with it.");
                if (fa.tensions.containsKey(fb.id)) crossFactionTensions++;
            }
            sim.log(sim.elapsedMinutes, EventLog.SOCIAL, a.id, Phrasing.pick(sim,
                    a.firstName + " and " + b.firstName + " are together, and in different factions — and both factions are pretending not to notice how awkward that is.",
                    "Love across the factions: " + a.firstName + " of " + fa.name + " and " + b.firstName + " of " + fb.name + ". The camp is choosing sides, and the lovers are not.",
                    a.firstName + " was seen leaving " + fa.name + "'s fire to sit with " + b.firstName + " at " + fb.name + "'s. Somebody muttered about loyalty."));
        }
    }

    /** Every living member of this faction cools a little toward the lover in it. */
    private static void coolFactionToward(Sim sim, Faction f, Person lover) {
        for (int id : f.memberIds) {
            if (id == lover.id) continue;
            Person mate = sim.getPerson(id);
            if (mate != null && mate.alive) mate.changeAffinity(lover.id, -1);
        }
    }

    private static Faction factionOf(Sim sim, int personId) {
        for (Faction f : sim.factions) {
            if (f.active && f.memberIds.contains(personId)) return f;
        }
        return null;
    }

    /** The demagogue: a loud voice with real standing becomes the camp's voice. */
    private void maybeDemagogue(Sim sim) {
        int aliveAdults = 0;
        for (Person p : sim.people) {
            if (p.alive && Development.isAdult(p)) aliveAdults++;
        }
        if (aliveAdults < 4) {
            if (demagogueId >= 0) demagogueId = -1;
            return;
        }
        Person best = null;
        double bestScore = 0;
        for (Person p : sim.people) {
            if (!p.alive || !Development.isAdult(p) || p.exiled) continue;
            double score = demagogueScore(sim, p);
            if (score > bestScore) { bestScore = score; best = p; }
        }
        Person incumbent = demagogueId >= 0 ? sim.getPerson(demagogueId) : null;
        double incumbentScore = (incumbent != null && incumbent.alive)
                ? demagogueScore(sim, incumbent) : -1000;
        if (best == null || bestScore < DEMAGOGUE_THRESHOLD) {
            // No voice carries the camp right now.
            // v1.7.4 sleep coherence: the line is only logged for
            // someone awake — the power still passes silently.
            if (incumbent != null && incumbent.alive && incumbentScore < DEMAGOGUE_THRESHOLD
                    && incumbent.activity != Types.Activity.SLEEP) {
                sim.log(sim.elapsedMinutes, EventLog.SOCIAL, incumbent.id, Phrasing.pick(sim,
                        "Nobody is really listening to " + incumbent.firstName + " any more. The camp has gone quiet in a different way.",
                        incumbent.firstName + " still talks, but the camp has stopped turning to listen. Whatever that was, it has passed."));
            }
            demagogueId = -1;
            return;
        }
        if (demagogueId != best.id) {
            // A challenger must clearly beat the sitting voice; falling
            // short changes nothing, and the sitting voice still speaks.
            if (incumbent == null || !incumbent.alive
                    || bestScore >= incumbentScore + DEMAGOGUE_HYSTERESIS) {
                demagogueId = best.id;
                // v1.7.4 sleep coherence: the crowning line is only
                // logged for someone awake — the power still passes.
                if (best.activity != Types.Activity.SLEEP) {
                    sim.log(sim.elapsedMinutes, EventLog.SOCIAL, best.id, Phrasing.pick(sim,
                            "When " + best.firstName + " speaks, the camp listens. It has been that way for a while now, and nobody quite decided it.",
                            best.firstName + " has become the voice of the camp — not by any vote, but because people keep turning to look when " + Phrasing.subj(best) + " starts talking."));
                }
            }
        }
        if (!sim.loveRng.chance(0.08)) return;
        speeches++;
        Person voice = sim.getPerson(demagogueId);
        if (voice == null) return;
        // v1.7.4 sleep coherence: no speech from someone asleep — the
        // voice speaks another day. The chance roll above stays in
        // draw order.
        if (voice.activity == Types.Activity.SLEEP) return;
        int followers = 0;
        for (Person p : sim.people) {
            if (!p.alive || p.id == voice.id) continue;
            if (p.affinityTo(voice.id) >= 50) followers++;
            if (p.affinityTo(voice.id) > 0) {
                p.mind.morale = Mind.clamp(p.mind.morale + 2);
                p.mind.hope = Mind.clamp(p.mind.hope + 1);
            }
        }
        if (followers > maxFollowers) maxFollowers = followers;
        if (followers >= CULT_FOLLOWERS) {
            cultSpeeches++;
            // The following deepens: followers warm further to the voice.
            for (Person p : sim.people) {
                if (p.alive && p.id != voice.id && p.affinityTo(voice.id) >= 50) {
                    p.changeAffinity(voice.id, 1);
                }
            }
            if (cultDemagogueId != voice.id) {
                cults++;
                cultDemagogueId = voice.id;
                sim.log(sim.elapsedMinutes, EventLog.SOCIAL, voice.id, Phrasing.pick(sim,
                        "It is not just listening any more. " + followers + " of them hang on everything " + voice.firstName + " says, and the rest of the camp has started to notice.",
                        voice.firstName + " does not need to ask for the camp's trust — " + followers + " of them give it without being asked. That is a cult of personality, whatever anyone calls it."));
            } else {
                sim.log(sim.elapsedMinutes, EventLog.SOCIAL, voice.id, Phrasing.pick(sim,
                        voice.firstName + " spoke by the fire this morning, and the camp nodded along — " + followers + " of them hanging on every word. Whatever " + voice.firstName + " says now, it carries.",
                        voice.firstName + " does not need to raise " + Phrasing.poss(voice) + " voice any more. The camp leans in. That is its own kind of power, and it is worth watching."));
            }
        } else {
            sim.log(sim.elapsedMinutes, EventLog.SOCIAL, voice.id, Phrasing.pick(sim,
                    voice.firstName + " spoke to the camp this morning — about keeping the fire, and keeping together — and people stood a little straighter after.",
                    voice.firstName + " talked the camp through the hard week ahead, and made it sound like something they could do."));
        }
    }

    /** After a bad death or a famine, the camp looks for someone to blame. */
    private void maybeScapegoat(Sim sim) {
        long now = sim.elapsedMinutes;
        // At most one scapegoating a month.
        if (now - lastScapegoatMinute < SCAPEGOAT_COOLDOWN_DAYS * Sim.DAY_MINUTES) return;
        boolean deathBlameable = false;
        Person dead = null;
        for (Person p : sim.people) {
            if (!p.alive && !p.departed && p.deathMinute >= 0 && p.deathMinute > lastBlamedDeathMinute) {
                dead = p;
                break;
            }
        }
        if (dead != null) {
            if (now - dead.deathMinute <= BLAME_WINDOW_DAYS * Sim.DAY_MINUTES) {
                deathBlameable = true;
            } else {
                // The window closed without blame: move on, so the same
                // death is never reconsidered.
                lastBlamedDeathMinute = dead.deathMinute;
                dead = null;
            }
        }
        // A famine year ending opens its own thirty-day blame window.
        // An old save syncs silently first: a famine year that ended
        // long before this system existed must not open a window now.
        if (!famineSynced) {
            famineYearsSeen = sim.livelihood.famineYears;
            famineSynced = true;
        }
        if (sim.livelihood.famineYears > famineYearsSeen) {
            famineYearsSeen = sim.livelihood.famineYears;
            famineBlameUntilMinute = now + BLAME_WINDOW_DAYS * Sim.DAY_MINUTES;
        }
        boolean famineBlameable = famineBlameUntilMinute >= 0 && now < famineBlameUntilMinute;
        if (!deathBlameable && !famineBlameable) return;
        // One chance a day while the window is open — the old code spent
        // its single 20% roll on the first day after the death, so a
        // failed roll buried the event forever.
        if (!sim.loveRng.chance(0.10)) return;
        Person blamed = pickBlamed(sim);
        if (blamed == null) return;
        scapegoatings++;
        lastScapegoatMinute = now;
        if (deathBlameable && dead != null) lastBlamedDeathMinute = dead.deathMinute;
        if (famineBlameable) famineBlameUntilMinute = -1;
        for (Person q : sim.people) {
            if (q.alive && q.id != blamed.id) {
                q.changeAffinity(blamed.id, -5);
                Relationship rel = sim.relationships.relationship(sim, q, blamed);
                rel.resentment = Relationship.clamp(rel.resentment + 8);
            }
        }
        blamed.mind.mood = Mind.clamp(blamed.mind.mood - 5);
        blamed.mind.hope = Mind.clamp(blamed.mind.hope - 2);
        blamed.mind.willToLive = Mind.clamp(blamed.mind.willToLive - 1);
        Person suspect = sim.darkDeeds.unsolvedSuspectId >= 0
                ? sim.getPerson(sim.darkDeeds.unsolvedSuspectId) : null;
        final Person target = blamed;
        // v1.8.2 sleep coherence: the blame lands on the target's name,
        // so a sleeping target (the night watcher, asleep till ~10:00)
        // would be a waking line on a sleeper. The blame itself stands
        // — the affinity and mood effects above already applied — but
        // the visible line waits for a day the target is awake.
        if (target.activity == Types.Activity.SLEEP) return;
        if (suspect != null && suspect.id == blamed.id) {
            Person victim = sim.darkDeeds.unsolvedVictimId >= 0
                    ? sim.getPerson(sim.darkDeeds.unsolvedVictimId) : null;
            String victimName = victim == null ? "the dead" : victim.firstName;
            sim.log(now, EventLog.SOCIAL, target.id, Phrasing.pick(sim,
                    "The talk turned, and it turned on " + target.firstName + " — the one who would not meet anyone's eye since " + victimName + " died. Nobody has proof. Nobody seems to need it.",
                    "Somebody said out loud what a few had been thinking: it was " + target.firstName + ", and " + victimName + "'s death was no accident. " + target.firstName + " heard about it before the day was out."));
        } else {
            sim.log(now, EventLog.SOCIAL, target.id, Phrasing.pick(sim,
                    "After the death, the talk turned ugly, and it turned on " + target.firstName + " — as if one person could be blamed for the island.",
                    "Somebody said it was " + target.firstName + "'s fault, and too many people nodded. " + target.firstName + " heard about it before the day was out.",
                    "The camp needed someone to blame, and it chose " + target.firstName + ". It was not fair, and it was not argued with."));
        }
    }

    /** Who the camp blames: the unsolved murder suspect when there is one, else the least liked. */
    private Person pickBlamed(Sim sim) {
        Person suspect = sim.darkDeeds.unsolvedSuspectId >= 0
                ? sim.getPerson(sim.darkDeeds.unsolvedSuspectId) : null;
        if (suspect != null && suspect.alive && Development.isAdult(suspect)) return suspect;
        Person blamed = null;
        double worstAff = 100;
        for (Person p : sim.people) {
            if (!p.alive || !Development.isAdult(p)) continue;
            double avg = 0;
            int n = 0;
            for (Person q : sim.people) {
                if (q.alive && q.id != p.id) { avg += q.affinityTo(p.id); n++; }
            }
            double mean = n == 0 ? 0 : avg / n;
            if (mean < worstAff) { worstAff = mean; blamed = p; }
        }
        return blamed;
    }

    /** After a trial, the wronged person chooses: forgive, or take revenge. */
    /** v2.0 Phase 2b — record a trial forgiveness on both directed
     *  pairs, so the Relationships web can show the repair. Display
     *  only; the resentment change itself stays in maybeJustice.
     *  Staged entry for the probe. */
    public static void recordForgiveness(Sim sim, Person wronged, Person offender) {
        if (sim == null || wronged == null || offender == null) return;
        sim.relationships.noteRepair(sim, wronged, offender, "forgiveness", wronged);
    }

    private void maybeJustice(Sim sim) {
        for (Customs.Trial t : sim.customs.trialRecord()) {
            if (t.resolvedMinute < 0) continue;
            if (sim.elapsedMinutes - t.resolvedMinute > Sim.DAY_MINUTES) continue;
            if (!"guilty".equals(t.verdict) && !"apology".equals(t.verdict)
                    && !"restitution".equals(t.verdict) && !"punishment".equals(t.verdict)) continue;
            String key = t.accuserId + "-" + t.accusedId + "-" + t.openedMinute;
            if (justiceDecided.contains(key)) continue;
            Person wronged = sim.getPerson(t.accuserId);
            Person offender = sim.getPerson(t.accusedId);
            if (wronged == null || offender == null || !wronged.alive || !offender.alive) continue;
            justiceDecided.add(key);
            if (sim.loveRng.chance(0.5)) {
                forgiven++;
                wronged.changeAffinity(offender.id, 5);
                wronged.changeTrust(offender.id, 5);
                offender.changeAffinity(wronged.id, 4);
                Relationship rel = sim.relationships.relationship(sim, wronged, offender);
                rel.resentment = Relationship.clamp(rel.resentment - 10);
                sim.relationships.noteKindness(sim, wronged, offender, 5);
                // v2.0 Phase 2b: the forgiveness is recorded, so the
                // Relationships web can show the repair.
                recordForgiveness(sim, wronged, offender);
                // v1.7.4 round-4 sleep coherence: the forgiveness stands
                // either way, but nobody forgives out loud in their sleep.
                if (wronged.activity != Types.Activity.SLEEP) {
                    sim.log(sim.elapsedMinutes, EventLog.SOCIAL, wronged.id, Phrasing.pick(sim,
                            wronged.firstName + " forgave " + offender.firstName + " — properly, out loud, where everyone could hear it. The camp breathed out.",
                            wronged.firstName + " said it was done, and meant it. " + offender.firstName + " looked like someone had handed " + Phrasing.obj(offender) + " a second chance."));
                }
            } else {
                revenges++;
                wronged.changeAffinity(offender.id, -10);
                offender.changeAffinity(wronged.id, -5);
                sim.relationships.noteArgument(sim, wronged, offender);
                // The revenge is real, not just a line: the offender's
                // best tool ends up broken in the sea. Owning no tool,
                // they are shunned instead.
                Tool bestTool = null;
                for (Tool tool : sim.island.tools) {
                    if (tool == null || tool.ownerId != offender.id) continue;
                    if (bestTool == null || tool.condition > bestTool.condition) bestTool = tool;
                }
                if (bestTool != null && bestTool.condition > 5) {
                    bestTool.condition = 5;
                    // v1.7.4 round-4 sleep coherence: the revenge stands,
                    // but nobody throws a tool in the sea in their sleep.
                    if (wronged.activity != Types.Activity.SLEEP) {
                        sim.log(sim.elapsedMinutes, EventLog.SOCIAL, wronged.id, Phrasing.pick(sim,
                                wronged.firstName + " did not forgive. " + wronged.firstName + " took " + offender.firstName + "'s best tool and threw it in the sea, where everyone could see.",
                                wronged.firstName + " chose revenge over justice, and the camp felt colder for it — two people now, where there was one argument."));
                    }
                } else {
                    if (wronged.activity != Types.Activity.SLEEP) {
                        sim.log(sim.elapsedMinutes, EventLog.SOCIAL, wronged.id, Phrasing.pick(sim,
                                wronged.firstName + " did not forgive, and would not speak to " + offender.firstName + " for days. The silence sat between them at every meal.",
                                wronged.firstName + " chose revenge over justice, and the camp felt colder for it — two people now, where there was one argument."));
                    }
                }
            }
        }
    }

    /** When Customs lets an exile back in, mark the return — once per return. */
    private void markExileReturns(Sim sim) {
        if (!returnsSeeded) {
            // An old save: returns that already happened before this
            // system existed count as marked, silently — no belated
            // lines for homecomings months old.
            for (Person p : sim.people) {
                if (p.alive && !p.exiled && p.exileMinute >= 0) {
                    returnsMarked.add(p.id + ":" + p.exileMinute);
                }
            }
            exileReturnsMarked = returnsMarked.size();
            returnsSeeded = true;
        }
        for (Person p : sim.people) {
            if (!p.alive || p.exiled || p.exileMinute < 0) continue;
            String key = p.id + ":" + p.exileMinute;
            if (returnsMarked.contains(key)) continue;
            returnsMarked.add(key);
            exileReturnsMarked++;
            for (Person q : sim.people) {
                if (q.alive && q.id != p.id) q.changeAffinity(p.id, 3);
            }
            p.mind.remember("The day I came back from the cliffs, and they let me in.");
            sim.log(sim.elapsedMinutes, EventLog.SOCIAL, p.id, Phrasing.pick(sim,
                    p.firstName + " is back in the camp for good now, and the return was marked properly — a place by the fire, and no more talk of the cliffs.",
                    "The camp took " + p.firstName + " back, and said so out loud, so there would be no doubt: the exile is over, and the person is home."));
        }
    }

    // ------------------------------------------------------------ person page

    /** Lines for a person's page (empty when nothing applies). */
    public String summary(Sim sim, Person p) {
        if (sim == null || p == null) return "";
        StringBuilder sb = new StringBuilder();
        for (Courtship c : courtships) {
            if (c.aId == p.id || c.bId == p.id) {
                Person other = sim.getPerson(c.aId == p.id ? c.bId : c.aId);
                if (other != null) {
                    sb.append("Courting ").append(other.firstName)
                            .append(c.stage == 1 ? " (noticed). " : c.stage == 2 ? " (a gift given). " : " (asked). ");
                }
            }
        }
        if (unrequited.containsKey(p.id)) {
            Person beloved = sim.getPerson(unrequited.get(p.id));
            if (beloved != null) sb.append("Loves ").append(beloved.firstName).append(", who loves someone else. ");
        }
        if (remarriedIds.contains(p.id)) {
            sb.append("Married again, after losing a first partner. ");
        } else if (p.married && p.partnerId >= 0) {
            Person partner = sim.getPerson(p.partnerId);
            if (partner != null && !partner.alive && !partner.departed) {
                sb.append("Widowed — ").append(partner.firstName).append(" died. ");
            }
        }
        if (demagogueId == p.id) sb.append("The camp listens when they speak. ");
        return sb.toString().trim();
    }

    /** Power lines for a faction page: who leads, who carries weight, demagogue influence. */
    public String factionPowerLine(Sim sim, Faction f) {
        if (sim == null || f == null) return "";
        StringBuilder sb = new StringBuilder();
        Person leader = sim.customs.leader(sim);
        if (leader != null && leader.alive && f.memberIds.contains(leader.id)) {
            sb.append(leader.firstName).append(" leads the camp's council. ");
        }
        Person weightiest = null;
        double bestScore = 0;
        for (int id : f.memberIds) {
            Person p = sim.getPerson(id);
            if (p == null || !p.alive || !Development.isAdult(p)) continue;
            double score = demagogueScore(sim, p);
            if (score > bestScore) { bestScore = score; weightiest = p; }
        }
        if (weightiest != null && bestScore >= 60) {
            sb.append(weightiest.firstName).append(" carries the most weight in this group. ");
        }
        if (demagogueId >= 0) {
            Person voice = sim.getPerson(demagogueId);
            if (voice != null && voice.alive && f.memberIds.contains(voice.id)) {
                int followers = 0;
                for (Person p : sim.people) {
                    if (p.alive && p.id != voice.id && p.affinityTo(voice.id) >= 50) followers++;
                }
                sb.append(voice.firstName).append(" is the voice of the whole camp");
                if (followers >= CULT_FOLLOWERS) {
                    sb.append(", and ").append(followers).append(" of them hang on every word. ");
                } else if (followers > 0) {
                    sb.append(", with ").append(followers).append(followers == 1 ? " follower" : " followers").append(" hanging on every word. ");
                } else {
                    sb.append(". ");
                }
            }
        }
        return sb.toString().trim();
    }

    /** Front-page line about love and power (empty when nothing yet). */
    public String frontLine(Sim sim) {
        StringBuilder sb = new StringBuilder();
        if (!courtships.isEmpty()) sb.append(courtships.size()).append(courtships.size() == 1 ? " courtship" : " courtships").append(" in progress. ");
        if (demagogueId >= 0) {
            Person d = sim.getPerson(demagogueId);
            if (d != null) sb.append(d.firstName).append(" is the voice of the camp. ");
        }
        if (cults > 0 && cultDemagogueId >= 0) {
            Person d = sim.getPerson(cultDemagogueId);
            if (d != null) sb.append("A cult of personality has grown around ").append(d.firstName).append(". ");
        }
        if (scapegoatings > 0) sb.append(scapegoatings).append(scapegoatings == 1 ? " scapegoating" : " scapegoatings").append(" so far. ");
        if (remarriages > 0) sb.append(remarriages).append(remarriages == 1 ? " remarriage" : " remarriages").append(" so far. ");
        if (forgiven > 0) sb.append(forgiven).append(" forgiven. ");
        return sb.toString().trim();
    }

    // ------------------------------------------------------------ persistence

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        List<Object> cl = new ArrayList<>();
        for (Courtship c : courtships) cl.add(c.toJson());
        m.put("courtships", cl);
        Map<String, Object> uq = new HashMap<>();
        for (Map.Entry<Integer, Integer> e : unrequited.entrySet()) uq.put(String.valueOf(e.getKey()), e.getValue());
        m.put("unrequited", uq);
        m.put("demagogueId", demagogueId);
        m.put("cultDemagogueId", cultDemagogueId);
        m.put("maxFollowers", maxFollowers);
        m.put("lastBlamedDeathMinute", lastBlamedDeathMinute);
        m.put("lastScapegoatMinute", lastScapegoatMinute);
        m.put("famineYearsSeen", famineYearsSeen);
        m.put("famineSynced", famineSynced);
        m.put("famineBlameUntilMinute", famineBlameUntilMinute);
        List<Object> rm = new ArrayList<>();
        for (String k : returnsMarked) rm.add(k);
        java.util.Collections.sort(rm, (x, y) -> String.valueOf(x).compareTo(String.valueOf(y)));
        m.put("returnsMarked", rm);
        m.put("returnsSeeded", returnsSeeded);
        List<Object> ri = new ArrayList<>();
        for (Integer id : remarriedIds) ri.add(id);
        java.util.Collections.sort(ri, (x, y) -> ((Integer) x).compareTo((Integer) y));
        m.put("remarriedIds", ri);
        List<String> jd = new ArrayList<>(justiceDecided);
        java.util.Collections.sort(jd);
        m.put("justiceDecided", new ArrayList<Object>(jd));
        m.put("courtshipsStarted", courtshipsStarted);
        m.put("courtshipsCompleted", courtshipsCompleted);
        m.put("remarriages", remarriages);
        m.put("unrequitedLoves", unrequitedLoves);
        m.put("speeches", speeches);
        m.put("cults", cults);
        m.put("cultSpeeches", cultSpeeches);
        m.put("scapegoatings", scapegoatings);
        m.put("forgiven", forgiven);
        m.put("revenges", revenges);
        m.put("crossFactionLoves", crossFactionLoves);
        m.put("crossFactionTensions", crossFactionTensions);
        m.put("exileReturnsMarked", exileReturnsMarked);
        return m;
    }

    public void fromJson(Map<String, Object> m) {
        courtships.clear();
        for (Object o : Json.list(m, "courtships")) {
            if (o instanceof Map) courtships.add(Courtship.fromJson((Map<String, Object>) o));
        }
        unrequited.clear();
        for (Map.Entry<String, Object> e : Json.obj(m, "unrequited").entrySet()) {
            try { unrequited.put(Integer.parseInt(e.getKey()), ((Number) e.getValue()).intValue()); }
            catch (Exception ignored) {}
        }
        demagogueId = Json.integer(m, "demagogueId", -1);
        cultDemagogueId = Json.integer(m, "cultDemagogueId", -1);
        maxFollowers = Json.integer(m, "maxFollowers", 0);
        lastBlamedDeathMinute = Json.lng(m, "lastBlamedDeathMinute", -1);
        lastScapegoatMinute = Json.lng(m, "lastScapegoatMinute", -100000);
        famineYearsSeen = Json.integer(m, "famineYearsSeen", 0);
        famineSynced = m.containsKey("famineYearsSeen") ? Json.bool(m, "famineSynced", true) : false;
        famineBlameUntilMinute = Json.lng(m, "famineBlameUntilMinute", -1);
        returnsMarked.clear();
        // Absent on an old save: seed silently from current returns on
        // the first tick, instead of logging belated homecomings.
        returnsSeeded = m.containsKey("returnsMarked") ? Json.bool(m, "returnsSeeded", true) : false;
        for (Object o : Json.list(m, "returnsMarked")) {
            if (o instanceof String) returnsMarked.add((String) o);
        }
        remarriedIds.clear();
        for (Object o : Json.list(m, "remarriedIds")) {
            if (o instanceof Number) remarriedIds.add(((Number) o).intValue());
        }
        justiceDecided.clear();
        for (Object o : Json.list(m, "justiceDecided")) {
            if (o instanceof String) justiceDecided.add((String) o);
        }
        courtshipsStarted = Json.integer(m, "courtshipsStarted", 0);
        courtshipsCompleted = Json.integer(m, "courtshipsCompleted", 0);
        remarriages = Json.integer(m, "remarriages", 0);
        unrequitedLoves = Json.integer(m, "unrequitedLoves", 0);
        speeches = Json.integer(m, "speeches", 0);
        cults = Json.integer(m, "cults", 0);
        cultSpeeches = Json.integer(m, "cultSpeeches", 0);
        scapegoatings = Json.integer(m, "scapegoatings", 0);
        forgiven = Json.integer(m, "forgiven", 0);
        revenges = Json.integer(m, "revenges", 0);
        crossFactionLoves = Json.integer(m, "crossFactionLoves", 0);
        crossFactionTensions = Json.integer(m, "crossFactionTensions", 0);
        exileReturnsMarked = Json.integer(m, "exileReturnsMarked", 0);
    }
}
