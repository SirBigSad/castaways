package com.castaway.sim.engine;

import java.util.HashMap;
import java.util.Map;

/** One entry in the camp food stores. Spoils over real time. */
public final class FoodItem {
    public Types.FoodKind kind;
    /** Number of person-meals this represents. */
    public double meals;
    /** Sim minute after which it is spoiled (Long.MAX_VALUE = does not spoil). */
    public long expiryMinute;
    /** Litres, only meaningful for SALVAGE_WATER. */
    public double litres;

    // v1.5 M6: spoilage is a process, not a cliff. Mould grows 0..1 as the
    // food turns; at 1.0 it is rotten. mouldStage records the last stage
    // the log has already described (0 fresh, 1 turning, 2 mouldy, 3 rotten).
    public double mould = 0;
    public int mouldStage = 0;
    // v1.5 M5: stored water remembers where it came from and whether it
    // has been boiled. "rain", "stream", "spring" or "salvage" (the
    // packaged wreck water). Boiled water is safe to drink.
    public String source = "salvage";
    public boolean boiled = false;
    // v1.5 I10: food has a place. BEACH is the camp store; anything
    // else is a cache where it was found. Older saves load as BEACH.
    public Types.Place place = Types.Place.BEACH;
    // v1.5 I11: dried (and salted) food keeps far longer and moulds
    // far slower. Older saves load as fresh, undried food.
    public boolean dried = false;
    public boolean salted = false;
    // v1.9.1 L1: smoked (over the fire — also dried by the smoke)
    // and cached (buried in the cool dark of the cave). Older saves
    // load as unsmoked, uncached food.
    public boolean smoked = false;
    public boolean cached = false;
    // v2.0 Phase 2c: potted (sealed in a storage pot — keeps twice
    // as long, moulds half as fast). Older saves load as unpotted.
    public boolean potted = false;

    public FoodItem(Types.FoodKind kind, double meals, long expiryMinute) {
        this.kind = kind;
        this.meals = meals;
        this.expiryMinute = expiryMinute;
    }

    /** Spoiled by the hard deadline, or by mould reaching rotten. */
    public boolean isSpoiled(long nowMinute) {
        return nowMinute > expiryMinute || mould >= 1.0;
    }

    /** v1.5 M6: mould stage for the log and the UI: 0 fresh, 1 turning,
     *  2 mouldy, 3 rotten. */
    public int mouldStageNow() {
        if (mould < 0.25) return 0;
        if (mould < 0.5) return 1;
        if (mould < 0.75) return 2;
        return 3;
    }

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        m.put("kind", kind.name());
        m.put("meals", meals);
        m.put("expiryMinute", expiryMinute);
        m.put("litres", litres);
        // v1.5 M6/M5: new fields; older saves simply lack them.
        m.put("mould", mould);
        m.put("mouldStage", mouldStage);
        m.put("source", source);
        m.put("boiled", boiled);
        // v1.5 I10/I11: new fields; older saves simply lack them.
        m.put("place", place.name());
        m.put("dried", dried);
        m.put("salted", salted);
        // v1.9.1 L1: new fields; older saves simply lack them.
        m.put("smoked", smoked);
        m.put("cached", cached);
        // v2.0 Phase 2c: new field; older saves simply lack it.
        m.put("potted", potted);
        return m;
    }

    public static FoodItem fromJson(Map<String, Object> m) {
        FoodItem f = new FoodItem(
                Types.FoodKind.valueOf(Json.str(m, "kind", "FRUIT")),
                Json.num(m, "meals", 0), Json.lng(m, "expiryMinute", Long.MAX_VALUE));
        f.litres = Json.num(m, "litres", 0);
        // v1.5 M6/M5: tolerant defaults — v1.4.0 saves load as fresh,
        // unboiled, salvage-origin food and water.
        f.mould = Json.num(m, "mould", 0);
        f.mouldStage = Json.integer(m, "mouldStage", 0);
        f.source = Json.str(m, "source", "salvage");
        f.boiled = Json.bool(m, "boiled", false);
        // v1.5 I10/I11: tolerant defaults — v1.4.0 saves load as
        // undried food in the camp store.
        try {
            f.place = Types.Place.valueOf(Json.str(m, "place", "BEACH"));
        } catch (IllegalArgumentException e) {
            f.place = Types.Place.BEACH;
        }
        f.dried = Json.bool(m, "dried", false);
        f.salted = Json.bool(m, "salted", false);
        // v1.9.1 L1: tolerant defaults — a v1.9.0 save loads as
        // unsmoked, uncached food.
        f.smoked = Json.bool(m, "smoked", false);
        f.cached = Json.bool(m, "cached", false);
        // v2.0 Phase 2c: tolerant default — an older save loads as
        // unpotted food.
        f.potted = Json.bool(m, "potted", false);
        return f;
    }
}
