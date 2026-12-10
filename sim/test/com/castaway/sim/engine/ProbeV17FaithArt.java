package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * v1.7 group 2 probe: faith, art and beauty (FaithArt).
 *
 * <p>Staged checks (each system forced to fire), live counts (6 seeds x
 * 365d, same shape as ProbeV17's live section), faith-change and art
 * persistence checks, save/load + old-save migration, determinism,
 * a uniqueness spot check, and a 24h catch-up timing. Run:
 * {@code cd sim && javac --release 17 -d /tmp/v17fa \
 * $(find src test -name '*.java') && java -cp /tmp/v17fa \
 * com.castaway.sim.engine.ProbeV17FaithArt}
 *
 * <p>NOT shipped in the APK — lives in sim/test/.
 */
public final class ProbeV17FaithArt {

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

    public static void main(String[] args) throws Exception {
        stagedCarving();
        stagedInstrument();
        stagedDance();
        stagedDoubt();
        stagedShrineEffects();
        stagedBirthSacred();
        stagedFactionAndMyth();
        liveCountsAndBalance();
        saveLoadAndDeterminism();
        uniquenessSpotCheck();
        perf();
        System.out.println("\nPROBE DONE — " + (failures == 0 ? "ALL CHECKS PASSED"
                : failures + " CHECK(S) FAILED"));
        if (failures > 0) throw new AssertionError(failures + " probe check(s) failed");
    }

    // ------------------------------------------------------------ staged

    private static void stagedCarving() {
        System.out.println("=== staged: carving at year-1 skill ===");
        Sim sim = fresh(20261127L);
        Person daniel = sim.getPerson(5);
        Person maya = sim.getPerson(1);
        // Year-1 live TOOL_MAKING tops out near 10; the old gate (20)
        // never fired. At skill 5-6 carving must happen.
        daniel.skills[Types.Skill.TOOL_MAKING.ordinal()] = 5;
        maya.skills[Types.Skill.TOOL_MAKING.ordinal()] = 6;
        for (int i = 0; i < 200; i++) sim.faithArt.tickDaily(sim);
        System.out.println("  carvings=" + sim.faithArt.carvingsMade
                + " objects=" + sim.faithArt.carvings.size()
                + " danielToolMaking=" + String.format("%.1f", daniel.skill(Types.Skill.TOOL_MAKING))
                + " knowledgeLevel=" + String.format("%.1f",
                        sim.knowledge.level(daniel.id, Knowledge.Craft.TOOL_MAKING)));
        check(sim.faithArt.carvingsMade > 0, "carving fires at skill 3 (0 in 120 days)");
        check(sim.faithArt.carvings.size() == sim.faithArt.carvingsMade,
                "every carving persists as an object");
        check(sim.knowledge.level(daniel.id, Knowledge.Craft.TOOL_MAKING) > 0,
                "carving moves tool-making knowledge");
        check(sim.faithArt.summary(sim, daniel).contains("carved"),
                "person page names what the carver carved");
    }

    private static void stagedInstrument() {
        System.out.println("=== staged: instrument at year-1 skill ===");
        Sim sim = fresh(20261127L);
        Person daniel = sim.getPerson(5);
        Person maya = sim.getPerson(1);
        daniel.skills[Types.Skill.TOOL_MAKING.ordinal()] = 8;
        maya.skills[Types.Skill.TOOL_MAKING.ordinal()] = 8;
        for (int i = 0; i < 200; i++) sim.faithArt.tickDaily(sim);
        System.out.println("  instruments=" + sim.faithArt.instrumentsMade
                + " objects=" + sim.faithArt.instruments.size()
                + " hasDrum=" + sim.faithArt.hasDrum());
        check(sim.faithArt.instrumentsMade > 0, "an instrument is made at skill 8 (0 in 120 days)");
        check(sim.faithArt.instruments.size() == sim.faithArt.instrumentsMade,
                "every instrument persists as an object");
    }

    private static void stagedDance() {
        System.out.println("=== staged: dance on a full belly ===");
        Sim sim = fresh(20261127L);
        // A full store: 30 meals that never spoil. The old 20-meal gate
        // fired twice a year; surplus (meals > people) must dance.
        sim.island.foodStores.add(new FoodItem(Types.FoodKind.MEAT, 30, Long.MAX_VALUE));
        for (int i = 0; i < 60; i++) sim.faithArt.tickDaily(sim);
        int joined = 0;
        for (int n : sim.faithArt.dancesJoined.values()) joined += n;
        System.out.println("  dances=" + sim.faithArt.dances + " participations=" + joined);
        check(sim.faithArt.dances > 0, "the camp dances on a full belly (0 in 60 days)");
        check(joined > 0, "dances record who joined");
    }

    private static void stagedDoubt() {
        System.out.println("=== staged: doubt after a death ===");
        Sim sim = fresh(20261127L);
        Map<Integer, Double> faithBefore = new HashMap<>();
        for (Person p : sim.people) faithBefore.put(p.id, p.mind.personality.faith);
        sim.die(sim.getPerson(3), Types.DeathCause.ASTHMA, "died of an asthma attack");
        sim.advance(14 * Sim.DAY_MINUTES);
        Person rosa = sim.getPerson(4);
        boolean someoneFell = false;
        for (Person p : sim.people) {
            Double start = faithBefore.get(p.id);
            if (start != null && p.alive && p.mind.personality.faith < start - 1) someoneFell = true;
        }
        System.out.println("  doubts=" + sim.faithArt.doubts
                + " rosaFaith=" + (int) (double) faithBefore.get(4) + "->" + (int) rosa.mind.personality.faith
                + " lastDoubter=" + (sim.faithArt.lastDoubterId < 0 ? "none"
                        : sim.getPerson(sim.faithArt.lastDoubterId).firstName));
        check(sim.faithArt.doubts > 0, "a death makes someone doubt (0 in 14 days after a death)");
        check(someoneFell, "doubt moves someone's faith down");
        // Hardship doubt: no recent death, hope very low, faith high, and
        // no prayer to lift hope back up (prayer set low for the test).
        Sim sim2 = fresh(20261128L);
        Person grace = sim2.getPerson(6);
        grace.mind.hope = 5;
        grace.mind.personality.prayer = 10;
        for (int i = 0; i < 200; i++) sim2.faithArt.tickDaily(sim2);
        System.out.println("  hardship doubts=" + sim2.faithArt.doubts);
        check(sim2.faithArt.doubts > 0, "sustained hardship makes someone doubt (0 in 200 days at hope 5)");
    }

    private static void stagedShrineEffects() {
        System.out.println("=== staged: shrine built, tended, and felt ===");
        Sim sim = fresh(20261127L);
        Person grace = sim.getPerson(6);
        sim.faithArt.buildShrine(sim, grace, Types.Place.BEACH, "Kevin died here");
        check(sim.faithArt.shrinesBuilt == 1, "shrine built (staged)");
        check(sim.faithArt.isSacred(Types.Place.BEACH), "the ground is sacred after a shrine");
        check(sim.faithArt.hasShrineAt(sim, Types.Place.BEACH), "a shrine stands at the beach");
        check(sim.faithArt.summary(sim, grace).contains("shrine"), "builder's page names the shrine");
        // Standing at a shrine lifts hope: a low-faith person (no prayer)
        // at the beach, 200 shrine days, hope must climb well past 50.
        Person daniel = sim.getPerson(5);
        daniel.mind.personality.faith = 30;
        daniel.mind.personality.prayer = 10;
        daniel.mind.hope = 50;
        daniel.location = Types.Place.BEACH;
        for (int i = 0; i < 200; i++) sim.faithArt.tickDaily(sim);
        System.out.println("  shrinesTended=" + sim.faithArt.shrinesTended
                + " danielHope=50->" + (int) daniel.mind.hope);
        check(sim.faithArt.shrinesTended > 0, "shrines are tended (0 in 200 days)");
        check(daniel.mind.hope > 65, "standing at a shrine lifts hope (50->" + (int) daniel.mind.hope + ")");
    }

    private static void stagedBirthSacred() {
        System.out.println("=== staged: a birth makes ground sacred ===");
        Sim sim = fresh(20261127L);
        Person hannah = sim.getPerson(2);
        Person baby = new Person(10, "Wren", "Brooks", 0, true, "born on the island",
                "Born on the island.", new Mind(50, 50, 50, 50, 50));
        baby.motherId = hannah.id;
        baby.ageDays = 0;
        baby.location = Types.Place.BEACH;
        hannah.location = Types.Place.BEACH;
        sim.people.add(baby);
        sim.nextPersonId = 11;
        for (int i = 0; i < 10; i++) sim.faithArt.tickDaily(sim);
        System.out.println("  sacred=" + sim.faithArt.sacredPlaces);
        check(sim.faithArt.isSacred(Types.Place.BEACH), "the birthplace becomes sacred ground");
        check("Wren was born here".equals(sim.faithArt.sacredReason(Types.Place.BEACH)),
                "the sacred reason names the baby");
    }

    private static void stagedFactionAndMyth() {
        System.out.println("=== staged: shrine feeds myth and faction ===");
        Sim sim = fresh(20261127L);
        Person grace = sim.getPerson(6);
        Person rosa = sim.getPerson(4);
        // A faction Grace belongs to.
        Faction f = new Faction(0, "The Beach Crew", 0);
        f.active = true;
        f.memberIds.add(grace.id);
        sim.factions.add(f);
        // Kevin (a founder) dies; Rosa loved him enough to build.
        rosa.changeAffinity(3, 50);
        sim.die(sim.getPerson(3), Types.DeathCause.ASTHMA, "died of an asthma attack");
        for (int i = 0; i < 30; i++) sim.faithArt.tickDaily(sim);
        System.out.println("  shrinesBuilt=" + sim.faithArt.shrinesBuilt
                + " venerationOf(Kevin)=" + sim.generations.myth.venerationOf(3)
                + " (the shrine alone adds 5; the death itself is scored by Myth.daily, not here)");
        check(sim.faithArt.shrinesBuilt >= 1, "a shrine is built for the dead founder");
        check(sim.generations.myth.venerationOf(3) >= 5,
                "a founder's shrine raises veneration");
        // Faction saying: build directly (the daily path needs a faction
        // member as builder; Grace is one).
        sim.faithArt.buildShrine(sim, grace, Types.Place.COVE, "Frank died here");
        check(f.beliefs.contains("honour the dead"), "the builder's faction takes up 'honour the dead'");
    }

    // ------------------------------------------------------------ live

    private static void liveCountsAndBalance() {
        System.out.println("=== Live counts (6 seeds x 365d) + balance ===");
        long[] seeds = {20261127L, 7L, 42L, 99L, 1234L, 555L};
        int aliveTotal = 0, wipes = 0;
        int prayers = 0, doubts = 0, omens = 0, shrines = 0, tended = 0;
        int carvings = 0, songs = 0, dances = 0, instruments = 0, jewelry = 0;
        int faithChanged = 0, faithPeople = 0;
        for (long seed : seeds) {
            Sim sim = fresh(seed);
            Map<Integer, Double> faithStart = new HashMap<>();
            for (Person p : sim.people) faithStart.put(p.id, p.mind.personality.faith);
            sim.advance(365 * Sim.DAY_MINUTES);
            int alive = sim.aliveCount();
            aliveTotal += alive;
            if (alive == 0) wipes++;
            prayers += sim.faithArt.prayers;
            doubts += sim.faithArt.doubts;
            omens += sim.faithArt.omens;
            shrines += sim.faithArt.shrinesBuilt;
            tended += sim.faithArt.shrinesTended;
            carvings += sim.faithArt.carvingsMade;
            songs += sim.faithArt.songs;
            dances += sim.faithArt.dances;
            instruments += sim.faithArt.instrumentsMade;
            jewelry += sim.faithArt.jewelryMade;
            for (Person p : sim.people) {
                Double start = faithStart.get(p.id);
                if (start == null) continue;
                faithPeople++;
                if (Math.abs(p.mind.personality.faith - start) >= 2) faithChanged++;
            }
            // Art objects persist: the kept lists match the counters.
            check(sim.faithArt.carvings.size() == sim.faithArt.carvingsMade,
                    "seed " + seed + ": carvings kept == carvings made");
            check(sim.faithArt.instruments.size() == sim.faithArt.instrumentsMade,
                    "seed " + seed + ": instruments kept == instruments made");
            check(sim.faithArt.jewelry.size() == sim.faithArt.jewelryMade,
                    "seed " + seed + ": jewellery worn == jewellery made");
            System.out.println("  seed " + seed + ": alive=" + alive + "/" + sim.people.size()
                    + " prayers=" + sim.faithArt.prayers + " doubts=" + sim.faithArt.doubts
                    + " omens=" + sim.faithArt.omens + " shrines=" + sim.faithArt.shrinesBuilt
                    + " tended=" + sim.faithArt.shrinesTended
                    + " carvings=" + sim.faithArt.carvingsMade + " songs=" + sim.faithArt.songs
                    + " dances=" + sim.faithArt.dances + " instr=" + sim.faithArt.instrumentsMade
                    + " jewelry=" + sim.faithArt.jewelryMade
                    + " sacred=" + sim.faithArt.sacredPlaces.size());
        }
        double meanAlive = aliveTotal / (double) seeds.length;
        System.out.println("  365d mean alive=" + String.format("%.2f", meanAlive)
                + " (v1.6 band 5-8), wipes=" + wipes);
        System.out.println("  totals: prayers=" + prayers + " doubts=" + doubts + " omens=" + omens
                + " shrines=" + shrines + " tended=" + tended + " carvings=" + carvings
                + " songs=" + songs + " dances=" + dances + " instr=" + instruments
                + " jewelry=" + jewelry);
        System.out.println("  faith moved >=2 points for " + faithChanged + "/" + faithPeople + " founders");
        check(meanAlive >= 5 && meanAlive <= 8,
                "365d survival stays in the v1.6 band (5-8), got " + meanAlive);
        check(wipes <= 1, "no more than 1 wipe in 6 seeds, got " + wipes);
        check(prayers > 0, "prayer fires in live play");
        check(doubts > 0, "doubt fires in live play");
        check(shrines > 0, "shrines are built in live play");
        check(tended > 0, "shrines are tended in live play");
        check(carvings > 0, "carving fires in live play");
        check(songs > 0, "song fires in live play");
        check(dances > 0, "dance fires in live play");
        check(instruments > 0, "instruments are made in live play");
        check(jewelry > 0, "shell jewellery is made in live play");
        check(faithChanged > 0, "faith changes over a live year");
    }

    // ------------------------------------------------------------ persistence

    private static void saveLoadAndDeterminism() {
        System.out.println("=== Save/load + determinism ===");
        Sim sim = fresh(20261127L);
        sim.advance(30 * Sim.DAY_MINUTES);
        String json = sim.toJson();
        Sim reloaded = Sim.fromJson(json);
        check(reloaded.faithArt.prayers == sim.faithArt.prayers, "prayers survive save/load");
        check(reloaded.faithArt.carvingsMade == sim.faithArt.carvingsMade, "carvings survive save/load");
        check(reloaded.faithArt.carvings.size() == sim.faithArt.carvings.size(), "carving objects survive save/load");
        check(reloaded.faithArt.sacredPlaces.equals(sim.faithArt.sacredPlaces), "sacred places survive save/load");
        check(reloaded.faithArt.songsSung.equals(sim.faithArt.songsSung), "songs-sung survives save/load");
        // The reloaded world keeps advancing identically (RNG state kept).
        String before = reloaded.toJson();
        reloaded.advance(Sim.DAY_MINUTES);
        Sim sim2 = fresh(20261127L);
        sim2.advance(30 * Sim.DAY_MINUTES);
        sim2.advance(Sim.DAY_MINUTES);
        check(reloaded.toJson().equals(sim2.toJson()), "save/load keeps the world identical a day on");
        // A v1.6.2 save (no faithArt key, no faithArtRngState) loads with
        // tolerant defaults and advances.
        Map<String, Object> old = Json.parseObject(json);
        old.remove("faithArt");
        old.remove("faithArtRngState");
        Sim oldLoaded = Sim.fromJsonMap(old);
        check(oldLoaded.faithArt.prayers == 0 && oldLoaded.faithArt.carvingsMade == 0,
                "a v1.6.2 save loads with no faith/art yet");
        oldLoaded.advance(Sim.DAY_MINUTES);
        System.out.println("  migration + determinism OK");
        // Determinism: two fresh sims, same seed, same JSON at 30d.
        Sim a = fresh(99L);
        Sim b = fresh(99L);
        a.advance(30 * Sim.DAY_MINUTES);
        b.advance(30 * Sim.DAY_MINUTES);
        check(a.toJson().equals(b.toJson()), "same seed gives byte-identical JSON at 30d");
        System.out.println("  determinism OK");
    }

    private static void uniquenessSpotCheck() {
        System.out.println("=== Uniqueness spot check (1 seed x 30d) ===");
        Sim sim = fresh(20261127L);
        sim.advance(30 * Sim.DAY_MINUTES);
        Set<String> seen = new HashSet<>();
        int dups = 0;
        for (EventLog.Entry e : sim.log.entries()) {
            if (e.text == null) continue;
            if (!seen.add(e.text)) dups++;
        }
        System.out.println("  log entries=" + sim.log.size() + " exact-duplicate texts=" + dups);
        check(dups == 0, "no exact-duplicate log text in 30 days (got " + dups + ")");
    }

    private static void perf() {
        System.out.println("=== Perf: 24h catch-up ===");
        Sim sim = fresh(20261127L);
        sim.advance(30 * Sim.DAY_MINUTES);
        long t0 = System.nanoTime();
        sim.advance(Sim.DAY_MINUTES);
        long ms = (System.nanoTime() - t0) / 1_000_000;
        System.out.println("  24h catch-up on a 30-day world: " + ms + " ms");
        check(ms < 5000, "24h catch-up stays fast (" + ms + " ms)");
    }
}
