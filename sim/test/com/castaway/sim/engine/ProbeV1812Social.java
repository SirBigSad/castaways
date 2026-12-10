package com.castaway.sim.engine;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * v1.8.12 W4 probe for the social layer (audit-1 gaps 5, 7, 8, 9, 11,
 * 12, 14, 15). NOT shipped in the APK — lives in sim/test/.
 *
 * <p>Proves, with numbers, that each gap is really closed:
 * <ul>
 *   <li>(a) an intent persists across decisions until it is done or
 *       abandoned with a reason, and survives save/load;</li>
 *   <li>(b) a warm dialogue nudges affinity up and a terse one nudges
 *       it down, and a warm exchange sometimes plants a kindness
 *       memory;</li>
 *   <li>(c) a third-person topic appears after a notable
 *       third-person event;</li>
 *   <li>(d) manner/moment lines never contradict the person's
 *       activity or place, over several seeds;</li>
 *   <li>(e) summarizeSince leads with event sentences, then counts.</li>
 * </ul>
 *
 * <p>Run: {@code java -cp <classes> com.castaway.sim.engine.ProbeV1812Social}
 */
public final class ProbeV1812Social {

    private static int failures = 0;

    public static void main(String[] args) throws Exception {
        intentLifecycle();
        intentPersistsAcrossDecisions();
        intentSaveLoad();
        dialogueAffinity();
        thirdPersonTopic();
        mannerAndMomentGates();
        summarizeLeadsWithEvents();
        liveRun();
        System.out.println("\nPROBE DONE — " + (failures == 0 ? "ALL CHECKS PASSED"
                : failures + " CHECK(S) FAILED"));
        if (failures > 0) throw new AssertionError(failures + " probe check(s) failed");
    }

    // ------------------------------------------------------------------ (a)

    private static void intentLifecycle() {
        System.out.println("=== (a) intent lifecycle: set / complete / abandon ===");
        Sim sim = Sim.create(20261127L, 1795737600000L);
        Person frank = sim.getPerson(0);
        Intentions.setIntent(frank, Types.Activity.BUILD_RAFT, null);
        check(Intentions.hasIntent(frank), "intent not set");
        check("the raft".equals(Intentions.currentIntent(frank)),
                "intent label wrong: " + Intentions.currentIntent(frank));
        check(!Intentions.isDone(sim, frank), "fresh raft intent already done");
        Intentions.completeIntent(sim, frank);
        check(!Intentions.hasIntent(frank), "intent not cleared on completion");
        check(logContains(sim, "finished the raft"),
                "no completion line logged for the raft intent");
        Intentions.setIntent(frank, Types.Activity.BUILD_COLLECTOR, null);
        Intentions.abandonIntent(sim, frank, "the rain never came");
        check(!Intentions.hasIntent(frank), "intent not cleared on abandonment");
        check(logContains(sim, "gave up on the rain collector — the rain never came"),
                "abandonment line missing its reason");
        System.out.println("  set/complete/abandon with reason: OK");
    }

    private static void intentPersistsAcrossDecisions() {
        System.out.println("=== (a) intent persists across live decisions ===");
        Sim sim = Sim.create(20261127L, 1795737600000L);
        Person frank = sim.getPerson(0);
        Intentions.setIntent(frank, Types.Activity.BUILD_RAFT, null);
        // 12 hours of live decisions: the raft cannot finish in that
        // time, so the intent must either still be there or have ended
        // with a logged completion/abandonment line — never vanish.
        for (int h = 0; h < 12; h++) {
            sim.advance(60);
            if (!Intentions.hasIntent(frank)) break;
        }
        boolean stillThere = Intentions.hasIntent(frank);
        boolean endedWithLine = logContains(sim, "finished the raft")
                || logContains(sim, "gave up on the raft");
        check(stillThere || endedWithLine,
                "raft intent vanished without a completion or abandonment line");
        System.out.println("  after 12h live: intent present=" + stillThere
                + ", endedWithLine=" + endedWithLine);
    }

    private static void intentSaveLoad() throws Exception {
        System.out.println("=== (a) intent survives save/load ===");
        Sim sim = Sim.create(20261127L, 1795737600000L);
        Person frank = sim.getPerson(0);
        Intentions.setIntent(frank, Types.Activity.BUILD_RAFT, null);
        frank.intentSetMinute = 42;
        Path tmp = Files.createTempFile("castaway-w4-intent", ".json");
        try {
            sim.saveToFile(tmp);
            Sim reloaded = Sim.loadFromFile(tmp);
            Person loaded = reloaded.getPerson(0);
            check(Intentions.hasIntent(loaded), "intent lost across save/load");
            check("the raft".equals(Intentions.currentIntent(loaded)),
                    "intent label wrong after load: " + Intentions.currentIntent(loaded));
            check(Types.Activity.BUILD_RAFT == Intentions.currentIntentActivity(loaded),
                    "intent activity wrong after load");
            check(loaded.intentSetMinute == 42, "intent set minute lost across save/load");
            System.out.println("  save/load round-trip keeps the intent: OK");
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    // ------------------------------------------------------------------ (b)

    private static void dialogueAffinity() {
        System.out.println("=== (b) dialogue nudges affinity by topic warmth ===");
        Sim sim = Sim.create(20261127L, 1795737600000L);
        Person frank = sim.getPerson(0), rosa = sim.getPerson(4);
        frank.affinity.put(rosa.id, 0.0);
        rosa.affinity.put(frank.id, 0.0);
        Aliveness.applyDialogueEffects(sim, frank, rosa, "warm");
        check(frank.affinityTo(rosa.id) == 0.5, "warm nudge not +0.5: " + frank.affinityTo(rosa.id));
        check(rosa.affinityTo(frank.id) == 0.5, "warm nudge not mutual");
        Aliveness.applyDialogueEffects(sim, frank, rosa, "terse");
        check(frank.affinityTo(rosa.id) == 0.0, "terse nudge not -0.5: " + frank.affinityTo(rosa.id));
        Aliveness.applyDialogueEffects(sim, frank, rosa, "work");
        check(frank.affinityTo(rosa.id) == 0.0, "work topic moved affinity");
        // A warm exchange sometimes plants a kindness memory.
        boolean planted = false;
        for (int i = 0; i < 40 && !planted; i++) {
            Aliveness.applyDialogueEffects(sim, frank, rosa, "warm");
            for (Memory m : frank.mind.episodic) {
                if (Memory.KINDNESS_RECEIVED.equals(m.kind) && m.people.contains(rosa.id)) {
                    planted = true;
                }
            }
        }
        check(planted, "no kindness memory planted in 40 warm exchanges");
        // Affinity stays clamped after many warm exchanges.
        check(frank.affinityTo(rosa.id) <= 100 && frank.affinityTo(rosa.id) >= -100,
                "affinity out of range after repeated nudges");
        System.out.println("  warm +0.5 / terse -0.5 / work 0, kindness memory planted: OK");
    }

    // ------------------------------------------------------------------ (c)

    private static void thirdPersonTopic() {
        System.out.println("=== (c) third-person topic after a third-person event ===");
        Sim sim = Sim.create(20261127L, 1795737600000L);
        Person frank = sim.getPerson(0), rosa = sim.getPerson(4), maya = sim.getPerson(1);
        frank.changeAffinity(rosa.id, 20);
        rosa.changeAffinity(frank.id, 20);
        sim.log(sim.elapsedMinutes, EventLog.HEALTH, maya.id, "Maya broke her shin.");
        Person third = Aliveness.findThirdPerson(sim, frank, rosa);
        check(third != null && third.id == maya.id,
                "findThirdPerson did not return Maya after her injury");
        // Live: the pair talks, and some exchange names a third person.
        frank.activity = Types.Activity.IDLE;
        rosa.activity = Types.Activity.IDLE;
        frank.activityMinutesLeft = 100000;
        rosa.activityMinutesLeft = 100000;
        boolean namedThird = false;
        for (int attempt = 0; attempt < 6 && !namedThird; attempt++) {
            int before = sim.dialogues.size();
            Aliveness.maybeDialogue(sim, frank, rosa);
            for (int i = before; i < sim.dialogues.size(); i++) {
                Dialogue d = sim.dialogues.get(i);
                for (String line : d.lines) {
                    if (namesThirdPerson(line, frank, rosa)) namedThird = true;
                }
            }
            sim.advance(180);
            frank.activity = Types.Activity.IDLE;
            rosa.activity = Types.Activity.IDLE;
            frank.activityMinutesLeft = 100000;
            rosa.activityMinutesLeft = 100000;
        }
        check(namedThird, "no dialogue named a third person in 6 attempts after Maya's injury");
        System.out.println("  third-person topic appears live: OK");
    }

    private static boolean namesThirdPerson(String line, Person a, Person b) {
        if (line == null) return false;
        String[] cast = {"Frank", "Maya", "Hannah", "Kevin", "Rosa",
                "Daniel", "Grace", "Tyler", "Marcus", "Sophie"};
        for (String name : cast) {
            if (line.contains(name) && !name.equals(a.firstName) && !name.equals(b.firstName)) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ (d)

    private static void mannerAndMomentGates() {
        System.out.println("=== (d) manner/moment lines never contradict activity/place ===");
        // Manner pools name the job.
        Sim sim = Sim.create(20261127L, 1795737600000L);
        Person frank = sim.getPerson(0);
        frank.body.thirst = 80;
        frank.body.hunger = 80;
        checkManner(sim, frank, Types.Activity.COLLECT_WATER, Types.Place.STREAM,
                "hauling", "gourds", "splashing", "dipping", "carrying", "wading");
        checkManner(sim, frank, Types.Activity.FISH, Types.Place.BEACH,
                "line", "shallows", "casting", "wading", "fish");
        checkManner(sim, frank, Types.Activity.FORAGE, Types.Place.JUNGLE,
                "fruit", "basket", "branches", "bush");
        checkManner(sim, frank, Types.Activity.HUNT, Types.Place.JUNGLE,
                "quiet", "tracking", "crouched", "stalking", "smoke", "waiting");
        checkManner(sim, frank, Types.Activity.COOK, Types.Place.BEACH,
                "pot", "stirring", "fire");
        checkManner(sim, frank, Types.Activity.BUILD_SHELTER, Types.Place.BEACH,
                "lashing", "shelter", "roof", "stakes", "poles");
        checkManner(sim, frank, Types.Activity.BUILD_RAFT, Types.Place.BEACH,
                "raft", "lashing", "logs", "rope");
        checkManner(sim, frank, Types.Activity.TEND_FIRE, Types.Place.BEACH,
                "fire", "embers", "coals", "flames", "wood");
        // Graded need shows in the manner (gap 14).
        frank.body.thirst = 10;
        frank.body.hunger = 80;
        checkManner(sim, frank, Types.Activity.FORAGE, Types.Place.JUNGLE,
                "tongue", "dry", "swallow", "swallowing");
        frank.body.thirst = 80;
        frank.body.hunger = 40;
        checkManner(sim, frank, Types.Activity.FISH, Types.Place.BEACH,
                "stomach", "hollow", "empty");
        frank.body.thirst = 80;
        frank.body.hunger = 80;
        // Moments: hunting in the jungle with no fire — no fire, water
        // or beach lines may ever appear.
        for (long seed : new long[]{20261127L, 777L, 12345L}) {
            Sim s = Sim.create(seed, 1795737600000L);
            Person p = s.getPerson(0);
            s.island.fireLit = false;
            p.activity = Types.Activity.HUNT;
            p.location = Types.Place.JUNGLE;
            p.activityMinutesLeft = 100000;
            p.activityElapsed = 0;
            List<String> moments = collectMoments(s, p, 25);
            for (String text : moments) {
                check(!text.contains("pokes the fire"),
                        "seed " + seed + ": fire moment while hunting in the jungle: " + text);
                check(!text.contains("water's edge") && !text.contains("shell")
                                && !text.contains("crab") && !text.contains("pebble")
                                && !text.contains("waves") && !text.contains("sand"),
                        "seed " + seed + ": water/beach moment while hunting in the jungle: " + text);
            }
            System.out.println("  seed " + seed + ": " + moments.size()
                    + " jungle moments, none contradicting place/activity");
        }
        // Moments at camp by a lit fire: no jungle-only lines.
        Sim s2 = Sim.create(20261127L, 1795737600000L);
        Person p2 = s2.getPerson(0);
        s2.island.fireLit = true;
        p2.activity = Types.Activity.REST;
        p2.location = Types.Place.BEACH;
        p2.activityMinutesLeft = 100000;
        p2.activityElapsed = 0;
        for (String text : collectMoments(s2, p2, 25)) {
            check(!text.contains("brushes a leaf aside") && !text.contains("fruit nobody else spotted"),
                    "jungle moment at camp by the fire: " + text);
        }
        System.out.println("  camp moments: no jungle-only lines: OK");
    }

    private static void checkManner(Sim sim, Person p, Types.Activity activity,
                                    Types.Place place, String... words) {
        p.activity = activity;
        p.location = place;
        p.activityElapsed = 10;
        String manner = Aliveness.sentenceParts(sim, p)[1];
        for (String w : words) {
            if (manner.toLowerCase(java.util.Locale.US).contains(w.toLowerCase(java.util.Locale.US))) {
                return;
            }
        }
        check(false, "manner for " + activity + " names nothing about the job: \"" + manner + "\"");
    }

    private static List<String> collectMoments(Sim sim, Person p, int tries) {
        // Isolated pickMoment test: bump the clock directly instead of
        // advancing the sim, so no other system logs a MOMENT entry and
        // nothing moves the person's location mid-activity (the tracked
        // location lags behind the activity — see pickMoment).
        List<String> out = new ArrayList<>();
        int before = sim.log.size();
        for (int i = 0; i < tries; i++) {
            Aliveness.maybeMoment(sim, p);
            sim.elapsedMinutes += 200;
        }
        List<EventLog.Entry> entries = sim.log.entries();
        for (int i = before; i < entries.size(); i++) {
            EventLog.Entry e = entries.get(i);
            if (EventLog.MOMENT.equals(e.category) && e.personId == p.id) {
                // The log guard appends a suffix sentence ("Down at the
                // beach, ...", "Maya was nearby, ...") that is not part
                // of the moment itself — check the first sentence only.
                String text = e.text;
                int cut = text.indexOf(". ");
                out.add(cut >= 0 ? text.substring(0, cut + 1) : text);
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ (e)

    private static void summarizeLeadsWithEvents() {
        System.out.println("=== (e) summarizeSince leads with event sentences ===");
        Sim sim = Sim.create(20261127L, 1795737600000L);
        sim.advance(60);
        long since = sim.elapsedMinutes;
        sim.log(sim.elapsedMinutes, EventLog.DISCOVERY, 1,
                "Maya found a fresh spring bubbling out of the rock.");
        sim.log(sim.elapsedMinutes, EventLog.HEALTH, 1, "Maya has a broken shin.");
        sim.advance(60);
        String summary = sim.summarizeSince(since);
        int leadPos = summary.indexOf("found a fresh spring");
        int secondPos = summary.indexOf("broken shin");
        int countsPos = summary.indexOf("alive.");
        check(leadPos >= 0, "summary does not lead with the discovery: " + summary);
        check(secondPos > leadPos, "summary lead has only one event: " + summary);
        check(countsPos > secondPos, "counts come before the lead events: " + summary);
        check(summary.startsWith("While you were away"), "summary header wrong: " + summary);
        System.out.println("  lead: " + summary.split("\n")[0]);
    }

    // ------------------------------------------------------------------ live

    private static void liveRun() {
        System.out.println("=== live run: 7 days, seeds 20261127 + 777 ===");
        for (long seed : new long[]{20261127L, 777L}) {
            Sim sim = Sim.create(seed, 1795737600000L);
            sim.advance(7 * Sim.DAY_MINUTES);
            int dialogues = sim.dialogues.size();
            check(dialogues > 0, "seed " + seed + ": no dialogues in 7 days");
            // No dialogue line may name a dead person or a speaker.
            for (Dialogue d : sim.dialogues) {
                Person a = sim.getPerson(d.speakerId);
                Person b = sim.getPerson(d.listenerId);
                check(Aliveness.exchangeNamesValid(sim, a, b,
                        d.lines.toArray(new String[0])),
                        "seed " + seed + ": dialogue names a dead person or a speaker: " + d.joinedText());
            }
            // Affinity never leaves its range after a week of nudges.
            for (Person p : sim.people) {
                for (double v : p.affinity.values()) {
                    check(v >= -100 && v <= 100, "seed " + seed + ": affinity out of range: " + v);
                }
            }
            // A "tomorrow" thought must name a real intent, never a
            // placeholder or an empty job.
            for (Person p : sim.people) {
                for (Thought t : p.mind.thoughts) {
                    if ("tomorrow".equals(t.trigger)) {
                        check(!t.text.contains("{intent}"),
                                "seed " + seed + ": tomorrow thought with unfilled placeholder: " + t.text);
                        check(!t.text.contains("finish .") && !t.text.contains("finish  "),
                                "seed " + seed + ": tomorrow thought with empty intent: " + t.text);
                    }
                }
            }
            System.out.println("  seed " + seed + ": " + dialogues + " dialogues, "
                    + sim.log.size() + " log entries, all name-gated, affinity in range");
        }
    }

    // ------------------------------------------------------------------ util

    private static boolean logContains(Sim sim, String needle) {
        for (EventLog.Entry e : sim.log.entries()) {
            if (e.text != null && e.text.contains(needle)) return true;
        }
        return false;
    }

    private static void check(boolean ok, String message) {
        if (!ok) {
            failures++;
            System.out.println("FAIL: " + message);
        }
    }
}
