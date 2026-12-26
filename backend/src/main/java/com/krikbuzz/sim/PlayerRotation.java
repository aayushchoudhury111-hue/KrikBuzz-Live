package com.krikbuzz.sim;

import java.util.List;

final class PlayerRotation {
    private static final List<String> BATTERS = List.of("A. Rao", "V. Iyer", "N. Shah", "K. Patel",
            "R. Nair", "S. Verma", "P. Joshi", "A. Kapoor", "T. Sethi", "J. Das", "M. Khan");
    private static final List<String> BOWLERS = List.of("M. Khan", "R. Sen", "D. Mehta", "S. Malik", "P. Das");

    private PlayerRotation() { }
    static String nextBatter(int wickets) { return BATTERS.get(Math.min(BATTERS.size() - 1, wickets + 1)); }
    static String firstBowler() { return BOWLERS.getFirst(); }
    static String nextBowler(String previous, int nextOver) {
        int index = Math.floorMod(nextOver - 1, BOWLERS.size());
        if (BOWLERS.get(index).equalsIgnoreCase(previous)) index = (index + 1) % BOWLERS.size();
        return BOWLERS.get(index);
    }
}
