package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The macro gaps (v1.5 X1–X6): the sun, the sky, and catastrophe.
 *
 * <p>DECISION — X6, recorded deliberately so the next audit reads it as
 * decided, not omitted: <b>the island is a dormant-volcano island</b>, a
 * tropical Pacific island built by an old cone that has been quiet for
 * longer than anyone alive can remember. The high ground inland is the
 * old crater rim; the hilltop the castaways climb is part of it. The
 * volcano is a background force with rare, enormous consequences —
 * rumble, ash fall, and once in a great while an eruption column over
 * the jungle — not a system anyone tends or manages.
 *
 * <p>How the audit's rule is applied here:
 * <ul>
 *   <li><b>X1 — the sun, REAL for UV, BACKGROUND for flares/sunspots.</b>
 *       UV is a real daily variable (season + hour + cloud cover) that
 *       drives sunburn, heat (thirst, sweating in strong sun) and skin
 *       damage — it replaces the old random hourly sunburn dice roll in
 *       {@code Sim.hourly()}. A solar flare changes nothing on this
 *       island (there is no electronics to fry): it is a line in the
 *       log, a harder white sun, and a small UV spike. Sunspots are a
 *       slow 11-year-style activity cycle, logged when someone notices
 *       dark spots on the sun.</li>
 *   <li><b>X2 — stars and the night sky, BACKGROUND.</b> Constellations
 *       by season, the Milky Way on the clearest nights, shooting stars,
 *       and meteor showers that last a few nights. People without clocks
 *       tell time by the stars and make meaning by them — the log says
 *       so, in their words.</li>
 *   <li><b>X3 — earthquakes, BACKGROUND force with REAL consequences.</b>
 *       Rare (about once in three years): the ground trembles, shelters
 *       take damage or come down, the spring runs cloudy, someone is
 *       hurt, the beach changes shape. Aftershocks follow a big one.</li>
 *   <li><b>X4 — tsunamis, BACKGROUND force with REAL consequences.</b>
 *       The single most catastrophic thing that can happen to a beach
 *       camp, precisely because it almost never happens (about once in
 *       seven years, or after a great quake). The wave takes beach
 *       structures, food stores and the fire; people caught on the beach
 *       are hurt or drowned, people on high ground watch it happen.</li>
 *   <li><b>X5 — distant storms and climate patterns, BACKGROUND.</b> A
 *       wet-year / dry-year regime, rolled once per island year with
 *       year-to-year memory (a wet year usually follows a wet year),
 *       plus multi-week wet and dry spells inside the year. The regime
 *       is shared state on {@code Sim} ({@link #rainMultiplier},
 *       {@link #tempDelta}) that {@code Sim.updateWeather()} reads — the
 *       island-systems weather regimes read the same two numbers, so a
 *       wet year rains more and runs cooler everywhere, not just here.
 *       v1.6 group 7 extends the year with a <i>year type</i> —
 *       hurricane season on a wet year, drought year on a dry one —
 *       as one more term in those same two accessors, not a second
 *       climate.</li>
 *   <li><b>X6 — volcanoes, BACKGROUND.</b> See the decision above.
 *       Unrest drifts slowly and jumps after a big quake; a restless
 *       volcano rumbles; an eruption is a once-in-decades event that
 *       darkens the sky with ash for days, damages fruit and herbs, and
 *       leaves people coughing.</li>
 * </ul>
 *
 * <p>Catastrophes are rare and survivable as a group: a quake or a
 * tsunami can kill, but at most one or two people, and only the unlucky
 * or the exposed — never a guaranteed wipe. All randomness flows through
 * {@code sim.rng}. All state is persisted in JSON with tolerant defaults,
 * so a v1.4.0 save (no "macro" key) loads as a normal year under a quiet
 * volcano. Everything is surfaced: UV, flares, stars, quakes, tsunamis
 * and climate years appear in the event log in plain in-world language,
 * and {@link #skySummary}, {@link #nightSkySummary},
 * {@link #climateSummary} and {@link #volcanoSummary} are the front-page
 * lines the UI reads.
 *
 * <p>Hooks in {@code Sim}: one field ({@code macro}), one hourly call
 * ({@link #tickHourly}), one daily call ({@link #tickDaily}), the two
 * climate terms in {@code updateWeather()}, and the persistence lines.
 * Nothing here touches PictureBook / DriveLink / PictureRequests or the
 * v1.4 mind systems except reading them.
 */
public final class Macro {

    // ------------------------------------------------------------ X1: the sun

    /** UV scale ceiling (the real-world index tops out near 11–12). */
    public static final double UV_MAX = 12.0;
    /** UV at or above which the midday sun burns fast. */
    public static final double UV_BURNS_FAST = 8.0;
    /** Hourly chance of a solar flare starting (~once per 80 days). */
    public static final double FLARE_HOURLY_P = 0.0005;
    /** UV added while a flare is active. */
    public static final double FLARE_UV_BOOST = 1.5;
    /** How long a flare's UV spike lasts. */
    public static final long FLARE_DURATION = Sim.DAY_MINUTES;

    /** UV index right now (recomputed every hour). */
    public double currentUv = 0;
    /** Highest UV seen today, and which day it was. */
    public double uvMaxToday = 0;
    public int uvMaxDay = -1;
    /** UV boost from an active solar flare (0 when none). */
    public double flareBoost = 0;
    /** Sim minute the current flare's boost ends (-1 = no flare). */
    public long flareEndMinute = -1;
    public long lastFlareMinute = -100000;
    /** Slow solar-activity cycle, 5..95 (sunspots). Drifts daily. */
    public double solarActivity = 40;
    public long lastSunspotLogMinute = -100000;

    // ------------------------------------------------------- X2: the night sky

    /** Hourly chance of a meteor shower starting, rolled daily
     *  (~once per 125 days). */
    public static final double SHOWER_DAILY_P = 0.008;
    /** Nights left in the current meteor shower (0 = none). */
    public int showerDaysLeft = 0;
    /** Name of the current shower. */
    public String showerName = "";
    public long lastStarLogMinute = -100000;
    public long lastMeteorMinute = -100000;

    private static final String[] SHOWER_NAMES = {
        "the Silver Rain", "the Falling Stars", "the Skyfire Shower", "the Salt Stars"
    };

    // -------------------------------------------------------- X3: earthquakes

    /** Daily chance of a quake (~once per 2.7 years). */
    public static final double QUAKE_DAILY_P = 0.001;
    public long lastQuakeMinute = -100000;
    public double lastQuakeMagnitude = 0;
    public int quakeCount = 0;
    /** Days of aftershock risk left after a big quake. */
    public int aftershockDaysLeft = 0;

    // ---------------------------------------------------------- X4: tsunamis

    /** Daily chance of a tsunami (~once per 6.8 years). */
    public static final double TSUNAMI_DAILY_P = 0.0004;
    public long lastTsunamiMinute = -100000;
    public int tsunamiCount = 0;

    // ------------------------------------------- X5: climate years and spells

    /** Climate regime of the current island year: -1 dry, 0 normal, +1 wet. */
    public int climateRegime = 0;
    /** Which island year the regime was rolled for. */
    public int climateRegimeYear = 1;
    /** How strongly this year's regime bites (0.7..1.3). */
    public double climateStrength = 1.0;
    /** Current multi-week spell: -1 dry spell, 0 none, +1 wet spell. */
    public int spell = 0;
    /** Days left in the current spell. */
    public int spellDaysLeft = 0;
    /** Total length of the current spell in days (v1.8.12 W2, deep gap
     *  8): spell age is total minus days left, so "weeks" claims can be
     *  gated on real age instead of asserted on day 1. Persisted. */
    public int spellDaysTotal = 0;

    /** Days the current spell has been running (0 on its first day). */
    public int spellAgeDays() {
        return spell == 0 ? 0 : Math.max(0, spellDaysTotal - spellDaysLeft);
    }

    // ------------------------------------------- X5: year types (v1.6 group 7)

    /** Year type: 0 ordinary, 1 hurricane season, 2 drought year.
     *  Rolled with the regime at the year start — an extreme year is a
     *  property of the year's regime (a hurricane season on a wet year,
     *  a drought year on a dry one), not a second climate. It stacks as
     *  one more year-scale term in the shared {@link #rainMultiplier} /
     *  {@link #tempDelta} accessors, so the four timescales in
     *  {@code Sim.updateWeather} stay four: Macro year (rain 0.13–4.2×
     *  incl. spell/strength/year-type, temp −1.3..+2.1 °C), Climate
     *  decade drift, Seasons annual cycle, WeatherSystems week regime.
     *  A hurricane season also brings real hurricanes (rolled daily by
     *  {@link OutsideWorld}); a drought year brings low rain and — the
     *  stream is fed by rain — low stream flow, with no extra plumbing. */
    public int yearType = 0;
    /** Which island year the year type was rolled for. */
    public int yearTypeYear = 1;
    /** Hurricane seasons and drought years seen so far. */
    public int hurricaneSeasonCount = 0;
    public int droughtYearCount = 0;
    public long lastHurricaneMinute = -100000;
    public long lastDroughtMinute = -100000;

    // ---------------------------------------------------------- X6: volcano

    /** Volcanic unrest, 0..100. Drifts slowly, jumps after a big quake. */
    public double volcanoUnrest = 15;
    public long lastEruptionMinute = -100000;
    public int eruptionCount = 0;
    /** Days of ash fall left after an eruption. */
    public int ashDaysLeft = 0;
    public long lastRumbleMinute = -100000;

    // ------------------------------------------------------------------ X1

    /** The UV index right now: solar elevation (season + hour) cut by
     *  cloud cover, plus any flare boost. 0 at night, up to 12 at a
     *  cloudless tropical noon. */
    public static double uvIndex(Sim sim) {
        double hourFrac = sim.hourOfDay() + (sim.elapsedMinutes % 60) / 60.0;
        if (hourFrac < 6 || hourFrac > 18) return 0;
        double elev = Math.sin(Math.PI * (hourFrac - 6) / 12.0);
        if (elev <= 0) return 0;
        double seasonal = 1.0 + 0.25 * Math.sin(2 * Math.PI * sim.island.seasonDay / 365.0);
        double cloud = 1.0 - Math.min(0.8, sim.island.rainMmPerHour * 0.08)
                - (sim.island.storm ? 0.3 : 0);
        cloud = Math.max(0.15, cloud);
        double uv = 11.0 * elev * seasonal * cloud + sim.macro.flareBoost;
        return Body.clamp(uv, 0, UV_MAX);
    }

    /** Is this person outdoors (anywhere but the cave)? */
    public static boolean isOutdoors(Person p) {
        return p.location != Types.Place.CAVE;
    }

    /** Hourly sun/sky work, called once per hour from {@code Sim.hourly()}
     *  after the weather update: recompute UV, roll flares, burn and heat
     *  the people who are out in it, and — once a night — the stars. */
    public static void tickHourly(Sim sim) {
        long now = sim.elapsedMinutes;
        // Flare boost expires.
        if (sim.macro.flareEndMinute >= 0 && now >= sim.macro.flareEndMinute) {
            sim.macro.flareBoost = 0;
            sim.macro.flareEndMinute = -1;
        }
        sim.macro.currentUv = uvIndex(sim);
        int day = sim.dayNumber();
        if (sim.macro.uvMaxDay != day) {
            sim.macro.uvMaxDay = day;
            sim.macro.uvMaxToday = 0;
        }
        sim.macro.uvMaxToday = Math.max(sim.macro.uvMaxToday, sim.macro.currentUv);
        maybeFlare(sim);
        sunburnHourly(sim);
        // Once a night, at 21:00, the sky gets its line.
        if (sim.hourOfDay() == 21) nightSky(sim);
    }

    /** A solar flare: a line in the log, a harder white sun, a small UV
     *  spike for a day. It changes nothing on the island — there is no
     *  electronics to fry — and the log says so only by what people see. */
    public static void maybeFlare(Sim sim) {
        if (sim.macro.flareEndMinute >= 0) return; // one at a time
        if (!sim.rng.chance(FLARE_HOURLY_P)) return;
        long now = sim.elapsedMinutes;
        sim.macro.flareBoost = FLARE_UV_BOOST;
        sim.macro.flareEndMinute = now + FLARE_DURATION;
        sim.macro.lastFlareMinute = now;
        sim.log(now, EventLog.WEATHER, -1, Maturity.var(sim,
                "The sun was white and hard today, and the light hurt to look at. Nobody knew why.",
                "The sun flared brighter than usual at midday — a hard white glare off the sea.",
                "The light today was fierce and strange, the sun a white coin too bright to face."));
    }

    /** Test/probe entry: start a flare now (same effect as the roll). */
    public static void triggerFlare(Sim sim) {
        long now = sim.elapsedMinutes;
        sim.macro.flareBoost = FLARE_UV_BOOST;
        sim.macro.flareEndMinute = now + FLARE_DURATION;
        sim.macro.lastFlareMinute = now;
        sim.log(now, EventLog.WEATHER, -1,
                "The sun was white and hard today, and the light hurt to look at. Nobody knew why.");
    }

    /** UV-driven sunburn and heat. Replaces the old random hourly dice
     *  roll: the chance follows the actual sun (season + hour + cloud),
     *  clothing protects, and strong sun makes people sweat — thirst
     *  drains faster out in it. */
    public static void sunburnHourly(Sim sim) {
        double uv = sim.macro.currentUv;
        if (uv < 3) return; // too low to burn anyone
        long now = sim.elapsedMinutes;
        for (Person p : sim.people) {
            if (!p.alive || p.ageYears == 0) continue;
            if (!isOutdoors(p)) continue;
            double protection = 1 - Clothing.sunProtection(p) / 100.0;
            BodyCondition existing = p.body.getCondition(Types.ConditionType.SUNBURN);
            if (existing == null) {
                // At UV 10: ~0.12%/hour unprotected — a few sunburns a
                // season across the camp, not a daily plague.
                double chance = 0.0006 * (uv / 5.0) * protection;
                if (sim.rng.chance(chance)) {
                    p.body.addCondition(new BodyCondition(Types.ConditionType.SUNBURN,
                            BodyPart.SKIN, 25, now, "sunburn"));
                    p.body.damagePart(BodyPart.SKIN, 5);
                    sim.log(now, EventLog.HEALTH, p.id, Maturity.var(sim,
                            p.firstName + " got badly sunburned in the midday sun. Their shoulders are red and tender.",
                            p.firstName + " stayed out in the sun too long and burned. \"It feels like my skin is on fire,\" " + Phrasing.subj(p) + " said.",
                            p.firstName + " is sunburned — red across the nose and shoulders from the hard midday sun."));
                }
            } else if (uv >= UV_BURNS_FAST) {
                // Already burned and still out in it: it deepens.
                // v2.0 realism (data check 2026-12-09): people who live outdoors tan; a burn does not sit
                // at 99 for three hundred days. Deepens only while fresh.
                if (now - existing.onsetMinute < 3 * 1440) existing.severity = Math.min(60, existing.severity + 2);
            }
            // Heat: strong sun makes people sweat.
            if (uv >= UV_BURNS_FAST) {
                p.body.thirst = Body.clamp(p.body.thirst - 0.5, 0, 100);
                if (uv >= 10) p.body.thirst = Body.clamp(p.body.thirst - 0.5, 0, 100);
            }
        }
    }

    // ------------------------------------------------------------------ X2

    /** Is the sky clear enough to see stars tonight? */
    public static boolean starsVisible(Sim sim) {
        return sim.island.rainMmPerHour < 0.5 && !sim.island.storm;
    }

    /** Constellations high overhead tonight, by season. The island sits
     *  in the tropical Pacific, so the Southern Cross is up most of the
     *  year; the rest turn with the seasons. */
    public static List<String> visibleConstellations(Sim sim) {
        List<String> out = new ArrayList<>();
        int d = Calendar.dayOfYear(sim);
        if (d < 91) {
            out.add("Scorpius"); out.add("the Southern Cross"); out.add("Centaurus");
        } else if (d < 182) {
            out.add("the Southern Cross"); out.add("Libra"); out.add("Virgo");
        } else if (d < 273) {
            out.add("Sagittarius"); out.add("Aquila"); out.add("the Southern Cross");
        } else {
            out.add("Orion"); out.add("Gemini"); out.add("the Southern Cross");
        }
        return out;
    }

    /** One night-sky moment per clear night (30% of nights): constellations,
     *  the Milky Way, a shooting star, or a meteor shower — and the people
     *  telling time and making meaning by what they see. */
    public static void nightSky(Sim sim) {
        long now = sim.elapsedMinutes;
        if (!starsVisible(sim)) return;
        if (sim.macro.showerDaysLeft > 0) {
            // A shower night: the sky rains falling stars.
            if (sim.rng.chance(0.6)) {
                Person watcher = randomAwakeAdult(sim);
                sim.log(now, EventLog.WEATHER, watcher == null ? -1 : watcher.id, Maturity.var(sim,
                        "The sky rained falling stars all night — dozens of them, one after another. "
                        + "They called it " + sim.macro.showerName + ".",
                        "Falling stars kept crossing the sky. Someone made a wish on every one and would not say what for.",
                        "The meteor shower went on past midnight. Even the tired ones stayed up to watch."));
            }
            return;
        }
        if (!sim.rng.chance(0.30)) return;
        sim.macro.lastStarLogMinute = now;
        List<String> cons = visibleConstellations(sim);
        String high = cons.get(sim.rng.nextInt(cons.size()));
        Person watcher = randomAwakeAdult(sim);
        int watcherId = watcher == null ? -1 : watcher.id;
        String who = watcher == null ? "Someone" : watcher.firstName;
        int pick = sim.rng.nextInt(5);
        switch (pick) {
            case 0:
                sim.log(now, EventLog.WEATHER, watcherId,
                        "The sky was clear tonight, and " + high + " stood high over the sea.");
                break;
            case 1:
                // Telling time by the stars: no clocks, no phones.
                sim.log(now, EventLog.WEATHER, watcherId,
                        "By " + high + " it was " + (sim.hourOfDay() >= 18 ? "getting late" : "past midnight") + ", and still nobody slept. "
                        + who + " is learning to read the hour from the stars.");
                break;
            case 2:
                sim.log(now, EventLog.WEATHER, watcherId,
                        "The Milky Way spilled across the sky like spilled salt. "
                        + who + " lay awake watching it for a long time.");
                break;
            case 3:
                // Making meaning by it.
                sim.log(now, EventLog.WEATHER, watcherId, Maturity.var(sim,
                        who + " said the stars made the island feel smaller, and less lonely.",
                        who + " pointed out " + high + " to the others, low over the jungle. "
                        + "\"That one never moves,\" " + Phrasing.subj(sim.getPerson(watcherId)) + " said. \"That one is home now.\"",
                        who + " stared up at the stars and said, quietly, that somebody back home "
                        + "must be looking at the same ones."));
                break;
            default:
                // A single shooting star.
                sim.macro.lastMeteorMinute = now;
                sim.log(now, EventLog.WEATHER, watcherId,
                        "A shooting star crossed the sky. " + who
                        + " made a wish and did not say what it was.");
                break;
        }
    }

    /** A living adult who is awake (not asleep) — the one who notices the
     *  sky tonight. Null if nobody qualifies. */
    private static Person randomAwakeAdult(Sim sim) {
        List<Person> awake = new ArrayList<>();
        for (Person p : sim.people) {
            if (p.alive && !Realism.small(p) && p.activity != Types.Activity.SLEEP) awake.add(p);
        }
        if (awake.isEmpty()) return null;
        return awake.get(sim.rng.nextInt(awake.size()));
    }

    /** Test/probe entry: start a meteor shower for `nights` nights. */
    public static void startMeteorShower(Sim sim, String name, int nights) {
        sim.macro.showerName = name;
        sim.macro.showerDaysLeft = Math.max(1, nights);
    }

    // ------------------------------------------------------------- daily work

    /** Daily macro work, called once per day from {@code Sim.daily()}:
     *  climate years and spells, sunspot drift, meteor-shower rolls,
     *  quakes (and aftershocks), tsunamis, and the volcano. */
    public static void tickDaily(Sim sim) {
        climateDaily(sim);
        sunspotDaily(sim);
        showerDaily(sim);
        quakeDaily(sim);
        tsunamiDaily(sim);
        volcanoDaily(sim);
        ashDaily(sim);
    }

    // ------------------------------------------------------------------ X5

    /** Roll the climate regime for a new island year, with year-to-year
     *  memory: six years in ten, the year is like the last one. A wet
     *  year rains more and runs cooler; a dry year rains less and runs
     *  hotter — see {@link #rainMultiplier} and {@link #tempDelta}, which
     *  the weather reads. Spells are rolled every day, independently of
     *  the year roll. */
    public static void climateDaily(Sim sim) {
        int year = Calendar.yearOf(sim);
        if (sim.macro.climateRegimeYear != year) {
            sim.macro.climateRegimeYear = year;
            if (year > 1) {
                if (!sim.rng.chance(0.6)) {
                    double roll = sim.rng.nextDouble();
                    sim.macro.climateRegime = roll < 0.3 ? 1 : (roll < 0.7 ? 0 : -1);
                }
                sim.macro.climateStrength = sim.rng.range(0.7, 1.3);
                long now = sim.elapsedMinutes;
                // v1.6 group 7: an extreme year type rides on the regime —
                // a hurricane season on a wet year, a drought year on a
                // dry one, either rarely on an ordinary year. It is one
                // more year-scale term in the shared accessors, not a
                // fifth climate.
                sim.macro.yearTypeYear = year;
                double extremeRoll = sim.rng.nextDouble();
                int newType = 0;
                if (sim.macro.climateRegime == -1) {
                    if (extremeRoll < 0.35) newType = 2;
                } else if (sim.macro.climateRegime == 1) {
                    if (extremeRoll < 0.35) newType = 1;
                } else {
                    if (extremeRoll < 0.05) newType = 2;
                    else if (extremeRoll < 0.10) newType = 1;
                }
                sim.macro.yearType = newType;
                if (newType == 1) {
                    sim.macro.hurricaneSeasonCount++;
                    sim.macro.lastHurricaneMinute = now;
                } else if (newType == 2) {
                    sim.macro.droughtYearCount++;
                    sim.macro.lastDroughtMinute = now;
                }
                String line;
                switch (sim.macro.climateRegime) {
                    case 1:
                        line = "The new year turns wet — the rains have come early and they mean to stay.";
                        break;
                    case -1:
                        line = "The new year turns dry. The old hands among them can feel it in the air.";
                        break;
                    default:
                        line = "The new year turns out ordinary — rain enough, sun enough, nothing to fear from the sky.";
                        break;
                }
                // v1.6 group 7: name the extreme year at the year start.
                if (sim.macro.yearType == 1) {
                    line += " It will be a hurricane season — the old hands watch the horizon and count the storms.";
                } else if (sim.macro.yearType == 2) {
                    line += " It will be a drought year — every drop of water will count.";
                }
                sim.log(now, EventLog.WEATHER, -1, line);
            }
        }
        // Multi-week spells inside the year: when no spell is running,
        // one starts about 6% of days (a gap of ~17 days on average)
        // and lasts 1–3 weeks, so spells cover roughly half the days —
        // present, but with real gaps between them. A dry spell is
        // drier, not a drought: at 0.75× rain it strains the water
        // without collapsing it (measured: 0.6× over a month wiped the
        // camp in the 180-day probe, 0.75× does not).
        if (sim.macro.spellDaysLeft > 0) {
            sim.macro.spellDaysLeft--;
            if (sim.macro.spellDaysLeft == 0) {
                sim.log(sim.elapsedMinutes, EventLog.WEATHER, -1,
                        sim.macro.spell == 1
                                ? "The long wet spell has finally broken. The sky is drying out."
                                : "The dry spell has broken at last — rain on the leaves again.");
                sim.macro.spell = 0;
            }
        } else if (sim.rng.chance(0.06)) {
            boolean wetSpell = sim.macro.climateRegime >= 0
                    ? sim.rng.chance(0.6) : sim.rng.chance(0.3);
            sim.macro.spell = wetSpell ? 1 : -1;
            sim.macro.spellDaysLeft = sim.rng.nextInt(7, 21);
            sim.macro.spellDaysTotal = sim.macro.spellDaysLeft;
            // v1.8.12 W2 (deep gap 8): these lines fire on day 1 of the
            // spell, so they must describe a spell BEGINNING — the old
            // lines claimed weeks already past ("No rain for weeks now")
            // on the morning the spell started.
            sim.log(sim.elapsedMinutes, EventLog.WEATHER, -1,
                    wetSpell
                            ? "Rain, and more rain behind it — a wet spell is setting in."
                            : "The rain has stopped, and the sky looks set to stay dry — a dry spell is beginning.");
        }
    }

    /** Rain multiplier for the weather: wet year 1.6×, dry year 0.5×,
     *  times this year's strength, times the current spell, times the
     *  year type (v1.6 group 7: hurricane season 1.6×, drought year
     *  0.5×). One product, each term once — the island-systems weather
     *  regimes read this same number. Overall Macro-year range
     *  0.13–4.2× (was 0.26–2.6× before the year type); the rain chance
     *  in {@code Sim.updateWeather} is capped, so a wet hurricane
     *  season is a monsoon, not rain every hour. The year-type terms
     *  are deliberately strong (1.6×/0.5×, not 1.3×/0.6×): the wet
     *  season already saturates the rain-chance cap, so a weaker term
     *  would be invisible in the totals — measured in ProbeV16Outside,
     *  where the dry-season hours separate cleanly. */
    public static double rainMultiplier(Sim sim) {
        double m = 1.0;
        if (sim.macro.climateRegime == 1) m = 1.6;
        else if (sim.macro.climateRegime == -1) m = 0.5;
        m *= sim.macro.climateStrength;
        if (sim.macro.spell == 1) m *= 1.25;
        else if (sim.macro.spell == -1) m *= 0.75;
        // v1.6 group 7: the year type is one more year-scale term here.
        if (sim.macro.yearType == 1) m *= 1.6;
        else if (sim.macro.yearType == 2) m *= 0.5;
        return m;
    }

    /** Temperature shift for the weather: a dry year runs a degree
     *  hotter, a wet year half a degree cooler, spells on top — and
     *  (v1.6 group 7) a hurricane season half a degree cooler still, a
     *  drought year almost a degree hotter still. */
    public static double tempDelta(Sim sim) {
        double d = 0;
        if (sim.macro.climateRegime == -1) d = 1.0;
        else if (sim.macro.climateRegime == 1) d = -0.5;
        if (sim.macro.spell == -1) d += 0.3;
        else if (sim.macro.spell == 1) d -= 0.3;
        // v1.6 group 7: the year type is one more year-scale term here.
        if (sim.macro.yearType == 1) d -= 0.5;
        else if (sim.macro.yearType == 2) d += 0.8;
        return d;
    }

    /** True while the current island year is a hurricane season. */
    public static boolean hurricaneSeason(Sim sim) {
        return sim.macro.yearType == 1;
    }

    /** True while the current island year is a drought year. */
    public static boolean droughtYear(Sim sim) {
        return sim.macro.yearType == 2;
    }

    // ------------------------------------------------------- X1: sunspots

    /** Sunspot drift: solar activity wanders slowly, and when it runs
     *  high someone eventually notices the dark spots on the sun. */
    public static void sunspotDaily(Sim sim) {
        sim.macro.solarActivity = Body.clamp(sim.macro.solarActivity + sim.rng.range(-2, 2.5), 5, 95);
        if (sim.macro.solarActivity > 70
                && sim.elapsedMinutes - sim.macro.lastSunspotLogMinute > 30 * Sim.DAY_MINUTES
                && sim.rng.chance(0.3)) {
            sim.macro.lastSunspotLogMinute = sim.elapsedMinutes;
            sim.log(sim.elapsedMinutes, EventLog.WEATHER, -1,
                    "There are dark spots on the face of the sun today. Grace watched them through "
                    + "a smoked leaf and said she had read about them once, in a book, long ago.");
        }
    }

    // ------------------------------------------------- X2: meteor showers

    /** Roll a meteor shower (a few nights a year), and count one down. */
    public static void showerDaily(Sim sim) {
        if (sim.macro.showerDaysLeft > 0) {
            sim.macro.showerDaysLeft--;
            if (sim.macro.showerDaysLeft == 0) {
                sim.log(sim.elapsedMinutes, EventLog.WEATHER, -1,
                        "The falling stars have stopped. The sky is ordinary again.");
            }
            return;
        }
        if (sim.rng.chance(SHOWER_DAILY_P)) {
            sim.macro.showerName = SHOWER_NAMES[sim.rng.nextInt(SHOWER_NAMES.length)];
            sim.macro.showerDaysLeft = sim.rng.nextInt(1, 3);
            sim.log(sim.elapsedMinutes, EventLog.WEATHER, -1,
                    "Tonight the sky will rain falling stars — " + sim.macro.showerName
                    + " is coming, and it will last a few nights.");
        }
    }

    // ------------------------------------------------------------------ X3

    /** Daily quake roll, plus aftershocks while they last. */
    public static void quakeDaily(Sim sim) {
        if (sim.macro.aftershockDaysLeft > 0) {
            sim.macro.aftershockDaysLeft--;
            if (sim.rng.chance(0.15)) {
                triggerQuake(sim, sim.rng.range(3.0, 4.5));
                return;
            }
        }
        if (sim.rng.chance(QUAKE_DAILY_P)) {
            double mag = 4.0 + sim.rng.range(0, 3.0);
            if (sim.rng.chance(0.12)) mag += 1.5; // the rare big one
            mag = Math.min(mag, 7.8);
            triggerQuake(sim, mag);
        }
    }

    /** A quake of the given magnitude. Public so the probe can stage one.
     *  Consequences scale with magnitude: a tremor is a line in the log;
     *  a strong quake damages structures and shifts the spring; a great
     *  quake can bring a shelter down on someone and change the beach.
     *  A great quake can also pull the sea back — a tsunami may follow. */
    public static void triggerQuake(Sim sim, double magnitude) {
        long now = sim.elapsedMinutes;
        sim.macro.quakeCount++;
        sim.macro.lastQuakeMinute = now;
        sim.macro.lastQuakeMagnitude = magnitude;
        sim.macro.volcanoUnrest = Body.clamp(sim.macro.volcanoUnrest + (magnitude >= 6 ? 20 : 8), 0, 100);
        if (magnitude >= 6) sim.macro.aftershockDaysLeft = sim.rng.nextInt(1, 3);

        if (magnitude < 5) {
            sim.log(now, EventLog.WEATHER, -1, Maturity.var(sim,
                    "The ground trembled under their feet for a few seconds, then was still.",
                    "A small earthquake — the ground shivered, the birds went up all at once, and then it was over.",
                    "The earth moved, just a little. Everyone stopped what they were doing and looked at each other."));
            return;
        }
        if (magnitude < 6) {
            damageStructures(sim, 10, 25, "the earthquake");
            sim.island.addResource(Types.Resource.FRESH_WATER, -100);
            sim.log(now, EventLog.WEATHER, -1, Maturity.var(sim,
                    "A strong earthquake shook the island. The spring runs cloudy now, and everything in camp rattles.",
                    "The ground rolled under them for what felt like a minute. The spring water has gone milky with silt."));
            return;
        }
        // A great quake: structures take a hard hit, someone may be hurt,
        // the beach itself changes.
        damageStructures(sim, 25, 55, "the earthquake");
        sim.island.addResource(Types.Resource.FRESH_WATER, -200);
        List<Person> hurt = pickRandomAliveAdults(sim, magnitude >= 7 ? 2 : 1);
        for (Person p : hurt) hurtPerson(sim, p, magnitude);
        boolean shelterDown = collapseWeakestShelter(sim);
        sim.log(now, EventLog.WEATHER, -1, Maturity.var(sim,
                "A great earthquake tore through the island. The ground heaved, trees swayed like grass, "
                + "and when it stopped nothing in camp was where it had been.",
                "The earth rose and fell under their feet. It went on and on, and when it ended the beach "
                + "was a different shape — a new shelf of sand where the water used to come in."));
        if (shelterDown) {
            sim.log(now, EventLog.WEATHER, -1,
                    "One of the shelters came down in the quake. It is a pile of branches and thatch now.");
        }
        // A great quake can pull the sea back.
        if (magnitude >= 7.0 && sim.rng.chance(0.25)) {
            sim.log(now, EventLog.WEATHER, -1,
                    "And then the sea pulled back from the beach — farther than anyone has ever seen it go.");
            triggerTsunami(sim);
        }
    }

    /** Damage every structure by a random amount in range; destroyed ones
     *  are removed and named in the log. Returns how many were destroyed. */
    private static int damageStructures(Sim sim, double minDamage, double maxDamage, String cause) {
        int destroyed = 0;
        List<Structure> gone = new ArrayList<>();
        for (Structure s : sim.island.structures) {
            s.condition = Body.clamp(s.condition - sim.rng.range(minDamage, maxDamage), 0, 100);
            if (s.condition <= 0) gone.add(s);
        }
        for (Structure s : gone) {
            sim.island.structures.remove(s);
            destroyed++;
        }
        if (destroyed > 0) {
            StringBuilder names = new StringBuilder();
            for (int i = 0; i < gone.size(); i++) {
                if (i > 0) names.append(i == gone.size() - 1 ? " and " : ", ");
                names.append("the ").append(gone.get(i).type.name().toLowerCase().replace('_', ' '));
            }
            sim.log(sim.elapsedMinutes, EventLog.SHELTER, -1,
                    cause.substring(0, 1).toUpperCase() + cause.substring(1)
                    + " destroyed " + names + ".");
        }
        return destroyed;
    }

    /** Bring down the weakest shelter or lean-to, if there is one. */
    private static boolean collapseWeakestShelter(Sim sim) {
        Structure weakest = null;
        for (Structure s : sim.island.structures) {
            if (s.type != Types.StructureType.SHELTER && s.type != Types.StructureType.LEAN_TO) continue;
            if (weakest == null || s.condition < weakest.condition) weakest = s;
        }
        if (weakest == null) return false;
        sim.island.structures.remove(weakest);
        return true;
    }

    /** Hurt one person in a quake: a bruise usually, a broken shin
     *  sometimes, and — only in a great quake, only rarely — death when a
     *  shelter comes down on them. */
    private static void hurtPerson(Sim sim, Person p, double magnitude) {
        long now = sim.elapsedMinutes;
        if (magnitude >= 7.0 && sim.rng.chance(0.15)) {
            sim.die(p, Types.DeathCause.INJURY,
                    "was crushed when a shelter came down in the earthquake");
            return;
        }
        if (sim.rng.chance(0.3)) {
            BodyPart shin = sim.rng.chance(0.5) ? BodyPart.SHIN_LEFT : BodyPart.SHIN_RIGHT;
            p.body.damagePart(shin, 25);
            p.body.addCondition(new BodyCondition(Types.ConditionType.FRACTURE, shin,
                    sim.rng.nextInt(35, 46), now, "shin broken in the earthquake"));
            sim.log(now, EventLog.HEALTH, p.id, InjuryEvents.quakeFractureLine(sim, p, shin));
        } else {
            BodyPart part = sim.rng.chance(0.5) ? BodyPart.CHEST : BodyPart.UPPER_ARM_LEFT;
            p.body.damagePart(part, 10);
            p.body.addCondition(new BodyCondition(Types.ConditionType.BRUISE, part,
                    sim.rng.nextInt(25, 41), now, "bruised in the earthquake"));
            sim.log(now, EventLog.HEALTH, p.id,
                    p.firstName + " was knocked down in the quake and came up bruised and shaken.");
        }
    }

    /** Up to `n` random living adults. */
    private static List<Person> pickRandomAliveAdults(Sim sim, int n) {
        List<Person> alive = new ArrayList<>();
        for (Person p : sim.people) if (p.alive && !Realism.small(p)) alive.add(p);
        List<Person> out = new ArrayList<>();
        while (!alive.isEmpty() && out.size() < n) {
            out.add(alive.remove(sim.rng.nextInt(alive.size())));
        }
        return out;
    }

    // ------------------------------------------------------------------ X4

    /** Daily tsunami roll — the rarest roll in the engine. */
    public static void tsunamiDaily(Sim sim) {
        if (sim.rng.chance(TSUNAMI_DAILY_P)) triggerTsunami(sim);
    }

    /** A tsunami hits the beach camp. Public so the probe can stage one.
     *  The wave takes beach structures, most of the food stores and the
     *  fire; people caught on the beach are hurt or drowned, people on
     *  high ground are untouched. At most two deaths — devastating, not
     *  a wipe. */
    public static void triggerTsunami(Sim sim) {
        long now = sim.elapsedMinutes;
        sim.macro.tsunamiCount++;
        sim.macro.lastTsunamiMinute = now;
        sim.log(now, EventLog.WEATHER, -1,
                "The sea pulled back from the beach, farther than anyone has ever seen it go — "
                + "and then a wall of water came over the beach camp.");
        // Beach structures: the wave takes most of them. Damage 90–140
        // against a full-condition structure destroys it four times in
        // five; a battered one is gone for certain.
        List<Structure> gone = new ArrayList<>();
        for (Structure s : sim.island.structures) {
            if (s.place != Types.Place.BEACH) continue;
            s.condition = Body.clamp(s.condition - sim.rng.range(90, 140), 0, 100);
            if (s.condition <= 0) gone.add(s);
        }
        for (Structure s : gone) sim.island.structures.remove(s);
        if (!gone.isEmpty()) {
            StringBuilder names = new StringBuilder();
            for (int i = 0; i < gone.size(); i++) {
                if (i > 0) names.append(i == gone.size() - 1 ? " and " : ", ");
                names.append("the ").append(gone.get(i).type.name().toLowerCase().replace('_', ' '));
            }
            sim.log(now, EventLog.SHELTER, -1,
                    "The wave took " + names + ". What it left behind is broken timber and salt water.");
        }
        // The fire is drowned; the stores are mostly washed away.
        if (sim.island.fireLit) {
            sim.island.fireLit = false;
            sim.island.fireIntensity = 0;
            sim.log(now, EventLog.FIRE, -1, "The wave drowned the fire. There is nothing left of it but wet ash.");
        }
        int mealsBefore = (int) sim.island.totalMeals(now);
        for (FoodItem f : new ArrayList<>(sim.island.foodStores)) {
            f.meals *= 0.3;
            f.litres *= 0.3;
            if (f.meals <= 0 && f.litres <= 0) sim.island.foodStores.remove(f);
        }
        sim.island.salvageMealsLeft = 0;
        sim.island.salvageWaterLitresLeft = 0;
        int mealsAfter = (int) sim.island.totalMeals(now);
        if (mealsBefore > mealsAfter) {
            sim.log(now, EventLog.FOOD, -1,
                    "The wave washed through the food stores. " + (mealsBefore - mealsAfter)
                    + " meals are gone, carried back out to sea.");
        }
        // The shallows are scoured; shellfish are scattered up the beach.
        sim.island.addResource(Types.Resource.FISH, -sim.island.resource(Types.Resource.FISH) * 0.5);
        sim.island.addResource(Types.Resource.SHELLFISH, 30);
        // People: the beach is dangerous, high ground is safe.
        int deaths = 0;
        for (Person p : new ArrayList<>(sim.people)) {
            if (!p.alive || p.ageYears == 0) continue;
            if (p.location != Types.Place.BEACH) continue;
            boolean weak = p.body.overallHealth() < 50 || p.body.energy < 20;
            boolean alone = sim.countAliveNear(p, Types.Place.BEACH) <= 1;
            if (weak && alone && deaths < 2 && sim.rng.chance(0.5)) {
                sim.die(p, Types.DeathCause.DROWNING,
                        "was caught on the beach when the wave came and did not come back");
                deaths++;
            } else if (sim.rng.chance(0.5)) {
                BodyPart part = sim.rng.chance(0.5) ? BodyPart.CHEST : BodyPart.UPPER_ARM_LEFT;
                p.body.damagePart(part, 15);
                p.body.addCondition(new BodyCondition(Types.ConditionType.BRUISE, part,
                        sim.rng.nextInt(30, 46), now, "battered by the wave"));
                sim.log(now, EventLog.HEALTH, p.id, InjuryEvents.surgeWaveLine(sim, p));
            } else {
                sim.log(now, EventLog.HEALTH, p.id,
                        p.firstName + " ran for high ground ahead of the wave and made it, soaked and shaking.");
            }
        }
        for (Person p : sim.people) {
            if (!p.alive) continue;
            if (p.location != Types.Place.BEACH) {
                // Those on high ground watched it happen.
                p.mind.hope = Mind.clamp(p.mind.hope - 8);
                p.mind.morale = Mind.clamp(p.mind.morale - 5);
            }
        }
        sim.log(now, EventLog.WEATHER, -1,
                "When the water went back out, the beach was a different shape — and the camp was mostly gone.");
    }

    // ------------------------------------------------------------------ X6

    /** Volcano drift: unrest is mean-reverting — it wanders back toward
     *  quiet (15) on its own, and only a big quake pushes it up. When it
     *  runs high the volcano rumbles; an eruption is a once-in-decades
     *  event (about once in 25 years at baseline unrest, more often
     *  while the ground is still unsettled after a quake). */
    public static void volcanoDaily(Sim sim) {
        sim.macro.volcanoUnrest = Body.clamp(
                sim.macro.volcanoUnrest + (15 - sim.macro.volcanoUnrest) * 0.002
                        + sim.rng.range(-0.3, 0.3), 5, 100);
        if (sim.macro.volcanoUnrest > 60
                && sim.elapsedMinutes - sim.macro.lastRumbleMinute > 7 * Sim.DAY_MINUTES
                && sim.rng.chance(0.2)) {
            sim.macro.lastRumbleMinute = sim.elapsedMinutes;
            sim.log(sim.elapsedMinutes, EventLog.WEATHER, -1, Maturity.var(sim,
                    "The ground rumbled deep under the island, like something turning over in its sleep. "
                    + "The old cone above the jungle stood quiet against the sky.",
                    "A low rumble rolled down from the old volcano. Nobody said anything for a while.",
                    "The island grumbled in its sleep. The volcano has been quiet for years — but it is still there."));
        }
        // Eruption: ~once in 25 years at baseline unrest, ~once in 4 years
        // at full unrest. Unrest almost never sits at full, so in practice
        // this is a once-in-decades event.
        double p = 0.00002 + (sim.macro.volcanoUnrest / 100.0) * 0.0006;
        if (sim.rng.chance(p)) triggerEruption(sim);
    }

    /** An eruption. Public so the probe can stage one. Ash falls for
     *  days, fruit and herbs are damaged, a few people cough on the ash,
     *  and the unrest spends itself. */
    public static void triggerEruption(Sim sim) {
        long now = sim.elapsedMinutes;
        sim.macro.eruptionCount++;
        sim.macro.lastEruptionMinute = now;
        sim.macro.volcanoUnrest = 10;
        sim.macro.ashDaysLeft = 2 + sim.rng.nextInt(6); // 2–7 days of ash
        sim.log(now, EventLog.WEATHER, -1,
                "The old volcano woke. A column of ash and fire rose over the jungle and the sky went dark at noon.");
        sim.log(now, EventLog.WEATHER, -1,
                "Ash fell like grey snow over the whole island, coating the leaves and the roofs and everything left outside.");
        sim.island.addResource(Types.Resource.FRUIT, -sim.island.resource(Types.Resource.FRUIT) * 0.4);
        sim.island.addResource(Types.Resource.HERBS, -sim.island.resource(Types.Resource.HERBS) * 0.3);
        sim.island.addResource(Types.Resource.FIREWOOD, -sim.island.resource(Types.Resource.FIREWOOD) * 0.1);
        List<Person> coughers = pickRandomAliveAdults(sim, 2);
        for (Person p : coughers) {
            p.body.addCondition(new BodyCondition(Types.ConditionType.ILLNESS, null,
                    sim.rng.nextInt(15, 26), now, "breathing ash"));
            sim.log(now, EventLog.HEALTH, p.id,
                    p.firstName + " is coughing on the ash. Every breath tastes of it.");
        }
        for (Person p : sim.people) {
            if (p.alive) {
                p.mind.hope = Mind.clamp(p.mind.hope - 5);
                p.mind.morale = Mind.clamp(p.mind.morale - 3);
            }
        }
    }

    /** While ash falls: a little more fruit is lost each day, and the sky
     *  stays grey. */
    public static void ashDaily(Sim sim) {
        if (sim.macro.ashDaysLeft <= 0) return;
        sim.macro.ashDaysLeft--;
        sim.island.addResource(Types.Resource.FRUIT, -3);
        if (sim.macro.ashDaysLeft > 0 && sim.rng.chance(0.5)) {
            sim.log(sim.elapsedMinutes, EventLog.WEATHER, -1,
                    "Ash is still falling. The sun is a dull red disc behind the haze.");
        }
    }

    // ------------------------------------------------------- front-page lines

    /** UV right now, in plain words, for the front page. */
    public static String uvSummary(Sim sim) {
        if (sim.isNight()) return "Night — the sun is down.";
        double uv = sim.macro.currentUv;
        String level = uv < 3 ? "low" : uv < 6 ? "moderate" : uv < 8 ? "high"
                : uv < 10 ? "very high" : "extreme";
        String s = "UV " + (int) Math.round(uv) + " — " + level + ".";
        if (uv >= UV_BURNS_FAST) s += " Shade at midday or burn.";
        if (sim.macro.flareEndMinute >= 0) s += " The sun is flaring bright today.";
        return s;
    }

    /** The night sky right now, in plain words, for the front page. */
    public static String nightSkySummary(Sim sim) {
        if (!sim.isNight()) return "The stars are out of sight in the daylight.";
        if (!starsVisible(sim)) return "Clouds hide the stars tonight.";
        List<String> cons = visibleConstellations(sim);
        String s = "Clear sky — " + cons.get(0) + " is high overhead.";
        if (sim.macro.showerDaysLeft > 0) {
            s += " " + sim.macro.showerName + " is falling tonight.";
        }
        return s;
    }

    /** Sun and sky in one line for the front page. */
    public static String skySummary(Sim sim) {
        if (sim.macro.ashDaysLeft > 0) return "The sky is grey with ash from the volcano.";
        if (sim.isNight()) return nightSkySummary(sim);
        return uvSummary(sim);
    }

    /** The climate year in plain words, for the front page. */
    public static String climateSummary(Sim sim) {
        String year = "Year " + Calendar.yearOf(sim) + " — ";
        String regime = sim.macro.climateRegime == 1 ? "a wet year, the rains generous"
                : sim.macro.climateRegime == -1 ? "a dry year, the rains thin"
                : "an ordinary year for rain";
        String s = year + regime + ".";
        // v1.8.12 W2 (deep gap 8): no "weeks" claim before the spell is
        // 14 days old, and no "settled in" on its first day — the age
        // comes from spellDaysTotal minus days left.
        int spellAge = sim.macro.spellAgeDays();
        if (sim.macro.spell == 1) {
            s += spellAge == 0 ? " A wet spell is setting in."
                    : " A wet spell has settled in.";
        } else if (sim.macro.spell == -1) {
            if (spellAge >= 14) s += " A dry spell — no rain for weeks.";
            else if (spellAge == 0) s += " A dry spell is beginning.";
            else s += " A dry spell — day after day without rain.";
        }
        // v1.6 group 7: name the extreme year on the front page too.
        if (sim.macro.yearType == 1) s += " A hurricane season — storms will come.";
        else if (sim.macro.yearType == 2) s += " A drought year — the rains are thin.";
        return s;
    }

    /** The volcano in plain words, for the front page. */
    public static String volcanoSummary(Sim sim) {
        if (sim.macro.ashDaysLeft > 0) return "The volcano has erupted — ash is falling.";
        if (sim.macro.volcanoUnrest > 60) return "The old volcano is restless. The ground has been rumbling.";
        return "The old volcano sleeps above the jungle.";
    }

    // ------------------------------------------------------------- persistence

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        m.put("currentUv", currentUv);
        m.put("uvMaxToday", uvMaxToday);
        m.put("uvMaxDay", uvMaxDay);
        m.put("flareBoost", flareBoost);
        m.put("flareEndMinute", flareEndMinute);
        m.put("lastFlareMinute", lastFlareMinute);
        m.put("solarActivity", solarActivity);
        m.put("lastSunspotLogMinute", lastSunspotLogMinute);
        m.put("showerDaysLeft", showerDaysLeft);
        m.put("showerName", showerName);
        m.put("lastStarLogMinute", lastStarLogMinute);
        m.put("lastMeteorMinute", lastMeteorMinute);
        m.put("lastQuakeMinute", lastQuakeMinute);
        m.put("lastQuakeMagnitude", lastQuakeMagnitude);
        m.put("quakeCount", quakeCount);
        m.put("aftershockDaysLeft", aftershockDaysLeft);
        m.put("lastTsunamiMinute", lastTsunamiMinute);
        m.put("tsunamiCount", tsunamiCount);
        m.put("climateRegime", climateRegime);
        m.put("climateRegimeYear", climateRegimeYear);
        m.put("climateStrength", climateStrength);
        m.put("spell", spell);
        m.put("spellDaysLeft", spellDaysLeft);
        m.put("spellDaysTotal", spellDaysTotal);
        // v1.6 group 7: year types (hurricane season / drought year).
        m.put("yearType", yearType);
        m.put("yearTypeYear", yearTypeYear);
        m.put("hurricaneSeasonCount", hurricaneSeasonCount);
        m.put("droughtYearCount", droughtYearCount);
        m.put("lastHurricaneMinute", lastHurricaneMinute);
        m.put("lastDroughtMinute", lastDroughtMinute);
        m.put("volcanoUnrest", volcanoUnrest);
        m.put("lastEruptionMinute", lastEruptionMinute);
        m.put("eruptionCount", eruptionCount);
        m.put("ashDaysLeft", ashDaysLeft);
        m.put("lastRumbleMinute", lastRumbleMinute);
        return m;
    }

    public void fromJson(Map<String, Object> m) {
        currentUv = Json.num(m, "currentUv", 0);
        uvMaxToday = Json.num(m, "uvMaxToday", 0);
        uvMaxDay = Json.integer(m, "uvMaxDay", -1);
        flareBoost = Json.num(m, "flareBoost", 0);
        flareEndMinute = Json.lng(m, "flareEndMinute", -1);
        lastFlareMinute = Json.lng(m, "lastFlareMinute", -100000);
        solarActivity = Json.num(m, "solarActivity", 40);
        lastSunspotLogMinute = Json.lng(m, "lastSunspotLogMinute", -100000);
        showerDaysLeft = Json.integer(m, "showerDaysLeft", 0);
        showerName = Json.str(m, "showerName", "");
        lastStarLogMinute = Json.lng(m, "lastStarLogMinute", -100000);
        lastMeteorMinute = Json.lng(m, "lastMeteorMinute", -100000);
        lastQuakeMinute = Json.lng(m, "lastQuakeMinute", -100000);
        lastQuakeMagnitude = Json.num(m, "lastQuakeMagnitude", 0);
        quakeCount = Json.integer(m, "quakeCount", 0);
        aftershockDaysLeft = Json.integer(m, "aftershockDaysLeft", 0);
        lastTsunamiMinute = Json.lng(m, "lastTsunamiMinute", -100000);
        tsunamiCount = Json.integer(m, "tsunamiCount", 0);
        climateRegime = Json.integer(m, "climateRegime", 0);
        climateRegimeYear = Json.integer(m, "climateRegimeYear", 1);
        climateStrength = Json.num(m, "climateStrength", 1.0);
        spell = Json.integer(m, "spell", 0);
        spellDaysLeft = Json.integer(m, "spellDaysLeft", 0);
        spellDaysTotal = Json.integer(m, "spellDaysTotal", spellDaysLeft);
        // v1.6 group 7: a v1.5 save has no year-type keys — it loads as
        // an ordinary year, and the next year start rolls one.
        yearType = Json.integer(m, "yearType", 0);
        yearTypeYear = Json.integer(m, "yearTypeYear", 1);
        hurricaneSeasonCount = Json.integer(m, "hurricaneSeasonCount", 0);
        droughtYearCount = Json.integer(m, "droughtYearCount", 0);
        lastHurricaneMinute = Json.lng(m, "lastHurricaneMinute", -100000);
        lastDroughtMinute = Json.lng(m, "lastDroughtMinute", -100000);
        volcanoUnrest = Json.num(m, "volcanoUnrest", 15);
        lastEruptionMinute = Json.lng(m, "lastEruptionMinute", -100000);
        eruptionCount = Json.integer(m, "eruptionCount", 0);
        ashDaysLeft = Json.integer(m, "ashDaysLeft", 0);
        lastRumbleMinute = Json.lng(m, "lastRumbleMinute", -100000);
    }
}
