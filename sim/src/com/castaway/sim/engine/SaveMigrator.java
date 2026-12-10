package com.castaway.sim.engine;

import java.util.List;
import java.util.Map;

/**
 * v1.5 E1 — the save-version check and migrator.
 *
 * <p>Before v1.5 the save carried {@code version = 1} and nobody ever read
 * it: compatibility rested entirely on tolerant defaults in the
 * {@code fromJson} readers. That worked while the new fields were few, but
 * v1.5 adds many (water, disease, sanitation, spoilage, garments, the log
 * archive, …) and tolerance alone gets fragile — a missing key and a key
 * that was deliberately left out start to look the same.
 *
 * <p>The contract from v1.5 on:
 * <ul>
 *   <li>{@link Sim#VERSION} is bumped whenever the save gains fields that
 *       older code would misread, and {@link #migrate(Map)} is the one
 *       place that knows what each older version is missing;</li>
 *   <li>{@code migrate} runs at the top of {@link Sim#fromJsonMap} and
 *       fills in the missing keys explicitly, with the same defaults the
 *       tolerant readers would have used — so the migration is visible,
 *       testable, and identical in effect to the old tolerance path;</li>
 *   <li>a save from a <em>newer</em> version than this build loads
 *       tolerantly (unknown keys are ignored by the readers); it is not
 *       rejected, because rejecting it would strand the user's world on
 *       their phone. It is re-saved at this build's version, so a
 *       downgrade can lose fields the older build never knew — that is
 *       the honest limit of the scheme, and it is why the version is
 *       checked and recorded instead of silently ignored.</li>
 * </ul>
 *
 * <p>Version history (all shipped saves before v1.5 wrote version 1):
 * <ul>
 *   <li><b>1</b> — v1.0.0–v1.4.0. v1.0.0 has no thought keys, no maturity
 *       keys, no dream/mind RNG state, no relationships, no v1.5 system
 *       keys, and no log archive. v1.4.0 has the thought/maturity/v1.4
 *       keys but none of the v1.5 ones. The v1 → v2 branch fills every
 *       key either shape may lack, so both load identically to a native
 *       v2 save;</li>
 *   <li><b>2</b> — v1.5. Adds the v1.5 system keys, the log archive, and
 *       the life-cycle fields;</li>
 *   <li><b>3</b> — v1.6. Adds the v1.6 system keys ({@code escape},
 *       {@code outside}, {@code knowledge}, {@code generations},
 *       {@code customs}, {@code slowSickness}, {@code smallWorld}) and
 *       the two dedicated RNG streams ({@code generationsRngState},
 *       {@code smallWorldRngState}), plus the per-person v1.6 fields
 *       (father/conception-father ids, departed, married/exiled). The
 *       v2 → v3 branch fills every key either shape may lack, so a v1.5
 *       save loads identically to a native v3 save.</li>
 * </ul>
 *
 * <p>Two keys are deliberately <em>not</em> filled in by the migrator,
 * because their absence is meaningful and the readers act on it:
 * {@code garments} (absent ⇒ {@link Clothing#seedArrivalOutfit} dresses
 * the castaway in what they arrived wearing) and
 * {@code mind.personality} (absent ⇒ re-seeded from the cast bio by
 * {@link Person#fromJson}). Filling either with an empty value would
 * silently produce a naked castaway or a blank personality.
 */
public final class SaveMigrator {

    /** The save version this build writes (must equal {@link Sim#VERSION}). */
    public static final int CURRENT_VERSION = 3;

    private SaveMigrator() {}

    /** The version a raw save map claims; missing or unreadable ⇒ 1. */
    public static int readVersion(Map<String, Object> m) {
        return Json.integer(m, "version", 1);
    }

    /**
     * Migrate a raw save map in place to the current version. Returns the
     * version the save came from (1 for every shipped save before v1.5),
     * so the loader can record it — see {@link Sim#loadedVersion}.
     * A save already at (or past) the current version is left alone
     * except for the version stamp itself.
     */
    public static int migrate(Map<String, Object> m) {
        int from = readVersion(m);
        if (from < 1) from = 1;
        if (from == 1) migrateV1ToV2(m);
        if (from <= 2) migrateV2ToV3(m);
        // from > CURRENT_VERSION: a newer save. Unknown keys are ignored
        // by the tolerant readers; nothing to fill. Deliberately no
        // exception — see the class javadoc.
        m.put("version", CURRENT_VERSION);
        return from;
    }

    /** v2 (v1.5) → v3 (v1.6): fill every key a v2 save may lack. */
    private static void migrateV2ToV3(Map<String, Object> m) {
        long seed = Json.lng(m, "seed", 1);
        // Dedicated RNG streams: v2 has only the world/thought/dream/mind
        // streams. The derived states below are exactly what a fresh Sim
        // seeds them to, so a migrated save thinks from the same place a
        // native v3 save would.
        putIfAbsent(m, "generationsRngState", new Rng(seed ^ 0x47454E4552415449L).getState());
        putIfAbsent(m, "smallWorldRngState", new Rng(seed ^ 0x534D4C4C57524E47L).getState());
        // v1.6.2 aliveness: a v2 save has no aliveness stream and no
        // dialogues — the derived state and the empty list are exactly
        // what a fresh v1.6.2 world starts from. (A v1.6.1 save is
        // already version 3, so it skips this branch; its tolerant
        // readers in Sim.fromJsonMap supply the same defaults.)
        putIfAbsent(m, "aliveRngState", new Rng(seed ^ 0x414C495645524E47L).getState());
        // v1.7 love/grief/power: a v2 save has no love RNG stream — the
        // derived state is exactly what a fresh v1.7 world starts from.
        putIfAbsent(m, "loveRngState", new Rng(seed ^ 0x4C4F5645524E47L).getState());
        // v1.7 ends of life: a v2 save has no ends-of-life stream — the
        // derived state is exactly what a fresh v1.7 world starts from.
        putIfAbsent(m, "endsRngState", new Rng(seed ^ 0x454E4453524E47L).getState());
        putIfAbsentList(m, "dialogues");
        // v1.6.2 uniqueness: a v2 save has no used-text set — the empty
        // list is filled from the loaded log entries and archive
        // headlines by Sim.fromJsonMap, exactly as a native save would.
        putIfAbsentList(m, "usedTextHashes");
        // v1.8.12 W8: same tolerant default for the rolling base
        // retirement map (absent -> empty; Sim.fromJsonMap rebuilds it
        // from the loaded log entries).
        putIfAbsentMap(m, "baseLastUsed");
        // v1.6 device-clock alignment: an unaligned world (offset 0).
        putIfAbsent(m, "clockOffsetMinutes", 0L);
        // v1.6 system keys. An absent key loads as the fresh default state
        // in the readers; the empty map makes that explicit here. (For
        // "knowledge" the empty map keeps the day-0 knowers seeded by
        // Sim.create — Knowledge.fromJson returns early on an empty map.)
        putIfAbsentMap(m, "escape");
        putIfAbsentMap(m, "outside");
        putIfAbsentMap(m, "knowledge");
        putIfAbsentMap(m, "generations");
        putIfAbsentMap(m, "customs");
        putIfAbsentMap(m, "slowSickness");
        putIfAbsentMap(m, "smallWorld");

        for (Object o : Json.list(m, "people")) {
            if (!(o instanceof Map)) continue;
            @SuppressWarnings("unchecked")
            Map<String, Object> pm = (Map<String, Object>) o;
            migratePersonV2ToV3(pm);
        }
    }

    /** Per-person keys a v2 save may lack. */
    private static void migratePersonV2ToV3(Map<String, Object> pm) {
        // v1.6 generations: the real father (defaults: unknown).
        putIfAbsent(pm, "fatherId", -1);
        putIfAbsent(pm, "conceptionFatherId", -1);
        // v1.6 escape: departed, fate unknown — not dead, not rescued.
        putIfAbsent(pm, "departed", false);
        putIfAbsent(pm, "departedMinute", -1L);
        // v1.6 customs: married / exiled on the island.
        putIfAbsent(pm, "married", false);
        putIfAbsent(pm, "weddingMinute", -1L);
        putIfAbsent(pm, "exiled", false);
        putIfAbsent(pm, "exileMinute", -1L);
    }

    /** v1 (v1.0.0–v1.4.0) → v2 (v1.5): fill every key a v1 save may lack. */
    private static void migrateV1ToV2(Map<String, Object> m) {
        long seed = Json.lng(m, "seed", 1);
        // RNG streams: v1.0.0 has only the world RNG. The derived states
        // below are exactly what a fresh Sim seeds them to, so a migrated
        // save thinks from the same place a native v2 save would.
        putIfAbsent(m, "thoughtRngState", new Rng(seed ^ 0xA5A55A5A5A5A5A5AL).getState());
        putIfAbsent(m, "dreamRngState", new Rng(seed ^ 0xD9EAD9EAD9EAD9EAL).getState());
        putIfAbsent(m, "mindRngState", new Rng(seed ^ 0x4D494E44524E47L).getState());
        // v1.4 diagnostic counters.
        putIfAbsent(m, "memoryComforts", 0);
        putIfAbsent(m, "resurfaces", 0);
        // v1.4 relationships store; v1.5 water / disease / sanitation /
        // spoilage systems. An absent key loads as the healthy default
        // state in the readers; the empty map makes that explicit here.
        putIfAbsentMap(m, "relationships");
        putIfAbsentMap(m, "water");
        putIfAbsentMap(m, "disease");
        putIfAbsentMap(m, "sanitation");
        putIfAbsentMap(m, "spoilage");
        // v1.5 L5/L10/H19 + X1-X6: faction life, dark deeds, planning,
        // macro. Same treatment — an absent key loads as the fresh default.
        putIfAbsentMap(m, "factionLife");
        putIfAbsentMap(m, "darkDeeds");
        putIfAbsentMap(m, "planning");
        putIfAbsentMap(m, "macro");
        // v1.5 L4: no archive in any v1 save — an empty archive, not a
        // missing one, so the log compactor starts from a known state.
        putIfAbsentList(m, "logArchive");

        for (Object o : Json.list(m, "people")) {
            if (!(o instanceof Map)) continue;
            @SuppressWarnings("unchecked")
            Map<String, Object> pm = (Map<String, Object>) o;
            migratePersonV1ToV2(pm);
        }
    }

    /** Per-person keys a v1 save may lack. */
    private static void migratePersonV1ToV2(Map<String, Object> pm) {
        // v1.1 thoughts (v1.0.0 has none of these).
        Map<String, Object> mind = Json.obj(pm, "mind");
        putIfAbsentList(mind, "thoughts");
        putIfAbsent(mind, "lastThoughtMinute", -100000L);
        putIfAbsent(mind, "despairStreak", 0);
        putIfAbsent(mind, "lastComfortedMinute", -100000L);
        putIfAbsentMap(mind, "lastTriggerMinute");
        // v1.4 episodic memories (v1.3.0 and earlier have none).
        putIfAbsentList(mind, "episodic");
        putIfAbsent(mind, "lastMemoryComfortMinute", -100000L);
        if (pm.containsKey("mind")) {
            // Only write the mind map back if it was there to begin with;
            // Json.obj returns a fresh map for a missing key, and writing
            // that back would invent a mind for a person who has none.
            pm.put("mind", mind);
        }
        // v1.1 maturity cooldowns (v1.0.0 has none).
        putIfAbsent(pm, "partnerId", -1);
        putIfAbsent(pm, "lastArgumentMinute", -100000L);
        putIfAbsent(pm, "lastFightMinute", -100000L);
        putIfAbsent(pm, "lastIntimacyMinute", -100000L);
        putIfAbsent(pm, "lastMourningMinute", -100000L);
        // v1.5 H17: last-practised minutes. Absent (empty) means never
        // practised, which is also the no-decay state.
        putIfAbsentList(pm, "skillLastPracticed");
        // v1.5 H1/H2/H3: life-cycle fields.
        putIfAbsent(pm, "birthDayOfYear", -1);
        putIfAbsent(pm, "milestones", 0);
        putIfAbsent(pm, "cycleStartMinute", -1L);
        putIfAbsent(pm, "conceptionMinute", -1L);
        putIfAbsent(pm, "pregnancyStage", 0);
        // Deliberately NOT filled (see the class javadoc): "garments"
        // (absence seeds the arrival outfit) and "mind.personality"
        // (absence re-seeds from the cast bio).
    }

    private static void putIfAbsent(Map<String, Object> m, String key, Object value) {
        if (!m.containsKey(key)) m.put(key, value);
    }

    private static void putIfAbsentMap(Map<String, Object> m, String key) {
        if (!m.containsKey(key)) m.put(key, new java.util.HashMap<String, Object>());
    }

    private static void putIfAbsentList(Map<String, Object> m, String key) {
        if (!m.containsKey(key)) m.put(key, new java.util.ArrayList<Object>());
    }
}
