package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.List;

/**
 * Agent logic: what each living person does each sim-minute.
 *
 * <p>Design notes for performance: per-tick work is a few dozen arithmetic
 * operations per person. Decisions happen only when an activity finishes.
 * Strings are built only for actual log events, never per tick.
 *
 * <p>Behaviour rules:
 * <ul>
 *   <li>Needs drive everything: thirst, then hunger, then sleep, warmth,
 *       shelter, safety, social, comfort.</li>
 *   <li>Skills start near zero and grow only by doing (see
 *       {@link Person#practice}). Success depends on skill, tools, weather,
 *       health and luck.</li>
 *   <li>Will to live below 30 means withdrawal: the person stops seeking
 *       food and company. Below 15 they stop trying. Others may notice and
 *       comfort them — or not.</li>
 * </ul>
 */
public final class Agent {

    private Agent() {}

    // ------------------------------------------------------------------ tick

    /** One sim-minute for one person. Called by {@link Sim#tick()}. */
    public static void tickPerson(Sim sim, Person p) {
        if (!p.alive) return;
        // v1.6 escape: a person at sea on the raft lives by the sea's
        // rules, not the camp's — needs fall with nothing to answer
        // them, and the sea itself can kill.
        if (Escape.isAtSea(sim, p.id)) { Escape.tickAtSea(sim, p); return; }
        // v1.7 world beyond: a person missing after a lost canoe trip
        // lives by the far shore's rules, not the camp's — needs fall
        // with little to answer them, and the far shore keeps them alive
        // until they paddle home.
        if (Sim.V17_G7_BEYOND_ISLAND && BeyondIsland.isMissing(sim, p.id)) { BeyondIsland.tickMissing(sim, p); return; }
        // v1.5 H2: only true infants stay helpless. Toddlers and older
        // children go through the normal tick (and the child decision
        // path in decide()).
        if (Development.isInfant(p)) { // infant born on the island
            tickInfant(sim, p);
            return;
        }
        // v2.0 out-camp: someone living on the far side of the island keeps
        // the out-camp's hours; the body runs as it does anywhere.
        if (Outpost.living(p)) {
            Outpost.tick(sim, p);
            updateVitals(sim, p);
            progressConditions(sim, p);
            Blood.tick(sim, p);
            if (p.alive) Pain.update(sim, p);
            checkDeath(sim, p);
            return;
        }
        // v2.0 geography: turning up somewhere new means having walked there.
        if (p.lastPlace != null && p.lastPlace != p.location) Geography.moved(sim, p, p.lastPlace, p.location);
        p.lastPlace = p.location;
        // v2.0 interaction realism: getting hurt or falling ill in the
        // middle of a job ends the job.
        if (p.activityMinutesLeft > 5 && p.activity != Types.Activity.REST && p.activity != Types.Activity.SLEEP
                && ((Realism.badHand(p) && Realism.handWork(p.activity))
                        || (Realism.tooSickToWork(p) && Realism.hardWork(p.activity))
                        || (sim.island.storm && Realism.stormBarred(p.activity)))
                && !(sim.island.totalMeals(sim.elapsedMinutes) < 1 && p.body.hunger < 30)) {
            p.activity = Types.Activity.REST;
            p.activityMinutesLeft = 60;
            p.activityDetail = sim.island.storm && !Realism.tooSickToWork(p) && !Realism.badHand(p)
                    ? "gives it up and runs for cover as the storm comes in."
                    : "stops work and sits down — in no state to carry on.";
        }
        decayNeeds(sim, p);
        // v1.8.2 survival instincts (Pedro): when a vital need goes
        // critical mid-activity, the person drops the non-essential
        // activity and goes to meet the need — never keeps playing or
        // crafting while dying of thirst or hunger. The activity is cut
        // (not resolved — no completion line for work abandoned) and
        // decide() runs this same minute, routing to drink/eat/forage.
        // Exiles are excluded: their WITHDRAWN is the exile state, not
        // a droppable activity, and their solo survival is counted in
        // Customs.daily. SLEEP is never cut (Types.isNonEssential).
        if (!p.exiled && p.activityMinutesLeft > 0
                && Types.isNonEssential(p.activity)
                && (p.body.thirst < 25 || p.body.hunger < 25)) {
            Types.Activity dropped = p.activity;
            p.activity = Types.Activity.IDLE;
            p.activityMinutesLeft = 0;
            p.activityElapsed = 0;
            p.activityDetail = "";
            sim.log(sim.elapsedMinutes, EventLog.MOMENT, p.id, Phrasing.pickLog(sim,
                    p.firstName + " drops the " + activityName(dropped) + " — "
                            + (p.body.thirst < 25 ? "too thirsty" : "too hungry")
                            + " to go on.",
                    p.firstName + " drops the " + activityName(dropped) + " and sits down hard — "
                            + (p.body.thirst < 25 ? "too thirsty" : "too hungry")
                            + " to go on.",
                    p.firstName + " drops the " + activityName(dropped) + " mid-task — "
                            + (p.body.thirst < 25 ? "too thirsty" : "too hungry")
                            + " to go on.",
                    p.firstName + " drops the " + activityName(dropped) + ", hands shaking — "
                            + (p.body.thirst < 25 ? "too thirsty" : "too hungry")
                            + " to go on.",
                    p.firstName + " drops the " + activityName(dropped) + " and leans against a tree — "
                            + (p.body.thirst < 25 ? "too thirsty" : "too hungry")
                            + " to go on.",
                    p.firstName + " drops the " + activityName(dropped) + " — "
                            + (p.body.thirst < 25 ? "too thirsty" : "too hungry")
                            + " to go on, and goes to find what " + Phrasing.subj(p) + " needs."));
        }
        // v1.8.12 (W1, deep gap 5): the one exception to "SLEEP is never
        // cut" — critical thirst. A 7-hour sleep drains ~42 thirst, so
        // anyone going to bed below ~45 wakes at 0 with cracked lips,
        // for what is really one night without water. A sleeper whose
        // thirst falls under 25 wakes parched and drinks first; decide()
        // runs this same minute and routes to DRINK before SLEEP (see
        // decide()). Hunger does not cut sleep — a hungry sleeper keeps
        // sleeping; only thirst can kill overnight.
        if (!p.exiled && p.activityMinutesLeft > 0
                && p.activity == Types.Activity.SLEEP && p.body.thirst < 25) {
            p.activity = Types.Activity.IDLE;
            p.activityMinutesLeft = 0;
            p.activityElapsed = 0;
            p.activityDetail = "";
            sim.log(sim.elapsedMinutes, EventLog.MOMENT, p.id, Phrasing.pickLog(sim,
                    p.firstName + " wakes up parched — too thirsty to sleep on — and goes for water.",
                    p.firstName + " wakes up parched, mouth dry as dust, and stumbles off for water.",
                    p.firstName + " wakes up parched, throat raw, and goes looking for water in the dark.",
                    p.firstName + " wakes up parched and cannot get back to sleep until " + Phrasing.subj(p) + " has drunk.",
                    p.firstName + " wakes up parched, lips cracked, and heads for the water.",
                    p.firstName + " wakes up parched in the night and goes for water before trying to sleep again.",
                    p.firstName + " wakes up parched, swallowing with nothing to swallow, and goes for water.",
                    p.firstName + " wakes up parched — the thirst will not wait for morning — and goes for water."));
        }
        updateVitals(sim, p);
        progressConditions(sim, p);
        // v1.5 H8/H10: bleeding is a per-minute drain, pain is derived
        // from what the body is suffering right now.
        Blood.tick(sim, p);
        if (p.alive) Pain.update(sim, p);
        if (p.activityMinutesLeft > 0) {
            p.activityMinutesLeft--;
            p.activityElapsed++;
            if (p.activityMinutesLeft == 0) resolveActivity(sim, p);
        } else {
            decide(sim, p);
        }
        checkDeath(sim, p);
    }

    /** Readable noun for a dropped activity ("the tool-making"), for the
     *  v1.8.2 survival-interrupt line. Only non-essential activities
     *  reach it; anything else falls back to the activity name. */
    private static String activityName(Types.Activity a) {
        switch (a) {
            case SOCIALIZE: return "conversation";
            case ARGUE: return "argument";
            case COMFORT: return "visit";
            case TEACH: return "lesson";
            case LEAD: return "meeting";
            case EXPLORE: return "exploring";
            case CLIMB: return "climb";
            case SWIM: return "wash";
            case MAKE_TOOL: return "tool-making";
            case MAKE_CLOTHES: return "sewing";
            case MAKE_SALT: return "salt-making";
            case DRY_FOOD: return "drying";
            case PLANT_TREE: return "planting";
            case BUILD_RAFT: return "raft work";
            case TEND_FARM: return "garden work";
            case WATCH_SEA: return "watch";
            case TEND_SIGNAL_FIRE: return "signal fire";
            case MAKE_SOS: return "SOS";
            case BUILD_COLLECTOR: return "collector work";
            case DIG_LATRINE: return "digging";
            case MAINTAIN: return "mending";
            case WITHDRAWN: return "silence";
            default: return a.name().toLowerCase().replace('_', ' ');
        }
    }

    // ------------------------------------------------------------- needs/vitals

    private static void decayNeeds(Sim sim, Person p) {
        Body b = p.body;
        boolean sleeping = p.activity == Types.Activity.SLEEP;
        boolean night = sim.isNight();
        boolean raining = sim.island.rainMmPerHour > 0.5;

        // Hunger: ~32 h from full to empty. One good meal covers most of a day.
        // v1.5 H2: small bodies need less — toddlers and young children
        // burn food and water about half as fast as adults, or no child
        // could survive a lean week on shared stores.
        double needScale = Development.isYoungChild(p) ? 0.5 : 1.0;
        // v1.9.1 M1 (round4-m1-spec): an exile lives by the cliffs lottery
        // (Customs.upkeepExiles), not by camp metabolism — hunger/thirst do
        // not decay per minute out there. Every other need still decays.
        if (!p.exiled) {
            b.hunger = Body.clamp(b.hunger - 0.052 * needScale, 0, 100);
            // Thirst: ~17 h from full to empty.
            b.thirst = Body.clamp(b.thirst - 0.10 * needScale, 0, 100);
        }
        // Sleep: drains while awake, restores while asleep. Mosquitoes
        // keep an uncovered sleeper awake outdoors at night (v1.5 H4).
        if (sleeping) {
            double gain = 0.35;
            if (night && !sim.island.hasShelter()) {
                gain *= 0.55 + 0.45 * Clothing.insectProtection(p) / 100.0;
            }
            // v1.5 H10: pain keeps a person from resting properly.
            gain *= Pain.sleepFactor(p);
            b.sleep = Body.clamp(b.sleep + gain, 0, 100);
        } else b.sleep = Body.clamp(b.sleep - 0.055, 0, 100);

        // Warmth drifts toward the environment. Fire, shelter and dry
        // clothes help; rain, wind and night hurt.
        // v1.5 H4/H20: what someone wears adds warmth and blunts the rain,
        // and a dying ember warms far less than a roaring fire.
        double target = 70;
        if (night) target -= 18;
        if (raining) target -= 25 * (1 - Clothing.rainProtection(p) / 100.0);
        if (sim.island.fireLit && p.location == Types.Place.BEACH) {
            target += 25 * Fire.warmthFactor(sim);
        }
        target += Clothing.warmthBonus(p);
        if (sim.island.hasShelter() && night) target += 12;
        if (sim.island.tempC < 20) target -= 10;
        if (sim.island.tempC > 33) target += 5;
        double delta = (target - b.warmth) * 0.004;
        b.warmth = Body.clamp(b.warmth + delta, 0, 100);

        // Shelter need: bad when exposed at night or in a storm.
        if ((night || sim.island.storm) && !sim.island.hasShelter()) {
            b.shelter = Body.clamp(b.shelter - 0.08, 0, 100);
        } else if (sim.island.hasShelter()) {
            b.shelter = Body.clamp(b.shelter + 0.02, 0, 100);
        }
        // Safety: slowly falls alone in the dark, rises with company/fire.
        int nearby = sim.countAliveNear(p, p.location);
        if (night && nearby <= 1 && !sim.island.fireLit) b.safety = Body.clamp(b.safety - 0.02, 0, 100);
        else if (nearby >= 3 || sim.island.fireLit) b.safety = Body.clamp(b.safety + 0.01, 0, 100);
        // Social, hygiene, comfort: slow drift.
        // v2.0: company is felt by being among people, not only by a
        // formal "socialize" action. Before, the need only ever refilled on
        // that one action and sat at 0 for people who talked all day.
        boolean asleepNow = p.activity == Types.Activity.SLEEP;
        if (!asleepNow) {
            boolean outgoing = p.mind.extraversion > 60;
            // Settles toward what the company at hand offers: a crowd fills
            // an outgoing person less completely than a quiet one.
            double want = nearby >= 4 ? (outgoing ? 78 : 88) : nearby == 3 ? (outgoing ? 66 : 80)
                    : nearby == 2 ? (outgoing ? 50 : 66) : (outgoing ? 8 : 22);
            b.social = Body.clamp(b.social + (want - b.social) * (nearby <= 1 ? 0.0012 : 0.002), 0, 100);
        }
        b.hygiene = Body.clamp(b.hygiene - 0.008, 0, 100);
        // v1.5 H17: rain rinses, but only a little (+0.005/min, not
        // +0.02) — at the old rate hygiene climbed forever in a rainy
        // climate, the H6 wash hook never fired, and SWIMMING could never
        // grow in live play (measured: hygiene 70 -> 87 over 10 days,
        // zero swims in 60 days). A rinse offsets the decay; it is not a shower.
        if (raining) b.hygiene = Body.clamp(b.hygiene + 0.005, 0, 100); // rain rinse
        // v2.0: comfort settles toward what the person's situation
        // actually offers (shelter, fire, a full belly, no pain, dry
        // weather). Before, it only ever fell and sat at 0 for everyone.
        double ease = 30 + (sim.island.hasShelter() ? 18 : 0) + (sim.island.fireLit ? (night ? 14 : 6) : 0)
                + (b.hunger > 50 ? 8 : b.hunger < 25 ? -10 : 0) + (b.sleep > 50 ? 5 : -5)
                - (raining && !sim.island.hasShelter() ? 18 : 0) - Math.min(25, b.pain * 0.4)
                + (b.hygiene > 50 ? 5 : 0);
        b.comfort = Body.clamp(b.comfort + (Body.clamp(ease, 0, 90) - b.comfort) * 0.004, 0, 100);

        // Energy: drains while active, restores while resting/sleeping.
        if (sleeping) b.energy = Body.clamp(b.energy + 0.25, 0, 100);
        else if (p.activity == Types.Activity.REST) b.energy = Body.clamp(b.energy + 0.12, 0, 100);
        else b.energy = Body.clamp(b.energy - 0.02, 0, 100);
        if (b.energy <= 0 && p.activity != Types.Activity.SLEEP) {
            startActivity(sim, p, Types.Activity.SLEEP, 360, Phrasing.subjCap(p) + " is exhausted and lies down where " + Phrasing.subj(p) + " stands.");
        }
    }

    private static void updateVitals(Sim sim, Person p) {
        Body b = p.body;
        b.hydration = Body.clamp(b.thirst * 0.9 + 5, 0, 100);
        // Core temperature follows warmth need.
        double targetTemp = 37.0 - (70 - b.warmth) * 0.03 + (b.warmth > 90 ? 0.3 : 0);
        b.coreTempC = b.coreTempC + (targetTemp - b.coreTempC) * 0.002;
        // Heart rate: exertion, fear, fever raise it.
        double targetHr = 70 + (100 - b.energy) * 0.3 + p.mind.fear * 0.2
                + (b.hasCondition(Types.ConditionType.FEVER) ? 15 : 0);
        if (p.activity == Types.Activity.SLEEP) targetHr = 58;
        b.heartRate = b.heartRate + (targetHr - b.heartRate) * 0.01;
        // Blood sugar: falls with hunger, rises after eating; diabetics swing harder.
        double sugarTarget = 90 + b.hunger * 0.15;
        if (p.diabetic) sugarTarget += (b.hunger < 30 ? 60 : -10); // lows then rebound highs
        b.bloodSugar = b.bloodSugar + (sugarTarget - b.bloodSugar) * 0.002;
        // Blood oxygen: asthma attacks and exhaustion lower it.
        // v1.5 H12: damaged lungs cannot take in enough air either.
        double targetO2 = 98;
        if (b.hasCondition(Types.ConditionType.ASTHMA_ATTACK)) targetO2 = 90;
        targetO2 -= Organs.lungOxygenPenalty(p);
        b.bloodOxygen = b.bloodOxygen + (targetO2 - b.bloodOxygen) * 0.01;
        // v1.5 H8: blood pressure is a derived vital — it falls as blood
        // is lost, and the heart races to compensate.
        Blood.deriveVitals(sim, p);
    }

    // -------------------------------------------------------------- conditions

    // v1.8.12 W3 (research R6): one minute of wound life. Cleanliness
    // decays in heat, humidity and dirt (a dressing slows it); the
    // local infection load rises with dirt, heat and humidity — a dirty
    // wound in tropical heat reaches a dangerous load in ~2 days, a
    // clean cool one barely moves. The load falls ONLY when the wound
    // was irrigated clean (or dressed with herbs) AND its owner is
    // resting — working through it does not clean it. Deterministic
    // on state; no RNG draw.
    private static void tickWoundInfection(Sim sim, Person p, BodyCondition c) {
        double decay = 0.00008 * WoundCare.heatHumidityFactor(sim);
        if (p.body.hygiene < 40) decay *= 1.5;
        if (c.bandaged) decay *= 0.5;
        c.cleanliness = Body.clamp(c.cleanliness - decay, 0, 1);
        double growth = 0.0001 * (1.2 - c.cleanliness) * WoundCare.heatHumidityFactor(sim);
        if (c.bandaged) growth *= 0.6;
        if (p.body.hygiene < 40) growth *= 1.5;
        c.infection = Body.clamp(c.infection + growth, 0, 1);
        boolean resting = p.activity == Types.Activity.SLEEP || p.activity == Types.Activity.REST;
        if (c.cleaned && resting) {
            c.infection = Body.clamp(c.infection - 0.0004, 0, 1);
        }
    }

    private static void progressConditions(Sim sim, Person p) {
        Body b = p.body;
        long now = sim.elapsedMinutes;

        // Dehydration: thirst at zero makes it worse, drinking makes it better.
        if (b.thirst <= 0.5) {
            BodyCondition c = b.getCondition(Types.ConditionType.DEHYDRATION);
            if (c == null) {
                b.addCondition(new BodyCondition(Types.ConditionType.DEHYDRATION, null, 5, now,
                        "gone too long without water"));
                // v1.8.12 (W1, deep gap 5): "badly dehydrated — lips
                // cracked, head pounding" for a single night without
                // water is overwrought — a 7-hour sleep drains ~42
                // thirst, so anyone going to bed below ~45 wakes at 0.
                // Under a day since the last drink, the line is milder
                // (parched, dry-mouthed); the severe wording is kept
                // for a genuinely long dry stretch.
                boolean firstNight = now - p.lastDrankMinute < Sim.DAY_MINUTES;
                sim.log(now, EventLog.HEALTH, p.id, firstNight ? Maturity.var(sim,
                        p.firstName + " is parched — " + Phrasing.poss(p) + " mouth is dry and " + Phrasing.subj(p) + " needs water.",
                        p.firstName + " has gone too long without a drink, and it is starting to show.",
                        p.firstName + " is dry-mouthed and thirsty — the water can't wait much longer.")
                        : Maturity.var(sim,
                        p.firstName + " is badly dehydrated.",
                        p.firstName + " is badly dehydrated — " + Phrasing.poss(p) + " lips are cracked and " + Phrasing.poss(p) + " head is pounding.",
                        p.firstName + " can barely swallow any more. " + Phrasing.subjCap(p) + " is badly dehydrated."));
            } else {
                c.severity = Math.min(100, c.severity + 0.03);
            }
        } else if (b.thirst > 30) {
            BodyCondition c = b.getCondition(Types.ConditionType.DEHYDRATION);
            if (c != null) {
                c.severity -= 0.06;
                if (c.severity <= 0) b.removeCondition(Types.ConditionType.DEHYDRATION);
            }
        }
        // Starvation: hunger at zero for days.
        if (b.hunger <= 0.5) {
            BodyCondition c = b.getCondition(Types.ConditionType.STARVATION);
            if (c == null) {
                b.addCondition(new BodyCondition(Types.ConditionType.STARVATION, null, 5, now,
                        "gone too long without food"));
                sim.log(now, EventLog.HEALTH, p.id, Maturity.var(sim,
                        p.firstName + " is starving.",
                        p.firstName + " is starving — " + Phrasing.poss(p) + " ribs are showing and " + Phrasing.poss(p) + " hands shake.",
                        p.firstName + " hasn't eaten properly in days. " + Phrasing.subjCap(p) + " is starving."));
            } else {
                c.severity = Math.min(100, c.severity + 0.02);
            }
        } else if (b.hunger > 25) {
            BodyCondition c = b.getCondition(Types.ConditionType.STARVATION);
            if (c != null) {
                c.severity -= 0.04;
                if (c.severity <= 0) b.removeCondition(Types.ConditionType.STARVATION);
            }
        }
        // Hypothermia / heatstroke from core temperature.
        if (b.coreTempC < 35.0) {
            BodyCondition c = b.getCondition(Types.ConditionType.HYPOTHERMIA);
            if (c == null) {
                b.addCondition(new BodyCondition(Types.ConditionType.HYPOTHERMIA, null, 10, now,
                        "body temperature falling"));
                sim.log(now, EventLog.HEALTH, p.id, p.firstName + " is shivering uncontrollably and cannot get warm.");
            } else {
                c.severity = Math.min(100, c.severity + 0.03);
            }
        } else if (b.coreTempC > 36.0) {
            BodyCondition c = b.getCondition(Types.ConditionType.HYPOTHERMIA);
            if (c != null) {
                c.severity -= 0.05;
                if (c.severity <= 0) b.removeCondition(Types.ConditionType.HYPOTHERMIA);
            }
        }
        if (b.coreTempC > 40.0) {
            BodyCondition c = b.getCondition(Types.ConditionType.HEATSTROKE);
            if (c == null) {
                b.addCondition(new BodyCondition(Types.ConditionType.HEATSTROKE, null, 15, now, "overheating"));
                sim.log(now, EventLog.HEALTH, p.id, p.firstName + " has collapsed in the heat.");
            } else {
                c.severity = Math.min(100, c.severity + 0.05);
            }
        }
        // v1.5 H14: running on empty for too long becomes exhaustion, not
        // just tiredness — a condition that has to be slept off.
        if (b.sleep <= 5 && !b.hasCondition(Types.ConditionType.EXHAUSTION)) {
            b.addCondition(new BodyCondition(Types.ConditionType.EXHAUSTION, null, 15, now,
                    "running on empty for too long"));
            sim.log(now, EventLog.HEALTH, p.id, p.firstName + " is exhausted — " + Phrasing.subj(p) + " has been running on empty for too long.");
        }
        // Infection: untreated cuts and bites get worse; herbs and care help.
        for (BodyCondition c : new ArrayList<>(b.conditions)) {
            // v1.5 H13: remember the severity before this tick so the part
            // can heal alongside the condition (see the hook at the end
            // of this loop).
            double sevBefore = c.severity;
            // v1.8.12 W3 (research R6): an open wound has a cleanliness
            // and a local infection load that tick every minute (see
            // tickWoundInfection) — dirt, heat and humidity feed it;
            // only clean-water irrigation + rest brings it down.
            if (WoundCare.isOpenWound(c) || c.type == Types.ConditionType.BURN) {
                tickWoundInfection(sim, p, c);
            }
            if (c.type == Types.ConditionType.INFECTION) {
                // v1.8.12 W3 (research R6): slow infection, staged, in
                // ranges — never a single death timer. Untreated it
                // NEVER falls on its own (the old healthy-body -0.002
                // recovery is gone: a body does not beat a tropical
                // wound infection by itself). It grows slowly while
                // local (sev < 50), faster once feverish, faster still
                // once the mind goes, fastest at sepsis risk — fever
                // -> delirium -> sepsis over roughly 2-3 days a stage,
                // not instant HP loss. Treated (herb poultice / wound
                // care) it falls — fast at rest, slow while working:
                // clean-water irrigation + rest is what beats it. The
                // wound it came from feeds it: a dirty, loaded wound
                // drives the systemic infection harder.
                double growthFactor = ImmuneSystem.growthFactor(sim, p, "infected wound");
                double woundFeed = 1.0;
                for (BodyCondition w : b.conditions) {
                    if (w.part != null && w.part == c.part
                            && (w.type == Types.ConditionType.CUT || w.type == Types.ConditionType.BITE
                            || w.type == Types.ConditionType.BURN || w.type == Types.ConditionType.BLISTER)) {
                        woundFeed = Math.max(woundFeed, 0.7 + 0.8 * w.infection);
                    }
                }
                boolean resting = p.activity == Types.Activity.SLEEP || p.activity == Types.Activity.REST;
                if (c.treated) {
                    c.severity -= resting ? 0.02 : 0.008;
                } else if (c.severity > 85) {
                    c.severity = Math.min(100, c.severity + 0.008 * growthFactor * woundFeed);
                } else if (c.severity > 70) {
                    c.severity = Math.min(100, c.severity + 0.006 * growthFactor * woundFeed);
                } else if (c.severity > 50) {
                    c.severity = Math.min(100, c.severity + 0.004 * growthFactor * woundFeed
                            * (0.8 + 0.2 * WoundCare.heatHumidityFactor(sim)));
                } else {
                    c.severity = Math.min(100, c.severity + 0.0015 * growthFactor * woundFeed);
                }
                if (c.severity <= 0) {
                    b.removeCondition(Types.ConditionType.INFECTION);
                    ImmuneSystem.noteRecovery(sim, p, "infected wound");
                }
                if (c.severity > 50 && !b.hasCondition(Types.ConditionType.FEVER)) {
                    b.addCondition(new BodyCondition(Types.ConditionType.FEVER, null, 30, now,
                            "fever from an infected wound"));
                    sim.log(now, EventLog.HEALTH, p.id, Maturity.var(sim,
                            p.firstName + " is burning with fever.",
                            p.firstName + " is burning with fever and shaking under the blanket.",
                            p.firstName + " has a fever that won't break. " + Phrasing.subjCap(p) + " is hot to the touch."));
                }
                // Delirium once the infection reaches the mind (sev > 70):
                // confusion, talking to people who are not there. It
                // lifts when the infection falls back below 60.
                if (c.severity > 70 && !b.hasCondition(Types.ConditionType.DELIRIUM)) {
                    b.addCondition(new BodyCondition(Types.ConditionType.DELIRIUM, null, c.severity, now,
                            "delirium from infection"));
                    p.mind.fear = Mind.clamp(p.mind.fear + 5);
                    sim.log(now, EventLog.HEALTH, p.id, Maturity.var(sim,
                            p.firstName + " is talking to people who are not there.",
                            p.firstName + " does not know where " + Phrasing.subj(p) + " is, or what day it is. The fever has reached " + Phrasing.poss(p) + " mind.",
                            p.firstName + " is delirious — mumbling, staring past everyone, asking for home."));
                } else if (c.severity <= 60 && b.hasCondition(Types.ConditionType.DELIRIUM)) {
                    b.removeCondition(Types.ConditionType.DELIRIUM);
                    sim.log(now, EventLog.HEALTH, p.id, p.firstName + " is thinking clearly again. The fever is loosening its grip.");
                }
                if (b.hasCondition(Types.ConditionType.DELIRIUM)) {
                    BodyCondition d = b.getCondition(Types.ConditionType.DELIRIUM);
                    d.severity = c.severity;
                    // Delirium wears on the will to live, slowly.
                    p.mind.willToLive = Mind.clamp(p.mind.willToLive - 0.002);
                }
                // Sepsis: the infection has reached the blood. Logged
                // once, at the crossing — the death itself is a chance
                // in checkDeath, not a timer.
                if (sevBefore <= 85 && c.severity > 85) {
                    sim.log(now, EventLog.HEALTH, p.id, Maturity.var(sim,
                            p.firstName + "'s infection has gone into the blood. " + Phrasing.subjCap(p) + " is cold and shaking, and the wound smells wrong.",
                            "The infection has spread through " + p.firstName + "'s blood — " + Phrasing.subj(p) + " is grey-faced and barely there.",
                            p.firstName + " has gone septic. The fever is everywhere now, and nobody here knows what to do about it."));
                }
            } else if (c.type == Types.ConditionType.DELIRIUM) {
                // Delirium tracks its infection; without one, it clears.
                BodyCondition inf = b.getCondition(Types.ConditionType.INFECTION);
                if (inf == null || inf.severity <= 60) {
                    b.removeCondition(Types.ConditionType.DELIRIUM);
                } else {
                    c.severity = inf.severity;
                }
            } else if (c.type == Types.ConditionType.FEVER) {
                BodyCondition inf = b.getCondition(Types.ConditionType.INFECTION);
                if (inf == null || inf.severity <= 0) {
                    c.severity -= 0.01;
                    if (c.severity <= 0) b.removeCondition(Types.ConditionType.FEVER);
                }
            } else if (c.type == Types.ConditionType.FOOD_POISONING) {
                c.severity -= 0.004; // runs its course over about a day
                b.thirst = Body.clamp(b.thirst - 0.02, 0, 100); // vomiting / diarrhoea dehydrates
                if (c.severity <= 0) b.removeCondition(Types.ConditionType.FOOD_POISONING);
            } else if (c.type == Types.ConditionType.ILLNESS) {
                // v1.5 H9: a body that has beaten a cold before shakes the
                // next one off faster.
                // v1.6 integration: do NOT decay an infection-backed
                // ILLNESS here — Disease owns it (hourly sync) and this
                // per-minute shave ran before checkDeath in the same tick,
                // so the ILLNESS death branch could never fire: the
                // severely ill lingered for months at severity ~100.
                // The decay below is only for a free-standing ILLNESS
                // with no live infection behind it.
                if (sim.disease.hasIllnessInfection(p)) continue;
                double recovery = p.body.immunities.contains("a cold") ? 1.5 : 1.0;
                c.severity -= 0.003 * recovery;
                if (c.severity <= 0) {
                    b.removeCondition(Types.ConditionType.ILLNESS);
                    ImmuneSystem.noteRecovery(sim, p, "a cold");
                }
            } else if (c.type == Types.ConditionType.TOOTHACHE) {
                // v1.5 H11: a toothache follows the tooth. A lost tooth
                // takes its ache with it; a mild ache in a fairly sound
                // tooth can pass; a rotting tooth keeps hurting.
                if (c.part != null && c.part.isTooth() && Dental.isToothLost(b, c.part)) {
                    b.removeCondition(Types.ConditionType.TOOTHACHE);
                } else if (c.part != null && b.partCondition(c.part) > 60) {
                    c.severity -= 0.002;
                    if (c.severity <= 0) b.removeCondition(Types.ConditionType.TOOTHACHE);
                } else {
                    c.severity = Math.min(100, c.severity + 0.001);
                }
            } else if (c.type == Types.ConditionType.CUT || c.type == Types.ConditionType.BRUISE
                    || c.type == Types.ConditionType.BLISTER || c.type == Types.ConditionType.SUNBURN) {
                // An untreated cut can turn: dirt gets in, and it festers.
                // v1.5 H7/H9: a cleaned and bandaged wound rarely infects,
                // and a strong immune system fights off what gets in.
                // (No !treated gate: even a dressed wound can turn, just
                // rarely — the care factor above is what protects it.)
                // v1.8.12 W3 (research R6): the turn chance scales with
                // the wound's local infection load as well as its
                // cleanliness — a festering wound turns far sooner.
                if (c.type == Types.ConditionType.CUT && c.severity > 15
                        && sim.rng.chance(0.00008 * WoundCare.infectionChanceFactor(c)
                                * ImmuneSystem.infectionChanceFactor(sim, p, "infected wound")
                                * (1 + 2 * c.infection))) {
                    b.addCondition(new BodyCondition(Types.ConditionType.INFECTION, c.part, 20, now,
                            "infected cut"));
                    sim.log(now, EventLog.HEALTH, p.id, p.firstName + "'s cut is hot and swollen. It looks infected.");
                }
                // Minor injuries heal on their own over days — faster when
                // they have been cleaned and bound (v1.5 H7), slower with
                // scurvy or uncontrolled diabetes (v1.6 slowsick).
                c.severity -= 0.004 * WoundCare.healRateFactor(c) * sim.slowSickness.healRateFactor(p);
                if (c.severity <= 0) b.removeCondition(c.type);
            } else if (c.type == Types.ConditionType.BITE) {
                c.severity -= 0.002;
                if (c.severity <= 0) b.removeCondition(Types.ConditionType.BITE);
                else if (c.severity > 20 && sim.rng.chance(0.00008 * WoundCare.infectionChanceFactor(c)
                        * ImmuneSystem.infectionChanceFactor(sim, p, "infected wound")
                        * (1 + 2 * c.infection))) {
                    b.addCondition(new BodyCondition(Types.ConditionType.INFECTION, c.part, 20, now,
                            "infected bite"));
                    sim.log(now, EventLog.HEALTH, p.id, p.firstName + "'s bite is hot and swollen. It looks infected.");
                }
            } else if (c.type == Types.ConditionType.SPRAIN) {
                c.severity -= 0.001;
                if (c.severity <= 0) {
                    InjuryEvents.logHealed(sim, p, c);
                    b.removeCondition(Types.ConditionType.SPRAIN);
                }
            } else if (c.type == Types.ConditionType.FRACTURE) {
                // v1.5 H14: a splinted break knits, slowly; an unsplinted
                // one does not heal — it gets worse and keeps hurting.
                // v1.8.12 W3 (deep gap 11): a real shin takes 6-8 weeks,
                // not 2. Splinted severity -0.00066/min ~= 0.95/day, so
                // severity 40 knits in ~42 days.
                if (c.splinted) {
                    c.severity -= 0.00066;
                    if (c.severity <= 0) {
                        InjuryEvents.logHealed(sim, p, c);
                        b.removeCondition(Types.ConditionType.FRACTURE);
                    }
                } else {
                    c.severity = Math.min(100, c.severity + 0.001);
                }
            } else if (c.type == Types.ConditionType.BURN) {
                // v1.5 H14: a burn heals over days; a bad one can infect
                // like any open wound.
                if (c.severity > 50 && !c.treated
                        && sim.rng.chance(0.00008 * WoundCare.infectionChanceFactor(c)
                                * ImmuneSystem.infectionChanceFactor(sim, p, "infected wound")
                                * (1 + 2 * c.infection))) {
                    b.addCondition(new BodyCondition(Types.ConditionType.INFECTION, c.part, 20, now,
                            "infected burn"));
                    sim.log(now, EventLog.HEALTH, p.id, p.firstName + "'s burn is hot and swollen. It looks infected.");
                }
                // v1.8.12 W3 (deep gap 11): burns heal proportionally
                // slower too — severity 50 at -0.0012/min ~= 29 days,
                // not 12.
                c.severity -= 0.0012;
                if (c.severity <= 0) {
                    InjuryEvents.logHealed(sim, p, c);
                    b.removeCondition(Types.ConditionType.BURN);
                }
            } else if (c.type == Types.ConditionType.ALLERGIC_REACTION) {
                // v1.5 H14: the EpiPen saves Sophie — once. With it, the
                // reaction is capped and fades; without it, it worsens
                // fast toward a fatal reaction.
                if (p.hasEpiPen && !c.treated) {
                    p.hasEpiPen = false;
                    c.treated = true;
                    c.severity = Math.min(c.severity, 35);
                    sim.log(now, EventLog.HEALTH, p.id, Maturity.var(sim,
                            p.firstName + " used the EpiPen. " + Phrasing.poss(p) + " breathing eases — slowly.",
                            p.firstName + " got the EpiPen into " + Phrasing.poss(p) + " leg just in time. " + Phrasing.poss(p) + " breathing eases.",
                            p.firstName + " used the EpiPen — the only one " + Phrasing.subj(p) + " had. The reaction is easing."));
                } else if (c.treated) {
                    c.severity -= 0.05;
                    if (c.severity <= 0) {
                        InjuryEvents.logHealed(sim, p, c);
                        b.removeCondition(Types.ConditionType.ALLERGIC_REACTION);
                    }
                } else if (IllnessToll.severeEpisode(sim, p, c, 0.15)) {
                    c.severity = Math.min(100, c.severity + 0.03);
                } else {
                    c.severity -= 0.03; // v2.0 realism pass (Pedro 2026-12-09): without the pen most reactions still pass
                    if (c.severity <= 0) {
                        InjuryEvents.logHealed(sim, p, c);
                        b.removeCondition(Types.ConditionType.ALLERGIC_REACTION);
                    }
                }
            } else if (c.type == Types.ConditionType.GRIEF) {
                // v1.5 H14: grief fades over weeks, not days.
                c.severity -= 0.0015;
                if (c.severity <= 0) b.removeCondition(Types.ConditionType.GRIEF);
            } else if (c.type == Types.ConditionType.EXHAUSTION) {
                // v1.5 H14: rest and food clear exhaustion; pushing on
                // while empty deepens it.
                if ((p.activity == Types.Activity.SLEEP || p.activity == Types.Activity.REST)
                        && b.energy > 50) {
                    c.severity -= 0.01;
                } else if (b.energy < 20) {
                    c.severity = Math.min(100, c.severity + 0.004);
                }
                if (c.severity <= 0) b.removeCondition(Types.ConditionType.EXHAUSTION);
            }
            // v1.8.10: an injury lingers in the log — pain, care and
            // recovery milestones on later days while it is still
            // active (at most one aftermath line per person per day).
            if (c.type == Types.ConditionType.FRACTURE || c.type == Types.ConditionType.SPRAIN
                    || c.type == Types.ConditionType.BURN
                    || c.type == Types.ConditionType.ALLERGIC_REACTION) {
                InjuryEvents.maybeAftermath(sim, p, c);
            }
            // v1.5 H13: the part heals alongside the condition — a cut
            // hand recovers as the cut closes. (Teeth and unsplinted
            // fractures are excluded inside healAlongside.)
            if (c.severity < sevBefore) PartHealing.healAlongside(sim, p, c, sevBefore - c.severity);
        }
        // Asthma: exertion + damp/cold air can trigger an attack.
        if (p.asthmatic) {
            boolean trigger = p.activity != Types.Activity.SLEEP && p.activity != Types.Activity.REST
                    && (sim.island.rainMmPerHour > 1 || sim.island.tempC < 22)
                    && sim.rng.chance(0.0004);
            if (trigger && !b.hasCondition(Types.ConditionType.ASTHMA_ATTACK)) {
                b.addCondition(new BodyCondition(Types.ConditionType.ASTHMA_ATTACK, BodyPart.LUNG_LEFT, 30, now,
                        "asthma attack"));
                // v1.4 integration: an asthma scare is the event Kevin's
                // "pushing through vs. his lungs" conflict tracks.
                sim.relationships.noteConflictEvent(sim, p, "asthma-scare");
                sim.log(now, EventLog.HEALTH, p.id, Maturity.var(sim,
                        p.firstName + " is wheezing and struggling to breathe.",
                        p.firstName + " is wheezing hard, bent double, struggling to breathe.",
                        p.firstName + " can't get air in. " + Phrasing.subjCap(p) + " is wheezing and panicking."));
            }
            BodyCondition a = b.getCondition(Types.ConditionType.ASTHMA_ATTACK);
            if (a != null) {
                if (p.inhalerPuffs > 0) {
                    p.inhalerPuffs--;
                    a.severity = Math.max(0, a.severity - 25);
                    if (a.severity <= 0) {
                        b.removeCondition(Types.ConditionType.ASTHMA_ATTACK);
                        sim.log(now, EventLog.HEALTH, p.id, p.firstName + " uses the inhaler and the wheezing eases.");
                    }
                } else if (IllnessToll.severeEpisode(sim, p, a, 0.015)) {
                    a.severity = Math.min(100, a.severity + 0.05);
                } else {
                    // v2.0 realism pass (Pedro 2026-12-09): most attacks pass on their own within hours.
                    a.severity -= 0.08;
                    if (a.severity <= 0) {
                        b.removeCondition(Types.ConditionType.ASTHMA_ATTACK);
                        sim.log(now, EventLog.HEALTH, p.id, p.firstName + " sat very still until the wheezing eased, and it did, slowly.");
                    }
                }
            }
        }
        // Diabetes: without metformin and regular food, blood sugar swings
        // toward a crisis. One pill a day keeps it manageable.
        if (p.diabetic) {
            if (p.metforminPills > 0 && (b.bloodSugar > 180 || b.bloodSugar < 70)) {
                p.metforminPills--;
                b.bloodSugar = 110;
            }
            if ((b.bloodSugar > 260 || b.bloodSugar < 55)) {
                BodyCondition c = b.getCondition(Types.ConditionType.DIABETIC_CRISIS);
                if (c == null) {
                    b.addCondition(new BodyCondition(Types.ConditionType.DIABETIC_CRISIS, null, 20, now,
                            "blood sugar out of control"));
                    sim.log(now, EventLog.HEALTH, p.id, p.firstName + " is confused and sweating — his blood sugar is crashing.");
                } else {
                    c.severity = Math.min(100, c.severity + 0.02);
                }
            }
        }
        // Nicotine withdrawal: Rosa's last cigarettes run out, then two rough weeks.
        if (p.smoker && p.cigarettes <= 0) {
            BodyCondition c = b.getCondition(Types.ConditionType.NICOTINE_WITHDRAWAL);
            if (c == null) {
                b.addCondition(new BodyCondition(Types.ConditionType.NICOTINE_WITHDRAWAL, null, 40, now,
                        "no cigarettes left"));
                // (v2.0: the moment itself is logged once, where the last one is smoked.)
            } else if (now - c.onsetMinute > 14 * 1440) {
                b.removeCondition(Types.ConditionType.NICOTINE_WITHDRAWAL);
                sim.log(now, EventLog.HEALTH, p.id, p.firstName + " seems to have come through the worst of the cravings.");
            }
        }
        // Withdrawal condition mirrors a collapsed will to live.
        if (p.mind.willToLive < 30 && !b.hasCondition(Types.ConditionType.WITHDRAWAL)) {
            b.addCondition(new BodyCondition(Types.ConditionType.WITHDRAWAL, null, 30, now, "withdrawing from the group"));
        } else if (p.mind.willToLive >= 40) {
            b.removeCondition(Types.ConditionType.WITHDRAWAL);
        }
    }

    private static void checkDeath(Sim sim, Person p) {
        Body b = p.body;
        BodyCondition c;
        if ((c = b.getCondition(Types.ConditionType.DEHYDRATION)) != null && c.severity >= 100) {
            sim.die(p, Types.DeathCause.DEHYDRATION,
                    "died of thirst after days without enough water");
            return;
        }
        if ((c = b.getCondition(Types.ConditionType.STARVATION)) != null && c.severity >= 100) {
            sim.die(p, Types.DeathCause.STARVATION, "died of hunger after weeks without enough food");
            return;
        }
        // v1.8.12 W3 (research R6): sepsis is a risk, not a timer. Once
        // a systemic infection passes severity 85, each minute carries
        // a small chance of dying as it spreads through the blood —
        // roughly 5-16% a day across the 85-100 range, doubled when
        // the body is already failing. The sev >= 100 backstop below
        // still ends it; the chance is what usually decides it first.
        if ((c = b.getCondition(Types.ConditionType.INFECTION)) != null && c.severity >= 85) {
            double sepsisChance = 0.00012 * (c.severity - 85) / 15.0
                    * (b.overallHealth() < 50 ? 2.0 : 1.0);
            if (sim.rng.chance(sepsisChance)) {
                sim.die(p, Types.DeathCause.INFECTION,
                        "died as the infection spread through the blood");
                return;
            }
        }
        if ((c = b.getCondition(Types.ConditionType.INFECTION)) != null && c.severity >= 100) {
            sim.die(p, Types.DeathCause.INFECTION, "died of an infection that no one could treat");
            return;
        }
        // v1.5 M2: a severe illness (bad water, contagion) can kill.
        if ((c = b.getCondition(Types.ConditionType.ILLNESS)) != null && c.severity >= 100) {
            sim.die(p, Types.DeathCause.ILLNESS, "died of a sickness that swept through the camp");
            return;
        }
        if ((c = b.getCondition(Types.ConditionType.HYPOTHERMIA)) != null && c.severity >= 100) {
            sim.die(p, Types.DeathCause.EXPOSURE, "died of exposure in the cold and wet");
            return;
        }
        if ((c = b.getCondition(Types.ConditionType.HEATSTROKE)) != null && c.severity >= 100) {
            sim.die(p, Types.DeathCause.EXPOSURE, "died of heatstroke");
            return;
        }
        if ((c = b.getCondition(Types.ConditionType.ASTHMA_ATTACK)) != null && c.severity >= 100) {
            sim.die(p, Types.DeathCause.ASTHMA, "died in an asthma attack with no inhaler left");
            return;
        }
        if ((c = b.getCondition(Types.ConditionType.DIABETIC_CRISIS)) != null && c.severity >= 100) {
            sim.die(p, Types.DeathCause.DIABETIC_CRISIS, "died when his blood sugar could no longer be controlled");
            return;
        }
        // v1.5 H14: an allergic reaction with no EpiPen left can kill.
        if ((c = b.getCondition(Types.ConditionType.ALLERGIC_REACTION)) != null && c.severity >= 100) {
            sim.die(p, Types.DeathCause.ALLERGIC_REACTION, "died of an allergic reaction to shellfish");
            return;
        }
        // v1.6 slowsick: scurvy, parasites and red-tide poisoning can kill.
        if ((c = b.getCondition(Types.ConditionType.SCURVY)) != null && c.severity >= 100) {
            sim.die(p, Types.DeathCause.ILLNESS,
                    "died of scurvy — bleeding gums, loose teeth, and wounds that would not close");
            return;
        }
        if ((c = b.getCondition(Types.ConditionType.PARASITES)) != null && c.severity >= 100) {
            sim.die(p, Types.DeathCause.ILLNESS, "died wasted away by the parasites in " + Phrasing.poss(p) + " gut");
            return;
        }
        // v1.6 slowsick: a healthy body rides out even the worst
        // shellfish poisoning — it kills only when the body is already
        // failing. The severity jumps +30 a meal, so a bare >= 100
        // check would execute a healthy person within hours of three
        // bad meals; the drains do the weakening, and this finishes it.
        if ((c = b.getCondition(Types.ConditionType.RED_TIDE_POISONING)) != null && c.severity >= 100
                && b.overallHealth() < 50) {
            sim.die(p, Types.DeathCause.ILLNESS, "died of shellfish poisoning in the red tide");
            return;
        }
        // Giving up: will to live collapsed days ago and the body is failing.
        if (p.mind.hasGivenUp()) {
            if (p.givenUpSinceMinute < 0) p.givenUpSinceMinute = sim.elapsedMinutes;
            long days = (sim.elapsedMinutes - p.givenUpSinceMinute) / 1440;
            if (days >= 3 && b.overallHealth() < 55) {
                sim.die(p, Types.DeathCause.GIVING_UP,
                        "stopped eating, stopped trying, and quietly slipped away");
            }
        } else {
            p.givenUpSinceMinute = -1;
        }
    }

    // ---------------------------------------------------------------- decision

    private static void decide(Sim sim, Person p) {
        Body b = p.body;
        Mind m = p.mind;
        long now = sim.elapsedMinutes;

        // Someone who has given up does not decide: they sit, and wait.
        // v1.5 integration (seed-4 fix): desperate hunger or thirst
        // overrides withdrawal — a starving or parched person still eats
        // or drinks when food or water is at hand. Withdrawal keeps them
        // from work and company, not from the meal in front of them;
        // without this, a withdrawing camp died of thirst with 31 litres
        // stored and of hunger with meals in the store.
        // v1.8.2 survival instincts (Pedro): the old gate required
        // STORES, so a withdrawing camp still died of thirst with a
        // stream nearby and empty stores. Food and water are always at
        // hand on this island — fruit and fish to forage, the stream
        // and the spring to drink from (resolveDrink always finds
        // water) — so hunger or thirst under 25 is desperate, full
        // stop. Survival overrides withdrawal and giving up.
        boolean desperate = b.hunger < 25 || b.thirst < 25;
        if (m.hasGivenUp() && !desperate) {
            startActivity(sim, p, Types.Activity.WITHDRAWN, 180, "sits alone, staring at nothing.");
            return;
        }
        if (m.isWithdrawing() && !desperate && sim.rng.chance(0.5)) {
            startActivity(sim, p, Types.Activity.WITHDRAWN, 120, "keeps to themself today.");
            return;
        }
        // v1.6 customs: an exiled person lives apart — no camp stores,
        // no company, no work for the camp. Their solo survival is
        // counted in Customs.daily; here they just sit alone at the
        // cliffs until they return or die.
        if (p.exiled) {
            startActivity(sim, p, Types.Activity.WITHDRAWN, 240, "sits alone at the cliffs, away from the camp.");
            return;
        }
        // Pregnancy: late pregnancy means rest near camp, no heavy work.
        boolean latePregnancy = p.pregnant && (p.dueMinute - now) < 5 * 1440;
        // v1.8.12 W3 (deep gap 13): graded third-trimester limits start
        // at stage 2, not in the last 5 days — see the gate before the
        // productive pick and the bar in startActivity.
        boolean thirdTrimester = isThirdTrimester(p);
        // Childbirth is due.
        if (p.pregnant && now >= p.dueMinute) {
            sim.beginBirth(p);
            return;
        }
        // v1.8.12 (W1, deep gap 4): thirst under 25 outranks exhaustion.
        // The old order sent an exhausted, dying person to SLEEP for 420
        // minutes while their thirst sat at 0 — Frank came ashore and
        // died of thirst 49 minutes later, in his sleep. Drink first,
        // then sleep: the sleep cut in tickPerson wakes a sleeper whose
        // thirst goes critical, and this gate keeps a waking person from
        // lying back down while still parched.
        if (b.thirst < 25) {
            startActivity(sim, p, Types.Activity.DRINK, 15, "drinks.");
            return;
        }
        // Exhaustion overrides everything except critical thirst.
        if (b.energy <= 5) {
            startActivity(sim, p, Types.Activity.SLEEP, 420, "sleeps.");
            return;
        }
        // v1.5 H2: young children (1–12) do not work, argue, hunt or keep
        // the camp — they stay near camp, play, follow an adult and learn
        // by watching. Teenagers 13+ use the adult path below.
        if (Development.isYoungChild(p)) {
            decideChild(sim, p);
            return;
        }
        // v1.4 surprise hook — a rare out-of-character act, reasoned and
        // logged. Surprise.maybeAct returns true when it acted, overriding
        // the normal decision below. (The only v1.4 touch point in Agent.)
        if (Surprise.maybeAct(sim, p)) return;
        // Thirst first — nothing else matters without water. (Critical
        // thirst under 25 is already handled above, ahead of exhaustion,
        // so this is the moderate-thirst band only.)
        if (b.thirst < 50) {
            startActivity(sim, p, Types.Activity.DRINK, 15, "drinks.");
            return;
        }
        // Hunger next: eat while food is available, before it gets desperate.
        if (b.hunger < 55) {
            // v1.5 integration (seed-4 fire trap): the needs-first chain
            // used to route every hungry person to FORAGE/FISH, so
            // MAKE_FIRE — which only lives in the weighted options below —
            // was never reached while anyone was hungry, and a camp could
            // starve for 12 days without ever lighting a fire. A hungry
            // person with firewood to hand now sometimes tries the fire
            // first: it costs 45 minutes, and a lit fire cooks, boils
            // water, warms the night and steadies the will.
            if (!sim.island.fireLit && sim.island.resource(Types.Resource.FIREWOOD) >= 20
                    && sim.rng.chance(0.30)
                    // v1.6.2 variety (worker F): two people already trying the
                    // fire is enough — a third attempt adds smoke, not heat.
                    // The coin is still drawn first (RNG stream unchanged);
                    // the gate only stops a 3rd+ simultaneous attempt, and
                    // the next decider can try once a slot frees up.
                    && concurrentCount(sim, p, Types.Activity.MAKE_FIRE, -1) < 2) {
                startActivity(sim, p, Types.Activity.MAKE_FIRE, 45, "tries to make a fire.");
                return;
            }
            if (sim.island.totalMeals(now) > 0 || sim.island.salvageMealsLeft > 0) {
                startActivity(sim, p, Types.Activity.EAT, 20, "eats.");
            } else if (latePregnancy) {
                startActivity(sim, p, Types.Activity.FORAGE, 90, "looks for fruit nearby.");
            } else {
                // v1.6.2 variety (worker F): when food is the only job,
                // split the hungry across the two food sources instead of
                // piling everyone onto one — same total food effort, half
                // the crowd on each. The coin is still drawn first (RNG
                // stream unchanged); a lopsided count (>= 2 more on one
                // side) overrides it. Nobody is ever kept from food work.
                boolean coin = sim.rng.chance(0.5);
                Types.Activity food = coin ? Types.Activity.FORAGE : Types.Activity.FISH;
                int foraging = concurrentCount(sim, p, Types.Activity.FORAGE, -1);
                int fishing = concurrentCount(sim, p, Types.Activity.FISH, -1);
                if (foraging - fishing >= 2) food = Types.Activity.FISH;
                else if (fishing - foraging >= 2) food = Types.Activity.FORAGE;
                startActivity(sim, p, food, 120, "looks for food.");
            }
            return;
        }
        // Night: sleep, unless the fire needs tending or someone needs help.
        // v2.0 behaviour pass: the fire is the camp's life. Someone feeds it
        // before it gets low, and it is banked up at dusk.
        if (Realism.fireNeedsHand(sim, p) && concurrentCount(sim, p, Types.Activity.TEND_FIRE, -1) < 1) {
            startActivity(sim, p, Types.Activity.TEND_FIRE, 30,
                    sim.hourOfDay() >= 19 ? "banks the fire up for the night." : "feeds the fire before it gets low.");
            return;
        }
        // v2.0 behaviour pass: people sleep at night. From nine until first
        // light nobody starts a job; they lie down until dawn.
        if (Realism.isDeepNight(sim) && !latePregnancy) {
            startActivity(sim, p, Types.Activity.SLEEP, Realism.minutesToDawn(sim), "sleeps.");
            return;
        }
        if (sim.isNight()) {
            if (b.sleep < 45 && (sim.hourOfDay() >= 20 || sim.hourOfDay() < 6 || b.sleep < 20)) {
                startActivity(sim, p, Types.Activity.SLEEP, 420, "sleeps.");
                return;
            }
            if (sim.island.fireLit && sim.island.fireFuel < 40 && sim.rng.chance(0.6)
                    && concurrentCount(sim, p, Types.Activity.TEND_FIRE, -1) < 1) { // v2.0: one person tends it, not six
                startActivity(sim, p, Types.Activity.TEND_FIRE, 30, "tends the fire.");
                return;
            }
            if (b.sleep < 70 && (sim.hourOfDay() >= 20 || sim.hourOfDay() < 6)) {
                startActivity(sim, p, Types.Activity.SLEEP, 300, "sleeps.");
                return;
            }
        } else if (b.sleep < 20) {
            startActivity(sim, p, Types.Activity.SLEEP, 240, "naps.");
            return;
        }
        // Cold and wet: get warm.
        if (b.warmth < 30) {
            if (sim.island.fireLit) {
                startActivity(sim, p, Types.Activity.TEND_FIRE, 45, "warms up by the fire.");
                return;
            }
            // v1.6.2 variety (worker F): two people already trying the fire
            // is enough. A third cold person falls through to the rest of
            // decide() instead of queuing a third attempt — they can try
            // once a slot frees up, and meanwhile they do useful work.
            if (concurrentCount(sim, p, Types.Activity.MAKE_FIRE, -1) < 2) {
                startActivity(sim, p, Types.Activity.MAKE_FIRE, 45, "tries to make a fire.");
                return;
            }
        }
        // v1.8.12 W5 (deep gap 18): weather changes what people do. In
        // a storm or heavy rain nobody fishes, forages or builds the
        // raft — they shelter, tend the fire, or wait it out, and the
        // log says so. This sits after the needs chain (thirst, hunger,
        // sleep and warmth all return earlier) and before the
        // productive pick: a storm does not stop a starving person
        // eating from the store, but it does stop the day's work.
        if (sim.island.storm || sim.island.rainMmPerHour > 2) {
            // At most two tend the fire — the rest shelter out of it.
            if (sim.island.fireLit && concurrentCount(sim, p, Types.Activity.TEND_FIRE, -1) < 2) {
                if (sim.rng.chance(0.25)) {
                    sim.log(now, EventLog.WEATHER, p.id, Phrasing.pick(sim,
                            p.firstName + " waits out the storm by the fire, feeding it against the rain.",
                            p.firstName + " stays by the fire while the storm goes over, keeping the flames alive.",
                            "The storm is overhead, and " + p.firstName + " tends the fire through it."));
                }
                startActivity(sim, p, Types.Activity.TEND_FIRE, 45, "waits out the storm by the fire.");
                return;
            }
            if (sim.rng.chance(0.25)) {
                sim.log(now, EventLog.WEATHER, p.id, Phrasing.pickLog(sim,
                        p.firstName + " shelters from the storm, waiting for it to pass.",
                        p.firstName + " gets under cover while the rain hammers down.",
                        "The storm is overhead, and " + p.firstName + " waits it out under shelter.",
                        p.firstName + " ducks under cover as the storm breaks overhead.",
                        p.firstName + " waits out the storm under the shelter, listening to the rain.",
                        p.firstName + " huddles under cover while the storm passes over."));
            }
            startActivity(sim, p, Types.Activity.REST, 60,
                    sim.island.hasShelter() ? "shelters from the storm." : "huddles out of the rain, waiting for it to pass.");
            return;
        }
        // (v1.5 H6: washing lives below, in the stream — the H6 agent's
        // decide() hook starts SWIM when hygiene falls below 45, and its
        // resolveSwim practises SWIMMING. No second swim hook here.)
        // No shelter and exposed: build.
        if (b.shelter < 30 && !sim.island.hasShelter() && !latePregnancy) {
            startActivity(sim, p, Types.Activity.BUILD_SHELTER, 360, "builds a shelter.");
            return;
        }
        // v1.5 H7: wound care — a dirty or bleeding wound, or an unsplinted
        // break, gets tended before anything optional. Health first.
        Person woundPatient = WoundCare.findPatient(sim, p);
        // v1.8.12 (W1, deep gap 3): the patient must actually be here —
        // nobody at sea or missing gets their wound tended in camp.
        if (woundPatient != null && Escape.isAway(sim, woundPatient.id)) woundPatient = null;
        if (woundPatient != null) {
            startActivity(sim, p, Types.Activity.TEND_WOUND, 45,
                    woundPatient.id == p.id ? "tends to " + Phrasing.poss(p) + " wound."
                            : "tends to " + woundPatient.firstName + "'s wound.");
            p.activityTargetId = woundPatient.id;
            return;
        }
        // v1.5 H11: a bad toothache gets treated — chew a healing leaf,
        // or pull a dead tooth.
        BodyCondition ache = b.getCondition(Types.ConditionType.TOOTHACHE);
        if (ache != null && ache.severity > 40) {
            startActivity(sim, p, Types.Activity.TREAT_TOOTH, 30, "tends to " + Phrasing.poss(p) + " aching tooth.");
            p.activityTargetId = p.id;
            return;
        }
        // v1.5 H10/H14: pain or exhaustion too great to work through.
        if (Pain.needsRest(p) || InjuryEvents.isExhausted(p)) {
            startActivity(sim, p, Types.Activity.REST, 120, "lies down — " + Phrasing.subj(p) + " is in too much pain to work.");
            return;
        }
        // Someone nearby is withdrawing or grieving: a kind person notices.
        // v1.4 integration: who notices is a relationship decision, not a
        // flat agreeableness gate — the store's help bias (trust, gratitude,
        // resentment) plus the faction's care/loyalty beliefs set the odds,
        // so a hard person can still sit with someone they owe, and a kind
        // person can walk past someone who betrayed them.
        Person struggling = sim.findStrugglingPerson(p);
        // v1.8.12 (W1, deep gap 3): nobody at sea or missing can be sat
        // with in camp.
        if (struggling != null && Escape.isAway(sim, struggling.id)) struggling = null;
        if (struggling != null) {
            double helpP = Body.clamp(sim.relationships.helpBias(sim, p, struggling)
                    + Faction.careModifier(sim, p)
                    + Faction.loyaltyModifier(sim, p, struggling)
                    + ValuesWiring.loyaltyBonus(sim, p, struggling), 0, 1);
            // v1.7 night/senses: a person who can barely hear any more
            // may simply not notice that someone nearby is struggling —
            // the camp learns to touch a shoulder first. Draws only on
            // the night stream, never the world RNG.
            boolean missed = Sim.V17_G5_NIGHT_SENSES && sim.nightSenses.hearingLossOf(p) >= 50
                    && sim.nightRng.chance(0.5);
            if (missed) sim.nightSenses.missedNotices++;
            // v1.5 C: willRefuse actually gates refusals — a remembered
            // resentment below the floor means no comfort, however the
            // dice would have fallen.
            if (!missed && !p.mind.willRefuse(p, struggling, sim) && sim.rng.chance(helpP)) {
                startActivity(sim, p, Types.Activity.COMFORT, 60, "sits with " + struggling.firstName + ".");
                p.activityTargetId = struggling.id;
                return;
            }
        }
        // A baby needs care.
        // v1.5 A: family values count here, not just agreeableness — a
        // person who holds family above all looks after the baby too.
        // v1.5 integration: a motherless baby (mother dead) can be cared
        // for by any adult — before this, orphans starved in most seeds
        // because tickInfant feeds only through a living mother and the
        // agreeableness/family gate kept everyone else away.
        Person baby = sim.findUncaredBaby();
        Person babyMother = baby == null || baby.motherId < 0 ? null : sim.getPerson(baby.motherId);
        boolean babyOrphaned = baby != null && (babyMother == null || !babyMother.alive);
        if (baby != null && (babyOrphaned || baby.motherId == p.id || m.agreeableness > 70
                || p.mind.personality.family > 75)) {
            startActivity(sim, p, Types.Activity.CARE_FOR_BABY, 45, "looks after the baby.");
            p.activityTargetId = baby.id;
            return;
        }
        // A simmering conflict can boil over on its own, not just inside a
        // friendly chat — but only for a genuine grudge (mutual affinity
        // at or below −10), and rarely: the per-person cooldown alone is
        // no brake, since a person could otherwise argue with a different
        // partner every two days and the camp would bicker daily. Basic
        // needs still come first — hunger, thirst, sleep and warmth all
        // return earlier in decide().)
        Person tenseOther = Maturity.mostTenseOther(sim, p);
        // v1.8.12 (W1, deep gap 3): nobody at sea or missing can be
        // argued with in camp.
        if (tenseOther != null && Escape.isAway(sim, tenseOther.id)) tenseOther = null;
        // v1.4 integration: someone they would rather avoid does not get
        // argued with — the avoidance bias throttles the row.
        // v1.5 B: anger as a coping style makes a row more likely — a
        // person who meets stress with anger snaps sooner.
        if (tenseOther != null
                && sim.rng.chance(0.10 * (1.0 - sim.relationships.avoidBias(sim, p, tenseOther))
                        * (1.0 + p.mind.personality.anger / 200.0))) {
            startActivity(sim, p, Types.Activity.ARGUE, 30, "argues with " + tenseOther.firstName + ".");
            p.activityTargetId = tenseOther.id;
            return;
        }
        // v1.5 H6: washing is a choice now, not just rain. Someone
        // filthy who is not otherwise busy goes and washes in the stream.
        if (b.hygiene < 45 && sim.island.isDiscovered(Types.Place.STREAM)
                && !sim.isNight() && !latePregnancy) {
            startActivity(sim, p, Types.Activity.SWIM, 30, "washes in the stream.");
            return;
        }
        // v1.5 H19: before the day's work, someone below their reserve
        // who can spare a meal sets one aside for the lean days.
        if (Planning.shouldStash(sim, p)) Planning.stashMeal(sim, p);
        // v1.8.12 W3 (audit-1 gap 1, deep gaps 12/13) — MOBILITY GATE,
        // just above the productive pick. A leg fracture/sprain bars
        // HUNT/EXPLORE/CLIMB/COLLECT_WATER (enforced in startActivity,
        // so every path into those activities is covered, not just this
        // pick). Fracture pain pushes toward REST through the existing
        // Pain.needsRest gate above (REST_THRESHOLD 70), which the
        // raised fracture weight in Pain.level already pushes a fresh
        // break past — deliberately NOT a second rest block here: a
        // blanket rest at pain 50+ kept an injured person lying down
        // for ~2 weeks instead of tending the fire, building shelter
        // or gathering food, and killed her of exposure in seed
        // 20261127 while the uninjured baseline survived. The injured
        // person still works, but only at light camp jobs. A
        // third-trimester woman rests more when her energy is low
        // instead of taking on another job. No RNG draw here: the gate
        // reads state only, so the world RNG stream is untouched.
        if (thirdTrimester && b.energy < 55) {
            startActivity(sim, p, Types.Activity.REST, 120,
                    Phrasing.pick(sim,
                            "rests near camp, a hand on " + Phrasing.poss(p) + " belly. The baby is heavy today.",
                            "sits down to rest — carrying this far along takes everything " + Phrasing.subj(p) + " has.",
                            "rests in the shade. The third trimester does not leave much in " + Phrasing.obj(p) + " for work."));
            return;
        }
        // Productive daytime work: a weighted pick among the jobs that
        // actually need doing right now. (A sequential if-chain would let
        // the last options absorb every decision once earlier jobs are done.)
        // v2.0 behaviour pass: grief takes people out of the day's work.
        if (!sim.isNight() && !desperate) {
            Person lostOne = Realism.mourned(sim, p);
            if (lostOne != null && Realism.griefTakesThisHour(sim, p, lostOne)) {
                startActivity(sim, p, Types.Activity.REST, 120, "sits by " + lostOne.firstName + "'s grave.");
                if ((sim.dayNumber() + p.id) % 3 == 0 && !Realism.graveLineToday(sim)) {
                    sim.log(now, EventLog.SOCIAL, p.id, Phrasing.pickLog(sim,
                            p.firstName + " sat by " + lostOne.firstName + "'s grave and did no work.",
                            p.firstName + " went to " + lostOne.firstName + "'s grave again and stayed a long time.",
                            p.firstName + " could not face the day's work, and sat where " + lostOne.firstName + " is buried."));
                }
                return;
            }
        }
        // v2.0 behaviour pass: what someone said they would do, they go and do.
        Types.Activity promised = Realism.duePromise(sim, p);
        if (promised != null && !latePregnancy
                && !(promised == Types.Activity.MAKE_FIRE
                        && concurrentCount(sim, p, Types.Activity.MAKE_FIRE, -1) >= 2)) {
            p.promiseMinute = -2 - now; // marks it as started (see Realism)
            startActivity(sim, p, promised, Realism.promiseMinutes(promised), Realism.promiseDetail(promised));
            return;
        }
        if (!latePregnancy) {
            // Each entry: activity, minutes, weight, detail.
            java.util.List<Object[]> options = new java.util.ArrayList<>();
            // v2.0 behaviour pass: an empty store or a dead fire is the day's
            // work, not one option among twenty.
            boolean hungryCamp = sim.island.totalMeals(now) < sim.aliveCount();
            if (sim.island.totalMeals(now) < 10) {
                options.add(new Object[]{sim.rng.chance(0.5) ? Types.Activity.FORAGE : Types.Activity.FISH, 120, hungryCamp ? 110 : 45, "looks for food."});
            }
            if (!sim.island.fireLit) {
                options.add(new Object[]{Types.Activity.MAKE_FIRE, 45, Realism.hasEmbers(sim) ? 140 : 60, "tries to make a fire."});
            }
            // v2.0: a camp keeps a woodpile. Wood is fetched by day whenever
            // the pile is short, not only once the fire is already dying --
            // measured before this, the fire reached nightfall on a fifth of
            // its fuel and went out almost every single night.
            double woodPile = sim.island.resource(Types.Resource.FIREWOOD);
            if (!sim.isNight() && (woodPile < 25 || (sim.island.fireLit && sim.island.fireFuel < 60))) {
                int want = woodPile < 6 ? 70 : woodPile < 15 ? 45 : 25;
                if (concurrentCount(sim, p, Types.Activity.COLLECT_FIREWOOD, -1) < 2
                        && (sim.forest.fallenWood >= 6 || woodPile < 3)) { // no trips to a picked-clean forest
                    options.add(new Object[]{Types.Activity.COLLECT_FIREWOOD, 60, want, "gathers firewood."});
                }
            }
            if (sim.island.storedWaterLitres(now) < Math.max(3, sim.aliveCount() * 1.0)) {
                options.add(new Object[]{Types.Activity.COLLECT_WATER, 45, 15, "fetches water."});
            }
            // v1.5 H22: nobody has rigged a rain collector yet — rain is
            // falling on an empty camp, and the sky is the obvious source.
            if (!sim.water.hasCollector(sim)) {
                options.add(new Object[]{Types.Activity.BUILD_COLLECTOR, 60, 12, "rigs a rain collector."});
            }
            // v1.5 H5: no latrine yet, and the camp is getting foul.
            if (!sim.sanitation.hasLatrine && sim.dayNumber() >= 3) { // v2.0: not in the first hours ashore
                options.add(new Object[]{Types.Activity.DIG_LATRINE, 60, 12, "digs a latrine."});
            }
            if (sim.hasUndiscoveredPlace() && m.openness > 50) {
                options.add(new Object[]{Types.Activity.EXPLORE, 180, 12, "explores the island."});
            }
            if (sim.hasRawFish(now) && sim.island.fireLit) {
                options.add(new Object[]{Types.Activity.COOK, 45, 12, "cooks over the fire."});
            }
            if (sim.needsMaintenance() || ToolWear.hasBrokenTool(sim)) {
                options.add(new Object[]{Types.Activity.MAINTAIN, 60, 10, "repairs the camp."});
            }
            // v1.5 H4: someone poorly clothed, with fibre to spare, weaves.
            if (sim.island.resource(Types.Resource.FIBRE) >= Clothing.FIBRE_PER_GARMENT
                    && Clothing.needsClothes(p)) {
                options.add(new Object[]{Types.Activity.MAKE_CLOTHES, 120, 10, "makes clothes from fibre."});
            }
            // v1.5 I11: fresh food to dry, or no salt in the store — the
            // preserving work that keeps a lean week from being a hungry one.
            if (hasDryableFood(sim)) {
                options.add(new Object[]{Types.Activity.DRY_FOOD, 90, 10, "dries food on the rack."});
            }
            // v2.0: salt is for keeping food, so nobody sits over a salt pan while the store is empty.
            if (sim.salt.saltKg < 1.0 && !sim.isNight() && sim.island.totalMeals(now) >= 3) {
                options.add(new Object[]{Types.Activity.MAKE_SALT, 60, 6, "fills a salt tray with seawater."});
            }
            // v1.5 M3: the forest is thinning and there is fruit to spare —
            // plant a tree for the years ahead.
            if (sim.forest.treeCount() < 20 && sim.island.resource(Types.Resource.FRUIT) > 10) {
                options.add(new Object[]{Types.Activity.PLANT_TREE, 60, 6, "plants a tree from a fruit seed."});
            }
            // v2.0 Phase 2a: the Valley plots want tending — a planted
            // plot last tended over 2 days ago is work waiting in the
            // valley, and a tended plot grows faster and fails less.
            if (sim.island.isDiscovered(Types.Place.VALLEY) && Livelihood.needsTending(sim)) {
                options.add(new Object[]{Types.Activity.TEND_FARM, 90, 8, "tends the farm plots in the valley."});
            }
            if (sim.needsTool()) {
                options.add(new Object[]{Types.Activity.MAKE_TOOL, 120, 10, "works on a tool."});
            }
            // v1.6 escape: the raft, the watch, the signal fire, the
            // SOS — daylight work, and only for people who believe in
            // it (or are desperate enough). Hopeful people build the
            // raft; people who think it is a waste of time simply do
            // not pick it up, and say so elsewhere.
            if (!sim.isNight()) {
                // v2.0 first days: nobody starts a raft in the first months --
                // there is water, food, fire and shelter to find first.
                // (Tried a fortnight: rafts sailed around day 35 and on three test
                // islands in twelve took two or three founders with them. People
                // give rescue a season before they bet their lives on logs.)
                if (sim.dayNumber() >= 100 && Realism.wouldRaft(sim, p) && Escape.raftCanWork(sim, p)) {
                    options.add(new Object[]{Types.Activity.BUILD_RAFT, 360,
                            (int) Math.round(10 * Escape.raftEnthusiasm(sim, p)), "works on the raft."});
                }
                if (Escape.watchWanted(sim, p)) {
                    options.add(new Object[]{Types.Activity.WATCH_SEA, 120, 5, "watches the horizon."});
                }
                if (Escape.signalWanted(sim, p)) {
                    options.add(new Object[]{Types.Activity.TEND_SIGNAL_FIRE, 30, 14, "tends the signal fire."});
                }
                if (Escape.sosWanted(sim, p)) {
                    options.add(new Object[]{Types.Activity.MAKE_SOS, 120, 10, "works on the SOS in the sand."});
                }
            }
            if (sim.island.wildlife(Types.Wildlife.PIGS) > 2) {
                options.add(new Object[]{Types.Activity.HUNT, 240, 4, "goes hunting."});
            }
            if (sim.island.resource(Types.Resource.HERBS) < 10 || sim.findMostInjured(p) != null) {
                // v1.8.12 W8: herbs matter most when someone is feverish
                // — an infected campmate lifts the gather weight so the
                // poultice actually gets made instead of losing to the
                // raft and the firewood pile.
                int herbWeight = sim.findInfectedPerson(p) != null ? 20 : 8;
                options.add(new Object[]{Types.Activity.GATHER_HERBS, 90, herbWeight, "looks for useful plants."});
            }
            // v1.8.12 W4 intentions (audit-1 gap 5): a standing intent
            // persists across decisions. A finished intent completes
            // with a log line and clears; an intent whose job is not
            // among the options three decisions running has stalled
            // and is abandoned with a reason, never silently dropped.
            // Otherwise the intent's job weighs four times as much —
            // the person keeps coming back to what is theirs to finish.
            // No RNG here: deterministic, so world fate is unchanged.
            if (Intentions.hasIntent(p)) {
                if (Intentions.isDone(sim, p)) {
                    Intentions.completeIntent(sim, p);
                } else {
                    Types.Activity wanted = Intentions.currentIntentActivity(p);
                    boolean offered = false;
                    for (Object[] o : options) {
                        if (o[0] == wanted) {
                            offered = true;
                            o[2] = Math.max(1, (Integer) o[2] * 4);
                        }
                    }
                    if (offered) {
                        p.intentStaleDecisions = 0;
                    } else if (++p.intentStaleDecisions >= 3) {
                        Intentions.abandonIntent(sim, p,
                                "it kept getting put off for other work");
                    }
                }
            }
            if (!options.isEmpty()) {
                // v1.4 integration: inner conflicts and faction beliefs
                // tilt the work pick — a person torn toward rest takes the
                // lighter jobs, a bold faction hunts and explores more, a
                // work-first faction stays at the woodpile. Weights only;
                // no option is ever added or removed here.
                double wBias = conflictWorkBias(sim, p);
                double riskMod = Faction.riskModifier(sim, p);
                double workMod = Faction.workModifier(sim, p);
                for (Object[] o : options) {
                    Types.Activity a = (Types.Activity) o[0];
                    double w = (Integer) o[2];
                    if (a == Types.Activity.FORAGE || a == Types.Activity.FISH
                            || a == Types.Activity.HUNT || a == Types.Activity.COLLECT_FIREWOOD
                            || a == Types.Activity.BUILD_SHELTER || a == Types.Activity.MAKE_TOOL
                            || a == Types.Activity.MAINTAIN) {
                        w *= Body.clamp(1.0 + wBias + workMod, 0.4, 1.6);
                        // v1.5 A: ambition drives work; v1.5 H19: someone
                        // below their reserve works harder at finding food.
                        w *= ValuesWiring.ambitionWorkFactor(p);
                        if (a == Types.Activity.FORAGE || a == Types.Activity.FISH) {
                            w *= Planning.forageUrgency(sim, p);
                        }
                        // v1.5 H10: pain steers a person away from heavy work.
                        w *= Pain.workFactor(p);
                    }
                    if (a == Types.Activity.HUNT || a == Types.Activity.EXPLORE) {
                        w *= Body.clamp(1.0 + riskMod, 0.3, 1.5);
                    }
                    // v1.5 A: freedom pulls toward exploring — free spirits wander further.
                    if (a == Types.Activity.EXPLORE) {
                        w *= ValuesWiring.freedomExploreFactor(p);
                    }
                    // v1.8.12 W6 (R1, bounded): the utility scorer —
                    // need deficit × personality × feasibility, biased
                    // by beliefs and the shared purpose. One extra
                    // multiplier; the full decide() rewrite is deferred.
                    w *= UtilityScorer.factor(sim, p, a);
                    o[2] = Math.max(1, (int) Math.round(w));
                }
                // v1.6.2 variety (worker F): two people on the same job is
                // company; a third is a crowd. A candidate already being
                // done by two others pays a steep weight discount, so the
                // decider usually takes their next-best job instead. The
                // first two pay nothing, and nothing is ever banned (the
                // weight floor is 1) — if every alternative is worse, or
                // the whole camp is starving, duplicates still happen.
                // Deterministic function of current state only: no RNG.
                for (Object[] o : options) {
                    Types.Activity a = (Types.Activity) o[0];
                    // v1.6.2 variety (worker F): food is exempt — foraging
                    // and fishing are the camp's lifeline and the food
                    // economy is tight (see the v1.6 forage/fish base-rate
                    // notes); diverting a food-gatherer to a lesser job
                    // costs meals the camp cannot spare. Food duplicates
                    // are thinned only by the hunger-branch split above
                    // (same total food effort, spread over two sources),
                    // never by steering people away from food.
                    if (a == Types.Activity.FORAGE || a == Types.Activity.FISH) continue;
                    double f = varietyFactor(concurrentCount(sim, p, a, -1));
                    if (f < 1.0) o[2] = Math.max(1, (int) Math.round((Integer) o[2] * f));
                }
                int totalWeight = 0;
                for (Object[] o : options) totalWeight += (Integer) o[2];
                int roll = sim.rng.nextInt(totalWeight);
                for (Object[] o : options) {
                    roll -= (Integer) o[2];
                    if (roll < 0) {
                        // v1.6.2 variety (worker F): fire is a binary state
                        // — two attempts in flight already cover it, so a
                        // third does not start here even if the weight draw
                        // picked it (the sole-option case: the discount
                        // above can only shrink a weight, never to zero).
                        // Fall through to company/rest instead; the next
                        // decision can try once a slot frees up.
                        if (o[0] == Types.Activity.MAKE_FIRE
                                && concurrentCount(sim, p, Types.Activity.MAKE_FIRE, -1) >= 2) {
                            break;
                        }
                        startActivity(sim, p, (Types.Activity) o[0], (Integer) o[1], (String) o[3]);
                        // v1.8.12 W4 intentions: picking up a project
                        // adopts it as the standing intent (only when
                        // the person has none — see Intentions).
                        if (Intentions.isProject((Types.Activity) o[0])) {
                            Intentions.adoptIntent(p, (Types.Activity) o[0]);
                            if (Intentions.hasIntent(p) && p.intentSetMinute < 0) {
                                p.intentSetMinute = now;
                            }
                        }
                        return;
                    }
                }
            }
        } else {
            // Late pregnancy: light work only.
            // v1.4 integration: being kept to light work is itself the
            // "treated as fragile" event Hannah's conflict tracks (gated —
            // it fires several times a day otherwise, and the lean would
            // saturate in a single afternoon).
            if (sim.rng.chance(0.10)) sim.relationships.noteConflictEvent(sim, p, "treated-as-fragile");
            if (sim.rng.chance(0.5)) {
                startActivity(sim, p, Types.Activity.GATHER_HERBS, 60, "gathers herbs near camp.");
                return;
            }
            startActivity(sim, p, Types.Activity.REST, 120, "rests at camp.");
            return;
        }
        // Evening: people seek out the person they are closest to, not
        // just whoever is nearby. (This is also how romance happens: two
        // people who have grown close spend the evening together, instead
        // of leaving it to a random chat partner in a one-hour window.)
        if (sim.hourOfDay() >= 17 && b.social < 60 && sim.rng.chance(0.5)) {
            Person closest = Maturity.closestOther(sim, p);
            // v1.4 integration: no evening with someone they would rather avoid.
            // v1.8.12 (W1, deep gap 3): and no evening with someone away.
            if (closest != null && !Escape.isAway(sim, closest.id) && !avoids(sim, p, closest)) {
                startActivity(sim, p, Types.Activity.SOCIALIZE, 60, "spends the evening with " + closest.firstName + ".");
                p.activityTargetId = closest.id;
                return;
            }
        }
        // Social time.
        if (b.social < 50 && sim.rng.chance(0.7)) {
            Person other = sim.randomAliveOther(p);
            // v1.4 integration: same avoidance check for a casual chat.
            // v1.8.12 (W1, deep gap 3): nobody at sea or missing is
            // around to talk with.
            if (other != null && !Escape.isAway(sim, other.id) && !avoids(sim, p, other)) {
                startActivity(sim, p, Types.Activity.SOCIALIZE, 60, "talks with " + other.firstName + ".");
                p.activityTargetId = other.id;
                return;
            }
        }
        // Teach, if able.
        Person learner = sim.findLearnerFor(p);
        // v1.8.12 (W1, deep gap 3): nobody at sea or missing can be taught.
        if (learner != null && Escape.isAway(sim, learner.id)) learner = null;
        if (learner != null && sim.rng.chance(0.5)) {
            startActivity(sim, p, Types.Activity.TEACH, 60, "shows " + learner.firstName + " how to do something.");
            p.activityTargetId = learner.id;
            return;
        }
        startActivity(sim, p, Types.Activity.REST, 60, "rests.");
    }

    // v1.5 H2: what a young child (1–12) does with a free moment. Needs
    // first — drink, eat, sleep, get warm — then stay close to an adult
    // or play. No work, no foraging, no arguments: a child follows and
    // watches, and learns that way (see Development.learnByWatching).
    private static void decideChild(Sim sim, Person p) {
        Body b = p.body;
        long now = sim.elapsedMinutes;
        if (b.thirst < 50) {
            startActivity(sim, p, Types.Activity.DRINK, 15, "drinks.");
            return;
        }
        if (b.hunger < 55) {
            if (sim.island.totalMeals(sim.elapsedMinutes) > 0 || sim.island.salvageMealsLeft > 0) {
                startActivity(sim, p, Types.Activity.EAT, 20, "eats.");
                return;
            }
            // v2.0: children of six and up gather for themselves when the
            // stores are empty, as forager children really do -- shellfish
            // at low tide, fallen fruit. Before, six children of nine to
            // twelve sat beside an empty store and starved once the last
            // adult died.
            if (p.ageYears >= 6 && !sim.isNight() && b.energy > 15) {
                startActivity(sim, p, Types.Activity.FORAGE, 90, "goes looking for something to eat.");
                return;
            }
            // No food: stay close to mother and wait for the adults.
            Person mother = sim.getPerson(p.motherId);
            if (mother != null && mother.alive) {
                startActivity(sim, p, Types.Activity.REST, 60, "stays close to " + mother.firstName + ".");
                p.changeAffinity(mother.id, 1);
                mother.changeAffinity(p.id, 1);
                return;
            }
        }
        // Round 9 (R9-C1): a child with a full belly on a surplus day sets
        // one meal aside, exactly as an adult does (Planning.shouldStash
        // already permits age 1+; only the decideChild early return has
        // kept children out). Falls through, as the adult version does.
        if (Planning.shouldStash(sim, p)) Planning.stashMeal(sim, p);
        if (sim.isNight() || b.sleep < 30) {
            startActivity(sim, p, Types.Activity.SLEEP, 360, "sleeps.");
            return;
        }
        if (b.warmth < 30 && sim.island.fireLit) {
            startActivity(sim, p, Types.Activity.TEND_FIRE, 30, "sits by the fire to get warm.");
            return;
        }
        // Follow an adult around, watching everything they do — or play.
        // v2.0 behaviour pass: children play with other children when there are any.
        for (Person kid : sim.people) {
            if (kid.id == p.id || !kid.alive || !Development.isYoungChild(kid)) continue;
            if (kid.activity == Types.Activity.SLEEP || Escape.isAway(sim, kid.id)) continue;
            if (IllnessToll.roll(sim, p, now / 120, 71) < 0.35) {
                startActivity(sim, p, Types.Activity.REST, 60, "plays with " + kid.firstName + " on the sand.");
                p.changeAffinity(kid.id, 1);
                kid.changeAffinity(p.id, 1);
                return;
            }
            break;
        }
        Person follow = sim.getPerson(p.motherId);
        // v2.0: a child without a mother attaches to the grown-up they are
        // fondest of, not to a different stranger every hour.
        if (follow == null || !follow.alive) {
            follow = null;
            for (Person q : sim.people) {
                if (!q.alive || q.id == p.id || q.ageYears < 16 || q.departed || q.exiled) continue;
                if (follow == null || p.affinityTo(q.id) > p.affinityTo(follow.id)) follow = q;
            }
        }
        if (false && sim.rng.chance(0.5)) follow = sim.randomAliveOther(p);
        // v1.8.12 (W1, deep gap 3): a child cannot follow someone who
        // is at sea or missing.
        if (follow != null && Escape.isAway(sim, follow.id)) follow = null;
        if (follow != null && follow.alive && sim.rng.chance(0.6)) {
            startActivity(sim, p, Types.Activity.REST, 60, "follows " + follow.firstName + " around, watching everything they do.");
            p.changeAffinity(follow.id, 1);
            follow.changeAffinity(p.id, 1);
            return;
        }
        startActivity(sim, p, Types.Activity.REST, 60, "plays with sticks and shells.");
    }

    private static void startActivity(Sim sim, Person p, Types.Activity a, int minutes, String detail) {
        // v1.8.12 W3 (audit-1 gap 1, deep gap 13) — MOBILITY BAR, the
        // enforcement backstop for the decide() gate above: no path in
        // the sim may start a leg-injured person on HUNT, EXPLORE,
        // CLIMB or COLLECT_WATER, or a third-trimester woman on HUNT
        // or heavy lifting (BUILD_SHELTER / BUILD_RAFT / COLLECT_FIREWOOD).
        // The barred start becomes a visible limp/rest instead — the
        // person stays in camp, and the log says why. Deterministic on
        // state; the limp line is picked on aliveRng (display-only).
        // v2.0 first days: the first week is water, food, fire and shelter.
        // Hats, salt pans, drying racks, planting and teaching come once
        // people have found their feet.
        if (sim.dayNumber() < Realism.earliestDay(a)) {
            boolean day = !sim.isNight();
            a = day ? Types.Activity.COLLECT_FIREWOOD : Types.Activity.REST;
            minutes = 60;
            detail = day ? "gathers firewood." : "sits by the others, too wound up to sleep.";
        }
        // v2.0 interaction realism: a body that cannot do the job does not
        // do it. Measured before this, people with a fever or a gut
        // illness spent a third of their sick hours on hard work, and
        // people with a badly hurt hand kept fishing, hunting and building.
        // Hunger overrides both: with nothing to eat, people work hurt.
        boolean starvingCamp = sim.island.totalMeals(sim.elapsedMinutes) < 1 && p.body.hunger < 30;
        if (!starvingCamp && Realism.tooSickToWork(p) && Realism.hardWork(a)) {
            p.activity = Types.Activity.REST;
            p.activityMinutesLeft = 90;
            p.activityElapsed = 0;
            p.activityTargetId = -1;
            p.activityDetail = Phrasing.pick(sim,
                    "lies down again — too ill to be any use today.",
                    "gets as far as standing up, and sits back down, grey in the face.",
                    "stays under the shelter and lets the others do the work today.");
            return;
        }
        if (!starvingCamp && Realism.badHand(p) && Realism.handWork(a)) {
            p.activity = Types.Activity.REST;
            p.activityMinutesLeft = 60;
            p.activityElapsed = 0;
            p.activityTargetId = -1;
            p.activityDetail = Phrasing.pick(sim,
                    "keeps the bad hand still and leaves that job to someone else.",
                    "tries to grip, winces, and gives it up for today.",
                    "holds the hurt hand against " + Phrasing.poss(p) + " chest and watches the others work.");
            return;
        }
        // v2.0: weather and darkness. Measured before this, one in nine people was
        // out fishing, foraging or hunting while a storm was on, and a few set off
        // to hunt or explore after midnight.
        if (!starvingCamp && sim.island.storm && Realism.stormBarred(a)) {
            p.activity = Types.Activity.REST;
            p.activityMinutesLeft = 45;
            p.activityElapsed = 0;
            p.activityTargetId = -1;
            p.activityDetail = Phrasing.pick(sim,
                    "stays under cover until the storm blows through.",
                    "looks out at the weather and decides it can wait.",
                    "keeps close to the shelter while the wind is up.");
            return;
        }
        if (!starvingCamp && Realism.deadOfNight(sim, a)) {
            boolean tired = p.body.sleep < 70;
            p.activity = tired ? Types.Activity.SLEEP : Types.Activity.REST;
            p.activityMinutesLeft = tired ? 120 : 60;
            p.activityElapsed = 0;
            p.activityTargetId = -1;
            p.activityDetail = tired ? "sleeps; it will keep until there is light to see by."
                    : "lies awake by the fire, waiting for light.";
            return;
        }
        if (hasLegInjury(p) && (a == Types.Activity.HUNT || a == Types.Activity.EXPLORE
                || a == Types.Activity.CLIMB || a == Types.Activity.COLLECT_WATER)) {
            p.activity = Types.Activity.REST;
            p.activityMinutesLeft = 60;
            p.activityElapsed = 0;
            p.activityTargetId = -1;
            p.activityDetail = Phrasing.pick(sim,
                    "stays in camp — " + Phrasing.poss(p) + " leg will not carry " + Phrasing.obj(p) + " out there.",
                    "limps a few steps, then thinks better of it and sits back down.",
                    "rests instead — the injured leg throbs at the thought of the walk.");
            return;
        }
        if (isThirdTrimester(p) && (a == Types.Activity.HUNT || a == Types.Activity.BUILD_SHELTER
                || a == Types.Activity.BUILD_RAFT || a == Types.Activity.COLLECT_FIREWOOD)) {
            p.activity = Types.Activity.REST;
            p.activityMinutesLeft = 60;
            p.activityElapsed = 0;
            p.activityTargetId = -1;
            p.activityDetail = Phrasing.pick(sim,
                    "rests instead — too far along to hunt or haul like that.",
                    "sits this one out. The baby is too heavy for hauling and hunting now.",
                    "stays near camp — heavy work is past " + Phrasing.obj(p) + " at this stage.");
            return;
        }
        // v2.0 geography: camp life happens at camp. Before, someone who
        // had been out at the cliffs "ate", "slept" and "tended the fire"
        // while still standing at the cliffs, because only outdoor jobs
        // ever moved a person. Now anything done at camp brings them home
        // first (and the walk is booked like any other).
        Types.Place goesTo = Realism.campActivity(a) ? Types.Place.BEACH : Realism.workPlace(sim, p, a);
        // v2.0 bigger island: caught far out when the light goes, people
        // camp where they are and walk home in the morning.
        if (!p.exiled && Geography.farOut(p.location) && (sim.isNight() || sim.hourOfDay() >= 18)) {
            goesTo = null;
            if (a == Types.Activity.SLEEP) {
                String where = p.location.name().toLowerCase().replace('_', ' ');
                sim.log(sim.elapsedMinutes, EventLog.SOCIAL, p.id, p.firstName + " slept out at the " + where
                        + " rather than walk back in the dark.");
            } else if (a != Types.Activity.REST && a != Types.Activity.DRINK && a != Types.Activity.IDLE) {
                a = Types.Activity.REST;
                minutes = 60;
                detail = "waits for morning, too far from camp to walk back in the dark.";
            }
        }
        if (!p.exiled && goesTo != null && p.location != goesTo) {
            Types.Place was = p.location;
            p.location = goesTo;
            Geography.moved(sim, p, was, goesTo);
            p.lastPlace = goesTo;
        }
        // v2.0 geography: any walking still owed comes first.
        if (p.walkDebt > 0) {
            p.walkingUntil = sim.elapsedMinutes + p.walkDebt;
            minutes += p.walkDebt;
            p.walkDebt = 0;
        }
        p.activity = a;
        p.activityMinutesLeft = minutes;
        p.activityElapsed = 0;
        p.activityTargetId = -1;
        p.activityDetail = detail;
        if (a == Types.Activity.SLEEP) p.location = Types.Place.BEACH;
        // v1.8.12 (W1, deep gap 4): a drink lands the moment the cup is
        // picked up, not 15 minutes later — a dying person must not die
        // holding the cup. resolveDrink runs here at activity start; the
        // resolve-time call is a no-op for this stint (see its guard).
        // Same draws, same count per drink — only the minute moves.
        if (a == Types.Activity.DRINK) resolveDrink(sim, p);
        // v1.7.3 timestamp honesty: the raft-started line is logged at
        // the minute the work starts, not at resolution hours later.
        if (a == Types.Activity.BUILD_RAFT) {
            Escape.noteRaftStarted(sim, p);
            // v1.8.2 joint work (Pedro): people worked the raft alone,
            // never together. When someone is already on the raft, the
            // new starter joins them — the log says so, Right Now shows
            // them together (detail names the partner), and the resolve
            // is stronger for two pairs of hands (see resolveBuildRaft).
            Escape.maybeJoinRaftWork(sim, p);
        }
        // v1.6.2 aliveness: starting a new job is sometimes worth a
        // small visible moment. Display only — no stat effects — and it
        // draws only on aliveRng, never the world RNG.
        if (sim.aliveRng.chance(0.03)) Aliveness.maybeMoment(sim, p);
        // v2.0 interaction realism: a long walk to a far place is made in
        // company when a friend is free -- and the friend does the job too.
        if (goesTo != null && !p.exiled) {
            Person friend = Geography.bringCompany(sim, p, goesTo);
            if (friend != null) startActivity(sim, friend, a, minutes, "goes along with " + p.firstName + ".");
        }
    }

    // v1.6.2 variety (worker F): how many OTHER living people are right
    // now doing the same activity — and, where the activity has a target
    // person (COMFORT, SOCIALIZE, ARGUE, TEACH, TEND_WOUND, CARE_FOR_BABY),
    // on the same target. Deterministic: reads current state only, draws
    // no RNG. Location is NOT part of the key: it is set at resolve, not
    // at start, so at decide time it still names the last job — and each
    // work activity has a canonical place anyway (MAKE_FIRE is always the
    // beach, FORAGE always the jungle), so same activity IS same place.
    static int concurrentCount(Sim sim, Person self, Types.Activity a, int targetId) {
        int n = 0;
        for (Person q : sim.people) {
            if (!q.alive || q.id == self.id) continue;
            if (q.activity == a && q.activityTargetId == targetId) n++;
        }
        return n;
    }

    // v1.6.2 variety (worker F): weight factor for a candidate with n
    // others already on it. First two free; 3rd pays x0.15, 4th x0.05,
    // 5th+ x0.02. A preference, never a prohibition: weights bottom out
    // at 1, so a discounted job can still win when nothing better exists.
    static double varietyFactor(int n) {
        if (n <= 1) return 1.0;
        if (n == 2) return 0.15;
        if (n == 3) return 0.05;
        return 0.02;
    }

    // v1.4 integration: would this person walk the other way instead of
    // spending time with that person? Rolls the store's avoidance bias.
    private static boolean avoids(Sim sim, Person p, Person other) {
        return other != null && sim.rng.chance(sim.relationships.avoidBias(sim, p, other));
    }

    // v1.4 integration: inner conflicts bias work-vs-rest, -0.5..+0.5
    // (positive = leaning toward doing the work). Each known conflict
    // names the pull that favours physical work: "A" where pull A is the
    // working voice (Frank providing, Kevin pushing through, Tyler acting
    // now, Marcus carrying it all, Hannah looking after everyone, Rosa
    // putting everyone else first) and "B" where pull B is (Daniel: just
    // try it with his hands). Unknown conflicts contribute nothing.
    private static double conflictWorkBias(Sim sim, Person p) {
        double bias = 0;
        for (Conflict c : sim.relationships.conflictsFor(sim, p)) {
            switch (c.id) {
                case "frank-provide": case "kevin-strong": case "tyler-act":
                case "marcus-carry": case "hannah-care": case "rosa-self":
                    bias += c.decisionModifier("A");
                    break;
                case "daniel-think":
                    bias += c.decisionModifier("B");
                    break;
                default:
                    break;
            }
        }
        return Body.clamp(bias, -0.5, 0.5);
    }

    // ------------------------------------------------------- activity outcomes

    private static void resolveActivity(Sim sim, Person p) {
        Types.Activity a = p.activity;
        long now = sim.elapsedMinutes;
        p.activity = Types.Activity.IDLE;
        p.activityDetail = "";
        switch (a) {
            case EAT: resolveEat(sim, p); break;
            case DRINK: resolveDrink(sim, p); break;
            case SLEEP: case REST:
                p.body.energy = Body.clamp(p.body.energy + 10, 0, 100);
                p.lastSleptMinute = now;
                // v1.7.4 sleep coherence: dawn waking may notice the
                // morning air — the person is awake by now (IDLE above),
                // so the line is never logged for a sleeper.
                if (a == Types.Activity.SLEEP && Sim.V17_G5_NIGHT_SENSES) sim.nightSenses.maybeMorningNoticeOnWake(sim, p);
                // v1.4 integration: real rest is the "rested" event some
                // conflicts track (gated — sleep resolves every day).
                if (sim.rng.chance(0.2)) sim.relationships.noteConflictEvent(sim, p, "rested");
                break;
            case FORAGE: resolveForage(sim, p); break;
            case FISH: resolveFish(sim, p); break;
            case COLLECT_WATER: resolveCollectWater(sim, p); break;
            case COLLECT_FIREWOOD: resolveFirewood(sim, p); break;
            case MAKE_FIRE: resolveMakeFire(sim, p); break;
            case TEND_FIRE: resolveTendFire(sim, p); break;
            case BUILD_SHELTER: resolveBuildShelter(sim, p); break;
            case COOK: resolveCook(sim, p); break;
            case EXPLORE: resolveExplore(sim, p); break;
            case HUNT: resolveHunt(sim, p); break;
            case GATHER_HERBS: resolveHerbs(sim, p); break;
            case MAKE_TOOL: resolveMakeTool(sim, p); break;
            case MAINTAIN: resolveMaintain(sim, p); break;
            case SOCIALIZE: resolveSocialize(sim, p); break;
            case ARGUE: resolveArgue(sim, p); break;
            case COMFORT: resolveComfort(sim, p); break;
            case TEACH: resolveTeach(sim, p); break;
            case CARE_FOR_BABY: resolveCareBaby(sim, p); break;
            case GIVE_BIRTH: sim.resolveBirth(p); break;
            case SWIM: resolveSwim(sim, p); break;
            case MAKE_CLOTHES: Clothing.makeClothes(sim, p); break; // v1.5 H4
            // v1.5 I11/M3: dry food, make salt, plant a tree.
            case DRY_FOOD: sim.salt.dryFood(sim, p); break;
            case MAKE_SALT: resolveMakeSalt(sim, p); break;
            case PLANT_TREE: resolvePlantTree(sim, p); break;
            // v2.0 Phase 2a: tend the Valley farm plots.
            case TEND_FARM: resolveTendFarm(sim, p); break;
            // v1.5 H22/H5: rain collectors and latrines.
            case BUILD_COLLECTOR: resolveBuildCollector(sim, p); break;
            case DIG_LATRINE: resolveDigLatrine(sim, p); break;
            // v1.5 H7/H11: wound care and tooth care. v1.8.12 (W1, deep
            // gap 3): a patient who sailed or went missing mid-treatment
            // is gone — nobody's wound gets tended in camp. (Self-care,
            // target == healer, still runs.)
            case TEND_WOUND:
                if (p.activityTargetId >= 0 && p.activityTargetId != p.id
                        && Escape.isAway(sim, p.activityTargetId)) break;
                WoundCare.resolveTendWound(sim, p);
                break;
            // v1.6 escape: the raft, the watch, the signal fire, the SOS.
            case BUILD_RAFT: Escape.resolveBuildRaft(sim, p); break;
            case WATCH_SEA: Escape.resolveWatchSea(sim, p); break;
            case TEND_SIGNAL_FIRE: Escape.resolveTendSignalFire(sim, p); break;
            case MAKE_SOS: Escape.resolveMakeSos(sim, p); break;
            case TREAT_TOOTH: Dental.resolveTreatTooth(sim, p); break;
            default: break;
        }
        // Sharing and bonding: working near others builds affinity a little.
        // And sometimes, working shoulder to shoulder with frayed nerves,
        // it snaps instead: a short argument right there over the work.
        // (This is the highest-frequency social contact in the engine —
        // the decide() social paths run rarely, because the day's work
        // absorbs almost every decision — so friction has to live here
        // too, or arguments never happen at all. The 2-day cooldown and
        // the tense gate keep it occasional.)
        if (sim.rng.chance(0.25)) {
            Person other = sim.randomAliveOther(p);
            // v1.8.12 (W1, deep gap 3): nobody at sea or missing shares
            // the work — or the argument over it.
            if (other != null && !Escape.isAway(sim, other.id) && other.location == p.location) {
                if (Maturity.tensePair(sim, p, other)
                        && now - p.lastArgumentMinute >= 2L * Sim.DAY_MINUTES
                        && now - other.lastArgumentMinute >= 2L * Sim.DAY_MINUTES
                        && sim.rng.chance(0.06)) {
                    Maturity.argument(sim, p, other);
                } else {
                    p.changeAffinity(other.id, 1.0);
                    other.changeAffinity(p.id, 1.0);
                    // v1.4 integration: shared work is the store's bread
                    // and butter — the pair texture moves with it.
                    sim.relationships.noteSharedWork(sim, p, other);
                }
            }
        }
    }

    /** Success chance: skill matters most, then tools, weather, health, luck. */
    private static double successChance(Sim sim, Person p, Types.Skill skill, double base, double toolBonus) {
        double c = base + p.skill(skill) * 0.008 + toolBonus;
        if (sim.island.storm) c -= 0.15;
        if (sim.island.rainMmPerHour > 2) c -= 0.08;
        if (sim.isNight() && (skill == Types.Skill.FORAGING || skill == Types.Skill.FISHING
                || skill == Types.Skill.HUNTING)) c -= 0.10;
        if (p.body.overallHealth() < 60) c -= 0.10;
        if (p.body.energy < 25) c -= 0.10;
        // v1.5 H10/H14: pain and exhaustion make every job harder.
        if (p.body.pain > 50) c -= 0.05;
        if (p.body.hasCondition(Types.ConditionType.EXHAUSTION)) c -= 0.05;
        // v1.8.12 W3 (research R6): a delirious person cannot work
        // properly — the fever has their mind, not just their body.
        if (p.body.hasCondition(Types.ConditionType.DELIRIUM)) c -= 0.10;
        // v1.8.12 W7 (research R4/R12): cognition degrades FIRST when
        // dehydrated (worse craft work before health drops), and early
        // attempts at a craft mostly fail. Both skip food gathering
        // entirely (W8 starvation lesson) and draw no RNG.
        c -= Research7.cognitionPenalty(p, skill);
        c += Research7.skillAttemptModifier(p, skill);
        // v1.7 night/senses: sleep debt makes every job harder — tired
        // hands fumble, tired eyes miss things. Deterministic on state
        // (no draw), so the world RNG stream is untouched.
        int dep = Sim.V17_G5_NIGHT_SENSES ? sim.nightSenses.deprivationLevel(sim, p) : 0;
        if (dep == 1) c -= 0.04;
        else if (dep >= 2) c -= 0.07; // v1.7.4 SOFTEN (Pedro, 2026-11-27): was 0.10
        if (p.badKnees && (skill == Types.Skill.FORAGING || skill == Types.Skill.HUNTING)) c -= 0.05;
        // v1.8.12 W3 (deep gap 12): the 87 body parts matter now. Hand
        // injuries slow manual work, foot/leg injuries slow movement,
        // eye injuries cut spotting work — all deterministic on state,
        // no RNG draw, so the world RNG stream is untouched.
        // v1.8.12 W8: the food-gathering half of this is REVERTED. The
        // penalties stacked on top of the storm/rain/night/health/
        // energy/pain/exhaustion stack and cut every forage/fish
        // attempt by ~0.05-0.15 (measured: Balance10 30d mean 7.25,
        // meals/attempt collapsing to 0.02-0.14 on bad days, whole camps
        // starving while still foraging all day — the food economy was
        // balanced in v1.6 for the old stack, with ~20 meals/day needed
        // and ~17 produced). A cut finger or sore ankle does not stop
        // someone picking fruit or hauling a line the way it stops fine
        // tool work, so food gathering (FORAGING/FISHING/HUNTING/
        // WATER_FINDING/PLANT_KNOWLEDGE) carries no body-part penalty
        // any more; the craft penalty stays (ProbeV1812Injury (e)
        // asserts a hand cut reduces MAKE_TOOL success by >25%).
        if (skill == Types.Skill.TOOL_MAKING || skill == Types.Skill.FIRE_MAKING
                || skill == Types.Skill.SHELTER_BUILDING) {
            c -= handInjuryPenalty(p);
        }
        // v1.8.12 W3 (deep gap 13): graded third-trimester limits — a
        // woman from stage 2 on moves slower and works worse at
        // anything strenuous, on top of the HUNT/heavy-work bar in
        // startActivity.
        if (p.pregnant && p.pregnancyStage >= 2) {
            c -= skill == Types.Skill.HUNTING ? 0.10 : 0.05;
        }
        return Math.max(0.03, Math.min(0.95, c));
    }

    /** Worst injury on a hand, finger or forearm, 0..100: the live
     *  condition's severity, or half the part damage when no condition
     *  sits on it any more. */
    private static double worstHandInjury(Person p) {
        double worst = 0;
        for (BodyCondition c : p.body.conditions) {
            if (c.part != null && isHandPart(c.part)) worst = Math.max(worst, c.severity);
        }
        for (BodyPart part : BodyPart.ALL) {
            if (isHandPart(part)) worst = Math.max(worst, (100 - p.body.partCondition(part)) * 0.5);
        }
        return worst;
    }

    /** Worst injury on a thigh, shin, foot or toe, 0..100. */
    private static double worstLegInjury(Person p) {
        double worst = 0;
        for (BodyCondition c : p.body.conditions) {
            if (c.part != null && isLegPart(c.part)) worst = Math.max(worst, c.severity);
        }
        for (BodyPart part : BodyPart.ALL) {
            if (isLegPart(part)) worst = Math.max(worst, (100 - p.body.partCondition(part)) * 0.5);
        }
        return worst;
    }

    /** Worst eye damage, 0..100 (part condition only — eyes carry no
     *  live condition type of their own). */
    private static double worstEyeInjury(Person p) {
        double worst = 0;
        for (BodyPart part : new BodyPart[]{BodyPart.EYE_LEFT, BodyPart.EYE_RIGHT}) {
            worst = Math.max(worst, 100 - p.body.partCondition(part));
        }
        return worst;
    }

    /** Hand-injury success penalty, 0..0.25: a bad cut (sev 50) costs
     *  0.15, a gashed hand that is mostly healed costs almost nothing. */
    static double handInjuryPenalty(Person p) {
        return Math.min(0.25, worstHandInjury(p) * 0.003);
    }

    /** Foot/leg-injury success penalty, 0..0.15. */
    static double legInjuryPenalty(Person p) {
        return Math.min(0.15, worstLegInjury(p) * 0.002);
    }

    /** Eye-injury success penalty, 0..0.15. */
    static double eyeInjuryPenalty(Person p) {
        return Math.min(0.15, worstEyeInjury(p) * 0.002);
    }

    private static boolean isHandPart(BodyPart part) {
        switch (part) {
            case HAND_LEFT: case HAND_RIGHT:
            case FOREARM_LEFT: case FOREARM_RIGHT:
            case FINGER_L_THUMB: case FINGER_L_INDEX: case FINGER_L_MIDDLE:
            case FINGER_L_RING: case FINGER_L_PINKY:
            case FINGER_R_THUMB: case FINGER_R_INDEX: case FINGER_R_MIDDLE:
            case FINGER_R_RING: case FINGER_R_PINKY:
                return true;
            default:
                return false;
        }
    }

    private static boolean isLegPart(BodyPart part) {
        switch (part) {
            case THIGH_LEFT: case THIGH_RIGHT:
            case SHIN_LEFT: case SHIN_RIGHT:
            case FOOT_LEFT: case FOOT_RIGHT:
            case TOE_L_BIG: case TOE_L_2: case TOE_L_3: case TOE_L_4: case TOE_L_5:
            case TOE_R_BIG: case TOE_R_2: case TOE_R_3: case TOE_R_4: case TOE_R_5:
                return true;
            default:
                return false;
        }
    }

    /** A leg FRACTURE or SPRAIN is active on this person (any leg part). */
    static boolean hasLegInjury(Person p) {
        for (BodyCondition c : p.body.conditions) {
            if ((c.type == Types.ConditionType.FRACTURE || c.type == Types.ConditionType.SPRAIN)
                    && c.part != null && isLegPart(c.part)) return true;
        }
        return false;
    }

    /** Third trimester (pregnancy stage 2+): graded limits apply. */
    static boolean isThirdTrimester(Person p) {
        return p.pregnant && p.pregnancyStage >= 2;
    }

    private static double skillGain(Person p, Types.Skill skill, boolean success) {
        double base = success ? 0.30 : 0.10;
        double gain = base * (1.0 - p.skill(skill) / 120.0); // diminishing returns
        if (p.firstName.equals("Daniel")) gain *= 1.3; // learns fast
        return gain;
    }

    /** A shared meal: affinity, trust and a remembered kindness, both sides. */
    private static void shareMealLog(Sim sim, Person giver, Person receiver) {
        // v1.8.12 (W1, deep gap 3): nobody at sea or missing can be
        // handed a meal in camp — the giver keeps it.
        if (Escape.isAway(sim, receiver.id)) return;
        long now = sim.elapsedMinutes;
        giver.changeAffinity(receiver.id, 4);
        receiver.changeAffinity(giver.id, 8);
        receiver.changeTrust(giver.id, 8);
        giver.mind.mood = Mind.clamp(giver.mind.mood + 2);
        receiver.mind.willToLive = Mind.clamp(receiver.mind.willToLive + 2);
        receiver.mind.rememberEvent(giver.firstName + " gave me " + Phrasing.poss(giver) + " meal when I was hungrier.",
                Memory.KINDNESS_RECEIVED, 60, now, giver.id);
        giver.mind.rememberEvent("I gave " + receiver.firstName + " my meal when " + Phrasing.subj(receiver) + " was hungrier.",
                Memory.KINDNESS_GIVEN, 30, now, receiver.id);
        sim.relationships.noteKindness(sim, giver, receiver, 10);
        sim.log(now, EventLog.SOCIAL, giver.id, Phrasing.pickLog(sim,
                giver.firstName + " gave " + Phrasing.poss(giver) + " meal to " + receiver.firstName + ", who needed it more.",
                giver.firstName + " handed " + Phrasing.poss(giver) + " meal to " + receiver.firstName + ", who was hungrier.",
                giver.firstName + " gave " + Phrasing.poss(giver) + " meal to " + receiver.firstName + " without a second thought.",
                giver.firstName + " pressed " + Phrasing.poss(giver) + " meal into " + receiver.firstName + "'s hands — " + receiver.firstName + " needed it more."));
    }

    /** v1.8.12 W5 (deep gap 14): pork is eaten as pork, not silently as
     *  generic "meals" — a butchered pig gets a named meal when it is
     *  actually eaten. */
    private static void porkMealLog(Sim sim, Person eater) {
        if (!sim.rng.chance(0.6)) return;
        // v1.8.12 W8 (sleep coherence, probe-named site): the eater can
        // be asleep when the meal is SHARED with them (resolveEat's
        // hungrier path) — the meal still counts, but no FOOD line is
        // written for a sleeper. The chance roll above stays first so
        // the world-RNG draw order is unchanged.
        if (eater.activity == Types.Activity.SLEEP) return;
        sim.log(sim.elapsedMinutes, EventLog.FOOD, eater.id, Phrasing.pick(sim,
                eater.firstName + " ate pork from the pig. Real meat, after days of fruit and fish.",
                eater.firstName + " had a share of the pork, and ate it slowly.",
                "Pork for " + eater.firstName + " tonight — a proper meal, not another handful of fruit."));
    }

    private static void resolveEat(Sim sim, Person p) {
        long now = sim.elapsedMinutes;
        // v1.5 C: shareBias actually decides sharing now — the faction
        // share modifier rides along inside it (a SHARING faction shares
        // more, a SELF_RELIANT one hoards). A person about to eat who
        // sees someone at the same place far hungrier may give them the
        // meal instead. Starving people hoard, however generous they are.
        Person hungrier = null;
        for (Person q : sim.people) {
            if (!q.alive || q.id == p.id || q.ageYears == 0) continue;
            // v1.8.12 (W1, deep gap 3): nobody at sea or missing can be
            // handed a meal in camp.
            if (Escape.isAway(sim, q.id)) continue;
            if (q.location != p.location) continue;
            // v2.0: nobody hands a meal straight back to the person who just gave them theirs.
            if (Phrasing.usedWithin(sim, "meal given " + q.id + " to " + p.id, 360)) continue;
            if (q.body.hunger < p.body.hunger - 15
                    && (hungrier == null || q.body.hunger < hungrier.body.hunger)) hungrier = q;
        }
        // v1.6 customs: a council decision binds sharing — rationing
        // shares a little more freely, a generous camp more, a
        // self-reliant camp less (see Customs.sharingMultiplier).
        if (hungrier != null && sim.rng.chance(Math.min(1.0,
                sim.relationships.shareBias(sim, p, hungrier) * Customs.sharingMultiplier(sim)))) {
            if (sim.island.salvageMealsLeft > 0) {
                sim.island.salvageMealsLeft--;
                hungrier.body.hunger = Body.clamp(hungrier.body.hunger + 50, 0, 100);
                hungrier.lastAteMinute = now;
                shareMealLog(sim, p, hungrier);
                Phrasing.markUsed(sim, now, "meal given " + p.id + " to " + hungrier.id);
                return;
            }
            FoodItem shared = sim.takeMeal(hungrier);
            if (shared != null) {
                hungrier.body.hunger = Body.clamp(hungrier.body.hunger + 40, 0, 100);
                hungrier.lastAteMinute = now;
                shareMealLog(sim, p, hungrier);
                Phrasing.markUsed(sim, now, "meal given " + p.id + " to " + hungrier.id);
                if (shared.kind == Types.FoodKind.MEAT) porkMealLog(sim, hungrier);
                return;
            }
        }
        // Salvage food first (safe, packaged), then camp stores.
        if (sim.island.salvageMealsLeft > 0) {
            sim.island.salvageMealsLeft--;
            p.body.hunger = Body.clamp(p.body.hunger + 50, 0, 100);
            p.body.bloodSugar = Body.clamp(p.body.bloodSugar + 15, 40, 300);
            p.lastAteMinute = now;
            return;
        }
        FoodItem meal = sim.takeMeal(p);
        // v1.5 H19: nothing in the communal stores — eat from the little
        // store set aside for exactly this day.
        if (meal == null) {
            Planning.eatFromPersonalStore(sim, p);
            return;
        }
        // v1.5 M6: eating food that has started to turn can make you
        // sick — and it tastes off, which the log says.
        if (meal.mould >= 0.25) {
            sim.disease.expose(sim, p, Disease.Kind.BAD_FOOD,
                    "food that had started to turn", Spoilage.eatingRisk(meal));
            if (sim.rng.chance(0.3)) {
                sim.log(now, EventLog.FOOD, p.id, p.firstName + " ate some of the stores that tasted off. It was that or nothing.");
            }
        }
        // v1.8.12 W5 (deep gap 14): pork is eaten as pork.
        if (meal.kind == Types.FoodKind.MEAT) porkMealLog(sim, p);
        double nutrition = 40;
        if (meal.kind == Types.FoodKind.FISH_COOKED || meal.kind == Types.FoodKind.MEAT) nutrition = 50;
        if (meal.kind == Types.FoodKind.FRUIT) nutrition = 30;
        // v1.5 H12: damaged intestines absorb only part of every meal.
        nutrition *= Organs.nutritionFactor(p);
        p.body.hunger = Body.clamp(p.body.hunger + nutrition, 0, 100);
        p.body.bloodSugar = Body.clamp(p.body.bloodSugar + 12, 40, 300);
        p.lastAteMinute = now;
        // v1.8.12 W7 (research R4): eating without water costs water —
        // digestion draws fluid.
        Research7.noteMealEaten(sim, p);
        // v1.6 slowsick: the meal feeds the slow ledgers (vitamin C,
        // salt, iodine) and can carry parasites or red-tide poison.
        sim.slowSickness.noteMeal(sim, p, meal);
        if (meal.kind == Types.FoodKind.FISH_RAW && sim.rng.chance(0.02) /* realism: was 0.15 = ~20 bouts a year each */) {
            p.body.addCondition(new BodyCondition(Types.ConditionType.FOOD_POISONING, BodyPart.STOMACH, 40, now,
                    "ate raw fish"));
            sim.log(now, EventLog.HEALTH, p.id, Maturity.var(sim,
                    p.firstName + " is sick after eating raw fish.",
                    p.firstName + " threw up after eating raw fish. \"Never again,\" " + Phrasing.subj(p) + " said, and meant it.",
                    p.firstName + " is doubled over after eating raw fish."));
        }
    }

    private static void resolveDrink(Sim sim, Person p) {
        long now = sim.elapsedMinutes;
        // v1.8.12 (W1, deep gap 4): the drink already landed when the
        // activity started (startActivity) — at resolve time the cup is
        // empty, so do not drink twice. activityElapsed is 0 at the
        // start call and the full stint length here; lastDrankMinute
        // pins the start minute, so a stale value can never skip a real
        // first drink.
        if (p.activityElapsed > 0 && p.lastDrankMinute == now - p.activityElapsed) return;
        double stored = sim.island.storedWaterLitres(now);
        if (stored >= 0.5) {
            // v1.5 M5: stored water remembers where it came from. Boiled
            // and rain water are safe; raw stream water can carry sickness.
            String source = sim.drinkStoredWater(0.5);
            p.body.thirst = Body.clamp(p.body.thirst + 55, 0, 100);
            p.lastDrankMinute = now;
            if ("stream".equals(source)) {
                sim.disease.expose(sim, p, Disease.Kind.BAD_WATER, "stored stream water",
                        sim.water.drinkRisk(WaterModel.Source.STREAM));
            } else if ("standing".equals(source)) {
                sim.disease.expose(sim, p, Disease.Kind.BAD_WATER, "stagnant stored water",
                        sim.water.drinkRisk(WaterModel.Source.STANDING));
            }
            return;
        }
        if (sim.island.salvageWaterLitresLeft >= 0.5) {
            sim.island.salvageWaterLitresLeft -= 0.5;
            p.body.thirst = Body.clamp(p.body.thirst + 55, 0, 100);
            p.lastDrankMinute = now;
            return;
        }
        // The spring, when they know about it: clean water, no risk.
        // v1.5 M5: the spring is safe, the stream after rain is not —
        // the reader can learn which is which.
        if (sim.island.isDiscovered(Types.Place.SPRING) && sim.rng.chance(0.5)) {
            p.body.thirst = Body.clamp(p.body.thirst + 55, 0, 100);
            p.lastDrankMinute = now;
            return;
        }
        // The stream. Boiled over the fire is safe; raw risks sickness,
        // by how the stream is running right now — not a flat dice roll.
        // Some days the streambed runs nearly dry and there is little to drink.
        if (sim.rng.chance(0.12)) {
            p.body.thirst = Body.clamp(p.body.thirst + 12, 0, 100);
            p.lastDrankMinute = now;
            return;
        }
        p.body.thirst = Body.clamp(p.body.thirst + 50, 0, 100);
        p.lastDrankMinute = now;
        // v1.5 H20: only a fire hot enough to boil purifies the water —
        // a lit fire that has burned down to embers does not.
        if (!Fire.boilsWater(sim)) {
            sim.disease.expose(sim, p, Disease.Kind.BAD_WATER, "the stream",
                    sim.water.drinkRisk(WaterModel.Source.STREAM));
        }
    }

    /** Rewrites "the jungle" in a foraging line when the fruit came from somewhere else. */
    private static String groundWords(Types.Place ground, String line) {
        if (ground == Types.Place.JUNGLE) return line;
        String name;
        switch (ground) {
            case DEEP_JUNGLE: name = "the deep jungle"; break;
            case VALLEY: name = "the valley"; break;
            case OLD_SETTLEMENT: name = "the old settlement"; break;
            default: name = "the " + ground.name().toLowerCase().replace('_', ' ');
        }
        return line.replace("the jungle", name);
    }

    /** Seabirds nest for about a hundred days of the year. */
    static boolean eggSeason(Sim sim) {
        int d = Calendar.dayOfYear(sim);
        return d >= 60 && d < 160;
    }

    /** At most three egg trips a day: takes one of three daily slots, or says there is none left. */
    private static boolean eggTripFree(Sim sim) {
        for (String k : new String[]{"egg-trip-1", "egg-trip-2", "egg-trip-3"}) {
            if (!Phrasing.usedWithin(sim, k, Sim.DAY_MINUTES)) { Phrasing.markUsed(sim, k); return true; }
        }
        return false;
    }

    private static void resolveForage(Sim sim, Person p) {
        long now = sim.elapsedMinutes;
        p.location = Types.Place.JUNGLE;
        // v1.5 H14: the jungle floor is rough ground — a fall can happen
        // on any trip out, not just while exploring.
        InjuryEvents.maybeFall(sim, p, Types.Activity.FORAGE);
        double chance = successChance(sim, p, Types.Skill.FORAGING, 0.34, 0); // v1.6 integration: was 0.28 — once the disease spiral was fixed (see Body.overallHealth), 6-8 people survived year 1 and the food economy, balanced for ~5 mouths (~7-12 meals/day in vs ~17 needed for 8), starved whole colonies in year 2 (seed 20261127: all 8 dead of STARVATION in year 2; seed 20261204: all 11 in year 1). +0.06 restores the margin the extra survivors need; the forest/fish/caches/spoilage gates still bind.
        if (p.needsGlasses && !p.hasGlasses) chance -= 0.10;
        boolean ok = sim.rng.chance(chance);
        p.practice(Types.Skill.FORAGING, skillGain(p, Types.Skill.FORAGING, ok), now);
        // v1.7 night/senses: record the attempt by sleep debt, and let a
        // deeply tired forager fumble.
        if (Sim.V17_G5_NIGHT_SENSES) {
            sim.nightSenses.noteWork(sim, p, ok);
            sim.nightSenses.maybeWorkMistake(sim, p);
        }
        ToolWear.wearTool(sim, p, Types.ToolType.BASKET, 0.5); // v1.5 H18: carrying the haul wears the basket
        if (ok && sim.island.isDiscovered(Types.Place.BIRD_ROCKS) && eggSeason(sim)
                && sim.forest.bestGround(sim, p) == null && sim.hourOfDay() >= 9 && sim.hourOfDay() < 17
                && eggTripFree(sim)) {
            // v2.0: no fruit hanging anywhere, but the seabirds are nesting. The rocks are
            // most of a day's walk north, so it is a few people's whole day, not everyone's errand.
            p.location = Types.Place.BIRD_ROCKS;
            int eggs = 3 + (int) (IllnessToll.roll(sim, p, now, 91) * 3.99);
            sim.island.foodStores.add(new FoodItem(Types.FoodKind.MEAT, eggs, now + 3 * 1440));
            InjuryEvents.maybeFall(sim, p, Types.Activity.CLIMB);
            sim.log(now, EventLog.FOOD, p.id, p.firstName + " walked north to the bird rocks, climbed them, and is carrying back eggs — "
                    + eggs + " meal" + (eggs > 1 ? "s" : "") + " worth, carried in a shirt.");
            p.body.energy = Body.clamp(p.body.energy - 10, 0, 100);
            return;
        }
        if (ok) {
            // v1.5 M3/I10: fruit comes off a real tree, and what the
            // forager can carry comes home — the rest stays as a cache
            // in the jungle.
            int found = sim.forest.harvest(sim, p);
            if (found > 0) {
                // v2.0 geography: the forager is wherever the fruit was.
                Types.Place ground = sim.forest.lastHarvestPlace;
                p.location = ground;
                int tripWalk = Geography.walkMinutes(Types.Place.BEACH, ground);
                if (tripWalk > 40) found += sim.forest.harvestMore(sim, ground, tripWalk > 90 ? 3 : 2);
                FoodLocation.stashHaul(sim, p, Types.FoodKind.FRUIT, found, now + 3 * 1440, ground);
                if (sim.rng.chance(0.3)) {
                    sim.log(now, EventLog.FOOD, p.id, groundWords(ground, Phrasing.pick(sim,
                            p.firstName + " found fruit in the jungle and brought back " + found + " meal" + (found > 1 ? "s" : "") + " worth.",
                            p.firstName + " came back from the jungle with " + found + " meal" + (found > 1 ? "s" : "") + " of fruit.",
                            p.firstName + " found a fruiting tree and carried back " + found + " meal" + (found > 1 ? "s" : "") + " worth.",
                            p.firstName + " foraged in the jungle and returned with " + found + " meal" + (found > 1 ? "s" : "") + " of fruit.",
                            p.firstName + " picked fruit until the basket was heavy — " + found + " meal" + (found > 1 ? "s" : "") + " worth.")));
                }
                // v1.5 M3: sometimes a forager plants a seed from a
                // fruit they ate, there in the jungle.
                if (sim.rng.chance(0.10) && sim.dayNumber() >= 6) sim.forest.plantTree(sim, p, Types.Place.JUNGLE);
            }
            if (sim.rng.chance(0.10)) { // herbs along the way
                sim.island.addResource(Types.Resource.HERBS, 1);
            }
        }
        // v1.4 integration: strenuous work failing (or succeeding) is the
        // event Frank's, Kevin's, Daniel's and Tyler's conflicts track.
        // Gated — foraging fails most days at low skill, and the lean
        // would saturate in a week ungated.
        if (sim.rng.chance(0.25)) {
            sim.relationships.noteConflictEvent(sim, p, ok ? "physical-work-done" : "failed-physical-work");
        }
        // Jungle hazards: thorns, insects, the odd snake.
        if (sim.rng.chance(0.03)) {
            BodyPart hand = sim.rng.chance(0.5) ? BodyPart.HAND_LEFT : BodyPart.HAND_RIGHT;
            p.body.damagePart(hand, 8);
            // v1.8.12 W3 (research R6): a jungle cut starts dirty, not
            // sterile — cleanliness 0.5, a little infection load already.
            BodyCondition thornCut = new BodyCondition(Types.ConditionType.CUT, hand, 20, now, "cut on a thorn");
            thornCut.cleanliness = 0.5;
            thornCut.infection = 0.05;
            p.body.addCondition(thornCut);
            String handName = hand == BodyPart.HAND_LEFT ? "left hand" : "right hand";
            sim.log(now, EventLog.HEALTH, p.id, Maturity.var(sim,
                    p.firstName + " cut " + Phrasing.poss(p) + " " + handName + " on a thorn.",
                    p.firstName + " gashed " + Phrasing.poss(p) + " " + handName + " on a thorn. \"Damn it.\"",
                    p.firstName + " cut " + Phrasing.poss(p) + " " + handName + " on a thorn and swore under their breath.",
                    p.firstName + " caught " + Phrasing.poss(p) + " " + handName + " on a thorn and came back bleeding."));
        } else if (sim.rng.chance(0.0002) && sim.island.wildlife(Types.Wildlife.SNAKES) > 5) { // v2.0 realism pass (Pedro 2026-12-09): was 0.01 = most of a bite a year each
            // v1.8.12 W3 (research R6): a snake bite is a dirty puncture.
            BodyCondition snakeBite = new BodyCondition(Types.ConditionType.BITE, BodyPart.FOOT_LEFT, 35, now, "snake bite");
            snakeBite.cleanliness = 0.4;
            snakeBite.infection = 0.1;
            p.body.addCondition(snakeBite);
            sim.log(now, EventLog.HEALTH, p.id, Maturity.var(sim,
                    p.firstName + " was bitten by a snake in the undergrowth.",
                    p.firstName + " was bitten by a snake and screamed. \"Shit — snake!\"",
                    p.firstName + " felt the bite before " + Phrasing.subj(p) + " saw the snake. Two punctures, already swelling."));
        }
        p.body.energy = Body.clamp(p.body.energy - 8, 0, 100);
    }

    /** Which fish stock today's fishing trip works (v2.0 Phase 2a):
     *  the far beach's reef fish once it is discovered (a quarter of
     *  trips), the mangrove's mudfish once it is discovered (a fifth of
     *  the rest), else the beach fish. Staged entry (also used by the
     *  probe). Draws only on the valley stream — the world RNG is
     *  untouched, and the choice is made before the catch roll so the
     *  draw order of resolveFish is unchanged. */
    static Types.Wildlife fishingStock(Sim sim) {
        // v2.0 bigger island: the far beach and the mangrove are hours
        // away now -- a morning's decision, not an afternoon whim.
        boolean early = !sim.isNight() && sim.hourOfDay() < 12;
        if ((sim.island.isDiscovered(Types.Place.FAR_BEACH) || sim.island.isDiscovered(Types.Place.NORTH_REEF))
                && sim.valleyRng.chance(0.25)) {
            if (early && sim.hourOfDay() < 10) return Types.Wildlife.REEF_FISH;
        }
        if (sim.island.isDiscovered(Types.Place.MANGROVE) && sim.valleyRng.chance(0.20)) {
            if (early) return Types.Wildlife.MUDFISH;
        }
        return Types.Wildlife.FISH;
    }

    /** The shore a fish stock is fished from. (v2.0 Phase 2a.) */
    static Types.Place fishingShore(Types.Wildlife stock) {
        switch (stock) {
            case REEF_FISH: return Types.Place.FAR_BEACH;
            case MUDFISH: return Types.Place.MANGROVE;
            default: return Types.Place.BEACH;
        }
    }

    /** Day-tag for 2a log lines (the FoodPreserving pattern — see
     *  Livelihood.dayTag): makes each line unique by construction so
     *  Phrasing.varyIfUsed never draws on aliveRng. */
    private static String dayTag(Sim sim, String text) {
        return text + " (Day " + (sim.dayNumber() + 1) + ")";
    }

    /** v2.0 Phase 2a: tend the Valley farm plots — weed, water, prop
     *  the plants up. The neediest planted plot gets the session. */
    private static void resolveTendFarm(Sim sim, Person p) {
        long now = sim.elapsedMinutes;
        p.location = Types.Place.VALLEY;
        Livelihood.Plot plot = Livelihood.neediestPlot(sim);
        if (plot == null) return;
        sim.livelihood.tendPlot(sim, p, plot);
        p.body.energy = Body.clamp(p.body.energy - 5, 0, 100);
    }

    private static void resolveFish(Sim sim, Person p) {
        long now = sim.elapsedMinutes;
        // v2.0 Phase 2a: the shore is chosen first — the beach fish,
        // the far beach's reef fish, or the mangrove's mudfish — and
        // the fisher goes to that shore. The choice draws only on the
        // valley stream; the catch roll below is untouched.
        // v2.0 realism pass (Pedro 2026-12-09): when the tide is down, people
        // walk the exposed shallows and pick shellfish off the rocks. It is
        // the easiest food on any shore and needs no skill. (Measured before:
        // adults starved every year beside thousands of ungathered shellfish.)
        double tideOut = Tides.shellfishMultiplier(sim);
        double beds = sim.island.resource(Types.Resource.SHELLFISH);
        boolean hungryCamp = sim.island.totalMeals(now) < sim.aliveCount();
        if (!p.shellfishAllergy && beds >= 10 && (tideOut >= 1.0 || (hungryCamp && tideOut >= 0.6 && beds >= 40))) {
            p.location = Types.Place.BEACH;
            int got = (int) Math.max(1, Math.round(2.0 * tideOut)) + (p.skill(Types.Skill.FISHING) > 30 ? 1 : 0);
            got = (int) Math.min(got, beds);
            if (sim.rng.chance(0.9)) {
                sim.island.addResource(Types.Resource.SHELLFISH, -got);
                sim.island.foodStores.add(new FoodItem(Types.FoodKind.SHELLFISH, got, now + 1440));
                p.practice(Types.Skill.FISHING, skillGain(p, Types.Skill.FISHING, true) * 0.3, now);
                if (sim.rng.chance(0.4)) {
                    sim.log(now, EventLog.FOOD, p.id, Phrasing.pick(sim,
                            p.firstName + " walked the shallows at low water and came back with " + got + " meal" + (got > 1 ? "s" : "") + " of shellfish.",
                            p.firstName + " picked shellfish off the rocks while the tide was out — " + got + " meal" + (got > 1 ? "s" : "") + " worth.",
                            p.firstName + " filled a basket with shellfish from the tide pools: " + got + " meal" + (got > 1 ? "s" : "") + "."));
                }
                InjuryEvents.maybeShellfishContact(sim, p);
            }
            p.body.energy = Body.clamp(p.body.energy - 5, 0, 100);
            return;
        }
        Types.Wildlife stock = fishingStock(sim);
        p.location = fishingShore(stock);
        // v2.0: the lagoon is fishable when the open shore is not.
        boolean lagoon = sim.island.isDiscovered(Types.Place.LAGOON) && Ocean.fishingMultiplier(sim) < 0.9;
        if (lagoon) p.location = Types.Place.LAGOON;
        // v2.0 bigger island: the north reef is the richer reef water once it is known.
        boolean northReef = !lagoon && stock == Types.Wildlife.REEF_FISH
                && sim.island.isDiscovered(Types.Place.NORTH_REEF);
        if (northReef) p.location = Types.Place.NORTH_REEF;
        boolean hasLine = sim.hasTool(Types.ToolType.FISHING_LINE);
        // v1.5 I1/I6: the tide and the sea state move the fishing — a
        // turning tide on a calm sea fishes best, a rough sea worst.
        double chance = successChance(sim, p, Types.Skill.FISHING, 0.26, hasLine ? 0.20 : 0) // v1.6 integration: was 0.20 — same food-economy reason as the forage change above (whole colonies starving in year 2 once 6-8 people survived year 1)
                * Tides.fishingMultiplier(sim) * (lagoon ? 0.9 : Ocean.fishingMultiplier(sim))
                // v1.6 knowledge: a lost fishing craft fishes worse.
                * Knowledge.successFactor(sim, p, Knowledge.Craft.FISHING);
        // v1.5 I9: scarce fish are hard to find, and the catch comes
        // out of the real population — when the fish are gone, the
        // lines come back empty even though the old scalar stock says
        // otherwise. (The scalar gate stays: it is the day's tide-and-
        // weather luck, the population is the island's reality.)
        // v2.0 Phase 2a: the scarcity curve reads the stock actually
        // fished, against its own capacity (reef fish 400, mudfish 200).
        double fish = sim.wildlifePopulations.total(stock);
        chance *= 0.3 + 0.7 * Math.min(1, fish / WildlifePopulations.capacity(stock));
        int caught = sim.rng.nextInt(1, 3);
        boolean ok = sim.rng.chance(chance) && sim.island.resource(Types.Resource.FISH) > 5
                && sim.wildlifePopulations.take(sim, stock, caught);
        p.practice(Types.Skill.FISHING, skillGain(p, Types.Skill.FISHING, ok), now);
        // v1.7 night/senses: record the attempt by sleep debt, and let a
        // deeply tired fisher fumble.
        if (Sim.V17_G5_NIGHT_SENSES) {
            sim.nightSenses.noteWork(sim, p, ok);
            sim.nightSenses.maybeWorkMistake(sim, p);
        }
        ToolWear.wearTool(sim, p, Types.ToolType.FISHING_LINE, 1); // v1.5 H18: casting and hauling wear the line
        if (ok) {
            sim.island.addResource(Types.Resource.FISH, -caught * 2);
            sim.island.foodStores.add(new FoodItem(Types.FoodKind.FISH_RAW, caught, now + 1440));
            if (sim.rng.chance(0.4)) {
                if (lagoon) {
                    sim.log(now, EventLog.FOOD, p.id, p.firstName + " fished the lagoon while the sea was rough outside the reef, and brought back "
                            + (caught == 1 ? "a fish" : caught + " fish") + ".");
                } else if (stock == Types.Wildlife.FISH) {
                    // v1.6.2 uniqueness: size language stays honest — the
                    // sim does not model fish size, so no "big fish" is ever
                    // claimed here; the picture mapping relies on that.
                    sim.log(now, EventLog.FOOD, p.id, Phrasing.pick(sim,
                            p.firstName + " caught " + (caught == 1 ? "a fish" : caught + " fish") + ".",
                            p.firstName + " brought back " + (caught == 1 ? "a fish" : caught + " fish") + " from the shallows.",
                            p.firstName + " came back from fishing with " + (caught == 1 ? "a fish" : caught + " fish") + ".",
                            p.firstName + " landed " + (caught == 1 ? "a fish" : caught + " fish") + ".",
                            p.firstName + " hauled in " + (caught == 1 ? "a fish" : caught + " fish") + " from the sea."));
                } else {
                    // v2.0 Phase 2a: the new-stock catch line. Day-tagged
                    // with the catch in it, picked on the valley stream,
                    // so varyIfUsed never draws on aliveRng.
                    String stockName = stock == Types.Wildlife.REEF_FISH ? "reef fish" : "mudfish";
                    String shoreName = stock == Types.Wildlife.REEF_FISH ? (northReef ? "the north reef" : "the far beach") : "the mangrove lagoon";
                    sim.log(now, EventLog.FOOD, p.id, dayTag(sim, Phrasing.pick(sim,
                            p.firstName + " caught " + caught + " " + stockName + " at " + shoreName + ".",
                            p.firstName + " came back from " + shoreName + " with " + caught + " " + stockName + ".",
                            p.firstName + " fished " + shoreName + " and landed " + caught + " " + stockName + ".")));
                }
            }
        }
        // v1.4 integration: see resolveForage — same gated work event.
        if (sim.rng.chance(0.25)) {
            sim.relationships.noteConflictEvent(sim, p, ok ? "physical-work-done" : "failed-physical-work");
        }
        if (sim.rng.chance(0.01)) { // wading too deep, or a wave
            // v1.8.12 W3 (research R6): a reef cut in seawater starts
            // dirty and already carrying seawater microbes.
            BodyCondition reefCut = new BodyCondition(Types.ConditionType.BITE, BodyPart.FOOT_RIGHT, 15, now, "stepped on something sharp");
            reefCut.cleanliness = 0.3;
            reefCut.infection = 0.15;
            p.body.addCondition(reefCut);
            sim.log(now, EventLog.HEALTH, p.id, p.firstName + " stepped on something sharp in the shallows.");
        }
        // v1.5 H14: shellfish in the shallows (food for the group — and
        // the danger for Sophie), and rough water that can sweep someone in.
        InjuryEvents.maybeShellfishGather(sim, p, ok);
        InjuryEvents.maybeShellfishContact(sim, p);
        InjuryEvents.maybeDrowning(sim, p);
        p.body.energy = Body.clamp(p.body.energy - 8, 0, 100);
    }

    private static void resolveCollectWater(Sim sim, Person p) {
        p.location = Types.Place.STREAM;
        // The streambed is not always kind: dry days, muddy water, nothing
        // to carry it in. A failed trip still brings back a mouthful.
        // v1.5 I4/M5: the stream has a real flow now — a low stream yields
        // less, and the water carries the stream's quality with it.
        // v2.0 geography: when the stream runs low, people who know of the
        // spring or the falls walk there instead -- further, but it never fails.
        String waterFrom = "stream";
        double sourceChance = sim.water.collectChance(sim);
        if (sourceChance < 1.0 && !sim.isNight()) {
            if (sim.island.isDiscovered(Types.Place.SPRING)) {
                p.location = Types.Place.SPRING; sourceChance = 0.95; waterFrom = "spring";
            } else if (sim.island.isDiscovered(Types.Place.FALLS)) {
                p.location = Types.Place.FALLS; sourceChance = 0.95; waterFrom = "falls";
            }
        }
        double chance = successChance(sim, p, Types.Skill.WATER_FINDING, 0.65, 0)
                * sourceChance;
        boolean ok = sim.rng.chance(chance);
        p.practice(Types.Skill.WATER_FINDING, skillGain(p, Types.Skill.WATER_FINDING, ok), sim.elapsedMinutes);
        ToolWear.wearTool(sim, p, Types.ToolType.BASKET, 0.5); // v1.5 H18: hauling water wears the basket
        FoodItem water = new FoodItem(Types.FoodKind.SALVAGE_WATER, 0, Long.MAX_VALUE);
        water.litres = ok ? ("stream".equals(waterFrom) ? sim.water.collectYield(sim) : 2.0) : 0.5;
        water.source = waterFrom;
        sim.island.foodStores.add(water);
        // v1.4 integration: a failed water trip is strenuous work failing.
        if (!ok && sim.rng.chance(0.25)) {
            sim.relationships.noteConflictEvent(sim, p, "failed-physical-work");
        }
        p.body.energy = Body.clamp(p.body.energy - 5, 0, 100);
    }

    private static void resolveFirewood(Sim sim, Person p) {
        p.location = Types.Place.JUNGLE;
        p.practice(Types.Skill.FORAGING, skillGain(p, Types.Skill.FORAGING, true) * 0.5, sim.elapsedMinutes);
        // v1.5 M3/L2: firewood comes from the forest — fallen wood
        // first, then a cut tree. Cut too much and there is nothing left.
        double got = sim.forest.gatherFirewood(sim, p);
        if (got > 0) p.location = sim.forest.lastWoodPlace; // v2.0 geography
        if (got > 0 && sim.island.fireLit) {
            sim.island.fireFuel = Body.clamp(sim.island.fireFuel + got * 1.5, 0, 100);
        }
        p.body.energy = Body.clamp(p.body.energy - 6, 0, 100);
    }

    private static void resolveMakeFire(Sim sim, Person p) {
        long now = sim.elapsedMinutes;
        // v2.0: somebody else got it lit while this person was still trying. Nothing more to do.
        if (sim.island.fireLit) return;
        double chance = successChance(sim, p, Types.Skill.FIRE_MAKING, 0.12,
                sim.hasTool(Types.ToolType.TORCH) ? 0.10 : 0)
                // v1.6 knowledge: a lost fire-making craft lights worse.
                * Knowledge.successFactor(sim, p, Knowledge.Craft.FIRE_MAKING);
        if (sim.island.rainMmPerHour > 1) chance -= 0.05;
        // v2.0 realism: a fire that burned down overnight leaves embers under
        // the ash for most of a day; blowing them up is easy next to a cold start.
        if (Realism.hasEmbers(sim)) chance += 0.55;
        boolean ok = sim.rng.chance(chance);
        p.practice(Types.Skill.FIRE_MAKING, skillGain(p, Types.Skill.FIRE_MAKING, ok), now);
        ToolWear.wearTool(sim, p, Types.ToolType.TORCH, 0.5); // v1.5 H18: a torch burns down a little each lighting
        if (ok) {
            sim.island.fireLit = true;
            sim.island.fireFuel = 40;
            sim.island.fireIntensity = 70;
            if (!sim.island.hasFirePit()) {
                sim.island.structures.add(new Structure(Types.StructureType.FIRE_PIT, Types.Place.BEACH, now, "a ring of stones with a fire in it"));
            }
            // v1.7 fire-picture match: the FIRST fire ever lit is a
            // group moment (everyone gathers round — that is what the
            // "First fire" picture shows). Every later lighting is a
            // relight, and says so ("again") so the picture mapper can
            // tell them apart. Every variant keeps "got a fire going"
            // — Thoughts keys its success thought off that phrase — and
            // every first-fire variant keeps "first fire" and "everyone
            // gathered", every relight variant keeps "again", because
            // the mapper and the probe both read those exact phrases.
            boolean firstFire = sim.island.firstFireMinute < 0;
            if (firstFire) sim.island.firstFireMinute = now;
            sim.log(now, EventLog.FIRE, p.id, firstFire ? Phrasing.pick(sim,
                    p.firstName + " got a fire going — the first fire on this island — and everyone gathered round.",
                    p.firstName + " got a fire going, the first fire, and everyone gathered to watch it catch.",
                    p.firstName + " got a fire going — the first fire — and everyone gathered round, nobody doing anything but looking at it.")
                    : Phrasing.pick(sim,
                    p.firstName + " got a fire going again.",
                    p.firstName + " got a fire going again, after a long try.",
                    p.firstName + " got a fire going again with the bow drill, hands shaking from the effort.",
                    p.firstName + " got a fire going again. The smoke rose straight up into the evening.",
                    p.firstName + " got a fire going again before dark, just in time."));
            for (Person q : sim.people) {
                if (q.alive && q.id != p.id) {
                    q.mind.hope = Mind.clamp(q.mind.hope + 5);
                    q.mind.morale = Mind.clamp(q.mind.morale + 5);
                }
            }
        } else if (sim.rng.chance(0.25)) {
            sim.log(now, EventLog.FIRE, p.id, Maturity.var(sim,
                    p.firstName + " tried to make a fire and got nothing but smoke.",
                    p.firstName + " tried to make a fire and got nothing but smoke. \"God damn it,\" " + Phrasing.subj(p) + " muttered, blowing on the embers.",
                    p.firstName + " tried to make a fire. The wood was damp and the spark died, again.",
                    p.firstName + " tried to make a fire and ended up with smoke in " + Phrasing.poss(p) + " eyes and nothing to show for it.",
                    p.firstName + " tried to make a fire and got a handful of smoke for the trouble.",
                    p.firstName + " worked at the bow drill until " + Phrasing.poss(p) + " arms gave out. No fire.",
                    p.firstName + " tried to make a fire, but the tinder was damp and the spark never caught."));
        }
        // v1.4 integration: making (or failing to make) fire is a plain
        // success/failure event for the conflicts that track it.
        if (sim.rng.chance(0.25)) {
            sim.relationships.noteConflictEvent(sim, p, ok ? "success" : "failure");
        }
        // v1.5 H14: hands near the fire can get burned.
        InjuryEvents.maybeBurn(sim, p, Types.Activity.MAKE_FIRE);
        p.body.energy = Body.clamp(p.body.energy - 6, 0, 100);
    }

    private static void resolveTendFire(Sim sim, Person p) {
        if (!sim.island.fireLit) return;
        double wood = sim.island.resource(Types.Resource.FIREWOOD);
        double used = Math.min(5, wood);
        sim.island.addResource(Types.Resource.FIREWOOD, -used);
        sim.island.fireFuel = Body.clamp(sim.island.fireFuel + used * 3, 0, 100);
        // v1.5 H21: tending in the rain is half as effective — wet wood
        // does not catch the way dry wood does.
        double tendGain = sim.island.rainMmPerHour > 1 ? 5 : 10;
        sim.island.fireIntensity = Body.clamp(sim.island.fireIntensity + tendGain, 0, 100);
        p.body.warmth = Body.clamp(p.body.warmth + 15, 0, 100);
        p.body.comfort = Body.clamp(p.body.comfort + 5, 0, 100);
        // v1.5 H14: hands near the fire can get burned.
        InjuryEvents.maybeBurn(sim, p, Types.Activity.TEND_FIRE);
    }

    private static void resolveBuildShelter(Sim sim, Person p) {
        long now = sim.elapsedMinutes;
        double chance = successChance(sim, p, Types.Skill.SHELTER_BUILDING, 0.35, 0)
                // v1.6 knowledge: a lost building craft builds worse.
                * Knowledge.successFactor(sim, p, Knowledge.Craft.BUILDING);
        boolean ok = sim.rng.chance(chance);
        p.practice(Types.Skill.SHELTER_BUILDING, skillGain(p, Types.Skill.SHELTER_BUILDING, ok), now);
        if (!ok) {
            sim.log(now, EventLog.SHELTER, p.id, Phrasing.pick(sim,
                    p.firstName + " worked on a shelter, but it is still not standing right.",
                    p.firstName + " worked on the shelter, but the walls still lean and the roof still sags.",
                    p.firstName + " put more work into the shelter. It is closer, but it is not right yet.",
                    p.firstName + " wrestled with the shelter all afternoon. It still will not stand straight.",
                    p.firstName + " worked on a shelter that keeps fighting back. Still not standing right."));
            // v1.4 integration: strenuous work failing (gated, as in forage).
            if (sim.rng.chance(0.25)) sim.relationships.noteConflictEvent(sim, p, "failed-physical-work");
            return;
        }
        boolean hasLeanTo = false;
        for (Structure s : sim.island.structures) if (s.type == Types.StructureType.LEAN_TO) hasLeanTo = true;
        if (!hasLeanTo) {
            Structure leanTo = new Structure(Types.StructureType.LEAN_TO, Types.Place.BEACH, now, "a lean-to of branches and leaves");
            leanTo.ownerId = p.id; // v1.6 customs: who built it owns it
            sim.island.structures.add(leanTo);
            sim.log(now, EventLog.SHELTER, p.id, Phrasing.pick(sim,
                    p.firstName + " finished a lean-to. It is rough, but it keeps the rain off.",
                    p.firstName + " finished the lean-to — branches and leaves, rough, but dry underneath.",
                    p.firstName + " got the lean-to standing. Rough work, but it keeps the rain off.",
                    p.firstName + " finished a lean-to to sleep under. It is not much, but it is a roof."));
        } else {
            Structure shelter = new Structure(Types.StructureType.SHELTER, Types.Place.BEACH, now, "a shelter of woven branches with a thatched roof");
            shelter.ownerId = p.id; // v1.6 customs: who built it owns it
            int already = 0;
            for (Structure s0 : sim.island.structures) if (s0.type == Types.StructureType.SHELTER) already++;
            sim.island.structures.add(shelter);
            // v2.0: the second and third are "another", not "a proper shelter at last" twice in a minute.
            if (already > 0) {
                sim.log(now, EventLog.SHELTER, p.id, Phrasing.pick(sim,
                        p.firstName + " finished another shelter. More of the camp can sleep dry now.",
                        p.firstName + " got another shelter up beside the first.",
                        p.firstName + " finished a shelter of " + Phrasing.poss(p) + " own, a few steps from the others."));
            } else
            sim.log(now, EventLog.SHELTER, p.id, Phrasing.pick(sim,
                    p.firstName + " finished a proper shelter.",
                    p.firstName + " finished a proper shelter, woven branches and a thatched roof.",
                    p.firstName + " finished the shelter — a real roof, real walls, a dry place to sleep.",
                    p.firstName + " raised a proper shelter at last. It stands straight and keeps the rain out."));
        }
        for (Person q : sim.people) {
            if (q.alive) q.body.shelter = Body.clamp(q.body.shelter + 20, 0, 100);
        }
        // v1.5 H18: lashing a shelter together wears the rope.
        ToolWear.wearTool(sim, p, Types.ToolType.ROPE, 1);
        // v1.4 integration: a finished shelter is physical work done (gated).
        if (sim.rng.chance(0.25)) sim.relationships.noteConflictEvent(sim, p, "physical-work-done");
        p.body.energy = Body.clamp(p.body.energy - 15, 0, 100);
    }

    // v1.5 H22: rig a rain collector from leaves and bark, so the next
    // rain fills the stores instead of running off into the sand.
    private static void resolveBuildCollector(Sim sim, Person p) {
        long now = sim.elapsedMinutes;
        if (sim.water.hasCollector(sim)) return;
        double chance = successChance(sim, p, Types.Skill.SHELTER_BUILDING, 0.4, 0);
        boolean ok = sim.rng.chance(chance);
        p.practice(Types.Skill.SHELTER_BUILDING, skillGain(p, Types.Skill.SHELTER_BUILDING, ok), now);
        if (!ok) {
            // v1.6.2 uniqueness: the second proof line — one fixed
            // template, fired twice in two hours with only the name
            // swapped. Eight distinct wordings now, picked on aliveRng.
            sim.log(now, EventLog.WATER, p.id, Phrasing.pick(sim,
                    p.firstName + " tried to rig a rain collector, but it kept falling apart.",
                    p.firstName + " tried to rig a rain collector from leaves and bark, but the lashings kept slipping.",
                    p.firstName + " tried to set up a rain collector. It fell apart twice before " + Phrasing.subj(p) + " gave up for now.",
                    p.firstName + " tried to rig a collector, but the leaves would not hold the shape.",
                    p.firstName + " worked on a rain collector for an hour and ended up with a pile of wet leaves.",
                    p.firstName + " tried to make the collector stand, but it leaned, sagged, and came down.",
                    p.firstName + " tried to rig a rain collector out of bark and fibre. It held for a minute, then fell apart.",
                    p.firstName + " tried a rain collector and got nowhere — the frame would not stay up."));
            return;
        }
        sim.island.structures.add(new Structure(Types.StructureType.WATER_COLLECTOR, Types.Place.BEACH, now,
                "a rain collector of leaves and bark"));
        sim.log(now, EventLog.WATER, p.id, Phrasing.pick(sim,
                p.firstName + " rigged a rain collector from leaves and bark. The next rain will fill it.",
                p.firstName + " rigged a rain collector — leaves funnelled into a shell, ready for the next rain.",
                p.firstName + " got the rain collector standing at last. The next rain will fill it.",
                p.firstName + " finished the rain collector. Leaves and bark, lashed tight, waiting for rain.",
                p.firstName + " rigged a collector from leaves and bark. Rain, whenever it comes, will not run off into the sand now."));
        p.body.energy = Body.clamp(p.body.energy - 6, 0, 100);
    }

    // v1.5 H5: dig the latrine pit.
    private static void resolveDigLatrine(Sim sim, Person p) {
        if (sim.sanitation.hasLatrine) return;
        p.practice(Types.Skill.SHELTER_BUILDING, skillGain(p, Types.Skill.SHELTER_BUILDING, true) * 0.5, sim.elapsedMinutes);
        sim.sanitation.digLatrine(sim, p);
        p.body.energy = Body.clamp(p.body.energy - 6, 0, 100);
    }

    // v1.5 I11: fill a salt tray with seawater and let the sun do the
    // work. Salt is for rubbing into dried food so it keeps for weeks.
    private static void resolveMakeSalt(Sim sim, Person p) {
        p.location = Types.Place.BEACH;
        sim.salt.startTray(sim, p);
        p.body.energy = Body.clamp(p.body.energy - 3, 0, 100);
    }

    // v1.5 M3: plant a tree from a fruit seed, near camp. It will be
    // years before it bears — planting is for the future, not lunch.
    private static void resolvePlantTree(Sim sim, Person p) {
        p.location = Types.Place.JUNGLE;
        boolean planted = sim.forest.plantTree(sim, p, Types.Place.JUNGLE);
        if (planted) {
            p.practice(Types.Skill.PLANT_KNOWLEDGE, skillGain(p, Types.Skill.PLANT_KNOWLEDGE, true), sim.elapsedMinutes);
        }
        p.body.energy = Body.clamp(p.body.energy - 4, 0, 100);
    }

    /** Is there fresh food in the camp store worth drying? (v1.5 I11.) */
    private static boolean hasDryableFood(Sim sim) {
        for (FoodItem f : sim.island.foodStores) {
            if ((f.kind == Types.FoodKind.FISH_RAW || f.kind == Types.FoodKind.FRUIT
                    || f.kind == Types.FoodKind.MEAT)
                    && !f.dried && f.meals > 0 && !f.isSpoiled(sim.elapsedMinutes)
                    && f.place == Types.Place.BEACH) return true;
        }
        return false;
    }

    // v1.5 H6: washing in the stream, by choice. Cleans up, teaches
    // swimming a little — and if the stream is running foul, washing in
    // it can carry sickness in, just like drinking it.
    private static void resolveSwim(Sim sim, Person p) {
        long now = sim.elapsedMinutes;
        p.location = Types.Place.STREAM;
        p.body.hygiene = Body.clamp(p.body.hygiene + 30, 0, 100);
        // v1.5 H17: swimming is learned by swimming (3-arg form records
        // when, for the disuse decay). v1.5 H4: the wash rinses clothes.
        p.practice(Types.Skill.SWIMMING, skillGain(p, Types.Skill.SWIMMING, true), now);
        Clothing.washOnSwim(sim, p);
        // v1.5 H6: washes are infrequent enough that each one earns its line.
        sim.log(now, EventLog.HEALTH, p.id, Phrasing.pick(sim,
                p.firstName + " washed in the stream and came back feeling human again.",
                p.firstName + " washed in the cold stream and came back shivering, but clean.",
                p.firstName + " bathed in the stream and came back feeling like a person again.",
                p.firstName + " scrubbed off days of sweat in the stream. Clean, at last.",
                p.firstName + " washed in the stream until the dirt was gone, and came back lighter for it.",
                p.firstName + " took a long wash in the stream and came back smelling like water instead of smoke."));
        if (sim.water.quality[WaterModel.Source.STREAM.ordinal()] < 40) {
            sim.disease.expose(sim, p, Disease.Kind.BAD_WATER, "washing in the dirty stream", 0.08);
        }
        p.body.energy = Body.clamp(p.body.energy - 3, 0, 100);
    }

    private static void resolveCook(Sim sim, Person p) {
        long now = sim.elapsedMinutes;
        if (!sim.island.fireLit) return;
        // v1.5 H20: a roaring fire and a dying ember do not cook alike.
        // Embers cook nothing; a low fire cooks half the catch.
        double power = Fire.cookingPower(sim);
        if (power < Fire.COOK_MIN) {
            p.practice(Types.Skill.COOKING, skillGain(p, Types.Skill.COOKING, false), now);
            if (sim.rng.chance(0.5)) {
                sim.log(now, EventLog.FOOD, p.id, Phrasing.pick(sim,
                        p.firstName + " held the fish over the fire, but it is only embers — nothing cooks on it.",
                        p.firstName + " held the fish over the embers, but there is no heat left to cook with.",
                        p.firstName + " tried to cook over embers and gave up. The fire needs feeding first.",
                        p.firstName + " held fish over a dying fire. Embers, not flames — nothing cooked."));
            }
            return;
        }
        int cooked = 0;
        int toCook = 0;
        for (FoodItem f : sim.island.foodStores) {
            if (f.kind == Types.FoodKind.FISH_RAW && f.meals > 0 && !f.isSpoiled(now)) {
                toCook += (int) f.meals;
            }
        }
        int cookLimit = power < Fire.COOK_HALF_BELOW ? (toCook + 1) / 2 : toCook;
        // Iterate a copy: splitting a store entry adds a new one to the list.
        for (FoodItem f : new java.util.ArrayList<>(sim.island.foodStores)) {
            if (cooked >= cookLimit) break;
            if (f.kind == Types.FoodKind.FISH_RAW && f.meals > 0 && !f.isSpoiled(now)) {
                int take = (int) Math.min(f.meals, cookLimit - cooked);
                // Cooked fish keeps longer; the rest stays raw.
                // (Splitting one store entry: cook `take` meals of it.)
                if (take >= f.meals) {
                    f.kind = Types.FoodKind.FISH_COOKED;
                    f.expiryMinute = now + 2 * 1440;
                    cooked += (int) f.meals;
                } else {
                    f.meals -= take;
                    sim.island.foodStores.add(new FoodItem(Types.FoodKind.FISH_COOKED, take, now + 2 * 1440));
                    cooked += take;
                }
            }
        }
        p.practice(Types.Skill.COOKING, skillGain(p, Types.Skill.COOKING, cooked > 0), now);
        // v1.5 I11: PRESERVING grows only from drying and salting real
        // food (SaltAndPreserving.dryFood) — cooking teaches cooking,
        // not preserving. The interim wire from cooking is retired here.
        if (cooked > 0 && sim.rng.chance(0.4)) {
            sim.log(now, EventLog.FOOD, p.id, Phrasing.pick(sim,
                    p.firstName + " cooked fish over the fire.",
                    p.firstName + " grilled fish over the fire until the skin crisped.",
                    p.firstName + " cooked the catch over the fire. It smells like dinner.",
                    p.firstName + " put fish on the fire and watched it cook, turning it with a stick.",
                    p.firstName + " cooked fish over the flames and shared it out while it was still hot."));
        }
        // v1.5 M5: boiling is a real process now, not just "fire is lit".
        // Stored raw water becomes safe boiled water, up to 4 litres a
        // cooking session, and the log says so.
        double toBoil = 4;
        double boiledLitres = 0;
        for (FoodItem f : new ArrayList<>(sim.island.foodStores)) {
            if (toBoil <= 0) break;
            if (f.kind != Types.FoodKind.SALVAGE_WATER || f.boiled || f.litres <= 0) continue;
            if (f.litres <= toBoil) {
                f.boiled = true;
                boiledLitres += f.litres;
                toBoil -= f.litres;
            } else {
                FoodItem boiled = new FoodItem(Types.FoodKind.SALVAGE_WATER, 0, Long.MAX_VALUE);
                boiled.litres = toBoil;
                boiled.source = f.source;
                boiled.boiled = true;
                f.litres -= toBoil;
                boiledLitres += toBoil;
                toBoil = 0;
                sim.island.foodStores.add(boiled);
            }
        }
        if (boiledLitres > 0 && sim.rng.chance(0.5)) {
            sim.log(now, EventLog.WATER, p.id,
                    Phrasing.pick(sim,
                            p.firstName + " boiled water over the fire. It is safe to drink now.",
                            p.firstName + " boiled a pot of water over the fire until it was safe.",
                            p.firstName + " got water boiling over the fire. Safe to drink, at last.",
                            p.firstName + " boiled water over the flames and set it aside to cool."));
        }
        // v1.5 H14: handling shellfish while cooking is how Sophie's
        // allergy can reach her — the EpiPen is the only answer.
        InjuryEvents.maybeShellfishExposure(sim, p);
    }

    private static void resolveExplore(Sim sim, Person p) {
        long now = sim.elapsedMinutes;
        // v1.8.10: exploring is out on the rough ground (jungle), so a
        // fall's "nearby" helper is someone in the jungle with them.
        // The location is restored right after the fall check — the
        // explorer is carried back to camp, and the jungle must not
        // leak into later ticks (safety, comfort, who is "nearby").
        Types.Place wasExploring = p.location;
        p.location = Types.Place.JUNGLE;
        p.practice(Types.Skill.CLIMBING, skillGain(p, Types.Skill.CLIMBING, true) * 0.5, now);
        // v1.5 H14: rough ground is where falls happen — a sprain, or a break.
        InjuryEvents.maybeFall(sim, p, Types.Activity.EXPLORE);
        p.location = wasExploring;
        List<Types.Place> hidden = new ArrayList<>();
        for (Types.Place place : Types.Place.values()) {
            if (!sim.island.isDiscovered(place) && Geography.reachable(sim, place)) hidden.add(place);
        }
        if (hidden.isEmpty()) return;
        if (sim.rng.chance(0.45)) {
            // v2.0 geography: the island is found from the camp outward --
            // only the three nearest unknown places are within reach of a
            // day's exploring, far ones take luck and an early start, and
            // nobody discovers anything in the dark.
            final Types.Place from = Types.Place.BEACH;
            java.util.Collections.sort(hidden, new java.util.Comparator<Types.Place>() {
                @Override public int compare(Types.Place x, Types.Place y) {
                    return Geography.walkMinutes(from, x) - Geography.walkMinutes(from, y);
                }
            });
            Types.Place found = hidden.get(Math.min(2, sim.rng.nextInt(hidden.size())));
            int walk = Geography.walkMinutes(from, found);
            if (sim.isNight()) return;
            if (walk > 90 && sim.hourOfDay() >= 14) return;
            // On the bigger island the far corners take an early start and luck.
            if (walk > 180 && sim.hourOfDay() >= 11) return;
            double reach = walk > 300 ? 0.025 : walk > 180 ? 0.05 : walk > 120 ? 0.10 : walk > 90 ? 0.2 : walk > 60 ? 0.4 : 1.0;
            // v2.0: someone has stood on the high peak and seen the whole
            // island laid out. What is left to find, they know where to look for.
            if (sim.island.isDiscovered(Types.Place.HIGH_PEAK)) reach = Math.min(1.0, reach * 3);
            if (IllnessToll.roll(sim, p, now, 97) >= reach) return;
            p.location = found;
            sim.island.discovered[found.ordinal()] = true;
            sim.island.discoveredMinute[found.ordinal()] = now;
            sim.log(now, EventLog.DISCOVERY, p.id, p.firstName + " found " + describePlace(found) + "."
                    + (found == Types.Place.HIGH_PEAK ? " From the top the whole island lay open below: every shore, "
                    + "and the corners nobody has walked to yet." : ""));
            for (Person q : sim.people) {
                if (q.alive) q.mind.remember("The day " + p.firstName + " found " + describePlace(found) + ".");
            }
        }
        p.body.energy = Body.clamp(p.body.energy - 10, 0, 100);
    }

    static String describePlace(Types.Place place) {
        switch (place) {
            case SPRING: return "a fresh spring bubbling out of the rock";
            case CAVE: return "a dry cave in the hillside";
            case HILLTOP: return "a hilltop with a view of the whole island";
            case CLIFFS: return "steep cliffs on the far side of the island";
            case COVE: return "a hidden cove, sheltered and quiet";
            case CRATER: return "a crater of black obsidian rock, the volcano's heart";
            case FAR_BEACH: return "a second beach on the far side, where turtles nest";
            case MANGROVE: return "a brackish lagoon of reeds and still water";
            case VALLEY: return "a valley of terraced slopes, good ground for growing";
            case OLD_SETTLEMENT: return "a ruined village, older than the wreck";
            case FALLS: return "a waterfall, and the upper stream above it";
            case SIGNAL_POINT: return "a far headland, high enough to watch for ships";
            case DEEP_JUNGLE: return "the deep jungle, the forest's heart";
            case LAGOON: return "a lagoon behind the reef, flat calm even when the sea is not";
            case BIRD_ROCKS: return "the bird rocks on the north shore, white with nesting seabirds";
            case BAMBOO_GROVE: return "a grove of bamboo, thick as a wrist and taller than the wreck's mast";
            case IRONWOOD_STAND: return "a stand of old ironwood, timber too hard to cut green";
            case SWAMP: return "a swamp in the western lowlands, black water and clouds of mosquitoes";
            case LAKE: return "a lake in the hills, fresh and still, with fish rising";
            case HIGH_PEAK: return "the island's highest peak, above the crater rim";
            case NORTH_REEF: return "a wide reef on the north shore, dry at low tide and thick with fish";
            case SEA_CAVES: return "sea caves under the eastern cliffs, open only when the tide is out";
            case ISLET: return "an islet off the west coast, reached across the shallows on a flat calm day";
            default: return "a new part of the island";
        }
    }

    private static void resolveHunt(Sim sim, Person p) {
        long now = sim.elapsedMinutes;
        // v1.8.12 W5 (deep gap 14): a stage-2+ pregnancy bars the pig
        // hunt — startActivity already turns a third-trimester hunter
        // back, but a hunt started at stage 1 can cross into stage 2
        // mid-hunt. She turns back at the jungle edge: no pig, no
        // charge, no injury — and the log says why.
        if (isThirdTrimester(p)) {
            sim.log(now, EventLog.FOOD, p.id, Phrasing.pick(sim,
                    p.firstName + " set out after a pig, then thought better of it — too far along to chase anything with tusks.",
                    p.firstName + " turned back from the hunt. The pig could wait; the baby could not.",
                    p.firstName + " went as far as the jungle edge and came back. Hunting pigs is past " + Phrasing.obj(p) + " at this stage."));
            p.body.energy = Body.clamp(p.body.energy - 5, 0, 100);
            return;
        }
        // v1.8.10: the hunt runs through the jungle (see resolveExplore).
        Types.Place wasHunting = p.location;
        p.location = Types.Place.JUNGLE;
        boolean hasSpear = sim.hasTool(Types.ToolType.WOODEN_SPEAR);
        // v1.5 H14: chasing a pig over rough ground is where falls happen.
        InjuryEvents.maybeFall(sim, p, Types.Activity.HUNT);
        double chance = successChance(sim, p, Types.Skill.HUNTING, 0.10, hasSpear ? 0.20 : 0);
        // v1.8.12 W5 (deep gap 14): a wild pig is a 100+ kg tusked
        // animal — going after one with bare hands is near-hopeless,
        // not a 10% outing.
        if (!hasSpear) chance *= 0.3;
        // v1.5 I9: scarce pigs are hard to find — success falls with
        // abundance, so the last pigs are rarely found at all.
        double pigs = sim.wildlifePopulations.total(Types.Wildlife.PIGS);
        chance *= 0.5 + 0.5 * Math.min(1, pigs / 12.0);
        // v1.5 I9: the hunt takes a real pig from a structured
        // population — and never the last breeding pair. Wipe out the
        // pigs and there are no more pigs.
        boolean ok = sim.rng.chance(chance) && sim.wildlifePopulations.take(sim, Types.Wildlife.PIGS, 1);
        p.practice(Types.Skill.HUNTING, skillGain(p, Types.Skill.HUNTING, ok), now);
        // v1.7 night/senses: record the attempt by sleep debt, and let a
        // deeply tired hunter fumble.
        if (Sim.V17_G5_NIGHT_SENSES) {
            sim.nightSenses.noteWork(sim, p, ok);
            sim.nightSenses.maybeWorkMistake(sim, p);
        }
        ToolWear.wearTool(sim, p, Types.ToolType.WOODEN_SPEAR, 2); // v1.5 H18: thrusting and throwing wear the spear
        if (ok) {
            // v1.5 I9/I10: the hunter drags the whole pig back to camp —
            // meat is the camp's prize, not a haul to split with the
            // jungle. (An earlier cut cached 2 of the 6 meals where the
            // pig fell; they spoiled uneaten and starved the camp.)
            FoodItem meat = new FoodItem(Types.FoodKind.MEAT, 6, now + 2 * 1440);
            meat.place = Types.Place.BEACH;
            sim.island.foodStores.add(meat);
            sim.log(now, EventLog.FOOD, p.id, Phrasing.pick(sim,
                    p.firstName + " caught a wild pig. There will be meat tonight.",
                    p.firstName + " brought down a wild pig. Meat tonight, for everyone.",
                    p.firstName + " caught a pig in the jungle. There will be meat tonight.",
                    p.firstName + " came back from hunting with a wild pig. Meat tonight."));
            // v1.8.12 W5 (deep gap 14): the pig is butchered, not just
            // announced — the meat enters the store as named pork, and
            // resolveEat logs it as pork when it is actually eaten.
            sim.log(now, EventLog.FOOD, p.id, Phrasing.pick(sim,
                    p.firstName + " butchered the pig on the beach, and the meat went into the camp store — six meals of pork.",
                    p.firstName + " dressed the pig and hung the meat to cool. Six meals of pork in the store.",
                    "The pig was butchered where it fell and carried back in joints — six meals of pork for the camp store."));
        } else {
            // v1.8.12 W5 (deep gap 14): a lone hunter without a spear is
            // the one the pig charges — four times the injury odds, and
            // sometimes the log says plainly what went wrong.
            if (!hasSpear && sim.rng.chance(0.3)) {
                sim.log(now, EventLog.FOOD, p.id, Phrasing.pick(sim,
                        p.firstName + " went after a pig with bare hands, and came back empty-handed. The pig was not impressed.",
                        p.firstName + " tried to take a pig without a spear, and the pig made the decision instead.",
                        p.firstName + " chased a pig through the jungle with nothing but nerve, and lost it in the brush."));
            }
            if (sim.rng.chance(hasSpear ? 0.05 : 0.20)) {
            // v1.5 H14: a charge can break a leg, not just bruise it.
            if (InjuryEvents.pigChargeBreaksLeg(sim)) {
                p.body.damagePart(BodyPart.SHIN_LEFT, 25);
                p.body.addCondition(new BodyCondition(Types.ConditionType.FRACTURE, BodyPart.SHIN_LEFT, 40, now, "shin broken by a pig"));
                sim.log(now, EventLog.HEALTH, p.id, InjuryEvents.pigChargeFractureLine(sim, p));
            } else {
                p.body.damagePart(BodyPart.SHIN_LEFT, 15);
                p.body.addCondition(new BodyCondition(Types.ConditionType.BRUISE, BodyPart.SHIN_LEFT, 30, now, "charged by a pig"));
                // v1.8.12 W8: the bruise line must satisfy
                // ProbeV1810DescriptiveEvents (a) — name a helper or
                // state honestly alone — like the fracture line
                // (InjuryEvents.pigChargeFractureLine) already does.
                // The old 3 variants named neither, so ANY firing
                // failed (a); it only surfaced in re-run 2 because
                // gap 17 delays the spear, so no-spear hunts (20%
                // charge rate vs 5% with a spear) are more common and
                // the line finally fired (seed 99). Mirror the
                // fracture path: a nearby helper is named, else the
                // line states plainly that no one was near.
                Person helper = InjuryEvents.pickNearbyHelper(sim, p);
                if (helper != null) {
                    String h = helper.firstName;
                    sim.log(now, EventLog.HEALTH, p.id, Maturity.var(sim,
                            p.firstName + " was knocked down by a wild pig and came back limping. " + h + " was close enough to hear the crash and helped " + Phrasing.obj(p) + " back to camp.",
                            p.firstName + " was charged by a wild pig and knocked flat. \"Jesus!\" " + Phrasing.subjCap(p) + " limped back to camp with " + h + "'s arm over " + Phrasing.poss(p) + " shoulder.",
                            p.firstName + " came back from hunting with a bruised shin and a story about a pig that did not want to be caught. " + h + " had heard the crash and came to see what had happened."));
                } else {
                    sim.log(now, EventLog.HEALTH, p.id, Maturity.var(sim,
                            p.firstName + " was knocked down by a wild pig and came back limping. No one was near.",
                            p.firstName + " was charged by a wild pig and knocked flat. \"Jesus!\" " + Phrasing.subjCap(p) + " limped back to camp. No one was close.",
                            p.firstName + " came back from hunting with a bruised shin and a story about a pig that did not want to be caught. No one was near."));
                }
            }
            }
        }
        // v1.4 integration: a hunt is strenuous work, won or lost (gated).
        if (sim.rng.chance(0.25)) {
            sim.relationships.noteConflictEvent(sim, p, ok ? "physical-work-done" : "failed-physical-work");
        }
        p.body.energy = Body.clamp(p.body.energy - 15, 0, 100);
        // v1.8.10: the jungle location lasted only for this resolve
        // (see above) — the hunter is back at camp now.
        p.location = wasHunting;
    }

    private static void resolveHerbs(Sim sim, Person p) {
        p.location = Types.Place.JUNGLE;
        double chance = successChance(sim, p, Types.Skill.PLANT_KNOWLEDGE, 0.14, 0)
                // v1.6 knowledge: a lost plant craft gathers worse.
                * Knowledge.successFactor(sim, p, Knowledge.Craft.PLANT_KNOWLEDGE);
        boolean ok = sim.rng.chance(chance);
        p.practice(Types.Skill.PLANT_KNOWLEDGE, skillGain(p, Types.Skill.PLANT_KNOWLEDGE, ok), sim.elapsedMinutes);
        if (ok) {
            sim.island.addResource(Types.Resource.HERBS, 2);
            // Treat the worst-off person nearby, if anyone needs it.
            // v1.8.12 (W1, deep gap 3): the patient must actually be
            // here — nobody at sea or missing gets a poultice in camp.
            // v1.8.12 W8: a campmate with a systemic INFECTION comes
            // first — findMostInjured picks the lowest overall health,
            // which is usually a cut or a sprain, and the feverish
            // person waited until the infection killed them (~4 weeks).
            Person patient = sim.findInfectedPerson(p);
            if (patient == null) patient = sim.findMostInjured(p);
            if (patient != null && !Escape.isAway(sim, patient.id)
                    && patient.body.hasCondition(Types.ConditionType.INFECTION)) {
                BodyCondition inf = patient.body.getCondition(Types.ConditionType.INFECTION);
                inf.treated = true;
                inf.severity = Math.max(0, inf.severity - 12);
                p.practice(Types.Skill.HEALING, skillGain(p, Types.Skill.HEALING, true), sim.elapsedMinutes);
                // v1.4 integration: pulling someone out of real trouble is
                // a rescue in the store, and a kindness the patient
                // remembers — so it can be repaid later.
                sim.relationships.noteRescue(sim, p, patient);
                patient.mind.rememberEvent(p.firstName + " treated my wound when it was getting bad.",
                        Memory.KINDNESS_RECEIVED, 60, sim.elapsedMinutes, p.id);
                sim.log(sim.elapsedMinutes, EventLog.HEALTH, p.id, Phrasing.pick(sim,
                        p.firstName + " treated " + patient.firstName + "'s wound with a poultice of leaves.",
                        p.firstName + " cleaned " + patient.firstName + "'s wound and bound it with a leaf poultice.",
                        p.firstName + " put a poultice of chewed leaves on " + patient.firstName + "'s wound.",
                        p.firstName + " tended " + patient.firstName + "'s wound with leaves and clean water."));
                // v1.5 H7: while treating, clean and bind the wound itself
                // with the leaves — the poultice is the dressing.
                WoundCare.dressWoundWithHerbs(sim, p, patient);
            }
        }
        p.body.energy = Body.clamp(p.body.energy - 5, 0, 100);
    }

    private static void resolveMakeTool(Sim sim, Person p) {
        long now = sim.elapsedMinutes;
        double chance = successChance(sim, p, Types.Skill.TOOL_MAKING, 0.30, 0)
                // v1.6 knowledge: a lost tool-making craft knaps worse.
                * Knowledge.successFactor(sim, p, Knowledge.Craft.TOOL_MAKING)
                // v1.7 livelihood: better tool tiers make better tools.
                * sim.livelihood.toolTierFactor(sim);
        boolean ok = sim.rng.chance(chance);
        p.practice(Types.Skill.TOOL_MAKING, skillGain(p, Types.Skill.TOOL_MAKING, ok), now);
        ToolWear.wearTool(sim, p, Types.ToolType.SHARP_STONE, 1); // v1.5 H18: knapping wears the working stone
        if (!ok) {
            // v1.4 integration: failing at the workbench is a failure event.
            if (sim.rng.chance(0.25)) sim.relationships.noteConflictEvent(sim, p, "failure");
            return;
        }
        Types.ToolType made;
        if (!sim.hasTool(Types.ToolType.FISHING_LINE)) made = Types.ToolType.FISHING_LINE;
        else if (!sim.hasTool(Types.ToolType.WOODEN_SPEAR)) made = Types.ToolType.WOODEN_SPEAR;
        else if (!sim.hasTool(Types.ToolType.BASKET)) made = Types.ToolType.BASKET;
        else if (!sim.hasTool(Types.ToolType.ROPE)) made = Types.ToolType.ROPE;
        else if (!sim.hasTool(Types.ToolType.DIGGING_STICK)) made = Types.ToolType.DIGGING_STICK;
        else made = Types.ToolType.SHARP_STONE;
        // No endless piles of sharp stones: once every useful tool exists,
        // stop making more.
        if (made == Types.ToolType.SHARP_STONE && sim.countTools(Types.ToolType.SHARP_STONE) >= 3) return;
        // v1.8.12 W8 (W5 leftover, deep gap 17): a tool is not one
        // successful resolve — it takes TOOL_SESSIONS of them, like the
        // raft's stages. Progress banks camp-level in the livelihood
        // (anyone's sessions add up) toward the tool the camp needs
        // most; if the need changes, the half-made tool is abandoned
        // and progress resets. A third of the stone and fibre goes in
        // per session, so the total is still 2 and 2.
        String toolName = made.name().toLowerCase().replace('_', ' ');
        if (!made.name().equals(sim.livelihood.toolInProgress)) {
            sim.livelihood.toolInProgress = made.name();
            sim.livelihood.toolSessions = 0;
        }
        double sessionStone = 2.0 / Livelihood.TOOL_SESSIONS;
        double sessionFibre = 2.0 / Livelihood.TOOL_SESSIONS;
        if (sim.island.resource(Types.Resource.STONE) < sessionStone
                || sim.island.resource(Types.Resource.FIBRE) < sessionFibre) {
            sim.log(now, EventLog.CRAFT, p.id,
                    p.firstName + " went back to the " + toolName
                    + ", but there is not enough stone or fibre to carry on with it.");
            return;
        }
        sim.island.addResource(Types.Resource.STONE, -sessionStone);
        sim.island.addResource(Types.Resource.FIBRE, -sessionFibre);
        sim.livelihood.toolSessions++;
        if (sim.livelihood.toolSessions < Livelihood.TOOL_SESSIONS) {
            sim.log(now, EventLog.CRAFT, p.id, Phrasing.pick(sim,
                    p.firstName + " worked on a " + toolName + " — it is taking shape, a session at a time.",
                    p.firstName + " kept at the " + toolName + ". Another session or two and it will be ready.",
                    "The " + toolName + " " + p.firstName + " is making is coming along, slow and careful."));
            return;
        }
        sim.livelihood.toolInProgress = null;
        sim.livelihood.toolSessions = 0;
        sim.island.tools.add(new Tool(made, p.id, "made by " + p.firstName));
        // v1.7 livelihood: the tool is made at the camp's best tier.
        sim.livelihood.noteToolMade(sim, p, sim.island.tools.get(sim.island.tools.size() - 1));
        sim.log(now, EventLog.CRAFT, p.id, Phrasing.pick(sim,
                p.firstName + " made a " + made.name().toLowerCase().replace('_', ' ') + ".",
                p.firstName + " finished making a " + made.name().toLowerCase().replace('_', ' ') + ".",
                p.firstName + " turned out a " + made.name().toLowerCase().replace('_', ' ') + " that actually works.",
                p.firstName + " made another " + made.name().toLowerCase().replace('_', ' ') + " for the camp."));
        // v1.4 integration: making something that works is a success event.
        if (sim.rng.chance(0.25)) sim.relationships.noteConflictEvent(sim, p, "success");
        p.practice(Types.Skill.KNOT_TYING, skillGain(p, Types.Skill.KNOT_TYING, true) * 0.5, now);
    }

    private static void resolveMaintain(Sim sim, Person p) {
        p.practice(Types.Skill.SHELTER_BUILDING, skillGain(p, Types.Skill.SHELTER_BUILDING, true) * 0.5, sim.elapsedMinutes);
        for (Structure s : sim.island.structures) {
            s.condition = Body.clamp(s.condition + 15, 0, 100);
        }
        if (sim.island.fireLit) sim.island.fireFuel = Body.clamp(sim.island.fireFuel + 5, 0, 100);
        // v1.5 H18: maintaining the camp now means the tools too — the
        // most worn one gets patched up.
        ToolWear.repairWorstTool(sim, p);
    }

    private static void resolveSocialize(Sim sim, Person p) {
        long now = sim.elapsedMinutes;
        Person other = sim.getPerson(p.activityTargetId);
        // v1.8.12 (W1, deep gap 3): a partner who sailed or went missing
        // mid-chat is gone — the talk ends silently.
        if (other == null || !other.alive || Escape.isAway(sim, other.id)) return;
        p.body.social = Body.clamp(p.body.social + 20, 0, 100);
        other.body.social = Body.clamp(other.body.social + 15, 0, 100);
        // Arguments happen when people are hungry, stressed and short-tempered —
        // and now with a real cause and real words (see Maturity). A recent
        // argument cools the pair off for a couple of days.
        boolean cooledOff = now - p.lastArgumentMinute < 2L * Sim.DAY_MINUTES
                || now - other.lastArgumentMinute < 2L * Sim.DAY_MINUTES;
        boolean tense = !cooledOff && Maturity.tensePair(sim, p, other);
        if (tense && sim.rng.chance(0.25)) {
            Maturity.argument(sim, p, other);
            return;
        }
        double mutualAff = Math.min(p.affinityTo(other.id), other.affinityTo(p.id));
        // Making up: people who have rowed sometimes mend it over a quiet chat.
        // v1.4 integration: whether they mend it is the store's forgiveness
        // bias (trust and gratitude against resentment), not a flat 40%.
        if (mutualAff <= -5 && sim.rng.chance(sim.relationships.forgiveBias(sim, p, other))) {
            Maturity.apologize(sim, p, other);
            return;
        }
        // Romance: two adults who have genuinely grown close, in the evening.
        if (Maturity.maybeIntimacy(sim, p, other)) return;
        p.changeAffinity(other.id, 3);
        other.changeAffinity(p.id, 3);
        p.changeTrust(other.id, 2);
        other.changeTrust(p.id, 2);
        p.mind.mood = Mind.clamp(p.mind.mood + 3);
        other.mind.mood = Mind.clamp(other.mind.mood + 3);
        // v1.4 integration: a good talk can become a confidence — or a
        // spilled secret. Confiding needs trust; spilling needs resentment
        // toward the person talked about, and a listener to tell.
        if (sim.rng.chance(sim.relationships.confideBias(sim, p, other))) {
            sim.relationships.noteSecretShared(sim, p, other, null, null);
            sim.log(now, EventLog.SOCIAL, p.id,
                    p.firstName + " told " + other.firstName + " something " + Phrasing.subj(p) + " has not told anyone else.");
        } else {
            for (Person about : sim.people) {
                if (!about.alive || about.id == p.id || about.id == other.id) continue;
                if (!sim.rng.chance(sim.relationships.spillBias(sim, p, other, about))) continue;
                String told = sim.relationships.noteSecretSpilled(sim, p, about, other);
                if (told != null) {
                    sim.log(now, EventLog.SOCIAL, p.id,
                            p.firstName + " let slip to " + other.firstName + " " + told + ".");
                }
                break;
            }
        }
        // v1.5 L10: a person with something to hide may tell a false
        // story instead of a true one — and the listener may work it out
        // later (see DarkDeeds).
        DarkDeeds.maybeLie(sim, p, other);
        // v1.6.2 aliveness: a chat is a chance for a few spoken words.
        // Display only — no stat effects — draws only on aliveRng.
        if (sim.aliveRng.chance(0.5)) Aliveness.maybeDialogue(sim, p, other);
    }

    private static void resolveArgue(Sim sim, Person p) {
        Person other = sim.getPerson(p.activityTargetId);
        // v1.8.12 (W1, deep gap 3): a partner who sailed or went missing
        // mid-row is gone — the argument ends silently.
        if (other == null || !other.alive || Escape.isAway(sim, other.id)) return;
        Maturity.argument(sim, p, other);
    }

    private static void resolveComfort(Sim sim, Person p) {
        long now = sim.elapsedMinutes;
        Person other = sim.getPerson(p.activityTargetId);
        // v1.8.12 (W1, deep gap 3): a person who sailed or went missing
        // mid-comfort is gone — nobody is sat with in camp.
        if (other == null || !other.alive || Escape.isAway(sim, other.id)) return;
        other.mind.willToLive = Mind.clamp(other.mind.willToLive + 3);
        other.mind.grief = Mind.clamp(other.mind.grief - 5);
        other.mind.hope = Mind.clamp(other.mind.hope + 3);
        other.mind.mood = Mind.clamp(other.mind.mood + 3);
        other.mind.lastComfortedMinute = now; // the answering voice remembers being sat with
        p.changeAffinity(other.id, 3);
        other.changeAffinity(p.id, 4);
        other.changeTrust(p.id, 4);
        // v1.4 integration: this is the kindness ordinary play runs on —
        // record it as an episodic memory, so gratitude can form and the
        // comfort can be repaid later (without this, resolveComfort wrote
        // no memory at all and the memory-driven comfort in Sim.hourly
        // never had anything to read). The store call also moves the pair
        // texture and the comforted/comforted-someone conflict events.
        other.mind.rememberEvent(p.firstName + " sat with me when I was struggling.",
                Memory.KINDNESS_RECEIVED, 55, now, p.id);
        p.mind.rememberEvent("I sat with " + other.firstName + " when " + Phrasing.subj(other) + " was struggling.",
                Memory.KINDNESS_GIVEN, 30, now, other.id);
        sim.relationships.noteComfort(sim, p, other);
        // v1.6 customs: being thanked for sitting with someone is
        // praise — the "praised" conflict key had no call site before this.
        sim.relationships.noteConflictEvent(sim, p, "praised");
        p.practice(Types.Skill.LEADERSHIP, skillGain(p, Types.Skill.LEADERSHIP, true) * 0.5, now);
        if (Realism.comfortLinesToday(sim) < 3)
        sim.log(now, EventLog.SOCIAL, p.id, Phrasing.pickLog(sim,
                p.firstName + " sat with " + other.firstName + " for a long time. " + other.firstName + " seemed a little steadier after.",
                p.firstName + " sat with " + other.firstName + " until the shaking eased. " + other.firstName + " seemed steadier after.",
                p.firstName + " kept " + other.firstName + " company for a long while. " + other.firstName + " looked a little less lost after.",
                p.firstName + " sat beside " + other.firstName + " and said nothing much. " + other.firstName + " seemed calmer for it.",
                p.firstName + " sat with " + other.firstName + " through the worst of it, and stayed until " + Phrasing.subj(other) + " could breathe again.",
                p.firstName + " stayed with " + other.firstName + " a long while, just sitting, and " + other.firstName + " seemed steadier for it.",
                p.firstName + " sat with " + other.firstName + " and listened, and " + other.firstName + " talked until the shaking stopped.",
                p.firstName + " kept " + other.firstName + " company until the worst passed. " + other.firstName + " was grateful, quietly.",
                p.firstName + " sat beside " + other.firstName + " for a long time, saying little, and " + other.firstName + " leaned on it.",
                p.firstName + " sat with " + other.firstName + " while the day went on around them, and " + other.firstName + " seemed less alone after."));
        // v1.6.2 aliveness: sitting with someone is also a chance for a
        // few quiet spoken words. Display only, aliveRng only.
        if (sim.aliveRng.chance(0.5)) Aliveness.maybeDialogue(sim, p, other);
    }

    private static void resolveTeach(Sim sim, Person p) {
        Person learner = sim.getPerson(p.activityTargetId);
        // v1.8.12 (W1, deep gap 3): a learner who sailed or went missing
        // mid-lesson is gone — the lesson ends silently.
        if (learner == null || !learner.alive || Escape.isAway(sim, learner.id)) return;
        // Teach the teacher's best skill that the learner lacks.
        Types.Skill best = null;
        double bestLevel = 0;
        for (Types.Skill s : Types.Skill.values()) {
            if (p.skill(s) > 15 && learner.skill(s) < p.skill(s) - 10 && p.skill(s) > bestLevel) {
                best = s;
                bestLevel = p.skill(s);
            }
        }
        if (best == null) return;
        // v1.8.12 W7 (research R12): a lesson transfers faster than
        // learning alone (+0.9, was +0.6).
        learner.practice(best, Research7.taughtGain(p, learner, best), sim.elapsedMinutes);
        // v1.6 knowledge: teaching moves the craft itself, not just skill points.
        Knowledge.noteTaught(sim, p, learner, best);
        p.practice(Types.Skill.TEACHING, skillGain(p, Types.Skill.TEACHING, true), sim.elapsedMinutes);
        p.changeAffinity(learner.id, 1);
        learner.changeAffinity(p.id, 2);
        // v1.4 integration: teaching is a kindness the learner remembers,
        // and being trusted to teach (and being taught) moves the
        // conflicts that track both.
        sim.relationships.noteKindness(sim, p, learner, 5);
        learner.mind.rememberEvent(p.firstName + " taught me something I did not know.",
                Memory.KINDNESS_RECEIVED, 40, sim.elapsedMinutes, p.id);
        sim.relationships.noteConflictEvent(sim, p, "taught-someone");
        sim.relationships.noteConflictEvent(sim, learner, "trusted-with-work");
        // v1.6 customs: being thanked for teaching is praise — the
        // "praised" conflict key had no call site before this.
        sim.relationships.noteConflictEvent(sim, p, "praised");
    }

    private static void resolveCareBaby(Sim sim, Person p) {
        Person baby = sim.getPerson(p.activityTargetId);
        if (baby == null || !baby.alive) return;
        baby.body.hunger = Body.clamp(baby.body.hunger + 30, 0, 100);
        baby.body.thirst = Body.clamp(baby.body.thirst + 30, 0, 100);
        baby.body.comfort = Body.clamp(baby.body.comfort + 20, 0, 100);
        p.body.social = Body.clamp(p.body.social + 5, 0, 100);
        // v1.5 H2: caring for a toddler means sharing real food — the
        // caregiver goes a little hungrier themselves. (Infants are
        // breastfed; that cost is paid in tickInfant instead.)
        if (baby.ageYears > 0) {
            p.body.hunger = Body.clamp(p.body.hunger - 10, 0, 100);
        }
        // v1.4 integration: a mother caring for her own baby is protecting
        // it; anyone else caring for the baby is being kind to the mother.
        if (baby.motherId == p.id) {
            sim.relationships.noteConflictEvent(sim, p, "protected-baby");
        } else {
            Person mother = sim.getPerson(baby.motherId);
            if (mother != null && mother.alive) sim.relationships.noteKindness(sim, p, mother, 5);
        }
    }

    // ---------------------------------------------------------------- infants

    private static void tickInfant(Sim sim, Person baby) {
        Body b = baby.body;
        b.hunger = Body.clamp(b.hunger - 0.08, 0, 100);
        b.thirst = Body.clamp(b.thirst - 0.08, 0, 100);
        b.sleep = Body.clamp(b.sleep - 0.03, 0, 100);
        // A baby fed by its mother (or a caregiver) holds on; otherwise it fades.
        Person mother = sim.getPerson(baby.motherId);
        if (mother != null && mother.alive) {
            // Breastfeeding: mother gives, baby takes. Costs the mother food.
            if (b.hunger < 60) {
                b.hunger = Body.clamp(b.hunger + 0.15, 0, 100);
                mother.body.hunger = Body.clamp(mother.body.hunger - 0.01, 0, 100);
            }
            if (b.thirst < 60) b.thirst = Body.clamp(b.thirst + 0.15, 0, 100);
            if (b.sleep < 30) b.sleep = Body.clamp(b.sleep + 0.2, 0, 100);
        } else {
            // v1.5 integration: a motherless baby is fed by the group, not
            // by its mother — one meal a day from the camp stores, eaten
            // mashed up, and the baby drinks with it. The decide() care
            // gate alone could not do this: an infant needs feeding
            // several times a day and adults almost never reach the
            // CARE_FOR_BABY check, so orphans starved in half the seeds
            // even with food in the store. If the stores are empty, the
            // baby goes hungry like everyone else — no free food.
            long now = sim.elapsedMinutes;
            if (now - baby.lastAteMinute >= Sim.DAY_MINUTES) {
                if (sim.takeMeal(baby) != null) baby.lastAteMinute = now;
            }
            if (now - baby.lastAteMinute < Sim.DAY_MINUTES) {
                if (b.hunger < 60) b.hunger = Body.clamp(b.hunger + 0.15, 0, 100);
                if (b.thirst < 60) b.thirst = Body.clamp(b.thirst + 0.15, 0, 100);
                if (b.sleep < 30) b.sleep = Body.clamp(b.sleep + 0.2, 0, 100);
            }
        }
        if (b.hunger <= 0.5 || b.thirst <= 0.5) {
            BodyCondition c = b.getCondition(Types.ConditionType.STARVATION);
            if (c == null) {
                b.addCondition(new BodyCondition(Types.ConditionType.STARVATION, null, 10, sim.elapsedMinutes,
                        "the baby is not getting enough"));
                sim.log(sim.elapsedMinutes, EventLog.HEALTH, baby.id, Phrasing.pick(sim,
                        "The baby is growing weak. It is not getting enough to eat.",
                        "The baby is thin and weak. It needs more milk than it is getting.",
                        "The baby is not thriving — too little food, and it shows.",
                        "The baby is growing weak from hunger. Someone has to feed it more."));
            } else {
                c.severity = Math.min(100, c.severity + 0.03);
                if (c.severity >= 100) {
                    sim.die(baby, Types.DeathCause.STARVATION, "died in the first weeks of life, without enough to eat");
                }
            }
        }
    }
}
