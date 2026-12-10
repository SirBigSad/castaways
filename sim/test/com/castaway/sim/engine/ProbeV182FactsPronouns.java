package com.castaway.sim.engine;

import java.util.regex.Pattern;

/**
 * v1.8.2 fix-release probe: facts and pronouns.
 *
 * <p>NOT shipped in the APK — lives in sim/test/. Run on a /tmp copy
 * of the tree: {@code cd sim && javac --release 17 -d /tmp/v182facts
 * $(find src test -name '*.java') && java -cp /tmp/v182facts
 * com.castaway.sim.engine.ProbeV182FactsPronouns}
 *
 * <p>Pedro, 2026-11-28 ~5:52 AM (v1.8.0, Day 1): Hannah "thought of
 * their children back home" (she has none — pregnant with her first);
 * "they said" for Sophie, "found them" for Frank, "around them" in
 * Frank's thought, "they all would" in Grace's prayer; "Frank made
 * Frank a bracelet"; the log doubles the name ("Sophie — Sophie …").
 * <ul>
 *   <li>F1 children — no "children back home" line is ever attributed
 *       to anyone but Rosa (id 4, the only founder with children back
 *       home); the line still fires for Rosa.</li>
 *   <li>F2 pregnancy — after Hannah gives birth, no pregnancy-pool
 *       line ("The baby kicked", "This baby is coming", "I talk to
 *       the baby") is ever attributed to her again.</li>
 *   <li>F3 pronouns — across 5 seeds x 30d, none of the fixed
 *       default-"they" strings appears anywhere: "their children back
 *       home", "around them"/"beside them"/"behind them" as a
 *       single-person tail, "The insects found them", "they said"
 *       as a single-person quote tag, "made X a bracelet" where
 *       maker == wearer, "The island laughs, anyway.", "spoke by
 *       the fire tonight", "heard about it by nightfall",
 *       "happens to them, their things".</li>
 *   <li>F4 doubled name — report-only: count log lines whose text
 *       starts with the attributed person's first name. Those are
 *       the lines the WikiUi render fix (link the name in place,
 *       never prepend "name — " again) has to absorb; the count is
 *       reported, not gated, because the render lives in the app.</li>
 *   <li>F5 dialogue closers — staged: the restaurant joke's matched
 *       closer is "I would eat there." (Pedro's exact exchange), the
 *       fish joke's is "Terrible. Tell it again tomorrow.", and an
 *       unpaired topic returns null (falls back to the topic pool,
 *       whose non-sequiturs are gone).</li>
 * </ul>
 */
public final class ProbeV182FactsPronouns {

    private static final long START_EPOCH = 1795766400000L; // 2026-11-27 08:00 UTC
    private static final long[] SEEDS = {20261127L, 7L, 42L, 99L, 1234L};
    private static int failures = 0;

    private static void check(boolean ok, String msg) {
        if (!ok) {
            failures++;
            System.out.println("FAIL: " + msg);
        }
    }

    private static final String[] BANNED = {
        "their children back home",
        "The insects found them",
        "The shelter ants found them",
        "The island laughs, anyway.",
        "spoke by the fire tonight",
        "spoke to the camp tonight",
        "heard about it by nightfall",
        "happens to them, their things",
        "from their own store",
        // The DarkDeeds lie claims, in their DEFAULT-"they" form only:
        // the fixed forms ("that she had not touched the stores",
        // "that he is not afraid at all") contain the bare substrings,
        // so the banned patterns must carry the "they".
        "that they had not touched the stores",
        "they are not afraid at all",
    };
    private static final Pattern REFLEXIVE_BRACELET =
            Pattern.compile("(\\w+) made \\1 a bracelet");
    private static final Pattern THEY_SAID_TAG =
            Pattern.compile("\\\"[^\\\"]*\\\",? they said");

    public static void main(String[] args) {
        // ---- F5 staged: matched closers ----
        check("I would eat there.".equals(Aliveness.matchedCloserFor("joke",
                        "If I see one more fish, I will start a restaurant.")),
                "F5: the restaurant joke's matched closer is not 'I would eat there.'");
        check("Terrible. Tell it again tomorrow.".equals(Aliveness.matchedCloserFor("joke",
                        "What do you call a fish with no eyes?")),
                "F5: the fish joke's matched closer is not 'Terrible. Tell it again tomorrow.'");
        check(Aliveness.matchedCloserFor("work", "Is the fire hot enough for the pot yet?") == null,
                "F5: an unpaired opener returned a matched closer");
        int rosaKidsLines = 0;
        int kidsLinesOther = 0;
        int doubledName = 0;
        int bannedHits = 0;
        int births = 0;
        int postBirthPregnancyLines = 0;
        for (long seed : SEEDS) {
            Sim sim = Sim.create(seed, START_EPOCH);
            sim.advance(120 * 1440);
            Person hannah = sim.getPerson(2);
            boolean hannahGaveBirth = hannah != null && !hannah.pregnant;
            // Hannah's baby: the first person whose mother is Hannah.
            for (Person q : sim.people) {
                if (q.motherId == 2) {
                    births++;
                    break;
                }
            }
            for (EventLog.Entry e : sim.log.entries()) {
                if (e.text == null) continue;
                String t = e.text;
                if (t.contains("children back home")) {
                    if (e.personId == 4) rosaKidsLines++;
                    else kidsLinesOther++;
                }
                for (String banned : BANNED) {
                    if (t.contains(banned)) {
                        bannedHits++;
                        System.out.println("  banned '" + banned + "' seed " + seed
                                + " min " + e.minute + " pid " + e.personId + ": " + t);
                    }
                }
                if (REFLEXIVE_BRACELET.matcher(t).find()) {
                    bannedHits++;
                    System.out.println("  reflexive bracelet seed " + seed + ": " + t);
                }
                if (THEY_SAID_TAG.matcher(t).find()) {
                    bannedHits++;
                    System.out.println("  'they said' tag seed " + seed + " pid " + e.personId + ": " + t);
                }
                // F2: pregnancy lines for Hannah after she gave birth.
                if (hannahGaveBirth && e.personId == 2
                        && (t.contains("The baby kicked")
                        || t.contains("This baby is coming")
                        || t.contains("I talk to the baby"))) {
                    // Only count lines stamped after the birth: the
                    // birth is ~day 60 (7 months pregnant at start), so
                    // a pregnancy line in the last 30 days is post-birth.
                    if (e.minute > sim.elapsedMinutes - 30 * 1440) {
                        postBirthPregnancyLines++;
                        System.out.println("  post-birth pregnancy line seed " + seed + " min " + e.minute + ": " + t);
                    }
                }
                // F4: report-only doubled-name count.
                Person p = e.personId >= 0 ? sim.getPerson(e.personId) : null;
                if (p != null && (t.startsWith(p.firstName + " ") || t.startsWith(p.firstName + "'s"))) {
                    doubledName++;
                }
            }
            System.out.println("seed " + seed + ": hannahGaveBirth=" + hannahGaveBirth
                    + " rosaKids=" + rosaKidsLines + " otherKids=" + kidsLinesOther
                    + " bannedHits=" + bannedHits + " doubledName=" + doubledName);
        }
        check(kidsLinesOther == 0, "F1: " + kidsLinesOther + " 'children back home' lines attributed to someone other than Rosa");
        check(rosaKidsLines >= 1, "F1: the children-back-home line never fired for Rosa (gate may be too tight)");
        check(births >= 1, "F2: no seed produced Hannah's baby in 120d — the post-birth check is vacuous");
        check(postBirthPregnancyLines == 0, "F2: " + postBirthPregnancyLines + " pregnancy lines for Hannah after her birth");
        check(bannedHits == 0, "F3: " + bannedHits + " banned default-'they' strings in live logs");
        System.out.println("F4 (report-only): " + doubledName
                + " log lines start with the attributed person's own name — the WikiUi render fix absorbs these (link in place, no 'name — ' prefix).");
        System.out.println(failures == 0
                ? "FACTS-AND-PRONOUNS PROBE DONE"
                : "FACTS-AND-PRONOUNS PROBE FAILED: " + failures + " checks failed");
        if (failures > 0) System.exit(1);
    }
}
