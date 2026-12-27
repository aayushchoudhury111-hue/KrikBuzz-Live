package com.krikbuzz.match;

import java.util.*;
import com.krikbuzz.ai.InningsSummaryService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/matches")
public class ScorecardController {
    private static final Logger LOG = LoggerFactory.getLogger(ScorecardController.class);
    private final JdbcTemplate jdbc;
    private final InningsSummaryService summaries;
    public ScorecardController(JdbcTemplate jdbc,InningsSummaryService summaries) { this.jdbc = jdbc; this.summaries=summaries; }
    private record Snapshot(int game, long lastSeq) { }
    public record Scorecard(int game, long lastSeq, List<GameScorecard.Innings> innings,
                            List<Map<String,Object>> balls,List<InningsSummaryService.SummaryView> summaries,
                            InningsSummaryService.SummaryView liveHighlights) { }
    @GetMapping("/{id}/scorecard")
    public Scorecard scorecard(@PathVariable("id") String id) {
        try {
            List<Snapshot> states = jdbc.query("SELECT game, last_seq FROM match_state WHERE match_id = ?",
                    (rs, row) -> new Snapshot(rs.getInt("game"), rs.getLong("last_seq")), id);
            if (states.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Match not found");
            Snapshot state = states.getFirst();
            return buildScorecard(id, state);
        } catch (ResponseStatusException e) {
            throw e;
        } catch (RuntimeException e) {
            LOG.error("Could not build scorecard for match={}", id, e);
            throw e;
        }
    }
    private Scorecard buildScorecard(String id, Snapshot state) {
        // Explicit columns and predicates work on MySQL and TiDB without dialect-specific SQL.
        List<BallEntity> deliveries = jdbc.query("""
                SELECT match_id, seq, game, innings, over_no, ball_in_over, striker, non_striker,
                       bowler, runs_bat, extras, extra_type, legal, wicket_type, player_out,
                       runs_total, wickets_total, legal_balls_total, target, commentary,
                       commentary_source, created_at, next_game, next_innings, next_striker,
                       next_non_striker, next_bowler, next_target, next_runs, next_wickets, next_legal_balls
                FROM balls WHERE match_id = ? AND game = ? AND seq <= ? ORDER BY seq
                """, (rs, row) -> {
            BallEntity b = new BallEntity();
            b.matchId = rs.getString("match_id"); b.seq = rs.getLong("seq");
            b.game = rs.getInt("game"); b.innings = rs.getInt("innings");
            b.overNo = rs.getInt("over_no"); b.ballInOver = rs.getInt("ball_in_over");
            b.striker = rs.getString("striker"); b.nonStriker = rs.getString("non_striker");
            b.bowler = rs.getString("bowler"); b.runsBat = rs.getInt("runs_bat");
            b.extras = rs.getInt("extras"); b.extraType = rs.getString("extra_type");
            b.legal = rs.getBoolean("legal"); b.wicketType = rs.getString("wicket_type");
            b.playerOut = rs.getString("player_out"); b.runsTotal = rs.getInt("runs_total");
            b.wicketsTotal = rs.getInt("wickets_total"); b.legalBallsTotal = rs.getInt("legal_balls_total");
            int target = rs.getInt("target"); b.target = rs.wasNull() ? null : target;
            b.commentary = rs.getString("commentary"); b.commentarySource = rs.getString("commentary_source");
            var timestamp = rs.getTimestamp("created_at");
            b.createdAt = timestamp == null ? null : timestamp.toInstant();
            b.nextGame = rs.getObject("next_game",Integer.class);
            b.nextInnings = rs.getObject("next_innings",Integer.class);
            b.nextStriker = rs.getString("next_striker");
            b.nextNonStriker = rs.getString("next_non_striker");
            b.nextBowler = rs.getString("next_bowler");
            b.nextTarget = rs.getObject("next_target",Integer.class);
            b.nextRuns = rs.getObject("next_runs",Integer.class);
            b.nextWickets = rs.getObject("next_wickets",Integer.class);
            b.nextLegalBalls = rs.getObject("next_legal_balls",Integer.class);
            return b;
        }, id, state.game, state.lastSeq);
        Map<Integer,List<BallEntity>> grouped = new LinkedHashMap<>();
        for (BallEntity ball : deliveries) grouped.computeIfAbsent(ball.innings, n -> new ArrayList<>()).add(ball);
        List<InningsSummaryService.SummaryView> stored = new ArrayList<>(summaries.stored(id,state.game));
        // A completed innings remains visible while background generation is pending,
        // or if that worker failed. Stored AI summaries take precedence.
        for (var entry : grouped.entrySet()) {
            int number = entry.getKey();
            var last = entry.getValue().getLast();
            boolean ended = com.krikbuzz.sim.DeliveryRules.inningsEnded(last.wicketsTotal,
                    last.legalBallsTotal, last.runsTotal, last.target);
            if (ended && stored.stream().noneMatch(s -> s.game() == state.game && s.innings() == number))
                stored.add(summaries.computedHighlights(state.game, number, entry.getValue()));
        }
        InningsSummaryService.SummaryView live = null;
        if (!deliveries.isEmpty()) {
            int current = deliveries.getLast().innings;
            // Do not show a finished innings as live after the simulator has moved on.
            var last = deliveries.getLast();
            boolean ended = com.krikbuzz.sim.DeliveryRules.inningsEnded(last.wicketsTotal,
                    last.legalBallsTotal, last.runsTotal, last.target);
            if (!ended) live = summaries.computedHighlights(state.game, current, grouped.get(current));
        }
        return new Scorecard(state.game, state.lastSeq,
                grouped.entrySet().stream().map(e -> GameScorecard.innings(e.getKey(), e.getValue())).toList(),
                deliveries.stream().map(MatchController::wire).toList(),stored,live);
    }
}
