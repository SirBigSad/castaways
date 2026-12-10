package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Water, for real (v1.5: gaps H22, I4, M5).
 *
 * <p>Before v1.5 the island's water was a single scalar that only went
 * down, rain never filled anything, and every drink was the same dice
 * roll. Now:
 *
 * <ul>
 *   <li>the stream has a <b>flow</b> (litres/day it can give) fed by rain
 *       and starved by drought, plus a <b>water table</b> (0..100) that
 *       rises with rain and falls in a dry spell;</li>
 *   <li>rain fills {@code WATER_COLLECTOR} structures — each collector
 *       catches about half a litre per millimetre of rain per hour,
 *       scaled by its condition — and the water lands in the stores as
 *       rain water;</li>
 *   <li>every source has its own <b>quality</b> (0..100) and
 *       <b>contamination</b>: the spring stays clean, the stream turns
 *       muddy after heavy rain, standing water stagnates, and camp waste
 *       seeps toward the stream. Contamination persists and worsens
 *       until rain flushes it or the source recovers;</li>
 *   <li>the five static resources ({@code FRESH_WATER, STONE, CLAY,
 *       HERBS, FIBRE}) replenish slowly each day instead of only ever
 *       running down.</li>
 * </ul>
 *
 * <p>Boiled water itself lives on {@link FoodItem} ({@code boiled} /
 * {@code source}); boiling happens in {@code Agent.resolveCook}. This
 * class owns the source state and the rain/flow bookkeeping. All
 * randomness flows through {@code sim.rng}; all state persists in JSON
 * with tolerant defaults, so v1.4.0 saves load as a healthy stream with
 * a clean spring.
 */
public final class WaterModel {

    /** Water sources, each with its own quality. */
    public enum Source {
        STREAM, SPRING, RAIN, STANDING
    }

    /** Litres per day the stream can currently give. */
    public double streamFlow = 800;
    /** Water table, 0..100. High after rain, low in a dry spell. */
    public double waterTable = 70;
    /** Quality per source, 0..100 (100 = clean). Indexed by Source ordinal. */
    public final double[] quality = new double[Source.values().length];
    /** Contamination per source, 0..100. Indexed by Source ordinal. */
    public final double[] contamination = new double[Source.values().length];
    /** Consecutive days with less than 1 mm of rain. */
    public int dryDays = 0;
    /** Millimetres of rain so far today (reset in tickDaily). */
    public double rainTodayMm = 0;
    /** Diagnostic: litres of rainwater ever collected. */
    public double rainCollectedTotal = 0;
    /** Sim minute of the last "stream running low / muddy" log line. */
    public long lastFlowLogMinute = -100000;
    public long lastQualityLogMinute = -100000;
    public long lastFullLogMinute = -100000;

    /** Rainwater the camp can hold at once (collectors overflow past this). */
    public static final double RAIN_STORE_CAP_LITRES = 30;

    public WaterModel() {
        quality[Source.STREAM.ordinal()] = 70;
        quality[Source.SPRING.ordinal()] = 95;
        quality[Source.RAIN.ordinal()] = 98;
        quality[Source.STANDING.ordinal()] = 30;
        contamination[Source.STREAM.ordinal()] = 10;
        contamination[Source.SPRING.ordinal()] = 2;
        contamination[Source.RAIN.ordinal()] = 0;
        contamination[Source.STANDING.ordinal()] = 60;
    }

    // ------------------------------------------------------------ hourly/daily

    /** One sim-hour: rain feeds the stream and the water table, fills the
     *  collectors, and moves every source's quality. Called from
     *  {@link Sim#hourly()} after the weather update, so the rain figure
     *  for this hour is already set. */
    public void tickHourly(Sim sim) {
        Island isl = sim.island;
        long now = sim.elapsedMinutes;
        double rain = isl.rainMmPerHour;
        rainTodayMm += rain; // mm per hour, for one hour

        // Flow: rain feeds it, it drains slowly toward the water table.
        // v1.8.12 W5 (deep gap 15): the old 0.2%/hour drain left the
        // stream at ~25-40x what the camp drinks, so the water crisis
        // could never bind — a stream that cannot run low is not a
        // stream. Rain still feeds it (6 L per mm), but without rain it
        // now falls 1%/hour toward a 20 L/day floor: a dry spell makes
        // the stream genuinely low (collecting trips come back with
        // half a litre, the "running low" line fires), while the floor
        // plus the spring keeps it a pressure, not a death sentence.
        // (Multi-year dry-season balance is a later longevity pass.)
        streamFlow = Body.clamp(streamFlow + rain * 6.0 - streamFlow * 0.01, 20, 2000);
        waterTable = Body.clamp(waterTable + rain * 0.04 - 0.015, 0, 100);

        // Rain fills the collectors (H22). A collector catches about half
        // a litre per millimetre of rain per hour, scaled by condition.
        if (rain > 0.2) {
            double collected = 0;
            for (Structure s : isl.structures) {
                if (s.type == Types.StructureType.WATER_COLLECTOR && s.condition > 0) {
                    collected += rain * 0.5 * (s.condition / 100.0);
                }
            }
            if (collected > 0) addStoredRain(sim, collected);
        }

        // Quality dynamics (M5). Heavy rain washes mud and waste into the
        // stream; otherwise it slowly clears. The spring barely moves.
        // Standing water stagnates, and rain flushes it a little.
        if (rain > 5) {
            quality[Source.STREAM.ordinal()] = Body.clamp(quality[Source.STREAM.ordinal()] - 1.0, 0, 100);
            contamination[Source.STREAM.ordinal()] = Body.clamp(contamination[Source.STREAM.ordinal()] + 2, 0, 100);
        } else {
            quality[Source.STREAM.ordinal()] += (75 - quality[Source.STREAM.ordinal()]) * 0.01;
        }
        quality[Source.SPRING.ordinal()] += (95 - quality[Source.SPRING.ordinal()]) * 0.02;
        quality[Source.STANDING.ordinal()] = Body.clamp(quality[Source.STANDING.ordinal()] - 0.1, 0, 100);
        contamination[Source.STANDING.ordinal()] = Body.clamp(contamination[Source.STANDING.ordinal()] + 0.2, 0, 100);
        if (rain > 1) {
            quality[Source.STANDING.ordinal()] = Body.clamp(quality[Source.STANDING.ordinal()] + 0.5, 0, 100);
        }
        // Camp waste seeps toward the stream (fed by Sanitation).
        if (sim.sanitation.campContamination > 50) {
            contamination[Source.STREAM.ordinal()] = Body.clamp(
                    contamination[Source.STREAM.ordinal()] + 0.05, 0, 100);
        }
        // Slow natural flushing of the stream.
        contamination[Source.STREAM.ordinal()] = Body.clamp(
                contamination[Source.STREAM.ordinal()] - 0.05, 0, 100);
        // Quality follows contamination: a fouled source reads dirty.
        quality[Source.STREAM.ordinal()] = Body.clamp(
                quality[Source.STREAM.ordinal()] - contamination[Source.STREAM.ordinal()] * 0.002
                        + (75 - quality[Source.STREAM.ordinal()]) * 0.002, 0, 100);

        // The reader should be able to learn "the stream after rain is not
        // safe": say so when it turns, at most once a day.
        if (quality[Source.STREAM.ordinal()] < 40 && now - lastQualityLogMinute > Sim.DAY_MINUTES) {
            lastQualityLogMinute = now;
            sim.log(now, EventLog.WATER, -1,
                    "The stream is running muddy after the rain. It does not look safe to drink as it is.");
        }
        if (streamFlow < 100 && now - lastFlowLogMinute > Sim.DAY_MINUTES) {
            lastFlowLogMinute = now;
            sim.log(now, EventLog.WATER, -1,
                    "The stream is running low. There is barely enough to fill a cup at a time.");
        }
    }

    /** One sim-day: drought bookkeeping and replenishment (I4). */
    public void tickDaily(Sim sim) {
        long now = sim.elapsedMinutes;
        if (rainTodayMm < 1.0) dryDays++;
        else dryDays = 0;
        rainTodayMm = 0;

        // A dry spell starves the stream (I4): five dry days in a row
        // cut the flow, ten nearly dry the bed.
        if (dryDays >= 5) streamFlow *= 0.85;
        if (dryDays >= 10) streamFlow *= 0.8;
        if (dryDays == 5) {
            sim.log(now, EventLog.WATER, -1,
                    "It has not rained properly in five days. The stream is shrinking back into its bed.");
        } else if (dryDays == 10) {
            sim.log(now, EventLog.WATER, -1,
                    "Ten days without real rain. The streambed is cracked mud in places, and the spring is all they can count on.");
        }

        // Replenishment for the five static resources (I4): stone is
        // exposed by erosion, clay settles, herbs and fibre regrow.
        // Caps keep the island from becoming a warehouse.
        Island isl = sim.island;
        isl.resources[Types.Resource.STONE.ordinal()] =
                Math.min(120, isl.resources[Types.Resource.STONE.ordinal()] + 0.3);
        isl.resources[Types.Resource.CLAY.ordinal()] =
                Math.min(80, isl.resources[Types.Resource.CLAY.ordinal()] + 0.2);
        isl.resources[Types.Resource.HERBS.ordinal()] =
                Math.min(90, isl.resources[Types.Resource.HERBS.ordinal()] + 0.6);
        isl.resources[Types.Resource.FIBRE.ordinal()] =
                Math.min(120, isl.resources[Types.Resource.FIBRE.ordinal()] + 0.8);
        // The FRESH_WATER scalar now mirrors the real flow instead of
        // being a number that only goes down.
        isl.resources[Types.Resource.FRESH_WATER.ordinal()] = streamFlow;
    }

    // ------------------------------------------------------------ collectors

    /** Add rainwater to the stores (H22), merging into the existing rain
     *  water item. Past the cap the collectors overflow and the rain
     *  runs off. */
    public void addStoredRain(Sim sim, double litres) {
        double storedRain = storedRainLitres(sim);
        double room = RAIN_STORE_CAP_LITRES - storedRain;
        if (room <= 0) {
            if (sim.elapsedMinutes - lastFullLogMinute > Sim.DAY_MINUTES) {
                lastFullLogMinute = sim.elapsedMinutes;
                sim.log(sim.elapsedMinutes, EventLog.WATER, -1,
                        "The rain collectors are full. The rest of the rain just runs off into the sand.");
            }
            return;
        }
        double add = Math.min(litres, room);
        for (FoodItem f : sim.island.foodStores) {
            if (f.kind == Types.FoodKind.SALVAGE_WATER && "rain".equals(f.source) && !f.boiled) {
                f.litres += add;
                rainCollectedTotal += add;
                return;
            }
        }
        FoodItem rain = new FoodItem(Types.FoodKind.SALVAGE_WATER, 0, Long.MAX_VALUE);
        rain.litres = add;
        rain.source = "rain";
        sim.island.foodStores.add(rain);
        rainCollectedTotal += add;
    }

    /** Litres of stored rainwater right now. */
    public double storedRainLitres(Sim sim) {
        double total = 0;
        for (FoodItem f : sim.island.foodStores) {
            if (f.kind == Types.FoodKind.SALVAGE_WATER && "rain".equals(f.source)) total += f.litres;
        }
        return total;
    }

    /** Does the camp have a working rain collector? */
    public boolean hasCollector(Sim sim) {
        for (Structure s : sim.island.structures) {
            if (s.type == Types.StructureType.WATER_COLLECTOR && s.condition > 0) return true;
        }
        return false;
    }

    // ------------------------------------------------------------ drinking

    /** Litres a COLLECT_WATER trip brings back, by how the stream is running. */
    public double collectYield(Sim sim) {
        if (streamFlow < 30) return 0.5;
        if (streamFlow < 200) return 1.0;
        return 2.0;
    }

    /** Success multiplier for a COLLECT_WATER trip, by stream flow. */
    public double collectChance(Sim sim) {
        if (streamFlow < 30) return 0.5;
        if (streamFlow < 200) return 0.8;
        return 1.0;
    }

    /** Chance (0..1) that one raw drink from a source carries sickness.
     *  Boiled water is always 0 — the caller checks that first. */
    public double drinkRisk(Source source) {
        switch (source) {
            case SPRING: return 0.01;
            case RAIN: return 0.01;
            case STREAM: return (100 - quality[Source.STREAM.ordinal()]) / 100.0 * 0.30;
            case STANDING: return 0.45;
            default: return 0.2;
        }
    }

    /** Plain words for a source's quality, for the island page. */
    public String qualityLabel(Source source) {
        double q = quality[source.ordinal()];
        if (q >= 90) return "clear and clean";
        if (q >= 65) return "drinkable";
        if (q >= 40) return "cloudy";
        return "muddy and foul";
    }

    /** One-line water summary for the island page / daily line. */
    public String summary(Sim sim) {
        return "Stream: " + qualityLabel(Source.STREAM)
                + ", flowing at " + Units.gallonsWhole(streamFlow) + "/day"
                + (streamFlow < 100 ? " — running low" : "")
                + (dryDays >= 5 ? " (" + dryDays + " dry days)" : "")
                + ". Spring: " + qualityLabel(Source.SPRING)
                + ". Stored: " + Units.gallonsWhole(sim.island.storedWaterLitres(sim.elapsedMinutes))
                + " (" + Units.gallonsWhole(storedRainLitres(sim)) + " rainwater)."
                + (hasCollector(sim) ? " A rain collector stands ready." : " No rain collector yet.");
    }

    /** Stream state in plain words, for the island page's water
     *  section (v1.8.12 W5, deep gap 15): the stored-gallons figure
     *  alone reads as a false alarm while the stream still flows, so
     *  the stream's own flow is shown next to it. */
    public String streamLine(Sim sim) {
        String line = "Flowing at " + Units.gallonsWhole(streamFlow) + "/day";
        if (streamFlow < 100) line += " — running low";
        if (dryDays >= 5) line += " (" + dryDays + " dry days)";
        return line;
    }

    // ------------------------------------------------------------- persistence

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        m.put("streamFlow", streamFlow);
        m.put("waterTable", waterTable);
        List<Object> q = new ArrayList<>();
        for (double v : quality) q.add(v);
        m.put("quality", q);
        List<Object> c = new ArrayList<>();
        for (double v : contamination) c.add(v);
        m.put("contamination", c);
        m.put("dryDays", dryDays);
        m.put("rainTodayMm", rainTodayMm);
        m.put("rainCollectedTotal", rainCollectedTotal);
        m.put("lastFlowLogMinute", lastFlowLogMinute);
        m.put("lastQualityLogMinute", lastQualityLogMinute);
        m.put("lastFullLogMinute", lastFullLogMinute);
        return m;
    }

    public void fromJson(Map<String, Object> m) {
        streamFlow = Json.num(m, "streamFlow", 800);
        waterTable = Json.num(m, "waterTable", 70);
        List<Object> q = Json.list(m, "quality");
        for (int i = 0; i < quality.length && i < q.size(); i++) {
            if (q.get(i) instanceof Number) quality[i] = ((Number) q.get(i)).doubleValue();
        }
        List<Object> c = Json.list(m, "contamination");
        for (int i = 0; i < contamination.length && i < c.size(); i++) {
            if (c.get(i) instanceof Number) contamination[i] = ((Number) c.get(i)).doubleValue();
        }
        dryDays = Json.integer(m, "dryDays", 0);
        rainTodayMm = Json.num(m, "rainTodayMm", 0);
        rainCollectedTotal = Json.num(m, "rainCollectedTotal", 0);
        lastFlowLogMinute = Json.lng(m, "lastFlowLogMinute", -100000);
        lastQualityLogMinute = Json.lng(m, "lastQualityLogMinute", -100000);
        lastFullLogMinute = Json.lng(m, "lastFullLogMinute", -100000);
    }
}
