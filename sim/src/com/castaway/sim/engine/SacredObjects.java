package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * v1.9 group 1 — Sacred objects: things the survivors treat as sacred.
 *
 * <ul>
 *   <li>Found: washed up or turned up on the island — a washed-up
 *       carving, a smooth black stone, a brass compass that does not
 *       work, a child's shoe, a rusted key.</li>
 *   <li>Made: a carved marker, a woven cord — made by someone, usually
 *       in memory of someone who died.</li>
 *   <li>Kept: each object lives in a sacred place — a rock niche by the
 *       beach, a shelf in the shelter, a niche in the cliff face, a
 *       hollow in the old tree — and has one keeper.</li>
 *   <li>Lost: an object can be washed away or misplaced, and then it is
 *       gone; the camp remembers it was kept, and mourns it a little.</li>
 *   <li>Fought over: when two people want to keep the same object, the
 *       challenger can bring it to the camp — a custody dispute, opened
 *       as an "ownership" trial through {@link Customs} (see
 *       {@link #disputeObject}), so the existing trial machinery
 *       decides it. The dispute itself only moves affinity, never
 *       food, health, or anything else.</li>
 *   <li>Inherited: when a keeper dies, the object passes to a living
 *       child of the keeper if there is one old enough, else to the
 *       living adult who held the keeper dearest (highest affinity),
 *       else to the oldest living adult. If nobody is left to keep it,
 *       it is lost.</li>
 *   <li>Meaning, NOT power-ups: an object gives NO stat bonus — no
 *       hope, no morale, no will, no skill, no food. Its effects are
 *       social and psychological only: log lines, a keeper's thoughts,
 *       a custody dispute, an inheritance. A keeper tends the object
 *       and thinks about it; that is all it does, and that is the
 *       point.</li>
 *   <li>At most 4 objects are alive at once, and each kind exists at
 *       most once per save (a lost kind is never found again), so the
 *       names never repeat and the camp never drowns in relics.</li>
 *   <li>All chance rolls AND all phrasing variant picks flow through
 *       {@code sim.sacredObjectsRng}, a dedicated stream seeded from
 *       the world seed, so sacred objects never re-roll the world's
 *       luck. State lives on {@link Sim#sacredObjects} and persists
 *       in JSON with tolerant defaults — a v1.8.13 save loads with no
 *       sacred objects yet.</li>
 * </ul>
 *
 * <p>The phrasing picks deliberately do NOT use the shared
 * {@code aliveRng} stream, against the usual convention:
 * {@code aliveRng} is not purely display in this codebase — its
 * draws gate dialogue, and dialogue moves mutual affinity by
 * &plusmn;0.5 and plants kindness memories
 * ({@link Aliveness#applyDialogueEffects}), which feed back into
 * Agent decisions and survival. The first version of this group
 * picked on {@code aliveRng} and the 10-seed balance check failed
 * (365d founders mean 4.70 vs the 5–8 band), even after the custody
 * dispute was throttled to 0.01/day with a 60-day cooldown — and a
 * silent variant (flag on, all chances zeroed: no lines, no
 * pickLog draws, no trials) reproduced flag-off exactly on the
 * worst seeds, proving the loss came entirely through the
 * aliveRng/dialogue channel. With picks on the group's own stream
 * the A/B should be exact. The shared used-line sets are still
 * honoured ({@link Phrasing#pick} scans them), so the 7-day
 * no-repeat rule still holds; only the random start comes from the
 * group's stream.</p>
 *
 * <p>Called once a day from {@link Sim#daytimeDaily()} (hook line marked
 * {@code // v1.9 sacred objects:}). Every person-attributed line names
 * someone awake (activity != SLEEP); camp-level lines use person id -1.
 */
public final class SacredObjects {

    // ------------------------------------------------------------ tuning
    /** At most this many objects alive at once. */
    static final int MAX_ALIVE = 4;
    /** Chance per day to find a new object, while room remains. */
    static final double FOUND_CHANCE = 0.10;
    /** Chance per day to make a new object, while room remains. */
    static final double MAKE_CHANCE = 0.05;
    /** Chance per object per day to be lost (washed away, misplaced). */
    static final double LOSS_CHANCE = 0.003;
    /** Chance per day for a custody dispute, while one can happen.
     *  Throttled (was 0.04): at 0.04 the camp ran ~7 disputes a year
     *  and each one opens a weak "ownership" trial through Customs —
     *  +15 stress on the keeper, and a 35% false-accusation chance
     *  that turns the whole camp against the accuser (-8 affinity
     *  each) and can split the camp. Paired same-seed measurement
     *  (10 seeds x 365d) put the cost at -1.10 founders (4.20 vs
     *  5.30 flag-off, below the 5.00 floor). At 0.01 the camp runs
     *  ~2 disputes a year and the system still fires in live play. */
    static final double DISPUTE_CHANCE = 0.01;
    /** Chance per day for a keeper to tend an object and think on it. */
    static final double TEND_CHANCE = 0.35;
    /** A custody dispute cannot fire again within this long of the last one.
     *  60 days (was 30): with the throttled chance this rarely binds, but
     *  it caps the worst case at ~6 a year even on a lucky streak. */
    static final long DISPUTE_COOLDOWN_MINUTES = 60L * Sim.DAY_MINUTES;
    /** A death this recent gives a found/made object its meaning. */
    static final long RECENT_DEATH_MINUTES = 60L * Sim.DAY_MINUTES;
    /** A child must be at least this old to inherit an object. */
    static final int HEIR_CHILD_MIN_AGE = 3;

    /** One sacred object: its kind, its meaning, its keeper, its place. */
    public static final class SacredObject {
        /** Kind key, e.g. "stone". Unique per save — a kind is never found twice. */
        public String kind;
        /** Display name, e.g. "a smooth black stone". */
        public String name;
        /** "found" or "made". */
        public String origin;
        /** Why it is sacred, in the camp's own words. */
        public String meaning;
        /** Current keeper's person id. */
        public int keeperId;
        /** Maker's person id (found objects: the finder). */
        public int makerId;
        /** Where it is kept. */
        public String place;
        /** Minute it was found or made. */
        public long foundMinute;
        /** Minute it was lost, or -1 while it is kept. */
        public long lostMinute = -1;
        /** How it was lost, "" while it is kept. */
        public String lostReason = "";
        /** Custody disputes over this object. */
        public int disputes;

        public SacredObject(String kind, String name, String origin, String meaning,
                int keeperId, int makerId, String place, long foundMinute) {
            this.kind = kind;
            this.name = name;
            this.origin = origin;
            this.meaning = meaning;
            this.keeperId = keeperId;
            this.makerId = makerId;
            this.place = place;
            this.foundMinute = foundMinute;
        }

        public Map<String, Object> toJson() {
            Map<String, Object> m = new HashMap<>();
            m.put("kind", kind);
            m.put("name", name);
            m.put("origin", origin);
            m.put("meaning", meaning);
            m.put("keeper", keeperId);
            m.put("maker", makerId);
            m.put("place", place);
            m.put("found", foundMinute);
            m.put("lost", lostMinute);
            m.put("lostReason", lostReason);
            m.put("disputes", disputes);
            return m;
        }

        public static SacredObject fromJson(Map<String, Object> m) {
            SacredObject o = new SacredObject(Json.str(m, "kind", ""),
                    Json.str(m, "name", ""), Json.str(m, "origin", "found"),
                    Json.str(m, "meaning", ""), Json.integer(m, "keeper", -1),
                    Json.integer(m, "maker", -1), Json.str(m, "place", ""),
                    Json.lng(m, "found", 0));
            o.lostMinute = Json.lng(m, "lost", -1);
            o.lostReason = Json.str(m, "lostReason", "");
            o.disputes = Json.integer(m, "disputes", 0);
            return o;
        }
    }

    // kind key, display name, origin
    private static final String[][] FOUND_KINDS = {
        {"carving", "a washed-up carving", "found"},
        {"stone", "a smooth black stone", "found"},
        {"compass", "a brass compass that does not work", "found"},
        {"shoe", "a child's shoe", "found"},
        {"key", "a rusted key", "found"},
    };
    private static final String[][] MADE_KINDS = {
        {"marker", "a carved marker", "made"},
        {"cord", "a woven cord", "made"},
    };
    private static final String[] PLACES = {
        "the rock niche by the beach",
        "a shelf in the shelter",
        "the niche in the cliff face",
        "a hollow in the old tree",
    };

    // ------------------------------------------------------------ state
    /** Objects still kept, oldest first. */
    public final List<SacredObject> objects = new ArrayList<>();
    /** Objects lost, oldest first — the camp remembers them. */
    public final List<SacredObject> lostObjects = new ArrayList<>();
    /** Last custody dispute, and who brought it, over what. */
    public long lastDisputeMinute = -100000;
    public int lastChallengerId = -1;
    public String lastDisputeObjectName = "";

    // ------------------------------------------------------------ counters (diagnostic, persisted)
    public int objectsFound;
    public int objectsMade;
    public int objectsLost;
    public int disputes;
    public int inheritances;
    public int tendings;

    // ------------------------------------------------------------ accessors

    /** Objects still kept (read-only view for tests and the UI). */
    public List<SacredObject> aliveObjects() {
        return objects;
    }

    /** The object this person keeps, or null. */
    public SacredObject keptBy(int personId) {
        for (SacredObject o : objects) if (o.keeperId == personId) return o;
        return null;
    }

    /** The object this person made, if it is still kept, or null. */
    public SacredObject madeBy(int personId) {
        for (SacredObject o : objects) if (o.makerId == personId) return o;
        return null;
    }

    /** True when a kind already exists, kept or lost — kinds never repeat in a save. */
    private boolean kindUsed(String kind) {
        for (SacredObject o : objects) if (kind.equals(o.kind)) return true;
        for (SacredObject o : lostObjects) if (kind.equals(o.kind)) return true;
        return false;
    }

    /** The most recently dead person (not departed), or null. */
    private Person latestDead(Sim sim) {
        Person best = null;
        for (Person p : sim.people) {
            if (p.alive || p.departed || p.deathMinute < 0) continue;
            if (best == null || p.deathMinute > best.deathMinute) best = p;
        }
        return best;
    }

    /** The most recently dead person, if the death is still recent. */
    private Person recentDead(Sim sim) {
        Person d = latestDead(sim);
        if (d == null) return null;
        if (sim.elapsedMinutes - d.deathMinute > RECENT_DEATH_MINUTES) return null;
        return d;
    }

    /** Awake adults, sorted by id (deterministic pick order). */
    private List<Person> awakeAdults(Sim sim) {
        List<Person> out = new ArrayList<>();
        for (Person p : sim.people) {
            if (p.alive && !Realism.young(p) && p.activity != Types.Activity.SLEEP && !p.exiled) out.add(p);
        }
        out.sort((a, b) -> Integer.compare(a.id, b.id));
        return out;
    }

    private String pickPlace(Sim sim) {
        return PLACES[sim.sacredObjectsRng.nextInt(PLACES.length)];
    }

    // ------------------------------------------------------------ daily tick

    /** Once a day in the late morning (daytime slot 14). */
    public void tickDaily(Sim sim) {
        inheritForDeadKeepers(sim);
        maybeFind(sim);
        maybeMake(sim);
        maybeLose(sim);
        maybeDispute(sim);
        maybeTend(sim);
    }

    // ------------------------------------------------------------ finding

    /** Meaning for a found object: what the camp says it is for. */
    private String meaningForFound(Sim sim, String kind, Person finder) {
        Person dead = recentDead(sim);
        String d = dead == null ? null : dead.firstName;
        switch (kind) {
            case "carving":
                if (d != null) return "a face no one recognises, carved by hands no one knows, washed up the morning after "
                        + d + " died — " + finder.firstName + " says it came to watch over the camp";
                return "a face no one recognises, carved by hands no one knows, washed up on the beach — "
                        + finder.firstName + " keeps it where the camp can see it";
            case "stone":
                return "smooth and black, and " + finder.firstName + " keeps turning it over in "
                        + Phrasing.poss(finder) + " hand when " + Phrasing.subj(finder) + " is thinking";
            case "compass":
                if (d != null) return "its needle never settles, but " + finder.firstName + " keeps it for "
                        + d + ", who would have wanted to know which way was home";
                return "its needle never settles, but " + finder.firstName + " keeps it for the sailor who owned it once";
            case "shoe":
                return "a small shoe, one of a pair; the camp keeps it for the child who lost it, wherever "
                        + Phrasing.subj(finder) + " is now";
            case "key":
                return "a key to a door that is not on this island; " + finder.firstName
                        + " keeps it for the day a door needs opening";
            default:
                return "something the sea gave back, and the camp keeps";
        }
    }

    /** Staged entry (also used by the probe): find a new object now. */
    public SacredObject findObject(Sim sim) {
        if (objects.size() >= MAX_ALIVE) return null;
        List<Person> adults = awakeAdults(sim);
        if (adults.isEmpty()) return null;
        List<String[]> unused = new ArrayList<>();
        for (String[] row : FOUND_KINDS) if (!kindUsed(row[0])) unused.add(row);
        if (unused.isEmpty()) return null;
        String[] kind = unused.get(sim.sacredObjectsRng.nextInt(unused.size()));
        Person finder = adults.get(sim.sacredObjectsRng.nextInt(adults.size()));
        String place = pickPlace(sim);
        SacredObject o = new SacredObject(kind[0], kind[1], kind[2],
                meaningForFound(sim, kind[0], finder), finder.id, finder.id, place, sim.elapsedMinutes);
        objects.add(o);
        objectsFound++;
        sim.log(sim.elapsedMinutes, EventLog.MILESTONE, finder.id, Phrasing.pickLog(sim, sim.sacredObjectsRng,
                finder.firstName + " was walking the beach at low tide, turning over what the sea had left, when "
                        + Phrasing.subj(finder) + " found " + o.name + " half-buried in the sand. " + Phrasing.subjCap(finder)
                        + " carried it back to camp in both hands, and set it in " + place + ", where everyone could see it. It is sacred now — "
                        + o.meaning + ".",
                finder.firstName + " found " + o.name + " on the beach this morning, where the tide had dropped it among the shells. "
                        + Phrasing.subjCap(finder) + " washed the sand off it, held it up for the camp to see, and put it in " + place
                        + " to keep. " + Phrasing.subjCap(finder) + " says " + o.meaning + ".",
                "The sea gave the camp " + o.name + " today. " + finder.firstName + " was the one who found it, down by the water at low tide, "
                        + "and brought it back to " + place + ". From today it is kept, not used — " + o.meaning + ".",
                finder.firstName + " came back from the beach carrying " + o.name + ", found where the last tide had left it. "
                        + Phrasing.subjCap(finder) + " set it down in " + place + " and said it was not to be moved, not to be used, only kept. "
                        + o.meaning + ".",
                "Down on the sand this morning, " + finder.firstName + " found " + o.name + ". " + Phrasing.subjCap(finder)
                        + " brushed it clean, showed it round the fire, and gave it a home in " + place + ". It is one of the camp's sacred things now — "
                        + o.meaning + ".",
                finder.firstName + " found " + o.name + " at the water's edge, half in the sand, and knew at once it was not rubbish. "
                        + Phrasing.subjCap(finder) + " carried it to " + place + " and set it there carefully, the way you set down something that matters. "
                        + o.meaning + "."));
        return o;
    }

    private void maybeFind(Sim sim) {
        if (objects.size() >= MAX_ALIVE) return;
        if (!sim.sacredObjectsRng.chance(FOUND_CHANCE)) return;
        findObject(sim);
    }

    // ------------------------------------------------------------ making

    /** Meaning for a made object: what the maker says it is for. */
    private String meaningForMade(Sim sim, String kind, Person maker) {
        Person dead = recentDead(sim);
        if ("marker".equals(kind)) {
            if (dead != null) return "carved for " + dead.firstName + " — " + maker.firstName + " cut "
                    + Phrasing.poss(dead) + " name into the wood so the camp would not forget";
            return "carved so the camp would have something to point at when they speak of the ones who are gone";
        }
        // cord
        int alive = Math.max(1, sim.aliveCount());
        return "a cord of woven fibre, knotted once for every person in the camp — " + alive
                + " knots, one for each of them, so no one is left out";
    }

    /** Staged entry (also used by the probe): make a new object now. */
    public SacredObject makeObject(Sim sim) {
        if (objects.size() >= MAX_ALIVE) return null;
        List<Person> adults = awakeAdults(sim);
        if (adults.isEmpty()) return null;
        List<String[]> unused = new ArrayList<>();
        for (String[] row : MADE_KINDS) if (!kindUsed(row[0])) unused.add(row);
        if (unused.isEmpty()) return null;
        String[] kind = unused.get(sim.sacredObjectsRng.nextInt(unused.size()));
        Person maker = adults.get(sim.sacredObjectsRng.nextInt(adults.size()));
        String place = pickPlace(sim);
        SacredObject o = new SacredObject(kind[0], kind[1], kind[2],
                meaningForMade(sim, kind[0], maker), maker.id, maker.id, place, sim.elapsedMinutes);
        objects.add(o);
        objectsMade++;
        Person dead = recentDead(sim);
        String deadName = dead == null ? null : dead.firstName;
        if ("marker".equals(kind[0])) {
            sim.log(sim.elapsedMinutes, EventLog.MILESTONE, maker.id, Phrasing.pickLog(sim, sim.sacredObjectsRng,
                    maker.firstName + " sat by the fire all evening with a piece of driftwood and a sharp stone, and carved "
                            + o.name + (deadName == null ? "" : " for " + deadName) + ". When it was done, " + Phrasing.subj(maker)
                            + " set it in " + place + " and stepped back. It is sacred now — " + o.meaning + ".",
                    maker.firstName + " made " + o.name + " with " + Phrasing.poss(maker) + " own hands, carving by firelight until the shape was right, "
                            + "and put it in " + place + " where the camp would see it every day. " + o.meaning + ".",
                    "There is a new sacred thing in the camp: " + o.name + ", made by " + maker.firstName + " out of driftwood, carved slow and careful. "
                            + Phrasing.subjCap(maker) + " set it in " + place + ". " + o.meaning + ".",
                    maker.firstName + " spent the evening carving " + o.name + ", and when the camp gathered round " + Phrasing.subj(maker)
                            + " showed them what " + Phrasing.subj(maker) + " had made, and where it would live: " + place + ". " + o.meaning + ".",
                    maker.firstName + " carved " + o.name + " and put it in " + place + ". " + Phrasing.subjCap(maker)
                            + " did not say much about it — " + Phrasing.subj(maker) + " did not need to. " + o.meaning + ".",
                    "By the fire tonight, " + maker.firstName + " finished " + o.name + " and set it in " + place + ". The camp looked at it a while, and nobody touched it. "
                            + o.meaning + "."));
        } else {
            sim.log(sim.elapsedMinutes, EventLog.MILESTONE, maker.id, Phrasing.pickLog(sim, sim.sacredObjectsRng,
                    maker.firstName + " sat with a lap full of fibre and wove " + o.name + ", knotting it once for every person in the camp, and laid it in "
                            + place + " when it was done. It is sacred now — " + o.meaning + ".",
                    maker.firstName + " wove " + o.name + " through the afternoon, a knot for each of them, and hung it in " + place
                            + " where everyone passes. " + o.meaning + ".",
                    "There is a new sacred thing in the camp: " + o.name + ", woven by " + maker.firstName + ", a knot for every person here. "
                            + Phrasing.subjCap(maker) + " put it in " + place + ". " + o.meaning + ".",
                    maker.firstName + " made " + o.name + " with patient fingers, counting the knots out loud, one for each person in the camp, and laid it in "
                            + place + ". " + o.meaning + ".",
                    maker.firstName + " wove " + o.name + " and set it in " + place + ". " + Phrasing.subjCap(maker)
                            + " did not say much about it — " + Phrasing.subj(maker) + " did not need to. " + o.meaning + ".",
                    "Through the afternoon, " + maker.firstName + " wove " + o.name + ", knot by knot, and when it was finished laid it in " + place
                            + ". The camp looked at it a while, and nobody touched it. " + o.meaning + "."));
        }
        return o;
    }

    private void maybeMake(Sim sim) {
        if (objects.size() >= MAX_ALIVE) return;
        // A made object comes from memory or from company: after a death,
        // or once the camp already keeps something sacred.
        if (recentDead(sim) == null && objects.isEmpty()) return;
        if (!sim.sacredObjectsRng.chance(MAKE_CHANCE)) return;
        makeObject(sim);
    }

    // ------------------------------------------------------------ losing

    /** Staged entry (also used by the probe): lose this object now. */
    public void loseObject(Sim sim, SacredObject o) {
        if (o == null || !objects.contains(o)) return;
        objects.remove(o);
        o.lostMinute = sim.elapsedMinutes;
        int pick = sim.sacredObjectsRng.nextInt(2);
        o.lostReason = pick == 0 ? "washed away" : "misplaced";
        lostObjects.add(o);
        objectsLost++;
        Person keeper = sim.getPerson(o.keeperId);
        boolean keeperAwake = keeper != null && keeper.alive && keeper.activity != Types.Activity.SLEEP;
        int who = keeperAwake ? keeper.id : -1;
        String keeperName = keeper == null ? "its keeper" : keeper.firstName;
        if (pick == 0) {
            sim.log(sim.elapsedMinutes, EventLog.MILESTONE, who, Phrasing.pickLog(sim, sim.sacredObjectsRng,
                    "The tide came higher than anyone expected last night, and " + o.name + " is gone from " + o.place
                            + ". " + keeperName + " found the niche empty this morning and stood there a long time, looking at the water. The camp searched the sand and found nothing. It is lost — washed away.",
                    o.name + " was washed away in the night. " + keeperName + " had kept it in " + o.place
                            + ", and the sea took it back the way it had given it. They looked for it along the beach, and then they stopped looking.",
                    "They lost " + o.name + " to the sea. A high tide reached " + o.place + " in the night, and by morning it was gone. "
                            + keeperName + " walked the beach twice, and came back with empty hands.",
                    o.name + " is gone — the sea took it in the night, out of " + o.place + ". " + keeperName
                            + " searched the sand at low tide and found only shells. The camp will remember that it was kept, even though it is lost.",
                    "A high tide in the night took " + o.name + " from " + o.place + ". " + keeperName + " found it missing at first light, and the camp searched the whole beach for it. Nothing. It is gone.",
                    "The sea gave " + o.name + " and the sea took it back. " + keeperName + " kept it in " + o.place + ", and a night tide reached it. They searched, and they did not find it."));
        } else {
            sim.log(sim.elapsedMinutes, EventLog.MILESTONE, who, Phrasing.pickLog(sim, sim.sacredObjectsRng,
                    o.name + " is missing. " + keeperName + " went to " + o.place + " this morning and it was not there, and nobody can say where it went. "
                            + "The camp turned the shelter upside down looking for it, and then sat down, and talked about where it could have gone. It is lost — misplaced, and no one knows how.",
                    keeperName + " cannot find " + o.name + ". It was in " + o.place + ", and now it is not, and no one in the camp remembers moving it. "
                            + "They searched everywhere it could be, and then everywhere it could not be. It is gone.",
                    "They have lost " + o.name + ". " + keeperName + " looked in " + o.place + " and in every corner of the camp, and asked everyone, and nobody has seen it. "
                            + "It may turn up again one day, but the camp is not counting on it.",
                    o.name + " has gone missing from " + o.place + ". " + keeperName + " searched the camp from one end to the other, and the others helped, and nobody found it. "
                            + "Nobody took it — that much they agreed on. It is simply lost.",
                    keeperName + " went to look at " + o.name + " in " + o.place + " and it was gone. The camp searched together, calling out when they thought they saw it, and finding nothing. It is lost.",
                    o.name + " is lost. Not stolen, not washed away that anyone saw — just gone from " + o.place + ", and " + keeperName
                            + " has looked everywhere " + Phrasing.subj(keeper) + " can think of. The camp will keep an eye out for it."));
        }
    }

    private void maybeLose(Sim sim) {
        if (objects.isEmpty()) return;
        for (SacredObject o : new ArrayList<>(objects)) {
            if (sim.sacredObjectsRng.chance(LOSS_CHANCE)) {
                loseObject(sim, o);
                return; // at most one loss a day
            }
        }
    }

    // ------------------------------------------------------------ custody disputes

    /** True when a trial is still pending anywhere in the camp. */
    private boolean trialPending(Sim sim) {
        for (Customs.Trial t : sim.customs.trialRecord()) {
            if ("pending".equals(t.verdict)) return true;
        }
        return false;
    }

    /** Staged entry (also used by the probe): this person disputes custody of this object now. */
    public void disputeObject(Sim sim, SacredObject o, Person challenger) {
        if (o == null || !objects.contains(o) || challenger == null) return;
        Person keeper = sim.getPerson(o.keeperId);
        if (keeper == null || !keeper.alive) return;
        if (challenger.id == keeper.id || !challenger.alive) return;
        o.disputes++;
        disputes++;
        lastDisputeMinute = sim.elapsedMinutes;
        lastChallengerId = challenger.id;
        lastDisputeObjectName = o.name;
        challenger.changeAffinity(keeper.id, -3);
        keeper.changeAffinity(challenger.id, -2);
        sim.log(sim.elapsedMinutes, EventLog.SOCIAL, challenger.id, Phrasing.pickLog(sim, sim.sacredObjectsRng,
                challenger.firstName + " stood up in front of the camp and said " + o.name + " should be " + Phrasing.poss(challenger)
                        + " to keep, not " + keeper.firstName + "'s. " + Phrasing.subjCap(challenger) + " had been the one to find the place for it, "
                        + Phrasing.subj(challenger) + " said, and " + Phrasing.subj(challenger) + " tended it more. " + keeper.firstName
                        + " did not agree, and did not give it up. The camp will sit down together and decide who keeps it.",
                "There was a row over " + o.name + " today. " + challenger.firstName + " wants to keep it, and says " + keeper.firstName
                        + " has had " + Phrasing.obj(keeper) + " turn with it long enough. " + keeper.firstName + " says it was given to "
                        + Phrasing.obj(keeper) + " to keep, and " + Phrasing.subj(keeper) + " is keeping it. The camp will have to decide.",
                challenger.firstName + " told " + keeper.firstName + ", in front of everyone, that " + o.name + " belongs in "
                        + Phrasing.poss(challenger) + " keeping now. " + keeper.firstName + " held it tighter and said no. Neither of them would back down, so the camp will settle it the way they settle things — together, tomorrow.",
                "A custody row: " + challenger.firstName + " against " + keeper.firstName + ", over " + o.name + ". " + challenger.firstName
                        + " says " + Phrasing.subj(challenger) + " cares for it more and should be its keeper; " + keeper.firstName
                        + " says it was trusted to " + Phrasing.obj(keeper) + " and " + Phrasing.subj(keeper) + " will not hand it over. The camp will decide.",
                challenger.firstName + " wants " + o.name + ". " + Phrasing.subjCap(challenger) + " said so plainly, to " + keeper.firstName
                        + "'s face, and " + keeper.firstName + " said the object stays where it is, in " + Phrasing.poss(keeper)
                        + " keeping. It is a quarrel the camp cannot leave alone — someone will have to judge it.",
                "Over " + o.name + ", " + challenger.firstName + " and " + keeper.firstName + " fell out. " + challenger.firstName
                        + " claims the keeping of it, and " + keeper.firstName + " refuses to give it up. The camp listened to both of them, and will sit in judgement on it."));
        // The dispute goes through the camp's own trial machinery, as an
        // ownership charge — the trial, not this group, decides it.
        Customs.maybeOpenTrial(sim, challenger, keeper, "ownership", "weak");
    }

    private void maybeDispute(Sim sim) {
        if (objects.isEmpty()) return;
        // No custody fights in a camp too small to absorb one: a
        // dispute's trial turns the whole camp against someone, and a
        // camp of four cannot afford that (balance, see DISPUTE_CHANCE).
        if (sim.aliveCount() < 5) return;
        if (sim.elapsedMinutes - lastDisputeMinute < DISPUTE_COOLDOWN_MINUTES) return;
        if (trialPending(sim)) return;
        if (!sim.sacredObjectsRng.chance(DISPUTE_CHANCE)) return;
        List<Person> adults = awakeAdults(sim);
        if (adults.size() < 2) return;
        SacredObject o = objects.get(sim.sacredObjectsRng.nextInt(objects.size()));
        // Do not pile a public accusation (+15 stress from the trial)
        // on a keeper who is already cracking.
        Person keeper = sim.getPerson(o.keeperId);
        if (keeper != null && keeper.mind.stress > 55) return;
        List<Person> challengers = new ArrayList<>();
        for (Person p : adults) if (p.id != o.keeperId) challengers.add(p);
        if (challengers.isEmpty()) return;
        Person challenger = challengers.get(sim.sacredObjectsRng.nextInt(challengers.size()));
        disputeObject(sim, o, challenger);
    }

    // ------------------------------------------------------------ inheritance

    /** Choose who inherits this object now that its keeper is gone. */
    public Person chooseHeir(Sim sim, SacredObject o) {
        Person keeper = sim.getPerson(o.keeperId);
        int keeperId = keeper == null ? o.keeperId : keeper.id;
        // A living child of the keeper, old enough, oldest first.
        Person bestChild = null;
        for (Person p : sim.people) {
            if (!p.alive || p.ageYears < HEIR_CHILD_MIN_AGE) continue;
            if (p.motherId != keeperId && p.fatherId != keeperId) continue;
            if (bestChild == null || p.ageYears > bestChild.ageYears
                    || (p.ageYears == bestChild.ageYears && p.id < bestChild.id)) bestChild = p;
        }
        if (bestChild != null) return bestChild;
        // The living adult who held the keeper dearest.
        Person dearest = null;
        double bestAffinity = Double.NEGATIVE_INFINITY;
        for (Person p : sim.people) {
            if (!p.alive || Realism.young(p) || p.exiled) continue;
            double a = p.affinityTo(keeperId);
            if (dearest == null || a > bestAffinity || (a == bestAffinity && p.id < dearest.id)) {
                dearest = p; bestAffinity = a;
            }
        }
        if (dearest != null) return dearest;
        // Anyone living and old enough, oldest first.
        Person oldest = null;
        for (Person p : sim.people) {
            if (!p.alive || Realism.small(p)) continue;
            if (oldest == null || p.ageYears > oldest.ageYears
                    || (p.ageYears == oldest.ageYears && p.id < oldest.id)) oldest = p;
        }
        return oldest;
    }

    /** Staged entry (also used by the probe): pass this object on now that its keeper is gone. */
    public void inheritObject(Sim sim, SacredObject o) {
        if (o == null || !objects.contains(o)) return;
        Person keeper = sim.getPerson(o.keeperId);
        if (keeper != null && keeper.alive && !keeper.exiled) return;
        String keeperName = keeper == null ? "its keeper" : keeper.firstName;
        Person heir = chooseHeir(sim, o);
        if (heir == null) {
            // Nobody left to keep it: it is lost, left where it lay.
            objects.remove(o);
            o.lostMinute = sim.elapsedMinutes;
            o.lostReason = "no one left to keep it";
            lostObjects.add(o);
            objectsLost++;
            sim.log(sim.elapsedMinutes, EventLog.MILESTONE, -1, Phrasing.pickLog(sim, sim.sacredObjectsRng,
                    keeperName + " is gone, and there is no one left to keep " + o.name + ". It stays in " + o.place
                            + ", untouched, because there is no one to take it up. The camp will remember it was kept, even though its keeping has ended.",
                    o.name + " has no keeper any more. " + keeperName + " kept it, and now " + keeperName + " is gone, and no one remains to take it. It lies in "
                            + o.place + ", and no one moves it.",
                    "With " + keeperName + " gone and no one left to keep it, " + o.name + " stays where it was, in " + o.place
                            + ". It is not lost to the sea or mislaid — it is simply without a keeper now."));
            return;
        }
        o.keeperId = heir.id;
        inheritances++;
        boolean heirAwake = heir.activity != Types.Activity.SLEEP;
        int who = heirAwake ? heir.id : -1;
        String heirWord = heir.firstName;
        sim.log(sim.elapsedMinutes, EventLog.MILESTONE, who, Phrasing.pickLog(sim, sim.sacredObjectsRng,
                keeperName + " is dead, and " + o.name + " had to go to someone. " + heirWord + " went to " + o.place
                        + ", lifted it out of its niche with both hands, and carried it back to the fire. From today " + heirWord + " keeps it — "
                        + o.meaning + " — and the camp watched " + Phrasing.obj(heir) + " take it up, and nobody said it should be otherwise.",
                heirWord + " has taken up " + o.name + ". " + keeperName + " kept it before, and kept it well, and now it is " + heirWord
                        + "'s to keep. " + Phrasing.subjCap(heir) + " found it in " + o.place + ", held it a while, and set it back in the same place, in "
                        + Phrasing.poss(heir) + " keeping now.",
                o.name + " passes to " + heirWord + ". " + keeperName + " is gone, and the camp agreed it should go to " + Phrasing.obj(heir)
                        + " — " + Phrasing.subj(heir) + " had loved " + keeperName + " best, and knew what it meant. " + heirWord + " keeps it in "
                        + o.place + " now, as " + keeperName + " did.",
                "After " + keeperName + " died, " + heirWord + " took " + o.name + " from " + o.place + " and kept it. "
                        + Phrasing.subjCap(heir) + " cleaned it, set it back where it belongs, and sat with it a while. It is " + heirWord
                        + "'s now, and the camp knows it.",
                keeperName + "'s " + o.name + " is " + heirWord + "'s now. " + heirWord + " went and fetched it from " + o.place
                        + " the morning after the burial, and has kept it since — in the same place, in the same way, because that is how it is kept.",
                heirWord + " keeps " + o.name + " now. " + keeperName + " kept it first, and when " + keeperName + " died the camp gave it to "
                        + Phrasing.obj(heir) + ", who took it from " + o.place + " gently, the way you take up something that matters. " + o.meaning + "."));
    }

    private void inheritForDeadKeepers(Sim sim) {
        for (SacredObject o : new ArrayList<>(objects)) {
            Person keeper = sim.getPerson(o.keeperId);
            if (keeper == null || !keeper.alive || keeper.exiled) inheritObject(sim, o);
        }
    }

    // ------------------------------------------------------------ tending

    private void maybeTend(Sim sim) {
        if (objects.isEmpty()) return;
        if (!sim.sacredObjectsRng.chance(TEND_CHANCE)) return;
        SacredObject o = objects.get(sim.sacredObjectsRng.nextInt(objects.size()));
        Person keeper = sim.getPerson(o.keeperId);
        if (keeper == null || !keeper.alive || keeper.activity == Types.Activity.SLEEP) return;
        tendings++;
        // A thought, not a bonus: the keeper thinks about the object,
        // and nothing in the world changes for it. The line is
        // skippable (pickLogOrNull) — the voice stays quiet rather
        // than repeating itself within seven days.
        sim.logIfPresent(sim.elapsedMinutes, EventLog.MIND, keeper.id, Phrasing.pickLogOrNull(sim, sim.sacredObjectsRng,
                keeper.firstName + " went to " + o.place + " and looked at " + o.name + " a while, turning it over in "
                        + Phrasing.poss(keeper) + " hands, and set it back exactly where it was.",
                keeper.firstName + " cleaned " + o.name + " this morning, wiping the dust off it with a corner of cloth, and put it back in "
                        + o.place + " before anyone else was up.",
                keeper.firstName + " sat beside " + o.place + " for a while, with " + o.name + " in " + Phrasing.poss(keeper)
                        + " lap, not doing anything with it — just keeping it company.",
                keeper.firstName + " touched " + o.name + " where it sits in " + o.place + ", the way you touch something to make sure it is still there, and went back to work.",
                keeper.firstName + " thought about " + o.name + " today — what it is, and why it matters, and who kept it before. "
                        + Phrasing.subjCap(keeper) + " did not say any of it out loud.",
                keeper.firstName + " checked on " + o.name + " in " + o.place + " and straightened it where it sits, so it faces the fire the way it always has.",
                keeper.firstName + " held " + o.name + " up to the light a moment, remembering how it came to the camp, and set it back in " + o.place + " with care.",
                keeper.firstName + " went to " + o.place + " before the others woke, just to see " + o.name + " sitting there, safe, and came back steadier for it."));
    }

    // ------------------------------------------------------------ person page + front page

    /** Lines for a person's page (empty when nothing applies). */
    public String summary(Sim sim, Person p) {
        if (sim == null || p == null) return "";
        StringBuilder sb = new StringBuilder();
        SacredObject kept = keptBy(p.id);
        if (kept != null) sb.append("Keeps: ").append(kept.name).append(". ");
        SacredObject made = madeBy(p.id);
        if (made != null && (kept == null || !made.name.equals(kept.name))) {
            sb.append("Made ").append(made.name).append(". ");
        }
        if (p.id == lastChallengerId && lastDisputeMinute >= 0
                && sim.elapsedMinutes - lastDisputeMinute < 30L * Sim.DAY_MINUTES) {
            sb.append("Wants to keep ").append(lastDisputeObjectName).append(". ");
        }
        return sb.toString().trim();
    }

    /** Front-page line about the sacred objects (empty when nothing yet). */
    public String frontLine(Sim sim) {
        if (objects.isEmpty() && lostObjects.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        if (!objects.isEmpty()) {
            sb.append(objects.size()).append(objects.size() == 1 ? " sacred object" : " sacred objects").append(" kept. ");
            SacredObject first = objects.get(0);
            Person keeper = sim.getPerson(first.keeperId);
            if (keeper != null) sb.append(keeper.firstName).append(" keeps ").append(first.name).append(". ");
        }
        if (!lostObjects.isEmpty()) {
            sb.append(lostObjects.size()).append(lostObjects.size() == 1 ? " sacred object" : " sacred objects").append(" lost. ");
        }
        return sb.toString().trim();
    }

    // ------------------------------------------------------------ persistence

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        List<Object> ob = new ArrayList<>();
        for (SacredObject o : objects) ob.add(o.toJson());
        m.put("objects", ob);
        List<Object> lo = new ArrayList<>();
        for (SacredObject o : lostObjects) lo.add(o.toJson());
        m.put("lostObjects", lo);
        m.put("lastDisputeMinute", lastDisputeMinute);
        m.put("lastChallengerId", lastChallengerId);
        m.put("lastDisputeObjectName", lastDisputeObjectName);
        m.put("objectsFound", objectsFound);
        m.put("objectsMade", objectsMade);
        m.put("objectsLost", objectsLost);
        m.put("disputes", disputes);
        m.put("inheritances", inheritances);
        m.put("tendings", tendings);
        return m;
    }

    public void fromJson(Map<String, Object> m) {
        objects.clear();
        for (Object o : Json.list(m, "objects")) {
            if (o instanceof Map) objects.add(SacredObject.fromJson((Map<String, Object>) o));
        }
        lostObjects.clear();
        for (Object o : Json.list(m, "lostObjects")) {
            if (o instanceof Map) lostObjects.add(SacredObject.fromJson((Map<String, Object>) o));
        }
        lastDisputeMinute = Json.lng(m, "lastDisputeMinute", -100000);
        lastChallengerId = Json.integer(m, "lastChallengerId", -1);
        lastDisputeObjectName = Json.str(m, "lastDisputeObjectName", "");
        objectsFound = Json.integer(m, "objectsFound", 0);
        objectsMade = Json.integer(m, "objectsMade", 0);
        objectsLost = Json.integer(m, "objectsLost", 0);
        disputes = Json.integer(m, "disputes", 0);
        inheritances = Json.integer(m, "inheritances", 0);
        tendings = Json.integer(m, "tendings", 0);
        // A save that predates a counter loads with the group unstarted;
        // counters follow the records they count when the record exists.
        if (objectsFound == 0) objectsFound = countOrigin(objects, lostObjects, "found");
        if (objectsMade == 0) objectsMade = countOrigin(objects, lostObjects, "made");
        if (objectsLost == 0) objectsLost = lostObjects.size();
    }

    private static int countOrigin(List<SacredObject> a, List<SacredObject> b, String origin) {
        int n = 0;
        for (SacredObject o : a) if (origin.equals(o.origin)) n++;
        for (SacredObject o : b) if (origin.equals(o.origin)) n++;
        return n;
    }
}
