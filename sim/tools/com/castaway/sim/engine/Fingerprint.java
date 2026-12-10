package com.castaway.sim.engine;
/** Hash of the full save after N days — proves two builds behave identically. args: days seeds... */
public final class Fingerprint {
    public static void main(String[] a) throws Exception {
        int days = Integer.parseInt(a[0]);
        for (int i = 1; i < a.length; i++) {
            Sim sim = Sim.create(Long.parseLong(a[i]), 1795737600000L);
            long t0 = System.currentTimeMillis();
            sim.advance(days * Sim.DAY_MINUTES);
            String json = sim.toJson();
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            byte[] h = md.digest(json.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (int k = 0; k < 8; k++) sb.append(String.format("%02x", h[k]));
            System.out.println("seed " + a[i] + " days " + days + " save=" + json.length() + " sha=" + sb);
            System.err.println("wall " + (System.currentTimeMillis() - t0) + "ms");
        }
    }
}
