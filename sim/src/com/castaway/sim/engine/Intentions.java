package com.castaway.sim.engine;

/**
 * v1.8.12 (W4, audit-1 gap 5): a per-person standing intent — the one
 * job that is <i>theirs</i> to finish ("finish the raft", "get the
 * collector up before the rain"). An intent persists across decisions
 * until it is done or abandoned <i>with a reason</i>; it is never
 * silently dropped. The state lives on {@link Person} (four small
 * fields, persisted in {@link Person#toJson()} /
 * {@link Person#fromJson(Map)}, so an intent survives save/load) and
 * this class is the behaviour around it: setting, completing,
 * abandoning, and deciding when a job counts as done.
 *
 * <p>No RNG is drawn anywhere here: setting and completing an intent
 * are deterministic functions of sim state, so the world's fate is
 * byte-identical whether intentions exist or not.
 */
public final class Intentions {

    private Intentions() {}

    /** Plain-language label for an intent on this activity. */
    public static String labelFor(Types.Activity a) {
        switch (a) {
            case BUILD_RAFT: return "the raft";
            case BUILD_SHELTER: return "a proper shelter";
            case MAKE_SOS: return "the SOS in the sand";
            case BUILD_COLLECTOR: return "the rain collector";
            case DIG_LATRINE: return "the latrine";
            case MAKE_TOOL: return "a tool";
            case MAKE_CLOTHES: return "clothes from fibre";
            case PLANT_TREE: return "planting a tree";
            case MAKE_FIRE: return "getting a fire going";
            case COLLECT_WATER: return "fetching water";
            case COLLECT_FIREWOOD: return "the firewood pile";
            case FORAGE: return "finding food";
            case FISH: return "catching fish";
            case COOK: return "cooking over the fire";
            case GATHER_HERBS: return "gathering herbs";
            default: return a.name().toLowerCase(java.util.Locale.US).replace('_', ' ');
        }
    }

    /** Activities big enough to be <i>someone's</i> project — the ones
     *  worth adopting as a standing intent when a person picks them up. */
    public static boolean isProject(Types.Activity a) {
        switch (a) {
            case BUILD_RAFT: case BUILD_SHELTER: case MAKE_SOS:
            case BUILD_COLLECTOR: case DIG_LATRINE: case MAKE_TOOL:
            case MAKE_CLOTHES: case PLANT_TREE:
                return true;
            default:
                return false;
        }
    }

    /** True when this person is carrying a standing intent. */
    public static boolean hasIntent(Person p) {
        return p != null && p.intentActivity != null && !p.intentActivity.isEmpty();
    }

    /** The intent's activity, or null. */
    public static Types.Activity currentIntentActivity(Person p) {
        if (!hasIntent(p)) return null;
        try {
            return Types.Activity.valueOf(p.intentActivity);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    /** The intent's plain-language label ("the raft"), or null. */
    public static String currentIntent(Person p) {
        if (!hasIntent(p)) return null;
        return p.intentLabel == null || p.intentLabel.isEmpty()
                ? labelFor(currentIntentActivity(p)) : p.intentLabel;
    }

    /** Set (or replace) the standing intent. A null label uses the
     *  activity's plain-language label. */
    public static void setIntent(Person p, Types.Activity a, String label) {
        if (p == null || a == null) return;
        p.intentActivity = a.name();
        p.intentLabel = (label == null || label.isEmpty()) ? labelFor(a) : label;
        p.intentSetMinute = -1; // stamped by the caller when a Sim is handy
        p.intentStaleDecisions = 0;
    }

    /** Adopt an intent only when the person has none — a person who
     *  already has unfinished business does not trade it away for a
     *  new job they just picked up. */
    public static void adoptIntent(Person p, Types.Activity a) {
        if (p == null || a == null || hasIntent(p)) return;
        setIntent(p, a, null);
    }

    /** True when the intent's job is done in the world — the precondition
     *  that made the job worth doing no longer holds. */
    public static boolean isDone(Sim sim, Person p) {
        Types.Activity a = currentIntentActivity(p);
        if (sim == null || a == null) return false;
        long now = sim.elapsedMinutes;
        switch (a) {
            case MAKE_FIRE: return sim.island.fireLit;
            case COLLECT_WATER: return sim.island.storedWaterLitres(now) >= 3;
            case BUILD_COLLECTOR: return sim.water.hasCollector(sim);
            case DIG_LATRINE: return sim.sanitation.hasLatrine;
            case BUILD_RAFT: return sim.escape.raftStage >= Escape.RAFT_STAGES;
            case BUILD_SHELTER: return sim.island.hasShelter();
            case MAKE_SOS: return sim.escape.sosBuilt;
            case MAKE_TOOL: return !sim.needsTool();
            case FORAGE: case FISH: return sim.island.totalMeals(now) >= 10;
            case COLLECT_FIREWOOD: return sim.island.fireFuel >= 60;
            case COOK: return !sim.hasRawFish(now);
            case GATHER_HERBS:
                return sim.island.resource(Types.Resource.HERBS) >= 10
                        && sim.findMostInjured(p) == null;
            default: return false;
        }
    }

    /** Finish the intent: log a completion line and clear it. */
    public static void completeIntent(Sim sim, Person p) {
        if (sim == null || !hasIntent(p)) return;
        String label = currentIntent(p);
        // v2.0 voice pass: when a shared job is done, it is announced once,
        // not once for every person who had it in mind.
        for (EventLog.Entry e : sim.log.since(sim.elapsedMinutes - 240)) {
            if (EventLog.SOCIAL.equals(e.category) && e.text.contains(label)
                    && (e.text.contains("finished") || e.text.contains("done") || e.text.contains("wrapped up"))) {
                clear(p);
                return;
            }
        }
        // v1.8.12 W8 (uniqueness TIER 2): one fixed line per intent
        // ("Grace finished a tool.") fired ~20x/30d. Four wordings
        // through pickLog (7-day window + least-recently-used fallback
        // — the event must still log when it happens).
        sim.log(sim.elapsedMinutes, EventLog.SOCIAL, p.id, Phrasing.pickLog(sim,
                p.firstName + " finished " + label + ".",
                p.firstName + " got " + label + " done, at last.",
                p.firstName + " finished " + label + " — it is done.",
                p.firstName + " wrapped up " + label + "."));
        clear(p);
    }

    /** Give the intent up, with the reason on the record — an intent is
     *  never dropped silently. */
    public static void abandonIntent(Sim sim, Person p, String reason) {
        if (sim == null || !hasIntent(p)) return;
        String label = currentIntent(p);
        String why = (reason == null || reason.isEmpty())
                ? "something else came first" : reason;
        // v1.8.12 W8: this line stays a SINGLE template, deliberately —
        // the TIER-2 variant bank that was here broke ProbeV1812Social
        // (a), which asserts the exact string "gave up on {label} —
        // {why}" (and "gave up on the raft" in the persistence check).
        // Abandonments are rare, so the single template's TIER-2 rate
        // is negligible; the probe's exact-string assertion is the
        // contract. Do not re-bank this line without updating the probe.
        // v2.0 voice pass: only a plan someone held for days is worth a line
        // when they drop it; a passing notion is not.
        if (p.intentSetMinute >= 0 && sim.elapsedMinutes - p.intentSetMinute > 3L * 1440) {
            sim.log(sim.elapsedMinutes, EventLog.SOCIAL, p.id,
                    p.firstName + " gave up on " + label + " — " + why + ".");
        }
        clear(p);
    }

    private static void clear(Person p) {
        p.intentActivity = null;
        p.intentLabel = "";
        p.intentSetMinute = -1;
        p.intentStaleDecisions = 0;
    }
}
