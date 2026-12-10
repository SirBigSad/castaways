package com.castaway.sim.engine;

import java.util.HashMap;
import java.util.Map;

/**
 * v1.8.12 W6 (research R5): one itemised entry in a directed
 * relationship — the reason WHY A feels this way about B, not just a
 * number. "Because he shared his water on Day 3" is a fact the log
 * can name; a bare trust score cannot be.
 *
 * <p>Entries expire: an unreinforced kindness or slight fades from
 * the active record after its expiry minute (weeks, not days, for
 * heavy ones). Expiry is about the itemised record, not the feelings
 * — the trust/resentment numbers the entry fed keep whatever the
 * entry's mutators already did.
 */
public final class RelEntry {

    /** Kinds: what sort of item this is. */
    public static final String KINDNESS = "kindness";
    public static final String BETRAYAL = "betrayal";
    public static final String ARGUMENT = "argument";
    public static final String COMFORT = "comfort";
    public static final String APOLOGY = "apology";
    /** A copy passed on by gossip — weaker, and marked as hearsay. */
    public static final String GOSSIP = "gossip";
    /** A moral act witnessed (R13): theft, hoarding, sharing, care. */
    public static final String MORAL = "moral";

    /** Plain-language item ("shared water on Day 3"). */
    public String text;
    /** Kind, one of the constants above. */
    public String kind;
    /** Weight 0..100: how much this item mattered. */
    public double weight;
    /** Sim minute it was recorded. */
    public long minuteFormed;
    /** Sim minute it leaves the active record. */
    public long expiryMinute;
    /** For gossip copies: who told this person (first name), else "". */
    public String heardFrom;

    public RelEntry(String text, String kind, double weight, long minuteFormed,
                    long expiryMinute, String heardFrom) {
        this.text = text == null ? "" : text;
        this.kind = kind == null ? KINDNESS : kind;
        this.weight = Mind.clamp(weight);
        this.minuteFormed = minuteFormed;
        this.expiryMinute = expiryMinute;
        this.heardFrom = heardFrom == null ? "" : heardFrom;
    }

    /** True once this entry has expired at the given minute. */
    public boolean isExpired(long nowMinute) {
        return nowMinute >= expiryMinute;
    }

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        m.put("x", text);
        m.put("k", kind);
        m.put("w", weight);
        m.put("m", minuteFormed);
        m.put("e", expiryMinute);
        m.put("h", heardFrom);
        return m;
    }

    public static RelEntry fromJson(Map<String, Object> m) {
        return new RelEntry(
                Json.str(m, "x", ""),
                Json.str(m, "k", KINDNESS),
                Json.num(m, "w", 40),
                Json.lng(m, "m", -1),
                Json.lng(m, "e", Long.MAX_VALUE),
                Json.str(m, "h", ""));
    }
}
