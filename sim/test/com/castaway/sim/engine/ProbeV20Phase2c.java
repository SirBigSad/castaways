package com.castaway.sim.engine;

import java.util.Map;

/**
 * v2.0 Phase 2c gate probe: obsidian (a tier above metal, knapped at
 * the Crater) + pottery/weaving at scale (storage pots that keep food
 * longer, thatch that keeps a shelter dry).
 *
 * <p>Staged: compile once against the NEW tree, then run against the OLD
 * tree classes (must FAIL) and the NEW tree classes (must PASS). Each
 * section is wrapped so a missing method on the old tree is recorded as
 * a FAIL, not a crash that hides the other sections.
 *
 * <p>Rebuild (Dec 8, 2026, Pedro-approved): dressing charged once (D1),
 * thatch on reeds, storagePotsFired as its own counter, and the
 * household-end sleep guard — sections 9–12.
 *
 * <p>Run: {@code java -cp <classes> com.castaway.sim.engine.ProbeV20Phase2c}
 */
public final class ProbeV20Phase2c {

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

    /** A staged island-born person (fresh Mind, default body/activity). */
    private static Person staged(Sim sim, int id, String first, int ageYears, boolean female) {
        Person p = new Person(id, first, "Test", ageYears, female, "", "",
                new Mind(0.5, 0.5, 0.5, 0.5, 0.5));
        sim.people.add(p);
        return p;
    }

    private static boolean logMentions(Sim sim, String needle) {
        String n = needle.toLowerCase();
        for (EventLog.Entry e : sim.log.entries()) {
            if (e != null && e.text != null && e.text.toLowerCase().contains(n)) return true;
        }
        return false;
    }

    /** First food item in the stores with the given flag, or null. */
    private static FoodItem findPotted(Sim sim) {
        for (FoodItem f : sim.island.foodStores) {
            if (f.potted) return f;
        }
        return null;
    }

    /** personId of the first household-end log entry, or -2 when none. */
    private static int householdEndPersonId(Sim sim) {
        for (EventLog.Entry e : sim.log.entries()) {
            if (e != null && e.text != null && e.text.contains("household")
                    && (e.text.contains("is ended") || e.text.contains("alone in the household")
                            || e.text.contains("has ended"))) {
                return e.personId;
            }
        }
        return -2;
    }

    public static void main(String[] args) throws Exception {
        // --- 1. Shape: new state starts empty ------------------------------
        try {
            Sim s = Sim.create(20261127L, START_EPOCH);
            check(Livelihood.Tier.values().length == 5,
                    "Tier has 5 values incl. OBSIDIAN (got " + Livelihood.Tier.values().length + ")");
            check(s.livelihood.obsidianStock == 0, "obsidianStock 0 at start");
            check(s.livelihood.obsidianFound == 0, "obsidianFound 0 at start");
            check(s.livelihood.toolsByTierObsidian == 0, "toolsByTierObsidian 0 at start");
            check(s.livelihood.storagePots == 0, "storagePots 0 at start");
            check(s.livelihood.mealsPotted == 0, "mealsPotted 0 at start");
            check(s.livelihood.thatchProgress == 0, "thatchProgress 0 at start");
            check(s.livelihood.thatchMade == 0, "thatchMade 0 at start");
            check(s.livelihood.reedsStock == 0, "reedsStock 0 at start");
            check(s.livelihood.reedsGathered == 0, "reedsGathered 0 at start");
            check(s.livelihood.storagePotsFired == 0, "storagePotsFired 0 at start");
            check(s.livelihood.bestTier(s) == Livelihood.Tier.STONE, "best tier is STONE at start");
            check(Sim.VERSION == 3, "Sim.VERSION stays 3 (got " + Sim.VERSION + ")");
        } catch (Throwable t) {
            failures++;
            System.out.println("FAIL: shape threw " + t);
        }

        // --- 2. Obsidian gate: day, discovery, unrest, cap ------------------
        try {
            Sim s = Sim.create(20261127L, START_EPOCH);
            check(!Livelihood.canFindObsidian(s), "no obsidian on day 0");
            s.island.discovered[Types.Place.CRATER.ordinal()] = true;
            s.macro.volcanoUnrest = 10;
            check(!Livelihood.canFindObsidian(s), "no obsidian before day 20 even found and quiet");
            s.advance(25 * Sim.DAY_MINUTES);
            check(s.dayNumber() >= 20, "advanced past day 20 (day " + s.dayNumber() + ")");
            s.island.discovered[Types.Place.CRATER.ordinal()] = true;
            s.macro.volcanoUnrest = 10;
            check(Livelihood.canFindObsidian(s), "obsidian fetchable once the Crater is found and quiet");
            s.macro.volcanoUnrest = 70;
            check(!Livelihood.canFindObsidian(s), "no obsidian while the volcano is restless");
            s.macro.volcanoUnrest = 10;
            s.livelihood.obsidianStock = 4;
            check(!Livelihood.canFindObsidian(s), "no obsidian once the camp holds its fill (4 pieces)");
            s.livelihood.obsidianStock = 3;
            s.livelihood.toolsByTierObsidian = 1;
            check(!Livelihood.canFindObsidian(s), "tools in hand count toward the cap (3 + 1)");
            s.livelihood.obsidianStock = 0;
            s.livelihood.toolsByTierObsidian = 0;
            check(Livelihood.canFindObsidian(s), "fetchable again below the cap");
            // The driver respects the gate too (day 0 sim, gate closed).
            Sim young = Sim.create(20261127L, START_EPOCH);
            young.island.discovered[Types.Place.CRATER.ordinal()] = true;
            young.livelihood.maybeFindObsidian(young);
            check(young.livelihood.obsidianStock == 0, "driver finds nothing before day 20");
        } catch (Throwable t) {
            failures++;
            System.out.println("FAIL: obsidian gate threw " + t);
        }

        // --- 3. Obsidian find + tier: stock, factor, tool spend --------------
        try {
            Sim s = Sim.create(20261127L, START_EPOCH);
            s.advance(25 * Sim.DAY_MINUTES);
            s.island.discovered[Types.Place.CRATER.ordinal()] = true;
            s.macro.volcanoUnrest = 10;
            // The 25-day advance may already have found a piece live
            // (the Crater can be discovered by exploring, and the daily
            // driver fires from day 20) — reset to a clean staged base.
            s.livelihood.obsidianStock = 0;
            s.livelihood.obsidianFound = 0;
            s.livelihood.toolsByTierObsidian = 0;
            s.livelihood.findObsidianPiece(s);
            check(s.livelihood.obsidianStock == 1, "one piece found (got " + s.livelihood.obsidianStock + ")");
            check(s.livelihood.obsidianFound == 1, "obsidianFound == 1");
            check(logMentions(s, "obsidian"), "find logged");
            check(s.livelihood.bestTier(s) == Livelihood.Tier.OBSIDIAN, "best tier is OBSIDIAN with stock");
            check(Math.abs(s.livelihood.toolTierFactor(s) - 1.50) < 1e-9,
                    "obsidian factor 1.50 (got " + s.livelihood.toolTierFactor(s) + ")");
            Person maker = s.getPerson(5); // Daniel
            maker.activity = Types.Activity.REST;
            Tool tool = new Tool(Types.ToolType.SHARP_STONE, maker.id, "test tool");
            s.livelihood.noteToolMade(s, maker, tool);
            check(s.livelihood.obsidianStock == 0, "obsidian tool spends the piece");
            check(s.livelihood.toolsByTierObsidian == 1, "toolsByTierObsidian == 1");
            check(tool.description.contains("(obsidian)"), "tool tagged (obsidian) (got '" + tool.description + "')");
            check(logMentions(s, "obsidian tool"), "tier-up milestone logged");
            check(s.livelihood.summary(s, maker).contains("obsidian"),
                    "summary names the obsidian tier");
            // Metal still works when the obsidian is gone.
            s.livelihood.metalScrap = 1;
            check(s.livelihood.bestTier(s) == Livelihood.Tier.METAL, "best tier falls back to METAL");
            check(Math.abs(s.livelihood.toolTierFactor(s) - 1.35) < 1e-9,
                    "metal factor still 1.35 (got " + s.livelihood.toolTierFactor(s) + ")");
            Tool metalTool = new Tool(Types.ToolType.SHARP_STONE, maker.id, "test metal tool");
            s.livelihood.noteToolMade(s, maker, metalTool);
            check(s.livelihood.metalScrap == 0, "metal tool spends the scrap");
            check(s.livelihood.toolsByTierMetal == 1, "toolsByTierMetal == 1");
            check(metalTool.description.contains("(metal)"), "metal tool tagged (metal)");
        } catch (Throwable t) {
            failures++;
            System.out.println("FAIL: obsidian find/tier threw " + t);
        }

        // --- 4. Storage pots: firing gates -----------------------------------
        try {
            Sim s = Sim.create(20261127L, START_EPOCH);
            s.island.discovered[Types.Place.VALLEY.ordinal()] = true;
            double clayNow = s.island.resource(Types.Resource.CLAY);
            s.island.addResource(Types.Resource.CLAY, 40 - clayNow);
            check(s.livelihood.fireStoragePot(s) == false, "no storage pot without a kiln");
            s.livelihood.kilnsBuilt = 1;
            check(s.livelihood.fireStoragePot(s) == false, "no storage pot without surplus food");
            s.island.foodStores.add(new FoodItem(Types.FoodKind.FRUIT, 20,
                    s.elapsedMinutes + 10L * Sim.DAY_MINUTES));
            check(s.livelihood.fireStoragePot(s) == true, "storage pot fires with kiln + Valley + clay + surplus");
            check(s.livelihood.storagePots == 1, "one storage pot in store");
            check(Math.abs(s.island.resource(Types.Resource.CLAY) - 35) < 1e-9,
                    "firing spends 5 clay (got " + s.island.resource(Types.Resource.CLAY) + ")");
            check(s.livelihood.storagePotsFired == 1, "storagePotsFired counts the storage pot");
            check(s.livelihood.potsFired == 0, "potsFired does not count the storage pot");
            check(logMentions(s, "storage pot"), "firing logged");
            // Cap: six in store is enough.
            s.livelihood.storagePots = 6;
            check(s.livelihood.fireStoragePot(s) == false, "no firing at the 6-pot cap");
            s.livelihood.storagePots = 1;
            // Clay: 4 is not enough.
            double clay = s.island.resource(Types.Resource.CLAY);
            s.island.addResource(Types.Resource.CLAY, 4 - clay);
            check(s.livelihood.fireStoragePot(s) == false, "no firing with only 4 clay");
            s.island.addResource(Types.Resource.CLAY, 40);
            // Valley: the clay comes from the Valley.
            s.island.discovered[Types.Place.VALLEY.ordinal()] = false;
            check(s.livelihood.fireStoragePot(s) == false, "no firing while the Valley is undiscovered");
            s.island.discovered[Types.Place.VALLEY.ordinal()] = true;
            // The driver respects the gates too.
            Sim bare = Sim.create(20261127L, START_EPOCH);
            bare.livelihood.maybeFireStoragePots(bare);
            check(bare.livelihood.storagePots == 0, "driver fires nothing without a kiln");
        } catch (Throwable t) {
            failures++;
            System.out.println("FAIL: storage pots threw " + t);
        }

        // --- 5. Sealing: split, extend, consume ------------------------------
        try {
            Sim s = Sim.create(20261127L, START_EPOCH);
            s.livelihood.kilnsBuilt = 1;
            s.island.discovered[Types.Place.VALLEY.ordinal()] = true;
            s.island.addResource(Types.Resource.CLAY, 40);
            s.island.foodStores.add(new FoodItem(Types.FoodKind.FRUIT, 20,
                    s.elapsedMinutes + 10L * Sim.DAY_MINUTES));
            check(s.livelihood.fireStoragePot(s), "pot fired for the sealing test");
            Person actor = s.getPerson(0); // Frank
            actor.location = Types.Place.BEACH;
            actor.activity = Types.Activity.REST;
            FoodItem soon = new FoodItem(Types.FoodKind.FRUIT, 5,
                    s.elapsedMinutes + 1L * Sim.DAY_MINUTES);
            s.island.foodStores.add(soon);
            long now = s.elapsedMinutes;
            check(s.livelihood.sealFoodInPots(s, actor), "sealing succeeds");
            check(s.livelihood.storagePots == 0, "sealing consumes the pot");
            check(Math.abs(s.livelihood.mealsPotted - 3) < 1e-9,
                    "3 meals sealed (got " + s.livelihood.mealsPotted + ")");
            FoodItem sealed = findPotted(s);
            check(sealed != null, "a potted item exists");
            check(Math.abs(sealed.meals - 3) < 1e-9, "sealed batch is 3 meals (got " + sealed.meals + ")");
            check(sealed.expiryMinute >= now + 3L * Sim.DAY_MINUTES,
                    "sealed expiry extended to at least 3 days (got day " + (sealed.expiryMinute / Sim.DAY_MINUTES + 1) + ")");
            check(Math.abs(soon.meals - 2) < 1e-9, "the source item keeps its remaining 2 meals (got " + soon.meals + ")");
            check(logMentions(s, "storage pot"), "sealing logged");
            check(!s.livelihood.sealFoodInPots(s, actor), "no sealing without a pot");
            // No expiring food: nothing sealed, pot kept.
            Sim s2 = Sim.create(20261127L, START_EPOCH);
            s2.livelihood.storagePots = 1;
            s2.island.foodStores.add(new FoodItem(Types.FoodKind.FRUIT, 5,
                    s2.elapsedMinutes + 10L * Sim.DAY_MINUTES));
            Person actor2 = s2.getPerson(0);
            actor2.location = Types.Place.BEACH;
            actor2.activity = Types.Activity.REST;
            check(!s2.livelihood.sealFoodInPots(s2, actor2), "no sealing when nothing expires soon");
            check(s2.livelihood.storagePots == 1, "the pot is kept when nothing is sealed");
            // Whole-item seal: 2 meals go in whole.
            Sim s3 = Sim.create(20261127L, START_EPOCH);
            s3.livelihood.storagePots = 1;
            FoodItem small = new FoodItem(Types.FoodKind.FRUIT, 2,
                    s3.elapsedMinutes + 1L * Sim.DAY_MINUTES);
            s3.island.foodStores.add(small);
            Person actor3 = s3.getPerson(0);
            actor3.location = Types.Place.BEACH;
            actor3.activity = Types.Activity.REST;
            check(s3.livelihood.sealFoodInPots(s3, actor3), "whole-item sealing succeeds");
            check(small.potted && Math.abs(small.meals - 2) < 1e-9,
                    "the small item is sealed in place (potted=" + small.potted + ", meals=" + small.meals + ")");
            // The driver respects the gates too.
            Sim bare = Sim.create(20261127L, START_EPOCH);
            bare.livelihood.maybeSealFoodInPots(bare);
            check(bare.livelihood.storagePots == 0, "driver seals nothing without pots");
        } catch (Throwable t) {
            failures++;
            System.out.println("FAIL: sealing threw " + t);
        }

        // --- 6. Thatch: sessions spend reeds, roof, decay --------------------
        try {
            Sim s = Sim.create(20261127L, START_EPOCH);
            double fibre0 = s.island.resource(Types.Resource.FIBRE);
            s.livelihood.reedsStock = 6;
            Person maker = s.getPerson(5); // Daniel
            maker.practice(Types.Skill.KNOT_TYING, 60);
            maker.activity = Types.Activity.REST;
            Structure shelter = new Structure(Types.StructureType.SHELTER, Types.Place.BEACH,
                    0, "test shelter");
            shelter.condition = 50;
            s.island.structures.add(shelter);
            // The driver refuses while the Mangrove is undiscovered.
            s.livelihood.maybeWeaveThatch(s);
            check(s.livelihood.thatchProgress == 0, "no thatch progress before the Mangrove is found");
            check(s.livelihood.reedsStock == 6,
                    "no reeds spent before the Mangrove is found");
            check(Math.abs(s.island.resource(Types.Resource.FIBRE) - fibre0) < 1e-9,
                    "no fibre spent before the Mangrove is found");
            s.island.discovered[Types.Place.MANGROVE.ordinal()] = true;
            s.livelihood.thatchSession(s, maker, shelter);
            check(s.livelihood.thatchProgress == 1, "one session banked");
            check(s.livelihood.thatchMade == 0, "no roof before the third session");
            s.livelihood.thatchSession(s, maker, shelter);
            check(s.livelihood.thatchProgress == 2, "two sessions banked");
            s.livelihood.thatchSession(s, maker, shelter);
            check(s.livelihood.thatchProgress == 0, "progress resets on completion");
            check(s.livelihood.thatchMade == 1, "one thatch roof finished");
            check(Math.abs(shelter.condition - 70) < 1e-9,
                    "worst shelter gains 20 condition (got " + shelter.condition + ")");
            check(shelter.thatched, "the shelter is thatched");
            check(logMentions(s, "thatched the shelter"), "thatching logged");
            check(s.livelihood.reedsStock == 0,
                    "three sessions spend 6 reeds (got " + s.livelihood.reedsStock + ")");
            check(Math.abs(s.island.resource(Types.Resource.FIBRE) - fibre0) < 1e-9,
                    "three sessions spend no fibre (got " + s.island.resource(Types.Resource.FIBRE) + ")");
            // Decay: a thatched roof sheds half the rain damage.
            Structure plain = new Structure(Types.StructureType.SHELTER, Types.Place.BEACH,
                    0, "plain shelter");
            s.island.storm = true;
            s.island.rainMmPerHour = 2.0;
            check(Math.abs(Livelihood.shelterDecay(s, shelter) - 1.0) < 1e-9,
                    "thatched shelter decays 1.0 in a storm (got " + Livelihood.shelterDecay(s, shelter) + ")");
            check(Math.abs(Livelihood.shelterDecay(s, plain) - 2.0) < 1e-9,
                    "plain shelter decays 2.0 in a storm (got " + Livelihood.shelterDecay(s, plain) + ")");
            s.island.storm = false;
            s.island.rainMmPerHour = 1.5;
            check(Math.abs(Livelihood.shelterDecay(s, shelter) - 0.3) < 1e-9,
                    "thatched shelter decays 0.3 in rain (got " + Livelihood.shelterDecay(s, shelter) + ")");
            check(Math.abs(Livelihood.shelterDecay(s, plain) - 0.6) < 1e-9,
                    "plain shelter decays 0.6 in rain");
            s.island.rainMmPerHour = 0;
            check(Math.abs(Livelihood.shelterDecay(s, shelter) - 0.6) < 1e-9,
                    "thatch helps nothing when dry (got " + Livelihood.shelterDecay(s, shelter) + ")");
        } catch (Throwable t) {
            failures++;
            System.out.println("FAIL: thatch threw " + t);
        }

        // --- 7. JSON round-trip: the new state persists -----------------------
        try {
            Sim s = Sim.create(20261127L, START_EPOCH);
            s.island.discovered[Types.Place.CRATER.ordinal()] = true;
            s.island.discovered[Types.Place.VALLEY.ordinal()] = true;
            s.island.discovered[Types.Place.MANGROVE.ordinal()] = true;
            s.macro.volcanoUnrest = 10;
            s.livelihood.kilnsBuilt = 1;
            s.island.addResource(Types.Resource.CLAY, 40);
            s.island.addResource(Types.Resource.FIBRE, 10);
            s.island.foodStores.add(new FoodItem(Types.FoodKind.FRUIT, 20,
                    s.elapsedMinutes + 10L * Sim.DAY_MINUTES));
            s.livelihood.findObsidianPiece(s);
            s.livelihood.findObsidianPiece(s);
            s.livelihood.fireStoragePot(s);
            Person actor = s.getPerson(0);
            actor.location = Types.Place.BEACH;
            actor.activity = Types.Activity.REST;
            s.island.foodStores.add(new FoodItem(Types.FoodKind.FRUIT, 5,
                    s.elapsedMinutes + 1L * Sim.DAY_MINUTES));
            s.livelihood.sealFoodInPots(s, actor);
            Person maker = s.getPerson(5);
            maker.practice(Types.Skill.KNOT_TYING, 60);
            maker.activity = Types.Activity.REST;
            Structure shelter = new Structure(Types.StructureType.SHELTER, Types.Place.BEACH,
                    0, "test shelter");
            shelter.condition = 50;
            s.island.structures.add(shelter);
            s.livelihood.reedsStock = 6;
            s.livelihood.reedsGathered = 6;
            s.livelihood.thatchSession(s, maker, shelter);
            s.livelihood.thatchSession(s, maker, shelter);
            s.livelihood.thatchSession(s, maker, shelter);
            Map<String, Object> json = s.toJsonMap();
            Sim s2 = Sim.fromJsonMap(json);
            check(s2.livelihood.obsidianStock == 2, "obsidian stock survives a round-trip (got " + s2.livelihood.obsidianStock + ")");
            check(s2.livelihood.obsidianFound == 2, "obsidian found survives a round-trip");
            check(Math.abs(s2.livelihood.mealsPotted - 3) < 1e-9, "sealed meals survive a round-trip");
            check(s2.livelihood.storagePots == 0, "consumed storage pot survives as 0");
            check(s2.livelihood.thatchMade == 1, "thatch count survives a round-trip");
            check(s2.livelihood.reedsStock == 0, "spent reeds survive a round-trip (got " + s2.livelihood.reedsStock + ")");
            check(s2.livelihood.reedsGathered == 6, "reeds gathered survive a round-trip");
            check(s2.livelihood.storagePotsFired == 1, "storage pots fired survive a round-trip");
            boolean thatchedSurvives = false;
            for (Structure st : s2.island.structures) {
                if (st.thatched) thatchedSurvives = true;
            }
            check(thatchedSurvives, "thatched flag survives a round-trip");
            check(findPotted(s2) != null, "potted flag survives a round-trip");
            // Old-save tolerance: strip the 2c keys — livelihood state,
            // the thatched flag on structures, the potted flag on food
            // items — and load with defaults.
            Map<String, Object> json3 = s.toJsonMap();
            Map<String, Object> liv = (Map<String, Object>) json3.get("livelihood");
            liv.remove("obsidianStock");
            liv.remove("obsidianFound");
            liv.remove("toolsObsidian");
            liv.remove("storagePots");
            liv.remove("storagePotsFired");
            liv.remove("mealsPotted");
            liv.remove("lastPotLogMinute");
            liv.remove("thatchProgress");
            liv.remove("thatchMade");
            liv.remove("reedsStock");
            liv.remove("reedsGathered");
            Map<String, Object> island3 = (Map<String, Object>) json3.get("island");
            for (Object o : Json.list(island3, "structures")) {
                if (o instanceof Map) ((Map<String, Object>) o).remove("thatched");
            }
            for (Object o : Json.list(island3, "foodStores")) {
                if (o instanceof Map) ((Map<String, Object>) o).remove("potted");
            }
            Sim s3 = Sim.fromJsonMap(json3);
            check(s3.livelihood.obsidianStock == 0 && s3.livelihood.storagePots == 0
                    && s3.livelihood.thatchMade == 0 && s3.livelihood.reedsStock == 0
                    && s3.livelihood.reedsGathered == 0 && s3.livelihood.storagePotsFired == 0,
                    "stripped 2c keys load as 0");
            boolean thatchedStripped = false;
            for (Structure st : s3.island.structures) {
                if (st.thatched) thatchedStripped = true;
            }
            check(!thatchedStripped, "stripped thatched flag loads as false");
            check(findPotted(s3) == null, "stripped potted flag loads as unpotted");
        } catch (Throwable t) {
            failures++;
            System.out.println("FAIL: round-trip threw " + t);
        }

        // --- 8. Potted mould: sealed food turns half as fast -----------------
        try {
            Sim fresh = Sim.create(20261127L, START_EPOCH);
            FoodItem freshItem = new FoodItem(Types.FoodKind.FRUIT, 5,
                    fresh.elapsedMinutes + 10L * Sim.DAY_MINUTES);
            fresh.island.foodStores.add(freshItem);
            Sim pottedSim = Sim.create(20261127L, START_EPOCH);
            FoodItem pottedItem = new FoodItem(Types.FoodKind.FRUIT, 5,
                    pottedSim.elapsedMinutes + 10L * Sim.DAY_MINUTES);
            pottedItem.potted = true;
            pottedSim.island.foodStores.add(pottedItem);
            for (int i = 0; i < 24; i++) {
                fresh.spoilage.tickHourly(fresh);
                pottedSim.spoilage.tickHourly(pottedSim);
            }
            check(pottedItem.mould < freshItem.mould,
                    "potted mould (" + pottedItem.mould + ") < fresh mould (" + freshItem.mould + ") after 24h");
            check(Math.abs(pottedItem.mould - freshItem.mould * 0.5) < 1e-9,
                    "potted mould is exactly half the fresh mould");
        } catch (Throwable t) {
            failures++;
            System.out.println("FAIL: potted mould threw " + t);
        }

        // --- 9. Dressing (D1): a wound is charged once; re-washes are free -
        try {
            Sim s = Sim.create(20261127L, START_EPOCH);
            // No fresh water on hand, so the wash is a seawater rinse:
            // the wound stays uncleaned (and untended) after dressing.
            s.island.salvageWaterLitresLeft = 0;
            s.island.foodStores.removeIf(f -> f.kind == Types.FoodKind.SALVAGE_WATER);
            check(s.island.storedWaterLitres(s.elapsedMinutes) < 0.5,
                    "staged sim has no fresh water to spare");
            Person patient = s.getPerson(1); // Maya
            Person healer = s.getPerson(5); // Daniel
            healer.activityTargetId = patient.id;
            BodyCondition cut = new BodyCondition(Types.ConditionType.CUT, BodyPart.HAND_LEFT,
                    60, 0, "staged deep cut");
            patient.body.addCondition(cut);
            double fibre0 = s.island.resource(Types.Resource.FIBRE);
            WoundCare.resolveTendWound(s, healer);
            check(Math.abs(s.island.resource(Types.Resource.FIBRE) - (fibre0 - 1)) < 1e-9,
                    "first dressing costs 1 fibre (got " + s.island.resource(Types.Resource.FIBRE) + ")");
            check(cut.bandaged, "wound is bandaged after the first tending");
            check(!cut.cleaned, "seawater rinse does not clean the wound");
            double sev1 = cut.severity;
            check(sev1 < 60, "first tending relieves severity (got " + sev1 + ")");
            // The same wound, still bandaged and still uncleaned, is
            // tended again — a re-wash, not a new dressing: free.
            WoundCare.resolveTendWound(s, healer);
            check(Math.abs(s.island.resource(Types.Resource.FIBRE) - (fibre0 - 1)) < 1e-9,
                    "second tending of the same bandaged wound costs 0 fibre (got " + s.island.resource(Types.Resource.FIBRE) + ")");
            check(cut.severity < sev1, "second tending still relieves severity (got " + cut.severity + ")");
            check(WoundCare.worstUntendedWound(s.elapsedMinutes, patient) != null,
                    "the rinsed wound still counts as untended until clean water washes it");
        } catch (Throwable t) {
            failures++;
            System.out.println("FAIL: dressing threw " + t);
        }

        // --- 10. Reeds: gather funds weave; thatch spends reeds, not fibre -
        try {
            Sim s = Sim.create(20261127L, START_EPOCH);
            // No gather before the Mangrove is found, however often
            // the roll runs.
            for (int i = 0; i < 50; i++) s.livelihood.maybeGatherReeds(s);
            check(s.livelihood.reedsStock == 0 && s.livelihood.reedsGathered == 0,
                    "no reeds gathered before the Mangrove is found");
            s.island.discovered[Types.Place.MANGROVE.ordinal()] = true;
            // The 0.10/day roll lands within a few hundred calls.
            for (int i = 0; i < 500 && s.livelihood.reedsGathered == 0; i++) {
                s.livelihood.maybeGatherReeds(s);
            }
            check(s.livelihood.reedsGathered > 0, "reeds are gathered at the Mangrove");
            check(s.livelihood.reedsStock == s.livelihood.reedsGathered,
                    "gathered reeds go into store (stock " + s.livelihood.reedsStock
                            + ", gathered " + s.livelihood.reedsGathered + ")");
            check(s.livelihood.reedsGathered % 2 == 0, "reeds gather two at a time");
            check(logMentions(s, "reeds"), "gather logged");
            // A roof finishes on reeds alone: fibre untouched.
            double fibre0 = s.island.resource(Types.Resource.FIBRE);
            s.livelihood.reedsStock = 6;
            Person maker = s.getPerson(5); // Daniel
            maker.practice(Types.Skill.KNOT_TYING, 60);
            maker.activity = Types.Activity.REST;
            Structure shelter = new Structure(Types.StructureType.SHELTER, Types.Place.BEACH,
                    0, "test shelter");
            shelter.condition = 50;
            s.island.structures.add(shelter);
            s.livelihood.thatchSession(s, maker, shelter);
            s.livelihood.thatchSession(s, maker, shelter);
            s.livelihood.thatchSession(s, maker, shelter);
            check(s.livelihood.thatchMade == 1, "a roof finishes on reeds");
            check(shelter.thatched && Math.abs(shelter.condition - 70) < 1e-9,
                    "roof on reeds thatches the shelter (+20, got " + shelter.condition + ")");
            check(Math.abs(s.island.resource(Types.Resource.FIBRE) - fibre0) < 1e-9,
                    "a roof on reeds spends no fibre (got " + s.island.resource(Types.Resource.FIBRE) + ")");
            // Display: reeds in store.
            s.livelihood.reedsStock = 4;
            boolean campNamesReeds = false;
            for (String line : s.livelihood.campLines(s)) {
                if (line.contains("Reeds in store: 4.")) campNamesReeds = true;
            }
            check(campNamesReeds, "camp lines name the reeds in store");
            check(s.livelihood.frontLine(s).contains("Reeds in store: 4."),
                    "front line names the reeds in store");
            // The driver refuses to weave with no reeds.
            Sim bare = Sim.create(20261127L, START_EPOCH);
            bare.island.discovered[Types.Place.MANGROVE.ordinal()] = true;
            bare.livelihood.maybeWeaveThatch(bare);
            check(bare.livelihood.thatchProgress == 0, "no thatch progress with no reeds in store");
        } catch (Throwable t) {
            failures++;
            System.out.println("FAIL: reeds threw " + t);
        }

        // --- 11. Storage pots fired: its own counter, rain pots separate ---
        try {
            Sim s = Sim.create(20261127L, START_EPOCH);
            s.island.discovered[Types.Place.VALLEY.ordinal()] = true;
            double clayNow = s.island.resource(Types.Resource.CLAY);
            s.island.addResource(Types.Resource.CLAY, 40 - clayNow);
            s.livelihood.kilnsBuilt = 1;
            s.island.foodStores.add(new FoodItem(Types.FoodKind.FRUIT, 20,
                    s.elapsedMinutes + 10L * Sim.DAY_MINUTES));
            // Rain pots already fired: the rain-pot counter is 5, the
            // storage counter 0.
            s.livelihood.potsFired = 5;
            check(s.livelihood.fireStoragePot(s), "storage pot fires with rain pots already counted");
            check(s.livelihood.storagePotsFired == 1, "storagePotsFired counts the storage pot");
            check(s.livelihood.potsFired == 5, "rain-pot counter untouched by the storage firing");
            check(s.livelihood.fireStoragePot(s), "second storage pot fires");
            check(s.livelihood.storagePotsFired == 2 && s.livelihood.potsFired == 5,
                    "storage pots keep their own count (storage " + s.livelihood.storagePotsFired
                            + ", rain " + s.livelihood.potsFired + ")");
        } catch (Throwable t) {
            failures++;
            System.out.println("FAIL: storagePotsFired threw " + t);
        }

        // --- 12. Sleep: household-end names the survivor only when awake ---
        try {
            // Sleeping survivor -> personId -1.
            Sim s = Sim.create(20261127L, START_EPOCH);
            Person daniel = s.getPerson(5);
            Person maya = s.getPerson(1);
            s.pairFormation.forcePair(s, daniel, maya);
            maya.alive = false;
            daniel.activity = Types.Activity.SLEEP;
            s.pairFormation.tickDaily(s);
            int pid = householdEndPersonId(s);
            check(pid == -1, "household-end names nobody when the survivor sleeps (got " + pid + ")");
            // Awake survivor -> named.
            Sim s2 = Sim.create(20261127L, START_EPOCH);
            Person daniel2 = s2.getPerson(5);
            Person maya2 = s2.getPerson(1);
            s2.pairFormation.forcePair(s2, daniel2, maya2);
            maya2.alive = false;
            daniel2.activity = Types.Activity.REST;
            s2.pairFormation.tickDaily(s2);
            int pid2 = householdEndPersonId(s2);
            check(pid2 == daniel2.id, "household-end names the awake survivor (got " + pid2 + ")");
        } catch (Throwable t) {
            failures++;
            System.out.println("FAIL: sleep threw " + t);
        }

        System.out.println(failures == 0 ? "PROBE PASS" : "PROBE FAIL (" + failures + " failures)");
        if (failures > 0) System.exit(1);
    }
}
