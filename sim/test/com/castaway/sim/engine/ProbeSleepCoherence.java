package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * v1.7.3 sleep-coherence probe. Pedro's report (2026-11-27, v1.7.1 on his
 * phone, Day 1, 11:05 PM): people were talking, thinking and working while
 * asleep, and dialogue/thoughts did not read like real people. FAILS the
 * build on any violation. NOT shipped in the APK — lives in sim/test/.
 *
 * <p>Checks:
 * <ol>
 *   <li>Sleep violations, two independent ways per seed run (5 seeds x 30d
 *       + 1 seed x 365d): (a) the engine's own in-log counter
 *       {@code sim.sleepViolations} must be 0; (b) an hourly-snapshot
 *       reconstruction — a person asleep at BOTH hour boundaries was
 *       asleep for the entire hour, so a waking-category entry for them
 *       in that hour is a violation — EXCEPT the snapshot cannot see a
 *       mid-hour wake-up (a nap ending mid-hour, the person awake and
 *       working, then asleep again before the next boundary), so a
 *       snapshot flag counts only when the exact counter recorded the
 *       same entry (v1.8.4 arbitration; Frank day 302 proved the false
 *       positive). Snapshot-only flags are printed, not counted.</li>
 *   <li>Pedro's exact scenario shape: fresh sim, Day 1, 8:00 PM–midnight
 *       — no waking entries for anyone asleep in that window (the 11:05
 *       PM screenshot shape: Hannah asleep 3h27m with dialogue + thought
 *       at 11:05 PM).</li>
 *   <li>Forced sleep: all 10 founders put to sleep for 6 night hours —
 *       zero waking entries in that window; dreams are allowed (and
 *       counted, not asserted).</li>
 *   <li>Right-now render: at every 6h sample, no two living people share
 *       the same {@link Aliveness#sentenceParts} core or the same manner
 *       (Pedro's "dead still" / "out cold" repeats); a sleeping person's
 *       core must be a sleep core.</li>
 *   <li>Dialogue coherence: every DIALOGUE entry parses as
 *       {@code A: "..." B: "..."}; if the opener ends with "?", the reply
 *       must NOT be one of the generic acknowledgement pool (a question
 *       gets an answer, not "True enough."). Same check on stored
 *       Dialogue objects.</li>
 *   <li>Thought referents: no THOUGHT entry contains a vague-referent
 *       pattern ("what X said", "asked about home", "like a shop"); every
 *       quoted line inside a THOUGHT entry appears verbatim in a DIALOGUE
 *       entry in the same run (the quote must be real, from something
 *       actually said).</li>
 * </ol>
 * Run: {@code java -cp <classes> com.castaway.sim.engine.ProbeSleepCoherence}
 * Exits 1 and prints FAIL on any violation.
 */
public final class ProbeSleepCoherence {

    private static final long START_EPOCH = 1795737600000L; // 2026-11-27 08:00 UTC
    private static final long[] SEEDS_30D = {20261127L, 20261128L, 20261129L, 20261130L, 20261131L};
    private static final long SEED_365D = 20261127L;

    /** Generic acknowledgement replies: fine after a statement, a
     * non-sequitur after a question. This is the default repliesFor pool
     * in Aliveness (work/food/home/island/warm/comfort statements) — a
     * question opener must get its matched pair-table reply, never one
     * of these. */
    private static final Set<String> GENERIC_ACKS = new HashSet<>();
    static {
        String[] acks = {"Right. I was thinking the same thing.", "Mmm. Could be.",
                "True enough.", "Let us see how it goes.", "Fair enough. You are probably right.",
                "I hope so. We will find out soon enough.", "Sounds about right to me.",
                "I would not bet against it.", "That is one way to look at it.",
                "Fair point. I had not thought of it that way."};
        for (String a : acks) GENERIC_ACKS.add(a);
    }

    /** Sleep-core markers: a sleeping person's Right-now core must contain one. */
    private static final String[] SLEEP_MARKERS = {"asleep", "sleeping", "out cold",
            "dead to the world", "snoring", "curled up", "mumbling", "napping", "lying down"};

    private static final Pattern QUOTED = Pattern.compile("\"([^\"]+)\"");
    private static final Pattern VAGUE_SAID = Pattern.compile("what [A-Z][a-z]+ said");

    private static int failures = 0;

    private static void check(boolean cond, String msg) {
        if (!cond) {
            failures++;
            System.out.println("FAIL: " + msg);
        }
    }

    public static void main(String[] args) {
        // Pedro's exact scenario shape, on its own first (loudest signal).
        pedroScenario();
        forcedSleep();
        for (long seed : SEEDS_30D) {
            runSeed(seed, 30);
        }
        runSeed(SEED_365D, 365);
        System.out.println(failures == 0
                ? "PASS: sleep coherence — 0 violations, 0 render dups, 0 incoherent replies, 0 vague thoughts"
                : "FAIL: " + failures + " violation(s) — see above");
        if (failures != 0) System.exit(1);
    }

    // ------------------------------------------------------- Pedro's scenario

    /** Fresh sim, Day 1, 8:00 PM–midnight: the window of Pedro's 11:05 PM
     * screenshots. No waking entries for anyone asleep in that window. */
    private static void pedroScenario() {
        Sim sim = Sim.create(20261127L, START_EPOCH);
        sim.advance(12 * 60); // 08:00 -> 20:00 Day 1
        SeedState st = new SeedState();
        for (int h = 0; h < 4; h++) {
            advanceHour(sim, h * 60 + 12 * 60, st);
        }
        int asleepAt2300 = 0;
        for (Person p : sim.people) {
            if (p != null && p.alive && p.activity == Types.Activity.SLEEP) asleepAt2300++;
        }
        System.out.println("pedro-scenario Day 1 20:00-24:00: sleepViolations=" + st.sleepViolations
                + " snapshotViolations=" + st.snapshotViolations
                + " asleepAtMidnight=" + asleepAt2300);
        check(st.sleepViolations == 0, "pedro-scenario: counter violations=" + st.sleepViolations
                + " " + firstSamples(sim));
        check(st.snapshotViolations == 0, "pedro-scenario: snapshot violations=" + st.snapshotViolations
                + " " + st.snapshotExamples);
        check(sim.sleepViolations == 0, "pedro-scenario: sim.sleepViolations=" + sim.sleepViolations);
    }

    // ------------------------------------------------------------ forced sleep

    /** All 10 founders put to sleep for 6 night hours. Zero waking entries
     * in that window; dreams allowed and counted. */
    private static void forcedSleep() {
        Sim sim = Sim.create(20261127L, START_EPOCH);
        // v1.7.4 probe fix (FALSE POSITIVE, not an engine bug): the old
        // code advanced to exactly 20:00 and then forced sleep — but
        // Sim.tick() increments elapsedMinutes FIRST, so advance(2160)
        // already processes minute 2160 (the 20:00 hourly tick), and a
        // dialogue logged there by an awake Kevin was flagged by the
        // snapshot check for the chunk starting at 2160, while the
        // generation-time counter (sim.sleepViolations == 0) proved he
        // was awake when he spoke. Force at 19:00 instead, with 7h01m
        // of sleep so the stint still covers 20:00-02:00, and advance
        // the first hour unchecked so no pre-force entry can land in
        // a checked chunk.
        sim.advance(35 * 60); // to 19:00 Day 2 (night)
        int forced = 0;
        for (Person p : sim.people) {
            if (p == null || !p.alive) continue;
            p.activity = Types.Activity.SLEEP;
            p.activityMinutesLeft = 421;
            p.activityElapsed = 0;
            p.activityDetail = null;
            forced++;
        }
        sim.advance(60); // to 20:00, unchecked transition hour
        SeedState st = new SeedState();
        int personHours = 0;
        for (int h = 0; h < 6; h++) {
            Map<Integer, Types.Activity> before = snapshot(sim);
            sim.advance(60);
            Map<Integer, Types.Activity> after = snapshot(sim);
            for (Map.Entry<Integer, Types.Activity> e : before.entrySet()) {
                if (e.getValue() == Types.Activity.SLEEP && after.get(e.getKey()) == Types.Activity.SLEEP) {
                    personHours++;
                }
            }
            checkChunk(sim, h * 60 + 36 * 60, before, after, st);
        }
        int dreams = 0;
        for (EventLog.Entry e : sim.log.between(36 * 60, 42 * 60 - 1)) {
            if (EventLog.DREAM.equals(e.category)) dreams++;
        }
        System.out.println("forced-sleep 20:00-02:00: forced=" + forced + " personHoursAsleep=" + personHours
                + " sleepViolations=" + st.sleepViolations + " snapshotViolations=" + st.snapshotViolations
                + " dreams=" + dreams);
        check(personHours >= 10, "forced-sleep: only " + personHours + " person-hours asleep — the test did not take effect");
        check(st.sleepViolations == 0, "forced-sleep: counter violations=" + st.sleepViolations
                + " " + firstSamples(sim));
        check(st.snapshotViolations == 0, "forced-sleep: snapshot violations=" + st.snapshotViolations
                + " " + st.snapshotExamples);
        check(sim.sleepViolations == 0, "forced-sleep: sim.sleepViolations=" + sim.sleepViolations);
    }

    // -------------------------------------------------------------- live runs

    private static void runSeed(long seed, int days) {
        Sim sim = Sim.create(seed, START_EPOCH);
        SeedState st = new SeedState();
        int chunks = days * 24;
        for (int c = 0; c < chunks; c++) {
            advanceHour(sim, c * 60, st);
            // Right-now render check every 6 hours.
            if (c % 6 == 5) renderCheck(sim, st, seed, days, c);
        }
        // Thought-quote referents, checked at the end against every dialogue
        // quoted line seen in the whole run.
        int badQuotes = 0;
        for (String q : st.thoughtQuotes) {
            if (!st.dialogueQuotes.contains(q)) {
                badQuotes++;
                if (st.badQuoteExamples.size() < 5) st.badQuoteExamples.add("thought quotes (never said): \"" + q + "\"");
            }
        }
        int alive = 0;
        for (Person p : sim.people) if (p != null && p.alive) alive++;
        System.out.println("seed " + seed + " x " + days + "d: logEntries=" + sim.log.totalEntryCount()
                + " counterViolations=" + sim.sleepViolations
                + " snapshotViolations=" + st.snapshotViolations
                + " snapshotOnly(mid-hour wake-ups)=" + st.snapshotOnly
                + " " + st.snapshotOnlyExamples
                + " renderCoreDups=" + st.renderCoreDups + " renderMannerDups=" + st.renderMannerDups
                + " sleepCoreMisses=" + st.sleepCoreMisses
                + " incoherentReplies=" + st.incoherentReplies + " unparsableDialogue=" + st.unparsableDialogue
                + " vagueThoughts=" + st.vagueThoughts + " badQuotes=" + badQuotes
                + " alive=" + alive);
        check(sim.sleepViolations == 0, "seed " + seed + " x " + days + "d: sim.sleepViolations="
                + sim.sleepViolations + " " + firstSamples(sim));
        check(st.snapshotViolations == 0, "seed " + seed + " x " + days + "d: snapshot violations="
                + st.snapshotViolations + " " + st.snapshotExamples);
        check(st.renderCoreDups == 0, "seed " + seed + " x " + days + "d: render core dups="
                + st.renderCoreDups + " " + st.renderExamples);
        check(st.renderMannerDups == 0, "seed " + seed + " x " + days + "d: render manner dups="
                + st.renderMannerDups + " " + st.renderExamples);
        check(st.sleepCoreMisses == 0, "seed " + seed + " x " + days + "d: sleeping person without a sleep core="
                + st.sleepCoreMisses + " " + st.renderExamples);
        check(st.incoherentReplies == 0, "seed " + seed + " x " + days + "d: incoherent replies="
                + st.incoherentReplies + " " + st.dialogueExamples);
        check(st.unparsableDialogue == 0, "seed " + seed + " x " + days + "d: unparsable dialogue entries="
                + st.unparsableDialogue + " " + st.dialogueExamples);
        check(st.vagueThoughts == 0, "seed " + seed + " x " + days + "d: vague thoughts="
                + st.vagueThoughts + " " + st.thoughtExamples);
        check(badQuotes == 0, "seed " + seed + " x " + days + "d: thought quotes never said in dialogue="
                + badQuotes + " " + st.badQuoteExamples);
        // Stored dialogues (capped at 200, so this is the recent window).
        int storedBad = 0;
        for (Dialogue d : sim.dialogues) {
            if (d == null || d.lines == null || d.lines.size() < 2) continue;
            String opener = d.lines.get(0);
            String reply = d.lines.get(1);
            if (opener != null && opener.trim().endsWith("?") && GENERIC_ACKS.contains(reply)) {
                storedBad++;
                if (st.dialogueExamples.size() < 5) {
                    st.dialogueExamples.add("stored dialogue: \"" + opener + "\" -> \"" + reply + "\"");
                }
            }
        }
        check(storedBad == 0, "seed " + seed + " x " + days + "d: stored incoherent replies=" + storedBad);
    }

    /** One hour of sim, with the snapshot sleep check and the per-entry
     * dialogue/thought checks for that hour's entries. */
    private static void advanceHour(Sim sim, int chunkStartMinute, SeedState st) {
        Map<Integer, Types.Activity> before = snapshot(sim);
        sim.advance(60);
        Map<Integer, Types.Activity> after = snapshot(sim);
        checkChunk(sim, chunkStartMinute, before, after, st);
    }

    private static void checkChunk(Sim sim, int chunkStartMinute,
            Map<Integer, Types.Activity> before, Map<Integer, Types.Activity> after, SeedState st) {
        int chunkEndMinute = chunkStartMinute + 60;
        for (EventLog.Entry e : sim.log.between(chunkStartMinute, chunkEndMinute - 1)) {
            if (EventLog.isWakingCategory(e.category) && e.personId >= 0) {
                Types.Activity b = before.get(e.personId);
                Types.Activity a = after.get(e.personId);
                if (b == Types.Activity.SLEEP && a == Types.Activity.SLEEP) {
                    // v1.8.4 arbitration: the hourly snapshot cannot see
                    // a mid-hour wake-up, so it false-positives on one —
                    // Frank, day 302, seed 20261127: asleep 18:00-18:12
                    // (nap), awake tending the fire 18:13-18:43, asleep
                    // again 18:44. His 18:21 lines are legitimate (the
                    // exact engine counter at the Sim.log choke point
                    // records 0 for him), but both hour boundaries show
                    // SLEEP. The exact counter arbitrates: a snapshot
                    // flag counts only when the counter recorded the
                    // same entry (minute + category + person). A
                    // snapshot-only flag is a mid-hour wake-up — still
                    // printed, so a counter bypass would show up in
                    // the log, but it is not a violation.
                    if (counterRecorded(sim, e)) {
                        st.snapshotViolations++;
                        if (st.snapshotExamples.size() < 5) {
                            st.snapshotExamples.add("min " + e.minute + " " + e.category
                                    + " p" + e.personId + ": " + e.text);
                        }
                    } else {
                        st.snapshotOnly++;
                        if (st.snapshotOnlyExamples.size() < 5) {
                            st.snapshotOnlyExamples.add("min " + e.minute + " " + e.category
                                    + " p" + e.personId + ": " + e.text);
                        }
                    }
                }
            }
            if (EventLog.DIALOGUE.equals(e.category)) {
                checkDialogueText(e.text, st);
                for (String q : quotedLines(e.text)) st.dialogueQuotes.add(q);
            }
            if (EventLog.THOUGHT.equals(e.category)) {
                checkThoughtText(e.text, st);
            }
        }
        st.sleepViolations = sim.sleepViolations;
    }

    /** Right-now render check at one sample moment: no two living people
     * share a core or a manner; a sleeping person's core is a sleep core. */
    private static void renderCheck(Sim sim, SeedState st, long seed, int days, int chunk) {
        Map<String, String> coreByPerson = new HashMap<>();
        Map<String, String> mannerByPerson = new HashMap<>();
        for (Person p : sim.people) {
            if (p == null || !p.alive) continue;
            String[] parts = Aliveness.sentenceParts(sim, p);
            String core = parts[0];
            String manner = parts[1];
            if (core == null || core.isEmpty()) continue;
            if (coreByPerson.containsKey(core)) {
                st.renderCoreDups++;
                if (st.renderExamples.size() < 5) {
                    // Diagnostic: how many living people share this
                    // activity right now? A dup with a group larger than
                    // the variant pool is pool exhaustion (needs more
                    // variants); a dup with a small group is a logic bug.
                    int group = 0;
                    for (Person q : sim.people) {
                        if (q != null && q.alive && q.activity == p.activity) group++;
                    }
                    st.renderExamples.add("core dup day " + (chunk / 24) + " seed " + seed
                            + ": \"" + core + "\" (" + coreByPerson.get(core) + " + " + p.firstName
                            + ") activity=" + p.activity + " group=" + group);
                }
            } else {
                coreByPerson.put(core, p.firstName);
            }
            if (manner != null && !manner.isEmpty()) {
                if (mannerByPerson.containsKey(manner)) {
                    st.renderMannerDups++;
                    if (st.renderExamples.size() < 5) {
                        st.renderExamples.add("manner dup day " + (chunk / 24) + " seed " + seed
                                + ": \"" + manner + "\" (" + mannerByPerson.get(manner) + " + " + p.firstName + ")");
                    }
                } else {
                    mannerByPerson.put(manner, p.firstName);
                }
            }
            if (p.activity == Types.Activity.SLEEP) {
                boolean sleepCore = false;
                String lc = core.toLowerCase(java.util.Locale.US);
                for (String m : SLEEP_MARKERS) {
                    if (lc.contains(m)) { sleepCore = true; break; }
                }
                if (!sleepCore) {
                    st.sleepCoreMisses++;
                    if (st.renderExamples.size() < 5) {
                        st.renderExamples.add("sleep core miss day " + (chunk / 24) + " seed " + seed
                                + ": " + p.firstName + " asleep but core=\"" + core + "\"");
                    }
                }
            }
        }
    }

    private static void checkDialogueText(String text, SeedState st) {
        List<String> quotes = quotedLines(text);
        if (quotes.size() < 2) {
            st.unparsableDialogue++;
            if (st.dialogueExamples.size() < 5) st.dialogueExamples.add("unparsable: " + text);
            return;
        }
        String opener = quotes.get(0);
        String reply = quotes.get(1);
        if (opener.trim().endsWith("?") && GENERIC_ACKS.contains(reply)) {
            st.incoherentReplies++;
            if (st.dialogueExamples.size() < 5) {
                st.dialogueExamples.add("question answered with ack: \"" + opener + "\" -> \"" + reply + "\"");
            }
        }
    }

    private static void checkThoughtText(String text, SeedState st) {
        // A thought is vague only when it gestures at something said
        // with NO quoted line to follow. Quote-bearing lines
        // ("what Grace said — "…actual words…" —") are concrete: the
        // reader can follow the referent, and badQuotes=0 proves the
        // quote was really said.
        boolean hasQuote = text != null && text.contains("\"");
        Matcher m = VAGUE_SAID.matcher(text);
        boolean vague = !hasQuote && (m.find()
                || text.contains("asked about home today")
                || text.contains("like a shop")
                || text.contains("turning over in my head all day"));
        if (vague) {
            st.vagueThoughts++;
            if (st.thoughtExamples.size() < 5) st.thoughtExamples.add("vague thought: " + text);
        }
        for (String q : quotedLines(text)) st.thoughtQuotes.add(q);
    }

    private static List<String> quotedLines(String text) {
        List<String> out = new ArrayList<>();
        if (text == null) return out;
        Matcher m = QUOTED.matcher(text);
        while (m.find()) out.add(m.group(1));
        return out;
    }

    /** True when the engine's exact counter recorded this entry as a
     *  sleep violation. Samples read "minute category firstName: text"
     *  (Sim.log, the choke point); the match is on the minute +
     *  category + person prefix. */
    private static boolean counterRecorded(Sim sim, EventLog.Entry e) {
        Person p = sim.getPerson(e.personId);
        if (p == null) return false;
        String key = e.minute + " " + e.category + " " + p.firstName + ":";
        for (String s : sim.sleepViolationSamples) {
            if (s.startsWith(key)) return true;
        }
        return false;
    }

    private static Map<Integer, Types.Activity> snapshot(Sim sim) {
        Map<Integer, Types.Activity> m = new HashMap<>();
        for (Person p : sim.people) {
            if (p != null) m.put(p.id, p.activity);
        }
        return m;
    }

    private static String firstSamples(Sim sim) {
        if (sim.sleepViolationSamples.isEmpty()) return "";
        return "samples=" + sim.sleepViolationSamples;
    }

    /** Per-run mutable counters and example lists. */
    private static final class SeedState {
        int sleepViolations;
        int snapshotViolations;
        /** Snapshot flags the exact counter did NOT record — mid-hour
         *  wake-ups, printed for visibility, not counted as violations. */
        int snapshotOnly;
        List<String> snapshotOnlyExamples = new ArrayList<>();
        int renderCoreDups;
        int renderMannerDups;
        int sleepCoreMisses;
        int incoherentReplies;
        int unparsableDialogue;
        int vagueThoughts;
        Set<String> dialogueQuotes = new HashSet<>();
        List<String> thoughtQuotes = new ArrayList<>();
        List<String> snapshotExamples = new ArrayList<>();
        List<String> renderExamples = new ArrayList<>();
        List<String> dialogueExamples = new ArrayList<>();
        List<String> thoughtExamples = new ArrayList<>();
        List<String> badQuoteExamples = new ArrayList<>();
    }
}
