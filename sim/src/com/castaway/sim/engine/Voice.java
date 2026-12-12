package com.castaway.sim.engine;

import java.util.regex.Pattern;

/**
 * v2.0 voice pass, step 7 (Pedro, 2026-12-09): people do not all talk
 * alike. Every spoken line is written once, plainly, and then said the
 * way this particular person would say it.
 *
 * <ul>
 *   <li>Older and bookish people (55+, or a clerk's or teacher's
 *       background) speak in full, careful sentences.</li>
 *   <li>Most adults use ordinary contractions.</li>
 *   <li>The young (under 26, and anyone raised on the island) are
 *       looser still.</li>
 * </ul>
 * Pure text, no RNG, no state.
 */
final class Voice {
    private Voice() {}

    static final int FORMAL = 0, PLAIN = 1, YOUNG = 2;

    static int styleOf(Person p) {
        if (p.motherId >= 0) return YOUNG;            // island-born
        if (p.ageYears < 26) return YOUNG;
        String bg = p.background == null ? "" : p.background.toLowerCase(java.util.Locale.US);
        if (p.ageYears >= 55 || bg.contains("accountant") || bg.contains("librarian")
                || bg.contains("professor") || bg.contains("missionary") || bg.contains("research")) return FORMAL;
        return PLAIN;
    }

    private static final String[][] CONTRACT = {
        {"\\bI am not\\b", "I'm not"}, {"\\bcannot\\b", "can't"}, {"\\bCannot\\b", "Can't"},
        {"\\bdo not\\b", "don't"}, {"\\bDo not\\b", "Don't"}, {"\\bdoes not\\b", "doesn't"},
        {"\\bdid not\\b", "didn't"}, {"\\bwill not\\b", "won't"}, {"\\bwould not\\b", "wouldn't"},
        {"\\bis not\\b", "isn't"}, {"\\bare not\\b", "aren't"}, {"\\bwas not\\b", "wasn't"},
        {"\\bhave not\\b", "haven't"}, {"\\bhas not\\b", "hasn't"}, {"\\bhad not\\b", "hadn't"},
        {"\\bcould not\\b", "couldn't"}, {"\\bshould not\\b", "shouldn't"},
        {"\\bI am\\b(?=\\s+\\w)(?!\\s+(is|was|and|or|but|than|where|when)\\b)", "I'm"}, {"\\bI will\\b(?=\\s+\\w)", "I'll"}, {"\\bI would\\b(?=\\s+\\w)", "I'd"},
        {"\\bI have\\b(?=\\s+(been|made|felt|seen|stopped|fed|already|forgotten|tried|asked|got|had|never|always|no idea)\\b)", "I've"},
        {"\\bIt is\\b(?=\\s+\\w)", "It's"}, {"\\bit is\\b(?=\\s+\\w)", "it's"},
        {"\\bThat is\\b(?=\\s+\\w)", "That's"}, {"\\bthat is\\b(?=\\s+\\w)", "that's"},
        {"\\bThere is\\b(?=\\s+\\w)", "There's"}, {"\\bthere is\\b(?=\\s+\\w)", "there's"},
        {"\\bYou are\\b(?=\\s+\\w)", "You're"}, {"\\byou are\\b(?=\\s+\\w)", "you're"},
        {"\\bWe are\\b(?=\\s+\\w)", "We're"}, {"\\bwe are\\b(?=\\s+\\w)", "we're"},
        {"\\bThey are\\b(?=\\s+\\w)", "They're"}, {"\\bLet us\\b", "Let's"},
        {"\\bWe will\\b(?=\\s+\\w)", "We'll"}, {"\\bwe will\\b(?=\\s+\\w)", "we'll"},
        {"\\bYou will\\b(?=\\s+\\w)", "You'll"}, {"\\bWhat is\\b(?=\\s+\\w)", "What's"},
        {"\\bWho is\\b(?=\\s+\\w)", "Who's"}, {"\\bHow is\\b(?=\\s+\\w)", "How's"},
    };
    private static final String[][] YOUNGER = {
        {"\\bI don't know\\b", "I dunno"}, {"\\bThank you\\b", "Thanks"}, {"\\bthank you\\b", "thanks"},
        {"^Yes\\b", "Yeah"}, {"\\bAll right\\b", "Okay"}, {"\\bgoing to\\b(?=\\s+\\w)", "gonna"},
        {"\\bNot yet\\.", "Nope, not yet."}, {"\\bI am all right\\b", "I'm okay"},
    };
    private static final Pattern[] CONTRACT_P = compile(CONTRACT), YOUNGER_P = compile(YOUNGER);

    private static Pattern[] compile(String[][] t) {
        Pattern[] p = new Pattern[t.length];
        for (int i = 0; i < t.length; i++) p[i] = Pattern.compile(t[i][0]);
        return p;
    }

    /** The line as this person would say it. */
    static String say(Person speaker, String line) {
        if (speaker == null || line == null) return line;
        if (styleOf(speaker) == FORMAL) return line;
        // Words someone else said, quoted inside this line, stay as they said them.
        if (line.indexOf('"') >= 0) {
            String[] parts = line.split("\"", -1);
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < parts.length; i++) {
                if (i > 0) sb.append('"');
                sb.append(i % 2 == 0 ? sayPlain(speaker, parts[i]) : parts[i]);
            }
            return sb.toString();
        }
        return sayPlain(speaker, line);
    }

    private static String sayPlain(Person speaker, String line) {
        int style = styleOf(speaker);
        String out = line;
        for (int i = 0; i < CONTRACT_P.length; i++) out = CONTRACT_P[i].matcher(out).replaceAll(CONTRACT[i][1]);
        if (style == YOUNG) {
            for (int i = 0; i < YOUNGER_P.length; i++) out = YOUNGER_P[i].matcher(out).replaceAll(YOUNGER[i][1]);
        }
        return out;
    }
}
