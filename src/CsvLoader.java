// CSV parsing + validation

package src;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.List;

public class CsvLoader {

    // strict, so impossible dates such as 2026-02-30 are rejected
    public static final DateTimeFormatter TIME_FORMAT =
            DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm").withResolverStyle(ResolverStyle.STRICT);

    private static final String HEADER =
            "flight_id,airline,origin,destination,runway,start_time,end_time,priority,status";

    public static class Result {
        public final List<Flight> flights = new ArrayList<>();
        public final List<String> errors = new ArrayList<>();   // one message per rejected row
        public int rowsRead;
    }

    // Reads the whole file. Bad rows are skipped and reported in errors, never fatal.
    // Duplicate flight_ids are detected later, by the registry.
    public static Result load(String path) throws IOException {
        Result result = new Result();
        try (BufferedReader reader = Files.newBufferedReader(Paths.get(path), StandardCharsets.UTF_8)) {
            String header = reader.readLine();
            if (header == null) {
                throw new IOException("file is empty");
            }
            if (header.startsWith("﻿")) {
                header = header.substring(1);
            }
            if (!header.trim().equalsIgnoreCase(HEADER)) {
                throw new IOException("unexpected header line: " + header.trim());
            }

            String line;
            int lineNo = 1;
            while ((line = reader.readLine()) != null) {
                lineNo++;
                if (line.trim().isEmpty()) {
                    continue;
                }
                result.rowsRead++;
                try {
                    result.flights.add(parseLine(line));
                } catch (IllegalArgumentException e) {
                    result.errors.add("line " + lineNo + ": " + e.getMessage());
                }
            }
        }
        return result;
    }

    public static Flight parseLine(String line) {
        String[] f = line.split(",", -1);
        if (f.length != 9) {
            throw new IllegalArgumentException("expected 9 fields but found " + f.length);
        }
        for (int i = 0; i < f.length; i++) {
            f[i] = f[i].trim();
            if (f[i].isEmpty()) {
                throw new IllegalArgumentException("empty field " + (i + 1));
            }
        }
        if (!isValidFlightId(f[0])) {
            throw new IllegalArgumentException("flight_id must be alphanumeric: " + f[0]);
        }

        int priority;
        try {
            priority = Integer.parseInt(f[7]);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("priority must be an integer: " + f[7]);
        }

        // the Flight constructor checks start < end, priority 1..3, runway and status
        return new Flight(f[0], f[1], f[2], f[3], f[4],
                parseTime(f[5]), parseTime(f[6]), priority, f[8]);
    }

    public static LocalDateTime parseTime(String text) {
        try {
            return LocalDateTime.parse(text.trim(), TIME_FORMAT);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("invalid timestamp '" + text + "' (expected YYYY-MM-DD HH:MM)");
        }
    }

    public static boolean isValidFlightId(String id) {
        return id != null && id.matches("[A-Za-z0-9]+");
    }
}
