package com.castaway.sim.engine;

import java.util.HashMap;
import java.util.Map;

/** One health condition on a person, with realistic progression. */
public final class BodyCondition {
    public Types.ConditionType type;
    /** Affected part, or null for whole-body conditions (fever, dehydration...). */
    public BodyPart part;
    /** 0..100 severity. Higher is worse. */
    public double severity;
    /** Sim minute the condition started. */
    public long onsetMinute;
    /** Whether anyone has treated it at all. */
    public boolean treated;
    /** Human-readable note, e.g. "cut on left hand from a sharp shell". */
    public String note;
    // v1.5 H7: wound-care state. A wound that has been cleaned is far
    // less likely to infect; a bandage both slows bleeding and helps it
    // close; a splint is what lets a broken bone knit at all.
    /** The wound was washed clean. */
    public boolean cleaned;
    /** The wound is bound with a dressing. */
    public boolean bandaged;
    /** v2.0: sim minute someone last dressed this wound (-1 = never; not saved). */
    public long tendedMinute = -1;
    /** A fracture is held straight with a splint. */
    public boolean splinted;
    // v1.8.12 W3 (research R6): wound cleanliness and local infection,
    // both 0..1. Cleanliness falls in heat, humidity and dirt and rises
    // only when the wound is irrigated with clean water; the local
    // infection load rises with dirt/heat/humidity and falls only with
    // clean-water irrigation + rest. A systemic INFECTION condition is
    // what the local load can turn into — see Agent.progressConditions.
    /** How clean this wound is, 0..1 (1 = freshly irrigated). */
    public double cleanliness = 1.0;
    /** Local infection load in this wound, 0..1 (open wounds only). */
    public double infection = 0.0;

    public BodyCondition(Types.ConditionType type, BodyPart part, double severity, long onsetMinute, String note) {
        this.type = type;
        this.part = part;
        this.severity = severity;
        this.onsetMinute = onsetMinute;
        this.note = note;
    }

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        m.put("type", type.name());
        m.put("part", part == null ? null : part.name());
        m.put("severity", severity);
        m.put("onsetMinute", onsetMinute);
        m.put("treated", treated);
        m.put("note", note == null ? "" : note);
        // v1.5 H7: wound-care state (absent in older saves: defaults false).
        m.put("cleaned", cleaned);
        m.put("bandaged", bandaged);
        m.put("tendedMinute", tendedMinute);
        m.put("splinted", splinted);
        // v1.8.12 W3 (research R6): absent in older saves — defaults
        // 1.0 clean / 0.0 infection (see fromJson).
        m.put("cleanliness", cleanliness);
        m.put("infection", infection);
        return m;
    }

    public static BodyCondition fromJson(Map<String, Object> m) {
        String partName = Json.str(m, "part", null);
        BodyPart part = null;
        if (partName != null) {
            try { part = BodyPart.valueOf(partName); } catch (IllegalArgumentException ignored) {}
        }
        BodyCondition c = new BodyCondition(
                Types.ConditionType.valueOf(Json.str(m, "type", "ILLNESS")),
                part, Json.num(m, "severity", 0), Json.lng(m, "onsetMinute", 0),
                Json.str(m, "note", ""));
        c.treated = Json.bool(m, "treated", false);
        // v1.5 H7: wound-care state (absent in older saves: defaults false).
        c.cleaned = Json.bool(m, "cleaned", false);
        c.bandaged = Json.bool(m, "bandaged", false);
        c.tendedMinute = Json.lng(m, "tendedMinute", -1);
        c.splinted = Json.bool(m, "splinted", false);
        // v1.8.12 W3 (research R6): absent in older saves — a wound
        // that predates cleanliness loads clean and uninfected.
        c.cleanliness = Body.clamp(Json.num(m, "cleanliness", 1.0), 0, 1);
        c.infection = Body.clamp(Json.num(m, "infection", 0.0), 0, 1);
        return c;
    }
}

