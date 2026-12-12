package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The outside world touching the island (v1.6 group 7).
 *
 * <p>The island is not sealed off from the world — the world reaches it
 * on its own schedule, never on demand, and never as a rescue:
 *
 * <ul>
 *   <li><b>driftwood</b> — the sea washes things up: wood, rope, a
 *       bottle, a crate from a ship, a shoe, a life vest, fishing gear.
 *       Arrivals are logged, found by whoever walks the beach, and
 *       become camp property or a personal find (and sometimes a brief
 *       dispute over which);</li>
 *   <li><b>bottles</b> — a message in a bottle is a real object with
 *       real text, written by someone, somewhere else, at some other
 *       time. The camp reads it, talks about it, keeps it. Messages
 *       are varied and in-world — never meta, never about the
 *       simulation;</li>
 *   <li><b>planes overhead</b> — rare, on their own schedule: a distant
 *       sound, a speck, hope spiking, people running to the beach and
 *       waving — and the plane not seeing them. The hope swing follows
 *       the same shape as the other big hope events (a birth lifts
 *       hope +8, a tsunami costs −8): a spike, then a dash, net down.
 *       Planes are this class's event source; they never rescue
 *       anyone;</li>
 *   <li><b>multi-year storm patterns</b> — hurricane seasons and
 *       drought years as year-scale regimes. These live in
 *       {@link Macro} as an extension of the X5 year regime
 *       ({@code yearType}), not a parallel climate: they stack as one
 *       more year-scale term in the shared
 *       {@link Macro#rainMultiplier} / {@link Macro#tempDelta}
 *       accessors, so the four timescales in
 *       {@code Sim.updateWeather} stay four. A hurricane season also
 *       brings real hurricanes (this class, daily roll while the
 *       season runs); a drought year brings low rain and — through the
 *       shared rain term — low stream flow, because
 *       {@link WaterModel} feeds the stream from the rain;</li>
 *   <li><b>sharks while swimming</b> — the sea has sharks: sightings
 *       (fear, a log line), close encounters, and rare attacks (injury,
 *       never a guaranteed kill; a person alone far out is at real
 *       risk);</li>
 *   <li><b>rip tides</b> — a current that pulls a swimmer out: a swim
 *       can turn into a rescue (someone notices and helps — or
 *       doesn't) or a drowning
 *       ({@link Types.DeathCause#DROWNING} already exists);</li>
 *   <li><b>reef cuts</b> — wading the reef cuts feet (a
 *       {@link Types.ConditionType#CUT}, which can infect through the
 *       existing wound progression in {@code Agent}), worse at low
 *       tide, worse barefoot — the cast's footwear is part of their
 *       arrival outfit, and shoes that have worn out stop protecting.</li>
 * </ul>
 *
 * <p>Sea hazards are read off the fishing activity: fishing happens
 * wading in the shallows, so a person with activity
 * {@link Types.Activity#FISH} is the person in the water. The stream
 * wash ({@link Types.Activity#SWIM}) is fresh water — no sharks, no
 * rip tide, no reef there.
 *
 * <p>Balance: outside-world events are rare seasoning, not a supply
 * pipeline. Driftwood brings at most a few meals a month and mostly
 * brings nothing edible at all; planes never rescue anyone; a
 * hurricane is a bad storm, not a wipe; sharks and rip tides kill
 * rarely and only the exposed. All randomness flows through
 * {@code sim.rng}. All state persists in JSON with tolerant defaults,
 * so a v1.5 save (no "outside" key) loads with nothing yet washed up
 * and no plane yet seen.
 *
 * <p>Hooks in {@code Sim}: one field ({@code outside}), one hourly call
 * ({@link #tickHourly}), one daily call ({@link #tickDaily}), and the
 * persistence lines.
 */
public final class OutsideWorld {

    // ------------------------------------------------------------ rates

    /** Daily chance of something washing up on the beach (~25/year). */
    public static final double DRIFTWOOD_DAILY_P = 0.06;
    /** Driftwood is twice as likely after a storm has stirred the sea. */
    public static final double DRIFTWOOD_STORM_MULTIPLIER = 2.0;
    /** Daily chance of a plane flying over (~2/year). Rare, on its own
     *  schedule — and it never sees them. */
    public static final double PLANE_DAILY_P = 0.006;
    /** Daily chance of a hurricane passing, while a hurricane season
     *  runs (~1 per season). */
    public static final double HURRICANE_DAILY_P = 0.03;
    /** Per hour in the shallows: a shark seen out beyond the breakers. */
    public static final double SHARK_SIGHTING_PER_FISH_HOUR = 0.002;
    /** Per hour on the beach, awake in daylight (not fishing): a shark
     *  seen from the sand. Sleepers do not see fins. */
    public static final double SHARK_SIGHTING_PER_BEACH_HOUR = 0.0004;
    /** Per hour in the shallows: a shark comes close. */
    public static final double SHARK_ENCOUNTER_PER_FISH_HOUR = 0.0012;
    /** Per hour in the shallows: a shark attacks. Doubled when the
     *  swimmer is alone in the water. Injury only, never a kill. */
    public static final double SHARK_ATTACK_PER_FISH_HOUR = 0.00012;
    /** Rip-tide chance per hour in the shallows = this ×
     *  {@link Ocean#swimRisk(Sim)} (0..0.6). */
    public static final double RIP_TIDE_BASE = 0.0008; // v2.0 hazard pass: was 0.004 (rip tides were 70% of all deaths once killings were rare)
    /** Per hour wading the reef: a cut foot. Multiplied by tide and
     *  footwear (see {@link #reefCutChance}). */
    public static final double REEF_CUT_PER_FISH_HOUR = 0.0015;

    // ------------------------------------------------------------ state

    /** Things washed up, all kinds. */
    public int driftwoodCount;
    public int bottlesFound;
    public int cratesFound;
    public int cratesUseful;
    public int cratesJunk;
    public int cratesDamaged;
    public int planesSeen;
    public int sharkSightings;
    public int sharkEncounters;
    public int sharkAttacks;
    public int ripTides;
    public int ripRescues;
    public int ripDrownings;
    public int reefCuts;
    public int disputes;
    public int hurricanesPassed;
    public long lastDriftwoodMinute = -100000;
    public long lastPlaneMinute = -100000;
    public long lastSharkMinute = -100000;
    /** The messages from bottles the camp has kept, in the order found.
     *  A bottle is a real object with real text — the text is the thing. */
    public final List<String> keptBottles = new ArrayList<>();

    // ------------------------------------------------------- bottle texts

    /** Messages in bottles: written by someone, somewhere else, at some
     *  other time. Varied, in-world, never meta. A bottle's text is
     *  picked from the ones the camp has not kept yet when any are left. */
    public static final String[] BOTTLE_MESSAGES = {
        "If you find this, tell my wife in Suva I am thinking of her. The sea took our mast in the night. — J.",
        "My name is Ana. I am 9. I threw this in the sea from my grandpa's boat. If you find it, please wave at the sea for me.",
        "Do not trust the north current after a storm. It took my brother's boat. — a fisherman of Taveuni",
        "I will wait for you at the dock in Levuka until the rains come. If the boat does not come, know I waited. — M.",
        "Day 41 out of Auckland. Water low. The men are quiet. God keep us.",
        "We are three on a rock two days east of here. The water is bad. If anyone reads this, we were here. — Tomas, Ana, and little Ben.",
        "My mother's recipe for coconut rice: one cup rice, one cup coconut milk, a pinch of salt. I wrote it down so I would not forget her. — S.",
        "Holy Mary, keep my son safe on the water. He fishes alone since his father died.",
        "Today: 14 tuna, 3 mahi. The sea was kind. Tomorrow we try the deep water again.",
        "I am leaving the island tomorrow on the morning boat. I will miss the sound of the rain on the roof. Whoever finds this — the rain sounds the same everywhere. Go home.",
        "If you found this bottle, you owe me a drink. I am the captain of the Sea Star and I never pay my debts. — Capt. R.",
        "Inside was a drawing of a house, a dog, and a boat, in blue crayon. On the back, in a child's hand: THIS IS MY HOUSE. I LIVE HERE.",
        "Two crates of copra lost overboard in the squall off Vanua Levu. Reward if found. — Island Trading Co.",
        "I have been at sea 30 days. I talk to the birds now. They do not answer, but they listen better than my crew."
    };

    // ------------------------------------------------------------ hooks

    /** One sim-hour: the sea hazards, for whoever is in the water.
     *  Called from {@code Sim.hourly()}. Cheap: one pass over the
     *  people, a few chance rolls for the fishers. */
    public static void tickHourly(Sim sim) {
        for (Person p : new ArrayList<>(sim.people)) {
            if (!p.alive || Realism.small(p)) continue;
            // v2.0: these are the hazards of the camp's own shallows.
            if (!Realism.inCamp(sim, p)) continue;
            if (p.activity == Types.Activity.FISH) {
                // In the shallows, wading: sharks, currents, reef.
                if (sim.rng.chance(SHARK_SIGHTING_PER_FISH_HOUR)) {
                    sharkSighting(sim, p);
                } else if (sim.rng.chance(SHARK_ENCOUNTER_PER_FISH_HOUR)) {
                    sharkEncounter(sim, p);
                }
                double attackP = SHARK_ATTACK_PER_FISH_HOUR
                        * (othersInWater(sim, p) == 0 ? 2.0 : 1.0);
                if (sim.rng.chance(attackP)) sharkAttack(sim, p);
                if (p.alive && sim.rng.chance(Ocean.swimRisk(sim) * RIP_TIDE_BASE)) {
                    ripTide(sim, p);
                }
                if (p.alive && sim.rng.chance(reefCutChance(sim, p))) {
                    reefCut(sim, p);
                }
            } else if (p.location == Types.Place.BEACH
                    && !sim.isNight() && p.activity != Types.Activity.SLEEP) {
                // On the sand, awake in daylight, watching the sea: a fin, far out.
                if (sim.rng.chance(SHARK_SIGHTING_PER_BEACH_HOUR)) sharkSighting(sim, p);
            }
        }
    }

    /** One sim-day: the sea brings something, a plane may pass, a
     *  hurricane may come in season. Called from {@code Sim.daily()}. */
    public static void tickDaily(Sim sim) {
        double driftP = DRIFTWOOD_DAILY_P * (sim.island.storm ? DRIFTWOOD_STORM_MULTIPLIER : 1.0);
        // v2.0: the current sets into the sea caves. Once the camp knows them,
        // somebody checks, and more of what the sea brings gets found.
        if (sim.island.isDiscovered(Types.Place.SEA_CAVES)) driftP *= 1.4;
        if (sim.rng.chance(driftP)) triggerDriftwood(sim);
        if (sim.rng.chance(PLANE_DAILY_P)) triggerPlane(sim);
        if (Macro.hurricaneSeason(sim) && sim.rng.chance(HURRICANE_DAILY_P)) {
            triggerHurricane(sim);
        }
    }

    // ------------------------------------------------------------ driftwood

    /** Something washes up on the beach. Public so the probe can stage one. */
    public static void triggerDriftwood(Sim sim) {
        long now = sim.elapsedMinutes;
        Person finder = pickFinder(sim);
        if (finder == null) return; // nobody alive to find anything
        sim.outside.driftwoodCount++;
        sim.outside.lastDriftwoodMinute = now;
        double roll = sim.rng.nextDouble();
        if (roll < 0.26) {
            // Wood: good firewood, nothing more.
            int wood = sim.rng.nextInt(5, 15);
            sim.island.addResource(Types.Resource.FIREWOOD, wood);
            sim.log(now, EventLog.CRAFT, finder.id, finder.firstName
                    + " found driftwood on the beach — " + wood
                    + " worth of good dry wood, carried up to the fire pile.");
        } else if (roll < 0.40) {
            // Rope: camp property, useful for lashing and hauling.
            Tool rope = new Tool(Types.ToolType.ROPE, -1, "a length of rope, washed up on the beach");
            rope.condition = sim.rng.range(60, 90);
            sim.island.tools.add(rope);
            sim.log(now, EventLog.CRAFT, finder.id, finder.firstName
                    + " found a length of rope washed up on the beach, still strong. The camp keeps it.");
            maybeDispute(sim, finder, "the rope");
        } else if (roll < 0.56) {
            // A bottle — sometimes with a message inside.
            triggerBottle(sim, finder);
        } else if (roll < 0.72) {
            // A crate from a ship: supplies, junk, or water-damaged.
            triggerCrate(sim, finder);
        } else if (roll < 0.80) {
            // Fishing gear, tangled up in weed.
            Tool line = new Tool(Types.ToolType.FISHING_LINE, -1,
                    "fishing line and hooks, washed up in a tangle of weed");
            line.condition = sim.rng.range(50, 80);
            sim.island.tools.add(line);
            sim.log(now, EventLog.CRAFT, finder.id, finder.firstName
                    + " found fishing line and hooks washed up in a tangle of weed. The camp keeps it.");
            maybeDispute(sim, finder, "the fishing line");
        } else if (roll < 0.88) {
            // A shoe. One shoe. No match for it anywhere.
            triggerShoe(sim, finder);
        } else {
            // A life vest: a personal find, and a reminder.
            finder.mind.hope = Mind.clamp(finder.mind.hope + 2);
            finder.mind.morale = Mind.clamp(finder.mind.morale + 2);
            finder.mind.remember("I found a life vest on the beach. Someone else was out on this sea once.");
            sim.log(now, EventLog.DISCOVERY, finder.id, finder.firstName
                    + " found a life vest washed up on the beach. It is faded and salt-stiff, but it floats. "
                    + finder.firstName + " kept it.");
            maybeDispute(sim, finder, "the life vest");
        }
    }

    /** A bottle washes up. Usually there is a message inside — a real
     *  note, kept by the camp. Public so the probe can stage bottles
     *  and check the texts stay distinct. */
    public static void triggerBottle(Sim sim, Person finder) {
        long now = sim.elapsedMinutes;
        sim.outside.bottlesFound++;
        String text = pickBottleText(sim);
        sim.outside.keptBottles.add(text);
        finder.mind.remember("We found a message in a bottle. It said: " + text);
        sim.log(now, EventLog.DISCOVERY, finder.id, finder.firstName
                + " found a bottle on the beach, and inside it a note in a stranger's hand: '" + text + "'");
        if (sim.rng.chance(0.5)) {
            sim.log(now, EventLog.SOCIAL, -1,
                    "They passed the bottle around the fire that night and read the note aloud again, "
                    + "and argued gently about who wrote it and where they are now.");
        }
    }

    /** A crate from a ship: sometimes useful, sometimes junk, sometimes
     *  water-damaged. Never a reliable supply line — a crate is a
     *  kindness of the sea, not a delivery. */
    public static void triggerCrate(Sim sim, Person finder) {
        long now = sim.elapsedMinutes;
        sim.outside.cratesFound++;
        double roll = sim.rng.nextDouble();
        if (roll < 0.5) {
            // Useful: a few sealed meals, or a few litres of water.
            sim.outside.cratesUseful++;
            if (sim.rng.chance(0.5)) {
                int meals = sim.rng.nextInt(2, 4);
                sim.island.foodStores.add(new FoodItem(Types.FoodKind.SALVAGE_FOOD, meals,
                        now + 7 * Sim.DAY_MINUTES));
                sim.log(now, EventLog.FOOD, finder.id, finder.firstName
                        + " dragged a crate out of the surf — sealed packets inside, " + meals
                        + " meals' worth, still dry. The camp eats a little better tonight.");
            } else {
                int litres = sim.rng.nextInt(2, 4);
                FoodItem water = new FoodItem(Types.FoodKind.SALVAGE_WATER, 0, Long.MAX_VALUE);
                water.litres = litres;
                water.source = "salvage";
                sim.island.foodStores.add(water);
                sim.log(now, EventLog.FOOD, finder.id, finder.firstName
                        + " dragged a crate out of the surf — sealed water inside, " + Units.gallonsWhole(litres)
                        + ". The camp drinks a little easier tonight.");
            }
            maybeDispute(sim, finder, "the crate");
        } else if (roll < 0.75) {
            // Water-damaged: most of it ruined, a little worth saving.
            sim.outside.cratesDamaged++;
            sim.island.foodStores.add(new FoodItem(Types.FoodKind.SALVAGE_FOOD, 1,
                    now + Sim.DAY_MINUTES));
            sim.log(now, EventLog.FOOD, finder.id, finder.firstName
                    + " dragged a crate out of the surf, but the sea got into it — soaked packets, "
                    + "swollen and stinking. One meal's worth is still good, if they eat it today.");
        } else {
            // Junk: broken crockery, soaked paper, nothing worth keeping.
            sim.outside.cratesJunk++;
            sim.log(now, EventLog.DISCOVERY, finder.id, finder.firstName
                    + " dragged a crate out of the surf and broke it open — broken crockery and soaked paper. "
                    + "Nothing worth keeping. The sea gives, and the sea takes back.");
        }
    }

    /** A single shoe. If the finder has no shoes left, it is a shoe
     *  again; otherwise it is a keepsake and a small mystery. */
    public static void triggerShoe(Sim sim, Person finder) {
        long now = sim.elapsedMinutes;
        if (!Clothing.hasSlot(finder, "feet")) {
            finder.garments.add(new Garment(Garment.Kind.SHOES, 45, 30,
                    "a single shoe, found on the beach"));
            sim.log(now, EventLog.DISCOVERY, finder.id, finder.firstName
                    + " found a single shoe on the beach — and it fits. One shoe is better than none.");
        } else {
            finder.mind.remember("I found one shoe on the beach. I kept it. Someone, somewhere, is walking with one shoe.");
            sim.log(now, EventLog.DISCOVERY, finder.id, finder.firstName
                    + " found a single shoe on the beach. No match for it anywhere — but they kept it anyway.");
        }
    }

    /** A useful find becomes camp property or a personal find — and
     *  sometimes someone else thinks it should have gone the other way.
     *  A brief dispute: a little affinity lost, nothing more. */
    private static void maybeDispute(Sim sim, Person finder, String what) {
        if (!sim.rng.chance(0.20)) return;
        List<Person> others = new ArrayList<>();
        for (Person q : sim.people) {
            // v1.8.1 sleep coherence: the arguer is named in the line,
            // so they must actually be up — the same awake preference
            // pickFinder already uses in this file. If nobody is awake
            // there is no argument (the find itself still happens).
            if (q.alive && !Realism.small(q) && q.id != finder.id
                    && q.activity != Types.Activity.SLEEP) others.add(q);
        }
        if (others.isEmpty()) return;
        Person other = others.get(sim.rng.nextInt(others.size()));
        sim.outside.disputes++;
        finder.changeAffinity(other.id, -2);
        other.changeAffinity(finder.id, -3);
        sim.log(sim.elapsedMinutes, EventLog.SOCIAL, other.id,
                other.firstName + " thought " + what + " should have gone to the camp, not to "
                + finder.firstName + ". They argued about it, briefly, and then let it go.");
    }

    /** Who finds it: someone on the beach first, then someone fishing,
     *  then anyone alive — the beach is walked every day. */
    private static Person pickFinder(Sim sim) {
        List<Person> atBeachAwake = new ArrayList<>();
        List<Person> fishingAwake = new ArrayList<>();
        List<Person> anyoneAwake = new ArrayList<>();
        for (Person p : sim.people) {
            if (!p.alive || Realism.small(p)) continue;
            if (p.activity != Types.Activity.SLEEP) {
                anyoneAwake.add(p);
                if (p.location == Types.Place.BEACH) atBeachAwake.add(p);
                if (p.activity == Types.Activity.FISH) fishingAwake.add(p);
            }
        }
        if (!atBeachAwake.isEmpty()) return atBeachAwake.get(sim.rng.nextInt(atBeachAwake.size()));
        if (!fishingAwake.isEmpty()) return fishingAwake.get(sim.rng.nextInt(fishingAwake.size()));
        if (!anyoneAwake.isEmpty()) return anyoneAwake.get(sim.rng.nextInt(anyoneAwake.size()));
        return null; // everyone sleeps — nobody finds anything today
    }

    /** A bottle message the camp has not kept yet, when any are left;
     *  otherwise any message (a second copy of an old note). */
    private static String pickBottleText(Sim sim) {
        List<String> unseen = new ArrayList<>();
        for (String text : BOTTLE_MESSAGES) {
            if (!sim.outside.keptBottles.contains(text)) unseen.add(text);
        }
        if (!unseen.isEmpty()) return unseen.get(sim.rng.nextInt(unseen.size()));
        return BOTTLE_MESSAGES[sim.rng.nextInt(BOTTLE_MESSAGES.length)];
    }

    // ------------------------------------------------------------ planes

    /** A plane flies over. Public so the probe can stage one. The hope
     *  swing is the same shape as the other big hope events: a spike
     *  (+6 hope, +2 morale — rescue, at last), then the dash when it
     *  passes unseen (−10 hope, −4 morale). Net −4 hope, −2 morale per
     *  person. The plane never sees them, and never comes back. */
    public static void triggerPlane(Sim sim) {
        long now = sim.elapsedMinutes;
        sim.outside.planesSeen++;
        sim.outside.lastPlaneMinute = now;
        for (Person p : sim.people) {
            if (!p.alive || Realism.small(p)) continue;
            p.mind.hope = Mind.clamp(p.mind.hope + 6);
            p.mind.morale = Mind.clamp(p.mind.morale + 2);
        }
        sim.log(now, EventLog.WEATHER, -1, Maturity.var(sim,
                "A sound, far off and high up — an engine. A plane, a tiny silver speck against the blue.",
                "Someone heard it first: the drone of an engine, high over the sea. A plane.",
                "A plane passed high overhead, a speck of silver moving steady across the sky."));
        sim.log(now, EventLog.WEATHER, -1, Maturity.var(sim,
                "They ran to the beach shouting and waving, arms in the air, fire smoke and all.",
                "Everyone ran for the beach, waving, shouting, jumping — trying to be seen.",
                "They were on the beach in seconds, waving their arms, waving clothes, anything to be noticed."));
        for (Person p : sim.people) {
            if (!p.alive || Realism.small(p)) continue;
            p.mind.hope = Mind.clamp(p.mind.hope - 10);
            p.mind.morale = Mind.clamp(p.mind.morale - 4);
            p.mind.remember("The day a plane flew over and did not see us.");
        }
        sim.log(now, EventLog.WEATHER, -1, Maturity.var(sim,
                "The plane flew on, steady and unseeing, and was gone. They stood on the beach watching it go.",
                "The plane did not turn. It did not dip a wing. It flew on until it was a speck, and then nothing.",
                "The sound faded. The sky was empty again. Nobody said anything for a long time."));
    }

    // ------------------------------------------------------------ hurricanes

    /** A hurricane passes over the island during a hurricane season.
     *  Public so the probe can stage one. It is a bad storm, not a wipe:
     *  the storm flag and a hard wind (the hourly weather keeps it going
     *  for hours), beach structures battered, hope and morale dented. */
    public static void triggerHurricane(Sim sim) {
        long now = sim.elapsedMinutes;
        sim.outside.hurricanesPassed++;
        sim.island.storm = true;
        sim.island.windKmh = Body.clamp(sim.rng.range(70, 90), 2, 90);
        sim.log(now, EventLog.WEATHER, -1,
                "A hurricane is passing over the island. The wind screams through the trees and the rain comes sideways.");
        List<Structure> gone = new ArrayList<>();
        for (Structure s : sim.island.structures) {
            if (s.place != Types.Place.BEACH) continue;
            s.condition = Body.clamp(s.condition - sim.rng.range(15, 30), 0, 100);
            if (s.condition <= 0) gone.add(s);
        }
        for (Structure s : gone) sim.island.structures.remove(s);
        if (!gone.isEmpty()) {
            StringBuilder names = new StringBuilder();
            for (int i = 0; i < gone.size(); i++) {
                if (i > 0) names.append(i == gone.size() - 1 ? " and " : ", ");
                names.append("the ").append(gone.get(i).type.name().toLowerCase().replace('_', ' '));
            }
            sim.log(now, EventLog.SHELTER, -1,
                    "The hurricane tore " + names + " apart.");
        }
        for (Person p : sim.people) {
            if (!p.alive) continue;
            p.mind.hope = Mind.clamp(p.mind.hope - 3);
            p.mind.morale = Mind.clamp(p.mind.morale - 2);
        }
        sim.log(now, EventLog.WEATHER, -1,
                "They rode the hurricane out under what shelter they had, holding on to each other and to the roof.");
    }

    // ------------------------------------------------------------ sharks

    /** A shark seen out beyond the breakers: fear, and a log line. */
    public static void sharkSighting(Sim sim, Person watcher) {
        long now = sim.elapsedMinutes;
        sim.outside.sharkSightings++;
        sim.outside.lastSharkMinute = now;
        watcher.mind.fear = Mind.clamp(watcher.mind.fear + 8);
        watcher.mind.hope = Mind.clamp(watcher.mind.hope - 1);
        sim.log(now, EventLog.HEALTH, watcher.id, Maturity.var(sim,
                watcher.firstName + " saw a shark out beyond the breakers — a grey fin, cutting the water, gone again.",
                watcher.firstName + " saw a fin in the water, far out. A shark. Everyone got out of the shallows in a hurry.",
                watcher.firstName + " spotted a shark cruising past the reef. They watched it until it was gone, and did not go back in."));
    }

    /** A shark comes close — close enough to see its eye. Fear, and no
     *  one goes back in the water for a while (in feeling, not in rules). */
    public static void sharkEncounter(Sim sim, Person p) {
        long now = sim.elapsedMinutes;
        sim.outside.sharkEncounters++;
        sim.outside.lastSharkMinute = now;
        p.mind.fear = Mind.clamp(p.mind.fear + 15);
        p.mind.hope = Mind.clamp(p.mind.hope - 3);
        sim.log(now, EventLog.HEALTH, p.id, Maturity.var(sim,
                p.firstName + " was waist-deep when a shark came in close — close enough to see its eye. "
                + Phrasing.subjCap(p) + " got out of the water very slowly, and did not stop shaking for an hour.",
                p.firstName + " felt something big move past " + Phrasing.poss(p) + " legs in the shallows, and then saw the fin. "
                + Phrasing.subjCap(p) + " backed out of the water without ever turning " + Phrasing.poss(p) + " back on it.",
                p.firstName + " had a shark pass within an arm's length. It looked at " + Phrasing.obj(p) + ", and then it was gone. "
                + Phrasing.subjCap(p) + " sat on the sand for a long time after."));
    }

    /** A shark attacks. Injury only — a bite, a scare, a wound to tend —
     *  never a guaranteed kill, and never a death from the bite itself.
     *  Public so the probe can stage one. */
    public static void triggerSharkAttack(Sim sim, Person p) {
        sharkAttack(sim, p);
    }

    private static void sharkAttack(Sim sim, Person p) {
        long now = sim.elapsedMinutes;
        sim.outside.sharkAttacks++;
        sim.outside.lastSharkMinute = now;
        BodyPart leg = sim.rng.chance(0.5) ? BodyPart.THIGH_LEFT : BodyPart.THIGH_RIGHT;
        p.body.damagePart(leg, sim.rng.range(15, 25));
        p.body.addCondition(new BodyCondition(Types.ConditionType.BITE, leg,
                sim.rng.nextInt(30, 55), now, "shark bite"));
        p.mind.fear = Mind.clamp(p.mind.fear + 20);
        p.mind.hope = Mind.clamp(p.mind.hope - 5);
        p.mind.morale = Mind.clamp(p.mind.morale - 3);
        sim.log(now, EventLog.HEALTH, p.id, Maturity.var(sim,
                p.firstName + " was bitten by a shark in the shallows — a tearing bite to the leg. "
                + "They thrashed free and crawled up the beach, bleeding, and the others got to them fast.",
                p.firstName + " screamed and came out of the water with a shark bite in " + Phrasing.poss(p) + " leg. "
                + "It bled hard. Someone pressed cloth to it while the others shouted.",
                p.firstName + " was attacked by a shark — one bite, deep, and then it let go. "
                + Phrasing.subjCap(p) + " made it to the sand under " + Phrasing.poss(p) + " own power, shaking, leaving blood in the water."));
        // One time in four the bite drags them under briefly first.
        // v1.8.10: who pulled them out (or that nobody was close
        // enough) is part of the line — the rescuer is the file's own
        // bestRescuer (best swimmer fishing or on the beach); a
        // sleeping "rescuer" counts as nobody there at all.
        if (sim.rng.chance(0.25)) {
            p.body.damagePart(BodyPart.LUNG_LEFT, 8);
            InjuryEvents.addExhaustion(sim, p, 25);
            Person rescuer = bestRescuer(sim, p);
            if (rescuer != null && rescuer.activity == Types.Activity.SLEEP) rescuer = null;
            sim.log(now, EventLog.HEALTH, p.id, InjuryEvents.sharkDragUnderLine(sim, p, rescuer));
        }
    }

    // ------------------------------------------------------------ rip tides

    /** A rip tide takes hold of a swimmer. Public so the probe can stage one. */
    public static void triggerRipTide(Sim sim, Person p) {
        ripTide(sim, p);
    }

    private static void ripTide(Sim sim, Person p) {
        long now = sim.elapsedMinutes;
        sim.outside.ripTides++;
        sim.log(now, EventLog.HEALTH, p.id, Maturity.var(sim,
                "The current took hold of " + p.firstName + " and pulled " + Phrasing.obj(p) + " out to sea, fast, past the breakers.",
                "A rip tide caught " + p.firstName + " — one moment they were standing in the shallows, the next the sea had them.",
                p.firstName + " was pulled out by the current, arms flailing, the beach getting further away with every second."));
        Person rescuer = bestRescuer(sim, p);
        if (rescuer != null && sim.rng.chance(0.75)) {
            // Someone notices and helps.
            sim.outside.ripRescues++;
            p.body.addCondition(new BodyCondition(Types.ConditionType.EXHAUSTION, null,
                    25, now, "nearly drowned in a rip tide"));
            p.mind.fear = Mind.clamp(p.mind.fear + 12);
            p.mind.hope = Mind.clamp(p.mind.hope - 2);
            rescuer.changeAffinity(p.id, 4);
            p.changeAffinity(rescuer.id, 4);
            p.changeTrust(rescuer.id, 4);
            p.mind.rememberEvent(rescuer.firstName + " pulled me out of the sea when the current had me.",
                    Memory.KINDNESS_RECEIVED, 60, now, rescuer.id);
            rescuer.mind.rememberEvent("I pulled " + p.firstName + " out of a rip tide.",
                    Memory.KINDNESS_GIVEN, 35, now, p.id);
            sim.relationships.noteKindness(sim, rescuer, p, 8);
            sim.log(now, EventLog.HEALTH, rescuer.id,
                    rescuer.firstName + " saw it happening and went in after " + p.firstName
                    + " — and got them, by the arm, and dragged them back to the sand, both of them coughing.");
            return;
        }
        // Alone, or the rescue failed: a strong swimmer may drag
        // themself out; a weak one alone may not come back.
        double selfOut = 0.80 + p.skill(Types.Skill.SWIMMING) / 200.0
                + ((p.body.overallHealth() >= 60 && p.body.energy >= 30) ? 0.25 : 0);
        if (sim.rng.chance(selfOut)) {
            p.body.damagePart(BodyPart.LUNG_LEFT, 8);
            InjuryEvents.addExhaustion(sim, p, 30);
            p.mind.fear = Mind.clamp(p.mind.fear + 15);
            sim.log(now, EventLog.HEALTH, p.id,
                    p.firstName + " fought the current alone and dragged themself out onto the sand, "
                    + "coughing up seawater, too weak to stand.");
        } else {
            sim.outside.ripDrownings++;
            sim.die(p, Types.DeathCause.DROWNING,
                    "was pulled out by a rip tide and did not come back");
        }
    }

    /** The best rescuer in the water or on the beach: the strongest
     *  swimmer nearby. Null when the swimmer is alone. */
    private static Person bestRescuer(Sim sim, Person swimmer) {
        Person best = null;
        double bestSkill = -1;
        for (Person q : sim.people) {
            if (!q.alive || q.id == swimmer.id || Realism.small(q)) continue;
            boolean near = q.activity == Types.Activity.FISH || q.location == Types.Place.BEACH;
            if (!near) continue;
            double s = q.skill(Types.Skill.SWIMMING);
            if (s > bestSkill) { bestSkill = s; best = q; }
        }
        return best;
    }

    /** Living adults in the water or on the beach near this person
     *  (other fishers, plus anyone standing on the sand). */
    private static int othersInWater(Sim sim, Person p) {
        int n = 0;
        for (Person q : sim.people) {
            if (!q.alive || q.id == p.id || Realism.small(q)) continue;
            if (q.activity == Types.Activity.FISH || q.location == Types.Place.BEACH) n++;
        }
        return n;
    }

    // ------------------------------------------------------------ reef cuts

    /** Chance this hour of a reef cut, for a fisher wading the reef:
     *  worse at low tide (the reef is bare and sharp), worse barefoot —
     *  shoes that have worn thin protect less than good ones. */
    public static double reefCutChance(Sim sim, Person p) {
        double c = REEF_CUT_PER_FISH_HOUR;
        if (Tides.isLowTide(sim)) c *= 1.8;
        c *= footwearFactor(p);
        return c;
    }

    /** Footwear factor: barefoot 2.2×, worn-out shoes 1.5×, good shoes 1×. */
    public static double footwearFactor(Person p) {
        Garment shoes = null;
        for (Garment g : p.garments) {
            if (g.kind == Garment.Kind.SHOES) shoes = g;
        }
        if (shoes == null) return 2.2;
        if (shoes.condition < 30) return 1.5;
        return 1.0;
    }

    /** A reef cut: a cut foot, which can infect through the existing
     *  wound progression if it is left untended. Public so the probe
     *  can stage one. */
    public static void triggerReefCut(Sim sim, Person p) {
        reefCut(sim, p);
    }

    private static void reefCut(Sim sim, Person p) {
        long now = sim.elapsedMinutes;
        sim.outside.reefCuts++;
        BodyPart foot = sim.rng.chance(0.5) ? BodyPart.FOOT_LEFT : BodyPart.FOOT_RIGHT;
        p.body.damagePart(foot, sim.rng.range(5, 10));
        p.body.addCondition(new BodyCondition(Types.ConditionType.CUT, foot,
                sim.rng.nextInt(10, 25), now, "cut on the reef"));
        sim.log(now, EventLog.HEALTH, p.id, Maturity.var(sim,
                p.firstName + " cut their foot on the reef, wading in the shallows. It bled into the water.",
                p.firstName + " came up out of the shallows holding their foot — the reef cut it open on coral.",
                p.firstName + " gashed their foot on sharp coral. They hobbled back to the sand, leaving a trail of blood in the water."));
    }

    // ------------------------------------------------------- front-page line

    /** One line for the front page: what the outside world has brought. */
    public static String summary(Sim sim) {
        StringBuilder sb = new StringBuilder("The outside world: ");
        sb.append(sim.outside.driftwoodCount).append(" thing(s) washed up");
        if (sim.outside.bottlesFound > 0) {
            sb.append(", ").append(sim.outside.bottlesFound).append(" message(s) in bottles kept");
        }
        if (sim.outside.planesSeen > 0) {
            sb.append(", ").append(sim.outside.planesSeen).append(" plane(s) seen and gone");
        }
        sb.append(".");
        return sb.toString();
    }

    // ------------------------------------------------------------- persistence

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        m.put("driftwoodCount", driftwoodCount);
        m.put("bottlesFound", bottlesFound);
        m.put("cratesFound", cratesFound);
        m.put("cratesUseful", cratesUseful);
        m.put("cratesJunk", cratesJunk);
        m.put("cratesDamaged", cratesDamaged);
        m.put("planesSeen", planesSeen);
        m.put("sharkSightings", sharkSightings);
        m.put("sharkEncounters", sharkEncounters);
        m.put("sharkAttacks", sharkAttacks);
        m.put("ripTides", ripTides);
        m.put("ripRescues", ripRescues);
        m.put("ripDrownings", ripDrownings);
        m.put("reefCuts", reefCuts);
        m.put("disputes", disputes);
        m.put("hurricanesPassed", hurricanesPassed);
        m.put("lastDriftwoodMinute", lastDriftwoodMinute);
        m.put("lastPlaneMinute", lastPlaneMinute);
        m.put("lastSharkMinute", lastSharkMinute);
        List<Object> bottles = new ArrayList<>();
        bottles.addAll(keptBottles);
        m.put("keptBottles", bottles);
        return m;
    }

    public void fromJson(Map<String, Object> m) {
        driftwoodCount = Json.integer(m, "driftwoodCount", 0);
        bottlesFound = Json.integer(m, "bottlesFound", 0);
        cratesFound = Json.integer(m, "cratesFound", 0);
        cratesUseful = Json.integer(m, "cratesUseful", 0);
        cratesJunk = Json.integer(m, "cratesJunk", 0);
        cratesDamaged = Json.integer(m, "cratesDamaged", 0);
        planesSeen = Json.integer(m, "planesSeen", 0);
        sharkSightings = Json.integer(m, "sharkSightings", 0);
        sharkEncounters = Json.integer(m, "sharkEncounters", 0);
        sharkAttacks = Json.integer(m, "sharkAttacks", 0);
        ripTides = Json.integer(m, "ripTides", 0);
        ripRescues = Json.integer(m, "ripRescues", 0);
        ripDrownings = Json.integer(m, "ripDrownings", 0);
        reefCuts = Json.integer(m, "reefCuts", 0);
        disputes = Json.integer(m, "disputes", 0);
        hurricanesPassed = Json.integer(m, "hurricanesPassed", 0);
        lastDriftwoodMinute = Json.lng(m, "lastDriftwoodMinute", -100000);
        lastPlaneMinute = Json.lng(m, "lastPlaneMinute", -100000);
        lastSharkMinute = Json.lng(m, "lastSharkMinute", -100000);
        keptBottles.clear();
        for (Object o : Json.list(m, "keptBottles")) {
            if (o instanceof String) keptBottles.add((String) o);
        }
    }
}
