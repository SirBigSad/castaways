package com.castaway.sim.engine;

/**
 * v1.8.12 W3 probe — injuries live in the body AND the mind
 * (audit-1 gaps 1, 2, 3, 4-behavioural, 13; deep gaps 11, 12, 13):
 *
 * <ul>
 *   <li>(a) a person with an active leg fracture (and, separately, a
 *       sprain) never starts HUNT / EXPLORE / CLIMB / COLLECT_WATER
 *       in live play;</li>
 *   <li>(b) an injury creates memories for the victim AND the helper,
 *       and the helper is put on a real COMFORT activity with the
 *       victim as target;</li>
 *   <li>(c) health thoughts appear while a person is injured;</li>
 *   <li>(d) a splinted fracture takes 35-55 sim-days to heal
 *       (severity 40 at -0.00066/min ~= 42 days);</li>
 *   <li>(e) a hand injury measurably reduces craft success
 *       (MAKE_TOOL trials, paired by seed);</li>
 *   <li>(f) a stage-2 pregnant person never hunts in live play;</li>
 *   <li>(g) extra: a vivid injury memory reaches the night as a dream.</li>
 *   <li>(h) v1.8.12 W3 follow-up (research R6): a dirty wound infects
 *       faster than a clean one; seawater rinsing worsens a wound
 *       (helpers and the live TEND_WOUND path); clean-water irrigation
 *       + rest reduces the local infection load, while rest alone
 *       without irrigation does not.</li>
 * </ul>
 *
 * <p>NOT shipped in the APK — lives in sim/test/. Run:
 * {@code cd sim && javac -d /tmp/w3 $(find src test -name '*.java')
 * && java -cp /tmp/w3 com.castaway.sim.engine.ProbeV1812Injury}
 */
public final class ProbeV1812Injury {

    private static final long START_EPOCH = 1795737600000L; // 2026-11-27 00:00 UTC
    private static int failures = 0;

    private static void check(boolean ok, String msg) {
        if (!ok) {
            failures++;
            System.out.println("FAIL: " + msg);
        }
    }

    private static boolean isBarred(Types.Activity a) {
        return a == Types.Activity.HUNT || a == Types.Activity.EXPLORE
                || a == Types.Activity.CLIMB || a == Types.Activity.COLLECT_WATER;
    }

    public static void main(String[] args) {
        checkLegFractureNeverStartsBarred();
        checkSprainNeverStartsBarred();
        checkInjuryMemoriesAndHelper();
        checkHealthThoughts();
        checkFractureHealingDays();
        checkHandInjuryCraft();
        checkPregnantNeverHunts();
        checkInjuryDream();
        checkWoundCleanlinessInfection();
        System.out.println(failures == 0
                ? "PROBE DONE — ALL CHECKS PASSED"
                : "PROBE FAILED: " + failures + " check(s) failed");
        if (failures > 0) throw new AssertionError(failures + " probe check(s) failed");
    }

    // ------------------------------------------------------------ (a) fracture
    private static void checkLegFractureNeverStartsBarred() {
        Sim sim = Sim.create(20261127L, START_EPOCH);
        Person maya = sim.getPerson(1);
        BodyCondition fx = new BodyCondition(Types.ConditionType.FRACTURE,
                BodyPart.SHIN_LEFT, 40, sim.elapsedMinutes, "probe fracture");
        fx.splinted = true;
        maya.body.damagePart(BodyPart.SHIN_LEFT, 25);
        maya.body.addCondition(fx);
        int barredStarts = 0;
        String firstBarred = null;
        for (int i = 0; i < 3 * Sim.DAY_MINUTES && maya.alive; i++) {
            sim.advance(1);
            if (isBarred(maya.activity)) {
                barredStarts++;
                if (firstBarred == null) firstBarred = "min " + sim.elapsedMinutes + " activity=" + maya.activity;
            }
        }
        System.out.println("(a) fracture: maya alive=" + maya.alive
                + " fracture still active=" + maya.body.hasCondition(Types.ConditionType.FRACTURE)
                + " barred starts=" + barredStarts + (firstBarred == null ? "" : " first=" + firstBarred));
        check(maya.alive, "(a): Maya died within 3 days of the fracture");
        check(maya.body.hasCondition(Types.ConditionType.FRACTURE),
                "(a): fracture healed within 3 days — the healing rate is wrong, the gate was never tested");
        check(barredStarts == 0, "(a): leg fracture started a barred activity " + barredStarts + " time(s): " + firstBarred);
    }

    // ------------------------------------------------------------ (a) sprain
    private static void checkSprainNeverStartsBarred() {
        Sim sim = Sim.create(7L, START_EPOCH);
        Person maya = sim.getPerson(1);
        maya.body.damagePart(BodyPart.FOOT_LEFT, 10);
        maya.body.addCondition(new BodyCondition(Types.ConditionType.SPRAIN,
                BodyPart.FOOT_LEFT, 30, sim.elapsedMinutes, "probe sprain"));
        int barredStarts = 0;
        String firstBarred = null;
        for (int i = 0; i < 2 * Sim.DAY_MINUTES && maya.alive; i++) {
            sim.advance(1);
            if (isBarred(maya.activity)) {
                barredStarts++;
                if (firstBarred == null) firstBarred = "min " + sim.elapsedMinutes + " activity=" + maya.activity;
            }
        }
        System.out.println("(a) sprain: maya alive=" + maya.alive
                + " sprain still active=" + maya.body.hasCondition(Types.ConditionType.SPRAIN)
                + " barred starts=" + barredStarts + (firstBarred == null ? "" : " first=" + firstBarred));
        check(barredStarts == 0, "(a-sprain): sprained ankle started a barred activity " + barredStarts + " time(s): " + firstBarred);
    }

    // ------------------------------------------------------------ (b) memories
    private static void checkInjuryMemoriesAndHelper() {
        Sim sim = Sim.create(42L, START_EPOCH);
        Person maya = sim.getPerson(1);
        // Everyone at camp, idle and awake, so a real helper qualifies.
        for (Person q : sim.people) {
            q.location = Types.Place.BEACH;
            q.activity = Types.Activity.IDLE;
            q.activityMinutesLeft = 0;
        }
        boolean injured = false;
        for (int i = 0; i < 2000 && !injured; i++) {
            InjuryEvents.maybeFall(sim, maya, Types.Activity.FORAGE);
            injured = maya.body.hasCondition(Types.ConditionType.FRACTURE)
                    || maya.body.hasCondition(Types.ConditionType.SPRAIN);
        }
        check(injured, "(b): no fall injury fired in 2000 maybeFall calls");
        if (!injured) return;
        Memory victimMem = null;
        for (Memory m : maya.mind.episodic) {
            if (Memory.SURVIVAL.equals(m.kind) || Memory.FEAR.equals(m.kind)) victimMem = m;
        }
        System.out.println("(b) injury=" + (maya.body.hasCondition(Types.ConditionType.FRACTURE) ? "fracture" : "sprain")
                + " victim memory=" + (victimMem == null ? "NONE" : "\"" + victimMem.text + "\" kind=" + victimMem.kind));
        check(victimMem != null, "(b): victim holds no SURVIVAL/FEAR memory of the injury");
        if (victimMem == null) return;
        check(victimMem.text.toLowerCase(java.util.Locale.US).contains("shin")
                        || victimMem.text.toLowerCase(java.util.Locale.US).contains("sprain")
                        || victimMem.text.toLowerCase(java.util.Locale.US).contains("ankle"),
                "(b): victim memory does not name the injury: \"" + victimMem.text + "\"");
        if (victimMem.people.isEmpty()) {
            System.out.println("(b) victim memory names no helper (alone fall) — helper checks skipped");
            return;
        }
        Person helper = sim.getPerson(victimMem.people.get(0));
        check(helper != null && helper.alive && helper.id != maya.id,
                "(b): victim memory names no living helper");
        if (helper == null) return;
        boolean helperRemembers = false;
        for (Memory m : helper.mind.episodic) {
            if (Memory.KINDNESS_GIVEN.equals(m.kind) && m.text.contains(maya.firstName)) helperRemembers = true;
        }
        boolean victimGrateful = false;
        for (Memory m : maya.mind.episodic) {
            if (Memory.KINDNESS_RECEIVED.equals(m.kind) && m.people.contains(helper.id)) victimGrateful = true;
        }
        System.out.println("(b) helper=" + helper.firstName + " helper remembers helping=" + helperRemembers
                + " victim grateful=" + victimGrateful
                + " helper activity=" + helper.activity + " target=" + helper.activityTargetId);
        check(helperRemembers, "(b): helper " + helper.firstName + " holds no KINDNESS_GIVEN memory of helping");
        check(victimGrateful, "(b): victim holds no KINDNESS_RECEIVED memory of the helper");
        check(helper.activity == Types.Activity.COMFORT && helper.activityTargetId == maya.id,
                "(b): helper is not on a real COMFORT activity with the victim as target (activity="
                        + helper.activity + " target=" + helper.activityTargetId + ")");
    }

    // ------------------------------------------------------------ (c) thoughts
    private static void checkHealthThoughts() {
        Sim sim = Sim.create(99L, START_EPOCH);
        Person maya = sim.getPerson(1);
        BodyCondition fx = new BodyCondition(Types.ConditionType.FRACTURE,
                BodyPart.SHIN_LEFT, 40, sim.elapsedMinutes, "probe fracture");
        fx.splinted = true;
        maya.body.damagePart(BodyPart.SHIN_LEFT, 25);
        maya.body.addCondition(fx);
        maya.mind.rememberEvent("I broke my left shin in a fall. Frank carried me back to camp.",
                Memory.SURVIVAL, 80, sim.elapsedMinutes, 0);
        int healthThoughts = 0;
        String sample = null;
        for (int i = 0; i < 60; i++) {
            sim.elapsedMinutes += 360; // 6h steps; no ticks, so the fracture stays put
            Thoughts.maybeThink(sim, maya);
        }
        for (Thought t : maya.mind.thoughts) {
            if ("health".equals(t.trigger)) {
                healthThoughts++;
                if (sample == null) sample = t.text;
            }
        }
        System.out.println("(c) health thoughts=" + healthThoughts + (sample == null ? "" : " sample=\"" + sample + "\""));
        check(healthThoughts >= 1, "(c): no health thought surfaced in 60 thought opportunities while injured");
    }

    // ------------------------------------------------------------ (d) healing
    private static void checkFractureHealingDays() {
        long[] seeds = {20261127L, 7L, 42L, 99L, 1234L};
        int inRange = 0, early = 0, died = 0;
        StringBuilder days = new StringBuilder();
        for (long seed : seeds) {
            Sim sim = Sim.create(seed, START_EPOCH);
            Person maya = sim.getPerson(1);
            BodyCondition fx = new BodyCondition(Types.ConditionType.FRACTURE,
                    BodyPart.SHIN_LEFT, 40, sim.elapsedMinutes, "probe fracture");
            fx.splinted = true;
            maya.body.damagePart(BodyPart.SHIN_LEFT, 25);
            maya.body.addCondition(fx);
            int healedDay = -1;
            for (int d = 1; d <= 70 && maya.alive; d++) {
                sim.advance(Sim.DAY_MINUTES);
                if (!maya.body.hasCondition(Types.ConditionType.FRACTURE)) { healedDay = d; break; }
            }
            if (!maya.alive) { died++; days.append("seed ").append(seed).append("=DIED "); continue; }
            days.append("seed ").append(seed).append("=").append(healedDay == -1 ? "70+" : healedDay).append("d ");
            if (healedDay >= 1 && healedDay < 35) early++;
            if (healedDay >= 35 && healedDay <= 55) inRange++;
        }
        System.out.println("(d) splinted fracture (sev 40) healing days: " + days + "died=" + died);
        check(early == 0, "(d): a splinted fracture healed in under 35 days");
        check(inRange >= 2, "(d): only " + inRange + " of " + seeds.length + " seeds healed in 35-55 days (re-injury can extend one seed; two in range is the bar)");
    }

    // ------------------------------------------------------------ (e) craft
    // v1.8.12 W8 (deep gap 17): a tool takes TOOL_SESSIONS successful
    // MAKE_TOOL resolves, not one — a single resolve banks a session
    // (Livelihood.toolSessions) instead of creating a tool. So the
    // success observable here is a banked session OR a created tool,
    // not a created tool alone; counting tools alone reads 0/0 on both
    // arms and the check is vacuous. The thresholds are unchanged:
    // a hand cut must still cut craft success by more than a quarter.
    private static void checkHandInjuryCraft() {
        int trials = 300;
        int okClean = 0, okHurt = 0;
        for (int i = 0; i < trials; i++) {
            long seed = 1000L + i;
            Sim clean = Sim.create(seed, START_EPOCH);
            Person pc = clean.getPerson(1);
            int toolsBefore = clean.island.tools.size();
            pc.activity = Types.Activity.MAKE_TOOL;
            pc.activityMinutesLeft = 1;
            Agent.tickPerson(clean, pc);
            if (clean.island.tools.size() > toolsBefore || clean.livelihood.toolSessions > 0) okClean++;
            Sim hurt = Sim.create(seed, START_EPOCH);
            Person ph = hurt.getPerson(1);
            ph.body.damagePart(BodyPart.HAND_RIGHT, 30);
            ph.body.addCondition(new BodyCondition(Types.ConditionType.CUT,
                    BodyPart.HAND_RIGHT, 50, hurt.elapsedMinutes, "probe hand cut"));
            int toolsBeforeH = hurt.island.tools.size();
            ph.activity = Types.Activity.MAKE_TOOL;
            ph.activityMinutesLeft = 1;
            Agent.tickPerson(hurt, ph);
            if (hurt.island.tools.size() > toolsBeforeH || hurt.livelihood.toolSessions > 0) okHurt++;
        }
        System.out.println("(e) MAKE_TOOL successes in " + trials + " paired trials: clean=" + okClean + " hand-cut=" + okHurt);
        check(okClean > okHurt, "(e): hand injury did not reduce craft success (clean=" + okClean + " hurt=" + okHurt + ")");
        check(okHurt < okClean * 0.75, "(e): hand injury reduced craft success by less than a quarter (clean=" + okClean + " hurt=" + okHurt + ")");
    }

    // ------------------------------------------------------------ (f) pregnancy
    private static void checkPregnantNeverHunts() {
        Sim sim = Sim.create(20261127L, START_EPOCH);
        Person hannah = sim.getPerson(2);
        sim.advance(Sim.DAY_MINUTES); // first daily tick derives her stage from the scripted pregnancy
        System.out.println("(f) Hannah stage=" + hannah.pregnancyStage + " pregnant=" + hannah.pregnant);
        check(hannah.pregnant && hannah.pregnancyStage >= 2,
                "(f): Hannah is not in stage 2+ at probe start (stage=" + hannah.pregnancyStage + ")");
        int hunts = 0;
        String first = null;
        for (int i = 0; i < 10 * Sim.DAY_MINUTES && hannah.alive; i++) {
            sim.advance(1);
            if (hannah.activity == Types.Activity.HUNT) {
                hunts++;
                if (first == null) first = "min " + sim.elapsedMinutes;
            }
        }
        System.out.println("(f) Hannah alive=" + hannah.alive + " stage=" + hannah.pregnancyStage
                + " hunts=" + hunts + (first == null ? "" : " first=" + first));
        check(hunts == 0, "(f): stage-2 pregnant Hannah started HUNT " + hunts + " time(s): " + first);
    }

    // ------------------------------------------------------------ (g) dream
    private static void checkInjuryDream() {
        Sim sim = Sim.create(555L, START_EPOCH);
        Person maya = sim.getPerson(1);
        maya.mind.rememberEvent("I broke my left shin in a fall. Frank carried me back to camp.",
                Memory.SURVIVAL, 80, sim.elapsedMinutes, 0);
        maya.activity = Types.Activity.SLEEP;
        maya.activityMinutesLeft = 100000;
        boolean dreamed = false;
        String sample = null;
        for (int h = 0; h < 120 && !dreamed; h++) {
            sim.elapsedMinutes += 60;
            Dream.maybeDream(sim, maya);
            for (EventLog.Entry e : sim.log.entries()) {
                if (EventLog.DREAM.equals(e.category) && e.personId == maya.id) {
                    String lower = e.text.toLowerCase(java.util.Locale.US);
                    if (lower.contains("shin") || lower.contains("leg") || lower.contains("fell")
                            || lower.contains("carrying") || lower.contains("fall")) {
                        dreamed = true;
                        sample = e.text;
                    }
                }
            }
        }
        System.out.println("(g) injury dream=" + dreamed + (sample == null ? "" : " sample=\"" + sample + "\""));
        check(dreamed, "(g): no injury dream surfaced in 5 nights with a vivid shin memory");
    }

    // ------------------------------------------------------------ (h) R6
    private static void checkWoundCleanlinessInfection() {
        // (h1) dirty wound infects faster than a clean one, 2 days live.
        // Fibre and herbs are zeroed so nobody tends either wound.
        long[] seeds = {20261127L, 7L, 42L};
        double dirtySum = 0, cleanSum = 0;
        StringBuilder detail = new StringBuilder();
        for (long seed : seeds) {
            Sim dirtySim = Sim.create(seed, START_EPOCH);
            Person pd = dirtySim.getPerson(1);
            dirtySim.island.addResource(Types.Resource.FIBRE, -dirtySim.island.resource(Types.Resource.FIBRE));
            dirtySim.island.addResource(Types.Resource.HERBS, -dirtySim.island.resource(Types.Resource.HERBS));
            BodyCondition wd = new BodyCondition(Types.ConditionType.CUT, BodyPart.HAND_RIGHT, 50,
                    dirtySim.elapsedMinutes, "probe dirty cut");
            wd.cleanliness = 0.2;
            wd.infection = 0.3;
            pd.body.addCondition(wd);
            dirtySim.advance(2 * Sim.DAY_MINUTES);
            double dInf = pd.body.conditions.contains(wd) ? wd.infection : -1;
            dirtySum += dInf;
            Sim cleanSim = Sim.create(seed, START_EPOCH);
            Person pc = cleanSim.getPerson(1);
            cleanSim.island.addResource(Types.Resource.FIBRE, -cleanSim.island.resource(Types.Resource.FIBRE));
            cleanSim.island.addResource(Types.Resource.HERBS, -cleanSim.island.resource(Types.Resource.HERBS));
            BodyCondition wc = new BodyCondition(Types.ConditionType.CUT, BodyPart.HAND_RIGHT, 50,
                    cleanSim.elapsedMinutes, "probe clean cut");
            wc.cleanliness = 0.95;
            wc.infection = 0.0;
            wc.cleaned = true;
            wc.bandaged = true;
            pc.body.addCondition(wc);
            cleanSim.advance(2 * Sim.DAY_MINUTES);
            double cInf = pc.body.conditions.contains(wc) ? wc.infection : -1;
            cleanSum += cInf;
            detail.append("seed ").append(seed).append(" dirty=").append(String.format("%.2f", dInf))
                    .append(" clean=").append(String.format("%.2f", cInf)).append(" ");
        }
        double dirtyMean = dirtySum / seeds.length;
        double cleanMean = cleanSum / seeds.length;
        System.out.println("(h1) wound infection after 2 days: " + detail + "means dirty=" + String.format("%.2f", dirtyMean) + " clean=" + String.format("%.2f", cleanMean));
        check(dirtyMean > 0.5, "(h1): dirty wound infection only " + String.format("%.2f", dirtyMean) + " after 2 days — dirt/heat are not feeding it");
        check(cleanMean < 0.15, "(h1): clean wound infection " + String.format("%.2f", cleanMean) + " after 2 days — a clean wound is infecting anyway");
        check(dirtyMean > cleanMean + 0.3, "(h1): dirty wound did not infect clearly faster than clean (dirty=" + String.format("%.2f", dirtyMean) + " clean=" + String.format("%.2f", cleanMean) + ")");

        // (h2) seawater rinsing worsens a wound; clean water improves it.
        Sim sim = Sim.create(7L, START_EPOCH);
        BodyCondition wSea = new BodyCondition(Types.ConditionType.CUT, BodyPart.HAND_RIGHT, 20,
                sim.elapsedMinutes, "probe seawater cut");
        wSea.cleanliness = 0.5;
        wSea.infection = 0.1;
        WoundCare.rinseSeawater(sim, wSea);
        System.out.println("(h2) seawater rinse: cleanliness 0.5->" + String.format("%.2f", wSea.cleanliness)
                + " infection 0.1->" + String.format("%.2f", wSea.infection));
        check(Math.abs(wSea.cleanliness - 0.2) < 0.001 && Math.abs(wSea.infection - 0.35) < 0.001,
                "(h2): seawater rinse did not worsen the wound (cleanliness=" + wSea.cleanliness + " infection=" + wSea.infection + ")");
        BodyCondition wFresh = new BodyCondition(Types.ConditionType.CUT, BodyPart.HAND_RIGHT, 20,
                sim.elapsedMinutes, "probe fresh cut");
        wFresh.cleanliness = 0.5;
        wFresh.infection = 0.1;
        WoundCare.irrigateCleanWater(sim, wFresh);
        check(Math.abs(wFresh.cleanliness - 0.95) < 0.001 && Math.abs(wFresh.infection - 0.0) < 0.001,
                "(h2): clean-water irrigation did not clean the wound (cleanliness=" + wFresh.cleanliness + " infection=" + wFresh.infection + ")");

        // (h2b) the live TEND_WOUND path: no water on hand -> seawater.
        Sim dry = Sim.create(7L, START_EPOCH);
        Person pd2 = dry.getPerson(1);
        dry.island.addResource(Types.Resource.FIBRE, -dry.island.resource(Types.Resource.FIBRE) + 5);
        for (FoodItem f : new java.util.ArrayList<>(dry.island.foodStores)) {
            if (f.kind == Types.FoodKind.SALVAGE_WATER) dry.island.foodStores.remove(f);
        }
        dry.island.salvageWaterLitresLeft = 0;
        check(dry.island.storedWaterLitres(dry.elapsedMinutes) < 0.5,
                "(h2b): probe setup failed — stored water still present");
        BodyCondition wd2 = new BodyCondition(Types.ConditionType.CUT, BodyPart.HAND_RIGHT, 30,
                dry.elapsedMinutes, "probe dry cut");
        wd2.cleanliness = 0.5;
        wd2.infection = 0.1;
        pd2.body.addCondition(wd2);
        pd2.activityTargetId = pd2.id;
        WoundCare.resolveTendWound(dry, pd2);
        boolean seawaterLogged = false;
        for (EventLog.Entry e : dry.log.entries()) {
            if (e.text.toLowerCase(java.util.Locale.US).contains("seawater")) seawaterLogged = true;
        }
        System.out.println("(h2b) TEND_WOUND with no water: infection 0.1->" + String.format("%.2f", wd2.infection)
                + " cleanliness 0.5->" + String.format("%.2f", wd2.cleanliness) + " seawater logged=" + seawaterLogged);
        check(wd2.infection > 0.1 && wd2.cleanliness < 0.5,
                "(h2b): TEND_WOUND with no fresh water did not worsen the wound (infection=" + wd2.infection + " cleanliness=" + wd2.cleanliness + ")");
        check(seawaterLogged, "(h2b): TEND_WOUND seawater rinse was not logged honestly");

        // (h3) irrigation + rest reduces the load; rest alone does not.
        double treatedEnd = restOneDayInfection(7L, true);
        double controlEnd = restOneDayInfection(7L, false);
        System.out.println("(h3) infection after 1 day resting: irrigated=" + String.format("%.2f", treatedEnd)
                + " not-irrigated=" + String.format("%.2f", controlEnd) + " (start 0.6)");
        check(treatedEnd < 0.3, "(h3): irrigated wound infection only fell to " + String.format("%.2f", treatedEnd) + " after a day of rest");
        check(controlEnd >= 0.6, "(h3): non-irrigated wound infection fell to " + String.format("%.2f", controlEnd) + " on rest alone — infection must not fall without irrigation");
    }

    // One day of forced REST with a sev-50 cut at infection 0.6;
    // irrigated means cleaned=true (clean-water irrigation). Returns
    // the wound's infection load at the end of the day.
    private static double restOneDayInfection(long seed, boolean irrigated) {
        Sim sim = Sim.create(seed, START_EPOCH);
        Person p = sim.getPerson(1);
        sim.island.addResource(Types.Resource.FIBRE, -sim.island.resource(Types.Resource.FIBRE));
        sim.island.addResource(Types.Resource.HERBS, -sim.island.resource(Types.Resource.HERBS));
        BodyCondition w = new BodyCondition(Types.ConditionType.CUT, BodyPart.HAND_RIGHT, 50,
                sim.elapsedMinutes, "probe rest cut");
        w.cleanliness = irrigated ? 0.95 : 0.5;
        w.infection = 0.6;
        w.cleaned = irrigated;
        p.body.addCondition(w);
        for (int i = 0; i < Sim.DAY_MINUTES && p.alive; i++) {
            p.activity = Types.Activity.REST;
            p.activityMinutesLeft = 30;
            sim.advance(1);
        }
        return p.body.conditions.contains(w) ? w.infection : -1;
    }
}
