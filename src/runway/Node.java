// BST node for the runway tree (Jad)

package src.runway;

import src.Flight;

import java.time.LocalDateTime;

public class Node {
    public final LocalDateTime startTime;
    public final LocalDateTime endTime;
    public final String flightId;
    public Flight flight;
    public Node left;
    public Node right;

    public Node(Flight f) {
        if (f == null) throw new IllegalArgumentException("Flight cannot be null");
        this.flight = f;
        this.flightId = f.getFlightId();
        this.startTime = f.getStartTime();
        this.endTime = f.getEndTime();
    }

    public int compareKeyTo(LocalDateTime otherStart, String otherId) {
        int c = startTime.compareTo(otherStart);
        if (c != 0) return c;
        return flightId.compareTo(otherId);
    }

    public int compareKey(Node other) {
        return compareKeyTo(other.startTime, other.flightId);
    }

    @Override
    public String toString() {
        return flightId + " [" + startTime + " - " + endTime + "]";
    }
}
