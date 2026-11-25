// counting sort + LSD radix sort (Henry)

package src;

public class Sorting {

    // when true, the sorts print what each pass does (TRACE command)
    public static boolean trace = false;
    
    /**
     * Counting sort by priority (1 = highest .. 3 = lowest).
     * Stable: flights with the same priority keep their original relative order.
     * Time O(n + k) with k = 3 priority levels, i.e. O(n). Extra space O(n + k).
     * Returns a new array; the input is not modified.
     */
    
    public static Flight[] countingSortByPriority(Flight[] flights) {
        if (flights == null) {
            throw new IllegalArgumentException("flights must not be null");
        }

        int[] count = new int[4]; // priorities 1..3 (index 0 unused)

        for (Flight f : flights) {
            count[f.getPriority()]++; // 1. count
        }

        if (trace) {
            System.out.println("[TRACE] counting sort: flights with priority 1, 2, 3 = "
                    + count[1] + ", " + count[2] + ", " + count[3]);
        }

        for (int p = 2; p <= 3; p++) {
            count[p] += count[p - 1]; // 2. prefix sums
        }

        Flight[] output = new Flight[flights.length];

        for (int i = flights.length - 1; i >= 0; i--) { // 3. backwards = stable
            int p = flights[i].getPriority();
            count[p]--;
            output[count[p]] = flights[i];
        }

        return output;
    }
    
    /**
     * LSD radix sort by flight ID, comparing characters from the last position to the first.
     * Each pass is a stable counting sort, so the result is in lexicographic order and
     * equal IDs keep their original relative order. Shorter IDs sort before longer IDs
     * that start with them.
     * Time O(d * (n + k)) with d = longest ID length and k = 257 character buckets.
     * Extra space O(n + k). Returns a new array; the input is not modified.
     */
    public static Flight[] radixSortById(Flight[] flights) {
        if (flights == null) {
            throw new IllegalArgumentException("flights must not be null");
        }

        int n = flights.length;

        // 1. Find the longest ID
        int maxLen = 0;
        for (int i = 0; i < n; i++) {
            if (flights[i].getFlightId().length() > maxLen) {
                maxLen = flights[i].getFlightId().length();
            }
        }

        // 2. Copy the input so the original array isn't changed
        Flight[] current = new Flight[n];
        for (int i = 0; i < n; i++) {
            current[i] = flights[i];
        }

        // 3. One counting sort pass per character, from the LAST character to the first
        for (int pos = maxLen - 1; pos >= 0; pos--) {
            if (trace) {
                System.out.println("[TRACE] radix sort: pass on character position " + pos);
            }
            int[] count = new int[257];          // 0 = "no character", 1..256 = ASCII

            for (int i = 0; i < n; i++) {        // count
                count[charAt(current[i], pos)]++;
            }

            for (int c = 1; c < 257; c++) {      // prefix sums
                count[c] += count[c - 1];
            }

            Flight[] output = new Flight[n];
            for (int i = n - 1; i >= 0; i--) {   // place backwards = stable
                int c = charAt(current[i], pos);
                count[c]--;
                output[count[c]] = current[i];
            }

            current = output;
        }

        return current;
    }

    // Character at position pos as a number in 1..256, or 0 if the ID is too short.
    // Characters above 255 are clamped so the bucket index always stays inside count[257].
    private static int charAt(Flight f, int pos) {
        String id = f.getFlightId();
        if (pos < id.length()) {
            return Math.min(id.charAt(pos), 255) + 1;
        }
        return 0;
    }
}