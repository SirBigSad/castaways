package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * One directed relationship: how person A feels about person B.
 *
 * <p>v1.4 relationships: this is deliberately NOT a single score. Trust,
 * resentment, attraction, rivalry, gratitude, debt and secrets are separate
 * dimensions, so two people can love each other and drive each other crazy
 * at the same time — high trust AND high resentment is a real state, not a
 * contradiction to be averaged away. The old flat {@code affinity} /
 * {@code trust} maps on Person are untouched; this texture sits alongside
 * them.
 *
 * <p>Decisions never read a summary of this object. They read the bias
 * methods ({@link #helpProbability}, {@link #forgiveProbability},
 * {@link #confideProbability}, {@link #avoidProbability},
 * {@link #shareProbability}, {@link #spillProbability}), which combine the
 * dimensions with the person's current state — so the same person acts
 * differently when scared, hungry, grieving or withdrawing than when calm
 * and fed. {@link #warmth()} is a display-only summary for the wiki; no
 * decision may use it.
 */
public final class Relationship {
    public final int aId; // who feels this
    public final int bId; // about whom

    /** -100..100. A trusts B. */
    public double trust;
    /** -100..100. A resents B (unresolved rows, slights, broken promises). */
    public double resentment;
    /** -100..100. A is drawn to B (affection, admiration, romance). */
    public double attraction;
    /** -100..100. A competes with B. */
    public double rivalry;
    /** -100..100. A is grateful to B. */
    public double gratitude;
    /** -100..100. Positive: A owes B (favours, rescues, food shared). */
    public double debt;

    /** Things A knows about B that B would rather keep private. Capped. */
    public final List<String> secretsKnown = new ArrayList<>();
    /** Of those, the ones A has told someone else. */
    public final List<String> secretsTold = new ArrayList<>();

    /** Sim minute of the last interaction between A and B. */
    public long lastInteractionMinute;

    /** v2.0 Phase 2b — visible reconciliation: repairs recorded on this
     *  directed relationship. An apology or a forgiveness is a fact on
     *  the record now, not just a stat change that leaves no trace. */
    public int repairs;
    /** Sim minute of the latest repair (-1 = none yet). */
    public long lastRepairMinute = -1;
    /** "apology" or "forgiveness" — what the latest repair was. */
    public String lastRepairKind = "";
    /** Person id of whoever apologised / forgave. */
    public int lastRepairById = -1;

    /** v1.8.12 W6 (R5): the itemised record — WHY A feels this way
     *  about B, entry by entry, each with an expiry. Capped (see
     *  {@link RelationshipStore#noteItem}); pruned daily. */
    public final List<RelEntry> items = new ArrayList<>();

    public static final int MAX_SECRETS = 8;

    public Relationship(int aId, int bId) {
        this.aId = aId;
        this.bId = bId;
    }

    static double clamp(double v) {
        return v < -100 ? -100 : (v > 100 ? 100 : v);
    }

    private static double clamp01(double v) {
        return v < 0.02 ? 0.02 : (v > 0.97 ? 0.97 : v);
    }

    // ------------------------------------------------------------ bias methods
    // Probabilities 0..1, pure reads of this relationship plus the actor's
    // current state. The integration agent wires these into Agent.decide().

    /** How likely A is to help B right now. High trust helps; high
     *  resentment hurts — even when trust is also high. Fear, hunger,
     *  grief and withdrawal all pull it down: generous people freeze
     *  when scared and hoard help when starving. */
    public double helpProbability(Person self, Person other) {
        double p = 0.35
                + trust * 0.0035
                + gratitude * 0.003
                - resentment * 0.004
                - rivalry * 0.001
                + debt * 0.0015
                + (self.mind.agreeableness - 50) * 0.001;
        if (self.mind.fear > 60) p -= 0.15;
        if (self.body.hunger < 25) p -= 0.15;
        if (self.mind.willToLive < 30) p -= 0.20;
        if (self.mind.grief > 60) p -= 0.10;
        return clamp01(p);
    }

    /** How likely A is to forgive B after a row. A real grudge
     *  (resentment above 60) blocks forgiveness even between people who
     *  otherwise trust each other; calm people forgive easier. */
    public double forgiveProbability(Person self, Person other) {
        double p = 0.30
                + trust * 0.004
                + gratitude * 0.003
                - resentment * 0.005
                + (self.mind.agreeableness - 50) * 0.002
                // v1.5 A: loyalty forgives — a loyal person mends a row
                // with someone they are bound to, rather than carrying it.
                + self.mind.personality.loyalty * 0.001;
        if (resentment > 60) p -= 0.15;
        if (self.mind.stress < 30) p += 0.10;
        if (self.mind.grief > 50) p -= 0.05;
        return clamp01(p);
    }

    /** How likely A is to confide in B — tell them something real.
     *  Needs trust; resentment closes the door. Scared people reach
     *  for someone they trust; withdrawing people stop reaching. */
    public double confideProbability(Person self, Person other) {
        double p = 0.12
                + trust * 0.005
                - resentment * 0.003
                + gratitude * 0.002
                + (self.mind.extraversion - 50) * 0.0015;
        // v1.5 A/B: attachment shapes confiding — anxious people reach
        // for someone they trust, avoidant and fearful people hold back.
        String attachment = self.mind.personality.attachment;
        if ("anxious".equals(attachment)) p += 0.08;
        else if ("avoidant".equals(attachment)) p -= 0.08;
        else if ("fearful".equals(attachment)) p -= 0.04;
        if (self.mind.fear > 60) p += 0.08;
        if (self.mind.willToLive < 30) p -= 0.10;
        return clamp01(p);
    }

    /** How likely A is to avoid B — walk the other way, eat apart,
     *  not sit by the same fire. Resentment and rivalry drive it;
     *  trust and attraction hold it back. Stress makes it worse. */
    public double avoidProbability(Person self, Person other) {
        double p = 0.05
                + resentment * 0.005
                + rivalry * 0.002
                - trust * 0.002
                - attraction * 0.0015;
        // v1.5 A/B: attachment shapes avoidance — avoidant and fearful
        // people walk the other way; anxious people cling instead.
        // Freedom, too: someone who prizes freedom resents being hemmed
        // in by people they do not want near them.
        String attachment = self.mind.personality.attachment;
        if ("avoidant".equals(attachment)) p += 0.10;
        else if ("fearful".equals(attachment)) p += 0.06;
        else if ("anxious".equals(attachment)) p -= 0.03;
        if (self.mind.personality.freedom > 70) p += 0.05;
        if (self.mind.stress > 70) p += 0.10;
        return clamp01(p);
    }

    /** How likely A is to share food or resources with B. The faction
     *  share modifier (see {@link Faction#shareModifier}) is passed in
     *  by the caller: a sharing faction shares more, a self-reliant
     *  one hoards. Starving people hoard however generous they are. */
    public double shareProbability(Person self, Person other, double factionShareMod) {
        double p = 0.40
                + trust * 0.003
                + gratitude * 0.003
                - resentment * 0.004
                + factionShareMod;
        if (self.body.hunger < 25) p -= 0.20;
        if (self.body.hunger > 70) p += 0.05;
        return clamp01(p);
    }

    /** How likely A is to spill one of B's secrets to the listener of
     *  this relationship (this object is A-to-listener; {@code toAbout}
     *  is A-to-B). Resentment toward B is what loosens tongues; trust
     *  in B holds them. Stressed people talk too much. */
    public double spillProbability(Person self, Relationship toAbout) {
        double p = 0.04
                + toAbout.resentment * 0.004
                - toAbout.trust * 0.002
                + (self.mind.extraversion - 50) * 0.001;
        if (self.mind.stress > 70) p += 0.05;
        return clamp01(p);
    }

    /** Display-only summary for the wiki ("warm", "strained", ...).
     *  NEVER used by a decision: it flattens exactly the texture this
     *  class exists to keep. */
    public double warmth() {
        return clamp((trust + gratitude + attraction - resentment - rivalry) / 5.0);
    }

    /** One plain line for the person page, naming the texture. */
    public String describe(Person other) {
        StringBuilder sb = new StringBuilder();
        if (trust >= 50) sb.append("trusts ").append(other.firstName).append(" deeply");
        else if (trust >= 20) sb.append("trusts ").append(other.firstName);
        else if (trust <= -30) sb.append("does not trust ").append(other.firstName);
        else sb.append("is unsure about ").append(other.firstName);
        if (resentment >= 50) sb.append(", and resents them too");
        else if (resentment >= 20) sb.append(", though there is resentment there");
        if (attraction >= 50) sb.append(", and is drawn to them");
        else if (attraction >= 20) sb.append(", and likes being near them");
        if (rivalry >= 40) sb.append(", and competes with them");
        if (gratitude >= 40) sb.append(", and owes them more than they can say");
        else if (debt >= 20) sb.append(", and owes them a debt");
        if (!secretsKnown.isEmpty()) {
            sb.append(", and keeps ").append(secretsKnown.size() == 1 ? "a secret" : secretsKnown.size() + " secrets");
            sb.append(" of theirs");
            if (!secretsTold.isEmpty()) sb.append(" (and has told ").append(secretsTold.size()).append(")");
        }
        sb.append(".");
        return sb.toString();
    }

    // -------------------------------------------------------------- mutators
    // Small, named deltas. Called by RelationshipStore (which updates both
    // directions of a pair) and by Maturity's event hooks. Nothing here
    // touches Person.affinity / trust — those maps are untouched.

    public void noteKindnessGiven(double amount) {
        trust = clamp(trust + 2 + amount);
        resentment = clamp(resentment - 1);
    }

    public void noteKindnessReceived(double amount) {
        gratitude = clamp(gratitude + 3 + amount);
        trust = clamp(trust + 2);
        debt = clamp(debt + amount);
    }

    public void noteBetrayal() {
        trust = clamp(trust - 15);
        resentment = clamp(resentment + 20);
        gratitude = clamp(gratitude - 10);
    }

    public void noteArgument() {
        resentment = clamp(resentment + 8);
        trust = clamp(trust - 3);
        attraction = clamp(attraction - 1);
    }

    public void noteFight() {
        resentment = clamp(resentment + 18);
        trust = clamp(trust - 12);
        gratitude = clamp(gratitude - 8);
    }

    public void noteApology() {
        resentment = clamp(resentment - 12);
        trust = clamp(trust + 4);
        gratitude = clamp(gratitude + 2);
    }

    public void noteSharedWork() {
        trust = clamp(trust + 1);
        gratitude = clamp(gratitude + 1);
        rivalry = clamp(rivalry - 1);
    }

    public void noteRescueGiven() {
        trust = clamp(trust + 4);
    }

    public void noteRescueReceived() {
        gratitude = clamp(gratitude + 15);
        trust = clamp(trust + 8);
        debt = clamp(debt + 10);
    }

    public void noteComfortGiven() {
        trust = clamp(trust + 2);
    }

    public void noteComfortReceived() {
        gratitude = clamp(gratitude + 4);
        trust = clamp(trust + 3);
    }

    public void noteIntimacy() {
        attraction = clamp(attraction + 10);
        trust = clamp(trust + 4);
        gratitude = clamp(gratitude + 3);
    }

    public void noteJealousy() {
        resentment = clamp(resentment + 15);
        trust = clamp(trust - 10);
    }

    public void repayDebt(double amount) {
        debt = clamp(debt - amount);
        gratitude = clamp(gratitude + 1);
    }

    /** A learns something private about B. */
    public void learnSecret(String secret) {
        if (secret == null || secret.isEmpty()) return;
        if (!secretsKnown.contains(secret) && secretsKnown.size() < MAX_SECRETS) {
            secretsKnown.add(secret);
        }
    }

    /** A tells someone else one of B's secrets. Returns the secret told,
     *  or null if A knows nothing to tell. */
    public String spillSecret() {
        for (String s : secretsKnown) {
            if (!secretsTold.contains(s)) {
                secretsTold.add(s);
                return s;
            }
        }
        return null;
    }

    // ------------------------------------------------------------- persistence

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        m.put("a", aId);
        m.put("b", bId);
        m.put("trust", trust);
        m.put("resentment", resentment);
        m.put("attraction", attraction);
        m.put("rivalry", rivalry);
        m.put("gratitude", gratitude);
        m.put("debt", debt);
        m.put("secretsKnown", new ArrayList<>(secretsKnown));
        m.put("secretsTold", new ArrayList<>(secretsTold));
        m.put("lastInteractionMinute", lastInteractionMinute);
        // v2.0 Phase 2b: visible reconciliation. Absent in older saves.
        m.put("repairs", repairs);
        m.put("lastRepairMinute", lastRepairMinute);
        m.put("lastRepairKind", lastRepairKind);
        m.put("lastRepairById", lastRepairById);
        // v1.8.12 W6 (R5): the itemised entries. Absent in older saves.
        List<Object> it = new ArrayList<>();
        for (RelEntry e : items) it.add(e.toJson());
        m.put("items", it);
        return m;
    }

    public static Relationship fromJson(Map<String, Object> m) {
        Relationship r = new Relationship(Json.integer(m, "a", -1), Json.integer(m, "b", -1));
        r.trust = clamp(Json.num(m, "trust", 0));
        r.resentment = clamp(Json.num(m, "resentment", 0));
        r.attraction = clamp(Json.num(m, "attraction", 0));
        r.rivalry = clamp(Json.num(m, "rivalry", 0));
        r.gratitude = clamp(Json.num(m, "gratitude", 0));
        r.debt = clamp(Json.num(m, "debt", 0));
        for (Object o : Json.list(m, "secretsKnown")) {
            if (o instanceof String) r.secretsKnown.add((String) o);
        }
        for (Object o : Json.list(m, "secretsTold")) {
            if (o instanceof String) r.secretsTold.add((String) o);
        }
        r.lastInteractionMinute = Json.lng(m, "lastInteractionMinute", 0);
        // v2.0 Phase 2b: absent in older saves — the record starts empty.
        r.repairs = Json.integer(m, "repairs", 0);
        r.lastRepairMinute = Json.lng(m, "lastRepairMinute", -1);
        r.lastRepairKind = Json.str(m, "lastRepairKind", "");
        r.lastRepairById = Json.integer(m, "lastRepairById", -1);
        // v1.8.12 W6 (R5): absent in older saves — the record starts empty.
        for (Object o : Json.list(m, "items")) {
            if (o instanceof Map) r.items.add(RelEntry.fromJson((Map<String, Object>) o));
        }
        return r;
    }
}
