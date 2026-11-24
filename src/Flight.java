// flight record, the main class we'll be using for the methods and data structures

package src;

import java.time.LocalDateTime;

public class Flight {

    private String flightId;
    private String airline;
    private String origin;
    private String destination;
    private String runway;
    private LocalDateTime startTime;
    private LocalDateTime endTime;
    private LocalDateTime originalStartTime;
    private int priority;
    private String status;

    public Flight(String flightId, String airline, String origin,
                  String destination, String runway,
                  LocalDateTime startTime, LocalDateTime endTime,
                  int priority, String status) {
        if (startTime == null || endTime == null || !startTime.isBefore(endTime)) {
            throw new IllegalArgumentException("startTime must be before endTime");
        }
        if (priority < 1 || priority > 3) {
            throw new IllegalArgumentException("priority must be 1, 2, or 3");
        }
        if (runway == null || runway.isEmpty()) {
            throw new IllegalArgumentException("Invalid runway");
        }
        if (!"SCHEDULED".equals(status) &&
            !"DELAYED".equals(status) &&
            !"CANCELLED".equals(status)) {
            throw new IllegalArgumentException("Invalid status");
        }

        this.flightId = flightId;
        this.airline = airline;
        this.origin = origin;
        this.destination = destination;
        this.runway = runway;
        this.startTime = startTime;
        this.endTime = endTime;
        this.originalStartTime = startTime;
        this.priority = priority;
        this.status = status;
    }

    public String getFlightId() {
        return flightId;
    }

    public String getAirline() {
        return airline;
    }

    public String getOrigin() {
        return origin;
    }

    public String getDestination() {
        return destination;
    }

    public String getRunway() {
        return runway;
    }

    public LocalDateTime getStartTime() {
        return startTime;
    }

    public LocalDateTime getEndTime() {
        return endTime;
    }

    public LocalDateTime getOriginalStartTime() {
        return originalStartTime;
    }

    public int getPriority() {
        return priority;
    }

    public String getStatus() {
        return status;
    }

    public void setTimes(LocalDateTime startTime, LocalDateTime endTime) {
        if (startTime == null || endTime == null ||
                !startTime.isBefore(endTime)) {
            throw new IllegalArgumentException("Invalid flight times");
        }

        this.startTime = startTime;
        this.endTime = endTime;
    }

    public void setStatus(String status) {
        if (!"SCHEDULED".equals(status) &&
            !"DELAYED".equals(status) &&
            !"CANCELLED".equals(status)) {
            throw new IllegalArgumentException("Invalid status");
        }

        this.status = status;
    }
}