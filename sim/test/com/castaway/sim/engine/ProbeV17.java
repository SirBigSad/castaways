package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * v1.7 probe: ends of life, faith/art, making a living, the island's
 * past, night/sleep/senses, love/grief/power deeper, the world beyond
 * one island — plus the two v1.6.2 carry-forwards (talking-with header,
 * first-fire picture) and the standing gates (migration, determinism,
 * uniqueness 0, balance in the v1.6 band).
 *
 * <p>NOT shipped in the APK — lives in sim/test/. Run:
 * {@code cd sim && javac --release 17 -d /tmp/v17probe
 * $(find src test -name '*.java') && java -cp /tmp/v17probe
 * com.castaway.sim.engine.ProbeV17}
 */
public final class ProbeV17 {

    private static final long START_EPOCH = 1795737600000L; // 2026-11-27 08:00 UTC
    private static int failures = 0;

    private static void check(boolean ok, String msg) {
        if (!ok) {
            failures++;
            System.out.println("FAIL: " + msg);
        }
    }

    private static Sim fresh(long seed) {
        return Sim.create(seed, START_EPOCH);
    }

    private static int countLog(Sim sim, String category, String sub) {
        int n = 0;
        for (EventLog.Entry e : sim.log.entries()) {
            if (category.equals(e.category) && (sub == null || e.text.contains(sub))) n++;
        }
        return n;
    }

    private static int countLogAny(Sim sim, String sub) {
        int n = 0;
        for (EventLog.Entry e : sim.log.entries()) {
            if (sub == null || e.text.contains(sub)) n++;
        }
        return n;
    }

    /** Count log entries in a category whose text contains ANY of the
     *  given substrings — for variant-pooled lines, where no single
     *  phrase is in every variant (first love, last words). */
    private static int countLogAnyOf(Sim sim, String category, String... subs) {
        int n = 0;
        for (EventLog.Entry e : sim.log.entries()) {
            if (!category.equals(e.category)) continue;
            for (String sub : subs) {
                if (e.text.contains(sub)) { n++; break; }
            }
        }
        return n;
    }

    public static void main(String[] args) throws Exception {
        endsOfLifeStaged();
        faithArtStaged();
        livelihoodStaged();
        islandPastStaged();
        postExtinction();
        nightSensesStaged();
        loveGriefPowerStaged();
        beyondIslandStaged();
        talkingWithFix();
        firePictureFix();
        migrationAndDeterminism();
        uniqueness();
        liveCountsAndBalance();
        perf();
        System.out.println("\nPROBE DONE — " + (failures == 0 ? "ALL CHECKS PASSED"
                : failures + " CHECK(S) FAILED"));
        if (failures > 0) throw new AssertionError(failures + " probe check(s) failed");
    }

    // ------------------------------------------------------------ group 1

    private static void endsOfLifeStaged() {
        System.out.println("=== (1) Ends of life — staged ===");
        Sim sim = fresh(20261127L);
        Person frank = sim.getPerson(0);
        Person grace = sim.getPerson(6);
        Person daniel = sim.getPerson(5);
        // Two children who can play and be taught.
        Person child1 = new Person(10, "Wren", "Brooks", 5, true, "born on the island",
                "Born on the island.", new Mind(50, 50, 50, 50, 50));
        Person child2 = new Person(11, "Ada", "Brooks", 4, true, "born on the island",
                "Born on the island.", new Mind(50, 50, 50, 50, 50));
        child1.location = Types.Place.BEACH;
        child2.location = Types.Place.BEACH;
        sim.people.add(child1);
        sim.people.add(child2);
        sim.nextPersonId = 12;
        daniel.skills[Types.Skill.FORAGING.ordinal()] = 50;
        daniel.location = Types.Place.BEACH;
        for (int i = 0; i < 60; i++) sim.endsOfLife.tickDaily(sim);
        System.out.println("  play=" + sim.endsOfLife.playEvents + " teaching=" + sim.endsOfLife.teachingEvents);
        check(sim.endsOfLife.playEvents > 0, "children play (0 in 60 days)");
        check(sim.endsOfLife.teachingEvents > 0, "children are taught a skill (0 in 60 days)");
        check(child1.skill(Types.Skill.FORAGING) > 0, "being taught grows the skill for real");
        // A teenager: rebellion and first love.
        Person teen = new Person(12, "Noor", "Park", 15, true, "born on the island",
                "Born on the island.", new Mind(50, 50, 50, 50, 50));
        teen.location = Types.Place.BEACH;
        sim.people.add(teen);
        sim.nextPersonId = 13;
        Person maya = sim.getPerson(1);
        teen.changeAffinity(1, 60);
        maya.changeAffinity(12, 40);
        sim.endsOfLife.beginFirstLove(sim, teen, maya);
        check(sim.endsOfLife.firstLoves == 1, "first love begins (staged)");
        check(countLogAnyOf(sim, EventLog.SOCIAL, "fallen in love",
                "keeps finding reasons to be wherever", "in love for the first time") >= 1,
                "first love is logged (any variant)");
        for (int i = 0; i < 200; i++) sim.endsOfLife.tickDaily(sim);
        System.out.println("  rebellions=" + sim.endsOfLife.rebellions + " firstLoves=" + sim.endsOfLife.firstLoves);
        check(sim.endsOfLife.rebellions > 0, "teenagers rebel (0 in 200 days)");
        // Old age: dementia, frailty, caregiving, last words.
        sim.endsOfLife.advanceDementia(sim, frank);
        sim.endsOfLife.advanceDementia(sim, frank);
        sim.endsOfLife.advanceDementia(sim, frank);
        check(sim.endsOfLife.dementiaOf(frank) == 3, "dementia reaches stage 3 (staged)");
        check(sim.endsOfLife.dementiaOnsets == 1 && sim.endsOfLife.dementiaAdvances == 2,
                "dementia counters count onset + advances");
        sim.endsOfLife.stateFor(frank.id).frailty = 55;
        sim.endsOfLife.tickDaily(sim);
        Person carer = sim.endsOfLife.caregiverOf(sim, frank);
        check(carer != null, "a frail, confused elder gets a caregiver");
        check(sim.endsOfLife.caregivingStarts >= 1, "caregiving is counted");
        sim.die(frank, Types.DeathCause.OLD_AGE, "died in their sleep, of old age, at 63");
        sim.endsOfLife.tickDaily(sim);
        check(sim.endsOfLife.lastWordsCount == 1, "an old death gets last words");
        check(countLogAnyOf(sim, EventLog.SOCIAL, "last words",
                "Tell them I was all right", "asked for water", "sounds like home",
                "Do not be sad") >= 1, "last words are logged (any variant)");
        String summary = sim.endsOfLife.summary(sim, grace);
        check(summary != null, "person-page summary never throws");
        System.out.println("  dementia/frailty/caregiving/last-words all staged OK");
    }

    // ------------------------------------------------------------ group 2

    private static void faithArtStaged() {
        System.out.println("=== (2) Faith / art / beauty — staged ===");
        Sim sim = fresh(20261127L);
        Person rosa = sim.getPerson(4);
        Person daniel = sim.getPerson(5);
        rosa.mind.personality.faith = 85;
        rosa.mind.personality.prayer = 80;
        daniel.skills[Types.Skill.TOOL_MAKING.ordinal()] = 50;
        for (int i = 0; i < 120; i++) sim.faithArt.tickDaily(sim);
        System.out.println("  prayers=" + sim.faithArt.prayers + " carvings=" + sim.faithArt.carvingsMade
                + " instruments=" + sim.faithArt.instrumentsMade + " jewelry=" + sim.faithArt.jewelryMade
                + " songs=" + sim.faithArt.songs + " dances=" + sim.faithArt.dances
                + " omens=" + sim.faithArt.omens + " doubts=" + sim.faithArt.doubts);
        check(sim.faithArt.prayers > 0, "the faithful pray (0 in 120 days)");
        check(sim.faithArt.carvingsMade > 0, "carving happens (0 in 120 days)");
        check(sim.faithArt.instrumentsMade > 0, "an instrument is made (0 in 120 days)");
        check(sim.faithArt.jewelryMade > 0, "shell jewellery is made (0 in 120 days)");
        check(sim.faithArt.songs > 0, "the camp sings (0 in 120 days)");
        // Doubt follows a death.
        sim.die(sim.getPerson(3), Types.DeathCause.ASTHMA, "died of an asthma attack");
        for (int i = 0; i < 60; i++) sim.faithArt.tickDaily(sim);
        check(sim.faithArt.doubts > 0, "a death makes someone doubt (0 in 60 days after a death)");
        // A shrine, built where someone died.
        Person grace = sim.getPerson(6);
        sim.faithArt.buildShrine(sim, grace, Types.Place.BEACH, "Kevin died here");
        check(sim.faithArt.shrinesBuilt == 1, "shrine built (staged)");
        check(sim.faithArt.isSacred(Types.Place.BEACH), "the ground is sacred after a shrine");
        boolean shrineStruct = false;
        for (Structure s : sim.island.structures) if (s.type == Types.StructureType.SHRINE) shrineStruct = true;
        check(shrineStruct, "a shrine is a real structure on the camp page");
        check(!sim.faithArt.frontLine(sim).isEmpty(), "front line says something once there is art");
        System.out.println("  prayer/doubt/shrine/carving/song all staged OK");
    }

    // ------------------------------------------------------------ group 3

    private static void livelihoodStaged() {
        System.out.println("=== (3) Making a living — staged ===");
        Sim sim = fresh(20261127L);
        Person daniel = sim.getPerson(5);
        // Bone tier: meat in the stores means bones.
        sim.island.foodStores.add(new FoodItem(Types.FoodKind.MEAT, 3, Long.MAX_VALUE));
        sim.livelihood.tickDaily(sim);
        check(sim.livelihood.boneAvailable, "butchered meat makes bone available");
        check(sim.livelihood.bestTier(sim) == Livelihood.Tier.BONE, "best tier is bone once bone is available");
        Tool stone = new Tool(Types.ToolType.SHARP_STONE, 5, "made by Daniel");
        sim.livelihood.noteToolMade(sim, daniel, stone);
        check(stone.description.contains("(bone)"), "a tool records its tier in its description");
        check(sim.livelihood.toolsByTierBone == 1, "bone tools are counted");
        // Metal tier: scrap spends one per metal tool.
        sim.livelihood.metalScrap = 2;
        check(sim.livelihood.bestTier(sim) == Livelihood.Tier.METAL, "scrap metal unlocks the metal tier");
        Tool metal = new Tool(Types.ToolType.WOODEN_SPEAR, 5, "made by Daniel");
        sim.livelihood.noteToolMade(sim, daniel, metal);
        check(sim.livelihood.metalScrap == 1, "a metal tool spends one scrap");
        check(metal.description.contains("(metal)"), "a metal tool says so");
        check(sim.livelihood.toolTierFactor(sim) > 1.3, "metal tier lifts tool-making success");
        // Kiln and pots.
        sim.island.addResource(Types.Resource.CLAY, 50);
        Person frank = sim.getPerson(0);
        frank.skills[Types.Skill.SHELTER_BUILDING.ordinal()] = 50;
        for (int i = 0; i < 120; i++) sim.livelihood.tickDaily(sim);
        System.out.println("  kilns=" + sim.livelihood.kilnsBuilt + " pots=" + sim.livelihood.pots
                + " ropes=" + sim.livelihood.ropesMade + " soap=" + sim.livelihood.soap
                + " candles=" + sim.livelihood.candles + " leather=" + sim.livelihood.leatherMade);
        check(sim.livelihood.kilnsBuilt == 1, "a kiln is built (0 in 120 days)");
        check(sim.livelihood.pots > 0, "pots are fired (0 in 120 days)");
        check(sim.livelihood.ropesMade > 0, "rope is made (0 in 120 days)");
        boolean ropeTool = false;
        for (Tool t : sim.island.tools) if (t.type == Types.ToolType.ROPE) ropeTool = true;
        check(ropeTool, "made rope is a real camp tool");
        // Farming: plant, grow, harvest, save seed.
        int plotsBefore = sim.livelihood.plots.size();
        sim.livelihood.plantPlot(sim);
        check(sim.livelihood.plots.size() == plotsBefore + 1, "a plot is planted (staged)");
        Livelihood.Plot plot = sim.livelihood.plots.get(sim.livelihood.plots.size() - 1);
        plot.growth = 100;
        double mealsBefore = sim.island.totalMeals(sim.elapsedMinutes);
        sim.livelihood.harvestPlot(sim, plot);
        check(sim.livelihood.harvests >= 1, "a grown plot is harvested");
        check(sim.livelihood.seedStock >= 2, "seed is kept back from the harvest");
        check(sim.island.totalMeals(sim.elapsedMinutes) > mealsBefore, "the harvest is real food in the stores");
        check(!plot.planted && plot.fertility < 80, "a harvest spends the soil");
        // A pet pig. Pigs are seeded from the population structure by
        // WildlifePopulations.tickDaily (via syncPigsFromStructure) in
        // live play — calling smallWorld.tickDaily alone on a fresh sim
        // never seeds them, so seed explicitly here.
        sim.smallWorld.ensurePigsSeeded(sim);
        check(!sim.smallWorld.pigs.isEmpty(), "pigs exist to tame");
        SmallWorld.Pig pig = sim.smallWorld.pigs.get(0);
        sim.smallWorld.namePig(sim, pig, frank, "Bristle");
        for (int i = 0; i < 300; i++) sim.livelihood.tickDaily(sim);
        System.out.println("  petsTamed=" + sim.livelihood.petsTamed + " petPigs=" + sim.livelihood.petPigs);
        check(sim.livelihood.petsTamed >= 1, "a named pig is tamed (0 in 300 days)");
        System.out.println("  tiers/kiln/farm/pets all staged OK");
    }

    // ------------------------------------------------------------ group 4

    private static void islandPastStaged() {
        System.out.println("=== (4) Island's past — staged ===");
        Sim sim = fresh(20261127L);
        // The predecessor's message, revealed a line at a time.
        sim.islandPast.predecessorCampFound = true;
        sim.islandPast.nextMessageMinute = 0;
        sim.islandPast.tickDaily(sim);
        check(sim.islandPast.messageLinesRevealed == 1, "the first message line is revealed");
        check(countLog(sim, EventLog.DISCOVERY, "Day one. The boat is gone") == 1,
                "the message line is logged verbatim in the log");
        for (int i = 0; i < 40; i++) {
            sim.islandPast.nextMessageMinute = sim.elapsedMinutes;
            sim.islandPast.tickDaily(sim);
        }
        check(sim.islandPast.messageLinesRevealed == IslandPast.PREDECESSOR_MESSAGE.length,
                "the whole message is revealed, line by line");
        check(countLogAny(sim, "My name is Elias") == 1, "the predecessor has a name, read once");
        // Ruins and wreck pieces: rare rolls, so loop the daily tick directly.
        sim.elapsedMinutes = 50L * Sim.DAY_MINUTES;
        for (int i = 0; i < 3000 && !sim.islandPast.ruinsFound; i++) sim.islandPast.tickDaily(sim);
        check(sim.islandPast.ruinsFound, "ruins are found (0 in 3000 daily ticks)");
        check(countLog(sim, EventLog.DISCOVERY, "ruins") >= 1 || countLog(sim, EventLog.DISCOVERY, "old stone") >= 1,
                "the ruins are logged as a discovery");
        for (int i = 0; i < 3000 && sim.islandPast.wreckPiecesFound < IslandPast.WRECK_PIECES.length; i++) {
            sim.islandPast.tickDaily(sim);
        }
        check(sim.islandPast.wreckPiecesFound == IslandPast.WRECK_PIECES.length,
                "the wreck's story is pieced together whole, got " + sim.islandPast.wreckPiecesFound + " of 6");
        check(countLogAny(sim, "MARISOL") >= 1, "the boat's name is recovered");
        check(sim.islandPast.carvingsDiscovered > 0, "old carvings are found");
        check(sim.islandPast.bonesFound > 0, "old bones are found");
        check(sim.islandPast.bonesBuried > 0, "old bones are buried");
        check(!sim.islandPast.frontLine(sim).isEmpty(), "front line tells the island's past");
        System.out.println("  ruins=" + sim.islandPast.ruinsDiscovered + " carvings=" + sim.islandPast.carvingsDiscovered
                + " bones=" + sim.islandPast.bonesFound + "/" + sim.islandPast.bonesBuried
                + " wreckPieces=" + sim.islandPast.wreckPiecesFound);
    }

    private static void postExtinction() {
        System.out.println("=== (4b) The island after the last person dies ===");
        Sim sim = fresh(20261127L);
        sim.advance(10 * Sim.DAY_MINUTES);
        for (Person p : new ArrayList<>(sim.people)) {
            if (p.alive) sim.die(p, Types.DeathCause.ILLNESS, "died of a fever that would not break");
        }
        check(sim.aliveCount() == 0, "everyone is dead (staged extinction)");
        int logBefore = sim.log.size();
        long elapsedBefore = sim.elapsedMinutes;
        sim.advance(30 * Sim.DAY_MINUTES);
        check(sim.elapsedMinutes == elapsedBefore + 30L * Sim.DAY_MINUTES,
                "the sim keeps ticking after the last death");
        check(sim.log.size() > logBefore, "the island keeps being logged after the last death");
        check(sim.islandPast.daysAfterLastDeath == 30, "30 days after the end are recorded, got "
                + sim.islandPast.daysAfterLastDeath);
        check(countLog(sim, EventLog.DAILY, "No one is left") >= 1, "the post-extinction log says so plainly");
        System.out.println("  30 days after extinction: log +" + (sim.log.size() - logBefore)
                + " entries, daysAfterLastDeath=" + sim.islandPast.daysAfterLastDeath);
    }

    // ------------------------------------------------------------ group 5

    private static void nightSensesStaged() {
        System.out.println("=== (5) Night / sleep / senses — staged ===");
        Sim sim = fresh(20261127L);
        Person frank = sim.getPerson(0);
        // Night watch: set the clock to 22:00 (minute 0 is 08:00).
        sim.elapsedMinutes = 14 * 60;
        sim.nightSenses.tickHourly(sim);
        check(sim.nightSenses.watchNights == 1, "a night watch starts at 22:00");
        check(sim.nightSenses.lastWatcherId >= 0, "the watcher is a real person");
        Person watcher = sim.getPerson(sim.nightSenses.lastWatcherId);
        check(watcher != null && watcher.alive, "the watcher is alive");
        // The watch rotates: the same person does not watch two nights running.
        sim.elapsedMinutes = 14 * 60 + Sim.DAY_MINUTES;
        sim.nightSenses.tickHourly(sim);
        check(sim.nightSenses.lastWatcherId != watcher.id || sim.nightSenses.watchNights == 1,
                "the watch rotates to someone else the next night");
        // Insomnia: a troubled person in the small hours.
        frank.mind.stress = 90;
        sim.elapsedMinutes = 15 * 60; // 23:00
        for (int i = 0; i < 500; i++) sim.nightSenses.tickHourly(sim);
        System.out.println("  insomnia=" + sim.nightSenses.insomniaEvents + " nightSounds=" + sim.nightSenses.nightSounds);
        check(sim.nightSenses.insomniaEvents > 0, "a stressed person lies awake (0 in 500 night hours)");
        check(sim.nightSenses.nightSounds > 0, "the night is heard (0 in 500 night hours)");
        // Deafness with age.
        frank.ageYears = 80;
        for (int i = 0; i < 100; i++) sim.nightSenses.tickDaily(sim);
        check(sim.nightSenses.hearingLossOf(frank) > 0, "hearing fades with age");
        // Sleep debt: three short nights bring exhaustion.
        frank.body.sleep = 10;
        for (int i = 0; i < 5; i++) {
            frank.body.sleep = 10;
            sim.nightSenses.tickDaily(sim);
        }
        check(sim.nightSenses.exhaustionFromDebt >= 1, "three short nights bring exhaustion");
        // Smell and sound of places: deterministic, no flicker.
        String beachA = NightSenses.atmosphere(sim, Types.Place.BEACH);
        String beachB = NightSenses.atmosphere(sim, Types.Place.BEACH);
        check(!beachA.isEmpty() && beachA.equals(beachB), "a place reads the same all day (no flicker)");
        Set<String> seen = new HashSet<>();
        for (Types.Place place : Types.Place.values()) seen.add(NightSenses.atmosphere(sim, place));
        check(seen.size() >= 6, "places smell and sound different from each other, got " + seen.size() + " distinct");
        System.out.println("  watch/insomnia/debt/deafness/atmosphere all staged OK");
    }

    // ------------------------------------------------------------ group 6

    private static void loveGriefPowerStaged() {
        System.out.println("=== (6) Love / grief / power — staged ===");
        Sim sim = fresh(20261127L);
        Person frank = sim.getPerson(0);
        Person rosa = sim.getPerson(4);
        frank.changeAffinity(4, 60);
        rosa.changeAffinity(0, 60);
        for (int i = 0; i < 300; i++) sim.loveGriefPower.tickDaily(sim);
        System.out.println("  courtshipsStarted=" + sim.loveGriefPower.courtshipsStarted
                + " completed=" + sim.loveGriefPower.courtshipsCompleted);
        check(sim.loveGriefPower.courtshipsStarted > 0, "courtship starts (0 in 300 days)");
        // Force a courtship to the asking, then to yes.
        LoveGriefPower.Courtship c = null;
        for (LoveGriefPower.Courtship cc : sim.loveGriefPower.courtships) { c = cc; break; }
        if (c != null) {
            Person a = sim.getPerson(c.aId);
            Person b = sim.getPerson(c.bId);
            a.changeAffinity(b.id, 80);
            b.changeAffinity(a.id, 80);
            c.stage = 3;
            for (int i = 0; i < 100 && sim.loveGriefPower.courtships.contains(c); i++) {
                sim.loveGriefPower.tickDaily(sim);
            }
            check(!sim.loveGriefPower.courtships.contains(c), "a courtship completes");
            check(a.partnerId == b.id && b.partnerId == a.id, "completion sets the partnership both ways");
            check(sim.loveGriefPower.courtshipsCompleted >= 1, "completion is counted");
        }
        // Unrequited love.
        Sim sim2 = fresh(7L);
        Person maya2 = sim2.getPerson(1);
        Person daniel2 = sim2.getPerson(5);
        daniel2.partnerId = 0; // Daniel is taken, by someone else
        maya2.changeAffinity(5, 70);
        daniel2.changeAffinity(1, 5);
        for (int i = 0; i < 200; i++) sim2.loveGriefPower.tickDaily(sim2);
        System.out.println("  unrequited=" + sim2.loveGriefPower.unrequitedLoves);
        check(sim2.loveGriefPower.unrequitedLoves >= 1, "unrequited love pines (0 in 200 days)");
        // Demagogue.
        Person marcus = sim.getPerson(8);
        marcus.skills[Types.Skill.LEADERSHIP.ordinal()] = 70;
        marcus.mind.extraversion = 90;
        for (int i = 0; i < 200; i++) sim.loveGriefPower.tickDaily(sim);
        System.out.println("  demagogue=" + sim.loveGriefPower.demagogueId + " speeches=" + sim.loveGriefPower.speeches);
        check(sim.loveGriefPower.demagogueId == 8, "a loud leader becomes the camp's voice");
        check(sim.loveGriefPower.speeches > 0, "the demagogue speaks");
        // Scapegoating after a death.
        sim.die(sim.getPerson(3), Types.DeathCause.ASTHMA, "died of an asthma attack");
        for (int i = 0; i < 200; i++) sim.loveGriefPower.tickDaily(sim);
        System.out.println("  scapegoatings=" + sim.loveGriefPower.scapegoatings);
        check(sim.loveGriefPower.scapegoatings > 0, "a bad death finds a scapegoat (0 in 200 days)");
        // Justice after a trial: forgive or revenge, exactly once per trial.
        Customs.Trial trial = new Customs.Trial(0, 8, "theft", "strong", sim.elapsedMinutes);
        trial.resolvedMinute = sim.elapsedMinutes;
        trial.verdict = "guilty";
        sim.customs.trialRecord().add(trial);
        int before = sim.loveGriefPower.forgiven + sim.loveGriefPower.revenges;
        sim.loveGriefPower.tickDaily(sim);
        sim.loveGriefPower.tickDaily(sim);
        int after = sim.loveGriefPower.forgiven + sim.loveGriefPower.revenges;
        check(after == before + 1, "one justice choice per trial, got " + (after - before));
        // Exile and return, marked.
        sim.customs.exileReturns = 1;
        Person tyler = sim.getPerson(7);
        tyler.exileMinute = 1000;
        tyler.exiled = false;
        sim.loveGriefPower.tickDaily(sim);
        check(sim.loveGriefPower.exileReturnsMarked == 1, "an exile's return is marked");
        System.out.println("  courtship/unrequited/demagogue/scapegoat/justice/return all staged OK");
    }

    // ------------------------------------------------------------ group 7

    private static void beyondIslandStaged() {
        System.out.println("=== (7) World beyond one island — staged ===");
        Sim sim = fresh(20261127L);
        sim.elapsedMinutes = 40L * Sim.DAY_MINUTES;
        sim.island.storm = false;
        sim.island.rainMmPerHour = 0;
        for (int i = 0; i < 1000 && !sim.beyondIsland.secondIslandSighted; i++) sim.beyondIsland.tickDaily(sim);
        check(sim.beyondIsland.secondIslandSighted, "the second island is sighted (0 in 1000 days)");
        // Canoe: a skilled builder, after the sighting.
        Person daniel = sim.getPerson(5);
        daniel.skills[Types.Skill.TOOL_MAKING.ordinal()] = 50;
        for (int i = 0; i < 1000 && !sim.beyondIsland.canoeBuilt; i++) sim.beyondIsland.tickDaily(sim);
        check(sim.beyondIsland.canoeBuilt, "a canoe is built (0 in 1000 days)");
        boolean canoeStruct = false;
        for (Structure s : sim.island.structures) if (s.type == Types.StructureType.CANOE) canoeStruct = true;
        check(canoeStruct, "the canoe is a real structure on the beach");
        for (int i = 0; i < 1000 && sim.beyondIsland.tripsTaken == 0; i++) sim.beyondIsland.tickDaily(sim);
        check(sim.beyondIsland.tripsTaken > 0, "canoe trips happen (0 in 1000 days)");
        System.out.println("  trips=" + sim.beyondIsland.tripsTaken + " mealsFromTrips=" + sim.beyondIsland.mealsFromTrips);
        // Strangers: rare, so loop the daily tick directly.
        sim.elapsedMinutes = 130L * Sim.DAY_MINUTES;
        for (int i = 0; i < 3000 && sim.beyondIsland.strangersArrived == 0; i++) sim.beyondIsland.tickDaily(sim);
        check(sim.beyondIsland.strangersArrived > 0, "strangers arrive from the far island (0 in 3000 days)");
        check(sim.beyondIsland.arrivals.size() == sim.beyondIsland.strangersArrived,
                "arrivals are recorded by person id");
        Person stranger = sim.getPerson(sim.beyondIsland.arrivals.get(0));
        check(stranger != null && stranger.alive, "a stranger is a real living person in the sim");
        check("castaway from the far island".equals(stranger.background), "a stranger carries their origin");
        check(!sim.beyondIsland.frontLine(sim).isEmpty(), "front line tells the world beyond");
        System.out.println("  sighting/canoe/trips/strangers all staged OK");
    }

    // ------------------------------------------------------------ carry-forwards

    private static void talkingWithFix() {
        System.out.println("=== Carry-forward: 'Talking with' names the dialogue's own partner ===");
        Sim sim = fresh(20261127L);
        sim.advance(30 * Sim.DAY_MINUTES);
        int checked = 0;
        int withDialogue = 0;
        for (Person p : sim.people) {
            if (!p.alive || p.ageYears == 0) continue;
            List<Dialogue> recent = Aliveness.recentDialogues(sim, p.id, 1);
            Person partner = Aliveness.talkingPartner(sim, p);
            if (recent.isEmpty()) {
                // No recent dialogue: the header falls back to the companion (or none).
                Person companion = Aliveness.companionNow(sim, p);
                check(partner == companion, "no dialogue => talking partner is the companion");
                checked++;
                continue;
            }
            withDialogue++;
            Dialogue d = recent.get(0);
            int otherId = d.speakerId == p.id ? d.listenerId : d.speakerId;
            check(partner != null && partner.id == otherId,
                    "talking partner is the newest dialogue's other party (got "
                    + (partner == null ? "null" : partner.firstName) + ", dialogue is with "
                    + sim.getPerson(otherId).firstName + ")");
            // Every exchange shown under that header is with that partner only.
            for (Dialogue shown : Aliveness.recentDialoguesWith(sim, p.id, partner.id, 3)) {
                check((shown.speakerId == p.id && shown.listenerId == partner.id)
                        || (shown.speakerId == partner.id && shown.listenerId == p.id),
                        "a shown exchange has a third voice in it");
            }
            checked++;
        }
        System.out.println("  checked " + checked + " people, " + withDialogue + " with a recent dialogue");
        check(withDialogue > 0, "the 30-day run has dialogues to check against");
    }

    private static void firePictureFix() {
        System.out.println("=== Carry-forward: first-fire picture matches the text ===");
        // NOTE: PictureBook.eventSubject (the mapper itself) imports
        // Android classes, so it cannot compile into this pure-Java
        // probe — its contract is verified in the Robolectric harness
        // (eventSubject("first fire") -> "First fire", relight -> null).
        // What this probe verifies is the other half of the contract:
        // the ENGINE's log text is unambiguous, so the mapper CAN tell
        // a first fire from a relight — only the first line says
        // "first fire", every later one says "again".
        // Live: advance until fires are lit, and check the log itself.
        Sim sim = fresh(20261127L);
        sim.advance(10 * Sim.DAY_MINUTES);
        List<EventLog.Entry> fires = new ArrayList<>();
        for (EventLog.Entry e : sim.log.entries()) {
            if (EventLog.FIRE.equals(e.category) && e.text.contains("got a fire going")) fires.add(e);
        }
        check(!fires.isEmpty(), "fires are lit in a 10-day run");
        if (!fires.isEmpty()) {
            check(fires.get(0).text.contains("first fire"),
                    "the FIRST fire line says it is the first fire, got: " + fires.get(0).text);
            check(fires.get(0).text.contains("everyone gathered"),
                    "the first fire line says everyone gathered, got: " + fires.get(0).text);
            int relights = 0;
            for (int i = 1; i < fires.size(); i++) {
                check(fires.get(i).text.contains("again"),
                        "a later fire line says it is a relight, got: " + fires.get(i).text);
                check(!fires.get(i).text.contains("first fire"),
                        "a relight line must NOT say 'first fire', got: " + fires.get(i).text);
                relights++;
            }
            System.out.println("  fires lit=" + fires.size() + " (1 first + " + relights + " relights)");
            check(sim.island.firstFireMinute >= 0, "firstFireMinute is recorded");
        }
    }

    // ------------------------------------------------------------ standing gates

    private static void migrationAndDeterminism() throws Exception {
        System.out.println("=== Migration (v1.6.2 save) + determinism ===");
        Sim sim = fresh(20261127L);
        sim.advance(30 * Sim.DAY_MINUTES);
        String json = sim.toJson();
        // A v1.6.2-shaped save: strip the seven v1.7 keys + firstFireMinute.
        Map<String, Object> m = Json.parseObject(json);
        for (String k : new String[]{"endsOfLife", "faithArt", "livelihood", "islandPast",
                "nightSenses", "loveGriefPower", "beyondIsland"}) m.remove(k);
        Map<String, Object> island = Json.obj(m, "island");
        island.remove("firstFireMinute");
        Sim loaded = Sim.fromJsonMap(m);
        check(loaded.loadedVersion == 3, "a v1.6.2-shaped save still loads as version 3");
        check(loaded.endsOfLife.playEvents == 0 && loaded.faithArt.prayers == 0
                && loaded.livelihood.pots == 0 && loaded.islandPast.wreckPiecesFound == 0
                && loaded.nightSenses.watchNights == 0 && loaded.loveGriefPower.speeches == 0
                && loaded.beyondIsland.tripsTaken == 0,
                "v1.7 systems start empty on a v1.6.2 save");
        check(loaded.island.firstFireMinute == -1, "firstFireMinute defaults to never-lit on a v1.6.2 save");
        loaded.advance(Sim.DAY_MINUTES);
        check(loaded.aliveCount() > 0, "a migrated save advances a day");
        String reSaved = loaded.toJson();
        Sim reloaded = Sim.fromJson(reSaved);
        check(reloaded.endsOfLife.playEvents == loaded.endsOfLife.playEvents
                && reloaded.livelihood.plots.size() == loaded.livelihood.plots.size(),
                "v1.7 state round-trips through save/load");
        // Determinism: twin runs, byte-identical.
        Sim a = fresh(42L);
        a.advance(30 * Sim.DAY_MINUTES);
        Sim b = fresh(42L);
        b.advance(30 * Sim.DAY_MINUTES);
        check(a.toJson().equals(b.toJson()), "twin 30-day runs are byte-identical");
        System.out.println("  migration + determinism OK");
    }

    private static void uniqueness() {
        System.out.println("=== Uniqueness (0 exact duplicates, 5 seeds x 30d) ===");
        long[] seeds = {20261127L, 20261128L, 20261129L, 20261130L, 20261131L};
        for (long seed : seeds) {
            Sim sim = fresh(seed);
            sim.advance(30 * Sim.DAY_MINUTES);
            Set<Long> logKeys = new HashSet<>();
            int logDups = 0;
            for (EventLog.Entry e : sim.log.entries()) {
                if (!logKeys.add(Phrasing.keyHash(sim, e.text))) logDups++;
            }
            Set<Long> thoughtKeys = new HashSet<>();
            int thoughtDups = 0;
            for (Person p : sim.people) {
                for (Thought t : p.mind.thoughts) {
                    if (!thoughtKeys.add(Phrasing.keyHash(sim, t.text))) thoughtDups++;
                }
            }
            Set<Long> lineKeys = new HashSet<>();
            int lineDups = 0;
            for (Dialogue d : sim.dialogues) {
                for (String line : d.lines) {
                    if (!lineKeys.add(Phrasing.keyHash(sim, line))) lineDups++;
                }
            }
            System.out.println("  seed " + seed + ": log=" + sim.log.size() + " logDups=" + logDups
                    + " thoughtDups=" + thoughtDups + " dialogueLineDups=" + lineDups);
            check(logDups == 0, "log repeats on seed " + seed + " (" + logDups + ")");
            check(thoughtDups == 0, "thought repeats on seed " + seed + " (" + thoughtDups + ")");
            check(lineDups == 0, "dialogue-line repeats on seed " + seed + " (" + lineDups + ")");
        }
    }

    private static void liveCountsAndBalance() {
        System.out.println("=== Live counts (6 seeds x 365d) + balance ===");
        long[] seeds = {20261127L, 7L, 42L, 99L, 1234L, 555L};
        int aliveTotal = 0;
        int wipes = 0;
        int prayers = 0, songs = 0, carvings = 0, nightSounds = 0, watchNights = 0, insomnia = 0;
        int dementia = 0, plots = 0, harvests = 0, ruins = 0, wreck = 0, sightings = 0;
        int trips = 0, strangers = 0, courtships = 0, speeches = 0;
        int ropes = 0, soap = 0, candles = 0, leather = 0, kilns = 0, pots = 0, pets = 0;
        for (long seed : seeds) {
            Sim sim = fresh(seed);
            sim.advance(365 * Sim.DAY_MINUTES);
            int alive = sim.aliveCount();
            aliveTotal += alive;
            if (alive == 0) wipes++;
            prayers += sim.faithArt.prayers;
            songs += sim.faithArt.songs;
            carvings += sim.faithArt.carvingsMade;
            nightSounds += sim.nightSenses.nightSounds;
            watchNights += sim.nightSenses.watchNights;
            insomnia += sim.nightSenses.insomniaEvents;
            dementia += sim.endsOfLife.dementiaOnsets;
            plots += sim.livelihood.plots.size();
            harvests += sim.livelihood.harvests;
            ruins += sim.islandPast.ruinsDiscovered;
            wreck += sim.islandPast.wreckPiecesFound;
            sightings += sim.beyondIsland.sightings;
            trips += sim.beyondIsland.tripsTaken;
            strangers += sim.beyondIsland.strangersArrived;
            courtships += sim.loveGriefPower.courtshipsStarted;
            speeches += sim.loveGriefPower.speeches;
            ropes += sim.livelihood.ropesMade;
            soap += sim.livelihood.soap;
            candles += sim.livelihood.candles;
            leather += sim.livelihood.leatherMade;
            kilns += sim.livelihood.kilnsBuilt;
            pots += sim.livelihood.pots;
            pets += sim.livelihood.petsTamed;
            System.out.println("  seed " + seed + ": alive=" + alive + "/" + sim.people.size()
                    + " prayers=" + sim.faithArt.prayers + " songs=" + sim.faithArt.songs
                    + " plots=" + sim.livelihood.plots.size() + " harvests=" + sim.livelihood.harvests
                    + " ruins=" + sim.islandPast.ruinsDiscovered + " wreck=" + sim.islandPast.wreckPiecesFound
                    + " trips=" + sim.beyondIsland.tripsTaken + " strangers=" + sim.beyondIsland.strangersArrived
                    + " ropes=" + sim.livelihood.ropesMade + " kilns=" + sim.livelihood.kilnsBuilt
                    + " pots=" + sim.livelihood.pots + " soap=" + sim.livelihood.soap
                    + " candles=" + sim.livelihood.candles + " leather=" + sim.livelihood.leatherMade
                    + " pets=" + sim.livelihood.petsTamed);
        }
        double meanAlive = aliveTotal / (double) seeds.length;
        System.out.println("  365d mean alive=" + String.format("%.2f", meanAlive) + " (v1.6 band 5-8), wipes=" + wipes);
        System.out.println("  totals: prayers=" + prayers + " songs=" + songs + " carvings=" + carvings
                + " nightSounds=" + nightSounds + " watchNights=" + watchNights + " insomnia=" + insomnia
                + " dementiaOnsets=" + dementia + " plots=" + plots + " harvests=" + harvests
                + " ruins=" + ruins + " wreckPieces=" + wreck + " sightings=" + sightings
                + " trips=" + trips + " strangers=" + strangers + " courtships=" + courtships
                + " speeches=" + speeches + " ropes=" + ropes + " soap=" + soap + " candles=" + candles
                + " leather=" + leather + " kilns=" + kilns + " pots=" + pots + " pets=" + pets);
        check(meanAlive >= 5 && meanAlive <= 8, "365d survival stays in the v1.6 band (5-8), got " + meanAlive);
        check(wipes <= 1, "no more than 1 wipe in 6 seeds, got " + wipes);
        check(prayers > 0, "prayer fires in live play");
        check(songs > 0, "song fires in live play");
        check(carvings > 0, "carving fires in live play");
        check(nightSounds > 0, "night sounds fire in live play");
        check(watchNights > 0, "the night watch fires in live play");
        check(insomnia > 0, "insomnia fires in live play");
        check(dementia > 0, "dementia onsets in live play");
        check(plots > 0, "farming plots are planted in live play");
        check(harvests > 0, "harvests happen in live play");
        check(ruins > 0, "ruins are found in live play");
        check(wreck > 0, "wreck pieces are found in live play");
        check(sightings > 0, "the second island is sighted in live play");
        check(courtships > 0, "courtship starts in live play");
        check(speeches > 0, "demagogue speeches happen in live play");
        // v1.7 livelihood fix: the craft gates were unreachable from
        // zero skills / meat never in the stores, so rope, kilns, pots,
        // soap, candles and leather were all zero in live play. The
        // gates are reachable now — these totals prove the camp
        // actually makes a living, not just farms.
        check(ropes > 0, "rope is made in live play");
        check(kilns > 0, "a kiln is built in live play");
        check(pots > 0, "pots are fired in live play");
        check(pets > 0, "a pet pig is tamed in live play");
        // Trips and strangers are rarer; reported, not asserted.
        System.out.println("  (trips=" + trips + " and strangers=" + strangers + " in live play — reported, not gated)");
        // 30-day balance: 10 seeds, quick.
        int alive30 = 0;
        int wipes30 = 0;
        long[] seeds30 = {20261127L, 7L, 42L, 99L, 1234L, 555L, 11L, 13L, 17L, 23L};
        for (long seed : seeds30) {
            Sim sim = fresh(seed);
            sim.advance(30 * Sim.DAY_MINUTES);
            alive30 += sim.aliveCount();
            if (sim.aliveCount() == 0) wipes30++;
        }
        System.out.println("  30d mean alive=" + String.format("%.2f", alive30 / 10.0) + " (v1.6.2 baseline 9.5), wipes=" + wipes30);
        check(wipes30 == 0, "no 30-day wipes, got " + wipes30);
    }

    private static void perf() {
        System.out.println("=== Perf: 24h catch-up ===");
        Sim sim = fresh(20261127L);
        sim.advance(30 * Sim.DAY_MINUTES);
        long t0 = System.nanoTime();
        sim.advance(Sim.DAY_MINUTES);
        long ms = (System.nanoTime() - t0) / 1_000_000;
        System.out.println("  24h catch-up on a 30-day world: " + ms + " ms");
        check(ms < 1000, "24h catch-up is fast (<1000 ms), got " + ms + " ms");
    }
}
