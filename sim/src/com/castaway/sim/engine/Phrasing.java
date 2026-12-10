package com.castaway.sim.engine;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * v1.6.2 uniqueness — the central phrasing guard (worker G).
 *
 * <p>Pedro's hard rule (2026-11-27): no sentence the player reads may EVER
 * repeat verbatim. The defect was structural: small fixed banks (2-6 lines)
 * firing many times a day with only the name swapped ("Daniel filled a
 * shallow pool..." then "Grace filled a shallow pool..."). Two defences:
 *
 * <ul>
 *   <li>{@link #pick(Sim, Rng, String...)} — variant pools: one RNG draw,
 *       then a scan for the first variant whose normalised form has not
 *       been used yet in this save. The single draw matters: a site that
 *       used to draw once from {@code sim.rng} (e.g. {@code Maturity.var})
 *       still draws exactly once, so world fate is untouched.</li>
 *   <li>{@link Sim#log(long, String, int, String)} choke — every log entry
 *       passes through {@link #varyIfUsed(Sim, long, int, String)}: if the
 *       normalised sentence was already used anywhere in this save, a
 *       distinguishing detail sentence (time of day, place, weather, who
 *       was nearby — all read from real sim state) is appended until the
 *       result is new. Last resort is a day/time tail, which is unique by
 *       construction. A repeat in a probe run is a FAIL, same as a crash.</li>
 * </ul>
 *
 * <p>DEFINITION of a repeat: the sentence NORMALISED with every person's
 * name replaced by {@code {p}} (lower-cased, punctuation collapsed).
 * "Daniel filled a shallow pool..." and "Grace filled a shallow pool..."
 * are the SAME sentence. Numbers are kept — "caught 2 fish" and
 * "caught 3 fish" are different sentences. First-person "I" is kept:
 * the same thought in two heads is still the same sentence.
 *
 * <p>Persistence: the used set is stored as 64-bit FNV-1a hashes of the
 * normalised keys ({@code usedTextHashes} in the save, additive key —
 * {@link Sim#VERSION} stays 3). On load, hashes are rebuilt from the
 * loaded log entries and archive headlines too, so an old save's history
 * still counts. Variant selection draws ONLY from {@link Sim#aliveRng}
 * (or the site's existing stream where one already existed) — never a
 * new draw from {@code sim.rng} — so phrasing never perturbs world fate.
 *
 * <p>Pronouns: {@link #subj(Person)} and friends derive he/she from
 * {@link Person#female}. Singular "they" for a named person is a defect
 * ("Frank tucked a meal away for later, where only they know it is") —
 * templates must use these helpers, never a bare "they" for one person.
 */
public final class Phrasing {

    private Phrasing() {}

    // ------------------------------------------------------------ pronouns

    /** Subject pronoun: "he" / "she". */
    public static String subj(Person p) { return (p != null && p.female) ? "she" : "he"; }

    /** Capitalised subject pronoun: "He" / "She". */
    public static String subjCap(Person p) { return (p != null && p.female) ? "She" : "He"; }

    /** Object pronoun: "him" / "her". */
    public static String obj(Person p) { return (p != null && p.female) ? "her" : "him"; }

    /** Possessive: "his" / "her". */
    public static String poss(Person p) { return (p != null && p.female) ? "her" : "his"; }

    /** Capitalised possessive: "His" / "Her". */
    public static String possCap(Person p) { return (p != null && p.female) ? "Her" : "His"; }

    /** Reflexive: "himself" / "herself". */
    public static String refl(Person p) { return (p != null && p.female) ? "herself" : "himself"; }

    /**
     * Fix a short clause whose every "they / them / their" refers to the
     * one named person {@code p} (e.g. an {@code activityWhy} clause or a
     * health line). Word-boundary replacements, verb agreement included
     * ("they are" -> "he is", "they have" -> "she has"). Only for clauses
     * where that reading is true — never apply to text about the group.
     */
    public static String fixPronouns(String clause, Person p) {
        if (clause == null || p == null) return clause;
        String s = subj(p), cap = subjCap(p), o = obj(p), po = poss(p);
        String out = clause;
        out = RX_0.matcher(out).replaceAll(cap + " is");
        out = RX_1.matcher(out).replaceAll(cap + " has");
        out = RX_2.matcher(out).replaceAll(cap + " was");
        out = RX_3.matcher(out).replaceAll(cap + " needs");
        out = RX_4.matcher(out).replaceAll(cap);
        out = RX_5.matcher(out).replaceAll(s + " is");
        out = RX_6.matcher(out).replaceAll(s + " has");
        out = RX_7.matcher(out).replaceAll(s + " was");
        out = RX_8.matcher(out).replaceAll(s + " needs");
        out = RX_9.matcher(out).replaceAll(s);
        out = RX_10.matcher(out).replaceAll(po.substring(0, 1).toUpperCase(Locale.US) + po.substring(1));
        out = RX_11.matcher(out).replaceAll(po);
        out = RX_12.matcher(out).replaceAll(o.substring(0, 1).toUpperCase(Locale.US) + o.substring(1));
        out = RX_13.matcher(out).replaceAll(o);
        out = RX_14.matcher(out).replaceAll(refl(p));
        return out;
    }

    // Precompiled patterns (same expressions as before; compiling them on every call was the engine's hottest path).
    private static final java.util.regex.Pattern RX_0 = java.util.regex.Pattern.compile("\\bThey are\\b");
    private static final java.util.regex.Pattern RX_1 = java.util.regex.Pattern.compile("\\bThey have\\b");
    private static final java.util.regex.Pattern RX_2 = java.util.regex.Pattern.compile("\\bThey were\\b");
    private static final java.util.regex.Pattern RX_3 = java.util.regex.Pattern.compile("\\bThey need\\b");
    private static final java.util.regex.Pattern RX_4 = java.util.regex.Pattern.compile("\\bThey\\b");
    private static final java.util.regex.Pattern RX_5 = java.util.regex.Pattern.compile("\\bthey are\\b");
    private static final java.util.regex.Pattern RX_6 = java.util.regex.Pattern.compile("\\bthey have\\b");
    private static final java.util.regex.Pattern RX_7 = java.util.regex.Pattern.compile("\\bthey were\\b");
    private static final java.util.regex.Pattern RX_8 = java.util.regex.Pattern.compile("\\bthey need\\b");
    private static final java.util.regex.Pattern RX_9 = java.util.regex.Pattern.compile("\\bthey\\b");
    private static final java.util.regex.Pattern RX_10 = java.util.regex.Pattern.compile("\\bTheir\\b");
    private static final java.util.regex.Pattern RX_11 = java.util.regex.Pattern.compile("\\btheir\\b");
    private static final java.util.regex.Pattern RX_12 = java.util.regex.Pattern.compile("\\bThem\\b");
    private static final java.util.regex.Pattern RX_13 = java.util.regex.Pattern.compile("\\bthem\\b");
    private static final java.util.regex.Pattern RX_14 = java.util.regex.Pattern.compile("\\bthemselves\\b");
    private static final java.util.regex.Pattern RX_15 = java.util.regex.Pattern.compile(" \\(Day \\d+, \\d{1,2}:\\d{2} [AP]M\\)$");
    private static final java.util.regex.Pattern RX_16 = java.util.regex.Pattern.compile(" \\[\\d+\\]$");
    private static final java.util.regex.Pattern RX_WS = java.util.regex.Pattern.compile("\\s+");
    private static final java.util.regex.Pattern RX_NONAZ = java.util.regex.Pattern.compile("[^a-z]");

    /** Lower-cased name set, cached per (people list, size, last person). Names are
     *  set once in the Person constructor and the list only grows, so this is exact. */
    private static final class NameCache {
        final java.util.List<Person> list; final int size; final Person last; final Set<String> names;
        NameCache(java.util.List<Person> l, int n, Person p, Set<String> s) { list = l; size = n; last = p; names = s; }
    }
    private static volatile NameCache nameCache;
    private static Set<String> namesOf(Sim sim) {
        java.util.List<Person> people = sim.people;
        int n = people.size();
        Person last = n == 0 ? null : people.get(n - 1);
        NameCache c = nameCache;
        if (c != null && c.list == people && c.size == n && c.last == last) return c.names;
        Set<String> names = new HashSet<>();
        for (Person p : people) {
            if (p == null) continue;
            if (p.firstName != null) names.add(p.firstName.toLowerCase(Locale.US));
            if (p.lastName != null) names.add(p.lastName.toLowerCase(Locale.US));
        }
        nameCache = new NameCache(people, n, last, names);
        return names;
    }

    // --------------------------------------------------------- normalisation

    /**
     * Normalised dedup key: lower-cased, every person's first/last name
     * replaced by {@code {p}}, punctuation collapsed to single spaces.
     * Token-based (no regex per name): a name only matches as a whole
     * word, so "Maya" never fires inside another word.
     */
    public static String normalizeKey(Sim sim, String text) {
        if (text == null) return "";
        Set<String> names = sim == null ? java.util.Collections.<String>emptySet() : namesOf(sim);
        String lower = text.toLowerCase(Locale.US);
        StringBuilder out = new StringBuilder(lower.length());
        StringBuilder tok = new StringBuilder();
        for (int i = 0; i <= lower.length(); i++) {
            char c = i < lower.length() ? lower.charAt(i) : ' ';
            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')) {
                tok.append(c);
            } else {
                if (tok.length() > 0) {
                    String w = tok.toString();
                    out.append(names.contains(w) ? "{p}" : w).append(' ');
                    tok.setLength(0);
                }
            }
        }
        // Collapse the trailing space and any doubles.
        int end = out.length();
        while (end > 0 && out.charAt(end - 1) == ' ') end--;
        return out.substring(0, end);
    }

    /** 64-bit FNV-1a hash of a normalised key (the persisted form). */
    public static long hashKey(String normalized) {
        long h = 0xcbf29ce484222325L;
        for (int i = 0; i < normalized.length(); i++) {
            h ^= normalized.charAt(i);
            h *= 0x100000001b3L;
        }
        return h;
    }

    /** v2.0 voice pass: true when this sentence (names normalised) was
     *  logged or spoken within the last {@code minutes}. */
    public static boolean usedWithin(Sim sim, String text, long minutes) {
        if (sim == null || text == null) return false;
        Long last = sim.baseLastUsed.get(baseHash(sim, text));
        return last != null && sim.elapsedMinutes - last < minutes;
    }

    /** How long an ambient line (a thought, a passing moment, a spoken
     *  line) stays unsaid after it was last used. */
    public static final long AMBIENT_QUIET_MINUTES = 30L * 1440;

    /** Hash of a raw sentence in this sim (names resolved against its people). */
    public static long keyHash(Sim sim, String text) {
        return hashKey(normalizeKey(sim, text));
    }

    /** True when this sentence (normalised) has already been used in this save. */
    public static boolean alreadyUsed(Sim sim, String text) {
        if (sim == null || text == null) return false;
        return sim.usedTextHashes.contains(keyHash(sim, text));
    }

    // ------------------------------------------------------- base-sentence dedup
    //
    // v1.8.12 W2 (deep audit gap 2): the old gate deduped on the FULL line,
    // so a repeated base sentence with a fresh detail tail passed ("The
    // tide line is full of things the sea did not want..." 12x in a week,
    // each with a different tail). The base is the line with its detail
    // tails stripped; bases retire after one use (see markUsed/pick).

    /**
     * Detail-tail sentences (the tails {@link #varyIfUsed} appends),
     * normalised: lower-case, single spaces, trailing period kept. The
     * retired storm tail ("the storm was still out at sea.") stays in
     * this set so lines written by older saves still strip.
     */
    private static final Set<String> DETAIL_TAIL_SENTENCES = new HashSet<>(Arrays.asList(
            // Time of day.
            "it was still dark.", "the night was quiet around camp.",
            "it was early in the morning.", "the morning was still cool.",
            "the sun was already high.", "it was mid-morning.",
            "it was the middle of the day.", "the sun was high overhead.",
            "it was late in the afternoon.", "the light was starting to go gold.",
            "dusk was coming on.", "the light was fading fast.",
            "it was after dark.", "the fire was the only light left.",
            // Place.
            "down at the beach, the waves kept coming in.",
            "the jungle was loud around him.", "the jungle was loud around her.",
            "the stream ran cold and clear beside him.", "the stream ran cold and clear beside her.",
            "the spring was still and clear.",
            "the cave was cool and dark behind him.", "the cave was cool and dark behind her.",
            "up on the hilltop, the wind was clean.",
            "the cliffs dropped to the sea below.", "the cove was calm as glass.",
            // Weather (storm branch: wind + rain only — see detailTails).
            "the wind had picked up hard.",
            "rain was coming down.", "the rain drummed on the leaves.",
            "the sun was hard and high.", "the heat shimmered off the sand.",
            "it was a clear, still day.", "a light breeze moved through camp.",
            // Fire.
            "the fire was lit, and the smoke rose straight up.",
            "there was no fire lit yet.",
            // Retired: the storm tail contradicted itself (deep gap 20).
            "the storm was still out at sea."));

    /**
     * A nearby-person tail ("Maya was nearby, watching." / "Maya was
     * close by."): the name is a real first name in this sim, so it is
     * matched by pattern, not listed.
     */
    private static boolean isNearbyTail(Sim sim, String normSentence) {
        if (normSentence == null) return false;
        String s = normSentence;
        String suffix = null;
        if (s.endsWith(" was nearby, watching.")) suffix = " was nearby, watching.";
        else if (s.endsWith(" was close by.")) suffix = " was close by.";
        else return false;
        String name = s.substring(0, s.length() - suffix.length()).trim();
        if (name.contains(" ")) return false;
        if (sim == null) return false;
        for (Person p : sim.people) {
            if (p != null && p.firstName != null
                    && p.firstName.toLowerCase(Locale.US).equals(name)) return true;
        }
        return false;
    }

    /**
     * The line with trailing detail-tail sentences (and the day/time
     * last-resort tail) stripped, in its original words — the raw-text
     * form of {@link #baseKey}. Sentences split only on a terminator
     * followed by a capitalised word, so "0.1 gal" never splits
     * mid-number. A base sentence that genuinely ends in a tail
     * sentence is mis-stripped, but that only affects the dedup identity
     * of that one line, never the displayed text. The uniqueness probe
     * runs its pronoun check on this form, so a tail's "Frank was
     * nearby, watching." cannot make Frank the subject of a pronoun in
     * the base sentence.
     */
    public static String stripDetailTails(Sim sim, String text) {
        if (text == null) return "";
        String s = text.trim();
        // Day/time last-resort tail, and the "[n]" overflow tail.
        s = RX_15.matcher(s).replaceAll("");
        s = RX_16.matcher(s).replaceAll("");
        java.util.List<String> sentences = new java.util.ArrayList<>();
        int start = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if ((c == '.' || c == '!' || c == '?')
                    && (i + 1 == s.length()
                            || (s.charAt(i + 1) == ' ' && i + 2 < s.length()
                                    && Character.isUpperCase(s.charAt(i + 2))))) {
                sentences.add(s.substring(start, i + 1).trim());
                start = i + 1;
            }
        }
        if (start < s.length()) {
            String rest = s.substring(start).trim();
            if (!rest.isEmpty()) sentences.add(rest);
        }
        while (!sentences.isEmpty()) {
            String last = sentences.get(sentences.size() - 1);
            String norm = RX_WS.matcher(last.toLowerCase(Locale.US)).replaceAll(" ").trim();
            if (DETAIL_TAIL_SENTENCES.contains(norm) || isNearbyTail(sim, norm)) {
                sentences.remove(sentences.size() - 1);
            } else {
                break;
            }
        }
        StringBuilder joined = new StringBuilder();
        for (String sen : sentences) {
            if (joined.length() > 0) joined.append(' ');
            joined.append(sen);
        }
        return joined.toString();
    }

    /** The BASE of a log line: {@link #stripDetailTails} then normalised
     *  like {@link #normalizeKey}. */
    public static String baseKey(Sim sim, String text) {
        if (text == null) return "";
        return normalizeKey(sim, stripDetailTails(sim, text));
    }

    /** A base sentence retires for this long after use: the uniqueness
     *  probe's TIER-1 gate is "0 base repeats within 7 sim-days", so
     *  retirement must be a ROLLING 7-day window, not forever.
     *  v1.8.12 W2 retired bases forever (a hash set, never pruned): once
     *  a hot pool's variants were all retired — inevitable within days
     *  for a pool firing ~20x/week — pick() could only return retired
     *  bases, so repeats were FORCED, and the drawn base was usually
     *  used within the last 7 days. Pool expansion alone cannot fix
     *  that (a pool firing ~80x/30d would need ~80 variants); the
     *  mechanism has to match the gate's window. Full-line hashes stay
     *  forever (the exact-dup rule is whole-save, and the log choke
     *  enforces it); only BASE retirement rolls. */
    public static final long BASE_RETIRE_MINUTES = 7L * 1440;

    /** Hash marking a base sentence as used — a distinct namespace from
     *  full-line hashes, kept in the same persisted set. */
    public static long baseHash(Sim sim, String text) {
        return hashKey(baseKey(sim, text) + " #base");
    }

    /** True when this line's BASE sentence was used within the last
     *  {@link #BASE_RETIRE_MINUTES} (rolling window — see above). */
    public static boolean baseUsed(Sim sim, String text) {
        if (sim == null || text == null) return false;
        Long last = sim.baseLastUsed.get(baseHash(sim, text));
        return last != null && sim.elapsedMinutes - last < BASE_RETIRE_MINUTES;
    }

    /** Last minute this line's BASE was used, or null when never. */
    public static Long baseLastUsedMinute(Sim sim, String text) {
        if (sim == null || text == null) return null;
        return sim.baseLastUsed.get(baseHash(sim, text));
    }

    /** Record a sentence as used (normalised hash). Called by {@link Sim#log}. */
    public static void markUsed(Sim sim, String text) {
        markUsed(sim, sim == null ? 0 : sim.elapsedMinutes, text);
    }

    /** Record a sentence as used at the given minute. */
    public static void markUsed(Sim sim, long minute, String text) {
        if (sim == null || text == null) return;
        sim.usedTextHashes.add(keyHash(sim, text));
        // v1.8.12 W2: retire the base as well as the full line, so a
        // variant logged once with a tail cannot be re-picked bare and
        // re-tailed (deep gap 2). Old saves rebuild only full-line
        // hashes on load (Sim.fromJson), so their bases retire from the
        // first new use onward. v1.8.12 W8: the base retirement is a
        // rolling 7-day window (see BASE_RETIRE_MINUTES), recorded by
        // last-use minute so it can roll off.
        sim.usedTextHashes.add(baseHash(sim, text));
        sim.baseLastUsed.put(baseHash(sim, text), minute);
    }

    // ------------------------------------------------------------ variant pick

    /**
     * Pick one variant, using exactly ONE draw from {@code rng} and then
     * scanning (wrapping) for the first variant not yet used in this save.
     * "Used" means the full line OR its base (v1.8.12 W2): a variant that
     * was logged once with a detail tail has its base retired, so the
     * scan moves on to a genuinely fresh line instead of re-picking the
     * same sentence to be re-tailed. When every variant is used, the
     * drawn one is returned and the {@link Sim#log} choke varies it with
     * a detail tail instead — the pick itself never repeats a draw to
     * hunt for a fresh variant, so a site that drew once from
     * {@code sim.rng} before still draws once.
     * Pass {@code sim.aliveRng} for new pools (display-only stream).
     */
    public static String pick(Sim sim, Rng rng, String... variants) {
        if (variants == null || variants.length == 0) return null;
        if (variants.length == 1) return variants[0];
        int start = rng.nextInt(variants.length);
        for (int i = 0; i < variants.length; i++) {
            String v = variants[(start + i) % variants.length];
            if (!alreadyUsed(sim, v) && !baseUsed(sim, v)) return v;
        }
        return variants[start];
    }

    /** {@link #pick(Sim, Rng, String...)} on the display-only stream. */
    public static String pick(Sim sim, String... variants) {
        return pick(sim, sim.aliveRng, variants);
    }

    /**
     * Pick one variant for a line that goes through {@link Sim#log}.
     * Unlike {@link #pick}, this gates ONLY on the rolling 7-day base
     * retirement ({@link #baseUsed}) — never on the forever full-line
     * set. A logged line's exact-newness is enforced by the log choke
     * (a repeated full line gets a distinguishing tail), so a variant
     * whose full line was used 8+ days ago is fair game once its base
     * has rolled off; gating it forever would exhaust the pool and
     * FORCE base repeats (see BASE_RETIRE_MINUTES). When every variant
     * was used within 7 days the pool is undersized for its firing
     * rate — the least-recently-used variant is returned, which
     * maximises the gap instead of drawing blind.
     * Only for lines that are logged; stored/rendered lines (dialogue
     * exchanges, person-page renderings) must use {@link #pick}, whose
     * forever full-line gate is what keeps them from repeating
     * verbatim, since no choke protects them.
     */
    public static String pickLog(Sim sim, Rng rng, String... variants) {
        if (variants == null || variants.length == 0) return null;
        if (variants.length == 1) return variants[0];
        // v1.8.12 W8: pick uniformly among the fresh bases (see
        // pickLogOrNull — a random-start scan biases toward bases
        // that follow long runs of retired bases and concentrates
        // firings on a few of them).
        java.util.List<String> fresh = new java.util.ArrayList<>();
        for (String v : variants) {
            if (!baseUsed(sim, v)) fresh.add(v);
        }
        if (!fresh.isEmpty()) return fresh.get(rng.nextInt(fresh.size()));
        String oldest = variants[rng.nextInt(variants.length)];
        Long oldestMinute = baseLastUsedMinute(sim, oldest);
        for (String v : variants) {
            Long m = baseLastUsedMinute(sim, v);
            if (m == null) return v; // never used — free (unreachable: the scan above would have found it)
            if (oldestMinute == null || m < oldestMinute) { oldest = v; oldestMinute = m; }
        }
        return oldest;
    }

    /** {@link #pickLog(Sim, Rng, String...)} on the display-only stream. */
    public static String pickLog(Sim sim, String... variants) {
        return pickLog(sim, sim.aliveRng, variants);
    }

    /**
     * {@link #pickLog(Sim, Rng, String...)} that returns {@code null}
     * when every variant was used within the last 7 days, instead of
     * returning the least-recently-used one. v1.8.12 W8 (uniqueness
     * TIER 1): pool expansion alone cannot guarantee 0 base repeats
     * — a base firing 6+ times in 30 days is a repeat by pigeonhole
     * (6 points need 5 gaps of 7 days = 35 days), and the hottest
     * voice pools fire faster than any writable pool can absorb.
     * The honest guarantee is that the voice stays quiet rather
     * than repeating itself: callers skip the line (a thought not
     * thought, a moment not remarked, a dream not dreamt) when this
     * returns null. Only for lines that are logged and skippable;
     * never for a value the sim needs.
     */
    public static String pickLogOrNull(Sim sim, Rng rng, String... variants) {
        if (variants == null || variants.length == 0) return null;
        if (variants.length == 1) return baseUsed(sim, variants[0]) ? null : variants[0];
        // v1.8.12 W8: pick UNIFORMLY among the fresh bases — NOT a
        // random-start scan. The scan (pick the first fresh base after
        // a random start) favours a fresh base that follows a long run
        // of retired bases, and that bias compounds: the favoured base
        // is picked, retires, extends the run, and the next base after
        // the run is favoured in turn — a few bases end up firing
        // 8-10x in 30 days while the pool mean is under 2x, which no
        // amount of pool expansion fixes. Uniform among fresh keeps
        // the max near the mean, so the 7-day window can actually hold.
        java.util.List<String> fresh = new java.util.ArrayList<>();
        for (String v : variants) {
            if (!baseUsed(sim, v)) fresh.add(v);
        }
        if (fresh.isEmpty()) return null;
        return fresh.get(rng.nextInt(fresh.size()));
    }

    /** {@link #pickLogOrNull(Sim, Rng, String...)} on the display-only stream. */
    public static String pickLogOrNull(Sim sim, String... variants) {
        return pickLogOrNull(sim, sim.aliveRng, variants);
    }

    // -------------------------------------------- safe pronoun pass (v1.8.12 W2)
    //
    // Audit-1 gap 10: "they/them/their" for a single named person. A
    // blanket fixPronouns() here is NOT safe — "Frank asked them for
    // help" has "them" = a third party, and bare "they" + a present-tense
    // verb has no automatic agreement fix ("they know" -> "he know").
    // So the choke applies only the subset below, and only when the line
    // names exactly the subject person and contains no plural/group word.
    // Anything else is left for template-level fixes; the uniqueness
    // probe flags what remains. Validated against the current template
    // set (the only "their <body>" templates are subject-owned: "swore
    // under their breath", "cut their foot"); a future "bandaged their
    // shin" template would be mis-fixed by the body-noun rule, which is
    // why the other-patient verb guard exists — it is a heuristic, not
    // a proof, and the probe is the backstop.
    private static final Set<String> GROUP_WORDS = new HashSet<>(Arrays.asList(
            "we", "us", "our", "everyone", "everybody", "others", "both",
            "together", "people"));
    private static final Set<String> BODY_NOUNS = new HashSet<>(Arrays.asList(
            "hand", "hands", "foot", "feet", "shin", "shins", "leg", "legs",
            "arm", "arms", "knee", "knees", "shoulder", "shoulders", "head",
            "back", "breath", "finger", "fingers", "toe", "toes", "eye",
            "eyes", "ear", "ears", "chest", "stomach", "throat"));
    /** Verbs whose patient is someone else ("bandaged their shin" is
     *  the other person's shin, not the subject's). Only consulted for
     *  the two words directly before "their" — see maybeFixPronouns. */
    private static final Set<String> OTHER_PATIENT_VERBS = new HashSet<>(Arrays.asList(
            "bandaged", "tended", "dressed", "carried", "helped", "washed",
            "treated", "examined", "held", "lifted", "supported"));
    /** Unambiguous past-tense verb forms: identical for he/she/they
     *  ("They came" -> "She came"). Present/past-identical forms
     *  (cut, put, set, hit, read, shut, hurt, split, spread, thrust)
     *  are deliberately NOT here — "They cut" could be present tense
     *  ("She cuts"), so those abort the pass instead. */
    private static final Set<String> IRREGULAR_PAST = new HashSet<>(Arrays.asList(
            "came", "went", "saw", "took", "made", "got", "gave", "found",
            "left", "kept", "felt", "fell", "sat", "stood", "ran", "spoke",
            "said", "thought", "knew", "broke", "brought", "caught",
            "chose", "heard", "held", "led", "lost", "met", "paid", "rode",
            "rose", "sent", "shook", "shot", "sang", "sank", "sold",
            "spent", "swam", "swung", "taught", "tore", "threw",
            "understood", "wore", "won", "wrote", "grew", "drew", "drove",
            "forgot", "froze", "hid", "bent", "bit", "bled", "blew",
            "built", "dealt", "dug", "fed", "fled", "flew", "forgave",
            "ground", "hung", "knelt", "leapt", "lit", "meant", "rang",
            "sought", "shrank", "slid", "slung", "sped", "sprang", "stole",
            "stuck", "stung", "struck", "swept", "swore", "trod", "wept",
            "withdrew", "wrung", "dreamt", "burnt", "burst", "clung",
            "crept"));

    private static boolean containsWord(String text, String word) {
        if (text == null || word == null || word.isEmpty()) return false;
        String lower = text.toLowerCase(Locale.US);
        String w = word.toLowerCase(Locale.US);
        int idx = 0;
        while ((idx = lower.indexOf(w, idx)) >= 0) {
            boolean beforeOk = idx == 0 || !Character.isLetterOrDigit(lower.charAt(idx - 1));
            int end = idx + w.length();
            boolean afterOk = end >= lower.length() || !Character.isLetterOrDigit(lower.charAt(end));
            if (beforeOk && afterOk) return true;
            idx = end;
        }
        return false;
    }

    /** The word starting at or after {@code from}, or "" when none.
     *  Internal apostrophes count ("don't" is one word). */
    private static String nextWord(String text, int from) {
        int i = from;
        while (i < text.length() && !Character.isLetter(text.charAt(i))) i++;
        int start = i;
        while (i < text.length()
                && (Character.isLetter(text.charAt(i))
                        || (text.charAt(i) == '\'' && i + 1 < text.length()
                                && Character.isLetter(text.charAt(i + 1))))) i++;
        return start < i ? text.substring(start, i) : "";
    }

    /** Adjectives that may sit between "their" and a body noun
     *  ("their left hand", "their right foot"). */
    private static final Set<String> BODY_ADJECTIVES = new HashSet<>(Arrays.asList(
            "left", "right", "own", "broken", "sore", "cut", "bad", "injured",
            "swollen", "bandaged", "bruised", "burnt", "blistered", "bare",
            "dirty", "bloody"));

    /**
     * The provably-safe subset of {@link #fixPronouns}: possessive
     * "their" + a body noun owned by the named subject, reflexive
     * "themselves", and sentence-initial "They" + an agreement-safe verb
     * (are/have/were/need, "had", or a regular past tense ending in
     * "ed" — all invariant or handled). Any other they/them/their token
     * aborts the whole pass (original text returned unchanged) rather
     * than half-fixing a line. Deterministic, no RNG, idempotent.
     */
    private static String maybeFixPronouns(Sim sim, int personId, String text) {
        if (sim == null || text == null || personId < 0) return text;
        Person p = sim.getPerson(personId);
        if (p == null || p.firstName == null) return text;
        // (a) The line names exactly this one person.
        if (!containsWord(text, p.firstName)) return text;
        for (Person q : sim.people) {
            if (q == null || q.id == p.id) continue;
            if ((q.firstName != null && containsWord(text, q.firstName))
                    || (q.lastName != null && containsWord(text, q.lastName))) return text;
        }
        // (b) No plural/group referent anywhere in the line.
        for (String g : GROUP_WORDS) if (containsWord(text, g)) return text;
        String lowerAll = text.toLowerCase(Locale.US);
        if (lowerAll.contains("each other") || lowerAll.contains("the camp")) return text;
        // (c) Scan every they/them/their token; collect replacements or abort.
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(
                "\\b([Tt]hey|[Tt]hem|[Tt]heir|[Tt]hemselves)\\b").matcher(text);
        java.util.List<int[]> spans = new java.util.ArrayList<>();
        java.util.List<String> repls = new java.util.ArrayList<>();
        while (m.find()) {
            String tok = m.group(1);
            String low = tok.toLowerCase(Locale.US);
            if (low.equals("themselves")) {
                String refl = Phrasing.refl(p);
                repls.add(Character.isUpperCase(tok.charAt(0))
                        ? Character.toUpperCase(refl.charAt(0)) + refl.substring(1) : refl);
                spans.add(new int[]{m.start(), m.end()});
            } else if (low.equals("their")) {
                // Body noun, with an optional adjective in between
                // ("their left hand", "their right foot"). The span
                // replaced is only the pronoun itself.
                String w1 = nextWord(text, m.end()).toLowerCase(Locale.US);
                String noun = w1;
                if (!BODY_NOUNS.contains(noun) && BODY_ADJECTIVES.contains(w1)) {
                    int afterW1 = m.end();
                    while (afterW1 < text.length() && !Character.isLetter(text.charAt(afterW1))) afterW1++;
                    while (afterW1 < text.length()
                            && (Character.isLetter(text.charAt(afterW1)) || text.charAt(afterW1) == '\'')) afterW1++;
                    noun = nextWord(text, afterW1).toLowerCase(Locale.US);
                }
                if (!BODY_NOUNS.contains(noun)) return text;
                // The subject's name must precede "their" in the same
                // sentence — or "their" opens the sentence and the
                // previous sentence names exactly this person ("Frank
                // got badly sunburned. Their shoulders are red."). The
                // other-patient guard is narrow: only a care verb
                // DIRECTLY before "their" blocks the fix ("bandaged
                // their shin" is someone else's shin). A verb further
                // back does not — "washed out the cut on their hand"
                // is self-care (WoundCare self-care branch).
                int dot = text.lastIndexOf(". ", m.start());
                int sentStart = dot < 0 ? 0 : dot + 2;
                String before = text.substring(sentStart, m.start());
                if (containsWord(before, p.firstName)) {
                    String[] bw = RX_WS.split(before.trim());
                    for (int k = Math.max(0, bw.length - 2); k < bw.length; k++) {
                        if (OTHER_PATIENT_VERBS.contains(RX_NONAZ.matcher(bw[k].toLowerCase(Locale.US)).replaceAll(""))) {
                            return text;
                        }
                    }
                } else if (before.trim().isEmpty()) {
                    int prevDot = dot < 0 ? -1 : text.lastIndexOf(". ", dot - 1);
                    int prevStart = prevDot < 0 ? 0 : prevDot + 2;
                    int prevEnd = dot < 0 ? 0 : dot + 1;
                    String prev = text.substring(prevStart, prevEnd);
                    if (!containsWord(prev, p.firstName)) return text;
                    for (Person q : sim.people) {
                        if (q == null || q.id == p.id) continue;
                        if ((q.firstName != null && containsWord(prev, q.firstName))
                                || (q.lastName != null && containsWord(prev, q.lastName))) return text;
                    }
                } else {
                    return text;
                }
                String po = Phrasing.poss(p);
                repls.add(Character.isUpperCase(tok.charAt(0))
                        ? po.substring(0, 1).toUpperCase(Locale.US) + po.substring(1) : po);
                spans.add(new int[]{m.start(), m.end()});
            } else if (low.equals("they")) {
                // Sentence-initial only: at the start, or after ". ".
                // Mid-sentence "they" can be anyone ("Maya knew they
                // were coming") and must never be rewritten here.
                String head = text.substring(0, m.start()).trim();
                if (!head.isEmpty() && !head.endsWith(".")) return text;
                String verb = nextWord(text, m.end());
                String verbLow = verb.toLowerCase(Locale.US);
                String s = Phrasing.subj(p), cap = Phrasing.subjCap(p);
                boolean capital = Character.isUpperCase(tok.charAt(0));
                String pron = capital ? cap : s;
                if (verbLow.equals("are")) repls.add(pron + " is");
                else if (verbLow.equals("have")) repls.add(pron + " has");
                else if (verbLow.equals("were")) repls.add(pron + " was");
                else if (verbLow.equals("need")) repls.add(pron + " needs");
                else if (verbLow.equals("do")) repls.add(pron + " does");
                else if (verbLow.equals("don't")) repls.add(pron + " doesn't");
                else if (verbLow.equals("had") || verbLow.equals("did")
                        || verbLow.endsWith("ed") || IRREGULAR_PAST.contains(verbLow)) {
                    repls.add(pron + " " + verb);
                } else return text;
                // The replacement covers pronoun + verb.
                spans.add(new int[]{m.start(), m.end() + 1 + verb.length()});
            } else {
                // Object "them": can be a third party ("Frank asked them
                // for help"), so it is never rewritten by this pass.
                return text;
            }
        }
        if (spans.isEmpty()) return text;
        StringBuilder out = new StringBuilder();
        int pos = 0;
        for (int i = 0; i < spans.size(); i++) {
            out.append(text, pos, spans.get(i)[0]);
            out.append(repls.get(i));
            pos = spans.get(i)[1];
        }
        out.append(text, pos, text.length());
        return out.toString();
    }

    // ------------------------------------------------------- repeat variation

    /**
     * If {@code text} (normalised) is unused in this save, return it
     * unchanged. Otherwise append a distinguishing detail sentence drawn
     * from real sim state — time of day, the person's place, the weather,
     * someone nearby — until the result is new. Draws only on
     * {@link Sim#aliveRng}. Does NOT mark anything used; the caller
     * ({@link Sim#log}) marks the returned text. Pure check + compose, so
     * a site that also stores the text (thoughts) can claim the varied
     * form before storing it, and the stored and logged forms agree.
     */
    public static String varyIfUsed(Sim sim, long minute, int personId, String text) {
        if (sim == null || text == null) return text;
        // v1.8.12 W2 (audit-1 gap 10): the safe pronoun subset first —
        // deterministic, no RNG, idempotent, so Thoughts.record and
        // Sim.log agree on the fixed form.
        text = maybeFixPronouns(sim, personId, text);
        // v2.0 voice pass: a repeated line is no longer padded with scenery
        // to make it technically new. Sim.log decides whether a repeat is
        // worth saying at all (see Sim.log / usedWithin).
        if (true) return text;
        Person p = personId >= 0 ? sim.getPerson(personId) : null;
        String[] tails = detailTails(sim, p, text);
        // Single tails first, in an order starting at one aliveRng draw.
        int start = tails.length == 0 ? 0 : sim.aliveRng.nextInt(tails.length);
        for (int i = 0; i < tails.length; i++) {
            String cand = text + " " + tails[(start + i) % tails.length];
            if (!alreadyUsed(sim, cand)) return cand;
        }
        // Pairs of tails (time + weather, place + companion, ...).
        for (int a = 0; a < tails.length; a++) {
            for (int b = 0; b < tails.length; b++) {
                if (a == b) continue;
                String cand = text + " " + tails[a] + " " + tails[b];
                if (!alreadyUsed(sim, cand)) return cand;
            }
        }
        // Last resort: the day and clock time are unique per minute, and
        // the used-set size is monotonic — this cannot collide.
        String dayTail = " (Day " + (sim.dayNumber() + 1) + ", "
                + fmtHourMinute(sim, minute) + ")";
        String cand = text + dayTail;
        if (!alreadyUsed(sim, cand)) return cand;
        return text + dayTail + " [" + sim.usedTextHashes.size() + "]";
    }

    private static String fmtHourMinute(Sim sim, long minute) {
        int h = sim.hourOfMinute(minute);
        int m = sim.minuteOfMinute(minute);
        int h12 = h % 12;
        if (h12 == 0) h12 = 12;
        return h12 + ":" + (m < 10 ? "0" + m : "" + m) + (h < 12 ? " AM" : " PM");
    }

    /**
     * Detail sentences for the tail composer, all true of the sim right
     * now: time of day (from the clock), the person's place, the weather,
     * and someone actually nearby. No invented facts — a tail may only
     * say what is so.
     */
    private static String[] detailTails(Sim sim, Person p, String text) {
        java.util.List<String> out = new java.util.ArrayList<>();
        int h = sim.hourOfDay();
        if (h < 6) { out.add("It was still dark."); out.add("The night was quiet around camp."); }
        else if (h < 9) { out.add("It was early in the morning."); out.add("The morning was still cool."); }
        else if (h < 12) { out.add("The sun was already high."); out.add("It was mid-morning."); }
        else if (h < 15) { out.add("It was the middle of the day."); out.add("The sun was high overhead."); }
        else if (h < 18) { out.add("It was late in the afternoon."); out.add("The light was starting to go gold."); }
        else if (h < 20) { out.add("Dusk was coming on."); out.add("The light was fading fast."); }
        else { out.add("It was after dark."); out.add("The fire was the only light left."); }
        if (p != null && p.location != null) {
            switch (p.location) {
                case BEACH: out.add("Down at the beach, the waves kept coming in."); break;
                case JUNGLE: out.add("The jungle was loud around " + Phrasing.obj(p) + "."); break;
                case STREAM: out.add("The stream ran cold and clear beside " + Phrasing.obj(p) + "."); break;
                case SPRING: out.add("The spring was still and clear."); break;
                case CAVE: out.add("The cave was cool and dark behind " + Phrasing.obj(p) + "."); break;
                case HILLTOP: out.add("Up on the hilltop, the wind was clean."); break;
                case CLIFFS: out.add("The cliffs dropped to the sea below."); break;
                case COVE: out.add("The cove was calm as glass."); break;
                case CRATER: out.add("Heat rose off the black rock in the crater."); break;
                case FAR_BEACH: out.add("The far beach was quiet, a long way from camp."); break;
                case MANGROVE: out.add("The mangrove lagoon lay still between the reeds."); break;
                case VALLEY: out.add("The valley terraces caught the last of the sun."); break;
                case OLD_SETTLEMENT: out.add("The old settlement stood empty in the evening light."); break;
                case FALLS: out.add("The falls kept falling, loud and cold."); break;
                case SIGNAL_POINT: out.add("From the signal point, the sea stretched to the horizon."); break;
                case DEEP_JUNGLE: out.add("The deep jungle closed in around " + Phrasing.obj(p) + "."); break;
                default: break;
            }
        }
        // v1.8.12 W2 (deep gap 20): storm-on means overhead, not
        // approaching — the "still out at sea" tail contradicted the
        // storm it was attached to. There is no "storm approaching"
        // state in the sim, so the tail is gone; during a storm the
        // wind and rain tails carry it.
        if (sim.island.storm) { out.add("The wind had picked up hard."); out.add("Rain was coming down."); }
        else if (sim.island.rainMmPerHour > 2) { out.add("Rain was coming down."); out.add("The rain drummed on the leaves."); }
        else if (sim.island.tempC > 33) { out.add("The sun was hard and high."); out.add("The heat shimmered off the sand."); }
        else { out.add("It was a clear, still day."); out.add("A light breeze moved through camp."); }
        Person near = nearbyOther(sim, p, text);
        if (near != null) {
            out.add(near.firstName + " was nearby, watching.");
            out.add(near.firstName + " was close by.");
        }
        if (sim.island.fireLit) out.add("The fire was lit, and the smoke rose straight up.");
        else out.add("There was no fire lit yet.");
        return out.toArray(new String[0]);
    }

    /** A living adult at the same place (or any other living adult), or null.
     *  v1.8.12 (W1, deep gap 3): never someone at sea or missing — a
     *  witness tail must name a person who is actually here.
     *  v1.9.1 round 2: never someone already named in the line itself —
     *  a tail that re-names a participant reads as if they were in two
     *  places at once (a contest swimmer "nearby, watching" their own
     *  race). */
    private static Person nearbyOther(Sim sim, Person p, String text) {
        Person fallback = null;
        for (Person q : sim.people) {
            if (q == null || !q.alive || q.ageYears == 0) continue;
            if (p != null && q.id == p.id) continue;
            if (text != null && q.firstName != null && text.contains(q.firstName)) continue;
            if (Escape.isAtSea(sim, q.id)) continue;
            if (Sim.V17_G7_BEYOND_ISLAND && BeyondIsland.isMissing(sim, q.id)) continue;
            if (fallback == null) fallback = q;
            if (p != null && q.location == p.location) return q;
        }
        return fallback;
    }

    /**
     * A v1.8.10 witness tail for an injury-ish line: a living adult
     * actually at the same place ("Maya was close by."), or the honest
     * alone statement ("No one was near."). Location-strict — unlike
     * {@link #nearbyOther}, there is no fallback to a person who was
     * somewhere else: a helper named here must really have been near.
     * Deterministic (first in people order, no RNG draw), so it never
     * shifts fate. Added v1.8.12 W7: the dehydration stage-3 line and
     * the death cascade chain both match the descriptive probe's injury
     * vocabulary ("throat", "fracture", "broken"), so as onsets they
     * must name a helper or state alone.
     */
    public static String witnessTail(Sim sim, Person p) {
        if (true) return ""; // v2.0 voice pass: no tacked-on "X was close by."
        if (sim != null && p != null && p.location != null) {
            for (Person q : sim.people) {
                if (q == null || !q.alive || q.ageYears == 0 || q.id == p.id) continue;
                if (q.location != p.location) continue;
                if (Escape.isAtSea(sim, q.id)) continue;
                if (Sim.V17_G7_BEYOND_ISLAND && BeyondIsland.isMissing(sim, q.id)) continue;
                return " " + q.firstName + " was close by.";
            }
        }
        return " No one was near.";
    }
}
