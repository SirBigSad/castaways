package com.castaway.sim.engine;

/**
 * Skill decay — v1.5 H17.
 *
 * <p>Skills grow only by doing ({@link Person#practice}), and now they
 * also fade with disuse: a skill not practised for two weeks loses a
 * little every day. The decay is slow (0.05/day) — a hard-won skill
 * takes months to fade, not days — and it never drops a skill below
 * zero. A skill that has never been practised (last-practised unknown,
 * e.g. Grace's book-theory plant knowledge, or any skill in a v1.4.0
 * save) does not decay: the engine will not punish what it never saw
 * practised.
 *
 * <p>Last-practised minutes live on the person
 * ({@link Person#skillLastPracticedMinute}), set by the three-argument
 * {@link Person#practice(Types.Skill, double, long)} overload; the
 * two-argument form keeps the old behaviour for call sites that do not
 * know the sim minute. All state persists through Person JSON with
 * tolerant defaults (missing key = never practised = no decay).
 */
public final class Skills {

    private Skills() {}

    /** Days of disuse before a skill starts to fade. */
    public static final int DECAY_AFTER_DAYS = 14;
    /** Points lost per day of disuse once decay has started. */
    public static final double DECAY_PER_DAY = 0.05;

    /** Daily decay pass. Called once per day from {@link Sim#daily()}.
     *  Logs when a skill fades below 10 after having been above it —
     *  the moment someone notices the feel of it going. */
    public static void dailyDecay(Sim sim) {
        long now = sim.elapsedMinutes;
        for (Person p : sim.people) {
            if (!p.alive || p.ageYears == 0) continue;
            for (Types.Skill s : Types.Skill.values()) {
                int i = s.ordinal();
                if (p.skills[i] <= 0) continue;
                long last = p.skillLastPracticedMinute[i];
                if (last < 0) continue; // never practised (or pre-v1.5 save): no decay
                long idleDays = (now - last) / Sim.DAY_MINUTES;
                if (idleDays < DECAY_AFTER_DAYS) continue;
                double before = p.skills[i];
                p.skills[i] = Body.clamp(before - DECAY_PER_DAY, 0, 100);
                if (before >= 10 && p.skills[i] < 10 && p.activity != Types.Activity.SLEEP) {
                    // v1.8.3 sleep fix (v1.8.1 Personality.driftDaily
                    // precedent): the decay is a silent state change and
                    // still happens — only the visible notice waits for
                    // the person to be awake. dailyDecay runs from
                    // Sim.daily() at midnight, when everyone sleeps.
                    sim.log(now, EventLog.SKILL, p.id, p.firstName
                            + " has not " + verbFor(s) + " in weeks. The feel of it is going.");
                }
            }
        }
    }

    /** Plain verb for a skill, for the decay log line. */
    static String verbFor(Types.Skill s) {
        switch (s) {
            case FISHING: return "fished";
            case FORAGING: return "foraged";
            case FIRE_MAKING: return "made a fire";
            case SHELTER_BUILDING: return "built anything";
            case COOKING: return "cooked";
            case WATER_FINDING: return "fetched water";
            case TOOL_MAKING: return "made a tool";
            case HUNTING: return "hunted";
            case HEALING: return "treated anyone";
            case PLANT_KNOWLEDGE: return "looked at plants";
            case SWIMMING: return "swum";
            case CLIMBING: return "climbed";
            case KNOT_TYING: return "tied a knot";
            case PRESERVING: return "preserved any food";
            case LEADERSHIP: return "led anyone";
            default: return "taught anyone"; // TEACHING
        }
    }
}
