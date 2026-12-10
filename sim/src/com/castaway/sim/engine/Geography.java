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
        switch (p) {
            case BEACH: return new double[]{2.0, 0.3};
            case JUNGLE: return new double[]{2.2, 1.1};
            case STREAM: return new double[]{1.5, 1.2};
            case SPRING: return new double[]{1.2, 1.9};
            case CAVE: return new double[]{2.9, 1.6};
            case HILLTOP: return new double[]{2.4, 2.4};
            case CLIFFS: return new double[]{3.8, 1.4};
            case COVE: return new double[]{3.4, 0.5};
            case CRATER: return new double[]{2.8, 3.2};
            case FAR_BEACH: return new double[]{1.0, 3.9};
            case MANGROVE: return new double[]{0.4, 1.0};
            case VALLEY: return new double[]{1.9, 2.9};
            case OLD_SETTLEMENT: return new double[]{3.3, 2.6};
            case FALLS: return new double[]{1.4, 2.6};
            case SIGNAL_POINT: return new double[]{4.4, 2.0};
            case DEEP_JUNGLE: return new double[]{2.0, 2.0};
            case LAGOON: return new double[]{3.95, 0.8};
            case BIRD_ROCKS: return new double[]{1.9, 4.0};
            default: return new double[]{2.0, 0.3};
        }
    }

    /** Walking speed toward a place, km/h: open sand is fast, steep ground slow. */
    static double speed(Types.Place p) {
        switch (p) {
            case BEACH: case COVE: case FAR_BEACH: case LAGOON: return 4.0;
            case JUNGLE: case STREAM: case MANGROVE: case VALLEY: return 3.0;
            case HILLTOP: case CLIFFS: case CRATER: case SIGNAL_POINT: case BIRD_ROCKS: return 2.0;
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
        p.walkDebt = Math.min(240, p.walkDebt + extra);
        p.walkFrom = from;
        p.body.energy = Body.clamp(p.body.energy - extra * 0.05, 0, 100);
        p.body.thirst = Body.clamp(p.body.thirst - extra * 0.03, 0, 100);
    }

    /** True while the person is still on the path to where they were last placed. */
    public static boolean walking(Sim sim, Person p) {
        return p.alive && sim.elapsedMinutes < p.walkingUntil;
    }
}
