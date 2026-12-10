package com.castaway.sim.engine;

import java.util.HashMap;
import java.util.Map;

/** One built structure. Degrades over time, needs maintenance. */
public final class Structure {
    public Types.StructureType type;
    public Types.Place place;
    /** 0..100 condition. */
    public double condition = 100;
    // v2.0 Phase 2c: thatched — a roof woven from Mangrove reeds,
    // which keeps the rain off (see Livelihood.shelterDecay).
    public boolean thatched = false;
    public long builtMinute;
    /** v1.6 customs: owner person id, or -1 for a shared camp structure. */
    public int ownerId = -1;
    public String description;

    public Structure(Types.StructureType type, Types.Place place, long builtMinute, String description) {
        this.type = type;
        this.place = place;
        this.builtMinute = builtMinute;
        this.description = description;
    }

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        m.put("type", type.name());
        m.put("place", place.name());
        m.put("condition", condition);
        m.put("builtMinute", builtMinute);
        m.put("ownerId", ownerId);
        m.put("description", description);
        // v2.0 Phase 2c: new field; older saves simply lack it.
        m.put("thatched", thatched);
        return m;
    }

    public static Structure fromJson(Map<String, Object> m) {
        Structure s = new Structure(
                Types.StructureType.valueOf(Json.str(m, "type", "SHELTER")),
                Types.Place.valueOf(Json.str(m, "place", "BEACH")),
                Json.lng(m, "builtMinute", 0), Json.str(m, "description", ""));
        s.condition = Json.num(m, "condition", 100);
        // v1.6 customs: older saves have no structure owner.
        s.ownerId = Json.integer(m, "ownerId", -1);
        // v2.0 Phase 2c: tolerant default — older saves load unthatched.
        s.thatched = Json.bool(m, "thatched", false);
        return s;
    }
}

