package com.krikbuzz.match;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class GameScorecardTest {
    private BallEntity ball(String striker, String partner, String bowler, int over, int runs, int extras,
                            String extraType, boolean legal, String wicket, String out, int score, int wickets, int legalTotal) {
        BallEntity b = new BallEntity();
        b.striker = striker; b.nonStriker = partner; b.bowler = bowler; b.overNo = over;
        b.ballInOver = legalTotal == 0 ? 1 : (legalTotal - 1) % 6 + 1;
        b.runsBat = runs; b.extras = extras; b.extraType = extraType; b.legal = legal;
        b.wicketType = wicket; b.playerOut = out; b.runsTotal = score;
        b.wicketsTotal = wickets; b.legalBallsTotal = legalTotal;
        return b;
    }
    @Test void recordsDismissalsExtrasAndPartnershipsFromDeliveries() {
        var wide = ball("A", "B", "X", 1, 0, 1, "wide", false, null, null, 1, 0, 0);
        var four = ball("A", "B", "X", 1, 4, 0, null, true, null, null, 5, 0, 1);
        var runOut = ball("A", "B", "X", 1, 0, 0, null, true, "run out", "B", 5, 1, 2);
        var six = ball("A", "C", "X", 1, 6, 0, null, true, null, null, 11, 1, 3);
        var i = GameScorecard.innings(1, List.of(wide, four, runOut, six));
        assertEquals(11, i.runs());
        assertEquals(1, i.extras().get("wide").intValue());
        assertEquals(new GameScorecard.Batting("A", 10, 3, 1, 1, null, null), i.batting().getFirst());
        assertEquals("run out", i.batting().get(1).dismissal());
        assertNull(i.batting().get(1).bowler());
        assertEquals(0, i.bowling().getFirst().wickets());
        assertEquals(2, i.partnerships().size());
        assertEquals(5, i.partnerships().getFirst().runs());
        assertTrue(i.partnerships().getFirst().endedWithWicket());
        assertEquals(11, i.overs().getFirst().runs());
    }
    @Test void onlyCompleteScorelessOversAreMaidens() {
        List<BallEntity> balls = new ArrayList<>();
        for (int n = 1; n <= 6; n++) balls.add(ball("A", "B", "X", 1, 0, 0, null, true, null, null, 0, 0, n));
        balls.add(ball("B", "A", "Y", 2, 0, 0, null, true, "caught", "B", 0, 1, 7));
        var i = GameScorecard.innings(1, balls);
        assertEquals(1, i.bowling().getFirst().maidens());
        assertEquals(0, i.bowling().get(1).maidens());
        assertEquals(1, i.bowling().get(1).wickets());
        assertEquals("Y", i.fall().getFirst().bowler());
    }
}
