package com.castaway.sim.engine;

import java.util.Map;

/**
 * v2.0 Phase 1 gate probe: the eight new places.
 *
 * <p>Staged: compile once against the NEW tree, then run against the OLD
 * tree classes (must FAIL) and the NEW tree classes (must PASS). Each
 * section is wrapped so a missing enum constant / method on the old tree
 * is recorded as a FAIL, not a crash that hides the other sections.
 *
 * <p>Run: {@code java -cp <classes> com.castaway.sim.engine.ProbeV20Phase1}
 */
public final class ProbeV20Phase1 {

    private static final long START_EPOCH = 1795737600000L; // 2026-11-27 00:00 UTC
    private static int failures = 0;

    private static void check(boolean ok, String msg) {
        if (!ok) {
            failures++;
            System.out.println("FAIL: " + msg);
        } else {
            System.out.println("ok: " + msg);
        }
    }

    public static void main(String[] args) throws Exception {
        Sim fresh = Sim.create(20261127L, START_EPOCH);

        // --- 1. Enum shape -------------------------------------------------
        try {
            check(Types.Place.values().length == 16,
                    "Place.values().length == 16 (got " + Types.Place.values().length + ")");
            check(Types.Place.BEACH.ordinal() == 0 && Types.Place.JUNGLE.ordinal() == 1
                            && Types.Place.STREAM.ordinal() == 2 && Types.Place.SPRING.ordinal() == 3
                            && Types.Place.CAVE.ordinal() == 4 && Types.Place.HILLTOP.ordinal() == 5
                            && Types.Place.CLIFFS.ordinal() == 6 && Types.Place.COVE.ordinal() == 7,
                    "original 8 ordinals unchanged");
            check(Types.Place.CRATER.ordinal() == 8 && Types.Place.FAR_BEACH.ordinal() == 9
                            && Types.Place.MANGROVE.ordinal() == 10 && Types.Place.VALLEY.ordinal() == 11
                            && Types.Place.OLD_SETTLEMENT.ordinal() == 12 && Types.Place.FALLS.ordinal() == 13
                            && Types.Place.SIGNAL_POINT.ordinal() == 14 && Types.Place.DEEP_JUNGLE.ordinal() == 15,
                    "new 8 appended in order CRATER..DEEP_JUNGLE");
            check(Sim.VERSION == 3, "Sim.VERSION stays 3 (got " + Sim.VERSION + ")");
        } catch (Throwable t) {
            failures++;
            System.out.println("FAIL: enum shape threw " + t);
        }

        // --- 2. Descriptions, resources, danger, wildlife ------------------
        try {
            for (Types.Place place : Types.Place.values()) {
                String desc = Agent.describePlace(place);
                // BEACH/JUNGLE/STREAM are known from day 1 and never
                // "found", so the original code leaves them on the
                // default line — that is pre-existing, not a Phase 1 gap.
                // Every place that CAN be found must have its own line.
                boolean mustBeSpecific = place != Types.Place.BEACH
                        && place != Types.Place.JUNGLE && place != Types.Place.STREAM;
                check(desc != null && !desc.isEmpty()
                                && (!mustBeSpecific || !desc.equals("a new part of the island")),
                        "describePlace(" + place + ") non-empty"
                                + (mustBeSpecific ? " and specific" : " (day-1 place, default line allowed)")
                                + ": \"" + desc + "\"");
                Types.Resource[] row = fresh.island.placeResourcesAt(place);
                check(row != null, "resource row exists for " + place);
                int d = Island.placeDanger(fresh, place);
                check(d >= 0 && d <= 100, "danger(" + place + ") in 0..100 (got " + d + ")");
                String atmo = NightSenses.atmosphere(fresh, place);
                check(atmo != null && !atmo.isEmpty(), "atmosphere(" + place + ") non-empty");
            }
            // Spot-check the specified mapping.
            check(fresh.island.placeResource(Types.Place.CRATER, Types.Resource.STONE) > 0,
                    "CRATER has STONE");
            check(fresh.island.placeResource(Types.Place.FAR_BEACH, Types.Resource.FISH) > 0
                            && fresh.island.placeResource(Types.Place.FAR_BEACH, Types.Resource.SHELLFISH) > 0,
                    "FAR_BEACH has FISH + SHELLFISH");
            check(fresh.island.placeResource(Types.Place.MANGROVE, Types.Resource.FIBRE) > 0
                            && fresh.island.placeResource(Types.Place.MANGROVE, Types.Resource.FISH) > 0,
                    "MANGROVE has FIBRE + FISH");
            check(fresh.island.placeResource(Types.Place.VALLEY, Types.Resource.CLAY) > 0
                            && fresh.island.placeResource(Types.Place.VALLEY, Types.Resource.HERBS) > 0,
                    "VALLEY has CLAY + HERBS");
            check(fresh.island.placeResource(Types.Place.OLD_SETTLEMENT, Types.Resource.STONE) > 0
                            && fresh.island.placeResource(Types.Place.OLD_SETTLEMENT, Types.Resource.CLAY) > 0,
                    "OLD_SETTLEMENT has STONE + CLAY");
            check(fresh.island.placeResource(Types.Place.FALLS, Types.Resource.FRESH_WATER) > 0
                            && fresh.island.placeResource(Types.Place.FALLS, Types.Resource.HERBS) > 0,
                    "FALLS has FRESH_WATER + HERBS");
            check(fresh.island.placeResourcesAt(Types.Place.SIGNAL_POINT).length == 0,
                    "SIGNAL_POINT has no resources (empty list allowed)");
            check(fresh.island.placeResource(Types.Place.DEEP_JUNGLE, Types.Resource.FRUIT) > 0
                            && fresh.island.placeResource(Types.Place.DEEP_JUNGLE, Types.Resource.HERBS) > 0
                            && fresh.island.placeResource(Types.Place.DEEP_JUNGLE, Types.Resource.FIREWOOD) > 0,
                    "DEEP_JUNGLE has FRUIT + HERBS + FIREWOOD");
            check(Island.signatureWildlife(Types.Place.MANGROVE) == Types.Wildlife.CRABS,
                    "MANGROVE signature wildlife is CRABS");
            check(Island.signatureWildlife(Types.Place.DEEP_JUNGLE) == Types.Wildlife.SNAKES,
                    "DEEP_JUNGLE signature wildlife is SNAKES");
            check(Island.signatureWildlife(Types.Place.BEACH) == null,
                    "BEACH has no signature wildlife");
        } catch (Throwable t) {
            failures++;
            System.out.println("FAIL: descriptions/resources/danger threw " + t);
        }

        // --- 3. Danger responds to live state ------------------------------
        try {
            int craterBase = Island.placeDanger(fresh, Types.Place.CRATER);
            fresh.macro.volcanoUnrest = 90;
            int craterHigh = Island.placeDanger(fresh, Types.Place.CRATER);
            check(craterHigh > craterBase,
                    "unrest up raises Crater danger (" + craterBase + " -> " + craterHigh + ")");
            fresh.macro.volcanoUnrest = 15;
            int djBase = Island.placeDanger(fresh, Types.Place.DEEP_JUNGLE);
            // Lower snakes to zero through the populations structure.
            double[] snakes = fresh.wildlifePopulations.structure[Types.Wildlife.SNAKES.ordinal()];
            double saved0 = snakes[0], saved1 = snakes[1], saved2 = snakes[2];
            snakes[0] = 0; snakes[1] = 0; snakes[2] = 0;
            int djLow = Island.placeDanger(fresh, Types.Place.DEEP_JUNGLE);
            check(djLow < djBase,
                    "snakes down lowers Deep Jungle danger (" + djBase + " -> " + djLow + ")");
            snakes[0] = saved0; snakes[1] = saved1; snakes[2] = saved2;
        } catch (Throwable t) {
            failures++;
            System.out.println("FAIL: danger-response threw " + t);
        }

        // --- 4. Discovery shape + old-save shape ---------------------------
        try {
            check(fresh.island.discovered.length == 16, "discovered[] length 16");
            check(fresh.island.discoveredMinute.length == 16, "discoveredMinute[] length 16");
            int discoveredCount = 0;
            for (Types.Place p : Types.Place.values()) if (fresh.island.isDiscovered(p)) discoveredCount++;
            check(discoveredCount == 3, "fresh world starts with 3 discovered (got " + discoveredCount + ")");
            check(fresh.island.isDiscovered(Types.Place.BEACH)
                            && fresh.island.isDiscovered(Types.Place.JUNGLE)
                            && fresh.island.isDiscovered(Types.Place.STREAM),
                    "fresh world starts with BEACH/JUNGLE/STREAM discovered");
            check(!fresh.island.isDiscovered(Types.Place.CRATER)
                            && !fresh.island.isDiscovered(Types.Place.DEEP_JUNGLE),
                    "new places start undiscovered");

            // An 8-element discovered array (old-save shape) loads with the
            // 8 new places undiscovered.
            String json = fresh.toJson();
            Map<String, Object> m = Json.parseObject(json);
            Map<String, Object> isl = Json.obj(m, "island");
            java.util.List<Object> disc = Json.list(isl, "discovered");
            java.util.List<Object> dm = Json.list(isl, "discoveredMinute");
            java.util.List<Object> shortDisc = new java.util.ArrayList<>(disc.subList(0, 8));
            java.util.List<Object> shortDm = new java.util.ArrayList<>(dm.subList(0, 8));
            isl.put("discovered", shortDisc);
            isl.put("discoveredMinute", shortDm);
            isl.remove("placeResources"); // a v1.9.1 save has no such key
            Sim loaded = Sim.fromJsonMap(m);
            check(loaded.island.discovered.length == 16, "old-shape save loads to discovered[] length 16");
            boolean newUndiscovered = true;
            for (Types.Place p : new Types.Place[]{Types.Place.CRATER, Types.Place.FAR_BEACH,
                    Types.Place.MANGROVE, Types.Place.VALLEY, Types.Place.OLD_SETTLEMENT,
                    Types.Place.FALLS, Types.Place.SIGNAL_POINT, Types.Place.DEEP_JUNGLE}) {
                if (loaded.island.isDiscovered(p)) newUndiscovered = false;
            }
            check(newUndiscovered, "old-shape save: all 8 new places undiscovered after load");
            check(loaded.island.isDiscovered(Types.Place.BEACH)
                            && loaded.island.isDiscovered(Types.Place.JUNGLE),
                    "old-shape save: old discoveries survive");
            check(loaded.island.placeResource(Types.Place.CRATER, Types.Resource.STONE) > 0,
                    "old-shape save: seeded resource table present after load");
            check(loaded.loadedVersion == 3, "old-shape save loads as version 3");
        } catch (Throwable t) {
            failures++;
            System.out.println("FAIL: discovery/migration-shape threw " + t);
            t.printStackTrace(System.out);
        }

        // --- 5. Resource table persists across save/load --------------------
        try {
            Sim s = Sim.create(42L, START_EPOCH);
            double before = s.island.placeResource(Types.Place.VALLEY, Types.Resource.CLAY);
            String json = s.toJson();
            Sim reloaded = Sim.fromJson(json);
            double after = reloaded.island.placeResource(Types.Place.VALLEY, Types.Resource.CLAY);
            check(before == after && before > 0,
                    "placeResources round-trip stable (VALLEY CLAY " + before + " -> " + after + ")");
            // Save/load round-trip stability (v1.5 migration pattern).
            String json2 = reloaded.toJson();
            check(json.equals(json2), "save->load->save JSON identical");
        } catch (Throwable t) {
            failures++;
            System.out.println("FAIL: persistence threw " + t);
        }

        System.out.println("\nPROBE DONE — " + (failures == 0 ? "ALL CHECKS PASSED"
                : failures + " CHECK(S) FAILED"));
        if (failures > 0) throw new AssertionError(failures + " probe check(s) failed");
    }
}
