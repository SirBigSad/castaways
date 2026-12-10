package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * One episodic memory: something a person lived through, remembered in
 * their own words, that can be READ back by the sim — not just stored.
 *
 * <p>A memory has an emotional weight (how much it mattered), a vividness
 * that fades with time unless the memory is retold (retelling keeps it
 * alive), a kind (what sort of event it was), and the people involved.
 * Gratitude and resentment are computed from these records, so people
 * remember who helped them and who didn't — and act on it.
 *
 * <p>Memories are formed two ways: explicitly, through
 * {@link Mind#rememberEvent(String, String, double, long, int...)}, and
 * implicitly, when plain-language recollections are recorded through
 * {@link Mind#remember(String)} (the legacy path used by Agent, Sim and
 * Maturity) — those are classified by keyword and stamped with the
 * current day on the next daily tick.
 */
public final class Memory {

    // --- kinds ------------------------------------------------------------
    /** Someone helped this person. Drives gratitude — and repayment. */
    public static final String KINDNESS_RECEIVED = "kindness_received";
    /** This person helped someone else. */
    public static final String KINDNESS_GIVEN = "kindness_given";
    /** Someone broke trust badly (infidelity, abandonment, theft of food). */
    public static final String BETRAYAL = "betrayal";
    /** An argument or a fight. */
    public static final String CONFLICT = "conflict";
    /** Someone died, or a baby was lost. */
    public static final String LOSS = "loss";
    /** A birth, a first catch, a fire lit — something good. */
    public static final String JOY = "joy";
    /** A fright: a storm, a snake, nearly drowning. */
    public static final String FEAR = "fear";
    /** A place found, something learned. */
    public static final String DISCOVERY = "discovery";
    /** Making up after a row. */
    public static final String REPAIR = "repair";
    /** A night spent beside someone. */
    public static final String INTIMACY = "intimacy";
    /** Joining a group, being chosen, belonging. */
    public static final String BELONGING = "belonging";
    /** Surviving something that could have killed them. */
    public static final String SURVIVAL = "survival";
    /** Something they wish they had done differently. */
    public static final String REGRET = "regret";
    /** None of the above. */
    public static final String GENERAL = "general";

    /** Plain-language recollection, in the rememberer's own words. */
    public String text;
    /** Kind, one of the constants above. */
    public String kind;
    /** Ids of the other people involved (may be empty). */
    public final List<Integer> people = new ArrayList<>();
    /** Emotional weight, 0..100: how much it mattered when it happened. */
    public double weight;
    /** Sim minute it was formed (-1 = unknown; stamped on the next daily tick). */
    public long minuteFormed;
    /** Vividness, 0..100: how clearly it is remembered right now.
     *  Fades daily; retelling restores some of it. */
    public double vividness;
    /** How many times it has resurfaced / been retold. */
    public int retellCount;

    public Memory(String text, String kind, double weight, long minuteFormed) {
        this.text = text == null ? "" : text;
        this.kind = kind == null ? GENERAL : kind;
        this.weight = Mind.clamp(weight);
        this.minuteFormed = minuteFormed;
        // A heavy memory starts vivid; a light one starts half-remembered.
        this.vividness = Mind.clamp(40 + this.weight * 0.6);
        this.retellCount = 0;
    }

    /** Classify a plain-language recollection by keyword. Used by the
     *  legacy {@link Mind#remember(String)} path so old call sites feed
     *  real memories without being rewritten. */
    public static String classify(String text) {
        if (text == null) return GENERAL;
        String t = text.toLowerCase(java.util.Locale.US);
        if (t.contains("finding out about")) return BETRAYAL;
        if (t.contains("argument") || t.contains("fight") || t.contains("fought")) return CONFLICT;
        if (t.contains("making up")) return REPAIR;
        if (t.contains("slept beside")) return INTIMACY;
        if (t.contains("died") || t.contains("did not survive") || t.contains("mourning")) return LOSS;
        if (t.contains("born") || t.contains("birth")) return JOY;
        if (t.contains("formed")) return BELONGING;
        if (t.contains("found")) return DISCOVERY;
        return GENERAL;
    }

    /** Default weight for a classified legacy recollection. */
    public static double classifyWeight(String kind) {
        switch (kind) {
            case BETRAYAL: return 75;
            case LOSS: return 70;
            case JOY: return 60;
            case INTIMACY: return 55;
            case CONFLICT: return 50;
            case REPAIR: return 45;
            case BELONGING: return 45;
            case DISCOVERY: return 40;
            default: return 40;
        }
    }

    /** Retelling a memory: it comes back clearer, and the count grows.
     *  Retold memories survive far longer than unretold ones. */
    public void retell() {
        retellCount++;
        vividness = Mind.clamp(vividness + 8);
    }

    /** One day passes: vividness fades toward forgetting. Heavy memories
     *  (high weight) fade slowly — a death or a betrayal is still sharp
     *  months later — while light ones go in a week or two. */
    public void fadeOneDay() {
        double halfLifeDays = 9 + weight / 4.0; // weight 100 -> ~34 days
        vividness = vividness * Math.pow(0.5, 1.0 / halfLifeDays);
    }

    /** True once a memory has faded past recall and was never heavy
     *  enough to matter. Faded memories leave the episodic list (the
     *  plain-language string list in Mind keeps the record). */
    public boolean isFaded() {
        return vividness < 2 && weight < 30;
    }

    /** How strongly this memory weighs on a decision right now:
     *  its weight, discounted by how vividly it is still remembered. */
    public double presentWeight() {
        return weight * vividness / 100.0;
    }

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        m.put("x", text);
        m.put("k", kind);
        List<Object> ps = new ArrayList<>();
        for (int id : people) ps.add(id);
        m.put("p", ps);
        m.put("w", weight);
        m.put("m", minuteFormed);
        m.put("v", vividness);
        m.put("r", retellCount);
        return m;
    }

    public static Memory fromJson(Map<String, Object> m) {
        Memory mem = new Memory(
                Json.str(m, "x", ""),
                Json.str(m, "k", GENERAL),
                Json.num(m, "w", 40),
                Json.lng(m, "m", -1));
        for (Object o : Json.list(m, "p")) {
            if (o instanceof Number) mem.people.add(((Number) o).intValue());
        }
        mem.vividness = Json.num(m, "v", 50);
        mem.retellCount = Json.integer(m, "r", 0);
        return mem;
    }
}
