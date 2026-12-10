package com.castaway.sim.engine;

/**
 * v1.7.6 coordinator audit #2 (NOT a release gate, NOT shipped):
 * resolves the care-line discrepancy — ProbeV17EndsOfLife section (B)
 * found 0 care lines in the live log while AuditV176 (chunked advance)
 * found 289. Tests (a) exact probe replication (single advance, no
 * section A first) and (b) section (A) first, then (B) — the probe's
 * process order — to see whether chunking or cross-section state is
 * responsible.
 *
 * Run: cd sim && javac --release 17 -d /tmp/v176audit2
 * $(find src test -name '*.java') && java -cp /tmp/v176audit2
 * com.castaway.sim.engine.AuditV176b [alone|afterA]
 */
public final class AuditV176b {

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

    private static int countLog(Sim sim, String category, String sub) {
        int n = 0;
        for (EventLog.Entry e : sim.log.entries()) {
            if (category.equals(e.category) && e.text.contains(sub)) n++;
        }
        return n;
    }

    private static int countLogAnyOf(Sim sim, String category, String... subs) {
        int n = 0;
        for (EventLog.Entry e : sim.log.entries()) {
            if (!category.equals(e.category)) continue;
            for (String sub : subs) {
                if (e.text.contains(sub)) { n++; break; }
            }
        }
        return n;
    }

    public static void main(String[] args) {
        boolean afterA = args.length > 0 && "afterA".equals(args[0]);
        if (afterA) {
            runA();
        }
        runB();
    }

    private static void runA() {
        System.out.println("=== (A) first, as the probe does ===");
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
        sim.advance(180 * Sim.DAY_MINUTES);
        System.out.println("  (A) done: alive=" + sim.aliveCount() + " play=" + sim.endsOfLife.playEvents
                + " firstLoves=" + sim.endsOfLife.firstLoves);
    }

    private static void runB() {
        System.out.println("=== (B) elders 540d, single advance, seed 20261127, Frank 82 / Grace 76 ===");
        Sim sim = fresh(20261127L);
        Person frank = sim.getPerson(0);
        Person grace = sim.getPerson(6);
        frank.ageYears = 82;
        grace.ageYears = 76;
        sim.advance(540 * Sim.DAY_MINUTES);
        System.out.println("  alive=" + sim.aliveCount() + "/" + sim.people.size()
                + " dementiaOnsets=" + sim.endsOfLife.dementiaOnsets
                + " caregivingStarts=" + sim.endsOfLife.caregivingStarts
                + " caregivingActs=" + sim.endsOfLife.caregivingActs
                + " lastWords=" + sim.endsOfLife.lastWordsCount);
        int careAny = countLogAnyOf(sim, EventLog.SOCIAL, "sat with", "walk to the stream", "brought");
        int careLooking = countLog(sim, EventLog.SOCIAL, "looking after");
        System.out.println("  probe's exact care check: countLogAnyOf=" + careAny
                + " countLog(looking after)=" + careLooking);
        // Breakdown by substring, so we know which lines these are.
        System.out.println("    'sat with'=" + countLog(sim, EventLog.SOCIAL, "sat with")
                + " 'walk to the stream'=" + countLog(sim, EventLog.SOCIAL, "walk to the stream")
                + " 'brought'=" + countLog(sim, EventLog.SOCIAL, "brought")
                + " 'looking after'=" + careLooking);
        // Log shape: size, minute range, and a few sample care lines.
        long min = Long.MAX_VALUE, max = Long.MIN_VALUE;
        for (EventLog.Entry e : sim.log.entries()) {
            if (e.minute < min) min = e.minute;
            if (e.minute > max) max = e.minute;
        }
        System.out.println("  liveLogSize=" + sim.log.size() + " minuteRange day "
                + (min / Sim.DAY_MINUTES + 1) + ".." + (max / Sim.DAY_MINUTES + 1)
                + " archiveDays=" + sim.log.archive.days().size());
        int shown = 0;
        for (EventLog.Entry e : sim.log.entries()) {
            if (EventLog.SOCIAL.equals(e.category) && e.text.contains("sat with") && shown < 3) {
                System.out.println("    sample day " + (e.minute / Sim.DAY_MINUTES + 1) + ": " + e.text);
                shown++;
            }
        }
        System.out.println("  deaths:");
        for (Person p : sim.people) {
            if (!p.alive) {
                System.out.println("    " + p.firstName + " died day " + (p.deathMinute / Sim.DAY_MINUTES + 1)
                        + " cause=" + p.deathCause);
            }
        }
    }
}
