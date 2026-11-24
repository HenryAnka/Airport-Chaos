// runway BST (Jad)

package src.runway;

import src.Flight;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public class RunwayBST {
    private Node root;
    public static boolean trace = false;
    private final String runway;
    private int size;

    public RunwayBST(String runway) {
        this.runway = runway;
    }

    public String getRunway() {
        return runway;
    }

    public int size() {
        return size;
    }

    public boolean isEmpty() {
        return size == 0;
    }

    public void insert(Flight f) {
        if (f == null) throw new IllegalArgumentException("Flight cannot be null");
        if (!runway.equals(f.getRunway()))
            throw new IllegalArgumentException(f.getFlightId() + " belongs to " + f.getRunway() + ", not " + runway);
        root = helperinsert(root, f);
        size++;
    }

    private Node helperinsert(Node current, Flight f) {
        if (current == null) {
            return new Node(f);
        } else {
            int cmp = current.compareKeyTo(f.getStartTime(), f.getFlightId());
            if (cmp > 0) {
                current.left = helperinsert(current.left, f);
            } else if (cmp < 0) {
                current.right = helperinsert(current.right, f);
            } else {
                throw new IllegalArgumentException("Duplicate BST key");
            }
        }
        return current;
    }

    public Node search(LocalDateTime start, String flightId) {
        Node current = root;
        while (current != null) {
            if (trace) System.out.println("  at " + current);
            int cmp = current.compareKeyTo(start, flightId);
            if (cmp > 0) {
                current = current.left;
            } else if (cmp < 0) {
                current = current.right;
            } else {
                return current;
            }
        }
        return null;
    }

    public Node predecessor(LocalDateTime start, String flightId) {
        Node current = root;
        Node pred = null;

        while (current != null) {
            if (trace) System.out.println("  at " + current);
            int cmp = current.compareKeyTo(start, flightId);
            if (cmp < 0) {
                pred = current;
                current = current.right;
            } else {
                current = current.left;
            }
        }

        return pred;
    }

    public Node successor(LocalDateTime start, String flightId) {
        Node current = root;
        Node succ = null;

        while (current != null) {
            if (trace) System.out.println("  at " + current);
            int cmp = current.compareKeyTo(start, flightId);
            if (cmp > 0) {
                succ = current;
                current = current.left;
            } else {
                current = current.right;
            }
        }

        return succ;
    }

    public Flight delete(LocalDateTime start, String flightId) {
        Node n = search(start, flightId);
        if (n == null) {
            return null;
        }
        root = deleteRec(root, start, flightId);
        size--;
        return n.flight;
    }

    private Node deleteRec(Node current, LocalDateTime start, String flightId) {
        if (current == null) {
            return null;
        } else {
            int cmp = current.compareKeyTo(start, flightId);
            if (cmp > 0) {
                current.left = deleteRec(current.left, start, flightId);
            } else if (cmp < 0) {
                current.right = deleteRec(current.right, start, flightId);
            } else {
                if (current.left == null && current.right == null) {
                    return null;
                } else if (current.left == null) {
                    return current.right;
                } else if (current.right == null) {
                    return current.left;
                } else {
                    Node successor = findMin(current.right);
                    Node newRight = deleteRec(current.right, successor.startTime, successor.flightId);
                    successor.left = current.left;
                    successor.right = newRight;
                    return successor;
                }
            }
        }
        return current;
    }

    private Node findMin(Node node) {
        if (node == null) {
            return null;
        } else {
            while (node.left != null) {
                node = node.left;
            }
        }
        return node;
    }

    public List<Flight> inorder() {
        List<Flight> list = new ArrayList<>();
        inorderRec(root, list);
        return list;
    }

    private void inorderRec(Node current, List<Flight> list) {
        if (current == null) {
            return;
        } else {
            inorderRec(current.left, list);
            list.add(current.flight);
            inorderRec(current.right, list);
        }
    }

    public boolean hasConflict(LocalDateTime s, LocalDateTime e) {
        if (s == null || e == null || !s.isBefore(e))
            throw new IllegalArgumentException("Invalid interval");
        Node pred = predecessor(s, "");
        Node succ = successor(s, "");
        if (trace) System.out.println(" check [" + s + "," + e + ") pred=" + pred + " succ=" + succ);
        if (pred != null && pred.endTime.isAfter(s)) return true;   // strict: touching is OK
        return succ != null && succ.startTime.isBefore(e);
    }

    public List<Flight> findConflicts(LocalDateTime start, LocalDateTime end) {
        List<Flight> conflicts = new ArrayList<>();
        Node pred = predecessor(start, "");
        if (pred != null && pred.endTime.isAfter(start)) {
            conflicts.add(pred.flight);
        }
        List<Flight> inWindow = rangeSearch(start, end);
        for (int i = 0; i < inWindow.size(); i++) {
            Flight f = inWindow.get(i);

            conflicts.add(f);

        }

        return conflicts;
    }

    public List<Flight> rangeSearch(LocalDateTime rangeStart, LocalDateTime rangeEnd) {
        List<Flight> matches = new ArrayList<>();
        rangeSearchRec(root, rangeStart, rangeEnd, matches);
        return matches;
    }

    private void rangeSearchRec(Node current, LocalDateTime rangeStart, LocalDateTime rangeEnd, List<Flight> matches) {
        if (current == null) {
            return;
        } else {
            if (!current.startTime.isBefore(rangeStart)) {
                rangeSearchRec(current.left, rangeStart, rangeEnd, matches);
            }
            if (!current.startTime.isBefore(rangeStart) && current.startTime.isBefore(rangeEnd)) {
                matches.add(current.flight);
            }
            if (current.startTime.isBefore(rangeEnd)) {
                rangeSearchRec(current.right, rangeStart, rangeEnd, matches);
            }
        }
    }

    public int height() {
        return height(root);
    }

    private int height(Node current) {
        if (current == null) {
            return -1;
        }
        return 1 + Math.max(height(current.left), height(current.right));
    }

    public LocalDateTime earliestFreeSlot(LocalDateTime earliestStart, Duration duration, LocalDateTime maxStart) {
        LocalDateTime candidate = earliestStart;

        while (!candidate.isAfter(maxStart)) {
            LocalDateTime candidateEnd = candidate.plus(duration);
            if (!hasConflict(candidate, candidateEnd)) {
                return candidate;
            } else {
                candidate = candidate.plusMinutes(5);
            }
        }

        return null;
    }
}
