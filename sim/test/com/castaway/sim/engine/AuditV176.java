package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.List;

/**
 * v1.7.6 coordinator audit (NOT a release gate, NOT shipped): diagnoses
 * the 4 ProbeV17EndsOfLife failures and the LifeCycleProbe live-birth
 * dip on suite 1. Replicates EOL sections (A) and (B) exactly and prints
 * death timelines, first-love / care-act log presence (live log AND
 * archive), and food stores; then measures the forced-birth live rate
 * over 100 fresh seeds to tell a small-sample dice artifact from a
 * systematically broken birth mechanism.
 *
 * Run: cd sim && javac --release 17 -d /tmp/v176audit
 * $(find src test -name '*.java') && java -cp /tmp/v176audit
 * com.castaway.sim.engine.AuditV176
 */
public final class AuditV176 {

    private static final long START_EPOCH = 1795737600000L; // 2026-11-27 08:00 UTC

    private static Sim fresh(long seed) {
        return Sim.create(seed, START_EPOCH);
    }

    private static Person islandChild(int id, String first, String last, int age, boolean female) {
        Person c = new Person(id, first, last, age, female, "born on the island",
                "Born on the island.", new Mind(50, 50, 50, 50, 50));
        c.location = Types.Place.BEACH;
        c.motherId = 2; // Hannah
        return c;
    }

    public static void main(String[] args) {
        auditA();
        auditB();
        birthRate();
    }

    private static void auditA() {
        System.out.println("=== AUDIT (A) children 180d, seed 20261127 ===");
        Sim sim = fresh(20261127L);
        Person child1 = islandChild(10, "Wren", "Brooks", 5, true);
        Person child2 = islandChild(11, "Ada", "Brooks", 4, true);
        Person teen = islandChild(12, "Noor", "Park", 15, true);
        sim.people.add(child1);
        sim.people.add(child2);
        sim.people.add(teen);
        sim.nextPersonId = 13;
        Person maya = sim.getPerson(1);
        teen.changeAffinity(1, 60);
        maya.changeAffinity(12, 40);
        for (int chunk = 0; chunk < 6; chunk++) {
            sim.advance(30 * Sim.DAY_MINUTES);
            System.out.println("  day " + ((chunk + 1) * 30) + ": alive=" + sim.aliveCount()
                    + "/" + sim.people.size() + " mealsInStore=" + (int) sim.island.totalMeals(sim.elapsedMinutes)
                    + " play=" + sim.endsOfLife.playEvents + " firstLoves=" + sim.endsOfLife.firstLoves);
        }
        System.out.println("  deaths:");
        for (Person p : sim.people) {
            if (!p.alive) {
                System.out.println("    " + p.firstName + " " + p.lastName + " age " + p.ageYears
                        + " died day " + (p.deathMinute / Sim.DAY_MINUTES + 1)
                        + " cause=" + p.deathCause + (p.departed ? " DEPARTED" : ""));
            }
        }
        // First-love line: live log AND archive, with the day it fired.
        String[] loveSubs = {"fallen in love", "keeps finding reasons to be wherever", "in love for the first time"};
        int liveLove = 0;
        long loveMinute = -1;
        for (EventLog.Entry e : sim.log.entries()) {
            for (String s : loveSubs) {
                if (EventLog.SOCIAL.equals(e.category) && e.text.contains(s)) {
                    liveLove++;
                    if (loveMinute < 0) loveMinute = e.minute;
                }
            }
        }
        int archLove = 0;
        int archLoveDay = -1;
        for (LogArchive.DaySummary d : sim.log.archive.days()) {
            for (String h : d.headlines) {
                if (h == null) continue;
                for (String s : loveSubs) {
                    if (h.contains(s)) { archLove++; if (archLoveDay < 0) archLoveDay = d.day; }
                }
            }
        }
        System.out.println("  firstLoves counter=" + sim.endsOfLife.firstLoves
                + " liveLogLoveLines=" + liveLove + (loveMinute >= 0 ? " firstDay=" + (loveMinute / Sim.DAY_MINUTES + 1) : "")
                + " archiveLoveHeadlines=" + archLove + (archLoveDay >= 0 ? " firstDay=" + (archLoveDay + 1) : ""));
        System.out.println("  archive days=" + sim.log.archive.days().size()
                + " liveLogSize=" + sim.log.size());
        // What do the archive headlines actually look like around a love line?
        for (LogArchive.DaySummary d : sim.log.archive.days()) {
            for (String h : d.headlines) {
                if (h != null && h.toLowerCase().contains("love")) {
                    System.out.println("    archive day " + (d.day + 1) + " headline: " + h);
                }
            }
        }
    }

    private static void auditB() {
        System.out.println("=== AUDIT (B) elders 540d, seed 20261127, Frank 82 / Grace 76 ===");
        Sim sim = fresh(20261127L);
        Person frank = sim.getPerson(0);
        Person grace = sim.getPerson(6);
        frank.ageYears = 82;
        grace.ageYears = 76;
        for (int chunk = 0; chunk < 18; chunk++) {
            sim.advance(30 * Sim.DAY_MINUTES);
            System.out.println("  day " + ((chunk + 1) * 30) + ": alive=" + sim.aliveCount()
                    + "/" + sim.people.size() + " mealsInStore=" + (int) sim.island.totalMeals(sim.elapsedMinutes)
                    + " caregivingActs=" + sim.endsOfLife.caregivingActs
                    + " dementiaOnsets=" + sim.endsOfLife.dementiaOnsets);
            if (sim.aliveCount() == 0) break;
        }
        System.out.println("  deaths:");
        for (Person p : sim.people) {
            if (!p.alive) {
                System.out.println("    " + p.firstName + " " + p.lastName + " age " + p.ageYears
                        + " died day " + (p.deathMinute / Sim.DAY_MINUTES + 1)
                        + " cause=" + p.deathCause + (p.departed ? " DEPARTED" : ""));
            }
        }
        String[] careSubs = {"sat with", "walk to the stream", "brought", "looking after"};
        int liveCare = 0;
        long lastCareMinute = -1;
        for (EventLog.Entry e : sim.log.entries()) {
            for (String s : careSubs) {
                if (EventLog.SOCIAL.equals(e.category) && e.text.contains(s)) {
                    liveCare++;
                    lastCareMinute = e.minute;
                }
            }
        }
        int archCare = 0;
        int lastArchCareDay = -1;
        for (LogArchive.DaySummary d : sim.log.archive.days()) {
            for (String h : d.headlines) {
                if (h == null) continue;
                for (String s : careSubs) {
                    if (h.contains(s)) { archCare++; lastArchCareDay = d.day; }
                }
            }
        }
        System.out.println("  caregivingActs counter=" + sim.endsOfLife.caregivingActs
                + " liveLogCareLines=" + liveCare + (lastCareMinute >= 0 ? " lastDay=" + (lastCareMinute / Sim.DAY_MINUTES + 1) : "")
                + " archiveCareHeadlines=" + archCare + (lastArchCareDay >= 0 ? " lastDay=" + (lastArchCareDay + 1) : ""));
        System.out.println("  liveLogSize=" + sim.log.size() + " archiveDays=" + sim.log.archive.days().size());
    }

    private static int runForcedBirth(long seed) {
        Sim run = Sim.create(seed, START_EPOCH);
        run.advance(30 * Sim.DAY_MINUTES);
        Person m2 = run.getPerson(1);
        Person d2 = run.getPerson(5);
        m2.changeAffinity(5, 90);
        d2.changeAffinity(1, 90);
        m2.changeTrust(5, 50);
        d2.changeTrust(1, 50);
        m2.cycleStartMinute = run.elapsedMinutes - 12L * Sim.DAY_MINUTES;
        int tries = 0;
        while (!m2.pregnant && tries++ < 50) Fertility.maybeConceive(run, m2, d2);
        if (!m2.pregnant) return 0;
        long due = m2.dueMinute;
        long remaining = (due - run.elapsedMinutes) + 2L * Sim.DAY_MINUTES;
        while (remaining > 0) {
            long step = Math.min(remaining, 30L * Sim.DAY_MINUTES);
            run.advance((int) step);
            remaining -= step;
            if (m2.alive) {
                m2.body.conditions.removeIf(c -> c.type == Types.ConditionType.INFECTION
                        || c.type == Types.ConditionType.ILLNESS);
                run.disease.active.removeIf(i -> i.personId == m2.id);
                m2.body.hunger = Math.max(m2.body.hunger, 80);
                m2.body.thirst = Math.max(m2.body.thirst, 80);
                m2.body.sleep = Math.max(m2.body.sleep, 80);
            }
        }
        if (countLog(run, EventLog.BIRTH, "Maya has gone into labour") < 1) return 0;
        Person newborn = null;
        for (Person p : run.people) if (p.motherId == 1) newborn = p;
        if (newborn == null) return 1;
        if (countLog(run, EventLog.BIRTH, "gave birth") < 1) return 1;
        return 2;
    }

    private static int countLog(Sim sim, String category, String sub) {
        int n = 0;
        for (EventLog.Entry e : sim.log.entries()) {
            if (category.equals(e.category) && e.text.contains(sub)) n++;
        }
        return n;
    }

    private static void birthRate() {
        System.out.println("=== AUDIT birth rate over 100 fresh seeds (1000..1099) ===");
        int live = 0, labours = 0, noLabour = 0;
        List<Long> stillSeeds = new ArrayList<>();
        for (long seed = 1000; seed < 1100; seed++) {
            int o = runForcedBirth(seed);
            if (o >= 1) labours++;
            if (o == 2) live++;
            if (o == 0) noLabour++;
            if (o == 1) stillSeeds.add(seed);
        }
        System.out.println("  100 seeds: live=" + live + " labours=" + labours + " noLabour=" + noLabour
                + " liveRate=" + String.format("%.2f", labours == 0 ? 0 : (double) live / labours));
        System.out.println("  stillbirth seeds: " + stillSeeds);
    }
}
