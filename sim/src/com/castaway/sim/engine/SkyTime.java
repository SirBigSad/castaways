package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * v1.8 group 2 — Sky and deep time.
 *
 * <p>Spec: DESIGN.md "## v1.8 — design", section G2. What the camp sees
 * when it looks up, and what the island does on timescales longer than a
 * life: eclipses on a seeded schedule (lunar more often than solar),
 * comets that hang in the sky for weeks, meteor showers named after the
 * season, solstices kept as holy days (a festival, with FaithArt hooks
 * that READ {@link FaithArt} state and never write it), celestial
 * navigation (a named skill, learned by watching the sky and by sailing,
 * that improves BeyondIsland trip outcomes through
 * {@link #tripRiskFactor} — the wiring into BeyondIsland's trip roll is
 * the coordinator's one-line integration), climate epochs (multi-year
 * wet/dry spells that shift rainfall and harvests a little, exposed as
 * {@link #rainMultiplier} / {@link #fruitMultiplier} for the coordinator
 * to wire into {@code Sim.updateWeather} the way Macro's accessors are
 * wired), sea level (a slow rise that can flood the beach or, staged,
 * lay down new sand), a fifty-year storm, the volcano stirring
 * (smoke, tremors, ash — built on Macro's unrest, read-only, with the
 * eruption itself still Macro's), and new land (an islet that rises
 * after an eruption or a great stirring).
 *
 * <p>Timescale honesty: colonies live 10-12 years in live play, so the
 * short-cycle events (meteor showers, solstices, lunar eclipses,
 * comets) are tuned to fire in a single live year, while the long-cycle
 * events (fifty-year storm, volcano stirring, new land, sea-level
 * change) are staged-provable: their state moves only in
 * {@link #tickDaily}, so a 50-year proof drives the daily tick 18,250
 * times with the clock advanced (see ProbeV18SkyTime), and every one
 * of them also has a staged entry point that fires it in a live run.
 * A real minute-by-minute 50-year advance is not run in-probe: a
 * 365-day advance already takes minutes on this box, so 50 years
 * would take hours.
 *
 * <p>All chance rolls flow through {@code sim.skyTimeRng}, never
 * {@code sim.rng} — this group never re-rolls the world's luck. All
 * text goes through {@link Phrasing} variant pools + {@link Sim#log},
 * so the uniqueness guard applies. Sleep coherence (v1.7.3): every
 * line this group writes is either camp-level (-1) or attributed to a
 * person checked awake at 09:00; night phenomena are morning
 * observations ("last night ..."), never attributed to a sleeper.
 * {@link #tickHourly} only holds the storm flag for the storm day.
 *
 * <p>Called once a day at 09:00 from {@code Sim.daytimeDaily()} when
 * {@code V18_G2_SKY_TIME} is true. State lives on {@link Sim#skyTime}
 * and persists in JSON with tolerant defaults — a v1.7.6 save loads
 * with the sky unstarted and the schedules roll from the seed.
 */
public final class SkyTime {

    // ------------------------------------------------------------ tuning
    /** Lunar eclipse gap after one fires: 120-210 days. */
    static final int LUNAR_GAP_MIN = 120;
    static final int LUNAR_GAP_SPAN = 90;
    /** Solar eclipse gap after one fires: 400-900 days. */
    static final int SOLAR_GAP_MIN = 400;
    static final int SOLAR_GAP_SPAN = 500;
    /** First lunar eclipse: 45-135 days in. First solar: 200-600 days in. */
    static final int FIRST_LUNAR_MIN = 45;
    static final int FIRST_LUNAR_SPAN = 90;
    static final int FIRST_SOLAR_MIN = 200;
    static final int FIRST_SOLAR_SPAN = 400;
    /** Meteor shower gap after one ends: 85-135 days (~3 a year). */
    static final int METEOR_GAP_MIN = 85;
    static final int METEOR_GAP_SPAN = 50;
    /** Fifty-year storm: scheduled 33-49 years after the start, then again. */
    static final int STORM_GAP_MIN = 12000;
    static final int STORM_GAP_SPAN = 6000;
    /** Comet: daily chance to appear when none is visible (~once/250d). */
    static final double COMET_DAILY_CHANCE = 0.004;
    /** Comet visible nights: 14-28. Meteor shower nights: 2-3. */
    static final int COMET_NIGHTS_MIN = 14;
    static final int COMET_NIGHTS_SPAN = 15;
    /** Solstices: day-of-year (0-based) of the June and December solstices. */
    static final int JUNE_SOLSTICE_DOY = 171;
    static final int DECEMBER_SOLSTICE_DOY = 354;
    /** Climate epoch length: 3-7 years. */
    static final int EPOCH_MIN_DAYS = 1095;
    static final int EPOCH_SPAN_DAYS = 1460;
    /** Epoch strength: rain moves by 0.15*strength, fruit by 0.10*strength. */
    static final double EPOCH_RAIN = 0.15;
    static final double EPOCH_FRUIT = 0.10;
    /** Sea level: yearly step -6..+14 mm (a warming world, mean +4 mm/yr). */
    static final double SEA_YEAR_MIN = -6;
    static final double SEA_YEAR_MAX = 14;
    /** Sea-level event thresholds (mm relative to day 1). */
    static final double SEA_FLOOD_MM = 80;
    static final double SEA_GAIN_MM = -80;
    /** Volcano stir: ordinary stirring chance/day once the level is high.
     *  The level climbs slowly on its own (mean drift +0.05/day against
     *  weak mean reversion), so a climb from a reset takes ~3 years and
     *  usually ends in a great stirring at 90 rather than an ordinary
     *  one — roughly 10 great and 7 ordinary stirrings in 50 years. */
    static final double STIR_CHANCE = 0.001;
    static final double STIR_LEVEL = 70;
    static final double GREAT_STIR_LEVEL = 90;
    /** New land: chance after an eruption, and after a great stirring. */
    static final double NEW_LAND_AFTER_ERUPTION = 0.6;
    static final double NEW_LAND_AFTER_GREAT_STIR = 0.6;
    /** Navigation: level at which someone counts as the camp navigator. */
    static final double NAVIGATOR_LEVEL = 10;
    /** Trip risk multiplier when a navigator is aboard (turn-back and lost). */
    static final double NAVIGATOR_RISK = 0.7;
    /** Navigation learned from one night of sky-watching / one trip sailed. */
    static final double LEARN_FROM_SKY = 3;
    static final double LEARN_FROM_TRIP = 2;

    /** Diagnostic counters (persisted). */
    public int eclipsesSeen;
    public int cometsSeen;
    public int meteorShowers;
    public int solsticesHeld;
    public int stormsSurvived;
    public int volcanoStirrings;
    public int newLandFormed;

    // ------------------------------------------------------------ schedules (day numbers, -1 = unscheduled)
    public long nextLunarDay = -1;
    public long nextSolarDay = -1;
    public long nextMeteorDay = -1;
    public long nextStormDay = -1;
    /** Last eclipse fired, for the person page. */
    public long lastEclipseDay = -1;
    public String lastEclipseKind = "";

    // ------------------------------------------------------------ comets and showers
    public boolean cometVisible;
    public int cometNightsLeft;
    public int cometNightsSeen;
    public String cometName = "";
    public long cometStartDay = -1;
    public long lastShowerDay = -1;
    public String lastShowerName = "";
    public int showerNightsLeft;

    // ------------------------------------------------------------ solstices
    public long lastSolsticeDay = -1;
    public String lastSolsticeName = "";

    // ------------------------------------------------------------ climate epochs
    /** -1 dry, 0 normal, 1 wet. */
    public int epochKind;
    public double epochStrength = 1;
    public long epochStartDay;
    public long epochEndDay = -1;
    public int epochsSeen;

    // ------------------------------------------------------------ sea level
    /** Millimetres relative to day 1. Positive = the sea has risen. */
    public double seaLevelMm;
    public int lastSeaYear = -1;
    public long lastSeaEventDay = -100000;
    public boolean beachFlooded;
    public boolean newSandGained;
    public int seaLevelEvents;

    // ------------------------------------------------------------ storm
    /** Day number the fifty-year storm is happening (tickHourly holds the flag). */
    public long stormDay = -1;
    public long lastStormDay = -1;

    // ------------------------------------------------------------ volcano
    /** Stirring level 0-100: climbs slowly, spends itself in stirrings. */
    public double stirLevel = 20;
    public long lastStirMinute = -100000;
    public int greatStirrings;
    /** Macro eruptions seen so far (to notice a new one). */
    public int lastMacroEruptions;

    // ------------------------------------------------------------ new land
    public boolean isletFormed;
    public String isletName = "";
    public long isletDay = -1;

    // ------------------------------------------------------------ navigation
    /** Celestial-navigation level per person id (0-100). */
    public final Map<Integer, Double> navigationLevels = new HashMap<>();
    /** BeyondIsland trips already credited with navigation learning. */
    public int tripsObserved;
    public int navigatorsNamed;

    // ------------------------------------------------------------ daily tick

    /** Once a day at 09:00 (daytime content). */
    public void tickDaily(Sim sim) {
        long now = sim.elapsedMinutes;
        int day = sim.dayNumber();
        ensureScheduled(sim, day);
        trackCometNight(sim, day);
        trackShowerNight(sim, day);
        maybeLunarEclipse(sim, day, now);
        maybeSolarEclipse(sim, day, now);
        maybeCometAppears(sim, day);
        maybeMeteorShower(sim, day);
        maybeSolstice(sim, day, now);
        maybeEpochRollover(sim, day, now);
        maybeSeaLevelYear(sim, day, now);
        maybeStorm(sim, day, now);
        maybeVolcanoStir(sim, day, now);
        watchMacroEruption(sim, day, now);
        learnFromTrips(sim, now);
    }

    /** Hourly: hold the storm flag for the whole storm day (the damage
     *  lands in the 09:00 tick; the weather for the rest of the day is
     *  storm). Nothing else here — comet and shower nights are counted
     *  daily, and their lines are morning observations. */
    public void tickHourly(Sim sim) {
        if (stormDay >= 0 && sim.dayNumber() == stormDay) sim.island.storm = true;
    }

    /** First tick: roll every schedule from the dedicated stream, so a
     *  run's sky is fixed by its seed. */
    private void ensureScheduled(Sim sim, int day) {
        if (nextLunarDay < 0) nextLunarDay = day + FIRST_LUNAR_MIN + sim.skyTimeRng.nextInt(FIRST_LUNAR_SPAN);
        if (nextSolarDay < 0) nextSolarDay = day + FIRST_SOLAR_MIN + sim.skyTimeRng.nextInt(FIRST_SOLAR_SPAN);
        if (nextMeteorDay < 0) nextMeteorDay = day + 15 + sim.skyTimeRng.nextInt(45);
        if (nextStormDay < 0) nextStormDay = day + STORM_GAP_MIN + sim.skyTimeRng.nextInt(STORM_GAP_SPAN);
        if (epochEndDay < 0) {
            epochKind = 0;
            epochStrength = 1;
            epochStartDay = day;
            epochEndDay = day + EPOCH_MIN_DAYS + sim.skyTimeRng.nextInt(EPOCH_SPAN_DAYS);
        }
        if (lastSeaYear < 0) lastSeaYear = day / 365;
    }

    // ------------------------------------------------------------ eclipses

    private void maybeLunarEclipse(Sim sim, int day, long now) {
        if (day != nextLunarDay) return;
        eclipsesSeen++;
        lastEclipseDay = day;
        lastEclipseKind = "lunar";
        nextLunarDay = day + LUNAR_GAP_MIN + sim.skyTimeRng.nextInt(LUNAR_GAP_SPAN);
        for (Person p : sim.people) {
            if (p.alive) {
                p.mind.hope = Mind.clamp(p.mind.hope + 1);
                p.mind.morale = Mind.clamp(p.mind.morale + 1);
            }
        }
        sim.log(now, EventLog.WEATHER, -1, Phrasing.pick(sim,
                "Last night the moon went the colour of old blood and hung there, dark and red, while the camp watched without a word.",
                "The moon eclipsed last night — it slid into shadow and came back copper-red, and nobody slept through it.",
                "Last night the moon turned red as a coal. Someone said it was an omen; nobody argued, and nobody agreed either.",
                "The moon went dark last night and then red, slow as a tide. The camp stood outside until it was whole again.",
                "Last night the earth got between the sun and the moon, and the moon wore the earth's shadow like a bruise.",
                "A blood moon last night. The dogs of the island — there are none — would have howled. The people just watched.",
                "The moon eclipsed after midnight. It went the colour of rust and stayed that way a long while.",
                "Last night the moon darkened and reddened, and the stars came out hard around it, brighter than anyone remembered."));
        learnFromSky(sim, now);
    }

    private void maybeSolarEclipse(Sim sim, int day, long now) {
        if (day != nextSolarDay) return;
        eclipsesSeen++;
        lastEclipseDay = day;
        lastEclipseKind = "solar";
        nextSolarDay = day + SOLAR_GAP_MIN + sim.skyTimeRng.nextInt(SOLAR_GAP_SPAN);
        for (Person p : sim.people) {
            if (p.alive) {
                p.mind.hope = Mind.clamp(p.mind.hope + 1);
                p.mind.morale = Mind.clamp(p.mind.morale + 1);
            }
        }
        sim.log(now, EventLog.WEATHER, -1, Phrasing.pick(sim,
                "This morning the sun went dark at noon. The light went thin and cold, the birds went quiet, and then the sun came back, and everyone was a little shaken.",
                "The sun eclipsed today — a black disc where the sun should be, with a ring of fire around it. Midday felt like dusk.",
                "Today the moon crossed the sun and the island went dim at midday. Shadows went sharp, the air went cool, and the camp stood still until the light returned.",
                "The sun went out this morning, briefly, like a lamp blown out. The camp watched the ring of light around the black moon and said nothing at all.",
                "A solar eclipse at noon: the sky darkened, the stars showed at midday, and then the sun slid back out, and the day went on as if nothing had happened.",
                "The moon ate the sun today. For a few minutes the island stood in a cold twilight, and the sea went grey as slate.",
                "Midday went dark today — the sun a black coin with a bright edge. The chickens of the island, had there been any, would have gone to roost.",
                "The sun darkened over the island this morning and the temperature fell with the light. Then it was back, and the day was ordinary again, except nobody felt ordinary."));
        learnFromSky(sim, now);
    }

    // ------------------------------------------------------------ comets

    private void maybeCometAppears(Sim sim, int day) {
        if (cometVisible) return;
        if (!sim.skyTimeRng.chance(COMET_DAILY_CHANCE)) return;
        cometVisible = true;
        cometNightsLeft = COMET_NIGHTS_MIN + sim.skyTimeRng.nextInt(COMET_NIGHTS_SPAN);
        cometNightsSeen = 0;
        cometStartDay = day;
        cometsSeen++;
        cometName = Phrasing.pick(sim, sim.skyTimeRng,
                "the Wanderer", "the Long Tail", "the Pale Visitor", "the Bright Stranger",
                "the Slow Star", "the Hairy Star", "the Night Candle", "the Far Lantern");
        sim.log(sim.elapsedMinutes, EventLog.WEATHER, -1, Phrasing.pick(sim,
                "Last night a new star appeared, with a tail like smoke — a comet, hanging over the sea. It was not there the night before.",
                "A comet showed itself last night, bright and tailed, low over the far island. The camp has a new thing in the sky to watch.",
                "Last night the sky grew a tail. A comet hangs over the jungle now, pale and steady, brighter than any star.",
                "There is a comet in the sky this morning — seen last night, a smear of light with a long tail, moving slow against the stars.",
                "A tailed star appeared last night and stayed. The camp keeps looking up at it, the way you look at something that might mean something.",
                "Last night a comet rose over the cliffs, tail streaming behind it like hair. Nobody knows what it is. Everybody has a theory."));
        learnFromSky(sim, sim.elapsedMinutes);
    }

    /** Count comet nights; a line every seventh night and a farewell
     *  on the last night. Morning observations, camp-level. */
    private void trackCometNight(Sim sim, int day) {
        if (!cometVisible) return;
        cometNightsLeft--;
        cometNightsSeen++;
        if (cometNightsLeft <= 0) {
            cometVisible = false;
            sim.log(sim.elapsedMinutes, EventLog.WEATHER, -1, Phrasing.pick(sim,
                    "The comet is gone this morning — last night it was a faint smear, and now the sky is back to the stars they know.",
                    "The comet has faded. It hung over the island for " + cometNightsSeen + " nights and then thinned to nothing.",
                    "No comet last night. It came, it stayed a while, and it left without saying goodbye.",
                    "The tailed star is gone. The sky looks emptier for it, the way a room does when someone leaves."));
            return;
        }
        if (cometNightsSeen % 7 == 0) {
            sim.log(sim.elapsedMinutes, EventLog.WEATHER, -1, Phrasing.pick(sim,
                    "The comet is still there — " + cometNightsSeen + " nights now, tail and all, a little dimmer than it was.",
                    "Night " + cometNightsSeen + " of the comet. It has moved against the stars, slow as a thought, and it is still bright.",
                    "The comet hangs on, " + cometNightsSeen + " nights in. The camp checks on it the way you check on a neighbour.",
                    "Still the comet, " + cometNightsSeen + " nights now, a pale smear over the sea that will not hurry."));
        }
    }

    // ------------------------------------------------------------ meteor showers

    private void maybeMeteorShower(Sim sim, int day) {
        if (showerNightsLeft > 0) return;
        if (day != nextMeteorDay) return;
        meteorShowers++;
        showerNightsLeft = 2 + sim.skyTimeRng.nextInt(2);
        lastShowerDay = day;
        lastShowerName = showerName(sim);
        nextMeteorDay = day + METEOR_GAP_MIN + sim.skyTimeRng.nextInt(METEOR_GAP_SPAN);
        sim.log(sim.elapsedMinutes, EventLog.WEATHER, -1, Phrasing.pick(sim,
                "Last night the sky fell in streaks — " + lastShowerName + ", dozens of shooting stars, one after another, like the sky was shedding.",
                Realism.capFirst(lastShowerName) + " came last night: meteors by the handful, bright and fast, gone before you could wish on them.",
                "Last night the stars rained. " + Realism.capFirst(lastShowerName) + " — the camp lay on the sand and counted, and lost count, and kept watching.",
                "Meteors all last night, thick as rain — " + lastShowerName + ". Someone said each one was a soul going home. Nobody laughed.",
                "The sky put on a show last night: " + lastShowerName + ", streak after streak, the whole dark full of falling light.",
                "Last night the meteors came in waves — " + lastShowerName + ". The camp stayed up late and watched the sky burn, a little at a time."));
        learnFromSky(sim, sim.elapsedMinutes);
    }

    /** Count shower nights; a farewell line on the last night. */
    private void trackShowerNight(Sim sim, int day) {
        if (showerNightsLeft <= 0) return;
        showerNightsLeft--;
        if (showerNightsLeft == 0) {
            sim.log(sim.elapsedMinutes, EventLog.WEATHER, -1, Phrasing.pick(sim,
                    Realism.capFirst(lastShowerName) + " is over — last night only a few stray meteors, and then the sky went back to its usual stars.",
                    "The shower has passed. " + Realism.capFirst(lastShowerName) + " burned itself out over " + (lastShowerDay >= 0 ? "three nights" : "its nights") + " and the sky is quiet again.",
                    "No more meteors last night. " + Realism.capFirst(lastShowerName) + " is done, and the camp is back to watching the ordinary stars."));
        }
    }

    /** A shower's name comes from the season it falls in. */
    private static String showerName(Sim sim) {
        String season;
        switch (Seasons.seasonIndex(sim)) {
            case 0: season = "Wet Season"; break;
            case 1: season = "Hot Season"; break;
            case 2: season = "Dry Season"; break;
            default: season = "Storm Season"; break;
        }
        String noun = Phrasing.pick(sim, sim.skyTimeRng, "Lights", "Fall", "Sparks", "Rain");
        return "the " + season + " " + noun;
    }

    // ------------------------------------------------------------ solstices

    private void maybeSolstice(Sim sim, int day, long now) {
        int doy = day % 365;
        if (doy != JUNE_SOLSTICE_DOY && doy != DECEMBER_SOLSTICE_DOY) return;
        if (lastSolsticeDay == day) return;
        lastSolsticeDay = day;
        lastSolsticeName = doy == JUNE_SOLSTICE_DOY ? "the long day" : "the long night";
        solsticesHeld++;
        for (Person p : sim.people) {
            if (p.alive) {
                p.mind.hope = Mind.clamp(p.mind.hope + 2);
                p.mind.morale = Mind.clamp(p.mind.morale + 2);
            }
        }
        // FaithArt hook (READ ONLY): a camp that sings, or that holds
        // sacred ground, marks the holy day that way.
        boolean sings = sim.faithArt != null && sim.faithArt.songs > 0;
        boolean sacred = sim.faithArt != null && !sim.faithArt.sacredPlaces.isEmpty();
        if (sings) {
            sim.log(now, EventLog.MILESTONE, -1, Phrasing.pick(sim,
                    "Today is " + lastSolsticeName + " — the solstice, a holy day. The camp sang around the fire as the light turned, the way they have learned to.",
                    "Solstice today, " + lastSolsticeName + ". They sang the songs they know, and the day felt set apart from the others.",
                    "The solstice came and the camp kept it like a feast day, with singing that went on past dark."));
        } else if (sacred) {
            sim.log(now, EventLog.MILESTONE, -1, Phrasing.pick(sim,
                    "Today is " + lastSolsticeName + " — the solstice, a holy day. Someone stood a while at the sacred ground, and the camp kept the day quiet.",
                    "Solstice today, " + lastSolsticeName + ". The camp marked it at the sacred places, and ate together, and called it a holy day."));
        } else {
            sim.log(now, EventLog.MILESTONE, -1, Phrasing.pick(sim,
                    "Today is " + lastSolsticeName + " — the solstice, and the camp has decided it is a holy day. They ate together and watched the sun go down together.",
                    "The solstice: " + lastSolsticeName + ". The longest day of the year, or the longest night — either way, the camp kept it as a feast.",
                    "Solstice today. The sun stood still at the edge of the sky, and the camp stood still with it, and called the day holy.",
                    "Today the year turns — the solstice, " + lastSolsticeName + ". They marked it with a shared meal and a shared silence, and it felt like a beginning.",
                    "The solstice is here, " + lastSolsticeName + ". The camp feasted on what they had, which was enough, and watched the light change.",
                    "A holy day: the solstice, " + lastSolsticeName + ". The year has turned its corner, and the camp turned with it."));
        }
    }

    // ------------------------------------------------------------ climate epochs

    private void maybeEpochRollover(Sim sim, int day, long now) {
        if (day < epochEndDay) return;
        double roll = sim.skyTimeRng.nextDouble();
        epochKind = roll < 0.35 ? 1 : roll < 0.70 ? -1 : 0;
        epochStrength = 0.6 + sim.skyTimeRng.nextDouble() * 0.4;
        epochStartDay = day;
        epochEndDay = day + EPOCH_MIN_DAYS + sim.skyTimeRng.nextInt(EPOCH_SPAN_DAYS);
        epochsSeen++;
        if (epochKind == 1) {
            sim.log(now, EventLog.WEATHER, -1, Phrasing.pick(sim,
                    "The years have turned wetter. The rain comes more often now, and the ground stays soft underfoot.",
                    "A wet epoch has begun — the seasons run rainier than they used to, and the stream runs high.",
                    "The island is in a wet spell of years. The rain is steadier, the jungle thicker, the fruit fuller.",
                    "The long rains have settled in for a run of years. Everything grows faster, and everything stays damp."));
        } else if (epochKind == -1) {
            sim.log(now, EventLog.WEATHER, -1, Phrasing.pick(sim,
                    "The years have turned drier. The rain comes less often now, and the ground is hard underfoot.",
                    "A dry epoch has begun — the seasons run leaner than they used to, and the stream runs low.",
                    "The island is in a dry spell of years. The rain is scarcer, the fruit thinner, the dust thicker.",
                    "The long dry has settled in for a run of years. Water is worth more now, and everyone knows it."));
        } else {
            sim.log(now, EventLog.WEATHER, -1, Phrasing.pick(sim,
                    "The years have settled back to middling — neither wet nor dry, the island as it was.",
                    "The long wet and dry years are over for now. The seasons run ordinary again."));
        }
    }

    /** Rainfall multiplier for the current epoch (coordinator wires
     *  this into Sim.updateWeather, the way Macro's accessors are
     *  wired; 1.0 when the epoch is normal). Bounded, small by design. */
    public static double rainMultiplier(Sim sim) {
        if (sim == null || sim.skyTime == null) return 1.0;
        SkyTime st = sim.skyTime;
        if (st.epochKind == 1) return 1.0 + EPOCH_RAIN * st.epochStrength;
        if (st.epochKind == -1) return 1.0 - EPOCH_RAIN * st.epochStrength;
        return 1.0;
    }

    /** Harvest (fruit) multiplier for the current epoch. Same wiring note. */
    public static double fruitMultiplier(Sim sim) {
        if (sim == null || sim.skyTime == null) return 1.0;
        SkyTime st = sim.skyTime;
        if (st.epochKind == 1) return 1.0 + EPOCH_FRUIT * st.epochStrength;
        if (st.epochKind == -1) return 1.0 - EPOCH_FRUIT * st.epochStrength;
        return 1.0;
    }

    /** Plain name for the current epoch, for the front page. */
    public static String epochName(Sim sim) {
        if (sim == null || sim.skyTime == null) return "a middling run of years";
        switch (sim.skyTime.epochKind) {
            case 1: return "a wet epoch";
            case -1: return "a dry epoch";
            default: return "a middling run of years";
        }
    }

    // ------------------------------------------------------------ sea level

    private void maybeSeaLevelYear(Sim sim, int day, long now) {
        int year = day / 365;
        if (year <= lastSeaYear) return;
        lastSeaYear = year;
        seaLevelMm += SEA_YEAR_MIN + sim.skyTimeRng.nextDouble() * (SEA_YEAR_MAX - SEA_YEAR_MIN);
        if (!beachFlooded && seaLevelMm >= SEA_FLOOD_MM) {
            beachFlooded = true;
            seaLevelEvents++;
            lastSeaEventDay = day;
            for (Structure s : sim.island.structures) {
                if (s.place == Types.Place.BEACH) s.condition = Math.max(0, s.condition - 20);
            }
            sim.log(now, EventLog.WEATHER, -1, Phrasing.pick(sim,
                    "The sea has crept up the beach over the years, and this year the high tide reached the shelters. The beach is narrower than it was.",
                    "The sea level has risen enough to matter now: the tide comes right up to the camp at the full moon, and the beach has lost a strip of sand.",
                    "Year by year the sea has taken a little more of the beach, and this year it took enough to notice — the water comes higher than it used to.",
                    "The beach is shrinking. The sea has risen over the years, and the high-water mark sits where the camp used to walk dry."));
        } else if (!newSandGained && seaLevelMm <= SEA_GAIN_MM) {
            newSandGained = true;
            seaLevelEvents++;
            lastSeaEventDay = day;
            sim.island.addResource(Types.Resource.SHELLFISH, 20);
            sim.log(now, EventLog.WEATHER, -1, Phrasing.pick(sim,
                    "The sea has fallen back over the years, and new sand has appeared at the edge of the beach — fresh shallows, thick with shellfish.",
                    "The sea level has dropped enough to matter: a new strip of sand has grown at the cove, and the shallows there are full of shells.",
                    "Year by year the sea has given a little ground back, and this year it gave enough to notice — new beach, new shellfish beds."));
        }
        if (beachFlooded && seaLevelMm < SEA_FLOOD_MM - 40) beachFlooded = false;
        if (newSandGained && seaLevelMm > SEA_GAIN_MM + 40) newSandGained = false;
    }

    // ------------------------------------------------------------ fifty-year storm

    private void maybeStorm(Sim sim, int day, long now) {
        if (day != nextStormDay) return;
        nextStormDay = day + STORM_GAP_MIN + sim.skyTimeRng.nextInt(STORM_GAP_SPAN);
        stormDay = day;
        lastStormDay = day;
        if (sim.aliveCount() > 0) stormsSurvived++;
        sim.island.storm = true;
        // The storm itself: beach structures take the worst of it, the
        // fire drowns, half the stored food is lost to wind and water.
        for (Structure s : sim.island.structures) {
            double damage = s.place == Types.Place.BEACH ? 40 : 15;
            s.condition = Math.max(0, s.condition - damage);
        }
        sim.island.fireLit = false;
        sim.island.fireFuel = 0;
        sim.island.fireIntensity = 0;
        double totalMeals = sim.island.totalMeals(now);
        double toLose = totalMeals / 2;
        for (FoodItem f : new ArrayList<>(sim.island.foodStores)) {
            if (toLose <= 0) break;
            double take = Math.min(f.meals, toLose);
            f.meals -= take;
            toLose -= take;
            if (f.meals <= 0 && f.litres <= 0) sim.island.foodStores.remove(f);
        }
        for (Person p : sim.people) {
            if (p.alive) {
                p.mind.hope = Mind.clamp(p.mind.hope - 6);
                p.mind.morale = Mind.clamp(p.mind.morale - 6);
            }
        }
        // One or two adults are bruised in it — waking people only; a
        // sleeper is not given a waking injury line (the state still
        // lands on anyone else hurt).
        int hurt = 1 + sim.skyTimeRng.nextInt(2);
        List<Person> awake = awakeAdults(sim);
        for (int i = 0; i < hurt && !awake.isEmpty(); i++) {
            Person p = awake.get(sim.skyTimeRng.nextInt(awake.size()));
            awake.remove(p);
            BodyPart part = sim.skyTimeRng.chance(0.5)
                    ? BodyPart.UPPER_ARM_LEFT : BodyPart.SHIN_RIGHT;
            p.body.addCondition(new BodyCondition(Types.ConditionType.BRUISE, part,
                    20 + sim.skyTimeRng.nextInt(16), now, "thrown down in the great storm"));
            sim.log(now, EventLog.HEALTH, p.id, Phrasing.pick(sim,
                    p.firstName + " was thrown down by the wind in the great storm and came up bruised and shaken.",
                    "The storm caught " + p.firstName + " outside, and " + Phrasing.subj(p) + " came back bruised from something the wind threw."));
        }
        sim.log(now, EventLog.WEATHER, -1, Phrasing.pick(sim,
                "The fifty-year storm is here. The wind tears at the shelters, the sea comes over the beach, and the whole island shudders under it.",
                "A storm like nobody has seen — the once-in-a-generation hurricane, tearing roofs loose and driving the sea up the sand.",
                "The great storm has come, the one the old stories would have warned about. The sky is black at noon and the wind will not stop.",
                "The fifty-year storm breaks over the island: rain like a river, wind that takes the breath away, and a sea that has forgotten its manners."));
        sim.log(now, EventLog.WEATHER, -1, Phrasing.pick(sim,
                "By evening the worst has passed, and the camp counts what is left: the fire drowned, half the food gone, the shelters standing — barely.",
                "The storm spent itself by dusk. The camp is wet through, the fire is out, and half the food is gone — but they are alive, and the island is still there.",
                "When the wind finally dropped, the island was a different shape: sand moved, trees down, the beach narrower. The camp got to work."));
    }

    /** Staged entry (also used by the probe): bring the fifty-year
     *  storm forward to today. */
    public void forceStorm(Sim sim) {
        nextStormDay = sim.dayNumber();
    }

    // ------------------------------------------------------------ volcano

    private void maybeVolcanoStir(Sim sim, int day, long now) {
        // The stir level climbs on its own and faster while Macro's
        // unrest runs high (read-only: Macro owns the volcano, this
        // group owns the visible stirring). The drift is a slow sawtooth:
        // after a stirring spends the level (reset to 40-45) it climbs
        // back over ~3 years, usually reaching a great stirring at 90.
        stirLevel += (20 - stirLevel) * 0.0002 + sim.skyTimeRng.range(-0.4, 0.5);
        if (sim.macro != null && sim.macro.volcanoUnrest > 60) stirLevel += 0.8;
        stirLevel = Body.clamp(stirLevel, 0, 100);
        if (stirLevel >= GREAT_STIR_LEVEL) {
            greatStirrings++;
            stirLevel = 40;
            lastStirMinute = now;
            sim.log(now, EventLog.WEATHER, -1, Phrasing.pick(sim,
                    "The volcano is waking. Smoke stands over the old cone in a tall column, the ground trembles underfoot, and ash dusts the leaves like grey snow.",
                    "The old cone is awake and angry: smoke by day, a red glow by night, tremors that rattle the shells on the shelves. The island holds its breath.",
                    "The volcano stirred hard today — a column of smoke, a shaking ground, a smell of sulphur on the wind. The mountain has not done this in living memory.",
                    "Smoke and tremors from the old volcano, stronger than any rumble before. The cone stands over the jungle like something that has remembered itself."));
            maybeNewLand(sim, day, now, NEW_LAND_AFTER_GREAT_STIR);
            return;
        }
        if (stirLevel >= STIR_LEVEL && now - lastStirMinute > 30L * Sim.DAY_MINUTES
                && sim.skyTimeRng.chance(STIR_CHANCE)) {
            volcanoStirrings++;
            stirLevel = 45;
            lastStirMinute = now;
            sim.log(now, EventLog.WEATHER, -1, Phrasing.pick(sim,
                    "Smoke is rising from the old volcano again, thin and steady, and the ground gave a small tremor under the camp this morning.",
                    "The volcano stirs: a thread of smoke over the cone, a tremor like a heavy cart passing, and then nothing. It is still there.",
                    "The old cone breathed smoke today, and the ground shivered once underfoot. The volcano is not dead, only sleeping lightly.",
                    "A plume of smoke stands over the volcano this morning, and the air smells faintly of sulphur. The mountain is restless.",
                    "The volcano rumbled in its sleep — smoke, a tremor, a dusting of ash on the jungle leaves. The camp keeps an eye on the cone now.",
                    "Tremors again from the old volcano, and smoke curling up from the crater rim. Nothing more, but nobody forgets it."));
        }
    }

    /** Notice a Macro eruption (the eruption itself is Macro's) and
     *  read the sky-side of it; an eruption can raise new land. */
    private void watchMacroEruption(Sim sim, int day, long now) {
        if (sim.macro == null) return;
        if (sim.macro.eruptionCount <= lastMacroEruptions) {
            lastMacroEruptions = Math.max(lastMacroEruptions, sim.macro.eruptionCount);
            return;
        }
        lastMacroEruptions = sim.macro.eruptionCount;
        sim.log(now, EventLog.WEATHER, -1, Phrasing.pick(sim,
                "The ash column stands over the island for days, and the sun rises red through it. The sky itself has changed.",
                "Ash hangs in the sky after the eruption, and the sun sets the colour of blood for a week.",
                "The eruption has darkened the sky — ash falling like grey snow, the sun a dull red coin behind it."));
        maybeNewLand(sim, day, now, NEW_LAND_AFTER_ERUPTION);
    }

    /** Staged entry (also used by the probe): stir the volcano now.
     *  Level 100, so the day's drift cannot dip it below the great-stir
     *  threshold before the tick reads it. */
    public void forceStir(Sim sim) {
        stirLevel = 100;
    }

    // ------------------------------------------------------------ new land

    /** After an eruption or a great stirring, the seabed may rise:
     *  a new islet, with new shallows and new fruit. At most one. */
    private void maybeNewLand(Sim sim, int day, long now, double chance) {
        if (isletFormed) return;
        if (!sim.skyTimeRng.chance(chance)) return;
        isletFormed = true;
        isletDay = day;
        newLandFormed++;
        isletName = Phrasing.pick(sim, sim.skyTimeRng,
                "the new islet", "Ash Island", "the black-sand islet", "the risen rock",
                "the new shore", "Ember Isle", "the young island", "the steaming islet");
        sim.island.addResource(Types.Resource.SHELLFISH, 30);
        sim.island.addResource(Types.Resource.FRUIT, 10);
        for (Person p : sim.people) {
            if (p.alive) p.mind.hope = Mind.clamp(p.mind.hope + 2);
        }
        sim.log(now, EventLog.DISCOVERY, -1, Phrasing.pick(sim,
                "New land has risen from the sea — " + isletName + ", black rock steaming where the water used to be, with new shallows thick with shellfish.",
                "The sea gave back land: " + isletName + " stands where there was only water, fresh rock still warm, gulls already circling it.",
                "An islet has risen off the beach — " + isletName + ", new ground in a single night, with shellfish beds in its shallows and fruit already somehow growing.",
                "New land! " + isletName + " has risen from the sea after the shaking, a whole new shore the camp can walk to at low tide."));
    }

    /** Staged entry (also used by the probe): raise new land now. */
    public void forceNewLand(Sim sim) {
        if (isletFormed) return;
        isletFormed = true;
        isletDay = sim.dayNumber();
        newLandFormed++;
        isletName = "the new islet";
        sim.island.addResource(Types.Resource.SHELLFISH, 30);
        sim.island.addResource(Types.Resource.FRUIT, 10);
        sim.log(sim.elapsedMinutes, EventLog.DISCOVERY, -1,
                "New land has risen from the sea — " + isletName + ", black rock steaming where the water used to be, with new shallows thick with shellfish.");
    }

    // ------------------------------------------------------------ celestial navigation

    /** Navigation level of one person (0 when they have never watched the sky). */
    public double navigationLevel(int personId) {
        return navigationLevels.getOrDefault(personId, 0.0);
    }

    /** The camp's navigator: the person with the highest level, if any
     *  has reached the threshold; lowest id wins a tie. -1 when nobody has. */
    public int navigatorId(Sim sim) {
        int best = -1;
        double bestLevel = NAVIGATOR_LEVEL;
        for (Person p : sim.people) {
            double lv = navigationLevel(p.id);
            if (p.alive && lv >= NAVIGATOR_LEVEL && (best < 0 || lv > bestLevel)) {
                best = p.id;
                bestLevel = lv;
            }
        }
        return best;
    }

    /** True when someone in camp can read the stars. */
    public boolean hasNavigator(Sim sim) {
        return navigatorId(sim) >= 0;
    }

    /**
     * Trip-risk multiplier for a canoe crew: 0.7 when a navigator is
     * aboard, 1.0 otherwise. The coordinator wires this into
     * BeyondIsland's trip roll (pTurn and pLost are each multiplied by
     * it); the probe measures the improvement through
     * {@link #resolveTripOutcome} below, which mirrors that roll.
     */
    public double tripRiskFactor(Sim sim, int aId, int bId) {
        if (navigationLevel(aId) >= NAVIGATOR_LEVEL || navigationLevel(bId) >= NAVIGATOR_LEVEL) {
            return NAVIGATOR_RISK;
        }
        return 1.0;
    }

    /**
     * Mirror of BeyondIsland's trip roll, with the navigation factor
     * applied: pTurn = (0.08 + 0.02*seaState + 0.02*current) * f,
     * pLost = (0.04 + 0.02*seaState + 0.05*swimRisk) * f. Returns
     * "reached", "turned-back" or "lost". Used by the probe to measure
     * the navigation improvement (same roll, same sea, both arms).
     */
    public static String resolveTripOutcome(Sim sim, double roll,
            double seaState, double current, double swimRisk, int aId, int bId) {
        double f = sim.skyTime.tripRiskFactor(sim, aId, bId);
        double pTurn = (0.08 + 0.02 * seaState + 0.02 * current) * f;
        double pLost = (0.04 + 0.02 * seaState + 0.05 * swimRisk) * f;
        if (roll < pTurn) return "turned-back";
        if (roll < pTurn + pLost) return "lost";
        return "reached";
    }

    /** One night of sky-watching teaches the watcher the stars. The
     *  watcher must be awake (09:00 tick, but a night-watch sleeper
     *  can still be asleep); when nobody is awake, the lesson waits. */
    private void learnFromSky(Sim sim, long now) {
        Person watcher = randomAwakeAdult(sim);
        if (watcher == null) return;
        learnNavigation(sim, watcher, LEARN_FROM_SKY, now);
    }

    /** Sailing teaches too: each completed BeyondIsland trip credits
     *  its crew with steering by the stars. */
    private void learnFromTrips(Sim sim, long now) {
        if (sim.beyondIsland == null) return;
        List<BeyondIsland.Trip> trips = sim.beyondIsland.trips;
        if (trips.size() <= tripsObserved) {
            tripsObserved = Math.max(tripsObserved, trips.size());
            return;
        }
        for (int i = tripsObserved; i < trips.size(); i++) {
            BeyondIsland.Trip t = trips.get(i);
            Person a = sim.getPerson(t.aId);
            Person b = sim.getPerson(t.bId);
            if (a != null && a.alive) learnNavigation(sim, a, LEARN_FROM_TRIP, now);
            if (b != null && b.alive) learnNavigation(sim, b, LEARN_FROM_TRIP, now);
        }
        tripsObserved = trips.size();
    }

    /** Add navigation level; crossing the threshold names a navigator
     *  in the log — attributed, and only while the person is awake. */
    private void learnNavigation(Sim sim, Person p, double gain, long now) {
        double before = navigationLevel(p.id);
        double after = Math.min(100, before + gain);
        navigationLevels.put(p.id, after);
        if (before < NAVIGATOR_LEVEL && after >= NAVIGATOR_LEVEL && p.activity != Types.Activity.SLEEP) {
            navigatorsNamed++;
            sim.log(now, EventLog.SKILL, p.id, Phrasing.pick(sim,
                    p.firstName + " can read the stars now — " + Phrasing.subj(p) + " knows which star is which, and how to steer by them.",
                    p.firstName + " has learned the sky well enough to navigate by it. The camp has a navigator now.",
                    p.firstName + " spent so many nights watching the sky that the stars have become a map. " + Phrasing.subjCap(p) + " can steer by them."));
        }
    }

    /** A random living adult who is awake right now, or null. */
    private Person randomAwakeAdult(Sim sim) {
        List<Person> awake = awakeAdults(sim);
        if (awake.isEmpty()) return null;
        return awake.get(sim.skyTimeRng.nextInt(awake.size()));
    }

    /** Living adults who are awake right now. */
    private static List<Person> awakeAdults(Sim sim) {
        List<Person> out = new ArrayList<>();
        for (Person p : sim.people) {
            if (p.alive && !Realism.small(p) && p.activity != Types.Activity.SLEEP) out.add(p);
        }
        return out;
    }

    // ------------------------------------------------------------ person / front page

    /** Lines for a person's page (empty when nothing applies). */
    public String summary(Sim sim, Person p) {
        if (sim == null || p == null) return "";
        StringBuilder sb = new StringBuilder();
        double lv = navigationLevel(p.id);
        if (lv >= NAVIGATOR_LEVEL) sb.append("Can read the stars and steer by them. ");
        else if (lv > 0) sb.append("Is learning the stars. ");
        if (navigatorId(sim) == p.id) sb.append("The camp's navigator. ");
        return sb.toString().trim();
    }

    /** Front-page line about the sky and the deep time (empty when nothing yet). */
    public String frontLine(Sim sim) {
        StringBuilder sb = new StringBuilder();
        if (cometVisible) sb.append("A comet hangs in the night sky. ");
        if (lastEclipseDay >= 0) sb.append("Last eclipse: ").append(lastEclipseKind)
                .append(", day ").append(lastEclipseDay + 1).append(". ");
        sb.append("The island is in ").append(epochName(sim)).append(". ");
        if (seaLevelMm >= 10) sb.append("The sea has risen ").append((int) seaLevelMm).append(" mm. ");
        else if (seaLevelMm <= -10) sb.append("The sea has fallen ").append((int) -seaLevelMm).append(" mm. ");
        if (isletFormed) sb.append(isletName).append(" has risen from the sea. ");
        if (hasNavigator(sim)) {
            Person n = sim.getPerson(navigatorId(sim));
            sb.append(n == null ? "Someone" : n.firstName).append(" can steer by the stars. ");
        }
        return sb.toString().trim();
    }

    // ------------------------------------------------------------ persistence

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        m.put("eclipsesSeen", eclipsesSeen);
        m.put("cometsSeen", cometsSeen);
        m.put("meteorShowers", meteorShowers);
        m.put("solsticesHeld", solsticesHeld);
        m.put("stormsSurvived", stormsSurvived);
        m.put("volcanoStirrings", volcanoStirrings);
        m.put("newLandFormed", newLandFormed);
        m.put("nextLunarDay", nextLunarDay);
        m.put("nextSolarDay", nextSolarDay);
        m.put("nextMeteorDay", nextMeteorDay);
        m.put("nextStormDay", nextStormDay);
        m.put("lastEclipseDay", lastEclipseDay);
        m.put("lastEclipseKind", lastEclipseKind);
        m.put("cometVisible", cometVisible);
        m.put("cometNightsLeft", cometNightsLeft);
        m.put("cometNightsSeen", cometNightsSeen);
        m.put("cometName", cometName);
        m.put("cometStartDay", cometStartDay);
        m.put("lastShowerDay", lastShowerDay);
        m.put("lastShowerName", lastShowerName);
        m.put("showerNightsLeft", showerNightsLeft);
        m.put("lastSolsticeDay", lastSolsticeDay);
        m.put("lastSolsticeName", lastSolsticeName);
        m.put("epochKind", epochKind);
        m.put("epochStrength", epochStrength);
        m.put("epochStartDay", epochStartDay);
        m.put("epochEndDay", epochEndDay);
        m.put("epochsSeen", epochsSeen);
        m.put("seaLevelMm", seaLevelMm);
        m.put("lastSeaYear", lastSeaYear);
        m.put("lastSeaEventDay", lastSeaEventDay);
        m.put("beachFlooded", beachFlooded);
        m.put("newSandGained", newSandGained);
        m.put("seaLevelEvents", seaLevelEvents);
        m.put("stormDay", stormDay);
        m.put("lastStormDay", lastStormDay);
        m.put("stirLevel", stirLevel);
        m.put("lastStirMinute", lastStirMinute);
        m.put("greatStirrings", greatStirrings);
        m.put("lastMacroEruptions", lastMacroEruptions);
        m.put("isletFormed", isletFormed);
        m.put("isletName", isletName);
        m.put("isletDay", isletDay);
        Map<String, Object> nav = new HashMap<>();
        for (Map.Entry<Integer, Double> e : navigationLevels.entrySet()) {
            nav.put(String.valueOf(e.getKey()), e.getValue());
        }
        m.put("navigationLevels", nav);
        m.put("tripsObserved", tripsObserved);
        m.put("navigatorsNamed", navigatorsNamed);
        return m;
    }

    public void fromJson(Map<String, Object> m) {
        if (m == null) return;
        eclipsesSeen = Json.integer(m, "eclipsesSeen", 0);
        cometsSeen = Json.integer(m, "cometsSeen", 0);
        meteorShowers = Json.integer(m, "meteorShowers", 0);
        solsticesHeld = Json.integer(m, "solsticesHeld", 0);
        stormsSurvived = Json.integer(m, "stormsSurvived", 0);
        volcanoStirrings = Json.integer(m, "volcanoStirrings", 0);
        newLandFormed = Json.integer(m, "newLandFormed", 0);
        nextLunarDay = Json.lng(m, "nextLunarDay", -1);
        nextSolarDay = Json.lng(m, "nextSolarDay", -1);
        nextMeteorDay = Json.lng(m, "nextMeteorDay", -1);
        nextStormDay = Json.lng(m, "nextStormDay", -1);
        lastEclipseDay = Json.lng(m, "lastEclipseDay", -1);
        lastEclipseKind = Json.str(m, "lastEclipseKind", "");
        cometVisible = Json.bool(m, "cometVisible", false);
        cometNightsLeft = Json.integer(m, "cometNightsLeft", 0);
        cometNightsSeen = Json.integer(m, "cometNightsSeen", 0);
        cometName = Json.str(m, "cometName", "");
        cometStartDay = Json.lng(m, "cometStartDay", -1);
        lastShowerDay = Json.lng(m, "lastShowerDay", -1);
        lastShowerName = Json.str(m, "lastShowerName", "");
        showerNightsLeft = Json.integer(m, "showerNightsLeft", 0);
        lastSolsticeDay = Json.lng(m, "lastSolsticeDay", -1);
        lastSolsticeName = Json.str(m, "lastSolsticeName", "");
        epochKind = Json.integer(m, "epochKind", 0);
        epochStrength = Json.num(m, "epochStrength", 1);
        epochStartDay = Json.lng(m, "epochStartDay", 0);
        epochEndDay = Json.lng(m, "epochEndDay", -1);
        epochsSeen = Json.integer(m, "epochsSeen", 0);
        seaLevelMm = Json.num(m, "seaLevelMm", 0);
        lastSeaYear = Json.integer(m, "lastSeaYear", -1);
        lastSeaEventDay = Json.lng(m, "lastSeaEventDay", -100000);
        beachFlooded = Json.bool(m, "beachFlooded", false);
        newSandGained = Json.bool(m, "newSandGained", false);
        seaLevelEvents = Json.integer(m, "seaLevelEvents", 0);
        stormDay = Json.lng(m, "stormDay", -1);
        lastStormDay = Json.lng(m, "lastStormDay", -1);
        stirLevel = Json.num(m, "stirLevel", 20);
        lastStirMinute = Json.lng(m, "lastStirMinute", -100000);
        greatStirrings = Json.integer(m, "greatStirrings", 0);
        lastMacroEruptions = Json.integer(m, "lastMacroEruptions", 0);
        isletFormed = Json.bool(m, "isletFormed", false);
        isletName = Json.str(m, "isletName", "");
        isletDay = Json.lng(m, "isletDay", -1);
        navigationLevels.clear();
        for (Map.Entry<String, Object> e : Json.obj(m, "navigationLevels").entrySet()) {
            try {
                navigationLevels.put(Integer.parseInt(e.getKey()),
                        e.getValue() instanceof Number ? ((Number) e.getValue()).doubleValue() : 0.0);
            } catch (Exception ignored) {
            }
        }
        tripsObserved = Json.integer(m, "tripsObserved", 0);
        navigatorsNamed = Json.integer(m, "navigatorsNamed", 0);
    }
}
