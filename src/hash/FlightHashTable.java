// universal hashing + linear probing (Lynn)

package src.hash;

import src.Flight;

import java.util.Random;

public class FlightHashTable {

    private static final int EMPTY = 0;
    private static final int OCCUPIED = 1;
    private static final int DELETED = 2;

    private static final double MAX_LOAD = 0.5;

    private Flight[] table;
    private int[] state;
    private int capacity;
    private int size;
    private int tombstones;

    private UniversalHashing hash;
    private final Random rng;

    private int lastProbes;
    private long totalProbes;
    private int collisions;
    private int rehashCount;

    private boolean trace = false;

    public FlightHashTable(int initialCapacity, Random rng) {
        if (initialCapacity < 1) {
            throw new IllegalArgumentException("initial capacity must be at least 1");
        }
        this.rng = rng;
        this.capacity = initialCapacity;
        this.table = new Flight[capacity];
        this.state = new int[capacity];
        this.hash = new UniversalHashing(capacity, rng);
    }

    public boolean insert(Flight f) {
        if (f == null) {
            throw new IllegalArgumentException("flight is null");
        }
        String id = f.getFlightId();

        if (size + tombstones + 1 > MAX_LOAD * capacity) {
            rehash();
        }

        int home = hash.hash(IdEncoder.encode(id));
        int i = home;
        int firstDeleted = -1;
        int probes = 0;

        while (true) {
            probes++;
            if (state[i] == EMPTY) {
                break;
            }
            if (state[i] == DELETED) {
                if (firstDeleted == -1) {
                    firstDeleted = i;
                }
            } else if (table[i].getFlightId().equals(id)) {
                lastProbes = probes;
                totalProbes += probes;
                if (trace) {
                    System.out.println("[TRACE] insert " + id + ": duplicate found at slot " + i
                            + " after " + probes + " probe(s)");
                }
                return false;
            }
            i = (i + 1) % capacity;
        }

        int target = (firstDeleted != -1) ? firstDeleted : i;
        if (state[target] == DELETED) {
            tombstones--;
        }
        table[target] = f;
        state[target] = OCCUPIED;
        size++;

        if (target != home) {
            collisions++;
        }
        lastProbes = probes;
        totalProbes += probes;

        if (trace) {
            System.out.println("[TRACE] insert " + id + ": home slot " + home + ", placed at slot " + target
                    + " after " + probes + " probe(s)");
        }
        return true;
    }

    public Flight find(String id) {
        int home = hash.hash(IdEncoder.encode(id));
        int i = home;
        int probes = 0;

        for (int count = 0; count < capacity; count++) {
            probes++;
            if (state[i] == EMPTY) {
                break;
            }
            if (state[i] == OCCUPIED && table[i].getFlightId().equals(id)) {
                lastProbes = probes;
                totalProbes += probes;
                if (trace) {
                    System.out.println("[TRACE] find " + id + ": home slot " + home + ", found at slot " + i
                            + " after " + probes + " probe(s)");
                }
                return table[i];
            }
            i = (i + 1) % capacity;
        }

        lastProbes = probes;
        totalProbes += probes;
        if (trace) {
            System.out.println("[TRACE] find " + id + ": home slot " + home + ", NOT FOUND after "
                    + probes + " probe(s)");
        }
        return null;
    }

    public boolean remove(String id) {
        int home = hash.hash(IdEncoder.encode(id));
        int i = home;
        int probes = 0;

        for (int count = 0; count < capacity; count++) {
            probes++;
            if (state[i] == EMPTY) {
                break;
            }
            if (state[i] == OCCUPIED && table[i].getFlightId().equals(id)) {
                table[i] = null;
                state[i] = DELETED;
                size--;
                tombstones++;
                lastProbes = probes;
                totalProbes += probes;
                if (trace) {
                    System.out.println("[TRACE] remove " + id + ": tombstone placed at slot " + i
                            + " after " + probes + " probe(s)");
                }
                return true;
            }
            i = (i + 1) % capacity;
        }

        lastProbes = probes;
        totalProbes += probes;
        if (trace) {
            System.out.println("[TRACE] remove " + id + ": NOT FOUND after " + probes + " probe(s)");
        }
        return false;
    }

    public Flight[] toArray() {
        Flight[] result = new Flight[size];
        int k = 0;
        for (int i = 0; i < capacity; i++) {
            if (state[i] == OCCUPIED) {
                result[k++] = table[i];
            }
        }
        return result;
    }

    private void rehash() {
        Flight[] oldTable = table;
        int[] oldState = state;
        int oldCapacity = capacity;

        int newCapacity = capacity;
        if (size + 1 > capacity / 4) {
            newCapacity = capacity * 2;
        }

        table = new Flight[newCapacity];
        state = new int[newCapacity];
        capacity = newCapacity;
        hash = new UniversalHashing(newCapacity, rng);
        tombstones = 0;
        rehashCount++;

        for (int j = 0; j < oldCapacity; j++) {
            if (oldState[j] == OCCUPIED) {
                int i = hash.hash(IdEncoder.encode(oldTable[j].getFlightId()));
                while (state[i] != EMPTY) {
                    i = (i + 1) % capacity;
                }
                table[i] = oldTable[j];
                state[i] = OCCUPIED;
            }
        }

        if (trace) {
            System.out.println("[TRACE] rehash: capacity " + oldCapacity + " -> " + newCapacity
                    + ", " + size + " flights moved, new function " + hash);
        }
    }

    public int size()            { return size; }
    public int capacity()        { return capacity; }
    public int tombstoneCount()  { return tombstones; }
    public double loadFactor()   { return (double) size / capacity; }
    public int getLastProbes()   { return lastProbes; }
    public long getTotalProbes() { return totalProbes; }
    public int getCollisions()   { return collisions; }
    public int getRehashCount()  { return rehashCount; }

    public void setTrace(boolean trace) { this.trace = trace; }

    @Override
    public String toString() {
        return "FlightHashTable[size=" + size + ", capacity=" + capacity
                + ", tombstones=" + tombstones
                + ", loadFactor=" + String.format("%.3f", loadFactor())
                + ", collisions=" + collisions
                + ", rehashes=" + rehashCount
                + ", totalProbes=" + totalProbes + "]";
    }
}
