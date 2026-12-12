package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The small world — individuals, not counts (v1.6: group 4).
 *
 * <p>The v1.5 audit is explicit: do NOT build 10,000 ant objects, and do
 * not track every fish. Individuals exist only where a person could
 * plausibly notice an individual; everything else stays a population:
 *
 * <ul>
 *   <li><b>named pigs</b> — the pig population is a dozen animals, and a
 *       dozen is a number a person can know. Each pig is an individual
 *       (name, sex, age in days). The population structure in
 *       {@link WildlifePopulations} stays authoritative for COUNTS —
 *       births, deaths and hunts move the structure first, and the
 *       individuals are reconciled to it every day
 *       ({@link #syncPigsFromStructure(Sim)}), so the two can never
 *       drift apart. A hunt takes a real pig
 *       ({@link #takePig(Sim, int)}); a named pig that is hunted, or
 *       that dies, is logged by name. Pigs are named (rarely, by a
 *       person) and fed (rarely, for one fruit meal) in the daily
 *       hook;</li>
 *   <li><b>ant colonies</b> — 2–4 named colonies with a place and a
 *       size (a count, not ant objects). They steal food from the
 *       stores, bite sleepers at night, and move — smoke drives them
 *       out of camp, and no fire and food in camp draws them back
 *       in. A fourth colony forms when the cave is discovered;</li>
 *   <li><b>notable fish</b> — at most a few, one per area ("the big one
 *       off the reef", "the big one in the cove pool"). A notable fish
 *       is one of the counted fish, never an extra: catching the reef
 *       fish is part of an ordinary fishing take
 *       ({@link #noteFishCaught(Sim, int)}), and the cove-pool fish
 *       can be seen for years and never caught. A new big fish grows
 *       into the reef once the old one is gone;</li>
 *   <li><b>camp birds</b> — at most three, each with a name and a
 *       description ("Pip, a small brown bird with a red cap"). They
 *       visit camp, become regulars, and may move on. They are a few
 *       of the counted birds, never extra birds.</li>
 * </ul>
 *
 * <p>Balance: individuals change nothing about the food economy. A named
 * pig is still one pig of meat; a named tree still burns (see
 * {@link Forest}); ants steal at most a meal a day, and only while a
 * colony lives at camp — and only when the camp holds more than one
 * meal per person alive, so they never take the last meals
 * (a starving camp has nothing worth stealing: on seed 20261127 the
 * ungated drains — 8 stolen meals and ~28 fed fruit meals over 310
 * days — starved LifeCycleProbe's synthetic baby on day 227, while
 * with the drains off it survives as a toddler); a notable fish is one
 * of the fish already caught. All randomness flows through {@code sim.smallWorldRng}, a
 * separate seeded stream in the v1.4 {@code thoughtRng} pattern, so the
 * small world never re-rolls the world's luck — the world RNG stream
 * stays identical to a world without this group. The pig daily and the
 * tree hooks draw no randomness at all. All state persists in JSON with
 * tolerant defaults (an older save loads with the constructor-seeded
 * colonies and fish, and pigs seeded from the population structure on
 * the first daily tick).
 */
public final class SmallWorld {

    // ------------------------------------------------------------------ pigs

    /** A pig is old enough to count as an adult at 120 days (the
     *  population's juvenile maturation time). */
    public static final int PIG_ADULT_AGE_DAYS = 120;

    /** One pig. */
    public static final class Pig {
        /** A name someone gave it ("" = unnamed, just a pig). */
        public String name = "";
        public boolean male;
        /** Age in days. */
        public int ageDays;
        /** Person id who named it (-1 = nobody). */
        public int namedBy = -1;
        /** Sim minute it was named (-1 = never). */
        public long namedMinute = -1;
        /** How many times someone fed it. */
        public int fedCount = 0;

        public Pig(String name, boolean male, int ageDays) {
            this.name = name;
            this.male = male;
            this.ageDays = ageDays;
        }

        public boolean isAdult() { return ageDays >= PIG_ADULT_AGE_DAYS; }
        public boolean isNamed() { return name != null && !name.isEmpty(); }

        /** What to call it in the log. */
        public String displayName() {
            if (isNamed()) return name;
            return male ? "a boar" : "a sow";
        }

        public Map<String, Object> toJson() {
            Map<String, Object> m = new HashMap<>();
            m.put("name", name);
            m.put("male", male);
            m.put("ageDays", ageDays);
            m.put("namedBy", namedBy);
            m.put("namedMinute", namedMinute);
            m.put("fedCount", fedCount);
            return m;
        }

        public static Pig fromJson(Map<String, Object> m) {
            Pig p = new Pig(Json.str(m, "name", ""), Json.bool(m, "male", true),
                    Json.integer(m, "ageDays", 400));
            p.namedBy = Json.integer(m, "namedBy", -1);
            p.namedMinute = Json.lng(m, "namedMinute", -1);
            p.fedCount = Json.integer(m, "fedCount", 0);
            return p;
        }
    }

    /** Names pigs get, in order — first unused wins, so naming is
     *  deterministic and never repeats. */
    private static final String[] PIG_NAMES = {
        "Bristle", "Muddy", "Snout", "Biscuit", "Hamlet",
        "Wallow", "Truffle", "Pudge", "Hazel", "Rusty"
    };

    /** All pigs on the island, alive. Dead pigs leave the list (the log
     *  keeps the record). */
    public final List<Pig> pigs = new ArrayList<>();
    /** Alternates piglet sexes deterministically — no RNG draw, so the
     *  pig daily never re-rolls the world's luck. */
    public int pigletSexToggle = 0;
    /** Sim minute of the last piglet-birth log line (3-day throttle). */
    public long lastPigBirthLogMinute = -100000;

    public int countAdultMales() {
        int n = 0;
        for (Pig p : pigs) if (p.male && p.isAdult()) n++;
        return n;
    }

    public int countAdultFemales() {
        int n = 0;
        for (Pig p : pigs) if (!p.male && p.isAdult()) n++;
        return n;
    }

    public int countJuveniles() {
        int n = 0;
        for (Pig p : pigs) if (!p.isAdult()) n++;
        return n;
    }

    /** The oldest adult male, or null. */
    public Pig oldestAdultMale() {
        Pig best = null;
        for (Pig p : pigs) {
            if (p.male && p.isAdult() && (best == null || p.ageDays > best.ageDays)) best = p;
        }
        return best;
    }

    /** The oldest adult female, or null. */
    public Pig oldestAdultFemale() {
        Pig best = null;
        for (Pig p : pigs) {
            if (!p.male && p.isAdult() && (best == null || p.ageDays > best.ageDays)) best = p;
        }
        return best;
    }

    /** The oldest juvenile, of the given sex (null = either sex), or null. */
    public Pig oldestJuvenile(Boolean male) {
        Pig best = null;
        for (Pig p : pigs) {
            if (p.isAdult()) continue;
            if (male != null && p.male != male) continue;
            if (best == null || p.ageDays > best.ageDays) best = p;
        }
        return best;
    }

    /** A named adult female, if there is exactly one to blame a farrowing on. */
    private Pig namedSow() {
        Pig found = null;
        for (Pig p : pigs) {
            if (!p.male && p.isAdult() && p.isNamed()) {
                if (found != null) return null; // more than one — say nothing
                found = p;
            }
        }
        return found;
    }

    /** Seed the individual pigs from the population structure (rounded
     *  counts, spread ages). Only when the list is empty and there are
     *  pigs to seed — an extinct population stays extinct. */
    public void ensurePigsSeeded(Sim sim) {
        if (!pigs.isEmpty()) return;
        double[] s = sim.wildlifePopulations.structure[Types.Wildlife.PIGS.ordinal()];
        int m = (int) Math.round(s[0]);
        int f = (int) Math.round(s[1]);
        int j = (int) Math.round(s[2]);
        if (m + f + j <= 0) return;
        for (int i = 0; i < m; i++) pigs.add(new Pig("", true, 300 + ((i * 211) % 900)));
        for (int i = 0; i < f; i++) pigs.add(new Pig("", false, 300 + ((i * 173) % 900)));
        for (int i = 0; i < j; i++) {
            pigs.add(new Pig("", pigletSexToggle++ % 2 == 0, 20 + ((i * 37) % 80)));
        }
        // Rounding can overshoot the rounded total by one — trim the
        // youngest juveniles, never an adult.
        int totalTarget = (int) Math.round(s[0] + s[1] + s[2]);
        while (pigs.size() > totalTarget) {
            Pig youngest = null;
            for (Pig p : pigs) {
                if (!p.isAdult() && (youngest == null || p.ageDays < youngest.ageDays)) youngest = p;
            }
            if (youngest == null) break;
            pigs.remove(youngest);
        }
        while (pigs.size() < totalTarget) {
            pigs.add(new Pig("", pigletSexToggle++ % 2 == 0, 0));
        }
    }

    /**
     * Reconcile the individual pigs with the population structure, which
     * stays authoritative for counts. Called from
     * {@link WildlifePopulations#tickDaily(Sim)} after the fractional
     * births / maturation / mortality have run, so the individuals are
     * the faces on those counts and the two can never drift apart:
     * juveniles appear when the structure farrows, adults appear when
     * juveniles mature, pigs leave when the structure's mortality
     * takes them. Deterministic — no RNG — so the world's luck is
     * untouched. The headline total is exact (the juvenile count
     * absorbs the rounding, at most one off its own rounded value).
     */
    public void syncPigsFromStructure(Sim sim) {
        ensurePigsSeeded(sim);
        if (pigs.isEmpty()) return;
        double[] s = sim.wildlifePopulations.structure[Types.Wildlife.PIGS.ordinal()];
        int tM = Math.max(0, (int) Math.round(s[0]));
        int tF = Math.max(0, (int) Math.round(s[1]));
        int totalTarget = Math.max(0, (int) Math.round(s[0] + s[1] + s[2]));
        int tJ = Math.max(0, totalTarget - tM - tF);
        // Maturation by count: the structure matured juveniles faster
        // than their birthdays — age the oldest juveniles into the
        // adult class that is short (sex fixed at birth, so take the
        // sex in deficit when there is one).
        int guard = 0;
        while (countJuveniles() > tJ
                && (countAdultMales() < tM || countAdultFemales() < tF)
                && guard++ < 40) {
            boolean needMale = countAdultMales() < tM;
            Pig j = oldestJuvenile(needMale);
            if (j == null) j = oldestJuvenile(!needMale);
            if (j == null) break;
            j.ageDays = PIG_ADULT_AGE_DAYS; // a birthday, of sorts
        }
        // Births: more juveniles on the books than in the pen.
        int born = 0;
        while (countJuveniles() < tJ) {
            pigs.add(new Pig("", pigletSexToggle++ % 2 == 0, 0));
            born++;
        }
        if (born > 0) notePigBirth(sim, born);
        // Deaths among adults: the old go first; a named pig's death is logged.
        while (countAdultMales() > tM) {
            Pig v = oldestAdultMale();
            if (v == null) break;
            removePig(sim, v, "died", null);
        }
        while (countAdultFemales() > tF) {
            Pig v = oldestAdultFemale();
            if (v == null) break;
            removePig(sim, v, "died", null);
        }
        // Adults missing (the structure was edited up): new adults
        // walk in from the jungle, unnamed.
        while (countAdultMales() < tM) pigs.add(new Pig("", true, 400));
        while (countAdultFemales() < tF) pigs.add(new Pig("", false, 400));
        // Juvenile surplus that is not maturation: young pigs died.
        while (countJuveniles() > tJ) {
            Pig v = oldestJuvenile(null);
            if (v == null) break;
            removePig(sim, v, "died", null);
        }
    }

    /** A piglet-birth line, throttled to one every three days — births
     *  are fractional most days, and the log should not count them. */
    private void notePigBirth(Sim sim, int born) {
        long now = sim.elapsedMinutes;
        if (now - lastPigBirthLogMinute < 3L * Sim.DAY_MINUTES) return;
        lastPigBirthLogMinute = now;
        Pig sow = namedSow();
        if (sow != null) {
            Person namer = sim.getPerson(sow.namedBy);
            // v1.7.5 sleep coherence: the birth is announced by its
            // namer only if they are up — at 08:00 the namer can still
            // be asleep, and then the camp-level line says it instead.
            if (namer != null && namer.alive && namer.activity != Types.Activity.SLEEP) {
                sim.log(now, EventLog.FOOD, sow.namedBy, sow.name + " farrowed in the jungle — "
                        + (born == 1 ? "one piglet." : born + " piglets."));
            } else {
                sim.log(now, EventLog.FOOD, -1, born == 1
                        ? "A piglet was born in the jungle."
                        : born + " piglets were born in the jungle.");
            }
        } else {
            sim.log(now, EventLog.FOOD, -1, born == 1
                    ? "A piglet was born in the jungle."
                    : born + " piglets were born in the jungle.");
        }
    }

    /** Remove a pig from the list. An anonymous pig just goes; a named
     *  pig's going is logged, by name, with who named it. */
    private void removePig(Sim sim, Pig pig, String how, Person hunter) {
        if (pig == null) return;
        pigs.remove(pig);
        if (!pig.isNamed()) return;
        String namer = namerName(sim, pig);
        if ("hunted".equals(how)) {
            String who = hunter == null ? "Someone" : hunter.firstName;
            sim.log(sim.elapsedMinutes, EventLog.FOOD, hunter == null ? -1 : hunter.id,
                    who + " caught " + pig.name + ", the pig " + namer + " had named.");
        } else {
            sim.log(sim.elapsedMinutes, EventLog.DAILY, -1,
                    pig.name + ", the pig " + namer + " had named, is dead. They found "
                            + (pig.male ? "him" : "her") + " in the jungle.");
        }
    }

    private String namerName(Sim sim, Pig pig) {
        Person namer = sim.getPerson(pig.namedBy);
        return namer == null ? "someone" : namer.firstName;
    }

    /**
     * Take n pigs by hunting — the v1.5 population rule, verbatim
     * (males first, never below a breeding pair), with the individuals
     * taken out to match: the oldest adult male first, the way hunters
     * pick the big ones. Called from
     * {@link WildlifePopulations#take(Sim, Types.Wildlife, int)} so a
     * hunt goes through one place. Returns false when there is nothing
     * left to take, or taking would leave no breeding pair.
     */
    public boolean takePig(Sim sim, int n) {
        if (n <= 0) return false;
        ensurePigsSeeded(sim);
        double[] s = sim.wildlifePopulations.structure[Types.Wildlife.PIGS.ordinal()];
        double total = s[0] + s[1] + s[2];
        if (total - n < 2) return false; // never hunt the last breeding pair
        int left = n;
        int[] removed = new int[3];
        for (int i = 0; i < 3 && left > 0; i++) {
            double take = Math.min(s[i], left);
            // Keep at least one male and one female alive.
            if (i == 0) take = Math.min(take, Math.max(0, s[0] - 1));
            if (i == 1) take = Math.min(take, Math.max(0, s[1] - 1));
            s[i] -= take;
            removed[i] = (int) take;
            left -= (int) take;
        }
        if (left > 0) return false; // could not take the full number
        Person hunter = findHunter(sim);
        for (int k = 0; k < removed[0]; k++) {
            Pig v = oldestAdultMale();
            if (v != null) removePig(sim, v, "hunted", hunter);
        }
        for (int k = 0; k < removed[1]; k++) {
            Pig v = oldestAdultFemale();
            if (v != null) removePig(sim, v, "hunted", hunter);
        }
        for (int k = 0; k < removed[2]; k++) {
            Pig v = oldestJuvenile(null);
            if (v != null) removePig(sim, v, "hunted", hunter);
        }
        sim.wildlifePopulations.mirror(sim);
        return true;
    }

    /** The person out hunting right now, if any (the hunt resolves
     *  while their activity is still HUNT). */
    private Person findHunter(Sim sim) {
        for (Person p : sim.people) {
            if (p.alive && p.activity == Types.Activity.HUNT) return p;
        }
        return null;
    }

    /** Give a pig a name. The name sticks, and who gave it is part of
     *  the record — a named pig that is hunted or dies is logged by it. */
    public void namePig(Sim sim, Pig pig, Person namer, String name) {
        if (pig == null || namer == null || name == null || name.isEmpty()) return;
        pig.name = name;
        pig.namedBy = namer.id;
        pig.namedMinute = sim.elapsedMinutes;
        sim.log(sim.elapsedMinutes, EventLog.SOCIAL, namer.id,
                namer.firstName + " has started calling the "
                        + (pig.isAdult() ? (pig.male ? "big boar" : "big sow") : "piglet")
                        + " " + name + ".");
    }

    /** First unused name from the pool, so naming never repeats. */
    private String nextPigName() {
        for (String n : PIG_NAMES) {
            boolean used = false;
            for (Pig p : pigs) if (n.equals(p.name)) { used = true; break; }
            if (!used) return n;
        }
        return "Pig " + (pigs.size() + 1);
    }

    /** Once in a while, someone names a pig — about once every couple
     *  of weeks. A named pig is still food; it is just food with a name. */
    public void maybeNamePig(Sim sim) {
        List<Pig> unnamed = new ArrayList<>();
        for (Pig p : pigs) if (!p.isNamed()) unnamed.add(p);
        if (unnamed.isEmpty()) return;
        if (!sim.smallWorldRng.chance(0.06)) return;
        if (sim.dayNumber() < 20) return; // v2.0 first days: nobody is naming the wildlife yet
        Person namer = randomAliveAdult(sim);
        if (namer == null) return;
        Pig pig = unnamed.get(sim.smallWorldRng.nextInt(unnamed.size()));
        namePig(sim, pig, namer, nextPigName());
    }

    /** Once in a while, someone feeds a named pig a piece of fruit —
     *  one meal from the stores, only when there is fruit to spare.
     *  Rare enough (3% a day per named pig) that it never dents the
     *  food economy — and gated on surplus (see {@link #hasSurplus}),
     *  so nobody feeds a pig while the camp itself is hungry. */
    public void maybeFeedNamedPig(Sim sim) {
        if (!hasSurplus(sim)) return;
        for (Pig pig : new ArrayList<>(pigs)) {
            if (!pig.isNamed()) continue;
            if (!sim.smallWorldRng.chance(0.03)) continue;
            FoodItem fruit = null;
            for (FoodItem f : sim.island.foodStores) {
                if (f.kind == Types.FoodKind.FRUIT && f.meals >= 1
                        && !f.isSpoiled(sim.elapsedMinutes)) { fruit = f; break; }
            }
            if (fruit == null) continue;
            fruit.meals -= 1;
            if (fruit.meals <= 0) sim.island.foodStores.remove(fruit);
            pig.fedCount++;
            Person feeder = sim.getPerson(pig.namedBy);
            if (feeder == null || !Realism.inCamp(sim, feeder)) feeder = randomAliveAdult(sim);
            // v1.7.5 sleep coherence: the owner feeds their own pig
            // only if they are up — a sleeper does not feed a pig at
            // midnight. Fall back to any awake adult; if the whole camp
            // sleeps, the feeding still happened (fruit already taken)
            // but the line is simply not written.
            if (feeder != null && feeder.activity == Types.Activity.SLEEP) {
                feeder = randomAliveAdult(sim);
            }
            if (feeder == null || feeder.activity == Types.Activity.SLEEP) continue;
            sim.log(sim.elapsedMinutes, EventLog.FOOD, feeder.id,
                    feeder.firstName + " fed " + pig.name + " a piece of fruit.");
        }
    }

    // ------------------------------------------------------------ ant colonies

    /** One ant colony — a place, a size (a count, never ant objects),
     *  and a name people would use. */
    public static final class AntColony {
        public String name;
        public Types.Place place;
        /** Individuals in the colony. */
        public int size;
        public long lastTheftMinute = -100000;
        public long lastMoveMinute = -100000;

        public AntColony(String name, Types.Place place, int size) {
            this.name = name;
            this.place = place;
            this.size = size;
        }

        public Map<String, Object> toJson() {
            Map<String, Object> m = new HashMap<>();
            m.put("name", name);
            m.put("place", place.name());
            m.put("size", size);
            m.put("lastTheftMinute", lastTheftMinute);
            m.put("lastMoveMinute", lastMoveMinute);
            return m;
        }

        public static AntColony fromJson(Map<String, Object> m) {
            Types.Place p;
            try {
                p = Types.Place.valueOf(Json.str(m, "place", "JUNGLE"));
            } catch (IllegalArgumentException e) {
                p = Types.Place.JUNGLE;
            }
            AntColony c = new AntColony(Json.str(m, "name", "ants"), p,
                    Json.integer(m, "size", 500));
            c.lastTheftMinute = Json.lng(m, "lastTheftMinute", -100000);
            c.lastMoveMinute = Json.lng(m, "lastMoveMinute", -100000);
            return c;
        }
    }

    /** The colonies. Three from the start; a fourth forms in the cave
     *  when it is discovered — never more than four. */
    public final List<AntColony> colonies = new ArrayList<>();
    /** Meals the colonies have stolen, all told (a diagnostic — the
     *  log has the story). */
    public int antMealsStolen = 0;
    /** Ant-bite nights, all told. */
    public int antBites = 0;

    private AntColony colonyAt(Types.Place place) {
        for (AntColony c : colonies) if (c.place == place) return c;
        return null;
    }

    private boolean hasColonyAt(Types.Place place) {
        return colonyAt(place) != null;
    }

    /** One meal, carried off crumb by crumb — the most a colony takes
     *  in a day. Only when the camp has food to steal. */
    /** True when the camp holds more than one meal per person alive —
     *  the only time the small world takes food. Ants and a fed pig
     *  never take the last meals: in a starving camp there is nothing
     *  worth stealing, and a drain that small still tips a baby into
     *  starvation (LifeCycleProbe part B, seed 20261127: 8 stolen meals
     *  and ~28 fed fruit meals over 310 days starved the synthetic baby
     *  on day 227; with the drains gated on surplus it survives as a
     *  toddler). v1.6 integration: the gate used to be two meals a
     *  person (a full day's food), but measured on the balanced tree
     *  the camp is hand-to-mouth around the clock — at the midnight
     *  daily tick, stores clear two meals a person on only 1–3 days
     *  in 60, so the theft roll (10%/day) almost never even got to
     *  roll: 2 meals stolen in 720 seed-days, and the live probe
     *  check failed on every seed. One meal a person still protects
     *  a starving camp (stores below one meal a person mean someone
     *  already goes hungry) while letting the theft actually happen
     *  in live play; LifeCycleProbe part B re-verified after the
     *  change. One meal a person is half a day's food. */
    private boolean hasSurplus(Sim sim) {
        return sim.island.totalMeals(sim.elapsedMinutes) > sim.aliveCount();
    }

    public void stealFromStores(Sim sim, AntColony c) {
        FoodItem biggest = null;
        for (FoodItem f : sim.island.foodStores) {
            if (f.kind == Types.FoodKind.SALVAGE_WATER || f.isSpoiled(sim.elapsedMinutes)
                    || f.meals < 1) continue;
            if (biggest == null || f.meals > biggest.meals) biggest = f;
        }
        if (biggest == null) return;
        biggest.meals -= 1;
        if (biggest.meals <= 0) sim.island.foodStores.remove(biggest);
        c.lastTheftMinute = sim.elapsedMinutes;
        antMealsStolen++;
        sim.log(sim.elapsedMinutes, EventLog.FOOD, -1,
                "Ants got into the food stores overnight and carried off a meal, crumb by crumb.");
    }

    /** One sim-day for the colonies: sizes drift with the season, the
     *  camp colony steals, smoke drives a colony out of camp, and a
     *  colony with no fire and food in camp may move back in. */
    public void tickColoniesDaily(Sim sim) {
        long now = sim.elapsedMinutes;
        // A fourth colony forms when the cave is found.
        if (sim.island.isDiscovered(Types.Place.CAVE) && colonies.size() < 4
                && !hasColonyAt(Types.Place.CAVE)) {
            colonies.add(new AntColony("the cave ants", Types.Place.CAVE, 300));
            sim.log(now, EventLog.DISCOVERY, -1,
                    "Ants have made a home in the cave, in the cracks of the rock.");
        }
        for (AntColony c : new ArrayList<>(colonies)) {
            // Size drifts with the season: wet grows them, dry thins them.
            double growth = Seasons.seasonIndex(sim) == 0 ? 1.01
                    : Seasons.seasonIndex(sim) == 2 ? 0.995 : 1.0;
            c.size = (int) Body.clamp(c.size * growth, 100, 5000);
            if (c.place == Types.Place.BEACH) {
                // Steal only from surplus: a colony that took the last
                // meals would starve the camp it lives off.
                if (hasSurplus(sim) && sim.smallWorldRng.chance(0.10)) {
                    stealFromStores(sim, c);
                }
                // A roaring fire smokes a colony out of camp; embers do
                // not. (An earlier cut moved the colony out for any lit
                // fire, and with the fire lit most days it never came
                // back — the camp colony became a first-week story only.)
                if (sim.island.fireLit && sim.island.fireIntensity >= 60
                        && now - c.lastMoveMinute > 3L * Sim.DAY_MINUTES
                        && sim.smallWorldRng.chance(0.08)) {
                    c.place = Types.Place.JUNGLE;
                    c.lastMoveMinute = now;
                    sim.log(now, EventLog.DAILY, -1,
                            "The smoke from the roaring fire has driven " + c.name
                                    + " out of camp. They have moved into the jungle.");
                }
            } else if (c.place == Types.Place.JUNGLE && "the jungle ants".equals(c.name)) {
                // With the fire down to embers — or out — and food in
                // camp, they move back in.
                if ((!sim.island.fireLit || sim.island.fireIntensity < 60)
                        && sim.island.totalMeals(now) > 2
                        && now - c.lastMoveMinute > 3L * Sim.DAY_MINUTES
                        && sim.smallWorldRng.chance(0.08)) {
                    c.place = Types.Place.BEACH;
                    c.lastMoveMinute = now;
                    sim.log(now, EventLog.DAILY, -1,
                            "The jungle ants have moved in under the shelter. "
                                    + "They come and go in a dark line from the jungle.");
                }
            }
        }
    }

    /** One sim-hour: at 22:00, while a colony lives at camp, someone
     *  sleeping on the beach may wake up bitten. One roll a night, so
     *  the log never spams — and the insects' own bite pass is the
     *  background; this is the colony, with a name on it. */
    public void tickHourly(Sim sim) {
        if (sim.hourOfDay() != 22) return;
        if (colonyAt(Types.Place.BEACH) == null) return;
        if (!sim.smallWorldRng.chance(0.25)) return;
        List<Person> sleepers = new ArrayList<>();
        for (Person p : sim.people) {
            if (p.alive && p.ageYears > 0 && p.location == Types.Place.BEACH) sleepers.add(p);
        }
        if (sleepers.isEmpty()) return;
        Person victim = sleepers.get(sim.smallWorldRng.nextInt(sleepers.size()));
        BodyCondition existing = victim.body.getCondition(Types.ConditionType.BITE);
        if (existing == null) {
            victim.body.addCondition(new BodyCondition(Types.ConditionType.BITE,
                    BodyPart.HAND_LEFT, 10, sim.elapsedMinutes, "ant bites"));
        } else {
            // Never push a wound over severity 20: a bite only infects
            // above 20, and these bites alone must never be the reason
            // one gets there (the insects' own stacking still can —
            // that is v1.5 behaviour, not this group's).
            existing.severity = Math.min(20, existing.severity + 5);
        }
        antBites++;
        sim.log(sim.elapsedMinutes, EventLog.HEALTH, victim.id,
                victim.firstName + " woke up covered in ant bites. The shelter ants found " + Phrasing.obj(victim) + " in the night.");
    }

    // ------------------------------------------------------------ notable fish

    /** One fish worth knowing — a name, a place, a size. It is one of
     *  the counted fish, never an extra: catching it is part of an
     *  ordinary fishing take. */
    public static final class NotableFish {
        public String name;
        public Types.Place place;
        /** Length in centimetres. */
        public int sizeCm;
        public int timesSpotted = 0;
        public boolean caught = false;
        public int caughtBy = -1;
        public long caughtMinute = -1;
        public long lastSpottedMinute = -100000;

        public NotableFish(String name, Types.Place place, int sizeCm) {
            this.name = name;
            this.place = place;
            this.sizeCm = sizeCm;
        }

        public Map<String, Object> toJson() {
            Map<String, Object> m = new HashMap<>();
            m.put("name", name);
            m.put("place", place.name());
            m.put("sizeCm", sizeCm);
            m.put("timesSpotted", timesSpotted);
            m.put("caught", caught);
            m.put("caughtBy", caughtBy);
            m.put("caughtMinute", caughtMinute);
            m.put("lastSpottedMinute", lastSpottedMinute);
            return m;
        }

        public static NotableFish fromJson(Map<String, Object> m) {
            Types.Place p;
            try {
                p = Types.Place.valueOf(Json.str(m, "place", "BEACH"));
            } catch (IllegalArgumentException e) {
                p = Types.Place.BEACH;
            }
            NotableFish f = new NotableFish(Json.str(m, "name", "a big fish"), p,
                    Json.integer(m, "sizeCm", 50));
            f.timesSpotted = Json.integer(m, "timesSpotted", 0);
            f.caught = Json.bool(m, "caught", false);
            f.caughtBy = Json.integer(m, "caughtBy", -1);
            f.caughtMinute = Json.lng(m, "caughtMinute", -1);
            f.lastSpottedMinute = Json.lng(m, "lastSpottedMinute", -100000);
            return f;
        }
    }

    /** The notable fish — two from the start, one catchable (the reef)
     *  and one that can be seen for years and never caught (the cove
     *  pool). Never more than three. */
    public final List<NotableFish> notableFish = new ArrayList<>();

    /** A fishing take came back with fish. With a small chance per fish,
     *  the catch was the big one off the reef — the one they had all
     *  seen. The population was already decremented by the take itself,
     *  so this costs nothing extra: the big fish IS one of the fish
     *  caught. Called from {@link WildlifePopulations#take}. */
    public void noteFishCaught(Sim sim, int n) {
        for (NotableFish f : notableFish) {
            // Only the reef fish is where the lines are: fishing happens
            // at the beach. The cove-pool fish is never caught.
            if (f.caught || f.place != Types.Place.BEACH) continue;
            if (f.timesSpotted < 2) continue; // v2.0: "the one they had all seen" has to have been seen
            if (!sim.smallWorldRng.chance(0.03 * n)) continue;
            f.caught = true;
            f.caughtMinute = sim.elapsedMinutes;
            Person fisher = findFisher(sim);
            f.caughtBy = fisher == null ? -1 : fisher.id;
            sim.log(sim.elapsedMinutes, EventLog.FOOD, f.caughtBy,
                    (fisher == null ? "Someone" : fisher.firstName) + " caught " + f.name
                            + " — " + Units.inches(f.sizeCm) + " of fish, the one they had all seen circling the reef.");
            break; // one notable fish per catch
        }
    }

    /** The person out fishing right now, if any. */
    private Person findFisher(Sim sim) {
        for (Person p : sim.people) {
            if (p.alive && p.activity == Types.Activity.FISH) return p;
        }
        return null;
    }

    private static String fishPlaceWords(Types.Place place) {
        switch (place) {
            case COVE: return "turning slow circles in the cove pool";
            case STREAM: return "holding in the current at the stream mouth";
            default: return "circling the reef just offshore";
        }
    }

    /** One sim-day for the notable fish: someone may spot one, and a
     *  new big fish grows into the reef once the old one is gone. */
    public void tickFishDaily(Sim sim) {
        long now = sim.elapsedMinutes;
        for (NotableFish f : notableFish) {
            if (f.caught) continue;
            if (!sim.smallWorldRng.chance(0.05)) continue;
            f.timesSpotted++;
            f.lastSpottedMinute = now;
            Person watcher = randomAliveAdult(sim);
            if (watcher != null) {
                sim.log(now, EventLog.DISCOVERY, watcher.id,
                        watcher.firstName + " saw " + f.name + " again"
                                + (f.place == Types.Place.COVE ? ", turning slow circles."
                                        : ", " + fishPlaceWords(f.place) + "."));
                break; // v2.0: one sighting a day is a story; two at the same minute is a glitch
            }
        }
        boolean hasReefFish = false;
        for (NotableFish f : notableFish) {
            if (!f.caught && f.place == Types.Place.BEACH) hasReefFish = true;
        }
        if (!hasReefFish && notableFish.size() < 3 && sim.smallWorldRng.chance(0.02)) {
            notableFish.add(new NotableFish("the new big one off the reef", Types.Place.BEACH, 48));
            sim.log(now, EventLog.DISCOVERY, -1,
                    "A new big fish has started showing off the reef — broad and slow, and not shy at all.");
        }
    }

    // ------------------------------------------------------------ camp birds

    /** One bird that visits camp — a name, a description, and a habit
     *  of coming back. One of the counted birds, never an extra. */
    public static final class CampBird {
        public String name;
        public String description;
        public Types.Place place = Types.Place.BEACH;
        public int visits = 0;
        public long firstSeenMinute;
        public long lastSeenMinute;
        public int firstSeenBy = -1;
        /** Three visits or more: it lives here now, as far as anyone can tell. */
        public boolean regular = false;

        public CampBird(String name, String description, long firstSeenMinute, int firstSeenBy) {
            this.name = name;
            this.description = description;
            this.firstSeenMinute = firstSeenMinute;
            this.lastSeenMinute = firstSeenMinute;
            this.firstSeenBy = firstSeenBy;
        }

        public Map<String, Object> toJson() {
            Map<String, Object> m = new HashMap<>();
            m.put("name", name);
            m.put("description", description);
            m.put("place", place.name());
            m.put("visits", visits);
            m.put("firstSeenMinute", firstSeenMinute);
            m.put("lastSeenMinute", lastSeenMinute);
            m.put("firstSeenBy", firstSeenBy);
            m.put("regular", regular);
            return m;
        }

        public static CampBird fromJson(Map<String, Object> m) {
            Types.Place p;
            try {
                p = Types.Place.valueOf(Json.str(m, "place", "BEACH"));
            } catch (IllegalArgumentException e) {
                p = Types.Place.BEACH;
            }
            CampBird b = new CampBird(Json.str(m, "name", "a bird"),
                    Json.str(m, "description", "a small bird"),
                    Json.lng(m, "firstSeenMinute", 0), Json.integer(m, "firstSeenBy", -1));
            b.place = p;
            b.visits = Json.integer(m, "visits", 0);
            b.lastSeenMinute = Json.lng(m, "lastSeenMinute", b.firstSeenMinute);
            b.regular = Json.bool(m, "regular", false);
            return b;
        }
    }

    /** The birds that visit camp, in order — at most three, ever. */
    private static final String[] BIRD_NAMES = {"Pip", "Rusty", "Wren"};
    private static final String[] BIRD_DESCRIPTIONS = {
        "a small brown bird with a red cap",
        "a rust-coloured bird with a loud voice",
        "a tiny grey bird that hops more than it flies"
    };

    /** The birds visiting camp right now (at most three). */
    public final List<CampBird> campBirds = new ArrayList<>();
    /** How many birds have ever been named (caps the pool at three). */
    public int birdsNamed = 0;

    /** One sim-day for the camp birds: a new bird may start visiting,
     *  a visitor may come back (three visits makes it a regular), and
     *  one may move on. If the birds are extinct, the camp birds are
     *  gone with them. */
    public void tickBirdsDaily(Sim sim) {
        long now = sim.elapsedMinutes;
        if (sim.wildlifePopulations.isExtinct(Types.Wildlife.BIRDS)) {
            if (!campBirds.isEmpty()) {
                campBirds.clear();
                sim.log(now, EventLog.DAILY, -1,
                        "The camp birds are gone. The mornings are silent now.");
            }
            return;
        }
        if (campBirds.size() < 3 && birdsNamed < BIRD_NAMES.length
                && sim.smallWorldRng.chance(campBirds.isEmpty() ? 0.05 : 0.015)) {
            int idx = birdsNamed++;
            Person spotter = randomAliveAdult(sim);
            CampBird b = new CampBird(BIRD_NAMES[idx], BIRD_DESCRIPTIONS[idx], now,
                    spotter == null ? -1 : spotter.id);
            campBirds.add(b);
            sim.log(now, EventLog.DISCOVERY, b.firstSeenBy,
                    (spotter == null ? "Someone" : spotter.firstName) + " noticed "
                            + b.description + " hanging around camp for crumbs. They have started calling it "
                            + b.name + ".");
        }
        for (CampBird b : new ArrayList<>(campBirds)) {
            if (sim.smallWorldRng.chance(0.20)) {
                b.visits++;
                b.lastSeenMinute = now;
                if (!b.regular && b.visits >= 3) {
                    b.regular = true;
                    sim.log(now, EventLog.DISCOVERY, -1,
                            b.name + " is back at camp again, as if it lives here now.");
                }
            }
            if (sim.smallWorldRng.chance(0.005)) {
                campBirds.remove(b);
                sim.log(now, EventLog.DAILY, -1,
                        b.name + " has not been seen at camp for days. It has moved on.");
            }
        }
    }

    // ------------------------------------------------------------ daily hook

    /** One sim-day: pigs age a day and may be named or fed; colonies
     *  steal and move; fish are spotted; birds visit. Called from
     *  {@code Sim.daily()}. Pig births/deaths/maturation are reconciled
     *  with the population structure in
     *  {@link #syncPigsFromStructure(Sim)}, which runs from the
     *  population's own daily tick — not here. */
    public void tickDaily(Sim sim) {
        for (Pig p : pigs) p.ageDays++;
        maybeNamePig(sim);
        maybeFeedNamedPig(sim);
        tickColoniesDaily(sim);
        tickFishDaily(sim);
        tickBirdsDaily(sim);
    }

    /** A random living adult who is awake, or null. */
    private Person randomAliveAdult(Sim sim) {
        List<Person> awake = new ArrayList<>();
        for (Person p : sim.people) {
            // v1.7.4 sleep coherence: the watcher/spotter/namer is named
            // in the line, so they must actually be up. v1.8.12 (W8):
            // no asleep fallback — the old fallback named a sleeper
            // when everyone slept, which the sleep probe counts as a
            // violation. Callers already handle null.
            if (p.alive && !Realism.small(p) && p.activity != Types.Activity.SLEEP && Realism.inCamp(sim, p)) awake.add(p);
        }
        if (awake.isEmpty()) return null;
        return awake.get(sim.smallWorldRng.nextInt(awake.size()));
    }

    /** One line for the island page. */
    public String summary(Sim sim) {
        StringBuilder sb = new StringBuilder();
        sb.append("Pigs: ").append(pigs.size());
        List<String> named = new ArrayList<>();
        for (Pig p : pigs) if (p.isNamed()) named.add(p.name);
        if (!named.isEmpty()) sb.append(" (named: ").append(String.join(", ", named)).append(")");
        sb.append(". Ant colonies: ").append(colonies.size());
        sb.append(". Notable fish: ");
        List<String> alive = new ArrayList<>();
        for (NotableFish f : notableFish) if (!f.caught) alive.add(f.name);
        sb.append(alive.isEmpty() ? "none" : String.join(", ", alive));
        sb.append(". Camp birds: ");
        if (campBirds.isEmpty()) {
            sb.append("none");
        } else {
            List<String> bs = new ArrayList<>();
            for (CampBird b : campBirds) bs.add(b.name + (b.regular ? " (regular)" : ""));
            sb.append(String.join(", ", bs));
        }
        sb.append(".");
        return sb.toString();
    }

    // ------------------------------------------------------------- persistence

    public SmallWorld() {
        colonies.add(new AntColony("the shelter ants", Types.Place.BEACH, 600));
        colonies.add(new AntColony("the stream ants", Types.Place.STREAM, 900));
        colonies.add(new AntColony("the jungle ants", Types.Place.JUNGLE, 2500));
        notableFish.add(new NotableFish("the big one off the reef", Types.Place.BEACH, 58));
        notableFish.add(new NotableFish("the big one in the cove pool", Types.Place.COVE, 74));
    }

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        List<Object> ps = new ArrayList<>();
        for (Pig p : pigs) ps.add(p.toJson());
        m.put("pigs", ps);
        List<Object> cs = new ArrayList<>();
        for (AntColony c : colonies) cs.add(c.toJson());
        m.put("colonies", cs);
        List<Object> fs = new ArrayList<>();
        for (NotableFish f : notableFish) fs.add(f.toJson());
        m.put("notableFish", fs);
        List<Object> bs = new ArrayList<>();
        for (CampBird b : campBirds) bs.add(b.toJson());
        m.put("campBirds", bs);
        m.put("pigletSexToggle", pigletSexToggle);
        m.put("lastPigBirthLogMinute", lastPigBirthLogMinute);
        m.put("antMealsStolen", antMealsStolen);
        m.put("antBites", antBites);
        m.put("birdsNamed", birdsNamed);
        return m;
    }

    public void fromJson(Map<String, Object> m) {
        // Each list is replaced only when its key is present: an older
        // save has no "smallWorld" key at all, and keeps the
        // constructor-seeded colonies and fish (and pigs seeded from
        // the population structure on the first daily tick).
        if (m.containsKey("pigs")) {
            pigs.clear();
            for (Object o : Json.list(m, "pigs")) {
                if (o instanceof Map) pigs.add(Pig.fromJson((Map<String, Object>) o));
            }
        }
        if (m.containsKey("colonies")) {
            colonies.clear();
            for (Object o : Json.list(m, "colonies")) {
                if (o instanceof Map) colonies.add(AntColony.fromJson((Map<String, Object>) o));
            }
            if (colonies.isEmpty()) colonies.add(new AntColony("the shelter ants", Types.Place.BEACH, 600));
        }
        if (m.containsKey("notableFish")) {
            notableFish.clear();
            for (Object o : Json.list(m, "notableFish")) {
                if (o instanceof Map) notableFish.add(NotableFish.fromJson((Map<String, Object>) o));
            }
        }
        if (m.containsKey("campBirds")) {
            campBirds.clear();
            for (Object o : Json.list(m, "campBirds")) {
                if (o instanceof Map) campBirds.add(CampBird.fromJson((Map<String, Object>) o));
            }
        }
        pigletSexToggle = Json.integer(m, "pigletSexToggle", pigletSexToggle);
        lastPigBirthLogMinute = Json.lng(m, "lastPigBirthLogMinute", lastPigBirthLogMinute);
        antMealsStolen = Json.integer(m, "antMealsStolen", antMealsStolen);
        antBites = Json.integer(m, "antBites", antBites);
        birdsNamed = Json.integer(m, "birdsNamed", birdsNamed);
    }
}
