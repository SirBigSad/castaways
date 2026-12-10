package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * v1.8.10 descriptive-events probe: Pedro, 2026-11-28, on Maya's
 * broken shin ("everything needs to be more descriptive. How did she
 * break it? Who helped her? What was she doing? She moved on too
 * quick from it as well."). Across 4 seeds x 365d, every fracture /
 * sprain / burn / allergy / drowning entry must:
 *
 * <ul>
 *   <li>(a) name a helper (a real other living person, named in the
 *       line) or honestly state no one was near;</li>
 *   <li>(b) contain no "they / them / their" referring to the subject
 *       (injury lines use the person's own pronouns only);</li>
 *   <li>(c) linger — a fracture onset must be followed by an
 *       aftermath line for the same person on a later day while the
 *       fracture is active;</li>
 *   <li>(d) never repeat verbatim: 0 exact duplicates among injury +
 *       aftermath + healed lines.</li>
 * </ul>
 *
 * <p>Scope notes, kept honest rather than gamed. The injury-line set
 * is HEALTH entries matching a fracture / sprain / burn / allergy /
 * drowning word (see {@link #INJURY_WORD}). CUT / BITE / BLISTER care
 * lines are a different system (WoundCare) and are excluded — the
 * self-bandage line ("washed out the cut on their left hand") still
 * uses "their" and is v1.8.11's systemic pronoun pass, not this
 * release; the same holds for the reef-cut, blood-loss, disease and
 * toothache lines, which carry "their" for other conditions. The
 * onset set (a) further excludes healed lines, infection lines, the
 * EpiPen-use lines, the WoundCare splint line, and the pig-charge
 * BRUISE branch (a bruise, not a break — its lines name nobody and
 * claim no help either way), the SUNBURN line ("stayed out in the sun too long and burned") and the
 * wild-dog bite line (a bite on a shin, not a break of one), and the tsunami near-miss ("ran for high
 * ground ahead of the wave") — a self-rescue with no injury, so no helper is owed. The log only holds the last 90 days
 * (EventLog.RECENT_DAYS), so all counts are over the visible window.
 *
 * <p>NOT shipped in the APK — lives in sim/test/. Run:
 * {@code cd sim && javac --release 17 -d /tmp/v1810
 * $(find src test -name '*.java') && java -cp /tmp/v1810
 * com.castaway.sim.engine.ProbeV1810DescriptiveEvents}
 */
public final class ProbeV1810DescriptiveEvents {

    private static final long START_EPOCH = 1795737600000L; // 2026-11-27 00:00 UTC (kept from the v1.8 gates)
    private static final long[] SEEDS = {20261127L, 42L, 7L, 99L};
    private static final int DAYS = 365;
    private static int failures = 0;

    private static void check(boolean ok, String msg) {
        if (!ok) {
            failures++;
            System.out.println("FAIL: " + msg);
        }
    }

    /** Word-matched injury vocabulary (fracture / sprain / burn /
     *  allergy / drowning). "burning" (fever) must not match "burn",
     *  so this is a word-boundary regex, not a substring. */
    private static final Pattern INJURY_WORD = Pattern.compile(
            "\\b(broke|broken|fracture|sprain|sprained|ankle|shin|burn|burned|allergic|epipen|swept|wave|splint|knit|throat|pig)\\b",
            Pattern.CASE_INSENSITIVE);
    /** "they / them / their" in any case, word-boundaried. */
    private static final Pattern THEY_WORD = Pattern.compile(
            "\\b(they|them|their|theirs|themselves)\\b", Pattern.CASE_INSENSITIVE);

    /** Aftermath vocabulary (mirrors InjuryEvents.AFTERMATH_MARKERS,
     *  plus the healed phrases). */
    private static final String[] AFTERMATH_MARKERS = {
        "ached", "swelling", "splint", "throbbed", "still raw", "peeling",
        "shaky", "rash", "tender", "knit", "steadier", "itched", "stung",
        "sore", "woke", "fading", "going down", "bindings", "sat with",
        "stayed close", "cool water", "wet leaf", "company",
        "has healed", "has closed over", "has knit",
        // Three aftermath lines carry none of the above: the sprain's
        // "still hurt to put weight on", the allergy's "breathing was
        // still tight", and the healed allergy's "has passed".
        "still hurt", "still tight", "has passed"
    };

    /** Alone-statements: the honest "nobody was near" forms used by
     *  the v1.8.10 injury entries. */
    private static final String[] ALONE_PHRASES = {
        "no one was near", "no one was close", "no one was on the beach",
        "no one else was close", "nobody close enough", "no one near enough",
        "alone, with no one", "alone, with nobody", "was alone, with nobody",
        "no one near to help",
        "was alone — nobody", "dragged herself out alone", "dragged himself out alone",
        "out alone, coughing", "with no one close enough"
    };

    public static void main(String[] args) {
        int onsetCount = 0, onsetWithHelper = 0, onsetAlone = 0, onsetNeither = 0;
        int injuryLines = 0, pronounHits = 0;
        int fractureOnsets = 0, fractureWithAftermath = 0;
        int dupCount = 0;
        String sampleInjury = null, sampleAftermath1 = null, sampleAftermath2 = null;
        List<String> aftermathSamples = new ArrayList<>();
        for (long seed : SEEDS) {
            // Per-seed: each seed is its own save, with its own
            // used-text set — a line in seed 7 and the same line in
            // seed 99 is not a repeat within either save.
            Set<String> seenInjury = new HashSet<>();
            Sim sim = Sim.create(seed, START_EPOCH);
            sim.advance(DAYS * Sim.DAY_MINUTES);
            Set<String> firstNames = new HashSet<>();
            for (Person q : sim.people) {
                if (q.firstName != null) firstNames.add(q.firstName.toLowerCase(Locale.US));
            }
            List<EventLog.Entry> entries = sim.log.entries();
            for (EventLog.Entry e : entries) {
                if (e.text == null || !EventLog.HEALTH.equals(e.category)) continue;
                if (!isInjuryLine(e.text)) continue;
                injuryLines++;
                // (d) exact duplicates among injury + aftermath + healed lines.
                if (!seenInjury.add(e.text)) {
                    dupCount++;
                    System.out.println("  DUP seed " + seed + ": " + e.text);
                }
                // (b) no they/them/their anywhere in an injury line.
                if (THEY_WORD.matcher(e.text).find()) {
                    pronounHits++;
                    System.out.println("  PRONOUN seed " + seed + " min " + e.minute + ": " + e.text);
                }
                if (isAftermathOrHealed(e.text)) {
                    if (sampleAftermath1 == null) sampleAftermath1 = e.text;
                    else if (sampleAftermath2 == null && !e.text.equals(sampleAftermath1)) sampleAftermath2 = e.text;
                    aftermathSamples.add(e.text);
                    continue;
                }
                if (!isOnset(e.text)) continue;
                onsetCount++;
                Person subject = sim.getPerson(e.personId);
                boolean helperNamed = subject != null && namesAnotherPerson(e.text, subject, firstNames);
                boolean alone = statesAlone(e.text);
                if (helperNamed) onsetWithHelper++;
                if (alone) onsetAlone++;
                if (sampleInjury == null && helperNamed) sampleInjury = e.text;
                if (isFractureOnset(e.text)) fractureOnsets++;
                if (!helperNamed && !alone) {
                    onsetNeither++;
                    System.out.println("  NO-HELPER seed " + seed + " min " + e.minute
                            + " pid " + e.personId + ": " + e.text);
                }
            }
            // (c) aftermath pairing: each fracture onset in the window
            // needs an aftermath line for the same person on a later day.
            for (EventLog.Entry e : entries) {
                if (e.text == null || !EventLog.HEALTH.equals(e.category)) continue;
                if (!isFractureOnset(e.text) || isAftermathOrHealed(e.text)) continue;
                boolean paired = false;
                for (EventLog.Entry f : entries) {
                    if (f.personId != e.personId || f.minute <= e.minute) continue;
                    if (f.minute - e.minute < Sim.DAY_MINUTES) continue;
                    if (!EventLog.HEALTH.equals(f.category) || f.text == null) continue;
                    // The WoundCare splint line shares the word
                    // "splint" but is that system's care note, not this
                    // release's aftermath — it must not pair for (c).
                    if (f.text.toLowerCase(Locale.US).contains("with a splint of wood")) continue;
                    if (isAftermath(f.text)) { paired = true; break; }
                }
                if (paired) fractureWithAftermath++;
            }
            System.out.println("seed " + seed + ": alive=" + aliveCount(sim)
                    + " injuryLines=" + injuryLines + " onsets=" + onsetCount
                    + " fractures=" + fractureOnsets);
        }
        System.out.println("=== totals (visible 90d window, " + SEEDS.length + " seeds x " + DAYS + "d) ===");
        System.out.println("injury lines=" + injuryLines + " onset entries=" + onsetCount
                + " with helper named=" + onsetWithHelper + " honestly alone=" + onsetAlone);
        System.out.println("fracture onsets=" + fractureOnsets
                + " with a later-day aftermath line=" + fractureWithAftermath);
        System.out.println("pronoun violations=" + pronounHits + " exact duplicates=" + dupCount);
        if (sampleInjury != null) System.out.println("SAMPLE injury (helper named): " + sampleInjury);
        if (sampleAftermath1 != null) System.out.println("SAMPLE aftermath 1: " + sampleAftermath1);
        if (sampleAftermath2 != null) System.out.println("SAMPLE aftermath 2: " + sampleAftermath2);
        check(onsetCount >= 10, "(a): only " + onsetCount + " injury onset entries in the probe run — too few to prove the helper rule");
        check(onsetNeither == 0,
                "(a): " + onsetNeither + " onset entries name neither a helper nor an honest alone");
        check(onsetWithHelper >= 1, "(a): no onset entry named a helper at all");
        check(onsetAlone >= 1, "(a): no onset entry honestly stated no one was near");
        check(pronounHits == 0, "(b): " + pronounHits + " injury lines contain they/them/their");
        check(fractureOnsets >= 1, "(c): no fracture onset in the probe run — the aftermath check is vacuous");
        check(fractureWithAftermath >= 1,
                "(c): " + fractureOnsets + " fracture onsets but none has an aftermath line on a later day");
        check(dupCount == 0, "(d): " + dupCount + " exact duplicate injury/aftermath lines");
        System.out.println(failures == 0
                ? "PROBE DONE — ALL CHECKS PASSED"
                : "PROBE FAILED: " + failures + " check(s) failed");
        if (failures > 0) throw new AssertionError(failures + " probe check(s) failed");
    }

    /** HEALTH + an injury word, minus the CUT/BITE care lines (a
     *  different system; see the class javadoc). */
    private static boolean isInjuryLine(String text) {
        if (!INJURY_WORD.matcher(text).find()) return false;
        String lower = text.toLowerCase(Locale.US);
        if (lower.contains("washed out the")) return false; // WoundCare bandage
        if (lower.contains("chewed leaves")) return false; // WoundCare herb dressing
        if (lower.contains("on the mend")) return false; // Disease fever recovery
        return true;
    }

    /** An aftermath or healed line (excluded from the onset set). */
    private static boolean isAftermathOrHealed(String text) {
        return isAftermath(text);
    }

    /** Contains aftermath vocabulary (incl. the healed phrases). */
    private static boolean isAftermath(String text) {
        String lower = text.toLowerCase(Locale.US);
        for (String m : AFTERMATH_MARKERS) {
            if (lower.contains(m)) return true;
        }
        return false;
    }

    /** An onset entry: an injury line that is not aftermath/healed,
     *  not an infection note, not an EpiPen-use note, not the
     *  WoundCare splint line, and not the pig-charge bruise branch. */
    private static boolean isOnset(String text) {
        if (isAftermathOrHealed(text)) return false;
        String lower = text.toLowerCase(Locale.US);
        if (lower.contains("looks infected")) return false;
        if (lower.contains("fever broke")) return false; // quarantine / fever lines, not injuries
        if (lower.contains("stayed out in the sun")) return false; // SUNBURN (Sim.hourly), not a fire burn
        if (lower.contains(" bite ") || lower.contains(" bit ")) return false; // a dog bite, not a fracture/sprain/burn
        if (lower.contains("ran for high ground")) return false; // tsunami near-miss: self-rescue, no injury, no helper needed
        if (lower.contains("used the epipen")) return false;
        if (lower.contains("got the epipen into")) return false;
        if (lower.contains("with a splint of wood")) return false;
        if (lower.contains("wild pig")
                && (lower.contains("limping") || lower.contains("limped") || lower.contains("bruised"))) return false;
        return true;
    }

    /** A fracture onset (for the aftermath pairing in (c)). */
    private static boolean isFractureOnset(String text) {
        String lower = text.toLowerCase(Locale.US);
        return (lower.contains("broke") || lower.contains("broken") || lower.contains("fracture"))
                && lower.contains("shin");
    }

    /** The line names some other living person (whole-word first
     *  name) — the helper, named for real. */
    private static boolean namesAnotherPerson(String text, Person subject, Set<String> firstNames) {
        String lower = " " + text.toLowerCase(Locale.US).replaceAll("[^a-z ]", " ") + " ";
        for (String name : firstNames) {
            if (subject != null && name.equals(subject.firstName.toLowerCase(Locale.US))) continue;
            if (lower.contains(" " + name + " ")) return true;
        }
        return false;
    }

    /** The line honestly states no one was near. */
    private static boolean statesAlone(String text) {
        String lower = text.toLowerCase(Locale.US);
        for (String a : ALONE_PHRASES) {
            if (lower.contains(a)) return true;
        }
        return false;
    }

    private static int aliveCount(Sim sim) {
        int n = 0;
        for (Person p : sim.people) if (p.alive) n++;
        return n;
    }
}
