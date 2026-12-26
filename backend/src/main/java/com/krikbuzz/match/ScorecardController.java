package com.krikbuzz.match;

import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/matches")
public class ScorecardController {
    private final MatchStateRepository states;
    private final BallRepository balls;
    public ScorecardController(MatchStateRepository states, BallRepository balls) {
        this.states = states; this.balls = balls;
    }
    public record Scorecard(int game, long lastSeq, List<GameScorecard.Innings> innings,
                            List<Map<String,Object>> balls) { }
    @GetMapping("/{id}/scorecard")
    @Transactional(readOnly = true)
    public Scorecard scorecard(@PathVariable String id) {
        MatchState state = states.findById(id).orElseThrow(
                () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Match not found"));
        List<BallEntity> deliveries = balls.findByMatchIdAndGameOrderBySeqAsc(id, state.game)
                .stream().filter(b -> b.seq <= state.lastSeq).toList();
        Map<Integer,List<BallEntity>> grouped = new LinkedHashMap<>();
        for (BallEntity ball : deliveries) grouped.computeIfAbsent(ball.innings, n -> new ArrayList<>()).add(ball);
        return new Scorecard(state.game, state.lastSeq,
                grouped.entrySet().stream().map(e -> GameScorecard.innings(e.getKey(), e.getValue())).toList(),
                deliveries.stream().map(MatchController::wire).toList());
    }
}
