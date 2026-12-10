package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * v1.6 probe for Pedro's first real-device feedback — IMPERIAL UNITS and
 * the ISLAND CLOCK. NOT shipped in the APK — lives in sim/test/.
 *
 * <p>Units: the engine stores SI internally and every string the user
 * reads goes through {@link Units}. Proves the spot checks Pedro named
 * (28°C reads 82°F, 12 km/h reads 7 mph) and that no metric unit string
 * remains in any rendered engine surface (summaries + log lines from a
 * 30-day live run).
 *
 * <p>Clock: the island's time-of-day must BE the device's local
 * time-of-day ({@link Sim#alignClockToDevice()}). Proves the alignment
 * lands the island hour/minute on the device clock, leaves the Day
 * counter untouched, is idempotent, and survives a save/load round
 * trip. (The device clock here is the JVM's default-timezone clock —
 * the same clock the app reads on the phone.)
 *
 * <p>Run: {@code java -cp <classes> com.castaway.sim.engine.ProbeV16Units}
 * and {@code ... ProbeV16Clock}.
 */
public final class ProbeV16Units {

    private static int failures = 0;
    private static final long START_EPOCH = 1795737600000L; // 2026-11-27 08:00 UTC

    public static void main(String[] args) throws Exception {
        spotChecks();
        noMetricStrings();
        System.out.println("\nPROBE DONE — " + (failures == 0 ? "ALL CHECKS PASSED"
                : failures + " CHECK(S) FAILED"));
        if (failures > 0) throw new AssertionError(failures + " probe check(s) failed");
    }

    private static void spotChecks() {
        System.out.println("=== Units spot checks (Pedro's numbers) ===");
        check(Units.fahrenheit(28) == 82, "28C must read 82F, got " + Units.fahrenheit(28));
        check(Units.temp(28).equals("82°F"), "temp(28) must be 82°F, got " + Units.temp(28));
        check(Units.mph(12) == 7, "12 km/h must read 7 mph, got " + Units.mph(12));
        check(Units.wind(12).equals("7 mph"), "wind(12) must be 7 mph, got " + Units.wind(12));
        check(Units.fahrenheit(37) == 99, "37C core temp must read 99F, got " + Units.fahrenheit(37));
        check(Units.rainPerHour(25.4).equals("1.0 in/h"),
                "25.4 mm/h must read 1.0 in/h, got " + Units.rainPerHour(25.4));
        check(Units.gallons(3.785).equals("1.0 gal"),
                "3.785 litres must read 1.0 gal, got " + Units.gallons(3.785));
        check(Units.gallonsWhole(10).equals("3 gal"),
                "10 litres must read 3 gal whole, got " + Units.gallonsWhole(10));
        check(Units.pounds(1).equals("2.2 lb"),
                "1 kg must read 2.2 lb, got " + Units.pounds(1));
        check(Units.feet(1).equals("3.3 ft"),
                "1 m swell must read 3.3 ft, got " + Units.feet(1));
        check(Units.inches(2.54).equals("1 in"),
                "2.54 cm must read 1 in, got " + Units.inches(2.54));
        check(Units.inches(58).equals("23 in"),
                "58 cm fish must read 23 in, got " + Units.inches(58));
    }

    private static void noMetricStrings() {
        System.out.println("=== No metric strings in rendered surfaces (30-day live run) ===");
        Sim sim = Sim.create(20261127L, START_EPOCH);
        sim.advance(30 * Sim.DAY_MINUTES);
        List<String> surfaces = new ArrayList<>();
        surfaces.add(Ocean.summary(sim));
        surfaces.add(sim.water.summary(sim));
        surfaces.add(sim.salt.summary());
        surfaces.add(OutsideWorld.summary(sim));
        surfaces.add(Escape.escapeSummary(sim));
        surfaces.add(sim.knowledge.knowledgeSummary(sim));
        surfaces.add(sim.smallWorld.summary(sim));
        for (EventLog.Entry e : sim.log.entries()) surfaces.add(e.text);
        String[] forbidden = {"°C", "km/h", "mm/h", "litres", " kg", "cm",
                " metres", "metre ", "kilometre", "centimetre", " L/day", " L "};
        int checked = 0;
        for (String s : surfaces) {
            checked++;
            for (String bad : forbidden) {
                check(!s.contains(bad),
                        "metric string '" + bad + "' in rendered surface: " + s);
            }
        }
        System.out.println("  checked " + checked + " rendered surfaces, no metric strings.");
    }

    private static void check(boolean ok, String message) {
        if (!ok) {
            failures++;
            System.out.println("  FAIL: " + message);
        }
    }
}
