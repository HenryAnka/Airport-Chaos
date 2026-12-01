# Airport Chaos

Flight Scheduling & Crisis Recovery Engine (CSC310 CP3 final project, Lebanese American University).
A deterministic, console-based airport operations simulator written in Java. It is an educational
simulation using a synthetic dataset, not real aviation dispatch or safety software.

**Team:** Henry Anka (202500117), Jad Zahreddine (202503111), Lynn Rafeh (202502940), Malak Al Ghareeb (202505065)

## What it does

- **Flight registry:** custom resizable hash table with universal hashing, linear probing, tombstones and rehashing.
- **Runway scheduler:** one unbalanced BST per runway, keyed by `(start_time, flight_id)`, with conflict detection.
- **Crisis recovery:** runway closure, emergency insertion and mass cancellation.
- **Sorting:** stable counting sort on priority and LSD radix sort on `flight_id`.
- **Disruption analysis:** divide-and-conquer maximum subarray over 5-minute buckets.
- **Route matrix:** classical and Strassen matrix multiplication on the origin-destination flight-count matrix.
- **Perfect hashing:** two-level FKS static perfect hashing for 20 crisis rule IDs.

No built-in map, set, ordered container, library sort or matrix library is used for the required algorithms.

## Requirements

JDK 17 or later (developed with Java 21). No external libraries.

## Build

Run from the repository root:

```
javac -d out src/*.java src/runway/*.java src/hash/*.java src/tests/*.java
```

## Run

Interactive numbered menu:

```
java -cp out src.Main
```

Batch mode (runs a command file, one command per line; blank lines and lines starting with `#` are ignored):

```
java -cp out src.Main scenarios/scenario_a.txt
```

Tests (19 automated tests, plain Java):

```
java -cp out src.tests.TestRunner
```

Benchmarks (add `quick` for a shorter run):

```
java -cp out src.Benchmark
```

Run everything from the repository root, because the program reads `data/airport_flights.csv` by relative path.

## Commands

Timestamps must be quoted and use the format `"YYYY-MM-DD HH:MM"`. Intervals are half-open, `[start, end)`,
so a flight ending at 09:20 does not conflict with one starting at 09:20. Runways are `R1` to `R5`.
Command names are not case-sensitive.

| Command | Syntax | Description |
|---|---|---|
| LOAD | `LOAD <csv_file>` | Load a flight file. Resets all state, so run it again to start a scenario from scratch. |
| STATS | `STATS` | Flight counts by status, registry statistics (load factor, collisions, probes), BST heights, consistency check. |
| LIST_RUNWAY | `LIST_RUNWAY <runway>` | List the active flights of a runway in time order. |
| FIND | `FIND <flight_id>` | Look up a flight in the hash registry. |
| ADD | `ADD <id> <airline> <origin> <dest> <runway> <start> <end> <priority>` | Add a flight if it does not conflict. |
| CANCEL | `CANCEL <flight_id>` | Cancel a flight (removed from its BST, kept in the registry). |
| RESCHEDULE | `RESCHEDULE <flight_id> <new_start>` | Move a flight, keeping its duration, if the new slot is free. |
| CHECK_CONFLICT | `CHECK_CONFLICT <runway> <start> <end>` | Report the flights that conflict with a proposed interval. |
| RUNWAY_CLOSURE | `RUNWAY_CLOSURE <runway> <start> <end>` | Scenario A: reschedule or cancel affected flights with the greedy recovery rule. |
| EMERGENCY_INSERT | `EMERGENCY_INSERT <id> <airline> <origin> <dest> <runway> <start> <end> <priority> [ACCEPT]` | Scenario B: check the slot, offer the earliest later slot, and insert it only with `ACCEPT`. |
| MASS_CANCEL | `MASS_CANCEL <start> <end>` | Scenario C: cancel all active flights whose start time is in `[start, end)`, on all runways. |
| SORT_PRIORITY | `SORT_PRIORITY [rows_to_show]` | Stable counting sort by priority. |
| SORT_ID | `SORT_ID [rows_to_show]` | LSD radix sort by `flight_id`. |
| ANALYZE | `ANALYZE [YYYY-MM-DD]` | Maximum disruption range (divide and conquer, checked against an O(n^2) reference). |
| MATRIX | `MATRIX [strassen_cutoff]` | Flight-count matrix `A`, `A x A` classical and Strassen, with an equality check. |
| RULES | `RULES` | Build the FKS perfect hash of the 20 rule IDs and show present and absent lookups. |
| BENCHMARK | `BENCHMARK [QUICK\|FULL]` | Timing experiments. |
| TRACE | `TRACE ON\|OFF` | Show BST paths and neighbours, hash probes and sorting passes. |
| HELP | `HELP` | List the commands. |
| EXIT / QUIT | `EXIT` | Leave the program. |

Invalid input produces an error message and does not stop the program.

## The three official scenarios

Each script loads the unchanged official file from a fresh state, so scenarios are never chained.

```
java -cp out src.Main scenarios/scenario_a.txt
java -cp out src.Main scenarios/scenario_b.txt
java -cp out src.Main scenarios/scenario_c.txt
```

| Scenario | Command | Result on the official file |
|---|---|---|
| A | `RUNWAY_CLOSURE R1 "2026-11-27 09:00" "2026-11-27 11:00"` | 18 affected, 1 delayed, 17 cancelled, 114 minutes of total delay |
| B | `EMERGENCY_INSERT EM90001 EM JFK BOS R1 "2026-11-27 09:00" "2026-11-27 09:05" 1 ACCEPT` | Conflicts with F910078; earliest feasible slot 23:20; inserted there, no flight moved |
| C | `MASS_CANCEL "2026-11-27 14:00" "2026-11-27 15:00"` | 45 flights cancelled |

Example session:

```
LOAD data/airport_flights.csv
STATS
RUNWAY_CLOSURE R1 "2026-11-27 09:00" "2026-11-27 11:00"
STATS
```

## Recovery rule

Affected flights are processed by priority (1 before 2 before 3), then original start time, then `flight_id`.
Each flight tries the earliest start at or after the disruption end, in 5-minute steps, on its original runway,
keeping its duration. A flight delayed by more than 120 minutes from its original start is cancelled.
Unaffected flights are never moved. This is a teaching heuristic, not an optimal airport policy.

## Repository layout

```
data/airport_flights.csv      official input (unchanged)
scenarios/                    scenario_a.txt, scenario_b.txt, scenario_c.txt
src/Main.java                 menu and batch runner (entry point)
src/CsvLoader.java            CSV parsing and validation
src/Flight.java               flight record
src/Scheduler.java            registry + runway BSTs, load/add/cancel/reschedule
src/CrisisManager.java        scenarios A, B and C
src/Sorting.java              counting sort and LSD radix sort
src/DisruptionAnalyzer.java   divide-and-conquer maximum subarray
src/MatrixOps.java            classical and Strassen multiplication
src/Benchmark.java            timing experiments
src/hash/                     FlightHashTable, UniversalHashing, IdEncoder, PerfectHash
src/runway/                   RunwayBST, Node
src/tests/TestRunner.java     automated tests
```

## Reproducibility

All random choices (hash parameters, shuffles, synthetic datasets) use fixed seeds (`42`), so repeated runs
give identical results. The CSV has no passenger counts, so all analytics use flight counts.
