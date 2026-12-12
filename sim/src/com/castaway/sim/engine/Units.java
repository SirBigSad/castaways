package com.castaway.sim.engine;

/**
 * Display units (v1.6, Pedro's first real-device feedback: imperial
 * throughout).
 *
 * <p>The engine stores SI internally — Celsius, km/h, millimetres,
 * litres, kilograms, metres, centimetres — and every one of those
 * fields stays SI. Only the strings the user reads go through here,
 * at the point of formatting: temperatures in Fahrenheit, wind in mph,
 * rain in inches per hour, water in gallons, salt in pounds, swell in
 * feet, fish in inches. Blood pressure (mmHg) and blood sugar (mg/dL)
 * are already US medical units and are left alone; knots stay knots.
 *
 * <p>One class so the engine's own summaries and the Android UI format
 * the same number the same way (28°C is 82°F and 12 km/h is 7 mph in
 * both). Pure Java, no Android imports.
 */
public final class Units {

    private Units() { }

    /** Celsius to Fahrenheit, rounded to a whole degree. */
    public static int fahrenheit(double celsius) {
        return (int) Math.round(celsius * 9.0 / 5.0 + 32);
    }

    /** "82°F". */
    public static String temp(double celsius) {
        return fahrenheit(celsius) + "°F";
    }

    /** km/h to mph, rounded to a whole mile per hour. */
    public static int mph(double kmh) {
        return (int) Math.round(kmh * 0.621371);
    }

    /** "7 mph". */
    public static String wind(double kmh) {
        return mph(kmh) + " mph";
    }

    /** Millimetres per hour to inches per hour, one decimal. */
    public static String rainPerHour(double mmPerHour) {
        return String.format(java.util.Locale.US, "%.1f", mmPerHour / 25.4) + " in/h";
    }

    /** Litres to gallons, one decimal ("3.4 gal"). */
    public static String gallons(double litres) {
        return String.format(java.util.Locale.US, "%.1f", litres * 0.264172) + " gal";
    }

    /** Litres to whole gallons ("3 gal"). */
    public static String gallonsWhole(double litres) {
        return (int) Math.round(litres * 0.264172) + " gal";
    }

    /** Kilograms to pounds, one decimal ("2.2 lb"). */
    public static String pounds(double kg) {
        return String.format(java.util.Locale.US, "%.1f", kg * 2.20462) + " lb";
    }

    /** Metres to feet, one decimal ("1.6 ft"). */
    public static String feet(double metres) {
        double ft = metres * 3.28084;
        return (ft >= 10 || Math.abs(ft - Math.round(ft)) < 0.05 ? Long.toString(Math.round(ft)) : String.format(java.util.Locale.US, "%.1f", ft)) + " ft";
    }

    /** Centimetres to whole inches ("23 in"). */
    public static String inches(double cm) {
        return (int) Math.round(cm / 2.54) + " in";
    }
}
