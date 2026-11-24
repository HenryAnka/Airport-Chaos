// counting sort + LSD radix sort (Henry)

package src;

public class Sorting {
    
    // counting
    public static Flight[] countingSortByPriority(Flight[] flights) {
        int[] count = new int[4]; // priorities 1..3 (index 0 unused)

        for (Flight f : flights) {
            count[f.getPriority()]++; // 1. count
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
    
    // radix
    public static Flight[] radixSortById(Flight[] flights) {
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

    // Character at position pos as a number (+1), or 0 if the ID is too short
    private static int charAt(Flight f, int pos) {
        String id = f.getFlightId();
        if (pos < id.length()) {
            return id.charAt(pos) + 1;
        }
        return 0;
    }
}