package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * One inner conflict: two competing drives inside a single person.
 *
 * <p>v1.4 inner conflict. A conflict has two pulls (A and B) and a
 * {@code lean} from -100 (pulled fully toward A) through 0 (torn) to +100
 * (pulled fully toward B). Events move the lean; the lean visibly drives
 * later decisions through {@link #pullAWeight()} /
 * {@link #pullBWeight()} / {@link #decisionModifier(String)} — the
 * integration agent reads those in decide(). {@code tension} (0..100)
 * tracks how live the conflict is; when it crosses 70 it flares, and the
 * flare is logged in the person's own words so the reader sees the
 * argument happening inside them.
 *
 * <p>Every cast member is seeded with 1–2 named conflicts in
 * {@link #seededConflicts(Person)} (Frank wants to provide but his knees
 * fail him; Rosa wants to be strong for her kids back home while nicotine
 * withdrawal frays her; Hannah wants to protect her baby and also wants
 * to stop being treated as fragile). Island-born babies get none.
 */
public final class Conflict {
    /** Stable key, e.g. "frank-provide". */
    public final String id;
    /** Plain name for the person page, e.g. "Providing vs. his knees". */
    public final String name;
    /** First pull, phrased "to ..." — what they want. */
    public final String pullA;
    /** Second pull, phrased as the counter-voice. */
    public final String pullB;
    /** -100 = fully toward pull A, 0 = torn, +100 = fully toward pull B. */
    public double lean;
    /** 0..100: how live and wearing this conflict is right now. */
    public double tension;
    /** Sim minute of the last flare (1-day cooldown between flares). */
    public long lastFlareMinute = -100000;
    /** How many times this conflict has flared. */
    public int flareCount;
    /** Sim minute of the last event that touched this conflict. */
    public long lastEventMinute = -100000;

    /** Tension at or above which a nudge flares into a logged moment. */
    public static final double FLARE_TENSION = 70;
    /** Minutes between flares of the same conflict. */
    public static final long FLARE_COOLDOWN = Sim.DAY_MINUTES;

    public Conflict(String id, String name, String pullA, String pullB, double lean) {
        this.id = id;
        this.name = name;
        this.pullA = pullA;
        this.pullB = pullB;
        this.lean = clampLean(lean);
        this.tension = 25; // a live question from day one, not yet raw
    }

    static double clampLean(double v) {
        return v < -100 ? -100 : (v > 100 ? 100 : v);
    }

    /** Weight 0..1 of pull A in the person's next choice (0.5 = torn). */
    public double pullAWeight() {
        return Mind.clamp(0.5 - lean / 200.0);
    }

    /** Weight 0..1 of pull B in the person's next choice (0.5 = torn). */
    public double pullBWeight() {
        return Mind.clamp(0.5 + lean / 200.0);
    }

    /** Modifier in -0.5..+0.5 for a decision keyed to one pull:
     *  pass "A" for a choice that serves pull A, "B" for pull B. The
     *  integration agent adds this to the decision's probability. */
    public double decisionModifier(String pull) {
        if ("A".equals(pull)) return pullAWeight() - 0.5;
        if ("B".equals(pull)) return pullBWeight() - 0.5;
        return 0;
    }

    /** Which pull is winning right now: "A", "B", or "torn". */
    public String dominant() {
        if (lean <= -15) return "A";
        if (lean >= 15) return "B";
        return "torn";
    }

    /**
     * Move the lean by {@code delta} (positive = toward pull B). Raises
     * tension in proportion. Returns true if this nudge flared the
     * conflict (tension crossed {@link #FLARE_TENSION} after the
     * cooldown) — the caller logs the flare.
     */
    public boolean nudge(double delta, long minute) {
        lean = clampLean(lean + delta);
        tension = Mind.clamp(tension + Math.abs(delta) * 0.4);
        lastEventMinute = minute;
        if (tension >= FLARE_TENSION && minute - lastFlareMinute >= FLARE_COOLDOWN) {
            lastFlareMinute = minute;
            flareCount++;
            return true;
        }
        return false;
    }

    /** Apply a named event ("failed-physical-work", "craving",
     *  "treated-as-fragile", ...). Each conflict knows which events pull
     *  it which way; unknown events leave the lean alone. Fraught
     *  events still raise tension a little. Returns true on a flare. */
    public boolean applyEvent(String event, long minute) {
        lastEventMinute = minute;
        double d = deltaFor(id, event);
        if (d != 0) return nudge(d, minute);
        if ("argument".equals(event) || "fight".equals(event)
                || "craving".equals(event) || "night-fear".equals(event)) {
            tension = Mind.clamp(tension + 6);
        }
        return false;
    }

    /** Lean delta for one conflict + one event. Positive = toward pull B. */
    static double deltaFor(String conflictId, String event) {
        switch (conflictId) {
            case "frank-provide":
                switch (event) {
                    case "failed-physical-work": return 22;
                    case "physical-work-done": return -14;
                    case "helped-someone": return -10;
                    case "was-helped": return 8;
                    case "counted-supplies": return -6;
                    default: return 0;
                }
            case "frank-control":
                switch (event) {
                    case "failure": return 15;
                    case "success": return -10;
                    case "was-helped": return 10;
                    case "counted-supplies": return -8;
                    default: return 0;
                }
            case "maya-grown":
                switch (event) {
                    case "was-helped": return 12;
                    case "helped-someone": return -12;
                    case "praised": return -8;
                    case "ignored": return 10;
                    default: return 0;
                }
            case "maya-tough":
                switch (event) {
                    case "comforted-someone": return -8;
                    case "was-comforted": return 10;
                    case "night-fear": return 12;
                    case "argument": return 8;
                    default: return 0;
                }
            case "hannah-protect":
                switch (event) {
                    case "treated-as-fragile": return 18;
                    case "protected-baby": return -12;
                    case "trusted-with-work": return -10;
                    case "helped-someone": return -6;
                    default: return 0;
                }
            case "hannah-care":
                switch (event) {
                    case "helped-someone": return -8;
                    case "was-helped": return 8;
                    case "rested": return -10;
                    case "physical-work-done": return 6;
                    default: return 0;
                }
            case "kevin-strong":
                switch (event) {
                    case "asthma-scare": return 25;
                    case "physical-work-done": return -10;
                    case "was-helped": return 10;
                    case "helped-someone": return -8;
                    default: return 0;
                }
            case "kevin-learn":
                switch (event) {
                    case "success": return -10;
                    case "failure": return 12;
                    case "taught-someone": return -8;
                    default: return 0;
                }
            case "rosa-strong":
                switch (event) {
                    case "craving": return 20;
                    case "smoked": return -15;
                    case "helped-someone": return -8;
                    case "thought-of-kids": return -8;
                    default: return 0;
                }
            case "rosa-self":
                switch (event) {
                    case "helped-someone": return -6;
                    case "was-comforted": return 10;
                    case "rested": return -12;
                    case "argument": return 8;
                    default: return 0;
                }
            case "daniel-think":
                switch (event) {
                    case "success": return -8;
                    case "failure": return 10;
                    case "physical-work-done": return -12;
                    default: return 0;
                }
            case "daniel-lead":
                switch (event) {
                    case "praised": return -10;
                    case "argument": return 12;
                    case "taught-someone": return -8;
                    case "ignored": return 10;
                    default: return 0;
                }
            case "grace-books":
                switch (event) {
                    case "success": return -10;
                    case "failure": return 12;
                    case "taught-someone": return -8;
                    default: return 0;
                }
            case "grace-elder":
                switch (event) {
                    case "was-helped": return 12;
                    case "helped-someone": return -10;
                    case "night-fear": return 8;
                    default: return 0;
                }
            case "tyler-act":
                switch (event) {
                    case "physical-work-done": return -12;
                    case "waited": return 12;
                    case "success": return -8;
                    case "failure": return 10;
                    default: return 0;
                }
            case "tyler-prove":
                switch (event) {
                    case "praised": return -12;
                    case "helped-someone": return -8;
                    case "ignored": return 10;
                    case "failure": return 8;
                    default: return 0;
                }
            case "marcus-temper":
                switch (event) {
                    case "argument": return 18;
                    case "fight": return 25;
                    case "apologized": return -15;
                    case "comforted-someone": return -10;
                    default: return 0;
                }
            case "marcus-carry":
                switch (event) {
                    case "was-helped": return 15;
                    case "helped-someone": return -8;
                    case "physical-work-done": return -6;
                    case "failure": return 12;
                    default: return 0;
                }
            case "sophie-see":
                switch (event) {
                    case "night-fear": return 10;
                    case "helped-someone": return -8;
                    case "success": return -6;
                    default: return 0;
                }
            case "sophie-beauty":
                switch (event) {
                    case "success": return -8;
                    case "helped-someone": return -6;
                    case "failure": return 10;
                    case "night-fear": return 8;
                    default: return 0;
                }
            default: return 0;
        }
    }

    /** Plain-language line for the log / person page, showing the
     *  argument inside the person and which voice is winning.
     *  Deterministic: the person page renders this on every view,
     *  so it must not draw RNG or vary between renders. */
    /** "wants to do A, but B" reads wrong when B is itself a want ("to ask for help"). */
    private String but() {
        return pullB.startsWith("to ") ? ", and just as much " : ", but ";
    }

    public String describe(Person p) {
        StringBuilder sb = new StringBuilder();
        sb.append(p.firstName).append(" wants ").append(pullA)
                .append(but()).append(pullB).append(".");
        if (lean <= -40) sb.append(" Right now the first voice is winning.");
        else if (lean >= 40) sb.append(" Right now the second voice is winning.");
        else sb.append(" Neither voice is winning yet.");
        if (tension >= FLARE_TENSION) sb.append(" It is wearing on ").append(Phrasing.obj(p)).append(".");
        return sb.toString();
    }

    /** Logged form of {@link #describe(Person)}: the same pulls and
     *  live state, in one of five phrasings rotating through pickLog
     *  (7-day base retirement). v1.8.12 W8 (uniqueness TIER 1): the
     *  single fixed form repeated ~10x/30d per conflict on every
     *  flare; the winning-voice and wearing clauses stay
     *  deterministic from the live state, so the line always says
     *  what is actually true. */
    public String describeLog(Sim sim, Person p) {
        String win;
        if (lean <= -40) win = "Right now the first voice is winning.";
        else if (lean >= 40) win = "Right now the second voice is winning.";
        else win = "Neither voice is winning yet.";
        String wear = tension >= FLARE_TENSION
                ? " It is wearing on " + Phrasing.obj(p) + "." : "";
        // v2.0 voice pass: no "two voices" bookkeeping in the log — say the
        // want plainly and let what the person does show the rest.
        return Phrasing.pickLogOrNull(sim,
                p.firstName + " wants " + pullA + but() + pullB + "." + wear,
                p.firstName + " is torn: " + pullA + ", or " + pullB + "." + wear);
    }

    /** The seeded conflicts for one cast member (by person id). Babies
     *  and unknown ids get none. */
    public static List<Conflict> seededConflicts(Person p) {
        List<Conflict> out = new ArrayList<>();
        switch (p.id) {
            case 0: // Frank Delgado, 63
                out.add(new Conflict("frank-provide", "Providing vs. his knees",
                        "to provide for the camp", "his knees won't let him", -10));
                out.add(new Conflict("frank-control", "Counting vs. letting go",
                        "to keep count of everything", "he can't control any of this", -20));
                break;
            case 1: // Maya Thompson, 19
                out.add(new Conflict("maya-grown", "Grown-up vs. looked-after",
                        "to prove she can handle this", "to let someone take care of her for once", -15));
                out.add(new Conflict("maya-tough", "Tough vs. scared",
                        "to act tough so nobody worries", "to let herself be scared", -25));
                break;
            case 2: // Hannah Brooks, 29
                out.add(new Conflict("hannah-protect", "Protecting vs. being handled",
                        "to protect her baby at all costs", "to stop being treated as fragile", 5));
                out.add(new Conflict("hannah-care", "Everyone else vs. the baby",
                        "to look after everyone else", "to save her strength for the baby", -10));
                break;
            case 3: // Kevin Osei, 34
                out.add(new Conflict("kevin-strong", "Pushing through vs. his lungs",
                        "to push through like nothing's wrong", "to admit he needs help breathing", -20));
                out.add(new Conflict("kevin-learn", "What he knows vs. starting over",
                        "to trust what he already knows", "to learn everything from scratch", 10));
                break;
            case 4: // Rosa Jimenez, 45
                out.add(new Conflict("rosa-strong", "Strong for home vs. the craving",
                        "to stay strong for her kids back home", "to give in to the craving", -15));
                out.add(new Conflict("rosa-self", "Everyone else vs. herself",
                        "to put everyone else first", "to let herself rest", -20));
                break;
            case 5: // Daniel Park, 27
                out.add(new Conflict("daniel-think", "Thinking vs. doing",
                        "to figure it out in his head first", "to just try it with his hands", -10));
                out.add(new Conflict("daniel-lead", "Stepping up vs. staying quiet",
                        "to step up and organise", "to stay quiet and avoid being wrong", 15));
                break;
            case 6: // Grace Whitfield, 58
                out.add(new Conflict("grace-books", "The books vs. her hands",
                        "to trust what the books said", "to trust what her hands are learning", -5));
                out.add(new Conflict("grace-elder", "Leaned-on vs. failing",
                        "to be the one others lean on", "to admit her eyes and age are failing her", -15));
                break;
            case 7: // Tyler Nguyen, 23
                out.add(new Conflict("tyler-act", "Acting now vs. waiting",
                        "to do something, anything, now", "to learn to wait and watch", -25));
                out.add(new Conflict("tyler-prove", "Proving vs. belonging",
                        "to prove he's not a failure", "to let himself belong here", -10));
                break;
            case 8: // Marcus Webb, 38
                out.add(new Conflict("marcus-temper", "The anger vs. the group",
                        "to let the anger out", "to hold it together for the group", 5));
                out.add(new Conflict("marcus-carry", "Carrying it all vs. asking",
                        "to carry everything himself", "to ask for help before he breaks", -20));
                break;
            case 9: // Sophie Laurent, 31
                out.add(new Conflict("sophie-see", "Seeing vs. looking away",
                        "to see everything and miss nothing", "to look away from what hurts", -15));
                out.add(new Conflict("sophie-beauty", "Beauty vs. survival",
                        "to keep seeing beauty in this place", "to focus only on staying alive", -5));
                break;
            default:
                break;
        }
        return out;
    }

    // ------------------------------------------------------------- persistence

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        m.put("id", id);
        m.put("name", name);
        m.put("pullA", pullA);
        m.put("pullB", pullB);
        m.put("lean", lean);
        m.put("tension", tension);
        m.put("lastFlareMinute", lastFlareMinute);
        m.put("flareCount", flareCount);
        m.put("lastEventMinute", lastEventMinute);
        return m;
    }

    public static Conflict fromJson(Map<String, Object> m) {
        Conflict c = new Conflict(
                Json.str(m, "id", "?"), Json.str(m, "name", "?"),
                Json.str(m, "pullA", ""), Json.str(m, "pullB", ""),
                Json.num(m, "lean", 0));
        c.tension = Json.num(m, "tension", 25);
        c.lastFlareMinute = Json.lng(m, "lastFlareMinute", -100000);
        c.flareCount = Json.integer(m, "flareCount", 0);
        c.lastEventMinute = Json.lng(m, "lastEventMinute", -100000);
        return c;
    }
}
