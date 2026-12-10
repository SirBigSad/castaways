package com.castaway.sim.engine;

/**
 * Values, coping and attachment — read by decisions (v1.5 follow-up A,
 * and the coping half of follow-up B).
 *
 * <p>The re-audit found the v1.4 values system was storage + display:
 * of six values only kindness ever reached a decision, and of six coping
 * styles only caretaking and withdrawal did. The fields are not rebuilt
 * here — they are <i>wired in</i>, where they naturally belong:
 *
 * <ul>
 *   <li><b>family</b> — baby care (Agent's care gate, and
 *       {@code Mind.helpScore}'s kin term), reserve targets
 *       (Planning), homesickness relief from a child (Morale);</li>
 *   <li><b>faith</b> — moral-choice weighing (MoralChoice), prayer as a
 *       stress/hope coping path (hourly, below), a little homesickness
 *       relief (Morale);</li>
 *   <li><b>loyalty</b> — forgiveness (Relationship), help toward a
 *       fellow faction member (the comfort gate, via
 *       {@link #loyaltyBonus});</li>
 *   <li><b>ambition</b> — work-option weights in {@code Agent.decide()};</li>
 *   <li><b>freedom</b> — explore-option weights, and resentment of
 *       being hemmed in (avoidance, in Relationship);</li>
 *   <li><b>coping</b> — humor, prayer, anger and denial each recover (or
 *       fail to recover) stress, fear and hope differently, once an hour
 *       ({@link #hourlyCoping}); withdrawal deepens a slide, as v1.4
 *       already had it doing in {@code helpScore};</li>
 *   <li><b>attachment</b> — anxious people confide more readily,
 *       avoidant and fearful people confide less and avoid more (in
 *       Relationship's bias methods).</li>
 * </ul>
 *
 * <p>No new state. All randomness is avoided here (pure drifts); the
 * hourly coping call is deterministic.
 */
public final class ValuesWiring {

    private ValuesWiring() {}

    // ------------------------------------------------------------ loyalty

    /**
     * Help bonus toward a fellow member of the same faction, scaled by
     * loyalty: a loyal person does more for their own group. Read by
     * the comfort gate in {@code Agent.decide()}.
     */
    public static double loyaltyBonus(Sim sim, Person self, Person other) {
        if (self == null || other == null) return 0;
        Faction f = Faction.of(sim, self);
        if (f == null || Faction.of(sim, other) != f) return 0;
        return self.mind.personality.loyalty / 100.0 * 0.10;
    }

    // ------------------------------------------------------------ work weights

    /** Ambition scales work-option weights: ±12% across the value range. */
    public static double ambitionWorkFactor(Person p) {
        return 1.0 + (p.mind.personality.ambition - 50) / 400.0;
    }

    /** Freedom scales the explore weight: free spirits wander further. */
    public static double freedomExploreFactor(Person p) {
        return 1.0 + (p.mind.personality.freedom - 50) / 200.0;
    }

    // ------------------------------------------------------------ coping, hourly

    /**
     * One hour of coping. Called from {@link Sim#hourly()} per living
     * adult. Each style is a different way of carrying the same hard
     * day — none of them is free, and none of them fixes anything on
     * its own:
     *
     * <ul>
     *   <li>humor: a joke eases the stress a little and lifts the mood;</li>
     *   <li>prayer: steadying — stress and fear ease, hope steadies,
     *       homesickness softens a touch;</li>
     *   <li>anger: vents a little stress, but fear stays high and the
     *       edge stays sharp (see the argue gate in Agent);</li>
     *   <li>denial: fear is pushed down — and the stress it was covering
     *       for grows underneath;</li>
     *   <li>withdrawal: pulling away deepens a slide that has already
     *       started.</li>
     * </ul>
     */
    public static void hourlyCoping(Sim sim, Person p) {
        Mind m = p.mind;
        Personality per = p.mind.personality;
        if (per.humor > 60 && m.stress > 40) {
            m.stress = Mind.clamp(m.stress - 0.4);
            m.mood = Mind.clamp(m.mood + 0.2);
        }
        if (per.prayer > 55 && (m.stress > 50 || m.fear > 50 || m.grief > 40)) {
            m.stress = Mind.clamp(m.stress - 0.5);
            m.fear = Mind.clamp(m.fear - 0.3);
            m.hope = Mind.clamp(m.hope + 0.3);
            m.homesickness = Mind.clamp(m.homesickness - 0.1);
        }
        if (per.anger > 60 && m.stress > 60) {
            m.stress = Mind.clamp(m.stress - 0.2);
        }
        if (per.denial > 60 && m.fear > 40) {
            m.fear = Mind.clamp(m.fear - 0.5);
            m.stress = Mind.clamp(m.stress + 0.1);
        }
        if (per.withdrawal > 60 && m.willToLive < 50) {
            m.willToLive = Mind.clamp(m.willToLive - 0.05);
        }
    }

    // ------------------------------------------------------------ display

    /** Plain line for the person page: what this person holds most dear. */
    public static String describeValues(Person p) {
        Personality per = p.mind.personality;
        String top = "";
        double best = 0;
        String[][] values = {
            {"family", String.valueOf(per.family)},
            {"faith", String.valueOf(per.faith)},
            {"loyalty", String.valueOf(per.loyalty)},
            {"ambition", String.valueOf(per.ambition)},
            {"freedom", String.valueOf(per.freedom)},
            {"kindness", String.valueOf(per.kindness)}
        };
        for (String[] v : values) {
            double d = Double.parseDouble(v[1]);
            if (d > best) { best = d; top = v[0]; }
        }
        return "holds " + top + " above all (" + (int) best + ")";
    }
}
