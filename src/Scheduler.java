// conflict checks + crisis recovery (Malak)

package src;

import src.hash.FlightHashTable;
import src.runway.Node;
import src.runway.RunwayBST;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Holds the live state: the flight registry (hash table) plus one BST per runway.
 * Every change goes through this class, so the registry and the BSTs stay synchronized.
 * Active flights (SCHEDULED or DELAYED) are in both; CANCELLED flights stay in the registry only.
 * The three crisis scenarios are carried out by CrisisManager.
 */
public class Scheduler {

    private final FlightHashTable registry;
    private final List<RunwayBST> trees = new ArrayList<>();   // kept sorted by runway name

    public Scheduler(Random rng) {
        this.registry = new FlightHashTable(16, rng);
    }

    // ---------- result type ----------

    public static class LoadReport {
        public int loaded;
        public final List<String> rejected = new ArrayList<>();
    }

    // ---------- loading and basic operations ----------

    public LoadReport loadFlights(List<Flight> flights) {
        LoadReport report = new LoadReport();
        for (Flight f : flights) {
            if (registry.find(f.getFlightId()) != null) {
                report.rejected.add(f.getFlightId() + ": duplicate flight_id");
                continue;
            }
            if (!"CANCELLED".equals(f.getStatus())) {
                RunwayBST tree = treeFor(f.getRunway(), true);
                if (tree.hasConflict(f.getStartTime(), f.getEndTime())) {
                    report.rejected.add(f.getFlightId() + ": overlaps another flight on " + f.getRunway());
                    continue;
                }
                tree.insert(f);
            }
            registry.insert(f);
            report.loaded++;
        }
        return report;
    }

    public Flight find(String id) {
        return registry.find(id);
    }

    public Flight[] allFlights() {
        return registry.toArray();
    }

    public List<Flight> listRunway(String runway) {
        RunwayBST tree = treeFor(runway, false);
        return tree == null ? new ArrayList<Flight>() : tree.inorder();
    }

    // Flights that would overlap [start, end) on the runway.
    public List<Flight> checkConflict(String runway, LocalDateTime start, LocalDateTime end) {
        requireInterval(start, end);
        RunwayBST tree = treeFor(runway, false);
        return tree == null ? new ArrayList<Flight>() : tree.findConflicts(start, end);
    }

    // Adds a flight. Returns the conflicting flights (and adds nothing) if the slot is taken.
    public List<Flight> add(Flight f) {
        requireNewId(f.getFlightId());
        RunwayBST tree = treeFor(f.getRunway(), true);
        List<Flight> conflicts = tree.findConflicts(f.getStartTime(), f.getEndTime());
        if (conflicts.isEmpty()) {
            tree.insert(f);
            registry.insert(f);
        }
        return conflicts;
    }

    // Returns false if the flight was already cancelled.
    public boolean cancel(String id) {
        Flight f = requireFlight(id);
        if ("CANCELLED".equals(f.getStatus())) {
            return false;
        }
        removeFromTree(f);
        f.setStatus("CANCELLED");
        return true;
    }

    // Moves a flight to a new start, keeping its duration. Returns the conflicting flights
    // (and leaves the flight where it was) if the new slot is taken.
    public List<Flight> reschedule(String id, LocalDateTime newStart) {
        Flight f = requireFlight(id);
        if ("CANCELLED".equals(f.getStatus())) {
            throw new IllegalArgumentException(id + " is cancelled and cannot be rescheduled");
        }
        Duration duration = Duration.between(f.getStartTime(), f.getEndTime());
        LocalDateTime newEnd = newStart.plus(duration);
        RunwayBST tree = treeFor(f.getRunway(), false);

        removeFromTree(f);                                   // delete with the OLD key first
        List<Flight> conflicts = tree.findConflicts(newStart, newEnd);
        if (!conflicts.isEmpty()) {
            tree.insert(f);                                  // put it back unchanged
            return conflicts;
        }
        f.setTimes(newStart, newEnd);
        f.setStatus(newStart.equals(f.getOriginalStartTime()) ? "SCHEDULED" : "DELAYED");
        tree.insert(f);
        return conflicts;
    }

    // ---------- crisis recovery (see CrisisManager) ----------

    // Scenario A: runway closure with priority-ordered rescheduling or cancellation.
    public CrisisManager.Report runwayClosure(String runway, LocalDateTime start, LocalDateTime end) {
        return manager().runwayClosure(runway, start, end);
    }

    // Scenario B: emergency flight. Inserts if free; otherwise offers the earliest later slot.
    public CrisisManager.Report emergencyInsert(Flight f, boolean acceptOffer) {
        requireNewId(f.getFlightId());
        treeFor(f.getRunway(), true);                        // allow a runway with no flights yet
        return manager().emergencyInsert(f, acceptOffer);
    }

    // Scenario C: cancel every active flight starting in [start, end), on all runways.
    public CrisisManager.Report massCancel(LocalDateTime start, LocalDateTime end) {
        return manager().massCancel(start, end);
    }

    // built fresh each time so it always sees the current set of runway BSTs
    private CrisisManager manager() {
        return new CrisisManager(registry, trees.toArray(new RunwayBST[0]));
    }

    // ---------- statistics and checks ----------

    public String stats() {
        Flight[] all = registry.toArray();
        int scheduled = 0;
        int delayed = 0;
        int cancelled = 0;
        long totalDelay = 0;
        for (Flight f : all) {
            if ("CANCELLED".equals(f.getStatus())) {
                cancelled++;
            } else if ("DELAYED".equals(f.getStatus())) {
                delayed++;
                totalDelay += Duration.between(f.getOriginalStartTime(), f.getStartTime()).toMinutes();
            } else {
                scheduled++;
            }
        }

        StringBuilder sb = new StringBuilder();
        sb.append("Flights: ").append(all.length)
          .append(" (SCHEDULED ").append(scheduled)
          .append(", DELAYED ").append(delayed)
          .append(", CANCELLED ").append(cancelled).append(")\n");
        sb.append("Total delay of delayed flights: ").append(totalDelay).append(" min\n");
        sb.append("Registry: ").append(registry).append('\n');
        for (RunwayBST tree : trees) {
            sb.append("Runway ").append(tree.getRunway()).append(": ")
              .append(tree.size()).append(" active flights, BST height ").append(tree.height()).append('\n');
        }
        return sb.toString().trim();
    }

    // Empty list = the registry and the BSTs agree.
    public List<String> checkConsistency() {
        boolean oldTrace = RunwayBST.trace;
        RunwayBST.trace = false;                             // do not flood the output with search paths
        try {
            List<String> problems = new ArrayList<>();
            int active = 0;
            for (Flight f : registry.toArray()) {
                RunwayBST tree = treeFor(f.getRunway(), false);
                Node n = (tree == null) ? null : tree.search(f.getStartTime(), f.getFlightId());
                if ("CANCELLED".equals(f.getStatus())) {
                    if (n != null) {
                        problems.add(f.getFlightId() + " is CANCELLED but still in the BST");
                    }
                } else {
                    active++;
                    if (n == null || n.flight != f) {
                        problems.add(f.getFlightId() + " is active but missing from the BST of " + f.getRunway());
                    }
                }
            }
            int inTrees = 0;
            for (RunwayBST tree : trees) {
                inTrees += tree.size();
            }
            if (inTrees != active) {
                problems.add("BSTs hold " + inTrees + " flights but the registry has " + active + " active");
            }
            return problems;
        } finally {
            RunwayBST.trace = oldTrace;
        }
    }

    public void setTrace(boolean on) {
        RunwayBST.trace = on;
        Sorting.trace = on;
        registry.setTrace(on);
    }

    // ---------- helpers ----------

    // BST for a runway; created on demand when create is true, otherwise null if unknown.
    private RunwayBST treeFor(String runway, boolean create) {
        int i = 0;
        while (i < trees.size() && trees.get(i).getRunway().compareTo(runway) < 0) {
            i++;
        }
        if (i < trees.size() && trees.get(i).getRunway().equals(runway)) {
            return trees.get(i);
        }
        if (!create) {
            return null;
        }
        RunwayBST tree = new RunwayBST(runway);
        trees.add(i, tree);
        return tree;
    }

    private void removeFromTree(Flight f) {
        RunwayBST tree = treeFor(f.getRunway(), false);
        if (tree == null || tree.delete(f.getStartTime(), f.getFlightId()) == null) {
            throw new IllegalStateException("BST and registry are out of sync for " + f.getFlightId());
        }
    }

    private Flight requireFlight(String id) {
        Flight f = registry.find(id);
        if (f == null) {
            throw new IllegalArgumentException("unknown flight_id " + id);
        }
        return f;
    }

    private void requireNewId(String id) {
        if (!CsvLoader.isValidFlightId(id)) {
            throw new IllegalArgumentException("flight_id must be alphanumeric: " + id);
        }
        if (registry.find(id) != null) {
            throw new IllegalArgumentException("duplicate flight_id " + id);
        }
    }

    private static void requireInterval(LocalDateTime start, LocalDateTime end) {
        if (start == null || end == null || !start.isBefore(end)) {
            throw new IllegalArgumentException("start must be before end");
        }
    }
}
