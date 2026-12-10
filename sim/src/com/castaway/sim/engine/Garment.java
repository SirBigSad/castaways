package com.castaway.sim.engine;

import java.util.HashMap;
import java.util.Map;

/**
 * One garment — a piece of clothing someone wears, makes, or loses.
 *
 * <p>v1.5 H4 (clothing): garments are items with a condition (0..100, worn
 * down by wear and weather), dirt (0..100, rinsed by rain and swimming),
 * and per-kind protection values. Warmth, rain, sun and insect protection
 * are computed from what a person is actually wearing (see
 * {@link Clothing}); a garment in rags protects almost nothing.
 */
public final class Garment {

    /** Kinds of garment. Each kind has fixed protection values. */
    public enum Kind {
        SHIRT, TROUSERS, DRESS, SHORTS, SKIRT, SHOES, HAT, JACKET, WRAP, UNDERWEAR;

        /** Warmth a new garment of this kind gives (0..10). */
        public double warmth() {
            switch (this) {
                case JACKET: return 10;
                case DRESS: return 7;
                case SHIRT: case TROUSERS: return 6;
                case WRAP: return 5;
                case SKIRT: return 4;
                case SHORTS: return 3;
                case SHOES: case HAT: return 2;
                default: return 1; // UNDERWEAR
            }
        }

        /** Rain protection a new garment of this kind gives (0..50). */
        public double rain() {
            switch (this) {
                case JACKET: return 50;
                case TROUSERS: case DRESS: return 25;
                case WRAP: return 20;
                case SHIRT: case SKIRT: return 15;
                case HAT: return 10;
                case SHORTS: case SHOES: return 5;
                default: return 0; // UNDERWEAR
            }
        }

        /** Sun protection a new garment of this kind gives (0..45). */
        public double sun() {
            switch (this) {
                case HAT: return 45;
                case DRESS: case JACKET: return 25;
                case SHIRT: return 20;
                case TROUSERS: return 15;
                case SKIRT: return 10;
                case SHORTS: return 5;
                default: return 0; // SHOES, WRAP, UNDERWEAR
            }
        }

        /** Insect protection a new garment of this kind gives (0..40). */
        public double insects() {
            switch (this) {
                case TROUSERS: return 40;
                case JACKET: return 35;
                case DRESS: return 30;
                case SHIRT: case WRAP: return 25;
                case SKIRT: return 20;
                case SHORTS: case SHOES: return 10;
                case HAT: return 5;
                default: return 0; // UNDERWEAR
            }
        }

        /** Body slot this kind covers: "upper", "lower", "feet" or "head". */
        public String slot() {
            switch (this) {
                case SHIRT: case DRESS: case JACKET: case WRAP: return "upper";
                case TROUSERS: case SHORTS: case SKIRT: case UNDERWEAR: return "lower";
                case SHOES: return "feet";
                default: return "head"; // HAT
            }
        }

        /** True when this kind covers the given slot. A dress covers both
         *  upper and lower — someone in a dress is not half-naked. */
        public boolean covers(String slot) {
            if (this == DRESS) return "upper".equals(slot) || "lower".equals(slot);
            return slot().equals(slot);
        }

        /** Plain-language name for the log and the person page. */
        public String displayName() {
            return name().toLowerCase();
        }
    }

    public Kind kind;
    /** 0..100 condition. Below 20 the garment is falling apart; at 0 it is rags. */
    public double condition = 100;
    /** 0..100 dirt. Rain and swimming rinse it; wear soils it. */
    public double dirty = 0;
    public String description;

    public Garment(Kind kind, double condition, double dirty, String description) {
        this.kind = kind;
        this.condition = condition;
        this.dirty = dirty;
        this.description = description;
    }

    public Garment(Kind kind) {
        this(kind, 100, 0, "");
    }

    /** Effective warmth right now: a ragged garment protects little. */
    public double effectiveWarmth() {
        return kind.warmth() * (0.3 + 0.7 * Body.clamp(condition, 0, 100) / 100.0);
    }

    /** Effective rain protection right now. */
    public double effectiveRain() {
        return kind.rain() * (0.3 + 0.7 * Body.clamp(condition, 0, 100) / 100.0);
    }

    /** Effective sun protection right now. */
    public double effectiveSun() {
        return kind.sun() * (0.3 + 0.7 * Body.clamp(condition, 0, 100) / 100.0);
    }

    /** Effective insect protection right now. */
    public double effectiveInsects() {
        return kind.insects() * (0.3 + 0.7 * Body.clamp(condition, 0, 100) / 100.0);
    }

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        m.put("kind", kind.name());
        m.put("condition", condition);
        m.put("dirty", dirty);
        m.put("description", description);
        return m;
    }

    public static Garment fromJson(Map<String, Object> m) {
        Kind k;
        try {
            k = Kind.valueOf(Json.str(m, "kind", "SHIRT"));
        } catch (IllegalArgumentException ignored) {
            k = Kind.SHIRT;
        }
        return new Garment(k, Json.num(m, "condition", 100),
                Json.num(m, "dirty", 0), Json.str(m, "description", ""));
    }
}
