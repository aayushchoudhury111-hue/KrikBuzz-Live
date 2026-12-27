package com.krikbuzz.match;

import java.util.LinkedHashMap;
import java.util.Map;

public final class BallStateWire {
    private BallStateWire() {}
    public static void add(Map<String,Object> wire, BallEntity b) {
        wire.put("playerOut",b.playerOut);
        if (b.nextGame == null) return; // Older deliveries have no post-ball snapshot.
        Map<String,Object> score=new LinkedHashMap<>();
        score.put("runs",b.nextRuns); score.put("wickets",b.nextWickets);
        int legal=b.nextLegalBalls == null ? 0 : b.nextLegalBalls;
        score.put("legalBalls",legal); score.put("overs",legal/6+"."+legal%6);
        score.put("runRate",legal==0 ? 0 : Math.round(b.nextRuns*600.0/legal)/100.0);
        score.put("target",b.nextTarget);
        Map<String,Object> state=new LinkedHashMap<>();
        state.put("game",b.nextGame); state.put("innings",b.nextInnings);
        state.put("striker",b.nextStriker); state.put("nonStriker",b.nextNonStriker);
        state.put("bowler",b.nextBowler); state.put("score",score);
        wire.put("stateAfter",state);
    }
}
