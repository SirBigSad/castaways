package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Language drift (v1.6 generations).
 *
 * <p>The island starts out speaking the language the castaways arrived
 * with — modern English. It does not stay that way. Every
 * {@link #GENERATION_YEARS} years the speech of the young shifts a
 * little: vowels slide, consonants harden or soften, endings fall off,
 * new words are coined for things that matter now. The log itself stays
 * readable modern English — the drift is a thing the reader can SEE, not
 * a thing they have to decode:
 *
 * <ul>
 *   <li>a full word list per generation ({@link #wordsByGeneration}),
 *       so a person page can show which words someone actually uses;</li>
 *   <li>a log line whenever a new word enters use, and one when a
 *       generation's speech has visibly shifted, with an example;</li>
 *   <li>elders and the young can misunderstand each other: each person
 *       speaks the generation that was current when they were growing
 *       up ({@link #wordGeneration}), and
 *       {@link #comprehension(Sim, Person, Person)} falls 12 points per
 *       generation of gap (floor 0.40). A wide gap sometimes produces a
 *       real misunderstanding in the log and a point of affinity lost
 *       both ways — small, and only once a day at most.</li>
 * </ul>
 *
 * <p>New words enter on a schedule and on events: the ancestors and the
 * old ones once the first children are growing up; the crater when the
 * hilltop's old shape becomes a word; ashfall and the shaking ground
 * only after the island has actually shown them an eruption or a quake
 * (read off {@code sim.macro}'s counters, so a word never arrives for
 * something nobody has seen).
 *
 * <p>All randomness flows through {@code sim.generationsRng}. State persists through
 * {@link Generations}.
 */
public final class Lexicon {

    /** Years per lexicon generation — about one human generation. */
    public static final int GENERATION_YEARS = 20;
    /** Comprehension lost per generation of gap between two speakers. */
    public static final double COMPREHENSION_PER_GENERATION = 0.12;
    /** Worst comprehension — even strangers can mostly follow each other. */
    public static final double COMPREHENSION_FLOOR = 0.40;

    /** Concepts the island has words for, in order. Grows over time. */
    public static final String[] SEED_CONCEPTS = {
        "the island", "fire", "the sea", "the dead", "home", "water", "food",
        "the storm", "a child", "mother", "night", "the sun", "fish",
        "shelter", "rain", "the boat"
    };

    /** The words the castaways arrived with (generation 0). */
    public static final String[] SEED_WORDS = {
        "island", "fire", "sea", "dead", "home", "water", "food",
        "storm", "child", "mother", "night", "sun", "fish",
        "shelter", "rain", "boat"
    };

    /** A sound change: what it replaces, and what it becomes. Applied to
     *  the first occurrence in a word. */
    private static final String[][] SOUND_CHANGES = {
        {"a", "o"}, {"e", "i"}, {"o", "u"}, {"u", "a"}, {"i", "e"},
        {"t", "d"}, {"k", "g"}, {"p", "b"}, {"s", "sh"}, {"th", "t"}, {"f", "v"},
    };

    /** Words that enter use at a generation, in order. A null gate means
     *  "always"; otherwise the word waits until the island has shown the
     *  thing (eruption / quake counts on {@code sim.macro}). */
    private static final class NewWord {
        final int generation;
        final String concept;
        final String word;
        final String gate; // null, "eruption", "quake", "tsunami"
        NewWord(int g, String c, String w, String gate) {
            generation = g; concept = c; word = w; this.gate = gate;
        }
    }

    private static final NewWord[] NEW_WORDS = {
        new NewWord(1, "the ancestors", "ancestors", null),
        new NewWord(1, "the old ones", "elders", null),
        new NewWord(2, "the crater", "crater", null),
        new NewWord(2, "ashfall", "ashfall", "eruption"),
        new NewWord(2, "the shaking ground", "quake", "quake"),
        new NewWord(3, "the long night", "longnight", null),
        new NewWord(3, "the first ones", "firstones", null),
        new NewWord(4, "the great wave", "bigwave", "tsunami"),
        new NewWord(4, "the story", "tale", null),
    };

    // ------------------------------------------------------------ state

    /** Current lexicon generation (0 = the arrival speech). */
    int generation;
    /** Concepts, in order — the seed list plus every word that entered. */
    final List<String> concepts = new ArrayList<>();
    /** One full word list per generation, in concept order. */
    final List<List<String>> wordsByGeneration = new ArrayList<>();
    /** Which generation's words each person speaks, by person id.
     *  Absent = 0 (the arrival speech). */
    final Map<Integer, Integer> wordGeneration = new HashMap<>();
    /** Words whose form changed, summed over all generations. */
    public int wordsChanged;
    /** New words that entered use. */
    public int wordsAdded;
    /** Misunderstandings between elders and the young, logged so far. */
    public int misunderstandings;

    Lexicon() {
        for (String c : SEED_CONCEPTS) concepts.add(c);
        List<String> seed = new ArrayList<>();
        for (String w : SEED_WORDS) seed.add(w);
        wordsByGeneration.add(seed);
    }

    /** The lexicon generation the calendar says it is (day 1 is
     *  generation 0). */
    public static int currentGeneration(Sim sim) {
        return sim.dayNumber() / (GENERATION_YEARS * 365);
    }

    /** Daily: move the lexicon forward when a generation has turned, and
     *  let the old and the young misunderstand each other now and then.
     *  A language with no speakers does not drift. */
    static void daily(Sim sim) {
        Lexicon lex = sim.generations.lexicon;
        if (sim.aliveCount() == 0) return;
        int now = currentGeneration(sim);
        while (lex.generation < now) {
            lex.advanceGeneration(sim);
        }
        // One pair a day, at most: if their speech is two or more
        // generations apart, they sometimes talk past each other.
        List<Person> adults = new ArrayList<>();
        for (Person p : sim.people) {
            if (p.alive && Development.isAdult(p)) adults.add(p);
        }
        if (adults.size() < 2) return;
        Person a = adults.get(sim.generationsRng.nextInt(adults.size()));
        Person b = adults.get(sim.generationsRng.nextInt(adults.size()));
        if (a.id == b.id) return;
        int gap = Math.abs(lex.wordGenerationOf(a.id) - lex.wordGenerationOf(b.id));
        if (gap < 2) return;
        if (!sim.generationsRng.chance(0.35)) return;
        lex.misunderstandings++;
        a.changeAffinity(b.id, -1);
        b.changeAffinity(a.id, -1);
        String word = lex.exampleWord(a.id, b.id);
        sim.log(sim.elapsedMinutes, EventLog.SOCIAL, a.id,
                a.firstName + " said something to " + b.firstName + ", and " + b.firstName
                + " stared — the words were almost the same, but not quite."
                + (word.isEmpty() ? "" : " " + word));
    }

    /** One generation turns: every word may shift by sound change, and
     *  new words enter use. Logged, with an example, so the drift is
     *  visible in the log itself. */
    void advanceGeneration(Sim sim) {
        generation++;
        List<String> prev = wordsByGeneration.get(wordsByGeneration.size() - 1);
        List<String> next = new ArrayList<>(prev);
        int changed = 0;
        String example = "";
        for (int i = 0; i < next.size(); i++) {
            String before = next.get(i);
            String after = mutate(sim, before);
            if (!after.equals(before)) {
                next.set(i, after);
                changed++;
                if (example.isEmpty()) example = "'" + before + "' comes out as '" + after + "'";
            }
        }
        wordsChanged += changed;
        wordsByGeneration.add(next);
        // New words for this generation (and any gated word whose event
        // has finally happened).
        for (NewWord nw : NEW_WORDS) {
            if (nw.generation > generation) continue;
            if (concepts.contains(nw.concept)) continue;
            if (!gateOpen(sim, nw.gate)) continue;
            concepts.add(nw.concept);
            // Earlier generations never had the word; pad them with an
            // empty entry so every snapshot stays in concept order.
            for (List<String> list : wordsByGeneration) {
                if (list != next) list.add("");
            }
            next.add(nw.word);
            wordsAdded++;
            sim.log(sim.elapsedMinutes, EventLog.MILESTONE, -1,
                    "The young ones have a new word for " + nw.concept + ": they call it '" + nw.word + "'.");
        }
        sim.log(sim.elapsedMinutes, EventLog.MILESTONE, -1,
                "The children's speech has drifted again. The old words sound different in their mouths"
                + (example.isEmpty() ? "." : " — " + example + "."));
    }

    /** True when a gated word's event has happened on this island. */
    private static boolean gateOpen(Sim sim, String gate) {
        if (gate == null) return true;
        switch (gate) {
            case "eruption": return sim.macro.eruptionCount > 0;
            case "quake": return sim.macro.quakeCount > 0;
            case "tsunami": return sim.macro.tsunamiCount > 0;
            default: return true;
        }
    }

    /** One sound change, maybe two, applied to a word. */
    static String mutate(Sim sim, String word) {
        if (!sim.generationsRng.chance(0.55)) return word;
        String out = applyChange(sim, word);
        if (sim.generationsRng.chance(0.25)) out = applyChange(sim, out);
        return out;
    }

    private static String applyChange(Sim sim, String word) {
        // Only changes that actually apply to this word are offered, so
        // a "sound change" always changes the sound — the old version
        // picked a change at random and silently did nothing when the
        // word did not contain it, which left words like "fire"
        // untouched for a century.
        List<String[]> options = new ArrayList<>();
        for (String[] change : SOUND_CHANGES) {
            if (word.indexOf(change[0]) >= 0) options.add(change);
        }
        boolean canDrop = word.length() > 3 && isVowel(word.charAt(word.length() - 1));
        boolean canGrow = word.length() < 8;
        int total = options.size() + (canDrop ? 1 : 0) + (canGrow ? 1 : 0);
        if (total == 0) return word;
        int pick = sim.generationsRng.nextInt(total);
        if (pick < options.size()) {
            String[] change = options.get(pick);
            int at = word.indexOf(change[0]);
            return word.substring(0, at) + change[1] + word.substring(at + change[0].length());
        }
        if (canDrop && pick == options.size()) {
            return word.substring(0, word.length() - 1);
        }
        return word + (sim.generationsRng.chance(0.5) ? "a" : "n");
    }

    private static boolean isVowel(char c) {
        return c == 'a' || c == 'e' || c == 'i' || c == 'o' || c == 'u';
    }

    // ------------------------------------------------------------ queries

    /** Which generation's words this person speaks (0 = arrival speech). */
    public int wordGenerationOf(int personId) {
        return wordGeneration.getOrDefault(personId, 0);
    }

    /** Set the generation a newborn grows up speaking: the current one. */
    static void setWordGeneration(Sim sim, Person baby) {
        sim.generations.lexicon.wordGeneration.put(baby.id, sim.generations.lexicon.generation);
    }

    /** How well these two understand each other, 0.40..1.00. */
    public static double comprehension(Sim sim, Person a, Person b) {
        int gap = Math.abs(sim.generations.lexicon.wordGenerationOf(a.id)
                - sim.generations.lexicon.wordGenerationOf(b.id));
        return Math.max(COMPREHENSION_FLOOR, 1.0 - COMPREHENSION_PER_GENERATION * gap);
    }

    /** The words this person uses, as "concept: word" lines, for the
     *  person page. */
    public static List<String> wordsUsedBy(Sim sim, Person p) {
        Lexicon lex = sim.generations.lexicon;
        int gen = Math.min(lex.wordGenerationOf(p.id), lex.wordsByGeneration.size() - 1);
        List<String> words = lex.wordsByGeneration.get(gen);
        List<String> out = new ArrayList<>();
        for (int i = 0; i < lex.concepts.size() && i < words.size(); i++) {
            if (words.get(i) == null || words.get(i).isEmpty()) continue;
            out.add(lex.concepts.get(i) + ": '" + words.get(i) + "'");
        }
        return out;
    }

    /** Current lexicon generation (0 = the arrival speech). Public for
     *  the wiki UI; the engine itself reads the field directly. */
    public int generation() { return generation; }

    /** The word for a concept in a given generation ("" if it did not
     *  exist yet). */
    public String wordFor(int generationIndex, String concept) {
        int ci = concepts.indexOf(concept);
        if (ci < 0) return "";
        int gi = Math.min(generationIndex, wordsByGeneration.size() - 1);
        List<String> words = wordsByGeneration.get(gi);
        if (ci >= words.size()) return "";
        String w = words.get(ci);
        return w == null ? "" : w;
    }

    /** One example of a word the two speakers say differently, for a
     *  misunderstanding line ("" when they happen to agree on the
     *  sampled word). */
    private String exampleWord(int aId, int bId) {
        int ga = Math.min(wordGenerationOf(aId), wordsByGeneration.size() - 1);
        int gb = Math.min(wordGenerationOf(bId), wordsByGeneration.size() - 1);
        if (ga == gb) return "";
        List<String> wa = wordsByGeneration.get(ga);
        List<String> wb = wordsByGeneration.get(gb);
        for (int i = 0; i < Math.min(wa.size(), wb.size()); i++) {
            if (!wa.get(i).equals(wb.get(i)) && !wa.get(i).isEmpty() && !wb.get(i).isEmpty()) {
                return "One says '" + wa.get(i) + "', the other '" + wb.get(i) + "'.";
            }
        }
        return "";
    }

    /** One line for the front page: how the speech stands. */
    public static String summary(Sim sim) {
        Lexicon lex = sim.generations.lexicon;
        if (lex.generation == 0) return "Everyone still speaks the language they arrived with.";
        String fire = lex.wordFor(lex.generation, "fire");
        return "The young speak differently now — generation " + (lex.generation + 1)
                + " of island speech. They call fire '" + fire + "'.";
    }

    // ------------------------------------------------------------ persistence

    Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        m.put("generation", generation);
        m.put("concepts", new ArrayList<>(concepts));
        List<Object> gens = new ArrayList<>();
        for (List<String> list : wordsByGeneration) gens.add(new ArrayList<>(list));
        m.put("wordsByGeneration", gens);
        Map<String, Object> wg = new HashMap<>();
        for (Map.Entry<Integer, Integer> e : wordGeneration.entrySet()) wg.put(String.valueOf(e.getKey()), e.getValue());
        m.put("wordGeneration", wg);
        m.put("wordsChanged", wordsChanged);
        m.put("wordsAdded", wordsAdded);
        m.put("misunderstandings", misunderstandings);
        return m;
    }

    void fromJson(Map<String, Object> m) {
        generation = Json.integer(m, "generation", 0);
        concepts.clear();
        for (Object o : Json.list(m, "concepts")) {
            if (o instanceof String) concepts.add((String) o);
        }
        if (concepts.isEmpty()) {
            for (String c : SEED_CONCEPTS) concepts.add(c);
        }
        wordsByGeneration.clear();
        for (Object o : Json.list(m, "wordsByGeneration")) {
            if (o instanceof List) {
                List<String> list = new ArrayList<>();
                for (Object w : (List<Object>) o) list.add(w instanceof String ? (String) w : "");
                wordsByGeneration.add(list);
            }
        }
        if (wordsByGeneration.isEmpty()) {
            List<String> seed = new ArrayList<>();
            for (String w : SEED_WORDS) seed.add(w);
            wordsByGeneration.add(seed);
        }
        wordGeneration.clear();
        for (Map.Entry<String, Object> e : Json.obj(m, "wordGeneration").entrySet()) {
            try { wordGeneration.put(Integer.parseInt(e.getKey()), ((Number) e.getValue()).intValue()); }
            catch (Exception ignored) {}
        }
        wordsChanged = Json.integer(m, "wordsChanged", 0);
        wordsAdded = Json.integer(m, "wordsAdded", 0);
        misunderstandings = Json.integer(m, "misunderstandings", 0);
    }
}
