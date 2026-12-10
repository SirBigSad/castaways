package com.castaway.sim.engine;

import java.util.HashMap;
import java.util.Map;

/**
 * v1.8.12 W6 (research R2, memory stream + nightly reflection): one
 * durable belief — a compressed conclusion a person drew from what
 * they lived through ("Maya can be counted on", "the north beach is
 * dangerous at high tide"). Beliefs are first-class state: they bias
 * decisions (see {@link Beliefs}) instead of sitting on the person
 * page as decoration.
 *
 * <p>A belief can be WRONG. It is formed from one or two vivid
 * memories, and a single vivid memory is thin evidence — a belief
 * formed that way has a 1-in-4 chance of being wrong about its
 * subject (drawn once, at formation, on the mind RNG, and stored
 * here). A wrong belief still biases decisions exactly like a right
 * one: people act on what they believe, not on what is true. The
 * belief does not carry a flag the sim reads to correct itself; the
 * only difference a wrong belief makes is which subject it names
 * (see {@link Beliefs#reflectNightly}).
 */
public final class Belief {

    /** Kinds: what sort of conclusion this is. */
    /** "X can be counted on" — lifts help/share toward X. */
    public static final String TRUST = "trust";
    /** "X will look out for X first" — lowers help/share toward X. */
    public static final String DISTRUST = "distrust";
    /** "The island is dangerous" — damps risky work (hunt/explore). */
    public static final String DANGER = "danger";
    /** "We can make it" — lifts hope-adjacent work (fire, raft, signal). */
    public static final String HOPE = "hope";
    /** "X and I do not get along" — lowers comfort/social toward X. */
    public static final String FRICTION = "friction";

    /** Plain-language conclusion, in the believer's own words. */
    public String text;
    /** Kind, one of the constants above. */
    public String kind;
    /** Id of the person the belief is about, or -1 (about the island). */
    public int subjectId;
    /** Strength 0..100: how firmly it is held. Fades slowly. */
    public double strength;
    /** Sim minute it was formed. */
    public long minuteFormed;
    /** True when the belief is wrong about its subject. */
    public boolean wrong;

    public Belief(String text, String kind, int subjectId, double strength,
                  long minuteFormed, boolean wrong) {
        this.text = text == null ? "" : text;
        this.kind = kind == null ? HOPE : kind;
        this.subjectId = subjectId;
        this.strength = Mind.clamp(strength);
        this.minuteFormed = minuteFormed;
        this.wrong = wrong;
    }

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        m.put("x", text);
        m.put("k", kind);
        m.put("s", subjectId);
        m.put("w", strength);
        m.put("m", minuteFormed);
        m.put("g", wrong);
        return m;
    }

    public static Belief fromJson(Map<String, Object> m) {
        return new Belief(
                Json.str(m, "x", ""),
                Json.str(m, "k", HOPE),
                Json.integer(m, "s", -1),
                Json.num(m, "w", 50),
                Json.lng(m, "m", -1),
                Json.bool(m, "g", false));
    }
}
