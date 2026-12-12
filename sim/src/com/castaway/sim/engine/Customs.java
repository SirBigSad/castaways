package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Customs (v1.6, group 6): the rules, rituals and ownership a camp grows
 * when people have to live together for months — weddings, funeral rites
 * beyond burial, trials, exile, council and leadership, ownership, trade,
 * hoarding, and inheritance.
 *
 * <p>Design rules:
 * <ul>
 *   <li>Everything is caused, never random for its own sake: a wedding
 *       follows a real committed partnership; a trial follows a real
 *       accusation (a witnessed theft, a discovered lie, a found hoard);
 *       an exile follows a trial or a killing. Frequencies are modest —
 *       trials and exiles are rare and heavy, not everyday chaos.</li>
 *   <li>Decisions bind afterwards: a rationing decision pools excess
 *       personal stores back into the communal stores every day it is
 *       in force and lifts the sharing roll; a sharing decision moves
 *       the same roll up or down. The numbers are readable in
 *       {@link #sharingMultiplier(Sim)} and {@link #mealsPooled}.</li>
 *   <li>Nothing here makes the sim easier: a wedding lifts morale a
 *       little, a mourning period slows the mourners, an exile loses the
 *       camp a worker and may end in a lonely death.</li>
 *   <li>Ownership is real state, not flavour: tools already carry
 *       {@code ownerId}; structures gain one here; taking another
 *       person's tool without asking is theft and goes through
 *       {@link DarkDeeds} (see {@code noteOwnershipTheft}); things are
 *       given, lent (with a return date), disputed, and inherited.</li>
 *   <li>All randomness flows through {@code sim.rng}. State lives on
 *       {@link Sim#customs} and persists in JSON with tolerant
 *       defaults, so a v1.5 save loads with no weddings, trials or
 *       customs yet — exactly as a camp that has not grown them.</li>
 * </ul>
 *
 * <p>Called once a day from {@link Sim#daily()} and once an hour from
 * {@link Sim#hourly()} (both hook lines marked {@code // v1.6 customs:}).
 * Deaths are picked up by the daily scan of {@code Sim.people} (not by
 * hooking {@code Sim.die()}), so funeral rites and inheritance need no
 * extra hook: a death in the last day that has not been processed yet
 * gets its vigil, its marker, its mourning period and its inheritance.
 */
public final class Customs {

    // ------------------------------------------------------------ trials

    /** One trial: an accusation the camp has to settle. */
    public static final class Trial {
        public int accuserId;
        public int accusedId;
        public String charge; // "theft", "lying", "hoarding", "ownership", "murder"
        public String evidence; // "strong" (witnessed) or "weak" (hearsay)
        public final List<Integer> witnessIds = new ArrayList<>();
        public long openedMinute;
        public long resolvedMinute = -1;
        public String verdict = "pending"; // apology, restitution, punishment, exile, acquitted
        public boolean falseAccusation;

        public Trial(int accuserId, int accusedId, String charge, String evidence, long openedMinute) {
            this.accuserId = accuserId;
            this.accusedId = accusedId;
            this.charge = charge == null ? "theft" : charge;
            this.evidence = evidence == null ? "weak" : evidence;
            this.openedMinute = openedMinute;
        }

        public Map<String, Object> toJson() {
            Map<String, Object> m = new HashMap<>();
            m.put("accuser", accuserId);
            m.put("accused", accusedId);
            m.put("charge", charge);
            m.put("evidence", evidence);
            List<Object> w = new ArrayList<>();
            for (int id : witnessIds) w.add(id);
            m.put("witnesses", w);
            m.put("opened", openedMinute);
            m.put("resolved", resolvedMinute);
            m.put("verdict", verdict);
            m.put("false", falseAccusation);
            return m;
        }

        public static Trial fromJson(Map<String, Object> m) {
            Trial t = new Trial(Json.integer(m, "accuser", -1), Json.integer(m, "accused", -1),
                    Json.str(m, "charge", "theft"), Json.str(m, "evidence", "weak"),
                    Json.lng(m, "opened", 0));
            for (Object o : Json.list(m, "witnesses")) {
                if (o instanceof Number) t.witnessIds.add(((Number) o).intValue());
            }
            t.resolvedMinute = Json.lng(m, "resolved", -1);
            t.verdict = Json.str(m, "verdict", "pending");
            t.falseAccusation = Json.bool(m, "false", false);
            return t;
        }
    }

    // ------------------------------------------------------------ counters (diagnostic, persisted)

    public int weddings;
    public int vigils;
    public int markersPlaced;
    public int anniversaries;
    public int trials;
    public int trialsGuilty;
    public int trialsAcquitted;
    public int trialsFalseAccusation;
    public int exiles;
    public int exileReturns;
    public int exileDeaths;
    public int councils;
    public int councilDecisions;
    public int ownershipClaims;
    public int ownershipGifts;
    public int ownershipLends;
    public int ownershipDisputes;
    public int trades;
    public int debtsRepaid;
    public int hoardsFound;
    public int inheritances;
    public int willsMade;
    public int mealsPooled; // meals pooled back to communal stores under rationing
    public int griefComforts; // memory-driven comforts that fired on grief/mourning, not withdrawal
    public int countSuppliesEvents;

    // ------------------------------------------------------------ state

    /** Camp leader, by person id (-1 = none chosen yet). */
    public int leaderId = -1;
    /** Sim minute of the last council. */
    public long lastCouncilMinute = -100000;
    /** Rationing in force until this minute (-1 = not in force). */
    public long rationingUntilMinute = -1;
    /** Sharing rule: 0 = none, 1 = generous, -1 = everyone for themselves. */
    public int sharingRule;
    /** Sharing rule in force until this minute (-1 = not in force). */
    public long sharingRuleUntilMinute = -1;

    /** Pair key "low>high" -> minute the pair was first seen as mutual partners. */
    private final Map<String, Long> togetherSince = new HashMap<>();
    /** Person id -> minute their mourning period ends. */
    private final Map<Integer, Long> mourningUntil = new HashMap<>();
    /** Dead person id -> minute their funeral rites were held. */
    private final Map<Integer, Long> ritesDone = new HashMap<>();
    /** Dead person id -> minute their belongings were distributed. */
    private final Map<Integer, Long> inheritanceDone = new HashMap<>();
    /** Dead person id -> last anniversary year remembered. */
    private final Map<Integer, Long> anniversaryYears = new HashMap<>();
    /** Dead person ids with a marker stone. */
    private final List<Integer> markerDeadIds = new ArrayList<>();
    /** Person id -> named heir id (what they said should happen to their things). */
    private final Map<Integer, Integer> wills = new HashMap<>();
    /** Exiled person id -> reason ("theft", "murder", "hoarding", ...). */
    private final Map<Integer, String> exileReasons = new HashMap<>();
    /** Exiles deferred because the person was pregnant when the
     *  sentence was passed: person id -> reason. Applied at the
     *  birth (see Sim.resolveBirth). Persisted like exileReasons. */
    private final Map<Integer, String> deferredExileReasons = new HashMap<>();
    /** Trials opened and not yet resolved, plus resolved ones kept for the record. */
    private final List<Trial> trialRecord = new ArrayList<>();
    /** Accused id -> minute of their last trial (30-day cooldown per accused). */
    private final Map<Integer, Long> lastTrialMinute = new HashMap<>();

    public Customs() {}

    // ------------------------------------------------------------ hourly

    /** Once per sim-hour from {@link Sim#hourly()}. Light work only:
     *  lent tools coming due, and parents thinking of the children they
     *  left behind (the "thought-of-kids" conflict event, which had no
     *  call site before v1.6). */
    public static void hourly(Sim sim) {
        Customs c = sim.customs;
        long now = sim.elapsedMinutes;
        // Lent tools come back when their day is up.
        for (Tool t : new ArrayList<>(sim.island.tools)) {
            if (t.lentToId >= 0 && t.lentUntilMinute >= 0 && now >= t.lentUntilMinute) {
                Person borrower = sim.getPerson(t.lentToId);
                Person owner = sim.getPerson(t.ownerId);
                t.lentToId = -1;
                t.lentUntilMinute = -1;
                if (borrower != null && owner != null && borrower.alive && owner.alive) {
                    // v1.7.4 round-3 sleep coherence: the tool still comes
                    // back on time, but a sleeping borrower does not hand
                    // it over out loud in the log.
                    if (borrower.activity != Types.Activity.SLEEP) {
                        sim.log(now, EventLog.SOCIAL, borrower.id,
                                borrower.firstName + " gave the " + toolName(t) + " back to " + owner.firstName + ".");
                    }
                }
            }
        }
        // A parent thinks of the children back home. Rosa has two — and
        // she is the only one: the fact is childrenBackHome, not a high
        // family trait. v1.8.2 facts (Pedro): the old gate (family over
        // 70) let Hannah, pregnant with her first, think of "their
        // children back home" — children she does not have.
        for (Person p : sim.alivePeople()) {
            if (Realism.young(p)) continue;
            if (p.childrenBackHome <= 0) continue;
            if (!sim.rng.chance(0.004)) continue;
            // v1.7.3 sleep coherence: the chance roll above stays in
            // draw order; a sleeping parent does not think of home
            // out loud in the log (dreams cover sleep).
            if (p.activity == Types.Activity.SLEEP) continue;
            sim.relationships.noteConflictEvent(sim, p, "thought-of-kids");
            // v1.8.12 W8 (uniqueness TIER 1): one fixed base — two parents
            // can think of their children within the same week. Withhold
            // the repeat; the conflict event itself is still recorded.
            String kidsLine = p.firstName + " thought of " + Phrasing.poss(p) + " children back home, and went quiet for a while.";
            if (!Phrasing.baseUsed(sim, kidsLine)) sim.log(now, EventLog.MIND, p.id, kidsLine);
        }
        // v1.8.12 W5 (deep gap 7): songs and dances are evening things,
        // but FaithArt.tickDaily only runs in the morning spread — so a
        // song decided in the morning waits here, in the hourly hook,
        // until nightfall before it is sung (see FaithArt.eveningTick).
        sim.faithArt.eveningTick(sim);
    }

    // ------------------------------------------------------------ daily

    /** Once per sim-day from {@link Sim#daily()}. Order is fixed, so
     *  the RNG draw order (and therefore determinism) is stable. */
    public static void daily(Sim sim) {
        Customs c = sim.customs;
        c.processDeaths(sim);
        c.upkeepExiles(sim);
        c.maybeWedding(sim);
        c.resolveTrials(sim);
        c.maybeCouncil(sim);
        c.maybeTrade(sim);
        // v1.8.12 W8: countSupplies moved to its own late-morning
        // dispatch slot (Sim.dispatchDaytimeSystems slot 13) — see
        // countSuppliesDaily below. It no longer shares the council's
        // minute.
        c.ownershipDaily(sim);
        c.rationingDaily(sim);
        c.maybeNameHeir(sim);
        c.mourningEffects(sim);
        c.anniversaries(sim);
    }

    // ------------------------------------------------------------ weddings

    /** A committed couple may choose to marry: a ceremony the camp
     *  witnesses, vows in their own words, a feast if food allows, a
     *  memory for everyone present, and a real social effect. */
    private void maybeWedding(Sim sim) {
        long now = sim.elapsedMinutes;
        List<Person> adults = aliveAdults(sim);
        if (adults.size() < 4) return;
        for (Person a : adults) {
            if (a.partnerId < 0 || a.married) continue;
            Person b = sim.getPerson(a.partnerId);
            if (b == null || !b.alive || Realism.young(b) || b.married) continue;
            if (b.partnerId != a.id) continue; // must be mutual
            if (a.id > b.id) continue; // one check per couple, lower id leads
            String key = pairKey(a.id, b.id);
            Long since = togetherSince.get(key);
            if (since == null) { togetherSince.put(key, now); continue; }
            if (now - since < 30L * Sim.DAY_MINUTES) continue; // time together first
            if (Math.min(a.affinityTo(b.id), b.affinityTo(a.id)) < 55) continue;
            if (Math.min(a.trustTo(b.id), b.trustTo(a.id)) < 25) continue;
            if (a.body.hunger < 40 || b.body.hunger < 40) continue;
            if (a.mind.isWithdrawing() || b.mind.isWithdrawing()) continue;
            // v1.7.4 round-3 sleep coherence: nobody gets married in
            // their sleep; the couple tries again tomorrow.
            if (a.activity == Types.Activity.SLEEP || b.activity == Types.Activity.SLEEP) continue;
            if (!sim.rng.chance(0.03)) continue;
            marry(sim, a, b);
            return; // one wedding a day, at most
        }
    }

    private void marry(Sim sim, Person a, Person b) {
        long now = sim.elapsedMinutes;
        a.married = true;
        b.married = true;
        a.weddingMinute = now;
        b.weddingMinute = now;
        weddings++;
        // Vows, in their own words — plain, first-person, never explicit.
        String vowA = pickVow(sim, a, b);
        String vowB = pickVow(sim, b, a);
        sim.log(now, EventLog.SOCIAL, a.id,
                a.firstName + " and " + b.firstName + " were married today, with the whole camp standing round. "
                + a.firstName + " said, \"" + vowA + "\" " + b.firstName + " said, \"" + vowB + "\"");
        // A feast, if the stores can spare it.
        if (sim.island.totalMeals(now) >= 6) {
            takeMeals(sim, 3);
            sim.log(now, EventLog.SOCIAL, -1,
                    "They feasted after — the best meal the camp could put together, eaten slowly, with laughter.");
        }
        // The bond deepens; the camp lifts.
        a.changeAffinity(b.id, 10);
        b.changeAffinity(a.id, 10);
        a.changeTrust(b.id, 8);
        b.changeTrust(a.id, 8);
        a.mind.willToLive = Mind.clamp(a.mind.willToLive + 3);
        b.mind.willToLive = Mind.clamp(b.mind.willToLive + 3);
        a.mind.hope = Mind.clamp(a.mind.hope + 3);
        b.mind.hope = Mind.clamp(b.mind.hope + 3);
        a.mind.rememberEvent("The day " + b.firstName + " and I were married on the island.",
                Memory.JOY, 85, now, b.id);
        b.mind.rememberEvent("The day " + a.firstName + " and I were married on the island.",
                Memory.JOY, 85, now, a.id);
        sim.relationships.noteKindness(sim, a, b, 10);
        for (Person p : sim.alivePeople()) {
            if (p.id == a.id || p.id == b.id || Realism.young(p)) continue;
            p.mind.morale = Mind.clamp(p.mind.morale + 5);
            p.mind.hope = Mind.clamp(p.mind.hope + 3);
            p.mind.remember("The day " + a.firstName + " and " + b.firstName + " were married.");
            p.changeAffinity(a.id, 2);
            p.changeAffinity(b.id, 2);
            if (sim.rng.chance(0.25) && p.activity != Types.Activity.SLEEP) {
                // v1.7.4 round-3 sleep coherence: a sleeping witness
                // still keeps the memory, but does not watch out loud.
                sim.log(now, EventLog.SOCIAL, p.id,
                        p.firstName + " watched the wedding and smiled, and then went quiet for a while, thinking of home.");
            }
        }
        sim.log(now, EventLog.SOCIAL, -1,
                "For one evening, at least, the island felt less like a place they were stuck and more like a place they lived.");
    }

    private static String pickVow(Sim sim, Person speaker, Person other) {
        String[] vows = {
            "I choose you. Not because this is easy, but because you make it bearable.",
            "I don't have a ring and I don't have a home to offer you. I have myself, and that is yours.",
            "Whatever happens out here, I will face it next to you.",
            "You are the best thing that has happened to me since the boat went down, and I am not letting go of that.",
            "I promise to share what I have, to carry what I can, and to stay.",
            "I didn't think I would find anything worth keeping on this island. I found you."
        };
        return vows[sim.rng.nextInt(vows.length)];
    }

    // ------------------------------------------------------------ funeral rites

    /** Deaths in the last day get their rites: a vigil, words spoken
     *  for the dead, a marker stone, and a mourning period — plus their
     *  belongings are distributed (see {@link #distributeBelongings}). */
    private void processDeaths(Sim sim) {
        long now = sim.elapsedMinutes;
        for (Person dead : new ArrayList<>(sim.people)) {
            if (dead.alive || dead.deathMinute < 0) continue;
            if (now - dead.deathMinute > Sim.DAY_MINUTES) continue; // rites happen the day after
            if (ritesDone.containsKey(dead.id)) continue;
            ritesDone.put(dead.id, now);
            holdVigil(sim, dead);
            speakForDead(sim, dead);
            placeMarker(sim, dead);
            beginMourning(sim, dead);
            distributeBelongings(sim, dead);
        }
    }

    private void holdVigil(Sim sim, Person dead) {
        long now = sim.elapsedMinutes;
        List<Person> alive = aliveAdults(sim);
        if (alive.isEmpty()) return;
        vigils++;
        StringBuilder names = new StringBuilder();
        int shown = 0;
        for (Person p : alive) {
            if (shown >= 3) break;
            if (shown > 0) names.append(shown == alive.size() - 1 || shown == 2 ? " and " : ", ");
            names.append(p.firstName);
            shown++;
        }
        sim.log(now, EventLog.SOCIAL, dead.id,
                "They kept vigil by " + dead.firstName + "'s grave through the night — "
                + names + " sitting with the dead, saying nothing much, just staying.");
        for (Person p : alive) {
            p.mind.remember("The night we kept vigil for " + dead.firstName + ".");
            p.mind.grief = Mind.clamp(p.mind.grief + 3);
        }
    }

    private void speakForDead(Sim sim, Person dead) {
        Person speaker = closestLiving(sim, dead);
        if (speaker == null) return;
        String[] words = {
            "\"" + dead.firstName + " mattered. I want that said properly, not just thought. They mattered.\"",
            "\"I didn't say half the things I meant to say to " + dead.firstName + ". So I'll say one now: thank you.\"",
            "\"" + dead.firstName + " was braver than they ever knew. I hope they knew it, at the end.\"",
            "\"We will remember " + dead.firstName + ". Not just today — every day we are still here.\"",
            "\"" + dead.firstName + " kept us going more than they knew. We owe it to them to keep going now.\""
        };
        sim.log(sim.elapsedMinutes, EventLog.SOCIAL, speaker.id,
                speaker.firstName + " spoke for " + dead.firstName + " at the grave. " + words[sim.rng.nextInt(words.length)]);
        speaker.mind.rememberEvent("The words I spoke for " + dead.firstName + ".",
                Memory.LOSS, 60, sim.elapsedMinutes, dead.id);
    }

    private void placeMarker(Sim sim, Person dead) {
        if (markerDeadIds.contains(dead.id)) return;
        markerDeadIds.add(dead.id);
        markersPlaced++;
        String[] markers = {
            "a cairn of stones, with " + dead.firstName + "'s name scratched into the largest one",
            "a driftwood post at the head of the grave, with " + dead.firstName + "'s name carved into it",
            "a ring of white shells round the grave, so nobody walks over it by mistake"
        };
        sim.log(sim.elapsedMinutes, EventLog.SOCIAL, dead.id,
                "They marked " + dead.firstName + "'s grave with " + markers[sim.rng.nextInt(markers.length)] + ".");
    }

    /** The people closest to the dead mourn for a week: they eat less
     *  and move slower (see {@link #mourningEffects}). */
    private void beginMourning(Sim sim, Person dead) {
        long now = sim.elapsedMinutes;
        for (Person p : sim.alivePeople()) {
            if (Realism.young(p)) continue;
            if (closeness(p, dead) < 20) continue;
            mourningUntil.put(p.id, now + 7L * Sim.DAY_MINUTES);
            p.mind.grief = Mind.clamp(p.mind.grief + 8);
        }
    }

    /** Mourning has real behaviour effects: the mourners eat less and
     *  their energy runs low, so work goes slower while they grieve. */
    private void mourningEffects(Sim sim) {
        long now = sim.elapsedMinutes;
        for (Map.Entry<Integer, Long> e : new HashMap<>(mourningUntil).entrySet()) {
            Person p = sim.getPerson(e.getKey());
            if (p == null || !p.alive) { mourningUntil.remove(e.getKey()); continue; }
            if (now >= e.getValue()) { mourningUntil.remove(e.getKey()); continue; }
            p.body.energy = Body.clamp(p.body.energy - 5, 0, 100);
            p.body.hunger = Body.clamp(p.body.hunger - 3, 0, 100);
        }
    }

    /** True while this person is inside a mourning period (widens the
     *  memory-driven comfort trigger in {@link Sim#hourly()}). */
    public boolean isMourning(Person p) {
        Long until = mourningUntil.get(p.id);
        return until != null;
    }

    /** Death anniversaries (ties to {@link Calendar#daily}): the
     *  closest living person goes back to the grave and speaks.
     *  v1.6 integration: this used to log its own anniversary line too,
     *  but Calendar.daily already logs one ("put a shell on their
     *  grave") for the same dead person on the same day — two lines for
     *  one anniversary, and LifeCycleProbe part D counts exactly one.
     *  One anniversary, one line: Calendar owns the log line; Customs
     *  owns the human part (the closest living person grieves and
     *  remembers). */
    private void anniversaries(Sim sim) {
        int day = sim.dayNumber();
        for (Person dead : sim.people) {
            if (dead.alive || dead.deathMinute < 0) continue;
            int deathDay = (int) (dead.deathMinute / Sim.DAY_MINUTES);
            int since = day - deathDay;
            if (since <= 0 || since % 365 != 0) continue;
            int years = since / 365;
            if (anniversaryYears.getOrDefault(dead.id, -1L) == years) continue;
            anniversaryYears.put(dead.id, (long) years);
            anniversaries++;
            Person speaker = closestLiving(sim, dead);
            if (speaker == null) continue;
            speaker.mind.grief = Mind.clamp(speaker.mind.grief + 5);
            speaker.mind.remember("The anniversary of " + dead.firstName + "'s death.");
        }
    }

    // ------------------------------------------------------------ trials

    /**
     * Open a trial: accuser, accused, witnesses, and a charge. Called
     * from the natural sites — a witnessed theft ({@link DarkDeeds}), a
     * discovered lie that blamed someone, a hoard found by counting
     * supplies. At most one pending trial, and no accused faces a trial
     * more than once in 30 days. Evidence is "strong" when someone saw
     * it happen, "weak" when it is hearsay.
     */
    public static void maybeOpenTrial(Sim sim, Person accuser, Person accused, String charge, String evidence) {
        if (accuser == null || accused == null || !accuser.alive || !accused.alive) return;
        if (accuser.id == accused.id) return;
        Customs c = sim.customs;
        long now = sim.elapsedMinutes;
        for (Trial t : c.trialRecord) {
            if ("pending".equals(t.verdict)) return; // one trial at a time
        }
        if (now - c.lastTrialMinute.getOrDefault(accused.id, -100000L) < 30L * Sim.DAY_MINUTES) return;
        Trial trial = new Trial(accuser.id, accused.id, charge, evidence, now);
        for (Person p : sim.alivePeople()) {
            if (Realism.young(p) || p.id == accuser.id || p.id == accused.id) continue;
            if (p.location == accuser.location && trial.witnessIds.size() < 3) trial.witnessIds.add(p.id);
        }
        c.trialRecord.add(trial);
        c.lastTrialMinute.put(accused.id, now);
        c.trials++;
        // v1.8.8: the accuser must be awake to accuse anyone in
        // front of the camp. The trial itself, the memory and the
        // stress land regardless; only the line waits.
        if (accuser.activity != Types.Activity.SLEEP) {
            sim.log(now, EventLog.SOCIAL, accuser.id,
                    accuser.firstName + " has accused " + accused.firstName + " of " + chargeWord(charge)
                    + ", in front of everyone. The camp will sit down together tomorrow and decide what is true.");
        }
        accuser.mind.remember("Accusing " + accused.firstName + " of " + chargeWord(charge) + ".");
        accused.mind.stress = Mind.clamp(accused.mind.stress + 15);
    }

    private static String chargeWord(String charge) {
        switch (charge) {
            case "lying": return "lying about the stores";
            case "hoarding": return "keeping more than their share";
            case "ownership": return "taking what was not theirs";
            case "murder": return "murder";
            default: return "stealing food";
        }
    }

    /** Trials resolve a day after they open: the leader — whoever
     *  holds standing and leadership — decides, and the camp lives
     *  with it. Weak evidence can go wrong: the charge may be false. */
    private void resolveTrials(Sim sim) {
        long now = sim.elapsedMinutes;
        for (Trial t : new ArrayList<>(trialRecord)) {
            if (!"pending".equals(t.verdict)) continue;
            if (now - t.openedMinute < Sim.DAY_MINUTES) continue;
            // v1.7.4 round-4 sleep coherence: a trial is not decided
            // while the accused — or the leader who must speak for the
            // camp — sleeps. It stays pending and resolves tomorrow.
            // (A dead accused is resolved at once, below, so a stale
            // SLEEP on a corpse can never wedge the trial queue.)
            Person accused = sim.getPerson(t.accusedId);
            Person decider = leader(sim);
            if (accused != null && accused.alive && accused.activity == Types.Activity.SLEEP) continue;
            if (decider != null && decider.alive && decider.activity == Types.Activity.SLEEP) continue;
            resolveTrial(sim, t);
            // v1.9 lawForCharge hook (G3): the moment a trial resolves,
            // cite the law it was judged under — one line, citing only
            // laws that already exist. Verdicts and outcomes are
            // untouched; with no laws written this is a no-op, and the
            // citedTrialKeys guard keeps a trial from ever being cited
            // twice (Civilization.citeTrials skips it the next morning).
            sim.civilization.citeTrial(sim, t);
        }
    }

    private void resolveTrial(Sim sim, Trial t) {
        long now = sim.elapsedMinutes;
        Person accuser = sim.getPerson(t.accuserId);
        Person accused = sim.getPerson(t.accusedId);
        Person decider = leader(sim);
        t.resolvedMinute = now;
        if (accuser == null || accused == null || !accused.alive) {
            t.verdict = "acquitted";
            trialsAcquitted++;
            return;
        }
        // A weak charge can be false: about a third of the time, the
        // accused did nothing, and the camp has to live with having
        // accused them.
        if ("weak".equals(t.evidence) && sim.rng.chance(0.35)) {
            t.verdict = "acquitted";
            t.falseAccusation = true;
            trialsAcquitted++;
            trialsFalseAccusation++;
            sim.log(now, EventLog.SOCIAL, accused.id,
                    "The camp sat down together, and it came out that " + accused.firstName
                    + " had done nothing at all. " + accuser.firstName + " had got it wrong, and everyone knew it.");
            for (Person p : sim.alivePeople()) {
                if (Realism.young(p) || p.id == accuser.id) continue;
                p.changeAffinity(accuser.id, -8);
                p.changeTrust(accuser.id, -5);
            }
            accused.changeAffinity(accuser.id, -10);
            accuser.mind.remember("Accusing " + accused.firstName + " wrongly, in front of everyone.");
            accused.mind.rememberEvent(accuser.firstName + " accused me of something I did not do.",
                    Memory.BETRAYAL, 60, now, accuser.id);
            // A false accusation can split the camp: some side with the
            // accuser, some with the accused, and the bad feeling stays.
            if (sim.rng.chance(0.30)) {
                Faction fa = Faction.of(sim, accuser);
                Faction fb = Faction.of(sim, accused);
                if (fa != null && fb != null && fa.id != fb.id) {
                    FactionLife.noteTension(sim, accuser, accused,
                            "They split over the false accusation against " + accused.firstName + ".");
                } else {
                    sim.log(now, EventLog.SOCIAL, -1,
                            "The camp is split over it — some standing by " + accuser.firstName
                            + ", some by " + accused.firstName + " — and the argument goes on after the trial is over.");
                    for (Person p : sim.alivePeople()) {
                        if (Realism.young(p) || p.id == accuser.id || p.id == accused.id) continue;
                        if (p.affinityTo(accuser.id) > p.affinityTo(accused.id)) {
                            p.changeAffinity(accused.id, -4);
                        } else {
                            p.changeAffinity(accuser.id, -4);
                        }
                    }
                }
            }
            return;
        }
        // Doubt: even a strong charge is not always certain.
        if ("strong".equals(t.evidence) && sim.rng.chance(0.10)) {
            t.verdict = "acquitted";
            trialsAcquitted++;
            sim.log(now, EventLog.SOCIAL, decider == null ? -1 : decider.id,
                    "The camp sat down together, but nobody could be sure what happened. "
                    + accused.firstName + " was let go — not cleared, exactly, just not proven.");
            return;
        }
        // Guilty: the outcome fits the charge.
        trialsGuilty++;
        String deciderName = decider == null ? "The camp" : decider.firstName;
        switch (t.charge) {
            case "murder":
                t.verdict = "exile";
                sim.log(now, EventLog.SOCIAL, accused.id,
                        deciderName + " spoke for the camp: " + accused.firstName
                        + " has killed, and there is no living with that here. They are cast out.");
                exile(sim, accused, "murder");
                break;
            case "hoarding":
                t.verdict = "restitution";
                poolExcessStore(sim, accused);
                sim.log(now, EventLog.SOCIAL, accused.id,
                        deciderName + " spoke for the camp: " + accused.firstName
                        + " will give back what they kept beyond their share, and say sorry for it.");
                apologise(sim, accused, accuser);
                break;
            case "lying":
                t.verdict = "apology";
                sim.log(now, EventLog.SOCIAL, accused.id,
                        deciderName + " spoke for the camp: " + accused.firstName
                        + " lied, and will own it. They apologised, in front of everyone.");
                apologise(sim, accused, accuser);
                accused.changeTrust(accuser.id, -8);
                break;
            case "ownership":
                t.verdict = "restitution";
                returnOwnedTools(sim, accused, accuser);
                sim.log(now, EventLog.SOCIAL, accused.id,
                        deciderName + " spoke for the camp: what " + accused.firstName
                        + " took goes back to its owner, and they will say sorry for taking it.");
                apologise(sim, accused, accuser);
                break;
            default: // theft
                int thefts = sim.darkDeeds.theftsBy(accused.id);
                if (thefts >= 2) {
                    t.verdict = "punishment";
                    double pooled = sim.planning.takePersonalMeals(accused.id, sim.planning.personalMeals(accused));
                    if (pooled > 0) addCommunalMeals(sim, pooled);
                    sim.log(now, EventLog.SOCIAL, accused.id,
                            deciderName + " spoke for the camp: " + accused.firstName
                            + " has stolen more than once. Their whole hidden store goes back to the camp, "
                            + "and they will do the camp's hardest work for a week.");
                    accused.changeAffinity(accuser.id, -10);
                    accused.changeTrust(accuser.id, -10);
                    for (Person p : sim.alivePeople()) {
                        if (p.id != accused.id && !Realism.young(p)) {
                            p.changeAffinity(accused.id, -6);
                            p.changeTrust(accused.id, -6);
                        }
                    }
                } else {
                    t.verdict = "restitution";
                    double returned = sim.planning.takePersonalMeals(accused.id, 1);
                    if (returned > 0) addCommunalMeals(sim, returned);
                    sim.log(now, EventLog.SOCIAL, accused.id,
                            deciderName + " spoke for the camp: " + accused.firstName
                            + " will give the food back, and say sorry for taking it.");
                    apologise(sim, accused, accuser);
                }
                break;
        }
    }

    private static void apologise(Sim sim, Person a, Person b) {
        if (a == null || b == null) return;
        Maturity.apologize(sim, a, b);
    }

    /** Pool everything this person holds above their reserve target. */
    private void poolExcessStore(Sim sim, Person p) {
        double have = sim.planning.personalMeals(p);
        double target = Planning.reserveTarget(sim, p);
        double excess = have - target;
        if (excess <= 0) return;
        double taken = sim.planning.takePersonalMeals(p.id, excess);
        if (taken > 0) addCommunalMeals(sim, taken);
    }

    /** Return tools taken without asking to the people they were taken
     *  from. A stolen tool carries {@code takenFromId}; restitution
     *  hands each one back to that person (see the theft site in
     *  {@link #ownershipDaily(Sim)}). */
    private static void returnOwnedTools(Sim sim, Person thief, Person victim) {
        int returned = 0;
        for (Tool t : sim.island.tools) {
            if (t.ownerId != thief.id || t.takenFromId < 0) continue;
            Person owner = sim.getPerson(t.takenFromId);
            t.ownerId = t.takenFromId;
            t.takenFromId = -1;
            t.lentToId = -1;
            returned++;
            if (owner != null) {
                sim.log(sim.elapsedMinutes, EventLog.SOCIAL, thief.id,
                        thief.firstName + " handed the " + toolName(t) + " back to " + owner.firstName + ".");
            }
        }
        if (returned == 0) {
            sim.log(sim.elapsedMinutes, EventLog.SOCIAL, thief.id,
                    thief.firstName + " handed back what they had taken, without being asked twice.");
        }
    }

    // ------------------------------------------------------------ exile

    /**
     * Cast someone out: the harshest outcome, rare and heavy. They
     * leave the camp, live alone at the cliffs, and may return, may
     * die alone, or — for a killing — may never come back. Called from
     * a trial verdict and from {@link DarkDeeds} when a killing is
     * known.
     */
    public static void exile(Sim sim, Person p, String reason) {
        if (p == null || !p.alive || p.exiled) return;
        // v2.0 violence pass: the camp never casts out a child.
        if (!Development.isAdult(p)) return;
        Customs c = sim.customs;
        long now = sim.elapsedMinutes;
        // v1.8.13 W2 (M6): the camp does not cast out an expectant
        // mother — the sentence waits until the child is born. The
        // punishment lands in full at the birth (see resolveBirth);
        // nothing is forgiven, only deferred.
        if (p.pregnant) {
            c.deferredExileReasons.put(p.id, reason == null ? "theft" : reason);
            return;
        }
        p.exiled = true;
        p.exileMinute = now;
        p.location = Types.Place.CLIFFS;
        c.exileReasons.put(p.id, reason == null ? "theft" : reason);
        c.exiles++;
        Faction f = Faction.of(sim, p);
        if (f != null) {
            f.memberIds.remove(Integer.valueOf(p.id));
            if (f.memberIds.size() < 3) {
                f.active = false;
                sim.log(now, EventLog.FACTION, -1, f.name + " has fallen apart.");
            }
        }
        // v1.8.12 W6b sleep gate: the exile is a camp event, but the
        // line is written in the subject's name — if they are asleep
        // it trips the sleep-coherence check (a sleeper cannot walk
        // away). Log it camp-level instead; the exile itself (flag,
        // location, grief to everyone below) is unchanged. Precedent:
        // RelationshipStore.noteConflictEvent writes no personal line
        // for a sleeper.
        int who = p.activity == Types.Activity.SLEEP ? -1 : p.id;
        sim.log(now, EventLog.SOCIAL, who,
                p.firstName + " has been cast out of the camp. " + Phrasing.subjCap(p)
                + " walked away up the beach toward the cliffs, with nothing but what "
                + Phrasing.subj(p) + " could carry, and nobody followed " + Phrasing.obj(p) + ".");
        for (Person q : sim.people) {
            if (!q.alive || q.id == p.id || Realism.young(q)) continue;
            q.mind.grief = Mind.clamp(q.mind.grief + 10);
            q.mind.willToLive = Mind.clamp(q.mind.willToLive - 3);
            q.mind.remember("The day " + p.firstName + " was cast out.");
            if (q.partnerId == p.id) {
                q.mind.grief = Mind.clamp(q.mind.grief + 15);
            }
        }
    }

    /** Take (and clear) a deferred exile for this person, or null
     *  when no sentence is waiting. Called from Sim.resolveBirth. */
    String takeDeferredExile(int personId) {
        return deferredExileReasons.remove(Integer.valueOf(personId));
    }

    /** Daily life apart: the exiled person finds their own food or
     *  does not, and may return, may die alone, or may be forgiven. */
    private void upkeepExiles(Sim sim) {
        long now = sim.elapsedMinutes;
        for (Person p : new ArrayList<>(sim.people)) {
            if (!p.exiled) continue;
            if (!p.alive) {
                // Died alone — by the ordinary death machinery or out here.
                if (exileReasons.containsKey(p.id)) {
                    exileReasons.remove(p.id);
                    exileDeaths++;
                    sim.log(now, EventLog.SOCIAL, p.id,
                            p.firstName + " died alone, away from the camp. Nobody was there to sit with " + Phrasing.obj(p) + ".");
                }
                continue;
            }
            // Solo survival: they find food and water for themself, or not.
            // v2.0 realism: living apart is hard, not a coin toss. An exile
            // eats as well as they can forage and fish, and there is fresh
            // water on the island for anyone who can walk to it -- thirst
            // only bites in a real dry spell. Before, a third of all days
            // went without water whatever the weather, and exiles died of
            // thirst beside a running stream.
            double eats = Math.min(0.80, 0.42 + Math.max(p.skill(Types.Skill.FORAGING),
                    p.skill(Types.Skill.FISHING)) * 0.004);
            if (p.body.overallHealth() < 50) eats -= 0.15;
            double drinks = sim.water.collectChance(sim) < 0.8 ? 0.60 : 0.92;
            if (sim.rng.chance(eats)) {
                p.body.hunger = Body.clamp(p.body.hunger + 25, 0, 100);
            } else {
                p.body.hunger = Body.clamp(p.body.hunger - 15, 0, 100);
            }
            if (sim.rng.chance(drinks)) {
                p.body.thirst = Body.clamp(p.body.thirst + 30, 0, 100);
            } else {
                p.body.thirst = Body.clamp(p.body.thirst - 15, 0, 100);
            }
            if (p.body.hunger >= 60 && p.body.thirst >= 60) {
                p.mind.willToLive = Mind.clamp(p.mind.willToLive + 1);
            } else {
                p.mind.willToLive = Mind.clamp(p.mind.willToLive - 1);
                p.mind.hope = Mind.clamp(p.mind.hope - 1);
            }
            if (p.body.hunger <= 0) {
                sim.die(p, Types.DeathCause.STARVATION, "died alone at the cliffs, away from the camp");
                continue;
            }
            if (p.body.thirst <= 0) {
                sim.die(p, Types.DeathCause.DEHYDRATION, "died alone at the cliffs, away from the camp");
                continue;
            }
            if (p.mind.willToLive < 15 && sim.rng.chance(0.10)) {
                sim.die(p, Types.DeathCause.GIVING_UP, "gave up, alone at the cliffs");
                continue;
            }
            // Return: they come back and ask to be forgiven. A killing
            // is never forgiven this way.
            String reason = exileReasons.get(p.id);
            if ("murder".equals(reason)) { askAfterYears(sim, p, now); continue; }
            if (now - p.exileMinute < 7L * Sim.DAY_MINUTES) continue;
            if (!sim.rng.chance(0.04)) continue;
            double avgAffinity = avgAffinityFromCamp(sim, p);
            if (avgAffinity < -20) continue;
            p.exiled = false;
            p.location = Types.Place.BEACH;
            exileReasons.remove(p.id);
            exileReturns++;
            sim.log(now, EventLog.SOCIAL, p.id,
                    p.firstName + " came back down from the cliffs and asked to be let back in. "
                    // v1.8.12 W5 (deep gap 6): "moved over by the fire"
                    // only when a fire is actually lit.
                    + (sim.island.fireLit
                            ? "It was a long silence, and then someone moved over by the fire, and that was that."
                            : "It was a long silence, and then someone made room on the sand, and that was that."));
            for (Person q : sim.people) {
                if (!q.alive || q.id == p.id || Realism.young(q)) continue;
                q.changeAffinity(p.id, -5);
                q.changeTrust(p.id, -3);
            }
            p.mind.remember("The day I came back from the cliffs, and they let me in.");
        }
    }

    /**
     * v2.0: a killing is not forgiven in a season, but exile was for ever,
     * which no small group manages. After three years the anger starts to
     * dull in everyone it can dull in; about once a year the exile comes
     * down and asks. The camp takes them back only if it has mostly let go
     * and nobody still hates them outright -- and the person with most
     * reason not to is the one who has to say yes.
     */
    private void askAfterYears(Sim sim, Person p, long now) {
        long days = (now - p.exileMinute) / Sim.DAY_MINUTES;
        if (days < 3 * 365) return;
        Person hardest = null;
        for (Person q : sim.people) {
            if (!Realism.inCamp(sim, q) || q.id == p.id || q.ageYears < 12) continue;
            if (q.affinityTo(p.id) < 0) q.changeAffinity(p.id, 0.02);
            if (hardest == null || q.affinityTo(p.id) < hardest.affinityTo(p.id)) hardest = q;
        }
        if (hardest == null) return;
        String key = "exile-asks-" + p.id;
        if (Phrasing.usedWithin(sim, key, 365L * Sim.DAY_MINUTES) || !sim.rng.chance(0.004)) return;
        Phrasing.markUsed(sim, key);
        String[] nw = {"Three", "Four", "Five", "Six", "Seven", "Eight", "Nine", "Ten", "Eleven", "Twelve"};
        int y = (int) (days / 365);
        String years = (y >= 3 && y <= 12 ? nw[y - 3] : "Many") + " years after the killing, ";
        boolean yes = avgAffinityFromCamp(sim, p) >= -15 && hardest.affinityTo(p.id) >= -45;
        if (!yes) {
            p.mind.willToLive = Mind.clamp(p.mind.willToLive - 5);
            sim.log(now, EventLog.SOCIAL, p.id, years + p.firstName + " came down from the cliffs, thinner and older, and stood at the edge "
                    + "of the camp. " + hardest.firstName + " would not have it. " + p.firstName + " went back up without a word.");
            return;
        }
        p.exiled = false;
        p.location = Types.Place.BEACH;
        exileReasons.remove(p.id);
        exileReturns++;
        sim.log(now, EventLog.MILESTONE, p.id, years + p.firstName + " came down from the cliffs, thinner and older, and stood at the edge "
                + "of the camp. Nobody spoke for a long time. Then " + hardest.firstName + ", who had the most reason not to, said "
                + Phrasing.subj(p) + " could stay.");
        for (Person q : sim.people) {
            if (q.alive && q.ageYears >= 6) q.mind.remember("The day " + p.firstName + " was let back into the camp.");
        }
    }

    private static double avgAffinityFromCamp(Sim sim, Person p) {
        double total = 0;
        int n = 0;
        for (Person q : sim.people) {
            if (!q.alive || q.id == p.id || Realism.young(q)) continue;
            total += q.affinityTo(p.id);
            n++;
        }
        return n == 0 ? 0 : total / n;
    }

    // ------------------------------------------------------------ council

    /** The camp meets: a real event, decisions by voice. Who speaks and
     *  who is heard rides on leadership skill and standing; a leader
     *  can be challenged and replaced; decisions bind afterwards. */
    private void maybeCouncil(Sim sim) {
        long now = sim.elapsedMinutes;
        List<Person> adults = aliveAdults(sim);
        if (adults.size() < 4) return;
        // v1.8.12 W5 (deep gap 6): no council before day 2 — ten
        // strangers who crawled ashore do not hold a chaired council
        // with an agenda ten minutes after landfall.
        if (now < 2L * Sim.DAY_MINUTES) return;
        if (now - lastCouncilMinute < 7L * Sim.DAY_MINUTES) return;
        boolean trialWaiting = false;
        for (Trial t : trialRecord) if ("pending".equals(t.verdict)) trialWaiting = true;
        if (!trialWaiting && !sim.rng.chance(0.15)) return;
        lastCouncilMinute = now;
        councils++;
        // Who speaks: the three with the most standing (affinity others
        // hold toward them, plus leadership skill). The rest are passed
        // over — and being passed over stings (the "ignored" conflict event).
        List<Person> byStanding = new ArrayList<>(adults);
        byStanding.sort((x, y) -> Double.compare(standing(sim, y), standing(sim, x)));
        List<Person> speakers = new ArrayList<>();
        for (int i = 0; i < Math.min(3, byStanding.size()); i++) speakers.add(byStanding.get(i));
        int ignored = 0;
        Person chairLeader = leader(sim);
        for (Person p : adults) {
            if (speakers.contains(p)) continue;
            if (standing(sim, p) < medianStanding(sim, adults) && ignored < 2 && sim.rng.chance(0.5)) {
                // v1.7.3 sleep coherence: the chance roll above stays
                // in draw order; someone asleep (sick, sleeping in)
                // was not at the council to be talked over.
                if (p.activity == Types.Activity.SLEEP) continue;
                sim.relationships.noteConflictEvent(sim, p, "ignored");
                if (chairLeader != null) p.changeAffinity(chairLeader.id, -2);
                ignored++;
                sim.log(now, EventLog.SOCIAL, p.id,
                        p.firstName + " tried to speak at the council, and was talked over. "
                        + Phrasing.subjCap(p) + " went quiet after that.");
            }
        }
        // The speakers are praised when they speak well.
        for (Person s : speakers) {
            if (sim.rng.chance(0.5)) sim.relationships.noteConflictEvent(sim, s, "praised");
        }
        Person chair = speakers.isEmpty() ? null : speakers.get(0);
        String chairName = chair == null ? "Nobody chaired it" : chair.firstName + " chaired it";
        // v1.8.12 W5 (deep gap 6): the council only sits "by the fire"
        // when a fire is actually lit — the first fire comes days after
        // the first council could meet.
        String gathering = sim.island.fireLit
                ? "sat down together by the fire"
                : "sat down together on the sand";
        // The agenda: food first, then how the camp shares, then leadership.
        if (sim.island.totalMeals(now) < 15 && rationingUntilMinute < now) {
            rationingUntilMinute = now + 14L * Sim.DAY_MINUTES;
            councilDecisions++;
            sim.log(now, EventLog.SOCIAL, -1,
                    "The camp " + gathering + " — " + chairName + ", and everyone had their say. "
                    + "They agreed to ration the food: one share each, and anything set aside beyond what a person needs goes back to the camp.");
            for (Person p : adults) {
                p.mind.remember("The council where we agreed to ration the food.");
            }
            return;
        }
        if (sharingRuleUntilMinute < now) {
            int generous = 0;
            int selfReliant = 0;
            for (Person p : adults) {
                if (p.mind.personality.family > 60 || p.mind.personality.faith > 60) generous++;
                else if (p.mind.personality.loyalty < 40) selfReliant++;
                else generous++;
            }
            sharingRule = generous >= selfReliant ? 1 : -1;
            sharingRuleUntilMinute = now + 14L * Sim.DAY_MINUTES;
            councilDecisions++;
            sim.log(now, EventLog.SOCIAL, -1,
                    "The camp " + gathering + " — " + chairName + ", and everyone had their say. "
                    + (sharingRule == 1
                            ? "They agreed: what anyone finds, they share. Nobody eats while someone else goes hungry."
                            : "They agreed: everyone looks after their own share first. What you find is yours to keep."));
            return;
        }
        // Leadership: the chair holds it unless challenged.
        Person current = leader(sim);
        Person challenger = null;
        for (Person p : adults) {
            if (current != null && p.id == current.id) continue;
            if (current == null || p.skill(Types.Skill.LEADERSHIP) > current.skill(Types.Skill.LEADERSHIP) + 15
                    || standing(sim, p) > standing(sim, current) + 20) {
                if (challenger == null || standing(sim, p) > standing(sim, challenger)) challenger = p;
            }
        }
        if (current == null) {
            leaderId = chair == null ? -1 : chair.id;
            councilDecisions++;
            sim.log(now, EventLog.SOCIAL, -1,
                    "The camp " + gathering + " — " + chairName + ", and everyone had their say. "
                    + "They agreed " + (chair == null ? "someone" : chair.firstName)
                    + " should be the one to speak for the camp when a decision has to be made.");
            return;
        }
        if (challenger != null && sim.rng.chance(0.5)) {
            int forChallenger = 0;
            int forCurrent = 0;
            for (Person p : adults) {
                if (p.id == current.id || p.id == challenger.id) continue;
                if (p.affinityTo(challenger.id) > p.affinityTo(current.id)) forChallenger++;
                else forCurrent++;
            }
            councilDecisions++;
            if (forChallenger > forCurrent) {
                leaderId = challenger.id;
                sim.log(now, EventLog.SOCIAL, -1,
                        "The camp " + gathering + " — " + chairName + ", and everyone had their say. "
                        + challenger.firstName + " challenged " + current.firstName
                        + " for the say in things, and the camp chose " + challenger.firstName + ".");
                current.changeAffinity(challenger.id, -8);
                challenger.changeAffinity(current.id, -5);
            } else {
                sim.log(now, EventLog.SOCIAL, -1,
                        "The camp " + gathering + " — " + chairName + ", and everyone had their say. "
                        + challenger.firstName + " challenged " + current.firstName
                        + ", and the camp kept " + current.firstName + " in the say.");
                challenger.changeAffinity(current.id, -4);
            }
            return;
        }
        sim.log(now, EventLog.SOCIAL, -1,
                "The camp " + gathering + " — " + chairName + ", and everyone had their say. "
                + "Nothing was decided that needed deciding, and that was a kind of decision in itself.");
    }

    /** The leader: the chosen one while they live, else the adult with
     *  the most leadership skill. */
    public Person leader(Sim sim) {
        Person chosen = leaderId >= 0 ? sim.getPerson(leaderId) : null;
        if (chosen != null && chosen.alive && !chosen.exiled) return chosen;
        Person best = null;
        double bestSkill = -1;
        for (Person p : sim.alivePeople()) {
            if (Realism.young(p) || p.exiled) continue;
            if (p.skill(Types.Skill.LEADERSHIP) > bestSkill) {
                bestSkill = p.skill(Types.Skill.LEADERSHIP);
                best = p;
            }
        }
        return best;
    }

    /** Standing: how much the living camp thinks of this person. */
    private static double standing(Sim sim, Person p) {
        double total = 0;
        for (Person q : sim.people) {
            if (!q.alive || q.id == p.id || Realism.young(q)) continue;
            total += q.affinityTo(p.id);
        }
        return total + p.skill(Types.Skill.LEADERSHIP) * 0.5;
    }

    private static double medianStanding(Sim sim, List<Person> adults) {
        List<Double> vals = new ArrayList<>();
        for (Person p : adults) vals.add(standing(sim, p));
        vals.sort(Double::compareTo);
        if (vals.isEmpty()) return 0;
        return vals.get(vals.size() / 2);
    }

    /** Multiplier on the sharing roll in {@code Agent.resolveEat}:
     *  rationing shares a little more freely, a generous camp shares
     *  more, a self-reliant camp shares less. 1.0 when no decision is
     *  in force. */
    public static double sharingMultiplier(Sim sim) {
        Customs c = sim.customs;
        long now = sim.elapsedMinutes;
        if (c.rationingUntilMinute >= now) return 1.15;
        if (c.sharingRuleUntilMinute >= now) return c.sharingRule == 1 ? 1.25 : 0.75;
        return 1.0;
    }

    /** True while a rationing decision is in force. */
    public boolean isRationing(Sim sim) {
        return rationingUntilMinute >= sim.elapsedMinutes;
    }

    // ------------------------------------------------------------ trade

    /** Exchanges between people: food for work, a tool for a favour.
     *  Real effects on stores, affinity, and debt/gratitude. */
    private void maybeTrade(Sim sim) {
        long now = sim.elapsedMinutes;
        List<Person> adults = aliveAdults(sim);
        for (Person giver : adults) {
            if (giver.exiled) continue;
            // v1.7.4 round-3 sleep coherence: a sleeping giver hands
            // out no meals; the trade waits for a waking day.
            if (giver.activity == Types.Activity.SLEEP) continue;
            for (Person receiver : adults) {
                if (receiver.id == giver.id || receiver.exiled) continue;
                if (receiver.location != giver.location) continue;
                // Food for work: the giver has more than their reserve,
                // the receiver is hungry and has nothing set aside.
                double target = Planning.reserveTarget(sim, giver);
                if (sim.planning.personalMeals(giver) >= target + 1
                        && sim.planning.personalMeals(receiver) < 1
                        && receiver.body.hunger < 50
                        && sim.rng.chance(0.25)) {
                    sim.planning.takePersonalMeals(giver.id, 1);
                    sim.planning.addPersonalMeals(receiver.id, 1);
                    receiver.body.hunger = Body.clamp(receiver.body.hunger + 20, 0, 100);
                    trades++;
                    Relationship rel = sim.relationships.relationship(sim, receiver, giver);
                    rel.debt = Relationship.clamp(rel.debt + 8);
                    rel.gratitude = Relationship.clamp(rel.gratitude + 4);
                    giver.changeAffinity(receiver.id, 2);
                    receiver.changeAffinity(giver.id, 4);
                    receiver.changeTrust(giver.id, 3);
                    sim.log(now, EventLog.SOCIAL, giver.id,
                            giver.firstName + " gave " + receiver.firstName
                            + " a meal from " + Phrasing.poss(giver) + " own store, for the work " + receiver.firstName
                            + " did at the firewood pile. " + receiver.firstName + " owes " + Phrasing.obj(giver) + " one now.");
                    receiver.mind.rememberEvent(giver.firstName + " gave me a meal from " + Phrasing.poss(giver) + " own store when I was hungry.",
                            Memory.KINDNESS_RECEIVED, 45, now, giver.id);
                    continue;
                }
                // Repaying a debt: someone who owes a meal and has one to spare pays it back.
                Relationship debt = sim.relationships.relationship(sim, giver, receiver);
                if (debt.debt >= 8 && sim.planning.personalMeals(giver) >= Planning.reserveTarget(sim, giver) + 1
                        && sim.rng.chance(0.30)) {
                    sim.planning.takePersonalMeals(giver.id, 1);
                    sim.planning.addPersonalMeals(receiver.id, 1);
                    debt.repayDebt(8);
                    debtsRepaid++;
                    giver.changeAffinity(receiver.id, 3);
                    receiver.changeAffinity(giver.id, 3);
                    sim.log(now, EventLog.SOCIAL, giver.id,
                            giver.firstName + " paid back the meal they owed " + receiver.firstName + ". Square now.");
                }
            }
        }
        // A tool for a favour: lend a tool to someone at the same place
        // who has none of that kind, for a day.
        for (Person owner : adults) {
            if (owner.exiled) continue;
            // v1.7.4 round-3 sleep coherence: a sleeping owner lends
            // no tools; the favour waits for a waking day.
            if (owner.activity == Types.Activity.SLEEP) continue;
            for (Tool t : new ArrayList<>(sim.island.tools)) {
                if (t.ownerId != owner.id || t.condition <= 10 || t.lentToId >= 0) continue;
                Person borrower = null;
                for (Person p : adults) {
                    if (p.id == owner.id || p.location != owner.location) continue;
                    if (p.activity == Types.Activity.SLEEP) continue;
                    if (!hasUsableTool(sim, p, t.type)) { borrower = p; break; }
                }
                if (borrower == null || !sim.rng.chance(0.05)) continue;
                t.lentToId = borrower.id;
                t.lentUntilMinute = now + Sim.DAY_MINUTES;
                ownershipLends++;
                trades++;
                sim.relationships.noteKindness(sim, owner, borrower, 2);
                sim.log(now, EventLog.SOCIAL, owner.id,
                        owner.firstName + " lent the " + toolName(t) + " to " + borrower.firstName
                        + " for the day. \"" + borrower.firstName + " can bring it back by dark,\" " + Phrasing.subj(owner) + " said.");
                break;
            }
        }
    }

    private static boolean hasUsableTool(Sim sim, Person p, Types.ToolType type) {
        for (Tool t : sim.island.tools) {
            if (t.type == type && t.condition > 10 && (t.ownerId == p.id || t.lentToId == p.id)) return true;
        }
        return false;
    }

    // ------------------------------------------------------------ hoarding

    /**
     * Someone counts the supplies — and a quiet hoard can be found.
     * A hoard is a recorded stash (see Planning) held while the
     * council's rationing law is in force — the law says anything set
     * aside beyond what a person needs goes back to the camp, so a
     * full private store under rationing is a breach, not a reserve.
     * Outside rationing a stash is just a reserve and nobody is
     * blamed for it. (The old excess-over-target-plus-three test could
     * never fire: Planning caps personal stores AT the reserve
     * target, so the excess was always negative.) Counting fires the
     * "counted-supplies" conflict event for the counter (Frank's
     * conflict tracks it) and, when a hoard is found, the excess is
     * pooled back to the camp store and a trial for hoarding opens.
     */
    /** The morning supplies count, in its own late-morning dispatch
     *  slot (v1.8.12 W8 burst fix — see Sim.dispatchDaytimeSystems).
     *  Self-contained: reads rationing state, pools a found hoard,
     *  logs one or two lines, opens a trial. */
    public static void countSuppliesDaily(Sim sim) {
        sim.customs.countSupplies(sim);
    }

    private void countSupplies(Sim sim) {
        long now = sim.elapsedMinutes;
        if (!sim.rng.chance(0.06)) return;
        countSuppliesEvents++;
        // v1.7.4 round-3 sleep coherence: the counter must be awake —
        // Frank first if he is up, else the first waking adult; if
        // everyone still sleeps, nobody counts today.
        Person counter = null;
        for (Person p : aliveAdults(sim)) {
            if (p.activity == Types.Activity.SLEEP) continue;
            if (p.id == 0) { counter = p; break; } // Frank counts everything; it is who he is
            if (counter == null) counter = p;
        }
        if (counter == null) return;
        sim.relationships.noteConflictEvent(sim, counter, "counted-supplies");
        Person hoarder = null;
        double biggestStash = 0;
        // v1.8.12 W5 (deep gap 16): the stash is a recorded fact now
        // (Planning.stashSpot) — the counter looks where someone
        // actually stashed, and only under rationing is keeping it a
        // breach of the law the camp passed.
        if (isRationing(sim)) {
            for (Person p : aliveAdults(sim)) {
                if (p.id == counter.id) continue;
                if (!sim.planning.hasStash(p.id)) continue;
                double held = sim.planning.personalMeals(p);
                if (held >= 2 && held > biggestStash) { biggestStash = held; hoarder = p; }
            }
        }
        if (hoarder == null) {
            if (sim.rng.chance(0.3)) {
                sim.log(now, EventLog.FOOD, counter.id,
                        counter.firstName + " counted the supplies, twice, and everything was where it should be.");
            }
            return;
        }
        // v1.8.12 W8: no 50% "did not look in the right place" any
        // more. W5 (deep gap 16) made the stash a RECORDED fact
        // (Planning.stashSpot) — the counter looks where someone
        // actually stashed, so they find it. The old coin flip was a
        // leftover from when the stash was unrecorded, and it halved
        // an already rare discovery (6% count x rationing x hoarder)
        // until the rationing law was effectively unenforced: 0
        // discoveries in 6 seeds x 30 days on the v1.8.12 tree even
        // though hoarders existed on 13-21 of those days.
        hoardsFound++;
        // The excess goes back to the camp store, as the rationing law
        // says it should — two meals is a person's own share to keep.
        double pooled = sim.planning.takePersonalMeals(hoarder.id, biggestStash - 2);
        if (pooled > 0) addCommunalMeals(sim, pooled);
        String spot = sim.planning.stashSpot(hoarder.id);
        // Found once, found for good: the hiding place is known now.
        sim.planning.clearStashSpot(hoarder.id);
        sim.log(now, EventLog.FOOD, counter.id,
                counter.firstName + " counted the supplies — and found " + hoarder.firstName
                + " had been keeping food back against the rationing law"
                + (spot == null ? ", tucked away where nobody was meant to look."
                        : ", " + (int) biggestStash + " meals tucked away in " + spot + ".")
                + " The extra went back to the camp store.");
        for (Person p : sim.alivePeople()) {
            if (Realism.young(p) || p.id == hoarder.id) continue;
            p.changeAffinity(hoarder.id, -6);
            p.changeTrust(hoarder.id, -8);
        }
        hoarder.mind.rememberEvent("Being found out for keeping more than my share.",
                Memory.BETRAYAL, 50, now, counter.id);
        maybeOpenTrial(sim, counter, hoarder, "hoarding", "strong");
    }

    // ------------------------------------------------------------ ownership

    /** Ownership claims, gifts, and taking without asking. */
    private void ownershipDaily(Sim sim) {
        long now = sim.elapsedMinutes;
        // Unowned tools and shelters get claimed by someone who needs them.
        for (Tool t : new ArrayList<>(sim.island.tools)) {
            if (t.ownerId >= 0 || t.condition <= 10) continue;
            if (!sim.rng.chance(0.20)) continue;
            Person claimer = null;
            for (Person p : aliveAdults(sim)) {
                // v1.7.5 sleep coherence: the claim is announced by
                // someone up — the night watcher can still be asleep
                // at 09:00, and a sleeper does not claim a tool.
                if (p.activity == Types.Activity.SLEEP) continue;
                if (!hasUsableTool(sim, p, t.type)) { claimer = p; break; }
            }
            if (claimer == null) continue;
            t.ownerId = claimer.id;
            ownershipClaims++;
            sim.log(now, EventLog.SOCIAL, claimer.id,
                    claimer.firstName + " has taken the " + toolName(t) + " as their own. Nobody argued.");
        }
        for (Structure s : sim.island.structures) {
            if (s.ownerId >= 0) continue;
            if (s.type != Types.StructureType.SHELTER && s.type != Types.StructureType.LEAN_TO) continue;
            if (!sim.rng.chance(0.20)) continue;
            Person claimer = bestShelterBuilder(sim);
            if (claimer == null) continue;
            s.ownerId = claimer.id;
            ownershipClaims++;
            sim.log(now, EventLog.SOCIAL, claimer.id,
                    "From now on, the " + (s.type == Types.StructureType.SHELTER ? "shelter" : "lean-to")
                    + " is " + claimer.firstName + "'s. They built most of it, after all.");
        }
        // Gifts: someone with two of a tool gives one away.
        for (Person giver : aliveAdults(sim)) {
            if (!sim.rng.chance(0.03)) continue;
            // v1.8.12 W8 (sleep coherence, probe-named site): a sleeping
            // person does not give tools away. The chance roll above
            // stays first so the world-RNG draw order is unchanged.
            if (giver.activity == Types.Activity.SLEEP) continue;
            for (Tool t : new ArrayList<>(sim.island.tools)) {
                if (t.ownerId != giver.id || t.condition <= 10) continue;
                int same = 0;
                for (Tool u : sim.island.tools) if (u.ownerId == giver.id && u.type == t.type) same++;
                if (same < 2) continue;
                Person receiver = null;
                for (Person p : aliveAdults(sim)) {
                    if (p.id != giver.id && !hasUsableTool(sim, p, t.type)) { receiver = p; break; }
                }
                if (receiver == null) continue;
                t.ownerId = receiver.id;
                t.lentToId = -1;
                ownershipGifts++;
                giver.changeAffinity(receiver.id, 3);
                receiver.changeAffinity(giver.id, 5);
                sim.relationships.noteKindness(sim, giver, receiver, 5);
                sim.log(now, EventLog.SOCIAL, giver.id,
                        giver.firstName + " gave the " + toolName(t) + " to " + receiver.firstName
                        + ". \"" + receiver.firstName + " needs it more than I do,\" " + Phrasing.subj(giver) + " said.");
                break;
            }
        }
        // Taking without asking: a hungry, low-conscience person takes an
        // owned tool. That is theft, and it goes through DarkDeeds.
        if (sim.rng.chance(0.03)) {
            for (Person thief : aliveAdults(sim)) {
                if (thief.mind.agreeableness >= 45 || thief.body.hunger > 50) continue;
                Tool target = null;
                Person victim = null;
                for (Tool t : sim.island.tools) {
                    if (t.ownerId < 0 || t.ownerId == thief.id || t.condition <= 10) continue;
                    Person owner = sim.getPerson(t.ownerId);
                    if (owner != null && owner.alive && owner.location == thief.location) {
                        target = t;
                        victim = owner;
                        break;
                    }
                }
                if (target == null || victim == null) continue;
                target.ownerId = thief.id;
                target.takenFromId = victim.id; // restitution can find its way home
                ownershipDisputes++;
                DarkDeeds.noteOwnershipTheft(sim, thief, victim, toolName(target));
                if (sim.rng.chance(0.5)) {
                    maybeOpenTrial(sim, victim, thief, "ownership", "strong");
                }
                break;
            }
        }
    }

    private static Person bestShelterBuilder(Sim sim) {
        Person best = null;
        double bestSkill = -1;
        for (Person p : sim.alivePeople()) {
            if (Realism.young(p)) continue;
            // v1.7.5 sleep coherence: the claim is announced by
            // someone up — a sleeper does not claim a shelter.
            if (p.activity == Types.Activity.SLEEP) continue;
            boolean owns = false;
            for (Structure s : sim.island.structures) {
                if (s.ownerId == p.id) { owns = true; break; }
            }
            if (owns) continue;
            if (p.skill(Types.Skill.SHELTER_BUILDING) > bestSkill) {
                bestSkill = p.skill(Types.Skill.SHELTER_BUILDING);
                best = p;
            }
        }
        return best;
    }

    // ------------------------------------------------------------ rationing

    /** While rationing is in force, anything a person holds above a
     *  small daily share goes back to the communal stores. This is the
     *  binding effect of the council's rationing decision. */
    private void rationingDaily(Sim sim) {
        if (!isRationing(sim)) return;
        for (Person p : aliveAdults(sim)) {
            double have = sim.planning.personalMeals(p);
            if (have <= 2) continue;
            double taken = sim.planning.takePersonalMeals(p.id, 1);
            if (taken > 0) {
                addCommunalMeals(sim, taken);
                mealsPooled++;
            }
        }
    }

    // ------------------------------------------------------------ inheritance

    /** An older, sick or pregnant person may say who should get their
     *  things if anything happens to them. */
    private void maybeNameHeir(Sim sim) {
        for (Person p : aliveAdults(sim)) {
            boolean atRisk = p.ageYears >= 50 || p.body.overallHealth() < 60 || p.pregnant;
            if (!atRisk || wills.containsKey(p.id)) continue;
            if (!sim.rng.chance(0.04)) continue;
            Person heir = pickHeir(sim, p);
            if (heir == null) continue;
            wills.put(p.id, heir.id);
            willsMade++;
            // v1.8.8: the will-maker must be awake to say it — a
            // sleeping person cannot name an heir. The will itself
            // and the memory land regardless; only the line waits.
            if (p.activity != Types.Activity.SLEEP) {
                sim.log(sim.elapsedMinutes, EventLog.SOCIAL, p.id,
                        p.firstName + " told " + heir.firstName + " that if anything happens to me, "
                        + "my things should go to " + heir.firstName + ". " + heir.firstName + " did not know what to say to that.");
            }
            p.mind.remember("Telling " + heir.firstName + " what should happen to my things.");
        }
    }

    /** Who inherits: what they said, else their partner, else their
     *  child, else the camp. */
    private Person pickHeir(Sim sim, Person dead) {
        Integer named = wills.get(dead.id);
        if (named != null) {
            Person h = sim.getPerson(named);
            if (h != null && h.alive) return h;
        }
        if (dead.partnerId >= 0) {
            Person h = sim.getPerson(dead.partnerId);
            if (h != null && h.alive) return h;
        }
        if (dead.babyId >= 0) {
            Person h = sim.getPerson(dead.babyId);
            if (h != null && h.alive) return h;
        }
        Person oldestChild = null;
        for (Person p : sim.people) {
            if (!p.alive || p.motherId != dead.id) continue;
            if (oldestChild == null || p.ageYears > oldestChild.ageYears) oldestChild = p;
        }
        return oldestChild;
    }

    /** When someone dies, their things go somewhere: to a partner, a
     *  child, a named person, or the camp. */
    private void distributeBelongings(Sim sim, Person dead) {
        if (inheritanceDone.containsKey(dead.id)) return;
        inheritanceDone.put(dead.id, sim.elapsedMinutes);
        Person heir = pickHeir(sim, dead);
        int toolsGiven = 0;
        for (Tool t : sim.island.tools) {
            if (t.ownerId != dead.id) continue;
            t.ownerId = heir == null ? -1 : heir.id;
            t.lentToId = -1;
            toolsGiven++;
        }
        int sheltersGiven = 0;
        for (Structure s : sim.island.structures) {
            if (s.ownerId != dead.id) continue;
            s.ownerId = heir == null ? -1 : heir.id;
            sheltersGiven++;
        }
        double meals = sim.planning.personalMeals(dead);
        if (meals > 0) {
            sim.planning.takePersonalMeals(dead.id, meals);
            if (heir != null) sim.planning.addPersonalMeals(heir.id, meals);
            else addCommunalMeals(sim, meals);
        }
        inheritances++;
        if (heir != null) {
            // v1.8.2 sleep coherence: the belongings still transfer, but
            // the line waits — a sleeping heir (the night watcher, or
            // anyone dead-tired at the hour of the death) must not get a
            // waking SOCIAL line. The heir's memory is kept either way.
            // "they had said" is the dead person's own pronoun now.
            if (heir.activity != Types.Activity.SLEEP) {
                sim.log(sim.elapsedMinutes, EventLog.SOCIAL, heir.id,
                        dead.firstName + "'s things went to " + heir.firstName + " — "
                        + (toolsGiven + sheltersGiven) + " thing" + ((toolsGiven + sheltersGiven) == 1 ? "" : "s")
                        + (meals > 0 ? " and " + (int) meals + " meal" + (meals == 1 ? "" : "s") + " set aside" : "")
                        + ", as " + (wills.containsKey(dead.id) ? Phrasing.subj(dead) + " had said " + Phrasing.subj(dead) + " should." : "is only right."));
            }
            heir.mind.remember("Inheriting " + dead.firstName + "'s things.");
        } else {
            sim.log(sim.elapsedMinutes, EventLog.SOCIAL, -1,
                    dead.firstName + "'s things went back to the camp — nobody left to give them to.");
        }
    }

    // ------------------------------------------------------------ helpers

    private static List<Person> aliveAdults(Sim sim) {
        List<Person> out = new ArrayList<>();
        for (Person p : sim.alivePeople()) {
            // v2.0: the camp's customs are kept by the people who are in it.
            if (!Realism.young(p) && !p.exiled && !Escape.isAway(sim, p.id)) out.add(p);
        }
        return out;
    }

    private static String pairKey(int a, int b) {
        return Math.min(a, b) + ">" + Math.max(a, b);
    }

    /** How close a living person was to the dead (mirrors the
     *  closeness Maturity's mourning uses: affinity, plus the bonds
     *  affinity does not capture). */
    private static double closeness(Person m, Person dead) {
        double c = m.affinityTo(dead.id);
        if (m.partnerId == dead.id) c = Math.max(c, 90);
        if (m.babyId == dead.id || dead.motherId == m.id) c = Math.max(c, 95);
        return c;
    }

    private static Person closestLiving(Sim sim, Person dead) {
        Person bestAwake = null;
        double bestAwakeClose = -100;
        for (Person p : sim.people) {
            if (!p.alive || Realism.young(p) || p.id == dead.id) continue;
            double c = closeness(p, dead);
            // v1.7.4 sleep coherence: prefer someone awake — the
            // speaker is named in the line. v1.8.12 (W8): no asleep
            // fallback — naming the closest sleeper is a sleep-probe
            // violation; when everyone sleeps the speech simply does
            // not happen (the rites are still recorded).
            if (p.activity != Types.Activity.SLEEP && c > bestAwakeClose) {
                bestAwakeClose = c; bestAwake = p;
            }
        }
        return bestAwake;
    }

    private static String toolName(Tool t) {
        switch (t.type) {
            case WOODEN_SPEAR: return "wooden spear";
            case FISHING_LINE: return "fishing line";
            case BASKET: return "basket";
            case ROPE: return "rope";
            case CLUB: return "heavy stick";
            case DIGGING_STICK: return "digging stick";
            case TORCH: return "torch";
            default: return "sharp stone";
        }
    }

    /** Remove up to N meals from the communal stores (a wedding feast). */
    private static void takeMeals(Sim sim, double meals) {
        double left = meals;
        long now = sim.elapsedMinutes;
        for (FoodItem f : new ArrayList<>(sim.island.foodStores)) {
            if (left <= 0) break;
            if (f.isSpoiled(now) || f.meals <= 0) continue;
            if (f.kind == Types.FoodKind.SALVAGE_WATER) continue;
            double take = Math.min(left, f.meals);
            f.meals -= take;
            left -= take;
            if (f.meals <= 0) sim.island.foodStores.remove(f);
        }
    }

    /** Add meals back to the communal stores (rationing pools, restitution). */
    private static void addCommunalMeals(Sim sim, double meals) {
        if (meals <= 0) return;
        sim.island.foodStores.add(new FoodItem(Types.FoodKind.FRUIT, meals,
                sim.elapsedMinutes + 3L * Sim.DAY_MINUTES));
    }

    // ------------------------------------------------------------ persistence

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        m.put("weddings", weddings);
        m.put("vigils", vigils);
        m.put("markersPlaced", markersPlaced);
        m.put("anniversaries", anniversaries);
        // "trials" is the list of trial records further down; the count has its own key (it used to be overwritten).
        m.put("trialCount", trials);
        m.put("trialsGuilty", trialsGuilty);
        m.put("trialsAcquitted", trialsAcquitted);
        m.put("trialsFalseAccusation", trialsFalseAccusation);
        m.put("exiles", exiles);
        m.put("exileReturns", exileReturns);
        m.put("exileDeaths", exileDeaths);
        m.put("councils", councils);
        m.put("councilDecisions", councilDecisions);
        m.put("ownershipClaims", ownershipClaims);
        m.put("ownershipGifts", ownershipGifts);
        m.put("ownershipLends", ownershipLends);
        m.put("ownershipDisputes", ownershipDisputes);
        m.put("trades", trades);
        m.put("debtsRepaid", debtsRepaid);
        m.put("hoardsFound", hoardsFound);
        m.put("inheritances", inheritances);
        m.put("willsMade", willsMade);
        m.put("mealsPooled", mealsPooled);
        m.put("griefComforts", griefComforts);
        m.put("countSuppliesEvents", countSuppliesEvents);
        m.put("leaderId", leaderId);
        m.put("lastCouncilMinute", lastCouncilMinute);
        m.put("rationingUntilMinute", rationingUntilMinute);
        m.put("sharingRule", sharingRule);
        m.put("sharingRuleUntilMinute", sharingRuleUntilMinute);
        m.put("togetherSince", stringLongMap(togetherSince));
        m.put("mourningUntil", stringLongMap(mourningUntil));
        m.put("ritesDone", stringLongMap(ritesDone));
        m.put("inheritanceDone", stringLongMap(inheritanceDone));
        m.put("anniversaryYears", stringLongMap(anniversaryYears));
        List<Object> markers = new ArrayList<>();
        for (int id : markerDeadIds) markers.add(id);
        m.put("markerDeadIds", markers);
        m.put("wills", stringIntMap(wills));
        Map<String, Object> ex = new HashMap<>();
        for (Map.Entry<Integer, String> e : exileReasons.entrySet()) ex.put(String.valueOf(e.getKey()), e.getValue());
        m.put("exileReasons", ex);
        Map<String, Object> dex = new HashMap<>();
        for (Map.Entry<Integer, String> e : deferredExileReasons.entrySet()) dex.put(String.valueOf(e.getKey()), e.getValue());
        m.put("deferredExileReasons", dex);
        List<Object> tr = new ArrayList<>();
        for (Trial t : trialRecord) tr.add(t.toJson());
        m.put("trials", tr);
        m.put("lastTrialMinute", stringLongMap(lastTrialMinute));
        return m;
    }

    private static Map<String, Object> stringLongMap(Map<?, Long> in) {
        Map<String, Object> out = new HashMap<>();
        for (Map.Entry<?, Long> e : in.entrySet()) out.put(String.valueOf(e.getKey()), e.getValue());
        return out;
    }

    private static Map<String, Object> stringIntMap(Map<Integer, Integer> in) {
        Map<String, Object> out = new HashMap<>();
        for (Map.Entry<Integer, Integer> e : in.entrySet()) out.put(String.valueOf(e.getKey()), e.getValue());
        return out;
    }

    @SuppressWarnings("unchecked")
    public void fromJson(Map<String, Object> m) {
        if (m == null || m.isEmpty()) return; // v1.5 save: no customs yet
        weddings = Json.integer(m, "weddings", 0);
        vigils = Json.integer(m, "vigils", 0);
        markersPlaced = Json.integer(m, "markersPlaced", 0);
        anniversaries = Json.integer(m, "anniversaries", 0);
        // Saves from before the fix lost the count: fall back to the number of trial records.
        trials = m.get("trialCount") instanceof Number ? Json.integer(m, "trialCount", 0)
                : Math.max(Json.integer(m, "trials", 0), Json.list(m, "trials").size());
        trialsGuilty = Json.integer(m, "trialsGuilty", 0);
        trialsAcquitted = Json.integer(m, "trialsAcquitted", 0);
        trialsFalseAccusation = Json.integer(m, "trialsFalseAccusation", 0);
        exiles = Json.integer(m, "exiles", 0);
        exileReturns = Json.integer(m, "exileReturns", 0);
        exileDeaths = Json.integer(m, "exileDeaths", 0);
        councils = Json.integer(m, "councils", 0);
        councilDecisions = Json.integer(m, "councilDecisions", 0);
        ownershipClaims = Json.integer(m, "ownershipClaims", 0);
        ownershipGifts = Json.integer(m, "ownershipGifts", 0);
        ownershipLends = Json.integer(m, "ownershipLends", 0);
        ownershipDisputes = Json.integer(m, "ownershipDisputes", 0);
        trades = Json.integer(m, "trades", 0);
        debtsRepaid = Json.integer(m, "debtsRepaid", 0);
        hoardsFound = Json.integer(m, "hoardsFound", 0);
        inheritances = Json.integer(m, "inheritances", 0);
        willsMade = Json.integer(m, "willsMade", 0);
        mealsPooled = Json.integer(m, "mealsPooled", 0);
        griefComforts = Json.integer(m, "griefComforts", 0);
        countSuppliesEvents = Json.integer(m, "countSuppliesEvents", 0);
        leaderId = Json.integer(m, "leaderId", -1);
        lastCouncilMinute = Json.lng(m, "lastCouncilMinute", -100000);
        rationingUntilMinute = Json.lng(m, "rationingUntilMinute", -1);
        sharingRule = Json.integer(m, "sharingRule", 0);
        sharingRuleUntilMinute = Json.lng(m, "sharingRuleUntilMinute", -1);
        readStringLongMap(Json.obj(m, "togetherSince"), togetherSince);
        readStringLongMap(Json.obj(m, "mourningUntil"), mourningUntil);
        readStringLongMap(Json.obj(m, "ritesDone"), ritesDone);
        readStringLongMap(Json.obj(m, "inheritanceDone"), inheritanceDone);
        readStringLongMap(Json.obj(m, "anniversaryYears"), anniversaryYears);
        markerDeadIds.clear();
        for (Object o : Json.list(m, "markerDeadIds")) {
            if (o instanceof Number) markerDeadIds.add(((Number) o).intValue());
        }
        wills.clear();
        for (Map.Entry<String, Object> e : Json.obj(m, "wills").entrySet()) {
            try {
                if (e.getValue() instanceof Number) wills.put(Integer.parseInt(e.getKey()), ((Number) e.getValue()).intValue());
            } catch (NumberFormatException ignored) {}
        }
        exileReasons.clear();
        for (Map.Entry<String, Object> e : Json.obj(m, "exileReasons").entrySet()) {
            try { exileReasons.put(Integer.parseInt(e.getKey()), String.valueOf(e.getValue())); }
            catch (NumberFormatException ignored) {}
        }
        deferredExileReasons.clear();
        for (Map.Entry<String, Object> e : Json.obj(m, "deferredExileReasons").entrySet()) {
            try { deferredExileReasons.put(Integer.parseInt(e.getKey()), String.valueOf(e.getValue())); }
            catch (NumberFormatException ignored) {}
        }
        trialRecord.clear();
        for (Object o : Json.list(m, "trials")) {
            if (o instanceof Map) trialRecord.add(Trial.fromJson((Map<String, Object>) o));
        }
        readStringLongMap(Json.obj(m, "lastTrialMinute"), lastTrialMinute);
    }

    private static void readStringLongMap(Map<String, Object> raw, Map<?, Long> into) {
        // The three key types differ (String pair keys vs Integer person ids);
        // both map shapes are read through this one helper via raw casts.
        @SuppressWarnings("unchecked")
        Map<Object, Long> target = (Map<Object, Long>) into;
        target.clear();
        for (Map.Entry<String, Object> e : raw.entrySet()) {
            if (!(e.getValue() instanceof Number)) continue;
            long v = ((Number) e.getValue()).longValue();
            try {
                target.put(Integer.parseInt(e.getKey()), v);
            } catch (NumberFormatException ex) {
                target.put(e.getKey(), v);
            }
        }
    }

    // ------------------------------------------------------------ probe accessors

    /** Pending or resolved trials, oldest first (read-only view for tests). */
    public List<Trial> trialRecord() {
        return trialRecord;
    }

    /** Dead person ids with a marker stone. */
    public List<Integer> markerDeadIds() {
        return markerDeadIds;
    }

    /** True while rationing is in force (probe accessor). */
    public boolean rationingActive() {
        return rationingUntilMinute >= 0;
    }
}
