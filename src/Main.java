// menu + batch runner (entry point)

package src;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.Scanner;

import src.hash.PerfectHash;

public class Main {

    private static final long SEED = 42;                       // fixed seed: results are reproducible
    private static final String DEFAULT_CSV = "data/airport_flights.csv";

    private Scheduler scheduler;                               // null until LOAD
    private boolean trace = false;

    // ---------- entry point ----------

    public static void main(String[] args) {
        Main app = new Main();
        if (args.length == 0) {
            app.runMenu();
        } else if (args.length == 1) {
            app.runBatch(args[0]);
        } else {
            System.out.println("Usage: java -cp out src.Main [command_file]");
        }
    }

    // ---------- batch mode ----------

    // One command per line. Blank lines and lines starting with # are ignored.
    private void runBatch(String path) {
        List<String> lines;
        try {
            lines = Files.readAllLines(Paths.get(path), StandardCharsets.UTF_8);
        } catch (IOException e) {
            System.out.println("Error: cannot read command file '" + path + "': " + e.getMessage());
            return;
        }
        for (String raw : lines) {
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            System.out.println("> " + line);
            if (!execute(line)) {
                break;
            }
            System.out.println();
        }
    }

    // ---------- interactive menu ----------

    private static final String[] MENU = {
        "LOAD", "STATS", "LIST_RUNWAY", "FIND", "ADD", "CANCEL", "RESCHEDULE", "CHECK_CONFLICT",
        "RUNWAY_CLOSURE", "EMERGENCY_INSERT", "MASS_CANCEL", "SORT_PRIORITY", "SORT_ID",
        "ANALYZE", "BENCHMARK", "RULES", "MATRIX", "TRACE", "HELP"
    };

    // A label ending in [x] has the default value x (used when the answer is empty).
    private static final String[][] PROMPTS = {
        {"CSV file [" + DEFAULT_CSV + "]"},
        {},
        {"Runway (e.g. R1)"},
        {"Flight ID"},
        {"Flight ID", "Airline", "Origin", "Destination", "Runway",
            "Start (YYYY-MM-DD HH:MM)", "End (YYYY-MM-DD HH:MM)", "Priority (1-3)"},
        {"Flight ID"},
        {"Flight ID", "New start (YYYY-MM-DD HH:MM)"},
        {"Runway", "Start (YYYY-MM-DD HH:MM)", "End (YYYY-MM-DD HH:MM)"},
        {"Runway", "Closure start (YYYY-MM-DD HH:MM)", "Closure end (YYYY-MM-DD HH:MM)"},
        {"Flight ID [EM90001]", "Airline [EM]", "Origin [JFK]", "Destination [BOS]", "Runway [R1]",
            "Start (YYYY-MM-DD HH:MM)", "End (YYYY-MM-DD HH:MM)", "Priority [1]"},
        {"Window start (YYYY-MM-DD HH:MM)", "Window end (YYYY-MM-DD HH:MM)"},
        {"Rows to show [20]"},
        {"Rows to show [20]"},
        {"Date YYYY-MM-DD (empty = date of the loaded flights)"},
        {"Mode: QUICK or FULL [QUICK]"},
        {"Extra rule IDs to look up (optional, separated by spaces)"},
        {"Strassen cutoff [64]"},
        {"ON or OFF [ON]"},
        {}
    };

    private void runMenu() {
        Scanner in = new Scanner(System.in);
        System.out.println("=== Airport Chaos: flight scheduling and crisis recovery ===");
        while (true) {
            printMenu();
            System.out.print("Choose an option: ");
            if (!in.hasNextLine()) {
                return;
            }
            String choice = in.nextLine().trim();
            if (choice.equals("0")) {
                return;
            }

            int idx;
            try {
                idx = Integer.parseInt(choice);
            } catch (NumberFormatException e) {
                System.out.println("Error: enter a number from the menu.\n");
                continue;
            }
            if (idx < 1 || idx > MENU.length) {
                System.out.println("Error: enter a number from the menu.\n");
                continue;
            }

            StringBuilder line = new StringBuilder(MENU[idx - 1]);
            for (String label : PROMPTS[idx - 1]) {
                line.append(' ').append(quote(ask(in, label)));
            }
            if (MENU[idx - 1].equals("EMERGENCY_INSERT")) {
                if (ask(in, "Insert at the offered slot if the requested one is busy? (y/n) [n]").equalsIgnoreCase("y")) {
                    line.append(" ACCEPT");
                }
            }
            System.out.println();
            execute(line.toString());
            System.out.println();
        }
    }

    private void printMenu() {
        System.out.println("--------------------------------------------");
        for (int i = 0; i < MENU.length; i++) {
            String name = MENU[i];
            if (name.equals("TRACE")) {
                name = "TRACE (currently " + (trace ? "ON" : "OFF") + ")";
            }
            System.out.println((i + 1 < 10 ? " " : "") + (i + 1) + ") " + name);
        }
        System.out.println(" 0) EXIT");
    }

    private static String ask(Scanner in, String label) {
        System.out.print(label + ": ");
        String value = in.hasNextLine() ? in.nextLine().trim() : "";
        if (value.isEmpty() && label.endsWith("]") && label.lastIndexOf('[') >= 0) {
            value = label.substring(label.lastIndexOf('[') + 1, label.length() - 1);
        }
        return value;
    }

    private static String quote(String value) {
        return (value.isEmpty() || value.contains(" ")) ? "\"" + value + "\"" : value;
    }

    // ---------- command dispatcher (shared by menu and batch) ----------

    // Returns false when the program should stop (EXIT / QUIT).
    boolean execute(String line) {
        List<String> t;
        try {
            t = tokenize(line);
        } catch (IllegalArgumentException e) {
            System.out.println("Error: " + e.getMessage());
            return true;
        }
        if (t.isEmpty()) {
            return true;
        }

        String cmd = t.get(0).toUpperCase();
        try {
            switch (cmd) {
                case "LOAD":             cmdLoad(t); break;
                case "STATS":            cmdStats(t); break;
                case "LIST_RUNWAY":      cmdListRunway(t); break;
                case "FIND":             cmdFind(t); break;
                case "ADD":              cmdAdd(t); break;
                case "CANCEL":           cmdCancel(t); break;
                case "RESCHEDULE":       cmdReschedule(t); break;
                case "CHECK_CONFLICT":   cmdCheckConflict(t); break;
                case "RUNWAY_CLOSURE":   cmdRunwayClosure(t); break;
                case "EMERGENCY_INSERT": cmdEmergencyInsert(t); break;
                case "MASS_CANCEL":      cmdMassCancel(t); break;
                case "SORT_PRIORITY":    cmdSort(t, true); break;
                case "SORT_ID":          cmdSort(t, false); break;
                case "ANALYZE":          cmdAnalyze(t); break;
                case "BENCHMARK":        cmdBenchmark(t); break;
                case "RULES":            cmdRules(t); break;
                case "MATRIX":           cmdMatrix(t); break;
                case "TRACE":            cmdTrace(t); break;
                case "HELP":             printHelp(); break;
                case "EXIT":
                case "QUIT":
                    return false;
                default:
                    System.out.println("Error: unknown command '" + t.get(0) + "'. Type HELP for the list.");
            }
        } catch (IllegalArgumentException | IllegalStateException e) {
            System.out.println("Error: " + e.getMessage());
        }
        return true;
    }

    // ---------- commands ----------

    private void cmdLoad(List<String> t) {
        expect(t, 2, "LOAD <csv_file>");
        String path = t.get(1);

        CsvLoader.Result csv;
        try {
            csv = CsvLoader.load(path);
        } catch (IOException e) {
            throw new IllegalArgumentException("cannot read '" + path + "': " + e.getMessage());
        }

        scheduler = new Scheduler(new Random(SEED));         // a fresh load resets all state
        Scheduler.LoadReport report = scheduler.loadFlights(csv.flights);
        applyTrace();

        int rejected = csv.errors.size() + report.rejected.size();
        System.out.println("Loaded " + report.loaded + " flights from " + path
                + " (rows read: " + csv.rowsRead + ", rejected: " + rejected + ").");
        List<String> problems = new ArrayList<>(csv.errors);
        problems.addAll(report.rejected);
        for (int i = 0; i < problems.size() && i < 10; i++) {
            System.out.println("  rejected " + problems.get(i));
        }
        if (problems.size() > 10) {
            System.out.println("  ... and " + (problems.size() - 10) + " more");
        }
    }

    private void cmdStats(List<String> t) {
        expect(t, 1, "STATS");
        requireLoaded();
        System.out.println(scheduler.stats());
        List<String> problems = scheduler.checkConsistency();
        if (problems.isEmpty()) {
            System.out.println("Registry/BST consistency: OK");
        } else {
            System.out.println("Registry/BST consistency: PROBLEMS");
            for (String p : problems) {
                System.out.println("  " + p);
            }
        }
    }

    private void cmdListRunway(List<String> t) {
        expect(t, 2, "LIST_RUNWAY <runway>");
        requireLoaded();
        List<Flight> flights = scheduler.listRunway(t.get(1));
        if (flights.isEmpty()) {
            System.out.println("Runway " + t.get(1) + " has no active flights.");
            return;
        }
        System.out.println("Runway " + t.get(1) + ": " + flights.size() + " active flights in start-time order");
        for (Flight f : flights) {
            System.out.println("  " + describe(f));
        }
    }

    private void cmdFind(List<String> t) {
        expect(t, 2, "FIND <flight_id>");
        requireLoaded();
        Flight f = scheduler.find(t.get(1));
        System.out.println(f == null ? "Flight " + t.get(1) + " not found." : describe(f));
    }

    private void cmdAdd(List<String> t) {
        expect(t, 9, "ADD <id> <airline> <origin> <dest> <runway> <start> <end> <priority>");
        requireLoaded();
        Flight f = newFlight(t, 1);
        List<Flight> conflicts = scheduler.add(f);
        if (conflicts.isEmpty()) {
            System.out.println("Added: " + describe(f));
        } else {
            System.out.println("Not added: " + f.getFlightId() + " conflicts with " + ids(conflicts));
        }
    }

    private void cmdCancel(List<String> t) {
        expect(t, 2, "CANCEL <flight_id>");
        requireLoaded();
        boolean done = scheduler.cancel(t.get(1));
        System.out.println(done ? "Cancelled " + t.get(1) + "." : t.get(1) + " was already cancelled.");
    }

    private void cmdReschedule(List<String> t) {
        expect(t, 3, "RESCHEDULE <flight_id> <new_start>");
        requireLoaded();
        List<Flight> conflicts = scheduler.reschedule(t.get(1), time(t.get(2)));
        if (conflicts.isEmpty()) {
            System.out.println("Rescheduled: " + describe(scheduler.find(t.get(1))));
        } else {
            System.out.println("Not rescheduled: new slot conflicts with " + ids(conflicts));
        }
    }

    private void cmdCheckConflict(List<String> t) {
        expect(t, 4, "CHECK_CONFLICT <runway> <start> <end>");
        requireLoaded();
        List<Flight> conflicts = scheduler.checkConflict(t.get(1), time(t.get(2)), time(t.get(3)));
        if (conflicts.isEmpty()) {
            System.out.println("No conflict on " + t.get(1) + " for that interval.");
        } else {
            System.out.println("CONFLICT on " + t.get(1) + " with " + conflicts.size() + " flight(s):");
            for (Flight f : conflicts) {
                System.out.println("  " + describe(f));
            }
        }
    }

    private void cmdRunwayClosure(List<String> t) {
        expect(t, 4, "RUNWAY_CLOSURE <runway> <start> <end>");
        requireLoaded();
        System.out.print(scheduler.runwayClosure(t.get(1), time(t.get(2)), time(t.get(3))));
    }

    private void cmdEmergencyInsert(List<String> t) {
        if (t.size() != 9 && t.size() != 10) {
            throw new IllegalArgumentException(
                    "usage: EMERGENCY_INSERT <id> <airline> <origin> <dest> <runway> <start> <end> <priority> [ACCEPT]");
        }
        boolean accept = false;
        if (t.size() == 10) {
            if (!t.get(9).equalsIgnoreCase("ACCEPT")) {
                throw new IllegalArgumentException("last argument must be ACCEPT (or omitted)");
            }
            accept = true;
        }
        requireLoaded();

        CrisisManager.Report r = scheduler.emergencyInsert(newFlight(t, 1), accept);
        System.out.print(r);
        if (!r.inserted && r.proposedStart != null) {
            System.out.println("(repeat the command with ACCEPT to insert at the offered slot)");
        }
    }

    private void cmdMassCancel(List<String> t) {
        expect(t, 3, "MASS_CANCEL <start> <end>");
        requireLoaded();
        System.out.print(scheduler.massCancel(time(t.get(1)), time(t.get(2))));
    }

    private void cmdAnalyze(List<String> t) {
        if (t.size() > 2) {
            throw new IllegalArgumentException("usage: ANALYZE [YYYY-MM-DD]");
        }
        requireLoaded();
        LocalDate day;
        try {
            day = (t.size() == 2 && !t.get(1).isEmpty()) ? LocalDate.parse(t.get(1)) : simulationDay();
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("invalid date '" + t.get(1) + "' (expected YYYY-MM-DD)");
        }

        DisruptionAnalyzer.Analysis a = DisruptionAnalyzer.analyze(scheduler.allFlights(), day);
        System.out.println("Disruption analysis for " + day + " ("
                + DisruptionAnalyzer.BUCKET_MINUTES + "-minute buckets, load = DELAYED or CANCELLED flights by original start)");
        System.out.println("Divide and conquer: " + a.divideAndConquer.describe(day));
        System.out.println("O(n^2) reference:   " + a.reference.describe(day));
        System.out.println("Results agree: " + (a.agree ? "YES" : "NO"));
    }

    private void cmdSort(List<String> t, boolean byPriority) {
        String name = byPriority ? "SORT_PRIORITY" : "SORT_ID";
        if (t.size() > 2) {
            throw new IllegalArgumentException("usage: " + name + " [rows_to_show]");
        }
        requireLoaded();
        int limit = (t.size() == 2) ? integer(t.get(1), "rows to show") : 20;

        Flight[] all = scheduler.allFlights();
        Flight[] sorted;
        if (byPriority) {
            // sort by ID first, then by priority: counting sort is stable, so equal priorities stay in ID order
            sorted = Sorting.countingSortByPriority(Sorting.radixSortById(all));
            System.out.println("Counting sort by priority (stable: equal priorities keep flight_id order)");
        } else {
            sorted = Sorting.radixSortById(all);
            System.out.println("LSD radix sort by flight_id");
        }
        for (int i = 0; i < sorted.length && i < limit; i++) {
            System.out.println("  " + describe(sorted[i]));
        }
        if (sorted.length > limit) {
            System.out.println("  ... " + (sorted.length - limit) + " more");
        }
    }

    private void cmdBenchmark(List<String> t) {
        if (t.size() > 2 || (t.size() == 2
                && !t.get(1).equalsIgnoreCase("QUICK") && !t.get(1).equalsIgnoreCase("FULL"))) {
            throw new IllegalArgumentException("usage: BENCHMARK [QUICK|FULL]");
        }
        boolean quick = t.size() == 2 && t.get(1).equalsIgnoreCase("QUICK");
        boolean wasTracing = trace;
        trace = false;                                       // trace output would swamp the timings
        applyTrace();
        try {
            Benchmark.run(quick);
        } finally {
            trace = wasTracing;
            applyTrace();
        }
    }

    // The simulation date is taken from the loaded data (earliest original start), not hard-coded.
    private LocalDate simulationDay() {
        Flight[] all = scheduler.allFlights();
        if (all.length == 0) {
            throw new IllegalStateException("no flights loaded");
        }
        LocalDate day = all[0].getOriginalStartTime().toLocalDate();
        for (Flight f : all) {
            LocalDate d = f.getOriginalStartTime().toLocalDate();
            if (d.isBefore(day)) {
                day = d;
            }
        }
        return day;
    }

    // Part G: two-level FKS perfect hashing over the 20 fixed crisis rule IDs. Needs no LOAD.
    private void cmdRules(List<String> t) {
        List<Integer> extra = new ArrayList<>();
        for (int i = 1; i < t.size(); i++) {
            if (!t.get(i).isEmpty()) {
                extra.add(integer(t.get(i), "rule ID"));
            }
        }

        PerfectHash table = new PerfectHash(PerfectHash.RULE_IDS, new Random(SEED));
        System.out.println("=== RULES: FKS static perfect hashing of the 20 crisis rule IDs ===");
        System.out.println(table.storageReport());

        System.out.println("Present lookups (every stored rule ID):");
        int found = 0;
        for (int id : PerfectHash.RULE_IDS) {
            boolean hit = table.contains(id);
            if (hit) {
                found++;
            }
            System.out.println("  " + id + " -> " + (hit ? "FOUND" : "NOT FOUND"));
        }
        System.out.println("  " + found + " of " + PerfectHash.RULE_IDS.length + " stored IDs found");

        System.out.println("Absent lookups (IDs that are not rules):");
        int[] absent = {100, 102, 150, 200, 284, 300, 0, 999999};
        for (int id : absent) {
            System.out.println("  " + id + " -> " + (table.contains(id) ? "FOUND" : "NOT FOUND"));
        }

        if (!extra.isEmpty()) {
            System.out.println("Your lookups:");
            for (int id : extra) {
                System.out.println("  " + id + " -> " + (table.contains(id) ? "FOUND" : "NOT FOUND"));
            }
        }
    }

    // Part F: origin-to-destination flight-count matrix A and the two-leg route-count proxy A x A.
    private void cmdMatrix(List<String> t) {
        if (t.size() > 2) {
            throw new IllegalArgumentException("usage: MATRIX [strassen_cutoff]");
        }
        requireLoaded();
        int cutoff = (t.size() == 2 && !t.get(1).isEmpty()) ? integer(t.get(1), "cutoff") : MatrixOps.DEFAULT_CUTOFF;
        if (cutoff < 1) {
            throw new IllegalArgumentException("cutoff must be at least 1");
        }

        Flight[] all = scheduler.allFlights();
        String[] airports = MatrixOps.airportCodes(all);
        long[][] a = MatrixOps.buildFlightMatrix(all, airports);
        long[][] classical = MatrixOps.multiplyClassical(a, a);
        long[][] strassen = MatrixOps.multiplyStrassen(a, a, cutoff);
        boolean equal = Arrays.deepEquals(classical, strassen);

        int n = airports.length;
        System.out.println("=== MATRIX: origin-to-destination flight counts ===");
        System.out.println("Airports (" + n + ", lexicographic order): " + String.join(" ", airports));
        System.out.println("A[i][j] = number of flights from airport i to airport j (all " + all.length + " flights counted)");
        printMatrix("A", airports, a);
        System.out.println("A x A = two-leg route-count proxy (NOT passenger flow, NOT a guaranteed connection count)");
        printMatrix("A x A (classical O(n^3))", airports, classical);

        long sumA = 0;
        long sumA2 = 0;
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                sumA += a[i][j];
                sumA2 += classical[i][j];
            }
        }
        System.out.println("Sum of A = " + sumA + ", sum of A x A = " + sumA2);
        System.out.println("Strassen (cutoff " + cutoff + ", zero-padded to " + paddedSize(n) + "x" + paddedSize(n)
                + ", cropped back to " + n + "x" + n + ") equals classical: " + (equal ? "YES" : "NO"));
        System.out.println("Timings for several sizes: BENCHMARK");
    }

    private static int paddedSize(int n) {
        int m = 1;
        while (m < n) {
            m *= 2;
        }
        return m;
    }

    private static void printMatrix(String title, String[] airports, long[][] m) {
        int n = airports.length;
        if (n > 20) {
            System.out.println(title + ": " + n + "x" + n + " matrix (too large to print; totals shown below)");
            return;
        }
        int width = 4;
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                width = Math.max(width, String.valueOf(m[i][j]).length() + 1);
            }
        }
        System.out.println(title + ":");
        StringBuilder head = new StringBuilder(String.format("%-5s", ""));
        for (String code : airports) {
            head.append(String.format("%" + width + "s", code));
        }
        System.out.println(head);
        for (int i = 0; i < n; i++) {
            StringBuilder row = new StringBuilder(String.format("%-5s", airports[i]));
            for (int j = 0; j < n; j++) {
                row.append(String.format("%" + width + "d", m[i][j]));
            }
            System.out.println(row);
        }
    }

    private void cmdTrace(List<String> t) {
        expect(t, 2, "TRACE ON|OFF");
        String v = t.get(1).toUpperCase();
        if (!v.equals("ON") && !v.equals("OFF")) {
            throw new IllegalArgumentException("usage: TRACE ON|OFF");
        }
        trace = v.equals("ON");
        applyTrace();
        System.out.println("Trace " + (trace ? "ON" : "OFF") + ".");
    }

    private void applyTrace() {
        if (scheduler != null) {
            scheduler.setTrace(trace);
        } else {
            src.runway.RunwayBST.trace = trace;
            Sorting.trace = trace;
        }
    }

    private static void printHelp() {
        System.out.println("Commands (timestamps in quotes, format \"YYYY-MM-DD HH:MM\"):");
        System.out.println("  LOAD <csv_file>                                   load flights (resets all state)");
        System.out.println("  STATS                                             counts, hash table and BST statistics");
        System.out.println("  LIST_RUNWAY <runway>                              active flights in start-time order");
        System.out.println("  FIND <flight_id>                                  look up a flight");
        System.out.println("  ADD <id> <airline> <origin> <dest> <runway> <start> <end> <priority>");
        System.out.println("  CANCEL <flight_id>");
        System.out.println("  RESCHEDULE <flight_id> <new_start>                keeps the duration");
        System.out.println("  CHECK_CONFLICT <runway> <start> <end>");
        System.out.println("  RUNWAY_CLOSURE <runway> <start> <end>             scenario A");
        System.out.println("  EMERGENCY_INSERT <id> <airline> <origin> <dest> <runway> <start> <end> <priority> [ACCEPT]");
        System.out.println("                                                    scenario B");
        System.out.println("  MASS_CANCEL <start> <end>                         scenario C");
        System.out.println("  SORT_PRIORITY [rows]   SORT_ID [rows]");
        System.out.println("  ANALYZE [YYYY-MM-DD]                              max-disruption range (default: date of loaded flights)");
        System.out.println("  BENCHMARK [QUICK|FULL]                            timing experiments (default FULL)");
        System.out.println("  RULES [rule_id ...]                               FKS perfect hashing of the 20 rule IDs (no LOAD needed)");
        System.out.println("  MATRIX [strassen_cutoff]                          airport flight-count matrix A and A x A, classical vs Strassen");
        System.out.println("  TRACE ON|OFF                                      show hash probes, BST paths, sorting passes");
        System.out.println("  HELP   EXIT");
    }

    // ---------- helpers ----------

    private void requireLoaded() {
        if (scheduler == null) {
            throw new IllegalStateException("no data loaded; use LOAD <csv_file> first");
        }
    }

    private static void expect(List<String> t, int count, String usage) {
        if (t.size() != count) {
            throw new IllegalArgumentException("usage: " + usage);
        }
    }

    // builds a SCHEDULED flight from tokens: id airline origin dest runway start end priority
    private static Flight newFlight(List<String> t, int from) {
        return new Flight(t.get(from), t.get(from + 1), t.get(from + 2), t.get(from + 3), t.get(from + 4),
                time(t.get(from + 5)), time(t.get(from + 6)),
                integer(t.get(from + 7), "priority"), "SCHEDULED");
    }

    private static LocalDateTime time(String text) {
        return CsvLoader.parseTime(text);
    }

    private static int integer(String text, String what) {
        try {
            return Integer.parseInt(text.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(what + " must be an integer: '" + text + "'");
        }
    }

    private static String fmt(LocalDateTime t) {
        return CsvLoader.TIME_FORMAT.format(t);
    }

    private static String ids(List<Flight> flights) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < flights.size(); i++) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append(flights.get(i).getFlightId());
        }
        return sb.toString();
    }

    private static String describe(Flight f) {
        String s = String.format("%-8s %-3s %s->%s %-3s %s - %s P%d %s",
                f.getFlightId(), f.getAirline(), f.getOrigin(), f.getDestination(), f.getRunway(),
                fmt(f.getStartTime()), fmt(f.getEndTime()), f.getPriority(), f.getStatus());
        if (!f.getStartTime().equals(f.getOriginalStartTime())) {
            s += " (originally " + fmt(f.getOriginalStartTime()) + ")";
        }
        return s;
    }

    // splits on spaces, but keeps "quoted text" together as one token
    static List<String> tokenize(String line) {
        List<String> tokens = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean inQuotes = false;
        boolean started = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"') {
                inQuotes = !inQuotes;
                started = true;
            } else if (Character.isWhitespace(c) && !inQuotes) {
                if (started) {
                    tokens.add(cur.toString());
                    cur.setLength(0);
                    started = false;
                }
            } else {
                cur.append(c);
                started = true;
            }
        }
        if (inQuotes) {
            throw new IllegalArgumentException("unclosed quote");
        }
        if (started) {
            tokens.add(cur.toString());
        }
        return tokens;
    }
}