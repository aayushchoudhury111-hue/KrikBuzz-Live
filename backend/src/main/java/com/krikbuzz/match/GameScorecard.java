package com.krikbuzz.match;

import java.util.*;

/** Figures derived from deliveries only. Unrecorded lineup and dismissal details stay unknown. */
public final class GameScorecard {
    public record Batting(String name, int runs, int balls, int fours, int sixes,
                          String dismissal, String bowler) { }
    public record Bowling(String name, String overs, int maidens, int runs, int wickets, double economy) { }
    public record Fall(int wicket, int runs, String player, String kind, String bowler, String ball) { }
    public record Partnership(String first, String second, int runs, int balls, boolean endedWithWicket) { }
    public record Over(int number, int runs, int wickets, int legalBalls, int endScore, int endWickets,
                       boolean complete) { }
    public record Innings(int number, int runs, int wickets, int legalBalls, Map<String,Integer> extras,
                          List<Batting> batting, List<Bowling> bowling, List<Fall> fall,
                          List<Partnership> partnerships, List<Over> overs) { }
    private static final class Bat {
        String name, dismissal, bowler;
        int runs, balls, fours, sixes;
        Bat(String name) { this.name = name; }
        Batting row() { return new Batting(name, runs, balls, fours, sixes, dismissal, bowler); }
    }
    private static final class Bowl {
        String name;
        int balls, maidens, runs, wickets;
        Bowl(String name) { this.name = name; }
        Bowling row() {
            return new Bowling(name, balls / 6 + "." + balls % 6, maidens, runs, wickets,
                    balls == 0 ? 0 : Math.round(runs * 600.0 / balls) / 100.0);
        }
    }
    private static final class OverLine {
        int number, runs, wickets, legal, endScore, endWickets, conceded;
        String bowler;
        boolean shared;
        OverLine(int number, String bowler) { this.number = number; this.bowler = bowler; }
        Over row() { return new Over(number, runs, wickets, legal, endScore, endWickets, legal >= 6); }
    }
    private GameScorecard() { }
    static boolean runOut(String kind) {
        return kind != null && kind.replaceAll("[^A-Za-z]", "").equalsIgnoreCase("runout");
    }
    private static boolean credited(String kind) {
        if (kind == null) return false;
        String normalized = kind.replaceAll("[^A-Za-z]", "").toLowerCase(Locale.ROOT);
        return Set.of("bowled", "caught", "caughtandbowled", "lbw", "stumped", "hitwicket").contains(normalized);
    }
    private static int conceded(BallEntity b) {
        return b.runsBat + ("bye".equalsIgnoreCase(b.extraType) || "leg-bye".equalsIgnoreCase(b.extraType)
                || "leg-byes".equalsIgnoreCase(b.extraType) || "byes".equalsIgnoreCase(b.extraType) ? 0 : b.extras);
    }
    public static Innings innings(int number, List<BallEntity> balls) {
        Map<String,Bat> bats = new LinkedHashMap<>();
        Map<String,Bowl> bowls = new LinkedHashMap<>();
        Map<Integer,OverLine> overs = new LinkedHashMap<>();
        Map<String,Integer> extras = new LinkedHashMap<>();
        List<Fall> fall = new ArrayList<>();
        List<Partnership> stands = new ArrayList<>();
        String first = null, second = null;
        int standRuns = 0, standBalls = 0;
        BallEntity last = null;
        for (BallEntity b : balls) {
            if (b.striker != null) bats.computeIfAbsent(b.striker, Bat::new);
            if (b.nonStriker != null) bats.computeIfAbsent(b.nonStriker, Bat::new);
            Bat striker = bats.get(b.striker);
            if (striker != null) {
                striker.runs += b.runsBat;
                if (!"wide".equalsIgnoreCase(b.extraType)) striker.balls++;
                if (b.runsBat == 4) striker.fours++;
                if (b.runsBat == 6) striker.sixes++;
            }
            if (b.extras > 0) {
                String type = b.extraType == null ? "unspecified" : b.extraType.toLowerCase(Locale.ROOT);
                extras.merge(type, b.extras, Integer::sum);
            }
            Bowl bowler = b.bowler == null ? null : bowls.computeIfAbsent(b.bowler, Bowl::new);
            if (bowler != null) {
                if (b.legal) bowler.balls++;
                bowler.runs += conceded(b);
                if (credited(b.wicketType)) bowler.wickets++;
            }
            OverLine over = overs.computeIfAbsent(b.overNo, n -> new OverLine(n, b.bowler));
            if (!Objects.equals(over.bowler, b.bowler)) over.shared = true;
            over.runs += b.runsBat + b.extras;
            over.conceded += conceded(b);
            if (b.legal) over.legal++;
            if (b.wicketType != null) over.wickets++;
            over.endScore = b.runsTotal;
            over.endWickets = b.wicketsTotal;
            String out = b.playerOut;
            if (b.wicketType != null) {
                Bat dismissed = bats.get(out);
                if (dismissed != null) {
                    dismissed.dismissal = b.wicketType;
                    dismissed.bowler = credited(b.wicketType) ? b.bowler : null;
                }
                fall.add(new Fall(b.wicketsTotal, b.runsTotal, out, b.wicketType,
                        credited(b.wicketType) ? b.bowler : null, (b.overNo - 1) + "." + b.ballInOver));
            }
            boolean samePair = (Objects.equals(first, b.striker) && Objects.equals(second, b.nonStriker))
                    || (Objects.equals(first, b.nonStriker) && Objects.equals(second, b.striker));
            if (!samePair && first != null) {
                stands.add(new Partnership(first, second, standRuns, standBalls, false));
                standRuns = 0; standBalls = 0;
            }
            if (!samePair) { first = b.striker; second = b.nonStriker; }
            standRuns += b.runsBat + b.extras;
            if (b.legal) standBalls++;
            if (b.wicketType != null) {
                stands.add(new Partnership(first, second, standRuns, standBalls, true));
                first = null; second = null; standRuns = 0; standBalls = 0;
            }
            last = b;
        }
        if (first != null) stands.add(new Partnership(first, second, standRuns, standBalls, false));
        for (OverLine over : overs.values()) {
            Bowl bowler = bowls.get(over.bowler);
            if (over.legal == 6 && over.conceded == 0 && !over.shared && bowler != null) bowler.maidens++;
        }
        return new Innings(number, last == null ? 0 : last.runsTotal, last == null ? 0 : last.wicketsTotal,
                last == null ? 0 : last.legalBallsTotal, extras,
                bats.values().stream().map(Bat::row).toList(), bowls.values().stream().map(Bowl::row).toList(),
                fall, stands, overs.values().stream().map(OverLine::row).toList());
    }
}
