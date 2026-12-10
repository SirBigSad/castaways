package com.castaway.sim.engine;
/** Save, reload, run both on: the reloaded world must stay identical. args: seed days more */
public final class ReloadCheck {
    static String sha(String s) throws Exception {
        byte[] h = java.security.MessageDigest.getInstance("SHA-256").digest(s.getBytes("UTF-8"));
        StringBuilder sb = new StringBuilder(); for (int k = 0; k < 6; k++) sb.append(String.format("%02x", h[k])); return sb.toString();
    }
    public static void main(String[] a) throws Exception {
        Sim sim = Sim.create(Long.parseLong(a[0]), 1795737600000L);
        sim.advance(Integer.parseInt(a[1]) * Sim.DAY_MINUTES);
        String saved = sim.toJson();
        Sim re = Sim.fromJson(saved);
        boolean rt = saved.equals(re.toJson());
        System.out.println("round-trip identical: " + rt);
        if (!rt) System.exit(1);
        int more = Integer.parseInt(a[2]);
        for (int d = 1; d <= more; d++) {
            sim.advance(Sim.DAY_MINUTES); re.advance(Sim.DAY_MINUTES);
            String x = sim.toJson(), y = re.toJson();
            if (!x.equals(y)) { System.out.println("DIVERGED on day +" + d + " " + sha(x) + " vs " + sha(y)); 
                int i = 0; while (i < Math.min(x.length(), y.length()) && x.charAt(i) == y.charAt(i)) i++;
                System.out.println("  near: " + x.substring(Math.max(0, i - 120), Math.min(x.length(), i + 80)).replace('\n', ' '));
                System.out.println("  vs:   " + y.substring(Math.max(0, i - 120), Math.min(y.length(), i + 80)).replace('\n', ' '));
                System.exit(1); }
        }
        System.out.println("identical after +" + more + " days: " + sha(sim.toJson()));
    }
}
