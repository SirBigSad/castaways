package com.castaway.sim.engine;

import java.util.List;
import java.util.Map;

/**
 * v2.0 Phase 2b gate probe: households / school / apprenticeship +
 * visible reconciliation.
 *
 * <p>Staged: compile once against the NEW tree, then run against the OLD
 * tree classes (must FAIL) and the NEW tree classes (must PASS). Each
 * section is wrapped so a missing method on the old tree is recorded as
 * a FAIL, not a crash that hides the other sections.
 *
 * <p>Run: {@code java -cp <classes> com.castaway.sim.engine.ProbeV20Phase2b}
 */
public final class ProbeV20Phase2b {

    private static final long START_EPOCH = 1795737600000L; // 2026-11-27 00:00 UTC
    private static int failures = 0;

    private static void check(boolean ok, String msg) {
        if (!ok) {
            failures++;
            System.out.println("FAIL: " + msg);
        } else {
            System.out.println("ok: " + msg);
        }
    }

    /** A staged island-born person (fresh Mind, default body/activity). */
    private static Person staged(Sim sim, int id, String first, int ageYears, boolean female) {
        Person p = new Person(id, first, "Test", ageYears, female, "", "",
                new Mind(0.5, 0.5, 0.5, 0.5, 0.5));
        sim.people.add(p);
        return p;
    }

    private static boolean logMentions(Sim sim, String needle) {
        for (EventLog.Entry e : sim.log.entries()) {
            if (e != null && e.text != null && e.text.contains(needle)) return true;
        }
        return false;
    }

    public static void main(String[] args) throws Exception {
        // --- 1. Shape: new state starts empty ------------------------------
        try {
            Sim s = Sim.create(20261127L, START_EPOCH);
            check(s.civilization.schoolPlace() == null, "schoolPlace null before the first session");
            check(s.civilization.schoolPlaceName() == null, "schoolPlaceName null before the first session");
            check(s.civilization.apprenticeships.isEmpty(), "no apprenticeships at start");
            check(s.civilization.activeApprenticeships() == 0, "no active apprenticeships at start");
            check(s.pairFormation.grandchildrenBorn == 0, "no grandchildren at start");
            check(s.pairFormation.sharedMeals == 0, "no shared meals at start");
            check(Sim.VERSION == 3, "Sim.VERSION stays 3 (got " + Sim.VERSION + ")");
        } catch (Throwable t) {
            failures++;
            System.out.println("FAIL: shape threw " + t);
        }

        // --- 2. Extended families: grandchildren ----------------------------
        try {
            Sim s = Sim.create(20261127L, START_EPOCH);
            Person frank = s.getPerson(0);
            Person grace = s.getPerson(6);
            PairFormation.Household h = s.pairFormation.forcePair(s, frank, grace);
            check(h != null, "forcePair formed a household");
            // A child who grew up in that household, now a mother herself.
            Person kid = staged(s, 100, "Kid", 20, true);
            h.children.add(kid.id);
            Person baby = staged(s, 101, "Baby", 0, false);
            baby.motherId = kid.id;
            s.pairFormation.tickDaily(s);
            check(h.grandchildren.contains(baby.id), "grandchild recorded in the grandparents' household");
            check(s.pairFormation.grandchildrenBorn == 1, "grandchildrenBorn == 1 (got " + s.pairFormation.grandchildrenBorn + ")");
            check(logMentions(s, "grandparents"), "grandchild logged");
            // Second tick: no duplicate.
            s.pairFormation.tickDaily(s);
            check(s.pairFormation.grandchildrenBorn == 1, "grandchild recorded once, not twice");
        } catch (Throwable t) {
            failures++;
            System.out.println("FAIL: grandchildren threw " + t);
        }

        // --- 3. Extended families: shared meals ----------------------------
        try {
            Sim s = Sim.create(20261127L, START_EPOCH);
            Person marcus = s.getPerson(8);
            Person sophie = s.getPerson(9);
            PairFormation.Household h = s.pairFormation.forcePair(s, marcus, sophie);
            marcus.location = Types.Place.COVE;
            sophie.location = Types.Place.COVE;
            marcus.activity = Types.Activity.REST;
            sophie.activity = Types.Activity.REST;
            marcus.body.hunger = 80;
            sophie.body.hunger = 80;
            s.pairFormation.sharedMeal(s, h);
            check(s.pairFormation.sharedMeals == 1, "one shared meal (got " + s.pairFormation.sharedMeals + ")");
            check(logMentions(s, "shared their evening meal"), "shared meal logged");
            // Sleep coherence: a sleeping partner means no meal.
            marcus.activity = Types.Activity.SLEEP;
            s.pairFormation.sharedMeal(s, h);
            check(s.pairFormation.sharedMeals == 1, "no shared meal while a partner sleeps");
            marcus.activity = Types.Activity.REST;
            // Different places: no meal.
            sophie.location = Types.Place.BEACH;
            s.pairFormation.sharedMeal(s, h);
            check(s.pairFormation.sharedMeals == 1, "no shared meal apart");
            // Desperate hunger: no meal.
            sophie.location = Types.Place.COVE;
            marcus.body.hunger = 10;
            s.pairFormation.sharedMeal(s, h);
            check(s.pairFormation.sharedMeals == 1, "no shared meal when desperate");
        } catch (Throwable t) {
            failures++;
            System.out.println("FAIL: shared meals threw " + t);
        }

        // --- 4. School place: set once, on the first session ---------------
        try {
            Sim s = Sim.create(20261127L, START_EPOCH);
            Person child = staged(s, 100, "Kid", 5, false);
            Person teacher = s.civilization.schoolTeacher(s);
            if (teacher == null) {
                Person daniel = s.getPerson(5);
                daniel.practice(Types.Skill.COOKING, 60);
                teacher = s.civilization.schoolTeacher(s);
            }
            check(teacher != null, "a school teacher exists");
            teacher.location = Types.Place.COVE;
            s.civilization.teachSchool(s);
            check(s.civilization.schoolPlace() == Types.Place.COVE,
                    "school place is the teacher's place (got " + s.civilization.schoolPlace() + ")");
            check("the hidden cove".equals(s.civilization.schoolPlaceName()),
                    "school place name is 'the hidden cove' (got " + s.civilization.schoolPlaceName() + ")");
            check(s.civilization.schoolSessions == 1,
                    "one school session ran (got " + s.civilization.schoolSessions + ")");
            check(s.civilization.schoolChildrenTaught == 1,
                    "one child taught (got " + s.civilization.schoolChildrenTaught + ")");
            // The place sticks when the teacher moves.
            teacher.location = Types.Place.BEACH;
            s.civilization.teachSchool(s);
            check(s.civilization.schoolPlace() == Types.Place.COVE,
                    "school place stays put on the second session");
        } catch (Throwable t) {
            failures++;
            System.out.println("FAIL: school place threw " + t);
        }

        // --- 5. School daily shape: a session every day --------------------
        try {
            Sim s = Sim.create(20261127L, START_EPOCH);
            staged(s, 100, "Kid", 5, false);
            Person daniel = s.getPerson(5);
            daniel.practice(Types.Skill.COOKING, 60);
            int before = s.civilization.schoolSessions;
            s.civilization.tickDaily(s);
            check(s.civilization.schoolSessions == before + 1,
                    "one school session per daily tick (got " + s.civilization.schoolSessions + ", was " + before + ")");
            s.civilization.tickDaily(s);
            check(s.civilization.schoolSessions == before + 2,
                    "school meets daily, not on a coin toss (got " + s.civilization.schoolSessions + ")");
        } catch (Throwable t) {
            failures++;
            System.out.println("FAIL: school daily shape threw " + t);
        }

        // --- 6. School at-risk craft: the sole knower's craft is taught ----
        try {
            Sim s = Sim.create(20261127L, START_EPOCH);
            Person child = staged(s, 100, "Kid", 5, false);
            Person daniel = s.getPerson(5);
            daniel.practice(Types.Skill.COOKING, 100);
            Person teacher = s.civilization.schoolTeacher(s);
            check(teacher != null, "teacher found for at-risk test");
            // FISHING has no seeded knower: make the teacher its sole knower.
            check(s.knowledge.knowerCount(s, Knowledge.Craft.FISHING) == 0,
                    "no seeded fishing knower (got " + s.knowledge.knowerCount(s, Knowledge.Craft.FISHING) + ")");
            teacher.practice(Types.Skill.FISHING, 60);
            s.knowledge.setLevel(teacher.id, Knowledge.Craft.FISHING, 55);
            check(s.knowledge.soleKnower(s, Knowledge.Craft.FISHING) == teacher,
                    "teacher is the sole fishing knower");
            // The teacher's BEST skill is cooking (100); the at-risk craft
            // is fishing (60). The school must teach fishing.
            s.civilization.teachSchool(s);
            check(Math.abs(child.skill(Types.Skill.FISHING) - 0.8) < 1e-9,
                    "at-risk craft taught: child fishing +0.8 (got " + child.skill(Types.Skill.FISHING) + ")");
            check(child.skill(Types.Skill.COOKING) == 0,
                    "best skill NOT taught when an at-risk craft exists (cooking got " + child.skill(Types.Skill.COOKING) + ")");
        } catch (Throwable t) {
            failures++;
            System.out.println("FAIL: at-risk craft threw " + t);
        }

        // --- 7. Apprenticeship: form, learn, complete, master-death end ----
        try {
            Sim s = Sim.create(20261127L, START_EPOCH);
            Person master = s.getPerson(8); // Marcus
            master.practice(Types.Skill.TOOL_MAKING, 60);
            master.activity = Types.Activity.REST;
            s.knowledge.setLevel(master.id, Knowledge.Craft.TOOL_MAKING, 55);
            Person youth = staged(s, 100, "Youth", 15, false);
            youth.activity = Types.Activity.REST;
            s.knowledge.setLevel(youth.id, Knowledge.Craft.TOOL_MAKING, 30);
            Civilization.Apprenticeship ap = s.civilization.formApprenticeship(s, master, youth, Types.Skill.TOOL_MAKING);
            check(ap != null, "apprenticeship formed");
            check(s.civilization.activeApprenticeships() == 1, "one active apprenticeship");
            check(s.civilization.apprenticeshipsFormed == 1, "apprenticeshipsFormed == 1");
            check(logMentions(s, "apprentice"), "formation logged");
            // A second pairing for the same learner is refused.
            check(s.civilization.formApprenticeship(s, master, youth, Types.Skill.TOOL_MAKING) == null,
                    "no second active apprenticeship for one learner");
            s.civilization.apprenticeTick(s);
            check(ap.lessons == 1, "one lesson after one tick (got " + ap.lessons + ")");
            check(ap.active(), "still active after one lesson");
            s.civilization.apprenticeTick(s);
            check(ap.lessons == 2, "two lessons after two ticks");
            s.civilization.apprenticeTick(s);
            check(!ap.active(), "completed once the craft reaches KNOWS");
            check("completed".equals(ap.endReason), "end reason completed (got " + ap.endReason + ")");
            check(s.civilization.apprenticeshipsCompleted == 1, "apprenticeshipsCompleted == 1");
            check(logMentions(s, "has learned how to make tools"), "completion announced by the knowledge wire");
            // Master-death end.
            Person youth2 = staged(s, 101, "Youth2", 14, true);
            youth2.activity = Types.Activity.REST;
            Civilization.Apprenticeship ap2 = s.civilization.formApprenticeship(s, master, youth2, Types.Skill.TOOL_MAKING);
            check(ap2 != null, "second apprenticeship formed");
            master.alive = false;
            s.civilization.apprenticeTick(s);
            check(!ap2.active() && "master died".equals(ap2.endReason),
                    "master death ends the pairing (got " + ap2.endReason + ")");
            check(s.civilization.apprenticeshipsCompleted == 1, "death end is not a completion");
        } catch (Throwable t) {
            failures++;
            System.out.println("FAIL: apprenticeship threw " + t);
        }

        // --- 8. Visible reconciliation: apology + forgiveness recorded -----
        try {
            Sim s = Sim.create(20261127L, START_EPOCH);
            Person a = s.getPerson(0);
            Person b = s.getPerson(6);
            Relationship ab = s.relationships.relationship(s, a, b);
            Relationship ba = s.relationships.relationship(s, b, a);
            ab.resentment = 40;
            ba.resentment = 40;
            Maturity.apologize(s, a, b);
            check(Math.abs(ab.resentment - 28) < 1e-9 && Math.abs(ba.resentment - 28) < 1e-9,
                    "apology eases resentment -12 both ways (got " + ab.resentment + " / " + ba.resentment + ")");
            check(ab.repairs == 1 && ba.repairs == 1, "apology recorded on both pairs");
            String line = s.relationships.repairLine(s, a, b);
            check(line.contains("apologised"), "repair line names the apology (got '" + line + "')");
            check(line.contains("Mended once"), "repair line counts once (got '" + line + "')");
            LoveGriefPower.recordForgiveness(s, a, b);
            check(ab.repairs == 2 && ba.repairs == 2, "forgiveness recorded too");
            line = s.relationships.repairLine(s, a, b);
            check(line.contains("forgave") && line.contains("Mended 2 times"),
                    "repair line names the forgiveness (got '" + line + "')");
            // No repairs yet: empty line.
            Sim s2 = Sim.create(20261127L, START_EPOCH);
            check(s2.relationships.repairLine(s2, s2.getPerson(1), s2.getPerson(2)).isEmpty(),
                    "repair line empty with no repairs");
        } catch (Throwable t) {
            failures++;
            System.out.println("FAIL: reconciliation threw " + t);
        }

        // --- 9. JSON round-trip: the new state persists ----------------------
        try {
            Sim s = Sim.create(20261127L, START_EPOCH);
            Person frank = s.getPerson(0);
            Person grace = s.getPerson(6);
            PairFormation.Household h = s.pairFormation.forcePair(s, frank, grace);
            Person kid = staged(s, 100, "Kid", 20, true);
            h.children.add(kid.id);
            Person baby = staged(s, 101, "Baby", 0, false);
            baby.motherId = kid.id;
            s.pairFormation.tickDaily(s);
            staged(s, 102, "SchoolKid", 5, false);
            Person daniel = s.getPerson(5);
            daniel.practice(Types.Skill.COOKING, 60);
            s.civilization.teachSchool(s);
            Person master = s.getPerson(8);
            Person youth = staged(s, 103, "Youth", 15, false);
            s.civilization.formApprenticeship(s, master, youth, Types.Skill.TOOL_MAKING);
            Maturity.apologize(s, frank, grace);
            Map<String, Object> json = s.toJsonMap();
            Sim s2 = Sim.fromJsonMap(json);
            check(s2.pairFormation.grandchildrenBorn == 1, "grandchildren survive a round-trip");
            check(s2.civilization.schoolPlace() != null, "school place survives a round-trip");
            check(s2.civilization.apprenticeships.size() == 1, "apprenticeship survives a round-trip");
            check(s2.relationships.relationship(s2, s2.getPerson(0), s2.getPerson(6)).repairs == 1,
                    "repair survives a round-trip");
        } catch (Throwable t) {
            failures++;
            System.out.println("FAIL: round-trip threw " + t);
        }

        System.out.println(failures == 0 ? "PROBE PASS" : "PROBE FAIL (" + failures + " failures)");
        if (failures > 0) System.exit(1);
    }
}
