package com.krikbuzz.match;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Aggregated batting and bowling figures for a single innings. */
public final class InningsFigures {
    public record Batter(String name, int runs, int balls, int fours, int sixes) { }
    public record Bowler(String name, String overs, int legalBalls, int runs, int wickets) { }

    private static final class BattingLine {
        private final String name;
        private int runs;
        private int balls;
        private int fours;
        private int sixes;
        private BattingLine(String name) { this.name = name; }
        private Batter toRecord() { return new Batter(name, runs, balls, fours, sixes); }
    }

    private static final class BowlingLine {
        private final String name;
        private int legalBalls;
        private int runs;
        private int wickets;
        private BowlingLine(String name) { this.name = name; }
        private Bowler toRecord() { return new Bowler(name, legalBalls / 6 + "." + legalBalls % 6, legalBalls, runs, wickets); }
    }

    private InningsFigures() { }

    public static List<Batter> batting(List<BallEntity> deliveries) {
        Map<String, BattingLine> lines = new LinkedHashMap<>();
        for (BallEntity ball : deliveries) {
            addBatter(lines, ball.striker);
            addBatter(lines, ball.nonStriker);
            BattingLine striker = lines.get(ball.striker);
            if (striker == null) continue;
            striker.runs += ball.runsBat;
            if (!"wide".equalsIgnoreCase(ball.extraType)) striker.balls++;
            if (ball.runsBat == 4) striker.fours++;
            if (ball.runsBat == 6) striker.sixes++;
        }
        return lines.values().stream().map(BattingLine::toRecord).toList();
    }

    public static List<Bowler> bowling(List<BallEntity> deliveries) {
        Map<String, BowlingLine> lines = new LinkedHashMap<>();
        for (BallEntity ball : deliveries) {
            if (ball.bowler == null || ball.bowler.isBlank()) continue;
            BowlingLine line = lines.computeIfAbsent(ball.bowler, BowlingLine::new);
            if (ball.legal) line.legalBalls++;
            line.runs += ball.runsBat + ball.extras;
            if (ball.wicketType != null && !isRunOut(ball.wicketType)) line.wickets++;
        }
        return lines.values().stream().map(BowlingLine::toRecord).toList();
    }

    private static void addBatter(Map<String, BattingLine> lines, String name) {
        if (name != null && !name.isBlank()) lines.computeIfAbsent(name, BattingLine::new);
    }

    private static boolean isRunOut(String wicket) {
        return wicket.trim().replaceAll("[^A-Za-z]", "").equalsIgnoreCase("runout");
    }
}
