package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Food preserving — v1.9.1 longevity L1 (slot 21, gate
 * {@code VLONG_L1_PRESERVE}, Codex page 26).
 *
 * <p>Before v1.9.1 the camp had exactly one way to keep food: drying
 * (and salting) on a rack ({@link SaltAndPreserving}). Drying is kept
 * exactly as it was — this system does NOT replace it, and the
 * {@code DRY_FOOD} agent activity still runs through
 * {@code SaltAndPreserving.dryFood}. What was missing was everything
 * else a colony that means to last twenty years needs:
 *
 * <ul>
 *   <li><b>smoking</b> — fish and meat hung over a real fire (the fire
 *       must be lit, and it costs a unit of firewood). Smoked food
 *       keeps six times as long and moulds far slower (see
 *       {@link Spoilage}); it is also dried by the smoke, so the two
 *       systems agree on the item instead of fighting over it;</li>
 *   <li><b>caching</b> — food buried in the cool dark of the cave,
 *       where it keeps three times as long and moulds slower. A cache
 *       is a real pile at a real place (the cave), capped at 20 meals
 *       — and it can be raided. Rats and crabs find a cache about
 *       once a month, and the loss is logged plainly;</li>
 *   <li><b>only the surplus is preserved</b> — nothing is put by
 *       while the camp is short of today's meals. Preserving starts
 *       when the beach store holds more than 12 fresh meals, so a
 *       hungry camp never starves itself into a store it cannot eat;</li>
 *   <li><b>learnable and losable</b> — the work reads
 *       {@link Knowledge} for {@code PRESERVING}, exactly as the
 *       skill system does. While the craft is known it works at full
 *       rate; while it is lost (the sole knower dead, no book, no
 *       fragment) the success factor halves and smoking fails often
 *       enough to ruin food. The loss itself is logged once, by this
 *       system, the day the camp notices it — {@link Knowledge}
 *       already logs the death; this logs the consequence in the
 *       stores.</li>
 * </ul>
 *
 * <p>All randomness flows through {@code sim.foodPreserveRng} — never
 * the world RNG, never another system's stream — so a world without
 * this group keeps its exact fate. All state persists in JSON with
 * tolerant defaults; an older save loads with nothing preserved by
 * this system yet. Sleep coherence: the daily pass only acts through
 * an awake person; when nobody suitable is awake it does nothing
 * that day (a sleeper never smokes fish).
 */
public final class FoodPreserving {

    /** Fresh meals above this in the beach store count as surplus. */
    public static final double SURPLUS_ABOVE_MEALS = 12;
    /** Meals smoked in one day, at most. */
    public static final int SMOKE_PER_DAY = 2;
    /** Meals cached in one day, at most. */
    public static final int CACHE_PER_DAY = 3;
    /** Total cached meals the cave will hold. */
    public static final double CACHE_CAP_MEALS = 20;
    /** Shelf-life multiplier for smoked food. */
    public static final double SMOKED_MULTIPLIER = 6;
    /** Shelf-life multiplier for cached food. */
    public static final double CACHED_MULTIPLIER = 3;
    /** Daily chance a cache is raided while it holds food. */
    public static final double RAID_DAILY_P = 0.03;
    /** Firewood spent to smoke one day's fish. */
    public static final double SMOKE_FIREWOOD = 1;
    /** Beach-store meals below which the camp fetches food back from
     *  the cache instead of putting more by. */
    public static final double FETCH_BELOW_MEALS = 10;
    /** Meals fetched back from the cache in one day, at most. */
    public static final int FETCH_PER_DAY = 3;

    /** Diagnostic counters (persisted). */
    public int mealsSmoked;
    public int mealsCached;
    public int mealsFetched;
    public int cachesRaided;
    public int cacheMealsLost;
    public int smokeAttempts;
    public int smokeFailures;
    public int preserveDays;
    /** The "no one left knows how to keep food" line has been logged. */
    public boolean knowledgeLossNoted;
    /** Sim minute of the last preserving log line (throttle). */
    public long lastPreserveLogMinute = -100000;
    /** Sim minute of the last cache-raid log line. */
    public long lastRaidLogMinute = -100000;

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

    /** One sim-day, slot 21. Called from {@code Sim.dispatchDaytimeSystems}. */
    public void tickDaily(Sim sim) {
        long now = sim.elapsedMinutes;
        // Learnable, losable: notice when the craft itself is gone.
        Knowledge.Status status = sim.knowledge.status(sim, Knowledge.Craft.PRESERVING);
        if (status == Knowledge.Status.LOST) {
            if (!knowledgeLossNoted) {
                knowledgeLossNoted = true;
                sim.log(now, EventLog.FOOD, -1, dayTag(sim, Phrasing.pickLog(sim, sim.foodPreserveRng,
                        "Nobody left alive knows how to keep food from spoiling any more. What they catch now has to be eaten today, or it turns.",
                        "The keeping of food is lost with the ones who knew it. Fish caught today will not see tomorrow unless someone works it out again.",
                        "No one in camp remembers how to dry or smoke or cache food properly. The stores will thin, and the lean days will be leaner.",
                        "The knowledge of keeping food died with its keeper. From now on, food spoils as fast as the island lets it.")));
            }
        } else {
            knowledgeLossNoted = false;
        }
        Person actor = bestPreserver(sim);
        if (actor == null) return; // nobody awake at camp to do the work
        preserveDays++;
        // Lean days first: a cache is a store, not a burial — when the
        // beach store runs low, food comes back out of the cave. (Without
        // this the cache stranded food where the camp could not eat it:
        // takeMeal only eats food at the eater's own place or the beach
        // store, and the cave is neither. The first variant run showed
        // it: 365d founders fell to 4.80, below the 5.00 floor.)
        fetchFromCache(sim, actor);
        // Round-3 C4: dry what would rot by morning, before the
        // surplus gate — drying loses nothing (same meals, longer
        // life), unlike smoking/caching, so it is not gated on
        // surplus. Only food expiring within a day qualifies; the
        // surplus gate below still governs smoking and caching.
        dryExpiringCatch(sim, actor);
        double surplus = surplusFreshMeals(sim);
        if (surplus <= SURPLUS_ABOVE_MEALS) return;
        // Smoke first when there is a fire to smoke over; caching is
        // the fallback for fruit and cooked food, and for fireless days.
        boolean smoked = false;
        if (sim.island.fireLit && sim.island.resource(Types.Resource.FIREWOOD) >= SMOKE_FIREWOOD) {
            smoked = smokeFood(sim, actor);
        }
        if (!smoked) cacheFood(sim, actor);
        // A cache left alone is found by something else, sometimes.
        maybeRaidCache(sim);
    }

    /** Best awake adult at the beach to do the preserving: highest
     *  PRESERVING skill, then first awake adult. Null when nobody
     *  suitable is awake (sleep coherence — the work waits). */
    public Person bestPreserver(Sim sim) {
        Person best = null;
        double bestSkill = -1;
        for (Person p : sim.people) {
            if (!p.alive || p.ageYears == 0) continue;
            if (p.activity == Types.Activity.SLEEP) continue;
            if (p.location != Types.Place.BEACH) continue;
            double sk = p.skill(Types.Skill.PRESERVING);
            if (sk > bestSkill) {
                bestSkill = sk;
                best = p;
            }
        }
        return best;
    }

    /** Fresh, unpreserved meals in the beach store. */
    public static double surplusFreshMeals(Sim sim) {
        long now = sim.elapsedMinutes;
        double total = 0;
        for (FoodItem f : sim.island.foodStores) {
            if (f.place != Types.Place.BEACH) continue;
            if (f.isSpoiled(now) || f.meals <= 0) continue;
            if (f.dried || f.salted || f.smoked || f.cached || f.potted) continue;
            if (f.kind == Types.FoodKind.SALVAGE_FOOD || f.kind == Types.FoodKind.SALVAGE_WATER) continue;
            total += f.meals;
        }
        return total;
    }

    // ------------------------------------------------------------ drying (C4)

    /** Round-3 C4: if the beach store holds fresh, unpreserved fish,
     *  meat or fruit that expires within a day, dry it now — one
     *  {@code dryFood} call, which dries up to 3 meals of the first
     *  such item and builds the rack if there is none. No new RNG
     *  draw; no new log line beyond what dryFood/buildRack emit. */
    private void dryExpiringCatch(Sim sim, Person actor) {
        long now = sim.elapsedMinutes;
        for (FoodItem f : sim.island.foodStores) {
            if (f.place != Types.Place.BEACH) continue;
            if (f.dried || f.salted || f.smoked || f.cached || f.potted) continue;
            if (f.kind != Types.FoodKind.FISH_RAW && f.kind != Types.FoodKind.MEAT
                    && f.kind != Types.FoodKind.FRUIT) continue;
            if (f.meals <= 0 || f.isSpoiled(now)) continue;
            if (f.expiryMinute - now <= Sim.DAY_MINUTES) {
                sim.salt.dryFood(sim, actor);
                return;
            }
        }
    }

    // ------------------------------------------------------------ fetching

    /**
     * Bring cached food back to the beach store when the camp is short.
     * A cache is a store, not a burial: the cave keeps food, the camp
     * still has to go and get it. Returns true when anything was
     * fetched. Public so the probe can stage it.
     */
    public boolean fetchFromCache(Sim sim, Person actor) {
        long now = sim.elapsedMinutes;
        if (cachedMeals(sim) <= 0) return false;
        double beachMeals = 0;
        for (FoodItem f : sim.island.foodStores) {
            if (f.place == Types.Place.BEACH && !f.isSpoiled(now) && f.meals > 0
                    && f.kind != Types.FoodKind.SALVAGE_WATER) beachMeals += f.meals;
        }
        if (beachMeals >= FETCH_BELOW_MEALS) return false;
        FoodItem oldest = null;
        for (FoodItem f : sim.island.foodStores) {
            if (f.cached && f.meals > 0 && !f.isSpoiled(now)) {
                if (oldest == null || f.expiryMinute < oldest.expiryMinute) oldest = f;
            }
        }
        if (oldest == null) return false;
        int meals = (int) Math.min(Math.min(oldest.meals, FETCH_PER_DAY), FETCH_BELOW_MEALS - beachMeals);
        if (meals <= 0) return false;
        if (meals >= oldest.meals) {
            oldest.cached = false;
            oldest.place = Types.Place.BEACH;
        } else {
            oldest.meals -= meals;
            FoodItem back = new FoodItem(oldest.kind, meals, oldest.expiryMinute);
            back.cached = false;
            back.place = Types.Place.BEACH;
            back.mould = oldest.mould;
            back.mouldStage = oldest.mouldStage;
            sim.island.foodStores.add(back);
        }
        mealsFetched += meals;
        if (now - lastPreserveLogMinute > 3 * Sim.DAY_MINUTES) {
            lastPreserveLogMinute = now;
            sim.log(now, EventLog.FOOD, actor.id, dayTag(sim, Phrasing.pickLog(sim, sim.foodPreserveRng,
                    actor.firstName + " went back to the cave and fetched " + meals + " meal" + (meals > 1 ? "s" : "") + " out of the cache. The beach store was running low.",
                    actor.firstName + " brought " + meals + " meal" + (meals > 1 ? "s" : "") + " back from the cave cache — the stores needed it more than the dark did.",
                    actor.firstName + " dug into the cave cache for " + meals + " meal" + (meals > 1 ? "s" : "") + ". That is what it was put by for.")));
        }
        return true;
    }

    // ------------------------------------------------------------ smoking

    /**
     * Smoke up to {@link #SMOKE_PER_DAY} meals of raw fish or meat over
     * the camp fire. Costs one firewood. Success follows the knowledge
     * factor: a lost craft ruins food about half the time. Returns
     * true when anything was smoked. Public so the probe can stage it.
     */
    public boolean smokeFood(Sim sim, Person actor) {
        long now = sim.elapsedMinutes;
        FoodItem raw = null;
        for (FoodItem f : sim.island.foodStores) {
            if ((f.kind == Types.FoodKind.FISH_RAW || f.kind == Types.FoodKind.MEAT)
                    && !f.dried && !f.smoked && !f.salted && !f.potted && f.meals > 0
                    && !f.isSpoiled(now) && f.place == Types.Place.BEACH) {
                raw = f;
                break;
            }
        }
        if (raw == null) return false;
        int meals = (int) Math.min(raw.meals, SMOKE_PER_DAY);
        sim.island.addResource(Types.Resource.FIREWOOD, -SMOKE_FIREWOOD);
        smokeAttempts++;
        double factor = Knowledge.successFactor(sim, actor, Knowledge.Craft.PRESERVING);
        if (!sim.foodPreserveRng.chance(0.55 + 0.40 * factor)) {
            // The smoke went wrong — the food is ruined, not kept.
            smokeFailures++;
            raw.meals -= meals;
            if (raw.meals <= 0) sim.island.foodStores.remove(raw);
            actor.practice(Types.Skill.PRESERVING, 0.10, now);
            if (now - lastPreserveLogMinute > 3 * Sim.DAY_MINUTES) {
                lastPreserveLogMinute = now;
                sim.log(now, EventLog.FOOD, actor.id, dayTag(sim, Phrasing.pickLog(sim, sim.foodPreserveRng,
                        actor.firstName + " tried to smoke fish over the fire, but the smoke went wrong and the fish was ruined.",
                        actor.firstName + " hung meat to smoke and left it too close to the flame. It burned, and went to the crabs.",
                        actor.firstName + " smoked a catch badly — too much heat, too little patience — and the meat was spoiled by the trying.")));
            }
            return false;
        }
        long base = raw.expiryMinute - now;
        if (meals >= raw.meals) {
            raw.smoked = true;
            raw.dried = true; // smoke dries as it preserves; the two agree
            raw.mould = 0;
            raw.mouldStage = 0;
            raw.expiryMinute = now + Math.max(3 * Sim.DAY_MINUTES, (long) (base * SMOKED_MULTIPLIER));
        } else {
            raw.meals -= meals;
            FoodItem smoked = new FoodItem(raw.kind, meals,
                    now + Math.max(3 * Sim.DAY_MINUTES, (long) (base * SMOKED_MULTIPLIER)));
            smoked.smoked = true;
            smoked.dried = true;
            smoked.place = Types.Place.BEACH;
            sim.island.foodStores.add(smoked);
        }
        mealsSmoked += meals;
        actor.practice(Types.Skill.PRESERVING, 0.30 * (1.0 - actor.skill(Types.Skill.PRESERVING) / 120.0), now);
        if (now - lastPreserveLogMinute > 3 * Sim.DAY_MINUTES) {
            lastPreserveLogMinute = now;
            sim.log(now, EventLog.FOOD, actor.id, dayTag(sim, Phrasing.pickLog(sim, sim.foodPreserveRng,
                    actor.firstName + " smoked " + meals + " meal" + (meals > 1 ? "s" : "") + " of fish over the fire. It will keep for weeks now, hung up out of the damp.",
                    actor.firstName + " hung meat in the smoke until it was dark and dry. " + meals + " meal" + (meals > 1 ? "s" : "") + " put by for the lean days.",
                    actor.firstName + " smoked the morning's catch slow and low. " + meals + " meal" + (meals > 1 ? "s" : "") + " worth, keeping now instead of turning.")));
        }
        return true;
    }

    // ------------------------------------------------------------ caching

    /**
     * Bury up to {@link #CACHE_PER_DAY} meals of fresh food in the cool
     * dark of the cave. Cached food keeps three times as long and
     * moulds slower, but the cave holds at most {@link #CACHE_CAP_MEALS}
     * meals. Returns true when anything was cached. Public so the
     * probe can stage it.
     */
    public boolean cacheFood(Sim sim, Person actor) {
        long now = sim.elapsedMinutes;
        if (cachedMeals(sim) >= CACHE_CAP_MEALS) return false;
        FoodItem raw = null;
        for (FoodItem f : sim.island.foodStores) {
            if ((f.kind == Types.FoodKind.FISH_COOKED || f.kind == Types.FoodKind.FRUIT
                    || f.kind == Types.FoodKind.MEAT || f.kind == Types.FoodKind.FISH_RAW)
                    && !f.dried && !f.smoked && !f.salted && !f.cached && !f.potted && f.meals > 0
                    && !f.isSpoiled(now) && f.place == Types.Place.BEACH) {
                raw = f;
                break;
            }
        }
        if (raw == null) return false;
        int room = (int) Math.max(0, CACHE_CAP_MEALS - cachedMeals(sim));
        int meals = (int) Math.min(Math.min(raw.meals, CACHE_PER_DAY), room);
        if (meals <= 0) return false;
        long base = raw.expiryMinute - now;
        long kept = now + Math.max(3 * Sim.DAY_MINUTES, (long) (base * CACHED_MULTIPLIER));
        if (meals >= raw.meals) {
            raw.cached = true;
            raw.place = Types.Place.CAVE;
            raw.expiryMinute = kept;
            raw.mould = Math.min(raw.mould, 0.1);
            raw.mouldStage = raw.mouldStageNow();
        } else {
            raw.meals -= meals;
            FoodItem cache = new FoodItem(raw.kind, meals, kept);
            cache.cached = true;
            cache.place = Types.Place.CAVE;
            sim.island.foodStores.add(cache);
        }
        mealsCached += meals;
        actor.practice(Types.Skill.PRESERVING, 0.20 * (1.0 - actor.skill(Types.Skill.PRESERVING) / 120.0), now);
        if (now - lastPreserveLogMinute > 3 * Sim.DAY_MINUTES) {
            lastPreserveLogMinute = now;
            sim.log(now, EventLog.FOOD, actor.id, dayTag(sim, Phrasing.pickLog(sim, sim.foodPreserveRng,
                    actor.firstName + " buried " + meals + " meal" + (meals > 1 ? "s" : "") + " of food in the cool dark of the cave, wrapped in leaves. It will keep there.",
                    actor.firstName + " put " + meals + " meal" + (meals > 1 ? "s" : "") + " away in the cave cache, under stones, where the heat cannot reach it.",
                    actor.firstName + " carried food back to the cave and hid it in the dark, " + meals + " meal" + (meals > 1 ? "s" : "") + " worth, for when the fishing is bad.")));
        }
        return true;
    }

    /** Daily cache-raid roll: rats and crabs find a cache, sometimes. */
    public void maybeRaidCache(Sim sim) {
        long now = sim.elapsedMinutes;
        if (cachedMeals(sim) <= 0) return;
        if (!sim.foodPreserveRng.chance(RAID_DAILY_P)) return;
        FoodItem oldest = null;
        for (FoodItem f : sim.island.foodStores) {
            if (f.cached && f.meals > 0 && !f.isSpoiled(now)) {
                if (oldest == null || f.expiryMinute < oldest.expiryMinute) oldest = f;
            }
        }
        if (oldest == null) return;
        int lost = (int) Math.min(oldest.meals, 1 + sim.foodPreserveRng.nextInt(2));
        oldest.meals -= lost;
        if (oldest.meals <= 0) sim.island.foodStores.remove(oldest);
        cachesRaided++;
        cacheMealsLost += lost;
        if (now - lastRaidLogMinute > 3 * Sim.DAY_MINUTES) {
            lastRaidLogMinute = now;
            sim.log(now, EventLog.FOOD, -1, dayTag(sim, Phrasing.pickLog(sim, sim.foodPreserveRng,
                    "Something got into the cave cache in the night — rats, or crabs. " + lost + " meal" + (lost > 1 ? "s" : "") + " gone.",
                    "The cave cache was raided. Small teeth, or small claws, took " + lost + " meal" + (lost > 1 ? "s" : "") + " of it before morning.",
                    "They found the cache dug at and scattered. " + lost + " meal" + (lost > 1 ? "s" : "") + " of stored food, eaten by something that lives in the dark.")));
        }
    }

    // ------------------------------------------------------------ queries

    /** Unspoiled preserved meals in the stores (smoked, cached, dried,
     *  salted or potted — v2.0 Phase 2c) — the number the food page shows. */
    public static double preservedMeals(Sim sim) {
        long now = sim.elapsedMinutes;
        double total = 0;
        for (FoodItem f : sim.island.foodStores) {
            if (!f.isSpoiled(now) && f.meals > 0 && (f.dried || f.salted || f.smoked || f.cached || f.potted)) total += f.meals;
        }
        return total;
    }

    /** Unspoiled smoked meals in the stores. */
    public static double smokedMeals(Sim sim) {
        long now = sim.elapsedMinutes;
        double total = 0;
        for (FoodItem f : sim.island.foodStores) {
            if (f.smoked && !f.isSpoiled(now) && f.meals > 0) total += f.meals;
        }
        return total;
    }

    /** Unspoiled cached meals in the stores. */
    public static double cachedMeals(Sim sim) {
        long now = sim.elapsedMinutes;
        double total = 0;
        for (FoodItem f : sim.island.foodStores) {
            if (f.cached && !f.isSpoiled(now) && f.meals > 0) total += f.meals;
        }
        return total;
    }

    /** One line for the camp / food page. */
    public String summary(Sim sim) {
        return "Preserved in store: " + (int) preservedMeals(sim) + " meals (smoked "
                + (int) smokedMeals(sim) + ", cached " + (int) cachedMeals(sim)
                + "). Smoked " + mealsSmoked + " meals, cached " + mealsCached
                + " meals, fetched back " + mealsFetched + " meals, "
                + cachesRaided + " cache raid" + (cachesRaided == 1 ? "" : "s") + ".";
    }

    // ------------------------------------------------------------- persistence

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        m.put("mealsSmoked", mealsSmoked);
        m.put("mealsCached", mealsCached);
        m.put("mealsFetched", mealsFetched);
        m.put("cachesRaided", cachesRaided);
        m.put("cacheMealsLost", cacheMealsLost);
        m.put("smokeAttempts", smokeAttempts);
        m.put("smokeFailures", smokeFailures);
        m.put("preserveDays", preserveDays);
        m.put("knowledgeLossNoted", knowledgeLossNoted);
        m.put("lastPreserveLogMinute", lastPreserveLogMinute);
        m.put("lastRaidLogMinute", lastRaidLogMinute);
        return m;
    }

    public void fromJson(Map<String, Object> m) {
        mealsSmoked = Json.integer(m, "mealsSmoked", 0);
        mealsCached = Json.integer(m, "mealsCached", 0);
        mealsFetched = Json.integer(m, "mealsFetched", 0);
        cachesRaided = Json.integer(m, "cachesRaided", 0);
        cacheMealsLost = Json.integer(m, "cacheMealsLost", 0);
        smokeAttempts = Json.integer(m, "smokeAttempts", 0);
        smokeFailures = Json.integer(m, "smokeFailures", 0);
        preserveDays = Json.integer(m, "preserveDays", 0);
        knowledgeLossNoted = Json.bool(m, "knowledgeLossNoted", false);
        lastPreserveLogMinute = Json.lng(m, "lastPreserveLogMinute", -100000);
        lastRaidLogMinute = Json.lng(m, "lastRaidLogMinute", -100000);
    }
}
