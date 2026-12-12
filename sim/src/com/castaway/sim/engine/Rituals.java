package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * v1.8.12 W6 (research R10, BOUNDED): ritual, grief, and meaning as
 * systems, not flavour. A death triggers a burial/remembering choice
 * the group must make (or fail to): a cairn, a name spoken at the
 * fire, or keeping a possession. Completing it reduces the survivors'
 * stress over days and creates a shared memory; skipping it leaves
 * unresolved grief that resurfaces — on the anniversary, and at the
 * empty place by the fire.
 *
 * <p>The group also invents non-survival rituals — a game, a song, a
 * lesson, a toast — that measurably restore hope and routine when
 * performed. Each kind is invented once (a first), then the camp
 * returns to it as a ritual: repetition is the point, and is marked
 * as ritual in the line.
 *
 * <p>Called from {@code Sim.die} (onDeath) and {@code Sim.daily()}
 * (tickDaily). The remembering choice is deterministic from state:
 * fire lit → the name at the fire; otherwise a cairn — unless the
 * closest living mourner is strongly family-minded, in which case a
 * possession is kept. Skipped only when the camp is too broken to
 * mark the passing (mean will to live below 35) or nobody is left.
 * Persisted under the "rituals" key on Sim.
 */
public final class Rituals {

    /** Remembering kinds. */
    public static final String CAIRN = "cairn";
    public static final String FIRE_NAME = "fire-name";
    public static final String POSSESSION = "possession";

    /** Remembering chosen per dead person id (kind). */
    public final Map<Integer, String> remembranceByDeadId = new HashMap<>();
    /** Dead person ids whose passing was never marked. */
    public final Set<Integer> unresolvedDeadIds = new HashSet<>();
    /** Invented ritual kinds already invented ("game", "song", "lesson", "toast"). */
    public final List<String> inventedKinds = new ArrayList<>();
    /** Sim minute the last invented ritual happened (-1 = never). */
    public long lastInventedMinute = -1;
    /** Sim minute the last anniversary/empty-place resurfacing was logged. */
    public long lastResurfaceMinute = -1;

    /** Mean will to live below which the camp cannot mark a death. */
    private static final double TOO_BROKEN_WILL = 35;
    /** Routine at which the camp starts inventing rituals. */
    private static final double INVENT_AT_ROUTINE = 55;
    /** Mean hope below which an invented ritual is wanted. */
    private static final double INVENT_BELOW_HOPE = 60;
    /** Minimum days between invented rituals. */
    private static final int INVENT_COOLDOWN_DAYS = 14;

    /** A death: choose how the camp remembers them, or fail to.
     *  State only plus one log line; the burial itself is Maturity's. */
    public void onDeath(Sim sim, Person dead) {
        if (sim == null || dead == null) return;
        List<Person> alive = sim.alivePeople();
        if (alive.isEmpty()) {
            unresolvedDeadIds.add(dead.id);
            return;
        }
        double willSum = 0;
        for (Person p : alive) willSum += p.mind.willToLive;
        double meanWill = willSum / alive.size();
        if (meanWill < TOO_BROKEN_WILL) {
            // Too broken to mark it: the grief stays unresolved.
            unresolvedDeadIds.add(dead.id);
            for (Person q : alive) {
                q.mind.grief = Mind.clamp(q.mind.grief + 5);
                q.mind.remember("Nobody had the strength to mark " + dead.firstName + "'s passing.");
            }
            sim.log(sim.elapsedMinutes, EventLog.SOCIAL, dead.id,
                    "Nobody had the strength to mark " + dead.firstName + "'s passing properly. "
                    + dead.firstName + " was laid to rest in silence.");
            return;
        }
        // The remembering choice.
        Person closest = null;
        double bestAff = -1000;
        for (Person p : alive) {
            double aff = p.affinityTo(dead.id);
            if (p.partnerId == dead.id || p.babyId == dead.id || dead.motherId == p.id) aff = 100;
            if (closest == null || aff > bestAff) {
                closest = p;
                bestAff = aff;
            }
        }
        String kind;
        if (closest != null && closest.mind.personality.family >= 70) {
            kind = POSSESSION;
        } else if (sim.island.fireLit) {
            kind = FIRE_NAME;
        } else {
            kind = CAIRN;
        }
        remembranceByDeadId.put(dead.id, kind);
        for (Person q : alive) {
            // Completing the remembering eases the load, over days
            // (here: a real cut now; the daily stress decay does the rest).
            q.mind.stressLoad = Mind.clamp(q.mind.stressLoad - 8);
            q.mind.rememberEvent("We remembered " + dead.firstName + " " + rememberWords(kind) + ".",
                    Memory.LOSS, 50, sim.elapsedMinutes, dead.id);
        }
        sim.log(sim.elapsedMinutes, EventLog.SOCIAL, dead.id, rememberLine(sim, dead, kind, closest));
    }

    private static String rememberWords(String kind) {
        switch (kind) {
            case FIRE_NAME: return "by speaking the name at the fire";
            case POSSESSION: return "by keeping something of theirs close";
            default: return "with a cairn of stones";
        }
    }

    private static String rememberLine(Sim sim, Person dead, String kind, Person closest) {
        switch (kind) {
            case FIRE_NAME:
                return Phrasing.pickLog(sim,
                        "At the fire that night, " + dead.firstName + "'s name was spoken out loud, "
                        + "so the camp would remember it.",
                        dead.firstName + "'s name was said at the fire, one by one, "
                        + "until everyone had said it.",
                        "By the fire, " + dead.firstName + "'s name was spoken, and the camp kept it.");
            case POSSESSION: {
                String keeper = closest == null ? "One of them" : closest.firstName;
                return Phrasing.pickLog(sim,
                        keeper + " kept something of " + dead.firstName + "'s — a shirt, a shell — "
                        + "and carries it still.",
                        keeper + " took " + dead.firstName + "'s things into keeping, "
                        + "so nothing of " + Phrasing.obj(dead) + " would be lost.",
                        "Something of " + dead.firstName + "'s was kept — " + keeper
                        + " holds it now, and will not let it go.");
            }
            default:
                return Phrasing.pickLog(sim,
                        "A cairn of stones rises for " + dead.firstName + ", above the high-tide line.",
                        "A cairn of stones marks where " + dead.firstName + " lies now.",
                        "Stones were piled for " + dead.firstName + ", one each, until the cairn stood.");
        }
    }

    /** One day passes: anniversaries resurface unresolved grief, the
     *  empty place is noticed, and the camp may invent a ritual.
     *  Called from {@code Sim.daily()}. Camp-level lines use
     *  personId -1 (never a sleep violation); the anniversary line
     *  names the closest living mourner only if they are awake. */
    public void tickDaily(Sim sim) {
        if (sim == null) return;
        long now = sim.elapsedMinutes;
        // Anniversaries: a year to the day since an unmarked death.
        for (int deadId : new ArrayList<>(unresolvedDeadIds)) {
            Person dead = sim.getPerson(deadId);
            if (dead == null || dead.deathMinute < 0) continue;
            long daysSince = (now - dead.deathMinute) / Sim.DAY_MINUTES;
            if (daysSince > 0 && daysSince % 365 == 0) {
                Person closest = closestLiving(sim, dead);
                if (closest != null) {
                    closest.mind.grief = Mind.clamp(closest.mind.grief + 5);
                    closest.mind.stressLoad = Mind.clamp(closest.mind.stressLoad + 5);
                    closest.mind.remember("A year since " + dead.firstName + " died, and we never marked it properly.");
                }
                if (closest != null && closest.activity != Types.Activity.SLEEP) {
                    sim.log(now, EventLog.SOCIAL, closest.id,
                            "A year since " + dead.firstName + " died, and " + closest.firstName
                            + " still thinks about the day nobody marked it.");
                } else {
                    sim.log(now, EventLog.SOCIAL, -1,
                            "A year since " + dead.firstName + " died, unmarked, and the camp feels it again.");
                }
                lastResurfaceMinute = now;
            }
        }
        // The empty place: while any grief is unresolved, the camp
        // sometimes notices the absence at the fire. Rare, and only
        // when the fire is lit (the place is a place BY the fire).
        if (!unresolvedDeadIds.isEmpty() && sim.island.fireLit
                && now - lastResurfaceMinute >= Sim.DAY_MINUTES
                && sim.rng.chance(0.05)) {
            int deadId = unresolvedDeadIds.iterator().next();
            Person dead = sim.getPerson(deadId);
            if (dead != null) {
                sim.log(now, EventLog.SOCIAL, -1,
                        "Someone left " + dead.firstName + "'s place by the fire empty again. "
                        + "Nobody said anything about it.");
                lastResurfaceMinute = now;
            }
        }
        // Invented rituals: a camp with a rhythm and low hope invents
        // something of its own — a game, a song, a lesson, a toast.
        if (sim.routine != null && sim.routine.routineStrength >= INVENT_AT_ROUTINE
                && now - lastInventedMinute >= (long) INVENT_COOLDOWN_DAYS * Sim.DAY_MINUTES) {
            double hopeSum = 0;
            int alive = 0;
            for (Person p : sim.people) {
                if (!p.alive || Realism.small(p)) continue;
                hopeSum += p.mind.hope;
                alive++;
            }
            if (alive > 0 && hopeSum / alive < INVENT_BELOW_HOPE) {
                inventRitual(sim);
            }
        }
    }

    private static Person closestLiving(Sim sim, Person dead) {
        Person best = null;
        double bestAff = -1000;
        for (Person p : sim.people) {
            if (!p.alive || Realism.small(p) || p.id == dead.id) continue;
            double aff = p.affinityTo(dead.id);
            if (p.partnerId == dead.id || p.babyId == dead.id || dead.motherId == p.id) aff = 100;
            if (best == null || aff > bestAff) {
                best = p;
                bestAff = aff;
            }
        }
        return best;
    }

    /** Invent one ritual the camp has not invented before; once all
     *  four exist, return to the first as a repeated ritual — the
     *  repetition is the point, and the line says so. */
    private void inventRitual(Sim sim) {
        String[] kinds = {"game", "song", "lesson", "toast"};
        String kind = null;
        for (String k : kinds) {
            if (!inventedKinds.contains(k)) {
                kind = k;
                break;
            }
        }
        boolean repeat = false;
        if (kind == null) {
            kind = kinds[0];
            repeat = true;
        } else {
            inventedKinds.add(kind);
        }
        lastInventedMinute = sim.elapsedMinutes;
        for (Person p : sim.people) {
            if (!p.alive || Realism.small(p)) continue;
            p.mind.hope = Mind.clamp(p.mind.hope + 2);
        }
        sim.routine.routineStrength = Mind.clamp(sim.routine.routineStrength + 4);
        String line;
        switch (kind) {
            case "song":
                line = repeat
                        ? "They sang the song again tonight, the one they made up weeks ago. It is theirs now."
                        : "Someone started a song tonight — made up on the spot, about the island, about all of them. The others joined in.";
                break;
            case "lesson":
                line = repeat
                        ? "The evening lesson happened again — someone teaching the rest what they know, as they always do now."
                        : "Tonight someone taught the others something — a knot, a word, a way of doing it — and it became an evening lesson.";
                break;
            case "toast":
                line = repeat
                        ? "They raised the toast again, to the ones who are gone and the ones still here. It is a ritual now."
                        : "Tonight they raised a toast — water in coconut shells — to the ones still here, and to getting through another day.";
                break;
            default: // game
                line = repeat
                        ? "They played the game again after dark, the one with the stones and the rules nobody wrote down. It is theirs now."
                        : "Tonight they invented a game — stones, and rules made up as they went — and played it until the fire burned low.";
                break;
        }
        // Told the morning after, it happened last night.
        int hr = sim.hourOfDay();
        if (hr >= 4 && hr < 17) {
            line = line.replace("Tonight ", "Last night ").replace(" tonight", " last night")
                    .replace("happened again —", "happened again last night —").replace("again after dark", "again last night");
        }
        sim.log(sim.elapsedMinutes, EventLog.SOCIAL, -1, line);
    }

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        Map<String, Object> rem = new HashMap<>();
        for (Map.Entry<Integer, String> e : remembranceByDeadId.entrySet()) {
            rem.put(String.valueOf(e.getKey()), e.getValue());
        }
        m.put("rem", rem);
        List<Object> un = new ArrayList<>();
        for (int id : unresolvedDeadIds) un.add(id);
        m.put("unres", un);
        m.put("inv", new ArrayList<>(inventedKinds));
        m.put("lastInv", lastInventedMinute);
        m.put("lastRes", lastResurfaceMinute);
        return m;
    }

    public void fromJson(Map<String, Object> m) {
        if (m == null || m.isEmpty()) return;
        remembranceByDeadId.clear();
        for (Map.Entry<String, Object> e : Json.obj(m, "rem").entrySet()) {
            try {
                remembranceByDeadId.put(Integer.parseInt(e.getKey()), String.valueOf(e.getValue()));
            } catch (NumberFormatException ignored) {
            }
        }
        unresolvedDeadIds.clear();
        for (Object o : Json.list(m, "unres")) {
            if (o instanceof Number) unresolvedDeadIds.add(((Number) o).intValue());
        }
        inventedKinds.clear();
        for (Object o : Json.list(m, "inv")) {
            if (o instanceof String) inventedKinds.add((String) o);
        }
        lastInventedMinute = Json.lng(m, "lastInv", -1);
        lastResurfaceMinute = Json.lng(m, "lastRes", -1);
    }
}
