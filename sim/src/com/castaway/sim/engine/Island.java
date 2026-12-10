package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The island: geography, resources, wildlife, weather, structures, tools,
 * food stores and the fire. Every thing is tracked with a quantity.
 */
public final class Island {
    // --- discovery
    public final boolean[] discovered = new boolean[Types.Place.values().length];
    /** Sim minute each place was discovered (for the log). */
    public final long[] discoveredMinute = new long[Types.Place.values().length];

    // --- resources (quantities)
    public final double[] resources = new double[Types.Resource.values().length];

    // --- v2.0 Phase 1: per-place resources (display + persistence only).
    // Indexed [Place][Resource]. A display-only stock for each place —
    // Phase 1 does NOT wire these into any consumption, forage or fish
    // path, so the sim's food/water economy is untouched. Seeded per
    // place in seedPlaceResources(); persisted under "placeResources"
    // with tolerant defaults (absent key -> the seeded table).
    public final double[][] placeResources = new double[Types.Place.values().length][Types.Resource.values().length];
    // --- wildlife populations (individuals)
    public final double[] wildlife = new double[Types.Wildlife.values().length];

    // --- weather (current)
    public double tempC = 28;
    public double humidity = 75;
    public double windKmh = 12;
    public double rainMmPerHour = 0;
    public boolean storm = false;
    /** 0..23 hour of day is derived from elapsed minutes; kept here for convenience. */
    public double seasonDay = 0; // day of the year, 0..364 (mild tropical seasons)

    // --- fire
    public boolean fireLit = false;
    /** v2.0: minute the fire last burned down on its own (-1 = never). Embers last hours. */
    public long fireBurnedOutMinute = -1;
    /** Fuel in the fire, 0..100. Burns down while lit. */
    public double fireFuel = 0;
    /** Intensity 0..100. */
    public double fireIntensity = 0;
    // v1.5 H20: sim minute the fire last "burned strong" in the log —
    // the roaring-fire line is on a 5-day cooldown so tending the fire
    // back over the threshold does not spam the log every day.
    public long lastFireRoarMinute = -100000;
    // v1.7 fire-picture match: sim minute the island's FIRST fire was
    // ever lit (-1 = never). Only the first fire gets the "First fire"
    // picture (a group around the first campfire); every later lighting
    // is a relight, and gets no picture — no image beats a wrong image.
    public long firstFireMinute = -1;

    public final List<Structure> structures = new ArrayList<>();
    public final List<Tool> tools = new ArrayList<>();
    public final List<FoodItem> foodStores = new ArrayList<>();

    /** Salvaged wreck supplies still unclaimed on the beach. */
    public int salvageMealsLeft = 0;
    public double salvageWaterLitresLeft = 0;

    public Island() {
        discovered[Types.Place.BEACH.ordinal()] = true;
        discovered[Types.Place.JUNGLE.ordinal()] = true;
        discovered[Types.Place.STREAM.ordinal()] = true;
        // Starting resources (generous but finite; regrow over time)
        resources[Types.Resource.FRESH_WATER.ordinal()] = 1000; // stream flow, litres available
        resources[Types.Resource.FISH.ordinal()] = 400;
        resources[Types.Resource.FRUIT.ordinal()] = 120;
        resources[Types.Resource.FIREWOOD.ordinal()] = 60;
        resources[Types.Resource.STONE.ordinal()] = 80;
        resources[Types.Resource.CLAY.ordinal()] = 40;
        resources[Types.Resource.HERBS.ordinal()] = 50;
        resources[Types.Resource.FIBRE.ordinal()] = 70;
        resources[Types.Resource.SHELLFISH.ordinal()] = 90;
        seedPlaceResources();
        // Wildlife
        wildlife[Types.Wildlife.BIRDS.ordinal()] = 120;
        wildlife[Types.Wildlife.CRABS.ordinal()] = 80;
        wildlife[Types.Wildlife.FISH.ordinal()] = 600;
        wildlife[Types.Wildlife.PIGS.ordinal()] = 12;
        wildlife[Types.Wildlife.SNAKES.ordinal()] = 25;
        wildlife[Types.Wildlife.INSECTS.ordinal()] = 10000;
        // v2.0 Phase 2a new stocks (mirrored from the structured totals
        // by WildlifePopulations.mirror on the first daily tick).
        wildlife[Types.Wildlife.REEF_FISH.ordinal()] = 400;
        wildlife[Types.Wildlife.MUDFISH.ordinal()] = 200;
        wildlife[Types.Wildlife.MANGROVE_CRAB.ordinal()] = 80;
        wildlife[Types.Wildlife.FRUIT_BAT.ordinal()] = 100;
    }

    /** Seed the per-place resource table (v2.0 Phase 1). Quantities are
     *  modest display stocks in the same units as the global resources
     *  (FRESH_WATER in litres; everything else in plain counts). Only
     *  EXISTING Resource values are used — no new Resource entries. */
    private void seedPlaceResources() {
        setPlaceResources(Types.Place.BEACH, Types.Resource.SHELLFISH, 60);
        setPlaceResources(Types.Place.BEACH, Types.Resource.FISH, 80);
        setPlaceResources(Types.Place.BEACH, Types.Resource.FIREWOOD, 40);
        setPlaceResources(Types.Place.JUNGLE, Types.Resource.FRUIT, 120);
        setPlaceResources(Types.Place.JUNGLE, Types.Resource.FIBRE, 70);
        setPlaceResources(Types.Place.JUNGLE, Types.Resource.HERBS, 50);
        setPlaceResources(Types.Place.STREAM, Types.Resource.FRESH_WATER, 1000);
        setPlaceResources(Types.Place.STREAM, Types.Resource.FISH, 60);
        setPlaceResources(Types.Place.SPRING, Types.Resource.FRESH_WATER, 600);
        setPlaceResources(Types.Place.CAVE, Types.Resource.STONE, 80);
        // HILLTOP: none — its value is the view, not a stock.
        setPlaceResources(Types.Place.CLIFFS, Types.Resource.STONE, 90);
        setPlaceResources(Types.Place.COVE, Types.Resource.FISH, 70);
        setPlaceResources(Types.Place.COVE, Types.Resource.SHELLFISH, 50);
        setPlaceResources(Types.Place.CRATER, Types.Resource.STONE, 120);
        setPlaceResources(Types.Place.FAR_BEACH, Types.Resource.FISH, 90);
        setPlaceResources(Types.Place.FAR_BEACH, Types.Resource.SHELLFISH, 60);
        setPlaceResources(Types.Place.MANGROVE, Types.Resource.FIBRE, 80);
        setPlaceResources(Types.Place.MANGROVE, Types.Resource.FISH, 50);
        setPlaceResources(Types.Place.VALLEY, Types.Resource.CLAY, 70);
        setPlaceResources(Types.Place.VALLEY, Types.Resource.HERBS, 40);
        setPlaceResources(Types.Place.OLD_SETTLEMENT, Types.Resource.STONE, 60);
        setPlaceResources(Types.Place.OLD_SETTLEMENT, Types.Resource.CLAY, 50);
        setPlaceResources(Types.Place.FALLS, Types.Resource.FRESH_WATER, 900);
        setPlaceResources(Types.Place.FALLS, Types.Resource.HERBS, 35);
        // SIGNAL_POINT: none — its value is the viewpoint / signal
        // station, and an empty list is allowed.
        setPlaceResources(Types.Place.DEEP_JUNGLE, Types.Resource.FRUIT, 90);
        setPlaceResources(Types.Place.DEEP_JUNGLE, Types.Resource.HERBS, 45);
        setPlaceResources(Types.Place.DEEP_JUNGLE, Types.Resource.FIREWOOD, 70);
        setPlaceResources(Types.Place.LAGOON, Types.Resource.FISH, 80);
        setPlaceResources(Types.Place.LAGOON, Types.Resource.SHELLFISH, 90);
        setPlaceResources(Types.Place.BAMBOO_GROVE, Types.Resource.FIREWOOD, 90);
        setPlaceResources(Types.Place.BAMBOO_GROVE, Types.Resource.FIBRE, 60);
        setPlaceResources(Types.Place.IRONWOOD_STAND, Types.Resource.FIREWOOD, 80);
        setPlaceResources(Types.Place.SWAMP, Types.Resource.FIBRE, 90);
        setPlaceResources(Types.Place.SWAMP, Types.Resource.FISH, 40);
        setPlaceResources(Types.Place.LAKE, Types.Resource.FRESH_WATER, 2000);
        setPlaceResources(Types.Place.LAKE, Types.Resource.FISH, 70);
        // HIGH_PEAK: none -- the highest ground on the island.
        setPlaceResources(Types.Place.NORTH_REEF, Types.Resource.FISH, 110);
        setPlaceResources(Types.Place.NORTH_REEF, Types.Resource.SHELLFISH, 100);
        setPlaceResources(Types.Place.SEA_CAVES, Types.Resource.STONE, 70);
        setPlaceResources(Types.Place.SEA_CAVES, Types.Resource.SHELLFISH, 60);
        setPlaceResources(Types.Place.ISLET, Types.Resource.SHELLFISH, 120);
        setPlaceResources(Types.Place.ISLET, Types.Resource.FISH, 90);
    }

    private void setPlaceResources(Types.Place place, Types.Resource resource, double qty) {
        placeResources[place.ordinal()][resource.ordinal()] = qty;
    }

    /** Per-place stock of one resource (v2.0 Phase 1, display only). */
    public double placeResource(Types.Place place, Types.Resource resource) {
        return placeResources[place.ordinal()][resource.ordinal()];
    }

    /** Resources present at a place, in Resource-ordinal order. */
    public Types.Resource[] placeResourcesAt(Types.Place place) {
        java.util.List<Types.Resource> out = new java.util.ArrayList<>();
        for (Types.Resource r : Types.Resource.values()) {
            if (placeResources[place.ordinal()][r.ordinal()] > 0) out.add(r);
        }
        return out.toArray(new Types.Resource[0]);
    }

    /** Signature wildlife of a place, where the design names one
     *  (v2.0 Phase 1). Derived, not persisted: MANGROVE crabs,
     *  DEEP_JUNGLE snakes. This is data about the place only — it does
     *  NOT change WildlifePopulations totals. Null when a place has no
     *  named signature wildlife. */
    public static Types.Wildlife signatureWildlife(Types.Place place) {
        switch (place) {
            case MANGROVE: return Types.Wildlife.CRABS;
            case DEEP_JUNGLE: return Types.Wildlife.SNAKES;
            // v2.0 Phase 2a: the Far Beach's own fish. MANGROVE stays
            // CRABS and DEEP_JUNGLE stays SNAKES (Phase 1 probe pins
            // both); the new mangrove crab and fruit bat are listed on
            // the Ecology page instead.
            case FAR_BEACH: return Types.Wildlife.REEF_FISH;
            default: return null;
        }
    }

    /**
     * Place danger, 0..100 (v2.0 Phase 1, DISPLAY ONLY — no behaviour
     * hook, no activity change). Deterministic: no RNG, no per-place
     * constant table — every term is read from live engine state:
     * <ul>
     *   <li>base 5 everywhere: no place on a wild island is perfectly safe;</li>
     *   <li>volcano unrest ({@code Sim.macro.volcanoUnrest}, 0..100):
     *       CRATER += unrest * 0.55 (unrest is readable at the Crater first);</li>
     *   <li>snake density ({@code WildlifePopulations.total(SNAKES)},
     *       capacity 30): JUNGLE += total * 1.0 (cap 35), DEEP_JUNGLE +=
     *       total * 1.4 (cap 45) — denser cover, more snakes;</li>
     *   <li>insect density ({@code Insects.density}, 0..~1.5): MANGROVE +=
     *       density * 30, JUNGLE += density * 15, DEEP_JUNGLE += density * 15,
     *       VALLEY / OLD_SETTLEMENT / FALLS += density * 10;</li>
     *   <li>cliff fall risk ({@code Erosion.cliffStability}, 0..100):
     *       CLIFFS += (100 - stability) * 0.4, FALLS += (100 - stability) * 0.25;</li>
     *   <li>water / swim risk ({@code Ocean.swimRisk}, 0..0.6):
     *       BEACH / COVE / FAR_BEACH += swimRisk * 50, STREAM += swimRisk * 15;</li>
     *   <li>wind / exposure (live {@code Island.windKmh}): SIGNAL_POINT and
     *       HILLTOP += min(25, windKmh * 0.5); a storm adds 10 there;</li>
     *   <li>CRATER heat adds a flat +5 on top of the unrest term (the
     *       ground itself is hot); CAVE and SPRING carry base only.</li>
     * </ul>
     * Result is clamped to 0..100. Because every term reads live state,
     * danger moves as the island moves: unrest up raises the Crater,
     * snakes down lowers the Deep Jungle.
     */
    public static int placeDanger(Sim sim, Types.Place place) {
        double d = 5; // base: nowhere is perfectly safe
        double snakes = sim.wildlifePopulations.total(Types.Wildlife.SNAKES);
        double insectDensity = sim.insects.density(sim, place);
        double swim = Ocean.swimRisk(sim);
        switch (place) {
            case CRATER:
                d += sim.macro.volcanoUnrest * 0.55 + 5; // unrest + hot ground
                break;
            case JUNGLE:
                d += Math.min(35, snakes * 1.0) + insectDensity * 15;
                break;
            case DEEP_JUNGLE:
                d += Math.min(45, snakes * 1.4) + insectDensity * 15;
                break;
            case MANGROVE:
                d += insectDensity * 30;
                break;
            case CLIFFS:
                d += (100 - sim.erosion.cliffStability) * 0.4;
                break;
            case FALLS:
                d += (100 - sim.erosion.cliffStability) * 0.25 + insectDensity * 10;
                break;
            case BEACH: case COVE: case FAR_BEACH:
                d += swim * 50;
                break;
            case STREAM:
                d += swim * 15;
                break;
            case VALLEY: case OLD_SETTLEMENT:
                d += insectDensity * 10;
                break;
            case SIGNAL_POINT: case HILLTOP:
                d += Math.min(25, sim.island.windKmh * 0.5);
                if (sim.island.storm) d += 10;
                break;
            default: // SPRING, CAVE: base only
                break;
        }
        return (int) Math.round(Body.clamp(d, 0, 100));
    }

    public boolean isDiscovered(Types.Place p) { return discovered[p.ordinal()]; }

    public double resource(Types.Resource r) { return resources[r.ordinal()]; }

    public void addResource(Types.Resource r, double delta) {
        resources[r.ordinal()] = Math.max(0, resources[r.ordinal()] + delta);
    }

    public double wildlife(Types.Wildlife w) { return wildlife[w.ordinal()]; }

    public boolean hasShelter() {
        for (Structure s : structures) {
            if ((s.type == Types.StructureType.SHELTER || s.type == Types.StructureType.LEAN_TO)
                    && s.condition > 20) return true;
        }
        return false;
    }

    public boolean hasFirePit() {
        for (Structure s : structures) {
            if (s.type == Types.StructureType.FIRE_PIT && s.condition > 20) return true;
        }
        return false;
    }

    /** Total unspoiled meals in the stores right now. */
    public double totalMeals(long nowMinute) {
        double total = 0;
        for (FoodItem f : foodStores) {
            if (!f.isSpoiled(nowMinute) && f.kind != Types.FoodKind.SALVAGE_WATER) total += f.meals;
        }
        return total;
    }

    /** Litres of stored drinking water (rain collectors + salvage). */
    public double storedWaterLitres(long nowMinute) {
        double total = 0;
        for (FoodItem f : foodStores) {
            if (!f.isSpoiled(nowMinute) && f.kind == Types.FoodKind.SALVAGE_WATER) total += f.litres;
        }
        return total;
    }

    // ------------------------------------------------------------- persistence

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        List<Object> disc = new ArrayList<>();
        for (boolean b : discovered) disc.add(b);
        m.put("discovered", disc);
        List<Object> dm = new ArrayList<>();
        for (long v : discoveredMinute) dm.add(v);
        m.put("discoveredMinute", dm);
        List<Object> res = new ArrayList<>();
        for (double v : resources) res.add(v);
        m.put("resources", res);
        List<Object> pr = new ArrayList<>(); // v2.0 Phase 1: per-place resources
        for (double[] row : placeResources) {
            List<Object> r = new ArrayList<>();
            for (double v : row) r.add(v);
            pr.add(r);
        }
        m.put("placeResources", pr);
        List<Object> wild = new ArrayList<>();
        for (double v : wildlife) wild.add(v);
        m.put("wildlife", wild);
        m.put("tempC", tempC);
        m.put("humidity", humidity);
        m.put("windKmh", windKmh);
        m.put("rainMmPerHour", rainMmPerHour);
        m.put("storm", storm);
        m.put("seasonDay", seasonDay);
        m.put("fireLit", fireLit);
        m.put("fireBurnedOutMinute", fireBurnedOutMinute);
        m.put("fireFuel", fireFuel);
        m.put("fireIntensity", fireIntensity);
        m.put("lastFireRoarMinute", lastFireRoarMinute); // v1.5 H20
        m.put("firstFireMinute", firstFireMinute); // v1.7 fire-picture match
        List<Object> st = new ArrayList<>();
        for (Structure s : structures) st.add(s.toJson());
        m.put("structures", st);
        List<Object> tl = new ArrayList<>();
        for (Tool t : tools) tl.add(t.toJson());
        m.put("tools", tl);
        List<Object> fd = new ArrayList<>();
        for (FoodItem f : foodStores) fd.add(f.toJson());
        m.put("foodStores", fd);
        m.put("salvageMealsLeft", salvageMealsLeft);
        m.put("salvageWaterLitresLeft", salvageWaterLitresLeft);
        return m;
    }

    public static Island fromJson(Map<String, Object> m) {
        Island isl = new Island();
        List<Object> disc = Json.list(m, "discovered");
        for (int i = 0; i < isl.discovered.length && i < disc.size(); i++) {
            if (disc.get(i) instanceof Boolean) isl.discovered[i] = (Boolean) disc.get(i);
        }
        List<Object> dm = Json.list(m, "discoveredMinute");
        for (int i = 0; i < isl.discoveredMinute.length && i < dm.size(); i++) {
            if (dm.get(i) instanceof Number) isl.discoveredMinute[i] = ((Number) dm.get(i)).longValue();
        }
        List<Object> res = Json.list(m, "resources");
        for (int i = 0; i < isl.resources.length && i < res.size(); i++) {
            if (res.get(i) instanceof Number) isl.resources[i] = ((Number) res.get(i)).doubleValue();
        }
        List<Object> wild = Json.list(m, "wildlife");
        for (int i = 0; i < isl.wildlife.length && i < wild.size(); i++) {
            if (wild.get(i) instanceof Number) isl.wildlife[i] = ((Number) wild.get(i)).doubleValue();
        }
        // v2.0 Phase 1: absent key -> the seeded table stands (a v1.9.1
        // save has no such key; the seeded values are the right defaults).
        List<Object> pr = Json.list(m, "placeResources");
        for (int i = 0; i < isl.placeResources.length && i < pr.size(); i++) {
            if (!(pr.get(i) instanceof List)) continue;
            List<Object> row = (List<Object>) pr.get(i);
            for (int j = 0; j < isl.placeResources[i].length && j < row.size(); j++) {
                if (row.get(j) instanceof Number) isl.placeResources[i][j] = ((Number) row.get(j)).doubleValue();
            }
        }
        isl.tempC = Json.num(m, "tempC", 28);
        isl.humidity = Json.num(m, "humidity", 75);
        isl.windKmh = Json.num(m, "windKmh", 12);
        isl.rainMmPerHour = Json.num(m, "rainMmPerHour", 0);
        isl.storm = Json.bool(m, "storm", false);
        isl.seasonDay = Json.num(m, "seasonDay", 0);
        isl.fireLit = Json.bool(m, "fireLit", false);
        isl.fireBurnedOutMinute = Json.lng(m, "fireBurnedOutMinute", -1);
        isl.fireFuel = Json.num(m, "fireFuel", 0);
        isl.fireIntensity = Json.num(m, "fireIntensity", 0);
        isl.lastFireRoarMinute = Json.lng(m, "lastFireRoarMinute", -100000); // v1.5 H20
        isl.firstFireMinute = Json.lng(m, "firstFireMinute", -1); // v1.7 fire-picture match
        isl.structures.clear();
        for (Object o : Json.list(m, "structures")) {
            if (o instanceof Map) isl.structures.add(Structure.fromJson((Map<String, Object>) o));
        }
        isl.tools.clear();
        for (Object o : Json.list(m, "tools")) {
            if (o instanceof Map) isl.tools.add(Tool.fromJson((Map<String, Object>) o));
        }
        isl.foodStores.clear();
        for (Object o : Json.list(m, "foodStores")) {
            if (o instanceof Map) isl.foodStores.add(FoodItem.fromJson((Map<String, Object>) o));
        }
        isl.salvageMealsLeft = Json.integer(m, "salvageMealsLeft", 0);
        isl.salvageWaterLitresLeft = Json.num(m, "salvageWaterLitresLeft", 0);
        return isl;
    }
}
