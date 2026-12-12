package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * v1.8 group 4 — Ecology as a web (DESIGN.md "## v1.8 — design", G4).
 *
 * <p>The island is one food web, not a set of independent counters:
 * fish eat plankton, birds eat fish, pigs eat roots, rats eat the
 * camp's stores — and each population's change shifts the others.
 * The base populations stay owned by {@link WildlifePopulations}
 * (this class never edits that file); the web is a layer over it:
 * per-species modifiers, recomputed daily from live ratios and
 * recorded here, whose effective level is
 * {@link #effectiveTotal(Sim, Types.Wildlife)}.
 * Where the web bites for real it does so through public hooks the
 * other systems already own: {@link WildlifePopulations#take} for
 * predation (birds eating fish, a predator taking a pig, a bleaching
 * reef losing fish), the camp food stores for rats, {@link Soil}
 * compost for guano, {@link Forest}'s tree list for regrowth.
 *
 * <ul>
 *   <li>Food web: birds eat fish (a real daily take while birds are
 *       plentiful), fish feed birds, snakes follow the rats, a
 *       predator on the island presses the pigs — each pressure is a
 *       modifier on the effective level, recorded in state.</li>
 *   <li>Rats from the wreck: rats arrive with wreckage, breed while
 *       there is food, eat a real measured drain out of the stores
 *       every day, and can be trapped by an awake hunter for a
 *       little meat.</li>
 *   <li>Invasive species on driftwood: a new plant or animal arrives,
 *       spreads day by day, and competes with the natives by
 *       thinning the jungle soil under it (a real, measured
 *       depletion).</li>
 *   <li>Predators: a shark offshore, a big bird, or a wild dog hunts
 *       for a few days — taking a pig, stealing food, and rarely
 *       injuring someone (a bite, never a mass death).</li>
 *   <li>Reef bleaching: in warm-water seasons the reef can bleach
 *       for a season — fish stocks really fall (a daily take while
 *       it lasts) and the birds feel it too.</li>
 *   <li>Turtle nesting: turtles come ashore in the hot season. Eggs
 *       are food — and protecting the nest is a real trade-off: a
 *       hungry camp harvests the eggs now, a fed camp protects the
 *       nests and more turtles return next year.</li>
 *   <li>Seabird colonies and guano: while the birds are plentiful
 *       their guano is real compost on the beach and jungle soil —
 *       a farming boost the soil system works in over the following
 *       days.</li>
 *   <li>Beached whale: a rare windfall — a multi-day butchering
 *       project that yields many measured meals, and the bones
 *       become real tools.</li>
 *   <li>Wreck becoming a reef: the old wreck slowly becomes habitat
 *       — fish near it rise over the years as the reef grows.</li>
 *   <li>Forest regrowth: cut forest regrows — saplings sprout where
 *       the forest has thinned, and grow up through the forest's
 *       own daily aging.</li>
 * </ul>
 *
 * <p>All chance rolls flow through {@code sim.ecologyRng}, never
 * {@code sim.rng}. All text goes through {@link Phrasing} variant
 * pools and {@link Sim#log}, so the uniqueness guard applies. Sleep
 * rule: the tick runs at 09:00 from {@code Sim.daytimeDaily()};
 * every person-attributed line names someone awake (an unattributed
 * camp-level line is used when nobody is up). State lives on
 * {@link Sim#ecology} and persists in JSON with tolerant defaults —
 * a v1.7.6 save loads with no rats, no reef, no whale yet.
 *
 * <p>Known incidental finding, NOT fixed here (coordinator list):
 * {@code WildlifePopulations.take(sim, FISH, 1)} always returns
 * false (per-bucket take rounds 0.417 to 0). This group only ever
 * takes fish in bulk (n &gt;= 3), where the proportional take works.
 */
public final class Ecology {

    // ------------------------------------------------------------ tuning
    /** Rat arrival chance per day after day 7 (~4/year). */
    static final double RAT_ARRIVAL_CHANCE = 0.012;
    /** Meals one rat eats from the stores per day. v1.8.6: halved
     *  0.04 -> 0.02 per Pedro's SOFTEN decision (2026-11-28 ~5:40 AM)
     *  — the measured softening of G4's food pressure; the rat drain
     *  was the group's biggest measured food take (807.7 meals/year
     *  across the 10-seed probe set before the change). */
    static final double RAT_MEALS_PER_DAY = 0.02;
    /** Rat drain cap, meals/day and share of the stores. */
    static final double RAT_DRAIN_CAP = 2.0;
    static final double RAT_DRAIN_SHARE_CAP = 0.10;
    /** Rat breeding per day while food is stored, and the cap. */
    static final double RAT_BREED_RATE = 0.02;
    static final double RAT_CAP = 60;
    /** Trapping chance per day while rats are present. */
    static final double TRAP_CHANCE = 0.25;
    /** Invasive arrival chance per day after day 30 (~0.7/year). */
    static final double INVASIVE_CHANCE = 0.002;
    /** Soil thinned per day at the jungle while the invasive spreads. */
    static final double INVASIVE_DEPLETE = 0.15;
    /** Predator visit chance per day after day 14 (~1/year). */
    static final double PREDATOR_CHANCE = 0.003;
    /** Bleach chance per day in the wet/hot seasons (warm water). */
    static final double BLEACH_CHANCE = 0.02;
    /** Fish lost per bleaching day. The take is paced by a counter
     *  (3 fish every third day, ~1/day) and floored, NOT a share:
     *  the base sim's fish births (~12/day at a healthy stock) barely
     *  match the camp's own fishing, and the stock sits near an
     *  equilibrium at ~600 that does NOT recover from a deep cut —
     *  the camp fishes harder as it gets hungrier, so a pushed-down
     *  stock spirals in the dry season (measured twice: at 1.5%/day
     *  the stock fell 600 -&gt; 3 and the colony starved on days
     *  200-208; at 0.3% with a 400 floor it fell to 416, held for
     *  months, then ran away 453 -&gt; 2 in days 240-330 and the
     *  colony starved on days 323-330). The floors below keep the
     *  stock where fishing success is unimpaired (factor 1.0 at
     *  fish &gt;= 400) and the visible fall is carried by the web
     *  modifier (effective fish -25% during a bleach). */
    /** Fish floors for the group's own takes: bleaching stops below
     *  this, bird predation below the higher one. */
    static final double BLEACH_FISH_FLOOR = 500;
    /** Bird predation only while the fish are plentiful (above this). */
    static final double BIRD_FISH_FLOOR = 550;
    /** Whale arrival chance per day after day 30 (~once per 3.4 years). */
    static final double WHALE_CHANCE = 0.0008;
    /** Whale meals butchered per day, and the total windfall range. */
    static final double WHALE_BUTCHER_PER_DAY = 5;
    static final int WHALE_MEALS_MIN = 60;
    static final int WHALE_MEALS_SPAN = 30;
    /** Guano compost per day at the beach / jungle while colonies stand. */
    static final double GUANO_BEACH = 0.5;
    static final double GUANO_JUNGLE = 0.3;
    /** Regrowth chance per day while the forest is below its seeded size. */
    static final double REGROWTH_CHANCE = 0.05;
    static final double REGROWTH_CHANCE_THIN = 0.15;
    /** Seeded forest size (Forest seeds 24 trees). */
    static final int SEEDED_TREES = 24;
    /** Wreck-reef progress per day (100 in ~1000 days). */
    static final double WRECK_REEF_PER_DAY = 0.1;

    /** Invasive kinds that can wash up on driftwood. */
    static final String[] INVASIVE_KINDS = {
            "a thorny vine", "a bitter-leafed shrub", "a fast-growing grass",
            "a grey lizard", "a big black beetle", "a creeping fig"
    };
    /** Predator kinds. */
    static final String[] PREDATOR_KINDS = {"wild dog", "big bird", "shark"};

    // ------------------------------------------------------------ web state
    /** Food-web modifiers per Wildlife ordinal (1.0 = no pressure).
     *  Recomputed daily from live ratios; the effective level of a
     *  species is its base total times its modifier. */
    public final double[] webModifier = new double[Types.Wildlife.values().length];
    /** Days a modifier moved materially (diagnostic). */
    public int webShifts;
    /** Fish eaten by birds (real takes), and pigs taken by predators. */
    public double fishEatenByBirds;
    public int pigsTakenByPredators;
    /** Days until the birds take fish again (pacing for bird predation). */
    public int birdTakeCooldown;
    /** Days until the bleaching reef takes fish again (pacing for the bleach take). */
    public int bleachTakeCooldown;

    // ------------------------------------------------------------ rats
    /** Rats alive on the island right now. */
    public double rats;
    /** Rats ever trapped, and meals the rats ever ate from the stores. */
    public int ratsTrapped;
    public double ratMealsEaten;
    public long lastRatArrivalMinute = -1;

    // ------------------------------------------------------------ invasive
    public boolean invasiveActive;
    public String invasiveKind = "";
    /** Spread 0..100; 100 means it has taken over its ground. */
    public double invasiveSpread;
    public long lastInvasiveMinute = -1;
    public boolean invasiveTakenOverLogged;

    // ------------------------------------------------------------ predator
    public boolean predatorActive;
    public String predatorKind = "";
    public int predatorDaysLeft;
    public long lastPredatorMinute = -1;

    // ------------------------------------------------------------ reef
    public boolean bleachingActive;
    public int bleachDaysLeft;
    public double fishLostToBleach;
    public long lastBleachMinute = -1;

    // ------------------------------------------------------------ turtles
    public int turtleNests;
    public int turtleSeasonDaysLeft;
    public double turtleEggsHarvested;
    public int turtleEggsProtected;
    /** Protected nests that return as more nests next year (0..3). */
    public int turtleReturns;
    public long lastTurtleSeasonMinute = -1;

    // ------------------------------------------------------------ guano
    public int guanoColonies;
    public double guanoCompostGiven;
    public long lastGuanoLogMinute = -100000;

    // ------------------------------------------------------------ whale
    public boolean whaleActive;
    public double whaleMealsLeft;
    public double whaleMealsTotal;
    public double whaleMealsButchered;
    public int whaleBonesMade;
    public long lastWhaleMinute = -1;

    // ------------------------------------------------------------ wreck reef
    /** Wreck-reef habitat 0..100; fish rise with it. */
    public double wreckReefProgress;
    public int wreckReefMilestone; // last 25-point milestone logged

    // ------------------------------------------------------------ regrowth
    public int saplingsRegrown;

    // ------------------------------------------------------------ counters (diagnostic, persisted)
    public int ratArrivals;
    public int invasiveArrivals;
    public int predatorEvents;
    public int reefBleachings;
    public int turtleSeasons;
    public int whalesBeached;
    public int reefGrowths;

    public Ecology() {
        for (int i = 0; i < webModifier.length; i++) webModifier[i] = 1.0;
    }

    /** Effective level of a species: its base total times the web's
     *  pressure modifier. The base total is WildlifePopulations' own
     *  number; the modifier is this group's layer over it. */
    public double effectiveTotal(Sim sim, Types.Wildlife w) {
        return sim.wildlifePopulations.total(w) * webModifier[w.ordinal()];
    }

    /** The web's current modifier for a species. */
    public double webModifier(Types.Wildlife w) {
        return webModifier[w.ordinal()];
    }

    // ------------------------------------------------------------ daily tick

    /** Once a day at 09:00 (daytime content). */
    public void tickDaily(Sim sim) {
        updateWeb(sim);
        maybeRatArrival(sim);
        ratDaily(sim);
        maybeInvasive(sim);
        invasiveDaily(sim);
        maybePredator(sim);
        predatorDaily(sim);
        maybeBleaching(sim);
        bleachingDaily(sim);
        maybeTurtleSeason(sim);
        turtleDaily(sim);
        guanoDaily(sim);
        maybeWhale(sim);
        whaleDaily(sim);
        wreckReefDaily(sim);
        regrowthDaily(sim);
    }

    /** Hourly: ecology works at the daily scale; nothing here. The
     *  hook exists so the coordinator's wiring compiles unchanged. */
    public void tickHourly(Sim sim) {
    }

    // ------------------------------------------------------------ food web

    /** Recompute the web modifiers from today's live ratios. Birds
     *  eat fish, so many birds press the fish down and few fish press
     *  the birds down; a bleaching reef presses fish and birds; the
     *  growing wreck-reef lifts the fish; snakes follow the rats; a
     *  predator on the island presses the pigs. */
    private void updateWeb(Sim sim) {
        double birds = sim.wildlifePopulations.total(Types.Wildlife.BIRDS);
        double fish = sim.wildlifePopulations.total(Types.Wildlife.FISH);
        double[] next = new double[webModifier.length];
        for (int i = 0; i < next.length; i++) next[i] = 1.0;
        double bleachFish = bleachingActive ? 0.25 : 0;
        double reefBonus = 0.25 * (wreckReefProgress / 100.0);
        next[Types.Wildlife.FISH.ordinal()] = clamp(1.0 - 0.20 * (birds / 150.0)
                - bleachFish + reefBonus, 0.4, 1.3);
        next[Types.Wildlife.BIRDS.ordinal()] = clamp(1.0 + 0.10 * (fish / 800.0)
                - (bleachingActive ? 0.10 : 0), 0.7, 1.15);
        next[Types.Wildlife.PIGS.ordinal()] = clamp(1.0 - (predatorActive ? 0.10 : 0), 0.8, 1.0);
        next[Types.Wildlife.CRABS.ordinal()] = clamp(1.0 + (guanoColonies > 0 ? 0.05 : 0), 1.0, 1.05);
        next[Types.Wildlife.SNAKES.ordinal()] = clamp(1.0 + 0.10 * (rats / RAT_CAP), 1.0, 1.10);
        next[Types.Wildlife.INSECTS.ordinal()] = 1.0;
        for (int i = 0; i < next.length; i++) {
            if (Math.abs(next[i] - webModifier[i]) > 0.05) webShifts++;
            webModifier[i] = next[i];
        }
        // Birds eat fish for real, but only a little and only while
        // the fish are plentiful: a daily take here collapsed the
        // stock in the first live runs (the camp's own fishing leaves
        // almost no headroom in the fish births, and a pushed-down
        // stock does not recover — the camp fishes harder as it gets
        // hungrier). One take of 3 every fourth day, only above the
        // bird floor, averages under 1/day. The pacing is a counter,
        // not the day number, so staged loops (where the day never
        // advances) pace the same as live play.
        if (birds > 80 && fish > BIRD_FISH_FLOOR) {
            if (birdTakeCooldown <= 0) {
                if (sim.wildlifePopulations.take(sim, Types.Wildlife.FISH, 3)) {
                    fishEatenByBirds += 3;
                }
                birdTakeCooldown = 3;
            } else {
                birdTakeCooldown--;
            }
        }
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    // ------------------------------------------------------------ rats

    private void maybeRatArrival(Sim sim) {
        if (sim.dayNumber() < 7) return;
        if (rats > 0) return; // one colony at a time; it breeds
        if (!sim.ecologyRng.chance(RAT_ARRIVAL_CHANCE)) return;
        forceRatArrival(sim, 8 + sim.ecologyRng.nextInt(0, 12));
    }

    /** Staged entry (also used by the probe): rats arrive with wreckage. */
    public void forceRatArrival(Sim sim, int n) {
        rats += n;
        ratArrivals++;
        lastRatArrivalMinute = sim.elapsedMinutes;
        sim.log(sim.elapsedMinutes, EventLog.DAILY, -1, Phrasing.pick(sim,
                "Rats came ashore with a piece of wreckage, grey and quick, and vanished into the camp stores.",
                "A plank washed up with rats nesting in it. They scattered into the stores before anyone could catch one.",
                "Rats now. They came in on the wreckage, bold as anything, and the food stores are no longer safe.",
                "Something has been at the wreckage — rats, a whole nest of them, now living off the camp.",
                "Rats slipped ashore on a broken spar and made for the food. The camp will have to trap them.",
                "The wreckage brought rats. They are in the stores now, and they eat every day whether the camp does or not."));
    }

    /** Rats eat from the stores and breed; the camp traps them. */
    private void ratDaily(Sim sim) {
        if (rats <= 0) return;
        // The drain: a real, measured bite out of the stores.
        double stores = sim.island.totalMeals(sim.elapsedMinutes);
        double drain = Math.min(rats * RAT_MEALS_PER_DAY,
                Math.min(RAT_DRAIN_CAP, stores * RAT_DRAIN_SHARE_CAP));
        if (drain > 0) {
            double taken = removeMeals(sim, drain);
            ratMealsEaten += taken;
            if (taken > 0.5 && sim.ecologyRng.chance(0.25)) {
                Person witness = awakeAdult(sim);
                if (witness != null) {
                    sim.log(sim.elapsedMinutes, EventLog.FOOD, witness.id, Phrasing.pick(sim,
                            witness.firstName + " found rat droppings in the food stores, and a meal's worth of stores gone with them.",
                            witness.firstName + " caught a rat in the stores, bold as brass, eating what the camp had saved.",
                            witness.firstName + " found the stores gnawed open. The rats have been eating better than the camp.",
                            witness.firstName + " heard scratching in the food stores at first light. The rats are not hiding any more."));
                } else {
                    sim.log(sim.elapsedMinutes, EventLog.FOOD, -1,
                            "Rat droppings in the food stores, and a meal's worth of stores gone with them.");
                }
            }
        }
        // They breed while there is food to breed on.
        if (stores > 0 && rats < RAT_CAP) rats = Math.min(RAT_CAP, rats * (1 + RAT_BREED_RATE));
        // Trapping: an awake hunter with any hunting skill, or any
        // awake adult willing to try, can take a few.
        Person trapper = awakeAdultWithSkill(sim, Types.Skill.HUNTING, 1);
        if (trapper == null) trapper = awakeAdult(sim);
        if (trapper != null && sim.ecologyRng.chance(TRAP_CHANCE)) {
            int trapped = 1 + sim.ecologyRng.nextInt(0, 2);
            trapped = (int) Math.min(trapped, Math.ceil(rats));
            if (trapped > 0) {
                rats -= trapped;
                ratsTrapped += trapped;
                lastTrapperId = trapper.id;
                trapper.practice(Types.Skill.HUNTING, 0.2, sim.elapsedMinutes);
                addMeals(sim, Types.FoodKind.MEAT, 0.5 * trapped, 2);
                sim.log(sim.elapsedMinutes, EventLog.FOOD, trapper.id, Phrasing.pick(sim,
                        trapper.firstName + " trapped " + trapped + (trapped == 1 ? " rat" : " rats")
                                + " in a snare by the stores, and the camp ate well on it.",
                        trapper.firstName + " set a snare and caught " + trapped + (trapped == 1 ? " rat" : " rats")
                                + ". Rat is not good eating, but it is eating.",
                        trapper.firstName + " trapped " + trapped + (trapped == 1 ? " rat" : " rats")
                                + " overnight. The stores are a little safer, and the pot a little fuller.",
                        "A snare by the stores caught " + trapped + (trapped == 1 ? " rat" : " rats")
                                + ", and " + trapper.firstName + " dealt with " + Phrasing.obj(trapper) + " before breakfast."));
                if (rats <= 0) {
                    rats = 0;
                    sim.log(sim.elapsedMinutes, EventLog.DAILY, -1, Phrasing.pick(sim,
                            "The last rat is trapped. The stores are safe again — for now.",
                            "No more rats in the stores. The camp trapped the last of them.",
                            "The rats are gone, trapped one by one. The food stores breathe again."));
                }
            }
        }
    }

    // ------------------------------------------------------------ invasive

    private void maybeInvasive(Sim sim) {
        if (sim.dayNumber() < 30) return;
        if (invasiveActive) return;
        if (!sim.ecologyRng.chance(INVASIVE_CHANCE)) return;
        forceInvasive(sim, INVASIVE_KINDS[sim.ecologyRng.nextInt(INVASIVE_KINDS.length)]);
    }

    /** Staged entry (also used by the probe): a new species washes up. */
    public void forceInvasive(Sim sim, String kind) {
        invasiveActive = true;
        invasiveKind = kind;
        invasiveSpread = 5;
        invasiveTakenOverLogged = false;
        invasiveArrivals++;
        lastInvasiveMinute = sim.elapsedMinutes;
        sim.log(sim.elapsedMinutes, EventLog.DISCOVERY, -1, Phrasing.pick(sim,
                "Something new washed up on driftwood — " + kind + " — and it is already taking root where it landed.",
                "A piece of driftwood brought " + kind + " to the island. Nobody planted it, and nobody can say where it came from.",
                "There is " + kind + " growing by the beach now, arrived on driftwood. It spreads faster than anything native.",
                "Driftwood carried " + kind + " ashore. It is spreading through the jungle edge, crowding out what was there.",
                "A new arrival on the driftwood: " + kind + ". It wastes no time making itself at home.",
                "The tide brought " + kind + " in on a log. Within days it had spread further than anyone expected."));
    }

    /** The invasive spreads and competes: it thins the jungle soil
     *  under it, a little every day, for as long as it spreads. */
    private void invasiveDaily(Sim sim) {
        if (!invasiveActive) return;
        if (invasiveSpread < 100) {
            invasiveSpread = Math.min(100, invasiveSpread + 1 + sim.ecologyRng.nextDouble() * 2);
            sim.soil.deplete(sim, Types.Place.JUNGLE, INVASIVE_DEPLETE);
        }
        if (invasiveSpread >= 100 && !invasiveTakenOverLogged) {
            invasiveTakenOverLogged = true;
            sim.log(sim.elapsedMinutes, EventLog.DAILY, -1, Phrasing.pick(sim,
                    "The " + invasiveKind + " has taken over the jungle edge now. The native plants are crowded out where it grows.",
                    "Where the " + invasiveKind + " grows, nothing native grows any more. It owns that ground now.",
                    "The " + invasiveKind + " has spread as far as it can. The jungle is different where it took hold.",
                    "The driftwood stranger has won its ground: " + invasiveKind + " covers the jungle edge, and the old plants are gone from there."));
        }
    }

    // ------------------------------------------------------------ predator

    private void maybePredator(Sim sim) {
        if (sim.dayNumber() < 14) return;
        if (predatorActive) return;
        if (!sim.ecologyRng.chance(PREDATOR_CHANCE)) return;
        forcePredator(sim, PREDATOR_KINDS[sim.ecologyRng.nextInt(PREDATOR_KINDS.length)]);
    }

    /** Staged entry (also used by the probe): a predator is hunting. */
    public void forcePredator(Sim sim, String kind) {
        predatorActive = true;
        predatorKind = kind;
        predatorDaysLeft = 3 + sim.ecologyRng.nextInt(0, 4);
        lastPredatorMinute = sim.elapsedMinutes;
        sim.log(sim.elapsedMinutes, EventLog.DAILY, -1, Phrasing.pick(sim,
                "Something is hunting on the island — a " + kind + ", bold and hungry, working the edges of camp.",
                "A " + kind + " has been seen near camp, circling, looking for an easy meal. The pigs are nervous.",
                "There is a " + kind + " on the island now. It hunts at the edges, where the camp is thinnest.",
                "Tracks by the water: a " + kind + " is hunting here. The camp keeps the pigs close and the children closer.",
                "A " + kind + " came in with the tide and stayed. It is hunting, and the island knows it.",
                "The camp has a hunter now — a " + kind + ", patient, watching the pigs and the shallows."));
    }

    /** The predator hunts: pigs, stored food, and rarely a person. */
    private void predatorDaily(Sim sim) {
        if (!predatorActive) return;
        predatorDaysLeft--;
        if (predatorDaysLeft <= 0) {
            predatorActive = false;
            sim.log(sim.elapsedMinutes, EventLog.DAILY, -1, Phrasing.pick(sim,
                    "The " + predatorKind + " has moved on. The island feels safer, and the pigs come out again.",
                    "No sign of the " + predatorKind + " today. Whatever it was hunting, it has gone looking elsewhere.",
                    "The " + predatorKind + " is gone — swam off, or flown, or walked back into the jungle. The camp breathes out.",
                    "Three quiet days, and no sign of the " + predatorKind + ". It has left the island to the camp again."));
            return;
        }
        if (!sim.ecologyRng.chance(0.4)) return;
        Person victim = awakeAdult(sim);
        switch (predatorKind) {
            case "wild dog":
                if (sim.ecologyRng.chance(0.5)
                        && sim.wildlifePopulations.take(sim, Types.Wildlife.PIGS, 1)) {
                    pigsTakenByPredators++;
                    predatorEvents++;
                    sim.log(sim.elapsedMinutes, EventLog.DAILY, -1, Phrasing.pick(sim,
                            "The wild dog took a pig in the night — or the morning, nobody saw it happen, only the blood and the tracks.",
                            "A pig is gone, and the wild dog's tracks are all around where it slept. The camp counts the pigs twice now.",
                            "The wild dog got a pig. It dragged it into the jungle before anyone could shout.",
                            "Another pig gone to the wild dog. The camp builds the pen higher and keeps a watch."));
                } else if (victim != null && sim.ecologyRng.chance(0.15)) {
                    injure(sim, victim, "wild dog");
                }
                break;
            case "big bird":
                if (sim.ecologyRng.chance(0.4)
                        && sim.wildlifePopulations.take(sim, Types.Wildlife.PIGS, 1)) {
                    pigsTakenByPredators++;
                    predatorEvents++;
                    sim.log(sim.elapsedMinutes, EventLog.DAILY, -1, Phrasing.pick(sim,
                            "The big bird came down out of the sky and took a piglet, screaming, before anyone could reach it.",
                            "A shadow, a scream, and a piglet gone — the big bird carried it off over the jungle.",
                            "The big bird struck at the piglets today and got one. The sows keep the young close now.",
                            "The big bird circled all morning and dropped like a stone onto a piglet. The camp could only watch."));
                } else if (sim.island.totalMeals(sim.elapsedMinutes) > 0) {
                    double stolen = removeMeals(sim, 1);
                    if (stolen > 0) {
                        predatorEvents++;
                        sim.log(sim.elapsedMinutes, EventLog.FOOD, -1, Phrasing.pick(sim,
                                "The big bird stole food from the stores, bold as a thief, and was gone before anyone reached it.",
                                "The big bird swept down and snatched a meal from the drying rack. It eats well today; the camp does not.",
                                "Food gone from the stores, and great wing-marks in the sand. The big bird has learned where the food is.",
                                "The big bird raided the camp stores and flew off with a meal in its talons."));
                    }
                }
                break;
            default: // shark
                if (victim != null && sim.ecologyRng.chance(0.25)) {
                    injure(sim, victim, "shark");
                } else {
                    predatorEvents++;
                    sim.log(sim.elapsedMinutes, EventLog.DAILY, -1, Phrasing.pick(sim,
                            "A shark fin cut the water off the beach today, slow and close. Nobody swam.",
                            "A shark cruised the shallows all morning. The fishing stayed close to shore, and the swimming waited.",
                            "The shark is back offshore, a grey shadow under the waves. The camp fishes from the rocks, not the water.",
                            "A big shark moved through the cove and out again. The sea feels less friendly with it in it."));
                }
                break;
        }
    }

    /** A predator injures someone: a bite, plainly logged, never fatal
     *  by itself. The victim must be awake — a sleeper is never bitten
     *  in the log. */
    private void injure(Sim sim, Person victim, String kind) {
        if (victim == null || victim.activity == Types.Activity.SLEEP) return;
        predatorEvents++;
        BodyPart part = sim.ecologyRng.chance(0.5) ? BodyPart.FOREARM_LEFT : BodyPart.SHIN_LEFT;
        double severity = 25 + sim.ecologyRng.nextDouble() * 15;
        victim.body.addCondition(new BodyCondition(Types.ConditionType.BITE, part, severity,
                sim.elapsedMinutes, "bitten by a " + kind));
        victim.mind.fear = Mind.clamp(victim.mind.fear + 8);
        victim.mind.hope = Mind.clamp(victim.mind.hope - 3);
        sim.log(sim.elapsedMinutes, EventLog.HEALTH, victim.id, Phrasing.pick(sim,
                "A " + kind + " bit " + victim.firstName + " — a bad bite on the " + part.displayName
                        + ", bleeding, but " + Phrasing.subj(victim) + " got away.",
                victim.firstName + " was bitten by the " + kind + ", on the " + part.displayName
                        + ". It bled a lot, and " + Phrasing.subj(victim) + " is shaken, but alive.",
                "The " + kind + " got " + victim.firstName + " on the " + part.displayName
                        + ". A deep bite, cleaned as best anyone could, and " + victim.firstName + " will be sore for days.",
                victim.firstName + " came back from the water bleeding — the " + kind
                        + " had taken a bite out of " + Phrasing.poss(victim) + " " + part.displayName + "."));
    }

    // ------------------------------------------------------------ reef bleaching

    private void maybeBleaching(Sim sim) {
        if (bleachingActive) return;
        int season = Seasons.seasonIndex(sim);
        if (season != 0 && season != 1) return; // warm water: wet and hot seasons
        // At most about one bleaching a year: a bleached reef needs a
        // long recovery before the warm water can bleach it again.
        if (lastBleachMinute >= 0 && sim.elapsedMinutes - lastBleachMinute < 270 * Sim.DAY_MINUTES) return;
        if (!sim.ecologyRng.chance(BLEACH_CHANCE)) return;
        forceBleaching(sim);
    }

    /** Staged entry (also used by the probe): the reef bleaches. */
    public void forceBleaching(Sim sim) {
        bleachingActive = true;
        bleachDaysLeft = 60 + sim.ecologyRng.nextInt(0, 30);
        reefBleachings++;
        lastBleachMinute = sim.elapsedMinutes;
        sim.log(sim.elapsedMinutes, EventLog.DAILY, -1, Phrasing.pick(sim,
                "The reef has gone white. The warm water bleached the coral, and the fish are leaving the shallows.",
                "The coral is bleaching — white as bone under the clear water. The reef fish are thinning out.",
                "Warm water has bleached the reef. The colours are gone, and with them, day by day, the fish.",
                "The reef turned white this week. The fish that lived in it are scattering, and the fishing is poor.",
                "The coral bleached in the warm water, and the shallows went quiet. The reef will take a season to come back.",
                "White coral, empty water. The reef bleached, and the fish stocks are falling for the season."));
    }

    /** While the reef is bleached, fish stocks really fall: a paced
     *  take from the population (3 fish every third day, ~1/day —
     *  never below the bleach floor), and the birds feel it too.
     *  The visible fall is mostly the web modifier; the take is the
     *  real, measured bite. */
    private void bleachingDaily(Sim sim) {
        if (!bleachingActive) return;
        bleachDaysLeft--;
        double fish = sim.wildlifePopulations.total(Types.Wildlife.FISH);
        if (fish > BLEACH_FISH_FLOOR) {
            if (bleachTakeCooldown <= 0) {
                if (sim.wildlifePopulations.take(sim, Types.Wildlife.FISH, 3)) {
                    fishLostToBleach += 3;
                }
                bleachTakeCooldown = 2;
            } else {
                bleachTakeCooldown--;
            }
        }
        if (bleachDaysLeft <= 0) {
            bleachingActive = false;
            sim.log(sim.elapsedMinutes, EventLog.DAILY, -1, Phrasing.pick(sim,
                    "The reef is coming back. Colour is returning to the coral, and the fish are drifting in again.",
                    "The bleaching is over. The reef is not what it was, but the fish are coming back to it.",
                    "The reef has recovered from the bleaching. The shallows are alive again, slowly.",
                    "Colour is back on the reef, and fish with it. The bleaching cost the camp a season of good fishing."));
        }
    }

    // ------------------------------------------------------------ turtles

    private void maybeTurtleSeason(Sim sim) {
        if (turtleSeasonDaysLeft > 0) return;
        // Turtles come ashore as the hot season opens (seasonDay 91).
        if ((int) sim.island.seasonDay != 91) return;
        if (lastTurtleSeasonMinute >= 0
                && sim.elapsedMinutes - lastTurtleSeasonMinute < 300 * Sim.DAY_MINUTES) return;
        forceTurtleSeason(sim);
    }

    /** Staged entry (also used by the probe): turtles nest on the beach. */
    public void forceTurtleSeason(Sim sim) {
        turtleNests = 3 + turtleReturns + sim.ecologyRng.nextInt(0, 3);
        // v2.0 bigger island: turtles nest on the islet too, where nobody digs them up,
        // so once the camp knows it there are always a couple more on the beach.
        if (sim.island.isDiscovered(Types.Place.ISLET)) turtleNests += 2;
        turtleSeasonDaysLeft = 30;
        turtleSeasons++;
        lastTurtleSeasonMinute = sim.elapsedMinutes;
        sim.log(sim.elapsedMinutes, EventLog.DAILY, -1, Phrasing.pick(sim,
                "Turtles came ashore in the night and laid their eggs above the tide line — " + turtleNests + " nests in the sand.",
                "The turtles are nesting. " + turtleNests + " nests on the beach, full of eggs, and the camp has to decide what to do with them.",
                "Turtle tracks cross the beach this morning, and " + turtleNests + " nests lie in the sand. Eggs now, or turtles later.",
                "The turtles came, as they always do, and left " + turtleNests + " nests of eggs in the sand above the high tide.",
                "Nesting season: turtles hauled themselves up the beach in the dark and laid " + turtleNests + " nests of eggs.",
                "Turtles nested last night — " + turtleNests + " nests. The eggs are food, and the nests are the future. The camp must choose."));
    }

    /** The turtle trade-off, decided by hunger: a hungry camp harvests
     *  the eggs now; a fed camp protects the nests, and more turtles
     *  return next year. */
    private void turtleDaily(Sim sim) {
        if (turtleSeasonDaysLeft <= 0) return;
        turtleSeasonDaysLeft--;
        if (turtleNests <= 0) return;
        int alive = Math.max(1, sim.aliveCount());
        double meals = sim.island.totalMeals(sim.elapsedMinutes);
        if (meals < alive * 2) {
            // Hungry: harvest one nest's eggs now.
            int harvested = 1;
            turtleNests -= harvested;
            double eggs = 2;
            turtleEggsHarvested += eggs;
            addMeals(sim, Types.FoodKind.MEAT, eggs, 3);
            Person harvester = awakeAdult(sim);
            if (harvester != null) {
                sim.log(sim.elapsedMinutes, EventLog.FOOD, harvester.id, Phrasing.pick(sim,
                        harvester.firstName + " dug up a turtle nest and took the eggs. The camp is hungry, and eggs are food.",
                        "The camp is hungry, so " + harvester.firstName + " harvested a turtle nest — eggs for the pot, and one less nest for next year.",
                        harvester.firstName + " took eggs from a turtle nest. It felt wrong, and the camp ate anyway.",
                        "Hungry days: " + harvester.firstName + " dug into a turtle nest for eggs. The turtles will have fewer young this year."));
            } else {
                sim.log(sim.elapsedMinutes, EventLog.FOOD, -1,
                        "The camp dug up a turtle nest and took the eggs. The camp is hungry, and eggs are food.");
            }
        } else if (sim.ecologyRng.chance(0.3)) {
            // Fed: protect a nest; it pays back next year.
            turtleNests -= 1;
            turtleEggsProtected++;
            if (turtleReturns < 3) turtleReturns++;
            Person protector = awakeAdult(sim);
            if (protector != null) {
                sim.log(sim.elapsedMinutes, EventLog.FOOD, protector.id, Phrasing.pick(sim,
                        protector.firstName + " marked a turtle nest with sticks, to keep it safe. Eggs now would be easy; turtles later are better.",
                        protector.firstName + " guarded a turtle nest from the pigs and the gulls. The eggs stay where they are.",
                        "A turtle nest is marked and protected — " + protector.firstName + " put sticks around it and told everyone to leave it be.",
                        protector.firstName + " sat by a turtle nest a while, keeping the birds off. Next year, more turtles."));
            } else {
                sim.log(sim.elapsedMinutes, EventLog.FOOD, -1,
                        "A turtle nest is marked with sticks, to keep it safe. Eggs now would be easy; turtles later are better.");
            }
        }
        if (turtleSeasonDaysLeft == 0) {
            sim.log(sim.elapsedMinutes, EventLog.DAILY, -1, Phrasing.pick(sim,
                    "Turtle season is over. The nests that were protected will hatch, and the little turtles will find the sea.",
                    "The turtles have finished nesting. What was protected hatches; what was eaten is gone.",
                    "Nesting season ends. The beach is quiet again, and the protected nests wait for the hatch.",
                    "The last turtle nest is settled for the year. The camp will see, next year, whether protecting them paid off."));
        }
    }

    // ------------------------------------------------------------ guano

    /** Seabird colonies: while the birds are plentiful their guano is
     *  real compost on the beach and jungle soil — a farming boost
     *  the soil system works in over the following days. */
    private void guanoDaily(Sim sim) {
        double birds = sim.wildlifePopulations.total(Types.Wildlife.BIRDS);
        guanoColonies = birds > 100 ? 3 : birds > 60 ? 2 : birds > 30 ? 1 : 0;
        if (guanoColonies <= 0) return;
        double given = (GUANO_BEACH + GUANO_JUNGLE) * guanoColonies / 2.0;
        sim.soil.addCompost(sim, Types.Place.BEACH, GUANO_BEACH * guanoColonies / 2.0);
        sim.soil.addCompost(sim, Types.Place.JUNGLE, GUANO_JUNGLE * guanoColonies / 2.0);
        guanoCompostGiven += given;
        if (sim.dayNumber() >= 60 && sim.elapsedMinutes - lastGuanoLogMinute > 14 * Sim.DAY_MINUTES) { // v2.0: not news on day one
            lastGuanoLogMinute = sim.elapsedMinutes;
            sim.log(sim.elapsedMinutes, EventLog.DAILY, -1, Phrasing.pick(sim,
                    "The seabird colonies are thick on the cliffs, and their guano is rich in the soil below. The ground there grows well.",
                    "Guano from the seabird colonies washes into the soil by the cliffs. It is foul and it is good for growing.",
                    "The birds nest in their hundreds, and their droppings feed the soil. The camp spreads the guano where they plant.",
                    "Seabird guano is piling up under the colonies — the richest fertiliser on the island, free for the taking."));
        }
    }

    // ------------------------------------------------------------ whale

    private void maybeWhale(Sim sim) {
        if (sim.dayNumber() < 30) return;
        if (whaleActive) return;
        if (!sim.ecologyRng.chance(WHALE_CHANCE)) return;
        forceWhale(sim);
    }

    /** Staged entry (also used by the probe): a whale beaches. */
    public void forceWhale(Sim sim) {
        whaleActive = true;
        whaleMealsTotal = WHALE_MEALS_MIN + sim.ecologyRng.nextInt(0, WHALE_MEALS_SPAN);
        whaleMealsLeft = whaleMealsTotal;
        whaleMealsButchered = 0;
        whaleBonesMade = 0;
        whalesBeached++;
        lastWhaleMinute = sim.elapsedMinutes;
        sim.log(sim.elapsedMinutes, EventLog.MILESTONE, -1, Phrasing.pick(sim,
                "A whale beached itself in the night — huge, dying, more meat than the camp has ever seen at once.",
                "A whale lies on the beach, beached and dying. It is a mountain of meat, and the camp must butcher it before it spoils.",
                "The tide brought a whale in and left it on the sand. The camp stares at it: weeks of food, if they can cut it up in time.",
                "A whale beached overnight. It is the biggest thing that has ever happened to the camp's food stores.",
                "A whale came ashore and could not get back. The camp has meat for weeks — if the butchering holds.",
                "There is a whale on the beach. It dwarfs the shelters. The camp sharpens everything it owns and gets to work."));
    }

    /** Butchering is a multi-day project: a few meals a day into the
     *  stores, until the whale is done — and then the bones become
     *  tools. */
    private void whaleDaily(Sim sim) {
        if (!whaleActive) return;
        Person butcher = awakeAdult(sim);
        if (butcher == null) return;
        double cut = Math.min(WHALE_BUTCHER_PER_DAY, whaleMealsLeft);
        if (cut <= 0) {
            finishWhale(sim, butcher);
            return;
        }
        whaleMealsLeft -= cut;
        whaleMealsButchered += cut;
        addMeals(sim, Types.FoodKind.MEAT, cut, 5);
        butcher.practice(Types.Skill.HUNTING, 0.2, sim.elapsedMinutes);
        if (whaleMealsButchered <= WHALE_BUTCHER_PER_DAY + 0.01 || sim.ecologyRng.chance(0.3)) {
            sim.log(sim.elapsedMinutes, EventLog.FOOD, butcher.id, Phrasing.pick(sim,
                    butcher.firstName + " is butchering the whale, cutting meat in great slabs and carrying it to the stores.",
                    "The butchering goes on: " + butcher.firstName + " works the whale with a sharp stone, and the meat keeps coming.",
                    butcher.firstName + " spent the day on the whale, up to " + Phrasing.poss(butcher) + " elbows in it, and the camp eats well tonight.",
                    "Whale meat again — " + butcher.firstName + " carved another load off the carcass and hauled it to camp."));
        }
        if (whaleMealsLeft <= 0) finishWhale(sim, butcher);
    }

    /** The whale is done: the bones become tools, and the log remembers. */
    private void finishWhale(Sim sim, Person butcher) {
        whaleActive = false;
        sim.island.tools.add(new Tool(Types.ToolType.CLUB, butcher.id, "a club of whale bone"));
        sim.island.tools.add(new Tool(Types.ToolType.SHARP_STONE, butcher.id, "a knife of whale bone"));
        whaleBonesMade = 2;
        sim.log(sim.elapsedMinutes, EventLog.MILESTONE, butcher.id, Phrasing.pick(sim,
                "The whale is butchered. " + butcher.firstName + " kept the best bones — a club and a knife of whale bone, strong and light.",
                "Nothing of the whale is wasted: the meat is stored, and " + butcher.firstName + " made tools from its bones.",
                "The whale is done — " + (int) whaleMealsButchered + " meals from it, and bone tools that will outlast the meat.",
                butcher.firstName + " finished the whale and held up a bone knife, sharp as any stone. The camp has whale-bone tools now."));
    }

    // ------------------------------------------------------------ wreck reef

    /** The old wreck slowly becomes habitat: fish near it rise over
     *  the years as the reef grows. */
    private void wreckReefDaily(Sim sim) {
        if (wreckReefProgress >= 100) return;
        wreckReefProgress = Math.min(100, wreckReefProgress + WRECK_REEF_PER_DAY);
        int milestone = (int) (wreckReefProgress / 25);
        if (milestone > wreckReefMilestone) {
            wreckReefMilestone = milestone;
            reefGrowths++;
            sim.log(sim.elapsedMinutes, EventLog.DAILY, -1, Phrasing.pick(sim,
                    "The old wreck is becoming a reef. Coral and weed cover it now, and small fish crowd around it.",
                    "The wreck is more reef than wreck these days — fish shelter in it, and the fishing near it is better.",
                    "The wreck has grown into the reef. What was a ruin is now a home for fish.",
                    "Coral has taken the wreck over. The fish love it, and the camp fishes closer to it every year."));
        }
    }

    // ------------------------------------------------------------ forest regrowth

    /** Cut forest regrows: saplings sprout where the forest has
     *  thinned, and grow up through the forest's own daily aging. */
    private void regrowthDaily(Sim sim) {
        int trees = sim.forest.treeCount();
        if (trees >= SEEDED_TREES) return;
        double chance = trees < 10 ? REGROWTH_CHANCE_THIN : REGROWTH_CHANCE;
        if (!sim.ecologyRng.chance(chance)) return;
        Forest.Species s = sim.ecologyRng.chance(0.5) ? Forest.Species.COCONUT
                : sim.ecologyRng.chance(0.5) ? Forest.Species.BREADFRUIT : Forest.Species.MANGO;
        sim.forest.trees.add(new Forest.Tree(s, Types.Place.JUNGLE, 0));
        saplingsRegrown++;
        if (sim.ecologyRng.chance(0.3)) {
            sim.log(sim.elapsedMinutes, EventLog.DAILY, -1, Phrasing.pick(sim,
                    "A new sapling is pushing up where the forest was cut. The jungle is growing back, slowly.",
                    "Saplings are coming up in the cut ground. The forest is healing itself, a tree at a time.",
                    "Where they cut trees, young green shoots are rising. The forest regrows, if they let it.",
                    "A sapling stands where a cut tree fell. Given years, the forest will be whole again."));
        }
    }

    // ------------------------------------------------------------ helpers

    /** First living adult who is awake (never a sleeper — sleep
     *  coherence: a waking line is only ever written for someone up).
     *  Null when nobody is up; callers fall back to a camp-level line. */
    private static Person awakeAdult(Sim sim) {
        for (Person p : sim.people) {
            if (p.alive && !Realism.small(p) && p.activity != Types.Activity.SLEEP) return p;
        }
        return null;
    }

    /** An awake adult with a skill at least at the given level, else null. */
    private static Person awakeAdultWithSkill(Sim sim, Types.Skill skill, double level) {
        for (Person p : sim.people) {
            if (p.alive && !Realism.small(p) && p.activity != Types.Activity.SLEEP
                    && p.skill(skill) >= level) return p;
        }
        return null;
    }

    /** Remove meals from the stores (oldest first); returns what was
     *  actually removed. */
    private static double removeMeals(Sim sim, double amount) {
        double left = amount;
        List<FoodItem> stores = sim.island.foodStores;
        for (int i = 0; i < stores.size() && left > 0; i++) {
            FoodItem f = stores.get(i);
            if (f.kind == Types.FoodKind.SALVAGE_WATER || f.isSpoiled(sim.elapsedMinutes)) continue;
            double take = Math.min(f.meals, left);
            f.meals -= take;
            left -= take;
        }
        stores.removeIf(f -> f.meals <= 0);
        return amount - left;
    }

    /** Add meals to the stores, expiring in {@code days}. */
    private static void addMeals(Sim sim, Types.FoodKind kind, double meals, int days) {
        if (meals <= 0) return;
        sim.island.foodStores.add(new FoodItem(kind, meals,
                sim.elapsedMinutes + (long) days * Sim.DAY_MINUTES));
    }

    // ------------------------------------------------------------ pages

    /** Lines for a person's page (empty when nothing applies). */
    public String summary(Sim sim, Person p) {
        if (sim == null || p == null) return "";
        StringBuilder sb = new StringBuilder();
        if (whaleActive && p.id == lastWhaleButcherId(sim)) sb.append("Butchering the beached whale. ");
        if (ratsTrapped > 0 && p.id == lastTrapperId) sb.append("Has trapped rats. ");
        return sb.toString().trim();
    }

    // Last trapper, for the person page.
    public int lastTrapperId = -1;

    private static int lastWhaleButcherId(Sim sim) {
        // The butcher is whoever is working the whale today: the first
        // awake adult. Display-only, so no state is kept for it.
        for (Person p : sim.people) {
            if (p.alive && !Realism.small(p) && p.activity != Types.Activity.SLEEP) return p.id;
        }
        return -1;
    }

    /** Front-page line about the ecology (empty when nothing yet). */
    public String frontLine(Sim sim) {
        StringBuilder sb = new StringBuilder();
        if (rats > 0) sb.append("Rats in the stores (").append((int) rats).append("). ");
        if (invasiveActive) sb.append("Invasive ").append(invasiveKind).append(" spreading. ");
        if (predatorActive) sb.append("A ").append(predatorKind).append(" is hunting. ");
        if (bleachingActive) sb.append("The reef is bleached. ");
        if (turtleSeasonDaysLeft > 0) sb.append("Turtles nesting (").append(turtleNests).append(" nests). ");
        if (whaleActive) sb.append("A whale beached — butchering (").append((int) whaleMealsLeft).append(" meals left). ");
        if (wreckReefProgress > 1) sb.append("The wreck is becoming a reef (").append((int) wreckReefProgress).append("%). ");
        if (saplingsRegrown > 0) sb.append(saplingsRegrown).append(" saplings regrown. ");
        return sb.toString().trim();
    }

    /** Codex lines for the Ecology page's v2.0 Phase 2a sections: one
     *  line per wildlife stock (the new stocks included, with their
     *  home place), the turtle nesting ground, and the reef. Pure
     *  function of state — no RNG — so the UI may call it whenever it
     *  renders, and the probe asserts on it. */
    public List<String> wildlifeCodexLines(Sim sim) {
        List<String> out = new ArrayList<>();
        for (Types.Wildlife w : Types.Wildlife.values()) {
            if (w == Types.Wildlife.INSECTS) continue;
            double total = sim.wildlifePopulations.total(w);
            StringBuilder sb = new StringBuilder();
            sb.append(WildlifePopulations.pluralName(w)).append(": ").append((int) total);
            String home = stockHome(w);
            if (home != null) sb.append(" (").append(home).append(")");
            if (sim.wildlifePopulations.isExtinct(w)) sb.append(" — gone from the island.");
            else if (sim.wildlifePopulations.cannotBreed(w)) sb.append(" — too few left to breed.");
            else if (WildlifePopulations.inBreedingSeason(sim, w)) sb.append(" — breeding now.");
            else sb.append(" — out of breeding season.");
            out.add(sb.toString());
        }
        // Turtles: the nesting ground is the Far Beach.
        StringBuilder tb = new StringBuilder("Turtle nesting — the far beach. ");
        if (turtleSeasons == 0) {
            tb.append("The turtles have not nested yet. When they do, the camp faces a choice: "
                    + "harvest the eggs now, because the camp is hungry — or protect the nests, "
                    + "and more turtles return next year.");
        } else {
            tb.append(turtleSeasons).append(turtleSeasons == 1 ? " turtle season has" : " turtle seasons have")
                    .append(" come. The camp harvested ").append((int) turtleEggsHarvested)
                    .append(" eggs' worth of meals and protected ").append(turtleEggsProtected)
                    .append(" nests. ");
            if (turtleSeasonDaysLeft > 0) {
                tb.append(turtleNests).append(" nests are in the sand now, with ")
                        .append(turtleSeasonDaysLeft).append(" days of the season left.");
            } else {
                tb.append(turtleReturns).append(" protected nests will pay back as more turtles next year.");
            }
        }
        out.add(tb.toString());
        // Reef life: the living reef, the wreck becoming one, bleaching.
        StringBuilder rb = new StringBuilder("Reef life — the shallows off the beach and the far beach. ");
        rb.append((int) sim.wildlifePopulations.total(Types.Wildlife.FISH)).append(" fish in the shallows, ")
                .append((int) sim.wildlifePopulations.total(Types.Wildlife.REEF_FISH)).append(" reef fish off the far beach. ");
        if (wreckReefProgress >= 100) {
            rb.append("The old wreck is a reef now, and the fish shelter in it. ");
        } else if (wreckReefProgress > 1) {
            rb.append("The old wreck is becoming a reef — ").append((int) wreckReefProgress).append("% grown. ");
        } else {
            rb.append("The old wreck is still a wreck. Given years, coral and weed will take it over. ");
        }
        if (bleachingActive) {
            rb.append("The reef is bleached now — the coral white, the shallows quiet, the fish thinning.");
        } else if (reefBleachings > 0) {
            rb.append("The reef has bleached ").append(reefBleachings)
                    .append(reefBleachings == 1 ? " time. " : " times. ")
                    .append((int) fishLostToBleach).append(" fish were lost to bleaching in all.");
        } else {
            rb.append("The reef has never bleached.");
        }
        out.add(rb.toString());
        return out;
    }

    /** Home place of a stock, in plain words, or null when it ranges
     *  the whole island. (v2.0 Phase 2a.) */
    public static String stockHome(Types.Wildlife w) {
        switch (w) {
            case REEF_FISH: return "far beach";
            case MUDFISH: return "mangrove lagoon";
            case MANGROVE_CRAB: return "mangrove mud";
            case FRUIT_BAT: return "deep jungle";
            case CRABS: return "shallows and mangrove";
            case SNAKES: return "jungle and deep jungle";
            case PIGS: return "jungle";
            default: return null;
        }
    }

    // ------------------------------------------------------------ persistence

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        List<Object> wm = new ArrayList<>();
        for (double v : webModifier) wm.add(v);
        m.put("webModifier", wm);
        m.put("webShifts", webShifts);
        m.put("fishEatenByBirds", fishEatenByBirds);
        m.put("pigsTakenByPredators", pigsTakenByPredators);
        m.put("birdTakeCooldown", birdTakeCooldown);
        m.put("bleachTakeCooldown", bleachTakeCooldown);
        m.put("rats", rats);
        m.put("ratsTrapped", ratsTrapped);
        m.put("ratMealsEaten", ratMealsEaten);
        m.put("lastRatArrivalMinute", lastRatArrivalMinute);
        m.put("invasiveActive", invasiveActive);
        m.put("invasiveKind", invasiveKind);
        m.put("invasiveSpread", invasiveSpread);
        m.put("lastInvasiveMinute", lastInvasiveMinute);
        m.put("invasiveTakenOverLogged", invasiveTakenOverLogged);
        m.put("predatorActive", predatorActive);
        m.put("predatorKind", predatorKind);
        m.put("predatorDaysLeft", predatorDaysLeft);
        m.put("lastPredatorMinute", lastPredatorMinute);
        m.put("bleachingActive", bleachingActive);
        m.put("bleachDaysLeft", bleachDaysLeft);
        m.put("fishLostToBleach", fishLostToBleach);
        m.put("lastBleachMinute", lastBleachMinute);
        m.put("turtleNests", turtleNests);
        m.put("turtleSeasonDaysLeft", turtleSeasonDaysLeft);
        m.put("turtleEggsHarvested", turtleEggsHarvested);
        m.put("turtleEggsProtected", turtleEggsProtected);
        m.put("turtleReturns", turtleReturns);
        m.put("lastTurtleSeasonMinute", lastTurtleSeasonMinute);
        m.put("guanoColonies", guanoColonies);
        m.put("guanoCompostGiven", guanoCompostGiven);
        m.put("lastGuanoLogMinute", lastGuanoLogMinute);
        m.put("whaleActive", whaleActive);
        m.put("whaleMealsLeft", whaleMealsLeft);
        m.put("whaleMealsTotal", whaleMealsTotal);
        m.put("whaleMealsButchered", whaleMealsButchered);
        m.put("whaleBonesMade", whaleBonesMade);
        m.put("lastWhaleMinute", lastWhaleMinute);
        m.put("wreckReefProgress", wreckReefProgress);
        m.put("wreckReefMilestone", wreckReefMilestone);
        m.put("saplingsRegrown", saplingsRegrown);
        m.put("lastTrapperId", lastTrapperId);
        m.put("ratArrivals", ratArrivals);
        m.put("invasiveArrivals", invasiveArrivals);
        m.put("predatorEvents", predatorEvents);
        m.put("reefBleachings", reefBleachings);
        m.put("turtleSeasons", turtleSeasons);
        m.put("whalesBeached", whalesBeached);
        m.put("reefGrowths", reefGrowths);
        return m;
    }

    public void fromJson(Map<String, Object> m) {
        if (m == null) return;
        List<Object> wm = Json.list(m, "webModifier");
        for (int i = 0; i < webModifier.length && i < wm.size(); i++) {
            if (wm.get(i) instanceof Number) webModifier[i] = ((Number) wm.get(i)).doubleValue();
        }
        webShifts = Json.integer(m, "webShifts", 0);
        fishEatenByBirds = Json.num(m, "fishEatenByBirds", 0);
        pigsTakenByPredators = Json.integer(m, "pigsTakenByPredators", 0);
        birdTakeCooldown = Json.integer(m, "birdTakeCooldown", 0);
        bleachTakeCooldown = Json.integer(m, "bleachTakeCooldown", 0);
        rats = Json.num(m, "rats", 0);
        ratsTrapped = Json.integer(m, "ratsTrapped", 0);
        ratMealsEaten = Json.num(m, "ratMealsEaten", 0);
        lastRatArrivalMinute = Json.lng(m, "lastRatArrivalMinute", -1);
        invasiveActive = Json.bool(m, "invasiveActive", false);
        invasiveKind = Json.str(m, "invasiveKind", "");
        invasiveSpread = Json.num(m, "invasiveSpread", 0);
        lastInvasiveMinute = Json.lng(m, "lastInvasiveMinute", -1);
        invasiveTakenOverLogged = Json.bool(m, "invasiveTakenOverLogged", false);
        predatorActive = Json.bool(m, "predatorActive", false);
        predatorKind = Json.str(m, "predatorKind", "");
        predatorDaysLeft = Json.integer(m, "predatorDaysLeft", 0);
        lastPredatorMinute = Json.lng(m, "lastPredatorMinute", -1);
        bleachingActive = Json.bool(m, "bleachingActive", false);
        bleachDaysLeft = Json.integer(m, "bleachDaysLeft", 0);
        fishLostToBleach = Json.num(m, "fishLostToBleach", 0);
        lastBleachMinute = Json.lng(m, "lastBleachMinute", -1);
        turtleNests = Json.integer(m, "turtleNests", 0);
        turtleSeasonDaysLeft = Json.integer(m, "turtleSeasonDaysLeft", 0);
        turtleEggsHarvested = Json.num(m, "turtleEggsHarvested", 0);
        turtleEggsProtected = Json.integer(m, "turtleEggsProtected", 0);
        turtleReturns = Json.integer(m, "turtleReturns", 0);
        lastTurtleSeasonMinute = Json.lng(m, "lastTurtleSeasonMinute", -1);
        guanoColonies = Json.integer(m, "guanoColonies", 0);
        guanoCompostGiven = Json.num(m, "guanoCompostGiven", 0);
        lastGuanoLogMinute = Json.lng(m, "lastGuanoLogMinute", -100000);
        whaleActive = Json.bool(m, "whaleActive", false);
        whaleMealsLeft = Json.num(m, "whaleMealsLeft", 0);
        whaleMealsTotal = Json.num(m, "whaleMealsTotal", 0);
        whaleMealsButchered = Json.num(m, "whaleMealsButchered", 0);
        whaleBonesMade = Json.integer(m, "whaleBonesMade", 0);
        lastWhaleMinute = Json.lng(m, "lastWhaleMinute", -1);
        wreckReefProgress = Json.num(m, "wreckReefProgress", 0);
        wreckReefMilestone = Json.integer(m, "wreckReefMilestone", 0);
        saplingsRegrown = Json.integer(m, "saplingsRegrown", 0);
        lastTrapperId = Json.integer(m, "lastTrapperId", -1);
        ratArrivals = Json.integer(m, "ratArrivals", 0);
        invasiveArrivals = Json.integer(m, "invasiveArrivals", 0);
        predatorEvents = Json.integer(m, "predatorEvents", 0);
        reefBleachings = Json.integer(m, "reefBleachings", 0);
        turtleSeasons = Json.integer(m, "turtleSeasons", 0);
        whalesBeached = Json.integer(m, "whalesBeached", 0);
        reefGrowths = Json.integer(m, "reefGrowths", 0);
    }
}
