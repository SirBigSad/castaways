package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * One short spoken exchange between two people on the island.
 *
 * <p>v1.6.2 aliveness: ambient dialogue — work talk, food, home, the
 * island, each other, small jokes, a kid asking a question. Lines are
 * SPOKEN words (quoted when rendered), in character, PG–R always.
 *
 * <p>v1.8.12 (W4, audit-1 gap 11): a dialogue is no longer purely
 * display-only — the exchange that produced it nudges mutual affinity
 * a little by topic warmth (±0.5; see
 * {@link Aliveness#applyDialogueEffects}) and a warm exchange
 * sometimes plants a small kindness memory. The nudge is small by
 * design and draws only on the aliveRng stream, so it cannot move
 * survival balance. The Dialogue record itself is unchanged: it still
 * carries only the words that were spoken.
 *
 * <p>It is stored on {@link Sim#dialogues} (capped, oldest
 * dropped) and logged to the {@link EventLog} under category
 * {@link EventLog#DIALOGUE}, so the log and the person pages can show
 * what people actually said to each other.
 *
 * <p>Serialization follows {@link Thought} exactly: one map, short
 * keys, tolerant defaults on read.
 */
public final class Dialogue {
    /** Sim minute the exchange happened. */
    public final long minute;
    /** Id of the person who spoke first. */
    public final int speakerId;
    /** Id of the person they spoke to. */
    public final int listenerId;
    /** 2–4 short lines, alternating speakers, first line is the speaker's. */
    public final List<String> lines;

    public Dialogue(long minute, int speakerId, int listenerId, List<String> lines) {
        this.minute = minute;
        this.speakerId = speakerId;
        this.listenerId = listenerId;
        this.lines = lines == null ? new ArrayList<>() : new ArrayList<>(lines);
    }

    /** The whole exchange as one string (used for the anti-repeat check). */
    public String joinedText() {
        StringBuilder sb = new StringBuilder();
        for (String line : lines) {
            if (sb.length() > 0) sb.append(" / ");
            sb.append(line);
        }
        return sb.toString();
    }

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        m.put("m", minute);
        m.put("s", speakerId);
        m.put("l", listenerId);
        m.put("x", new ArrayList<>(lines));
        return m;
    }

    public static Dialogue fromJson(Map<String, Object> m) {
        List<String> lines = new ArrayList<>();
        for (Object o : Json.list(m, "x")) {
            if (o instanceof String) lines.add((String) o);
        }
        return new Dialogue(
                Json.lng(m, "m", 0),
                Json.integer(m, "s", -1),
                Json.integer(m, "l", -1),
                lines);
    }
}
