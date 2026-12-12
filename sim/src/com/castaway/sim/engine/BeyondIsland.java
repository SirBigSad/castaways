package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The world beyond one island (v1.7, group 7): the island is not the
 * whole world. There is another island on the horizon from day one, canoes
 * can get there and back in a day, and other castaways — people who washed
 * up somewhere else — exist, leave signs, and can arrive.
 *
 * <ul>
 *   <li>The second island: on the horizon from the first day — a place,
 *       not a rumour. Someone really looks at it one clear morning
 *       (the sighting), and from then on the camp watches it, names it
 *       ("the far island"), and learns it has its own beach, its own
 *       birds, and fruit the camp does not have. It is never a way out:
 *       reaching it is a place, not an exit, and no rescue is ever
 *       scripted.</li>
 *   <li>Canoe trips: a canoe is a real project, not a dice roll — a
 *       driftwood log hollowed over days by the camp's best tool-maker
 *       (the sea brings the log; the camp's firewood and fibre sit at
 *       zero most days, so no store cost is charged), and a real
 *       structure on the beach (it weathers, it can be maintained, it
 *       can rot away). On calm days two people paddle out at dawn
 *       carrying provisions, and are back by dusk — with fruit, or
 *       fish, or nothing, or a scare.
 *       The sea takes its cut: a trip can turn back in a rising sea, or
 *       be lost — the canoe gone, the crew missing for days until they
 *       lash driftwood together on the far shore and paddle home, or,
 *       rarely, one of them does not come back at all.</li>
 *   <li>Other castaways: rarely, a small boat arrives from the far
 *       island with one or two strangers in it — people with their own
 *       story, who join the camp, eat at the fire, and may one day sail
 *       on again. They are real people in the sim (they work, they
 *       talk, they can fall in love, they can die), not visitors on a
 *       timer. Before anyone arrives, the far island leaves evidence:
 *       smoke on a clear day, a broken dugout washed up on the beach, a
 *       carved message on a piece of bark. A crew that meets someone on
 *       a trip makes first contact, and after that the far island knows
 *       the way here too.</li>
 *   <li>Nothing here makes the sim easier in any way that matters: a
 *       canoe trip brings a few meals at the cost of two workers for a
 *       day, real provisions, and a real chance of harm, and a new mouth
 *       eats. All fate randomness flows through {@code sim.beyondRng}
 *       (a dedicated stream — this group never re-rolls the world's
 *       luck); all text through {@link Phrasing} variant pools and
 *       {@link Sim#log}, so the uniqueness guard applies. State lives on
 *       {@link Sim#beyondIsland} and persists in JSON with tolerant
 *       defaults — a v1.6.2 save loads with the far island on the
 *       horizon, no canoe and no strangers yet.</li>
 * </ul>
 *
 * <p>Root-cause note (v1.7 fix, 2026-11-27): the first cut never built
 * a canoe in 1000 days, staged or live. Four stacked gates, each
 * unreachable on its own: the builder needed TOOL_MAKING &gt; 40, but
 * live play tops out at 7–13 in a whole year (MAKE_TOOL only fires
 * while a tool type is missing, ~60 practices a year at ~0.3 each);
 * the build needed day 60+, but the staged check runs at day 40; a
 * trip needed mutual affinity &ge; 20, but day-0 affinities top out
 * at 11; and the rebuild's lump-sum 12-firewood / 8-fibre cost was
 * never payable at once — measured live, firewood sits at 0–4 and
 * fibre at 0–1 for months on end, and the 1%/day sighting itself
 * never fired in 331 days on seed 20261127. The rebuild below drops
 * all four: the canoe is a progress project any tool-maker can work
 * on (the log is driftwood, the cost is days of skilled work), the
 * day gate is 30, the sighting is day 14 at 2%/day on clear days, and
 * a crew is picked by swimming skill and best affinity with no hard
 * threshold.
 *
 * <p>Called once a day from {@link Sim#daily()} (hook line marked
 * {@code // v1.7 beyond the island:}).
 */
public final class BeyondIsland {

    /** Meals a trip carries as provisions. */
    public static final int TRIP_PROVISIONS = 2;

    /** One canoe trip: who went, what came back. */
    public static final class Trip {
        public int aId;
        public int bId;
        public long day;
        /** "fruit", "fish", "nothing", "scare", "injury", "turned-back" or "lost". */
        public String outcome = "nothing";
        public int mealsBrought;

        public Map<String, Object> toJson() {
            Map<String, Object> m = new HashMap<>();
            m.put("a", aId);
            m.put("b", bId);
            m.put("day", day);
            m.put("outcome", outcome);
            m.put("meals", mealsBrought);
            return m;
        }

        public static Trip fromJson(Map<String, Object> m) {
            Trip t = new Trip();
            t.aId = Json.integer(m, "a", -1);
            t.bId = Json.integer(m, "b", -1);
            t.day = Json.lng(m, "day", 0);
            t.outcome = Json.str(m, "outcome", "nothing");
            t.mealsBrought = Json.integer(m, "meals", 0);
            return t;
        }
    }

    /** One crew missing at sea: out on a lost trip, due back on the
     *  far shore's driftwood. */
    public static final class Missing {
        public int aId;
        public int bId;
        /** Sim minute the crew is due to paddle home (-1 = never). */
        public long returnMinute = -1;

        public Map<String, Object> toJson() {
            Map<String, Object> m = new HashMap<>();
            m.put("a", aId);
            m.put("b", bId);
            m.put("returnMinute", returnMinute);
            return m;
        }

        public static Missing fromJson(Map<String, Object> m) {
            Missing x = new Missing();
            x.aId = Json.integer(m, "a", -1);
            x.bId = Json.integer(m, "b", -1);
            x.returnMinute = Json.lng(m, "returnMinute", -1);
            return x;
        }
    }

    /** The second island has been sighted (really looked at, not just
     *  there — it is on the horizon from day one). */
    public boolean secondIslandSighted;
    /** Sim minute it was first sighted (-1 = never). */
    public long secondIslandMinute = -1;
    /** A canoe has been built (and not broken, lost or rotted). */
    public boolean canoeBuilt;
    /** Sim minute the canoe was built (-1 = never). */
    public long canoeMinute = -1;
    /** Canoe build progress, 0..100 (a real project, worked a little
     *  each day by the best tool-maker). */
    public double canoeProgress;
    /** Person id of the current canoe builder (-1 = none yet). */
    public int canoeBuilderId = -1;
    /** Canoe trips taken, oldest first. */
    public final List<Trip> trips = new ArrayList<>();
    /** Crews currently missing after a lost trip. */
    public final List<Missing> missing = new ArrayList<>();
    /** Person ids of strangers who arrived from the far island. */
    public final List<Integer> arrivals = new ArrayList<>();
    /** The camp has met someone on the far island face to face. */
    public boolean farContactMade;
    /** Sim minute of the last smoke column seen on the far island. */
    public long lastSmokeMinute = -100000;

    // ------------------------------------------------------------ counters (diagnostic, persisted)
    public int sightings;
    public int canoesBuilt;
    public int canoesBroken;
    public int tripsTaken;
    public int tripsTurnedBack;
    public int tripsLost;
    public int tripDeaths;
    public int mealsFromTrips;
    public int tripInjuries;
    public int strangersArrived;
    public int strangerEvents;
    public int smokeSightings;
    public int beachedCanoes;
    public int messagesFound;

    // ------------------------------------------------------------ daily tick

    /** Daily beyond-the-island: sightings, canoe, trips, returns,
     *  evidence, strangers. */
    public void tickDaily(Sim sim) {
        reconcileCanoe(sim);
        maybeSightSecondIsland(sim);
        maybeBuildCanoe(sim);
        maybeCanoeTrip(sim);
        maybeReturnMissing(sim);
        maybeEvidence(sim);
        maybeStrangersArrive(sim);
    }

    /** The canoe is a real structure: it weathers, and if it rots to
     *  nothing the camp has no canoe, whatever the flag said. The
     *  structure is authoritative; the flag follows it. */
    private void reconcileCanoe(Sim sim) {
        if (!canoeBuilt) return;
        if (canoeStructure(sim) != null) return;
        canoeBuilt = false;
        canoeProgress = 0; // a rotted canoe is a new project, not a free rebuild
        canoesBroken++;
        sim.log(sim.elapsedMinutes, EventLog.CRAFT, -1, Phrasing.pick(sim,
                "The canoe is gone — rotted where it lay on the beach, past patching. There is no canoe now, until someone builds another.",
                "Nobody kept the canoe up, and the sea air ate it. What is left on the beach is grey wood, good for nothing but the fire."));
    }

    /** The canoe's structure on the beach, or null. */
    public static Structure canoeStructure(Sim sim) {
        for (Structure s : sim.island.structures) {
            if (s.type == Types.StructureType.CANOE && s.condition > 0) return s;
        }
        return null;
    }

    /** True when a sound canoe is waiting on the beach. */
    public static boolean hasCanoe(Sim sim) {
        return sim.beyondIsland.canoeBuilt && canoeStructure(sim) != null;
    }

    /** True when this person is missing after a lost canoe trip. */
    public static boolean isMissing(Sim sim, int personId) {
        for (Missing m : sim.beyondIsland.missing) {
            if (m.aId == personId || m.bId == personId) return true;
        }
        return false;
    }

    /** Living people currently missing at sea, for the UI. */
    public static List<Person> missingPeople(Sim sim) {
        List<Person> out = new ArrayList<>();
        for (Missing m : sim.beyondIsland.missing) {
            Person a = sim.getPerson(m.aId);
            Person b = sim.getPerson(m.bId);
            if (a != null && a.alive && !out.contains(a)) out.add(a);
            if (b != null && b.alive && !out.contains(b)) out.add(b);
        }
        return out;
    }

    /** One sim-minute for a person missing after a lost trip: they are
     *  ashore on the far island, living off what they can find there —
     *  needs fall, but slowly, and the far shore keeps them alive until
     *  they paddle home. Never kills: the sea already took its cut when
     *  the trip was lost. Called from {@code Agent.tickPerson()} instead
     *  of the normal tick, like {@code Escape.tickAtSea}. */
    public static void tickMissing(Sim sim, Person p) {
        Body b = p.body;
        b.hunger = Body.clamp(b.hunger - 0.008, 0, 100);
        b.thirst = Body.clamp(b.thirst - 0.010, 0, 100);
        b.sleep = Body.clamp(b.sleep - 0.008, 0, 100);
        b.energy = Body.clamp(b.energy - 0.005, 0, 100);
        b.comfort = Body.clamp(b.comfort - 0.005, 0, 100);
        b.social = Body.clamp(b.social - 0.004, 0, 100);
        b.hygiene = Body.clamp(b.hygiene - 0.004, 0, 100);
        double warmthTarget = sim.isNight() ? 45 : 60;
        b.warmth = Body.clamp(b.warmth + (warmthTarget - b.warmth) * 0.004, 0, 100);
    }

    private void maybeSightSecondIsland(Sim sim) {
        if (secondIslandSighted) return;
        if (sim.dayNumber() < 14) return;
        if (sim.island.storm || sim.island.rainMmPerHour > 2) return;
        if (!sim.beyondRng.chance(0.020)) return;
        secondIslandSighted = true;
        secondIslandMinute = sim.elapsedMinutes;
        sightings++;
        // The watcher is a living adult — the line used to name Daniel
        // whether he was alive or not.
        String watcher = "Someone";
        for (Person p : sim.people) {
            if (p.alive && !Realism.small(p)) { watcher = p.firstName; break; }
        }
        final String w = watcher;
        sim.log(sim.elapsedMinutes, EventLog.DISCOVERY, -1, Phrasing.pick(sim,
                "On a clear morning, someone saw it: a smudge of green on the horizon, where the sea meets the sky. Another island.",
                "There is another island out there. It was visible at dawn today, low and green, and then the haze took it again.",
                w + " was watching the sea and saw land — another island, far off, with its own shape against the sky."));
    }

    /** The best tool-maker available to work the canoe log today, or
     *  null. Any living adult can work it — skill sets the pace, not
     *  the permission: the old TOOL_MAKING &gt; 40 gate was unreachable
     *  (live play tops out near 10 in a year). v1.7.5: the builder
     *  must be awake — the canoe lines are CRAFT, a waking category,
     *  and the night watcher can still be asleep at 09:00. */
    private static Person bestBuilder(Sim sim) {
        Person best = null;
        double bestSkill = -1;
        for (Person p : sim.people) {
            if (!p.alive || p.ageYears < 18 || p.exiled || p.pregnant) continue;
            if (isMissing(sim, p.id) || Escape.isAtSea(sim, p.id)) continue;
            if (p.body.overallHealth() < 40) continue;
            if (p.activity == Types.Activity.SLEEP) continue;
            double s = p.skill(Types.Skill.TOOL_MAKING);
            if (s > bestSkill) { bestSkill = s; best = p; }
        }
        return best;
    }

    /** The canoe is a project: a driftwood log hollowed a little each
     *  day, paced by the builder's tool-making skill. The log itself
     *  costs the camp nothing from its stores — the sea brings logs to
     *  the beach, and the camp's firewood and fibre sit at zero most
     *  days, so any lump-sum store cost would sit unmet for months
     *  (measured: firewood 0–4, fibre 0–1 across a whole year). The
     *  real cost is time: days of a skilled person's work, and the
     *  trip's provisions and risk once it sails. */
    private void maybeBuildCanoe(Sim sim) {
        if (canoeBuilt) return;
        if (!secondIslandSighted) return;
        if (sim.dayNumber() < 30) return;
        Person builder = bestBuilder(sim);
        if (builder == null) return;
        long now = sim.elapsedMinutes;
        if (canoeProgress <= 0) {
            canoeBuilderId = builder.id;
            sim.log(now, EventLog.CRAFT, builder.id, Phrasing.pick(sim,
                    builder.firstName + " has started on a canoe — a driftwood log dragged up the beach, to be hollowed out and sealed. It will take days.",
                    "There is a log on the beach now, marked for a canoe. " + builder.firstName + " is hollowing it, a little at a time."));
        }
        canoeProgress += 6 + builder.skill(Types.Skill.TOOL_MAKING);
        if (canoeProgress < 100) return;
        canoeProgress = 100;
        canoeBuilt = true;
        canoeMinute = now;
        canoesBuilt++;
        builder.practice(Types.Skill.TOOL_MAKING, 2.0, now);
        sim.island.structures.add(new Structure(Types.StructureType.CANOE, Types.Place.BEACH,
                now, "a dugout canoe, built by " + builder.firstName));
        sim.log(now, EventLog.CRAFT, builder.id, Phrasing.pick(sim,
                builder.firstName + " finished the canoe — a hollowed log, sealed and steady. It sits on the beach, waiting for a calm day.",
                "There is a canoe on the beach now. " + builder.firstName + " built it out of a single log, and it floats."));
        for (Person q : sim.people) {
            if (q.alive && q.id != builder.id) q.mind.hope = Mind.clamp(q.mind.hope + 1);
        }
        builder.mind.hope = Mind.clamp(builder.mind.hope + 2);
    }

    /** Two adults who can paddle today: alive, grown, healthy enough,
     *  not exiled, not pregnant, not already away (missing or at sea on
     *  the raft). The lead paddler is the strongest swimmer; the second
     *  is whoever likes the lead paddler best — no hard affinity gate
     *  (the old &ge; 20 gate never fired: day-0 affinities top out at
     *  11). */
    private static Person[] pickCrew(Sim sim) {
        Person a = null, b = null;
        double bestSwim = -1;
        for (Person p : sim.people) {
            if (!crewEligible(sim, p)) continue;
            double s = p.skill(Types.Skill.SWIMMING);
            if (s > bestSwim) { bestSwim = s; a = p; }
        }
        if (a == null) return null;
        double bestAff = -1000;
        for (Person p : sim.people) {
            if (p.id == a.id || !crewEligible(sim, p)) continue;
            double aff = p.affinityTo(a.id);
            if (aff > bestAff) { bestAff = aff; b = p; }
        }
        if (b == null) return null;
        return new Person[]{a, b};
    }

    private static boolean crewEligible(Sim sim, Person p) {
        if (!p.alive || p.ageYears < 18 || p.exiled || p.pregnant) return false;
        if (isMissing(sim, p.id) || Escape.isAtSea(sim, p.id)) return false;
        if (p.body.overallHealth() < 40) return false;
        // v1.7.5: the crew must be awake — every trip line is a waking
        // category attributed to the crew, and a dawn departure cannot
        // take a sleeping person.
        if (p.activity == Types.Activity.SLEEP) return false;
        return true;
    }

    /** Meals available to carry aboard: the stores, then the wreck
     *  salvage on the beach. */
    private static double provisionsAvailable(Sim sim) {
        return sim.island.totalMeals(sim.elapsedMinutes) + sim.island.salvageMealsLeft;
    }

    /** Take up to `n` meals for the trip: stores first, then salvage. */
    private static double takeProvisions(Sim sim, int n) {
        double taken = 0;
        for (FoodItem f : new ArrayList<>(sim.island.foodStores)) {
            if (taken >= n) break;
            if (f.kind == Types.FoodKind.SALVAGE_WATER || f.isSpoiled(sim.elapsedMinutes)) continue;
            double take = Math.min(f.meals, n - taken);
            f.meals -= take;
            taken += take;
            if (f.meals <= 0 && f.litres <= 0) sim.island.foodStores.remove(f);
        }
        if (taken < n && sim.island.salvageMealsLeft > 0) {
            double take = Math.min(sim.island.salvageMealsLeft, n - taken);
            sim.island.salvageMealsLeft -= (int) take;
            taken += take;
        }
        return taken;
    }

    /** Remove the canoe structure and clear the flag (broken, lost).
     *  Progress resets: the next canoe is a new project, paid for again. */
    private static void loseCanoe(Sim sim) {
        Structure c = canoeStructure(sim);
        if (c != null) sim.island.structures.remove(c);
        sim.beyondIsland.canoeBuilt = false;
        sim.beyondIsland.canoeProgress = 0;
        sim.beyondIsland.canoesBroken++;
    }

    /** Two people paddle to the far island at dawn and are back by
     *  dusk — or they turn back in a rising sea, or they do not come
     *  back at all. Weather (sea state), current and provisions are
     *  real gates, not flavour: a rough sea bars the trip, a strong
     *  current makes turning back and being lost likelier, and the trip
     *  eats two meals the camp will not get back. */
    private void maybeCanoeTrip(Sim sim) {
        if (!canoeBuilt) return;
        if (sim.island.storm) return;
        if (Ocean.seaState(sim) > 2) return;
        if (provisionsAvailable(sim) < TRIP_PROVISIONS) return;
        if (!sim.beyondRng.chance(0.01)) return; // v2.0 realism: was 0.05 (a crossing every three weeks)
        Person[] crew = pickCrew(sim);
        if (crew == null) return;
        Person a = crew[0], b = crew[1];
        long now = sim.elapsedMinutes;
        takeProvisions(sim, TRIP_PROVISIONS);
        Trip trip = new Trip();
        trip.aId = a.id;
        trip.bId = b.id;
        trip.day = sim.dayNumber() + 1;
        tripsTaken++;
        double seaState = Ocean.seaState(sim);
        double current = sim.ocean.currentKnots;
        // v1.8.4 G2 SkyTime: a navigator aboard steers by the
        // stars — both risks fall by the trip factor (0.7 with a
        // navigator aboard, 1.0 otherwise). Mirror:
        // SkyTime.resolveTripOutcome uses this same roll.
        double riskF = sim.skyTime.tripRiskFactor(sim, a.id, b.id);
        double pTurn = (0.08 + 0.02 * seaState + 0.02 * current) * riskF;
        double pLost = (0.04 + 0.02 * seaState + 0.05 * Ocean.swimRisk(sim)) * riskF;
        double roll = sim.beyondRng.nextDouble();
        if (roll < pTurn) {
            trip.outcome = "turned-back";
            tripsTurnedBack++;
            sim.log(now, EventLog.SOCIAL, a.id, Phrasing.pick(sim,
                    a.firstName + " and " + b.firstName + " set out for the far island, but the sea rose under them and the current pushed them back. They came home wet and empty-handed, and glad of it.",
                    "The canoe turned back halfway — the water got rough and " + a.firstName + " decided the far island would keep. They were back before dark, with nothing to show for it but the trip."));
        } else if (roll < pTurn + pLost) {
            trip.outcome = "lost";
            tripsLost++;
            resolveLostTrip(sim, a, b, trip);
        } else {
            resolveReachedTrip(sim, a, b, trip);
        }
        trips.add(trip);
    }

    /** The trip reached the far island. Fruit, fish, nothing — or a
     *  cut in the surf, or a cracked canoe on the way home. One trip in
     *  seven or so, the crew meets someone on the far shore: first
     *  contact, and after that the far island knows the way here. */
    private void resolveReachedTrip(Sim sim, Person a, Person b, Trip trip) {
        long now = sim.elapsedMinutes;
        double roll = sim.beyondRng.nextDouble();
        if (roll < 0.05) {
            // The sea takes its cut: someone is hurt.
            trip.outcome = "injury";
            tripInjuries++;
            Person hurt = sim.beyondRng.chance(0.5) ? a : b;
            hurt.body.addCondition(new BodyCondition(Types.ConditionType.CUT, BodyPart.HAND_RIGHT, 25,
                    now, "a cut from the canoe tipping in the surf"));
            sim.log(now, EventLog.HEALTH, hurt.id, Phrasing.pick(sim,
                    a.firstName + " and " + b.firstName + " went to the far island, and the canoe tipped in the surf coming home. " + hurt.firstName + " came back cut and soaked, and lucky.",
                    "The trip to the far island nearly ended badly — the canoe shipped water and " + hurt.firstName + " was cut on the rocks getting it ashore."));
        } else if (roll < 0.10) {
            // The canoe breaks: the trip still happened, but there is no boat now.
            trip.outcome = "scare";
            loseCanoe(sim);
            sim.log(now, EventLog.SOCIAL, a.id, Phrasing.pick(sim,
                    a.firstName + " and " + b.firstName + " made it to the far island and back, but the canoe cracked on a rock coming in. There is no canoe now, until someone builds another.",
                    "The canoe is broken. " + a.firstName + " and " + b.firstName + " are all right, and the far island is still out there, and the boat is not."));
        } else if (roll < 0.55) {
            trip.outcome = "fruit";
            int meals = 2 + sim.beyondRng.nextInt(4);
            trip.mealsBrought = meals;
            mealsFromTrips += meals;
            FoodItem food = new FoodItem(Types.FoodKind.FRUIT, meals,
                    now + 7L * Sim.DAY_MINUTES);
            sim.island.foodStores.add(food);
            sim.log(now, EventLog.FOOD, a.id, Phrasing.pick(sim,
                    a.firstName + " and " + b.firstName + " paddled to the far island and came back with " + meals + " meals of fruit the camp has never tasted — small, sweet, and gone too fast.",
                    "A trip to the far island brought back fruit — " + meals + " meals of something new, with seeds the camp is already saving."));
        } else if (roll < 0.85) {
            trip.outcome = "fish";
            int meals = 1 + sim.beyondRng.nextInt(3);
            trip.mealsBrought = meals;
            mealsFromTrips += meals;
            FoodItem food = new FoodItem(Types.FoodKind.FISH_RAW, meals,
                    now + 2L * Sim.DAY_MINUTES);
            sim.island.foodStores.add(food);
            sim.log(now, EventLog.FOOD, a.id, Phrasing.pick(sim,
                    a.firstName + " and " + b.firstName + " fished the far island's shallows and came back with " + meals + " meals of fish.",
                    "They paddled out, fished where the water is deep and clear, and came home with fish for dinner."));
        } else {
            trip.outcome = "nothing";
            sim.log(now, EventLog.SOCIAL, a.id, Phrasing.pick(sim,
                    a.firstName + " and " + b.firstName + " went to the far island and came back with nothing but the trip itself — and they did not seem to mind.",
                    "A day on the far island, and nothing to show for it but salt on their skin and a good story."));
        }
        a.practice(Types.Skill.SWIMMING, 0.5, now);
        b.practice(Types.Skill.SWIMMING, 0.5, now);
        if (!farContactMade && sim.beyondRng.chance(0.15)) {
            farContactMade = true;
            Person met = sim.beyondRng.chance(0.5) ? a : b;
            sim.log(now, EventLog.DISCOVERY, met.id, Phrasing.pick(sim,
                    "On the far island, " + met.firstName + " found footprints in the sand that were not theirs — and then the person who made them, watching from the trees. They are not alone over there.",
                    met.firstName + " met someone on the far island today — a stranger living over there, alone, who shared a meal and pointed at the sea, and at this island, as if to ask who else was out here."));
            for (Person p : sim.people) {
                if (p.alive) p.mind.hope = Mind.clamp(p.mind.hope + 2);
            }
        }
    }

    /** The trip is lost: the canoe is gone, the crew is missing. Most
     *  come home in a few days on a driftwood raft they lashed together
     *  on the far shore; rarely, the sea takes one of them. */
    private void resolveLostTrip(Sim sim, Person a, Person b, Trip trip) {
        long now = sim.elapsedMinutes;
        loseCanoe(sim);
        Person weaker = a.skill(Types.Skill.SWIMMING) <= b.skill(Types.Skill.SWIMMING) ? a : b;
        Person other = weaker == a ? b : a;
        Missing m = new Missing();
        m.aId = a.id;
        m.bId = b.id;
        m.returnMinute = now + (2 + sim.beyondRng.nextInt(3)) * Sim.DAY_MINUTES;
        boolean drowned = sim.beyondRng.chance(0.03); // v2.0 realism: was 0.12 per lost crossing
        if (drowned) {
            tripDeaths++;
            sim.die(weaker, Types.DeathCause.DROWNING,
                    "was lost at sea on the way to the far island, and did not come back");
            if (weaker == a) m.aId = b.id;
            else m.bId = a.id;
            sim.log(now, EventLog.DAILY, other.id, Phrasing.pick(sim,
                    a.firstName + " and " + b.firstName + " did not come back from the far island. The canoe is gone, and " + weaker.firstName + " is gone with the sea. " + other.firstName + " is out there somewhere, if the current was kind.",
                    "The canoe never came home. " + weaker.firstName + " was lost on the way to the far island, and " + other.firstName + " has not been seen since."));
            missing.add(m);
            return;
        }
        missing.add(m);
        sim.log(now, EventLog.DAILY, a.id, Phrasing.pick(sim,
                a.firstName + " and " + b.firstName + " did not come back from the far island. The canoe is gone — carried off by the current — and nobody on the beach knows where they are.",
                "The canoe is lost and so are " + a.firstName + " and " + b.firstName + ". They set out at dawn and the sea took the boat, and now the camp watches the horizon for them."));
        for (Person p : sim.people) {
            if (p.alive && p.id != a.id && p.id != b.id) {
                p.mind.hope = Mind.clamp(p.mind.hope - 4);
                p.mind.willToLive = Mind.clamp(p.mind.willToLive - 1);
            }
        }
    }

    /** Crews whose day has come paddle home on driftwood they lashed
     *  together on the far shore — tired, hungry, and alive. */
    private void maybeReturnMissing(Sim sim) {
        long now = sim.elapsedMinutes;
        List<Missing> done = new ArrayList<>();
        for (Missing m : missing) {
            if (now < m.returnMinute) continue;
            done.add(m);
            Person a = sim.getPerson(m.aId);
            Person b = sim.getPerson(m.bId);
            List<Person> home = new ArrayList<>();
            // A loss that drowned one of the pair points both slots at
            // the survivor — count them once.
            if (a != null && a.alive) home.add(a);
            if (b != null && b.alive && (a == null || b.id != a.id)) home.add(b);
            if (home.isEmpty()) continue;
            for (Person p : home) {
                p.location = Types.Place.BEACH;
                p.practice(Types.Skill.SWIMMING, 1.0, now);
                p.mind.remember("The days we were lost on the far island, and the paddle home on driftwood.");
            }
            String names = home.size() == 2
                    ? home.get(0).firstName + " and " + home.get(1).firstName
                    : home.get(0).firstName;
            sim.log(now, EventLog.DAILY, home.get(0).id, Phrasing.pick(sim,
                    names + " came home. They lashed driftwood together on the far island and paddled back across the open water, and the whole camp ran down to the beach to meet them.",
                    "They are back. " + names + " made it home from the far island on a raft of driftwood, sunburned and starving and alive."));
            for (Person p : sim.people) {
                if (p.alive) p.mind.hope = Mind.clamp(p.mind.hope + 2);
            }
        }
        missing.removeAll(done);
    }

    /** Evidence that other castaways exist elsewhere — before anyone
     *  ever arrives. Smoke on the far island, a broken dugout washed
     *  up on the beach, a carved message on a piece of bark. */
    private void maybeEvidence(Sim sim) {
        long now = sim.elapsedMinutes;
        if (secondIslandSighted && now - lastSmokeMinute >= 14L * Sim.DAY_MINUTES
                && sim.beyondRng.chance(0.004)) {
            lastSmokeMinute = now;
            smokeSightings++;
            sim.log(now, EventLog.DISCOVERY, -1, Phrasing.pick(sim,
                    "A thin column of smoke rose from the far island today, and stayed up all afternoon. Someone over there keeps a fire.",
                    "Smoke, from the far island — a thin grey line against the sky, where nobody should be living at all.",
                    "Someone on the far island lit a fire today. The camp watched the smoke until dark."));
        }
        if (sim.dayNumber() >= 90 && sim.beyondRng.chance(0.002)) {
            beachedCanoes++;
            sim.island.addResource(Types.Resource.FIREWOOD, 2);
            sim.log(now, EventLog.DISCOVERY, -1, Phrasing.pick(sim,
                    "A broken dugout canoe washed up on the beach — not theirs, cracked down the middle, salt-grey and old. Someone else out there builds boats too.",
                    "The sea left a broken canoe on the sand today. It is not the camp's — the wood is wrong, the shape is wrong. Someone else paddles these waters."));
        }
        if (sim.dayNumber() >= 90 && sim.beyondRng.chance(0.003)) {
            messagesFound++;
            sim.log(now, EventLog.DISCOVERY, -1, Phrasing.pick(sim,
                    "A piece of bark washed up with marks carved into it — lines and notches, in a hand nobody here knows. A message, from someone, somewhere else.",
                    "Someone found a carved stick on the beach: notches cut deep, in a pattern, like a count of days. A message from the far island, or from further still.",
                    "A scrap of wood came in with the tide, carved with a row of small marks. Nobody can read it, but somebody meant it to be read."));
        }
    }

    /** Strangers arrive from the far island — rarely, and at most two
     *  boats. After first contact on a trip, they know the way here and
     *  come twice as often. */
    private void maybeStrangersArrive(Sim sim) {
        if (strangerEvents >= 2) return;
        if (sim.dayNumber() < 120) return;
        if (!sim.beyondRng.chance(farContactMade ? 0.004 : 0.002)) return;
        strangerEvents++;
        int count = 1 + (sim.beyondRng.chance(0.4) ? 1 : 0);
        for (int i = 0; i < count; i++) {
            String first = pickStrangerName(sim);
            sim.beyondRng.chance(0.5); // keep the draw; the name decides (Ravi was "she")
            boolean female = first.equals("Nia") || first.equals("Ilsa") || first.equals("Maren") || first.equals("Sana");
            int age = 20 + sim.beyondRng.nextInt(26);
            Person stranger = new Person(sim.nextPersonId++, first, "Farshore", age, female,
                    "castaway from the far island",
                    "Washed up from the other island in a small boat.",
                    new Mind(40 + sim.beyondRng.nextInt(25), 40 + sim.beyondRng.nextInt(25),
                            40 + sim.beyondRng.nextInt(25), 40 + sim.beyondRng.nextInt(25),
                            40 + sim.beyondRng.nextInt(25)));
            stranger.body.hunger = 60;
            stranger.body.thirst = 60;
            stranger.body.sleep = 50;
            stranger.body.energy = 60;
            stranger.mind.willToLive = 60 + sim.beyondRng.nextInt(20);
            stranger.mind.hope = 55;
            stranger.location = Types.Place.BEACH;
            stranger.skills[Types.Skill.SWIMMING.ordinal()] = 15 + sim.beyondRng.nextInt(20);
            Clothing.seedArrivalOutfit(stranger);
            stranger.mind.remember("I sailed here from the far island, and found people.");
            sim.people.add(stranger);
            arrivals.add(stranger.id);
            stranger.cameMinute = sim.elapsedMinutes;
            strangersArrived++;
            // v2.0: two people in one boat arrive as one event, not two boats in the same minute.
            if (Phrasing.usedWithin(sim, "far-island-boat", 30)) {
                sim.log(sim.elapsedMinutes, EventLog.DISCOVERY, stranger.id, first + " was in the boat too.");
            } else {
            Phrasing.markUsed(sim, "far-island-boat");
            sim.log(sim.elapsedMinutes, EventLog.DISCOVERY, stranger.id, Phrasing.pick(sim,
                    "A small boat came in from the far island today, with " + first + " in it — a stranger, sunburned and smiling, who has been alone on the other island for months.",
                    "The camp has a new person: " + first + ", who sailed in from the far island in a boat " + Phrasing.subj(stranger) + " built " + Phrasing.refl(stranger) + ". " + Phrasing.subjCap(stranger) + " asks if there is food, and then if there is room."));
            }
            for (Person p : sim.people) {
                if (p.alive && p.id != stranger.id) {
                    p.mind.hope = Mind.clamp(p.mind.hope + 3);
                    p.mind.remember("The day " + first + " arrived from the far island.");
                }
            }
        }
    }

    /** A stranger's first name — never one the camp already uses, so
     *  two living people are never the same name. */
    private static String pickStrangerName(Sim sim) {
        String[] names = {"Nia", "Tomas", "Ilsa", "Ravi", "Maren", "Joss", "Kei", "Sana"};
        List<String> free = new ArrayList<>();
        for (String n : names) {
            boolean used = false;
            for (Person p : sim.people) {
                if (n.equals(p.firstName)) { used = true; break; }
            }
            if (!used) free.add(n);
        }
        if (free.isEmpty()) return names[sim.beyondRng.nextInt(names.length)];
        return free.get(sim.beyondRng.nextInt(free.size()));
    }

    // ------------------------------------------------------------ person page / front

    /** Front-page line about the world beyond. The far island is on
     *  the horizon from day one, so this is never empty: it is a place
     *  the camp can see, long before anyone can reach it. */
    public String frontLine(Sim sim) {
        StringBuilder sb = new StringBuilder();
        sb.append("Another island lies on the horizon — the far island, too far to swim to. ");
        if (secondIslandSighted) {
            sb.append("First clearly seen day ").append(secondIslandMinute / Sim.DAY_MINUTES + 1).append(". ");
        }
        if (canoeBuilt) sb.append("The camp has a canoe. ");
        else if (canoeProgress > 0) sb.append("A canoe is taking shape on the beach. ");
        if (!missing.isEmpty()) {
            sb.append(missingPeople(sim).size()).append(" missing at sea. ");
        }
        if (tripsTaken > 0) {
            sb.append(tripsTaken).append(tripsTaken == 1 ? " canoe trip" : " canoe trips")
                    .append(", ").append(mealsFromTrips).append(" meals brought back. ");
        }
        if (smokeSightings + beachedCanoes + messagesFound > 0) {
            sb.append("Signs of other people: ")
                    .append(smokeSightings + beachedCanoes + messagesFound)
                    .append(" so far. ");
        }
        if (strangersArrived > 0) {
            sb.append(strangersArrived).append(strangersArrived == 1 ? " stranger" : " strangers")
                    .append(" arrived from the far island. ");
        }
        return sb.toString().trim();
    }

    // ------------------------------------------------------------ persistence

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        m.put("secondIslandSighted", secondIslandSighted);
        m.put("secondIslandMinute", secondIslandMinute);
        m.put("canoeBuilt", canoeBuilt);
        m.put("canoeMinute", canoeMinute);
        m.put("canoeProgress", canoeProgress);
        m.put("canoeBuilderId", canoeBuilderId);
        List<Object> tr = new ArrayList<>();
        for (Trip t : trips) tr.add(t.toJson());
        m.put("trips", tr);
        List<Object> mi = new ArrayList<>();
        for (Missing x : missing) mi.add(x.toJson());
        m.put("missing", mi);
        List<Object> ar = new ArrayList<>(arrivals);
        m.put("arrivals", ar);
        m.put("farContactMade", farContactMade);
        m.put("lastSmokeMinute", lastSmokeMinute);
        m.put("sightings", sightings);
        m.put("canoesBuilt", canoesBuilt);
        m.put("canoesBroken", canoesBroken);
        m.put("tripsTaken", tripsTaken);
        m.put("tripsTurnedBack", tripsTurnedBack);
        m.put("tripsLost", tripsLost);
        m.put("tripDeaths", tripDeaths);
        m.put("mealsFromTrips", mealsFromTrips);
        m.put("tripInjuries", tripInjuries);
        m.put("strangersArrived", strangersArrived);
        m.put("strangerEvents", strangerEvents);
        m.put("smokeSightings", smokeSightings);
        m.put("beachedCanoes", beachedCanoes);
        m.put("messagesFound", messagesFound);
        return m;
    }

    public void fromJson(Map<String, Object> m) {
        secondIslandSighted = Json.bool(m, "secondIslandSighted", false);
        secondIslandMinute = Json.lng(m, "secondIslandMinute", -1);
        canoeBuilt = Json.bool(m, "canoeBuilt", false);
        canoeMinute = Json.lng(m, "canoeMinute", -1);
        canoeProgress = Json.num(m, "canoeProgress", 0);
        canoeBuilderId = Json.integer(m, "canoeBuilderId", -1);
        trips.clear();
        for (Object o : Json.list(m, "trips")) {
            if (o instanceof Map) trips.add(Trip.fromJson((Map<String, Object>) o));
        }
        missing.clear();
        for (Object o : Json.list(m, "missing")) {
            if (o instanceof Map) missing.add(Missing.fromJson((Map<String, Object>) o));
        }
        arrivals.clear();
        for (Object o : Json.list(m, "arrivals")) {
            if (o instanceof Number) arrivals.add(((Number) o).intValue());
        }
        farContactMade = Json.bool(m, "farContactMade", false);
        lastSmokeMinute = Json.lng(m, "lastSmokeMinute", -100000);
        sightings = Json.integer(m, "sightings", 0);
        canoesBuilt = Json.integer(m, "canoesBuilt", 0);
        canoesBroken = Json.integer(m, "canoesBroken", 0);
        tripsTaken = Json.integer(m, "tripsTaken", 0);
        tripsTurnedBack = Json.integer(m, "tripsTurnedBack", 0);
        tripsLost = Json.integer(m, "tripsLost", 0);
        tripDeaths = Json.integer(m, "tripDeaths", 0);
        mealsFromTrips = Json.integer(m, "mealsFromTrips", 0);
        tripInjuries = Json.integer(m, "tripInjuries", 0);
        strangersArrived = Json.integer(m, "strangersArrived", 0);
        strangerEvents = Json.integer(m, "strangerEvents", 0);
        smokeSightings = Json.integer(m, "smokeSightings", 0);
        beachedCanoes = Json.integer(m, "beachedCanoes", 0);
        messagesFound = Json.integer(m, "messagesFound", 0);
        // A save from the first cut has a canoe flag but no structure
        // reconciliation and no progress: a flagged canoe with no CANOE
        // structure is reconciled on the next daily tick.
        if (canoeBuilt && canoeProgress < 100) canoeProgress = 100;
    }
}
