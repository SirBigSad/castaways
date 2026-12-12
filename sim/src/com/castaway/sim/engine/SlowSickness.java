package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Slow sickness (v1.6, group 5). The illnesses that take weeks and months,
 * not hours: what the body runs out of, what lives in the gut, what the sea
 * turns poisonous, and what happens when the medicine and the cigarettes run
 * out.
 *
 * <ul>
 *   <li><b>Food is more than calories</b> — every person carries three
 *       slow ledgers: vitamin C (fruit is the source), salt (sweat spends
 *       it, salted food and shellfish replace it) and iodine (shellfish,
 *       crab and fish are the sources). Months without fruit bring scurvy:
 *       bleeding gums, teeth loosening (via {@link Dental}), wounds healing
 *       slower (via {@link PartHealing} and the cut branch in
 *       {@link Agent}), fatigue, and death if fruit never returns. Low
 *       salt brings cramps and weakness; low iodine brings goitre, fatigue,
 *       and a baby born small when the mother went without.</li>
 *   <li><b>Parasites</b> — eating raw fish or raw meat can seed a parasite
 *       infection, carried by the {@link Disease} system (kind PARASITE,
 *       condition PARASITES): a week or three of incubation, then weeks of
 *       drained hunger and energy. Herbs and plant/healing knowledge treat
 *       it; a fouled camp spreads it through contamination.</li>
 *   <li><b>Red tide</b> — a seasonal toxic algal bloom in the sea. While
 *       it runs, shellfish are poisonous: the camp is warned when someone
 *       notices the rusty water, and people who eat shellfish anyway are
 *       poisoned. Sophie's shellfish allergy stays separate — she never
 *       eats shellfish at all.</li>
 *   <li><b>Addiction after supplies run out</b> — Rosa's cigarettes end
 *       (she has 3): the two rough weeks the engine already models deepen
 *       into a real arc of cravings, irritability (arguments with whoever
 *       is nearest), coping in her own styles (humour, caretaking,
 *       prayer), and easing over weeks that never quite reaches zero for
 *       her. Frank's metformin ends (4 pills): uncontrolled diabetes over
 *       months — blood sugar swings, wounds healing slower, feet, eyes
 *       and kidneys wearing down, and DIABETIC_CRISIS risk rising.</li>
 * </ul>
 *
 * <p>Wiring, not parallel invention: scurvy teeth go through Dental,
 * healing through PartHealing, parasites through Disease, arguments
 * through Maturity, cravings through the v1.4 conflict events, organ
 * damage through the body parts Organs already reads. All randomness
 * flows through {@code sim.rng}; all state persists in JSON with tolerant
 * defaults (a v1.5 save loads with full ledgers, as if the run had just
 * started keeping them).
 */
public final class SlowSickness {

    /** One person's slow-sickness state. */
    public static final class SlowState {
        /** Vitamin C store, 0..100. Fruit is the only source. */
        public double vitC = 80;
        /** Salt balance, 0..100. Sweat spends it; salted food and
         *  shellfish replace it. */
        public double salt = 70;
        /** Iodine store, 0..100. Shellfish, crab and fish are the sources. */
        public double iodine = 70;
        /** Fruit meals eaten today (resets in the daily tick; the
         *  vitamin C ledger decays on days with none). */
        public int fruitMealsToday = 0;

        // --- Rosa: the cigarette arc
        /** Sim minute the cigarettes ran out (-1 = still smoking). */
        public long smokeOutMinute = -1;
        /** Current craving, 0..100. Peaks in the first week, eases over
         *  weeks, never below 15 for Rosa. */
        public double craving = 0;
        /** Arguments the craving has caused. */
        public int argumentsCaused = 0;
        /** Coping moments (humour, caretaking, prayer) the craving
         *  has driven. */
        public int copingMoments = 0;
        public long lastCravingThoughtMinute = -100000;
        public long lastCopingMinute = -100000;
        public boolean easingLogged = false;
        public boolean easedLogged = false;

        // --- Frank: the uncontrolled-diabetes arc
        /** Sim minute the metformin ran out (-1 = still has pills). */
        public long pillsOutMinute = -1;
        /** Blood sugar extremes seen while uncontrolled (mg/dL). */
        public double sugarMin = 999;
        public double sugarMax = -999;
        /** Diabetic crises that have started while uncontrolled. */
        public int crisisCount = 0;
        public boolean pillsOutLogged = false;
        /** Foot / vision / kidney stage already logged (0 = none). */
        public int footStage = 0;
        public int visionStage = 0;
        public int kidneyStage = 0;
        /** Is a diabetic crisis condition currently present (edge detector). */
        public boolean crisisActive = false;

        public Map<String, Object> toJson() {
            Map<String, Object> m = new HashMap<>();
            m.put("vitC", vitC);
            m.put("salt", salt);
            m.put("iodine", iodine);
            // v1.8.4: fruitMealsToday is a per-day counter the daily
            // vitC decay reads — it MUST survive save/load, or a
            // reload loses the fruit eaten since the last decay and
            // the reloaded world deducts a vitamin-C day the fresh
            // world does not (found by ProbeV18SkyTime's save/load
            // identity check once the jitter moved the decay off the
            // 08:00 save boundary).
            m.put("fruitMealsToday", fruitMealsToday);
            m.put("smokeOutMinute", smokeOutMinute);
            m.put("craving", craving);
            m.put("argumentsCaused", argumentsCaused);
            m.put("copingMoments", copingMoments);
            m.put("lastCravingThoughtMinute", lastCravingThoughtMinute);
            m.put("lastCopingMinute", lastCopingMinute);
            m.put("easingLogged", easingLogged);
            m.put("easedLogged", easedLogged);
            m.put("pillsOutMinute", pillsOutMinute);
            m.put("sugarMin", sugarMin);
            m.put("sugarMax", sugarMax);
            m.put("crisisCount", crisisCount);
            m.put("pillsOutLogged", pillsOutLogged);
            m.put("footStage", footStage);
            m.put("visionStage", visionStage);
            m.put("kidneyStage", kidneyStage);
            m.put("crisisActive", crisisActive);
            return m;
        }

        public static SlowState fromJson(Map<String, Object> m) {
            SlowState s = new SlowState();
            s.vitC = Json.num(m, "vitC", 80);
            s.salt = Json.num(m, "salt", 70);
            s.iodine = Json.num(m, "iodine", 70);
            s.smokeOutMinute = Json.lng(m, "smokeOutMinute", -1);
            s.craving = Json.num(m, "craving", 0);
            s.argumentsCaused = Json.integer(m, "argumentsCaused", 0);
            s.copingMoments = Json.integer(m, "copingMoments", 0);
            s.lastCravingThoughtMinute = Json.lng(m, "lastCravingThoughtMinute", -100000);
            s.lastCopingMinute = Json.lng(m, "lastCopingMinute", -100000);
            s.easingLogged = Json.bool(m, "easingLogged", false);
            s.easedLogged = Json.bool(m, "easedLogged", false);
            s.pillsOutMinute = Json.lng(m, "pillsOutMinute", -1);
            s.sugarMin = Json.num(m, "sugarMin", 999);
            s.sugarMax = Json.num(m, "sugarMax", -999);
            s.crisisCount = Json.integer(m, "crisisCount", 0);
            s.pillsOutLogged = Json.bool(m, "pillsOutLogged", false);
            s.footStage = Json.integer(m, "footStage", 0);
            s.visionStage = Json.integer(m, "visionStage", 0);
            s.kidneyStage = Json.integer(m, "kidneyStage", 0);
            s.crisisActive = Json.bool(m, "crisisActive", false);
            s.fruitMealsToday = Json.integer(m, "fruitMealsToday", 0);
            return s;
        }
    }

    /** Per-person state, by person id. */
    public final Map<Integer, SlowState> states = new HashMap<>();

    // --- red tide
    /** A bloom is running right now. */
    public boolean bloomActive = false;
    /** Days left in the current bloom. */
    public int bloomDaysLeft = 0;
    /** The camp has noticed the water has turned. */
    public boolean bloomKnown = false;
    /** Blooms so far (diagnostic). */
    public int bloomCount = 0;
    public long lastBloomLogMinute = -100000;

    // --- diagnostic counters (persisted)
    public int scurvyCases;
    public int parasiteCases;
    public int redTidePoisonings;
    public int rosaArguments;
    public int frankCrises;
    /** Babies flagged as born small after an iodine-poor pregnancy. */
    public final List<Integer> iodineImpairedBabies = new ArrayList<>();

    /** Per-person state, created on first use. */
    public SlowState stateFor(Person p) {
        SlowState s = states.get(p.id);
        if (s == null) {
            s = new SlowState();
            states.put(p.id, s);
        }
        return s;
    }

    // ------------------------------------------------------------ eating

    /**
     * A meal has been eaten from the camp stores. Called from
     * {@link Agent#resolveEat} — the one place the engine knows what a
     * person actually ate. Feeds the three ledgers, seeds parasites from
     * raw fish and raw meat, and poisons shellfish eaten during a red
     * tide. Shared meals bypass resolveEat (as they bypass the existing
     * raw-fish food-poisoning roll) and so bypass this too.
     */
    public void noteMeal(Sim sim, Person p, FoodItem meal) {
        if (meal == null || p == null || !p.alive) return;
        SlowState s = stateFor(p);
        switch (meal.kind) {
            case FRUIT:
                s.vitC = Body.clamp(s.vitC + 18, 0, 100);
                s.fruitMealsToday++;
                break;
            case SHELLFISH:
                s.iodine = Body.clamp(s.iodine + 18, 0, 100);
                s.salt = Body.clamp(s.salt + 6, 0, 100);
                redTideMeal(sim, p);
                break;
            case CRAB:
                s.iodine = Body.clamp(s.iodine + 10, 0, 100);
                s.salt = Body.clamp(s.salt + 4, 0, 100);
                break;
            case FISH_RAW:
                s.iodine = Body.clamp(s.iodine + 3, 0, 100);
                // v1.6 integration: dose was 0.4 — raw fish is the staple
                // protein and parasites (32–57 cases/yr in the baseline
                // long runs) were a constant health drag feeding the
                // weak-health infection spiral. 0.3, as group 5 suggested.
                sim.disease.expose(sim, p, Disease.Kind.PARASITE, "raw fish", 0.3);
                break;
            case FISH_COOKED:
                s.iodine = Body.clamp(s.iodine + 3, 0, 100);
                break;
            case MEAT:
                // Hunted meat is eaten raw — cooking only ever handles
                // fish — so it carries the same parasite risk.
                s.salt = Body.clamp(s.salt + 2, 0, 100);
                sim.disease.expose(sim, p, Disease.Kind.PARASITE, "raw meat", 0.3);
                break;
            default:
                break;
        }
        // Salted food is the camp's salt: drying and salting is what
        // makes the salt trays worth anything.
        if (meal.salted) s.salt = Body.clamp(s.salt + 12, 0, 100);
        // Uncontrolled diabetes: a meal sends the blood sugar soaring
        // where metformin would have held it down, and the crash after
        // is just as steep (see the hourly fasting drop).
        if (p.diabetic && p.metforminPills <= 0) {
            p.body.bloodSugar = Body.clamp(p.body.bloodSugar + 13, 40, 320);
        }
    }

    /** Shellfish eaten while a red-tide bloom is running. */
    private void redTideMeal(Sim sim, Person p) {
        if (!bloomActive) return;
        // They know better once the camp has noticed — but a hungry
        // person eats what there is anyway.
        double chance = bloomKnown ? 0.2 : 0.6;
        if (!sim.rng.chance(chance)) return;
        BodyCondition c = p.body.getCondition(Types.ConditionType.RED_TIDE_POISONING);
        long now = sim.elapsedMinutes;
        if (c == null) {
            p.body.addCondition(new BodyCondition(Types.ConditionType.RED_TIDE_POISONING, null, 30, now,
                    "poisoned shellfish in the red tide"));
            sim.log(now, EventLog.HEALTH, p.id, Maturity.var(sim,
                    p.firstName + " is sick after eating shellfish. " + Phrasing.possCap(p) + " lips are numb and " + Phrasing.poss(p) + " stomach is cramping — the shellfish were poisoned.",
                    p.firstName + " ate shellfish from the red water and is paying for it: numb lips, cramps, vomiting.",
                    p.firstName + " is doubled over after the shellfish. Whatever is in the water has got into " + Phrasing.obj(p) + "."));
        } else {
            c.severity = Math.min(100, c.severity + 30);
        }
        redTidePoisonings++;
    }

    // ------------------------------------------------------------ hourly

    /** One sim-hour: sweat spends salt, slow conditions progress, the
     *  parasite drain bites, and the two addiction arcs tick. Called
     *  from {@code Sim.hourly()} (hook at the end of the method). */
    public void tickHourly(Sim sim) {
        long now = sim.elapsedMinutes;
        // Someone at the beach may notice the sea has turned.
        if (bloomActive && !bloomKnown) {
            for (Person p : sim.people) {
                if (!p.alive || Realism.small(p)) continue;
                if (p.location == Types.Place.BEACH && sim.rng.chance(0.02)) {
                    bloomKnown = true;
                    sim.log(now, EventLog.WEATHER, p.id, Maturity.var(sim,
                            p.firstName + " is staring at the shallows. The water has turned a rusty red, and it smells wrong.",
                            p.firstName + " noticed the sea has gone the colour of rust. \"Don't eat the shellfish,\" " + Phrasing.subj(p) + " said. \"Not while the water looks like that.\"",
                            p.firstName + " waded in and came straight back out. The water is red, and it stinks."));
                    break;
                }
            }
        }
        for (Person p : sim.people) {
            if (!p.alive || p.ageYears == 0) continue;
            SlowState s = stateFor(p);
            sweatHourly(sim, p, s);
            scurvyHourly(sim, p, s);
            saltHourly(sim, p, s);
            goitreHourly(sim, p, s);
            redTideHourly(sim, p);
            parasiteHourly(sim, p);
            rosaHourly(sim, p, s);
            frankHourly(sim, p, s);
        }
        parasiteSpreadHourly(sim);
    }

    /** Sweat spends salt: hot hours, hard sun and hard work. */
    private void sweatHourly(Sim sim, Person p, SlowState s) {
        double drain = 0;
        if (sim.island.tempC >= 30) drain += 0.05;
        if (Macro.uvIndex(sim) >= 8) drain += 0.03;
        if (p.activity != Types.Activity.REST && p.activity != Types.Activity.SLEEP
                && p.activity != Types.Activity.IDLE) drain += 0.02;
        if (drain > 0) s.salt = Body.clamp(s.salt - drain, 0, 100);
    }

    /** Scurvy: grows while vitamin C is gone, heals when fruit returns. */
    private void scurvyHourly(Sim sim, Person p, SlowState s) {
        BodyCondition c = p.body.getCondition(Types.ConditionType.SCURVY);
        if (c == null) return;
        long now = sim.elapsedMinutes;
        if (s.vitC < 15) {
            c.severity = Math.min(100, c.severity + 0.10);
        } else if (s.vitC >= 30) {
            c.severity -= 0.25;
        } else {
            c.severity -= 0.05;
        }
        if (c.severity <= 0) {
            p.body.removeCondition(Types.ConditionType.SCURVY);
            sim.log(now, EventLog.HEALTH, p.id,
                    p.firstName + "'s gums have stopped bleeding. The fruit is doing its work — the scurvy is lifting.");
            return;
        }
        if (c.severity > 30) {
            // Fatigue, and gums that bleed a little, all the time.
            p.body.energy = Body.clamp(p.body.energy - 0.15, 0, 100);
            p.body.bloodVolumeMl = Body.clamp(p.body.bloodVolumeMl - 0.3, 0, Blood.FULL_VOLUME_ML);
        }
        if (c.severity > 50) {
            // Teeth loosen: the worst tooth takes the damage, and
            // Dental records the loss when one gives out. (worstCond
            // starts at 101 so a full set of perfect teeth still has
            // a worst tooth — a strict < against 100 selects nothing.)
            BodyPart worst = null;
            double worstCond = 101;
            for (BodyPart t : BodyPart.ALL) {
                if (!t.isTooth() || Dental.isToothLost(p.body, t)) continue;
                if (p.body.partCondition(t) < worstCond) {
                    worstCond = p.body.partCondition(t);
                    worst = t;
                }
            }
            if (worst != null) p.body.damagePart(worst, 0.02);
        }
    }

    /** Salt deficiency: cramps and weakness while the balance is low. */
    private void saltHourly(Sim sim, Person p, SlowState s) {
        BodyCondition c = p.body.getCondition(Types.ConditionType.SALT_DEFICIENCY);
        if (c == null) return;
        if (s.salt < 30) {
            c.severity = Math.min(85, c.severity + 0.08);
        } else if (s.salt > 50) {
            c.severity -= 0.20;
        }
        if (c.severity <= 0) {
            p.body.removeCondition(Types.ConditionType.SALT_DEFICIENCY);
            sim.log(sim.elapsedMinutes, EventLog.HEALTH, p.id,
                    p.firstName + "'s cramps have eased. Whatever " + Phrasing.subj(p) + " has been eating, it has salt in it again.");
            return;
        }
        if (c.severity > 40) {
            p.body.energy = Body.clamp(p.body.energy - 0.15, 0, 100);
            if (sim.rng.chance(0.01)) {
                sim.log(sim.elapsedMinutes, EventLog.HEALTH, p.id, Maturity.var(sim,
                        p.firstName + " doubled over with a cramp in " + Phrasing.poss(p) + " leg. \"Salt,\" " + Phrasing.subj(p) + " gasped. \"I need salt.\"",
                        p.firstName + " is cramping again — hands, legs, everywhere. " + Phrasing.subjCap(p) + " can barely stand.",
                        p.firstName + "'s muscles are seizing up with cramps. " + Phrasing.subjCap(p) + " sits down hard and waits for it to pass."));
            }
        }
    }

    /** Goitre: a swelling neck, fatigue, and a body running slow. */
    private void goitreHourly(Sim sim, Person p, SlowState s) {
        BodyCondition c = p.body.getCondition(Types.ConditionType.GOITRE);
        if (c == null) return;
        if (s.iodine < 25) {
            c.severity = Math.min(80, c.severity + 0.05);
        } else if (s.iodine > 45) {
            c.severity -= 0.10;
        }
        if (c.severity <= 0) {
            p.body.removeCondition(Types.ConditionType.GOITRE);
            sim.log(sim.elapsedMinutes, EventLog.HEALTH, p.id,
                    p.firstName + "'s neck is looking normal again. The swelling is going down.");
            return;
        }
        if (c.severity > 40) p.body.energy = Body.clamp(p.body.energy - 0.10, 0, 100);
        if (c.severity > 50) p.body.damagePart(BodyPart.NECK, 0.01);
    }

    /** Red-tide poisoning runs its course once the shellfish stop:
     *  an acute poisoning, so it clears in days-to-weeks, not months. */
    private void redTideHourly(Sim sim, Person p) {
        BodyCondition c = p.body.getCondition(Types.ConditionType.RED_TIDE_POISONING);
        if (c == null) return;
        c.severity -= 0.15;
        if (c.severity <= 0) {
            p.body.removeCondition(Types.ConditionType.RED_TIDE_POISONING);
            sim.log(sim.elapsedMinutes, EventLog.HEALTH, p.id,
                    p.firstName + " is over the worst of the shellfish poisoning. They are still shaky, but the numbness is gone.");
            return;
        }
        if (c.severity > 40) {
            p.body.hunger = Body.clamp(p.body.hunger - 0.08, 0, 100);
            p.body.thirst = Body.clamp(p.body.thirst - 0.08, 0, 100);
            p.body.energy = Body.clamp(p.body.energy - 0.15, 0, 100);
        }
    }

    /** Parasites drain hunger and energy while the infection is live. */
    private void parasiteHourly(Sim sim, Person p) {
        Disease.Infection inf = parasiteInfection(sim, p);
        if (inf == null || !inf.manifested) return;
        double drain = 0.12 * (inf.severity / 100.0) + 0.03;
        p.body.hunger = Body.clamp(p.body.hunger - drain, 0, 100);
        p.body.energy = Body.clamp(p.body.energy - (drain + 0.05), 0, 100);
    }

    /** The manifested parasite infection on this person, if any. */
    public Disease.Infection parasiteInfection(Sim sim, Person p) {
        for (Disease.Infection inf : sim.disease.active) {
            if (inf.personId == p.id && inf.kind == Disease.Kind.PARASITE) return inf;
        }
        return null;
    }

    /** Parasites spread through a fouled camp, not through the air:
     *  the disease system's cold-style contagion skips them (see
     *  Disease.spreadHourly) and this is the real route. */
    private void parasiteSpreadHourly(Sim sim) {
        if (sim.sanitation.campContamination <= 40) return;
        for (Disease.Infection inf : new ArrayList<>(sim.disease.active)) {
            if (inf.kind != Disease.Kind.PARASITE || !inf.manifested || inf.severity < 30) continue;
            Person sick = sim.getPerson(inf.personId);
            if (sick == null || !sick.alive) continue;
            for (Person q : sim.people) {
                if (!q.alive || q.id == sick.id || q.ageYears == 0) continue;
                if (q.location != sick.location) continue;
                if (sim.rng.chance(0.0004)) {
                    sim.disease.expose(sim, q, Disease.Kind.PARASITE,
                            "the fouled ground near camp", 0.5);
                }
            }
        }
    }

    // ------------------------------------------------------------ Rosa

    /** Rosa's craving arc, hourly: stress and will under the craving. */
    private void rosaHourly(Sim sim, Person p, SlowState s) {
        if (!p.smoker || p.cigarettes > 0) return;
        if (s.smokeOutMinute < 0) s.smokeOutMinute = sim.elapsedMinutes;
        if (s.craving > 40) {
            // The craving frays her: stress climbs hard while it grips
            // her, which is what makes her snap at people. (Her stress
            // starts near single digits, so a gentle nudge never shows.)
            p.mind.stress = Mind.clamp(p.mind.stress + (s.craving > 60 ? 0.5 : 0.3));
            if (s.craving > 60) p.mind.willToLive = Mind.clamp(p.mind.willToLive - 0.03);
            // The craving is the event her "strong for home vs. the
            // craving" conflict tracks (v1.4 Conflict).
            if (sim.rng.chance(0.02)) sim.relationships.noteConflictEvent(sim, p, "craving");
        }
    }

    /** Rosa's craving arc, daily: the craving itself, arguments,
     *  coping in her own styles, thoughts, and the slow easing. */
    private void rosaDaily(Sim sim, Person p, SlowState s) {
        if (!p.smoker) return;
        long now = sim.elapsedMinutes;
        if (p.cigarettes > 0) {
            // A smoker smokes every day — one a day while she has any,
            // on top of the stressed smoking in Sim.hourly. Three
            // cigarettes last days, not months: that is the point, the
            // nicotine runs out with her last cigarette.
            p.cigarettes--;
            p.mind.stress = Mind.clamp(p.mind.stress - 12);
            sim.relationships.noteConflictEvent(sim, p, "smoked");
            if (p.cigarettes == 0) {
                s.smokeOutMinute = now;
                sim.log(now, EventLog.HEALTH, p.id, "Rosa has finished her last cigarette.");
                sim.relationships.noteConflictEvent(sim, p, "craving");
            }
            return;
        }
        if (s.smokeOutMinute < 0) s.smokeOutMinute = now;
        long days = (now - s.smokeOutMinute) / Sim.DAY_MINUTES;
        // Peaks in the first week, eases after it, and never quite
        // reaches zero for her — the floor is 15, not 0.
        if (days < 2) s.craving = 40 + 25 * days;
        else if (days <= 7) s.craving = 90;
        else s.craving = Math.max(15, 90 - 2.5 * (days - 7));
        // Irritability: a craving Rosa snaps at whoever is nearest.
        // The craving itself is the driver — her stress starts near
        // zero, so gating on stress would mean the arc never argues.
        // First the genuine grudge (mostTenseOther); when the craving
        // is at its worst she will snap at whoever she is coolest with,
        // grudge or not — withdrawal does not wait for a good reason.
        if (s.craving > 55 && p.activity != Types.Activity.SLEEP && sim.rng.chance(0.3)
                && now - p.lastArgumentMinute >= 2 * Sim.DAY_MINUTES) {
            Person other = Maturity.mostTenseOther(sim, p);
            if (other == null && s.craving > 70) {
                double worstAff = 100;
                for (Person q : sim.people) {
                    if (!q.alive || q.id == p.id || q.ageYears == 0) continue;
                    // v1.7.3 sleep coherence: no arguing with a sleeping person.
                    if (q.activity == Types.Activity.SLEEP) continue;
                    if (q.location != p.location) continue;
                    if (now - q.lastArgumentMinute < 2 * Sim.DAY_MINUTES) continue;
                    double aff = Math.min(p.affinityTo(q.id), q.affinityTo(p.id));
                    if (aff < worstAff) { worstAff = aff; other = q; }
                }
            }
            if (other != null) {
                // argument() returns true only if it escalated to a
                // fight; either way the craving caused the row.
                Maturity.argument(sim, p, other);
                s.argumentsCaused++;
                rosaArguments++;
            }
        }
        // Coping, in her own styles: caretaking first (85), then
        // humour (60), then prayer (55) — she copes by looking after
        // people, by joking, or by praying, not by withdrawing.
        // v1.7.3 sleep coherence: coping is waking action — a sleeping
        // Rosa does not sit with anyone, joke, or pray through a craving.
        if (s.craving > 40 && p.activity != Types.Activity.SLEEP && now - s.lastCopingMinute > 2 * Sim.DAY_MINUTES && sim.rng.chance(0.4)) {
            s.lastCopingMinute = now;
            s.copingMoments++;
            Personality per = p.mind.personality;
            double care = per == null ? 50 : per.caretaking;
            double humour = per == null ? 50 : per.humor;
            double prayer = per == null ? 50 : per.prayer;
            double roll = sim.rng.nextDouble() * (care + humour + prayer);
            if (roll < care) {
                Person needy = sim.findStrugglingPerson(p);
                if (needy != null) {
                    needy.changeAffinity(p.id, 3);
                    p.changeAffinity(needy.id, 2);
                    sim.log(now, EventLog.SOCIAL, p.id,
                            p.firstName + " is craving a cigarette so badly her hands shake — so she goes and sits with "
                            + needy.firstName + " instead, and looks after " + Phrasing.obj(needy) + " for a while.");
                } else {
                    p.mind.stress = Mind.clamp(p.mind.stress - 5);
                    // v1.8.12 W8 (uniqueness TIER 1): this was one fixed
                    // string firing every ~2 days — a single base that
                    // repeats within 7 days by pigeonhole. Three wordings
                    // through pickLogOrNull; null skips the line.
                    sim.logIfPresent(now, EventLog.MIND, p.id, Phrasing.pickLogOrNull(sim,
                            p.firstName + " wants a cigarette more than anything. She braids grass until her hands stop shaking, and gets on with the day.",
                            p.firstName + " wants a cigarette more than anything. She counts her breaths until the craving passes, and gets on with the day.",
                            p.firstName + " wants a cigarette more than anything. She finds something to do with her hands until her hands stop shaking."));
                }
            } else if (roll < care + humour) {
                p.mind.stress = Mind.clamp(p.mind.stress - 8);
                sim.logIfPresent(now, EventLog.MIND, p.id, Phrasing.pickLogOrNull(sim,
                        p.firstName + " makes a joke about wanting a cigarette — \"I'd trade the whole island for one drag\" — and everyone laughs, including her.",
                        p.firstName + " makes a joke about wanting a cigarette — \"Somewhere out there is a cigarette with my name on it\" — and the camp laughs with her.",
                        p.firstName + " makes a joke about wanting a cigarette, something about trading the raft for a pack, and everyone laughs, including her."));
            } else {
                p.mind.stress = Mind.clamp(p.mind.stress - 6);
                p.mind.hope = Mind.clamp(p.mind.hope + 3);
                sim.logIfPresent(now, EventLog.MIND, p.id, Phrasing.pickLogOrNull(sim,
                        p.firstName + " prays through the craving, quietly, until it loosens its grip a little.",
                        p.firstName + " closes her eyes and prays through the craving until the wanting eases, just a little.",
                        p.firstName + " prays through the craving, slow and quiet, and the craving lets go of her for a while."));
            }
        }
        // A craving thought, in her own voice, at most every two days.
        // v1.7.3 sleep coherence: a sleeping person has no thoughts.
        // v1.7.3 uniqueness: the thought must never repeat verbatim
        // in her stored thoughts (ProbeV162Uniqueness counts exact
        // duplicates there) — with only 3 variants a random pick
        // repeats within a month, so pick from the variants NOT
        // already in her thoughts, and skip the line entirely if
        // every variant is already there. Skipping beats repeating:
        // the craving still works on her stress and will through the
        // hourly path; only this one line is withheld.
        if (s.craving > 60 && p.activity != Types.Activity.SLEEP && now - s.lastCravingThoughtMinute > 2 * Sim.DAY_MINUTES && sim.rng.chance(0.5)) {
            s.lastCravingThoughtMinute = now;
            String text = freshCravingThought(sim, p);
            if (text != null) {
                p.mind.thoughts.add(new Thought(now, p.id, "supplies", text, -0.5));
                while (p.mind.thoughts.size() > 50) p.mind.thoughts.remove(0);
                p.mind.willToLive = Mind.clamp(p.mind.willToLive - 0.5);
                sim.log(now, EventLog.THOUGHT, p.id, text);
            }
        }
        // Easing: it does ease, over weeks — it just never finishes.
        if (days >= 21 && !s.easingLogged) {
            s.easingLogged = true;
            sim.log(now, EventLog.HEALTH, p.id,
                    "Three weeks without a cigarette. Rosa still wants one, but the cravings are easing, a little — they do not own the whole day any more.");
        }
        if (days >= 45 && !s.easedLogged) {
            s.easedLogged = true;
            sim.log(now, EventLog.HEALTH, p.id,
                    "Rosa still reaches for a cigarette that is not there sometimes, and still snaps when the craving catches her off guard — but the worst of it has passed.");
        }
    }

    /**
     * v1.7.3 uniqueness: pick a craving line Rosa has not already
     * thought (not currently in her stored thoughts), or null when
     * every variant is already there — the caller skips the line
     * rather than repeating one. The stored list is capped at 50,
     * so a variant that has scrolled out may return later; the
     * probe's window is the same stored list, so that is consistent.
     */
    private static String freshCravingThought(Sim sim, Person p) {
        String[] variants = {
            "I would give anything for a cigarette. Anything. My hands keep reaching for the pocket and there is nothing there.",
            "The craving is like a toothache in my whole body. I keep thinking about my kids, and then I keep thinking about a cigarette, and I hate that order.",
            "One more cigarette. That's all I want. And then never again. I know it is a lie and I want it anyway.",
            "My mouth tastes like ash and I have not smoked in days. I keep catching myself patting my pockets.",
            "I dreamed about a cigarette last night. I woke up angry at the dream for ending.",
            "If I had one cigarette I would smoke it slow, down to the filter, and then I would want another. That is the whole truth.",
            "The kids would be ashamed of me if they knew how much I want one. I want one anyway.",
            "I keep telling myself the craving is the cigarettes leaving my body. It does not feel like leaving. It feels like staying.",
        };
        java.util.List<String> fresh = new java.util.ArrayList<>();
        for (String v : variants) {
            boolean used = false;
            for (Thought t : p.mind.thoughts) {
                if (v.equals(t.text)) { used = true; break; }
            }
            if (!used) fresh.add(v);
        }
        if (fresh.isEmpty()) return null;
        return fresh.get(sim.rng.nextInt(fresh.size()));
    }

    // ------------------------------------------------------------ Frank

    /** Frank's uncontrolled-diabetes arc, hourly: blood sugar swings,
     *  and a crisis that has steadied can ease again. */
    private void frankHourly(Sim sim, Person p, SlowState s) {
        if (!p.diabetic || p.metforminPills > 0) return;
        if (s.pillsOutMinute < 0) s.pillsOutMinute = sim.elapsedMinutes;
        // Without metformin the sugar swings: a random walk on top of
        // the slow pull in Agent.updateVitals, and a fasting drop when
        // he has not eaten. Meals spike it (see noteMeal).
        p.body.bloodSugar = Body.clamp(p.body.bloodSugar + sim.rng.nextGaussian() * 9, 40, 320);
        if (p.body.hunger < 40) p.body.bloodSugar = Body.clamp(p.body.bloodSugar - 2, 40, 320);
        if (p.body.bloodSugar < s.sugarMin) s.sugarMin = p.body.bloodSugar;
        if (p.body.bloodSugar > s.sugarMax) s.sugarMax = p.body.bloodSugar;
        // A crisis that has steadied can ease: the Agent code only ever
        // grows a crisis, so the recovery lives here.
        BodyCondition crisis = p.body.getCondition(Types.ConditionType.DIABETIC_CRISIS);
        if (crisis != null && p.body.bloodSugar >= 70 && p.body.bloodSugar <= 200) {
            crisis.severity -= 0.05;
            if (crisis.severity <= 0) {
                p.body.removeCondition(Types.ConditionType.DIABETIC_CRISIS);
                s.crisisActive = false;
                // v1.8.12 W8 (W1 leftover, at-sea guard): the recovery is
                // physiology and happens at sea too, but the camp cannot
                // see it — no line while he is away.
                if (!Escape.isAway(sim, p.id)) {
                    sim.log(sim.elapsedMinutes, EventLog.HEALTH, p.id,
                            "Frank's blood sugar has steadied for now. The confusion and the sweating have eased.");
                }
            }
        }
    }

    /** Frank's uncontrolled-diabetes arc, daily: feet, eyes, kidneys. */
    private void frankDaily(Sim sim, Person p, SlowState s) {
        if (!p.diabetic) return;
        long now = sim.elapsedMinutes;
        // v1.8.12 W8 (W1 leftover, at-sea guard): the pills are a camp
        // resource — at sea Frank does not have them, so he spends none
        // and the camp logs none of the pill/crisis lines for him. The
        // body damage below is his own physiology and continues at sea.
        if (!Escape.isAway(sim, p.id)) {
            if (p.metforminPills > 0) {
                // One pill a day — the daily dose, not just a rescue when
                // the sugar is already out of range (the Agent block still
                // spends a pill to rescue a bad swing). Four pills last
                // about four days: that is the "few days of medicine" the
                // group came ashore with.
                p.metforminPills--;
                if (p.metforminPills == 0) s.pillsOutMinute = now;
                return;
            }
            if (s.pillsOutMinute < 0) s.pillsOutMinute = now;
            if (!s.pillsOutLogged) {
                s.pillsOutLogged = true;
                sim.log(now, EventLog.HEALTH, p.id,
                        "Frank has taken his last metformin pill. From here on, his blood sugar is on its own.");
            }
            // Crisis onsets (edge detector — the Agent code adds the
            // condition; this counts it and names the risk).
            boolean crisisNow = p.body.hasCondition(Types.ConditionType.DIABETIC_CRISIS);
            if (crisisNow && !s.crisisActive) {
                s.crisisActive = true;
                s.crisisCount++;
                frankCrises++;
                sim.log(now, EventLog.HEALTH, p.id,
                        "Frank's blood sugar has run out of control again — confused, sweating, shaking. Without metformin this will keep happening.");
            } else if (!crisisNow) {
                s.crisisActive = false;
            }
        }
        // Feet: sores that will not heal, then feet that barely carry him.
        p.body.damagePart(BodyPart.FOOT_LEFT, 0.08);
        p.body.damagePart(BodyPart.FOOT_RIGHT, 0.08);
        for (BodyPart toe : BodyPart.ALL) {
            if ("toe".equals(toe.category)) p.body.damagePart(toe, 0.02);
        }
        double feet = Math.min(p.body.partCondition(BodyPart.FOOT_LEFT),
                p.body.partCondition(BodyPart.FOOT_RIGHT));
        if (feet < 85 && s.footStage < 1) {
            s.footStage = 1;
            sim.log(now, EventLog.HEALTH, p.id,
                    "Frank's feet ache all the time now, and the skin is thin and sore. His diabetes is eating at his feet from the inside.");
        } else if (feet < 70 && s.footStage < 2) {
            s.footStage = 2;
            sim.log(now, EventLog.HEALTH, p.id,
                    "Frank has sores on his feet that will not heal. He wraps his feet in cloth and tries not to think about what happens if the sores turn.");
        } else if (feet < 50 && s.footStage < 3) {
            s.footStage = 3;
            sim.log(now, EventLog.HEALTH, p.id,
                    "Frank can barely walk now. His feet are a mess of sores, and every step hurts.");
        }
        // Eyes: the world goes soft at the edges. He has no glasses —
        // there is nothing to correct this with.
        p.body.damagePart(BodyPart.EYE_LEFT, 0.05);
        p.body.damagePart(BodyPart.EYE_RIGHT, 0.05);
        double eyes = Math.min(p.body.partCondition(BodyPart.EYE_LEFT),
                p.body.partCondition(BodyPart.EYE_RIGHT));
        if (eyes < 90 && s.visionStage < 1) {
            s.visionStage = 1;
            sim.log(now, EventLog.HEALTH, p.id,
                    "Frank's vision is blurring at the edges. He holds things at arm's length to read them — and he has no glasses to help.");
        } else if (eyes < 75 && s.visionStage < 2) {
            s.visionStage = 2;
            sim.log(now, EventLog.HEALTH, p.id,
                    "Frank can barely make out faces across the fire now. His sight is going, and there is nothing on this island that can bring it back.");
        }
        // Kidneys: the slow fuse. Organs.tick does the failing once
        // they are hurt — this is what hurts them.
        p.body.damagePart(BodyPart.KIDNEYS, 0.12);
        double kidneys = p.body.partCondition(BodyPart.KIDNEYS);
        if (kidneys < 60 && s.kidneyStage < 1) {
            s.kidneyStage = 1;
            sim.log(now, EventLog.HEALTH, p.id,
                    "Frank is up in the night to pass water, and thirsty no matter how much he drinks. His kidneys are struggling.");
        }
    }

    // ------------------------------------------------------------ daily

    /** One sim-day: ledgers decay, deficiencies declare themselves, the
     *  red tide rolls, and the two addiction arcs step. Called from
     *  {@code Sim.daily()} (hook at the end of the method). */
    public void tickDaily(Sim sim) {
        long now = sim.elapsedMinutes;
        redTideDaily(sim);
        for (Person p : sim.people) {
            if (!p.alive || p.ageYears == 0) continue;
            SlowState s = stateFor(p);
            // Vitamin C: a day with no fruit spends the store. At
            // ~1 a day, a full store lasts about eleven weeks without
            // fruit — scurvy is a second-month illness, as it should be.
            if (s.fruitMealsToday == 0) s.vitC = Body.clamp(s.vitC - 1.0, 0, 100);
            s.fruitMealsToday = 0;
            s.salt = Body.clamp(s.salt - 0.4, 0, 100);
            s.iodine = Body.clamp(s.iodine - 0.3, 0, 100);
            // Scurvy declares itself once the store is nearly gone.
            if (s.vitC < 15 && !p.body.hasCondition(Types.ConditionType.SCURVY)) {
                p.body.addCondition(new BodyCondition(Types.ConditionType.SCURVY, null, 15, now,
                        "months without fruit — scurvy"));
                scurvyCases++;
                sim.log(now, EventLog.HEALTH, p.id, Maturity.var(sim,
                        p.firstName + "'s gums are bleeding when " + Phrasing.subj(p) + " chews, and " + Phrasing.poss(p) + " teeth feel loose. It has been months without fruit — this is scurvy.",
                        p.firstName + " has scurvy. " + Phrasing.possCap(p) + " gums bleed, old cuts have opened up again, and " + Phrasing.subj(p) + " is tired all the time.",
                        p.firstName + " is coming down with scurvy — bleeding gums, loose teeth, exhaustion. " + Phrasing.subjCap(p) + " needs fruit, and soon."));
            }
            // Salt deficiency declares itself.
            if (s.salt < 30 && !p.body.hasCondition(Types.ConditionType.SALT_DEFICIENCY)) {
                p.body.addCondition(new BodyCondition(Types.ConditionType.SALT_DEFICIENCY, null, 10, now,
                        "too little salt — cramps and weakness"));
                sim.log(now, EventLog.HEALTH, p.id,
                        p.firstName + " is cramping all over and weak as a kitten. " + Phrasing.subjCap(p) + " has sweated out more salt than " + Phrasing.subj(p) + " has eaten in weeks.");
            }
            // Iodine deficiency declares itself as goitre.
            if (s.iodine < 25 && !p.body.hasCondition(Types.ConditionType.GOITRE)) {
                p.body.addCondition(new BodyCondition(Types.ConditionType.GOITRE, null, 10, now,
                        "iodine deficiency — goitre"));
                sim.log(now, EventLog.HEALTH, p.id,
                        p.firstName + " has a swelling at the front of " + Phrasing.poss(p) + " neck, and " + Phrasing.subj(p) + " is tired all the time. Too long without shellfish or fish.");
            }
            // Parasites are treatable where the knowledge exists: a
            // bitter herb tea, from someone who knows plants or healing.
            treatParasitesDaily(sim, p);
            rosaDaily(sim, p, s);
            frankDaily(sim, p, s);
        }
        iodineBabyDaily(sim);
    }

    /** Herb treatment for parasites: one herb, a knowledgeable treater,
     *  and the infection is marked treated and knocked back — the
     *  Disease progression then does the rest. */
    private void treatParasitesDaily(Sim sim, Person p) {
        Disease.Infection inf = parasiteInfection(sim, p);
        if (inf == null || !inf.manifested) return;
        if (sim.island.resource(Types.Resource.HERBS) < 1) return;
        boolean knowledgeable = p.skill(Types.Skill.PLANT_KNOWLEDGE) >= 10
                || p.skill(Types.Skill.HEALING) >= 10;
        if (!knowledgeable) {
            for (Person q : sim.people) {
                if (!q.alive || q.ageYears == 0) continue;
                if (q.location == p.location
                        && (q.skill(Types.Skill.PLANT_KNOWLEDGE) >= 10
                        || q.skill(Types.Skill.HEALING) >= 10)) {
                    knowledgeable = true;
                    break;
                }
            }
        }
        if (!knowledgeable) return;
        BodyCondition cond = p.body.getCondition(Types.ConditionType.PARASITES);
        if (cond != null && cond.treated) return; // already being treated
        sim.island.addResource(Types.Resource.HERBS, -1);
        inf.severity = Math.max(0, inf.severity - 12);
        if (cond != null) cond.treated = true;
        sim.log(sim.elapsedMinutes, EventLog.HEALTH, p.id,
                p.firstName + " drank a bitter herb tea for the worms in " + Phrasing.poss(p) + " gut. It tastes foul — and it is working, slowly.");
    }

    /** Red-tide seasons: blooms start in warm water and run a week or
     *  three. The hot season blooms most; the dry season least. */
    private void redTideDaily(Sim sim) {
        long now = sim.elapsedMinutes;
        if (bloomActive) {
            bloomDaysLeft--;
            if (bloomDaysLeft <= 0) {
                bloomActive = false;
                bloomKnown = false;
                if (now - lastBloomLogMinute > Sim.DAY_MINUTES) {
                    lastBloomLogMinute = now;
                    sim.log(now, EventLog.WEATHER, -1,
                            "The red in the water has faded. The sea looks like itself again — but nobody is rushing to eat shellfish just yet.");
                }
            }
            return;
        }
        double chance;
        switch (Seasons.seasonIndex(sim)) {
            case 1: chance = 0.008; break; // hot season
            case 0: chance = 0.004; break; // wet season
            case 3: chance = 0.003; break; // storm season
            default: chance = 0.002; break; // dry season
        }
        if (!sim.rng.chance(chance)) return;
        bloomActive = true;
        bloomDaysLeft = sim.rng.nextInt(7, 21);
        bloomCount++;
        // Sophie notices everything — she usually spots it first.
        Person sophie = sim.getPerson(9);
        if (sophie != null && sophie.alive && sim.rng.chance(0.7)) {
            bloomKnown = true;
            sim.log(now, EventLog.WEATHER, sophie.id,
                    "Sophie is staring at the shallows. \"The water's gone red,\" she says. \"Like rust. Don't eat the shellfish — not while it looks like that.\"");
        }
    }

    /** Iodine-poor pregnancies: a baby born while the mother is
     *  iodine-deficient is flagged — small, and slow to thrive — and
     *  the flag lifts if she recovers while the baby is still small. */
    private void iodineBabyDaily(Sim sim) {
        for (Person baby : sim.people) {
            if (!baby.alive || baby.ageYears != 0) continue;
            Person mother = sim.getPerson(baby.motherId);
            if (mother == null || !mother.alive) continue;
            SlowState ms = stateFor(mother);
            boolean flagged = iodineImpairedBabies.contains(baby.id);
            if (ms.iodine < 25 && !flagged && baby.ageDays < 365) {
                iodineImpairedBabies.add(baby.id);
                sim.log(sim.elapsedMinutes, EventLog.HEALTH, baby.id,
                        baby.firstName + " seems small and slow to thrive. " + mother.firstName
                        + " has had almost no shellfish or fish to eat, and it shows in the baby.");
            } else if (ms.iodine > 45 && flagged) {
                iodineImpairedBabies.remove(Integer.valueOf(baby.id));
                sim.log(sim.elapsedMinutes, EventLog.HEALTH, baby.id,
                        baby.firstName + " is catching up at last, now that " + mother.firstName
                        + " is eating properly again.");
            }
        }
    }

    // ------------------------------------------------------------ reads

    /**
     * How fast this person's parts heal right now, 0.25..1.0. Scurvy
     * halves it; uncontrolled diabetes slows it to 0.6. Read by
     * {@link PartHealing} and by the cut branch in {@link Agent}.
     */
    public double healRateFactor(Person p) {
        double f = 1.0;
        if (p.body.hasCondition(Types.ConditionType.SCURVY)) f *= 0.5;
        if (p.diabetic && p.metforminPills <= 0) f *= 0.6;
        return Math.max(0.25, f);
    }

    /** Is a red-tide bloom running right now? */
    public boolean isBloomActive() {
        return bloomActive;
    }

    /** Plain-language slow-sickness line for the person page. */
    public String summary(Sim sim, Person p) {
        SlowState s = states.get(p.id);
        if (s == null) return "";
        StringBuilder sb = new StringBuilder();
        sb.append("Vitamin C ").append((int) s.vitC).append("%, salt ")
                .append((int) s.salt).append("%, iodine ").append((int) s.iodine).append("%.");
        if (p.smoker && p.cigarettes == 0) {
            sb.append(" Craving ").append((int) s.craving).append("% — ")
                    .append(s.argumentsCaused).append(" craving argument(s).");
        }
        if (p.diabetic && p.metforminPills <= 0) {
            sb.append(" Uncontrolled diabetes, ").append(uncontrolledDays(sim, p))
                    .append(" day(s) without metformin.");
        }
        if (bloomActive) sb.append(" Red tide in the sea — shellfish are poisonous.");
        if (iodineImpairedBabies.contains(p.id)) sb.append(" Born small after an iodine-poor pregnancy.");
        return sb.toString();
    }

    /** Days this diabetic has been without metformin (0 while supplied). */
    public long uncontrolledDays(Sim sim, Person p) {
        SlowState s = states.get(p.id);
        if (s == null || s.pillsOutMinute < 0) return 0;
        return (sim.elapsedMinutes - s.pillsOutMinute) / Sim.DAY_MINUTES;
    }

    // ------------------------------------------------------------- persistence

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        Map<String, Object> st = new HashMap<>();
        for (Map.Entry<Integer, SlowState> e : states.entrySet()) {
            st.put(String.valueOf(e.getKey()), e.getValue().toJson());
        }
        m.put("states", st);
        m.put("bloomActive", bloomActive);
        m.put("bloomDaysLeft", bloomDaysLeft);
        m.put("bloomKnown", bloomKnown);
        m.put("bloomCount", bloomCount);
        m.put("lastBloomLogMinute", lastBloomLogMinute);
        m.put("scurvyCases", scurvyCases);
        m.put("parasiteCases", parasiteCases);
        m.put("redTidePoisonings", redTidePoisonings);
        m.put("rosaArguments", rosaArguments);
        m.put("frankCrises", frankCrises);
        List<Object> babies = new ArrayList<>();
        for (int id : iodineImpairedBabies) babies.add(id);
        m.put("iodineImpairedBabies", babies);
        return m;
    }

    public void fromJson(Map<String, Object> m) {
        states.clear();
        for (Map.Entry<String, Object> e : Json.obj(m, "states").entrySet()) {
            try {
                if (e.getValue() instanceof Map) {
                    states.put(Integer.parseInt(e.getKey()),
                            SlowState.fromJson((Map<String, Object>) e.getValue()));
                }
            } catch (Exception ignored) {
                // A bad per-person entry is dropped, not fatal.
            }
        }
        bloomActive = Json.bool(m, "bloomActive", false);
        bloomDaysLeft = Json.integer(m, "bloomDaysLeft", 0);
        bloomKnown = Json.bool(m, "bloomKnown", false);
        bloomCount = Json.integer(m, "bloomCount", 0);
        lastBloomLogMinute = Json.lng(m, "lastBloomLogMinute", -100000);
        scurvyCases = Json.integer(m, "scurvyCases", 0);
        parasiteCases = Json.integer(m, "parasiteCases", 0);
        redTidePoisonings = Json.integer(m, "redTidePoisonings", 0);
        rosaArguments = Json.integer(m, "rosaArguments", 0);
        frankCrises = Json.integer(m, "frankCrises", 0);
        iodineImpairedBabies.clear();
        for (Object o : Json.list(m, "iodineImpairedBabies")) {
            if (o instanceof Number) iodineImpairedBabies.add(((Number) o).intValue());
        }
    }
}
