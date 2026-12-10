package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The v1.4 relationships store: every directed pair-relationship, every
 * person's inner conflicts, and the store's own deterministic RNG stream.
 *
 * <p>Owned by {@link Sim} (field {@code sim.relationships}); persisted
 * through {@link #toJson()} / {@link #fromJson(Map)} at the single marked
 * insertion points in {@code Sim.toJsonMap()} / {@code Sim.fromJsonMap()}.
 *
 * <p>Determinism: all randomness here flows through {@link #rng}, seeded
 * from the world seed (never from {@code sim.rng} or
 * {@code sim.thoughtRng}), and its state is persisted — so a run's
 * relationships are exactly reproducible from its seed.
 *
 * <p>Save compatibility: a v1.3.0 (or earlier) save has no
 * {@code "relationships"} key. {@link #fromJson(Map)} then leaves the
 * store empty, and {@link #ensureSeeded(Sim)} fills it lazily from the
 * loaded affinity/trust maps — sensible defaults, nothing lost.
 *
 * <p>Seeding is lazy and idempotent: the first call that needs data
 * creates every missing directed pair and every missing seeded conflict
 * in fixed id order, so the draw order (and therefore determinism) does
 * not depend on which call happened to come first. People born later on
 * the island get pairs (and no seeded conflicts) the same way.
 */
public final class RelationshipStore {

    /** Own RNG stream, seeded from the world seed (see {@link #reseed}). */
    public final Rng rng;

    /** Directed pairs, keyed "aId>bId". */
    private final Map<String, Relationship> pairs = new HashMap<>();
    /** Inner conflicts, by person id. */
    private final Map<Integer, List<Conflict>> conflicts = new HashMap<>();

    /** Cast size the store was last seeded for (-1 = never). */
    private int seededForCastSize = -1;

    /** v1.8.12 W6 (R5): sim minute of the last gossip camp-wide.
     *  Persisted — a reloaded camp does not re-gossip at once. */
    public long lastGossipMinute = -100000;

    /** v1.8.13 (bursts): conflict-flare reporting budget. A flare's
     *  state (tension, cooldown, memory) still applies to everyone;
     *  only the REPORTING is capped — at most 4 flare lines in one
     *  sim minute, so a morning when seven conflicts cross 70 at
     *  once (seed 20261129 day 30 08:04: 7 MIND + 3 tool-lend SOCIAL
     *  = 10 voice lines, bar 8) reads as a few voices, not a chorus.
     *  Same pattern as W7's NightSenses morning-exhaustion cap
     *  (R14: log by salience). Four, not three: the cap-3 variant
     *  reshuffled seed 77 into an infection wipe (0 founders) while
     *  cap 4 keeps it healthy (6 founders) and still passes bursts
     *  (7 voice on the failing minute; the tail elsewhere reaches 8,
     *  exactly at bar). Persisted, so a reload does not re-spend
     *  the budget in the same minute. */
    public long lastFlareLogMinute = -1;
    public int flaresLoggedThisMinute = 0;

    /** v1.6 customs: how many times each named conflict event has
     *  fired ("praised", "ignored", "counted-supplies",
     *  "thought-of-kids", ...). Diagnostic, persisted — before v1.6
     *  the first four had no call site at all, so this is the proof
     *  the wiring is live. */
    public final Map<String, Integer> conflictEventCounts = new HashMap<>();

    public RelationshipStore() {
        this.rng = new Rng(0x1EAF5A71L);
    }

    /** Seed the store stream from the world seed. Called from the Sim
     *  constructor; the persisted {@code rngState} overwrites this on
     *  load (see {@link #fromJson}). */
    public void reseed(long worldSeed) {
        rng.setState(worldSeed == 0 ? 0x1EAF5A71L : worldSeed ^ 0xB17E5EED5A7711L);
    }

    // ------------------------------------------------------------- seeding

    private static String key(int aId, int bId) {
        return aId + ">" + bId;
    }

    /** Create every missing pair and conflict, in fixed id order. Safe
     *  to call on every access; only fills gaps. */
    public synchronized void ensureSeeded(Sim sim) {
        if (sim == null) return;
        // v2.0: count the people who can have relationships (not babies), so a
        // first birthday fills that child's pairs here and now. Counting
        // everyone meant a running island left the gap until the next
        // newcomer while a reloaded one filled it at once, and the two drifted.
        int cast = 0;
        for (Person q : sim.people) if (q.ageYears > 0) cast++;
        if (seededForCastSize == cast && !pairs.isEmpty()) return;
        for (Person a : sim.people) {
            if (a.ageYears == 0) continue; // babies have no relationships yet
            for (Person b : sim.people) {
                if (b.ageYears == 0 || a.id == b.id) continue;
                if (!pairs.containsKey(key(a.id, b.id))) {
                    pairs.put(key(a.id, b.id), seedPair(a, b));
                }
            }
            if (!conflicts.containsKey(a.id)) {
                conflicts.put(a.id, Conflict.seededConflicts(a));
            }
        }
        seededForCastSize = cast;
    }

    /** Starting texture for one directed pair, read off the seeded
     *  affinity/trust maps plus a small deterministic draw: mostly
     *  neutral, with a little attraction and rivalry so no two pairs
     *  start identical. */
    private Relationship seedPair(Person a, Person b) {
        Relationship r = new Relationship(a.id, b.id);
        r.trust = Relationship.clamp(a.trustTo(b.id));
        double aff = a.affinityTo(b.id);
        r.resentment = Relationship.clamp(Math.max(0, -aff) * 0.5);
        r.gratitude = Relationship.clamp(Math.max(0, aff) * 0.3);
        r.attraction = rng.range(0, 12);
        r.rivalry = Relationship.clamp(Math.max(0, -aff) * 0.3 + rng.range(0, 5));
        r.debt = 0;
        return r;
    }

    // -------------------------------------------------------------- access

    /** The directed relationship A-to-B (creates it if missing). */
    public Relationship relationship(Sim sim, int aId, int bId) {
        ensureSeeded(sim);
        Relationship r = pairs.get(key(aId, bId));
        if (r == null) {
            r = new Relationship(aId, bId);
            pairs.put(key(aId, bId), r);
        }
        return r;
    }

    public Relationship relationship(Sim sim, Person a, Person b) {
        return relationship(sim, a.id, b.id);
    }

    /** All directed pairs FROM this person (for gossip: what they
     *  know about others). Sorted by subject id, so iteration is
     *  deterministic. */
    public List<Relationship> pairsFor(Sim sim, Person a) {
        ensureSeeded(sim);
        List<Relationship> out = new ArrayList<>();
        for (Relationship r : pairs.values()) {
            if (r.aId == a.id) out.add(r);
        }
        out.sort((x, y) -> Integer.compare(x.bId, y.bId));
        return out;
    }

    // ------------------------------------------------------- itemised record
    // v1.8.12 W6 (R5): the WHY behind each pair's numbers. Every
    // note* method below writes one entry as well as moving the
    // texture, so the record and the numbers never disagree.

    /** Record one itemised entry on A's pair with B: the reason WHY.
     *  Capped at 20 entries per pair (oldest leaves); expiry in days.
     *  The same text twice refreshes instead of duplicating. */
    public void noteItem(Sim sim, Person a, Person b, String kind, String text,
                         double weight, int expiryDays) {
        noteItem(sim, a, b, kind, text, weight, expiryDays, "");
    }

    /** As {@link #noteItem(Sim, Person, Person, String, String, double, int)},
     *  with the teller for a gossip copy ("heard from A"). */
    public void noteItem(Sim sim, Person a, Person b, String kind, String text,
                         double weight, int expiryDays, String heardFrom) {
        ensureSeeded(sim);
        if (a == null || b == null || text == null || text.isEmpty()) return;
        Relationship rel = relationship(sim, a, b);
        long now = sim.elapsedMinutes;
        for (RelEntry e : rel.items) {
            if (e.text.equals(text) && e.kind.equals(kind)) {
                e.weight = Mind.clamp(Math.max(e.weight, weight));
                e.expiryMinute = now + (long) expiryDays * Sim.DAY_MINUTES;
                return;
            }
        }
        rel.items.add(new RelEntry(text, kind, weight, now,
                now + (long) expiryDays * Sim.DAY_MINUTES, heardFrom));
        while (rel.items.size() > 20) rel.items.remove(0);
    }

    /** Drop expired itemised entries from every pair. Called daily
     *  from {@code Sim.daily()}. */
    public void pruneItems(Sim sim) {
        if (sim == null) return;
        long now = sim.elapsedMinutes;
        for (Relationship r : pairs.values()) {
            r.items.removeIf(e -> e.isExpired(now));
        }
    }

    /** This person's inner conflicts (seeded on first access). */
    public List<Conflict> conflictsFor(Sim sim, Person p) {
        ensureSeeded(sim);
        List<Conflict> list = conflicts.get(p.id);
        if (list == null) {
            list = new ArrayList<>();
            conflicts.put(p.id, list);
        }
        return list;
    }

    /** One conflict by id, or null. */
    public Conflict conflict(Sim sim, Person p, String conflictId) {
        for (Conflict c : conflictsFor(sim, p)) {
            if (c.id.equals(conflictId)) return c;
        }
        return null;
    }

    // ------------------------------------------------------- bias accessors
    // Thin wrappers so Agent.decide() reads one place. All pure reads.

    public double helpBias(Sim sim, Person a, Person b) {
        return relationship(sim, a, b).helpProbability(a, b);
    }

    public double forgiveBias(Sim sim, Person a, Person b) {
        return relationship(sim, a, b).forgiveProbability(a, b);
    }

    public double confideBias(Sim sim, Person a, Person b) {
        return relationship(sim, a, b).confideProbability(a, b);
    }

    public double avoidBias(Sim sim, Person a, Person b) {
        return relationship(sim, a, b).avoidProbability(a, b);
    }

    /** Share bias, including the actor's faction belief modifier
     *  (sharing factions share more, self-reliant ones hoard). */
    public double shareBias(Sim sim, Person a, Person b) {
        return relationship(sim, a, b).shareProbability(a, b, Faction.shareModifier(sim, a));
    }

    public double spillBias(Sim sim, Person spiller, Person listener, Person about) {
        return relationship(sim, spiller, listener)
                .spillProbability(spiller, relationship(sim, spiller, about));
    }

    // -------------------------------------------------------- event recorders
    // Called by Maturity's event hooks (and, later, by Agent) to keep the
    // texture in step with what actually happened. Each updates both
    // directions of the pair where that makes sense, stamps the
    // interaction minute, and nudges the relevant inner conflicts.

    public void noteSharedWork(Sim sim, Person a, Person b) {
        ensureSeeded(sim);
        long now = sim.elapsedMinutes;
        Relationship ab = relationship(sim, a, b);
        Relationship ba = relationship(sim, b, a);
        ab.noteSharedWork();
        ba.noteSharedWork();
        ab.lastInteractionMinute = now;
        ba.lastInteractionMinute = now;
    }

    public void noteArgument(Sim sim, Person a, Person b) {
        ensureSeeded(sim);
        long now = sim.elapsedMinutes;
        Relationship ab = relationship(sim, a, b);
        Relationship ba = relationship(sim, b, a);
        ab.noteArgument();
        ba.noteArgument();
        ab.lastInteractionMinute = now;
        ba.lastInteractionMinute = now;
        // v1.8.12 W6 (R5): the row joins the itemised record.
        noteItem(sim, a, b, RelEntry.ARGUMENT,
                a.firstName + " argued with " + b.firstName, 50, 14);
        noteConflictEvent(sim, a, "argument");
        noteConflictEvent(sim, b, "argument");
    }

    public void noteFight(Sim sim, Person a, Person b) {
        ensureSeeded(sim);
        long now = sim.elapsedMinutes;
        Relationship ab = relationship(sim, a, b);
        Relationship ba = relationship(sim, b, a);
        ab.noteFight();
        ba.noteFight();
        ab.lastInteractionMinute = now;
        ba.lastInteractionMinute = now;
        noteConflictEvent(sim, a, "fight");
        noteConflictEvent(sim, b, "fight");
    }

    public void noteApology(Sim sim, Person a, Person b) {
        ensureSeeded(sim);
        long now = sim.elapsedMinutes;
        Relationship ab = relationship(sim, a, b);
        Relationship ba = relationship(sim, b, a);
        ab.noteApology();
        ba.noteApology();
        ab.lastInteractionMinute = now;
        ba.lastInteractionMinute = now;
        // v2.0 Phase 2b: the repair itself is recorded on both directed
        // pairs, so the Relationships web can show it.
        noteRepair(sim, a, b, "apology", a);
        // v1.8.12 W6 (R5): the apology joins the itemised record.
        noteItem(sim, a, b, RelEntry.APOLOGY,
                a.firstName + " apologised to " + b.firstName, 40, 21);
        noteConflictEvent(sim, a, "apologized");
    }

    /** v2.0 Phase 2b — record a repair on both directed pairs: the
     *  count, when it happened, what it was, and who did it. Display
     *  only; no numbers move here. */
    public void noteRepair(Sim sim, Person a, Person b, String kind, Person actor) {
        ensureSeeded(sim);
        long now = sim.elapsedMinutes;
        for (Relationship r : new Relationship[]{relationship(sim, a, b), relationship(sim, b, a)}) {
            r.repairs++;
            r.lastRepairMinute = now;
            r.lastRepairKind = kind;
            r.lastRepairById = actor == null ? -1 : actor.id;
        }
    }

    /** v2.0 Phase 2b — visible reconciliation: one line about the
     *  repairs between two people, for the Relationships web. Empty
     *  when nothing has been mended between them. */
    public String repairLine(Sim sim, Person a, Person b) {
        if (a == null || b == null) return "";
        Relationship ab = relationship(sim, a, b);
        Relationship ba = relationship(sim, b, a);
        int total = Math.max(ab.repairs, ba.repairs);
        if (total == 0) return "";
        Relationship latest = ab.lastRepairMinute >= ba.lastRepairMinute ? ab : ba;
        Person actor = sim.getPerson(latest.lastRepairById);
        if (actor == null) return "";
        Person other = latest.lastRepairById == a.id ? b : a;
        String verb = "forgiveness".equals(latest.lastRepairKind) ? "forgave" : "apologised to";
        long day = latest.lastRepairMinute / Sim.DAY_MINUTES + 1;
        String times = total == 1 ? "Mended once" : "Mended " + total + " times";
        return times + " — last: " + actor.firstName + " " + verb + " " + other.firstName
                + " (day " + day + ").";
    }

    /** A did something kind for B (amount: how much it cost / mattered). */
    public void noteKindness(Sim sim, Person a, Person b, double amount) {
        ensureSeeded(sim);
        long now = sim.elapsedMinutes;
        Relationship ab = relationship(sim, a, b);
        Relationship ba = relationship(sim, b, a);
        ab.noteKindnessGiven(amount);
        ba.noteKindnessReceived(amount);
        ab.lastInteractionMinute = now;
        ba.lastInteractionMinute = now;
        // v1.8.12 W6 (R5): the kindness joins the itemised record.
        noteItem(sim, a, b, RelEntry.KINDNESS,
                a.firstName + " was kind to " + b.firstName,
                Math.min(80, 30 + amount), 21);
        noteConflictEvent(sim, a, "helped-someone");
        noteConflictEvent(sim, b, "was-helped");
    }

    /** A rescued B (or pulled them out of real trouble). */
    public void noteRescue(Sim sim, Person rescuer, Person rescued) {
        ensureSeeded(sim);
        long now = sim.elapsedMinutes;
        Relationship ab = relationship(sim, rescuer, rescued);
        Relationship ba = relationship(sim, rescued, rescuer);
        ab.noteRescueGiven();
        ba.noteRescueReceived();
        ab.lastInteractionMinute = now;
        ba.lastInteractionMinute = now;
        noteConflictEvent(sim, rescuer, "helped-someone");
        noteConflictEvent(sim, rescued, "was-helped");
    }

    /** A sat with B and comforted them. */
    public void noteComfort(Sim sim, Person comforter, Person comforted) {
        ensureSeeded(sim);
        long now = sim.elapsedMinutes;
        Relationship ab = relationship(sim, comforter, comforted);
        Relationship ba = relationship(sim, comforted, comforter);
        ab.noteComfortGiven();
        ba.noteComfortReceived();
        ab.lastInteractionMinute = now;
        ba.lastInteractionMinute = now;
        // v1.8.12 W6 (R5): the comfort joins the itemised record.
        noteItem(sim, comforter, comforted, RelEntry.COMFORT,
                comforter.firstName + " sat with " + comforted.firstName, 45, 21);
        noteConflictEvent(sim, comforter, "comforted-someone");
        noteConflictEvent(sim, comforted, "was-comforted");
    }

    /** A and B were intimate. Sometimes (30%) one of them shares a
     *  secret with the other in the quiet afterwards. */
    public void noteIntimacy(Sim sim, Person a, Person b) {
        ensureSeeded(sim);
        long now = sim.elapsedMinutes;
        Relationship ab = relationship(sim, a, b);
        Relationship ba = relationship(sim, b, a);
        ab.noteIntimacy();
        ba.noteIntimacy();
        ab.lastInteractionMinute = now;
        ba.lastInteractionMinute = now;
        if (rng.chance(0.30)) {
            Person teller = rng.chance(0.5) ? a : b;
            Person listener = teller == a ? b : a;
            noteSecretShared(sim, teller, listener, null, null);
        }
    }

    /** Partner found out about cheater + lover. */
    public void noteJealousy(Sim sim, Person partner, Person cheater, Person lover) {
        ensureSeeded(sim);
        long now = sim.elapsedMinutes;
        Relationship pc = relationship(sim, partner, cheater);
        Relationship pl = relationship(sim, partner, lover);
        Relationship cp = relationship(sim, cheater, partner);
        pc.noteJealousy();
        pl.resentment = Relationship.clamp(pl.resentment + 10);
        pl.trust = Relationship.clamp(pl.trust - 8);
        cp.trust = Relationship.clamp(cp.trust - 5);
        pc.lastInteractionMinute = now;
        pl.lastInteractionMinute = now;
        cp.lastInteractionMinute = now;
        noteConflictEvent(sim, partner, "argument");
        noteConflictEvent(sim, cheater, "argument");
    }

    // --------------------------------------------------------------- secrets

    private static final String[] SECRET_TEMPLATES = {
        "what scares {a} most at night",
        "that {a} cries when nobody is looking",
        "how much {a} misses home",
        "that {a} is afraid they will die out here",
        "what {a} did the night the boat went down",
        "that {a} doesn't think they'll ever be rescued",
        "who {a} thinks about when they can't sleep",
        "that {a} stole food once, on the third day, and has felt sick about it since",
    };

    /**
     * Teller confides something private about {@code about} to
     * {@code listener}. If {@code secret} is null, one is drawn from
     * the pool (store RNG). If {@code about} is null, the secret is
     * about the teller themself.
     *
     * <p>Integration fix (v1.4): the secret is learned by the LISTENER —
     * the one who did not know it before — so it is stored on the
     * (listener, about) pair. As written it was stored on (teller,
     * about), which meant a confided secret could never be spilled
     * afterwards: the listener's pair never held it, so
     * {@link #noteSecretSpilled} always returned null after a confide
     * and the whole spill path was dead in live play (0 spills in a
     * 60-day wired run).
     */
    public void noteSecretShared(Sim sim, Person teller, Person listener, Person about, String secret) {
        ensureSeeded(sim);
        if (about == null) about = teller;
        String text = secret;
        if (text == null) {
            text = SECRET_TEMPLATES[rng.nextInt(SECRET_TEMPLATES.length)]
                    .replace("{a}", about.firstName);
        }
        relationship(sim, listener, about).learnSecret(text);
        Relationship tl = relationship(sim, teller, listener);
        Relationship lt = relationship(sim, listener, teller);
        tl.trust = Relationship.clamp(tl.trust + 3);
        lt.trust = Relationship.clamp(lt.trust + 2);
        tl.lastInteractionMinute = sim.elapsedMinutes;
        lt.lastInteractionMinute = sim.elapsedMinutes;
    }

    /** Spiller tells listener one of {@code about}'s secrets (the first
     *  one they know that hasn't been told yet). Returns the secret, or
     *  null if there was nothing to spill. */
    public String noteSecretSpilled(Sim sim, Person spiller, Person about, Person listener) {
        ensureSeeded(sim);
        String told = relationship(sim, spiller, about).spillSecret();
        if (told == null) return null;
        Relationship ab = relationship(sim, about, spiller);
        ab.trust = Relationship.clamp(ab.trust - 12);
        ab.resentment = Relationship.clamp(ab.resentment + 15);
        Relationship sl = relationship(sim, spiller, listener);
        sl.trust = Relationship.clamp(sl.trust + 2);
        sl.lastInteractionMinute = sim.elapsedMinutes;
        ab.lastInteractionMinute = sim.elapsedMinutes;
        return told;
    }

    // ------------------------------------------------------- conflict events

    /** Apply a named event to all of one person's conflicts ("argument",
     *  "failed-physical-work", "craving", "treated-as-fragile", ...).
     *  A flare is logged in the person's own words, in category MIND. */
    public void noteConflictEvent(Sim sim, Person p, String event) {
        ensureSeeded(sim);
        // v1.6 customs: count every named event, so the probe can tell
        // a wired key from a dead one.
        conflictEventCounts.merge(event, 1, Integer::sum);
        for (Conflict c : conflictsFor(sim, p)) {
            if (c.applyEvent(event, sim.elapsedMinutes)) {
                // v1.7.3 sleep coherence: the conflict still flares
                // inside (tension, memory) while the person sleeps, but
                // no MIND line is written — a sleeping person does not
                // argue with themself out loud in the log. The line
                // fires on the next flare while they are awake.
                if (p.activity != Types.Activity.SLEEP) {
                    String line = c.describeLog(sim, p);
                    if (line != null) {
                        if (sim.elapsedMinutes != lastFlareLogMinute) {
                            lastFlareLogMinute = sim.elapsedMinutes;
                            flaresLoggedThisMinute = 0;
                        }
                        if (flaresLoggedThisMinute < 4) {
                            sim.logIfPresent(sim.elapsedMinutes, EventLog.MIND, p.id, line);
                            flaresLoggedThisMinute++;
                        }
                    }
                }
                p.mind.remember(c.name + ".");
            }
        }
    }

    // ------------------------------------------------------------- persistence

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        m.put("rngState", rng.getState());
        // v1.8.12 W6 (R5): gossip cooldown. Absent in older saves.
        m.put("lastGossipMinute", lastGossipMinute);
        // v1.8.13: flare-reporting budget (absent in older saves).
        m.put("lastFlareLogMinute", lastFlareLogMinute);
        m.put("flaresLoggedThisMinute", flaresLoggedThisMinute);
        // v1.6 customs: conflict-event counts (absent in older saves).
        Map<String, Object> cec = new HashMap<>();
        for (Map.Entry<String, Integer> e : conflictEventCounts.entrySet()) cec.put(e.getKey(), e.getValue());
        m.put("conflictEventCounts", cec);
        List<Object> ps = new ArrayList<>();
        for (Relationship r : pairs.values()) ps.add(r.toJson());
        m.put("pairs", ps);
        Map<String, Object> cs = new HashMap<>();
        for (Map.Entry<Integer, List<Conflict>> e : conflicts.entrySet()) {
            List<Object> list = new ArrayList<>();
            for (Conflict c : e.getValue()) list.add(c.toJson());
            cs.put(String.valueOf(e.getKey()), list);
        }
        m.put("conflicts", cs);
        return m;
    }

    @SuppressWarnings("unchecked")
    public void fromJson(Map<String, Object> m) {
        if (m == null || m.isEmpty()) return; // v1.3.0 or earlier save: seed lazily
        if (m.get("rngState") instanceof Number) {
            rng.setState(((Number) m.get("rngState")).longValue());
        }
        // v1.8.12 W6 (R5): absent in older saves.
        lastGossipMinute = Json.lng(m, "lastGossipMinute", -100000);
        // v1.8.13: absent in older saves.
        lastFlareLogMinute = Json.lng(m, "lastFlareLogMinute", -1);
        flaresLoggedThisMinute = Json.integer(m, "flaresLoggedThisMinute", 0);
        pairs.clear();
        conflicts.clear();
        seededForCastSize = -1;
        // v1.6 customs: older saves have no counts yet.
        conflictEventCounts.clear();
        for (Map.Entry<String, Object> e : Json.obj(m, "conflictEventCounts").entrySet()) {
            if (e.getValue() instanceof Number) {
                conflictEventCounts.put(e.getKey(), ((Number) e.getValue()).intValue());
            }
        }
        for (Object o : Json.list(m, "pairs")) {
            if (o instanceof Map) {
                Relationship r = Relationship.fromJson((Map<String, Object>) o);
                if (r.aId >= 0 && r.bId >= 0) pairs.put(key(r.aId, r.bId), r);
            }
        }
        for (Map.Entry<String, Object> e : Json.obj(m, "conflicts").entrySet()) {
            try {
                int pid = Integer.parseInt(e.getKey());
                List<Conflict> list = new ArrayList<>();
                if (e.getValue() instanceof List) {
                    for (Object o : (List<Object>) e.getValue()) {
                        if (o instanceof Map) list.add(Conflict.fromJson((Map<String, Object>) o));
                    }
                }
                conflicts.put(pid, list);
            } catch (NumberFormatException ignored) {
            }
        }
    }
}
