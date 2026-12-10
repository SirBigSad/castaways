package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Decomposition — graves, corpses, scavengers (v1.5: gap I8).
 *
 * <p>Before v1.5 burial was log lines only: no grave as a place or
 * state, no corpse, no decomposition timer, no scavengers, no disease
 * risk from a body near camp. The dead vanished the moment the log
 * line was written. Now:
 *
 * <ul>
 *   <li><b>grave sites</b> — every death leaves a grave at the place
 *       the person died (see {@link Sim#die()}), with a name the living
 *       remember;</li>
 *   <li><b>decomposition stages</b> — FRESH (first days), ROTTING
 *       (the dangerous weeks), SKELETON, SETTLED (part of the ground).
 *       The stage advances daily;</li>
 *   <li><b>contamination radius</b> — a rotting grave near camp
 *       sickens anyone spending time at that place
 *       ({@link #graveContamination(Types.Place)}), feeding the
 *       {@link Disease} system with CORPSE exposures — the grave
 *       ground is a real disease route, not just a smell;</li>
 *   <li><b>scavengers</b> — birds and crabs visit a fresh grave, and
 *       the log says so; the grave also feeds the soil
 *       ({@link Soil}) once it has settled.</li>
 * </ul>
 *
 * <p>This class owns graves; {@link Disease} owns the corpses list it
 * already had (its own corpse route keeps running — the two routes
 * agree on place and timing, and {@code Disease.expose} dedupes a
 * person already carrying the kind). All randomness flows through
 * {@code sim.rng}; all state persists in JSON with tolerant defaults.
 */
public final class Decomposition {

    /** Decomposition stages. */
    public enum Stage {
        FRESH, ROTTING, SKELETON, SETTLED
    }

    /** One grave. */
    public static final class Grave {
        public int personId;
        public Types.Place place;
        public long deathMinute;
        /** Stage, derived from age — but stored so a loaded save keeps
         *  the stage it had. */
        public Stage stage;
        /** Has the scavenger visit been logged for this grave? */
        public boolean scavengersNoted;

        public Grave(int personId, Types.Place place, long deathMinute) {
            this.personId = personId;
            this.place = place;
            this.deathMinute = deathMinute;
            this.stage = Stage.FRESH;
        }

        public Map<String, Object> toJson() {
            Map<String, Object> m = new HashMap<>();
            m.put("personId", personId);
            m.put("place", place.name());
            m.put("deathMinute", deathMinute);
            m.put("stage", stage.name());
            m.put("scavengersNoted", scavengersNoted);
            return m;
        }

        public static Grave fromJson(Map<String, Object> m) {
            Types.Place p;
            try {
                p = Types.Place.valueOf(Json.str(m, "place", "BEACH"));
            } catch (IllegalArgumentException e) {
                p = Types.Place.BEACH;
            }
            Grave g = new Grave(Json.integer(m, "personId", -1), p, Json.lng(m, "deathMinute", 0));
            try {
                g.stage = Stage.valueOf(Json.str(m, "stage", "FRESH"));
            } catch (IllegalArgumentException e) {
                g.stage = Stage.FRESH;
            }
            g.scavengersNoted = Json.bool(m, "scavengersNoted", false);
            return g;
        }
    }

    public final List<Grave> graves = new ArrayList<>();
    /** Diagnostic: corpse exposures caused by grave ground. */
    public int graveExposures;

    /** Stage for a grave of a given age in days. */
    public static Stage stageForAgeDays(long ageDays) {
        if (ageDays < 3) return Stage.FRESH;
        if (ageDays < 21) return Stage.ROTTING;
        if (ageDays < 90) return Stage.SKELETON;
        return Stage.SETTLED;
    }

    /** Contamination 0..100 at a place from rotting graves there. A
     *  fresh grave is worst in its second week; a settled grave is
     *  just ground. */
    public double graveContamination(Sim sim, Types.Place place) {
        double worst = 0;
        for (Grave g : graves) {
            if (g.place != place) continue;
            long ageDays = (sim.elapsedMinutes - g.deathMinute) / Sim.DAY_MINUTES;
            double c;
            switch (stageForAgeDays(ageDays)) {
                case FRESH: c = 40; break;
                case ROTTING: c = 85; break;
                case SKELETON: c = 25; break;
                default: c = 0; break;
            }
            if (c > worst) worst = c;
        }
        return worst;
    }

    /** Is there a rotting grave at this place right now? */
    public boolean hasRottingGrave(Sim sim, Types.Place place) {
        return graveContamination(sim, place) >= 40;
    }

    /** Plain words for a grave, for the memorial page. */
    public static String graveDescription(Sim sim, Grave g) {
        Person p = sim.getPerson(g.personId);
        String name = p == null ? "someone" : p.firstName;
        switch (g.stage) {
            case FRESH: return "The fresh grave of " + name + ", the earth still dark.";
            case ROTTING: return "The grave of " + name + ". The ground smells, and the flies are thick over it.";
            case SKELETON: return "The grave of " + name + ", sunk and quiet now.";
            default: return "The grave of " + name + ", settled into the ground. Grass grows over it.";
        }
    }

    // ------------------------------------------------------------ death hook

    /** Called from {@link Sim#die()}: the dead get a grave where they
     *  died. */
    public void noteDeath(Sim sim, Person p) {
        for (Grave g : graves) {
            if (g.personId == p.id) return;
        }
        graves.add(new Grave(p.id, p.location, sim.elapsedMinutes));
    }

    // ------------------------------------------------------------ hourly hook

    /** One sim-hour: anyone spending time at a place with a rotting
     *  grave can catch something from the ground. Called from
     *  {@code Sim.hourly()}. */
    public void tickHourly(Sim sim) {
        for (Grave g : graves) {
            if (g.stage != Stage.ROTTING) continue;
            for (Person p : sim.people) {
                if (!p.alive || p.ageYears == 0) continue;
                if (p.location != g.place) continue;
                double dose = 0.4 * Seasons.diseaseMultiplier(sim);
                if (sim.rng.chance(0.004 * dose)) {
                    graveExposures++;
                    sim.disease.expose(sim, p, Disease.Kind.CORPSE,
                            "the grave ground near camp", dose);
                }
            }
        }
    }

    // ------------------------------------------------------------ daily hook

    /** One sim-day: stages advance, scavengers visit fresh graves, and
     *  settled graves feed the soil. Called from {@code Sim.daily()}. */
    public void tickDaily(Sim sim) {
        long now = sim.elapsedMinutes;
        for (Grave g : graves) {
            long ageDays = (now - g.deathMinute) / Sim.DAY_MINUTES;
            Stage next = stageForAgeDays(ageDays);
            if (next != g.stage) {
                g.stage = next;
                if (next == Stage.SETTLED) {
                    // A settled grave is part of the ground now — it
                    // feeds the soil at that place (v1.5 M4/L2).
                    sim.soil.addCompost(sim, g.place, 5);
                    sim.log(now, EventLog.DAILY, g.personId,
                            "Grass grows over the grave now. The ground there is soft and dark.");
                }
            }
            if (!g.scavengersNoted && g.stage == Stage.FRESH && ageDays >= 1) {
                g.scavengersNoted = true;
                Person p = sim.getPerson(g.personId);
                String name = p == null ? "the dead" : p.firstName;
                sim.log(now, EventLog.DAILY, g.personId, Maturity.var(sim,
                        "Birds and crabs have found the grave. Someone chases them off.",
                        "The scavengers have found " + name + "'s grave and pile stones on it to keep the animals out.",
                        "Crabs pick at the fresh grave in the night. In the morning they cover it deeper."));
            }
        }
    }

    /** Graves at a place, for the place page. */
    public List<Grave> gravesAt(Types.Place place) {
        List<Grave> out = new ArrayList<>();
        for (Grave g : graves) if (g.place == place) out.add(g);
        return out;
    }

    // ------------------------------------------------------------- persistence

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        List<Object> gs = new ArrayList<>();
        for (Grave g : graves) gs.add(g.toJson());
        m.put("graves", gs);
        m.put("graveExposures", graveExposures);
        return m;
    }

    public void fromJson(Map<String, Object> m) {
        graves.clear();
        for (Object o : Json.list(m, "graves")) {
            if (o instanceof Map) graves.add(Grave.fromJson((Map<String, Object>) o));
        }
        graveExposures = Json.integer(m, "graveExposures", 0);
    }
}
