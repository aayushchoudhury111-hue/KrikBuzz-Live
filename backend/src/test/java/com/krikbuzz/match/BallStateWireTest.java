package com.krikbuzz.match;

import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BallStateWireTest {
    @Test void includesPostBallStateWithoutChangingDeliveryFigures() {
        var ball=new BallEntity(); ball.game=1; ball.innings=1; ball.runsBat=4;
        var state=new MatchState("demo"); state.game=2; state.innings=1;
        ball.recordStateAfter(state);
        var wire=new LinkedHashMap<String,Object>(); wire.put("runsBat",4);
        BallStateWire.add(wire,ball);
        var after=(Map<?,?>)wire.get("stateAfter");
        assertEquals(2,after.get("game"));
        assertEquals(state.striker,after.get("striker"));
        assertEquals(0,((Map<?,?>)after.get("score")).get("runs"));
        assertEquals(4,wire.get("runsBat"));
    }
}
