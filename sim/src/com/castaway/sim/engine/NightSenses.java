package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Night, sleep and the senses (v1.7, group 5): the island after dark
 * is a different place — and the body after a bad night is a different
 * body. Insomnia, the night watch, sleep debt that turns into mistakes,
 * the sounds of the night, work by moonlight, what each place smells
 * and sounds like, and hearing going with age.
 *
 * <ul>
 *   <li>Insomnia: a stressed or grieving person can lie awake half the
 *       night — the sleep itself is interrupted, not just a number,
 *       so the night comes up short and the next day is worse for it.
 *       One bad night per person per night at most.</li>
 *   <li>Sleep debt, measured honestly: a night is short when the
 *       person actually slept under six hours (the engine restores
 *       the sleep need so generously that the old "sleep need under
 *       30 at dawn" test never fired — measured 0 in 3 seeds x 60
 *       days). Three short nights in a row brings exhaustion, and
 *       exhaustion brings mistakes. Debt also bites sooner: a tired
 *       person works worse the next day (see
 *       {@link #deprivationLevel(Sim, Person)}, read by
 *       {@code Agent.successChance}), and a deeply tired one can cut
 *       a hand or drop the work entirely.</li>
 *   <li>Night watch: every night one adult stays up, in rotation, so
 *       the others can sleep. The watch is real now — the watcher is
 *       kept awake tending the fire till the small hours, sleeps late
 *       the next morning, and comes up short that night. The watched-
 *       over sleep a little easier and are a little less afraid. The
 *       same person does not watch two nights running, and an
 *       exhausted person, a pregnant person, or someone who has given
 *       up is not put on the watch.</li>
 *   <li>Night sounds: owls, waves, rustling in the dark, a pig
 *       snuffling at the edge of camp — heard, or not heard, depending
 *       on whether the hearer is awake and whether they can still
 *       hear. The rain line only sounds when it is actually raining;
 *       the pig line only while there are pigs left.</li>
 *   <li>Moonlight work: on bright nights, someone may fish by the
 *       moon — the night watcher first, since they are awake anyway —
 *       and bring back a real fish, out of the real fish population.</li>
 *   <li>Smell and sound of places: every place has its own air — the
 *       beach smells of salt and the jungle of rot and flowers, the
 *       cave is cold and still, the stream sounds like a small bell.
 *       The identity line is the place's character and does not
 *       flicker; a second sentence says what the air is doing right
 *       now (rain, wind, moonlight, dark), so the page reads
 *       differently as the island changes. At dawn someone may notice
 *       the morning air where they woke.</li>
 *   <li>Deafness with age: from 60 on, hearing fades — faster when
 *       an ear is already damaged. The deaf hear fewer night sounds,
 *       and past a point they can miss that someone nearby is
 *       struggling and needs sitting with; the camp learns to speak
 *       louder and to touch a shoulder first.</li>
 *   <li>All new randomness flows through {@code sim.nightRng}, never
 *       {@code sim.rng} — the draft drew tens of thousands of night-
 *       sound rolls a year off the world stream and shifted every
 *       later world draw. All text goes through {@link Phrasing}
 *       variant pools and {@link Sim#log}, so the uniqueness guard
 *       applies (no parallel mechanism). State lives on
 *       {@link Sim#nightSenses} and persists in JSON with tolerant
 *       defaults — a v1.6.2 save loads with everyone hearing fine and
 *       no watch roster yet.</li>
 * </ul>
 *
 * <p>Called once an hour from {@link Sim#hourly()} (sleep counting,
 * the watch, insomnia, night sounds, moonlight work, candles) and
 * once a day from {@link Sim#daily()} (sleep debt, deafness) — hook
 * lines marked {@code // v1.7 night/senses:}.
 */
public final class NightSenses {

    /** A short night is under six hours of actual sleep. */
    public static final int SHORT_NIGHT_MINUTES = 360;
    /** Short nights in a row that bring exhaustion. */
    public static final int SHORT_NIGHTS_FOR_EXHAUSTION = 3;

    /** One person's night state. */
    public static final class NightState {
        /** Bad nights (insomnia) so far. */
        public int insomniaNights;
        /** Consecutive short nights (sleep debt). */
        public int shortNights;
        /** Minutes asleep in the current night window (18:00-08:00). */
        public int sleepMinutes;
        /** Night-watch shifts taken. */
        public int watchShifts;
        /** Hearing loss 0..100 (grows with age). */
        public double hearingLoss;
        /** Sim minute hearing last crossed a threshold (-1 = never). */
        public long hearingNoticedMinute = -1;
        /** Sim day of the last insomnia event (-1 = never; one per night). */
        public int lastInsomniaDay = -1;

        public Map<String, Object> toJson() {
            Map<String, Object> m = new HashMap<>();
            m.put("insomnia", insomniaNights);
            m.put("shortNights", shortNights);
            m.put("sleepMinutes", sleepMinutes);
            m.put("watchShifts", watchShifts);
            m.put("hearingLoss", hearingLoss);
            m.put("hearingNoticed", hearingNoticedMinute);
            m.put("lastInsomniaDay", lastInsomniaDay);
            return m;
        }
    }

    /** Per-person night state, keyed by person id. */
    public final Map<Integer, NightState> states = new HashMap<>();
    /** Id of last night's watcher (-1 = none yet). */
    public int lastWatcherId = -1;
    /** Sim day of the last watch (to rotate nightly). */
    public int lastWatchDay = -1;
    /** Sim day of the last morning-air notice (-1 = never; one a day). */
    public int lastMorningNoticeDay = -1;

    // ------------------------------------------------------------ counters (diagnostic, persisted)
    public int insomniaEvents;
    public int watchNights;
    public int nightSounds;
    public int moonlightCatches;
    public int exhaustionFromDebt;
    public int mistakesFromDebt;
    public int hearingNotices;
    /** Short nights counted in total (not just the current streak). */
    public int shortNightsTotal;
    /** Someone noticed the morning air where they woke. */
    public int morningNotices;
    /** A deaf person did not notice someone struggling nearby. */
    public int missedNotices;
    /** Food-work attempts and successes, split by sleep debt — the
     *  measured deprivation effect (see {@link #noteWork}). */
    public int workAttemptsRested;
    public int workSuccessRested;
    public int workAttemptsDeprived;
    public int workSuccessDeprived;

    public NightState stateFor(int personId) {
        NightState s = states.get(personId);
        if (s == null) {
            s = new NightState();
            states.put(personId, s);
        }
        return s;
    }

    /** Hearing loss of a person (0..100). */
    public double hearingLossOf(Person p) {
        if (p == null) return 0;
        NightState s = states.get(p.id);
        return s == null ? 0 : s.hearingLoss;
    }

    /**
     * How sleep-deprived a person is right now, 0..2 — the number
     * {@code Agent} reads when it prices work. 0 = rested; 1 = one or
     * two short nights behind them, or running on an empty sleep need
     * today; 2 = three short nights in a row, or carrying the
     * exhaustion condition (which outlasts the streak that caused it).
     * Deterministic on state; draws no RNG.
     */
    public int deprivationLevel(Sim sim, Person p) {
        if (sim == null || p == null || !p.alive) return 0;
        NightState s = states.get(p.id);
        int streak = s == null ? 0 : s.shortNights;
        if (streak >= SHORT_NIGHTS_FOR_EXHAUSTION
                || p.body.hasCondition(Types.ConditionType.EXHAUSTION)) return 2;
        if (streak >= 1 || p.body.sleep < 20) return 1;
        return 0;
    }

    /**
     * Record one food-work attempt (forage / fish / hunt) and whether
     * it succeeded, split by whether the worker was sleep-deprived —
     * so the probe can measure the deprivation effect in live play
     * instead of asserting it. Called from {@code Agent}'s resolve
     * methods; counting only, no RNG, no log.
     */
    public void noteWork(Sim sim, Person p, boolean ok) {
        if (deprivationLevel(sim, p) >= 1) {
            workAttemptsDeprived++;
            if (ok) workSuccessDeprived++;
        } else {
            workAttemptsRested++;
            if (ok) workSuccessRested++;
        }
    }

    /**
     * A sleep-deprived mistake at work: tired hands fumble. Only at
     * deprivation level 2, and only sometimes — a small cut, logged
     * in plain words, counted. Draws only on {@code sim.nightRng}.
     */
    public void maybeWorkMistake(Sim sim, Person p) {
        if (deprivationLevel(sim, p) < 2) return;
        if (!sim.nightRng.chance(0.004)) return; // v2.0 realism: was 0.02 // v1.7.4 SOFTEN (Pedro, 2026-11-27): was 0.04
        mistakesFromDebt++;
        BodyPart hand = sim.nightRng.chance(0.5) ? BodyPart.HAND_LEFT : BodyPart.HAND_RIGHT;
        p.body.damagePart(hand, 8);
        p.body.addCondition(new BodyCondition(Types.ConditionType.CUT, hand, 12,
                sim.elapsedMinutes, "a cut from working half-asleep"));
        String handName = hand == BodyPart.HAND_LEFT ? "left hand" : "right hand";
        sim.log(sim.elapsedMinutes, EventLog.HEALTH, p.id, Phrasing.pick(sim,
                p.firstName + " cut " + Phrasing.poss(p) + " " + handName + " working half-asleep — too tired to be careful.",
                p.firstName + " dropped what " + Phrasing.subj(p) + " was carrying, too tired to hold on to it, and cut " + Phrasing.poss(p) + " " + handName + " on the way down.",
                p.firstName + " fumbled with tired hands and came back with a cut " + Phrasing.poss(p) + " " + handName + " to show for it."));
    }

    // ------------------------------------------------------------ hourly tick

    /** Hourly night work: sleep counting, the watch, insomnia, night sounds, moonlight fishing. */
    public void tickHourly(Sim sim) {
        int hour = sim.hourOfDay();
        // Sleep counting runs on the whole night window, including the
        // early morning (06:00-08:00), when isNight() is already false.
        if (hour >= 18 || hour < 8) {
            for (Person p : sim.people) {
                if (!p.alive || p.ageYears == 0) continue;
                if (p.activity == Types.Activity.SLEEP) stateFor(p.id).sleepMinutes += 60;
            }
        }
        // Dawn: handled at the wake transition, not here — see
        // maybeMorningNoticeOnWake, called from Agent.resolveActivity
        // when SLEEP ends. (v1.7.4: the old hour-6 tick picked a
        // sleeper and logged "woke" for someone still asleep.)
        if (!sim.isNight()) return;
        if (hour == 22) startNightWatch(sim);
        for (Person p : new ArrayList<>(sim.people)) {
            if (!p.alive || p.ageYears == 0) continue;
            maybeInsomnia(sim, p);
            maybeNightSound(sim, p);
            // Candles at night: the dark is less frightening while they
            // burn. (The draft put this in tickDaily, where isNight()
            // is always false at 08:00, so it never fired.)
            if (sim.livelihood.candles > 0) {
                p.mind.fear = Mind.clamp(p.mind.fear - 0.2);
            }
        }
        maybeMoonlightFish(sim);
    }

    /** One adult stays up tonight, in rotation — really up, tending the fire till the small hours. */
    private void startNightWatch(Sim sim) {
        int today = sim.dayNumber();
        if (lastWatchDay == today) return;
        Person watcher = pickWatcher(sim, true);
        if (watcher == null) watcher = pickWatcher(sim, false);
        if (watcher == null) return;
        lastWatcherId = watcher.id;
        lastWatchDay = today;
        watchNights++;
        stateFor(watcher.id).watchShifts++;
        // Real effect: the watcher is kept awake. TEND_FIRE for five
        // hours — the fire is kept, and the watcher does not sleep
        // till the small hours, then sleeps late. No flat sleep
        // penalty on top: the lost night IS the cost (the night comes
        // up short in the morning count). The rest sleep easier.
        watcher.activity = Types.Activity.TEND_FIRE;
        watcher.activityMinutesLeft = 300;
        watcher.activityElapsed = 0;
        watcher.activityTargetId = -1;
        watcher.activityDetail = "is on night watch.";
        watcher.location = Types.Place.BEACH;
        for (Person p : sim.people) {
            if (p.alive && p.id != watcher.id) p.mind.fear = Mind.clamp(p.mind.fear - 2);
        }
        sim.log(sim.elapsedMinutes, EventLog.SOCIAL, watcher.id, Phrasing.pick(sim,
                watcher.firstName + " is on night watch tonight — awake by the fire while the camp sleeps.",
                watcher.firstName + " took the night watch, and sat up with the dark so nobody else had to.",
                "Tonight " + watcher.firstName + " watches. The fire is kept, the dark is watched, and the camp sleeps easier for it."));
    }

    /**
     * Pick tonight's watcher. Strict pass: no exhaustion, no
     * pregnancy, nobody who has given up, never the last watcher.
     * Lenient pass (only if the strict one is empty — the watch is a
     * camp institution, someone always takes it): anyone adult, alive
     * and not exiled, still never twice running.
     */
    private Person pickWatcher(Sim sim, boolean strict) {
        List<Person> candidates = new ArrayList<>();
        for (Person p : sim.people) {
            if (!p.alive || p.ageYears < 18 || p.exiled || p.id == lastWatcherId) continue;
            if (p.departed || Escape.isAway(sim, p.id)) continue; // v2.0: nobody keeps watch from the lake or the sea
            if (strict) {
                if (p.body.hasCondition(Types.ConditionType.EXHAUSTION)) continue;
                if (p.pregnant) continue;
                if (p.mind.willToLive < 15) continue;
            }
            candidates.add(p);
        }
        if (candidates.isEmpty()) return null;
        return candidates.get(sim.nightRng.nextInt(candidates.size()));
    }

    /** A stressed or grieving person lies awake. One bad night per person per night, at most. */
    private void maybeInsomnia(Sim sim, Person p) {
        // Insomnia strikes in the small hours (23:00-05:00), not at bedtime.
        int hour = sim.hourOfDay();
        if (hour != 23 && hour > 5) return;
        if (stateFor(p.id).lastInsomniaDay == sim.dayNumber()) return;
        boolean troubled = p.mind.stress > 50 || p.mind.grief > 40 || p.mind.willToLive < 35;
        if (!troubled) return;
        if (!sim.nightRng.chance(0.02)) return;
        NightState s = stateFor(p.id);
        s.lastInsomniaDay = sim.dayNumber();
        s.insomniaNights++;
        insomniaEvents++;
        p.body.sleep = Body.clamp(p.body.sleep - 8, 0, 100);
        p.body.energy = Body.clamp(p.body.energy - 8, 0, 100);
        if (p.activity == Types.Activity.SLEEP) {
            // Real effect: the sleep itself is interrupted — awake for
            // five hours, staring at the dark, then back to sleep late.
            // The night comes up short in the morning count.
            p.activity = Types.Activity.IDLE;
            p.activityMinutesLeft = 300;
            p.activityElapsed = 0;
            p.activityTargetId = -1;
            p.activityDetail = "lies awake, unable to sleep.";
            sim.logIfPresent(sim.elapsedMinutes, EventLog.MOMENT, p.id, Phrasing.pickLogOrNull(sim,
                    p.firstName + " lay awake for hours, listening to the night, unable to sleep.",
                    p.firstName + " could not sleep — every sound was too loud, and sleep would not come.",
                    p.firstName + " lay awake in the dark, thinking too much to sleep, until the small hours were gone."));
        } else {
            // Already up in the small hours — the mind will not let go.
            sim.logIfPresent(sim.elapsedMinutes, EventLog.MOMENT, p.id, Phrasing.pickLogOrNull(sim,
                    p.firstName + " was still awake in the small hours, mind racing, no sleep in " + Phrasing.obj(p) + ".",
                    p.firstName + " could not settle — the night was half gone and sleep had not come at all.",
                    p.firstName + " sat up late with " + Phrasing.poss(p) + " own thoughts, too wound up to sleep."));
        }
    }

    /** A night sound, heard — or missed, if the hearer cannot hear. */
    private void maybeNightSound(Sim sim, Person p) {
        // Hearing fades gradually: the deafer the hearer, the fewer
        // night sounds reach them at all.
        double hear = 1.0 - hearingLossOf(p) / 100.0;
        if (hear <= 0.05) return;
        if (!sim.nightRng.chance(0.05 * hear)) return;
        // v1.7.4 sleep coherence: a sleeping person hears nothing in
        // the log — only someone actually awake at night (the watcher,
        // an insomniac) hears the sounds. The chance roll above stays
        // in draw order. (The old code logged "woke to ..." moments
        // for sleepers — 80-110 sleep violations per 30d run.)
        if (p.activity == Types.Activity.SLEEP) return;
        nightSounds++;
        List<String> sounds = new ArrayList<>();
        sounds.add("an owl called once, far off in the jungle");
        sounds.add("the waves kept their slow rhythm on the sand");
        sounds.add("something rustled in the dark beyond the firelight, and then was quiet");
        sounds.add("a night bird cried out, and the camp stirred in its sleep");
        sounds.add("a branch cracked somewhere in the jungle, sharp and sudden");
        sounds.add("the fire popped and hissed in the dark, and the embers shifted");
        sounds.add("something small splashed in the shallows, once, and then nothing");
        sounds.add("a palm frond brushed the shelter roof, soft and dry");
        sounds.add("the wind moved through the trees like a sigh");
        sounds.add("distant thunder rolled somewhere out at sea");
        sounds.add("a crab clicked across the sand, close enough to hear");
        sounds.add("the shelter ropes creaked in the wind, slow and patient");
        // Only what is actually so: rain sounds when it is raining, a
        // pig when there are pigs left to snuffle.
        if (sim.island.rainMmPerHour > 0.5) sounds.add("rain began tapping on the palm leaves overhead");
        if (sim.island.wildlife(Types.Wildlife.PIGS) > 0) sounds.add("a pig snuffled at the edge of the camp and moved on");
        String sound = sounds.get(sim.nightRng.nextInt(sounds.size()));
        // v1.8.12 W8 (uniqueness TIER 1): the two wrappers rotated
        // through the forever gate, so both were retired within days
        // and every night sound repeated the same base. pickLog
        // (7-day base retirement) plus the wider sound list keeps
        // each base days apart.
        sim.logIfPresent(sim.elapsedMinutes, EventLog.MOMENT, p.id, Phrasing.pickLogOrNull(sim,
                p.firstName + " lay awake, listening. " + Character.toUpperCase(sound.charAt(0)) + sound.substring(1) + ".",
                "In the dark, " + sound + ". " + p.firstName + " lay still until it passed."));
    }

    /** Bright-moon fishing: a real fish, caught by moonlight, out of the real fish. */
    private void maybeMoonlightFish(Sim sim) {
        if (sim.hourOfDay() != 23) return;
        double moonlight = Moon.moonlight(sim);
        if (moonlight < 0.5) return;
        if (!sim.nightRng.chance(0.20 * moonlight)) return;
        // The night watcher fishes first — they are awake anyway — then
        // the best fisher in camp. v1.8.12 (W8): the watcher check must
        // include awake — lastWatcherId can be stale (last night's
        // watcher, asleep by now), and naming a sleeper is a
        // sleep-probe violation.
        Person fisher = null;
        Person watcher = lastWatcherId >= 0 ? sim.getPerson(lastWatcherId) : null;
        if (watcher != null && watcher.alive && watcher.ageYears >= 16
                && watcher.activity != Types.Activity.SLEEP
                && watcher.skill(Types.Skill.FISHING) >= 5) {
            fisher = watcher;
        } else {
            double best = 5;
            for (Person p : sim.people) {
                // v1.7.4 sleep coherence: the fallback fisher must be
                // awake — a sleeper cannot fish by moonlight.
                if (p.alive && p.ageYears >= 16 && p.activity != Types.Activity.SLEEP
                        && p.skill(Types.Skill.FISHING) >= best) {
                    best = p.skill(Types.Skill.FISHING);
                    fisher = p;
                }
            }
        }
        if (fisher == null) return;
        if (sim.island.resource(Types.Resource.FISH) <= 5) return;
        // take() rounds per bucket, so a take of 1 always fails (the
        // rounding eats it) — a moonlight catch is two fish, like a
        // good daytime cast. See WildlifePopulations.take.
        if (!sim.wildlifePopulations.take(sim, Types.Wildlife.FISH, 2)) return;
        sim.island.addResource(Types.Resource.FISH, -4);
        moonlightCatches++;
        FoodItem fish = new FoodItem(Types.FoodKind.FISH_RAW, 2,
                sim.elapsedMinutes + Sim.DAY_MINUTES);
        sim.island.foodStores.add(fish);
        fisher.practice(Types.Skill.FISHING, 0.5, sim.elapsedMinutes);
        sim.log(sim.elapsedMinutes, EventLog.FOOD, fisher.id, Phrasing.pick(sim,
                fisher.firstName + " fished by moonlight and caught two fish in the silver water.",
                "The moon was bright enough to fish by, and " + fisher.firstName + " did — two fish, caught in the moonlight.",
                "By moonlight, " + fisher.firstName + " stood in the shallows and caught two fish."));
    }

    /** Dawn: a person who wakes in the morning window may notice the
     *  morning air where they slept. Called from Agent.resolveActivity
     *  when SLEEP ends — the person is already awake (IDLE) by then,
     *  so the line can never be logged for a sleeper. Once a day, at
     *  most. (v1.7.4 sleep coherence: replaces the old hour-6 tick,
     *  which picked a sleeper and logged "woke" for someone still
     *  asleep.) */
    public void maybeMorningNoticeOnWake(Sim sim, Person p) {
        // v1.8.2: dawn is 06:00 (Sim.isNight() is hour < 6). The old
        // 05:00 gate let the notice fire in the dark — hour 5 still
        // counts as night, so atmosphere() said "the dark is total"
        // under a "First light" prefix, and Pedro's log showed first
        // light at 11:56 PM once the clock bug put a waking here.
        int hour = sim.hourOfDay();
        if (hour < 6 || hour > 8) return;
        int today = sim.dayNumber();
        if (lastMorningNoticeDay == today) return;
        if (!sim.nightRng.chance(0.5)) return;
        lastMorningNoticeDay = today;
        morningNotices++;
        Types.Place place = p.location == null ? Types.Place.BEACH : p.location;
        sim.logIfPresent(sim.elapsedMinutes, EventLog.MOMENT, p.id, Phrasing.pickLogOrNull(sim,
                p.firstName + " woke at first light. " + atmosphere(sim, place),
                p.firstName + " woke to the morning air. " + atmosphere(sim, place),
                "First light, and " + p.firstName + " woke. " + atmosphere(sim, place)));
    }

    // ------------------------------------------------------------ daily tick

    /** Daily sleep debt and deafness. Runs at 08:00, after the night. */
    public void tickDaily(Sim sim) {
        // v1.8.12 W7 (bursts): this loop can log up to two HEALTH
        // lines per exhausted person in ONE minute — on a morning
        // when eight people hit three short nights together that is
        // 11 lines in a minute (bar 10). The state (EXHAUSTION + CUT
        // conditions) still applies to everyone; only the REPORTING
        // is capped — the morning's exhaustion is one event, not ten
        // (R14: log by salience). Budget: 4 exhaustion lines, 8
        // lines total per morning. The text is still picked before
        // the cap check, so the RNG draws are unchanged.
        int[] loggedToday = {0};
        for (Person p : new ArrayList<>(sim.people)) {
            if (!p.alive) continue;
            NightState s = stateFor(p.id);
            if (p.ageYears == 0) continue;
            // Sleep debt, measured in hours actually slept: a short
            // night is under six hours in the night window (18:00-
            // 08:00), naps included. Waking with the sleep need still
            // under 30 counts too — the night did not restore them.
            // (The draft's need-only test never fired in live play:
            // the engine restores sleep at +0.35/min, so dawn sleep
            // averages ~79 even after a short night.)
            boolean shortNight = s.sleepMinutes < SHORT_NIGHT_MINUTES || p.body.sleep < 30;
            s.sleepMinutes = 0;
            if (shortNight) {
                s.shortNights++;
                shortNightsTotal++;
                if (s.shortNights >= SHORT_NIGHTS_FOR_EXHAUSTION) {
                    exhaustionFromDebt++;
                    s.shortNights = 0;
                    p.body.addCondition(new BodyCondition(Types.ConditionType.EXHAUSTION, null, 30,
                            sim.elapsedMinutes, "exhaustion from nights without sleep"));
                    String line = Phrasing.pick(sim,
                            p.firstName + " is exhausted — three short nights in a row, and the body is giving out.",
                            p.firstName + " has not slept properly in days. " + Phrasing.subjCap(p) + " moves slowly, and forgets things.");
                    if (loggedToday[0] < 4) {
                        sim.log(sim.elapsedMinutes, EventLog.HEALTH, p.id, line);
                        loggedToday[0]++;
                    }
                    maybeMistake(sim, p, loggedToday);
                }
            } else {
                s.shortNights = 0;
            }
            // Deafness with age — faster when an ear is already damaged.
            if (p.ageYears >= 60) {
                double before = s.hearingLoss;
                double rate = 0.02 + (p.ageYears >= 75 ? 0.05 : 0);
                if (p.body.partCondition(BodyPart.EAR_LEFT) < 70) rate += 0.01;
                if (p.body.partCondition(BodyPart.EAR_RIGHT) < 70) rate += 0.01;
                s.hearingLoss = Body.clamp(s.hearingLoss + rate, 0, 100);
                int[] thresholds = {25, 50, 75};
                for (int t : thresholds) {
                    if (before < t && s.hearingLoss >= t) {
                        hearingNotices++;
                        s.hearingNoticedMinute = sim.elapsedMinutes;
                        sim.log(sim.elapsedMinutes, EventLog.HEALTH, p.id, t == 25
                                ? Phrasing.pick(sim,
                                p.firstName + " keeps asking people to repeat themselves. The hearing is starting to go.",
                                p.firstName + " missed what was said, again, and pretended not to.")
                                : t == 50
                                ? Phrasing.pick(sim,
                                p.firstName + " can barely hear a normal voice now. People have learned to face " + Phrasing.obj(p) + " and speak up.",
                                p.firstName + " does not hear the birds any more, or the waves unless they are close.")
                                : Phrasing.pick(sim,
                                p.firstName + " is nearly deaf now. The camp touches " + Phrasing.poss(p) + " shoulder before speaking.",
                                p.firstName + " hears almost nothing these days, and reads faces instead of words."));
                        break;
                    }
                }
            }
        }
    }

    /** A sleep-deprived mistake: a cut, a dropped tool, a burned hand.
     *  The roll and the CUT condition always happen; only the line is
     *  budget-capped (see tickDaily). The line carries the v1.8.10
     *  witness tail — "cut a hand" is an injury onset per the
     *  descriptive probe, so it must name a helper or state alone
     *  instead of relying on the choke's luck-of-the-draw tail. */
    private void maybeMistake(Sim sim, Person p, int[] loggedToday) {
        if (!sim.nightRng.chance(0.1)) return; // v2.0 realism: was 0.5
        mistakesFromDebt++;
        p.body.addCondition(new BodyCondition(Types.ConditionType.CUT, BodyPart.HAND_LEFT, 15,
                sim.elapsedMinutes, "a cut from working half-asleep"));
        String line = Phrasing.pick(sim,
                p.firstName + " cut a hand working half-asleep — a stupid cut, from being too tired to be careful.",
                p.firstName + " dropped a tool on " + Phrasing.poss(p) + " own foot, too tired to catch it.");
        if (loggedToday[0] < 8) {
            sim.log(sim.elapsedMinutes, EventLog.HEALTH, p.id, line + Phrasing.witnessTail(sim, p));
            loggedToday[0]++;
        }
    }

    // ------------------------------------------------------------ smell and sound of places

    /**
     * What a place smells and sounds like — its character, fixed, plus
     * what the air is doing right now. The identity line never
     * flickers (it is the place, the way the place description is the
     * place); the second sentence is read from live state — rain,
     * wind, moonlight, dark — so the page reads differently as the
     * island changes, and never claims rain on a dry day.
     */
    private static final String[] PLACE_IDENTITY = {
        // BEACH
        "The beach smells of salt and sun-warmed sand, and the waves keep their slow rhythm, in and out, all day and all night.",
        // JUNGLE
        "The jungle smells of rot and flowers, green and thick, loud with insects and birds, layer on layer of sound.",
        // STREAM
        "The stream smells cold and clean, like stone and rain, and sounds like a small bell, always moving, always the same.",
        // SPRING
        "The spring is still and clear, and the air around it smells of nothing at all — clean, like the first morning.",
        // CAVE
        "The cave smells of cold stone and old smoke, and is dark and still; every sound comes back doubled off the walls.",
        // HILLTOP
        "The hilltop smells of wind and dry grass, and up here the wind is the only sound, with the whole island below.",
        // CLIFFS
        "The cliffs smell of salt spray and seabirds, and the sea booms against the rock below while gulls wheel in the updraught.",
        // COVE
        "The cove smells of warm rock and still water, calm as glass, the quietest water on the island — a held breath of a place.",
        // CRATER (v2.0 Phase 1)
        "The crater smells of hot stone and sulphur, and the ground ticks as it cools; the air shimmers above the black rock.",
        // FAR_BEACH
        "The far beach smells of salt and turtle sand, and the waves come in long and slow, further from camp than anywhere else.",
        // MANGROVE
        "The mangrove smells of brackish water and mud, and the reeds hiss in the wind while crabs click in the shallows.",
        // VALLEY
        "The valley smells of turned earth and green growth, and the terraces hold the day's warmth long after dark.",
        // OLD_SETTLEMENT
        "The old settlement smells of dust and old wood, and the wind moves through empty doorways where people once lived.",
        // FALLS
        "The falls smell of cold spray and wet rock, and the water never stops falling, a sound that drowns out everything else.",
        // SIGNAL_POINT
        "The signal point smells of wind and salt spray, and up here the sea is everywhere, with nothing between you and the horizon.",
        // DEEP_JUNGLE
        "The deep jungle smells of rot and flowers, thicker even than the jungle at camp, and the dark between the trees is total.",
        // LAGOON
        "The lagoon smells of warm salt and weed, and the water lies flat and pale inside the reef, where the surf is only a far-off hush.",
        // BIRD_ROCKS
        "The bird rocks smell sharp and chalky, and the noise never stops: thousands of wings and voices over the white-streaked stone.",
        // BAMBOO_GROVE
        "The bamboo grove smells green and dry, and the tall stems knock together in the wind like slow, hollow drums.",
        // IRONWOOD_STAND
        "The ironwood stand smells of resin and deep shade, and the old trunks stand close and still, with hardly a sound under them.",
        // SWAMP
        "The swamp smells of black mud and standing water, and the air hums with insects over pools that never quite move.",
        // LAKE
        "The lake smells of fresh water and wet reeds, and it lies wide and quiet in the hills, with fish rings spreading on its surface.",
        // HIGH_PEAK
        "The high peak smells of cold stone and thin air, and from here the whole island is laid out below, ringed with white surf.",
        // NORTH_REEF
        "The north reef smells of salt and wet coral, and the swell breaks along it in a long white line, loud even on a calm day.",
        // SEA_CAVES
        "The sea caves smell of kelp and cold rock, and the swell booms and sighs in the dark hollows with every wave.",
        // ISLET
        "The islet smells of dry sand and seabirds, a low scrap of ground with the sea all round it and the big island across the water.",
    };

    /** What a place smells and sounds like, today. Deterministic on place and live state (no RNG). */
    public static String atmosphere(Sim sim, Types.Place place) {
        if (sim == null || place == null) return "";
        int idx = place.ordinal();
        if (idx < 0 || idx >= PLACE_IDENTITY.length) return "";
        String identity = PLACE_IDENTITY[idx];
        String detail;
        if (sim.island.storm) detail = "The wind is hard, and the rain comes sideways.";
        else if (sim.island.rainMmPerHour > 2) detail = "Rain drums on the leaves.";
        else if (sim.island.rainMmPerHour > 0.5) detail = "A light rain is falling.";
        else if (sim.isNight() && Moon.moonlight(sim) >= 0.7) detail = "Moonlight lies across the island, bright enough to see by.";
        else if (sim.isNight() && Moon.moonlight(sim) < 0.1) detail = "Away from the fire, the dark is total.";
        else if (sim.isNight()) detail = "The night is quiet, except for the island's own sounds.";
        else if (sim.island.windKmh > 25) detail = "The wind is strong enough to lean on.";
        else if (sim.island.tempC > 33) detail = "The heat shimmers off the sand.";
        else detail = "A light breeze moves through.";
        return identity + " " + detail;
    }

    // ------------------------------------------------------------ person page / front page

    /** Sleep state in plain words: rested (unmarked), tired, exhausted. */
    public static String sleepWord(Sim sim, Person p) {
        if (sim == null || p == null) return "rested";
        int level = sim.nightSenses.deprivationLevel(sim, p);
        if (level >= 2) return "exhausted";
        if (level == 1) return "tired";
        return "rested";
    }

    /** Lines for a person's page (empty when nothing applies). */
    public String summary(Sim sim, Person p) {
        if (sim == null || p == null) return "";
        NightState s = states.get(p.id);
        StringBuilder sb = new StringBuilder();
        int level = deprivationLevel(sim, p);
        if (level >= 2) {
            sb.append("Exhausted — has not slept properly in days. ");
        } else if (level == 1) {
            int n = s == null ? 0 : s.shortNights;
            sb.append("Tired — ").append(n <= 0 ? "running on too little sleep. " : n + (n == 1 ? " short night in a row. " : " short nights in a row. "));
        }
        if (s != null) {
            if (s.insomniaNights > 0) {
                sb.append("Sleeps badly — ").append(s.insomniaNights).append(s.insomniaNights == 1 ? " bad night" : " bad nights").append(" so far. ");
            }
            if (s.watchShifts > 0) {
                sb.append("Has taken ").append(s.watchShifts).append(s.watchShifts == 1 ? " night watch." : " night watches. ");
            }
            if (s.hearingLoss >= 25) {
                sb.append("Hearing: ").append(s.hearingLoss >= 75 ? "nearly deaf" : s.hearingLoss >= 50 ? "hard of hearing" : "fading").append(". ");
            }
        }
        if (lastWatcherId == p.id) {
            if (lastWatchDay == sim.dayNumber()) sb.append("On night watch tonight. ");
            else if (lastWatchDay == sim.dayNumber() - 1) sb.append("Took the night watch last night. ");
        }
        return sb.toString().trim();
    }

    /** One line for the front page ("The island today"), or null when there is nothing to say yet. */
    public String frontLine(Sim sim) {
        if (sim == null || watchNights == 0) return null;
        StringBuilder sb = new StringBuilder("Night: ");
        sb.append(Moon.phaseName(sim)).append(". ");
        Person watcher = lastWatcherId >= 0 ? sim.getPerson(lastWatcherId) : null;
        if (watcher != null && watcher.alive) {
            sb.append(watcher.firstName).append(" is on watch tonight. ");
        }
        int tired = 0;
        for (Person p : sim.people) {
            if (p.alive && p.ageYears > 0 && deprivationLevel(sim, p) >= 1) tired++;
        }
        if (tired > 0) {
            sb.append(tired).append(tired == 1 ? " person is" : " people are").append(" short on sleep. ");
        }
        if (insomniaEvents > 0) {
            sb.append(insomniaEvents).append(insomniaEvents == 1 ? " bad night" : " bad nights").append(" so far. ");
        }
        return sb.toString().trim();
    }

    /** The night, in full, for the front page "Night" section. */
    public String nightSummary(Sim sim) {
        if (sim == null) return "";
        StringBuilder sb = new StringBuilder();
        sb.append(Moon.summary(sim)).append(" ");
        Person watcher = lastWatcherId >= 0 ? sim.getPerson(lastWatcherId) : null;
        if (watcher != null && watcher.alive) {
            sb.append(watcher.firstName).append(" is on watch tonight. ");
        } else {
            sb.append("No watch has been set yet. ");
        }
        List<String> tiredNames = new ArrayList<>();
        for (Person p : sim.people) {
            if (!p.alive || p.ageYears == 0) continue;
            NightState s = states.get(p.id);
            int n = s == null ? 0 : s.shortNights;
            if (deprivationLevel(sim, p) >= 2) {
                tiredNames.add(p.firstName + " is exhausted");
            } else if (n >= 1) {
                tiredNames.add(p.firstName + " (" + n + (n == 1 ? " short night" : " short nights") + ")");
            }
        }
        if (tiredNames.isEmpty()) {
            sb.append("Everyone slept well last night. ");
        } else {
            sb.append("Short on sleep: ");
            for (int i = 0; i < tiredNames.size(); i++) {
                if (i > 0) sb.append(", ");
                sb.append(tiredNames.get(i));
            }
            sb.append(". ");
        }
        sb.append(insomniaEvents).append(insomniaEvents == 1 ? " bad night" : " bad nights")
                .append(", ").append(nightSounds).append(" night sounds heard, ")
                .append(moonlightCatches).append(" fish caught by moonlight so far. ");
        if (sim.isNight()) {
            sb.append("It is night now — the camp is asleep except the watch.");
        }
        return sb.toString().trim();
    }

    // ------------------------------------------------------------ persistence

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        List<Object> list = new ArrayList<>();
        List<Integer> ids = new ArrayList<>(states.keySet());
        java.util.Collections.sort(ids);
        for (int id : ids) {
            Map<String, Object> sm = states.get(id).toJson();
            sm.put("id", id);
            list.add(sm);
        }
        m.put("states", list);
        m.put("lastWatcherId", lastWatcherId);
        m.put("lastWatchDay", lastWatchDay);
        m.put("lastMorningNoticeDay", lastMorningNoticeDay);
        m.put("insomniaEvents", insomniaEvents);
        m.put("watchNights", watchNights);
        m.put("nightSounds", nightSounds);
        m.put("moonlightCatches", moonlightCatches);
        m.put("exhaustionFromDebt", exhaustionFromDebt);
        m.put("mistakesFromDebt", mistakesFromDebt);
        m.put("hearingNotices", hearingNotices);
        m.put("shortNightsTotal", shortNightsTotal);
        m.put("morningNotices", morningNotices);
        m.put("missedNotices", missedNotices);
        m.put("workAttemptsRested", workAttemptsRested);
        m.put("workSuccessRested", workSuccessRested);
        m.put("workAttemptsDeprived", workAttemptsDeprived);
        m.put("workSuccessDeprived", workSuccessDeprived);
        return m;
    }

    public void fromJson(Map<String, Object> m) {
        states.clear();
        for (Object o : Json.list(m, "states")) {
            if (!(o instanceof Map)) continue;
            Map<String, Object> sm = (Map<String, Object>) o;
            int id = Json.integer(sm, "id", -1);
            if (id < 0) continue;
            NightState s = new NightState();
            s.insomniaNights = Json.integer(sm, "insomnia", 0);
            s.shortNights = Json.integer(sm, "shortNights", 0);
            s.sleepMinutes = Json.integer(sm, "sleepMinutes", 0);
            s.watchShifts = Json.integer(sm, "watchShifts", 0);
            s.hearingLoss = Json.num(sm, "hearingLoss", 0);
            s.hearingNoticedMinute = Json.lng(sm, "hearingNoticed", -1);
            s.lastInsomniaDay = Json.integer(sm, "lastInsomniaDay", -1);
            states.put(id, s);
        }
        lastWatcherId = Json.integer(m, "lastWatcherId", -1);
        lastWatchDay = Json.integer(m, "lastWatchDay", -1);
        lastMorningNoticeDay = Json.integer(m, "lastMorningNoticeDay", -1);
        insomniaEvents = Json.integer(m, "insomniaEvents", 0);
        watchNights = Json.integer(m, "watchNights", 0);
        nightSounds = Json.integer(m, "nightSounds", 0);
        moonlightCatches = Json.integer(m, "moonlightCatches", 0);
        exhaustionFromDebt = Json.integer(m, "exhaustionFromDebt", 0);
        mistakesFromDebt = Json.integer(m, "mistakesFromDebt", 0);
        hearingNotices = Json.integer(m, "hearingNotices", 0);
        shortNightsTotal = Json.integer(m, "shortNightsTotal", 0);
        morningNotices = Json.integer(m, "morningNotices", 0);
        missedNotices = Json.integer(m, "missedNotices", 0);
        workAttemptsRested = Json.integer(m, "workAttemptsRested", 0);
        workSuccessRested = Json.integer(m, "workSuccessRested", 0);
        workAttemptsDeprived = Json.integer(m, "workAttemptsDeprived", 0);
        workSuccessDeprived = Json.integer(m, "workSuccessDeprived", 0);
    }
}
