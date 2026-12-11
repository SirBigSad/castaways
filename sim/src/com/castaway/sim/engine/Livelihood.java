package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Making a living (v1.7, group 3): the camp stops merely surviving and
 * starts producing — better tools, fired clay, woven rope and cloth,
 * soap and candles and leather, farmed food with seed to save and soil
 * that wears out, and animals that are kept rather than hunted.
 *
 * <ul>
 *   <li>Tool progression: stone, then bone (once a pig has been
 *       butchered — the bones are real, they come from meat in the
 *       stores), then shell (once shellfish are being gathered), then
 *       metal (scrap found in the wreck, a few pieces only, spent one
 *       per metal tool). Each tier makes the next tool a little more
 *       likely to come out right ({@link #toolTierFactor} is read by
 *       {@code Agent.resolveMakeTool}); a tier-up is a camp milestone
 *       in the log.</li>
 *   <li>Pottery and the kiln: once clay is gathered and someone can
 *       build, a kiln goes up (a real structure). Fired pots catch
 *       rain — each pot in the stores catches a little rainwater while
 *       it rains, which is water the camp would otherwise have lost.</li>
 *   <li>Weaving, rope, soap, candles, tanning: fibre becomes rope (a
 *       real camp tool) and woven cloth (a real garment, through the
 *       clothing system); ash and fat become soap (hygiene rises a
 *       little every day while there is soap to use); fat and fibre
 *       become candles (one burns each night, and the night is less
 *       frightening while they burn); hides worked with fat become
 *       leather (a real garment, warmer than fibre). Fat is a real
 *       store now, not a moment: meat in the stores renders two fat a
 *       day, and every soap, candle and leather batch spends one —
 *       a hunt's fat lasts the camp weeks, not the two days the meat
 *       does. (v1.7 fix: the draft gated soap, candles and leather on
 *       meat seen in the last 7 days, so the joint window of fire lit
 *       AND fat fresh was open only a handful of days a year — soap
 *       and leather were never made in 6 × 365 live days, candles
 *       four times. The fat store is the fix.)</li>
 *   <li>Farming: plots are planted from fruit seed, grow on rain and
 *       time, and are harvested for real meals. Part of every harvest
 *       is kept back as seed — eat the seed and there is nothing to
 *       plant. Soil wears out for real: every harvest takes 25
 *       fertility, fallow restores only 2 a day, and tired soil grows
 *       slower as well as yielding less, so a plot worked without rest
 *       slides toward two-meal harvests over a few years. Crops can
 *       fail — blight in the wet, scorch in a hot dry year — and a
 *       failed crop costs its seed and its nutrients. A year when the
 *       harvests fail is a famine year, and it hurts: hope and morale
 *       drop across the camp the day it is declared. Farming stays
 *       small beside foraging and fishing (a good year is tens of
 *       meals against thousands eaten), so it never ends hunger.</li>
 *   <li>Kept animals: a named pig can be tamed — it is fed half a
 *       meal a day from the stores, but only when the camp holds more
 *       than two meals per person alive. The v1.6 small-world surplus
 *       gate (more than one meal per person) was written for occasional
 *       one-off drains, not a daily tax: at one meal per person the
 *       pets skimmed ~135 meals a year off the buffer and tipped a
 *       marginal seed into seven starvation deaths in its last two
 *       weeks (control experiment, seed 20261127: feeding off 7/11
 *       alive, no starvation; feeding on at 1x 3/12, seven starvations
 *       days 348-360). At two meals per person the pets still eat most
 *       weeks and the camp keeps its cushion. A fed pet lifts its
 *       owner's hope, mood and courage a little every day, and more
 *       when the owner is struggling. A pet is never eaten: the hunters
 *       know which pig is which — and if a pet vanishes anyway, the
 *       camp notices and grieves it. (v1.7 fix: the draft's pet ate
 *       once, at taming, and ate a whole meal, not half —
 *       {@code takeMeal} removes a whole unit and the half-meal
 *       subtraction hit the detached item. Feeding is daily now, and
 *       subtracts from a store item in place.)</li>
 *   <li>Knowledge wiring: rope and cloth read the camp's weaving
 *       know-how, tanning reads tool-making, pots read building
 *       ({@link Knowledge#successFactor}) — a lost craft makes its
 *       work worse, and doing the work practises the skill the craft
 *       follows, so knowledge grows back by doing.</li>
 *   <li>All text through {@link Phrasing} variant pools and
 *       {@link Sim#log}, so the uniqueness guard applies. State lives
 *       on {@link Sim#livelihood} and persists in JSON with tolerant
 *       defaults — a v1.6.2 save loads with stone tools, no kiln, no
 *       plots and no pets yet. New randomness (cloth, crop failure)
 *       draws on the dedicated {@link Sim#livelihoodRng} stream; the
 *       draft's existing {@code sim.rng} draws stay in their original
 *       order and count, so world fate moves only where a fixed gate
 *       itself changed.</li>
 *   <li>v2.0 Phase 2c: obsidian (a tier above metal, knapped at the
 *       Crater while the volcano is quiet), storage pots (Valley clay
 *       — sealed food keeps twice as long), thatch (Mangrove reeds —
 *       a thatched roof sheds half the rain damage). All new draws on
 *       {@link Sim#phase2cRng}; all new lines day-tagged.</li>
 * </ul>
 *
 * <p>Called once an hour from {@link Sim#hourly()} (rain into pots) and
 * once a day from {@link Sim#daily()} (hook lines marked
 * {@code // v1.7 livelihood:}).
 */
public final class Livelihood {

    /** Tool tiers, in order. v2.0 Phase 2c: OBSIDIAN sits above METAL —
     *  knapped from Crater glass, the sharpest tool the camp can make. */
    public enum Tier { STONE, BONE, SHELL, METAL, OBSIDIAN }

    /** One farm plot. */
    public static final class Plot {
        public int id;
        /** Crop: "yam", "taro" or "fruit". */
        public String crop = "yam";
        /** Growth 0..100. */
        public double growth = 0;
        /** Fertility 0..100 (harvests spend it, fallow restores it). */
        public double fertility = 80;
        /** Planted, or false while fallow. */
        public boolean planted = false;
        /** Sim minute planted (-1 = never). */
        public long plantedMinute = -1;
        /** Sim minute last harvested (-1 = never). */
        public long lastHarvestMinute = -1;
        // v2.0 Phase 2a: the Valley terrace. quality is the terrace's
        // soil quality 0..100, derived from the Soil model at planting
        // (VALLEY starting quality + deterministic per-plot variation);
        // plantSeason is the Seasons.seasonIndex at planting — a crop
        // is planted in one season and harvested in a later one;
        // lastTendedMinute is the last tending session (-1 = never),
        // tendedDays counts sessions.
        /** Terrace soil quality 0..100 (Valley ground, per terrace). */
        public double quality = 85;
        /** Season index at planting (-1 = never planted / pre-2a). */
        public int plantSeason = -1;
        /** Sim minute last tended (-1 = never). */
        public long lastTendedMinute = -1;
        /** Tending sessions given to this plot. */
        public int tendedDays = 0;

        /** Terrace number: the plot's id is its terrace in the Valley. */
        public int terrace() { return id; }

        public Map<String, Object> toJson() {
            Map<String, Object> m = new HashMap<>();
            m.put("id", id);
            m.put("crop", crop);
            m.put("growth", growth);
            m.put("fertility", fertility);
            m.put("planted", planted);
            m.put("plantedMinute", plantedMinute);
            m.put("lastHarvest", lastHarvestMinute);
            // v2.0 Phase 2a.
            m.put("quality", quality);
            m.put("plantSeason", plantSeason);
            m.put("lastTendedMinute", lastTendedMinute);
            m.put("tendedDays", tendedDays);
            return m;
        }

        public static Plot fromJson(Map<String, Object> m) {
            Plot p = new Plot();
            p.id = Json.integer(m, "id", 0);
            p.crop = Json.str(m, "crop", "yam");
            p.growth = Json.num(m, "growth", 0);
            p.fertility = Json.num(m, "fertility", 80);
            p.planted = Json.bool(m, "planted", false);
            p.plantedMinute = Json.lng(m, "plantedMinute", -1);
            p.lastHarvestMinute = Json.lng(m, "lastHarvest", -1);
            // v2.0 Phase 2a: absent keys derive the terrace quality
            // from the id, exactly as a fresh planting would — an old
            // save's plots gain terraces without changing their soil.
            p.quality = Json.num(m, "quality", terraceQuality(p.id));
            p.plantSeason = Json.integer(m, "plantSeason", -1);
            p.lastTendedMinute = Json.lng(m, "lastTendedMinute", -1);
            p.tendedDays = Json.integer(m, "tendedDays", 0);
            return p;
        }
    }

    /** Terrace soil quality for a plot id, derived from the existing
     *  Soil model: the Valley's starting quality (85) plus small
     *  deterministic per-plot variation (-10..+10 from the id, no RNG,
     *  no invented per-terrace table). (v2.0 Phase 2a.) */
    public static double terraceQuality(int plotId) {
        double q = Soil.startingQuality(Types.Place.VALLEY) + ((plotId * 37) % 21) - 10;
        return Body.clamp(q, 0, 100);
    }

    /** True when a planted plot was tended within the last 2 days
     *  (tending still counts). (v2.0 Phase 2a.) */
    public static boolean recentlyTended(Sim sim, Plot plot) {
        return plot.lastTendedMinute >= 0
                && sim.elapsedMinutes - plot.lastTendedMinute <= 2 * Sim.DAY_MINUTES;
    }

    /** True when a planted plot has gone untended for more than 7 days
     *  (or was never tended). (v2.0 Phase 2a.) */
    public static boolean longUntended(Sim sim, Plot plot) {
        return plot.lastTendedMinute < 0
                || sim.elapsedMinutes - plot.lastTendedMinute > 7 * Sim.DAY_MINUTES;
    }

    // ------------------------------------------------------------ tool tiers
    /** Bone is available (a pig has been butchered). */
    public boolean boneAvailable;
    /** Shell is available (shellfish are being gathered). */
    public boolean shellAvailable;
    /** Pieces of wreck scrap metal still unspent. */
    public int metalScrap;
    /** Best tier the camp has ever reached (diagnostic). */
    public int bestTierReached; // Tier ordinal
    public int toolsByTierStone;
    public int toolsByTierBone;
    public int toolsByTierShell;
    public int toolsByTierMetal;
    public int metalFound;
    // v2.0 Phase 2c: obsidian — pieces of Crater glass in store, pieces
    // found in all, tools made from it. The material only exists in one
    // dangerous place, so the camp can hold at most a few pieces.
    /** Pieces of knapped obsidian still unspent. */
    public int obsidianStock;
    /** Pieces of obsidian found in all (diagnostic). */
    public int obsidianFound;
    public int toolsByTierObsidian;

    // ------------------------------------------------------------ crafts
    /** Fired pots in the stores (each catches rain). */
    public int pots;
    /** Litres of rain the pots have caught in total (diagnostic). */
    public double waterCaughtLitres;
    /** Lengths of rope made (also added as camp tools). */
    public int ropesMade;
    /** Pieces of woven cloth made (also added as garments). */
    public int clothMade;
    // v1.8.12 W8 (W5 leftover, deep gap 17): rope, cloth and tools are
    // not one lucky roll or resolve — each takes several work sessions,
    // like the raft's stages. Progress banks here (camp-level: anyone's
    // sessions add up) and persists with the save.
    /** Successful daily sessions banked toward the next rope. */
    public static final int ROPE_SESSIONS = 3;
    public int ropeProgress;
    /** Successful daily sessions banked toward the next woven cloth. */
    public static final int CLOTH_SESSIONS = 3;
    public int clothProgress;
    /** The tool the camp needs most (tool-type name) that MAKE_TOOL
     *  sessions are currently banked toward, or null. */
    public static final int TOOL_SESSIONS = 3;
    public String toolInProgress;
    /** Successful MAKE_TOOL sessions banked toward toolInProgress. */
    public int toolSessions;
    /** Rendered fat in store (0..8): meat renders it, soap, candles
     *  and leather spend it. */
    public int fatStock;
    /** Bars of soap in the stores. */
    public int soap;
    /** Candles in the stores (one burns each night). */
    public int candles;
    /** Candles burned at night so far. */
    public int candlesBurned;
    /** Pieces of tanned leather (also added as garments). */
    public int leatherMade;
    public int kilnsBuilt;
    public int potsFired;
    // v2.0 Phase 2c: pottery at scale — storage pots are fired pots set
    // aside for keeping food (separate from the rain-catching pots) —
    // and weaving at scale — thatch woven from Mangrove reeds for the
    // shelter roofs.
    /** Storage pots in store (each seals one batch of food). */
    public int storagePots;
    /** Storage pots fired in all (diagnostic — rain pots count in
     *  potsFired, not here). */
    public int storagePotsFired;
    /** Meals sealed in storage pots in all (diagnostic). */
    public double mealsPotted;
    /** Sim minute the last storage-pot log line fired (-100000 = never). */
    public long lastPotLogMinute = -100000;
    /** Successful daily sessions banked toward the next thatch. */
    public static final int THATCH_SESSIONS = 3;
    public int thatchProgress;
    /** Thatch roofs finished in all (diagnostic). */
    public int thatchMade;
    // v2.0 Phase 2c rebuild: thatch spends reeds, not fibre — reeds
    // gathered at the Mangrove, kept as a camp-level counter (the
    // obsidian-stock precedent: no new Resource enum value).
    /** Reeds in store, for thatching. */
    public int reedsStock;
    /** Reeds gathered in all (diagnostic). */
    public int reedsGathered;
    public int soapMade;
    public int candlesMade;
    public int weavingEvents;

    // ------------------------------------------------------------ farming
    public final List<Plot> plots = new ArrayList<>();
    public int nextPlotId = 1;
    /** Seeds kept back from harvests. */
    public int seedStock;
    /** Meals harvested this sim year (resets on the new year). */
    public double harvestThisYear;
    /** Sim year (day/365) the harvest counter belongs to. */
    public int harvestYear = -1;
    /** Famine years so far. */
    public int famineYears;
    /** Crops that failed before harvest. */
    public int cropFailures;
    public int harvests;
    public double mealsHarvested;

    // ------------------------------------------------------------ kept animals
    /** Names of tamed pet pigs. */
    public final List<String> petPigs = new ArrayList<>();
    /** Owner person id per pet, parallel to {@link #petPigs} (-1 = none). */
    public final List<Integer> petOwnerIds = new ArrayList<>();
    public int petsTamed;
    /** Half-meal feedings given to pets. */
    public int petMealsFed;
    /** Pets that vanished (hunted, or died unnoticed). */
    public int petsLost;
    /** Days a pet's comfort lifted a struggling owner. */
    public int petComforts;

    // ------------------------------------------------------------ hourly tick

    /** Hourly: fired pots catch rain while it rains. */
    public void tickHourly(Sim sim) {
        if (pots <= 0) return;
        if (sim.island.rainMmPerHour < 1) return;
        double litres = Math.min(pots * 0.05, 2.0);
        if (litres <= 0) return;
        waterCaughtLitres += litres;
        FoodItem water = new FoodItem(Types.FoodKind.SALVAGE_WATER, 0,
                sim.elapsedMinutes + 30L * Sim.DAY_MINUTES);
        water.litres = litres;
        water.source = "rain";
        sim.island.foodStores.add(water);
    }

    /** Sim minute meat was last seen in the stores (-1 = never).
     *  Diagnostic now: the fat window is the {@link #fatStock} store,
     *  not this minute. */
    public long lastMeatMinute = -1;

    // ------------------------------------------------------------ daily tick

    /** Daily making-a-living: tiers, kiln, crafts, farming, pets. */
    public void tickDaily(Sim sim) {
        scanForMaterials(sim);
        maybeFindMetal(sim);
        maybeBuildKiln(sim);
        maybeFirePots(sim);
        maybeMakeRope(sim);
        maybeWeaveCloth(sim);
        maybeMakeSoap(sim);
        maybeMakeCandles(sim);
        maybeTanLeather(sim);
        tickFarming(sim);
        maybeTamePig(sim);
        tickPets(sim);
        useSoap(sim);
        burnCandles(sim);
        // v2.0 Phase 2c: appended LAST — obsidian, storage pots and
        // thatch draw only on phase2cRng, so every existing draw
        // above keeps its order and count.
        maybeFindObsidian(sim);
        maybeFireStoragePots(sim);
        maybeSealFoodInPots(sim);
        maybeGatherReeds(sim);
        maybeWeaveThatch(sim);
    }

    /** Latch bone/shell availability from what the camp really has, and
     *  render fat: meat in the stores renders two fat a day, up to 8.
     *  Rendered fat keeps for weeks, which is what makes soap,
     *  candles and leather producible at all — a hunt's meat is eaten
     *  in two days, but its fat works for a month. */
    private void scanForMaterials(Sim sim) {
        boolean meatSeen = false;
        for (FoodItem f : sim.island.foodStores) {
            if (f.kind == Types.FoodKind.MEAT && f.meals > 0) {
                boneAvailable = true;
                lastMeatMinute = sim.elapsedMinutes;
                meatSeen = true;
            }
            if (f.kind == Types.FoodKind.SHELLFISH && f.meals > 0) shellAvailable = true;
        }
        if (meatSeen) fatStock = Math.min(8, fatStock + 2);
    }

    /** Scrap metal, found in the wreck a piece at a time. */
    private void maybeFindMetal(Sim sim) {
        if (sim.dayNumber() < 20) return;
        if (metalScrap + toolsByTierMetal >= 6) return;
        if (!sim.rng.chance(0.02)) return;
        int found = 1 + sim.rng.nextInt(2);
        metalScrap += found;
        metalFound += found;
        sim.log(sim.elapsedMinutes, EventLog.DISCOVERY, -1, Phrasing.pick(sim,
                "Someone found a piece of the wreck's metal, bent and salt-eaten, but still metal. The camp has " + metalScrap + " pieces of scrap now.",
                "A strip of metal came out of the wreckage today — enough to make something proper out of, one day.",
                "They pulled a metal bracket out of the wreck. It is the hardest thing on the island, and everyone wants a turn holding it."));
    }

    // ------------------------------------------------------------ obsidian (2c)

    /** v2.0 Phase 2c: can the camp fetch obsidian today? The Crater
     *  must be found, the volcano quiet enough to climb (unrest < 60 —
     *  the same threshold that logs the rumbles), and the camp must
     *  not already hold its fill. Pure gate, no RNG. */
    public static boolean canFindObsidian(Sim sim) {
        if (sim.dayNumber() < 20) return false;
        if (!sim.island.isDiscovered(Types.Place.CRATER)) return false;
        if (sim.macro.volcanoUnrest >= 60) return false;
        return sim.livelihood.obsidianStock + sim.livelihood.toolsByTierObsidian < 4;
    }

    /** Obsidian, a piece at a time from the Crater — a tool tier above
     *  wreck metal, but the material only exists in one dangerous
     *  place. Draws only on phase2cRng; the find line is
     *  camp-level (no person named) and day-tagged. Package-visible
     *  so the probe can call the driver. */
    void maybeFindObsidian(Sim sim) {
        if (!canFindObsidian(sim)) return;
        if (!sim.phase2cRng.chance(0.02)) return;
        findObsidianPiece(sim);
    }

    /** Staged entry (also used by the probe): one piece of obsidian
     *  knapped and carried back from the Crater. */
    public void findObsidianPiece(Sim sim) {
        obsidianStock++;
        obsidianFound++;
        sim.log(sim.elapsedMinutes, EventLog.DISCOVERY, -1, dayTag(sim, Phrasing.pickLog(sim, sim.phase2cRng,
                "Someone came back from the crater with a piece of black glass, keen as a razor. The camp has " + obsidianStock + " piece" + (obsidianStock == 1 ? "" : "s") + " of obsidian now.",
                "A shard of obsidian came down from the crater today — black, glassy, and keener than any edge the camp has held.",
                "They knapped obsidian at the crater, up where the ground is still hot. One more piece of black glass for the toolmakers.")));
    }

    /** Best tier the camp can make a tool from right now. */
    public Tier bestTier(Sim sim) {
        if (obsidianStock > 0) return Tier.OBSIDIAN;
        if (metalScrap > 0) return Tier.METAL;
        if (shellAvailable) return Tier.SHELL;
        if (boneAvailable) return Tier.BONE;
        return Tier.STONE;
    }

    /** Success factor for making a tool, by the maker's camp tier. */
    public double toolTierFactor(Sim sim) {
        switch (bestTier(sim)) {
            case OBSIDIAN: return 1.50;
            case METAL: return 1.35;
            case SHELL: return 1.20;
            case BONE: return 1.10;
            default: return 1.0;
        }
    }

    /**
     * Record a tool just made (called from {@code Agent.resolveMakeTool}):
     * the tool is made at the camp's best tier, a metal tool spends one
     * scrap, and the first tool of a new tier is a camp milestone.
     */
    public void noteToolMade(Sim sim, Person maker, Tool tool) {
        Tier tier = bestTier(sim);
        if (tier == Tier.METAL) metalScrap--;
        if (tier == Tier.OBSIDIAN) obsidianStock--;
        switch (tier) {
            case STONE: toolsByTierStone++; break;
            case BONE: toolsByTierBone++; break;
            case SHELL: toolsByTierShell++; break;
            case METAL: toolsByTierMetal++; break;
            case OBSIDIAN: toolsByTierObsidian++; break;
        }
        tool.description = tool.description + " (" + tier.name().toLowerCase() + ")";
        if (tier.ordinal() > bestTierReached) {
            bestTierReached = tier.ordinal();
            if (tier == Tier.OBSIDIAN) {
                // v2.0 Phase 2c: the obsidian milestone is day-tagged
                // and drawn on phase2cRng — NOT the existing
                // Phrasing.pick(sim, …) form, which draws aliveRng.
                sim.log(sim.elapsedMinutes, EventLog.CRAFT, maker.id, dayTag(sim, Phrasing.pickLog(sim, sim.phase2cRng,
                        maker.firstName + " knapped black glass into the camp's first obsidian tool. It is sharper than anything the wreck ever gave them.",
                        "The camp has obsidian tools now, thanks to " + maker.firstName + ". The edge is thin and black and cuts like broken glass.",
                        maker.firstName + " finished an obsidian tool today, thin and black. The metal ones look dull beside it.")));
                return;
            }
            String what = tier == Tier.BONE ? "bone" : tier == Tier.SHELL ? "shell" : "metal";
            sim.log(sim.elapsedMinutes, EventLog.CRAFT, maker.id, Phrasing.pick(sim,
                    maker.firstName + " made the camp's first " + what + " tool. It feels different in the hand — harder, surer.",
                    "The camp has moved on to " + what + " tools now, thanks to " + maker.firstName + ". The stone ones look crude beside them.",
                    maker.firstName + " worked " + what + " into a proper tool. Nobody wants to go back to stone."));
        }
    }

    private void maybeBuildKiln(Sim sim) {
        if (kilnsBuilt > 0) return;
        if (sim.island.resource(Types.Resource.CLAY) < 10) return;
        Person builder = null;
        for (Person p : sim.people) {
            // v1.7 fix: the gate was SHELTER_BUILDING > 25, but the
            // skill only grows ~1/month from zero, so no kiln could be
            // built before year 3 — and the camp rarely lives that
            // long. > 5 is a builder who has actually built something.
            // v1.7.4 sleep coherence: the builder must be awake.
            if (p.alive && p.activity != Types.Activity.SLEEP
                    && p.skill(Types.Skill.SHELTER_BUILDING) > 5) { builder = p; break; }
        }
        if (builder == null) return;
        // v1.7: a lost building craft builds a worse kiln — the
        // Knowledge wiring for the kiln itself.
        if (!sim.rng.chance(0.10 * Knowledge.successFactor(sim, builder, Knowledge.Craft.BUILDING))) return;
        sim.island.addResource(Types.Resource.CLAY, -10);
        kilnsBuilt++;
        builder.practice(Types.Skill.SHELTER_BUILDING, 1.0, sim.elapsedMinutes);
        sim.island.structures.add(new Structure(Types.StructureType.KILN, Types.Place.BEACH,
                sim.elapsedMinutes, "a clay kiln, built by " + builder.firstName));
        sim.log(sim.elapsedMinutes, EventLog.CRAFT, builder.id, Phrasing.pick(sim,
                builder.firstName + " built a kiln out of clay and stone, and fired it empty to see if it would hold. It held.",
                "There is a kiln on the beach now. " + builder.firstName + " built it, and the camp can make pots that hold water."));
    }

    private void maybeFirePots(Sim sim) {
        if (kilnsBuilt == 0) return;
        if (sim.island.resource(Types.Resource.CLAY) < 5) return;
        // v1.7: pots read the building know-how of the camp's best
        // builder — a lost craft fires worse pots.
        Person potter = bestSkilled(sim, Types.Skill.SHELTER_BUILDING);
        double factor = potter == null ? 1.0
                : Knowledge.successFactor(sim, potter, Knowledge.Craft.BUILDING);
        if (!sim.rng.chance(0.12 * factor)) return;
        sim.island.addResource(Types.Resource.CLAY, -5);
        int made = 1 + sim.rng.nextInt(2);
        pots += made;
        potsFired += made;
        if (potter != null) potter.practice(Types.Skill.SHELTER_BUILDING, 0.5, sim.elapsedMinutes);
        sim.log(sim.elapsedMinutes, EventLog.CRAFT, -1, Phrasing.pick(sim,
                "The kiln fired " + made + (made == 1 ? " pot" : " pots") + " today. They hold water now — the camp has " + pots + " in all.",
                made + (made == 1 ? " clay pot" : " clay pots") + " came out of the kiln, hard and ringed like bells when tapped."));
    }

    // ------------------------------------------------------------ storage pots (2c)

    /** v2.0 Phase 2c: fire a storage pot — a fired pot set aside for
     *  keeping food, not for catching rain. Staged entry (also used by
     *  the probe). Preconditions: a kiln, the Valley found (the clay
     *  comes from the Valley), clay to spend, surplus fresh food worth
     *  keeping, and room in the storage-pot stock. Returns true when a
     *  pot was fired. No RNG. */
    public boolean fireStoragePot(Sim sim) {
        if (kilnsBuilt == 0) return false;
        if (!sim.island.isDiscovered(Types.Place.VALLEY)) return false;
        if (sim.island.resource(Types.Resource.CLAY) < 5) return false;
        if (FoodPreserving.surplusFreshMeals(sim) <= 12) return false;
        if (storagePots >= 6) return false;
        sim.island.addResource(Types.Resource.CLAY, -5);
        storagePots++;
        storagePotsFired++;
        sim.log(sim.elapsedMinutes, EventLog.CRAFT, -1, dayTag(sim, Phrasing.pickLog(sim, sim.phase2cRng,
                "The kiln fired a storage pot today — thick-walled, lidded, made to keep food. The camp has " + storagePots + " set aside for storing.",
                "Another storage pot came out of the kiln, hard and heavy. Food kept in it will last longer than food left in the open air.",
                "A storage pot, fired for the stores. The Valley clay fires well, and the camp means to keep more of what it catches.")));
        return true;
    }

    /** Storage pots at scale: when there is surplus food worth keeping,
     *  fire a pot for it. Draws only on phase2cRng. Package-visible
     *  so the probe can call the driver. */
    void maybeFireStoragePots(Sim sim) {
        if (!sim.phase2cRng.chance(0.10)) return;
        fireStoragePot(sim);
    }

    /** v2.0 Phase 2c: seal food in a storage pot. Staged entry (also
     *  used by the probe). The soonest-expiring fresh, unpreserved
     *  fruit, cooked fish or meat at the beach, expiring within two
     *  days, is sealed — up to 3 meals in one pot, expiry doubled
     *  (at least 3 more days), mould slowed by the seal. One storage
     *  pot is consumed per sealed batch: the pot is the container, and
     *  it stays in the stores as part of the food. Returns true when
     *  anything was sealed. No RNG. */
    public boolean sealFoodInPots(Sim sim, Person actor) {
        if (storagePots <= 0) return false;
        long now = sim.elapsedMinutes;
        FoodItem target = null;
        for (FoodItem f : sim.island.foodStores) {
            if (f.place != Types.Place.BEACH) continue;
            if (f.dried || f.salted || f.smoked || f.cached || f.potted) continue;
            if (f.kind != Types.FoodKind.FRUIT && f.kind != Types.FoodKind.FISH_COOKED
                    && f.kind != Types.FoodKind.MEAT) continue;
            if (f.meals <= 0 || f.isSpoiled(now)) continue;
            if (f.expiryMinute - now > 2 * Sim.DAY_MINUTES) continue;
            if (target == null || f.expiryMinute < target.expiryMinute) target = f;
        }
        if (target == null) return false;
        double meals = Math.min(3, target.meals);
        long base = Math.max(target.expiryMinute - now, 0);
        long newExpiry = now + Math.max(3 * Sim.DAY_MINUTES, base * 2);
        if (meals >= target.meals) {
            target.potted = true;
            target.expiryMinute = newExpiry;
        } else {
            target.meals -= meals;
            FoodItem sealed = new FoodItem(target.kind, meals, newExpiry);
            sealed.place = Types.Place.BEACH;
            sealed.potted = true;
            sim.island.foodStores.add(sealed);
        }
        storagePots--;
        mealsPotted += meals;
        if (now - lastPotLogMinute > 3 * Sim.DAY_MINUTES) {
            lastPotLogMinute = now;
            int who = actor == null ? -1 : actor.id;
            String name = actor == null ? "Someone" : actor.firstName;
            String m = meals == (int) meals ? Integer.toString((int) meals) : Double.toString(meals);
            sim.log(now, EventLog.FOOD, who, dayTag(sim, Phrasing.pickLog(sim, sim.phase2cRng,
                    name + " sealed " + m + " meal" + (meals == 1 ? "" : "s") + " into a storage pot, lidded tight. It will keep twice as long now.",
                    "Food went into a storage pot today — " + m + " meal" + (meals == 1 ? "" : "s") + ", sealed under a clay lid against the air.",
                    name + " put " + m + " meal" + (meals == 1 ? "" : "s") + " away in a storage pot, where the air cannot get at it.")));
        }
        return true;
    }

    /** Sealing runs when the preconditions hold — no chance roll
     *  (the tending precedent: a sure small help, not a lottery).
     *  The sealer is the best awake preserver at the beach; with
     *  nobody there, nothing is sealed today. Package-visible so the
     *  probe can call the driver. */
    void maybeSealFoodInPots(Sim sim) {
        if (storagePots <= 0) return;
        Person actor = sim.foodPreserving.bestPreserver(sim);
        if (actor == null) return;
        sealFoodInPots(sim, actor);
    }

    /** The living adult with the best skill (null when nobody qualifies).
     *  Only someone awake — the maker is named in the line, so they
     *  must actually be up (v1.7.4 sleep coherence). v1.8.12 (W8): no
     *  asleep fallback — the old fallback named a sleeper when the
     *  awake pool was empty, which the sleep probe counts as a
     *  violation; when nobody is up the craft simply does not happen
     *  that day. Also skips anyone away from camp (W1 leftover: an
     *  at-sea maker cannot twist rope on the beach). */
    private static Person bestSkilled(Sim sim, Types.Skill skill) {
        Person bestAwake = null;
        double bestAwakeSkill = -1;
        for (Person p : sim.people) {
            if (!p.alive || p.ageYears < 16) continue;
            if (Escape.isAway(sim, p.id)) continue;
            if (p.activity != Types.Activity.SLEEP && p.skill(skill) > bestAwakeSkill) {
                bestAwakeSkill = p.skill(skill); bestAwake = p;
            }
        }
        return bestAwake;
    }

    /** The living adult who most needs a garment (fewest garments;
     *  ties go to the preferred person, then the lowest id). */
    private static Person neediestForGarment(Sim sim, Person prefer) {
        Person best = null;
        int fewest = Integer.MAX_VALUE;
        for (Person p : sim.people) {
            if (!p.alive || p.ageYears < 10 || !Realism.inCamp(sim, p)) continue;
            int n = p.garments == null ? 0 : p.garments.size();
            if (n < fewest || (n == fewest && p == prefer)) { fewest = n; best = p; }
        }
        return best;
    }

    private void maybeMakeRope(Sim sim) {
        // v1.8.12 W8 (W5 leftover, deep gap 17): a rope is not one lucky
        // roll — it takes ROPE_SESSIONS successful daily sessions, a
        // third of the fibre each, over days. Progress banks in
        // ropeProgress (camp-level: the best knot-tier works it whenever
        // the roll lands); the rope only exists when the last session
        // lands. The per-session fibre cost keeps the total at 5.
        if (sim.island.resource(Types.Resource.FIBRE) < 5.0 / ROPE_SESSIONS) return;
        // v1.7 fix: the gate was KNOT_TYING > 20, but the skill only
        // grows ~0.15 per tool made from zero, so nobody could reach
        // 20 before year 3 — rope never happened in live play. Now the
        // best knot-tier in camp may try, more likely as they learn,
        // and making rope IS how the skill grows (+1 a length).
        Person maker = bestSkilled(sim, Types.Skill.KNOT_TYING);
        if (maker == null) return;
        double bestSkill = maker.skill(Types.Skill.KNOT_TYING);
        // v1.7: rope reads the camp's weaving know-how.
        double factor = Knowledge.successFactor(sim, maker, Knowledge.Craft.WEAVING);
        if (!sim.rng.chance((0.06 + bestSkill * 0.001) * factor)) return;
        sim.island.addResource(Types.Resource.FIBRE, -5.0 / ROPE_SESSIONS);
        // Skill grows a third per session, so a finished rope is still
        // worth +1 in total, as before.
        maker.practice(Types.Skill.KNOT_TYING, 1.0 / ROPE_SESSIONS, sim.elapsedMinutes);
        ropeProgress++;
        if (ropeProgress < ROPE_SESSIONS) {
            sim.log(sim.elapsedMinutes, EventLog.CRAFT, maker.id, Phrasing.pick(sim,
                    maker.firstName + " worked more fibre into the rope — it is getting there, a length at a time.",
                    maker.firstName + " twisted fibre into rope for a while. Another session or two and it will hold.",
                    "The rope " + maker.firstName + " is twisting is coming along, strand by strand."));
            return;
        }
        ropeProgress = 0;
        ropesMade++;
        weavingEvents++;
        sim.island.tools.add(new Tool(Types.ToolType.ROPE, maker.id, "twisted from fibre by " + maker.firstName));
        sim.log(sim.elapsedMinutes, EventLog.CRAFT, maker.id, Phrasing.pick(sim,
                maker.firstName + " twisted fibre into a proper length of rope, and coiled it by the shelter.",
                maker.firstName + " made rope today — strong, even, and long enough to matter."));
    }

    /** Weaving, the cloth half of the fibre crafts: fibre becomes woven
     *  cloth, and the cloth becomes a wrap for whoever needs clothing
     *  most. New in v1.7 — the draft had rope only, so weaving never
     *  produced cloth at all. Draws on the dedicated livelihood
     *  stream, never on {@code sim.rng}. */
    private void maybeWeaveCloth(Sim sim) {
        // v1.8.12 W8 (W5 leftover, deep gap 17): cloth is not one lucky
        // roll either — it takes CLOTH_SESSIONS successful daily
        // sessions, 2 fibre each, over days. Progress banks in
        // clothProgress; the cloth only exists when the last session
        // lands. The per-session fibre cost keeps the total at 6.
        if (sim.island.resource(Types.Resource.FIBRE) < 6.0 / CLOTH_SESSIONS) return;
        Person maker = bestSkilled(sim, Types.Skill.KNOT_TYING);
        if (maker == null) return;
        double factor = Knowledge.successFactor(sim, maker, Knowledge.Craft.WEAVING);
        if (!sim.livelihoodRng.chance(0.10 * factor)) return;
        sim.island.addResource(Types.Resource.FIBRE, -6.0 / CLOTH_SESSIONS);
        // Skill grows a third per session, so a finished cloth is still
        // worth +1 in total, as before.
        maker.practice(Types.Skill.KNOT_TYING, 1.0 / CLOTH_SESSIONS, sim.elapsedMinutes);
        clothProgress++;
        if (clothProgress < CLOTH_SESSIONS) {
            sim.log(sim.elapsedMinutes, EventLog.CRAFT, maker.id, Phrasing.pick(sim,
                    maker.firstName + " worked more fibre into cloth on the frame — it is coming along, row by row.",
                    maker.firstName + " wove cloth for a while. Another session or two and it will hold together.",
                    "The cloth " + maker.firstName + " is weaving is growing, slow and even."));
            return;
        }
        clothProgress = 0;
        clothMade++;
        weavingEvents++;
        Person wearer = neediestForGarment(sim, maker);
        if (wearer != null) {
            wearer.garments.add(new Garment(Garment.Kind.WRAP, 100, 0,
                    "woven cloth, made by " + maker.firstName));
        }
        String worn = wearer == null ? "" : " " + wearer.firstName + " is wearing it.";
        sim.log(sim.elapsedMinutes, EventLog.CRAFT, maker.id, Phrasing.pick(sim,
                maker.firstName + " wove fibre into cloth on a frame of sticks, slow and even." + worn,
                "There is woven cloth now — " + maker.firstName + " worked it up from fibre, and it holds together." + worn,
                maker.firstName + " made cloth today, plain and strong." + worn));
    }

    // ------------------------------------------------------------ thatch (2c)

    /** The shelter (or lean-to) in the worst condition, or null when
     *  the camp has none. */
    private static Structure worstShelter(Sim sim) {
        Structure worst = null;
        for (Structure s : sim.island.structures) {
            if (s.type != Types.StructureType.SHELTER && s.type != Types.StructureType.LEAN_TO) continue;
            if (worst == null || s.condition < worst.condition) worst = s;
        }
        return worst;
    }

    /** v2.0 Phase 2c: how fast one structure degrades today. A
     *  thatched roof keeps the rain off — a thatched shelter takes
     *  half the decay while it rains or storms, full decay when dry.
     *  Pure function, no RNG, no log; called from Sim.daily. */
    public static double shelterDecay(Sim sim, Structure s) {
        double decay = sim.island.storm ? 2.0 : 0.6;
        if (s.thatched && (sim.island.storm || sim.island.rainMmPerHour > 0.5)) decay *= 0.5;
        return decay;
    }

    /** Staged entry (also used by the probe): one successful thatch
     *  session — 2 reeds, a third of the knot-tying practice, and
     *  progress toward a finished roof. At THATCH_SESSIONS the roof
     *  is done: the worst shelter gains 20 condition and is thatched. */
    public void thatchSession(Sim sim, Person maker, Structure target) {
        reedsStock -= 2;
        maker.practice(Types.Skill.KNOT_TYING, 1.0 / THATCH_SESSIONS, sim.elapsedMinutes);
        thatchProgress++;
        if (thatchProgress < THATCH_SESSIONS) {
            sim.log(sim.elapsedMinutes, EventLog.CRAFT, maker.id, dayTag(sim, Phrasing.pickLog(sim, sim.phase2cRng,
                    maker.firstName + " wove reeds into thatch for a while — the roof is coming along, row by row.",
                    maker.firstName + " worked on the thatch today, layering reeds over the shelter frame.",
                    "The thatch " + maker.firstName + " is weaving is growing, slow and even, over the shelter roof.")));
            return;
        }
        thatchProgress = 0;
        thatchMade++;
        target.condition = Body.clamp(target.condition + 20, 0, 100);
        target.thatched = true;
        sim.log(sim.elapsedMinutes, EventLog.CRAFT, maker.id, dayTag(sim, Phrasing.pickLog(sim, sim.phase2cRng,
                maker.firstName + " thatched the shelter roof with reeds from the mangrove. The rain will run off it now.",
                maker.firstName + " thatched the shelter with reeds from the mangrove, thick and tight. The rain will run off it now.",
                maker.firstName + " thatched the shelter roof today, and finished it. The shelter is dry under it, even when the rain comes down.")));
    }

    /** Reeds for the thatch: cut at the Mangrove, a bundle at a time.
     *  Draws only on phase2cRng; the gather line is camp-level (no
     *  person named) and day-tagged. Package-visible so the probe can
     *  call the driver. */
    void maybeGatherReeds(Sim sim) {
        if (!sim.island.isDiscovered(Types.Place.MANGROVE)) return;
        if (!sim.phase2cRng.chance(0.10)) return;
        reedsStock += 2;
        reedsGathered += 2;
        // v2.0: a chore, not a discovery, and no nameless "someone".
        sim.log(sim.elapsedMinutes, EventLog.CRAFT, -1, dayTag(sim, Phrasing.pickLog(sim, sim.phase2cRng,
                "Reeds were cut in the mangrove today — long, straight, good for thatching. The camp has " + reedsStock + " in store now.",
                "Reeds came back from the mangrove, bundled tight for the thatch. The camp has " + reedsStock + " in store now.",
                "A load of reeds came in from the mangrove's edge, enough for the roofs. The camp has " + reedsStock + " in store now.")));
    }

    /** Weaving at scale: reeds from the Mangrove become thatch for the
     *  shelter roofs. Mirrors the cloth session pattern — 3 sessions,
     *  2 reeds each — and draws only on phase2cRng. Package-visible
     *  so the probe can call the driver. */
    void maybeWeaveThatch(Sim sim) {
        if (!sim.island.isDiscovered(Types.Place.MANGROVE)) return;
        if (reedsStock < 2) return;
        Structure target = worstShelter(sim);
        if (target == null) return;
        Person maker = bestSkilled(sim, Types.Skill.KNOT_TYING);
        if (maker == null) return;
        double factor = Knowledge.successFactor(sim, maker, Knowledge.Craft.WEAVING);
        if (!sim.phase2cRng.chance(0.10 * factor)) return;
        thatchSession(sim, maker, target);
    }

    /** Soap: ash and fat, boiled over a lit fire. Spends one fat from
     *  the store (v1.7 fix: the draft gated on meat seen in the last 7
     *  days and spent nothing, so soap never fired in live play). */
    private void maybeMakeSoap(Sim sim) {
        if (!sim.island.fireLit) return;
        if (fatStock <= 0) return;
        if (!sim.rng.chance(0.12)) return;
        fatStock--;
        soap += 2;
        soapMade += 2;
        sim.log(sim.elapsedMinutes, EventLog.CRAFT, -1, Phrasing.pick(sim,
                "Someone boiled ash and fat into soap. It smells of smoke and it works — the camp has " + soap + " bars.",
                "There is soap now, grey and rough and real. Hands come clean for the first time in weeks.",
                "Two bars of soap, boiled from ash and fat over the fire. The camp smells a little less like smoke and sweat."));
    }

    /** Soap is used: a little hygiene back every day while any is left. */
    private void useSoap(Sim sim) {
        if (soap <= 0) return;
        for (Person p : sim.people) {
            if (p.alive) p.body.hygiene = Body.clamp(p.body.hygiene + 2, 0, 100);
        }
        if (sim.elapsedMinutes % (7L * Sim.DAY_MINUTES) == 0) soap--;
    }

    /** Candles: fat poured into shells, fibre for wicks. Spends one fat
     *  (v1.7 fix: same dead fat window as soap — candles fired four
     *  times in 6 × 365 live days). One fibre a batch: wicks are thin,
     *  and fibre is the scarcest camp resource — at two fibre a batch
     *  candles almost never fired even when fat and fire were there. */
    private void maybeMakeCandles(Sim sim) {
        if (!sim.island.fireLit) return;
        if (sim.island.resource(Types.Resource.FIBRE) < 1) return;
        if (fatStock <= 0) return;
        if (!sim.rng.chance(0.15)) return;
        sim.island.addResource(Types.Resource.FIBRE, -1);
        fatStock--;
        candles += 2;
        candlesMade += 2;
        sim.log(sim.elapsedMinutes, EventLog.CRAFT, -1, Phrasing.pick(sim,
                "They poured fat into shells and set wicks in them. The camp has " + candles + " candles now — light that can be carried.",
                "Candles, made from fat and fibre wicks. The shelters have light after dark for the first time.",
                "Two candles, fat and wick, set in shells. Night in the shelters is not quite dark any more."));
    }

    /** One candle burns each night while any are left, and the night is
     *  a little less frightening for everyone under it. */
    private void burnCandles(Sim sim) {
        if (candles <= 0) return;
        candles--;
        candlesBurned++;
        for (Person p : sim.people) {
            if (!p.alive || p.ageYears == 0) continue;
            p.mind.fear = Mind.clamp(p.mind.fear - 1);
        }
    }

    /** Tanning: a hide worked with fat into leather, and the leather
     *  into a jacket for whoever needs clothing most. (v1.7 fix: the
     *  gate was TOOL_MAKING > 8 — about thirty successful tool-makings
     *  from zero, unreachable in year one — plus the dead fat window,
     *  so leather was never made in live play. > 3 is someone who has
     *  made tools and kept at it, and the fat comes from the store.) */
    private void maybeTanLeather(Sim sim) {
        if (fatStock <= 0) return;
        Person maker = null;
        for (Person p : sim.people) {
            // v1.7.4 sleep coherence: the maker must be awake.
            if (p.alive && p.activity != Types.Activity.SLEEP
                    && p.skill(Types.Skill.TOOL_MAKING) >= 3) { maker = p; break; }
        }
        if (maker == null) return;
        // v1.7: tanning reads the camp's tool-making know-how.
        double factor = Knowledge.successFactor(sim, maker, Knowledge.Craft.TOOL_MAKING);
        if (!sim.rng.chance(0.10 * factor)) return;
        fatStock--;
        leatherMade++;
        maker.practice(Types.Skill.TOOL_MAKING, 0.5, sim.elapsedMinutes);
        // Leather becomes a garment on whoever needs clothing most:
        // warmer than fibre.
        Person wearer = neediestForGarment(sim, maker);
        if (wearer != null) {
            wearer.garments.add(new Garment(Garment.Kind.JACKET, 100, 0,
                    "tanned leather, made by " + maker.firstName));
        }
        String worn = wearer == null ? "" : " " + wearer.firstName + " is wearing it.";
        sim.log(sim.elapsedMinutes, EventLog.CRAFT, maker.id, Phrasing.pick(sim,
                maker.firstName + " tanned a hide into leather, stiff and strong, and made a jacket of it." + worn,
                maker.firstName + " worked a pigskin into leather over days of scraping and stretching. It will keep the rain off." + worn,
                "Leather, at last — " + maker.firstName + " tanned it patiently, and it came out tough as old boots." + worn));
    }

    // ------------------------------------------------------------ farming

    /** Meals harvested in one sim year below which the year is a famine
     *  year (v1.7: the draft's 5 was unreachable — a single harvest is
     *  ~6 meals — so famine could never be declared. 12 is about two
     *  poor harvests, which a dry year with failed crops can reach). */
    private static final double FAMINE_MEALS = 12;

    private void tickFarming(Sim sim) {
        int year = sim.dayNumber() / 365;
        if (harvestYear != year) {
            if (harvestYear >= 0 && !plots.isEmpty() && harvestThisYear < FAMINE_MEALS) {
                famineYears++;
                for (Person p : sim.people) {
                    if (!p.alive || p.ageYears == 0) continue;
                    p.mind.hope = Mind.clamp(p.mind.hope - 5);
                    p.mind.morale = Mind.clamp(p.mind.morale - 5);
                }
                sim.log(sim.elapsedMinutes, EventLog.FOOD, -1, Phrasing.pick(sim,
                        "The harvests failed this year — barely anything came off the plots. The camp is calling it a famine year, and eating carefully.",
                        "A famine year. The plots gave almost nothing, and everyone is counting meals now.",
                        "The year's harvests came to almost nothing. The camp eats carefully and says little about it."));
            }
            harvestYear = year;
            harvestThisYear = 0;
        }
        // Planting: needs seed (kept back, or fruit to spare) and a hand.
        // v1.7 fix: planting used to require plots.size() < 4, so once
        // four plots existed — the cap — nothing was EVER planted again:
        // harvested plots sat fallow forever and farming was one-shot
        // (4 harvests, ever), which also made the seed-saving loop
        // pointless. Now a fallow plot is replanted first; the cap
        // still limits the camp to four plots.
        boolean hasFallow = false;
        for (Plot p : plots) if (!p.planted) { hasFallow = true; break; }
        if (sim.dayNumber() >= 30 && (hasFallow || plots.size() < 4) && sim.rng.chance(0.10)) {
            if (seedStock > 0 || sim.island.resource(Types.Resource.FRUIT) >= 5) {
                // v2.0 Phase 2a: farming has a home ground now — new
                // plots are Valley terraces, so planting waits until
                // the Valley is discovered. The check sits AFTER the
                // chance roll on purpose: the world-RNG draw count is
                // unchanged, discovered or not.
                if (sim.island.isDiscovered(Types.Place.VALLEY)) plantPlot(sim);
            }
        }
        for (Plot plot : plots) {
            if (!plot.planted) {
                // v1.7 fix: fallow restored 5 fertility a day, so a
                // harvest's 25 was gone in five days and soil never
                // really depleted — a plot replanted ten days after
                // harvest was back at full fertility. 2 a day means a
                // rested plot recovers over weeks, and a plot worked
                // without rest slides down over a few years.
                plot.fertility = Body.clamp(plot.fertility + 2, 0, 100);
                continue;
            }
            // v1.7: crops can fail — blight in the wet, scorch in a hot
            // dry year. A failed crop costs its seed and 10 fertility,
            // and the plot goes fallow. New roll, dedicated stream.
            if (maybeCropFails(sim, plot)) continue;
            // v1.7 fix: growth was a flat 1.0 a day whatever the soil,
            // so tired soil grew just as fast as rich soil and only the
            // yield noticed. Tired soil now grows slower too.
            double growth = 0.5 + 0.7 * (plot.fertility / 100.0);
            if (sim.island.rainMmPerHour > 0.5) growth += 0.5;
            if (sim.island.tempC > 30) growth -= 0.3;
            // v2.0 Phase 2a: growth follows the season (the existing
            // fruit multiplier — wet grows, dry stalls) and tending:
            // a plot tended in the last 2 days grows a quarter faster.
            growth *= Seasons.fruitMultiplier(sim);
            if (recentlyTended(sim, plot)) growth *= 1.25;
            plot.growth = Body.clamp(plot.growth + growth, 0, 100);
            // v2.0 Phase 2a: the harvest season — a crop planted in
            // one season is harvested in a later one. A fully grown
            // plot in its planting season waits, ripe, for the turn.
            if (plot.growth >= 100 && Seasons.seasonIndex(sim) != plot.plantSeason) harvestPlot(sim, plot);
        }
    }

    /** Daily crop-failure chance for one planted plot, as a
     *  probability. Staged entry (also used by the probe). Base blight
     *  0.2%/day, worse in heat and in a dry year — so failures cluster
     *  in bad years, which is what makes a famine year possible.
     *  v2.0 Phase 2a: tending matters — a plot tended in the last 2
     *  days fails half as often, a plot untended for over a week fails
     *  twice as often. The roll itself stays on livelihoodRng, one
     *  chance() call per plot per day, exactly as before. */
    public static double cropFailureChance(Sim sim, Plot plot) {
        double p = 0.002;
        if (sim.island.tempC > 32) p += 0.006;
        if (Macro.rainMultiplier(sim) < 0.7) p += 0.006;
        if (recentlyTended(sim, plot)) p *= 0.5;
        else if (longUntended(sim, plot)) p *= 2.0;
        return p;
    }

    /** Daily crop-failure roll for one planted plot. True when the crop
     *  failed (the plot is fallow again). Base blight 0.2%/day, worse
     *  in heat and in a dry year — so failures cluster in bad years,
     *  which is what makes a famine year possible. */
    private boolean maybeCropFails(Sim sim, Plot plot) {
        double p = cropFailureChance(sim, plot);
        if (!sim.livelihoodRng.chance(p)) return false;
        plot.planted = false;
        plot.growth = 0;
        plot.fertility = Body.clamp(plot.fertility - 10, 0, 100);
        cropFailures++;
        sim.log(sim.elapsedMinutes, EventLog.FOOD, -1, Phrasing.pick(sim,
                "The " + plot.crop + " plot failed — the plants yellowed and died standing. The seed is gone with it.",
                "Blight took the " + plot.crop + " plot. There is nothing to harvest, and the soil is poorer for it.",
                "The " + plot.crop + " withered in the ground. Nobody knows quite why; the plot goes back to fallow."));
        return true;
    }

    /** Staged entry (also used by the probe): plant a plot now. Reuses
     *  a fallow plot when there is one, else opens a new plot. */
    public void plantPlot(Sim sim) {
        Plot plot = null;
        for (Plot p : plots) {
            if (!p.planted) { plot = p; break; }
        }
        if (plot == null) {
            plot = new Plot();
            plot.id = nextPlotId++;
            plots.add(plot);
        }
        String[] crops = {"yam", "taro", "fruit"};
        plot.crop = crops[sim.rng.nextInt(crops.length)];
        plot.planted = true;
        plot.plantedMinute = sim.elapsedMinutes;
        plot.growth = 0;
        // v2.0 Phase 2a: the Valley terrace — soil quality derived
        // from the Soil model, and the planting season recorded, so
        // the harvest waits for a later season.
        plot.quality = terraceQuality(plot.id);
        plot.plantSeason = Seasons.seasonIndex(sim);
        plot.lastTendedMinute = -1;
        plot.tendedDays = 0;
        if (seedStock > 0) seedStock--;
        else sim.island.addResource(Types.Resource.FRUIT, -5);
        sim.log(sim.elapsedMinutes, EventLog.FOOD, -1, Phrasing.pick(sim,
                "A new plot is planted with " + plot.crop + " — rows in the dark soil behind the camp, watered from the stream.",
                "They planted " + plot.crop + " in the clearing today, and marked the rows with sticks so nobody walks on them."));
    }

    /** Staged entry (also used by the probe): harvest a grown plot. */
    public void harvestPlot(Sim sim, Plot plot) {
        // v2.0 Phase 2a: the terrace's soil quality is in the yield —
        // Valley ground (quality ~85) yields about a third more than
        // the old flat 8 at full fertility. The harvest is still the
        // same FRUIT store item with the same 14-day expiry, so the
        // existing L1 preserving paths (drying, cave caching) take it
        // exactly as they take any other harvest.
        double yield = 8 * (plot.fertility / 100.0) * (0.5 + plot.quality / 100.0);
        yield = Math.max(2, yield);
        plot.planted = false;
        plot.growth = 0;
        plot.fertility = Body.clamp(plot.fertility - 25, 0, 100);
        plot.lastHarvestMinute = sim.elapsedMinutes;
        harvests++;
        mealsHarvested += yield;
        harvestThisYear += yield;
        // Seed saving: part of every harvest is kept back to plant with.
        seedStock += 2;
        FoodItem food = new FoodItem(Types.FoodKind.FRUIT, yield,
                sim.elapsedMinutes + 14L * Sim.DAY_MINUTES);
        sim.island.foodStores.add(food);
        sim.log(sim.elapsedMinutes, EventLog.FOOD, -1, Phrasing.pick(sim,
                "The " + plot.crop + " plot is harvested — " + (int) yield + " meals, and seed kept back for planting. The soil is tired now; it needs a rest.",
                "Harvest day: " + (int) yield + " meals off the " + plot.crop + " plot. Two handfuls of seed go back in the pouch for next time."));
    }

    // ------------------------------------------------------------ tending (v2.0 Phase 2a)

    /** Sim minute of the last tending log line (throttle). */
    public long lastTendLogMinute = -100000;
    /** Tending sessions given in all (diagnostic). */
    public int tendSessions;

    /** Day-tag: every log line this system writes in 2a is wrapped in
     *  dayTag(sim, text), appending " (Day N)" — the FoodPreserving
     *  pattern. Sim.log passes every line through
     *  Phrasing.varyIfUsed, which draws from the shared aliveRng
     *  whenever a normalised sentence repeats; a daily line with a
     *  small variant bank repeats within a week, and each repeat costs
     *  a draw. The tag plus the distinguishing numbers in the text
     *  (terrace, yield, meals) makes each line unique by construction,
     *  so varyIfUsed never draws. */
    private static String dayTag(Sim sim, String text) {
        return text + " (Day " + (sim.dayNumber() + 1) + ")";
    }

    /** True when any planted plot needs tending (last tended more than
     *  2 days ago, or never). Read by Agent's work-options block.
     *  (v2.0 Phase 2a.) */
    public static boolean needsTending(Sim sim) {
        for (Plot plot : sim.livelihood.plots) {
            if (plot.planted && !recentlyTended(sim, plot)) return true;
        }
        return false;
    }

    /** The planted plot most in need of tending (oldest last-tended
     *  first), or null. (v2.0 Phase 2a.) */
    public static Plot neediestPlot(Sim sim) {
        Plot best = null;
        for (Plot plot : sim.livelihood.plots) {
            if (!plot.planted) continue;
            if (best == null || plot.lastTendedMinute < best.lastTendedMinute) best = plot;
        }
        return best;
    }

    /** Staged entry (also used by the probe and by
     *  {@code Agent.resolveTendFarm}): one tending session on one
     *  plot. Weeding, watering, propping the plants up: +8 growth,
     *  the tended clock reset, and a little plant knowledge practised.
     *  No chance roll — tending always helps a little. (v2.0 Phase 2a.) */
    public void tendPlot(Sim sim, Person tender, Plot plot) {
        if (plot == null || !plot.planted) return;
        plot.lastTendedMinute = sim.elapsedMinutes;
        plot.tendedDays++;
        tendSessions++;
        plot.growth = Body.clamp(plot.growth + 8, 0, 100);
        if (tender != null) {
            tender.practice(Types.Skill.PLANT_KNOWLEDGE, 0.2, sim.elapsedMinutes);
        }
        long now = sim.elapsedMinutes;
        if (tender != null && now - lastTendLogMinute > 3 * Sim.DAY_MINUTES) {
            lastTendLogMinute = now;
            sim.log(now, EventLog.FOOD, tender.id, dayTag(sim, Phrasing.pickLog(sim, sim.valleyRng,
                    tender.firstName + " spent the morning tending terrace " + plot.id + " in the valley — weeding the " + plot.crop + ", watering the rows.",
                    tender.firstName + " worked terrace " + plot.id + " today, propping up the " + plot.crop + " and clearing the weeds around it.",
                    "Terrace " + plot.id + " got tended today — " + tender.firstName + " weeded the " + plot.crop + " and watered it from the stream.")));
        }
    }

    /** Lines for the Valley place page: one per terrace, with soil
     *  quality, crop, growth, season planted, and tending. Pure
     *  function of state — no RNG. (v2.0 Phase 2a.) */
    public List<String> valleyCodexLines(Sim sim) {
        List<String> out = new ArrayList<>();
        if (plots.isEmpty()) {
            out.add("No terraces are planted yet. The Valley's slopes are good ground — soil "
                    + (int) sim.soil.quality(Types.Place.VALLEY) + " out of 100 — waiting for someone to work them.");
            return out;
        }
        for (Plot plot : plots) {
            StringBuilder sb = new StringBuilder();
            sb.append("Terrace ").append(plot.id).append(": soil ").append((int) plot.quality).append(" out of 100");
            if (plot.planted) {
                sb.append(" — ").append(plot.crop).append(", growing ").append((int) plot.growth).append("%");
                if (plot.plantSeason >= 0) {
                    sb.append(", planted in ").append(seasonWord(plot.plantSeason)).append(", harvested in a later season");
                }
                if (recentlyTended(sim, plot)) sb.append(", tended recently");
                else if (plot.tendedDays > 0) sb.append(", last tended ").append(plot.tendedDays).append(plot.tendedDays == 1 ? " time" : " times").append(" — it needs tending");
                else sb.append(", never tended yet");
                sb.append(".");
            } else {
                sb.append(" — fallow, soil ").append((int) plot.fertility).append("%");
                if (plot.lastHarvestMinute >= 0) sb.append(", last harvested day ").append(plot.lastHarvestMinute / Sim.DAY_MINUTES + 1);
                sb.append(".");
            }
            out.add(sb.toString());
        }
        out.add("Harvested so far: " + (int) mealsHarvested + " meals in " + harvests
                + " harvests. " + cropFailures + " crops failed. Seed kept: " + seedStock + ".");
        return out;
    }

    /** Plain season word for a season index. (v2.0 Phase 2a.) */
    public static String seasonWord(int seasonIndex) {
        switch (seasonIndex) {
            case 0: return "the wet season";
            case 1: return "the hot season";
            case 2: return "the dry season";
            case 3: return "the storm season";
            default: return "an earlier season";
        }
    }


    // ------------------------------------------------------------ kept animals

    private void maybeTamePig(Sim sim) {
        if (sim.smallWorld.pigs.isEmpty()) return;
        if (petPigs.size() >= 2) return;
        if (!sim.rng.chance(0.05)) return;
        // A pet is a pig someone NAMED — pick a named pig, not a random
        // one (with a dozen pigs and one name, a random pick is unnamed
        // eleven times in twelve, and taming would almost never fire).
        SmallWorld.Pig pig = null;
        for (SmallWorld.Pig q : sim.smallWorld.pigs) {
            if (q != null && q.name != null && !q.name.isEmpty() && !petPigs.contains(q.name)) { pig = q; break; }
        }
        if (pig == null) return;
        Person tamer = null;
        for (Person p : sim.people) {
            if (p.alive && p.ageYears >= 10) {
                // v1.7.4 sleep coherence: prefer an awake tamer — they
                // are named in the line. Fallback below keeps the
                // taming when everyone sleeps.
                if (tamer == null) tamer = p;
                if (p.activity != Types.Activity.SLEEP) { tamer = p; break; }
            }
        }
        petPigs.add(pig.name);
        petOwnerIds.add(tamer == null ? -1 : tamer.id);
        petsTamed++;
        if (tamer != null) tamer.mind.hope = Mind.clamp(tamer.mind.hope + 2);
        String feeder = tamer == null ? "Someone" : tamer.firstName;
        sim.log(sim.elapsedMinutes, EventLog.SOCIAL, tamer == null ? -1 : tamer.id, Phrasing.pick(sim,
                pig.name + " the pig has decided to stay. " + feeder + " feeds it scraps, and the pig follows people around now. Nobody is allowed to eat " + pig.name + ".",
                pig.name + " is a pet now, not a pig for the pot — fed from the stores when there is food to spare, and sleeping by the fire."));
    }

    /** Daily pet care: a pet eats half a meal from the stores, but only
     *  when the camp holds more than two meals per person alive — a real
     *  surplus, not just the next meal. The one-meal gate cost a
     *  marginal seed seven starvations in its last two weeks (see the
     *  class doc); the two-meal gate keeps the pets fed most weeks
     *  while the camp keeps its cushion. A fed pet lifts its owner's
     *  hope, mood and courage a little, and more when the owner is
     *  struggling. A pet that is gone from the pig list has vanished —
     *  the camp notices, and its owner grieves it. (v1.7 fix: the draft
     *  fed the pet once, at taming, and took a whole meal — see the
     *  class doc.) */
    private void tickPets(Sim sim) {
        if (petPigs.isEmpty()) return;
        for (int i = petPigs.size() - 1; i >= 0; i--) {
            String name = petPigs.get(i);
            int ownerId = i < petOwnerIds.size() ? petOwnerIds.get(i) : -1;
            SmallWorld.Pig pig = null;
            for (SmallWorld.Pig q : sim.smallWorld.pigs) {
                if (q != null && name.equals(q.name)) { pig = q; break; }
            }
            if (pig == null) {
                petPigs.remove(i);
                if (i < petOwnerIds.size()) petOwnerIds.remove(i);
                petsLost++;
                Person owner = sim.getPerson(ownerId);
                if (owner != null && owner.alive) {
                    owner.mind.grief = Mind.clamp(owner.mind.grief + 5);
                    owner.mind.hope = Mind.clamp(owner.mind.hope - 3);
                }
                String ownerName = owner == null ? "Someone" : owner.firstName;
                // v1.7.4 sleep coherence: the owner cannot look for the
                // pig while asleep — the grief above still lands, but
                // the announcement waits for a day they are awake (the
                // pet is already gone from the lists, so the line is
                // simply lost if they sleep through it).
                if (owner == null || owner.activity != Types.Activity.SLEEP) {
                    sim.log(sim.elapsedMinutes, EventLog.SOCIAL, ownerId, Phrasing.pick(sim,
                            name + " the pig is gone. " + ownerName + " looked for " + name + " all day — nobody knows where the pig went.",
                            name + " has vanished. The pet pig is not in the pen, not by the fire, not anywhere " + ownerName + " looked.",
                            "The camp noticed " + name + " was missing today. A pet pig does not just wander off, and " + ownerName + " is taking it hard."));
                }
                continue;
            }
            if (sim.island.totalMeals(sim.elapsedMinutes) <= 2 * sim.aliveCount()) continue;
            if (!feedPet(sim)) continue;
            petMealsFed++;
            Person owner = sim.getPerson(ownerId);
            if (owner == null || !owner.alive) continue;
            owner.mind.hope = Mind.clamp(owner.mind.hope + 0.5);
            owner.mind.mood = Mind.clamp(owner.mind.mood + 1);
            owner.mind.stress = Mind.clamp(owner.mind.stress - 1);
            if (owner.mind.willToLive < 50 || owner.mind.grief > 40) {
                owner.mind.willToLive = Mind.clamp(owner.mind.willToLive + 0.5);
                petComforts++;
            }
        }
    }

    /** Take half a meal from the stores for a pet, in place (the item
     *  stays in the stores with half a meal less). False when nothing
     *  suitable is stored. */
    private boolean feedPet(Sim sim) {
        for (FoodItem f : sim.island.foodStores) {
            if (f.isSpoiled(sim.elapsedMinutes) || f.meals < 0.5) continue;
            if (f.kind == Types.FoodKind.SALVAGE_WATER) continue;
            f.meals -= 0.5;
            if (f.meals <= 0) sim.island.foodStores.remove(f);
            return true;
        }
        return false;
    }

    /** Owner id of a pet pig, or -1. */
    public int petOwner(String name) {
        for (int i = 0; i < petPigs.size(); i++) {
            if (petPigs.get(i).equals(name)) {
                return i < petOwnerIds.size() ? petOwnerIds.get(i) : -1;
            }
        }
        return -1;
    }

    /** Names of the pets owned by one person. */
    public List<String> petsOf(Person p) {
        List<String> out = new ArrayList<>();
        if (p == null) return out;
        for (int i = 0; i < petPigs.size(); i++) {
            int ownerId = i < petOwnerIds.size() ? petOwnerIds.get(i) : -1;
            if (ownerId == p.id) out.add(petPigs.get(i));
        }
        return out;
    }

    // ------------------------------------------------------------ person page

    /** Lines for a person's page (empty when nothing applies). */
    public String summary(Sim sim, Person p) {
        if (sim == null || p == null) return "";
        StringBuilder sb = new StringBuilder();
        if (bestTierReached >= Tier.BONE.ordinal()) {
            sb.append("The camp makes ").append(Tier.values()[bestTierReached].name().toLowerCase()).append(" tools now. ");
        }
        for (String pet : petsOf(p)) {
            sb.append(pet).append(" the pig follows ").append(p.firstName)
                    .append(" around — a pet, fed from the stores when there is food to spare, and never for the pot. ");
        }
        return sb.toString().trim();
    }

    /** Front-page line about the living the camp makes (empty when nothing yet). */
    public String frontLine(Sim sim) {
        StringBuilder sb = new StringBuilder();
        int planted = 0;
        for (Plot plot : plots) if (plot.planted) planted++;
        if (!plots.isEmpty()) {
            sb.append(plots.size()).append(plots.size() == 1 ? " farm plot" : " farm plots");
            if (planted > 0) sb.append(" (").append(planted).append(" growing)");
            sb.append(", ").append(seedStock).append(" seed kept. ");
        }
        if (kilnsBuilt > 0) sb.append("Kiln built, ").append(pots).append(" pots. ");
        if (soap > 0) sb.append("Soap: ").append(soap).append(". ");
        if (candles > 0) sb.append("Candles: ").append(candles).append(". ");
        if (metalScrap > 0) sb.append("Wreck metal: ").append(metalScrap).append(" pieces. ");
        if (obsidianStock > 0) sb.append("Obsidian: ").append(obsidianStock).append(obsidianStock == 1 ? " piece" : " pieces").append(". ");
        if (reedsStock > 0) sb.append("Reeds in store: ").append(reedsStock).append(". ");
        if (famineYears > 0) sb.append(famineYears).append(famineYears == 1 ? " famine year" : " famine years").append(" so far. ");
        if (!petPigs.isEmpty()) sb.append("Pet pigs: ").append(String.join(", ", petPigs)).append(". ");
        return sb.toString().trim();
    }

    /**
     * Camp-page lines for the "Making a living" section: tools by tier,
     * kiln and pots, crafts, farm plots, pets. Pure function of state —
     * no RNG, so the UI may call it whenever it renders. Counts only,
     * no metric units (the UI renders gallons where water is named).
     */
    public List<String> campLines(Sim sim) {
        List<String> out = new ArrayList<>();
        boolean anything = kilnsBuilt > 0 || !plots.isEmpty() || !petPigs.isEmpty()
                || potsFired > 0 || ropesMade > 0 || clothMade > 0 || soapMade > 0
                || candlesMade > 0 || leatherMade > 0 || bestTierReached > 0 || metalFound > 0
                || obsidianFound > 0 || mealsPotted > 0 || thatchMade > 0 || reedsGathered > 0;
        if (!anything) {
            out.add("Nothing made yet — no kiln, no plots, no pets. The camp still lives hand to mouth.");
            return out;
        }
        String tierName = Tier.values()[bestTierReached].name().toLowerCase();
        out.add("Best tools: " + tierName + ". Made so far — " + toolsByTierStone + " stone, "
                + toolsByTierBone + " bone, " + toolsByTierShell + " shell, " + toolsByTierMetal
                + " metal, " + toolsByTierObsidian + " obsidian. Wreck metal in store: " + metalScrap
                + " pieces. Obsidian in store: " + obsidianStock + " pieces.");
        if (kilnsBuilt > 0) {
            out.add("Kiln built. " + potsFired + " pots fired, " + pots + " in store — the pots catch rain.");
        } else {
            out.add("No kiln yet.");
        }
        if (storagePots > 0 || mealsPotted > 0 || storagePotsFired > 0) {
            out.add("Storage pots: " + storagePots + " in store (" + storagePotsFired + " fired, " + (int) mealsPotted + " meals sealed in pots so far).");
        }
        if (reedsStock > 0 || reedsGathered > 0) {
            out.add("Reeds in store: " + reedsStock + ".");
        }
        if (thatchMade > 0) {
            out.add("Thatch woven: " + thatchMade + " roof" + (thatchMade == 1 ? "" : "s") + " — the thatched shelters shed the rain.");
        }
        out.add("Rope made: " + ropesMade + ". Cloth woven: " + clothMade + ". Soap: " + soap
                + " bars in store (" + soapMade + " made). Candles: " + candles + " in store ("
                + candlesMade + " made, " + candlesBurned + " burned). Leather: " + leatherMade + " pieces.");
        if (!plots.isEmpty()) {
            int planted = 0;
            for (Plot plot : plots) if (plot.planted) planted++;
            out.add(plots.size() + " farm plots (" + planted + " growing). Seed kept: " + seedStock
                    + ". Harvested so far: " + (int) mealsHarvested + " meals in " + harvests
                    + " harvests. " + cropFailures + " crops failed. " + famineYears
                    + (famineYears == 1 ? " famine year" : " famine years") + " so far.");
            for (Plot plot : plots) {
                if (plot.planted) {
                    // v2.0 Phase 2a: the terrace — soil quality, season
                    // planted, tending state — rides on the plot line.
                    String tend = recentlyTended(sim, plot) ? ", tended recently"
                            : plot.tendedDays > 0 ? ", needs tending" : ", never tended";
                    out.add("Terrace " + plot.id + ": " + plot.crop + ", growing " + (int) plot.growth
                            + "%, soil " + (int) plot.fertility + "%, terrace soil " + (int) plot.quality + "%"
                            + (plot.plantSeason >= 0 ? ", planted in " + seasonWord(plot.plantSeason) : "")
                            + tend + ".");
                } else {
                    out.add("Terrace " + plot.id + ": fallow, soil " + (int) plot.fertility + "%"
                            + ", terrace soil " + (int) plot.quality + "%"
                            + (plot.lastHarvestMinute >= 0 ? ", last harvested day "
                            + (plot.lastHarvestMinute / Sim.DAY_MINUTES + 1) : "") + ".");
                }
            }
        } else {
            out.add("No farm plots yet.");
        }
        if (!petPigs.isEmpty()) {
            for (String pet : petPigs) {
                Person owner = sim.getPerson(petOwner(pet));
                out.add("Pet: " + pet + " the pig"
                        + (owner == null ? "" : ", " + owner.firstName + "'s pig")
                        + " — fed from the stores when there is food to spare, never for the pot.");
            }
            out.add(petMealsFed + " pet meals fed."
                    + (petsLost > 0 ? " " + petsLost + " pet(s) lost." : ""));
        } else {
            out.add("No pets yet.");
        }
        return out;
    }

    // ------------------------------------------------------------ persistence

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        m.put("boneAvailable", boneAvailable);
        m.put("shellAvailable", shellAvailable);
        m.put("lastMeatMinute", lastMeatMinute);
        m.put("metalScrap", metalScrap);
        m.put("bestTierReached", bestTierReached);
        m.put("toolsStone", toolsByTierStone);
        m.put("toolsBone", toolsByTierBone);
        m.put("toolsShell", toolsByTierShell);
        m.put("toolsMetal", toolsByTierMetal);
        m.put("metalFound", metalFound);
        // v2.0 Phase 2c.
        m.put("obsidianStock", obsidianStock);
        m.put("obsidianFound", obsidianFound);
        m.put("toolsObsidian", toolsByTierObsidian);
        m.put("storagePots", storagePots);
        m.put("storagePotsFired", storagePotsFired);
        m.put("mealsPotted", mealsPotted);
        m.put("lastPotLogMinute", lastPotLogMinute);
        m.put("thatchProgress", thatchProgress);
        m.put("thatchMade", thatchMade);
        m.put("reedsStock", reedsStock);
        m.put("reedsGathered", reedsGathered);
        m.put("pots", pots);
        m.put("waterCaughtLitres", waterCaughtLitres);
        m.put("ropesMade", ropesMade);
        m.put("clothMade", clothMade);
        m.put("ropeProgress", ropeProgress);
        m.put("clothProgress", clothProgress);
        m.put("toolInProgress", toolInProgress);
        m.put("toolSessions", toolSessions);
        m.put("fatStock", fatStock);
        m.put("soap", soap);
        m.put("candles", candles);
        m.put("candlesBurned", candlesBurned);
        m.put("leatherMade", leatherMade);
        m.put("kilnsBuilt", kilnsBuilt);
        m.put("potsFired", potsFired);
        m.put("soapMade", soapMade);
        m.put("candlesMade", candlesMade);
        m.put("weavingEvents", weavingEvents);
        List<Object> pl = new ArrayList<>();
        for (Plot p : plots) pl.add(p.toJson());
        m.put("plots", pl);
        m.put("nextPlotId", nextPlotId);
        m.put("seedStock", seedStock);
        m.put("harvestThisYear", harvestThisYear);
        m.put("harvestYear", harvestYear);
        m.put("famineYears", famineYears);
        m.put("cropFailures", cropFailures);
        m.put("harvests", harvests);
        m.put("mealsHarvested", mealsHarvested);
        // v2.0 Phase 2a tending.
        m.put("lastTendLogMinute", lastTendLogMinute);
        m.put("tendSessions", tendSessions);
        List<Object> pets = new ArrayList<>(petPigs);
        m.put("petPigs", pets);
        List<Object> owners = new ArrayList<>();
        for (Integer id : petOwnerIds) owners.add(id);
        m.put("petOwnerIds", owners);
        m.put("petsTamed", petsTamed);
        m.put("petMealsFed", petMealsFed);
        m.put("petsLost", petsLost);
        m.put("petComforts", petComforts);
        return m;
    }

    public void fromJson(Map<String, Object> m) {
        boneAvailable = Json.bool(m, "boneAvailable", false);
        shellAvailable = Json.bool(m, "shellAvailable", false);
        lastMeatMinute = Json.lng(m, "lastMeatMinute", -1);
        metalScrap = Json.integer(m, "metalScrap", 0);
        bestTierReached = Json.integer(m, "bestTierReached", 0);
        toolsByTierStone = Json.integer(m, "toolsStone", 0);
        toolsByTierBone = Json.integer(m, "toolsBone", 0);
        toolsByTierShell = Json.integer(m, "toolsShell", 0);
        toolsByTierMetal = Json.integer(m, "toolsMetal", 0);
        metalFound = Json.integer(m, "metalFound", 0);
        // v2.0 Phase 2c (absent = no obsidian, no storage pots, no thatch).
        obsidianStock = Json.integer(m, "obsidianStock", 0);
        obsidianFound = Json.integer(m, "obsidianFound", 0);
        toolsByTierObsidian = Json.integer(m, "toolsObsidian", 0);
        storagePots = Json.integer(m, "storagePots", 0);
        storagePotsFired = Json.integer(m, "storagePotsFired", 0);
        mealsPotted = Json.num(m, "mealsPotted", 0);
        lastPotLogMinute = Json.lng(m, "lastPotLogMinute", -100000);
        thatchProgress = Json.integer(m, "thatchProgress", 0);
        thatchMade = Json.integer(m, "thatchMade", 0);
        reedsStock = Json.integer(m, "reedsStock", 0);
        reedsGathered = Json.integer(m, "reedsGathered", 0);
        pots = Json.integer(m, "pots", 0);
        waterCaughtLitres = Json.num(m, "waterCaughtLitres", 0);
        ropesMade = Json.integer(m, "ropesMade", 0);
        clothMade = Json.integer(m, "clothMade", 0);
        ropeProgress = Json.integer(m, "ropeProgress", 0);
        clothProgress = Json.integer(m, "clothProgress", 0);
        toolInProgress = Json.str(m, "toolInProgress", null);
        toolSessions = Json.integer(m, "toolSessions", 0);
        fatStock = Json.integer(m, "fatStock", 0);
        soap = Json.integer(m, "soap", 0);
        candles = Json.integer(m, "candles", 0);
        candlesBurned = Json.integer(m, "candlesBurned", 0);
        leatherMade = Json.integer(m, "leatherMade", 0);
        kilnsBuilt = Json.integer(m, "kilnsBuilt", 0);
        potsFired = Json.integer(m, "potsFired", 0);
        soapMade = Json.integer(m, "soapMade", 0);
        candlesMade = Json.integer(m, "candlesMade", 0);
        weavingEvents = Json.integer(m, "weavingEvents", 0);
        plots.clear();
        for (Object o : Json.list(m, "plots")) {
            if (o instanceof Map) plots.add(Plot.fromJson((Map<String, Object>) o));
        }
        nextPlotId = Json.integer(m, "nextPlotId", 1);
        seedStock = Json.integer(m, "seedStock", 0);
        harvestThisYear = Json.num(m, "harvestThisYear", 0);
        harvestYear = Json.integer(m, "harvestYear", -1);
        famineYears = Json.integer(m, "famineYears", 0);
        cropFailures = Json.integer(m, "cropFailures", 0);
        harvests = Json.integer(m, "harvests", 0);
        mealsHarvested = Json.num(m, "mealsHarvested", 0);
        // v2.0 Phase 2a tending (absent = never tended, no log throttle).
        lastTendLogMinute = Json.lng(m, "lastTendLogMinute", -100000);
        tendSessions = Json.integer(m, "tendSessions", 0);
        petPigs.clear();
        for (Object o : Json.list(m, "petPigs")) {
            if (o instanceof String) petPigs.add((String) o);
        }
        petOwnerIds.clear();
        for (Object o : Json.list(m, "petOwnerIds")) {
            if (o instanceof Number) petOwnerIds.add(((Number) o).intValue());
        }
        // v1.6.2 saves have pets but no owners — pad with -1.
        while (petOwnerIds.size() < petPigs.size()) petOwnerIds.add(-1);
        petsTamed = Json.integer(m, "petsTamed", 0);
        petMealsFed = Json.integer(m, "petMealsFed", 0);
        petsLost = Json.integer(m, "petsLost", 0);
        petComforts = Json.integer(m, "petComforts", 0);
    }
}
