package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Insects as living things — populations with behaviour (v1.5: gap M1).
 *
 * <p>Before v1.5 {@code Wildlife.INSECTS} was one number, 10,000, with
 * logistic regrowth only: no bites, no swarms, no disease role. The
 * audit is explicit — do NOT build 10,000 ant objects — so this class
 * simulates insect <i>populations</i> with behaviour:
 *
 * <ul>
 *   <li><b>per-place populations</b> — the jungle hums, the beach is
 *       thinner, the cave is nearly still. Each place has its own
 *       count, growing logistically toward its own cap;</li>
 *   <li><b>swarm density</b> — density rises after rain and in the wet
 *       season, falls in the dry season and in a storm (the rain knocks
 *       them down, the wet days after breed them);</li>
 *   <li><b>bite pressure</b> — anyone in a dense place, at night
 *       without shelter, gets bitten: itchy BITE conditions, broken
 *       sleep, and a real chance of a fever carried in
 *       ({@link Disease.Kind#INSECT}) — the insects' disease role,
 *       fed through the Disease system, not duplicated here;</li>
 *   <li><b>protection</b> — covered skin (see
 *       {@link Clothing#insectProtection(Person)}) and a lit fire both
 *       keep the bites down.</li>
 * </ul>
 *
 * <p>This class owns the biting: the old bite pass in
 * {@code Disease.insectHourly} is retired (see the hook in
 * {@code Disease.tickHourly}) so a person is bitten once, by this
 * system. {@code Island.wildlife[INSECTS]} stays the island total the
 * UI reads. All randomness flows through {@code sim.rng}; all state
 * persists in JSON with tolerant defaults.
 */
public final class Insects {

    /** Cap per place (individuals). The jungle is where insects live. */
    public static double capFor(Types.Place place) {
        switch (place) {
            case JUNGLE: return 6000;
            case BEACH: return 1500;
            case STREAM: return 900;
            case SPRING: return 300;
            case CAVE: return 400;
            case HILLTOP: return 200;
            case CLIFFS: return 100;
            case MANGROVE: return 3500; // brackish lagoon — mosquito ground
            case DEEP_JUNGLE: return 6000; // as thick as the jungle
            case VALLEY: return 800;
            case OLD_SETTLEMENT: return 600;
            case FALLS: return 700;
            case CRATER: return 100; // hot rock, almost nothing lives there
            case FAR_BEACH: return 1200;
            case SIGNAL_POINT: return 150;
            case SWAMP: return 4500; // the worst mosquito ground on the island
            case BAMBOO_GROVE: return 1500;
            case IRONWOOD_STAND: return 2500;
            case LAKE: return 1200;
            case HIGH_PEAK: return 60;
            default: return 500; // COVE
        }
    }

    /** Insect population per place, indexed by Place ordinal. */
    public final double[] byPlace = new double[Types.Place.values().length];
    /** Sim minute each person was last bitten (by person id, for the
     *  log throttle). Kept small: only cast ids are stored. */
    public final Map<Integer, Long> lastBiteMinute = new HashMap<>();

    public Insects() {
        byPlace[Types.Place.JUNGLE.ordinal()] = 5500;
        byPlace[Types.Place.BEACH.ordinal()] = 1200;
        byPlace[Types.Place.STREAM.ordinal()] = 700;
        byPlace[Types.Place.SPRING.ordinal()] = 250;
        byPlace[Types.Place.CAVE.ordinal()] = 300;
        byPlace[Types.Place.HILLTOP.ordinal()] = 150;
        byPlace[Types.Place.CLIFFS.ordinal()] = 80;
        byPlace[Types.Place.COVE.ordinal()] = 400;
        // v2.0 Phase 1: new places start at the same fraction of cap the
        // old places do (near cap, like the jungle) so their insect
        // density — and therefore place danger — reads honestly from day 1.
        byPlace[Types.Place.MANGROVE.ordinal()] = 3000;
        byPlace[Types.Place.DEEP_JUNGLE.ordinal()] = 5000;
        byPlace[Types.Place.VALLEY.ordinal()] = 700;
        byPlace[Types.Place.OLD_SETTLEMENT.ordinal()] = 500;
        byPlace[Types.Place.FALLS.ordinal()] = 600;
        byPlace[Types.Place.CRATER.ordinal()] = 80;
        byPlace[Types.Place.FAR_BEACH.ordinal()] = 1000;
        byPlace[Types.Place.SIGNAL_POINT.ordinal()] = 120;
        byPlace[Types.Place.SWAMP.ordinal()] = 4000;
        byPlace[Types.Place.BAMBOO_GROVE.ordinal()] = 1200;
        byPlace[Types.Place.IRONWOOD_STAND.ordinal()] = 2000;
        byPlace[Types.Place.LAKE.ordinal()] = 1000;
        byPlace[Types.Place.HIGH_PEAK.ordinal()] = 40;
    }

    /** Total insects on the island. */
    public double total() {
        double sum = 0;
        for (double v : byPlace) sum += v;
        return sum;
    }

    /** Swarm density at a place, 0..1: population over cap, swelled by
     *  wet weather and the wet season, knocked down by a storm. */
    public double density(Sim sim, Types.Place place) {
        double d = byPlace[place.ordinal()] / capFor(place);
        if (sim.island.storm) d *= 0.4;
        else if (sim.island.rainMmPerHour > 2) d *= 0.7; // rain pins them down
        else if (sim.water.dryDays < 2) d *= 1.2; // wet days after rain breed them
        d *= Seasons.seasonIndex(sim) == 0 ? 1.3 : Seasons.seasonIndex(sim) == 2 ? 0.6 : 1.0;
        return Body.clamp(d, 0, 1.5);
    }

    /** Bite pressure on a person right now, 0..1 per hour: density at
     *  their place, worse at night, worse without shelter, eased by
     *  covered skin and a lit fire. Kept low — bites are the constant
     *  background of island life, not a daily fever wave: the old
     *  bite pass this replaces ran at 0.002/hour, and a much higher
     *  rate seeds illnesses faster than a new camp can absorb them. */
    public double bitePressure(Sim sim, Person p) {
        double pressure = density(sim, p.location) * 0.008;
        if (sim.isNight()) pressure *= 1.6;
        if (!sim.island.hasShelter()) pressure *= 1.4;
        if (sim.island.fireLit && p.location == Types.Place.BEACH) pressure *= 0.6; // smoke keeps them off
        pressure *= 1 - Clothing.insectProtection(p) / 100.0 * 0.8;
        return Body.clamp(pressure, 0, 0.12);
    }

    /** Plain words for the insects at a place, for the place page. */
    public String densityWords(Sim sim, Types.Place place) {
        double d = density(sim, place);
        if (d < 0.2) return "few insects";
        if (d < 0.5) return "insects about";
        if (d < 0.9) return "thick with insects";
        return "a cloud of insects";
    }

    // ------------------------------------------------------------ hourly hook

    /** One sim-hour: bite anyone exposed, and let the log say so (at
     *  most once a day per person). Called from {@code Sim.hourly()}.
     *  A bite is a BITE condition, a little lost sleep at night, and a
     *  dose of insect-borne fever through the Disease system. */
    public void tickHourly(Sim sim) {
        long now = sim.elapsedMinutes;
        for (Person p : sim.people) {
            if (!p.alive || p.ageYears == 0) continue;
            double pressure = bitePressure(sim, p);
            if (pressure <= 0) continue;
            if (!sim.rng.chance(pressure)) continue;
            // The bite itself.
            BodyPart part = sim.rng.chance(0.5) ? BodyPart.HAND_LEFT : BodyPart.HAND_RIGHT;
            BodyCondition existing = p.body.getCondition(Types.ConditionType.BITE);
            if (existing == null) {
                p.body.addCondition(new BodyCondition(Types.ConditionType.BITE, part, 15,
                        now, "insect bites"));
            } else {
                existing.severity = Math.min(60, existing.severity + 5);
            }
            if (sim.isNight()) p.body.sleep = Body.clamp(p.body.sleep - 2, 0, 100);
            Long last = lastBiteMinute.get(p.id);
            if (last == null || now - last > Sim.DAY_MINUTES) {
                lastBiteMinute.put(p.id, now);
                sim.log(now, EventLog.HEALTH, p.id, Maturity.var(sim,
                        p.firstName + " was bitten half a dozen times by insects in the night.",
                        p.firstName + " is covered in itchy bites. The insects found " + Phrasing.obj(p) + ".",
                        p.firstName + " spent the night swatting at insects and woke up bitten all over.",
                        p.firstName + " woke up with new bites all over " + Phrasing.poss(p) + " arms. The insects had a feast.",
                        p.firstName + " has angry red bites from the night. The insects are relentless."));
            }
            // The disease role: bites can carry a fever (wet season worse).
            double dose = 0.25 * Seasons.diseaseMultiplier(sim);
            sim.disease.expose(sim, p, Disease.Kind.INSECT, "insect bites", dose);
        }
    }

    // ------------------------------------------------------------ daily hook

    /** One sim-day: populations regrow logistically toward their caps
     *  — wet season fast, dry season slow — and the island total is
     *  mirrored back. Called from {@code Sim.daily()}. */
    public void tickDaily(Sim sim) {
        double growth = Seasons.seasonIndex(sim) == 0 ? 0.08
                : Seasons.seasonIndex(sim) == 2 ? 0.02 : 0.05;
        for (Types.Place place : Types.Place.values()) {
            int i = place.ordinal();
            double cap = capFor(place);
            double pop = byPlace[i];
            byPlace[i] = Math.min(cap, pop + pop * growth * (1 - pop / cap) + cap * 0.005);
        }
        sim.island.wildlife[Types.Wildlife.INSECTS.ordinal()] = total();
    }

    /** One line for the island page. */
    public String summary(Sim sim) {
        return "Insects: " + (int) total() + " — the jungle is " + densityWords(sim, Types.Place.JUNGLE) + ".";
    }

    // ------------------------------------------------------------- persistence

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        List<Object> pops = new ArrayList<>();
        for (double v : byPlace) pops.add(v);
        m.put("byPlace", pops);
        Map<String, Object> bites = new HashMap<>();
        for (Map.Entry<Integer, Long> e : lastBiteMinute.entrySet()) {
            bites.put(String.valueOf(e.getKey()), e.getValue());
        }
        m.put("lastBiteMinute", bites);
        return m;
    }

    public void fromJson(Map<String, Object> m) {
        List<Object> pops = Json.list(m, "byPlace");
        for (int i = 0; i < byPlace.length && i < pops.size(); i++) {
            if (pops.get(i) instanceof Number) byPlace[i] = ((Number) pops.get(i)).doubleValue();
        }
        lastBiteMinute.clear();
        for (Map.Entry<String, Object> e : Json.obj(m, "lastBiteMinute").entrySet()) {
            try {
                if (e.getValue() instanceof Number) {
                    lastBiteMinute.put(Integer.parseInt(e.getKey()), ((Number) e.getValue()).longValue());
                }
            } catch (Exception ignored) {
                // A bad bite entry is dropped, not fatal.
            }
        }
    }
}
