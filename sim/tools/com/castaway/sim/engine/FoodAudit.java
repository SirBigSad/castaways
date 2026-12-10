package com.castaway.sim.engine;
/** Yearly food stocks, store, hunger and what the island held when someone starved. args: years seed */
public final class FoodAudit {
    public static void main(String[] a) throws Exception {
        int years = Integer.parseInt(a[0]);
        Sim sim = Sim.create(Long.parseLong(a[1]), 1795737600000L);
        java.util.Set<Integer> dead = new java.util.HashSet<>();
        for (int y = 1; y <= years; y++) {
            double fish = 0, fruit = 0, shell = 0, store = 0, hunger = 0, pop = 0, hungryDays = 0; int n = 0;
            for (int d = 0; d < 365; d++) {
                sim.advance(Sim.DAY_MINUTES);
                int alive = 0; double h = 0;
                for (Person p : sim.people) {
                    if (p.alive && !p.departed) { alive++; h += p.body.hunger; if (p.body.hunger < 25) hungryDays++; }
                    else if (!p.alive && p.deathCause == Types.DeathCause.STARVATION && dead.add(p.id)) {
                        System.out.printf("  STARVED y%d d%d %s age %d | alive %d fish %.0f fruit %.0f shell %.0f store %.0f fire %s%n", y, d, p.firstName, p.ageYears,
                                sim.aliveCount(), sim.island.resource(Types.Resource.FISH), sim.island.resource(Types.Resource.FRUIT),
                                sim.island.resource(Types.Resource.SHELLFISH), sim.island.totalMeals(sim.elapsedMinutes), sim.island.fireLit);
                    }
                }
                if (alive == 0) continue;
                n++; pop += alive; hunger += h / alive;
                fish += sim.island.resource(Types.Resource.FISH); fruit += sim.island.resource(Types.Resource.FRUIT);
                shell += sim.island.resource(Types.Resource.SHELLFISH); store += sim.island.totalMeals(sim.elapsedMinutes);
            }
            if (n == 0) { System.out.println("y" + y + " empty"); continue; }
            System.out.printf("y%d pop %.1f | fish %.0f fruit %.0f shell %.0f | store %.1f | mean hunger %.0f | hungry person-days %.0f%n",
                    y, pop / n, fish / n, fruit / n, shell / n, store / n, hunger / n, hungryDays);
        }
    }
}
