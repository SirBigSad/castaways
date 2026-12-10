package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Salt and preservation (v1.5: gap I11).
 *
 * <p>Before v1.5 there was no salt and no dried food: {@code DRYING_RACK}
 * and {@code Skill.PRESERVING} existed with no machinery, and spoilage
 * was a fixed deadline. Now:
 *
 * <ul>
 *   <li><b>salt</b> — seawater evaporated in the sun. A person fills a
 *       shallow rock pool or a bark tray at the beach (MAKE_SALT) and
 *       the sun does the work over a day or two: about 0.5 kg of salt
 *       per tray. Salt is a real stock, in kilograms;</li>
 *   <li><b>drying</b> — raw fish, fruit or meat hung on a drying rack
 *       (DRY_FOOD) dries over a day: it keeps four times as long, and
 *       moulds four times as slowly (see {@code Spoilage}). Drying on
 *       rocks without a rack works, but slower;</li>
 *   <li><b>salting</b> — dried food rubbed with salt keeps longer
 *       still (eight times the raw shelf life) and is worth the salt;</li>
 *   <li><b>the skill</b> — PRESERVING grows only here, from drying
 *       and salting real food. The interim wire from cooking (a
 *       half-gain in {@code Agent.resolveCook}) is retired: cooking
 *       teaches cooking, preserving teaches preserving.</li>
 * </ul>
 *
 * <p>All randomness flows through {@code sim.rng}; all state persists
 * in JSON with tolerant defaults.
 */
public final class SaltAndPreserving {

    /** Kilograms of salt in the camp store. */
    public double saltKg = 0;
    /** Salt trays evaporating right now: litres of seawater in each. */
    public final List<Double> evaporating = new ArrayList<>();
    /** Sim minute of the last "salt ready" log line. */
    public long lastSaltLogMinute = -100000;
    /** Sim minute of the last "drying done" log line. */
    public long lastDryLogMinute = -100000;
    /** Diagnostic: meals dried, meals salted, salt made. */
    public int mealsDried;
    public int mealsSalted;
    public double saltMadeKg;

    /** Salt needed to salt one meal of dried food, in kg. */
    public static final double SALT_PER_MEAL = 0.05;
    /** Shelf-life multiplier for dried food. */
    public static final double DRIED_MULTIPLIER = 4;
    /** Shelf-life multiplier for dried + salted food. */
    public static final double SALTED_MULTIPLIER = 8;

    /** Does the camp have a drying rack? */
    public static boolean hasRack(Sim sim) {
        for (Structure s : sim.island.structures) {
            if (s.type == Types.StructureType.DRYING_RACK && s.condition > 0) return true;
        }
        return false;
    }

    /** Build a drying rack (called from the DRY_FOOD resolve when the
     *  camp has none and the person chooses to rig one first). */
    public static void buildRack(Sim sim, Person p) {
        sim.island.structures.add(new Structure(Types.StructureType.DRYING_RACK,
                Types.Place.BEACH, sim.elapsedMinutes, "a drying rack of sticks and fibre"));
        sim.log(sim.elapsedMinutes, EventLog.CRAFT, p.id,
                p.firstName + " rigged a drying rack from sticks and fibre. Food hung on it will keep for days.");
    }

    // ------------------------------------------------------------ salt

    /** Start a salt tray: fill a shallow pool with seawater. The sun
     *  evaporates it over the next day or two. Called from
     *  {@code Agent.resolveMakeSalt}. */
    public void startTray(Sim sim, Person p) {
        evaporating.add(2.0); // 2 litres of seawater per tray
        // v1.6.2 uniqueness: this was the proof line — one fixed
        // template, fired twice in two hours with only the name swapped.
        // Eight distinct wordings now, picked on aliveRng.
        sim.log(sim.elapsedMinutes, EventLog.FOOD, p.id,
                Phrasing.pick(sim,
                        p.firstName + " filled a shallow pool with seawater to evaporate. Salt, if the sun holds.",
                        p.firstName + " scooped seawater into a hollow in the rock and left it for the sun to work on.",
                        p.firstName + " poured seawater into a flat pool scooped out of the sand, to dry into salt.",
                        p.firstName + " set another salt tray going — seawater in a shallow pool, the sun doing the work.",
                        p.firstName + " ladled seawater into the tray and spread it thin so it dries faster.",
                        p.firstName + " filled a rock pool with seawater and marked it with a stick, so nobody steps in it.",
                        p.firstName + " left seawater standing in a shallow pan of sand. Salt by tomorrow, with luck.",
                        p.firstName + " tipped a container of seawater into the salt hollow and covered it with leaves against the wind."));
    }

    /** One sim-hour: the sun evaporates the trays. A tray is done when
     *  its water is gone — about a day of sun. Called from
     *  {@code Sim.hourly()}. */
    public void tickHourly(Sim sim) {
        if (evaporating.isEmpty()) return;
        long now = sim.elapsedMinutes;
        // Evaporation only in daylight, faster when hot and dry.
        if (sim.isNight() || sim.island.rainMmPerHour > 0.5) return;
        double rate = sim.island.tempC > 30 ? 0.15 : 0.08;
        for (int i = evaporating.size() - 1; i >= 0; i--) {
            double left = evaporating.get(i) - rate;
            if (left <= 0) {
                evaporating.remove(i);
                saltKg += 0.5;
                saltMadeKg += 0.5;
                if (now - lastSaltLogMinute > Sim.DAY_MINUTES) {
                    lastSaltLogMinute = now;
                    sim.log(now, EventLog.FOOD, -1,
                            Phrasing.pick(sim,
                                    "The salt tray has dried out. There is a white crust of salt in the bottom of the pool — about half a kilo.",
                                    "The salt tray dried out in the sun. A white crust lines the bottom — about half a kilo of salt.",
                                    "The pool is dry and the salt is left behind, white as frost. Half a kilo, near enough.",
                                    "The sun did its work: the tray is dry, and there is a good crust of salt to scrape up.",
                                    "The seawater is gone and the salt stayed. Half a kilo in the bottom of the tray.",
                                    "Another tray dried. The salt crust is thin but real — half a kilo, scraped up careful."));
                }
            } else {
                evaporating.set(i, left);
            }
        }
    }

    // ------------------------------------------------------------ drying

    /** Dry food: take raw fish, fruit or meat from the camp store and
     *  hang it to dry. Dried food keeps 4x as long; rubbed with salt
     *  (when there is salt to spare) it keeps 8x. Practises PRESERVING
     *  — the real wire. Called from {@code Agent.resolveDryFood}. */
    public void dryFood(Sim sim, Person p) {
        long now = sim.elapsedMinutes;
        if (!hasRack(sim)) buildRack(sim, p);
        FoodItem raw = null;
        for (FoodItem f : sim.island.foodStores) {
            if ((f.kind == Types.FoodKind.FISH_RAW || f.kind == Types.FoodKind.FRUIT
                    || f.kind == Types.FoodKind.MEAT)
                    && !f.dried && f.meals > 0 && !f.isSpoiled(now) && f.place == Types.Place.BEACH) {
                raw = f;
                break;
            }
        }
        if (raw == null) {
            sim.log(now, EventLog.FOOD, p.id,
                    Phrasing.pick(sim,
                            p.firstName + " went to dry food, but there is nothing fresh in the stores to dry.",
                            p.firstName + " checked the stores for something to dry, and found nothing fresh.",
                            p.firstName + " went to the drying rack with empty hands — nothing fresh to hang up.",
                            p.firstName + " looked for fresh food to dry and came back with nothing.",
                            p.firstName + " stood at the rack a while, then walked away. Nothing fresh to dry today."));
            return;
        }
        int meals = (int) Math.min(raw.meals, 3);
        boolean salted = saltKg >= SALT_PER_MEAL * meals;
        // Split the store entry: dry `meals` of it.
        if (meals >= raw.meals) {
            raw.dried = true;
            raw.salted = salted;
            long base = raw.expiryMinute - now;
            raw.expiryMinute = now + (long) (base * (salted ? SALTED_MULTIPLIER : DRIED_MULTIPLIER));
            raw.mould = 0;
            raw.mouldStage = 0;
        } else {
            raw.meals -= meals;
            FoodItem dried = new FoodItem(raw.kind, meals, now + 4 * 1440);
            dried.dried = true;
            dried.salted = salted;
            dried.place = Types.Place.BEACH;
            if (salted) dried.expiryMinute = now + 8 * 1440;
            sim.island.foodStores.add(dried);
        }
        if (salted) {
            saltKg -= SALT_PER_MEAL * meals;
            mealsSalted += meals;
        }
        mealsDried += meals;
        p.practice(Types.Skill.PRESERVING, 0.30 * (1.0 - p.skill(Types.Skill.PRESERVING) / 120.0), now);
        if (now - lastDryLogMinute > Sim.DAY_MINUTES) {
            lastDryLogMinute = now;
            sim.log(now, EventLog.FOOD, p.id,
                    p.firstName + " hung " + meals + " meal" + (meals > 1 ? "s" : "") + " worth of food on the drying rack"
                    + (salted ? ", rubbed with salt. It will keep for weeks." : ". It will keep for days now."));
        }
    }

    /** One line for the camp page. */
    public String summary() {
        return "Salt: " + Units.pounds(saltKg) + ". Dried " + mealsDried
                + " meals, salted " + mealsSalted + " meals."
                + (evaporating.isEmpty() ? "" : " " + evaporating.size() + " salt tray(s) evaporating.");
    }

    // ------------------------------------------------------------- persistence

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        m.put("saltKg", saltKg);
        List<Object> ev = new ArrayList<>();
        for (double v : evaporating) ev.add(v);
        m.put("evaporating", ev);
        m.put("lastSaltLogMinute", lastSaltLogMinute);
        m.put("lastDryLogMinute", lastDryLogMinute);
        m.put("mealsDried", mealsDried);
        m.put("mealsSalted", mealsSalted);
        m.put("saltMadeKg", saltMadeKg);
        return m;
    }

    public void fromJson(Map<String, Object> m) {
        saltKg = Json.num(m, "saltKg", 0);
        evaporating.clear();
        for (Object o : Json.list(m, "evaporating")) {
            if (o instanceof Number) evaporating.add(((Number) o).doubleValue());
        }
        lastSaltLogMinute = Json.lng(m, "lastSaltLogMinute", -100000);
        lastDryLogMinute = Json.lng(m, "lastDryLogMinute", -100000);
        mealsDried = Json.integer(m, "mealsDried", 0);
        mealsSalted = Json.integer(m, "mealsSalted", 0);
        saltMadeKg = Json.num(m, "saltMadeKg", 0);
    }
}
