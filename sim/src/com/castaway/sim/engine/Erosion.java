package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Erosion and coastline change (v1.5: gap I7).
 *
 * <p>Before v1.5 the island's geography was fixed forever — the same 8
 * places, the same beach. A real island changes shape; storms take
 * bites out of it. Mostly this is a background force — the beach
 * narrows, the cliffs weather — but rarely it has a real consequence:
 * a cliff collapse can take a shelter with it.
 *
 * <ul>
 *   <li><b>beach width</b> (metres of sand at low tide): storms chew
 *       it away, calm weeks build it back a little;</li>
 *   <li><b>cliff stability</b> (0..100): rain and storms wear it down;
 *       below 20, a storm can collapse part of the cliff;</li>
 *   <li><b>collapse</b>: when it happens, the nearest beach shelter
 *       or lean-to is buried — destroyed outright, and the log says
 *       so plainly. If there is no shelter to take, the beach loses a
 *       chunk instead.</li>
 * </ul>
 *
 * <p>All randomness flows through {@code sim.rng}; all state persists
 * in JSON with tolerant defaults.
 */
public final class Erosion {

    /** Metres of sand at low tide. */
    public double beachWidthMetres = 40;
    /** Cliff stability, 0..100. Below 20 a storm can bring part down. */
    public double cliffStability = 80;
    /** Sim minute of the last collapse. */
    public long lastCollapseMinute = -100000;
    /** Sim minute of the last erosion log line. */
    public long lastLogMinute = -100000;
    /** Diagnostic: collapses so far. */
    public int collapses;

    /** Plain words for the coastline, for the island page. */
    public String coastlineSummary() {
        String beach = beachWidthMetres > 30 ? "a wide beach"
                : beachWidthMetres > 15 ? "a narrowing beach" : "a thin strip of sand";
        String cliff = cliffStability > 60 ? "the cliffs stand firm"
                : cliffStability > 30 ? "the cliffs are weathering"
                : "the cliffs look ready to come down";
        return beach + "; " + cliff + ".";
    }

    // ------------------------------------------------------------ daily hook

    /** One sim-day: storms erode, calm rebuilds, and a worn cliff can
     *  collapse. Called from {@code Sim.daily()}. */
    public void tickDaily(Sim sim) {
        long now = sim.elapsedMinutes;
        Island isl = sim.island;
        // Storms chew the beach; calm weather builds a little back.
        if (isl.storm) {
            beachWidthMetres = Math.max(5, beachWidthMetres - sim.rng.range(0.5, 2.0));
            cliffStability = Body.clamp(cliffStability - sim.rng.range(1, 4), 0, 100);
        } else if (isl.rainMmPerHour > 2) {
            cliffStability = Body.clamp(cliffStability - 0.5, 0, 100);
        } else {
            beachWidthMetres = Math.min(45, beachWidthMetres + 0.2);
            cliffStability = Body.clamp(cliffStability + 0.1, 0, 100);
        }
        // A worn cliff in a storm can come down.
        if (cliffStability < 20 && isl.storm && sim.rng.chance(0.08)) {
            collapse(sim);
            return;
        }
        // Say so when the beach has narrowed a lot, at most once a week.
        if (beachWidthMetres < 15 && now - lastLogMinute > 7 * Sim.DAY_MINUTES) {
            lastLogMinute = now;
            sim.log(now, EventLog.WEATHER, -1,
                    "The storms have eaten the beach down to a thin strip of sand. The sea is closer to camp than it used to be.");
        }
    }

    /** A cliff collapse: the nearest beach shelter is buried, or the
     *  beach loses a chunk. */
    private void collapse(Sim sim) {
        long now = sim.elapsedMinutes;
        collapses++;
        lastCollapseMinute = now;
        cliffStability = Body.clamp(cliffStability + 30, 0, 100); // the loose rock is gone
        beachWidthMetres = Math.max(5, beachWidthMetres - 5);
        // Find a beach shelter or lean-to to bury.
        Structure victim = null;
        for (Structure s : sim.island.structures) {
            if (s.place == Types.Place.BEACH
                    && (s.type == Types.StructureType.SHELTER || s.type == Types.StructureType.LEAN_TO)) {
                victim = s;
                break;
            }
        }
        if (victim != null) {
            sim.island.structures.remove(victim);
            sim.log(now, EventLog.SHELTER, -1, Maturity.var(sim,
                    "Part of the cliff came down in the storm — and took the shelter with it. It is buried under rock now.",
                    "A cliff collapse buried the shelter under a fall of rock. Nobody was inside. They stare at the rubble for a long time.",
                    "The cliff gave way in the night. When they looked in the morning, the shelter was gone under the rockfall."));
            for (Person p : sim.people) {
                if (p.alive) {
                    p.mind.hope = Mind.clamp(p.mind.hope - 5);
                    p.mind.morale = Mind.clamp(p.mind.morale - 5);
                    p.body.shelter = Body.clamp(p.body.shelter - 20, 0, 100);
                }
            }
        } else {
            sim.log(now, EventLog.WEATHER, -1, Maturity.var(sim,
                    "Part of the cliff came down in the storm, a roar of falling rock. The beach is narrower now.",
                    "A cliff collapse in the night. Tons of rock on the sand where the beach used to be wide."));
        }
    }

    /** One line for the front page. */
    public String summary() {
        return "Coastline: " + coastlineSummary();
    }

    // ------------------------------------------------------------- persistence

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        m.put("beachWidthMetres", beachWidthMetres);
        m.put("cliffStability", cliffStability);
        m.put("lastCollapseMinute", lastCollapseMinute);
        m.put("lastLogMinute", lastLogMinute);
        m.put("collapses", collapses);
        return m;
    }

    public void fromJson(Map<String, Object> m) {
        beachWidthMetres = Json.num(m, "beachWidthMetres", 40);
        cliffStability = Json.num(m, "cliffStability", 80);
        lastCollapseMinute = Json.lng(m, "lastCollapseMinute", -100000);
        lastLogMinute = Json.lng(m, "lastLogMinute", -100000);
        collapses = Json.integer(m, "collapses", 0);
    }
}
