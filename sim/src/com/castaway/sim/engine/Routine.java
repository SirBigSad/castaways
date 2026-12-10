package com.castaway.sim.engine;

import java.util.HashMap;
import java.util.Map;

/**
 * v1.8.12 W6 (research R9, BOUNDED): group structure that must be
 * MADE — routine, leadership, purpose. There is no default leader or
 * rota. What the camp has instead is a {@code routineStrength} (0..100)
 * that grows when the camp eats, works and sleeps together and frays
 * when it does not, and a shared purpose the camp chooses together
 * once it has a rhythm.
 *
 * <p>Routine is measured, not declared: each day the fractions of the
 * living camp who ate, slept and worked are read off state that
 * already exists (lastAteMinute, lastSleptMinute, and any skill
 * practised in the last day). High routine damps stress (see
 * {@link Stress}) and improves coordination (see
 * {@link UtilityScorer}); low routine raises no new failure rate —
 * the camp simply drifts.
 *
 * <p>Shared purpose: when routine reaches 50 and no purpose is set,
 * the adult with the highest LEADERSHIP skill chairs the choice
 * (their values pick the purpose: faith → keep the fire, ambition →
 * build the boat, family → wait for rescue, else find more food).
 * The purpose biases the utility scorer toward its jobs. If routine
 * falls below 25, the purpose is lost — a camp that cannot keep a
 * rhythm cannot keep a purpose either.
 *
 * <p>Full emergent leadership (votes, coercion, collapse) is
 * DEFERRED — the council chair already partially covers it.
 * Persisted under the "routine" key on Sim; a save without it loads
 * with strangers' numbers (routine 30, no purpose).
 */
public final class Routine {

    /** Purpose kinds. */
    public static final String PURPOSE_FIRE = "fire";
    public static final String PURPOSE_RAFT = "raft";
    public static final String PURPOSE_RESCUE = "rescue";
    public static final String PURPOSE_FOOD = "food";

    /** How strong the camp's shared rhythm is, 0..100. Strangers
     *  start at 30: they eat when they can, sleep when they must. */
    public double routineStrength = 30;
    /** The shared purpose's plain words ("keep the fire going"), or "". */
    public String purpose = "";
    /** The purpose kind (one of the PURPOSE_* constants), or "". */
    public String purposeKind = "";
    /** Sim minute the purpose was chosen (-1 = none). */
    public long purposeSetMinute = -1;
    /** Id of the person who chaired the choice (-1 = none). */
    public int purposeChairId = -1;

    /** Routine at which a purpose can be chosen. */
    private static final double PURPOSE_AT = 50;
    /** Routine below which a purpose is lost. */
    private static final double PURPOSE_LOST_BELOW = 25;

    /** One day passes: measure the day's alignment and move the
     *  routine, then choose or lose the shared purpose. Called from
     *  {@code Sim.daily()}. No RNG — the choice is deterministic
     *  from state (highest LEADERSHIP, then lowest id). */
    public void tickDaily(Sim sim) {
        if (sim == null) return;
        int alive = 0;
        int ate = 0;
        int slept = 0;
        int worked = 0;
        long now = sim.elapsedMinutes;
        for (Person p : sim.people) {
            if (!p.alive || p.ageYears == 0) continue;
            alive++;
            if (now - p.lastAteMinute <= Sim.DAY_MINUTES) ate++;
            if (now - p.lastSleptMinute <= Sim.DAY_MINUTES) slept++;
            boolean practised = false;
            for (long m : p.skillLastPracticedMinute) {
                if (m >= 0 && now - m <= Sim.DAY_MINUTES) {
                    practised = true;
                    break;
                }
            }
            if (practised) worked++;
        }
        if (alive == 0) return;
        double ateFrac = (double) ate / alive;
        double sleptFrac = (double) slept / alive;
        double workedFrac = (double) worked / alive;
        if (ateFrac >= 0.6 && sleptFrac >= 0.6 && workedFrac >= 0.6) {
            routineStrength = Mind.clamp(routineStrength + 2);
        } else if (ateFrac < 0.3 || sleptFrac < 0.3 || workedFrac < 0.3) {
            routineStrength = Mind.clamp(routineStrength - 3);
        } else {
            routineStrength = Mind.clamp(routineStrength + 0.5);
        }
        if (purposeKind == null || purposeKind.isEmpty()) {
            if (routineStrength >= PURPOSE_AT) choosePurpose(sim);
        } else if (routineStrength < PURPOSE_LOST_BELOW) {
            sim.log(now, EventLog.SOCIAL, -1,
                    "The camp has lost its sense of purpose. Nobody talks about "
                    + purpose + " any more.");
            purpose = "";
            purposeKind = "";
            purposeSetMinute = -1;
            purposeChairId = -1;
        }
    }

    /** The council choice: the highest-LEADERSHIP adult chairs it,
     *  and their values pick the purpose. One log line, camp-level
     *  (personId -1, so it can never trip the sleep check). */
    private void choosePurpose(Sim sim) {
        Person chair = null;
        for (Person p : sim.people) {
            if (!p.alive || p.ageYears == 0) continue;
            if (chair == null || p.skill(Types.Skill.LEADERSHIP) > chair.skill(Types.Skill.LEADERSHIP)) {
                chair = p;
            }
        }
        if (chair == null) return;
        String kind;
        String words;
        if (chair.mind.personality.faith >= 60) {
            kind = PURPOSE_FIRE;
            words = "keep the fire going";
        } else if (chair.mind.personality.ambition >= 60) {
            kind = PURPOSE_RAFT;
            words = "build the boat";
        } else if (chair.mind.personality.family >= 60) {
            kind = PURPOSE_RESCUE;
            words = "wait for rescue, together";
        } else {
            kind = PURPOSE_FOOD;
            words = "find more food";
        }
        purposeKind = kind;
        purpose = words;
        purposeSetMinute = sim.elapsedMinutes;
        purposeChairId = chair.id;
        sim.log(sim.elapsedMinutes, EventLog.SOCIAL, -1,
                Phrasing.pickLog(sim,
                        "Around the fire, the camp has settled on it: " + words + ". "
                        + chair.firstName + " put it into words, and nobody argued.",
                        "The camp has a purpose now — " + words + ". "
                        + chair.firstName + " said it first, and the others nodded.",
                        "It is decided, more or less without deciding: " + words + ". "
                        + chair.firstName + " gave it a name, and the camp took it up.",
                        "The camp has agreed, quietly, to " + words + ". "
                        + chair.firstName + " chairs it, though nobody voted."));
    }

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        m.put("s", routineStrength);
        m.put("p", purpose);
        m.put("k", purposeKind);
        m.put("m", purposeSetMinute);
        m.put("c", purposeChairId);
        return m;
    }

    public void fromJson(Map<String, Object> m) {
        if (m == null || m.isEmpty()) return;
        routineStrength = Mind.clamp(Json.num(m, "s", 30));
        purpose = Json.str(m, "p", "");
        purposeKind = Json.str(m, "k", "");
        purposeSetMinute = Json.lng(m, "m", -1);
        purposeChairId = Json.integer(m, "c", -1);
    }
}
