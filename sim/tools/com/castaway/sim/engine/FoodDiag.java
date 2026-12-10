package com.castaway.sim.engine;
/** Daily view of a stretch: stocks, store, hunger, what people are doing. args: seed fromDay toDay step */
public final class FoodDiag {
    public static void main(String[] a) throws Exception {
        Sim sim = Sim.create(Long.parseLong(a[0]), 1795737600000L);
        int from = Integer.parseInt(a[1]), to = Integer.parseInt(a[2]), step = Integer.parseInt(a[3]);
        sim.advance(from * Sim.DAY_MINUTES);
        for (int d = from; d <= to; d += step) {
            java.util.Map<String,Integer> act = new java.util.TreeMap<>();
            double h = 0; int alive = 0;
            for (int s = 0; s < step * 24; s++) {
                sim.advance(60);
                if (sim.hourOfDay() < 6 || sim.hourOfDay() > 19) continue;
                for (Person p : sim.people) if (p.alive && !p.departed && p.ageYears >= 13) act.merge(p.activity.name(), 1, Integer::sum);
            }
            for (Person p : sim.people) if (p.alive && !p.departed) { alive++; h += p.body.hunger; }
            int food = 0, nothing = 0;
            for (EventLog.Entry e : sim.log.since(sim.elapsedMinutes - step * 1440L)) if (EventLog.FOOD.equals(e.category)) { food++; }
            System.out.printf("d%d alive %d hunger %.0f store %.0f | wFISH %.0f wREEF %.0f wMUD %.0f rFISH %.0f fruit %.0f shell %.0f | storm %s sea %d rain %.1f | %s%n",
                    d + step, alive, alive == 0 ? 0 : h / alive, sim.island.totalMeals(sim.elapsedMinutes),
                    sim.wildlifePopulations.total(Types.Wildlife.FISH), sim.wildlifePopulations.total(Types.Wildlife.REEF_FISH), sim.wildlifePopulations.total(Types.Wildlife.MUDFISH),
                    sim.island.resource(Types.Resource.FISH), sim.island.resource(Types.Resource.FRUIT), sim.island.resource(Types.Resource.SHELLFISH),
                    sim.island.storm, (int) Ocean.seaState(sim), sim.island.rainMmPerHour, act);
        }
    }
}
