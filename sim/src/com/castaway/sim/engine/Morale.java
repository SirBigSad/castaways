package com.castaway.sim.engine;

/**
 * Hope, morale and homesickness as living weather (v1.5 L8 + L9).
 *
 * <p>Before v1.5, hope and morale had no hourly drift: they moved only on
 * events (fire out −4, birth +8 hope, death −5 hope, discovery +5) and
 * morale was read (a will-to-live bonus above 70) but almost never
 * written. Homesickness was worse — it rose +0.05/hr unconditionally,
 * forever, so every survivor trended toward maximum homesickness over
 * months no matter what happened. Now:
 *
 * <ul>
 *   <li><b>L8 — hourly drift.</b> Hope rises and falls with the days:
 *       fed, watered, rested, warm by a lit fire, among people — hope
 *       climbs; hungry, thirsty, storm-bound, grieving, afraid — it
 *       falls. Morale follows belonging: strong bonds, a faction, good
 *       company lift it; grief, loneliness at night and deep
 *       homesickness drag it down. Rates are small (a few points a day
 *       at most) so events still matter more than weather.</li>
 *   <li><b>L9 — homesickness can recover.</b> It still creeps up when
 *       a person is rootless, but new bonds, a child on the island, a
 *       home built with their own hands (a standing shelter), a faction
 *       to belong to, and faith all push back — enough, together, to
 *       turn the tide. A rooted person grows less homesick over time;
 *       a lonely one still drifts toward missing home.</li>
 * </ul>
 *
 * <p>No new persisted state: hope, morale and homesickness already live
 * on {@link Mind}. Called once per sim-hour per living adult from
 * {@link Sim#hourly()}.
 */
public final class Morale {

    private Morale() {}

    // ------------------------------------------------------------ L8: drift

    /** One hour of living, applied to hope and morale. */
    public static void hourly(Sim sim, Person p) {
        Mind m = p.mind;
        Body b = p.body;
        int good = 0;
        int bad = 0;
        // Hunger and thirst count double: they are survival, and a fed
        // person who is merely bored is not in the same weather as a
        // starving one. While a survival need is critical (below 20),
        // hope cannot rise at all — water and company do not outvote an
        // empty stomach.
        if (b.hunger > 60) good += 2;
        else if (b.hunger < 30) bad += 2;
        if (b.thirst > 60) good += 2;
        else if (b.thirst < 30) bad += 2;
        if (b.hunger < 20 || b.thirst < 20) good = 0;
        if (b.sleep > 50) good++;
        else if (b.sleep < 25) bad++;
        if (sim.island.fireLit) good++;
        if (sim.island.hasShelter()) good++;
        if (b.social > 50) good++;
        else if (b.social < 20) bad++;
        if (sim.island.storm) bad++;
        if (m.grief > 50) bad++;
        if (m.fear > 70) bad++;
        if (b.overallHealth() < 50) bad++;
        // Good days lift hope, bad days drag it — at most about three
        // points a day either way, so a birth or a death still matters
        // far more than the weather of one ordinary week.
        m.hope = Mind.clamp(m.hope + (good - bad) * 0.015);
        // Morale is the group's weather: belonging lifts it, being
        // alone with grief drags it down.
        int belong = 0;
        int alone = 0;
        if (strongestBond(sim, p) >= 40) belong++;
        if (Faction.of(sim, p) != null) belong++;
        if (b.social > 50) belong++;
        if (m.grief > 50) alone++;
        if (sim.isNight() && sim.countAliveNear(p, p.location) <= 1) alone++;
        if (m.homesickness > 70) alone++;
        m.morale = Mind.clamp(m.morale + (belong - alone) * 0.012);
    }

    // ------------------------------------------------------------ L9: homesickness

    /**
     * One hour of homesickness. The old rule (+0.05/hr, forever) is
     * replaced: homesickness still creeps up when a person is rootless,
     * but belonging pushes back — a strong bond, a child, a shelter
     * that is theirs, a faction, faith. A rooted person grows less
     * homesick over time; a lonely one still drifts toward missing home.
     */
    public static void homesicknessTick(Sim sim, Person p) {
        Mind m = p.mind;
        double drift = 0.02;
        if (strongestBond(sim, p) >= 50) drift -= 0.04;
        if (hasLivingChild(sim, p)) drift -= 0.05 * (0.5 + p.mind.personality.family / 100.0);
        if (sim.island.hasShelter()) drift -= 0.02;
        if (Faction.of(sim, p) != null) drift -= 0.02;
        if (p.mind.personality.faith > 60) drift -= 0.01;
        if (m.homesickness > 85 && drift > 0) drift += 0.01;
        // v2.0: roots dull the ache but never erase it. Someone who had a
        // life elsewhere keeps a floor that fades over the years; only the
        // island-born have nothing to be homesick for.
        double rest = 0;
        if (p.motherId < 0) {
            double years = sim.dayNumber() / 365.0;
            rest = Math.max(8, 34 - years * 1.5) + ((p.id * 29) % 11 - 5)
                    + (strongestBond(sim, p) >= 50 ? 0 : 8);
        }
        if (m.homesickness <= rest) drift = m.homesickness < rest - 1 ? 0.03 : 0;
        m.homesickness = Mind.clamp(m.homesickness + drift);
    }

    // ------------------------------------------------------------ helpers

    /** The strongest affinity this person holds toward anyone living. */
    public static double strongestBond(Sim sim, Person p) {
        double best = -100;
        for (Person q : sim.people) {
            if (!q.alive || q.id == p.id) continue;
            best = Math.max(best, p.affinityTo(q.id));
        }
        return best;
    }

    /** True when this person has a living child on the island. */
    public static boolean hasLivingChild(Sim sim, Person p) {
        if (p.babyId >= 0) {
            Person baby = sim.getPerson(p.babyId);
            if (baby != null && baby.alive) return true;
        }
        for (Person q : sim.people) {
            if (q.alive && q.motherId == p.id) return true;
        }
        return false;
    }

    /** Plain line for the person page: how rooted they feel. */
    public static String describeRootedness(Sim sim, Person p) {
        if (hasLivingChild(sim, p)) return "has a child here now — this place is starting to feel like home";
        if (strongestBond(sim, p) >= 50 && Faction.of(sim, p) != null) {
            return "has people here they would not leave, and a group of their own";
        }
        if (strongestBond(sim, p) >= 50) return "has someone here they are close to";
        return "still feels like a stranger here";
    }
}
