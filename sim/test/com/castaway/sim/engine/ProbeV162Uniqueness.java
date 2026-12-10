package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * v1.6.2 uniqueness probe (worker G). Pedro's hard rule (2026-11-27):
 * NO sentence the player reads may EVER repeat verbatim — log entries,
 * thoughts, dialogue, activity lines, event text. A repeat is a FAIL,
 * same as a crash.
 *
 * <p>Runs 5 seeds x 30 days (seeds 20261127-20261131, same as the
 * aliveness baseline probe) and asserts ZERO exact duplicates, where
 * "exact" means the sentence NORMALISED with every person's name
 * replaced by {p} (see {@link Phrasing#normalizeKey}) — "Daniel filled
 * a shallow pool..." and "Grace filled a shallow pool..." are the SAME
 * sentence. Asserted-zero surfaces:
 * <ul>
 *   <li>log entries (every category, whole 30-day log)</li>
 *   <li>stored thoughts (Mind.thoughts, capped 50/person)</li>
 *   <li>dialogue lines (stored Dialogue lines, as the person page quotes them)</li>
 *   <li>joined dialogue exchanges (the whole "A: ... B: ..." exchange)</li>
 *   <li>sampled "Right now" renderings — the JOINED doing+why text the
 *       person page actually shows (see {@link #joinDoingWhy}), sampled
 *       every 6 hours for every living person. Asserted zero WITHIN each
 *       sample moment (two people showing the same line at the same
 *       moment is the visible defect — the front page lists all ten at
 *       once). Cross-time repeats of the same rendering on different
 *       days are reported as an informational distinct-rendering count,
 *       not asserted: a recurring state ("asleep, exhausted") can only
 *       be made unique across days by stamping a day/time into the
 *       sentence, which would read unnaturally. The raw activity
 *       sentence alone is reported separately as a diagnostic: it is a
 *       pure function with 4-6 variants per activity and 10 people, so
 *       two people on the same job at the same hour must sometimes
 *       share a variant — the why clause and body-state variant key
 *       are what make the rendered line theirs.</li>
 * </ul>
 * Also reports a near-duplicate rate: the share of log entries whose
 * normalised text shares its first 5 words with another entry in the
 * same category (same kind of event, similar opening — the guard tails
 * are what keep these from being exact repeats), and dialogue volume
 * (stored dialogues and DIALOGUE log entries per 30 days; worker B's
 * band was 272-379 exchanges/30d, stored cap 200).
 *
 * <p>v1.8.12 W2 (deep audit gap 2): exact-line comparison is defeated by
 * the detail tails — the same base sentence with a different tail passes
 * 0 dups while the reader reads it a dozen times ("The tide line is full
 * of things the sea did not want..." 12x in a week). So the probe also
 * compares BASE sentences ({@link Phrasing#baseKey}: detail tails and
 * the day/time tail stripped) and FAILS on any base repeated within 7
 * sim-days (rolling window: consecutive occurrences less than 7 days
 * apart). Total base repeats over 30 days are reported as a diagnostic:
 * small pools retire eventually, so a base may legitimately recur after
 * 7+ days — the gate is the 7-day window, not the whole save.
 *
 * <p>v1.8.12 W8 — TWO-TIER re-scope (coordinator decision 2026-11-28
 * 22:46 EST): the 0-base gate as specified CANNOT pass (2,209–3,025
 * near-dups/seed/30d on the baseline tree). The dominant repeats are
 * fixed event-notification strings firing up to 13x/day ("X sat with Y
 * for a long time…" x386/30d; "X wakes up parched…" x144/30d) — a line
 * firing 13x/day cannot have 0 repeats in a week without ~90 variants
 * or suppression, and full aggregation/suppression belongs to W7's R14
 * salience work. The deep audit's examples were ALL voice-pool lines
 * (thoughts), so the gate is re-scoped honestly into two tiers:
 * <ul>
 *   <li>TIER 1 — voice-pool lines (thoughts, dialogue, mind, dreams,
 *       and moment lines that are NOT registered fixed-event lines):
 *       0 base repeats within 7 sim-days. Achievable: these lines are
 *       drawn from variant pools through {@link Phrasing#pickLog},
 *       whose base retirement is a rolling 7-day window matching this
 *       gate, so a pool of 15–20 variants covers its weekly firing
 *       rate.</li>
 *   <li>TIER 2 — fixed event-notification lines (every other category,
 *       plus the registered fixed MOMENT lines below): variant banks
 *       for the top offenders, rate reported, not a fail.</li>
 * </ul>
 * The registered TIER-2 MOMENT lines are fixed system templates, not
 * voice pools: "wakes up parched" (Agent sleep cut) and the
 * survival-interrupt "drops the … — too hungry/thirsty to go on"
 * lines. A new fixed MOMENT template that repeats must be registered
 * here deliberately — never silently — with its site named.
 *
 * <p>v1.8.12 W2 (audit-1 gap 10): the probe also asserts ZERO log lines
 * (non-dialogue categories — quoted speech may legitimately say "they"
 * about fish, the sea, and so on) in which they/them/their refers to a
 * single named person. A bare token test over-flags (letters, plants,
 * waves, the camp), so the detector flags only the patterns where the
 * pronoun can only be the one named person: "their" + (optional
 * adjective) + a body noun, sentence-initial "They" + a verb,
 * mid-sentence "they" in the same sentence as the person's name, and
 * "least of all them" — on the tail-stripped line, with plural/group
 * referents excluded. Known-correct usages ("they call it", modal
 * "They will...") are documented exclusions, not defects.
 *
 * <p>NOT shipped in the APK — lives in sim/test/. Run:
 * {@code java -cp <classes> com.castaway.sim.engine.ProbeV162Uniqueness}
 * Exits 1 and prints FAIL when any asserted-zero count is non-zero or
 * dialogue volume collapses.
 */
public final class ProbeV162Uniqueness {

    private static final long START_EPOCH = 1795737600000L; // 2026-11-27 08:00 UTC
    private static final int DAYS = 30;
    private static final long[] SEEDS = {20261127L, 20261128L, 20261129L, 20261130L, 20261131L};
    private static final int SAMPLE_STEP_MINUTES = 360; // every 6 hours

    /** v1.8.12 W8 (two-tier re-scope): fixed MOMENT event lines, matched
     *  by substring on the normalised base key. These are system
     *  templates, not voice pools — see the class Javadoc. */
    private static boolean isTier2MomentBase(String baseKey) {
        if (baseKey == null) return false;
        // Agent tickPerson sleep cut ("X wakes up parched — too thirsty
        // to sleep on — and goes for water.").
        if (baseKey.contains("wakes up parched")) return true;
        // Agent tickPerson survival interrupt ("X drops the silence —
        // too hungry to go on." / "... — too thirsty to go on.").
        if (baseKey.contains("drops the ") && baseKey.contains("to go on")) return true;
        return false;
    }

    /** TIER 1 (gated) categories: the voice pools. MOMENT is TIER 1
     *  except the registered fixed-event lines above; every other
     *  category is a fixed event notification (TIER 2, reported). */
    private static boolean isTier1(String category, String baseKey) {
        if (EventLog.THOUGHT.equals(category) || EventLog.DIALOGUE.equals(category)
                || EventLog.MIND.equals(category) || EventLog.DREAM.equals(category)) return true;
        if (EventLog.MOMENT.equals(category)) return !isTier2MomentBase(baseKey);
        return false;
    }

    public static void main(String[] args) {
        boolean ok = true;
        for (long seed : SEEDS) {
            Result r = runSeed(seed);
            System.out.println("seed " + seed + ": log=" + r.logEntries
                    + " logDups=" + r.logDups
                    + " tier1BaseNearDups7d=" + r.tier1NearDups
                    + " tier2BaseNearDups7d=" + r.tier2NearDups
                    + " baseRepeatsTotal=" + r.baseRepeatsTotal
                    + " pronounLines=" + r.pronounLines
                    + " thoughtDups=" + r.thoughtDups
                    + " dialogueLineDups=" + r.dialogueLineDups
                    + " dialogueJoinedDups=" + r.dialogueJoinedDups
                    + " rightNowWithinSampleDups=" + r.rightNowWithinSampleDups
                    + " rightNowSamples=" + r.rightNowSamples
                    + " rightNowDistinctCrossTime=" + r.rightNowDistinctCrossTime
                    + " rawActivitySameSampleDups=" + r.rawActivitySameSampleDups
                    + " nearDupRate=" + String.format(Locale.US, "%.1f%%", 100.0 * r.nearDupRate)
                    + " dialoguesStored=" + r.dialoguesStored
                    + " dialogueLogEntries=" + r.dialogueLogEntries
                    + " aliveDay30=" + r.aliveDay30);
            System.out.println("  tier1 top offenders: " + topList(r.tier1Top, 5));
            System.out.println("  tier2 top offenders: " + topList(r.tier2Top, 5)
                    + " (rate " + String.format(Locale.US, "%.1f%%", 100.0 * r.tier2NearDups / Math.max(1, r.logEntries)) + " of log)");
            if (r.logDups != 0 || r.thoughtDups != 0 || r.dialogueLineDups != 0
                    || r.dialogueJoinedDups != 0 || r.rightNowWithinSampleDups != 0) {
                System.out.println("  FAIL: exact duplicates above");
                ok = false;
            }
            if (r.tier1NearDups != 0) {
                System.out.println("  FAIL: TIER 1 voice-pool base repeated within 7 sim-days (near-dup)");
                ok = false;
            }
            if (r.pronounLines != 0) {
                System.out.println("  FAIL: log line with they/them/their for a single named person");
                ok = false;
            }
            if (r.dialoguesStored < 150) {
                System.out.println("  FAIL: dialogue volume collapsed (stored " + r.dialoguesStored + " < 150)");
                ok = false;
            }
            for (String s : r.examples) System.out.println("  dup example: " + s);
        }
        System.out.println(ok ? "PASS: zero exact duplicates, zero TIER 1 base near-dups in 7d, zero singular-they lines, 5 seeds x 30d"
                : "FAIL: see above");
        if (!ok) System.exit(1);
    }

    /** "count x example" list for the top offenders of one tier. */
    private static String topList(Map<String, Integer> counts, int n) {
        List<Map.Entry<String, Integer>> sorted = new ArrayList<>(counts.entrySet());
        sorted.sort((a, b) -> Integer.compare(b.getValue(), a.getValue()));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(n, sorted.size()); i++) {
            if (i > 0) sb.append(" | ");
            sb.append(sorted.get(i).getValue()).append("x ").append(sorted.get(i).getKey());
        }
        return sb.length() == 0 ? "(none)" : sb.toString();
    }

    private static final class Result {
        int logEntries, logDups, thoughtDups, dialogueLineDups, dialogueJoinedDups;
        int rightNowWithinSampleDups, rightNowSamples, rightNowDistinctCrossTime, rawActivitySameSampleDups;
        int dialoguesStored, dialogueLogEntries, aliveDay30;
        int tier1NearDups, tier2NearDups, baseRepeatsTotal, pronounLines;
        Map<String, Integer> tier1Top = new LinkedHashMap<>();
        Map<String, Integer> tier2Top = new LinkedHashMap<>();
        double nearDupRate;
        List<String> examples = new ArrayList<>();
    }

    private static Result runSeed(long seed) {
        Result r = new Result();
        Sim sim = Sim.create(seed, START_EPOCH);
        // Step in 6h chunks so activity sentences can be sampled over time.
        int steps = DAYS * 1440 / SAMPLE_STEP_MINUTES;
        Set<String> rightNowCrossTime = new HashSet<>();
        for (int s = 0; s < steps; s++) {
            sim.advance(SAMPLE_STEP_MINUTES);
            Set<String> sampleSeen = new HashSet<>();
            Set<String> sampleJoinedSeen = new HashSet<>();
            for (Person p : sim.people) {
                if (p == null || !p.alive) continue;
                String sentence = Aliveness.activitySentence(sim, p);
                if (sentence == null || sentence.isEmpty()) continue;
                String joined = joinDoingWhy(sentence, Aliveness.activityWhy(sim, p));
                r.rightNowSamples++;
                String jk = Phrasing.normalizeKey(sim, joined);
                rightNowCrossTime.add(jk);
                if (!sampleJoinedSeen.add(jk)) {
                    r.rightNowWithinSampleDups++;
                    if (r.examples.size() < 5) r.examples.add("right-now same-moment: " + joined);
                }
                String rk = Phrasing.normalizeKey(sim, sentence);
                if (!sampleSeen.add(rk)) r.rawActivitySameSampleDups++;
            }
        }
        r.rightNowDistinctCrossTime = rightNowCrossTime.size();
        r.aliveDay30 = 0;
        for (Person p : sim.people) if (p != null && p.alive) r.aliveDay30++;

        // Log entries: exact normalised dups + near-dup rate per category.
        Map<String, Integer> logCounts = new LinkedHashMap<>();
        Map<String, String> logExample = new HashMap<>();
        Map<String, List<String>> byCategory = new HashMap<>();
        // v1.8.12 W2: base-sentence near-dups — same base within 7 days.
        Map<String, Long> baseLastMinute = new HashMap<>();
        Map<String, String> baseExample = new HashMap<>();
        // v1.8.12 W2 (audit-1 gap 10): singular-they detector. A bare
        // "they/them/their anywhere" test over-flags: "they" is often the
        // letters, the plants, the waves, the camp ("They call it Rosa's
        // mango tree", "the waves keep their slow rhythm"). So the probe
        // flags only patterns where the pronoun can only be the one named
        // person — "their" + (optional adjective) + a body noun,
        // sentence-initial "They" + a verb, mid-sentence "they" in the
        // same sentence as the person's name, and "least of all them".
        // Runs on the tail-stripped line, so a tail's name cannot pose
        // as the subject. Known-correct usages excluded: "they call it"
        // (the camp doing the naming) and modal "They will/would/..."
        // (referent unreadable — e.g. "They will need keeping" = the
        // SOS letters, a template-level fix, not a choke fix).
        java.util.regex.Pattern theirBodyPat = java.util.regex.Pattern.compile(
                "\\btheir\\s+(?:(?:left|right|own|broken|sore|cut|bad|injured|swollen|bandaged|bruised|burnt|blistered|bare|dirty|bloody)\\s+)?"
                        + "(hand|hands|foot|feet|shin|shins|leg|legs|arm|arms|knee|knees|shoulder|shoulders|head|back|breath|finger|fingers|toe|toes|eye|eyes|ear|ears|chest|stomach|throat)\\b",
                java.util.regex.Pattern.CASE_INSENSITIVE);
        java.util.regex.Pattern theyWordPat = java.util.regex.Pattern.compile(
                "\\bthey\\b", java.util.regex.Pattern.CASE_INSENSITIVE);
        java.util.regex.Pattern groupPat = java.util.regex.Pattern.compile(
                "\\b(we|us|our|everyone|everybody|others|both|together|people|group)\\b|each other|the camp|all of them|them all|they all|they had all",
                java.util.regex.Pattern.CASE_INSENSITIVE);
        for (EventLog.Entry e : sim.log.entries()) {
            r.logEntries++;
            if (EventLog.DIALOGUE.equals(e.category)) r.dialogueLogEntries++;
            String k = Phrasing.normalizeKey(sim, e.text);
            if (logCounts.merge(k, 1, Integer::sum) == 2) {
                r.logDups++;
                if (r.examples.size() < 5) r.examples.add("log: " + e.text);
            } else if (logCounts.get(k) > 2) {
                r.logDups++;
            }
            logExample.putIfAbsent(k, e.text);
            byCategory.computeIfAbsent(e.category, c -> new ArrayList<>()).add(k);
            // Base near-dup: strip the detail tails, compare the base.
            // Two tiers (v1.8.12 W8 re-scope): TIER 1 voice-pool bases
            // fail the run; TIER 2 fixed-event bases are counted and
            // reported with their top offenders, not failed.
            String b = Phrasing.baseKey(sim, e.text);
            baseExample.putIfAbsent(b, e.text);
            Long last = baseLastMinute.put(b, e.minute);
            if (last != null) {
                r.baseRepeatsTotal++;
                if (e.minute - last < 7L * 1440) {
                    if (isTier1(e.category, b)) {
                        r.tier1NearDups++;
                        r.tier1Top.merge(baseExample.get(b), 1, Integer::sum);
                        if (r.examples.size() < 10) {
                            r.examples.add("tier1-base-near-dup x2 within 7d: " + baseExample.get(b));
                        }
                    } else {
                        r.tier2NearDups++;
                        r.tier2Top.merge(baseExample.get(b), 1, Integer::sum);
                    }
                }
            }
            // Singular-they probe (non-dialogue lines only — quoted
            // speech may legitimately say "they" about fish, the sea...).
            if (!EventLog.DIALOGUE.equals(e.category)) {
                String stripped = Phrasing.stripDetailTails(sim, e.text);
                // v1.8.12 (W8): quoted speech inside a non-dialogue line
                // is dialogue too — "Grace told a joke: \"Why are seagulls
                // so good at arguments? They always have a point...\""
                // has "They" = the seagulls, not Grace. Strip quoted
                // spans before detecting, as the DIALOGUE-category
                // exclusion already does for whole dialogue lines.
                String unquoted = stripped.replaceAll("\"[^\"]*\"", " ");
                String unquotedLower = unquoted.toLowerCase(Locale.US);
                Set<String> named = new HashSet<>();
                for (Person p : sim.people) {
                    if (p == null || p.firstName == null) continue;
                    if (java.util.regex.Pattern.compile("\\b" + java.util.regex.Pattern.quote(p.firstName) + "\\b",
                            java.util.regex.Pattern.CASE_INSENSITIVE).matcher(unquoted).find()) {
                        named.add(p.firstName);
                    }
                }
                if (named.size() == 1 && !groupPat.matcher(unquotedLower).find()) {
                    String onlyName = named.iterator().next();
                    boolean flag = false;
                    String why = "";
                    if (theirBodyPat.matcher(unquotedLower).find()) {
                        flag = true; why = "their+body";
                    } else if (unquotedLower.contains("least of all them")) {
                        flag = true; why = "least-of-all-them";
                    } else {
                        java.util.regex.Matcher tm = theyWordPat.matcher(unquoted);
                        while (tm.find()) {
                            String head = unquoted.substring(0, tm.start()).trim();
                            boolean sentInitial = head.isEmpty()
                                    || head.endsWith(".") || head.endsWith("!") || head.endsWith("?");
                            int j = tm.end();
                            while (j < unquoted.length() && !Character.isLetter(unquoted.charAt(j))) j++;
                            int ws = j;
                            while (j < unquoted.length() && Character.isLetter(unquoted.charAt(j))) j++;
                            String verb = ws < j ? unquoted.substring(ws, j).toLowerCase(Locale.US) : "";
                            if (sentInitial) {
                                if (verb.equals("call") && unquotedLower.contains("they call it")) continue;
                                if (verb.equals("will") || verb.equals("would") || verb.equals("can")
                                        || verb.equals("could") || verb.equals("shall") || verb.equals("should")
                                        || verb.equals("may") || verb.equals("might") || verb.equals("must")) continue;
                                if (!verb.isEmpty()) { flag = true; why = "sentence-initial They+" + verb; break; }
                            } else {
                                // Mid-sentence "they" only after a
                                // subordinating conjunction ("when they
                                // stand up") in a sentence naming the
                                // person. A bare "they" after a dash or
                                // a plural noun ("the cravings ... — they
                                // do not own the day") refers to that
                                // noun, not the person — not flagged.
                                // (Known blind spot: "one moment they
                                // were standing" has no conjunction and
                                // is missed — a template-level fix.)
                                String beforeThey = unquoted.substring(0, tm.start()).trim();
                                int sp = beforeThey.lastIndexOf(' ');
                                String prevWord = (sp >= 0 ? beforeThey.substring(sp + 1) : beforeThey)
                                        .toLowerCase(Locale.US).replaceAll("[^a-z]", "");
                                boolean subord = prevWord.equals("when") || prevWord.equals("while")
                                        || prevWord.equals("as") || prevWord.equals("if")
                                        || prevWord.equals("before") || prevWord.equals("after")
                                        || prevWord.equals("until") || prevWord.equals("because")
                                        || prevWord.equals("though");
                                if (!subord) continue;
                                int dot = unquoted.lastIndexOf(". ", tm.start());
                                int sentStart = dot < 0 ? 0 : dot + 2;
                                int dotEnd = unquoted.indexOf(". ", tm.start());
                                int sentEnd = dotEnd < 0 ? unquoted.length() : dotEnd + 1;
                                String sent = unquoted.substring(sentStart, sentEnd);
                                if (java.util.regex.Pattern.compile("\\b" + java.util.regex.Pattern.quote(onlyName) + "\\b",
                                        java.util.regex.Pattern.CASE_INSENSITIVE).matcher(sent).find()
                                        && !verb.isEmpty()) {
                                    flag = true; why = "mid-sentence they+" + verb; break;
                                }
                            }
                        }
                    }
                    if (flag) {
                        r.pronounLines++;
                        // Base near-dups fill the first 10 example slots;
                        // pronoun examples get the next 10 so they are
                        // still visible when both gates fire.
                        if (r.examples.size() < 20) {
                            r.examples.add("pronoun (" + why + "): [" + e.category + "] " + e.text);
                        }
                    }
                }
            }
        }
        // Near-dup: same first 5 words, same category, different full text.
        int near = 0;
        for (List<String> keys : byCategory.values()) {
            Map<String, Integer> prefixCounts = new HashMap<>();
            for (String k : keys) {
                String[] w = k.split(" ");
                String prefix = w.length <= 5 ? k : String.join(" ", java.util.Arrays.copyOfRange(w, 0, 5));
                prefixCounts.merge(prefix, 1, Integer::sum);
            }
            for (Map.Entry<String, Integer> e : prefixCounts.entrySet())
                if (e.getValue() > 1) near += e.getValue();
        }
        r.nearDupRate = r.logEntries == 0 ? 0 : (double) near / r.logEntries;

        // Stored thoughts.
        Set<String> thoughtSeen = new HashSet<>();
        for (Person p : sim.people) {
            if (p == null) continue;
            for (Thought t : p.mind.thoughts) {
                String k = Phrasing.normalizeKey(sim, t.text);
                if (!thoughtSeen.add(k)) {
                    r.thoughtDups++;
                    if (r.examples.size() < 5) r.examples.add("thought: " + t.text);
                }
            }
        }

        // Stored dialogue lines and joined exchanges.
        r.dialoguesStored = sim.dialogues.size();
        Set<String> lineSeen = new HashSet<>();
        Set<String> joinedSeen = new HashSet<>();
        for (Dialogue d : sim.dialogues) {
            String jk = Phrasing.normalizeKey(sim, d.joinedText());
            if (!joinedSeen.add(jk)) {
                r.dialogueJoinedDups++;
                if (r.examples.size() < 5) r.examples.add("dialogue-joined: " + d.joinedText());
            }
            for (String line : d.lines) {
                String k = Phrasing.normalizeKey(sim, line);
                if (!lineSeen.add(k)) {
                    r.dialogueLineDups++;
                    if (r.examples.size() < 5) r.examples.add("dialogue-line: " + line);
                }
            }
        }
        return r;
    }

    /**
     * Replicates MainActivity.joinDoingWhy (private there): the exact
     * rendering the person page shows for "Right now".
     */
    private static String joinDoingWhy(String sentence, String why) {
        String s = sentence == null ? "" : sentence.trim();
        if (s.isEmpty()) s = "is here on the island.";
        if (why == null || why.trim().isEmpty()) {
            return s.endsWith(".") ? s : s + ".";
        }
        String w = why.trim();
        if (s.endsWith(".")) s = s.substring(0, s.length() - 1);
        String lw = w.toLowerCase(Locale.US);
        String joined = (lw.startsWith("because") || lw.startsWith("so ") || lw.startsWith("to "))
                ? s + ", " + w : s + ". " + Character.toUpperCase(w.charAt(0)) + w.substring(1);
        return joined.endsWith(".") ? joined : joined + ".";
    }
}
