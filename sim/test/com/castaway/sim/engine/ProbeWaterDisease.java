package com.castaway.sim.engine;

/**
 * v1.5 water &amp; disease probe (NOT shipped in the APK — lives in
 * sim/test/). Proves, with numbers, that the eight water/disease gaps
 * are real:
 *
 * <ul>
 *   <li>(A) H22: rain fills a collector over a storm, and the stream
 *       flow rises with it;</li>
 *   <li>(B) I4: stream flow drops across a dry spell, and the five
 *       static resources (stone, clay, herbs, fibre, fresh water)
 *       replenish instead of only ever running down;</li>
 *   <li>(C) M5: the spring is safe and the stream after rain is not —
 *       drinking risks differ by source — and cooking boils stored
 *       water into safe boiled water;</li>
 *   <li>(D) M2+H15: an illness introduced by bad water manifests days
 *       later with its source named, and spreads to a second person
 *       sharing the shelter;</li>
 *   <li>(E) H5: a latrine keeps camp contamination down where no
 *       latrine lets it climb, and a full pit stops working;</li>
 *   <li>(F) H6: a filthy person washes in the stream by choice and
 *       hygiene rises;</li>
 *   <li>(G) M6: a fish spoils in stages — fresh, turning, mouldy,
 *       rotten — faster in the sun than in cool shade;</li>
 *   <li>(H) save compatibility: a world with the new systems
 *       round-trips through JSON, and a v1.4.0-style save without the
 *       new keys loads with sensible defaults;</li>
 *   <li>(I) a live 30-day run across three seeds: the systems fire on
 *       their own, with the log lines to prove it.</li>
 * </ul>
 *
 * <p>Run: {@code java -cp <classes>:<test-classes>
 * com.castaway.sim.engine.ProbeWaterDisease}
 */
public final class ProbeWaterDisease {

    public static void main(String[] args) throws Exception {
        partA_rainCollector();
        partB_drySpellAndReplenishment();
        partC_waterQualityAndBoiling();
        partD_badWaterToContagion();
        partE_latrine();
        partF_washing();
        partG_spoilageStages();
        partH_saveCompat();
        partI_liveThirtyDays();
        System.out.println("\nPROBE DONE");
    }

    // ------------------------------------------------------- (A) rain fills

    private static void partA_rainCollector() {
        System.out.println("=== (A) H22 rain fills a collector — seed 20261127 ===");
        Sim sim = Sim.create(20261127L, 1795737600000L);
        sim.island.structures.add(new Structure(Types.StructureType.WATER_COLLECTOR,
                Types.Place.BEACH, 0, "a rain collector of leaves and bark"));
        double flow0 = sim.water.streamFlow;
        double table0 = sim.water.waterTable;
        // A 24-hour storm at 12 mm/h, hour by hour.
        for (int h = 0; h < 24; h++) {
            sim.island.rainMmPerHour = 12;
            sim.water.tickHourly(sim);
        }
        System.out.println("Stored rainwater after a 24h storm at 12 mm/h: "
                + String.format("%.1f", sim.water.storedRainLitres(sim)) + " L (cap "
                + (int) WaterModel.RAIN_STORE_CAP_LITRES + " L)");
        System.out.println("Rain collected in total: "
                + String.format("%.1f", sim.water.rainCollectedTotal) + " L");
        System.out.println("Stream flow " + (int) flow0 + " -> " + (int) sim.water.streamFlow
                + " L/day | water table " + (int) table0 + " -> " + (int) sim.water.waterTable);
        // No collector, same storm: nothing is stored.
        Sim sim2 = Sim.create(20261127L, 1795737600000L);
        for (int h = 0; h < 24; h++) {
            sim2.island.rainMmPerHour = 12;
            sim2.water.tickHourly(sim2);
        }
        System.out.println("Same storm, no collector: stored rainwater = "
                + String.format("%.1f", sim2.water.storedRainLitres(sim2)) + " L");
    }

    // ------------------------------------------- (B) dry spell + replenish

    private static void partB_drySpellAndReplenishment() {
        System.out.println("=== (B) I4 dry spell starves the stream; static resources replenish ===");
        Sim sim = Sim.create(20261127L, 1795737600000L);
        // Drain the five static resources to near zero first.
        sim.island.resources[Types.Resource.STONE.ordinal()] = 2;
        sim.island.resources[Types.Resource.CLAY.ordinal()] = 1;
        sim.island.resources[Types.Resource.HERBS.ordinal()] = 3;
        sim.island.resources[Types.Resource.FIBRE.ordinal()] = 2;
        double flow0 = sim.water.streamFlow;
        for (int d = 0; d < 12; d++) {
            sim.water.rainTodayMm = 0; // not a drop of rain
            sim.water.tickDaily(sim);
            if (d == 4 || d == 9 || d == 11) {
                System.out.println("Day " + (d + 1) + " of drought: stream flow "
                        + (int) sim.water.streamFlow + " L/day, dry days " + sim.water.dryDays);
            }
        }
        System.out.println("Stream flow after 12 dry days: " + (int) flow0 + " -> "
                + (int) sim.water.streamFlow + " L/day ("
                + (int) (100.0 * sim.water.streamFlow / flow0) + "% of the start)");
        System.out.println("Collect yield at that flow: " + sim.water.collectYield(sim)
                + " L/trip (was 2.0 L), success x" + sim.water.collectChance(sim));
        System.out.println("After 12 days: stone "
                + String.format("%.1f", sim.island.resource(Types.Resource.STONE))
                + " | clay " + String.format("%.1f", sim.island.resource(Types.Resource.CLAY))
                + " | herbs " + String.format("%.1f", sim.island.resource(Types.Resource.HERBS))
                + " | fibre " + String.format("%.1f", sim.island.resource(Types.Resource.FIBRE))
                + " (all started at 1-3)");
    }

    // ----------------------------------------- (C) quality, spring, boiling

    private static void partC_waterQualityAndBoiling() {
        System.out.println("=== (C) M5 water quality per source + boiling ===");
        Sim sim = Sim.create(20261127L, 1795737600000L);
        System.out.println("Drink risk, raw: spring " + sim.water.drinkRisk(WaterModel.Source.SPRING)
                + " | rain " + sim.water.drinkRisk(WaterModel.Source.RAIN)
                + " | stream " + String.format("%.3f", sim.water.drinkRisk(WaterModel.Source.STREAM))
                + " | standing " + sim.water.drinkRisk(WaterModel.Source.STANDING));
        // Heavy rain muddies the stream.
        for (int h = 0; h < 12; h++) {
            sim.island.rainMmPerHour = 15;
            sim.water.tickHourly(sim);
        }
        System.out.println("After 12h of heavy rain: stream quality "
                + (int) sim.water.quality[WaterModel.Source.STREAM.ordinal()]
                + " (" + sim.water.qualityLabel(WaterModel.Source.STREAM) + ")"
                + " | drink risk " + String.format("%.3f", sim.water.drinkRisk(WaterModel.Source.STREAM))
                + " | spring still " + (int) sim.water.quality[WaterModel.Source.SPRING.ordinal()]
                + " (" + sim.water.qualityLabel(WaterModel.Source.SPRING) + ")");
        // Boiling: raw stream water in the stores becomes safe when
        // someone cooks over the fire. Give the camp raw fish (so a cook
        // is on the menu) and raw stream water, then run days until a
        // cook boils it — at most five days.
        FoodItem raw = new FoodItem(Types.FoodKind.SALVAGE_WATER, 0, Long.MAX_VALUE);
        raw.litres = 3;
        raw.source = "stream";
        sim.island.foodStores.add(raw);
        sim.island.fireLit = true;
        sim.island.fireFuel = 90;
        int daysWaited = 0;
        boolean boiledSeen = false;
        for (int d = 0; d < 5 && !boiledSeen; d++) {
            FoodItem fish = new FoodItem(Types.FoodKind.FISH_RAW, 2, sim.elapsedMinutes + 1440);
            sim.island.foodStores.add(fish);
            sim.advance(Sim.DAY_MINUTES);
            daysWaited++;
            for (FoodItem f : sim.island.foodStores) {
                if (f.kind == Types.FoodKind.SALVAGE_WATER && f.boiled) boiledSeen = true;
            }
        }
        int boiled = 0;
        double boiledLitres = 0;
        for (FoodItem f : sim.island.foodStores) {
            if (f.kind == Types.FoodKind.SALVAGE_WATER && f.boiled) {
                boiled++;
                boiledLitres += f.litres;
            }
        }
        System.out.println("Stored raw stream water boiled over the fire: " + boiled
                + " boiled item(s), " + String.format("%.1f", boiledLitres)
                + " L safe to drink (seen after " + daysWaited + " day(s) of cooking)");
        System.out.println("Drinking it now returns source: " + sim.drinkStoredWater(0.5));
    }

    // -------------------------------------------- (D) bad water -> contagion

    private static void partD_badWaterToContagion() {
        System.out.println("=== (D) M2+H15 bad water -> fever -> second person ===");
        Sim sim = Sim.create(20261127L, 1795737600000L);
        Person frank = sim.getPerson(0);
        Person maya = sim.getPerson(1);
        // Frank drinks bad water: force the infection so the chain is
        // deterministic, then watch it incubate and manifest.
        Disease.Infection inf = sim.disease.infect(sim, frank, Disease.Kind.BAD_WATER,
                "the stream water after the rain");
        System.out.println("Frank exposed at minute " + inf.exposedMinute
                + "; onset at minute " + inf.onsetMinute + " ("
                + ((inf.onsetMinute - inf.exposedMinute) / 1440) + " days later)");
        // Keep them together at the beach, in a shelter, at night — the
        // contagion conditions — until well past onset.
        sim.island.structures.add(new Structure(Types.StructureType.SHELTER,
                Types.Place.BEACH, 0, "a shelter"));
        for (Person p : sim.people) p.location = Types.Place.BEACH;
        int onsetDay = -1;
        int secondCaseDay = -1;
        for (int d = 0; d < 20 && secondCaseDay < 0; d++) {
            sim.advance(Sim.DAY_MINUTES);
            if (onsetDay < 0 && frank.body.hasCondition(Types.ConditionType.ILLNESS)) {
                onsetDay = d + 1;
                System.out.println("Frank manifestly ill on day " + onsetDay + ": "
                        + frank.worstConditionText() + " — note: \""
                        + frank.body.getCondition(Types.ConditionType.ILLNESS).note + "\"");
            }
            for (Person p : sim.people) {
                if (p.id != frank.id && sim.disease.hasActive(p, Disease.Kind.FEVER)) {
                    secondCaseDay = d + 1;
                    System.out.println("Second case on day " + secondCaseDay + ": "
                            + p.firstName + " caught the fever (contagions so far: "
                            + sim.disease.contagions + ")");
                    break;
                }
            }
        }
        System.out.println("Disease counters after the run: exposures " + sim.disease.exposures
                + " | infections " + sim.disease.infections + " | contagions " + sim.disease.contagions
                + " | recoveries " + sim.disease.recoveries);
        System.out.println("Log lines naming the source:");
        for (EventLog.Entry e : sim.log.entries()) {
            if (e.category.equals(EventLog.HEALTH) && e.text.contains("stream water")) {
                System.out.println("  day " + (e.minute / 1440 + 1) + ": " + e.text);
            }
        }
    }

    // ------------------------------------------------------- (E) latrine

    private static void partE_latrine() {
        System.out.println("=== (E) H5 latrine keeps the camp clean ===");
        Sim noLatrine = Sim.create(20261127L, 1795737600000L);
        Sim withLatrine = Sim.create(20261127L, 1795737600000L);
        withLatrine.sanitation.digLatrine(withLatrine, withLatrine.getPerson(5));
        for (int h = 0; h < 10 * 24; h++) {
            noLatrine.island.rainMmPerHour = 0;
            withLatrine.island.rainMmPerHour = 0;
            noLatrine.sanitation.tickHourly(noLatrine);
            withLatrine.sanitation.tickHourly(withLatrine);
        }
        System.out.println("After 10 days, no latrine: waste "
                + (int) noLatrine.sanitation.wasteLevel + " | camp contamination "
                + (int) noLatrine.sanitation.campContamination);
        System.out.println("After 10 days, with latrine: waste "
                + (int) withLatrine.sanitation.wasteLevel + " | camp contamination "
                + (int) withLatrine.sanitation.campContamination
                + " | latrine " + (int) withLatrine.sanitation.latrineFill + "% full");
        // A pit fills: 40 days of use.
        Sim full = Sim.create(20261127L, 1795737600000L);
        full.sanitation.digLatrine(full, full.getPerson(5));
        for (int h = 0; h < 40 * 24; h++) {
            full.island.rainMmPerHour = 0;
            full.sanitation.tickHourly(full);
            if (!full.sanitation.hasLatrine) break;
        }
        System.out.println("A latrine fills after ~"
                + (full.sanitation.latrinesDug) + " pit(s) dug; working latrine now: "
                + full.sanitation.hasLatrine + " (a full pit stops helping until a new one is dug)");
    }

    // ------------------------------------------------------- (F) washing

    private static void partF_washing() {
        System.out.println("=== (F) H6 washing in the stream, by choice ===");
        Sim sim = Sim.create(20261127L, 1795737600000L);
        Person daniel = sim.getPerson(5);
        // Make Daniel filthy, fed, watered, rested and content, at 08:00
        // on day 1, with everyone on good terms (no arguments to pre-empt).
        daniel.body.hygiene = 10;
        daniel.body.thirst = 95;
        daniel.body.hunger = 95;
        daniel.body.sleep = 95;
        daniel.body.warmth = 85;
        daniel.body.energy = 95;
        daniel.body.shelter = 90;
        daniel.body.social = 80;
        daniel.body.comfort = 80;
        for (Person p : sim.people) {
            for (Person q : sim.people) p.affinity.put(q.id, 50.0);
            p.mind.willToLive = 85;
        }
        double before = daniel.body.hygiene;
        sim.advance(40); // decide + 30 minutes of washing
        System.out.println("Daniel's hygiene " + (int) before + " -> " + (int) daniel.body.hygiene
                + " after 40 minutes (activity now: " + daniel.activity + ")");
        boolean washedLogged = false;
        for (EventLog.Entry e : sim.log.entries()) {
            if (e.text.contains("washed in the stream")) washedLogged = true;
        }
        System.out.println("Washing reached the log: " + washedLogged
                + " | swimming skill now " + String.format("%.2f", daniel.skill(Types.Skill.SWIMMING)));
    }

    // ---------------------------------------------- (G) spoilage in stages

    private static void partG_spoilageStages() {
        System.out.println("=== (G) M6 a fish spoils in stages; sun vs shade ===");
        Sim sun = Sim.create(20261127L, 1795737600000L);
        Sim shade = Sim.create(20261127L, 1795737600000L);
        shade.island.structures.add(new Structure(Types.StructureType.SHELTER,
                Types.Place.BEACH, 0, "a shelter"));
        FoodItem sunFish = new FoodItem(Types.FoodKind.FISH_RAW, 2, Long.MAX_VALUE);
        FoodItem shadeFish = new FoodItem(Types.FoodKind.FISH_RAW, 2, Long.MAX_VALUE);
        sun.island.foodStores.add(sunFish);
        shade.island.foodStores.add(shadeFish);
        // Hot midday, hour by hour.
        sun.island.tempC = 33;
        shade.island.tempC = 33;
        int sunRottenAt = -1, shadeRottenAt = -1;
        for (int h = 0; h < 72; h++) {
            // Noon sun every step: keep the clock at 12:00 so the sun
            // factor stays on (moving the clock forward would cross into
            // night and cool both fish alike).
            sun.elapsedMinutes = 240;
            shade.elapsedMinutes = 240;
            sun.spoilage.tickHourly(sun);
            shade.spoilage.tickHourly(shade);
            if (sunRottenAt < 0 && sunFish.mould >= 1.0) sunRottenAt = h + 1;
            if (shadeRottenAt < 0 && shadeFish.mould >= 1.0) shadeRottenAt = h + 1;
        }
        System.out.println("Raw fish in the hot sun: rotten after " + sunRottenAt + " hours");
        System.out.println("Same fish kept in cool shade: rotten after " + shadeRottenAt + " hours");
        System.out.println("Eating risk by stage: fresh " + Spoilage.eatingRisk(sunFish)
                + " (at rotten; mid-turn is 0.05, mouldy 0.20)");
        System.out.println("Spoilage log cues written:");
        for (EventLog.Entry e : sun.log.entries()) {
            if (e.category.equals(EventLog.FOOD) && e.text.contains("stores")) {
                // Island clock time, not the raw elapsed hour (v1.8.9 clock
                // fix: elapsed 11:00 is island 19:00).
                System.out.println("  " + String.format("%02d:%02d",
                        sun.clockMinute(e.minute) / 60, sun.clockMinute(e.minute) % 60)
                        + ": " + e.text);
            }
        }
    }

    // ------------------------------------------------- (H) save compatibility

    private static void partH_saveCompat() throws Exception {
        System.out.println("=== (H) save compatibility ===");
        Sim sim = Sim.create(20261127L, 1795737600000L);
        sim.advance(5 * Sim.DAY_MINUTES);
        String json = sim.toJson();
        Sim loaded = Sim.fromJson(json);
        System.out.println("Round-trip: stream flow " + (int) sim.water.streamFlow
                + " -> " + (int) loaded.water.streamFlow
                + " | dry days " + sim.water.dryDays + " -> " + loaded.water.dryDays
                + " | rain collected " + String.format("%.1f", sim.water.rainCollectedTotal)
                + " -> " + String.format("%.1f", loaded.water.rainCollectedTotal));
        System.out.println("Round-trip: latrine " + sim.sanitation.hasLatrine
                + " -> " + loaded.sanitation.hasLatrine
                + " | waste " + (int) sim.sanitation.wasteLevel
                + " -> " + (int) loaded.sanitation.wasteLevel
                + " | disease exposures " + sim.disease.exposures
                + " -> " + loaded.disease.exposures);
        System.out.println("Round-trip: log " + sim.log.size() + " -> " + loaded.log.size()
                + " entries; people " + sim.people.size() + " -> " + loaded.people.size());
        // A v1.4.0-style save: strip the new keys and load.
        java.util.Map<String, Object> map = Json.parseObject(json);
        map.remove("water");
        map.remove("disease");
        map.remove("sanitation");
        map.remove("spoilage");
        Sim legacy = Sim.fromJsonMap(map);
        System.out.println("v1.4.0-style save (no water/disease/sanitation keys) loads cleanly: "
                + "stream flow " + (int) legacy.water.streamFlow + " (default 800)"
                + " | spring quality " + (int) legacy.water.quality[WaterModel.Source.SPRING.ordinal()]
                + " | latrine " + legacy.sanitation.hasLatrine
                + " | active infections " + legacy.disease.active.size());
        loaded.advance(Sim.DAY_MINUTES);
        System.out.println("Reloaded world keeps advancing: day " + (loaded.dayNumber() + 1)
                + ", alive " + loaded.aliveCount());
    }

    // ------------------------------------------- (I) live 30-day run

    private static void partI_liveThirtyDays() {
        System.out.println("=== (I) live 30-day run: the systems fire on their own ===");
        int[] seeds = {20261127, 7, 99};
        for (long seed : seeds) {
            Sim sim = Sim.create(seed, 1795737600000L);
            sim.advance(30 * Sim.DAY_MINUTES);
            int waterLines = 0, washLines = 0, latrineLines = 0, collectorLines = 0;
            int sickLines = 0, spoilageLines = 0;
            for (EventLog.Entry e : sim.log.entries()) {
                if (e.category.equals(EventLog.WATER)) waterLines++;
                if (e.text.contains("washed in the stream")) washLines++;
                if (e.text.contains("latrine")) latrineLines++;
                if (e.text.contains("rain collector")) collectorLines++;
                if (e.category.equals(EventLog.HEALTH)
                        && (e.text.contains("fever") || e.text.contains("sick")
                        || e.text.contains("ill"))) sickLines++;
                if (e.category.equals(EventLog.FOOD)
                        && (e.text.contains("turn") || e.text.contains("mould")
                        || e.text.contains("gone bad"))) spoilageLines++;
            }
            System.out.println("seed " + seed + ": alive " + sim.aliveCount() + "/"
                    + sim.people.size() + " | water log lines " + waterLines
                    + " | washes logged " + washLines + " | latrine lines " + latrineLines
                    + " | collector lines " + collectorLines + " | sickness lines " + sickLines
                    + " | spoilage cues " + spoilageLines);
            System.out.println("  disease: exposures " + sim.disease.exposures
                    + " | infections " + sim.disease.infections + " | contagions "
                    + sim.disease.contagions + " | recoveries " + sim.disease.recoveries
                    + " | rain collected " + String.format("%.1f", sim.water.rainCollectedTotal)
                    + " L | latrines dug " + sim.sanitation.latrinesDug
                    + " | stream flow " + (int) sim.water.streamFlow + " L/day");
        }
    }
}
