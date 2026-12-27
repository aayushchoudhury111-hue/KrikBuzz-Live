package com.krikbuzz.sim;

import com.krikbuzz.ai.InningsSummaryService;
import com.krikbuzz.match.PredictionService;
import com.krikbuzz.realtime.LiveHub;
import com.krikbuzz.push.WicketPushService;
import java.util.Map;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

@Service
public class MatchPostCommitWorker {
    private final PredictionService predictions;
    private final InningsSummaryService summaries;
    private final LiveHub hub;
    private final WicketPushService push;

    public MatchPostCommitWorker(PredictionService predictions,
                                 InningsSummaryService summaries, LiveHub hub,WicketPushService push) {
        this.predictions = predictions;
        this.summaries = summaries;
        this.hub = hub;
        this.push=push;
    }

    @Async("pushExecutor")
    public void wicket(String match,long seq) { push.send(match,seq); }

    @Async("matchWorkExecutor")
    public void process(String match, long seq, int game, int innings, int over, boolean scoreOver,
                        boolean ended, int windowGame, int windowInnings, int windowOver, boolean windowChanged) {
        if (windowChanged) {
            hub.broadcast(match, Map.of("type", "prediction_window", "game", windowGame,
                    "innings", windowInnings, "over", windowOver, "open", true));
        }
        if (ended) summaries.generate(match, game, innings);
        if (scoreOver) predictions.scoreOver(match, game, innings, over, ended);
    }
}
