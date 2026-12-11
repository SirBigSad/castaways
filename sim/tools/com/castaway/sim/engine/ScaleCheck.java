package com.castaway.sim.engine;
/** The island clock at both speeds, switching between them, and across a save. */
public class ScaleCheck {
    static int bad = 0;
    static void want(String what, long got, long want) {
        System.out.println(what + ": " + got + " (want " + want + ")" + (got == want ? "" : "  <-- WRONG"));
        if (got != want) bad++;
    }
    public static void main(String[] a) {
        long t0 = 1_800_000_000_000L, H = 3_600_000L, D = 24 * H;
        Sim s = Sim.create(7, t0);
        want("new island speed", s.timeScale, 1);
        s.advanceToNow(t0 + D);
        want("real time, after 1 real day", s.elapsedMinutes, 1440);
        s.setTimeScale(t0 + D, Sim.TIME_SCALE);
        want("switching to fast moves nothing", s.elapsedMinutes, 1440);
        s.advanceToNow(t0 + D + H);
        want("fast, +1 real hour", s.elapsedMinutes, 1440 + 600);
        Sim r = Sim.fromJson(s.toJson());
        want("reloaded speed", r.timeScale, Sim.TIME_SCALE);
        r.advanceToNow(t0 + D + 2 * H);
        want("reloaded fast, +1 more hour", r.elapsedMinutes, 1440 + 1200);
        r.setTimeScale(t0 + D + 3 * H, 1);
        want("switching back settles the fast hour first", r.elapsedMinutes, 1440 + 1800);
        r.advanceToNow(t0 + D + 4 * H);
        want("real time again, +1 hour", r.elapsedMinutes, 1440 + 1800 + 60);
        if (bad > 0) { System.out.println("FAIL"); System.exit(1); }
        System.out.println("PASS");
    }
}
