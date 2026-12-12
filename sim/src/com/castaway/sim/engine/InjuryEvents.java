package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.List;

/**
 * Dead condition types, given a way to happen (v1.5 H14). The enum
 * promised a world the engine did not deliver: FRACTURE, BURN and
 * ALLERGIC_REACTION were never created anywhere; SPRAIN, EXHAUSTION
 * and GRIEF as conditions were never created; DROWNING as a death cause
 * had no trigger; Sophie's EpiPen was a flag nobody read. (SUNBURN,
 * BLISTER and ILLNESS already had creation sites in Sim.hourly — this
 * class does not duplicate them.)
 *
 * <ul>
 *   <li>falls — exploring rough ground or a pig charge can sprain an
 *       ankle or break a shin;</li>
 *   <li>burns — making or tending the fire can burn a hand;</li>
 *   <li>allergic reaction — Sophie can be exposed handling shellfish
 *       while cooking or gathering; the EpiPen saves her, once, and
 *       then it is gone;</li>
 *   <li>drowning — rough water while fishing can sweep someone in; a
 *       nearby person can pull them out, and a strong swimmer can drag
 *       themself out — a weak one alone cannot;</li>
 *   <li>exhaustion — running on empty for too long becomes a condition,
 *       not just tiredness;</li>
 *   <li>grief — the living carry a death as a condition that fades over
 *       weeks, added from Sim.die and from a stillbirth.</li>
 * </ul>
 *
 * <p>Each type also gets its progress rule in Agent.progressConditions
 * (fractures knit only splinted, burns can infect when severe, an
 * allergic reaction without an EpiPen worsens fast, grief and
 * exhaustion fade with rest and time). All randomness flows through
 * {@code sim.rng}.
 *
 * <p>v1.8.10 descriptive events (Pedro, 2026-11-28, on Maya's broken
 * shin: "everything needs to be more descriptive. How did she break
 * it? Who helped her? What was she doing? She moved on too quick from
 * it as well."). Every major injury entry now carries the full story:
 * what the person was doing (threaded from the calling activity),
 * how it happened (varied causes), who helped (a REAL nearby alive
 * person, named — or an honest "no one was near"), and what happened
 * next. Injury lines use the person's own pronouns only
 * ({@link Phrasing#subj} and friends) — no "they/them/their" for the
 * subject anywhere in an injury line. And injuries linger:
 * {@link #maybeAftermath} logs follow-up lines on later days while a
 * fracture, sprain, burn or allergic reaction is still active, plus a
 * healed line when it resolves.
 *
 * <p>TEXT-STATE CONSISTENCY: an entry never claims care the condition
 * flags contradict. A fracture entry never says the leg was splinted
 * (only {@link WoundCare#resolveTendWound} sets {@code splinted}, at
 * the fibre cost, through the TEND_WOUND activity); a burn entry
 * never says the burn was treated (only the progress rule sets
 * {@code treated}, via the EpiPen). Helpers carry, support and stay
 * with the injured person — they do not splint or dress anything.
 * Aftermath lines are likewise derived only from persisted state:
 * condition type, severity, days since onset, and the care flags.
 * Aftermath lines never claim an activity the sim did not do (no
 * "spent the day resting", no "stayed in camp").
 */
public final class InjuryEvents {

    private InjuryEvents() {}

    // ------------------------------------------------------------ helpers

    /**
     * A living adult at the same place, awake, who could actually have
     * helped — picked at random — or null when nobody qualifies. The
     * caller must say so honestly when this is null ("no one was near
     * enough to hear"), never assert help that did not happen. Draws
     * on {@code sim.rng} only when at least one candidate exists.
     */
    public static Person pickNearbyHelper(Sim sim, Person p) {
        List<Person> cands = new ArrayList<>();
        for (Person q : sim.people) {
            if (q == null || !q.alive || q.id == p.id || Realism.small(q)) continue;
            if (q.location != p.location) continue;
            if (q.activity == Types.Activity.SLEEP) continue;
            cands.add(q);
        }
        if (cands.isEmpty()) return null;
        return cands.get(sim.rng.nextInt(cands.size()));
    }

    /** What the person was doing when the fall happened, from the
     *  activity that called {@link #maybeFall} (threaded in — the
     *  resolver runs after Agent cleared p.activity to IDLE). */
    private static String fallDoing(Types.Activity activity) {
        switch (activity) {
            case FORAGE: return "foraging for fruit in the jungle";
            case EXPLORE: return "exploring the rough ground beyond camp";
            case HUNT: return "chasing a wild pig through the jungle";
            default: return "out on the rough ground";
        }
    }

    /** What the person was doing when the burn happened, from the
     *  activity that called {@link #maybeBurn} (threaded in — see
     *  {@link #fallDoing}). */
    private static String burnDoing(Types.Activity activity) {
        switch (activity) {
            case MAKE_FIRE: return "working the bow drill to make a fire";
            case TEND_FIRE: return "tending the campfire";
            default: return "by the fire";
        }
    }

    /** Display name of the affected part, or "bone" when there is none. */
    private static String partName(BodyCondition c) {
        if (c == null || c.part == null) return "bone";
        return c.part.displayName;
    }

    /** A sprained foot reads as an ankle, not a foot. */
    private static String sprainPartName(BodyCondition c) {
        if (c != null && c.part == BodyPart.FOOT_LEFT) return "left ankle";
        if (c != null && c.part == BodyPart.FOOT_RIGHT) return "right ankle";
        return partName(c);
    }

    /** Display name of a part, or "bone" when there is none. */
    private static String partName(BodyPart part) {
        return part == null ? "bone" : part.displayName;
    }

    // v1.8.12 W3 (audit-1 gap 2): every injury is remembered — by the
    // victim AND by anyone who helped. The victim keeps a SURVIVAL (or
    // FEAR, when alone) memory of what happened to them and a
    // KINDNESS_RECEIVED memory of the helper; the helper keeps a
    // KINDNESS_GIVEN memory of helping. No RNG draw: memory recording
    // is deterministic, so the world RNG stream is untouched.
    private static void rememberInjury(Sim sim, Person p, Person helper,
                                       String injury, String helped) {
        long now = sim.elapsedMinutes;
        if (helper != null) {
            p.mind.rememberEvent(injury + " " + helper.firstName + " " + helped + ".",
                    Memory.SURVIVAL, 80, now, helper.id);
            p.mind.rememberEvent(helper.firstName + " helped me when I was hurt.",
                    Memory.KINDNESS_RECEIVED, 65, now, helper.id);
            helper.mind.rememberEvent("I helped " + p.firstName + " when "
                            + Phrasing.subj(p) + " was hurt.",
                    Memory.KINDNESS_GIVEN, 50, now, p.id);
        } else {
            p.mind.rememberEvent(injury + " No one was near to help.",
                    Memory.FEAR, 75, now);
        }
    }

    /** The helper does a real thing (audit-1 gap 4, behavioural half):
     *  when the helper can be interrupted — idle, or on a non-essential
     *  job — they drop it and sit with the injured person (COMFORT,
     *  target set, so resolveComfort runs, with its own kindness
     *  memories and affinity). A helper in the middle of essential work
     *  (eating, fishing, tending the fire) is not yanked away; the
     *  memory above still records that they helped. */
    private static void startHelperComfort(Sim sim, Person helper, Person victim) {
        if (helper == null || !helper.alive) return;
        if (helper.activity != Types.Activity.IDLE
                && !Types.isNonEssential(helper.activity)) return;
        helper.activity = Types.Activity.COMFORT;
        helper.activityMinutesLeft = 60;
        helper.activityElapsed = 0;
        helper.activityTargetId = victim.id;
        helper.activityDetail = "sits with " + victim.firstName + ".";
    }

    // ------------------------------------------------------------------ falls

    /** A fall while foraging, exploring or hunting: a sprain, or a broken shin.
     *  @param activity the activity that called this (FORAGE, EXPLORE or HUNT). */
    public static void maybeFall(Sim sim, Person p, Types.Activity activity) {
        long now = sim.elapsedMinutes;
        // v1.8.12 W3 (deep gap 11): someone already nursing a broken
        // leg moves carefully, so they fall half as often — and a fall
        // on a splinted break jars it instead of snapping it clean
        // through again. A full re-break every few weeks meant a shin
        // never knitted at all (probe (d): severity 7 -> 40 -> 44 in
        // successive falls); a jar is a setback of ~5 days, not a reset.
        BodyCondition existingFx = p.body.getCondition(Types.ConditionType.FRACTURE);
        if (!sim.rng.chance(existingFx != null ? 0.0005 : 0.001)) return; // v2.0 realism pass (Pedro 2026-12-09): was 0.01/0.02
        String doing = fallDoing(activity);
        Person helper = pickNearbyHelper(sim, p);
        String s = Phrasing.subj(p), cap = Phrasing.subjCap(p);
        String po = Phrasing.poss(p), o = Phrasing.obj(p);
        if (existingFx != null) {
            // The fall lands on the bad leg: the splint holds, but the
            // break takes a jar and the ankle twists under them.
            existingFx.severity = Math.min(100, existingFx.severity + 5);
            BodyPart foot = sim.rng.chance(0.5) ? BodyPart.FOOT_LEFT : BodyPart.FOOT_RIGHT;
            String ankle = foot == BodyPart.FOOT_LEFT ? "left ankle" : "right ankle";
            p.body.damagePart(foot, 10);
            p.body.addCondition(new BodyCondition(Types.ConditionType.SPRAIN, foot,
                    sim.rng.nextInt(20, 31), now, "twisted ankle falling on a bad leg"));
            List<String> lines = new ArrayList<>();
            if (helper != null) {
                String h = helper.firstName, hpo = Phrasing.poss(helper);
                lines.add(p.firstName + " was " + doing + " when " + s + " went down on the bad leg — the splint held, but the jar shot up through the break and " + po + " ankle turned under " + o + ". "
                        + h + " was near enough to hear it and helped " + o + " back to camp, slow, with " + po + " weight on " + hpo + " shoulder.");
                lines.add(p.firstName + " was " + doing + " when " + s + " slipped and landed on the splinted leg. It did not break again, but it hurt like it had, and " + po + " " + ankle + " twisted as " + s + " went down. "
                        + h + " stayed with " + o + " all the way back, one careful step at a time.");
            } else {
                lines.add(p.firstName + " was " + doing + " when " + s + " went down on the bad leg. The splint held, but the jar went straight through the break, and " + po + " " + ankle + " twisted under " + o + ". "
                        + cap + " sat a while where " + s + " had fallen, then made " + po + " own slow way back to camp.");
                lines.add(p.firstName + " was " + doing + " when " + s + " slipped and landed on the splinted leg. It held — but only just — and the ankle gave way underneath. Alone, " + s + " limped back, favouring both legs now.");
            }
            sim.log(now, EventLog.HEALTH, p.id, Maturity.var(sim, lines.toArray(new String[0])));
            rememberInjury(sim, p, helper,
                    "I fell again on my broken leg. The splint held, but it jarred the break.",
                    "helped me back to camp after I fell on the bad leg");
            startHelperComfort(sim, helper, p);
            return;
        }
        if (sim.rng.chance(0.935)) { // v2.0 realism pass (Pedro 2026-12-09): was 0.6 — 4 falls in 10 broke a shin
            BodyPart foot = sim.rng.chance(0.5) ? BodyPart.FOOT_LEFT : BodyPart.FOOT_RIGHT;
            String ankle = foot == BodyPart.FOOT_LEFT ? "left ankle" : "right ankle";
            p.body.damagePart(foot, 10);
            p.body.addCondition(new BodyCondition(Types.ConditionType.SPRAIN, foot,
                    sim.rng.nextInt(25, 41), now, "twisted ankle on rough ground"));
            List<String> lines = new ArrayList<>();
            if (helper != null) {
                String h = helper.firstName, hs = Phrasing.subj(helper), hpo = Phrasing.poss(helper);
                lines.add(p.firstName + " was " + doing + " when " + s + " tripped over a root hidden under the leaves and " + po + " ankle turned under " + o + " — a sprain. "
                        + h + " heard " + o + " cry out and came running, and helped " + o + " limp back to camp with " + po + " arm over " + hpo + " shoulder.");
                lines.add(p.firstName + " was " + doing + " when " + s + " stepped on a loose stone and " + po + " ankle gave way, a sprain. "
                        + h + " was close enough to see it happen, and walked " + o + " back to camp step by step, " + po + " weight on " + hpo + " shoulder.");
                lines.add(p.firstName + " was " + doing + " when the ground sloped away under " + o + " and " + s + " went down hard on " + po + " ankle, a sprain. "
                        + h + " found " + o + " where " + s + " had fallen and half-carried " + o + " back to camp.");
                lines.add(p.firstName + " was " + doing + " when " + s + " slipped on wet rock and twisted " + po + " ankle, a sprain. \"I'm fine,\" " + s + " said through gritted teeth, but " + h + " stayed with " + o + " all the way back to camp.");
            } else {
                lines.add(p.firstName + " was " + doing + " when " + s + " tripped over a root and " + po + " ankle turned under " + o + ", a sprain. "
                        + "No one was near enough to hear. " + cap + " got " + Phrasing.refl(p) + " back to camp alone, one slow hop at a time.");
                lines.add(p.firstName + " was " + doing + " when " + s + " slipped on wet rock and twisted " + po + " ankle, a sprain. "
                        + "Alone, with no one near enough to hear, " + s + " sat a while with " + po + " head in " + po + " hands, then limped back to camp on " + po + " own.");
                lines.add(p.firstName + " was " + doing + " when " + s + " stepped on a loose stone and " + po + " ankle gave way, a sprain. "
                        + cap + " was alone — nobody close enough to help — and " + s + " had to make " + po + " own slow way back to camp.");
            }
            sim.log(now, EventLog.HEALTH, p.id, Maturity.var(sim, lines.toArray(new String[0])));
            rememberInjury(sim, p, helper,
                    "I sprained my " + ankle + " on rough ground.",
                    "helped me limp back to camp");
            startHelperComfort(sim, helper, p);
        } else {
            BodyPart shin = sim.rng.chance(0.5) ? BodyPart.SHIN_LEFT : BodyPart.SHIN_RIGHT;
            String shinName = shin.displayName;
            p.body.damagePart(shin, 25);
            p.body.damagePart(BodyPart.BRAIN, 5); // the fall jars the head too
            p.body.addCondition(new BodyCondition(Types.ConditionType.FRACTURE, shin,
                    sim.rng.nextInt(35, 46), now, "shin broken in a fall"));
            List<String> lines = new ArrayList<>();
            if (helper != null) {
                String h = helper.firstName, hpo = Phrasing.poss(helper);
                lines.add(p.firstName + " was " + doing + " when " + s + " slipped on wet rock and came down hard and broke " + po + " " + shinName + ". "
                        + cap + " heard the crack before " + s + " felt the pain. " + h + " was near enough to hear " + o + " cry out, and carried " + o + " back to camp with " + po + " leg held still.");
                lines.add(p.firstName + " was " + doing + " when the ground gave way under " + o + " on the slope and " + s + " fell full-length onto the rocks and broke " + po + " " + shinName + ". "
                        + h + " ran over and, with " + po + " arm over " + hpo + " shoulder, helped " + o + " back to camp, keeping " + po + " broken leg off the ground.");
                lines.add(p.firstName + " was " + doing + " when " + s + " tripped over a root and fell hard, and " + po + " " + shinName + " broke under " + o + ". "
                        + h + " found " + o + " where " + s + " had fallen and half-carried " + o + " back to camp, talking to " + o + " the whole way to keep " + o + " calm.");
                lines.add(p.firstName + " was " + doing + " when a loose boulder shifted under " + po + " foot and " + s + " went down and broke " + po + " " + shinName + ". "
                        + h + " heard the fall and came running, and carried " + o + " back to camp.");
            } else {
                lines.add(p.firstName + " was " + doing + " when " + s + " slipped on wet rock and came down hard and broke " + po + " " + shinName + ". "
                        + cap + " heard the crack before " + s + " felt the pain. No one was near enough to hear. " + cap + " dragged " + Phrasing.refl(p) + " back to camp on " + po + " hands and knees, a little at a time.");
                lines.add(p.firstName + " was " + doing + " when the ground gave way under " + o + " on the slope and " + s + " fell and broke " + po + " " + shinName + ". "
                        + cap + " was alone, with nobody close enough to help, and " + s + " had to get " + Phrasing.refl(p) + " back to camp on " + po + " own.");
                lines.add(p.firstName + " was " + doing + " when " + s + " tripped and fell hard onto the rocks, and " + po + " " + shinName + " broke. "
                        + "Alone, with no one near enough to hear, " + s + " lay there a while, breathing through the pain, then crawled back toward camp.");
            }
            sim.log(now, EventLog.HEALTH, p.id, Maturity.var(sim, lines.toArray(new String[0])));
            rememberInjury(sim, p, helper,
                    "I broke my " + shinName + " in a fall.",
                    "carried me back to camp");
            startHelperComfort(sim, helper, p);
        }
    }

    /**
     * A pig charge that breaks a leg instead of bruising it. Called from
     * the hunt's charge branch: true when the charge was a fracture.
     */
    public static boolean pigChargeBreaksLeg(Sim sim) {
        return sim.rng.chance(0.005); // v2.0 realism pass (Pedro 2026-12-09): was 0.5
    }

    /** The log line for a leg broken by a pig charge (v1.8.10: cause,
     *  helper or honest alone, and what happened next — same story
     *  shape as {@link #maybeFall}). The fracture itself is created by
     *  the caller (Agent.resolveHunt); this only composes the line. */
    public static String pigChargeFractureLine(Sim sim, Person p) {
        String s = Phrasing.subj(p), cap = Phrasing.subjCap(p);
        String po = Phrasing.poss(p), o = Phrasing.obj(p);
        Person helper = pickNearbyHelper(sim, p);
        List<String> lines = new ArrayList<>();
        if (helper != null) {
            String h = helper.firstName, hpo = Phrasing.poss(helper);
            lines.add(p.firstName + " was chasing a wild pig through the jungle when it turned and charged, and its shoulder caught " + po + " left shin — " + s + " heard the crack. "
                    + h + " was close enough to hear the crash and came running, and helped " + o + " back to camp with " + po + " arm over " + hpo + " shoulder.");
            lines.add(p.firstName + " was chasing a wild pig through the jungle when it charged and knocked " + o + " flat and broke " + po + " left shin. "
                    + h + " was close by and heard the crash, and carried " + o + " back to camp with " + po + " leg held still.");
            lines.add(p.firstName + " was charged by a wild pig while hunting, and came back with a broken left shin. "
                    + h + " found " + o + " where the pig had left " + o + " and half-carried " + o + " back to camp.");
        } else {
            lines.add(p.firstName + " was chasing a wild pig through the jungle when it turned and charged, and its shoulder caught " + po + " left shin — " + s + " heard the crack. "
                    + "No one else was close by. " + cap + " had to drag " + Phrasing.refl(p) + " back to camp alone, gritting " + po + " teeth against every jolt.");
            lines.add(p.firstName + " was charged by a wild pig while hunting, and the charge broke " + po + " left shin. "
                    + cap + " was alone, with nobody close enough to help, and made " + po + " own slow way back to camp.");
        }
        String pigLine = Maturity.var(sim, lines.toArray(new String[0]));
        rememberInjury(sim, p, helper,
                "A wild pig charged me and broke my left shin.", "helped me back to camp");
        return pigLine;
    }

    /** The log line for a shin broken when the earth shakes (v1.8.10:
     *  same story shape as {@link #maybeFall}). The fracture itself is
     *  created by the caller (Macro.hurtPerson); this only composes
     *  the line. */
    public static String quakeFractureLine(Sim sim, Person p, BodyPart shin) {
        String s = Phrasing.subj(p), cap = Phrasing.subjCap(p);
        String po = Phrasing.poss(p), o = Phrasing.obj(p);
        String shinName = partName(shin);
        Person helper = pickNearbyHelper(sim, p);
        List<String> lines = new ArrayList<>();
        if (helper != null) {
            String h = helper.firstName;
            lines.add(p.firstName + " was thrown down in the quake and broke " + po + " " + shinName + ". " + cap + " could not stand on it. "
                    + h + " was close by and stayed with " + o + " until the shaking stopped, then helped " + o + " back to camp.");
            lines.add(p.firstName + " was thrown down in the quake and broke " + po + " " + shinName + ". "
                    + h + " was near enough to hear " + o + " cry out, and carried " + o + " back to camp with " + po + " leg held still.");
        } else {
            lines.add(p.firstName + " was thrown down in the quake and broke " + po + " " + shinName + ". " + cap + " could not stand on it. "
                    + "No one was close enough to help, and " + s + " lay there until the shaking stopped, then dragged " + Phrasing.refl(p) + " back toward camp.");
        }
        String quakeLine = Maturity.var(sim, lines.toArray(new String[0]));
        rememberInjury(sim, p, helper,
                "The quake threw me down and broke my " + shinName + ".", "helped me back to camp");
        return quakeLine;
    }

    /** The log line for a shin broken when the raft breaks up (v1.8.10:
     *  same story shape as {@link #maybeFall}). The fracture itself is
     *  created by the caller (Escape.returnFromSea); this only
     *  composes the line. */
    public static String wreckFractureLine(Sim sim, Person p, BodyPart shin) {
        String s = Phrasing.subj(p), cap = Phrasing.subjCap(p);
        String po = Phrasing.poss(p), o = Phrasing.obj(p);
        String shinName = partName(shin);
        Person helper = pickNearbyHelper(sim, p);
        List<String> lines = new ArrayList<>();
        if (helper != null) {
            String h = helper.firstName, hpo = Phrasing.poss(helper);
            lines.add(p.firstName + " came ashore from the wreck with a broken " + shinName + ". "
                    + h + " was waiting on the beach and helped " + o + " up the sand, " + po + " arm over " + hpo + " shoulder.");
            lines.add(p.firstName + " came ashore from the wreck with a broken " + shinName + ". "
                    + h + " was on the beach when the raft came in, and carried " + o + " up to camp with " + po + " leg held still.");
        } else {
            lines.add(p.firstName + " came ashore from the wreck with a broken " + shinName + ". "
                    + "No one was on the beach to meet " + o + ", and " + s + " crawled up the sand alone.");
        }
        String wreckLine = Maturity.var(sim, lines.toArray(new String[0]));
        rememberInjury(sim, p, helper,
                "I came ashore from the wreck with a broken " + shinName + ".", "helped me up the sand");
        return wreckLine;
    }

    /** The log line for being caught by the tsunami wave and thrown
     *  against the sand (v1.8.10: same story shape as {@link #maybeFall}).
     *  The bruise itself is created by the caller (Macro's tsunami);
     *  this only composes the line. The helper is a real nearby adult
     *  on the beach, picked by {@link #pickNearbyHelper}; when nobody
     *  qualifies the line says so honestly. */
    public static String surgeWaveLine(Sim sim, Person p) {
        String s = Phrasing.subj(p), cap = Phrasing.subjCap(p);
        String po = Phrasing.poss(p), o = Phrasing.obj(p);
        Person helper = pickNearbyHelper(sim, p);
        List<String> lines = new ArrayList<>();
        if (helper != null) {
            String h = helper.firstName;
            lines.add(p.firstName + " was caught by the wave and thrown against the sand, bruised and half-drowned. "
                    + h + " was close enough to grab " + po + " arm and drag " + o + " clear of the next wave, holding " + o + " until the water went back out.");
            lines.add(p.firstName + " was caught by the wave and thrown against the sand, bruised and half-drowned. "
                    + h + " saw " + o + " go down and pulled " + o + " up the beach, out of the water's reach.");
        } else {
            lines.add(p.firstName + " was caught by the wave and thrown against the sand, bruised and half-drowned. "
                    + "No one was close enough to reach " + o + " — " + s + " crawled clear of the water on " + po + " own, coughing up seawater.");
        }
        String surgeLine = Maturity.var(sim, lines.toArray(new String[0]));
        rememberInjury(sim, p, helper,
                "A wave caught me and threw me against the sand.", "dragged me clear of the water");
        return surgeLine;
    }

    /** The log line for being dragged under briefly in a shark attack
     *  (v1.8.10: same story shape as {@link #maybeFall}). The bite
     *  itself is created by the caller (OutsideWorld.sharkAttack);
     *  this only composes the follow-up line.
     *  @param rescuer the nearby person who grabbed them as they
     *  surfaced (OutsideWorld.bestRescuer), or null when nobody was
     *  close enough — the line then says they broke free on their own. */
    public static String sharkDragUnderLine(Sim sim, Person p, Person rescuer) {
        String s = Phrasing.subj(p), cap = Phrasing.subjCap(p);
        String po = Phrasing.poss(p), o = Phrasing.obj(p);
        List<String> lines = new ArrayList<>();
        if (rescuer != null) {
            String r = rescuer.firstName;
            lines.add(p.firstName + " went under for a moment before " + s + " broke free, and came up coughing seawater. "
                    + r + " was close enough to grab " + o + " as " + s + " surfaced and haul " + o + " onto the sand.");
            lines.add(p.firstName + " went under for a moment before " + s + " broke free, and came up coughing seawater. "
                    + r + " saw " + o + " go under and was in the water beside " + o + " before " + s + " came up, pulling " + o + " clear.");
        } else {
            lines.add(p.firstName + " went under for a moment before " + s + " broke free, and came up coughing seawater. "
                    + "No one was close enough to reach " + o + " — " + s + " got " + Phrasing.refl(p) + " to the sand on " + po + " own.");
        }
        String sharkLine = Maturity.var(sim, lines.toArray(new String[0]));
        rememberInjury(sim, p, rescuer,
                "A shark dragged me under.", "hauled me onto the sand");
        return sharkLine;
    }

    // ------------------------------------------------------------------ burns

    /** A burn from the fire while making or tending it.
     *  @param activity the activity that called this (MAKE_FIRE or TEND_FIRE). */
    public static void maybeBurn(Sim sim, Person p, Types.Activity activity) {
        long now = sim.elapsedMinutes;
        if (!sim.island.fireLit) return;
        if (!sim.rng.chance(0.004)) return; // v2.0 realism: was 0.015 = five burns a year each
        BodyPart hand = sim.rng.chance(0.5) ? BodyPart.HAND_LEFT : BodyPart.HAND_RIGHT;
        String handName = hand.displayName;
        p.body.damagePart(hand, 10);
        p.body.damagePart(BodyPart.SKIN, 5);
        // v1.8.12 W3 (research R6): a burn starts fairly clean (the fire
        // sterilises it) but exposed — cleanliness 0.6, a little load.
        BodyCondition burn = new BodyCondition(Types.ConditionType.BURN, hand,
                sim.rng.nextInt(15, 31), now, "burned on the fire");
        burn.cleanliness = 0.6;
        burn.infection = 0.05;
        p.body.addCondition(burn);
        String doing = burnDoing(activity);
        Person helper = pickNearbyHelper(sim, p);
        String s = Phrasing.subj(p), cap = Phrasing.subjCap(p);
        String po = Phrasing.poss(p), o = Phrasing.obj(p);
        List<String> lines = new ArrayList<>();
        if (helper != null) {
            String h = helper.firstName;
            lines.add(p.firstName + " was " + doing + " when an ember popped out of the fire and left a burn on " + po + " " + handName + ". "
                    + h + " was right there and pressed a cool wet leaf over the burn, holding it there until the sting eased.");
            lines.add(p.firstName + " was " + doing + " when the wind threw a tongue of flame across " + po + " " + handName + ", a burn. "
                    + "The skin blistered almost at once. " + h + " was right there and pressed a wet leaf to the burn and held it there while " + s + " caught " + po + " breath.");
            lines.add(p.firstName + " was " + doing + " when a spark caught " + po + " sleeve and the flames left a burn on " + po + " " + handName + ". "
                    + h + " beat the spark out and pressed a wet leaf over the burn.");
            lines.add(p.firstName + " was " + doing + " when " + s + " reached in too close to shift a burning log and the fire caught " + po + " " + handName + ", a burn. "
                    + h + " pulled " + o + " back from the flames and pressed a wet leaf to the burn.");
        } else {
            lines.add(p.firstName + " was " + doing + " when an ember popped out of the fire and left a burn on " + po + " " + handName + ". "
                    + "No one was close by. " + cap + " pressed a wet leaf to the burn " + Phrasing.refl(p) + " and held it there until the worst of the sting eased.");
            lines.add(p.firstName + " was " + doing + " when a spark caught " + po + " sleeve and the flames left a burn on " + po + " " + handName + ". "
                    + "Alone, with no one near to help, " + s + " beat the spark out with " + po + " other hand and pressed a wet leaf to the burn.");
            lines.add(p.firstName + " was " + doing + " when the wind threw a tongue of flame across " + po + " " + handName + ", a burn. "
                    + "The skin blistered almost at once, and there was no one near to help — " + s + " cooled the burn with a wet leaf and went back to the fire, shaking.");
        }
        sim.log(now, EventLog.HEALTH, p.id, Maturity.var(sim, lines.toArray(new String[0])));
        rememberInjury(sim, p, helper,
                "I burned my " + handName + " on the fire.",
                "pressed a wet leaf over the burn and stayed with me");
    }

    // ------------------------------------------------- shellfish / allergy

    /**
     * Gathering shellfish in the shallows while fishing: food for the
     * group, and the one place shellfish enters the stores.
     */
    public static void maybeShellfishGather(Sim sim, Person p, boolean fishingSucceeded) {
        long now = sim.elapsedMinutes;
        if (!fishingSucceeded) return;
        // v1.5 I1: shellfish gather at low tide, barely at high tide.
        if (!sim.rng.chance(0.15 * Tides.shellfishMultiplier(sim))) return;
        if (sim.island.resource(Types.Resource.SHELLFISH) <= 0) return;
        sim.island.addResource(Types.Resource.SHELLFISH, -1);
        sim.island.foodStores.add(new FoodItem(Types.FoodKind.SHELLFISH, 1, now + 1440));
        if (sim.rng.chance(0.3)) {
            sim.log(now, EventLog.FOOD, p.id, p.firstName + " gathered shellfish in the shallows.");
        }
    }

    /** Handling shellfish while cooking: Sophie's allergy can reach her. */
    public static void maybeShellfishExposure(Sim sim, Person p) {
        if (!p.shellfishAllergy) return;
        boolean shellfishInStore = false;
        for (FoodItem f : sim.island.foodStores) {
            if (f.kind == Types.FoodKind.SHELLFISH && f.meals > 0 && !f.isSpoiled(sim.elapsedMinutes)) {
                shellfishInStore = true;
                break;
            }
        }
        if (!shellfishInStore) return;
        // v1.5 integration: once the EpiPen is spent Sophie (and the camp)
        // knows shellfish can kill her, so she stays away from it — the
        // exposure chance drops to a rare accident (was a flat 4% per
        // cook session, which killed her on a second exposure within
        // days in several seeds).
        if (!sim.rng.chance(p.hasEpiPen ? 0.04 : 0.005)) return;
        startAllergicReaction(sim, p, "handled shellfish while cooking");
    }

    /** Gathering shellfish in the shallows can expose Sophie by contact. */
    public static void maybeShellfishContact(Sim sim, Person p) {
        if (!p.shellfishAllergy) return;
        // v1.5 integration: same learning as the cooking exposure — after
        // the EpiPen is spent she avoids the shallows' shellfish (0.5% ->
        // 0.1% per trip).
        if (!sim.rng.chance(p.hasEpiPen ? 0.005 : 0.001)) return;
        startAllergicReaction(sim, p, "picked up shellfish in the shallows");
    }

    /** Start an allergic reaction. The EpiPen is used by the progress
     *  rule on the first tick (see Agent) — it saves her once. */
    public static void startAllergicReaction(Sim sim, Person p, String cause) {
        long now = sim.elapsedMinutes;
        if (p.body.hasCondition(Types.ConditionType.ALLERGIC_REACTION)) return;
        p.body.addCondition(new BodyCondition(Types.ConditionType.ALLERGIC_REACTION, null, 25, now,
                "allergic reaction: " + cause));
        boolean cooking = cause != null && cause.contains("cooking");
        String doing = cooking ? "cooking over the fire" : "gathering shellfish in the shallows";
        String handling = cooking ? "handling" : "picking up";
        Person helper = pickNearbyHelper(sim, p);
        String s = Phrasing.subj(p), cap = Phrasing.subjCap(p);
        String po = Phrasing.poss(p), o = Phrasing.obj(p);
        // State-true EpiPen sentence: the pen is spent by the progress
        // rule on the next tick, so the entry may only say whether one
        // is still held — never that it was used (that line is logged
        // separately, when it happens).
        String epiPen = p.hasEpiPen
                ? " " + cap + " still had " + po + " EpiPen."
                : " " + cap + " had no EpiPen left — the only one was already spent.";
        List<String> lines = new ArrayList<>();
        if (helper != null) {
            String h = helper.firstName;
            lines.add(p.firstName + " was " + doing + " when " + po + " throat started to close — an allergic reaction to the shellfish " + s + " had been " + handling + ". "
                    + h + " stayed right with " + o + ", talking " + o + " through it while " + po + " breathing went ragged." + epiPen);
            lines.add(p.firstName + " grabbed at " + po + " throat while " + s + " was " + doing + ". Shellfish — an allergic reaction, and it was getting worse fast, hives breaking out across " + po + " arms. "
                    + h + " held " + o + " upright and would not leave " + po + " side." + epiPen);
            lines.add(p.firstName + " was " + doing + " when " + po + " throat started to close — an allergic reaction to the shellfish " + s + " had been " + handling + ". "
                    + h + " was close enough to see " + o + " clutch at " + po + " throat, and got " + o + " sitting down and sat with " + o + " while " + s + " fought for air." + epiPen);
        } else {
            lines.add(p.firstName + " was " + doing + " when " + po + " throat started to close — an allergic reaction to the shellfish " + s + " had been " + handling + ". "
                    + "No one was near, and " + s + " fought for air alone, " + po + " throat closing, hives breaking out across " + po + " arms." + epiPen);
            lines.add(p.firstName + " grabbed at " + po + " throat while " + s + " was " + doing + ". Shellfish — an allergic reaction, and it was getting worse fast. "
                    + "Alone, with no one near enough to hear, " + s + " sank down and fought for every breath." + epiPen);
        }
        sim.log(now, EventLog.HEALTH, p.id, Maturity.var(sim, lines.toArray(new String[0])));
        rememberInjury(sim, p, helper,
                "My throat started to close — an allergic reaction to shellfish.",
                "stayed with me while I fought for air");
    }

    // --------------------------------------------------------------- drowning

    /**
     * Rough water while fishing: a wave or a strong pull can sweep
     * someone in. A person nearby can pull them out; a strong person
     * alone can drag themself out; a weak person alone may not come
     * back. This is the DROWNING trigger.
     */
    public static void maybeDrowning(Sim sim, Person p) {
        long now = sim.elapsedMinutes;
        // v1.5 I6: a rough sea and a strong current sweep people in,
        // not just a storm.
        boolean rough = sim.island.storm || sim.island.rainMmPerHour > 2
                || Ocean.seaState(sim) >= 4;
        if (!rough) return;
        if (!sim.rng.chance(0.002)) return; // v2.0 realism: was 0.01 per rough-weather fishing session
        int nearby = sim.countAliveNear(p, Types.Place.BEACH);
        boolean strong = p.body.overallHealth() >= 60 && p.body.energy >= 30;
        String s = Phrasing.subj(p), cap = Phrasing.subjCap(p);
        String po = Phrasing.poss(p), o = Phrasing.obj(p);
        if (nearby > 1) {
            p.body.damagePart(BodyPart.LUNG_LEFT, 5);
            addExhaustion(sim, p, 20);
            Person rescuer = pickNearbyHelper(sim, p);
            List<String> lines = new ArrayList<>();
            if (rescuer != null) {
                String r = rescuer.firstName;
                lines.add(p.firstName + " was fishing in the shallows when a wave knocked " + o + " off " + po + " feet and dragged " + o + " under. "
                        + r + " grabbed " + po + " arm and hauled " + o + " out of the surf. " + cap + " came up coughing up seawater.");
                lines.add(p.firstName + " was fishing in the shallows when the current caught " + o + " and pulled " + o + " under. "
                        + r + " was close enough to reach " + o + ", and dragged " + o + " back to the sand, shaking and coughing.");
                lines.add(p.firstName + " went under in the rough water while " + s + " was fishing in the shallows. "
                        + r + " saw " + o + " go down and pulled " + o + " out by the arm, and " + s + " lay on the sand coughing up water.");
            } else {
                // Someone else is on the beach (nearby > 1) but nobody
                // awake and adult is close enough to reach in time —
                // say that honestly rather than naming a rescuer.
                lines.add(p.firstName + " was fishing in the shallows when a wave knocked " + o + " off " + po + " feet and dragged " + o + " under. "
                        + cap + " got back to the sand on " + po + " own, coughing up water, with no one close enough to reach " + o + " in time.");
            }
            sim.log(now, EventLog.HEALTH, p.id, Maturity.var(sim, lines.toArray(new String[0])));
            rememberInjury(sim, p, rescuer,
                    "A wave dragged me under while I was fishing.",
                    "hauled me out of the surf");
            startHelperComfort(sim, rescuer, p);
        } else if (strong) {
            p.body.damagePart(BodyPart.LUNG_LEFT, 8);
            addExhaustion(sim, p, 25);
            sim.log(now, EventLog.HEALTH, p.id,
                    p.firstName + " was fishing in the shallows when a wave swept " + o + " in, and " + s + " dragged " + Phrasing.refl(p) + " out alone, coughing up seawater.");
            rememberInjury(sim, p, null,
                    "A wave dragged me under while I was fishing. I dragged myself out alone.",
                    "");
        } else if (IllnessToll.roll(sim, p, now, 41) < 0.65) {
            // v2.0 realism: even weak and alone, most people swept off
            // their feet in the shallows get back to the sand.
            p.body.damagePart(BodyPart.LUNG_LEFT, 10);
            addExhaustion(sim, p, 35);
            sim.log(now, EventLog.HEALTH, p.id,
                    p.firstName + " was knocked down by a wave while fishing and only just got back to the sand, on hands and knees, too spent to stand.");
        } else {
            sim.die(p, Types.DeathCause.DROWNING,
                    "was swept into rough water alone and did not come back");
        }
    }

    // ----------------------------------------------------- exhaustion / grief

    /** Add exhaustion (or deepen it) — running on empty for too long. */
    public static void addExhaustion(Sim sim, Person p, double severity) {
        BodyCondition c = p.body.getCondition(Types.ConditionType.EXHAUSTION);
        if (c == null) {
            p.body.addCondition(new BodyCondition(Types.ConditionType.EXHAUSTION, null,
                    severity, sim.elapsedMinutes, "running on empty"));
        } else {
            c.severity = Math.min(100, c.severity + severity * 0.5);
        }
    }

    /** Is this person too exhausted to work? (Read by Agent.decide.) */
    public static boolean isExhausted(Person p) {
        BodyCondition c = p.body.getCondition(Types.ConditionType.EXHAUSTION);
        return c != null && c.severity >= 60;
    }

    /** The living carry a death as a GRIEF condition that fades over weeks. */
    public static void addGrief(Sim sim, Person mourner, double severity) {
        if (!mourner.alive || mourner.ageYears == 0) return;
        BodyCondition c = mourner.body.getCondition(Types.ConditionType.GRIEF);
        if (c == null) {
            mourner.body.addCondition(new BodyCondition(Types.ConditionType.GRIEF, null,
                    severity, sim.elapsedMinutes, "grieving"));
        } else {
            c.severity = Math.min(100, c.severity + severity * 0.5);
        }
    }

    // ------------------------------------------- aftermath + healed (v1.8.10)

    /** Markers that identify an aftermath line already logged today
     *  for a person (see {@link #alreadyLoggedAftermathToday}). Only
     *  aftermath vocabulary is listed — onset lines ("broke", "burned",
     *  "allergic") and healed lines ("has healed") are not, so a
     *  same-day onset or healing never blocks an aftermath line. The
     *  WoundCare splint line shares the word "splint" and can block one
     *  aftermath line on a splinting day; that is the safe direction
     *  (sparse, never duplicated). */
    private static final String[] AFTERMATH_MARKERS = {
        "ached", "swelling", "splint", "throbbed", "still raw", "peeling",
        "shaky", "rash", "tender", "knit", "steadier", "itched", "stung",
        "sore", "woke", "fading", "going down", "bindings", "sat with",
        "stayed close", "cool water", "wet leaf", "company"
    };

    /** Has an aftermath line already been logged for this person today?
     *  The log is the only record (no new persisted fields): the scan
     *  covers today's HEALTH entries only, and runs at most once a day
     *  per injured person (the slot gate in {@link #maybeAftermath}). */
    private static boolean alreadyLoggedAftermathToday(Sim sim, Person p, long now) {
        long dayStart = (now / Sim.DAY_MINUTES) * Sim.DAY_MINUTES;
        String lower;
        for (EventLog.Entry e : sim.log.entries()) {
            if (e.personId != p.id || !EventLog.HEALTH.equals(e.category)) continue;
            if (e.minute < dayStart || e.text == null) continue;
            lower = e.text.toLowerCase(java.util.Locale.US);
            for (String m : AFTERMATH_MARKERS) {
                if (lower.contains(m)) return true;
            }
        }
        return false;
    }

    /**
     * Linger: while a fracture, sprain, burn or allergic reaction is
     * still active, log a follow-up line on a later day — pain, care,
     * and recovery milestones, derived only from persisted state
     * (condition type, severity, days since onset, care flags).
     * Called from Agent.progressConditions once per minute per person.
     * At most one aftermath line per person per day: each person has
     * one fixed morning minute (9:00–11:00 AM, from the person id), a
     * single {@code sim.rng} roll there, and the today-scan above as
     * the backstop when two conditions share the slot. No new
     * persisted fields; no activity is ever claimed.
     */
    public static void maybeAftermath(Sim sim, Person p, BodyCondition c) {
        if (c.severity <= 0) return;
        long now = sim.elapsedMinutes;
        long dayNow = now / Sim.DAY_MINUTES;
        long dayOnset = c.onsetMinute / Sim.DAY_MINUTES;
        if (dayNow <= dayOnset) return;
        int minuteOfDay = (int) (now % Sim.DAY_MINUTES);
        int slot = 540 + (p.id * 53) % 120;
        if (minuteOfDay != slot) return;
        if (alreadyLoggedAftermathToday(sim, p, now)) return;
        if (!sim.rng.chance(0.6)) return;
        Person helper = pickNearbyHelper(sim, p);
        String s = Phrasing.subj(p), cap = Phrasing.subjCap(p);
        String po = Phrasing.poss(p), o = Phrasing.obj(p);
        List<String> lines = new ArrayList<>();
        switch (c.type) {
            case FRACTURE: {
                String part = partName(c);
                lines.add(p.firstName + "'s broken " + part + " ached again today, sharp whenever " + s + " moved it.");
                lines.add(p.firstName + " had slept badly — the broken " + part + " woke " + o + " in the night.");
                if (c.splinted) {
                    lines.add("The splint on " + p.firstName + "'s " + part + " held straight, but the skin beneath it itched where " + s + " could not reach it.");
                    lines.add("The swelling around " + p.firstName + "'s broken " + part + " had gone down a little, but the ache was still there.");
                    if (c.severity < 20) {
                        lines.add("The break in " + p.firstName + "'s " + part + " felt steadier than it had, the pain duller than in the first days.");
                    }
                } else {
                    lines.add(p.firstName + "'s broken " + part + " still had no splint on it, and the break ground against itself whenever " + s + " moved.");
                    lines.add("The break in " + p.firstName + "'s " + part + " was no better — without a splint it could not knit, and it ached with every move " + s + " made.");
                }
                if (helper != null) {
                    String h = helper.firstName;
                    lines.add(h + " sat with " + p.firstName + " a while and kept " + o + " company while the broken " + part + " throbbed.");
                    if (c.splinted) {
                        lines.add(h + " checked the bindings on " + p.firstName + "'s splint and tightened the bindings.");
                    }
                }
                break;
            }
            case SPRAIN: {
                String part = sprainPartName(c);
                lines.add(p.firstName + "'s sprained " + part + " was still swollen and tender to the touch.");
                lines.add(p.firstName + "'s " + part + " still hurt to put weight on, days after the fall.");
                lines.add(p.firstName + "'s " + part + " throbbed in the night and kept " + o + " awake.");
                if (c.severity < 20) {
                    lines.add("The swelling in " + p.firstName + "'s " + part + " was going down at last, though it still ached.");
                }
                if (helper != null) {
                    String h = helper.firstName;
                    lines.add(h + " brought " + p.firstName + " cool water for the swollen " + part + ".");
                    lines.add(h + " kept " + p.firstName + " company while " + po + " ankle throbbed.");
                }
                break;
            }
            case BURN: {
                String part = partName(c);
                lines.add(p.firstName + "'s burned " + part + " was still raw and blistered.");
                lines.add(p.firstName + "'s burn still stung whenever " + s + " brushed it against anything.");
                lines.add("The burn on " + p.firstName + "'s " + part + " itched as it healed, and " + s + " had to stop " + Phrasing.refl(p) + " scratching it.");
                if (c.severity < 12) {
                    lines.add("The skin on " + p.firstName + "'s " + part + " was peeling where the burn had been, pink and tender underneath.");
                }
                if (helper != null) {
                    lines.add(helper.firstName + " kept a cool wet leaf on " + p.firstName + "'s burn and changed it when it dried out.");
                }
                break;
            }
            case ALLERGIC_REACTION: {
                lines.add(p.firstName + "'s throat was still raw from the reaction, and " + po + " skin itched where the rash had been.");
                if (c.treated) {
                    lines.add("The EpiPen had done its work, but " + p.firstName + " was still shaky and weak after it.");
                } else {
                    lines.add(p.firstName + "'s breathing was still tight from the reaction, and " + s + " could not shake the fear of it coming back.");
                }
                if (c.severity < 15) {
                    lines.add("The rash from " + p.firstName + "'s allergic reaction was fading, though " + po + " throat was still sore.");
                }
                if (helper != null) {
                    lines.add(helper.firstName + " stayed close to " + p.firstName + " after the reaction, watching " + po + " breathing.");
                }
                break;
            }
            default:
                return;
        }
        if (!lines.isEmpty()) {
            sim.log(now, EventLog.HEALTH, p.id, Maturity.var(sim, lines.toArray(new String[0])));
        }
    }

    /** Log the healed line for a resolved injury condition (v1.8.10:
     *  the fracture line already existed in Agent.progressConditions;
     *  sprain, burn and allergic reaction resolved silently before).
     *  Call BEFORE removing the condition; the line is composed from
     *  the condition's own part and care flags. */
    public static void logHealed(Sim sim, Person p, BodyCondition c) {
        long now = sim.elapsedMinutes;
        String s = Phrasing.subj(p), cap = Phrasing.subjCap(p);
        String po = Phrasing.poss(p);
        // v1.8.12 W3 (deep gap 11): the healed line names how long it
        // took — a shin that knit in six weeks must not read like one
        // that healed overnight.
        long days = (now - c.onsetMinute) / Sim.DAY_MINUTES;
        String took = days <= 0 ? "It took less than a day."
                : days == 1 ? "It took a day."
                : "It took " + days + " days.";
        List<String> lines = new ArrayList<>();
        switch (c.type) {
            case FRACTURE: {
                String part = partName(c);
                lines.add(p.firstName + "'s broken " + part + " has healed. " + cap + " can put weight on it again.");
                lines.add("The break in " + p.firstName + "'s " + part + " has knit, and the pain is finally gone.");
                if (c.splinted) {
                    lines.add(p.firstName + "'s broken " + part + " has healed at last — the splint came off, and " + s + " walked on it without wincing.");
                }
                break;
            }
            case SPRAIN: {
                String part = sprainPartName(c);
                lines.add(p.firstName + "'s sprained " + part + " has healed.");
                lines.add("The swelling in " + p.firstName + "'s " + part + " is gone, and " + s + " can walk on it without limping.");
                break;
            }
            case BURN: {
                String part = partName(c);
                lines.add(p.firstName + "'s burn has healed, the skin pink and new underneath.");
                lines.add("The burn on " + p.firstName + "'s " + part + " has closed over at last.");
                break;
            }
            case ALLERGIC_REACTION: {
                lines.add(p.firstName + "'s allergic reaction has passed. " + po + " breathing is easy again, though " + s + " is still shaken by it.");
                lines.add("The reaction has passed, and " + p.firstName + " can breathe easy again.");
                break;
            }
            default:
                return;
        }
        if (!lines.isEmpty()) {
            List<String> withTime = new ArrayList<>();
            for (String line : lines) withTime.add(line + " " + took);
            sim.log(now, EventLog.HEALTH, p.id, Maturity.var(sim, withTime.toArray(new String[0])));
        }
    }
}
