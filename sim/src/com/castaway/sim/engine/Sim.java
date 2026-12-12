package com.castaway.sim.engine;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The world. One sim-minute per {@link #tick()}; {@link #advance(int)}
 * runs many ticks fast (catch-up on open). All randomness flows through the
 * seeded {@link #rng}, whose state is persisted, so a run is deterministic
 * given its seed.
 *
 * <p>Sim time: minute 0 is 08:00 on day 1, plus {@link #clockOffsetMinutes}
 * (v1.6: the app aligns the island clock to the device local clock, so
 * minute 0 is whatever local time the world was created at).
 * {@link #currentTimeMillis()} maps
 * sim minutes onto the real start epoch. v1.8.9: the sim runs in real
 * time, always — one wall minute is one sim minute, through the anchor
 * below. The v1.8.8 speed layer (pause, 1x/2x/4x/8x) was removed at
 * Pedro's request ("We can get rid of the time change bar"); the tick
 * sequence itself never saw the speed.
 */
public final class Sim {
    // v1.5 E1: save version. 1 = v1.0.0–v1.4.0; 2 = v1.5 (v1.5 system keys,
    // life-cycle fields, log archive); 3 = v1.6 (escape, outside world,
    // knowledge, generations, customs, slow sickness, small world, and the
    // two new dedicated RNG streams). Bumped whenever the save gains fields
    // an older build would misread; SaveMigrator knows what each older
    // version is missing.
    public static final int VERSION = 3;

    /** Minutes in a day. */
    public static final int DAY_MINUTES = 1440;
    /** Sim minute 0 = 08:00. */
    public static final int START_HOUR = 8;

    public final long seed;
    /** Real-world epoch millis at sim minute 0. */
    public final long startEpochMillis;
    public long elapsedMinutes;
    /** The save version this world was loaded from (VERSION for a fresh
     *  world). Set by {@link #fromJsonMap} via the migrator; diagnostic —
     *  it tells the next save, and any bug report, what shape the save
     *  arrived in. Not persisted (the next save is written at VERSION). */
    // v1.5 E1
    public int loadedVersion = VERSION;
    /** Sim minute the user last looked (for "while you were away"). */
    public long lastSeenMinute;

    public final Rng rng;
    /**
     * Seeded RNG used ONLY for thought generation. The inner voice draws
     * from this stream, never from {@link #rng}, so adding thoughts never
     * re-rolls the world's luck: a world's fate (who finds food, who
     * gets sick) is the same with thoughts on or off, apart from the
     * small will-to-live effects thoughts themselves apply. Seeded from
     * the world seed, persisted as {@code thoughtRngState} (v1.0.0 saves
     * have no such field and start from the seed-derived state).
     */
    public final Rng thoughtRng;
    /**
     * Seeded RNG used ONLY for the v1.4 consciousness systems (dreams,
     * moral choices, surprises). Like {@link #thoughtRng}: seeded from
     * the world seed, persisted as {@code dreamRngState} (older saves
     * have no such field and start from the seed-derived state), so the
     * inner life never re-rolls the world's luck.
     */
    // v1.4 consciousness
    public final Rng dreamRng;
    /**
     * Seeded RNG used ONLY for the v1.4 personality/memory systems
     * (memory resurfacing, memory-driven comfort, attachment shifts).
     * Like {@link #thoughtRng}: seeded from the world seed, persisted
     * as {@code mindRngState} (older saves have no such field and
     * start from the seed-derived state), so the inner life never
     * re-rolls the world's luck.
     */
    // v1.4 personality/memory
    public final Rng mindRng;
    /**
     * Seeded RNG used ONLY for the v1.6 generations systems
     * (inheritance, inbreeding hazards, language drift, myth).
     * Like {@link #thoughtRng}: seeded from the world seed, persisted
     * as {@code generationsRngState} (older saves have no such field
     * and start from the seed-derived state), so generations never
     * re-roll the world's luck — the world RNG stream stays identical
     * to a world without this group, and only state changes (a baby's
     * traits, an inbred infant's death) can shift world outcomes.
     */
    // v1.6 generations
    public final Rng generationsRng;
    /**
     * Seeded RNG used ONLY for the v1.6 small-world systems (pig naming
     * and feeding, ant theft/bites/moves, notable-fish catches and
     * sightings, camp-bird visits). Like {@link #thoughtRng}: seeded
     * from the world seed, persisted as {@code smallWorldRngState}
     * (older saves have no such field and start from the seed-derived
     * state), so the small world never re-rolls the world's luck — the
     * world RNG stream stays identical to a world without this group.
     * (First cut drew on {@code sim.rng} and tipped the v1.5 Macro
     * probe's live sunburn check from 1 line to 0 in 60 days; the
     * separate stream restores it.)
     */
    // v1.6 smallworld
    public final Rng smallWorldRng;
    /**
     * Seeded RNG used ONLY for the v1.6.2 aliveness pass (ambient
     * dialogue and small moments). Like {@link #thoughtRng}: seeded
     * from the world seed, persisted as {@code aliveRngState} (older
     * saves have no such field and start from the seed-derived state),
     * so the small talk never re-rolls the world's luck — the world
     * RNG stream stays identical to a world without this pass.
     * "ALIVERNG" in ASCII, like mindRng's "MINDRNG".
     */
    // v1.6.2 aliveness
    public final Rng aliveRng;
    /**
     * Seeded RNG used ONLY for the v1.7 love/grief/power systems
     * (courtship, unrequited love, demagogue speeches, scapegoating,
     * justice choices). Like {@link #thoughtRng}: seeded from the
     * world seed, persisted as {@code loveRngState} (older saves have
     * no such field and start from the seed-derived state), so love
     * never re-rolls the world's luck — the world RNG stream stays
     * identical to a world without this group. "LOVERNG" in ASCII.
     */
    // v1.7 love/grief/power
    public final Rng loveRng;
    /**
     * Seeded RNG used ONLY for the v1.7 ends of life (childhood and old
     * age gates). Like {@link #aliveRng}: seeded from the world seed,
     * persisted as {@code endsRngState} (older saves have no such field
     * and start from the seed-derived state), so childhood and old age
     * never re-roll the world's luck — the world RNG stream stays
     * identical to a world without this group. "ENDSRNG" in ASCII.
     */
    // v1.7 ends of life
    public final Rng endsRng;
    /**
     * Seeded RNG used ONLY for the v1.7 faith/art systems (prayer,
     * doubt, omens, shrines, carving, instruments, jewellery, songs,
     * dances). Like {@link #thoughtRng}: seeded from the world seed,
     * persisted as {@code faithArtRngState} (older saves have no such
     * field and start from the seed-derived state), so faith and art
     * never re-roll the world's luck — the world RNG stream stays
     * identical to a world without this group. "FAITHART" in ASCII.
     */
    // v1.7 faith/art
    public final Rng faithArtRng;
    /**
     * Seeded RNG used ONLY for the v1.7 island's-past discoveries
     * (ruins, carvings, bones, the predecessor's camp, wreck pieces,
     * and the discoverer pick). Like {@link #thoughtRng}: seeded from
     * the world seed, persisted as {@code pastRngState} (older saves
     * have no such field and start from the seed-derived state), so the
     * island's past never re-rolls the world's luck — the world RNG
     * stream stays identical to a world without this group. The draft
     * drew on {@code sim.rng} and perturbed world fate; the separate
     * stream restores it. "PASTRNG" in ASCII, like mindRng's "MINDRNG".
     */
    // v1.7 island's past
    public final Rng pastRng;
    /**
     * Seeded RNG used ONLY for the v1.7 making-a-living systems' NEW
     * rolls (woven cloth, crop failure). Like {@link #thoughtRng}:
     * seeded from the world seed, persisted as
     * {@code livelihoodRngState} (older saves have no such field and
     * start from the seed-derived state), so the new livelihood rolls
     * never re-roll the world's luck. The draft's existing rolls stay
     * on {@code sim.rng} in their original order, so world fate is
     * untouched except where a fixed gate itself changes.
     * "LIVELIHOOD" in ASCII, like mindRng's "MINDRNG".
     */
    // v1.7 livelihood
    public final Rng livelihoodRng;
    /**
     * Seeded RNG used ONLY for the v1.7 world-beyond systems (the far
     * island sighting, canoe building and trips, lost crews, evidence
     * of other castaways, stranger arrivals). Like {@link #thoughtRng}:
     * seeded from the world seed, persisted as {@code beyondRngState}
     * (older saves have no such field and start from the seed-derived
     * state), so the world beyond never re-rolls the world's luck —
     * the world RNG stream stays identical to a world without this
     * group. "BYNDRNG" in ASCII. (The first cut drew on {@code sim.rng}
     * and so shifted every later world draw; the separate stream
     * restores the v1.6.2 world fate exactly.)
     */
    // v1.7 world beyond one island
    public final Rng beyondRng;
    /**
     * Seeded RNG used ONLY for the v1.7 night/sleep/senses systems
     * (insomnia, night sounds, the night-watch pick, moonlight
     * fishing, sleep-debt mistakes, a deaf person missing a call for
     * help). Like {@link #thoughtRng}: seeded from the world seed,
     * persisted as {@code nightRngState} (older saves have no such
     * field and start from the seed-derived state), so the night never
     * re-rolls the world's luck — the world RNG stream stays identical
     * to a world without this group. "NIGHTRNG" in ASCII. (The draft
     * drew on {@code sim.rng} — the night-sound roll alone took tens
     * of thousands of draws a year — and so shifted every later world
     * draw; the separate stream restores the v1.6.2 world fate
     * exactly. Phrasing variant picks stay on {@code aliveRng}, as
     * everywhere else.)
     */
    // v1.7 night/sleep/senses
    public final Rng nightRng;
    /**
     * Seeded RNG used ONLY for the v1.8 groups (one stream per group).
     * Like {@link #thoughtRng}: seeded from the world seed, persisted
     * as {@code <group>RngState} (older saves have no such field and
     * start from the seed-derived state), so no v1.8 group ever
     * re-rolls the world's luck. "CIVILIZE" / "SKYTIMES" / "ARRIVALS"
     * / "ECOLOGYS" / "MINDDEEP" / "PLAYTIME" / "GREATWRK" in ASCII.
     */
    // v1.8 civilization
    public final Rng civilizationRng;
    // v1.8 sky and deep time
    public final Rng skyTimeRng;
    // v1.8 other people arriving
    public final Rng arrivalsRng;
    // v1.8 ecology as a web
    public final Rng ecologyRng;
    // v1.8 mind's depths and meaning
    public final Rng mindDepthsRng;
    // v1.8 play, humor, beautiful moments
    public final Rng playRng;
    // v1.8 projects no one person finishes
    public final Rng greatWorksRng;
    // v1.9 sacred objects: "SACREDOB" in ASCII.
    public final Rng sacredObjectsRng;
    // v1.9 last founder dies / a new people: "NEWPPLRG" in ASCII.
    public final Rng newPeopleRng;
    // v1.9 war and civilization's shadow: "WARSHADW" in ASCII.
    public final Rng warShadowRng;
    // v1.9 sea's depths and sky's script: "SEASKYRG" in ASCII.
    public final Rng seaSkyRng;
    // v1.9 invisible world: "INVISIBL" in ASCII.
    public final Rng invisibleWorldRng;
    // v1.9 archive: "ARCHIVES" in ASCII.
    public final Rng archiveRng;
    // v1.9 world moving on: "WORLDMOV" in ASCII.
    public final Rng worldMovingOnRng;
    // v1.9.1 longevity L3 treatment: "TREATMNT" in ASCII.
    public final Rng treatmentRng;
    // v1.9.1 longevity L4 pair formation: "PAIRFORM" in ASCII.
    public final Rng pairFormationRng;
    // v1.9.1 L1 food preserving: "PRESERVE" in ASCII.
    public final Rng foodPreserveRng;
    // v1.9.1 L2 fire keeping: "FIREKEEP" in ASCII.
    public final Rng fireKeepRng;
    /** v1.8.12 W7 (research R4/R7/R8/R11/R12/R14/R15): own stream, so
     *  W7 draws never re-roll the world's luck. "RSRCH7RG" in ASCII. */
    public final Rng research7Rng;
    // v2.0 Phase 2a: Valley farming + new stocks — tending picks,
    // fishing-shore picks, and the 2a log lines. Own stream, so 2a
    // draws never re-roll the world's luck. "VALLEYRG" in ASCII.
    // Persisted as valleyRngState; older saves have no such field
    // and start from the seed-derived state.
    public final Rng valleyRng;
    // v2.0 Phase 2b: shared household meals — the evening chance and
    // the meal lines. Own stream, so meal draws never re-roll the
    // pair-formation stream they used to share (a meal draw per
    // household per evening shifted the nudge rolls enough to flip
    // the longpairs dusk check: 20 vs 11 became 10 vs 26).
    // "SHAREDML" in ASCII. Persisted as sharedMealRngState; older
    // saves have no such field and start from the seed-derived state.
    public final Rng sharedMealRng;
    // v2.0 Phase 2c: obsidian, storage pots, thatch — every 2c chance
    // roll and log pick. Own stream, so 2c draws never re-roll the
    // livelihood stream they used to share: a single unconditional
    // 0.10/day draw in maybeFireStoragePots shifted the cloth-session
    // sequence enough that the longpairs staged couple lost Maya on
    // day 21 (2 acts vs 20) and the 365d sleep leg picked up 4
    // violations. "PHASE2CR" in ASCII. Persisted as
    // phase2cRngState; older saves have no such field and start from
    // the seed-derived state.
    public final Rng phase2cRng;
    /** v1.6.2 aliveness: short spoken exchanges, newest last, capped
     *  at {@link Aliveness#MAX_DIALOGUES} (oldest dropped). Persisted
     *  under the "dialogues" key; a v1.6.1 save with no such key loads
     *  as empty. Display-only — no stat effects. */
    public final List<Dialogue> dialogues = new ArrayList<>();
    /** v1.6.2 uniqueness (worker G): FNV-1a hashes of the normalised
     *  form of every player-visible sentence ever emitted in this save
     *  (see {@link Phrasing}). The dedup guard reads it on every
     *  {@link #log} call; persisted under "usedTextHashes" (additive
     *  key — {@link #VERSION} stays 3). Rebuilt from the loaded log
     *  entries and archive headlines on load, so an old save's history
     *  still counts even though it never saved the set. */
    public final Set<Long> usedTextHashes = new HashSet<>();
    /** v1.8.12 W8: last-use minute per base-sentence hash (see
     *  {@link Phrasing#BASE_RETIRE_MINUTES}) — the rolling 7-day base
     *  retirement. Persisted under "baseLastUsed" (hash -> minute); an
     *  old save without it starts empty, and fromJson rebuilds it from
     *  the loaded log entries, so the window survives a reload. */
    public final Map<Long, Long> baseLastUsed = new HashMap<>();
    /** v1.4 personality/memory: diagnostic counters, so the depth is
     *  measurable, not asserted. Persisted. */
    public int memoryComforts;
    public int resurfaces;
    // v1.4 relationships store: pair texture, inner conflicts, own RNG stream.
    public final RelationshipStore relationships = new RelationshipStore();
    // v1.5 water & disease: the stream, the rain, the pathogens, the latrine.
    public final WaterModel water = new WaterModel();
    public final Disease disease = new Disease();
    public final Sanitation sanitation = new Sanitation();
    public final Spoilage spoilage = new Spoilage();
    // v1.5 island systems: sky, sea, land and living things.
    public final Moon moon = new Moon();
    public final Tides tides = new Tides();
    public final Seasons seasons = new Seasons();
    public final WeatherSystems weather = new WeatherSystems();
    public final Ocean ocean = new Ocean();
    public final Erosion erosion = new Erosion();
    public final Decomposition decomposition = new Decomposition();
    public final WildlifePopulations wildlifePopulations = new WildlifePopulations();
    public final Insects insects = new Insects();
    public final Forest forest = new Forest();
    public final Soil soil = new Soil();
    public final SaltAndPreserving salt = new SaltAndPreserving();
    public final Climate climate = new Climate();
    // v1.5 L5/L10/H19: faction life, dark deeds, personal reserves.
    public final FactionLife factionLife = new FactionLife();
    public final DarkDeeds darkDeeds = new DarkDeeds();
    public final Planning planning = new Planning();
    // v1.6 customs: weddings, funeral rites, trials, exile, council,
    // ownership, trade, hoarding, inheritance.
    public final Customs customs = new Customs();
    /** v2.0 bigger island: the out-camp on the far side of the island. */
    public final Outpost outpost = new Outpost();
    // v1.5 X1-X6 macro: the sun, the sky, and catastrophe.
    public final Macro macro = new Macro();
    // v1.6 small world: named pigs, ant colonies, notable fish, camp birds.
    public final SmallWorld smallWorld = new SmallWorld();
    // v1.6 slowsick: scurvy, salt, iodine, parasites, red tide, and the
    // addiction arcs (Rosa's cigarettes, Frank's metformin).
    public final SlowSickness slowSickness = new SlowSickness();
    // v1.6 escape: the raft, the signal fire, the SOS, the horizon, and leaving.
    public final Escape escape = new Escape();
    // v1.6 outside world: driftwood, bottles, planes, sharks, rip tides, reef cuts.
    public final OutsideWorld outside = new OutsideWorld();
    // v1.6 knowledge that can die: crafts held by specific people, books.
    public final Knowledge knowledge = new Knowledge();
    // v1.6 generations: inheritance, language drift, myth. Persisted
    // under the "generations" key (tolerant defaults — a v1.5 save
    // loads with an empty record and starts recording from that day).
    public final Generations generations = new Generations();
    // v1.7: ends of life, faith/art, making a living, the island's
    // past, night/sleep/senses, love/grief/power, the world beyond one
    // island. Each persists under its own key with tolerant defaults —
    // a v1.6.2 save loads with none of them started, exactly as a camp
    // that has not grown them yet. Sim.VERSION stays 3 (additive keys).
    public final EndsOfLife endsOfLife = new EndsOfLife();
    public final FaithArt faithArt = new FaithArt();
    public final Livelihood livelihood = new Livelihood();
    public final IslandPast islandPast = new IslandPast();
    public final NightSenses nightSenses = new NightSenses();
    public final LoveGriefPower loveGriefPower = new LoveGriefPower();
    public final BeyondIsland beyondIsland = new BeyondIsland();
    // v1.8: civilization, sky and deep time, other people arriving,
    // ecology as a web, mind's depths and meaning, play/humor/beauty,
    // projects no one person finishes. Each persists under its own key
    // with tolerant defaults — an older save loads with none of them
    // started, exactly as a camp that has not grown them yet.
    // Sim.VERSION stays 3 (additive keys).
    public final Civilization civilization = new Civilization();
    public final SkyTime skyTime = new SkyTime();
    public final Arrivals arrivals = new Arrivals();
    public final Ecology ecology = new Ecology();
    public final MindDepths mindDepths = new MindDepths();
    public final Play play = new Play();
    public final GreatWorks greatWorks = new GreatWorks();
    // v1.9: sacred objects. Persists under its own key with tolerant
    // defaults — an older save loads with none of them started. Sim.VERSION stays 3.
    public final SacredObjects sacredObjects = new SacredObjects();
    // v1.9: last founder dies / a new people. Persists under its own key
    // with tolerant defaults — an older save loads with none of them started. Sim.VERSION stays 3.
    public final NewPeople newPeople = new NewPeople();
    // v1.9: war and civilization's shadow. Persists under its own key
    // with tolerant defaults — an older save loads with none of them started. Sim.VERSION stays 3.
    public final WarShadow warShadow = new WarShadow();
    // v1.9: sea's depths and sky's script. Persists under its own key
    // with tolerant defaults — an older save loads with none of them started. Sim.VERSION stays 3.
    public final SeaSky seaSky = new SeaSky();
    // v1.9: the invisible world — disease vectors, spirits, microbes,
    // the unseen. Persists under its own key with tolerant defaults —
    // an older save loads with none of them started. Sim.VERSION stays 3.
    public final InvisibleWorld invisibleWorld = new InvisibleWorld();
    // v1.9: the archive — the colony's records as physical things.
    // Persists under its own key with tolerant defaults — an older save
    // loads with none of them started. Sim.VERSION stays 3.
    public final Archive archive = new Archive();
    // v1.9: the world moving on. Persists under its own key with
    // tolerant defaults — an older save loads with none of them started. Sim.VERSION stays 3.
    public final WorldMovingOn worldMovingOn = new WorldMovingOn();
    // v1.9.1 longevity L3: treatment — better care for the sick and
    // injured, knowledge carried by specific people and lost when they
    // die. Persists under its own key with tolerant defaults — an older
    // save loads with no lore held. Sim.VERSION stays 3.
    public final Treatment treatment = new Treatment();
    // v1.9.1 longevity L4: pair formation — adults pairing off into
    // lasting households so the second generation arrives. Builds on
    // LoveGriefPower courtships and Maturity/Fertility, replaces
    // neither. Persists under its own key with tolerant defaults — an
    // older save loads with no households. Sim.VERSION stays 3.
    public final PairFormation pairFormation = new PairFormation();
    // v1.9.1 L1: food preserving — smoking, caching, surplus stores.
    // Persists under its own key with tolerant defaults — an older save
    // loads with nothing preserved by this system yet. Sim.VERSION stays 3.
    public final FoodPreserving foodPreserving = new FoodPreserving();
    // v1.9.1 L2: fire keeping — banking embers, tending duty, carrying
    // fire, losing it and starting over. Extends Fire, never replaces
    // it. Persists under its own key with tolerant defaults — an older
    // save loads with no embers banked and no keeper. Sim.VERSION stays 3.
    public final FireKeeping fireKeeping = new FireKeeping();
    // v1.8.12 W7 (research R4/R7/R8/R11/R12/R14/R15): director, recovery
    // brake, storylets, stock notices, dehydration stages. Persists
    // under the "research7" key with tolerant defaults — an older save
    // loads with none of it started, exactly as a camp that has not
    // grown it yet. Sim.VERSION stays 3 (additive keys).
    public final Research7 research7 = new Research7();

    // v1.8.12 W6 (research R9/R10): routine + shared purpose, and
    // ritual/grief/meaning. Each persists under its own key with
    // tolerant defaults — an older save loads with strangers'
    // numbers (routine 30, no purpose, no rituals yet).
    public final Routine routine = new Routine();
    public final Rituals rituals = new Rituals();

    // v1.7.0 release gates — one flag per group. A group ships only
    // once its probe has passed; the coordinator owns these flags and
    // flips one on when its group ships as v1.7.x. Workers: do NOT
    // touch these flags or the guarded tick calls below.
    public static final boolean V17_G1_ENDS_OF_LIFE = true; // v1.7.6 shipped
    public static final boolean V17_G2_FAITH_ART = true; // v1.7.1 shipped
    public static final boolean V17_G3_LIVELIHOOD = true;
    public static final boolean V17_G4_ISLAND_PAST = true;
    public static final boolean V17_G5_NIGHT_SENSES = true; // v1.7.4 shipped
    public static final boolean V17_G6_LOVE_GRIEF_POWER = true; // v1.7.2 shipped
    public static final boolean V17_G7_BEYOND_ISLAND = true; // v1.7.5 shipped

    // v1.8.0 release gates — one flag per group. A group ships only
    // once its probe has passed; the coordinator owns these flags and
    // flips one on when its group ships as v1.8.x. Workers: do NOT
    // touch these flags or the guarded tick calls below.
    public static final boolean V18_G1_CIVILIZATION = true; // v1.8.13 ships G1 (last v1.8 group)
    public static final boolean V18_G2_SKY_TIME = true;
    public static final boolean V18_G3_ARRIVALS = true; // v1.8.5 ships fifth
    public static final boolean V18_G4_ECOLOGY = true; // v1.8.7 ships G4 (softened):
    // rat drain halved (Ecology RAT_MEALS_PER_DAY 0.04 -> 0.02, per Pedro's
    // SOFTEN decision 2026-11-28 ~5:40 AM); probe re-run from scratch for v1.8.7.
    public static final boolean V18_G5_MIND_DEPTHS = true; // v1.8.3 ships third
    public static final boolean V18_G6_PLAY = true; // v1.8.1 ships second (second finisher)
    public static final boolean V18_G7_GREAT_WORKS = true; // v1.8.0 ships first (first finisher)

    // v1.9.0 release gates — one flag per group, all true in the single
    // v1.9.0 release. A group ships only once its probe has passed.
    public static final boolean V19_G1_SACRED = true; // v1.9.0 ships G1 (sacred objects)
    public static final boolean V19_G2_NEW_PEOPLE = true; // v1.9.0 ships G2 (last founder / new people)
    public static final boolean V19_G3_WAR_SHADOW = true; // v1.9.0 ships G3 (war and civilization's shadow)
    public static final boolean V19_G4_SEA_SKY = true; // v1.9.0 ships G4 (sea's depths and sky's script)
    public static final boolean V19_G5_INVISIBLE = true; // v1.9.0 ships G5 (invisible world)
    public static final boolean V19_G6_ARCHIVE = true; // v1.9.0 ships G6 (archive and its burning)
    public static final boolean V19_G7_WORLD_ON = true; // v1.9.0 ships G7 (world moving on)

    // v1.9.1 longevity gates — L3 treatment, L4 pair formation.
    public static final boolean VLONG_L3_TREATMENT = true; // v1.9.1 ships L3 (treatment)
    public static final boolean VLONG_L4_PAIRS = true; // v1.9.1 ships L4 (pair formation)

    // v1.9.1 longevity gates — one flag per system, all true in the
    // single v1.9.1 release. A system ships only once its probe has passed.
    public static final boolean VLONG_L1_PRESERVE = true; // v1.9.1 ships L1 (food preserving)
    public static final boolean VLONG_L2_FIREKEEP = true; // v1.9.1 ships L2 (fire keeping)
    public final List<Person> people = new ArrayList<>();
    public final Island island = new Island();
    public final List<Faction> factions = new ArrayList<>();
    public final EventLog log = new EventLog();
    /**
     * v1.8.11 chunk L (Engine recording) — one {@link DailyRecord} per
     * day, appended read-only by {@link #recordDaily()} at the end of
     * {@link #daily()}. Island-level rows are kept forever; per-person
     * rows are kept for the most recent 365 days only (see
     * {@link #trimDailyPersonRows}). Persisted under the
     * {@code "dailyRecords"} key with tolerant defaults — a save
     * without the key loads with an empty series (additive key,
     * {@link #VERSION} stays 3, same as the v1.8 group keys; no
     * {@link SaveMigrator} step needed). The UI reads it through
     * {@link #dayRecap(int)} and directly for the Stats series.
     */
    public final List<DailyRecord> dailyRecords = new ArrayList<>();

    /**
     * v1.7.3 sleep coherence: diagnostic counter — how many waking-only
     * log entries were created for a person whose activity was SLEEP at
     * the moment of logging. Generation-time gates are supposed to keep
     * this at zero; the counter is the engine checking its own invariant
     * (ProbeSleepCoherence asserts it). Never serialized, never throws,
     * never changes behaviour — it only counts. Samples keep the first
     * few violations as "minute category name: text" for debugging.
     */
    public int sleepViolations = 0;
    public final List<String> sleepViolationSamples = new ArrayList<>();

    public int nextPersonId = 0;
    public int nextFactionId = 1;

    private static final String[] FACTION_NAMES = {
        "The Beach Crew", "The Fire Keepers", "The Cave Folk", "The Foragers",
        "The Hilltop Group", "The Cove People", "The Builders", "The Fishers"
    };

    private static final String[] BABY_BOY_NAMES = {
        "Noah", "Liam", "Mateo", "Elias", "Jonah", "Silas", "Ezra", "Felix",
        // v2.0: enough names that no two people on the island have to share one.
        "Leo", "Theo", "Jude", "Milo", "Arlo", "Caleb", "Rowan", "Jasper", "Hugo", "Nico", "Emil", "Asher",
        "Finn", "Otis", "Reed", "Soren", "Tobias", "Luca", "Kai", "Rafael", "Idris", "Bram", "Cyrus", "Dov",
        "Anton", "Basil", "Corin", "Davi", "Eamon", "Gideon", "Joss", "Lior", "Marlo", "Oren", "Pax", "Quill"
    };
    private static final String[] BABY_GIRL_NAMES = {
        "Mia", "Ella", "Nora", "Ivy", "Luna", "Ada", "June", "Wren",
        "Iris", "Cora", "Thea", "Maeve", "Opal", "Elsie", "Hazel", "Lila", "Noor", "Pearl", "Ruth", "Sage",
        "Tess", "Vera", "Willa", "Zora", "Alma", "Bea", "Clara", "Dalia", "Esme", "Faye", "Greta", "Inez",
        "Juno", "Kira", "Lark", "Marin", "Nell", "Odette", "Posy", "Rhea", "Sunny", "Tamsin", "Una", "Yara"
    };

    private double inherit(double a, double b) {
        return Mind.clamp((a + b) / 2 + (rng.nextDouble() - 0.5) * 36);
    }

    /** A name nobody on the island, living or dead, has had; falls back to one no living person has. */
    private String babyName(boolean girl) {
        String[] pool = girl ? BABY_GIRL_NAMES : BABY_BOY_NAMES;
        int start = rng.nextInt(pool.length);
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 0; i < pool.length; i++) {
                String n = pool[(start + i) % pool.length];
                boolean taken = false;
                for (Person q : people) {
                    if (n.equals(q.firstName) && (pass == 0 || (q.alive && !q.departed))) { taken = true; break; }
                }
                if (!taken) return n;
            }
        }
        return pool[start];
    }

    private Sim(long seed, long startEpochMillis) {
        this.seed = seed;
        this.startEpochMillis = startEpochMillis;
        // v1.8.9 real time: the wall-clock anchor for the 1:1 mapping
        // (see the time section). A fresh world starts playing at 1x
        // from its own start epoch.
        this.speedAnchorWallMillis = startEpochMillis;
        this.speedAnchorElapsedMinutes = 0;
        this.rng = new Rng(seed);
        this.thoughtRng = new Rng(seed ^ 0xA5A55A5A5A5A5A5AL);
        // v1.4 consciousness
        this.dreamRng = new Rng(seed ^ 0xD9EAD9EAD9EAD9EAL);
        // v1.4 personality/memory
        this.mindRng = new Rng(seed ^ 0x4D494E44524E47L);
        // v1.6 generations
        this.generationsRng = new Rng(seed ^ 0x47454E4552415449L);
        // v1.6 smallworld: "SMLLWRNG" in ASCII, like mindRng's "MINDRNG".
        this.smallWorldRng = new Rng(seed ^ 0x534D4C4C57524E47L);
        // v1.6.2 aliveness: "ALIVERNG" in ASCII.
        this.aliveRng = new Rng(seed ^ 0x414C495645524E47L);
        // v1.7 love/grief/power: "LOVERNG" in ASCII.
        this.loveRng = new Rng(seed ^ 0x4C4F5645524E47L);
        // v1.7 ends of life: "ENDSRNG" in ASCII.
        this.endsRng = new Rng(seed ^ 0x454E4453524E47L);
        // v1.7 faith/art: "FAITHART" in ASCII.
        this.faithArtRng = new Rng(seed ^ 0x4641495448415254L);
        // v1.7 island's past: "PASTRNG" in ASCII.
        this.pastRng = new Rng(seed ^ 0x50415354524E47L);
        // v1.7 livelihood: "LIVELIHOOD" in ASCII.
        this.livelihoodRng = new Rng(seed ^ 0x4C4956454C494844L);
        // v1.7 world beyond one island: "BYNDRNG" in ASCII.
        this.beyondRng = new Rng(seed ^ 0x42594E44524E47L);
        // v1.7 night/sleep/senses: "NIGHTRNG" in ASCII.
        this.nightRng = new Rng(seed ^ 0x4E49474854524E47L);
        // v1.8 civilization: "CIVILIZE" in ASCII.
        this.civilizationRng = new Rng(seed ^ 0x434956494C495A45L);
        // v1.8 sky and deep time: "SKYTIMES" in ASCII.
        this.skyTimeRng = new Rng(seed ^ 0x534B5954494D4553L);
        // v1.8 other people arriving: "ARRIVALS" in ASCII.
        this.arrivalsRng = new Rng(seed ^ 0x4152524956414C53L);
        // v1.8 ecology as a web: "ECOLOGYS" in ASCII.
        this.ecologyRng = new Rng(seed ^ 0x45434F4C4F475953L);
        // v1.8 mind's depths and meaning: "MINDDEEP" in ASCII.
        this.mindDepthsRng = new Rng(seed ^ 0x4D494E4444454550L);
        // v1.8 play, humor, beautiful moments: "PLAYTIME" in ASCII.
        this.playRng = new Rng(seed ^ 0x504C415954494D45L);
        // v1.8 projects no one person finishes: "GREATWRK" in ASCII.
        this.greatWorksRng = new Rng(seed ^ 0x475245415457524BL);
        this.sacredObjectsRng = new Rng(seed ^ 0x5341435245444F42L); // "SACREDOB"
        this.newPeopleRng = new Rng(seed ^ 0x4E455750504C5247L); // "NEWPPLRG"
        this.warShadowRng = new Rng(seed ^ 0x5741525348414457L); // "WARSHADW"
        this.seaSkyRng = new Rng(seed ^ 0x534541534B595247L); // "SEASKYRG"
        this.invisibleWorldRng = new Rng(seed ^ 0x494E56495349424CL); // "INVISIBL"
        this.archiveRng = new Rng(seed ^ 0x4152434849564553L); // "ARCHIVES"
        this.worldMovingOnRng = new Rng(seed ^ 0x574F524C444D4F56L); // "WORLDMOV"
        this.treatmentRng = new Rng(seed ^ 0x54524541544D4E54L); // "TREATMNT"
        this.pairFormationRng = new Rng(seed ^ 0x50414952464F524DL); // "PAIRFORM"
        this.foodPreserveRng = new Rng(seed ^ 0x5052455345525645L); // "PRESERVE"
        this.fireKeepRng = new Rng(seed ^ 0x464952454B454550L); // "FIREKEEP"
        // v1.8.12 W7 research: "RSRCH7RG" in ASCII.
        this.research7Rng = new Rng(seed ^ 0x5253524348375247L);
        // v2.0 Phase 2a Valley farming + new stocks: "VALLEYRG" in ASCII.
        this.valleyRng = new Rng(seed ^ 0x56414C4C45595247L);
        // v2.0 Phase 2b shared household meals: "SHAREDML" in ASCII.
        this.sharedMealRng = new Rng(seed ^ 0x5348415245444D4CL);
        // v2.0 Phase 2c obsidian / storage pots / thatch: "PHASE2CR" in ASCII.
        this.phase2cRng = new Rng(seed ^ 0x5048415345324352L);
        this.relationships.reseed(seed); // v1.4 relationships store
    }

    // ------------------------------------------------------------ construction

    /** Fresh world with the ten castaways, at the given start time. */
    public static Sim create(long seed, long startEpochMillis) {
        Sim sim = new Sim(seed, startEpochMillis);
        sim.buildCast();
        // v1.6 knowledge: day-0 knowers and the wreck's books.
        sim.knowledge.seedInitial(sim);
        // Salvage from the wreck on the beach: a little packaged food and water.
        sim.island.salvageMealsLeft = 6;
        sim.island.salvageWaterLitresLeft = 4;
        sim.log(0, EventLog.DAILY, -1,
                "Ten people wake on a beach they do not know. The boat is gone. There is a scattering of salvage, and nothing else.");
        sim.log(0, EventLog.DAILY, -1,
                "Hannah Brooks is seven months pregnant. The group has a few days of medicine, about twenty-five puffs in an inhaler, three cigarettes, and one EpiPen between them.");
        return sim;
    }

    /** Fresh world starting now, with a random seed. */
    public static Sim createDefault() {
        return create(System.currentTimeMillis() ^ 0x5DEECE66DL, System.currentTimeMillis());
    }

    private void buildCast() {
        addPerson(make(0, "Frank", "Delgado", 63, false, "retired accountant",
                "Bad knees. Type 2 diabetes — a few days of metformin in his pocket.",
                new Mind(45, 85, 40, 60, 40)));
        addPerson(make(1, "Maya", "Thompson", 19, true, "fast-food worker",
                "Young and strong. Her phone died on day one.",
                new Mind(70, 45, 75, 65, 45)));
        addPerson(make(2, "Hannah", "Brooks", 29, true, "elementary school teacher",
                "Seven months pregnant.",
                new Mind(65, 80, 70, 85, 50)));
        addPerson(make(3, "Kevin", "Osei", 34, false, "rideshare driver",
                "Asthma — inhaler with about 25 puffs left.",
                new Mind(55, 60, 65, 70, 45)));
        Person rosa = make(4, "Rosa", "Jimenez", 45, true, "hairdresser, mom of two back home",
                "Great with people, great hands, never camped. Smoker — the nicotine runs out with her last cigarette.",
                new Mind(60, 65, 80, 85, 50));
        rosa.childrenBackHome = 2; // v1.8.2 facts: the only founder with children back home
        addPerson(rosa);
        addPerson(make(5, "Daniel", "Park", 27, false, "junior software developer",
                "Analytical, learns fast. Has never lit a fire or caught a fish.",
                new Mind(80, 70, 45, 60, 35)));
        addPerson(make(6, "Grace", "Whitfield", 58, true, "retired librarian",
                "Knows plants from books — theory only, never practice. Needs reading glasses.",
                new Mind(75, 85, 40, 75, 30)));
        addPerson(make(7, "Tyler", "Nguyen", 23, false, "barista, college dropout",
                "Strong, restless, hates waiting.",
                new Mind(65, 40, 70, 55, 55)));
        addPerson(make(8, "Marcus", "Webb", 38, false, "warehouse forklift operator",
                "Strong back, practical. Quick temper when he is hungry.",
                new Mind(45, 60, 55, 45, 60)));
        addPerson(make(9, "Sophie", "Laurent", 31, true, "wedding photographer",
                "Notices everything. Allergic to shellfish — carries one EpiPen.",
                new Mind(75, 65, 60, 70, 40)));

        Person frank = getPerson(0);
        frank.diabetic = true;
        frank.badKnees = true;
        frank.metforminPills = 4;
        frank.body.bloodSugar = 140;

        Person hannah = getPerson(2);
        hannah.pregnant = true;
        // Due in about 8 weeks (7 months pregnant at the start), ±1 week.
        hannah.dueMinute = 56L * DAY_MINUTES + rng.nextInt(-7 * DAY_MINUTES, 7 * DAY_MINUTES);

        Person kevin = getPerson(3);
        kevin.asthmatic = true;
        kevin.inhalerPuffs = 25;

        Person rosa2 = getPerson(4);
        rosa2.smoker = true;
        rosa2.cigarettes = 3;

        Person grace = getPerson(6);
        grace.needsGlasses = true;
        grace.hasGlasses = true;
        grace.skills[Types.Skill.PLANT_KNOWLEDGE.ordinal()] = 8; // book theory only

        Person marcus = getPerson(8);
        marcus.quickTemper = true;

        Person sophie = getPerson(9);
        sophie.shellfishAllergy = true;
        sophie.hasEpiPen = true;

        // Starting needs: tired, thirsty and shaken, but not yet in danger.
        for (Person p : people) {
            p.body.hunger = 70;
            p.body.thirst = 75;
            p.body.sleep = 65;
            p.body.warmth = 80;
            p.body.energy = 75;
            p.mind.willToLive = 70 + rng.nextInt(0, 20);
            p.mind.hope = 60 + rng.nextInt(0, 15);
            // v1.5 H9: immune strength starts from age and chronic
            // conditions — the young start stronger than the old.
            p.body.immuneStrength = ImmuneSystem.baseline(p.ageYears, p.diabetic, p.smoker);
        }
        // A few starting affinities: small, seeded, mostly neutral.
        for (Person a : people) {
            for (Person b : people) {
                if (a.id == b.id) continue;
                a.affinity.put(b.id, (double) rng.nextInt(-5, 12));
                a.trust.put(b.id, (double) rng.nextInt(0, 8));
            }
        }
        // Rosa looks out for Maya; Hannah and Grace get on.
        getPerson(4).changeAffinity(1, 10);
        getPerson(1).changeAffinity(4, 10);
        getPerson(2).changeAffinity(6, 10);
        getPerson(6).changeAffinity(2, 10);
        // v1.4 personality/memory: seed each castaway's inner life from
        // their bio (values, fears, desires, habits, coping, attachment).
        for (Person p : people) p.mind.personality = Personality.forCastMember(p.id);
        // v1.5 H4: the cast comes ashore in the clothes they were wearing.
        for (Person p : people) Clothing.seedArrivalOutfit(p);
        nextPersonId = 10;
    }

    private Person make(int id, String first, String last, int age, boolean female,
                       String background, String notes, Mind mind) {
        return new Person(id, first, last, age, female, background, notes, mind);
    }

    private void addPerson(Person p) {
        people.add(p);
    }

    // ------------------------------------------------------------------- time

    /** 0-based day number (day 1 = 0). */
    public int dayNumber() { return (int) (elapsedMinutes / DAY_MINUTES); }

    // v1.6 device-clock alignment (Pedro, first real-device feedback):
    // the island's time-of-day must BE the phone owner's local
    // time-of-day — 3:04 PM for him is 3:04 PM on the island, night for
    // him is night on the island. The sim still ticks 1:1 in real time;
    // only the phase is aligned. clockOffsetMinutes shifts the island
    // clock (minute 0 = 08:00 + offset); it is set by
    // {@link #alignClockToDevice()} at creation and by
    // {@link #advanceToNow(long)} after every catch-up (v1.8.2:
    // advance first, then align — never align while elapsed is stale,
    // or the island ends up a whole gap ahead of the device), persisted
    // in the save, and 0 for every probe and every old save (their
    // behaviour is unchanged). Day number and date never move with the
    // offset — only the hour and minute do.
    public long clockOffsetMinutes = 0;

    /**
     * Island clock minute-of-day for any sim minute, 0..1439 — the
     * single source of truth for displaying a time (v1.8.9 clock fix).
     * Island time is 08:00 + elapsed + the device-alignment offset:
     * minute 0 is 08:00 on day 1, NOT 00:00. Every displayed clock
     * time must come through here (via {@link #hourOfMinute} /
     * {@link #minuteOfMinute}) — never through the raw elapsed minute,
     * which is 8 hours behind the island clock and would print e.g.
     * 11:00 AM for a 7:00 PM island moment (dreams at "1 PM", night
     * watch at "2 PM"). Stored minute values stay elapsed; only the
     * display converts.
     */
    public int clockMinute(long minute) {
        return (int) ((START_HOUR * 60L + minute + clockOffsetMinutes) % DAY_MINUTES);
    }

    /** Minute of the island day, 0..1439 (08:00 + elapsed + offset). */
    public int minuteOfDay() {
        return clockMinute(elapsedMinutes);
    }

    /** Hour of day, 0..23. */
    public int hourOfDay() {
        return minuteOfDay() / 60;
    }

    /** Hour (0..23) of a given sim minute, with the clock offset applied
     *  (for displaying historical minutes, e.g. log timestamps). */
    public int hourOfMinute(long minute) {
        return clockMinute(minute) / 60;
    }

    /** Minute within the hour of a given sim minute, offset applied. */
    public int minuteOfMinute(long minute) {
        return clockMinute(minute) % 60;
    }

    /**
     * Align the island clock's time-of-day to the device local clock.
     * Idempotent while the device stays in one time zone (both clocks
     * tick 1:1, so a second call shifts by 0); re-aligns after travel
     * or a clock change. Uses the device default time zone — never a
     * hardcoded one — so the island follows the owner if they travel.
     * Pure Java (java.util.Calendar); called only by the app, never by
     * probes, so engine determinism for a fixed seed is untouched.
     */
    public void alignClockToDevice() {
        java.util.Calendar cal = java.util.Calendar.getInstance();
        int deviceMinute = cal.get(java.util.Calendar.HOUR_OF_DAY) * 60
                + cal.get(java.util.Calendar.MINUTE);
        alignToMinute(deviceMinute);
    }

    /** Shift the island clock so its time-of-day equals the given
     *  minute-of-day (0..1439). The testable core of
     *  {@link #alignClockToDevice()}: the app passes the device clock,
     *  a probe passes a fake one. */
    public void alignToMinute(int deviceMinute) {
        int islandMinute = minuteOfDay();
        long shift = (deviceMinute - islandMinute + DAY_MINUTES) % DAY_MINUTES;
        clockOffsetMinutes += shift;
    }

    /**
     * v1.8.9 real time — the wall-clock to sim-minutes mapping is 1:1
     * (one wall minute is one sim minute, always). The v1.8.8 speed
     * layer (pause, 1x/2x/4x/8x, the Control dock) was removed at
     * Pedro's request; what remains of it is the anchor: the mapping
     * is {@code sim minutes owed at wall instant W} =
     * {@code speedAnchorElapsedMinutes + (W - speedAnchorWallMillis)
     * / 60000}. The anchor moves forward by exactly the wall time
     * each settled batch of minutes consumed, so sub-minute remainders
     * stay owed across ticks — nothing is lost or double-counted.
     * The per-call catch-up cap is the same 366 sim-days advanceToNow
     * always had — a huge gap is caught up progressively, one capped
     * batch per call, never discarded. A v1.8.8 save that was paused
     * or at 2x/4x/8x loads here with its saved "speed" key ignored:
     * it resumes at 1x and the gap since its anchor is caught up at
     * 1x by the first advanceToNow, exactly like a world that was
     * simply closed — the island clock stays aligned to the device
     * clock (ProbeV189LoadAt1x proves it).
     */
    /** Max sim-minutes advanced by one catch-up call (366 days). */
    public static final int MAX_CATCHUP_MINUTES = 366 * DAY_MINUTES;

    /** v2.0 — island time runs faster than ours: one real day is
     *  TIME_SCALE island days (Pedro's call: 10). The island clock
     *  therefore no longer follows the phone's clock; it keeps its
     *  own day and night, each island day lasting 2 h 24 min of ours. */
    public static final int TIME_SCALE = 10;
    /** v2.0 — the speed the island is running at: 1 is real time (a day
     *  there is a day here), TIME_SCALE is fast. Pedro switches between
     *  them from the app. Saved with the island. */
    public int timeScale = 1;
    /** Real milliseconds one island minute takes at the current speed. */
    public long wallMsPerMinute() { return 60_000L / Math.max(1, timeScale); }

    /** Change speed without the island clock jumping: settle what is
     *  owed at the old speed up to this instant, then measure from here
     *  at the new one. */
    public void setTimeScale(long nowMillis, int scale) {
        advanceToNow(nowMillis);
        if (nowMillis > speedAnchorWallMillis && simMinutesDue(nowMillis) - elapsedMinutes < MAX_CATCHUP_MINUTES) {
            speedAnchorWallMillis = nowMillis;
            speedAnchorElapsedMinutes = elapsedMinutes;
        }
        timeScale = Math.max(1, scale);
    }

    /** Wall-clock instant the current 1x segment is measured from. */
    public long speedAnchorWallMillis;
    /** Sim minutes elapsed at {@link #speedAnchorWallMillis}. Invariant:
     *  always equals {@link #elapsedMinutes} — every path that moves
     *  elapsed minutes (advance, settle) moves this with it. */
    public long speedAnchorElapsedMinutes;

    /** Sim minutes owed at the given wall instant. Never less than
     *  the minutes already elapsed; a wall clock gone backwards owes
     *  nothing new. Real time, always: one wall minute is one sim
     *  minute (v1.8.9 — the speed layer is gone). */
    public long simMinutesDue(long nowMillis) {
        long wallMinutes = (nowMillis - speedAnchorWallMillis) / wallMsPerMinute();
        if (wallMinutes < 0) wallMinutes = 0;
        return speedAnchorElapsedMinutes + wallMinutes;
    }

    /** Settle any minutes owed, then re-anchor at {@code nowMillis}
     *  (dropping at most a sub-minute remainder, see the section
     *  header). Returns true when the settle hit the catch-up cap —
     *  then the anchor is left mid-gap on purpose, so the rest of the
     *  gap stays owed instead of being discarded. */
    private boolean settleAndAnchor(long nowMillis) {
        long t = Math.max(nowMillis, speedAnchorWallMillis);
        long due = simMinutesDue(t);
        long adv = due - elapsedMinutes;
        boolean capped = adv > MAX_CATCHUP_MINUTES;
        if (adv > 0) {
            if (capped) adv = MAX_CATCHUP_MINUTES;
            advance((int) adv);
        }
        if (!capped) {
            // advance() already moved the anchor forward by exactly
            // the wall time the settled minutes consumed; re-anchoring
            // at t drops only the sub-minute remainder.
            speedAnchorWallMillis = t;
            speedAnchorElapsedMinutes = elapsedMinutes;
        }
        return capped;
    }

    /**
     * v1.8.2 — catch-up with the clock in the right order. The old
     * SimStore order aligned FIRST and then advanced: the align moved
     * the island clock to the device time, and the advance moved it
     * forward by the gap again — the island ended up exactly the gap
     * ahead of the device, so dawn systems fired at true-night hours
     * ("First light" at 11:56 PM on Pedro's phone) and a later realign
     * exposed those entries at their true hour. Advance FIRST (guards
     * during catch-up then see the true gap hours, (device - gap) up
     * to device), then align (a no-op unless the device clock itself
     * changed). Same one-year cap as SimStore used to apply. The
     * {@code nowMillis} parameter (not the live clock) is what makes
     * this probeable: ProbeV182TimeOfDay drives it with a fake now.
     *
     * <p>v1.8.9: the advance is owed minutes at real time (1:1 wall
     * minutes — the speed layer is gone), and the align always runs:
     * the island clock stays aligned to the device clock.
     */
    public void advanceToNow(long nowMillis) {
        long due = simMinutesDue(nowMillis);
        long adv = due - elapsedMinutes;
        if (adv > 0) {
            if (adv > MAX_CATCHUP_MINUTES) adv = MAX_CATCHUP_MINUTES;
            advance((int) adv);
        }
        // v2.0: no align to the device clock — at 10 island days per
        // real day the island keeps its own time of day.
    }

    public boolean isNight() {
        int h = hourOfDay();
        return h < 6 || h >= 18;
    }

    /** Real-world epoch millis for the current sim minute. */
    public long currentTimeMillis() {
        return startEpochMillis + elapsedMinutes * 60_000L;
    }

    /** Real-world epoch millis for a sim minute. */
    public long timeMillisForMinute(long minute) {
        return startEpochMillis + minute * 60_000L;
    }

    // ------------------------------------------------------------------- tick

    /** Advance the world by the given number of sim-minutes. Must be fast:
     *  a full day (1440 ticks x 10 people) is a few hundred thousand cheap
     *  operations. */
    public void advance(int minutes) {
        if (minutes < 0) throw new IllegalArgumentException("minutes must be >= 0");
        for (int i = 0; i < minutes; i++) tick();
        // v1.8.9 real time: keep the wall-clock anchor true. A direct
        // advance() (probe fast-forward) consumes wall time at 1x, so
        // the anchor moves with it and the next advanceToNow owes only
        // the wall time after this point. advanceToNow's own advance()
        // calls benefit the same way: the anchor advances by exactly
        // the settled minutes, so the sub-minute remainder stays owed
        // and nothing is lost or double-counted.
        if (minutes > 0) {
            speedAnchorWallMillis += (long) minutes * wallMsPerMinute();
            speedAnchorElapsedMinutes = elapsedMinutes;
        }
    }

    /** One sim-minute. */
    public void tick() {
        elapsedMinutes++;
        // Fire burns down while lit (a full fire lasts about a day and a half).
        if (island.fireLit) {
            // v1.5 H21: wind and rain make the fire eat its fuel faster.
            // v2.0: a fire left for the night is banked under ash and
            // burns at a fraction of its daytime rate.
            island.fireFuel -= 0.045 * Fire.burnMultiplier(this) * (Realism.isDeepNight(this) ? 0.4 : 1.0);
            // v1.5 H20: intensity drifts toward the fuel level — a starving
            // fire burns low, a well-fed fire burns hot.
            Fire.driftIntensity(this);
            if (island.fireFuel <= 0) {
                island.fireLit = false;
                island.fireFuel = 0;
                island.fireBurnedOutMinute = elapsedMinutes;
                island.fireIntensity = 0;
                log(elapsedMinutes, EventLog.FIRE, -1, Phrasing.pick(this,
                        "The fire has gone out. Starting over means starting from nothing.",
                        "The fire has gone out. Cold ashes, and the work of starting again.",
                        "The fire died while nobody was watching. It will have to be coaxed back from nothing.",
                        "No fire now — just cold ash where the flames were.",
                        "The fire is out. Starting it again means starting from scratch, like the first day."));
                for (Person p : people) {
                    if (p.alive) {
                        p.mind.hope = Mind.clamp(p.mind.hope - 4);
                        p.mind.morale = Mind.clamp(p.mind.morale - 4);
                    }
                }
            }
        }
        // Snapshot: childbirth can append a baby to `people` mid-tick.
        for (Person p : new ArrayList<>(people)) Agent.tickPerson(this, p);
        if (elapsedMinutes % 60 == 0) hourly();
        if (elapsedMinutes % DAY_MINUTES == 0) daily();
        // v1.8.4 randomness: each person's hourly + daily work runs at
        // a hash-derived minute of the hour / morning (see spreadMinute)
        // instead of batched at :00 / 09:00, so the log spreads through
        // the day the way real life does.
        dispatchSpreadWork();
        dispatchDaytimeSystems();
        dispatchDailyLogSystems();
    }
    // ------------------------------------------------- v1.8.4 randomness
    /** Salts separating the hourly and daily spread schedules. */
    private static final int SPREAD_HOURLY = 1;
    private static final int SPREAD_DAILY = 2;

    /**
     * v1.8.4 randomness (Pedro, 2026-11-28: everything must happen at
     * random times spread through the day, not in bursts): the minute
     * of the hour — or of the morning — when one person's hourly /
     * daily work runs. A pure function of (seed, day, person, salt):
     * a splitmix-style hash, so the schedule needs no persistence,
     * survives save/load identically, varies person to person and day
     * to day, and consumes no RNG — the world's fate is untouched by
     * the scheduling itself (only the order of existing draws moves,
     * as with any tick move). The hourly block still runs once an
     * hour and the daily block once a day, for every living person.
     */
    private static int spreadMinute(long seed, long day, int personId, int salt, int span) {
        long h = seed + 0x9E3779B97F4A7C15L;
        h ^= day * 0xC2B2AE3D27D4EB4FL;
        h ^= (long) personId * 0x165667B19E3779F9L;
        h ^= (long) salt * 0x27D4EB2F165667C5L;
        h ^= h >>> 33;
        h *= 0xFF51AFD7ED558CCDL;
        h ^= h >>> 33;
        h *= 0xC4CEB9FE1A85EC53L;
        h ^= h >>> 33;
        return (int) ((h >>> 16) % span);
    }

    /** Run each living person's hourly block at their spread minute of
     * the hour, and their daily block at their spread minute of the
     * morning (08:00-11:00 clock, i.e. minutes 0-179 of the sim day).
     * Called every tick; each check fires at most once per hour/day.
     */
    private void dispatchSpreadWork() {
        long day = elapsedMinutes / DAY_MINUTES;
        int minuteOfHour = (int) (elapsedMinutes % 60);
        long minuteOfDay = elapsedMinutes % DAY_MINUTES;
        // v1.8.12 W8: spread minutes are hash-derived per person, so
        // several people can land on the same minute of the hour and
        // their hourly blocks batch into one burst (measured: 9-10
        // person-voice lines in a single minute, bars 8 voice / 10
        // total). Resolve collisions deterministically — people take
        // their raw minute in id order, bumping to the next free
        // minute when it is taken. A pure function of (seed, day,
        // people): no RNG, no persistence, so the schedule survives
        // save/load identically and the world's fate is untouched
        // except for the order of existing draws. At most one person's
        // hourly block — and one daily block — runs in any minute.
        java.util.Set<Integer> takenHourly = new java.util.HashSet<>();
        java.util.Set<Integer> takenDaily = new java.util.HashSet<>();
        java.util.Map<Integer, Integer> hourMin = new java.util.HashMap<>();
        java.util.Map<Integer, Integer> dayMin = new java.util.HashMap<>();
        for (Person p : new ArrayList<>(people)) {
            if (!p.alive || p.ageYears == 0) continue;
            int h = spreadMinute(seed, day, p.id, SPREAD_HOURLY, 60);
            while (!takenHourly.add(h)) h = (h + 1) % 60;
            hourMin.put(p.id, h);
            int d = spreadMinute(seed, day, p.id, SPREAD_DAILY, 180);
            while (!takenDaily.add(d)) d = (d + 1) % 180;
            dayMin.put(p.id, d);
        }
        for (Person p : new ArrayList<>(people)) {
            if (!p.alive || p.ageYears == 0) continue;
            if (minuteOfHour == hourMin.get(p.id)) hourlyPerson(p);
            if (minuteOfDay == dayMin.get(p.id)) dailyPerson(p);
        }
    }

    /**
     * v1.8.4 randomness: one person's daily block — memory upkeep
     * (fade + personality drift) and inner growth (fears, desires,
     * regrets, habits). Moved out of daytimeDaily() so it runs at the
     * person's spread minute of the morning (08:00-11:00 clock)
     * instead of at 09:00 for everyone. Both halves are sleep-safe
     * at any morning minute: dailyMemoryUpkeep's drift lines gate on
     * awake (Personality.driftDaily, v1.8.1), and InnerGrowth's one
     * log line gates on awake (logChange, v1.7.3); the state changes
     * themselves already ran while the night watcher slept at 09:00.
     */
    private void dailyPerson(Person p) {
        if (!p.alive || p.ageYears == 0) return;
        p.mind.dailyMemoryUpkeep(this, p);
        InnerGrowth.daily(this, p);
        // v1.8.12 W6 (R2/R3/R13): nightly reflection into beliefs,
        // the stress integral's daily tick, and guilt decay.
        Beliefs.reflectNightly(this, p);
        Stress.dailyTick(this, p);
        MoralCost.dailyTick(this, p);
    }

    /**
     * v1.8.4 randomness: one person's hourly block — will drift,
     * stress/fear, morale, clothing, body systems, thoughts, small
     * moments, resurfacing, comfort, "gone quiet". Moved out of
     * hourly() so it runs at the person's spread minute of the hour
     * (see dispatchSpreadWork) instead of at :00 for everyone.
     */
    private void hourlyPerson(Person p) {
        if (!p.alive || p.ageYears == 0) return;
        Mind m = p.mind;
        Body b = p.body;
        double drift = 0;
        if (b.hunger < 30) drift -= 0.5;
        if (b.thirst < 30) drift -= 0.5;
        if (b.sleep < 30) drift -= 0.4;
        if (m.grief > 50) drift -= 0.5;
        if (m.homesickness > 70) drift -= 0.2;
        // v1.5 H10: chronic pain wears down the will to live.
        if (b.pain > 60) drift -= 0.2;
        // Comfort (fire, shelter, full bellies) sustains hope but does not
        // push will to live to the ceiling on its own.
        if (m.willToLive < 85) {
            // v1.8.12 W8 (W1 leftover, at-sea guard): a sailor cannot
            // feel the camp's fire or shelter — those comforts do not
            // sustain them at sea. Full bellies and morale are personal
            // and still count.
            if (!Escape.isAway(this, p.id)) {
                if (island.fireLit) drift += 0.05;
                if (island.hasShelter()) drift += 0.05;
            }
            if (b.hunger > 60 && b.thirst > 60) drift += 0.10;
            if (m.morale > 70) drift += 0.1;
        }
        m.willToLive = Mind.clamp(m.willToLive + drift);
        // Stress and fear ease when fed, watered and safe; grow otherwise.
        // v1.8.12 W7 (research R8): while Low Expectations holds after a
        // death, minor discomforts cost half the stress.
        if (b.hunger < 25 || b.thirst < 25) m.stress = Mind.clamp(m.stress + research7.brakedStress(this, 0.5));
        else if (m.stress > Realism.stressRest(this, p)) m.stress = Mind.clamp(m.stress - 0.3);
        // v2.0: stress and fear ease toward what the person's situation
        // warrants, not toward zero. Before, both sat at 0-1 for everyone,
        // 250 days into being stranded.
        double fearRest = Realism.fearRest(this, p);
        if (isNight() && !island.fireLit && !island.hasShelter()) m.fear = Mind.clamp(m.fear + 0.4 * (1 - Moon.fearEase(this)));
        else if (m.fear > fearRest) m.fear = Mind.clamp(m.fear - 0.2);
        else if (m.fear < fearRest - 1) m.fear = Mind.clamp(m.fear + 0.2);
        // v1.5 L8/L9: hope and morale drift with the days, and
        // homesickness can recover when a person puts down roots.
        Morale.hourly(this, p);
        Morale.homesicknessTick(this, p);
        // v1.5 A/B: coping styles (humor, prayer, anger, denial,
        // withdrawal) each carry a hard day differently.
        ValuesWiring.hourlyCoping(this, p);
        if (m.grief > 0) m.grief = Mind.clamp(m.grief - 0.05);
        // Mood follows the body and the mind.
        double moodTarget = 60 - m.stress * 0.3 - m.grief * 0.3 + (b.hunger - 50) * 0.1 + (m.hope - 50) * 0.2;
        m.mood = m.mood + (Mind.clamp(moodTarget) - m.mood) * 0.05;
        // v1.5 H4: clothes wear out, soil, and get rinsed by rain.
        Clothing.hourlyWear(this, p);
        // v1.5 body & care: hourly body systems — parts knit, organs
        // live their own lives, teeth decay, immunity drifts.
        PartHealing.passiveHeal(this, p);
        Organs.tick(this, p);
        Dental.tickHourly(this, p);
        ImmuneSystem.driftHourly(this, p);
        // A withdrawing person who is noticed and comforted recovers faster;
        // one who is not noticed keeps sliding (handled by drift above).
        Thoughts.maybeThink(this, p); // inner voice: key moments only
        // v1.6.2 aliveness: a small visible moment, a few words with
        // whoever they are with. Display only — no stat effects —
        // and it draws only on aliveRng, never the world RNG.
        Aliveness.tickHourly(this, p);
        // v1.4 personality/memory: a memory resurfaces — retold, and
        // felt again. Draws only on mindRng.
        p.mind.maybeResurface(this, p);
        // v1.8.12 W6 (R5): gossip — a rumour spreads from this person
        // to someone nearby, when they have something worth retelling.
        Gossip.maybeGossip(this, p);
        // v1.4 personality/memory: someone who remembers being helped
        // repays it. A withdrawing person who has not had a
        // memory-driven comfort in 6+ hours may be noticed because
        // a memory — not just a stat — moves the helper. There is
        // no extra chance gate here: the memory read IS the gate
        // (willHelp rolls against the memory-weighted score inside
        // memoryDrivenComfort), and the 6-hour cooldown is the brake.
        // Agent's ordinary comforts restore will fast, so a stingy
        // hourly coin flip would almost never get a window to fire in.
        // v1.6 customs: comfort attempts also trigger on grief and
        // mourning, not only on withdrawal — in comfortable runs
        // will almost never drops below 30, so the memory-driven
        // comfort measured 0 across 6 seeds x 180 days before this.
        if ((m.isWithdrawing() || m.grief > 40 || customs.isMourning(p))
                && elapsedMinutes - m.lastMemoryComfortMinute > 360
                // v1.7.3 sleep coherence: a sleeping person cannot be
                // sat with and comforted — the comfort waits until
                // they are awake (and the helper must be awake too —
                // see memoryDrivenComfort).
                && p.activity != Types.Activity.SLEEP) {
            memoryDrivenComfort(p);
        }
        // v1.7.3 sleep coherence: "has gone quiet" is a waking
        // observation — a sleeping person is not withdrawing, they
        // are asleep.
        // v1.8.12 W8 (uniqueness TIER 1): this fired ~1.2x/day per
        // withdrawing person through Maturity.var (plain pick, forever
        // gate) with only 3 variants — once all 3 were retired, pick
        // fell back to a retired base and FORCED repeats (43x/42x/41x
        // on seed 20261129). Now 9 variants through pickLogOrNull:
        // when all 9 were used within 7 days the line is skipped
        // (the withdrawal itself is the story; the camp does not need
        // to remark on it every day). A withdrawing person who is
        // remarked on again after a week gets a fresh variant.
        if (m.isWithdrawing() && p.activity != Types.Activity.SLEEP && rng.chance(0.05)) {
            logIfPresent(elapsedMinutes, EventLog.MIND, p.id,
                    Phrasing.pickLogOrNull(this, rng,
                            p.firstName + " has gone quiet. Nobody seems to have noticed yet.",
                            p.firstName + " has gone quiet. A few of the others are starting to worry.",
                            p.firstName + " has gone quiet — sits apart, says nothing, eats almost nothing.",
                            p.firstName + " has gone quiet, keeping to the edge of camp.",
                            p.firstName + " has gone quiet and barely answers when spoken to.",
                            p.firstName + " has gone quiet, as if the words have run out.",
                            p.firstName + " has gone quiet and takes meals alone, away from the others.",
                            p.firstName + " has gone quiet, and no one has coaxed a word out of " + Phrasing.obj(p) + " all day.",
                            p.firstName + " has gone quiet, watching the others without joining in."));
        }
        // v1.8.12 W7 (research R4/R15): dehydration stages, diarrhoea
        // water loss, misattribution — one person's hourly physiology.
        research7.tickHourlyPerson(this, p);
    }


    /** Hourly housekeeping: weather, spoilage, will to live, birth checks. */
    private void hourly() {
        // v1.5 I5: the weather systems move first — pressure, fronts and
        // regimes — so the weather for this hour already knows them.
        weather.tickHourly(this);
        updateWeather();
        // v1.5 I6/I1/I11/M1/I8: the sea, the tide, the salt trays, the
        // insects and the grave ground all move on the hour, after the
        // weather is set.
        ocean.tickHourly(this);
        tides.tickHourly(this);
        salt.tickHourly(this);
        insects.tickHourly(this);
        decomposition.tickHourly(this);
        // v1.5 X1/X2: the sun, UV, flares, and the night sky.
        Macro.tickHourly(this);
        // v1.5 H21/H23: heavy rain drags the fire down, a storm can kill
        // it outright, and a roaring fire in dry wind can spread.
        Fire.hourlyFire(this);
        // v1.5 water & disease: rain fills the collectors and feeds the
        // stream; waste, spoilage and pathogens all move on the hour.
        water.tickHourly(this);
        sanitation.tickHourly(this);
        spoilage.tickHourly(this);
        disease.tickHourly(this);
        // Spoiled food leaves the stores.
        island.foodStores.removeIf(f -> f.isSpoiled(elapsedMinutes));
        // v1.8.4 randomness: the per-person hourly block (will drift,
        // body systems, thoughts, small moments, resurfacing, comfort)
        // no longer runs here at :00 for everyone — it runs at each
        // person's spread minute of the hour (see hourlyPerson /
        // dispatchSpreadWork). Every waking-category line it can write
        // was already gated on the person being awake (v1.7.3), so a
        // block that lands while its person sleeps writes nothing
        // waking; HEALTH/DAILY lines (organs, teeth, immunity,
        // clothing) are observable while asleep and stay allowed, per
        // EventLog.isWakingCategory.
        // v1.5 L10: lying found out, theft, weapons, murder — once an
        // hour for the whole camp, not once per person.
        DarkDeeds.hourly(this);
        // Smoking: Rosa has a cigarette when stressed, while she has any.
        // Dusk: once per day, warm pairs may spend the night together
        // (checked once here, not per person — see Maturity.eveningCheck).
        // v2.0 Phase 2b: households that are together share their evening
        // meal at the same hour (log-only — see PairFormation).
        if (hourOfDay() == 18) {
            Maturity.eveningCheck(this);
            pairFormation.sharedMealEvening(this);
        }
        Person rosa = getPerson(4);
        // v1.7.3 sleep coherence: smoking is a waking act — Rosa does
        // not light up in her sleep, and the craving does not nag her
        // while she is asleep either.
        if (rosa != null && rosa.alive && rosa.activity != Types.Activity.SLEEP
                && rosa.cigarettes > 0 && rosa.mind.stress > 55 && rng.chance(0.3)) {
            rosa.cigarettes--;
            rosa.mind.stress = Mind.clamp(rosa.mind.stress - 12);
            // v1.4 integration: smoking (and running out) is the event
            // Rosa's "strong for home vs. the craving" conflict tracks.
            relationships.noteConflictEvent(this, rosa, "smoked");
            if (rosa.cigarettes == 0) {
                log(elapsedMinutes, EventLog.HEALTH, rosa.id, "Rosa has finished her last cigarette.");
                relationships.noteConflictEvent(this, rosa, "craving");
            }
        }
        // v1.4 integration: out of cigarettes and still stressed, the
        // craving keeps nagging (gated — it would otherwise fire hourly).
        if (rosa != null && rosa.alive && rosa.activity != Types.Activity.SLEEP
                && rosa.cigarettes == 0 && rosa.mind.stress > 55 && rng.chance(0.05)) {
            relationships.noteConflictEvent(this, rosa, "craving");
        }
        // Random small events: sunburn, blisters, a bad tooth, a cold.
        for (Person p : people) {
            if (!p.alive || p.ageYears == 0) continue;
            // v1.5 X1: sunburn is driven by the UV index now, not a dice
            // roll — see Macro.tickHourly (season + hour + cloud cover,
            // clothing protection, heat as extra thirst in strong sun).
            if (rng.chance(0.0003)) {
                p.body.addCondition(new BodyCondition(Types.ConditionType.BLISTER, BodyPart.FOOT_LEFT, 15, elapsedMinutes, "blister from walking barefoot"));
            }
            if (rng.chance(0.0002)) {
                BodyPart tooth = BodyPart.ALL.get(BodyPart.TOOTH_U_R_WISDOM.ordinal() + rng.nextInt(32));
                p.body.damagePart(tooth, 10);
                p.body.addCondition(new BodyCondition(Types.ConditionType.TOOTHACHE, tooth, 25, elapsedMinutes, "aching tooth"));
                log(elapsedMinutes, EventLog.HEALTH, p.id, Maturity.var(this,
                        p.firstName + " has a toothache.",
                        p.firstName + " has a toothache that throbs every time " + Phrasing.subj(p) + " chews.",
                        p.firstName + " has a toothache. \"It feels like someone's drilling into my jaw,\" " + Phrasing.subj(p) + " said."));
            }
            if (rng.chance(0.0003)) {
                p.body.addCondition(new BodyCondition(Types.ConditionType.ILLNESS, null, 20, elapsedMinutes, "a cold"));
                log(elapsedMinutes, EventLog.HEALTH, p.id, Maturity.var(this,
                        p.firstName + " has caught a cold.",
                        p.firstName + " has caught a cold — sneezing, sore throat, miserable.",
                        p.firstName + " is sniffling and coughing. A cold, of all things, out here."));
            }
        }
        // v1.4 consciousness — night cycle hook: dreams while they sleep,
        // and the day's moral weight when the food runs low. Both draw
        // only on dreamRng, never on the world RNG.
        for (Person p : people) {
            if (p.alive && p.ageYears > 0) Dream.maybeDream(this, p);
        }
        MoralChoice.maybeDecide(this);
        OutsideWorld.tickHourly(this); // v1.6 outside:
        slowSickness.tickHourly(this); // v1.6 slowsick:
        // v1.6 escape: the signal fire burns, ships pass, sightings crash, voyages resolve.
        Escape.tickHourly(this);
        Customs.hourly(this); // v1.6 customs: lent tools due, parents thinking of home
        // v1.6 smallworld: ant colonies bite at night (one roll, at 22:00).
        smallWorld.tickHourly(this);
        if (V17_G3_LIVELIHOOD) livelihood.tickHourly(this); // v1.7 livelihood: fired pots catch rain while it rains
        if (V17_G5_NIGHT_SENSES) nightSenses.tickHourly(this); // v1.7 night/senses: the watch, insomnia, night sounds, moonlight fishing
        // v1.8 hourly hooks (all guarded; every line they write must
        // obey the sleep rule — a waking-category line attributed to a
        // sleeping person is a build failure. Night phenomena are
        // camp-level (-1) lines or morning observations written from
        // the morning spread (dispatchDaytimeSystems).)
        if (V18_G2_SKY_TIME) skyTime.tickHourly(this);
        if (V18_G3_ARRIVALS) arrivals.tickHourly(this);
        if (V18_G4_ECOLOGY) ecology.tickHourly(this);
        if (V18_G5_MIND_DEPTHS) mindDepths.tickHourly(this);
        if (V18_G6_PLAY) play.tickHourly(this);
        // v1.7.3 sleep coherence: the per-person daily systems (inner
        // change, personality drift, customs, faith/art) used to run in
        // daily() at midnight — when everyone is asleep — so their MIND
        // and SOCIAL lines were stamped on sleeping people. They run in
        // the morning spread instead (see dispatchDaytimeSystems), when
        // the camp is awake. The world systems (seasons, wildlife,
        // resources, aging) stay at midnight in daily(); only the lines
        // a person could say, think or do move to the morning.
    }

    // ------------------------------------------------- v1.8.4 randomness (daytime systems)
    /** Salt for the daytime-system spread schedule. */
    private static final int SPREAD_DAYTIME = 3;

    /**
     * v1.8.4 randomness: the daytime systems no longer all run at
     * 09:00 — each runs at its own spread minute of the morning, in
     * the same order they used to run (Customs first, love/grief/power
     * last). System i owns the 13-minute slot [i*13, i*13+12] of the
     * morning (08:00-10:48 clock) and jitters inside it by day, so
     * slots never overlap and the order never changes. The systems
     * themselves are unchanged — only when they run moves. Called
     * every tick from tick(); each system fires once a day.
     */
    private void dispatchDaytimeSystems() {
        long day = elapsedMinutes / DAY_MINUTES;
        long minuteOfDay = elapsedMinutes % DAY_MINUTES;
        if (minuteOfDay == daytimeSlot(day, 0)) { Customs.daily(this); Outpost.daily(this); }
        if (minuteOfDay == daytimeSlot(day, 1)) Escape.maybeLogPendingRaftSummaries(this);
        if (minuteOfDay == daytimeSlot(day, 2) && V17_G2_FAITH_ART) faithArt.tickDaily(this);
        if (minuteOfDay == daytimeSlot(day, 3) && V17_G7_BEYOND_ISLAND) beyondIsland.tickDaily(this);
        if (minuteOfDay == daytimeSlot(day, 4) && V17_G1_ENDS_OF_LIFE) endsOfLife.tickDaily(this);
        if (minuteOfDay == daytimeSlot(day, 5) && V18_G1_CIVILIZATION) civilization.tickDaily(this);
        if (minuteOfDay == daytimeSlot(day, 6) && V18_G2_SKY_TIME) skyTime.tickDaily(this);
        if (minuteOfDay == daytimeSlot(day, 7) && V18_G3_ARRIVALS) arrivals.tickDaily(this);
        if (minuteOfDay == daytimeSlot(day, 8) && V18_G4_ECOLOGY) ecology.tickDaily(this);
        if (minuteOfDay == daytimeSlot(day, 9) && V18_G5_MIND_DEPTHS) mindDepths.tickDaily(this);
        if (minuteOfDay == daytimeSlot(day, 10) && V18_G6_PLAY) play.tickDaily(this);
        if (minuteOfDay == daytimeSlot(day, 11) && V18_G7_GREAT_WORKS) greatWorks.tickDaily(this);
        if (minuteOfDay == daytimeSlot(day, 12) && V17_G6_LOVE_GRIEF_POWER) loveGriefPower.tickDaily(this);
        if (minuteOfDay == daytimeSlot(day, 14) && V19_G1_SACRED) sacredObjects.tickDaily(this);
        if (minuteOfDay == daytimeSlot(day, 15) && V19_G2_NEW_PEOPLE) newPeople.tickDaily(this);
        if (minuteOfDay == daytimeSlot(day, 16) && V19_G3_WAR_SHADOW) warShadow.tickDaily(this);
        if (minuteOfDay == daytimeSlot(day, 17) && V19_G4_SEA_SKY) seaSky.tickDaily(this);
        if (minuteOfDay == daytimeSlot(day, 18) && V19_G5_INVISIBLE) invisibleWorld.tickDaily(this);
        if (minuteOfDay == daytimeSlot(day, 19) && V19_G6_ARCHIVE) archive.tickDaily(this);
        if (minuteOfDay == daytimeSlot(day, 20) && V19_G7_WORLD_ON) worldMovingOn.tickDaily(this);
        if (minuteOfDay == daytimeSlot(day, 23) && VLONG_L3_TREATMENT) treatment.tickDaily(this);
        if (minuteOfDay == daytimeSlot(day, 24) && VLONG_L4_PAIRS) pairFormation.tickDaily(this);
        if (minuteOfDay == daytimeSlot(day, 24)) IllnessToll.tickDaily(this);
        if (minuteOfDay == daytimeSlot(day, 24)) Realism.tickDaily(this);
        if (minuteOfDay() == 19 * 60 + 10) Realism.eveningGathering(this);
        if (minuteOfDay == daytimeSlot(day, 21) && VLONG_L1_PRESERVE) foodPreserving.tickDaily(this);
        if (minuteOfDay == daytimeSlot(day, 22) && VLONG_L2_FIREKEEP) fireKeeping.tickDaily(this);
        // v1.8.12 W8: the morning supplies count runs in its own
        // late-morning slot (minutes 169-181 of the day), not inside
        // Customs.daily — its stash-discovery + accusation lines used
        // to land in the same minute as the council's lines (up to 6
        // Customs lines in one minute, plus hourly collisions).
        if (minuteOfDay == daytimeSlot(day, 13)) Customs.countSuppliesDaily(this);
    }

    /** Morning slot of daytime system i (0..12): its 13-minute block
     *  plus a per-day jitter inside the block. Order-preserving by
     *  construction — slot i always precedes slot i+1. */
    private int daytimeSlot(long day, int index) {
        return index * 13 + spreadMinute(seed, day, index, SPREAD_DAYTIME, 13);
    }

    // ------------------------------------------------- v1.8.4 randomness (daily log systems)
    /** Salt for the daily-log-system spread schedule. */
    private static final int SPREAD_DAILYLOG = 4;

    /**
     * v1.8.4 randomness: the logging half of daily() no longer all
     * fires at 08:00 — each system runs at its own spread minute of
     * the first hour, in the same order they used to run (mourning
     * first, night senses last). System i owns the 4-minute slot
     * [i*4, i*4+3] of the first hour (08:00-08:55 clock) and jitters
     * inside it by day, so slots never overlap and the order never
     * changes. The silent world systems and the day-summary line stay
     * at 08:00 in daily(). Called every tick from tick(); each system
     * fires once a day.
     */
    private void dispatchDailyLogSystems() {
        long day = elapsedMinutes / DAY_MINUTES;
        long minuteOfDay = elapsedMinutes % DAY_MINUTES;
        if (minuteOfDay == dailyLogSlot(day, 0)) Maturity.mourn(this);
        if (minuteOfDay == dailyLogSlot(day, 1)) Skills.dailyDecay(this);
        if (minuteOfDay == dailyLogSlot(day, 2)) FactionLife.daily(this);
        if (minuteOfDay == dailyLogSlot(day, 3)) Planning.daily(this);
        if (minuteOfDay == dailyLogSlot(day, 4)) DarkDeeds.daily(this);
        if (minuteOfDay == dailyLogSlot(day, 5)) knowledge.tickDaily(this);
        if (minuteOfDay == dailyLogSlot(day, 6)) OutsideWorld.tickDaily(this);
        if (minuteOfDay == dailyLogSlot(day, 7)) slowSickness.tickDaily(this);
        if (minuteOfDay == dailyLogSlot(day, 8)) Escape.tickDaily(this);
        if (minuteOfDay == dailyLogSlot(day, 9)) Generations.daily(this);
        if (minuteOfDay == dailyLogSlot(day, 10)) smallWorld.tickDaily(this);
        if (minuteOfDay == dailyLogSlot(day, 11) && V17_G3_LIVELIHOOD) livelihood.tickDaily(this);
        if (minuteOfDay == dailyLogSlot(day, 12) && V17_G4_ISLAND_PAST) islandPast.tickDaily(this);
        if (minuteOfDay == dailyLogSlot(day, 13) && V17_G5_NIGHT_SENSES) nightSenses.tickDaily(this);
    }

    /** First-hour slot of daily log system i (0..13): its 4-minute
     *  block plus a per-day jitter inside the block. Order-preserving
     *  by construction — slot i always precedes slot i+1. */
    private int dailyLogSlot(long day, int index) {
        return index * 4 + spreadMinute(seed, day, index, SPREAD_DAILYLOG, 4);
    }

    // ------------------------------------------------- v1.4 personality/memory

    /**
     * A withdrawing person is sat with because someone remembers. The
     * helper is the nearby person most inclined to help — and that
     * inclination is READ from their memories (see
     * {@link Mind#helpScore(Person, int)}): gratitude for a kindness
     * received lifts it, resentment from a betrayal drags it down.
     * Both of them remember the moment afterwards: the helped one most
     * of all, so a kindness can be repaid again later. Draws only on
     * mindRng, never on the world RNG.
     */
    private void memoryDrivenComfort(Person struggling) {
        Person best = null;
        double bestScore = 0;
        for (Person q : people) {
            if (!q.alive || q.id == struggling.id || Realism.small(q)) continue;
            // v1.7.3 sleep coherence: the helper must be awake — a
            // sleeping person cannot sit with anyone.
            if (q.activity == Types.Activity.SLEEP) continue;
            if (q.location != struggling.location) continue;
            // v1.5 C: willRefuse actually gates refusals — someone whose
            // remembered resentment has sunk their help score below the
            // floor does not get picked as the helper at all.
            if (q.mind.willRefuse(q, struggling, this)) continue;
            double s = q.mind.helpScore(q, struggling.id);
            if (s > bestScore) { bestScore = s; best = q; }
        }
        if (best == null) return;
        if (!best.mind.willHelp(best, struggling, this)) return; // the memory read decides
        long now = elapsedMinutes;
        struggling.mind.willToLive = Mind.clamp(struggling.mind.willToLive + 3);
        struggling.mind.grief = Mind.clamp(struggling.mind.grief - 5);
        struggling.mind.hope = Mind.clamp(struggling.mind.hope + 3);
        struggling.mind.mood = Mind.clamp(struggling.mind.mood + 3);
        struggling.mind.lastComfortedMinute = now;
        struggling.mind.lastMemoryComfortMinute = now;
        best.changeAffinity(struggling.id, 3);
        struggling.changeAffinity(best.id, 4);
        struggling.changeTrust(best.id, 4);
        struggling.mind.rememberEvent(
                best.firstName + " sat with me when I had gone quiet.",
                Memory.KINDNESS_RECEIVED, 55, now, best.id);
        best.mind.rememberEvent(
                "I sat with " + struggling.firstName + " when " + Phrasing.subj(struggling) + " had gone quiet.",
                Memory.KINDNESS_GIVEN, 30, now, struggling.id);
        // v1.4 integration: the store's pair texture moves with the
        // comfort too (and the comforted/comforted-someone conflict
        // events fire) — the memories above are not the only record.
        relationships.noteComfort(this, best, struggling);
        memoryComforts++;
        // v1.6 customs: count the comforts the widened trigger adds
        // (grief / mourning, not withdrawal) separately, so the probe
        // can tell the new trigger apart from the old one.
        if (!struggling.mind.isWithdrawing()) customs.griefComforts++;
        log(now, EventLog.SOCIAL, best.id, best.firstName + " sat with " + struggling.firstName
                + " for a long time. " + struggling.firstName + " seemed a little steadier after.");
    }

    /** Daily housekeeping: seasons, wildlife, resources, structures, factions. */
    private void daily() {
        // v1.5 L4: fold entries older than the recent window into the
        // archive before the day's own line is written, so the log stays
        // bounded however long the run goes. Deterministic — no RNG —
        // so it cannot disturb the world's fate.
        log.compactOld(elapsedMinutes - (long) EventLog.RECENT_DAYS * DAY_MINUTES);
        island.seasonDay = (island.seasonDay + 1) % 365;
        // v1.5 I9: wildlife is a structured population now — births in
        // season, extinction when the breeding pair is gone. This
        // REPLACES the old unconditional regrowWildlife (+0.5/day even
        // at zero, so extinction was impossible).
        wildlifePopulations.tickDaily(this);
        // v1.5 M1: insect populations regrow per place.
        insects.tickDaily(this);
        // v1.5 M3/L2: fruit grows on countable trees and firewood comes
        // from a forest that can be used up. This REPLACES the old
        // scalar fruit regrow (+10/day) and the uncapped firewood
        // regrow (+1.0/day, infinite wood).
        forest.tickDaily(this);
        // v1.5 M4/L2: soil — compost works in, rested soil recovers.
        soil.tickDaily(this);
        // v1.5 I3/I7/I8/I2/L3: the season turns, the coast erodes,
        // graves settle, the moon turns, the climate drifts.
        seasons.tickDaily(this);
        erosion.tickDaily(this);
        decomposition.tickDaily(this);
        moon.tickDaily(this);
        climate.tickDaily(this);
        island.addResource(Types.Resource.SHELLFISH,
                // v1.8.12 W7 (research R11): shellfish regrow half as
                // fast once the beds are picked down below 25 in store
                // (depensation — recovery itself slows at low density).
                Research7.shellfishDailyRegrowth(this));
        // Fish stocks recover in the shallows.
        double fish = island.resource(Types.Resource.FISH);
        island.resources[Types.Resource.FISH.ordinal()] = Math.min(800, fish + 40); // v2.0 realism: was +16 to 400 — eight fish a day for the whole island
        // Structures degrade, faster in storms.
        // v2.0 Phase 2c: a thatched roof keeps the rain off — see
        // Livelihood.shelterDecay (half decay while it rains/storms).
        for (Structure s : island.structures) {
            s.condition = Body.clamp(s.condition - Livelihood.shelterDecay(this, s), 0, 100);
        }
        island.structures.removeIf(s -> s.condition <= 0);
        // v1.5 I4/H5: the stream, the water table and the static resources
        // replenish; waste breaks down.
        water.tickDaily(this);
        sanitation.tickDaily(this);
        // v1.5 life-cycle: aging + birthdays (H1, also ages island-born
        // children past year one), development stages and milestones
        // (H2), fertility cycles and pregnancy progression (H3), and
        // calendar anniversaries (L1). Each system owns its own file;
        // these four calls are the only hooks.
        Aging.daily(this);
        Development.daily(this);
        Fertility.daily(this);
        Calendar.daily(this);
        // v1.5 X3/X4/X5/X6: quakes, tsunamis, climate years, the volcano.
        Macro.tickDaily(this);
        // Daily summary line.
        int alive = aliveCount();
        // v1.6 escape: the departed are gone from the island, not dead —
        // say so, or "X of Y alive" would quietly miscount them.
        int departed = departedCount();
        log(elapsedMinutes, EventLog.DAILY, -1,
                "Day " + (dayNumber() + 1) + " (" + Calendar.formatDate(this) + "). " + alive + " of " + people.size() + " alive. "
                + (departed > 0 ? departed + " sailed away, fate unknown. " : "")
                + (island.fireLit ? "The cooking fire is lit. " : "No cooking fire. ")
                + Escape.signalSummary(this) + " "
                + ((int) island.totalMeals(elapsedMinutes) == 1 ? "1 meal" : (int) island.totalMeals(elapsedMinutes) + " meals") + " in store, "
                + Units.gallonsWhole(island.storedWaterLitres(elapsedMinutes)) + " of water stored.");
        // v1.8.4 randomness: the logging half of the daily run
        // (mourning, skill decay, factions, planning, dark deeds,
        // knowledge, outside world, slow sickness, escape, generations,
        // small world, livelihood, island past, night senses) no longer
        // all fires at 08:00 — each runs at its own spread minute of
        // the first hour (see dispatchDailyLogSystems), in this same
        // order. The silent world systems above and the day-summary
        // line stay at 08:00.
        // v1.7.3 sleep coherence: the per-person daily systems moved
        // to the morning spread (dispatchDaytimeSystems) — memory upkeep,
        // inner growth, customs and faith/art run while the camp is
        // awake, not at midnight while everyone sleeps.
        evaluateFactions();
        // v1.8.12 W6 (R5/R9/R10): itemised entries expire, the routine
        // is measured and the shared purpose chosen or lost, and
        // anniversaries / invented rituals run.
        relationships.pruneItems(this);
        routine.tickDaily(this);
        rituals.tickDaily(this);
        // v1.5 L5/H19/L10: factions recruit, merge, split and carry
        // tensions; the camp plans for the lean season; an unsolved
        // killing may surface.
        // v1.7.3: customs and faith/art moved to the morning spread
        // — see dispatchDaytimeSystems().
        // v1.7: ends of life, faith/art, making a living, the island's
        // past, night/sleep/senses, love/grief/power. The world beyond
        // (G7) moved to the morning spread in v1.7.5 — see dispatchDaytimeSystems. Ends of
        // life (G1) moved to the morning spread in v1.7.6 — see dispatchDaytimeSystems.
        // Love/grief/power moved to the morning spread in v1.8.2: its
        // scapegoating line landed on a sleeping target at midnight
        // (ProbeSleepCoherence, v1.8.2 G5 suite) — courtships, speeches,
        // blame and justice are daytime social content.
        // v1.8.12 W7 (research R7/R8/R11/R14/R15): director, stock
        // notices, storylets, routine summary — at most one new line a
        // day, just before the day's record is taken.
        research7.tickDaily(this);
        // v1.8.11 chunk L: record the day that just ended (read-only —
        // see recordDaily). Last, so the snapshot reflects the day's
        // final state after every daily system above has run.
        recordDaily();
    }

    /**
     * v1.8.11 chunk L — append one {@link DailyRecord} for the day
     * that just ended. READ-ONLY: reads state only, touches no RNG,
     * changes no sim decision, balance, or content, and writes no log
     * lines. Called once per day from {@link #daily()}, which fires
     * when {@code elapsedMinutes} reaches a multiple of
     * {@link #DAY_MINUTES} — so at this point the day that ended is
     * {@code dayNumber() - 1} (0-based) and its minutes are
     * {@code [day * DAY_MINUTES, (day + 1) * DAY_MINUTES)}.
     *
     * <p>Counts come from the cheapest correct sources already in the
     * sim, with no new counters anywhere: deaths / discoveries are
     * counted from this day's {@link EventLog} entries (both are
     * permanent-record categories, so they are still full-text in the
     * log); structures built are counted from
     * {@link Structure#builtMinute} on the structures still standing.
     * A structure built and destroyed within the same day is missed
     * by that count (it degrades from 100 condition and is removed by
     * daily() before this runs) — negligible, and documented here
     * rather than papered over with a counter.
     *
     * <p>Per-person rows: one {@link DailyRecord.PersonDay} per person
     * alive-or-departed at day end, plus anyone who died today (their
     * last row — {@code deathMinute} inside the day). People dead
     * before today get no further rows.
     */
    private void recordDaily() {
        int day = dayNumber() - 1;
        if (day < 0) return;
        long dayStart = (long) day * DAY_MINUTES;
        long dayEnd = dayStart + DAY_MINUTES;
        int deaths = 0;
        int discoveries = 0;
        for (EventLog.Entry e : log.entries()) {
            if (e.minute < dayStart || e.minute >= dayEnd) continue;
            if (EventLog.DEATH.equals(e.category)) deaths++;
            else if (EventLog.DISCOVERY.equals(e.category)) discoveries++;
        }
        int structuresBuilt = 0;
        for (Structure s : island.structures) {
            if (s.builtMinute >= dayStart && s.builtMinute < dayEnd) structuresBuilt++;
        }
        int population = aliveCount();
        double healthSum = 0;
        double moraleSum = 0;
        List<DailyRecord.PersonDay> rows = new ArrayList<>();
        for (Person p : people) {
            boolean diedToday = !p.alive && !p.departed
                    && p.deathMinute >= dayStart && p.deathMinute < dayEnd;
            if (p.alive) {
                healthSum += p.body.overallHealth();
                moraleSum += p.mind.morale;
            }
            if (p.alive || p.departed || diedToday) rows.add(DailyRecord.PersonDay.of(p));
        }
        double avgHealth = population > 0 ? healthSum / population : 0;
        double avgMorale = population > 0 ? moraleSum / population : 0;
        dailyRecords.add(new DailyRecord(day, population, avgHealth,
                island.totalMeals(elapsedMinutes), island.storedWaterLitres(elapsedMinutes),
                avgMorale, deaths, discoveries, structuresBuilt, rows));
        trimDailyPersonRows(dailyRecords, day);
    }

    /**
     * v1.8.11 chunk L — enforce the per-person cap: keep
     * {@link DailyRecord.PersonDay} rows for the most recent 365 days
     * only. Rows for day {@code <= currentDay - 365} are replaced by
     * copies without people; island-level fields are kept forever.
     * Records are in ascending day order, so the scan stops at the
     * first row still inside the window. Static and package-visible so
     * the probe can check the cap directly without a 400-day run.
     */
    static void trimDailyPersonRows(List<DailyRecord> records, int currentDay) {
        int cutoff = currentDay - 365;
        for (int i = 0; i < records.size(); i++) {
            DailyRecord r = records.get(i);
            if (r.day > cutoff) break;
            if (!r.people.isEmpty()) records.set(i, r.withoutPeople());
        }
    }

    /** Hourly weather: diurnal temperature curve, rain, occasional storms. */
    private void updateWeather() {
        int h = hourOfDay();
        double seasonal = Math.sin(2 * Math.PI * island.seasonDay / 365.0);
        // v1.5 X5: the climate year and the current spell move the
        // baseline — a wet year rains more and runs cooler, a dry year
        // rains less and runs hotter.
        // v1.5 I3/L3: the season and the slow decades drift move it too.
        double base = 27 + 3 * seasonal + Macro.tempDelta(this)
                + Seasons.tempOffset(this) + Climate.tempOffset(this);
        double diurnal = 4.5 * Math.sin(2 * Math.PI * (h - 9) / 24.0);
        double target = base + diurnal + rng.nextGaussian() * 0.8;
        island.tempC = island.tempC + (target - island.tempC) * 0.25;
        // Rain: more likely at night and in the wet season.
        // v1.5 I3/I5/L3: the season, the weather regime and the decades
        // drift scale the rain chance alongside Macro's year/spell —
        // capped, so a wet regime in the wet season of a wet year is a
        // monsoon, not rain every single hour.
        double rainChance = (0.10 + (seasonal > 0 ? 0.08 : 0) + (isNight() ? 0.05 : 0))
                * Macro.rainMultiplier(this)
                * Seasons.rainMultiplier(this) * weather.rainMultiplier() * Climate.rainMultiplier(this)
                // v1.8.4 G2 SkyTime: a wet/dry climate epoch moves the
                // rain chance by up to +/-15% (1.0 when the epoch is
                // normal or the group is off, so this is a no-op until
                // the flag above is on and an epoch is running).
                * SkyTime.rainMultiplier(this);
        // v1.8.12 W7 (research R7): the director schedules CONDITIONS
        // only — its mode scales the rain chance (quiet 0.7×, random
        // 1.3×, steady 1.0×). Never a named fate.
        rainChance *= research7.weatherPressure();
        rainChance = Math.min(0.45, rainChance);
        if (island.storm) rainChance = 0.9;
        if (rng.chance(rainChance)) {
            // v1.5 I5: ordinary rain is mostly light — a uniform
            // 0.5-6 mm/h put rain over the 2 mm/h gathering penalty
            // most of the day in a wet regime, and a camp that cannot
            // gather in the wet season starves with fruit on the
            // trees. Storms (8-25) stay heavy, as they should.
            // v1.5 integration: storm rain scales with the Macro year
            // regime (wet year storms are wetter, dry year storms are
            // lighter) — without it, storm millimetres swamp the regime
            // signal entirely and a wet year totals the same rain as a
            // dry one (ProbeV15Macro X5 failed: 3773 vs 3752 mm).
            island.rainMmPerHour = island.storm
                    ? rng.range(8, 25) * Body.clamp(Macro.rainMultiplier(this), 0.5, 1.6)
                    : rng.range(0.5, 3.5);
        } else {
            // v1.5 I5: rain clears in a couple of hours once the sky
            // dries — a downpour should not pin the island under
            // >2 mm/h for half a day after it has stopped raining.
            island.rainMmPerHour = Math.max(0, island.rainMmPerHour - 2);
        }
        island.humidity = Body.clamp(65 + island.rainMmPerHour * 3 + rng.range(-3, 3), 40, 100);
        island.windKmh = Body.clamp(island.windKmh + rng.nextGaussian() * 2, 2, island.storm ? 90 : 40);
        // Storms arrive and pass.
        // v1.5 I3/I5: storms are rarer in the dry season, common in the
        // storm season, and a wet/stormy regime brings them on.
        if (!island.storm && rng.chance(0.004 * Seasons.stormMultiplier(this) * weather.stormMultiplier())) {
            island.storm = true;
            log(elapsedMinutes, EventLog.WEATHER, -1, Phrasing.pick(this,
                    "A storm is coming in off the sea. The wind is picking up.",
                    "Dark clouds are piling up out at sea, and the wind is turning.",
                    "The sky has gone grey to the west. A storm is on its way in.",
                    "The wind is rising and the palms are bending. A storm is coming."));
        } else if (island.storm && rng.chance(0.10)) {
            island.storm = false;
            island.rainMmPerHour = 0;
            log(elapsedMinutes, EventLog.WEATHER, -1, Phrasing.pick(this,
                    "The storm has passed. The island is quiet again.",
                    "The storm has moved on. The island is dripping and quiet.",
                    "Blue sky again, after the storm. The island steams in the sun.",
                    "The wind has dropped and the sea is settling. The storm is over."));
        }
    }

    // ------------------------------------------------------------ factions

    /** Daily: groups of 3+ with strong mutual affinity become a faction. */
    private void evaluateFactions() {
        List<Person> alive = alivePeople();
        // Union-find over mutual affinity >= 30.
        Map<Integer, Integer> parent = new HashMap<>();
        for (Person p : alive) parent.put(p.id, p.id);
        for (Person a : alive) {
            for (Person b : alive) {
                if (a.id < b.id && a.affinityTo(b.id) >= 30 && b.affinityTo(a.id) >= 30) {
                    union(parent, a.id, b.id);
                }
            }
        }
        Map<Integer, List<Person>> groups = new HashMap<>();
        for (Person p : alive) {
            int root = find(parent, p.id);
            groups.computeIfAbsent(root, k -> new ArrayList<>()).add(p);
        }
        Set<Integer> inFaction = new HashSet<>();
        for (Faction f : factions) {
            if (f.active) inFaction.addAll(f.memberIds);
        }
        for (List<Person> g : groups.values()) {
            if (g.size() < 3) continue;
            boolean already = false;
            for (int id : gIds(g)) if (inFaction.contains(id)) { already = true; break; }
            if (already) continue;
            String name = nextFactionName();
            Faction f = new Faction(nextFactionId++, name, elapsedMinutes);
            for (Person p : g) f.memberIds.add(p.id);
            f.beliefs.add("stick together");
            f.beliefs.add("keep the fire lit");
            factions.add(f);
            String names = joinNames(g);
            log(elapsedMinutes, EventLog.FACTION, -1,
                    names + " have started spending all their time together. The others have started calling them " + name + ".");
            for (Person p : g) p.mind.remember("When " + name + " formed.");
        }
        // Breaks: a member whose affinity to every other member has collapsed leaves.
        for (Faction f : factions) {
            if (!f.active) continue;
            List<Integer> leaving = new ArrayList<>();
            for (int id : new ArrayList<>(f.memberIds)) {
                Person p = getPerson(id);
                if (p == null || !p.alive) { leaving.add(id); continue; }
                boolean connected = false;
                for (int otherId : f.memberIds) {
                    if (otherId == id) continue;
                    Person q = getPerson(otherId);
                    if (q != null && q.alive && p.affinityTo(otherId) > 0) { connected = true; break; }
                }
                if (!connected) leaving.add(id);
            }
            for (int id : leaving) {
                f.memberIds.remove(Integer.valueOf(id));
                Person p = getPerson(id);
                if (p != null && p.alive) {
                    log(elapsedMinutes, EventLog.FACTION, id,
                            p.firstName + " has drifted away from " + f.name + ".");
                }
            }
            if (f.memberIds.size() < 3) {
                f.active = false;
                log(elapsedMinutes, EventLog.FACTION, -1, f.name + " has fallen apart.");
            }
        }
    }

    private List<Integer> gIds(List<Person> g) {
        List<Integer> out = new ArrayList<>();
        for (Person p : g) out.add(p.id);
        return out;
    }

    private String nextFactionName() {
        Set<String> used = new HashSet<>();
        for (Faction f : factions) used.add(f.name);
        for (String n : FACTION_NAMES) if (!used.contains(n)) return n;
        return "The Group " + nextFactionId;
    }

    private String joinNames(List<Person> g) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < g.size(); i++) {
            if (i > 0) sb.append(i == g.size() - 1 ? " and " : ", ");
            sb.append(g.get(i).firstName);
        }
        return sb.toString();
    }

    private int find(Map<Integer, Integer> parent, int x) {
        int p = parent.get(x);
        if (p == x) return x;
        int root = find(parent, p);
        parent.put(x, root);
        return root;
    }

    private void union(Map<Integer, Integer> parent, int a, int b) {
        int ra = find(parent, a);
        int rb = find(parent, b);
        if (ra != rb) parent.put(ra, rb);
    }

    // -------------------------------------------------------------- childbirth

    /** Called when a pregnant person's due minute arrives. */
    public void beginBirth(Person mother) {
        mother.activity = Types.Activity.GIVE_BIRTH;
        mother.activityMinutesLeft = 360; // labour takes hours
        mother.activityElapsed = 0;
        mother.activityDetail = "is in labour.";
        log(elapsedMinutes, EventLog.BIRTH, mother.id, mother.firstName + " has gone into labour.");
    }

    /** Resolved by the tick loop when the GIVE_BIRTH activity ends. */
    void resolveBirth(Person mother) {
        long now = elapsedMinutes;
        mother.pregnant = false;
        mother.activity = Types.Activity.IDLE;
        // Complications are more likely when she is weak, hungry or alone.
        // v2.0 realism pass (Pedro 2026-12-09): about 1.5% of births before modern medicine (was 5% base, up to 15%).
        double risk = 0.015;
        if (mother.body.overallHealth() < 60) risk += 0.02;
        if (mother.body.hunger < 30) risk += 0.01;
        Person helper = findBestHealer(mother);
        if (helper != null) risk -= 0.004;
        // v1.9.1 L3: an assigned birth attendant's lore cuts the risk
        // further (0.04 at lore 40+, 0.02 below, 0 with none assigned).
        if (VLONG_L3_TREATMENT) risk -= 0.15 * treatment.birthRiskReduction(this, mother);
        boolean motherDies = rng.chance(Math.max(0.005, risk));
        boolean babySurvives = rng.chance(0.88);
        if (!babySurvives) {
            log(now, EventLog.BIRTH, mother.id,
                    mother.firstName + "'s baby was born, but did not survive. The group buried the baby quietly.");
            mother.mind.grief = Mind.clamp(mother.mind.grief + 60);
            mother.mind.willToLive = Mind.clamp(mother.mind.willToLive - 25);
            // v1.5 H14: a stillbirth is grieved as a condition too — most
            // of all by the mother.
            InjuryEvents.addGrief(this, mother, 50);
            for (Person p : people) {
                if (p.alive && p.id != mother.id) {
                    p.mind.grief = Mind.clamp(p.mind.grief + 15);
                    p.mind.remember("The day Hannah's baby did not survive.");
                    InjuryEvents.addGrief(this, p, 20);
                }
            }
        } else {
            boolean girl = rng.chance(0.5);
            String name = babyName(girl);
            // v2.0: a child takes after its parents, loosely. (Every island-born child used to start as
            // the same person: 50 on every trait.)
            Person dad = mother.conceptionFatherId >= 0 ? getPerson(mother.conceptionFatherId) : null;
            Mind mm = mother.mind, fm = dad != null ? dad.mind : mother.mind;
            Person baby = new Person(nextPersonId++, name, mother.lastName, 0, girl,
                    "born on the island", "Born " + name + " on day " + (dayNumber() + 1) + ".",
                    new Mind(inherit(mm.openness, fm.openness), inherit(mm.conscientiousness, fm.conscientiousness),
                            inherit(mm.extraversion, fm.extraversion), inherit(mm.agreeableness, fm.agreeableness),
                            inherit(mm.neuroticism, fm.neuroticism)));
            baby.motherId = mother.id;
            baby.ageDays = 0;
            baby.body.hunger = 70;
            baby.body.thirst = 70;
            baby.body.sleep = 80;
            // v1.5 H9: a newborn's immune system is untested.
            baby.body.immuneStrength = 50;
            people.add(baby);
            mother.babyId = baby.id;
            log(now, EventLog.BIRTH, mother.id,
                    mother.firstName + " gave birth to a baby " + (girl ? "girl" : "boy") + ", " + name + ".");
            for (Person p : people) {
                if (p.alive) {
                    p.mind.hope = Mind.clamp(p.mind.hope + 8);
                    p.mind.remember("The day " + name + " was born on the island.");
                }
            }
        }
        if (motherDies) {
            mother.body.addCondition(new BodyCondition(Types.ConditionType.CHILDBIRTH, null, 100, now,
                    "complications in childbirth"));
            die(mother, Types.DeathCause.CHILDBIRTH,
                    "died in childbirth. The group did everything they knew how to do");
        } else {
            mother.body.damagePart(BodyPart.PELVIS, 20);
            mother.body.damagePart(BodyPart.ABDOMEN, 15);
            mother.body.energy = 20;
            mother.body.sleep = 20;
            log(now, EventLog.BIRTH, mother.id, mother.firstName + " survived the birth, exhausted and sore.");
        }
        // v1.8.13 W2 (M6): a deferred exile lands now — the sentence
        // was passed while she was pregnant and waited for the birth.
        // (If she died in childbirth, mother.alive is false and there
        // is nothing to exile; the deferral is dropped with her.)
        if (mother.alive) {
            String deferred = customs.takeDeferredExile(mother.id);
            if (deferred != null) Customs.exile(this, mother, deferred);
        }
    }

    private Person findBestHealer(Person exclude) {
        Person best = null;
        double bestSkill = 0;
        for (Person p : people) {
            if (!p.alive || p.id == exclude.id) continue;
            if (p.skill(Types.Skill.HEALING) > bestSkill) {
                bestSkill = p.skill(Types.Skill.HEALING);
                best = p;
            }
        }
        return bestSkill > 10 ? best : null;
    }

    // ------------------------------------------------------------------ death

    /** A person dies. No resurrection. The dead stay in the record. */
    public void die(Person p, Types.DeathCause cause, String note) {
        if (!p.alive) return;
        p.alive = false;
        p.pregnant = false;
        p.deathCause = cause;
        p.deathMinute = elapsedMinutes;
        p.deathNote = note == null ? "" : note;
        p.activity = Types.Activity.IDLE;
        p.activityMinutesLeft = 0;
        log(elapsedMinutes, EventLog.DEATH, p.id,
                p.fullName() + " " + note + ".");
        Maturity.burial(this, p);
        // v1.8.12 W7 (research R7/R8/R15): the death starts the recovery
        // brake, quiets the director, and logs its causal chain + the
        // burial ritual phrase.
        research7.noteDeath(this, p, cause);
        // v1.8.12 W6 (R3/R10): the death shock on the survivors'
        // stress integrals, and the remembering choice.
        Stress.noteDeath(this, p);
        rituals.onDeath(this, p);
        // v1.5 M2: a fresh grave near camp is a disease risk for a while.
        disease.noteDeath(this, p);
        // v1.5 I8: the dead get a grave where they died — it rots, it
        // draws scavengers, and it sickens the ground near camp.
        decomposition.noteDeath(this, p);
        for (Person q : people) {
            if (q.alive && q.id != p.id) {
                q.mind.grief = Mind.clamp(q.mind.grief + 20);
                q.mind.willToLive = Mind.clamp(q.mind.willToLive - 8);
                q.mind.hope = Mind.clamp(q.mind.hope - 5);
                q.mind.remember("The day " + p.firstName + " died.");
                // v1.5 H14: the living carry the death as a GRIEF
                // condition that fades over weeks, not just a number.
                InjuryEvents.addGrief(this, q, 30);
            }
        }
    }

    // -------------------------------------------------------------- departure
    // v1.6 escape: leaving is not dying. Someone who sails out of sight
    // on the raft leaves the island record as departed — alive flag off
    // (they are no longer here), death cause null (their fate is
    // unknown), no burial, no grave, no mourning as for the dead. No
    // rescue is ever invented: nobody came for them, and nobody knows
    // if they made it. A departed partner frees the one left behind.

    /** A person sails out of sight on the raft. Fate unknown. */
    public void depart(Person p, String note) {
        if (!p.alive || p.departed) return;
        p.alive = false;
        p.departed = true;
        p.departedMinute = elapsedMinutes;
        p.departNote = note == null ? "" : note;
        p.activity = Types.Activity.IDLE;
        p.activityMinutesLeft = 0;
        if (p.partnerId >= 0) {
            Person partner = getPerson(p.partnerId);
            if (partner != null && partner.alive) partner.partnerId = -1;
            p.partnerId = -1;
        }
        log(elapsedMinutes, EventLog.DEPARTURE, p.id,
                p.fullName() + " " + note + ".");
        for (Person q : people) {
            if (q.alive && q.id != p.id) {
                q.mind.hope = Mind.clamp(q.mind.hope - 3);
                if (q.affinityTo(p.id) >= 30) {
                    q.mind.grief = Mind.clamp(q.mind.grief + 10);
                }
                q.mind.remember("The day " + p.firstName + " sailed away and never came back.");
            }
        }
    }

    /** How many people have sailed away, fate unknown. */
    public int departedCount() {
        int n = 0;
        for (Person p : people) if (p.departed) n++;
        return n;
    }

    // ------------------------------------------------------------- log helper

    /**
     * Log a line, or skip it when the text is null. v1.8.12 W8: voice
     * lines picked through {@link Phrasing#pickLogOrNull} come back
     * null when their whole pool was used within 7 days — the voice
     * stays quiet rather than repeating itself. The null is the
     * signal, not an error: nothing is logged, nothing counted.
     */
    public void logIfPresent(long minute, String category, int personId, String text) {
        if (text != null) log(minute, category, personId, text);
    }

    private static boolean isAmbientCategory(String c) {
        return EventLog.THOUGHT.equals(c) || EventLog.MIND.equals(c) || EventLog.MOMENT.equals(c)
                || EventLog.DREAM.equals(c) || EventLog.DIALOGUE.equals(c);
    }

    public void log(long minute, String category, int personId, String text) {
        if (text != null) {
            if (EventLog.THOUGHT.equals(category) && !Realism.thoughtFits(this, text)) return;
            // v2.0: nobody born here dreams of a bed, a street or a boat home they never saw.
            if (personId >= 0 && ("dream".equals(category) || EventLog.THOUGHT.equals(category)) && Self.oldWorld(text)) {
                Person born = getPerson(personId);
                if (born != null && Self.islandBorn(born)) return;
            }
            text = Realism.tidy(Realism.timeFix(this, text));
            // v2.0 sweep: nobody is the subject of a line they are years too young for.
            if (personId >= 0 && !Realism.oldEnoughFor(getPerson(personId), category)) return;
        }
        // v2.0: some older lines end "(Day 61)". The log already shows the day.
        if (text != null && text.endsWith(")")) {
            int k = text.lastIndexOf(" (Day ");
            if (k > 0 && text.substring(k + 6, text.length() - 1).matches("\\d+")) text = text.substring(0, k);
        }
        // v1.6.2 uniqueness (worker G): no sentence the player reads may
        // EVER repeat verbatim. The choke point for every log entry: a
        // sentence whose normalised form (names -> {p}) was already used
        // anywhere in this save gets a distinguishing detail sentence
        // appended (time, place, weather, who was nearby — all real sim
        // state) until it is new. The varied text is what is stored, so
        // the log can never contain a repeat. Draws only on aliveRng.
        String claimed = Phrasing.varyIfUsed(this, minute, personId, text);
        // v2.0 voice pass: thoughts, passing moments, dreams and talk are
        // not repeated within a month — the person simply says nothing.
        // Events (health, food, fire, deaths...) are always recorded, plain.
        if (isAmbientCategory(category)
                && Phrasing.usedWithin(this, claimed, EventLog.DIALOGUE.equals(category)
                        ? Talk.QUIET_MINUTES : Phrasing.AMBIENT_QUIET_MINUTES)) return;
        // One person sheltering from a storm is worth a line; eight in a row are not.
        if (EventLog.WEATHER.equals(category) && personId >= 0
                && Phrasing.usedWithin(this, claimed, 1440)) return;
        // v2.0: someone out on the raft, or lost beyond the island, is not
        // in camp. Dozens of camp systems (games, councils, meals, moods)
        // never checked, so three people could sail at dawn and still run
        // a foot race at ten. Their camp lines are dropped here, at the one
        // place every line passes; lines about the sea itself are kept.
        if (!EventLog.isPermanentCategory(category) && !EventLog.DAILY.equals(category)
                && !Outpost.speaking && awayLeak(personId, claimed) && !ownBusiness(category, personId, claimed)) {
            if (leakSink != null) leakSink.add(category + " | " + claimed);
            return;
        }
        // Routine chores are told now and then, not every time.
        if (!EventLog.isPermanentCategory(category) && LogQuiet.skip(this, minute, personId, claimed)) return;
        Phrasing.markUsed(this, minute, claimed);
        log.add(minute, category, personId, claimed);
        // v1.7.3 sleep coherence: the engine checks its own invariant
        // at the choke point. minute == now and the activity is current,
        // so this is exact — no post-hoc reconstruction. Diagnostic
        // only: never throws, never changes behaviour, only counts.
        if (personId >= 0 && EventLog.isWakingCategory(category) && people != null) {
            Person p = getPerson(personId);
            if (p != null && p.alive && p.activity == Types.Activity.SLEEP) {
                sleepViolations++;
                if (sleepViolationSamples.size() < 10) {
                    sleepViolationSamples.add(minute + " " + category + " " + p.firstName + ": " + claimed);
                }
            }
        }
    }

    /** Audit hook (tools only): collects the camp lines dropped for being about someone away. */
    public static java.util.List<String> leakSink;

    private static final java.util.regex.Pattern SEA_WORDS = java.util.regex.Pattern.compile(
            "\\b(raft|sea|sail\\w*|paddl\\w*|horizon|adrift|voyage|waves?|canoe|shore|drift\\w*)\\b",
            java.util.regex.Pattern.CASE_INSENSITIVE);

    private static final java.util.regex.Pattern CAMP_WORDS = java.util.regex.Pattern.compile(
            "\\b(camp|council|beach|shallows|reef|coral|cove|shelter|woodpile|everyone|the others)\\b",
            java.util.regex.Pattern.CASE_INSENSITIVE);

    /**
     * Someone living at the out-camp still thinks, dreams, gets bitten
     * and gets toothache. Those lines are theirs and are kept, as long
     * as they are not about the beach camp or anyone who is not out
     * there with them.
     */
    private boolean ownBusiness(String category, int personId, String text) {
        if (personId < 0 || category == null) return false;
        if (!("thought".equals(category) || "dream".equals(category) || "health".equals(category) || "mind".equals(category))) return false;
        Person me = getPerson(personId);
        if (me == null) return false;
        // Someone in camp remembering out loud may name a person who is away.
        if ("mind".equals(category) && !Escape.isAway(this, personId)
                && (text.contains(" said") || text.contains("went quiet"))) return true;
        if (!Outpost.living(me)) return false;
        if (CAMP_WORDS.matcher(text).find()) return false;
        for (Person p : people) {
            if (p.id == personId || Outpost.living(p)) continue;
            int i = text.indexOf(p.firstName);
            if (i < 0) continue;
            int end = i + p.firstName.length();
            if ((end >= text.length() || !Character.isLetter(text.charAt(end))) && (i == 0 || !Character.isLetter(text.charAt(i - 1)))) return false;
        }
        return true;
    }

    /** True when a camp line is about, or names, someone who is away at sea or missing. */
    private boolean awayLeak(int personId, String text) {
        if (people == null || text == null) return false;
        boolean anyAway = false;
        for (Person p : people) {
            if (p.alive && Escape.isAway(this, p.id)) { anyAway = true; break; }
        }
        if (!anyAway) return false;
        if (SEA_WORDS.matcher(text).find()) return false;
        if (personId >= 0 && Escape.isAway(this, personId)) return true;
        for (Person p : people) {
            if (!p.alive || !Escape.isAway(this, p.id)) continue;
            int i = text.indexOf(p.firstName);
            if (i < 0) continue;
            int end = i + p.firstName.length();
            boolean wordEnd = end >= text.length() || !Character.isLetter(text.charAt(end));
            boolean wordStart = i == 0 || !Character.isLetter(text.charAt(i - 1));
            if (wordStart && wordEnd) return true;
        }
        return false;
    }

    // -------------------------------------------------------------- queries
    // (Used by the agent logic and by the UI layer.)

    public Person getPerson(int id) {
        for (Person p : people) if (p.id == id) return p;
        return null;
    }

    public List<Person> alivePeople() {
        List<Person> out = new ArrayList<>();
        for (Person p : people) if (p.alive) out.add(p);
        return out;
    }

    public int aliveCount() {
        int n = 0;
        for (Person p : people) if (p.alive) n++;
        return n;
    }

    /** How many living people are at a place (including this person). */
    public int countAliveNear(Person self, Types.Place place) {
        int n = 0;
        for (Person p : people) if (p.alive && p.location == place) n++;
        return n;
    }

    public Person randomAliveOther(Person self) {
        List<Person> others = new ArrayList<>();
        // v1.8.12 W8 (W1 leftover): nobody at sea or missing can be the
        // "other" for a camp interaction — filter at source, so every
        // caller (Agent comforts, social picks, dialogue) benefits.
        for (Person p : people) if (p.alive && p.id != self.id && p.ageYears > 0
                && !Escape.isAway(this, p.id)) others.add(p);
        if (others.isEmpty()) return null;
        return others.get(rng.nextInt(others.size()));
    }

    /** A living person who is withdrawing, grieving hard, or very low in will. */
    public Person findStrugglingPerson(Person self) {
        Person worst = null;
        double worstWill = 45;
        for (Person p : people) {
            if (!p.alive || p.id == self.id || p.ageYears == 0) continue;
            // v1.8.12 W8 (W1 leftover): away people are skipped at source.
            if (Escape.isAway(this, p.id)) continue;
            if ((p.mind.willToLive < worstWill || p.mind.grief > 60) && p.location == self.location) {
                worst = p;
                worstWill = p.mind.willToLive;
            }
        }
        return worst;
    }

    /** A baby or toddler whose needs are unmet. */
    public Person findUncaredBaby() {
        for (Person p : people) {
            // v1.5 H2: toddlers (1–2) cannot forage or feed themselves
            // either — a hungry toddler needs care just as a baby does.
            if (p.alive && (p.ageYears == 0 || Development.stageOf(p) == Development.Stage.TODDLER)
                    && (p.body.hunger < 40 || p.body.thirst < 40)) return p;
        }
        return null;
    }

    /** The most injured living person near the given person, if any.
     *  v1.8.12 W8 (W1 leftover): nobody at sea or missing can be
     *  tended in camp, so away people are skipped at source here —
     *  every caller (herb treatment, Intentions, Aliveness) benefits. */
    public Person findMostInjured(Person self) {
        Person worst = null;
        double worstHealth = 85;
        for (Person p : people) {
            if (!p.alive || p.id == self.id) continue;
            if (Escape.isAway(this, p.id)) continue;
            double h = p.body.overallHealth();
            if (h < worstHealth) {
                worstHealth = h;
                worst = p;
            }
        }
        return worst;
    }

    /** The campmate with the worst untreated systemic INFECTION
     *  (severity > 30), or null. v1.8.12 W8: the only path that set
     *  INFECTION.treated used to be a lucky herb gather on the single
     *  lowest-health person, so infections killed in ~4 weeks while
     *  the camp tended cuts instead. This is the triage hook both the
     *  wound-care route and the herb route read. Away people are
     *  skipped (W1 leftover, same as findMostInjured). */
    public Person findInfectedPerson(Person self) {
        Person worst = null;
        double worstSev = 30;
        for (Person p : people) {
            if (!p.alive || p.id == self.id) continue;
            if (Escape.isAway(this, p.id)) continue;
            BodyCondition inf = p.body.getCondition(Types.ConditionType.INFECTION);
            if (inf != null && inf.severity > worstSev) {
                worstSev = inf.severity;
                worst = p;
            }
        }
        return worst;
    }

    /** Someone this person could teach (they have a skill >25 the other lacks). */
    public Person findLearnerFor(Person teacher) {
        for (Person p : people) {
            if (!p.alive || p.id == teacher.id || Realism.small(p)) continue;
            // v1.8.12 W8 (W1 leftover): away people are skipped at source.
            if (Escape.isAway(this, p.id)) continue;
            for (Types.Skill s : Types.Skill.values()) {
                if (teacher.skill(s) > 15 && p.skill(s) < teacher.skill(s) - 10) return p;
            }
        }
        return null;
    }

    public boolean hasUndiscoveredPlace() {
        for (Types.Place place : Types.Place.values()) {
            if (!island.isDiscovered(place)) return true;
        }
        return false;
    }

    public boolean needsMaintenance() {
        for (Structure s : island.structures) if (s.condition < 60) return true;
        return false;
    }

    public boolean hasTool(Types.ToolType type) {
        for (Tool t : island.tools) if (t.type == type && t.condition > 10) return true;
        return false;
    }

    /** How many usable tools of a type the camp has. */
    public int countTools(Types.ToolType type) {
        int n = 0;
        for (Tool t : island.tools) if (t.type == type && t.condition > 10) n++;
        return n;
    }

    /** True while any useful tool type is still missing from the camp. */
    public boolean needsTool() {
        for (Types.ToolType type : new Types.ToolType[]{
                Types.ToolType.FISHING_LINE, Types.ToolType.WOODEN_SPEAR,
                Types.ToolType.BASKET, Types.ToolType.ROPE, Types.ToolType.DIGGING_STICK}) {
            if (!hasTool(type)) return true;
        }
        return false;
    }

    public boolean hasRawFish(long now) {
        for (FoodItem f : island.foodStores) {
            if (f.kind == Types.FoodKind.FISH_RAW && !f.isSpoiled(now) && f.meals > 0) return true;
        }
        return false;
    }

    public double storedWaterLitres(long now) {
        return island.storedWaterLitres(now);
    }

    /** Take one meal from the stores for a person. Shellfish is never given
     *  to Sophie (allergy); the sick and the pregnant eat first in practice
     *  because they ask first — the agent decides who eats. Returns null if
     *  nothing edible is stored.
     *  v1.5 I10: food has a place now — this delegates to
     *  {@link FoodLocation#takeMeal(Sim, Person)}, which eats food at the
     *  eater's own place first, then the camp store if they can reach it. */
    public FoodItem takeMeal(Person eater) {
        return FoodLocation.takeMeal(this, eater);
    }

    /** Drink stored water (rain collectors / carried water). Returns
     *  where the water came from — the riskiest part of the drink, so
     *  the drinker (and the disease model) knows what was drunk:
     *  "boiled" for boiled water, otherwise the source ("rain",
     *  "stream", "spring", "salvage").
     *  v1.5 M5: boiled water is drunk first, then rain, then the rest. */
    public String drinkStoredWater(double litres) {
        double left = litres;
        String worst = null; // riskiest source drunk so far
        // Prefer safe water: boiled first, then rain, then spring, then stream.
        for (int pass = 0; pass < 4 && left > 0; pass++) {
            for (FoodItem f : new ArrayList<>(island.foodStores)) {
                if (left <= 0) break;
                if (f.kind != Types.FoodKind.SALVAGE_WATER || f.isSpoiled(elapsedMinutes)) continue;
                boolean want;
                if (pass == 0) want = f.boiled;
                else if (pass == 1) want = !f.boiled && "rain".equals(f.source);
                else if (pass == 2) want = !f.boiled && "spring".equals(f.source);
                else want = !f.boiled && !"rain".equals(f.source) && !"spring".equals(f.source);
                if (!want) continue;
                double take = Math.min(left, f.litres);
                f.litres -= take;
                left -= take;
                if (take > 0) {
                    String src = f.boiled ? "boiled" : f.source;
                    if (worst == null || riskRank(src) > riskRank(worst)) worst = src;
                }
                if (f.litres <= 0) island.foodStores.remove(f);
            }
        }
        return worst == null ? "salvage" : worst;
    }

    /** v1.5 M5: risk order for stored-water sources (higher = riskier). */
    private static int riskRank(String source) {
        switch (source) {
            case "standing": return 4;
            case "stream": return 3;
            case "salvage": return 2;
            case "spring": case "rain": return 1;
            case "boiled": return 0;
            default: return 2;
        }
    }

    /**
     * v1.5 E4 — "While you were away": what changed since a sim minute.
     * The old version reported counts and full text only for
     * death/birth/discovery/faction/fire; health, food, water, social,
     * thought, skill, craft, mind, and daily entries were counted in the
     * total and never surfaced. This one surfaces the most important
     * entries from every category (see {@link #summarizeEntries}), and —
     * because the log now archives — the months before the recent window
     * as compact per-day summaries (see {@link #archivedSummarySince}).
     * The UI reuses the same surfacing through
     * {@link #summarizeEntries(List)} on its own entry list.
     */
    public String summarizeSince(long sinceMinute) {
        List<EventLog.Entry> entries = log.since(sinceMinute);
        StringBuilder sb = new StringBuilder();
        sb.append("While you were away (day ").append(dayNumber() + 1).append("): ");
        // v1.8.12 W4 (audit-1 gap 15): lead with what happened, not the
        // bookkeeping — the 2–3 most important events as sentences,
        // then the counts. The ranking reuses recapScore (death, birth,
        // departure, discovery, serious health first).
        String lead = leadEvents(entries);
        if (!lead.isEmpty()) sb.append(lead).append(" ");
        int total = entries.size() + log.archive.countInRange(sinceMinute, elapsedMinutes);
        sb.append(aliveCount()).append(" of ").append(people.size()).append(" alive. ");
        sb.append(total).append(total == 1 ? " new log entry. " : " new log entries. ");
        sb.append(island.fireLit ? "The cooking fire is lit. " : "No cooking fire right now. ");
        sb.append(Escape.signalSummary(this));
        String archived = archivedSummarySince(sinceMinute);
        if (!archived.isEmpty()) sb.append("\n").append(archived);
        String body = summarizeEntries(entries);
        if (!body.isEmpty()) sb.append("\n").append(body);
        return sb.toString();
    }

    /**
     * v1.8.12 W4 (audit-1 gap 15): the 2–3 most important events in
     * the window as one lead sentence ("Maya broke her shin and Frank
     * carried her back; the fire went out in the night."), in
     * chronological order. Empty when nothing in the window is
     * important enough to lead with.
     */
    private String leadEvents(List<EventLog.Entry> entries) {
        if (entries == null || entries.isEmpty()) return "";
        List<EventLog.Entry> ranked = new ArrayList<>(entries);
        // v1.8.12 W7 (research R14): salience breaks recap-score ties,
        // so the digest leads with the most novel/causal event, not the
        // earliest one. Thresholds and the top-3 cap are unchanged.
        // (Sorted by index — the salience array is parallel to the
        // pre-sort order, so the comparator must not index the list
        // it is sorting.)
        double[] salience = Research7.scoreAll(this, ranked);
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < ranked.size(); i++) order.add(i);
        order.sort((a, b) -> {
            int sx = recapScore(ranked.get(a)), sy = recapScore(ranked.get(b));
            if (sx != sy) return Integer.compare(sy, sx);
            int sc = Double.compare(salience[b], salience[a]);
            if (sc != 0) return sc;
            return Long.compare(ranked.get(a).minute, ranked.get(b).minute);
        });
        List<EventLog.Entry> sorted = new ArrayList<>();
        for (int i : order) sorted.add(ranked.get(i));
        ranked.clear();
        ranked.addAll(sorted);
        List<EventLog.Entry> top = new ArrayList<>();
        for (EventLog.Entry e : ranked) {
            if (top.size() >= 3) break;
            if (recapScore(e) < 30) break;
            if (e.text == null || e.text.isEmpty()) continue;
            top.add(e);
        }
        if (top.isEmpty()) return "";
        top.sort((x, y) -> Long.compare(x.minute, y.minute));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < top.size(); i++) {
            if (i > 0) sb.append("; ");
            String text = top.get(i).text.trim();
            if (text.endsWith(".")) text = text.substring(0, text.length() - 1);
            sb.append(text);
        }
        sb.append(".");
        return sb.toString();
    }

    /**
     * v1.5 E4 — the archived part of an away summary: one compact line per
     * archived day in the range, oldest first. Empty when the range never
     * reaches the archive (the usual case — the user was away less than
     * {@link EventLog#RECENT_DAYS} days). A long range lists at most
     * {@link #MAX_ARCHIVED_DAYS_SHOWN} days and then rolls the rest up
     * into one line, so a year away does not produce a year of lines.
     */
    public String archivedSummarySince(long sinceMinute) {
        List<LogArchive.DaySummary> days = log.archive.betweenDays(
                (int) (sinceMinute / DAY_MINUTES), dayNumber());
        if (days.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        sb.append("Earlier (archived — full text kept for the last ")
                .append(EventLog.RECENT_DAYS).append(" days):\n");
        int shown = 0;
        int restEntries = 0;
        for (LogArchive.DaySummary d : days) {
            if (shown >= MAX_ARCHIVED_DAYS_SHOWN) {
                restEntries += d.total;
                continue;
            }
            sb.append(d.render()).append("\n");
            shown++;
        }
        if (restEntries > 0) {
            sb.append("…and ").append(days.size() - shown)
                    .append(" more archived days, ").append(restEntries)
                    .append(" entries.\n");
        }
        return sb.toString();
    }

    /** Most archived days shown in full in an away summary; the rest roll up. */
    // v1.5 E4
    public static final int MAX_ARCHIVED_DAYS_SHOWN = 14;

    /**
     * v1.8.11 chunk L — one day's recap for the Replay screen.
     * Everything in it is existing data reused verbatim: the top
     * entries are full-text {@link EventLog.Entry} lines (or, for
     * days older than the recent window, the {@link LogArchive}
     * headlines re-wrapped as entries), the counts are counted from
     * those same entries plus the archive, and the island row is the
     * recorded {@link DailyRecord} for the day, or {@code null} when
     * the day was never recorded (an old save's earlier days, or the
     * day still in progress). No new prose is composed here, so the
     * uniqueness rule holds by construction.
     *
     * <p>UI call: {@code sim.dayRecap(day)} with a 0-based day
     * (day 1 = 0, same as {@link DailyRecord#day}). Never returns
     * null; a day with nothing recorded comes back with empty entries
     * and zero counts. {@link #topEntries} holds at most
     * {@link #MAX_RECAP_ENTRIES} entries, ranked by severity (death,
     * birth, departure, discovery, milestone, faction first, then
     * serious-health lines — see {@link #seriousHealth(String)} — then
     * entries about a named person) and returned in chronological
     * order for reading. {@link #fromArchive} is true when the day's
     * everyday entries have already been folded into the archive: the
     * headline entries then carry category {@code ""} and
     * {@code personId -1}, because the archive keeps the text but not
     * which category each headline came from.
     */
    public static final class DayRecap {
        /** 0-based day number (day 1 = 0). */
        public final int day;
        /** Top full-text entries for the day, chronological, verbatim. */
        public final List<EventLog.Entry> topEntries;
        /** Deaths that day (permanent "death" entries — never archived, so always complete). */
        public final int deaths;
        /** Births that day. */
        public final int births;
        /** Discoveries that day. */
        public final int discoveries;
        /** All entries that day: full-text entries still held plus archived ones. */
        public final int totalEntries;
        /** The recorded island row for the day, or null if never recorded. */
        public final DailyRecord islandRow;
        /** True when the day's everyday entries live only in the archive. */
        public final boolean fromArchive;

        public DayRecap(int day, List<EventLog.Entry> topEntries, int deaths, int births,
                        int discoveries, int totalEntries, DailyRecord islandRow,
                        boolean fromArchive) {
            this.day = day;
            this.topEntries = new ArrayList<>(topEntries);
            this.deaths = deaths;
            this.births = births;
            this.discoveries = discoveries;
            this.totalEntries = totalEntries;
            this.islandRow = islandRow;
            this.fromArchive = fromArchive;
        }
    }

    /** Most entries a day recap surfaces. */
    public static final int MAX_RECAP_ENTRIES = 4;

    /** One day's recap — see {@link DayRecap}. */
    public DayRecap dayRecap(int day) {
        if (day < 0) {
            return new DayRecap(day, new ArrayList<>(), 0, 0, 0, 0, null, false);
        }
        long from = (long) day * DAY_MINUTES;
        long to = from + DAY_MINUTES - 1;
        List<EventLog.Entry> today = log.between(from, to);
        LogArchive.DaySummary archived = null;
        for (LogArchive.DaySummary d : log.archive.days()) {
            if (d.day == day) { archived = d; break; }
        }
        int deaths = 0, births = 0, discoveries = 0;
        for (EventLog.Entry e : today) {
            if (EventLog.DEATH.equals(e.category)) deaths++;
            else if (EventLog.BIRTH.equals(e.category)) births++;
            else if (EventLog.DISCOVERY.equals(e.category)) discoveries++;
        }
        int total = today.size() + (archived == null ? 0 : archived.total);
        // Ranked candidates: today's full-text entries plus, for an
        // archived day, the archive headlines (the everyday entries
        // themselves are gone — the headlines are all that is left of
        // them, and they keep the day's shape). Headlines score low so
        // a permanent-record entry always outranks one.
        List<EventLog.Entry> candidates = new ArrayList<>(today);
        if (archived != null) {
            for (String h : archived.headlines) {
                candidates.add(new EventLog.Entry(from, "", -1, h));
            }
        }
        candidates.sort((a, b) -> {
            int sa = recapScore(a);
            int sb = recapScore(b);
            if (sa != sb) return Integer.compare(sb, sa);
            return Long.compare(b.minute, a.minute);
        });
        List<EventLog.Entry> top = new ArrayList<>();
        for (int i = 0; i < Math.min(MAX_RECAP_ENTRIES, candidates.size()); i++) top.add(candidates.get(i));
        // Chronological for reading (stable — equal minutes keep rank order).
        top.sort((a, b) -> Long.compare(a.minute, b.minute));
        DailyRecord row = null;
        for (DailyRecord r : dailyRecords) {
            if (r.day == day) { row = r; break; }
        }
        return new DayRecap(day, top, deaths, births, discoveries, total, row, archived != null);
    }

    /** Rank for a recap candidate: permanent record first, serious health next, named people over nobody. */
    private static int recapScore(EventLog.Entry e) {
        int score;
        switch (e.category) {
            case EventLog.DEATH: score = 100; break;
            case EventLog.BIRTH: score = 90; break;
            case EventLog.DEPARTURE: score = 85; break;
            case EventLog.DISCOVERY: score = 80; break;
            case EventLog.MILESTONE: score = 70; break;
            case EventLog.FACTION: score = 60; break;
            case EventLog.FIRE: score = 20; break;
            case "": score = 10; break; // archive headline: text kept, category lost
            default: score = 0; break;
        }
        if (seriousHealth(e.text)) score += 30;
        if (e.personId >= 0) score += 5;
        return score;
    }

    /**
     * v1.5 E4 — the per-category surfacing shared by {@link #summarizeSince}
     * and the UI's own away summary: counts for the headline categories
     * with their full text, then the most important entries from every
     * other category — the latest health events (serious ones first),
     * food and water, social moments, thoughts, dialogue, small moments,
     * dreams, moral choices, skills learned, craft, mind, and the latest
     * daily line. The rule is recency within each category (what the
     * reader most recently missed), with health preferring entries that
     * signal a real problem.
     * Returns "" for an empty list.
     */
    public String summarizeEntries(List<EventLog.Entry> entries) {
        if (entries.isEmpty()) return "";
        int deaths = 0, births = 0, discoveries = 0, factions = 0, fires = 0, milestones = 0;
        int departures = 0; // v1.6 escape: sailed away, fate unknown
        int macroEvents = 0; // v1.5 X3/X4/X6: quakes, tsunamis, eruptions
        StringBuilder notable = new StringBuilder();
        for (EventLog.Entry e : entries) {
            if (isMacroEvent(e.text)) macroEvents++;
            switch (e.category) {
                case EventLog.DEATH: deaths++; notable.append("- ").append(e.text).append("\n"); break;
                case EventLog.BIRTH: births++; notable.append("- ").append(e.text).append("\n"); break;
                case EventLog.DISCOVERY: discoveries++; notable.append("- ").append(e.text).append("\n"); break;
                case EventLog.FACTION: factions++; notable.append("- ").append(e.text).append("\n"); break;
                case EventLog.FIRE: fires++; break;
                // v1.5 H1/H2/L1: birthdays, first steps, anniversaries.
                case EventLog.MILESTONE: milestones++; notable.append("- ").append(e.text).append("\n"); break;
                // v1.6 escape: a departure is headline news, like a death — but it is not one.
                case EventLog.DEPARTURE: departures++; notable.append("- ").append(e.text).append("\n"); break;
                default: break;
            }
        }
        StringBuilder sb = new StringBuilder();
        if (deaths > 0) sb.append(deaths).append(deathWord(deaths)).append(" ");
        if (departures > 0) sb.append(departures).append(departureWord(departures)).append(" ");
        if (births > 0) sb.append(births).append(birthWord(births)).append(" ");
        if (discoveries > 0) sb.append(discoveries).append(" discoveries. ");
        if (factions > 0) sb.append(factions).append(" faction changes. ");
        if (fires > 0) sb.append(fires).append(" fire events. ");
        // v1.5 H1/H2/L1: milestones in the summary.
        if (milestones > 0) sb.append(milestones).append(milestoneWord(milestones));
        // v1.5 X3/X4/X6: island-shaking events in the summary.
        if (macroEvents > 0) sb.append(macroEvents).append(macroWord(macroEvents));
        if (notable.length() > 0) sb.append("\n").append(notable);
        // v1.5 E4: the rest of the story, category by category. Each
        // section appears only when the window has entries in it.
        appendCategorySection(sb, entries, EventLog.HEALTH, "Health", 3, true);
        appendCategorySection(sb, entries, EventLog.FOOD, "Food", 2, false);
        appendCategorySection(sb, entries, EventLog.WATER, "Water", 2, false);
        appendCategorySection(sb, entries, EventLog.SOCIAL, "Among the group", 3, false);
        appendCategorySection(sb, entries, EventLog.THOUGHT, "What they were thinking", 3, false);
        // v1.6.2 aliveness: dialogue and small moments are real log
        // categories now — the away summary must surface them like every
        // other category, or the densest new content is exactly what a
        // returning player never sees (ProbeV15Engineering E4 live check).
        appendCategorySection(sb, entries, EventLog.DIALOGUE, "What they said", 3, false);
        appendCategorySection(sb, entries, EventLog.MOMENT, "Small moments", 3, false);
        appendCategorySection(sb, entries, EventLog.DREAM, "Dreams", 2, false);
        appendCategorySection(sb, entries, EventLog.MORAL, "Hard choices", 2, false);
        appendCategorySection(sb, entries, EventLog.SKILL, "Skills learned", 2, false);
        appendCategorySection(sb, entries, EventLog.CRAFT, "Craft", 2, false);
        appendCategorySection(sb, entries, EventLog.MIND, "Mind", 2, false);
        appendCategorySection(sb, entries, EventLog.SHELTER, "Shelter", 1, false);
        appendCategorySection(sb, entries, EventLog.WEATHER, "Weather", 1, false);
        appendLatestDaily(sb, entries);
        return sb.toString();
    }

    /** The latest entries in one category, newest first, under a label. */
    private static void appendCategorySection(StringBuilder sb, List<EventLog.Entry> entries,
                                              String category, String label, int max,
                                              boolean preferSerious) {
        List<EventLog.Entry> mine = new ArrayList<>();
        for (EventLog.Entry e : entries) if (category.equals(e.category)) mine.add(e);
        if (mine.isEmpty()) return;
        // Newest first. For health, entries that signal a real problem
        // come before merely recent ones.
        mine.sort((a, b) -> {
            if (preferSerious) {
                int sa = seriousHealth(a.text) ? 0 : 1;
                int sbad = seriousHealth(b.text) ? 0 : 1;
                if (sa != sbad) return Integer.compare(sa, sbad);
            }
            return Long.compare(b.minute, a.minute);
        });
        sb.append(label).append(":\n");
        for (int i = 0; i < Math.min(max, mine.size()); i++) {
            sb.append("- ").append(mine.get(i).text).append("\n");
        }
    }

    /** Does a health entry describe a real problem rather than recovery? */
    private static boolean seriousHealth(String text) {
        String low = text.toLowerCase(java.util.Locale.US);
        return low.contains("infection") || low.contains("broken") || low.contains("fracture")
                || low.contains("fever") || low.contains("collapsed") || low.contains("bitten")
                || low.contains("burn") || low.contains("died") || low.contains("poisoning")
                || low.contains("asthma") || low.contains("toothache") || low.contains("wound");
    }

    /** The latest daily summary line — the state of the camp, in one line. */
    private static void appendLatestDaily(StringBuilder sb, List<EventLog.Entry> entries) {
        EventLog.Entry latest = null;
        for (EventLog.Entry e : entries) {
            if (EventLog.DAILY.equals(e.category)) latest = e;
        }
        if (latest != null) sb.append("Latest day:\n- ").append(latest.text).append("\n");
    }

    private String deathWord(int n) { return n == 1 ? " death. " : " deaths. "; }
    // v1.6 escape: a departure is not a death — the word says so.
    private String departureWord(int n) { return n == 1 ? " sailed away, fate unknown. " : " sailed away, fate unknown. "; }
    private String birthWord(int n) { return n == 1 ? " birth. " : " births. "; }
    // v1.5 H1/H2/L1.
    private String milestoneWord(int n) { return n == 1 ? " milestone. " : " milestones. "; }
    // v1.5 X3/X4/X6: a log line about a quake, a tsunami or the volcano
    // counts as an island-shaking event for the away summary.
    private static boolean isMacroEvent(String text) {
        String t = text.toLowerCase(java.util.Locale.US);
        return t.contains("earthquake") || t.contains("tsunami") || t.contains("volcano")
                || t.contains("eruption") || t.contains("ash fall") || t.contains("ash is still falling")
                || t.contains("the ground trembled") || t.contains("the sea pulled back");
    }
    private String macroWord(int n) { return n == 1 ? " island-shaking event. " : " island-shaking events. "; }

    // ------------------------------------------------------------- persistence

    public Map<String, Object> toJsonMap() {
        Map<String, Object> m = new HashMap<>();
        m.put("version", VERSION);
        m.put("seed", seed);
        m.put("startEpochMillis", startEpochMillis);
        m.put("elapsedMinutes", elapsedMinutes);
        // v1.6: device-clock alignment offset (0 = unaligned, probes and old saves).
        m.put("clockOffsetMinutes", clockOffsetMinutes);
        // v1.8.8 anchor keys (VERSION stays 3). The "speed" /
        // "speedBeforePause" keys are gone in v1.8.9 — the speed layer
        // was removed, and a v1.8.8 save's keys are ignored on load.
        m.put("speedAnchorWallMillis", speedAnchorWallMillis);
        m.put("timeScale", timeScale);
        m.put("speedAnchorElapsedMinutes", speedAnchorElapsedMinutes);
        m.put("lastSeenMinute", lastSeenMinute);
        m.put("rngState", rng.getState());
        m.put("thoughtRngState", thoughtRng.getState());
        // v1.4 consciousness
        m.put("dreamRngState", dreamRng.getState());
        // v1.4 personality/memory
        m.put("mindRngState", mindRng.getState());
        // v1.6 generations
        m.put("generationsRngState", generationsRng.getState());
        // v1.6 smallworld
        m.put("smallWorldRngState", smallWorldRng.getState());
        // v1.6.2 aliveness
        m.put("aliveRngState", aliveRng.getState());
        // v1.7 love/grief/power
        m.put("loveRngState", loveRng.getState());
        // v1.7 ends of life
        m.put("endsRngState", endsRng.getState());
        // v1.7 faith/art
        m.put("faithArtRngState", faithArtRng.getState());
        // v1.7 island's past
        m.put("pastRngState", pastRng.getState());
        // v1.7 livelihood
        m.put("livelihoodRngState", livelihoodRng.getState());
        // v1.7 world beyond one island
        m.put("beyondRngState", beyondRng.getState());
        // v1.7 night/sleep/senses
        m.put("nightRngState", nightRng.getState());
        // v1.8 (one stream per group)
        m.put("civilizationRngState", civilizationRng.getState());
        m.put("skyTimeRngState", skyTimeRng.getState());
        m.put("arrivalsRngState", arrivalsRng.getState());
        m.put("ecologyRngState", ecologyRng.getState());
        m.put("mindDepthsRngState", mindDepthsRng.getState());
        m.put("playRngState", playRng.getState());
        m.put("greatWorksRngState", greatWorksRng.getState());
        m.put("sacredObjectsRngState", sacredObjectsRng.getState());
        m.put("newPeopleRngState", newPeopleRng.getState());
        m.put("warShadowRngState", warShadowRng.getState());
        m.put("seaSkyRngState", seaSkyRng.getState());
        m.put("invisibleWorldRngState", invisibleWorldRng.getState());
        m.put("archiveRngState", archiveRng.getState());
        m.put("worldMovingOnRngState", worldMovingOnRng.getState());
        m.put("treatmentRngState", treatmentRng.getState());
        m.put("pairFormationRngState", pairFormationRng.getState());
        m.put("foodPreserveRngState", foodPreserveRng.getState());
        m.put("fireKeepRngState", fireKeepRng.getState());
        // v1.8.12 W7 research stream.
        m.put("research7RngState", research7Rng.getState());
        // v2.0 Phase 2a Valley stream.
        m.put("valleyRngState", valleyRng.getState());
        // v2.0 Phase 2b shared-meal stream.
        m.put("sharedMealRngState", sharedMealRng.getState());
        // v2.0 Phase 2c obsidian / storage pots / thatch stream.
        m.put("phase2cRngState", phase2cRng.getState());
        List<Object> dg = new ArrayList<>();
        for (Dialogue d : dialogues) dg.add(d.toJson());
        m.put("dialogues", dg);
        // v1.6.2 uniqueness: hashes of every sentence used so far.
        // Sorted on write: a HashSet's iteration order is not stable
        // across a save/load round-trip, and saves are compared
        // byte-for-byte — the set's contents are the state, not its
        // order. (Coordinator-applied, v1.9 G6 block 10.)
        List<Long> usedSorted = new ArrayList<>(usedTextHashes);
        usedSorted.sort(null);
        List<Object> used = new ArrayList<>(usedSorted);
        m.put("usedTextHashes", used);
        // v1.8.12 W8: last-use minute per base hash (rolling 7-day
        // retirement). Stored as a string-keyed object (JSON keys must
        // be strings); a save without it loads an empty map.
        // Sorted by key on write, like usedTextHashes above: a HashMap's
        // iteration order is not stable across a save/load round-trip
        // (live accumulation inserts in event order, fromJson rebuilds
        // from the log + stored map), and saves are compared
        // byte-for-byte — the map's contents are the state, not its
        // order. (Balance-fix worker, v1.9: the (a+b+c) re-roll exposed
        // this — day-31 saves differed only in two adjacent entries'
        // order here, failing five probes' save/load checks.)
        List<Long> baseKeys = new ArrayList<>(baseLastUsed.keySet());
        baseKeys.sort(null);
        Map<String, Object> bases = new LinkedHashMap<>();
        for (Long k : baseKeys) {
            bases.put(Long.toString(k), baseLastUsed.get(k));
        }
        m.put("baseLastUsed", bases);
        m.put("memoryComforts", memoryComforts);
        m.put("resurfaces", resurfaces);
        // v1.4 relationships store
        m.put("relationships", relationships.toJson());
        // v1.5 water & disease
        m.put("water", water.toJson());
        m.put("disease", disease.toJson());
        m.put("sanitation", sanitation.toJson());
        m.put("spoilage", spoilage.toJson());
        // v1.5 island systems: sky, sea, land and living things.
        m.put("moon", moon.toJson());
        m.put("tides", tides.toJson());
        m.put("seasons", seasons.toJson());
        m.put("weatherSystems", weather.toJson());
        m.put("ocean", ocean.toJson());
        m.put("erosion", erosion.toJson());
        m.put("decomposition", decomposition.toJson());
        m.put("wildlifePopulations", wildlifePopulations.toJson());
        m.put("insects", insects.toJson());
        m.put("forest", forest.toJson());
        m.put("soil", soil.toJson());
        m.put("salt", salt.toJson());
        m.put("climate", climate.toJson());
        // v1.5 L5/L10/H19: faction life, dark deeds, personal reserves.
        m.put("factionLife", factionLife.toJson());
        m.put("darkDeeds", darkDeeds.toJson());
        m.put("planning", planning.toJson());
        // v1.6 customs: older saves have no "customs" key — the
        // defaults (no weddings, trials or customs yet) are what a
        // fresh v1.6 world starts from anyway.
        m.put("customs", customs.toJson());
        m.put("outpost", outpost.toJson());
        // v1.5 X1-X6 macro: the sun, the sky, and catastrophe.
        m.put("macro", macro.toJson());
        // v1.6 smallworld: named pigs, ant colonies, notable fish, camp
        // birds. Older saves have no such key — the defaults (seeded
        // colonies and fish, pigs seeded from the population structure
        // on the first daily tick) are what a fresh v1.6 world starts
        // from anyway.
        m.put("smallWorld", smallWorld.toJson());
        // v1.6 slowsick: slow-sickness state (ledgers, bloom, arcs,
        // counters). Older saves have no such key — the defaults (full
        // ledgers, no bloom, arcs unstarted) are what a fresh v1.6
        // world starts from anyway.
        m.put("slowSickness", slowSickness.toJson());
        // v1.6 escape: the raft, the signal fire, the SOS, the horizon, and leaving.
        m.put("escape", escape.toJson());
        // v1.6 outside world: driftwood, bottles, planes, sharks, rip tides, reef cuts.
        m.put("outside", outside.toJson());
        // v1.6 knowledge that can die.
        m.put("knowledge", knowledge.toJson());
        // v1.6 generations: inheritance, language drift, myth.
        m.put("generations", generations.toJson());
        // v1.7: seven new groups, additive keys (VERSION stays 3).
        m.put("endsOfLife", endsOfLife.toJson());
        m.put("faithArt", faithArt.toJson());
        m.put("livelihood", livelihood.toJson());
        m.put("islandPast", islandPast.toJson());
        m.put("nightSenses", nightSenses.toJson());
        m.put("loveGriefPower", loveGriefPower.toJson());
        m.put("beyondIsland", beyondIsland.toJson());
        // v1.8: seven new groups, additive keys (VERSION stays 3).
        m.put("civilization", civilization.toJson());
        m.put("skyTime", skyTime.toJson());
        m.put("arrivals", arrivals.toJson());
        m.put("ecology", ecology.toJson());
        m.put("mindDepths", mindDepths.toJson());
        m.put("play", play.toJson());
        m.put("greatWorks", greatWorks.toJson());
        m.put("sacredObjects", sacredObjects.toJson());
        m.put("newPeople", newPeople.toJson());
        m.put("warShadow", warShadow.toJson());
        m.put("seaSky", seaSky.toJson());
        m.put("invisibleWorld", invisibleWorld.toJson());
        m.put("archive", archive.toJson());
        m.put("worldMovingOn", worldMovingOn.toJson());
        m.put("treatment", treatment.toJson());
        m.put("pairFormation", pairFormation.toJson());
        m.put("foodPreserving", foodPreserving.toJson());
        m.put("fireKeeping", fireKeeping.toJson());
        // v1.8.12 W7 research state (additive key — an older save loads
        // with none of it started).
        m.put("research7", research7.toJson());
        // v1.8.12 W6 (R9/R10): routine + purpose, rituals + grief.
        m.put("routine", routine.toJson());
        m.put("rituals", rituals.toJson());
        m.put("nextPersonId", nextPersonId);
        m.put("nextFactionId", nextFactionId);
        List<Object> ps = new ArrayList<>();
        for (Person p : people) ps.add(p.toJson());
        m.put("people", ps);
        m.put("island", island.toJson());
        List<Object> fs = new ArrayList<>();
        for (Faction f : factions) fs.add(f.toJson());
        m.put("factions", fs);
        m.put("log", log.toJson());
        // v1.5 L4: the archive of old entries (one summary per day).
        m.put("logArchive", log.archiveToJson());
        // v1.8.11 chunk L: the per-day history series (island rows
        // forever, per-person rows for the last 365 days). Additive key
        // — a save without it loads with an empty series.
        m.put("dailyRecords", DailyRecord.toJsonList(dailyRecords));
        return m;
    }

    public String toJson() {
        return Json.stringify(toJsonMap());
    }

    public void saveToFile(Path path) throws IOException {
        Files.write(path, toJson().getBytes(StandardCharsets.UTF_8));
    }

    public static Sim fromJsonMap(Map<String, Object> m) {
        // v1.5 E1: version check + migration first — the map is brought
        // to the current version (missing keys filled in) before any
        // reader touches it, so old saves load explicitly, not merely by
        // tolerance. Returns the version the save came from.
        int saveVersion = SaveMigrator.migrate(m);
        Sim sim = new Sim(Json.lng(m, "seed", 1), Json.lng(m, "startEpochMillis", 0));
        sim.loadedVersion = saveVersion;
        sim.elapsedMinutes = Json.lng(m, "elapsedMinutes", 0);
        // v1.6: device-clock alignment offset (absent = 0, unaligned).
        sim.clockOffsetMinutes = Json.lng(m, "clockOffsetMinutes", 0);
        // v1.8.9 real time: the v1.8.8 "speed" / "speedBeforePause"
        // keys are ignored on load — a save that was paused or at
        // 2x/4x/8x resumes playing at 1x, and the gap since its
        // anchor is caught up at 1x by the first advanceToNow (the
        // anchor below is kept as saved, never re-set here). Older
        // saves have no anchor keys — they load anchored so the next
        // advanceToNow owes exactly the wall time since the save's
        // own clock (zero jump: anchorWall = startEpoch + elapsed,
        // the old 1:1 clock). A corrupt anchor falls back to the
        // same legacy anchor.
        long anchorWall = Json.lng(m, "speedAnchorWallMillis", -1L);
        long anchorElapsed = Json.lng(m, "speedAnchorElapsedMinutes", -1L);
        if (anchorWall < 0 || anchorElapsed < 0) {
            anchorWall = System.currentTimeMillis(); // v2.0: no anchor saved, owe nothing
            anchorElapsed = sim.elapsedMinutes;
        }
        if (anchorElapsed > sim.elapsedMinutes) anchorElapsed = sim.elapsedMinutes;
        sim.speedAnchorWallMillis = anchorWall;
        // A save from before the speed switch was running fast.
        sim.timeScale = Math.max(1, Json.integer(m, "timeScale", TIME_SCALE));
        sim.speedAnchorElapsedMinutes = anchorElapsed;
        sim.lastSeenMinute = Json.lng(m, "lastSeenMinute", 0);
        sim.rng.setState(Json.lng(m, "rngState", 1));
        sim.thoughtRng.setState(Json.lng(m, "thoughtRngState", sim.thoughtRng.getState()));
        // v1.4 consciousness: older saves have no dream RNG state.
        sim.dreamRng.setState(Json.lng(m, "dreamRngState", sim.dreamRng.getState()));
        // v1.4 personality/memory: older saves have no mind RNG state.
        sim.mindRng.setState(Json.lng(m, "mindRngState", sim.mindRng.getState()));
        // v1.6 generations: older saves have no generations RNG state.
        sim.generationsRng.setState(Json.lng(m, "generationsRngState", sim.generationsRng.getState()));
        // v1.6 smallworld: older saves have no small-world RNG state.
        sim.smallWorldRng.setState(Json.lng(m, "smallWorldRngState", sim.smallWorldRng.getState()));
        // v1.6.2 aliveness: older saves have no aliveness RNG state and
        // no dialogues — the defaults (seed-derived stream, no exchanges
        // yet) are what a fresh v1.6.2 world starts from anyway.
        sim.aliveRng.setState(Json.lng(m, "aliveRngState", sim.aliveRng.getState()));
        // v1.7 love/grief/power: older saves have no love RNG state.
        sim.loveRng.setState(Json.lng(m, "loveRngState", sim.loveRng.getState()));
        // v1.7 ends of life: older saves have no ends-of-life RNG state
        // — the default (seed-derived stream) is what a fresh v1.7 world
        // starts from anyway.
        sim.endsRng.setState(Json.lng(m, "endsRngState", sim.endsRng.getState()));
        // v1.7 faith/art: older saves have no faith/art RNG state.
        sim.faithArtRng.setState(Json.lng(m, "faithArtRngState", sim.faithArtRng.getState()));
        // v1.7 island's past: older saves have no past RNG state.
        sim.pastRng.setState(Json.lng(m, "pastRngState", sim.pastRng.getState()));
        // v1.7 livelihood: older saves have no livelihood RNG state.
        sim.livelihoodRng.setState(Json.lng(m, "livelihoodRngState", sim.livelihoodRng.getState()));
        // v1.7 world beyond one island: older saves have no beyond RNG state.
        sim.beyondRng.setState(Json.lng(m, "beyondRngState", sim.beyondRng.getState()));
        // v1.7 night/sleep/senses: older saves have no night RNG state.
        sim.nightRng.setState(Json.lng(m, "nightRngState", sim.nightRng.getState()));
        // v1.8: older saves have no v1.8 RNG state.
        sim.civilizationRng.setState(Json.lng(m, "civilizationRngState", sim.civilizationRng.getState()));
        sim.skyTimeRng.setState(Json.lng(m, "skyTimeRngState", sim.skyTimeRng.getState()));
        sim.arrivalsRng.setState(Json.lng(m, "arrivalsRngState", sim.arrivalsRng.getState()));
        sim.ecologyRng.setState(Json.lng(m, "ecologyRngState", sim.ecologyRng.getState()));
        sim.mindDepthsRng.setState(Json.lng(m, "mindDepthsRngState", sim.mindDepthsRng.getState()));
        sim.playRng.setState(Json.lng(m, "playRngState", sim.playRng.getState()));
        sim.greatWorksRng.setState(Json.lng(m, "greatWorksRngState", sim.greatWorksRng.getState()));
        sim.sacredObjectsRng.setState(Json.lng(m, "sacredObjectsRngState", sim.sacredObjectsRng.getState()));
        sim.newPeopleRng.setState(Json.lng(m, "newPeopleRngState", sim.newPeopleRng.getState()));
        sim.warShadowRng.setState(Json.lng(m, "warShadowRngState", sim.warShadowRng.getState()));
        sim.seaSkyRng.setState(Json.lng(m, "seaSkyRngState", sim.seaSkyRng.getState()));
        sim.invisibleWorldRng.setState(Json.lng(m, "invisibleWorldRngState", sim.invisibleWorldRng.getState()));
        sim.archiveRng.setState(Json.lng(m, "archiveRngState", sim.archiveRng.getState()));
        sim.worldMovingOnRng.setState(Json.lng(m, "worldMovingOnRngState", sim.worldMovingOnRng.getState()));
        sim.treatmentRng.setState(Json.lng(m, "treatmentRngState", sim.treatmentRng.getState()));
        sim.pairFormationRng.setState(Json.lng(m, "pairFormationRngState", sim.pairFormationRng.getState()));
        sim.foodPreserveRng.setState(Json.lng(m, "foodPreserveRngState", sim.foodPreserveRng.getState()));
        sim.fireKeepRng.setState(Json.lng(m, "fireKeepRngState", sim.fireKeepRng.getState()));
        // v1.8.12 W7 research: older saves have no research RNG state.
        sim.research7Rng.setState(Json.lng(m, "research7RngState", sim.research7Rng.getState()));
        // v2.0 Phase 2a Valley: older saves have no valley RNG state.
        sim.valleyRng.setState(Json.lng(m, "valleyRngState", sim.valleyRng.getState()));
        // v2.0 Phase 2b shared meals: older saves have no such state.
        sim.sharedMealRng.setState(Json.lng(m, "sharedMealRngState", sim.sharedMealRng.getState()));
        // v2.0 Phase 2c: older saves have no such state.
        sim.phase2cRng.setState(Json.lng(m, "phase2cRngState", sim.phase2cRng.getState()));
        sim.dialogues.clear();
        for (Object o : Json.list(m, "dialogues")) {
            if (o instanceof Map) sim.dialogues.add(Dialogue.fromJson((Map<String, Object>) o));
        }
        while (sim.dialogues.size() > Aliveness.MAX_DIALOGUES) sim.dialogues.remove(0);
        // v1.6.2 uniqueness: a save with the key loads its used set; a
        // save without it (v1.6.1 and older) rebuilds it from the loaded
        // log entries and archive headlines below, so its history still
        // counts and no sentence from before the upgrade can repeat.
        sim.usedTextHashes.clear();
        for (Object o : Json.list(m, "usedTextHashes")) {
            if (o instanceof Number) sim.usedTextHashes.add(((Number) o).longValue());
        }
        sim.memoryComforts = Json.integer(m, "memoryComforts", 0);
        sim.resurfaces = Json.integer(m, "resurfaces", 0);
        // v1.4 relationships store: older saves have no relationships key.
        sim.relationships.fromJson(Json.obj(m, "relationships"));
        // v1.5 water & disease: older saves have no such keys — the
        // defaults (healthy stream, clean spring, no latrine, no active
        // infections) are what a fresh v1.5 world starts from anyway.
        sim.water.fromJson(Json.obj(m, "water"));
        sim.disease.fromJson(Json.obj(m, "disease"));
        sim.sanitation.fromJson(Json.obj(m, "sanitation"));
        sim.spoilage.fromJson(Json.obj(m, "spoilage"));
        // v1.5 island systems: older saves have no such keys — the
        // defaults (a full moon cycle from day 1, a living forest, a
        // structured pig population) are what a fresh v1.5 world starts
        // from anyway.
        sim.moon.fromJson(Json.obj(m, "moon"));
        sim.tides.fromJson(Json.obj(m, "tides"));
        sim.seasons.fromJson(Json.obj(m, "seasons"));
        sim.weather.fromJson(Json.obj(m, "weatherSystems"));
        sim.ocean.fromJson(Json.obj(m, "ocean"));
        sim.erosion.fromJson(Json.obj(m, "erosion"));
        sim.decomposition.fromJson(Json.obj(m, "decomposition"));
        sim.wildlifePopulations.fromJson(Json.obj(m, "wildlifePopulations"));
        sim.insects.fromJson(Json.obj(m, "insects"));
        sim.forest.fromJson(Json.obj(m, "forest"));
        sim.soil.fromJson(Json.obj(m, "soil"));
        sim.salt.fromJson(Json.obj(m, "salt"));
        sim.climate.fromJson(Json.obj(m, "climate"));
        // v1.5 L5/L10/H19: older saves have no such keys — the defaults
        // (no cooldowns, no lies or thefts, no reserves) are what a
        // fresh v1.5 world starts from anyway.
        sim.factionLife.fromJson(Json.obj(m, "factionLife"));
        sim.darkDeeds.fromJson(Json.obj(m, "darkDeeds"));
        sim.planning.fromJson(Json.obj(m, "planning"));
        // v1.6 customs: older saves have no "customs" key.
        sim.customs.fromJson(Json.obj(m, "customs"));
        sim.outpost.fromJson(Json.obj(m, "outpost"));
        // v1.5 X1-X6 macro: older saves have no "macro" key — the
        // defaults (a normal year, a quiet volcano, no catastrophe yet)
        // are what a fresh v1.5 world starts from anyway.
        sim.macro.fromJson(Json.obj(m, "macro"));
        // v1.6 smallworld: older saves have no "smallWorld" key — the
        // defaults (seeded colonies and fish, pigs seeded from the
        // population structure on the first daily tick) are what a
        // fresh v1.6 world starts from anyway.
        sim.smallWorld.fromJson(Json.obj(m, "smallWorld"));
        // v1.6 slowsick: older saves have no "slowSickness" key — the
        // defaults (full ledgers, no bloom, arcs unstarted) are what a
        // fresh v1.6 world starts from anyway.
        sim.slowSickness.fromJson(Json.obj(m, "slowSickness"));
        // v1.6 escape: older saves have no "escape" key — the defaults
        // (no raft, no signal fire, no SOS, no voyage) are what a fresh
        // v1.6 world starts from anyway.
        sim.escape.fromJson(Json.obj(m, "escape"));
        // v1.6 outside world: older saves have no "outside" key — the
        // defaults (nothing washed up yet, no plane seen) are what a
        // fresh v1.5 world starts from anyway.
        sim.outside.fromJson(Json.obj(m, "outside"));
        sim.nextPersonId = Json.integer(m, "nextPersonId", 0);
        sim.nextFactionId = Json.integer(m, "nextFactionId", 1);
        sim.people.clear();
        for (Object o : Json.list(m, "people")) {
            if (o instanceof Map) sim.people.add(Person.fromJson((Map<String, Object>) o));
        }
        // v1.6 knowledge: a save with the key loads it; a v1.5 save
        // without it seeds day-0 knowledge from the cast bios.
        if (m.containsKey("knowledge")) sim.knowledge.fromJson(Json.obj(m, "knowledge"));
        else sim.knowledge.seedInitial(sim);
        // v1.6 generations: older saves have no "generations" key — the
        // defaults (no births recorded, arrival speech, no retellings
        // yet) are what a fresh world starts from anyway.
        sim.generations.fromJson(Json.obj(m, "generations"));
        // v1.7: older saves have none of these keys — the defaults (no
        // childhood or old-age history, no prayers or shrines, stone
        // tools, no kiln or plots, the past undiscovered, everyone
        // hearing fine, no courtships, no second island yet) are what
        // a fresh world starts from anyway.
        sim.endsOfLife.fromJson(Json.obj(m, "endsOfLife"));
        sim.faithArt.fromJson(Json.obj(m, "faithArt"));
        sim.livelihood.fromJson(Json.obj(m, "livelihood"));
        sim.islandPast.fromJson(Json.obj(m, "islandPast"));
        sim.nightSenses.fromJson(Json.obj(m, "nightSenses"));
        sim.loveGriefPower.fromJson(Json.obj(m, "loveGriefPower"));
        sim.beyondIsland.fromJson(Json.obj(m, "beyondIsland"));
        // v1.8: older saves have no v1.8 state — tolerant defaults mean
        // the group simply has not started yet.
        sim.civilization.fromJson(Json.obj(m, "civilization"));
        sim.skyTime.fromJson(Json.obj(m, "skyTime"));
        sim.arrivals.fromJson(Json.obj(m, "arrivals"));
        sim.ecology.fromJson(Json.obj(m, "ecology"));
        sim.mindDepths.fromJson(Json.obj(m, "mindDepths"));
        sim.play.fromJson(Json.obj(m, "play"));
        sim.greatWorks.fromJson(Json.obj(m, "greatWorks"));
        sim.sacredObjects.fromJson(Json.obj(m, "sacredObjects"));
        sim.newPeople.fromJson(Json.obj(m, "newPeople"));
        sim.warShadow.fromJson(Json.obj(m, "warShadow"));
        sim.seaSky.fromJson(Json.obj(m, "seaSky"));
        sim.invisibleWorld.fromJson(Json.obj(m, "invisibleWorld"));
        sim.archive.fromJson(Json.obj(m, "archive"));
        sim.worldMovingOn.fromJson(Json.obj(m, "worldMovingOn"));
        sim.treatment.fromJson(Json.obj(m, "treatment"));
        sim.pairFormation.fromJson(Json.obj(m, "pairFormation"));
        sim.foodPreserving.fromJson(Json.obj(m, "foodPreserving"));
        sim.fireKeeping.fromJson(Json.obj(m, "fireKeeping"));
        // v1.8.12 W7 research: older saves have no "research7" key.
        sim.research7.fromJson(Json.obj(m, "research7"));
        // v1.8.12 W6 (R9/R10): older saves have no such keys — the
        // defaults (strangers' routine, no purpose, no rituals yet)
        // are what a fresh world starts from anyway.
        sim.routine.fromJson(Json.obj(m, "routine"));
        sim.rituals.fromJson(Json.obj(m, "rituals"));
        // Island: replace the fresh default field-by-field.
        Island loaded = Island.fromJson(Json.obj(m, "island"));
        copyIsland(loaded, sim.island);
        sim.factions.clear();
        for (Object o : Json.list(m, "factions")) {
            if (o instanceof Map) sim.factions.add(Faction.fromJson((Map<String, Object>) o));
        }
        sim.log.entries().clear();
        for (Object o : Json.list(m, "log")) {
            if (o instanceof Map) sim.log.entries().add(EventLog.Entry.fromJson((Map<String, Object>) o));
        }
        // v1.5 L4: the archive. Older saves have no "logArchive" key —
        // the migrator above already filled it with an empty list, so a
        // v1.0.0–v1.4.0 save loads with an empty archive and starts
        // compacting from its own first day.
        sim.log.archiveFromJson(Json.list(m, "logArchive"));
        // v1.8.11 chunk L: the per-day history series. Older saves have
        // no "dailyRecords" key — Json.list returns an empty list, so
        // they load with an empty series and start recording from their
        // own next day (same tolerant-default pattern as the v1.8 group
        // keys; no SaveMigrator step — the migrator only fills keys up
        // to v3/v1.6, and later additive keys rely on the readers).
        sim.dailyRecords.clear();
        sim.dailyRecords.addAll(DailyRecord.fromJsonList(Json.list(m, "dailyRecords")));
        // v1.6.2 uniqueness: rebuild the used set from everything the
        // player could still read — the loaded log entries and the
        // archive headlines (an old save never stored the hashes).
        // (Coordinator-applied, v1.9 G6 block 11: only when the loaded
        // list was empty — a fresh run never records the headline
        // hashes, so re-adding them on every load diverges the set
        // from the live run's and breaks save/load identity.)
        if (sim.usedTextHashes.isEmpty()) {
            for (EventLog.Entry e : sim.log.entries()) {
                if (e.text != null) sim.usedTextHashes.add(Phrasing.keyHash(sim, e.text));
            }
            for (LogArchive.DaySummary d : sim.log.archive.days()) {
                for (String h : d.headlines) {
                    if (h != null) sim.usedTextHashes.add(Phrasing.keyHash(sim, h));
                }
            }
        }
        // v1.8.12 W8: rebuild the rolling base retirement the same way —
        // last-use minute per base from the loaded log entries (a save
        // that stored baseLastUsed loads it below and this only fills
        // bases missing from it; a save without the key rebuilds the
        // window from its history, so a base used 2 days ago cannot
        // repeat the day after loading).
        // v2.0: only for a save without the stored map. Filling in from the
        // log on every load made a reloaded island remember lines the
        // running one had not marked, so the two drifted apart.
        boolean storedBases = !Json.obj(m, "baseLastUsed").isEmpty();
        for (EventLog.Entry e : sim.log.entries()) {
            if (storedBases) break;
            if (e.text == null) continue;
            long bh = Phrasing.baseHash(sim, e.text);
            Long prev = sim.baseLastUsed.get(bh);
            if (prev == null || e.minute > prev) sim.baseLastUsed.put(bh, e.minute);
        }
        for (Map.Entry<String, Object> e : Json.obj(m, "baseLastUsed").entrySet()) {
            try {
                long h = Long.parseLong(e.getKey());
                if (e.getValue() instanceof Number) {
                    long minute = ((Number) e.getValue()).longValue();
                    Long prev = sim.baseLastUsed.get(h);
                    if (prev == null || minute > prev) sim.baseLastUsed.put(h, minute);
                }
            } catch (NumberFormatException ignored) {
                // A corrupt key is dropped; the base simply retires from its next use.
            }
        }
        return sim;
    }

    private static void copyIsland(Island from, Island to) {
        System.arraycopy(from.discovered, 0, to.discovered, 0, from.discovered.length);
        System.arraycopy(from.discoveredMinute, 0, to.discoveredMinute, 0, from.discoveredMinute.length);
        System.arraycopy(from.resources, 0, to.resources, 0, from.resources.length);
        System.arraycopy(from.wildlife, 0, to.wildlife, 0, from.wildlife.length);
        // v2.0 Phase 1: per-place resources ride along with the island.
        for (int i = 0; i < from.placeResources.length && i < to.placeResources.length; i++) {
            System.arraycopy(from.placeResources[i], 0, to.placeResources[i], 0,
                    Math.min(from.placeResources[i].length, to.placeResources[i].length));
        }
        to.tempC = from.tempC;
        to.humidity = from.humidity;
        to.windKmh = from.windKmh;
        to.rainMmPerHour = from.rainMmPerHour;
        to.storm = from.storm;
        to.seasonDay = from.seasonDay;
        to.fireLit = from.fireLit;
        to.fireBurnedOutMinute = from.fireBurnedOutMinute;
        to.fireFuel = from.fireFuel;
        to.fireIntensity = from.fireIntensity;
        to.lastFireRoarMinute = from.lastFireRoarMinute; // v1.5 H20
        to.firstFireMinute = from.firstFireMinute; // v1.7 fire-picture match
        to.structures.clear();
        to.structures.addAll(from.structures);
        to.tools.clear();
        to.tools.addAll(from.tools);
        to.foodStores.clear();
        to.foodStores.addAll(from.foodStores);
        to.salvageMealsLeft = from.salvageMealsLeft;
        to.salvageWaterLitresLeft = from.salvageWaterLitresLeft;
    }

    public static Sim fromJson(String json) {
        return fromJsonMap(Json.parseObject(json));
    }

    public static Sim loadFromFile(Path path) throws IOException {
        return fromJson(new String(Files.readAllBytes(path), StandardCharsets.UTF_8));
    }
}
