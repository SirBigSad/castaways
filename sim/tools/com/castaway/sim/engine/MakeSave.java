package com.castaway.sim.engine;

import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * Writes a save of an island old enough to have a second camp with people
 * living at it, for photographing the app's screens: MakeSave out.json seed [seed...]
 * The first seed that gets there within seven years is used.
 */
public class MakeSave {
    public static void main(String[] a) throws Exception {
        Sim kept = null;
        for (int k = 1; k < a.length && kept == null; k++) {
            Sim sim = Sim.create(Long.parseLong(a[k]), 1_700_000_000_000L);
            for (int day = 0; day < 2600; day++) {
                sim.advance(Sim.DAY_MINUTES);
                if (!sim.outpost.hut || out(sim) < 2) continue;
                // Stop in the middle of the day so the screens show people up and about,
                // and only if they are still out there by then.
                while (sim.hourOfDay() != 11) sim.advance(1);
                if (out(sim) >= 2) { kept = sim; break; }
            }
            System.out.println("seed " + a[k] + (kept == null ? ": no occupied second camp in seven years" : ": found"));
            if (kept == null && k == a.length - 1) kept = sim;
        }
        kept.speedAnchorWallMillis = System.currentTimeMillis();
        kept.speedAnchorElapsedMinutes = kept.elapsedMinutes;
        Files.write(Paths.get(a[0]), kept.toJson().getBytes("UTF-8"));
        int alive = 0;
        for (Person p : kept.people) if (p.alive && !p.departed) alive++;
        System.out.println("saved day " + (kept.dayNumber() + 1) + ", " + alive + " alive, second camp at " + kept.outpost.place
                + " (hut " + kept.outpost.hut + ", " + out(kept) + " people there)");
    }

    private static int out(Sim sim) {
        int n = 0;
        for (Person p : sim.people) if (p.alive && !p.departed && Outpost.living(p)) n++;
        return n;
    }
}
