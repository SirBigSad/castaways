package com.castaway.sim.engine;

/**
 * v2.0 "a real island" (Pedro, 2026-12-10). Until now the island's
 * sixteen places had no positions: anyone could be anywhere the next
 * minute. This gives every place a spot on a map of an island about
 * four kilometres across, and makes getting between them take time and
 * effort.
 *
 * How it works: a person's activities already include the short walk to
 * the places around camp. Geography charges only the walking BEYOND
 * that -- the first twenty minutes of any trip are free -- so the
 * jungle and the stream behave as before, while the far beach, the
 * crater or the signal point become real journeys. The extra minutes
 * are added to the start of whatever the person does next (they walk,
 * then they do it), and the walk costs energy.
 *
 * No random draws. Two small numbers are saved per person.
 */
public final class Geography {
    private Geography() {}

    /** Map position of each place in kilometres: x east, y north. Camp is on the south beach. */
    public static double[] at(Types.Place p) {
        // v2.0 "bigger island": about ten kilometres across. The places the
        // camp lives off (jungle, stream, cove) stay close; the rest of the
        // island is a real journey, and the far north is more than a
        // morning's walk each way.
        switch (p) {
            case BEACH: return new double[]{5.0, 0.6};
            case JUNGLE: return new double[]{5.2, 1.3};
            case STREAM: return new double[]{4.4, 1.3};
            case COVE: return new double[]{6.6, 0.9};
            case LAGOON: return new double[]{7.4, 1.3};
            case SPRING: return new double[]{3.8, 2.4};
            case CAVE: return new double[]{6.3, 2.6};
            case DEEP_JUNGLE: return new double[]{5.0, 2.5};
            case MANGROVE: return new double[]{1.8, 1.6};
            case HILLTOP: return new double[]{5.6, 4.2};
            case VALLEY: return new double[]{4.2, 5.0};
            case FALLS: return new double[]{3.0, 4.4};
            case CLIFFS: return new double[]{8.4, 2.8};
            case OLD_SETTLEMENT: return new double[]{7.0, 4.8};
            case CRATER: return new double[]{6.0, 6.0};
            case SIGNAL_POINT: return new double[]{9.4, 3.8};
            case FAR_BEACH: return new double[]{3.0, 7.4};
            case BIRD_ROCKS: return new double[]{5.2, 7.7};
            case BAMBOO_GROVE: return new double[]{3.2, 3.3};
            case IRONWOOD_STAND: return new double[]{7.6, 3.5};
            case SWAMP: return new double[]{2.5, 5.8};
            case LAKE: return new double[]{4.3, 6.3};
            case HIGH_PEAK: return new double[]{7.3, 5.8};
            case NORTH_REEF: return new double[]{6.8, 7.0};
            case SEA_CAVES: return new double[]{9.0, 5.0};
            case ISLET: return new double[]{0.4, 4.6};
            default: return new double[]{5.0, 0.6};
        }
    }

    /** Walking speed toward a place, km/h: open sand is fast, steep ground slow. */
    static double speed(Types.Place p) {
        switch (p) {
            case BEACH: case COVE: case FAR_BEACH: case LAGOON: case NORTH_REEF: return 4.0;
            case JUNGLE: case STREAM: case MANGROVE: case VALLEY: case BAMBOO_GROVE: case LAKE: return 3.0;
            case HILLTOP: case CLIFFS: case CRATER: case SIGNAL_POINT: case BIRD_ROCKS:
            case SWAMP: case HIGH_PEAK: case SEA_CAVES: case ISLET: return 2.0;
            default: return 2.5;
        }
    }

    /** Distance on foot between two places, km (paths wind: 1.3 x the straight line). */
    public static double km(Types.Place a, Types.Place b) {
        double[] p = at(a), q = at(b);
        return Math.hypot(p[0] - q[0], p[1] - q[1]) * 1.3;
    }

    /** Minutes to walk from one place to another, for a fit adult in daylight. */
    public static int walkMinutes(Types.Place a, Types.Place b) {
        if (a == b) return 0;
        double slow = Math.min(speed(a), speed(b));
        return (int) Math.round(km(a, b) / slow * 60);
    }

    /** Called when a person turns up somewhere new: books the walk. */
    static void moved(Sim sim, Person p, Types.Place from, Types.Place to) {
        int minutes = walkMinutes(from, to);
        if (sim.isNight()) minutes = (int) (minutes * 1.4);          // slower in the dark
        if (p.ageYears < 10 || p.ageYears > 65) minutes = (int) (minutes * 1.3);
        if (p.body.overallHealth() < 60) minutes = (int) (minutes * 1.3);
        int extra = Math.max(0, minutes - 20);                      // the short walks are already in the work
        if (extra <= 0) return;
        p.walkDebt = Math.min(360, p.walkDebt + extra);
        p.walkFrom = from;
        p.body.energy = Body.clamp(p.body.energy - Math.min(extra, 240) * 0.05, 0, 100);
        p.body.thirst = Body.clamp(p.body.thirst - Math.min(extra, 240) * 0.03, 0, 100);
    }

    /**
     * v2.0 interaction realism: nobody sensible walks an hour or more
     * across the island alone if someone will come along. Measured
     * before this, two thirds of the time spent far from camp was spent
     * alone. When a person turns up somewhere far and finds nobody
     * there, the friend at camp with nothing pressing to do is taken to
     * have gone too (and walks the same path). No random draws.
     */
    static Person bringCompany(Sim sim, Person p, Types.Place to) {
        if (p.ageYears < 13 || sim.isNight() || walkMinutes(Types.Place.BEACH, to) <= 60) return null;
        for (Person q : sim.people) {
            if (q.id != p.id && q.alive && !q.departed && q.location == to) return null; // not alone there
        }
        Person best = null;
        for (Person q : sim.people) {
            if (q.id == p.id || !q.alive || q.departed || q.exiled || q.ageYears < 13 || q.ageYears > 65) continue;
            if (Escape.isAway(sim, q.id)) continue;
            if (q.location != Types.Place.BEACH || walking(sim, q)) continue;
            if (q.activity != Types.Activity.IDLE && q.activity != Types.Activity.REST
                    && q.activity != Types.Activity.SOCIALIZE && q.activity != Types.Activity.WATCH_SEA
                    && q.activity != Types.Activity.MAINTAIN) continue;
            if (q.body.overallHealth() < 60 || q.body.energy < 35 || q.pregnant && q.pregnancyStage >= 3) continue;
            if (Realism.tooSickToWork(q) || Pain.needsRest(q)) continue;
            if (q.affinityTo(p.id) < 8) continue;
            if (best == null || q.affinityTo(p.id) > best.affinityTo(p.id)) best = q;
        }
        if (best == null) return null;
        p.changeAffinity(best.id, 1);
        best.changeAffinity(p.id, 1);
        String where = to.name().toLowerCase().replace('_', ' ');
        sim.log(sim.elapsedMinutes, EventLog.SOCIAL, p.id, p.firstName + " and " + best.firstName
                + " walked out to the " + where + " together rather than go alone.");
        return best;
    }

    /**
     * Whether a place can be stumbled on yet. Some corners are only found
     * from somewhere already known: nobody reaches the second peak before
     * they have been up into the high ground, the sea caves show only from
     * the eastern headlands, the lake lies beyond the valley, and the
     * islet needs a flat calm sea, a year's nerve and a west-shore start.
     */
    static boolean reachable(Sim sim, Types.Place p) {
        Island is = sim.island;
        switch (p) {
            case HIGH_PEAK: return is.isDiscovered(Types.Place.CRATER) || is.isDiscovered(Types.Place.OLD_SETTLEMENT);
            case SEA_CAVES: return is.isDiscovered(Types.Place.SIGNAL_POINT) || is.isDiscovered(Types.Place.CLIFFS);
            case LAKE: return is.isDiscovered(Types.Place.VALLEY);
            case SWAMP: return is.isDiscovered(Types.Place.FALLS) || is.isDiscovered(Types.Place.BAMBOO_GROVE);
            case NORTH_REEF: return is.isDiscovered(Types.Place.CRATER) || is.isDiscovered(Types.Place.BIRD_ROCKS)
                    || is.isDiscovered(Types.Place.HIGH_PEAK);
            case BIRD_ROCKS: case FAR_BEACH: return is.isDiscovered(Types.Place.VALLEY) || is.isDiscovered(Types.Place.CRATER)
                    || is.isDiscovered(Types.Place.LAKE);
            case CRATER: return is.isDiscovered(Types.Place.HILLTOP);
            case ISLET: return sim.elapsedMinutes / 1440 >= 300 && Ocean.seaState(sim) <= 1
                    && (is.isDiscovered(Types.Place.SWAMP) || is.isDiscovered(Types.Place.MANGROVE));
            default: return true;
        }
    }

    /** Too far from camp to walk home tonight (more than two hours). */
    public static boolean farOut(Types.Place where) {
        return walkMinutes(Types.Place.BEACH, where) > 120;
    }

    /** True while the person is still on the path to where they were last placed. */
    public static boolean walking(Sim sim, Person p) {
        return p.alive && sim.elapsedMinutes < p.walkingUntil;
    }
}
