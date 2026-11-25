// divide & conquer max subarray (Malak)

package src;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

public class DisruptionAnalyzer {

    public static final int BUCKET_MINUTES = 5;
    public static final int BUCKETS_PER_DAY = 24 * 60 / BUCKET_MINUTES;

    private static final DateTimeFormatter FMT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    public static class Result {
        public int sum;
        public int start;
        public int end;

        public Result(int sum, int start, int end) {
            this.sum = sum;
            this.start = start;
            this.end = end;
        }

        public boolean isEmpty() {
            return start < 0;
        }

        @Override
        public String toString() {
            if (isEmpty()) return "sum=0, no disruption range";
            return "sum=" + sum + ", bucket indices [" + start + ", " + end + "]";
        }

        public String describe(LocalDate day) {
            if (isEmpty()) return "Total disruption = 0 (no disruption range)";
            return "Total disruption = " + sum
                    + " | bucket indices [" + start + ", " + end + "]"
                    + " | from " + bucketStart(day, start).format(FMT)
                    + " to " + bucketStart(day, end + 1).format(FMT);
        }
    }

    public static class Analysis {
        public Result divideAndConquer;
        public Result reference;
        public boolean agree;

        public Analysis(Result divideAndConquer, Result reference) {
            this.divideAndConquer = divideAndConquer;
            this.reference = reference;
            this.agree = divideAndConquer.sum == reference.sum
                    && divideAndConquer.start == reference.start
                    && divideAndConquer.end == reference.end;
        }
    }

    public static int[] buildBuckets(Flight[] flights, LocalDate day) {
        int[] load = new int[BUCKETS_PER_DAY];
        for (Flight f : flights) {
            LocalDateTime s = f.getOriginalStartTime();
            if (!s.toLocalDate().equals(day)) continue;

            String status = f.getStatus();
            if (!"DELAYED".equals(status) && !"CANCELLED".equals(status)) continue;

            int idx = (s.getHour() * 60 + s.getMinute()) / BUCKET_MINUTES;
            load[idx]++;
        }
        return load;
    }

    public static LocalDateTime bucketStart(LocalDate day, int idx) {
        return day.atStartOfDay().plusMinutes((long) idx * BUCKET_MINUTES);
    }

    public static Analysis analyze(int[] arr) {
        if (arr == null || arr.length == 0) {
            Result none = new Result(0, -1, -1);
            return new Analysis(none, none);
        }
        Result dc = normalize(maxSubarraySum(arr, 0, arr.length - 1));
        Result ref = normalize(referenceMaxSubarray(arr));
        return new Analysis(dc, ref);
    }

    public static Analysis analyze(Flight[] flights, LocalDate day) {
        return analyze(buildBuckets(flights, day));
    }

    private static Result normalize(Result r) {
        return r.sum == 0 ? new Result(0, -1, -1) : r;
    }

    private static boolean better(Result a, Result b) {
        if (a.sum != b.sum) return a.sum > b.sum;
        int la = a.end - a.start;
        int lb = b.end - b.start;
        if (la != lb) return la < lb;
        return a.start < b.start;
    }

    public static Result maxSubarraySum(int[] arr, int start, int end) {
        if (start == end) {
            return new Result(arr[start], start, end);
        }

        int mid = (start + end) / 2;

        Result left = maxSubarraySum(arr, start, mid);
        Result right = maxSubarraySum(arr, mid + 1, end);
        Result cross = maxCrossingSum(arr, start, mid, end);

        Result best = left;
        if (better(right, best)) best = right;
        if (better(cross, best)) best = cross;
        return best;
    }

    public static Result maxCrossingSum(int[] arr, int start, int mid, int end) {
        int leftSum = Integer.MIN_VALUE;
        int sum = 0;
        int bestLeft = mid;
        for (int i = mid; i >= start; i--) {
            sum += arr[i];
            if (sum > leftSum) {
                leftSum = sum;
                bestLeft = i;
            }
        }

        int rightSum = Integer.MIN_VALUE;
        sum = 0;
        int bestRight = mid + 1;
        for (int i = mid + 1; i <= end; i++) {
            sum += arr[i];
            if (sum > rightSum) {
                rightSum = sum;
                bestRight = i;
            }
        }

        return new Result(leftSum + rightSum, bestLeft, bestRight);
    }

    public static Result referenceMaxSubarray(int[] arr) {
        Result best = null;
        for (int i = 0; i < arr.length; i++) {
            int sum = 0;
            for (int j = i; j < arr.length; j++) {
                sum += arr[j];
                Result candidate = new Result(sum, i, j);
                if (best == null || better(candidate, best)) {
                    best = candidate;
                }
            }
        }
        return best;
    }

    public static void main(String[] args) {
        int[][] tests = {
                {},
                {0, 0, 0, 0},
                {5},
                {0, 0, 3, 0, 2, 0, 0},
                {0, 4, 0, 0, 0, 4, 0},
                {1, 2, 3, 4, 5},
        };
        for (int[] t : tests) {
            Analysis a = analyze(t);
            System.out.println(java.util.Arrays.toString(t)
                    + " -> D&C: " + a.divideAndConquer
                    + " | ref: " + a.reference
                    + " | agree=" + a.agree);
        }

        java.util.Random rnd = new java.util.Random(42);
        boolean ok = true;
        for (int trial = 0; trial < 1000; trial++) {
            int[] arr = new int[1 + rnd.nextInt(60)];
            for (int i = 0; i < arr.length; i++) {
                arr[i] = rnd.nextInt(4) == 0 ? rnd.nextInt(5) : 0;
            }
            if (!analyze(arr).agree) {
                ok = false;
                System.out.println("MISMATCH: " + java.util.Arrays.toString(arr));
            }
        }
        System.out.println("Random agreement test: " + (ok ? "PASSED" : "FAILED"));
    }
}
