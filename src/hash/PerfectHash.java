// FKS perfect hashing (Lynn)

package src.hash;

import java.util.Random;

public class PerfectHash {

    public static final int[] RULE_IDS = {
        101, 107, 113, 127, 131, 149, 157, 163, 173, 181,
        193, 211, 223, 227, 239, 251, 263, 269, 277, 283
    };

    private static final int NONE = -1;

    private final int n;
    private final UniversalHashing firstLevel;
    private final UniversalHashing[] secondLevel;
    private final int[][] slots;
    private final int[] bucketSize;

    private int firstLevelAttempts = 1;
    private int secondLevelAttempts = 0;

    public PerfectHash(int[] keys, Random rng) {
        if (keys == null || keys.length == 0) {
            throw new IllegalArgumentException("key set must not be empty");
        }
        for (int i = 0; i < keys.length; i++) {
            if (keys[i] < 0) {
                throw new IllegalArgumentException("keys must be non-negative: " + keys[i]);
            }
            for (int j = 0; j < i; j++) {
                if (keys[i] == keys[j]) {
                    throw new IllegalArgumentException("duplicate key: " + keys[i]);
                }
            }
        }

        this.n = keys.length;
        this.firstLevel = new UniversalHashing(n, rng);
        this.secondLevel = new UniversalHashing[n];
        this.slots = new int[n][];
        this.bucketSize = new int[n];

        // first level: re-pick until the sum of squared bucket sizes is at most 4n
        while (true) {
            for (int b = 0; b < n; b++) {
                bucketSize[b] = 0;
            }
            for (int key : keys) {
                bucketSize[firstLevel.hash(key)]++;
            }
            long sumSquares = 0;
            for (int b = 0; b < n; b++) {
                sumSquares += (long) bucketSize[b] * bucketSize[b];
            }
            if (sumSquares <= 4L * n) {
                break;
            }
            firstLevel.pickNewParameters();
            firstLevelAttempts++;
        }

        int[][] buckets = new int[n][];
        int[] fill = new int[n];
        for (int b = 0; b < n; b++) {
            buckets[b] = new int[bucketSize[b]];
        }
        for (int key : keys) {
            int b = firstLevel.hash(key);
            buckets[b][fill[b]++] = key;
        }

        // second level: table of size s^2 per bucket, re-pick until collision-free
        for (int b = 0; b < n; b++) {
            int s = bucketSize[b];
            if (s == 0) {
                continue;
            }
            int m2 = s * s;
            UniversalHashing h2 = new UniversalHashing(m2, rng);
            int[] table;
            while (true) {
                table = new int[m2];
                for (int i = 0; i < m2; i++) {
                    table[i] = NONE;
                }
                boolean collision = false;
                for (int key : buckets[b]) {
                    int pos = h2.hash(key);
                    if (table[pos] != NONE) {
                        collision = true;
                        break;
                    }
                    table[pos] = key;
                }
                if (!collision) {
                    break;
                }
                h2.pickNewParameters();
                secondLevelAttempts++;
            }
            secondLevel[b] = h2;
            slots[b] = table;
        }
    }

    /** True if the key is one of the stored keys. Two hash computations, no probing. */
    public boolean contains(int key) {
        if (key < 0 || key >= UniversalHashing.P) {
            return false;
        }
        int b = firstLevel.hash(key);
        if (slots[b] == null) {
            return false;
        }
        int pos = secondLevel[b].hash(key);
        return slots[b][pos] == key;
    }

    public int firstLevelSize() {
        return n;
    }

    public int secondLevelTotalSlots() {
        int total = 0;
        for (int b = 0; b < n; b++) {
            if (slots[b] != null) {
                total += slots[b].length;
            }
        }
        return total;
    }

    public int totalSlots() {
        return firstLevelSize() + secondLevelTotalSlots();
    }

    public String storageReport() {
        StringBuilder sb = new StringBuilder();
        sb.append("Keys stored: ").append(n).append('\n');
        sb.append("First-level function: ").append(firstLevel)
          .append(" (chosen after ").append(firstLevelAttempts).append(" attempt(s))\n");
        sb.append("Second-level re-picks (all buckets): ").append(secondLevelAttempts).append('\n');
        sb.append("Bucket details (non-empty buckets):\n");
        for (int b = 0; b < n; b++) {
            if (slots[b] != null) {
                sb.append("  bucket ").append(b)
                  .append(": s=").append(bucketSize[b])
                  .append(", table size=").append(slots[b].length)
                  .append(", ").append(secondLevel[b]).append('\n');
            }
        }
        sb.append("First-level slots: ").append(firstLevelSize()).append('\n');
        sb.append("Second-level slots: ").append(secondLevelTotalSlots()).append('\n');
        sb.append("Total slots: ").append(totalSlots())
          .append(" (for ").append(n).append(" keys, limit 5n = ").append(5 * n).append(")");
        return sb.toString();
    }

    public static void main(String[] args) {
        PerfectHash table = new PerfectHash(RULE_IDS, new Random(42));
        System.out.println(table.storageReport());
        System.out.println();

        System.out.println("Present lookups:");
        for (int id : RULE_IDS) {
            System.out.println("  " + id + " -> " + table.contains(id));
        }

        int[] absent = {100, 102, 150, 200, 284, 300, 0, 999999};
        System.out.println("Absent lookups:");
        for (int id : absent) {
            System.out.println("  " + id + " -> " + table.contains(id));
        }
    }
}
