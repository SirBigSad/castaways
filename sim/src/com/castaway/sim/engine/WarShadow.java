package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * v1.9 group 3 — War and civilization's shadow: the dark side of the
 * v1.8.13 civilization systems. Conflict within the colony and against
 * arrivals. A real system, not a stub.
 *
 * <ul>
 *   <li>WITHIN — disputes escalate. Two living adults fall out over
 *       food and shares, work, shells and tribute, a tool, or words
 *       (a lie). A dispute has heat (0-100): it grumbles, argues, and
 *       at a standoff it either goes to a trial under the camp's laws
 *       (via {@link Customs#maybeOpenTrial}, charge mapped from the
 *       issue) or the two make it up — affinity and trust move a
 *       little either way, and a flare of each person's inner
 *       {@link Conflict} is driven through
 *       {@link RelationshipStore#noteConflictEvent} (sleep-gated,
 *       capped at 4 flares a minute, as everywhere else). A dispute
 *       can also cool and fade. Faction sides are recorded: when the
 *       two belong to different factions, the bad blood is noted
 *       between the factions ({@link FactionLife#noteTension}).
 *       Inequality is enforced, not just felt: when one person holds
 *       far more standing than the rest ({@link Civilization}), the
 *       top holder may assert priority — a social act only, no food
 *       or shells move — and the tribute itself is resented: the
 *       resentful person grumbles at the levy, and the top holder
 *       loses a little standing in their eyes. Both are slow burns
 *       (fortnight cooldowns, small chances), like Civilization's own
 *       resentment.</li>
 *   <li>AGAINST ARRIVALS — hostile arrivals, rare and telegraphed.
 *       A strange boat is seen first, days before it lands, so the
 *       camp has warning. When it lands the camp resolves it through
 *       existing channels only: hide, offer tribute, or drive the
 *       raiders off with fire and noise. There are no combat stats
 *       and no new weapons: a strong camp (many adults, a lit fire,
 *       spears and clubs in hand) drives raiders off; a camp with
 *       shells to spare buys them off with a few shells from the
 *       richest holder; a weak camp hides, and the raiders take what
 *       salvage lies on the beach, if any. Deaths: at most one per
 *       raid, and only when the colony is weak (four or fewer alive)
 *       and hiding — a raid never kills a strong camp, and never
 *       kills more than one person. An injury, when one happens, is a
 *       real body condition that lingers, logged with the full story
 *       (what they were doing, how it happened, who helped) in the
 *       person's own pronouns. A no-raiding treaty pushes the next
 *       raid further off.</li>
 *   <li>Nothing here makes the sim easier or harder in any way that
 *       matters to survival: no food is created, no food is taken
 *       from the camp stores (raiders take at most two salvage meals
 *       from the beach, never store meals), tribute to raiders is a
 *       few shells, and a dispute moves only affinity, trust, morale
 *       and hope by a point or two. All chance rolls flow through
 *       {@code sim.warShadowRng}, a dedicated stream seeded from the
 *       world seed, so war never re-rolls the world's luck; all text
 *       goes through {@link Phrasing} variant pools and {@link Sim#log},
 *       so the uniqueness guard applies. State lives on
 *       {@link Sim#warShadow} and persists in JSON with tolerant
 *       defaults — a v1.8.13 save loads with no disputes and no raid
 *       on the horizon yet.</li>
 * </ul>
 *
 * <p>Called once a day from {@link Sim#daytimeDaily()} at the slot-16
 * daytime minute (hook line marked {@code // v1.9 war shadow:}).
 * Every person-attributed line names someone awake (activity != SLEEP);
 * camp-level lines use person id -1; injury lines use HEALTH (not a
 * waking category) and are attributed only to someone awake.
 */
public final class WarShadow {

    // ------------------------------------------------------------ tuning
    /** Heat at which a dispute becomes a standoff and must resolve. */
    static final double STANDOFF_HEAT = 85;
    /** Heat below which a dispute has faded away. */
    static final double FADE_HEAT = 0;
    /** Standing gap (top minus camp median) at which inequality bites. */
    static final double ENFORCEMENT_GAP = 20;
    /** Earliest day a strange boat can ever be sighted. */
    static final int RAID_EARLIEST_DAY = 365;
    /** Days of warning between a sighting and the landing. */
    static final int RAID_WARNING_DAYS = 3;
    /** Days between raids at minimum (plus a random 0-240). */
    static final int RAID_MIN_GAP_DAYS = 240;
    /** Shells offered to raiders as tribute. */
    static final int RAID_TRIBUTE_SHELLS = 5;
    /** Salvage meals raiders take from the beach at most. */
    static final int RAID_SALVAGE_TAKE = 2;
    /** Alive count at or below which a raid can kill (and only then). */
    static final int RAID_WEAK_ALIVE = 4;
    /** Chance a weak, hiding camp loses one person to a raid. */
    static final double RAID_DEATH_CHANCE = 0.25;
    /** Chance a raid injures one person (no death). */
    static final double RAID_INJURY_CHANCE = 0.35;
    /** Chance a driven-off raid still injures one person. */
    static final double RAID_DRIVE_OFF_INJURY_CHANCE = 0.20;
    /** Days a no-raiding treaty pushes the next raid off by. */
    static final int NO_RAID_TREATY_DELAY_DAYS = 180;

    /** One open dispute: who, over what, how hot, since when. */
    public static final class Dispute {
        public int aId;
        public int bId;
        /** "food", "work", "shells", "tribute", "tool", "words". */
        public String issue;
        public double heat;
        public long openedMinute;
        public long lastMinute;
        public int factionId = -1;

        public Dispute(int aId, int bId, String issue, double heat, long openedMinute) {
            this.aId = aId;
            this.bId = bId;
            this.issue = issue;
            this.heat = heat;
            this.openedMinute = openedMinute;
            this.lastMinute = openedMinute;
        }

        public Map<String, Object> toJson() {
            Map<String, Object> m = new HashMap<>();
            m.put("a", aId);
            m.put("b", bId);
            m.put("issue", issue);
            m.put("heat", heat);
            m.put("opened", openedMinute);
            m.put("last", lastMinute);
            m.put("faction", factionId);
            return m;
        }

        public static Dispute fromJson(Map<String, Object> m) {
            Dispute d = new Dispute(Json.integer(m, "a", -1), Json.integer(m, "b", -1),
                    Json.str(m, "issue", "food"), Json.num(m, "heat", 30),
                    Json.lng(m, "opened", 0));
            d.lastMinute = Json.lng(m, "last", d.openedMinute);
            d.factionId = Json.integer(m, "faction", -1);
            return d;
        }
    }

    // ------------------------------------------------------------ state
    /** Open disputes, oldest first. */
    public final List<Dispute> disputes = new ArrayList<>();
    /** Raid state: "none", "sighted", "landed" (landed is transient — the
     *  raid resolves the day it lands and the state returns to "none"). */
    public String raidState = "none";
    /** Day number the next raid is sighted (-1 = not scheduled yet). */
    public long nextRaidSightingDay = -1;
    /** Day number the sighted raiders land. */
    public long raidLandingDay = -1;
    /** Sim minute of the last sighting (-1 = none yet). */
    public long lastSightingMinute = -1;
    /** Sim minute of the last raid landing (-1 = none yet). */
    public long lastRaidMinute = -1;
    /** How the last raid ended: "driven off", "tribute", "hidden", "" = none yet. */
    public String lastRaidOutcome = "";
    /** Last person hurt in a raid, and when (for the person page). */
    public int lastRaidVictimId = -1;
    public long lastRaidVictimMinute = -1;
    /** Last person who grumbled at the tribute, and when. */
    public int lastTributeGrudgeId = -1;
    public long lastTributeGrudgeMinute = -100000;
    /** Last top holder who asserted priority, and when. */
    public int lastEnforcerId = -1;
    public long lastEnforcementMinute = -100000;

    // ------------------------------------------------------------ counters (diagnostic, persisted)
    public int disputesOpened;
    public int disputesResolvedTrial;
    public int disputesReconciled;
    public int disputesFaded;
    public int feudsLingering;
    public int tributeGrudges;
    public int enforcements;
    public int raidsSighted;
    public int raidsLanded;
    public int raidsDrivenOff;
    public int raidsBoughtOff;
    public int raidsHidden;
    public int raidDeaths;
    public int raidInjuries;
    public int raidSalvageTaken;

    // ------------------------------------------------------------ daily tick

    /** Once a day at the slot-16 daytime minute. */
    public void tickDaily(Sim sim) {
        maybeOpenDispute(sim);
        escalateDisputes(sim);
        maybeEnforceInequality(sim);
        maybeTributeGrudge(sim);
        maybeRaid(sim);
    }

    // ------------------------------------------------------------ disputes

    /** Issues a dispute can be over, with the trial charge each maps to. */
    public static String chargeForIssue(String issue) {
        switch (issue) {
            case "shells": return "hoarding";
            case "words": return "lying";
            case "tool": return "ownership";
            case "tribute": return "hoarding";
            default: return "theft"; // food, work
        }
    }

    /** Plain words for an issue, for log lines and the person page. */
    public static String issueWords(String issue) {
        switch (issue) {
            case "food": return "food and shares";
            case "work": return "who does the work";
            case "shells": return "shells";
            case "tribute": return "the tribute";
            case "tool": return "a tool";
            case "words": return "words said about the stores";
            default: return "food and shares";
        }
    }

    /** Is there already an open dispute between these two (either way round)? */
    private boolean hasDispute(int aId, int bId) {
        for (Dispute d : disputes) {
            if ((d.aId == aId && d.bId == bId) || (d.aId == bId && d.bId == aId)) return true;
        }
        return false;
    }

    /** Staged entry (also used by the probe): open a dispute now between two people. */
    public Dispute stageDispute(Sim sim, Person a, Person b, String issue) {
        if (a == null || b == null || a.id == b.id) return null;
        if (hasDispute(a.id, b.id)) return null;
        Dispute d = new Dispute(a.id, b.id, issue, 30, sim.elapsedMinutes);
        Faction fa = Faction.of(sim, a);
        Faction fb = Faction.of(sim, b);
        if (fa != null && fb != null && fa.id != fb.id) d.factionId = fa.id;
        disputes.add(d);
        disputesOpened++;
        return d;
    }

    private void maybeOpenDispute(Sim sim) {
        // At most two open disputes: the camp argues, it does not
        // dissolve into a dozen feuds at once.
        if (disputes.size() >= 2) return;
        if (sim.aliveCount() < 4) return;
        double chance = 0.01;
        // Standing gaps, fresh resentment, and faction bad blood all
        // make a quarrel likelier — the shadow of the civilization
        // systems, not a roll out of nowhere.
        double gap = topStandingGap(sim);
        if (gap >= Civilization.RESENTMENT_GAP) chance += 0.05;
        if (sim.civilization.lastResentfulId >= 0
                && sim.elapsedMinutes - sim.civilization.lastResentmentMinute < 14L * Sim.DAY_MINUTES) {
            chance += 0.05;
        }
        // A known thief in camp is a standing spark: any theft on
        // record raises the chance a little.
        for (Person p : sim.people) {
            if (p.alive && sim.darkDeeds.theftsBy(p.id) > 0) { chance += 0.03; break; }
        }
        boolean factionBadBlood = false;
        for (Faction f : sim.factions) {
            if (f.active && !f.tensions.isEmpty()) { factionBadBlood = true; break; }
        }
        if (factionBadBlood) chance += 0.04;
        if (!sim.warShadowRng.chance(chance)) return;
        // Pick the pair: any two awake adults can fall out — random,
        // not the coldest pair. Picking the coldest pair every time
        // ground the same two people down dispute after dispute until
        // they stopped helping each other at all: v1.9 balance work
        // showed the coldest-pair rule costing ~2.4 founders a year
        // to untreated wounds and famine (probe balance 2.60 vs 5.50
        // flag-off). Random pairs spread the cost thin enough that
        // the camp keeps helping its hurt.
        List<Person> adults = new ArrayList<>();
        for (Person p : sim.people) {
            if (p.alive && p.ageYears >= 18 && !p.exiled && p.activity != Types.Activity.SLEEP) adults.add(p);
        }
        adults.sort((a, b) -> Integer.compare(a.id, b.id));
        if (adults.size() < 2) return;
        Person bestA = null, bestB = null;
        for (int attempt = 0; attempt < 10 && bestA == null; attempt++) {
            Person a = adults.get(sim.warShadowRng.nextInt(adults.size()));
            Person b = adults.get(sim.warShadowRng.nextInt(adults.size()));
            if (a.id == b.id || hasDispute(a.id, b.id)) continue;
            bestA = a;
            bestB = b;
        }
        if (bestA == null) return;
        String issue = pickIssue(sim, bestA, bestB);
        Dispute d = stageDispute(sim, bestA, bestB, issue);
        if (d == null) return;
        logDisputeOpened(sim, bestA, bestB, issue);
    }

    /** The issue follows what is actually true about the pair. */
    private String pickIssue(Sim sim, Person a, Person b) {
        if (sim.civilization.shellsOf(a.id) >= 8 || sim.civilization.shellsOf(b.id) >= 8) return "shells";
        if (sim.darkDeeds.theftsBy(a.id) > 0 || sim.darkDeeds.theftsBy(b.id) > 0) return "food";
        if (sim.civilization.tributeCollected > 0
                && sim.civilization.lastResentfulId == a.id) return "tribute";
        if (sim.civilization.tributeCollected > 0
                && sim.civilization.lastResentfulId == b.id) return "tribute";
        String[] pool = {"food", "work", "words", "tool"};
        return pool[sim.warShadowRng.nextInt(pool.length)];
    }

    private void logDisputeOpened(Sim sim, Person a, Person b, String issue) {
        String what = issueWords(issue);
        sim.log(sim.elapsedMinutes, EventLog.SOCIAL, a.id, Phrasing.pick(sim, sim.warShadowRng,
                a.firstName + " and " + b.firstName + " fell out over " + what + " today, and the whole camp heard it.",
                "There was a quarrel by the fire: " + a.firstName + " and " + b.firstName + ", over " + what + ". Nobody else wanted a part in it.",
                a.firstName + " accused " + b.firstName + " over " + what + ", out loud, in front of everyone — and " + b.firstName + " answered back.",
                "The camp watched " + a.firstName + " and " + b.firstName + " fall out over " + what + ". It started small, and it did not stay small.",
                a.firstName + " and " + b.firstName + " are at odds over " + what + ", and neither of them is letting it go.",
                "Words were said today, and they were not kind ones: " + a.firstName + " and " + b.firstName + " quarrelled over " + what + "."));
    }

    /** Heat grows, flares fire, affinity thins — or the dispute cools. */
    private void escalateDisputes(Sim sim) {
        List<Dispute> done = new ArrayList<>();
        for (Dispute d : new ArrayList<>(disputes)) {
            Person a = sim.getPerson(d.aId);
            Person b = sim.getPerson(d.bId);
            if (a == null || b == null || !a.alive || !b.alive || a.exiled || b.exiled) {
                disputes.remove(d);
                disputesFaded++;
                continue;
            }
            d.lastMinute = sim.elapsedMinutes;
            // Cooling: a quiet day takes the heat down a little.
            if (sim.warShadowRng.chance(0.30)) {
                d.heat -= 6;
                if (d.heat <= FADE_HEAT) {
                    disputes.remove(d);
                    disputesFaded++;
                    continue;
                }
            }
            d.heat += 4 + sim.warShadowRng.nextDouble() * 10;
            if (a.activity != Types.Activity.SLEEP) sim.relationships.noteConflictEvent(sim, a, "argument");
            if (b.activity != Types.Activity.SLEEP) sim.relationships.noteConflictEvent(sim, b, "argument");
            a.changeAffinity(b.id, -1);
            b.changeAffinity(a.id, -1);
            a.changeTrust(b.id, -1);
            b.changeTrust(a.id, -1);
            if (d.heat >= STANDOFF_HEAT) {
                if (resolveDispute(sim, d)) done.add(d);
            }
        }
        disputes.removeAll(done);
    }

    /** A standoff resolves: to a trial under the laws, or the two make it up.
     *  Returns true when the dispute is closed (trial or reconciliation),
     *  false when it lingers as a feud and stays open. */
    private boolean resolveDispute(Sim sim, Dispute d) {
        Person a = sim.getPerson(d.aId);
        Person b = sim.getPerson(d.bId);
        if (a == null || b == null) return true;
        boolean council = sim.customs.councils > 0;
        // Fewer standoffs go to trial than first written (0.55): every
        // trial risks a false accusation, and a false accusation writes
        // a BETRAYAL memory and turns the whole camp against the
        // accuser — the trial path is the expensive one, so most
        // quarrels should mend instead.
        boolean toTrial = council && sim.warShadowRng.chance(0.20);
        if (toTrial) {
            // The accuser is the one with the lower affinity for the
            // other — the one carrying the grudge into the council.
            Person accuser = a.affinityTo(b.id) <= b.affinityTo(a.id) ? a : b;
            Person accused = accuser == a ? b : a;
            String charge = chargeForIssue(d.issue);
            Customs.maybeOpenTrial(sim, accuser, accused, charge, "strong");
            disputesResolvedTrial++;
            if (d.factionId >= 0) {
                FactionLife.noteTension(sim, a, b,
                        "They fell out over " + issueWords(d.issue) + ", and it went to a trial.");
            }
            if (accuser.activity != Types.Activity.SLEEP) {
                sim.log(sim.elapsedMinutes, EventLog.SOCIAL, accuser.id, Phrasing.pick(sim, sim.warShadowRng,
                        "It went further than words: " + accuser.firstName + " took the quarrel with " + accused.firstName + " over " + issueWords(d.issue) + " to the council, and the camp will sit in judgement.",
                        accuser.firstName + " would not let it rest. The quarrel over " + issueWords(d.issue) + " with " + accused.firstName + " is a trial now, and the camp must decide what is true.",
                        "The quarrel between " + accuser.firstName + " and " + accused.firstName + " has gone to trial. " + issueWords(d.issue) + " is the charge, and the council will hear it.",
                        accuser.firstName + " carried the dispute over " + issueWords(d.issue) + " to the council. " + accused.firstName + " will answer for it in front of everyone."));
            }
            return true;
        }
        if (!council && sim.warShadowRng.chance(0.40)) {
            // No council to judge it, and no making up either: the feud
            // lingers. Heat resets to a simmer, not to peace. The
            // dispute stays open (the caller keeps it in the list).
            d.heat = 50;
            feudsLingering++;
            if (a.activity != Types.Activity.SLEEP) {
                sim.log(sim.elapsedMinutes, EventLog.SOCIAL, a.id, Phrasing.pick(sim, sim.warShadowRng,
                        a.firstName + " and " + b.firstName + " are not speaking now. The quarrel over " + issueWords(d.issue) + " went nowhere, and the silence is worse than the shouting was.",
                        "There is no council to settle it, so " + a.firstName + " and " + b.firstName + " just stopped speaking. The quarrel over " + issueWords(d.issue) + " sits between them, unsaid.",
                        a.firstName + " and " + b.firstName + " have gone quiet on each other. Nobody settled the quarrel over " + issueWords(d.issue) + ", and nobody expects it to settle itself.",
                        "The shouting stopped, but nothing was mended: " + a.firstName + " and " + b.firstName + " pass each other without a word now, and the quarrel over " + issueWords(d.issue) + " is still there."));
            }
            return false;
        }
        // They make it up: a little affinity back, a little hope back.
        disputesReconciled++;
        a.changeAffinity(b.id, 4);
        b.changeAffinity(a.id, 4);
        a.changeTrust(b.id, 2);
        b.changeTrust(a.id, 2);
        a.mind.hope = Mind.clamp(a.mind.hope + 1);
        b.mind.hope = Mind.clamp(b.mind.hope + 1);
        if (a.activity != Types.Activity.SLEEP) {
            sim.log(sim.elapsedMinutes, EventLog.SOCIAL, a.id, Phrasing.pick(sim, sim.warShadowRng,
                    a.firstName + " and " + b.firstName + " made it up. The quarrel over " + issueWords(d.issue) + " ended the way quarrels should — with an apology, and with both of them still here.",
                    "It is over between " + a.firstName + " and " + b.firstName + ". They talked it through, over " + issueWords(d.issue) + ", and shook on it, and the camp breathed out.",
                    a.firstName + " went to " + b.firstName + " and owned " + Phrasing.poss(a) + " part in the quarrel over " + issueWords(d.issue) + ". They are speaking again.",
                    "The quarrel is mended: " + a.firstName + " and " + b.firstName + " sat down together, talked about " + issueWords(d.issue) + ", and came back friends — or close enough."));
        }
        return true;
    }

    /** Top holder's standing minus the camp median (living adults). */
    private double topStandingGap(Sim sim) {
        double median = sim.civilization.medianStanding(sim);
        double top = -1;
        for (Person p : sim.people) {
            if (!p.alive || Realism.young(p)) continue;
            double s = sim.civilization.standingOf(sim, p);
            if (s > top) top = s;
        }
        return top < 0 ? 0 : top - median;
    }

    /** The top standing holder, or null. */
    private Person topHolder(Sim sim) {
        Person top = null;
        double topStanding = -1;
        for (Person p : sim.people) {
            if (!p.alive || Realism.young(p)) continue;
            double s = sim.civilization.standingOf(sim, p);
            if (s > topStanding) { topStanding = s; top = p; }
        }
        return top;
    }

    // ------------------------------------------------------------ inequality enforced

    /** The one who holds much more asserts priority — a social act
     *  only: no food, no shells, no tools move. A slow burn: at most
     *  one event per fortnight. */
    private void maybeEnforceInequality(Sim sim) {
        if (topStandingGap(sim) < ENFORCEMENT_GAP) return;
        if (sim.elapsedMinutes - lastEnforcementMinute < 14L * Sim.DAY_MINUTES) return;
        if (!sim.warShadowRng.chance(0.08)) return;
        Person top = topHolder(sim);
        if (top == null || top.activity == Types.Activity.SLEEP) return;
        Person witness = null;
        double lowStanding = Double.MAX_VALUE;
        for (Person p : sim.people) {
            if (!p.alive || Realism.young(p) || p.id == top.id) continue;
            if (p.activity == Types.Activity.SLEEP) continue;
            double s = sim.civilization.standingOf(sim, p);
            if (s < lowStanding) { lowStanding = s; witness = p; }
        }
        if (witness == null) return;
        enforcements++;
        lastEnforcerId = top.id;
        lastEnforcementMinute = sim.elapsedMinutes;
        witness.changeAffinity(top.id, -2);
        top.changeAffinity(witness.id, -1);
        witness.mind.morale = Mind.clamp(witness.mind.morale - 1);
        sim.log(sim.elapsedMinutes, EventLog.SOCIAL, top.id, Phrasing.pick(sim, sim.warShadowRng,
                top.firstName + " took the first share again, and said it was " + Phrasing.poss(top) + " by right — the shells, the say, and now the first helping. " + witness.firstName + " said nothing, and remembered it.",
                "When the food was handed round, " + top.firstName + " went first, and nobody argued — but " + witness.firstName + " watched it happen, and the order of things is showing.",
                top.firstName + " spoke as if the camp's say was " + Phrasing.poss(top) + " alone now. " + witness.firstName + " heard it, and kept " + Phrasing.poss(witness) + " own counsel.",
                "It is " + top.firstName + "'s word that carries now, and " + Phrasing.subj(top) + " knows it. " + witness.firstName + " felt the difference, and did not like the shape of it.",
                top.firstName + " counted out the shares and kept the best of it, as if that were settled. " + witness.firstName + " took what was given, and said nothing at all.",
                "The gap is not just in shells any more: " + top.firstName + " decides, and the rest follow. " + witness.firstName + " noticed, and the noticing is starting to matter."));
    }

    // ------------------------------------------------------------ tribute resented

    /** The tribute itself is resented: the resentful person grumbles
     *  at the levy, and the top holder loses standing in their eyes.
     *  No food moves — the levy already happened in Civilization. */
    private void maybeTributeGrudge(Sim sim) {
        if (sim.civilization.tributeCollected <= 0) return;
        if (sim.elapsedMinutes - lastTributeGrudgeMinute < 14L * Sim.DAY_MINUTES) return;
        Person resentful = sim.civilization.lastResentfulId >= 0
                ? sim.getPerson(sim.civilization.lastResentfulId) : null;
        if (resentful == null || !resentful.alive || resentful.activity == Types.Activity.SLEEP) return;
        if (!sim.warShadowRng.chance(0.10)) return;
        Person top = topHolder(sim);
        if (top == null || top.id == resentful.id) return;
        tributeGrudges++;
        lastTributeGrudgeId = resentful.id;
        lastTributeGrudgeMinute = sim.elapsedMinutes;
        resentful.changeAffinity(top.id, -2);
        resentful.mind.morale = Mind.clamp(resentful.mind.morale - 1);
        sim.logIfPresent(sim.elapsedMinutes, EventLog.MIND, resentful.id, Phrasing.pickLogOrNull(sim, sim.warShadowRng,
                resentful.firstName + " watched the common store take its share again, and thought of " + top.firstName + "'s shells, and wondered why the levy always falls on the ones with least.",
                "The tribute went into the common store, and " + resentful.firstName + " minded it — not the feeding of the sick, but the taking, and who decides how much is taken.",
                resentful.firstName + " does not begrudge the sick their meal. But the levy is decided by the ones who hold the most, and " + Phrasing.subj(resentful) + " feels that, every time the store is counted.",
                "Another levy, another handful out of the stores. " + resentful.firstName + " said nothing out loud — but the resentment is there, and it has a name now: the tribute.",
                resentful.firstName + " counted what went into the common store and what " + top.firstName + " kept, and the two counts did not sit well together.",
                "The common store is a good idea, " + resentful.firstName + " thinks — until the day " + Phrasing.subj(resentful) + " watches it filled by hands that have less than " + top.firstName + " does."));
    }

    /** Staged entry (also used by the probe): force a tribute grudge now. */
    public void stageTributeGrudge(Sim sim) {
        lastTributeGrudgeMinute = -100000;
        maybeTributeGrudge(sim);
    }

    // ------------------------------------------------------------ hostile arrivals

    /** Schedule, sight, and land raids. */
    private void maybeRaid(Sim sim) {
        long day = sim.dayNumber();
        if (nextRaidSightingDay < 0) {
            long first = RAID_EARLIEST_DAY + sim.warShadowRng.nextInt(61);
            nextRaidSightingDay = first;
            raidLandingDay = first + RAID_WARNING_DAYS;
            return;
        }
        if ("none".equals(raidState) && day >= nextRaidSightingDay) {
            sightRaid(sim);
            return;
        }
        if ("sighted".equals(raidState) && day >= raidLandingDay) {
            landRaid(sim);
        }
    }

    /** Staged entry (also used by the probe): sight a strange boat now. */
    public void stageRaidSighting(Sim sim) {
        nextRaidSightingDay = sim.dayNumber();
        raidLandingDay = sim.dayNumber() + RAID_WARNING_DAYS;
        sightRaid(sim);
    }

    private void sightRaid(Sim sim) {
        raidState = "sighted";
        lastSightingMinute = sim.elapsedMinutes;
        raidsSighted++;
        sim.log(sim.elapsedMinutes, EventLog.DISCOVERY, -1, Phrasing.pick(sim, sim.warShadowRng,
                "A strange boat was seen off the island today — not a fishing boat, and not friendly in the way it moved. It kept its distance, watching the beach. Whoever is aboard will be back.",
                "Someone on the cliffs saw a strange boat that did not belong here: low in the water, full of people, and in no hurry. It turned away before dark, but the camp knows what a watching boat means.",
                "A strange boat stood off the island all afternoon, close enough to count the shelters, and then it was gone. It was not trading, and it was not lost. The camp is keeping watch tonight.",
                "There is a strange boat on the horizon, and it has been there too long. It is not signalling, and it is not leaving. The camp has seen it, and the camp is afraid of what comes next.",
                "A strange boat full of strangers was seen off the point today. It did not come ashore — not yet. It watched, and it went, and the camp is talking about it in low voices.",
                "The watchers saw it first: a strange boat, standing off the beach, full of people who were not waving. It left before nightfall. Everyone agrees it will be back."));
    }

    /** Staged entry (also used by the probe): land the sighted raid now and resolve it. */
    public void stageRaidLanding(Sim sim) {
        if (!"sighted".equals(raidState)) stageRaidSighting(sim);
        landRaid(sim);
    }

    /** The landing, resolved through existing channels only: hide,
     *  offer tribute, or drive them off with fire and noise. */
    private void landRaid(Sim sim) {
        raidState = "none";
        lastRaidMinute = sim.elapsedMinutes;
        raidsLanded++;
        int adults = 0;
        for (Person p : sim.people) if (p.alive && p.ageYears >= 18) adults++;
        int weapons = 0;
        for (Tool t : sim.island.tools) {
            if (t.condition > 10 && (t.type == Types.ToolType.WOODEN_SPEAR || t.type == Types.ToolType.CLUB)) weapons++;
        }
        boolean strong = adults >= 7 && sim.island.fireLit;
        boolean armed = weapons >= 2;
        if (strong || (adults >= 5 && armed && sim.island.fireLit)) {
            driveOff(sim, adults, weapons);
        } else if (sim.civilization.totalShells() >= RAID_TRIBUTE_SHELLS) {
            buyOff(sim);
        } else {
            hide(sim);
        }
        // Next raid: eight months to well over a year away — and a
        // no-raiding treaty pushes it further off still.
        long gap = RAID_MIN_GAP_DAYS + sim.warShadowRng.nextInt(241);
        if (sim.civilization.hasTreaty("no-raiding")) gap += NO_RAID_TREATY_DELAY_DAYS;
        nextRaidSightingDay = sim.dayNumber() + gap;
        raidLandingDay = nextRaidSightingDay + RAID_WARNING_DAYS;
    }

    private void driveOff(Sim sim, int adults, int weapons) {
        raidsDrivenOff++;
        lastRaidOutcome = "driven off";
        sim.log(sim.elapsedMinutes, EventLog.MILESTONE, -1, Phrasing.pick(sim, sim.warShadowRng,
                "The strange boat came ashore at dawn, and the camp was ready for it. They stood together by the fire with spears and clubs and shouting, and the strangers looked at " + adults + " of them, and at the fire, and got back in their boat.",
                "They came, and they did not stay. The camp met them on the beach with firelight and noise and every spear it had, and the raiders turned back to the sea.",
                "The boat landed, and the camp drove it off — fire, shouting, and " + weapons + " weapons in hand, and nobody running. The strangers pushed off and did not come back.",
                "At dawn the raiders came up the beach, and the camp was waiting: a wall of people by a roaring fire, shouting as one. The strangers took one look and left.",
                "The camp drove the raiders off with fire and noise. It was loud, and it was frightening, and it worked — the boat is gone, and the beach is theirs again.",
                "They stood together and they shouted, and the fire threw their shadows long across the sand. The raiders came ashore, saw the camp waiting, and sailed away."));
        if (sim.warShadowRng.chance(RAID_DRIVE_OFF_INJURY_CHANCE)) injureOne(sim, "driven off");
    }

    private void buyOff(Sim sim) {
        raidsBoughtOff++;
        lastRaidOutcome = "tribute";
        Person richest = null;
        int most = -1;
        for (Person p : sim.people) {
            if (!p.alive) continue;
            int s = sim.civilization.shellsOf(p.id);
            if (s > most) { most = s; richest = p; }
        }
        int paid = 0;
        if (richest != null && most > 0) {
            paid = Math.min(RAID_TRIBUTE_SHELLS, most);
            sim.civilization.shellsHeld.put(richest.id, most - paid);
        }
        final int paidFinal = paid;
        final String payer = richest == null ? "the camp" : richest.firstName;
        sim.log(sim.elapsedMinutes, EventLog.MILESTONE, -1, Phrasing.pick(sim, sim.warShadowRng,
                "The strangers came ashore wanting what the camp had, and the camp bought them off: " + paidFinal + " shells, counted out by " + payer + ", and the boat left with the shells and nothing else.",
                "They did not fight. " + payer + " counted out " + paidFinal + " shells on the sand, and the raiders took them and sailed away, and nobody was hurt.",
                "The raiders wanted payment, and the camp paid it — " + paidFinal + " shells from " + payer + "'s store, handed over on the beach. It was cheaper than blood, and everyone knew it.",
                "Tribute, of a harder kind: " + paidFinal + " shells to strangers with a boat, paid on the sand so they would leave. They left, and the camp is poorer by " + paidFinal + " shells and richer by nobody dead.",
                "The camp bought its peace today. " + payer + " laid " + paidFinal + " shells out where the raiders could see them, and the boat went back to sea with the price of leaving.",
                "No fight, no blood: " + paidFinal + " shells changed hands on the beach, and the strange boat sailed away. " + payer + " paid them, and the camp is glad the price was shells and not lives."));
    }

    private void hide(Sim sim) {
        raidsHidden++;
        lastRaidOutcome = "hidden";
        int taken = Math.min(RAID_SALVAGE_TAKE, sim.island.salvageMealsLeft);
        if (taken > 0) {
            sim.island.salvageMealsLeft -= taken;
            raidSalvageTaken += taken;
        }
        final int takenFinal = taken;
        sim.log(sim.elapsedMinutes, EventLog.MILESTONE, -1, Phrasing.pick(sim, sim.warShadowRng,
                "The raiders came ashore and the camp hid — in the jungle, in the caves, behind the rocks — and waited. The strangers took " + (takenFinal == 0 ? "nothing they could find" : takenFinal + " meals of salvage from the beach") + " and left, never knowing how close they came to the camp.",
                "They hid, and they waited, and it worked. The raiders walked the beach, took " + (takenFinal == 0 ? "nothing" : takenFinal + " meals of salvage") + ", and sailed away without ever finding a single person.",
                "The camp vanished into the trees when the boat landed, and stayed vanished until the strangers were gone. They took " + (takenFinal == 0 ? "nothing worth having" : takenFinal + " meals of salvage from the beach") + " — and the camp kept everything that mattered.",
                "Hiding was the only plan, and it held. The raiders searched the beach, found " + (takenFinal == 0 ? "nothing" : takenFinal + " meals of salvage") + ", and left. The camp came out of the jungle when the boat was gone.",
                "They were quiet, and they were patient, and the raiders never found them. The strangers took " + (takenFinal == 0 ? "nothing" : takenFinal + " meals of salvage") + " from the beach and sailed off, and the camp breathed again.",
                "The boat landed, and the island seemed empty — because the camp had made it so. The raiders took " + (takenFinal == 0 ? "nothing" : takenFinal + " meals of salvage") + " and went, and the hiding worked."));
        // Death: at most one, only when the colony is weak and hiding.
        if (sim.aliveCount() <= RAID_WEAK_ALIVE && sim.warShadowRng.chance(RAID_DEATH_CHANCE)) {
            Person victim = weakestAdult(sim);
            if (victim != null) {
                raidDeaths++;
                sim.die(victim, Types.DeathCause.INJURY,
                        "was killed when raiders came ashore and the camp was too few to drive them off");
                return;
            }
        }
        if (sim.warShadowRng.chance(RAID_INJURY_CHANCE)) injureOne(sim, "hidden");
    }

    /** The weakest living adult — never a child, never pregnant. */
    private Person weakestAdult(Sim sim) {
        Person weakest = null;
        double worst = Double.MAX_VALUE;
        for (Person p : sim.people) {
            if (!p.alive || p.ageYears < 18 || p.pregnant) continue;
            double h = p.body.overallHealth();
            if (h < worst) { worst = h; weakest = p; }
        }
        return weakest;
    }

    /** One person is hurt in the raid: a real condition that lingers,
     *  logged with the full story, in the person's own pronouns. */
    private void injureOne(Sim sim, String outcome) {
        List<Person> adults = new ArrayList<>();
        for (Person p : sim.people) {
            if (p.alive && p.ageYears >= 18 && p.activity != Types.Activity.SLEEP) adults.add(p);
        }
        if (adults.isEmpty()) return;
        adults.sort((a, b) -> Integer.compare(a.id, b.id));
        Person victim = adults.get(sim.warShadowRng.nextInt(adults.size()));
        BodyPart[] parts = {BodyPart.SHIN_LEFT, BodyPart.SHIN_RIGHT, BodyPart.HAND_LEFT,
                BodyPart.HAND_RIGHT, BodyPart.FOREARM_LEFT, BodyPart.FOREARM_RIGHT};
        BodyPart part = parts[sim.warShadowRng.nextInt(parts.length)];
        Types.ConditionType type = sim.warShadowRng.chance(0.5)
                ? Types.ConditionType.CUT : Types.ConditionType.BRUISE;
        victim.body.addCondition(new BodyCondition(type, part, 25 + sim.warShadowRng.nextInt(20),
                sim.elapsedMinutes, "hurt when raiders came ashore"));
        raidInjuries++;
        lastRaidVictimId = victim.id;
        lastRaidVictimMinute = sim.elapsedMinutes;
        Person helper = null;
        for (Person p : sim.people) {
            if (p.alive && p.id != victim.id && p.ageYears >= 18 && p.activity != Types.Activity.SLEEP) {
                helper = p;
                break;
            }
        }
        String partName = part.name().toLowerCase().replace('_', ' ');
        String helperName = helper == null ? null : helper.firstName;
        String doing = "driven off".equals(outcome)
                ? "standing with the others by the fire, shouting the raiders back"
                : "hiding in the jungle while the raiders walked the beach";
        if (helperName == null) {
            sim.log(sim.elapsedMinutes, EventLog.HEALTH, victim.id, Phrasing.pick(sim, sim.warShadowRng,
                    victim.firstName + " was hurt in the raid — a " + (type == Types.ConditionType.CUT ? "cut" : "bruise") + " on " + Phrasing.poss(victim) + " " + partName + ", taken while " + Phrasing.subj(victim) + " was " + doing + ". " + Phrasing.subjCap(victim) + " bound it up " + Phrasing.refl(victim) + " and kept going, but " + Phrasing.subj(victim) + " will feel it for days.",
                    "The raid left its mark on " + victim.firstName + ": " + Phrasing.poss(victim) + " " + partName + " is " + (type == Types.ConditionType.CUT ? "cut open" : "badly bruised") + " from " + doing + ". " + Phrasing.subjCap(victim) + " is moving slowly now, and will be for a while."));
        } else {
            final String hName = helperName;
            sim.log(sim.elapsedMinutes, EventLog.HEALTH, victim.id, Phrasing.pick(sim, sim.warShadowRng,
                    victim.firstName + " was hurt in the raid — a " + (type == Types.ConditionType.CUT ? "cut" : "bruise") + " on " + Phrasing.poss(victim) + " " + partName + ", taken while " + Phrasing.subj(victim) + " was " + doing + ". " + hName + " helped " + Phrasing.obj(victim) + " back to the fire and bound the wound, and " + victim.firstName + " is resting now, sore and shaken, but alive.",
                    "The raid left its mark on " + victim.firstName + ": " + Phrasing.poss(victim) + " " + partName + " is " + (type == Types.ConditionType.CUT ? "cut open" : "badly bruised") + " from " + doing + ". " + hName + " stayed with " + Phrasing.obj(victim) + " until the bleeding stopped, and " + victim.firstName + " will be moving slowly for days.",
                    victim.firstName + " came out of the raid with " + Phrasing.poss(victim) + " " + partName + " " + (type == Types.ConditionType.CUT ? "cut" : "bruised") + " — it happened while " + Phrasing.subj(victim) + " was " + doing + ". " + hName + " cleaned it and bound it, and " + victim.firstName + " is lying by the fire now, hurting, but out of danger."));
        }
    }

    // ------------------------------------------------------------ person page + front line

    /** Lines for a person's page (empty when nothing applies). */
    public String summary(Sim sim, Person p) {
        if (sim == null || p == null) return "";
        StringBuilder sb = new StringBuilder();
        for (Dispute d : disputes) {
            if (d.aId == p.id || d.bId == p.id) {
                Person other = sim.getPerson(d.aId == p.id ? d.bId : d.aId);
                String otherName = other == null ? "someone" : other.firstName;
                sb.append("Is in an open dispute with ").append(otherName)
                        .append(" over ").append(issueWords(d.issue)).append(". ");
                break;
            }
        }
        if (p.id == lastTributeGrudgeId && lastTributeGrudgeMinute >= 0
                && sim.elapsedMinutes - lastTributeGrudgeMinute < 30L * Sim.DAY_MINUTES) {
            sb.append("Resents the tribute levied into the common store. ");
        }
        if (p.id == lastEnforcerId && lastEnforcementMinute >= 0
                && sim.elapsedMinutes - lastEnforcementMinute < 30L * Sim.DAY_MINUTES) {
            sb.append("Asserts the first share, by right of holding most. ");
        }
        if (p.id == lastRaidVictimId && lastRaidVictimMinute >= 0
                && sim.elapsedMinutes - lastRaidVictimMinute < 30L * Sim.DAY_MINUTES) {
            sb.append("Was hurt when raiders came ashore. ");
        }
        return sb.toString().trim();
    }

    /** Front-page line about war and its shadow (empty when nothing yet). */
    public String frontLine(Sim sim) {
        StringBuilder sb = new StringBuilder();
        if ("sighted".equals(raidState)) {
            sb.append("A strange boat was seen off the island — raiders may land soon. ");
        }
        if (!disputes.isEmpty()) {
            sb.append(disputes.size()).append(disputes.size() == 1 ? " open dispute" : " open disputes")
                    .append(" in the camp. ");
        }
        if (disputesResolvedTrial > 0) sb.append(disputesResolvedTrial).append(" quarrel")
                .append(disputesResolvedTrial == 1 ? "" : "s").append(" went to trial. ");
        if (disputesReconciled > 0) sb.append(disputesReconciled).append(" quarrel")
                .append(disputesReconciled == 1 ? "" : "s").append(" mended. ");
        if (raidsLanded > 0) {
            sb.append(raidsLanded).append(raidsLanded == 1 ? " raid" : " raids")
                    .append(" came ashore; the last ended ").append(lastRaidOutcome).append(". ");
        }
        if (raidDeaths > 0) sb.append(raidDeaths).append(raidDeaths == 1 ? " person" : " people")
                .append(" killed in raids. ");
        if (tributeGrudges > 0) sb.append("The tribute is resented ").append(tributeGrudges)
                .append(tributeGrudges == 1 ? " time." : " times.");
        return sb.toString().trim();
    }

    // ------------------------------------------------------------ persistence

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        List<Object> ds = new ArrayList<>();
        for (Dispute d : disputes) ds.add(d.toJson());
        m.put("disputes", ds);
        m.put("raidState", raidState);
        m.put("nextRaidSightingDay", nextRaidSightingDay);
        m.put("raidLandingDay", raidLandingDay);
        m.put("lastSightingMinute", lastSightingMinute);
        m.put("lastRaidMinute", lastRaidMinute);
        m.put("lastRaidOutcome", lastRaidOutcome);
        m.put("lastRaidVictimId", lastRaidVictimId);
        m.put("lastRaidVictimMinute", lastRaidVictimMinute);
        m.put("lastTributeGrudgeId", lastTributeGrudgeId);
        m.put("lastTributeGrudgeMinute", lastTributeGrudgeMinute);
        m.put("lastEnforcerId", lastEnforcerId);
        m.put("lastEnforcementMinute", lastEnforcementMinute);
        m.put("disputesOpened", disputesOpened);
        m.put("disputesResolvedTrial", disputesResolvedTrial);
        m.put("disputesReconciled", disputesReconciled);
        m.put("disputesFaded", disputesFaded);
        m.put("feudsLingering", feudsLingering);
        m.put("tributeGrudges", tributeGrudges);
        m.put("enforcements", enforcements);
        m.put("raidsSighted", raidsSighted);
        m.put("raidsLanded", raidsLanded);
        m.put("raidsDrivenOff", raidsDrivenOff);
        m.put("raidsBoughtOff", raidsBoughtOff);
        m.put("raidsHidden", raidsHidden);
        m.put("raidDeaths", raidDeaths);
        m.put("raidInjuries", raidInjuries);
        m.put("raidSalvageTaken", raidSalvageTaken);
        return m;
    }

    public void fromJson(Map<String, Object> m) {
        disputes.clear();
        for (Object o : Json.list(m, "disputes")) {
            if (o instanceof Map) disputes.add(Dispute.fromJson((Map<String, Object>) o));
        }
        raidState = Json.str(m, "raidState", "none");
        nextRaidSightingDay = Json.lng(m, "nextRaidSightingDay", -1);
        raidLandingDay = Json.lng(m, "raidLandingDay", -1);
        lastSightingMinute = Json.lng(m, "lastSightingMinute", -1);
        lastRaidMinute = Json.lng(m, "lastRaidMinute", -1);
        lastRaidOutcome = Json.str(m, "lastRaidOutcome", "");
        lastRaidVictimId = Json.integer(m, "lastRaidVictimId", -1);
        lastRaidVictimMinute = Json.lng(m, "lastRaidVictimMinute", -1);
        lastTributeGrudgeId = Json.integer(m, "lastTributeGrudgeId", -1);
        lastTributeGrudgeMinute = Json.lng(m, "lastTributeGrudgeMinute", -100000);
        lastEnforcerId = Json.integer(m, "lastEnforcerId", -1);
        lastEnforcementMinute = Json.lng(m, "lastEnforcementMinute", -100000);
        disputesOpened = Json.integer(m, "disputesOpened", 0);
        disputesResolvedTrial = Json.integer(m, "disputesResolvedTrial", 0);
        disputesReconciled = Json.integer(m, "disputesReconciled", 0);
        disputesFaded = Json.integer(m, "disputesFaded", 0);
        feudsLingering = Json.integer(m, "feudsLingering", 0);
        tributeGrudges = Json.integer(m, "tributeGrudges", 0);
        enforcements = Json.integer(m, "enforcements", 0);
        raidsSighted = Json.integer(m, "raidsSighted", 0);
        raidsLanded = Json.integer(m, "raidsLanded", 0);
        raidsDrivenOff = Json.integer(m, "raidsDrivenOff", 0);
        raidsBoughtOff = Json.integer(m, "raidsBoughtOff", 0);
        raidsHidden = Json.integer(m, "raidsHidden", 0);
        raidDeaths = Json.integer(m, "raidDeaths", 0);
        raidInjuries = Json.integer(m, "raidInjuries", 0);
        raidSalvageTaken = Json.integer(m, "raidSalvageTaken", 0);
        // A save that predates a field loads with the group unstarted;
        // counters follow the records they count when the record exists.
        if (disputesOpened == 0 && !disputes.isEmpty()) disputesOpened = disputes.size();
    }
}
