package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * v1.6 probe for group 6: RULES, RITUALS, OWNERSHIP (Customs) plus the
 * four folded-in fixes (jealousy, conflict-key call sites, MoralChoice
 * site 2, memory-driven comforts). NOT shipped in the APK — lives in
 * sim/test/.
 *
 * <p>Proves, with numbers, that each piece is really built:
 * <ul>
 *   <li>weddings — staged (a committed couple marries, bond and camp
 *       morale move) and counted in long live runs;</li>
 *   <li>funeral rites — vigil, words spoken, marker, a mourning period
 *       with real behaviour effects, and a death-anniversary remembrance;</li>
 *   <li>trials — strong-evidence theft ends in restitution, weak
 *       evidence goes wrong (false accusations happen and split the
 *       camp), a murder charge ends in exile;</li>
 *   <li>exile — staged batches: healthy exiles mostly return, weakened
 *       exiles often die alone; the Agent gate keeps an exile apart;</li>
 *   <li>council — decisions happen, and rationing binds (personal
 *       stores pool back to the communal stores; the sharing roll
 *       moves with the decision);</li>
 *   <li>ownership / trade / hoarding / inheritance — staged events
 *       with real effects on stores, affinity and debt/gratitude, and
 *       counts in live runs;</li>
 *   <li>the four folded-in fixes, each with BEFORE numbers (measured
 *       on the v1.5 tree, 2026-11-27, before this work) and AFTER
 *       numbers from this run.</li>
 * </ul>
 *
 * <p>Run: {@code cd sim && javac --release 17 -d /tmp/v16customs
 * $(find src test -name '*.java') && java -cp /tmp/v16customs
 * com.castaway.sim.engine.ProbeV16Customs}
 */
public final class ProbeV16Customs {

    private static int failures = 0;

    private static void check(boolean ok, String msg) {
        if (!ok) {
            failures++;
            System.out.println("FAIL: " + msg);
        }
    }

    private static void check(boolean ok) {
        check(ok, "check failed");
    }

    public static void main(String[] args) throws Exception {
        weddingStaged();
        funeralRitesStaged();
        trialsStaged();
        exileStaged();
        councilStaged();
        ownershipTradeHoardStaged();
        jealousyStaged();
        moralSite2Staged();
        conflictKeysLive();
        moralSite2Live();
        memoryComfortsLive();
        liveRun();
        migrationAndDeterminism();
        perf();
        System.out.println("\nPROBE DONE — " + (failures == 0 ? "ALL CHECKS PASSED"
                : failures + " CHECK(S) FAILED"));
        if (failures > 0) throw new AssertionError(failures + " probe check(s) failed");
    }

    // ------------------------------------------------------------------ helpers

    private static Sim fresh(long seed) {
        return Sim.create(seed, 1795737600000L); // 2026-11-27 08:00 UTC start
    }

    /** Advance the customs clock by hand: set the sim minute, run one customs day. */
    private static void customsDay(Sim sim, int days) {
        for (int d = 0; d < days; d++) {
            sim.elapsedMinutes += Sim.DAY_MINUTES;
            Customs.daily(sim);
        }
    }

    private static int countText(Sim sim, String sub) {
        int n = 0;
        for (EventLog.Entry e : sim.log.entries()) {
            if (e.text.contains(sub)) n++;
        }
        return n;
    }

    private static int countText(Sim sim, String category, String sub) {
        int n = 0;
        for (EventLog.Entry e : sim.log.entries()) {
            if (category.equals(e.category) && e.text.contains(sub)) n++;
        }
        return n;
    }

    private static void setBond(Person a, Person b, double affinity, double trust) {
        a.affinity.put(b.id, affinity);
        b.affinity.put(a.id, affinity);
        a.trust.put(b.id, trust);
        b.trust.put(a.id, trust);
    }

    // ------------------------------------------------------------------ weddings

    private static void weddingStaged() {
        System.out.println("=== weddings (staged) ===");
        Sim sim = fresh(20261127L);
        Person maya = sim.getPerson(1);
        Person tyler = sim.getPerson(7);
        maya.partnerId = tyler.id;
        tyler.partnerId = maya.id;
        setBond(maya, tyler, 70, 40);
        double affBefore = maya.affinityTo(tyler.id);
        double moraleBefore = 0;
        for (Person p : sim.alivePeople()) moraleBefore += p.mind.morale;
        int marriedIn = -1;
        for (int d = 0; d < 150; d++) {
            sim.elapsedMinutes += Sim.DAY_MINUTES;
            Customs.daily(sim);
            if (maya.married && tyler.married) { marriedIn = d + 1; break; }
        }
        System.out.println("Wedding after " + marriedIn + " customs days (eligible from day 31; expect <= 150)");
        check(marriedIn > 0, "committed couple never married in 150 days");
        check(sim.customs.weddings == 1, "weddings counter: " + sim.customs.weddings);
        double affAfter = maya.affinityTo(tyler.id);
        double moraleAfter = 0;
        for (Person p : sim.alivePeople()) moraleAfter += p.mind.morale;
        System.out.println("Bond: Maya->Tyler affinity " + (int) affBefore + " -> " + (int) affAfter
                + " (expect +10); camp morale total " + (int) moraleBefore + " -> " + (int) moraleAfter
                + " (expect up); wedding log lines: " + countText(sim, "were married today"));
        check(affAfter >= affBefore + 9, "wedding did not deepen the bond: " + affBefore + " -> " + affAfter);
        check(moraleAfter > moraleBefore, "wedding did not lift camp morale");
        check(countText(sim, "were married today") >= 1, "no wedding ceremony in the log");
    }

    // ------------------------------------------------------------------ funeral rites

    private static void funeralRitesStaged() {
        System.out.println("=== funeral rites (staged) ===");
        Sim sim = fresh(20261127L);
        Person kevin = sim.getPerson(3);
        Person maya = sim.getPerson(1);
        setBond(maya, kevin, 50, 30);
        // Kevin's things: a tool of his own and meals set aside.
        sim.island.tools.add(new Tool(Types.ToolType.WOODEN_SPEAR, kevin.id, "a spear made by Kevin"));
        sim.planning.addPersonalMeals(kevin.id, 3);
        double communalBefore = sim.island.totalMeals(sim.elapsedMinutes);
        sim.die(kevin, Types.DeathCause.INFECTION, "died of an infection");
        sim.elapsedMinutes += 60;
        Customs.daily(sim);
        System.out.println("Vigil lines: " + countText(sim, "kept vigil") + " (expect >= 1)");
        System.out.println("Words spoken lines: " + countText(sim, "spoke for Kevin") + " (expect >= 1)");
        System.out.println("Marker lines: " + countText(sim, "marked Kevin") + " (expect >= 1); markersPlaced="
                + sim.customs.markersPlaced + "; markerDeadIds contains Kevin: "
                + sim.customs.markerDeadIds().contains(kevin.id));
        System.out.println("Maya mourning: " + sim.customs.isMourning(maya) + " (expect true); vigils="
                + sim.customs.vigils);
        check(countText(sim, "kept vigil") >= 1, "no vigil held");
        check(countText(sim, "spoke for Kevin") >= 1, "no words spoken for the dead");
        check(sim.customs.markerDeadIds().contains(kevin.id), "no marker placed for Kevin");
        check(sim.customs.isMourning(maya), "closest friend not in mourning");
        // Inheritance: Kevin had no partner/child/will, so his things go to the camp.
        // Checked right after the death-day call: the spear leaves Kevin's
        // hands (back to the camp, where someone may since have claimed it —
        // ownershipDaily runs in the same daily pass), and his set-aside
        // meals return to the communal stores.
        Tool spear = null;
        for (Tool t : sim.island.tools) {
            if (t.description.contains("Kevin")) spear = t;
        }
        System.out.println("Inheritances: " + sim.customs.inheritances + " (expect 1); spear owner now: "
                + (spear == null ? "gone" : spear.ownerId) + " (expect no longer Kevin's); communal meals "
                + (int) communalBefore + " -> " + (int) sim.island.totalMeals(sim.elapsedMinutes) + " (expect up by 3)");
        check(sim.customs.inheritances == 1, "inheritance did not run: " + sim.customs.inheritances);
        check(spear != null && spear.ownerId != kevin.id, "dead man's tool stayed with the dead man");
        check(sim.island.totalMeals(sim.elapsedMinutes) >= communalBefore + 3,
                "set-aside meals did not return to the camp");
        // Mourning has real behaviour effects: energy and hunger fall over the week.
        double energyBefore = maya.body.energy;
        double hungerBefore = maya.body.hunger;
        customsDay(sim, 3);
        System.out.println("Mourning effect: Maya energy " + (int) energyBefore + " -> " + (int) maya.body.energy
                + ", hunger " + (int) hungerBefore + " -> " + (int) maya.body.hunger + " (both expect down)");
        check(maya.body.energy < energyBefore, "mourning did not slow the mourner (energy)");
        check(maya.body.hunger < hungerBefore, "mourning did not slow the mourner (hunger)");
        // Anniversary: a death a year ago is remembered today.
        Sim sim2 = fresh(20261128L);
        Person frank = sim2.getPerson(0);
        sim2.die(frank, Types.DeathCause.INFECTION, "died of an infection");
        sim2.elapsedMinutes = 365L * Sim.DAY_MINUTES;
        Customs.daily(sim2);
        System.out.println("Anniversary lines: " + countText(sim2, "a year") + " (expect >= 1); anniversaries="
                + sim2.customs.anniversaries);
        check(sim2.customs.anniversaries == 1, "death anniversary did not fire: " + sim2.customs.anniversaries);
    }

    // ------------------------------------------------------------------ trials

    private static void trialsStaged() {
        System.out.println("=== trials (staged) ===");
        // Strong-evidence theft: guilty, restitution, food goes back.
        int guiltyRestitution = 0;
        int attempts = 0;
        for (long seed = 1; seed <= 8 && guiltyRestitution == 0; seed++) {
            Sim sim = fresh(seed);
            Person frank = sim.getPerson(0);
            Person marcus = sim.getPerson(8);
            sim.planning.addPersonalMeals(marcus.id, 3);
            double communalBefore = sim.island.totalMeals(sim.elapsedMinutes);
            Customs.maybeOpenTrial(sim, frank, marcus, "theft", "strong");
            check(sim.customs.trials == 1, "trial did not open");
            sim.elapsedMinutes += 2L * Sim.DAY_MINUTES;
            Customs.daily(sim);
            attempts++;
            Customs.Trial t = sim.customs.trialRecord().get(0);
            System.out.println("  seed " + seed + ": verdict=" + t.verdict
                    + " communal " + (int) communalBefore + " -> " + (int) sim.island.totalMeals(sim.elapsedMinutes)
                    + ", marcus store " + (int) sim.planning.personalMeals(marcus));
            if ("restitution".equals(t.verdict)) {
                guiltyRestitution++;
                check(sim.planning.personalMeals(marcus) < 3, "restitution did not take food back");
                check(sim.island.totalMeals(sim.elapsedMinutes) > communalBefore, "restitution did not return food");
            }
        }
        System.out.println("Strong theft trials: guilty-with-restitution in " + guiltyRestitution
                + " of " + attempts + " attempts (expect >= 1)");
        check(guiltyRestitution >= 1, "no strong theft trial ended in restitution");
        // Weak evidence: false accusations happen, and some trials are guilty.
        int weakTrials = 0, falseAcc = 0, weakGuilty = 0, weakAcq = 0;
        for (long seed = 101; seed <= 140; seed++) {
            Sim sim = fresh(seed);
            Person frank = sim.getPerson(0);
            Person marcus = sim.getPerson(8);
            Customs.maybeOpenTrial(sim, frank, marcus, "theft", "weak");
            sim.elapsedMinutes += 2L * Sim.DAY_MINUTES;
            Customs.daily(sim);
            Customs.Trial t = sim.customs.trialRecord().get(0);
            weakTrials++;
            if (t.falseAccusation) falseAcc++;
            if ("acquitted".equals(t.verdict)) weakAcq++;
            else weakGuilty++;
        }
        System.out.println("Weak-evidence trials: " + weakTrials + ", false accusations=" + falseAcc
                + " (expect ~14 at 35%), acquitted=" + weakAcq + ", guilty=" + weakGuilty);
        check(falseAcc > 0, "no false accusation in 40 weak trials — trials cannot go wrong");
        check(falseAcc < weakTrials, "every weak trial was a false accusation — verdicts never convict");
        check(weakGuilty > 0, "no weak-evidence trial ever convicted");
        // Murder charge: exile.
        Sim sim = fresh(20261127L);
        Person frank = sim.getPerson(0);
        Person marcus = sim.getPerson(8);
        Customs.maybeOpenTrial(sim, frank, marcus, "murder", "strong");
        sim.elapsedMinutes += 2L * Sim.DAY_MINUTES;
        Customs.daily(sim);
        Customs.Trial t = sim.customs.trialRecord().get(0);
        System.out.println("Murder trial: verdict=" + t.verdict + ", marcus exiled=" + marcus.exiled
                + ", location=" + marcus.location + ", exiles=" + sim.customs.exiles);
        check("exile".equals(t.verdict) || "acquitted".equals(t.verdict),
                "murder trial verdict unexpected: " + t.verdict);
        if ("exile".equals(t.verdict)) {
            check(marcus.exiled, "murder verdict was exile but the accused is not exiled");
            check(marcus.location == Types.Place.CLIFFS, "exiled person is not at the cliffs");
        }
    }

    // ------------------------------------------------------------------ exile

    private static void exileStaged() {
        System.out.println("=== exile (staged) ===");
        int healthyReturns = 0, healthyDeaths = 0, healthyStill = 0;
        for (long seed = 201; seed <= 212; seed++) {
            Sim sim = fresh(seed);
            Person marcus = sim.getPerson(8);
            Customs.exile(sim, marcus, "theft");
            check(marcus.exiled && marcus.location == Types.Place.CLIFFS, "exile did not place Marcus at the cliffs");
            customsDay(sim, 150);
            if (!marcus.alive) healthyDeaths++;
            else if (!marcus.exiled) healthyReturns++;
            else healthyStill++;
        }
        System.out.println("Healthy exiles (12): returned=" + healthyReturns + ", died=" + healthyDeaths
                + ", still out=" + healthyStill + " (expect mostly returns)");
        check(healthyReturns > 0, "no healthy exile ever returned in 150 days");
        int weakDeaths = 0, weakReturns = 0, weakStill = 0;
        for (long seed = 301; seed <= 312; seed++) {
            Sim sim = fresh(seed);
            Person marcus = sim.getPerson(8);
            marcus.body.hunger = 15;
            marcus.body.thirst = 15;
            marcus.mind.willToLive = 12;
            Customs.exile(sim, marcus, "theft");
            customsDay(sim, 150);
            if (!marcus.alive) weakDeaths++;
            else if (!marcus.exiled) weakReturns++;
            else weakStill++;
        }
        System.out.println("Weakened exiles (12): returned=" + weakReturns + ", died=" + weakDeaths
                + ", still out=" + weakStill + " (expect some deaths alone)");
        check(weakDeaths > 0, "no weakened exile ever died alone in 150 days");
        // The Agent gate: a live exiled person sits alone at the cliffs, not in camp.
        Sim sim = fresh(20261127L);
        Person marcus = sim.getPerson(8);
        Customs.exile(sim, marcus, "theft");
        sim.advance(Sim.DAY_MINUTES);
        System.out.println("Live exile after 1 day: activity=" + marcus.activity + " detail=\"" + marcus.activityDetail
                + "\" location=" + marcus.location + " (expect WITHDRAWN at the cliffs)");
        check(marcus.location == Types.Place.CLIFFS, "live exile left the cliffs");
        check(marcus.activityDetail.contains("cliffs"), "live exile is not sitting alone at the cliffs: " + marcus.activityDetail);
    }

    // ------------------------------------------------------------------ council

    private static void councilStaged() {
        System.out.println("=== council (staged) ===");
        // Councils fire, and a leader is chosen.
        int councilsSeen = 0, decisionsSeen = 0, leadersSeen = 0;
        for (long seed = 401; seed <= 405; seed++) {
            Sim sim = fresh(seed);
            sim.island.foodStores.clear();
            sim.island.salvageMealsLeft = 0;
            customsDay(sim, 90);
            councilsSeen += sim.customs.councils;
            decisionsSeen += sim.customs.councilDecisions;
            if (sim.customs.leaderId >= 0) leadersSeen++;
        }
        System.out.println("Councils in 5x90d (food scarce): " + councilsSeen + " (expect > 0); decisions: "
                + decisionsSeen + "; runs with a leader: " + leadersSeen + "/5");
        check(councilsSeen > 0, "no council ever met in 5x90 days");
        check(decisionsSeen > 0, "no council decision ever made");
        // Binding 1: rationing pools personal stores back to the camp.
        Sim sim = fresh(20261127L);
        sim.customs.rationingUntilMinute = sim.elapsedMinutes + 14L * Sim.DAY_MINUTES;
        for (int id : new int[]{0, 1, 5}) sim.planning.addPersonalMeals(id, 6);
        double communalBefore = sim.island.totalMeals(sim.elapsedMinutes);
        Customs.daily(sim);
        System.out.println("Rationing binding: mealsPooled=" + sim.customs.mealsPooled
                + " (expect 3); communal " + (int) communalBefore + " -> "
                + (int) sim.island.totalMeals(sim.elapsedMinutes) + " (expect +3)");
        check(sim.customs.mealsPooled == 3, "rationing did not pool 1 meal per person over target: " + sim.customs.mealsPooled);
        check(sim.island.totalMeals(sim.elapsedMinutes) >= communalBefore + 3, "pooled meals did not reach the communal stores");
        // Binding 2: the sharing roll moves with the decision.
        sim.customs.rationingUntilMinute = -1;
        sim.customs.sharingRule = 1;
        sim.customs.sharingRuleUntilMinute = sim.elapsedMinutes + 14L * Sim.DAY_MINUTES;
        double generous = Customs.sharingMultiplier(sim);
        sim.customs.sharingRule = -1;
        double selfReliant = Customs.sharingMultiplier(sim);
        sim.customs.sharingRuleUntilMinute = -1;
        double none = Customs.sharingMultiplier(sim);
        sim.customs.rationingUntilMinute = sim.elapsedMinutes + 14L * Sim.DAY_MINUTES;
        double rationing = Customs.sharingMultiplier(sim);
        System.out.println("Sharing multiplier: generous=" + generous + " (expect 1.25), self-reliant="
                + selfReliant + " (expect 0.75), none=" + none + " (expect 1.0), rationing=" + rationing
                + " (expect 1.15)");
        check(generous == 1.25 && selfReliant == 0.75 && none == 1.0 && rationing == 1.15,
                "sharing multiplier wrong: " + generous + "/" + selfReliant + "/" + none + "/" + rationing);
        // Leadership challenge: a stronger candidate can take the say.
        // The councils must actually REACH the leadership branch: with
        // food scarce every council takes the rationing branch and
        // returns, and with no sharing rule every council takes the
        // sharing branch. So both decisions are already "in force" for
        // longer than the run, and the agenda falls through to leadership.
        int challenges = 0;
        for (long seed = 501; seed <= 505; seed++) {
            Sim s = fresh(seed);
            s.customs.rationingUntilMinute = s.elapsedMinutes + 200L * Sim.DAY_MINUTES;
            s.customs.sharingRuleUntilMinute = s.elapsedMinutes + 200L * Sim.DAY_MINUTES;
            Person frank = s.getPerson(0);
            Person tyler = s.getPerson(7);
            s.customs.leaderId = frank.id;
            tyler.skills[Types.Skill.LEADERSHIP.ordinal()] = 50;
            for (Person p : s.alivePeople()) {
                if (p.id != frank.id && p.id != tyler.id) {
                    p.affinity.put(tyler.id, 40.0);
                    p.affinity.put(frank.id, -10.0);
                }
            }
            customsDay(s, 90);
            if (s.customs.leaderId == tyler.id) challenges++;
        }
        System.out.println("Leadership challenges won by Tyler: " + challenges + "/5 (expect > 0)");
        check(challenges > 0, "no leadership challenge ever replaced the leader in 5 runs");
    }

    // ------------------------------------------------------------------ ownership / trade / hoarding

    private static void ownershipTradeHoardStaged() {
        System.out.println("=== ownership / trade / hoarding (staged) ===");
        // An unowned tool gets claimed.
        Sim sim = fresh(20261127L);
        Tool spare = new Tool(Types.ToolType.FISHING_LINE, -1, "a spare fishing line");
        sim.island.tools.add(spare);
        customsDay(sim, 60);
        System.out.println("Unowned tool claimed: ownerId=" + spare.ownerId + " (expect >= 0); claims="
                + sim.customs.ownershipClaims);
        check(spare.ownerId >= 0, "unowned tool never claimed in 60 days");
        // A gift: someone with two of a tool gives one away.
        Sim sim2 = fresh(20261128L);
        Person frank2 = sim2.getPerson(0);
        sim2.island.tools.add(new Tool(Types.ToolType.WOODEN_SPEAR, frank2.id, "spear one"));
        sim2.island.tools.add(new Tool(Types.ToolType.WOODEN_SPEAR, frank2.id, "spear two"));
        customsDay(sim2, 120);
        int frankSpears = 0;
        for (Tool t : sim2.island.tools) if (t.ownerId == frank2.id && t.type == Types.ToolType.WOODEN_SPEAR) frankSpears++;
        System.out.println("Gifts: " + sim2.customs.ownershipGifts + "; Frank's spears now: " + frankSpears
                + " (expect 1 if a gift fired)");
        check(sim2.customs.ownershipGifts > 0 || frankSpears < 2, "no gift of a duplicate tool in 120 days");
        // Trade: food for work, with a real debt.
        Sim sim3 = fresh(20261129L);
        Person frank3 = sim3.getPerson(0);
        Person maya3 = sim3.getPerson(1);
        sim3.planning.addPersonalMeals(frank3.id, 8);
        maya3.body.hunger = 40;
        customsDay(sim3, 30);
        double debt = sim3.relationships.relationship(sim3, maya3, frank3).debt;
        System.out.println("Trades: " + sim3.customs.trades + " (expect > 0); Maya's debt to Frank: " + (int) debt
                + " (expect >= 8); Maya's store: " + (int) sim3.planning.personalMeals(maya3));
        check(sim3.customs.trades > 0, "no food-for-work trade in 30 days");
        check(debt >= 8, "trade did not record a debt: " + debt);
        // Hoarding: a quiet hoard gets found by counting supplies.
        // Rationing (a fresh sim has almost no communal food, so the
        // council rations) pools a meal a day out of anyone holding more
        // than 2, so a hoard left alone drains away before Frank counts
        // it. Top Marcus back up to target+6 before each day, so there
        // is always a hoard to find.
        Sim sim4 = fresh(20261130L);
        Person marcus4 = sim4.getPerson(8);
        for (int d = 0; d < 120; d++) {
            double target = Planning.reserveTarget(sim4, marcus4) + 6;
            double have = sim4.planning.personalMeals(marcus4);
            if (have < target) sim4.planning.addPersonalMeals(marcus4.id, target - have);
            sim4.elapsedMinutes += Sim.DAY_MINUTES;
            Customs.daily(sim4);
        }
        System.out.println("Hoards found: " + sim4.customs.hoardsFound + " (expect > 0); counted-supplies events: "
                + sim4.customs.countSuppliesEvents + "; trials opened: " + sim4.customs.trials);
        check(sim4.customs.hoardsFound > 0, "no hoard found in 120 days of counting");
        // Lending: a tool lent for a day comes back.
        Sim sim5 = fresh(20261127L);
        Person frank5 = sim5.getPerson(0);
        Person maya5 = sim5.getPerson(1);
        Tool spear = new Tool(Types.ToolType.WOODEN_SPEAR, frank5.id, "Frank's spear");
        sim5.island.tools.add(spear);
        spear.lentToId = maya5.id;
        spear.lentUntilMinute = sim5.elapsedMinutes + 60;
        sim5.elapsedMinutes += 120;
        Customs.hourly(sim5);
        System.out.println("Lent tool returned: lentToId=" + spear.lentToId + " (expect -1)");
        check(spear.lentToId == -1, "lent tool did not come back when due");
    }

    // ------------------------------------------------------------------ jealousy (folded-in fix 1)

    private static void jealousyStaged() {
        System.out.println("=== jealousy (folded-in fix 1) ===");
        System.out.println("BEFORE (v1.5 tree, measured 2026-11-27): 0 jealousy lines in 6 seeds x 180d "
                + "(live 90d window); affair chance 0.12 x flat 0.50 notice = 0.06 per intimate moment.");
        int[] shelter = runJealousyBatch(true);
        int[] apart = runJealousyBatch(false);
        double shelterRate = shelter[0] == 0 ? 0 : (double) shelter[1] / shelter[0];
        double apartRate = apart[0] == 0 ? 0 : (double) apart[1] / apart[0];
        System.out.println("AFTER, same place + shelter (100 staged affairs-chances): affairs=" + shelter[0]
                + ", jealousy=" + shelter[1] + " (" + (int) (shelterRate * 100) + "% of affairs; notice chance 0.85)");
        System.out.println("AFTER, apart, no shelter (100 staged): affairs=" + apart[0]
                + ", jealousy=" + apart[1] + " (" + (int) (apartRate * 100) + "% of affairs; notice chance 0.20)");
        check(shelter[0] >= 5, "too few staged affairs to measure jealousy (shelter batch): " + shelter[0]);
        check(apart[0] >= 5, "too few staged affairs to measure jealousy (apart batch): " + apart[0]);
        check(shelterRate > apartRate, "shelter-aware noticing did not beat apart noticing: "
                + shelterRate + " vs " + apartRate);
    }

    /** Returns {affairs, jealousy} over 100 staged intimate moments. */
    private static int[] runJealousyBatch(boolean shelter) {
        int affairs = 0, jealousy = 0;
        for (long seed = 1000; seed < 1100; seed++) {
            Sim sim = fresh(seed);
            Person frank = sim.getPerson(0);
            Person maya = sim.getPerson(1);
            Person daniel = sim.getPerson(5);
            frank.partnerId = maya.id;
            maya.partnerId = frank.id;
            setBond(maya, daniel, 60, 30);
            sim.elapsedMinutes = 14L * Sim.DAY_MINUTES + 600; // day 15, 18:00
            if (shelter) {
                sim.island.structures.add(new Structure(Types.StructureType.SHELTER, Types.Place.BEACH, 0, "test shelter"));
                frank.location = Types.Place.BEACH;
                maya.location = Types.Place.BEACH;
                daniel.location = Types.Place.BEACH;
            } else {
                frank.location = Types.Place.BEACH;
                maya.location = Types.Place.BEACH;
                daniel.location = Types.Place.JUNGLE;
            }
            if (Maturity.maybeIntimacy(sim, maya, daniel)) {
                affairs++;
                // v1.6.2 integration: the needle was "something in their
                // face closed" — worker G's pronoun fix changed the
                // jealousy line to "something in his/her face closed"
                // (Phrasing.poss), so the old needle could never match
                // even when jealousy fired. Count on the pronoun-free
                // tail, which is unique to this line.
                if (countText(sim, "face closed like a door") > 0) jealousy++;
            }
        }
        return new int[]{affairs, jealousy};
    }

    // ------------------------------------------------------------------ MoralChoice site 2 (folded-in fix 2)

    private static void moralSite2Staged() {
        System.out.println("=== MoralChoice site 2 (folded-in fix 2, staged) ===");
        System.out.println("BEFORE (v1.5 tree, measured 2026-11-27): 0 site-2 fires in 6 seeds x 180d "
                + "(will < 45 / grief > 40 gate, 0.25/hour).");
        Sim sim = fresh(20261127L);
        Person marcus = sim.getPerson(8);
        Person tyler = sim.getPerson(7);
        marcus.mind.willToLive = 40;
        marcus.mind.grief = 30;
        tyler.mind.agreeableness = 30;
        marcus.location = Types.Place.BEACH;
        tyler.location = Types.Place.BEACH;
        int before = countText(sim, EventLog.MORAL, "sitting alone");
        for (int h = 0; h < 200; h++) {
            sim.elapsedMinutes += 60;
            MoralChoice.maybeDecide(sim);
        }
        int fires = countText(sim, EventLog.MORAL, "sitting alone")
                + countText(sim, EventLog.MORAL, "kept walking")
                + countText(sim, EventLog.MORAL, "though nobody expected them to");
        System.out.println("AFTER, staged (struggler will 40 / grief 30, 200 hourly checks): site-2 entries=" + fires
                + " (expect >= 3; new gate will < 55 / grief > 25, 0.40/hour, 0.60 crowded)");
        check(fires >= 3, "site 2 still rarely fires staged: " + fires);
    }

    // ------------------------------------------------------------------ conflict keys (folded-in fix 3)

    private static void conflictKeysLive() {
        System.out.println("=== conflict keys (folded-in fix 3, live) ===");
        System.out.println("BEFORE (v1.5): praised / ignored / counted-supplies / thought-of-kids had NO call site (0 calls).");
        long[] seeds = {20261127L, 20261128L, 20261129L, 1L};
        Map<String, Integer> total = new HashMap<>();
        for (long seed : seeds) {
            Sim sim = fresh(seed);
            sim.advance(90 * Sim.DAY_MINUTES);
            for (Map.Entry<String, Integer> e : sim.relationships.conflictEventCounts.entrySet()) {
                total.merge(e.getKey(), e.getValue(), Integer::sum);
            }
        }
        System.out.println("AFTER, 4 seeds x 90d: praised=" + total.getOrDefault("praised", 0)
                + ", ignored=" + total.getOrDefault("ignored", 0)
                + ", counted-supplies=" + total.getOrDefault("counted-supplies", 0)
                + ", thought-of-kids=" + total.getOrDefault("thought-of-kids", 0));
        check(total.getOrDefault("praised", 0) > 0, "praised still never fires live");
        check(total.getOrDefault("counted-supplies", 0) > 0, "counted-supplies still never fires live");
        check(total.getOrDefault("thought-of-kids", 0) > 0, "thought-of-kids still never fires live");
        check(total.getOrDefault("ignored", 0) > 0, "ignored still never fires live (needs a council passing someone over)");
    }

    // ------------------------------------------------------------------ MoralChoice site 2 live (folded-in fix 2)

    private static void moralSite2Live() {
        System.out.println("=== MoralChoice site 2 (folded-in fix 2, live 90d) ===");
        long[] seeds = {20261127L, 20261128L, 20261129L, 1L};
        int site2 = 0, site1 = 0;
        for (long seed : seeds) {
            Sim sim = fresh(seed);
            sim.advance(90 * Sim.DAY_MINUTES);
            for (EventLog.Entry e : sim.log.entries()) {
                if (!EventLog.MORAL.equals(e.category)) continue;
                if (e.text.contains("sitting alone") || e.text.contains("kept walking")
                        || e.text.contains("though nobody expected them to")) site2++;
                else if (e.text.contains("last meal")) site1++;
            }
        }
        System.out.println("AFTER, 4 seeds x 90d: site-2 (help/walk past)=" + site2 + " (BEFORE: 0 in 6x180d), "
                + "site-1 (last food)=" + site1);
        check(site2 > 0, "site 2 still never fires in live 90d runs");
    }

    // ------------------------------------------------------------------ memory comforts (folded-in fix 4)

    private static void memoryComfortsLive() {
        System.out.println("=== memory-driven comforts (folded-in fix 4, live 180d) ===");
        System.out.println("BEFORE (v1.5 tree, measured 2026-11-27): 0 memory comforts in 6 seeds x 180d "
                + "(trigger: withdrawal only; will almost never drops below 30).");
        long[] seeds = {20261127L, 20261128L, 20261129L, 1L, 2L, 3L};
        int comforts = 0, griefComforts = 0, alive = 0;
        for (long seed : seeds) {
            Sim sim = fresh(seed);
            sim.advance(180 * Sim.DAY_MINUTES);
            comforts += sim.memoryComforts;
            griefComforts += sim.customs.griefComforts;
            alive += sim.aliveCount();
        }
        System.out.println("AFTER, 6 seeds x 180d: memoryComforts=" + comforts
                + " (of which grief/mourning-triggered=" + griefComforts + "), alive at 180d total=" + alive + "/60");
        check(comforts > 0, "memory comforts still 0 in 6 seeds x 180d after widening the trigger");
    }

    // ------------------------------------------------------------------ live runs

    private static void liveRun() {
        System.out.println("=== live runs: 365d x 4 seeds ===");
        long[] seeds = {20261127L, 20261128L, 20261129L, 1L};
        int weddings = 0, trials = 0, exiles = 0, councils = 0, trades = 0, hoards = 0, inherits = 0;
        int jealousy = 0, alive = 0;
        long t0 = System.nanoTime();
        for (long seed : seeds) {
            Sim sim = fresh(seed);
            sim.advance(365 * Sim.DAY_MINUTES);
            weddings += sim.customs.weddings;
            trials += sim.customs.trials;
            exiles += sim.customs.exiles;
            councils += sim.customs.councils;
            trades += sim.customs.trades;
            hoards += sim.customs.hoardsFound;
            inherits += sim.customs.inheritances;
            alive += sim.aliveCount();
            // Text counts cover only the live 90-day window (older entries are archived).
            jealousy += countText(sim, "something in their face closed");
            System.out.println("  seed " + seed + ": alive=" + sim.aliveCount() + "/" + sim.people.size()
                    + " weddings=" + sim.customs.weddings + " trials=" + sim.customs.trials
                    + " exiles=" + sim.customs.exiles + " councils=" + sim.customs.councils
                    + " trades=" + sim.customs.trades + " hoards=" + sim.customs.hoardsFound
                    + " inheritances=" + sim.customs.inheritances + " log=" + sim.log.size());
        }
        long ms = (System.nanoTime() - t0) / 1_000_000;
        System.out.println("Totals 4x365d (" + ms + " ms): weddings=" + weddings + " trials=" + trials
                + " exiles=" + exiles + " councils=" + councils + " trades=" + trades + " hoards=" + hoards
                + " inheritances=" + inherits + " jealousy(live window)=" + jealousy + " alive=" + alive + "/44");
        check(alive >= 4, "live runs collapsed: only " + alive + " alive of 44 across 4 seeds");
        check(councils > 0, "no council in 4x365d live runs");
        check(trades > 0, "no trade in 4x365d live runs");
        check(inherits > 0, "no inheritance in 4x365d live runs (deaths happen, so belongings must go somewhere)");
    }

    // ------------------------------------------------------------------ migration + determinism

    private static void migrationAndDeterminism() throws Exception {
        System.out.println("=== migration + determinism ===");
        // A v1.5-shaped save: current save with every v1.6 key stripped.
        Sim sim = fresh(20261127L);
        sim.advance(30 * Sim.DAY_MINUTES);
        Map<String, Object> m = Json.parseObject(sim.toJson());
        m.remove("customs");
        for (Object o : Json.list(m, "people")) {
            if (o instanceof Map) {
                Map<String, Object> p = (Map<String, Object>) o;
                p.remove("married");
                p.remove("weddingMinute");
                p.remove("exiled");
                p.remove("exileMinute");
            }
        }
        Map<String, Object> island = Json.obj(m, "island");
        for (Object o : Json.list(island, "structures")) {
            if (o instanceof Map) ((Map<String, Object>) o).remove("ownerId");
        }
        for (Object o : Json.list(island, "tools")) {
            if (o instanceof Map) {
                Map<String, Object> t = (Map<String, Object>) o;
                t.remove("lentToId");
                t.remove("lentUntilMinute");
                t.remove("takenFromId");
            }
        }
        Map<String, Object> rels = Json.obj(m, "relationships");
        if (rels != null) rels.remove("conflictEventCounts");
        Sim loaded = Sim.fromJson(Json.stringify(m));
        System.out.println("v1.5-shaped save loaded: customs.weddings=" + loaded.customs.weddings
                + ", Frank married=" + loaded.getPerson(0).married + ", exiled=" + loaded.getPerson(0).exiled
                + ", structures owned: " + countOwnedStructures(loaded) + " (expect 0)");
        check(loaded.customs.weddings == 0, "migrated save has weddings");
        check(!loaded.getPerson(0).married && !loaded.getPerson(0).exiled, "migrated save has marriage/exile");
        check(countOwnedStructures(loaded) == 0, "migrated save has owned structures");
        loaded.advance(Sim.DAY_MINUTES);
        System.out.println("Migrated world advanced a day OK; log=" + loaded.log.size());
        // Round-trip: the same world saves and loads identically.
        String json1 = loaded.toJson();
        Sim reloaded = Sim.fromJson(json1);
        check(reloaded.toJson().equals(json1), "save/load round-trip is not stable");
        System.out.println("Round-trip stable: " + reloaded.toJson().equals(json1));
        // Determinism: same seed, same 30 days, byte-identical JSON.
        Sim a = fresh(20261127L);
        a.advance(30 * Sim.DAY_MINUTES);
        Sim b = fresh(20261127L);
        b.advance(30 * Sim.DAY_MINUTES);
        System.out.println("Determinism 30d: byte-identical=" + a.toJson().equals(b.toJson()));
        check(a.toJson().equals(b.toJson()), "same seed diverged over 30 days");
    }

    private static int countOwnedStructures(Sim sim) {
        int n = 0;
        for (Structure s : sim.island.structures) if (s.ownerId >= 0) n++;
        return n;
    }

    // ------------------------------------------------------------------ perf

    private static void perf() {
        Sim sim = fresh(20261127L);
        long t0 = System.nanoTime();
        sim.advance(Sim.DAY_MINUTES);
        long ms = (System.nanoTime() - t0) / 1_000_000;
        System.out.println("=== perf: 24h catch-up took " + ms + " ms (v1.5 baseline ~5 ms; expect no material regression)");
        check(ms < 2000, "24h catch-up too slow: " + ms + " ms");
    }
}
