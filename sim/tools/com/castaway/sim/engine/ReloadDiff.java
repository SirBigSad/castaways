package com.castaway.sim.engine;
public final class ReloadDiff {
    public static void main(String[] a) throws Exception {
        Sim sim = Sim.create(Long.parseLong(a[0]), 1795737600000L);
        sim.advance(Integer.parseInt(a[1]) * Sim.DAY_MINUTES);
        String x = sim.toJson(), y = Sim.fromJson(x).toJson();
        System.out.println(x.length() + " vs " + y.length());
        int i = 0; while (i < Math.min(x.length(), y.length()) && x.charAt(i) == y.charAt(i)) i++;
        System.out.println("A: " + x.substring(Math.max(0, i - 200), Math.min(x.length(), i + 120)));
        System.out.println("B: " + y.substring(Math.max(0, i - 200), Math.min(y.length(), i + 120)));
    }
}
