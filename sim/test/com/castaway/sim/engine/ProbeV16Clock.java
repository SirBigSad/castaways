package com.castaway.sim.engine;

import java.util.Calendar;
import java.util.Map;

/**
 * v1.6 probe for Pedro's second piece of first-device feedback — the
 * ISLAND CLOCK must match the phone owner's local time. NOT shipped in
 * the APK — lives in sim/test/.
 *
 * <p>Proves, with numbers, that {@link Sim#alignClockToDevice()} lands
 * the island's time-of-day on the device local clock (hour equal, minute
 * within one), leaves the Day counter and the real date untouched, is
 * idempotent, and survives a save/load round trip. The device clock here
 * is the JVM's default-timezone clock — the same clock the app reads on
 * the phone (never a hardcoded timezone, so it follows the owner when
 * they travel). A probe that never aligns keeps offset 0, so existing
 * probe behaviour is unchanged.
 *
 * <p>Run: {@code java -cp <classes> com.castaway.sim.engine.ProbeV16Clock}
 */
public final class ProbeV16Clock {

    private static int failures = 0;
    private static final long START_EPOCH = 1795737600000L; // 2026-11-27 08:00 UTC

    public static void main(String[] args) throws Exception {
        startsAtEight();
        alignsToDeviceClock();
        dayCounterPreserved();
        idempotentAndPersistent();
        System.out.println("\nPROBE DONE — " + (failures == 0 ? "ALL CHECKS PASSED"
                : failures + " CHECK(S) FAILED"));
        if (failures > 0) throw new AssertionError(failures + " probe check(s) failed");
    }

    private static void startsAtEight() {
        Sim sim = Sim.create(20261127L, START_EPOCH);
        check(sim.hourOfDay() == 8, "fresh world must start at 08:00 island time, got " + sim.hourOfDay());
        check(sim.minuteOfDay() == 8 * 60, "fresh minuteOfDay must be 480, got " + sim.minuteOfDay());
        check(sim.clockOffsetMinutes == 0, "fresh offset must be 0, got " + sim.clockOffsetMinutes);
    }

    private static void alignsToDeviceClock() {
        Sim sim = Sim.create(20261127L, START_EPOCH);
        sim.alignClockToDevice();
        Calendar device = Calendar.getInstance();
        int deviceHour = device.get(Calendar.HOUR_OF_DAY);
        int deviceMinute = device.get(Calendar.MINUTE);
        int islandMinutes = sim.minuteOfDay();
        int deviceMinutes = deviceHour * 60 + deviceMinute;
        int diff = Math.abs(islandMinutes - deviceMinutes);
        if (diff > 720) diff = 1440 - diff; // across midnight
        System.out.println("  device local " + deviceHour + ":" + String.format("%02d", deviceMinute)
                + " vs island " + (islandMinutes / 60) + ":" + String.format("%02d", islandMinutes % 60)
                + " (offset " + sim.clockOffsetMinutes + " min)");
        check(sim.hourOfDay() == deviceHour,
                "island hour must equal device local hour: island " + sim.hourOfDay()
                + " vs device " + deviceHour);
        check(diff <= 1, "island minute must be within 1 min of device local time, diff=" + diff);
    }

    private static void dayCounterPreserved() {
        Sim sim = Sim.create(20261127L, START_EPOCH);
        sim.advance(3 * Sim.DAY_MINUTES + 5 * 60); // day 4, 13:00 island time
        long elapsedBefore = sim.elapsedMinutes;
        int dayBefore = (int) (sim.elapsedMinutes / Sim.DAY_MINUTES) + 1;
        sim.alignClockToDevice();
        check(sim.elapsedMinutes == elapsedBefore,
                "alignment must not move elapsed time: " + elapsedBefore + " -> " + sim.elapsedMinutes);
        int dayAfter = (int) (sim.elapsedMinutes / Sim.DAY_MINUTES) + 1;
        check(dayAfter == dayBefore, "Day counter must survive alignment: day " + dayBefore + " -> " + dayAfter);
        // The island time-of-day is now the device's, but the sim still
        // ticks 1:1 in real time: advancing 60 sim-minutes moves the
        // island clock 60 minutes.
        int minuteBefore = sim.minuteOfDay();
        sim.advance(60);
        int moved = (sim.minuteOfDay() - minuteBefore + 1440) % 1440;
        check(moved == 60, "60 sim-minutes must move the island clock 60 minutes, moved " + moved);
    }

    private static void idempotentAndPersistent() throws Exception {
        Sim sim = Sim.create(20261127L, START_EPOCH);
        sim.advance(2 * Sim.DAY_MINUTES);
        sim.alignClockToDevice();
        long offset1 = sim.clockOffsetMinutes;
        sim.alignClockToDevice();
        check(sim.clockOffsetMinutes == offset1,
                "second align must not move the offset: " + offset1 + " -> " + sim.clockOffsetMinutes);
        Map<String, Object> saved = sim.toJsonMap();
        Sim loaded = Sim.fromJsonMap(saved);
        check(loaded.clockOffsetMinutes == offset1,
                "offset must survive save/load: " + offset1 + " -> " + loaded.clockOffsetMinutes);
        check(loaded.minuteOfDay() == sim.minuteOfDay(),
                "island time-of-day must survive save/load");
        // A save that predates the offset key (tolerant default) loads 0.
        saved.remove("clockOffsetMinutes");
        Sim legacy = Sim.fromJsonMap(saved);
        check(legacy.clockOffsetMinutes == 0,
                "legacy save without the key must load offset 0, got " + legacy.clockOffsetMinutes);
    }

    private static void check(boolean ok, String message) {
        if (!ok) {
            failures++;
            System.out.println("  FAIL: " + message);
        }
    }
}
