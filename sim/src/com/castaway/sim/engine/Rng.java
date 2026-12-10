package com.castaway.sim.engine;

/**
 * Deterministic RNG (SplitMix64). The entire state is one long, so it can be
 * persisted in JSON and the simulation is exactly reproducible from a seed.
 */
public final class Rng {
    private static final long GAMMA = 0x9E3779B97F4A7C15L;
    private long state;

    public Rng(long seed) {
        this.state = seed == 0 ? GAMMA : seed;
    }

    public long getState() { return state; }
    public void setState(long state) { this.state = state; }

    public long nextLong() {
        long z = (state += GAMMA);
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    /** Uniform double in [0, 1). */
    public double nextDouble() {
        return (nextLong() >>> 11) * (1.0 / (1L << 53));
    }

    /** Uniform int in [0, bound). */
    public int nextInt(int bound) {
        if (bound <= 0) throw new IllegalArgumentException("bound must be > 0");
        long r = nextLong() >>> 1; // non-negative
        return (int) (r % bound);
    }

    public int nextInt(int low, int highInclusive) {
        if (highInclusive < low) return low;
        return low + nextInt(highInclusive - low + 1);
    }

    public double range(double low, double high) {
        return low + nextDouble() * (high - low);
    }

    /** True with probability p (0..1). */
    public boolean chance(double p) {
        if (p <= 0) return false;
        if (p >= 1) return true;
        return nextDouble() < p;
    }

    /** Roughly normal value with mean 0, stddev 1 (Box-Muller, one spare draw). */
    public double nextGaussian() {
        double u1 = Math.max(nextDouble(), 1e-12);
        double u2 = nextDouble();
        return Math.sqrt(-2.0 * Math.log(u1)) * Math.cos(2.0 * Math.PI * u2);
    }
}
