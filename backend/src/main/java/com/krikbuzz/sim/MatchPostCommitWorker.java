package com.krikbuzz.sim;

import com.krikbuzz.ai.CommentaryWorker;
import com.krikbuzz.ai.InningsSummaryService;
import com.krikbuzz.match.PredictionService;
import com.krikbuzz.realtime.LiveHub;
import java.util.Map;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

@Service
public class MatchPostCommitWorker {
    private final CommentaryWorker commentary;
    private final PredictionService predictions;
    private final InningsSummaryService summaries;
    private final LiveHub hub;

    public MatchPostCommitWorker(CommentaryWorker commentary, PredictionService predictions,
                                 InningsSummaryService summaries, LiveHub hub) {
        this.commentary = commentary;
        this.predictions = predictions;
        this.summaries = summaries;
        this.hub = hub;
    }

    @Async("matchWorkExecutor")
    public void process(String match, long seq, int game, int innings, int over, boolean scoreOver,
                        boolean ended, int windowGame, int windowInnings, int windowOver, boolean windowChanged) {
        commentary.enqueue(match, seq);
        if (windowChanged) {
            hub.broadcast(match, Map.of("type", "prediction_window", "game", windowGame,
                    "innings", windowInnings, "over", windowOver, "open", true));
        }
        if (scoreOver) predictions.scoreOver(match, game, innings, over, ended);
        if (ended) summaries.generate(match, game, innings);
    }
}
