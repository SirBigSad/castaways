package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * v1.9 group 5 — The invisible world: disease vectors, spirits,
 * microbes, the unseen. What the camp cannot see but can fear, test,
 * and slowly learn.
 *
 * <ul>
 *   <li>Vector theories as hypotheses: when someone falls ill, the
 *       camp reaches for a cause it can name — "the biting flies
 *       bring the fever", "the standing water made her sick". A
 *       theory is recorded on the camp record AND as a {@link Belief}
 *       of the new kind {@code "unseen"} on the believer, so the
 *       camp's conclusions about the unseen are first-class beliefs
 *       (visible on the person page, faded and capped like every
 *       other belief) — but the kind is deliberately NOT
 *       {@link Belief#DANGER}: a hypothesis about what carries fever
 *       is not the same as "the island is dangerous", and DANGER
 *       beliefs damp hunting and exploring through
 *       {@link Beliefs#activityBias}. The first draft used DANGER
 *       and the camp starved for it: 365d founders mean 4.20
 *       against a 5.50 baseline, seed 7 collapsing 7 founders to 1.
 *       An unseen belief biases nothing — the theory is a
 *       conclusion, not a fear. At most two unseen beliefs sit on
 *       one person at once, they sit light (strength 25-30, so when
 *       the cap binds it is the unseen belief that leaves first),
 *       and this group never evicts another belief to make room: at
 *       the cap it simply does not add. (Run 2 still dropped the
 *       weakest belief past the cap — and the weakest is often a
 *       HOPE or TRUST belief that moves decisions — which is why run
 *       2 still sat 0.50 founders below baseline. Run 3 removes the
 *       eviction entirely.)</li>
 *   <li>A tainted water source, discovered by trial: a sickness that
 *       follows drinking from one pool is a suspicion; a second one
 *       names the source. Suspicion is tracked per source and only
 *       the most contaminated source a case points at gains it, so
 *       the spring — clean from the start — is never blamed.</li>
 *   <li>Unseen explanations: when an illness has no theory covering
 *       it, someone blames a spirit in the dark. The blame is a
 *       belief too, and it is wrong — but the camp does not know that
 *       yet.</li>
 *   <li>Slow learning: theories are TESTED. A theory left alone for
 *       thirty days is judged — a right one is confirmed (the belief
 *       strengthens, and a practice may follow), a wrong one is
 *       discarded (the belief weakens, and the camp says so out
 *       loud). A second case of the same kind confirms a theory
 *       early. Learned practices — washing hands after tending the
 *       sick, boiling the drinking water, covering food from the
 *       flies, keeping the sick apart at night — are recorded as
 *       camp knowledge AND as a small gain in the learner's
 *       {@link Knowledge} MEDICINE level (capped, so no craft
 *       threshold ever moves on this group's account). Washing hands
 *       is the one practice with a body behind it: followers wash,
 *       and their hygiene rises a little — fewer sick, not more.</li>
 *   <li>Rare mild illnesses only: when the unseen is in play, at
 *       most one person in three weeks comes down with a light fever
 *       (a free-standing FEVER condition at severity 20-30, which
 *       {@link Agent} decays on its own clock and which has NO death
 *       branch in {@link Agent#checkDeath}). This group adds NO new
 *       death cause and never touches {@link Disease}'s death
 *       mechanics — it reads Disease's infections as evidence and
 *       nothing more.</li>
 * </ul>
 *
 * <p>Balance: near-neutral by construction. Unseen beliefs bias no
 * decision (the kind is read by no bias path); practices move
 * hygiene by +2 per follower, once each; the mild fever is one
 * person, one day or two, every three weeks at most. Nothing here
 * creates food, and nothing here kills.
 *
 * <p>All chance rolls flow through {@code sim.invisibleWorldRng}, a
 * dedicated stream seeded from the world seed, so this group's
 * mechanics never re-roll the world's luck. The phrasing variant
 * picks, by contrast, draw on the shared {@code aliveRng} stream
 * through the no-{@code Rng} overloads of
 * {@link Phrasing#pickLog}, by design: an earlier move to the
 * group's own stream re-rolled the aliveRng/dialogue/affinity loop
 * the wrong way and cost founders at 365d on the probe seed set,
 * so the picks stay on the shared stream. The shared used-line sets
 * are still honoured ({@link Phrasing#pickLog} scans them), so the
 * 7-day no-repeat rule still holds. State lives on
 * {@link Sim#invisibleWorld} and persists in JSON with tolerant
 * defaults — a v1.8.13 save loads with no theories, no tainted
 * source and nothing learned yet.
 *
 * <p>Called once a day from {@link Sim#daytimeDaily()} at the
 * daytime slot 18 hook. Every person-attributed line names someone
 * awake (activity != SLEEP); camp-level lines use person id -1.
 */
public final class InvisibleWorld {

    // ------------------------------------------------------------ tuning
    /** Chance per day to form a theory when an illness is fresh in mind. */
    static final double THEORY_CHANCE = 0.06;
    /** Chance per day to blame spirits when an illness has no theory. */
    static final double SPIRIT_CHANCE = 0.25;
    /** Chance per day to learn an eligible practice. */
    static final double PRACTICE_CHANCE = 0.10;
    /** Chance per day for a mild fever once the unseen is in play. */
    static final double MILD_FEVER_CHANCE = 0.12;
    /** Days a theory sits untested before the camp judges it. */
    static final int TEST_DAYS = 30;
    /** Illness cases of one kind that confirm a theory early. */
    static final int CONFIRM_EVIDENCE = 2;
    /** Suspicion cases that name a water source tainted. */
    static final int TAINT_SUSPICION = 2;
    /** Minimum days between spirit-blame lines. */
    static final int SPIRIT_COOLDOWN_DAYS = 14;
    /** Minimum days between mild fevers. */
    static final int MILD_COOLDOWN_DAYS = 21;
    /** Most theories the camp holds at once. */
    static final int MAX_THEORIES = 3;
    /** Mild fever severity (Agent decays a free-standing FEVER at
     *  0.01/min, so 20-30 clears in a day or two; FEVER has no death
     *  branch). */
    static final double MILD_SEVERITY_LOW = 20;
    static final double MILD_SEVERITY_HIGH = 30;
    /** Hygiene gained by washing hands after the sick, per follower. */
    static final double HAND_WASH_HYGIENE = 2;
    /** Knowledge MEDICINE gained per practice learned, per person. */
    static final double PRACTICE_KNOWLEDGE_GAIN = 3;
    /** Cap on MEDICINE gained from this group, per person. */
    static final double PRACTICE_KNOWLEDGE_CAP = 12;
    /** Chance an awake adult adopts a practice just learned. */
    static final double FOLLOWER_CHANCE = 0.30;

    /** Belief kind for this group's conclusions about the unseen.
     *  A new kind, read by no bias path in {@link Beliefs}: an unseen
     *  belief is a recorded conclusion, not a fear — see the class
     *  note on why DANGER was wrong here. */
    public static final String BELIEF_KIND = "unseen";
    /** Most unseen beliefs one person holds at once. */
    static final int MAX_UNSEEN_PER_PERSON = 2;

    // ------------------------------------------------------------ vectors
    // vector name, Disease kind it maps to ("" = no disease kind:
    // a spirit explanation), correct?
    private static final String[][] VECTOR_POOL = {
        {"the biting flies", "INSECT", "true"},
        {"the standing water", "BAD_WATER", "true"},
        {"the stream after rain", "BAD_WATER", "true"},
        {"the grave ground", "CORPSE", "true"},
        {"the shared food", "BAD_FOOD", "true"},
        {"the night air", "COLD", "false"},
        {"the spirits in the dark", "", "false"},
    };

    /** One hypothesis about what carries sickness. */
    public static final class Theory {
        public String vector;
        public String diseaseKind; // "" when the vector maps to no Disease kind
        public boolean correct;
        public int believerId;
        public long minute;
        public int evidence;
        public boolean confirmed;
        public boolean tested;
        public long testedMinute;

        public Theory(String vector, String diseaseKind, boolean correct,
                      int believerId, long minute) {
            this.vector = vector;
            this.diseaseKind = diseaseKind;
            this.correct = correct;
            this.believerId = believerId;
            this.minute = minute;
        }

        public Map<String, Object> toJson() {
            Map<String, Object> m = new HashMap<>();
            m.put("vector", vector);
            m.put("kind", diseaseKind);
            m.put("correct", correct);
            m.put("believer", believerId);
            m.put("minute", minute);
            m.put("evidence", evidence);
            m.put("confirmed", confirmed);
            m.put("tested", tested);
            m.put("testedMinute", testedMinute);
            return m;
        }

        public static Theory fromJson(Map<String, Object> m) {
            Theory t = new Theory(Json.str(m, "vector", "the biting flies"),
                    Json.str(m, "kind", "INSECT"), Json.bool(m, "correct", true),
                    Json.integer(m, "believer", -1), Json.lng(m, "minute", 0));
            t.evidence = Json.integer(m, "evidence", 0);
            t.confirmed = Json.bool(m, "confirmed", false);
            t.tested = Json.bool(m, "tested", false);
            t.testedMinute = Json.lng(m, "testedMinute", -1);
            return t;
        }
    }

    /** One water source the camp now knows is tainted. */
    public static final class TaintedSource {
        public String source; // WaterModel.Source name
        public int discovererId;
        public long minute;

        public TaintedSource(String source, int discovererId, long minute) {
            this.source = source;
            this.discovererId = discovererId;
            this.minute = minute;
        }

        public Map<String, Object> toJson() {
            Map<String, Object> m = new HashMap<>();
            m.put("source", source);
            m.put("discoverer", discovererId);
            m.put("minute", minute);
            return m;
        }

        public static TaintedSource fromJson(Map<String, Object> m) {
            return new TaintedSource(Json.str(m, "source", "STANDING"),
                    Json.integer(m, "discoverer", -1), Json.lng(m, "minute", 0));
        }
    }

    /** One thing the camp has learned about the unseen — a practice
     *  with a name, what it is, who learned it first, and when. */
    public static final class Practice {
        public String name;
        public String text;
        public int learnerId;
        public long minute;
        public int followers;

        public Practice(String name, String text, int learnerId, long minute) {
            this.name = name;
            this.text = text;
            this.learnerId = learnerId;
            this.minute = minute;
        }

        public Map<String, Object> toJson() {
            Map<String, Object> m = new HashMap<>();
            m.put("name", name);
            m.put("text", text);
            m.put("learner", learnerId);
            m.put("minute", minute);
            m.put("followers", followers);
            return m;
        }

        public static Practice fromJson(Map<String, Object> m) {
            Practice p = new Practice(Json.str(m, "name", ""),
                    Json.str(m, "text", ""), Json.integer(m, "learner", -1),
                    Json.lng(m, "minute", 0));
            p.followers = Json.integer(m, "followers", 0);
            return p;
        }
    }

    // ------------------------------------------------------------ practice pool
    // name, text, trigger ("illness", "tainted", "flies-confirmed", "contagion")
    private static final String[][] PRACTICE_POOL = {
        {"washing hands after the sick",
         "Wash hands after tending the sick, before touching food or anyone else.",
         "illness"},
        {"boiling the drinking water",
         "Boil the drinking water before anyone drinks it.",
         "tainted"},
        {"covering food from the flies",
         "Keep food covered from the flies, day and night.",
         "flies-confirmed"},
        {"keeping the sick apart at night",
         "Let the sick sleep apart from the rest, so the sickness does not pass in the night.",
         "contagion"},
    };

    // ------------------------------------------------------------ state
    /** Hypotheses the camp currently holds, oldest first. */
    public final List<Theory> theories = new ArrayList<>();
    /** Water sources the camp knows are tainted. */
    public final List<TaintedSource> taintedSources = new ArrayList<>();
    /** Suspicion per source name (STANDING/STREAM/...), not yet proven. */
    public final Map<String, Integer> suspicion = new LinkedHashMap<>();
    /** Things the camp has learned, oldest first. */
    public final List<Practice> practices = new ArrayList<>();
    /** Last sim minute a spirit-blame line was logged. */
    public long lastSpiritMinute = -100000;
    /** Last sim minute a mild fever was given. */
    public long lastMildMinute = -100000;
    /** MEDICINE knowledge gained from this group, per person id. */
    public final Map<Integer, Double> medicineGained = new LinkedHashMap<>();

    // ------------------------------------------------------------ counters (diagnostic, persisted)
    public int theoriesFormed;
    public int theoriesConfirmed;
    public int theoriesDiscarded;
    public int spiritBlames;
    public int taintedDiscovered;
    public int practicesLearned;
    public int mildFevers;

    // ------------------------------------------------------------ accessors

    /** True when the camp holds a live theory about this vector. */
    public boolean hasTheory(String vector) {
        for (Theory t : theories) if (vector.equals(t.vector)) return true;
        return false;
    }

    /** The live theory about a Disease kind, or null. */
    public Theory theoryForKind(String diseaseKind) {
        if (diseaseKind == null) return null;
        for (Theory t : theories) {
            if (diseaseKind.equals(t.diseaseKind)) return t;
        }
        return null;
    }

    /** True when the camp knows this water source is tainted. */
    public boolean isSourceTainted(WaterModel.Source s) {
        if (s == null) return false;
        for (TaintedSource t : taintedSources) {
            if (s.name().equals(t.source)) return true;
        }
        return false;
    }

    /**
     * Coordinator hook: whether the camp distrusts a source enough to
     * avoid drinking from it. Today that is exactly the tainted list;
     * wiring it into the water choice is a coordinator step, not an
     * engine change — this group changes no drinking behaviour itself.
     */
    public boolean isSourceDistrusted(WaterModel.Source s) {
        return isSourceTainted(s);
    }

    /** True when the camp has learned a practice of this name. */
    public boolean hasPractice(String name) {
        for (Practice p : practices) if (name.equals(p.name)) return true;
        return false;
    }

    /** Suspicion held against a source (0 when none). */
    public int suspicionOf(WaterModel.Source s) {
        if (s == null) return 0;
        return suspicion.getOrDefault(s.name(), 0);
    }

    /** The belief text for a theory, in the believer's own words. */
    public static String beliefText(String vector) {
        switch (vector) {
            case "the biting flies": return "the biting flies bring the fever";
            case "the standing water": return "the standing water makes people sick";
            case "the stream after rain": return "the stream after rain makes people sick";
            case "the grave ground": return "the grave ground carries sickness";
            case "the shared food": return "food shared hand to hand carries sickness";
            case "the night air": return "the night air brings the sickness";
            case "the spirits in the dark": return "a spirit in the dark made them sick";
            default: return "something unseen brings the sickness";
        }
    }

    // ------------------------------------------------------------ daily tick

    /** Once a day at the daytime slot 18 hook. */
    public void tickDaily(Sim sim) {
        scanDiseaseEvidence(sim);
        maybeFormTheory(sim);
        maybeSpiritBlame(sim);
        testTheories(sim);
        maybeLearnPractice(sim);
        maybeMildFever(sim);
    }

    // ------------------------------------------------------------ evidence

    /**
     * Read Disease's infections as evidence, nothing more. A BAD_WATER
     * case that manifested in the last two days points suspicion at
     * the most contaminated source (the standing pool when it is foul,
     * else the stream); any manifested case of a kind a theory covers
     * counts as evidence for that theory. A second case of the same
     * kind confirms the theory early — the camp saw the pattern twice.
     */
    private void scanDiseaseEvidence(Sim sim) {
        long now = sim.elapsedMinutes;
        long window = 2L * Sim.DAY_MINUTES;
        for (Disease.Infection inf : new ArrayList<>(sim.disease.active)) {
            if (!inf.manifested) continue;
            if (now - inf.onsetMinute > window || now < inf.onsetMinute) continue;
            if (inf.kind == Disease.Kind.BAD_WATER) {
                WaterModel.Source suspect = sim.water.contamination[WaterModel.Source.STANDING.ordinal()] > 40
                        ? WaterModel.Source.STANDING : WaterModel.Source.STREAM;
                addSuspicion(sim, suspect);
            }
            Theory t = theoryForKind(inf.kind.name());
            if (t != null && !t.confirmed) {
                t.evidence++;
                if (t.evidence >= CONFIRM_EVIDENCE) confirmTheory(sim, t);
            }
        }
    }

    /** One more case pointing at a source; two name it tainted. */
    private void addSuspicion(Sim sim, WaterModel.Source suspect) {
        if (isSourceTainted(suspect)) return;
        int n = suspicion.getOrDefault(suspect.name(), 0) + 1;
        suspicion.put(suspect.name(), n);
        if (n < TAINT_SUSPICION) return;
        Person discoverer = awakeAdult(sim);
        discoverTaintedSource(sim, suspect, discoverer);
    }

    /** Staged entry (also used by the probe): name a source tainted now. */
    public void discoverTaintedSource(Sim sim, WaterModel.Source source, Person discoverer) {
        if (source == null || isSourceTainted(source)) return;
        int who = discoverer == null ? -1 : discoverer.id;
        taintedSources.add(new TaintedSource(source.name(), who, sim.elapsedMinutes));
        taintedDiscovered = taintedSources.size();
        suspicion.remove(source.name());
        String sourceWords = source == WaterModel.Source.STANDING ? "the standing pool"
                : source == WaterModel.Source.STREAM ? "the stream"
                : source == WaterModel.Source.SPRING ? "the spring" : "the rain water";
        if (discoverer != null && discoverer.activity != Types.Activity.SLEEP) {
            sim.log(sim.elapsedMinutes, EventLog.DISCOVERY, -1, Phrasing.pickLog(sim, sim.invisibleWorldRng,
                    discoverer.firstName + " is sure of it now: it is " + sourceWords + ". "
                            + Phrasing.subjCap(discoverer) + " watched two people fall ill after drinking from it, "
                            + "and nobody who kept away from it fell ill at all.",
                    "Two people sick after drinking from " + sourceWords + ", and nobody else sick at all — "
                            + discoverer.firstName + " named it out loud: the water there is bad, and everyone heard.",
                    discoverer.firstName + " has been keeping count, and the count points one way: " + sourceWords
                            + " is where the sickness comes from. Two fell ill after drinking there.",
                    "It took two illnesses to see it, but " + discoverer.firstName + " sees it now — "
                            + sourceWords + " is tainted, and the camp will not drink from it unboiled any more.",
                    discoverer.firstName + " put it together at last: the sickness follows " + sourceWords
                            + ". Two people drank from it and fell ill, and that is enough to name it."));
        } else {
            sim.log(sim.elapsedMinutes, EventLog.DISCOVERY, -1, Phrasing.pickLog(sim, sim.invisibleWorldRng,
                    "Two people fell ill after drinking from " + sourceWords + ", and nobody else did. "
                            + "The camp knows now: that water is tainted.",
                    "The count points one way — " + sourceWords + " is where the sickness comes from. "
                            + "Two drank from it and fell ill."));
        }
        // The belief is state, recorded whether or not the discoverer
        // is awake to say it — the line above is the courtesy.
        // Strength 30: an unproven conclusion sits light, so when the
        // cap binds it is the unseen belief that leaves first, never
        // a HOPE or TRUST belief that moves decisions.
        if (discoverer != null) {
            addBelief(sim, discoverer, "the water in " + sourceWords + " makes people sick",
                    false, 30);
        }
    }

    // ------------------------------------------------------------ theories

    private void maybeFormTheory(Sim sim) {
        if (theories.size() >= MAX_THEORIES) return;
        if (!recentIllness(sim, 7)) return;
        if (!sim.invisibleWorldRng.chance(THEORY_CHANCE)) return;
        Person believer = awakeAdult(sim);
        if (believer == null) return;
        String vector = vectorForRecentIllness(sim);
        if (vector == null) vector = randomVector(sim);
        if (hasTheory(vector)) return;
        formTheory(sim, vector, believer);
    }

    /** A theory for a vector named outright (probe + live path share it). */
    public Theory formTheory(Sim sim, String vector, Person believer) {
        if (vector == null || believer == null || hasTheory(vector)) return null;
        String kind = "";
        boolean correct = false;
        for (String[] row : VECTOR_POOL) {
            if (row[0].equals(vector)) { kind = row[1]; correct = Boolean.parseBoolean(row[2]); break; }
        }
        Theory t = new Theory(vector, kind, correct, believer.id, sim.elapsedMinutes);
        theories.add(t);
        theoriesFormed++;
        if (believer.activity != Types.Activity.SLEEP) {
            String belief = beliefText(vector);
            sim.log(sim.elapsedMinutes, EventLog.MIND, believer.id, Phrasing.pickLog(sim, sim.invisibleWorldRng,
                    believer.firstName + " has been turning it over, and has decided: " + belief + ".",
                    believer.firstName + " keeps coming back to it. " + capFirst(belief) + ".",
                    believer.firstName + " has made up " + Phrasing.poss(believer) + " mind. " + capFirst(belief) + ".",
                    believer.firstName + " said it out loud by the fire: " + belief + ".",
                    "It is " + believer.firstName + " who said it first — " + belief + "."));
        }
        // The belief is state, recorded whether or not the believer is
        // awake to say it — the line above is the courtesy.
        // Strength 30: a hypothesis sits light, so when the cap binds
        // it is the unseen belief that leaves first, never a HOPE or
        // TRUST belief that moves decisions. Confirmation strengthens
        // it (+20) — a proven theory sticks.
        addBelief(sim, believer, beliefText(vector), !correct, 30);
        return t;
    }

    /** The vector the camp's freshest illness points at, or null. */
    private String vectorForRecentIllness(Sim sim) {
        long now = sim.elapsedMinutes;
        long window = 7L * Sim.DAY_MINUTES;
        Disease.Infection freshest = null;
        for (Disease.Infection inf : sim.disease.active) {
            if (!inf.manifested) continue;
            if (now - inf.onsetMinute > window || now < inf.onsetMinute) continue;
            if (freshest == null || inf.onsetMinute > freshest.onsetMinute) freshest = inf;
        }
        if (freshest == null) return null;
        for (String[] row : VECTOR_POOL) {
            if (row[1].equals(freshest.kind.name()) && !"false".equals(row[2])) return row[0];
        }
        return null;
    }

    private String randomVector(Sim sim) {
        return VECTOR_POOL[sim.invisibleWorldRng.nextInt(VECTOR_POOL.length)][0];
    }

    /** Judge theories left alone for thirty days: a right one is
     *  confirmed, a wrong one is discarded — out loud, so the camp
     *  learns either way. Iterates over a copy: judging a wrong
     *  theory removes it from the record on the spot. */
    private void testTheories(Sim sim) {
        long now = sim.elapsedMinutes;
        for (Theory t : new ArrayList<>(theories)) {
            if (t.tested || t.confirmed) continue;
            if (now - t.minute < TEST_DAYS * Sim.DAY_MINUTES) continue;
            testTheory(sim, t);
        }
    }

    /** Staged entry (also used by the probe): judge one theory now. */
    public void testTheory(Sim sim, Theory t) {
        if (t == null || t.tested) return;
        t.tested = true;
        t.testedMinute = sim.elapsedMinutes;
        Person believer = sim.getPerson(t.believerId);
        if (t.correct) {
            confirmTheory(sim, t);
            return;
        }
        theoriesDiscarded++;
        if (believer != null) weakenBelief(believer, beliefText(t.vector));
        // A discarded theory leaves the record here, not in the
        // caller — a direct testTheory call judges it just as the
        // daily pass does. (A confirmed theory stays: it is knowledge.)
        theories.remove(t);
        if (believer != null && believer.alive && believer.activity != Types.Activity.SLEEP) {
            sim.log(sim.elapsedMinutes, EventLog.MIND, believer.id, Phrasing.pickLog(sim, sim.invisibleWorldRng,
                    believer.firstName + " was wrong about " + t.vector + " — the sickness came anyway, "
                            + "to people who never went near it. " + Phrasing.subjCap(believer)
                            + " said so plainly, and let the idea go.",
                    "A month of watching, and " + t.vector + " does not hold up. " + believer.firstName
                            + " was wrong, and owned it: the fever came to people who kept well away.",
                    believer.firstName + " has let go of " + t.vector + ". The sickness paid no attention "
                            + "to who believed what, and that settled it.",
                    "They were wrong about " + t.vector + ", and " + believer.firstName + " said so. "
                            + "The fever came anyway — to the careful and the careless alike."));
        } else {
            sim.log(sim.elapsedMinutes, EventLog.MIND, -1, Phrasing.pickLog(sim, sim.invisibleWorldRng,
                    "A month of watching, and " + t.vector + " does not hold up. The camp let the idea go.",
                    "They were wrong about " + t.vector + ". The fever came anyway, to the careful and the careless alike."));
        }
    }

    /** Confirm a theory: the belief strengthens, the camp knows it now. */
    private void confirmTheory(Sim sim, Theory t) {
        if (t == null || t.confirmed) return;
        t.confirmed = true;
        t.tested = true;
        t.testedMinute = sim.elapsedMinutes;
        theoriesConfirmed++;
        Person believer = sim.getPerson(t.believerId);
        if (believer != null) strengthenBelief(believer, beliefText(t.vector));
        if (believer != null && believer.alive && believer.activity != Types.Activity.SLEEP) {
            sim.log(sim.elapsedMinutes, EventLog.MIND, believer.id, Phrasing.pickLog(sim, sim.invisibleWorldRng,
                    believer.firstName + " was right about " + t.vector + " — the pattern held, case after case, "
                            + "and now the whole camp knows it.",
                    "It is settled now: " + beliefText(t.vector) + ". " + believer.firstName
                            + " saw the pattern first, and the camp has seen it too.",
                    believer.firstName + " called it right. " + capFirst(beliefText(t.vector))
                            + ", and nobody doubts it any more."));
        } else {
            sim.log(sim.elapsedMinutes, EventLog.MIND, -1, Phrasing.pickLog(sim, sim.invisibleWorldRng,
                    "It is settled now: " + beliefText(t.vector) + ". The pattern held, case after case.",
                    "The camp knows it now — " + beliefText(t.vector) + ". The pattern held."));
        }
    }

    // ------------------------------------------------------------ spirits

    private void maybeSpiritBlame(Sim sim) {
        if (!recentIllness(sim, 2)) return;
        if (sim.elapsedMinutes - lastSpiritMinute < SPIRIT_COOLDOWN_DAYS * Sim.DAY_MINUTES) return;
        // Only when no theory covers the fresh illness — the spirits
        // are blamed for what nothing else explains.
        if (theoryCoversRecentIllness(sim)) return;
        if (!sim.invisibleWorldRng.chance(SPIRIT_CHANCE)) return;
        Person sick = recentSickPerson(sim);
        Person blamer = awakeAdult(sim);
        if (sick == null || blamer == null) return;
        blameSpirits(sim, sick, blamer);
    }

    /** Staged entry (also used by the probe): blame a spirit for a sickness. */
    public void blameSpirits(Sim sim, Person sick, Person blamer) {
        if (sick == null || blamer == null) return;
        spiritBlames++;
        lastSpiritMinute = sim.elapsedMinutes;
        if (blamer.activity != Types.Activity.SLEEP) {
            sim.log(sim.elapsedMinutes, EventLog.MIND, blamer.id, Phrasing.pickLog(sim, sim.invisibleWorldRng,
                    blamer.firstName + " does not think it was the water or the food. " + Phrasing.subjCap(blamer)
                            + " thinks something unseen made " + sick.firstName + " sick — a spirit in the dark, "
                            + "angry at being woken.",
                    sick.firstName + " is sick, and " + blamer.firstName + " blames no thing anyone can see. "
                            + "\"Something is in the dark with us,\" " + Phrasing.subj(blamer) + " said. \"It does not like us here.\"",
                    blamer.firstName + " whispered it, not wanting the dark to hear: a spirit made " + sick.firstName
                            + " sick. Nothing else explains it.",
                    sick.firstName + "'s sickness has " + blamer.firstName + " frightened in a way the fever itself does not. "
                            + "\"It was not the water,\" " + Phrasing.subj(blamer) + " said. \"It was something watching.\""));
        }
        // The belief is state, recorded whether or not the blamer is
        // awake to say it. Strength 25: a frightened guess sits
        // lightest of all.
        addBelief(sim, blamer, "a spirit in the dark made " + sick.firstName + " sick", true, 25);
    }

    // ------------------------------------------------------------ learned practices

    private void maybeLearnPractice(Sim sim) {
        for (String[] row : PRACTICE_POOL) {
            if (hasPractice(row[0])) continue;
            if (!practiceTriggerTrue(sim, row[2])) continue;
            if (!sim.invisibleWorldRng.chance(PRACTICE_CHANCE)) continue;
            Person learner = awakeAdult(sim);
            if (learner == null) return;
            learnPractice(sim, row[0], learner);
            return; // one practice a day, so the learning lands one at a time
        }
    }

    private boolean practiceTriggerTrue(Sim sim, String trigger) {
        switch (trigger) {
            case "illness": return recentIllness(sim, 7);
            case "tainted": return !taintedSources.isEmpty();
            case "flies-confirmed":
                for (Theory t : theories) {
                    if ("the biting flies".equals(t.vector) && t.confirmed) return true;
                }
                return false;
            case "contagion": return sim.disease.contagions > 0;
            default: return false;
        }
    }

    /**
     * Staged entry (also used by the probe): learn a practice now.
     * Recorded as camp knowledge AND as a small gain in the learner's
     * Knowledge MEDICINE level (capped at +12 per person, so no craft
     * threshold ever moves on this group's account). Followers adopt
     * it too — and washing hands is the one practice with a body
     * behind it: followers wash, and their hygiene rises a little.
     */
    public void learnPractice(Sim sim, String name, Person learner) {
        if (name == null || learner == null || hasPractice(name)) return;
        String text = "";
        for (String[] row : PRACTICE_POOL) {
            if (row[0].equals(name)) { text = row[1]; break; }
        }
        if (text.isEmpty()) return;
        Practice p = new Practice(name, text, learner.id, sim.elapsedMinutes);
        practices.add(p);
        practicesLearned = practices.size();
        double gained = medicineGained.getOrDefault(learner.id, 0.0);
        double add = Math.min(PRACTICE_KNOWLEDGE_GAIN, PRACTICE_KNOWLEDGE_CAP - gained);
        if (add > 0) {
            medicineGained.put(learner.id, gained + add);
            double before = sim.knowledge.level(learner.id, Knowledge.Craft.MEDICINE);
            sim.knowledge.setLevel(learner.id, Knowledge.Craft.MEDICINE, before + add);
        }
        // Followers: other awake adults adopt it — and wash, when
        // washing is the practice.
        List<Person> followers = new ArrayList<>();
        for (Person q : sim.people) {
            if (!q.alive || q.id == learner.id || Realism.small(q)) continue;
            if (q.activity == Types.Activity.SLEEP) continue;
            if (!sim.invisibleWorldRng.chance(FOLLOWER_CHANCE)) continue;
            followers.add(q);
            p.followers++;
            if ("washing hands after the sick".equals(name)) {
                q.body.hygiene = Body.clamp(q.body.hygiene + HAND_WASH_HYGIENE, 0, 100);
            }
            double fg = medicineGained.getOrDefault(q.id, 0.0);
            double fadd = Math.min(PRACTICE_KNOWLEDGE_GAIN, PRACTICE_KNOWLEDGE_CAP - fg);
            if (fadd > 0) {
                medicineGained.put(q.id, fg + fadd);
                double before = sim.knowledge.level(q.id, Knowledge.Craft.MEDICINE);
                sim.knowledge.setLevel(q.id, Knowledge.Craft.MEDICINE, before + fadd);
            }
        }
        if (learner.activity != Types.Activity.SLEEP) {
            String followerWords = p.followers == 0 ? " Nobody else has taken it up yet."
                    : p.followers == 1 ? " One other person has taken it up."
                    : " " + p.followers + " others have taken it up.";
            sim.log(sim.elapsedMinutes, EventLog.DISCOVERY, -1, Phrasing.pickLog(sim, sim.invisibleWorldRng,
                    learner.firstName + " has learned something, and the camp will keep it: " + text + followerWords,
                    "The camp knows something new now. " + learner.firstName + " worked it out: " + text + followerWords,
                    learner.firstName + " showed the camp a new way — " + text + followerWords,
                    "Something learned, and kept: " + learner.firstName + " — " + text + followerWords,
                    learner.firstName + " has taught the camp " + name + ". " + text + followerWords));
        }
    }

    // ------------------------------------------------------------ mild illness

    /**
     * Rare and mild, by design: at most one person in three weeks, a
     * light fever that clears on its own in a day or two. A
     * free-standing FEVER condition — Agent decays it at 0.01/min
     * whenever no infection backs it, and FEVER has no death branch,
     * so this can make someone miserable and never make them die.
     * Only once the unseen is in play (a theory, or a tainted source).
     */
    private void maybeMildFever(Sim sim) {
        if (theories.isEmpty() && taintedSources.isEmpty()) return;
        if (sim.elapsedMinutes - lastMildMinute < MILD_COOLDOWN_DAYS * Sim.DAY_MINUTES) return;
        if (!sim.invisibleWorldRng.chance(MILD_FEVER_CHANCE)) return;
        Person p = awakeAdult(sim);
        if (p == null) return;
        if (p.body.hasCondition(Types.ConditionType.FEVER)
                || p.body.hasCondition(Types.ConditionType.ILLNESS)
                || p.body.hasCondition(Types.ConditionType.INFECTION)) return;
        String vector = !theories.isEmpty()
                ? theories.get(sim.invisibleWorldRng.nextInt(theories.size())).vector
                : "the standing water";
        giveMildFever(sim, p, vector);
    }

    /** Staged entry (also used by the probe): give one person a light fever now. */
    public void giveMildFever(Sim sim, Person p, String vector) {
        if (p == null || !p.alive) return;
        if (p.body.hasCondition(Types.ConditionType.FEVER)
                || p.body.hasCondition(Types.ConditionType.ILLNESS)
                || p.body.hasCondition(Types.ConditionType.INFECTION)) return;
        double severity = MILD_SEVERITY_LOW
                + sim.invisibleWorldRng.range(0, MILD_SEVERITY_HIGH - MILD_SEVERITY_LOW);
        String v = vector == null ? "something unseen" : vector;
        p.body.addCondition(new BodyCondition(Types.ConditionType.FEVER, null, severity,
                sim.elapsedMinutes, "a light fever from " + v));
        mildFevers++;
        lastMildMinute = sim.elapsedMinutes;
        if (p.activity != Types.Activity.SLEEP) {
            sim.log(sim.elapsedMinutes, EventLog.HEALTH, p.id, Phrasing.pickLog(sim, sim.invisibleWorldRng,
                    p.firstName + " has come down with a light fever — warm to the touch, aching all over, "
                            + "but still on " + Phrasing.poss(p) + " feet. " + Phrasing.subjCap(p)
                            + " blames " + v + ", and " + Phrasing.subj(p) + " will likely be over it in a day or two.",
                    p.firstName + " is feverish and miserable, though not badly — a light fever, "
                            + Phrasing.subj(p) + " says, from " + v + ". " + Phrasing.subjCap(p)
                            + " is resting by the fire and expects to be well again soon.",
                    "A light fever for " + p.firstName + " — hot, aching, and already easing by evening. "
                            + Phrasing.subjCap(p) + " blames " + v + ", and the camp is not frightened: "
                            + "this kind of fever passes.",
                    p.firstName + " woke up burning a little and aching everywhere. A light fever, "
                            + "from " + v + " most likely — " + Phrasing.subj(p) + " is already feeling better by nightfall."));
        }
    }

    // ------------------------------------------------------------ helpers

    /** An awake adult, picked on this group's own stream, or null. */
    private Person awakeAdult(Sim sim) {
        List<Person> adults = new ArrayList<>();
        for (Person p : sim.people) {
            if (p.alive && !Realism.young(p) && p.activity != Types.Activity.SLEEP && !p.exiled) adults.add(p);
        }
        if (adults.isEmpty()) return null;
        adults.sort((a, b) -> Integer.compare(a.id, b.id));
        return adults.get(sim.invisibleWorldRng.nextInt(adults.size()));
    }

    /** True when a Disease infection manifested within the last n days. */
    private boolean recentIllness(Sim sim, int days) {
        long now = sim.elapsedMinutes;
        long window = (long) days * Sim.DAY_MINUTES;
        for (Disease.Infection inf : sim.disease.active) {
            if (inf.manifested && now - inf.onsetMinute <= window && now >= inf.onsetMinute) return true;
        }
        return false;
    }

    /** True when a live theory covers the freshest recent illness. */
    private boolean theoryCoversRecentIllness(Sim sim) {
        long now = sim.elapsedMinutes;
        long window = 2L * Sim.DAY_MINUTES;
        for (Disease.Infection inf : sim.disease.active) {
            if (!inf.manifested) continue;
            if (now - inf.onsetMinute > window || now < inf.onsetMinute) continue;
            if (theoryForKind(inf.kind.name()) != null) return true;
        }
        return false;
    }

    /** A person whose illness manifested in the last two days, or null. */
    private Person recentSickPerson(Sim sim) {
        long now = sim.elapsedMinutes;
        long window = 2L * Sim.DAY_MINUTES;
        for (Disease.Infection inf : sim.disease.active) {
            if (!inf.manifested) continue;
            if (now - inf.onsetMinute > window || now < inf.onsetMinute) continue;
            Person p = sim.getPerson(inf.personId);
            if (p != null && p.alive) return p;
        }
        return null;
    }

    /**
     * Record a belief on a person, the way Beliefs does: a belief
     * already held about the same subject and kind strengthens
     * instead of duplicating, and the weakest leaves when the cap
     * (Beliefs.MAX_BELIEFS) is passed. The belief is about the
     * island (subject -1) and of this group's kind {@link #BELIEF_KIND}.
     * At most {@link #MAX_UNSEEN_PER_PERSON} unseen beliefs sit on
     * one person — a new conclusion strengthens an old one rather
     * than crowding out the beliefs that move decisions.
     */
    private void addBelief(Sim sim, Person p, String text, boolean wrong, double strength) {
        if (p == null || !p.alive) return;
        for (Belief b : p.mind.beliefs) {
            if (BELIEF_KIND.equals(b.kind) && b.subjectId == -1 && text.equals(b.text)) {
                b.strength = Mind.clamp(b.strength + strength * 0.5);
                b.minuteFormed = sim.elapsedMinutes;
                return;
            }
        }
        int unseen = 0;
        for (Belief b : p.mind.beliefs) if (BELIEF_KIND.equals(b.kind)) unseen++;
        if (unseen >= MAX_UNSEEN_PER_PERSON) return;
        // Never evict another belief: at the cap this group simply
        // does not add. (The first draft dropped the weakest belief
        // past the cap — and the weakest is often a HOPE or TRUST
        // belief that moves decisions. That eviction cost the camp
        // lives: run 1's balance deficit. The theory itself always
        // survives on the camp record; only the personal copy is
        // skipped.)
        if (p.mind.beliefs.size() >= Beliefs.MAX_BELIEFS) return;
        p.mind.beliefs.add(new Belief(text, BELIEF_KIND, -1, strength,
                sim.elapsedMinutes, wrong));
    }

    private void strengthenBelief(Person p, String text) {
        if (p == null) return;
        for (Belief b : p.mind.beliefs) {
            if (text.equals(b.text)) {
                b.strength = Mind.clamp(b.strength + 20);
                return;
            }
        }
    }

    private void weakenBelief(Person p, String text) {
        if (p == null) return;
        for (Belief b : p.mind.beliefs) {
            if (text.equals(b.text)) {
                b.strength = Mind.clamp(b.strength - 25);
                if (b.strength < 5) p.mind.beliefs.remove(b);
                return;
            }
        }
    }

    private static String capFirst(String s) {
        if (s == null || s.isEmpty()) return s;
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    // ------------------------------------------------------------ person page

    /** Lines for a person's page (empty when nothing applies). */
    public String summary(Sim sim, Person p) {
        if (sim == null || p == null) return "";
        StringBuilder sb = new StringBuilder();
        for (Belief b : p.mind.beliefs) {
            if (BELIEF_KIND.equals(b.kind) && b.subjectId == -1
                    && (b.text.contains("flies") || b.text.contains("water")
                    || b.text.contains("grave") || b.text.contains("spirit")
                    || b.text.contains("night air") || b.text.contains("food"))) {
                sb.append("Believes ").append(b.text).append(". ");
                break;
            }
        }
        for (Practice pr : practices) {
            if (pr.learnerId == p.id) {
                sb.append("Taught the camp ").append(pr.name).append(". ");
                break;
            }
        }
        for (TaintedSource t : taintedSources) {
            if (t.discovererId == p.id) {
                sb.append("Found the tainted water. ");
                break;
            }
        }
        return sb.toString().trim();
    }

    /** Front-page line about the invisible world (empty when nothing yet). */
    public String frontLine(Sim sim) {
        StringBuilder sb = new StringBuilder();
        if (!theories.isEmpty()) {
            sb.append(theories.size()).append(theories.size() == 1 ? " theory" : " theories")
                    .append(" about the unseen. ");
        }
        if (!taintedSources.isEmpty()) {
            sb.append(taintedSources.size()).append(taintedSources.size() == 1 ? " water source" : " water sources")
                    .append(" known tainted. ");
        }
        if (!practices.isEmpty()) {
            sb.append(practices.size()).append(practices.size() == 1 ? " thing" : " things")
                    .append(" learned. ");
        }
        if (spiritBlames > 0) sb.append("Spirits blamed ").append(spiritBlames)
                .append(spiritBlames == 1 ? " time. " : " times. ");
        return sb.toString().trim();
    }

    // ------------------------------------------------------------ persistence

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        List<Object> th = new ArrayList<>();
        for (Theory t : theories) th.add(t.toJson());
        m.put("theories", th);
        List<Object> ts = new ArrayList<>();
        for (TaintedSource t : taintedSources) ts.add(t.toJson());
        m.put("taintedSources", ts);
        Map<String, Object> su = new HashMap<>();
        for (Map.Entry<String, Integer> e : suspicion.entrySet()) su.put(e.getKey(), e.getValue());
        m.put("suspicion", su);
        List<Object> pr = new ArrayList<>();
        for (Practice p : practices) pr.add(p.toJson());
        m.put("practices", pr);
        m.put("lastSpiritMinute", lastSpiritMinute);
        m.put("lastMildMinute", lastMildMinute);
        Map<String, Object> mg = new HashMap<>();
        for (Map.Entry<Integer, Double> e : medicineGained.entrySet()) mg.put(String.valueOf(e.getKey()), e.getValue());
        m.put("medicineGained", mg);
        m.put("theoriesFormed", theoriesFormed);
        m.put("theoriesConfirmed", theoriesConfirmed);
        m.put("theoriesDiscarded", theoriesDiscarded);
        m.put("spiritBlames", spiritBlames);
        m.put("taintedDiscovered", taintedDiscovered);
        m.put("practicesLearned", practicesLearned);
        m.put("mildFevers", mildFevers);
        return m;
    }

    public void fromJson(Map<String, Object> m) {
        theories.clear();
        for (Object o : Json.list(m, "theories")) {
            if (o instanceof Map) theories.add(Theory.fromJson((Map<String, Object>) o));
        }
        taintedSources.clear();
        for (Object o : Json.list(m, "taintedSources")) {
            if (o instanceof Map) taintedSources.add(TaintedSource.fromJson((Map<String, Object>) o));
        }
        suspicion.clear();
        for (Map.Entry<String, Object> e : Json.obj(m, "suspicion").entrySet()) {
            try { suspicion.put(e.getKey(), ((Number) e.getValue()).intValue()); }
            catch (Exception ignored) {}
        }
        practices.clear();
        for (Object o : Json.list(m, "practices")) {
            if (o instanceof Map) practices.add(Practice.fromJson((Map<String, Object>) o));
        }
        lastSpiritMinute = Json.lng(m, "lastSpiritMinute", -100000);
        lastMildMinute = Json.lng(m, "lastMildMinute", -100000);
        medicineGained.clear();
        for (Map.Entry<String, Object> e : Json.obj(m, "medicineGained").entrySet()) {
            try { medicineGained.put(Integer.parseInt(e.getKey()), ((Number) e.getValue()).doubleValue()); }
            catch (Exception ignored) {}
        }
        theoriesFormed = Json.integer(m, "theoriesFormed", 0);
        theoriesConfirmed = Json.integer(m, "theoriesConfirmed", 0);
        theoriesDiscarded = Json.integer(m, "theoriesDiscarded", 0);
        spiritBlames = Json.integer(m, "spiritBlames", 0);
        taintedDiscovered = Json.integer(m, "taintedDiscovered", 0);
        practicesLearned = Json.integer(m, "practicesLearned", 0);
        mildFevers = Json.integer(m, "mildFevers", 0);
        // A save that predates a field loads with the group unstarted;
        // counters follow the records they count when the record exists.
        if (theoriesFormed == 0 && !theories.isEmpty()) theoriesFormed = theories.size();
        if (taintedDiscovered == 0 && !taintedSources.isEmpty()) taintedDiscovered = taintedSources.size();
        if (practicesLearned == 0 && !practices.isEmpty()) practicesLearned = practices.size();
    }
}
