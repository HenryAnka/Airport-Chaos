// timing experiments

package src;

import src.hash.FlightHashTable;
import src.runway.RunwayBST;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Random;

/**
 * Timing experiments on synthetic data (the official CSV is only the correctness baseline).
 * Every timing is the median of several repeats after one warm-up run, so the JIT compiler has
 * already optimized the code being measured.
 */
public class Benchmark {

    private static final LocalDateTime BASE = LocalDateTime.of(2026, 11, 27, 0, 0);
    private static final String ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";

    private static volatile long sink;   // stops the JIT from discarding results it thinks are unused

    public static void main(String[] args) {
        run(args.length > 0 && args[0].equalsIgnoreCase("quick"));
    }

    public static void run(boolean quick) {
        System.out.println("=== Benchmarks (" + (quick ? "quick" : "full") + " mode) ===");
        System.out.println("Environment: Java " + System.getProperty("java.version")
                + ", " + System.getProperty("os.name") + " " + System.getProperty("os.arch")
                + ", " + Runtime.getRuntime().availableProcessors() + " cores"
                + ", max heap " + Runtime.getRuntime().maxMemory() / (1024 * 1024) + " MB");
        System.out.println("Method: one warm-up run, then the median of several repeats. Times in milliseconds.");

        hashBenchmark(quick);
        bstBenchmark(quick);
        sortBenchmark(quick);
        matrixBenchmark(quick);
        System.out.println("\nDone.");
    }

    // ---------- A. hash table lookups at different load factors ----------

    private static void hashBenchmark(boolean quick) {
        int n = quick ? 2000 : 20000;
        Flight[] flights = new Flight[n];
        for (int i = 0; i < n; i++) {
            flights[i] = synthetic("BM" + i, "R1", i, 1);
        }

        System.out.println("\n-- Flight hash table: lookups at different load factors (n = " + n
                + " flights, 5 repeats) --");
        System.out.println(String.format("%-12s %-16s %-16s %-14s", "load factor", "probes per hit",
                "probes per miss", "ns per lookup"));

        double[] loads = {0.1, 0.2, 0.3, 0.4, 0.5};
        for (double load : loads) {
            // the table grows itself at load 0.5, so this is the highest load it can reach
            final FlightHashTable table = new FlightHashTable((int) Math.ceil(n / load), new Random(42));
            for (Flight f : flights) {
                table.insert(f);
            }

            long before = table.getTotalProbes();
            for (Flight f : flights) {
                sink += (table.find(f.getFlightId()) != null) ? 1 : 0;
            }
            double hit = (table.getTotalProbes() - before) / (double) n;

            before = table.getTotalProbes();
            for (int i = 0; i < n; i++) {
                sink += (table.find("MS" + i) != null) ? 1 : 0;
            }
            double miss = (table.getTotalProbes() - before) / (double) n;

            double ms = medianMs(5, new Runnable() {
                @Override
                public void run() {
                    long found = 0;
                    for (Flight f : flights) {
                        if (table.find(f.getFlightId()) != null) {
                            found++;
                        }
                    }
                    sink = found;
                }
            });
            System.out.println(String.format("%-12.3f %-16.2f %-16.2f %-14.0f",
                    table.loadFactor(), hit, miss, ms * 1_000_000 / n));
        }
        System.out.println("Reading: with linear probing the expected probes are about 1/2(1 + 1/(1-a)) for a hit and");
        System.out.println("1/2(1 + 1/(1-a)^2) for a miss, where a is the load factor. Both stay O(1) while a is bounded.");
    }

    // ---------- B. BST insertion and search, sorted versus shuffled keys ----------

    private static void bstBenchmark(boolean quick) {
        int[] sizes = quick ? new int[] {500, 1000, 2000} : new int[] {500, 1000, 2000, 4000};

        System.out.println("\n-- Runway BST: sorted versus shuffled insertion order (insert 3 repeats, search 5 repeats) --");
        System.out.println(String.format("%-8s %-10s %-8s %-14s %-16s", "n", "order", "height",
                "insert all ms", "search all ms"));

        for (int n : sizes) {
            Flight[] sorted = new Flight[n];
            for (int i = 0; i < n; i++) {
                sorted[i] = synthetic("T" + i, "R1", i, 1);
            }
            Flight[] shuffled = sorted.clone();
            Random rnd = new Random(7);
            for (int i = n - 1; i > 0; i--) {
                int j = rnd.nextInt(i + 1);
                Flight tmp = shuffled[i];
                shuffled[i] = shuffled[j];
                shuffled[j] = tmp;
            }

            bstRow(n, "sorted", sorted);
            bstRow(n, "shuffled", shuffled);
        }
        System.out.println("Reading: the BST is unbalanced. Sorted keys make it a chain (height n-1, O(n) per operation,");
        System.out.println("O(n^2) to build). Shuffled keys give a height near 2 log2(n), so O(log n) per operation on average.");
    }

    private static void bstRow(int n, String order, final Flight[] keys) {
        final RunwayBST tree = buildTree(keys);
        double insertMs = medianMs(3, new Runnable() {
            @Override
            public void run() {
                sink = buildTree(keys).size();
            }
        });
        double searchMs = medianMs(5, new Runnable() {
            @Override
            public void run() {
                long found = 0;
                for (Flight f : keys) {
                    if (tree.search(f.getStartTime(), f.getFlightId()) != null) {
                        found++;
                    }
                }
                sink = found;
            }
        });
        System.out.println(String.format("%-8d %-10s %-8d %-14.3f %-16.3f", n, order, tree.height(), insertMs, searchMs));
    }

    private static RunwayBST buildTree(Flight[] order) {
        RunwayBST tree = new RunwayBST("R1");
        for (Flight f : order) {
            tree.insert(f);
        }
        return tree;
    }

    // ---------- D. counting / radix sort against a comparison-sort baseline ----------

    private static void sortBenchmark(boolean quick) {
        int[] sizes = quick ? new int[] {1000, 10000} : new int[] {1000, 10000, 100000};

        System.out.println("\n-- Sorting: counting and radix sort against Arrays.sort baseline (5 repeats) --");
        System.out.println(String.format("%-9s %-22s %-22s %-18s %-18s", "n", "counting (priority)",
                "Arrays.sort (priority)", "radix (flight_id)", "Arrays.sort (id)"));

        Random rnd = new Random(3);
        for (int n : sizes) {
            final Flight[] flights = new Flight[n];
            for (int i = 0; i < n; i++) {
                int len = 5 + rnd.nextInt(3);
                StringBuilder id = new StringBuilder("S");
                for (int k = 0; k < len; k++) {
                    id.append(ALPHABET.charAt(rnd.nextInt(ALPHABET.length())));
                }
                flights[i] = synthetic(id.toString(), "R1", i % 1000, 1 + rnd.nextInt(3));
            }

            double counting = medianMs(5, new Runnable() {
                @Override
                public void run() {
                    sink = Sorting.countingSortByPriority(flights).length;
                }
            });
            double cmpPriority = medianMs(5, new Runnable() {
                @Override
                public void run() {
                    Flight[] copy = flights.clone();
                    Arrays.sort(copy, Comparator.comparingInt(Flight::getPriority));
                    sink = copy.length;
                }
            });
            double radix = medianMs(5, new Runnable() {
                @Override
                public void run() {
                    sink = Sorting.radixSortById(flights).length;
                }
            });
            double cmpId = medianMs(5, new Runnable() {
                @Override
                public void run() {
                    Flight[] copy = flights.clone();
                    Arrays.sort(copy, Comparator.comparing(Flight::getFlightId));
                    sink = copy.length;
                }
            });
            System.out.println(String.format("%-9d %-22.3f %-22.3f %-18.3f %-18.3f", n, counting, cmpPriority, radix, cmpId));
        }
        System.out.println("Reading: counting sort is O(n + k) with k = 3 priorities; LSD radix sort is O(d(n + k)) with d the");
        System.out.println("ID length and k = 257 character buckets. Both are linear in n. The comparison baseline is O(n log n),");
        System.out.println("which is the lower bound for any comparison sort; counting and radix sorts avoid it by not comparing keys.");
    }

    // ---------- F. classical versus Strassen matrix multiplication ----------

    private static void matrixBenchmark(boolean quick) {
        int[] sizes = quick ? new int[] {16, 32, 64, 128} : new int[] {16, 32, 64, 128, 256, 512};

        System.out.println("\n-- Matrix multiplication: classical versus Strassen (5 repeats, 3 from n = 256) --");
        System.out.println(String.format("%-7s %-14s %-22s %-22s %-8s", "n", "classical ms",
                "Strassen cutoff 64 ms", "Strassen cutoff 16 ms", "equal"));

        Random rnd = new Random(1);
        for (int n : sizes) {
            final long[][] a = randomMatrix(n, rnd);
            final long[][] b = randomMatrix(n, rnd);
            int repeats = n >= 256 ? 3 : 5;

            double classical = medianMs(repeats, new Runnable() {
                @Override
                public void run() {
                    sink = MatrixOps.multiplyClassical(a, b)[0][0];
                }
            });
            double strassen64 = medianMs(repeats, new Runnable() {
                @Override
                public void run() {
                    sink = MatrixOps.multiplyStrassen(a, b, 64)[0][0];
                }
            });
            double strassen16 = medianMs(repeats, new Runnable() {
                @Override
                public void run() {
                    sink = MatrixOps.multiplyStrassen(a, b, 16)[0][0];
                }
            });

            long[][] expected = MatrixOps.multiplyClassical(a, b);
            boolean equal = Arrays.deepEquals(expected, MatrixOps.multiplyStrassen(a, b, 64))
                    && Arrays.deepEquals(expected, MatrixOps.multiplyStrassen(a, b, 16));
            System.out.println(String.format("%-7d %-14.3f %-22.3f %-22.3f %-8s", n, classical, strassen64,
                    strassen16, equal ? "yes" : "NO"));
        }
        System.out.println("Reading: classical is O(n^3); Strassen is O(n^2.81) (7 subproducts instead of 8 per level).");
        System.out.println("Strassen has a larger constant: 18 extra n/2 x n/2 additions per level, temporary arrays, and padding");
        System.out.println("to a power of two. So it loses on small matrices and only pays off once n is large enough; the");
        System.out.println("cutoff keeps the recursion from going down to sizes where the overhead dominates.");
    }

    private static long[][] randomMatrix(int n, Random rnd) {
        long[][] m = new long[n][n];
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                m[i][j] = rnd.nextInt(10);
            }
        }
        return m;
    }

    // ---------- helpers ----------

    private static Flight synthetic(String id, String runway, int slot, int priority) {
        return new Flight(id, "BM", "AAA", "BBB", runway,
                BASE.plusMinutes(5L * slot), BASE.plusMinutes(5L * slot + 5), priority, "SCHEDULED");
    }

    // one warm-up run, then the median of `repeats` timed runs, in milliseconds
    private static double medianMs(int repeats, Runnable task) {
        task.run();
        long[] times = new long[repeats];
        for (int i = 0; i < repeats; i++) {
            long start = System.nanoTime();
            task.run();
            times[i] = System.nanoTime() - start;
        }
        Arrays.sort(times);
        return times[repeats / 2] / 1_000_000.0;
    }
}
