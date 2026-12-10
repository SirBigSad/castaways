package com.castaway.sim.engine;

import java.util.HashMap;
import java.util.Map;

/**
 * Sanitation and bodily functions (v1.5: gap H5).
 *
 * <p>Before v1.5 the camp had no latrine, no waste, and no sanitation
 * concept at all — {@code BodyPart.BLADDER} was an enum entry only, and
 * the disease model had no faecal-oral route. Now the camp produces
 * waste, and what they do with it matters:
 *
 * <ul>
 *   <li>without a latrine, waste builds up around camp and
 *       <b>camp contamination</b> rises; with one, waste goes into the
 *       pit and the camp stays clean;</li>
 *   <li>a latrine <b>fills</b> over a few weeks of use, and when it is
 *       full it stops helping — someone has to dig a new pit further
 *       from camp;</li>
 *   <li>heavy rain washes loose waste toward the stream, fouling it
 *       (see {@link WaterModel});</li>
 *   <li>contamination feeds the disease model: a fouled camp makes
 *       grave-ground sickness likelier and nudges stream contamination
 *       up, so sanitation is where the group stays healthy or gets
 *       sick.</li>
 * </ul>
 *
 * <p>Plain language throughout, never crude for its own sake: the log
 * talks about the camp smelling, the pit being full, and people digging
 * a new one — the way people actually would. All randomness flows
 * through {@code sim.rng}; all state persists in JSON with tolerant
 * defaults (v1.4.0 saves load with no latrine and a clean camp).
 */
public final class Sanitation {

    /** Is there a working latrine pit right now? */
    public boolean hasLatrine = false;
    /** Sim minute the current latrine was dug (-1 if none). */
    public long latrineBuiltMinute = -1;
    /** How full the pit is, 0..100. Full means dig a new one. */
    public double latrineFill = 0;
    /** Loose waste around camp, 0..100. */
    public double wasteLevel = 0;
    /** Overall camp contamination, 0..100 — what the disease model reads. */
    public double campContamination = 0;
    /** Sim minute of the last smell/contamination log line. */
    public long lastLogMinute = -100000;
    /** Diagnostic: latrines ever dug. */
    public int latrinesDug = 0;

    /** One sim-hour: waste accumulates, rain washes it toward the
     *  stream, a full pit stops working. */
    public void tickHourly(Sim sim) {
        int alive = sim.aliveCount();
        if (alive == 0) return;
        long now = sim.elapsedMinutes;
        if (hasLatrine) {
            latrineFill = Body.clamp(latrineFill + alive * 0.02, 0, 100);
            wasteLevel = Body.clamp(wasteLevel + alive * 0.002, 0, 100);
            if (latrineFill >= 100) {
                hasLatrine = false;
                latrineFill = 0;
                sim.log(now, EventLog.SHELTER, -1,
                        "The latrine pit is full. They will need to dig a new one, further from camp.");
            }
        } else {
            wasteLevel = Body.clamp(wasteLevel + alive * 0.03, 0, 100);
        }
        // Heavy rain washes loose waste toward the stream.
        double rain = sim.island.rainMmPerHour;
        if (rain > 2 && wasteLevel > 0) {
            double washed = Math.min(wasteLevel, rain * 0.15);
            wasteLevel -= washed;
            sim.water.contamination[WaterModel.Source.STREAM.ordinal()] = Body.clamp(
                    sim.water.contamination[WaterModel.Source.STREAM.ordinal()] + washed * 0.05, 0, 100);
        }
        campContamination = Body.clamp(wasteLevel * 0.8 + (hasLatrine ? 0 : 10), 0, 100);
        // The reader should be able to smell the problem coming.
        if (campContamination > 60 && now - lastLogMinute > Sim.DAY_MINUTES) {
            lastLogMinute = now;
            sim.log(now, EventLog.SHELTER, -1,
                    "The camp smells foul. Waste is piling up too close to where everyone sleeps and eats.");
        } else if (campContamination > 35 && now - lastLogMinute > Sim.DAY_MINUTES) {
            lastLogMinute = now;
            sim.log(now, EventLog.SHELTER, -1,
                    "The ground around camp is getting foul. Someone ought to dig a proper latrine, away from the water.");
        }
    }

    /** One sim-day: waste breaks down a little on its own. */
    public void tickDaily(Sim sim) {
        wasteLevel = Body.clamp(wasteLevel - 2, 0, 100);
    }

    /** Dig a latrine pit (called from Agent.resolveDigLatrine). */
    public void digLatrine(Sim sim, Person digger) {
        hasLatrine = true;
        latrineBuiltMinute = sim.elapsedMinutes;
        latrineFill = 0;
        latrinesDug++;
        sim.log(sim.elapsedMinutes, EventLog.SHELTER, digger.id,
                digger.firstName + " dug a latrine pit away from camp, downwind and well clear of the stream.");
    }

    /** Plain words for the camp's sanitation, for the island page. */
    public String summary() {
        if (hasLatrine) {
            return "Latrine in use (" + (int) latrineFill + "% full). Camp is "
                    + (campContamination < 20 ? "clean." : "getting dirty.");
        }
        return "No latrine. Camp contamination " + (int) campContamination + "/100.";
    }

    // ------------------------------------------------------------- persistence

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        m.put("hasLatrine", hasLatrine);
        m.put("latrineBuiltMinute", latrineBuiltMinute);
        m.put("latrineFill", latrineFill);
        m.put("wasteLevel", wasteLevel);
        m.put("campContamination", campContamination);
        m.put("lastLogMinute", lastLogMinute);
        m.put("latrinesDug", latrinesDug);
        return m;
    }

    public void fromJson(Map<String, Object> m) {
        hasLatrine = Json.bool(m, "hasLatrine", false);
        latrineBuiltMinute = Json.lng(m, "latrineBuiltMinute", -1);
        latrineFill = Json.num(m, "latrineFill", 0);
        wasteLevel = Json.num(m, "wasteLevel", 0);
        campContamination = Json.num(m, "campContamination", 0);
        lastLogMinute = Json.lng(m, "lastLogMinute", -100000);
        latrinesDug = Json.integer(m, "latrinesDug", 0);
    }
}
