package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Individual plants and trees — and the forest itself (v1.5: gaps M3, L2).
 *
 * <p>Before v1.5 {@code Resource.FRUIT} was a magic scalar that refilled
 * itself (+10/day) and firewood regrew +1.0/day UNCAPPED — infinite wood
 * from nowhere, forever. Now the fruit grows on countable trees, and
 * the wood comes from a forest that can be used up:
 *
 * <ul>
 *   <li><b>trees</b> — each has a species, a place, an age in days, a
 *       fruit load (meals of ripe fruit hanging on it), and a state
 *       (sapling, young, mature, old, dead). Coconut palms, breadfruit
 *       and mango trees, in the jungle and at the spring and cove;</li>
 *   <li><b>fruiting</b> — a mature tree fruits in its season (wet and
 *       hot best, dry worst), more on good soil, less in a dry year.
 *       The island FRUIT resource mirrors the total ripe fruit on the
 *       trees — it is a count now, not a magic number;</li>
 *   <li><b>harvest</b> — foraging picks fruit off a real tree
 *       ({@link #harvest(Sim, Person)}), and every harvest takes a
 *       little out of the soil;</li>
 *   <li><b>cutting and firewood</b> — gathering firewood takes fallen
 *       wood first, then cuts a tree when there is nothing fallen
 *       ({@link #gatherFirewood(Sim, Person)}). Cut too much and the
 *       forest thins, the fruit thins with it, and the log says so;</li>
 *   <li><b>planting</b> — a seed from a fruit, planted in good soil,
 *       becomes a sapling ({@link #plantTree(Sim, Person, Types.Place)}).
 *       Saplings take years to bear — planting is for the future, not
 *       for lunch. v1.6 smallworld: a planted tree is an individual —
 *       it gets a name ("Maya's mango"), a planter, and a visible
 *       growth stage (sapling → young → bearing → old → dead); a
 *       planted tree outliving its planter is logged, and firewood
 *       gathering cuts an anonymous tree while one stands.</li>
 * </ul>
 *
 * <p>All randomness flows through {@code sim.rng}; all state persists
 * in JSON with tolerant defaults (an older save seeds the forest from
 * the fruit scalar it had).
 */
public final class Forest {

    /** Tree species. */
    public enum Species {
        COCONUT, BREADFRUIT, MANGO,
        // v2.0 Phase 2a: appended at the end only, never inserted or
        // reordered — species are persisted by name, and the Deep
        // Jungle's new fruit and nut trees. BANANA (fruit), CHESTNUT (nut).
        BANANA, CHESTNUT
    }

    /** One tree. */
    public static final class Tree {
        public Species species;
        public Types.Place place;
        /** Age in days. */
        public int ageDays;
        /** Meals of ripe fruit hanging on the tree right now. */
        public double fruit;
        public boolean alive = true;
        // v1.6 smallworld: a planted tree is an individual with a
        // history — a name, who planted it, and when.
        /** A name someone gave it ("" = unnamed, just a tree). */
        public String name = "";
        /** Person id who planted it (-1 = wild, grew on its own). */
        public int planterId = -1;
        /** Sim minute it was planted (-1 = wild). */
        public long plantedMinute = -1;
        /** The "still stands" line for a dead planter has been logged. */
        public boolean planterDeathNoted = false;

        public Tree(Species species, Types.Place place, int ageDays) {
            this.species = species;
            this.place = place;
            this.ageDays = ageDays;
        }

        /** Was this tree planted by a person (rather than wild)? */
        public boolean isPlanted() { return planterId >= 0; }

        /** Does it have a name someone gave it? */
        public boolean isNamed() { return name != null && !name.isEmpty(); }

        /** Growth stage, visible in the log and on the island page:
         *  sapling (first year) → young → bearing → old → dead. */
        public String stageName() {
            if (!alive) return "dead";
            if (ageDays < 365) return "sapling";
            if (ageDays < 365 * 3) return "young";
            if (ageDays < 365 * 25) return "bearing";
            return "old";
        }

        /** What to call it in the log: its name, or its kind. */
        public String displayName() {
            return isNamed() ? name : name();
        }

        /** Fruit a mature tree of this species can hold. */
        public double fruitCapacity() {
            switch (species) {
                case COCONUT: return 8;
                case BREADFRUIT: return 10;
                case BANANA: return 8;   // v2.0 Phase 2a: Deep Jungle fruit
                case CHESTNUT: return 12; // v2.0 Phase 2a: Deep Jungle nuts
                default: return 6; // MANGO
            }
        }

        /** Is the tree old enough to bear fruit? */
        public boolean bearsFruit() {
            return alive && ageDays >= 365;
        }

        /** Plain name, for the log. */
        public String name() {
            switch (species) {
                case COCONUT: return "coconut palm";
                case BREADFRUIT: return "breadfruit tree";
                case BANANA: return "banana plant"; // v2.0 Phase 2a
                case CHESTNUT: return "chestnut tree"; // v2.0 Phase 2a
                default: return "mango tree";
            }
        }

        public Map<String, Object> toJson() {
            Map<String, Object> m = new HashMap<>();
            m.put("species", species.name());
            m.put("place", place.name());
            m.put("ageDays", ageDays);
            m.put("fruit", fruit);
            m.put("alive", alive);
            // v1.6 smallworld: a planted tree's history.
            m.put("name", name);
            m.put("planterId", planterId);
            m.put("plantedMinute", plantedMinute);
            m.put("planterDeathNoted", planterDeathNoted);
            return m;
        }

        public static Tree fromJson(Map<String, Object> m) {
            Species s;
            try {
                s = Species.valueOf(Json.str(m, "species", "COCONUT"));
            } catch (IllegalArgumentException e) {
                s = Species.COCONUT;
            }
            Types.Place p;
            try {
                p = Types.Place.valueOf(Json.str(m, "place", "JUNGLE"));
            } catch (IllegalArgumentException e) {
                p = Types.Place.JUNGLE;
            }
            Tree t = new Tree(s, p, Json.integer(m, "ageDays", 365));
            t.fruit = Json.num(m, "fruit", 0);
            t.alive = Json.bool(m, "alive", true);
            // v1.6 smallworld: older saves have wild, unnamed trees.
            t.name = Json.str(m, "name", "");
            t.planterId = Json.integer(m, "planterId", -1);
            t.plantedMinute = Json.lng(m, "plantedMinute", -1);
            t.planterDeathNoted = Json.bool(m, "planterDeathNoted", false);
            return t;
        }
    }

    public final List<Tree> trees = new ArrayList<>();
    /** Fallen wood lying on the forest floor (meals of firewood). */
    public double fallenWood = 20;
    /** v2.0 geography: deadwood in the deep jungle, and where the last load came from. */
    public double fallenWoodDeep = 120;
    public Types.Place lastWoodPlace = Types.Place.JUNGLE;
    /** Sim minute of the last "forest thinning" log line. */
    public long lastThinLogMinute = -100000;
    /** Sim minute of the last "no wood" log line. */
    public long lastNoWoodLogMinute = -100000;

    public Forest() {
        seedForest();
    }

    private void seedForest() {
        // 24 trees: a real forest, mostly mature, some young.
        for (int i = 0; i < 10; i++) trees.add(new Tree(Species.COCONUT, Types.Place.JUNGLE, 700 + i * 90));
        for (int i = 0; i < 7; i++) trees.add(new Tree(Species.BREADFRUIT, Types.Place.JUNGLE, 500 + i * 120));
        for (int i = 0; i < 4; i++) trees.add(new Tree(Species.MANGO, Types.Place.JUNGLE, 400 + i * 150));
        trees.add(new Tree(Species.COCONUT, Types.Place.COVE, 900));
        trees.add(new Tree(Species.MANGO, Types.Place.SPRING, 800));
        trees.add(new Tree(Species.BREADFRUIT, Types.Place.SPRING, 600));
        // v2.0 Phase 2a: the Deep Jungle's own fruit and nut trees.
        for (int i = 0; i < 4; i++) trees.add(new Tree(Species.BANANA, Types.Place.DEEP_JUNGLE, 500 + i * 130));
        for (int i = 0; i < 3; i++) trees.add(new Tree(Species.CHESTNUT, Types.Place.DEEP_JUNGLE, 600 + i * 150));
        for (Tree t : trees) t.fruit = t.fruitCapacity() * 0.5;
    }

    /** Living trees. */
    public int treeCount() {
        int n = 0;
        for (Tree t : trees) if (t.alive) n++;
        return n;
    }

    /** Total ripe fruit hanging on living trees. */
    public double totalFruit() {
        double sum = 0;
        for (Tree t : trees) if (t.alive) sum += t.fruit;
        return sum;
    }

    /** Ripe-fruit capacity of the BEARING trees only (v1.8.12 W9).
     *  Saplings (age < 365d) cannot bear fruit yet, so counting their
     *  capacity in the depensation ratio mismeasures depletion: the
     *  forest gains ~100 saplings in 266 days and the denominator
     *  inflates ~5x while the productive stock barely changes. */
    public double bearingFruitCapacity() {
        double sum = 0;
        for (Tree t : trees) if (t.bearsFruit()) sum += t.fruitCapacity();
        return sum;
    }

    /** Total ripe-fruit capacity of the living trees (v1.8.12 W7, R11 depensation). */
    public double totalFruitCapacity() {
        double sum = 0;
        for (Tree t : trees) if (t.alive) sum += t.fruitCapacity();
        return sum;
    }

    /** Mirror the fruit total into the island resource (the old scalar
     *  is now a count of what is actually on the trees). */
    public void mirrorFruit(Sim sim) {
        sim.island.resources[Types.Resource.FRUIT.ordinal()] = totalFruit();
    }

    // ------------------------------------------------------------ harvest

    /** Pick fruit off a real tree. Returns meals found (0 if nothing
     *  is ripe). Harvesting takes a little out of the soil under the
     *  tree. Called from {@code Agent.resolveForage}. */
    /** Where the last harvest() picked its fruit (v2.0 geography). */
    public Types.Place lastHarvestPlace = Types.Place.JUNGLE;

    /**
     * v2.0 geography: where a forager would go today. People know their
     * island: they go where the most fruit hangs, less what the walk
     * costs -- so the trees near camp are picked first, and the deep
     * jungle and the far groves are worth the trip once those are bare.
     */
    public Types.Place bestGround(Sim sim, Person p) {
        double[] fruit = new double[Types.Place.values().length];
        for (Tree t : trees) {
            if (t.alive && t.bearsFruit() && t.fruit >= 1 && sim.island.isDiscovered(t.place)) {
                fruit[t.place.ordinal()] += t.fruit;
            }
        }
        Types.Place best = null;
        double bestScore = 0;
        for (Types.Place pl : Types.Place.values()) {
            if (fruit[pl.ordinal()] <= 0) continue;
            double walk = Geography.walkMinutes(Types.Place.BEACH, pl);
            // A meal of fruit is worth roughly twenty minutes of walking; nobody
            // sets off on a long trip late in the day.
            // One trip brings home three meals at most however much hangs, so
            // a far grove only wins once the near trees are nearly bare. On
            // the bigger island an hour's extra walking each way costs about
            // what a meal is worth. (The first rule here valued a meal at
            // twenty minutes' walk and sent whole camps to the deep jungle
            // for fruit they could not carry; twelve people starved in six
            // weeks across twelve test islands.)
            double score = Math.min(3, fruit[pl.ordinal()]) - walk / 60.0;
            if (sim.hourOfDay() >= 13 && walk > 60) score -= 6;
            if (best == null || score > bestScore) { best = pl; bestScore = score; }
        }
        return best;
    }

    public int harvest(Sim sim, Person p) {
        Types.Place ground = bestGround(sim, p);
        List<Tree> bearing = new ArrayList<>();
        for (Tree t : trees) {
            if (t.alive && t.bearsFruit() && t.fruit >= 1 && (ground == null || t.place == ground)) bearing.add(t);
        }
        if (bearing.isEmpty()) return 0;
        lastHarvestPlace = bearing.get(0).place;
        Tree t = bearing.get(sim.rng.nextInt(bearing.size()));
        int found = (int) Math.min(t.fruit, sim.rng.nextInt(1, 4)); // v1.5 integration: was 1-2 — a successful forage in a fruiting forest brings home a little more; the tree's fruit still caps it
        t.fruit -= found;
        sim.soil.deplete(sim, t.place, 0.05 * found);
        mirrorFruit(sim);
        return found;
    }

    /**
     * v2.0 bigger island: nobody walks an hour to pick one fruit. On a
     * long trip the forager fills the basket -- up to {@code more} extra
     * meals from the trees at that place, if they are hanging there.
     */
    public int harvestMore(Sim sim, Types.Place place, int more) {
        int got = 0;
        for (Tree t : trees) {
            if (got >= more) break;
            if (!t.alive || !t.bearsFruit() || t.place != place) continue;
            int take = (int) Math.min(t.fruit, more - got);
            if (take <= 0) continue;
            t.fruit -= take;
            got += take;
        }
        if (got > 0) mirrorFruit(sim);
        return got;
    }

    /** Gather firewood: fallen wood first, then — only when there is
     *  nothing fallen — cut a young tree. Returns the firewood gained.
     *  Called from {@code Agent.resolveFirewood}, replacing the old
     *  magic +6/day. */
    public double gatherFirewood(Sim sim, Person p) {
        long now = sim.elapsedMinutes;
        lastWoodPlace = Types.Place.JUNGLE;
        if (fallenWood >= 3) {
            double take = Math.min(6, fallenWood);
            fallenWood -= take;
            sim.island.addResource(Types.Resource.FIREWOOD, take);
            return take;
        }
        // v2.0 geography: the woods near camp are picked clean -- the deep
        // jungle has plenty, for anyone who makes the walk.
        if (fallenWoodDeep >= 3 && sim.island.isDiscovered(Types.Place.DEEP_JUNGLE)) {
            double take = Math.min(8, fallenWoodDeep);
            fallenWoodDeep -= take;
            sim.island.addResource(Types.Resource.FIREWOOD, take);
            lastWoodPlace = Types.Place.DEEP_JUNGLE;
            return take;
        }
        // Nothing fallen: cut a mature tree, never a sapling and never
        // below ten MATURE trees — saplings do not count toward the
        // floor, because a forest of saplings bears no fruit for a
        // year. (An earlier cut counted every living tree, so two new
        // saplings licensed cutting the last fruiting trees and the
        // camp starved with a forest of one-week-old palms.)
        int mature = 0;
        for (Tree t : trees) if (t.alive && t.ageDays >= 365) mature++;
        Tree cut = null;
        if (mature > 10) {
            // v2.0 banana/chestnut fix: the Deep Jungle's banana and
            // chestnut trees are food, not fuel — a banana plant is a
            // soft herbaceous pseudostem, not firewood, and the chestnut
            // is the camp's only nut tree. The 2a trees were all burned
            // for firewood in year 1 and never came back (regrowth and
            // forager planting only grow coconut/breadfruit/mango), so
            // firewood cutting skips both species in every pass: cut
            // timber while timber stands, and go without rather than
            // burn the food plants (the "found almost nothing" path
            // below already models that).
            // v1.6 smallworld: a named tree is someone's tree — cut an
            // anonymous one while there is one standing. Only when every
            // mature tree has a name does a named tree fall for firewood.
            for (Tree t : trees) {
                if (t.alive && t.ageDays >= 365 && !t.isNamed()
                        && t.species != Species.BANANA && t.species != Species.CHESTNUT) { cut = t; break; }
            }
            if (cut == null) {
                for (Tree t : trees) {
                    if (t.alive && t.ageDays >= 365
                            && t.species != Species.BANANA && t.species != Species.CHESTNUT) { cut = t; break; }
                }
            }
        }
        if (cut == null) {
            if (now - lastNoWoodLogMinute > Sim.DAY_MINUTES) {
                lastNoWoodLogMinute = now;
                sim.log(now, EventLog.FOOD, p.id,
                        p.firstName + " went for firewood and found almost nothing. The forest near camp is picked clean.");
            }
            return 0;
        }
        cut.alive = false;
        // v1.6 smallworld: cutting a named tree is logged by name.
        if (cut.isNamed()) {
            Person planter = sim.getPerson(cut.planterId);
            sim.log(now, EventLog.FOOD, p.id,
                    p.firstName + " cut down " + cut.displayName() + " for firewood — "
                            + (planter == null ? "a tree someone had planted."
                            : planter.firstName + " had planted it."));
        }
        sim.island.addResource(Types.Resource.FIREWOOD, 6);
        sim.soil.deplete(sim, cut.place, 0.5);
        if (treeCount() < 10 && now - lastThinLogMinute > 3 * Sim.DAY_MINUTES) {
            lastThinLogMinute = now;
            sim.log(now, EventLog.FOOD, -1,
                    "The forest near camp is thinning. They have cut so many trees that the fruit is thinning with them.");
        }
        return 6;
    }

    /** Plant a seed from a fruit. Costs one meal of fruit from the
     *  stores. Returns false when there is no fruit to plant from. */
    public boolean plantTree(Sim sim, Person p, Types.Place place) {
        // A seed comes from a fruit meal in the stores.
        FoodItem fruit = null;
        for (FoodItem f : sim.island.foodStores) {
            if (f.kind == Types.FoodKind.FRUIT && f.meals >= 1 && !f.isSpoiled(sim.elapsedMinutes)) {
                fruit = f;
                break;
            }
        }
        if (fruit == null) return false;
        fruit.meals -= 1;
        if (fruit.meals <= 0) sim.island.foodStores.remove(fruit);
        // v2.0 Phase 2a: planting in the Deep Jungle grows the Deep
        // Jungle's own fruit and nut trees; everywhere else the
        // existing pick is untouched (same draws, same order).
        Species s;
        if (place == Types.Place.DEEP_JUNGLE) {
            s = sim.rng.chance(0.5) ? Species.BANANA : Species.CHESTNUT;
        } else {
            s = sim.rng.chance(0.5) ? Species.COCONUT
                    : sim.rng.chance(0.5) ? Species.BREADFRUIT : Species.MANGO;
        }
        Tree sapling = new Tree(s, place, 0);
        trees.add(sapling);
        // v1.6 smallworld: a planted tree gets a name and a planter —
        // it is an individual now, not just a tree. The name is the
        // planter's name on the kind: "Maya's mango".
        sapling.planterId = p.id;
        sapling.plantedMinute = sim.elapsedMinutes;
        sapling.name = p.firstName + "'s " + sapling.name();
        sim.soil.deplete(sim, place, 0.2);
        sim.log(sim.elapsedMinutes, EventLog.FOOD, p.id,
                p.firstName + " planted a " + sapling.name() + " seed near the " + placeName(place)
                        + ". They call it " + sapling.name + ". It will be years before it bears fruit — but it is a start.");
        return true;
    }

    private static String placeName(Types.Place place) {
        switch (place) {
            case JUNGLE: return "jungle";
            case STREAM: return "stream";
            case SPRING: return "spring";
            case CAVE: return "cave";
            case HILLTOP: return "hilltop";
            case CLIFFS: return "cliffs";
            case COVE: return "cove";
            case CRATER: return "crater";
            case FAR_BEACH: return "far beach";
            case MANGROVE: return "mangrove";
            case VALLEY: return "valley";
            case OLD_SETTLEMENT: return "old settlement";
            case FALLS: return "falls";
            case SIGNAL_POINT: return "signal point";
            case DEEP_JUNGLE: return "deep jungle";
            default: return "beach";
        }
    }

    // ------------------------------------------------------------ daily hook

    /** One sim-day: trees age, fruit ripens in season, fallen wood
     *  accumulates a little, dead trees are cleared. Called from
     *  {@code Sim.daily()} — this REPLACES the old scalar fruit
     *  regrow (+10/day) and the uncapped firewood regrow (+1.0/day). */
    public void tickDaily(Sim sim) {
        // v1.8.4 G2 SkyTime: a wet/dry climate epoch moves fruit
        // ripening by up to +/-10% (1.0 when the epoch is normal).
        double fruitMult = Seasons.fruitMultiplier(sim) * Climate.rainMultiplier(sim)
                * SkyTime.fruitMultiplier(sim);
        // v1.8.12 W7 (research R11): depensation — fruit ripens slower
        // once the standing fruit falls below half the forest's
        // capacity (the easy first weeks eat the group's future).
        // v1.8.12 W9 (R11 damping): the depensation ratio keys on
        // standing ripe fruit vs total capacity, and a camp eating the
        // yield as it ripens holds standing fruit near zero — so the
        // 0.25x tier engaged permanently even in a healthy, growing
        // forest, starving the camp over 266 days (DiagStocks: fruit
        // 0-7% of capacity by day 100-266 while fish stayed >59% and
        // shellfish grew). Two call-site dampings, Research7 itself
        // untouched (its exact values are probe-pinned): (1) the ratio
        // keys on BEARING capacity only — saplings cannot fruit, so
        // their capacity inflated the denominator ~5x; (2) the applied
        // fruit factor is floored at 0.6, so a depleted forest still
        // ripens slower than a full one (the probe's live fruit A/B
        // needs <0.75 and stays green). Fish/crab/shellfish depensation
        // is untouched — their stocks never collapse in live play.
        double fruitDep = Math.max(0.6, Research7.depensationFactor(totalFruit(), bearingFruitCapacity()));
        for (Tree t : trees) {
            if (!t.alive) continue;
            t.ageDays++;
            if (t.bearsFruit()) {
                double soil = sim.soil.quality(t.place) / 100.0;
                double ripen = 1.0 * fruitMult * (0.5 + soil) * fruitDep;
                t.fruit = Math.min(t.fruitCapacity(), t.fruit + ripen);
            }
            // Old trees die of age, rarely.
            if (t.ageDays > 365 * 40 && sim.rng.chance(0.001)) {
                t.alive = false;
                fallenWood += 8;
                // v1.6 smallworld: a named tree's death is logged by name.
                if (t.isNamed()) {
                    sim.log(sim.elapsedMinutes, EventLog.DAILY, -1,
                            t.displayName() + " has died of old age in the " + placeName(t.place)
                                    + ". It stood for over forty years.");
                }
            }
            // v1.6 smallworld: a planted tree outliving its planter is a
            // real, visible thing — said once, when the planter is gone.
            if (t.alive && t.isPlanted() && !t.planterDeathNoted) {
                Person planter = sim.getPerson(t.planterId);
                if (planter != null && !planter.alive) {
                    t.planterDeathNoted = true;
                    // v2.0: said once for the planter, not once per tree (ten lines in one morning).
                    boolean said = false;
                    for (EventLog.Entry e : sim.log.since(sim.elapsedMinutes - 1440)) {
                        if (e.text.endsWith(", though " + planter.firstName + " is gone.")) { said = true; break; }
                    }
                    if (!said) sim.log(sim.elapsedMinutes, EventLog.DAILY, planter.id,
                            "The trees " + planter.firstName + " planted still stand in the " + placeName(t.place)
                                    + ", though " + planter.firstName + " is gone.");
                }
            }
        }
        trees.removeIf(t -> !t.alive && t.ageDays > 365 * 40);
        // Fallen wood: branches fall every day, capped — the forest
        // floor is the sustainable fire supply, and a jungle drops
        // dead wood fast enough to feed a camp's fire without
        // cutting live trees. (At 1.5/day the fire starved and the
        // camp cut its fruiting trees for fuel.)
        // v2.0: a forested island drops far more deadwood than one
        // campfire burns. At the old 4 a day the camp could gather about a
        // quarter of what the fire needed, spent ~15 person-hours a day
        // looking, and still lost the fire almost every night.
        fallenWood = Math.min(240, fallenWood + 18);
        // v2.0 bigger island: once the bamboo grove is known, cut bamboo
        // is carried back with the deadwood -- it grows faster than anything.
        fallenWoodDeep = Math.min(300, fallenWoodDeep + 14
                + (sim.island.isDiscovered(Types.Place.BAMBOO_GROVE) ? 8 : 0));
        mirrorFruit(sim);
    }

    /** One line for the island page. */
    public String summary() {
        String base = "Forest: " + treeCount() + " trees, " + (int) totalFruit()
                + " meals of fruit hanging, " + (int) fallenWood + " fallen wood.";
        // v1.6 smallworld: the named trees, with their growth stages.
        List<String> named = new ArrayList<>();
        for (Tree t : trees) {
            if (t.alive && t.isNamed()) named.add(t.displayName() + " (" + t.stageName() + ")");
        }
        if (named.isEmpty()) return base;
        StringBuilder sb = new StringBuilder(base);
        sb.append(" Named: ");
        for (int i = 0; i < Math.min(3, named.size()); i++) {
            if (i > 0) sb.append(", ");
            sb.append(named.get(i));
        }
        if (named.size() > 3) sb.append(", and ").append(named.size() - 3).append(" more");
        sb.append(".");
        return sb.toString();
    }

    // ------------------------------------------------------------- persistence

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        List<Object> ts = new ArrayList<>();
        for (Tree t : trees) ts.add(t.toJson());
        m.put("trees", ts);
        m.put("fallenWood", fallenWood);
        m.put("fallenWoodDeep", fallenWoodDeep);
        m.put("lastThinLogMinute", lastThinLogMinute);
        m.put("lastNoWoodLogMinute", lastNoWoodLogMinute);
        return m;
    }

    public void fromJson(Map<String, Object> m) {
        trees.clear();
        for (Object o : Json.list(m, "trees")) {
            if (o instanceof Map) trees.add(Tree.fromJson((Map<String, Object>) o));
        }
        if (trees.isEmpty()) seedForest(); // older save: seed from scratch
        fallenWood = Json.num(m, "fallenWood", 20);
        fallenWoodDeep = Json.num(m, "fallenWoodDeep", 120);
        lastThinLogMinute = Json.lng(m, "lastThinLogMinute", -100000);
        lastNoWoodLogMinute = Json.lng(m, "lastNoWoodLogMinute", -100000);
    }
}
