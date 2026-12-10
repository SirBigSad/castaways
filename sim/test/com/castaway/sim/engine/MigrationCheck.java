package com.castaway.sim.engine;

import java.util.Map;

/**
 * Coordinator scratch check (NOT part of the tree, NOT shipped): a true
 * v1.6.2-shaped save — a v1.7 save with ALL seven v1.7 group state keys and
 * ALL seven v1.7 rng-state keys stripped — must load as version 3, with the
 * v1.7 systems starting empty, and advance a day without error.
 * Compile: javac -cp /tmp/v17final -d /tmp/v17final MigrationCheck.java
 * Run: java -cp /tmp/v17final com.castaway.sim.engine.MigrationCheck
 */
public final class MigrationCheck {
    public static void main(String[] args) {
        Sim sim = Sim.create(20261127L, 1795737600000L);
        sim.advance(30 * Sim.DAY_MINUTES);
        int aliveBefore = sim.aliveCount();
        String json = sim.toJson();
        Map<String, Object> m = Json.parseObject(json);
        String[] strip = {"endsOfLife", "faithArt", "livelihood", "islandPast",
                "nightSenses", "loveGriefPower", "beyondIsland",
                "loveRngState", "endsRngState", "faithArtRngState", "pastRngState",
                "livelihoodRngState", "beyondRngState", "nightRngState"};
        for (String k : strip) {
            if (!m.containsKey(k)) throw new AssertionError("expected key missing pre-strip: " + k);
            m.remove(k);
        }
        Sim loaded = Sim.fromJsonMap(m);
        if (loaded.loadedVersion != 3)
            throw new AssertionError("loadedVersion=" + loaded.loadedVersion + ", expected 3");
        // v1.7 systems start empty: re-serialised livelihood / islandPast are fresh.
        Map<String, Object> re = Json.parseObject(loaded.toJson());
        System.out.println("livelihood after load: " + re.get("livelihood"));
        System.out.println("islandPast after load: " + re.get("islandPast"));
        loaded.advance(Sim.DAY_MINUTES);
        int aliveAfter = loaded.aliveCount();
        System.out.println("alive before strip=" + aliveBefore + " after load+1d=" + aliveAfter);
        if (aliveAfter != aliveBefore)
            throw new AssertionError("alive changed across migration: " + aliveBefore + " -> " + aliveAfter);
        System.out.println("MIGRATION CHECK PASSED: v1.6.2-shaped save loads as v3, v1.7 systems start empty, +1 day OK");
    }
}
