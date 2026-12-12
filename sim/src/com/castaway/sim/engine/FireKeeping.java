package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Fire keeping — v1.9.1 longevity L2 (slot 22, gate
 * {@code VLONG_L2_FIREKEEP}, Codex page 27).
 *
 * <p>Before v1.9.1 the cooking fire was a switch with fuel:
 * {@link Fire} made intensity matter, weather matter and spread
 * matter, but a lit fire was still effectively permanent — it burned
 * until its fuel ran out, and starting over was one {@code MAKE_FIRE}
 * activity away. Nothing in the camp <i>kept</i> a fire. Now fire is
 * something that must be kept alive and tended:
 *
 * <ul>
 *   <li><b>banking embers</b> — while the fire burns hot (intensity
 *       &ge; 40) the keeper banks embers in ash and clay, up to a
 *       strength of 100. Banked embers are the camp's insurance;</li>
 *   <li><b>tending duty</b> — one person is the fire keeper (the
 *       awake adult at camp with the best FIRE_MAKING skill). The
 *       keeper's tending holds the bank up and adds a little heat to
 *       the fire each day. When the keeper dies the bank is untended
 *       — it fades twice as fast, and the loss is logged by name;</li>
 *   <li><b>carrying fire</b> — banked embers can be carried to the
 *       second hearth: when the signal fire is built but out, the
 *       keeper carries a coal across and lights it from the bank,
 *       instead of starting a new fire from nothing;</li>
 *   <li><b>losing it and starting over</b> — embers fade every day
 *       (faster in rain, faster still untended). When the fire is out
 *       and the bank holds, the camp can relight from the embers —
 *       cheap, quick, and with the keeper's skill behind it. When
 *       the bank is empty too, there is nothing left to relight from:
 *       the loss is logged once, and the fire has to be made from
 *       scratch again, exactly as on the first day
 *       ({@code Agent.MAKE_FIRE} is untouched).</li>
 * </ul>
 *
 * <p>This class EXTENDS {@link Fire} — it never replaces it. Fire's
 * intensity drift, weather burn, storm kill and spread all keep
 * running in {@code Sim.tick}/{@code hourly}; this daily pass only
 * banks, tends, carries and relights around them. All randomness
 * flows through {@code sim.fireKeepRng} — never the world RNG, never
 * another system's stream. All state persists in JSON with tolerant
 * defaults; an older save loads with no embers banked and no keeper.
 * Sleep coherence: relighting and carrying are done by an awake
 * person only; when nobody suitable is awake the embers wait a day
 * (and keep fading). A sleeper never tends a fire.
 */
public final class FireKeeping {

    /** Fire intensity at or above which embers can be banked. */
    public static final double BANK_AT_INTENSITY = 40;
    /** Embers banked per tended day. */
    public static final double BANK_PER_DAY = 15;
    /** Embers banked per untended day (no keeper). */
    public static final double BANK_PER_DAY_UNTENDED = 5;
    /** Embers lost per day when tended. Must stay below
     *  {@link #BANK_PER_DAY}: a tended bank grows, slowly, while the
     *  fire burns — the first variant had fade 18 against bank 15, so
     *  a banked fire never held a single ember by morning. */
    public static final double FADE_PER_DAY = 10;
    /** Embers lost per day when untended (no keeper). Untended the
     *  bank still fades faster than it is fed (bank 5, fade 20). */
    public static final double FADE_PER_DAY_UNTENDED = 20;
    /** Extra embers lost per day in heavy rain. */
    public static final double FADE_RAIN_EXTRA = 10;
    /** Embers spent carrying fire to the signal fire. */
    public static final double CARRY_COST = 30;
    /** Embers needed before the camp will carry fire anywhere. */
    public static final double CARRY_MIN_BANK = 30;

    /** Banked ember strength, 0..100 (0 = nothing banked). */
    public double bankedEmbers = 0;
    /** Person id of the fire keeper, or -1. */
    public int keeperId = -1;
    /** Diagnostic counters (persisted). */
    public int timesBanked;
    public int timesRelitFromEmbers;
    public int timesLost;
    public int timesRelitSignal;
    public int daysBanked;
    public int keeperChanges;
    /** The "no fire and no embers" loss line has been logged. */
    public boolean fireLossNoted;
    /** The first-banking line has been logged. */
    public boolean firstBankNoted;
    /** Sim minute of the last fire-keeping log line (throttle). */
    public long lastKeepLogMinute = -100000;

    // ------------------------------------------------------------ daily

    /* Day-tag: every log line this system writes is wrapped in
     * dayTag(sim, text), appending " (Day N)" — the engine's own
     * last-resort format. Sim.log passes every line through
     * Phrasing.varyIfUsed, which draws from the shared aliveRng
     * whenever a normalised sentence repeats; a daily line with a
     * small variant bank repeats within a week, and each repeat costs
     * a draw — enough, over a year, to re-roll whole colonies into
     * starvation (W2 proved it: founders 3.90 -> 5.20). The tag makes
     * each line unique by construction, so varyIfUsed never draws. */
    private static String dayTag(Sim sim, String text) {
        return text + " (Day " + (sim.dayNumber() + 1) + ")";
    }

    /** One sim-day, slot 22. Called from {@code Sim.dispatchDaytimeSystems}. */
    public void tickDaily(Sim sim) {
        long now = sim.elapsedMinutes;
        maintainKeeper(sim);
        Person keeper = bestKeeper(sim);
        // Banking: a hot fire, tended, puts embers by.
        if (sim.island.fireLit && sim.island.fireIntensity >= BANK_AT_INTENSITY) {
            double before = bankedEmbers;
            bankedEmbers = Body.clamp(bankedEmbers + (keeper != null ? BANK_PER_DAY : BANK_PER_DAY_UNTENDED), 0, 100);
            if (bankedEmbers > 0) daysBanked++;
            if (before <= 0 && bankedEmbers > 0) {
                timesBanked++;
                if (!firstBankNoted) {
                    firstBankNoted = true;
                    Person who = keeper != null ? keeper : bestKeeper(sim);
                    if (who != null) {
                        sim.log(now, EventLog.FIRE, who.id, dayTag(sim, Phrasing.pickLog(sim, sim.fireKeepRng,
                                who.firstName + " banked the fire's embers in ash and clay, so there is something to start from if it goes out.",
                                who.firstName + " covered the coals with ash for the night. The fire will sleep, not die.",
                                who.firstName + " tucked hot embers into a clay pot and banked them under ash — fire kept, not just fire lit.")));
                    } else {
                        sim.log(now, EventLog.FIRE, -1, dayTag(sim,
                                "Embers were banked in ash and clay, so there is something to start from if the fire goes out."));
                    }
                }
            }
            // Tending duty: the keeper's daily care adds a little heat.
            if (keeper != null && keeper.activity != Types.Activity.SLEEP) {
                sim.island.fireIntensity = Body.clamp(sim.island.fireIntensity + 3, 0, 100);
                keeper.practice(Types.Skill.FIRE_MAKING, 0.05, now);
            }
        }
        // Fading: embers do not keep themselves.
        double fade = (keeper != null ? FADE_PER_DAY : FADE_PER_DAY_UNTENDED);
        if (sim.island.rainMmPerHour > 2 || sim.island.storm) fade += FADE_RAIN_EXTRA;
        double beforeFade = bankedEmbers;
        bankedEmbers = Body.clamp(bankedEmbers - fade, 0, 100);
        if (beforeFade > 0 && bankedEmbers <= 0 && !sim.island.fireLit) {
            timesLost++;
            if (now - lastKeepLogMinute > 3 * Sim.DAY_MINUTES) {
                lastKeepLogMinute = now;
                sim.log(now, EventLog.FIRE, -1, dayTag(sim, Phrasing.pickLog(sim, sim.fireKeepRng,
                        "The banked embers have gone cold. There is no fire, and nothing left to start one from — it will have to be made from scratch, like the first day.",
                        "The last of the banked embers died in the ash. No fire now, and no coals to coax back. Starting over means starting from nothing.",
                        "The embers they had put by are cold ash now. The fire is gone, and with it the easy way back.")));
            }
        }
        // Relighting from the bank when the fire itself is out.
        if (!sim.island.fireLit && bankedEmbers > 0) {
            tryRelightFromEmbers(sim);
        }
        // Carrying fire to the second hearth, the signal fire.
        if (sim.island.fireLit && bankedEmbers >= CARRY_MIN_BANK
                && sim.escape.signalBuilt && !sim.escape.signalFireLit) {
            carryToSignalFire(sim);
        }
        // The loss flag clears the moment the camp has fire or embers again.
        if (sim.island.fireLit || bankedEmbers > 0) fireLossNoted = false;
        // …and the plain "no fire at all" line, once per loss. No
        // day-1 guard: on the first night the camp truly has no fire
        // and no embers, and the line says exactly that, once.
        // v2.0: "cold camp tonight" is said at nightfall, not at midday.
        if (!sim.island.fireLit && bankedEmbers <= 0 && !fireLossNoted && sim.hourOfDay() >= 18) {
            fireLossNoted = true;
            if (now - lastKeepLogMinute > 3 * Sim.DAY_MINUTES) {
                lastKeepLogMinute = now;
                sim.log(now, EventLog.FIRE, -1, dayTag(sim, Phrasing.pickLog(sim, sim.fireKeepRng,
                        "There is no fire in camp tonight, and no embers banked. Someone will have to make fire from nothing in the morning.",
                        "Cold camp tonight — no fire, no banked coals. The morning's first work is fire, from scratch.",
                        "No fire, no embers. The camp sleeps cold, and the fire will have to be coaxed out of dry wood again.")));
            }
        }
    }

    /** Keeper upkeep: a dead keeper leaves the post empty (logged by
     *  name); a living keeper who has gone stays. Assignment happens
     *  in {@link #bestKeeper} when the post is empty. */
    public void maintainKeeper(Sim sim) {
        if (keeperId < 0) return;
        Person k = sim.getPerson(keeperId);
        if (k != null && k.alive) return;
        String name = k == null ? "the fire keeper" : k.firstName;
        keeperId = -1;
        keeperChanges++;
        sim.log(sim.elapsedMinutes, EventLog.FIRE, -1, dayTag(sim,
                name + " kept the fire, and now " + name + " is gone. The embers are untended until someone takes up the duty."));
    }

    /** The current keeper from this sim, or null. */
    public Person keeper(Sim sim) {
        if (keeperId < 0) return null;
        Person k = sim.getPerson(keeperId);
        return (k != null && k.alive) ? k : null;
    }

    /** Best awake adult at camp to keep the fire: best FIRE_MAKING
     *  skill. Assigns the post when it is empty. Null when nobody
     *  suitable is awake. The stored keeper is returned only while
     *  awake — a sleeping keeper does not carry fire or relight it:
     *  the duty passes to someone awake today (found by the seed-42
     *  365d run: Daniel carried a coal to the signal fire in his
     *  sleep, the probe's one sleep violation). */
    public Person bestKeeper(Sim sim) {
        if (keeperId >= 0) {
            Person k = keeper(sim);
            if (k != null && k.activity != Types.Activity.SLEEP) return k;
        }
        Person best = null;
        double bestSkill = -1;
        for (Person p : sim.people) {
            if (!p.alive || Realism.small(p)) continue;
            if (p.activity == Types.Activity.SLEEP) continue;
            if (p.location != Types.Place.BEACH) continue;
            double sk = p.skill(Types.Skill.FIRE_MAKING);
            if (sk > bestSkill) {
                bestSkill = sk;
                best = p;
            }
        }
        if (best != null) {
            if (keeperId != best.id) keeperChanges++;
            keeperId = best.id;
        }
        return best;
    }

    // ------------------------------------------------------------ relight

    /**
     * Relight the cooking fire from the banked embers. Needs an awake
     * person at camp. Success follows the bank's strength; a weak bank
     * may fail and spend embers trying. Returns true when the fire is
     * lit again. Public so the probe can stage it.
     */
    public boolean tryRelightFromEmbers(Sim sim) {
        long now = sim.elapsedMinutes;
        if (sim.island.fireLit || bankedEmbers <= 0) return false;
        Person actor = bestKeeper(sim);
        if (actor == null) return false; // nobody awake to do it — the embers wait
        double chance = Body.clamp(0.30 + (bankedEmbers / 100.0) * 0.60, 0, 0.95);
        if (!sim.fireKeepRng.chance(chance)) {
            bankedEmbers = Body.clamp(bankedEmbers - 20, 0, 100);
            sim.log(now, EventLog.FIRE, actor.id, dayTag(sim, Phrasing.pickLog(sim, sim.fireKeepRng,
                    actor.firstName + " tried to coax the banked embers back to flame, but they were too far gone. The coals only smoked.",
                    actor.firstName + " blew on the banked embers and got smoke for " + Phrasing.poss(actor) + " trouble. They are weaker now.",
                    actor.firstName + " nursed the embers a long while, but no flame came. The bank is thinner than it was.")));
            return false;
        }
        double strength = bankedEmbers;
        sim.island.fireLit = true;
        sim.island.fireIntensity = Body.clamp(strength * 0.5, 5, 100);
        sim.island.fireFuel = Math.max(sim.island.fireFuel, 20);
        bankedEmbers = 0;
        timesRelitFromEmbers++;
        actor.practice(Types.Skill.FIRE_MAKING, 0.20, now);
        String story = Phrasing.pickLog(sim, sim.fireKeepRng,
                actor.firstName + " blew the banked embers back to life. " + Phrasing.subjCap(actor) + " fed them dry leaves, then twigs, and the fire caught — no starting from nothing today.",
                actor.firstName + " uncovered the banked coals, still hot under the ash, and coaxed a flame out of them. The fire is back, lit from yesterday's fire.",
                actor.firstName + " knelt by the ash pot and breathed the embers awake. A flame took, small at first, then steady. The camp has fire again, and it cost no new making.");
        sim.log(now, EventLog.FIRE, actor.id, dayTag(sim, story));
        return true;
    }

    /**
     * Carry a coal from the bank to the signal fire. The signal fire
     * lights from the camp's embers instead of from scratch. Public
     * so the probe can stage it.
     */
    public boolean carryToSignalFire(Sim sim) {
        long now = sim.elapsedMinutes;
        if (!sim.island.fireLit || bankedEmbers < CARRY_MIN_BANK) return false;
        if (!sim.escape.signalBuilt || sim.escape.signalFireLit) return false;
        Person actor = bestKeeper(sim);
        if (actor == null) return false;
        bankedEmbers = Body.clamp(bankedEmbers - CARRY_COST, 0, 100);
        sim.escape.signalFireLit = true;
        // A lit signal fire with no fuel dies within the hour
        // (Escape.signalHourly burns 1.2 fuel/hour from 0) — the carry
        // must bring fuel with the coal, the way lighting it by hand
        // does (Escape sets 50). Found by the balance re-measurement:
        // carries were spending 30 embers for a fire that died at once.
        sim.escape.signalFuel = Math.max(sim.escape.signalFuel, 50);
        timesRelitSignal++;
        sim.log(now, EventLog.FIRE, actor.id, dayTag(sim, Phrasing.pickLog(sim, sim.fireKeepRng,
                actor.firstName + " carried a coal from the camp fire to the signal fire in a clay pot, and lit it from the embers. No new fire had to be made.",
                actor.firstName + " took fire to the signal heap — a hot coal wrapped in leaves — and the signal fire caught from it.",
                actor.firstName + " carried the camp's fire across to the signal fire, cupped in " + Phrasing.poss(actor) + " hands against the wind, and lit it from the bank.")));
        return true;
    }

    /** Plain words for the fire's keeping, for the island page. */
    public String summary(Sim sim) {
        String keeperName = "no keeper";
        Person k = keeper(sim);
        if (k != null) keeperName = k.firstName + " keeps it";
        return "Fire keeping: " + (bankedEmbers > 0 ? (int) bankedEmbers + " embers banked, " : "no embers banked, ")
                + keeperName + ". Relit from embers " + timesRelitFromEmbers
                + " time" + (timesRelitFromEmbers == 1 ? "" : "s") + ", lost " + timesLost
                + " time" + (timesLost == 1 ? "" : "s") + ".";
    }

    // ------------------------------------------------------------- persistence

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        m.put("bankedEmbers", bankedEmbers);
        m.put("keeperId", keeperId);
        m.put("timesBanked", timesBanked);
        m.put("timesRelitFromEmbers", timesRelitFromEmbers);
        m.put("timesLost", timesLost);
        m.put("timesRelitSignal", timesRelitSignal);
        m.put("daysBanked", daysBanked);
        m.put("keeperChanges", keeperChanges);
        m.put("fireLossNoted", fireLossNoted);
        m.put("firstBankNoted", firstBankNoted);
        m.put("lastKeepLogMinute", lastKeepLogMinute);
        return m;
    }

    public void fromJson(Map<String, Object> m) {
        bankedEmbers = Json.num(m, "bankedEmbers", 0);
        keeperId = Json.integer(m, "keeperId", -1);
        timesBanked = Json.integer(m, "timesBanked", 0);
        timesRelitFromEmbers = Json.integer(m, "timesRelitFromEmbers", 0);
        timesLost = Json.integer(m, "timesLost", 0);
        timesRelitSignal = Json.integer(m, "timesRelitSignal", 0);
        daysBanked = Json.integer(m, "daysBanked", 0);
        keeperChanges = Json.integer(m, "keeperChanges", 0);
        fireLossNoted = Json.bool(m, "fireLossNoted", false);
        firstBankNoted = Json.bool(m, "firstBankNoted", false);
        lastKeepLogMinute = Json.lng(m, "lastKeepLogMinute", -100000);
    }
}
