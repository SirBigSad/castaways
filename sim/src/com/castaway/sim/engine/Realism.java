package com.castaway.sim.engine;

/**
 * v2.0 behaviour pass (Pedro, 2026-12-09): small, shared rules that make
 * the camp act like people — sleep at night, keep the fire, do what you
 * said you would. No RNG of its own.
 */
public final class Realism {
    private Realism() {}

    /** Nine at night to five in the morning. */
    static boolean isDeepNight(Sim sim) {
        int h = sim.hourOfDay();
        return h >= 21 || h < 5;
    }

    /** Minutes from now until about half past five. */
    static int minutesToDawn(Sim sim) {
        int nowMin = sim.minuteOfDay();
        int dawn = 5 * 60 + 30;
        int m = nowMin >= 21 * 60 ? (24 * 60 - nowMin) + dawn : dawn - nowMin;
        return Math.max(90, m);
    }

    /** Embers under the ash: the fire burned down by itself within the last 16 hours. */
    static boolean hasEmbers(Sim sim) {
        long out = sim.island.fireBurnedOutMinute;
        return !sim.island.fireLit && out >= 0 && sim.elapsedMinutes - out < 16 * 60
                && !sim.island.storm;
    }

    /** The lit fire wants a hand: getting low, or dusk and not yet banked. */
    static boolean fireNeedsHand(Sim sim, Person p) {
        if (!sim.island.fireLit) return false;
        if (p.ageYears < 13 || p.body.energy <= 10) return false;
        if (sim.island.resource(Types.Resource.FIREWOOD) < 1) return false;
        int h = sim.hourOfDay();
        if (sim.island.fireFuel < 35) return true;
        return h >= 19 && h < 21 && sim.island.fireFuel < 85;
    }

    /** True when the camp has a pressing shared need — no fire, or less
     *  than half a meal a head in store. Idle musing waits. */
    static boolean campInNeed(Sim sim) {
        return !sim.island.fireLit
                || sim.island.totalMeals(sim.elapsedMinutes) * 2 < sim.aliveCount();
    }

    // ------------------------------------------------------------ promises

    static final long PROMISE_LIFE_MINUTES = 14 * 60;

    /** Record that p said, to listener, that they would do this. */
    static void promise(Sim sim, Person p, Types.Activity a, Person listener) {
        if (p == null || a == null) return;
        p.promiseActivity = a;
        p.promiseMinute = sim.elapsedMinutes;
        p.promiseToId = listener == null ? -1 : listener.id;
    }

    /** A promise not yet acted on and still fresh, if now is a sensible time for it. */
    static Types.Activity duePromise(Sim sim, Person p) {
        if (p.promiseActivity == null || p.promiseMinute < 0) return null;
        if (sim.elapsedMinutes - p.promiseMinute > PROMISE_LIFE_MINUTES) return null;
        Types.Activity a = p.promiseActivity;
        if (sim.isNight() && a != Types.Activity.MAKE_FIRE) return null;
        if (sim.island.storm && a != Types.Activity.MAKE_FIRE) return null;
        if (a == Types.Activity.MAKE_FIRE && sim.island.fireLit) return null;
        return a;
    }

    /** True once the person has set off to do what they promised. */
    static boolean promiseStarted(Person p) {
        return p.promiseActivity != null && p.promiseMinute <= -2;
    }

    /** Minute they set off, valid when {@link #promiseStarted}. */
    static long promiseStartMinute(Person p) {
        return -2 - p.promiseMinute;
    }

    /** Made, never started, and now too old to count. */
    static boolean promiseLapsed(Sim sim, Person p) {
        return p.promiseActivity != null && p.promiseMinute >= 0
                && sim.elapsedMinutes - p.promiseMinute > PROMISE_LIFE_MINUTES;
    }

    static void clearPromise(Person p) {
        p.promiseActivity = null;
        p.promiseMinute = -1;
        p.promiseToId = -1;
    }

    static int promiseMinutes(Types.Activity a) {
        switch (a) {
            case MAKE_FIRE: case COLLECT_WATER: return 45;
            case COLLECT_FIREWOOD: return 60;
            default: return 120;
        }
    }

    static String promiseDetail(Types.Activity a) {
        switch (a) {
            case MAKE_FIRE: return "tries to make a fire, as promised.";
            case COLLECT_WATER: return "goes for water, as promised.";
            case COLLECT_FIREWOOD: return "goes for dry wood, as promised.";
            case FISH: return "goes down to the shallows, as promised.";
            default: return "goes out for food, as promised.";
        }
    }

    // ------------------------------------------------------------ mourning

    /** The dead person this one is mourning: a partner, parent or child, or
     *  someone they were close to, lost in the last three weeks. Or null. */
    public static Person mourned(Sim sim, Person p) {
        Person best = null;
        for (Person d : sim.people) {
            if (d.alive || d.deathCause == null || d.id == p.id) continue;
            if (sim.elapsedMinutes - d.deathMinute > 21L * 1440) continue;
            boolean kin = d.id == p.partnerId || p.partnerId >= 0 && d.partnerId == p.id
                    || d.motherId == p.id || d.fatherId == p.id || p.motherId == d.id || p.fatherId == d.id;
            if (!kin && (p.affinityTo(d.id) < 60 || d.ageYears < 5)) continue; // friends, yes; the whole camp, no
            if (best == null || d.deathMinute > best.deathMinute) best = d;
        }
        return best;
    }

    /** How many "sat with" lines the log already holds for the last day. */
    static int comfortLinesToday(Sim sim) {
        int n = 0;
        for (EventLog.Entry e : sim.log.since(sim.elapsedMinutes - 1440)) {
            if (EventLog.SOCIAL.equals(e.category) && e.text.contains(" sat with ")) n++;
        }
        return n;
    }

    /** Mood follows circumstance. Hope, morale and stress are pulled a
     *  little each day toward where this person's life actually stands,
     *  so a camp in mourning is not at hope 100. (Measured: hope and
     *  morale sat at 100 for everyone two days after a death.) */
    static void settleMoods(Sim sim) {
        boolean fed = sim.island.totalMeals(sim.elapsedMinutes) >= sim.aliveCount();
        for (Person p : sim.people) {
            if (!p.alive || p.departed || p.ageYears < 4) continue;
            Mind m = p.mind;
            double base = 36 + (sim.island.fireLit ? 6 : -6) + (fed ? 6 : -8) + (sim.island.hasShelter() ? 4 : -4);
            Person lost = mourned(sim, p);
            if (lost != null) {
                long days = (sim.elapsedMinutes - lost.deathMinute) / 1440;
                boolean kin = lost.id == p.partnerId || lost.motherId == p.id || lost.fatherId == p.id
                        || p.motherId == lost.id || p.fatherId == lost.id;
                base -= (kin ? 34 : 16) * Math.max(0.2, 1 - days / 21.0);
            }
            if (p.body.overallHealth() < 60 || Pain.needsRest(p)) base -= 10;
            if (p.body.hunger < 30) base -= 8;
            if (PairFormation.livingPartner(sim, p) != null) base += 6;
            base += (m.personality == null ? 0 : (m.personality.faith - 50) * 0.08) + ((p.id * 37) % 13 - 6);
            base = Body.clamp(base, 8, 88);
            m.hope = Mind.clamp(m.hope + 0.35 * (base - m.hope));
            m.morale = Mind.clamp(m.morale + 0.35 * (base + 3 - m.morale));
            m.stress = Mind.clamp(m.stress + 0.35 * (stressRest(sim, p) - m.stress));
            // Will to live cannot sit at 100 while hope is middling: it
            // eases down toward what hope supports (never pushed up here).
            double willCap = 52 + m.hope * 0.5;
            if (m.willToLive > willCap) m.willToLive = Mind.clamp(m.willToLive - 0.15 * (m.willToLive - willCap));
        }
    }

    /** A fever or a gut illness bad enough to keep someone lying down. */
    static boolean tooSickToWork(Person p) {
        for (BodyCondition c : p.body.conditions) {
            if (c.severity < 30) continue;
            if (c.type == Types.ConditionType.FEVER || c.type == Types.ConditionType.ILLNESS
                    || c.type == Types.ConditionType.FOOD_POISONING) return true;
        }
        return false;
    }

    /** A hand or arm hurt badly enough that it cannot grip or pull. */
    static boolean badHand(Person p) {
        for (BodyCondition c : p.body.conditions) {
            if (c.part == null || c.severity < 25 || WoundCare.isInsectBite(c)) continue;
            String part = c.part.name();
            if (!(part.startsWith("HAND") || part.startsWith("ARM"))) continue;
            if (c.type == Types.ConditionType.CUT || c.type == Types.ConditionType.BURN
                    || c.type == Types.ConditionType.FRACTURE || c.type == Types.ConditionType.SPRAIN
                    || c.type == Types.ConditionType.BITE || c.type == Types.ConditionType.INFECTION
                    || c.type == Types.ConditionType.BLISTER) return true;
        }
        return false;
    }

    /** The first day on which anyone would think of doing this. */
    static int earliestDay(Types.Activity a) {
        switch (a) {
            case MAKE_CLOTHES: case MAKE_SALT: case TEACH: case TEND_FARM: return 10;
            case PLANT_TREE: case LEAD: return 6;
            case DRY_FOOD: return 3; // drying is what stops the first surplus rotting
            case MAKE_TOOL: case BUILD_COLLECTOR: case HUNT: case SWIM: return 2;
            default: return 0;
        }
    }

    /** Things that are done at camp, by the fire and the shelter. */
    static boolean campActivity(Types.Activity a) {
        switch (a) {
            case SLEEP: case EAT: case DRINK: case COOK: case TEND_FIRE: case MAKE_FIRE: case DRY_FOOD:
            case MAKE_TOOL: case MAINTAIN: case BUILD_SHELTER: case CARE_FOR_BABY: case TEACH: case MAKE_SALT:
            case MAKE_CLOTHES: case TEND_WOUND: case TREAT_TOOTH: case LEAD: case DIG_LATRINE:
            case BUILD_COLLECTOR: case BUILD_RAFT: case GIVE_BIRTH: case SOCIALIZE: case COMFORT: case REST:
            case IDLE: case WITHDRAWN: case ARGUE: case WATCH_SEA: case SWIM: case MAKE_SOS:
                return true;
            default: return false;
        }
    }

    /**
     * Where a job is done, decided when it is started, so the person is
     * really there for as long as it takes. People know their island:
     * fruit from the best grove for the walk, water from the spring when
     * the stream is low, deadwood from the deep jungle when the near
     * woods are bare. Nobody sets out on a long walk late in the day.
     */
    static Types.Place workPlace(Sim sim, Person p, Types.Activity a) {
        boolean late = sim.hourOfDay() >= 15 || sim.isNight();
        switch (a) {
            case FORAGE: {
                Types.Place g = sim.forest.bestGround(sim, p);
                return g == null ? Types.Place.JUNGLE : g;
            }
            case COLLECT_FIREWOOD:
                if (!late && sim.forest.fallenWood < 3 && sim.forest.fallenWoodDeep >= 3
                        && sim.island.isDiscovered(Types.Place.DEEP_JUNGLE)) return Types.Place.DEEP_JUNGLE;
                return Types.Place.JUNGLE;
            case COLLECT_WATER:
                if (!late && sim.water.collectChance(sim) < 1.0) {
                    if (sim.island.isDiscovered(Types.Place.SPRING)) return Types.Place.SPRING;
                    if (sim.island.isDiscovered(Types.Place.FALLS)) return Types.Place.FALLS;
                }
                return Types.Place.STREAM;
            case HUNT: case GATHER_HERBS: case EXPLORE: case PLANT_TREE: return Types.Place.JUNGLE;
            case TEND_FARM: return Types.Place.VALLEY;
            case FISH: return Types.Place.BEACH;
            default: return null;
        }
    }

    static boolean hardWork(Types.Activity a) {
        switch (a) {
            case FORAGE: case FISH: case HUNT: case EXPLORE: case CLIMB: case SWIM: case BUILD_SHELTER:
            case BUILD_RAFT: case COLLECT_FIREWOOD: case COLLECT_WATER: case MAKE_TOOL: case DIG_LATRINE:
            case PLANT_TREE: case TEND_FARM: case BUILD_COLLECTOR:
                return true;
            default: return false;
        }
    }

    /** Jobs that need two working hands (foraging and herb-picking can be done with one). */
    static boolean handWork(Types.Activity a) {
        switch (a) {
            case FISH: case HUNT: case CLIMB: case BUILD_SHELTER: case BUILD_RAFT: case COLLECT_FIREWOOD:
            case MAKE_TOOL: case MAKE_CLOTHES: case DIG_LATRINE: case BUILD_COLLECTOR: case MAINTAIN:
                return true;
            default: return false;
        }
    }

    /** The stress a person's present situation warrants (5-85). */
    static double stressRest(Sim sim, Person p) {
        double s = 16 + ((p.id * 41) % 13 - 6);
        Person lost = mourned(sim, p);
        if (lost != null) {
            long days = (sim.elapsedMinutes - lost.deathMinute) / 1440;
            boolean kin = lost.id == p.partnerId || lost.motherId == p.id || lost.fatherId == p.id
                    || p.motherId == lost.id || p.fatherId == lost.id;
            s += (kin ? 24 : 11) * Math.max(0.2, 1 - days / 21.0);
        }
        if (p.body.overallHealth() < 60 || Pain.needsRest(p)) s += 10;
        if (p.body.hunger < 30) s += 12;
        if (!sim.island.fireLit) s += 6;
        if (sim.island.totalMeals(sim.elapsedMinutes) < sim.aliveCount()) s += 6;
        if (sim.island.storm) s += 8;
        if (p.pregnant) s += 5;
        for (Person k : sim.people) { // a sick or small child is a constant worry
            if (k.alive && (k.motherId == p.id || k.fatherId == p.id) && k.ageYears < 5) { s += 4; break; }
        }
        return Body.clamp(s, 5, 85);
    }

    /** The fear a person's present situation warrants. */
    static double fearRest(Sim sim, Person p) {
        double f = 6 + ((p.id * 53) % 9);
        if (sim.island.storm) f += 15;
        if (sim.isNight() && !sim.island.fireLit) f += 10;
        if (mourned(sim, p) != null) f += 5;
        if (p.body.overallHealth() < 50) f += 8;
        if (p.ageYears < 12) f += 4;
        return Body.clamp(f, 0, 70);
    }

    /** Liking fades toward the ordinary without fresh reasons: strong
     *  ties need upkeep, except between partners and close kin. */
    static void settleAffinities(Sim sim) {
        for (Person p : sim.people) {
            if (!p.alive || p.departed) continue;
            for (Person q : sim.people) {
                if (q.id == p.id || !q.alive) continue;
                boolean bound = q.id == p.partnerId || q.motherId == p.id || q.fatherId == p.id
                        || p.motherId == q.id || p.fatherId == q.id;
                double a = p.affinityTo(q.id);
                double rest = bound ? 60 : 22;
                if (a > rest) p.affinity.put(q.id, a - Math.min(a - rest, 0.012 * (a - rest) + 0.05));
            }
        }
    }

    /** Has anyone's visit to a grave already been written up today? */
    static boolean graveLineToday(Sim sim) {
        for (EventLog.Entry e : sim.log.since(sim.elapsedMinutes - 1440)) {
            if (EventLog.SOCIAL.equals(e.category) && (e.text.contains("'s grave and did no work")
                    || e.text.contains("'s grave again and stayed") || e.text.contains(" is buried."))) return true;
        }
        return false;
    }

    /** Does grief take this stretch of the day? Kin grieve harder and longer.
     *  A reproducible roll per person per three-hour stretch. */
    static boolean griefTakesThisHour(Sim sim, Person p, Person dead) {
        long days = (sim.elapsedMinutes - dead.deathMinute) / 1440;
        boolean kin = dead.id == p.partnerId || dead.motherId == p.id || dead.fatherId == p.id
                || p.motherId == dead.id || p.fatherId == dead.id;
        double share = (days < 4 ? 0.40 : days < 10 ? 0.22 : 0.08) * (kin ? 1.4 : 0.5);
        return IllnessToll.roll(sim, p, sim.elapsedMinutes / 180, 61) < share;
    }

    // ------------------------------------------------------------ who does the work

    /** Jobs each person brought home in the last five days (food, fire,
     *  water, shelter, craft entries in the log). Index = person id. */
    public static java.util.Map<Integer, Integer> contributions(Sim sim) {
        java.util.Map<Integer, Integer> c = new java.util.HashMap<>();
        for (EventLog.Entry e : sim.log.since(sim.elapsedMinutes - 5L * 1440)) {
            if (e.personId < 0) continue;
            String k = e.category;
            if (!(EventLog.FOOD.equals(k) || EventLog.FIRE.equals(k) || EventLog.WATER.equals(k)
                    || EventLog.SHELTER.equals(k) || EventLog.CRAFT.equals(k))) continue;
            c.merge(e.personId, 1, Integer::sum);
        }
        return c;
    }

    /** Fit to work: grown, here, not laid up, not far gone with child, not in mourning. */
    static boolean ableBodied(Sim sim, Person p) {
        if (!p.alive || p.departed || p.exiled || Escape.isAway(sim, p.id)) return false;
        if (p.ageYears < 16 || p.ageYears > 66) return false;
        if (p.pregnant && p.dueMinute - sim.elapsedMinutes < 90L * 1440) return false;
        if (Pain.needsRest(p) || p.body.overallHealth() < 55) return false;
        if (p.body.hasCondition(Types.ConditionType.FRACTURE) || p.body.hasCondition(Types.ConditionType.FEVER)
                || p.body.hasCondition(Types.ConditionType.ILLNESS)) return false;
        return mourned(sim, p) == null;
    }

    /** The one able adult who has brought home next to nothing while others
     *  carried the camp, or null when the work is shared fairly enough. */
    static Person shirker(Sim sim) {
        if (sim.dayNumber() < 10) return null;
        java.util.Map<Integer, Integer> c = contributions(sim);
        int max = 0, able = 0;
        Person low = null; int lowN = Integer.MAX_VALUE;
        for (Person p : sim.people) {
            if (!ableBodied(sim, p)) continue;
            able++;
            int n = c.getOrDefault(p.id, 0);
            if (n > max) max = n;
            if (n < lowN) { lowN = n; low = p; }
        }
        if (able < 4 || max < 6 || lowN > 1) return null;
        return low;
    }

    // ------------------------------------------------------------ daily ripples

    private static boolean said(Sim sim, int a, int b, long salt) {
        return (sim.dayNumber() + a * 3L + b * 5L + salt) % 7 == 0;
    }

    /** Once a day: what people did today changes how others feel about them. */
    static void tickDaily(Sim sim) {
        long now = sim.elapsedMinutes;
        java.util.Set<Integer> fedCamp = new java.util.HashSet<>();
        for (EventLog.Entry e : sim.log.since(now - 1440)) {
            if (e.personId >= 0 && EventLog.FOOD.equals(e.category)
                    && !e.text.contains("nothing") && !e.text.contains("empty")) fedCamp.add(e.personId);
        }
        // Someone laid up is fed by particular people — and remembers who.
        for (Person laid : sim.people) {
            if (!laid.alive || laid.departed || laid.ageYears < 13) continue;
            BodyCondition fx = laid.body.getCondition(Types.ConditionType.FRACTURE);
            boolean down = Pain.needsRest(laid) || fx != null || laid.body.overallHealth() < 45;
            if (!down) continue;
            long downDays = fx == null ? 0 : (now - fx.onsetMinute) / 1440;
            for (int wid : fedCamp) {
                Person w = sim.getPerson(wid);
                if (w == null || !w.alive || w.id == laid.id) continue;
                if (said(sim, laid.id, w.id, 1)) {
                    laid.mind.rememberEvent(w.firstName + " kept bringing food back while I could not get up.",
                            Memory.KINDNESS_RECEIVED, 45, now, w.id);
                    laid.changeAffinity(w.id, 2);
                }
                if (downDays > 10 && w.mind.agreeableness < 45 && said(sim, w.id, laid.id, 3)) {
                    w.mind.rememberEvent("I have been carrying " + laid.firstName + "'s share for days now.",
                            Memory.CONFLICT, 30, now, laid.id);
                }
            }
        }
        settleCouples(sim);
        settleMoods(sim);
        settleAffinities(sim);
        // Someone fit who brings nothing home gets noticed by those who do.
        Person idle = shirker(sim);
        if (idle != null) {
            for (int wid : fedCamp) {
                Person w = sim.getPerson(wid);
                if (w == null || !w.alive || w.id == idle.id || !said(sim, w.id, idle.id, 5)) continue;
                w.mind.rememberEvent("I have not seen " + idle.firstName + " bring anything back all week.",
                        Memory.CONFLICT, 35, now, idle.id);
                w.changeAffinity(idle.id, -2);
            }
        }
    }

    /** v2.0 realism: on a small island, free adults who like each other
     *  do not stay single for a decade. A free man and woman who have
     *  got on well for months settle together, quietly — on average
     *  within a year or so. (Measured before: three fertile women and
     *  three men, no couple for eight years.) Hash roll, no RNG. */
    private static void settleCouples(Sim sim) {
        if (sim.dayNumber() < 150) return;
        for (Person w : sim.people) {
            if (!w.alive || w.departed || w.exiled || !w.female || w.ageYears < 18) continue;
            if (!PairFormation.freeToPair(sim, w) || Escape.isAway(sim, w.id)) continue;
            Person best = null;
            for (Person m : sim.people) {
                if (!m.alive || m.departed || m.exiled || m.female || m.ageYears < 18) continue;
                if (!PairFormation.freeToPair(sim, m) || Escape.isAway(sim, m.id)) continue;
                if (Math.abs(m.ageYears - w.ageYears) > 22) continue;
                if (m.motherId == w.id || w.motherId == m.id || w.fatherId == m.id) continue;
                if (m.motherId >= 0 && m.motherId == w.motherId) continue;
                if (m.fatherId >= 0 && m.fatherId == w.fatherId) continue;
                // Liking now settles toward ~22 unless kept up, so "got on
                // well" has to sit just above that; in a small group, where
                // there are few to choose from, a little lower still.
                double need = sim.aliveCount() <= 12 ? 23 : 26;
                if (w.affinityTo(m.id) < need || m.affinityTo(w.id) < need) continue;
                if (best == null || w.affinityTo(m.id) > w.affinityTo(best.id)) best = m;
            }
            if (best == null) continue;
            if (IllnessToll.roll(sim, w, sim.dayNumber() * 131L + best.id, 73) >= 0.004) continue;
            w.partnerId = best.id;
            best.partnerId = w.id;
            w.changeAffinity(best.id, 8);
            best.changeAffinity(w.id, 8);
            sim.log(sim.elapsedMinutes, EventLog.SOCIAL, w.id,
                    w.firstName + " and " + best.firstName + " have been spending their evenings together for a long while now. "
                    + "Today they moved their bedding side by side, and nobody in camp was surprised.");
        }
    }

    // ------------------------------------------------------------ the evening meal

    private static String names(java.util.List<String> n) {
        if (n.size() == 1) return n.get(0);
        if (n.size() == 2) return n.get(0) + " and " + n.get(1);
        return n.get(0) + ", " + n.get(1) + " and " + n.get(2);
    }

    /** At dusk the camp comes together, and the log says how it was: who
     *  fed them today, who was missing, what hung over the meal. Built
     *  only from what happened. One line a day. */
    static void eveningGathering(Sim sim) {
        long now = sim.elapsedMinutes;
        int present = 0;
        java.util.List<String> providers = new java.util.ArrayList<>(), laidUp = new java.util.ArrayList<>();
        java.util.Set<Integer> seen = new java.util.HashSet<>();
        for (EventLog.Entry e : sim.log.since(now - 14 * 60)) {
            if (e.personId < 0 || !EventLog.FOOD.equals(e.category)) continue;
            if (e.text.contains("nothing") || e.text.contains("empty") || !seen.add(e.personId)) continue;
            Person w = sim.getPerson(e.personId);
            if (w != null && w.alive && providers.size() < 3) providers.add(w.firstName);
        }
        Person lost = null;
        for (Person p : sim.people) {
            if (!p.alive) {
                if (p.deathCause != null && now - p.deathMinute < 4L * 1440
                        && (lost == null || p.deathMinute > lost.deathMinute)) lost = p;
                continue;
            }
            if (p.departed || p.exiled || Escape.isAway(sim, p.id) || p.ageYears < 1) continue;
            present++;
            if ((Pain.needsRest(p) || p.body.hasCondition(Types.ConditionType.FEVER)) && laidUp.size() < 2) laidUp.add(p.firstName);
        }
        if (present < 3) return;
        int meals = (int) sim.island.totalMeals(now);
        StringBuilder sb = new StringBuilder();
        sb.append(sim.island.fireLit ? "They ate together by the fire as the light went" : "They ate cold, close together, as the light went");
        if (!providers.isEmpty()) sb.append(" — what ").append(names(providers)).append(" had brought back");
        else sb.append(" — what little there was");
        sb.append(". ");
        if (!laidUp.isEmpty()) sb.append(names(laidUp)).append(laidUp.size() == 1 ? " was" : " were").append(" too poorly to sit up for it. ");
        if (lost != null) {
            long since = (now - lost.deathMinute) / 1440;
            boolean small = lost.ageYears < 3;
            if (since < 1) sb.append(small ? "Nobody could look at " + lost.firstName + "'s mother." : "Nobody sat where " + lost.firstName + " used to sit.");
            else if (since < 2) sb.append("It was a quiet meal. Nobody had much to say yet.");
            else sb.append("Somebody said " + lost.firstName + "'s name, and for a while nobody said anything else.");
        }
        else if (meals * 2 < present) sb.append("There was not enough to go round, and nobody said so.");
        else if (sim.island.storm) sb.append("The wind did most of the talking.");
        else if (!sim.island.fireLit) sb.append("Somebody said they would try the fire again in the morning.");
        else {
            // An ordinary evening is not news every night: about one in four gets a line.
            long d = sim.dayNumber();
            if (laidUp.isEmpty() && d % 4 != 0) return;
            String[] close = {"For an hour it felt almost ordinary.", "Somebody told a story from home, and the rest let them.",
                    "Nobody was in a hurry to go to bed.", "It was a quiet meal, and a full one.",
                    "The talk ran on long after the food was gone."};
            sb.append(close[(int) ((d / 4) % close.length)]);
        }
        sim.log(now, EventLog.DAILY, -1, sb.toString().trim());
    }

    /** Years this person has lived on the island: all their life if born
     *  here, since the wreck for the founders, since landing for a newcomer. */
    public static double yearsHere(Sim sim, Person p) {
        if (p.motherId >= 0) return p.ageYears;
        return Math.max(0, sim.elapsedMinutes - p.cameMinute) / (365.0 * Sim.DAY_MINUTES);
    }

    /**
     * Would this person still risk a raft? A raft is a thing of the early
     * years and of people with nothing holding them. Nobody past their
     * mid fifties paddles into open sea, nobody born here leaves the only
     * home they know that way, and after a decade the island is the life
     * they have. (Measured before: sixty-four-year-olds sailed off after
     * twenty-five years, three and five at a time, and a colony of
     * sixteen went down to five.)
     */
    public static boolean wouldRaft(Sim sim, Person p) {
        if (p.ageYears > 55 || p.motherId >= 0) return false;
        double y = yearsHere(sim, p);
        if (y >= 10) return false;
        // After the fifth year only the truly unhappy still look at the horizon.
        if (y >= 5 && p.mind.homesickness < 55) return false;
        Person partner = p.partnerId >= 0 ? sim.getPerson(p.partnerId) : null;
        return partner == null || !partner.alive || partner.departed || y < 2;
    }

    /** Really in camp: alive, on the island, not cast out, not at sea and not living at the out-camp. */
    public static boolean inCamp(Sim sim, Person p) {
        return p != null && p.alive && !p.departed && !p.exiled && !Escape.isAway(sim, p.id);
    }

    /** Work nobody does out in a storm: on the water, on the rocks, or far from cover. */
    static boolean stormBarred(Types.Activity a) {
        switch (a) {
            case FISH: case HUNT: case SWIM: case EXPLORE: case CLIMB: case FORAGE: case GATHER_HERBS:
            case BUILD_RAFT: case PLANT_TREE: case TEND_FARM:
                return true;
            default: return false;
        }
    }

    /** Work nobody sets out on in the dead of night (22:00 to 04:00). */
    static boolean deadOfNight(Sim sim, Types.Activity a) {
        int h = sim.hourOfDay();
        // Nobody starts a hunt, a climb, a swim or a walk into unknown ground after dark at all.
        if (h >= 20 && (a == Types.Activity.HUNT || a == Types.Activity.EXPLORE
                || a == Types.Activity.CLIMB || a == Types.Activity.SWIM)) return true;
        // Picking fruit, herbs and garden work need daylight; the sun is down by seven.
        if ((h >= 19 || h < 5) && (a == Types.Activity.FORAGE || a == Types.Activity.GATHER_HERBS
                || a == Types.Activity.PLANT_TREE || a == Types.Activity.TEND_FARM)) return true;
        // A line can go out at dusk, but not in the small hours.
        if ((h >= 22 || h < 4) && a == Types.Activity.FISH) return true;
        if (h >= 4 && h < 22) return false;
        switch (a) {
            case HUNT: case EXPLORE: case CLIMB: case SWIM: case FORAGE: case GATHER_HERBS: case PLANT_TREE:
                return true;
            default: return false;
        }
    }

    // ---- one place where a line is checked against the clock and the calendar ----

    private static final java.util.regex.Pattern SETTLED = java.util.regex.Pattern.compile(
            "by heart|have learned|I've learned|stopped thinking|used to |still surprises|any ?more|these days|same as ever"
            + "|every morning|I know the difference|is mine now|when it became me");

    /** A thought only someone who had been here a while, or had what it mentions, could have. */
    static boolean thoughtFits(Sim sim, String text) {
        long day = sim.dayNumber();
        if (text.contains("roof leaks") && !sim.island.hasShelter()) return false;
        if (text.contains("waiting room") && day < 90) return false;
        if (day < 30 && SETTLED.matcher(text).find()) return false;
        if (day < 10 && (text.contains("in weeks") || text.contains("lose track") || text.contains("closest thing to normal")
                || text.contains("plant names"))) return false;
        return true;
    }

    /** Rewords the handful of lines that name a time of day, when they are written at another. */
    static String timeFix(Sim sim, String text) {
        int h = sim.hourOfDay();
        boolean morning = h >= 4 && h < 10;
        if (!morning && text.indexOf("bit") >= 0) {
            text = text.replace(" was bitten half a dozen times by insects in the night.", " has half a dozen fresh insect bites.")
                    .replace(" spent the night swatting at insects and woke up bitten all over.", " has been swatting at insects for hours and is bitten all over.")
                    .replace(" woke up covered in ant bites.", " is covered in ant bites.")
                    .replace(" woke up with new bites all over", " has new bites all over");
            if (text.contains("covered in ant bites") && text.endsWith(" in the night.")) {
                text = text.substring(0, text.length() - " in the night.".length()) + ".";
            }
        }
        if (!morning) text = text.replace(" has angry red bites from the night.", " has angry red bites.");
        if (text.contains("all afternoon")) {
            if (h < 13) text = text.replace("all afternoon", "all morning");
            else if (h >= 19) text = text.replace("all afternoon", "all evening");
        }
        if (h < 17 && h >= 5) text = text.replace("covered the coals with ash for the night.", "covered the coals with ash to keep them.");
        if (h >= 7 && h < 21) text = text.replace(" while the camp was still asleep,", " before the day's work,");
        if (sim.dayNumber() < 4) text = text.replace("hasn't eaten properly in days", "has hardly eaten since the wreck");
        return text;
    }

    /** Too young to notice, find, witness, be asked or be told: under six. */
    static boolean small(Person p) { return p == null || p.ageYears < 6; }

    /** Too young for the camp's adult affairs (votes, trials, theft, factions, trade, watches): under thirteen. */
    static boolean young(Person p) { return p == null || p.ageYears < 13; }

    static String capFirst(String t) {
        return t == null || t.isEmpty() ? t : Character.toUpperCase(t.charAt(0)) + t.substring(1);
    }

    /** An amount of food in words a person would use: never "0 meal" or "0.9103 meals". */
    static String mealWords(double meals) {
        if (meals < 0.75) return "less than a meal";
        long n = Math.round(meals);
        return n <= 1 ? "one meal" : n + " meals";
    }

    private static final java.util.regex.Pattern ONE_PLURAL = java.util.regex.Pattern.compile(
            "(?<![\\d.,-])\\b(1) (meal|day|night|hour|week|month|year|shell|egg|crab|log|litre|gallon|time|harvest)s\\b");
    private static final java.util.regex.Pattern LOWER_AFTER_STOP = java.util.regex.Pattern.compile("(?<=[a-z]{2}[.!?] )([a-z])");

    /** Last tidy of any line on its way into the log: a capital to start, and after each full stop. */
    static String tidy(String text) {
        if (text == null || text.isEmpty()) return text;
        if (Character.isLowerCase(text.charAt(0))) text = capFirst(text);
        if (text.indexOf("1 ") >= 0) text = ONE_PLURAL.matcher(text).replaceAll("$1 $2");
        if (text.indexOf(". ") < 0 && text.indexOf("! ") < 0 && text.indexOf("? ") < 0) return text;
        java.util.regex.Matcher m = LOWER_AFTER_STOP.matcher(text);
        StringBuffer sb = null;
        while (m.find()) {
            int at = m.start();
            // "...just... what I do" and "3 a.m. and" are left alone
            if (at >= 4 && text.charAt(at - 3) == '.') continue;
            if (at >= 5 && (text.startsWith("a.m", at - 5) || text.startsWith("p.m", at - 5))) continue;
            if (sb == null) sb = new StringBuffer();
            m.appendReplacement(sb, m.group(1).toUpperCase(java.util.Locale.US));
        }
        if (sb == null) return text;
        m.appendTail(sb);
        return sb.toString();
    }

    /**
     * The last guard on who a line can be about. The systems that pick people
     * have their own age rules; this catches whatever slips past them.
     */
    static boolean oldEnoughFor(Person p, String category) {
        if (p == null || !p.alive || p.motherId < 0 || p.ageYears >= 13 || category == null) return true;
        int age = p.ageYears;
        switch (category) {
            case "birth": case "death": case "health": case "milestone": case "moment": case "daily":
            case "weather": case "food": case "water":
                return true;
            case "thought": return age >= 1;
            case "social": return age >= 2;
            case "dream": case "dialogue": case "mind": return age >= 3;
            case "discovery": case "shelter": case "fire": return age >= 6;
            case "craft": case "skill": return age >= 8;
            case "moral": case "faction": case "departure": return false;
            default: return age >= 2;
        }
    }
}
