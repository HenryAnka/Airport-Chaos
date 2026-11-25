// automated tests (plain Java, no framework needed)
//
// Run from the repository root, because the scenario tests load data/airport_flights.csv:
//   javac -d out src/*.java src/runway/*.java src/hash/*.java src/tests/*.java
//   java -cp out src.tests.TestRunner

package src.tests;

import src.CrisisManager;
import src.CsvLoader;
import src.DisruptionAnalyzer;
import src.Flight;
import src.MatrixOps;
import src.Scheduler;
import src.Sorting;
import src.hash.FlightHashTable;
import src.hash.PerfectHash;
import src.runway.RunwayBST;

import java.io.IOException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;

public class TestRunner {

    private static final String CSV = "data/airport_flights.csv";

    private static int passed = 0;
    private static int failed = 0;

    private interface Body {
        void run() throws Exception;
    }

    public static void main(String[] args) {
        test("CSV: valid row is parsed", TestRunner::csvValidRow);
        test("CSV: malformed rows and timestamps are rejected", TestRunner::csvMalformed);
        test("CSV: official file loads 1000 flights with no errors", TestRunner::csvOfficialFile);
        test("Duplicate IDs are rejected (registry and loader)", TestRunner::duplicateIds);
        test("Hash table: collisions, tombstones and resize", TestRunner::hashTable);
        test("BST: root, leaf and one-child deletion", TestRunner::bstDeletion);
        test("BST: predecessor and successor", TestRunner::bstNeighbors);
        test("Conflicts: exact boundary does not overlap", TestRunner::boundaryNoOverlap);
        test("Runways are independent of each other", TestRunner::crossRunway);
        test("Conflicting insertion is refused and changes nothing", TestRunner::conflictInsertion);
        test("Scenario A: runway closure", TestRunner::scenarioA);
        test("Scenario B: emergency insert", TestRunner::scenarioB);
        test("Scenario C: mass cancel", TestRunner::scenarioC);
        test("Scenarios give identical results from a fresh load", TestRunner::freshLoadRegression);
        test("Sorting: counting sort is stable, radix sort is correct", TestRunner::sorting);
        test("Max subarray: divide and conquer matches the O(n^2) reference", TestRunner::maxSubarray);
        test("Strassen matches classical (odd, even and tiny sizes)", TestRunner::strassen);
        test("Registry and BSTs stay consistent after updates", TestRunner::consistencyAfterUpdates);
        test("Perfect hash: present and absent lookups", TestRunner::perfectHash);

        System.out.println();
        System.out.println("Passed: " + passed + "  Failed: " + failed);
        System.exit(failed == 0 ? 0 : 1);
    }

    // ---------- tests ----------

    private static void csvValidRow() {
        Flight f = CsvLoader.parseLine("B610505,B6,ATL,DEN,R3,2026-11-27 12:08,2026-11-27 12:13,3,SCHEDULED");
        eq("B610505", f.getFlightId(), "flight_id");
        eq("R3", f.getRunway(), "runway");
        eq(3, f.getPriority(), "priority");
        eq(t("2026-11-27 12:08"), f.getStartTime(), "start");
        eq(t("2026-11-27 12:13"), f.getEndTime(), "end");
        eq("SCHEDULED", f.getStatus(), "status");
    }

    private static void csvMalformed() {
        String[] bad = {
            "X1,AA,JFK,BOS,R1,2026-13-40 10:00,2026-11-27 10:05,1,SCHEDULED",     // impossible date
            "X1,AA,JFK,BOS,R1,2026-02-30 10:00,2026-02-30 10:05,1,SCHEDULED",     // 30 February
            "X1,AA,JFK,BOS,R1,2026-11-27 10:00,2026-11-27 25:05,1,SCHEDULED",     // hour 25
            "X1,AA,JFK,BOS,R1,27/11/2026 10:00,27/11/2026 10:05,1,SCHEDULED",     // wrong format
            "X1,AA,JFK,BOS,R1,2026-11-27 10:05,2026-11-27 10:00,1,SCHEDULED",     // end before start
            "X1,AA,JFK,BOS,R1,2026-11-27 10:00,2026-11-27 10:00,1,SCHEDULED",     // zero length
            "X1,AA,JFK,BOS,R1,2026-11-27 10:00,2026-11-27 10:05,4,SCHEDULED",     // priority 4
            "X1,AA,JFK,BOS,R1,2026-11-27 10:00,2026-11-27 10:05,high,SCHEDULED",  // priority not a number
            "X1,AA,JFK,BOS,R1,2026-11-27 10:00,2026-11-27 10:05,1,LANDED",        // unknown status
            "X1,AA,JFK,BOS,R1,2026-11-27 10:00,2026-11-27 10:05,1",               // 8 fields
            "X-1,AA,JFK,BOS,R1,2026-11-27 10:00,2026-11-27 10:05,1,SCHEDULED",    // not alphanumeric
        };
        for (String line : bad) {
            boolean rejected = false;
            try {
                CsvLoader.parseLine(line);
            } catch (IllegalArgumentException e) {
                rejected = true;
            }
            check(rejected, "should be rejected: " + line);
        }
    }

    private static void csvOfficialFile() throws IOException {
        CsvLoader.Result r = CsvLoader.load(CSV);
        eq(1000, r.rowsRead, "rows read");
        eq(1000, r.flights.size(), "flights parsed");
        check(r.errors.isEmpty(), "unexpected errors: " + r.errors);
    }

    private static void duplicateIds() {
        Scheduler s = new Scheduler(new Random(1));
        List<Flight> list = new ArrayList<>();
        list.add(f("D1", "R1", "2026-11-27 09:00", "2026-11-27 09:05", 1));
        list.add(f("D1", "R1", "2026-11-27 10:00", "2026-11-27 10:05", 1));   // same id again
        Scheduler.LoadReport report = s.loadFlights(list);
        eq(1, report.loaded, "loaded");
        eq(1, report.rejected.size(), "rejected");

        FlightHashTable h = new FlightHashTable(8, new Random(1));
        check(h.insert(f("D2", "R1", "2026-11-27 09:00", "2026-11-27 09:05", 1)), "first insert");
        check(!h.insert(f("D2", "R1", "2026-11-27 11:00", "2026-11-27 11:05", 1)), "duplicate insert must fail");
        eq(1, h.size(), "size");
        check(h.find("d2") == null, "IDs are case sensitive");
    }

    private static void hashTable() {
        FlightHashTable h = new FlightHashTable(2, new Random(1));   // tiny start forces rehashing
        for (int i = 0; i < 200; i++) {
            check(h.insert(f("H" + i, "R1", "2026-11-27 09:00", "2026-11-27 09:05", 1)), "insert H" + i);
        }
        eq(200, h.size(), "size");
        check(h.getRehashCount() > 0, "table should have grown");
        check(h.loadFactor() <= 0.5 + 1e-9, "load factor above 0.5: " + h.loadFactor());
        check(h.getCollisions() > 0, "200 keys should collide at least once");

        for (int i = 0; i < 200; i += 2) {
            check(h.remove("H" + i), "remove H" + i);
        }
        check(!h.remove("H0"), "removing a missing id must return false");
        check(h.tombstoneCount() > 0, "deletions should leave tombstones");
        for (int i = 0; i < 200; i++) {
            if (i % 2 == 0) {
                check(h.find("H" + i) == null, "H" + i + " should be gone");
            } else {
                check(h.find("H" + i) != null, "H" + i + " should still be found past tombstones");
            }
        }
        check(h.insert(f("H0", "R1", "2026-11-27 09:00", "2026-11-27 09:05", 1)), "re-insert into a tombstone");
        check(h.find("H0") != null, "re-inserted id is found");
        eq(101, h.size(), "size after deletes and re-insert");
    }

    private static void bstDeletion() {
        RunwayBST tree = new RunwayBST("R1");
        int[] hours = {10, 8, 12, 7, 9, 11, 13};             // 10:00 becomes the root
        for (int h : hours) {
            tree.insert(at("A" + h, "R1", h));
        }
        eq("A7,A8,A9,A10,A11,A12,A13", ids(tree.inorder()), "inorder");

        check(tree.delete(t("2026-11-27 10:00"), "A10") != null, "delete the root (two children)");
        eq("A7,A8,A9,A11,A12,A13", ids(tree.inorder()), "after root deletion");
        eq(6, tree.size(), "size");

        check(tree.delete(t("2026-11-27 07:00"), "A7") != null, "delete a leaf");
        eq("A8,A9,A11,A12,A13", ids(tree.inorder()), "after leaf deletion");

        check(tree.delete(t("2026-11-27 08:00"), "A8") != null, "delete a node with one child");
        eq("A9,A11,A12,A13", ids(tree.inorder()), "after one-child deletion");

        check(tree.delete(t("2026-11-27 03:00"), "NOPE") == null, "deleting a missing key returns null");
        eq(4, tree.size(), "size at the end");
    }

    private static void bstNeighbors() {
        RunwayBST tree = new RunwayBST("R1");
        for (int h : new int[] {9, 8, 10}) {
            tree.insert(at("B" + h, "R1", h));
        }
        eq("B9", tree.predecessor(t("2026-11-27 10:00"), "B10").flightId, "predecessor of B10");
        eq("B9", tree.successor(t("2026-11-27 08:00"), "B8").flightId, "successor of B8");
        check(tree.predecessor(t("2026-11-27 08:00"), "B8") == null, "first flight has no predecessor");
        check(tree.successor(t("2026-11-27 10:00"), "B10") == null, "last flight has no successor");
        eq("B9", tree.predecessor(t("2026-11-27 09:30"), "").flightId, "predecessor of a missing key");
        eq("B10", tree.successor(t("2026-11-27 09:30"), "").flightId, "successor of a missing key");
    }

    private static void boundaryNoOverlap() {
        RunwayBST tree = new RunwayBST("R1");
        tree.insert(f("C1", "R1", "2026-11-27 09:00", "2026-11-27 09:05", 1));
        check(!tree.hasConflict(t("2026-11-27 09:05"), t("2026-11-27 09:10")), "starts when C1 ends");
        check(!tree.hasConflict(t("2026-11-27 08:55"), t("2026-11-27 09:00")), "ends when C1 starts");
        check(tree.hasConflict(t("2026-11-27 09:00"), t("2026-11-27 09:05")), "identical interval");
        check(tree.hasConflict(t("2026-11-27 08:58"), t("2026-11-27 09:03")), "overlaps the start");
        check(tree.hasConflict(t("2026-11-27 09:04"), t("2026-11-27 09:09")), "overlaps the end");
    }

    private static void crossRunway() {
        Scheduler s = new Scheduler(new Random(1));
        s.loadFlights(list(f("X1", "R1", "2026-11-27 09:00", "2026-11-27 09:05", 1)));
        check(s.add(f("X2", "R2", "2026-11-27 09:00", "2026-11-27 09:05", 1)).isEmpty(),
                "same time on another runway is fine");
        check(s.find("X2") != null, "X2 was added");
        check(s.checkConflict("R2", t("2026-11-27 09:00"), t("2026-11-27 09:05")).size() == 1,
                "R2 sees only its own flight");
    }

    private static void conflictInsertion() {
        Scheduler s = new Scheduler(new Random(1));
        s.loadFlights(list(f("Y1", "R1", "2026-11-27 09:00", "2026-11-27 09:05", 1)));
        List<Flight> conflicts = s.add(f("Y2", "R1", "2026-11-27 09:03", "2026-11-27 09:08", 1));
        eq("Y1", ids(conflicts), "conflicting flights");
        check(s.find("Y2") == null, "refused flight must not be in the registry");
        eq(1, s.listRunway("R1").size(), "runway contents unchanged");
        check(s.checkConsistency().isEmpty(), "consistency");
    }

    private static void scenarioA() throws IOException {
        LocalDateTime closeStart = t("2026-11-27 09:00");
        LocalDateTime closeEnd = t("2026-11-27 11:00");

        CsvLoader.Result csv = CsvLoader.load(CSV);
        int expectedAffected = 0;
        for (Flight x : csv.flights) {
            if (x.getRunway().equals("R1") && x.getStartTime().isBefore(closeEnd) && x.getEndTime().isAfter(closeStart)) {
                expectedAffected++;
            }
        }

        Scheduler s = freshLoad();
        Map<String, LocalDateTime> startBefore = new HashMap<>();
        for (Flight x : s.allFlights()) {
            startBefore.put(x.getFlightId(), x.getStartTime());
        }

        CrisisManager.Report r = s.runwayClosure("R1", closeStart, closeEnd);
        eq(expectedAffected, r.affected, "affected count");
        eq(r.affected, r.delayed + r.cancelled, "affected = delayed + cancelled");

        for (Flight x : s.allFlights()) {
            LocalDateTime before = startBefore.get(x.getFlightId());
            Duration d = Duration.between(x.getStartTime(), x.getEndTime());
            boolean wasAffected = x.getRunway().equals("R1")
                    && before.isBefore(closeEnd) && before.plus(d).isAfter(closeStart);
            if (!wasAffected) {
                eq(before, x.getStartTime(), x.getFlightId() + " was not affected and must not move");
                eq("SCHEDULED", x.getStatus(), x.getFlightId() + " status");
            } else if ("DELAYED".equals(x.getStatus())) {
                check(!x.getStartTime().isBefore(closeEnd), x.getFlightId() + " moved to before the closure end");
                check(!x.getStartTime().isAfter(x.getOriginalStartTime().plusMinutes(120)),
                        x.getFlightId() + " delayed more than 120 minutes");
            } else {
                eq("CANCELLED", x.getStatus(), x.getFlightId() + " status");
            }
        }
        check(s.checkConsistency().isEmpty(), "registry/BST consistency: " + s.checkConsistency());
    }

    private static void scenarioB() throws IOException {
        Scheduler s = freshLoad();
        Flight em = CrisisManager.officialEmergencyFlight();
        List<Flight> expectedConflicts = s.checkConflict("R1", em.getStartTime(), em.getEndTime());
        Flight[] before = s.allFlights();
        Map<String, LocalDateTime> startBefore = new HashMap<>();
        for (Flight x : before) {
            startBefore.put(x.getFlightId(), x.getStartTime());
        }

        CrisisManager.Report r = s.emergencyInsert(em, false);
        if (expectedConflicts.isEmpty()) {
            check(r.inserted, "free slot: flight should be inserted");
            check(s.find("EM90001") != null, "EM90001 is in the registry");
        } else {
            check(!r.inserted, "busy slot: nothing may be inserted without acceptance");
            check(s.find("EM90001") == null, "EM90001 must not be in the registry yet");
            eq(expectedConflicts.size(), r.conflictIds.size(), "reported conflicts");
            check(r.proposedStart != null && !r.proposedStart.isBefore(em.getStartTime().plusMinutes(5)),
                    "offered slot must be later than the requested one");
            check(s.checkConflict("R1", r.proposedStart, r.proposedStart.plusMinutes(5)).isEmpty(),
                    "offered slot must be conflict free");

            Scheduler s2 = freshLoad();
            CrisisManager.Report accepted = s2.emergencyInsert(CrisisManager.officialEmergencyFlight(), true);
            check(accepted.inserted, "accepted offer should insert");
            eq(accepted.proposedStart, s2.find("EM90001").getStartTime(), "inserted at the offered slot");
            check(s2.checkConsistency().isEmpty(), "consistency after insertion");
        }

        eq(1000, before.length, "flight count before");
        for (Flight x : before) {
            eq(startBefore.get(x.getFlightId()), x.getStartTime(), x.getFlightId() + " must not be moved");
        }
        check(s.checkConsistency().isEmpty(), "consistency");
    }

    private static void scenarioC() throws IOException {
        LocalDateTime from = t("2026-11-27 14:00");
        LocalDateTime to = t("2026-11-27 15:00");

        CsvLoader.Result csv = CsvLoader.load(CSV);
        List<String> expected = new ArrayList<>();
        for (Flight x : csv.flights) {
            if (!x.getStartTime().isBefore(from) && x.getStartTime().isBefore(to)) {
                expected.add(x.getFlightId());
            }
        }

        Scheduler s = freshLoad();
        CrisisManager.Report r = s.massCancel(from, to);
        eq(expected.size(), r.cancelled, "cancelled count");
        for (String id : expected) {
            Flight x = s.find(id);
            check(x != null, id + " must stay in the registry");
            eq("CANCELLED", x.getStatus(), id + " status");
        }
        for (String runway : new String[] {"R1", "R2", "R3", "R4", "R5"}) {
            for (Flight x : s.listRunway(runway)) {
                check(x.getStartTime().isBefore(from) || !x.getStartTime().isBefore(to),
                        x.getFlightId() + " is still active inside the window");
            }
        }
        eq(1000, s.allFlights().length, "registry still holds every flight");
        check(s.checkConsistency().isEmpty(), "consistency: " + s.checkConsistency());
    }

    private static void freshLoadRegression() throws IOException {
        String a1 = freshLoad().runwayClosure("R1", t("2026-11-27 09:00"), t("2026-11-27 11:00")).toString();
        String a2 = freshLoad().runwayClosure("R1", t("2026-11-27 09:00"), t("2026-11-27 11:00")).toString();
        eq(a1, a2, "scenario A report");

        String b1 = freshLoad().emergencyInsert(CrisisManager.officialEmergencyFlight(), true).toString();
        String b2 = freshLoad().emergencyInsert(CrisisManager.officialEmergencyFlight(), true).toString();
        eq(b1, b2, "scenario B report");

        String c1 = freshLoad().massCancel(t("2026-11-27 14:00"), t("2026-11-27 15:00")).toString();
        String c2 = freshLoad().massCancel(t("2026-11-27 14:00"), t("2026-11-27 15:00")).toString();
        eq(c1, c2, "scenario C report");
    }

    private static void sorting() {
        // counting sort stability
        int[] priorities = {2, 1, 2, 3, 1, 2, 3, 1};
        Flight[] input = new Flight[priorities.length];
        for (int i = 0; i < input.length; i++) {
            input[i] = f("F" + i, "R1", "2026-11-27 09:00", "2026-11-27 09:05", priorities[i]);
        }
        Flight[] sorted = Sorting.countingSortByPriority(input);
        eq("F1,F4,F7,F0,F2,F5,F3,F6", ids(Arrays.asList(sorted)), "stable order");
        eq("F0,F1,F2,F3,F4,F5,F6,F7", ids(Arrays.asList(input)), "input must not be modified");

        // radix sort against the library as a reference, with IDs of different lengths and duplicates
        Random rnd = new Random(5);
        String alphabet = "ABCXYZ0123456789";
        for (int trial = 0; trial < 50; trial++) {
            Flight[] flights = new Flight[rnd.nextInt(60)];
            for (int i = 0; i < flights.length; i++) {
                StringBuilder id = new StringBuilder();
                int len = 1 + rnd.nextInt(6);
                for (int k = 0; k < len; k++) {
                    id.append(alphabet.charAt(rnd.nextInt(alphabet.length())));
                }
                flights[i] = f(id.toString(), "R1", "2026-11-27 09:00", "2026-11-27 09:05", 1);
            }
            Flight[] expected = flights.clone();
            Arrays.sort(expected, Comparator.comparing(Flight::getFlightId));   // stable reference
            check(Arrays.equals(expected, Sorting.radixSortById(flights)), "radix sort differs from reference");
        }
    }

    private static void maxSubarray() {
        DisruptionAnalyzer.Analysis zero = DisruptionAnalyzer.analyze(new int[] {0, 0, 0, 0});
        check(zero.agree, "all-zero arrays must agree");
        check(zero.divideAndConquer.isEmpty(), "all-zero array has no disruption range");

        DisruptionAnalyzer.Analysis known = DisruptionAnalyzer.analyze(new int[] {0, 0, 3, 0, 2, 0, 0});
        eq(5, known.divideAndConquer.sum, "sum");
        eq(2, known.divideAndConquer.start, "start");
        eq(4, known.divideAndConquer.end, "end");

        Random rnd = new Random(42);
        for (int trial = 0; trial < 500; trial++) {
            int[] arr = new int[1 + rnd.nextInt(60)];
            for (int i = 0; i < arr.length; i++) {
                arr[i] = rnd.nextInt(4) == 0 ? rnd.nextInt(5) : 0;
            }
            check(DisruptionAnalyzer.analyze(arr).agree, "mismatch on " + Arrays.toString(arr));
        }
    }

    private static void strassen() {
        Random rnd = new Random(11);
        int[] sizes = {1, 2, 3, 4, 5, 6, 7, 8, 9, 17};
        for (int n : sizes) {
            long[][] a = randomMatrix(n, rnd);
            long[][] b = randomMatrix(n, rnd);
            long[][] expected = MatrixOps.multiplyClassical(a, b);
            // cutoff 1 forces the recursion all the way down, so padding and cropping are exercised
            check(Arrays.deepEquals(expected, MatrixOps.multiplyStrassen(a, b, 1)), "cutoff 1, n = " + n);
            check(Arrays.deepEquals(expected, MatrixOps.multiplyStrassen(a, b)), "default cutoff, n = " + n);
        }
        long[][] a = randomMatrix(5, rnd);
        long[][] identity = new long[5][5];
        for (int i = 0; i < 5; i++) {
            identity[i][i] = 1;
        }
        check(Arrays.deepEquals(a, MatrixOps.multiplyStrassen(a, identity, 1)), "A x I = A");
    }

    private static void consistencyAfterUpdates() throws IOException {
        Scheduler s = freshLoad();
        Flight[] all = s.allFlights();
        check(s.checkConsistency().isEmpty(), "after load");

        check(s.add(f("NEW1", "R1", "2026-11-28 00:00", "2026-11-28 00:05", 2)).isEmpty(), "add on a free slot");
        check(s.checkConsistency().isEmpty(), "after add");

        check(s.cancel(all[0].getFlightId()), "cancel");
        check(s.checkConsistency().isEmpty(), "after cancel");

        s.reschedule(all[1].getFlightId(), t("2026-11-28 01:00"));
        eq(t("2026-11-28 01:00"), s.find(all[1].getFlightId()).getStartTime(), "rescheduled start");
        check(s.checkConsistency().isEmpty(), "after reschedule");

        s.runwayClosure("R2", t("2026-11-27 12:00"), t("2026-11-27 13:00"));
        check(s.checkConsistency().isEmpty(), "after runway closure");

        s.massCancel(t("2026-11-27 18:00"), t("2026-11-27 19:00"));
        check(s.checkConsistency().isEmpty(), "after mass cancel");

        s.emergencyInsert(CrisisManager.officialEmergencyFlight(), true);
        check(s.checkConsistency().isEmpty(), "after emergency insert");
    }

    private static void perfectHash() {
        PerfectHash table = new PerfectHash(PerfectHash.RULE_IDS, new Random(42));
        for (int id : PerfectHash.RULE_IDS) {
            check(table.contains(id), id + " should be present");
        }
        for (int id : new int[] {0, 100, 102, 150, 200, 284, 300, 999999}) {
            check(!table.contains(id), id + " should be absent");
        }
        check(table.totalSlots() <= 5 * PerfectHash.RULE_IDS.length, "storage above 5n: " + table.totalSlots());
    }

    // ---------- tiny test framework and helpers ----------

    private static void test(String name, Body body) {
        try {
            body.run();
            passed++;
            System.out.println("PASS  " + name);
        } catch (Throwable e) {
            failed++;
            System.out.println("FAIL  " + name + "\n        " + e);
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static void eq(Object expected, Object actual, String what) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError(what + ": expected " + expected + " but got " + actual);
        }
    }

    private static LocalDateTime t(String text) {
        return CsvLoader.parseTime(text);
    }

    private static Flight f(String id, String runway, String start, String end, int priority) {
        return new Flight(id, "AA", "JFK", "BOS", runway, t(start), t(end), priority, "SCHEDULED");
    }

    // a 5-minute flight starting on the hour
    private static Flight at(String id, String runway, int hour) {
        String start = String.format("2026-11-27 %02d:00", hour);
        String end = String.format("2026-11-27 %02d:05", hour);
        return f(id, runway, start, end, 1);
    }

    private static List<Flight> list(Flight... flights) {
        return new ArrayList<>(Arrays.asList(flights));
    }

    private static String ids(List<Flight> flights) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < flights.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(flights.get(i).getFlightId());
        }
        return sb.toString();
    }

    private static long[][] randomMatrix(int n, Random rnd) {
        long[][] m = new long[n][n];
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                m[i][j] = rnd.nextInt(21) - 10;               // negatives too
            }
        }
        return m;
    }

    private static Scheduler freshLoad() throws IOException {
        Scheduler s = new Scheduler(new Random(42));
        s.loadFlights(CsvLoader.load(CSV).flights);
        return s;
    }
}
