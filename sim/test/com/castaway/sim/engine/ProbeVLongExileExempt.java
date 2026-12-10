package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.List;

/**
 * v1.9.1 longevity round-5 exile murder-exemption probe.
 *
 * <p>Spec: suite-vlongevity/round5-exemption-spec.md §7. Every check uses
 * full {@code Sim.advance} — never {@code customsDay}, which never runs
 * {@code DarkDeeds.hourly} and so cannot see a murder at all.
 *
 * <p>Run:
 * {@code cd sim && javac --release 17 -d <classes> $(find src test -name '*.java')
 * && java -cp <classes> com.castaway.sim.engine.ProbeVLongExileExempt}
 *
 * <p>Tree state: M1 present, M3 absent (no round-5 M3 code in sim/src at
 * probe-writing time). NOT shipped in the APK — lives in sim/test/.
 */
public final class ProbeVLongExileExempt {

    private static final long START_EPOCH = 1795737600000L; // 2026-11-27 08:00 UTC
    private static int failures = 0;

    private static void check(boolean ok, String msg) {
        if (!ok) {
            failures++;
            System.out.println("FAIL: " + msg);
        }
    }

    private static Sim fresh(long seed) {
        return Sim.create(seed, START_EPOCH);
    }

    /** Copy of ProbeVLongExile.exileStaged: set needs, then cast out. */
    private static Person exileStaged(Sim sim, int personId, String reason,
            double hunger, double thirst, double willToLive) {
        Person p = sim.getPerson(personId);
        p.body.hunger = hunger;
        p.body.thirst = thirst;
        p.mind.willToLive = willToLive;
        Customs.exile(sim, p, reason);
        return p;
    }

    /** Give a club: Tool condition defaults to 100, so hasWeapon is true. */
    private static void armAttacker(Sim sim, int personId) {
        Person p = sim.getPerson(personId);
        if (p == null || !p.alive) return;
        sim.island.tools.add(new Tool(Types.ToolType.CLUB, personId,
                "a heavy stick, carried by " + p.firstName));
    }

    /** Plant a weight-90 BETRAYAL memory: resentmentTo ≈ 90, above the 70 gate. */
    private static void forceGrudge(Sim sim, int attackerId, int victimId) {
        Person a = sim.getPerson(attackerId);
        if (a == null || !a.alive) return;
        a.mind.rememberEvent("They betrayed me and I will never forgive them.",
                Memory.BETRAYAL, 90, sim.elapsedMinutes, victimId);
    }

    /** Murdered = dead by INJURY with a murder death note. */
    private static boolean isMurdered(Person p) {
        return !p.alive && p.deathCause == Types.DeathCause.INJURY
                && (p.deathNote.contains("was killed by") || p.deathNote.contains("was found dead"));
    }

    /** "Murdered by" a named killer: witnessed note names them, or the
     *  unsolved-killing record names them (sampled daily — discovery at
     *  3%/day usually leaves the record visible for weeks). */
    private static boolean murderedBy(Sim sim, Person victim, int killerId, String killerName,
            boolean unsolvedSeen) {
        if (!victim.alive && victim.deathCause == Types.DeathCause.INJURY
                && victim.deathNote.contains("was killed by " + killerName)) return true;
        return unsolvedSeen;
    }

    // Per-sim records kept for Arms C/D/E (computed inside A/B, reported after).
    private static final List<String> armARecords = new ArrayList<>();
    private static final List<String> armB1Records = new ArrayList<>();
    private static final List<String> armB2Records = new ArrayList<>();
    private static int armAMurdered = 0, armAMurderedWitnessed = 0, armAMurderedUnwitnessed = 0;
    private static int armATotalLiesThefts = 0;
    private static int armAMurderTrials = 0;
    private static int armB1MurderTrials = 0, armB2MurderTrials = 0;

    private static boolean hasMurderChargeTrial(Sim sim) {
        for (Customs.Trial t : sim.customs.trialRecord()) {
            if ("murder".equals(t.charge)) return true;
        }
        return false;
    }

    // ------------------------------------------------------------ Arm A

    private static void armAVictimExempt() {
        System.out.println("=== Arm A: victim-exempt — camp killers cannot murder the exile (seeds 501-512, 30d) ===");
        int murdered = 0;
        int grudgeHeld = 0, grudgeDenom = 0;
        int witnessed = 0, unwitnessed = 0;
        int totalBeachDays = 0;
        for (long seed = 501; seed <= 512; seed++) {
            Sim sim = fresh(seed);
            Person marcus = exileStaged(sim, 8, "murder", 70, 70, 70);
            int[] attackers = {0, 1, 2, 3, 4, 5, 6, 7, 9};
            int beachDays = 0;
            for (int day = 0; day < 30; day++) {
                if (day % 7 == 0) {
                    for (int a : attackers) {
                        armAttacker(sim, a);
                        forceGrudge(sim, a, 8);
                    }
                }
                sim.advance(Sim.DAY_MINUTES);
                if (marcus.alive && marcus.location == Types.Place.BEACH) beachDays++;
            }
            totalBeachDays += beachDays;
            boolean m = isMurdered(marcus);
            if (m) {
                murdered++;
                if (marcus.deathNote.contains("was killed by")) witnessed++;
                else unwitnessed++;
            }
            // A3: at least one living attacker still holds resentment > 70 at day 30.
            boolean anyGrudge = false, anyAttackerAlive = false;
            for (int a : attackers) {
                Person ap = sim.getPerson(a);
                if (ap != null && ap.alive) {
                    anyAttackerAlive = true;
                    if (ap.mind.resentmentTo(8) > 70) anyGrudge = true;
                }
            }
            if (anyAttackerAlive) {
                grudgeDenom++;
                if (anyGrudge) grudgeHeld++;
            }
            int liesThefts = sim.darkDeeds.totalLies + sim.darkDeeds.totalThefts;
            armATotalLiesThefts += liesThefts;
            boolean murderTrial = hasMurderChargeTrial(sim);
            if (murderTrial) armAMurderTrials++;
            int thefts = 0;
            for (int a : attackers) thefts += sim.darkDeeds.theftsBy(a);
            String departed = "";
            for (int a : attackers) {
                Person ap = sim.getPerson(a);
                if (ap != null && ap.alive && ap.departed) departed += ap.firstName + " ";
            }
            System.out.println("  seed " + seed + ": marcus alive=" + marcus.alive + " exiled=" + marcus.exiled
                    + " murdered=" + m + " cause=" + marcus.deathCause + " deathDay="
                    + (marcus.deathMinute < 0 ? "-" : marcus.deathMinute / Sim.DAY_MINUTES)
                    + " note=\"" + marcus.deathNote + "\" beachDays=" + beachDays
                    + " totalMurders=" + sim.darkDeeds.totalMurders
                    + " lies+thefts=" + liesThefts + " attackerThefts=" + thefts
                    + " murderTrial=" + murderTrial + " departedAttackers=[" + departed.trim() + "]");
            armARecords.add("seed " + seed + " murdered=" + m);
        }
        armAMurdered = murdered;
        armAMurderedWitnessed = witnessed;
        armAMurderedUnwitnessed = unwitnessed;
        System.out.println("  murdered: " + murdered + "/12 (witnessed=" + witnessed + " unwitnessed=" + unwitnessed + ")");
        System.out.println("  grudge still >70 at day 30: " + grudgeHeld + "/" + grudgeDenom + " sims (denominator excludes sims where all attackers died)");
        System.out.println("  beach-days total: " + totalBeachDays + " over 12 sims (mean " + String.format("%.1f", totalBeachDays / 12.0) + "/sim)");
        System.out.println("  summed lies+thefts across Arm A: " + armATotalLiesThefts);
        check(murdered == 0, "A1: 0 of 12 exiles murdered (got " + murdered + ")");
        // A2 is a fail-on-old DETECTOR, not a pass bar: it must read >= 3 on the
        // old tree and 0 on the new tree (which is A1 passing). Reported only.
        System.out.println("  DETECTOR A2: " + murdered + " murdered (old tree needs >= 3; new tree needs 0)");
        check(grudgeHeld >= 9, "A3: grudge still >70 at day 30 in >= 9 sims (got " + grudgeHeld + "/" + grudgeDenom + ")");
    }

    // ------------------------------------------------------------ Arm B1

    private static void armB1AttackerExempt() {
        System.out.println("=== Arm B1: attacker-exempt — exile killer cannot murder a camp member (seeds 521-532, 30d) ===");
        int rosaByMarcus = 0;
        int coLocDaysTotal = 0;
        for (long seed = 521; seed <= 532; seed++) {
            Sim sim = fresh(seed);
            Person marcus = exileStaged(sim, 8, "murder", 70, 70, 70);
            Person rosa = sim.getPerson(4);
            boolean unsolvedSeen = false;
            int coLocDays = 0;
            for (int day = 0; day < 30; day++) {
                if (day % 7 == 0) {
                    armAttacker(sim, 8);
                    forceGrudge(sim, 8, 4);
                }
                sim.advance(Sim.DAY_MINUTES);
                if (sim.darkDeeds.unsolvedVictimId == 4 && sim.darkDeeds.unsolvedSuspectId == 8) unsolvedSeen = true;
                if (marcus.alive && rosa.alive && marcus.location == Types.Place.BEACH
                        && rosa.location == Types.Place.BEACH) coLocDays++;
            }
            coLocDaysTotal += coLocDays;
            boolean byMarcus = murderedBy(sim, rosa, 8, "Marcus", unsolvedSeen);
            if (byMarcus) rosaByMarcus++;
            boolean murderTrial = hasMurderChargeTrial(sim);
            if (murderTrial) armB1MurderTrials++;
            System.out.println("  seed " + seed + ": rosa alive=" + rosa.alive + " murderedByMarcus=" + byMarcus
                    + " cause=" + rosa.deathCause + " deathDay="
                    + (rosa.deathMinute < 0 ? "-" : rosa.deathMinute / Sim.DAY_MINUTES)
                    + " note=\"" + rosa.deathNote + "\" marcus alive=" + marcus.alive
                    + " coLocBeachDays=" + coLocDays + " totalMurders=" + sim.darkDeeds.totalMurders
                    + " murderTrial=" + murderTrial);
            armB1Records.add("seed " + seed + " rosaByMarcus=" + byMarcus);
        }
        System.out.println("  Rosa murdered by Marcus: " + rosaByMarcus + "/12; co-located beach-days total: " + coLocDaysTotal);
        check(rosaByMarcus == 0, "B1a: Rosa never murdered by Marcus (got " + rosaByMarcus + ")");
        System.out.println("  DETECTOR B1b: " + rosaByMarcus + " Rosa-by-Marcus (old tree needs >= 2; new tree needs 0)");
    }

    // ------------------------------------------------------------ Arm B2

    private static void armB2ExileOnExile() {
        System.out.println("=== Arm B2: exile-on-exile — a fellow exile cannot murder the exile (seeds 541-552, 30d) ===");
        int marcusBySophie = 0;
        int anyExileMurder = 0;
        for (long seed = 541; seed <= 552; seed++) {
            Sim sim = fresh(seed);
            Person marcus = exileStaged(sim, 8, "murder", 70, 70, 70);
            Person sophie = exileStaged(sim, 9, "murder", 70, 70, 70);
            boolean unsolvedSeen = false; // Sophie -> Marcus
            boolean unsolvedSeenReverse = false; // Marcus -> Sophie
            for (int day = 0; day < 30; day++) {
                if (day % 7 == 0) {
                    armAttacker(sim, 9);
                    forceGrudge(sim, 9, 8);
                }
                sim.advance(Sim.DAY_MINUTES);
                if (sim.darkDeeds.unsolvedVictimId == 8 && sim.darkDeeds.unsolvedSuspectId == 9) unsolvedSeen = true;
                if (sim.darkDeeds.unsolvedVictimId == 9 && sim.darkDeeds.unsolvedSuspectId == 8) unsolvedSeenReverse = true;
            }
            boolean bySophie = murderedBy(sim, marcus, 9, "Sophie", unsolvedSeen);
            boolean byMarcus = murderedBy(sim, sophie, 8, "Marcus", unsolvedSeenReverse);
            if (bySophie) marcusBySophie++;
            if (bySophie || byMarcus) anyExileMurder++;
            boolean murderTrial = hasMurderChargeTrial(sim);
            if (murderTrial) armB2MurderTrials++;
            System.out.println("  seed " + seed + ": marcus alive=" + marcus.alive + " murderedBySophie=" + bySophie
                    + " cause=" + marcus.deathCause + " note=\"" + marcus.deathNote + "\""
                    + " sophie alive=" + sophie.alive + " murderedByMarcus=" + byMarcus
                    + " totalMurders=" + sim.darkDeeds.totalMurders + " murderTrial=" + murderTrial);
            armB2Records.add("seed " + seed + " marcusBySophie=" + bySophie + " sophieByMarcus=" + byMarcus);
        }
        System.out.println("  Marcus murdered by Sophie: " + marcusBySophie + "/12; any exile-involved murder: " + anyExileMurder + "/12");
        check(marcusBySophie == 0, "B2a: Marcus never murdered by Sophie (got " + marcusBySophie + ")");
        System.out.println("  DETECTOR B2b: " + marcusBySophie + " Marcus-by-Sophie (old tree needs >= 2; new tree needs 0)");
    }

    // ------------------------------------------------------------ Arms C/D/E

    private static void armCDE() {
        System.out.println("=== Arms C/D/E: no redirect, beach coverage, DarkDeeds still lives (from Arms A/B records) ===");
        int murderTrials = armAMurderTrials + armB1MurderTrials + armB2MurderTrials;
        System.out.println("  C1: murder-charge trials across Arms A+B1+B2: " + murderTrials + " (Arm A=" + armAMurderTrials
                + " B1=" + armB1MurderTrials + " B2=" + armB2MurderTrials + ")");
        System.out.println("  D1: Arm A old-tree murders witnessed=" + armAMurderedWitnessed
                + " unwitnessed=" + armAMurderedUnwitnessed + " (M1 precedent: 4 witnessed + 1 unwitnessed, all beach)");
        System.out.println("  E1: summed totalLies+totalThefts across Arm A: " + armATotalLiesThefts);
        check(murderTrials == 0, "C1: no trial carries charge \"murder\" (got " + murderTrials + ")");
        check(armATotalLiesThefts >= 1, "E1: summed totalLies+totalThefts across Arm A >= 1 (got " + armATotalLiesThefts + ")");
    }

    // ------------------------------------------------------------ Arm F

    private static void armFSaveLoad() throws Exception {
        System.out.println("=== Arm F: save/load (seed 20261127) ===");
        Sim sim2 = fresh(20261127L);
        Person m2 = exileStaged(sim2, 8, "murder", 70, 70, 70);
        sim2.advance(30 * Sim.DAY_MINUTES);
        String json = sim2.toJson();
        Sim loaded = Sim.fromJson(json);
        Person lm = loaded.getPerson(8);
        System.out.println("  after save/load at 30d: alive=" + lm.alive + " exiled=" + lm.exiled);
        check(lm.alive, "F1: murder-exile died before the save/load round-trip");
        check(lm.exiled, "F1: murder-exile lost the exiled flag in save/load");
        // F2: post-load, arm Rosa/Tyler/Daniel with grudges + weapons, advance 30d.
        boolean f2Murdered = false;
        if (lm.alive && lm.exiled) {
            int[] attackers = {4, 7, 5};
            for (int day = 0; day < 30; day++) {
                if (day % 7 == 0) {
                    for (int a : attackers) {
                        armAttacker(loaded, a);
                        forceGrudge(loaded, a, 8);
                    }
                }
                loaded.advance(Sim.DAY_MINUTES);
            }
            f2Murdered = isMurdered(lm);
            System.out.println("  after +30d post-load: alive=" + lm.alive + " exiled=" + lm.exiled
                    + " murdered=" + f2Murdered + " cause=" + lm.deathCause + " note=\"" + lm.deathNote + "\"");
        } else {
            System.out.println("  F2 skipped: exile not alive+exiled after load (F1 already failed)");
        }
        check(!f2Murdered, "F2: 0 murders of Marcus in 30d post-load (got " + (f2Murdered ? 1 : 0) + ")");
    }

    public static void main(String[] args) throws Exception {
        long t0 = System.currentTimeMillis();
        System.out.println("TREE: M1 present, M3 absent (round-5 exemption probe; see header)");
        armAVictimExempt();
        armB1AttackerExempt();
        armB2ExileOnExile();
        armCDE();
        armFSaveLoad();
        System.out.println("  (wall " + ((System.currentTimeMillis() - t0) / 1000) + "s)");
        System.out.println("\nPROBE DONE — " + (failures == 0 ? "ALL CHECKS PASSED"
                : failures + " CHECK(S) FAILED"));
        if (failures > 0) throw new AssertionError(failures + " probe check(s) failed");
    }
}
