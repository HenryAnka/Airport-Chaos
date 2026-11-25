// crisis recovery scenarios A, B and C (Malak)

package src;

import src.hash.FlightHashTable;
import src.runway.RunwayBST;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public class CrisisManager {

    public static final int STEP_MINUTES = 5;
    public static final int MAX_DELAY_MINUTES = 120;

    private static final DateTimeFormatter FMT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private static class RecoveryOrder implements Comparator<Flight> {
        @Override
        public int compare(Flight a, Flight b) {
            if (a.getPriority() != b.getPriority()) {
                return Integer.compare(a.getPriority(), b.getPriority());
            }
            int c = a.getOriginalStartTime().compareTo(b.getOriginalStartTime());
            if (c != 0) return c;
            return a.getFlightId().compareTo(b.getFlightId());
        }
    }

    private static class StartThenId implements Comparator<Flight> {
        @Override
        public int compare(Flight a, Flight b) {
            int c = a.getStartTime().compareTo(b.getStartTime());
            if (c != 0) return c;
            return a.getFlightId().compareTo(b.getFlightId());
        }
    }

    private static final Comparator<Flight> RECOVERY_ORDER = new RecoveryOrder();
    private static final Comparator<Flight> START_THEN_ID = new StartThenId();

    private final FlightHashTable registry;
    private final RunwayBST[] trees;

    public CrisisManager(FlightHashTable registry, RunwayBST[] trees) {
        this.registry = registry;
        this.trees = trees;
    }

    private RunwayBST treeFor(String runway) {
        for (int i = 0; i < trees.length; i++) {
            if (trees[i].getRunway().equals(runway)) {
                return trees[i];
            }
        }
        throw new IllegalArgumentException("Unknown runway: " + runway);
    }

    public static class Entry {
        public final String flightId;
        public final int priority;
        public final String runway;
        public final LocalDateTime oldStart;
        public final LocalDateTime oldEnd;
        public final LocalDateTime newStart;
        public final LocalDateTime newEnd;
        public final String status;
        public final long delayMinutes;

        public Entry(String flightId, int priority, String runway,
                     LocalDateTime oldStart, LocalDateTime oldEnd,
                     LocalDateTime newStart, LocalDateTime newEnd,
                     String status, long delayMinutes) {
            this.flightId = flightId;
            this.priority = priority;
            this.runway = runway;
            this.oldStart = oldStart;
            this.oldEnd = oldEnd;
            this.newStart = newStart;
            this.newEnd = newEnd;
            this.status = status;
            this.delayMinutes = delayMinutes;
        }

        @Override
        public String toString() {
            return String.format("%-9s %s P%d  old %s to %s  |  new %s to %s  |  %-9s  delay=%d min",
                    flightId, runway, priority,
                    fmt(oldStart), fmt(oldEnd),
                    fmt(newStart), fmt(newEnd),
                    status, delayMinutes);
        }
    }

    public static class Report {
        public final String type;
        public final String description;
        public final List<Entry> entries = new ArrayList<Entry>();
        public final List<String> conflictIds = new ArrayList<String>();
        public int affected;
        public int delayed;
        public int cancelled;
        public long totalDelayMinutes;
        public LocalDateTime proposedStart;
        public boolean inserted;
        public String message = "";

        public Report(String type, String description) {
            this.type = type;
            this.description = description;
        }

        void add(Entry e) {
            entries.add(e);
            affected++;
            if ("DELAYED".equals(e.status)) {
                delayed++;
                totalDelayMinutes += e.delayMinutes;
            } else if ("CANCELLED".equals(e.status)) {
                cancelled++;
            }
        }

        @Override
        public String toString() {
            StringBuilder sb = new StringBuilder();
            sb.append("=== ").append(type).append(" ===\n");
            sb.append(description).append("\n");
            if (!message.isEmpty()) sb.append(message).append("\n");
            if (!conflictIds.isEmpty()) {
                sb.append("Conflicting flights: ").append(String.join(", ", conflictIds)).append("\n");
            }
            if (proposedStart != null) {
                sb.append("Earliest feasible slot: ").append(fmt(proposedStart)).append("\n");
            }
            for (Entry e : entries) {
                sb.append("  ").append(e).append("\n");
            }
            sb.append("Affected: ").append(affected)
              .append(" | Delayed: ").append(delayed)
              .append(" | Cancelled: ").append(cancelled)
              .append(" | Total delay: ").append(totalDelayMinutes).append(" min\n");
            return sb.toString();
        }
    }

    public Report runwayClosure(String runway, LocalDateTime closeStart, LocalDateTime closeEnd) {
        if (runway == null || runway.isEmpty()) {
            throw new IllegalArgumentException("Runway is required");
        }
        if (closeStart == null || closeEnd == null || !closeStart.isBefore(closeEnd)) {
            throw new IllegalArgumentException("Closure start must be before closure end");
        }

        RunwayBST tree = treeFor(runway);

        Report rep = new Report("RUNWAY_CLOSURE",
                "Runway " + runway + " closed " + fmt(closeStart) + " to " + fmt(closeEnd));

        List<Flight> affected = new ArrayList<Flight>(tree.findConflicts(closeStart, closeEnd));
        affected.sort(RECOVERY_ORDER);

        for (Flight f : affected) {
            tree.delete(f.getStartTime(), f.getFlightId());
        }

        for (Flight f : affected) {
            LocalDateTime oldStart = f.getStartTime();
            LocalDateTime oldEnd = f.getEndTime();
            Duration duration = Duration.between(oldStart, oldEnd);
            LocalDateTime limit = f.getOriginalStartTime().plusMinutes(MAX_DELAY_MINUTES);

            LocalDateTime placed = tree.earliestFreeSlot(closeEnd, duration, limit);

            if (placed != null) {
                LocalDateTime placedEnd = placed.plus(duration);
                f.setTimes(placed, placedEnd);
                f.setStatus("DELAYED");
                tree.insert(f);
                long delay = Duration.between(f.getOriginalStartTime(), placed).toMinutes();
                rep.add(new Entry(f.getFlightId(), f.getPriority(), f.getRunway(),
                        oldStart, oldEnd, placed, placedEnd, "DELAYED", delay));
            } else {
                f.setStatus("CANCELLED");
                rep.add(new Entry(f.getFlightId(), f.getPriority(), f.getRunway(),
                        oldStart, oldEnd, null, null, "CANCELLED", 0));
            }
        }
        return rep;
    }

    public static Flight officialEmergencyFlight() {
        return new Flight("EM90001", "EM", "JFK", "BOS", "R1",
                LocalDateTime.of(2026, 11, 27, 9, 0),
                LocalDateTime.of(2026, 11, 27, 9, 5),
                1, "SCHEDULED");
    }

    public Report emergencyInsert(Flight f, boolean acceptOffer) {
        if (f == null) {
            throw new IllegalArgumentException("Emergency flight is required");
        }
        if (registry.find(f.getFlightId()) != null) {
            throw new IllegalArgumentException("Duplicate flight ID: " + f.getFlightId());
        }

        RunwayBST tree = treeFor(f.getRunway());

        Report rep = new Report("EMERGENCY_INSERT",
                "Emergency flight " + f.getFlightId() + " on " + f.getRunway()
                        + " " + fmt(f.getStartTime()) + " to " + fmt(f.getEndTime()));

        List<Flight> conflicts = new ArrayList<Flight>(
                tree.findConflicts(f.getStartTime(), f.getEndTime()));

        if (conflicts.isEmpty()) {
            registry.insert(f);
            tree.insert(f);
            rep.inserted = true;
            rep.message = "No conflict. Inserted at requested slot.";
            return rep;
        }

        conflicts.sort(START_THEN_ID);
        for (Flight c : conflicts) {
            rep.conflictIds.add(c.getFlightId());
        }

        Duration duration = Duration.between(f.getStartTime(), f.getEndTime());
        LocalDateTime candidate = f.getStartTime().plusMinutes(STEP_MINUTES);
        while (tree.hasConflict(candidate, candidate.plus(duration))) {
            candidate = candidate.plusMinutes(STEP_MINUTES);
        }
        rep.proposedStart = candidate;

        if (!acceptOffer) {
            rep.message = "Requested slot conflicts. No flight was inserted or moved.";
            return rep;
        }

        Flight placed = new Flight(f.getFlightId(), f.getAirline(), f.getOrigin(),
                f.getDestination(), f.getRunway(),
                candidate, candidate.plus(duration), f.getPriority(), "SCHEDULED");
        registry.insert(placed);
        tree.insert(placed);
        rep.inserted = true;
        rep.message = "Requested slot conflicts. Inserted at earliest feasible slot. No existing flight was moved.";
        return rep;
    }

    public Report massCancel(LocalDateTime from, LocalDateTime to) {
        if (from == null || to == null || !from.isBefore(to)) {
            throw new IllegalArgumentException("Start must be before end");
        }

        Report rep = new Report("MASS_CANCEL",
                "Cancel all active flights starting in [" + fmt(from) + ", " + fmt(to) + ")");

        List<Flight> targets = new ArrayList<Flight>();
        Flight[] all = registry.toArray();
        for (Flight f : all) {
            if ("CANCELLED".equals(f.getStatus())) continue;
            LocalDateTime s = f.getStartTime();
            if (!s.isBefore(from) && s.isBefore(to)) {
                targets.add(f);
            }
        }
        targets.sort(RECOVERY_ORDER);

        for (Flight f : targets) {
            LocalDateTime oldStart = f.getStartTime();
            LocalDateTime oldEnd = f.getEndTime();
            treeFor(f.getRunway()).delete(oldStart, f.getFlightId());
            f.setStatus("CANCELLED");
            rep.add(new Entry(f.getFlightId(), f.getPriority(), f.getRunway(),
                    oldStart, oldEnd, null, null, "CANCELLED", 0));
        }
        return rep;
    }

    private static String fmt(LocalDateTime t) {
        return t == null ? "-" : t.format(FMT);
    }
}
