package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.List;

/**
 * The calendar (v1.5 L1): a real year, months and seasons, so a life on
 * the island can be measured in years instead of an endless day count.
 *
 * <p>The island year is 365 days, in twelve named months (the first is
 * Landfall, the month they woke on the beach). Four seasons of about
 * three months each — wet, hot, dry, storm — follow the same annual
 * turn the weather already uses. Everything here is derived from
 * {@code Sim.elapsedMinutes}, so there is no new state to persist and
 * no save migration: a v1.4.0 save already knows what year it is.
 *
 * <p>Anniversaries are marked in the log once a day from
 * {@link Sim#daily()}: the arrival day each year, and the anniversary
 * of each death. Birthdays are marked by {@link Aging} (castaways) and
 * {@link Development} (island-born children). {@link #todaySummary(Sim)}
 * and {@link #anniversariesToday(Sim)} are for the front page.
 */
public final class Calendar {

    private Calendar() {}

    /** Month names, in order. The first month is Landfall — the month
     *  they woke on the beach. */
    public static final String[] MONTH_NAMES = {
        "Landfall", "First Rains", "Greenwood", "High Sun", "Long Light", "Stormwatch",
        "Harvest", "Cooling", "Ember", "Quiet", "Deep Rain", "Waiting"
    };

    /** Month lengths, in days. They add up to 365. */
    private static final int[] MONTH_LENGTHS = {31, 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31};

    /** Year number, starting at 1 (day 1 is in Year 1). */
    public static int yearOf(Sim sim) {
        return sim.dayNumber() / 365 + 1;
    }

    /** Day of the year, 0..364. */
    public static int dayOfYear(Sim sim) {
        return sim.dayNumber() % 365;
    }

    /** Month index, 0..11. */
    public static int monthIndex(Sim sim) {
        int d = dayOfYear(sim);
        for (int i = 0; i < MONTH_LENGTHS.length; i++) {
            if (d < MONTH_LENGTHS[i]) return i;
            d -= MONTH_LENGTHS[i];
        }
        return MONTH_LENGTHS.length - 1;
    }

    /** Day of the month, 1-based. */
    public static int dayOfMonth(Sim sim) {
        int d = dayOfYear(sim);
        for (int i = 0; i < MONTH_LENGTHS.length; i++) {
            if (d < MONTH_LENGTHS[i]) return d + 1;
            d -= MONTH_LENGTHS[i];
        }
        return d + 1;
    }

    /** Month name, e.g. "High Sun". */
    public static String monthName(Sim sim) {
        return MONTH_NAMES[monthIndex(sim)];
    }

    /** Season name for the current day of the year. */
    public static String seasonName(Sim sim) {
        int d = dayOfYear(sim);
        if (d < 91) return "the wet season";
        if (d < 182) return "the hot season";
        if (d < 273) return "the dry season";
        return "the storm season";
    }

    /** The date in words: "Year 2, 14th of High Sun". */
    public static String formatDate(Sim sim) {
        int dom = dayOfMonth(sim);
        return "Year " + yearOf(sim) + ", " + dom + ordinalSuffix(dom) + " of " + monthName(sim);
    }

    /** One line for the front page: date and season. */
    public static String todaySummary(Sim sim) {
        return formatDate(sim) + " — " + seasonName(sim) + ".";
    }

    private static String ordinalSuffix(int day) {
        if (day % 100 >= 11 && day % 100 <= 13) return "th";
        switch (day % 10) {
            case 1: return "st";
            case 2: return "nd";
            case 3: return "rd";
            default: return "th";
        }
    }

    /** Daily anniversaries, called once a day from {@link Sim#daily()}:
     *  the arrival day each year, and the anniversary of each death. */
    public static void daily(Sim sim) {
        int day = sim.dayNumber();
        if (day > 0 && day % 365 == 0) {
            sim.log(sim.elapsedMinutes, EventLog.DAILY, -1,
                    "A year has passed since they woke on the beach. Year " + yearOf(sim) + " begins.");
        }
        for (Person p : sim.people) {
            if (p.alive || p.deathMinute < 0) continue;
            int deathDay = (int) (p.deathMinute / Sim.DAY_MINUTES);
            int since = day - deathDay;
            if (since > 0 && since % 365 == 0) {
                int years = since / 365;
                Person rememberer = pickRememberer(sim);
                String who = rememberer == null ? "Someone" : rememberer.firstName;
                sim.log(sim.elapsedMinutes, EventLog.MILESTONE, p.id,
                        "It has been " + (years == 1 ? "a year" : years + " years")
                        + " since " + p.firstName + " died. " + who + " put a shell on their grave.");
            }
        }
    }

    /** Who remembers the dead today: a living adult, picked by the
     *  world RNG (deterministic). Null if nobody is left to remember. */
    private static Person pickRememberer(Sim sim) {
        List<Person> adults = new ArrayList<>();
        for (Person p : sim.people) {
            if (p.alive && Development.isAdult(p)) adults.add(p);
        }
        if (adults.isEmpty()) return null;
        return adults.get(sim.rng.nextInt(adults.size()));
    }

    /** Anniversaries falling today, in plain words, for the front page:
     *  the arrival day, birthdays, and death anniversaries. */
    public static List<String> anniversariesToday(Sim sim) {
        List<String> out = new ArrayList<>();
        int day = sim.dayNumber();
        if (day > 0 && day % 365 == 0) {
            int years = day / 365;
            out.add("Today is the anniversary of the day they woke on the beach — "
                    + years + " year" + (years == 1 ? "" : "s") + " ago.");
        }
        int today = dayOfYear(sim);
        for (Person p : sim.people) {
            if (!p.alive) continue;
            Aging.ensureBirthday(sim, p);
            if (p.birthDayOfYear == today && p.ageYears > 0) {
                out.add("Today is " + p.firstName + "'s birthday.");
            }
        }
        for (Person p : sim.people) {
            if (p.alive || p.deathMinute < 0) continue;
            int deathDay = (int) (p.deathMinute / Sim.DAY_MINUTES);
            int since = day - deathDay;
            if (since > 0 && since % 365 == 0) {
                int years = since / 365;
                out.add("Today marks " + (years == 1 ? "a year" : years + " years")
                        + " since " + p.firstName + " died.");
            }
        }
        return out;
    }
}
