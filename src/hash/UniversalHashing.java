// universal hash function h(k) = ((a*k + b) mod p) mod m (Lynn)

package src.hash;

import java.util.Random;

public class UniversalHashing {

    public static final long P = 2147483647L;   // prime 2^31 - 1

    private long a;
    private long b;
    private final int m;
    private final Random rng;

    public UniversalHashing(int m, Random rng) {
        if (m <= 0) {
            throw new IllegalArgumentException("table size m must be positive");
        }
        this.m = m;
        this.rng = rng;
        pickNewParameters();
    }

    public void pickNewParameters() {
        this.a = 1 + (long) rng.nextInt((int) (P - 1));
        this.b = (long) rng.nextInt((int) P);
    }

    public int hash(long key) {
        if (key < 0 || key >= P) {
            throw new IllegalArgumentException("key must be in [0, " + (P - 1) + "]: " + key);
        }
        return (int) (((a * key + b) % P) % m);
    }

    public long getA() { return a; }
    public long getB() { return b; }
    public int getM()  { return m; }

    @Override
    public String toString() {
        return "h(k) = ((" + a + "*k + " + b + ") mod " + P + ") mod " + m;
    }
}
