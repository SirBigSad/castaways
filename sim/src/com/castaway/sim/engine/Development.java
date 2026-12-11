package com.castaway.sim.engine;

/**
 * Growing up (v1.5 H2): island-born babies do not stay infants forever.
 *
 * <p>Development stages, by age in days:
 * <ul>
 *   <li>INFANT — under 1 year: helpless, breastfed, routed to
 *       {@code Agent.tickInfant}.</li>
 *   <li>TODDLER — 1 to 3: walking, talking, into everything.</li>
 *   <li>CHILD — 3 to 13: plays, follows adults, learns by watching and
 *       by being taught.</li>
 *   <li>TEEN — 13 to 18: old enough to work alongside the adults.</li>
 *   <li>ADULT — 18 and up: a full person, in every system.</li>
 * </ul>
 *
 * <p>Milestones are one-time, logged, and stored as a bitmask on the
 * person ({@code Person.milestones}, persisted with a tolerant default
 * of none). Children learn: they pick up a little of the skill of the
 * adult they follow just by watching, and adults can teach them through
 * the existing TEACH activity. And island-born children grow INTO
 * people: each birthday nudges their Big Five and values a little, so
 * the blank slate v1.4 left them with fills in from what they live.
 *
 * <p>All randomness flows through {@code sim.rng}.
 */
public final class Development {

    private Development() {}

    /** Development stage, by age. */
    public enum Stage { INFANT, TODDLER, CHILD, TEEN, ADULT }

    // --- milestone bits (Person.milestones) ---
    public static final int M_ROLL = 1;         // ~4 months
    public static final int M_SIT = 2;          // ~6 months
    public static final int M_FIRST_TOOTH = 4;  // ~7 months
    public static final int M_CRAWL = 8;        // ~9 months
    public static final int M_STAND = 16;       // ~11 months
    public static final int M_FIRST_STEPS = 32; // ~12 months
    public static final int M_FIRST_WORDS = 64; // ~13 months
    public static final int M_WALK = 128;       // ~15 months
    public static final int M_SENTENCES = 256;  // ~2 years
    public static final int M_RUN = 512;        // ~2.5 years
    public static final int M_HELP = 1024;      // ~3 years
    public static final int M_COUNT = 2048;     // ~4 years

    /** Age in days, counting years as 365 days. */
    public static int ageInDays(Person p) {
        return p.ageYears * 365 + p.ageDays;
    }

    /** Development stage for any person, castaway or island-born. */
    public static Stage stageOf(Person p) {
        int d = ageInDays(p);
        if (d < 365) return Stage.INFANT;
        if (d < 3 * 365) return Stage.TODDLER;
        if (d < 13 * 365) return Stage.CHILD;
        if (d < 18 * 365) return Stage.TEEN;
        return Stage.ADULT;
    }

    /** Plain word for the stage, for person pages. */
    public static String stageName(Person p) {
        switch (stageOf(p)) {
            case INFANT: return "infant";
            case TODDLER: return "toddler";
            case CHILD: return "child";
            case TEEN: return "teenager";
            default: return "adult";
        }
    }

    /** True while the person is a helpless infant (the only stage that
     *  routes to {@code Agent.tickInfant}). */
    public static boolean isInfant(Person p) {
        return stageOf(p) == Stage.INFANT;
    }

    /** True for toddlers and children (1–12): old enough to move and
     *  eat, too young to work. They get the child decision path in
     *  {@code Agent.decide}. Teenagers use the adult path. */
    public static boolean isYoungChild(Person p) {
        Stage s = stageOf(p);
        return s == Stage.TODDLER || s == Stage.CHILD;
    }

    /** True once the person is a legal adult in every system (intimacy,
     *  fertility, work). */
    public static boolean isAdult(Person p) {
        return stageOf(p) == Stage.ADULT;
    }

    /** Daily development for island-born people, called once a day from
     *  {@link Sim#daily()} (after {@link Aging#daily}, so ages are
     *  already rolled over). Castaways are already grown; only the
     *  island-born grow up here. */
    public static void daily(Sim sim) {
        for (Person p : sim.people) {
            if (!p.alive || p.motherId == -1) continue;
            int days = ageInDays(p);
            int prev = days - 1;
            checkMilestones(sim, p, days, prev);
            boolean stageChanged = checkStageChange(sim, p, days, prev);
            // Birthday: the rollover day (ageDays back to 0). The stage
            // lines already say the age on a stage-change year; other
            // years get a plain birthday line, and every birthday grows
            // the child's personality a little.
            if (p.ageDays == 0 && p.ageYears >= 1) {
                if (!stageChanged) {
                    sim.log(sim.elapsedMinutes, EventLog.MILESTONE, p.id,
                            p.firstName + " turned " + p.ageYears + " today.");
                }
                growPersonality(sim, p);
            }
            learnByWatching(sim, p);
        }
    }

    // ------------------------------------------------------------ milestones

    /** One milestone: its bit, the age in days it is reached at, and the
     *  plain-language line for the log. */
    private static final class Milestone {
        final int bit; final int day; final String text;
        Milestone(int bit, int day, String text) {
            this.bit = bit; this.day = day; this.text = text;
        }
    }

    private static final Milestone[] MILESTONES = {
        new Milestone(M_ROLL, 120, " rolled over today, all by itself, and lay there looking pleased with itself."),
        new Milestone(M_SIT, 180, " can sit up on its own now."),
        new Milestone(M_FIRST_TOOTH, 210, "'s first tooth has come through. It chews on everything now."),
        new Milestone(M_CRAWL, 270, " is crawling — everywhere, all at once, faster than anyone expected."),
        new Milestone(M_STAND, 330, " pulled itself up and stood, wobbling, holding on to someone's leg."),
        new Milestone(M_FIRST_STEPS, 365, " took its first steps today — three of them, then sat down hard."),
        new Milestone(M_FIRST_WORDS, 400, " said its first word today — something that sounded very much like a word."),
        new Milestone(M_WALK, 450, " walks everywhere now, unsteady but determined."),
        new Milestone(M_SENTENCES, 730, " is putting words together now — short sentences, all questions."),
        new Milestone(M_RUN, 800, " can run now, and does, everywhere, all the time."),
        new Milestone(M_HELP, 1095, " tried to help carry firewood today. It did not go well, but they were proud."),
        new Milestone(M_COUNT, 1460, " can count to ten now, on their fingers, very seriously."),
    };

    private static void checkMilestones(Sim sim, Person p, int days, int prev) {
        for (Milestone m : MILESTONES) {
            if (days >= m.day && prev < m.day && (p.milestones & m.bit) == 0) {
                p.milestones |= m.bit;
                // Early milestones are about "the baby"; from the first
                // steps on, the child has a name in the log.
                boolean named = m.bit == M_FIRST_STEPS || m.bit == M_FIRST_WORDS
                        || m.bit == M_WALK || m.bit == M_SENTENCES
                        || m.bit == M_RUN || m.bit == M_HELP || m.bit == M_COUNT;
                sim.log(sim.elapsedMinutes, EventLog.MILESTONE, p.id,
                        named ? p.firstName + m.text : "The baby" + m.text);
            }
        }
    }

    // ---------------------------------------------------------- stage changes

    /** Log a stage change the day it is crossed. Returns true when one
     *  fired (so the birthday line is not doubled). */
    private static boolean checkStageChange(Sim sim, Person p, int days, int prev) {
        long now = sim.elapsedMinutes;
        if (days >= 365 && prev < 365) {
            sim.log(now, EventLog.MILESTONE, p.id,
                    p.firstName + " is one year old today. A toddler now — walking, babbling, into everything.");
            return true;
        }
        if (days >= 3 * 365 && prev < 3 * 365) {
            sim.log(now, EventLog.MILESTONE, p.id,
                    p.firstName + " is three today. A proper child now, all questions and scraped knees.");
            return true;
        }
        if (days >= 13 * 365 && prev < 13 * 365) {
            sim.log(now, EventLog.MILESTONE, p.id,
                    p.firstName + " is thirteen today. A teenager, on an island, with no one to be a teenager at.");
            return true;
        }
        if (days >= 18 * 365 && prev < 18 * 365) {
            sim.log(now, EventLog.MILESTONE, p.id,
                    p.firstName + " is eighteen today. An adult now — born on this island, grown up on it.");
            return true;
        }
        return false;
    }

    // ------------------------------------------------------- growing a person

    /** A birthday nudges the island-born child's Big Five and values a
     *  little, in no fixed direction: the blank slate v1.4 left them
     *  with fills in from living, a few points a year. Old enough
     *  children remember the day. */
    private static void growPersonality(Sim sim, Person p) {
        Mind m = p.mind;
        m.openness = Mind.clamp(m.openness + sim.rng.range(-3, 3));
        m.conscientiousness = Mind.clamp(m.conscientiousness + sim.rng.range(-3, 3));
        m.extraversion = Mind.clamp(m.extraversion + sim.rng.range(-3, 3));
        m.agreeableness = Mind.clamp(m.agreeableness + sim.rng.range(-3, 3));
        m.neuroticism = Mind.clamp(m.neuroticism + sim.rng.range(-3, 3));
        m.personality.family = Mind.clamp(m.personality.family + sim.rng.range(-3, 3));
        m.personality.kindness = Mind.clamp(m.personality.kindness + sim.rng.range(-3, 3));
        m.personality.loyalty = Mind.clamp(m.personality.loyalty + sim.rng.range(-3, 3));
        if (p.ageYears >= 3) {
            p.mind.remember("I turned " + p.ageYears + " today.");
        }
    }

    /** Children learn by watching: most days a child picks up a little
     *  of the best skill of the adult they follow (usually their
     *  mother). Small gains, but they add up over years — and the log
     *  shows it happening. */
    private static void learnByWatching(Sim sim, Person p) {
        if (stageOf(p) != Stage.CHILD) return;
        if (!sim.rng.chance(0.30)) return;
        Person model = sim.getPerson(p.motherId);
        if (model == null || !model.alive) model = sim.randomAliveOther(p);
        if (model == null) return;
        Types.Skill best = null;
        double bestLevel = 0;
        for (Types.Skill s : Types.Skill.values()) {
            if (model.skill(s) > bestLevel) { bestLevel = model.skill(s); best = s; }
        }
        if (best == null || bestLevel < 5) return;
        p.practice(best, 0.08, sim.elapsedMinutes);
        if (sim.rng.chance(0.10)) {
            sim.log(sim.elapsedMinutes, EventLog.MILESTONE, p.id,
                    p.firstName + " watched " + model.firstName + " "
                    + plainSkillVerb(best) + ", and tried to copy " + Phrasing.obj(model) + ".");
        }
    }

    private static String plainSkillVerb(Types.Skill s) {
        switch (s) {
            case FISHING: return "fish";
            case FORAGING: return "look for fruit";
            case FIRE_MAKING: return "work at the fire";
            case SHELTER_BUILDING: return "work on the shelter";
            case COOKING: return "cook";
            case WATER_FINDING: return "fetch water";
            case TOOL_MAKING: return "shape a tool";
            case HUNTING: return "track something in the trees";
            case HEALING: return "tend a cut";
            case PLANT_KNOWLEDGE: return "pick out the useful plants";
            case SWIMMING: return "swim";
            case CLIMBING: return "climb";
            case KNOT_TYING: return "tie knots";
            case PRESERVING: return "dry fish in the sun";
            case LEADERSHIP: return "settle an argument";
            case TEACHING: return "show someone how to do something";
            default: return "work";
        }
    }
}
