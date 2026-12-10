package com.castaway.sim.engine;

import java.util.HashMap;
import java.util.Map;

/** One tool, made or salvaged, with condition and owner. */
public final class Tool {
    public Types.ToolType type;
    public double condition = 100;
    /** Owner person id, or -1 for a shared camp tool. */
    public int ownerId = -1;
    /** v1.6 customs: lent to this person id (-1 = not lent out). */
    public int lentToId = -1;
    /** v1.6 customs: sim minute the loan ends (-1 = not lent out). */
    public long lentUntilMinute = -1;
    /** v1.6 customs: taken without asking from this person id
     *  (-1 = not stolen); restitution hands it back to them. */
    public int takenFromId = -1;
    public String description;

    public Tool(Types.ToolType type, int ownerId, String description) {
        this.type = type;
        this.ownerId = ownerId;
        this.description = description;
    }

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        m.put("type", type.name());
        m.put("condition", condition);
        m.put("ownerId", ownerId);
        m.put("lentToId", lentToId);
        m.put("lentUntilMinute", lentUntilMinute);
        m.put("takenFromId", takenFromId);
        m.put("description", description);
        return m;
    }

    public static Tool fromJson(Map<String, Object> m) {
        Tool t = new Tool(
                Types.ToolType.valueOf(Json.str(m, "type", "SHARP_STONE")),
                Json.integer(m, "ownerId", -1), Json.str(m, "description", ""));
        t.condition = Json.num(m, "condition", 100);
        // v1.6 customs: older saves have no lending/theft fields.
        t.lentToId = Json.integer(m, "lentToId", -1);
        t.lentUntilMinute = Json.lng(m, "lentUntilMinute", -1);
        t.takenFromId = Json.integer(m, "takenFromId", -1);
        return t;
    }
}

