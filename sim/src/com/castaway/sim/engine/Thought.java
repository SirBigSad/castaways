package com.castaway.sim.engine;

import java.util.HashMap;
import java.util.Map;

/**
 * One inner thought: a person's private first-person voice at a sim minute.
 *
 * <p>Thoughts are private: no other person in the sim ever sees them or acts
 * on them directly. Only the log and the person's own page show them. But a
 * thought is not decorative — generating one applies its {@link #willDelta}
 * to the thinker's will to live, so persistent despair drags a person
 * toward withdrawal and hopeful thoughts can pull them back.
 *
 * <p>Thoughts are written in character, in-world, first person. They never
 * use meta language ("simulation", "seed", "stat").
 */
public final class Thought {
    /** Sim minute the thought happened. */
    public final long minute;
    /** Id of the person thinking it. */
    public final int personId;
    /** What triggered it: fear, doubt, attraction, resentment, hope,
     *  homesickness, hunger, thirst, despair, answer, grief, pregnancy,
     *  supplies, cold, lonely, success, reflection (v1.4: who they are
     *  becoming). */
    public final String trigger;
    /** The thought itself, first person, in-world. */
    public final String text;
    /** Will-to-live change applied when this thought was generated
     *  (negative for despair, positive for hope / the answering voice). */
    public final double willDelta;

    public Thought(long minute, int personId, String trigger, String text, double willDelta) {
        this.minute = minute;
        this.personId = personId;
        this.trigger = trigger == null ? "" : trigger;
        this.text = text == null ? "" : text;
        this.willDelta = willDelta;
    }

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        m.put("m", minute);
        m.put("p", personId);
        m.put("t", trigger);
        m.put("x", text);
        m.put("w", willDelta);
        return m;
    }

    public static Thought fromJson(Map<String, Object> m) {
        return new Thought(
                Json.lng(m, "m", 0),
                Json.integer(m, "p", -1),
                Json.str(m, "t", ""),
                Json.str(m, "x", ""),
                Json.num(m, "w", 0));
    }
}
