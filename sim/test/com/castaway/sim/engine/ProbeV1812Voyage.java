package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.List;

/**
 * v1.8.12 probe (worker W1) — voyage presence gate + thirst ordering
 * (deep audit gaps 3, 4, 5).
 *
 * <ul>
 *   <li>(a) during a voyage, no dialogue / meal / medicine / craft /
 *       witness line names an at-sea person;</li>
 *   <li>(b) a thirst-0 voyager coming ashore drinks before sleeping and
 *       survives the first hour ashore (and comes ashore with energy
 *       restored to at least 30);</li>
 *   <li>(c) sleep is cut for critical thirst — and NOT cut when thirst
 *       is not critical.</li>
 * </ul>
 *
 * <p>Staging notes: fibre and clay are drained before the (a) voyage so
 * the Livelihood rope/cloth/kiln makers — whose bestSkilled() has no
 * at-sea guard (Livelihood.java, NOT owned by W1) — cannot fire and
 * name the voyager through a path this probe is not testing. Frank is
 * given extra metformin for the same reason: SlowSickness.frankDaily
 * spends a pill a day with no at-sea guard (SlowSickness.java, NOT
 * owned by W1), so a pills-out line during a long voyage is a known
 * open leak, recorded in V1812-W1.md — not something this probe can
 * close. The same treatment applies to two leaks the probe found live
 * in the merged tree: FaithArt.maybeMakeJewelry gifts a necklace to an
 * at-sea wearer (FaithArt.java) and MoralChoice.shareMeal hands the
 * last meal to an at-sea person (MoralChoice.java) — both counted
 * separately in (a), never failed here. What (a) does prove is every
 * path W1 owns: dialogue pairing, witness tails, meal sharing,
 * herb medicine, raft-joint craft credit and the social/comfort resolves.
 *
 * <p>Run: {@code java -cp <classes> com.castaway.sim.engine.ProbeV1812Voyage}
 */
public final class ProbeV1812Voyage {

    private static int failures = 0;
    private static final long START_EPOCH = 1795737600000L; // 2026-11-27 08:00 UTC

    public static void main(String[] args) throws Exception {
        voyagePresence();
        ashoreThirstFirst();
        sleepCut();
        System.out.println("\nPROBE DONE — " + (failures == 0 ? "ALL CHECKS PASSED"
                : failures + " CHECK(S) FAILED"));
        if (failures > 0) throw new AssertionError(failures + " probe check(s) failed");
    }

    private static void check(boolean ok, String msg) {
        if (!ok) {
            failures++;
            System.out.println("FAIL: " + msg);
        }
    }

    private static Person byFirstName(Sim sim, String first) {
        for (Person p : sim.people) {
            if (first.equals(p.firstName)) return p;
        }
        return null;
    }

    // ------------------------------------------------------------ (a) voyage

    private static void voyagePresence() {
        Sim sim = Sim.create(20261127L, START_EPOCH);
        Person frank = byFirstName(sim, "Frank");
        check(frank != null, "(a) Frank not found in founders");
        if (frank == null) return;
        // Keep unowned makers out of the window (see class doc).
        sim.island.addResource(Types.Resource.FIBRE, -sim.island.resource(Types.Resource.FIBRE));
        sim.island.addResource(Types.Resource.CLAY, -sim.island.resource(Types.Resource.CLAY));
        frank.metforminPills = 10;
        Escape.startVoyage(sim, List.of(frank));
        check(Escape.isAtSea(sim, frank.id), "(a) Frank is not at sea after startVoyage");
        int base = sim.log.entries().size();
        // 36 hours: safely inside even the shortest (2-day) voyage, so
        // every line scanned below was written while Frank was at sea.
        sim.advance(36 * 60);
        check(Escape.isAtSea(sim, frank.id), "(a) Frank came ashore inside the 36h window — voyage was shorter than 2 days");
        int dialogue = 0, meal = 0, medicine = 0, craft = 0, witness = 0, craftWearerOnly = 0, mealMoralChoice = 0;
        List<EventLog.Entry> entries = sim.log.entries();
        for (int i = base; i < entries.size(); i++) {
            EventLog.Entry e = entries.get(i);
            String t = e.text;
            if (t.contains("Frank was nearby, watching.") || t.contains("Frank was close by.")) {
                witness++;
                System.out.println("  witness line: [" + e.category + "] " + t);
            }
            if (EventLog.DIALOGUE.equals(e.category) && t.contains("Frank:")) {
                dialogue++;
                System.out.println("  dialogue line: " + t);
            }
            if (t.contains("meal to Frank, who needed it more")
                    || t.contains("handed his meal to Frank")
                    || t.contains("handed her meal to Frank")) {
                meal++;
                System.out.println("  meal line: [" + e.category + "] " + t);
            } else if (t.contains("gave the last meal to Frank")) {
                // MoralChoice.shareMeal hands the last meal — and +40
                // hunger, and memories both sides — to an at-sea person.
                // Real gap-3 leak, but MoralChoice.java is NOT owned by
                // W1. Counted separately and reported in V1812-W1.md.
                mealMoralChoice++;
                System.out.println("  meal line (MoralChoice leak, unowned): [" + e.category + "] " + t);
            }
            if (EventLog.HEALTH.equals(e.category) && t.contains("Frank")
                    && (t.contains("metformin") || t.contains("inhaler") || t.contains("pill"))) {
                medicine++;
                System.out.println("  medicine line: " + t);
            }
            if (EventLog.CRAFT.equals(e.category) && t.contains("Frank")) {
                // Maker credit only ("Frank made / worked / wove ..."):
                // a line naming Frank merely as the WEARER of something
                // ("Frank is wearing a shell necklace Kevin made") is
                // FaithArt.maybeMakeJewelry picking an at-sea wearer —
                // a real gap-3 leak, but in FaithArt.java, NOT owned by
                // W1. It is counted separately below and reported in
                // V1812-W1.md, not failed here.
                if (t.contains("Frank made") || t.contains("Frank worked")
                        || t.contains("Frank wove") || t.contains("Frank twisted")
                        || t.contains("Frank finished") || t.contains("Frank strung")
                        || t.contains("Frank has started") || t.contains("Frank joined")
                        || t.contains("thanks to Frank")) {
                    craft++;
                    System.out.println("  craft line: " + t);
                } else {
                    craftWearerOnly++;
                    System.out.println("  craft line (wearer-only, FaithArt leak, unowned): " + t);
                }
            }
        }
        check(dialogue == 0, "(a) " + dialogue + " dialogue line(s) named at-sea Frank");
        check(meal == 0, "(a) " + meal + " meal line(s) fed at-sea Frank");
        check(medicine == 0, "(a) " + medicine + " medicine line(s) named at-sea Frank");
        check(craft == 0, "(a) " + craft + " craft line(s) credited at-sea Frank");
        check(witness == 0, "(a) " + witness + " witness tail(s) named at-sea Frank");
        System.out.println("(a) voyage presence: 36h at sea, " + (entries.size() - base)
                + " lines scanned — dialogue " + dialogue + ", meal " + meal
                + ", medicine " + medicine + ", craft " + craft + ", witness " + witness
                + " (plus " + craftWearerOnly + " wearer-only craft line(s) from the unowned FaithArt leak"
                + " and " + mealMoralChoice + " last-meal line(s) from the unowned MoralChoice leak)");
    }

    // ------------------------------------------------- (b) ashore, thirst first

    private static void ashoreThirstFirst() {
        boolean tested = false;
        for (long seed = 1; seed <= 40 && !tested; seed++) {
            Sim sim = Sim.create(seed, START_EPOCH);
            Person frank = byFirstName(sim, "Frank");
            if (frank == null) continue;
            Escape.startVoyage(sim, List.of(frank));
            // Frank as the audit found him: parched and spent.
            frank.body.thirst = 0;
            frank.body.energy = 0;
            frank.body.hunger = 60;
            frank.body.sleep = 80;
            Escape.resolveVoyage(sim);
            if (!frank.alive || Escape.isAtSea(sim, frank.id)) continue; // lost / departed — another seed
            tested = true;
            double energyOnReturn = frank.body.energy;
            check(energyOnReturn >= 30, "(b) seed " + seed + ": came ashore with energy "
                    + (int) energyOnReturn + ", expected >= 30 (returnFromSea restore)");
            check(frank.activity == Types.Activity.IDLE, "(b) seed " + seed + ": activity after return is "
                    + frank.activity + ", expected IDLE");
            boolean sawDrink = false;
            boolean sawSleep = false;
            for (int m = 0; m < 60; m++) {
                sim.advance(1);
                if (frank.activity == Types.Activity.DRINK) sawDrink = true;
                if (frank.activity == Types.Activity.SLEEP) sawSleep = true;
            }
            check(sawDrink, "(b) seed " + seed + ": thirst-0 Frank never drank in the first hour ashore");
            check(!sawSleep, "(b) seed " + seed + ": Frank slept before drinking in the first hour ashore");
            check(frank.alive, "(b) seed " + seed + ": Frank died in the first hour ashore");
            check(frank.body.thirst > 25, "(b) seed " + seed + ": Frank's thirst after the first hour ashore is "
                    + (int) frank.body.thirst + ", expected > 25");
            System.out.println("(b) ashore thirst-first: seed " + seed + ", energy on return "
                    + (int) energyOnReturn + " (pre-restore 0), drank=" + sawDrink
                    + ", slept=" + sawSleep + ", alive=" + frank.alive
                    + ", thirst after 1h=" + (int) frank.body.thirst);
        }
        check(tested, "(b) no return outcome in 40 seeds — could not test the ashore path");
    }

    // ------------------------------------------------------------ (c) sleep cut

    private static void sleepCut() {
        Sim sim = Sim.create(20261127L, START_EPOCH);
        Person maya = byFirstName(sim, "Maya");
        Person grace = byFirstName(sim, "Grace");
        check(maya != null && grace != null, "(c) Maya / Grace not found in founders");
        if (maya == null || grace == null) return;
        // Maya: asleep, critically thirsty — the cut must wake her.
        maya.activity = Types.Activity.SLEEP;
        maya.activityMinutesLeft = 300;
        maya.activityElapsed = 100;
        maya.body.thirst = 20;
        maya.body.energy = 80;
        maya.body.sleep = 50;
        maya.body.hunger = 60;
        // Grace: asleep, merely a bit thirsty — the cut must NOT wake her.
        grace.activity = Types.Activity.SLEEP;
        grace.activityMinutesLeft = 300;
        grace.activityElapsed = 100;
        grace.body.thirst = 50;
        grace.body.energy = 80;
        grace.body.sleep = 50;
        grace.body.hunger = 60;
        int base = sim.log.entries().size();
        sim.advance(1);
        check(maya.activity == Types.Activity.DRINK,
                "(c) critically thirsty Maya was not woken to drink — activity is " + maya.activity);
        check(grace.activity == Types.Activity.SLEEP,
                "(c) Grace (thirst 50) was woken from sleep — activity is " + grace.activity);
        boolean cutLine = false;
        for (int i = base; i < sim.log.entries().size(); i++) {
            if (sim.log.entries().get(i).text.contains("wakes up parched")) cutLine = true;
        }
        check(cutLine, "(c) no 'wakes up parched' line was logged for Maya");
        System.out.println("(c) sleep cut: Maya thirst 20 -> " + maya.activity
                + " (cut line logged: " + cutLine + "); Grace thirst 50 -> " + grace.activity);
    }
}
