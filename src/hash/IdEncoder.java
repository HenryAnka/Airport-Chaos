// polynomial string-to-integer encoding of flight IDs (Lynn)

package src.hash;

public class IdEncoder {

    private static final long BASE = 131;

    public static long encode(String id) {
        if (id == null || id.isEmpty()) {
            throw new IllegalArgumentException("flight_id must not be null or empty");
        }
        long code = 0;
        for (int i = 0; i < id.length(); i++) {
            code = (code * BASE + id.charAt(i)) % UniversalHashing.P;
        }
        return code;
    }
}
