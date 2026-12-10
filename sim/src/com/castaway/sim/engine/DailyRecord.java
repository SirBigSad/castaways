package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * v1.8.11 chunk L (Engine recording) — one immutable per-day snapshot.
 *
 * <p>The new Codex UI needs per-day history the engine never kept: the
 * Replay screen rewinds to a past day (per-person vitals at that day's
 * end) and the Stats dashboard charts island series over time. Until
 * now {@link Sim#daily()} recorded nothing; the {@link EventLog} holds
 * full text for the recent 90 days plus permanent-record categories
 * forever, and the {@link LogArchive} holds one compact
 * {@link LogArchive.DaySummary} per archived day. This class is the
 * third, smallest history: one row per day, island-level numbers plus
 * one {@link PersonDay} per person alive-or-departed at day end.
 *
 * <p>Day numbering is 0-based, day 1 = 0, exactly like
 * {@link LogArchive.DaySummary#day} and {@link Sim#dayNumber()}: a row
 * with {@code day == d} covers sim minutes
 * {@code [d * Sim.DAY_MINUTES, (d + 1) * Sim.DAY_MINUTES)} and is
 * appended by {@link Sim#daily()} when that day ends (at elapsed
 * minute {@code (d + 1) * Sim.DAY_MINUTES}, when
 * {@code Sim.dayNumber()} already reads {@code d + 1}).
 *
 * <p>Per-person vitals reuse the UI's existing conventions
 * (see CodexRoster / CodexSurvivor): health is
 * {@code body.overallHealth()}, water is {@code body.hydration},
 * food is {@code body.hunger} (0–100 need satisfaction, 100 = fully
 * satisfied), morale is {@code mind.morale}, place is the person's
 * {@code location} ({@link Types.Place}).
 *
 * <p>JSON follows the engine's existing pattern (see
 * {@link LogArchive.DaySummary#toJson()} /
 * {@link EventLog.Entry#toJson()}): {@link #toJson()} builds a
 * {@code Map<String, Object>} the {@link Json} writer stringifies, and
 * {@link #fromJson(Map)} reads tolerantly — a missing or malformed
 * field falls back to its default instead of throwing, so an old or
 * hand-edited save loads with a short or empty series rather than
 * failing. No new prose is generated anywhere here: the class stores
 * numbers and ids only; recap text comes verbatim from the log (see
 * {@link Sim#dayRecap(int)}), so the uniqueness rule (no sentence the
 * player reads may ever repeat verbatim) holds by construction.
 */
public final class DailyRecord {

    /** One person's vitals at a day's end. */
    public static final class PersonDay {
        /** Person id (see {@link Person#id}). */
        public final int personId;
        /** {@code body.overallHealth()} at day end, 0–100. */
        public final double health;
        /** {@code body.hydration} at day end, 0–100. */
        public final double water;
        /** {@code body.hunger} at day end, 0–100 (100 = fully fed). */
        public final double food;
        /** {@code body.energy} at day end, 0–100 (fatigue reserve). */
        public final double energy;
        /** {@code mind.morale} at day end, 0–100. */
        public final double morale;
        /** {@code location} at day end. */
        public final Types.Place place;
        /** True when the person was alive at day end. */
        public final boolean alive;
        /** True when the person had sailed away (departed) by day end. */
        public final boolean departed;

        public PersonDay(int personId, double health, double water, double food,
                         double energy, double morale, Types.Place place, boolean alive, boolean departed) {
            this.personId = personId;
            this.health = health;
            this.water = water;
            this.food = food;
            this.energy = energy;
            this.morale = morale;
            this.place = place == null ? Types.Place.BEACH : place;
            this.alive = alive;
            this.departed = departed;
        }

        /** Snapshot of one person at day end; read-only, no RNG. */
        public static PersonDay of(Person p) {
            return new PersonDay(p.id, p.body.overallHealth(), p.body.hydration,
                    p.body.hunger, p.body.energy, p.mind.morale, p.location, p.alive, p.departed);
        }

        public Map<String, Object> toJson() {
            Map<String, Object> m = new HashMap<>();
            m.put("id", personId);
            m.put("health", health);
            m.put("water", water);
            m.put("food", food);
            m.put("energy", energy);
            m.put("morale", morale);
            m.put("place", place.name());
            m.put("alive", alive);
            m.put("departed", departed);
            return m;
        }

        public static PersonDay fromJson(Map<String, Object> m) {
            Types.Place place;
            try {
                place = Types.Place.valueOf(Json.str(m, "place", "BEACH"));
            } catch (IllegalArgumentException ignored) {
                place = Types.Place.BEACH;
            }
            return new PersonDay(
                    Json.integer(m, "id", -1),
                    Json.num(m, "health", 0),
                    Json.num(m, "water", 0),
                    Json.num(m, "food", 0),
                    Json.num(m, "energy", 85),
                    Json.num(m, "morale", 0),
                    place,
                    Json.bool(m, "alive", false),
                    Json.bool(m, "departed", false));
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof PersonDay)) return false;
            PersonDay that = (PersonDay) o;
            return personId == that.personId
                    && Double.compare(health, that.health) == 0
                    && Double.compare(water, that.water) == 0
                    && Double.compare(food, that.food) == 0
                    && Double.compare(energy, that.energy) == 0
                    && Double.compare(morale, that.morale) == 0
                    && place == that.place
                    && alive == that.alive
                    && departed == that.departed;
        }

        @Override
        public int hashCode() {
            return Objects.hash(personId, health, water, food, energy, morale, place, alive, departed);
        }
    }

    /** 0-based day number (day 1 = 0). */
    public final int day;
    /** People alive at day end (see {@link Sim#aliveCount()}). */
    public final int population;
    /** Mean {@code body.overallHealth()} over living people, 0–100 (0 when nobody is alive). */
    public final double avgHealth;
    /** Unspoiled meals in store at day end (see {@link Island#totalMeals(long)}). */
    public final double foodMeals;
    /** Litres of stored drinking water at day end (see {@link Island#storedWaterLitres(long)}). */
    public final double waterLitres;
    /** Mean {@code mind.morale} over living people, 0–100 (0 when nobody is alive). */
    public final double avgMorale;
    /** Deaths logged that day (EventLog "death" entries in the day's minute range). */
    public final int deaths;
    /** Discoveries logged that day (EventLog "discovery" entries in the day's minute range). */
    public final int discoveries;
    /** Structures whose {@code builtMinute} falls in the day's minute range. */
    public final int structuresBuilt;
    /**
     * One {@link PersonDay} per person alive-or-departed at day end,
     * plus anyone who died that day (their last row — see
     * {@link Sim#recordDaily()}). Deceased people get no rows on later
     * days. The list is empty for rows older than the 365-day cap
     * (see {@link Sim#trimDailyPersonRows(List, int)}); the island
     * fields above are kept forever.
     */
    public final List<PersonDay> people;

    public DailyRecord(int day, int population, double avgHealth, double foodMeals,
                       double waterLitres, double avgMorale, int deaths, int discoveries,
                       int structuresBuilt, List<PersonDay> people) {
        this.day = day;
        this.population = population;
        this.avgHealth = avgHealth;
        this.foodMeals = foodMeals;
        this.waterLitres = waterLitres;
        this.avgMorale = avgMorale;
        this.deaths = deaths;
        this.discoveries = discoveries;
        this.structuresBuilt = structuresBuilt;
        this.people = Collections.unmodifiableList(new ArrayList<>(people));
    }

    /** Copy of this row with the per-person rows dropped (island fields unchanged). */
    public DailyRecord withoutPeople() {
        if (people.isEmpty()) return this;
        return new DailyRecord(day, population, avgHealth, foodMeals, waterLitres,
                avgMorale, deaths, discoveries, structuresBuilt, new ArrayList<>());
    }

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        m.put("day", day);
        m.put("population", population);
        m.put("avgHealth", avgHealth);
        m.put("foodMeals", foodMeals);
        m.put("waterLitres", waterLitres);
        m.put("avgMorale", avgMorale);
        m.put("deaths", deaths);
        m.put("discoveries", discoveries);
        m.put("structuresBuilt", structuresBuilt);
        List<Object> ps = new ArrayList<>(people.size());
        for (PersonDay pd : people) ps.add(pd.toJson());
        m.put("people", ps);
        return m;
    }

    public static DailyRecord fromJson(Map<String, Object> m) {
        List<PersonDay> ps = new ArrayList<>();
        for (Object o : Json.list(m, "people")) {
            if (o instanceof Map) {
                @SuppressWarnings("unchecked")
                PersonDay pd = PersonDay.fromJson((Map<String, Object>) o);
                ps.add(pd);
            }
        }
        return new DailyRecord(
                Json.integer(m, "day", 0),
                Json.integer(m, "population", 0),
                Json.num(m, "avgHealth", 0),
                Json.num(m, "foodMeals", 0),
                Json.num(m, "waterLitres", 0),
                Json.num(m, "avgMorale", 0),
                Json.integer(m, "deaths", 0),
                Json.integer(m, "discoveries", 0),
                Json.integer(m, "structuresBuilt", 0),
                ps);
    }

    /** A whole series as JSON (a list of row maps), for {@code Sim.toJsonMap}. */
    public static List<Object> toJsonList(List<DailyRecord> records) {
        List<Object> out = new ArrayList<>(records.size());
        for (DailyRecord r : records) out.add(r.toJson());
        return out;
    }

    /** A whole series from JSON; a missing key loads as an empty series (see {@link Json#list}). */
    public static List<DailyRecord> fromJsonList(List<Object> raw) {
        List<DailyRecord> out = new ArrayList<>(raw.size());
        for (Object o : raw) {
            if (o instanceof Map) {
                @SuppressWarnings("unchecked")
                DailyRecord r = DailyRecord.fromJson((Map<String, Object>) o);
                out.add(r);
            }
        }
        return out;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof DailyRecord)) return false;
        DailyRecord that = (DailyRecord) o;
        return day == that.day
                && population == that.population
                && Double.compare(avgHealth, that.avgHealth) == 0
                && Double.compare(foodMeals, that.foodMeals) == 0
                && Double.compare(waterLitres, that.waterLitres) == 0
                && Double.compare(avgMorale, that.avgMorale) == 0
                && deaths == that.deaths
                && discoveries == that.discoveries
                && structuresBuilt == that.structuresBuilt
                && people.equals(that.people);
    }

    @Override
    public int hashCode() {
        return Objects.hash(day, population, avgHealth, foodMeals, waterLitres,
                avgMorale, deaths, discoveries, structuresBuilt, people);
    }
}
