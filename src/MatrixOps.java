// classical + Strassen (Henry)

package src;

import java.util.Arrays;

public class MatrixOps {

    // Blocks of this size or smaller are multiplied classically: below it, Strassen's extra
    // additions and temporary arrays cost more than the multiplication they save.
    public static final int DEFAULT_CUTOFF = 64;

    // ---------- flight-count matrix ----------

    // unique origin/destination codes in lexicographic order
    public static String[] airportCodes(Flight[] flights) {
        String[] all = new String[flights.length * 2];
        for (int i = 0; i < flights.length; i++) {
            all[2 * i] = flights[i].getOrigin();
            all[2 * i + 1] = flights[i].getDestination();
        }
        Arrays.sort(all);

        String[] unique = new String[all.length];
        int count = 0;
        for (String code : all) {
            if (count == 0 || !code.equals(unique[count - 1])) {
                unique[count++] = code;
            }
        }
        return Arrays.copyOf(unique, count);
    }

    // A[i][j] = number of flights from airport i to airport j (every flight counts)
    public static long[][] buildFlightMatrix(Flight[] flights, String[] airports) {
        int n = airports.length;
        long[][] a = new long[n][n];
        for (Flight f : flights) {
            a[Arrays.binarySearch(airports, f.getOrigin())]
             [Arrays.binarySearch(airports, f.getDestination())]++;
        }
        return a;
    }

    // ---------- classical O(n^3) ----------

    public static long[][] multiplyClassical(long[][] a, long[][] b) {
        int n = a.length;
        long[][] c = new long[n][n];
        for (int i = 0; i < n; i++) {
            for (int k = 0; k < n; k++) {          // i-k-j order is cache friendly
                for (int j = 0; j < n; j++) {
                    c[i][j] += a[i][k] * b[k][j];
                }
            }
        }
        return c;
    }

    // ---------- Strassen O(n^2.81) ----------

    public static long[][] multiplyStrassen(long[][] a, long[][] b) {
        return multiplyStrassen(a, b, DEFAULT_CUTOFF);
    }

    // zero-pad to a power of two, recurse with 7 subproducts, crop back to n x n
    public static long[][] multiplyStrassen(long[][] a, long[][] b, int cutoff) {
        int n = a.length;
        int m = 1;
        while (m < n) {
            m *= 2;
        }
        return resize(strassen(resize(a, m), resize(b, m), Math.max(cutoff, 1)), n);
    }

    private static long[][] strassen(long[][] a, long[][] b, int cutoff) {
        int n = a.length;
        if (n <= cutoff) {
            return multiplyClassical(a, b);
        }

        int h = n / 2;
        long[][] a11 = block(a, 0, 0, h), a12 = block(a, 0, h, h);
        long[][] a21 = block(a, h, 0, h), a22 = block(a, h, h, h);
        long[][] b11 = block(b, 0, 0, h), b12 = block(b, 0, h, h);
        long[][] b21 = block(b, h, 0, h), b22 = block(b, h, h, h);

        long[][] m1 = strassen(add(a11, a22, 1), add(b11, b22, 1), cutoff);
        long[][] m2 = strassen(add(a21, a22, 1), b11, cutoff);
        long[][] m3 = strassen(a11, add(b12, b22, -1), cutoff);
        long[][] m4 = strassen(a22, add(b21, b11, -1), cutoff);
        long[][] m5 = strassen(add(a11, a12, 1), b22, cutoff);
        long[][] m6 = strassen(add(a21, a11, -1), add(b11, b12, 1), cutoff);
        long[][] m7 = strassen(add(a12, a22, -1), add(b21, b22, 1), cutoff);

        long[][] c = new long[n][n];
        place(c, add(add(m1, m4, 1), add(m7, m5, -1), 1), 0, 0);   // m1 + m4 - m5 + m7
        place(c, add(m3, m5, 1), 0, h);
        place(c, add(m2, m4, 1), h, 0);
        place(c, add(add(m1, m2, -1), add(m3, m6, 1), 1), h, h);   // m1 - m2 + m3 + m6
        return c;
    }

    // ---------- helpers ----------

    // x + sign * y
    private static long[][] add(long[][] x, long[][] y, int sign) {
        int n = x.length;
        long[][] r = new long[n][n];
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                r[i][j] = x[i][j] + sign * y[i][j];
            }
        }
        return r;
    }

    // size x size block of a starting at (row, col)
    private static long[][] block(long[][] a, int row, int col, int size) {
        long[][] r = new long[size][size];
        for (int i = 0; i < size; i++) {
            System.arraycopy(a[row + i], col, r[i], 0, size);
        }
        return r;
    }

    private static void place(long[][] target, long[][] src, int row, int col) {
        for (int i = 0; i < src.length; i++) {
            System.arraycopy(src[i], 0, target[row + i], col, src.length);
        }
    }

    // top-left size x size part of a, zero-filled where a is smaller (pads or crops)
    private static long[][] resize(long[][] a, int size) {
        long[][] r = new long[size][size];
        int keep = Math.min(size, a.length);
        for (int i = 0; i < keep; i++) {
            System.arraycopy(a[i], 0, r[i], 0, keep);
        }
        return r;
    }
}
