package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.List;

/**
 * Clothing system — v1.5 H4.
 *
 * <p>What a person wears is the first line of defence against cold, rain,
 * sun and insects. Garments live on the person ({@link Person#garments}),
 * wear out with use and weather, get rinsed by rain and by swimming, and
 * can be made from fibre ({@link Types.Resource#FIBRE}) with the
 * {@link Types.Activity#MAKE_CLOTHES} activity. When the last garment
 * covering a person gives out, the log says so plainly — modesty and
 * dignity are part of the story, not a stat.
 *
 * <p>All randomness flows through {@code sim.rng}. All state is on the
 * person and persists through {@link Person#toJson()} /
 * {@link Person#fromJson(Map)}; a v1.4.0 save (no "garments" key) seeds
 * the arrival outfit.
 */
public final class Clothing {

    private Clothing() {}

    /** Fibre units needed to weave one garment. */
    public static final double FIBRE_PER_GARMENT = 4;

    // ------------------------------------------------------------ protection

    /** Total warmth bonus from what the person wears, 0..20. */
    public static double warmthBonus(Person p) {
        double total = 0;
        for (Garment g : p.garments) total += g.effectiveWarmth();
        return Math.min(20, total);
    }

    /** Total rain protection from what the person wears, 0..70. */
    public static double rainProtection(Person p) {
        double total = 0;
        for (Garment g : p.garments) total += g.effectiveRain();
        return Math.min(70, total);
    }

    /** Total sun protection from what the person wears, 0..70. */
    public static double sunProtection(Person p) {
        double total = 0;
        for (Garment g : p.garments) total += g.effectiveSun();
        return Math.min(70, total);
    }

    /** Total insect protection from what the person wears, 0..85. */
    public static double insectProtection(Person p) {
        double total = 0;
        for (Garment g : p.garments) total += g.effectiveInsects();
        return Math.min(85, total);
    }

    /** Does this person have a garment covering the given slot? */
    public static boolean hasSlot(Person p, String slot) {
        for (Garment g : p.garments) {
            if (g.kind.covers(slot) && g.condition > 0) return true;
        }
        return false;
    }

    /** The worst-condition garment the person wears, or null. */
    public static Garment worstGarment(Person p) {
        Garment worst = null;
        for (Garment g : p.garments) {
            if (worst == null || g.condition < worst.condition) worst = g;
        }
        return worst;
    }

    /** True when the person is poorly clothed enough that making clothes
     *  is worth a work slot: fewer than three garments, a missing upper or
     *  lower covering, or the worst garment nearly in rags. */
    public static boolean needsClothes(Person p) {
        if (p.garments.size() < 3) return true;
        if (!hasSlot(p, "upper") || !hasSlot(p, "lower")) return true;
        Garment worst = worstGarment(p);
        return worst != null && worst.condition < 35;
    }

    /** Plain-language summary for the person page ("wearing a shirt and
     *  trousers, both worn thin"). */
    public static String outfitSummary(Person p) {
        if (p.garments.isEmpty()) return "wearing nothing — no clothes left at all";
        List<String> bits = new ArrayList<>();
        for (Garment g : p.garments) {
            String bit = g.kind.displayName();
            if (g.condition < 20) bit += " (falling apart)";
            else if (g.condition < 50) bit += " (worn thin)";
            else if (g.dirty > 80) bit += " (filthy)";
            bits.add(bit);
        }
        return "wearing " + joinBits(bits);
    }

    private static String joinBits(List<String> bits) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < bits.size(); i++) {
            if (i > 0) sb.append(i == bits.size() - 1 ? " and " : ", ");
            sb.append(bits.get(i));
        }
        return sb.toString();
    }

    // --------------------------------------------------------- arrival outfits

    /** The clothes the cast came ashore in: worn, not new, and different
     *  per person. Only adds when the person has no garments yet, so it is
     *  safe to call on load (v1.4.0 migration) as well as on world build. */
    public static void seedArrivalOutfit(Person p) {
        if (!p.garments.isEmpty()) return;
        switch (p.id) {
            case 0: // Frank, 63 — retired accountant
                add(p, Garment.Kind.SHIRT, 85, "a button-down shirt, salt-stained");
                add(p, Garment.Kind.TROUSERS, 80, "grey trousers");
                add(p, Garment.Kind.SHOES, 75, "leather shoes, soaked through");
                break;
            case 1: // Maya, 19 — fast-food worker
                add(p, Garment.Kind.SHIRT, 88, "a t-shirt");
                add(p, Garment.Kind.SHORTS, 85, "denim shorts");
                add(p, Garment.Kind.SHOES, 80, "trainers");
                break;
            case 2: // Hannah, 29 — seven months pregnant, teacher
                add(p, Garment.Kind.DRESS, 85, "a loose dress");
                add(p, Garment.Kind.SHOES, 78, "flat shoes");
                break;
            case 3: // Kevin, 34 — rideshare driver
                add(p, Garment.Kind.SHIRT, 86, "a polo shirt");
                add(p, Garment.Kind.TROUSERS, 82, "dark trousers");
                add(p, Garment.Kind.SHOES, 76, "trainers");
                break;
            case 4: // Rosa, 45 — hairdresser
                add(p, Garment.Kind.SHIRT, 88, "a blouse");
                add(p, Garment.Kind.TROUSERS, 84, "black trousers");
                add(p, Garment.Kind.SHOES, 80, "comfortable shoes");
                break;
            case 5: // Daniel, 27 — software developer
                add(p, Garment.Kind.SHIRT, 87, "a t-shirt");
                add(p, Garment.Kind.TROUSERS, 83, "jeans");
                add(p, Garment.Kind.SHOES, 79, "trainers");
                break;
            case 6: // Grace, 58 — retired librarian
                add(p, Garment.Kind.SHIRT, 86, "a cardigan over a blouse");
                add(p, Garment.Kind.SKIRT, 82, "a long skirt");
                add(p, Garment.Kind.SHOES, 77, "flat shoes");
                break;
            case 7: // Tyler, 23 — barista
                add(p, Garment.Kind.SHIRT, 89, "a t-shirt");
                add(p, Garment.Kind.SHORTS, 86, "shorts");
                add(p, Garment.Kind.SHOES, 81, "trainers");
                break;
            case 8: // Marcus, 38 — warehouse worker
                add(p, Garment.Kind.SHIRT, 84, "a work shirt");
                add(p, Garment.Kind.TROUSERS, 80, "work trousers");
                add(p, Garment.Kind.SHOES, 74, "steel-toe boots");
                break;
            case 9: // Sophie, 31 — wedding photographer
                add(p, Garment.Kind.SHIRT, 87, "a linen shirt");
                add(p, Garment.Kind.TROUSERS, 83, "light trousers");
                add(p, Garment.Kind.SHOES, 78, "walking shoes");
                break;
            default: // anyone else (should not happen for the cast)
                add(p, Garment.Kind.SHIRT, 85, "a shirt");
                add(p, Garment.Kind.TROUSERS, 85, "trousers");
                add(p, Garment.Kind.SHOES, 80, "shoes");
                break;
        }
    }

    private static void add(Person p, Garment.Kind kind, double condition, String description) {
        p.garments.add(new Garment(kind, condition, 10, description));
    }

    // -------------------------------------------------------------- wear/tear

    /** Hourly wear: clothes wear out with use, soil with wear, and get
     *  rinsed a little by rain. Called once per person per hour from
     *  {@link Sim#hourly()}. Threshold crossings are logged once, in
     *  plain language; a garment that reaches 0 is gone, and if it was
     *  the person's last covering for a slot, the log says what that
     *  means for them. */
    public static void hourlyWear(Sim sim, Person p) {
        long now = sim.elapsedMinutes;
        boolean raining = sim.island.rainMmPerHour > 0.5;
        boolean strenuous = p.activity == Types.Activity.FORAGE
                || p.activity == Types.Activity.HUNT
                || p.activity == Types.Activity.COLLECT_FIREWOOD
                || p.activity == Types.Activity.BUILD_SHELTER;
        List<Garment> ruined = new ArrayList<>();
        for (Garment g : p.garments) {
            double prevCondition = g.condition;
            double prevDirty = g.dirty;
            // v1.5 H4 (tuned): clothes last a season, not two months —
            // at 0.02/hr base, arrival clothes hit threadbare in ~60 days
            // and the log filled with falling-apart lines (29 in one 60-day run).
            double wear = 0.012 + (strenuous ? 0.015 : 0) + (raining ? 0.02 : 0);
            g.condition = Body.clamp(g.condition - wear, 0, 100);
            g.dirty = Body.clamp(g.dirty + (raining ? -2.0 : 0.3), 0, 100);
            if (prevCondition >= 20 && g.condition < 20) {
                sim.log(now, EventLog.DAILY, p.id, p.firstName + "'s " + g.kind.displayName()
                        + (pluralKind(g.kind) ? " are" : " is") + " falling apart — threadbare and torn.");
            }
            if (prevDirty < 80 && g.dirty >= 80) {
                sim.log(now, EventLog.DAILY, p.id, p.firstName + "'s " + g.kind.displayName()
                        + (pluralKind(g.kind) ? " are" : " is") + " stiff with dirt and sweat.");
            }
            if (g.condition <= 0) ruined.add(g);
        }
        for (Garment g : ruined) {
            p.garments.remove(g);
            String slot = g.kind.slot();
            sim.log(now, EventLog.DAILY, p.id, p.firstName + "'s " + g.kind.displayName()
                    + " finally gave out. It is rags now.");
            // Modesty and dignity: losing the last covering for a slot
            // is a small human moment, not a stat change.
            if (!hasSlot(p, slot)) {
                if ("lower".equals(slot)) {
                    sim.log(now, EventLog.DAILY, p.id, p.firstName
                            + " has nothing left to wear below the waist. " + Phrasing.subjCap(p)
                            + " wraps a strip of fibre around " + Phrasing.obj(p)
                            + " and tries not to think about it.");
                } else if ("upper".equals(slot)) {
                    sim.log(now, EventLog.DAILY, p.id, p.firstName
                            + " has nothing left to wear on top. " + Phrasing.subjCap(p)
                            + " keeps " + Phrasing.poss(p) + " arms folded and"
                            + " " + Phrasing.poss(p) + " chin up, and gets on with the day.");
                }
            }
        }
        // Going without any clothes at all wears on a person's comfort.
        if (p.garments.isEmpty()) {
            p.body.comfort = Body.clamp(p.body.comfort - 1, 0, 100);
        }
    }

    /** Swimming washes the wearer and their clothes. Called from the
     *  SWIM activity resolution. */
    public static void washOnSwim(Sim sim, Person p) {
        for (Garment g : p.garments) {
            g.dirty = Body.clamp(g.dirty - 60, 0, 100);
            g.condition = Body.clamp(g.condition - 1, 0, 100); // water and salt wear cloth
        }
    }

    // ----------------------------------------------------------- making clothes

    /** Work sessions a garment takes (v1.8.12 W8, W5 leftover, deep gap
     *  17): a garment is not one MAKE_CLOTHES resolve — it takes this
     *  many of them, a third of the fibre each, over days. */
    public static final int GARMENT_SESSIONS = 3;

    /** Resolve the MAKE_CLOTHES activity: weave the garment the person
     *  needs most from plant fibre. Costs fibre; practises knot-tying
     *  (weaving is knots, patiently done). */
    public static void makeClothes(Sim sim, Person p) {
        long now = sim.elapsedMinutes;
        // v1.8.12 W8 (W5 leftover, deep gap 17): a garment takes
        // GARMENT_SESSIONS resolves, not one. Progress banks per person
        // (the garment is theirs); if what they need most changes, the
        // half-made garment is abandoned and progress resets. A third
        // of the fibre goes in per session, so the total is still
        // FIBRE_PER_GARMENT.
        Garment.Kind kind = mostNeededKind(p);
        if (p.clothesKind == null || !p.clothesKind.equals(kind.name())) {
            p.clothesKind = kind.name();
            p.clothesProgress = 0;
        }
        double sessionFibre = FIBRE_PER_GARMENT / GARMENT_SESSIONS;
        if (sim.island.resource(Types.Resource.FIBRE) < sessionFibre) {
            if (sim.rng.chance(0.3)) {
                sim.log(now, EventLog.CRAFT, p.id, p.firstName
                        + " wanted to make clothes, but there is not enough fibre gathered.");
            }
            return;
        }
        sim.island.addResource(Types.Resource.FIBRE, -sessionFibre);
        // Skill grows a third per session, so a finished garment is
        // still worth +0.3 in total, as before.
        p.practice(Types.Skill.KNOT_TYING, 0.3 / GARMENT_SESSIONS, now);
        p.clothesProgress++;
        String what = kind.displayName();
        if (p.clothesProgress < GARMENT_SESSIONS) {
            sim.log(now, EventLog.CRAFT, p.id, Phrasing.pick(sim,
                    p.firstName + " worked on " + (what.endsWith("s") ? "new " : "a new ") + what + " — it is taking shape, a session at a time.",
                    p.firstName + " wove a little more of the new " + what + ". Another session or two and it will be wearable.",
                    "The " + what + " " + p.firstName + " is weaving is coming along, row by row."));
            return;
        }
        p.clothesProgress = 0;
        p.clothesKind = null;
        p.garments.add(new Garment(kind, 100, 0, "woven from plant fibre by " + p.firstName));
        sim.log(now, EventLog.CRAFT, p.id, p.firstName + " wove a new " + what + " from plant fibre.");
    }

    /** The garment this person needs most: a missing slot first (lower
     *  before upper — modesty), then the worst-condition garment replaced. */
    public static Garment.Kind mostNeededKind(Person p) {
        if (!hasSlot(p, "lower")) return p.female ? Garment.Kind.SKIRT : Garment.Kind.TROUSERS;
        if (!hasSlot(p, "upper")) return Garment.Kind.SHIRT;
        if (!hasSlot(p, "feet")) return Garment.Kind.SHOES;
        if (!hasSlot(p, "head")) return Garment.Kind.HAT;
        Garment worst = worstGarment(p);
        if (worst != null) return worst.kind;
        return Garment.Kind.SHIRT;
    }

    private static boolean pluralKind(Garment.Kind k) {
        return k == Garment.Kind.SHOES || k == Garment.Kind.TROUSERS || k == Garment.Kind.SHORTS;
    }
}
