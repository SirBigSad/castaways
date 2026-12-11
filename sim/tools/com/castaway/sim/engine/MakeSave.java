package com.castaway.sim.engine;

import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * Writes a save of an island old enough to have a second camp with people
 * living at it, for photographing the app's screens: MakeSave seed out.json
 */
public class MakeSave {
    public static void main(String[] a) throws Exception {
        Sim sim = Sim.create(Long.parseLong(a[0]), 1_700_000_000_000L);
        int day = 0;
        for (; day < 6000; day++) {
            sim.advance(Sim.DAY_MINUTES);
            int out = 0;
            for (Person p : sim.people) if (p.alive && !p.departed && Outpost.living(p)) out++;
            if (sim.outpost.hut && out >= 2 && sim.elapsedMinutes - sim.outpost.foundedMinute > 200L * Sim.DAY_MINUTES) {
                // Stop in the middle of the day so the screens show people up and about,
                // and only if they are still out there by then.
                while (sim.hourOfDay() != 11) sim.advance(1);
                out = 0;
                for (Person p : sim.people) if (p.alive && !p.departed && Outpost.living(p)) out++;
                if (out >= 2) break;
            }
        }
        sim.speedAnchorWallMillis = System.currentTimeMillis();
        sim.speedAnchorElapsedMinutes = sim.elapsedMinutes;
        Files.write(Paths.get(a[1]), sim.toJson().getBytes("UTF-8"));
        int alive = 0;
        for (Person p : sim.people) if (p.alive && !p.departed) alive++;
        System.out.println("saved day " + (sim.dayNumber() + 1) + ", " + alive + " alive, second camp at " + sim.outpost.place
                + " (hut " + sim.outpost.hut + ")");
    }
}
